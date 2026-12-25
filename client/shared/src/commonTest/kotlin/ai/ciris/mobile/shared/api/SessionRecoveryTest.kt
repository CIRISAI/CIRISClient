package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.auth.AuthRouteGate
import ai.ciris.mobile.shared.auth.KeptRemember
import ai.ciris.mobile.shared.auth.OwnerSigninRoute
import ai.ciris.mobile.shared.auth.REMEMBER_UNKNOWN
import ai.ciris.mobile.shared.auth.RememberRoutes
import ai.ciris.mobile.shared.auth.RememberStore
import ai.ciris.mobile.shared.auth.SessionGate
import ai.ciris.mobile.shared.auth.SessionRecovery
import ai.ciris.mobile.shared.auth.StaySignedIn
import ai.ciris.mobile.shared.auth.authRouteGate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **An ended session is replaced from the remember token while the app runs** (CIRISClient#443). In the 0.6.11
 * release dial the session expired at its 150 s test TTL and Chats and People showed "invalid or expired" until
 * the app was relaunched; only the launch traded the remember token.
 *
 * The whole path, against an in-process node ([FakeSessionNode]) that expires sessions and serves
 * `POST /v1/auth/remember/session` and `signin-state`: the real API client, its request path ([SessionRetry]),
 * its [SessionGate], and the real [StaySignedIn] wired as `CIRISApp` wires it. So the exchange is the launch's
 * own code with the launch's own rules, and the exchange's own request passes the plugin that asked for it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionRecoveryTest {

    // lint: test-scheduler-main -- Main is a StandardTestDispatcher on runTest's scheduler and no view model is built here: nothing outlives a test.
    @AfterTest fun tearDown() {
        Dispatchers.resetMain()
        kotlinx.coroutines.runBlocking { AgentRateGovernor.resetForTests() }
    }

    private class MemoryStore(var kept: KeptRemember? = null) : RememberStore {
        override suspend fun read(): KeptRemember? = kept
        override suspend fun write(kept: KeptRemember) { this.kept = kept }
        override suspend fun clear() { kept = null }
    }

    /** One device against one node: the client, the remember store, and what the app was told. */
    private class Device(
        val node: FakeSessionNode,
        val client: CIRISApiClient,
        val store: MemoryStore,
        val adopted: MutableList<String>,
        val ended: MutableList<String?>,
    ) {
        val exchanges get() = node.hits(EXCHANGE).size
        fun sent(path: String) = node.hits(path).map { it.hit.bearer to it.status }
    }

    private companion object {
        const val EXCHANGE = "/v1/auth/remember/session"
        const val READ = "/v1/wa/status"
    }

    /**
     * @param nodeKnows the remember token the node will trade (it rotates at each use); null: it knows none
     * @param signinState the node's `signin-state` body; the default offers `owner_signin.remember`
     * @param issuesLiveSessions false: the node hands out a session and refuses it at once
     * @param exchangeStatus not null: the exchange answers this status and nothing else
     */
    private fun TestScope.device(
        kept: String? = "rem:1",
        nodeKnows: String? = "rem:1",
        signinState: String = """{"claimed":true,"owner_signin":{"remember":true,"link":true,"owner_password":true}}""",
        signInOnce: Boolean = true,
        issuesLiveSessions: Boolean = true,
        exchangeStatus: Int? = null,
        exchangeTakesMs: Long = 0,
    ): Device {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        var known = nodeKnows
        var minted = 0
        val node = FakeSessionNode(dispatcher, url = "http://127.0.0.1:4243") { hit -> // a remember token is for this device only
            when (hit.path) {
                "/v1/auth/signin-state" -> FakeSessionNode.Reply(200, signinState)
                EXCHANGE -> {
                    if (exchangeTakesMs > 0) delay(exchangeTakesMs)
                    val presented = Json.parseToJsonElement(hit.body).jsonObject["remember_token"]?.jsonPrimitive?.content
                    when {
                        exchangeStatus != null -> FakeSessionNode.Reply(exchangeStatus, """{"detail":"unavailable"}""")
                        presented == null || presented != known ->
                            FakeSessionNode.Reply(401, """{"error":"unknown remember token","reason_id":"$REMEMBER_UNKNOWN"}""")
                        else -> {
                            minted++
                            known = "rem:${minted + 1}"
                            if (issuesLiveSessions) live += "sess:new$minted"
                            FakeSessionNode.Reply(200, """{"access_token":"sess:new$minted","token_type":"bearer","role":"SYSTEM_ADMIN","remember_token":"$known","remember_expires_in":7776000}""")
                        }
                    }
                }
                else -> null
            }
        }
        val client = CIRISApiClient(node.url, "sess:expired", node.engine)
        val store = MemoryStore(kept?.let { KeptRemember(it, 1L, null) })
        // As CIRISApp builds it (CIRISClient#436): the client's own routes, and the node's own word as the gate.
        val stay = StaySignedIn(
            routes = object : RememberRoutes {
                override suspend fun remember(bearer: String, at: String) = client.issueRememberToken(bearer, at)
                override suspend fun session(rememberToken: String, at: String) = client.sessionFromRememberToken(rememberToken, at)
                override suspend fun forget(rememberToken: String, bearer: String?, at: String) = client.forgetRememberToken(rememberToken, bearer, at)
            },
            store = store,
            allowed = { signInOnce }, at = { client.baseUrl }, own = { client.baseUrl },
            gate = { authRouteGate(client.getSigninState(client.baseUrl), OwnerSigninRoute.REMEMBER) },
        )
        val adopted = mutableListOf<String>()
        val ended = mutableListOf<String?>()
        client.sessionGate.recovery = SessionRecovery(
            launch = { refused -> stay.launchSession(refused) { t -> client.sessionLiveness(t) } },
            adopt = { session -> client.setAccessToken(session, from = client.baseUrl); adopted += session },
            ended = { ended += it },
        )
        return Device(node, client, store, adopted, ended)
    }

    @Test
    fun anExpiredSessionWithARememberTokenRecoversAndTheRequestSucceeds() = runTest {
        val d = device()

        val status = d.client.getWAStatus()

        assertEquals(2, status.pendingDeferrals)
        assertEquals(listOf("sess:expired" to 401, "sess:new1" to 200), d.sent(READ))
        assertEquals(1, d.exchanges)
        assertEquals(listOf("sess:new1"), d.adopted, "the new session is adopted")
        assertEquals("sess:new1", d.client.getAccessToken())
        assertEquals("rem:2", d.store.kept?.token, "the rotated token is kept: the one presented is spent")
        assertTrue(d.ended.isEmpty())
        // The session it brought serves the next read with no further exchange.
        d.client.getWAStatus()
        assertEquals(1, d.exchanges)
    }

    @Test
    fun theGeneratedApisRecoverThroughTheSamePlace() = runTest {
        val d = device()

        assertTrue(d.client.getDeferralList().deferrals.isEmpty())

        assertEquals(listOf("sess:expired" to 401, "sess:new1" to 200), d.sent("/v1/wa/deferrals"))
        assertEquals(1, d.exchanges)
    }

    @Test
    fun tenParallelRefusalsMakeOneExchangeAndTheRestWaitForIt() = runTest {
        // The exchange is slow, so all ten 401s are in hand before it answers.
        val d = device(exchangeTakesMs = 300)

        val answers = (1..10).map { async { d.client.getWAStatus() } }.awaitAll()

        assertEquals(10, answers.size)
        assertEquals(1, d.exchanges, "one exchange for ten 401s: ${d.node.answered.map { it.hit.path to it.status }}")
        assertEquals(listOf("sess:new1"), d.adopted)
        assertEquals(10, d.sent(READ).count { it == "sess:expired" to 401 })
        assertEquals(10, d.sent(READ).count { it == "sess:new1" to 200 }, "each request is sent again exactly once")
        assertEquals("rem:2", d.store.kept?.token)
    }

    @Test
    fun aRefusedExchangeClearsTheTokenShowsSignInAndDoesNotRetry() = runTest {
        val d = device(nodeKnows = "rem:someone-elses")

        assertFailsWith<RuntimeException> { d.client.getWAStatus() }

        assertEquals(listOf("sess:expired" to 401), d.sent(READ), "the request is not sent again")
        assertEquals(1, d.exchanges)
        assertNull(d.store.kept, "auth.remember.unknown: the token is cleared, as at launch")
        assertEquals(listOf<String?>(REMEMBER_UNKNOWN), d.ended, "and the sign-in is asked for")
        assertTrue(d.adopted.isEmpty())
        // Later 401s for that session do not put anything to the node again.
        assertFailsWith<RuntimeException> { d.client.getWAStatus() }
        assertEquals(1, d.exchanges)
        assertEquals(1, d.ended.size)
    }

    @Test
    fun withNoRememberTokenThe401SurfacesUnchanged() = runTest {
        val d = device(kept = null)

        val refused = assertFailsWith<RuntimeException> { d.client.getWAStatus() }

        assertTrue(refused.message.orEmpty().contains("401"), "the caller sees the 401 it always saw: ${refused.message}")
        assertEquals(listOf("sess:expired" to 401), d.sent(READ))
        assertEquals(0, d.exchanges)
        assertTrue(d.ended.isEmpty() && d.adopted.isEmpty())
    }

    @Test
    fun aNodeThatDoesNotOfferOwnerSigninRememberIsNeverAsked() = runTest {
        val older = """{"claimed":true,"providers":["google"]}"""
        val saysNo = """{"claimed":true,"owner_signin":{"remember":false,"link":false,"owner_password":false}}"""
        for (signinState in listOf(older, saysNo)) {
            val d = device(signinState = signinState)

            assertFailsWith<RuntimeException> { d.client.getWAStatus() }

            assertEquals(0, d.exchanges, "asked a node that does not offer it: $signinState")
            assertEquals(listOf("sess:expired" to 401), d.sent(READ))
            assertEquals("rem:1", d.store.kept?.token, "the token is kept: it may serve where it was minted")
            assertEquals(AuthRouteGate.NOT_OFFERED, authRouteGate(d.client.getSigninState(d.client.baseUrl), OwnerSigninRoute.REMEMBER))
        }
    }

    @Test
    fun aRoutesOwn401OnALiveSessionTradesNothing() = runTest {
        // The launch's order: the session is put to the node first, and only one it refuses is traded for.
        val d = device()
        d.node.live += "sess:expired"
        d.node.refuses += READ

        repeat(3) { assertFailsWith<RuntimeException> { d.client.getWAStatus() } }

        assertEquals(0, d.exchanges)
        assertEquals(listOf("sess:expired" to 200), d.sent("/v1/auth/me"), "asked once whether the session is live, not once a poll")
        assertEquals(List(3) { "sess:expired" to 401 }, d.sent(READ))
        assertEquals("rem:1", d.store.kept?.token, "the remember token is not spent on a 401 that is not the session's")
        assertTrue(d.adopted.isEmpty() && d.ended.isEmpty())
    }

    @Test
    fun whereThePersonSignsInEveryTimeNothingIsTraded() = runTest {
        // The launch's rule (sign in once, a loopback node) is this path's rule: it is the same call.
        val d = device(signInOnce = false)

        assertFailsWith<RuntimeException> { d.client.getWAStatus() }

        assertEquals(0, d.exchanges)
        assertEquals(0, d.node.hits("/v1/auth/signin-state").size + d.node.hits("/v1/auth/me").size)
        assertEquals("rem:1", d.store.kept?.token)
    }

    @Test
    fun aRefusalAfterTheRetryIsARealRefusalNeverALoop() = runTest {
        // The node hands out a session and refuses it straight away.
        val d = device(issuesLiveSessions = false)

        assertFailsWith<RuntimeException> { d.client.getWAStatus() }
        assertEquals(listOf("sess:expired" to 401, "sess:new1" to 401), d.sent(READ), "sent again once, and that 401 is the answer")
        assertEquals(1, d.exchanges)

        // The polls go on meeting that 401: the session an exchange just brought is not traded again.
        repeat(5) { assertFailsWith<RuntimeException> { d.client.getWAStatus() } }
        assertEquals(1, d.exchanges)
        assertEquals("rem:2", d.store.kept?.token)
    }

    @Test
    fun anExchangeThatGetsNoAnswerKeepsTheTokenAndIsNotRepeatedForEveryPoll() = runTest {
        var clock = 1_000_000L
        val d = device(exchangeStatus = 503)
        d.client.sessionGate.clock = { clock }

        repeat(4) { assertFailsWith<RuntimeException> { d.client.getWAStatus() } }

        assertEquals(1, d.exchanges, "one exchange for the refused session, not one a poll")
        assertEquals("rem:1", d.store.kept?.token, "no answer: the token is kept")
        assertTrue(d.ended.isEmpty())
        // Later, the same session still refused: it is put to the node once more.
        clock += SessionGate.ASK_AGAIN_AFTER_MS + 1
        assertFailsWith<RuntimeException> { d.client.getWAStatus() }
        assertEquals(2, d.exchanges)
    }
}
