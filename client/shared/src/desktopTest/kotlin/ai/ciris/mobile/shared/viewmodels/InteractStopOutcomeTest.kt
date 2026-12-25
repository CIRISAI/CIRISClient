package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import androidx.lifecycle.ViewModel
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The Stop-everything sheet's answer: [InteractViewModel.stopOutcome] is true
 * only when the node took the request, false on a refusal or an unreachable
 * node, and null again before every new press and whenever the sheet is opened.
 */
class InteractStopOutcomeTest {

    /**
     * Answers the shutdown route with [status] for the first [fails] calls, 200 after. [health], when set, is the
     * cognitive state `/v1/system/health` answers with; null answers [healthStatus]. [ends]: the process goes once it has
     * taken the stop, and its port refuses. [conditions] is what a route passed on to the assistant answers.
     */
    private class Node(private val fails: Int, private val failStatus: Int, private val delayMs: Long = 0, private val health: String? = null, private val healthBody: String? = null, @Volatile var healthStatus: Int = 404, private val ends: Boolean = false, @Volatile var conditions: Pair<Int, String> = 404 to "") {
        val calls = AtomicInteger()
        @Volatile var asked: String? = null
        val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex ->
                val body = ex.requestBody.use { it.readBytes() }.decodeToString()
                if (delayMs > 0) Thread.sleep(delayMs)
                val path = ex.requestURI.path
                if (path == "/v1/system/shutdown") asked = body
                val (status, out) = when {
                    path == "/v1/system/health" && healthBody != null -> 200 to healthBody
                    path == "/v1/system/health" && health != null -> 200 to """{"data":{"status":"healthy","cognitive_state":"$health"}}"""
                    path == "/v1/system/health" -> healthStatus to """{"detail":"no"}"""
                    path == "/v1/agent/conditions" -> conditions
                    path != "/v1/system/shutdown" -> 404 to """{"detail":"no"}"""
                    calls.incrementAndGet() > fails -> 200 to """{"data":{"status":"ok"}}"""
                    else -> failStatus to """{"detail":"no"}"""
                }
                val bytes = out.toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(status, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
                if (ends && path == "/v1/system/shutdown") goes()
            }
            start()
        }
        val url = "http://127.0.0.1:${server.address.port}"
        private val gone = java.util.concurrent.atomic.AtomicBoolean()
        fun goes() { if (gone.compareAndSet(false, true)) kotlin.concurrent.thread { server.stop(0) } }
    }

    private val unreachable = """{"data":{"status":"healthy","agent":{"folded":true,"reachable":false}}}"""
    /** `src/proxy.rs`, agent_not_answering. */
    private val notAnswering = 502 to """{"error":"The AI assistant on this device isn't answering right now.","reason_id":"proxy.agent_not_answering"}"""

    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setUp() = Dispatchers.setMain(Dispatchers.Unconfined)
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private suspend fun InteractViewModel.outcome(): StopOutcome =
        withContext(Dispatchers.Default) { withTimeout(15_000) { stopOutcome.first { it != null && it != StopOutcome.SENDING && it != StopOutcome.SENT }!! } }

    private fun InteractViewModel.fast() = also { stopRereadMs = 1_500; stopRereadEveryMs = 100; stopApartMs = 300 }

    // csd-case: CSD-145 health=failed
    @Test
    fun anAcceptedStopWhosePortThenRefusesIsStopped() = runBlocking {
        val node = Node(fails = 0, failStatus = 500, ends = true)
        try {
            val vm = InteractViewModel(CIRISApiClient(node.url, "tok")).fast().also { made += it }
            assertNull(vm.stopOutcome.value)
            vm.shutdown(emergency = true)
            assertEquals(StopOutcome.STOPPED, vm.outcome())
        } finally { node.goes() }
    }

    /**
     * A read that finds nobody can take longer than there is time for. It said "still running" then, of an assistant that
     * had stopped: the one thing the last read had not found.
     */
    @Test
    fun aReadThatFoundNobodyIsNeverSaidToBeStillRunningHoweverLongItTook() = runBlocking {
        val node = Node(fails = 0, failStatus = 500, delayMs = 400, healthBody = unreachable, conditions = notAnswering)
        try {
            val vm = InteractViewModel(CIRISApiClient(node.url, "tok")).also { made += it }
            vm.stopRereadMs = 100; vm.stopRereadEveryMs = 10; vm.stopApartMs = 50
            vm.shutdown(emergency = true)
            assertEquals(StopOutcome.STOPPED, vm.outcome())
        } finally { node.goes() }
    }

    /** What failed on this side, was refused to this person, or came from something that runs: neither a stop nor that it runs. */
    @Test
    fun whatTellsNothingIsNeverAStopNorThatItRuns() = runBlocking {
        for (status in listOf(401, 403, 404, 423, 429, 500, 502, 503, 504)) {
            val node = Node(fails = 0, failStatus = 500, healthStatus = status)
            try {
                val vm = InteractViewModel(CIRISApiClient(node.url, "tok")).also { made += it }
                vm.stopRereadMs = 100; vm.stopRereadEveryMs = 10; vm.stopApartMs = 50
                vm.shutdown(emergency = true)
                assertEquals(StopOutcome.UNCLEAR, vm.outcome(), "health answers $status")
                // Asked again, only the health is asked.
                ai.ciris.mobile.shared.api.AgentRateGovernor.resetForTests()
                node.goes()
                vm.checkStopAgain()
                assertEquals(StopOutcome.STOPPED, vm.outcome(), "$status, and then nobody")
                assertEquals(1, node.calls.get(), "the stop itself is sent once")
            } finally { node.goes(); ai.ciris.mobile.shared.api.AgentRateGovernor.resetForTests() }
        }
    }

    /** The device says "not reachable" of an assistant that answers it with an error, too: then the assistant is asked. */
    // csd-case: CSD-145 health=ok
    @Test
    fun notReachableIsAskedOfTheAssistantItself() = runBlocking {
        for ((answer, says) in listOf(
            notAnswering to StopOutcome.STOPPED,
            (200 to """{"revision":1,"conditions":[]}""") to StopOutcome.STILL_RUNNING,
            (500 to """{"detail":"no"}""") to StopOutcome.UNCLEAR,
            (503 to """{"detail":"Runtime not available"}""") to StopOutcome.UNCLEAR,
            // The assistant answered and the device couldn't pass it on: it runs, or did.
            (502 to """{"error":"no","reason_id":"proxy.agent_answer_not_passed"}""") to StopOutcome.UNCLEAR,
            (502 to "upstream") to StopOutcome.UNCLEAR,
            (404 to """{"detail":"Not Found"}""") to StopOutcome.UNCLEAR,
        )) {
            val node = Node(fails = 0, failStatus = 500, healthBody = unreachable, conditions = answer)
            try {
                val vm = InteractViewModel(CIRISApiClient(node.url, "tok")).also { made += it }
                vm.stopRereadMs = 100; vm.stopRereadEveryMs = 10; vm.stopApartMs = 50
                vm.shutdown(emergency = true)
                assertEquals(says, vm.outcome(), "$answer")
            } finally { node.goes() }
        }
    }

    /** Asks as the app does, on a clock of its own, from [first] on; gives what it said and when. */
    private fun onAClock(first: Long, reads: (at: Long) -> StopEvidence): Pair<StopOutcome, Long> {
        var said: Pair<StopOutcome, Long>? = null
        kotlinx.coroutines.test.runTest {
            kotlinx.coroutines.delay(first)
            val what = whatBecameOfTheStop(within = STOP_ASKED_FOR_MS, every = 1_000, apart = STOP_REFUSALS_APART_MS, now = { testScheduler.currentTime }) { reads(testScheduler.currentTime) }
            said = what to testScheduler.currentTime
        }
        return said!!
    }

    /** One run as it was measured (CSD-145 section 2.1), in ms after the stop. */
    private class Measured(val name: String, val shutdownFrom: Long?, val portRefuses: Long, val drops: Long, val ends: Long)

    private val measured = listOf(
        Measured("not forced, idle", 100, 5_200, 5_500, 6_500),
        Measured("forced, idle", null, 2_300, 2_600, 3_400),
        Measured("forced, thinking with a slow model", null, 4_400, 4_900, 6_400),
    )

    /** Whenever the app begins to ask, "stopped" is not said before the process has ended, and it is said. */
    @Test
    fun stoppedIsNotSaidBeforeTheProcessHasEnded() {
        for (m in measured) for (first in 0L..6_400L step 50) {
            fun runs(at: Long) = if (m.shutdownFrom != null && at >= m.shutdownFrom) StopEvidence.ENDING else StopEvidence.ANSWERS
            val embedded = onAClock(first) { at -> if (at < m.portRefuses) runs(at) else StopEvidence.NOBODY }
            assertEquals(StopOutcome.STOPPED, embedded.first, "${m.name}, from $first")
            assertTrue(embedded.second >= m.ends, "${m.name}: asked from $first, said at ${embedded.second}")
            // A device that outlives it: the assistant takes the connection and drops it, and then it is gone.
            val outlived = onAClock(first) { at -> if (at < m.drops) runs(at) else if (at < m.ends) StopEvidence.NOTHING else StopEvidence.NOBODY }
            assertEquals(StopOutcome.STOPPED, outlived.first, "${m.name}, from $first")
            assertTrue(outlived.second >= m.ends, "${m.name}: asked from $first, said at ${outlived.second}")
        }
    }

    /** A slow device: it works on for twelve seconds, and only then its port refuses. */
    @Test
    fun aSlowDeviceIsWaitedFor() {
        val (what, at) = onAClock(0) { t -> if (t < 12_000) StopEvidence.ANSWERS else StopEvidence.NOBODY }
        assertEquals(StopOutcome.STOPPED, what)
        assertTrue(at in 17_000..18_000, "$at")
        // While it answers, nothing is said before the time is up.
        assertEquals(StopOutcome.STILL_RUNNING to STOP_ASKED_FOR_MS, onAClock(0) { StopEvidence.ANSWERS })
    }

    @Test
    fun anAnswerOrOneThatTellsNothingBetweenTwoRefusalsBeginsAnew() {
        for (between in listOf(StopEvidence.NOTHING, StopEvidence.ANSWERS, StopEvidence.ENDING)) {
            val (what, at) = onAClock(0) { t -> if (t in 2_000..2_999) between else StopEvidence.NOBODY }
            assertEquals(StopOutcome.STOPPED to 3_000L + STOP_REFUSALS_APART_MS, what to at, "$between at 2 s")
        }
    }

    @Test
    fun whatAFailedReadSays() {
        val refused = java.net.ConnectException("Connection refused")
        for ((e, says) in listOf(
            refused to StopEvidence.NOBODY, RuntimeException("wrapped", refused) to StopEvidence.NOBODY,
            RuntimeException("Error Domain=NSURLErrorDomain Code=-1004 \"Could not connect to the server.\"") to StopEvidence.NOBODY,
            // It hangs: something holds the port, or the way there is slow.
            java.net.SocketTimeoutException("timeout") to StopEvidence.NOTHING,
            io.ktor.client.plugins.HttpRequestTimeoutException("http://127.0.0.1:4243/v1/system/health", 2_500) to StopEvidence.NOTHING,
            // Taken and dropped without an answer: somebody took it.
            java.io.EOFException("unexpected end of stream on http://127.0.0.1:4243/...") to StopEvidence.NOTHING,
            java.net.SocketException("Connection reset") to StopEvidence.NOTHING,
            java.io.IOException("Failed to parse HTTP response: the server prematurely closed the connection") to StopEvidence.NOTHING,
            java.net.UnknownHostException("cabin.example") to StopEvidence.NOTHING,
            java.net.NoRouteToHostException("No route to host") to StopEvidence.NOTHING,
            RuntimeException("Error Domain=NSURLErrorDomain Code=-1009 \"offline\"") to StopEvidence.NOTHING,
            kotlinx.serialization.SerializationException("not json") to StopEvidence.NOTHING,
            ai.ciris.mobile.shared.api.AgentRateLimitedException(1) to StopEvidence.NOTHING,
        )) assertEquals(says, evidenceOf(e), "$e")
    }

    @Test
    fun aDeviceThatSaysNothingOfAnAssistantTellsNothingOfIt() {
        fun read(data: String) = evidenceOf(ai.ciris.mobile.shared.api.parseNodeHealth("""{"data":{"status":"ok",$data}}"""))
        assertEquals(StopEvidence.NOTHING, read(""""agent":{"folded":false,"reachable":false}"""))
        assertEquals(StopEvidence.ANSWERS, read(""""agent":{"folded":true,"reachable":true}"""))
        // Held by its owner's stop, the assistant leaves its state out: it answers all the same.
        assertEquals(StopEvidence.ANSWERS, read(""""role":"agent","cognitive_state":null"""))
        assertNull(read(""""agent":{"folded":true,"reachable":false}"""))
    }

    /** A second press, or one of the sheet opened anew, asks the assistant to stop once more and nothing else changes. */
    @Test
    fun aPressWhileItIsBeingCheckedDoesNoHarm() = runBlocking {
        val node = Node(fails = 0, failStatus = 500, ends = true, delayMs = 150)
        try {
            val vm = InteractViewModel(CIRISApiClient(node.url, "tok")).fast().also { made += it }
            vm.shutdown(emergency = true)
            vm.shutdown(emergency = true)
            assertEquals(StopOutcome.STOPPED, vm.outcome())
            vm.checkStopAgain()
            assertEquals(StopOutcome.STOPPED, vm.stopOutcome.value, "what is known isn't asked again")
            // The sheet opened anew, long after: the assistant is gone, and that is what it says.
            vm.clearStopOutcome()
            vm.shutdown(emergency = true)
            assertEquals(StopOutcome.STOPPED, vm.outcome())
        } finally { node.goes() }
    }

    /** The second of two quick presses is dropped by a device that is going, while the answer to the first is still on its way. */
    @Test
    fun aSecondPressThatIsDroppedWaitsForTheAnswerToTheFirst() = runBlocking {
        val calls = AtomicInteger()
        val dropped = java.util.concurrent.CountDownLatch(1)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = java.util.concurrent.Executors.newCachedThreadPool()
        server.createContext("/") { ex ->
            ex.requestBody.use { it.readBytes() }
            if (ex.requestURI.path == "/v1/system/shutdown" && calls.incrementAndGet() == 1) {
                dropped.await(10, java.util.concurrent.TimeUnit.SECONDS)
                Thread.sleep(400)
                val bytes = """{"data":{"status":"ok"}}""".toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
                kotlin.concurrent.thread { server.stop(0) }
            } else {
                ex.close() // taken, and dropped without an answer
                if (ex.requestURI.path == "/v1/system/shutdown") dropped.countDown()
            }
        }
        server.start()
        try {
            val vm = InteractViewModel(CIRISApiClient("http://127.0.0.1:${server.address.port}", "tok")).fast().also { made += it }
            vm.shutdown(emergency = true)
            withContext(Dispatchers.Default) { withTimeout(10_000) { while (calls.get() < 1) kotlinx.coroutines.delay(5) } }
            vm.shutdown(emergency = true)
            assertEquals(StopOutcome.STOPPED, vm.outcome())
        } finally { server.stop(0); (server.executor as java.util.concurrent.ExecutorService).shutdownNow() }
    }

    /** SHUTDOWN says that it is ending, not that it has ended. */
    // csd-case: CSD-145 health=ok
    @Test
    fun anAssistantThatIsShuttingDownHasNotStoppedYet() = runBlocking {
        val node = Node(fails = 0, failStatus = 500, health = "SHUTDOWN")
        try {
            val vm = InteractViewModel(CIRISApiClient(node.url, "tok")).fast().also { made += it }
            vm.shutdown(emergency = true)
            assertEquals(StopOutcome.STILL_ENDING, vm.outcome())
            node.goes()
            vm.checkStopAgain()
            assertEquals(StopOutcome.STOPPED, vm.outcome())
            assertEquals(1, node.calls.get(), "the stop itself is sent once")
        } finally { node.goes() }
    }

    /** The stop for everything is the one that leaves nothing to discuss. */
    @Test
    fun theStopForEverythingIsForced() = runBlocking {
        val node = Node(fails = 0, failStatus = 500, ends = true)
        try {
            val vm = InteractViewModel(CIRISApiClient(node.url, "tok")).fast().also { made += it }
            vm.shutdown(emergency = true)
            assertEquals(StopOutcome.STOPPED, vm.outcome())
            val sent = kotlinx.serialization.json.Json.parseToJsonElement(node.asked!!) as kotlinx.serialization.json.JsonObject
            assertEquals("true", sent["force"].toString())
            assertEquals("true", sent["confirm"].toString())
        } finally { node.goes() }
    }

    /** No control anywhere asks for a shutdown without force: a person who presses one means a stop. */
    @Test
    fun nothingInTheAppAsksForAShutdownWithoutForce() {
        val root = listOf("src/commonMain/kotlin", "shared/src/commonMain/kotlin", "client/shared/src/commonMain/kotlin").map { java.io.File(it) }.first { it.exists() }
        val sources = root.walkTopDown().filter { it.extension == "kt" }.associate { it.name to it.readText() }
        assertEquals(setOf("CIRISApiClient.kt", "CIRISApiClientProtocol.kt", "InteractViewModel.kt"), sources.filterValues { "initiateShutdown(" in it }.keys)
        val call = Regex("""\b[iI]nteractViewModel\.shutdown\(([^)]*)\)|\bviewModel\.shutdown\(([^)]*)\)""")
        val calls = sources.flatMap { (f, s) -> call.findAll(s).map { f to it.groupValues.drop(1).joinToString("") } }
        assertEquals(listOf("CIRISApp.kt" to "emergency = true"), calls)
    }

    // A separate node process outlives its assistant (CIRISServer 0.7.4): the node answers and says its
    // folded assistant does not. That is stopped, not still running.
    // csd-case: CSD-145 health=ok
    @Test
    fun anAcceptedStopWhoseNodeSaysTheAssistantIsGoneIsStopped() = runBlocking {
        val node = Node(fails = 0, failStatus = 500, healthBody = unreachable, conditions = notAnswering)
        try {
            val vm = InteractViewModel(CIRISApiClient(node.url, "tok")).fast().also { made += it }
            vm.shutdown(emergency = true)
            assertEquals(StopOutcome.STOPPED, vm.outcome())
        } finally { node.goes() }
    }

    // A node with its assistant answering is still running.
    // csd-case: CSD-145 health=ok
    @Test
    fun anAcceptedStopWhoseNodeSaysTheAssistantAnswersIsStillRunning() = runBlocking {
        val node = Node(fails = 0, failStatus = 500, healthBody = """{"data":{"status":"healthy","cognitive_state":"WORK","agent":{"folded":true,"reachable":true}}}""")
        try {
            val vm = InteractViewModel(CIRISApiClient(node.url, "tok")).fast().also { made += it }
            vm.shutdown(emergency = true)
            assertEquals(StopOutcome.STILL_RUNNING, vm.outcome())
        } finally { node.goes() }
    }

    // csd-case: CSD-145 health=ok
    @Test
    fun anAcceptedStopWhoseHealthStillAnswersIsStillRunning() = runBlocking {
        val node = Node(fails = 0, failStatus = 500, health = "WORK")
        try {
            val vm = InteractViewModel(CIRISApiClient(node.url, "tok")).fast().also { made += it }
            vm.shutdown(emergency = true)
            assertEquals(StopOutcome.STILL_RUNNING, vm.outcome())
        } finally { node.goes() }
    }

    @Test
    fun aRefusalIsNotSent() = runBlocking {
        val node = Node(fails = 99, failStatus = 403)
        try {
            val vm = InteractViewModel(CIRISApiClient(node.url, "tok")).also { made += it }
            vm.shutdown(emergency = true)
            assertEquals(StopOutcome.NOT_CONFIRMED, vm.outcome())
        } finally { node.goes() }
    }

    @Test
    fun anUnreachableNodeIsNotSent() = runBlocking {
        val vm = InteractViewModel(CIRISApiClient("http://127.0.0.1:9", "tok")).also { made += it }
        vm.shutdown(emergency = true)
        assertEquals(StopOutcome.NOT_CONFIRMED, vm.outcome())
    }

    @Test
    fun anOldAnswerIsNeverShownForANewPress() = runBlocking {
        val node = Node(fails = 0, failStatus = 500, ends = true)
        try {
            val vm = InteractViewModel(CIRISApiClient(node.url, "tok")).also { made += it }
            vm.fast()
            vm.shutdown(emergency = true)
            assertEquals(StopOutcome.STOPPED, vm.outcome())
            vm.clearStopOutcome() // the sheet is opened again
            assertNull(vm.stopOutcome.value)
        } finally { node.goes() }
    }

    @Test
    fun aServerErrorIsNotConfirmed() = runBlocking {
        for (status in listOf(401, 500)) {
            val node = Node(fails = 99, failStatus = status)
            try {
                val vm = InteractViewModel(CIRISApiClient(node.url, "tok")).also { made += it }
                vm.shutdown(emergency = true)
                assertEquals(StopOutcome.NOT_CONFIRMED, vm.outcome(), "status $status")
            } finally { node.goes() }
        }
    }

    @Test
    fun aLateAnswerNeverLandsInAReopenedSheet() = runBlocking {
        val node = Node(fails = 0, failStatus = 500, delayMs = 700)
        try {
            val vm = InteractViewModel(CIRISApiClient(node.url, "tok")).also { made += it }
            vm.shutdown(emergency = true)
            assertEquals(StopOutcome.SENDING, vm.stopOutcome.value)
            vm.clearStopOutcome() // cancelled and reopened while the call is out
            withContext(Dispatchers.Default) { kotlinx.coroutines.delay(2_000) }
            assertNull(vm.stopOutcome.value)
        } finally { node.goes() }
    }
}
