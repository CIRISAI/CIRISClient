package ai.ciris.mobile

import ai.ciris.mobile.billing.BillingManager
import ai.ciris.mobile.integrity.PlayIntegrityManager
import ai.ciris.mobile.integrity.PlayIntegrityResult
import ai.ciris.mobile.shared.CIRISApp
import ai.ciris.mobile.shared.DeviceAttestationCallback
import ai.ciris.mobile.shared.DeviceAttestationResult
import ai.ciris.mobile.shared.GoogleSignInCallback
import ai.ciris.mobile.shared.NativeSignInResult
import ai.ciris.mobile.shared.ProductInfo
import ai.ciris.mobile.shared.PurchaseLauncher
import ai.ciris.mobile.shared.PurchaseResultCallback
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.backend.BackendSupervisor
import ai.ciris.mobile.shared.backend.Ownership
import ai.ciris.mobile.shared.backend.ownershipOf
import androidx.lifecycle.lifecycleScope
import ai.ciris.mobile.shared.config.CIRISConfig
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.initDebugBundleExport
import ai.ciris.mobile.shared.platform.initLocalDataWipe
import ai.ciris.mobile.shared.platform.AppRestarter
import ai.ciris.mobile.shared.platform.PythonRuntime
import ai.ciris.mobile.shared.localization.LocalizationResourceLoader
import ai.ciris.mobile.shared.redeemed
import ai.ciris.mobile.shared.platform.initCellVizProbe
import ai.ciris.mobile.shared.platform.initLocalInferenceProbe
import ai.ciris.mobile.shared.platform.initUrlOpener
import ai.ciris.mobile.shared.diagnostics.NetworkDiagnosticsAndroid
import ai.ciris.mobile.shared.testing.AndroidTestAutomationServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * MainActivity for CIRIS Android (KMP version)
 *
 * Flow:
 * 1. Show minimal Python init splash
 * 2. Start Python runtime & CIRIS server
 * 3. Once server responds, show CIRISApp (which has its own StartupScreen with 22 lights)
 * 4. CIRISApp handles navigation to InteractScreen or SettingsScreen
 */
class MainActivity : ComponentActivity() {

    private val TAG = "MainActivity"
    private val RC_SIGN_IN = 9001

    // Google Sign-In
    private lateinit var googleSignInClient: GoogleSignInClient
    private var pendingGoogleSignInCallback: ((NativeSignInResult) -> Unit)? = null

    // Google Play Billing
    private lateinit var billingManager: BillingManager
    private var purchaseResultCallback: PurchaseResultCallback? = null

    // Google Play Integrity
    private lateinit var playIntegrityManager: PlayIntegrityManager
    private val integrityScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // API client for purchase verification (will be set when server is ready)
    private var apiClient: CIRISApiClient? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Enable edge-to-edge display (fixes Samsung nav bar cutoff).
        // The bars start with LIGHT icons because the first thing drawn is the navy launch window and the navy startup
        // screen; with no style the icons followed the system's day/night setting and were dark on navy. From the
        // first frame on, the app sets them from the ground it draws (shared platform/SystemBars.kt).
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )

        // Initialize AppRestarter for app restart functionality (used by Settings reset)
        AppRestarter.init(this, MainActivity::class.java)
        // Both need an application Context — the export to reach storage and the
        // clipboard, the wipe to reach SharedPreferences and the files dir.
        //
        // WITHOUT THESE THE FEATURES ARE INERT, not broken-looking: the export's
        // Download returns null and Copy returns false, and the wipe reports
        // failure and skips the logout/restart path, leaving a partially wiped
        // node running with credentials still present. Silent both times, which
        // is why the port that dropped them looked green (Codex, PR #9).
        initDebugBundleExport(this)
        initLocalDataWipe(this)

        // Initialize URL opener for browser links
        initUrlOpener(this)

        // Initialize local-inference capability probe (needs app context to
        // query ActivityManager for RAM size).
        initLocalInferenceProbe(this)

        // Initialize cell-viz capability probe (same pattern — needs app
        // context to read RAM / ABI before the Interact screen decides
        // which visualization to render).
        initCellVizProbe(this)

        // Initialize Python runtime (Chaquopy)
        if (!Python.isStarted()) {
            Log.i(TAG, "Initializing Python runtime...")
            Python.start(AndroidPlatform(this))
            Log.i(TAG, "Python runtime started")
        }

        // Initialize localization resource loader with app context
        LocalizationResourceLoader.init(applicationContext)
        Log.i(TAG, "Localization resource loader initialized")

        // Enable test mode for debug builds (TEST_MODE_ENABLED is set in build.gradle: true in `debug` only).
        // The library takes it on a debuggable build only: in release it is ignored, as every switch
        // outside the app is, and logcat says so (CIRISClient#473).
        AndroidTestAutomationServer.forceTestMode = BuildConfig.TEST_MODE_ENABLED
        // Start test automation server if test mode is enabled
        AndroidTestAutomationServer.startIfEnabled()
        // The A/B arm's UX variants, as `am start --es CIRIS_VARIANT_<NAME> <value>` extras (testing/gate/bringup.py).
        // Taken only in test mode; outside it every variant is "control".
        ai.ciris.mobile.shared.testing.UxVariants.load(
            intent?.extras?.let { b ->
                b.keySet().filter { it.startsWith(ai.ciris.mobile.shared.testing.UxVariants.PREFIX) }
                    .mapNotNull { k -> b.getString(k)?.let { k to it } }.toMap()
            } ?: emptyMap(),
            testMode = AndroidTestAutomationServer.isTestModeEnabled(),
        )

        // Initialize Google Sign-In
        initGoogleSignIn()

        // Initialize Google Play Billing
        initBilling()

        setContent {
            var pythonReady by remember { mutableStateOf(false) }
            var statusMessage by remember { mutableStateOf("Starting Python...") }
            var pythonError by remember { mutableStateOf<String?>(null) }

            LaunchedEffect(Unit) {
                // Start logcat reader for service status updates
                launch {
                    startLogcatReader()
                }

                // No node-log tail for the claim PIN: since ciris-server 0.5.227
                // the banner names the PIN FILE instead of printing the PIN, and
                // the PIN is read from that file at claim time (CIRISClient#184).

                // Run network diagnostics to debug CIRISVerify connectivity
                launch(Dispatchers.IO) {
                    try {
                        Log.i(TAG, "Running CIRIS network diagnostics...")
                        NetworkDiagnosticsAndroid.runAllDiagnostics()
                        Log.i(TAG, "Network diagnostics completed")
                    } catch (e: Exception) {
                        Log.e(TAG, "Network diagnostics failed: ${errorForLog(e)}")
                    }
                }

                // Start Python server
                launch {
                    statusMessage = "Loading CIRIS..."

                    // Show CIRISApp immediately - StartupScreen will handle animation
                    // The logcat reader is already running and tracking service count
                    Log.i(TAG, "Showing CIRISApp immediately for startup animation")
                    pythonReady = true

                    // A BACKEND ALREADY ANSWERING ON THE LOOPBACK IS THE ONE WE USE.
                    // Decided once, here and in the supervisor (whichever asks
                    // first); on a phone this is two refused connects and the
                    // service starts as before. See AndroidBackendController.
                    val attached = AndroidBackendController.attachIfAnswering()
                    if (attached != null) {
                        Log.i(TAG, "[backend] attached to $attached — the embedded runtime is not started")
                        // Nothing to mark: initialize() sets its own flag and
                        // startServer() polls checkHealth, which a node answers
                        // on the first try.
                        apiClient?.updateBaseUrl(attached)
                    } else if (!PythonRuntimeService.isRunning) {
                        Log.i(TAG, "Starting PythonRuntimeService...")
                        val serviceIntent = Intent(this@MainActivity, PythonRuntimeService::class.java)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            startForegroundService(serviceIntent)
                        } else {
                            startService(serviceIntent)
                        }
                    } else {
                        Log.i(TAG, "PythonRuntimeService already running")
                    }
                }
            }

            if (pythonReady) {
                // Show the full KMP app with native StartupScreen (22 lights)
                CIRISApp(
                    accessToken = "pending", // Will be set after auth
                    // NODE VENDOR DRIFT #17 (restored after the 2.9.28 re-vendor
                    // reverted apiBaseUrl to :8080 and dropped nodeBaseUrl). TWO
                    // parameters upstream, ONE service here (CIRISServer#430; same
                    // trap Main.kt documents for desktop). The agent build has a
                    // Python brain on :8080 and a node read API on :4243; this is
                    // the NODE client (CIRISBuild.HAS_AGENT == false), so there is
                    // no brain to address — the Chaquopy-launched ciris-server
                    // serves the whole surface on :4243. Pointing apiBaseUrl at the
                    // upstream :8080 default aims EVERY shared-client call at a
                    // dead port. Do not "fix" this back to 8080 — that port only
                    // exists in the CIRISAgent build.
                    apiBaseUrl = "http://127.0.0.1:4243",
                    nodeBaseUrl = "http://127.0.0.1:4243",
                    googleSignInCallback = googleSignInCallback,
                    purchaseLauncher = purchaseLauncher,
                    deviceAttestationCallback = deviceAttestationCallback,
                    onTokenUpdated = { token ->
                        // Update the billing API client with the new token
                        Log.i(TAG, "Token updated, setting on billing apiClient")
                        // The app tells it of this device's sessions alone, and this client asks this device: said here,
                        // because a client sends no session it doesn't know the device of (CSD-084).
                        apiClient?.let { it.setAccessToken(token, from = it.baseUrl) }
                    }
                )
            } else {
                // Minimal splash while Python starts
                PythonInitSplash(statusMessage)
            }
        }
    }

    /**
     * An intent for an Activity that is already on top (CIRISClient#459).
     *
     * The manifest declares this Activity `singleTop`, so an intent that used
     * to create a second copy arrives here and the screen stays as it is. What
     * reaches this Activity today:
     *
     * - the launcher icon (MAIN/LAUNCHER) and the foreground-service
     *   notification (`PythonRuntimeService.createNotification`) carry nothing;
     * - a notification (`ScheduledTaskNotifications`) carries `navigate_to`, which the library
     *   hears by itself, here and at the start (`NotificationTapsHost`, CIRISClient#676), and
     *   `task_id`; `OAuthCallbackActivity` carries `oauth_code` and `oauth_error`. Nothing in
     *   this app reads those three, here or in `onCreate`;
     * - `AppRestarter` clears the task and kills the process, so its intent
     *   reaches `onCreate` of a new process and never comes here.
     *
     * The launch intent is deliberately NOT replaced (`setIntent`): `onCreate`
     * reads the A/B variants from it (`CIRIS_VARIANT_*`), and an Activity
     * recreated later must read the ones it was launched with.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        Log.i(
            TAG,
            "onNewIntent: action=${intent.action} extras=${intent.extras?.keySet()?.sorted()} " +
                "(already on top: the screen stays where it is)",
        )
    }

    /**
     * Initialize Google Sign-In client
     */
    private fun initGoogleSignIn() {
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(CIRISConfig.GOOGLE_WEB_CLIENT_ID)
            .requestEmail()
            .requestProfile()
            .build()

        googleSignInClient = GoogleSignIn.getClient(this, gso)
        Log.i(TAG, "Google Sign-In initialized with client ID: ${CIRISConfig.GOOGLE_WEB_CLIENT_ID.take(20)}...")
    }

    /**
     * Initialize Google Play Billing
     */
    private fun initBilling() {
        Log.i(TAG, "Initializing Google Play Billing...")

        // Create API client for purchase verification
        // WHICH local node this is (CIRISClient#26). On Android the in-process
        // ciris-server answers on :8080, not the :4243 the constant used to
        // hardcode — so every federation call site named a port nothing here
        // listens on. Declared before the client exists.
        // ONE BASE, THE NODE (CIRISServer#1041; server 0.7.4): the node forwards the AI assistant's
        // routes, billing included. Nothing is sent to :8080.
        CIRISApiClient.setLocalNodeUrl("http://127.0.0.1:4243")
        apiClient = CIRISApiClient("http://127.0.0.1:4243")

        billingManager = BillingManager(
            context = this,
            onVerifyPurchase = { purchaseToken, productId, packageName ->
                // The redeem, through the AI assistant. What it came to is the page's to say (CSD-056).
                redeemed {
                    checkNotNull(apiClient) { "API client not initialized" }
                        .verifyGooglePlayPurchase(purchaseToken, productId, packageName)
                }
            }
        )

        // Set up purchase result callback
        billingManager.onPurchaseResult = { result ->
            Log.i(TAG, "Purchase result received: ${result::class.simpleName}")
            purchaseResultCallback?.onResult(result)
        }

        billingManager.initialize()
        Log.i(TAG, "Google Play Billing initialized")

        // Initialize Play Integrity (uses Python API, not Kotlin JNI)
        playIntegrityManager = PlayIntegrityManager(this, apiClient!!)
        Log.i(TAG, "Google Play Integrity initialized (via Python API)")
    }

    /**
     * DeviceAttestationCallback implementation for CIRISApp
     */
    private val deviceAttestationCallback = object : DeviceAttestationCallback {
        override fun onDeviceAttestationRequested(onResult: (DeviceAttestationResult) -> Unit) {
            Log.i(TAG, "Device attestation requested")
            integrityScope.launch {
                val result = playIntegrityManager.attestDevice()
                withContext(Dispatchers.Main) {
                    val attestationResult = when {
                        result.verified -> DeviceAttestationResult.Success(
                            verified = true,
                            verdict = result.verdict ?: "VERIFIED",
                            meetsStrongIntegrity = result.meetsStrongIntegrity,
                            meetsDeviceIntegrity = result.meetsDeviceIntegrity,
                            meetsBasicIntegrity = result.meetsBasicIntegrity
                        )
                        result.error != null -> DeviceAttestationResult.Error(result.error)
                        else -> DeviceAttestationResult.Error("Unknown error")
                    }
                    Log.i(TAG, "Device attestation result: verified=${result.verified}, verdict=${result.verdict}")
                    onResult(attestationResult)
                }
            }
        }
    }

    /**
     * PurchaseLauncher implementation for CIRISApp
     */
    private val purchaseLauncher = object : PurchaseLauncher {
        override fun launchPurchase(productId: String) {
            Log.i(TAG, "Launching purchase for product: $productId")
            billingManager.launchPurchaseFlowById(this@MainActivity, productId)
        }

        /** Play's last query failed: a word for the log, never for the page. */
        private var storeError: String? = null

        override fun loadProducts(onResult: (List<ProductInfo>) -> Unit) {
            billingManager.queryProducts { rows ->
                storeError = if (rows == null) "Google Play did not answer" else null
                onResult(
                    // A product without a one-time offer has no price to name, so it can't be offered.
                    rows.orEmpty().mapNotNull { row ->
                        row.oneTimePurchaseOfferDetails?.let { offer ->
                            ProductInfo(
                                id = row.productId,
                                displayName = row.name,
                                description = row.description,
                                displayPrice = offer.formattedPrice,
                                price = offer.priceAmountMicros / 1_000_000.0,
                            )
                        }
                    }.sortedBy { it.price }
                )
            }
        }

        override fun getErrorMessage(): String? = storeError

        override fun setOnPurchaseResult(callback: PurchaseResultCallback) {
            Log.i(TAG, "Setting purchase result callback")
            purchaseResultCallback = callback
        }
    }

    /**
     * GoogleSignInCallback implementation for CIRISApp
     */
    private val googleSignInCallback = object : GoogleSignInCallback {
        override fun onGoogleSignInRequested(
            forceAccountChooser: Boolean,
            onResult: (NativeSignInResult) -> Unit,
        ) {
            Log.i(TAG, "Google Sign-In requested from CIRISApp (interactive, forceAccountChooser=$forceAccountChooser)")
            pendingGoogleSignInCallback = onResult
            if (forceAccountChooser) {
                // 2.9.2 personal-install observer-blocked recovery:
                // sign out of the cached account so Google's chooser
                // re-prompts for which account to use, instead of
                // auto-resuming the same wrong account the user just
                // tried. silentSignIn / signInIntent both honour the
                // post-signOut state.
                googleSignInClient.signOut().addOnCompleteListener {
                    Log.i(TAG, "Google Sign-In cache cleared — launching picker")
                    val signInIntent = googleSignInClient.signInIntent
                    startActivityForResult(signInIntent, RC_SIGN_IN)
                }
            } else {
                val signInIntent = googleSignInClient.signInIntent
                startActivityForResult(signInIntent, RC_SIGN_IN)
            }
        }

        override fun onSilentSignInRequested(onResult: (NativeSignInResult) -> Unit) {
            Log.i(TAG, "Silent Sign-In requested from CIRISApp")

            // Check if we have a cached account first
            val cachedAccount = GoogleSignIn.getLastSignedInAccount(this@MainActivity)
            if (cachedAccount != null) {
                Log.i(TAG, "Found a cached account")
            }

            // Attempt silent sign-in to get fresh token
            googleSignInClient.silentSignIn()
                .addOnSuccessListener { account ->
                    Log.i(TAG, "Silent Sign-In successful")
                    val token = account.idToken
                    if (token != null) {
                        onResult(NativeSignInResult.Success(
                            idToken = token,
                            userId = account.id ?: "",
                            email = account.email,
                            displayName = account.displayName,
                            provider = "google"
                        ))
                    } else {
                        Log.w(TAG, "Silent Sign-In returned null token")
                        onResult(NativeSignInResult.Error("4: SIGN_IN_REQUIRED - No token returned"))
                    }
                }
                .addOnFailureListener { e ->
                    val errorCode = if (e is ApiException) e.statusCode else -1
                    Log.w(TAG, "Silent Sign-In failed: code=$errorCode: ${errorForLog(e)}")

                    // Error code 4 = SIGN_IN_REQUIRED - user needs to interactively sign in
                    if (errorCode == 4) {
                        onResult(NativeSignInResult.Error("4: SIGN_IN_REQUIRED"))
                    } else {
                        onResult(NativeSignInResult.Error("$errorCode: ${e.message}"))
                    }
                }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == RC_SIGN_IN) {
            val callback = pendingGoogleSignInCallback
            pendingGoogleSignInCallback = null

            try {
                val task = GoogleSignIn.getSignedInAccountFromIntent(data)
                val account = task.getResult(ApiException::class.java)

                Log.i(TAG, "Google Sign-In successful")

                val result = NativeSignInResult.Success(
                    idToken = account.idToken ?: "",
                    userId = account.id ?: "",
                    email = account.email,
                    displayName = account.displayName,
                    provider = "google"
                )

                callback?.invoke(result)

            } catch (e: ApiException) {
                Log.e(TAG, "Google Sign-In failed: ${e.statusCode} - ${errorForLog(e)}")

                val result = when (e.statusCode) {
                    12501 -> NativeSignInResult.Cancelled // SIGN_IN_CANCELLED
                    else -> NativeSignInResult.Error("Sign-in failed: ${e.statusCode}")
                }

                callback?.invoke(result)
            }
        }
    }

    private suspend fun checkServerOnce(): Boolean = withContext(Dispatchers.IO) {
        try {
            val url = URL("http://127.0.0.1:4243/v1/system/health")
            val connection = url.openConnection() as HttpURLConnection
            connection.connectTimeout = 2000
            connection.readTimeout = 2000

            val ready = connection.responseCode == 200
            connection.disconnect()
            return@withContext ready
        } catch (e: Exception) {
            return@withContext false
        }
    }

    private suspend fun startLogcatReader() = withContext(Dispatchers.IO) {
        try {
            // Kill any existing logcat reader and get a new generation ID
            // This ensures stale readers from activity recreation don't corrupt state
            val alreadyRunning = PythonRuntimeService.isRunning
            val generation = PythonRuntime.prepareNewLogcatReader()
            PythonRuntime.resetPrepCount()
            Log.i(TAG, "Starting logcat reader (generation $generation, backend already running: $alreadyRunning)")

            // Use -T 100 to catch recent messages (last 100 lines) plus new ones
            // This handles the race condition where Python starts outputting prep steps
            // before the logcat reader is fully initialized
            //
            // A backend this process already runs has no start to catch up on
            // (CIRISClient#459): replaying its last 100 lines would count lights
            // from the start that happened before this Activity existed, and a
            // screen recreated over it would then wait on lights that cannot
            // finish counting.
            val tail = if (alreadyRunning) "1" else "100"
            // And only what this process wrote: the log keeps the lines of the launch before, and a new one drew them as
            // its own lights, before its runtime had printed anything (CSD-080 section 2.2).
            val own = "--pid=${android.os.Process.myPid()}"
            val process = Runtime.getRuntime().exec(arrayOf("logcat", own, "-v", "raw", "-T", tail, "python.stdout:I", "python.stderr:W", "CIRISVerify:I", "*:S"))

            // Register process and check if still valid
            if (!PythonRuntime.registerLogcatProcess(process, generation)) {
                Log.w(TAG, "Logcat reader cancelled before starting (generation changed)")
                return@withContext
            }

            val reader = process.inputStream.bufferedReader()

            // Pattern for service startup: [SERVICE 1/22] ... STARTED
            val servicePattern = Regex("""\[SERVICE (\d+)/(\d+)\].*STARTED""")
            // Pattern for PREP steps: [1/8], [2/8], etc. (pydantic setup + code integrity)
            val prepPattern = Regex("""\[(\d+)/(\d+)\]""")
            // Pattern for VERIFY messages from CIRISVerify
            val verifyPattern = Regex("""VERIFY""")

            while (true) {
                // Check if this reader is still valid (newer one may have started)
                if (!PythonRuntime.isLogcatGenerationValid(generation)) {
                    Log.i(TAG, "Logcat reader stopping (generation $generation is stale)")
                    process.destroy()
                    break
                }

                val line = reader.readLine() ?: break
                if (line.isNotBlank()) {
                    // Forward raw line through callback for ViewModel processing
                    // This enables slot-based UI tracking in StartupViewModel
                    PythonRuntime.forwardLogLine(line)

                    // Read after the end of the start that printed it, it lights nothing: the next start would draw it.
                    if (PythonRuntimeService.endedWhy() != null) continue

                    // Check for service startup
                    servicePattern.find(line)?.let { match ->
                        val serviceNum = match.groupValues[1].toIntOrNull() ?: 0
                        val total = match.groupValues[2].toIntOrNull() ?: 22
                        PythonRuntime.updateServiceCount(serviceNum, total)
                        Log.d(TAG, "Service $serviceNum started (${PythonRuntime.servicesOnline}/$total)")
                        return@let
                    }

                    // Check for PREP steps (pydantic setup + code integrity)
                    // Only match if it's NOT a SERVICE line (to avoid double-counting)
                    if (!line.contains("SERVICE")) {
                        prepPattern.find(line)?.let { match ->
                            val stepNum = match.groupValues[1].toIntOrNull() ?: 0
                            val total = match.groupValues[2].toIntOrNull() ?: 8
                            PythonRuntime.updatePrepCount(stepNum, total)
                            Log.d(TAG, "Prep step $stepNum/$total")
                            return@let
                        }
                    }

                    // Forward VERIFY messages for attestation tracking
                    if (verifyPattern.containsMatchIn(line)) {
                        PythonRuntime.onVerifyMessage(line)
                        Log.d(TAG, "Verify: ${line.length} characters")
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Logcat reader error: ${errorForLog(e)}")
        }
    }

    /**
     * THE RESUME EVENT ANDROID NEVER HAD.
     *
     * The backend can be stopped while we are away — the service's own 3-minute
     * battery timer does it on purpose — and until now nothing asked about it on
     * the way back in. `onResume` processed billing and returned; the only
     * `startForegroundService` call lived inside `setContent` and so re-ran only
     * when the Activity happened to be recreated.
     *
     * Policy lives in the shared supervisor; this just reports the transition.
     */
    private val backendSupervisor: BackendSupervisor by lazy {
        val controller = AndroidBackendController(this)
        // ONE url for both questions. Probing localhost while judging the
        // ownership of a remote baseUrl would let the supervisor answer about
        // two different nodes in a single decision — reporting NotOurs on the
        // strength of a loopback probe, or worse.
        // THE ATTACHED BACKEND OUTRANKS THE CLIENT'S BASE URL. apiClient is
        // built in initBilling against :8080 and re-pointed inside setContent
        // once attachIfAnswering() has answered; the supervisor starts in
        // onStart, between the two. Its first probe therefore asked :8080,
        // got Refused, and Login showed "Restarting the agent… attempt 1" for
        // a backend that was answering on :4243 the whole time (run
        // 35359571538). One probe later it corrected itself; the screen had
        // already said something false.
        val nodeUrl = { AndroidBackendController.attachedTo ?: apiClient?.baseUrl }
        BackendSupervisor(
            probe = {
                nodeUrl()?.let { AndroidBackendController.probe(it) }
                    ?: ai.ciris.mobile.shared.backend.ProbeOutcome.TRANSPORT
            },
            controller = controller,
            // Only a LOCAL node is ours to revive. Pointed at someone else's
            // research agent, the supervisor reports and never restarts.
            // A null apiClient means we cannot yet tell WHICH node this is, and
            // that is not the same as "it is ours". Unknown resolves to REMOTE
            // so the supervisor observes without ever restarting a node it has
            // not positively identified as loopback.
            ownership = { nodeUrl()?.let { ownershipOf(it) } ?: Ownership.REMOTE },
            now = { android.os.SystemClock.elapsedRealtime() },
            log = { Log.i(TAG, "[backend] $it") },
        )
    }

    /** Drives [backendSupervisor]; started once, cancelled with the Activity. */
    private var backendJob: kotlinx.coroutines.Job? = null

    override fun onStart() {
        super.onStart()
        if (backendJob == null) {
            backendJob = backendSupervisor.run(lifecycleScope)
            // Let the UI read it. Building the supervisor and not installing it
            // is what made 0.5.196 look identical to a user with a dead
            // backend: it decided correctly and no screen was listening.
            ai.ciris.mobile.shared.backend.BackendStatus.install(backendSupervisor, lifecycleScope)
        }
    }

    override fun onResume() {
        super.onResume()
        // Process any pending purchases when activity resumes
        if (::billingManager.isInitialized) {
            billingManager.processPendingPurchases()
        }
        backendSupervisor.onResumed()
    }

    // Stopped, not paused: a question of the system over the page pauses it, and the app is not away then. What follows a
    // pause alone draws nothing over a page that works (CSD-080).
    override fun onStop() {
        super.onStop()
        backendSupervisor.onBackgrounded()
    }

    override fun onDestroy() {
        super.onDestroy()
        // Clean up billing connection
        if (::billingManager.isInitialized) {
            billingManager.endConnection()
        }
        // Stop test automation server
        AndroidTestAutomationServer.stop()
    }
}

@Composable
private fun PythonInitSplash(status: String) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF1a1a2e)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "CIRIS",
                fontSize = 48.sp,
                color = Color(0xFF00d4ff)
            )

            Spacer(Modifier.height(24.dp))

            CircularProgressIndicator(color = Color(0xFF00d4ff))

            Spacer(Modifier.height(16.dp))

            Text(
                text = status,
                fontSize = 14.sp,
                color = Color(0xFFaaaaaa)
            )
        }
    }
}
