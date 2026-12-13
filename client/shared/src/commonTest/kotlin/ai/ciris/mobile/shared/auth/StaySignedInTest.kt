package ai.ciris.mobile.shared.auth

import ai.ciris.mobile.shared.models.OwnerSigninOffer
import ai.ciris.mobile.shared.models.SigninState
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **Stay signed in** (CIRISClient#436, CIRISServer#992): a remember token after every session, traded for a
 * session at launch before the sign-in screen, rotated at each use, forgotten at sign-out; gated on
 * `signin-state` `owner_signin.remember`; and a provider sign-in that reaches an Observer on a claimed node never
 * replaces the owner's session. Against fakes only: no node in this test serves these routes.
 */
class StaySignedInTest {

    private class FakeRoutes : RememberRoutes {
        val calls = mutableListOf<String>()
        var issue: RememberIssue = RememberIssue.Issued("rem:1", 7_776_000)
        var sessions: MutableList<RememberedSessionAnswer> = mutableListOf(
            RememberedSessionAnswer.Session("sess:new", "SYSTEM_ADMIN", "rem:2", 7_776_000),
        )
        override suspend fun remember(bearer: String): RememberIssue { calls += "remember:$bearer"; return issue }
        override suspend fun session(rememberToken: String): RememberedSessionAnswer {
            calls += "session:$rememberToken"
            return if (sessions.size > 1) sessions.removeAt(0) else sessions.first()
        }
        override suspend fun forget(rememberToken: String, bearer: String?) { calls += "forget:$rememberToken" }
    }

    private class MemoryStore(var kept: KeptRemember? = null) : RememberStore {
        override suspend fun read(): KeptRemember? = kept
        override suspend fun write(kept: KeptRemember) { this.kept = kept }
        override suspend fun clear() { kept = null }
    }

    private var now = 10_000_000_000L

    private fun stay(
        routes: FakeRoutes = FakeRoutes(),
        store: MemoryStore = MemoryStore(),
        allowed: Boolean = true,
        gate: AuthRouteGate = AuthRouteGate.OFFERED,
    ) = Triple(StaySignedIn(routes, store, allowed = { allowed }, gate = { gate }, now = { now }), routes, store)

    // ── After a session ─────────────────────────────────────────────────────────────────────────

    @Test
    fun anySessionAsksForARememberTokenAndKeepsIt() = runBlocking {
        val (s, routes, store) = stay()
        s.afterSession("sess:owner")
        assertEquals(listOf("remember:sess:owner"), routes.calls)
        assertEquals("rem:1", store.kept?.token)
        assertTrue(s.holdsRemembered())

        // A second session soon after (a renewal, a resume) keeps the token it has.
        s.afterSession("sess:renewed")
        assertEquals(1, routes.calls.size)

        // A month on, it is replaced and the old one retired at the node.
        now += StaySignedIn.REISSUE_AFTER_MS + 1
        routes.issue = RememberIssue.Issued("rem:3", 7_776_000)
        s.afterSession("sess:later")
        assertEquals(listOf("remember:sess:owner", "remember:sess:later", "forget:rem:1"), routes.calls)
        assertEquals("rem:3", store.kept?.token)
    }

    @Test
    fun nothingIsAskedWhereTheNodeDoesNotOfferItOrThePersonSignsInEveryTime() = runBlocking {
        for ((gate, allowed) in listOf(AuthRouteGate.NOT_OFFERED to true, AuthRouteGate.OFFERED to false)) {
            val (s, routes, store) = stay(gate = gate, allowed = allowed)
            s.afterSession("sess:owner")
            assertEquals(emptyList(), routes.calls, "gate=$gate allowed=$allowed")
            assertNull(store.kept)
            store.kept = KeptRemember("rem:old", now)
            assertEquals(if (allowed) RememberResume.NotServed else RememberResume.NothingKept, s.resume())
            assertEquals(emptyList(), routes.calls, "the kept token is not presented")
            assertEquals("rem:old", store.kept?.token, "and not thrown away")
        }
    }

    @Test
    fun anOlderNodeAnswering404IsNeverAskedAgainThisProcess() = runBlocking {
        val routes = FakeRoutes().apply { issue = RememberIssue.NotServed }
        val (s, _, store) = stay(routes = routes, gate = AuthRouteGate.UNKNOWN)
        s.afterSession("sess:a")
        s.afterSession("sess:b")
        assertEquals(listOf("remember:sess:a"), routes.calls)
        assertNull(store.kept)
    }

    // ── At launch ───────────────────────────────────────────────────────────────────────────────

    @Test
    fun anExpiredSessionIsReplacedFromTheRememberTokenAndTheNewTokenIsKept() = runBlocking {
        val store = MemoryStore(KeptRemember("rem:1", now))
        val (s, routes, _) = stay(store = store)
        val launch = s.launchSession("sess:expired") { false }
        val use = assertIs<LaunchSession.Use>(launch)
        assertEquals("sess:new", use.token)
        assertTrue(use.fromRemember)
        assertEquals(listOf("session:rem:1"), routes.calls)
        assertEquals("rem:2", store.kept?.token, "the old token is spent: the new one replaces it")
    }

    @Test
    fun noStoredSessionGoesStraightToTheRememberToken() = runBlocking {
        val store = MemoryStore(KeptRemember("rem:1", now))
        val (s, _, _) = stay(store = store)
        assertEquals(LaunchSession.Use("sess:new", fromRemember = true), s.launchSession(null) { error("not asked") })
    }

    @Test
    fun aLiveOrUnknownSessionIsKeptAndTheRememberTokenIsNotSpent() = runBlocking {
        for (live in listOf(true, null)) {
            val store = MemoryStore(KeptRemember("rem:1", now))
            val (s, routes, _) = stay(store = store)
            assertEquals(LaunchSession.Use("sess:live", fromRemember = false), s.launchSession("sess:live") { live })
            assertEquals(emptyList(), routes.calls)
        }
    }

    @Test
    fun aDeadRememberTokenIsClearedAndTheSignInScreenShows() = runBlocking {
        for (id in listOf(REMEMBER_UNKNOWN, REMEMBER_ACCOUNT_INACTIVE)) {
            val store = MemoryStore(KeptRemember("rem:1", now))
            val routes = FakeRoutes().apply { sessions = mutableListOf(RememberedSessionAnswer.Ended(id)) }
            val (s, _, _) = stay(routes = routes, store = store)
            assertEquals(LaunchSession.SignIn(RememberResume.Ended(id)), s.launchSession(null) { null })
            assertNull(store.kept, "$id: cleared")
        }
    }

    @Test
    fun noAnswerOrARefusalKeepsTheTokenForNextTime() = runBlocking {
        for (a in listOf(RememberedSessionAnswer.Unanswered, RememberedSessionAnswer.Refused(OwnerLinkRefusal.LOOPBACK_ONLY, 403))) {
            val store = MemoryStore(KeptRemember("rem:1", now))
            val routes = FakeRoutes().apply { sessions = mutableListOf(a) }
            val (s, _, _) = stay(routes = routes, store = store)
            assertIs<LaunchSession.SignIn>(s.launchSession(null) { null })
            assertEquals("rem:1", store.kept?.token)
        }
    }

    @Test
    fun nothingKeptOrSignInEveryTimeIsTheSignInScreenAsBefore() = runBlocking {
        val (s, routes, _) = stay()
        assertEquals(LaunchSession.SignIn(RememberResume.NothingKept), s.launchSession(null) { null })
        val (every, r2, _) = stay(store = MemoryStore(KeptRemember("rem:1", now)), allowed = false)
        assertEquals(LaunchSession.Use("sess:x", fromRemember = false), every.launchSession("sess:x") { false })
        assertEquals(emptyList(), routes.calls + r2.calls)
    }

    // ── Sign-out ────────────────────────────────────────────────────────────────────────────────

    @Test
    fun signOutForgetsTheTokenAtTheNodeAndOnTheDevice() = runBlocking {
        val store = MemoryStore(KeptRemember("rem:1", now))
        val (s, routes, _) = stay(store = store)
        s.forget("sess:owner")
        assertEquals(listOf("forget:rem:1"), routes.calls)
        assertNull(store.kept)
    }

    @Test
    fun theOneSignOutForgetsTheRememberTokenBeforeTheSessionIsRevoked() {
        val order = mutableListOf<String>()
        SignOut(
            stopChat = { order += "stop" },
            logout = { done -> order += "logout"; done() },
            toLogin = { order += "login" },
            forgetRemembered = { then -> order += "forget"; then() },
        ).now()
        assertEquals(listOf("stop", "forget", "logout", "login"), order)
    }

    // ── The gate, read from signin-state ────────────────────────────────────────────────────────

    @Test
    fun theGateIsTheNodesOwnerSigninNeverAVersion() {
        val json = Json { ignoreUnknownKeys = true }
        val newer = json.decodeFromString(SigninState.serializer(),
            """{"claimed":true,"providers":["google"],"owner_signin":{"remember":true,"link":true,"owner_password":false}}""")
        assertEquals(OwnerSigninOffer(remember = true, link = true, ownerPassword = false), newer.ownerSignin)
        assertEquals(AuthRouteGate.OFFERED, authRouteGate(newer, OwnerSigninRoute.REMEMBER))
        assertEquals(AuthRouteGate.OFFERED, authRouteGate(newer, OwnerSigninRoute.LINK))
        assertEquals(AuthRouteGate.NOT_OFFERED, authRouteGate(newer, OwnerSigninRoute.OWNER_PASSWORD))
        val older = json.decodeFromString(SigninState.serializer(), """{"claimed":true,"providers":["google"]}""")
        assertNull(older.ownerSignin)
        for (r in OwnerSigninRoute.entries) {
            assertEquals(AuthRouteGate.NOT_OFFERED, authRouteGate(older, r), "an older node: $r not called")
            assertEquals(AuthRouteGate.UNKNOWN, authRouteGate(null, r), "no answer: asked, 404 is the defence")
        }
    }

    // ── The wire ────────────────────────────────────────────────────────────────────────────────

    @Test
    fun theRememberAnswersAreReadByStatusAndId() {
        assertEquals(RememberIssue.Issued("rem:abc", 7_776_000), rememberIssueFrom(200, """{"remember_token":"rem:abc","expires_in":7776000}"""))
        assertEquals(RememberIssue.NotServed, rememberIssueFrom(404, ""))
        assertEquals(RememberIssue.Refused(OwnerLinkRefusal.LOOPBACK_ONLY, 403), rememberIssueFrom(403, """{"error":"x","reason_id":"auth.loopback_only"}"""))
        val s = assertIs<RememberedSessionAnswer.Session>(rememberedSessionFrom(200,
            """{"access_token":"sess:x","role":"SYSTEM_ADMIN","remember_token":"rem:next","remember_expires_in":7776000}"""))
        assertEquals("rem:next", s.rememberToken)
        assertEquals("SYSTEM_ADMIN", s.role)
        assertEquals(RememberedSessionAnswer.Ended(REMEMBER_UNKNOWN), rememberedSessionFrom(401, """{"reason_id":"auth.remember.unknown"}"""))
        assertEquals(RememberedSessionAnswer.Unanswered, rememberedSessionFrom(200, """{"access_token":"sess:x"}"""), "no new token: not a session to adopt")
        assertTrue(!s.toString().contains("rem:next") && !s.toString().contains("sess:x"), "tokens never printed")
    }

    @Test
    fun theLinkAnswersAreReadByStatusAndId() {
        assertEquals(OwnerLinkAnswer.Linked("wa-root-1", "google"), ownerLinkAnswerFrom(200, """{"linked":true,"wa_id":"wa-root-1","provider":"google"}"""))
        assertEquals(OwnerLinkAnswer.Linked("wa-root-1", null), ownerLinkAnswerFrom(200, """{"password_set":true,"wa_id":"wa-root-1"}"""))
        assertEquals(OwnerLinkAnswer.Refused(OwnerLinkRefusal.LINK_TAKEN, 409), ownerLinkAnswerFrom(409, """{"reason_id":"auth.oauth.link_taken"}"""))
        assertEquals(OwnerLinkAnswer.Refused(OwnerLinkRefusal.PASSWORD_TOO_SHORT, 400), ownerLinkAnswerFrom(400, """{"reason_id":"auth.owner_password.too_short"}"""))
        assertEquals(OwnerLinkAnswer.NotServed, ownerLinkAnswerFrom(404, ""))
        assertEquals(OwnerLinkAnswer.Unanswered, ownerLinkAnswerFrom(502, "<html>"))
    }

    @Test
    fun aHeldNativeAnswerIsNotASessionAndNotAFailure() {
        val r = heldInsteadOfSession("""{"held":true,"hold":"h","provider":"google","external_id":"s","id_token":"t","expires_in":1800}""")
        assertEquals(HELD_UNTIL_OWNER, r?.reasonId)
        assertNull(heldInsteadOfSession("""{"access_token":"sess:x","role":"SYSTEM_ADMIN"}"""))
        assertNull(heldInsteadOfSession("not json"))
    }

    // ── Item 4: the owner's session is never silently replaced ─────────────────────────────────

    @Test
    fun anObserverSessionOnAClaimedNodeNeverReplacesTheOwners() {
        assertEquals(ProviderSignInVerdict.NOT_LINKED, providerSignInVerdict("OBSERVER", nodeClaimed = true, ownerHeld = true))
        assertEquals(ProviderSignInVerdict.NOT_LINKED, providerSignInVerdict("observer", nodeClaimed = true, ownerHeld = true))
        // The owner's own session, a first run, or a device holding nothing of the owner's: as before.
        assertEquals(ProviderSignInVerdict.ADOPT, providerSignInVerdict("SYSTEM_ADMIN", nodeClaimed = true, ownerHeld = true))
        assertEquals(ProviderSignInVerdict.ADOPT, providerSignInVerdict("OBSERVER", nodeClaimed = false, ownerHeld = true))
        assertEquals(ProviderSignInVerdict.ADOPT, providerSignInVerdict("OBSERVER", nodeClaimed = true, ownerHeld = false))
        assertEquals(ProviderSignInVerdict.ADOPT, providerSignInVerdict(null, nodeClaimed = true, ownerHeld = true))
    }
}
