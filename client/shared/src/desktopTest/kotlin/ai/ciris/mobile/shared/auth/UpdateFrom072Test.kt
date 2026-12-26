package ai.ciris.mobile.shared.auth

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.platform.SecureStorage
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.prefs.Preferences
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * The first start after an update from a version that kept no note of whose a session is (0.7.2), with what that version
 * left in the store (CSD-081 section 4.2). Whoever stays signed in notices nothing; Login speaks only to whom nothing brings back.
 */
class UpdateFrom072Test {
    private val home = Files.createTempDirectory("update-072").toFile()
    private val kept = Preferences.userRoot().node("ai.ciris.test.update.072")
    private val store = SecureStorage(home, home) { kept }

    /** This device's node: each request as `METHOD path authorization body`. */
    private val asked = CopyOnWriteArrayList<String>()
    private var token = 200 to """{"access_token":"new-session","role":"SYSTEM_ADMIN","remember_token":"rem:second","remember_expires_in":7776000}"""
    private val node = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            val path = ex.requestURI.path
            asked += "${ex.requestMethod} $path ${ex.requestHeaders.getFirst("Authorization") ?: "-"} ${ex.requestBody.readBytes().decodeToString()}"
            val (status, body) = when (path) {
                "/v1/auth/signin-state" -> 200 to """{"claimed":true,"owner_signin":{"remember":true,"link":true,"owner_password":true}}"""
                "/v1/auth/remember/session" -> token
                else -> 404 to "{}"
            }
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(status, body.length.toLong()); ex.responseBody.use { it.write(body.toByteArray()) }
        }
        start()
    }
    private val url = "http://127.0.0.1:${node.address.port}"

    @AfterTest
    fun gone() { node.stop(0); kept.removeNode(); home.deleteRecursively() }

    /** One start: what the launch in CIRISApp does with the store, with the real client and the real way to stay signed in. */
    private suspend fun start(at: String = url, own: String = url): Pair<LaunchSession, CIRISApiClient> {
        val client = CIRISApiClient(at, null)
        val stay = StaySignedIn(
            routes = object : RememberRoutes {
                override suspend fun remember(bearer: String, at: String) = client.issueRememberToken(bearer, at)
                override suspend fun session(rememberToken: String, at: String) = client.sessionFromRememberToken(rememberToken, at)
                override suspend fun forget(rememberToken: String, bearer: String?, at: String) = client.forgetRememberToken(rememberToken, bearer, at)
            },
            store = store.asRememberStore(), allowed = { true }, at = { client.baseUrl }, own = { own },
            gate = { authRouteGate(client.getSigninState(client.baseUrl), OwnerSigninRoute.REMEMBER) },
        )
        val tried = store.keptSession()?.takeIf { it.from == deviceAt(client.baseUrl) }?.also { client.knowSession(it.token, it.from) }?.token
        val launch = stay.launchSession(tried) { client.sessionLiveness(it) }
        if (launch is LaunchSession.Use && launch.fromRemember) {
            client.setAccessToken(launch.token)
            store.keepSession(launch.token, client.sessionDevice(launch.token)).getOrThrow()
        }
        return launch to client
    }

    private suspend fun leftBy072(remember: String?) {
        store.saveAccessToken("old-session").getOrThrow()
        remember?.let { store.save(REMEMBER_TOKEN_KEY, it).getOrThrow(); store.save(REMEMBER_ISSUED_AT_KEY, "1").getOrThrow() }
    }

    @Test
    fun whoStaysSignedInGetsASessionWithItsNoteAndIsAskedNothing() = runBlocking<Unit> {
        leftBy072("rem:first")
        val (launch, client) = start()
        assertEquals(LaunchSession.Use("new-session", fromRemember = true), launch)
        assertTrue(asked.none { "old-session" in it }, "the session of which nobody knows whose it is goes nowhere: ${asked.size}")
        assertEquals("new-session ${deviceAt(url)}", store.keptSession()?.let { "${it.token} ${it.from}" })
        assertFalse(store.keepsUnknownSession(), "Login has nothing to say about it any more")
        assertEquals("rem:second $url", store.asRememberStore().read()?.let { "${it.token} ${it.from}" })
        assertEquals("new-session", client.sessionToSend(url))

        // And the start after it opens on that session, without the token.
        asked.clear()
        assertEquals(LaunchSession.Use("new-session", fromRemember = false), start().first)
        assertTrue(asked.none { "/v1/auth/remember" in it }, "${asked.map { it.substringBefore(" Bearer") }}")
    }

    @Test
    fun whoeverHasNothingThatBringsThemBackIsAskedOnceMoreAndTold() = runBlocking<Unit> {
        leftBy072(null)
        assertIs<LaunchSession.SignIn>(start().first)
        assertTrue(store.keepsUnknownSession(), "the sentence stands on Login")
        // One the device has ended says no more than none.
        token = 401 to """{"error":{"reason_id":"auth.remember.unknown"}}"""
        leftBy072("rem:ended")
        assertIs<LaunchSession.SignIn>(start().first)
        assertTrue(store.keepsUnknownSession())
        assertTrue(asked.none { "old-session" in it })
    }

    /** Two on one computer differ in their port alone. The one in the other's place gets no token, and its no ends none. */
    @Test
    fun anotherCirisOnThisComputerGetsNothingAndTheTokenStays() = runBlocking<Unit> {
        token = 401 to """{"error":{"reason_id":"auth.remember.unknown"}}"""
        for ((issuer, own) in listOf<Pair<String?, String>>("http://127.0.0.1:4243" to url, null to "http://localhost:4243")) {
            store.asRememberStore().write(KeptRemember("rem:first", 1L, issuer))
            assertEquals(LaunchSession.SignIn(RememberResume.NothingKept), start(at = url, own = own).first)
            assertTrue(asked.none { "rem:first" in it }, "asked: ${asked.map { it.substringBefore(" {") }}")
            assertEquals("rem:first $issuer", store.asRememberStore().read()?.let { "${it.token} ${it.from}" })
        }
        // Its own no does end it, under any of this computer's names.
        store.asRememberStore().write(KeptRemember("rem:first", 1L, addressOf(url.replace("127.0.0.1", "localhost"))))
        assertIs<RememberResume.Ended>(assertIs<LaunchSession.SignIn>(start().first).resume)
        assertEquals(null, store.asRememberStore().read())
    }

    /** The launch is in CIRISApp, which can't be drawn here: its order is read. The sentence belongs to the way to Login alone. */
    @Test
    fun theAppSaysItOnlyOnTheWayToLogin() {
        val app = File("src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt").readText()
        assertTrue("own = { CIRISApiClient.LOCAL_NODE_URL }," in app && "at = { apiClient.baseUrl }," in app)
        for (going in listOf("staySignedIn.goesOn(it); adoptSession(it)", "staySignedIn.goesOn(renewed)", "staySignedIn.goesOn(kept)", "staySignedIn.goesOn(cirisToken)")) assertTrue(going in app, going)
        assertEquals(1, Regex("""mobile\.login_once_more""").findAll(app).count())
        val signIn = app.substringAfter("staySignedIn.launchSession(tried)").substringAfter("is ai.ciris.mobile.shared.auth.LaunchSession.SignIn -> {").substringBefore("\n                            }")
        assertTrue("if (tried == null && lockAtLaunch.signInOnce && secureStorage.keepsUnknownSession()) setupNoticeKey = \"mobile.login_once_more\"" in signIn, signIn)
        assertTrue("secureStorage.keepSession(token, apiClient.sessionDevice(token))" in app.substringAfter("val adoptSession: suspend").substringBefore("\n    }"), "the new session is kept with its note")
    }
}
