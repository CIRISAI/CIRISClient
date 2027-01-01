package ai.ciris.mobile.shared.platform

import ai.ciris.mobile.shared.api.AgentRateGovernor
import ai.ciris.mobile.shared.api.CIRISApiClient
import io.ktor.client.engine.HttpClientEngineBase
import io.ktor.client.engine.HttpClientEngineCapability
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.engine.callContext
import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.Headers
import io.ktor.http.HttpProtocolVersion
import io.ktor.http.HttpStatusCode
import io.ktor.util.date.GMTDate
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.InternalAPI
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * **The client sleeps when the node sleeps** (CSD-149 §2). A backgrounded
 * Android phone (client 0.6.10) kept calling its sleeping node ~22 times a
 * minute, then timed out against the frozen process until Android killed the
 * app for CPU use. These run [AppVisibility] and the real [CIRISApiClient]
 * (its generated APIs, `agentHttpClient` and `federationHttpClient`) against
 * an in-process fake node on virtual time, and count what reaches it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AppVisibilityTest {

    @AfterTest fun tearDown() {
        AppVisibility.resetForTests()
        AgentRateGovernor.clock = { kotlinx.datetime.Clock.System.now().toEpochMilliseconds() }
    }

    /** A wake starts the app's process with no screen: requests may go there, and yet nobody sees anything. */
    @Test fun aProcessWithNoScreenIsNotOnScreen() {
        AppVisibility.resetForTests()
        assertTrue(AppVisibility.state.value.visible, "requests of a starting app go at once")
        assertFalse(AppVisibility.isOnScreen(), "nobody said that a screen is there")
        AppVisibility.reportForeground()
        assertTrue(AppVisibility.isOnScreen())
        AppVisibility.reportBackground()
        assertFalse(AppVisibility.isOnScreen())
    }

    /** A node that answers every request at once and counts it. */
    private class FakeNode(private val dispatcherOverride: CoroutineDispatcher) {
        val url = "http://fake-node.test:8080"
        val paths = mutableListOf<String>()

        val engine = object : HttpClientEngineBase("fake-sleeping-node") {
            override val config = HttpClientEngineConfig()
            override val dispatcher: CoroutineDispatcher get() = dispatcherOverride
            override val supportedCapabilities: Set<HttpClientEngineCapability<*>> = setOf(HttpTimeoutCapability)

            @OptIn(InternalAPI::class)
            override suspend fun execute(data: HttpRequestData): HttpResponseData {
                paths += data.url.encodedPath
                val headers = Headers.build { append("Content-Type", "application/json") }
                return HttpResponseData(
                    HttpStatusCode.OK, GMTDate(), headers, HttpProtocolVersion.HTTP_1_1,
                    ByteReadChannel("""{"data":{}}""".encodeToByteArray()), callContext(),
                )
            }
        }
    }

    /** A gated app (Android or iOS) on virtual time, and a client of [FakeNode]. */
    private fun gatedTest(block: suspend TestScope.(FakeNode, CIRISApiClient) -> Unit) = runTest {
        // Governors are process-wide: none built on virtual time may reach another test.
        AgentRateGovernor.resetForTests()
        AppVisibility.resetForTests(clock = { testScheduler.currentTime }, enforced = true)
        AgentRateGovernor.clock = { testScheduler.currentTime }
        val node = FakeNode(StandardTestDispatcher(testScheduler))
        try {
            block(node, CIRISApiClient(node.url, "tok", node.engine))
        } finally {
            AgentRateGovernor.resetForTests()
        }
    }

    @Test
    fun aVisibleAppSendsAtOnce() = gatedTest { node, api ->
        val read = async { runCatching { api.getSystemHealth() } }
        runCurrent()
        assertTrue(read.isCompleted, "a visible app's request waited")
        assertEquals(1, node.paths.size)
    }

    @Test
    fun withinTheGraceARequestStillGoes() = gatedTest { node, api ->
        AppVisibility.reportBackground()
        advanceTimeBy(AppVisibility.GRACE_MS - 1_000)
        val read = async { runCatching { api.getSystemHealth() } }
        runCurrent()
        assertTrue(read.isCompleted, "a request inside the 30 s grace (an OAuth or purchase callback) waited")
        assertEquals(1, node.paths.size)
    }

    @Test
    fun pastTheGraceARequestWaitsAndGoesOnReturn() = gatedTest { node, api ->
        AppVisibility.reportBackground()
        advanceTimeBy(AppVisibility.GRACE_MS + 1_000)
        val read = async { runCatching { api.getSystemHealth() } }
        advanceTimeBy(10 * 60_000)
        assertFalse(read.isCompleted, "a request past the grace went (or timed out) with the app in the background")
        assertEquals(0, node.paths.size, "the node was sent ${node.paths}")
        AppVisibility.reportForeground()
        runCurrent()
        assertTrue(read.isCompleted, "the waiting request did not go when the app returned")
        assertTrue(read.await().isSuccess, "the waiting request failed instead of going: ${read.await()}")
        assertEquals(1, node.paths.size)
    }

    @Test
    fun aLiveCallKeepsTheGateOpenAndItsEndRestartsTheGrace() = gatedTest { node, api ->
        val call = Any()
        AppVisibility.reportBackground()
        AppVisibility.hold(call, true)
        advanceTimeBy(5 * 60_000)
        val during = async { runCatching { api.getSystemHealth() } }
        runCurrent()
        assertTrue(during.isCompleted, "a request during a live call waited")
        // The call ends in the background: the grace runs again from here, as the node's does.
        AppVisibility.hold(call, false)
        advanceTimeBy(AppVisibility.GRACE_MS - 1_000)
        val justAfter = async { runCatching { api.getSystemHealth() } }
        runCurrent()
        assertTrue(justAfter.isCompleted, "the call's leave and last reads must still go inside the grace")
        advanceTimeBy(2_000)
        val later = async { runCatching { api.getSystemHealth() } }
        runCurrent()
        assertFalse(later.isCompleted, "past the grace after the call, a request went")
        assertEquals(2, node.paths.size)
        AppVisibility.reportForeground()
        runCurrent()
        assertTrue(later.isCompleted)
    }

    @Test
    fun whereTheGateIsNotEnforcedNothingEverWaits() = gatedTest { node, api ->
        // Desktop and the browser: a window in the background is still a running app.
        AppVisibility.resetForTests(clock = { testScheduler.currentTime }, enforced = false)
        AppVisibility.reportBackground()
        advanceTimeBy(60 * 60_000)
        val read = async { runCatching { api.getSystemHealth() } }
        runCurrent()
        assertTrue(read.isCompleted, "an unenforced gate waited")
        assertEquals(1, node.paths.size)
    }

    /**
     * The phone's minute, replayed: ten screens' loops (the ones in the kill's
     * log) poll every 3 s. In the grace they go; past it, for ten minutes,
     * ZERO requests reach the node; on return every loop goes again by itself.
     */
    @Test
    fun tenPollingLoopsSendNothingWhileTheAppSleeps() = gatedTest { node, api ->
        val loops: List<suspend () -> Unit> = listOf(
            { api.getSystemStatus() },
            { api.getWAStatus() },
            { api.getSystemHealth() },
            { api.getCirisServicesStatus() },
            { api.getLlmConfig() },
            { api.getVerifyStatus() },
            { api.getMessages(20) },
            { api.getDeferrals() },
            { api.listTickets() },
            { api.listContacts(node.url) }, // federationHttpClient
        )
        loops.forEach { read ->
            backgroundScope.launch {
                while (true) {
                    runCatching { read() }
                    delay(3_000)
                }
            }
        }
        advanceTimeBy(10_000)
        assertTrue(node.paths.size >= 30, "the loops were not polling while visible: ${node.paths.size}")

        AppVisibility.reportBackground()
        advanceTimeBy(AppVisibility.GRACE_MS)
        val atGraceEnd = node.paths.size
        advanceTimeBy(10 * 60_000)
        val asleep = node.paths.size - atGraceEnd
        println("APP-VISIBILITY ten loops: ${node.paths.size} requests, $asleep in 10 min asleep")
        assertEquals(0, asleep, "requests sent while the app slept: ${node.paths.drop(atGraceEnd).groupingBy { it }.eachCount()}")

        AppVisibility.reportForeground()
        runCurrent()
        assertTrue(node.paths.size - atGraceEnd >= loops.size, "every loop's waiting request should go on return: ${node.paths.size - atGraceEnd}")
    }
}
