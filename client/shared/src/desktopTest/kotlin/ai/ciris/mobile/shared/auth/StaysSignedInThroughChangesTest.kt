package ai.ciris.mobile.shared.auth

import ai.ciris.mobile.shared.api.CIRISApiClient
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **This device stays signed in through a change to the ways to sign in** (CSD-154, CSD-081 §4.2). The app's own client, routes and store
 * rules against a node over a socket with sessions and tokens of its own.
 */
class StaysSignedInThroughChangesTest {
    private var now = 1_800_000_000_000L

    /** What the node holds, and how it answers. */
    private inner class Node {
        val sessions = mutableSetOf("s1")
        val tokens = mutableSetOf("rem:1")
        val seen: MutableList<String> = CopyOnWriteArrayList()
        /** In place of a change's own answer: a status, or 0 for a connection that ends. [made]: it was made all the same. */
        var change: Int = 200
        var made = true
        /** In place of the answer to `POST /v1/auth/remember`. */
        var remember: Int = 200
        var offersRemember = true
        /** Held until the test lets go. */
        var gate: CompletableDeferred<Unit>? = null
        private var n = 1

        val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            executor = java.util.concurrent.Executors.newCachedThreadPool()
            createContext("/") { ex ->
                val body = ex.requestBody.readBytes().decodeToString()
                val path = ex.requestURI.path
                val bearer = ex.requestHeaders.getFirst("Authorization")?.removePrefix("Bearer ")
                val held = Regex("\"remember_token\":\"([^\"]+)\"").find(body)?.groupValues?.get(1)
                seen += path.removePrefix("/v1/auth/") + (bearer?.let { " $it" } ?: "") + (held?.let { " $it" } ?: "")
                val (status, out) = when (path) {
                    "/v1/auth/signin-state" -> 200 to """{"claimed":true,"owner_signin":{"remember":$offersRemember,"owner_password":true,"links":true}}"""
                    "/v1/auth/me" -> if (bearer in sessions) 200 to """{"wa_id":"w"}""" else 401 to """{"reason_id":"auth.session.invalid"}"""
                    "/v1/auth/remember" -> when {
                        remember != 200 -> remember to """{"error":"no","reason_id":"auth.remember.store_unavailable"}"""
                        bearer !in sessions -> 401 to """{"reason_id":"auth.session.invalid"}"""
                        else -> { val t = "rem:${++n}"; tokens += t; 200 to """{"remember_token":"$t","expires_in":7776000}""" }
                    }
                    "/v1/auth/remember/session" -> if (tokens.remove(held)) {
                        val t = "rem:${++n}"; tokens += t; sessions += "s-back"
                        200 to """{"access_token":"s-back","role":"SYSTEM_ADMIN","remember_token":"$t","remember_expires_in":7776000}"""
                    } else 401 to """{"error":"gone","reason_id":"auth.remember.unknown"}"""
                    "/v1/auth/remember/forget" -> { tokens.remove(held); 200 to "{}" }
                    in CHANGES -> {
                        gate?.let { runBlocking { it.await() } }
                        val all = path.endsWith("end-all")
                        if (change == 200 || made && change == 0) { tokens.clear(); sessions.retainAll(setOf(bearer)); if (all) { sessions.clear(); sessions += "s2" } }
                        change to if (change == 200) """{"done":true${if (all) ""","session":{"access_token":"s2"}""" else ""}}""" else """{"error":"no","reason_id":"auth.oauth.link_last_way_in"}"""
                    }
                    else -> 404 to "{}"
                }
                if (status == 0) { ex.close(); return@createContext }
                val b = out.toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json"); ex.sendResponseHeaders(status, b.size.toLong()); ex.responseBody.use { it.write(b) }
            }
            start()
        }
        val url = "http://127.0.0.1:${server.address.port}"
    }

    private val nodes = mutableListOf<Node>()
    private fun node(set: Node.() -> Unit = {}) = Node().apply(set).also { nodes += it }
    @AfterTest fun stop() = nodes.forEach { it.server.stop(0) }

    /** What is kept on the device outlives the app. */
    private class Store(var kept: KeptRemember?, var session: String? = "s1") : RememberStore {
        var full = false
        override suspend fun read() = kept
        override suspend fun write(kept: KeptRemember) { check(!full) { "the store is full" }; this.kept = kept }
        override suspend fun clear() { kept = null }
    }

    /** One run of the app over [store]: its client, what keeps it signed in, and the four changes as the page sends them. */
    private inner class App(node: Node, val store: Store, allowed: Boolean = true, at: String = node.url) {
        val said = mutableListOf<String>()
        val client = CIRISApiClient(at).also { c -> store.session?.let { c.setAccessToken(it, from = node.url) } }
        val stay = StaySignedIn(
            routes = object : RememberRoutes {
                override suspend fun remember(bearer: String, at: String) = client.issueRememberToken(bearer, at)
                override suspend fun session(rememberToken: String, at: String) = client.sessionFromRememberToken(rememberToken, at)
                override suspend fun forget(rememberToken: String, bearer: String?, at: String) = client.forgetRememberToken(rememberToken, bearer, at)
            },
            store = store, allowed = { allowed }, at = { at }, own = { at },
            gate = { authRouteGate(client.getSigninState(at), OwnerSigninRoute.REMEMBER) }, now = { now }, log = { said += it },
        )
        val ways = ClientWays(client, { emptySet() }, { true }, { change -> stay.through({ client.sessionToSend() }, ::adopt, change) })
        fun adopt(session: String) { client.setAccessToken(session, from = client.baseUrl); store.session = session }

        /** As the app opens: the kept session where the node holds it, else the token, else the sign-in screen (null). */
        suspend fun opens(): String? {
            val s = (stay.launchSession(store.session) { client.sessionLiveness(it) } as? LaunchSession.Use)?.token ?: return null
            adopt(s); stay.goesOn(s); stay.afterSession(s)
            return s
        }
    }

    private companion object {
        val CHANGES = setOf("/v1/auth/owner/password", "/v1/auth/oauth/unlink", "/v1/auth/sessions/end", "/v1/auth/sessions/end-all")
    }

    private val changes: List<Pair<String, suspend (WaysApi) -> WaysAnswer>> = listOf(
        "owner/password" to { it.password("long enough", null) }, "oauth/unlink" to { it.remove("l1") },
        "sessions/end" to { it.endOthers(everybody = false) }, "sessions/end-all" to { it.endOthers(everybody = true) },
    )

    private fun kept(node: Node, token: String = "rem:1", from: String = node.url) = KeptRemember(token, now, addressOf(from))

    @Test
    fun afterEachChangeANewTokenIsKeptThatTheNodeTakes() = runBlocking {
        for ((name, change) in changes) {
            val node = node(); val store = Store(kept(node)); val app = App(node, store)
            assertIs<WaysAnswer.Done>(change(app.ways), name)
            val with = if (name == "sessions/end-all") "s2" else "s1"
            assertEquals(listOf("$name s1", "signin-state", "remember $with"), node.seen.toList(), name)
            assertEquals("rem:2", store.kept?.token, name); assertEquals(now, store.kept?.issuedAtMs); assertEquals(addressOf(node.url), store.kept?.from)
            assertEquals(with, store.session, "$name: the session that goes on")
            assertTrue(store.kept!!.token in node.tokens, "$name: it is one the node holds")
            assertTrue(app.said.none { "rem:" in it || "s1" in it || "s2" in it }, "no token in the log: ${app.said}")
        }
    }

    /** The whole of it: a new password, the app closed, a day later the session is over, and it opens signed in. */
    @Test
    fun aDayAfterANewPasswordTheAppOpensSignedIn() = runBlocking {
        for ((name, change) in changes) {
            val node = node(); val store = Store(kept(node))
            change(App(node, store).ways)
            node.sessions.clear()
            assertEquals("s-back", App(node, store).opens(), "$name: no sign-in screen")
        }
    }

    /** Asking fails in every way there is: the change stands, the old token goes, and the next session asks. */
    @Test
    fun whereAskingFailsTheOldTokenGoesAndTheNextSessionAsks() = runBlocking {
        for (fails in listOf<Pair<String, (Node, Store) -> Unit>>(
            "no answer" to { n, _ -> n.remember = 0 }, "refused" to { n, _ -> n.remember = 403 }, "a fault" to { n, _ -> n.remember = 503 }, "not there" to { n, _ -> n.remember = 404 },
            "not offered" to { n, _ -> n.offersRemember = false }, "the store takes nothing" to { _, s -> s.full = true },
        )) {
            val node = node(); val store = Store(kept(node)); fails.second(node, store); val app = App(node, store)
            assertIs<WaysAnswer.Done>(app.ways.password("long enough", null), "${fails.first}: the change was made")
            assertNull(store.kept, fails.first)
            node.remember = 200; node.offersRemember = true; store.full = false
            app.stay.goesOn("s1"); app.stay.afterSession("s1")
            assertTrue(store.kept?.token in node.tokens, "${fails.first}: ${node.seen}")
        }
    }

    /** Whether the change was made isn't known: a new token where there is one, and else the old one stays, still due. */
    @Test
    fun aChangeWithNoAnswerKeepsTheOldTokenUnlessThereIsANewOne() = runBlocking {
        for (made in listOf(true, false)) {
            val asks = node { change = 0; this.made = made }; val a = Store(kept(asks))
            assertEquals(WaysAnswer.NoAnswer, App(asks, a).ways.password("long enough", null))
            assertEquals("rem:2", a.kept?.token); assertEquals(setOf("rem:2"), asks.tokens, "and the one it replaces isn't left behind")

            val node = node { change = 0; this.made = made; remember = 0 }; val store = Store(kept(node)); val app = App(node, store)
            assertEquals(WaysAnswer.NoAnswer, app.ways.password("long enough", null))
            assertEquals("rem:1", store.kept?.token, "it may still be good")
            node.remember = 200
            assertEquals("s1", App(node, store).opens())
            assertEquals("rem:2", store.kept?.token, "the next session asks, however young the old one is")
        }
    }

    /** The same where the old one couldn't even be marked as due: the next session in this run asks. */
    @Test
    fun aTokenThatCouldNotBeMarkedIsStillReplaced() = runBlocking {
        val node = node { change = 0; made = false; remember = 0 }; val store = Store(kept(node)).apply { full = true }; val app = App(node, store)
        assertEquals(WaysAnswer.NoAnswer, app.ways.password("long enough", null))
        assertEquals("rem:1", store.kept?.token)
        store.full = false; node.remember = 200
        app.stay.goesOn("s1"); app.stay.afterSession("s1")
        assertEquals("rem:2", store.kept?.token)
    }

    /** What the app gives it can't be drawn here, so it is read: every change goes through, and setup's own password is set before any token is asked for. */
    @Test
    fun theAppSendsEveryChangeThroughItAndSetupAsksOnlyWhenItIsDone() {
        val app = File("src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt").readText()
        val ways = app.substringAfter("ai.ciris.mobile.shared.auth.ClientWays(").substringBefore("StoredSeenWays(")
        assertTrue("staySignedIn.through(" in ways && "act = change," in ways && "adoptSessionNow(session); sessionRenewal.onFreshSession()" in ways, ways)
        assertEquals(1, Regex("""staySignedIn\.afterSession\(""").findAll(app).count(), "one place asks")
        assertTrue("LaunchedEffect(currentAccessToken) {\n        currentAccessToken?.let { staySignedIn.afterSession(it) }" in app)
        val setup = File("src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels").listFiles()!!.filter { it.name.startsWith("Setup") }
        assertTrue(setup.any { "setOwnerPassword(" in it.readText() } && setup.none { "issueRememberToken" in it.readText() || "afterSession" in it.readText() })
    }

    @Test
    fun aRefusedChangeLeavesEverythingAsItWas() = runBlocking {
        for ((name, change) in changes) {
            val node = node { this.change = 409 }; val store = Store(kept(node)); val was = store.kept!!
            assertEquals(WaysAnswer.Refused("auth.oauth.link_last_way_in"), change(App(node, store).ways), name)
            assertEquals(listOf("$name s1"), node.seen.toList())
            assertEquals(listOf(was.token, was.issuedAtMs, was.from), store.kept!!.let { listOf(it.token, it.issuedAtMs, it.from) }, name)
        }
    }

    /** Nothing kept, sign-in required every time, or a token another address issued: the change goes out and nothing else. */
    @Test
    fun whereNothingIsToBeKeptNothingIsAsked() = runBlocking {
        for ((name, store, allowed) in listOf(
            Triple("nothing kept", { _: Node -> Store(null) }, true), Triple("every time", { n: Node -> Store(kept(n)) }, false),
            Triple("another address", { n: Node -> Store(kept(n, from = "http://127.0.0.1:1")) }, true),
        )) {
            val node = node(); val s = store(node); val was = s.kept
            assertIs<WaysAnswer.Done>(App(node, s, allowed).ways.password("long enough", null), name)
            assertEquals(listOf("owner/password s1"), node.seen.toList(), name)
            assertEquals(was, s.kept, "$name: left alone")
        }
        // A new session is taken over all the same.
        val node = node(); val s = Store(null)
        App(node, s).ways.endOthers(everybody = true)
        assertEquals("s2", s.session)
    }

    /** The person leaves at once, and whatever ran the change is ended: it goes on to its end. */
    @Test
    fun leavingRightAfterThePressDoesNotStopIt() = runBlocking {
        val node = node { gate = CompletableDeferred() }; val store = Store(kept(node)); val app = App(node, store)
        val page = CoroutineScope(Dispatchers.Default + Job())
        val press = page.launch { app.ways.endOthers(everybody = true) }
        withTimeout(10_000) { while (node.seen.isEmpty()) kotlinx.coroutines.delay(5) }
        val left = launch(Dispatchers.Default) { press.cancelAndJoin() }
        kotlinx.coroutines.delay(50); node.gate!!.complete(Unit); left.join()
        assertEquals("s2", store.session); assertEquals("rem:2", store.kept?.token); assertTrue("rem:2" in node.tokens)
    }

    /** The app is closed before the answer is there, so nothing can be asked: its next start asks, though the session is good and the token young. */
    @Test
    fun anAppClosedInTheMiddleAsksAtItsNextStart() = runBlocking {
        val node = node { gate = CompletableDeferred() }; val store = Store(kept(node))
        val closed = CoroutineScope(Dispatchers.Default + Job()).launch { App(node, store).ways.password("long enough", null) }
        withTimeout(10_000) { while (node.seen.isEmpty()) kotlinx.coroutines.delay(5) }
        // The run is gone here; the store is what it left, and the node made the change.
        val left = Store(store.kept, store.session); node.tokens.clear()
        val again = App(node, left)
        assertEquals("s1", again.opens())
        assertTrue(left.kept?.token in node.tokens, "${node.seen}")
        node.sessions.clear()
        assertEquals("s-back", App(node, left).opens())
        node.gate!!.complete(Unit); closed.join()
    }
}
