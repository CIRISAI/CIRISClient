package ai.ciris.mobile.shared
import ai.ciris.mobile.shared.models.federation.displayName
import ai.ciris.mobile.shared.platform.isIOS
import ai.ciris.mobile.shared.platform.openUrlInBrowser
import ai.ciris.mobile.shared.platform.PlatformBackHandler
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.probeFederationIdentity
import ai.ciris.mobile.shared.auth.BillingCredentialRefreshOutcome
import ai.ciris.mobile.shared.auth.BrowserSignInResult
import ai.ciris.mobile.shared.auth.SilentSignInResult
import ai.ciris.mobile.shared.auth.TokenManager
import ai.ciris.mobile.shared.auth.TokenState
import ai.ciris.mobile.shared.auth.adoptBillingIdToken
import ai.ciris.mobile.shared.auth.asRememberStore
import ai.ciris.mobile.shared.auth.asSignInLockStore
import ai.ciris.mobile.shared.auth.collectBrowserSignIn
import ai.ciris.mobile.shared.auth.newAppNonce
import ai.ciris.mobile.shared.auth.refreshBillingCredentialFromBrowser
import ai.ciris.mobile.shared.platform.EnvFileUpdater
import ai.ciris.mobile.shared.platform.PythonRuntime
import ai.ciris.mobile.shared.platform.PythonRuntimeProtocol
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.createEnvFileUpdater
import ai.ciris.mobile.shared.platform.ActiveBackend
import ai.ciris.mobile.shared.platform.LOOPBACK_HOST
import ai.ciris.mobile.shared.platform.NODE_ONLY_ENDPOINT
import ai.ciris.mobile.shared.platform.syncBackendFromEnv
import ai.ciris.mobile.shared.viewmodels.shouldHoldForReconfigure
import ai.ciris.mobile.shared.platform.createPythonRuntime
import ai.ciris.mobile.shared.platform.createSecureStorage
import ai.ciris.mobile.shared.platform.getOAuthProviderName
import ai.ciris.mobile.shared.platform.getOAuthProviderId
import ai.ciris.mobile.shared.platform.platformLog
import ai.ciris.mobile.shared.models.NodeOwnership
import ai.ciris.mobile.shared.models.nodeOwnershipFrom
import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.localization.createLocalizationResourceLoader
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.ui.components.AdapterWizardDialog
import ai.ciris.mobile.shared.ui.components.CIRISSignet
import ai.ciris.mobile.shared.ui.components.SkillImportDialog
import ai.ciris.mobile.shared.ui.screens.*
import ai.ciris.mobile.shared.viewmodels.AdaptersViewModel
import ai.ciris.mobile.shared.viewmodels.AuditViewModel
import ai.ciris.mobile.shared.viewmodels.BillingViewModel
import ai.ciris.mobile.shared.viewmodels.ConfigViewModel
import ai.ciris.mobile.shared.viewmodels.ConsentViewModel
import ai.ciris.mobile.shared.viewmodels.ConsentObjectsViewModel
import ai.ciris.mobile.shared.viewmodels.consentSessionAuthenticated
import ai.ciris.mobile.shared.viewmodels.NodeSwitcherViewModel
import ai.ciris.mobile.shared.viewmodels.GraphMemoryViewModel
import ai.ciris.mobile.shared.viewmodels.InteractViewModel
import ai.ciris.mobile.shared.viewmodels.LogsViewModel
import ai.ciris.mobile.shared.viewmodels.MemoryViewModel
import ai.ciris.mobile.shared.viewmodels.RuntimeViewModel
import ai.ciris.mobile.shared.viewmodels.ServerConnectionViewModel
import ai.ciris.mobile.shared.viewmodels.ServicesViewModel
import ai.ciris.mobile.shared.viewmodels.SessionsViewModel
import ai.ciris.mobile.shared.viewmodels.SettingsViewModel
import ai.ciris.mobile.shared.viewmodels.SetupViewModel
import ai.ciris.mobile.shared.viewmodels.StartupPhase
import ai.ciris.mobile.shared.viewmodels.StartupViewModel
import ai.ciris.mobile.shared.viewmodels.NetworkViewModel
import ai.ciris.mobile.shared.viewmodels.SystemViewModel
import ai.ciris.mobile.shared.viewmodels.TelemetryViewModel
import ai.ciris.mobile.shared.viewmodels.UsersViewModel
import ai.ciris.mobile.shared.viewmodels.WiseAuthorityViewModel
import ai.ciris.mobile.shared.viewmodels.TicketsViewModel
import ai.ciris.mobile.shared.viewmodels.SchedulerViewModel
import ai.ciris.mobile.shared.viewmodels.ToolsViewModel
import ai.ciris.mobile.shared.viewmodels.EnvironmentInfoViewModel
import ai.ciris.mobile.shared.viewmodels.DataManagementViewModel
import ai.ciris.mobile.shared.viewmodels.LLMSettingsViewModel
import ai.ciris.mobile.shared.viewmodels.SkillImportViewModel
import ai.ciris.mobile.shared.viewmodels.SkillStudioViewModel
import ai.ciris.mobile.shared.viewmodels.ContactsViewModel
import ai.ciris.mobile.shared.ui.screens.graph.GraphMemoryScreen
import ai.ciris.mobile.shared.ui.screens.SkillStudioScreen
import ai.ciris.mobile.shared.ui.theme.BrightnessPreference
import ai.ciris.mobile.shared.ui.theme.ColorTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.ui.theme.Ground
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ExitToApp
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CoroutineScope

/**
 * Main CIRIS app entry point
 * Shared across Android and iOS
 *
 * Navigation flow:
 * 1. StartupScreen (22 service lights, Python init)
 * 2. Check first-run status via /v1/setup/status
 * 3. If first-run: LoginScreen -> SetupScreen (wizard)
 * 4. InteractScreen (main chat interface)
 * 5. SettingsScreen (accessible from top bar)
 */
/**
 * Callback interface for native OAuth Sign-In (Google on Android, Apple on iOS)
 * Platform implementations provide actual SDK integration
 */
interface NativeSignInCallback {
    /**
     * Request interactive sign-in (shows UI).
     * Named onGoogleSignInRequested for backward compatibility with existing Android code.
     *
     * @param forceAccountChooser When true, clear any cached credential
     *   selection (Android: `CredentialManager.clearCredentialState()`,
     *   iOS: equivalent on the Apple/Google SDK in use) before launching
     *   the request so the user sees the full account picker instead of
     *   the auto-resumed last-account. Used by the 2.9.2 personal-install
     *   observer-blocked recovery flow.
     */
    fun onGoogleSignInRequested(
        forceAccountChooser: Boolean = false,
        onResult: (NativeSignInResult) -> Unit,
    )

    /**
     * Attempt silent sign-in (no UI).
     * Returns a fresh token if user is already signed in, or signals that interactive login is needed.
     */
    fun onSilentSignInRequested(onResult: (NativeSignInResult) -> Unit)
}

/**
 * Callback interface for Play Integrity / App Attest device attestation.
 * Android implements with Google Play Integrity API.
 * iOS implements with App Attest (placeholder).
 */
interface DeviceAttestationCallback {
    /**
     * Request device attestation.
     * @param onResult Callback with attestation result
     */
    fun onDeviceAttestationRequested(onResult: (DeviceAttestationResult) -> Unit)
}

/**
 * Result of device attestation (Play Integrity on Android, App Attest on iOS)
 */
sealed class DeviceAttestationResult {
    data class Success(
        val verified: Boolean,
        val verdict: String,  // e.g., "MEETS_STRONG_INTEGRITY", "MEETS_DEVICE_INTEGRITY"
        val meetsStrongIntegrity: Boolean = false,
        val meetsDeviceIntegrity: Boolean = false,
        val meetsBasicIntegrity: Boolean = false
    ) : DeviceAttestationResult()

    data class Error(val message: String) : DeviceAttestationResult()
    object NotSupported : DeviceAttestationResult()
}

/**
 * Result of native OAuth Sign-In attempt (Google on Android, Apple on iOS)
 */
sealed class NativeSignInResult {
    data class Success(
        val idToken: String,
        val userId: String,
        val email: String?,
        val displayName: String?,
        val provider: String  // "google" or "apple"
    ) : NativeSignInResult()

    data class Error(val message: String) : NativeSignInResult()
    object Cancelled : NativeSignInResult()
}

// Backward compatibility aliases for Android
typealias GoogleSignInCallback = NativeSignInCallback
typealias GoogleSignInResult = NativeSignInResult

// Apple Sign-In alias for iOS
typealias AppleSignInCallback = NativeSignInCallback
typealias AppleSignInResult = NativeSignInResult

/**
 * Legacy callback interface for Google Sign-In (deprecated, use NativeSignInCallback)
 * Kept for backward compatibility with existing Android code
 */
@Deprecated("Use NativeSignInCallback instead", ReplaceWith("NativeSignInCallback"))
interface LegacyGoogleSignInCallback {
    /**
     * Request interactive Google Sign-In (shows UI).
     */
    fun onGoogleSignInRequested(
        forceAccountChooser: Boolean = false,
        onResult: (NativeSignInResult) -> Unit,
    )

    /**
     * Attempt silent sign-in (no UI).
     * Returns a fresh token if user is already signed in, or signals that interactive login is needed.
     */
    fun onSilentSignInRequested(onResult: (NativeSignInResult) -> Unit)
}

/**
 * Product information for in-app purchases
 */
data class ProductInfo(
    val id: String,
    val displayName: String,
    val description: String,
    val displayPrice: String,
    val price: Double
)

/**
 * Callback interface for launching in-app purchases
 * Platform implementations provide actual store integration (Google Play, App Store)
 */
interface PurchaseLauncher {
    /**
     * Launch the native purchase flow for a product.
     * @param productId The product ID to purchase (e.g., "credits_100")
     */
    fun launchPurchase(productId: String)

    /**
     * Launch the native purchase flow with auth token (for iOS StoreKit).
     * @param productId The product ID to purchase
     * @param authToken The OAuth token for billing verification
     */
    fun launchPurchaseWithAuth(productId: String, authToken: String) {
        // Default implementation falls back to launchPurchase
        launchPurchase(productId)
    }

    /**
     * Load available products from the store.
     * @param onResult Callback with list of available products
     */
    fun loadProducts(onResult: (List<ProductInfo>) -> Unit) {
        // Default: no products
        onResult(emptyList())
    }

    /**
     * Check if products are currently loading.
     */
    fun isLoading(): Boolean = false

    /**
     * Get current error message if any.
     */
    fun getErrorMessage(): String? = null

    /**
     * Set callback for purchase results.
     * Called by CIRISApp to receive purchase outcomes.
     */
    fun setOnPurchaseResult(callback: PurchaseResultCallback)
}

/**
 * Typed purchase errors for robust error handling and retry logic.
 */
sealed class PurchaseError {
    data class AuthRequired(val message: String = "Sign in required") : PurchaseError()
    data class TokenExpired(val message: String = "Session expired") : PurchaseError()
    data class ServerError(val statusCode: Int, val message: String) : PurchaseError()
    data class NetworkError(val message: String) : PurchaseError()
    data class StoreError(val message: String) : PurchaseError()

    fun toUserMessage(): String = when (this) {
        is AuthRequired -> "Please sign in to make purchases"
        is TokenExpired -> "Session expired. Please try your purchase again."
        is ServerError -> "Server error ($statusCode). Please try again."
        is NetworkError -> "Network error. Check your connection."
        is StoreError -> message
    }
}

/**
 * Result of a purchase attempt
 */
sealed class PurchaseResultType {
    data class Success(val creditsAdded: Int, val newBalance: Int) : PurchaseResultType()
    data class Error(val message: String, val errorType: PurchaseError? = null) : PurchaseResultType()
    object Cancelled : PurchaseResultType()
}

/**
 * Callback for purchase results
 */
fun interface PurchaseResultCallback {
    fun onResult(result: PurchaseResultType)
}

// GoogleSignInResult is now a typealias for NativeSignInResult (defined above)

@Composable
fun CIRISApp(
    accessToken: String,
    /**
     * NOT READ FOR ROUTES (CIRISServer#1041; server 0.7.4). Kept so every host still compiles.
     * The app sends every route, the AI assistant's included, to the node's read API at
     * [nodeBaseUrl]; the node forwards to a folded assistant what it does not serve itself.
     */
    @Suppress("UNUSED_PARAMETER")
    apiBaseUrl: String = "http://127.0.0.1:4243",
    /**
     * The **ciris-server node** read API (node base :4242 → HTTP :4243): the ONE base every route
     * goes to (CIRISServer#1041). An address on the AI assistant's port names the assistant, and
     * [ai.ciris.mobile.shared.platform.NodeRoutes.baseFor] turns it into its node on the same host.
     */
    nodeBaseUrl: String = CIRISApiClient.LOCAL_NODE_URL,
    pythonRuntime: PythonRuntime = createPythonRuntime(),
    secureStorage: SecureStorage = createSecureStorage(),
    envFileUpdater: EnvFileUpdater = createEnvFileUpdater(),
    googleSignInCallback: GoogleSignInCallback? = null,
    purchaseLauncher: PurchaseLauncher? = null,
    deviceAttestationCallback: DeviceAttestationCallback? = null,
    onTokenUpdated: ((String) -> Unit)? = null,
    isHAAddonMode: Boolean = false
) {
    val TAG = "CIRISApp"

    // Log callback state on every recomposition
    platformLog(TAG, "[INIT] CIRISApp composable invoked - googleSignInCallback=${if (googleSignInCallback != null) "PRESENT (${googleSignInCallback.hashCode()})" else "NULL"}")

    val coroutineScope = rememberCoroutineScope()
    // THE CLIENT LIVES WHERE THE VIEW MODELS THAT HOLD IT LIVE (CIRISClient#476). It was a `remember`, which
    // an Activity recreated for a configuration change (dark mode at dusk, a font size, a language) builds
    // again, while every `viewModel { X(apiClient) }` below is kept by the Activity's store with the client it
    // was built on. The new composition then renewed the stored session on ITS client (the node revokes the one
    // it renews), and every kept view model went on polling with the revoked one until the process ended.
    val apiClient = viewModel { ApiClientHolder(CIRISApiClient(nodeBaseUrl, accessToken)) }.client

    // ONE BASE FOR EVERY ROUTE: THE NODE'S READ API (CIRISServer#1041; the owner's decision of
    // 2026-12-19, server 0.7.4). Calls, chat, rooms, contacts, files, the call socket, the ring
    // stream, sign-in and the AI assistant's own routes all go to the node, which forwards to a
    // folded assistant what it does not serve. CIRISAgent's launcher names the assistant's :8080
    // as the node too; NodeRoutes turns that into the node on the same host. Read through this
    // State, never the parameter.
    val nodeRoutes = androidx.compose.runtime.rememberUpdatedState(
        ai.ciris.mobile.shared.platform.NodeRoutes.baseFor(nodeBaseUrl)
    )
    // An install with an AI assistant: the launcher named it. The node's merged health says so
    // too once it is read (clientMode, below); either is enough to require the forwarding feature.
    val assistantNamed = remember(nodeBaseUrl) { ai.ciris.mobile.shared.platform.NodeRoutes.namesAssistant(nodeBaseUrl) }

    // WHICH BACKEND IS SERVING, read from the home's `.env` (CIRISClient#43).
    //
    // Before anything polls a port. On an install that recorded run-without-AI
    // the agent is gone and only the node on :4243 answers; every platform used
    // to assume :8080 because nothing ever called `resolveFrom`. Absent means
    // the agent, deliberately — that is where every install predating the flag
    // serves.
    // The owner's own name for their federation ID, kept on this device (PersonNames).
    LaunchedEffect(Unit) {
        ai.ciris.mobile.shared.ceg.PersonNames.learnOwnStored(
            secureStorage.get(ai.ciris.mobile.shared.ceg.PersonNames.OWN_STORE_KEY).getOrNull(),
        )
    }
    LaunchedEffect(Unit) {
        val endpoint = syncBackendFromEnv(envFileUpdater, apiClient)
        PlatformLogger.i(TAG, "[BACKEND] serving on :${endpoint.port}${endpoint.healthPath}")
    }

    // Start test automation server on non-desktop platforms (desktop starts it in Main.kt)
    LaunchedEffect(Unit) {
        if (!ai.ciris.mobile.shared.platform.isDesktop() && TestAutomation.isEnabled()) {
            PlatformLogger.i(TAG, "Test mode enabled on mobile — starting test automation server")
            ai.ciris.mobile.shared.platform.startTestAutomationServer()
        }
    }

    // Initialize localization manager for runtime language switching
    val resourceLoader = remember { createLocalizationResourceLoader() }
    val localizationManager = remember {
        LocalizationManager(coroutineScope, secureStorage, resourceLoader).also {
            LocalizationHelper.setManager(it)
        }
    }

    // Initialize localization on startup
    LaunchedEffect(Unit) {
        PlatformLogger.i(TAG, "Initializing localization...")
        localizationManager.initialize()
    }

    // Track the current auth token - will be updated after login/setup
    var currentAccessToken by remember { mutableStateOf<String?>(null) }

    // Sync language changes to backend when user is authenticated
    // Track the previous language to detect actual changes (not initial load)
    var previousLanguage by remember { mutableStateOf<String?>(null) }
    val currentLanguage by localizationManager.currentLanguage.collectAsState()

    val hasExplicitLanguage by localizationManager.hasExplicitLanguageSelection.collectAsState()

    LaunchedEffect(currentLanguage, currentAccessToken) {
        // Only sync if:
        // 1. We have a valid token (user is authenticated)
        // 2. This is a real change (not initial load)
        // 3. The language was explicitly selected by user (not temporary rotation)
        if (currentAccessToken != null && previousLanguage != null && previousLanguage != currentLanguage && hasExplicitLanguage) {
            PlatformLogger.i(TAG, "Language changed from $previousLanguage to $currentLanguage, syncing to backend...")
            try {
                val success = apiClient.updateUserLanguage(currentLanguage)
                if (success) {
                    PlatformLogger.i(TAG, "Language synced to backend successfully: $currentLanguage")
                } else {
                    PlatformLogger.w(TAG, "Failed to sync language to backend")
                }
            } catch (e: Exception) {
                PlatformLogger.e(TAG, "Error syncing language to backend: ${e.message}")
            }
        }
        // Always update previous language after processing
        previousLanguage = currentLanguage
    }

    // ─── The ONE node-vs-agent gate ──────────────────────────────────────────
    // Universal client: the same app runs against either a bare ciris-server
    // NODE (no brain) or a full CIRIS AGENT. clientMode is the single source of
    // truth — derived ONCE from the /v1/system/health capability probe (AGENT iff the
    // server reports a cognitive_state / a non-empty agent service map; else
    // NODE) and read everywhere that must branch (the 22 cognitive service
    // lights, "agent" wording, the WORK-state wait). null = not probed yet.
    // nodeVersion drives the non-blocking version-mismatch banner.
    var clientMode by remember { mutableStateOf<ai.ciris.mobile.shared.models.ClientMode?>(null) }
    /**
     * Is a brain folded here and answering — regardless of whether it is
     * configured yet. `null` until the first probe answers; see [setupHasAgent].
     */
    var brainPresent by remember { mutableStateOf<Boolean?>(null) }
    var nodeVersion by remember { mutableStateOf<String?>(null) }
    // Functions, not vals: a val is the value at the render that read it, and the
    // startup coroutine (LaunchedEffect(phase)) outlives that render. It cleared
    // and re-probed clientMode itself, then still read the copies from before:
    // "No agent to wait for (clientMode=AGENT)" and a landing on Contacts with the
    // agent up (CIRISAgent 2.20 five-platform run 42746576678). Reading the state
    // at the moment of the decision is the only answer that cannot be stale.
    fun isAgentMode(): Boolean = clientMode?.isAgent ?: true  // default to agent wording until probed
    // The landing surface, from the PROBE (CIRISServer#479). Deliberately NOT
    // `isAgentMode`: that one defaults to agent so copy reads naturally before
    // the probe lands, while the LANDING must default to the node surface —
    // opening on a chat with no brain behind it is the worse wrong guess.
    // Under the destinations shell the app opens on Chats, with an AI assistant and without (CSD-149 §2.2).
    fun homeTarget(): Screen =
        if (shellIsDestinations()) firstPage(ShellDestination.CHATS) else homeScreen(hasAgent = clientMode?.isAgent ?: false)
    /**
     * Should the WORK-STATE WAIT run — the three 150 × 200 ms polls for a
     * cognitive state (CIRISClient#48).
     *
     * Deliberately NOT [isAgentMode], for the same reason [homeTarget] is not,
     * and the cost of conflating them was measured: `isAgentMode` defaults to
     * AGENT so copy reads naturally before the probe lands, and that default
     * leaked into CONTROL FLOW. On a run-without-AI install the gate is still
     * unprobed at login, so `!isAgentMode` never fired, and the client polled
     * `getSystemStatus()` for a cognitive state on a bare node for the loop's
     * full 30-second budget before composing Interact — 34.1 s on linux, 36.1 on
     * macOS, 40.1 on Windows, against a credential login that had already
     * SUCCEEDED in ~200 ms.
     *
     * One identifier answering two questions is the same defect as the one that
     * opened #48, where `nodeBaseUrl` resolved from `CIRIS_API_URL`. Wording may
     * guess; a wait may not. **Not probed yet is not a reason to wait for a
     * brain** — if the gate later says AGENT the surfaces light up then, which
     * is what `clientMode == null` has always meant.
     */
    fun shouldWaitForAgent(): Boolean = ai.ciris.mobile.shared.models.shouldWaitForAgent(clientMode)

    // Navigation state
    var currentScreen by remember { mutableStateOf<Screen>(Screen.Startup) }
    // A screen recreated while the process lived (CIRISClient#459). `currentScreen`
    // is this composition's; the process keeps the route (ScreenResume). What it
    // held when this composition began is where the person was. The first landing
    // spends it, so a later pass through Startup lands where a start lands.
    var heldAtCreation by remember { mutableStateOf(ScreenResume.held) }
    var landed by remember { mutableStateOf(false) }
    LaunchedEffect(currentScreen) {
        ScreenResume.held = heldAfter(ScreenResume.held, currentScreen, landed)
        if (currentScreen != Screen.Startup) {
            landed = true
            heldAtCreation = null
        }
    }
    // Once signed in, the owner's own name is read from the node (0.6.7) or stated to it once.
    val pastSignIn = currentScreen != Screen.Startup && currentScreen != Screen.Login && currentScreen != Screen.Setup
    LaunchedEffect(pastSignIn) {
        if (pastSignIn) ai.ciris.mobile.shared.ceg.OwnNameSync.run(apiClient)
    }

    // Picker flow: when the user taps "Choose from Contacts" in Delegations,
    // we navigate to Contacts in picker mode and stash the result here so the
    // Delegations screen can consume it when the user presses back.
    var contactsPickerSourceScreen by remember { mutableStateOf<Screen?>(null) }
    var pickedDelegationKeyId by remember { mutableStateOf<String?>(null) }

    // Add-Federation-ID (catch-up) return target + one-shot guard. The guided
    // AddFederationIdScreen is reached two ways: manually from Manage Nodes
    // (return there) and auto-presented after login for a legacy owner with no
    // fed-ID (return to Interact). [addFederationIdReturnScreen] records which,
    // and [fedIdCatchupPrompted] makes the auto-present fire at most once per
    // session so returning to Interact doesn't re-trigger it.
    var addFederationIdReturnScreen by remember { mutableStateOf<Screen>(Screen.ManageNodes) }
    var fedIdCatchupPrompted by remember { mutableStateOf(false) }

    // `/screen` is reported from INSIDE the screen host (ReportComposedScreen in
    // mainScreenContent), not from here. A LaunchedEffect on `currentScreen`
    // reported the navigation intent, which said Setup while StartupScreen was
    // composed (CIRISClient#149).

    // Publish the node-vs-agent gate to test automation.
    //
    // A walk-test cannot assert this from the element tree without asserting
    // the layout instead of the gate -- it would pass a client that draws agent
    // affordances against a bare node. `null` is published as "unset" rather
    // than defaulted to NODE, because undetermined (a folded brain that is not
    // answering) is a distinct state the client must retry out of, and a
    // harness that cannot see it cannot catch a client that latches.
    LaunchedEffect(clientMode, nodeRoutes.value) {
        ai.ciris.mobile.shared.testing.TestAutomationState.clientMode = clientMode?.name ?: "unset"
        ai.ciris.mobile.shared.testing.TestAutomationState.nodeUrl = nodeRoutes.value
    }


    // Handle system back button - navigate back to appropriate parent screen
    // homeTarget (the probed landing), not Screen.Interact: on the node client the landing surface is
    // Contacts, and a back press there must fall through to the platform (leave
    // the app) rather than navigating to a screen that is not in the sidebar.
    PlatformBackHandler(enabled = currentScreen !is Screen.Startup && currentScreen != homeTarget()) {
        currentScreen = when (currentScreen) {
            // Login/Setup flow - don't go back, let user complete the flow
            is Screen.Login, is Screen.Setup, is Screen.MeshUpgraded -> currentScreen

            // GraphMemory goes back to Memory list
            is Screen.GraphMemory -> Screen.Memory

            // Add Federation ID (catch-up) goes back to its origin: Manage Nodes
            // for the manual entry, Interact for the post-login auto-present.
            is Screen.AddFederationId -> addFederationIdReturnScreen

            is Screen.VizSettings -> Screen.Settings

            // Federation sub-screens (reached from Global Commons hub tiles) go
            // back to the Global Commons layer hub. Phase B (2026-05-31): retarget
            // from Screen.Network → Screen.LayerGlobalCommons.
            is Screen.NetworkIdentity,
            is Screen.NetworkTrustGraph,
            is Screen.NetworkPeers,
            is Screen.NetworkInterfaces,
            is Screen.NetworkPaths,
            is Screen.NetworkAnnounces,
            is Screen.NetworkQueue,
            is Screen.NetworkDiagnostics,
            is Screen.NetworkContent -> Screen.LayerGlobalCommons
            // Peer detail (parameterised) goes back to the peer list, not the hub
            is Screen.NetworkPeerDetail -> Screen.NetworkPeers

            // Contacts goes back to the picker source (Delegations) or home
            is Screen.Contacts -> {
                val src = contactsPickerSourceScreen
                contactsPickerSourceScreen = null
                src ?: homeTarget()
            }

            // A chat goes back to where it was opened from: the contact list, or
            // a circle's Chats tab (CSD-091). Never hard-coded to Contacts.
            is Screen.UserChat -> (currentScreen as Screen.UserChat).from ?: Screen.Contacts
            is Screen.Call -> (currentScreen as Screen.Call).room
            is Screen.RemoteNode -> Screen.MyDevices

            // Everything the tree places answers for itself, so the button and
            // the shell's arrow cannot drift apart when a card moves.
            else -> placedBackTarget(currentScreen, clientMode?.isAgent ?: false) ?: homeTarget()
        }
    }

    // First-run detection state
    var isFirstRun by remember { mutableStateOf<Boolean?>(null) }
    // The brain says it still needs setup and holds no config. Drives ClientMode.NODE
    // (see the gate below) and the "set up the agent" entry point in Settings, which
    // is the ONLY way out of node mode into a configured agent.
    var brainUnconfigured by remember { mutableStateOf(false) }
    var checkingFirstRun by remember { mutableStateOf(false) }

    // Post-setup RECONFIGURING hold. After /v1/setup/complete the runtime
    // reloads and the node-fold takes a while to rebind :4243, so the local
    // node is transiently DOWN. While this is set the startup / first-run /
    // Interact-poll logic must hold ONE stable "reconfiguring" state (re-poll
    // node reachability + ownership) instead of bouncing
    // Setup↔Startup↔Interact↔Login for minutes. Cleared once we land on
    // Login/Setup, or the rebind times out.
    var reconfiguring by remember { mutableStateOf(false) }
    // The pass after the wizard, from Apply's end until Startup is left or fails: the Setup arm's hold and Startup
    // draw it as the wizard's last step carried on, on the person's ground, and not as a cold start (StartupScreen
    // `afterSetup`). Unlike `reconfiguring` it is not released when the hold is moot: the launch's own checks run in
    // this pass too.
    var startupAfterSetup by remember { mutableStateOf(false) }
    // NODE VENDOR DRIFT #25 (restored after the 2.9.28 re-vendor dropped it):
    // setup just completed and the node restarted — drives the login banner.
    var justCompletedSetup by remember { mutableStateOf(false) }
    // CIRISClient#408: why Login shows after a setup that ended with no owner session here (a bundle key).
    var setupNoticeKey by remember { mutableStateOf<String?>(null) }

    // Login state
    var isLoginLoading by remember { mutableStateOf(false) }
    var loginStatusMessage by remember { mutableStateOf<String?>(null) }
    var loginErrorMessage by remember { mutableStateOf<String?>(null) }

    // 2.9.2 personal-install owner-hint recovery state. ownerHint is
    // refreshed lazily — once via GET /v1/auth/owner-hint when the
    // Login screen first renders, then again from the 403 detail body
    // if a sign-in attempt fails with auth_personal_install_observer_
    // blocked. observerBlocked = true means render the structured
    // recovery card instead of the small red error line.
    var ownerHint by remember { mutableStateOf<ai.ciris.mobile.shared.models.OwnerHint?>(null) }
    var observerBlocked by remember { mutableStateOf(false) }

    // Federation-ID-first startup. The owner's federation identity lives in this
    // device's LOCAL node (its keyring/substrate), NOT the app — the app holds no
    // keys and signs nothing. We probe the LOCAL node at launch:
    //  - present → Login offers "Sign in as <key_id>"
    //  - absent  → Login offers "Create a new federation ID" (the wizard's
    //              FEDERATION_IDENTITY_SETUP step drives the local node).
    // federationProbed gates rendering so the Login section only appears once we
    // actually know which case we're in.
    var federationIdentityKeyId by remember { mutableStateOf<String?>(null) }
    var federationProbed by remember { mutableStateOf(false) }
    // Bumped when Login is shown while the node has not answered; restarts
    // both node probes below (CIRISClient#254).
    var nodeReprobeEpoch by remember { mutableStateOf(0) }
    LaunchedEffect(nodeReprobeEpoch) {
        // Three outcomes, not two. A probe that could not REACH the node has
        // learned nothing, and "nothing" must not render as "no identity". Only
        // a probe that got an answer sets federationProbed, so an unreachable
        // node renders no section at all, rather than inviting the owner to
        // create an identity they already have.
        //
        // AND ASKED AGAIN UNTIL IT ANSWERS (CIRISClient#254). A cold launch on
        // a slow phone composes Login before the node binds; probing once left
        // a healthy, unclaimed node with no claim section for good.
        var lastLine: String? = null
        ai.ciris.mobile.shared.api.NodeReprobe.untilAnswered<ai.ciris.mobile.shared.api.FederationProbe>(
            answered = { it.reached },
            onResult = { probe ->
                // A transient miss never hides a section an earlier answer drew.
                if (probe.reached || !federationProbed) {
                    federationIdentityKeyId = probe.keyId
                    federationProbed = probe.reached
                }
                val line = "[INFO][federation] startup probe: " + when {
                    !probe.reached -> "node unreachable — no federation section rendered (will ask again)"
                    probe.keyId != null -> "owner identity key_id=${probe.keyId}"
                    else -> "reached the node; owner has no federation identity yet"
                }
                if (line != lastLine) platformLog(TAG, line)
                lastLine = line
            },
        ) { apiClient.probeFederationIdentity() }
    }

    // OAuth auth state for token exchange after setup (works for both Google and Apple)
    var pendingIdToken by remember { mutableStateOf<String?>(null) }
    var pendingUserId by remember { mutableStateOf<String?>(null) }
    var pendingProvider by remember { mutableStateOf("apple") } // Default to apple on iOS

    // Token Manager for handling token refresh
    val tokenManager = remember {
        TokenManager(coroutineScope).also { TokenManager.setShared(it) }
    }

    // Track when CIRIS token exchange completes after silent refresh
    var tokenExchangeComplete by remember { mutableStateOf(false) }

    // ─── Sign in once, on a phone (CIRISClient#386, #387, #388) ──────────────
    // The device setting "Require sign-in every time", and the decisions that
    // read it, live in auth/SignInLock.kt. Desktop, web and a phone pointed at
    // a node on another machine read it as fixed ON, which keeps their sign-in
    // exactly as it was.
    val signInLock = remember {
        ai.ciris.mobile.shared.auth.SignInLock(
            store = secureStorage.asSignInLockStore(),
            platform = ai.ciris.mobile.shared.platform.getPlatform(),
            nodeIsLocal = ai.ciris.mobile.shared.platform.isLoopbackUrl(nodeBaseUrl),
            // A computer whose node is on it signs in once too (#407), where the
            // kept session is this account's alone.
            storeIsPrivate = ai.ciris.mobile.shared.platform.sessionStoreIsPrivate(),
        ).also { ai.ciris.mobile.shared.auth.SignInLock.setShared(it) }
    }
    // Keep a live node session from lapsing while the app is used (SessionRenewal),
    // at the client's base: the server that minted the session renews it.
    val sessionRenewal = remember {
        ai.ciris.mobile.shared.auth.SessionRenewal(refresh = { token -> apiClient.refreshSession(token) })
    }
    // Stay signed in (CIRISClient#436, CIRISServer#992): a 90-day remember token, kept in secure storage, asked
    // for after every session and traded for a session at launch before the sign-in screen. Only where the
    // person signs in once; an older node (404) changes nothing.
    val staySignedIn = remember {
        ai.ciris.mobile.shared.auth.StaySignedIn(
            routes = object : ai.ciris.mobile.shared.auth.RememberRoutes {
                override suspend fun remember(bearer: String) = apiClient.issueRememberToken(bearer)
                override suspend fun session(rememberToken: String) = apiClient.sessionFromRememberToken(rememberToken)
                override suspend fun forget(rememberToken: String, bearer: String?) = apiClient.forgetRememberToken(rememberToken, bearer)
            },
            store = secureStorage.asRememberStore(),
            // Per machine: never against a node reached over the network (the routes are loopback only).
            allowed = {
                signInLock.state.value.signInOnce && ai.ciris.mobile.shared.platform.isLoopbackUrl(apiClient.baseUrl)
            },
            gate = {
                ai.ciris.mobile.shared.auth.authRouteGate(
                    apiClient.getSigninState(apiClient.baseUrl), ai.ciris.mobile.shared.auth.OwnerSigninRoute.REMEMBER,
                )
            },
            log = { platformLog(TAG, "[INFO][auth] $it") },
        )
    }
    // After ANY session is adopted (claim, add-device, password, a provider sign-in that reached the owner, a
    // resume, a renewal): one place, keyed on the session this composition holds, so no sign-in path can miss it.
    LaunchedEffect(currentAccessToken) {
        currentAccessToken?.let { staySignedIn.afterSession(it) }
    }
    // The sign-in sheet: open with a reason, null when closed. Drawn over the app
    // (never over Login or the wizard) next to the other global sheets below.
    var signInSheetReason by remember { mutableStateOf<ai.ciris.mobile.shared.auth.SignInSheetReason?>(null) }
    var signInSheetBusy by remember { mutableStateOf(false) }
    var signInSheetStatus by remember { mutableStateOf<String?>(null) }
    var signInSheetError by remember { mutableStateOf<String?>(null) }
    // Hold a session: on the client, in this composition, in secure storage, and
    // for MainActivity's BillingManager — the four places every sign-in path sets.
    val adoptSession: suspend (String) -> Unit = { token ->
        apiClient.setAccessToken(token)
        currentAccessToken = token
        onTokenUpdated?.invoke(token)
        secureStorage.saveAccessToken(token)
            .onFailure { e -> PlatformLogger.w(TAG, "[auth] could not keep the session in secure storage: ${e.message}") }
    }
    // AN ENDED SESSION IS REPLACED WHILE THE APP RUNS (CIRISClient#443). The launch traded the remember token
    // for a session; a session that ended later (an owner session lives a day) showed "invalid or expired"
    // until the app was relaunched. The API client's gate now asks for the same exchange on a 401 for the
    // session it holds: once, single-flight, then the request is sent again once. It calls
    // staySignedIn.launchSession() itself, the call the launch makes, so the launch's rules are this path's
    // rules (only a session the node refuses on /v1/auth/me, sign in once, a loopback node,
    // `owner_signin.remember` offered), and the session is held the way the launch holds one. A dead
    // remember token is cleared there; the session's own 401 path then shows the sign-in, as at launch.
    val adoptSessionNow by androidx.compose.runtime.rememberUpdatedState(adoptSession)
    DisposableEffect(apiClient, staySignedIn) {
        apiClient.sessionGate.recovery = ai.ciris.mobile.shared.auth.SessionRecovery(
            launch = { refused -> staySignedIn.launchSession(refused) { t -> apiClient.sessionLiveness(t) } },
            adopt = { session ->
                withContext(Dispatchers.Main) {
                    platformLog(TAG, "[INFO][auth] stay signed in: the session ended while the app was running; a new one from the remember token, no sign-in")
                    adoptSessionNow(session)
                    sessionRenewal.onFreshSession()
                    tokenManager.clearInteractiveLoginNeeded()
                }
            },
            ended = { reasonId ->
                platformLog(TAG, "[INFO][auth] stay signed in: the session ended and the remember token is dead ($reasonId): sign in")
                tokenManager.on401Error()
            },
        )
        onDispose { apiClient.sessionGate.recovery = null }
    }
    // A provider sign-in on a claimed node NEVER silently replaces the owner's session (CIRISClient#436): an
    // Observer session while this device keeps the owner's session or remember token is not stored; the caller
    // shows SIGNIN_NOT_LINKED_KEY. A guard for nodes before CIRISServer#992, which answer the owner directly.
    val providerSessionNotLinked: suspend (String?) -> Boolean = { role ->
        val ownerHeld = staySignedIn.holdsRemembered() || !secureStorage.getAccessToken().getOrNull().isNullOrBlank()
        val verdict = ai.ciris.mobile.shared.auth.providerSignInVerdict(role, nodeClaimed = isFirstRun == false, ownerHeld = ownerHeld)
        if (verdict == ai.ciris.mobile.shared.auth.ProviderSignInVerdict.NOT_LINKED) {
            platformLog(TAG, "[WARN][auth] a provider sign-in reached a non-owner (role=$role) on a claimed node; the owner's session is kept, not replaced")
        }
        verdict == ai.ciris.mobile.shared.auth.ProviderSignInVerdict.NOT_LINKED
    }
    // Where a launch lands, from auth's one decision (launchRoute).
    fun launchScreenFor(route: ai.ciris.mobile.shared.auth.LaunchRoute): Screen = when (route) {
        ai.ciris.mobile.shared.auth.LaunchRoute.LOGIN -> Screen.Login
        ai.ciris.mobile.shared.auth.LaunchRoute.HOME -> homeTarget()
        ai.ciris.mobile.shared.auth.LaunchRoute.HOME_WITH_SIGN_IN_SHEET -> {
            platformLog(TAG, "[INFO][auth] the node ended the session and nothing renewed it — home, with the sign-in sheet")
            signInSheetReason = ai.ciris.mobile.shared.auth.sheetReasonFor(tokenManager.sessionEndReason.value)
            homeTarget()
        }
    }
    // A surface says the session ended (Interact's 401s, a banner's "sign in
    // again"). On a phone: the sheet if TokenManager already concluded so, else
    // let it conclude — it asks the server first and tries the silent path —
    // and its flag opens the sheet. Never the bare Login. True when handled.
    fun sessionEndedOnPhone(): Boolean {
        if (ai.ciris.mobile.shared.auth.sessionEndedDoor(signInLock.state.value) !=
            ai.ciris.mobile.shared.auth.SessionEndedDoor.SHEET
        ) return false
        if (tokenManager.needsInteractiveLogin.value) {
            signInSheetReason = ai.ciris.mobile.shared.auth.sheetReasonFor(tokenManager.sessionEndReason.value)
        } else {
            tokenManager.on401Error()
        }
        return true
    }
    // "Require sign-in every time" — the Security row on Settings and My Identity
    // (CIRISClient#387). Off takes one sign-in: the sheet confirms it.
    val requireSignInRow: @Composable () -> Unit = {
        val lockState by signInLock.state.collectAsState()
        ai.ciris.mobile.shared.ui.components.RequireSignInRow(
            state = lockState,
            onChange = { want ->
                coroutineScope.launch {
                    if (want) {
                        signInLock.turnOn()
                    } else if (signInLock.requestTurnOff() == ai.ciris.mobile.shared.auth.TurnOffAnswer.NEEDS_SIGN_IN) {
                        signInSheetError = null
                        signInSheetReason = ai.ciris.mobile.shared.auth.SignInSheetReason.CONFIRM_TURN_OFF
                    }
                }
            },
        )
    }
    // A 401 is believed only when the server that refused it refuses the
    // session held NOW — asked at the client's own base, where its 401s and
    // its sessions come from.
    LaunchedEffect(tokenManager) {
        tokenManager.setSessionCheck {
            val held = apiClient.getAccessToken()
            if (held.isNullOrBlank()) null else apiClient.sessionLiveness(held)
        }
    }

    // Set up silent sign-in callback
    LaunchedEffect(googleSignInCallback) {
        if (googleSignInCallback != null) {
            tokenManager.setSilentSignInCallback {
                // A password owner has no provider path: Google's silentSignIn
                // would answer for whatever account the phone holds, and the
                // exchange would sign this device in as that account.
                val method = ai.ciris.mobile.shared.models.SignInMethod.fromStored(
                    secureStorage.get(ai.ciris.mobile.shared.models.SignInMethod.STORAGE_KEY).getOrNull(),
                )
                if (!ai.ciris.mobile.shared.auth.providerSilentPathApplies(method)) {
                    SilentSignInResult.NeedsInteractiveLogin(4)
                } else {
                // This is called from a coroutine, but onSilentSignInRequested uses callbacks
                // We need to bridge the two. The mapping (including the iOS
                // host's APPLE_ID_REMOVED, CIRISClient#388) is auth/SessionSignIn.kt.
                kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
                    googleSignInCallback.onSilentSignInRequested { result ->
                        continuation.resumeWith(Result.success(ai.ciris.mobile.shared.auth.silentResultFromNative(result)))
                    }
                }
                }
            }

            // Set callback for when OAuth ID token is refreshed
            // IMPORTANT: The refreshed token is an OAuth ID token (Google or Apple), NOT a CIRIS access token
            // We need to exchange it with the CIRIS API to get an access token
            tokenManager.setOnTokenRefreshed { idToken, provider ->
                PlatformLogger.i(TAG, " OAuth ID token refreshed by TokenManager (provider=$provider), exchanging for CIRIS token")
                tokenExchangeComplete = false
                coroutineScope.launch {
                    try {
                        // Exchange OAuth ID token for CIRIS access token using correct provider
                        val authResponse = apiClient.nativeAuth(idToken, null, provider)
                        val cirisToken = authResponse.access_token
                        PlatformLogger.i(TAG, " Got CIRIS access token: ${cirisToken.take(8)}...${cirisToken.takeLast(4)}")

                        // Set the CIRIS token on the API client
                        apiClient.setAccessToken(cirisToken)
                        onTokenUpdated?.invoke(cirisToken) // Notify MainActivity for BillingManager
                        currentAccessToken = cirisToken
                        apiClient.logTokenState() // Debug: confirm token was set

                        // Save CIRIS token to secure storage (not the Google ID token!)
                        secureStorage.saveAccessToken(cirisToken)
                            .onSuccess { PlatformLogger.i(TAG, " Refreshed CIRIS token saved to secure storage") }
                            .onFailure { e -> PlatformLogger.w(TAG, " Failed to save refreshed CIRIS token: ${e.message}") }

                        // Update .env file with fresh OAuth ID token for billing
                        PlatformLogger.i(TAG, " Writing OAuth ID token to .env for Python billing...")
                        envFileUpdater.updateEnvWithToken(idToken)
                            .onSuccess { updated ->
                                if (updated) PlatformLogger.i(TAG, " .env updated, .config_reload signal written")
                            }
                            .onFailure { e -> PlatformLogger.e(TAG, " Failed to update .env: ${e.message}") }

                        // Wait for Python to detect .config_reload and reload .env
                        // ResourceMonitor checks every 1 second, so 1.5s should be sufficient
                        PlatformLogger.i(TAG, " Waiting 1.5s for Python to reload billing token...")
                        kotlinx.coroutines.delay(1500)
                        PlatformLogger.i(TAG, " Python reload wait complete")

                        tokenExchangeComplete = true
                    } catch (e: Exception) {
                        PlatformLogger.e(TAG, " Failed to exchange refreshed OAuth token: ${e::class.simpleName}: ${e.message}")
                        tokenExchangeComplete = true // Mark complete even on failure to unblock waiting code
                        // On failure, the user may need to re-authenticate
                    }
                }
            }

            // A silent refresh FOR BILLING writes the token where the agent reads it and trips
            // `.config_reload`: nothing else (CIRISClient#476). It used to take the session's path above, so
            // every billing ask (the agent's `.token_refresh_needed`, a 401 on the credits read) minted a new
            // session over the owner's with `POST /v1/auth/native/google`, without the check a sign-in gets
            // (providerSessionNotLinked), and a phone's launch did it twice in five seconds. The billing
            // credential is not the session (CSD-056, CIRISClient#171).
            tokenManager.setOnBillingTokenRefreshed { idToken, provider ->
                coroutineScope.launch {
                    envFileUpdater.updateEnvWithToken(idToken)
                        .onSuccess { platformLog(TAG, "[INFO][billing] fresh $provider ID token written to .env; .config_reload tripped; the session is untouched") }
                        .onFailure { e -> platformLog(TAG, "[ERROR][billing] could not write the fresh $provider ID token to .env: ${e.message}") }
                }
            }

            // THE BILLING TOKEN IS RENEWED AT LAUNCH WHEN IT IS ALREADY PAST ITS HOUR (CIRISClient#476), from
            // the token `.env` holds, as soon as the silent path exists and before the backend is asked
            // anything. It used to wait for the agent to be refused with it: thirteen seconds into WORK on the
            // phone, then up to ten more for the signal file to be seen. Quiet: where no silent path answers
            // (a password owner, Apple) nothing is raised here, and the agent's refusal decides as before.
            // The home is named a moment into the start on Android: `.env` is asked for until it reads, for ten
            // seconds, in this effect and on nobody's path.
            var rawEnv: String? = null
            for (attempt in 0 until 20) {
                rawEnv = runCatching { envFileUpdater.readRawEnv() }.getOrNull()
                if (rawEnv != null) break
                delay(500)
            }
            tokenManager.refreshBillingTokenIfStale(ai.ciris.mobile.shared.platform.TokenHandshake.billingTokenIn(rawEnv))
        }
    }

    // Monitor .token_refresh_needed signal from Python billing provider.
    // ONCE. This block was pasted twice, so every signal fired on401Error()
    // twice — half of the 127 "interactive login required" lines in
    // CIRISClient#59 were the same signal counted again.
    // Polls every 10 seconds (matches old Android TokenRefreshManager)
    //
    // AND AS A BILLING SIGNAL (CIRISClient#171). The agent writes this file
    // when the HOSTED PROXY rejects the provider ID token (`token_handshake.py
    // request_token_refresh`, reason "billing 401" / "proxy 401"). It says
    // nothing about the person's session with their own agent, and routing
    // it through on401Error() — the SESSION path — is how a Google token
    // that had passed its hour became "Your session is no longer valid".
    LaunchedEffect(Unit) {
        while (true) {
            // A file read every 10 s: it sleeps with the app (AppVisibility).
            ai.ciris.mobile.shared.platform.AppVisibility.awaitAwake()
            kotlinx.coroutines.delay(10_000)
            if (envFileUpdater.checkTokenRefreshSignal()) {
                PlatformLogger.i(TAG, "[TOKEN_HANDSHAKE] agent asked for a fresh billing token - triggering refresh")
                tokenManager.onBillingCredentialRejected()
            }
        }
    }

    // ViewModels
    // Cast to PythonRuntimeProtocol since actual implementations implement it
    val pythonRuntimeProtocol: PythonRuntimeProtocol = pythonRuntime as PythonRuntimeProtocol

    val startupViewModel: StartupViewModel = viewModel {
        StartupViewModel(pythonRuntimeProtocol, apiClient)
    }
    // SetupViewModel needs to survive configuration changes and app backgrounding
    // Pass apiClient to ensure proper base URL (especially in HA addon mode)
    // KEYED on the probe (CIRISServer#479): `viewModel {}` caches its instance,
    // so a VM built before the mode landed would keep the pre-probe answer for
    // the app's whole life — the exact staleness this conversion exists to end.
    // THE WIZARD'S QUESTION IS NOT THE POLLER GATE'S QUESTION.
    //
    // This was `clientMode?.isAgent ?: false`, and both halves were wrong for
    // setup (CIRISClient#21):
    //
    //   isAgent   demotes a folded brain that reports itself unconfigured — and
    //             on a first run it IS unconfigured, which is what the wizard
    //             exists to fix. So the gate said NODE, the wizard dropped the
    //             AI step, the brain stayed unconfigured, and the user reached
    //             chat to silence. The arm's own comment names the circularity:
    //             it was added because such a brain 503s `addLlmProvider`, "so
    //             the user could not configure an escape".
    //   ?: false  collapses "not probed yet" into "no brain", so the wizard
    //             composed its step list on a value that meant unknown. Same
    //             distinct-zeroes rule as CapabilityWire's null-versus-empty:
    //             could-not-determine must not become a definite answer.
    //
    // `brainPresent` is folded && reachable — is there a brain here to
    // configure — and null still means nobody has asked.
    // The first-run wizard's view model is built below, after `capsNow`: it reads the node's edition.
    val interactViewModel: InteractViewModel = viewModel {
        InteractViewModel(apiClient)
    }
    // Set device attestation callback so InteractViewModel can trigger Play Integrity at startup
    interactViewModel.setDeviceAttestationCallback(deviceAttestationCallback)
    // Observe language changes for pipeline label localization
    // This updates pipeline labels when localization becomes ready or language changes
    interactViewModel.observeLanguageChanges(localizationManager)
    val settingsViewModel: SettingsViewModel = viewModel {
        SettingsViewModel(secureStorage, apiClient, envFileUpdater)
    }
    // THE sign-out (CIRISClient#51): every control that signs out runs
    // signOut.now() — Settings', My Identity's, the desktop menu's, and My
    // things' (through its confirm). The token going null is what resets
    // consent, contacts and chat state below; see auth/SignOut.kt.
    val signOut = remember {
        ai.ciris.mobile.shared.auth.SignOut(
            stopChat = { interactViewModel.resetState() },
            logout = { done -> settingsViewModel.logout(done) },
            // The remember token is forgotten first (CIRISClient#436), with the session still live to vouch for it.
            forgetRemembered = { then ->
                coroutineScope.launch {
                    staySignedIn.forget(currentAccessToken)
                    then()
                }
            },
            toLogin = {
                PlatformLogger.i("CIRISApp", "[onLogout] Logout complete, navigating to Login")
                currentAccessToken = null
                currentScreen = Screen.Login
            },
        )
    }
    val llmSettingsViewModel: LLMSettingsViewModel = viewModel {
        LLMSettingsViewModel(apiClient)
    }
    val telemetryViewModel: TelemetryViewModel = viewModel {
        TelemetryViewModel(apiClient)
    }
    // The sign-in provider billing rides on. Desktop and Android sign in with
    // Google; iOS with Apple. Names the credential in the credits sentences.
    val billingProvider = if (isIOS()) "Apple" else "Google"
    val billingViewModel: BillingViewModel = viewModel {
        BillingViewModel(apiClient, nodeRoutes.value, billingProvider)
    }

    // THE ANSWER NOBODY COLLECTED (CIRISClient#59). TokenManager reaches the
    // right conclusion — "interactive login required" — and publishes it as
    // needsInteractiveLogin. No file in the client read it. So the knowledge
    // that a person had to sign in again died in a WARN line 127 times while
    // the status bar showed 0 credits for 25 hours against a balance of 398. Here
    // it goes to the two surfaces the person is actually looking at.
    //
    // TWO ANSWERS NOW (CIRISClient#171). needsInteractiveLogin is about the
    // SESSION and keeps its banner and its door (Login). billingCredentialStale
    // is about the token the agent spends at the hosted proxy; it renders as a
    // credits state with its own door, and never touches the session.
    LaunchedEffect(tokenManager) {
        tokenManager.needsInteractiveLogin.collect { needed ->
            if (needed) {
                platformLog(TAG, "[WARN][auth] session expired and no silent path — surfacing sign-in on Interact and Billing")
                interactViewModel.onSessionExpired()
                billingViewModel.onSessionExpired()
                // On a phone on its own node: one sheet over the app, never a
                // bare Login (CIRISClient#386). Elsewhere the banners keep
                // their door to Login, as before.
                if (ai.ciris.mobile.shared.auth.sessionEndedDoor(signInLock.state.value) ==
                    ai.ciris.mobile.shared.auth.SessionEndedDoor.SHEET &&
                    signInSheetReason != ai.ciris.mobile.shared.auth.SignInSheetReason.CONFIRM_TURN_OFF
                ) {
                    signInSheetReason = ai.ciris.mobile.shared.auth.sheetReasonFor(tokenManager.sessionEndReason.value)
                }
            } else {
                interactViewModel.onSessionRestored()
                billingViewModel.onSessionRestored()
                if (signInSheetReason != ai.ciris.mobile.shared.auth.SignInSheetReason.CONFIRM_TURN_OFF) {
                    signInSheetReason = null
                }
            }
        }
    }
    LaunchedEffect(tokenManager) {
        tokenManager.billingCredentialStale.collect { stale ->
            if (stale) {
                platformLog(TAG, "[WARN][billing] billing credential stale and no silent path — credits paused until a fresh $billingProvider sign-in")
                interactViewModel.onBillingCredentialStale()
                billingViewModel.onBillingCredentialStale()
            } else {
                interactViewModel.onBillingCredentialRefreshed()
                billingViewModel.onBillingCredentialRefreshed()
            }
        }
    }

    // THE DOOR FOR CREDITS (CIRISClient#172). Renew the billing credential
    // without touching the session. Android/iOS: the native picker, and the
    // TokenManager callback does the rest (exchange + .env, as the silent path
    // does). Desktop: the browser hand-off, whose id_token goes straight to
    // .env — the node discards Google's refresh_token, so there is no silent
    // path to build on (BillingCredentialRefresh.kt). One run at a time.
    var billingRefreshRunning by remember { mutableStateOf(false) }
    val refreshBillingCredential: () -> Unit = {
        if (billingRefreshRunning) {
            platformLog(TAG, "[INFO][billing] refresh already in flight — ignoring second tap")
        } else {
            billingRefreshRunning = true
            coroutineScope.launch {
                interactViewModel.onBillingRefreshStarted()
                billingViewModel.onBillingRefreshStarted()
                val outcome: BillingCredentialRefreshOutcome = try {
                    if (googleSignInCallback != null) {
                        platformLog(TAG, "[INFO][billing] native $billingProvider sign-in for a fresh billing token")
                        val picked = kotlinx.coroutines.suspendCancellableCoroutine<NativeSignInResult> { continuation ->
                            googleSignInCallback.onGoogleSignInRequested(forceAccountChooser = false) { result ->
                                continuation.resumeWith(Result.success(result))
                            }
                        }
                        when (picked) {
                            // Written to .env with .config_reload tripped, as on the silent path and on desktop.
                            // Not exchanged for a session: this door renews credits and leaves the session alone.
                            is NativeSignInResult.Success ->
                                ai.ciris.mobile.shared.auth.adoptBillingIdToken(picked.idToken, picked.provider, envFileUpdater, tokenManager).fold(
                                    onSuccess = { BillingCredentialRefreshOutcome.Refreshed },
                                    onFailure = { e -> BillingCredentialRefreshOutcome.WriteFailed(e.message ?: e::class.simpleName ?: "unknown") },
                                )
                            NativeSignInResult.Cancelled -> BillingCredentialRefreshOutcome.Cancelled
                            is NativeSignInResult.Error -> BillingCredentialRefreshOutcome.Failed(picked.message)
                        }
                    } else {
                        val nonce = newAppNonce()
                        val signInUrl = apiClient.oauthBrowserLoginUrl("google", nonce, nodeRoutes.value)
                        platformLog(TAG, "[INFO][billing] opening browser for a fresh billing token: $signInUrl")
                        if (!openUrlInBrowser(signInUrl)) {
                            platformLog(TAG, "[WARN][billing] no browser accepted the sign-in URL; open it by hand: $signInUrl")
                        }
                        refreshBillingCredentialFromBrowser(
                            signIn = {
                                collectBrowserSignIn(
                                    poll = { n, allowUnbound -> apiClient.pollOAuthHandoff(n, nodeRoutes.value, allowUnbound = allowUnbound) },
                                    nonce = nonce,
                                    log = { platformLog(TAG, "[INFO][billing] $it") },
                                )
                            },
                            envFileUpdater = envFileUpdater,
                            tokenManager = tokenManager,
                            log = { platformLog(TAG, "[INFO][billing] $it") },
                        )
                    }
                } catch (e: Exception) {
                    platformLog(TAG, "[ERROR][billing] refresh threw ${e::class.simpleName}: ${e.message}")
                    BillingCredentialRefreshOutcome.Failed(e.message ?: e::class.simpleName ?: "unknown")
                }
                if (outcome is BillingCredentialRefreshOutcome.Refreshed) {
                    // ResourceMonitor re-reads .env within ~1s of .config_reload;
                    // give it the same 1.5s every other write-through waits.
                    delay(1500)
                }
                interactViewModel.onBillingRefreshFinished()
                billingViewModel.onBillingRefreshFinished(outcome)
                billingRefreshRunning = false
            }
        }
    }
    val sessionsViewModel: SessionsViewModel = viewModel {
        SessionsViewModel(apiClient)
    }
    val adaptersViewModel: AdaptersViewModel = viewModel {
        AdaptersViewModel(apiClient, nodeRoutes.value)
    }
    val wiseAuthorityViewModel: WiseAuthorityViewModel = viewModel {
        // secureStorage persists the notification dedupe set, so restarting the
        // app does not re-announce approvals the operator has already seen.
        WiseAuthorityViewModel(apiClient, secureStorage)
    }

    // ── HITL approval watch (#938) ──────────────────────────────────────────
    // Runs for the whole authenticated session, NOT per-screen. This is what
    // lets the nav badge and the "new approval arrived" notification exist at
    // all: an approval gate the operator only discovers by navigating to its
    // screen is a silent denial-of-service on the agent. Stopped on logout so a
    // signed-out client isn't polling an endpoint it cannot authenticate to.
    // isHAAddonMode is part of the CONDITION and the KEY: in Home Assistant
    // add-on mode authentication is supplied by ingress headers and
    // currentAccessToken deliberately stays null, so keying on the token alone
    // meant HA operators never got the badge or a single approval notification
    // unless they happened to open the Wise Authority screen.
    // Proposal tickets are the agent's: on a node with no agent the watch does not ask for them.
    LaunchedEffect(clientMode) { wiseAuthorityViewModel.setAgentPresent(clientMode?.isAgent) }
    // A SHIPPED TEMPLATE'S BASE LINK IS APPROVED SILENTLY ON EVERY OWNER SESSION (CIRISClient#410):
    // launch, renewal and sign-in each set the token, so each looks once. The agent opens that
    // deferral at boot, after the claim on some nodes, where the claim-time fold saw nothing.
    val baseLinkFold = remember(apiClient) {
        ai.ciris.mobile.shared.approvals.BaseLinkFold(
            ai.ciris.mobile.shared.approvals.ClaimAnchor(ai.ciris.mobile.shared.approvals.CIRISApprovalsApi(apiClient)),
        )
    }
    LaunchedEffect(currentAccessToken, clientMode) {
        if (currentAccessToken != null && clientMode?.isAgent == true) {
            baseLinkFold.onOwnerSession(apiClient.baseUrl.trim().trimEnd('/'))
        }
    }
    LaunchedEffect(currentAccessToken, isHAAddonMode) {
        if (currentAccessToken != null || isHAAddonMode) {
            wiseAuthorityViewModel.startApprovalWatch()
        } else {
            wiseAuthorityViewModel.stopApprovalWatch()
        }
    }
    // The count of approvals waiting on the person; wave 2 puts it on the Decisions tab.
    val pendingApprovalCount by wiseAuthorityViewModel.pendingApprovalCount.collectAsState()

    val servicesViewModel: ServicesViewModel = viewModel {
        ServicesViewModel(apiClient)
    }
    val serverConnectionViewModel: ServerConnectionViewModel = viewModel {
        ServerConnectionViewModel(apiClient, pythonRuntime, secureStorage)
    }
    // Node switcher (change #1) + consent-objects (change #3a)
    val nodeSwitcherViewModel: NodeSwitcherViewModel = viewModel {
        NodeSwitcherViewModel(apiClient)
    }
    // NODE VENDOR DRIFT #28 (restored after the 2.9.28 re-vendor dropped it):
    // keep the node-vs-agent gate in step across node switches (CIRISServer#390).
    // The startup probe answered for the ORIGINAL node; a switch to a different
    // KIND of node otherwise left the whole UI — agent wording, the 22 cognitive
    // lights — branching on the stale verdict. The VM re-derives the mode against
    // the new node's merged health and publishes it here.
    val switchedMode by nodeSwitcherViewModel.switchedMode.collectAsState()
    LaunchedEffect(switchedMode) {
        switchedMode?.let { mode ->
            if (clientMode != mode) {
                platformLog(TAG, "[INFO][gate] clientMode re-derived on node switch → $mode")
                clientMode = mode
                startupViewModel.setClientMode(mode)
            }
        }
    }
    // WHAT THE ACTIVE NODE DECLARES IT CAN DO.
    //
    // Keyed on the ACTIVE PROFILE, not the `nodeBaseUrl` parameter.
    // `NodeSwitcherViewModel.switchTo` repoints `apiClient.baseUrl` and
    // `activeProfileId`; the CIRISApp parameter is fixed for the composition and
    // never moves. Keying on it meant the probe did not re-run on a switch and
    // the verify screen's per-node state never reset — so one registry's
    // registered/revoked verdict could be presented as the selected node's
    // answer (Codex, PR #20). The VM's own docs say it: reacting to
    // `activeProfile` is the screen's responsibility.
    //
    // This is the second time I have reached for the immutable parameter where
    // the mutable value was needed; the reset home resolution was the first.
    val activeProfileId by nodeSwitcherViewModel.activeProfileId.collectAsState()
    // ONLY AFTER AN EXPLICIT SWITCH. `reload()` synthesizes an initial profile
    // hard-coded to 127.0.0.1:4243, so preferring `activeProfile` outright
    // replaced the CONFIGURED node — the browser origin on wasm, CIRIS_NODE_URL
    // on desktop — with localhost when nobody had switched anything
    // (Codex, PR #20). The previous revision used a parameter that never
    // changes; this one used a default that was never chosen. Neither is "the
    // node in use", which is what the first profile id lets us tell apart.
    // A LATCH, NOT A COMPARISON. Inferring "did a switch happen" from
    // `activeProfileId != firstProfileId` makes switching away and BACK to the
    // first profile indistinguishable from never having switched — so the probe
    // restored the startup URL while `apiClient` pointed at the profile the
    // operator had just chosen (Codex, PR #20). Choosing the local profile
    // deliberately is a real choice and must be honoured as one.
    //
    // Once a switch has occurred the operator owns the selection, permanently.
    val firstProfileId = remember { mutableStateOf<String?>(null) }
    var hasSwitchedNode by remember { mutableStateOf(false) }
    LaunchedEffect(activeProfileId) {
        if (firstProfileId.value == null) {
            firstProfileId.value = activeProfileId
        } else if (activeProfileId != firstProfileId.value) {
            hasSwitchedNode = true
        }
    }
    val switched = hasSwitchedNode
    val effectiveNodeUrl = if (switched) {
        nodeSwitcherViewModel.activeProfile?.baseUrl?.takeIf { it.isNotBlank() }
            ?.let { ai.ciris.mobile.shared.platform.NodeRoutes.baseFor(it) } ?: nodeRoutes.value
    } else {
        nodeRoutes.value
    }

    // A phone pointed at a node on another machine keeps sign-in as it was
    // (CIRISClient#386): the setting reads fixed ON there.
    LaunchedEffect(effectiveNodeUrl) {
        signInLock.setNodeIsLocal(ai.ciris.mobile.shared.platform.isLoopbackUrl(effectiveNodeUrl))
    }

    // BACKGROUND AND BACK (CIRISClient#386, #387). With "Require sign-in every
    // time" on, more than SignInLock.BACKGROUND_GRACE_MS away shows Login; and
    // on a phone a live session is renewed on the way back so a day of use never
    // lets it lapse. Desktop and web: onForeground never answers true.
    val appLifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(appLifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> signInLock.onBackground()
                androidx.lifecycle.Lifecycle.Event.ON_START -> {
                    // The trust chip is read again on the way back (CIRISClient#456): a read that failed
                    // while the app was away is not what the person comes back to.
                    interactViewModel.onAppForeground()
                    if (signInLock.onForeground() && isSignedInSurface(currentScreen)) {
                        platformLog(TAG, "[INFO][auth] back after more than five minutes with sign-in every time on — Login")
                        signInSheetReason = null
                        currentScreen = Screen.Login
                    } else if (signInLock.state.value.changeable) {
                        coroutineScope.launch {
                            // Inside the client's gate (CIRISClient#455): the node revokes the session it
                            // renews, and a poll that crosses the swap waits for it and is sent again with
                            // the new one instead of showing a 401.
                            apiClient.sessionGate.settling {
                                sessionRenewal.renewIfDue(currentAccessToken)?.let { renewed ->
                                    platformLog(TAG, "[INFO][auth] session renewed on return to the foreground")
                                    adoptSession(renewed)
                                }
                            }
                        }
                    }
                }
                else -> Unit
            }
        }
        appLifecycle.addObserver(observer)
        onDispose { appLifecycle.removeObserver(observer) }
    }

    // A one-shot probe strands the UI: UNREACHABLE and UNDETERMINED are both
    // transient, the copy tells the operator to try again, and nothing could.
    var capabilityProbeAttempt by remember { mutableStateOf(0) }
    var nodeCapabilities by remember(effectiveNodeUrl) {
        mutableStateOf(ai.ciris.mobile.shared.models.capability.NodeCapabilities.UNREACHABLE)
    }
    // What a view model reads the node through. `nodeCapabilities` above is a NEW state each time the
    // node URL changes, and a `viewModel { }` lambda is built once: one that read it directly would
    // keep the FIRST node's edition after a switch and send a 0.5 request to a 0.6 node.
    val capsNow = androidx.compose.runtime.rememberUpdatedState(nodeCapabilities)
    // THE REQUIREMENT, BY FEATURE (CIRISServer#1041; server 0.7.4). Every route goes to the node, so on
    // an install with an AI assistant the node must forward the assistant's routes. One whose node
    // does not is refused below, before anything is drawn, rather than half-working.
    val agentRoutesGate = ai.ciris.mobile.shared.platform.NodeRoutes.gate(
        assistantInstalled = (assistantNamed && !switched) || clientMode?.isAgent == true || brainPresent == true,
        caps = nodeCapabilities,
    )
    LaunchedEffect(agentRoutesGate) {
        if (agentRoutesGate == ai.ciris.mobile.shared.platform.NodeRoutes.Gate.NODE_TOO_OLD) {
            platformLog(
                TAG,
                "[WARN][node-too-old] ${nodeRoutes.value} does not name " +
                    "${ai.ciris.mobile.shared.models.capability.Capability.NODE_FORWARDS_AGENT_ROUTES} on an install " +
                    "with an AI assistant: node v${nodeVersion ?: "unknown"}, app v${ai.ciris.mobile.shared.models.CLIENT_VERSION}",
            )
        }
    }
    val setupHasAgent = brainPresent == true
    val setupViewModel: SetupViewModel =
        viewModel(key = "setup-$setupHasAgent") {
            SetupViewModel(
                apiClient,
                setupHasAgent,
                // "Local communities near you": the answer is kept on this device only and sent nowhere.
                localCommunityIntentStore = ai.ciris.mobile.shared.viewmodels.LocalCommunityIntentStore.stored(secureStorage),
                // "Require sign-in every time", kept on this device when Apply starts (auth/SignInLock).
                signInLockChooser = { ai.ciris.mobile.shared.auth.SignInLock.shared?.chooseAtFirstRun(it) },
                // The node's edition, for the under-18 request and scoring. Production never passed it, so the
                // request always read UNKNOWN and sent nothing (CIRISClient#378).
                nodeEditionProvider = { capsNow.value.edition },
                // THE HAND-OFF IS RECORDED WHEN SETUP LANDS, NOT WHEN APPLY FINISHES (CIRISClient#434).
                // onSetupComplete below runs only once every Apply item has settled, and the base-link
                // anchor after the agent's setup looked for 60 s on the port the agent had just closed.
                // So with CIRIS_NODE_URL pinned to :8080 the hand-off was never recorded, reconcileLocalNode
                // had nothing to follow, and the supervisor revived :8080 in a loop (run 49050096091).
                onAgentSetupLanded = {
                    val endpoint = syncBackendFromEnv(envFileUpdater, apiClient)
                    platformLog(TAG, "[INFO][BACKEND] agent setup landed; the backend is :${endpoint.port}")
                },
            )
        }
    // Set HA addon mode if running in Home Assistant addon context
    if (isHAAddonMode) {
        setupViewModel.setHAAddonMode(true)
    }
    LaunchedEffect(effectiveNodeUrl, activeProfileId, capabilityProbeAttempt, nodeReprobeEpoch) {
        // Asked again until the node answers (CIRISClient#254): UNREACHABLE on a
        // cold launch usually means "not bound yet", and nobody should have to
        // press a retry to find that out.
        var lastLine: String? = null
        ai.ciris.mobile.shared.api.NodeReprobe.untilAnswered<ai.ciris.mobile.shared.models.capability.NodeCapabilities>(
            answered = { !it.unreachable && !it.undetermined },
            onResult = { caps ->
                nodeCapabilities = caps
                val line = "[INFO][caps] $effectiveNodeUrl declares ${caps.declared?.size ?: "nothing"}" +
                    if (caps.unreachable) " (unreachable)" else "" +
                    if (caps.undetermined) " (undetermined)" else ""
                if (line != lastLine) platformLog(TAG, line)
                lastLine = line
            },
        ) { apiClient.getNodeCapabilities(effectiveNodeUrl) }
    }

    // Login shown or shown again while the node has not answered: ask now,
    // rather than at the backoff's next tick (CIRISClient#254).
    LaunchedEffect(currentScreen) {
        if (currentScreen == Screen.Login && (!federationProbed || nodeCapabilities.unreachable)) {
            nodeReprobeEpoch++
        }
    }

    // Catch-up: an existing logged-in owner whose local node has NO fed-ID
    // (legacy WA claim) must be auto-presented the guided Add Federation ID flow
    // after login — the startup owned-nodes projection ran UNAUTHENTICATED (or
    // pre-claim), so it couldn't know. We hook the FINAL landing screen rather
    // than the token assignment so we don't race the several login continuations
    // that set currentScreen afterwards. Once authenticated and on that screen,
    // refresh owned-nodes and reuse the SAME condition Manage Nodes uses to show
    // the entry (ownerHasFedId == false: legacy owner, no fed-ID; null = unknown
    // → fail-closed, don't prompt). One-shot via fedIdCatchupPrompted; naturally
    // false once a fed-ID exists.
    //
    // KEYED ON THE PROBED LANDING, NOT ON Screen.Interact. This effect used to name
    // Interact literally, which was the landing screen for BOTH builds when it
    // was written. Moving node mode's home to Contacts silently made it
    // unreachable: node users never visit Interact (it is not even in their
    // sidebar), so a legacy owner with no fed-ID stopped being offered the Add
    // Federation ID flow and landed instead on a Contacts surface they cannot
    // use — the catch-up existing to prevent exactly that. The return
    // destination follows for the same reason.
    // isHAAddonMode counts as authenticated here, exactly as the approval
    // watcher's effect treats it: ingress-header sessions keep
    // currentAccessToken null by design, and gating on the token alone denied
    // HA legacy owners the guided Add Federation ID flow this effect exists
    // to provide.
    LaunchedEffect(currentScreen, currentAccessToken, isHAAddonMode) {
        if (currentScreen != homeTarget()) return@LaunchedEffect
        val authenticated = currentAccessToken != null || isHAAddonMode
        if (!authenticated || fedIdCatchupPrompted) return@LaunchedEffect
        try {
            nodeSwitcherViewModel.reload()
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "[fed-id-catchup] owned-nodes reload failed: ${e.message}")
        }
        if (nodeSwitcherViewModel.ownerHasFedId.value == false) {
            fedIdCatchupPrompted = true
            addFederationIdReturnScreen = homeTarget()
            PlatformLogger.i(TAG, "[fed-id-catchup] legacy owner has no fed-ID — auto-presenting Add Federation ID")
            currentScreen = Screen.AddFederationId
        }
    }
    val consentObjectsViewModel: ConsentObjectsViewModel = viewModel {
        ConsentObjectsViewModel(apiClient)
    }
    val delegationsViewModel: ai.ciris.mobile.shared.viewmodels.DelegationsViewModel = viewModel {
        ai.ciris.mobile.shared.viewmodels.DelegationsViewModel(apiClient, edition = { capsNow.value.edition })
    }
    // Reverse-quorum moderation (CC 0.5.1 §4.5.13) — drives the per-content
    // "raise with the community" affordance + 48h-window proposal flow.
    val moderationViewModel: ai.ciris.mobile.shared.viewmodels.ModerationViewModel = viewModel {
        ai.ciris.mobile.shared.viewmodels.ModerationViewModel(apiClient)
    }
    // The graded enforcement ladder (/v1/admin/*, tiers 0-4) — the owner's
    // recourse against an admitted-but-hostile peer. Preview -> commit-with-hash.
    val adminLadderViewModel: ai.ciris.mobile.shared.viewmodels.AdminLadderViewModel = viewModel {
        ai.ciris.mobile.shared.viewmodels.AdminLadderViewModel(apiClient, edition = { capsNow.value.edition })
    }
    // Another owned node, read through this one (CSD-133, POST /v1/mesh/relay).
    val remoteNodeViewModel = viewModel {
        ai.ciris.mobile.shared.viewmodels.RemoteNodeViewModel { target, method, path ->
            apiClient.meshRelay(target, method, path)
        }
    }
    val identityManagementViewModel: ai.ciris.mobile.shared.viewmodels.IdentityManagementViewModel = viewModel {
        // nodeBaseUrl, not the api base: the federation warnings this screen
        // surfaces are the NODE's (CIRISServer#490), and a folded agent's brain
        // answers on a different port.
        ai.ciris.mobile.shared.viewmodels.IdentityManagementViewModel(apiClient, { nodeRoutes.value })
    }
    // Removing a contact is a NODE route signed with the person's pen. On a
    // with-AI install apiClient.baseUrl is the agent, which does not proxy it
    // (CIRISAgent#1213), so the model is handed the node — the active one, read
    // at call time, since a switch can move it while this model lives.
    val contactsNodeUrl = androidx.compose.runtime.rememberUpdatedState(effectiveNodeUrl)
    // "Add a device" on the device the person already has (CSD-094, CIRISServer
    // 0.5.231 `/v1/self/device-requests`): the owner's routes on the ACTIVE
    // node, read at call time like contacts, because this model outlives a
    // node-profile switch (Codex, PR #189).
    // "Changes to your devices" (CSD-095, CIRISServer#794): the self roster's
    // held changes, on the ACTIVE node read at call time like the approvals.
    val selfRosterViewModel: ai.ciris.mobile.shared.viewmodels.SelfRosterViewModel = viewModel {
        ai.ciris.mobile.shared.viewmodels.SelfRosterViewModel(
            ai.ciris.mobile.shared.api.ClientSelfRoster(apiClient) { contactsNodeUrl.value },
            // On edition 2 the roster routes answer 503 until persist re-sources them (CSD-095).
            edition = { capsNow.value.edition },
        )
    }
    val approveDeviceViewModel: ai.ciris.mobile.shared.viewmodels.ApproveDeviceViewModel = viewModel {
        ai.ciris.mobile.shared.viewmodels.ApproveDeviceViewModel(
            ai.ciris.mobile.shared.api.ClientAddDeviceOwner(apiClient) { contactsNodeUrl.value },
        )
    }
    // A revoke held by the roster (occurrences_held) is THIS device's evict proposal.
    val heldRevoke = identityManagementViewModel.revoke.collectAsState().value
    LaunchedEffect(heldRevoke) {
        (heldRevoke as? ai.ciris.mobile.shared.viewmodels.RevokeState.Held)?.let {
            selfRosterViewModel.markEvictionProposedHere(it.occurrenceKeyId)
        }
    }
    val rosterAwaiting = selfRosterViewModel.state.collectAsState().value.awaitingThisDevice
    val contactsViewModel: ContactsViewModel = viewModel {
        // The node URL as a provider: the contact code, the add and the removal go
        // to the NODE; with an agent at the api base it does not serve them (CIRISAgent#1213).
        ContactsViewModel(apiClient, nodeUrl = { contactsNodeUrl.value }, edition = { capsNow.value.edition })
    }
    // The person's own federation ID by name (CIRISClient#405): one model for Share my ID and Devices & keys.
    val ownIdentityViewModel: ai.ciris.mobile.shared.viewmodels.OwnIdentityViewModel = viewModel {
        ai.ciris.mobile.shared.viewmodels.OwnIdentityViewModel(
            ai.ciris.mobile.shared.viewmodels.ClientOwnIdentityApi(apiClient),
        ) { contactsNodeUrl.value }
    }
    val ownIdentityBlock: @Composable () -> Unit = {
        val own by ownIdentityViewModel.identity.collectAsState()
        val rename by ownIdentityViewModel.rename.collectAsState()
        LaunchedEffect(Unit) { ownIdentityViewModel.load() }
        ai.ciris.mobile.shared.ui.components.OwnIdentityBlock(
            identity = own,
            rename = rename,
            onStartRename = ownIdentityViewModel::startRename,
            onEditDraft = ownIdentityViewModel::editDraft,
            onSave = ownIdentityViewModel::askConfirm,
            onConfirm = ownIdentityViewModel::confirm,
            onCancel = ownIdentityViewModel::cancel,
        )
    }
    // Contact requests (CSD-109): who added this owner and has not been added
    // back. Node-owned like contacts; an accept is a new contact, so the list re-reads.
    val contactRequestsViewModel: ai.ciris.mobile.shared.viewmodels.ContactRequestsViewModel = viewModel {
        ai.ciris.mobile.shared.viewmodels.ContactRequestsViewModel(
            api = ai.ciris.mobile.shared.api.ClientContactRequestsApi(apiClient),
            nodeUrl = { contactsNodeUrl.value },
            onAccepted = { contactsViewModel.refreshContacts() },
        )
    }
    // B3: one Files view model per cohort — a self, a family and a community
    // listing are different questions, and one model answering all would
    // show the last circle's files in the next. Every drive route is the
    // NODE's (src/drive.rs), read at the active node like contacts, never
    // the api base (CIRISAgent#1213).
    val drive = remember(apiClient) { ai.ciris.mobile.shared.api.ClientDrive(apiClient, { capsNow.value.edition }) { contactsNodeUrl.value } }
    val selfFilesViewModel: ai.ciris.mobile.shared.viewmodels.FilesViewModel = viewModel(key = "files-self") {
        ai.ciris.mobile.shared.viewmodels.FilesViewModel(drive, ai.ciris.mobile.shared.viewmodels.FilesCohort.SELF)
    }
    val familyFilesViewModel: ai.ciris.mobile.shared.viewmodels.FilesViewModel = viewModel(key = "files-family") {
        ai.ciris.mobile.shared.viewmodels.FilesViewModel(drive, ai.ciris.mobile.shared.viewmodels.FilesCohort.FAMILY)
    }
    val communityFilesViewModel: ai.ciris.mobile.shared.viewmodels.FilesViewModel = viewModel(key = "files-community") {
        ai.ciris.mobile.shared.viewmodels.FilesViewModel(drive, ai.ciris.mobile.shared.viewmodels.FilesCohort.COMMUNITY)
    }
    val notesViewModel: ai.ciris.mobile.shared.viewmodels.NotesViewModel = viewModel {
        ai.ciris.mobile.shared.viewmodels.NotesViewModel(drive)
    }
    // CSD-107: ONE "Where is this file" card, reached from the drive, notes and
    // chat hamburgers. A node route like every drive route.
    val fileCustodyViewModel: ai.ciris.mobile.shared.viewmodels.FileCustodyViewModel = viewModel(key = "file-custody") {
        ai.ciris.mobile.shared.viewmodels.FileCustodyViewModel(drive)
    }
    // Same leak class as the approvals ViewModel (both are app-scoped and
    // survive logout): the contact list is owner-gated content and must not
    // survive into the next session. Declared here, not in the approval-watch
    // effect above, because this ViewModel is constructed later in composition.
    // A session arriving is the earliest the owner-gated list can be read (CIRISClient#554): the model no longer
    // reads in init, where it went out with no bearer and drew the node's 401 on Contacts. Under Home Assistant
    // ingress the token stays null by design, so the session is asked the way the consent card asks it.
    LaunchedEffect(currentAccessToken, isHAAddonMode) {
        if (consentSessionAuthenticated(currentAccessToken, isHAAddonMode)) {
            contactsViewModel.sessionStarted()
        } else {
            contactsViewModel.clearSessionState()
            contactRequestsViewModel.clearSessionState()
        }
    }
    // Households (CSD-100 / CSD-101): one view model for the hub and the roster,
    // so the household picked in one is the one shown in the other. NODE-owned:
    // nodeBaseUrl, never the api base (CIRISAgent#1213). Owner-gated content,
    // cleared with the session like the contacts above.
    val householdsViewModel: ai.ciris.mobile.shared.viewmodels.HouseholdsViewModel = viewModel {
        ai.ciris.mobile.shared.viewmodels.HouseholdsViewModel(
            ai.ciris.mobile.shared.api.ClientHouseholds(apiClient, { nodeRoutes.value }),
            edition = { capsNow.value.edition },
            unreachable = { capsNow.value.unreachable },
        )
    }
    LaunchedEffect(currentAccessToken) {
        if (currentAccessToken == null) householdsViewModel.clearSessionState()
    }
    // Communities and affiliations (CSD-102, CSD-103): one view model per tier,
    // shared by that circle's Rules hub, People and Chats — a change its rule
    // holds for signatures is started in one card and finished in another, and
    // the node keeps nothing in between. Node-owned routes: the node's URL.
    // Local community has no rooms of its own: it is not available yet (CSD-102 section 1), and
    // every room, whoever founded it, is under Communities.
    val communityViewModel: ai.ciris.mobile.shared.viewmodels.CommunitiesViewModel = viewModel(key = "communities-community") {
        ai.ciris.mobile.shared.viewmodels.CommunitiesViewModel(apiClient, "community") { nodeRoutes.value }
    }
    val affiliationsViewModel: ai.ciris.mobile.shared.viewmodels.CommunitiesViewModel = viewModel(key = "communities-affiliations") {
        ai.ciris.mobile.shared.viewmodels.CommunitiesViewModel(apiClient, "affiliations") { nodeRoutes.value }
    }
    // The Chats list of the destinations shell (CSD-110, CIRISClient#382): every conversation, read in separate
    // reads. Made here and asked only when that list is drawn, which is the destinations shell's (every app's since CIRISClient#547).
    val chatsViewModel: ai.ciris.mobile.shared.viewmodels.ChatsViewModel = viewModel {
        ai.ciris.mobile.shared.viewmodels.ChatsViewModel(
            object : ai.ciris.mobile.shared.viewmodels.ChatsApi {
                override suspend fun rooms() = apiClient.listCommunities(nodeRoutes.value).communities
                override suspend fun notes() = drive.readNotes()
                override suspend fun agentHistory() { apiClient.getMessages(1) }
                override suspend fun contacts() = apiClient.listContacts(nodeRoutes.value).contacts
                override suspend fun startChat(keyId: String) = apiClient.startChat(keyId, nodeRoutes.value)
            },
            hasAgent = { clientMode?.isAgent ?: false },
        )
    }
    // Invitations (CSD-106): the invitee's inbox, one read shared by the three
    // hubs that draw it (household, Neighbours, Communities and Businesses), so
    // an answer given on one is gone from the others. Node-owned, owner-gated.
    val invitationsViewModel: ai.ciris.mobile.shared.viewmodels.InvitationsViewModel = viewModel {
        ai.ciris.mobile.shared.viewmodels.InvitationsViewModel(
            ai.ciris.mobile.shared.api.ClientMembershipInvites(apiClient, { nodeRoutes.value }),
        )
    }
    LaunchedEffect(currentAccessToken) {
        if (currentAccessToken == null) {
            communityViewModel.clearSessionState()
            affiliationsViewModel.clearSessionState()
            chatsViewModel.clearSessionState()
            invitationsViewModel.clearSessionState()
        }
    }
    // The room whose card opened Moderation (CSD-102 → CSD-065); Moderation's
    // community picker hands it back once, so that room arrives filled in.
    var moderationCommunity by remember { mutableStateOf<String?>(null) }
    // The group whose page is open (CSD-103 §1): set by its row on People under the destinations shell.
    var groupPage by remember { mutableStateOf<String?>(null) }
    var groupPageName by remember { mutableStateOf<String?>(null) }
    // The consent model is reset HERE and nowhere else: every way out of a
    // session — the three logout menus, InteractScreen.onSessionExpired,
    // Billing's onSignInAgain — clears the token, and a reset wired to some of
    // those callbacks misses the rest (Codex, PR #116). A session arriving
    // loads the node pair for the new owner. isHAAddonMode is part of the
    // CONDITION and the KEY, as for the approval watch above: under Home
    // Assistant ingress the token stays null by design, and reading that as a
    // logout reset the card right after its load and never started it.
    LaunchedEffect(currentAccessToken, isHAAddonMode) {
        consentObjectsViewModel.sessionChanged(consentSessionAuthenticated(currentAccessToken, isHAAddonMode))
    }
    // A node switch moves the node under the same app-scoped model: the list it
    // shows is the OLD node's, and a Remove on it would DELETE at the new one
    // (Codex, PR #115). Tell the model, which drops the list and re-reads.
    LaunchedEffect(effectiveNodeUrl) {
        contactsViewModel.nodeChanged()
        contactRequestsViewModel.nodeChanged()
    }
    // User-to-user chat — a two-member community whose messages ARE CEG
    // attestations (rendered through the same AttestationCard as every other
    // CEG object).
    val userChatViewModel: ai.ciris.mobile.shared.viewmodels.UserChatViewModel = viewModel {
        // The chat routes are the NODE's (CSD-091), so the model follows the
        // same active-node provider as People (CIRISAgent#1213).
        ai.ciris.mobile.shared.viewmodels.UserChatViewModel(apiClient, nodeUrl = { contactsNodeUrl.value }, edition = { capsNow.value.edition })
    }
    // Delegate moderation duty — the co-scrubbed conferral of slash/moderate/review
    // onto another self, with the sub-delegation depth stated up front.
    val dutyConferralViewModel: ai.ciris.mobile.shared.viewmodels.DutyConferralViewModel = viewModel {
        ai.ciris.mobile.shared.viewmodels.DutyConferralViewModel(apiClient) { capsNow.value.edition }
    }
    val accordViewModel: ai.ciris.mobile.shared.viewmodels.AccordViewModel = viewModel {
        ai.ciris.mobile.shared.viewmodels.AccordViewModel(apiClient, edition = { capsNow.value.edition })
    }
    // The final genesis (CIRISServer 0.5.220): the Accord card's re-mint sheet.
    val finalGenesisViewModel: ai.ciris.mobile.shared.viewmodels.FinalGenesisViewModel = viewModel {
        ai.ciris.mobile.shared.viewmodels.FinalGenesisViewModel(apiClient)
    }
    // Trust root (card: Accord › this node's trust root) — CIRISServer#400.
    val trustRootViewModel: ai.ciris.mobile.shared.viewmodels.TrustRootViewModel = viewModel {
        ai.ciris.mobile.shared.viewmodels.TrustRootViewModel(apiClient)
    }
    val provisionAccordHolderViewModel:
        ai.ciris.mobile.shared.viewmodels.ProvisionAccordHolderViewModel = viewModel {
        ai.ciris.mobile.shared.viewmodels.ProvisionAccordHolderViewModel(apiClient)
    }
    val accordCeremonyViewModel: ai.ciris.mobile.shared.viewmodels.AccordCeremonyViewModel = viewModel {
        ai.ciris.mobile.shared.viewmodels.AccordCeremonyViewModel(apiClient)
    }
    val safetyViewModel: ai.ciris.mobile.shared.viewmodels.SafetyViewModel = viewModel {
        ai.ciris.mobile.shared.viewmodels.SafetyViewModel(apiClient)
    }
    val skillImportViewModel: SkillImportViewModel = viewModel {
        SkillImportViewModel(apiClient)
    }
    val skillStudioViewModel: SkillStudioViewModel = viewModel {
        SkillStudioViewModel(apiClient)
    }
    val auditViewModel: AuditViewModel = viewModel {
        AuditViewModel(apiClient)
    }
    val logsViewModel: LogsViewModel = viewModel {
        // Whether there is an agent is the probed ClientMode, read when asked:
        // it decides whose lines the one stream has and what Download writes.
        LogsViewModel(apiClient, edition = { capsNow.value.edition }, hasAgent = { isAgentMode() })
    }
    val transportViewModel: ai.ciris.mobile.shared.viewmodels.TransportViewModel = viewModel {
        ai.ciris.mobile.shared.viewmodels.TransportViewModel(apiClient)
    }
    val memoryViewModel: MemoryViewModel = viewModel {
        MemoryViewModel(apiClient)
    }
    val configViewModel: ConfigViewModel = viewModel {
        ConfigViewModel(apiClient)
    }
    // CIRISServer #346/#365 — the mesh-config plane, rendered at the head of
    // the Config screen and kept walled off from the node's own config plane.
    val meshConfigViewModel: ai.ciris.mobile.shared.viewmodels.MeshConfigViewModel = viewModel {
        ai.ciris.mobile.shared.viewmodels.MeshConfigViewModel(apiClient)
    }
    // CIRISServer #367 — the commons (reverse quorum).
    val commonsViewModel: ai.ciris.mobile.shared.viewmodels.CommonsViewModel = viewModel {
        ai.ciris.mobile.shared.viewmodels.CommonsViewModel(apiClient)
    }
    val consentViewModel: ConsentViewModel = viewModel {
        ConsentViewModel(apiClient)
    }
    // The person's own consent record (CSD-054) is app-scoped, and its screen
    // shows the record it holds while it reloads: without this the next
    // signer-in read the previous owner's stream for the whole reload. Same
    // key and condition as the Manage Consent reset above (PR #116): under
    // Home Assistant ingress the token stays null by design and is a session.
    LaunchedEffect(currentAccessToken, isHAAddonMode) {
        consentViewModel.sessionChanged(consentSessionAuthenticated(currentAccessToken, isHAAddonMode))
    }
    val systemViewModel: SystemViewModel = viewModel {
        SystemViewModel(apiClient)
    }
    val runtimeViewModel: RuntimeViewModel = viewModel {
        RuntimeViewModel(apiClient)
    }
    val graphMemoryViewModel: GraphMemoryViewModel = viewModel {
        GraphMemoryViewModel(apiClient)
    }
    val usersViewModel: UsersViewModel = viewModel {
        UsersViewModel(apiClient)
    }
    val ticketsViewModel: TicketsViewModel = viewModel {
        TicketsViewModel(apiClient)
    }
    val schedulerViewModel: SchedulerViewModel = viewModel {
        SchedulerViewModel(apiClient)
    }
    val toolsViewModel: ToolsViewModel = viewModel {
        ToolsViewModel(apiClient)
    }
    val environmentInfoViewModel: EnvironmentInfoViewModel = viewModel {
        EnvironmentInfoViewModel(apiClient)
    }
    val dataManagementViewModel: DataManagementViewModel = viewModel {
        DataManagementViewModel(
            apiClient, secureStorage, envFileUpdater,
            // CIRISClient#87: a successful wipe forgets the wiped node here too.
            forgetNodeProfiles = nodeSwitcherViewModel::forgetWipedNode,
            // The capture switch is the node's own row on edition 2 (CSD-039 section 2.2).
            edition = { capsNow.value.edition },
            nodeUrl = { contactsNodeUrl.value },
        )
    }
    val networkViewModel: NetworkViewModel = viewModel {
        NetworkViewModel(apiClient)
    }

    // Set up purchase result callback — routes through handlePurchaseResult for typed error handling
    LaunchedEffect(purchaseLauncher) {
        purchaseLauncher?.setOnPurchaseResult { result ->
            PlatformLogger.i(TAG, " Purchase result: $result")
            billingViewModel.handlePurchaseResult(result)
        }
    }

    // Watch startup phase to check first-run when ready
    val phase by startupViewModel.phase.collectAsState()
    val startupFailed by startupViewModel.errorMessage.collectAsState()
    // The look after setup ends with the pass: a failure in it is drawn, and its Retry run, as a launch.
    LaunchedEffect(currentScreen, startupFailed) {
        if (currentScreen != Screen.Startup || startupFailed != null) startupAfterSetup = false
    }
    // The view model outlives an Activity recreated for a configuration change
    // (the system's dark mode at dusk, a font size, a language), and is then
    // READY before this composition has asked anything: the same recreated
    // screen over a running backend as CIRISClient#459, by another road.
    val readyAtCreation = remember { startupViewModel.phase.value == StartupPhase.READY }
    fun overRunningBackend(): Boolean = readyAtCreation || startupViewModel.backendAlreadyServing

    /**
     * Commit a RESOLVED [ModeProbe] to the one gate and everything that reads it.
     *
     * Extracted so the inline path and the background fold retry (CIRISClient#48)
     * commit through the SAME code. They used to be one block because the retry
     * was inline; when it moved off the startup path the alternative was a second
     * copy of the `isNode` re-probe, the two setters and the log line — and a gate
     * that resolves differently depending on WHEN it resolved is precisely the
     * drift this repo exists to measure.
     *
     * Callers must check [ModeProbe.undetermined] first: an unresolved probe has
     * nothing to commit and latching one is what rendered a real agent as a bare
     * node for a whole session.
     */
    suspend fun commitGate(
        probe: ai.ciris.mobile.shared.models.ModeProbe,
        health: ai.ciris.mobile.shared.api.NodeHealth,
    ) {
        var mode = probe.mode
        if (mode.isNode) {
            // Bare node health — ask the brain whether it is running on top.
            // KEPT for pre-0.5.168 nodes and split deployments where the
            // brain has its own port. brainUnconfigured is passed here
            // too: without it this probe sees "SETUP" and promotes the
            // half-started brain straight back to AGENT.
            runCatching { apiClient.getSystemStatus() }
                .onSuccess { sys ->
                    mode = ai.ciris.mobile.shared.models.clientModeFrom(
                        sys.cognitive_state, sys.services_total, brainUnconfigured,
                        role = sys.role,
                    )
                }
                .onFailure { e ->
                    platformLog(TAG, "[DEBUG][gate] brain health absent (${e.message?.take(60)}) — bare NODE")
                }
        }
        clientMode = mode
        // The wizard's question, from the same probe. See setupHasAgent.
        brainPresent = probe.brainPresent
        platformLog(TAG, "[INFO][gate] brainPresent=${probe.brainPresent} (folded/reachable, independent of readiness)")
        // Node mode has no 22 cognitive service lights — drive the count
        // from the gate rather than the hardcoded agent default.
        startupViewModel.setClientMode(mode)
        // Push the gate into the shared API client so EVERY poller that
        // shares it stops calling AGENT-only endpoints (history / billing
        // / llm config / WA / adapters / capacity / agent audit / verify)
        // on a bare node — those 404/405 and just flood the log.
        apiClient.setClientMode(mode)
        platformLog(
            TAG,
            "[INFO][gate] clientMode=$mode (role=${health.role}, " +
                "cognitive_state=${health.cognitiveState}, services=${health.serviceCount}, " +
                "folded=${health.agentFolded}, reachable=${health.agentReachable}, " +
                "version=${health.version})",
        )
    }

    /**
     * One attempt at the gate probe: read the node's `/v1/system/health`, derive
     * the three-state probe and COMMIT it. Throws when there is nothing to commit,
     * and the message names what failed. That message is what the splash's
     * error shows (CIRISClient#149).
     */
    suspend fun probeGateOnce() {
        val nh = apiClient.getNodeHealth(CIRISApiClient.LOCAL_NODE_URL)
        nodeVersion = nh.version
        // IS THE AI ASSISTANT SET UP? (CIRISClient#605, item 1; brainUnconfiguredFrom). A brain with no
        // config runs 10 of its 22 services to serve the wizard and reports cognitive_state "SETUP",
        // which reads as an agent to a health probe and is not one. On a node that forwards the
        // assistant's routes the assistant's own SETUP in this same folded health answers; the node's
        // /v1/setup/status there is about the node. Elsewhere the setup status is asked as before.
        // A failed read answers false, i.e. no downgrade. Read on every attempt, inline or retried.
        val forwards = apiClient.getNodeCapabilities(CIRISApiClient.LOCAL_NODE_URL)
            .hasFeature(ai.ciris.mobile.shared.models.capability.Capability.NODE_FORWARDS_AGENT_ROUTES)
        brainUnconfigured = ai.ciris.mobile.shared.models.brainUnconfiguredFrom(
            forwardsAgentRoutes = forwards,
            cognitiveState = nh.cognitiveState,
            setupStatusUnconfigured = !forwards && runCatching {
                val s = apiClient.getSetupStatus().data
                s.setup_required && !s.has_env_file
            }.getOrDefault(false),
        )
        val p = ai.ciris.mobile.shared.models.clientModeFrom(
            nh.cognitiveState, nh.serviceCount,
            nh.agentFolded, nh.agentReachable,
            brainUnconfigured,
            role = nh.role,
        )
        if (p.undetermined) {
            throw IllegalStateException(
                "the agent is folded into this node but not answering yet " +
                    "(folded=${nh.agentFolded}, reachable=${nh.agentReachable})",
            )
        }
        commitGate(p, nh)
    }

    /**
     * Retry the gate probe in the BACKGROUND until it resolves (CIRISClient#149).
     *
     * Setup holds on StartupScreen until the gate says whether there is an
     * agent, so a gate left unset is a Setup that never composes. That happened
     * two ways: a probe that threw was logged and abandoned, and an undetermined
     * one was retried for 60 s and then dropped. Both now go through
     * [StartupViewModel.awaitBrainProbe]. It uses the node bind's backoff and
     * deadline, puts a waiting line on the splash, and past the deadline shows
     * an error naming the failure, with Retry.
     *
     * It stays off the startup path, because nothing in routing needs the
     * answer (CIRISClient#48: 62 s of nothing to touch when it was inline). It
     * is launched on `coroutineScope` so a phase change does not cancel it.
     */
    var gateProbeJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    fun launchGateProbe(why: String) {
        gateProbeJob?.cancel()
        val target = CIRISApiClient.LOCAL_NODE_URL.trimEnd('/') + "/v1/system/health"
        platformLog(TAG, "[INFO][gate] $why — retrying $target IN BACKGROUND; startup continues with the gate unset")
        gateProbeJob = coroutineScope.launch {
            startupViewModel.awaitBrainProbe(target = target, probe = { probeGateOnce() })
        }
    }

    // The gate-probe error's Retry (CIRISClient#149).
    val brainProbeRetries by startupViewModel.brainProbeRetries.collectAsState()
    LaunchedEffect(brainProbeRetries) {
        if (brainProbeRetries > 0) launchGateProbe("Retry pressed")
    }

    // Bumped by the node-wait Retry; a key here so Retry re-runs this check (CIRISClient#149).
    val nodeWaitRetries by startupViewModel.nodeWaitRetries.collectAsState()

    LaunchedEffect(phase, nodeWaitRetries) {
        if (phase == StartupPhase.READY && !checkingFirstRun) {
            checkingFirstRun = true
            platformLog(TAG, "[INFO] Startup READY, checking first-run status...")

            // ─── WAIT FOR THE NODE TO ANSWER BEFORE ASKING IT ANYTHING ──────
            // (CIRISClient#149). Every read below goes to this device's node: the
            // gate probe, the ownership probe and the wizard's own hold. The node
            // binds seconds into its boot, and on a with-AI first run READY means
            // the AGENT answered, which says nothing about the node. CIRISAgent
            // run 37010300145 asked :4243 0.6 s before it bound. The refusal read
            // as FRESH, the gate probe threw so `brainPresent` stayed null, Setup
            // held on StartupScreen forever, and the timer had already stopped.
            //
            // WHY WAIT, AND NOT PROCEED ON THE AGENT'S firstRun=true. The agent's
            // `setup_required` says whether ITS .env exists. Whether this is a
            // first run is the NODE's answer, and the two disagree in practice
            // (CIRISAgent#1061: brain unconfigured, node owned, and re-entering
            // the wizard re-claims an owned node). The wizard needs the node
            // anyway: it claims it on COMPLETE and holds on the gate probe that
            // reads it, so proceeding would move the strand into the wizard. A
            // node-only client has no agent answer to fall back on at all. A short
            // wait for the authority beats a fast guess without it.
            //
            // Skipped during the post-setup hold, which waits for the node's
            // REBIND on its own, longer clock, and under Home Assistant ingress,
            // where this app does not run the node.
            if (!reconfiguring && !isHAAddonMode) {
                val waitUrl = CIRISApiClient.LOCAL_NODE_URL
                val bound = startupViewModel.awaitNodeBound(
                    nodeUrl = waitUrl,
                    answers = { isNodeReachable(CIRISApiClient.reconcileLocalNode { isNodeReachable(it) }) },
                )
                if (!bound) {
                    // The error state with Retry is on screen (StartupScreen reads
                    // nodeWait). Clear the latch so Retry's re-run gets past it.
                    checkingFirstRun = false
                    return@LaunchedEffect
                }
            }

            // ─── Derive the ONE node-vs-agent gate (server now reachable) ────
            // Probe the NODE ONCE for its version (the mismatch banner) and its
            // role, via `getNodeHealth`, which reads `/v1/system/health` — NOT
            // `/v1/health`: the node's own health is deliberately node-only and
            // cannot answer the folded question (CIRISServer#390,
            // CIRISApiClient.getNodeHealth). The brain's /v1/system/health is
            // probed second and may upgrade the gate: AGENT iff either surface
            // reports a cognitive_state / a non-empty service map. Whether the
            // brain is configured at all is read inside probeGateOnce, from the
            // same health it reads (CIRISClient#605, item 1).
            // THE LIVE NODE ADDRESS, NOT THE PARAMETER (CIRISClient#52):
            // probeGateOnce reads CIRISApiClient.LOCAL_NODE_URL, the live answer,
            // never the frozen `nodeBaseUrl` composable parameter.
            //
            // NODE VENDOR DRIFT #16: the folded-brain THREE-state probe
            // (CIRISServer#390) is inside probeGateOnce. "No brain", "brain
            // answering" and "brain attached but not answering yet" are three
            // different facts, and the third is a RETRY SIGNAL, not a verdict:
            // the fold boots the brain on a daemon thread AFTER the node composes.
            //
            // ONE inline attempt, so a gate that resolves now is committed before
            // routing. Anything else (a throw, or undetermined) goes to the
            // background retry, which the user does not wait on (CIRISClient#48)
            // but which no longer gives up silently (CIRISClient#149): Setup holds
            // on this gate, so an abandoned probe was a Setup that never composed.
            //
            // WHY THE FOLD IS UNREACHABLE AT ALL on a run-without-AI install is
            // not this repo's to fix (evidence/blocked_upstream.tsv). There the
            // retry ends in its error after the deadline. Nobody sees it, because
            // that client is on Login, not on the splash.
            try {
                probeGateOnce()
                // Resolved inline: a retry still running from an earlier pass is moot.
                gateProbeJob?.cancel()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // The gate is NOT set here, but a previously committed one is not
                // cleared either, so SAY WHICH IT IS (CIRISClient#48).
                platformLog(
                    TAG,
                    "[WARN][gate] clientMode probe failed: ${e.message?.take(80)} " +
                        "— gate stays ${clientMode ?: "unset"}",
                )
                launchGateProbe("first gate probe unresolved")
            }

            // ─── Post-setup RECONFIGURING hold ──────────────────────────────
            // After /v1/setup/complete the runtime reloads and the node-fold
            // takes a while to rebind :4243, so the LOCAL node is transiently
            // DOWN. The stateless client (#125) keeps no token across a reload,
            // so the old "go straight to Interact" path 401-bounced to Login →
            // first-run → Setup and CYCLED for minutes. Instead HOLD a single
            // stable "reconfiguring" state and poll the local node until it is
            // back AND owned, then route to Login exactly once (the owner signs
            // in). Bounded (~4 min) so a dead rebind surfaces a clear timeout
            // rather than a spinner forever. (CIRISServer#276 shutdown_node()
            // will shorten the rebind; the bound is the safety net.)
            //
            // THREE states, not two (FSD §5). "Reachable-but-no-owner-binding"
            // is NOT the same as "fresh": a node owned the legacy way (ROOT
            // WaCert, no fed-ID owner-binding) is already configured, and
            // sending it back to Setup is the 2.9.13 loop — setup/root 409s and
            // we land right back here. Only FRESH goes to Setup.
            // A LIVE SESSION ENDS THE HOLD (CIRISClient#46).
            //
            // `reconfiguring` is a LATCH: set once at setup completion and
            // cleared only by the routing below. But this whole block lives in
            // `LaunchedEffect(phase)`, and any setPhase() cancels it mid-poll —
            // which leaves the latch set with nothing having routed. A later
            // phase change re-enters the hold, and when that happens AFTER the
            // owner has signed back in, the app holds "Restarting your node…"
            // over a perfectly good session and strands them on Login: the
            // report has a SYSTEM_ADMIN login succeed against an agent that is
            // alive on :8080 in `work`, with the client's own gate line saying
            // so one line earlier.
            //
            // Authentication is exactly the evidence this hold exists to
            // gather, so holding it makes the hold moot no matter how we got
            // here. Guarded at the READER rather than at the eight places that
            // set a token: one reader, eight writers, and guarding the reader
            // is what makes this true by construction instead of by everyone
            // remembering. That the leg passed on Windows and failed on macOS
            // in the SAME run is the signature of a race, not of a path.
            if (reconfiguring && !shouldHoldForReconfigure(reconfiguring, currentAccessToken != null)) {
                platformLog(TAG, "[INFO] Session already open — the post-setup hold is moot, releasing it")
                reconfiguring = false
                startupViewModel.setKeepTimerAlive(false)
            }

            if (reconfiguring) {
                platformLog(TAG, "[INFO] Setup complete — holding reconfiguring state while the node restarts")

                // Keep the startup timer/spinner alive during the hold.
                startupViewModel.setKeepTimerAlive(true)
                startupViewModel.setStatus(LocalizationHelper.getString("mobile.status_reconfiguring"))

                val maxReconfigPolls = 240 // ~4 minutes at 1s cadence
                var reconfigPolls = 0
                var routed = false
                while (reconfigPolls < maxReconfigPolls) {
                    // THE LIVE ADDRESS, re-read each poll (#52). Read from the
                    // frozen parameter this loop polled a dead agent port ~180
                    // times while the node was serving, logging "Restarting your
                    // node…" and never exiting — on macOS, which is slow enough
                    // that the hand-off lands before the first poll.
                    //
                    // AND THE RECONCILED ONE (CIRISClient#66): re-reading was
                    // not enough while the launcher's pin named the agent — the
                    // pin never moved, so every re-read named the same closed
                    // port. reconcileLocalNode follows the hand-off once the pin
                    // stops answering and the node's address serves.
                    val holdNodeUrl = CIRISApiClient.reconcileLocalNode { isNodeReachable(it) }
                    if (isNodeReachable(holdNodeUrl)) {
                        val ownership = probeNodeOwnership(holdNodeUrl)
                        if (ownership.isOwned) {
                            // Back + owned (claimed OR legacy-owned) → configured.
                            // The reload invalidated the setup token, so the owner
                            // must sign back in. A legacy-owned node is then
                            // re-rooted on a fed-ID by the Add Federation ID
                            // catch-up (POST /v1/self/upgrade-owner) — never by
                            // re-running the wizard.
                            platformLog(TAG, "[INFO] Node back + $ownership after reconfigure → Login")
                            // NODE VENDOR DRIFT #25: tell the login screen WHY it is
                            // being shown — setup succeeded and the restart
                            // invalidated the session BY DESIGN (CIRISServer#393).
                            // Without this the screen is indistinguishable from a
                            // failure.
                            justCompletedSetup = true
                            // AND THE TOKEN IS DEAD (Codex, PR #6). The restart
                            // invalidated the session — that is what the banner
                            // above exists to explain — but the in-memory token
                            // stayed non-null, so anything asking "is a session
                            // open?" got yes and sent the user to a node that
                            // then rejected them. Clear it where it dies.
                            currentAccessToken = null
                            isFirstRun = false
                            reconfiguring = false
                            startupViewModel.setKeepTimerAlive(false)
                            currentScreen = Screen.Login
                            routed = true
                            break
                        }
                        // Reachable, no ROOT WA and no owner-binding → genuinely fresh.
                        platformLog(TAG, "[INFO] Node back but FRESH after reconfigure → Setup (first-run)")
                        isFirstRun = true
                        reconfiguring = false
                        startupViewModel.setKeepTimerAlive(false)
                        currentScreen = Screen.Setup
                        routed = true
                        break
                    }
                    if (reconfigPolls % 10 == 0) {
                        // Re-assert the stable status (a stray poller may have
                        // overwritten it) — do NOT setPhase() here, that would
                        // cancel this LaunchedEffect.
                        startupViewModel.setStatus(LocalizationHelper.getString("mobile.status_reconfiguring"))
                    }
                    kotlinx.coroutines.delay(1000)
                    reconfigPolls++
                }

                if (!routed) {
                    // Rebind never completed — surface a clear timeout, not a bounce.
                    platformLog(TAG, "[ERROR] Node did not come back after reconfigure within timeout")
                    reconfiguring = false
                    // Clear the latch, as the unreachable branch below does: the error's Retry restarts CIRIS and
                    // reaches READY again, and only a clear latch lets that READY run the launch's checks.
                    checkingFirstRun = false
                    startupViewModel.setKeepTimerAlive(false)
                    startupViewModel.onErrorDetected(
                        LocalizationHelper.getString("mobile.status_reconfiguring_timeout")
                    )
                }
                return@LaunchedEffect
            }

            // Check if this is first run via API
            // Keep timer running and show status while waiting for backend
            startupViewModel.setKeepTimerAlive(true)
            startupViewModel.setStatus(LocalizationHelper.getString("mobile.status_checking_setup"))

            isFirstRun = checkFirstRunStatus(
                apiBaseUrl = nodeRoutes.value,
                nodeBaseUrl = nodeRoutes.value,
                maxRetries = 60,  // Wait up to 30 seconds (60 * 500ms)
                onStatusUpdate = { status ->
                    startupViewModel.setStatus(status)
                }
            )

            startupViewModel.setKeepTimerAlive(false)
            platformLog(TAG, "[INFO] First run check result: $isFirstRun")
            // The device's sign-in setting, read (or migrated) once the node has
            // said whether this is a new install (auth/SignInLock.kt).
            isFirstRun?.let { first ->
                signInLock.load(isFirstRun = first)
                platformLog(TAG, "[INFO][auth] sign-in setting: ${signInLock.state.value}")
            }

            if (isFirstRun == null) {
                // Server unreachable after all retries - show error
                platformLog(TAG, "[ERROR] Backend unreachable, cannot determine setup status")
                // Clear the latch so the error's Retry (which restarts startup and
                // reaches READY again) re-runs this check instead of skipping it.
                checkingFirstRun = false
                startupViewModel.onErrorDetected("Backend unreachable. Please restart the app.")
                return@LaunchedEffect
            } else if (isFirstRun == true) {
                // First run: a device with no owner opens the wizard, never Login
                // (CIRISClient#384). "Local Login" read as "log in to an existing
                // account" to a Play reviewer with one phone and no account; step 1
                // of the wizard now carries provider sign-in itself.
                platformLog(TAG, "[INFO] First run detected (haAddon=$isHAAddonMode), navigating to Setup")
                val firstRunScreen = Screen.Setup
                // A CLEAN-MESH UPGRADE IS A FIRST RUN THAT NEEDS SAYING (CSD-088 §2.3).
                // Server 0.6 resets an existing 0.5.x home to a new mesh and says so
                // in `prior_mesh` until setup completes. Without this the person
                // meets the wizard with no word of why, or of their contacts and files.
                val prior = CIRISApiClient(CIRISApiClient.LOCAL_NODE_URL).priorMesh()
                currentScreen = if (prior != null) {
                    platformLog(TAG, "[INFO] prior_mesh edition=${prior.edition} reset_at=${prior.resetAt}: mesh-upgrade notice first")
                    Screen.MeshUpgraded(firstRunScreen)
                } else firstRunScreen
            } else if (isHAAddonMode) {
                // Not first run + HA addon mode - ingress handles auth via HTTP headers
                // No client-side token needed - backend extracts user from Ingress-Token header
                platformLog(TAG, "[INFO] Not first run in HA Addon mode - using ingress auth directly")
                startupViewModel.setStatus(LocalizationHelper.getString("mobile.status_ready"))
                interactViewModel.startPolling()
                currentScreen = homeTarget()
            } else {
                // Not first run, normal mode - try to load stored token and check if valid/refresh if needed
                platformLog(TAG, "[INFO] Not first run, attempting to load and validate stored token")
                // NOTE: Don't change phase here - it would restart the LaunchedEffect and cancel this coroutine!
                // Just update the status message which is shown on the startup screen
                startupViewModel.setStatus(LocalizationHelper.getString("mobile.status_authenticating"))

                // #125 (stateless client): do NOT auto-restore a persisted session
                // token on boot. The token is kept in memory only for the live
                // session; a fresh launch requires re-login. Returning a null token
                // here routes through the existing "No stored token → Login" path
                // below, so the local-node login flow stays intact.
                //
                // BUT A SESSION ALREADY OPEN IN THIS PROCESS IS NOT A RESTORE
                // (CIRISClient#67). This block re-runs whenever the phase
                // changes, not only at launch — and when it re-ran mid-session
                // it answered "no stored token", sent a signed-in owner back to
                // Login, and threw away the session setup had just minted. #125
                // forbids resurrecting a token across launches; keeping the one
                // this process is holding is exactly what #125 says to keep.
                //
                // AND ON A PHONE, THE PERSON SIGNS IN ONCE (CIRISClient#386).
                // Where the device's setting says so (a phone on its own node,
                // "Require sign-in every time" off) the session kept in secure
                // storage IS opened at launch: the owner signed in at first run,
                // and the node, not a fresh launch, decides when that ends.
                // Everywhere else #125 stands. The decision is sessionToTry.
                val lockAtLaunch = signInLock.state.value
                val tokenResult = try {
                    kotlinx.coroutines.withTimeout(5000) {
                        val kept = if (currentAccessToken == null && lockAtLaunch.signInOnce) {
                            secureStorage.getAccessToken().getOrNull()
                        } else null
                        val tried = ai.ciris.mobile.shared.auth.sessionToTry(lockAtLaunch, currentAccessToken, kept)
                        if (kept != null && tried == kept) {
                            platformLog(TAG, "[INFO][auth] sign-in-once: opening the session kept on this device")
                        }
                        Result.success<String?>(tried)
                    }
                } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                    startupViewModel.setStatus("Token load timeout!")
                    platformLog(TAG, "[ERROR] Token loading timed out after 5 seconds")
                    Result.failure<String?>(Exception("Token loading timed out"))
                } catch (e: Exception) {
                    startupViewModel.setStatus("Token load error: ${e.message?.take(30)}")
                    platformLog(TAG, "[ERROR] Token loading failed: ${e.message}")
                    Result.failure<String?>(e)
                }

                tokenResult.onSuccess { tried ->
                        // STAY SIGNED IN (CIRISClient#436): the session tried, unless the node refuses it; else the
                        // remember token, whose session is adopted (and its NEW remember token kept); only then
                        // the sign-in screen. Where the person signs in every time, `tried` passes unchanged.
                        val storedToken: String? = when (
                            val launch = staySignedIn.launchSession(tried) { t -> apiClient.sessionLiveness(t) }
                        ) {
                            is ai.ciris.mobile.shared.auth.LaunchSession.Use -> {
                                if (launch.fromRemember) {
                                    platformLog(TAG, "[INFO][auth] stay signed in: a session from the remember token, no sign-in")
                                    adoptSession(launch.token)
                                    sessionRenewal.onFreshSession()
                                    tokenManager.clearInteractiveLoginNeeded()
                                }
                                launch.token
                            }
                            is ai.ciris.mobile.shared.auth.LaunchSession.SignIn -> {
                                // A refused session still goes down the path below (the provider's silent
                                // renewal, the phone's sheet): the remember token adds a way in, never removes one.
                                platformLog(TAG, "[INFO][auth] stay signed in: ${launch.resume}" + if (tried == null) " — the sign-in screen" else " — the launch check decides")
                                tried
                            }
                        }
                        if (storedToken != null) {
                            platformLog(TAG, "[INFO] Keeping this process's live session: ${storedToken.take(8)}...${storedToken.takeLast(4)}")
                            startupViewModel.setStatus(LocalizationHelper.getString("mobile.status_token_loaded"))

                            // Check token validity and refresh if needed
                            // NOTE: storedToken is a CIRIS access token, not a Google ID token
                            // If refresh is needed, tokenManager will call onSilentSignInRequested
                            // which gets a Google ID token, then onTokenRefreshed callback
                            // exchanges it for a new CIRIS token
                            tokenExchangeComplete = true // Assume no exchange needed initially
                            startupViewModel.setStatus(LocalizationHelper.getString("mobile.status_checking_expiry"))
                            val tokenValid = tokenManager.checkAndRefreshToken(storedToken)

                            if (tokenValid) {
                                // Check if exchange was triggered (callback sets this to false)
                                if (!tokenExchangeComplete) {
                                    // Token was refreshed - wait for Google->CIRIS exchange to complete
                                    PlatformLogger.i(TAG, " Token was refreshed, waiting for CIRIS token exchange...")
                                    startupViewModel.setStatus(LocalizationHelper.getString("mobile.status_refreshing_token"))
                                    var waitCount = 0
                                    while (!tokenExchangeComplete && waitCount < 50) {
                                        kotlinx.coroutines.delay(100)
                                        waitCount++
                                        if (waitCount % 10 == 0) {
                                            startupViewModel.setStatus("Token exchange... ${waitCount/10}s")
                                        }
                                    }
                                    if (tokenExchangeComplete) {
                                        PlatformLogger.i(TAG, " Token exchange completed")
                                        startupViewModel.setStatus("Token exchange complete")
                                    } else {
                                        PlatformLogger.w(TAG, " Token exchange timed out")
                                        startupViewModel.setStatus("Token exchange timeout")
                                    }
                                } else {
                                    // Token was valid without refresh - but we need to verify it works with the backend
                                    // (backend may have restarted, invalidating old tokens)
                                    PlatformLogger.i(TAG, " Stored token not expired, verifying with backend...")
                                    startupViewModel.setStatus(LocalizationHelper.getString("mobile.status_verifying_token"))
                                    // Renew it while it is live, so a phone used daily never
                                    // meets a sign-in (auth/SessionRenewal).
                                    //
                                    // RENEWED BEFORE IT IS PUBLISHED (CIRISClient#455). The node
                                    // revokes the session it renews, and everything keyed on
                                    // currentAccessToken (the approval watch among them) starts
                                    // reading the moment it is set: published first, the stored
                                    // session was read with and revoked in the same second, and
                                    // the watch's first read answered 401 on every launch. Inside
                                    // the client's gate, so a read already out waits for the swap.
                                    //
                                    // AND BEFORE THE CLIENT HOLDS IT (CIRISClient#476). The stored
                                    // session used to go onto the client first, for the check below,
                                    // and every read not keyed on currentAccessToken carried it into
                                    // the renewal that revoked it. Now the session the node is about
                                    // to revoke is sent on one request only, the renewal itself.
                                    val renewed = if (signInLock.state.value.changeable) {
                                        apiClient.sessionGate.settling {
                                            sessionRenewal.renewIfDue(storedToken)?.also { adoptSession(it) }
                                        }
                                    } else null
                                    if (renewed == null) apiClient.setAccessToken(storedToken)

                                    // Test API call to verify token is actually accepted
                                    try {
                                        // ASK THE SESSION, NOT THE NODE (iPhone, agent 3.0.10 over 3.0.3,
                                        // 2026-12-15). A node answers its status without a session, so a
                                        // refused session passed this check as "verified OK" and was kept:
                                        // every screen then said "invalid or expired session" and nothing
                                        // offered a sign-in. `/v1/auth/me` is the session's own answer; only
                                        // when it cannot tell does the status read below decide, as before.
                                        if (ai.ciris.mobile.shared.auth.launchSessionRefused(
                                                renewed = renewed != null,
                                                live = { apiClient.sessionLiveness(storedToken) },
                                            )
                                        ) {
                                            throw Exception("401 Unauthorized: the node refused the stored session")
                                        }
                                        val status = apiClient.getSystemStatus()
                                        PlatformLogger.i(TAG, " Token verified OK - backend status: ${status.status}")
                                        startupViewModel.setStatus("Token verified OK")
                                        // Token verified OK - use it.
                                        if (renewed != null) {
                                            platformLog(TAG, "[INFO][auth] session renewed at launch")
                                        } else {
                                            onTokenUpdated?.invoke(storedToken)
                                            currentAccessToken = storedToken
                                        }
                                        apiClient.logTokenState()
                                    } catch (e: Exception) {
                                        val errorMsg = e.message ?: ""
                                        if (errorMsg.contains("401") || errorMsg.contains("Unauthorized", ignoreCase = true)) {
                                            PlatformLogger.w(TAG, " Token rejected by backend (401) - triggering refresh")
                                            startupViewModel.setStatus(LocalizationHelper.getString("mobile.status_token_rejected"))
                                            tokenManager.on401Error()
                                            // Wait for refresh to complete - callback will set apiClient token
                                            var refreshWait = 0
                                            while (refreshWait < 50 && !tokenManager.needsInteractiveLogin.value) {
                                                kotlinx.coroutines.delay(100)
                                                refreshWait++
                                                if (refreshWait % 10 == 0) {
                                                    startupViewModel.setStatus("Refreshing... ${refreshWait/10}s")
                                                }
                                                // Check if token exchange completed (callback sets this)
                                                if (tokenExchangeComplete && currentAccessToken != storedToken) {
                                                    PlatformLogger.i(TAG, " Token exchange completed after refresh")
                                                    startupViewModel.setStatus("Token refreshed!")
                                                    break
                                                }
                                            }
                                            // Token was refreshed by callback - don't overwrite with old token
                                            apiClient.logTokenState()
                                        } else {
                                            PlatformLogger.w(TAG, " Backend check failed (non-auth): ${e.message}")
                                            startupViewModel.setStatus("Backend error: ${e.message?.take(30)}")
                                            // Non-401 error - use stored token anyway (unless it was
                                            // renewed above: the renewed one is already held everywhere,
                                            // and the stored one is revoked).
                                            if (renewed == null) {
                                                onTokenUpdated?.invoke(storedToken)
                                                currentAccessToken = storedToken
                                            }
                                            apiClient.logTokenState()
                                        }
                                    }
                                }

                                // Wait for agent to reach WORK state before showing Interact
                                // NOTE: Don't call setPhase() here - it would cancel this LaunchedEffect!
                                // The status message is sufficient for user feedback
                                // Keep timer running during backend polling
                                startupViewModel.setKeepTimerAlive(true)
                                startupViewModel.setStatus(
                                    if (shouldWaitForAgent()) LocalizationHelper.getString("mobile.status_waiting_agent")
                                    else LocalizationHelper.getString("mobile.status_connecting")
                                )

                                // Poll for WORK state with timeout
                                var agentReady = false
                                var inDegradedMode = false
                                var pollAttempts = 0
                                val maxPollAttempts = 150 // 30 seconds (150 * 200ms)
                                var lastState = "UNKNOWN"

                                if (!shouldWaitForAgent()) {
                                    // NODE mode, or a gate that has not answered yet — either
                                    // way there is no cognitive brain / WORK state to wait for.
                                    PlatformLogger.i(TAG, " No agent to wait for (clientMode=${clientMode ?: "unprobed"}) — skipping WORK-state wait")
                                    startupViewModel.setStatus(LocalizationHelper.getString("mobile.status_ready"))
                                    agentReady = true
                                }

                                // Quick check for degraded mode via health endpoint (agent only)
                                if (shouldWaitForAgent()) {
                                    try {
                                        val health = apiClient.getSystemHealth()
                                        if (health.degradedMode) {
                                            PlatformLogger.i(TAG, " Degraded mode detected - no working LLM provider")
                                            startupViewModel.setStatus("Running in limited mode (no LLM)")
                                            inDegradedMode = true
                                            agentReady = true  // Skip waiting for WORK state
                                        }
                                    } catch (e: Exception) {
                                        PlatformLogger.d(TAG, " Could not check degraded mode: ${e.message?.take(30)}")
                                    }
                                }

                                // Only wait for WORK state if not in degraded mode
                                while (pollAttempts < maxPollAttempts && !agentReady) {
                                    try {
                                        val status = apiClient.getSystemStatus()
                                        val cogState = (status.cognitive_state ?: "UNKNOWN").uppercase()

                                        if (cogState != lastState) {
                                            PlatformLogger.i(TAG, " Agent state: $cogState")
                                            startupViewModel.setStatus(LocalizationHelper.getString("mobile.status_agent_state", mapOf("state" to cogState.toString())))
                                            lastState = cogState
                                        }

                                        if (cogState == "WORK") {
                                            PlatformLogger.i(TAG, " Agent reached WORK state!")
                                            agentReady = true
                                            break
                                        }
                                    } catch (e: Exception) {
                                        // Server not ready yet, keep polling
                                        if (pollAttempts % 10 == 0) {
                                            PlatformLogger.d(TAG, " Waiting for server... (${e.message?.take(30)})")
                                            startupViewModel.setStatus(LocalizationHelper.getString("mobile.status_connecting_backend"))
                                        }
                                    }
                                    kotlinx.coroutines.delay(200)
                                    pollAttempts++
                                }

                                if (!agentReady) {
                                    PlatformLogger.w(TAG, " Agent did not reach WORK state within timeout, proceeding anyway")
                                    startupViewModel.setStatus(LocalizationHelper.getString("mobile.status_agent_ready_timeout"))
                                } else {
                                    // `shouldWaitForAgent`, not `isAgentMode`: this line
                                    // reports the OUTCOME of the wait above, and on an
                                    // unprobed gate that wait was skipped after setting
                                    // "Node ready" — the agent default contradicted it.
                                    startupViewModel.setStatus(LocalizationHelper.getString(if (shouldWaitForAgent()) "mobile.backend_live" else "mobile.status_ready"))
                                }

                                // Brief pause to show ready state. Not for a screen recreated
                                // over a running backend: there was no start to show ready,
                                // and the person is waiting to be back where they were.
                                if (!(heldAtCreation != null && overRunningBackend())) kotlinx.coroutines.delay(500)

                                // Stop timer before navigating away
                                startupViewModel.setKeepTimerAlive(false)

                                // Trigger data loading now that we have auth
                                PlatformLogger.i(TAG, " Triggering data load for ViewModels after token set")
                                billingViewModel.loadBalance()
                                adaptersViewModel.fetchAdapters()
                                interactViewModel.startPolling() // Start polling now that token is set
                                // NO TRUST READ FROM THE LAUNCH (CIRISClient#476). A second read of
                                // /v1/system/verify-status ran here "at boot" and only logged its answer. The
                                // trust chip has one reader (TrustChipPoll, started by startPolling above,
                                // CSD-010 §3), and the launch waits on nothing about attestation.

                                // A session the node refused, with no silent path, is a
                                // sign-in: Login, or on a phone the sheet over the app.
                                val route = ai.ciris.mobile.shared.auth.launchRoute(
                                    signInLock.state.value, storedToken, tokenManager.needsInteractiveLogin.value,
                                )
                                // A screen recreated over a running backend returns the person
                                // to where they were, not to the landing (CIRISClient#459). Only
                                // where the session is open: a sign-in lands where it always did.
                                val resumed = if (route == ai.ciris.mobile.shared.auth.LaunchRoute.HOME) {
                                    resumeTarget(heldAtCreation, overRunningBackend())
                                } else null
                                platformLog(
                                    TAG,
                                    "[INFO][resume] held=${heldAtCreation?.let { it::class.simpleName }} " +
                                        "overRunningBackend=${overRunningBackend()} route=$route -> " +
                                        (resumed?.let { "back to ${it::class.simpleName}" } ?: "the ordinary landing"),
                                )
                                currentScreen = resumed ?: launchScreenFor(route)
                            } else {
                                // Token invalid and couldn't refresh - need interactive login
                                PlatformLogger.i(TAG, " Token invalid/expired and silent refresh failed - redirecting to login")
                                currentScreen = launchScreenFor(
                                    ai.ciris.mobile.shared.auth.launchRoute(signInLock.state.value, storedToken, needsSignIn = true),
                                )
                            }
                        } else {
                            platformLog(TAG, "[WARN] No stored token found, redirecting to login")
                            startupViewModel.setStatus("No stored token, login required")
                            kotlinx.coroutines.delay(500)
                            currentScreen = Screen.Login
                        }
                    }
                    .onFailure { e ->
                        platformLog(TAG, "[ERROR] Failed to load stored token: ${e::class.simpleName}: ${e.message}")
                        startupViewModel.setStatus("Token error: ${e.message?.take(30)}")
                        kotlinx.coroutines.delay(1000) // Show error briefly
                        currentScreen = Screen.Login
                    }
            }
        }
    }

    // Collect theme preferences for immediate application
    val brightnessPreference by settingsViewModel.brightnessPreference.collectAsState()
    val selectedColorTheme by settingsViewModel.colorTheme.collectAsState()
    val systemInDarkTheme = isSystemInDarkTheme()
    val isDarkMode = when (brightnessPreference) {
        BrightnessPreference.LIGHT -> false
        BrightnessPreference.DARK -> true
        BrightnessPreference.SYSTEM -> systemInDarkTheme
    }

    // The ground follows the brightness preference exactly as the Material
    // scheme did; CirisTheme resolves the sixteen tokens for it AND builds the
    // Material scheme (neutrals from the tokens, accents from the chosen
    // ColorTheme) — see ui/theme/CirisTheme.kt.
    val ground = if (isDarkMode) Ground.INSTRUMENT else Ground.PAPER

    // The first run's band, one for the app: the wizard's steps and the pass after it draw one school, which stays
    // where it is from one to the next (FirstRunBand).
    val firstRunBand = remember { ai.ciris.mobile.shared.ui.primitives.FirstRunBand() }
    // Provide localization to entire Compose tree
    CompositionLocalProvider(
        LocalLocalization provides localizationManager,
        ai.ciris.mobile.shared.ui.primitives.LocalFirstRunBand provides firstRunBand,
    ) {
        CirisTheme(ground = ground, accent = selectedColorTheme) {
            // The system bars' icons read on the ground the app draws, not on the system's theme: the root says the
            // theme's ground, and a screen with its own (the navy startup screen) says its own above it.
            ai.ciris.mobile.shared.platform.SystemBarIcons(darkGround = ground == Ground.INSTRUMENT)
            ai.ciris.mobile.shared.platform.PlatformSystemBarIcons(
                darkGround = ai.ciris.mobile.shared.platform.SystemBars.darkGround ?: (ground == Ground.INSTRUMENT),
            )
            if (agentRoutesGate == ai.ciris.mobile.shared.platform.NodeRoutes.Gate.NODE_TOO_OLD) {
                ai.ciris.mobile.shared.ui.screens.NodeTooOldForAppScreen()
                return@CirisTheme
            }
            // ─── 2.9.4 — Epistemic Commons sidebar shell ─────────────────────
            // Pre-login screens (Startup/Login/Setup/ServerConnection) have no
            // shell and fill the window. After login the circles shell is the
            // SOLE navigation chrome.
            val activeSurface = screenToSurface(currentScreen)
            val showSidebar = currentScreen !is Screen.Startup &&
                currentScreen !is Screen.Login &&
                currentScreen !is Screen.MeshUpgraded &&
                currentScreen !is Screen.Setup &&
                currentScreen !is Screen.ServerConnection
            // CIRIS Capacity Score state — hoisted from InteractViewModel so
            // HealthReputationScreen renders the same StateFlow that drives
            // the cell-viz dials. Anti-Goodhart constraint per FSD-002 §4.7:
            // operator-facing render only; never re-injected into the agent
            // context.
            val capacityForCard by interactViewModel.cellVizState.collectAsState()
            val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current

            // Ringing (CSD-134; CIRISServer 0.5.255): while signed in to a node that serves
            // calls, this device hears when someone in a room starts one. It rings only
            // while the app runs; waking a backgrounded phone is CIRISServer#24.
            val callsServed = nodeCapabilities.hasFeature(ai.ciris.mobile.shared.models.capability.Capability.CHAT_CALL) &&
                nodeCapabilities.hasFeature(ai.ciris.mobile.shared.models.capability.Capability.CHAT_CALL_RING)
            val ringScope = rememberCoroutineScope()
            val ringWatcher = remember(effectiveNodeUrl) {
                ai.ciris.mobile.shared.calls.RingWatcher(apiClient.ringTransport(effectiveNodeUrl), ringScope)
            }
            DisposableEffect(ringWatcher, callsServed, showSidebar) {
                if (callsServed && showSidebar) ringWatcher.start()
                onDispose { ringWatcher.stop() }
            }

            // ─── The call this device is in (CSD-134 §2.3, CIRISClient#500) ──
            // Held by the app, not by the call screen: looking at another room keeps the
            // call, which is then the call bar on every screen. On a phone the background still
            // leaves it; a desktop window's ON_STOP (minimised, or another window took focus) does
            // not (ActiveCalls.backgroundLeavesCall, CIRISClient#584).
            val activeCalls = remember { ai.ciris.mobile.shared.calls.ActiveCalls<ai.ciris.mobile.shared.viewmodels.CallViewModel>() }
            val activeCall by activeCalls.active.collectAsState()
            val activeCallState = activeCall?.call?.state?.collectAsState()?.value
            val onActiveCallScreen = activeCall != null &&
                (currentScreen as? Screen.Call)?.room?.communityId == activeCall?.room
            LaunchedEffect(activeCall, activeCallState, onActiveCallScreen) { activeCalls.endedAway(onActiveCallScreen) }
            LaunchedEffect(effectiveNodeUrl) { activeCalls.nodeChanged(effectiveNodeUrl) }
            run {
                val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
                DisposableEffect(lifecycle, activeCalls) {
                    val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                        if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) activeCalls.backgrounded()
                    }
                    lifecycle.addObserver(observer)
                    onDispose { lifecycle.removeObserver(observer) }
                }
            }
            // A call in another room asks first; nothing is left until the person answers.
            var secondCall by remember { mutableStateOf<Screen.Call?>(null) }
            // The held call's room as it was opened (a pair's contact, a room's count), to go back to it.
            var activeCallRoute by remember { mutableStateOf<Screen.UserChat?>(null) }
            fun openCall(target: Screen.Call) {
                if (activeCalls.needsConfirm(target.room.communityId)) secondCall = target
                else currentScreen = target
            }
            secondCall?.let { target ->
                ai.ciris.mobile.shared.ui.screens.SecondCallConfirm(
                    currentRoom = activeCall?.label ?: "",
                    onLeaveAndJoin = { activeCalls.leave(); secondCall = null; currentScreen = target },
                    onStay = { secondCall = null },
                )
            }
            // Screen.SkillStudio: out of the screen switch for the same reason as the call's screen below.
            val skillStudioScreenContent: @Composable () -> Unit = {
                // Collect SkillStudioViewModel state
                val skillStudioState by skillStudioViewModel.state.collectAsState()
                val skillStudioDialogState by skillStudioViewModel.dialogState.collectAsState()
                // CSD-015: the paste door and the held list (SkillImportViewModel).
                val heldSkills by skillImportViewModel.importedSkills.collectAsState()
                val pendingRemoval by skillImportViewModel.pendingRemoval.collectAsState()
                val showPasteDoor by skillImportViewModel.showImportDialog.collectAsState()
                val importPhase by skillImportViewModel.importPhase.collectAsState()
                val skillMdContent by skillImportViewModel.skillMdContent.collectAsState()
                val sourceUrl by skillImportViewModel.sourceUrl.collectAsState()
                val skillPreview by skillImportViewModel.preview.collectAsState()
                val importResult by skillImportViewModel.importResult.collectAsState()
                val isSkillLoading by skillImportViewModel.isLoading.collectAsState()
                val skillError by skillImportViewModel.error.collectAsState()
                LaunchedEffect(Unit) { skillImportViewModel.fetchImportedSkills() }
                if (showPasteDoor) {
                    SkillImportDialog(
                        phase = importPhase,
                        skillMdContent = skillMdContent,
                        sourceUrl = sourceUrl,
                        preview = skillPreview,
                        importResult = importResult,
                        isLoading = isSkillLoading,
                        error = skillError,
                        onContentChanged = { skillImportViewModel.updateSkillMdContent(it) },
                        onSourceUrlChanged = { skillImportViewModel.updateSourceUrl(it) },
                        onPreview = { skillImportViewModel.previewSkill() },
                        onImport = { skillImportViewModel.importSkill() },
                        onDismiss = { skillImportViewModel.closeImportDialog() }
                    )
                }
                pendingRemoval?.let { skill ->
                    ai.ciris.mobile.shared.ui.screens.SkillRemovalSheet(
                        skill = skill,
                        onConfirm = { skillImportViewModel.confirmRemoval() },
                        onDismiss = { skillImportViewModel.cancelRemoval() }
                    )
                }

                // Initialize with new draft when entering screen
                LaunchedEffect(Unit) {
                    PlatformLogger.i("CIRISApp", "[Screen.SkillStudio] Opening skill studio")
                    skillStudioViewModel.createNewDraft()
                }

                SkillStudioScreen(
                    state = skillStudioState,
                    dialogState = skillStudioDialogState,
                    heldSkills = {
                        ai.ciris.mobile.shared.ui.screens.SkillsHeldSection(
                            state = heldSkills,
                            onPaste = { skillImportViewModel.openImportDialog() },
                            onRemove = { skillImportViewModel.requestRemoval(it) }
                        )
                    },
                    onNavigateBack = {
                        PlatformLogger.i("CIRISApp", "[Screen.SkillStudio] Navigating back to Adapters")
                        currentScreen = Screen.Adapters
                    },
                    onCreateNew = { skillStudioViewModel.createNewDraft() },
                    onShowPreview = { skillStudioViewModel.showPreview() },
                    onBackToEditing = { skillStudioViewModel.backToEditing() },
                    onImport = { skillStudioViewModel.importAsAdapter() },
                    onValidateAndImport = { skillStudioViewModel.validateAndShowSecurityReport() },
                    // Metadata
                    onUpdateName = { skillStudioViewModel.updateName(it) },
                    onUpdateDescription = { skillStudioViewModel.updateDescription(it) },
                    onUpdateVersion = { skillStudioViewModel.updateVersion(it) },
                    onUpdateCategory = { skillStudioViewModel.updateCategory(it) },
                    onUpdateInstructions = { skillStudioViewModel.updateInstructions(it) },
                    onShowAddTagDialog = { skillStudioViewModel.showAddTagDialog() },
                    onAddTag = { skillStudioViewModel.addTag(it) },
                    onRemoveTag = { skillStudioViewModel.removeTag(it) },
                    // Tools
                    onShowAddToolDialog = { skillStudioViewModel.showAddToolDialog() },
                    onShowEditToolDialog = { skillStudioViewModel.showEditToolDialog(it) },
                    onSaveTool = { skillStudioViewModel.saveTool(it) },
                    onDeleteTool = { skillStudioViewModel.deleteTool(it) },
                    // Parameters
                    onShowAddParameterDialog = { skillStudioViewModel.showAddParameterDialog(it) },
                    onSaveParameter = { skillStudioViewModel.saveParameter(it) },
                    onDeleteParameter = { toolIdx, paramIdx -> skillStudioViewModel.deleteParameter(toolIdx, paramIdx) },
                    // Env Vars
                    onShowAddEnvVarDialog = { skillStudioViewModel.showAddEnvVarDialog() },
                    onShowEditEnvVarDialog = { skillStudioViewModel.showEditEnvVarDialog(it) },
                    onSaveEnvVar = { skillStudioViewModel.saveEnvVar(it) },
                    onDeleteEnvVar = { skillStudioViewModel.deleteEnvVar(it) },
                    // Binaries
                    onAddBinary = { skillStudioViewModel.addBinary(it) },
                    onRemoveBinary = { skillStudioViewModel.removeBinary(it) },
                    // Card expansion
                    onToggleCard = { skillStudioViewModel.toggleCardExpansion(it) },
                    // Dialog
                    onDismissDialog = { skillStudioViewModel.dismissDialog() },
                    // Preview tabs
                    onSetPreviewTab = { skillStudioViewModel.setPreviewTab(it) }
                )
            }
            // Screen.Adapters: out of the screen switch for the same reason as the call's screen below.
            val adaptersScreenContent: @Composable () -> Unit = {
                val adaptersList by adaptersViewModel.adapters.collectAsState()
                val isAdaptersConnected by adaptersViewModel.isConnected.collectAsState()
                val isAdaptersLoading by adaptersViewModel.isLoading.collectAsState()
                val adaptersStatusMessage by adaptersViewModel.statusMessage.collectAsState()
                val adaptersOperationInProgress by adaptersViewModel.operationInProgress.collectAsState()
                val adaptersListFailure by adaptersViewModel.listFailure.collectAsState()
                // Wizard state
                val showWizardDialog by adaptersViewModel.showWizardDialog.collectAsState()
                val loadableAdapters by adaptersViewModel.loadableAdapters.collectAsState()
                val wizardSession by adaptersViewModel.wizardSession.collectAsState()
                val wizardError by adaptersViewModel.wizardError.collectAsState()
                val wizardLoading by adaptersViewModel.wizardLoading.collectAsState()
                val discoveredItems by adaptersViewModel.discoveredItems.collectAsState()
                val discoveryExecuted by adaptersViewModel.discoveryExecuted.collectAsState()
                // Expansion state
                val expandedAdapterIds by adaptersViewModel.expandedAdapterIds.collectAsState()
                val adapterDetails by adaptersViewModel.adapterDetails.collectAsState()

                PlatformLogger.d("CIRISApp", "[Screen.Adapters] Rendering adapters screen: " +
                        "adapters=${adaptersList.size}, connected=$isAdaptersConnected, " +
                        "isLoading=$isAdaptersLoading, operationInProgress=$adaptersOperationInProgress")

                // Fetch adapters immediately and start polling when screen is visible
                DisposableEffect(Unit) {
                    PlatformLogger.i("CIRISApp", "[Screen.Adapters] Fetching adapters and starting polling")
                    adaptersViewModel.fetchAdapters()  // Immediate fetch on screen entry
                    adaptersViewModel.startPolling()   // Then poll for updates
                    onDispose {
                        PlatformLogger.i("CIRISApp", "[Screen.Adapters] Stopping adapter polling")
                        adaptersViewModel.stopPolling()
                    }
                }

                // Log status messages
                LaunchedEffect(adaptersStatusMessage) {
                    if (adaptersStatusMessage != null) {
                        PlatformLogger.i("CIRISApp", "[Screen.Adapters] Status: $adaptersStatusMessage")
                    }
                }

                AdaptersScreen(
                    adapters = adaptersList,
                    listFailure = adaptersListFailure,
                    isConnected = isAdaptersConnected,
                    isLoading = isAdaptersLoading || adaptersOperationInProgress,
                    expandedAdapterIds = expandedAdapterIds,
                    adapterDetails = adapterDetails,
                    onToggleExpanded = { adapterId ->
                        PlatformLogger.d("CIRISApp", "[Screen.Adapters] Toggling expansion for: $adapterId")
                        adaptersViewModel.toggleExpanded(adapterId)
                    },
                    onEditConfig = { adapterType ->
                        PlatformLogger.i("CIRISApp", "[Screen.Adapters] Edit config for: $adapterType")
                        adaptersViewModel.editAdapterConfig(adapterType)
                    },
                    onReauthAdapter = { adapterType, authStepId ->
                        PlatformLogger.i("CIRISApp", "[Screen.Adapters] Re-auth for: $adapterType, authStepId=$authStepId")
                        adaptersViewModel.reauthAdapter(adapterType, authStepId)
                    },
                    onReloadAdapter = { adapterId ->
                        PlatformLogger.i("CIRISApp", "[Screen.Adapters] Reloading adapter: $adapterId")
                        adaptersViewModel.reloadAdapter(adapterId)
                    },
                    onRemoveAdapter = { adapterId ->
                        PlatformLogger.i("CIRISApp", "[Screen.Adapters] Removing adapter: $adapterId")
                        adaptersViewModel.removeAdapter(adapterId)
                    },
                    onAddAdapter = {
                        PlatformLogger.i("CIRISApp", "[Screen.Adapters] Add adapter requested")
                        adaptersViewModel.addAdapter()
                    },
                    onRefresh = {
                        PlatformLogger.i("CIRISApp", "[Screen.Adapters] User triggered refresh")
                        adaptersViewModel.refresh()
                    },
                    onImportSkill = {
                        // CSD-015: the paste door lives on the Skills card now
                        // (the former Screen.SkillImport folded into SkillStudio).
                        PlatformLogger.i("CIRISApp", "[Screen.Adapters] Import skill requested")
                        skillImportViewModel.openImportDialog()
                        currentScreen = Screen.SkillStudio
                    },
                    onSkillStudio = {
                        PlatformLogger.i("CIRISApp", "[Screen.Adapters] Skill Studio requested")
                        currentScreen = Screen.SkillStudio
                    },
                    onNavigateBack = {
                        PlatformLogger.i("CIRISApp", "[Screen.Adapters] Navigating back to Interact")
                        currentScreen = Screen.Interact
                    },
                    // Connectors (CSD-020 §7): database credentials handed to the SQL adapter.
                    connectorsSection = {
                        val connectorsVm: ai.ciris.mobile.shared.viewmodels.AdapterConnectorsViewModel = viewModel {
                            ai.ciris.mobile.shared.viewmodels.AdapterConnectorsViewModel(
                                ai.ciris.mobile.shared.viewmodels.connectorsBackendOf(apiClient),
                            )
                        }
                        LaunchedEffect(Unit) { connectorsVm.load() }
                        ai.ciris.mobile.shared.ui.screens.AdapterConnectorsSection(
                            list = connectorsVm.list.collectAsState().value,
                            tests = connectorsVm.tests.collectAsState().value,
                            removeRefused = connectorsVm.removeRefused.collectAsState().value,
                            onTest = { id -> connectorsVm.test(id) },
                            onRemove = { id -> connectorsVm.remove(id) },
                        )
                    },
                )

                // Adapter wizard dialog - show when dialog is open OR when there's an error to display
                val currentOauthUrl by adaptersViewModel.oauthUrl.collectAsState()
                val awaitingOAuthCallback by adaptersViewModel.awaitingOAuthCallback.collectAsState()
                val selectOptions by adaptersViewModel.selectOptions.collectAsState()

                if (showWizardDialog || wizardError != null) {
                    AdapterWizardDialog(
                        loadableAdapters = loadableAdapters,
                        wizardSession = wizardSession,
                        isLoading = wizardLoading,
                        error = wizardError,
                        discoveredItems = discoveredItems,
                        discoveryExecuted = discoveryExecuted,
                        oauthUrl = currentOauthUrl,
                        awaitingOAuthCallback = awaitingOAuthCallback,
                        selectOptions = selectOptions,
                        onSelectType = { adapterType ->
                            PlatformLogger.i("CIRISApp", "[AdapterWizard] Selected type: $adapterType")
                            adaptersViewModel.startWizard(adapterType)
                        },
                        onLoadDirectly = { adapterType ->
                            PlatformLogger.i("CIRISApp", "[AdapterWizard] Loading directly: $adapterType")
                            adaptersViewModel.loadAdapterDirectly(adapterType)
                        },
                        onSubmitStep = { stepData ->
                            PlatformLogger.i("CIRISApp", "[AdapterWizard] Submitting step with ${stepData.size} fields")
                            adaptersViewModel.submitWizardStep(stepData)
                        },
                        onSelectDiscoveredItem = { item ->
                            PlatformLogger.i("CIRISApp", "[AdapterWizard] Selected discovered item: ${item.label}")
                            adaptersViewModel.selectDiscoveredItem(item)
                        },
                        onSubmitManualUrl = { url ->
                            PlatformLogger.i("CIRISApp", "[AdapterWizard] Submitting manual URL: $url")
                            adaptersViewModel.submitManualUrl(url)
                        },
                        onRetryDiscovery = {
                            PlatformLogger.i("CIRISApp", "[AdapterWizard] Retrying discovery")
                            adaptersViewModel.executeDiscoveryStep()
                        },
                        onInitiateOAuth = {
                            PlatformLogger.i("CIRISApp", "[AdapterWizard] Initiating OAuth")
                            adaptersViewModel.initiateOAuthStep()
                        },
                        onCheckOAuthStatus = {
                            adaptersViewModel.checkOAuthOnResume()
                        },
                        onBack = {
                            PlatformLogger.i("CIRISApp", "[AdapterWizard] Back pressed")
                            adaptersViewModel.wizardBack()
                        },
                        onDismiss = {
                            PlatformLogger.i("CIRISApp", "[AdapterWizard] Dialog dismissed")
                            adaptersViewModel.closeWizard()
                        }
                    )
                }
            }
            // Screen.WiseAuthority: out of the screen switch for the same reason as the call's screen below.
            val wiseAuthorityScreenContent: @Composable () -> Unit = {
                val waStatus by wiseAuthorityViewModel.waStatus.collectAsState()
                val deferrals by wiseAuthorityViewModel.deferrals.collectAsState()
                val isWALoading by wiseAuthorityViewModel.isLoading.collectAsState()
                val isResolving by wiseAuthorityViewModel.isResolving.collectAsState()
                val waError by wiseAuthorityViewModel.error.collectAsState()
                val waSuccess by wiseAuthorityViewModel.successMessage.collectAsState()
                val approvals by wiseAuthorityViewModel.approvals.collectAsState()
                val budgetCapability by wiseAuthorityViewModel.budgetCapability.collectAsState()
                val selectedBudgetState by wiseAuthorityViewModel.selectedBudgetState.collectAsState()

                // Start/stop polling based on screen visibility
                DisposableEffect(Unit) {
                    PlatformLogger.i(TAG, "[Screen.WiseAuthority] Starting WA polling")
                    wiseAuthorityViewModel.startPolling()
                    onDispose {
                        PlatformLogger.i(TAG, "[Screen.WiseAuthority] Stopping WA polling")
                        wiseAuthorityViewModel.stopPolling()
                    }
                }

                PlatformLogger.d("CIRISApp", "[Screen.WiseAuthority] Rendering WA screen: " +
                        "status=${waStatus?.serviceHealthy}, deferrals=${deferrals.size}, " +
                        "isLoading=$isWALoading, isResolving=$isResolving")

                // Log status/error messages
                LaunchedEffect(waError) {
                    if (waError != null) {
                        PlatformLogger.w("CIRISApp", "[Screen.WiseAuthority] Error: $waError")
                    }
                }
                LaunchedEffect(waSuccess) {
                    if (waSuccess != null) {
                        PlatformLogger.i("CIRISApp", "[Screen.WiseAuthority] Success: $waSuccess")
                        wiseAuthorityViewModel.clearSuccess()
                    }
                }

                val waAlertsBlocked by wiseAuthorityViewModel.notificationsBlocked.collectAsState()
                val deferralMeta by wiseAuthorityViewModel.deferralMeta.collectAsState()
                val identityOutcome by wiseAuthorityViewModel.identityOutcome.collectAsState()
                WiseAuthorityScreen(
                    waStatus = waStatus,
                    deferrals = deferrals,
                    deferralMeta = deferralMeta,
                    identityOutcome = identityOutcome,
                    onResolveIdentity = { deferralId, resolution, guidance, subject ->
                        PlatformLogger.i("CIRISApp", "[Screen.WiseAuthority] Resolving identity deferral: $deferralId -> $resolution")
                        wiseAuthorityViewModel.resolveIdentityDeferral(deferralId, resolution, guidance, subject)
                    },
                    onIdentityOutcomeSeen = { wiseAuthorityViewModel.clearIdentityOutcome() },
                    notificationsBlocked = waAlertsBlocked,
                    isLoading = isWALoading,
                    isResolving = isResolving,
                    onResolveDeferral = { deferralId, resolution, guidance ->
                        PlatformLogger.i("CIRISApp", "[Screen.WiseAuthority] Resolving deferral: $deferralId -> $resolution")
                        wiseAuthorityViewModel.resolveDeferral(deferralId, resolution, guidance)
                    },
                    onRefresh = {
                        PlatformLogger.i("CIRISApp", "[Screen.WiseAuthority] User triggered refresh")
                        wiseAuthorityViewModel.refresh()
                    },
                    onNavigateBack = {
                        PlatformLogger.i("CIRISApp", "[Screen.WiseAuthority] Navigating back to Interact")
                        currentScreen = Screen.Interact
                    },
                    approvals = approvals,
                    budgetCapability = budgetCapability,
                    // Grant + spend ledger + remaining trust envelope for the
                    // open approval, fetched from GET /v1/tickets/{id}/budget.
                    // The headroom is the same number the spend gate applies;
                    // null when the agent resolves no envelope, in which case the
                    // row is simply omitted.
                    selectedBudgetState = selectedBudgetState,
                    onApprovalOpened = { approvalId ->
                        wiseAuthorityViewModel.loadBudgetState(approvalId)
                    },
                    onApprovalClosed = { wiseAuthorityViewModel.clearBudgetState() },
                    onGrantBudget = { approvalId, amount, currency, expiryHours, reason, promote, overGrantConfirmed ->
                        PlatformLogger.i(
                            "CIRISApp",
                            "[Screen.WiseAuthority] Granting budget $amount $currency on $approvalId " +
                                "(promote=$promote, overGrantConfirmed=$overGrantConfirmed)"
                        )
                        wiseAuthorityViewModel.grantBudget(
                            approvalId = approvalId,
                            amount = amount,
                            currency = currency,
                            purpose = reason.ifBlank {
                                approvals.firstOrNull { it.id == approvalId }
                                    ?.requestedBudget?.purpose.orEmpty()
                            },
                            expiresInHours = expiryHours,
                            promote = promote,
                            overGrantConfirmed = overGrantConfirmed,
                        )
                    },
                    onPromoteProposal = { approvalId, note ->
                        PlatformLogger.i("CIRISApp", "[Screen.WiseAuthority] Promoting proposal $approvalId")
                        wiseAuthorityViewModel.promoteProposal(approvalId, note.ifBlank { null })
                    },
                    onRejectProposal = { approvalId, reason ->
                        PlatformLogger.i("CIRISApp", "[Screen.WiseAuthority] Rejecting proposal $approvalId")
                        wiseAuthorityViewModel.rejectProposal(approvalId, reason.ifBlank { null })
                    },
                    onDeferProposal = { approvalId, note ->
                        PlatformLogger.i("CIRISApp", "[Screen.WiseAuthority] Deferring proposal $approvalId")
                        wiseAuthorityViewModel.deferProposal(approvalId, note.ifBlank { null })
                    },
                )
            }
            // The call's own screen. A lambda of its own, beside the screen switch and not inside it: that
            // switch is one method, and it had grown past the size the Android compiler writes (a method is
            // at most 64 KB; `mainScreenContent` did not compile for Android on main at d8d2dc84).
            val callScreen: @Composable (Screen.Call) -> Unit = { call ->
                // The call itself, only where the node serves the call routes (CSD-134).
                // Test mode captures a tone and a test pattern: the runner has no devices.
                val roomId = call.room.communityId
                val callVm = if (nodeCapabilities.hasFeature(ai.ciris.mobile.shared.models.capability.Capability.CHAT_CALL)) {
                    // The call already held for this room (the person came back to it), else a new one.
                    val held = activeCalls.callFor(roomId, effectiveNodeUrl)
                    held ?: remember(roomId, effectiveNodeUrl) {
                        val real = ai.ciris.mobile.shared.calls.media.platformCallMediaDevices()
                        ai.ciris.mobile.shared.viewmodels.CallViewModel(
                            room = roomId,
                            transport = { scope -> apiClient.callTransport(effectiveNodeUrl, scope) },
                            devices = if (ai.ciris.mobile.shared.platform.TestAutomation.isEnabled()) {
                                ai.ciris.mobile.shared.calls.media.TestModeDevices(real, kotlinx.coroutines.GlobalScope)
                            } else real,
                            relayNode = ai.ciris.mobile.shared.calls.RelayNode.of(effectiveNodeUrl),
                        )
                    }
                } else null
                // The app holds the call (CSD-134 §2.3). Leaving this screen keeps a call that is
                // joining or joined, as the call bar; one never joined, or ended, is let go here.
                LaunchedEffect(callVm) {
                    if (callVm != null) {
                        activeCalls.hold(roomId, effectiveNodeUrl, call.room.contactLabel, callVm)
                        activeCallRoute = call.room
                    }
                }
                DisposableEffect(callVm) { onDispose { callVm?.let { activeCalls.screenLeft(it) } } }
                val contacts by contactsViewModel.contacts.collectAsState()
                CallScreen(
                    answer = call.answer,
                    roomPeople = call.room.memberCount,
                    alertOffered = nodeCapabilities.hasFeature(ai.ciris.mobile.shared.models.capability.Capability.CHAT_CALL_RING),
                    roomLabel = call.room.contactLabel,
                    onBack = { currentScreen = call.room },
                    call = callVm,
                    nameOf = { person -> contacts.firstOrNull { it.keyId == person }?.aliasOverride },
                    // The room's chat, messages and files, beside the call. Nothing here
                    // leaves the call screen: leaving it would end the call.
                    chat = { onClose ->
                        ChatScreen(
                            viewModel = userChatViewModel,
                            contactKeyId = call.room.contactKeyId,
                            communityId = call.room.communityId,
                            contactLabel = call.room.contactLabel,
                            memberCount = call.room.memberCount,
                            onBack = onClose,
                            custody = fileCustodyViewModel,
                            roomFiles = { room ->
                                ai.ciris.mobile.shared.viewmodels.FilesViewModel(
                                    drive, ai.ciris.mobile.shared.viewmodels.FilesCohort.COMMUNITY, room = room,
                                )
                            },
                            onModerateItem = null,
                            onCall = null,
                        )
                    },
                )
            }
            // The bar: on every screen but the call's own, while the call goes on.
            val callBar: @Composable () -> Unit = {
                val held = activeCall
                if (held != null && !onActiveCallScreen && activeCallState != null &&
                    ai.ciris.mobile.shared.calls.ActiveCalls.goesOn(activeCallState)
                ) {
                    ai.ciris.mobile.shared.ui.screens.CallBar(
                        roomLabel = held.label,
                        call = held.call,
                        onReturn = {
                            currentScreen = Screen.Call(
                                room = activeCallRoute?.takeIf { it.communityId == held.room }
                                    ?: Screen.UserChat(contactKeyId = null, communityId = held.room, contactLabel = held.label),
                            )
                        },
                        onLeave = { activeCalls.leave() },
                    )
                }
            }

            // A call already running in the room on screen (CSD-134 §2.3, CIRISClient#509): one
            // line and Join, for someone who was not rung, came late, or is on a second device.
            val liveCalls by ringWatcher.live.collectAsState()
            val liveBar: @Composable () -> Unit = {
                val route = currentScreen as? Screen.UserChat
                val ringingRooms by ringWatcher.ringing.collectAsState()
                val noticeRooms by ringWatcher.notices.collectAsState()
                val bar = if (!nodeCapabilities.hasFeature(ai.ciris.mobile.shared.models.capability.Capability.CHAT_CALL)) null
                else ai.ciris.mobile.shared.calls.LiveCalls.barFor(
                    openRoom = route?.communityId,
                    live = liveCalls,
                    inCallRoom = activeCall?.room?.takeIf { activeCallState != null && ai.ciris.mobile.shared.calls.ActiveCalls.goesOn(activeCallState) },
                    ringing = (ringingRooms + noticeRooms).map { it.room }.toSet(),
                    devices = nodeCapabilities.hasFeature(ai.ciris.mobile.shared.models.capability.Capability.CHAT_CALL_DEVICES),
                )
                if (bar != null && route != null) {
                    ai.ciris.mobile.shared.ui.screens.CallLiveBar(
                        bar = bar,
                        // The same door as the room's Call button: a call in another room asks first.
                        onJoin = {
                            openCall(
                                Screen.Call(
                                    room = route,
                                    answer = if (bar.video) ai.ciris.mobile.shared.platform.CallKind.VIDEO
                                    else ai.ciris.mobile.shared.platform.CallKind.VOICE,
                                ),
                            )
                        },
                    )
                }
            }

            // ─── The screen switch, by destination (CSD-149 §2.7, CIRISClient#535) ───
            // One composable per destination (Chats, People, Files, Me, More) and one for the screens §2.7 places
            // in none; `destinationOf` (ShellDestination.kt) picks which, in `mainScreenContent` below. The switch
            // was one `when` in one method, and that method passed the JVM's 64 KB on Android at d8d2dc84; each
            // of these is a method of its own. Each draws its screens exactly as the one `when` did; a screen it
            // does not draw is another destination's, and ShellDestinationTest holds that every screen is drawn
            // by exactly one of them.
            // Chats: the AI assistant's conversation, notes, the rooms, a chat with a person and its call.
            val chatsScreens: @Composable () -> Unit = {
            when (currentScreen) {
            Screen.Interact -> {
                // Live background state from settings (collect before Scaffold for top bar)
                val liveBackgroundEnabled by settingsViewModel.liveBackgroundEnabled.collectAsState()
                val colorTheme by settingsViewModel.colorTheme.collectAsState()
                val forceClassicViz by settingsViewModel.forceClassicViz.collectAsState()
                val cellVizConfig by settingsViewModel.cellVizConfig.collectAsState()
                platformLog(TAG, "[CIRISApp] >>> liveBackgroundEnabled=$liveBackgroundEnabled, apiClient=${if (apiClient != null) "present" else "NULL"}")

                // On compact viewports the dropdown-menu top bar is fully
                // redundant with the left-nav drawer (every category routes
                // through the same surfaces). Drop the entire top bar there
                // so the screen content (signet overlay + badges + state +
                // emergency-stop button — all already rendered inside
                // `InteractScreen`) becomes the visible top chrome. On
                // tablet/desktop where the sidebar is permanent and there's
                // no overlay button, keep the full CIRISTopBar for now.
                // INSIDE THE SHELL THERE IS NO SECOND BAR. This used to read
                // `!LocalIsCompactWindow`, which was false only because wave 1
                // forced that local true at every width; with the local telling
                // the truth again, a desktop Interact grew THREE stacked bars —
                // the shell's, the card header, and this dropdown menu — and
                // every destination in the menu is now a row under My things.
                val insideShell = ai.ciris.mobile.shared.ui.nav.LocalInsideShell.current
                val showTopBar = !insideShell &&
                    !ai.ciris.mobile.shared.ui.nav.LocalIsCompactWindow.current
                Scaffold(
                    // ONE STATUS-BAR INSET, AND THE SHELL ALREADY TOOK IT.
                    // Inside the shell this Scaffold has no top bar, but a
                    // Material3 Scaffold still applies the system-bar insets to
                    // its content, so `calculateTopPadding()` below returned
                    // the status-bar height. The shell's top bar had already
                    // applied `statusBarsPadding()`, so Interact opened with a
                    // blank band under its card header: 47pt on an iPhone 14
                    // (0.6.0, device screenshot). Desktop has no status bar,
                    // which is why no desktop gate saw it.
                    //
                    // Keyed on `insideShell`, not on `showTopBar`: a compact
                    // window OUTSIDE the shell has no top bar either, and there
                    // this inset is the only thing keeping content clear of the
                    // status bar.
                    contentWindowInsets = if (insideShell) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets,
                    topBar = {
                        if (showTopBar) {
                            CIRISTopBar(
                                onSettingsClick = { currentScreen = Screen.Settings },
                                onLLMSettingsClick = { currentScreen = Screen.LLMSettings },
                                onBillingClick = { currentScreen = Screen.Billing },
                                onTelemetryClick = { currentScreen = Screen.Telemetry },
                                onSessionsClick = { currentScreen = Screen.Sessions },
                                onAdaptersClick = { currentScreen = Screen.Adapters },
                                onWiseAuthorityClick = { currentScreen = Screen.WiseAuthority },
                                onServicesClick = { currentScreen = Screen.Services },
                                onAuditClick = { currentScreen = Screen.Audit },
                                onLogsClick = { currentScreen = Screen.Logs },
                                onMemoryClick = { currentScreen = Screen.GraphMemory },  // Default to 3D cylinder view
                                onConfigClick = { currentScreen = Screen.Config },
                                onConsentClick = { currentScreen = Screen.Consent },
                                onDataManagementClick = { currentScreen = Screen.DataManagement },
                                onSystemClick = { currentScreen = Screen.System },
                                onRuntimeClick = { currentScreen = Screen.Runtime },
                                onUsersClick = { currentScreen = Screen.Users },
                                onTicketsClick = { currentScreen = Screen.Tickets },
                                onSchedulerClick = { currentScreen = Screen.Scheduler },
                                onToolsClick = { currentScreen = Screen.Tools },
                                onEnvironmentInfoClick = { currentScreen = Screen.EnvironmentInfo },
                                onHelpClick = { currentScreen = Screen.Help },
                                onLogoutClick = {
                                    PlatformLogger.i("CIRISApp", "[onLogout] User initiated logout from nav bar")
                                    signOut.now()
                                },
                                darkMode = isDarkMode,
                                // Theme picker
                                colorTheme = colorTheme,
                                brightnessPreference = brightnessPreference,
                                onColorThemeChange = { settingsViewModel.setColorTheme(it) },
                                onBrightnessChange = { settingsViewModel.setBrightnessPreference(it) }
                            )
                        }
                    }
                ) { paddingValues ->
                    // Only apply top padding from Scaffold - InteractScreen handles
                    // bottom insets (keyboard + nav bar) via windowInsetsPadding

                    InteractScreen(
                        viewModel = interactViewModel,
                        moderationViewModel = moderationViewModel,
                        onNavigateBack = { /* Already at root */ },
                        onRefreshBillingCredential = refreshBillingCredential,
                        onSessionExpired = {
                            if (reconfiguring) {
                                // During the post-setup node reload the token is
                                // EXPECTED to be invalid; the reconfiguring hold
                                // owns navigation. Don't flash Interact then
                                // bounce to Login here — that's the cycle.
                                platformLog(TAG, "[INFO] Session-expired suppressed — reconfiguring hold owns navigation")
                            } else if (sessionEndedOnPhone()) {
                                // A phone keeps its screen and its kept session; the
                                // sign-in sheet is the door (CIRISClient#386).
                                platformLog(TAG, "[INFO] Session expired - sign-in sheet over the app, not Login")
                            } else {
                                // Navigate to login screen when session expires
                                platformLog(TAG, "[INFO] Session expired - navigating to login")
                                // Cancel polling before clearing token so a stale 401 doesn't
                                // re-enter via TokenManager and race the next sign-in attempt.
                                interactViewModel.resetState()
                                currentAccessToken = null
                                // Clear stored tokens asynchronously
                                coroutineScope.launch {
                                    secureStorage.deleteAccessToken()
                                }
                                currentScreen = Screen.Login
                            }
                        },
                        onOpenTrustPage = {
                            platformLog(TAG, "[INFO] Opening Trust page")
                            currentScreen = Screen.Trust
                        },
                        onOpenBilling = {
                            platformLog(TAG, "[INFO] Opening Billing page from credits")
                            currentScreen = Screen.Billing
                        },
                        onOpenSystem = {
                            platformLog(TAG, "[INFO] Opening Server Connection page from Local status badge")
                            currentScreen = Screen.ServerConnection
                        },
                        onOpenSettings = {
                            platformLog(TAG, "[INFO] Opening Settings page")
                            currentScreen = Screen.Settings
                        },
                        onOpenLLMSettings = {
                            platformLog(TAG, "[INFO] Opening LLM Settings page from LLM indicator")
                            currentScreen = Screen.LLMSettings
                        },
                        onOpenWiseAuthority = {
                            platformLog(TAG, "[INFO] Opening WiseAuthority page for deferrals")
                            currentScreen = Screen.WiseAuthority
                        },
                        // Node switcher (change #1) + consent-objects (change #3a)
                        nodeSwitcherViewModel = nodeSwitcherViewModel,
                        onAddNode = {
                            platformLog(TAG, "[INFO] Opening ServerConnection to add/edit a node")
                            currentScreen = Screen.ServerConnection
                        },
                        onClaimNode = {
                            platformLog(TAG, "[INFO] Opening ClaimNode to claim a node by NodeCode + PIN")
                            currentScreen = Screen.ClaimNode
                        },
                        consentObjectsViewModel = consentObjectsViewModel,
                        apiClient = apiClient,
                        liveBackgroundEnabled = liveBackgroundEnabled,
                        forceClassicViz = forceClassicViz,
                        colorTheme = colorTheme,
                        isDarkMode = isDarkMode,
                        cellVizConfig = cellVizConfig,
                        modifier = Modifier.padding(top = paddingValues.calculateTopPadding())
                    )
                }
            }
            Screen.Notes -> ai.ciris.mobile.shared.ui.screens.files.NotesScreen(
                viewModel = notesViewModel,
                custody = fileCustodyViewModel,
            )

            is Screen.UserChat -> {
                // One two-member chat. Every message renders through the same
                // AttestationCard + hamburger as every other CEG object — the
                // message IS an attestation and its card says so.
                val route = currentScreen as Screen.UserChat
                PlatformLogger.d(TAG, "[Screen.UserChat] community=${route.communityId.take(24)}…")
                ChatScreen(
                    viewModel = userChatViewModel,
                    contactKeyId = route.contactKeyId,
                    communityId = route.communityId,
                    contactLabel = route.contactLabel,
                    memberCount = route.memberCount,
                    // Back to where the room was opened from (CSD-091).
                    onBack = { currentScreen = route.from ?: Screen.Contacts },
                    // "Where is this file" on a row that is a file (CSD-107).
                    custody = fileCustodyViewModel,
                    // The room's files panel (CSD-091, CSD-110): this room's drive only.
                    roomFiles = { room ->
                        ai.ciris.mobile.shared.viewmodels.FilesViewModel(
                            drive, ai.ciris.mobile.shared.viewmodels.FilesCohort.COMMUNITY, room = room,
                        )
                    },
                    // A message's or file's moderation items open the Moderation
                    // forms for its author in this room (CSD-065).
                    onModerateItem = { room, author ->
                        safetyViewModel.prefillFromItem(room, author)
                        currentScreen = Screen.Moderation
                    },
                    // Calls (CSD-134): only on a node that declares them.
                    onCall = if (nodeCapabilities.hasFeature(ai.ciris.mobile.shared.models.capability.Capability.CHAT_CALL)) {
                        { room -> openCall(Screen.Call(route.copy(communityId = room))) }
                    } else null,
                )
            }

            is Screen.Call -> callScreen(currentScreen as Screen.Call)
            Screen.CommunityChats, Screen.AffiliationsChats -> {
                // Captured OUTSIDE the lambdas: back must return to the tab the
                // room was opened from, read at open time, not at back time.
                val chatsTab = currentScreen
                // Under the destinations shell the Chats destination is the one list of every conversation
                // (CSD-110, CIRISClient#382), every app's since CIRISClient#547. The grid below it (CIRIS_VARIANT_SHELL=circles, test mode) draws what it always drew.
                if (shellIsDestinations()) ai.ciris.mobile.shared.ui.screens.ChatsScreen(
                    viewModel = chatsViewModel,
                    founding = communityViewModel,
                    hasAgent = clientMode?.isAgent ?: false,
                    invitations = invitationsViewModel,
                    onOpenPairChat = { room, contact ->
                        currentScreen = Screen.UserChat(
                            contactKeyId = contact.keyId,
                            communityId = contact.chatCommunityId,
                            // The name the row showed (CSD-091: the node's served name, then a saved one), so a chat the
                            // list had just named never opens on "Someone you haven't named yet" while its room is read.
                            contactLabel = ai.ciris.mobile.shared.viewmodels.CommunitiesViewModel.chatRowTitle(room, contact)
                                ?: contact.displayName(),
                            from = Screen.CommunityChats,
                        )
                    },
                    onOpenRoom = { room ->
                        currentScreen = Screen.UserChat(
                            contactKeyId = null,
                            communityId = room.communityId,
                            contactLabel = room.name,
                            memberCount = room.memberCount,
                            from = Screen.CommunityChats,
                        )
                    },
                    onOpenNotes = { currentScreen = Screen.Notes },
                    onOpenAgent = { currentScreen = Screen.Interact },
                    // The chat the sheet's confirm founded: the same chat screen, entered through its contact.
                    onStarted = { contact, chat ->
                        currentScreen = Screen.UserChat(
                            contactKeyId = contact.keyId,
                            communityId = chat.communityId,
                            contactLabel = contact.displayName(),
                            from = Screen.CommunityChats,
                        )
                    },
                ) else
                ai.ciris.mobile.shared.ui.screens.CommunityChatsScreen(
                    viewModel = if (currentScreen == Screen.CommunityChats) {
                        communityViewModel
                    } else {
                        affiliationsViewModel
                    },
                    invitations = invitationsViewModel,
                    // A pair room is the two-person chat CSD-091 already draws.
                    onOpenPairChat = { _, contact ->
                        currentScreen = Screen.UserChat(
                            contactKeyId = contact.keyId,
                            communityId = contact.chatCommunityId,
                            contactLabel = contact.displayName(),
                            from = chatsTab,
                        )
                    },
                    // A room of more than two is entered BY ID (CSD-091): no
                    // POST /v1/chat, which is pair-only; the transcript route
                    // reads an N-member room (CIRISServer#594).
                    onOpenRoom = { room ->
                        currentScreen = Screen.UserChat(
                            contactKeyId = null,
                            communityId = room.communityId,
                            contactLabel = room.name, // a room with no name is "Chat" (the screen's fallback), never its id (CIRISClient#406),
                            memberCount = room.memberCount,
                            from = chatsTab,
                        )
                    },
                )
            }
            // Any other screen is another destination's (destinationOf).
            else -> {}
            }
            } // close chatsScreens

            // People: contacts, and each group's page with its members and its moderation.
            val peopleScreens: @Composable () -> Unit = {
            when (currentScreen) {
            Screen.Contacts -> {
                // Contacts: the owner's consented peers, and the node client's
                // HOME surface. Also reached from the Delegations picker flow
                // (contactsPickerSourceScreen != null = picker mode, which reads
                // the WIDER peer store — a delegation target need not be a
                // contact).
                PlatformLogger.d(TAG, "[Screen.Contacts] Rendering contacts screen (picker=${contactsPickerSourceScreen != null})")
                // People as a destination (CSD-005 §2; CIRISClient#383), under the destinations shell only: whether this
                // device can scan is settled here, before the screen opens, and a group's row opens that group's page.
                val peopleDestination = if (shellIsDestinations() && contactsPickerSourceScreen == null) {
                    // Asked only under that shell: today's grid composes nothing new here.
                    val scanPlatform = ai.ciris.mobile.shared.platform.rememberQrScanPlatform()
                    remember {
                        ai.ciris.mobile.shared.ui.screens.PeopleDestination(
                            camera = ai.ciris.mobile.shared.ui.screens.settledCameraAccess(scanPlatform.access()),
                            founding = communityViewModel,
                            invitations = invitationsViewModel,
                            onOpenGroup = { room ->
                                groupPage = room.communityId
                                groupPageName = ai.ciris.mobile.shared.viewmodels.groupName(room)
                                currentScreen = if (room.tier == ai.ciris.mobile.shared.models.federation.CommunityRoom.TIER_AFFILIATIONS) Screen.AffiliationsRoster else Screen.CommunityRoster
                            },
                        )
                    }
                } else null
                ContactsScreen(
                    viewModel = contactsViewModel,
                    requests = contactRequestsViewModel,
                    ownIdentity = ownIdentityBlock,
                    destination = peopleDestination,
                    onBack = {
                        val src = contactsPickerSourceScreen
                        contactsPickerSourceScreen = null
                        currentScreen = src ?: homeTarget()
                    },
                    onOpenChat = { contact ->
                        currentScreen = Screen.UserChat(
                            contactKeyId = contact.keyId,
                            communityId = contact.chatCommunityId,
                            contactLabel = contact.displayName(),
                            from = Screen.Contacts,
                        )
                    },
                    onPeerPicked = if (contactsPickerSourceScreen != null) { peer ->
                        pickedDelegationKeyId = peer.keyId
                        val src = contactsPickerSourceScreen
                        contactsPickerSourceScreen = null
                        currentScreen = src ?: Screen.Delegations
                    } else null,
                )
            }

            Screen.Moderation -> {
                // Holistic SAFETY surface — moderation as a delegable DUTY.
                // Drives the local node's /v1/safety/{moderation,named-moderator}.
                PlatformLogger.d(TAG, "[Screen.Moderation] Rendering moderation screen")
                ModerationScreen(
                    viewModel = safetyViewModel,
                    // Tiers 0-4 of /v1/admin/* — the enforcement ladder.
                    ladderViewModel = adminLadderViewModel,
                    nodeEdition = nodeCapabilities.edition,
                    onBack = { currentScreen = Screen.Interact },
                    // The delegate-moderate-duty flow lives on Rules › Delegations
                    // (CSD-001's read view was folded into it, CSD-055).
                    onOpenDelegation = { currentScreen = Screen.Delegations },
                    // The person's rooms, from both tiers (CSD-102): a room's id is
                    // the community key the lookup and the quarantine rung take.
                    // Opened from a room's card, that room arrives picked.
                    communityPicker = { onPick ->
                        ai.ciris.mobile.shared.ui.screens.CommunityModerationPicker(
                            tiers = listOf(communityViewModel, affiliationsViewModel),
                            preselect = moderationCommunity,
                            // Handed back once: Moderation opened later from the
                            // nav arrives with nothing picked.
                            onPick = { id -> onPick(id); moderationCommunity = null },
                        )
                    },
                )
            }
            Screen.LayerFamily -> ai.ciris.mobile.shared.ui.screens.commons.LayerHubScreen(
                scope = ai.ciris.mobile.shared.ui.nav.CohortScope.FAMILY,
                hasAgent = clientMode?.isAgent ?: false,
                onOpenDelegations = { currentScreen = Screen.Delegations },
                onIssueClick = { url -> uriHandler.openUri(url) },
                // Households (CSD-100): the Family hub is the household.
                familyContent = {
                    ai.ciris.mobile.shared.ui.screens.HouseholdPanel(
                        viewModel = householdsViewModel,
                        onOpenMembers = { currentScreen = Screen.HouseholdMembers },
                        invitations = invitationsViewModel,
                    )
                },
            )
            Screen.LayerGlobalCommunities -> ai.ciris.mobile.shared.ui.screens.commons.LayerHubScreen(
                scope = ai.ciris.mobile.shared.ui.nav.CohortScope.GLOBAL_COMMUNITIES,
                hasAgent = clientMode?.isAgent ?: false,
                onIssueClick = { url -> uriHandler.openUri(url) },
                communities = communityViewModel,
                onOpenModeration = { id -> moderationCommunity = id; currentScreen = Screen.Moderation },
                invitations = invitationsViewModel,
            )
            Screen.LayerAffiliations -> ai.ciris.mobile.shared.ui.screens.commons.LayerHubScreen(
                scope = ai.ciris.mobile.shared.ui.nav.CohortScope.GLOBAL_COMMUNITIES,
                hasAgent = clientMode?.isAgent ?: false,
                onIssueClick = { url -> uriHandler.openUri(url) },
                communities = affiliationsViewModel,
                onOpenModeration = { id -> moderationCommunity = id; currentScreen = Screen.Moderation },
                invitations = invitationsViewModel,
            )
            // ── Communities and affiliations (CSD-103): People and Chats ──
            // Under the destinations shell the page is one group's, the one whose row on People opened it (CSD-103 §1).
            // The group itself (its rule, Leave, Moderation; CSD-102, CSD-065) is on the same page (CIRISClient#547).
            Screen.CommunityRoster -> ai.ciris.mobile.shared.ui.screens.CommunityRosterScreen(
                communityViewModel, group = groupPage.takeIf { shellIsDestinations() },
                onOpenModeration = { id -> moderationCommunity = id; currentScreen = Screen.Moderation },
            )
            Screen.AffiliationsRoster -> ai.ciris.mobile.shared.ui.screens.CommunityRosterScreen(
                affiliationsViewModel, group = groupPage.takeIf { shellIsDestinations() },
                onOpenModeration = { id -> moderationCommunity = id; currentScreen = Screen.Moderation },
            )
            // Households (CSD-101): the roster on Family › People.
            Screen.HouseholdMembers -> ai.ciris.mobile.shared.ui.screens.HouseholdMembersScreen(
                viewModel = householdsViewModel,
                onOpenHousehold = { currentScreen = Screen.LayerFamily },
            )
            // Any other screen is another destination's (destinationOf).
            else -> {}
            }
            } // close peopleScreens

            // Files.
            val filesScreens: @Composable () -> Unit = {
            when (currentScreen) {
            is Screen.Files -> when ((currentScreen as Screen.Files).cohort) {
                // Family › Files lists the household picked in the Family hub's switcher (CSD-100): same view model.
                "family" -> ai.ciris.mobile.shared.ui.screens.files.FilesScreen(
                    viewModel = familyFilesViewModel, households = householdsViewModel,
                    custody = fileCustodyViewModel,
                )
                "community" -> ai.ciris.mobile.shared.ui.screens.files.FilesScreen(
                    viewModel = communityFilesViewModel, custody = fileCustodyViewModel,
                )
                else -> ai.ciris.mobile.shared.ui.screens.files.FilesScreen(
                    viewModel = selfFilesViewModel, custody = fileCustodyViewModel,
                )
            }
            // Any other screen is another destination's (destinationOf).
            else -> {}
            }
            } // close filesScreens

            // Me: ID and My devices, preferences, age and safety, privacy and consent, who may act for you,
            // Billing and your data.
            val meScreens: @Composable () -> Unit = {
            when (currentScreen) {
            Screen.Settings -> {
                SettingsScreen(
                    viewModel = settingsViewModel,
                    apiClient = apiClient,
                    secureStorage = secureStorage,
                    brainUnconfigured = brainUnconfigured,
                    // CSD-022 §6.1: the agent's plane follows the probed mode.
                    hasAgent = clientMode?.isAgent ?: false,
                    onSetUpAgent = {
                        platformLog(TAG, "[INFO] user chose to set up the agent from node mode → Screen.Setup")
                        currentScreen = Screen.Setup
                    },
                    onNavigateBack = { currentScreen = homeTarget() },
                    securityRow = requireSignInRow,
                    onLogout = {
                        PlatformLogger.i("CIRISApp", "[onLogout] User initiated logout")
                        // The destinations shell has no My things: its sign-out (Me › ID, Me › preferences) asks the
                        // same three-fact confirm My things did before signing out (CIRISClient#547). The grid keeps
                        // its one tap here, with the confirm on My things.
                        if (shellIsDestinations()) signOut.ask() else signOut.now()
                    },
                    onResetSetup = {
                        PlatformLogger.i("CIRISApp", "[onResetSetup] Setup reset — restarting runtime via signal")
                        // AppRestarter writes .restart_signal → Python watchdog restarts runtime
                        // retry() resets StartupViewModel and re-polls until new runtime is healthy
                        startupViewModel.retry()
                        checkingFirstRun = false  // Allow first-run re-check after restart
                        currentScreen = Screen.Startup
                    },
                    onNavigateToDataManagement = {
                        PlatformLogger.i("CIRISApp", "[Settings] Navigating to Data Management")
                        currentScreen = Screen.DataManagement
                    },
                    onNavigateToLLMSettings = {
                        PlatformLogger.i("CIRISApp", "[Settings] Navigating to LLM Settings")
                        currentScreen = Screen.LLMSettings
                    },
                    onNavigateToVizSettings = {
                        PlatformLogger.i("CIRISApp", "[Settings] Navigating to Viz Settings")
                        currentScreen = Screen.VizSettings
                    },
                    // Consent-objects belong under Settings (not the Interact
                    // surface). Routes to the consent management surface.
                    onNavigateToConsent = {
                        PlatformLogger.i("CIRISApp", "[Settings] Navigating to Manage Consent")
                        currentScreen = Screen.ManageConsent
                    }
                )
            }

            Screen.VizSettings -> {
                VizSettingsScreen(
                    viewModel = settingsViewModel,
                    onBack = {
                        PlatformLogger.i(TAG, "[Screen.VizSettings] Navigating back to Settings")
                        currentScreen = Screen.Settings
                    }
                )
            }

            Screen.Billing -> {
                val currentBalance by billingViewModel.currentBalance.collectAsState()
                val products by billingViewModel.products.collectAsState()
                val isBillingLoading by billingViewModel.isLoading.collectAsState()
                val billingError by billingViewModel.errorMessage.collectAsState()
                val billingSessionExpired by billingViewModel.sessionExpired.collectAsState()
                val billingCredentialStale by billingViewModel.billingCredentialStale.collectAsState()
                val billingRefreshInProgress by billingViewModel.billingRefreshInProgress.collectAsState()
                val billingSuccess by billingViewModel.successMessage.collectAsState()
                val isByokMode by billingViewModel.isByokMode.collectAsState()

                // Load balance when entering billing screen
                LaunchedEffect(Unit) {
                    PlatformLogger.i(TAG, "[Screen.Billing] Loading balance on screen entry")
                    billingViewModel.loadBalance()
                }

                PlatformLogger.d("CIRISApp", "[Screen.Billing] Rendering billing screen: " +
                        "balance=$currentBalance, products=${products.size}, " +
                        "isByok=$isByokMode, isLoading=$isBillingLoading")

                // Display snackbar for error/success messages
                LaunchedEffect(billingError) {
                    if (billingError != null) {
                        PlatformLogger.w("CIRISApp", "[Screen.Billing] Error: $billingError")
                    }
                }
                LaunchedEffect(billingSuccess) {
                    if (billingSuccess != null) {
                        PlatformLogger.i("CIRISApp", "[Screen.Billing] Success: $billingSuccess")
                    }
                }

                BillingScreen(
                    currentBalance = currentBalance,
                    products = products,
                    isLoading = isBillingLoading,
                    errorMessage = billingError,
                    onProductClick = { product ->
                        PlatformLogger.i("CIRISApp", "[Screen.Billing] Product clicked: ${product.productId}")
                        billingViewModel.onProductSelected(product) { selectedProduct ->
                            PlatformLogger.i("CIRISApp", "[Screen.Billing] Launching purchase for: ${selectedProduct.productId}")
                            if (purchaseLauncher != null) {
                                billingViewModel.onPurchaseStarted(selectedProduct.productId)
                                coroutineScope.launch {
                                    val maxRetries = 2
                                    var attempt = 0

                                    while (attempt < maxRetries) {
                                        attempt++
                                        val oauthToken = tokenManager.ensureValidToken()
                                        if (oauthToken != null) {
                                            PlatformLogger.i("CIRISApp", "[Screen.Billing] Token valid, launching purchase (attempt $attempt)")
                                            purchaseLauncher.launchPurchaseWithAuth(selectedProduct.productId, oauthToken)
                                            return@launch
                                        }

                                        if (attempt < maxRetries) {
                                            PlatformLogger.w("CIRISApp", "[Screen.Billing] Token null on attempt $attempt, forcing refresh...")
                                            // A purchase needs the BILLING credential: its staleness is
                                            // a credits state, never a session sign-in (CIRISClient#171,
                                            // #386). This was on401Error(), the SESSION door.
                                            tokenManager.onBillingCredentialRejected()
                                            delay(2000)
                                        }
                                    }

                                    PlatformLogger.e("CIRISApp", "[Screen.Billing] All token attempts exhausted ($maxRetries)")
                                    billingViewModel.onPurchaseError("Please sign in to make purchases")
                                }
                            } else {
                                PlatformLogger.w("CIRISApp", "[Screen.Billing] No purchase launcher available")
                                billingViewModel.onPurchaseError("In-app purchases not available on this platform")
                            }
                        }
                    },
                    onRefresh = {
                        PlatformLogger.i("CIRISApp", "[Screen.Billing] User triggered refresh")
                        billingViewModel.refresh()
                    },
                    onNavigateBack = {
                        PlatformLogger.i("CIRISApp", "[Screen.Billing] Navigating back to Interact")
                        currentScreen = Screen.Interact
                    },
                    onDismissError = {
                        billingViewModel.clearError()
                    },
                    sessionExpired = billingSessionExpired,
                    // The same door Interact's 401 path has always opened: drop
                    // the session and go to Login, where the browser sign-in
                    // that mints a fresh token starts (CIRISClient#59). For the
                    // SESSION only — a stale billing token takes the door below.
                    onSignInAgain = {
                        platformLog(TAG, "[INFO][Billing] sign in again — session expired")
                        // A phone opens the sign-in sheet and keeps its session.
                        if (!sessionEndedOnPhone()) {
                            interactViewModel.resetState()
                            currentAccessToken = null
                            coroutineScope.launch { secureStorage.deleteAccessToken() }
                            currentScreen = Screen.Login
                        }
                    },
                    billingCredentialStale = billingCredentialStale,
                    billingRefreshInProgress = billingRefreshInProgress,
                    onRefreshBillingCredential = refreshBillingCredential,
                    billingProvider = billingProvider,
                )
            }

            Screen.Consent -> {
                val consentData by consentViewModel.consentData.collectAsState()
                val isConsentLoading by consentViewModel.isLoading.collectAsState()
                val consentError by consentViewModel.error.collectAsState()

                // Start/stop polling based on screen visibility
                DisposableEffect(Unit) {
                    PlatformLogger.i(TAG, "[Screen.Consent] Starting consent polling")
                    consentViewModel.startPolling()
                    onDispose {
                        PlatformLogger.i(TAG, "[Screen.Consent] Stopping consent polling")
                        consentViewModel.stopPolling()
                    }
                }

                LaunchedEffect(consentError) {
                    consentError?.let { error ->
                        PlatformLogger.e(TAG, "[Screen.Consent] Consent error: $error")
                    }
                }

                PlatformLogger.d("CIRISApp", "[Screen.Consent] Rendering consent screen: " +
                        "streams=${consentData.availableStreams.size}, isLoading=$isConsentLoading")

                ConsentScreen(
                    consentData = consentData,
                    isLoading = isConsentLoading,
                    onStreamSelect = { streamId ->
                        PlatformLogger.i("CIRISApp", "[Screen.Consent] Stream selected: $streamId")
                        consentViewModel.changeStream(streamId)
                    },
                    onRequestPartnership = {
                        PlatformLogger.i("CIRISApp", "[Screen.Consent] Request partnership")
                        consentViewModel.requestPartnership()
                    },
                    onRefresh = {
                        PlatformLogger.i("CIRISApp", "[Screen.Consent] User triggered refresh")
                        consentViewModel.refresh()
                    },
                    onNavigateBack = { currentScreen = Screen.Interact },
                    // The partnership queue (CSD-054 §7).
                    partnershipQueue = consentViewModel.partnershipQueue.collectAsState().value,
                    partnershipOptions = consentViewModel.partnershipOptions.collectAsState().value,
                    partnershipHistories = consentViewModel.partnershipHistory.collectAsState().value,
                    onTogglePartnershipHistory = { userId -> consentViewModel.togglePartnershipHistory(userId) },
                )
            }

            Screen.ManageConsent -> {
                // Consent-objects management (Manage group). Reuses
                // ConsentObjectsViewModel for the bilateral consent:replication
                // peering; links to the existing user-data Consent surface.
                PlatformLogger.d(TAG, "[Screen.ManageConsent] Rendering manage-consent screen")
                ManageConsentScreen(
                    viewModel = consentObjectsViewModel,
                    onBack = { currentScreen = Screen.Interact },
                    onOpenUserConsent = { currentScreen = Screen.Consent },
                    // The reasoning-traces opt-in is the Data card's (CSD-039):
                    // one write path, one door. This screen only points at it.
                    onOpenDataSharing = { currentScreen = Screen.DataManagement },
                    // Revoke: whether the node mounts the route is asked of the
                    // node at runtime (ConsentObjectsViewModel), not decided here.
                )
            }

            Screen.Delegations -> {
                // Delegations card (Manage group): who the owner has authorized to
                // act on-behalf (active device-auth grants) + approve-new / revoke.
                PlatformLogger.d(TAG, "[Screen.Delegations] Rendering delegations screen")
                DelegationsScreen(
                    viewModel = delegationsViewModel,
                    // Placed under Rules in every circle: its placement answers
                    // back. Interact is agent-only and not in a node's tree.
                    onBack = { currentScreen = placedBackTarget(Screen.Delegations, clientMode?.isAgent ?: false) ?: homeTarget() },
                    onOpenContacts = {
                        contactsPickerSourceScreen = Screen.Delegations
                        contactsViewModel.selectPeer(null) // clear any prior selection
                        currentScreen = Screen.Contacts
                    },
                    pickedIdentityKeyId = pickedDelegationKeyId,
                    onPickedIdentityConsumed = { pickedDelegationKeyId = null },
                )
            }

            Screen.OwnedAgents -> {
                ai.ciris.mobile.shared.ui.screens.OwnedAgentsScreen(
                    viewModel = identityManagementViewModel,
                    onClaim = { currentScreen = Screen.ClaimNode },
                    onVerify = { currentScreen = Screen.VerifyAgent },
                )
            }
            Screen.MyDevices -> {
                ai.ciris.mobile.shared.ui.screens.MyDevicesScreen(
                    viewModel = identityManagementViewModel,
                    onAddDevice = { currentScreen = Screen.IdentityManagement },
                    onClaim = { currentScreen = Screen.ClaimNode },
                    // The destinations shell (CSD-149 §2.11, CIRISClient#544): My devices opens on this page, and
                    // CSD-094's card and CSD-095's held changes are drawn on it. Today's grid passes neither.
                    approveDevice = approveDeviceViewModel.takeIf { shellIsDestinations() },
                    selfRoster = selfRosterViewModel.takeIf { shellIsDestinations() },
                )
            }
            is Screen.RemoteNode -> {
                val remote = currentScreen as Screen.RemoteNode
                ai.ciris.mobile.shared.ui.screens.RemoteNodeScreen(
                    viewModel = remoteNodeViewModel,
                    targetKeyId = remote.keyId,
                    label = remote.label,
                    onBack = { currentScreen = Screen.MyDevices },
                )
            }
            Screen.IdentityManagement -> {
                // Identity Management (Manage group): my self fed-ID + the roster of
                // devices (occurrences) bound to it — add / revoke a device, or "log
                // in as yourself on another device". The node signs; the app holds no keys.
                PlatformLogger.d(TAG, "[Screen.IdentityManagement] Rendering identity management screen")
                IdentityManagementScreen(
                    viewModel = identityManagementViewModel,
                    approveDeviceViewModel = approveDeviceViewModel,
                    selfRosterViewModel = selfRosterViewModel,
                    onBack = { currentScreen = Screen.Interact },
                    // Sign-out lives here on every build (CIRISClient#51) — the
                    // same path Settings' onLogout takes, not a second one.
                    onLogout = {
                        PlatformLogger.i("CIRISApp", "[onLogout] User initiated logout from My Identity")
                        // The destinations shell has no My things: its sign-out (Me › ID, Me › preferences) asks the
                        // same three-fact confirm My things did before signing out (CIRISClient#547). The grid keeps
                        // its one tap here, with the confirm on My things.
                        if (shellIsDestinations()) signOut.ask() else signOut.now()
                    },
                    signInMethod = settingsViewModel.signInMethod.collectAsState().value,
                    securityRow = requireSignInRow,
                    ownIdentity = ownIdentityBlock,
                )
            }

            Screen.ChildSafety -> {
                // Holistic SAFETY surface — child-safety / per-group watchlist +
                // the protective posture. Drives /v1/safety/{watchlist,status}.
                PlatformLogger.d(TAG, "[Screen.ChildSafety] Rendering child-safety screen")
                ChildSafetyScreen(
                    viewModel = safetyViewModel,
                    onBack = { currentScreen = Screen.Interact },
                )
            }

            Screen.DataManagement -> {
                DataManagementScreen(
                    viewModel = dataManagementViewModel,
                    hasAgent = clientMode?.isAgent ?: false,
                    edition = nodeCapabilities.edition,
                    onNavigateBack = {
                        PlatformLogger.i(TAG, "[Screen.DataManagement] Navigating back to Interact")
                        currentScreen = Screen.Interact
                    },
                    onResetSetup = {
                        PlatformLogger.i(TAG, "[Screen.DataManagement] Reset triggered, restarting via Startup")
                        // Clear stale ViewModel state so old messages don't survive the wipe
                        interactViewModel.resetState()
                        // The VM already deleted the stored + live token (CIRISClient#87);
                        // this composable's copy must not outlive them on any platform.
                        currentAccessToken = null
                        if (ai.ciris.mobile.shared.platform.isDesktop()) {
                            // Desktop: kill the Python server via HTTP then let startup relaunch it fresh
                            PlatformLogger.i(TAG, "[Screen.DataManagement] Desktop: killing Python server via local-shutdown API")
                            currentScreen = Screen.Startup
                            checkingFirstRun = false
                            coroutineScope.launch {
                                try {
                                    // Call the local-shutdown endpoint to kill the server process
                                    apiClient.postLocalShutdown()
                                    PlatformLogger.i(TAG, "[Screen.DataManagement] local-shutdown sent")
                                } catch (e: Exception) {
                                    PlatformLogger.e(TAG, "[Screen.DataManagement] local-shutdown error (expected): ${e.message}")
                                }
                                // Also call pythonRuntime.shutdown() to clear internal state
                                pythonRuntime.shutdown()
                                // Wait for server process to fully exit and port to free
                                // On Linux, TCP TIME_WAIT can hold the port for a while
                                PlatformLogger.i(TAG, "[Screen.DataManagement] Waiting for server to exit and port to free...")
                                kotlinx.coroutines.delay(6000)
                                PlatformLogger.i(TAG, "[Screen.DataManagement] Triggering startup retry")
                                startupViewModel.retry()
                            }
                        } else {
                            // Mobile: server restarts in-process via watchdog.
                            // Wait for server to shut down and come back with fresh config.
                            currentAccessToken = null
                            (apiClient as? ai.ciris.mobile.shared.api.CIRISApiClient)?.clearAccessToken()
                            coroutineScope.launch {
                                PlatformLogger.i(TAG, "[Screen.DataManagement] Mobile: waiting for server restart after reset...")

                                // Wait for server to go down (max 10s)
                                var downDetected = false
                                for (i in 1..20) {
                                    kotlinx.coroutines.delay(500)
                                    try {
                                        apiClient.getSystemStatus()
                                    } catch (_: Exception) {
                                        PlatformLogger.i(TAG, "[Screen.DataManagement] Server went down after ${i * 500}ms")
                                        downDetected = true
                                        break
                                    }
                                }
                                if (!downDetected) {
                                    PlatformLogger.w(TAG, "[Screen.DataManagement] Server didn't go down, proceeding anyway")
                                }

                                // Wait for server to come back (max 30s)
                                for (i in 1..60) {
                                    kotlinx.coroutines.delay(500)
                                    try {
                                        apiClient.getSystemStatus()
                                        PlatformLogger.i(TAG, "[Screen.DataManagement] Server back up after ${i * 500}ms")
                                        break
                                    } catch (_: Exception) {
                                        if (i % 10 == 0) {
                                            PlatformLogger.d(TAG, "[Screen.DataManagement] Waiting for server... ${i * 500}ms")
                                        }
                                    }
                                }

                                startupViewModel.retry()
                                checkingFirstRun = false
                                currentScreen = Screen.Startup
                            }
                        }
                    }
                )
            }
            // The destinations shell's own page (CIRISClient#543), every app's shell since CIRISClient#547.
            is Screen.MePage -> {
                ai.ciris.mobile.shared.ui.shell.DestinationPage(
                    destination = ShellDestination.ME,
                    entry = ShellEntry.byId(ShellDestination.ME, (currentScreen as Screen.MePage).entry),
                    hasAgent = clientMode?.isAgent ?: false,
                    onOpen = { target -> currentScreen = target },
                )
            }
            // Any other screen is another destination's (destinationOf).
            else -> {}
            }
            } // close meScreens

            // More: the agent, this device, rules, decisions, the record and help, and the screens each opens.
            val moreScreens: @Composable () -> Unit = {
            when (currentScreen) {
            Screen.LLMSettings -> {
                LLMSettingsScreen(
                    viewModel = settingsViewModel,
                    llmViewModel = llmSettingsViewModel,
                    apiClient = apiClient,
                    secureStorage = secureStorage,
                    onNavigateBack = {
                        PlatformLogger.i(TAG, "[Screen.LLMSettings] Navigating back to Interact")
                        currentScreen = Screen.Interact
                    }
                )
            }

            Screen.Help -> {
                HelpScreen(
                    onNavigateBack = {
                        platformLog(TAG, "[Screen.Help] Navigating back to Interact")
                        currentScreen = Screen.Interact
                    }
                )
            }

            Screen.Telemetry -> {
                val telemetryData by telemetryViewModel.telemetryData.collectAsState()
                val isTelemetryLoading by telemetryViewModel.isLoading.collectAsState()

                // Export destinations state
                val exportDestinations by telemetryViewModel.exportDestinations.collectAsState()
                val showDestinationDialog by telemetryViewModel.showDestinationDialog.collectAsState()
                val editingDestination by telemetryViewModel.editingDestination.collectAsState()
                val testResult by telemetryViewModel.testResult.collectAsState()

                // Start/stop polling and load destinations based on screen visibility
                DisposableEffect(Unit) {
                    PlatformLogger.i(TAG, "[Screen.Telemetry] Starting telemetry polling")
                    telemetryViewModel.startPolling()
                    telemetryViewModel.loadExportDestinations()
                    onDispose {
                        PlatformLogger.i(TAG, "[Screen.Telemetry] Stopping telemetry polling")
                        telemetryViewModel.stopPolling()
                    }
                }

                PlatformLogger.d("CIRISApp", "[Screen.Telemetry] Rendering telemetry screen: " +
                        "services=${telemetryData.healthyServices}/${telemetryData.totalServices}, " +
                        "state=${telemetryData.cognitiveState}, isLoading=$isTelemetryLoading, " +
                        "exportDestinations=${exportDestinations.size}")

                TelemetryScreen(
                    telemetryData = telemetryData,
                    isLoading = isTelemetryLoading,
                    onRefresh = {
                        PlatformLogger.i("CIRISApp", "[Screen.Telemetry] User triggered refresh")
                        telemetryViewModel.refresh()
                        telemetryViewModel.loadExportDestinations()
                    },
                    onNavigateBack = {
                        PlatformLogger.i("CIRISApp", "[Screen.Telemetry] Navigating back to Interact")
                        currentScreen = Screen.Interact
                    },
                    // Export destinations
                    exportDestinations = exportDestinations,
                    showDestinationDialog = showDestinationDialog,
                    editingDestination = editingDestination,
                    testResult = testResult,
                    onAddDestination = {
                        PlatformLogger.i("CIRISApp", "[Screen.Telemetry] Adding export destination")
                        telemetryViewModel.showAddDestinationDialog()
                    },
                    onEditDestination = { dest ->
                        PlatformLogger.i("CIRISApp", "[Screen.Telemetry] Editing destination: ${dest.id}")
                        telemetryViewModel.showEditDestinationDialog(dest)
                    },
                    onDeleteDestination = { id ->
                        PlatformLogger.i("CIRISApp", "[Screen.Telemetry] Deleting destination: $id")
                        telemetryViewModel.deleteDestination(id)
                    },
                    onToggleDestination = { id ->
                        PlatformLogger.i("CIRISApp", "[Screen.Telemetry] Toggling destination: $id")
                        telemetryViewModel.toggleDestinationEnabled(id)
                    },
                    onTestDestination = { id ->
                        PlatformLogger.i("CIRISApp", "[Screen.Telemetry] Testing destination: $id")
                        telemetryViewModel.testDestination(id)
                    },
                    onSaveDestination = { dest ->
                        PlatformLogger.i("CIRISApp", "[Screen.Telemetry] Saving destination: ${dest.name}")
                        telemetryViewModel.saveDestination(dest)
                    },
                    onDismissDialog = {
                        PlatformLogger.d("CIRISApp", "[Screen.Telemetry] Dismissing destination dialog")
                        telemetryViewModel.dismissDestinationDialog()
                    },
                    onClearTestResult = {
                        telemetryViewModel.clearTestResult()
                    }
                )
            }

            Screen.Sessions -> {
                val currentCognitiveState by sessionsViewModel.currentState.collectAsState()
                val isSessionsLoading by sessionsViewModel.isLoading.collectAsState()
                val isTransitioning by sessionsViewModel.isTransitioning.collectAsState()
                val sessionStatusMessage by sessionsViewModel.statusMessage.collectAsState()
                val sessionErrorMessage by sessionsViewModel.errorMessage.collectAsState()

                // Start/stop polling based on screen visibility
                DisposableEffect(Unit) {
                    PlatformLogger.i(TAG, "[Screen.Sessions] Starting sessions polling")
                    sessionsViewModel.startPolling()
                    onDispose {
                        PlatformLogger.i(TAG, "[Screen.Sessions] Stopping sessions polling")
                        sessionsViewModel.stopPolling()
                    }
                }

                PlatformLogger.d("CIRISApp", "[Screen.Sessions] Rendering sessions screen: " +
                        "state=$currentCognitiveState, isLoading=$isSessionsLoading, " +
                        "isTransitioning=$isTransitioning")

                // Log status/error messages
                LaunchedEffect(sessionStatusMessage) {
                    if (sessionStatusMessage != null) {
                        PlatformLogger.i("CIRISApp", "[Screen.Sessions] Status: $sessionStatusMessage")
                    }
                }
                LaunchedEffect(sessionErrorMessage) {
                    if (sessionErrorMessage != null) {
                        PlatformLogger.w("CIRISApp", "[Screen.Sessions] Error: $sessionErrorMessage")
                    }
                }

                SessionsScreen(
                    currentState = currentCognitiveState,
                    isLoading = isSessionsLoading || isTransitioning,
                    onInitiateSession = { targetState ->
                        PlatformLogger.i("CIRISApp", "[Screen.Sessions] Initiating session transition: $currentCognitiveState -> $targetState")
                        sessionsViewModel.initiateSession(targetState)
                    },
                    onRefresh = {
                        PlatformLogger.i("CIRISApp", "[Screen.Sessions] User triggered refresh")
                        sessionsViewModel.refresh()
                    },
                    onNavigateBack = {
                        PlatformLogger.i("CIRISApp", "[Screen.Sessions] Navigating back to Interact")
                        currentScreen = Screen.Interact
                    }
                )
            }

            Screen.Adapters -> adaptersScreenContent()

            Screen.WiseAuthority -> wiseAuthorityScreenContent()

            Screen.Services -> {
                val servicesData by servicesViewModel.servicesData.collectAsState()
                val isServicesLoading by servicesViewModel.isLoading.collectAsState()
                val servicesError by servicesViewModel.error.collectAsState()
                val expandedServiceIds by servicesViewModel.expandedServiceIds.collectAsState()

                // Start/stop polling based on screen visibility
                DisposableEffect(Unit) {
                    PlatformLogger.i(TAG, "[Screen.Services] Starting services polling")
                    servicesViewModel.startPolling()
                    onDispose {
                        PlatformLogger.i(TAG, "[Screen.Services] Stopping services polling")
                        servicesViewModel.stopPolling()
                    }
                }

                LaunchedEffect(servicesError) {
                    servicesError?.let { error ->
                        PlatformLogger.e(TAG, "[Screen.Services] Services error: $error")
                    }
                }

                PlatformLogger.d("CIRISApp", "[Screen.Services] Rendering services screen: " +
                        "total=${servicesData.totalServices}, healthy=${servicesData.healthyServices}, " +
                        "isLoading=$isServicesLoading")

                ServicesScreen(
                    servicesData = servicesData,
                    isLoading = isServicesLoading,
                    expandedServiceIds = expandedServiceIds,
                    onToggleServiceExpanded = { serviceId ->
                        PlatformLogger.d("CIRISApp", "[Screen.Services] Toggle expansion: $serviceId")
                        servicesViewModel.toggleServiceExpanded(serviceId)
                    },
                    onRefresh = {
                        PlatformLogger.i("CIRISApp", "[Screen.Services] User triggered refresh")
                        servicesViewModel.refresh()
                    },
                    onDiagnose = {
                        PlatformLogger.i("CIRISApp", "[Screen.Services] User triggered diagnose")
                        servicesViewModel.runDiagnostics()
                    },
                    onResetCircuitBreakers = { serviceType ->
                        PlatformLogger.i("CIRISApp", "[Screen.Services] Reset circuit breakers: $serviceType")
                        servicesViewModel.resetCircuitBreakers(serviceType)
                    },
                    onNavigateBack = {
                        PlatformLogger.i("CIRISApp", "[Screen.Services] Navigating back to Interact")
                        currentScreen = Screen.Interact
                    }
                )
            }

            Screen.Audit -> {
                val auditState by auditViewModel.state.collectAsState()

                // Start/stop polling based on screen visibility
                DisposableEffect(Unit) {
                    PlatformLogger.i(TAG, "[Screen.Audit] Starting audit polling")
                    auditViewModel.startPolling()
                    onDispose {
                        PlatformLogger.i(TAG, "[Screen.Audit] Stopping audit polling")
                        auditViewModel.stopPolling()
                    }
                }

                LaunchedEffect(auditState.error) {
                    auditState.error?.let { error ->
                        PlatformLogger.e(TAG, "[Screen.Audit] Audit error: $error")
                    }
                }

                PlatformLogger.d("CIRISApp", "[Screen.Audit] Rendering audit screen: " +
                        "entries=${auditState.entries.size}, total=${auditState.totalEntries}, " +
                        "isLoading=${auditState.isLoading}, error=${auditState.error}")

                AuditScreen(
                    auditState = auditState,
                    onRefresh = {
                        PlatformLogger.i("CIRISApp", "[Screen.Audit] User triggered refresh")
                        auditViewModel.refresh()
                    },
                    onLoadMore = {
                        PlatformLogger.i("CIRISApp", "[Screen.Audit] Load more requested")
                        auditViewModel.loadMore()
                    },
                    onFilterChange = { filter ->
                        PlatformLogger.i("CIRISApp", "[Screen.Audit] Filter changed: $filter")
                        auditViewModel.updateFilter(filter)
                    },
                    onNavigateBack = { currentScreen = placedBackTarget(Screen.Audit, clientMode?.isAgent ?: false) ?: homeTarget() }
                )
            }

            Screen.Logs -> {
                val logsState by logsViewModel.state.collectAsState()

                // Start/stop polling based on screen visibility
                DisposableEffect(Unit) {
                    PlatformLogger.i(TAG, "[Screen.Logs] Starting logs polling")
                    logsViewModel.startPolling()
                    onDispose {
                        PlatformLogger.i(TAG, "[Screen.Logs] Stopping logs polling")
                        logsViewModel.stopPolling()
                    }
                }

                LaunchedEffect(logsState.error) {
                    logsState.error?.let { error ->
                        PlatformLogger.e(TAG, "[Screen.Logs] Logs error: $error")
                    }
                }

                PlatformLogger.d("CIRISApp", "[Screen.Logs] Rendering logs screen: " +
                        "logs=${logsState.logs.size}, isLoading=${logsState.isLoading}, error=${logsState.error}")

                val logsDownload by logsViewModel.download.collectAsState()
                LogsScreen(
                    logsState = logsState,
                    downloadState = logsDownload,
                    onDownload = {
                        PlatformLogger.i("CIRISApp", "[Screen.Logs] User asked for the log zip")
                        logsViewModel.downloadLogs()
                    },
                    onShare = if (logsViewModel.canShare) ({ logsViewModel.shareLogs() }) else null,
                    onShowInFolder = if (logsViewModel.canReveal) ({ logsViewModel.showInFolder() }) else null,
                    onRefresh = {
                        PlatformLogger.i("CIRISApp", "[Screen.Logs] User triggered refresh")
                        logsViewModel.refresh()
                    },
                    onFilterChange = { filter ->
                        PlatformLogger.i("CIRISApp", "[Screen.Logs] Filter changed: $filter")
                        logsViewModel.updateFilter(filter)
                    },
                    onSearchChange = { query ->
                        PlatformLogger.i("CIRISApp", "[Screen.Logs] Search changed: $query")
                        logsViewModel.updateSearch(query)
                    },
                    onToggleAutoScroll = {
                        PlatformLogger.i("CIRISApp", "[Screen.Logs] Toggle auto-scroll")
                        logsViewModel.toggleAutoScroll()
                    },
                    onNavigateBack = { currentScreen = placedBackTarget(Screen.Logs, clientMode?.isAgent ?: false) ?: homeTarget() },
                )
            }

            Screen.Transport -> {
                val transportState by transportViewModel.state.collectAsState()

                DisposableEffect(Unit) {
                    PlatformLogger.i(TAG, "[Screen.Transport] Loading transports")
                    transportViewModel.startPolling()
                    onDispose {
                        PlatformLogger.i(TAG, "[Screen.Transport] Disposing")
                        transportViewModel.stopPolling()
                    }
                }

                LaunchedEffect(transportState.error) {
                    transportState.error?.let { error ->
                        PlatformLogger.e(TAG, "[Screen.Transport] error: $error")
                    }
                }

                TransportScreen(
                    state = transportState,
                    onRefresh = { transportViewModel.refresh() },
                    onEnabledChange = { transportViewModel.updateEnabled(it) },
                    onSerialPortChange = { transportViewModel.updateSerialPort(it) },
                    onFrequencyChange = { transportViewModel.updateFrequencyHz(it) },
                    onBandwidthChange = { transportViewModel.updateBandwidthHz(it) },
                    onSpreadingFactorChange = { transportViewModel.updateSpreadingFactor(it) },
                    onCodingRateChange = { transportViewModel.updateCodingRate(it) },
                    onTxPowerChange = { transportViewModel.updateTxPowerDbm(it) },
                    onApply = { transportViewModel.applyRadioConfig() },
                    isNodeMode = !isAgentMode(),
                )
            }

            Screen.Memory -> {
                val memoryState by memoryViewModel.state.collectAsState()

                // Start/stop polling based on screen visibility
                DisposableEffect(Unit) {
                    PlatformLogger.i(TAG, "[Screen.Memory] Starting memory polling")
                    memoryViewModel.startPolling()
                    onDispose {
                        PlatformLogger.i(TAG, "[Screen.Memory] Stopping memory polling")
                        memoryViewModel.stopPolling()
                    }
                }

                LaunchedEffect(memoryState.error) {
                    memoryState.error?.let { error ->
                        PlatformLogger.e(TAG, "[Screen.Memory] Memory error: $error")
                    }
                }

                PlatformLogger.d("CIRISApp", "[Screen.Memory] Rendering memory screen: " +
                        "searchResults=${memoryState.searchResults.size}, timeline=${memoryState.timelineNodes.size}, " +
                        "isLoading=${memoryState.isLoading}, error=${memoryState.error}")

                MemoryScreen(
                    memoryState = memoryState,
                    onRefresh = {
                        PlatformLogger.i("CIRISApp", "[Screen.Memory] User triggered refresh")
                        memoryViewModel.refresh()
                    },
                    onSearch = { query ->
                        PlatformLogger.i("CIRISApp", "[Screen.Memory] Search: $query")
                        memoryViewModel.search(query)
                    },
                    onFilterChange = { filter ->
                        PlatformLogger.i("CIRISApp", "[Screen.Memory] Filter changed: $filter")
                        memoryViewModel.updateFilter(filter)
                    },
                    onNodeSelect = { nodeId ->
                        PlatformLogger.i("CIRISApp", "[Screen.Memory] Node selected: $nodeId")
                        memoryViewModel.selectNode(nodeId)
                    },
                    onClearSelection = {
                        PlatformLogger.i("CIRISApp", "[Screen.Memory] Clear selection")
                        memoryViewModel.clearSelection()
                    },
                    onNavigateBack = { currentScreen = placedBackTarget(Screen.Memory, clientMode?.isAgent ?: false) ?: homeTarget() },
                    onSwitchToGraph = {
                        PlatformLogger.i("CIRISApp", "[Screen.Memory] Switching to graph view")
                        currentScreen = Screen.GraphMemory
                    }
                )
            }

            Screen.GraphMemory -> {
                val graphState by graphMemoryViewModel.displayState.collectAsState()
                val graphFilter by graphMemoryViewModel.filter.collectAsState()
                val graphStats by graphMemoryViewModel.stats.collectAsState()

                LaunchedEffect(Unit) {
                    PlatformLogger.i(TAG, "[Screen.GraphMemory] Loading graph data on screen entry")
                    graphMemoryViewModel.setCanvasSize(800f, 600f) // Default size, will be updated
                    graphMemoryViewModel.loadGraphData()
                }

                PlatformLogger.d("CIRISApp", "[Screen.GraphMemory] Rendering graph screen: " +
                        "nodes=${graphState.nodes.size}, edges=${graphState.edges.size}, " +
                        "isLoading=${graphState.isLoading}")

                GraphMemoryScreen(
                    state = graphState,
                    filter = graphFilter,
                    stats = graphStats,
                    cylinderLayout = graphMemoryViewModel.cylinderLayout,
                    onRefresh = {
                        PlatformLogger.i("CIRISApp", "[Screen.GraphMemory] User triggered refresh")
                        graphMemoryViewModel.refresh()
                    },
                    onFilterChange = { filter ->
                        PlatformLogger.i("CIRISApp", "[Screen.GraphMemory] Filter changed")
                        graphMemoryViewModel.updateFilter(filter)
                    },
                    onLayoutChange = { layout ->
                        PlatformLogger.i("CIRISApp", "[Screen.GraphMemory] Layout changed: $layout")
                        graphMemoryViewModel.changeLayout(layout)
                    },
                    onNodeSelected = { nodeId ->
                        PlatformLogger.i("CIRISApp", "[Screen.GraphMemory] Node selected: $nodeId")
                        graphMemoryViewModel.selectNode(nodeId)
                    },
                    onViewportChange = { viewport ->
                        graphMemoryViewModel.updateViewport(viewport)
                    },
                    onNodeDragStart = { nodeId ->
                        graphMemoryViewModel.startNodeDrag(nodeId)
                    },
                    onNodeDrag = { nodeId, dx, dy ->
                        graphMemoryViewModel.dragNode(nodeId, dx, dy)
                    },
                    onNodeDragEnd = { nodeId ->
                        graphMemoryViewModel.endNodeDrag(nodeId)
                    },
                    onStartSimulation = {
                        PlatformLogger.i("CIRISApp", "[Screen.GraphMemory] Starting simulation")
                        graphMemoryViewModel.startSimulation()
                    },
                    onStopSimulation = {
                        PlatformLogger.i("CIRISApp", "[Screen.GraphMemory] Stopping simulation")
                        graphMemoryViewModel.stopSimulation()
                    },
                    onNavigateBack = {
                        PlatformLogger.i("CIRISApp", "[Screen.GraphMemory] Navigating back to Memory list")
                        currentScreen = Screen.Memory
                    }
                )
            }

            Screen.Config -> {
                val configData by configViewModel.configData.collectAsState()
                val isConfigLoading by configViewModel.isLoading.collectAsState()
                val configSearchQuery by configViewModel.searchQuery.collectAsState()
                val configSelectedCategory by configViewModel.selectedCategory.collectAsState()
                val configExpandedSections by configViewModel.expandedSections.collectAsState()
                val configError by configViewModel.error.collectAsState()

                // Start/stop polling based on screen visibility
                DisposableEffect(Unit) {
                    PlatformLogger.i(TAG, "[Screen.Config] Starting config polling")
                    configViewModel.startPolling()
                    onDispose {
                        PlatformLogger.i(TAG, "[Screen.Config] Stopping config polling")
                        configViewModel.stopPolling()
                    }
                }

                LaunchedEffect(configError) {
                    configError?.let { error ->
                        PlatformLogger.e(TAG, "[Screen.Config] Config error: $error")
                    }
                }

                PlatformLogger.d("CIRISApp", "[Screen.Config] Rendering config screen: " +
                        "sections=${configData.sections.size}, isLoading=$isConfigLoading")

                ConfigScreen(
                    configData = configData,
                    isLoading = isConfigLoading,
                    searchQuery = configSearchQuery,
                    selectedCategory = configSelectedCategory,
                    expandedSections = configExpandedSections,
                    onSearchQueryChange = { query ->
                        PlatformLogger.i("CIRISApp", "[Screen.Config] Search changed: $query")
                        configViewModel.updateSearchQuery(query)
                    },
                    onCategorySelect = { category ->
                        PlatformLogger.i("CIRISApp", "[Screen.Config] Category selected: $category")
                        configViewModel.selectCategory(category)
                    },
                    onToggleSection = { section ->
                        PlatformLogger.i("CIRISApp", "[Screen.Config] Toggle section: $section")
                        configViewModel.toggleSection(section)
                    },
                    onUpdateConfig = { key, value ->
                        PlatformLogger.i("CIRISApp", "[Screen.Config] Update config: $key=$value")
                        configViewModel.updateConfig(key, value)
                    },
                    onDeleteConfig = { key ->
                        PlatformLogger.i("CIRISApp", "[Screen.Config] Delete config: $key")
                        configViewModel.deleteConfig(key)
                    },
                    onRefresh = {
                        PlatformLogger.i("CIRISApp", "[Screen.Config] User triggered refresh")
                        configViewModel.refresh()
                    },
                    onNavigateBack = { currentScreen = placedBackTarget(Screen.Config, clientMode?.isAgent ?: false) ?: homeTarget() },
                    meshConfigViewModel = meshConfigViewModel,
                )
            }

            Screen.Commons -> {
                ai.ciris.mobile.shared.ui.screens.commons.CommonsScreen(
                    viewModel = commonsViewModel,
                    onBack = { currentScreen = Screen.Interact },
                )
            }

            Screen.System -> {
                val systemData by systemViewModel.systemData.collectAsState()
                val isSystemLoading by systemViewModel.isLoading.collectAsState()
                val systemError by systemViewModel.error.collectAsState()
                // The operator surface (GET /v1/node/state) — CIRISServer#369/#370.
                val nodeStateReadout by systemViewModel.nodeState.collectAsState()

                // The agent half is asked only when an agent is attached (CSD-025).
                LaunchedEffect(clientMode) {
                    val attached = clientMode?.isAgent == true
                    if (systemViewModel.agentAttached != attached) {
                        systemViewModel.setAgentAttached(attached)
                        systemViewModel.refresh()
                    }
                }

                // Start/stop polling based on screen visibility
                DisposableEffect(Unit) {
                    PlatformLogger.i(TAG, "[Screen.System] Starting system polling")
                    systemViewModel.setAgentAttached(clientMode?.isAgent == true)
                    systemViewModel.startPolling()
                    onDispose {
                        PlatformLogger.i(TAG, "[Screen.System] Stopping system polling")
                        systemViewModel.stopPolling()
                    }
                }

                LaunchedEffect(systemError) {
                    systemError?.let { error ->
                        PlatformLogger.e(TAG, "[Screen.System] System error: $error")
                    }
                }

                PlatformLogger.d("CIRISApp", "[Screen.System] Rendering system screen: " +
                        "health=${systemData.health}, agent=${systemData.agentAttached}, isLoading=$isSystemLoading")

                SystemScreen(
                    install = if (clientMode?.isAgent == true) {
                        {
                            ai.ciris.mobile.shared.ui.screens.InstallCard(
                                load = { apiClient.installInfo() },
                                run = { argv -> ai.ciris.mobile.shared.platform.runUpgrade(argv) },
                            )
                        }
                    } else null,
                    systemData = systemData,
                    isLoading = isSystemLoading,
                    // CSD-024/025: one runtime control, and it is Runtime's.
                    onOpenRuntime = { currentScreen = Screen.Runtime },
                    onRefresh = {
                        PlatformLogger.i("CIRISApp", "[Screen.System] User triggered refresh")
                        systemViewModel.refresh()
                    },
                    onNavigateBack = { currentScreen = placedBackTarget(Screen.System, clientMode?.isAgent ?: false) ?: homeTarget() },
                    nodeState = nodeStateReadout
                )
            }

            Screen.VerifyAgent -> {
                // CIRISPortal's /verify, shipped AHEAD of its API. On every node
                // released today `nodeCapabilities` is UNDECLARED or UNREACHABLE
                // and the notice explains which — the lookup form only appears
                // once a node declares registry:lookup (CIRISServer#499).
                PlatformLogger.d(TAG, "[Screen.VerifyAgent] caps=${nodeCapabilities.state(ai.ciris.mobile.shared.models.capability.Capability.REGISTRY_LOOKUP)}")
                VerifyAgentScreen(
                    capabilities = nodeCapabilities,
                    nodeUrl = effectiveNodeUrl,
                    onLookup = { hash -> apiClient.lookupAgentHash(hash, effectiveNodeUrl) },
                    onRetryProbe = { capabilityProbeAttempt++ },
                    // homeTarget, not Interact: on a bare node the landing
                    // surface is Contacts and Interact is not in the sidebar, so
                    // returning there drops a node user onto a screen their node
                    // cannot serve (Codex, PR #20).
                    onBack = { currentScreen = Screen.ManageNodes },
                )
            }

            Screen.ClaimNode -> {
                // Last UI piece of the founder flow: enter a node's NodeCode +
                // claim PIN → connect/identity-pin → claim SYSTEM_ADMIN. Drives
                // NodeSwitcherViewModel.connectByNodeCode → claimAdmin. Reuses
                // the long-lived hardware federation identity probed at startup.
                PlatformLogger.d(TAG, "[Screen.ClaimNode] Rendering claim-ownership screen")
                ClaimNodeScreen(
                    viewModel = nodeSwitcherViewModel,
                    onBack = { currentScreen = Screen.Interact },
                    // Claim a second node (A then B): clear bootstrap is handled
                    // inside the screen; staying on ClaimNode re-renders fresh.
                    onClaimedAnother = { currentScreen = Screen.ClaimNode },
                    // Consent-objects card lives on the Interact main page.
                    onProceedToConsent = { currentScreen = Screen.Interact },
                )
            }

            Screen.ManageNodes -> {
                // First-class node-management CRUD surface (Manage group). Reuses
                // NodeSwitcherViewModel for list/add/edit/remove/switch; routes to
                // the ClaimNode flow for owner-binding.
                PlatformLogger.d(TAG, "[Screen.ManageNodes] Rendering manage-nodes screen")
                ManageNodesScreen(
                    viewModel = nodeSwitcherViewModel,
                    onBack = { currentScreen = Screen.Interact },
                    onClaimNode = { currentScreen = Screen.ClaimNode },
                    onVerifyAgent = { currentScreen = Screen.VerifyAgent },
                    // Catch-up: legacy owner (no fed-ID) → guided Add Federation ID.
                    // Manual entry returns to Manage Nodes (vs. the login auto-
                    // present, which returns to Interact).
                    onAddFederationId = {
                        addFederationIdReturnScreen = Screen.ManageNodes
                        currentScreen = Screen.AddFederationId
                    },
                    // Graph-view data sources: delegations (you → agent),
                    // consent:replication (node ↔ node), plus the shared API
                    // client that powers the live neural background.
                    delegationsViewModel = delegationsViewModel,
                    consentObjectsViewModel = consentObjectsViewModel,
                    apiClient = apiClient,
                )
            }

            Screen.DutyConferral -> {
                if (!ai.ciris.mobile.shared.models.federation.AccordEditionGate.offersNewAction("confer_duty", nodeCapabilities.edition)) {
                    ai.ciris.mobile.shared.ui.screens.AccordEditionNoticeScreen(
                        edition = nodeCapabilities.edition,
                        onBack = { currentScreen = Screen.Accord },
                    )
                } else {
                    // Delegate moderation duty, reached from the Accord card. Confer
                    // slash / moderate / review on another self, stating in one control
                    // whether — and how far — they may pass the duty on. Co-scrubbed by
                    // the accord holders; the node signs, the app holds no keys.
                    PlatformLogger.d(TAG, "[Screen.DutyConferral] Rendering duty conferral screen")
                    DutyConferralScreen(
                        viewModel = dutyConferralViewModel,
                        onBack = { currentScreen = Screen.Accord },
                    )
                }
            }

            Screen.Accord -> {
                // Accord card (Manage group): the HUMANITY_ACCORD constitutional
                // surface — entrenched family + quorum:2/3 holder roster + pending
                // invocations (CC 4.2.1 per-kind styling) with owner-gated concur.
                PlatformLogger.d(TAG, "[Screen.Accord] Rendering accord screen")
                AccordScreen(
                    viewModel = accordViewModel,
                    finalGenesis = finalGenesisViewModel,
                    onBack = { currentScreen = Screen.Interact },
                    // Found-a-new-accord CTA — shown only when no family exists yet.
                    onStartCeremony = { currentScreen = Screen.AccordCeremony },
                    onConferDuty = { currentScreen = Screen.DutyConferral },
                    onOpenTrustRoot = { currentScreen = Screen.TrustRoot },
                    nodeEdition = nodeCapabilities.edition,
                )
            }

            Screen.TrustRoot -> {
                // Trust root (card: Accord): this node's side of the accord's root —
                // posture, roots, adopt a seed, un-trust. Loopback-only on the node
                // (CIRISServer#652); the screen says so off the node's machine.
                LaunchedEffect(nodeCapabilities.edition) { trustRootViewModel.setNodeEdition(nodeCapabilities.edition) }
                TrustRootScreen(
                    viewModel = trustRootViewModel,
                    onBack = { currentScreen = Screen.Accord },
                    nodeUrl = ai.ciris.mobile.shared.api.CIRISApiClient.LOCAL_NODE_URL,
                )
            }

            Screen.AccordCeremony -> {
                if (!ai.ciris.mobile.shared.models.federation.AccordEditionGate.offersInAppCeremony(nodeCapabilities.edition)) {
                    ai.ciris.mobile.shared.ui.screens.AccordEditionNoticeScreen(
                        edition = nodeCapabilities.edition,
                        onBack = { currentScreen = Screen.Accord },
                    )
                } else {
                    // Genesis ceremony (CIRISServer #41): the foolproof guided wizard
                    // that stands up a NEW mesh's 2-of-3 human kill-switch — 6 keys
                    // (3 primaries + 3 cold spares), cosign, assemble. The app holds no
                    // keys; the re-inserted YubiKey signs via the loopback endpoints.
                    PlatformLogger.d(TAG, "[Screen.AccordCeremony] Rendering accord genesis ceremony")
                    AccordCeremonyScreen(
                        viewModel = accordCeremonyViewModel,
                        onBack = { currentScreen = Screen.Accord },
                    )
                }
            }

            Screen.ProvisionAccordHolder -> {
                if (!ai.ciris.mobile.shared.models.federation.AccordEditionGate.offersInAppCeremony(nodeCapabilities.edition)) {
                    ai.ciris.mobile.shared.ui.screens.AccordEditionNoticeScreen(
                        edition = nodeCapabilities.edition,
                        onBack = { currentScreen = Screen.Accord },
                    )
                } else {
                    // Provision Accord Holder (Manage group): the foolproof guided flow
                    // that mints a portable-2FA accord-holder identity from an already-
                    // FIPS-approved YubiKey + a chosen ML-DSA USB path. Drives the
                    // loopback POST /v1/accord/provision-holder; the app holds no keys.
                    PlatformLogger.d(TAG, "[Screen.ProvisionAccordHolder] Rendering provision-holder screen")
                    ProvisionAccordHolderScreen(
                        viewModel = provisionAccordHolderViewModel,
                        onBack = { currentScreen = Screen.Accord },
                    )
                }
            }

            Screen.Runtime -> {
                val runtimeData by runtimeViewModel.runtimeData.collectAsState()
                val isRuntimeLoading by runtimeViewModel.isLoading.collectAsState()
                val runtimeError by runtimeViewModel.error.collectAsState()
                val isRuntimeAdmin by runtimeViewModel.isAdmin.collectAsState()
                val runtimeAdminRefused by runtimeViewModel.adminRefused.collectAsState()

                // Start/stop polling based on screen visibility
                DisposableEffect(Unit) {
                    PlatformLogger.i(TAG, "[Screen.Runtime] Starting runtime polling")
                    runtimeViewModel.startPolling()
                    onDispose {
                        PlatformLogger.i(TAG, "[Screen.Runtime] Stopping runtime polling")
                        runtimeViewModel.stopPolling()
                    }
                }

                LaunchedEffect(runtimeError) {
                    runtimeError?.let { error ->
                        PlatformLogger.e(TAG, "[Screen.Runtime] Runtime error: $error")
                    }
                }

                PlatformLogger.d("CIRISApp", "[Screen.Runtime] Rendering runtime screen: " +
                        "processorState=${runtimeData.processorState}, cognitiveState=${runtimeData.cognitiveState}, isLoading=$isRuntimeLoading")

                RuntimeScreen(
                    runtimeData = runtimeData,
                    isLoading = isRuntimeLoading,
                    isAdmin = isRuntimeAdmin,
                    adminRefused = runtimeAdminRefused,
                    onPause = {
                        PlatformLogger.i("CIRISApp", "[Screen.Runtime] Pause runtime")
                        runtimeViewModel.pauseRuntime()
                    },
                    onResume = {
                        PlatformLogger.i("CIRISApp", "[Screen.Runtime] Resume runtime")
                        runtimeViewModel.resumeRuntime()
                    },
                    onSingleStep = {
                        PlatformLogger.i("CIRISApp", "[Screen.Runtime] Single step")
                        runtimeViewModel.singleStep()
                    },
                    onRefresh = {
                        PlatformLogger.i("CIRISApp", "[Screen.Runtime] User triggered refresh")
                        runtimeViewModel.refresh()
                    },
                    onNavigateBack = { currentScreen = placedBackTarget(Screen.Runtime, clientMode?.isAgent ?: false) ?: homeTarget() }
                )
            }

            Screen.Users -> {
                val usersState by usersViewModel.state.collectAsState()

                LaunchedEffect(Unit) {
                    PlatformLogger.i(TAG, "[Screen.Users] Loading users on screen entry")
                    usersViewModel.refresh()
                }

                LaunchedEffect(usersState.error) {
                    usersState.error?.let { error ->
                        PlatformLogger.e(TAG, "[Screen.Users] Users error: $error")
                    }
                }

                PlatformLogger.d("CIRISApp", "[Screen.Users] Rendering users screen: " +
                        "users=${usersState.users.size}, total=${usersState.pagination.totalItems}, " +
                        "isLoading=${usersState.isLoading}")

                UsersScreen(
                    state = usersState,
                    onRefresh = {
                        PlatformLogger.i("CIRISApp", "[Screen.Users] User triggered refresh")
                        usersViewModel.refresh()
                    },
                    onSearch = { query ->
                        PlatformLogger.i("CIRISApp", "[Screen.Users] Search: $query")
                        usersViewModel.updateSearch(query)
                    },
                    onFilterChange = { filter ->
                        PlatformLogger.i("CIRISApp", "[Screen.Users] Filter changed")
                        usersViewModel.updateFilter(filter)
                    },
                    onSelectUser = { userId ->
                        PlatformLogger.i("CIRISApp", "[Screen.Users] User selected: $userId")
                        usersViewModel.selectUser(userId)
                    },
                    onClearSelection = {
                        PlatformLogger.i("CIRISApp", "[Screen.Users] Clear selection")
                        usersViewModel.clearSelection()
                    },
                    onNextPage = {
                        PlatformLogger.i("CIRISApp", "[Screen.Users] Next page")
                        usersViewModel.nextPage()
                    },
                    onPreviousPage = {
                        PlatformLogger.i("CIRISApp", "[Screen.Users] Previous page")
                        usersViewModel.previousPage()
                    },
                    onNavigateBack = { currentScreen = Screen.Interact }
                )
            }

            Screen.Tickets -> {
                val ticketsState by ticketsViewModel.state.collectAsState()

                LaunchedEffect(Unit) {
                    PlatformLogger.i(TAG, "[Screen.Tickets] Loading tickets on screen entry")
                    ticketsViewModel.startPolling()
                }

                DisposableEffect(Unit) {
                    onDispose {
                        ticketsViewModel.stopPolling()
                    }
                }

                TicketsScreen(
                    state = ticketsState,
                    onRefresh = {
                        PlatformLogger.i("CIRISApp", "[Screen.Tickets] User triggered refresh")
                        ticketsViewModel.refresh()
                    },
                    onFilterChange = { filter ->
                        PlatformLogger.i("CIRISApp", "[Screen.Tickets] Filter changed")
                        ticketsViewModel.updateFilter(filter)
                    },
                    onSelectTicket = { ticket ->
                        PlatformLogger.i("CIRISApp", "[Screen.Tickets] Ticket selected: ${ticket?.ticketId}")
                        ticketsViewModel.selectTicket(ticket)
                    },
                    onNavigateBack = { currentScreen = Screen.Interact },
                    onShowCreateDialog = { sop ->
                        PlatformLogger.i("CIRISApp", "[Screen.Tickets] Show create dialog for SOP: $sop")
                        ticketsViewModel.showCreateTicketDialog(sop)
                    },
                    onHideCreateDialog = {
                        PlatformLogger.i("CIRISApp", "[Screen.Tickets] Hide create dialog")
                        ticketsViewModel.hideCreateTicketDialog()
                    },
                    onCreateTicket = { sop, email, userIdentifier, notes ->
                        PlatformLogger.i("CIRISApp", "[Screen.Tickets] Create ticket: sop=$sop, email=$email")
                        ticketsViewModel.createTicket(sop, email, userIdentifier, notes)
                    }
                )
            }

            Screen.Scheduler -> {
                val schedulerState by schedulerViewModel.state.collectAsState()

                LaunchedEffect(Unit) {
                    PlatformLogger.i(TAG, "[Screen.Scheduler] Loading scheduler data on screen entry")
                    schedulerViewModel.startPolling()
                }

                DisposableEffect(Unit) {
                    onDispose {
                        schedulerViewModel.stopPolling()
                    }
                }

                SchedulerScreen(
                    state = schedulerState,
                    onRefresh = {
                        PlatformLogger.i("CIRISApp", "[Screen.Scheduler] User triggered refresh")
                        schedulerViewModel.refresh()
                    },
                    onNavigateBack = { currentScreen = placedBackTarget(Screen.Scheduler, clientMode?.isAgent ?: false) ?: homeTarget() },
                    onShowCreateDialog = {
                        PlatformLogger.i("CIRISApp", "[Screen.Scheduler] Show create dialog")
                        schedulerViewModel.showCreateTaskDialog()
                    },
                    onHideCreateDialog = {
                        PlatformLogger.i("CIRISApp", "[Screen.Scheduler] Hide create dialog")
                        schedulerViewModel.hideCreateTaskDialog()
                    },
                    onCreateTask = { name, goalDescription, triggerPrompt, deferUntil, scheduleCron ->
                        PlatformLogger.i("CIRISApp", "[Screen.Scheduler] Create task: name=$name, recurring=${scheduleCron != null}")
                        schedulerViewModel.createTask(name, goalDescription, triggerPrompt, deferUntil, scheduleCron)
                    },
                    onCancelTask = { taskId ->
                        PlatformLogger.i("CIRISApp", "[Screen.Scheduler] Cancel task: $taskId")
                        schedulerViewModel.cancelTask(taskId)
                    }
                )
            }

            Screen.Tools -> {
                val toolsState by toolsViewModel.state.collectAsState()

                LaunchedEffect(Unit) {
                    PlatformLogger.i(TAG, "[Screen.Tools] Loading tools on screen entry")
                    toolsViewModel.startPolling()
                }

                DisposableEffect(Unit) {
                    onDispose {
                        toolsViewModel.stopPolling()
                    }
                }

                ToolsScreen(
                    state = toolsState,
                    filteredTools = toolsViewModel.getFilteredTools(),
                    categories = toolsViewModel.getCategories(),
                    providers = toolsViewModel.getProviders(),
                    onRefresh = {
                        PlatformLogger.i("CIRISApp", "[Screen.Tools] User triggered refresh")
                        toolsViewModel.refresh()
                    },
                    onSearchQueryChange = { query ->
                        toolsViewModel.updateSearchQuery(query)
                    },
                    onCategoryFilter = { category ->
                        toolsViewModel.filterByCategory(category)
                    },
                    onProviderFilter = { provider ->
                        toolsViewModel.filterByProvider(provider)
                    },
                    onNavigateBack = { currentScreen = Screen.Interact }
                )
            }

            Screen.EnvironmentInfo -> {
                val environmentInfoState by environmentInfoViewModel.state.collectAsState()

                LaunchedEffect(Unit) {
                    PlatformLogger.i(TAG, "[Screen.EnvironmentInfo] Loading environment info on screen entry")
                    // Writes and enrichment are the agent's (CSD-002).
                    environmentInfoViewModel.setAgentAttached(clientMode?.isAgent == true)
                    environmentInfoViewModel.startPolling()
                }
                LaunchedEffect(clientMode) {
                    environmentInfoViewModel.setAgentAttached(clientMode?.isAgent == true)
                }

                EnvironmentInfoScreen(
                    state = environmentInfoState,
                    onRefresh = {
                        PlatformLogger.i("CIRISApp", "[Screen.EnvironmentInfo] User triggered refresh")
                        environmentInfoViewModel.refresh()
                    },
                    onNavigateBack = { currentScreen = Screen.LayerLocalCommunity },
                    onCategorySelected = { category ->
                        PlatformLogger.d("CIRISApp", "[Screen.EnvironmentInfo] Category selected: $category")
                        environmentInfoViewModel.setCategory(category)
                    },
                    onAddItem = {
                        PlatformLogger.d("CIRISApp", "[Screen.EnvironmentInfo] Add item clicked")
                        environmentInfoViewModel.showAddDialog(true)
                    },
                    onCreateItem = { name, category, quantity, condition, notes ->
                        PlatformLogger.i("CIRISApp", "[Screen.EnvironmentInfo] Creating item: $name")
                        environmentInfoViewModel.createItem(name, category, quantity, condition, notes)
                    },
                    onDeleteItem = { nodeId ->
                        PlatformLogger.i("CIRISApp", "[Screen.EnvironmentInfo] Deleting item: $nodeId")
                        environmentInfoViewModel.deleteItem(nodeId)
                    },
                    onDismissAddDialog = {
                        environmentInfoViewModel.showAddDialog(false)
                    }
                )
            }

            Screen.Trust -> {
                TrustPage(
                    apiClient = apiClient,
                    onNavigateBack = {
                        PlatformLogger.i("CIRISApp", "[Screen.Trust] Navigating back to Interact")
                        currentScreen = Screen.Interact
                    },
                    deviceAttestationCallback = deviceAttestationCallback
                )
            }

            Screen.SkillStudio -> skillStudioScreenContent()

            // ─── 2.9.4 — New Epistemic Commons surfaces ──────────────────────
            Screen.HealthReputation -> {
                ai.ciris.mobile.shared.ui.screens.HealthReputationScreen(
                    state = capacityForCard,
                    onIssueClick = { url -> uriHandler.openUri(url) },
                )
            }
            Screen.NetworkOps -> {
                ai.ciris.mobile.shared.ui.screens.NetworkOpsScreen(
                    viewModel = networkViewModel,
                    onOpenFederationHub = { currentScreen = Screen.LayerGlobalCommons },
                    apiClient = apiClient,
                )
            }
            // CSD-045: This node › Own standing (tier S), node routes only.
            Screen.NodeSelfStanding -> {
                ai.ciris.mobile.shared.ui.screens.NodeSelfStandingScreen(apiClient = apiClient)
            }
            Screen.Storage -> {
                ai.ciris.mobile.shared.ui.screens.StorageScreen(
                    apiClient = apiClient,
                )
            }
            Screen.Constitutional -> {
                val accordFamily by accordViewModel.family.collectAsState()
                val accordHolders by accordViewModel.holders.collectAsState()
                val accordThreshold by accordViewModel.holderThreshold.collectAsState()
                val accordHaltStatus by accordViewModel.haltStatus.collectAsState()
                val isAccordLoading by accordViewModel.loading.collectAsState()
                ai.ciris.mobile.shared.ui.screens.federation.ConstitutionalScreen(
                    family = accordFamily,
                    holders = accordHolders,
                    holderThreshold = accordThreshold,
                    haltStatus = accordHaltStatus,
                    isLoading = isAccordLoading,
                    familyRead = accordViewModel.familyRead.collectAsState().value,
                    rosterRead = accordViewModel.rosterRead.collectAsState().value,
                    onRefresh = { accordViewModel.refresh() },
                    onNavigateBack = { currentScreen = Screen.LayerGlobalCommons },
                    onOpenAccordCeremony = { currentScreen = Screen.AccordCeremony },
                    onOpenProvisionHolder = { currentScreen = Screen.ProvisionAccordHolder },
                    onIssueClick = { url -> uriHandler.openUri(url) },
                    nodeEdition = nodeCapabilities.edition,
                )
            }
            // The federation transport hub. Reached via the Global Commons
            // layer in the Commons sidebar group; federation sub-screens
            // back-nav here.
            Screen.LayerGlobalCommons -> {
                ai.ciris.mobile.shared.ui.screens.NetworkScreen(
                    viewModel = networkViewModel,
                    // The agent's network mode is set in Settings, its one door
                    // (CSD-051 §3); a bare node has no mode, so no link.
                    hasAgent = clientMode?.isAgent == true,
                    onOpenModeSettings = { currentScreen = Screen.Settings },
                    onTileClick = { tile ->
                        currentScreen = when (tile) {
                            ai.ciris.mobile.shared.ui.screens.NetworkTile.IDENTITY -> Screen.NetworkIdentity
                            ai.ciris.mobile.shared.ui.screens.NetworkTile.TRUST_GRAPH -> Screen.NetworkTrustGraph
                            ai.ciris.mobile.shared.ui.screens.NetworkTile.PEERS -> Screen.NetworkPeers
                            ai.ciris.mobile.shared.ui.screens.NetworkTile.INTERFACES -> Screen.NetworkInterfaces
                            ai.ciris.mobile.shared.ui.screens.NetworkTile.PATHS -> Screen.NetworkPaths
                            ai.ciris.mobile.shared.ui.screens.NetworkTile.ANNOUNCES -> Screen.NetworkAnnounces
                            ai.ciris.mobile.shared.ui.screens.NetworkTile.QUEUE -> Screen.NetworkQueue
                            ai.ciris.mobile.shared.ui.screens.NetworkTile.DIAGNOSTICS -> Screen.NetworkDiagnostics
                            ai.ciris.mobile.shared.ui.screens.NetworkTile.CONTENT -> Screen.NetworkContent
                        }
                    },
                )
            }
            // ── Federation sub-screens (reached from NetworkScreen tiles) ──
            Screen.NetworkIdentity -> ai.ciris.mobile.shared.ui.screens.federation.NetworkIdentityScreen(
                apiClient = apiClient,
                onNavigateBack = { currentScreen = Screen.LayerGlobalCommons },
                onIssueClick = { url -> uriHandler.openUri(url) },
            )
            // CSD-046 retired Screen.NetworkMap into the Trust graph: both drew the
            // same peer list in the same three tiers (canonical / trusted / the rest).
            Screen.NetworkTrustGraph -> ai.ciris.mobile.shared.ui.screens.federation.NetworkTrustGraphScreen(
                apiClient = apiClient,
                onPeerClick = { keyId -> currentScreen = Screen.NetworkPeerDetail(keyId) },
                onIssueClick = { url -> uriHandler.openUri(url) },
            )
            Screen.NetworkPeers -> ai.ciris.mobile.shared.ui.screens.federation.NetworkPeersScreen(
                apiClient = apiClient,
                onNavigateBack = { currentScreen = Screen.LayerGlobalCommons },
                onPeerClick = { keyId -> currentScreen = Screen.NetworkPeerDetail(keyId) },
                onIssueClick = { url -> uriHandler.openUri(url) },
            )
            is Screen.NetworkPeerDetail -> ai.ciris.mobile.shared.ui.screens.federation.NetworkPeerDetailScreen(
                apiClient = apiClient,
                keyId = (currentScreen as Screen.NetworkPeerDetail).keyId,
                onNavigateBack = { currentScreen = Screen.NetworkPeers },
            )
            Screen.NetworkInterfaces -> ai.ciris.mobile.shared.ui.screens.federation.NetworkInterfacesScreen(
                apiClient = apiClient,
                onIssueClick = { url -> uriHandler.openUri(url) },
            )
            Screen.NetworkPaths -> ai.ciris.mobile.shared.ui.screens.federation.NetworkPathsScreen(
                apiClient = apiClient,
                onIssueClick = { url -> uriHandler.openUri(url) },
            )
            Screen.NetworkAnnounces -> ai.ciris.mobile.shared.ui.screens.federation.NetworkAnnouncesScreen(
                apiClient = apiClient,
                onIssueClick = { url -> uriHandler.openUri(url) },
            )
            Screen.NetworkQueue -> ai.ciris.mobile.shared.ui.screens.federation.NetworkQueueScreen(
                apiClient = apiClient,
                onIssueClick = { url -> uriHandler.openUri(url) },
            )
            Screen.NetworkDiagnostics -> ai.ciris.mobile.shared.ui.screens.federation.NetworkDiagnosticsScreen(
                apiClient = apiClient,
                onIssueClick = { url -> uriHandler.openUri(url) },
            )
            Screen.NetworkContent -> ai.ciris.mobile.shared.ui.screens.federation.NetworkContentScreen(
                apiClient = apiClient,
                onIssueClick = { url -> uriHandler.openUri(url) },
            )
            // The destinations shell's own page (CIRISClient#543), every app's shell since CIRISClient#547.
            is Screen.MorePage -> {
                ai.ciris.mobile.shared.ui.shell.DestinationPage(
                    destination = ShellDestination.MORE,
                    entry = ShellEntry.byId(ShellDestination.MORE, (currentScreen as Screen.MorePage).row),
                    hasAgent = clientMode?.isAgent ?: false,
                    onOpen = { target -> currentScreen = target },
                )
            }
            // Any other screen is another destination's (destinationOf).
            else -> {}
            }
            } // close moreScreens

            // No destination: before the shell (startup, sign-in, first run), the grid's own pages (a circle's
            // tab, an instrument), and the screens §2.7 gives no row.
            val unplacedScreens: @Composable () -> Unit = unplaced@{
            when (currentScreen) {
            Screen.Startup -> {
                StartupScreen(viewModel = startupViewModel, afterSetup = startupAfterSetup)
            }

            is Screen.MeshUpgraded -> {
                val next = (currentScreen as Screen.MeshUpgraded).next
                ai.ciris.mobile.shared.ui.screens.MeshUpgradedScreen(onContinue = { currentScreen = next })
            }

            Screen.Login -> {
                platformLog(TAG, "[DEBUG][Screen.Login] Rendering login screen, googleSignInCallback=${if (googleSignInCallback != null) "PRESENT" else "NULL"}, isFirstRun=$isFirstRun")

                // FIRST RUN shows the Login screen on EVERY platform — including
                // desktop. Desktop has no native Google SDK, but ciris-server 0.5.165+
                // serves a browser sign-in the app collects over /v1/auth/oauth/handoff
                // (CIRISAgent#1028), so `googleSignInCallback == null` no longer means
                // "no OAuth possible" — it only means "use the browser flow." Auto-
                // skipping desktop straight to Setup buried the Google option the user
                // came for; now they land on Login and CHOOSE Google (browser) or local.
                LaunchedEffect(googleSignInCallback, isFirstRun) {
                    when {
                        isFirstRun == true && googleSignInCallback == null ->
                            platformLog(TAG, "[INFO][Screen.Login] Desktop first-run - showing Login (Google via browser handoff, or local)")
                        isFirstRun == true && googleSignInCallback != null ->
                            platformLog(TAG, "[INFO][Screen.Login] Mobile first-run - showing login for OAuth sign-in")
                        googleSignInCallback == null && isFirstRun == false ->
                            platformLog(TAG, "[INFO][Screen.Login] Desktop existing user - showing local login form")
                    }
                }

                // Probe which OAuth providers this build actually has credentials for.
                // A provider is present only when the node was provisioned with its
                // client_id + client_secret (the PKCE secret CI bakes into oauth.json).
                // Absent → grey the sign-in button rather than dangle a door that opens
                // onto redirect_uri_mismatch. Native Apple sign-in (iOS) doesn't ride
                // the node's browser-OAuth creds, so it stays live regardless.
                var googleOAuthAvailable by remember { mutableStateOf(true) }
                // What a never-seen account would get here, from the node's own
                // predicate (GET /v1/auth/signin-state, CSD-081, CIRISClient#110).
                var signinState by remember { mutableStateOf<ai.ciris.mobile.shared.models.SigninState?>(null) }
                LaunchedEffect(Unit) {
                    signinState = apiClient.getSigninState(nodeRoutes.value)
                }
                LaunchedEffect(Unit) {
                    val providerId = if (isIOS()) "apple" else "google"
                    runCatching { apiClient.getOAuthProviders(nodeRoutes.value) }
                        .onSuccess { providers ->
                            googleOAuthAvailable = isIOS() || providers.any { it.equals(providerId, ignoreCase = true) }
                            platformLog(TAG, "[INFO][OAuthProviders] available=$providers gate=$providerId enabled=$googleOAuthAvailable")
                        }
                        .onFailure { e ->
                            googleOAuthAvailable = isIOS()
                            platformLog(TAG, "[DEBUG][OAuthProviders] probe failed: ${e.message?.take(60)} → enabled=$googleOAuthAvailable")
                        }
                }

                // 2.9.2 — Fetch the personal-install owner hint each time
                // the Login screen renders. Always-fetch (rather than
                // gated on isFirstRun) because: (a) isFirstRun is a state
                // variable seeded at startup and not refreshed on
                // logout, so the post-setup → logout path would
                // otherwise never see a hint; (b) the server returns
                // {"owner_hint": null} on pre-setup devices, so the
                // pre-setup cost is one cheap API call and a null
                // assignment; (c) network blip / pre-2.9.2 backend /
                // multi-tenant server all degrade to a null hint and we
                // render the Login screen exactly like 2.9.1 did.
                LaunchedEffect(Unit) {
                    // PRESENTATION ONLY — the masked "welcome back" string. It
                    // gates nothing (FSD §5); ownership routing uses
                    // /v1/setup/owned-nodes. /v1/auth is node-native, so ask the
                    // NODE, not the brain.
                    runCatching { apiClient.getOwnerHint(nodeRoutes.value) }
                        .onSuccess { hint ->
                            ownerHint = hint
                            if (hint != null) {
                                platformLog(
                                    TAG,
                                    "[INFO][OwnerHint] Loaded: name=${hint.first_name} email=${hint.masked_email}"
                                )
                            } else {
                                platformLog(TAG, "[DEBUG][OwnerHint] null hint (pre-setup or non-personal-install)")
                            }
                        }
                        .onFailure { e ->
                            platformLog(TAG, "[DEBUG][OwnerHint] fetch failed: ${e.message?.take(60)}")
                        }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                LoginScreen(
                    onGoogleSignIn = {
                        platformLog(TAG, "[INFO][onGoogleSignIn] Button click handler invoked, googleSignInCallback=${if (googleSignInCallback != null) "PRESENT" else "NULL"}")
                        if (googleSignInCallback != null) {
                            // Use platform-specific Google sign-in
                            platformLog(TAG, "[INFO][onGoogleSignIn] Callback is not null, calling onGoogleSignInRequested...")
                            isLoginLoading = true
                            loginStatusMessage = LocalizationHelper.getString("mobile.status_signing_in", mapOf("provider" to getOAuthProviderName()))
                            loginErrorMessage = null

                            // 2.9.3 — force the account picker every time. Default
                            // CredentialManager behavior auto-resumes the last-used
                            // Google account; on a personal-install device that's
                            // typically the WRONG account for users with multiple
                            // signed-in accounts on their device, and they had no
                            // affordance to switch (CIRISAgent#794 Bug B). Force-
                            // chooser costs one extra tap on the happy path and
                            // eliminates a whole class of "wrong account" stalls.
                            googleSignInCallback.onGoogleSignInRequested(
                                forceAccountChooser = true,
                            ) { result ->
                                platformLog(TAG, "[INFO][onGoogleSignIn] Got result from native sign-in: ${result::class.simpleName}")
                                isLoginLoading = false
                                loginStatusMessage = null

                                platformLog(TAG, "[DEBUG][onGoogleSignIn] Processing result: $result")
                                when (result) {
                                    is NativeSignInResult.Success -> {
                                        platformLog(TAG, "[INFO] Sign-in success: userId=${result.userId}, email=${result.email}")

                                        // Check if setup is already complete
                                        coroutineScope.launch {
                                            platformLog(TAG, "[INFO] Checking setup status at ${nodeRoutes.value}...")
                                            val setupRequired = checkFirstRunStatus(nodeRoutes.value, nodeRoutes.value) // No retries needed here - server is up
                                            platformLog(TAG, "[INFO] Setup required check result: $setupRequired")

                                            if (setupRequired == false) {
                                                // Setup already done - exchange token immediately
                                                platformLog(TAG, "[INFO] Setup already complete, exchanging token directly")
                                                try {
                                                    platformLog(TAG, "[INFO] Calling apiClient.nativeAuth() for provider=${result.provider}...")
                                                    val authResponse = apiClient.nativeAuth(result.idToken, result.userId, result.provider)
                                                    val cirisToken = authResponse.access_token
                                                    if (providerSessionNotLinked(authResponse.user.role)) {
                                                        loginErrorMessage = LocalizationHelper.getString(ai.ciris.mobile.shared.auth.SIGNIN_NOT_LINKED_KEY)
                                                        return@launch
                                                    }
                                                    platformLog(TAG, "[INFO] Got CIRIS access token: ${cirisToken.take(8)}...${cirisToken.takeLast(4)}")

                                                    // Set the token on the API client
                                                    apiClient.setAccessToken(cirisToken)
                                                    onTokenUpdated?.invoke(cirisToken) // Notify MainActivity for BillingManager
                                                    currentAccessToken = cirisToken
                                                    apiClient.logTokenState() // Debug: confirm token was set

                                                    // Save to secure storage
                                                    secureStorage.saveAccessToken(cirisToken)
                                                        .onSuccess { PlatformLogger.i(TAG, " CIRIS token saved to secure storage") }
                                                        .onFailure { e -> PlatformLogger.w(TAG, " Failed to save token: ${e.message}") }
                                                    settingsViewModel.recordSignIn(ai.ciris.mobile.shared.models.SignInMethod.fromProvider(result.provider))

                                                    // Update .env file with fresh OAuth ID token for billing
                                                    PlatformLogger.i(TAG, " Writing OAuth ID token to .env for Python billing...")
                                                    envFileUpdater.updateEnvWithToken(result.idToken)
                                                        .onSuccess { updated ->
                                                            if (updated) PlatformLogger.i(TAG, " .env updated, .config_reload signal written")
                                                        }
                                                        .onFailure { e -> PlatformLogger.e(TAG, " Failed to update .env: ${e.message}") }

                                                    // Wait for Python to detect .config_reload and reload .env
                                                    PlatformLogger.i(TAG, " Waiting 1.5s for Python to reload billing token...")
                                                    kotlinx.coroutines.delay(1500)
                                                    PlatformLogger.i(TAG, " Python reload wait complete")

                                                    // Handle new token with TokenManager for periodic refresh.
                                                    // exchange = false: this path has just exchanged it and
                                                    // written .env; the default asked the node for a second
                                                    // session and wrote .config_reload a second time.
                                                    tokenManager.handleNewToken(result.idToken, result.provider, exchange = false)
                                                    // A sign-in by hand: the session is new, and it
                                                    // counts as the sign-in a lock turn-off needs.
                                                    sessionRenewal.onFreshSession()
                                                    signInLock.onInteractiveSignIn()

                                                    // Check for degraded mode first - skip WORK state wait if no LLM
                                                    loginStatusMessage =
                                                        LocalizationHelper.getString(if (shouldWaitForAgent()) "mobile.status_waiting_agent" else "mobile.status_connecting")
                                                    var agentReady = false
                                                    var inDegradedMode = false
                                                    var pollAttempts = 0

                                                    if (!shouldWaitForAgent()) {
                                                        // NODE mode, or an unprobed gate — nothing to wait for.
                                                        PlatformLogger.i(TAG, " No agent to wait for (clientMode=${clientMode ?: "unprobed"}) — skipping WORK-state wait")
                                                        agentReady = true
                                                    }

                                                    // Quick check for degraded mode via health endpoint (agent only)
                                                    if (shouldWaitForAgent()) {
                                                        try {
                                                            val health = apiClient.getSystemHealth()
                                                            if (health.degradedMode) {
                                                                PlatformLogger.i(TAG, " Degraded mode detected - no working LLM provider")
                                                                loginStatusMessage = "Running in limited mode (no LLM)"
                                                                inDegradedMode = true
                                                                agentReady = true  // Skip waiting for WORK state
                                                            }
                                                        } catch (e: Exception) {
                                                            PlatformLogger.d(TAG, " Could not check degraded mode: ${e.message?.take(30)}")
                                                        }
                                                    }

                                                    // Only wait for WORK state if not in degraded mode
                                                    while (pollAttempts < 150 && !agentReady) {
                                                        try {
                                                            val status = apiClient.getSystemStatus()
                                                            val cogState = status.cognitive_state ?: "UNKNOWN"
                                                            if (cogState.uppercase() == "WORK") {
                                                                agentReady = true
                                                                break
                                                            }
                                                            loginStatusMessage = LocalizationHelper.getString("mobile.status_agent_state", mapOf("state" to cogState.toString()))
                                                        } catch (e: Exception) {
                                                            loginStatusMessage = "Connecting to backend..."
                                                        }
                                                        kotlinx.coroutines.delay(200)
                                                        pollAttempts++
                                                    }

                                                    if (inDegradedMode) {
                                                        loginStatusMessage = "Limited mode - configure LLM"
                                                    }

                                                    // Trigger data loading
                                                    PlatformLogger.i(TAG, " Triggering billingViewModel.loadBalance()...")
                                                    handOffToInteract(interactViewModel, billingViewModel, adaptersViewModel)

                                                    isLoginLoading = false
                                                    loginStatusMessage = null
                                                    platformLog(TAG, "[INFO] Navigating to home (node) screen")
                                                    currentScreen = homeTarget()
                                                } catch (e: Exception) {
                                                    platformLog(TAG, "[ERROR] Token exchange failed: ${e::class.simpleName}: ${e.message}")
                                                    isLoginLoading = false
                                                    loginStatusMessage = null
                                                    // 2.9.2 — detect the personal-install
                                                    // observer-block 403 and route through
                                                    // the structured recovery card. The
                                                    // server error body looks like:
                                                    //   Token exchange failed (403): {"detail":{"code":"auth_personal_install_observer_blocked","message":"...","owner_hint":{...}}}
                                                    val errText = e.message ?: ""
                                                    if (errText.contains("auth_personal_install_observer_blocked")) {
                                                        observerBlocked = true
                                                        // 2.9.3 — keep the raw server message as a
                                                        // fallback (was cleared to null in 2.9.2,
                                                        // which produced a silent failure when the
                                                        // recovery card also failed to render — see
                                                        // CIRISAgent#794). The Login screen renders
                                                        // the card on observerBlocked AND surfaces
                                                        // errorMessage in the else branch if for any
                                                        // reason the card doesn't render.
                                                        loginErrorMessage =
                                                            "This device is set up for a different account. Choose a different Google account or reset the device."
                                                        val parsedHint = ai.ciris.mobile.shared.utils.parseOwnerHintFromErrorBody(errText)
                                                        if (parsedHint != null) {
                                                            ownerHint = parsedHint
                                                            platformLog(TAG, "[INFO] Observer-blocked recovery — owner_hint=${parsedHint.first_name}/${parsedHint.masked_email}")
                                                        } else {
                                                            // Bugged-install case: server returned the
                                                            // 403 but no owner_hint (no SYSTEM_ADMIN
                                                            // exists). The recovery card renders with
                                                            // a generic body — see ObserverBlocked-
                                                            // RecoveryCard. The setup-status check in
                                                            // 2.9.3 should also auto-route bugged
                                                            // installs back to setup, but the card +
                                                            // Reset device acts as the manual escape.
                                                            platformLog(TAG, "[WARN] Observer-blocked with no owner_hint — bugged install (#794)?")
                                                        }
                                                    } else {
                                                        // A refusal by id (and a sign-in the node HELD because it has
                                                        // no owner yet, CIRISServer#992) is said in the bundle's words.
                                                        loginErrorMessage = loginRefusalText(e) ?: "Token exchange failed: ${e.message}"
                                                    }
                                                }
                                            } else {
                                                // Setup needed - go through wizard
                                                platformLog(TAG, "[INFO] Setup required - storing tokens and navigating to Setup wizard (provider=${result.provider})")
                                                pendingIdToken = result.idToken
                                                pendingUserId = result.userId
                                                pendingProvider = result.provider
                                                tokenManager.setCurrentProvider(result.provider)
                                                handOffToSetup(
                                                    setupViewModel,
                                                    isAuth = true,
                                                    idToken = result.idToken,
                                                    email = result.email,
                                                    userId = result.userId,
                                                    provider = result.provider
                                                )
                                                platformLog(TAG, "[INFO] Navigating to Screen.Setup")
                                                currentScreen = Screen.Setup
                                            }
                                        }
                                    }
                                    is NativeSignInResult.Error -> {
                                        loginErrorMessage = "Sign-in failed: ${result.message}"
                                    }
                                    NativeSignInResult.Cancelled -> {
                                        // User cancelled, stay on login screen
                                    }
                                }
                            }
                    } else {
                        // DESKTOP: no native Google SDK, so sign in through the
                        // BROWSER against this node's OAuth front door. Until the
                        // node minted a session on callback there was nothing for
                        // this process to hold, so desktop offered local login
                        // only and this branch just said "not available".
                        //
                        // Two processes, one sign-in: we generate a nonce, open the
                        // browser with it, and poll until the node hands the bearer
                        // over. 204 means NOT YET, which is why the loop keeps
                        // going instead of treating a quiet answer as failure.
                        platformLog(TAG, "[INFO][onGoogleSignIn] desktop browser flow (no native SDK)")
                        isLoginLoading = true
                        loginErrorMessage = null
                        loginStatusMessage = LocalizationHelper.getString("auth.browser_signin.waiting")
                        val nonce = newAppNonce()
                        val signInUrl = apiClient.oauthBrowserLoginUrl("google", nonce, nodeRoutes.value)
                        // Log the URL we hand the browser. A sign-in completed in
                        // some OTHER tab — one opened earlier at the plain
                        // /login URL — carries no app_nonce, parks nothing, and
                        // leaves this poll waiting forever while the node reports
                        // a perfectly successful sign-in. Without this line the
                        // two are indistinguishable from the client side.
                        platformLog(TAG, "[INFO][onGoogleSignIn] opening browser: $signInUrl")
                        if (!openUrlInBrowser(signInUrl)) {
                            // Say so now, with the address, instead of polling for a
                            // browser nobody asked to open (CIRISClient#284). The poll
                            // still runs, so opening the address by hand still works.
                            platformLog(TAG, "[WARN][onGoogleSignIn] no browser accepted the sign-in URL")
                            loginStatusMessage = LocalizationHelper.getString(
                                "auth.browser_signin.no_browser", mapOf("url" to signInUrl),
                            )
                        }
                        coroutineScope.launch {
                            // ONE LOOP, SHARED WITH THE BILLING REFRESH
                            // (BrowserSignIn.kt): ~3 minutes of polling, 204 is
                            // NOT YET, a `reason_id` is STOP (CIRISClient#57), a
                            // stray tab is accepted after ~20s.
                            val result = collectBrowserSignIn(
                                poll = { n, allowUnbound -> apiClient.pollOAuthHandoff(n, nodeRoutes.value, allowUnbound = allowUnbound) },
                                nonce = nonce,
                                log = { platformLog(TAG, "[INFO][onGoogleSignIn] $it") },
                            )
                            isLoginLoading = false
                            loginStatusMessage = null
                            val collected = when (result) {
                                is BrowserSignInResult.Refused -> {
                                    // THE REASON, IN THE APP. The node's reason_id is a
                                    // localisation key ("auth.oauth.flow_expired" is in
                                    // en.json verbatim), so the message the person only
                                    // ever saw in a browser tab they may have closed is now
                                    // on the screen they are looking at — including the
                                    // recovery instruction that would have ended the
                                    // incident before it reached Reset (CIRISClient#57).
                                    loginErrorMessage = LocalizationHelper.getString(result.reasonId)
                                    platformLog(TAG, "[WARN][onGoogleSignIn] node refused the hand-off: ${result.reasonId}")
                                    return@launch
                                }
                                is BrowserSignInResult.TimedOut -> {
                                    // Say WHICH failure this is. "Sign-in failed" would
                                    // cover both "you closed the tab" and "the node is
                                    // broken", and only one of those is the user's to fix.
                                    loginErrorMessage =
                                        LocalizationHelper.getString("auth.browser_signin.timed_out")
                                    platformLog(TAG, "[WARN][onGoogleSignIn] no hand-off after ${result.waitedSeconds}s. If you signed in successfully, the browser tab was probably an OLD one opened without ?app_nonce= — close stray CIRIS sign-in tabs and use the button again.")
                                    return@launch
                                }
                                is BrowserSignInResult.BrowserNeverArrived -> {
                                    // Not an expiry: the node never heard from the browser
                                    // at all, so the fix is the browser, not the account.
                                    loginErrorMessage =
                                        LocalizationHelper.getString("auth.browser_signin.never_arrived")
                                    platformLog(TAG, "[WARN][onGoogleSignIn] the node never saw the browser for this nonce in ${result.waitedSeconds}s — did a browser open at $signInUrl?")
                                    return@launch
                                }
                                // Not asked for here (Login never sends `intent=hold`): a held answer has no session.
                                is BrowserSignInResult.Held -> {
                                    loginErrorMessage = LocalizationHelper.getString("mobile.auth_oauth_intent_invalid")
                                    platformLog(TAG, "[WARN][onGoogleSignIn] the hand-off answered held to a sign-in that did not ask to hold")
                                    return@launch
                                }
                                is BrowserSignInResult.Collected -> result.handoff
                            }
                            if (isFirstRun != true && providerSessionNotLinked(collected.role.ifBlank { null })) {
                                loginErrorMessage = LocalizationHelper.getString(ai.ciris.mobile.shared.auth.SIGNIN_NOT_LINKED_KEY)
                                return@launch
                            }
                            run {
                                platformLog(TAG, "[INFO][onGoogleSignIn] desktop browser sign-in collected a session")
                                currentAccessToken = collected.accessToken
                                apiClient.setAccessToken(collected.accessToken)
                                secureStorage.saveAccessToken(collected.accessToken)
                                // The desktop browser hand-off is the Google flow (onGoogleSignIn).
                                settingsViewModel.recordSignIn(ai.ciris.mobile.shared.models.SignInMethod.GOOGLE)
                                onTokenUpdated?.invoke(collected.accessToken)
                                if (isFirstRun == true) {
                                    // Hand the identity to the wizard: it derives the
                                    // federation-ID name from <provider>-<subject>, so
                                    // arriving with only a bearer would put the user
                                    // back to inventing a unique name by hand.
                                    handOffToSetup(
                                        setupViewModel,
                                        isAuth = true,
                                        // Forward the provider's ID token when the node
                                        // sends one (CIRISServer#434, ciris-server
                                        // 0.5.177+). This used to be a hard null, which
                                        // left isGoogleAuth=true with googleIdToken=null
                                        // — and CIRIS_PROXY sends this token AS the LLM
                                        // api_key, so a Google-signed-in desktop user
                                        // could not choose the proxy at all.
                                        idToken = collected.idToken,
                                        email = collected.email,
                                        userId = collected.externalId,
                                        provider = collected.provider,
                                    )
                                    currentScreen = Screen.Setup
                                } else {
                                    // THE TOKEN "SIGN IN AGAIN" WAS SUPPOSED TO FIX
                                    // (CIRISClient#172). The hand-off carries the
                                    // provider's id_token — the very credential the
                                    // agent spends at the hosted proxy — and this
                                    // path collected it and dropped it, so a desktop
                                    // re-sign-in left .env exactly as stale as it
                                    // found it. Now it is written through.
                                    val idToken = collected.idToken
                                    if (!idToken.isNullOrBlank()) {
                                        adoptBillingIdToken(idToken, collected.provider, envFileUpdater, tokenManager)
                                            .onSuccess { platformLog(TAG, "[INFO][onGoogleSignIn] fresh id_token written to .env for billing") }
                                            .onFailure { e -> platformLog(TAG, "[ERROR][onGoogleSignIn] could not write id_token to .env: ${e.message}") }
                                    } else {
                                        platformLog(TAG, "[WARN][onGoogleSignIn] hand-off carried no id_token (node predates ciris-server 0.5.177) — billing token not refreshed")
                                    }
                                    handOffToInteract(interactViewModel, billing = null, adapters = null)
                                    currentScreen = homeTarget()
                                }
                            }
                        }
                    }
                    },
                    onLocalLogin = {
                        // First run - go to setup wizard for BYOK setup
                        platformLog(TAG, "[INFO][onLocalLogin] First run - going to setup for BYOK")
                        loginErrorMessage = null
                        handOffToSetup(
                            setupViewModel,
                            isAuth = false,
                            idToken = null,
                            email = null,
                            userId = null
                        )
                        currentScreen = Screen.Setup
                    },
                    onLocalLoginSubmit = { username, password ->
                        // Handle local login form submission
                        platformLog(TAG, "[INFO][onLocalLoginSubmit] Logging in with username: $username")
                        isLoginLoading = true
                        loginStatusMessage = LocalizationHelper.getString("mobile.status_logging_in")
                        loginErrorMessage = null

                        coroutineScope.launch {
                            try {
                                val cirisToken = withContext(Dispatchers.Default) {
                                    val authResponse = apiClient.login(username, password)
                                    authResponse.access_token
                                }

                                // SAY WHICH TOKEN THIS IS.
                                //
                                // This read "Got CIRIS access token", copied from the
                                // OAuth exchange path where that is true. Here it is a
                                // LOCAL session bearer from username/password — no
                                // OAuth, no CIRIS services. A user reading his own log
                                // reasonably concluded he had a CIRIS-services token he
                                // had never signed up for.
                                platformLog(TAG, "[INFO] Local sign-in session token: ${cirisToken.take(8)}...${cirisToken.takeLast(4)}")

                                // Set the token on the API client, and tell the host, whose own client
                                // (purchases, the device attestation) otherwise keeps the session before it.
                                apiClient.setAccessToken(cirisToken)
                                onTokenUpdated?.invoke(cirisToken)
                                currentAccessToken = cirisToken
                                apiClient.logTokenState()

                                // Save to secure storage
                                secureStorage.saveAccessToken(cirisToken)
                                    .onSuccess { PlatformLogger.i(TAG, " CIRIS token saved to secure storage") }
                                    .onFailure { e -> PlatformLogger.w(TAG, " Failed to save token: ${e.message}") }
                                settingsViewModel.recordSignIn(ai.ciris.mobile.shared.models.SignInMethod.PASSWORD)
                                // The session is renewed by a person: retire the
                                // "sign in again" state (only the OAuth path did,
                                // via handleNewToken) and note the sign-in.
                                tokenManager.clearInteractiveLoginNeeded()
                                sessionRenewal.onFreshSession()
                                signInLock.onInteractiveSignIn()

                                // Check for degraded mode first - skip WORK state wait if no LLM
                                // THIS LOG LINE IS THE DIAGNOSIS (CIRISClient#48). It read
                                // "waiting for agent" on a bare node for the 30 s the loop
                                // below then spent, and that is how the 34-40 s was found.
                                // It now names the gate rather than a default, so the next
                                // reader gets the fact instead of the guess.
                                PlatformLogger.i(TAG, " Local login successful, waiting for ${if (shouldWaitForAgent()) "agent" else "node"} (clientMode=${clientMode ?: "unprobed"})...")
                                loginStatusMessage =
                                    LocalizationHelper.getString(if (shouldWaitForAgent()) "mobile.status_waiting_agent" else "mobile.status_connecting")
                                var agentReady = false
                                var inDegradedMode = false
                                var pollAttempts = 0

                                if (!shouldWaitForAgent()) {
                                    // NODE mode, or an unprobed gate — nothing to wait for.
                                    // THIS IS THE 34-40 SECONDS (CIRISClient#48). The gate is
                                    // routinely still null here: login is reached BEFORE the
                                    // probe resolves on a run-without-AI install, so the old
                                    // `!isAgentMode` test read "agent" and fell into the poll.
                                    PlatformLogger.i(TAG, " No agent to wait for (clientMode=${clientMode ?: "unprobed"}) — skipping WORK-state wait")
                                    agentReady = true
                                }

                                // Quick check for degraded mode via health endpoint (agent only)
                                if (shouldWaitForAgent()) {
                                    try {
                                        val health = apiClient.getSystemHealth()
                                        if (health.degradedMode) {
                                            PlatformLogger.i(TAG, " Degraded mode detected - no working LLM provider")
                                            loginStatusMessage = "Running in limited mode (no LLM)"
                                            inDegradedMode = true
                                            agentReady = true  // Skip waiting for WORK state
                                        }
                                    } catch (e: Exception) {
                                        PlatformLogger.d(TAG, " Could not check degraded mode: ${e.message?.take(30)}")
                                    }
                                }

                                // Only wait for WORK state if not in degraded mode
                                while (pollAttempts < 150 && !agentReady) {
                                    try {
                                        val status = apiClient.getSystemStatus()
                                        val cogState = status.cognitive_state ?: "UNKNOWN"
                                        if (cogState.uppercase() == "WORK") {
                                            agentReady = true
                                            break
                                        }
                                        loginStatusMessage = LocalizationHelper.getString("mobile.status_agent_state", mapOf("state" to cogState.toString()))
                                    } catch (e: Exception) {
                                        loginStatusMessage = "Connecting to backend..."
                                    }
                                    kotlinx.coroutines.delay(200)
                                    pollAttempts++
                                }

                                if (inDegradedMode) {
                                    loginStatusMessage = "Limited mode - configure LLM"
                                }

                                // Trigger data loading
                                handOffToInteract(interactViewModel, billingViewModel, adaptersViewModel)

                                isLoginLoading = false
                                loginStatusMessage = null
                                currentScreen = homeTarget()
                            } catch (e: Exception) {
                                platformLog(TAG, "[ERROR] Local login failed: ${e::class.simpleName}: ${e.message}")
                                isLoginLoading = false
                                loginStatusMessage = null
                                loginErrorMessage = loginRefusalText(e) ?: "Login failed: ${e.message}"
                            }
                        }
                    },
                    onServerSettings = { currentScreen = Screen.ServerConnection },
                    onChooseDifferentAccount = {
                        // 2.9.2 recovery action — re-run the native sign-in
                        // with the account chooser forced open. On Android
                        // the GoogleSignInCallback impl calls
                        // CredentialManager.clearCredentialState() before
                        // launching the request, so the user sees Google's
                        // multi-account picker instead of the cached
                        // account. iOS uses the same callback path.
                        platformLog(TAG, "[INFO][onChooseDifferentAccount] Clearing observerBlocked + re-launching sign-in with account picker")
                        observerBlocked = false
                        loginErrorMessage = null
                        if (googleSignInCallback != null) {
                            isLoginLoading = true
                            loginStatusMessage = LocalizationHelper.getString(
                                "mobile.status_signing_in",
                                mapOf("provider" to getOAuthProviderName())
                            )
                            // The forceAccountChooser flag tells the platform
                            // impl to call clearCredentialState() before the
                            // sign-in request — see GoogleSignInCallback
                            // platform implementations.
                            googleSignInCallback.onGoogleSignInRequested(
                                forceAccountChooser = true,
                            ) { result ->
                                isLoginLoading = false
                                loginStatusMessage = null
                                if (result is NativeSignInResult.Error) {
                                    loginErrorMessage = "Sign-in failed: ${result.message}"
                                }
                                // Success path is handled by the original
                                // onGoogleSignIn handler when the user runs
                                // the regular flow next time; for the
                                // recovery dialog we just reset state.
                            }
                        }
                    },
                    onResetSetup = {
                        // ERASE, because that is what the dialog promises: "This will erase
                        // all local data and return to the setup wizard. This cannot be
                        // undone." It used to call logout() and nothing else, so the node
                        // kept its .env and database, the app returned to Login instead of
                        // the wizard, and the next Google sign-in failed 403
                        // auth.oauth.no_local_identity. The user was told "data wiped" with
                        // no way to see that nothing had been.
                        //
                        // The authenticated reset (POST /v1/system/data/reset-account) is
                        // AuthAdminDep-gated and unreachable here: having no token is WHY
                        // this screen is showing. So the wipe is client-side.
                        platformLog(TAG, "[INFO][onResetSetup] User initiated device reset — wiping local data")
                        observerBlocked = false
                        loginErrorMessage = null
                        interactViewModel.resetState()

                        // OFF THE UI THREAD. Every actual does synchronous filesystem work —
                        // recursive deletes across databases, logs and downloaded models — and
                        // this callback runs on Compose's main thread. On a populated install
                        // that freezes the reset screen for seconds and can trip an Android
                        // ANR before any feedback appears, which reads as the reset hanging
                        // rather than working.
                        coroutineScope.launch {
                            // STOP THE NODE BEFORE DELETING ITS LIVE FILES (Codex, PR #9).
                            // This used to run after the wipe. On Windows an open SQLite or
                            // log handle makes deletion fail outright; on Unix it succeeds
                            // and the still-running node RECREATES paths after the loop has
                            // declared success — so the reset either failed or restarted
                            // into residual state, and both looked like it had worked.
                            //
                            // Ask it where it lives while it is still up, too: the answer is
                            // authoritative and it is about to stop being available.
                            // What the stop found, so "still running" names the backend that is.
                            var stopResult: ai.ciris.mobile.shared.platform.AttachedStop? = null
                            val declaredHome = if (ai.ciris.mobile.shared.platform.isDesktop()) {
                                // THE LOCAL NODE'S HOME, EXPLICITLY. The button
                                // says "Reset this device"; asking the ACTIVE
                                // node where it lives asks a remote machine when
                                // the client is pointed at one, and hands that
                                // path to a LOCAL filesystem wipe — deleting from
                                // an unrelated local directory if it happens to
                                // exist here, and otherwise reporting success
                                // having cleared nothing (Codex, PR #18).
                                //
                                // A device-local operation asks the device-local
                                // node. That is also why no ownership guard is
                                // needed: the scope is fixed by what we query,
                                // not policed after the fact.
                                val h = runCatching {
                                    apiClient.getNodeHomePath(
                                        ai.ciris.mobile.shared.api.CIRISApiClient.LOCAL_NODE_URL
                                    )
                                }.getOrNull()
                                platformLog(TAG, "[INFO][onResetSetup] node declared home: ${h ?: "<none>"}")
                                runCatching { pythonRuntime.shutdown() }
                                    .onFailure { platformLog(TAG, "[WARN][onResetSetup] backend shutdown: ${it.message}") }
                                // AN ATTACHED LOCAL BACKEND IS ASKED TO STOP TOO.
                                // shutdown() above declines to kill a process this
                                // app did not start, which left the launcher's
                                // backend holding its files while they were
                                // deleted: on Windows `data\` could not be removed
                                // and Reset failed whenever a handle was open
                                // (CIRISAgent five-platform, ciris-server 0.5.249).
                                // Its own localhost-only stop lets it close them;
                                // Startup's retry then launches a backend from the
                                // wiped home. Loopback URLs only.
                                if (pythonRuntimeProtocol.backendOwnership ==
                                    ai.ciris.mobile.shared.models.capability.BackendOwnership.ATTACHED
                                ) {
                                    val stop = ai.ciris.mobile.shared.platform.stopAttachedBackend(
                                        urls = listOf(
                                            pythonRuntimeProtocol.serverUrl,
                                            ai.ciris.mobile.shared.api.CIRISApiClient.LOCAL_NODE_URL,
                                        ),
                                        requestStop = { apiClient.postLocalShutdown(it) },
                                        answering = { apiClient.answersAt(it) },
                                    )
                                    platformLog(TAG, "[INFO][onResetSetup] attached backend stop: $stop")
                                    stopResult = stop
                                }
                                h
                            } else {
                                null
                            }

                            // ATTACHED IS THE NORMAL CASE, NOT THE EXCEPTION (CIRISClient#61).
                            // 0.5.220 REFUSED to wipe when the backend was one this app did
                            // not launch, reasoning that a wipe under a live process the app
                            // cannot stop leaves the node serving stale state while the reset
                            // claims success (#55). Right about the harm, wrong about where
                            // "attached" happens: the agent's desktop_launcher starts the API
                            // and THEN spawns this JAR against it ("the desktop app connects
                            // to the running CIRIS API server"), so on every launcher-started
                            // desktop the client is attached, and 0.5.220's Reset refused on
                            // the whole product. CIRISAgent's five-platform gate has the same
                            // topology and caught it on its first run.
                            //
                            // So: wipe regardless of ownership — the wipe DOES change durable
                            // state (the next backend boot is a first run), which is what the
                            // dialog promises — and be honest about the one thing it cannot
                            // do. If the attached backend is still answering, say that it
                            // keeps its previous state until it restarts. #55's complaint was
                            // a reset that reported success and changed nothing; this changes
                            // what it can and names what it cannot.
                            val attachedLive: String? = run {
                                if (pythonRuntimeProtocol.backendOwnership !=
                                    ai.ciris.mobile.shared.models.capability.BackendOwnership.ATTACHED
                                ) return@run null
                                // The backends the stop left running (Codex, CIRISClient#316):
                                // probing only LOCAL_NODE_URL missed an agent on :8080 that
                                // kept answering while :4243 stopped.
                                val leftRunning = when (val r = stopResult) {
                                    is ai.ciris.mobile.shared.platform.AttachedStop.StillRunning -> r.urls
                                    is ai.ciris.mobile.shared.platform.AttachedStop.CannotAsk -> r.running + r.urls
                                    else -> emptyList()
                                }
                                leftRunning.firstOrNull { apiClient.answersAt(it) }?.let { live ->
                                    platformLog(TAG, "[INFO][onResetSetup] attached backend at $live is still answering — it keeps its state until restarted")
                                    return@run live
                                }
                                val url = ai.ciris.mobile.shared.api.CIRISApiClient.LOCAL_NODE_URL
                                val alive = runCatching { apiClient.getNodeHealth(url) }.isSuccess
                                platformLog(
                                    TAG,
                                    "[INFO][onResetSetup] attached backend at $url is " +
                                        if (alive) "still answering — it keeps its state until restarted" else "not answering — nothing to protect",
                                )
                                if (alive) url else null
                            }

                            val wiped = withContext(Dispatchers.Default) {
                                ai.ciris.mobile.shared.platform.wipeLocalData(
                                    declaredHome,
                                )
                            }
                            platformLog(TAG, "[INFO][onResetSetup] wipeLocalData -> $wiped")

                            if (wiped && attachedLive != null) {
                                // Desktop and iOS return to Startup below and the person
                                // reads this on Login; Android relaunches and it is a log
                                // line. Either way the record says what was reset and what
                                // was not.
                                platformLog(TAG, "[WARN][onResetSetup] local data erased; the CIRIS node at $attachedLive is still running with its previous state — restart it to finish")
                                loginErrorMessage =
                                    LocalizationHelper.getString("mobile.reset_still_running", mapOf("address" to attachedLive.toString()))
                            }

                            if (!wiped) {
                                // STAY ON LOGIN. This used to set the message and then
                                // navigate to Startup, so the promised failure was never
                                // read — and without a logout the retained credentials
                                // could restore the session, making a failed destructive
                                // action look like nothing happened at all. The user is
                                // told, on the screen that tells them, and the session is
                                // dropped so a half-wiped node cannot be signed back into.
                                loginErrorMessage =
                                    "Reset did not complete: local data could not be erased. " +
                                        "Reinstalling the app clears it."
                                settingsViewModel.logout {
                                    currentAccessToken = null
                                    platformLog(TAG, "[WARN][onResetSetup] wipe failed — logged out, staying on Login")
                                }
                                currentScreen = Screen.Login
                            } else {
                                settingsViewModel.logout {
                                    currentAccessToken = null
                                    // DESKTOP AND iOS DO NOT EXIT. They return to Startup,
                                    // whose retry() calls startServer(): it re-attaches to a
                                    // backend that is still serving, or relaunches the one
                                    // this app had stopped above, now from a wiped home —
                                    // so the next screen is a genuine first run, which is
                                    // what the dialog promises. Android relaunches itself
                                    // through AppRestarter and lands in the same place.
                                    //
                                    // iOS had to work this way from the start: restartApp()
                                    // there checked for `Documents/ciris/.server_ready`,
                                    // treated its absence as a dead runtime and fell back to
                                    // exit(0) — and the wipe had just deleted that directory,
                                    // so Reset ALWAYS killed the app (Codex, PR #9).
                                    //
                                    // Desktop's restartApp() is exitProcess(0) with a
                                    // "please restart manually" on stdout, and until 0.5.220
                                    // it never ran: the java.util.prefs throw (#56) skipped
                                    // this callback, so every desktop reset since 0.5.19x
                                    // left the app on Login — which is what CIRISAgent's
                                    // five-platform gate has asserted against all along
                                    // (its desktop check is "Login with btn_local_login, or
                                    // Setup"; it reads the screen 1 s after the confirm and
                                    // does not relaunch a desktop). Fixing #56 made the exit
                                    // real, and 0.5.221's Linux leg lost the race with it
                                    // (run 35199231784) while Windows won it. An app that
                                    // exits with "restart me" after a reset is worse for the
                                    // person than one that shows them the first-run screen,
                                    // and under the launcher (CIRISClient#61) it also throws
                                    // away the Login line that names the still-running node.
                                    if (ai.ciris.mobile.shared.platform.isIOS() ||
                                        ai.ciris.mobile.shared.platform.isDesktop()
                                    ) {
                                        platformLog(TAG, "[INFO][onResetSetup] returning to Startup rather than exiting")
                                        startupViewModel.retry()
                                        checkingFirstRun = false
                                        isFirstRun = true
                                        currentScreen = Screen.Startup
                                    } else {
                                        ai.ciris.mobile.shared.platform.AppRestarter.restartApp()
                                    }
                                }
                            }
                        }
                    },
                    connectionStatus = serverConnectionViewModel.connectionStatus.collectAsState().value,
                    isLoading = isLoginLoading,
                    statusMessage = loginStatusMessage,
                    errorMessage = loginErrorMessage,
                    ownerHint = ownerHint,
                    observerBlocked = observerBlocked,
                    newIdentityOutcome = signinState?.newIdentity,
                    // Start the local form EXPANDED only where there is no sign-in
                    // alternative. A null callback used to mean exactly that — but desktop
                    // now has the node's browser flow (#1028), and forcing the form there
                    // hides a Google button whose handler is already fully implemented.
                    // That is what shipped in 2.9.14. wasmJs and anything else passing
                    // null keeps the previous behaviour.
                    showLocalLoginForm = (
                        googleSignInCallback == null &&
                            !ai.ciris.mobile.shared.platform.isDesktop() &&
                            isFirstRun == false
                    ),
                    isFirstRun = isFirstRun ?: true,
                    // Grey the sign-in button when this build has no OAuth creds wired
                    // (probed above from the node's /v1/auth/oauth/providers).
                    googleOAuthAvailable = googleOAuthAvailable,
                    justCompletedSetup = justCompletedSetup,
                    setupNoticeKey = setupNoticeKey,
                    // FEDERATION-ID-FIRST ENTRY (CIRISAgent#887).
                    //
                    // The probe's result drives ONE offer: create an identity
                    // when the device has none. A "sign in as <key_id>" door
                    // was added here and removed again (CIRISClient#23) — it
                    // was offered on the strength of a key_id that, on a fresh
                    // install, is only the bootstrap keystore alias, and it
                    // could never do anything but refuse. The original note at
                    // this spot was right: the fedID is reached through the
                    // account session, never as a credential-less login.
                    federationIdentityKeyId = federationIdentityKeyId,
                    federationProbed = federationProbed,
                    onCreateFederationIdentity = {
                        // A CONFIGURED NODE IS NOT A FRESH ONE (Codex, PR #6).
                        //
                        // Screen.Setup is the FIRST-RUN wizard, and its completion
                        // path self-claims the node and reconfigures the runtime.
                        // Sending a returning owner of an already-configured node
                        // through it — because they happen to lack a fed-ID — runs
                        // a one-time claim against a node that is already claimed.
                        // Screen.AddFederationId is the catch-up flow that exists
                        // for exactly this state, and the same routing already
                        // happens automatically at fed-id-catchup.
                        //
                        // It is session-authenticated, which is the right gate:
                        // minting an identity for an owner requires proving you
                        // are that owner, the same rule as entering as one.
                        loginErrorMessage = null
                        if (isFirstRun ?: true) {
                            platformLog(TAG, "[INFO][onCreateFederationIdentity] fresh node — first-run wizard")
                            currentScreen = Screen.Setup
                        } else {
                            platformLog(TAG, "[INFO][onCreateFederationIdentity] configured node — fed-ID catch-up")
                            addFederationIdReturnScreen = homeTarget()
                            currentScreen = Screen.AddFederationId
                        }
                    },
                )

                    // Non-blocking node-vs-client VERSION-MISMATCH banner. The node
                    // reports its version in /v1/health; when it differs materially
                    // from the app's build (CLIENT_VERSION) we warn but never block —
                    // overlaid at the top so it never disturbs the login layout.
                    if (ai.ciris.mobile.shared.models.isVersionMismatch(nodeVersion)) {
                        VersionMismatchBanner(
                            nodeVersion = nodeVersion ?: "",
                            clientVersion = ai.ciris.mobile.shared.models.CLIENT_VERSION,
                            modifier = Modifier.align(Alignment.TopCenter)
                        )
                    }
                }
            }

            Screen.Setup -> {
                // DO NOT COMPOSE THE WIZARD ON AN UNANSWERED PROBE.
                //
                // `SetupViewModel` is keyed on `setupHasAgent` and
                // `isFinalSetupStep` reads it, so the step list is FIXED at
                // composition. Composing while the probe is outstanding fixes
                // that shape on a default, and the shape is what decides whether
                // the AI step exists at all — the log in CIRISClient#21 shows
                // the wizard declaring JOIN_FEDERATION final 80 lines before the
                // gate resolved.
                //
                // It is a race, so it hits slow machines and not fast ones,
                // which is the worst way for it to reach a user: a finished
                // install with no LLM and a chat screen that answers nothing.
                //
                // Waiting is safe — the probe is bounded by the startup budget
                // and StartupScreen is what the user is already looking at.
                // The rule lives in composedScreen() so `/screen` reports this
                // hold as Startup, which is what is on screen (CIRISClient#149).
                if (composedScreen(currentScreen, brainPresent) is Screen.Startup) {
                    platformLog(TAG, "[INFO][Screen.Setup] holding — brainPresent not yet probed")
                    StartupScreen(viewModel = startupViewModel, afterSetup = startupAfterSetup)
                    return@unplaced
                }
                platformLog(TAG, "[DEBUG][Screen.Setup] Rendering setup screen (hasAgent=$setupHasAgent)")
                SetupScreen(
                    viewModel = setupViewModel,
                    apiClient = apiClient,
                    // The one-time ownership CLAIM PIN, from the node's FILE and
                    // nowhere else (CIRISClient#184: "the claim PIN is a file on
                    // disk, never the log"). The node writes claim_pin ~3 s after
                    // health answers, so COMPLETE can arrive first: a bounded poll
                    // of the file, then `null`, which the claim names
                    // (ClaimPinFile.PIN_FILE_ABSENT). No banner fallback — since
                    // ciris-server 0.5.227 no log carries the PIN, and a log tail
                    // outlives the boot that wrote it (CIRISClient#49: Android sent
                    // a previous boot's PIN after a reset). The NodeCode is fetched
                    // over HTTP in claimLocalNodeOwnership.
                    claimPinProvider = {
                        ai.ciris.mobile.shared.platform.ClaimPinFile.await {
                            pythonRuntimeProtocol.readLocalClaimPin()
                        }
                    },
                    // Step 1's provider sign-in: the platform's native control (Apple on iOS,
                    // Google on Android). Its token is HELD by the wizard and used at Apply;
                    // nothing reaches the node here. Desktop and web have no native control,
                    // and their browser flow writes to the node, so there step 1 is the form.
                    providerSignIn = googleSignInCallback?.let { cb ->
                        ai.ciris.mobile.shared.ui.screens.setup.nativeSignInProvider()?.let { provider ->
                            ai.ciris.mobile.shared.ui.screens.setup.ProviderSignIn(
                                provider = provider,
                                nativeApple = provider == "apple" && ai.ciris.mobile.shared.platform.hasNativeAppleSignInButton,
                            ) { done ->
                                cb.onGoogleSignInRequested(forceAccountChooser = true) { result ->
                                    when (result) {
                                        is NativeSignInResult.Success -> {
                                            platformLog(TAG, "[INFO][setup] provider sign-in held for Apply (provider=${result.provider})")
                                            pendingIdToken = result.idToken
                                            pendingUserId = result.userId
                                            pendingProvider = result.provider
                                            tokenManager.setCurrentProvider(result.provider)
                                            setupViewModel.holdProviderSignIn(
                                                result.provider, result.idToken, result.userId, result.email, result.displayName,
                                            )
                                            done(ai.ciris.mobile.shared.ui.screens.setup.ProviderSignInResult.Held)
                                        }
                                        is NativeSignInResult.Error -> done(
                                            ai.ciris.mobile.shared.ui.screens.setup.ProviderSignInResult.Failed(
                                                LocalizationHelper.getString("mobile.setup_you_signin_failed"),
                                            )
                                        )
                                        NativeSignInResult.Cancelled -> done(ai.ciris.mobile.shared.ui.screens.setup.ProviderSignInResult.Cancelled)
                                    }
                                }
                            }
                        }
                    },
                    onSetupComplete = { session ->
                        platformLog(TAG, "[INFO] first run applied (owner session: ${session?.source ?: "none"})")
                        // From here to the shell the pass is drawn as the wizard's last step carried on: the Setup
                        // arm's hold below (the probe is cleared next) and then Startup (StartupScreen `afterSetup`).
                        startupAfterSetup = true
                        // CIRISClient#408: this device joined an existing CIRIS ID and holds no owner
                        // session for it. Login says why in one sentence (the outcome's own), never
                        // "sign in with the same credentials": none were typed here.
                        setupNoticeKey = ai.ciris.mobile.shared.viewmodels.joinedWithoutSessionNotice(
                            setupViewModel.state.value.apply, session,
                        )
                        // THE HAND-OFF MOMENT (CIRISClient#43). A run-without-AI
                        // setup replaces the AGENT process with the node: :8080
                        // goes away and :4243 starts serving. The CLIENT is not
                        // restarted, so unless it re-reads the answer here it
                        // keeps polling the port it chose before the answer
                        // existed — 109 API inits at :8080 and "Restarting your
                        // node…" forever.
                        //
                        // AND THE GATE IS AN ANSWER *ABOUT A BACKEND* (CIRISClient#48).
                        // The paragraph above is the port; this is the verdict, and it
                        // went stale the same way. clientMode was derived against the
                        // AGENT on :8080 and nothing invalidated it when :4243 took
                        // over, so the re-probe's `Connection refused` — which is what
                        // an absent agent port SHOULD look like — hit the catch, the
                        // catch preserved the previous answer, and the post-login path
                        // waited 30 s for an agent that setup had just removed:
                        //
                        //   [WARN][gate] clientMode probe failed: Connection refused
                        //   Local login successful, waiting for agent (clientMode=AGENT)
                        //
                        // 0.5.214 stopped the probe BLOCKING startup and made that
                        // second line name the gate; it did not stop the gate being
                        // wrong. Discarding it here is what does: `checkingFirstRun`
                        // is reset below, so a probe re-runs either way — on a with-AI
                        // setup it succeeds and re-commits AGENT, and on run-without-AI
                        // it fails and correctly leaves the gate unset, which
                        // `shouldWaitForAgent` already reads as "do not wait".
                        //
                        // Cleared rather than latched to NODE: a transport error is not
                        // a verdict, and inventing one here is the mistake the
                        // three-state probe exists to avoid. "I no longer know" is the
                        // true statement, and it is the one that costs nothing.
                        clientMode = null
                        brainPresent = null
                        coroutineScope.launch {
                            val endpoint = syncBackendFromEnv(envFileUpdater, apiClient)
                            platformLog(TAG, "[INFO][BACKEND] after setup the backend is :${endpoint.port} — gate discarded, it described the previous backend")
                        }
                        coroutineScope.launch {
                            // THE SESSION APPLY RETURNED IS THE OWNER'S SIGN-IN (CIRISClient#384).
                            // It is kept here exactly as a sign-in keeps one (secure storage, the
                            // client, the method), so a new owner is not asked for the same
                            // credentials again. Before, this path threw the wizard's session away
                            // and signed in a second time with the password it still held, or
                            // exchanged the held provider token a second time. If the node's
                            // restart (a with-AI setup restarts the agent) did invalidate it, the
                            // launch check finds that and Login is the fallback, as before.
                            val held = setupViewModel.state.value.changes.signIn as? ai.ciris.mobile.shared.viewmodels.SignInChoice.Provider
                            try {
                                if (session != null) {
                                    withContext(Dispatchers.Default) {
                                        secureStorage.saveAccessToken(session.accessToken)
                                            .onSuccess { PlatformLogger.i(TAG, " Owner session saved to secure storage") }
                                            .onFailure { e -> PlatformLogger.w(TAG, " Failed to save owner session: ${e.message}") }
                                    }
                                    apiClient.setAccessToken(session.accessToken)
                                    onTokenUpdated?.invoke(session.accessToken)
                                    currentAccessToken = session.accessToken
                                    apiClient.logTokenState()
                                    settingsViewModel.recordSignIn(
                                        held?.let { ai.ciris.mobile.shared.models.SignInMethod.fromProvider(it.provider) }
                                            ?: ai.ciris.mobile.shared.models.SignInMethod.PASSWORD
                                    )
                                } else {
                                    PlatformLogger.w(TAG, " Apply finished with no owner session; the app opens on sign-in")
                                }
                                // Hosted AI is paid with the provider's ID token: hand it to billing.
                                val idToken = held?.idToken
                                if (held != null && !idToken.isNullOrBlank()) {
                                    adoptBillingIdToken(idToken, held.provider, envFileUpdater, tokenManager)
                                        .onSuccess { PlatformLogger.i(TAG, " Provider ID token written for billing") }
                                        .onFailure { e -> PlatformLogger.e(TAG, " Could not write the provider ID token for billing: ${e.message}") }
                                }
                                pendingIdToken = null
                                pendingUserId = null
                                if (session != null) {
                                    billingViewModel.loadBalance()
                                    adaptersViewModel.fetchAdapters()
                                }
                            } catch (e: Exception) {
                                PlatformLogger.e(TAG, " Keeping the owner session failed: ${e::class.simpleName}: ${e.message}")
                            }

                            // Reload the node switcher now that the local node is
                            // self-claimed + owned. Its owned-nodes projection ran at
                            // startup when the node was still UNCLAIMED (→ 0 nodes), so
                            // without this reload the just-claimed local node never
                            // appears in the list until an app restart.
                            try {
                                nodeSwitcherViewModel.reload()
                            } catch (e: Exception) {
                                PlatformLogger.w(TAG, "[setup] node-switcher reload after claim failed: ${e.message}")
                            }

                            // After setup completes, Python resumes and starts remaining 12 services
                            // Go back to StartupScreen to show the remaining services starting
                            // Reset the startup phase so it re-polls for services
                            startupViewModel.resetForResume()
                            checkingFirstRun = false  // Allow re-check after startup completes
                            // Hold a STABLE reconfiguring state while the runtime
                            // reloads and :4243 rebinds — no Setup↔Startup↔Interact↔Login cycle.
                            reconfiguring = true
                            currentScreen = Screen.Startup
                        }
                    },
                    // THE NODE ALREADY HAS AN OWNER (CIRISClient#184 item 3). No
                    // claim PIN exists to read, and the wizard's setup session is
                    // not the owner's. Leave first-run for the owner's sign-in:
                    // a CONFIGURED login (isFirstRun=false). For a legacy-owned
                    // node the fed-id-catchup effect then auto-presents Add
                    // Federation ID, which mints (POST /v1/self/identity) and
                    // re-roots (POST /v1/self/upgrade-owner) on the owner session.
                    onOwnerSignIn = {
                        val outcome = setupViewModel.state.value.apply.ownerSignIn
                        platformLog(TAG, "[INFO] Setup → owner sign-in ($outcome): the node already has an owner")
                        setupViewModel.resetState()
                        currentAccessToken = null
                        isFirstRun = false
                        fedIdCatchupPrompted = false
                        currentScreen = Screen.Login
                    },
                )
            }

            Screen.ServerConnection -> {
                PlatformLogger.d(TAG, "[Screen.ServerConnection] Rendering server connection screen")
                ServerConnectionScreen(
                    viewModel = serverConnectionViewModel,
                    // CSD-084: back returns to where a person can act. Without
                    // a session that is Login (the chip that opened this);
                    // with one it is home, which is Contacts on a node-only
                    // install, never the agent's Interact.
                    onBack = { currentScreen = if (currentAccessToken != null) homeTarget() else Screen.Login }
                )
            }

            Screen.AddFederationId -> {
                // Catch-up guided flow for an existing logged-in owner with NO
                // fed-ID: name → announce decision → confirm → upgrade-owner.
                PlatformLogger.d(TAG, "[Screen.AddFederationId] Rendering add-federation-id screen")
                AddFederationIdScreen(
                    viewModel = nodeSwitcherViewModel,
                    // Return to wherever we came from: Manage Nodes for the manual
                    // entry, Interact for the post-login catch-up auto-present.
                    onBack = { currentScreen = addFederationIdReturnScreen },
                    onDone = { currentScreen = addFederationIdReturnScreen },
                )
            }
            // ── 2.9.4 — CEG 0.6 layer hubs (Identities · Trust · Policies) ──
            Screen.LayerAgent -> ai.ciris.mobile.shared.ui.screens.commons.LayerHubScreen(
                scope = ai.ciris.mobile.shared.ui.nav.CohortScope.AGENT,
                hasAgent = clientMode?.isAgent ?: false,
                onIssueClick = { url -> uriHandler.openUri(url) },
            )
            is Screen.CircleTab -> {
                val sc = currentScreen as Screen.CircleTab
                val c = ai.ciris.mobile.shared.ui.nav.CohortScope.fromId(sc.circleId)
                val tb = ai.ciris.mobile.shared.ui.nav.Tab.entries.firstOrNull { it.id == sc.tabId }
                if (c != null && tb != null) {
                    ai.ciris.mobile.shared.ui.shell.TabPage(
                        circle = c, tab = tb, hasAgent = clientMode?.isAgent ?: false,
                        onOpen = { surf -> currentScreen = surfaceToScreen(surf) },
                    )
                }
            }
            is Screen.Instrument -> {
                val sc = currentScreen as Screen.Instrument
                val inst = ai.ciris.mobile.shared.ui.nav.CirclesNav.instruments.firstOrNull { it.id == sc.id }
                if (inst != null) {
                    ai.ciris.mobile.shared.ui.shell.InstrumentPage(
                        instrument = inst, hasAgent = clientMode?.isAgent ?: false,
                        onOpen = { surf -> currentScreen = surfaceToScreen(surf) },
                        badges = mapOf(ai.ciris.mobile.shared.ui.nav.NavSurface.IdentityManagement to rosterAwaiting),
                    )
                }
            }
            Screen.LayerLocalCommunity -> ai.ciris.mobile.shared.ui.screens.commons.LayerHubScreen(
                scope = ai.ciris.mobile.shared.ui.nav.CohortScope.LOCAL_COMMUNITY,
                hasAgent = clientMode?.isAgent ?: false,
                onOpenEnvironment = { currentScreen = Screen.EnvironmentInfo },
                onIssueClick = { url -> uriHandler.openUri(url) },
            )
            // Any other screen is another destination's (destinationOf).
            else -> {}
            }
            } // close unplacedScreens

            val mainScreenContent: @Composable (androidx.compose.ui.Modifier) -> Unit = { contentModifier ->
                // Wide: the call bar across the top. Phone: at the bottom, above the shell's navigation.
                val barOnTop = !ai.ciris.mobile.shared.ui.nav.LocalIsCompactWindow.current
                androidx.compose.foundation.layout.Column(modifier = contentModifier) {
                if (barOnTop) { callBar(); liveBar() }
                androidx.compose.foundation.layout.Box(modifier = androidx.compose.ui.Modifier.weight(1f).fillMaxWidth()) {
            // What is COMPOSED, reported from inside the content (CIRISClient#149).
            ReportComposedScreen(composedScreen(currentScreen, brainPresent))
            // The screen switch: the composable of the screen's destination (CSD-149 §2.7), or of none.
            when (destinationOf(currentScreen)) {
                ShellDestination.CHATS -> chatsScreens()
                ShellDestination.PEOPLE -> peopleScreens()
                ShellDestination.FILES -> filesScreens()
                ShellDestination.ME -> meScreens()
                ShellDestination.MORE -> moreScreens()
                null -> unplacedScreens()
            }
            // Setup's hold (CIRISClient#21) draws Startup and nothing over it. Its arm returned from this Box while
            // the switch was one `when`, so the ring's banner below is not composed during the hold.
            if (currentScreen == Screen.Setup && composedScreen(currentScreen, brainPresent) is Screen.Startup) return@Box
            // Over every screen, never a dialog: a ring must not stack a modal on a modal (plan 2.1).
            run {
                val ringContacts by contactsViewModel.contacts.collectAsState()
                ai.ciris.mobile.shared.ui.screens.IncomingCallBanner(
                    watcher = ringWatcher,
                    inCallRoom = activeCall?.room?.takeIf { activeCallState != null && ai.ciris.mobile.shared.calls.ActiveCalls.goesOn(activeCallState) },
                    nameOf = { person, room -> ai.ciris.mobile.shared.models.federation.ringCallerName(person, room, ringContacts) },
                    onAnswer = { ring ->
                        val pair = ringContacts.firstOrNull { it.chatCommunityId == ring.room }
                        val label = pair?.displayName()
                            ?: ring.byPerson?.let { p -> ringContacts.firstOrNull { it.keyId == p }?.displayName() }
                            ?: ""
                        // The banner said answering leaves the call this device is in.
                        if (activeCalls.needsConfirm(ring.room)) activeCalls.leave()
                        currentScreen = Screen.Call(
                            room = Screen.UserChat(
                                contactKeyId = pair?.keyId,
                                communityId = ring.room,
                                contactLabel = label,
                            ),
                            answer = if (ring.video) ai.ciris.mobile.shared.platform.CallKind.VIDEO
                            else ai.ciris.mobile.shared.platform.CallKind.VOICE,
                        )
                    },
                    modifier = Modifier.align(androidx.compose.ui.Alignment.TopCenter),
                )
            }
                } // close Box(the screen)
                if (!barOnTop) { liveBar(); callBar() }
                } // close Column(modifier = contentModifier)
            } // close mainScreenContent lambda

            // ─── The shell (locked spec, wave 1) ─────────────────────────────
            // Five circles, seven tabs, My things and Stop in the top bar. The
            // circle is state of its own; the tab is derived from the screen
            // (a card knows which tab it lives in). Pre-login screens have no
            // shell and fill the window.
            val hasAgentNow = clientMode?.isAgent ?: false
            val defaultCircle = if (hasAgentNow) ai.ciris.mobile.shared.ui.nav.CohortScope.AGENT
                else ai.ciris.mobile.shared.ui.nav.CohortScope.GLOBAL_COMMUNITIES
            var currentCircle by remember { mutableStateOf<ai.ciris.mobile.shared.ui.nav.CohortScope?>(null) }
            var showMyThings by remember { mutableStateOf(false) }
            var showStop by remember { mutableStateOf(false) }
            val stopOutcome by interactViewModel.stopOutcome.collectAsState()
            val circleNow = currentCircle ?: defaultCircle
            // A placed surface pulls the circle to one it is in (a deep route,
            // a back target); the current circle wins when it is there.
            LaunchedEffect(currentScreen) {
                val surf = screenToSurface(currentScreen)
                val sc = currentScreen
                when {
                    sc is Screen.CircleTab -> ai.ciris.mobile.shared.ui.nav.CohortScope.fromId(sc.circleId)?.let { currentCircle = it }
                    surf != null -> ai.ciris.mobile.shared.ui.nav.CirclesNav.circleFor(surf, circleNow)?.let { currentCircle = it }
                }
            }
            val tabNow: ai.ciris.mobile.shared.ui.nav.Tab? = when (val sc = currentScreen) {
                is Screen.CircleTab -> ai.ciris.mobile.shared.ui.nav.Tab.entries.firstOrNull { it.id == sc.tabId }
                else -> activeSurface?.let { ai.ciris.mobile.shared.ui.nav.CirclesNav.tabOf(it) }
            }
            // Publish where the shell stands to test automation (`/state`), so
            // a harness can see a circle hop LAND before it clicks the tab:
            // `onTab` below runs with the `circleNow` of the composition that
            // made it, and a tab clicked before the next frame opens the old
            // circle's tab (the 2026-09-29 matrix run, every desktop leg).
            if (!shellIsDestinations()) {
                LaunchedEffect(circleNow, tabNow) {
                    ai.ciris.mobile.shared.testing.TestAutomationState.circle = circleNow.id
                    ai.ciris.mobile.shared.testing.TestAutomationState.tab = tabNow?.id ?: ""
                }
            } else {
                // The destinations shell reads no circle (CSD-149 §2.10): `/state` says where it stands by destination,
                // with circle and tab empty, as nav_map.opening_destinations does (CIRISClient#543).
                val destinationNow = destinationOf(currentScreen)?.id ?: ""
                LaunchedEffect(destinationNow) {
                    ai.ciris.mobile.shared.testing.TestAutomationState.circle = ""
                    ai.ciris.mobile.shared.testing.TestAutomationState.tab = ""
                    ai.ciris.mobile.shared.testing.TestAutomationState.destination = destinationNow
                }
            }
            fun openTab(c: ai.ciris.mobile.shared.ui.nav.CohortScope, t: ai.ciris.mobile.shared.ui.nav.Tab) {
                val cards = ai.ciris.mobile.shared.ui.nav.CirclesNav.cards(c, t, hasAgentNow)
                currentCircle = c
                currentScreen = when {
                    // The same Files card lists a different cohort per circle:
                    // your own files in Just me, the picked household's in
                    // Family, community rooms elsewhere.
                    cards.size == 1 && cards[0] == ai.ciris.mobile.shared.ui.nav.NavSurface.Files ->
                        Screen.Files(
                            when (c) {
                                ai.ciris.mobile.shared.ui.nav.CohortScope.AGENT -> "self"
                                ai.ciris.mobile.shared.ui.nav.CohortScope.FAMILY -> "family"
                                else -> "community"
                            },
                        )
                    cards.size == 1 -> surfaceToScreen(cards[0])
                    else -> Screen.CircleTab(c.id, t.id)
                }
            }
            // Back inside the shell: a card opened from a multi-card tab returns
            // to that tab; an instrument surface returns to its instrument; the
            // legacy sub-screen map (network screens → the Everyone hub, etc.)
            // still applies first.
            val shellBack: Screen? = run {
                val legacy: Screen? = when (currentScreen) {
                    Screen.NetworkIdentity, Screen.NetworkTrustGraph, Screen.NetworkPeers,
                    Screen.NetworkInterfaces, Screen.NetworkPaths, Screen.NetworkAnnounces, Screen.NetworkQueue,
                    Screen.NetworkDiagnostics, Screen.NetworkContent -> Screen.LayerGlobalCommons
                    is Screen.NetworkPeerDetail -> Screen.NetworkPeers
                    is Screen.UserChat -> (currentScreen as Screen.UserChat).from ?: Screen.Contacts
                    is Screen.Call -> (currentScreen as Screen.Call).room
                    is Screen.RemoteNode -> Screen.MyDevices
                    // EnvironmentInfo and Constitutional USED to hang off a
                    // layer hub; the spine placed them in Decisions and Safety,
                    // and this map wins before the placement rule — so leaving
                    // them here sent the one back arrow to a tab the card is no
                    // longer in. Their placement answers it now.
                    Screen.GraphMemory -> Screen.Memory
                    Screen.SkillStudio -> Screen.Adapters
                    Screen.VizSettings -> Screen.Settings
                    Screen.ServerConnection, Screen.ClaimNode -> Screen.Interact
                    Screen.VerifyAgent -> Screen.ManageNodes
                    else -> null
                }
                if (legacy != null) return@run legacy
                if (shellIsDestinations()) return@run destinationsBack(currentScreen, hasAgentNow)
                val surf = activeSurface ?: return@run null
                val placement = ai.ciris.mobile.shared.ui.nav.CirclesNav.placementOf(surf)
                if (placement != null) {
                    val t = placement.tab
                    return@run if (ai.ciris.mobile.shared.ui.nav.CirclesNav.cards(circleNow, t, hasAgentNow).size > 1)
                        Screen.CircleTab(circleNow.id, t.id) else null
                }
                ai.ciris.mobile.shared.ui.nav.CirclesNav.instrumentOf(surf)?.let { Screen.Instrument(it.id) }
            }
            if (!showSidebar) {
                mainScreenContent(androidx.compose.ui.Modifier.fillMaxSize())
            } else if (shellIsDestinations()) {
                // ─── The destinations shell (CSD-149, CIRISClient#543): every app's shell (CIRISClient#547) ───
                // Five destinations, the stop in the top bar, today's screens placed by §2.7 (destinationOf). The
                // grid below is drawn only under the test-mode CIRIS_VARIANT_SHELL=circles, until phase 2 deletes it.
                ai.ciris.mobile.shared.ui.shell.DestinationsShell(
                    screen = currentScreen,
                    hasAgent = hasAgentNow,
                    // A chat's composer owns the bottom edge on a phone (CIRISClient#186; CSD-149 §6.3, 7).
                    hostsComposer = screenHostsComposer(currentScreen),
                    onBack = shellBack?.let { target -> { currentScreen = target } },
                    onDestination = { d -> currentScreen = firstPage(d) },
                    onStop = { interactViewModel.clearStopOutcome(); showStop = true },
                    onOpen = { target -> currentScreen = target },
                    // A group's page is named for its group (CSD-103 §1): the row on People that opened it said which.
                    openedName = groupPageName.takeIf { groupPage != null && (currentScreen == Screen.CommunityRoster || currentScreen == Screen.AffiliationsRoster) },
                    // CSD-146: the owner's stop, from the agent's conditions, with the owner's one-step resume.
                    notice = {
                        ai.ciris.mobile.shared.ui.shell.NoticePlace(
                            hasAgent = hasAgentNow,
                            read = { apiClient.getAgentConditions() },
                            resume = { agent -> apiClient.resumeOwnerStop(agent) },
                        )
                    },
                ) {
                    CompositionLocalProvider(
                        ai.ciris.mobile.shared.ui.nav.LocalInsideShell provides true,
                    ) {
                        mainScreenContent(androidx.compose.ui.Modifier.fillMaxSize())
                    }
                }
            } else {
                ai.ciris.mobile.shared.ui.shell.CirclesShell(
                    circle = circleNow,
                    tab = tabNow,
                    hasAgent = hasAgentNow,
                    // A chat's composer owns the bottom edge on a phone (CIRISClient#186).
                    hostsComposer = screenHostsComposer(currentScreen),
                    onBack = shellBack?.let { target -> { currentScreen = target } },
                    onCircle = { c ->
                        openTab(c, ai.ciris.mobile.shared.ui.nav.CirclesNav.landingTab(c) ?: tabNow ?: ai.ciris.mobile.shared.ui.nav.Tab.FILES)
                    },
                    onTab = { t -> openTab(circleNow, t) },
                    onMyThings = { showMyThings = true },
                    onStop = { interactViewModel.clearStopOutcome(); showStop = true },
                    // The card's name, shown once, by the shell. A tab shows
                    // its own list and needs no title; a card that IS its tab's
                    // only content (Contacts in People) is titled all the same,
                    // because the tab strip names the tab, not the card.
                    cardTitle = activeSurface?.let { ai.ciris.mobile.shared.ui.shell.surfaceLabel(it) },
                    // My things pages belong to no circle. Saying which one is
                    // merely selected underneath would put a governance line
                    // that reads "anyone can stop something" above this node's
                    // own attestations, which is not true of them.
                    instrument = (currentScreen as? Screen.Instrument)
                        ?.let { sc -> ai.ciris.mobile.shared.ui.nav.CirclesNav.instruments.firstOrNull { it.id == sc.id } }
                        ?: activeSurface?.let { ai.ciris.mobile.shared.ui.nav.CirclesNav.instrumentOf(it) },
                    rail = {
                        for (inst in ai.ciris.mobile.shared.ui.nav.CirclesNav.instruments(hasAgentNow)) {
                            ai.ciris.mobile.shared.ui.shell.InstrumentRow(
                                label = localizedString(inst.labelKey),
                                glyph = inst.glyph,
                                tag = inst.tag,
                                selected = (currentScreen as? Screen.Instrument)?.id == inst.id ||
                                    (activeSurface != null && ai.ciris.mobile.shared.ui.nav.CirclesNav.instrumentOf(activeSurface) == inst),
                                onClick = { currentScreen = Screen.Instrument(inst.id) },
                                badge = if (inst.id == "devices-keys") rosterAwaiting else 0,
                            )
                        }
                    },
                ) {
                    // INSIDE THE SHELL — said with the name that means it.
                    // Screens read this to draw no bar of their own: the shell
                    // carries the circle, the tabs, the card's name and the one
                    // back arrow, and `ScreenTopBar` keeps their actions.
                    // `LocalIsCompactWindow` is left alone here on purpose: it
                    // answers how wide the window is, and wave 1 forcing it true
                    // at every width told every screen the desktop was a phone.
                    CompositionLocalProvider(
                        ai.ciris.mobile.shared.ui.nav.LocalInsideShell provides true,
                    ) {
                        mainScreenContent(androidx.compose.ui.Modifier.fillMaxSize())
                    }
                }
            }

            // The Devices & keys badge (CSD-095) is as fresh as the last read:
            // opening My things asks again (it stands down during an answer).
            LaunchedEffect(showMyThings) { if (showMyThings) selfRosterViewModel.refresh() }
            if (showMyThings) {
                ai.ciris.mobile.shared.ui.shell.MyThingsSheet(
                    hasAgent = hasAgentNow,
                    version = "v" + ai.ciris.mobile.shared.models.CLIENT_VERSION,
                    brightness = brightnessPreference,
                    onBrightness = { settingsViewModel.setBrightnessPreference(it) },
                    onInstrument = { inst -> showMyThings = false; currentScreen = Screen.Instrument(inst.id) },
                    onDismiss = { showMyThings = false },
                    badges = mapOf("devices-keys" to rosterAwaiting),
                    // Every install mode can sign out from the avatar (CIRISClient#51).
                    onSignOut = { showMyThings = false; signOut.ask() },
                )
            }
            ai.ciris.mobile.shared.ui.shell.SignOutConfirm(signOut)

            // ─── The sign-in sheet (CIRISClient#386, #388) ──────────────────
            // Over the app only: Login and the wizard are sign-in surfaces of
            // their own. Offers the way this device signed in at first run.
            val sheetReason = signInSheetReason
            if (sheetReason != null && isSignedInSurface(currentScreen)) {
                val recordedMethod by settingsViewModel.signInMethod.collectAsState()
                val nativeProvider = when {
                    googleSignInCallback == null -> null
                    isIOS() -> ai.ciris.mobile.shared.models.SignInMethod.APPLE
                    ai.ciris.mobile.shared.platform.isAndroid() -> ai.ciris.mobile.shared.models.SignInMethod.GOOGLE
                    else -> null
                }
                // The person signed in by hand: hold the session, retire the
                // "sign in again" state, finish a pending lock turn-off, and
                // start what a sign-in starts. Closes the sheet.
                suspend fun signedIn(method: ai.ciris.mobile.shared.models.SignInMethod?) {
                    settingsViewModel.recordSignIn(method)
                    tokenManager.clearInteractiveLoginNeeded()
                    sessionRenewal.onFreshSession()
                    signInLock.onInteractiveSignIn()
                    handOffToInteract(interactViewModel, billingViewModel, adaptersViewModel)
                    signInSheetReason = null
                }
                ai.ciris.mobile.shared.ui.components.SignInSheet(
                    reason = sheetReason,
                    offer = ai.ciris.mobile.shared.auth.signInSheetOffer(recordedMethod, nativeProvider),
                    busy = signInSheetBusy,
                    status = signInSheetStatus,
                    error = signInSheetError,
                    onProvider = {
                        val cb = googleSignInCallback
                        if (cb != null && !signInSheetBusy) {
                            signInSheetBusy = true
                            signInSheetError = null
                            signInSheetStatus = LocalizationHelper.getString(
                                "mobile.status_signing_in", mapOf("provider" to getOAuthProviderName()),
                            )
                            cb.onGoogleSignInRequested(forceAccountChooser = false) { result ->
                                when (result) {
                                    is NativeSignInResult.Success -> coroutineScope.launch {
                                        try {
                                            val auth = apiClient.nativeAuth(result.idToken, result.userId, result.provider)
                                            if (providerSessionNotLinked(auth.user.role)) {
                                                signInSheetError = LocalizationHelper.getString(ai.ciris.mobile.shared.auth.SIGNIN_NOT_LINKED_KEY)
                                                return@launch
                                            }
                                            adoptSession(auth.access_token)
                                            // The same ID token is billing's credential (.env).
                                            envFileUpdater.updateEnvWithToken(result.idToken)
                                                .onFailure { e -> platformLog(TAG, "[ERROR][auth] could not write the billing token: ${e.message}") }
                                            // Already exchanged: tell TokenManager without a second exchange.
                                            tokenManager.handleNewToken(result.idToken, result.provider, exchange = false)
                                            signedIn(ai.ciris.mobile.shared.models.SignInMethod.fromProvider(result.provider))
                                            platformLog(TAG, "[INFO][auth] signed in again from the sheet (${result.provider})")
                                        } catch (e: Exception) {
                                            platformLog(TAG, "[ERROR][auth] sheet sign-in exchange failed: ${e::class.simpleName}: ${e.message}")
                                            signInSheetError = loginRefusalText(e)
                                                ?: if ((e.message ?: "").contains("auth_personal_install_observer_blocked"))
                                                    LocalizationHelper.getString("mobile.login_wrong_account_body_generic")
                                                else LocalizationHelper.getString("mobile.session_sheet_failed")
                                        } finally {
                                            signInSheetBusy = false
                                            signInSheetStatus = null
                                        }
                                    }
                                    is NativeSignInResult.Error -> {
                                        platformLog(TAG, "[WARN][auth] sheet sign-in failed: ${result.message}")
                                        signInSheetBusy = false
                                        signInSheetStatus = null
                                        signInSheetError = LocalizationHelper.getString("mobile.session_sheet_failed")
                                    }
                                    NativeSignInResult.Cancelled -> {
                                        signInSheetBusy = false
                                        signInSheetStatus = null
                                    }
                                }
                            }
                        }
                    },
                    onPassword = { username, password ->
                        if (!signInSheetBusy) {
                            signInSheetBusy = true
                            signInSheetError = null
                            signInSheetStatus = LocalizationHelper.getString("mobile.status_logging_in")
                            coroutineScope.launch {
                                try {
                                    val token = withContext(Dispatchers.Default) { apiClient.login(username, password).access_token }
                                    adoptSession(token)
                                    signedIn(ai.ciris.mobile.shared.models.SignInMethod.PASSWORD)
                                    platformLog(TAG, "[INFO][auth] signed in again from the sheet (password)")
                                } catch (e: Exception) {
                                    platformLog(TAG, "[ERROR][auth] sheet password sign-in failed: ${e::class.simpleName}: ${e.message}")
                                    signInSheetError = loginRefusalText(e)
                                        ?: LocalizationHelper.getString("mobile.login_error_invalid_credentials")
                                } finally {
                                    signInSheetBusy = false
                                    signInSheetStatus = null
                                }
                            }
                        }
                    },
                    onOpenLogin = {
                        signInSheetReason = null
                        signInLock.cancelTurnOff()
                        currentScreen = Screen.Login
                    },
                    onDismiss = {
                        // Not now: the session stays ended, and the banners on
                        // Interact and Billing keep the way back to this sheet.
                        if (sheetReason == ai.ciris.mobile.shared.auth.SignInSheetReason.CONFIRM_TURN_OFF) signInLock.cancelTurnOff()
                        signInSheetError = null
                        signInSheetReason = null
                    },
                )
            }
            if (showStop) {
                ai.ciris.mobile.shared.ui.shell.StopSheet(
                    hasAgent = hasAgentNow,
                    outcome = stopOutcome,
                    onConfirm = { interactViewModel.shutdown(emergency = true) },
                    onDismiss = { showStop = false; interactViewModel.clearStopOutcome() },
                )
            }
        } // close MaterialTheme
    } // CompositionLocalProvider
}

// ─── CSD-081: the two doors out of Login ─────────────────────────────────────
//
// Signing in ends by handing the person to another card: the wizard on a first
// run, or the signed-in session's cards otherwise. What those cards then fetch
// (history, credits, adapters, the identity probes the wizard runs) is theirs,
// not Login's, and each card's CSD cites it. `packaging/check_csd_routes.py`
// does not follow a `handOffTo<Screen>` call out of a screen's arm for that
// reason: it charges what the call reaches to Screen.<Screen> instead, so the
// name moves a route to its card and cannot hide one. CSD-081 §3 lists what
// Login itself calls.

/**
 * A screen inside the app, as opposed to the sign-in surfaces and their kin
 * (Startup, Login, the wizard, the mesh-upgrade notice, server connection) —
 * the same set the shell is drawn for. The sign-in sheet is only drawn over
 * these, and the five-minute lock only takes the person from these to Login.
 */
private fun isSignedInSurface(screen: Screen): Boolean =
    screen !is Screen.Startup && screen !is Screen.Login && screen !is Screen.MeshUpgraded &&
        screen !is Screen.Setup && screen !is Screen.ServerConnection

/**
 * Start the signed-in session: the chat poll Interact renders (history, the
 * reasoning stream, capacity, credits) and, for the native and password
 * sign-ins, the balance and adapter list its header shows. The desktop browser
 * hand-off has only ever started the poll, and passes null for the other two.
 */
private fun handOffToInteract(
    interact: InteractViewModel,
    billing: BillingViewModel?,
    adapters: AdaptersViewModel?,
) {
    billing?.loadBalance()
    adapters?.fetchAdapters()
    interact.startPolling()
}

/** Hand the sign-in's identity (or its absence) to the first-run wizard. */
private fun handOffToSetup(
    setup: SetupViewModel,
    isAuth: Boolean,
    idToken: String?,
    email: String?,
    userId: String?,
    provider: String = "google",
) {
    setup.setGoogleAuthState(
        isAuth = isAuth,
        idToken = idToken,
        email = email,
        userId = userId,
        provider = provider,
    )
}

/**
 * Check if setup is required via the BRAIN's `/v1/setup/status`.
 * Uses the API client for platform-independent HTTP handling.
 *
 * `/v1/setup` is split across the two services (FSD §2): `status` + `complete`
 * are the brain's, `root` / `owned-nodes` / `claim-remote` are the node's. So the
 * primary probe goes to [apiBaseUrl] and every degrade path — which asks the node
 * whether it is reachable and owned — goes to [nodeBaseUrl].
 *
 * @param apiBaseUrl base URL of the Python brain (serves /v1/setup/status)
 * @param nodeBaseUrl base URL of the ciris-server node (serves /v1/setup/owned-nodes)
 * @param maxRetries Maximum number of retries on connection error (0 = no retries, just fail)
 * @param onStatusUpdate Optional callback to update status message during retries
 * @return true if setup is required, false if not, null if server unreachable after retries
 */
private suspend fun checkFirstRunStatus(
    apiBaseUrl: String,
    nodeBaseUrl: String,
    maxRetries: Int = 0,
    onStatusUpdate: ((String) -> Unit)? = null
): Boolean? {
    // THE NODE PROBE MUST GO TO THE NODE.
    //
    // On desktop `Main.kt` resolves BOTH apiBaseUrl and nodeBaseUrl from
    // `CIRIS_NODE_URL ?: CIRIS_API_URL ?: :4243`, and the launcher sets
    // CIRIS_API_URL to the AGENT's :8080. So on a run-without-AI install the
    // parameter named `nodeBaseUrl` is the agent port, and every "is the node
    // up?" question in this function was asked of a process that had already
    // handed off — 61 probes of :8080 and not one of :4243, then "Backend
    // unreachable" while the reviver logged a healthy node (CIRISClient#48).
    //
    // ActiveBackend knows which backend is serving and LOCAL_NODE_URL is the
    // resolved address #26 established as the single source of truth, so ask
    // those rather than a parameter that means different things per platform.
    val nodeUrl = if (ActiveBackend.endpoint == NODE_ONLY_ENDPOINT) {
        ActiveBackend.endpoint.baseUrl(LOOPBACK_HOST)
    } else {
        nodeBaseUrl
    }

    var attempts = 0
    while (attempts <= maxRetries) {
        try {
            // THE NODE DOES NOT SERVE /v1/setup/status (CIRISClient#48).
            //
            // After a run-without-AI hand-off the agent is gone and only the
            // node on :4243 answers, but this kept asking :8080 — 61 attempts
            // on every desktop — and then parked the app on "Backend
            // unreachable. Please restart the app." while the client's OWN
            // reviver was logging a healthy :4243 a few lines away.
            //
            // This is the third caller found still pinned to the agent base URL
            // after the switch moved (#43 was the node URL, #47 the service
            // roster). The question here is "is setup still required", and for
            // a node the answer is settled by its ANSWERING: the flag was
            // recorded, the hand-off happened, and a node that responds is a
            // configured one. Retries still apply, so a node mid-rebind is
            // waited for rather than declared unreachable.
            if (ActiveBackend.endpoint == NODE_ONLY_ENDPOINT) {
                if (isNodeReachable(nodeUrl)) {
                    // ANSWERING IS NOT OWNED. This branch used to return
                    // "setup complete" the moment the node answered, which is
                    // right after the run-without-AI hand-off (#48: that node
                    // was claimed before the agent left) and wrong for a node
                    // nobody has claimed yet: the Android leg of the
                    // five-platform gate (run 36600766576) met a fresh
                    // ciris-server, was told it was configured, rendered Login
                    // with isFirstRun=false, and "Local login" opened a
                    // password form for an owner that did not exist. Desktop
                    // never saw it only because its ActiveBackend was still
                    // the agent pin at this point, so it took the
                    // /v1/setup/status + probeNodeOwnership path below and got
                    // FRESH. Ask the node the same two questions here.
                    val ownership = probeNodeOwnership(nodeUrl)
                    if (ownership == NodeOwnership.FRESH) {
                        platformLog(
                            "checkFirstRunStatus",
                            "[INFO] backend is the node on :${ActiveBackend.endpoint.port} and it answers, " +
                                "but it has no owner (FRESH) — first run",
                        )
                        return true
                    }
                    platformLog(
                        "checkFirstRunStatus",
                        "[INFO] backend is the node on :${ActiveBackend.endpoint.port} and it answers, " +
                            "$ownership — setup complete",
                    )
                    return false
                }
                onStatusUpdate?.invoke(LocalizationHelper.getString("mobile.status_checking_setup"))
                attempts++
                if (attempts <= maxRetries) kotlinx.coroutines.delay(500)
                continue
            }

            platformLog("checkFirstRunStatus", "[INFO] Attempt ${attempts + 1}/${maxRetries + 1}: Checking setup status at $apiBaseUrl")
            val client = CIRISApiClient(apiBaseUrl)
            val setupStatus = client.getSetupStatus()
            platformLog("checkFirstRunStatus", "[INFO] Got setup status: setup_required=${setupStatus.data.setup_required}")

            // "IS THIS A FIRST RUN?" DEPENDS ON TWO STORES, AND THIS ASKED ONE.
            //
            // The brain answers from its own config; the NODE independently knows
            // whether it has ever been claimed. They can disagree, and when they do
            // the node is decisive — an owned node is CONFIGURED, whatever the
            // brain's .env says. Observed live (CIRISAgent#1061):
            //
            //     brain /v1/setup/status      setup_required=true    (.env was gone)
            //     node  /v1/setup/owned-nodes owner present          <- decisive
            //
            // The user got the first-run login, and a Google sign-in there was
            // CORRECTLY refused (auth.oauth.no_local_identity — the owner was a
            // local credential with no OAuth identity linked). Every layer behaved
            // as written; the node looked broken while being right every time. It
            // was reported as "OAuth is broken" and was neither first-run nor
            // broken OAuth.
            //
            // Note where the rule already lived: BOTH degrade branches below
            // consult nodeHasOwner() and explain why. The happy path — the one
            // that runs when nothing is wrong — was the only place it was missing.
            // Re-entering the wizard here would re-claim a node that already has
            // an owner, so this is a correctness fix, not just a UX one.
            // ...AND THE BRAIN MUST ALREADY HAVE ITS CONFIG. This is the half I
            // got wrong in 2.9.26 (CIRISAgent#1075).
            //
            // An owned node means DO NOT RE-CLAIM THE NODE. It does not mean the
            // brain is configured — they are two different stores, which is the
            // whole point of #1061, and I applied that lesson in one direction
            // only. Skipping the wizard on node-ownership alone left a brain with
            // no .env, and the brain's remaining 12 services start ONLY from
            // POST /v1/setup/complete -> runtime.resume_from_first_run():
            //
            //     Config: ~/ciris/.env — NOT FOUND (first run will create it)
            //     [FIRST-RUN] 10/10 minimal services started
            //     ...wizard skipped, user signed in...
            //     cognitiveState=SETUP forever, telemetry/audit/LLM bus absent,
            //     every /v1/system/*, /v1/audit/* and add-provider call 503.
            //
            // The agent could not even be given an LLM provider to escape with.
            //
            // So: node-ownership suppresses the CLAIM, never the setup. If the
            // brain has no config, the wizard runs.
            if (setupStatus.data.setup_required && nodeHasOwner(nodeUrl)) {
                // An OWNED node is not a first run, whether or not the brain is
                // configured. The two cases diverge AFTER this point:
                //
                //   owned + brain configured    -> sign in, full AGENT UI
                //   owned + brain unconfigured  -> ClientMode.NODE, node UI
                //
                // The second is a legitimate state, not a broken agent: the node
                // works and the cognitive half was never set up. Forcing the wizard
                // there (which is what I did in the first pass at this) shows setup
                // to someone who may only want a node.
                //
                // It is NOT a dead end. The brain still starts its 10 first-run
                // services, and Settings offers "set up the agent", which enters the
                // wizard directly. Deliberately NOT the existing rerun-setup path:
                // that deletes .env and restarts, and with no .env to delete it
                // restarts into this same state — a loop.
                //
                // Which of the two it is is the gate's question, not this one's
                // (brainUnconfiguredFrom, CIRISClient#605). A `brainHasConfig`
                // read from this status's `has_env_file` used to be logged here;
                // it was always true, since a v0.7.5 node sends no has_env_file.
                platformLog(
                    "checkFirstRunStatus",
                    "[INFO] node has an OWNER → NOT first-run. Sign in; whether the AI assistant is set up is the gate's to read.",
                )
                return false
            }
            return setupStatus.data.setup_required
        } catch (e: Exception) {
            // FAST-PATH degrade (ciris-server node client): a 404 / deserialize
            // failure from /v1/setup/status means the node simply does NOT serve the
            // agent setup-status endpoint (ciris-server has /v1/setup/root +
            // /v1/setup/claim-remote, not /v1/setup/status). That is NOT transient —
            // retrying 60× hangs "waiting for backend" ~30s. If the node's read API
            // answers, treat as fresh first-run IMMEDIATELY → straight to the wizard.
            val absent = e::class.simpleName?.contains("NoTransformation") == true ||
                e.message?.contains("404") == true ||
                e.message?.contains("/v1/setup/status") == true
            if (absent && isNodeReachable(nodeUrl)) {
                // OWNER-AWARE degrade: setup-status is unavailable, but a node
                // that already has an OWNER — claimed OR legacy-owned — is
                // CONFIGURED, not first-run. Only a genuinely FRESH node is
                // first-run. Without this, the post-setup runtime reload (during
                // which setup-status is briefly unreachable / the node-fold
                // rebinds 4243) degrades to first-run and the app loops the
                // wizard/login forever on an owned node.
                if (nodeHasOwner(nodeUrl)) {
                    platformLog("checkFirstRunStatus", "[INFO] setup-status absent but node has an OWNER → configured, NOT first-run")
                    return false
                }
                platformLog("checkFirstRunStatus", "[INFO] /v1/setup/status absent + node reachable + no owner → first-run (fast degrade)")
                return true
            }
            attempts++
            if (attempts <= maxRetries) {
                platformLog("checkFirstRunStatus", "[INFO] Connection error, retrying in 500ms... (${e::class.simpleName})")
                onStatusUpdate?.invoke(LocalizationHelper.getString("mobile.startup_waiting_backend", mapOf("attempt" to attempts.toString())))
                kotlinx.coroutines.delay(500)
            } else {
                platformLog("checkFirstRunStatus", "[ERROR] Failed to check setup status after ${maxRetries + 1} attempts: ${e::class.simpleName}: ${e.message}")
                // GRACEFUL DEGRADE (ciris-server node client): /v1/setup/status may be
                // unavailable or shaped differently on a node that is otherwise up.
                // If the node's read API answers (GET /v1/identity 2xx), treat this
                // as a fresh first-run so the app reaches the federation-ID wizard
                // instead of dead-ending on "Backend unreachable".
                if (isNodeReachable(nodeUrl)) {
                    // OWNER-AWARE (see the fast-degrade branch above): an owned
                    // node is configured, not first-run — don't loop the wizard
                    // just because setup-status is transiently unreachable.
                    if (nodeHasOwner(nodeUrl)) {
                        platformLog("checkFirstRunStatus", "[INFO] setup status unavailable but node has an OWNER → configured, NOT first-run")
                        return false
                    }
                    platformLog("checkFirstRunStatus", "[INFO] Node reachable but setup status unavailable + no owner - treating as first-run")
                    return true
                }
                return null
            }
        }
    }
    return null
}

/**
 * Lightweight node-up probe for the local ciris-server read API.
 * GET /v1/identity returning any 2xx means the node is serving.
 */
/**
 * Is the node ANSWERING — a liveness question, asked of a liveness endpoint.
 *
 * THIS USED TO ASK `/v1/identity` (CIRISClient#52). That is the node's identity
 * AGGREGATE, assembled at compose time and dependent on node state; using it to
 * mean "is the node back?" conflates liveness with readiness, which is the same
 * mistake as probing the agent's port to ask about the node.
 *
 * It trapped the post-setup reconfigure hold on macOS. From the 2026-09-09
 * nightly, on one continuous loop: ONE entry into the hold, 18 status
 * re-asserts (~180 polls over three minutes), ZERO routes, and the loop never
 * even reached its 240-poll timeout — while the backend supervisor, polling
 * `/health` on the SAME node, logged "Server already running and healthy at
 * http://127.0.0.1:4243" twice in the same window. Two probes, one node,
 * opposite answers.
 *
 * `/health` is the endpoint for this: it serves a CONSTANT "ok" and is refused
 * until the node is serving (CIRISServer#548), so a 200 means serving with no
 * intermediate state to miss — which is exactly what a hold waiting for a
 * restart needs to hear. `/v1/identity` can be slow or unhappy on a node that
 * has just restarted and is perfectly alive.
 *
 * The path comes from the ACTIVE endpoint rather than a literal, so a node on a
 * custom port and an agent build both ask their own question.
 */
private suspend fun isNodeReachable(nodeBaseUrl: String): Boolean {
    val base = nodeBaseUrl.trimEnd('/')
    val healthPath = ai.ciris.mobile.shared.platform.ActiveBackend.endpoint.healthPath
    return try {
        CIRISApiClient(base).isEndpointAnswering("$base$healthPath")
    } catch (_: Exception) {
        false
    }
}

/**
 * Which of the [NodeOwnership] states is the local node in?
 *
 * Reads the two NODE-side signals (FSD §5) and never `/v1/auth/owner-hint`:
 *
 * 1. `GET /v1/setup/owned-nodes` → the CEG owner-binding projection, the same
 *    predicate `require_owner_bound` consults at every owner-gated operation.
 * 2. `GET /v1/setup/status` → the NODE's own first-run predicate (does an active
 *    ROOT WaCert exist), which separates a LEGACY_OWNED node from a FRESH one.
 *
 * Best-effort: a failed owner-binding probe reads as "no binding" and a failed
 * WaCert probe reads as "unknown", which together degrade to [NodeOwnership.FRESH]
 * — the pre-2.9.14 assumption.
 */
private suspend fun probeNodeOwnership(nodeBaseUrl: String): NodeOwnership {
    val client = CIRISApiClient(nodeBaseUrl)
    val ownerBinding = try {
        client.getOwnedNodes(nodeBaseUrl).owner
    } catch (e: Exception) {
        platformLog("probeNodeOwnership", "[DEBUG] owned-nodes probe failed: ${e.message?.take(80)}")
        null
    }
    // Short-circuit: an owner-binding is decisive, no second probe needed.
    if (!ownerBinding.isNullOrBlank()) return NodeOwnership.CLAIMED
    val nodeSetupRequired = try {
        client.getSetupStatus().data.setup_required
    } catch (e: Exception) {
        platformLog("probeNodeOwnership", "[DEBUG] node setup-status probe failed: ${e.message?.take(80)}")
        null
    }
    val state = nodeOwnershipFrom(ownerBinding, nodeSetupRequired)
    platformLog(
        "probeNodeOwnership",
        "[INFO] $state (owner_binding=${ownerBinding ?: "<none>"}, node_setup_required=$nodeSetupRequired)",
    )
    return state
}

/**
 * Does the local node already have an OWNER — in EITHER form? A claimed node and a
 * legacy-owned node are both CONFIGURED (not first-run) even when the brain's
 * /v1/setup/status is transiently unavailable, e.g. during the post-setup runtime
 * reload while the node-fold rebinds 4243.
 */
private suspend fun nodeHasOwner(nodeBaseUrl: String): Boolean =
    probeNodeOwnership(nodeBaseUrl).isOwned

/**
 * Category-based navigation for the top bar.
 * Categories:
 * - Adapters & Tools: Adapters, Tools
 * - Config & Credits: Settings, Config, Buy Credits
 * - Data & Privacy: Memory, Sessions, Consent, Audit Trail
 * - Governance: Human Deferrals
 * - Advanced: Telemetry, Services, Logs, System, Runtime, Users, Tickets, Scheduler
 */
private enum class NavCategory {
    NONE, ADAPTERS, CONFIG, DATA, GOVERNANCE, ADVANCED
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CIRISTopBar(
    onSettingsClick: () -> Unit,
    onLLMSettingsClick: () -> Unit = {},
    onBillingClick: () -> Unit = {},
    onTelemetryClick: () -> Unit = {},
    onSessionsClick: () -> Unit = {},
    onAdaptersClick: () -> Unit = {},
    onWiseAuthorityClick: () -> Unit = {},
    onServicesClick: () -> Unit = {},
    onAuditClick: () -> Unit = {},
    onLogsClick: () -> Unit = {},
    onMemoryClick: () -> Unit = {},
    onConfigClick: () -> Unit = {},
    onConsentClick: () -> Unit = {},
    onDataManagementClick: () -> Unit = {},
    onSystemClick: () -> Unit = {},
    onRuntimeClick: () -> Unit = {},
    onUsersClick: () -> Unit = {},
    onTicketsClick: () -> Unit = {},
    onSchedulerClick: () -> Unit = {},
    onToolsClick: () -> Unit = {},
    onEnvironmentInfoClick: () -> Unit = {},
    onHelpClick: () -> Unit = {},
    onLogoutClick: () -> Unit = {},
    darkMode: Boolean = false,
    // Theme picker
    colorTheme: ColorTheme = ColorTheme.DEFAULT,
    brightnessPreference: BrightnessPreference = BrightnessPreference.SYSTEM,
    onColorThemeChange: (ColorTheme) -> Unit = {},
    onBrightnessChange: (BrightnessPreference) -> Unit = {}
) {
    var activeCategory by remember { mutableStateOf(NavCategory.NONE) }
    var showThemePicker by remember { mutableStateOf(false) }

    // Theme picker dialog
    if (showThemePicker) {
        ThemePickerDialog(
            currentTheme = colorTheme,
            currentBrightness = brightnessPreference,
            onThemeSelected = onColorThemeChange,
            onBrightnessSelected = onBrightnessChange,
            onDismiss = { showThemePicker = false }
        )
    }

    // Dark mode colors for live background
    val containerColor = if (darkMode) Color(0xFF0D1117) else MaterialTheme.colorScheme.primaryContainer
    val contentColor = if (darkMode) Color.White else MaterialTheme.colorScheme.onPrimaryContainer
    val accentColor = if (darkMode) Color(0xFF7DD3FC) else MaterialTheme.colorScheme.primary

    // Suppress the title-slot CIRIS signet on compact viewports — the global
    // 3-state overlay button at the top-left already shows the signet, and
    // rendering it again here produces the "stacked signets" Samsung bug
    // (one at top-left from CIRISApp's overlay, another in the TopAppBar
    // title slot here). On tablet/desktop where the overlay button isn't
    // shown, keep the title signet as the brand mark.
    val showTitleSignet = !ai.ciris.mobile.shared.ui.nav.LocalIsCompactWindow.current

    TopAppBar(
        title = {
            if (showTitleSignet) {
                // CIRIS Signet - geometric brand mark
                CIRISSignet(
                    modifier = Modifier.size(32.dp),
                    tintColor = if (darkMode) Color.White else MaterialTheme.colorScheme.primary
                )
            }
        },
        actions = {
            // Category 1: Adapters & Tools
            Box {
                IconButton(
                    onClick = { activeCategory = if (activeCategory == NavCategory.ADAPTERS) NavCategory.NONE else NavCategory.ADAPTERS },
                    modifier = Modifier.testableClickable("btn_adapters_menu") {
                        activeCategory = if (activeCategory == NavCategory.ADAPTERS) NavCategory.NONE else NavCategory.ADAPTERS
                    }
                ) {
                    Icon(
                        imageVector = CIRISIcons.build,
                        contentDescription = "Adapters & Tools",
                        tint = if (activeCategory == NavCategory.ADAPTERS) accentColor else contentColor
                    )
                }
                DropdownMenu(
                    expanded = activeCategory == NavCategory.ADAPTERS,
                    onDismissRequest = { activeCategory = NavCategory.NONE }
                ) {
                    Text(
                        text = localizedString("mobile.nav_adapters_tools"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                    DropdownMenuItem(
                        text = { Text(localizedString("mobile.nav_adapters")) },
                        onClick = { activeCategory = NavCategory.NONE; onAdaptersClick() },
                        leadingIcon = { Icon(CIRISIcons.build, null) },
                        modifier = Modifier.testableClickable("menu_adapters") { activeCategory = NavCategory.NONE; onAdaptersClick() }
                    )
                    DropdownMenuItem(
                        text = { Text(localizedString("mobile.nav_tools")) },
                        onClick = { activeCategory = NavCategory.NONE; onToolsClick() },
                        leadingIcon = { Icon(CIRISIcons.build, null) },
                        modifier = Modifier.testableClickable("menu_tools") { activeCategory = NavCategory.NONE; onToolsClick() }
                    )
                    DropdownMenuItem(
                        text = { Text("Environment Info") },
                        onClick = { activeCategory = NavCategory.NONE; onEnvironmentInfoClick() },
                        leadingIcon = { Icon(CIRISIcons.info, null) },
                        modifier = Modifier.testableClickable("menu_environment_info") { activeCategory = NavCategory.NONE; onEnvironmentInfoClick() }
                    )
                }
            }

            // Category 2: Config & Credits
            Box {
                IconButton(
                    onClick = { activeCategory = if (activeCategory == NavCategory.CONFIG) NavCategory.NONE else NavCategory.CONFIG },
                    modifier = Modifier.testableClickable("btn_config_menu") {
                        activeCategory = if (activeCategory == NavCategory.CONFIG) NavCategory.NONE else NavCategory.CONFIG
                    }
                ) {
                    Icon(
                        imageVector = CIRISIcons.settings,
                        contentDescription = "Config & Credits",
                        tint = if (activeCategory == NavCategory.CONFIG) accentColor else contentColor
                    )
                }
                DropdownMenu(
                    expanded = activeCategory == NavCategory.CONFIG,
                    onDismissRequest = { activeCategory = NavCategory.NONE }
                ) {
                    Text(
                        text = localizedString("mobile.nav_config_credits"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                    DropdownMenuItem(
                        text = { Text(localizedString("mobile.nav_app_theme")) },
                        onClick = { activeCategory = NavCategory.NONE; showThemePicker = true },
                        leadingIcon = {
                            // Show current theme color as icon
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .background(colorTheme.primary, CircleShape)
                            )
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(localizedString("mobile.nav_app_settings")) },
                        onClick = { activeCategory = NavCategory.NONE; onSettingsClick() },
                        leadingIcon = { Icon(CIRISIcons.settings, null) },
                        modifier = Modifier.testableClickable("menu_settings") { activeCategory = NavCategory.NONE; onSettingsClick() }
                    )
                    DropdownMenuItem(
                        text = { Text(localizedString("mobile.nav_llm_settings")) },
                        onClick = { activeCategory = NavCategory.NONE; onLLMSettingsClick() },
                        leadingIcon = { Icon(CIRISIcons.settings, null) },
                        modifier = Modifier.testableClickable("menu_llm_settings") { activeCategory = NavCategory.NONE; onLLMSettingsClick() }
                    )
                    DropdownMenuItem(
                        text = { Text(localizedString("mobile.nav_agent_config")) },
                        onClick = { activeCategory = NavCategory.NONE; onConfigClick() },
                        leadingIcon = { Icon(CIRISIcons.settings, null) },
                        modifier = Modifier.testableClickable("menu_config") { activeCategory = NavCategory.NONE; onConfigClick() }
                    )
                    DropdownMenuItem(
                        text = { Text(localizedString("mobile.nav_buy_credits")) },
                        onClick = { activeCategory = NavCategory.NONE; onBillingClick() },
                        leadingIcon = { Icon(CIRISIcons.star, null) },
                        modifier = Modifier.testableClickable("menu_billing") { activeCategory = NavCategory.NONE; onBillingClick() }
                    )
                    DropdownMenuItem(
                        text = { Text(localizedString("mobile.nav_help")) },
                        onClick = { activeCategory = NavCategory.NONE; onHelpClick() },
                        leadingIcon = { Icon(CIRISIcons.info, null) },
                        modifier = Modifier.testableClickable("menu_help") { activeCategory = NavCategory.NONE; onHelpClick() }
                    )
                }
            }

            // Category 3: Data & Privacy
            Box {
                IconButton(
                    onClick = { activeCategory = if (activeCategory == NavCategory.DATA) NavCategory.NONE else NavCategory.DATA },
                    modifier = Modifier.testableClickable("btn_data_menu") {
                        activeCategory = if (activeCategory == NavCategory.DATA) NavCategory.NONE else NavCategory.DATA
                    }
                ) {
                    Icon(
                        imageVector = CIRISIcons.info,
                        contentDescription = "Data & Privacy",
                        tint = if (activeCategory == NavCategory.DATA) accentColor else contentColor
                    )
                }
                DropdownMenu(
                    expanded = activeCategory == NavCategory.DATA,
                    onDismissRequest = { activeCategory = NavCategory.NONE }
                ) {
                    Text(
                        text = localizedString("mobile.nav_data_privacy"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                    DropdownMenuItem(
                        text = { Text(localizedString("mobile.nav_memory")) },
                        onClick = { activeCategory = NavCategory.NONE; onMemoryClick() },
                        leadingIcon = { Icon(CIRISIcons.star, null) },
                        modifier = Modifier.testableClickable("menu_memory") { activeCategory = NavCategory.NONE; onMemoryClick() }
                    )
                    DropdownMenuItem(
                        text = { Text(localizedString("mobile.nav_sessions")) },
                        onClick = { activeCategory = NavCategory.NONE; onSessionsClick() },
                        leadingIcon = { Icon(CIRISIcons.log, null) },
                        modifier = Modifier.testableClickable("menu_sessions") { activeCategory = NavCategory.NONE; onSessionsClick() }
                    )
                    DropdownMenuItem(
                        text = { Text(localizedString("mobile.nav_consent")) },
                        onClick = { activeCategory = NavCategory.NONE; onConsentClick() },
                        leadingIcon = { Icon(CIRISIcons.check, null) },
                        modifier = Modifier.testableClickable("menu_consent") { activeCategory = NavCategory.NONE; onConsentClick() }
                    )
                    DropdownMenuItem(
                        text = { Text(localizedString("mobile.nav_audit_trail")) },
                        onClick = { activeCategory = NavCategory.NONE; onAuditClick() },
                        leadingIcon = { Icon(CIRISIcons.log, null) },
                        modifier = Modifier.testableClickable("menu_audit") { activeCategory = NavCategory.NONE; onAuditClick() }
                    )
                    DropdownMenuItem(
                        text = { Text(localizedString("mobile.nav_data_management")) },
                        onClick = { activeCategory = NavCategory.NONE; onDataManagementClick() },
                        leadingIcon = { Icon(CIRISIcons.info, null) },
                        modifier = Modifier.testableClickable("menu_data_management") { activeCategory = NavCategory.NONE; onDataManagementClick() }
                    )
                }
            }

            // Category 4: Account & Governance (person icon with users, deferrals, logout)
            Box {
                IconButton(
                    onClick = { activeCategory = if (activeCategory == NavCategory.GOVERNANCE) NavCategory.NONE else NavCategory.GOVERNANCE },
                    modifier = Modifier.testableClickable("btn_governance_menu") {
                        activeCategory = if (activeCategory == NavCategory.GOVERNANCE) NavCategory.NONE else NavCategory.GOVERNANCE
                    }
                ) {
                    Icon(
                        imageVector = CIRISIcons.person,
                        contentDescription = "Account",
                        tint = if (activeCategory == NavCategory.GOVERNANCE) accentColor else contentColor
                    )
                }
                DropdownMenu(
                    expanded = activeCategory == NavCategory.GOVERNANCE,
                    onDismissRequest = { activeCategory = NavCategory.NONE }
                ) {
                    Text(
                        text = localizedString("mobile.nav_governance"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                    DropdownMenuItem(
                        text = { Text(localizedString("mobile.nav_human_deferrals")) },
                        onClick = { activeCategory = NavCategory.NONE; onWiseAuthorityClick() },
                        leadingIcon = { Icon(CIRISIcons.person, null) },
                        modifier = Modifier.testableClickable("menu_wise_authority") { activeCategory = NavCategory.NONE; onWiseAuthorityClick() }
                    )
                    DropdownMenuItem(
                        text = { Text(localizedString("mobile.nav_users")) },
                        onClick = { activeCategory = NavCategory.NONE; onUsersClick() },
                        leadingIcon = { Icon(CIRISIcons.person, null) },
                        modifier = Modifier.testableClickable("menu_users") { activeCategory = NavCategory.NONE; onUsersClick() }
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    DropdownMenuItem(
                        text = { Text(localizedString("mobile.settings_logout")) },
                        onClick = { activeCategory = NavCategory.NONE; onLogoutClick() },
                        leadingIcon = { Icon(CIRISIcons.exit, null) },
                        modifier = Modifier.testableClickable("menu_logout") { activeCategory = NavCategory.NONE; onLogoutClick() }
                    )
                }
            }

            // Category 5: Advanced (overflow for power users)
            Box {
                IconButton(
                    onClick = { activeCategory = if (activeCategory == NavCategory.ADVANCED) NavCategory.NONE else NavCategory.ADVANCED },
                    modifier = Modifier.testableClickable("btn_menu") {
                        activeCategory = if (activeCategory == NavCategory.ADVANCED) NavCategory.NONE else NavCategory.ADVANCED
                    }
                ) {
                    Icon(
                        imageVector = CIRISIcons.moreVert,
                        contentDescription = "Advanced",
                        tint = if (activeCategory == NavCategory.ADVANCED) accentColor else contentColor
                    )
                }
                DropdownMenu(
                    expanded = activeCategory == NavCategory.ADVANCED,
                    onDismissRequest = { activeCategory = NavCategory.NONE }
                ) {
                    Text(
                        text = localizedString("mobile.nav_advanced"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                    DropdownMenuItem(
                        text = { Text(localizedString("mobile.nav_telemetry")) },
                        onClick = { activeCategory = NavCategory.NONE; onTelemetryClick() },
                        leadingIcon = { Icon(CIRISIcons.info, null) },
                        modifier = Modifier.testableClickable("menu_telemetry") { activeCategory = NavCategory.NONE; onTelemetryClick() }
                    )
                    DropdownMenuItem(
                        text = { Text(localizedString("mobile.nav_services")) },
                        onClick = { activeCategory = NavCategory.NONE; onServicesClick() },
                        leadingIcon = { Icon(CIRISIcons.build, null) },
                        modifier = Modifier.testableClickable("menu_services") { activeCategory = NavCategory.NONE; onServicesClick() }
                    )
                    DropdownMenuItem(
                        text = { Text(localizedString("mobile.nav_logs")) },
                        onClick = { activeCategory = NavCategory.NONE; onLogsClick() },
                        leadingIcon = { Icon(CIRISIcons.log, null) },
                        modifier = Modifier.testableClickable("menu_logs") { activeCategory = NavCategory.NONE; onLogsClick() }
                    )
                    DropdownMenuItem(
                        text = { Text(localizedString("mobile.nav_system")) },
                        onClick = { activeCategory = NavCategory.NONE; onSystemClick() },
                        leadingIcon = { Icon(CIRISIcons.info, null) },
                        modifier = Modifier.testableClickable("menu_system") { activeCategory = NavCategory.NONE; onSystemClick() }
                    )
                    DropdownMenuItem(
                        text = { Text(localizedString("mobile.nav_runtime")) },
                        onClick = { activeCategory = NavCategory.NONE; onRuntimeClick() },
                        leadingIcon = { Icon(CIRISIcons.play, null) },
                        modifier = Modifier.testableClickable("menu_runtime") { activeCategory = NavCategory.NONE; onRuntimeClick() }
                    )
                    DropdownMenuItem(
                        text = { Text(localizedString("mobile.nav_tickets")) },
                        onClick = { activeCategory = NavCategory.NONE; onTicketsClick() },
                        leadingIcon = { Icon(CIRISIcons.log, null) },
                        modifier = Modifier.testableClickable("menu_tickets") { activeCategory = NavCategory.NONE; onTicketsClick() }
                    )
                    DropdownMenuItem(
                        text = { Text(localizedString("mobile.nav_scheduler")) },
                        onClick = { activeCategory = NavCategory.NONE; onSchedulerClick() },
                        leadingIcon = { Icon(CIRISIcons.check, null) },
                        modifier = Modifier.testableClickable("menu_scheduler") { activeCategory = NavCategory.NONE; onSchedulerClick() }
                    )
                }
            }

        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = containerColor,
            titleContentColor = contentColor,
            actionIconContentColor = contentColor
        )
    )
}

/**
 * The default post-auth landing screen.
 *
 * - **Node (the attached node carries NO brain):** the app opens on
 *   CONTACTS. A node client's reason to exist is the people its owner can
 *   reach, so the landing surface is the conversation list — and when that list
 *   is empty, ContactsScreen lands with the "Add a Contact" card as the primary
 *   action rather than an empty panel, because an empty contacts list has
 *   exactly one useful next move. (This replaces the old ManageNodes landing:
 *   node administration is a thing the owner does occasionally, not the thing
 *   they opened the app for. It stays first-class in the Manage group.)
 * - **Agent (the attached node carries a brain):** the full client — the chat
 *   (AGENT_GROUP → NavSurface.Interact) is a first-class surfaced card, so the
 *   app opens on the reasoning-stream chat. Contacts stays reachable from the
 *   Manage group.
 *
 * **A FUNCTION OF THE PROBED MODE, not of the build** (CIRISServer#479). It
 * was `CIRISBuild.HAS_AGENT`, decided at compile time, which forced two
 * artifacts and meant a node that GAINED a brain kept the node landing until
 * someone reinstalled it. `hasAgent` is the probed `ClientMode`, so the same
 * installed client follows the node it is attached to.
 *
 * Defaults to the NODE landing while the probe is undetermined: opening on a
 * chat that cannot answer (no brain) is a worse first impression than opening
 * on contacts and revealing the chat a moment later.
 */
private fun homeScreen(hasAgent: Boolean): Screen =
    if (hasAgent) Screen.Interact else Screen.Contacts

/** Keeps the app's one API client in the store its view models are kept in, so a recreated screen gets the same one. */
internal class ApiClientHolder(val client: CIRISApiClient) : androidx.lifecycle.ViewModel()

/**
 * Navigation screens. `internal` (not private) only so ScreenToSurfaceTest can
 * pin [screenToSurface]; nothing outside this file navigates by it.
 */
internal sealed class Screen {
    /** A circle's tab: the list of cards that live there, or the honest empty. */
    data class CircleTab(val circleId: String, val tabId: String) : Screen()
    /** One of the five instruments under My things: its surfaces as rows. */
    data class Instrument(val id: String) : Screen()
    /**
     * The destinations shell's Me (CSD-149 §2.2, CIRISClient#543): its entries, or with [entry] the list of the cards
     * that entry holds. Drawn by the destinations shell; nothing on the old grid opens it.
     */
    data class MePage(val entry: String? = null) : Screen()
    /** The destinations shell's More: its six rows, or with [row] the list of the cards that row holds. */
    data class MorePage(val row: String? = null) : Screen()
    object Startup : Screen()
    object Login : Screen()
    object Setup : Screen()
    /**
     * Before the wizard on an install the node reset to a new mesh (CSD-088 §2.3):
     * says what the upgrade means, then goes on to [next], the first-run route.
     */
    data class MeshUpgraded(val next: Screen) : Screen()
    object Interact : Screen()
    object Settings : Screen()
    object Billing : Screen()
    object Telemetry : Screen()
    object Sessions : Screen()
    object Adapters : Screen()
    object WiseAuthority : Screen()
    object Services : Screen()
    object Audit : Screen()
    object Logs : Screen()
    object Transport : Screen()  // node transports + LoRa/RNode radio config
    object Memory : Screen()
    object GraphMemory : Screen()
    object Config : Screen()
    object Consent : Screen()
    object System : Screen()
    object Runtime : Screen()
    object Users : Screen()
    object Trust : Screen()
    object NetworkOps : Screen()   // Manage — CIRISEdge local op-view
    object NodeSelfStanding : Screen()   // CSD-045 — this node's own standing (tier S)
    object Storage : Screen()      // Manage — CIRISPersist graph/disk view
    object Tickets : Screen()
    object Scheduler : Screen()
    object Tools : Screen()
    object EnvironmentInfo : Screen()
    object SkillStudio : Screen()
    object DataManagement : Screen()
    object LLMSettings : Screen()
    object VizSettings : Screen()
    object Help : Screen()
    object ServerConnection : Screen()
    // Claim-Ownership: founder enters a node's NodeCode + claim PIN to become
    // its SYSTEM_ADMIN (connect → identity-pin → claim). Flow-only (no sidebar).
    object ClaimNode : Screen()
    object VerifyAgent : Screen()

    // Node management (CRUD over saved NodeProfiles) — first-class Manage-group
    // surface, promoted from the in-page node-switcher dropdown.
    object ManageNodes : Screen()
    // My devices (CSD-133): the owned nodes that run no agent, each with its release.
    object MyDevices : Screen()

    /** Another node the person owns, as a relayed snapshot (CSD-133). */
    data class RemoteNode(val keyId: String, val label: String?) : Screen()
    // Agents you own (CSD-132): the owned nodes that run an agent, with
    // rename, announce, verify and release.
    object OwnedAgents : Screen()
    // Add Federation ID (catch-up): an existing logged-in owner whose node has NO
    // fed-ID (legacy WA claim) adds one via the session-authed upgrade path
    // (mint → /v1/self/upgrade-owner). Flow-only (reached from Manage Nodes).
    object AddFederationId : Screen()
    // Consent management (consent:replication peering + user-data consent).
    object ManageConsent : Screen()
    // Contacts — the owner's consented peers (GET /v1/contacts) and the node
    // client's HOME surface; also used as a picker (over the wider peer store)
    // when delegating to an existing fed-ID.
    object Contacts : Screen()
    /** A circle's files. The cohort rides on the screen: the same card lists `self` in Just me and `community` elsewhere. */
    data class Files(val cohort: String = "self") : Screen()
    object Notes : Screen()

    /**
     * One two-member chat. Parameterised because the room is identified by the
     * DERIVED pair community id the contact card carries.
     *
     * The card's `chat_started` is deliberately NOT carried here: `POST /v1/chat`
     * is idempotent and returns before any write for a room that exists, so the
     * ViewModel always asks the node rather than acting on the client's guess.
     */
    data class UserChat(
        /** The other member of a PAIR room; null for a room of more than two, entered by id (CSD-091). */
        val contactKeyId: String?,
        val communityId: String,
        /** The other member's label, or the room's name. */
        val contactLabel: String,
        /** A room row's `member_count`; the transcript carries no roster. Null for a pair. */
        val memberCount: Int? = null,
        /**
         * Where the room was opened from — Contacts (the default) or a circle's
         * Chats tab. Back returns THERE, and that surface stays lit while the
         * room is open: a chat is a leaf of the surface it was opened from.
         */
        val from: Screen? = null,
    ) : Screen()

    /** A call in one room (CSD-134). Back returns to that room. */
    data class Call(
        val room: UserChat,
        /** Opened by answering a ring: join at once, as voice or video as the caller asked. */
        val answer: ai.ciris.mobile.shared.platform.CallKind? = null,
    ) : Screen()
    // Delegations (device-auth grants — authorize an agent to act on-behalf).
    object Delegations : Screen()
    // Identity Management (my self fed-ID + device roster / occurrences — add /
    // revoke a device; "log in as yourself on another device").
    object IdentityManagement : Screen()
    // Accord (HUMANITY_ACCORD — constitutional 2/3 kill-switch + holder roster).
    object Accord : Screen()
    object DutyConferral : Screen()
    // Trust root (card: Accord) — a detail of the Accord card, not a nav row.
    object TrustRoot : Screen()
    // Provision Accord Holder (mint a portable-2FA accord-holder identity).
    object ProvisionAccordHolder : Screen()
    // Accord Genesis Ceremony (stand up a new mesh's 2-of-3 human kill-switch).
    object AccordCeremony : Screen()

    // Holistic SAFETY surface (CIRISServer v0.4.6 /v1/safety/*) — moderation +
    // child-safety as first-class fabric primitives, built ahead of content.
    object Moderation : Screen()
    object ChildSafety : Screen()

    // 2.9.4 — new Epistemic Commons surfaces.
    // HealthReputation ships with a real card (CellVizState-backed).
    // The other six are Coming Soon placeholders pinned to their substrate issue.
    object HealthReputation : Screen()
    object Constitutional : Screen()

    // Network hub federation sub-screens — all ten live since T-E / T-E-D
    // (2.9.4→2.9.6). Reached via the 10-tile grid on NetworkScreen; not
    // sidebar-navigable.
    object NetworkIdentity : Screen()
    object NetworkTrustGraph : Screen()
    object NetworkPeers : Screen()
    object NetworkInterfaces : Screen()
    object NetworkPaths : Screen()
    object NetworkAnnounces : Screen()
    object NetworkQueue : Screen()
    object NetworkDiagnostics : Screen()
    object NetworkContent : Screen()

    /**
     * Parameterised peer-detail route (2.9.4 T-E-UI Batch A). The only
     * federation sub-screen that takes runtime state; rendered via the
     * existing `is Screen.NetworkPeerDetail` arm in the `when` dispatch.
     */
    data class NetworkPeerDetail(val keyId: String) : Screen()

    // 2.9.4 — 5 CEG 0.6 cohort-scope layer hubs (Identities · Trust · Policies).
    // Phase A: each renders LayerHubScreen with the appropriate CohortScope.
    // Phase B: LayerGlobalCommons absorbs the existing NetworkScreen federation
    // hub. Per CEG §02 grammar:137 and `CohortScope.kt` for the 7 → 5 fold.
    object LayerAgent : Screen()
    object LayerFamily : Screen()
    object LayerLocalCommunity : Screen()
    object LayerGlobalCommunities : Screen()
    object LayerAffiliations : Screen()
    // Communities and affiliations (CSD-102, CSD-103): who is in each room
    // (People) and the rooms you talk in (Chats), one per tier. The community
    // itself renders on LayerLocalCommunity / LayerGlobalCommunities.
    object CommunityRoster : Screen()
    object AffiliationsRoster : Screen()
    object CommunityChats : Screen()
    object AffiliationsChats : Screen()
    object LayerGlobalCommons : Screen()
    // CIRISServer #367 — the reverse-quorum plane the cohorts above are the
    // quorum OF. A Commons-group surface, not a settings one: nothing on it is
    // an owner privilege.
    object Commons : Screen()
    // Households (CSD-101): the roster, on Family › People. The household
    // itself is the Family hub (LayerFamily, CSD-100).
    object HouseholdMembers : Screen()
}

/**
 * Bidirectional bridge between the legacy [Screen] sealed class and the
 * 2.9.4 [NavSurface] taxonomy. The sidebar drives `onSurfaceSelected`;
 * we translate to a Screen and assign `currentScreen`. The active surface
 * is computed back from the Screen so the sidebar's highlight state stays
 * in sync.
 *
 * Pre-login screens (Startup / Login / Setup / ServerConnection) and the
 * Help utility have no NavSurface (they're [FLOW_ONLY_SURFACES]); the
 * function returns null and the sidebar is hidden by the shell.
 */

/**
 * A sign-in refusal in the reader's language, or null when [e] is not one the
 * node typed (CIRISClient#70). The node's `reason_id` is a bundle key
 * (`auth.login.ambiguous_name`, `auth.login.invalid_credentials`, …); when the
 * bundle lacks it, the node's own English is still better than our guess.
 */
private fun loginRefusalText(e: Throwable): String? {
    val refusal = e as? ai.ciris.mobile.shared.api.NodeRefusal ?: return null
    refusal.reasonId?.let { id ->
        val text = LocalizationHelper.getString(id)
        if (text != id && text.isNotBlank()) return text
    }
    return refusal.detail
}

/**
 * WHERE BACK GOES, FOR A CARD THAT THE TREE PLACES.
 *
 * The shell's arrow and the platform's back button must land in the same
 * place, and the only way to keep that true as cards move is to ask the tree
 * rather than to maintain a second list. A card under an instrument returns to
 * that instrument; a card in a tab returns to the tab when the tab is a list,
 * and to nothing when the tab shows it directly (there is no list to return
 * to). Null means "this screen is not placed" — the caller decides.
 *
 * The spine moved five cards, and every hand-written back target for them was
 * silently wrong until someone pressed the button: Memory fell through to the
 * landing screen instead of This node, Constitutional to the Rules hub it no
 * longer lives in.
 */
private fun placedBackTarget(screen: Screen, hasAgent: Boolean): Screen? {
    val surface = screenToSurface(screen) ?: return null
    ai.ciris.mobile.shared.ui.nav.CirclesNav.instrumentOf(surface)?.let {
        return Screen.Instrument(it.id)
    }
    val placement = ai.ciris.mobile.shared.ui.nav.CirclesNav.placementOf(surface) ?: return null
    val circle = placement.circles.first()
    val siblings = ai.ciris.mobile.shared.ui.nav.CirclesNav.cards(circle, placement.tab, hasAgent)
    return if (siblings.size > 1) Screen.CircleTab(circle.id, placement.tab.id) else null
}

/**
 * The screens whose composer owns the bottom edge: Interact and a user/pair
 * chat. On a phone the shell hides its circle bar for them (CIRISClient#186).
 * By screen, not by surface — a chat is a leaf of the surface it was opened
 * from (Contacts, a circle's Chats tab), and that surface is no chat.
 */
internal fun screenHostsComposer(s: Screen): Boolean = s == Screen.Interact || s is Screen.UserChat

internal fun screenToSurface(s: Screen):ai.ciris.mobile.shared.ui.nav.NavSurface? = when (s) {
    Screen.Interact -> ai.ciris.mobile.shared.ui.nav.NavSurface.Interact
    Screen.Sessions -> ai.ciris.mobile.shared.ui.nav.NavSurface.Sessions
    Screen.Tickets -> ai.ciris.mobile.shared.ui.nav.NavSurface.Tickets
    Screen.Scheduler -> ai.ciris.mobile.shared.ui.nav.NavSurface.Scheduler
    Screen.Services -> ai.ciris.mobile.shared.ui.nav.NavSurface.Services
    Screen.Tools -> ai.ciris.mobile.shared.ui.nav.NavSurface.Tools
    Screen.Telemetry -> ai.ciris.mobile.shared.ui.nav.NavSurface.Telemetry
    Screen.Logs -> ai.ciris.mobile.shared.ui.nav.NavSurface.Logs
    Screen.Transport -> ai.ciris.mobile.shared.ui.nav.NavSurface.Transport
    Screen.Memory -> ai.ciris.mobile.shared.ui.nav.NavSurface.Memory
    Screen.GraphMemory -> ai.ciris.mobile.shared.ui.nav.NavSurface.GraphMemory
    Screen.WiseAuthority -> ai.ciris.mobile.shared.ui.nav.NavSurface.WiseAuthority
    Screen.Settings -> ai.ciris.mobile.shared.ui.nav.NavSurface.AgentSettings
    Screen.LLMSettings -> ai.ciris.mobile.shared.ui.nav.NavSurface.LLMSettings
    Screen.System -> ai.ciris.mobile.shared.ui.nav.NavSurface.System
    Screen.Runtime -> ai.ciris.mobile.shared.ui.nav.NavSurface.Runtime
    Screen.Config -> ai.ciris.mobile.shared.ui.nav.NavSurface.Config
    Screen.SkillStudio -> ai.ciris.mobile.shared.ui.nav.NavSurface.Skills
    Screen.HealthReputation -> ai.ciris.mobile.shared.ui.nav.NavSurface.HealthReputation
    Screen.Users -> ai.ciris.mobile.shared.ui.nav.NavSurface.Users
    Screen.Adapters -> ai.ciris.mobile.shared.ui.nav.NavSurface.Adapters
    // Federation sub-screens highlight LayerGlobalCommons in the sidebar
    // (the home of the federation hub).
    Screen.NetworkIdentity,
    Screen.NetworkTrustGraph,
    Screen.NetworkPeers,
    Screen.NetworkInterfaces,
    Screen.NetworkPaths,
    Screen.NetworkAnnounces,
    Screen.NetworkQueue,
    Screen.NetworkDiagnostics,
    Screen.NetworkContent -> ai.ciris.mobile.shared.ui.nav.NavSurface.LayerGlobalCommons
    is Screen.NetworkPeerDetail -> ai.ciris.mobile.shared.ui.nav.NavSurface.LayerGlobalCommons
    Screen.DataManagement -> ai.ciris.mobile.shared.ui.nav.NavSurface.Data
    Screen.Audit -> ai.ciris.mobile.shared.ui.nav.NavSurface.Audit
    Screen.Consent -> ai.ciris.mobile.shared.ui.nav.NavSurface.Consent
    Screen.Trust -> ai.ciris.mobile.shared.ui.nav.NavSurface.Trust
    Screen.NetworkOps -> ai.ciris.mobile.shared.ui.nav.NavSurface.NetworkOps
    Screen.NodeSelfStanding -> ai.ciris.mobile.shared.ui.nav.NavSurface.NodeSelf // CSD-045
    Screen.ManageNodes -> ai.ciris.mobile.shared.ui.nav.NavSurface.Nodes
    Screen.ManageConsent -> ai.ciris.mobile.shared.ui.nav.NavSurface.ManageConsent
    Screen.Contacts -> ai.ciris.mobile.shared.ui.nav.NavSurface.Contacts
    is Screen.Files -> ai.ciris.mobile.shared.ui.nav.NavSurface.Files
    Screen.Notes -> ai.ciris.mobile.shared.ui.nav.NavSurface.Notes
    // A chat keeps the surface it was opened from lit — Contacts, or a circle's
    // Chats tab — it is a leaf of that surface, not a sidebar destination of
    // its own.
    is Screen.UserChat -> s.from?.let { screenToSurface(it) } ?: ai.ciris.mobile.shared.ui.nav.NavSurface.Contacts
    // A call is a leaf of its room, so the room's surface stays lit.
    is Screen.Call -> screenToSurface(s.room)
    Screen.Delegations -> ai.ciris.mobile.shared.ui.nav.NavSurface.Delegations
    Screen.IdentityManagement -> ai.ciris.mobile.shared.ui.nav.NavSurface.IdentityManagement
    Screen.MyDevices -> ai.ciris.mobile.shared.ui.nav.NavSurface.MyDevices
    is Screen.RemoteNode -> ai.ciris.mobile.shared.ui.nav.NavSurface.MyDevices
    Screen.OwnedAgents -> ai.ciris.mobile.shared.ui.nav.NavSurface.OwnedAgents
    Screen.Accord -> ai.ciris.mobile.shared.ui.nav.NavSurface.Accord
        Screen.DutyConferral -> ai.ciris.mobile.shared.ui.nav.NavSurface.Accord
        // Trust root (card: Accord): a detail of the Accord card keeps it lit.
        Screen.TrustRoot -> ai.ciris.mobile.shared.ui.nav.NavSurface.Accord
    Screen.ProvisionAccordHolder -> ai.ciris.mobile.shared.ui.nav.NavSurface.ProvisionAccordHolder
    Screen.AccordCeremony -> ai.ciris.mobile.shared.ui.nav.NavSurface.AccordCeremony
    Screen.Moderation -> ai.ciris.mobile.shared.ui.nav.NavSurface.Moderation
    Screen.ChildSafety -> ai.ciris.mobile.shared.ui.nav.NavSurface.ChildSafety
    Screen.Storage -> ai.ciris.mobile.shared.ui.nav.NavSurface.Storage
    Screen.Billing -> ai.ciris.mobile.shared.ui.nav.NavSurface.Billing
    Screen.EnvironmentInfo -> ai.ciris.mobile.shared.ui.nav.NavSurface.EnvironmentGraph
    Screen.Constitutional -> ai.ciris.mobile.shared.ui.nav.NavSurface.Constitutional
    Screen.VizSettings -> ai.ciris.mobile.shared.ui.nav.NavSurface.ClientInterface
    // CEG 0.6 layer hubs (2.9.4 Phase A)
    Screen.LayerAgent -> ai.ciris.mobile.shared.ui.nav.NavSurface.LayerAgent
    Screen.LayerFamily -> ai.ciris.mobile.shared.ui.nav.NavSurface.LayerFamily
    Screen.LayerLocalCommunity -> ai.ciris.mobile.shared.ui.nav.NavSurface.LayerLocalCommunity
    Screen.LayerGlobalCommunities -> ai.ciris.mobile.shared.ui.nav.NavSurface.LayerGlobalCommunities
    Screen.LayerAffiliations -> ai.ciris.mobile.shared.ui.nav.NavSurface.LayerAffiliations
    Screen.LayerGlobalCommons -> ai.ciris.mobile.shared.ui.nav.NavSurface.LayerGlobalCommons
    Screen.Commons -> ai.ciris.mobile.shared.ui.nav.NavSurface.Commons
    // Communities and affiliations (CSD-103)
    Screen.CommunityRoster -> ai.ciris.mobile.shared.ui.nav.NavSurface.CommunityRoster
    Screen.AffiliationsRoster -> ai.ciris.mobile.shared.ui.nav.NavSurface.AffiliationsRoster
    Screen.CommunityChats -> ai.ciris.mobile.shared.ui.nav.NavSurface.CommunityChats
    Screen.AffiliationsChats -> ai.ciris.mobile.shared.ui.nav.NavSurface.AffiliationsChats
    Screen.Help -> ai.ciris.mobile.shared.ui.nav.NavSurface.Help
    // Three kinds of screen with no nav row of their own, three answers — they
    // were one branch once and it sent five of them to Help (CSD-085 §2).
    // 1. Pre-shell: no sidebar (the same four `showSidebar` drops), so no surface.
    Screen.Startup, Screen.Login, Screen.Setup, Screen.ServerConnection -> null
    is Screen.MeshUpgraded -> null
    // 2. In-shell leaves of Nodes — both of ClaimNode's entries and
    //    VerifyAgent's entry and exit are Manage Nodes / the shell — keep the
    //    Nodes card lit, the convention UserChat -> Contacts states above.
    Screen.ClaimNode, Screen.VerifyAgent -> ai.ciris.mobile.shared.ui.nav.NavSurface.Nodes
    // 3. No single parent: AddFederationId returns to whoever called it and can
    //    be auto-pushed over the landing screen.
    Screen.AddFederationId -> null
    is Screen.CircleTab, is Screen.Instrument -> null
    is Screen.MePage, is Screen.MorePage -> null
    // Households (CSD-101)
    Screen.HouseholdMembers -> ai.ciris.mobile.shared.ui.nav.NavSurface.HouseholdMembers
}

internal fun surfaceToScreen(s: ai.ciris.mobile.shared.ui.nav.NavSurface): Screen = when (s) {
    ai.ciris.mobile.shared.ui.nav.NavSurface.Interact -> Screen.Interact
    ai.ciris.mobile.shared.ui.nav.NavSurface.Sessions -> Screen.Sessions
    ai.ciris.mobile.shared.ui.nav.NavSurface.Tickets -> Screen.Tickets
    ai.ciris.mobile.shared.ui.nav.NavSurface.Scheduler -> Screen.Scheduler
    ai.ciris.mobile.shared.ui.nav.NavSurface.Services -> Screen.Services
    ai.ciris.mobile.shared.ui.nav.NavSurface.Tools -> Screen.Tools
    ai.ciris.mobile.shared.ui.nav.NavSurface.Telemetry -> Screen.Telemetry
    ai.ciris.mobile.shared.ui.nav.NavSurface.Logs -> Screen.Logs
    ai.ciris.mobile.shared.ui.nav.NavSurface.Transport -> Screen.Transport
    ai.ciris.mobile.shared.ui.nav.NavSurface.Memory -> Screen.Memory
    ai.ciris.mobile.shared.ui.nav.NavSurface.GraphMemory -> Screen.GraphMemory
    ai.ciris.mobile.shared.ui.nav.NavSurface.WiseAuthority -> Screen.WiseAuthority
    ai.ciris.mobile.shared.ui.nav.NavSurface.AgentSettings -> Screen.Settings
    ai.ciris.mobile.shared.ui.nav.NavSurface.LLMSettings -> Screen.LLMSettings
    ai.ciris.mobile.shared.ui.nav.NavSurface.System -> Screen.System
    ai.ciris.mobile.shared.ui.nav.NavSurface.Runtime -> Screen.Runtime
    ai.ciris.mobile.shared.ui.nav.NavSurface.Config -> Screen.Config
    ai.ciris.mobile.shared.ui.nav.NavSurface.Skills -> Screen.SkillStudio
    ai.ciris.mobile.shared.ui.nav.NavSurface.HealthReputation -> Screen.HealthReputation
    ai.ciris.mobile.shared.ui.nav.NavSurface.Users -> Screen.Users
    ai.ciris.mobile.shared.ui.nav.NavSurface.Adapters -> Screen.Adapters
    ai.ciris.mobile.shared.ui.nav.NavSurface.Data -> Screen.DataManagement
    ai.ciris.mobile.shared.ui.nav.NavSurface.Audit -> Screen.Audit
    ai.ciris.mobile.shared.ui.nav.NavSurface.Consent -> Screen.Consent
    ai.ciris.mobile.shared.ui.nav.NavSurface.Trust -> Screen.Trust
    ai.ciris.mobile.shared.ui.nav.NavSurface.NetworkOps -> Screen.NetworkOps
    ai.ciris.mobile.shared.ui.nav.NavSurface.NodeSelf -> Screen.NodeSelfStanding // CSD-045
    ai.ciris.mobile.shared.ui.nav.NavSurface.Nodes -> Screen.ManageNodes
    ai.ciris.mobile.shared.ui.nav.NavSurface.MyDevices -> Screen.MyDevices
    ai.ciris.mobile.shared.ui.nav.NavSurface.OwnedAgents -> Screen.OwnedAgents
    ai.ciris.mobile.shared.ui.nav.NavSurface.ManageConsent -> Screen.ManageConsent
    ai.ciris.mobile.shared.ui.nav.NavSurface.Contacts -> Screen.Contacts
    ai.ciris.mobile.shared.ui.nav.NavSurface.Files -> Screen.Files()
    ai.ciris.mobile.shared.ui.nav.NavSurface.Notes -> Screen.Notes
    ai.ciris.mobile.shared.ui.nav.NavSurface.Delegations -> Screen.Delegations
    ai.ciris.mobile.shared.ui.nav.NavSurface.IdentityManagement -> Screen.IdentityManagement
    ai.ciris.mobile.shared.ui.nav.NavSurface.Accord -> Screen.Accord
    ai.ciris.mobile.shared.ui.nav.NavSurface.ProvisionAccordHolder -> Screen.ProvisionAccordHolder
    ai.ciris.mobile.shared.ui.nav.NavSurface.AccordCeremony -> Screen.AccordCeremony
    // Safety parent routes to its first child (Moderation); the two leaves map 1:1.
    ai.ciris.mobile.shared.ui.nav.NavSurface.Moderation -> Screen.Moderation
    ai.ciris.mobile.shared.ui.nav.NavSurface.ChildSafety -> Screen.ChildSafety
    ai.ciris.mobile.shared.ui.nav.NavSurface.Storage -> Screen.Storage
    ai.ciris.mobile.shared.ui.nav.NavSurface.Billing -> Screen.Billing
    ai.ciris.mobile.shared.ui.nav.NavSurface.EnvironmentGraph -> Screen.EnvironmentInfo
    ai.ciris.mobile.shared.ui.nav.NavSurface.Constitutional -> Screen.Constitutional
    ai.ciris.mobile.shared.ui.nav.NavSurface.ClientInterface -> Screen.VizSettings
    ai.ciris.mobile.shared.ui.nav.NavSurface.Help -> Screen.Help
    // CEG 0.6 layer hubs (2.9.4 Phase A)
    ai.ciris.mobile.shared.ui.nav.NavSurface.LayerAgent -> Screen.LayerAgent
    ai.ciris.mobile.shared.ui.nav.NavSurface.LayerFamily -> Screen.LayerFamily
    ai.ciris.mobile.shared.ui.nav.NavSurface.LayerLocalCommunity -> Screen.LayerLocalCommunity
    ai.ciris.mobile.shared.ui.nav.NavSurface.LayerGlobalCommunities -> Screen.LayerGlobalCommunities
    ai.ciris.mobile.shared.ui.nav.NavSurface.LayerAffiliations -> Screen.LayerAffiliations
    // Communities and affiliations (CSD-103)
    ai.ciris.mobile.shared.ui.nav.NavSurface.CommunityRoster -> Screen.CommunityRoster
    ai.ciris.mobile.shared.ui.nav.NavSurface.AffiliationsRoster -> Screen.AffiliationsRoster
    ai.ciris.mobile.shared.ui.nav.NavSurface.CommunityChats -> Screen.CommunityChats
    ai.ciris.mobile.shared.ui.nav.NavSurface.AffiliationsChats -> Screen.AffiliationsChats
    ai.ciris.mobile.shared.ui.nav.NavSurface.LayerGlobalCommons -> Screen.LayerGlobalCommons
    ai.ciris.mobile.shared.ui.nav.NavSurface.Commons -> Screen.Commons
    // Households (CSD-101)
    ai.ciris.mobile.shared.ui.nav.NavSurface.HouseholdMembers -> Screen.HouseholdMembers
}

/**
 * Theme picker dialog - accessible from top bar gear menu.
 */
@Composable
private fun ThemePickerDialog(
    currentTheme: ColorTheme,
    currentBrightness: BrightnessPreference,
    onThemeSelected: (ColorTheme) -> Unit,
    onBrightnessSelected: (BrightnessPreference) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(localizedString("mobile.nav_app_theme")) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Brightness selection
                Text(
                    text = localizedString("mobile.nav_brightness"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BrightnessPreference.entries.forEach { pref ->
                        FilterChip(
                            selected = currentBrightness == pref,
                            onClick = { onBrightnessSelected(pref) },
                            label = { Text(pref.displayName) }
                        )
                    }
                }

                // Color theme grid
                Text(
                    text = localizedString("mobile.nav_color_theme"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium
                )

                val themes = ColorTheme.entries.toList()
                val chunkedThemes = themes.chunked(4)

                chunkedThemes.forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        row.forEach { theme ->
                            ThemeColorChip(
                                theme = theme,
                                isSelected = currentTheme == theme,
                                onClick = { onThemeSelected(theme) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        // Fill remaining space
                        repeat(4 - row.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(localizedString("mobile.common_done"))
            }
        }
    )
}

/**
 * Compact theme color chip for the dialog.
 */
@Composable
private fun ThemeColorChip(
    theme: ColorTheme,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
               else MaterialTheme.colorScheme.surface,
        modifier = modifier
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) MaterialTheme.colorScheme.primary
                       else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                shape = RoundedCornerShape(8.dp)
            )
            .clickable { onClick() }
    ) {
        Column(
            modifier = Modifier.padding(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Color dots
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .background(theme.primary, CircleShape)
                )
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .background(theme.secondary, CircleShape)
                )
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .background(theme.tertiary, CircleShape)
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = theme.displayName,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1
            )
        }
    }
}

/**
 * Non-blocking node-vs-client VERSION-MISMATCH banner. The connected node reports
 * its version in /v1/health; when it differs materially from the app's build
 * ([ai.ciris.mobile.shared.models.CLIENT_VERSION]) we surface an "update
 * recommended" hint. Purely informational — it never blocks usage.
 */
@Composable
private fun VersionMismatchBanner(
    nodeVersion: String,
    clientVersion: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(8.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        shape = RoundedCornerShape(8.dp),
        tonalElevation = 2.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = localizedString("mobile.version_mismatch_banner", mapOf("server" to nodeVersion.toString(), "client" to clientVersion.toString())),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onTertiaryContainer
            )
        }
    }
}
