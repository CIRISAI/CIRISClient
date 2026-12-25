package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.declinedBecause
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.federation.AccordFamilyDto
import ai.ciris.mobile.shared.models.federation.AccordHolderDto
import ai.ciris.mobile.shared.models.federation.AccordHaltStatusResponse
import ai.ciris.mobile.shared.models.federation.AccordHistoryEventDto
import ai.ciris.mobile.shared.models.federation.AccordInvocationDto
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.platform.PlatformLogger
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * How one read of the card went. "None" is drawn only for [ANSWERED]: a read the
 * node refused (an HTTP answer that is not a list), one that failed, one this
 * node does not serve, or a roster the node has not judged yet ([NOT_JUDGED], 0.6),
 * is never drawn as an empty answer.
 */
enum class AccordRead { ASKING, ANSWERED, NOT_ON_NODE, NOT_JUDGED, REFUSED, FAILED }

/**
 * Drives the **Accord** screen — the HUMANITY_ACCORD constitutional surface
 * (CIRISServer #41): whether a halt is in force, the holders, what waits for
 * another holder's voice, and the accord's history. A holder's two acts from
 * here are a **drill** and a **halt**.
 *
 * No-crypto posture (mirrors Delegations): the app drives the LOCAL node only
 * with the owner session and holds NO keys. A drill and a halt just POST — the
 * node signs on the holder's own hardware, and the touch is the consent.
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
     * True from a halt or drill whose outcome this device did not say (no answer, or a 200 that can't be read)
     * until the halt read answers. While true no halt or drill is offered again: it may already have been recorded.
     */
    val haltOutcomeUnknown: StateFlow<Boolean> = _haltOutcomeUnknown.asStateFlow()

    private val _heldBackKey = MutableStateFlow<String?>(null)
    /** Why neither is offered while [haltOutcomeUnknown], by its key: the sentence the page said it with. */
    val heldBackKey: StateFlow<String?> = _heldBackKey.asStateFlow()

    /** From here until the halt read answers no halt and no drill is offered; [sentenceKey] is what the page says about it. */
    private fun holdBack(sentenceKey: String) {
        _heldBackKey.value = sentenceKey
        _haltOutcomeUnknown.value = true
    }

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

    private val _history = MutableStateFlow<List<AccordHistoryEventDto>>(emptyList())
    /** The accord's rows as this device lists them, newest first. Empty until [historyRead] is answered. */
    val history: StateFlow<List<AccordHistoryEventDto>> = _history.asStateFlow()

    private val _historyRead = MutableStateFlow(AccordRead.ASKING)
    /** How the read of [history] went. */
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
                PlatformLogger.w(TAG, "[firstLoad] ${e.message}")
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
                PlatformLogger.w(TAG, "[refresh] ${e.message}")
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
            PlatformLogger.w(TAG, "[refresh] family: ${e.message}")
            _familyRead.value = if (e is NodeRefusal) AccordRead.REFUSED else AccordRead.FAILED
            if (_familyRead.value == AccordRead.FAILED) failure = failure ?: e
        }
        // Always read: an earlier failure must not skip the roster and pending reads.
        val rosterFailure = readRosterAndPending()
        failure = failure ?: rosterFailure
        val historyFailure = readEvents()
        failure = failure ?: historyFailure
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
            PlatformLogger.w(TAG, "[refresh] halt-status: ${e.message}")
            _haltRead.value = AccordRead.FAILED
            e
        }
    }

    /** The accord's history, which never keeps an earlier answer. Returns the failure; a refusal is not one. */
    private suspend fun readEvents(): Exception? {
        letGoOfHistory()
        return try {
            val events = apiClient.listAccordEvents()
            val rows = events?.events
            // A device answers with every row, or it has no such route: an answer without them was not one about the history.
            if (events != null && rows == null) {
                throw IllegalStateException("the accord's history came without its rows")
            }
            _history.value = rows.orEmpty().asReversed()
            _historyRead.value = if (rows == null) AccordRead.NOT_ON_NODE else AccordRead.ANSWERED
            null
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "[refresh] events: ${e.message}")
            _historyRead.value = refusedOrFailed(e)
            e.takeIf { _historyRead.value == AccordRead.FAILED }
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
            PlatformLogger.w(TAG, "[refresh] holders: ${e.message}")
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
            PlatformLogger.w(TAG, "[refresh] invocations: ${e.message}")
            _pendingRead.value = refusedOrFailed(e)
            if (_pendingRead.value == AccordRead.FAILED) failure = failure ?: e
        }
        return failure
    }

    /**
     * A drill and a halt sign on the holder's YubiKey via the node — both need the
     * holder key + USB folder + PIN. Guard up front with a clear message rather than
     * letting the node 400/501.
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

    /**
     * A holder act that did not succeed. A refusal the node typed with an id (or any
     * 4xx, or 501) is a refusal: nothing was recorded, and it is drawn as such. No
     * answer at all (a timeout, a dropped connection, a 5xx with no id) is NOT a
     * refusal: whether the row was recorded is not known, so say that and read the
     * halt again. No halt and no drill is offered until that read answers.
     */
    private suspend fun handleHolderFailure(e: Exception, verb: String, noAnswerKey: String) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        // A refusal's detail can name the holder's token label: log its status and id only.
        PlatformLogger.w(
            TAG,
            if (e is NodeRefusal) "[$verb] refused status=${e.statusCode} reason_id=${e.reasonId ?: "<none>"}"
            else "[$verb] ${e.message}",
        )
        if (!isNoAnswer(e)) {
            _error.value = holderActionError(e)
            return
        }
        val said = LocalizationHelper.getString(noAnswerKey)
        _error.value = said
        holdBack(noAnswerKey)
        readHalt()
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
     * **Initiate a drill** — a NON-BINDING rehearsal of a halt's delivery (holder
     * action; requires the owner session). The node builds + signs the drill on the
     * holder's own hardware; the app sends no crypto. It NEVER halts. [invocationId]
     * names the drill on a 0.5 node; a later one mints the id itself.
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
                handleHolderFailure(e, "run a drill", "mobile.accord_drill_no_answer")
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
                handleHolderFailure(e, "raise a halt", "mobile.accord_halt_no_answer")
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
        holdBack("mobile.accord_halt_accepted_reading")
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
                )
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
                PlatformLogger.w(TAG, "[loadFamilyHistory] ${e.message}")
                FamilyHistoryState.Failed(ai.ciris.mobile.shared.models.federation.trustRootFailure(e))
            }
        }
    }
}
