package ai.ciris.mobile.shared.auth

import ai.ciris.mobile.shared.NativeSignInResult
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.localization.Words
import ai.ciris.mobile.shared.models.OwnerHint
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.LoginScreen
import ai.ciris.mobile.shared.viewmodels.NodeOwnerReads
import ai.ciris.mobile.shared.viewmodels.OwnerAnswer
import ai.ciris.mobile.shared.viewmodels.askOwnerOnce
import androidx.compose.runtime.snapshots.Snapshot
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **SIGNING IN, OVER A REAL SOCKET** (CSD-080 `setup`, CSD-081 section 2.1; CIRISClient#699). The real client asks a
 * server that answers as CIRISServer 0.7.8 does, and the sign-in screen is pressed and read.
 *
 * What it holds: a refusal is the node's reason in the person's words, and everything else is "no usable answer". The
 * screen used to say "Sign-in failed. Please try again." for a node whose store was broken, and that a wrong password had
 * been typed for an answer the app could not read.
 */
class SignInWireTest {
    private data class Answer(val status: Int, val body: String = "")

    private val answers = ConcurrentHashMap<String, Answer>()
    private val asked = CopyOnWriteArrayList<String>()
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            ex.requestBody.use { it.readBytes() }
            asked += ex.requestURI.path
            val answer = answers[ex.requestURI.path] ?: Answer(404)
            val bytes = answer.body.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(answer.status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            ex.responseBody.use { if (bytes.isNotEmpty()) it.write(bytes) }
        }
        start()
    }
    private val url = "http://127.0.0.1:${server.address.port}"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val savedNodeUrl = CIRISApiClient.LOCAL_NODE_URL
    private val savedWords = LocalizationHelper.getManager()

    @BeforeTest fun setUp() {
        CIRISApiClient.setLocalNodeUrl(url)
        // Which reasons have a sentence is asked of the bundle.
        LocalizationHelper.setManager(FirstRunKit.english)
        FirstRunKit.arm()
    }

    @AfterTest fun tearDown() {
        FirstRunKit.disarm()
        scope.cancel()
        server.stop(0)
        CIRISApiClient.setLocalNodeUrl(savedNodeUrl)
        LocalizationHelper.setManager(savedWords)
    }

    private val api get() = CIRISApiClient(url, null)
    private fun said(key: String): String = FirstRunKit.english.getString(key).also { assertNotEquals(key, it, "no sentence for $key") }
    private fun text(tag: String): String? = FirstRunKit.registered[tag]?.text
    private fun drawn(tag: String): Boolean = tag in FirstRunKit.registered
    private fun refusal(id: String) = """{"error":"$NODES_ENGLISH","reason_id":"$id"}"""

    /** The screen over [LoginSignIn] as the app puts them together. What a press starts is on the wire. */
    private inner class Drawn(private val ownerHeld: Boolean = false, form: Boolean = false) : AutoCloseable {
        val signIn = LoginSignIn(scope)
        val sessions = CopyOnWriteArrayList<String>()
        val wizard = CopyOnWriteArrayList<String>()
        private val picked = NativeSignInResult.Success(PROVIDER_TOKEN, "subject-1", "eric@example.org", "Eric", "google")

        private fun provider() = signIn.start(withPassword = false, first = Words("mobile.status_signing_in", mapOf("provider" to "Google"))) {
            nativeSignIn(
                pick = { picked },
                owner = { askOwnerOnce(NodeOwnerReads { url }) },
                toSetup = { wizard += it.idToken },
                exchange = { api.nativeAuth(it.idToken, it.userId, it.provider) },
                notLinked = { role -> providerSignInVerdict(role, nodeClaimed = true, ownerHeld = ownerHeld) == ProviderSignInVerdict.NOT_LINKED },
                signedIn = { _, session -> sessions += session },
            )
        }

        private val scene = FirstRunKit.Scene(420, 1500, 1f) {
            FirstRunKit.Themed {
                LoginScreen(
                    onGoogleSignIn = ::provider, onLocalLogin = {}, onChooseDifferentAccount = ::provider,
                    onLocalLoginSubmit = { name, password ->
                        signIn.start(withPassword = true, first = Words("mobile.status_logging_in")) {
                            sessions += api.login(name, password).access_token
                            null
                        }
                    },
                    progress = signIn.progress, outcome = signIn.outcome, ownerSaid = OwnerSaid(OwnerHint(first_name = "Eric")),
                    showLocalLoginForm = form, isFirstRun = false,
                )
            }
        }

        init { settle() }

        fun settle() = repeat(4) { Snapshot.sendApplyNotifications(); scene.frames(10) }

        /** Press [tag], and wait for the app to be done with the sign-in, not for the server to have the request. */
        fun press(tag: String) {
            assertTrue(TestAutomation.triggerClick(tag), "$tag takes no press")
            val until = System.nanoTime() + 20_000_000_000L
            while (signIn.progress != null || (signIn.outcome == null && sessions.isEmpty() && wizard.isEmpty())) {
                assertTrue(System.nanoTime() < until, "the sign-in from $tag did not end; asked: $asked")
                Thread.sleep(5)
            }
            settle()
        }

        private fun type(tag: String, text: String) {
            TestAutomation.requestTextInput(tag, text, clearFirst = true)
            settle()
        }

        fun logIn() {
            type("input_username", "anna")
            type("input_password", "correct horse")
            press("btn_login_submit")
        }

        override fun close() = scene.close()
    }

    /** Nothing the node wrote for a developer, and no status, may be on the page. */
    private fun assertNothingRaw(about: String) = FirstRunKit.registered.forEach { (tag, box) ->
        val t = box.text.orEmpty()
        for (raw in listOf(NODES_ENGLISH, PROVIDER_TOKEN, "HTTP", "auth.", "reason_id", "Exception")) assertFalse(raw in t, "$about: $tag shows $raw: $t")
    }

    // ── A name and a password ───────────────────────────────────────────────

    // csd-case: CSD-081 login=refused
    @Test
    fun aRefusedPasswordSignInSaysWhichRefusalItWas() {
        val refusals = listOf(
            401 to "auth.login.invalid_credentials", 409 to "auth.login.ambiguous_name", 403 to "auth.login.account_inactive",
            401 to "auth.login.no_password_set", 400 to "auth.login.body_invalid",
        )
        for ((status, id) in refusals) {
            answers["/v1/auth/login"] = Answer(status, refusal(id))
            Drawn(form = true).use {
                it.logIn()
                assertEquals(said(id), text("txt_login_refusal"), id)
                assertFalse(drawn("txt_login_no_answer"), id)
                assertTrue(drawn("txt_owner_hint"), id)
                assertEquals(0, it.signIn.unanswered, "$id is an answer")
                assertNothingRaw(id)
            }
        }
    }

    // csd-case: CSD-081 login=failed
    @Test
    fun aPasswordSignInWithNoUsableAnswerIsNoRefusal() {
        val broken = listOf(
            Answer(503, refusal("auth.login.store_unavailable")) to "auth.login.store_unavailable",
            Answer(500, "Traceback: $NODES_ENGLISH") to LOGIN_NO_ANSWER,
            Answer(502) to LOGIN_NO_ANSWER,
            Answer(400, """{"error":"$NODES_ENGLISH"}""") to LOGIN_NO_ANSWER,
            Answer(200, "<html>$NODES_ENGLISH</html>") to LOGIN_NO_ANSWER,
            Answer(200, """{"unexpected":true}""") to LOGIN_NO_ANSWER,
        )
        for ((answer, key) in broken) {
            answers["/v1/auth/login"] = answer
            Drawn(form = true).use {
                it.logIn()
                assertEquals(said(key), text("txt_login_no_answer"), "$answer")
                assertFalse(drawn("txt_login_refusal"), "$answer")
                assertTrue(drawn("txt_owner_hint"), "$answer")
                assertEquals(1, it.signIn.unanswered, "$answer: who owns this device is asked again")
                assertNothingRaw("$answer")
            }
        }
        // And with nothing listening at all.
        server.stop(0)
        Drawn(form = true).use {
            it.logIn()
            assertEquals(said(LOGIN_NO_ANSWER), text("txt_login_no_answer"))
            assertNothingRaw("no server")
        }
    }

    // csd-case: CSD-081 login=done
    @Test
    fun aSessionIsTakenOnceAndNothingIsSaid() {
        answers["/v1/auth/login"] = Answer(200, session("SYSTEM_ADMIN"))
        Drawn(form = true).use {
            it.logIn()
            assertEquals(listOf("session-1"), it.sessions.toList())
            assertNull(it.signIn.outcome)
            assertEquals(1, asked.count { path -> path == "/v1/auth/login" }, "one press, one request: $asked")
        }
    }

    // ── A provider ──────────────────────────────────────────────────────────

    private fun ownedDevice() {
        answers["/v1/setup/status"] = Answer(200, setup(required = false))
    }

    // csd-case: CSD-081 provider=refused
    @Test
    fun aRefusedProviderSignInIsSaidByItsReasonAndTheWrongAccountHasItsCard() {
        ownedDevice()
        for ((status, id) in listOf(403 to NO_LOCAL_IDENTITY, 401 to "auth.oauth.native_token_invalid", 400 to "auth.oauth.malformed_body", 409 to OWNER_PENDING)) {
            answers["/v1/auth/native/google"] = Answer(status, refusal(id))
            Drawn().use {
                it.press("btn_google_signin")
                assertEquals(said(id), text("txt_login_refusal"), id)
                assertEquals(id == NO_LOCAL_IDENTITY, drawn("card_observer_blocked"), id)
                assertNothingRaw(id)
                if (id != NO_LOCAL_IDENTITY) return@use
                // The card's first way out is the same sign-in: it is kept, and the card is gone.
                answers["/v1/auth/native/google"] = Answer(200, session("SYSTEM_ADMIN"))
                it.press("btn_choose_different_account")
                assertEquals(listOf("session-1"), it.sessions.toList())
                assertFalse(drawn("card_observer_blocked"))
            }
        }
    }

    // csd-case: CSD-081 provider=failed
    @Test
    fun aProviderSignInTheDeviceCouldNotCheckIsNoRefusal() {
        ownedDevice()
        val broken = listOf(
            Answer(503, refusal("auth.oauth.store_unavailable")) to "auth.oauth.store_unavailable",
            Answer(501, refusal("auth.oauth.provider_unavailable")) to "auth.oauth.provider_unavailable",
            Answer(500, NODES_ENGLISH) to LOGIN_NO_ANSWER,
            Answer(400, """{"error":"$NODES_ENGLISH"}""") to LOGIN_NO_ANSWER,
            Answer(200, """{"unexpected":true,"id_token":"$PROVIDER_TOKEN"}""") to LOGIN_NO_ANSWER,
        )
        for ((answer, key) in broken) {
            answers["/v1/auth/native/google"] = answer
            Drawn().use {
                it.press("btn_google_signin")
                assertEquals(said(key), text("txt_login_no_answer"), "$answer")
                assertFalse(drawn("card_observer_blocked") || drawn("txt_login_refusal"), "$answer")
                assertNothingRaw("$answer")
            }
        }
    }

    // csd-case: CSD-081 provider=done:session
    // csd-case: CSD-081 provider=done:not_linked
    @Test
    fun anObserversSessionIsNotKeptOverTheOwners() {
        ownedDevice()
        answers["/v1/auth/native/google"] = Answer(200, session("OBSERVER"))
        Drawn(ownerHeld = true).use {
            it.press("btn_google_signin")
            assertEquals(said(SIGNIN_NOT_LINKED_KEY), text("txt_login_not_linked"))
            assertEquals(emptyList(), it.sessions.toList())
        }
        Drawn(ownerHeld = false).use {
            it.press("btn_google_signin")
            assertEquals(listOf("session-1"), it.sessions.toList())
        }
    }

    /** The provider's token is good and the device does not say whether it was set up: that is no reason to set it up. */
    @Test
    fun aProviderSignInAsksWhoOwnsTheDeviceAndTakesNoAnswerForNothingElse() {
        answers["/v1/auth/native/google"] = Answer(200, session("SYSTEM_ADMIN"))
        for (answer in listOf(Answer(503, """{"error":"$NODES_ENGLISH"}"""), Answer(200, "<html/>"), Answer(500))) {
            answers["/v1/setup/status"] = answer
            answers["/v1/setup/owned-nodes"] = answer
            Drawn().use {
                it.press("btn_google_signin")
                assertEquals(said(LOGIN_NO_ANSWER), text("txt_login_no_answer"), "$answer")
                assertEquals(emptyList(), it.wizard.toList(), "$answer opened the wizard")
            }
        }
        assertFalse("/v1/auth/native/google" in asked, "nobody was signed in: $asked")
        // It will not say over the network, and it has an owner to say no with: the sign-in itself asks.
        answers["/v1/setup/status"] = Answer(403, refusal("auth.loopback_only"))
        Drawn().use { it.press("btn_google_signin"); assertEquals(listOf("session-1"), it.sessions.toList()) }
        // It says that nobody owns it.
        answers["/v1/setup/status"] = Answer(200, setup(required = true))
        answers["/v1/setup/owned-nodes"] = Answer(200, """{"owner":null,"nodes":[]}""")
        Drawn().use { it.press("btn_google_signin"); assertEquals(1, it.wizard.size) }
    }

    /** Kept until the device has an owner: a 200 with no session in it, and with the provider's token, which is nobody's to read. */
    @Test
    fun aSignInTheDeviceKeepsIsSaidAsKeptAndItsTokenIsInNoMessage() {
        ownedDevice()
        answers["/v1/auth/native/google"] = Answer(200, """{"held":true,"hold":"hold-1","provider":"google","id_token":"$PROVIDER_TOKEN"}""")
        Drawn().use {
            it.press("btn_google_signin")
            assertEquals(said(HELD_UNTIL_OWNER), text("txt_login_refusal"))
            assertFalse(drawn("card_observer_blocked"))
            assertNothingRaw("held")
        }
    }

    /** An answer the app cannot read holds a session all the same. That it could not be read is said, and nothing of it. */
    @Test
    fun anAnswerThatCannotBeReadIsInNoMessage() {
        val unreadable = Answer(200, """{"access_token":"$PROVIDER_TOKEN","expires_in":"soon"}""")
        for (path in listOf("/v1/auth/login", "/v1/auth/native/google", "/v1/auth/native/apple")) answers[path] = unreadable
        val failures = runBlocking {
            listOf(
                runCatching { api.login("ada", "secret") },
                runCatching { api.nativeAuth(PROVIDER_TOKEN, null, "google") },
                runCatching { api.nativeAuth(PROVIDER_TOKEN, null, "apple") },
            )
        }
        for (failure in failures) {
            val told = generateSequence(assertNotNull(failure.exceptionOrNull())) { it.cause }.joinToString()
            assertFalse(PROVIDER_TOKEN in told, "a token in the message of a failure ends up in a log: $told")
        }
    }

    // ── What the screens ask before anybody signs in ────────────────────────

    // csd-case: CSD-081 providers=failed
    @Test
    fun aSignInIsOffOnlyWhereTheDeviceSaidThatItHasNone() {
        suspend fun offered(answer: Answer): Boolean {
            answers["/v1/auth/oauth/providers"] = answer
            return providerOffered("google") { api.getOAuthProviders(url) }
        }
        runBlocking {
            assertTrue(offered(Answer(200, """{"providers":[{"provider":"google","client_id":"c"}]}""")))
            assertFalse(offered(Answer(200, """{"providers":[]}""")), "it answered, and has none")
            for (none in listOf(Answer(503), Answer(500, NODES_ENGLISH), Answer(404), Answer(200, "<html/>"), Answer(200, "{}"))) {
                assertTrue(offered(none), "$none is not a no")
            }
        }
    }

    @Test
    fun whoOwnsTheDeviceIsWhatItSaidOrNothing() {
        suspend fun owner(answer: Answer): OwnerSaid? {
            answers["/v1/auth/owner-hint"] = answer
            return ownerOfThisDevice { api.readOwnerHint(url) }
        }
        runBlocking {
            assertEquals(
                OwnerSaid(OwnerHint("eri***@gmail.com", "Eric", "oauth", "google")),
                owner(Answer(200, """{"owner_hint":{"masked_email":"eri***@gmail.com","first_name":"Eric","auth_type":"oauth","oauth_provider":"google"}}""")),
            )
            assertEquals(OwnerSaid(null), owner(Answer(200, """{"owner_hint":null}""")), "it answered: nobody")
            for (none in listOf(Answer(503, refusal("auth.owner_hint.store_unavailable")), Answer(404), Answer(200, "<html/>"))) {
                assertNull(owner(none), "$none names nobody and is not 'nobody'")
            }
        }
    }

    // csd-case: CSD-080 setup=ok
    // csd-case: CSD-080 owner_seen=ok
    // csd-case: CSD-080 setup.kind=first_run
    // csd-case: CSD-080 setup.kind=owned
    @Test
    fun whetherTheDeviceHasAnOwnerIsReadFromBothItsStores() {
        fun answer(status: Answer, owned: Answer): OwnerAnswer {
            answers["/v1/setup/status"] = status
            answers["/v1/setup/owned-nodes"] = owned
            return runBlocking { askOwnerOnce(NodeOwnerReads { url }) }
        }
        val nobody = Answer(200, """{"owner":null,"nodes":[]}""")
        val eric = Answer(200, """{"owner":"key-eric","nodes":[]}""")
        assertEquals(OwnerAnswer.Owned, answer(Answer(200, setup(required = false)), nobody))
        assertEquals(OwnerAnswer.Owned, answer(Answer(200, setup(required = true)), eric), "an owner on record while setup has more to do")
        assertEquals(OwnerAnswer.FirstRun, answer(Answer(200, setup(required = true)), nobody))
        assertEquals("auth.loopback_only", assertIs<OwnerAnswer.Refused>(answer(Answer(403, refusal("auth.loopback_only")), nobody)).textKey)
        for (broken in listOf(Answer(503), Answer(500, NODES_ENGLISH), Answer(200, "<html/>"))) {
            assertIs<OwnerAnswer.NotKnown>(answer(broken, nobody), "$broken is no new device")
            assertIs<OwnerAnswer.NotKnown>(answer(Answer(200, setup(required = true)), broken), "$broken is not 'nobody'")
        }
    }

    private fun session(role: String) =
        """{"access_token":"session-1","token_type":"bearer","expires_in":3600,"role":"$role","user_id":"wa-1"}"""

    private fun setup(required: Boolean) =
        """{"data":{"is_first_run":$required,"config_exists":${!required},"setup_required":$required},"metadata":{}}"""

    private companion object {
        /** What a node says for its log and for whoever writes a client. */
        const val NODES_ENGLISH = "wa_cert row unreadable at 0x1f"
        const val PROVIDER_TOKEN = "provider-token-in-a-test"
    }
}
