package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AddDeviceSetupApi
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.CIRISApiClientProtocol
import ai.ciris.mobile.shared.api.ClientAddDeviceSetup
import ai.ciris.mobile.shared.api.ClientSetupOptions
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.SetupOptionsApi
import ai.ciris.mobile.shared.models.CommunicationAdapter
import ai.ciris.mobile.shared.models.ConsentDisclosure
import ai.ciris.mobile.shared.models.SetupOptions
import ai.ciris.mobile.shared.models.SigninState
import ai.ciris.mobile.shared.models.ToolDisclosureReport
import ai.ciris.mobile.shared.models.ValidateLlmRequest
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.federation.KeysetInspection
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.Platform
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.getPlatform
import ai.ciris.mobile.shared.platform.isLoopbackUrl
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "SetupViewModel"

/** How a read the steps make stands. A failed read is never drawn as an empty answer. */
enum class ReadStatus { IDLE, LOADING, OK, FAILED }

/** What first run has read from the node and the agent. Reads only: none of this was written. */
data class SetupReads(
    val signin: SigninState? = null,
    val signinRead: ReadStatus = ReadStatus.IDLE,
    val privacyOptions: SetupOptions? = null,
    val privacyRead: ReadStatus = ReadStatus.IDLE,
    val disclosure: ConsentDisclosure? = null,
    val disclosureRead: ReadStatus = ReadStatus.IDLE,
    val templates: List<AgentTemplateInfo> = emptyList(),
    val templatesRead: ReadStatus = ReadStatus.IDLE,
    val adapters: List<CommunicationAdapter> = emptyList(),
    val adaptersRead: ReadStatus = ReadStatus.IDLE,
    /** What each adapter choice grants the agent; null = not read (or the read failed: see [toolsRead]). */
    val tools: ToolDisclosureReport? = null,
    val toolsRead: ReadStatus = ReadStatus.IDLE,
    val expandedToolGroups: Set<String> = emptySet(),
    /** The keyset folder looked at on Review (nothing imported until Apply). */
    val keysetDir: String? = null,
    val keysetRead: ReadStatus = ReadStatus.IDLE,
    val keyset: KeysetInspection? = null,
    /** This device's former owner released it, and it erased itself (CSD-080 §3). */
    val released: Boolean = false,
    val llmValidating: Boolean = false,
    val llmValidation: LlmValidationResult? = null,
    /** The bound the running check is drawn with, in seconds (CSD-083 `agent_check_wait`; [llmCheckBoundSeconds]). */
    val llmCheckBoundS: Int = 0,
    /** Next asked for the check: the step goes on by itself on a `valid` answer (CSD-083 `next_asked`). */
    val llmNextAsked: Boolean = false,
    /** The provider's models, read once after a valid key (CIRISClient#600). Null until read. */
    val llmModels: CIRISApiClient.ModelListResult? = null,
    val llmModelsRead: ReadStatus = ReadStatus.IDLE,
) {
    /** The traces question is asked only where the node's disclosure carries the replication grant (or could not be read). */
    val traceQuestionOffered: Boolean get() = disclosure == null || disclosure.grant("replication") != null
}

/** Where step 1's held browser sign-in stands (CIRISServer#980). Nothing in it was written to the node. */
enum class HeldSignInPhase { IDLE, WAITING, FAILED }

/**
 * Step 1's held browser sign-in on a platform with no native provider control. [url] is the address the
 * browser was asked to open ([browserOpened] false: no browser took it, so the step shows the address).
 * [reasonId] says why the last attempt ended: the node's id (`auth.oauth.*`) or the client's
 * (`auth.browser_signin.*`); the step draws its sentence and the button again.
 */
data class HeldSignInState(
    val phase: HeldSignInPhase = HeldSignInPhase.IDLE,
    val provider: String? = null,
    val url: String? = null,
    val browserOpened: Boolean = true,
    val reasonId: String? = null,
)

/**
 * **The first-run wizard's whole state**, for the screens to draw. Derived members ([steps], [missing], ...)
 * are computed from [changes], so they cannot disagree with it.
 */
data class SetupUiState(
    val build: SetupBuild,
    val changes: SetupChanges = SetupChanges(),
    val step: WizardStep = WizardStep.YOU,
    /** Next was pressed with answers missing: the screen marks [missing] and scrolls to the first. Cleared on leaving the step. */
    val markMissing: Boolean = false,
    val reads: SetupReads = SetupReads(),
    /** The add-a-device path (allowed before Apply: the request to the other device). */
    val addDevice: AddDeviceSetupState = AddDeviceSetupState(),
    val apply: ApplyState = ApplyState(),
    /** Step 1's held browser sign-in (desktop and web). */
    val held: HeldSignInState = HeldSignInState(),
    /** The name of the setup before a Start over on this device ([ai.ciris.mobile.shared.auth.PreviousName]). */
    val previousName: ai.ciris.mobile.shared.auth.PreviousName? = null,
) {
    /** What the name now in the field means for the person's CIRIS ID, after a Start over; null when nothing is known. */
    val previousNameLine: String? get() = ai.ciris.mobile.shared.auth.previousNameLine(previousName, changes.name)

    val steps: List<WizardStep> get() = presentSteps(build, changes)

    /**
     * The providers step 1 offers as held browser sign-ins, from the top down: only where this platform has no native control, and
     * only one the node lists in `signin-state` `web_hold` (never `providers`: a provider listed there and not in
     * `web_hold` is one whose browser sign-in would create the user and claim the node before Apply), and only
     * one this platform may offer ([signInProvidersOn]: no Sign in with Apple on Linux, Windows or the web).
     */
    val webHoldProviders: List<String>
        get() = if (build.nativeProviderSignIn) emptyList() else signInsToOffer(reads.signin?.webHold, build.signInProviders)
    val webHoldProvider: String? get() = webHoldProviders.firstOrNull()
    /** "2 of 5". */
    val position: Int get() = positionOf(step, steps)
    val count: Int get() = steps.size
    val isFirst: Boolean get() = previousOf(step, steps) == null
    val isReview: Boolean get() = step == WizardStep.REVIEW
    /** The required answers of this step not yet given, in screen order. */
    val missing: List<SetupAnswer> get() = missing(step, build, changes, addDevice)

    val hostedAiOffered: Boolean get() = hostedAiOffered(changes)
    val requireSignInEveryTime: Boolean get() = requireSignInEffective(build, changes)
    /** False on desktop, web and a remote node: the switch is drawn on and fixed, with one sentence saying why. */
    val requireSignInChangeable: Boolean get() = !build.signInAlwaysRequired
    /** The hardware controls exist only on Review, and only when the box on Secure was ticked. */
    val hardwareControlsShown: Boolean get() = step == WizardStep.REVIEW && changes.useHardwareOrStoredIdentity
    /** "Share its traces?" sits on the agent step, or under Private's Advanced on a build without one. */
    val tracesOnPrivate: Boolean get() = !build.hasAgent
    /** The name came from the provider's display name and is still as it came. */
    val namePrefilled: Boolean get() = changes.signIn is SignInChoice.Provider && !changes.nameEdited && changes.name.isNotBlank() && previousName == null

    /** The Private step's drawing aid: the node's options and the person's picks together. */
    val privacy: SetupPrivacyState
        get() = SetupPrivacyState(
            read = when (reads.privacyRead) {
                ReadStatus.IDLE -> PrivacyRead.IDLE
                ReadStatus.LOADING -> PrivacyRead.LOADING
                ReadStatus.OK -> PrivacyRead.OK
                ReadStatus.FAILED -> PrivacyRead.FAILED
            },
            options = reads.privacyOptions,
            shapingPick = changes.privacy.shapingPick,
            relayOff = changes.privacy.relayOff,
            anonymousPick = changes.privacy.anonymousPick,
            anonymousAsked = changes.privacy.anonymousAsked,
        )

    /** Is the person adult for the Private step's anonymous and helping lines? Only a stated adult on the new-ID path. */
    val privacyAdult: Boolean get() = changes.path == IdentityPath.NEW && changes.age == AgeAnswer.ADULT

    /** The items Apply will run for these answers, before it starts (Review lists them). */
    val applyPreview: List<ApplyItem> get() = applyItems(build, changes, reads.privacyOptions)
}

/** What is kept on this device only (secure storage), never on the node. A seam so tests do not touch a real keychain. */
fun interface SetupDeviceStore {
    suspend fun save(key: String, value: String)
}

/**
 * **First run** (CIRISClient#384; cards CSD-082, 083, 088, 147, 148).
 *
 * The steps edit one [SetupChanges] and read; [apply] is the only place anything is written to the node. One
 * act cannot wait for Apply and is an explicit call, said on its step: the add-a-device request
 * ([sendAddDeviceRequest]). A person who answers "Under 18" is refused on step 1 ([SetupChanges.refusedAsMinor]):
 * nothing is sent for them, there or at Apply.
 *
 * Every call is made through [SetupNode] (and the add-device and privacy-options ports), so a test can record
 * them. Nothing here leaves on a timer: when [ApplyState.phase] is FINISHED the app takes [takeOwnerSession] and
 * decides where to go.
 */
class SetupViewModel(
    private val apiClient: CIRISApiClientProtocol,
    /** The attached node carries an agent (the probed `ClientMode`, CIRISServer#479): the agent step exists. */
    hasAgent: Boolean = false,
    /** Every node and agent call. Null = over [apiClient]; tests inject a recording fake. */
    nodeOverride: SetupNode? = null,
    /** The add-device calls (CSD-093). Null = the real client's, on the LOCAL node. */
    private val addDeviceApiOverride: AddDeviceSetupApi? = null,
    /** The privacy options' two calls. Null = the real client's. */
    private val setupOptionsOverride: SetupOptionsApi? = null,
    /** Where the "rough location" answer is kept: this device only. */
    private val localCommunityIntentStore: LocalCommunityIntentStore? = null,
    /** Where the device name and the name this ID is shown by are kept. Null = the platform's secure storage. */
    private val deviceStore: SetupDeviceStore? = null,
    /**
     * Where "Require sign-in every time" is kept (this device only; the sign-in work's `SignInLock.chooseAtFirstRun`).
     * Called once when Apply starts. Null keeps the answer in [ApplyState.requireSignInEveryTime] for the app.
     */
    private val signInLockChooser: (suspend (Boolean) -> Unit)? = null,
    /** The name that leads back to the same CIRIS ID after a Start over; null offers none. */
    private val previousNameStore: ai.ciris.mobile.shared.auth.PreviousNameStore? = null,
    /** The node's edition (`GET /v1/federation/conformance`), for scoring. Null reads UNKNOWN. */
    nodeEditionProvider: (suspend () -> NodeEdition)? = null,
    /** This device's class for the add-device request: `phone` on Android and iOS, `laptop` elsewhere. */
    private val deviceClassProvider: () -> String = {
        when (getPlatform()) {
            Platform.ANDROID, Platform.IOS -> "phone"
            else -> "laptop"
        }
    },
    /**
     * Web, a node on another machine, and a computer whose kept session another
     * account could read require sign-in every time (the one rule:
     * [ai.ciris.mobile.shared.auth.signInLockFixedReason], CIRISClient#407).
     */
    signInAlwaysRequired: Boolean = ai.ciris.mobile.shared.auth.signInLockFixedReason(
        getPlatform(),
        isLoopbackUrl(CIRISApiClient.LOCAL_NODE_URL),
        ai.ciris.mobile.shared.platform.sessionStoreIsPrivate(),
    ) != null,
    /** Android and iOS have the native Google / Apple control. */
    nativeProviderSignIn: Boolean = getPlatform().let { it == Platform.ANDROID || it == Platform.IOS },
    /** The providers this platform may offer: Apple on iOS and macOS only, Google everywhere except iOS. */
    signInProviders: Set<String> = signInProvidersOn(ai.ciris.mobile.shared.ui.screens.setup.currentSignInPlatform()),
    addDevicePollMs: Long = 2_500,
    addDeviceRetryMs: Long = 10_000,
    addDeviceRetryWindowMs: Long = 5 * 60_000,
    addDeviceRetryAfterCapMs: Long = 30_000,
    /**
     * Called once the agent's setup has landed, before Apply's later items run: the app re-reads which backend
     * serves (the run-without-AI hand-off, CIRISClient#434). Null does nothing.
     */
    private val onAgentSetupLanded: (suspend () -> Unit)? = null,
    /** The most one Apply item may take before it ends as no answer. */
    itemTimeoutMs: Long = 90_000,
    ownerStandingAskMs: Long = 2_000,
    ownerStandingMaxAskMs: Long = 30_000,
    ownerStandingWindowMs: Long = 5 * 60_000,
    /** The held browser sign-in's poll of the hand-off: every [heldPollMs], at most [heldMaxAttempts] times.
     *  15 minutes, not the 3 of a session sign-in: the node keeps a hold for 30 (CIRISServer#980), and the first
     *  live run (0.6.8, 2026-12-11) lost a good sign-in because choosing the account and consenting took a person
     *  longer than 3 minutes: the node logged "verified and HELD" after the app had stopped asking. */
    private val heldPollMs: Long = 2_000,
    private val heldMaxAttempts: Int = 450,
    /** The wall clock, for a held sign-in's lapse. */
    private val nowMs: () -> Long = { kotlinx.datetime.Clock.System.now().toEpochMilliseconds() },
    private val nonceSource: () -> String = { ai.ciris.mobile.shared.auth.newAppNonce() },
) : ViewModel() {

    private val build0 = SetupBuild(hasAgent = hasAgent, signInAlwaysRequired = signInAlwaysRequired, nativeProviderSignIn = nativeProviderSignIn, signInProviders = signInProviders)

    private val _state = MutableStateFlow(SetupUiState(build = build0))
    val state: StateFlow<SetupUiState> = _state.asStateFlow()

    private val node: SetupNode = nodeOverride ?: ClientSetupNode(apiClient, nodeEditionProvider)

    private fun update(f: (SetupUiState) -> SetupUiState) = _state.update(f)

    // ═════════════════════════════════════ Editing ═════════════════════════════════════════════

    /**
     * Change the answers. This is the whole of what a step does: nothing is sent. The change set is
     * [SetupChanges.normalized] afterwards, so no edit leaves it inconsistent.
     */
    fun edit(change: (SetupChanges) -> SetupChanges) {
        if (_state.value.apply.phase == ApplyPhase.RUNNING) return
        val before = _state.value.changes.agent.llm
        update { it.copy(changes = change(it.changes).normalized()) }
        // A changed provider, key, address or model lets the check go (CSD-083: `on_change` drops `test`, `next_asked`).
        // The model list is the provider's, so a changed model alone keeps it.
        val after = _state.value.changes.agent.llm
        if (after != before) dropLlmCheck(keepModels = after.copy(model = before.model) == before)
    }

    /** The search for a city, where an AI assistant is there to look it up ([typePlace]). */
    val placeFinder = PlaceFinder(viewModelScope)

    /** "Where are you?" as it is typed. An edit lets a picked place go, and asks for the cities it could be. */
    fun typePlace(text: String) {
        edit { it.copy(place = PlaceAnswer(text)) }
        if (!_state.value.build.hasAgent) return
        placeFinder.type(text) { asked ->
            llmAnswerOf({ PlatformLogger.w(TAG, "place search not answered: $it") }) { apiClient.searchLocations(asked, null, PlaceFinder.LIMIT).results }
        }
    }

    /** One of the found cities. Sharing it is another question, and is not answered by this. */
    fun pickPlace(found: ai.ciris.mobile.shared.api.LocationResultData) {
        edit { it.copy(place = PlaceAnswer(found.displayName, found)) }
        placeFinder.picked(found.displayName)
    }

    /** A model picked from the provider's list (CIRISClient#600): the model field's answer, checked again by Next. */
    fun pickModel(id: String) = edit { c -> c.copy(agent = c.agent.copy(llm = c.agent.llm.copy(model = id))) }

    /**
     * A provider sign-in (Apple or Google) finished on this device: HOLD its token for Apply. The name is
     * prefilled from the provider's display name unless the person already typed one. Nothing is sent.
     */
    fun holdProviderSignIn(provider: String, idToken: String?, subject: String?, email: String?, displayName: String?) {
        PlatformLogger.i(TAG, "provider sign-in held for Apply (provider=$provider, token=${if (idToken.isNullOrBlank()) "none" else "held"})")
        edit { c ->
            c.copy(
                path = IdentityPath.NEW,
                signIn = SignInChoice.Provider(provider, idToken, subject, email, displayName),
                name = nameAtSignIn(c, displayName),
            )
        }
    }

    /** This Mac can't draw Apple's button, so Apple isn't offered ([ai.ciris.mobile.shared.platform.appleButtonIsDrawn]). */
    fun leaveOutApple() = update { it.copy(build = it.build.copy(signInProviders = it.build.signInProviders - "apple")) }

    private var heldJob: Job? = null

    /**
     * **"Continue with Google" where there is no native control** (CIRISServer#980): open the browser on the node's
     * HELD sign-in and poll the hand-off. The node verifies the person with the provider and creates nothing (no
     * user, session or claim); its answer, the one-use hold value, the provider's ID token and who the person is,
     * goes into the change set like a native sign-in's token. Offered only for [SetupUiState.webHoldProviders]; [asked] is the
     * one that was pressed, the first where none is named.
     * [openBrowser] returns false when no browser took the address; the step then shows it.
     */
    fun startHeldSignIn(asked: String? = null, openBrowser: (String) -> Boolean) {
        val s = _state.value
        val provider = s.webHoldProviders.firstOrNull { asked == null || it == asked } ?: run {
            // No held sign-in is offered here: a native control, a node with no `web_hold`, or a provider this
            // platform may not offer ([signInProvidersOn]). The step draws no button for it; a call that arrives
            // anyway ends in a named refusal, never in silence, and opens nothing.
            PlatformLogger.w(TAG, "held sign-in not started: $HELD_NOT_OFFERED (native=${s.build.nativeProviderSignIn}, platform offers ${s.build.signInProviders})")
            update { it.copy(held = HeldSignInState(HeldSignInPhase.FAILED, reasonId = HELD_NOT_OFFERED)) }
            return
        }
        if (s.apply.phase == ApplyPhase.RUNNING) return
        heldJob?.cancel()
        val nonce = nonceSource()
        val url = node.heldSignInUrl(provider, nonce)
        update { it.copy(held = HeldSignInState(HeldSignInPhase.WAITING, provider, url)) }
        val opened = try { openBrowser(url) } catch (e: Exception) { false }
        PlatformLogger.i(TAG, "held sign-in started (provider=$provider, browser=${if (opened) "opened" else "not opened"})")
        if (!opened) update { it.copy(held = it.held.copy(browserOpened = false)) }
        heldJob = viewModelScope.launch {
            val result = ai.ciris.mobile.shared.auth.collectBrowserSignIn(
                poll = { n, _ -> node.pollHandoff(n) },
                nonce = nonce,
                maxAttempts = heldMaxAttempts,
                intervalMs = heldPollMs,
                allowUnbound = false,
                log = { PlatformLogger.i(TAG, "[held] $it") },
            )
            when (result) {
                is ai.ciris.mobile.shared.auth.BrowserSignInResult.Held -> holdWebSignIn(provider, result.held)
                is ai.ciris.mobile.shared.auth.BrowserSignInResult.Refused -> heldFailed(result.reasonId)
                is ai.ciris.mobile.shared.auth.BrowserSignInResult.TimedOut -> heldFailed(HELD_TIMED_OUT)
                is ai.ciris.mobile.shared.auth.BrowserSignInResult.BrowserNeverArrived -> heldFailed(HELD_NEVER_ARRIVED)
                // The node made a session: it did not hold (it ignored `intent=hold`). Said, and not taken.
                is ai.ciris.mobile.shared.auth.BrowserSignInResult.Collected -> {
                    PlatformLogger.w(TAG, "held sign-in: the node answered with a session, not a hold; not taken")
                    heldFailed(HOLD_INTENT_INVALID)
                }
            }
        }
    }

    /** Stop waiting for the browser. Nothing was written; the button is drawn again. */
    fun cancelHeldSignIn() {
        heldJob?.cancel()
        heldJob = null
        update { it.copy(held = HeldSignInState()) }
    }

    private fun heldFailed(reasonId: String) {
        PlatformLogger.w(TAG, "held sign-in ended: $reasonId")
        update { it.copy(held = it.held.copy(phase = HeldSignInPhase.FAILED, reasonId = reasonId)) }
    }

    /** The node held the sign-in: keep it in the change set. Nothing is sent. */
    private fun holdWebSignIn(asked: String, h: ai.ciris.mobile.shared.models.HeldHandoff) {
        val provider = h.provider.ifBlank { asked }
        val expiresAt = nowMs() + h.expiresIn.coerceAtLeast(0) * 1000
        PlatformLogger.i(TAG, "held sign-in kept for Apply (provider=$provider, token=${if (h.idToken.isNullOrBlank()) "none" else "held"}, expires_in=${h.expiresIn}s)")
        update { it.copy(held = HeldSignInState()) }
        edit { c ->
            c.copy(
                path = IdentityPath.NEW,
                signIn = SignInChoice.Provider(
                    provider, h.idToken, h.externalId.ifBlank { null }, h.email, h.name, hold = HeldSignIn(h.hold, expiresAt),
                ),
                name = nameAtSignIn(c, h.name),
            )
        }
    }

    /** "Use a different account": the held choice is let go (nothing was written for it). */
    fun clearProviderSignIn() {
        cancelHeldSignIn()
        edit { it.copy(signIn = SignInChoice.None) }
    }

    /**
     * Compatibility for the sign-in hand-off in `CIRISApp` (owned by the sign-in work): `isAuth` false means
     * the local form. The native result has no display name here, so the name is left for the person.
     */
    fun setGoogleAuthState(isAuth: Boolean, idToken: String?, email: String?, userId: String?, provider: String = "google") {
        if (isAuth) holdProviderSignIn(provider, idToken, userId, email, displayName = null) else useLocalSignIn()
    }

    /** "Set up without Apple/Google": the name, username and password form. */
    fun useLocalSignIn() = edit { c -> c.copy(signIn = c.signIn as? SignInChoice.Local ?: SignInChoice.Local()) }

    /** Home Assistant add-on / SSO: the host signed the person in, so step 1 asks for no account. */
    fun setHAAddonMode(enabled: Boolean) {
        update { s ->
            s.copy(
                build = s.build.copy(haAddon = enabled),
                changes = if (enabled && s.changes.signIn == SignInChoice.None) s.changes.copy(signIn = SignInChoice.External) else s.changes,
            )
        }
    }

    fun setName(name: String) {
        edit { it.copy(name = name, nameEdited = true) }
        // Cleared by hand: it isn't filled in again, after a restart of the app either.
        if (name.isBlank() && _state.value.previousName != null) letPreviousNameGo()
    }

    /** What the person typed, else the name from before a Start over, else the provider's display name. */
    private fun nameAtSignIn(c: SetupChanges, displayName: String?): String =
        if (c.nameEdited) c.name else _state.value.previousName?.name ?: displayName?.trim().orEmpty()

    /** Fill in the name from before a Start over, unless the person has typed one. */
    fun loadPreviousName() {
        val store = previousNameStore ?: return
        if (_state.value.previousName != null) return
        viewModelScope.launch {
            val before = try { store.load() } catch (e: CancellationException) { throw e } catch (e: Exception) { null } ?: return@launch
            if (_state.value.apply.phase != ApplyPhase.NOT_STARTED) return@launch
            update { it.copy(previousName = before) }
            edit { c -> if (c.nameEdited) c else c.copy(name = before.name) }
        }
    }

    private fun letPreviousNameGo() {
        val store = previousNameStore ?: return
        viewModelScope.launch {
            try { store.clear() } catch (e: CancellationException) { throw e } catch (e: Exception) {
                PlatformLogger.w(TAG, "the name from before was not let go: ${e::class.simpleName}")
            }
        }
    }

    /**
     * Setup has ended with an owner on this device: the name from before has done its work. Finished without claiming,
     * the device has none, and setup begins again at the next start: the name is still the one that keeps the CIRIS ID.
     */
    private fun endPreviousName() {
        val a = _state.value.apply
        if (a.phase == ApplyPhase.OWNER_SIGN_IN || (a.phase == ApplyPhase.FINISHED && a.claimed)) letPreviousNameGo()
    }

    /** The age answer, held like every other answer until Apply. */
    fun setAge(answer: AgeAnswer) {
        // "Under 18" is refused on the step (CIRISClient#357) and may be answered again in place: nothing was
        // signed, sent or kept for it, so the next answer is simply the answer.
        edit { it.copy(age = answer) }
    }

    // ═════════════════════════════════════ Steps ═══════════════════════════════════════════════

    /**
     * Next. Always pressable: it advances only when the step has nothing [SetupUiState.missing]; otherwise it
     * marks the missing answers (the screen scrolls to the first) and stays. On Review it does nothing: Apply
     * is its own press. Returns whether it moved.
     */
    fun next(): Boolean {
        val s = _state.value
        if (s.missing.isNotEmpty()) {
            update { it.copy(markMissing = true) }
            return false
        }
        val to = nextOf(s.step, s.steps) ?: return false
        update { it.copy(step = to, markMissing = false) }
        // Leaving Your agent lets the check go (CSD-083 `agent_next` drops `test`): coming back, Next checks again.
        if (s.step == WizardStep.AGENT) dropLlmCheck()
        return true
    }

    fun back() {
        val s = _state.value
        if (s.apply.phase == ApplyPhase.RUNNING) return
        // From a stopped Apply only to step 1, and only where the CIRIS ID was refused (its name) or the request to the
        // other device ended without joining (its code). Every answer stays; the next Apply is a first one, because this
        // one did nothing on the node.
        if (s.apply.identityRefused || s.apply.joinEnded) {
            PlatformLogger.i(TAG, "${if (s.apply.joinEnded) "the join ended" else "the CIRIS ID was refused on this device"}; back to step 1")
            update { it.copy(step = WizardStep.YOU, markMissing = false, apply = ApplyState()) }
            return
        }
        val to = previousOf(s.step, s.steps) ?: return
        update { it.copy(step = to, markMissing = false) }
        if (s.step == WizardStep.AGENT) dropLlmCheck()
    }

    /** "Change" on Review: go to the step that holds that answer. Only to a present step, and not while applying. */
    fun goTo(step: WizardStep) {
        val s = _state.value
        if (step !in s.steps || s.apply.phase == ApplyPhase.RUNNING) return
        // Refused on step 1 (under 18): no step after it is opened.
        if (s.changes.refusedAsMinor && step != WizardStep.YOU) return
        update { it.copy(step = step, markMissing = false) }
    }

    // ═════════════════════════════════════ Reads ═══════════════════════════════════════════════

    private fun reads(f: (SetupReads) -> SetupReads) = update { it.copy(reads = f(it.reads)) }

    /** Whether this device comes from somebody who released it. No answer says nothing. */
    fun loadReleased() {
        viewModelScope.launch {
            val released = try { node.wasReleased() } catch (e: CancellationException) { throw e } catch (e: Exception) { false }
            reads { it.copy(released = released) }
        }
    }

    /** `GET /v1/auth/signin-state`: which providers this node offers. */
    fun loadSigninState() {
        reads { it.copy(signinRead = ReadStatus.LOADING) }
        viewModelScope.launch {
            val st = try { node.signinState() } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            reads { it.copy(signin = st, signinRead = if (st == null) ReadStatus.FAILED else ReadStatus.OK) }
        }
    }

    private fun optionsApi(): SetupOptionsApi? =
        setupOptionsOverride ?: (apiClient as? CIRISApiClient)?.let { ClientSetupOptions(it) }

    private var privacyReadJob: Job? = null

    /** `GET /v1/setup/options`. A pick the node no longer offers falls back to its default. */
    fun loadPrivacyOptions() {
        val api = optionsApi() ?: return reads { it.copy(privacyRead = ReadStatus.FAILED, privacyOptions = null) }
        privacyReadJob?.cancel()
        reads { it.copy(privacyRead = ReadStatus.LOADING) }
        privacyReadJob = viewModelScope.launch {
            val options = try { api.read() } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            if (options == null) return@launch reads { it.copy(privacyRead = ReadStatus.FAILED, privacyOptions = null) }
            reads { it.copy(privacyRead = ReadStatus.OK, privacyOptions = options) }
            val offered = options.shaping?.positions.orEmpty()
            update { s ->
                val p = s.changes.privacy
                s.copy(
                    changes = s.changes.copy(
                        privacy = p.copy(
                            shapingPick = p.shapingPick?.takeIf { it in offered },
                            relayOff = p.relayOff && options.relay?.canOptOut == true,
                            anonymousPick = p.anonymousPick && options.anonymous?.available == true,
                            anonymousAsked = p.anonymousAsked && options.anonymous?.available != true,
                        )
                    )
                )
            }
        }
    }

    /** The anonymous line was tapped: a pick where the node offers the tier, else its refusal is shown and nothing is picked. */
    fun tapAnonymous() {
        val available = _state.value.reads.privacyOptions?.anonymous?.available == true
        edit { c ->
            c.copy(privacy = if (available) c.privacy.copy(anonymousPick = !c.privacy.anonymousPick) else c.privacy.copy(anonymousPick = false, anonymousAsked = true))
        }
    }

    /** The node's consent disclosure: it decides whether the traces question is asked and what it costs. */
    fun loadConsentDisclosure(fetch: suspend () -> ConsentDisclosure) {
        reads { it.copy(disclosureRead = ReadStatus.LOADING) }
        viewModelScope.launch {
            try {
                val d = fetch()
                reads { it.copy(disclosure = d, disclosureRead = ReadStatus.OK) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reads { it.copy(disclosureRead = ReadStatus.FAILED) }
            }
        }
    }

    suspend fun loadAvailableTemplates(fetch: suspend () -> List<AgentTemplateInfo>) {
        reads { it.copy(templatesRead = ReadStatus.LOADING) }
        try {
            val t = fetch()
            reads { it.copy(templates = t, templatesRead = ReadStatus.OK) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "templates read failed: ${errorForLog(e)}")
            reads { it.copy(templatesRead = ReadStatus.FAILED) }
        }
    }

    /**
     * The agent's optional adapters. Those `enabled_by_default` are selected; what the new list no longer
     * offers leaves the selection; the person's other choices stay; `api` is always in.
     */
    suspend fun loadAvailableAdapters(fetch: suspend () -> List<CommunicationAdapter>) {
        reads { it.copy(adaptersRead = ReadStatus.LOADING) }
        try {
            val adapters = fetch()
            val auto = adapters.filter { it.enabled_by_default }.map { it.id }.toSet()
            val withdrawn = _state.value.reads.adapters.map { it.id }.toSet() - adapters.map { it.id }.toSet()
            reads { it.copy(adapters = adapters, adaptersRead = ReadStatus.OK) }
            edit { c -> c.copy(agent = c.agent.copy(enabledAdapterIds = (c.agent.enabledAdapterIds - withdrawn) + auto + "api")) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "adapters read failed: ${errorForLog(e)}")
            reads { it.copy(adaptersRead = ReadStatus.FAILED) }
        }
    }

    private var readingTools: kotlinx.coroutines.Job? = null

    /**
     * Reads the assistant's free tools (CSD-083 §2.7) when Your agent opens, and goes on when the step is left, so Review
     * shows what was read. Again only while none could be read. The person's answers stay.
     */
    fun readFreeTools(fetch: suspend () -> FreeToolList) {
        if (readingTools?.isActive == true || _state.value.changes.agent.freeTools?.readable == true) return
        readingTools = viewModelScope.launch {
            val list = try { fetch() } catch (e: CancellationException) { throw e } catch (e: Exception) {
                PlatformLogger.w(TAG, "free tools read failed: ${errorForLog(e)}")
                toolsThatCouldNotBeRead()
            }
            edit { c -> c.copy(agent = c.agent.copy(freeTools = list)) }
        }
    }

    fun answerTool(id: String, on: Boolean) =
        edit { c -> c.copy(agent = c.agent.copy(toolAnswers = c.agent.toolAnswers + (id to on))) }

    /** What each adapter choice grants the agent (#941). A failure is "could not be listed", never "grants nothing". */
    suspend fun loadToolDisclosure(fetch: suspend () -> ToolDisclosureReport) {
        reads { it.copy(toolsRead = ReadStatus.LOADING) }
        try {
            val d = fetch()
            reads { it.copy(tools = d, toolsRead = ReadStatus.OK) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            reads { it.copy(tools = null, toolsRead = ReadStatus.FAILED) }
        }
    }

    fun toggleToolDisclosureExpanded(groupId: String) = reads { r ->
        r.copy(expandedToolGroups = if (groupId in r.expandedToolGroups) r.expandedToolGroups - groupId else r.expandedToolGroups + groupId)
    }

    fun toolDisclosureFor(adapterId: String): ai.ciris.mobile.shared.models.AdapterToolDisclosure? =
        _state.value.reads.tools?.adapters?.firstOrNull { it.adapter_id == adapterId }

    fun alwaysOnToolDisclosures(): List<ai.ciris.mobile.shared.models.AdapterToolDisclosure> =
        _state.value.reads.tools?.always_on ?: emptyList()

    /** `api` cannot be turned off. */
    fun toggleAdapter(adapterId: String, enabled: Boolean) {
        if (adapterId == "api") return
        edit { c -> c.copy(agent = c.agent.copy(enabledAdapterIds = if (enabled) c.agent.enabledAdapterIds + adapterId else c.agent.enabledAdapterIds - adapterId)) }
    }

    /**
     * Look at a keyset folder WITHOUT importing it (CIRISServer#404): "we could not look" and "we looked and it
     * is empty" are kept apart. Choosing it for Apply is [edit] of `hardware.importDir`.
     */
    fun inspectKeysetDir(dir: String) {
        val src = dir.trim()
        if (src.isBlank()) return
        reads { it.copy(keysetDir = src, keysetRead = ReadStatus.LOADING, keyset = null) }
        viewModelScope.launch {
            val v = try { node.inspectKeyset(src) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            // Another folder was named while this one was looked at: its answer would read as that folder's.
            reads { if (it.keysetDir != src) it else it.copy(keyset = v, keysetRead = if (v == null) ReadStatus.FAILED else ReadStatus.OK) }
        }
    }

    fun clearKeysetInspection() = reads { it.copy(keysetDir = null, keysetRead = ReadStatus.IDLE, keyset = null) }

    /** The bound the agent last said (`bound_s`), for a server the person runs (true) and a hosted provider (false). */
    private val agentBoundS = mutableMapOf<Boolean, Int>()

    /** The check in flight (CSD-083 `test = pending`), and the model list read after a valid key. */
    private var llmCheckJob: Job? = null
    private var llmModelsJob: Job? = null

    /**
     * The person's own provider is checked before Your agent goes on (CSD-083 `needs_check`): they want an assistant
     * and their own provider is drawn. Hosted AI and no assistant are not checked.
     */
    private fun needsLlmCheck(s: SetupUiState): Boolean {
        val agent = s.changes.agent
        return s.step == WizardStep.AGENT && agent.wantsAssistant == true &&
            (agent.llm.mode == LlmMode.OWN || (!s.hostedAiOffered && agent.llm.mode == null))
    }

    /**
     * Next on Your agent (CIRISClient#600; CSD-083 `agent_next`, `agent_next_check`, `agent_next_waiting`). With nothing
     * to check, or a check that already said `valid` for these answers, it goes on. Otherwise it asks the check and the
     * step goes on by itself when the answer is `valid` (`agent_go_on`); any other answer is said at the step, and the
     * step stays. A missing answer is marked as on every step. Returns whether it moved now.
     */
    fun nextOnAgent(
        validate: (suspend (ValidateLlmRequest) -> LlmValidationResult)?,
        listModels: (suspend (ValidateLlmRequest) -> CIRISApiClient.ModelListResult)? = null,
    ): Boolean {
        val s = _state.value
        if (validate == null || !needsLlmCheck(s) || s.missing.isNotEmpty()) return next()
        if (s.reads.llmValidating) return false
        if (s.reads.llmValidation?.passes == true) return next()
        reads { it.copy(llmNextAsked = true) }
        startLlmCheck(validate, listModels)
        return false
    }

    /** "Test the connection" (CSD-083 `agent_test`): the same check, which moves nothing. */
    fun testLlm(
        validate: suspend (ValidateLlmRequest) -> LlmValidationResult,
        listModels: (suspend (ValidateLlmRequest) -> CIRISApiClient.ModelListResult)? = null,
    ) {
        if (_state.value.reads.llmValidating) return
        // Nobody said where the provider is: the field says so, and nothing is sent.
        if (_state.value.changes.agent.llm.address == null) return update { it.copy(markMissing = true) }
        reads { it.copy(llmNextAsked = false) }
        startLlmCheck(validate, listModels)
    }

    /** Stop waiting (CSD-083 `agent_check_stop`): the check is let go and the step stays as it was before Next. */
    fun stopLlmCheck() = dropLlmCheck()

    private fun dropLlmCheck(keepModels: Boolean = false) {
        llmCheckJob?.cancel(); llmCheckJob = null
        if (!keepModels) { llmModelsJob?.cancel(); llmModelsJob = null }
        val r = _state.value.reads
        if (r.llmValidating || r.llmValidation != null || r.llmNextAsked || (!keepModels && r.llmModelsRead != ReadStatus.IDLE)) {
            reads {
                it.copy(llmValidating = false, llmValidation = null, llmNextAsked = false,
                    llmModels = if (keepModels) it.llmModels else null,
                    llmModelsRead = if (keepModels) it.llmModelsRead else ReadStatus.IDLE)
            }
        }
    }

    private fun llmRequest(llm: LlmAnswers) = ValidateLlmRequest(
        provider = canonicalProviderId(llm.provider),
        api_key = if (llm.keyless) "" else llm.apiKey,
        base_url = llm.address,
        model = llm.model.takeIf { it.isNotEmpty() },
    )

    /**
     * `POST /v1/setup/validate-llm` for the answers as they stand, the model on this device included: what it says is the
     * agent's answer, never ours. The agent bounds it (10 s hosted, 30 s for a server the person runs); the client waits
     * [LLM_CHECK_MARGIN_S] more before it says no answer came.
     */
    private fun startLlmCheck(
        validate: suspend (ValidateLlmRequest) -> LlmValidationResult,
        listModels: (suspend (ValidateLlmRequest) -> CIRISApiClient.ModelListResult)?,
    ) {
        llmCheckJob?.cancel()
        val llm = _state.value.changes.agent.llm
        // The agent says its own bound (`bound_s`, CIRISClient#600) on every answer: the last one it gave for this kind
        // of provider is drawn; before any, the agreed 10 s or 30 s.
        val bound = agentBoundS[ownServerCheck(llm)] ?: llmCheckBoundSeconds(llm)
        reads { it.copy(llmValidating = true, llmValidation = null, llmCheckBoundS = bound) }
        llmCheckJob = viewModelScope.launch {
            val result = withTimeoutOrNull((bound + LLM_CHECK_MARGIN_S) * 1_000L) {
                try { validate(llmRequest(llm)) } catch (e: CancellationException) { throw e } catch (e: Exception) {
                    LlmValidationResult(valid = false, message = "Connection failed", error = e.message, answered = false)
                }
            } ?: LlmValidationResult(valid = false, message = "no answer in ${bound + LLM_CHECK_MARGIN_S} s", answered = false)
            // The answers changed while it ran: this answer is about answers no longer on the step.
            if (_state.value.changes.agent.llm != llm) return@launch
            // The model on this device has no list to pick from: the step draws no model field for it.
            onLlmChecked(result, llm, listModels.takeIf { llm.needsModel })
        }
    }

    private fun onLlmChecked(
        result: LlmValidationResult,
        llm: LlmAnswers,
        listModels: (suspend (ValidateLlmRequest) -> CIRISApiClient.ModelListResult)?,
    ) {
        PlatformLogger.i(TAG, "llm check: answered=${result.answered} reason=${result.refusalReason()?.wire ?: "valid"}")
        result.boundS?.takeIf { it > 0 }?.let { agentBoundS[ownServerCheck(llm)] = it }
        reads { it.copy(llmValidating = false, llmValidation = result) }
        // The agent checks the model the person named and refuses a blank one ("No model selected"), so a check with
        // no model also reads the provider's list, for the person to pick from; it moves nothing.
        if (listModels != null && result.answered && (result.passes || llm.model.isBlank())) loadModelsOnce(llm, listModels)
        if (!result.passes) return
        val s = _state.value
        // Only while the answers still ask for this check (CSD-083 `agent_go_on`): "no assistant" chosen meanwhile is
        // Next's own to go on with.
        if (s.reads.llmNextAsked && needsLlmCheck(s) && s.missing.isEmpty()) {
            reads { it.copy(llmNextAsked = false) }
            next()
        }
    }

    /**
     * After a valid key, the provider's models are read ONCE (CIRISClient#600), bounded at [LLM_MODELS_BOUND_S]. The
     * model field is drawn all along with what the person typed; the list is offered under it when it comes, and a list
     * that is not the provider's own says so.
     */
    private fun loadModelsOnce(llm: LlmAnswers, listModels: suspend (ValidateLlmRequest) -> CIRISApiClient.ModelListResult) {
        if (llmModelsJob != null || _state.value.reads.llmModelsRead != ReadStatus.IDLE) return
        reads { it.copy(llmModelsRead = ReadStatus.LOADING) }
        llmModelsJob = viewModelScope.launch {
            val got = withTimeoutOrNull(LLM_MODELS_BOUND_S * 1_000L) {
                try { listModels(llmRequest(llm)) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            }
            if (_state.value.changes.agent.llm.copy(model = llm.model) != llm) return@launch
            val usable = got?.takeIf { it.source != "error" && it.models.isNotEmpty() }
            reads { it.copy(llmModels = usable, llmModelsRead = if (usable == null) ReadStatus.FAILED else ReadStatus.OK) }
            // An empty field takes the provider's recommended model, else its first: written INTO the field, so the
            // person sees it before Next and Next checks it. A model the person typed is never replaced. Only from the
            // provider's own list: a saved list (`source: static`) comes back for a wrong key too, so it proves nothing.
            if (usable != null && usable.isLive && _state.value.changes.agent.llm.model.isBlank()) {
                preselectModel(usable.models)?.let { pickModel(it) }
            }
        }
    }

    /**
     * The provider's models, read as soon as the step can ask for them (CIRISClient#600, the client lead's ruling):
     * a provider with a key once the key is typed, a server the person runs at its address. A key never goes to an address
     * by itself while that may be half typed: where both are typed, Test asks for the list too. `POST /v1/setup/list-models`
     * spends no tokens; it is bounded at [LLM_MODELS_BOUND_S], and the model field stays editable while it loads.
     */
    fun readProviderModels(listModels: (suspend (ValidateLlmRequest) -> CIRISApiClient.ModelListResult)?) {
        val s = _state.value
        val llm = s.changes.agent.llm
        if (listModels == null || !needsLlmCheck(s) || !llm.needsModel) return
        if (if (llm.keyless) llm.address == null else llm.apiKey.isBlank() || llm.needsBaseUrl) return
        loadModelsOnce(llm, listModels)
    }

    // ═══════════════════════ Allowed before Apply: adding this device ═════════════════════════

    private fun addDeviceApi(): AddDeviceSetupApi? =
        addDeviceApiOverride ?: (apiClient as? CIRISApiClient)?.let { ClientAddDeviceSetup(it) }

    private val addDeviceFlow = AddDeviceFlow(
        scope = viewModelScope,
        api = ::addDeviceApi,
        read = { _state.value.addDevice },
        write = { f -> update { it.copy(addDevice = f(it.addDevice)) } },
        changes = _state.map { it.addDevice },
        label = { _state.value.changes.deviceName },
        deviceClass = deviceClassProvider,
        onResume = { update { it.copy(changes = it.changes.copy(path = IdentityPath.EXISTING)) } },
        pollMs = addDevicePollMs,
        retryMs = addDeviceRetryMs,
        retryWindowMs = addDeviceRetryWindowMs,
        retryAfterCapMs = addDeviceRetryAfterCapMs,
    )

    /**
     * New CIRIS ID, or "Already use CIRIS on another device?". A live request locks the path (switching to a new
     * ID over it would make a second identity); cancel it first.
     */
    fun chooseIdentityPath(path: IdentityPath) {
        if (path != _state.value.changes.path && _state.value.addDevice.pathLocked) {
            PlatformLogger.i(TAG, "[addDevice] path switch refused: a request is live (${_state.value.addDevice.phase})")
            return
        }
        edit { it.copy(path = path) }
    }

    /** Ask this node, once, whether a request from before this wizard is live (the restart-resume). A read. */
    fun probeAddDevice() = addDeviceFlow.probe()
    fun setAddDeviceContact(value: String) = addDeviceFlow.setContact(value)
    /** Send the request to the other device now (allowed before Apply; the step says so). */
    fun sendAddDeviceRequest() = addDeviceFlow.send()
    fun askCancelAddDevice() = addDeviceFlow.askCancel()
    fun confirmCancelAddDevice() = addDeviceFlow.confirmCancel()
    fun dismissCancelAddDevice() = addDeviceFlow.dismissCancel()

    // ═════════════════════════════════════ Apply ═══════════════════════════════════════════════

    private val host = object : ApplyHost {
        override val build get() = _state.value.build
        override val changes get() = _state.value.changes
        override val privacyOptions get() = _state.value.reads.privacyOptions
        override val optionsApi get() = this@SetupViewModel.optionsApi()
        override val addDevice get() = addDeviceFlow
        override fun apply() = _state.value.apply
        override fun updateApply(f: (ApplyState) -> ApplyState) = update { it.copy(apply = f(it.apply)) }
        override suspend fun keepOnDevice(keyId: String?) = this@SetupViewModel.keepOnDevice(keyId)
        override fun setupRequest() = completeSetupRequest(_state.value.build, _state.value.changes, generateAdminPassword())
        override suspend fun agentSetupLanded() { onAgentSetupLanded?.invoke() }
    }

    private val runner = SetupApplyRunner(
        node = this.node,
        host = host,
        itemTimeoutMs = itemTimeoutMs,
        ownerStandingAskMs = ownerStandingAskMs,
        ownerStandingMaxAskMs = ownerStandingMaxAskMs,
        ownerStandingWindowMs = ownerStandingWindowMs,
    )

    private var applyJob: Job? = null

    private val busy: Boolean get() = applyJob?.isActive == true

    /**
     * **Apply** (Review's one press). Runs the items in order ([ApplyState.items]), each with its own outcome.
     * Refused when a step still misses an answer, or Apply is already running (one press, one run: a second
     * claim would make two owners, CIRISClient#69). [claimPin] reads the node's claim-PIN file (bounded wait).
     */
    fun apply(claimPin: suspend () -> String?, nodeCode: suspend () -> String? = { null }): Boolean {
        val s = _state.value
        if (busy || s.apply.phase != ApplyPhase.NOT_STARTED) return false
        // A held sign-in the node will have forgotten by the time Apply reaches it: sign in again first. The margin
        // is the identity and the claim, each of which may take the item's whole wait.
        val held = (s.changes.signIn as? SignInChoice.Provider)?.hold
        if (held != null && nowMs() + HOLD_APPLY_MARGIN_MS >= held.expiresAtMs) {
            PlatformLogger.w(TAG, "apply refused: the held sign-in has lapsed or will before the claim; back to step 1")
            update {
                it.copy(
                    step = WizardStep.YOU,
                    markMissing = false,
                    changes = it.changes.copy(signIn = SignInChoice.None).normalized(),
                    held = HeldSignInState(HeldSignInPhase.FAILED, (s.changes.signIn as SignInChoice.Provider).provider, reasonId = HOLD_EXPIRED),
                )
            }
            return false
        }
        val gap = s.steps.firstOrNull { missing(it, s.build, s.changes, s.addDevice).isNotEmpty() }
        if (gap != null) {
            update { it.copy(step = gap, markMissing = true) }
            return false
        }
        val lock = requireSignInEffective(s.build, s.changes)
        applyJob = viewModelScope.launch {
            // Not asked of an owner who sets up the assistant: what they chose stands.
            if (s.changes.path != IdentityPath.OWNER) try { signInLockChooser?.invoke(lock) } catch (e: CancellationException) { throw e } catch (e: Exception) {
                PlatformLogger.w(TAG, "sign-in lock not kept: ${e::class.simpleName}")
            }
            runner.start(claimPin, nodeCode)
            endPreviousName()
        }
        return true
    }

    /** Try one item again; what landed is not redone. False when it may not be retried or Apply is running. */
    fun retry(item: ApplyItem): Boolean {
        if (busy || !_state.value.apply.outcome(item).retryable) return false
        applyJob = viewModelScope.launch { runner.retry(item); endPreviousName() }
        return true
    }

    /** After the claim did not land: finish without it, by choice (an agent build still sends the agent's setup). */
    fun finishWithoutClaim(): Boolean {
        if (busy || _state.value.apply.phase != ApplyPhase.STOPPED || _state.value.apply.claimed) return false
        applyJob = viewModelScope.launch { runner.finishWithoutClaim(); endPreviousName() }
        return true
    }

    /** The owner session Apply obtained, handed to the app once. Null when there was none. */
    fun takeOwnerSession(): OwnerSession? {
        val s = _state.value.apply.session ?: return null
        update { it.copy(apply = it.apply.copy(session = null)) }
        return s
    }

    /** The session the add-a-device path collected (kept for the app's existing hand-off). */
    fun takeCollectedSession(): OwnerSession? =
        _state.value.apply.session?.takeIf { it.source == SessionSource.ADD_DEVICE }?.let { takeOwnerSession() }

    /** What is kept on this device only: the device name, a typed place, the rough-location answer, the name this ID is shown by. */
    private suspend fun keepOnDevice(keyId: String?) {
        val c = _state.value.changes
        val store = deviceStore ?: SetupDeviceStore { k, v -> ai.ciris.mobile.shared.platform.createSecureStorage().save(k, v) }
        val deviceName = c.deviceName.trim()
        if (deviceName.isNotBlank()) {
            try { store.save(PREF_DEVICE_NAME, deviceName) } catch (e: CancellationException) { throw e } catch (e: Exception) {
                PlatformLogger.w(TAG, "device name not kept: ${e::class.simpleName}")
            }
        }
        placeKeptHere(_state.value.build, c)?.let { place ->
            try { store.save(PlaceHereStore.STORAGE_KEY, place) } catch (e: CancellationException) { throw e } catch (e: Exception) {
                PlatformLogger.w(TAG, "place not kept: ${e::class.simpleName}")
            }
        }
        if (c.privacy.localCommunity != LocalCommunityIntent.UNANSWERED) {
            try { localCommunityIntentStore?.set(c.privacy.localCommunity) } catch (e: CancellationException) { throw e } catch (e: Exception) { }
        }
        val name = c.name.trim()
        if (c.path == IdentityPath.NEW && name.isNotBlank()) {
            // The key is filed under this name, unless it came from a folder or a token.
            val hw = c.effectiveHardware
            val leads = hw.importDir.isNullOrBlank() && hw.linkExistingKey.isBlank()
            try { store.save(ai.ciris.mobile.shared.auth.PreviousName.SETUP_KEY, ai.ciris.mobile.shared.auth.PreviousName(name, leads).stored()) }
            catch (e: CancellationException) { throw e } catch (e: Exception) { }
        }
        if (keyId != null && name.isNotBlank()) {
            // The name the owner typed is the only readable name this ID has (0.6 holds none).
            ai.ciris.mobile.shared.ceg.PersonNames.learnOwn(keyId, name)
            try { store.save(ai.ciris.mobile.shared.ceg.PersonNames.OWN_STORE_KEY, ai.ciris.mobile.shared.ceg.PersonNames.ownStored(keyId, name)) }
            catch (e: CancellationException) { throw e } catch (e: Exception) { }
        }
    }

    /** Start over (Back to login, or a node that already has an owner). */
    fun resetState() {
        applyJob?.cancel()
        applyJob = null
        heldJob?.cancel()
        heldJob = null
        addDeviceFlow.stop()
        placeFinder.clear()
        readingTools?.cancel()
        _state.value = SetupUiState(build = _state.value.build.copy(hasAgent = build0.hasAgent))
    }

    /**
     * The signed-in owner of this device sets up its AI assistant (CIRISClient#743): the wizard opens on the assistant's own
     * step, with nothing of an earlier run. That they want one is what opened it.
     */
    fun beginForOwner() {
        val language = _state.value.changes.agent.preferredLanguage
        resetState()
        update {
            it.copy(
                build = it.build.copy(hasAgent = true),
                step = WizardStep.AGENT,
                changes = SetupChanges(
                    path = IdentityPath.OWNER,
                    agent = AgentAnswers(wantsAssistant = true, llm = LlmAnswers(mode = LlmMode.OWN), preferredLanguage = language),
                ),
            )
        }
    }

    companion object {
        /** POST /v1/self/identity: this home already holds a key under that name (0.6 rev 17). */
        const val ALIAS_HELD = "self_identity.alias_held"
        /** A held sign-in was asked for where none is offered (the client's own reason id; no browser was opened). */
        const val HELD_NOT_OFFERED = "auth.browser_signin.not_offered"
        /** Where the device name is kept on this device. */
        const val PREF_DEVICE_NAME = "device_friendly_name"
        /** A claim got no answer and the owner read got none either. */
        const val CLAIM_NOT_KNOWN = "claim.not_known"
        /** An item not sent for want of an owner session. */
        const val NO_OWNER_SESSION = "setup.no_owner_session"
        /** A follow-up that did not answer within the item's wait. */
        const val STEP_TIMED_OUT = "setup.step_timed_out"
        /** The agent's own reasons for a 409 when the node was not asked (`checked: false`). */
        const val OWNER_STANDING_UNREADABLE = "owner_standing_unreadable"
        const val OWNER_STANDING_UNAVAILABLE = "owner_standing_unavailable"
        const val NO_NODE = "no_node"
        const val ADD_DEVICE_JOIN_IN_FLIGHT = "add_device.join_in_flight"
        const val ADD_DEVICE_UNREACHABLE = "add_device.unreachable"
        const val ADD_DEVICE_OWNER_ROUTE_PENDING = "add_device.owner_route_pending"
        /** This device runs without its mesh, so it can hold no request. */
        const val ADD_DEVICE_NO_TRANSPORT = "add_device.no_transport"
        // The held sign-in's ends (CIRISServer#980). The node's ids are English on the wire (KNOWN_UNLOCALIZED), so
        // each has the client's own sentence under `mobile.auth_oauth_*`.
        const val HOLD_EXPIRED = "auth.oauth.hold_expired"
        const val HOLD_UNKNOWN = "auth.oauth.hold_unknown"
        const val HOLD_WRONG_PROVIDER = "auth.oauth.hold_wrong_provider"
        const val HOLD_INTENT_INVALID = "auth.oauth.intent_invalid"
        const val HELD_TIMED_OUT = "auth.browser_signin.timed_out"
        const val HELD_NEVER_ARRIVED = "auth.browser_signin.never_arrived"
        /** Apply needs this much of a held sign-in's life left: the identity and the claim may each take 90 s. */
        const val HOLD_APPLY_MARGIN_MS = 5 * 60_000L
    }
}
