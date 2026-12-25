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
    private class Node(private val fails: Int, private val failStatus: Int, private val delayMs: Long = 0, private val health: String? = null, private val healthBody: String? = null) {
        val calls = AtomicInteger()
        val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex ->
                ex.requestBody.use { it.readBytes() }
                if (delayMs > 0) Thread.sleep(delayMs)
                val path = ex.requestURI.path
                val (status, out) = when {
                    path == "/v1/system/health" && healthBody != null -> 200 to healthBody
                    path == "/v1/system/health" && health != null -> 200 to """{"data":{"status":"healthy","cognitive_state":"$health"}}"""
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
