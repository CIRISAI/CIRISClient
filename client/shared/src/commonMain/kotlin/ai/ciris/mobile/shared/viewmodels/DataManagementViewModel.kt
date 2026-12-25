package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.platform.answerForLog
import ai.ciris.mobile.shared.models.federation.FederationConsentScopes

import ai.ciris.mobile.shared.api.AccordSettingsData
import ai.ciris.mobile.shared.api.AdapterLoadResult
import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.CaptureSetting
import ai.ciris.mobile.shared.api.CaptureWrite
import ai.ciris.mobile.shared.api.TraceCaptureWire
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.api.LensDeletionResult
import ai.ciris.mobile.shared.api.LensIdentifierData
import ai.ciris.mobile.shared.api.ResetAccountResult
import ai.ciris.mobile.shared.api.WipeSigningKeyResult
import ai.ciris.mobile.shared.auth.WipedNode
import ai.ciris.mobile.shared.auth.forgetWipedNode
import ai.ciris.mobile.shared.models.federation.LocalPeerState
import ai.ciris.mobile.shared.platform.AppRestarter
import ai.ciris.mobile.shared.platform.EnvFileUpdater
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.servedEverywhere
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * What the lens-traces card offers when it holds no accord settings. Pure, so
 * the rule is pinned in a test: "Enable" is offered only on an AFFIRMATIVE
 * adapter-not-loaded answer (the route's 404) — never over a read that failed,
 * and never over one that was not made.
 */
sealed interface AccordOffer {
    /** Settings were read; the card shows them. */
    data object Loaded : AccordOffer
    /** The accord route answered 404: the adapter is not loaded. Offer Enable. */
    data object EnableAdapter : AccordOffer
    /** The read failed (or never got as far as the accord route): say so. */
    data class Failure(val failure: ai.ciris.mobile.shared.ui.screens.ReadFailure) : AccordOffer
    /** Not read yet. */
    data object Unread : AccordOffer
}

fun accordOfferOf(
    settings: AccordSettingsData?,
    failure: ai.ciris.mobile.shared.ui.screens.ReadFailure?,
): AccordOffer = when {
    settings != null -> AccordOffer.Loaded
    failure is ai.ciris.mobile.shared.ui.screens.ReadFailure.NotOnThisNode -> AccordOffer.EnableAdapter
    failure != null -> AccordOffer.Failure(failure)
    else -> AccordOffer.Unread
}

/** An act whose outcome is not known because no answer came. */
enum class UnknownActKind { RESET_ACCOUNT, WIPE_KEY }

/** What the re-read after a no-answer act says. */
enum class UnknownActRead {
    /** The read is under way. */
    READING,
    /** The read shows the act went through (setup is asked for again; the key id changed). */
    HAPPENED,
    /** The read shows it did not happen (still set up; the same key id). */
    NOT_HAPPENED,
    /** The read could not be made, or could not tell: still not known. */
    UNREADABLE,
}

/** [keyBefore] is the node key id read BEFORE the act, for the wipe's comparison. */
data class UnknownAct(val kind: UnknownActKind, val read: UnknownActRead, val keyBefore: String? = null) {
    /** The acts stay locked until a read has shown this one did NOT happen: a retry could act twice. */
    val locksActs: Boolean get() = read != UnknownActRead.NOT_HAPPENED
}

/**
 * ViewModel for the Data Management screen.
 * Handles DSAR self-service for local data and CIRISLens trace deletion.
 */
class DataManagementViewModel(
    private val apiClient: CIRISApiClient,
    private val secureStorage: SecureStorage,
    private val envFileUpdater: EnvFileUpdater,
    /** `GET /v1/my-data/lens-identifier`. The client's by default; a test's fake fails it. */
    readLensIdentifier: (suspend () -> LensIdentifierData)? = null,
    /** `GET /v1/my-data/accord-settings`. */
    readAccordSettings: (suspend () -> AccordSettingsData)? = null,
    /**
     * Forget the wiped node in the node switcher (CIRISClient#87). `CIRISApp`
     * passes [NodeSwitcherViewModel.forgetWipedNode]; the default does nothing.
     */
    private val forgetNodeProfiles: (WipedNode) -> Unit = {},
    /**
     * Forget what this app keeps for a setup or session that ended ([ai.ciris.mobile.shared.auth.forgetEndedSession]).
     * `CIRISApp` passes it over this app's own storage; the default does nothing, so no test clears a real one.
     */
    private val forgetSession: suspend (everything: Boolean) -> Unit = {},
    /** The wiped node's `key_id`, read BEFORE the wipe. Its public NodeCode by default. */
    readNodeKeyId: (suspend () -> String?)? = null,
    /** Delete the persisted session token. [SecureStorage.deleteAccessToken] by default. */
    deleteStoredToken: (suspend () -> Result<Unit>)? = null,
    /** `POST /v1/system/data/wipe-signing-key`. The client's by default. */
    callWipeSigningKey: (suspend () -> WipeSigningKeyResult)? = null,
    /** `POST /v1/system/data/reset-account`. The client's by default. */
    callResetAccount: (suspend () -> ResetAccountResult)? = null,
    /** The check after the restart ([ResetCheck]); secure storage and `GET /v1/auth/me` by default. */
    resetCheckOverride: ResetCheck? = null,
    /** Which mesh the node is on, read at call time. Capture is the node's switch on `EDITION_2` only. */
    private val edition: () -> NodeEdition = { NodeEdition.UNKNOWN },
    /** The node's base URL, read at call time (the owner session writes `traces.capture` there). */
    private val nodeUrl: () -> String = { CIRISApiClient.LOCAL_NODE_URL },
    /** `GET {nodeUrl}/v1/config/traces.capture`. The client's by default. */
    readNodeCapture: (suspend (String) -> CaptureSetting)? = null,
    /** `PUT {nodeUrl}/v1/config/traces.capture {value}`. The client's by default. */
    writeNodeCapture: (suspend (String, Boolean) -> CaptureWrite)? = null,
    /** `GET /v1/setup/status` -> `setup_required`, for the re-read after a reset that got no answer. The client's by default. */
    readSetupRequired: (suspend () -> Boolean)? = null,
    /** `DELETE /v1/my-data/lens-traces`. The client's by default. */
    callDeleteLensTraces: (suspend (String?) -> LensDeletionResult)? = null,
    /** `PUT /v1/my-data/accord-settings`. The client's by default. */
    writeAccordSettings: (suspend (Boolean?, String?, NodeEdition) -> ai.ciris.mobile.shared.api.AccordSettingsUpdateResult)? = null,
    /** `GET /v1/federation/peers?canonical_only=true`. The client's by default. */
    readCanonicalPeers: (suspend () -> List<LocalPeerState>)? = null,
    /** `POST /v1/system/adapters/ciris_accord_metrics`: load the adapter with consent given. The client's by default. */
    loadAccordAdapter: (suspend () -> AdapterLoadResult)? = null,
) : ViewModel() {

    private val canonicalPeersReader: suspend () -> List<LocalPeerState> =
        readCanonicalPeers ?: { apiClient.listFederationPeers(canonicalOnly = true).peers }
    private val accordAdapterLoader: suspend () -> AdapterLoadResult =
        loadAccordAdapter ?: {
            // Load adapter with consent_given=true and persist=true
            apiClient.loadAdapterWithConfig(
                adapterType = "ciris_accord_metrics",
                config = mapOf("consent_given" to true, "trace_level" to "detailed"),
                persist = true,
            )
        }

    private val lensTracesDeleter: suspend (String?) -> LensDeletionResult =
        callDeleteLensTraces ?: { r -> apiClient.deleteLensTraces(r) }
    private val setupRequiredReader: suspend () -> Boolean =
        readSetupRequired ?: { apiClient.getSetupStatus().data.setup_required }
    private val nodeCaptureReader: suspend (String) -> CaptureSetting =
        readNodeCapture ?: { url -> apiClient.getTraceCapture(nodeUrl = url) }
    private val nodeCaptureWriter: suspend (String, Boolean) -> CaptureWrite =
        writeNodeCapture ?: { url, v -> apiClient.putTraceCapture(v, nodeUrl = url) }
    private val accordSettingsWriter: suspend (Boolean?, String?, NodeEdition) -> ai.ciris.mobile.shared.api.AccordSettingsUpdateResult =
        writeAccordSettings ?: { c, l, e -> apiClient.updateAccordSettings(consentGiven = c, traceLevel = l, edition = e) }

    private val nodeKeyIdReader: suspend () -> String? =
        readNodeKeyId ?: { runCatching { apiClient.getNodeCode().keyId }.getOrNull() }
    /** The check after the restart: a first run, and the old session refused (CSD-039). */
    val resetCheck: ResetCheck = resetCheckOverride
        ?: ResetCheck(
            SecureResetCheckStore(secureStorage),
            sessionAccepted = { session -> apiClient.sessionLiveness(session) },
            claimed = { apiClient.signinClaimed() },
        )

    private val storedTokenDeleter: suspend () -> Result<Unit> =
        deleteStoredToken ?: { secureStorage.deleteAccessToken() }
    private val wipeSigningKeyCall: suspend () -> WipeSigningKeyResult =
        callWipeSigningKey ?: { apiClient.wipeSigningKey(reason = "User requested complete identity wipe from Data Management") }
    private val resetAccountCall: suspend () -> ResetAccountResult =
        callResetAccount ?: { apiClient.resetAccount(reason = "User requested reset from Data Management") }

    private val lensIdentifierReader: suspend () -> LensIdentifierData =
        readLensIdentifier ?: { apiClient.getLensIdentifier() }
    private val accordSettingsReader: suspend () -> AccordSettingsData =
        readAccordSettings ?: { apiClient.getAccordSettings() }

    companion object {
        private const val TAG = "DataManagementVM"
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

    // ========== State Flows ==========

    /** The page's read is out. Before the first one is asked the page is idle, and that is not loading ([wasAsked]). */
    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    /** Whether the page was ever read. Until then there is nothing to draw, and nothing to say is missing. */
    private val _wasAsked = MutableStateFlow(false)
    val wasAsked: StateFlow<Boolean> = _wasAsked.asStateFlow()

    /** Why the page's own read (the lens identifier) gave nothing. Only a read writes it: an act that failed says so on its own line. */
    private val _pageFailure = MutableStateFlow<ReadFailure?>(null)
    val pageFailure: StateFlow<ReadFailure?> = _pageFailure.asStateFlow()

    /** The page's read. A new one ends the one before it, so that an answer to an earlier press or visit can't land in this one. */
    private var readJob: Job? = null

    private val _lensIdentifier = MutableStateFlow<LensIdentifierData?>(null)
    val lensIdentifier: StateFlow<LensIdentifierData?> = _lensIdentifier.asStateFlow()

    /**
     * What the capture switch IS: the node's `traces.capture` row on edition 2
     * (404 is off), else the agent's `federation_consents.capture`; on 0.5.x the
     * agent's `consent_given`. NOT_KNOWN is its own value and is drawn as such,
     * never as off or as on. Never `local_consent_revoked`.
     */
    private val _capture = MutableStateFlow(CaptureSetting.NOT_KNOWN)
    val capture: StateFlow<CaptureSetting> = _capture.asStateFlow()

    /**
     * How the last change of the capture setting ended, whichever way it was made: the device's switch, the AI
     * assistant's on edition 1, or Enable. A no and no answer are two different lines, on the sharing card, and neither
     * is the page's read error. Null until one is made, and after one the AI assistant took: the read then shows it.
     */
    private val _captureWrite = MutableStateFlow<CaptureWrite?>(null)
    val captureWrite: StateFlow<CaptureWrite?> = _captureWrite.asStateFlow()

    /** The agent has answered 409 `capture_switch_is_node_config`: from then on the node is where capture is read. */
    private var sawNodeConfig = false

    /**
     * An act that got NO answer (wipe the key, reset the account): whether it was done is
     * not known, and the re-read says what it can. Null when none is pending.
     */
    private val _unknownAct = MutableStateFlow<UnknownAct?>(null)
    val unknownAct: StateFlow<UnknownAct?> = _unknownAct.asStateFlow()

    private val _captureWriting = MutableStateFlow(false)
    val captureWriting: StateFlow<Boolean> = _captureWriting.asStateFlow()

    private val _accordSettings = MutableStateFlow<AccordSettingsData?>(null)
    val accordSettings: StateFlow<AccordSettingsData?> = _accordSettings.asStateFlow()

    /**
     * Why the accord-settings read produced nothing, when it did (CSD-039 §2).
     * `accord-settings` is the AGENT's route: a bare 404 is a host without it
     * (a node running without an agent, or an agent whose accord adapter is
     * not loaded), and the card must say which rather than draw "Enable" over
     * a read nobody got. Null after a successful read.
     */
    private val _accordFailure = MutableStateFlow<ai.ciris.mobile.shared.ui.screens.ReadFailure?>(null)
    val accordFailure: StateFlow<ai.ciris.mobile.shared.ui.screens.ReadFailure?> = _accordFailure.asStateFlow()

    // The canonical CIRIS community peer — the directed counterparty of the
    // traces-consent object. None until the lens federates as a peer
    // (lenscore 1.0); the card renders a graceful "federation pending" state.
    private val _communityPeer = MutableStateFlow<CommunityPeerRead>(CommunityPeerRead.NotAsked)
    val communityPeer: StateFlow<CommunityPeerRead> = _communityPeer.asStateFlow()

    /** What a refused Start over or Erase everything answered ([actRefusal]). Never a read's failure ([pageFailure]). */
    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    /**
     * A Start over or an Erase everything that the device did, after which this app could not go on by itself. Which of
     * the two, so that the page can say what to do now. Kept through a refresh: only opening the app again ends it.
     */
    private val _stoppedAfter = MutableStateFlow<UnknownActKind?>(null)
    val stoppedAfter: StateFlow<UnknownActKind?> = _stoppedAfter.asStateFlow()

    // Deletion state
    private val _isDeletingLensTraces = MutableStateFlow(false)
    val isDeletingLensTraces: StateFlow<Boolean> = _isDeletingLensTraces.asStateFlow()

    private val _lensDeletionResult = MutableStateFlow<LensDeletionResult?>(null)
    val lensDeletionResult: StateFlow<LensDeletionResult?> = _lensDeletionResult.asStateFlow()

    /**
     * A Start over or Erase everything the node REFUSED (CSD-039 section 1.1): nothing was cleared, so nothing restarts
     * and no check after a restart is due. [errorMessage] holds the same refusal for the callers that read it.
     */
    private val _actRefusal = MutableStateFlow<ActRefusal?>(null)
    val actRefusal: StateFlow<ActRefusal?> = _actRefusal.asStateFlow()

    // Reset state (soft reset - preserves signing key)
    private val _isResetting = MutableStateFlow(false)
    val isResetting: StateFlow<Boolean> = _isResetting.asStateFlow()

    private val _resetSuccess = MutableStateFlow(false)
    val resetSuccess: StateFlow<Boolean> = _resetSuccess.asStateFlow()

    // Wipe signing key state (DANGER - destroys the key)
    private val _isWipingSigningKey = MutableStateFlow(false)
    val isWipingSigningKey: StateFlow<Boolean> = _isWipingSigningKey.asStateFlow()

    private val _wipeSigningKeySuccess = MutableStateFlow(false)
    val wipeSigningKeySuccess: StateFlow<Boolean> = _wipeSigningKeySuccess.asStateFlow()

    /**
     * A reset or wipe the node did, whose answer named files it could not remove (`data.not_removed`, CIRISServer
     * 0.7.6). The screen says "these stayed" before the app restarts; [continueAfterLeftover] goes on.
     */
    private val _leftover = MutableStateFlow<ActOutcome?>(null)
    val leftover: StateFlow<ActOutcome?> = _leftover.asStateFlow()
    private var afterLeftover: (suspend () -> Unit)? = null

    /** The person has read what stayed: go on to the restart the act would have made. */
    fun continueAfterLeftover() {
        val next = afterLeftover
        afterLeftover = null
        _leftover.value = null
        if (next != null) {
            // The person may have read for longer than a hold lasts.
            ai.ciris.mobile.shared.backend.BackendHold.hold()
            viewModelScope.launch { next() }
        }
    }

    // Legacy aliases for backwards compatibility
    val isFactoryResetting: StateFlow<Boolean> = _isResetting
    val factoryResetSuccess: StateFlow<Boolean> = _resetSuccess

    /**
     * Erasing an agent's traces on this node, and checking the agent's deletion
     * receipts (CSD-039 §3). Its own class so it tests without a live client.
     */
    val erasure = DataErasureController(
        ApiDataErasureBackend(apiClient), viewModelScope,
        rereadAfterErase = { refresh() },
    )

    init {
        logDebug("init", "DataManagementViewModel created")
    }

    /**
     * The page opened. A visit starts with what the last one said gone, and asks anew. Kept: a reset or a wipe that nobody
     * answered, because it locks both until a read shows that it didn't happen. An act that is still out is left alone.
     */
    fun enter() {
        _captureWrite.value = null
        _lensDeletionResult.value = null
        erasure.clearTraceErasure()
        erasure.clearReceiptCheck()
        refresh()
    }

    /**
     * Load lens identifier and accord settings.
     */
    fun refresh() {
        val method = "refresh"
        logInfo(method, "Refreshing data management info")

        readJob?.cancel()
        _wasAsked.value = true
        _isLoading.value = true
        _pageFailure.value = null
        _errorMessage.value = null
        _actRefusal.value = null
        // Nothing of the last answer is held while this one is out.
        _lensIdentifier.value = null
        _accordSettings.value = null
        _accordFailure.value = null
        _capture.value = CaptureSetting.NOT_KNOWN
        _communityPeer.value = CommunityPeerRead.NotAsked

        readJob = viewModelScope.launch {
            try {
                // Load lens identifier (shows agent hash and trace count)
                val lensData = lensIdentifierReader()
                _lensIdentifier.value = lensData
                logInfo(method, "Lens identifier loaded: hash=${lensData.agentIdHash.take(8)}..., " +
                        "tracesSent=${lensData.tracesSent}")

                // Also load accord settings for more detailed info
                try {
                    logDebug(method, "Fetching accord settings...")
                    val accordData = accordSettingsReader()
                    _accordSettings.value = accordData
                    _accordFailure.value = null
                    logInfo(method, "Accord settings loaded: " +
                            "level=${accordData.traceLevel}, eventsSent=${accordData.eventsSent}, " +
                            "agentIdHash=${accordData.agentIdHash.take(8)}...")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // The accord adapter may not be loaded (the "Enable" button), or
                    // this host may not serve the route at all. Both are kept, typed.
                    _accordSettings.value = null
                    _accordFailure.value = ReadFailure.of(e)
                    logWarn(method, "Accord settings not available (adapter not loaded?): ${errorForLog(e)}")
                }

                // The capture switch. On edition 2 it is the node's row; asked of the
                // node with the owner session, and a read that does not come back is
                // NOT_KNOWN (404 is the one answer that is off).
                // An agent that already said "this is node config" (409) is a 0.6 agent
                // whatever the edition read says: the node is asked and its row is drawn.
                val ed = if (sawNodeConfig && edition() != NodeEdition.EDITION_1) NodeEdition.EDITION_2 else edition()
                val nodeRead: CaptureSetting? = if (ed == NodeEdition.EDITION_2) {
                    try {
                        nodeCaptureReader(nodeUrl())
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        CaptureSetting.NOT_KNOWN
                    }
                } else null
                _capture.value = TraceCaptureWire.settingOf(
                    ed, nodeRead, lensData.captureOnAgent, _accordSettings.value?.consentGiven ?: lensData.consentGiven,
                    agentReportsCapture = lensData.federationConsentsPresent,
                )
                logInfo(method, "Capture setting: ${_capture.value} edition=$ed")

                // Organic surface: the canonical CIRIS community peer (the directed
                // counterparty for the traces-consent object). None named is an answer
                // ("pending"); a read that failed is not that answer, and says so.
                if (readsCommunityPeer(ed)) {
                    _communityPeer.value = try {
                        CommunityPeerRead.Answered(canonicalPeersReader().firstOrNull { it.canonical })
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        logDebug(method, "Canonical community peer could not be read: ${errorForLog(e)}")
                        CommunityPeerRead.Failed
                    }
                }

            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logError(method, "Failed to load data: ${errorForLog(e)}")
                // Every device answers this read, so a 404 is a failure and not "it isn't here".
                _pageFailure.value = ReadFailure.of(e).servedEverywhere()
                // The lens read failed BEFORE the accord route was asked, so
                // this card has no accord answer at all. Recorded as a failed
                // read for the card — never left null, which drew "Enable"
                // over a read nobody made (Codex, PR #126). The page's own reason,
                // and a failure on a 404 too: that 404 is the lens route's, not the
                // affirmative adapter-not-loaded answer Enable requires.
                _accordSettings.value = null
                _accordFailure.value = _pageFailure.value
            }
            // Not in a `finally`: a read that was ended by a newer one must not say that the newer one is done.
            _isLoading.value = false
        }
    }

    /**
     * Request deletion of CIRISLens traces.
     * This is an irreversible GDPR Article 17 self-service operation.
     */
    fun deleteLensTraces(reason: String? = null) {
        val method = "deleteLensTraces"
        logInfo(method, "Requesting deletion of CIRISLens traces")

        viewModelScope.launch {
            _isDeletingLensTraces.value = true
            _lensDeletionResult.value = null
            _errorMessage.value = null

            try {
                val result = lensTracesDeleter(reason)
                _lensDeletionResult.value = result

                if (result.success) {
                    logInfo(method, "Deletion request accepted: " +
                            "lensAccepted=${result.lensRequestAccepted}")
                    // Refresh to show updated state
                    refresh()
                } else if (result.noAnswer) {
                    // No answer: the request may have been filed. Not drawn as a refusal;
                    // the page is read again so what it now says is drawn.
                    logWarn(method, "lens-traces deletion got no answer: not known whether it was filed")
                    refresh()
                } else if (result.status == ai.ciris.mobile.shared.ui.screens.LENS_NOT_SENT) {
                    logInfo(method, "Nothing was sent: the AI assistant can't ask other machines")
                } else {
                    // Said once, on the sharing card, with the answer's own reason (the result carries it).
                    logError(method, "Deletion request refused: ${result.refusal?.let(::errorForLog) ?: answerForLog(result.message)}")
                }

            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // Nothing readable came back: the request may have been filed.
                logError(method, "Failed to request deletion: ${e::class.simpleName}")
                _lensDeletionResult.value = LensDeletionResult(false, null, "error", "No answer", false, false, noAnswer = true)
                refresh()
            } finally {
                _isDeletingLensTraces.value = false
            }
        }
    }

    /**
     * Reset account - wipe local data but PRESERVE signing key.
     *
     * Now calls the admin-protected API endpoint which:
     * - Validates admin role
     * - Logs the operation for audit
     * - Clears data directory (preserving signing key)
     * - Deletes .env configuration
     *
     * @param onSuccess Callback before app restart
     */
    fun factoryReset(onSuccess: () -> Unit = {}) {
        val method = "factoryReset"
        logInfo(method, "Reset account - calling admin API (preserves signing key)")

        viewModelScope.launch {
            _isResetting.value = true
            _errorMessage.value = null
            _stoppedAfter.value = null
            _actRefusal.value = null
            _unknownAct.value = null

            val target = try {
                wipeTarget(identityDestroyed = false)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _isResetting.value = false
                return@launch
            }
            try {
                // Call the admin-protected API endpoint
                logInfo(method, "Calling /v1/system/data/reset-account API...")
                // The node ends itself a moment after it answers: the supervisor must not take that for a death.
                ai.ciris.mobile.shared.backend.BackendHold.hold()
                val result = try {
                    resetAccountCall()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ResetAccountResult(false, "No answer", false, noAnswer = true)
                }
                if (!result.success) ai.ciris.mobile.shared.backend.BackendHold.release()

                if (!result.success && result.reasonId == OWNERSHIP_END_FAILED) {
                    // Ending the ownership failed, so the node erased nothing: a refusal, however it was sent.
                    _isResetting.value = false
                    _actRefusal.value = ActRefusal(UnknownActKind.RESET_ACCOUNT, result.reasonId, result.message)
                    _errorMessage.value = result.message
                    return@launch
                }
                if (!result.success && result.answered) {
                    // The node answered that it did not complete: said so, and nothing restarts.
                    _isResetting.value = false
                    _leftover.value = ActOutcome(UnknownActKind.RESET_ACCOUNT, ActOutcomeState.NOT_COMPLETE, result.notRemoved, result.message, places = result.places.orEmpty())
                    return@launch
                }
                if (!result.success) {
                    _isResetting.value = false
                    if (result.noAnswer) {
                        // The node may have cleared its home. Said as unknown, then read.
                        logWarn(method, "reset-account got no answer: not known whether it was done")
                        noAnswerFrom(UnknownActKind.RESET_ACCOUNT, target.keyId)
                    } else {
                        logError(method, "API reset refused: status reason=${result.reasonId}")
                        _actRefusal.value = ActRefusal(UnknownActKind.RESET_ACCOUNT, result.reasonId, result.message)
                        _errorMessage.value = result.message
                    }
                    return@launch
                }

                logInfo(method, "API reset succeeded, signingKeyPreserved=${result.signingKeyPreserved}, not removed=${result.notRemoved.size}")
                // Checked after the restart, whatever the answer said: the session from before is held until then.
                runCatching { resetCheck.arm(UnknownActKind.RESET_ACCOUNT, apiClient.getAccessToken(), result.message, result.places.orEmpty()) }
                forgetWiped(target)
                val finish: suspend () -> Unit = {
                    _resetSuccess.value = true

                    // Invoke callback for any cleanup before restart
                    onSuccess()

                    // On desktop, resetSuccess triggers onResetSetup in CIRISApp
                    // which navigates to Startup → re-checks first-run → shows setup wizard.
                    // On mobile, we need a full process restart.
                    if (!ai.ciris.mobile.shared.platform.isDesktop()) {
                        // Small delay to let UI update
                        kotlinx.coroutines.delay(100)

                        // Restart the app completely
                        logInfo(method, "Triggering app restart...")
                        AppRestarter.restartApp()
                    } else {
                        logInfo(method, "Desktop: skipping process restart, UI state flow handles navigation")
                    }
                }
                if (result.notRemoved.isNotEmpty() || result.places.orEmpty().isNotEmpty() || result.reasonId == OWNERSHIP_NOT_ENDED) {
                    // What stayed is said before the restart, which would take it off the screen.
                    _isResetting.value = false
                    afterLeftover = finish
                    _leftover.value = ActOutcome(
                        UnknownActKind.RESET_ACCOUNT, stateOf(result.finishesOnRestart && result.notRemoved.isNotEmpty()), result.notRemoved, result.message,
                        places = result.places.orEmpty(), ownershipKept = result.reasonId == OWNERSHIP_NOT_ENDED,
                    )
                } else {
                    finish()
                }

            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                logError(method, "Failed to reset after the answer: ${e::class.simpleName}")
                _stoppedAfter.value = UnknownActKind.RESET_ACCOUNT
                _isResetting.value = false
            }
        }
    }

    /**
     * An act got no answer: say it is not known, then read what can show the result
     * (the node's key id for a wipe, `setup_required` for a reset) and keep what the
     * read says. While it is pending, or while it cannot say the act did not happen,
     * the acts stay locked: a retry could act twice.
     */
    private suspend fun noAnswerFrom(kind: UnknownActKind, keyBefore: String?) {
        _unknownAct.value = UnknownAct(kind, UnknownActRead.READING, keyBefore)
        rereadUnknownActNow()
    }

    /** "Read it again" on the no-answer line. */
    fun rereadUnknownAct() {
        if (_unknownAct.value == null) return
        viewModelScope.launch {
            val cur = _unknownAct.value ?: return@launch
            _unknownAct.value = cur.copy(read = UnknownActRead.READING)
            rereadUnknownActNow()
        }
    }

    private suspend fun rereadUnknownActNow() {
        val cur = _unknownAct.value ?: return
        val read = try {
            when (cur.kind) {
                UnknownActKind.RESET_ACCOUNT ->
                    if (setupRequiredReader()) UnknownActRead.HAPPENED else UnknownActRead.NOT_HAPPENED
                UnknownActKind.WIPE_KEY -> {
                    val now = nodeKeyIdReader()?.takeIf { it.isNotBlank() }
                    when {
                        now == null || cur.keyBefore == null -> UnknownActRead.UNREADABLE
                        now == cur.keyBefore -> UnknownActRead.NOT_HAPPENED
                        else -> UnknownActRead.HAPPENED
                    }
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            UnknownActRead.UNREADABLE
        }
        logInfo("rereadUnknownAct", "${cur.kind} -> $read")
        _unknownAct.value = cur.copy(read = read)
    }

    /**
     * The node about to be wiped, identified BEFORE the wipe — afterwards its
     * key_id is gone (wipe-signing-key) and it may already be exiting. A failed
     * identity read leaves `keyId` null: nothing is then matched by key.
     */
    private suspend fun wipeTarget(identityDestroyed: Boolean): WipedNode =
        WipedNode(
            baseUrl = apiClient.baseUrl,
            keyId = runCatching { nodeKeyIdReader() }.getOrNull()?.takeIf { it.isNotBlank() },
            identityDestroyed = identityDestroyed,
        )

    /**
     * CIRISClient#87: the server cleared the node's home, not this app's secure
     * storage. Forget the session token (stored and live) and the switcher's
     * profile(s) for THAT node, before [onSuccess] and before a mobile restart,
     * so nothing is merged back on the next launch. The same call on every
     * platform; non-fatal — the wipe already happened.
     */
    private suspend fun forgetWiped(target: WipedNode) {
        forgetWipedNode(
            target,
            deleteStoredToken = storedTokenDeleter,
            clearLiveToken = { apiClient.clearAccessToken() },
            forgetProfiles = forgetNodeProfiles,
        )
        // Only for the CIRIS on this device: an act on somebody else's machine does not end what this device keeps.
        // The check due after the restart is kept through it.
        if (ai.ciris.mobile.shared.platform.isLoopbackUrl(target.baseUrl)) {
            runCatching { resetCheck.keepAcross { forgetSession(target.identityDestroyed) } }
                .onFailure { logWarn("forgetWiped", "the ended session could not all be forgotten: ${it::class.simpleName}") }
        }
    }

    /**
     * DANGER: Wipe the agent signing key.
     *
     * WARNING: irreversible. Anything that only this key can open is gone with it.
     *
     * Now calls the admin-protected API endpoint which:
     * - Validates admin role
     * - Logs the operation with CRITICAL severity for audit
     * - DESTROYS signing key
     * - Clears ALL data
     * - Deletes .env configuration
     *
     * @param onSuccess Callback before app restart
     */
    fun wipeSigningKey(onSuccess: () -> Unit = {}) {
        val method = "wipeSigningKey"
        logWarn(method, "DANGER: Calling API to wipe signing key - the key will be DESTROYED")

        viewModelScope.launch {
            _isWipingSigningKey.value = true
            _errorMessage.value = null
            _stoppedAfter.value = null
            _actRefusal.value = null
            _unknownAct.value = null

            try {
                // Call the admin-protected API endpoint
                logWarn(method, "Calling /v1/system/data/wipe-signing-key API...")
                val target = wipeTarget(identityDestroyed = true)
                ai.ciris.mobile.shared.backend.BackendHold.hold()
                val result = try {
                    wipeSigningKeyCall()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    WipeSigningKeyResult(false, "No answer", false, noAnswer = true)
                }
                if (!result.success) ai.ciris.mobile.shared.backend.BackendHold.release()

                if (!result.success && result.reasonId == OWNERSHIP_END_FAILED) {
                    // Ending the ownership failed, so the node erased nothing: a refusal, however it was sent.
                    _isWipingSigningKey.value = false
                    _actRefusal.value = ActRefusal(UnknownActKind.WIPE_KEY, result.reasonId, result.message)
                    _errorMessage.value = result.message
                    return@launch
                }
                if (!result.success && result.answered) {
                    _isWipingSigningKey.value = false
                    _leftover.value = ActOutcome(UnknownActKind.WIPE_KEY, ActOutcomeState.NOT_COMPLETE, result.notRemoved, result.message, places = result.places.orEmpty())
                    return@launch
                }
                if (!result.success) {
                    _isWipingSigningKey.value = false
                    if (result.noAnswer) {
                        // The key may be gone. Never "failed": not known, then read.
                        logWarn(method, "wipe-signing-key got no answer: not known whether the key was wiped")
                        noAnswerFrom(UnknownActKind.WIPE_KEY, target.keyId)
                    } else {
                        logError(method, "API wipe refused: reason=${result.reasonId}")
                        _actRefusal.value = ActRefusal(UnknownActKind.WIPE_KEY, result.reasonId, result.message)
                        _errorMessage.value = result.message
                    }
                    return@launch
                }

                logWarn(method, "API wipe succeeded, walletAccessDestroyed=${result.walletAccessDestroyed}, not removed=${result.notRemoved.size}")
                runCatching { resetCheck.arm(UnknownActKind.WIPE_KEY, apiClient.getAccessToken(), result.message, result.places.orEmpty()) }
                forgetWiped(target)
                val finish: suspend () -> Unit = {
                    _wipeSigningKeySuccess.value = true

                    // Invoke callback for any cleanup before restart
                    onSuccess()

                    if (!ai.ciris.mobile.shared.platform.isDesktop()) {
                        kotlinx.coroutines.delay(100)
                        logInfo(method, "Triggering app restart...")
                        AppRestarter.restartApp()
                    } else {
                        logInfo(method, "Desktop: skipping process restart, UI state flow handles navigation")
                    }
                }
                if (result.notRemoved.isNotEmpty() || result.places.orEmpty().isNotEmpty() || result.reasonId == OWNERSHIP_NOT_ENDED) {
                    _isWipingSigningKey.value = false
                    afterLeftover = finish
                    _leftover.value = ActOutcome(
                        UnknownActKind.WIPE_KEY, stateOf(result.finishesOnRestart && result.notRemoved.isNotEmpty()), result.notRemoved, result.message,
                        places = result.places.orEmpty(), ownershipKept = result.reasonId == OWNERSHIP_NOT_ENDED,
                    )
                } else {
                    finish()
                }

            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                logError(method, "Failed to wipe signing key after the answer: ${e::class.simpleName}")
                _stoppedAfter.value = UnknownActKind.WIPE_KEY
                _isWipingSigningKey.value = false
            }
        }
    }

    /**
     * Turn trace capture on or off. On edition 2 the switch is the NODE's: one
     * `PUT {nodeUrl}/v1/config/traces.capture {value}` with the owner session, and
     * nothing is sent to the agent's accord-settings (it would answer 409 to
     * `consent_given`). On any other edition the agent's accord-settings is asked
     * first; if it answers 409 `capture_switch_is_node_config` (an agent that has
     * moved the switch and a node edition not read), that is the answer "this is
     * set on the node" and the write goes there, never a failed save.
     *
     * How it ended is kept ([captureWrite]) and drawn; the switch then re-reads, so
     * what is drawn is what the node says, not what was asked.
     */
    fun setTraceCapture(on: Boolean) {
        val method = "setTraceCapture"
        logInfo(method, "Setting trace capture requested=$on")
        // [ORDER] trace_consent written from the post-config settings surface.
        logInfo(method, "[ORDER] trace_consent ${if (on) "OPT_IN" else "OPT_OUT"} via Data & Privacy → Send traces (settings path)")

        viewModelScope.launch {
            _captureWriting.value = true
            _captureWrite.value = null
            try {
                val ed = edition()
                var viaNode = ed == NodeEdition.EDITION_2
                if (!viaNode) {
                    val result = accordSettingsWriter(on, null, ed)
                    when {
                        result.captureRefusal != null -> {
                            logInfo(method, "agent says capture is node config switch=${result.captureRefusal.switch}")
                            sawNodeConfig = true
                            viaNode = true
                        }
                        result.success -> {
                            // The agent's own write on 0.5.x: nothing is said about the node.
                            logInfo(method, "Consent updated: ${result.changes}")
                        }
                        else -> {
                            logError(method, "Failed to update consent: ${result.refusal?.let(::errorForLog) ?: answerForLog(result.message)}")
                            _captureWrite.value = endedWithout(result.refusal, result.noAnswer)
                        }
                    }
                }
                if (viaNode) {
                    val w = try {
                        nodeCaptureWriter(nodeUrl(), on)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        CaptureWrite.NoAnswer
                    }
                    _captureWrite.value = w
                    logInfo(method, "node write: ${when (w) { is CaptureWrite.Done -> "done"; is CaptureWrite.Refused -> "refused status=${w.status} reason=${w.reasonId}"; CaptureWrite.NotServed -> "not served"; CaptureWrite.NoAnswer -> "no answer" }}")
                }
                refresh()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                logError(method, "Failed to update capture: ${e::class.simpleName}")
                _captureWrite.value = CaptureWrite.NoAnswer
                refresh()
            } finally {
                _captureWriting.value = false
            }
        }
    }

    /** A change of the setting that the AI assistant did not take: its no, or nothing readable. */
    private fun endedWithout(refusal: AnsweredError?, noAnswer: Boolean): CaptureWrite =
        if (noAnswer || refusal == null) CaptureWrite.NoAnswer else CaptureWrite.Refused(refusal.status, refusal.refusal.reasonId)

    // Loading adapter state
    private val _isLoadingAdapter = MutableStateFlow(false)
    val isLoadingAdapter: StateFlow<Boolean> = _isLoadingAdapter.asStateFlow()

    /**
     * Load the accord metrics adapter and enable consent.
     * This allows users to opt-in to CIRISAccord without using command line.
     */
    fun enableAccordMetrics() {
        val method = "enableAccordMetrics"
        logInfo(method, "Loading accord metrics adapter with consent enabled")

        viewModelScope.launch {
            _isLoadingAdapter.value = true
            _captureWrite.value = null

            try {
                val result = accordAdapterLoader()

                if (result.success) {
                    logInfo(method, "Accord metrics adapter loaded: ${result.adapterId}")
                    // CONSENT DRY: capture consent (adapter) alone leaves the
                    // federation grants missing — traces would seal but never
                    // ship (consent:replication) or be scorable (CC#46 analyze).
                    // Author them through the same owner-gated route the wizard
                    // uses; non-fatal (the status card surfaces any gap).
                    if (edition() == NodeEdition.EDITION_2) {
                        // 0.6: there is no canonical-peer grant to author (a fresh mesh lists no
                        // canonical server), and authorFederationConsent would fail on that lookup.
                        // The owner's consent to analysis is the sharing switch's act
                        // (POST /v1/self/consent/capacity-analysis, CSD-039), not Enable's.
                        logInfo(method, "[ORDER] federation_consent not authored on edition 2 (the sharing switch owns the grant)")
                    } else try {
                        val consentRaw = apiClient.authorFederationConsent()
                        logInfo(method, "[ORDER] federation_consent authored via data card (scope=" +
                            "${FederationConsentScopes.describe(FederationConsentScopes.TO_CANONICAL)} analyze=true): ${answerForLog(consentRaw)}")
                    } catch (e: Exception) {
                        logError(method, "[ORDER] federation_consent FAILED via data card (non-fatal): ${errorForLog(e)} — traces will not replicate until consent is authored")
                    }
                    // Refresh to show the new adapter state
                    refresh()
                } else {
                    logError(method, "Failed to load adapter: ${result.refusal?.let(::errorForLog) ?: answerForLog(result.message.orEmpty())}")
                    val ended = endedWithout(result.refusal, result.noAnswer)
                    _captureWrite.value = ended
                    // It may have been loaded: read what is so.
                    if (ended == CaptureWrite.NoAnswer) refresh()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logError(method, "Failed to load adapter: ${errorForLog(e)}")
                _captureWrite.value = CaptureWrite.NoAnswer
                refresh()
            } finally {
                _isLoadingAdapter.value = false
            }
        }
    }

    // ========== Utilities ==========

    fun clearError() {
        _errorMessage.value = null
    }

    fun clearDeletionResult() {
        _lensDeletionResult.value = null
    }

    fun clearFactoryResetSuccess() {
        _resetSuccess.value = false
    }

    fun clearWipeSigningKeySuccess() {
        _wipeSigningKeySuccess.value = false
    }
}

/** The read of the canonical community peer. That the device names none is its answer; that the read failed is not. */
sealed interface CommunityPeerRead {
    data object NotAsked : CommunityPeerRead

    /** [peer] null: the device answered, and names no canonical peer. */
    data class Answered(val peer: LocalPeerState?) : CommunityPeerRead
    data object Failed : CommunityPeerRead
}

/** Nothing that a server of edition 2 serves names a canonical peer for this person's traces, so none is read there (CSD-039 §6 O2). */
internal fun readsCommunityPeer(edition: NodeEdition): Boolean = edition != NodeEdition.EDITION_2

/** What a reset or wipe that answered is said to have left (CSD-039). */
enum class ActOutcomeState {
    /** `not_removed` names paths and `finishes_on_restart` is true: it finishes when CIRIS restarts; never "done". */
    FINISHES_ON_RESTART,

    /** `not_removed` names paths and the node will not finish them: these stayed. */
    STAYED,

    /** `success` false in an answer: the act did not complete. Nothing restarts. */
    NOT_COMPLETE,
}

private fun stateOf(finishesOnRestart: Boolean) =
    if (finishesOnRestart) ActOutcomeState.FINISHES_ON_RESTART else ActOutcomeState.STAYED

/**
 * A reset or wipe's answer, said before the restart: [paths] from `data.not_removed`, [detail] its message, never parsed.
 * [places]: `data.not_removed_places`, ids ([placesSaid] words them). [ownershipKept]: the data was erased and the
 * ownership of this device was not ended (`system_data.ownership_not_ended`, a hosted device without the owner's key):
 * one more line, never a failure.
 */
data class ActOutcome(
    val kind: UnknownActKind,
    val state: ActOutcomeState,
    val paths: List<String>,
    val detail: String,
    val places: List<String> = emptyList(),
    val ownershipKept: Boolean = false,
)

/** Refusal: the end of the ownership could not be signed, so nothing was erased (CIRISServer 0.7.7). */
const val OWNERSHIP_END_FAILED = "system_data.ownership_end_failed"

/** The data was erased and the ownership was not ended (CIRISServer 0.7.7). Not a failure. */
const val OWNERSHIP_NOT_ENDED = "system_data.ownership_not_ended"

/** The node said no to a reset or a wipe: its [reasonId] when it gave one, and what the client keeps of the answer. */
data class ActRefusal(val kind: UnknownActKind, val reasonId: String?, val detail: String)
