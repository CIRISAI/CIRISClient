package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AgentRateGovernor
import ai.ciris.mobile.shared.api.AgentRateLimit
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.asAgentBackground
import ai.ciris.mobile.shared.api.asAgentUser
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.request.get
import io.ktor.client.request.post
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * **The mirror counts what the agent counts** (CIRISClient#499; Eric's Samsung, agent 3.0.10,
 * 2026-12-15). The node's own routes on :4243 spent the mirror although the agent never saw
 * them, so at launch it sat under the user's reserve and every poll waited: setup/config held
 * 24 s, the reasoning stream connected 25 s in, and a capacity read held behind the reserve timed
 * out at 20 s before it was sent. The facts the agent's limiter gives are in the issue
 * (rate_limiter.py @ v3.0.10, lines 325-365); [FakeRateLimitedAgent] ports them.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AgentRateMirrorTest {

    @AfterTest fun tearDown() {
        Dispatchers.resetMain()
        AgentRateGovernor.clock = { kotlinx.datetime.Clock.System.now().toEpochMilliseconds() }
        kotlinx.coroutines.runBlocking { AgentRateGovernor.resetForTests() }
    }

    private suspend fun TestScope.agent(): FakeRateLimitedAgent {
        AgentRateGovernor.resetForTests()
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        AgentRateGovernor.clock = { testScheduler.currentTime }
        return FakeRateLimitedAgent(dispatcher, { testScheduler.currentTime })
    }

    private suspend fun FakeRateLimitedAgent.mirror() =
        AgentRateGovernor.forBaseUrl(url)!!.mirrorTokens()

    @Test
    fun theNodesOwnRoutesDoNotSpendTheUsersReserve() = runTest {
        val agent = agent()
        val screens = HttpClient(agent.engine) { install(AgentRateLimit) }
        val node = agent.url.replace(":8080", ":4243")
        // A brain route through the node: counted, and its headers come back through the proxy.
        screens.get("$node/v1/telemetry/overview")
        // The node's own reads at launch: the Accord, devices, who this is.
        repeat(80) { i -> screens.get("$node/v1/${listOf("accord/standing", "self/devices", "auth/me", "federation/peers")[i % 4]}") }
        val mirror = agent.mirror()
        assertTrue(mirror > AgentRateGovernor.USER_RESERVE + 1, "80 requests the agent never counted left the mirror at $mirror")
        assertEquals(1, agent.counted().size, "the agent counted only the brain route")
        // And so a poll goes at once.
        val sentAt = testScheduler.currentTime
        asAgentBackground { screens.get("${agent.url}/v1/setup/config") }
        assertEquals(0L, testScheduler.currentTime - sentAt, "the poll was held behind a reserve the agent never spent")
    }

    /** A port that has never carried the headers may be a proxy that drops them: its silence proves nothing. */
    @Test
    fun aPortThatNeverCarriedTheHeadersIsNotRefunded() = runTest {
        val agent = agent()
        val screens = HttpClient(agent.engine) { install(AgentRateLimit) }
        val node = agent.url.replace(":8080", ":4243")
        screens.get("${agent.url}/v1/agent/status") // the host has a limiter, said on :8080 only
        val before = agent.mirror()
        repeat(20) { screens.get("$node/v1/accord/standing") }
        assertTrue(agent.mirror() <= before - 19, "a port that never said it was counted was refunded: ${agent.mirror()} from $before")
    }

    @Test
    fun theUsersMessagesSpendTheirOwnBucketNotThePolls() = runTest {
        val agent = agent()
        val screens = HttpClient(agent.engine) { install(AgentRateLimit) }
        screens.get("${agent.url}/v1/agent/status")
        val before = agent.mirror()
        repeat(30) { asAgentUser { screens.post("${agent.url}/v1/agent/interact") } }
        assertTrue(agent.mirror() >= before, "30 messages spent the polls' mirror: ${agent.mirror()} from $before")
        // A refused message is that bucket's 429: the polls go on.
        agent.drainInteract()
        asAgentUser { screens.post("${agent.url}/v1/agent/interact") }
        assertEquals(429, agent.hits.last().status)
        val governor = AgentRateGovernor.forBaseUrl(agent.url)!!
        assertEquals(0L, governor.pauseRemainingMs(), "the interact bucket's 429 paused the polls")
    }

    @Test
    fun aHeldRequestsTimeoutStartsWhenItIsSent() = runTest {
        val agent = agent()
        val api = CIRISApiClient(agent.url, "tok", agent.engine)
        val screens = HttpClient(agent.engine) { install(AgentRateLimit) }
        // One 429 asking for 30 s: background traffic waits that, then for the reserve to refill.
        var refused = false
        agent.override = { _, path ->
            if (!refused && path == "/v1/agent/status") {
                refused = true
                FakeRateLimitedAgent.Reply(429, "{}", mapOf("Retry-After" to "30", "X-RateLimit-Limit" to "60", "X-RateLimit-Remaining" to "0"))
            } else null
        }
        screens.get("${agent.url}/v1/agent/status")
        val read = async { runCatching { asAgentBackground { api.getCapacity() } } }
        advanceUntilIdle()
        val failure = read.await().exceptionOrNull()
        val sent = agent.hits.firstOrNull { it.path == "/v1/my-data/capacity" }
        assertTrue(sent != null && sent.atMs >= 30_000, "the capacity read never reached the agent: $failure")
        assertFalse(failure is HttpRequestTimeoutException, "the read timed out while it was held, before it was sent: $failure")
    }

    @Test
    fun theAgentsNewExemptPathsAreNotPaced() {
        listOf("/emergency/resume", "/v1/emergency/shutdown", "/v1/emergency/resume", "/v1/agent/conditions", "/_next/static/a.js", "/logo.svg")
            .forEach { assertTrue(AgentRateGovernor.isExempt(it), "$it is exempt on the agent") }
        assertFalse(AgentRateGovernor.isExempt("/v1/agent/status"))
        assertTrue(AgentRateGovernor.hasOwnBucket("POST", "/v1/agent/interact"))
        assertFalse(AgentRateGovernor.hasOwnBucket("GET", "/v1/agent/interact"), "only a POST spends the interact bucket")
    }
}
