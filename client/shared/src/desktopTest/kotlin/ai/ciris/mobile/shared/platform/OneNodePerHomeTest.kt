package ai.ciris.mobile.shared.platform

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.backend.BackendHold
import ai.ciris.mobile.shared.backend.DesktopBackendController
import ai.ciris.mobile.shared.backend.HostLiveness
import ai.ciris.mobile.shared.models.capability.BackendOwnership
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
                asked = os.path.join(home, "refused-when-asked")
                if os.path.exists(asked):  # ends with 75 while a question to it is out, every time
                    import socket
                    how = open(asked).read()
                    s = socket.socket(); s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1); s.bind(("127.0.0.1", $api)); s.listen(5)
                    c, _ = s.accept(); c.recv(4096)
                    if os.fork(): print("another ciris-server holds this home", flush=True); os._exit(75)
                    s.close(); time.sleep(1)  # the question stays open until the process is seen to have ended
                    if how == "a stranger answers": c.sendall(b"HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\n{}")
                    c.close(); os._exit(0)
                if os.path.exists(os.path.join(home, "stops-slowly")):  # in the middle of its store: puts it down first
                    import signal
                    def put_down(*a):
                        time.sleep(6)
                        open(os.path.join(home, "put-down"), "w").close(); os._exit(0)
                    signal.signal(signal.SIGTERM, put_down)
                    open(os.path.join(home, "ready-to-stop"), "w").close()
                once = os.path.join(home, "dies-once")
                if os.path.exists(once): os.remove(once); time.sleep(1); print("a first death"); sys.exit(4)
                if os.path.exists(os.path.join(home, "dies")): time.sleep(1.5); print("the store could not be read"); sys.exit(3)
                while os.path.exists(os.path.join(home, "changing-store")): time.sleep(0.1)  # alive, no port, no answer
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

    private fun runtime(firstStartMs: Long = 60_000, given: Map<String, String> = emptyMap()) = PythonRuntime(
        env = { name ->
            given[name] ?: when (name) {
                "CIRIS_NODE_URL" -> "http://127.0.0.1:$api"
                "CIRIS_HOME" -> home.path
                "PATH" -> bin.path
                else -> null
            }
        },
        portsToFree = listOf(api, api - 1),
        firstStartMs = firstStartMs,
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

    // ── The first start after an update: alive, no port, no answer (server 0.7.7) ──

    @Test
    fun aNodeChangingItsStoreIsJoinedByReviveAndRetryAndNeverStartedAgain() = runBlocking<Unit> {
        val busy = File(home, "changing-store").apply { createNewFile() }
        val r = runtime(firstStartMs = 3_000)
        assertTrue(r.startServer().isFailure, "silent for the whole time")
        val pid = starts().single()
        assertTrue(alive(pid), "a living node was ended")
        assertEquals(HostLiveness.ALIVE, r.hostLiveness())
        assertNull(r.hostEnded())
        // Retry, and the supervisor's revive, after the wait was over: they wait for the same node.
        val again = listOf(
            async(Dispatchers.IO) { r.startServer() },
            async(Dispatchers.IO) { DesktopBackendController(r).revive() },
        )
        delay(1_000)
        busy.delete()
        again.awaitAll().forEach { assertTrue(it.isSuccess, "$it") }
        assertEquals(listOf(pid), starts())
        assertEquals(pid, serving())
        assertEquals(pid, r.startedPid, "still the one this app will stop")
        assertEquals(BackendOwnership.LAUNCHED, r.backendOwnership)
    }

    @Test
    fun aNodeThatDiesInTheMiddleIsSaidToHaveEndedAtOnceWithItsLastWords() = runBlocking<Unit> {
        File(home, "dies").createNewFile()
        val r = runtime()
        val began = System.currentTimeMillis()
        val failure = assertNotNull(r.startServer().exceptionOrNull())
        assertTrue(System.currentTimeMillis() - began < 20_000, "waited on a node that had ended")
        assertTrue("the store could not be read" in failure.message.orEmpty(), failure.message)
        assertEquals(HostLiveness.DEAD, r.hostLiveness())
        assertEquals(2, starts().size, "started once more, and not again")
        // Then the next start is a start.
        File(home, "dies").delete()
        assertTrue(r.startServer().isSuccess)
        assertEquals(3, starts().size)
    }

    @Test
    fun aNodeThatDiesOnceIsStartedOnceMoreInsideTheSameStart() = runBlocking<Unit> {
        File(home, "dies-once").createNewFile()
        val r = runtime()
        assertTrue(r.startServer().isSuccess)
        assertEquals(2, starts().size)
        assertEquals(serving(), r.startedPid)
        assertEquals(BackendOwnership.LAUNCHED, r.backendOwnership)
    }

    @Test
    fun aNodeKilledWhileItServesIsStartedAgainAtTheNextLook() = runBlocking<Unit> {
        val r = runtime()
        assertTrue(r.startServer().isSuccess)
        val first = assertNotNull(r.startedPid)
        var t = 0L
        val sup = ai.ciris.mobile.shared.backend.BackendSupervisor(
            probe = { if (serving() != null) ai.ciris.mobile.shared.backend.ProbeOutcome.ANSWERED else ai.ciris.mobile.shared.backend.ProbeOutcome.TIMEOUT },
            controller = DesktopBackendController(r),
            ownership = { ai.ciris.mobile.shared.backend.Ownership.OURS },
            now = { t },
        )
        sup.tick()
        ProcessHandle.of(first).get().destroyForcibly()
        // Until the app's own handle says so: Java's Process is some milliseconds behind the pid, and it is what the look asks.
        while (r.hostLiveness() == HostLiveness.ALIVE) delay(5)
        t += 1_000; sup.tick() // no answer, however it fails to: the process says it
        assertEquals(2, starts().size)
        assertEquals(serving(), r.startedPid)
        t += 1_000; sup.tick()
        assertEquals(ai.ciris.mobile.shared.backend.BackendState.Live, sup.state.value)
    }

    /** The lights of the startup screen are what a runtime counted (CSD-080). This one counts nothing, and makes no "1 of 1" of an answer. */
    @Test
    fun aNodeThatServesIsNoCountOfServicesOrSteps() = runBlocking<Unit> {
        val r = runtime()
        assertTrue(r.startServer().isSuccess)
        assertEquals(true, r.checkHealth().getOrNull(), "it serves")
        assertEquals(0 to 0, r.getServicesStatus().getOrNull())
        assertEquals(0 to 0, r.getPrepStatus().getOrNull())
    }

    @Test
    fun closingTheAppInTheMiddleLetsTheNodePutItsStoreDown() = runBlocking<Unit> {
        if (System.getProperty("os.name").lowercase().startsWith("win")) return@runBlocking
        File(home, "changing-store").createNewFile(); File(home, "stops-slowly").createNewFile()
        val r = runtime()
        val asked = async(Dispatchers.IO) { r.startServer() }
        while (!File(home, "ready-to-stop").exists()) delay(20)
        assertTrue(r.exitDeadlineMs > 15_000, "the app's own exit would cut it short")
        r.closeForExit()
        assertTrue(asked.await().isFailure)
        assertFalse(alive(starts().single()))
        assertTrue(File(home, "put-down").exists(), "it was ended hard before it had finished")
    }

    // ── Another process has the home open (the AI assistant with its node inside; no lock) ──

    /** A process of someone else's that lives, on record in the home as the assistant's launcher writes it. */
    private fun someoneElse(port: Int? = null, startedOff: Double = 0.0): Process {
        val serve = port?.let { "import socket; s=socket.socket(); s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1); s.bind(('127.0.0.1', $it)); s.listen(); " }.orEmpty()
        val p = ProcessBuilder("python3", "-c", serve + "import time; time.sleep(300)").start()
        val at = p.info().startInstant().get().toEpochMilli() / 1000.0 + startedOff
        File(home, "run").mkdirs()
        File(home, "run/ciris-agent.json").writeText("""{"pid": ${p.pid()}, "started": $at, "argv": []}""")
        return p
    }

    @Test
    fun aHomeSomeoneElseHasOpenIsWaitedForAndTheirNodeUsedWhenItAnswersLate() = runBlocking<Unit> {
        val other = someoneElse()
        val r = runtime()
        val asked = async(Dispatchers.IO) { r.startServer() }
        delay(3_000)
        assertTrue(asked.isActive)
        assertEquals(emptyList(), starts(), "a second node in a home that is open")
        // Its node takes the ports now, minutes late in a real update.
        val elsewhere = Files.createTempDirectory("ciris-late").toFile()
        val late = ProcessBuilder(File(bin, "ciris-server").path, "--home", elsewhere.path).start()
        try {
            assertTrue(asked.await().isSuccess)
            assertEquals(late.pid(), serving())
            assertEquals(emptyList(), starts())
            assertNull(r.startedPid)
            r.closeForExit()
            assertTrue(other.isAlive && late.isAlive, "never ended by an app that did not start them")
        } finally {
            other.destroyForcibly(); late.destroyForcibly(); elsewhere.deleteRecursively()
        }
    }

    @Test
    fun aHomeSomeoneElseHasOpenAndNeverAnswersIsSaidAndNothingIsStarted() = runBlocking<Unit> {
        val other = someoneElse()
        try {
            val r = runtime(firstStartMs = 3_000)
            repeat(2) { // and Retry is no way round it
                val e = assertNotNull(r.startServer().exceptionOrNull())
                assertTrue(e is ai.ciris.mobile.shared.backend.HomeInUseException, "$e")
                assertTrue("${other.pid()}" in e.message.orEmpty(), e.message)
            }
            assertEquals(emptyList(), starts())
            assertTrue(other.isAlive)
        } finally {
            other.destroyForcibly()
        }
    }

    @Test
    fun aHeldMeshPortAloneIsWaitedForAndAStartGoesOnWhenItIsFree() = runBlocking<Unit> {
        val other = someoneElse(port = api - 1)
        File(home, "run").deleteRecursively()
        while (PortRelease.isFree(api - 1)) delay(20)
        val r = runtime()
        val asked = async(Dispatchers.IO) { r.startServer() }
        delay(2_500)
        assertTrue(asked.isActive)
        assertEquals(emptyList(), starts())
        other.destroyForcibly()
        assertTrue(asked.await().isSuccess)
        assertEquals(1, starts().size)
    }

    @Test
    fun aRecordOfAProcessThatIsGoneOrWasAnotherOneStopsNothing() = runBlocking<Unit> {
        val other = someoneElse(startedOff = -3_600.0) // the pid is alive, and was given to another program since
        try {
            assertTrue(runtime().startServer().isSuccess)
            assertEquals(1, starts().size)
        } finally {
            other.destroyForcibly()
        }
    }

    @Test
    fun anAppTheAssistantsLauncherOpenedNeverStartsANode() = runBlocking<Unit> {
        for (given in listOf(
            mapOf("CIRIS_BACKEND_BY_LAUNCHER" to "1"),
            mapOf("CIRIS_API_URL" to "http://localhost:8080"),
            mapOf("CIRIS_API_URL" to "http://localhost:9123"),
        )) {
            val r = runtime(firstStartMs = 2_000, given = given)
            assertTrue(r.startServer().isFailure)
            assertTrue(r.startServer().isFailure, "Retry looks again")
            assertTrue(DesktopBackendController(r).revive().isFailure)
        }
        assertEquals(emptyList(), starts())
    }

    @Test
    fun aBackendTheLauncherLooksAfterIsReportedWhenItDiesAndRetryOnlyLooksAgain() = runBlocking<Unit> {
        val launched = ProcessBuilder(File(bin, "ciris-server").path, "--home", home.path).start()
        var back: Process? = null
        try {
            while (serving() == null) delay(50)
            val r = runtime(given = mapOf("CIRIS_BACKEND_BY_LAUNCHER" to "1"))
            assertTrue(r.startServer().isSuccess)
            var t = 0L
            val sup = ai.ciris.mobile.shared.backend.BackendSupervisor(
                probe = { if (serving() != null) ai.ciris.mobile.shared.backend.ProbeOutcome.ANSWERED else ai.ciris.mobile.shared.backend.ProbeOutcome.REFUSED },
                controller = DesktopBackendController(r),
                ownership = { ai.ciris.mobile.shared.backend.Ownership.OURS },
                now = { t },
            )
            sup.tick()
            launched.destroyForcibly().waitFor()
            suspend fun ticks() = repeat(20) { t += 1_000; sup.tick() }
            ticks()
            val said = ai.ciris.mobile.shared.backend.noticeFor(sup.state.value)
            assertEquals("mobile.backend_down", said.headlineKey)
            assertEquals(ai.ciris.mobile.shared.backend.BackendAction.Retry, said.action)
            sup.retryNow()
            ticks()
            assertEquals(1, starts().size, "the app started one: ${starts()}")
            // The launcher starts it again: the app finds it.
            back = ProcessBuilder(File(bin, "ciris-server").path, "--home", home.path).start()
            while (serving() == null) delay(50)
            sup.tick()
            assertEquals(ai.ciris.mobile.shared.backend.BackendState.Live, sup.state.value)
            r.closeForExit()
            assertTrue(back.isAlive, "not the app's to stop")
        } finally {
            launched.destroyForcibly(); back?.destroyForcibly()
        }
    }

    @Test
    fun anEmptyLauncherMarkIsNoMark() = runBlocking<Unit> {
        assertTrue(runtime(given = mapOf("CIRIS_BACKEND_BY_LAUNCHER" to "")).startServer().isSuccess)
        assertEquals(1, starts().size)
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

    /** The refusal used to be looked for at the start of a round only: in the middle of one it was read as a death. */
    @Test
    fun aRefusalWhileAQuestionIsOutIsNoDeathAndTheHoldersNodeIsUsed() = runBlocking<Unit> {
        val mark = File(home, "refused-when-asked").apply { writeText("silent") }
        val r = runtime()
        val asked = async(Dispatchers.IO) { r.startServer() }
        while (starts().isEmpty() || alive(starts().first())) delay(10)
        delay(3_000)
        assertEquals(1, starts().size, "a held home was started in again: ${starts()}")
        assertNull(r.hostEnded())
        // The one that holds the home begins to answer.
        mark.delete(); File(home, "locked").createNewFile()
        val holder = ProcessBuilder(File(bin, "ciris-server").path, "--home", home.path).start()
        try {
            assertTrue(asked.await().isSuccess)
            assertEquals(holder.pid(), serving())
            assertNull(r.startedPid, "it is not this app's")
            assertEquals(2, starts().size, "the refused one and the holder: ${starts()}")
        } finally {
            holder.destroyForcibly()
        }
    }

    @Test
    fun anAnswerThatComesAfterTheRefusalIsAskedWhoseItIs() = runBlocking<Unit> {
        File(home, "refused-when-asked").writeText("a stranger answers")
        val r = runtime()
        val asked = async(Dispatchers.IO) { r.startServer() }
        while (starts().isEmpty() || alive(starts().first())) delay(10)
        delay(3_000)
        assertTrue(asked.isActive, "what answered was used without asking whose node it is")
        assertEquals(1, starts().size)
        r.shutdown()
        assertTrue(asked.await().isFailure)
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
