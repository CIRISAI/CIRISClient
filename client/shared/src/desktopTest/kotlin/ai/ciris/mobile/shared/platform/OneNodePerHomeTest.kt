package ai.ciris.mobile.shared.platform

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.backend.BackendHold
import ai.ciris.mobile.shared.backend.DesktopBackendController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * ONE NODE PER HOME, AND IT IS THE ONE THE APP STOPS (CIRISClient#643).
 *
 * On a real 0.7.6 node, Start over ended with two nodes in one home: the supervisor's revive and the startup screen's
 * retry each found nothing on the port and each started one, a hundredth of a second apart. One took the API port, the
 * app held the other's process id, and the one that served outlived the app.
 *
 * The runtime, the supervisor's controller and the processes are real; the node is a small script that notes each start
 * in its home and serves on the API port. Ports are free ones, the home is a temporary folder.
 */
class OneNodePerHomeTest {
    private val home = Files.createTempDirectory("ciris-one-node").toFile()
    private val bin = File(home, "bin").apply { mkdirs() }
    private val api = freePair()
    private val localUrl = CIRISApiClient.LOCAL_NODE_URL
    private val runtimes = mutableListOf<PythonRuntime>()

    @BeforeTest
    fun install() {
        BackendHold.release()
        File(bin, "ciris-server").apply {
            writeText(
                """
                #!/usr/bin/env python3
                import http.server, os, sys, time
                if sys.argv[1:] == ["--version"]:
                    print("ciris-server 0.7.6"); sys.exit(0)
                home = sys.argv[sys.argv.index("--home") + 1]
                with open(os.path.join(home, "starts"), "a") as f: f.write(f"{os.getpid()}\n")
                me = f"i-{os.getpid()}"
                if os.path.exists(os.path.join(home, "locked")):  # 0.7.7: the home has a lock
                    try: os.close(os.open(os.path.join(home, "lock"), os.O_CREAT | os.O_EXCL))
                    except FileExistsError: print("another ciris-server holds this home"); sys.exit(75)
                    os.makedirs(os.path.join(home, "data"), exist_ok=True)
                    with open(os.path.join(home, "data", "serving.json"), "w") as f: f.write('{"pid": %d, "instance_id": "%s"}' % (os.getpid(), me))
                time.sleep(0.7)  # a node takes a moment to take its ports
                class H(http.server.BaseHTTPRequestHandler):
                    def do_GET(self):
                        body = ('{"node": {"instance_id": "%s"}}' % me if self.path == "/health" else str(os.getpid())).encode()
                        self.send_response(200); self.send_header("Content-Length", str(len(body))); self.end_headers(); self.wfile.write(body)
                    def log_message(self, *a): pass
                try:
                    http.server.ThreadingHTTPServer(("127.0.0.1", $api), H).serve_forever()
                except OSError:
                    time.sleep(120)  # the port is taken: stay up without it, as a real node does
                """.trimIndent() + "\n",
            )
            setExecutable(true)
        }
        CIRISApiClient.setLocalNodeUrl("http://127.0.0.1:$api", explicit = true)
    }

    @AfterTest
    fun stop() {
        BackendHold.release()
        runtimes.forEach { runCatching { it.shutdown() } }
        // Only processes this test's script noted down itself.
        starts().forEach { pid -> ProcessHandle.of(pid).ifPresent { it.destroyForcibly() } }
        CIRISApiClient.setLocalNodeUrl(localUrl, explicit = false)
        home.deleteRecursively()
    }

    private fun freePair(): Int {
        repeat(50) {
            val p = ServerSocket(0).use { it.localPort }
            if (p > 1025 && PortRelease.isFree(p) && PortRelease.isFree(p - 1)) return p
        }
        error("no free ports")
    }

    private fun runtime() = PythonRuntime(
        env = { name ->
            when (name) {
                "CIRIS_NODE_URL" -> "http://127.0.0.1:$api"
                "CIRIS_HOME" -> home.path
                "PATH" -> bin.path
                else -> null
            }
        },
        portsToFree = listOf(api, api - 1),
    ).also { runtimes += it }

    private fun starts(): List<Long> = File(home, "starts").takeIf { it.isFile }?.readLines()?.map { it.trim().toLong() }.orEmpty()
    private fun alive(pid: Long) = ProcessHandle.of(pid).map { it.isAlive }.orElse(false)
    private fun serving(): Long? = runCatching { java.net.URL("http://127.0.0.1:$api/").readText().trim().toLong() }.getOrNull()

    @Test
    fun theSupervisorsReviveAndTheScreensRetryStartOneNode() = runBlocking<Unit> {
        val r = runtime()
        val controller = DesktopBackendController(r)
        val answers = listOf(
            async(Dispatchers.IO) { controller.revive().isSuccess },
            async(Dispatchers.IO) { r.startServer().isSuccess },
            async(Dispatchers.IO) { controller.revive().isSuccess },
        ).awaitAll()
        assertEquals(listOf(true, true, true), answers, "whoever asked second has the first one's answer")
        assertEquals(1, starts().size, "one home, one node: ${starts()}")
        assertEquals(starts().single(), serving())
        assertEquals(serving(), r.startedPid, "the process the app will stop is the one that serves")
    }

    @Test
    fun closingTheAppEndsTheNodeItStartedAndStartsNoOther() = runBlocking<Unit> {
        val r = runtime()
        assertTrue(r.startServer().isSuccess)
        val pid = assertNotNull(r.startedPid)
        r.closeForExit()
        assertFalse(alive(pid), "the node outlived the app")
        // The supervisor runs until the process ends: it finds nothing on the port and asks.
        assertTrue(DesktopBackendController(r).revive().isFailure)
        assertEquals(1, starts().size, "a node was started while the app was closing")
        assertNull(serving())
    }

    @Test
    fun aStopWhileANodeIsStartingLeavesNone() = runBlocking<Unit> {
        val r = runtime()
        val asked = async(Dispatchers.IO) { r.startServer() }
        while (starts().isEmpty()) delay(20)
        r.shutdown()
        assertTrue(asked.await().isFailure, "stopped is not started")
        starts().forEach { assertFalse(alive(it), "$it was left running") }
        // And the next start is a start, not that one's answer.
        assertTrue(r.startServer().isSuccess)
        assertEquals(2, starts().size)
        assertEquals(serving(), r.startedPid)
    }

    @Test
    fun aRestartSomeoneAskedForIsNotSharedWithTheSupervisor() = runBlocking<Unit> {
        val r = runtime()
        BackendHold.hold()
        assertTrue(DesktopBackendController(r).revive().isFailure)
        assertEquals(emptyList(), starts())
        BackendHold.release()
        assertTrue(DesktopBackendController(r).revive().isSuccess)
        assertEquals(1, starts().size)
    }

    @Test
    fun aNodeTheAppDidNotStartIsUsedAndNeverStopped() = runBlocking<Unit> {
        val other = ProcessBuilder(File(bin, "ciris-server").path, "--home", home.path).start()
        try {
            while (serving() == null) delay(50)
            val r = runtime()
            assertTrue(r.startServer().isSuccess)
            assertNull(r.startedPid)
            r.closeForExit()
            assertTrue(other.isAlive, "not the app's to stop")
            assertEquals(1, starts().size)
        } finally {
            other.destroyForcibly()
        }
    }

    // ── A node with a lock on its home (CIRISServer 0.7.7: exit 75) ──────────

    @Test
    fun aHomeAlreadyHeldByItsOwnNodeIsUsedNotStartedAgain() = runBlocking<Unit> {
        File(home, "locked").createNewFile()
        // Started by someone else a moment before: it holds the home and has not taken its port yet.
        val other = ProcessBuilder(File(bin, "ciris-server").path, "--home", home.path).start()
        try {
            while (!File(home, "data/serving.json").exists()) delay(10)
            val r = runtime()
            assertTrue(r.startServer().isSuccess)
            assertEquals(other.pid(), serving())
            assertNull(r.startedPid, "it is not this app's")
            assertEquals(2, starts().size, "asked once, refused once, and not again: ${starts()}")
            r.closeForExit()
            assertTrue(other.isAlive, "never stopped by an app that did not start it")
        } finally {
            other.destroyForcibly()
        }
    }

    @Test
    fun whatAnswersIsNotUsedWhenItIsNotTheNodeThatHoldsTheHome() = runBlocking<Unit> {
        File(home, "locked").createNewFile(); File(home, "lock").createNewFile()
        File(home, "data").mkdirs(); File(home, "data/serving.json").writeText("""{"pid": 1, "instance_id": "i-of-the-holder"}""")
        val r = runtime()
        val asked = async(Dispatchers.IO) { r.startServer() }
        while (starts().isEmpty()) delay(10)
        // Another home's node takes the port meanwhile.
        val elsewhere = Files.createTempDirectory("ciris-other-home").toFile()
        val stranger = ProcessBuilder(File(bin, "ciris-server").path, "--home", elsewhere.path).start()
        try {
            while (serving() == null) delay(50)
            delay(2_500)
            assertTrue(asked.isActive, "another home's node was taken for this home's")
            r.shutdown()
            assertTrue(asked.await().isFailure)
            assertTrue(stranger.isAlive)
            assertEquals(1, starts().size)
        } finally {
            stranger.destroyForcibly(); elsewhere.deleteRecursively()
        }
    }

    @Test
    fun aPortWithOnlyFinishedConnectionsOnItIsFreeAndOneBeingListenedOnIsNot() {
        if (System.getProperty("os.name").lowercase().startsWith("win")) return
        val s = ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(api)) }
        assertFalse(PortRelease.isFree(api), "a listener holds it")
        val client = Socket("127.0.0.1", api)
        // The server's side closes first, so the finished connection waits on the server's port, as after a node's end.
        s.accept().close(); Thread.sleep(50); client.close(); s.close(); Thread.sleep(50)
        assertTrue(PortRelease.isFree(api), "nothing listens on it: the next start was refused for up to a minute")
    }
}
