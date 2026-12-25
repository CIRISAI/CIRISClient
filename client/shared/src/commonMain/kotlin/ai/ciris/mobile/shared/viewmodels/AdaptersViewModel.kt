package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AdapterActionData
import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.RuntimeActionDeclined
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.PollPace
import ai.ciris.mobile.shared.models.AdapterDetailsData
import ai.ciris.mobile.shared.models.AgentRead
import ai.ciris.mobile.shared.models.ConfigSessionData
import ai.ciris.mobile.shared.models.ConfigStepResultData
import ai.ciris.mobile.shared.models.DiscoveredItemData
import ai.ciris.mobile.shared.models.formValues
import ai.ciris.mobile.shared.models.withoutSecrets
import ai.ciris.mobile.shared.platform.framesForLog
import ai.ciris.mobile.shared.ui.screens.AdapterAct
import ai.ciris.mobile.shared.ui.screens.AdapterActNote
import ai.ciris.mobile.shared.ui.screens.AdapterDetailRead
import ai.ciris.mobile.shared.ui.screens.AdapterItem
import ai.ciris.mobile.shared.ui.screens.NotDone
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Shared ViewModel for Adapters management
 * Uses CIRISApiClient for all API calls (centralized auth handling)
 *
 * It lives as long as the app, and what it holds belongs to one visit of the page: a visit starts with nothing read.
 *
 * Features:
 * - List all active adapters with status
 * - Reload adapters with new configuration
 * - Remove adapters from runtime
 * - Poll for adapter status updates
 * - Add an adapter, or open the configuration of one again ([wizard])
 */
class AdaptersViewModel(
    private val apiClient: CIRISApiClient,
    baseUrl: String = "http://127.0.0.1:8080"
) : ViewModel() {

    companion object {
        private const val TAG = "AdaptersViewModel"
        private const val POLL_INTERVAL_MS = 10000L

        /** How often a sign-in's session is read, and how long the person has for signing in. */
        private const val SIGN_IN_READ_MS = 1000L
        private const val SIGN_IN_WAIT_MS = 120_000L

        /** How often a device sign-in is asked for, and how long its code lives, when the AI assistant doesn't say. */
        private const val CODE_ASK_SECONDS = 5
        private const val CODE_LIVES_SECONDS = 900

        /** A step that is asked for what it shows, not answered: the scan of a discovery step, the options of a select step. */
        private val NOTHING = JsonObject(emptyMap())

        /** What an open row says about its adapter. A 404 with words is the adapter's own: it left between the list and the press. */
        internal fun detailOf(answer: Result<AdapterDetailsData>): AdapterDetailRead {
            val e = answer.exceptionOrNull() ?: return AdapterDetailRead.Read(answer.getOrThrow())
            if ((e as? AnsweredError)?.status == 404 && saidNo(e)) return AdapterDetailRead.Gone
            val failure = ReadFailure.of(e).withoutDetail()
            return AdapterDetailRead.NotRead(if (failure is ReadFailure.NotOnThisNode) ReadFailure.Failed(null) else failure)
        }

        /** What the list of types came to when it was not read. Its 403 is about the AI assistant's administrators. */
        internal fun typesNotRead(e: Throwable): AgentRead<Nothing> {
            val said = e as? AnsweredError
            return if (said?.status == 403 && said.refusal.reasonId == null) AgentRead.AdminOnly
            else AgentRead.Failed(ReadFailure.of(e).withoutDetail(), said)
        }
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

    private fun logException(method: String, e: Exception, context: String = "") {
        val contextStr = if (context.isNotEmpty()) " | Context: $context" else ""
        logError(method, "Exception: ${errorForLog(e)}$contextStr")
        logError(method, "Stack trace: ${framesForLog(e).take(500)}")
    }

    // State flows
    private val _adapters = MutableStateFlow<List<AdapterItem>>(emptyList())
    val adapters: StateFlow<List<AdapterItem>> = _adapters.asStateFlow()

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    /**
     * Why the last list read produced no list: the route is not on this host,
     * or the read failed. Null after a read that answered. The screen never
     * draws a failure as "No adapters yet" (CSD-020 §2).
     */
    private val _listFailure = MutableStateFlow<ReadFailure?>(null)
    val listFailure: StateFlow<ReadFailure?> = _listFailure.asStateFlow()

    /** What the last reload or removal came to when it was not done, until the next reload, the question before a removal, or a refresh. */
    private val _actNote = MutableStateFlow<AdapterActNote?>(null)
    val actNote: StateFlow<AdapterActNote?> = _actNote.asStateFlow()

    private val _operationInProgress = MutableStateFlow(false)
    val operationInProgress: StateFlow<Boolean> = _operationInProgress.asStateFlow()

    // Expansion state - for one visit of the page (not cleared on refresh)
    private val _expandedAdapterIds = MutableStateFlow<Set<String>>(emptySet())
    val expandedAdapterIds: StateFlow<Set<String>> = _expandedAdapterIds.asStateFlow()

    /** What each row that was opened says about its adapter, by its id. */
    private val _adapterDetails = MutableStateFlow<Map<String, AdapterDetailRead>>(emptyMap())
    val adapterDetails: StateFlow<Map<String, AdapterDetailRead>> = _adapterDetails.asStateFlow()

    private val _wizard = MutableStateFlow<AdaptersWizard?>(null)

    /** The wizard over the page; null while it is closed. */
    val wizard: StateFlow<AdaptersWizard?> = _wizard.asStateFlow()

    /** Counts what the person opened, left and closed in the wizard: an answer from before that changes nothing on the screen. */
    private var opening = 0
    private var typesRead: Job? = null
    private var signInWait: Job? = null

    /** One status read at a time: this poll's, or the wizard's own check ([checkOAuthOnResume]) beside it (CIRISClient#647). */
    private val oauthStatusRead = kotlinx.coroutines.sync.Mutex()
    private var oauthCheck: Job? = null

    /** The one coroutine that reads the list: asked for, and then again and again while the page is open. */
    private var pollingJob: Job? = null

    /** The reads of the rows that are open, by adapter. */
    private val detailReads = mutableMapOf<String, Job>()

    /** Counts the visits: what a press of an earlier one came to is not said on this one. */
    private var visit = 0
    private var onPage = false

    init {
        logInfo("init", "AdaptersViewModel initialized")
        // Don't auto-fetch in init - wait for token to be set via CIRISApp
    }

    /**
     * The page was opened: ask, and then again and again. It must have a session by then.
     */
    fun startPolling() {
        logInfo("startPolling", "Starting adapter polling (interval=${POLL_INTERVAL_MS}ms)")
        putBack()
        onPage = true
        fetchAdapters()
    }

    /**
     * The page was left. What was sent and not answered goes on; no read does.
     */
    fun stopPolling() {
        logInfo("stopPolling", "Stopping adapter polling")
        onPage = false
        putBack()
    }

    /** Nothing of a visit is kept but an act that is still out: that one is not cancelled, and none is sent beside it. */
    private fun putBack() {
        visit++
        pollingJob?.cancel()
        pollingJob = null
        _adapters.value = emptyList()
        _listFailure.value = null
        _isLoading.value = true
        _actNote.value = null
        _expandedAdapterIds.value = emptySet()
        letDetailsGo(detailReads.keys + _adapterDetails.value.keys)
        closeWizard()
    }

    /**
     * Refresh adapters list (manual trigger). Every open row asks again too.
     */
    fun refresh() {
        val method = "refresh"
        if (_isLoading.value || _operationInProgress.value) return
        logInfo(method, "Manual refresh triggered")
        _actNote.value = null
        letDetailsGo(_adapterDetails.value.keys)
        fetchAdapters()
        askOpenRows()
    }

    /**
     * Fetch adapters with loading indicator. A read that is out goes: it was asked before what this one is asked for.
     */
    fun fetchAdapters() {
        val method = "fetchAdapters"
        logDebug(method, "Fetching adapters with loading indicator")
        pollingJob?.cancel()
        _isLoading.value = true
        pollingJob = viewModelScope.launch {
            try {
                fetchAdaptersInternal()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logException(method, e)
            }
            _isLoading.value = false
            val pace = PollPace()
            while (isActive && onPage) {
                pace.pause(POLL_INTERVAL_MS)
                try {
                    fetchAdaptersInternal()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logError(method, "Polling failed: ${errorForLog(e)}")
                }
            }
        }
    }

    /**
     * Internal adapter fetch (used by polling and manual refresh)
     */
    private suspend fun fetchAdaptersInternal() {
        val method = "fetchAdaptersInternal"
        try {
            logDebug(method, "Calling apiClient.listAdapters()")
            val data = apiClient.listAdapters()
            logInfo(method, "Fetched ${data.totalCount} adapters (${data.runningCount} running), raw list size=${data.adapters.size}")
            data.adapters.forEachIndexed { index, adapter ->
                logInfo(method, "  [$index] id=${adapter.adapterId}, type=${adapter.adapterType}, running=${adapter.isRunning}")
            }

            val adapterItems = data.adapters.map { adapterStatus ->
                val statusText = if (adapterStatus.isRunning) "running" else "stopped"
                AdapterItem(
                    id = adapterStatus.adapterId,
                    name = adapterStatus.adapterType.replaceFirstChar { it.uppercase() },
                    type = adapterStatus.adapterType.uppercase(),
                    status = statusText,
                    isHealthy = adapterStatus.isRunning,
                    needsReauth = adapterStatus.needsReauth,
                    reauthReason = adapterStatus.reauthReason,
                    hasAuthStep = adapterStatus.hasAuthStep,
                    authStepId = adapterStatus.authStepId
                )
            }

            _adapters.value = adapterItems
            _listFailure.value = null
            // What was open and read about an adapter goes with it.
            val listed = adapterItems.map { it.id }.toSet()
            _expandedAdapterIds.update { it intersect listed }
            letDetailsGo(_adapterDetails.value.keys - listed)
            logDebug(method, "Adapters list updated: ${adapterItems.map { it.id }}")

        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logException(method, e)
            _listFailure.value = ReadFailure.of(e).withoutDetail()
            throw e
        }
    }

    /**
     * Reload an adapter with its current configuration
     */
    fun reloadAdapter(adapterId: String) = act(AdapterAct.RELOAD, adapterId) { apiClient.reloadAdapter(adapterId) }

    /** The person is asked before a removal: what the last reload or removal came to is no longer said. */
    fun clearActNote() {
        _actNote.value = null
    }

    /**
     * Remove an adapter from the runtime
     */
    fun removeAdapter(adapterId: String) = act(AdapterAct.REMOVE, adapterId) { apiClient.removeAdapter(adapterId) }

    /** Sends one reload or removal, once and never beside another, and reads the list again whatever it came to. */
    private fun act(act: AdapterAct, adapterId: String, send: suspend () -> AdapterActionData) {
        val method = "act"
        if (_operationInProgress.value) {
            logWarn(method, "Operation already in progress, ignoring $act")
            return
        }
        logInfo(method, "Sending $act: $adapterId")
        _operationInProgress.value = true
        _actNote.value = null
        val name = _adapters.value.firstOrNull { it.id == adapterId }?.name ?: adapterId
        val sentOn = visit
        viewModelScope.launch {
            // An answer that says it wasn't done is a no, although its status is 200.
            val failed = answerTo { send().also { if (!it.success) throw RuntimeActionDeclined(it.message.orEmpty()) } }.exceptionOrNull()
            if (failed != null) logWarn(method, "$act of $adapterId not done: ${failed::class.simpleName}")
            _operationInProgress.value = false
            if (sentOn == visit) _actNote.value = failed?.let { AdapterActNote(act, name, NotDone.of(it)) }
            // After a reload what the row said about its adapter is old.
            if (failed == null && act == AdapterAct.RELOAD) letDetailsGo(setOf(adapterId))
            readListAgain()
            askOpenRows()
        }
    }

    private fun readListAgain() {
        if (onPage) fetchAdapters()
    }

    /**
     * Toggle adapter expansion state. A row that is opened asks for its detail, unless it was read before.
     */
    fun toggleExpanded(adapterId: String) {
        val open = adapterId !in _expandedAdapterIds.value
        logDebug("toggleExpanded", "${if (open) "Expanding" else "Collapsing"} adapter: $adapterId")
        _expandedAdapterIds.update { if (open) it + adapterId else it - adapterId }
        val held = _adapterDetails.value[adapterId]
        if (open && (held is AdapterDetailRead.NotRead || held is AdapterDetailRead.Gone)) letDetailsGo(setOf(adapterId))
        askOpenRows()
    }

    private fun letDetailsGo(adapterIds: Set<String>) {
        adapterIds.toList().forEach { detailReads.remove(it)?.cancel() }
        _adapterDetails.update { it - adapterIds }
    }

    /** Every open row that holds nothing about its adapter asks. */
    private fun askOpenRows() {
        (_expandedAdapterIds.value - _adapterDetails.value.keys).forEach { adapterId ->
            _adapterDetails.update { it + (adapterId to AdapterDetailRead.Pending) }
            detailReads[adapterId] = viewModelScope.launch {
                val read = detailOf(answerTo { apiClient.getAdapterDetails(adapterId) })
                if (read !is AdapterDetailRead.Read) logWarn("askOpenRows", "Details of $adapterId not read: ${read::class.simpleName}")
                _adapterDetails.update { it + (adapterId to read) }
            }
        }
    }

    // ===== The wizard =====

    /** Changes what the wizard shows, unless the person has left or closed what asked for it ([mine] is an [opening]). */
    private fun draw(mine: Int, change: (AdaptersWizard) -> AdaptersWizard) {
        if (mine == opening) _wizard.update { it?.let(change) }
    }

    private fun open(wizard: AdaptersWizard) {
        opening++
        _wizard.value = wizard
    }

    /** The person has left what this coroutine works for: what was sent stays sent, and nothing more is. */
    private suspend fun stopIfLeft(mine: Int) {
        if (mine != opening) currentCoroutineContext().cancel()
        currentCoroutineContext().ensureActive()
    }

    /**
     * A press in the wizard: one call at a time, and from what is drawn. A second press before the screen has changed
     * sends nothing (CIRISClient#629). Returns the wizard as it was at the press, or null when the press counts for nothing.
     */
    private fun begin(signIn: SignInWait? = null): AdaptersWizard? {
        val now = _wizard.value ?: return null
        if (now.busy || now.signIn != null) return null
        _wizard.value = now.copy(note = null, busy = signIn == null, signIn = signIn)
        return now
    }

    /** The call is over. [failed] is why it was not done, null when it was. */
    private fun end(mine: Int, failed: Throwable?) {
        // Not its words: an adapter's can repeat what was typed.
        if (failed != null) logWarn("wizard", "Not done: ${failed::class.simpleName}, a no: ${saidNo(failed)}")
        draw(mine) { now ->
            val typed = now.session?.collectedConfig.orEmpty() + sentLast
            now.copy(busy = false, signIn = null, note = failed?.let { NotDone.of(it) { words -> withoutSecrets(words, typed, now.secretFields) } })
        }
    }

    /** The values of the last step that was sent: an adapter's words are drawn without the secrets among them, and another answer is told by them. */
    private var sentLast: Map<String, String> = emptyMap()

    /**
     * Edit adapter configuration - opens the wizard on the adapter's own configuration.
     */
    fun editAdapterConfig(adapterType: String) = openOn(adapterType, startStepId = null)

    /**
     * Re-authenticate an adapter (e.g., expired OAuth token).
     * Opens the wizard dialog directly to the adapter's OAuth flow.
     *
     * @param adapterType Type of adapter to re-authenticate
     * @param authStepId Optional auth step ID to jump directly to (if known from adapter status)
     */
    fun reauthAdapter(adapterType: String, authStepId: String? = null) = openOn(adapterType, startStepId = authStepId)

    /** A row opens the wizard on its own adapter, at once. Until its session is there, and when it doesn't start, that is all it shows. */
    private fun openOn(adapterType: String, startStepId: String?) {
        if (_wizard.value != null) return
        logInfo("openOn", "Opening the configuration of $adapterType, startStepId=$startStepId")
        open(AdaptersWizard(from = adapterType))
        start(adapterType, startStepId)
    }

    /**
     * Add a new adapter: opens the wizard at once, on what can be added (both configurable and direct-load).
     */
    fun addAdapter() {
        if (_wizard.value != null) return
        logInfo("addAdapter", "Opening adapter wizard dialog")
        open(AdaptersWizard())
        askTypes()
    }

    private fun askTypes() {
        val mine = opening
        typesRead?.cancel()
        draw(mine) { it.copy(types = null) }
        typesRead = viewModelScope.launch {
            val types = answerTo { apiClient.getLoadableAdapters() }.fold({ AgentRead.Ok(it) }, { typesNotRead(it) })
            draw(mine) { it.copy(types = types) }
        }
    }

    /**
     * Start the wizard for a specific adapter type.
     */
    fun startWizard(adapterType: String) = start(adapterType, startStepId = null)

    private fun start(adapterType: String, startStepId: String?) {
        begin() ?: return
        logInfo("start", "Starting wizard for adapter type: $adapterType")
        val mine = opening
        sentLast = emptyMap()
        viewModelScope.launch {
            val failed = answerTo { arrive(mine, apiClient.startAdapterConfiguration(adapterType, startStepId)) }.exceptionOrNull()
            end(mine, failed)
            if (failed == null || saidNo(failed) || mine != opening) return@launch
            if (_wizard.value?.at == WizardAt.CATALOG) askTypes() else readListAgain()
        }
    }

    /**
     * Load an adapter directly without configuration (for adapters that don't require config).
     */
    fun loadAdapterDirectly(adapterType: String) {
        begin() ?: return
        logInfo("loadAdapterDirectly", "Loading adapter directly: $adapterType")
        val mine = opening
        viewModelScope.launch {
            val failed = answerTo {
                apiClient.loadAdapter(adapterType).also { if (!it.success) throw RuntimeActionDeclined(it.message.orEmpty()) }
            }.exceptionOrNull()
            if (failed == null && mine == opening) closeWizard()
            end(mine, failed)
            readListAgain()
        }
    }

    /** One step, sent once. A step that was not taken is thrown: it is a no, although the answer's status is 200. */
    private suspend fun take(session: ConfigSessionData, data: JsonObject): ConfigStepResultData =
        apiClient.sendConfigurationStep(session.sessionId, data).also { if (!it.success) throw RuntimeActionDeclined(it.message.orEmpty()) }

    private suspend fun read(session: ConfigSessionData): ConfigSessionData = apiClient.getConfigurationSessionStatus(session.sessionId)

    /** Where the session stands, when it is not the step the person is on. */
    private suspend fun readMoved(session: ConfigSessionData): ConfigSessionData? =
        read(session).takeIf { it.currentStepIndex != session.currentStepIndex }

    /** One press on the step the person is on. [work] sends it and draws where it leads. */
    private fun press(signIn: SignInWait? = null, work: suspend (mine: Int, now: AdaptersWizard, session: ConfigSessionData) -> Unit): Job? {
        val session = _wizard.value?.session ?: return null
        val now = begin(signIn) ?: return null
        val mine = opening
        return viewModelScope.launch {
            val failed = answerTo { work(mine, now, session) }.exceptionOrNull()
            end(mine, failed)
            // Without an answer the adapter may have been changed all the same.
            if (failed != null && !saidNo(failed)) readListAgain()
        }
    }

    /**
     * Sends an answer to the step the person is on, unless the session has moved since: then the step was taken, and with the
     * same answer it goes on from there.
     */
    private fun takeStep(answer: (ConfigSessionData) -> JsonObject) {
        press { mine, now, session ->
            val given = answer(session)
            val moved = if (now.mayHaveMoved) readMoved(session) else null
            when {
                moved == null -> goOn(mine, afterStep(mine, session, given))
                asText(given) == sentLast -> goOn(mine, moved)
                else -> goOnUnchanged(mine, moved)
            }
        }
    }

    /**
     * The step was taken with something else than the person gives now. That stays: nothing takes a step back. The person is
     * told so where the session stands, and nothing is applied before they have read it.
     */
    private suspend fun goOnUnchanged(mine: Int, session: ConfigSessionData) {
        val stuck = answerTo { if (session.pastItsLastStep) draw(mine) { it.on(session) } else arrive(mine, session) }
            .exceptionOrNull()?.let { NotDone.of(it) } as? NotDone.Declined
        throw RuntimeActionDeclined(stuck?.words.orEmpty(), stuck?.because ?: NotDone.TAKEN_BEFORE)
    }

    private fun asText(answer: JsonObject): Map<String, String> =
        answer.mapValues { (_, value) -> (value as? JsonPrimitive)?.content.orEmpty() }

    /**
     * Sends [answer] and says where the session stands after it. The answer to a step doesn't tell, so the session is read,
     * and after no answer as well: the step may have been taken.
     */
    private suspend fun afterStep(mine: Int, session: ConfigSessionData, answer: JsonObject): ConfigSessionData {
        logInfo("afterStep", "Submitting step ${session.currentStepIndex} of session ${session.sessionId}, fields=${answer.keys}")
        sentLast = asText(answer)
        val taken = answerTo { take(session, answer) }
        taken.exceptionOrNull()?.takeIf { saidNo(it) }?.let { throw it }
        stopIfLeft(mine)
        draw(mine) { it.copy(mayHaveMoved = true) }
        val stands = answerTo { read(session) }
        val next = taken.getOrNull()?.nextStepIndex
        return when {
            stands.isSuccess && (taken.isSuccess || stands.getOrThrow().currentStepIndex != session.currentStepIndex) -> stands.getOrThrow()
            // It was the last one: what is left is to apply the configuration, and that needs no read.
            next != null && next >= session.totalSteps -> session.copy(currentStepIndex = next, currentStep = null)
            else -> throw taken.exceptionOrNull() ?: NoAnswerInTime()
        }
    }

    /** To the session's next step, or past its last one: then its configuration is applied. */
    private suspend fun goOn(mine: Int, session: ConfigSessionData) {
        if (!session.pastItsLastStep) return arrive(mine, session)
        draw(mine) { it.on(session) }
        apply(mine, session)
    }

    /**
     * The session stands at a new step. A discovery step is drawn with what its scan finds, and a select step with what it
     * offers: options that don't come are thrown, and the wizard stays where it was.
     */
    private suspend fun arrive(mine: Int, session: ConfigSessionData) {
        logInfo("arrive", "Session ${session.sessionId}: step=${session.currentStepIndex}/${session.totalSteps}, type=${session.currentStep?.stepType}")
        stopIfLeft(mine)
        when (session.currentStep?.stepType) {
            "discovery" -> {
                val scan = answerTo { take(session, NOTHING) }
                scan.exceptionOrNull()?.let { logWarn("arrive", "The scan did not work: ${it::class.simpleName}") }
                draw(mine) { it.on(session).copy(found = scan.getOrNull()?.discoveredItems) }
            }
            "select" -> {
                val options = take(session, NOTHING).selectOptions
                draw(mine) { it.on(session).copy(options = options) }
            }
            else -> draw(mine) { it.on(session) }
        }
    }

    /** Has the AI assistant apply the configuration and load the adapter, once. The list is read again whatever it came to. */
    private suspend fun apply(mine: Int, session: ConfigSessionData) {
        stopIfLeft(mine)
        logInfo("apply", "Applying the configuration of session ${session.sessionId}")
        val failed = answerTo {
            apiClient.completeAdapterConfiguration(session.sessionId).also { if (!it.success) throw RuntimeActionDeclined(it.message.orEmpty()) }
        }.exceptionOrNull()
        val lost = failed?.takeUnless { saidNo(it) }
        if (failed == null || lost != null && answerTo { read(session) }.getOrNull()?.status == "completed") {
            if (mine == opening) closeWizard()
            readListAgain()
            return
        }
        if (lost == null) readListAgain()
        throw failed
    }

    /** Every step was taken and the configuration is not applied: the sign-in was the last one, or applying it did not work. */
    fun applyConfiguration() {
        if (_wizard.value?.at == WizardAt.READY) press { mine, _, session -> apply(mine, session) }
    }

    /**
     * Scan again (mDNS scan, etc.): the scan of a discovery step found nothing, or did not work.
     */
    fun executeDiscoveryStep() {
        press { mine, now, session ->
            draw(mine) { it.copy(found = null) }
            val moved = if (now.mayHaveMoved) readMoved(session) else null
            // The address that was sent before was taken: there is nothing to scan for any more.
            if (moved != null) return@press goOnUnchanged(mine, moved)
            val found = take(session, NOTHING).discoveredItems
            draw(mine) { it.copy(found = found) }
        }
    }

    /**
     * Select a discovered item and proceed to next step.
     */
    fun selectDiscoveredItem(item: DiscoveredItemData) = takeStep {
        // The item's value is typically the URL
        JsonObject(mapOf("selected_url" to JsonPrimitive(item.value), "selected_id" to JsonPrimitive(item.id)))
    }

    /**
     * Submit a manual URL entry for discovery step.
     */
    fun submitManualUrl(url: String) = takeStep { JsonObject(mapOf("manual_url" to JsonPrimitive(url.trim()))) }

    /** A select step's answer: "id1,id2", or "skip" for an optional step without one. */
    fun submitSelection(selection: String) = takeStep { JsonObject(mapOf("selection" to JsonPrimitive(selection))) }

    /** Confirm & Apply on a confirm step: takes it, and applies the configuration when no step is left. */
    fun confirmWizard() = takeStep { NOTHING }

    /**
     * Submit the current wizard step with field values.
     */
    fun submitWizardStep(stepData: Map<String, String>) = takeStep { session ->
        session.currentStep?.let { formValues(it, stepData, session.collectedConfig) } ?: NOTHING
    }

    /**
     * Sign in: in the browser, or with a code the person types at the provider. Waits until the session's step moves on.
     * What the sign-in finishes is applied by a press, not by the sign-in.
     */
    fun initiateOAuthStep() {
        signInWait = press(signIn = SignInWait.Asking) { mine, now, session ->
            logInfo("initiateOAuthStep", "Signing in for session ${session.sessionId}: step=${session.currentStepIndex}, type=${session.currentStep?.stepType}")
            val moved = if (now.mayHaveMoved) readMoved(session) else null
            signedIn(mine, moved ?: if (now.at == WizardAt.DEVICE_AUTH) signInWithCode(mine, session) else signInInBrowser(mine, session))
        } ?: signInWait
    }

    /** The sign-in moved the session on. Past its last step the wizard says so, and waits for the press that applies it. */
    private suspend fun signedIn(mine: Int, session: ConfigSessionData) {
        draw(mine) { it.copy(signIn = null, busy = true, mayHaveMoved = true) }
        if (session.pastItsLastStep) draw(mine) { it.on(session) } else arrive(mine, session)
    }

    private suspend fun signInInBrowser(mine: Int, session: ConfigSessionData): ConfigSessionData {
        val address = take(session, JsonObject(mapOf("callback_base_url" to JsonPrimitive("http://127.0.0.1:8080")))).oauthUrl
            ?: throw RuntimeActionDeclined("")
        draw(mine) { it.copy(signIn = SignInWait.Browser(address)) }
        return waitForMove(mine, session, SIGN_IN_WAIT_MS)
    }

    /**
     * A device sign-in: the AI assistant names an address and a code, and is asked again and again whether the code was typed.
     * It takes the provider's address from an earlier step.
     */
    private suspend fun signInWithCode(mine: Int, session: ConfigSessionData): ConfigSessionData {
        fun providerOf(session: ConfigSessionData) =
            listOf("portal_url", "base_url").firstNotNullOfOrNull { session.collectedConfig[it]?.takeIf(String::isNotBlank) }
        val provider = providerOf(session) ?: providerOf(read(session))
        val said = take(session, JsonObject(provider?.let { mapOf("portal_url" to JsonPrimitive(it)) }.orEmpty()))
        val address = said.verificationUri ?: throw RuntimeActionDeclined("")
        draw(mine) { it.copy(signIn = SignInWait.Code(address, said.userCode)) }
        val livesMs = (said.expiresInSeconds ?: CODE_LIVES_SECONDS) * 1000L
        // Without a code there is nothing to ask for: the same step sent again would begin another sign-in.
        if (said.userCode == null) return waitForMove(mine, session, livesMs)
        var answered = true
        return withTimeoutOrNull(livesMs) {
            untilMoved((said.intervalSeconds ?: CODE_ASK_SECONDS).coerceAtLeast(1) * 1000L) {
                if (answered) {
                    val asked = answerTo { take(session, JsonObject(mapOf("poll" to JsonPrimitive(true)))) }
                    asked.exceptionOrNull()?.takeIf { saidNo(it) }?.let { throw it }
                    if (asked.isSuccess && asked.getOrThrow().nextStepIndex == null) return@untilMoved null
                }
                // It moved on, or an answer was lost and it may have: the next step must not be asked in this one's place.
                val stands = lookForMove(session)
                answered = stands.isSuccess
                stands.getOrNull()
            }
        } ?: throw notInTime(mine)
    }

    /**
     * Reads the session until its step moves on, within [limitMs].
     */
    private suspend fun waitForMove(mine: Int, session: ConfigSessionData, limitMs: Long): ConfigSessionData =
        withTimeoutOrNull(limitMs) { untilMoved(SIGN_IN_READ_MS) { lookForMove(session).getOrNull() } }
            // The app may have slept behind the browser all that time: one more look before it says that nothing came.
            ?: lookForMove(session).getOrNull() ?: throw notInTime(mine)

    private suspend fun untilMoved(everyMs: Long, look: suspend () -> ConfigSessionData?): ConfigSessionData {
        while (true) {
            delay(everyMs)
            look()?.let { return it }
        }
    }

    /** One look at a session whose sign-in is out: where it moved to, null for not yet, or a failed read. A no ends the wait. */
    private suspend fun lookForMove(session: ConfigSessionData): Result<ConfigSessionData?> {
        val look = answerTo { oauthStatusRead.withLock { readMoved(session) } }
        look.exceptionOrNull()?.takeIf { saidNo(it) }?.let { throw it }
        return look
    }

    /** Nobody signed in, or nobody said so. The person may still do it: the session is read before anything else is sent. */
    private fun notInTime(mine: Int): Exception {
        draw(mine) { it.copy(mayHaveMoved = true) }
        return NoAnswerInTime()
    }

    private class NoAnswerInTime : Exception("no answer in time")

    /**
     * Check OAuth status once — call when app resumes from background.
     * iOS suspends the polling coroutine when the browser opens (no debugger attached),
     * so we need to re-check when the user returns.
     */
    fun checkOAuthOnResume(): Job? {
        val now = _wizard.value ?: return null
        val session = now.session ?: return null
        // A sign-in with a code asks on its own; every other one waits for the session to move.
        val wait = now.signIn ?: return null
        if (wait == SignInWait.Asking || wait is SignInWait.Code && wait.code != null) return null
        oauthCheck?.takeIf { it.isActive }?.let { return it }
        val mine = opening
        return viewModelScope.launch {
            val stands = answerTo { lookForMove(session).getOrThrow() }.getOrNull() ?: return@launch
            // The poll may have moved the wizard on while this waited its turn.
            if (mine != opening || _wizard.value?.signIn != wait) return@launch
            logInfo("checkOAuthOnResume", "Signed in while the app was suspended")
            signInWait?.cancel()
            end(mine, answerTo { signedIn(mine, stands) }.exceptionOrNull())
        }.also { oauthCheck = it }
    }

    /**
     * Back to what can be added. The session is let go: the AI assistant forgets one that is not completed.
     */
    fun wizardBack() {
        if (_wizard.value == null) return
        logInfo("wizardBack", "Going back in wizard")
        closeWizard()
        open(AdaptersWizard())
        askTypes()
    }

    /**
     * Close the wizard dialog. A sign-in that is out is not waited for any more. A step that is out goes on, and nothing after it.
     */
    fun closeWizard() {
        logInfo("closeWizard", "Closing wizard dialog")
        opening++
        typesRead?.cancel()
        signInWait?.cancel()
        oauthCheck?.cancel()
        sentLast = emptyMap()
        _wizard.value = null
    }

    override fun onCleared() {
        logInfo("onCleared", "ViewModel cleared, stopping polling")
        super.onCleared()
        stopPolling()
    }
}
