@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package ai.ciris.mobile.shared.testing

import kotlinx.cinterop.*
import kotlinx.coroutines.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import platform.Foundation.NSLog
import platform.posix.*
import kotlin.native.concurrent.Worker
import ai.ciris.mobile.shared.platform.nsLogVerbatim

// Network byte order conversion (big-endian)
private fun htons(value: UShort): UShort {
    return (((value.toInt() and 0xFF) shl 8) or ((value.toInt() shr 8) and 0xFF)).toUShort()
}
private fun htonl(value: UInt): UInt {
    return ((value and 0xFFu) shl 24) or
        ((value and 0xFF00u) shl 8) or
        ((value shr 8) and 0xFF00u) or
        ((value shr 24) and 0xFFu)
}

/**
 * Minimal HTTP server for iOS using POSIX sockets.
 * Provides the same test automation endpoints as the desktop Ktor server, on loopback only.
 * Only starts in test mode ([IosTestMode]): never in a release build.
 */
class IOSTestAutomationServer(private val port: Int = 9091) {

    private var serverSocket: Int = -1
    private var acceptWorker: Worker? = null
    private var running = false
    private var scope: CoroutineScope? = null

    private val json = Json {
        prettyPrint = true
        isLenient = true
        ignoreUnknownKeys = true
    }

    fun start() {
        if (running) return
        running = true
        scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

        // THE ACCEPT LOOP GETS ITS OWN THREAD, NOT A SHARED DISPATCHER.
        //
        // `accept()` is a BLOCKING posix call. Running it on Dispatchers.Default
        // parked one of that pool's few workers indefinitely, and every
        // connection it accepted was handed back to the SAME pool to be served —
        // so the loop could starve the handlers it was spawning. The log said
        // "Server started on http://localhost:9091" and nothing ever answered,
        // which is what the nightly saw: a clean startup through to the wizard,
        // and /health silent for 120s (CIRISClient#28).
        //
        // A dedicated worker cannot starve anything: it blocks in accept(), and
        // the handlers keep the pool to themselves.
        acceptWorker = Worker.start(name = "ciris-ios-test-accept")
        acceptWorker?.executeAfter(0L, {
            try {
                runBlocking { startServer() }
            } catch (e: Throwable) {
                nsLogVerbatim("[TestAutomation.ios] Server error: ${e.message}")
            }
        })
    }

    fun stop() {
        running = false
        if (serverSocket >= 0) {
            close(serverSocket)
            serverSocket = -1
        }
        scope?.cancel()
        scope = null
        // The worker is blocked in accept(); closing the socket above is what
        // releases it, so request termination without waiting on it.
        acceptWorker?.requestTermination(processScheduledJobs = false)
        acceptWorker = null
        NSLog("[TestAutomation.ios] Server stopped")
    }

    private suspend fun startServer() {
        serverSocket = socket(AF_INET, SOCK_STREAM, 0)
        if (serverSocket < 0) {
            NSLog("[TestAutomation.ios] Failed to create socket")
            return
        }

        // Allow port reuse
        memScoped {
            val optval = alloc<IntVar>()
            optval.value = 1
            setsockopt(serverSocket, SOL_SOCKET, SO_REUSEADDR, optval.ptr, sizeOf<IntVar>().toUInt())
        }

        // Bind to localhost only - never expose to LAN (security)
        memScoped {
            val addr = alloc<sockaddr_in>()
            addr.sin_family = AF_INET.toUByte()
            addr.sin_port = htons(port.toUShort())
            addr.sin_addr.s_addr = htonl(INADDR_LOOPBACK.toUInt())

            if (bind(serverSocket, addr.ptr.reinterpret(), sizeOf<sockaddr_in>().toUInt()) < 0) {
                nsLogVerbatim("[TestAutomation.ios] Failed to bind to port $port")
                close(serverSocket)
                return
            }
        }

        if (listen(serverSocket, 5) < 0) {
            NSLog("[TestAutomation.ios] Failed to listen")
            close(serverSocket)
            return
        }

        nsLogVerbatim("[TestAutomation.ios] Server started on http://localhost:$port")

        while (running) {
            val clientSocket = accept(serverSocket, null, null)
            if (clientSocket < 0) {
                if (running) delay(100)
                continue
            }

            // Handle each connection in a coroutine
            scope?.launch {
                try {
                    handleConnection(clientSocket)
                } catch (e: Exception) {
                    nsLogVerbatim("[TestAutomation.ios] Connection error: ${e.message}")
                } finally {
                    close(clientSocket)
                }
            }
        }
    }

    /**
     * Byte offset of the CRLFCRLF terminating the headers, or -1.
     *
     * Searched over BYTES, not over a decoded string: a character index and a
     * byte offset diverge the moment anything non-ASCII appears, and the body
     * offset derived from it would slice mid-character. Headers are ASCII in
     * practice, which is exactly the kind of "in practice" that stops being
     * true quietly.
     */
    private fun indexOfHeaderEnd(buf: ByteArray, len: Int): Int {
        var i = 0
        while (i + 3 < len) {
            if (buf[i] == 13.toByte() && buf[i + 1] == 10.toByte() &&
                buf[i + 2] == 13.toByte() && buf[i + 3] == 10.toByte()
            ) return i
            i++
        }
        return -1
    }

    /** Write one HTTP response with [body] and [statusCode]. */
    private fun sendRaw(clientSocket: Int, statusCode: Int, body: String) {
        val response = "HTTP/1.1 $statusCode OK\r\n" +
            "Content-Type: application/json\r\n" +
            "Access-Control-Allow-Origin: *\r\n" +
            "Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n" +
            "Access-Control-Allow-Headers: Content-Type, Authorization\r\n" +
            "Connection: close\r\n" +
            "Content-Length: ${body.encodeToByteArray().size}\r\n" +
            "\r\n" +
            body
        val responseBytes = response.encodeToByteArray()
        memScoped {
            responseBytes.usePinned { pinned ->
                send(clientSocket, pinned.addressOf(0), responseBytes.size.toULong(), 0)
            }
        }
    }

    /** One recv() into [into] at [offset]; bytes read, or <= 0 at EOF/error. */
    private fun readChunk(clientSocket: Int, into: ByteArray, offset: Int): Int =
        if (offset >= into.size) 0 else memScoped {
            into.usePinned { pinned ->
                recv(clientSocket, pinned.addressOf(offset), (into.size - offset).toULong(), 0).toInt()
            }
        }

    private suspend fun handleConnection(clientSocket: Int) {
        // A REQUEST IS NOT ONE recv() (CIRISClient#35).
        //
        // This read once into an 8 KB buffer and parsed whatever had arrived.
        // TCP does not promise that headers and body land together, and httpx
        // (which the QA gate uses) writes them as separate segments — so every
        // GET worked and every POST decoded an EMPTY body, then returned the
        // kotlinx exception text as the response. CIRISAgent had to route iOS
        // through a one-segment transport to get the wizard running at all.
        //
        // So: read until the header terminator, then keep reading until
        // Content-Length bytes of body have arrived.
        var buffer = ByteArray(65536)
        var filled = 0
        var headerEnd = -1

        while (filled < buffer.size) {
            val n = readChunk(clientSocket, buffer, filled)
            if (n <= 0) break
            filled += n
            headerEnd = indexOfHeaderEnd(buffer, filled)
            if (headerEnd >= 0) break
        }
        if (filled <= 0 || headerEnd < 0) return

        val headerText = buffer.decodeToString(0, headerEnd)
        val lines = headerText.split("\r\n")
        if (lines.isEmpty()) return

        // Parse request line
        val parts = lines[0].split(" ")
        if (parts.size < 2) return
        val method = parts[0]
        val path = parts[1].split("?")[0]

        // Content-Length decides how much body is still owed. Absent or
        // unparseable means no body — a GET, or a client that sent none.
        val contentLength = lines.drop(1)
            .firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }
            ?.substringAfter(':')?.trim()?.toIntOrNull()
            ?: 0

        val bodyStart = headerEnd + 4
        // A BODY CAN OUTGROW THE FIRST BUFFER (CIRISClient#222). /inject-file
        // carries a file as base64 — a 10 MB file is ~13.4 MB of JSON — and a
        // fixed 64 KB buffer decoded a truncated body as malformed JSON. Grow
        // to what Content-Length declares, up to MAX_BODY; past it, say so.
        if (bodyStart + contentLength > buffer.size) {
            if (bodyStart + contentLength > MAX_BODY) {
                sendRaw(clientSocket, 413, """{"success":false,"error":"body of $contentLength bytes is over the ${MAX_BODY} byte limit"}""")
                return
            }
            buffer = buffer.copyOf(bodyStart + contentLength)
        }
        while (filled - bodyStart < contentLength && filled < buffer.size) {
            val n = readChunk(clientSocket, buffer, filled)
            if (n <= 0) break   // peer closed early; decode what we have and let route() report it
            filled += n
        }

        val body = if (filled > bodyStart) {
            buffer.decodeToString(bodyStart, minOf(filled, bodyStart + contentLength).coerceAtLeast(bodyStart))
        } else {
            ""
        }

        // Route
        val (statusCode, responseBody) = route(method, path, body)

        sendRaw(clientSocket, statusCode, responseBody)
    }

    private suspend fun route(method: String, path: String, body: String): Pair<Int, String> {
        return try {
            when {
                method == "OPTIONS" -> 200 to "{}"
                method == "GET" && path == "/health" ->
                    200 to json.encodeToString(TestAutomationHandler.handleHealth())
                method == "GET" && path == "/tree" ->
                    200 to json.encodeToString(TestAutomationHandler.handleTree())
                method == "GET" && path == "/screen" ->
                    200 to json.encodeToString(TestAutomationHandler.handleScreen())
                // Tagged-but-not-drivable on this screen — the harness pre-flight.
                method == "GET" && path == "/undrivable" ->
                    200 to json.encodeToString(TestAutomationHandler.handleUndrivable())
                // The app's own account of its gates.
                method == "GET" && path == "/state" ->
                    200 to json.encodeToString(TestAutomationHandler.handleState())
                method == "POST" && path == "/click" -> {
                    val req = json.decodeFromString<ClickRequest>(body)
                    val resp = TestAutomationHandler.handleClick(req)
                    // 409 for a disabled control: it exists and refuses, which
                    // is not "not found" (desktop and Android answer the same).
                    val status = when {
                        resp.success -> 200
                        resp.action == ai.ciris.mobile.shared.platform.DisabledControls.REFUSED_ACTION -> 409
                        else -> 404
                    }
                    status to json.encodeToString(resp)
                }
                method == "POST" && path == "/input" -> {
                    val req = json.decodeFromString<InputRequest>(body)
                    val resp = TestAutomationHandler.handleInput(req)
                    // A failed input is not a 200: desktop answers 404, and a
                    // harness that checks the status (the gate's driver did)
                    // otherwise believes it typed into a field that took nothing.
                    (if (resp.success) 200 else 404) to json.encodeToString(resp)
                }
                method == "POST" && path == "/wait" -> {
                    val req = json.decodeFromString<WaitRequest>(body)
                    val resp = TestAutomationHandler.handleWait(req)
                    (if (resp.success) 200 else 404) to json.encodeToString(resp)
                }
                // The paperclip, as if picked (CIRISClient#222): csd_010_interact_files' `attach:`.
                method == "POST" && path == "/inject-file" -> {
                    val req = json.decodeFromString<InjectFileRequest>(body)
                    val resp = TestAutomationHandler.handleInjectFile(req)
                    (if (resp.success) 200 else 409) to json.encodeToString(resp)
                }
                // A runner's own clip or recording for a call (H22): bytes are written
                // into Documents/test-media; larger files go there by simctl and are named by path.
                method == "POST" && path == "/inject-media" -> {
                    val req = json.decodeFromString<InjectMediaRequest>(body)
                    val resp = TestAutomationHandler.handleInjectMedia(req)
                    (if (resp.success) 200 else 400) to json.encodeToString(resp)
                }
                // The name the app shows for its owner, test mode only (the harness's display_name part).
                method == "POST" && path == "/display-name" -> {
                    val req = json.decodeFromString<DisplayNameRequest>(body)
                    val resp = TestAutomationHandler.handleDisplayName(req)
                    (if (resp.success) 200 else 400) to json.encodeToString(resp)
                }
                method == "POST" && path == "/scroll" -> {
                    val req = json.decodeFromString<ScrollRequest>(body)
                    val resp = TestAutomationHandler.handleScroll(req)
                    (if (resp.success) 200 else 404) to json.encodeToString(resp)
                }
                method == "GET" && path.startsWith("/element/") -> {
                    val tag = path.removePrefix("/element/")
                    val elem = TestAutomationHandler.handleGetElement(tag)
                    if (elem != null) 200 to json.encodeToString(elem)
                    else 404 to """{"error":"Element not found"}"""
                }
                else -> 404 to """{"error":"Not found: $method $path"}"""
            }
        } catch (e: Exception) {
            // BUILD THE ERROR WITH THE SERIALIZER, NOT WITH STRING PASTE.
            //
            // kotlinx decode failures carry newlines ("...at path: $\nJSON input:
            // ..."), and a hand-quoted "{\"error\":\"$msg\"}" put them raw
            // inside a JSON string — so a client parsing the reply got a parse
            // error about our parse error, and reported it as the server
            // returning non-JSON (CIRISClient#35). Encoding escapes whatever the
            // message contains.
            500 to json.encodeToString(
                mapOf("error" to (e.message ?: e::class.simpleName ?: "unknown error"))
            )
        }
    }

    companion object {
        /** The largest request this server reads: a 10 MB file as base64, with room. */
        private const val MAX_BODY = 16 * 1024 * 1024

        private var instance: IOSTestAutomationServer? = null

        fun startIfEnabled() {
            // CIRIS_TEST_MODE, on a simulator or development-signed build only (CIRISClient#473):
            // a release build never opens this server, whatever its environment says.
            //
            // THE VARIANTS ARE LOADED INSIDE THIS BRANCH AND NOWHERE ELSE: the A/B arm's
            // CIRIS_VARIANT_* are taken only where test mode is known to be on, which now also
            // means a simulator or development-signed build (testing/test_ux_variants_hook.py).
            if (IosTestMode.enabled()) {
                val port = platform.posix.getenv("CIRIS_TEST_PORT")?.toKString()?.toIntOrNull() ?: 9091
                // The A/B arm's UX variants: SIMCTL_CHILD_CIRIS_VARIANT_* arrive as the process environment.
                UxVariants.load(
                    platform.Foundation.NSProcessInfo.processInfo.environment.entries
                        .mapNotNull { (k, v) -> (k as? String)?.let { key -> (v as? String)?.let { key to it } } }
                        .toMap(),
                    testMode = true,
                )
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
                    NSLog("[TestAutomation.ios] Server already started; ignoring")
                    return
                }
                nsLogVerbatim("[TestAutomation.ios] Test mode enabled, starting server on port $port")
                instance = IOSTestAutomationServer(port).also { it.start() }
            } else {
                // Said at startup: a release build that was asked for test mode says why it is not in it.
                val ignored = IosTestMode.ignored()
                if (ignored.isNotEmpty()) {
                    nsLogVerbatim("[TestAutomation.ios] Test mode NOT enabled: this is a release build, so it ignores $ignored")
                }
            }
        }

        fun stop() {
            instance?.stop()
            instance = null
        }
    }
}
