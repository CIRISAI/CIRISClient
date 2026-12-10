package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.models.federation.FederationConsentScopes

import ai.ciris.mobile.shared.CIRISBuild
import ai.ciris.mobile.shared.config.CIRISConfig
import ai.ciris.mobile.shared.models.*
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.createSecureStorage
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.CIRISApiClientProtocol
import ai.ciris.mobile.shared.api.DeviceAuthRefused
import ai.ciris.mobile.shared.api.LocationResultData
import ai.ciris.mobile.shared.models.safety.AgeBand

private const val TAG = "SetupViewModel"

/**
 * ViewModel for Setup Wizard state management.
 *
 * Source: android/app/src/main/java/ai/ciris/mobile/setup/SetupViewModel.kt
 * and android/app/src/main/java/ai/ciris/mobile/setup/SetupWizardActivity.kt
 *
 * Supports two LLM modes:
 * - CIRIS Proxy (free for Google OAuth users): Uses Google ID token with CIRIS hosted proxy
 * - BYOK (Bring Your Own Key): User provides their own API key from OpenAI/Anthropic/etc
 *
 * Key features:
 * - StateFlow for reactive UI updates
 * - Form validation with detailed error messages
 * - LLM validation (test call before setup completion)
 * - Auto-generated admin password (users don't set this)
 * - Google OAuth support for CIRIS proxy mode
 * - Survives configuration changes and app backgrounding (extends ViewModel)
 */
class SetupViewModel(
    private val apiClient: CIRISApiClientProtocol,
    /**
     * Does the attached node carry a brain? (CIRISServer#479 — the probed
     * `ClientMode`, not `CIRISBuild.HAS_AGENT`.) Decides whether the setup flow
     * includes the AI/assistant steps. Defaults to `false`: a wizard that has
     * not yet learned the answer must not ask a brainless node's owner to
     * configure an LLM.
     */
    private val hasAgent: Boolean = false,
    /**
     * The add-device calls (CSD-093). Null = the real client's, on the LOCAL
     * node; tests inject a fake.
     */
    private val addDeviceApiOverride: ai.ciris.mobile.shared.api.AddDeviceSetupApi? = null,
    /** The PRIVACY step's two calls (CSD-088). Null = the real client's; tests inject a scripted node. */
    private val setupOptionsOverride: ai.ciris.mobile.shared.api.SetupOptionsApi? = null,
    /** Where the "local communities" answer is kept: this device only. Null keeps it for this run only. */
    private val localCommunityIntentStore: LocalCommunityIntentStore? = null,
    /**
     * The claim-time base-link approval ([ai.ciris.mobile.shared.approvals.ClaimAnchor]). Null =
     * the real client's, built when it runs; tests inject one over a fake.
     */
    private val claimAnchorOverride: ai.ciris.mobile.shared.approvals.ClaimAnchor? = null,
    /** How long to wait between `GET /v1/setup/add-device` polls (the node itself asks its peer every 3 s). */
    private val addDevicePollMs: Long = 2_500,
    /** How long between re-sends while the other device is unreachable (CIRISServer#792). */
    private val addDeviceRetryMs: Long = 10_000,
    /** How long to keep re-sending before showing the refusal with a manual Retry. */
    private val addDeviceRetryWindowMs: Long = 5 * 60_000,
    /**
     * The most a node's `Retry-After` may hold one re-send back
     * (`add_device.owner_route_pending`, CIRISServer#798): honoured, bounded.
     */
    private val addDeviceRetryAfterCapMs: Long = 30_000,
    /** How long the wizard waits for a claim to settle before ending it as failed (CSD-083 PRIORITY). */
    private val claimSettleTimeoutMs: Long = 90_000,
    /**
     * The wait while the node has not read the owner's standing yet (CSD-082):
     * the first gap, doubling up to [ownerStandingMaxAskMs], for at most
     * [ownerStandingWindowMs] in all (counted from the gaps, not a clock); then
     * the line and the "Check again" press, not a failure.
     */
    private val ownerStandingAskMs: Long = 2_000,
    private val ownerStandingMaxAskMs: Long = 30_000,
    private val ownerStandingWindowMs: Long = 5 * 60_000,
    /**
     * The local node's edition for the add-device request: null reads
     * `GET /v1/federation/conformance` through the real client (and treats a
     * double with no real client as 0.5.x). Tests inject.
     */
    private val nodeEditionProvider: (suspend () -> ai.ciris.mobile.shared.models.capability.NodeEdition)? = null,
    /**
     * The re-read after a claim or a setup completion got no answer. Null reads the real
     * client: the node's owner probe, and the agent's `GET /v1/setup/status`. Tests inject.
     */
    private val ownerProbeProvider: (suspend () -> ai.ciris.mobile.shared.models.NodeOwnershipProbe)? = null,
    private val setupRequiredReader: (suspend () -> Boolean)? = null,
    /** This device's class for the 0.6 request: `phone` on Android and iOS, `laptop` elsewhere. Tests inject. */
    private val deviceClassProvider: () -> String = {
        // The classes the node accepts are phone, laptop, server, embedded, service.
        when (ai.ciris.mobile.shared.platform.getPlatform()) {
            ai.ciris.mobile.shared.platform.Platform.ANDROID, ai.ciris.mobile.shared.platform.Platform.IOS -> "phone"
            else -> "laptop"
        }
    },
) : ViewModel() {

    private val _state = MutableStateFlow(initialState())

    /** The wizard's starting state. The add-device path asks for a local account only with an agent. */
    // No local account is asked on the add-device path: the join writes the owner's account on this node (CSD-093).
    private fun initialState() = SetupFormState(addDevice = AddDeviceSetupState())
    val state: StateFlow<SetupFormState> = _state.asStateFlow()

    /** The running self-claim, so a settle timeout can end it instead of leaving it to land late. */
    private var claimJob: Job? = null

    // OAuth poll job for adapter wizard
    private var adapterOAuthPollJob: Job? = null

    // Location search debounce job
    private var locationSearchJob: Job? = null

    // Available LLM providers for BYOK mode
    /**
     * LLM providers, **keyless first**.
     *
     * The two that need no API key used to sit at positions 12 and 13 of a
     * 15-item dropdown, under a default (`OpenAI`) that disables Next with "API
     * key is required" and signposts nothing. A user with no key had three
     * working paths and no way to find them. Ordering is the whole fix — the
     * list is otherwise unchanged.
     */
    val availableProviders = listOf(
        "local_inference" to "Local Inference Server",
        "local" to "Local (Ollama)",
        "openai" to "OpenAI",
        "anthropic" to "Anthropic",
        "google" to "Google AI",
        "openrouter" to "OpenRouter",
        "groq" to "Groq",
        "together" to "Together AI",
        "mistral" to "Mistral",
        "cohere" to "Cohere",
        "deepseek" to "DeepSeek",
        "deepinfra" to "DeepInfra",
        "xai" to "xAI (Grok)",
        "azure" to "Azure OpenAI",
        "openai_compatible" to "OpenAI Compatible",
        "other" to "Other"
    )

    // ========== Google OAuth State ==========
    // Source: SetupViewModel.kt:68-80, SetupWizardActivity.kt:110-174

    /**
     * Set Google/Apple OAuth state from successful sign-in.
     *
     * Setup mode is determined by OAuth provider:
     * - Google or Apple OAuth → CIRIS_PROXY (free AI via CIRIS proxy)
     * - Any other provider → BYOK (bring your own key)
     *
     * Source: SetupViewModel.kt:68-80
     */
    fun setGoogleAuthState(
        isAuth: Boolean,
        idToken: String?,
        email: String?,
        userId: String?,
        provider: String = "google"
    ) {
        // CIRIS_PROXY only for Google or Apple OAuth, otherwise BYOK
        val isCirisEligible = isAuth && (provider == "google" || provider == "apple")

        _state.value = _state.value.copy(
            isGoogleAuth = isAuth,
            googleIdToken = idToken,
            googleEmail = email,
            googleUserId = userId,
            oauthProvider = provider,
            // Setup mode: CIRIS_PROXY for Google/Apple OAuth, BYOK otherwise.
            // Preserve only an EXPLICIT LLM-mode choice (BYOK / CIRIS_PROXY). The
            // default is LOCAL_ON_DEVICE (non-null), so a bare `!= null` guard
            // would ALWAYS win and a ciris-eligible OAuth would never get
            // CIRIS_PROXY — the "forced BYOK despite Google login" bug. Treat the
            // LOCAL_ON_DEVICE default as "unchosen" so OAuth eligibility applies.
            setupMode = initialSetupMode(_state.value.setupMode, isCirisEligible),
            // OAuth no longer forks the flow. QUICK_SETUP existed to let an
            // authenticated user skip a welcome screen that collected nothing;
            // with WELCOME merged into screen 1 there is nothing to skip, and
            // the fork was what made the trace-consent checkbox unreachable on
            // the non-OAuth path while showing a disabled one on the OAuth path.
            currentStep = _state.value.currentStep,
            // Auto-derive the Fed-ID label from the OAuth identity (email local-
            // part, else the userId) until the user edits the label directly.
            federationIdentity = _state.value.federationIdentity.let { fed ->
                if (isAuth && !fed.labelManuallyEdited && !fed.minted && !fed.admitted) {
                    fed.copy(label = deriveFedLabel(email ?: userId))
                } else {
                    fed
                }
            }
        )
    }

    // ========== Setup Mode ==========
    // Source: SetupViewModel.kt:82-85

    /**
     * Set the LLM setup mode (CIRIS_PROXY or BYOK).
     */
    fun setSetupMode(mode: SetupMode) {
        _state.value = _state.value.copy(setupMode = mode)
    }

    // ========== Home Assistant Addon Mode ==========

    /**
     * Enable Home Assistant addon mode (also used by CIRISMedical, CIRISLegal, etc. via SSO).
     * In this mode:
     * - Login is skipped (HA/SSO handles auth via ingress provider)
     * - User creation is optional (handled in QuickSetup)
     * - Uses unified flow: WELCOME → QUICK_SETUP → COMPLETE
     * - QuickSetup provides BYOK configuration without requiring user account setup
     * - Defaults to BYOK mode since users provide their own API key
     */
    fun setHAAddonMode(enabled: Boolean) {
        _state.value = _state.value.copy(
            isHAAddonMode = enabled,
            // HA/SSO addon mode defaults to BYOK (user provides API key, no CIRIS proxy)
            setupMode = if (enabled) SetupMode.BYOK else _state.value.setupMode
        )
    }

    /**
     * Select the on-device Gemma 4 provider inside BYOK mode.
     *
     * This is a convenience wrapper the wizard UI calls when the user
     * taps the "Mobile Local (On-Device)" option in the provider
     * dropdown. It sets the canonical backend provider id
     * [LOCAL_ON_DEVICE_PROVIDER_ID] in `llmProvider`, clears any
     * previously entered API key, and pre-populates the loopback base
     * URL the Python adapter serves on. Users can still come back and
     * choose a different provider (e.g. OpenAI as a backup) if they
     * want cloud fallback — the on-device adapter runs in parallel at
     * [Priority.HIGH] so the LLM bus routes local-first.
     */
    fun selectLocalOnDeviceProvider() {
        _state.value = _state.value.copy(
            setupMode = SetupMode.BYOK,
            // Choosing on-device inference IS choosing an AI. setLlmProvider()
            // clears runWithoutAi for exactly this reason and this path did
            // not, so a person who said "without AI" and then picked on-device
            // would have sent BOTH answers — run_without_ai=true beside a
            // configured local provider. Two answers to one question, and the
            // agent picks whichever it reads first.
            runWithoutAi = false,
            llmProvider = LOCAL_ON_DEVICE_PROVIDER_ID,
            llmApiKey = "",
            llmBaseUrl = LOCAL_ON_DEVICE_BASE_URL,
            llmModel = LOCAL_ON_DEVICE_DEFAULT_MODEL,
        )
    }

    /**
     * A mint that failed before the claim (not alias_held, which claims with the
     * held key). Always ends this claim attempt; returns false.
     */
    private suspend fun mintFailed(client: CIRISApiClient, e: Exception): Boolean {
        PlatformLogger.w(TAG, "[ORDER] fedid_mint failed before the claim: ${e.message}")
        setStepOutcome { it.copy(mint = outcomeOf(e)) }
        // An OWNED node turns the mint away: once a ROOT exists,
        // POST /v1/self/identity is owner-gated (ciris-server 0.5.231
        // src/identity.rs:1815) and this is the setup session. That is
        // not a fed-ID failure, it is a node with an owner — name it.
        if (settleOnOwnedNode(client, "fedid_mint refused")) return false
        _state.value = _state.value.copy(
            ownershipClaim = _state.value.ownershipClaim.copy(
                inProgress = false,
                claimed = false,
                error = "Could not create your federation identity: ${e.message}",
                errorRecoverable = true,
            )
        )
        return false
    }

    companion object {
        /** POST /v1/self/identity: this home already holds a key under that alias (0.6 rev 17). */
        internal const val ALIAS_HELD = "self_identity.alias_held"
        /** POST /v1/self/age on a 0.6 node before its producer lands: 501, the age is not recorded yet. */
        const val AGE_AWAITS_PERSIST = "self.age_awaits_persist"
        /**
         * Scope carried on the under-18 stewardship request (CC 0.5.1 §2580).
         * Names the adult's relationship to the minor as RESPONSIBILITY, not
         * property — a steward is responsible *for* a ward, never a holder *of*
         * one. Used as the interim delegation-offer scope until the dedicated
         * minor steward-binding endpoint lands.
         */
        const val STEWARD_SCOPE = "steward:responsible-for"

        /**
         * SecureStorage key for the OPTIONAL friendly per-device name the wizard
         * collects (e.g. "Mac mini"). Client-side only — there is no server field
         * for it on the wizard's mint/claim requests yet. Read by the UI to label
         * "this device" (e.g. the My Identity device roster / node switcher).
         */
        const val PREF_DEVICE_NAME = "device_friendly_name"

        /** A claim got no answer: whether it landed is not known until the owner is read. */
        const val CLAIM_NOT_KNOWN = "claim.not_known"

        /** How many times a cancel with no answer re-reads the join before it stays "not known". */
        const val ADD_DEVICE_CANCEL_REREADS = 3

        /** 0.6: one join is already live, so a second POST is refused (`add_device.join_in_flight`). */
        const val ADD_DEVICE_JOIN_IN_FLIGHT = "add_device.join_in_flight"

        /** The client's own reason ids for a step it never sent or could not finish. Ids, not sentences. */
        const val NO_OWNER_SESSION = "setup.no_owner_session"
        const val STEP_TIMED_OUT = "setup.step_timed_out"

        /** The claim did not settle within the wait and was ended (CSD-083 PRIORITY). */
        const val CLAIM_SETTLE_TIMEOUT = "claim.settle_timeout"

        /** The agent's own reasons for a 409 when the node was not asked (`checked: false`). */
        const val OWNER_STANDING_UNREADABLE = "owner_standing_unreadable"
        const val OWNER_STANDING_UNAVAILABLE = "owner_standing_unavailable"
        const val NO_NODE = "no_node"

        /** `POST /v1/setup/add-device/complete` before the other device approved (409, `src/add_device.rs:812-820`). */
        const val ADD_DEVICE_NOT_APPROVED = "add_device.not_approved"

        /** v0.5.231's `failed` detail when the other device no longer held the request (`format!("{other:?}")` of `JoinAnswer::Unknown`). */
        const val OLDER_NODE_GONE_DETAIL = "Unknown"

        /** 502 while the other device cannot be reached (retried, CIRISServer#792). */
        const val ADD_DEVICE_UNREACHABLE = "add_device.unreachable"

        /**
         * 503 + `Retry-After` while the other device's signed route (with its
         * transit pair) has not reached this node (CIRISServer#798,
         * `src/add_device.rs:1363`). Retried after the node's Retry-After.
         */
        const val ADD_DEVICE_OWNER_ROUTE_PENDING = "add_device.owner_route_pending"

        /** 409 on DELETE once the claim was applied: nothing left to cancel. */
        const val ADD_DEVICE_ALREADY_OWNED = "add_device.already_owned"

        /** Canonical backend provider id for on-device Gemma 4 inference. */
        const val LOCAL_ON_DEVICE_PROVIDER_ID = "mobile_local"

        /** Display label shown in the BYOK provider dropdown. */
        const val LOCAL_ON_DEVICE_DISPLAY_NAME = "Mobile Local (On-Device)"

        /** Default model id used when the user picks on-device mode. */
        const val LOCAL_ON_DEVICE_DEFAULT_MODEL = "gemma-4-e2b"

        /**
         * Provider ids that point at a local OpenAI-compatible Ollama
         * server (on the device's loopback, or a LAN box reached via it).
         * Selecting one of these in the wizard pre-fills the canonical
         * local defaults below so the local-login path is one-tap.
         */
        val LOCAL_OLLAMA_PROVIDER_IDS = listOf("local", "openai_compatible")

        /**
         * Default base URL for a local Ollama server. Loopback by design:
         * a bare local install serves here, and emulator/CI bridges
         * (adb reverse, socat) map this onto a LAN inference box without
         * leaking an environment-specific IP into the saved config.
         */
        const val LOCAL_OLLAMA_BASE_URL = "http://localhost:11434/v1"

        /** Default local model — Gemma 4 e2b QAT fits an 8GB box at ~12 tok/s. */
        const val LOCAL_OLLAMA_DEFAULT_MODEL = "gemma4:e2b-it-qat"

        /**
         * Loopback base URL of the on-device OpenAI-compatible server
         * spawned by the Mobile Local LLM Python adapter. Kept in sync
         * with `MobileLocalLLMConfig.base_url()` in the Python side.
         */
        const val LOCAL_ON_DEVICE_BASE_URL = "http://127.0.0.1:8091/v1"

        /**
         * Map the current `llmProvider` state value to the canonical
         * backend provider id expected by `/v1/setup/complete` and
         * `/v1/setup/validate-llm`.
         *
         * The BYOK dropdown stores the canonical id (`anthropic`, `groq`,
         * `local_inference`, …) directly in state, so the pass-through
         * case is the common path. The explicit display-label cases
         * exist only as a back-compat shim for older state (e.g. saved
         * setup data from a previous build) that still carries raw
         * labels like `"Anthropic"`.
         *
         * Without this mapping, a user who picks any non-OpenAI
         * provider from the dropdown would silently have their
         * `llm_provider` serialised as `"openai"` because the old
         * when-block only matched display labels.
         */
        fun canonicalProviderId(value: String): String = when (value) {
            "" -> "openai"
            // Legacy display-label → canonical id mapping (pre-canonical
            // state, kept for back-compat).
            "OpenAI" -> "openai"
            "Anthropic" -> "anthropic"
            "Google AI" -> "google"
            "OpenRouter" -> "openrouter"
            "Groq" -> "groq"
            "Together AI" -> "together"
            "Azure OpenAI" -> "other"
            "LocalAI", "Local LLM" -> "local"
            "OpenAI Compatible" -> "openai_compatible"
            LOCAL_ON_DEVICE_DISPLAY_NAME -> LOCAL_ON_DEVICE_PROVIDER_ID
            // Canonical ids coming straight from `availableProviders`
            // pass through unchanged.
            else -> value
        }
    }

    // ========== LLM Configuration (BYOK mode) ==========
    // Source: SetupViewModel.kt:87-105

    /**
     * Set the LLM provider for BYOK mode.
     * Examples: "OpenAI", "Anthropic", "Azure OpenAI", "LocalAI"
     */
    fun setLlmProvider(provider: String) {
        val current = _state.value
        // Pre-fill canonical local-Ollama defaults when a local provider is
        // chosen and the fields are still empty. Keeps the local-login path
        // one-tap while leaving any value the user already typed untouched.
        val isLocalOllama = provider in LOCAL_OLLAMA_PROVIDER_IDS
        _state.value = current.copy(
            llmProvider = provider,
            // Picking a provider IS the answer to "what powers it" — the two
            // choices are mutually exclusive, so selecting one clears the other.
            runWithoutAi = false,
            llmBaseUrl = if (isLocalOllama && current.llmBaseUrl.isEmpty()) {
                LOCAL_OLLAMA_BASE_URL
            } else {
                current.llmBaseUrl
            },
            llmModel = if (isLocalOllama && current.llmModel.isEmpty()) {
                LOCAL_OLLAMA_DEFAULT_MODEL
            } else {
                current.llmModel
            },
        )
    }

    /**
     * Set the LLM API key for BYOK mode.
     */
    fun setLlmApiKey(key: String) {
        _state.value = _state.value.copy(llmApiKey = key)
    }

    /**
     * Set the LLM base URL (optional, for custom providers).
     */
    fun setLlmBaseUrl(url: String) {
        _state.value = _state.value.copy(llmBaseUrl = url)
    }

    /**
     * Set the LLM model (optional, provider default used if empty).
     */
    fun setLlmModel(model: String) {
        _state.value = _state.value.copy(llmModel = model)
    }

    // ========== User Account (non-Google users) ==========
    // Source: SetupViewModel.kt:107-120

    /**
     * Set the username for local user account.
     */
    fun setUsername(username: String) {
        val s = _state.value
        val fed = s.federationIdentity
        // Auto-derive the Fed-ID label from the username until the user edits the
        // label field directly — one fewer field to fill on the YOU step.
        val newFed =
            if (!fed.labelManuallyEdited && !fed.minted && !fed.admitted) {
                fed.copy(label = deriveFedLabel(username))
            } else {
                fed
            }
        _state.value = s.copy(username = username, federationIdentity = newFed)
    }

    /** Derive a federation-identity label from a username / email / OAuth id: the
     *  email local-part when it looks like an email, else the trimmed seed. */
    private fun deriveFedLabel(seed: String?): String {
        val s = (seed ?: "").trim()
        val derived = (if ("@" in s) s.substringBefore("@") else s).trim()
        // A NAME, NOT A BLANK. An OAuth identity that returns neither an email
        // nor a usable subject left this empty, and an empty label fails
        // isLabelValid() — so the person was blocked on screen 1 by a field they
        // never filled in and could not see a reason for. A default they can
        // read and overwrite is better than an empty box that silently blocks
        // Next.
        return derived.ifBlank { FederationIdentitySetupState.DEFAULT_FED_LABEL }
    }

    /**
     * Set the email for local user account.
     */
    fun setEmail(email: String) {
        _state.value = _state.value.copy(email = email)
    }

    /**
     * Set the password for local user account.
     */
    fun setUserPassword(password: String) {
        _state.value = _state.value.copy(userPassword = password)
    }

    fun setUserPasswordConfirm(password: String) {
        _state.value = _state.value.copy(userPasswordConfirm = password)
    }

    /**
     * Set the OPTIONAL friendly per-device name (e.g. "Mac mini"). Distinct from
     * the federation-identity label (which names the human's fed-ID). Empty is
     * allowed. Stored only in state here; persisted as a client-side preference
     * on a successful ownership claim (see [claimLocalNodeOwnership]).
     */
    fun setDeviceName(name: String) {
        _state.value = _state.value.copy(deviceName = name)
    }

    fun setSecureWith2FA(enabled: Boolean) {
        PlatformLogger.i(TAG, "setSecureWith2FA: 2FA (CIRISVerify hardware factor) ${if (enabled) "ON" else "OFF"}")
        _state.value = _state.value.copy(secureWith2FA = enabled)
    }

    /**
     * Opt IN / OUT of announcing THIS DEVICE to the federation (default ON — it
     * is the floor for service; announce is per device, CIRISServer#655). Never
     * offered to an under-18 or undeclared account: the claim reads
     * [SetupFormState.announcesThisDevice]. When ON, a successful claim promotes ownership
     * self→FEDERATION + enables the node's identity announce, applied best-effort
     * post-claim (see [claimLocalNodeOwnership]); takes effect on next boot.
     */
    fun setAnnounceOwnership(enabled: Boolean) {
        PlatformLogger.i(TAG, "setAnnounceOwnership: federation announce ${if (enabled) "ON (opt-in)" else "OFF (private)"}")
        _state.value = _state.value.copy(announceOwnership = enabled)
    }

    /**
     * The answer to "Local communities tied to where you are" (JOIN). Kept on this device only: it writes
     * to the device's secure storage and to no node, and no request is made (CSD-088 §2.2, CSD-102).
     */
    fun setLocalCommunityIntent(answer: LocalCommunityIntent) {
        _state.value = _state.value.copy(localCommunityIntent = answer)
        val store = localCommunityIntentStore ?: return
        viewModelScope.launch { store.set(answer) }
    }

    // ========== PRIVACY step (CSD-088 §2.5, §4) ==========

    private fun setupOptionsApi(): ai.ciris.mobile.shared.api.SetupOptionsApi? =
        setupOptionsOverride ?: (apiClient as? CIRISApiClient)?.let { ai.ciris.mobile.shared.api.ClientSetupOptions(it) }

    private fun privacy(change: (SetupPrivacyState) -> SetupPrivacyState) {
        _state.value = _state.value.copy(privacy = change(_state.value.privacy))
    }

    /** A change to a choice clears the refusal and the result: they were about the choices as they were. */
    private fun privacyEdit(change: (SetupPrivacyState) -> SetupPrivacyState) =
        privacy { change(it).copy(result = PrivacyResult.NONE, refusal = null) }

    private var privacyReadJob: Job? = null

    /**
     * Read the node's options (step opens, Back, Try again). The picks the new answer still allows are kept;
     * a pick the node no longer offers falls back to its default (CSD-088 §4.7).
     */
    fun loadPrivacyOptions() {
        val api = setupOptionsApi()
        if (api == null) {
            privacy { it.copy(read = PrivacyRead.FAILED, options = null) }
            return
        }
        privacyReadJob?.cancel()
        privacy { it.copy(read = PrivacyRead.LOADING) }
        privacyReadJob = viewModelScope.launch {
            val options = try {
                api.read()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            privacy { p ->
                if (options == null) p.copy(read = PrivacyRead.FAILED, options = null)
                else {
                    val offered = options.shaping?.positions.orEmpty()
                    p.copy(
                        read = PrivacyRead.OK,
                        options = options,
                        shapingPick = p.shapingPick?.takeIf { it in offered },
                        relayOff = p.relayOff && options.relay?.canOptOut == true,
                        anonymousPick = p.anonymousPick && options.anonymous?.available == true,
                        anonymousAsked = p.anonymousAsked && options.anonymous?.available != true,
                    )
                }
            }
        }
    }

    fun setPrivacyShaping(position: String) {
        privacyEdit { it.copy(shapingPick = position) }
    }

    fun setPrivacyRelayOff(off: Boolean) = privacyEdit { it.copy(relayOff = off) }

    /**
     * The anonymous line was tapped. Where the node says the tier is available it is a pick; below the floor
     * nothing is selected and the refusal is drawn from what the GET already carried: no write is made, since a
     * POST would keep the person's other choices (CSD-088 §2.2.1).
     */
    fun tapAnonymous() {
        val p = _state.value.privacy
        if (p.options?.anonymous?.available == true) {
            privacyEdit { it.copy(anonymousPick = !it.anonymousPick) }
        } else {
            privacyEdit { it.copy(anonymousPick = false, anonymousAsked = true) }
        }
    }

    /** Is this node's setup write one this device may make before the claim? */
    private fun privacyMayWrite(): Boolean = setupOptionsApi()?.isThisDevice == true

    /**
     * PRIVACY's Next. Writes once and calls [then] when the step may be left: the node kept the choices, the
     * read never gave anything to send, the client is remote (the answers are held for the claim), or the write
     * got no answer after the person asked to go on. A refusal keeps the person here with the reason drawn.
     */
    fun keepPrivacyThen(then: () -> Unit) {
        val s = _state.value
        val p = s.privacy
        if (!p.canProceed()) return
        val api = setupOptionsApi()
        val body = p.bodyFor(announce = s.announcesThisDevice(), adult = privacyAdult(s))
        if (api == null || body == null || p.result == PrivacyResult.KEPT) {
            then()
            return
        }
        if (!privacyMayWrite()) {
            // A remote client before the claim: read-only. Hold the answers; the chain sends them after the claim.
            privacy { it.copy(held = body, sent = false) }
            then()
            return
        }
        if (p.result == PrivacyResult.FAILED) {
            // The node did not answer the last Next either: this press goes on, unsent. The chain sends the
            // answers once after the claim (CSD-088 §4.6).
            privacy { it.copy(held = body, sent = false) }
            then()
            return
        }
        privacy { it.copy(writing = true, result = PrivacyResult.NONE, refusal = null) }
        viewModelScope.launch {
            val outcome = try {
                api.write(body)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                ai.ciris.mobile.shared.models.SetupOptionsWrite.NoAnswer
            }
            when (outcome) {
                is ai.ciris.mobile.shared.models.SetupOptionsWrite.Kept -> {
                    privacy { it.copy(writing = false, result = PrivacyResult.KEPT, sent = true, held = body) }
                    then()
                }
                is ai.ciris.mobile.shared.models.SetupOptionsWrite.Refused -> {
                    PlatformLogger.w(TAG, "[PRIVACY] refused ${outcome.status} reason=${outcome.reasonId} field=${outcome.field}")
                    privacy {
                        it.copy(
                            writing = false,
                            result = PrivacyResult.REFUSED,
                            refusal = PrivacyRefusal(outcome.reasonId, outcome.field, outcome.text, outcome.relaysPerLayer),
                        )
                    }
                }
                ai.ciris.mobile.shared.models.SetupOptionsWrite.NoAnswer -> {
                    // Not known: never drawn as a refusal. Next again re-sends the same body (safe); Continue hands
                    // the answers on unsent for the chain to send after the claim.
                    privacy { it.copy(writing = false, result = PrivacyResult.FAILED, held = body, sent = false) }
                    PlatformLogger.w(TAG, "[PRIVACY] no answer to POST /v1/setup/options; ask again or continue")
                }
            }
        }
    }

    /** True only for a new identity whose age band is adult: the add-device path cannot know the age, so it is not. */
    private fun privacyAdult(s: SetupFormState): Boolean =
        s.identityPath == IdentityPath.NEW && !s.isMinorBand() && s.ageRange.selectedBandToken != null

    /**
     * After the claim, with the owner session: send what the PRIVACY step could not (a remote client, no
     * answer, Continue). Not sent twice: a node that has the choices is not written again. Non-fatal.
     */
    private suspend fun sendHeldPrivacyChoices(ownerLoginOk: Boolean) {
        val p = _state.value.privacy
        val body = p.held ?: return
        if (p.sent) return
        if (!ownerLoginOk) {
            PlatformLogger.w(TAG, "[ORDER] privacy_options SKIPPED (no owner session)")
            return
        }
        val api = setupOptionsApi() ?: return
        val outcome = try {
            api.write(body)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            ai.ciris.mobile.shared.models.SetupOptionsWrite.NoAnswer
        }
        privacy {
            when (outcome) {
                is ai.ciris.mobile.shared.models.SetupOptionsWrite.Kept -> it.copy(sent = true, result = PrivacyResult.KEPT)
                is ai.ciris.mobile.shared.models.SetupOptionsWrite.Refused -> it.copy(
                    result = PrivacyResult.REFUSED,
                    refusal = PrivacyRefusal(outcome.reasonId, outcome.field, outcome.text, outcome.relaysPerLayer),
                )
                ai.ciris.mobile.shared.models.SetupOptionsWrite.NoAnswer -> it.copy(result = PrivacyResult.FAILED)
            }
        }
        PlatformLogger.i(TAG, "[ORDER] privacy_options ${outcome::class.simpleName}")
    }

    // ========== Language & Location Preferences ==========
    // Mirrors CLI wizard: ciris_engine/logic/setup/wizard.py:324-395

    /**
     * Set the preferred language (ISO 639-1 code).
     * Examples: "en", "am", "es", "ja", "zh"
     */
    fun setPreferredLanguage(language: String) {
        _state.value = _state.value.copy(preferredLanguage = language)
    }

    /**
     * Set the location sharing granularity.
     */
    fun setLocationGranularity(granularity: LocationGranularity) {
        _state.value = _state.value.copy(locationGranularity = granularity)
    }

    /**
     * Set the user's country.
     * Only used when locationGranularity >= COUNTRY.
     */
    fun setCountry(country: String) {
        _state.value = _state.value.copy(country = country)
    }

    /**
     * Set the user's region/state.
     * Only used when locationGranularity >= REGION.
     */
    fun setRegion(region: String) {
        _state.value = _state.value.copy(region = region)
    }

    /**
     * Set the user's city.
     * Only used when locationGranularity == CITY.
     */
    fun setCity(city: String) {
        _state.value = _state.value.copy(city = city)
    }

    // ========== Location Search (Typeahead) ==========

    /**
     * Search for cities by name.
     * Uses debouncing to avoid excessive API calls during typing.
     * Results are sorted by population (largest cities first).
     *
     * @param query Search query (minimum 2 characters)
     */
    fun searchLocations(query: String) {
        // Update query immediately for responsive UI
        _state.value = _state.value.copy(locationSearchQuery = query)

        // Cancel any pending search
        locationSearchJob?.cancel()

        // Don't search for very short queries
        if (query.length < 2) {
            _state.value = _state.value.copy(
                locationSearchResults = emptyList(),
                locationSearchLoading = false
            )
            return
        }

        // Debounce: wait 300ms before searching
        locationSearchJob = viewModelScope.launch {
            _state.value = _state.value.copy(locationSearchLoading = true)

            delay(300)

            try {
                val response = apiClient.searchLocations(query = query, limit = 10)
                val results = response.results.map { result ->
                    LocationSearchResult(
                        city = result.city,
                        region = result.region,
                        country = result.country,
                        countryCode = result.countryCode,
                        latitude = result.latitude,
                        longitude = result.longitude,
                        population = result.population,
                        timezone = result.timezone,
                        displayName = result.displayName
                    )
                }
                _state.value = _state.value.copy(
                    locationSearchResults = results,
                    locationSearchLoading = false
                )
            } catch (e: Exception) {
                PlatformLogger.e(TAG, "Location search failed: ${e.message}")
                _state.value = _state.value.copy(
                    locationSearchResults = emptyList(),
                    locationSearchLoading = false
                )
            }
        }
    }

    /**
     * Select a location from search results.
     * Auto-fills country, region, and city based on selection.
     * Sets location granularity to CITY.
     * Location is persisted after setup completes (in completeSetup).
     */
    fun selectLocation(location: LocationSearchResult) {
        _state.value = _state.value.copy(
            selectedLocation = location,
            country = location.country,
            region = location.region ?: "",
            city = location.city,
            locationGranularity = LocationGranularity.CITY,
            locationSearchQuery = location.displayName,
            locationSearchResults = emptyList()
        )
    }

    /**
     * Clear location search state.
     */
    fun clearLocationSearch() {
        locationSearchJob?.cancel()
        _state.value = _state.value.copy(
            locationSearchQuery = "",
            locationSearchResults = emptyList(),
            locationSearchLoading = false,
            selectedLocation = null
        )
    }

    // ========== Step Navigation ==========
    // Source: SetupWizardActivity.kt:77-97

    /**
     * Move to the next setup step.
     * Only proceeds if current step is valid.
     *
     * Returns true if navigation succeeded, false if validation failed.
     */
    fun nextStep(): Boolean {
        val currentState = _state.value
        if (!currentState.canProceedFromCurrentStep()) {
            return false
        }
        _state.value = currentState.copy(
            currentStep = nextSetupStep(
                currentState.currentStep,
                hasAiStep(hasAgent, currentState.runWithoutAi),
            ),
        )
        return true
    }

    /**
     * Move to the previous setup step.
     */
    fun previousStep() {
        val currentState = _state.value
        _state.value = currentState.copy(
            currentStep = previousSetupStep(
                currentState.currentStep,
                hasAiStep(hasAgent, currentState.runWithoutAi),
            ),
        )
    }

    // ========== Federation Identity (the mint card on screen 1) ==========

    /**
     * Probe the LOCAL node for the owner's federation identity.
     *
     * ARCHITECTURE: the federation identity lives in the LOCAL node's
     * keyring/substrate, NOT the app. The app holds no keys and mints nothing.
     * We ask the local node for its own signed key record; if it answers, the
     * node has a usable federation identity and the step can report it.
     */
    fun probeFederationIdentity() {
        val client = apiClient as? CIRISApiClient
        if (client == null) {
            _state.value = _state.value.copy(
                federationIdentity = _state.value.federationIdentity.copy(
                    probed = true,
                    hardwareAvailable = false,
                    error = "Local node unavailable: API client does not support it",
                )
            )
            return
        }
        // The USER fed-ID is DISTINCT from the node's own steward key. We deliberately
        // do NOT read the node's self-key-record here — that is the NODE identity
        // (always present, e.g. the TPM-sealed steward key), NOT the user's fed-ID.
        // Treating it as "you already have a fed-ID" is the bug that skipped minting a
        // real user identity. Per req A the wizard ALWAYS creates the user fed-ID via
        // the backend ladder (pkcs11-if-2FA → HW-if-available → SW; verify resolves
        // the custody). Probe only marks the node reachable; it does NOT assert an
        // existing user identity (`identityKeyId` stays null until a real mint/associate).
        viewModelScope.launch {
            val up = client.isLocalNodeUp(CIRISApiClient.LOCAL_NODE_URL)
            _state.value = _state.value.copy(
                federationIdentity = _state.value.federationIdentity.copy(
                    hardwareAvailable = up,
                    identityKeyId = null,
                    probed = true,
                )
            )
        }
    }

    /**
     * Set the REQUIRED unique identity name for the federation identity. Flows
     * into the local node's `POST /v1/self/identity` as `label` → the FSD-002
     * `label-fingerprint` key_id. This is the ONE canonical name the user's
     * federation identity is keyed by; the wizard blocks proceeding until it is
     * non-blank and not a generic default (see `FederationIdentitySetupState`).
     */
    fun setFederationLabel(label: String) {
        _state.value = _state.value.copy(
            federationIdentity = _state.value.federationIdentity.copy(label = label, labelManuallyEdited = true)
        )
    }

    /**
     * Set the custody backend hint for the mint: `pkcs11` (YubiKey),
     * `platform-sealed` (TPM / Secure Enclave), `software` (dev), or `null` to
     * let the local node use its configured default. The local node chooses the
     * real backend; this is only a hint it may honor.
     */
    fun setFederationBackend(backend: String?) {
        _state.value = _state.value.copy(
            federationIdentity = _state.value.federationIdentity.copy(backend = backend)
        )
    }

    /** Toggle the "associate existing Fed ID" path (adopt prior crypto). */
    fun toggleAssociateExisting() {
        val fed = _state.value.federationIdentity
        _state.value = _state.value.copy(
            federationIdentity = fed.copy(associateExisting = !fed.associateExisting, error = null)
        )
    }

    /** The existing federation key_id (or fedcode) the user wants to associate. */
    fun setAssociateKeyId(value: String) {
        _state.value = _state.value.copy(
            federationIdentity = _state.value.federationIdentity.copy(associateKeyId = value)
        )
    }

    /**
     * **Associate (RECLAIM) an EXISTING federation ID** on this device instead of
     * minting a fresh one — the "same user, same auth, anywhere" path.
     *
     * This is NOT special adopt code: it is how the YubiKey works. The private key
     * lives on the token and never leaves it; the `key_id` is RE-DERIVED from the
     * token's public key (`derive_key_id(label, pubkey)` = `<label>-sha256(pubkey)`,
     * CIRISVerify fedcode). So presenting the SAME YubiKey on ANY node with the same
     * display label reproduces the SAME fed-ID — no re-keying. We therefore drive
     * the mint with `backend = pkcs11, provision = false` (open the token, READ the
     * existing key, derive its id — never generate). The substrate + key + CC
     * `identity_occurrence` do the rest. Failures are surfaced, never block.
     */
    fun associateExistingFederationId() {
        val client = apiClient as? CIRISApiClient ?: run {
            _state.value = _state.value.copy(
                federationIdentity = _state.value.federationIdentity.copy(
                    error = "Local node unavailable: API client does not support it"
                )
            )
            return
        }
        val fed = _state.value.federationIdentity
        val existing = fed.associateKeyId.trim()
        if (existing.isBlank()) return
        _state.value = _state.value.copy(
            federationIdentity = fed.copy(inProgress = true, error = null)
        )
        viewModelScope.launch {
            try {
                val res = client.mintUserIdentity(
                    // RECLAIM: read the existing key off the YubiKey (no keygen),
                    // re-derive the SAME key_id from the token pubkey.
                    label = existing,
                    backend = "pkcs11",
                    provision = false,
                    localNodeUrl = CIRISApiClient.LOCAL_NODE_URL,
                )
                _state.value = _state.value.copy(
                    federationIdentity = _state.value.federationIdentity.copy(
                        inProgress = false,
                        admitted = true,
                        minted = true,
                        hardwareAvailable = true,
                        identityKeyId = res.keyId,
                        fedcode = res.fedcode,
                    )
                )
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    federationIdentity = _state.value.federationIdentity.copy(
                        inProgress = false,
                        error = "Associate existing Fed ID failed: ${e.message}",
                    )
                )
            }
        }
    }

    /**
     * **Import an EXISTING fed-ID from a USB / folder keyset** — the "same person,
     * new device" path. Drives the local node's `POST /v1/self/associate` with the
     * portable keyset directory; the node installs the keyset and **REPLACES** this
     * device's active user identity with it. The subsequent self-claim
     * ([claimLocalNodeOwnership]) then re-owns the node under the IMPORTED fed-ID
     * (the active alias the node now points at). One device = one person — import
     * replaces, it never coexists (families are the multi-person construct).
     *
     * Sets `minted`/`admitted` on success so the wizard proceeds straight to the
     * self-claim (the auto-mint-on-Next + mint-if-absent backstop both no-op once
     * an identity is present).
     */
    fun importPortableFromUsb(sourceDir: String) {
        val client = apiClient as? CIRISApiClient ?: run {
            _state.value = _state.value.copy(
                federationIdentity = _state.value.federationIdentity.copy(
                    error = "Local node unavailable: API client does not support it"
                )
            )
            return
        }
        val src = sourceDir.trim()
        if (src.isBlank()) return
        _state.value = _state.value.copy(
            federationIdentity = _state.value.federationIdentity.copy(inProgress = true, error = null)
        )
        viewModelScope.launch {
            try {
                val res = client.associateFedId(sourceDir = src)
                _state.value = _state.value.copy(
                    federationIdentity = _state.value.federationIdentity.copy(
                        inProgress = false,
                        admitted = true,
                        minted = true,
                        hardwareAvailable = true,
                        identityKeyId = res.associatedKeyId,
                        error = null,
                    )
                )
                PlatformLogger.i(TAG, "importPortableFromUsb: imported fed-ID ${res.associatedKeyId} from $src")
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "importPortableFromUsb failed: ${e.message}")
                _state.value = _state.value.copy(
                    federationIdentity = _state.value.federationIdentity.copy(
                        inProgress = false,
                        admitted = false,
                        minted = false,
                        error = "Couldn't import a fed-ID from that folder: ${e.message ?: "unknown error"}",
                    )
                )
            }
        }
    }

    /**
     * **Create the founder's federation ID by DRIVING the LOCAL node** to MINT a
     * hardware-rooted USER identity — `POST /v1/self/identity`.
     *
     * The app performs NO federation crypto: it does not mint keys, build
     * occurrences, or hybrid-sign anything. The local ciris-server mints the
     * hybrid Ed25519 + ML-DSA-65 keypair IN ITS SUBSTRATE — custodied by a
     * YubiKey (PKCS#11), TPM/Secure-Enclave (platform-sealed), or a software seed
     * (dev) per the server's config / the optional backend hint — and returns the
     * public result (key_id + `CIRIS-V2-…` fedcode + pubkeys + hardware_type),
     * which the app surfaces.
     *
     * Optional step — failures are surfaced but never block the wizard.
     */
    fun runFederationIdentitySetup() {
        val client = apiClient as? CIRISApiClient
        if (client == null) {
            _state.value = _state.value.copy(
                federationIdentity = _state.value.federationIdentity.copy(
                    error = "Local node unavailable: API client does not support it"
                )
            )
            return
        }
        val fed = _state.value.federationIdentity
        _state.value = _state.value.copy(
            federationIdentity = fed.copy(inProgress = true, error = null)
        )
        viewModelScope.launch {
            try {
                // DRIVE the LOCAL node to mint the owner's federation identity. The
                // node does all crypto (keygen, sealing, genesis-object signing) in
                // its substrate; the app only POSTs over plain localhost HTTP and
                // surfaces the public result. NO keys/crypto in Kotlin.
                // "Secure with 2FA" means a HARDWARE-custodied (YubiKey / PKCS#11)
                // identity — so route the mint to the pkcs11 backend (opens the token,
                // touch+PIN). An explicit backend choice wins; otherwise 2FA ⇒ pkcs11,
                // and only with 2FA OFF do we fall back to the server's default
                // (platform-sealed / software). Without this the mint sent no backend
                // and the node silently minted a software/TPM-sealed key — no YubiKey.
                val mintBackend = fed.backend
                    ?: if (_state.value.secureWith2FA) "pkcs11" else null
                val minted = client.mintUserIdentity(
                    label = fed.label.trim().ifBlank { null },
                    backend = mintBackend,
                    localNodeUrl = CIRISApiClient.LOCAL_NODE_URL,
                )
                // The name the owner typed is the only readable name this ID has (0.6
                // holds none), so this device keeps it for every screen that names them.
                ai.ciris.mobile.shared.ceg.PersonNames.learnOwn(minted.keyId, fed.label)
                runCatching {
                    ai.ciris.mobile.shared.platform.createSecureStorage().save(
                        ai.ciris.mobile.shared.ceg.PersonNames.OWN_STORE_KEY,
                        ai.ciris.mobile.shared.ceg.PersonNames.ownStored(minted.keyId, fed.label),
                    )
                }
                _state.value = _state.value.copy(
                    federationIdentity = _state.value.federationIdentity.copy(
                        inProgress = false,
                        admitted = true,
                        minted = true,
                        hardwareAvailable = true,
                        identityKeyId = minted.keyId,
                        fedcode = minted.fedcode,
                        hardwareLabel = minted.hardwareLabel,
                        error = null,
                    )
                )
            } catch (e: Exception) {
                // The mint failed (no owner session, backend unavailable, etc.).
                // Report honestly; do NOT fall back to minting keys in Kotlin.
                PlatformLogger.w(TAG, "runFederationIdentitySetup: mint via local node failed: ${e.message}")
                _state.value = _state.value.copy(
                    federationIdentity = _state.value.federationIdentity.copy(
                        inProgress = false,
                        admitted = false,
                        minted = false,
                        error = "Couldn't create your federation ID on this device's local node: " +
                            "${e.message ?: "unknown error"}",
                    )
                )
            }
        }
    }

    // ========== Age Range (AGE_RANGE — the foundational protective gate) ======

    /**
     * **State your age range** — drive THIS device's LOCAL node to record the
     * founder's self-declared age band (`POST /v1/safety/age-assurance`, self
     * level). The app performs NO crypto: the local node signs + promotes the
     * subject-signed `age_self_declared:band:{band}:v1` assurance in its substrate.
     *
     * The subject controls their OWN band: misdeclaration NEVER slashes (it
     * routes to adjudication). This sets PROTECTIVE defaults ahead of content —
     * a `minor` band is gated out of adult content fabric-wide.
     *
     * Resolves the subject key_id from the just-minted federation identity (or a
     * pre-existing one the local node reported). If no identity is available the
     * step records the selection locally and surfaces an honest error — the band
     * can be (re)stated from the Safety surface once an ID exists.
     */
    fun setAgeRange(band: AgeBand) {
        // SELECTION ONLY — do NOT post yet. The age assurance is recorded AFTER the
        // node claim (the subject is the bound owner's fed-ID, which only exists +
        // owns post-claim), via the loopback owner endpoint POST /v1/self/age in
        // [claimLocalNodeOwnership]. Posting here (pre-claim) hit the federation
        // /v1/safety/age-assurance route, which needs an x-ciris signature the app
        // (no crypto) can't produce → 401. We just stash the chosen band.
        _state.value = _state.value.copy(
            ageRange = _state.value.ageRange.copy(
                selectedBandToken = AgeBandWire.tokenOf(band),
                // Stating a band supersedes a previous decline.
                declined = false,
                error = null,
            ),
            // Switching to ADULT clears any pending under-18 stewardship request
            // (the adult self-claims as normal). Switching to MINOR keeps the
            // existing state so a re-selection doesn't discard a generated request.
            minorStewardship = if (band == AgeBand.ADULT) {
                MinorStewardshipState()
            } else {
                _state.value.minorStewardship
            },
        )
    }

    /**
     * The subject declines to state an age. This is a RIGHT, not a refusal to
     * comply, and it is never punished.
     *
     * What it does NOT do is buy adult treatment. A subject who has not told us
     * they are an adult is treated as a child — [SetupFormState.isMinorBand]
     * returns true, so the protective defaults and the CC 0.5.1 §2580 stewardship
     * rule apply exactly as they would to a declared minor. Adult treatment
     * follows from an adult declaration; silence never yields it.
     *
     * Nothing is POSTED. Recording `age_self_declared:band:minor:v1` here would write a
     * statement into the subject's own assurance record that they never made, and
     * age.rs's honesty discipline — self-declared, subject-controlled, never
     * punitive — is precisely what this surface exists to uphold. The band stays
     * null so the set_age call is skipped rather than fabricated.
     */
    fun declineAgeRange() {
        PlatformLogger.i(TAG, "[age] answer recorded locally; nothing sent")
        _state.value = _state.value.copy(
            ageRange = _state.value.ageRange.copy(
                selectedBandToken = null,
                declined = true,
                error = null,
            ),
            // Declining lands in the same protective branch as MINOR, so any
            // stewardship request already generated is KEPT — same reasoning as
            // re-selecting MINOR above.
        )
    }

    // ========== Under-18 Stewardship (CC 0.5.1 §2580 — minor-stewardship rule) ==

    /**
     * **Generate the under-18 STEWARDSHIP REQUEST** the minor hands to an over-18
     * adult. Per CC 0.5.1 §2580 a `minor` user MUST NOT self-claim ownership and
     * MUST have a live `delegates_to(adult-user → minor-user)` at all times; the
     * adult's signature on that envelope IS the agreement-to-stewardship. The
     * account is fail-secure: the minor cannot operate until a live adult steward
     * accepts, and pauses again if the steward is ever withdrawn/superseded
     * without replacement.
     *
     * The app holds NO keys. It DRIVES the LOCAL node to produce a hand-off
     * artifact (a claim URL + PIN, mirroring the delegation-offer shape) that the
     * minor gives to their adult. The adult opens it on their OWN device/session
     * and ACCEPTS, at which point the adult's node mints + hybrid-signs the
     * `delegates_to(adult → minor)` steward-binding in its substrate.
     *
     * INTERIM TRANSPORT: there is no dedicated minor steward-binding endpoint on
     * ciris-server yet, so this reuses the existing delegation-offer surface
     * (`POST /v1/auth/device/delegate`) with a `steward:*` scope purely to mint a
     * URL+PIN to hand over. The DEDICATED endpoints needed are documented in the
     * round report:
     *   - mint the request:  `POST /v1/safety/minor-steward/request`
     *       { minor_key_id } → { claim_url, pin, expires_in }
     *   - adult accepts:     `POST /v1/safety/minor-steward/accept`
     *       { pin } (adult owner session, age_band==adult) → signs
     *       `delegates_to(adult-user → minor-user)` (CC 2.4.1); its
     *       attesting_key_id == the adult = the agreement-to-stewardship.
     *
     * Failures are surfaced honestly and never silently self-claim — fail-secure.
     */
    fun requestMinorSteward() {
        val client = apiClient as? CIRISApiClient
        if (client == null) {
            _state.value = _state.value.copy(
                minorStewardship = _state.value.minorStewardship.copy(
                    error = "Local node unavailable: API client does not support it",
                )
            )
            return
        }
        val fed = _state.value.federationIdentity
        // Name the request after the minor's federation identity so the adult can
        // see WHO they are accepting responsibility for.
        val minorLabel = fed.label.trim().ifBlank { fed.identityKeyId ?: "minor" }
        _state.value = _state.value.copy(
            minorStewardship = _state.value.minorStewardship.copy(inProgress = true, error = null, editionUnread = false, notAvailableHere = false)
        )
        viewModelScope.launch {
            try {
                // THE EDITION DECIDES. Every device-delegation route answers 501 on edition 2, so
                // nothing is sent there; the account stays paused (fail-secure). Never a self-claim.
                // An unreadable edition sends nothing either: no guess.
                when (addDeviceEdition()) {
                    ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_1 -> Unit
                    ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2 -> {
                        PlatformLogger.i(TAG, "requestMinorSteward: edition 2, nothing sent (0.6: pending)")
                        _state.value = _state.value.copy(
                            minorStewardship = _state.value.minorStewardship.copy(
                                inProgress = false, requested = false, notAvailableHere = true, error = null,
                            )
                        )
                        return@launch
                    }
                    ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN -> {
                        PlatformLogger.w(TAG, "requestMinorSteward: edition unreadable, nothing sent")
                        _state.value = _state.value.copy(
                            minorStewardship = _state.value.minorStewardship.copy(
                                inProgress = false, requested = false, notAvailableHere = false,
                                editionUnread = true, error = null,
                            )
                        )
                        return@launch
                    }
                }
                // INTERIM: reuse the delegation-offer surface to produce the
                // URL+PIN the minor hands over. Replace with the dedicated
                // `/v1/safety/minor-steward/request` endpoint when it lands.
                val offer = client.createDelegation(
                    label = "steward-for-$minorLabel",
                    mode = "create",
                    scope = listOf(STEWARD_SCOPE),
                    nodeUrl = CIRISApiClient.LOCAL_NODE_URL,
                )
                _state.value = _state.value.copy(
                    minorStewardship = _state.value.minorStewardship.copy(
                        inProgress = false,
                        requested = true,
                        requestUrl = offer.claimUrl,
                        requestPin = offer.pin,
                        expiresIn = offer.expiresIn,
                        error = null,
                    )
                )
                PlatformLogger.i(TAG, "requestMinorSteward: stewardship request generated for '$minorLabel'")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: ai.ciris.mobile.shared.api.NodeRefusal) {
                if (e.reasonId == "auth.delegation_unavailable") {
                    // An ANSWERED refusal by id: this node cannot take a steward request yet.
                    PlatformLogger.i(TAG, "requestMinorSteward: refused auth.delegation_unavailable (0.6: pending)")
                    _state.value = _state.value.copy(
                        minorStewardship = _state.value.minorStewardship.copy(
                            inProgress = false, requested = false, notAvailableHere = true, error = null,
                        )
                    )
                } else {
                    stewardRequestFailed(e)
                }
            } catch (e: Exception) {
                stewardRequestFailed(e)
            }
        }
    }

    private fun stewardRequestFailed(e: Exception) {
        PlatformLogger.w(TAG, "requestMinorSteward: failed to generate request: ${e.message}")
        _state.value = _state.value.copy(
            minorStewardship = _state.value.minorStewardship.copy(
                inProgress = false,
                requested = false,
                error = "Couldn't create your stewardship request yet: " +
                    "${e.message ?: "unknown error"}. You can try again, or an " +
                    "adult can set up stewardship for you later.",
            )
        )
    }

    // ========== LOCAL-node ownership self-claim (on COMPLETE) ===============

    /**
     * **Claim ownership of THIS device's LOCAL node** so the just-created user
     * (the federation ID minted in FEDERATION_IDENTITY_SETUP) becomes the node's
     * ROOT/owner. Called on setup COMPLETE, after the account + fed-ID exist.
     *
     * ARCHITECTURE: the app holds NO keys and performs NO crypto. It DRIVES the
     * LOCAL node's `POST /v1/setup/claim-remote { node_code, claim_pin,
     * cohort_scope }`. For a SELF-claim the "target" IS the local node: the local
     * node decodes its own NodeCode (carrying a loopback transport_hint), builds +
     * JCS-canonicalizes + HYBRID-SIGNS the owner-binding `delegates_to(user →
     * THIS node, infra:*)` in its substrate with the resident user identity, and
     * POSTs the signed artifact to its own `/v1/setup/root`. The substrate does
     * all crypto; the app only supplies {node_code, claim_pin}.
     *
     * The one-time claim PIN is the node's claim_pin FILE, never a log line
     * (CIRISClient#184). The node writes it a few seconds after health answers,
     * so COMPLETE can fire first: we take a SUSPEND provider ([claimPinProvider],
     * [ai.ciris.mobile.shared.platform.ClaimPinFile.await] over the platform's
     * single read) rather than a snapshot. A null after that bounded wait asks
     * the node which ownership state it is in ([settleOnOwnedNode]): an owned
     * node (the PIN is consumed on claim; an upgraded node never armed one) is
     * named [ai.ciris.mobile.shared.models.OwnedNodeClaim.ALREADY_CLAIMED] or
     * [ai.ciris.mobile.shared.models.OwnedNodeClaim.OWNER_UPGRADE] and routes to
     * the owner's sign-in; a node too old to say is
     * [ai.ciris.mobile.shared.models.OwnedNodeClaim.NODE_TOO_OLD]; an unclaimed
     * one keeps [ai.ciris.mobile.shared.platform.ClaimPinFile.PIN_FILE_ABSENT]
     * (the file is not readable by this user). None of them blocks the flow.
     *
     * @param claimPinProvider suspends until the claim_pin file yields a PIN, or
     *        returns null/blank when it never appeared in the bounded window.
     * @param nodeCodeProvider an already-known NodeCode, if any; when null/blank
     *        (the default — nothing parses a banner for it) we fetch it via
     *        `GET /v1/federation/node-code`.
     * @param cohortScope the cohort scope to claim under (`self` by default — a
     *        first-run desktop install is the founder's own node).
     */
    /**
     * When the self-claim cannot go ahead, ask the node whether it ALREADY HAS
     * AN OWNER ([CIRISApiClient.probeNodeOwnershipForClaim]) and, if it has —
     * or cannot say because it predates the route — settle the claim on that
     * named outcome ([ai.ciris.mobile.shared.models.OwnedNodeClaim]).
     * CIRISClient#184 item 3.
     *
     * Returns false, touching nothing, for a FRESH node or one that gave no
     * answer: the caller's own failure is then the true one.
     */
    private suspend fun settleOnOwnedNode(client: CIRISApiClient, why: String): Boolean {
        val probe = client.probeNodeOwnershipForClaim(CIRISApiClient.LOCAL_NODE_URL)
        val outcome = ai.ciris.mobile.shared.models.OwnedNodeClaim.outcomeFor(probe) ?: return false
        val key = ai.ciris.mobile.shared.models.OwnedNodeClaim.messageKey(outcome) ?: return false
        val ownerSignIn = ai.ciris.mobile.shared.models.OwnedNodeClaim.needsOwnerSignIn(outcome)
        PlatformLogger.w(TAG, "[ORDER] claim_settled claimed=false ($outcome; $why; probe=$probe; owner_sign_in=$ownerSignIn)")
        _state.value = _state.value.copy(
            ownershipClaim = _state.value.ownershipClaim.copy(
                inProgress = false,
                claimed = false,
                errorId = outcome,
                error = ai.ciris.mobile.shared.localization.LocalizationHelper.getString(key),
                // A claim on an owned node is refused every time; the remedy
                // is the owner's sign-in (or, too old, updating the node).
                errorRecoverable = false,
                ownerSignIn = ownerSignIn,
            )
        )
        return true
    }

    fun claimLocalNodeOwnership(
        claimPinProvider: suspend () -> String?,
        nodeCodeProvider: suspend () -> String? = { null },
        cohortScope: String = "self",
    ) {
        // ADD-A-DEVICE (CIRISServer 0.5.231): this device joins an EXISTING
        // identity. Nothing is minted and nothing self-claims: the claim is the
        // other device's approval, held on this node, applied HERE at the same
        // point in first run a new identity's claim lands. Before the minor gate
        // on purpose: that gate stops a minor SELF-claiming, and this claim is
        // signed by the identity's owner on the device that holds the key.
        if (_state.value.identityPath == IdentityPath.EXISTING) {
            completeAddDevice(claimPinProvider)
            return
        }
        // FAIL-SECURE under-18 gate (CC 0.5.1 §2580): a minor MUST NOT self-claim
        // ownership. The account stays steward-less (cannot operate) until a live
        // adult steward accepts the `delegates_to(adult → minor)` out-of-band. Do
        // NOT touch the local node's owner-binding here; surface the pending state.
        if (_state.value.isMinorBand()) {
            PlatformLogger.i(TAG, "claimLocalNodeOwnership: claim skipped (fail-secure, awaiting an adult steward)")
            PlatformLogger.i(TAG, "[ORDER] claim_settled claimed=false (skipped, fail-secure)")
            _state.value = _state.value.copy(
                ownershipClaim = _state.value.ownershipClaim.copy(
                    inProgress = false,
                    claimed = false,
                    error = null,
                    skipped = true,
                )
            )
            return
        }
        val client = apiClient as? CIRISApiClient
        if (client == null) {
            _state.value = _state.value.copy(
                ownershipClaim = _state.value.ownershipClaim.copy(
                    error = "Local node unavailable: API client does not support it",
                )
            )
            return
        }
        // Show progress immediately: awaiting the one-time PIN below can take a
        // few seconds (the banner may land just after this COMPLETE step fires),
        // and the COMPLETE screen renders this in-progress state during the wait.
        _state.value = _state.value.copy(
            ownershipClaim = _state.value.ownershipClaim.copy(
                inProgress = true,
                error = null,
                errorId = null,
                ownerSignIn = false,
                skipped = false,
                // A new attempt starts every step's outcome over: lines from the
                // last attempt must not be read as this one's.
                mint = StepOutcome(),
                age = StepOutcome(),
                announce = StepOutcome(),
                trace = StepOutcome(),
                capture = StepOutcome(), analysis = StepOutcome(), anchor = StepOutcome(), anchorTemplate = null, anchorDigest = null, mintHeldKeyId = null, mintHeldAlias = null, ageRecordedBand = null,
                setupComplete = SetupCompleteOutcome(),
            )
        )
        ownerSessionKept = false
        claimJob = viewModelScope.launch {
            // THE FED-ID FIRST, THE PIN SECOND (CIRISClient#68). The mint used
            // to sit after the PIN wait, so a PIN that never arrived cost the
            // owner their federation identity as well as the claim — they
            // landed on an unclaimed node with no fed-ID and a bare catch-up
            // screen after login. Minting needs the setup session, not the PIN,
            // so it runs first and survives whatever the claim does.
            try {
                // MINT-IF-ABSENT: the self-claim REQUIRES a responsible-user fed-ID
                // (the node 503s "no responsible-user identity yet" otherwise). The
                // FEDERATION_IDENTITY_SETUP step lets the user proceed on a valid
                // *typed* label alone (canProceed = minted || admitted ||
                // isLabelValid), so a user who fills the name but never taps "Create
                // fed-ID" reaches here un-minted. Rather than fail the claim, mint it
                // now from the name they provided — mint-if-absent, mirroring the
                // node's own open_or_create unbrick. Awaited, so the fed-ID exists
                // before claim-remote runs. A mint failure is caught just below.
                val fed0 = _state.value.federationIdentity
                if (!fed0.minted && !fed0.admitted) {
                    val mintBackend = fed0.backend
                        ?: if (_state.value.secureWith2FA) "pkcs11" else null
                    PlatformLogger.i(TAG, "[ORDER] fedid_mint begin (session=setup url=${CIRISApiClient.LOCAL_NODE_URL})")
                    val minted = client.mintUserIdentity(
                        label = fed0.label.trim().ifBlank { null },
                        backend = mintBackend,
                        localNodeUrl = CIRISApiClient.LOCAL_NODE_URL,
                    )
                    _state.value = _state.value.copy(
                        federationIdentity = _state.value.federationIdentity.copy(
                            inProgress = false,
                            admitted = true,
                            minted = true,
                            hardwareAvailable = true,
                            identityKeyId = minted.keyId,
                            fedcode = minted.fedcode,
                            hardwareLabel = minted.hardwareLabel,
                            error = null,
                        )
                    )
                    PlatformLogger.i(TAG, "[ORDER] fedid_minted key_id=${minted.keyId} (was absent — minted before claim)")
                    setStepOutcome { it.copy(mint = StepOutcome(StepOutcomeKind.DONE)) }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: ai.ciris.mobile.shared.api.NodeRefusal) {
                if (e.reasonId != ALIAS_HELD) {
                    // Any other refusal: the same handling as every other mint failure.
                    mintFailed(client, e)
                    return@launch
                }
                // THIS HOME ALREADY HOLDS A KEY UNDER THAT NAME (409 self_identity.alias_held). The claim
                // signs with the home's ACTIVE user key, which is not necessarily the one named here, and
                // ownership is hard to undo. The refusal's `held` member says which key it is: the claim goes
                // on only when that key is the active one and the kind of key the person chose. A refusal with no `held` (an older node),
                // or any fact that does not match, ends the attempt with a line naming it.
                val held = heldKeyOf(e.body)
                val chosen = _state.value.federationIdentity.backend ?: if (_state.value.secureWith2FA) "pkcs11" else null
                val verdict = heldKeyVerdict(held, chosen)
                if (verdict != null || held == null) {
                    PlatformLogger.w(TAG, "[ORDER] fedid_mint: alias_held and the held key is not confirmed as the one chosen ($verdict) — claim not attempted")
                    setStepOutcome { it.copy(mint = StepOutcome(StepOutcomeKind.REFUSED, ALIAS_HELD, e.statusCode)) }
                    _state.value = _state.value.copy(
                        ownershipClaim = _state.value.ownershipClaim.copy(
                            inProgress = false,
                            claimed = false,
                            error = ai.ciris.mobile.shared.localization.LocalizationHelper
                                .getString("mobile.${verdict ?: HELD_UNVERIFIED}"),
                            errorRecoverable = true,
                        )
                    )
                    return@launch
                }
                PlatformLogger.i(TAG, "[ORDER] fedid_mint: this home already holds the chosen key (alias_held) — claiming with it")
                _state.value = _state.value.copy(
                    federationIdentity = _state.value.federationIdentity.copy(
                        inProgress = false,
                        admitted = true,
                        minted = true,
                        identityKeyId = held.keyId ?: _state.value.federationIdentity.identityKeyId,
                        error = null,
                    )
                )
                setStepOutcome { it.copy(mint = StepOutcome(StepOutcomeKind.DONE, ALIAS_HELD), mintHeldKeyId = held.keyId, mintHeldAlias = held.alias) }
            } catch (e: Exception) {
                mintFailed(client, e)
                return@launch
            }

            // WAIT for the claim_pin FILE (bounded, in the provider). A
            // still-null/blank result means the file never appeared: named, not
            // "go read a console" — no console carries the PIN (CIRISClient#184).
            val claimPin = claimPinProvider()
            if (claimPin.isNullOrBlank()) {
                // ASK THE NODE WHY (CIRISClient#184 item 3). The node consumes
                // the PIN on its first claim and an upgraded node never armed
                // one, so on an OWNED node an absent file is the expected shape:
                // the way in is the owner's sign-in, not a claim.
                if (settleOnOwnedNode(client, "claim_pin file absent")) return@launch
                PlatformLogger.w(TAG, "claimLocalNodeOwnership: claim_pin file never appeared — leaving node unclaimed")
                PlatformLogger.w(TAG, "[ORDER] claim_settled claimed=false (" + ai.ciris.mobile.shared.platform.ClaimPinFile.PIN_FILE_ABSENT + ")")
                _state.value = _state.value.copy(
                    ownershipClaim = _state.value.ownershipClaim.copy(
                        inProgress = false,
                        claimed = false,
                        errorId = ai.ciris.mobile.shared.platform.ClaimPinFile.PIN_FILE_ABSENT,
                        error = ai.ciris.mobile.shared.localization.LocalizationHelper
                            .getString("mobile.setup_claim_pin_file_absent"),
                        // NODE VENDOR DRIFT #14 (restored after the 2.9.28
                        // re-vendor dropped it): the message itself says "later",
                        // so the panel must not say "not recoverable by retrying".
                        errorRecoverable = true,
                    )
                )
                return@launch
            }
            // Resolve the captured NodeCode (may be null — fetched via HTTP below).
            val capturedNodeCode = nodeCodeProvider()
            // [ORDER] session-state tracking for the provisioning saga
            // (FSD/FIRST_RUN_STATECHART.md): every :4243 call below logs which
            // bearer it rides so a 401 is diagnosable from the preceding line.
            // The wizard starts on the SETUP session; a successful post-claim
            // owner login swaps it for the OWNER session. BOTH die at the
            // completeSetup runtime restart — hence the settle gate (E9 ≺ E10).
            var sessionKind = "setup"
            var ownerLoginOk = false
            try {
                // (the fed-ID was minted above, before the PIN wait — #68)

                // Resolve THIS node's own NodeCode (PUBLIC handle). Prefer the one
                // captured from the banner; otherwise fetch it from the local node.
                val nodeCode = capturedNodeCode?.takeIf { it.isNotBlank() }
                    ?: client.getNodeCode(CIRISApiClient.LOCAL_NODE_URL).code

                // SELF-claim: drive the LOCAL node to claim ITSELF. The local node
                // decodes its own NodeCode (loopback transport_hint), signs the
                // owner-binding in its substrate, and POSTs it to its own
                // /v1/setup/root. Reuses the existing claim-remote client path.
                val resp = client.claimRemote(
                    nodeCode = nodeCode,
                    claimPin = claimPin.trim(),
                    cohortScope = cohortScope,
                    localNodeUrl = CIRISApiClient.LOCAL_NODE_URL,
                    // claim-remote requires a live :4243 bearer session. This
                    // runs BEFORE completeSetup (see SetupScreen — claim THEN
                    // complete), so the app's setup-time session is still valid
                    // here; the default token=accessToken is correct. (Doing it
                    // AFTER completeSetup fails: the reload invalidates the
                    // session → 401 "invalid or expired session".)
                    // SELF-claim: set the owner's login password + friendly username
                    // on the ROOT cert so the owner can obtain a SYSTEM_ADMIN session
                    // (POST /v1/auth/login with EITHER `eric` or the wa_id) — the
                    // prerequisite for approving a device-auth grant.
                    ownerPassword = _state.value.userPassword.ifBlank { null },
                    ownerUsername = _state.value.username.ifBlank { null },
                    // NODE VENDOR DRIFT #11 (restored after the 2.9.28 re-vendor
                    // dropped it): OAuth owners have NO password, so the two lines
                    // above give them nothing and the claim would leave them unable
                    // to authenticate to the node they just claimed — age band and
                    // announce silently skipped (CIRISServer#384). The node stamps
                    // this pair on the ROOT cert and OAuth sign-in resolves it, so
                    // signing in with Google IS the owner session. Sent only when
                    // the user actually signed in.
                    ownerOauthProvider = _state.value.oauthProvider
                        .takeIf { _state.value.isGoogleAuth },
                    ownerOauthExternalId = _state.value.googleUserId
                        ?.takeIf { _state.value.isGoogleAuth },
                )
                // [ORDER] E5→E9 GATE (FSD/FIRST_RUN_STATECHART.md): on a successful
                // claim, inProgress stays TRUE through the whole post-claim block
                // below (owner login → setAgeSelf → announce → device name).
                // SetupScreen's settle-await (`first { !inProgress }`) gates
                // completeSetup — releasing it here (the old behavior) let the
                // runtime restart race those :4243 calls → 401 "invalid or
                // expired session" on setAgeSelf. A REJECTED claim settles now
                // (no post-claim work follows).
                // A mint skipped as alias_held left the key id unknown: the claim
                // signed with this home's key and names it, so take it from there.
                if (resp.role != null && _state.value.federationIdentity.identityKeyId == null) {
                    resp.identityKeyId?.let { id ->
                        _state.value = _state.value.copy(
                            federationIdentity = _state.value.federationIdentity.copy(identityKeyId = id),
                        )
                    }
                }
                _state.value = _state.value.copy(
                    ownershipClaim = _state.value.ownershipClaim.copy(
                        inProgress = resp.role != null,
                        claimed = resp.role != null,
                        role = resp.role,
                        waId = resp.waId,
                        error = if (resp.role == null) {
                            resp.error ?: "Node did not confirm ownership"
                        } else null,
                    )
                )
                if (resp.role != null) {
                    PlatformLogger.i(TAG, "[ORDER] claim_accepted role=${resp.role} waId=${resp.waId} (session=$sessionKind)")
                } else {
                    PlatformLogger.w(TAG, "[ORDER] claim_rejected: ${resp.error}")
                    PlatformLogger.w(TAG, "[ORDER] claim_settled claimed=false (rejected — no post-claim work)")
                }

                // POST-CLAIM owner sequence (now that the node is owned + the owner
                // fed-ID exists): (1) log in with the account credential to get the
                // owner SYSTEM_ADMIN session, then (2) record the age band the user
                // chose earlier via the loopback owner endpoint POST /v1/self/age.
                // Both are best-effort — a failure surfaces but never blocks COMPLETE.
                if (resp.role != null) {
                    val waId = resp.waId
                    val password = _state.value.userPassword
                    // NODE VENDOR DRIFT #11 (restored after the 2.9.28 re-vendor
                    // dropped it): THE CLAIM IS THE AUTHENTICATION (CIRISServer#393).
                    //
                    // The node returns the owner's session WITH the claim, so we take
                    // it and stop. Re-authenticating here asked the owner to prove
                    // with a password what they had just proved with a one-time PIN
                    // and a hybrid signature over the owner-binding — weaker evidence,
                    // twice — and an OAuth owner HAS no password, so the block below
                    // was skipped entirely and every step that needed the owner
                    // session (age band, announce, replication consent) skipped with
                    // it. The node was claimed and the app fell back to login.
                    val claimToken = resp.accessToken
                    if (!claimToken.isNullOrBlank()) {
                        client.setAccessToken(claimToken)
                        sessionKind = "owner"
                        ownerLoginOk = true
                        PlatformLogger.i(
                            TAG,
                            "[ORDER] owner_login ok (session minted BY the claim — no re-auth)",
                        )
                    } else if (!waId.isNullOrBlank() && password.isNotBlank()) {
                        try {
                            PlatformLogger.i(TAG, "[ORDER] owner_login begin (session=$sessionKind → owner, target=node)")
                            // MUST target the NODE (:4243): the claim wrote the owner
                            // ROOT cert into the node's substrate and rotated the
                            // setup session; the brain (:8080) is still in setup mode
                            // with no auth routes (client.login() there parse-fails
                            // on the 404 body — the E6x signature).
                            val nodeToken = client.loginToNode(waId, password, CIRISApiClient.LOCAL_NODE_URL)
                            client.setAccessToken(nodeToken)
                            sessionKind = "owner"
                            ownerLoginOk = true
                            PlatformLogger.i(TAG, "[ORDER] owner_login ok (session now=owner)")
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            PlatformLogger.w(TAG, "[ORDER] owner_login FAILED (continuing on session=$sessionKind): ${e.message}")
                        }
                    } else {
                        // The guard states are THE diagnostic for post-claim 401s:
                        // a successful claim ROTATES the setup session (privilege
                        // boundary crossed), so without an owner login every
                        // subsequent :4243 call is a guaranteed 401.
                        PlatformLogger.w(
                            TAG,
                            "[ORDER] owner_login SKIPPED (waId_present=${!waId.isNullOrBlank()} " +
                                "password_present=${password.isNotBlank()}) — no owner session",
                        )
                    }
                    val band = _state.value.ageRange.selectedBandToken
                    // The age band is the person's answer: it is never written to a
                    // log (CSD-083 PRIORITY 2). A line says that a write happened
                    // and how it ended, nothing more.
                    if (!ownerLoginOk) {
                        // Statechart law (FSD/FIRST_RUN_STATECHART.md): setAgeSelf and
                        // announce REQUIRE the owner session — the claim rotated the
                        // setup bearer, so firing them now is a guaranteed 401.
                        // Skip honestly with markers; surface the age gap for retry.
                        PlatformLogger.w(TAG, "[ORDER] set_age SKIPPED (no owner session)")
                        if (_state.value.announcesThisDevice()) {
                            PlatformLogger.w(TAG, "[ORDER] announce SKIPPED (no owner session)")
                        }
                        if (!band.isNullOrBlank()) {
                            setStepOutcome { it.copy(age = StepOutcome(StepOutcomeKind.FAILED, NO_OWNER_SESSION)) }
                            _state.value = _state.value.copy(
                                ageRange = _state.value.ageRange.copy(
                                    recorded = false,
                                    error = "Your age range couldn't be recorded during setup — " +
                                        "you can set it after signing in.",
                                )
                            )
                        }
                    } else if (!band.isNullOrBlank()) {
                        // ALWAYS SENT. A bare 404 means this node does not take the
                        // write yet (0.6 mounts none today): said, and setup goes on. No
                        // edition decides it, so a node that mounts the route later works
                        // with no client change.
                        try {
                            PlatformLogger.i(
                                TAG,
                                "[ORDER] set_age begin (session=$sessionKind url=${CIRISApiClient.LOCAL_NODE_URL})",
                            )
                            client.setAgeSelf(band = band, localNodeUrl = CIRISApiClient.LOCAL_NODE_URL)
                            setStepOutcome { it.copy(age = StepOutcome(StepOutcomeKind.DONE), ageRecordedBand = band) }
                            _state.value = _state.value.copy(
                                ageRange = _state.value.ageRange.copy(recorded = true, error = null)
                            )
                            PlatformLogger.i(TAG, "[ORDER] age_recorded (session=$sessionKind)")
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            val outcome = outcomeOf(e)
                            PlatformLogger.w(TAG, "[ORDER] age_record ${outcome.kind} reason=${outcome.reasonId} status=${outcome.status} (session=$sessionKind)")
                            setStepOutcome { it.copy(age = outcome) }
                            _state.value = _state.value.copy(
                                ageRange = _state.value.ageRange.copy(
                                    recorded = false,
                                    error = if (outcome.kind == StepOutcomeKind.NOT_SERVED) null
                                    else "Couldn't record your age range yet.",
                                )
                            )
                        }
                    }

                    applyNodeOptionsAfterClaim(client, sessionKind, ownerLoginOk)

                    // [ORDER] E9 claim_settled: every :4243 session-consuming saga
                    // step above is now terminal. ONLY here may SetupScreen's
                    // settle-await release and completeSetup restart the runtime
                    // (E9 ≺ E10, FSD/FIRST_RUN_STATECHART.md § 3).
                    _state.value = _state.value.copy(
                        ownershipClaim = _state.value.ownershipClaim.copy(inProgress = false)
                    )
                    PlatformLogger.i(
                        TAG,
                        "[ORDER] claim_settled claimed=true login=$ownerLoginOk " +
                            "age_recorded=${_state.value.ageRange.recorded} " +
                            "announce_on=${_state.value.announceOwnership} " +
                            "session=$sessionKind — safe to complete",
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                // A settle timeout ended this claim ([failClaimOnTimeout]); it has
                // already written the outcome, and this must not overwrite it.
                throw e
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "claimLocalNodeOwnership: self-claim via local node failed: ${e.message}")
                PlatformLogger.w(TAG, "[ORDER] claim_settled claimed=false (exception, session=$sessionKind): ${e.message}")
                // NO ANSWER, or a 5xx: the claim may have landed. Not "couldn't claim":
                // say it is not known, read the owner, and draw what the read says.
                val noAnswer = e !is ai.ciris.mobile.shared.api.NodeRefusal || e.statusCode >= 500
                if (noAnswer && settleClaimNotKnown(e)) return@launch
                val msg = e.message.orEmpty()
                val isPinRejection = msg.contains("claim_pin", ignoreCase = true) ||
                    msg.contains("claim pin", ignoreCase = true) ||
                    msg.contains("invalid pin", ignoreCase = true)
                _state.value = _state.value.copy(
                    ownershipClaim = _state.value.ownershipClaim.copy(
                        inProgress = false,
                        claimed = false,
                        error = if (isPinRejection) {
                            "The node rejected the claim PIN — it may have already been " +
                                "claimed or the PIN expired."
                        } else {
                            "Couldn't claim ownership of this device's local node: " +
                                "${e.message ?: "unknown error"}"
                        },
                        // NODE VENDOR DRIFT #14 (restored after the 2.9.28
                        // re-vendor dropped it): a REJECTED pin will be rejected
                        // again — the node has already been claimed, or the pin is
                        // spent. Anything else here is an exception reaching the
                        // local node: it may not have finished starting, so
                        // retrying is exactly the remedy.
                        errorRecoverable = !isPinRejection,
                    )
                )
            }
        }
    }

    /**
     * A claim got no answer (or a 5xx). It may have landed, so the screen says "not known" while
     * the node's owner is read, then draws what the read says (CSD-082/083):
     *  * an owner is there: the owned-node outcome (sign in as that owner); no Retry.
     *  * no owner (a fresh node): the claim did not land; the original failure stands and Retry is offered.
     *  * the read gets no answer either: stays "not known"; no Retry. A retry is never automatic.
     * Returns true when it settled the state itself, false to let the caller's failure stand.
     */
    private suspend fun settleClaimNotKnown(cause: Exception): Boolean {
        val loc = ai.ciris.mobile.shared.localization.LocalizationHelper
        _state.value = _state.value.copy(
            ownershipClaim = _state.value.ownershipClaim.copy(
                inProgress = true, claimed = false,
                errorId = CLAIM_NOT_KNOWN, error = loc.getString("mobile.setup_claim_not_known"),
                errorRecoverable = false, ownerSignIn = false,
            )
        )
        val probe = try {
            ownerProbeProvider?.invoke()
                ?: (apiClient as? CIRISApiClient)?.probeNodeOwnershipForClaim(CIRISApiClient.LOCAL_NODE_URL)
                ?: ai.ciris.mobile.shared.models.NodeOwnershipProbe.Unknown("no client")
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            ai.ciris.mobile.shared.models.NodeOwnershipProbe.Unknown(e.message ?: "exception")
        }
        PlatformLogger.i(TAG, "[ORDER] claim no answer: owner re-read = $probe")
        val outcome = ai.ciris.mobile.shared.models.OwnedNodeClaim.outcomeFor(probe)
        val key = ai.ciris.mobile.shared.models.OwnedNodeClaim.messageKey(outcome)
        _state.value = _state.value.copy(
            ownershipClaim = _state.value.ownershipClaim.let { c ->
                when {
                    outcome != null && key != null -> c.copy(
                        inProgress = false, claimed = false, errorId = outcome, error = loc.getString(key),
                        errorRecoverable = false,
                        ownerSignIn = ai.ciris.mobile.shared.models.OwnedNodeClaim.needsOwnerSignIn(outcome),
                    )
                    probe is ai.ciris.mobile.shared.models.NodeOwnershipProbe.Known -> c.copy(
                        // No owner: the claim did not land, so the old line and Retry are true.
                        inProgress = false, claimed = false, errorId = null,
                        error = "Couldn't claim ownership of this device's local node: ${cause.message ?: "unknown error"}",
                        errorRecoverable = true,
                    )
                    else -> c.copy(
                        inProgress = false, claimed = false, errorId = CLAIM_NOT_KNOWN,
                        error = loc.getString("mobile.setup_claim_not_known_still"), errorRecoverable = false,
                    )
                }
            }
        )
        return true
    }

    /**
     * The node's own options, once there is an owner session: announce, the
     * trace-replication consent, and the device's friendly name. Shared by the
     * self-claim (new CIRIS ID) and the add-device path, because both leave
     * the wizard holding an owner session on a node it just bound, and the
     * options the person answered belong to THIS node either way.
     * Every step is non-fatal and logs under the same `[ORDER]` keys.
     */
    private suspend fun applyNodeOptionsAfterClaim(
        client: CIRISApiClient,
        sessionKind: String,
        ownerLoginOk: Boolean,
    ) {
        // Kept for the capture write that follows the agent's completion: the
        // node route needs an owned node and an owner session.
        ownerSessionKept = ownerLoginOk
        // The PRIVACY answers the step could not send (remote client, no answer, Continue): once, with the owner session.
        sendHeldPrivacyChoices(ownerLoginOk)
        // OPTIONAL federation opt-in: if the user toggled "Announce
        // yourself to the federation" ON, promote the owner-binding
        // self→FEDERATION and enable the node's identity announce. The
        // claim already succeeded, so this is NON-FATAL — but its outcome is
        // KEPT (done / refused with the reason id / failed / not served) and
        // COMPLETE draws it: a step the person answered and the node did not
        // take is never dropped (CSD-083 PRIORITY 1). Takes effect on the
        // node's next boot.
        if (_state.value.announcesThisDevice()) {
            if (!ownerLoginOk) {
                setStepOutcome { it.copy(announce = StepOutcome(StepOutcomeKind.FAILED, NO_OWNER_SESSION)) }
            } else try {
                PlatformLogger.i(TAG, "[ORDER] announce begin (session=$sessionKind)")
                val ann = client.announceOwnership(localNodeUrl = CIRISApiClient.LOCAL_NODE_URL)
                PlatformLogger.i(
                    TAG,
                    "[ORDER] announced to federation " +
                        "(owner=${ann.owner} cohort=${ann.cohortScope} session=$sessionKind); " +
                        "takes effect ${ann.announceTakesEffect ?: "next boot"}",
                )
                setStepOutcome { it.copy(announce = StepOutcome(StepOutcomeKind.DONE), announceNotice = null) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val outcome = outcomeOf(e)
                PlatformLogger.w(TAG, "[ORDER] announce ${outcome.kind} reason=${outcome.reasonId} status=${outcome.status} (non-fatal, session=$sessionKind)")
                setStepOutcome { it.copy(announce = outcome) }
            }
        }

        // EXPLICIT trace-sharing consent (ciris-server explicit-consent
        // cut): consent:replication is NO LONGER auto-authored at node
        // boot — when the user opted into "Send traces to CIRIS L3C",
        // the wizard must POST /v1/federation/consent once, after the
        // owner claim (the route is owner-gated). Without this call the
        // node reports nothing to the canonical — sealed traces never
        // replicate (runbook §1/§3). NON-FATAL like announce, and its outcome
        // is kept and drawn the same way; the Manage Consent card can retry.
        val traceYes = ownerLoginOk && _state.value.accordMetricsConsent
        // EDITION 2 (0.6): the yes is the owner's consent to analysis of their agent's traces,
        // one POST to the node. It never reads canonical/servers (a fresh mesh lists none).
        // EDITION 1 keeps the old call below, unchanged. An edition that cannot be read sends nothing.
        val traceEdition = if (traceYes) addDeviceEdition() else ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_1
        if (traceYes && traceEdition != ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_1) {
            // On edition 2 the Yes is the traces answer (capture, written after the completion). The
            // analysis grant is the SCORING grant: sent only when the person ticked "be scored" too.
            if (_state.value.traceAnalyze) {
                applyCapacityAnalysis(client, traceEdition, sessionKind)
            } else {
                PlatformLogger.i(TAG, "[ORDER] capacity_analysis not sent: scoring was not asked for (session=$sessionKind)")
                setStepOutcome { it.copy(analysis = StepOutcome(StepOutcomeKind.DONE, ANALYSIS_NOT_ASKED)) }
            }
        } else if (traceYes) {
            try {
                PlatformLogger.i(TAG, "[ORDER] federation_consent begin (session=$sessionKind)")
                // `analyze` is the owner's OWN answer from the
                // consent screen, not a constant. The substrate
                // marks the be-scored dimension required:false with
                // named costs; sending true regardless granted a
                // dimension the user was never asked about.
                val consentRaw = client.authorFederationConsent(
                    analyze = _state.value.traceAnalyze,
                    localNodeUrl = CIRISApiClient.LOCAL_NODE_URL,
                )
                PlatformLogger.i(
                    TAG,
                    "[ORDER] federation_consent authored (scope=" +
                        "${FederationConsentScopes.describe(FederationConsentScopes.TO_CANONICAL)} " +
                        "analyze=${_state.value.traceAnalyze} " +
                        "session=$sessionKind): ${consentRaw.take(200)}",
                )
                setStepOutcome { it.copy(trace = StepOutcome(StepOutcomeKind.DONE)) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val outcome = outcomeOf(e)
                PlatformLogger.w(
                    TAG,
                    "[ORDER] federation_consent ${outcome.kind} reason=${outcome.reasonId} status=${outcome.status} " +
                        "(non-fatal, session=$sessionKind) — traces will NOT replicate until consent is " +
                        "authored (retry via Manage Consent)",
                )
                setStepOutcome { it.copy(trace = outcome) }
            }
        } else {
            // A SILENT skip here is indistinguishable from success and
            // costs a whole debugging cycle: the node seals traces, keeps
            // them at (cohort_scope=self, tier=local) forever because no
            // grant covers `trace:`, converges to its consent peer, and
            // reports healthy. A live run skipped this step and the saga
            // still verified CONFORMANT, because the step was not in the
            // edge list — so nothing anywhere said the word "skipped".
            //
            // Name which conjunct failed. Emitted under the same [ORDER]
            // key as the success path so the saga sees the step either way.
            if (_state.value.accordMetricsConsent && !ownerLoginOk) {
                // The person said Yes and nothing could be sent: kept and drawn.
                setStepOutcome { it.copy(trace = StepOutcome(StepOutcomeKind.FAILED, NO_OWNER_SESSION)) }
            }
            PlatformLogger.w(
                TAG,
                "[ORDER] federation_consent SKIPPED (session=$sessionKind): " +
                    "owner_login=$ownerLoginOk trace_opt_in=${_state.value.accordMetricsConsent} " +
                    "announce_on=${_state.value.announceOwnership} — " +
                    "traces will seal locally and NEVER replicate to the canonical " +
                    "(no grant covers trace:; rows strand at self/local). " +
                    "Fix: enable Data & Privacy → Send traces, which authors the grant.",
            )
        }

        // CIRISClient#366: the capture switch is the NODE's row (CSD-147 `capture_act`), written once,
        // here, with the owner session the claim gave, BEFORE `complete_setup`. A run-without-AI agent
        // replaces itself with the node about 250 ms after completing, so a write sent after that went
        // to an address nobody answered and held COMPLETE on its Continue button.
        if (hasAgent && _state.value.accordMetricsConsent) {
            val capture = if (ownerLoginOk) writeTraceCapture(client)
            else StepOutcome(StepOutcomeKind.FAILED, NO_OWNER_SESSION).also {
                PlatformLogger.w(TAG, "[ORDER] capture write NOT SENT: no owner session (session=$sessionKind)")
            }
            setStepOutcome { it.copy(capture = capture) }
        }

        // Persist the OPTIONAL friendly device name (e.g. "Mac mini")
        // the user typed in the fed-ID step as a CLIENT-SIDE preference
        // so the UI can label "this device". Best-effort; never blocks.
        // TODO(0.5.60): persist device name to the occurrence once the
        // server has a label field on the wizard's mint/claim request.
        val deviceName = _state.value.deviceName.trim()
        if (deviceName.isNotBlank()) {
            try {
                createSecureStorage().save(PREF_DEVICE_NAME, deviceName)
                PlatformLogger.i(TAG, "claimLocalNodeOwnership: device name '$deviceName' saved (client-side pref)")
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "claimLocalNodeOwnership: failed to persist device name: ${e.message}")
            }
        }
    }

    /**
     * Edition 2: grant analysis of this agent's traces on the node, once, with the owner session
     * (`POST /v1/self/consent/capacity-analysis` `{}`). A refusal keeps the node's reason id. No
     * answer is "not known": ONE re-read with GET decides, and the write is never re-sent.
     */
    private suspend fun applyCapacityAnalysis(
        client: CIRISApiClient,
        edition: ai.ciris.mobile.shared.models.capability.NodeEdition,
        sessionKind: String,
    ) {
        if (edition != ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2) {
            PlatformLogger.w(TAG, "[ORDER] capacity_analysis NOT SENT: edition not known (session=$sessionKind)")
            setStepOutcome { it.copy(analysis = StepOutcome(StepOutcomeKind.FAILED, ANALYSIS_EDITION_UNKNOWN)) }
            return
        }
        PlatformLogger.i(TAG, "[ORDER] capacity_analysis begin (session=$sessionKind)")
        val outcome = when (val a = client.grantCapacityAnalysis(CIRISApiClient.LOCAL_NODE_URL)) {
            is ai.ciris.mobile.shared.api.CapacityAnswer.Done -> StepOutcome(StepOutcomeKind.DONE)
            is ai.ciris.mobile.shared.api.CapacityAnswer.Refused ->
                StepOutcome(StepOutcomeKind.REFUSED, a.reasonId ?: "http.${a.status}", a.status)
            ai.ciris.mobile.shared.api.CapacityAnswer.NotServed -> StepOutcome(StepOutcomeKind.NOT_SERVED, status = 404)
            ai.ciris.mobile.shared.api.CapacityAnswer.NoAnswer -> {
                PlatformLogger.w(TAG, "[ORDER] capacity_analysis no answer: reading the stance once")
                when (val r = client.readCapacityAnalysis(CIRISApiClient.LOCAL_NODE_URL)) {
                    is ai.ciris.mobile.shared.api.CapacityAnswer.Done ->
                        if (r.stance == ai.ciris.mobile.shared.api.CAPACITY_STANCE_GRANTED) StepOutcome(StepOutcomeKind.DONE)
                        else StepOutcome(StepOutcomeKind.FAILED, ANALYSIS_NOT_GRANTED)
                    else -> StepOutcome(StepOutcomeKind.FAILED)
                }
            }
        }
        PlatformLogger.i(TAG, "[ORDER] capacity_analysis ${outcome.kind} reason=${outcome.reasonId} status=${outcome.status}")
        setStepOutcome { it.copy(analysis = outcome) }
    }

    // ========== Outcomes of the steps asked of the node (CSD-082/083 PRIORITY) ==========

    /** The claim left the wizard holding an owner session (set where the node options are applied). */
    internal var ownerSessionKept: Boolean = false

    private fun setStepOutcome(f: (NodeOwnershipClaimState) -> NodeOwnershipClaimState) {
        _state.value = _state.value.copy(ownershipClaim = f(_state.value.ownershipClaim))
    }

    /**
     * How a failed write ended, from the exception alone: a refusal by the node's
     * id, a node that does not take the write (a BARE 404, no id), or a call
     * that did not complete. Never reads the message, so no sentence and no
     * answer the person gave can end up in a log or a line.
     */
    private fun outcomeOf(e: Exception): StepOutcome = when (e) {
        is ai.ciris.mobile.shared.api.NodeRefusal ->
            if (e.statusCode == 404 && e.body == null) {
                StepOutcome(StepOutcomeKind.NOT_SERVED, status = 404)
            } else if (e.statusCode == 501 && e.reasonId == AGE_AWAITS_PERSIST) {
                // 0.6, until the producer lands: the node says it cannot record the age YET. Not a
                // refusal of the person's answer; drawn as "not recorded yet", and setup goes on.
                StepOutcome(StepOutcomeKind.NOT_SERVED, AGE_AWAITS_PERSIST, 501)
            } else {
                StepOutcome(StepOutcomeKind.REFUSED, e.reasonId ?: "http.${e.statusCode}", e.statusCode)
            }
        else -> StepOutcome(StepOutcomeKind.FAILED)
    }

    /**
     * Wait for the claim to settle, at most [claimSettleTimeoutMs]. A claim that
     * has not settled by then is ENDED here ([failClaimOnTimeout]), so the caller
     * never goes on to completeSetup over a claim that was not made. False = timed out.
     */
    private suspend fun awaitClaimSettled(): Boolean {
        val settled = kotlinx.coroutines.withTimeoutOrNull(claimSettleTimeoutMs) {
            _state.first { !it.ownershipClaim.inProgress }
        }
        if (settled != null) return true
        PlatformLogger.w(TAG, "[ORDER] settle_await TIMEOUT — ending the claim as failed")
        failClaimOnTimeout()
        return false
    }

    /**
     * The claim did not settle in time. If the node had NOT confirmed ownership,
     * the claim FAILED: COMPLETE holds with Retry, and nothing completes. If it had
     * (a follow-up step hung), the claim stands and each step still unanswered is
     * marked not finished. Either way the running job is cancelled, so a late
     * answer cannot flip the state after it was reported.
     */
    private fun failClaimOnTimeout() {
        claimJob?.cancel()
        claimJob = null
        val c = _state.value.ownershipClaim
        // On the add-device path the node IS owned once `complete` applied the claim.
        val landed = c.claimed || _state.value.addDevice.phase == AddDevicePhase.APPLIED
        if (landed) {
            val timedOut = StepOutcome(StepOutcomeKind.FAILED, STEP_TIMED_OUT)
            val st = _state.value
            _state.value = st.copy(
                ownershipClaim = c.copy(
                    inProgress = false,
                    claimed = true,
                    // A seat with no owner session collected (the pickup never answered) is not finished: the claim stands,
                    // but the agent's completion is not sent on it, and Try again collects the session once more (CSD-093 §2.2).
                    errorId = if (c.claimed) c.errorId else CLAIM_SETTLE_TIMEOUT,
                    error = if (c.claimed) c.error else ai.ciris.mobile.shared.localization.LocalizationHelper.getString("mobile.setup_claim_timed_out"),
                    errorRecoverable = if (c.claimed) c.errorRecoverable else true,
                    age = if (c.age.kind == StepOutcomeKind.NONE && !st.ageRange.selectedBandToken.isNullOrBlank()) timedOut else c.age,
                    announce = if (c.announce.kind == StepOutcomeKind.NONE && st.announcesThisDevice()) timedOut else c.announce,
                    trace = if (c.trace.kind == StepOutcomeKind.NONE && st.accordMetricsConsent) timedOut else c.trace,
                )
            )
        } else {
            _state.value = _state.value.copy(
                ownershipClaim = c.copy(
                    inProgress = false,
                    claimed = false,
                    awaitingApproval = false,
                    errorId = CLAIM_SETTLE_TIMEOUT,
                    error = ai.ciris.mobile.shared.localization.LocalizationHelper.getString("mobile.setup_claim_timed_out"),
                    errorRecoverable = true,
                )
            )
        }
    }

    /** `GET /v1/setup/status` on the agent: is setup still required? Null when the read got no answer. */
    private suspend fun readBackSetupStatus(): Boolean? = try {
        setupRequiredReader?.invoke() ?: apiClient.getSetupStatus().data.setup_required
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        PlatformLogger.w(TAG, "[ORDER] complete_setup re-read failed: ${e.message}")
        null
    }

    private fun setCompleteOutcome(phase: SetupCompletePhase, reasonId: String? = null, asks: Int) {
        setStepOutcome { it.copy(setupComplete = SetupCompleteOutcome(phase, reasonId, asks)) }
    }

    /**
     * **Ask the agent to complete setup** (`POST /v1/setup/complete`) and KEEP the
     * answer as its own outcome, apart from the claim's (CSD-082). Provisional
     * (CIRISAgent 0.6 branch, unverified):
     *
     *  - 409 `owner_not_verifiable` whose reason can pass (`owner_standing_unreadable`,
     *    or any node token) WAITS: the request is sent again, at most
     *    from [ownerStandingAskMs], doubling to [ownerStandingMaxAskMs], for at most
     *    [ownerStandingWindowMs], with the phase visible. Out of window it ends as
     *    WAITING_STOPPED ("Check again"), not as a failure.
     *  - 409 with `checked` false and `owner_standing_unavailable` or `no_node` is
     *    TERMINAL: asking again can never succeed.
     *  - 409 `node_unclaimed` is a wait after a claim that WAS made (the node has not
     *    caught up), and its own state ([SetupCompletePhase.NODE_UNCLAIMED]) when no
     *    claim was made.
     *  - 423 `stopped_by_owner` is its own state; no control is offered.
     *  - the refusal's `message` is never read.
     */
    suspend fun runSetupComplete(
        submit: suspend (CompleteSetupRequest) -> SetupCompletionResult,
    ): SetupCompletionResult {
        var asks = 0
        var waited = 0L
        var gap = ownerStandingAskMs
        while (true) {
            asks++
            setCompleteOutcome(SetupCompletePhase.ASKING, null, asks)
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { completeSetup(submit) }
            if (result.success) {
                // The trace choice was written to the node with the claim's follow-ups,
                // before this call (CIRISClient#366); nothing is sent to the node after it.
                applyClaimAnchor()
                setCompleteOutcome(SetupCompletePhase.DONE, null, asks)
                return result
            }
            val claim = _state.value.ownershipClaim
            val claimMade = claim.claimed
            val reason = result.refusalReason
            val phase: SetupCompletePhase = when {
                result.refusal == null -> SetupCompletePhase.FAILED
                result.status == 423 ->
                    if (result.refusal == "stopped_by_owner") SetupCompletePhase.STOPPED_BY_OWNER else SetupCompletePhase.HELD
                result.refusal == "node_unclaimed" -> when {
                    // A declined or under-18 setup made no claim ON PURPOSE: nothing offers one.
                    claim.skipped -> SetupCompletePhase.NEEDS_STEWARD
                    claimMade -> SetupCompletePhase.WAITING_FOR_OWNER_STANDING
                    else -> SetupCompletePhase.NODE_UNCLAIMED
                }
                result.refusal == "owner_not_verifiable" ->
                    if (result.refusalChecked == false &&
                        (reason == OWNER_STANDING_UNAVAILABLE || reason == NO_NODE)
                    ) SetupCompletePhase.UNAVAILABLE else SetupCompletePhase.WAITING_FOR_OWNER_STANDING
                else -> SetupCompletePhase.FAILED
            }
            val id = reason ?: result.refusal
            if (phase == SetupCompletePhase.FAILED && result.refusal == null && (result.status == null || result.status >= 500)) {
                // NO ANSWER (or a 5xx): the completion may have gone. Say "not known", read the
                // agent's own status, and draw what it says. NEVER re-sent (CIRISAgent#1193).
                PlatformLogger.i(TAG, "[ORDER] complete_setup no answer status=${result.status} — reading setup status")
                setCompleteOutcome(SetupCompletePhase.NOT_KNOWN, null, asks)
                val setupRequired = readBackSetupStatus()
                when (setupRequired) {
                    false -> setCompleteOutcome(SetupCompletePhase.DONE, null, asks)
                    true -> setCompleteOutcome(SetupCompletePhase.FAILED, null, asks)
                    null -> Unit // still not known
                }
                PlatformLogger.i(TAG, "[ORDER] complete_setup re-read setup_required=$setupRequired")
                return result
            }
            if (result.refusal != null) {
                // A NAMED refusal is drawn by its own line, not by the generic
                // technical-details panel (which would print the body).
                _state.value = _state.value.copy(submissionError = null)
            }
            if (phase == SetupCompletePhase.WAITING_FOR_OWNER_STANDING) {
                // The card's cadence: the first gap doubling to a cap, for a bounded window.
                if (waited >= ownerStandingWindowMs) {
                    PlatformLogger.i(TAG, "[ORDER] complete_setup wait window over reason=$id asks=$asks")
                    setCompleteOutcome(SetupCompletePhase.WAITING_STOPPED, id, asks)
                    return result
                }
                PlatformLogger.i(TAG, "[ORDER] complete_setup waiting reason=$id asks=$asks")
                setCompleteOutcome(SetupCompletePhase.WAITING_FOR_OWNER_STANDING, id, asks)
                // The guard flag was released by completeSetup; hold it across the wait.
                _state.value = _state.value.copy(isSubmitting = true)
                delay(gap)
                waited += gap
                gap = minOf(gap * 2, ownerStandingMaxAskMs)
                continue
            }
            PlatformLogger.i(TAG, "[ORDER] complete_setup ended phase=$phase reason=$id status=${result.status}")
            setCompleteOutcome(phase, id, asks)
            return result
        }
    }

    /** `PUT v1/config/traces.capture {"value": true}` to the node, with its outcome as a step outcome. */
    private suspend fun writeTraceCapture(client: CIRISApiClient): StepOutcome {
        PlatformLogger.i(TAG, "[ORDER] capture write begin PUT v1/config/traces.capture value=true (before completion)")
        val outcome = try {
            when (val w = client.putTraceCapture(true, nodeUrl = CIRISApiClient.LOCAL_NODE_URL)) {
                is ai.ciris.mobile.shared.api.CaptureWrite.Done -> StepOutcome(StepOutcomeKind.DONE)
                // A bare 404 (no body, no reason id) is a node that does not serve the route: not a refusal.
                ai.ciris.mobile.shared.api.CaptureWrite.NotServed -> StepOutcome(StepOutcomeKind.NOT_SERVED, status = 404)
                is ai.ciris.mobile.shared.api.CaptureWrite.Refused ->
                    StepOutcome(StepOutcomeKind.REFUSED, w.reasonId ?: "http.${w.status}", w.status)
                ai.ciris.mobile.shared.api.CaptureWrite.NoAnswer -> StepOutcome(StepOutcomeKind.FAILED)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            StepOutcome(StepOutcomeKind.FAILED)
        }
        PlatformLogger.i(TAG, "[ORDER] capture write ${outcome.kind} reason=${outcome.reasonId} status=${outcome.status}")
        return outcome
    }

    private var claimAnchor: ai.ciris.mobile.shared.approvals.ClaimAnchor? = claimAnchorOverride

    /**
     * THE OWNER APPROVES THE SIGNED TEMPLATE'S BASE LINK AT CLAIM (Eric, 2026-12-05). Called from
     * the one place setup completes on the agent build (a 200 from `POST /v1/setup/complete`),
     * after the claim, never at launch. [ai.ciris.mobile.shared.approvals.ClaimAnchor] approves
     * the one pending base-link deferral the agent marked `pre_approved`, once per claim, and
     * its outcome is kept for COMPLETE to draw. Nothing is asked of a setup that made no
     * claim; a session the agent does not honour fails the read, so nothing is approved and the
     * deferral stays the normal review.
     */
    internal suspend fun applyClaimAnchor() {
        val claim = _state.value.ownershipClaim
        // Only with the session the claim itself returned (or the owner's own login): a setup
        // session that was never replaced by the owner's is not asked to write.
        if (!hasAgent || !claim.claimed || claim.error != null || !ownerSessionKept) return
        val real = apiClient as? CIRISApiClient
        val anchor = claimAnchor
            ?: real?.let { ai.ciris.mobile.shared.approvals.ClaimAnchor(ai.ciris.mobile.shared.approvals.CIRISApprovalsApi(it)) }
                ?.also { claimAnchor = it }
            ?: return
        var drawn: String? = null
        var drawnDigest: String? = null
        val result = anchor.run(real?.baseUrl?.trim()?.trimEnd('/') ?: "local") { label, digest ->
            drawn = label
            drawnDigest = digest
            // Drawn at the moment of approval, before the write is sent.
            setStepOutcome { it.copy(anchorTemplate = label, anchorDigest = digest) }
        }
        val (outcome, _) = when (result) {
            is ai.ciris.mobile.shared.approvals.ClaimAnchorResult.Anchored ->
                StepOutcome(StepOutcomeKind.DONE) to drawn
            is ai.ciris.mobile.shared.approvals.ClaimAnchorResult.Refused -> StepOutcome(StepOutcomeKind.REFUSED, result.reasonId) to null
            ai.ciris.mobile.shared.approvals.ClaimAnchorResult.StillPending -> StepOutcome(StepOutcomeKind.FAILED, ANCHOR_STILL_PENDING) to null
            ai.ciris.mobile.shared.approvals.ClaimAnchorResult.NotKnown -> StepOutcome(StepOutcomeKind.FAILED) to null
            else -> return
        }
        PlatformLogger.i(TAG, "[ORDER] base-link anchor ${outcome.kind} reason=${outcome.reasonId}")
        setStepOutcome { it.copy(anchor = outcome, anchorTemplate = drawn, anchorDigest = drawnDigest) }
    }

    /**
     * "Check again" on COMPLETE, offered ONLY after the wait ran out ([SetupCompletePhase.WAITING_STOPPED]):
     * the 409 answered, so nothing was done and asking again is safe. Never after no answer or an unnamed
     * refusal: the completion may have gone (CIRISAgent#1193). Never re-claims.
     */
    fun retrySetupComplete(submit: suspend (CompleteSetupRequest) -> SetupCompletionResult): Boolean {
        if (!beginFinalStep()) return false
        viewModelScope.launch {
            try {
                runSetupComplete(submit)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[ORDER] complete retry failed: ${e.message}")
                setCompleteOutcome(SetupCompletePhase.FAILED, null, _state.value.ownershipClaim.setupComplete.asks)
            } finally {
                endFinalStep()
            }
        }
        return true
    }

    /**
     * Retry the CLAIM from COMPLETE, with the same providers the first attempt used.
     * Moved here from the screen so the settle timeout and the complete step are one
     * path a test can drive. A claim that lands finishes setup on the agent build
     * ([submit]); a timeout is a failed claim and nothing completes.
     */
    fun retryClaim(
        claimPinProvider: suspend () -> String?,
        nodeCodeProvider: suspend () -> String? = { null },
        submit: suspend (CompleteSetupRequest) -> SetupCompletionResult,
    ): Boolean {
        if (!beginFinalStep()) return false
        viewModelScope.launch {
            try {
                claimThenComplete(claimPinProvider, nodeCodeProvider, submit, completeWithoutAgent = false)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[ORDER] claim retry failed: ${e.message}")
            } finally {
                endFinalStep()
            }
        }
        return true
    }

    // ========== Add a device: the wizard's first question and the NEW device's half ==========
    //
    // CIRISServer 0.5.231 `FSD/ADD_DEVICE.md` §1, §2.1; CSD-093. Every call is to
    // THIS device's own node over loopback, with no session.

    private var addDevicePollJob: Job? = null

    /** The re-send loop while the other device is unreachable (CIRISServer#792). */
    private var addDeviceRetryJob: Job? = null

    private fun addDeviceApi(): ai.ciris.mobile.shared.api.AddDeviceSetupApi? =
        addDeviceApiOverride
            ?: (apiClient as? CIRISApiClient)?.let { ai.ciris.mobile.shared.api.ClientAddDeviceSetup(it) }

    private fun updateAddDevice(f: (AddDeviceSetupState) -> AddDeviceSetupState) {
        _state.value = _state.value.copy(addDevice = f(_state.value.addDevice))
    }

    /** The first question. */
    fun chooseIdentityPath(path: IdentityPath) {
        // A live request locks the answer (Codex, PR #189): NEW now would mint
        // and self-claim a second identity over it. Cancel first.
        if (path != _state.value.identityPath && _state.value.addDevice.pathLocked) {
            PlatformLogger.i(TAG, "[addDevice] path switch refused: a request is live (${_state.value.addDevice.phase})")
            return
        }
        _state.value = _state.value.copy(identityPath = path)
    }

    /** Raise the "Cancel this request" confirm. Nothing is abandoned until [confirmCancelAddDevice]. */
    fun askCancelAddDevice() {
        if (!_state.value.addDevice.cancellable) return
        // Nothing has reached the other device while re-sending to it, so
        // stopping is not an outward act and needs no confirm.
        if (_state.value.addDevice.phase == AddDevicePhase.RETRYING) {
            addDeviceRetryJob?.cancel()
            PlatformLogger.i(TAG, "[addDevice] stopped re-sending to an unreachable device")
            updateAddDevice { it.cleared(AddDeviceCancelOutcome.STOPPED_RETRYING) }
            return
        }
        // One step (CSD-093): the cancel writes no row and tells the other device nothing, so no sheet asks first.
        updateAddDevice { it.copy(confirmingCancel = true, cancelError = null) }
        confirmCancelAddDevice()
    }

    fun dismissCancelAddDevice() {
        updateAddDevice { it.copy(confirmingCancel = false) }
    }

    /**
     * **Cancel this device's request** — `DELETE /v1/setup/add-device`
     * (CIRISServer `fix/client-copy-0.5.232` `f9d25729`). The node retires its
     * poll, discards a held approval and the request's unused keys, and
     * withdraws it from the other device: a pending request leaves the owner's
     * list in about 3 s, an APPROVED one is undone there (the occurrence
     * revoked, the owner-binding withdrawn) in about 8 s. It works after a
     * restart. Then the first question is unlocked again.
     *
     *  * 200 → [AddDeviceCancelOutcome.WITHDRAWN].
     *  * 409 `add_device.already_owned` → the claim was already applied, so
     *    there is nothing to cancel: [AddDeviceCancelOutcome.ALREADY_APPLIED],
     *    and the path stays locked.
     *  * a bare 404 or 405 (no `reason_id`): a node at 0.5.231 or older has no
     *    DELETE (axum answers 405 for a known path with another method) →
     *    forgotten HERE only, [AddDeviceCancelOutcome.LOCAL_ONLY], with the
     *    honest wording: the other device keeps listing it until it expires,
     *    and an approval already held stays on this node unused.
     *  * anything else → the request stays live and the reason is shown.
     *
     * While re-sending to an unreachable device ([AddDevicePhase.RETRYING]) no
     * request has reached the other device, so stopping the loop is the cancel.
     */
    fun confirmCancelAddDevice() {
        val s = _state.value.addDevice
        if (!s.confirmingCancel || !s.cancellable || s.cancelling) {
            dismissCancelAddDevice()
            return
        }
        if (s.phase == AddDevicePhase.RETRYING) {
            addDeviceRetryJob?.cancel()
            PlatformLogger.i(TAG, "[addDevice] stopped re-sending to an unreachable device")
            updateAddDevice { it.cleared(AddDeviceCancelOutcome.STOPPED_RETRYING) }
            return
        }
        val api = addDeviceApi() ?: return
        updateAddDevice { it.copy(confirmingCancel = false, cancelling = true, cancelError = null, cancelOutcome = null, cancelUnsure = false, cancelStillLive = false) }
        viewModelScope.launch {
            try {
                api.cancel()
                addDevicePollJob?.cancel()
                PlatformLogger.i(TAG, "[addDevice] request cancelled on this device (was ${s.phase}); the other device is not told")
                updateAddDevice { it.cleared(AddDeviceCancelOutcome.WITHDRAWN) }
            } catch (e: ai.ciris.mobile.shared.api.NodeRefusal) {
                when {
                    e.reasonId == ADD_DEVICE_ALREADY_OWNED -> {
                        PlatformLogger.i(TAG, "[addDevice] cancel refused: the claim was already applied")
                        addDevicePollJob?.cancel()
                        updateAddDevice {
                            it.copy(cancelling = false, phase = AddDevicePhase.APPLIED, cancelOutcome = AddDeviceCancelOutcome.ALREADY_APPLIED)
                        }
                    }
                    else -> {
                        PlatformLogger.w(TAG, "[addDevice] cancel refused reason_id=${e.reasonId ?: "<none>"} status=${e.statusCode}")
                        updateAddDevice { it.copy(cancelling = false, cancelError = e.detail ?: e.reasonId ?: "cancel answered ${e.statusCode}") }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // NO ANSWER: the DELETE may have reached the node. Not known, so not
                // "failed": say so and read where the join stands; that read decides.
                PlatformLogger.w(TAG, "[addDevice] cancel got no answer (${e::class.simpleName}) — reading where it stands")
                addDevicePollJob?.cancel()
                updateAddDevice { it.copy(cancelling = false, cancelError = null, cancelUnsure = true) }
                rereadAfterCancelNoAnswer(api, s.phase)
            }
        }
    }

    /**
     * A cancel got no answer. Read the join (bounded) and let the read decide:
     * gone means withdrawn, applied means it is applied, still live means the
     * cancel did not land and the person may try again. If the read gets no
     * answer either, the screen stays on "not known".
     */
    private suspend fun rereadAfterCancelNoAnswer(
        api: ai.ciris.mobile.shared.api.AddDeviceSetupApi,
        wasPhase: AddDevicePhase,
    ) {
        repeat(ADD_DEVICE_CANCEL_REREADS) { attempt ->
            if (attempt > 0) delay(addDevicePollMs)
            val p = try {
                api.status()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[addDevice] re-read after a cancel failed: ${e.message}")
                return@repeat
            }
            val phase = serverPhase(p, previous = wasPhase)
            when (phase) {
                AddDevicePhase.IDLE, AddDevicePhase.INTERRUPTED -> {
                    addDevicePollJob?.cancel()
                    updateAddDevice { it.cleared(AddDeviceCancelOutcome.WITHDRAWN) }
                }
                AddDevicePhase.APPLIED -> {
                    addDevicePollJob?.cancel()
                    applyProgress(p, phase)
                    updateAddDevice { it.copy(cancelUnsure = false, cancelOutcome = AddDeviceCancelOutcome.ALREADY_APPLIED) }
                }
                AddDevicePhase.REQUESTED, AddDevicePhase.APPROVED -> {
                    // Still live: the cancel did not land. Offer it again.
                    applyProgress(p, phase)
                    updateAddDevice { it.copy(cancelUnsure = false, cancelError = null, cancelStillLive = true) }
                    if (phase == AddDevicePhase.REQUESTED) startAddDevicePolling()
                }
                else -> {
                    addDevicePollJob?.cancel()
                    applyProgress(p, phase)
                    updateAddDevice { it.copy(cancelUnsure = false) }
                }
            }
            return
        }
    }

    private fun AddDeviceSetupState.cleared(outcome: AddDeviceCancelOutcome) = copy(
        phase = AddDevicePhase.IDLE, matchCode = null, ownerKeyId = null, detail = null,
        refusalReasonId = null, refusalStatus = null, confirmingCancel = false,
        cancelling = false, cancelOutcome = outcome, cancelError = null, cancelUnsure = false, cancelStillLive = false,
    )

    /** The fedID as typed, pasted or scanned. One handler for all three (a scan fills the field, it never sends). */
    fun setAddDeviceContact(value: String) {
        updateAddDevice { it.copy(contact = value) }
    }

    /**
     * Ask this node where an add-device request stands, once, when the wizard
     * opens — the restart-resume (`FSD/ADD_DEVICE.md` §2.1).
     *
     *  * `approved` / `applied` / `requested`: a request from before this
     *    wizard (the app restarted, or the node rebooted with a VERIFIED
     *    approval held in `<home>/add_device_pending.json`). The wizard resumes
     *    the add-device path rather than starting over, and keeps polling a
     *    `requested` one.
     *  * `idle`: nothing outstanding; the first question is asked.
     *  * the node not answering, or a status with no reason id (a 404 with no
     *    body included): nothing is concluded (the request itself is the real test).
     */
    fun probeAddDevice() {
        val api = addDeviceApi() ?: return
        viewModelScope.launch {
            try {
                val p = api.status()
                updateAddDevice { it.copy(availability = AddDeviceAvailability.AVAILABLE) }
                val phase = serverPhase(p, previous = AddDevicePhase.IDLE)
                if (phase != AddDevicePhase.IDLE) {
                    PlatformLogger.i(TAG, "[addDevice] resuming a request from before this wizard: state=${p.state}")
                    _state.value = _state.value.copy(identityPath = IdentityPath.EXISTING)
                    applyProgress(p, phase)
                    if (phase == AddDevicePhase.REQUESTED) startAddDevicePolling()
                }
            } catch (e: ai.ciris.mobile.shared.api.NodeRefusal) {
                // A refusal, or a status with no reason id: a read that failed. Nothing is concluded.
                PlatformLogger.w(TAG, "[addDevice] status probe answered ${e.statusCode} reason_id=${e.reasonId ?: "<none>"}")
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[addDevice] status probe failed: ${e.message}")
            }
        }
    }

    /**
     * `POST /v1/setup/add-device {contact, label}`. The label is the device
     * name ("S23 Phone"), the only naming question on this path. On 202 the
     * match code is shown and polling starts; a refusal lands by id.
     *
     * Also "Send a new request" after a denial, an expiry or a failure: the
     * node mints fresh device keys for every request.
     *
     * **`add_device.unreachable` is retried** (CIRISServer#792): when this
     * device boots a few minutes after the owner's, the first-contact link can
     * take 2+ minutes to come up. The request is re-sent every
     * [addDeviceRetryMs] for [addDeviceRetryWindowMs] in [AddDevicePhase.RETRYING]
     * ("Can't reach your other device yet — still trying", Cancel available);
     * after that the refusal shows with a manual Try again.
     */
    fun sendAddDeviceRequest() {
        val api = addDeviceApi() ?: return
        val s = _state.value
        val contact = s.addDevice.contact.trim()
        if (contact.isEmpty() || s.addDevice.phase == AddDevicePhase.SENDING) return
        addDevicePollJob?.cancel()
        addDeviceRetryJob?.cancel()
        val label = s.deviceName.trim().ifBlank { null }
        updateAddDevice {
            it.copy(
                phase = AddDevicePhase.SENDING, matchCode = null, ownerKeyId = null, detail = null,
                refusalReasonId = null, refusalStatus = null, cancelOutcome = null, cancelError = null,
                cancelUnsure = false,
            )
        }
        addDeviceRetryJob = viewModelScope.launch {
            addDevicePickup = null
            var announced = false
            var waited = 0L
            while (isActive) {
                // The node's own Retry-After, when it sent one; else the cadence.
                var nextDelayMs = addDeviceRetryMs
                val retryNow = try {
                    val p = api.startSix(contact, label, deviceClassProvider())
                    addDevicePickup = p.sessionPickup
                    updateAddDevice { it.copy(availability = AddDeviceAvailability.AVAILABLE) }
                    applyProgress(p, serverPhase(p, previous = AddDevicePhase.SENDING))
                    PlatformLogger.i(TAG, "[ORDER] add_device_requested state=${p.state}")
                    if (_state.value.addDevice.phase == AddDevicePhase.REQUESTED) startAddDevicePolling()
                    false
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: ai.ciris.mobile.shared.api.NodeRefusal) {
                    val unreachable = e.reasonId == ADD_DEVICE_UNREACHABLE || e.reasonId == ADD_DEVICE_OWNER_ROUTE_PENDING
                    if (e.reasonId == ADD_DEVICE_JOIN_IN_FLIGHT) {
                        // 0.6: one join is already live (an earlier send we heard nothing
                        // back from). Not a refusal of THIS request: read where it stands.
                        PlatformLogger.i(TAG, "[addDevice] a join is already live — reading where it stands")
                        becomeUnsure()
                        false
                    } else if (unreachable && waited < addDeviceRetryWindowMs) {
                        if (!announced) PlatformLogger.i(TAG, "[addDevice] ${e.reasonId} — re-sending (Retry-After ${e.retryAfterSeconds ?: "-"}s, else every ${addDeviceRetryMs}ms) for up to ${addDeviceRetryWindowMs}ms")
                        announced = true
                        e.retryAfterSeconds?.let { nextDelayMs = (it * 1_000L).coerceIn(0L, addDeviceRetryAfterCapMs) }
                        updateAddDevice {
                            it.copy(
                                phase = AddDevicePhase.RETRYING,
                                refusalReasonId = e.reasonId, refusalStatus = e.statusCode, detail = e.detail,
                                availability = AddDeviceAvailability.AVAILABLE,
                            )
                        }
                        true
                    } else {
                        PlatformLogger.w(TAG, "[addDevice] request refused reason_id=${e.reasonId ?: "<none>"} status=${e.statusCode}" +
                            if (unreachable) " (still unreachable after ${waited}ms)" else "")
                        updateAddDevice {
                            it.copy(
                                phase = AddDevicePhase.REFUSED,
                                refusalReasonId = e.reasonId,
                                refusalStatus = e.statusCode,
                                detail = e.detail,
                            )
                        }
                        false
                    }
                } catch (e: Exception) {
                    // NO ANSWER (a timeout, a dropped connection, an unreadable body): the
                    // POST may have reached the node and the other device may already show
                    // the code. That is not a refusal. It is "not known", and the read of
                    // where the request stands decides what is drawn (CSD-093, CIRISServer
                    // add_device join_in_flight). Never re-sent: a second POST over a live
                    // join is refused, and on 0.5 a second request is a second set of keys.
                    PlatformLogger.w(TAG, "[addDevice] request got no answer (${e::class.simpleName}) — reading where it stands")
                    becomeUnsure()
                    false
                }
                if (!retryNow) break
                delay(nextDelayMs)
                waited += nextDelayMs
                if (_state.value.addDevice.phase != AddDevicePhase.RETRYING) break
            }
        }
    }

    /** The node's edition for the minor-steward and traces paths (not the add-device path, which is 0.6 only). Unreadable is UNKNOWN. */
    private suspend fun addDeviceEdition(): ai.ciris.mobile.shared.models.capability.NodeEdition =
        try {
            nodeEditionProvider?.invoke() ?: ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN
        }

    /** A send got no answer: not known whether it reached the node. The poll re-reads and its answer decides. */
    private fun becomeUnsure() {
        updateAddDevice {
            it.copy(phase = AddDevicePhase.UNSURE, refusalReasonId = null, refusalStatus = null, detail = null)
        }
        startAddDevicePolling()
    }

    /**
     * Poll `GET /v1/setup/add-device` until the request leaves `requested`.
     * Awaited and sequential: one call at a time, never overlapping, and a
     * call that fails is retried on the next tick (the node is first-run and
     * may be busy). Stops on any other state.
     */
    private fun startAddDevicePolling() {
        if (addDevicePollJob?.isActive == true) return
        val api = addDeviceApi() ?: return
        addDevicePollJob = viewModelScope.launch {
            while (isActive && _state.value.addDevice.phase.let { it == AddDevicePhase.REQUESTED || it == AddDevicePhase.UNSURE }) {
                delay(addDevicePollMs)
                val p = try {
                    api.status()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    PlatformLogger.w(TAG, "[addDevice] status poll failed (retrying): ${e.message}")
                    continue
                }
                val phase = serverPhase(p, previous = _state.value.addDevice.phase)
                applyProgress(p, phase)
                if (phase != AddDevicePhase.REQUESTED) {
                    PlatformLogger.i(TAG, "[ORDER] add_device_answered state=${p.state} owner=${if (p.person != null) "named" else "<none>"}")
                }
            }
        }
    }

    private fun applyProgress(p: ai.ciris.mobile.shared.models.federation.AddDeviceProgress, phase: AddDevicePhase) {
        updateAddDevice {
            it.copy(
                phase = phase,
                serverState = p.state,
                matchCode = p.digits ?: it.matchCode,
                matchWords = p.words ?: it.matchWords,
                // The progress names the person from the first answer: shown, never asked for.
                ownerKeyId = p.person ?: it.ownerKeyId,
                detail = p.detail ?: p.error,
                refusalReasonId = p.reasonId,
                refusalStatus = null,
                nodeOwner = p.nodeOwner ?: it.nodeOwner,
                nodeOwnerReasonId = p.nodeOwnerReasonId ?: it.nodeOwnerReasonId,
                session = p.session ?: it.session,
            )
        }
    }

    /**
     * The server's state string, as a phase. `idle` for a request this wizard
     * had already sent is [AddDevicePhase.INTERRUPTED]: the node restarted
     * before the other device answered, and only a verified approval survives
     * a restart (CIRISServer `FSD/ADD_DEVICE.md` §4.2). An unknown string is a
     * failure, never a silent `requested`.
     *
     * `failed` with `detail: "Unknown"` is the OLDER-NODE fallback (v0.5.231):
     * the other device no longer held the request, which `fix/client-copy-0.5.232`
     * (`b3e05e27`) answers as `expired` with its own detail. Both read as
     * [AddDevicePhase.EXPIRED], so the person sees one sentence for one fact.
     */
    private fun serverPhase(p: ai.ciris.mobile.shared.models.federation.AddDeviceProgress, previous: AddDevicePhase): AddDevicePhase = when (p.state) {
        // The join is live until it is seated or ends. `seating` is the other device's person having confirmed.
        "dialling", "waiting_for_owner", "seating" -> AddDevicePhase.REQUESTED
        "seated" -> AddDevicePhase.APPLIED
        // After this device's own cancel: resting, not a failure.
        "cancelled" -> AddDevicePhase.IDLE
        "denied" -> AddDevicePhase.DENIED
        "expired" -> AddDevicePhase.EXPIRED
        "failed" -> AddDevicePhase.FAILED
        "idle" -> if (previous == AddDevicePhase.REQUESTED || previous == AddDevicePhase.SENDING || previous == AddDevicePhase.UNSURE) {
            AddDevicePhase.INTERRUPTED
        } else {
            AddDevicePhase.IDLE
        }
        else -> AddDevicePhase.FAILED
    }

    /**
     * **The end of first run on the add-device path**: apply the held approval
     * (`POST /v1/setup/add-device/complete`), THEN collect this device's owner
     * session (`POST /v1/setup/claimed-session {claim_pin}`), THEN the node's
     * own options with that session. Reached through [claimLocalNodeOwnership],
     * so the agent build's order holds by construction: this settles before
     * [completeSetup] runs the agent's setup-complete (which reloads the
     * runtime and would kill the session these calls ride).
     *
     *  * 409 `add_device.not_approved`: not an error. [NodeOwnershipClaimState.awaitingApproval]
     *    holds COMPLETE on "waiting for your other device", polling continues,
     *    and the screen finishes once the approval arrives.
     *  * 502 `add_device.apply_failed`: a recoverable failure by id (the held
     *    approval stays on the node, so Retry re-applies it).
     *  * already `applied` (a retry after the session step failed): `complete`
     *    is skipped, because the node has cleared what it held and would
     *    answer `not_approved`.
     */
    /** COMPLETE waits on the other device; the poll carries on and the screen finishes on the answer. */
    private fun holdForOtherDevice() {
        _state.value = _state.value.copy(
            ownershipClaim = _state.value.ownershipClaim.copy(
                inProgress = false, claimed = false, awaitingApproval = true,
            )
        )
    }

    private fun completeAddDevice(claimPinProvider: suspend () -> String?) {
        val api = addDeviceApi()
        if (api == null) {
            _state.value = _state.value.copy(
                ownershipClaim = _state.value.ownershipClaim.copy(
                    inProgress = false,
                    error = "Local node unavailable: API client does not support it",
                )
            )
            return
        }
        ownerSessionKept = false
        _state.value = _state.value.copy(
            ownershipClaim = _state.value.ownershipClaim.copy(
                inProgress = true, error = null, errorReasonId = null, awaitingApproval = false,
                // A new attempt starts every step's outcome over, as the self-claim does.
                mint = StepOutcome(), age = StepOutcome(), announce = StepOutcome(), trace = StepOutcome(), capture = StepOutcome(), analysis = StepOutcome(), anchor = StepOutcome(), anchorTemplate = null, anchorDigest = null, mintHeldKeyId = null, mintHeldAlias = null, ageRecordedBand = null,
                setupComplete = SetupCompleteOutcome(),
            )
        )
        claimJob = viewModelScope.launch {
            // THE REQUEST GOES OUT HERE, AT THE LAST STEP (CSD-093 send-too-early): the
            // YOU step only asked for the name and the fedID. Sending there showed the
            // owner a code before consent and the AI step had been answered. Nothing is
            // sent for a request already in flight or answered; a request that is not
            // answered yet holds COMPLETE on "waiting for your other device".
            when (_state.value.addDevice.phase) {
                AddDevicePhase.IDLE, AddDevicePhase.INTERRUPTED, AddDevicePhase.REFUSED, AddDevicePhase.FAILED,
                AddDevicePhase.EXPIRED, AddDevicePhase.DENIED -> {
                    if (_state.value.addDevice.contact.isNotBlank()) {
                        PlatformLogger.i(TAG, "[ORDER] add_device_send at the final step")
                        sendAddDeviceRequest()
                    }
                    holdForOtherDevice()
                    return@launch
                }
                AddDevicePhase.SENDING, AddDevicePhase.RETRYING, AddDevicePhase.UNSURE -> {
                    holdForOtherDevice()
                    return@launch
                }
                // The join is live: dialling, waiting for the other device's person, or seating. There is
                // nothing to apply on 0.6 (no `complete`): wait, and finish when it reads `seated`.
                AddDevicePhase.REQUESTED, AddDevicePhase.APPROVED -> {
                    holdForOtherDevice()
                    return@launch
                }
                else -> Unit
            }

            // `seated`: this device is the person's. Collect the owner session the join earned, once, with the
            // pickup the start answered with (memory only, never logged), while the node says `waiting`.
            var ownerLoginOk = false
            var role: String? = null
            val ad = _state.value.addDevice
            val pickup = addDevicePickup
            if (ad.session == "waiting" && pickup != null) {
                _claimedSession.value = ClaimedSessionState.Collecting
                try {
                    val grant = api.collectAddDeviceSession(pickup)
                    addDevicePickup = null
                    apiClient.setAccessToken(grant.accessToken)
                    ownerLoginOk = true
                    role = grant.role
                    _claimedSession.value = ClaimedSessionState.Collected(grant.role)
                    collectedGrant = grant
                    PlatformLogger.i(TAG, "[ORDER] add_device_session collected (role=${grant.role})")
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: ai.ciris.mobile.shared.api.NodeRefusal) {
                    PlatformLogger.w(TAG, "[ORDER] add_device_session refused reason_id=${e.reasonId ?: "<none>"} status=${e.statusCode}")
                    _claimedSession.value = ClaimedSessionState.Refused(e.reasonId, e.detail, e.statusCode)
                } catch (e: Exception) {
                    PlatformLogger.w(TAG, "[ORDER] add_device_session failed: ${e::class.simpleName}")
                    _claimedSession.value = ClaimedSessionState.Failed(e.message ?: e::class.simpleName)
                }
            } else {
                // `unavailable`, a node left with another owner, or a pickup this run no longer holds (the app
                // restarted, or the one collect was used): seated and not signed in. The person's own key signs in.
                PlatformLogger.i(TAG, "[ORDER] add_device_session not collected (session=${ad.session ?: "<none>"} nodeOwner=${ad.nodeOwner ?: "<none>"})")
                _claimedSession.value = ClaimedSessionState.NoPin
            }
            _state.value = _state.value.copy(
                ownershipClaim = _state.value.ownershipClaim.copy(
                    claimed = true, role = role, inProgress = true, awaitingApproval = false,
                    error = null, errorReasonId = null,
                )
            )
            ownerSessionKept = ownerLoginOk
            (apiClient as? CIRISApiClient)?.let { applyNodeOptionsAfterClaim(it, if (ownerLoginOk) "owner" else "none", ownerLoginOk) }
            // Seated and not signed in is SAID, in words that never tell the person to set the device up
            // again (that would start a second join): the node is not theirs yet, or they sign in with their key.
            val notTheirs = ad.nodeOwner == "owned_by_another" || ad.nodeOwner == "refused" || ad.session == "unavailable"
            val noWayIn = !ownerLoginOk
            val noWayInId = if (notTheirs) "mobile.add_device_session_unavailable" else "mobile.add_device_sign_in_with_key"
            _state.value = _state.value.copy(
                ownershipClaim = _state.value.ownershipClaim.copy(
                    inProgress = false,
                    error = if (noWayIn) ai.ciris.mobile.shared.localization.LocalizationHelper.getString(noWayInId) else null,
                    errorReasonId = if (noWayIn) noWayInId else null,
                    errorRecoverable = false,
                )
            )
            PlatformLogger.i(TAG, "[ORDER] claim_settled claimed=true path=add_device login=$ownerLoginOk — safe to complete")
        }
    }

    /** The one-time pickup of this device's owner session: in memory only, never saved, logged or put in state. */
    private var addDevicePickup: String? = null

    /**
     * **The agent build's final step: CLAIM, then COMPLETE** — under the
     * one-press guard (CIRISClient#69). Moved here from the screen so the order
     * is one function a test can drive.
     *
     * The claim needs a live :4243 session, and the agent's setup-complete
     * ([submit]) reloads the runtime, which kills it. So the claim settles
     * first: on the new-ID path the self-claim and its owner steps, on the
     * add-device path `add-device/complete` → `claimed-session` → the node's
     * options. Only then does [submit] run. A claim that did not happen is not a
     * success (CIRISClient#68): COMPLETE holds for the person's choice, and on
     * the add-device path "not approved yet" holds there too.
     */
    fun finishAgentSetup(
        claimPinProvider: suspend () -> String?,
        nodeCodeProvider: suspend () -> String? = { null },
        submit: suspend (CompleteSetupRequest) -> SetupCompletionResult,
    ): Boolean {
        if (!beginFinalStep()) return false
        viewModelScope.launch {
            try {
                claimThenComplete(claimPinProvider, nodeCodeProvider, submit)
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[ORDER] claim/complete failed: ${e.message}")
            } finally {
                endFinalStep()
            }
        }
        return true
    }

    /**
     * Add-device path: try the end of first run again — after "not approved
     * yet" once the approval arrives, or after a recoverable failure. With an
     * agent, a claim that lands now finishes setup ([submit]); without one,
     * COMPLETE finishes by itself once the claim settles.
     */
    fun retryAddDeviceFinish(
        claimPinProvider: suspend () -> String?,
        submit: suspend (CompleteSetupRequest) -> SetupCompletionResult,
    ): Boolean {
        if (!beginFinalStep()) return false
        viewModelScope.launch {
            try {
                claimThenComplete(claimPinProvider, { null }, submit, completeWithoutAgent = false)
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[ORDER] add-device retry failed: ${e.message}")
            } finally {
                endFinalStep()
            }
        }
        return true
    }

    private suspend fun claimThenComplete(
        claimPinProvider: suspend () -> String?,
        nodeCodeProvider: suspend () -> String?,
        submit: suspend (CompleteSetupRequest) -> SetupCompletionResult,
        completeWithoutAgent: Boolean = true,
    ) {
        claimLocalNodeOwnership(claimPinProvider = claimPinProvider, nodeCodeProvider = nodeCodeProvider)
        // Await the claim SETTLING (E9): inProgress stays true through every
        // post-claim step, so completeSetup's restart cannot race them. A timeout
        // is a FAILED claim (awaitClaimSettled ended it): it holds on COMPLETE
        // below and never goes on to completeSetup with no claim made.
        awaitClaimSettled()
        val claim = _state.value.ownershipClaim
        // A seat that landed whose owner-session pickup timed out HAS settled (seated, not signed in, with the
        // reason stated: CSD-093 §2.2): the wizard is not stranded, and the agent's completion is its own outcome.
        if (!claim.claimed && (claim.error != null || claim.awaitingApproval)) {
            PlatformLogger.i(TAG, "[ORDER] claim not made (awaiting=${claim.awaitingApproval}) — holding on COMPLETE")
            if (_state.value.currentStep != SetupStep.COMPLETE) nextStep()
            return
        }
        PlatformLogger.i(TAG, "[ORDER] settle_await released claimed=${claim.claimed} — advancing then completing")
        if (_state.value.currentStep != SetupStep.COMPLETE) nextStep()
        if (!hasAgent && !completeWithoutAgent) return
        PlatformLogger.i(TAG, "[ORDER] complete_setup begin (post-settle)")
        val result = runSetupComplete(submit)
        PlatformLogger.i(TAG, "completeSetup returned: success=${result.success}, status=${result.status}")
    }

    // ========== Second device: collect the session the approval left here ==========

    /**
     * The owner session the add-device path collected, waiting for the host to
     * take it at setup's exit. Not in [state]: it is a credential, and
     * [SetupFormState] is serializable and logged.
     */
    private var collectedGrant: ai.ciris.mobile.shared.models.federation.ClaimedSessionGrant? = null

    /**
     * **The setup → app session hand-off for the add-device path** (Codex,
     * PR #189). The grant `claimed-session` answered was applied to the API
     * client only, so the app's own session (its `currentAccessToken` and
     * the persisted token) never had it; and with no local account on a node
     * without an agent, the host's password fallback had nothing to sign in
     * with. A paired device landed on Login holding a session it had just
     * collected. The host takes it here, once, and persists it the way every
     * other sign-in is persisted. Null when nothing was collected.
     */
    fun takeCollectedSession(): ai.ciris.mobile.shared.models.federation.ClaimedSessionGrant? =
        collectedGrant.also { collectedGrant = null }

    /** The claim PIN, read before `complete`. Never logged. */
    private var heldClaimPin: String? = null

    private val _claimedSession = MutableStateFlow<ClaimedSessionState>(ClaimedSessionState.Idle)

    /** CSD-093's last step, once the other device has approved this one. */
    val claimedSession: StateFlow<ClaimedSessionState> = _claimedSession.asStateFlow()

    /**
     * **Collect this device's owner session after ANOTHER device approved it**
     * — `POST /v1/setup/claimed-session` (CIRISServer 0.5.218, #678; CSD-093).
     *
     * Called by the approval-code branch when `GET /v1/setup/status` reports
     * the node claimed. Since 0.5.218 the claim the approving device delivered
     * does not hand that device this one's session: the node keeps it for this
     * wizard, and the PIN the wizard showed collects it, once, within 15
     * minutes. On success the session is applied to the client exactly as the
     * self-claim applies the session its claim minted ([claimLocalNodeOwnership]),
     * and [onSession] lets the host persist it the way a sign-in is persisted.
     *
     * A bare 404 is a node older than 0.5.218 ([ClaimedSessionState.NodeTooOld]):
     * the card keeps its old ending, "Approved. Sign in to finish." The PIN is
     * never logged.
     */
    fun collectClaimedSession(
        claimPinProvider: suspend () -> String?,
        collector: ClaimedSessionCollector? = null,
        onSession: suspend (ai.ciris.mobile.shared.models.federation.ClaimedSessionGrant) -> Unit = {},
    ) {
        if (_claimedSession.value == ClaimedSessionState.Collecting) return
        val collect = collector
            ?: (apiClient as? CIRISApiClient)?.let { c -> ClaimedSessionCollector { pin -> c.collectClaimedSession(pin) } }
        if (collect == null) {
            _claimedSession.value = ClaimedSessionState.Failed("Local node unavailable: API client does not support it")
            return
        }
        _claimedSession.value = ClaimedSessionState.Collecting
        viewModelScope.launch {
            val pin = try {
                claimPinProvider()?.trim()
            } catch (e: Exception) {
                null
            }
            if (pin.isNullOrEmpty()) {
                PlatformLogger.w(TAG, "[claimedSession] no claim PIN on this device; nothing to collect with")
                _claimedSession.value = ClaimedSessionState.NoPin
                return@launch
            }
            _claimedSession.value = try {
                val grant = collect.collect(pin)
                apiClient.setAccessToken(grant.accessToken)
                onSession(grant)
                PlatformLogger.i(TAG, "[claimedSession] collected the owner session (role=${grant.role})")
                ClaimedSessionState.Collected(grant.role)
            } catch (e: ai.ciris.mobile.shared.api.NodeRefusal) {
                if (e.statusCode == 404 && e.reasonId == null) {
                    PlatformLogger.i(TAG, "[claimedSession] node predates /v1/setup/claimed-session (bare 404)")
                    ClaimedSessionState.NodeTooOld
                } else {
                    PlatformLogger.w(TAG, "[claimedSession] refused reason_id=${e.reasonId ?: "<none>"} status=${e.statusCode}")
                    ClaimedSessionState.Refused(e.reasonId, e.detail, e.statusCode)
                }
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[claimedSession] failed: ${e.message}")
                ClaimedSessionState.Failed(e.message ?: e::class.simpleName)
            }
        }
    }

    // ========== Look before you import (CIRISServer#404) ==========

    /**
     * NODE VENDOR DRIFT #12 (restored after the 2.9.28 re-vendor dropped it):
     * **look before you import** — ask the node what is in `dir` and hold the
     * answer, WITHOUT importing anything.
     *
     * The wizard used to import the instant a folder was picked, so the operator
     * found out whether the folder held their identity by watching the import
     * either work or fail. Both outcomes are irreversible-feeling in the middle
     * of first-run setup, and one of them replaces this device's identity.
     */
    fun inspectKeysetDir(dir: String) {
        val client = apiClient as? CIRISApiClient ?: return
        val src = dir.trim()
        if (src.isBlank()) return
        _state.value = _state.value.copy(
            federationIdentity = _state.value.federationIdentity.copy(
                inspectDir = src,
                inspecting = true,
                inspection = null,
                inspectUnavailable = false,
                error = null,
            )
        )
        viewModelScope.launch {
            val verdict = client.inspectKeysetFolder(dir = src)
            _state.value = _state.value.copy(
                federationIdentity = _state.value.federationIdentity.copy(
                    inspecting = false,
                    inspection = verdict,
                    // A null verdict means the NODE could not be asked — not that
                    // the folder is empty. Kept as its own flag so the screen can
                    // say which happened.
                    inspectUnavailable = verdict == null,
                )
            )
            PlatformLogger.i(
                TAG,
                "inspectKeysetDir($src): " +
                    (verdict?.let { "importable=${it.importable} alias=${it.alias}" }
                        ?: "node unavailable"),
            )
        }
    }

    /** Drop a pending inspection (the operator backed out of the folder). */
    fun clearKeysetInspection() {
        _state.value = _state.value.copy(
            federationIdentity = _state.value.federationIdentity.copy(
                inspectDir = null,
                inspecting = false,
                inspection = null,
                inspectUnavailable = false,
            )
        )
    }

    // ========== Accord Metrics Opt-In ==========

    /**
     * Set accord metrics consent for AI alignment research.
     * When enabled, anonymous metrics (reasoning scores, decision patterns,
     * LLM provider/API base URL) are shared with CIRIS L3C.
     * No message content or PII is ever sent.
     */
    fun setAccordMetricsConsent(consent: Boolean, answered: Boolean = true) {
        // `answered = false` is for clearing consent as a CONSEQUENCE (announce
        // turned off, so traces cannot federate) — the question on screen 2 is
        // still open, because the person has not answered it.
        _state.value = _state.value.copy(
            accordMetricsConsent = consent,
            traceConsentAnswered = _state.value.traceConsentAnswered || answered,
            // The question only renders inside the loaded disclosure.
            consentDisclosureShown = _state.value.consentDisclosureShown || answered,
        )
    }

    /**
     * The node's consent disclosure carries no `replication` grant, so there is
     * no send-traces question to ask. Nothing is sent — no grant exists to
     * author — and screen 2 may be left; the step states why instead of
     * holding a disabled Next with nothing on screen (CSD-082 §2 `empty`).
     */
    /** Screen 2's disclosure is on screen, so its stated costs are too. */
    fun noteConsentDisclosureShown() {
        _state.value = _state.value.copy(consentDisclosureShown = true)
    }

    fun noteTraceQuestionAbsent() {
        PlatformLogger.w(TAG, "[consent] disclosure carries no replication grant — no trace question, nothing sent")
        _state.value = _state.value.copy(
            traceQuestionOffered = false,
            accordMetricsConsent = false,
            // Known only from a disclosure that loaded.
            consentDisclosureShown = true,
        )
    }

    /**
     * Set the CC#46 "be scored" grant — whether shipped traces may be ANALYZED.
     *
     * A SEPARATE consent from sending them, on the opposite edge. The substrate
     * marks it `required: false` and publishes what declining costs, so this is
     * the owner's answer arriving; it used to be a hardcoded `true`.
     */
    fun setTraceAnalyze(analyze: Boolean) {
        _state.value = _state.value.copy(traceAnalyze = analyze)
    }

    /**
     * Choose to run with NO LLM. Selecting a provider clears the choice, so the
     * two cannot both be true.
     */
    fun setRunWithoutAi(runWithout: Boolean) {
        _state.value = _state.value.copy(runWithoutAi = runWithout)
    }

    // ========== Public API Services (Navigation & Weather) ==========

    /**
     * Set the email address for public API services (Navigation & Weather).
     * This email is included in User-Agent headers as required by
     * OpenStreetMap Nominatim and NOAA weather.gov usage policies.
     */
    fun setPublicApiEmail(email: String) {
        _state.value = _state.value.copy(publicApiEmail = email)
    }

    /**
     * Enable or disable public API services (Navigation & Weather).
     * When enabled, navigation:geocode can resolve location names to coordinates
     * for use with weather tools.
     */
    fun setPublicApiServicesEnabled(enabled: Boolean) {
        _state.value = _state.value.copy(publicApiServicesEnabled = enabled)
    }

    // ========== Template Selection (V1.9.7) ==========

    /**
     * Load available templates from the setup API.
     * Called when the AI step composes (SetupScreen.OptionalFeaturesSection) — there is no separate optional-features step any more.
     */
    suspend fun loadAvailableTemplates(
        fetchFunc: suspend () -> List<AgentTemplateInfo>
    ) {
        _state.value = _state.value.copy(templatesLoading = true, templatesError = false)
        try {
            val templates = fetchFunc()
            _state.value = _state.value.copy(
                availableTemplates = templates,
                templatesLoading = false
            )
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "loadAvailableTemplates failed: ${e.message}")
            _state.value = _state.value.copy(templatesLoading = false, templatesError = true)
        }
    }

    /**
     * Set the selected template ID.
     */
    fun setSelectedTemplate(templateId: String) {
        _state.value = _state.value.copy(selectedTemplateId = templateId)
    }

    /**
     * Toggle advanced settings visibility.
     */
    fun setShowAdvancedSettings(show: Boolean) {
        _state.value = _state.value.copy(showAdvancedSettings = show)
    }

    /**
     * Get selected template name for display. Without a readable list the
     * agent's `default` template is still Ally, and any other id is shown as is.
     */
    fun getSelectedTemplateName(): String {
        val templates = _state.value.availableTemplates
        val selectedId = _state.value.selectedTemplateId
        return templates.find { it.id == selectedId }?.name
            ?: if (selectedId == DEFAULT_TEMPLATE_ID) "Ally" else selectedId
    }

    // ========== Adapter Configuration ==========

    /**
     * Load available adapters from the setup API.
     * Called when the AI step composes (SetupScreen.OptionalFeaturesSection) — there is no separate optional-features step any more.
     *
     * Adapters with enabled_by_default=true are automatically selected.
     * This includes ciris_hosted_tools when user has CIRIS AI services.
     */
    suspend fun loadAvailableAdapters(
        fetchFunc: suspend () -> List<ai.ciris.mobile.shared.models.CommunicationAdapter>
    ) {
        _state.value = _state.value.copy(adaptersLoading = true, adaptersError = false)
        try {
            val adapters = fetchFunc()

            // Auto-select adapters that have enabled_by_default=true
            // This includes ciris_hosted_tools for CIRIS AI services users
            val autoEnabled = adapters
                .filter { it.enabled_by_default }
                .map { it.id }
                .toSet()

            // Reconcile with the list this load replaces: what it no longer
            // offers (a service-only adapter after CIRIS Proxy -> BYOK, say)
            // leaves the selection, or buildSetupRequest() would submit an
            // adapter the wizard is not showing. What is still offered keeps
            // the person's choice; api is always in the set.
            val withdrawn = _state.value.availableAdapters.map { it.id }.toSet() - adapters.map { it.id }.toSet()
            val newEnabled = (_state.value.enabledAdapterIds - withdrawn) + autoEnabled + "api"

            _state.value = _state.value.copy(
                availableAdapters = adapters,
                enabledAdapterIds = newEnabled,
                adaptersLoading = false
            )
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "loadAvailableAdapters failed: ${e.message}")
            _state.value = _state.value.copy(adaptersLoading = false, adaptersError = true)
        }
    }

    // ========== Tool Disclosure (#941) ==========
    //
    // Wide tool access is intended. None of this restricts, gates, or defaults
    // anything off -- it exists so the operator accepting the enabled-by-default
    // optional features is told what those choices actually grant, including the
    // always-on tools that no choice controls.

    /**
     * Load the generated tool disclosure from the setup API.
     * Called when the AI step composes (SetupScreen.OptionalFeaturesSection) — there is no separate optional-features step any more.
     *
     * A failure leaves [SetupFormState.toolDisclosure] null, which the UI renders
     * as "could not be listed" -- never as "grants nothing".
     */
    suspend fun loadToolDisclosure(
        fetchFunc: suspend () -> ai.ciris.mobile.shared.models.ToolDisclosureReport
    ) {
        _state.value = _state.value.copy(toolDisclosureLoading = true, toolDisclosureError = false)
        try {
            val disclosure = fetchFunc()
            _state.value = _state.value.copy(
                toolDisclosure = disclosure,
                toolDisclosureLoading = false
            )
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "loadToolDisclosure failed: ${e.message}")
            _state.value = _state.value.copy(
                toolDisclosure = null,
                toolDisclosureLoading = false,
                toolDisclosureError = true
            )
        }
    }

    /**
     * Expand or collapse one group's tool list. Purely presentational -- expanding
     * a disclosure never changes which adapters are enabled.
     */
    fun toggleToolDisclosureExpanded(groupId: String) {
        val current = _state.value.expandedToolDisclosureIds
        _state.value = _state.value.copy(
            expandedToolDisclosureIds =
                if (groupId in current) current - groupId else current + groupId
        )
    }

    /** Whether [groupId]'s tool list is currently expanded. */
    fun isToolDisclosureExpanded(groupId: String): Boolean =
        groupId in _state.value.expandedToolDisclosureIds

    /**
     * Disclosure for [adapterId], or null when the server listed none.
     *
     * Null means "not disclosed", not "grants nothing" -- callers must render
     * that difference.
     */
    fun toolDisclosureFor(adapterId: String): ai.ciris.mobile.shared.models.AdapterToolDisclosure? =
        _state.value.toolDisclosure?.adapters?.firstOrNull { it.adapter_id == adapterId }

    /**
     * Tool groups that are registered regardless of every wizard choice and
     * therefore cannot be declined.
     */
    fun alwaysOnToolDisclosures(): List<ai.ciris.mobile.shared.models.AdapterToolDisclosure> =
        _state.value.toolDisclosure?.always_on ?: emptyList()

    /**
     * Toggle an adapter's enabled state.
     * Note: "api" adapter cannot be disabled.
     */
    fun toggleAdapter(adapterId: String, enabled: Boolean) {
        if (adapterId == "api") return // API adapter is always enabled

        val currentEnabled = _state.value.enabledAdapterIds.toMutableSet()
        if (enabled) {
            currentEnabled.add(adapterId)
        } else {
            currentEnabled.remove(adapterId)
        }
        _state.value = _state.value.copy(enabledAdapterIds = currentEnabled)
    }

    /**
     * Check if an adapter is enabled.
     */
    fun isAdapterEnabled(adapterId: String): Boolean {
        return _state.value.enabledAdapterIds.contains(adapterId)
    }

    // ========== Adapter Wizard (for adapters requiring configuration) ==========

    /**
     * Interface for adapter wizard API calls.
     * SetupScreen provides the implementation using apiClient.
     */
    interface AdapterWizardApi {
        suspend fun getLoadableAdapters(): LoadableAdaptersData
        suspend fun startAdapterConfiguration(adapterType: String): ConfigSessionData
        suspend fun executeConfigurationStep(sessionId: String, stepData: Map<String, String>): ConfigStepResultData
        suspend fun getConfigurationSessionStatus(sessionId: String): ConfigSessionData
        suspend fun completeAdapterConfiguration(sessionId: String): ConfigCompleteData
    }

    // Stored API instance for wizard operations
    private var wizardApi: AdapterWizardApi? = null

    /**
     * Set the API instance for wizard operations.
     * Call this before starting the wizard.
     */
    fun setWizardApi(api: AdapterWizardApi) {
        wizardApi = api
    }

    /**
     * Start the adapter wizard for a specific adapter type.
     * Called when user enables an adapter that requires configuration.
     */
    fun startAdapterWizard(adapterType: String) {
        val api = wizardApi
        if (api == null) {
            PlatformLogger.e(TAG, "startAdapterWizard: No API instance set")
            _state.value = _state.value.copy(
                adapterWizardError = "Configuration not available"
            )
            return
        }

        PlatformLogger.i(TAG, "startAdapterWizard: Starting wizard for adapter type: $adapterType")
        viewModelScope.launch {
            _state.value = _state.value.copy(
                showAdapterWizard = true,
                adapterWizardType = adapterType,
                adapterWizardLoading = true,
                adapterWizardError = null,
                adapterDiscoveredItems = emptyList(),
                adapterDiscoveryExecuted = false,
                adapterSelectOptions = emptyList()
            )
            try {
                val session = api.startAdapterConfiguration(adapterType)
                _state.value = _state.value.copy(
                    adapterWizardSession = session,
                    adapterWizardLoading = false
                )
                // Auto-execute discovery step if first step is discovery type
                if (session.currentStep?.stepType == "discovery") {
                    PlatformLogger.i(TAG, "First step is discovery, auto-executing...")
                    executeAdapterDiscoveryStepInternal(session)
                }
                // Auto-fetch options for select steps
                if (session.currentStep?.stepType == "select") {
                    PlatformLogger.i(TAG, "First step is select, auto-fetching options...")
                    fetchAdapterSelectOptionsInternal(session)
                }
            } catch (e: Exception) {
                PlatformLogger.e(TAG, "startAdapterWizard: Failed - ${e.message}")
                _state.value = _state.value.copy(
                    adapterWizardError = "Failed to start wizard: ${e.message}",
                    adapterWizardLoading = false
                )
            }
        }
    }

    /**
     * Execute the discovery step for an adapter wizard.
     */
    fun executeAdapterDiscoveryStep() {
        val session = _state.value.adapterWizardSession ?: return
        val api = wizardApi ?: return
        PlatformLogger.i(TAG, "executeAdapterDiscoveryStep: Executing discovery for session: ${session.sessionId}")
        viewModelScope.launch {
            _state.value = _state.value.copy(
                adapterWizardLoading = true,
                adapterWizardError = null
            )
            try {
                executeAdapterDiscoveryStepInternal(session)
            } catch (e: Exception) {
                PlatformLogger.e(TAG, "executeAdapterDiscoveryStep: Failed - ${e.message}")
                _state.value = _state.value.copy(
                    adapterWizardError = "Discovery failed: ${e.message}",
                    adapterWizardLoading = false
                )
            }
        }
    }

    private suspend fun executeAdapterDiscoveryStepInternal(session: ConfigSessionData) {
        val api = wizardApi ?: return
        val result = api.executeConfigurationStep(session.sessionId, emptyMap())
        _state.value = _state.value.copy(
            adapterDiscoveryExecuted = true,
            adapterDiscoveredItems = result.discoveredItems,
            adapterWizardLoading = false
        )
        if (result.nextStepIndex != null) {
            _state.value = _state.value.copy(
                adapterWizardSession = session.copy(currentStepIndex = result.nextStepIndex)
            )
        }
    }

    private suspend fun fetchAdapterSelectOptionsInternal(session: ConfigSessionData) {
        val api = wizardApi ?: return
        try {
            val result = api.executeConfigurationStep(session.sessionId, emptyMap())
            if (result.selectOptions.isNotEmpty()) {
                PlatformLogger.i(TAG, "Fetched ${result.selectOptions.size} select options")
                _state.value = _state.value.copy(adapterSelectOptions = result.selectOptions)
            }
        } catch (e: Exception) {
            PlatformLogger.e(TAG, "fetchAdapterSelectOptionsInternal: Failed - ${e.message}")
        }
    }

    /**
     * Select a discovered item in the wizard.
     */
    fun selectAdapterDiscoveredItem(item: DiscoveredItemData) {
        val session = _state.value.adapterWizardSession ?: return
        val api = wizardApi ?: return
        PlatformLogger.i(TAG, "selectAdapterDiscoveredItem: Selected ${item.label}")
        viewModelScope.launch {
            _state.value = _state.value.copy(adapterWizardLoading = true)
            try {
                val stepData = mapOf(
                    "selected_url" to item.value,
                    "selected_id" to item.id
                )
                val result = api.executeConfigurationStep(session.sessionId, stepData)
                handleAdapterWizardStepResult(session, result)
            } catch (e: Exception) {
                PlatformLogger.e(TAG, "selectAdapterDiscoveredItem: Failed - ${e.message}")
                _state.value = _state.value.copy(
                    adapterWizardError = "Failed to select item: ${e.message}",
                    adapterWizardLoading = false
                )
            }
        }
    }

    /**
     * Submit a manual URL in the discovery step.
     */
    fun submitAdapterManualUrl(url: String) {
        val session = _state.value.adapterWizardSession ?: return
        val api = wizardApi ?: return
        PlatformLogger.i(TAG, "submitAdapterManualUrl: Submitting URL: $url")
        viewModelScope.launch {
            _state.value = _state.value.copy(adapterWizardLoading = true)
            try {
                val stepData = mapOf("manual_url" to url)
                val result = api.executeConfigurationStep(session.sessionId, stepData)
                handleAdapterWizardStepResult(session, result)
            } catch (e: Exception) {
                PlatformLogger.e(TAG, "submitAdapterManualUrl: Failed - ${e.message}")
                _state.value = _state.value.copy(
                    adapterWizardError = "Failed to submit URL: ${e.message}",
                    adapterWizardLoading = false
                )
            }
        }
    }

    /**
     * Submit the current wizard step with field values.
     */
    fun submitAdapterWizardStep(stepData: Map<String, String>) {
        val session = _state.value.adapterWizardSession ?: return
        val api = wizardApi ?: return
        PlatformLogger.i(TAG, "submitAdapterWizardStep: Submitting step data: $stepData")
        viewModelScope.launch {
            _state.value = _state.value.copy(
                adapterWizardLoading = true,
                adapterWizardError = null
            )
            try {
                val result = api.executeConfigurationStep(session.sessionId, stepData)
                handleAdapterWizardStepResult(session, result)
            } catch (e: Exception) {
                PlatformLogger.e(TAG, "submitAdapterWizardStep: Failed - ${e.message}")
                _state.value = _state.value.copy(
                    adapterWizardError = "Failed to submit step: ${e.message}",
                    adapterWizardLoading = false
                )
            }
        }
    }

    /**
     * Initiate OAuth step in the adapter wizard.
     */
    fun initiateAdapterOAuthStep() {
        val session = _state.value.adapterWizardSession ?: return
        val api = wizardApi ?: return
        PlatformLogger.i(TAG, "initiateAdapterOAuthStep: Starting OAuth for session: ${session.sessionId}")
        viewModelScope.launch {
            _state.value = _state.value.copy(
                adapterWizardLoading = true,
                adapterWizardError = null
            )
            try {
                val stepData = mapOf("callback_base_url" to "http://127.0.0.1:8080")
                val result = api.executeConfigurationStep(session.sessionId, stepData)
                if (result.oauthUrl != null) {
                    PlatformLogger.i(TAG, "OAuth URL received: ${result.oauthUrl.take(80)}...")
                    _state.value = _state.value.copy(
                        adapterOAuthUrl = result.oauthUrl,
                        adapterAwaitingOAuthCallback = true,
                        adapterWizardLoading = false
                    )
                    startAdapterOAuthPolling(session.sessionId)
                } else {
                    PlatformLogger.e(TAG, "No OAuth URL in response")
                    _state.value = _state.value.copy(
                        adapterWizardError = "Failed to get OAuth URL",
                        adapterWizardLoading = false
                    )
                }
            } catch (e: Exception) {
                PlatformLogger.e(TAG, "initiateAdapterOAuthStep: Failed - ${e.message}")
                _state.value = _state.value.copy(
                    adapterWizardError = "OAuth initiation failed: ${e.message}",
                    adapterWizardLoading = false
                )
            }
        }
    }

    private fun startAdapterOAuthPolling(sessionId: String) {
        val api = wizardApi ?: return
        adapterOAuthPollJob?.cancel()
        adapterOAuthPollJob = viewModelScope.launch {
            PlatformLogger.i(TAG, "startAdapterOAuthPolling: Starting poll for session: $sessionId")
            var attempts = 0
            val maxAttempts = 120  // 2 minutes
            while (isActive && attempts < maxAttempts && _state.value.adapterAwaitingOAuthCallback) {
                delay(1000)
                attempts++
                try {
                    val updated = api.getConfigurationSessionStatus(sessionId)
                    val currentSession = _state.value.adapterWizardSession
                    if (currentSession != null && updated.currentStepIndex > currentSession.currentStepIndex) {
                        PlatformLogger.i(TAG, "OAuth callback received - step advanced")
                        _state.value = _state.value.copy(
                            adapterAwaitingOAuthCallback = false,
                            adapterOAuthUrl = null
                        )
                        onAdapterOAuthStepAdvanced(updated)
                        return@launch
                    }
                } catch (e: Exception) {
                    if (attempts % 10 == 0) {
                        PlatformLogger.e(TAG, "OAuth poll #$attempts failed: ${e.message}")
                    }
                }
            }
            if (_state.value.adapterAwaitingOAuthCallback) {
                PlatformLogger.e(TAG, "OAuth polling timed out")
                _state.value = _state.value.copy(
                    adapterAwaitingOAuthCallback = false,
                    adapterWizardError = "OAuth authentication timed out. Please try again."
                )
            }
        }
    }

    private suspend fun onAdapterOAuthStepAdvanced(updatedSession: ConfigSessionData) {
        _state.value = _state.value.copy(
            adapterWizardSession = updatedSession,
            adapterDiscoveredItems = emptyList(),
            adapterDiscoveryExecuted = false,
            adapterSelectOptions = emptyList()
        )

        // Check if wizard is complete
        if (updatedSession.currentStepIndex >= updatedSession.totalSteps) {
            completeAdapterWizardInternal(updatedSession)
            return
        }

        // Auto-execute discovery or fetch select options for next step
        if (updatedSession.currentStep?.stepType == "discovery") {
            executeAdapterDiscoveryStepInternal(updatedSession)
        }
        if (updatedSession.currentStep?.stepType == "select") {
            fetchAdapterSelectOptionsInternal(updatedSession)
        }
    }

    /**
     * Check OAuth status on app resume.
     */
    fun checkAdapterOAuthOnResume() {
        if (!_state.value.adapterAwaitingOAuthCallback) return
        val session = _state.value.adapterWizardSession ?: return
        val api = wizardApi ?: return
        PlatformLogger.i(TAG, "checkAdapterOAuthOnResume: Checking status...")
        viewModelScope.launch {
            try {
                val updated = api.getConfigurationSessionStatus(session.sessionId)
                if (updated.currentStepIndex > session.currentStepIndex) {
                    PlatformLogger.i(TAG, "OAuth completed while app was suspended")
                    _state.value = _state.value.copy(
                        adapterAwaitingOAuthCallback = false,
                        adapterOAuthUrl = null
                    )
                    adapterOAuthPollJob?.cancel()
                    onAdapterOAuthStepAdvanced(updated)
                }
            } catch (e: Exception) {
                PlatformLogger.e(TAG, "checkAdapterOAuthOnResume: Failed - ${e.message}")
            }
        }
    }

    private suspend fun handleAdapterWizardStepResult(session: ConfigSessionData, result: ConfigStepResultData) {
        val api = wizardApi ?: return
        try {
            val updatedSession = api.getConfigurationSessionStatus(session.sessionId)
            PlatformLogger.i(TAG, "handleAdapterWizardStepResult: Step ${updatedSession.currentStepIndex}/${updatedSession.totalSteps}")

            // Check if wizard is complete
            if (updatedSession.currentStepIndex >= updatedSession.totalSteps) {
                PlatformLogger.i(TAG, "Wizard completed!")
                completeAdapterWizardInternal(updatedSession)
                return
            }

            _state.value = _state.value.copy(
                adapterWizardSession = updatedSession,
                adapterDiscoveredItems = emptyList(),
                adapterDiscoveryExecuted = false,
                adapterSelectOptions = emptyList(),
                adapterWizardLoading = false
            )

            // Auto-execute next step if needed
            if (updatedSession.currentStep?.stepType == "discovery") {
                executeAdapterDiscoveryStepInternal(updatedSession)
            }
            if (updatedSession.currentStep?.stepType == "select") {
                fetchAdapterSelectOptionsInternal(updatedSession)
            }
        } catch (e: Exception) {
            PlatformLogger.e(TAG, "handleAdapterWizardStepResult: Failed to fetch session status - ${e.message}")
            _state.value = _state.value.copy(adapterWizardLoading = false)
            if (result.nextStepIndex != null && result.nextStepIndex >= session.totalSteps) {
                completeAdapterWizardInternal(session)
            }
        }
    }

    private suspend fun completeAdapterWizardInternal(session: ConfigSessionData) {
        val api = wizardApi ?: return
        val adapterType = _state.value.adapterWizardType
        try {
            val completeResult = api.completeAdapterConfiguration(session.sessionId)
            PlatformLogger.i(TAG, "completeAdapterWizardInternal: Completed - success=${completeResult.success}")

            // Store the collected config for this adapter
            val collectedConfig = session.collectedConfig
            val currentConfigured = _state.value.configuredAdapterData.toMutableMap()
            if (adapterType != null) {
                currentConfigured[adapterType] = collectedConfig
            }

            // Enable the adapter since it's now configured
            val currentEnabled = _state.value.enabledAdapterIds.toMutableSet()
            if (adapterType != null) {
                currentEnabled.add(adapterType)
            }

            _state.value = _state.value.copy(
                enabledAdapterIds = currentEnabled,
                configuredAdapterData = currentConfigured
            )
            closeAdapterWizard()
        } catch (e: Exception) {
            PlatformLogger.e(TAG, "completeAdapterWizardInternal: Failed - ${e.message}")
            _state.value = _state.value.copy(
                adapterWizardError = "Failed to apply configuration: ${e.message}",
                adapterWizardLoading = false
            )
        }
    }

    /**
     * Go back in the adapter wizard.
     */
    fun adapterWizardBack() {
        // For now, just close the session and clear state
        _state.value = _state.value.copy(
            adapterWizardSession = null,
            adapterWizardError = null
        )
    }

    /**
     * Close the adapter wizard dialog.
     */
    fun closeAdapterWizard() {
        PlatformLogger.i(TAG, "closeAdapterWizard: Closing wizard")
        adapterOAuthPollJob?.cancel()
        _state.value = _state.value.copy(
            showAdapterWizard = false,
            adapterWizardType = null,
            adapterWizardSession = null,
            loadableAdaptersData = null,
            adapterWizardError = null,
            adapterWizardLoading = false,
            adapterDiscoveredItems = emptyList(),
            adapterDiscoveryExecuted = false,
            adapterOAuthUrl = null,
            adapterAwaitingOAuthCallback = false,
            adapterSelectOptions = emptyList()
        )
    }

    /**
     * Reset to the first step.
     */
    fun resetToWelcome() {
        _state.value = _state.value.copy(currentStep = SetupStep.YOU)
    }

    // ========== Connect to Node (Device Auth Flow) ==========

    /**
     * Update the node URL for the Connect to Node flow.
     */
    fun updateNodeUrl(url: String) {
        _state.value = _state.value.copy(
            deviceAuth = _state.value.deviceAuth.copy(nodeUrl = url)
        )
    }

    /**
     * Initiate device auth with the target CIRISNode.
     * Calls POST /v1/setup/connect-node which:
     * 1. Fetches node manifest
     * 2. Initiates device auth with Portal
     * 3. Returns verification URL for user
     *
     * @param connectFunc Platform-specific HTTP call to POST /v1/setup/connect-node
     */
    suspend fun startNodeConnection(
        nowMs: Long = kotlinx.datetime.Clock.System.now().toEpochMilliseconds(),
        connectFunc: suspend (nodeUrl: String) -> ConnectNodeResult,
    ) {
        val nodeUrl = _state.value.deviceAuth.nodeUrl
        if (nodeUrl.isBlank()) return

        _state.value = _state.value.copy(
            deviceAuth = _state.value.deviceAuth.copy(
                status = DeviceAuthStatus.CONNECTING,
                error = null
            )
        )

        try {
            val result = connectFunc(nodeUrl)
            // The wire layer refuses a body without these; a result built any
            // other way is held to the same bar. WAITING with a blank code
            // shows nothing and polls with `device_code=`.
            val missing = listOfNotNull(
                "verification_uri_complete".takeIf { result.verificationUriComplete.isBlank() },
                "device_code".takeIf { result.deviceCode.isBlank() },
                "user_code".takeIf { result.userCode.isBlank() },
            )
            if (missing.isNotEmpty()) {
                throw DeviceAuthRefused(
                    "the node's connect-node answer has no ${missing.joinToString(", ")} — a malformed answer, or an older node",
                )
            }
            _state.value = _state.value.copy(
                deviceAuth = _state.value.deviceAuth.copy(
                    status = DeviceAuthStatus.WAITING,
                    verificationUri = result.verificationUriComplete,
                    deviceCode = result.deviceCode,
                    userCode = result.userCode,
                    portalUrl = result.portalUrl,
                    expiresIn = result.expiresIn,
                    interval = result.interval,
                    expiresAtMs = nowMs + result.expiresIn * 1000L,
                )
            )
        } catch (e: Exception) {
            _state.value = _state.value.copy(
                deviceAuth = _state.value.deviceAuth.copy(
                    status = DeviceAuthStatus.ERROR,
                    error = e.message ?: "Connection failed"
                )
            )
        }
    }

    /**
     * Poll for device auth completion.
     * Called periodically while status == WAITING.
     *
     * @param pollFunc Platform-specific HTTP call to GET /v1/setup/connect-node/status
     */
    suspend fun pollNodeAuthStatus(
        nowMs: Long = kotlinx.datetime.Clock.System.now().toEpochMilliseconds(),
        pollFunc: suspend (deviceCode: String, portalUrl: String) -> NodeAuthPollResult,
    ) {
        PlatformLogger.i(TAG, "[pollNodeAuthStatus] ========== ENTRY ==========")
        val auth = _state.value.deviceAuth
        PlatformLogger.i(TAG, "[pollNodeAuthStatus] Current status: ${auth.status}")
        PlatformLogger.i(TAG, "[pollNodeAuthStatus] deviceCode: ${auth.deviceCode.take(16)}...")
        PlatformLogger.i(TAG, "[pollNodeAuthStatus] portalUrl: ${auth.portalUrl}")

        if (auth.status != DeviceAuthStatus.WAITING) {
            PlatformLogger.w(TAG, "[pollNodeAuthStatus] Status is ${auth.status}, not WAITING - returning early!")
            return
        }

        try {
            PlatformLogger.i(TAG, "[pollNodeAuthStatus] Invoking pollFunc...")
            val result = pollFunc(auth.deviceCode, auth.portalUrl)
            PlatformLogger.i(TAG, "[pollNodeAuthStatus] pollFunc returned: status=${result.status}, keyId=${result.keyId}, error=${result.error}")
            when (result.status) {
                "pending" -> {
                    PlatformLogger.i(TAG, "pollNodeAuthStatus: status=pending, keep polling")
                }
                "complete" -> {
                    PlatformLogger.i(TAG, "pollNodeAuthStatus: COMPLETE - keyId=${result.keyId}, signingKeyB64=${result.signingKeyB64?.take(20)}...")
                    PlatformLogger.i(TAG, "pollNodeAuthStatus: template=${result.template}, adapters=${result.adapters}")
                    _state.value = _state.value.copy(
                        deviceAuth = auth.copy(
                            status = DeviceAuthStatus.COMPLETE,
                            provisionedTemplate = result.template,
                            provisionedAdapters = result.adapters ?: emptyList(),
                            signingKeyB64 = result.signingKeyB64,
                            keyId = result.keyId,
                            orgId = result.orgId,
                            stewardshipTier = result.stewardshipTier
                        ),
                        // Lock template to provisioned value in node flow
                        selectedTemplateId = result.template ?: DEFAULT_TEMPLATE_ID,
                        enabledAdapterIds = (result.adapters ?: emptyList()).toSet() + "api"
                    )
                }
                else -> {
                    PlatformLogger.w(TAG, "[pollNodeAuthStatus] Unknown/error status: ${result.status}, error: ${result.error}")
                    _state.value = _state.value.copy(
                        deviceAuth = auth.copy(
                            status = DeviceAuthStatus.ERROR,
                            error = result.error ?: "Authorization failed"
                        )
                    )
                }
            }
            PlatformLogger.i(TAG, "[pollNodeAuthStatus] ========== EXIT (success) ==========")
        } catch (e: DeviceAuthRefused) {
            // The node answered, and the answer ends the session.
            PlatformLogger.e(TAG, "[pollNodeAuthStatus] refused: ${e.message}")
            _state.value = _state.value.copy(
                deviceAuth = auth.copy(status = DeviceAuthStatus.ERROR, error = e.message ?: "Polling failed")
            )
        } catch (e: Exception) {
            // A transport failure (timeout, reset, DNS) says nothing about the
            // grant: the person may be approving it in the browser right now.
            // Stay WAITING and let the next poll try, until the grant's own
            // expiry — ERROR here used to be the outcome of one lost packet,
            // and the only way on was to reset the session.
            PlatformLogger.w(TAG, "[pollNodeAuthStatus] transport failure (${e::class.simpleName}): ${e.message}")
            if (nowMs >= auth.expiresAtMs) {
                _state.value = _state.value.copy(
                    deviceAuth = auth.copy(
                        status = DeviceAuthStatus.ERROR,
                        error = "the code expired before the node could be reached: ${e.message ?: "Polling failed"}",
                    )
                )
            }
            PlatformLogger.i(TAG, "[pollNodeAuthStatus] ========== EXIT (exception) ==========")
        }
    }

    // ========== CIRISVerify Setup ==========

    /**
     * Toggle CIRISVerify installation.
     */
    fun setVerifyEnabled(enabled: Boolean) {
        _state.value = _state.value.copy(
            verifySetup = _state.value.verifySetup.copy(enabled = enabled)
        )
    }

    /**
     * Toggle hardware requirement for CIRISVerify.
     */
    fun setVerifyRequireHardware(require: Boolean) {
        _state.value = _state.value.copy(
            verifySetup = _state.value.verifySetup.copy(requireHardware = require)
        )
    }

    /**
     * Download and configure CIRISVerify binary.
     * TODO: Implement actual binary download from CIRIS CDN or GitHub releases.
     * MVP: Stub that sets downloaded=true for UI flow testing.
     *
     * @param downloadFunc Platform-specific download function
     */
    suspend fun downloadVerifyBinary(
        downloadFunc: suspend () -> VerifyDownloadResult
    ) {
        _state.value = _state.value.copy(
            verifySetup = _state.value.verifySetup.copy(
                downloading = true,
                error = null
            )
        )

        try {
            val result = downloadFunc()
            _state.value = _state.value.copy(
                verifySetup = _state.value.verifySetup.copy(
                    downloading = false,
                    downloaded = true,
                    binaryPath = result.binaryPath,
                    version = result.version
                )
            )
        } catch (e: Exception) {
            _state.value = _state.value.copy(
                verifySetup = _state.value.verifySetup.copy(
                    downloading = false,
                    error = e.message ?: "Download failed"
                )
            )
        }
    }

    // ========== Validation ==========
    // Source: SetupWizardActivity.kt:209-286

    /**
     * Get validation error message for current step, or null if valid.
     */
    fun getValidationError(): String? {
        return _state.value.getStepValidationError()
    }

    /**
     * Validate LLM configuration by making a test call.
     *
     * This should be implemented per-platform using expect/actual:
     * - Android: Use HttpURLConnection
     * - iOS: Use URLSession
     *
     * Source: POST /v1/setup/validate-llm
     */
    suspend fun validateLlmConfiguration(
        validateFunc: suspend (ValidateLlmRequest) -> LlmValidationResult
    ): LlmValidationResult {
        _state.value = _state.value.copy(isValidating = true, validationError = null)

        val currentState = _state.value

        // On-device inference does not hit any external endpoint, so
        // there is nothing to validate here — the device capability
        // probe is the validation step for this provider. Return
        // success immediately so the wizard's "Test connection" action
        // does not appear broken.
        val providerLower = currentState.llmProvider.lowercase()
        if (providerLower == LOCAL_ON_DEVICE_PROVIDER_ID ||
            providerLower.startsWith("mobile local")) {
            val ok = LlmValidationResult(
                valid = true,
                message = "On-device inference — no remote endpoint to validate",
                error = null,
            )
            _state.value = _state.value.copy(isValidating = false, validationError = null)
            return ok
        }

        val request = ValidateLlmRequest(
            provider = canonicalProviderId(currentState.llmProvider),
            api_key = currentState.llmApiKey,
            base_url = currentState.llmBaseUrl.takeIf { it.isNotEmpty() },
            model = currentState.llmModel.takeIf { it.isNotEmpty() }
        )

        val result = validateFunc(request)

        _state.value = _state.value.copy(
            isValidating = false,
            validationError = result.error
        )

        return result
    }

    // ========== Setup Completion ==========
    // Source: SetupWizardActivity.kt:288-389

    /**
     * Build setup completion request.
     *
     * This generates the JSON payload for POST /v1/setup/complete.
     * Handles both CIRIS proxy and BYOK modes.
     *
     * Source: SetupWizardActivity.kt:395-500
     */
    fun buildSetupRequest(): CompleteSetupRequest {
        val currentState = _state.value
        val useCirisProxy = currentState.useCirisProxy()


        // Auto-generate admin password (32 chars)
        // Source: SetupViewModel.kt:141-146
        val adminPassword = generateAdminPassword()

        // Build enabled adapters list from user selections + consent-based adapters
        val enabledAdapters = buildList {
            // Add all user-selected adapters (api is always in the set)
            addAll(currentState.enabledAdapterIds)
            // Add accord metrics adapter if consented
            if (currentState.accordMetricsConsent) {
                add("ciris_accord_metrics")
            }
            // Add navigation & weather adapters if public API services enabled
            if (currentState.publicApiServicesEnabled && currentState.publicApiEmail.isNotBlank()) {
                add("navigation")
                add("weather")
            }
            // Add mobile_local_llm adapter if on-device inference is selected
            if (currentState.llmProvider == LOCAL_ON_DEVICE_PROVIDER_ID ||
                currentState.llmProvider == LOCAL_ON_DEVICE_DISPLAY_NAME) {
                add("mobile_local_llm")
            }
        }

        // [ORDER] trace_consent written into the completeSetup request. Including
        // ciris_accord_metrics in enabled_adapters is what makes the backend
        // emit the happy CEG grant (consent:community_trust:v1) at completeSetup
        // (_emit_accord_metrics_consent). This marker is check (a) of the
        // client-side trace-consent trail — grep [ORDER] in logcat_app.txt.
        PlatformLogger.i(
            TAG,
            "[ORDER] trace_consent ${if (currentState.accordMetricsConsent) "REQUESTED" else "declined"} " +
                "(accord_adapter=${enabledAdapters.contains("ciris_accord_metrics")}) — " +
                "backend emits the consent:community_trust:v1 grant at completeSetup when requested",
        )

        // Build adapter config with consent settings and adapter-specific config
        val adapterConfig = buildMap {
            // Accord metrics settings
            if (currentState.accordMetricsConsent) {
                put("CIRIS_ACCORD_METRICS_CONSENT", "true")
                put("CIRIS_ACCORD_METRICS_TRACE_LEVEL", "detailed")
            }
            // Public API services (Navigation & Weather)
            if (currentState.publicApiServicesEnabled && currentState.publicApiEmail.isNotBlank()) {
                put("PUBLIC_API_CONTACT_EMAIL", currentState.publicApiEmail)
            }
            // Include adapter-specific config from wizard (e.g., HA OAuth tokens)
            // configuredAdapterData is Map<String, Map<String, String>>
            for ((_, config) in currentState.configuredAdapterData) {
                putAll(config)
            }
        }

        // Portal-provisioned node-flow fields. The wizard no longer has a route
        // into device auth (the NODE_AUTH step's only entry point had no
        // callers), so these are populated only when a device-auth session
        // completed out-of-band. Nothing in first-run sets them today.
        val nodeFlowData = if (currentState.deviceAuth.status == DeviceAuthStatus.COMPLETE) {
            val da = currentState.deviceAuth
            PlatformLogger.i(TAG, "Device auth COMPLETE - extracting NodeFlowData: keyId=${da.keyId}")
            NodeFlowData(
                nodeUrl = da.nodeUrl.takeIf { it.isNotEmpty() },
                identityTemplate = da.provisionedTemplate,
                stewardshipTier = da.stewardshipTier,
                approvedAdapters = da.provisionedAdapters.takeIf { it.isNotEmpty() },
                orgId = da.orgId,
                signingKeyProvisioned = da.signingKeyB64 != null,
                provisionedSigningKeyB64 = da.signingKeyB64,
                keyId = da.keyId
            )
        } else {
            null
        }

        return if (useCirisProxy) {
            // CIRIS Proxy mode - use Google ID token with CIRIS hosted proxy
            CompleteSetupRequest(
                llm_provider = "other", // Use "other" so backend writes OPENAI_API_BASE to .env
                llm_api_key = currentState.googleIdToken ?: "",
                llm_base_url = CIRISConfig.CIRIS_LLM_PROXY_URL,  // US: llm01.ciris-services-1.ai
                llm_model = "default",

                // European backup
                backup_llm_api_key = currentState.googleIdToken,
                backup_llm_base_url = CIRISConfig.CIRIS_LLM_PROXY_URL_EU,  // EU: llm01.ciris-services-eu-1.com
                backup_llm_model = "default",

                // Agent configuration
                template_id = nodeFlowData?.identityTemplate ?: currentState.selectedTemplateId,
                enabled_adapters = enabledAdapters,
                adapter_config = adapterConfig,
                agent_port = 8080,

                // Admin account (auto-generated)
                system_admin_password = adminPassword,

                // OAuth user
                admin_username = "oauth_${currentState.oauthProvider}_user",
                admin_password = null,
                oauth_provider = currentState.oauthProvider,
                oauth_external_id = currentState.googleUserId,
                oauth_email = currentState.googleEmail,

                // Language and location preferences (extract from selectedLocation)
                preferred_language = currentState.preferredLanguage,
                location_country = currentState.selectedLocation?.country,
                location_region = currentState.selectedLocation?.region,
                location_city = currentState.selectedLocation?.city ?: currentState.city.takeIf { it.isNotEmpty() },
                location_latitude = currentState.selectedLocation?.latitude,
                location_longitude = currentState.selectedLocation?.longitude,
                timezone = currentState.selectedLocation?.timezone,
                trace_analyze = currentState.traceAnalyze,
                run_without_ai = currentState.runWithoutAi,

                // Node flow fields
                node_url = nodeFlowData?.nodeUrl,
                identity_template = nodeFlowData?.identityTemplate,
                stewardship_tier = nodeFlowData?.stewardshipTier,
                approved_adapters = nodeFlowData?.approvedAdapters,
                org_id = nodeFlowData?.orgId,
                signing_key_provisioned = nodeFlowData?.signingKeyProvisioned ?: false,  // Must be boolean, not null
                provisioned_signing_key_b64 = nodeFlowData?.provisionedSigningKeyB64,
                signing_key_id = nodeFlowData?.keyId
            )
        } else {
            // BYOK mode — user-provided API key, or keyless providers
            // (LocalAI / Ollama, or on-device Gemma 4 via the
            // mobile_local adapter). `llmProvider` already holds the
            // canonical id (set by `setLlmProvider(key)` from the
            // dropdown); `canonicalProviderId()` also maps legacy
            // display labels for back-compat.
            val providerId = canonicalProviderId(currentState.llmProvider)

            var apiKey = currentState.llmApiKey
            if (apiKey.isEmpty() && providerId == "local") {
                apiKey = "local"
            }
            if (providerId == LOCAL_ON_DEVICE_PROVIDER_ID) {
                // No external credential is required: the Python adapter
                // runs its own OpenAI-compatible server on loopback.
                apiKey = ""
            }

            // For BYOK mode, we still need OAuth fields if user authenticated via OAuth
            // This allows OAuth users to use their own API keys while still using OAuth for login
            // HA addon mode is treated as external auth (SUPERVISOR_TOKEN) - no password needed
            // ONE derivation, shared with the CIRIS-proxy branch — see
            // SetupFormState.isExternalAuth. This used to read
            // `isGoogleAuth && googleUserId != null`, a DIFFERENT question than
            // the proxy branch asked: an OAuth sign-in whose provider returned no
            // subject id fell through as a PASSWORD account, and
            // /v1/setup/complete correctly refused it with "New user password
            // must be at least 8 characters" — to someone who had just signed in
            // with Google and never set a password.
            //
            // `googleUserId` is evidence about WHICH account, not about WHETHER
            // OAuth happened, so it must not gate this.
            val isOAuthUser = currentState.isGoogleAuth
            val isExternalAuthUser = currentState.isExternalAuth

            // Determine the effective OAuth provider
            val effectiveOAuthProvider = currentState.effectiveOAuthProvider

            CompleteSetupRequest(
                llm_provider = providerId,
                llm_api_key = apiKey,
                llm_base_url = currentState.llmBaseUrl.takeIf { it.isNotEmpty() },
                llm_model = currentState.llmModel.takeIf { it.isNotEmpty() },

                // Agent configuration
                template_id = nodeFlowData?.identityTemplate ?: currentState.selectedTemplateId,
                enabled_adapters = enabledAdapters,
                adapter_config = adapterConfig,
                agent_port = 8080,

                // Admin account (auto-generated)
                system_admin_password = adminPassword,

                // User account - external auth users get auto-generated username, local users provide their own
                admin_username = when {
                    currentState.isHAAddonMode -> "ha_admin"
                    isOAuthUser -> "oauth_${currentState.oauthProvider}_user"
                    else -> currentState.username.ifEmpty { "admin" }
                },
                admin_password = if (isExternalAuthUser) null else currentState.userPassword,

                // OAuth fields - include for any external auth (OAuth or HA addon)
                oauth_provider = effectiveOAuthProvider,
                oauth_external_id = if (isOAuthUser) currentState.googleUserId else null,
                oauth_email = if (isOAuthUser) currentState.googleEmail else null,

                // Language and location preferences (extract from selectedLocation)
                preferred_language = currentState.preferredLanguage,
                location_country = currentState.selectedLocation?.country,
                location_region = currentState.selectedLocation?.region,
                location_city = currentState.selectedLocation?.city ?: currentState.city.takeIf { it.isNotEmpty() },
                location_latitude = currentState.selectedLocation?.latitude,
                location_longitude = currentState.selectedLocation?.longitude,
                timezone = currentState.selectedLocation?.timezone,
                trace_analyze = currentState.traceAnalyze,
                run_without_ai = currentState.runWithoutAi,

                // Node flow fields
                node_url = nodeFlowData?.nodeUrl,
                identity_template = nodeFlowData?.identityTemplate,
                stewardship_tier = nodeFlowData?.stewardshipTier,
                approved_adapters = nodeFlowData?.approvedAdapters,
                org_id = nodeFlowData?.orgId,
                signing_key_provisioned = nodeFlowData?.signingKeyProvisioned ?: false,  // Must be boolean, not null
                provisioned_signing_key_b64 = nodeFlowData?.provisionedSigningKeyB64,
                signing_key_id = nodeFlowData?.keyId
            )
        }
    }

    /**
     * Helper data class for node flow fields.
     */
    private data class NodeFlowData(
        val nodeUrl: String?,
        val identityTemplate: String?,
        val stewardshipTier: Int?,
        val approvedAdapters: List<String>?,
        val orgId: String?,
        val signingKeyProvisioned: Boolean?,
        val provisionedSigningKeyB64: String?,
        val keyId: String?
    )

    /**
     * ONE PRESS, ONE RUN of the wizard's final step (CIRISClient#69).
     *
     * The step is claim → settle → complete, and only `completeSetup` used to
     * set [SetupFormState.isSubmitting]. Everything before it — up to ~10s
     * waiting for the claim PIN, then up to 90s for the claim to settle — ran
     * with Next still enabled, which is precisely when a person presses it
     * again, because nothing on screen appears to be happening. The second
     * press ran the whole step again: two `setup/complete` calls 64ms apart,
     * two ROOT owners with one name, and every login after refused as
     * ambiguous (CIRISAI/CIRISAgent#1193 is the server's half).
     *
     * Returns false if the step is already running, so the caller does
     * nothing. Called synchronously from the click, before anything is
     * launched: a double click inside one frame still lands on a flag that is
     * already set. Pair with [endFinalStep] in a `finally`.
     */
    fun beginFinalStep(): Boolean {
        if (_state.value.isSubmitting) return false
        _state.value = _state.value.copy(isSubmitting = true, submissionError = null)
        return true
    }

    /** Release the guard [beginFinalStep] set, whatever the step's outcome. */
    fun endFinalStep() {
        _state.value = _state.value.copy(isSubmitting = false)
    }

    /**
     * The NODE CLIENT's final step — self-claim, then advance to COMPLETE —
     * under the same one-press guard as the agent's (CIRISClient#69).
     *
     * The screen used to call `claimLocalNodeOwnership` + `nextStep` straight
     * from the click with no compare-and-set, and `claimLocalNodeOwnership` has
     * no re-entry guard of its own: two presses in one frame (both reading the
     * same composed `currentStep`) or a `/click btn_next` that ignored the
     * disabled button each started a claim. So this checks the step against
     * the ViewModel's own state, not the caller's snapshot, and holds
     * [SetupFormState.isSubmitting] until the claim settles.
     *
     * Returns false, doing nothing, when this is not the final step any more
     * or a final step is already running.
     */
    fun finishNodeClientSetup(
        claimPinProvider: suspend () -> String?,
        nodeCodeProvider: suspend () -> String? = { null },
    ): Boolean {
        val s = _state.value
        if (!isFinalSetupStep(s.currentStep, hasAiStep(hasAgent, s.runWithoutAi))) return false
        if (!s.canProceedFromCurrentStep()) return false
        if (!beginFinalStep()) return false
        claimLocalNodeOwnership(claimPinProvider = claimPinProvider, nodeCodeProvider = nodeCodeProvider)
        nextStep()
        if (!_state.value.ownershipClaim.inProgress) {
            // Refused or skipped synchronously (minor band, no local node): the
            // step is over, and COMPLETE says why.
            endFinalStep()
            return true
        }
        viewModelScope.launch {
            try {
                // A claim that never settles ENDS as a failed claim, held on
                // COMPLETE with Retry, rather than spinning for good.
                awaitClaimSettled()
            } finally {
                endFinalStep()
            }
        }
        return true
    }

    /**
     * Submit setup completion request.
     *
     * This should be implemented per-platform using expect/actual.
     *
     * Source: SetupWizardActivity.kt:288-389
     */
    suspend fun completeSetup(
        submitFunc: suspend (CompleteSetupRequest) -> SetupCompletionResult
    ): SetupCompletionResult {
        _state.value = _state.value.copy(isSubmitting = true, submissionError = null)

        val request = buildSetupRequest()
        PlatformLogger.i(TAG, "completeSetup: signing_key_id=${request.signing_key_id}, signing_key_provisioned=${request.signing_key_provisioned}")
        PlatformLogger.i(TAG, "completeSetup: provisioned_signing_key present=${request.provisioned_signing_key_b64 != null}")
        val result = submitFunc(request)

        // After setup completes (.env now exists), persist location if selected
        if (result.success) {
            val selectedLocation = _state.value.selectedLocation
            if (selectedLocation != null) {
                try {
                    val locationData = LocationResultData(
                        city = selectedLocation.city,
                        region = selectedLocation.region,
                        country = selectedLocation.country,
                        countryCode = selectedLocation.countryCode,
                        latitude = selectedLocation.latitude,
                        longitude = selectedLocation.longitude,
                        population = selectedLocation.population,
                        timezone = selectedLocation.timezone,
                        displayName = selectedLocation.displayName
                    )
                    val locResult = apiClient.updateUserLocation(locationData)
                    if (locResult.success) {
                        PlatformLogger.i(TAG, "completeSetup: Location persisted: ${locResult.locationDisplay}")
                    } else {
                        PlatformLogger.e(TAG, "completeSetup: Failed to persist location: ${locResult.message}")
                    }
                } catch (e: Exception) {
                    PlatformLogger.e(TAG, "completeSetup: Location persist error: ${e.message}")
                }
            }
        }

        _state.value = _state.value.copy(
            isSubmitting = false,
            submissionError = result.error,
            currentStep = if (result.success) SetupStep.COMPLETE else _state.value.currentStep
        )

        return result
    }

    // ========== Utilities ==========

    /**
     * Generate a random admin password (32 chars).
     * Admin password is always auto-generated - users don't need to enter it.
     *
     * Source: SetupViewModel.kt:141-146
     */
    private fun generateAdminPassword(): String {
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789!@#\$%^&*"
        return (1..32).map { chars.random() }.joinToString("")
    }

    /**
     * Reset all setup state (useful for testing or retry).
     */
    fun resetState() {
        claimJob?.cancel()
        claimJob = null
        addDevicePollJob?.cancel()
        addDeviceRetryJob?.cancel()
        collectedGrant = null
        _state.value = initialState()
    }

    /**
     * Reset device auth state only.
     * Called when user backs out of NODE_AUTH step to clear any stale/error state.
     * This allows the user to retry the node flow with a clean slate.
     */
    fun resetDeviceAuth() {
        PlatformLogger.i(TAG, "resetDeviceAuth: Clearing device auth state")
        val current = _state.value
        _state.value = current.copy(
            deviceAuth = DeviceAuthState(),  // Reset to default empty state
            // The Portal's template goes with the Portal, or it would stay
            // selected behind Advanced Settings on a personal install.
            selectedTemplateId = if (current.deviceAuth.provisionedTemplate != null) {
                DEFAULT_TEMPLATE_ID
            } else {
                current.selectedTemplateId
            },
        )
    }
}
