package ai.ciris.mobile.shared.testing

import ai.ciris.mobile.shared.platform.errorForLog
import android.util.Log
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.cio.*
import io.ktor.server.engine.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.plugins.statuspages.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.serialization.json.Json

private const val TAG = "TestAutomation.android"

/**
 * Test Automation HTTP Server for Android.
 * Uses Ktor CIO engine (same as Desktop).
 * Provides HTTP endpoints for UI automation on port 9091, on loopback only.
 * Only starts in test mode ([AndroidTestAutomationServer.isTestModeEnabled]).
 */
class AndroidTestAutomationServer(private val port: Int = 9091) {

    /** True once a real connection to the port has succeeded, not merely once start() returned. */
    @Volatile
    var ready: Boolean = false
        private set


    private var server: EmbeddedServer<*, *>? = null

    private val json = Json {
        prettyPrint = true
        isLenient = true
        ignoreUnknownKeys = true
    }

    fun start() {
        if (server != null) return

        // Bind to localhost only - never expose to LAN (security)
        server = embeddedServer(CIO, port = port, host = "127.0.0.1") {
            install(ContentNegotiation) {
                json(json)
            }

            install(StatusPages) {
                exception<Throwable> { call, cause ->
                    Log.e(TAG, "Error: ${errorForLog(cause)}")
                    call.respondText(
                        text = """{"error": "${cause.message?.replace("\"", "'")}"}""",
                        contentType = ContentType.Application.Json,
                        status = HttpStatusCode.InternalServerError
                    )
                }
            }

            routing {
                // Health check
                get("/health") {
                    call.respond(TestAutomationHandler.handleHealth())
                }

                // Get UI element tree
                get("/tree") {
                    call.respond(TestAutomationHandler.handleTree())
                }

                // Tagged-but-not-drivable on this screen — the harness pre-flight.
                get("/undrivable") {
                    call.respond(TestAutomationHandler.handleUndrivable())
                }
                // The app's own account of its gates.
                get("/state") {
                    call.respond(TestAutomationHandler.handleState())
                }
                // Get current screen
                get("/screen") {
                    call.respond(TestAutomationHandler.handleScreen())
                }

                // Click element by testTag
                post("/click") {
                    val request = call.receive<ClickRequest>()
                    val resp = TestAutomationHandler.handleClick(request)
                    // 409 for a disabled control: it exists and refuses, which
                    // is not "not found" (desktop and iOS answer the same).
                    call.respond(
                        when {
                            resp.success -> HttpStatusCode.OK
                            resp.action == ai.ciris.mobile.shared.platform.DisabledControls.REFUSED_ACTION ->
                                HttpStatusCode.Conflict
                            else -> HttpStatusCode.NotFound
                        },
                        resp
                    )
                }

                // Input text to element
                post("/input") {
                    val request = call.receive<InputRequest>()
                    val resp = TestAutomationHandler.handleInput(request)
                    // A failed input is not a 200 (desktop answers 404; iOS now does too).
                    call.respond(if (resp.success) HttpStatusCode.OK else HttpStatusCode.NotFound, resp)
                }

                // The paperclip, as if picked (CIRISClient#222). Desktop had it;
                // Android and iOS did not, so csd_010_interact_files' `attach:`
                // could not run on either.
                post("/inject-file") {
                    val request = call.receive<InjectFileRequest>()
                    val resp = TestAutomationHandler.handleInjectFile(request)
                    call.respond(if (resp.success) HttpStatusCode.OK else HttpStatusCode.Conflict, resp)
                }

                // The name the app shows for its owner, test mode only (the harness's display_name part).
                post("/display-name") {
                    val request = call.receive<DisplayNameRequest>()
                    val resp = TestAutomationHandler.handleDisplayName(request)
                    call.respond(if (resp.success) HttpStatusCode.OK else HttpStatusCode.BadRequest, resp)
                }

                // A runner's own clip or recording for a call (H22): bytes are written
                // into the app's files dir (test-media/); a path must be one the app reads.
                post("/inject-media") {
                    val request = call.receive<InjectMediaRequest>()
                    val resp = TestAutomationHandler.handleInjectMedia(request)
                    call.respond(if (resp.success) HttpStatusCode.OK else HttpStatusCode.BadRequest, resp)
                }

                // Scroll the screen (recovery after an off-screen refusal)
                //
                // ANDROID HAD NO SUCH ROUTE while desktop and iOS did, though
                // the handler is shared — so a harness recovering from an
                // off-screen /click or /input could scroll on two platforms
                // and got a 404 on the third (CIRISClient#33). That is the
                // duplication tax: the route tables are three hand-written
                // copies of one contract.
                post("/scroll") {
                    val request = call.receive<ScrollRequest>()
                    val resp = TestAutomationHandler.handleScroll(request)
                    call.respond(
                        if (resp.success) HttpStatusCode.OK else HttpStatusCode.NotFound,
                        resp
                    )
                }

                // Wait for element to appear
                post("/wait") {
                    val request = call.receive<WaitRequest>()
                    val resp = TestAutomationHandler.handleWait(request)
                    call.respond(
                        if (resp.success) HttpStatusCode.OK else HttpStatusCode.NotFound,
                        resp
                    )
                }

                // Get element info
                get("/element/{testTag}") {
                    val testTag = call.parameters["testTag"] ?: ""
                    val elem = TestAutomationHandler.handleGetElement(testTag)
                    if (elem != null) {
                        call.respond(elem)
                    } else {
                        call.respond(HttpStatusCode.NotFound, mapOf("error" to "Element not found"))
                    }
                }

                // Combined action + view (preferred for automation)
                // Mirrors desktop /act — performs action, waits, then returns
                // the updated UI state. Request: {action, testTag, text?, clearFirst?,
                // waitMs?, filterTags?}. Response: {actionResult, screen, elements,
                // elementCount}.
                post("/act") {
                    val request = call.receive<ActAndViewRequest>()
                    val resp = TestAutomationHandler.handleActAndView(request)
                    call.respond(resp)
                }

                // Navigate to a screen. On Android the EpistemicSidebar is the
                // canonical post-login nav surface, so the Python helper drives
                // navigation by clicking nav rows directly. /navigate is here
                // for desktop API parity. Unlike desktop, no navigation
                // callback is currently wired on Android, so this endpoint
                // returns 503 — same shape desktop returns when its callback
                // is unset — and the helper falls back to click-driven
                // navigation (which is what the federation walk-test already
                // does on both platforms).
                post("/navigate") {
                    val request = call.receive<NavigateRequest>()
                    call.respond(
                        HttpStatusCode.ServiceUnavailable,
                        ActionResponse(
                            success = false,
                            action = "navigate",
                            screen = request.screen,
                            error = "Navigation callback not configured on Android — drive nav via /click on nav_epistemic_<slug>"
                        )
                    )
                }
            }
        }

        server?.start(wait = false)

        // DO NOT CLAIM "STARTED" BECAUSE start() RETURNED.
        //
        // start(wait = false) binds asynchronously, so this log used to fire
        // before the socket was necessarily accepting. The harness saw
        // "Server started on http://localhost:9091" and a connection refused —
        // or worse, one /health answered and the very next request died with
        // RemoteProtocolError. A log that reports readiness it has not checked
        // is how a bind race reads as an app fault (CIRISClient#28).
        //
        // So we verify by connecting, and we say which happened.
        Thread {
            val deadline = System.currentTimeMillis() + READY_TIMEOUT_MS
            var attempt = 0
            while (System.currentTimeMillis() < deadline) {
                attempt++
                try {
                    java.net.Socket().use { sock ->
                        sock.connect(java.net.InetSocketAddress("127.0.0.1", port), 500)
                    }
                    ready = true
                    Log.i(TAG, "Server accepting on http://localhost:$port (after $attempt attempt(s))")
                    return@Thread
                } catch (e: java.io.IOException) {
                    Thread.sleep(READY_POLL_MS)
                }
            }
            Log.e(
                TAG,
                "Server did NOT accept on port $port within ${READY_TIMEOUT_MS}ms — " +
                    "the app is running but automation cannot reach it",
            )
        }.apply { isDaemon = true; name = "ciris-test-server-ready" }.start()
    }

    fun stop() {
        server?.stop(1000, 2000)
        server = null
        Log.i(TAG, "Server stopped")
    }

    companion object {
        /** How long to keep checking that the port actually accepts. */
        private const val READY_TIMEOUT_MS = 30_000L
        private const val READY_POLL_MS = 250L

        private var instance: AndroidTestAutomationServer? = null

        /**
         * The HOST's own switch, set in its build: both hosts set it from a
         * `BuildConfig` field that is true in their debug build type only.
         * Taken on a debuggable build ONLY. On a build that is not debuggable
         * it is ignored like every switch outside the app, with a warning in
         * logcat: a release build never sends a test pattern or a tone and
         * never opens the automation server, and a host's mistake is no
         * exception (CIRISClient#473, [TestModeGate]).
         */
        @Volatile
        var forceTestMode: Boolean = false

        /**
         * Start the test server if the app is in test mode ([isTestModeEnabled]).
         * Call this from the main activity or application class.
         */
        fun startIfEnabled() {
            if (isTestModeEnabled()) {
                val port = 9091
                // ONE SERVER, ONCE (CIRISClient#31).
                //
                // Without this a second call built a second server whose bind
                // FAILED on the already-taken port, and then overwrote
                // `instance` with the broken one — so a later stop() stopped
                // the wrong object and left the working server running. The
                // reporter found it on iOS; Android had the identical hole, and
                // it matters the moment a host wants to start earlier than
                // CIRISApp's LaunchedEffect.
                if (instance != null) {
                    Log.i(TAG, "Server already started; ignoring")
                    return
                }
                Log.i(TAG, "Test mode enabled, starting server on port $port")
                instance = AndroidTestAutomationServer(port).also { it.start() }
            } else {
                // Said at startup, not on every read: a release app with a leftover file, or a host that
                // forced test mode in a release build by mistake, says why it is not in test mode.
                val ignored = TestModeGate.ignored(
                    RunningApp::isDebuggable, outsideSwitches, hostForced = forceTestMode || TestAutomationState.isEnabled,
                )
                if (ignored.isEmpty()) Log.d(TAG, "Test mode not enabled")
                else Log.w(TAG, "Test mode NOT enabled: this build is not debuggable, so it ignores $ignored")
            }
        }

        fun stop() {
            instance?.stop()
            instance = null
        }

        /**
         * Everything outside the app that can ask for test mode: the file the
         * harness arms with `adb shell touch` (testing/gate/bringup.py), the
         * process environment, and the properties `CIRIS_TEST_MODE` and
         * `debug.CIRIS_TEST_MODE`. Read only when the running app is debuggable.
         */
        private val outsideSwitches = TestModeGate.androidSwitches(
            fileExists = { java.io.File(it).exists() },
            env = { System.getenv(it) },
            property = { System.getProperty(it) },
        )

        /**
         * Whether the app is in test mode: the RUNNING app is debuggable, and
         * either the host said so in its own code ([forceTestMode]) or a switch
         * outside the app is on.
         *
         * A build that is not debuggable never enters test mode, whoever asks
         * (CIRISClient#473). This used to answer true on every build when the
         * file existed, so a release app on a person's phone sent the test
         * pattern and a tone into a call, and listened on 9091, because of a
         * file left on the phone months earlier.
         */
        fun isTestModeEnabled(): Boolean = TestModeGate.enabled(
            // The remembered yes (`TestAutomationState.isEnabled`) is a public var too: the same gate.
            hostForced = forceTestMode || TestAutomationState.isEnabled,
            debuggable = RunningApp::isDebuggable,
            switches = outsideSwitches,
        )
    }
}
