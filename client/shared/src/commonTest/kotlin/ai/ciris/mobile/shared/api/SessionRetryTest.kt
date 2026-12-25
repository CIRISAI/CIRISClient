package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.viewmodels.WiseAuthorityViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **A read that crosses a session swap does not fail** (CIRISClient#455). About 25 s after every launch on a
 * phone `getWAStatus` answered 401 once: the launch published the stored session, the approval watch read with
 * it, and the renewal in the same second had the node revoke it. Through the real API client against an
 * in-process node ([FakeSessionNode]): the request is sent again once with the session that replaced it, on the
 * hand-built clients and the generated APIs alike, and no other 401 is touched.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionRetryTest {

    // lint: test-scheduler-main -- Main is a StandardTestDispatcher on runTest's scheduler: the one view model built here is cancelled and the scheduler drained before the test ends, so nothing outlives it.
    @AfterTest fun tearDown() {
        Dispatchers.resetMain()
        kotlinx.coroutines.runBlocking { AgentRateGovernor.resetForTests() }
    }

    private fun TestScope.node(route: suspend FakeSessionNode.(FakeSessionNode.Hit) -> FakeSessionNode.Reply? = { null }): FakeSessionNode {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        return FakeSessionNode(dispatcher, route = route)
    }

    private fun FakeSessionNode.sent(path: String) = hits(path).map { it.hit.bearer to it.status }

    /** The launch renewal as the node sees it: the stored session is revoked at once; the new one reaches the client [lateMs] later. */
    private fun TestScope.renewLate(node: FakeSessionNode, client: CIRISApiClient, from: String, to: String, lateMs: Long) = launch {
        client.sessionGate.settling {
            node.live -= from
            node.live += to
            delay(lateMs)
            client.setAccessToken(to, from = client.baseUrl)
        }
    }

    // ── What is not a session is never sent as one (CIRISClient#476) ─────────────────────────────────────────

    @Test
    fun aHostsStandInForNoSessionYetIsNotSentAsABearer() = runTest {
        // A phone's node logged `rejected bearer token (family=unrecognized)` one second into every launch:
        // the Android host builds the client with "pending" (iOS and the browser with ""), and the launch's
        // first reads sent it as `Bearer pending`.
        val node = node { hit ->
            if (hit.path == "/v1/system/health") FakeSessionNode.Reply(200, """{"data":{"status":"healthy","cognitive_state":"WORK"}}""") else null
        }
        for (standIn in listOf(CIRISApiClient.NO_SESSION_YET, "", "  ")) {
            val client = CIRISApiClient(node.url, standIn, node.engine)
            assertEquals("WORK", client.getSystemStatus().cognitive_state)
            assertEquals(null, client.getAccessToken(), "\"$standIn\" is no session")
        }
        assertEquals(listOf<String?>(null, null, null), node.hits("/v1/system/health").map { it.hit.bearer })

        // A session is still a session, whatever its shape.
        val signedIn = CIRISApiClient(node.url, "sess:stored", node.engine)
        signedIn.getSystemStatus()
        assertEquals("sess:stored", node.hits("/v1/system/health").last().hit.bearer)
    }

    @Test
    fun aClientWithNoSessionSendsNoBearerAtAll() = runTest {
        // Ten routes wrote the header as "Bearer $accessToken": signed out, that is the bearer "null".
        val node = node()
        val client = CIRISApiClient(node.url, null, node.engine)

        runCatching { client.getWAStatus() }
        runCatching { client.getSystemHealth() }

        assertEquals(listOf<String?>(null), node.hits("/v1/wa/status").map { it.hit.bearer })
        assertTrue(node.answered.none { it.hit.bearer == "null" }, "sent: ${node.answered.map { it.hit.path to it.hit.bearer }}")
    }

    @Test
    fun aReadSentWhileTheSessionIsBeingRenewedWaitsAndSucceeds() = runTest {
        val node = node()
        node.live += "sess:stored"
        val client = CIRISApiClient(node.url, "sess:stored", node.engine)
        renewLate(node, client, from = "sess:stored", to = "sess:renewed", lateMs = 500)
        runCurrent()

        val status = client.getWAStatus()

        assertEquals(2, status.pendingDeferrals)
        assertEquals(listOf("sess:stored" to 401, "sess:renewed" to 200), node.sent("/v1/wa/status"))
        assertEquals(500, currentTime, "the retry waited for the session to settle")
    }

    @Test
    fun theGeneratedApisAreSettledTheSameWay() = runTest {
        val node = node()
        node.live += "sess:stored"
        val client = CIRISApiClient(node.url, "sess:stored", node.engine)
        client.setAccessToken("sess:stored", from = client.baseUrl)
        renewLate(node, client, from = "sess:stored", to = "sess:renewed", lateMs = 200)
        runCurrent()

        val list = client.getDeferralList()

        assertTrue(list.deferrals.isEmpty())
        assertEquals(listOf("sess:stored" to 401, "sess:renewed" to 200), node.sent("/v1/wa/deferrals"))
    }

    @Test
    fun theApprovalWatchStartedBeforeTheSessionSettledShowsNoFailure() = runTest {
        val node = node()
        node.live += "sess:stored"
        val client = CIRISApiClient(node.url, "sess:stored", node.engine)
        val vm = WiseAuthorityViewModel(client)
        vm.setAgentPresent(false)
        renewLate(node, client, from = "sess:stored", to = "sess:renewed", lateMs = 800)
        runCurrent()

        vm.startApprovalWatch()
        advanceTimeBy(5_000)
        val connected = vm.isConnected.value
        val pending = vm.waStatus.value?.pendingDeferrals
        val reads = vm.reads.value
        // Stopped and drained BEFORE asserting: a watch left running on the test scheduler never lets runTest end.
        vm.viewModelScope.coroutineContext.job.cancel()
        advanceUntilIdle()

        assertTrue(connected, "the watch's first cycle failed: ${node.answered.map { it.hit.path to it.status }}")
        assertEquals(2, pending)
        assertTrue(reads.listRead, "the list was not read: $reads")
        assertEquals(listOf("sess:stored" to 401, "sess:renewed" to 200), node.sent("/v1/wa/status"), "one 401, answered by one retry")
    }

    @Test
    fun aRefusalOfTheSessionHeldNowIsNotSentAgain() = runTest {
        val node = node()
        val client = CIRISApiClient(node.url, "sess:ended", node.engine)

        assertFailsWith<RuntimeException> { client.getWAStatus() }

        assertEquals(listOf("sess:ended" to 401), node.sent("/v1/wa/status"))
    }

    @Test
    fun aSecondRefusalIsTheAnswerNeverAThirdSend() = runTest {
        // The session that replaced it is refused as well: that 401 is the answer.
        val node = node()
        val client = CIRISApiClient(node.url, "sess:a", node.engine)
        client.setAccessToken("sess:b", from = client.baseUrl)

        assertFailsWith<Exception> { client.getSelfName(localNodeUrl = node.url, token = "sess:a") }

        assertEquals(listOf("sess:a" to 401, "sess:b" to 401), node.sent("/v1/self/name"))
    }

    @Test
    fun theAuthRoutesAnswerForThemselves() = runTest {
        val node = node()
        node.live += "sess:renewed"
        val client = CIRISApiClient(node.url, "sess:stored", node.engine)
        client.setAccessToken("sess:renewed", from = client.baseUrl)

        // "Is this session live?" about the old one must say no, not be asked again about the new one.
        assertEquals(false, client.sessionLiveness("sess:stored"))
        assertEquals(listOf("sess:stored" to 401), node.sent("/v1/auth/me"))
    }

    @Test
    fun onlyTheNodeTheSessionsComeFromAndNeverAnAuthRoute() {
        val base = "http://127.0.0.1:4243"
        assertTrue(sessionRetryApplies("/v1/wa/status", "127.0.0.1", base))
        assertTrue(sessionRetryApplies("/v1/wa/status", "localhost", base), "localhost is the same machine")
        assertTrue(sessionRetryApplies("/v1/contacts", "LOCALHOST", "http://localhost:8080"))
        assertFalse(sessionRetryApplies("/v1/wa/status", "node.example.org", base), "another node's 401 is its own")
        assertFalse(sessionRetryApplies("/v1/auth/me", "127.0.0.1", base))
        assertFalse(sessionRetryApplies("/v1/auth/remember/session", "127.0.0.1", base))
        assertFalse(sessionRetryApplies("/v1/auth/refresh", "127.0.0.1", base))
        assertFalse(sessionRetryApplies("/v1/wa/status", "127.0.0.1", ""))
        assertEquals("sess:x", bearerOf("Bearer sess:x"))
        assertNull(bearerOf("Basic abc"))
        assertNull(bearerOf(null))
    }
}
