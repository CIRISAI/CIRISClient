package ai.ciris.mobile

import ai.ciris.mobile.shared.backend.FirstStart
import ai.ciris.mobile.shared.platform.errorForLog
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground service that runs the CIRIS Python runtime.
 * Keeps the FastAPI server alive when app is in background for OAuth/purchase callbacks.
 *
 * Background timeout behavior:
 * - When app goes to background, a 3-minute timeout starts
 * - If app returns to foreground before timeout, timer is cancelled
 * - If timeout expires while app is still in background, service stops to save battery
 * - A start that has not answered yet is not stopped by it, for at most ten minutes since it began: the node may be
 *   changing its store after an update (FirstStart)
 * - This allows OAuth/purchase flows to complete while preventing indefinite background running
 */
class PythonRuntimeService : Service(), DefaultLifecycleObserver {

    companion object {
        private const val TAG = "PythonRuntimeService"

        /** A call to main() that has not ended yet. The process's, not the service instance's: Python is the process's. */
        private val startUnderWay = java.util.concurrent.atomic.AtomicBoolean(false)
        private const val CHANNEL_ID = "ciris_runtime_channel"
        private const val NOTIFICATION_ID = 1001

        /** Background timeout for OAuth/purchase flows (3 minutes) */
        private const val BACKGROUND_TIMEOUT_MS = 180_000L

        /** How often a stop that was put off is looked at again. */
        private const val BACKGROUND_RECHECK_MS = 5_000L

        /** When the start under way began (elapsedRealtime), and whether anything has answered since. */
        @Volatile private var startedAt = 0L
        @Volatile private var answered = false

        /** main() has returned or thrown and no start is under way: nothing runs in this process. */
        @Volatile private var mainEnded = false

        /** A start is under way: main() blocks for as long as the runtime lives. */
        val startIsUnderWay: Boolean get() = startUnderWay.get()

        /** Why the runtime has ended, or null while it runs or was never started. */
        fun endedWhy(): String? =
            if (mainEnded && !startUnderWay.get()) lastStartupError ?: "CIRIS ended on this device" else null

        var isRunning = false
            private set

        /**
         * Why the runtime last failed to start, or null if it has not.
         *
         * THE APP ALWAYS KNEW. This exception was caught, written to a
         * NOTIFICATION, and dropped — while the login screen said "Cannot
         * connect to server. Please check your connection." to a user whose
         * network was fine and whose backend lives inside the app. They
         * restarted their phone and then asked why their Google login was
         * broken, because an unreachable backend surfaces on the login screen.
         *
         * Recorded here so [AndroidBackendController.revive] can hand it to the
         * supervisor, which puts it in front of the person who needs it.
         */
        @Volatile
        var lastStartupError: String? = null
            private set
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var serverStarted = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private var backgroundTimeoutRunnable: Runnable? = null
    private var isAppInForeground = true

    /**
     * Wi-Fi multicast lock held for the lifetime of the embedded backend.
     *
     * Chaquopy runs the Python runtime IN THIS PROCESS, so the backend's
     * mDNS/zeroconf sockets (LAN LLM + node discovery) and Reticulum
     * AutoInterface share this process's multicast filter. Android drops
     * inbound multicast (mDNS responses on 224.0.0.251:5353, RNS link-local
     * announces) unless a MulticastLock is held — which is why LAN discovery
     * returned nothing on physical devices. Held while the service runs so any
     * discovery/announce during that window can receive replies.
     */
    private var multicastLock: WifiManager.MulticastLock? = null

    override fun onCreate() {
        super<Service>.onCreate()
        Log.i(TAG, "Service created")
        createNotificationChannel()

        ai.ciris.mobile.shared.platform.PythonRuntime.runtimeEnded = ::endedWhy

        // Register for app lifecycle events on main thread
        mainHandler.post {
            ProcessLifecycleOwner.get().lifecycle.addObserver(this)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.i(TAG, "Service starting")

        startForeground(NOTIFICATION_ID, createNotification("Starting CIRIS..."))
        isRunning = true
        acquireMulticastLock()

        // ONE START AT A TIME IN THIS PROCESS (CIRISClient#643). `serverStarted` is set only when main() has returned, so
        // a second start command that came meanwhile (the Activity's and the supervisor's, in the same second) called
        // main() again: two nodes in one home. The second asker leaves it to the first.
        if (!startUnderWay.compareAndSet(false, true)) {
            Log.i(TAG, "a start is already under way — not starting a second node")
            return START_STICKY
        }
        // It ended by itself and left `serverStarted` set: this command has to start it again. A node that still answers is
        // found by isOrphanServerRunning().
        if (mainEnded) serverStarted = false
        mainEnded = false
        answered = false
        startedAt = android.os.SystemClock.elapsedRealtime()
        serviceScope.launch { noteFirstAnswer() }
        serviceScope.launch {
            try {
                initializePython()
                startServer()
                lastStartupError = null
                updateNotification("CIRIS running")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start Python runtime: ${errorForLog(e)}")
                // Keep the reason where something can reach it, not only in a
                // notification the user cannot correlate with a login screen.
                lastStartupError = e.message?.takeIf { it.isNotBlank() }
                    ?: e::class.simpleName
                    ?: "the runtime failed to start"
                mainEnded = true
                updateNotification("Error: ${e.message}")
            } finally {
                // What this start counted ends with it, before anybody can hear of the end: a Retry drew it as the new
                // start's (CSD-080 section 2.2). One that still lives keeps its counts.
                if (mainEnded) {
                    ai.ciris.mobile.shared.platform.PythonRuntime.resetPrepCount()
                    ai.ciris.mobile.shared.platform.PythonRuntime.resetServiceCount()
                }
                startUnderWay.set(false)
            }
        }

        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super<Service>.onDestroy()
        Log.i(TAG, "Service destroyed")
        isRunning = false
        serverStarted = false

        releaseMulticastLock()

        // Cancel timeout and remove lifecycle observer
        cancelBackgroundTimeout()
        mainHandler.post {
            ProcessLifecycleOwner.get().lifecycle.removeObserver(this)
        }

        serviceScope.cancel()
    }

    // ========================================================================
    // Lifecycle Observer - App Foreground/Background Detection
    // ========================================================================

    override fun onStart(owner: LifecycleOwner) {
        // App came to foreground
        isAppInForeground = true
        Log.i(TAG, "App entered foreground - cancelling background timeout")
        cancelBackgroundTimeout()
        updateNotification("CIRIS running")
    }

    override fun onStop(owner: LifecycleOwner) {
        // App went to background
        isAppInForeground = false
        Log.i(TAG, "App entered background - starting ${BACKGROUND_TIMEOUT_MS / 1000}s timeout for OAuth/purchase flows")
        startBackgroundTimeout()
        updateNotification("CIRIS running (background - ${BACKGROUND_TIMEOUT_MS / 1000}s timeout)")
    }

    // ========================================================================
    // Background Timeout Management
    // ========================================================================

    /**
     * Start the background timeout timer.
     * When expired, the service will stop if the app is still in background.
     */
    private fun startBackgroundTimeout() {
        cancelBackgroundTimeout()

        backgroundTimeoutRunnable = Runnable {
            val sinceStart = android.os.SystemClock.elapsedRealtime() - startedAt
            if (!isAppInForeground && !FirstStart.mayStopForBattery(startUnderWay.get(), answered, sinceStart)) {
                Log.i(TAG, "Background timeout: the start of ${sinceStart / 1000}s ago has not answered yet - not stopping it")
                backgroundTimeoutRunnable?.let { mainHandler.postDelayed(it, BACKGROUND_RECHECK_MS) }
            } else if (isAppInForeground) {
                Log.i(TAG, "Background timeout expired but app is now in foreground - continuing")
            } else if (BuildConfig.TEST_MODE_ENABLED) {
                // QA/dev build: DON'T stop on the background timeout. The mobile
                // node must stay alive so the federation-delivery loop can
                // dispatch a sealed trace even while the app is backgrounded —
                // the emulator churns foreground/background under adb, and a
                // stop here strands the trace mid-delivery (the recurring
                // ship-unconfirmed / node-unreachable-after-run). Production
                // (release, TEST_MODE_ENABLED=false) still stops to save battery.
                Log.i(TAG, "Background timeout expired but TEST_MODE — keeping runtime alive for federation delivery")
            } else {
                Log.i(TAG, "Background timeout expired (${BACKGROUND_TIMEOUT_MS / 1000}s) - stopping service to save battery")
                stopSelf()
            }
        }

        mainHandler.postDelayed(backgroundTimeoutRunnable!!, BACKGROUND_TIMEOUT_MS)
        Log.i(TAG, "Background timeout timer started (${BACKGROUND_TIMEOUT_MS / 1000}s)")
    }

    /**
     * Cancel the background timeout timer.
     */
    private fun cancelBackgroundTimeout() {
        backgroundTimeoutRunnable?.let {
            mainHandler.removeCallbacks(it)
            backgroundTimeoutRunnable = null
            Log.d(TAG, "Background timeout timer cancelled")
        }
    }

    // ========================================================================
    // Python Runtime Management
    // ========================================================================

    private fun initializePython() {
        if (!Python.isStarted()) {
            Log.i(TAG, "Initializing Python runtime...")
            Python.start(AndroidPlatform(this))
            Log.i(TAG, "Python runtime started")
        }
    }

    private fun startServer() {
        if (serverStarted) {
            Log.i(TAG, "Server already started")
            return
        }

        // SmartStartup: Check for existing server from previous instance
        if (isOrphanServerRunning()) {
            Log.i(TAG, "[SmartStartup] Detected existing server on :4243 - attaching to it")
            serverStarted = true
            return
        }

        try {
            val py = Python.getInstance()
            val mobileMain = py.getModule("mobile_main")
            // Call main() which starts the full CIRIS runtime
            mobileMain.callAttr("main")
            mainEnded = true
            serverStarted = true
            Log.i(TAG, "CIRIS server started (node read API on :4243)")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start CIRIS server: ${errorForLog(e)}")
            throw e
        }
    }

    /** Look once a second for the first answer of the start under way; [answered] is what the background stop asks. */
    private suspend fun noteFirstAnswer() {
        while (!answered && startUnderWay.get()) {
            if (healthCode() != null) answered = true else kotlinx.coroutines.delay(1_000)
        }
    }

    /**
     * Check if an orphan server from a previous instance is running.
     */
    private fun isOrphanServerRunning(): Boolean = healthCode() == 200

    /** What the node's health route answers, whatever it is; null when nothing does. */
    private fun healthCode(): Int? {
        return try {
            val url = java.net.URL("http://127.0.0.1:4243/v1/system/health" /* the node, never the assistant: CIRISServer#1041 */)
            val connection = url.openConnection() as java.net.HttpURLConnection
            connection.connectTimeout = 1000
            connection.readTimeout = 1000
            connection.requestMethod = "GET"
            val responseCode = connection.responseCode
            connection.disconnect()
            responseCode
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Send shutdown signal to orphan server via local-shutdown endpoint.
     */
    private fun shutdownOrphanServer() {
        try {
            val url = java.net.URL("http://127.0.0.1:4243/v1/system/local-shutdown" /* the node forwards it (0.7.4): CIRISServer#1041 */)
            val connection = url.openConnection() as java.net.HttpURLConnection
            connection.connectTimeout = 3000
            connection.readTimeout = 5000
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.bufferedWriter().use { it.write("{}") }
            val responseCode = connection.responseCode
            connection.disconnect()
            Log.i(TAG, "[SmartStartup] local-shutdown response: $responseCode")
        } catch (e: Exception) {
            Log.w(TAG, "[SmartStartup] Failed to send shutdown: ${errorForLog(e)}")
        }
    }

    // ========================================================================
    // Wi-Fi Multicast Lock (LAN discovery: mDNS + Reticulum AutoInterface)
    // ========================================================================

    /**
     * Acquire the multicast lock so the in-process Python backend can RECEIVE
     * multicast on Wi-Fi. Idempotent: a no-op if already held. Failures are
     * logged and swallowed — discovery degrades gracefully rather than crashing
     * the runtime service.
     */
    private fun acquireMulticastLock() {
        if (multicastLock?.isHeld == true) return
        try {
            val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            if (wifi == null) {
                Log.w(TAG, "WifiManager unavailable - LAN discovery multicast will be filtered")
                return
            }
            val lock = wifi.createMulticastLock("ciris-lan-discovery").apply {
                setReferenceCounted(false)
                acquire()
            }
            multicastLock = lock
            Log.i(TAG, "Multicast lock acquired (held=${lock.isHeld}) - mDNS/RNS LAN discovery enabled")
        } catch (e: Exception) {
            Log.w(TAG, "Failed to acquire multicast lock: ${errorForLog(e)}")
        }
    }

    /** Release the multicast lock if held. Safe to call multiple times. */
    private fun releaseMulticastLock() {
        try {
            multicastLock?.let {
                if (it.isHeld) {
                    it.release()
                    Log.i(TAG, "Multicast lock released")
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to release multicast lock: ${errorForLog(e)}")
        } finally {
            multicastLock = null
        }
    }

    // ========================================================================
    // Notification Management
    // ========================================================================

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "CIRIS Runtime",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "CIRIS Python runtime service"
                setShowBadge(false)
            }

            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun createNotification(text: String): Notification {
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("CIRIS")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_manage)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(text: String) {
        val notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager.notify(NOTIFICATION_ID, createNotification(text))
    }
}
