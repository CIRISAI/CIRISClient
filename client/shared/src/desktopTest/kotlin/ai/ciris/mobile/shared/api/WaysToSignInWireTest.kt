package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.auth.ClientWays
import ai.ciris.mobile.shared.auth.SignInWay
import ai.ciris.mobile.shared.auth.WaysAnswer
import ai.ciris.mobile.shared.auth.WaysOffer
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The ways to sign in over a socket, as CIRISServer 0.7.10's session wrote its answers down on 2026-12-25 (CSD-154 section 3). No server was asked. */
class WaysToSignInWireTest {
    private val seen: MutableList<String> = CopyOnWriteArrayList()
    private var state = """{"claimed":true,"web_hold":["google","apple"],"owner_signin":{"link":true,"owner_password":true,"links":true}}"""
    private var status = 200
    private var answer = """{"session":"next-session","others_ended":true}"""
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            val body = ex.requestBody.readBytes().decodeToString()
            val path = ex.requestURI.path
            seen += "${ex.requestMethod} $path ${ex.requestHeaders.getFirst("Authorization") ?: "-"} $body".trim()
            val (code, out) = when (path) {
                "/v1/auth/signin-state" -> 200 to state
                "/v1/auth/me" -> 200 to """{"wa_id":"w","role":"$role"}"""
                "/v1/auth/oauth/links" -> 200 to """{"links":[{"id":"l1","provider":"google","account":"e…c@example.com","linked_at":"2026-12-20T10:00:00Z"},{"id":"l2","provider":"apple","account":null,"linked_at":null}],"password":false}"""
                else -> status to answer
            }
            val b = out.toByteArray(); ex.responseHeaders.add("Content-Type", "application/json"); ex.sendResponseHeaders(code, b.size.toLong()); ex.responseBody.use { it.write(b) }
        }
        start()
    }
    private val url = "http://127.0.0.1:${server.address.port}"
    @AfterTest fun stop() = server.stop(0)

    /** What the device names, among its other features. */
    private var words = setOf("auth:own-sign-ins", "auth:end-all-sessions")
    private var role = "SYSTEM_ADMIN"
    private fun ways(client: CIRISApiClient) = ClientWays(client, { setOf("google", "apple") }, { it in words }, { change -> change() })
    private fun client() = CIRISApiClient(url).also { it.setAccessToken("s1", url) }

    @Test
    fun theListAndWhatIsOffered() = runBlocking {
        val w = ways(client())
        assertEquals(WaysOffer(listOf("apple", "google"), password = true, endOthers = true, endEverybody = true), w.offer())
        val l = w.list()
        assertEquals(listOf(SignInWay("l1", "google", "e…c@example.com", "2026-12-20T10:00:00Z"), SignInWay("l2", "apple")), l.links)
        assertEquals("GET /v1/auth/oauth/links Bearer s1", seen.last())
        // A server before 0.7.10, and an app that isn't on the device itself: no such thing.
        words = emptySet()
        assertNull(w.offer())
        val before = seen.size
        assertNull(ways(CIRISApiClient("http://192.0.2.1:4243")).offer()); assertEquals(before, seen.size)
    }

    /** Each control by its own word, whatever else the device says: with the second alone there is no list, and it is the owner's. */
    @Test
    fun eachWordOffersItsOwn() = runBlocking {
        val w = ways(client())
        words = setOf("auth:own-sign-ins")
        assertEquals(WaysOffer(listOf("apple", "google"), password = true, endOthers = true, endEverybody = false), w.offer())
        words = setOf("auth:end-all-sessions")
        assertEquals(WaysOffer(endEverybody = true, list = false), w.offer())
        assertEquals("GET /v1/auth/me Bearer s1", seen.last(), "and no list is asked for")
        role = "OBSERVER"; assertNull(w.offer(), "nobody else is offered it")
        // The word alone says it: a device that names a list elsewhere and not the word has none.
        words = emptySet(); role = "SYSTEM_ADMIN"; assertNull(w.offer())
    }

    @Test
    fun everyChangeAsItIsSent() = runBlocking {
        val c = client(); val w = ways(c)
        val a = assertIs<WaysAnswer.Done>(w.remove("l1"))
        assertEquals("next-session", a.session); assertEquals(true, a.othersEnded); assertTrue("next" !in a.toString())
        w.add("apple", "hold-1", null); w.add("google", null, "tok"); w.password("long enough", "eric"); w.password("long enough", null); w.endOthers(false); w.endOthers(true)
        assertEquals(listOf(
            "POST /v1/auth/oauth/unlink Bearer s1 {\"id\":\"l1\"}",
            "POST /v1/auth/oauth/link Bearer s1 {\"provider\":\"apple\",\"hold\":\"hold-1\"}",
            "POST /v1/auth/oauth/link Bearer s1 {\"provider\":\"google\",\"id_token\":\"tok\"}",
            "POST /v1/auth/owner/password Bearer s1 {\"password\":\"long enough\",\"username\":\"eric\"}",
            "POST /v1/auth/owner/password Bearer s1 {\"password\":\"long enough\"}",
            "POST /v1/auth/sessions/end Bearer s1 {\"keep_this\":true}",
            "POST /v1/auth/sessions/end-all Bearer s1 {\"keep_this\":true}",
        ), seen.toList())
        // The session it made is this device's: it goes to it, and the next call carries it.
        c.setAccessToken("next-session"); w.list(); assertEquals("GET /v1/auth/oauth/links Bearer next-session", seen.last())
    }

    @Test
    fun aNoHasItsIdAndAFailureIsNone() = runBlocking {
        val w = ways(client())
        status = 409; answer = """{"error":"last","reason_id":"auth.oauth.link_last_way_in"}"""
        assertEquals(WaysAnswer.Refused("auth.oauth.link_last_way_in"), w.remove("l1"))
        status = 503; assertEquals(WaysAnswer.NoAnswer, w.remove("l1"))
        // The password as the server's session answered it on 2026-12-25: set, and the others couldn't be ended; and a server that doesn't say.
        status = 200; answer = """{"password_set":true,"wa_id":"w","others_ended":false}"""; assertEquals(false, assertIs<WaysAnswer.Done>(w.password("long enough", null)).othersEnded)
        answer = """{"password_set":true,"wa_id":"w"}"""; assertNull(assertIs<WaysAnswer.Done>(w.password("long enough", null)).othersEnded)
        status = 200; answer = """{"unlinked":true}"""; assertNull(assertIs<WaysAnswer.Done>(w.remove("l1")).session)
    }
}
