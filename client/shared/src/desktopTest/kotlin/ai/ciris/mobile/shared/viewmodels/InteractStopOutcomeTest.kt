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

/**
 * The Stop-everything sheet's answer: [InteractViewModel.stopOutcome] is true
 * only when the node took the request, false on a refusal or an unreachable
 * node, and null again before every new press and whenever the sheet is opened.
 */
class InteractStopOutcomeTest {

    /**
     * Answers the shutdown route with [status] for the first [fails] calls, 200 after. [health], when set, is the
     * cognitive state `/v1/system/health` answers with; null leaves health unserved (404), as a stopped process is.
     */
    private class Node(private val fails: Int, private val failStatus: Int, private val delayMs: Long = 0, private val health: String? = null, private val healthBody: String? = null, @Volatile var healthStatus: Int = 404) {
        val calls = AtomicInteger()
        val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex ->
                ex.requestBody.use { it.readBytes() }
                if (delayMs > 0) Thread.sleep(delayMs)
                val path = ex.requestURI.path
                val (status, out) = when {
                    path == "/v1/system/health" && healthBody != null -> 200 to healthBody
                    path == "/v1/system/health" && health != null -> 200 to """{"data":{"status":"healthy","cognitive_state":"$health"}}"""
                    path == "/v1/system/health" -> healthStatus to """{"detail":"no"}"""
                    path != "/v1/system/shutdown" -> 404 to """{"detail":"no"}"""
                    calls.incrementAndGet() > fails -> 200 to """{"data":{"status":"ok"}}"""
                    else -> failStatus to """{"detail":"no"}"""
                }
                val bytes = out.toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(status, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
            start()
        }
        val url get() = "http://127.0.0.1:${server.address.port}"
    }

    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setUp() = Dispatchers.setMain(Dispatchers.Unconfined)
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private suspend fun InteractViewModel.outcome(): StopOutcome =
        withContext(Dispatchers.Default) { withTimeout(15_000) { stopOutcome.first { it != null && it != StopOutcome.SENDING && it != StopOutcome.SENT }!! } }

    private fun InteractViewModel.fast() = also { stopRereadMs = 1_500; stopRereadEveryMs = 100 }

    // csd-case: CSD-145 health=failed
    @Test
    fun anAcceptedStopWhoseHealthGoesUnansweredIsStopped() = runBlocking {
        val node = Node(fails = 0, failStatus = 500)
        try {
            val vm = InteractViewModel(CIRISApiClient(node.url, "tok")).fast().also { made += it }
            assertNull(vm.stopOutcome.value)
            vm.shutdown(emergency = true)
            assertEquals(StopOutcome.STOPPED, vm.outcome())
        } finally { node.server.stop(0) }
    }

    /**
     * A read that finds nobody can take longer than there is time for (10 s for one that hangs). It said "still running"
     * then, of an assistant that had stopped: the one thing the last read had not found.
     */
    @Test
    fun aReadThatFoundNobodyIsNeverSaidToBeStillRunningHoweverLongItTook() = runBlocking {
        for (gone in listOf(null, """{"data":{"status":"healthy","agent":{"folded":true,"reachable":false}}}""")) {
            val node = Node(fails = 0, failStatus = 500, delayMs = 400, healthBody = gone)
            try {
                val vm = InteractViewModel(CIRISApiClient(node.url, "tok")).also { made += it }
                vm.stopRereadMs = 100; vm.stopRereadEveryMs = 10
                vm.shutdown(emergency = true)
                assertEquals(StopOutcome.STOPPED, vm.outcome(), "health: $gone")
            } finally { node.server.stop(0) }
        }
    }

    /** What failed on this side, or was refused to this person, is no sign of a stop, and not that it runs either. */
    @Test
    fun whatTellsNothingIsNeverAStopNorThatItRuns() = runBlocking {
        for (status in listOf(401, 403, 423, 429)) {
            val node = Node(fails = 0, failStatus = 500, healthStatus = status)
            try {
                val vm = InteractViewModel(CIRISApiClient(node.url, "tok")).also { made += it }
                vm.stopRereadMs = 100; vm.stopRereadEveryMs = 10
                vm.shutdown(emergency = true)
                assertEquals(StopOutcome.UNCLEAR, vm.outcome(), "health answers $status")
                // Asked again, only the health is asked.
                node.healthStatus = 404
                vm.checkStopAgain()
                assertEquals(StopOutcome.STOPPED, vm.outcome(), "$status, and then nobody")
                assertEquals(1, node.calls.get(), "the stop itself is sent once")
            } finally { node.server.stop(0); ai.ciris.mobile.shared.api.AgentRateGovernor.resetForTests() }
        }
    }

    @Test
    fun whatOneReadSays() {
        val here = "http://127.0.0.1:4243"; val far = "https://cabin.example:4243"
        fun answered(status: Int) = ai.ciris.mobile.shared.api.AnsweredError.of("m", status, "", carriedSession = true)
        val offline = java.net.UnknownHostException("cabin.example")
        val refused = java.net.ConnectException("Connection refused")
        val hangs = java.net.SocketTimeoutException("timeout")
        for ((e, address, says) in listOf(
            Triple(refused, here, StopEvidence.NOBODY), Triple(hangs, here, StopEvidence.NOBODY),
            Triple(answered(404), here, StopEvidence.NOBODY), Triple(answered(502), here, StopEvidence.NOBODY),
            Triple(answered(401), here, StopEvidence.NOTHING), Triple(answered(429), here, StopEvidence.NOTHING),
            Triple(kotlinx.serialization.SerializationException("not json"), here, StopEvidence.NOTHING),
            // Another device: no network here says nothing of it.
            Triple(offline, far, StopEvidence.NOTHING), Triple(hangs, far, StopEvidence.NOTHING), Triple(java.net.NoRouteToHostException("No route to host"), far, StopEvidence.NOTHING),
            Triple(refused, far, StopEvidence.NOBODY), Triple(RuntimeException("wrapped", refused), far, StopEvidence.NOBODY), Triple(answered(502), far, StopEvidence.NOBODY),
        )) assertEquals(says, evidenceOf(e, address), "$e at $address")
    }

    /** A second press, or one of the sheet opened anew, asks the assistant to stop once more and nothing else changes. */
    @Test
    fun aPressWhileItIsBeingCheckedDoesNoHarm() = runBlocking {
        val node = Node(fails = 0, failStatus = 500, health = "SHUTDOWN", delayMs = 150)
        try {
            val vm = InteractViewModel(CIRISApiClient(node.url, "tok")).fast().also { made += it }
            vm.shutdown(emergency = true)
            vm.shutdown(emergency = true)
            assertEquals(StopOutcome.STOPPED, vm.outcome())
            vm.checkStopAgain()
            assertEquals(StopOutcome.STOPPED, vm.stopOutcome.value, "what is known isn't asked again")
        } finally { node.server.stop(0) }
    }

    // csd-case: CSD-145 health=ok
    @Test
    fun anAcceptedStopWhoseHealthSaysShutdownIsStopped() = runBlocking {
        val node = Node(fails = 0, failStatus = 500, health = "SHUTDOWN")
        try {
            val vm = InteractViewModel(CIRISApiClient(node.url, "tok")).fast().also { made += it }
            vm.shutdown(emergency = true)
            assertEquals(StopOutcome.STOPPED, vm.outcome())
        } finally { node.server.stop(0) }
    }

    // A separate node process outlives its assistant (CIRISServer 0.7.4): the node answers and says its
    // folded assistant does not. That is stopped, not still running.
    // csd-case: CSD-145 health=ok
    @Test
    fun anAcceptedStopWhoseNodeSaysTheAssistantIsGoneIsStopped() = runBlocking {
        val node = Node(fails = 0, failStatus = 500, healthBody = """{"data":{"status":"healthy","agent":{"folded":true,"reachable":false}}}""")
        try {
            val vm = InteractViewModel(CIRISApiClient(node.url, "tok")).fast().also { made += it }
            vm.shutdown(emergency = true)
            assertEquals(StopOutcome.STOPPED, vm.outcome())
        } finally { node.server.stop(0) }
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
        } finally { node.server.stop(0) }
    }

    // csd-case: CSD-145 health=ok
    @Test
    fun anAcceptedStopWhoseHealthStillAnswersIsStillRunning() = runBlocking {
        val node = Node(fails = 0, failStatus = 500, health = "WORK")
        try {
            val vm = InteractViewModel(CIRISApiClient(node.url, "tok")).fast().also { made += it }
            vm.shutdown(emergency = true)
            assertEquals(StopOutcome.STILL_RUNNING, vm.outcome())
        } finally { node.server.stop(0) }
    }

    @Test
    fun aRefusalIsNotSent() = runBlocking {
        val node = Node(fails = 99, failStatus = 403)
        try {
            val vm = InteractViewModel(CIRISApiClient(node.url, "tok")).also { made += it }
            vm.shutdown(emergency = true)
            assertEquals(StopOutcome.NOT_CONFIRMED, vm.outcome())
        } finally { node.server.stop(0) }
    }

    @Test
    fun anUnreachableNodeIsNotSent() = runBlocking {
        val vm = InteractViewModel(CIRISApiClient("http://127.0.0.1:9", "tok")).also { made += it }
        vm.shutdown(emergency = true)
        assertEquals(StopOutcome.NOT_CONFIRMED, vm.outcome())
    }

    @Test
    fun anOldAnswerIsNeverShownForANewPress() = runBlocking {
        val node = Node(fails = 0, failStatus = 500)
        try {
            val vm = InteractViewModel(CIRISApiClient(node.url, "tok")).also { made += it }
            vm.fast()
            vm.shutdown(emergency = true)
            assertEquals(StopOutcome.STOPPED, vm.outcome())
            vm.clearStopOutcome() // the sheet is opened again
            assertNull(vm.stopOutcome.value)
        } finally { node.server.stop(0) }
    }

    @Test
    fun aServerErrorIsNotConfirmed() = runBlocking {
        for (status in listOf(401, 500)) {
            val node = Node(fails = 99, failStatus = status)
            try {
                val vm = InteractViewModel(CIRISApiClient(node.url, "tok")).also { made += it }
                vm.shutdown(emergency = true)
                assertEquals(StopOutcome.NOT_CONFIRMED, vm.outcome(), "status $status")
            } finally { node.server.stop(0) }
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
        } finally { node.server.stop(0) }
    }
}
