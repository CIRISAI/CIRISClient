package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.servedEverywhere
import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.declinedBecause
import ai.ciris.mobile.shared.models.AgentRead
import ai.ciris.mobile.shared.models.PartnershipHistoryDto
import ai.ciris.mobile.shared.models.PartnershipOptionsDto
import ai.ciris.mobile.shared.models.PartnershipQueue
import ai.ciris.mobile.shared.models.partnershipQueueOf
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.PollPace
import ai.ciris.mobile.shared.ui.screens.ConsentAuditEntryData
import ai.ciris.mobile.shared.ui.screens.ConsentImpactData
import ai.ciris.mobile.shared.ui.screens.ConsentScreenData
import ai.ciris.mobile.shared.ui.screens.ConsentStreamInfo
import ai.ciris.mobile.shared.ui.screens.PartnershipAnswer
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What a stream change or a partnership request came to when it was not done (CSD-054). */
sealed interface ConsentWriteOutcome {
    /** The AI assistant said no, so nothing changed. [because]: its reason, in words to show, where it gave one. */
    data class Refused(val because: String?) : ConsentWriteOutcome

    /** No answer: it may have landed, so the record is read again. */
    data object NotKnown : ConsentWriteOutcome
}

/** The status word of `GET /v1/consent/partnership/status` (CIRISAgent `partnership.py`, `check_partnership_status`). */
internal fun partnershipAnswerOf(status: String): PartnershipAnswer = when (status) {
    "pending" -> PartnershipAnswer.PENDING
    "accepted" -> PartnershipAnswer.ACCEPTED
    "rejected" -> PartnershipAnswer.DECLINED
    "deferred", "failed" -> PartnershipAnswer.UNDECIDED
    else -> PartnershipAnswer.NONE
}

/**
 * The categories a partnership request names: the ones the AI assistant itself says a partnership always covers, or null
 * while it has not said. It refuses a request that names none, so without them nothing is sent.
 */
fun partnershipCategories(options: AgentRead<PartnershipOptionsDto>?): List<String>? =
    (options as? AgentRead.Ok)?.value?.requiredCategories?.takeIf { it.isNotEmpty() }

/**
 * ViewModel for ConsentScreen
 * Handles consent management operations
 *
 * Features:
 * - Load consent status and available streams
 * - Change consent stream
 * - Request partnership
 * - Load impact data and audit trail
 * - Poll for partnership status when pending
 */
class ConsentViewModel(
    private val apiClient: CIRISApiClient,
    /** Where the card starts. Empty in the app; a test seeds a previous owner's record to forget. */
    initialData: ConsentScreenData = ConsentScreenData(),
    /** The record read (status, streams, partnership, impact, audit). The API's by default; a test holds it open across a reset. */
    readRecord: (suspend () -> ConsentScreenData)? = null,
    /** The partnership-queue read (options, pending, metrics). */
    readQueue: (suspend () -> PartnershipQueueRead)? = null,
    /** One person's partnership history. */
    readHistory: (suspend (String) -> AgentRead<PartnershipHistoryDto>)? = null,
) : ViewModel() {

    /** What [loadPartnershipQueue] publishes: the options read and the queue. */
    data class PartnershipQueueRead(
        val options: AgentRead<PartnershipOptionsDto>,
        val queue: PartnershipQueue,
    )

    private val recordReader: suspend () -> ConsentScreenData = readRecord ?: { readRecordFromApi() }
    private val queueReader: suspend () -> PartnershipQueueRead = readQueue ?: { readQueueFromApi() }
    private val historyReader: suspend (String) -> AgentRead<PartnershipHistoryDto> =
        readHistory ?: { userId -> apiClient.partnershipHistory(userId) }

    companion object {
        private const val TAG = "ConsentViewModel"
        private const val PARTNERSHIP_POLL_INTERVAL_MS = 5000L
    }

    /**
     * CIRISApp's token effect, the same one that resets Manage Consent
     * (CSD-053, PR #116): [authenticated] is `consentSessionAuthenticated` of
     * the token and the Home Assistant add-on mode. A session that ends
     * forgets the record; nothing is loaded here on a session that begins —
     * the screen loads when it is shown.
     */
    fun sessionChanged(authenticated: Boolean) {
        if (!authenticated) resetSession()
    }

    /**
     * The session ended — every way out. This model is CIRISApp-scoped and
     * outlives the owner: without this it held the previous owner's stream,
     * expiry, audit trail and partnership queue after they had signed out
     * (CSD-054 §2; the Manage Consent half of the same defect was PR #116).
     */
    fun resetSession() {
        // Every read in flight belongs to the session that just ended: cancel
        // them, and advance the epoch so one already past its last suspension
        // point discards its result instead of publishing it (Codex, PR #126).
        sessionEpoch += 1
        sessionJobs.toList().forEach { it.cancel() }
        sessionJobs.clear()
        stopPartnershipPolling()
        reading = false
        writing = false
        heard = null
        _isLoading.value = false
        forgetTheVisit()
    }

    /** The page as it is before anything was asked. */
    private fun forgetTheVisit() {
        _consentData.value = ConsentScreenData()
        _writeOutcome.value = null
        _partnershipOptions.value = null
        _partnershipQueue.value = PartnershipQueue.Loading
        _partnershipHistory.value = emptyMap()
    }

    private fun log(level: String, method: String, message: String) {
        val fullMessage = "[$method] $message"
        when (level) {
            "DEBUG" -> PlatformLogger.d(TAG, fullMessage)
            "INFO" -> PlatformLogger.i(TAG, fullMessage)
            "WARN" -> PlatformLogger.w(TAG, fullMessage)
            "ERROR" -> PlatformLogger.e(TAG, fullMessage)
            else -> PlatformLogger.i(TAG, fullMessage)
        }
    }

    private fun logDebug(method: String, message: String) = log("DEBUG", method, message)
    private fun logInfo(method: String, message: String) = log("INFO", method, message)
    private fun logWarn(method: String, message: String) = log("WARN", method, message)
    private fun logError(method: String, message: String) = log("ERROR", method, message)

    // Consent data state
    private val _consentData = MutableStateFlow(initialData)
    val consentData: StateFlow<ConsentScreenData> = _consentData.asStateFlow()

    // Loading state: a read of the record is out, or a write is.
    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()
    private var reading = false
    private var writing = false

    private val _writeOutcome = MutableStateFlow<ConsentWriteOutcome?>(null)
    /** What the last change or request of this visit came to when it was not done; null when it was, and before one. */
    val writeOutcome: StateFlow<ConsentWriteOutcome?> = _writeOutcome.asStateFlow()

    /**
     * The AI assistant's answer to the person's request, heard and not yet drawn. It says an answer once and forgets it
     * (CIRISAgent `partnership.py`), so the next record that is drawn carries it, over a visit that was left too: a record
     * that comes in with no page open is drawn for nobody and doesn't use it up.
     */
    private var heard: PartnershipAnswer? = null

    /** The page is open: between [startPolling] and [stopPolling]. */
    private var open = false

    // Partnership polling job
    private var partnershipPollJob: Job? = null

    /** The record's latest ask: an older one is cancelled, and one already past its last suspension point is not drawn. */
    private var recordAsk = 0L
    private var recordJob: Job? = null
    private var queueJob: Job? = null
    private var writeJob: Job? = null

    /**
     * Session epoch: advanced by [resetSession]. Every coroutine that publishes
     * into this model captures it at LAUNCH and re-checks before publishing —
     * the reset empties the flows exactly once, and without the gate a read
     * still in flight at logout repopulated them with the previous owner's
     * stream, audit trail and partnership queue (the same gate as
     * ContactsViewModel / ConsentObjectsViewModel). Confined to the main
     * dispatcher by `viewModelScope`, so a plain Long suffices.
     */
    private var sessionEpoch: Long = 0L

    /** The reads in flight for this session; [resetSession] cancels them. */
    private val sessionJobs = mutableSetOf<Job>()

    /** Launch a read owned by the current session: tracked, and given its epoch. */
    private fun launchInSession(block: suspend (epoch: Long) -> Unit): Job {
        val epoch = sessionEpoch
        val job = viewModelScope.launch { block(epoch) }
        if (job.isActive) {
            sessionJobs += job
            job.invokeOnCompletion { sessionJobs -= job }
        }
        return job
    }

    private fun current(epoch: Long) = epoch == sessionEpoch

    init {
        logInfo("init", "ConsentViewModel initialized (data load deferred until startPolling() called)")
        // NOTE: Don't auto-load here - wait for startPolling() to be called
        // when the screen becomes visible and has a valid auth token
    }

    /**
     * The page opens. The view model is the app's, so the last visit is forgotten first: its reads and its poll end, and
     * nothing it read is drawn (CIRISClient#701). A write that is still out goes on, and its outcome is said here.
     */
    fun startPolling() {
        val method = "startPolling"
        logInfo(method, "Starting consent data loading")
        open = true
        sessionJobs.filter { it !== writeJob }.forEach { it.cancel() }
        stopPartnershipPolling()
        forgetTheVisit()
        loadConsentData()
        loadPartnershipQueue()
    }

    /**
     * Stop polling (for lifecycle management)
     */
    fun stopPolling() {
        val method = "stopPolling"
        logInfo(method, "Stopping consent polling")
        open = false
        stopPartnershipPolling()
    }

    private fun publishLoading() {
        _isLoading.value = reading || writing
    }

    /** Read the record again. While it is out, or a write is, the page is loading and draws nothing of the last one. */
    fun loadConsentData() {
        val method = "loadConsentData"
        logInfo(method, "Loading consent data")
        recordJob?.cancel()
        reading = true
        publishLoading()
        val ask = ++recordAsk
        recordJob = launchInSession { epoch ->
            val record = try {
                recordReader()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logError(method, "Failed to load consent data: ${e::class.simpleName}: ${e.message}")
                ConsentScreenData(readFailure = ReadFailure.of(e))
            }
            if (!current(epoch) || ask != recordAsk) return@launchInSession
            val said = heard.takeIf { open && record.readFailure == null && !record.partnershipPending }
            if (open && record.readFailure == null) heard = null
            // An answer that is known leaves nothing unread about the request.
            _consentData.value = if (said != null) record.copy(partnership = said, partnershipUnread = null) else record
            reading = false
            publishLoading()
            logInfo(method, "Consent data loaded: hasConsent=${record.hasConsent}, " +
                    "stream=${record.currentStream}, partnership=${record.partnership}")

            // Start polling if partnership is pending
            if (record.partnershipPending) startPartnershipPolling() else stopPartnershipPolling()
        }
    }

    /** The record, read from the agent. Throws on a failed status or streams read. */
    private suspend fun readRecordFromApi(): ConsentScreenData {
        val method = "readRecordFromApi"
        // Load consent status. No 404 swallow: the agent answers "no
        // record" with 200 + has_consent=false (routes/consent.py), so a
        // 404 means THIS HOST HAS NO CONSENT ROUTE (a node), not "a new
        // user with no record". Treating it as the latter told a node
        // owner they had never consented, about a question nobody could
        // answer (CSD-054). It now fails the load and says which.
        val statusResponse = apiClient.getConsentStatus()

        // Load available streams
        val streamsResponse = apiClient.getConsentStreams()

        // Three more questions, each with an answer of its own: a no or a silence is said where its answer would
        // stand, and never drawn as "there is none" (CSD5 L3).
        val partnership = sideRead("partnership status") { askPartnership() }
        val impact = if (statusResponse?.stream in listOf("partnered", "anonymous")) {
            sideRead("impact") {
                try {
                    apiClient.getConsentImpact()
                } catch (e: AnsweredError) {
                    // "No consent data found" (routes/consent.py): the AI assistant holds nothing to report.
                    if (e.status == 404) null else throw e
                }
            }
        } else SideRead(null, null)
        val audit = sideRead("audit trail") { apiClient.getConsentAudit(10) }

        // The streams on offer, as the agent describes them
        val availableStreams = streamsResponse.streams.map { (id, metadata) ->
            ConsentStreamInfo(
                id = id,
                name = metadata.name,
                description = metadata.description,
                durationDays = metadata.durationDays,
                autoForget = metadata.autoForget,
                learningEnabled = metadata.learningEnabled,
                identityRemoved = metadata.identityRemoved,
                requiresApproval = metadata.requiresCategories,
            )
        }

        return ConsentScreenData(
            hasConsent = statusResponse != null,
            currentStream = statusResponse?.stream,
            expiresAt = statusResponse?.expiresAt,
            partnership = partnership.value ?: PartnershipAnswer.NONE,
            partnershipUnread = partnership.failure,
            availableStreams = availableStreams,
            impactUnread = impact.failure,
            impactData = impact.value?.let {
                ConsentImpactData(
                    totalInteractions = it.totalInteractions,
                    patternsContributed = it.patternsContributed,
                    usersHelped = it.usersHelped,
                    impactScore = it.impactScore
                )
            },
            auditUnread = audit.failure,
            auditEntries = audit.value.orEmpty().map {
                ConsentAuditEntryData(
                    entryId = it.entryId,
                    timestamp = it.timestamp,
                    previousStream = it.previousStream,
                    newStream = it.newStream,
                    initiatedBy = it.initiatedBy,
                    reason = it.reason
                )
            }
        )
    }

    private class SideRead<out T>(val value: T?, val failure: ReadFailure?)

    private suspend fun <T> sideRead(what: String, read: suspend () -> T): SideRead<T> =
        try {
            SideRead(read(), null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logWarn("readRecordFromApi", "Failed to load $what: ${e::class.simpleName}: ${e.message}")
            SideRead(null, ReadFailure.of(e).servedEverywhere())
        }

    /**
     * The person's own request, as the AI assistant answers it now. An answer that ends it is kept until it is drawn. It is
     * said once, so an ask on its way is heard to its end, also when the read or the poll that sent it was ended meanwhile.
     */
    private suspend fun askPartnership(): PartnershipAnswer {
        val epoch = sessionEpoch
        val said = withContext(NonCancellable) {
            partnershipAnswerOf(apiClient.getPartnershipStatus().status).also {
                if (current(epoch) && it != PartnershipAnswer.NONE && it != PartnershipAnswer.PENDING) heard = it
            }
        }
        currentCoroutineContext().ensureActive()
        return said
    }

    private suspend fun readQueueFromApi(): PartnershipQueueRead {
        val options = apiClient.partnershipOptions()
        val pending = apiClient.partnershipPending()
        val metrics = if (pending is AgentRead.Ok) apiClient.partnershipMetrics() else null
        return PartnershipQueueRead(options, partnershipQueueOf(pending, metrics))
    }

    /**
     * One write at a time: a second press while one is out sends nothing. What came of it is said on the page, and only a
     * no leaves the record as it was read; after no answer it is read again, because the write may have landed.
     */
    private fun write(method: String, send: suspend () -> Unit, taken: () -> Unit) {
        if (writing) return
        writing = true
        _writeOutcome.value = null
        publishLoading()
        writeJob = launchInSession { epoch ->
            val outcome = try {
                send()
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logError(method, "Not done: ${e::class.simpleName}: ${e.message}")
                if (e is AnsweredError && e.status in 400..499) ConsentWriteOutcome.Refused(declinedBecause(e)) else ConsentWriteOutcome.NotKnown
            }
            if (!current(epoch)) return@launchInSession
            writing = false
            _writeOutcome.value = outcome
            when (outcome) {
                null -> taken()
                ConsentWriteOutcome.NotKnown -> loadConsentData()
                is ConsentWriteOutcome.Refused -> publishLoading()
            }
        }
    }

    /**
     * Change consent stream
     */
    fun changeStream(streamId: String) {
        val method = "changeStream"
        logInfo(method, "Changing consent stream to: $streamId")
        write(method, send = { apiClient.grantConsent(streamId) }, taken = { loadConsentData() })
    }

    /**
     * Ask the AI assistant for a partnership, over the categories it names itself. While it has not named them nothing is
     * sent: the button is off and says why.
     */
    fun requestPartnership() {
        val method = "requestPartnership"
        val categories = partnershipCategories(_partnershipOptions.value) ?: return
        logInfo(method, "Requesting partnership")
        write(
            method,
            send = { apiClient.grantConsent("partnered", categories) },
            taken = {
                heard = null
                if (reading) {
                    loadConsentData() // the read that is out may have asked before the request was there
                } else {
                    _consentData.update { it.copy(partnership = PartnershipAnswer.PENDING, partnershipUnread = null) }
                    publishLoading()
                    startPartnershipPolling()
                }
            },
        )
    }

    /**
     * Start polling for partnership status. Only while the page is open: the next visit reads the record and starts it again.
     */
    private fun startPartnershipPolling() {
        val method = "startPartnershipPolling"
        if (!open) return
        if (partnershipPollJob?.isActive == true) {
            logDebug(method, "Partnership polling already active")
            return
        }

        logInfo(method, "Starting partnership status polling")
        val epoch = sessionEpoch
        partnershipPollJob = viewModelScope.launch {
            val pace = PollPace()
            while (isActive) {
                pace.pause(PARTNERSHIP_POLL_INTERVAL_MS)

                val said = try {
                    askPartnership()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logWarn(method, "Partnership status not read, asked again: ${e.message}")
                    PartnershipAnswer.PENDING
                }
                if (!current(epoch)) break
                // The answer is in: read the record again, which draws it.
                if (said != PartnershipAnswer.PENDING) {
                    loadConsentData()
                    break
                }
            }
        }
    }

    /**
     * Stop partnership polling
     */
    private fun stopPartnershipPolling() {
        partnershipPollJob?.cancel()
        partnershipPollJob = null
    }

    /**
     * Refresh: ask everything again. What the last act came to goes with it.
     */
    fun refresh() {
        _writeOutcome.value = null
        loadConsentData()
        loadPartnershipQueue()
    }

    // ── The partnership queue (CSD-054 §7) ─────────────────────────────────
    // Requests to partner with this agent that are waiting on its answer. Read
    // only: the answer is the agent's (consent:partnership_accept is the
    // producer's half, CC 3.3.1), so nothing here calls /v1/partnership/decide.

    private val _partnershipOptions = MutableStateFlow<AgentRead<PartnershipOptionsDto>?>(null)
    /** `GET /v1/partnership/options` — null until read. */
    val partnershipOptions: StateFlow<AgentRead<PartnershipOptionsDto>?> = _partnershipOptions.asStateFlow()

    private val _partnershipQueue = MutableStateFlow<PartnershipQueue>(PartnershipQueue.Loading)
    val partnershipQueue: StateFlow<PartnershipQueue> = _partnershipQueue.asStateFlow()

    private val _partnershipHistory = MutableStateFlow<Map<String, AgentRead<PartnershipHistoryDto>?>>(emptyMap())
    /** Opened histories by user id; a null value is a read in flight. */
    val partnershipHistory: StateFlow<Map<String, AgentRead<PartnershipHistoryDto>?>> = _partnershipHistory.asStateFlow()

    fun loadPartnershipQueue() {
        queueJob?.cancel()
        _partnershipOptions.value = null
        _partnershipQueue.value = PartnershipQueue.Loading
        queueJob = launchInSession { epoch ->
            val read = queueReader()
            if (!current(epoch)) return@launchInSession
            _partnershipOptions.value = read.options
            _partnershipQueue.value = read.queue
            logInfo("loadPartnershipQueue", "queue=${_partnershipQueue.value::class.simpleName}")
        }
    }

    /** Open or close one person's history (`GET /v1/partnership/history/{user_id}`). */
    fun togglePartnershipHistory(userId: String) {
        if (userId in _partnershipHistory.value) {
            _partnershipHistory.value = _partnershipHistory.value - userId
            return
        }
        _partnershipHistory.value = _partnershipHistory.value + (userId to null)
        launchInSession { epoch ->
            val read = historyReader(userId)
            if (current(epoch) && userId in _partnershipHistory.value) {
                _partnershipHistory.value = _partnershipHistory.value + (userId to read)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopPartnershipPolling()
    }
}
