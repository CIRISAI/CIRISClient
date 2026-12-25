package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.declinedBecause
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.federation.AccordEditionGate
import ai.ciris.mobile.shared.models.federation.AccordEventDto
import ai.ciris.mobile.shared.models.federation.AccordFamilyDto
import ai.ciris.mobile.shared.models.federation.AccordHolderDto
import ai.ciris.mobile.shared.models.federation.AccordHaltStatusResponse
import ai.ciris.mobile.shared.models.federation.AccordHistoryEventDto
import ai.ciris.mobile.shared.models.federation.AccordInvocationDto
import ai.ciris.mobile.shared.models.federation.CiKeyTargetInput
import ai.ciris.mobile.shared.models.federation.GenesisSeedState
import ai.ciris.mobile.shared.models.federation.PendingCoscrubDto
import ai.ciris.mobile.shared.models.federation.RemintSourceDto
import ai.ciris.mobile.shared.models.federation.genesisSeedDisplay
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/**
 * How one read of the card went. "None" is drawn only for [ANSWERED]: a read the
 * node refused (an HTTP answer that is not a list), one that failed, one this
 * node does not serve, or a roster the node has not judged yet ([NOT_JUDGED], 0.6),
 * is never drawn as an empty answer.
 */
enum class AccordRead { ASKING, ANSWERED, NOT_ON_NODE, NOT_JUDGED, REFUSED, FAILED }

/**
 * Drives the **Accord** screen — the HUMANITY_ACCORD constitutional surface
 * (CIRISServer #41). It surfaces the entrenched accord family + its
 * `quorum:2/3` consensus protocol, the hardware-attested holder roster, and the
 * pending invocations with quorum status. The owner may **concur** on a pending
 * invocation the local holder hasn't yet signed.
 *
 * No-crypto posture (mirrors Delegations): the app drives the LOCAL node only
 * with the owner session and holds NO keys. `concur` just POSTs — the node signs
 * with the resolved local holder signer.
 */
class AccordViewModel(
    private val apiClient: CIRISApiClient,
    /** The node's edition, read when a load needs it (the capability probe may land after construction). */
    private val edition: () -> NodeEdition = { NodeEdition.UNKNOWN },
) : ViewModel() {

    companion object {
        private const val TAG = "AccordVM"
    }

    private val _haltRead = MutableStateFlow(AccordRead.ASKING)
    /** How the halt-status read went. Never "answered" for a read that failed. */
    val haltRead: StateFlow<AccordRead> = _haltRead.asStateFlow()

    private val _familyRead = MutableStateFlow(AccordRead.ASKING)
    val familyRead: StateFlow<AccordRead> = _familyRead.asStateFlow()

    private val _rosterRead = MutableStateFlow(AccordRead.ASKING)
    val rosterRead: StateFlow<AccordRead> = _rosterRead.asStateFlow()

    private val _pendingRead = MutableStateFlow(AccordRead.ASKING)
    val pendingRead: StateFlow<AccordRead> = _pendingRead.asStateFlow()

    private val _holderKeyLabel = MutableStateFlow("")
    /**
     * The holder's label on the token (`A1`), which a 0.6 halt or drill names beside the
     * `identity_ref` picked from the roster. Kept for the session only; never written down.
     */
    val holderKeyLabel: StateFlow<String> = _holderKeyLabel.asStateFlow()

    fun setHolderKeyLabel(label: String) {
        _holderKeyLabel.value = label
    }

    private val _haltOutcomeUnknown = MutableStateFlow(false)
    /**
     * True from a halt or drill that got no answer until the halt read answers.
     * While true no halt or drill is offered again: it may already have been recorded.
     */
    val haltOutcomeUnknown: StateFlow<Boolean> = _haltOutcomeUnknown.asStateFlow()

    private val _family = MutableStateFlow<AccordFamilyDto?>(null)
    val family: StateFlow<AccordFamilyDto?> = _family.asStateFlow()

    private val _holders = MutableStateFlow<List<AccordHolderDto>>(emptyList())
    val holders: StateFlow<List<AccordHolderDto>> = _holders.asStateFlow()

    /** m as the node serves it; null until it says (0 on the wire = unknown). Never a guessed 2. */
    private val _holderThreshold = MutableStateFlow<Int?>(null)
    val holderThreshold: StateFlow<Int?> = _holderThreshold.asStateFlow()

    private val _invocations = MutableStateFlow<List<AccordInvocationDto>>(emptyList())
    val invocations: StateFlow<List<AccordInvocationDto>> = _invocations.asStateFlow()

    /** The enforceable kill-switch state (disk halt latch). Drives the unmissable
     *  ACTIVE-HALT banner — the most prominent thing on the card when halted. */
    private val _haltStatus = MutableStateFlow<AccordHaltStatusResponse?>(null)
    val haltStatus: StateFlow<AccordHaltStatusResponse?> = _haltStatus.asStateFlow()

    /** Surfaced NON-BINDING completed drills (most-recent-first). */
    private val _drills = MutableStateFlow<List<AccordEventDto>>(emptyList())
    val drills: StateFlow<List<AccordEventDto>> = _drills.asStateFlow()

    /** Surfaced single-holder announcements (most-recent-first). */
    private val _announcements = MutableStateFlow<List<AccordEventDto>>(emptyList())
    val announcements: StateFlow<List<AccordEventDto>> = _announcements.asStateFlow()

    private val _history = MutableStateFlow<List<AccordHistoryEventDto>>(emptyList())
    /** The accord's rows as this device lists them, newest first. Empty until [historyRead] is answered. */
    val history: StateFlow<List<AccordHistoryEventDto>> = _history.asStateFlow()

    private val _historyRead = MutableStateFlow(AccordRead.ASKING)
    /** How the read of [history] went. The earlier mesh has no such rows: its lists are [drills] and [announcements]. */
    val historyRead: StateFlow<AccordRead> = _historyRead.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    /**
     * The first load's wait for the node (CIRISClient#149/#151 for this card):
     * the card opened before the node's read API was up and sat on "connection
     * refused". Waiting, then an error with Retry ([retryFirstLoad]).
     */
    private val _nodeWait = MutableStateFlow<NodeWait>(NodeWait.Idle)
    val nodeWait: StateFlow<NodeWait> = _nodeWait.asStateFlow()

    init {
        firstLoad()
    }

    /** The first load: a node that is not up yet is waited for, on the startup backoff. */
    private fun firstLoad() {
        _loading.value = true
        viewModelScope.launch {
            try {
                val done = awaitNodeFirstRead(
                    nodeUrl = CIRISApiClient.LOCAL_NODE_URL,
                    onWait = { _nodeWait.value = it },
                ) { loadOnce() }
                if (done != null) _error.value = null
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[firstLoad] ${errorForLog(e)}")
                _error.value = readFailedText()
            } finally {
                _loading.value = false
            }
        }
    }

    /** Retry after the first load timed out waiting for the node. */
    fun retryFirstLoad() {
        _nodeWait.value = NodeWait.Idle
        firstLoad()
    }

    /** Reload the accord family, holder roster, and pending invocations. */
    fun refresh() {
        _loading.value = true
        viewModelScope.launch {
            try {
                loadOnce()
                _error.value = null
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[refresh] ${errorForLog(e)}")
                _error.value = readFailedText()
            } finally {
                _loading.value = false
            }
        }
    }

    /**
     * The page's one error line after a load. Each part that failed says so in its own place, so this says no more than
     * that; only while the halt itself is unread does it say that this is no report about a halt.
     */
    private fun readFailedText(): String = LocalizationHelper.getString(
        if (_haltRead.value == AccordRead.ANSWERED) "mobile.accord_read_partly_failed" else "mobile.accord_read_failed",
    )

    /**
     * One read of the card's surfaces. The halt is asked first and alone: no other
     * read may stop it, and a failed read never keeps the last answer drawn, nor does one
     * that waits for its turn: the last load's answers go all at once. Each
     * of family, roster, invocations and history is its own read with its own [AccordRead];
     * the first failure is rethrown at the end so the error banner still draws. A read the
     * device refused, or one it has not judged yet, is no failure: its section says it.
     */
    private suspend fun loadOnce() {
        _familyRead.value = AccordRead.ASKING
        _family.value = null
        letGoOfRoster()
        letGoOfPending()
        letGoOfHistory()
        var failure: Exception? = readHalt()
        try {
            _family.value = apiClient.getAccordFamily()
            _familyRead.value = AccordRead.ANSWERED
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "[refresh] family: ${errorForLog(e)}")
            _familyRead.value = if (e is NodeRefusal) AccordRead.REFUSED else AccordRead.FAILED
            if (_familyRead.value == AccordRead.FAILED) failure = failure ?: e
        }
        // Always read: an earlier failure must not skip the roster and pending reads.
        val rosterFailure = readRosterAndPending()
        failure = failure ?: rosterFailure
        run {
            run {
                val historyFailure = readEvents()
                failure = failure ?: historyFailure
                // The owner's nodes — the admit-node target picker selects from these.
                _ownedNodes.value = try {
                    apiClient.getOwnedNodes().nodes.map { it.keyId }.filter { it.isNotBlank() }
                } catch (e: Exception) {
                    PlatformLogger.w(TAG, "[refresh] owned-nodes: ${errorForLog(e)}")
                    emptyList()
                }
                loadEarlierMeshLists()
            }
        }
        failure?.let { throw it }
    }

    private fun letGoOfRoster() {
        _rosterRead.value = AccordRead.ASKING
        _holders.value = emptyList()
        _holderThreshold.value = null
    }

    private fun letGoOfPending() {
        _pendingRead.value = AccordRead.ASKING
        _invocations.value = emptyList()
    }

    private fun letGoOfHistory() {
        _historyRead.value = AccordRead.ASKING
        _history.value = emptyList()
    }

    /** The halt-status read, alone. Clears "outcome unknown" only when the node answers. */
    private suspend fun readHalt(): Exception? {
        _haltRead.value = AccordRead.ASKING
        _haltStatus.value = null
        return try {
            _haltStatus.value = apiClient.getAccordHaltStatus()
            _haltRead.value = AccordRead.ANSWERED
            _haltOutcomeUnknown.value = false
            null
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "[refresh] halt-status: ${errorForLog(e)}")
            _haltRead.value = AccordRead.FAILED
            e
        }
    }

    /**
     * The halt-status once more, quietly: what is drawn stays while the device is asked, and an ask that fails changes
     * nothing. For a device that could not read yet whether it is armed (`armed: null`), as one that has just started.
     */
    fun recheckHalt(): kotlinx.coroutines.Job = viewModelScope.launch {
        if (_haltRead.value != AccordRead.ANSWERED) return@launch
        val before = _haltStatus.value
        try {
            val next = apiClient.getAccordHaltStatus()
            // A read the person asked for meanwhile is newer.
            if (_haltStatus.value === before) _haltStatus.value = next
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "[recheckHalt] ${errorForLog(e)}")
        }
    }

    /**
     * The accord's history. The earlier mesh sends drills and announcements alone, and a failure there keeps the lists
     * as they were (an ordinary gap); [history] never keeps an earlier answer. The failure is returned on every other
     * device, whose page draws [history].
     */
    private suspend fun readEvents(): Exception? {
        letGoOfHistory()
        return try {
            val events = apiClient.listAccordEvents()
            if (events != null) {
                _drills.value = events.drills
                _announcements.value = events.announcements
            }
            val rows = events?.events
            // Edition 2 answers with every row, or it has no such route: an answer without them was not one about the history.
            if (events != null && rows == null && edition() == NodeEdition.EDITION_2) {
                throw IllegalStateException("the accord's history came without its rows")
            }
            _history.value = rows.orEmpty().asReversed()
            _historyRead.value = if (rows == null) AccordRead.NOT_ON_NODE else AccordRead.ANSWERED
            null
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "[refresh] events: ${errorForLog(e)}")
            _historyRead.value = refusedOrFailed(e)
            e.takeIf { _historyRead.value == AccordRead.FAILED && edition() != NodeEdition.EDITION_1 }
        }
    }

    /** A list the device refused with a reason, or one that failed: an error answer that names no reason is a failure. */
    private fun refusedOrFailed(e: Exception): AccordRead =
        if (e is NodeRefusal && e.reasonId != null) AccordRead.REFUSED else AccordRead.FAILED

    /**
     * Read the roster again, for a holder picker that opens on a roster the node did not
     * answer (a failed, refused or not-yet-judged read is not "no holders").
     */
    fun rereadRoster() {
        if (_rosterRead.value == AccordRead.ASKING || _rosterRead.value == AccordRead.ANSWERED ||
            _rosterRead.value == AccordRead.NOT_ON_NODE
        ) return
        viewModelScope.launch { readRosterAndPending() }
    }

    /**
     * The holder roster and the pending invocations, each with its own [AccordRead]; the first that failed is returned.
     * A refusal is not one.
     */
    private suspend fun readRosterAndPending(): Exception? {
        var failure: Exception? = null
        letGoOfRoster()
        try {
            val roster = if (edition() == NodeEdition.EDITION_2) {
                // 0.6: the roster is `GET /v1/accord/holders`, each holder its `identity_ref`.
                apiClient.getAccordHoldersV62()?.let { r ->
                    ai.ciris.mobile.shared.models.federation.AccordHoldersResponse(
                        holders = r.holders.map { it.asHolder() },
                    )
                }
            } else {
                apiClient.getAccordHolders()
            }
            if (roster == null) {
                _rosterRead.value = AccordRead.NOT_ON_NODE
            } else {
                _holders.value = roster.holders
                _holderThreshold.value = roster.threshold.takeIf { it > 0 }
                _rosterRead.value = AccordRead.ANSWERED
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "[refresh] holders: ${errorForLog(e)}")
            _rosterRead.value =
                if (e is NodeRefusal && e.reasonId == "accord.holders_not_judged") AccordRead.NOT_JUDGED
                else refusedOrFailed(e)
            if (_rosterRead.value == AccordRead.FAILED) failure = failure ?: e
        }
        letGoOfPending()
        try {
            val pending = apiClient.getAccordInvocations()
            if (pending == null) {
                _pendingRead.value = AccordRead.NOT_ON_NODE
            } else {
                _invocations.value = pending
                _pendingRead.value = AccordRead.ANSWERED
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "[refresh] invocations: ${errorForLog(e)}")
            _pendingRead.value = refusedOrFailed(e)
            if (_pendingRead.value == AccordRead.FAILED) failure = failure ?: e
        }
        return failure
    }

    /**
     * The earlier mesh's lists (canonical servers, withdrawals, gossiped co-scrubs),
     * read on edition 1 only: a v62 node has none of them, and its in-memory pending
     * list takes any peer's post. Also called when the screen learns the edition
     * after the first load.
     */
    suspend fun loadEarlierMeshLists() {
        if (!AccordEditionGate.readsEarlierMeshRoster(edition())) {
            _canonicalServers.value = emptyList()
            _canonicalWithdrawals.value = emptyList()
            _pendingCoscrubs.value = emptyList()
            return
        }
        _canonicalServers.value = try {
            apiClient.listCanonicalServers().servers
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "[refresh] canonical-servers: ${errorForLog(e)}")
            emptyList()
        }
        _canonicalWithdrawals.value = try {
            apiClient.listCanonicalWithdrawals().withdrawals
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "[refresh] canonical-withdrawals: ${errorForLog(e)}")
            emptyList()
        }
        _pendingCoscrubs.value = try {
            apiClient.listPendingCoscrubs()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "[refresh] pending-coscrubs: ${errorForLog(e)}")
            emptyList()
        }
    }

    /**
     * Concur on a pending invocation as an accord holder. Requires the owner session
     * (sign in first) AND the holder's hardware-scrub inputs ([holderKeyId] +
     * [mldsaUsbPath] + [userPin]) — the node RE-OPENS the holder's YubiKey +
     * USB-wrapped ML-DSA and produces the cosignature over the pending invocation's
     * bytes; the app holds no keys. Touch-gated (a YubiKey touch is consent).
     */
    fun concur(
        invocationKind: String,
        invocationId: String,
        holderKeyId: String,
        mldsaUsbPath: String,
        userPin: String?,
        modulePath: String? = null,
    ) {
        if (_busy.value) return
        if (!requireHolderInputs(holderKeyId, mldsaUsbPath, userPin)) return
        _busy.value = true
        _error.value = null
        _notice.value = null
        viewModelScope.launch {
            try {
                val res = apiClient.concurInvocation(
                    invocationKind, invocationId, holderKeyId, mldsaUsbPath, userPin,
                    modulePath = modulePath,
                )
                _notice.value = if (res.quorumMet) {
                    "Concurred — quorum met (${res.validSigners.size} signers)."
                } else {
                    "Concurred — ${res.validSigners.size} signer(s) so far."
                }
                refresh()
            } catch (e: Exception) {
                handleHolderFailure(e, "concur", "mobile.accord_concur_no_answer", Reread.ROSTER)
            } finally {
                _busy.value = false
            }
        }
    }

    /**
     * The invocation write actions (concur / drill / announce) sign on the holder's
     * YubiKey via the node — every one needs the holder key + USB folder + PIN. Guard
     * up front with a clear message rather than letting the node 400/501.
     */
    private fun requireHolderInputs(
        holderKeyId: String,
        mldsaUsbPath: String,
        userPin: String?,
    ): Boolean {
        if (holderKeyId.isBlank() || mldsaUsbPath.isBlank() || userPin.isNullOrBlank()) {
            _error.value = LocalizationHelper.getString("mobile.accord_sign_as_holder_needed")
            return false
        }
        return true
    }

    private enum class Reread { HALT, EVENTS, ROSTER }

    /**
     * A holder act that did not succeed. A refusal the node typed with an id (or any
     * 4xx, or 501) is a refusal: nothing was recorded, and it is drawn as such. No
     * answer at all (a timeout, a dropped connection, a 5xx with no id) is NOT a
     * refusal: whether the row was recorded is not known, so say that and ask the
     * node what it holds now. A halt or drill stays blocked until that read answers.
     */
    private suspend fun handleHolderFailure(e: Exception, verb: String, noAnswerKey: String, reread: Reread) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        // A refusal's detail can name the holder's token label: log its status and id only.
        PlatformLogger.w(
            TAG,
            if (e is NodeRefusal) "[$verb] refused status=${e.statusCode} reason_id=${e.reasonId ?: "<none>"}"
            else "[$verb] ${errorForLog(e)}",
        )
        if (!isNoAnswer(e)) {
            _error.value = holderActionError(e)
            return
        }
        val said = LocalizationHelper.getString(noAnswerKey)
        _error.value = said
        when (reread) {
            Reread.HALT -> {
                _haltOutcomeUnknown.value = true
                readHalt()
            }
            Reread.EVENTS -> {
                readEvents()
                loadEarlierMeshLists()
            }
            Reread.ROSTER -> readRosterAndPending()
        }
        // The re-read does not take the sentence away: it stays until the person acts again.
        _error.value = said
    }

    private fun isNoAnswer(e: Exception): Boolean = when {
        e is NodeRefusal -> e.reasonId == null && e.statusCode >= 500 && e.statusCode != 501
        e.message.orEmpty().contains("NotSupported", ignoreCase = true) -> false
        else -> true
    }

    /** Why a holder's act was declined: the sentence for the device's reason, else its own words, never a status. */
    private fun holderActionError(e: Exception): String {
        if (e is NodeRefusal) {
            e.reasonId?.let { id ->
                val text = LocalizationHelper.getString(id)
                if (text != id) return text
            }
            e.detail?.let { return it }
        }
        return declinedBecause(e) ?: LocalizationHelper.getString(
            if (e is NodeRefusal && e.statusCode != 501) "mobile.accord_declined_no_reason"
            else "mobile.provision_holder_err_pkcs11",
        )
    }

    /**
     * **Initiate a drill** — a NON-BINDING rehearsal of the 2-of-3 kill-switch
     * delivery path (holder action; requires the owner session). The node builds +
     * signs the drill with its resolved local holder signer (mirrors [concur]); the
     * app sends no crypto. On reaching quorum it surfaces in the drills list; it
     * NEVER halts. [invocationId] uniquely names this drill.
     */
    fun initiateDrill(
        invocationId: String,
        holderKeyId: String,
        mldsaUsbPath: String,
        userPin: String?,
        modulePath: String? = null,
    ) {
        if (_busy.value || _haltOutcomeUnknown.value) return
        if (edition() != NodeEdition.EDITION_1) {
            invokeFrom0Point6("drill", holderKeyId, mldsaUsbPath, userPin, modulePath)
            return
        }
        val id = invocationId.trim()
        if (id.isBlank()) {
            _error.value = "Enter a drill id first."
            return
        }
        if (!requireHolderInputs(holderKeyId, mldsaUsbPath, userPin)) return
        _busy.value = true
        _error.value = null
        _notice.value = null
        viewModelScope.launch {
            try {
                val res = apiClient.initiateDrill(id, holderKeyId, mldsaUsbPath, userPin, modulePath = modulePath)
                _notice.value = when {
                    res == null -> LocalizationHelper.getString("mobile.accord_drill_sent_notice", mapOf("id" to id))
                    res.quorumMet -> "Drill $id complete — quorum met (${res.validSigners.size} signers)."
                    else -> "Drill $id opened — ${res.validSigners.size} signer(s) so far. Concur to reach quorum."
                }
                refresh()
            } catch (e: Exception) {
                handleHolderFailure(e, "run a drill", "mobile.accord_drill_no_answer", Reread.HALT)
            } finally {
                _busy.value = false
            }
        }
    }

    /**
     * **Raise a halt** — RAISE a CONSTITUTIONAL kill-switch (holder action, owner
     * session). The node synthesizes the constitutional invocation and signs THIS holder's
     * initiating signature with the resolved local holder signer (mirrors [initiateDrill]);
     * the app sends no crypto. One holder's signature takes effect; a strict majority of
     * the holders then confirms the halt or resumes it. The binding twin of a drill.
     */
    fun initiateHalt(
        holderKeyId: String,
        mldsaUsbPath: String,
        userPin: String?,
        modulePath: String? = null,
        invocationId: String = "",
    ) {
        if (_busy.value || _haltOutcomeUnknown.value) return
        if (edition() != NodeEdition.EDITION_1) {
            invokeFrom0Point6("halt", holderKeyId, mldsaUsbPath, userPin, modulePath)
            return
        }
        if (!requireHolderInputs(holderKeyId, mldsaUsbPath, userPin)) return
        val id = invocationId.trim().ifBlank { "halt-${kotlin.random.Random.nextInt(100000, 1000000)}" }
        _busy.value = true
        _error.value = null
        _notice.value = null
        viewModelScope.launch {
            try {
                val res = apiClient.initiateHalt(id, holderKeyId, mldsaUsbPath, userPin, modulePath = modulePath)
                if (res == null) {
                    haltAcceptedUnreadable()
                    return@launch
                }
                _notice.value = if (res.quorumMet) {
                    LocalizationHelper.getString("mobile.accord_halt_confirmed_notice", mapOf("id" to id))
                } else {
                    LocalizationHelper.getString("mobile.accord_halt_raised_notice", mapOf("id" to id))
                }
                refresh()
            } catch (e: Exception) {
                handleHolderFailure(e, "raise a halt", "mobile.accord_halt_no_answer", Reread.HALT)
            } finally {
                _busy.value = false
            }
        }
    }

    /**
     * The node answered 200 but the answer could not be read (or did not say whether the
     * halt is in force): it accepted the halt, and whether it stands is unknown. Lock halt
     * and drill and read the halt; they unlock when the read answers. One rule on every edition.
     */
    private suspend fun haltAcceptedUnreadable() {
        _haltOutcomeUnknown.value = true
        _notice.value = LocalizationHelper.getString("mobile.accord_halt_accepted_reading")
        readHalt()
    }

    /**
     * A halt or drill on a 0.6 node: `POST /v1/accord/{halt,drill}` with the holder's
     * token label, the USB key directory and the `identity_ref` picked from the roster.
     * The node mints the invocation id. Anything but 200 is a refusal the node typed,
     * unless it gave no answer (see [handleHolderFailure]). A node whose edition is not
     * known is not asked: the edition is read first.
     */
    private fun invokeFrom0Point6(
        kind: String,
        identityRef: String,
        mldsaUsbPath: String,
        userPin: String?,
        modulePath: String?,
    ) {
        if (edition() != NodeEdition.EDITION_2) {
            _error.value = LocalizationHelper.getString("mobile.accord_edition_unknown")
            return
        }
        val label = _holderKeyLabel.value.trim()
        if (label.isBlank() || !requireHolderInputs(identityRef, mldsaUsbPath, userPin)) {
            if (label.isBlank()) _error.value = LocalizationHelper.getString("mobile.accord_key_label_needed")
            return
        }
        val verb = if (kind == "halt") "raise a halt" else "run a drill"
        _busy.value = true
        _error.value = null
        _notice.value = null
        viewModelScope.launch {
            try {
                val res = apiClient.invokeAccordV62(
                    kind, label, mldsaUsbPath, identityRef = identityRef, userPin = userPin, modulePath = modulePath,
                )
                val id = res.invocationId.orEmpty()
                if (kind == "halt") {
                    when (res.latched) {
                        true -> _notice.value = LocalizationHelper.getString("mobile.accord_halt_raised_notice", mapOf("id" to id))
                        false -> _notice.value = LocalizationHelper.getString("mobile.accord_halt_recorded_not_in_force", mapOf("id" to id))
                        null -> {
                            haltAcceptedUnreadable()
                            return@launch
                        }
                    }
                } else {
                    _notice.value = LocalizationHelper.getString("mobile.accord_drill_sent_notice", mapOf("id" to id))
                }
                refresh()
            } catch (e: Exception) {
                handleHolderFailure(
                    e, verb,
                    if (kind == "halt") "mobile.accord_halt_no_answer" else "mobile.accord_drill_no_answer",
                    Reread.HALT,
                )
            } finally {
                _busy.value = false
            }
        }
    }

    /**
     * **Post an announce** — a single-holder `notify` message (threshold 1; holder
     * action, owner session). The node signs the notify (binding [message] to the
     * payload hash) with its resolved local holder signer, gossips it, and surfaces
     * it in the announcements list. It NEVER halts.
     */
    fun initiateAnnounce(
        message: String,
        holderKeyId: String,
        mldsaUsbPath: String,
        userPin: String?,
        modulePath: String? = null,
    ) {
        if (_busy.value) return
        val text = message.trim()
        if (text.isBlank()) {
            _error.value = "Enter an announcement message first."
            return
        }
        if (!requireHolderInputs(holderKeyId, mldsaUsbPath, userPin)) return
        _busy.value = true
        _error.value = null
        _notice.value = null
        viewModelScope.launch {
            try {
                val res = apiClient.initiateAnnounce(text, holderKeyId, mldsaUsbPath, userPin, modulePath = modulePath)
                _notice.value = if (res.posted) {
                    "Announcement posted to the mesh."
                } else {
                    "Announcement submitted."
                }
                refresh()
            } catch (e: Exception) {
                handleHolderFailure(e, "announce", "mobile.accord_announce_no_answer", Reread.EVENTS)
            } finally {
                _busy.value = false
            }
        }
    }

    private val _admitSavedTo = MutableStateFlow<String?>(null)
    val admitSavedTo: StateFlow<String?> = _admitSavedTo.asStateFlow()

    /** The owner's nodes (key_ids) — the admit-node target picker's options. */
    private val _ownedNodes = MutableStateFlow<List<String>>(emptyList())
    val ownedNodes: StateFlow<List<String>> = _ownedNodes.asStateFlow()

    /** The selected target node resolved to its hybrid pubkeys (from the local
     *  directory) — so the card auto-fills both pubkeys instead of a manual paste. */
    private val _resolvedTarget = MutableStateFlow<ResolvedTarget?>(null)
    val resolvedTarget: StateFlow<ResolvedTarget?> = _resolvedTarget.asStateFlow()

    data class ResolvedTarget(val keyId: String, val ed25519: String, val mldsa: String)

    /**
     * Resolve a selected owned node to its Ed25519 + ML-DSA-65 pubkeys via the LOCAL
     * directory (`GET /v1/federation/peers/{key_id}`) — no manual paste. A node
     * whose row is missing its ML-DSA half (a legacy bookmark) can't be admitted
     * until re-claimed (0.5.75 writes hybrid-complete rows).
     */
    fun resolveTargetNode(keyId: String) {
        _resolvedTarget.value = null
        if (keyId.isBlank()) return
        viewModelScope.launch {
            try {
                val peer = apiClient.getFederationPeer(keyId).peer
                val ml = peer.pubkeyMlDsa65Base64
                if (ml.isNullOrBlank()) {
                    _error.value =
                        "$keyId has no ML-DSA key in the directory yet — re-claim it first."
                } else {
                    _resolvedTarget.value = ResolvedTarget(keyId, peer.pubkeyEd25519Base64, ml)
                }
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[resolveTargetNode] ${errorForLog(e)}")
                _error.value = "Couldn't load $keyId's keys: ${e.message}"
            }
        }
    }

    /**
     * **Admit a node to the trust root** (CIRISServer#140 / CIRISVerify#162). The
     * local accord holder RE-OPENS their YubiKey + USB-wrapped ML-DSA and
     * scrub-signs the target node's registration (+ emits their own
     * `steward,accord_holder` anchor); the node writes the **admission records** to
     * a predictable outbox path (surfaced as [admitSavedTo]) so they can travel to a
     * REMOTE target, which adopts them itself. They are **not** the seed and must not
     * be handed to persist as one — the seed is the `GenesisBundle` the genesis
     * ceremony writes to `<home>/mesh-genesis.json`.
     * The app sends NO crypto — the YubiKey touch IS consent.
     */
    fun admitNode(
        holderKeyId: String,
        mldsaUsbPath: String,
        targetKeyId: String,
        targetEd25519Base64: String,
        targetMlDsa65Base64: String,
        userPin: String?,
        modulePath: String? = null,
    ) {
        if (_busy.value) return
        _busy.value = true
        _error.value = null
        _notice.value = null
        _admitSavedTo.value = null
        viewModelScope.launch {
            try {
                val res = apiClient.admitNode(
                    holderKeyId = holderKeyId,
                    mldsaUsbPath = mldsaUsbPath,
                    targetKeyId = targetKeyId,
                    targetEd25519Base64 = targetEd25519Base64,
                    targetMlDsa65Base64 = targetMlDsa65Base64,
                    userPin = userPin,
                    modulePath = modulePath,
                )
                _admitSavedTo.value = res.savedTo
                _notice.value =
                    "Admitted $targetKeyId — admission records saved to ${res.savedTo}."
                refresh()
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[admitNode] ${errorForLog(e)}")
                val msg = e.message.orEmpty()
                _error.value = when {
                    msg.contains("401") || msg.contains("403") ->
                        "Sign in as the owner on this node first."
                    msg.contains("501") || msg.contains("NotSupported", ignoreCase = true) ->
                        "This build lacks pkcs11 — admit-node needs the YubiKey signer."
                    else -> "Couldn't admit the node: ${e.message}"
                }
            } finally {
                _busy.value = false
            }
        }
    }

    // ── Canonical servers (CIRISServer#164) ─────────────────────────────────
    // A canonical server is a mesh-seed anchor: a node an accord holder scrub-signed
    // AND flagged `canonical`. Mirrors the admit-node section (same YubiKey + USB
    // scrub) plus an OPTIONAL bootstrap transport address.

    private val _canonicalServers =
        MutableStateFlow<List<ai.ciris.mobile.shared.models.federation.CanonicalServerDto>>(emptyList())
    val canonicalServers: StateFlow<List<ai.ciris.mobile.shared.models.federation.CanonicalServerDto>> =
        _canonicalServers.asStateFlow()

    private val _canonicalSavedTo = MutableStateFlow<String?>(null)
    val canonicalSavedTo: StateFlow<String?> = _canonicalSavedTo.asStateFlow()

    /**
     * The pretty-printed co-scrub JSON from the LAST propose (`partial`) or cosign
     * (`advanced`, when still short of quorum) — surfaced with Copy / Save-to-file so
     * the operator can hand the partial to the next holder without pulling it off disk.
     * Null when there's nothing to export (fresh screen, or a cosign that conferred).
     */
    private val _lastCoscrubJson = MutableStateFlow<String?>(null)
    val lastCoscrubJson: StateFlow<String?> = _lastCoscrubJson.asStateFlow()

    /** Dismiss the export affordance (Copy / Save) after the operator is done with it. */
    fun clearLastCoscrubJson() {
        _lastCoscrubJson.value = null
    }

    private val coscrubJson = Json { prettyPrint = true }

    /** Pretty-print a raw co-scrub payload for the clipboard / a saved file. */
    private fun prettyCoscrub(el: JsonElement?): String? =
        el?.let { runCatching { coscrubJson.encodeToString(JsonElement.serializer(), it) }.getOrNull() }

    /** Public pretty-printer for a pending co-scrub's `partial` (Copy op on the card). */
    fun exportPartial(el: JsonElement): String = prettyCoscrub(el) ?: el.toString()

    /**
     * The canonical co-scrubs (CIRISServer#174) this node holds that are still short
     * of the family m-of-n — arrived via accord gossip OR minted here by [proposeCanonical].
     * Each carries the full partial (`SignedKeyRecord` JSON) so [cosignCanonical] can
     * submit it verbatim. Refreshed on screen entry ([loadPendingCoscrubs]) + after ops.
     */
    private val _pendingCoscrubs = MutableStateFlow<List<PendingCoscrubDto>>(emptyList())
    val pendingCoscrubs: StateFlow<List<PendingCoscrubDto>> = _pendingCoscrubs.asStateFlow()

    /** The selected canonical target resolved to its hybrid pubkeys (mirrors
     *  [resolvedTarget]; separate so it doesn't collide with the admit-node picker). */
    private val _canonicalResolvedTarget = MutableStateFlow<ResolvedTarget?>(null)
    val canonicalResolvedTarget: StateFlow<ResolvedTarget?> = _canonicalResolvedTarget.asStateFlow()

    /** The withdrawn / superseded canonical servers audit log. */
    private val _canonicalWithdrawals =
        MutableStateFlow<List<ai.ciris.mobile.shared.models.federation.CanonicalWithdrawalDto>>(emptyList())
    val canonicalWithdrawals:
        StateFlow<List<ai.ciris.mobile.shared.models.federation.CanonicalWithdrawalDto>> =
        _canonicalWithdrawals.asStateFlow()

    /**
     * A canonical row the operator picked to **replace / update**: the form is
     * pre-filled with this record's key_id + both pubkeys + current IP so the
     * operator edits the IP and re-submits [addCanonicalServer] (a 1-of-N re-mint
     * that embeds the updated IP in a fresh scrubbed record). Consumed + cleared by
     * the screen (which seeds its local form state + scrolls to the add form).
     */
    data class CanonicalReplaceSeed(
        val keyId: String,
        val ed25519: String,
        val mldsa: String,
        val ip: String,
    )

    private val _canonicalReplaceTarget = MutableStateFlow<CanonicalReplaceSeed?>(null)
    val canonicalReplaceTarget: StateFlow<CanonicalReplaceSeed?> = _canonicalReplaceTarget.asStateFlow()

    /** Reload the canonical-servers roster (also refreshed on [refresh]). */
    fun loadCanonicalServers() {
        viewModelScope.launch {
            try {
                _canonicalServers.value = apiClient.listCanonicalServers().servers
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[loadCanonicalServers] ${errorForLog(e)}")
            }
        }
    }

    /**
     * **Select an existing canonical server to replace / update.** Seeds the
     * add-canonical form with the row's key_id + both pubkeys (as the resolved
     * target — no owned-node re-pick needed) and its current IP, so the operator
     * only edits the IP and re-submits. A row missing its ML-DSA half can't be
     * replaced in-app (re-mint it from the owned-nodes picker instead).
     */
    fun selectCanonicalForReplace(
        server: ai.ciris.mobile.shared.models.federation.CanonicalServerDto,
    ) {
        val ml = server.pubkeyMlDsa65Base64
        if (ml.isNullOrBlank()) {
            _error.value =
                "${server.keyId} has no ML-DSA key in its record — re-mint it from the owned-nodes picker instead."
            return
        }
        val ip = server.transportHints?.firstOrNull { it.kind == "ip" }?.destination.orEmpty()
        _canonicalResolvedTarget.value = ResolvedTarget(server.keyId, server.pubkeyEd25519Base64, ml)
        _canonicalReplaceTarget.value = CanonicalReplaceSeed(server.keyId, server.pubkeyEd25519Base64, ml, ip)
    }

    /** Clear the replace seed once the screen has consumed it into its form. */
    fun clearCanonicalReplaceSeed() {
        _canonicalReplaceTarget.value = null
    }

    /**
     * **Withdraw a canonical server** (CIRISServer#164). DESTRUCTIVE — needs a
     * 2-of-3 accord proposal (a second/third holder must co-sign); a lone holder
     * cannot complete it. [proposalDigest] names the authorizing accord proposal.
     */
    fun withdrawCanonical(keyId: String, proposalDigest: String) {
        if (_busy.value) return
        if (proposalDigest.isBlank()) {
            _error.value = "Enter the 2-of-3 accord proposal digest first."
            return
        }
        _busy.value = true
        _error.value = null
        _notice.value = null
        viewModelScope.launch {
            try {
                val res = apiClient.withdrawCanonical(keyId, proposalDigest)
                _notice.value = if (res.withdrawn) {
                    "Withdrew $keyId from the trust root."
                } else {
                    "Withdrawal recorded for $keyId — awaiting the 2-of-3 quorum."
                }
                refresh()
                loadCanonicalServers()
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[withdrawCanonical] ${errorForLog(e)}")
                val msg = e.message.orEmpty()
                _error.value = when {
                    msg.contains("401") || msg.contains("403") ->
                        "Sign in as the owner on this node first."
                    else -> "Couldn't withdraw the canonical server: ${e.message}"
                }
            } finally {
                _busy.value = false
            }
        }
    }

    /**
     * Resolve a selected owned node to its Ed25519 + ML-DSA-65 pubkeys for the
     * canonical-add picker (mirrors [resolveTargetNode]). A node whose row is
     * missing its ML-DSA half can't be made canonical until re-claimed.
     */
    fun resolveCanonicalTarget(keyId: String) {
        _canonicalResolvedTarget.value = null
        if (keyId.isBlank()) return
        viewModelScope.launch {
            try {
                val peer = apiClient.getFederationPeer(keyId).peer
                val ml = peer.pubkeyMlDsa65Base64
                if (ml.isNullOrBlank()) {
                    _error.value =
                        "$keyId has no ML-DSA key in the directory yet — re-claim it first."
                } else {
                    _canonicalResolvedTarget.value = ResolvedTarget(keyId, peer.pubkeyEd25519Base64, ml)
                }
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[resolveCanonicalTarget] ${errorForLog(e)}")
                _error.value = "Couldn't load $keyId's keys: ${e.message}"
            }
        }
    }

    /**
     * **Add a canonical server** (CIRISServer#164). The local accord holder RE-OPENS
     * their YubiKey + USB-wrapped ML-DSA and scrub-signs the target node's
     * registration, ALSO flagging it `canonical` so it becomes a mesh anchor; the
     * node writes the holder-signed **admission records** to a predictable outbox
     * path (surfaced as [canonicalSavedTo]) — the transport for a REMOTE target,
     * which adopts them itself. Those records are **not** the seed and must not be
     * handed to persist as one: the seed is the `GenesisBundle` the genesis
     * ceremony writes to `<home>/mesh-genesis.json`.
     * An OPTIONAL bootstrap transport ([transportKind] + [destination]) is recorded
     * as the canonical server's address. The app sends NO crypto — the touch IS consent.
     */
    fun addCanonicalServer(
        holderKeyId: String,
        mldsaUsbPath: String,
        targetKeyId: String,
        targetEd25519Base64: String,
        targetMlDsa65Base64: String,
        userPin: String?,
        transportKind: String? = null,
        destination: String? = null,
        modulePath: String? = null,
    ) {
        if (_busy.value) return
        _busy.value = true
        _error.value = null
        _notice.value = null
        _canonicalSavedTo.value = null
        viewModelScope.launch {
            try {
                val res = apiClient.addCanonicalServer(
                    holderKeyId = holderKeyId,
                    mldsaUsbPath = mldsaUsbPath,
                    targetKeyId = targetKeyId,
                    targetEd25519Base64 = targetEd25519Base64,
                    targetMlDsa65Base64 = targetMlDsa65Base64,
                    userPin = userPin,
                    transportKind = transportKind?.takeIf { it.isNotBlank() },
                    destination = destination?.takeIf { it.isNotBlank() },
                    modulePath = modulePath,
                )
                // NOT the seed — these are the holder-signed admission records, the
                // transport for a remote target. The seed is the GenesisBundle the
                // ceremony writes to <home>/mesh-genesis.json. Telling the operator
                // to "hand it to persist to bake" here pointed at the wrong file.
                _canonicalSavedTo.value = res.admissionRecordsPath
                _notice.value =
                    "Added canonical server ${res.canonicalKeyId}" +
                        (res.admissionRecordsPath?.let { " — admission records saved to $it." } ?: ".")
                refresh()
                loadCanonicalServers()
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[addCanonicalServer] ${errorForLog(e)}")
                val msg = e.message.orEmpty()
                _error.value = when {
                    msg.contains("401") || msg.contains("403") ->
                        "Sign in as the owner on this node first."
                    msg.contains("501") || msg.contains("NotSupported", ignoreCase = true) ->
                        "This build lacks pkcs11 — add-canonical needs the YubiKey signer."
                    else -> "Couldn't add the canonical server: ${e.message}"
                }
            } finally {
                _busy.value = false
            }
        }
    }

    /** Reload the pending canonical co-scrubs (also refreshed on [refresh]). */
    fun loadPendingCoscrubs() {
        viewModelScope.launch {
            try {
                _pendingCoscrubs.value = apiClient.listPendingCoscrubs()
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[loadPendingCoscrubs] ${errorForLog(e)}")
            }
        }
    }

    /**
     * **Propose a canonical server (co-scrub scrub #1)** (CIRISServer#174). The local
     * accord holder RE-OPENS their YubiKey + USB-wrapped ML-DSA and scrub-signs the
     * target as `canonical`; the resulting 1-scrub partial does NOT yet confer canonical
     * (m-of-n). The node saves + gossips it to accord peers — hand / gossip it to the next
     * holder to [cosignCanonical]. Refreshes the canonical roster + pending list after.
     */
    fun proposeCanonical(
        holderKeyId: String,
        mldsaUsbPath: String,
        targetKeyId: String,
        targetEd25519Base64: String,
        targetMlDsa65Base64: String,
        userPin: String?,
        transportKind: String? = null,
        destination: String? = null,
        modulePath: String? = null,
    ) {
        if (_busy.value) return
        _busy.value = true
        _error.value = null
        _notice.value = null
        _canonicalSavedTo.value = null
        viewModelScope.launch {
            try {
                val res = apiClient.proposeCanonicalServer(
                    holderKeyId = holderKeyId,
                    mldsaUsbPath = mldsaUsbPath,
                    targetKeyId = targetKeyId,
                    targetEd25519Base64 = targetEd25519Base64,
                    targetMlDsa65Base64 = targetMlDsa65Base64,
                    userPin = userPin,
                    transportKind = transportKind?.takeIf { it.isNotBlank() },
                    destination = destination?.takeIf { it.isNotBlank() },
                    modulePath = modulePath,
                )
                _canonicalSavedTo.value = res.savedTo
                _lastCoscrubJson.value = prettyCoscrub(res.partial)
                _notice.value =
                    "Proposed a co-scrub for ${res.targetKeyId} (${res.distinctScrubCount} scrub) — " +
                        "gossiped to ${res.gossipedTo} peer(s). Hand / gossip it to the next holder to cosign."
                loadCanonicalServers()
                loadPendingCoscrubs()
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[proposeCanonical] ${errorForLog(e)}")
                val msg = e.message.orEmpty()
                _error.value = when {
                    msg.contains("401") || msg.contains("403") ->
                        "Sign in as the owner on this node first."
                    msg.contains("501") || msg.contains("NotSupported", ignoreCase = true) ->
                        "This build lacks pkcs11 — propose needs the YubiKey signer."
                    else -> "Couldn't propose the canonical server: ${e.message}"
                }
            } finally {
                _busy.value = false
            }
        }
    }

    /**
     * **Cosign a canonical co-scrub** (CIRISServer#174). THIS holder (e.g. B1) RE-OPENS
     * their YubiKey + USB ML-DSA and appends their scrub to [partial] over the
     * BYTE-IDENTICAL envelope. [partial] MUST be the verbatim `SignedKeyRecord` from a
     * pending entry OR a pasted partial — it is submitted UNCHANGED so the canonical
     * bytes match. At the family m-of-n the record is conferred; else it stays partial
     * (surfaced) for the next holder. Refreshes the canonical roster + pending list.
     */
    fun cosignCanonical(
        holderKeyId: String,
        mldsaUsbPath: String,
        userPin: String?,
        partial: kotlinx.serialization.json.JsonElement,
        modulePath: String? = null,
    ) {
        if (_busy.value) return
        _busy.value = true
        _error.value = null
        _notice.value = null
        _canonicalSavedTo.value = null
        viewModelScope.launch {
            try {
                val res = apiClient.cosignCanonicalServer(
                    holderKeyId = holderKeyId,
                    mldsaUsbPath = mldsaUsbPath,
                    partial = partial,
                    userPin = userPin,
                    modulePath = modulePath,
                )
                _canonicalSavedTo.value = res.savedTo
                // Conferred → nothing left to hand on; still short → export the advanced partial.
                _lastCoscrubJson.value = if (res.conferred) null else prettyCoscrub(res.advanced)
                _notice.value = if (res.conferred) {
                    "Cosigned — canonical CONFERRED for ${res.targetKeyId} at the family quorum (${res.distinctScrubCount} scrubs)."
                } else {
                    "Cosigned ${res.targetKeyId} (${res.distinctScrubCount} scrubs) — still short of the family quorum. " +
                        "Gossiped to ${res.gossipedTo} peer(s); hand / gossip it to the next holder."
                }
                loadCanonicalServers()
                loadPendingCoscrubs()
                refresh()
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[cosignCanonical] ${errorForLog(e)}")
                val msg = e.message.orEmpty()
                _error.value = when {
                    msg.contains("401") || msg.contains("403") ->
                        "Sign in as the owner on this node first."
                    msg.contains("501") || msg.contains("NotSupported", ignoreCase = true) ->
                        "This build lacks pkcs11 — cosign needs the YubiKey signer."
                    msg.contains("already signed", ignoreCase = true) ->
                        "This holder has already scrubbed this record — a distinct holder must cosign."
                    else -> "Couldn't cosign the co-scrub: ${e.message}"
                }
            } finally {
                _busy.value = false
            }
        }
    }

    /**
     * **Bless a batch of CI-worker keys (co-scrub scrub #1)**. The BATCH twin of
     * [proposeCanonical]: the local accord holder RE-OPENS their YubiKey + USB-wrapped
     * ML-DSA and scrub-signs EVERY [targets] node key in one ceremony (roles are set
     * `infra:attest` server-side — the app sends no roles). Each 1-scrub partial gossips
     * to the other holders' devices to cosign toward the family m-of-n. Refreshes the
     * canonical roster + pending list after. The app holds NO keys — the touch is consent.
     */
    fun proposeCiKeys(
        holderKeyId: String,
        mldsaUsbPath: String,
        userPin: String?,
        targets: List<CiKeyTargetInput>,
        modulePath: String? = null,
    ) {
        if (_busy.value) return
        if (targets.isEmpty()) {
            _error.value = "Paste at least one CI worker's ed25519 + ML-DSA pubkeys first."
            return
        }
        _busy.value = true
        _error.value = null
        _notice.value = null
        _canonicalSavedTo.value = null
        viewModelScope.launch {
            try {
                val res = apiClient.proposeCiKeys(holderKeyId, mldsaUsbPath, userPin, targets, modulePath = modulePath)
                _notice.value =
                    "Proposed co-scrubs for ${res.results.size} CI worker key(s). " +
                        "Hand / gossip the partials to the next holder to cosign."
                loadCanonicalServers()
                loadPendingCoscrubs()
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[proposeCiKeys] ${errorForLog(e)}")
                val msg = e.message.orEmpty()
                _error.value = when {
                    msg.contains("401") || msg.contains("403") ->
                        "Sign in as the owner on this node first."
                    msg.contains("501") || msg.contains("NotSupported", ignoreCase = true) ->
                        "This build lacks pkcs11 — propose needs the YubiKey signer."
                    else -> "Couldn't propose the CI worker keys: ${e.message}"
                }
            } finally {
                _busy.value = false
            }
        }
    }

    /**
     * **Cosign a batch of CI-worker co-scrubs**. The BATCH twin of [cosignCanonical]:
     * THIS holder RE-OPENS their YubiKey + USB ML-DSA and appends their scrub to EVERY
     * [partials] `SignedKeyRecord` over the BYTE-IDENTICAL envelope. Each partial MUST be
     * verbatim (a pending entry's `partial` or a pasted one) — submitted UNCHANGED so the
     * canonical bytes match. At the family m-of-n each record is conferred. Refreshes.
     */
    fun cosignCiKeys(
        holderKeyId: String,
        mldsaUsbPath: String,
        userPin: String?,
        partials: List<JsonElement>,
        modulePath: String? = null,
    ) {
        if (_busy.value) return
        if (partials.isEmpty()) {
            _error.value = "No co-scrub partials to cosign."
            return
        }
        _busy.value = true
        _error.value = null
        _notice.value = null
        _canonicalSavedTo.value = null
        viewModelScope.launch {
            try {
                val res = apiClient.cosignCiKeys(holderKeyId, mldsaUsbPath, userPin, partials, modulePath = modulePath)
                val conferred = res.results.count { it.conferred }
                _notice.value =
                    "Cosigned ${res.results.size} CI worker key(s) — $conferred conferred at the family quorum."
                loadCanonicalServers()
                loadPendingCoscrubs()
                refresh()
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[cosignCiKeys] ${errorForLog(e)}")
                val msg = e.message.orEmpty()
                _error.value = when {
                    msg.contains("401") || msg.contains("403") ->
                        "Sign in as the owner on this node first."
                    msg.contains("501") || msg.contains("NotSupported", ignoreCase = true) ->
                        "This build lacks pkcs11 — cosign needs the YubiKey signer."
                    else -> "Couldn't cosign the CI worker keys: ${e.message}"
                }
            } finally {
                _busy.value = false
            }
        }
    }

    /**
     * **Supersede a canonical server** (CIRISServer#174). DESTRUCTIVE / 2-of-3: admits
     * the successor [newRecord] (a full A1-scrubbed `SignedKeyRecord`) BEFORE tombstoning
     * [oldKeyId], so the canonical set is never momentarily empty. [proposalDigest] names
     * the authorizing accord proposal (persist re-tallies it). [newRecord] rides verbatim.
     */
    fun supersedeCanonical(
        oldKeyId: String,
        newRecord: kotlinx.serialization.json.JsonElement,
        proposalDigest: String,
    ) {
        if (_busy.value) return
        if (proposalDigest.isBlank()) {
            _error.value = "Enter the 2-of-3 accord proposal digest first."
            return
        }
        _busy.value = true
        _error.value = null
        _notice.value = null
        viewModelScope.launch {
            try {
                val res = apiClient.supersedeCanonical(oldKeyId, newRecord, proposalDigest)
                _notice.value = if (res.superseded) {
                    "Superseded $oldKeyId${res.successor?.let { " → $it" } ?: ""}."
                } else {
                    "Supersede recorded for $oldKeyId — awaiting the 2-of-3 quorum."
                }
                refresh()
                loadCanonicalServers()
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[supersedeCanonical] ${errorForLog(e)}")
                val msg = e.message.orEmpty()
                _error.value = when {
                    msg.contains("401") || msg.contains("403") ->
                        "Sign in as the owner on this node first."
                    else -> "Couldn't supersede the canonical server: ${e.message}"
                }
            } finally {
                _busy.value = false
            }
        }
    }

    // ── Re-mint existing trust root → portable genesis (FSD/MESH_GENESIS.md) ──
    // Steps 1–2 reuse [proposeCanonical] / [cosignCanonical] (the same m-of-n
    // co-scrub, pre-filled from the remint source); only the pre-fill roster and
    // the final produce are new.

    /** The re-mint pre-fill (holders + canonicals + quorum) — [loadRemintSource]. */
    private val _remintSource = MutableStateFlow<RemintSourceDto?>(null)
    val remintSource: StateFlow<RemintSourceDto?> = _remintSource.asStateFlow()


    /**
     * Load the re-mint pre-fill roster (called on sheet open): the full accord
     * holder roster (A1/B1/C1) + the existing canonical server(s) with their
     * `confers_infra_serve` state. C1 need not be present — its record rides here.
     */
    fun loadRemintSource() {
        viewModelScope.launch {
            try {
                _remintSource.value = apiClient.getGenesisRemintSource()
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[loadRemintSource] ${errorForLog(e)}")
                _error.value = "Couldn't load the re-mint source: ${e.message}"
            }
        }
    }

    // ── The portable mesh-genesis SEED ceremony (propose → cosign) ────────────
    // Two accord holders — one YubiKey each — authorize ONE bundle. The bundle is
    // held VERBATIM as a raw JsonElement between the calls (never re-serialized
    // through a typed model), so unknown server fields survive the round-trip and
    // the authorized bytes stay byte-identical.

    /** The live seed ceremony — null until the first holder proposes. */
    private val _genesisSeed = MutableStateFlow<GenesisSeedState?>(null)
    val genesisSeed: StateFlow<GenesisSeedState?> = _genesisSeed.asStateFlow()

    /** Drop the ceremony state (sheet closed / a fresh seed started). */
    fun clearGenesisSeed() {
        _genesisSeed.value = null
    }

    /**
     * Fold one propose / cosign response into the resumable ceremony state, unioning
     * the holder who just signed with whoever the bundle itself declares as having
     * authorized (so a bundle carried in from another device still hides its own
     * signers from the cosign picker).
     */
    private fun applyGenesisSeed(
        res: ai.ciris.mobile.shared.models.federation.GenesisSeedResponse,
        signedBy: String,
    ) {
        val fromBundle = genesisSeedDisplay(res.bundle).authorizedKeyIds
        val previous = _genesisSeed.value?.authorizedKeyIds.orEmpty()
        _genesisSeed.value = GenesisSeedState(
            bundle = res.bundle,
            prettyJson = prettyCoscrub(res.bundle) ?: res.bundle.toString(),
            authorizationsHave = res.authorizationsHave,
            authorizationsNeeded = res.authorizationsNeeded,
            complete = res.complete,
            authorizedKeyIds = (previous + fromBundle + signedBy.trim())
                .filter { it.isNotBlank() }
                .distinct(),
            // Sticky: once any step re-blessed the canonical, the whole ceremony did.
            serveNodeReblessed = res.serveNodeReblessed ||
                (_genesisSeed.value?.serveNodeReblessed ?: false),
            // NODE VENDOR DRIFT #32 (restored after the 2.9.28 re-vendor dropped it):
            // dropping this read the server's "this bundle is INVALID" verdict as
            // "it is merely short of signatures", and the card sent the operator
            // to fetch more holders for a seed no signature could ever repair.
            //
            // NOT sticky — the opposite of serveNodeReblessed. This is the
            // CURRENT verdict on the CURRENT bundle: a later step that fixes the
            // bundle must clear it, or the card would keep telling the operator
            // the seed is unrepairable after it stopped being so.
            blockedBy = res.blockedBy,
            // The CURRENT response's facts, not sticky: each step answers for its
            // own bundle, and only the completing step carries the last four.
            fingerprint = res.fingerprint,
            nodeTrustsRoot = res.nodeTrustsRoot,
            trustEdgeError = res.trustEdgeError,
            seedPath = res.seedPath,
            seedSaveError = res.seedSaveError,
        )
    }

    /**
     * **Propose the portable seed** (ceremony step 2 — the FIRST holder). The holder
     * RE-OPENS their YubiKey + USB-wrapped ML-DSA; the node mints and signs the seed's
     * charter + grant over the existing roster and the [serveKeyId] canonical node.
     * The returned bundle is held VERBATIM for [cosignGenesis]. The app holds NO keys.
     */
    fun proposeGenesis(
        holderKeyId: String,
        mldsaUsbPath: String,
        userPin: String?,
        serveKeyId: String,
        ip: String? = null,
        modulePath: String? = null,
    ) {
        if (_busy.value) return
        if (serveKeyId.isBlank()) {
            _error.value = "Select the canonical serve node the seed will carry first."
            return
        }
        _busy.value = true
        _error.value = null
        _notice.value = null
        viewModelScope.launch {
            try {
                val res = apiClient.proposeGenesis(
                    holderKeyId, mldsaUsbPath, userPin, serveKeyId, ip, modulePath = modulePath,
                )
                applyGenesisSeed(res, holderKeyId)
                _notice.value =
                    "Proposed the seed — ${res.authorizationsHave} of ${res.authorizationsNeeded} " +
                        "authorization(s). Hand the device to the next holder to cosign."
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[proposeGenesis] ${errorForLog(e)}")
                val msg = e.message.orEmpty()
                _error.value = when {
                    msg.contains("401") || msg.contains("403") ->
                        "Sign in as the owner on this node first."
                    msg.contains("501") || msg.contains("NotSupported", ignoreCase = true) ->
                        "This build lacks pkcs11 — propose needs the YubiKey signer."
                    else -> "Couldn't propose the seed: ${e.message}"
                }
            } finally {
                _busy.value = false
            }
        }
    }

    /**
     * **Cosign the portable seed** (ceremony step 3 — the SECOND holder). Authorizes
     * the SAME held bundle on a DISTINCT holder's YubiKey; the bundle is submitted
     * verbatim. Repeat until the server reports `complete`. The node REJECTS a holder
     * who has already authorized this bundle — the picker never offers one.
     */
    fun cosignGenesis(
        holderKeyId: String,
        mldsaUsbPath: String,
        userPin: String?,
        modulePath: String? = null,
    ) {
        if (_busy.value) return
        val seed = _genesisSeed.value
        if (seed == null) {
            _error.value = "Propose the seed with the first holder before cosigning."
            return
        }
        _busy.value = true
        _error.value = null
        _notice.value = null
        viewModelScope.launch {
            try {
                val res = apiClient.cosignGenesis(
                    holderKeyId, mldsaUsbPath, userPin, seed.bundle, modulePath = modulePath,
                )
                applyGenesisSeed(res, holderKeyId)
                _notice.value = if (res.complete) {
                    "The seed is authorized (${res.authorizationsHave} of ${res.authorizationsNeeded}) — " +
                        "save it, then compare the fingerprint out of band before anyone attaches it."
                } else {
                    "Cosigned the seed — ${res.authorizationsHave} of ${res.authorizationsNeeded} " +
                        "authorization(s). Another holder must still authorize."
                }
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[cosignGenesis] ${errorForLog(e)}")
                val msg = e.message.orEmpty()
                _error.value = when {
                    msg.contains("401") || msg.contains("403") ->
                        "Sign in as the owner on this node first."
                    msg.contains("501") || msg.contains("NotSupported", ignoreCase = true) ->
                        "This build lacks pkcs11 — cosign needs the YubiKey signer."
                    msg.contains("already", ignoreCase = true) ->
                        "That holder has already authorized this seed — a DISTINCT holder must cosign."
                    else -> "Couldn't cosign the seed: ${e.message}"
                }
            } finally {
                _busy.value = false
            }
        }
    }

    // ── The family's version chain — GET /v1/accord/family/history ────────────
    // (CIRISServer src/accord.rs:2355). Not loopback-gated and not owner-gated: the
    // supersede audit is readable from wherever the card is. A failed read is its
    // own state, never an empty chain.

    private val _familyHistory = MutableStateFlow<FamilyHistoryState>(FamilyHistoryState.Loading)
    val familyHistory: StateFlow<FamilyHistoryState> = _familyHistory.asStateFlow()

    fun loadFamilyHistory() {
        _familyHistory.value = FamilyHistoryState.Loading
        viewModelScope.launch {
            _familyHistory.value = try {
                FamilyHistoryState.Loaded(
                    apiClient.getAccordFamilyHistory().versions
                        .map { ai.ciris.mobile.shared.models.federation.familyVersionView(it) }
                        .sortedByDescending { it.version },
                )
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[loadFamilyHistory] ${errorForLog(e)}")
                FamilyHistoryState.Failed(ai.ciris.mobile.shared.models.federation.trustRootFailure(e))
            }
        }
    }

    /** Surface a client-side error (e.g. a malformed pasted co-scrub partial). */
    fun showError(message: String) {
        _error.value = message
    }

    /** Surface a client-side notice / error from the UI (e.g. a copy / save result). */
    fun setExternalNotice(message: String, error: Boolean = false) {
        if (error) {
            _error.value = message
        } else {
            _notice.value = message
        }
    }

    fun clearMessages() {
        _error.value = null
        _notice.value = null
    }
}
