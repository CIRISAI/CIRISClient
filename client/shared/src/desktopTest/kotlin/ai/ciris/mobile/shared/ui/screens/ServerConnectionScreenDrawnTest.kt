package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.Declares
import ai.ciris.mobile.shared.backend.BackendHold
import ai.ciris.mobile.shared.models.capability.BackendOwnership
import ai.ciris.mobile.shared.platform.NodeRoutes
import ai.ciris.mobile.shared.platform.PythonRuntimeProtocol
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.ConnectionStatus
import ai.ciris.mobile.shared.viewmodels.ServerConnectionViewModel
import ai.ciris.mobile.shared.viewmodels.recentConnectionTagSuffix
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.lifecycle.ViewModel
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.prefs.Preferences
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **What the connection screen draws, asks and moves** (CSD-084 §2.1): the whole page over real sockets, with nodes
 * whose answers change while it is open, a runtime that starts and stops one of them, and this device's own storage.
 */
class ServerConnectionScreenDrawnTest {

    /** A node on this machine. [url] is this device's own address; [elsewhere] is one the app takes for another device's. */
    private class Node(at: Int = 0) : AutoCloseable {
        @Volatile var says = 200 to """{"data":{"status":"ok"}}"""

        /** While set, an answer is held back. */
        @Volatile var held: CountDownLatch? = null

        /** What it says it is (`GET /v1/federation/conformance`), asked before the app connects to it. By default it doesn't say. */
        @Volatile var declares = 404 to """{"detail":"Not Found"}"""
        @Volatile var declaresHeld: CountDownLatch? = null
        val asks = AtomicInteger()

        /** Every other question. */
        val reads = AtomicInteger()
        val sessions = CopyOnWriteArrayList<String>()
        private val pool = Executors.newCachedThreadPool()
        private val server = HttpServer.create(InetSocketAddress("127.0.0.1", at), 0).apply {
            executor = pool
            createContext("/") { ex ->
                val whatItIs = ex.requestURI.path == "/v1/federation/conformance"
                (if (whatItIs) asks else reads).incrementAndGet()
                ex.requestHeaders.getFirst("Authorization")?.let { sessions += it }
                (if (whatItIs) declaresHeld else held)?.await(20, TimeUnit.SECONDS)
                val (status, out) = if (whatItIs) declares else if (ex.requestURI.path == "/v1/system/health") says else 404 to """{"detail":"Not Found"}"""
                val bytes = out.toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                runCatching {
                    ex.sendResponseHeaders(status, bytes.size.toLong())
                    ex.responseBody.use { it.write(bytes) }
                }
            }
            start()
        }
        val port = server.address.port
        val url = "http://127.0.0.1:$port"
        val elsewhere = "http://127.1:$port"
        override fun close() { held?.countDown(); declaresHeld?.countDown(); server.stop(0); pool.shutdownNow() }
    }

    /** What the app holds of the node it runs here. */
    private class Runtime(
        override val serverUrl: String,
        override val backendOwnership: BackendOwnership = BackendOwnership.LAUNCHED,
        override val runsNode: Boolean = true,
        override val closesBy: String? = null,
        val onStop: () -> Unit = {},
        val onStart: suspend () -> Result<String> = { Result.failure(IllegalStateException("not in this test")) },
    ) : PythonRuntimeProtocol {
        val stops = AtomicInteger()
        val starts = AtomicInteger()
        override fun shutdown() { stops.incrementAndGet(); onStop() }
        override suspend fun startServer(): Result<String> { starts.incrementAndGet(); return onStart() }
        override suspend fun startPythonServer(onStatus: ((String) -> Unit)?) = startServer()
        override suspend fun initialize(pythonHome: String) = Result.success(Unit)
        override fun injectPythonConfig(config: Map<String, String>) {}
        override suspend fun checkHealth() = Result.success(true)
        override suspend fun getServicesStatus() = Result.success(0 to 0)
        override suspend fun getPrepStatus() = Result.success(0 to 0)
        override fun isInitialized() = true
        override fun isServerStarted() = true
    }

    private val nodes = mutableListOf<Node>()
    private val made = mutableListOf<ViewModel>()
    private val home = Files.createTempDirectory("connection-").toFile()
    private val kept: Preferences = Preferences.userRoot().node("ai.ciris.test.connection")

    /** This device's storage answers nothing while set. */
    @Volatile private var storageBroken = false
    private val storage = SecureStorage(home, home) { if (storageBroken) error("the store is closed") else kept }

    @BeforeTest fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined); FirstRunKit.arm(); BackendHold.release() }
    @AfterTest fun tearDown() {
        FirstRunKit.disarm()
        nodes.forEach { it.close() }
        stopViewModels(made)
        Dispatchers.resetMain()
        BackendHold.release()
        NodeRoutes.assistantPort = NodeRoutes.ASSISTANT_PORT
        NodeRoutes.nodePort = NodeRoutes.NODE_READ_PORT
        kept.removeNode()
        home.deleteRecursively()
    }

    private fun node(port: Int = 0) = Node(port).also { nodes += it }

    private fun model(client: CIRISApiClient, runtime: PythonRuntimeProtocol? = null) =
        ServerConnectionViewModel(client, runtime, storage).also { made += it; it.roundMs = 50; it.settleMs = 0 }

    private fun client(url: String) = CIRISApiClient(url, "session-of-this-device")

    private inner class Page(val vm: ServerConnectionViewModel, private val scene: FirstRunKit.Scene) {
        fun text(tag: String): String? = FirstRunKit.registered[tag]?.text
        fun drawn(tag: String) = tag in FirstRunKit.registered
        fun press(tag: String) = until("$tag takes a press") { TestAutomation.triggerClick(tag) }
        fun takesNoPress(tag: String) = assertTrue(drawn(tag) && !TestAutomation.triggerClick(tag), "$tag is drawn and off")
        /** Into the field, once it is there: opening the page empties it. */
        fun type(address: String) {
            until("the field") { drawn("input_server_url") }
            TestAutomation.requestTextInput("input_server_url", address, clearFirst = true)
            until("$address in the field") { text("input_server_url") == address }
        }

        fun until(what: String, cond: Page.() -> Boolean) {
            val end = System.nanoTime() + 20_000_000_000
            while (true) {
                scene.frames(2)
                if (cond()) return
                assertTrue(System.nanoTime() < end, "not in 20 s: $what. Drawn: ${FirstRunKit.registered.mapValues { it.value.text }}")
                Thread.sleep(10)
            }
        }

        fun isIn(state: String, word: ConnectionStatus) = until("$state, $word") { text("state_server_status") == state && text("txt_server_status") == word.name }

        /** Three rounds of the page's own read, and what they came to is drawn. */
        fun rounds(node: Node, n: Int = 3) { val from = node.reads.get(); until("$n more rounds") { node.reads.get() >= from + n }; scene.frames(3) }

        /** Half a second of the page with nothing awaited: ten rounds. */
        fun later() = repeat(10) { scene.frames(2); Thread.sleep(50) }
    }

    private fun page(vm: ServerConnectionViewModel, read: Page.() -> Unit) {
        FirstRunKit.registered.clear()
        FirstRunKit.Scene(460, 1600, 1f) { FirstRunKit.Themed { ServerConnectionScreen(vm, onBack = {}) } }.use { Page(vm, it).read() }
    }

    private fun recent(node: String, part: String = "row_server_recent") = "${part}_${recentConnectionTagSuffix(node)}"

    // ── what the node says ──

    // csd-case: CSD-084 health=failed
    @Test
    fun aNodeThatDoesNotAnswerIsSaidToGiveNoAnswerUntilThePersonClosesTheLine() {
        val here = node()
        page(model(client(here.url))) {
            isIn("populated", ConnectionStatus.CONNECTED_LOCAL)
            here.says = 502 to "<html>bad gateway</html>"
            isIn("error", ConnectionStatus.ERROR)
            assertEquals("CIRIS doesn't answer at ${here.url}. The app keeps trying.", text("txt_server_error"))
            assertFalse(drawn("chip_server_health"), "what it said before is not what it says now")
            rounds(here)
            assertTrue(drawn("txt_server_error"), "a further round doesn't take the line away")

            press("btn_server_error_close")
            rounds(here)
            assertFalse(drawn("txt_server_error"), "closed, it stays closed while the same node stays silent")
            assertEquals("ERROR", text("txt_server_status"))

            here.says = 200 to """{"data":{"status":"ok"}}"""
            isIn("populated", ConnectionStatus.CONNECTED_LOCAL)
            here.says = 503 to ""
            until("the next silence is said") { drawn("txt_server_error") }
        }
    }

    // csd-case: CSD-084 health=ok
    @Test
    fun whatTheNodeSaysOfItselfAndOfItsAssistantIsDrawnAsItCame() {
        val here = node()
        here.says = 200 to """{"data":{"status":"degraded","degraded_mode":true}}"""
        page(model(client(here.url))) {
            isIn("populated", ConnectionStatus.CONNECTED_LOCAL)
            assertEquals("degraded", text("chip_server_health"))
            assertFalse(drawn("chip_server_assistant"), "this node names no assistant")

            here.says = 200 to """{"data":{"status":"ok","cognitive_state":"SHUTDOWN"}}"""
            until("the assistant's state") { text("chip_server_assistant") == "SHUTDOWN" }
            assertEquals("ok", text("chip_server_health"))
            assertEquals("populated", text("state_server_status"), "an assistant that is stopping is an answer, not a failure")
            assertFalse(drawn("txt_server_error"))
        }
    }

    /** An answer that says no `status` is no node's: something else answers at the address. */
    @Test
    fun anAnswerThatIsNotANodesIsNoAnswer() {
        val here = node()
        here.says = 200 to """{"hello":"world"}"""
        page(model(client(here.url))) {
            isIn("error", ConnectionStatus.ERROR)
            assertFalse(drawn("chip_server_health"))
        }
    }

    @Test
    fun nothingIsSaidOfANodeBeforeItAnswersOnThisVisitAndOnTheNext() {
        val here = node()
        val vm = model(client(here.url))
        page(vm) { isIn("populated", ConnectionStatus.CONNECTED_LOCAL) }
        val gate = CountDownLatch(1).also { here.held = it }
        page(vm) {
            isIn("loading", ConnectionStatus.CONNECTING)
            assertFalse(drawn("chip_server_health") || drawn("txt_server_error"))
            gate.countDown()
            isIn("populated", ConnectionStatus.CONNECTED_LOCAL)
        }
    }

    @Test
    fun theHealthReadCarriesNoSession() {
        val here = node(); val other = node()
        page(model(client(here.url))) {
            isIn("populated", ConnectionStatus.CONNECTED_LOCAL)
            type(other.elsewhere)
            press("btn_connect")
            isIn("populated", ConnectionStatus.CONNECTED_REMOTE)
            rounds(other)
        }
        assertEquals(emptyList<String>(), here.sessions + other.sessions, "the route asks for none, and one address was typed")
    }

    // ── the address ──

    // csd-case: CSD-084 connect=done
    @Test
    fun theAddressDrawnAndRememberedIsTheOneTheAppAsks() {
        val here = node()
        NodeRoutes.assistantPort = 1; NodeRoutes.nodePort = here.port
        val vm = model(client("http://127.0.0.1:2"))
        page(vm) {
            type("127.0.0.1:1")
            press("btn_connect")
            isIn("populated", ConnectionStatus.CONNECTED_LOCAL)
            assertEquals(here.url, text("txt_server_url"), "the assistant's address names its node")
            assertEquals("Connected to ${here.url}.", text("txt_server_outcome"))
            assertTrue(drawn(recent(here.url)), "${FirstRunKit.registered.keys}")
            assertTrue(drawn("chip_server_current.${recentConnectionTagSuffix(here.url)}"))
            assertEquals("", vm.state.value.typed, "the field is free for the next")
        }
    }

    @Test
    fun aMoveMadeElsewhereIsFollowed() {
        val here = node(); val other = node()
        val client = client(here.url)
        page(model(client)) {
            isIn("populated", ConnectionStatus.CONNECTED_LOCAL)
            client.updateBaseUrl(other.elsewhere)
            isIn("populated", ConnectionStatus.CONNECTED_REMOTE)
            assertEquals(other.elsewhere, text("txt_server_url"))
            assertEquals("Remote", text("chip_server_place"))
            assertTrue(drawn("btn_disconnect"))
        }
    }

    // ── a press ──

    // csd-case: CSD-084 recall=done
    @Test
    fun aPressIsTheOnlyReadOutAndEveryOtherSaysWhyItIsOff() {
        val here = node(); val other = node(); val third = node()
        runBlocking { storage.save("recent_server_connections", """["${here.url}","${third.elsewhere}"]""") }
        val vm = model(client(here.url), Runtime(here.url))
        page(vm) {
            isIn("populated", ConnectionStatus.CONNECTED_LOCAL)
            assertFalse(drawn("btn_connect"), "Connect is drawn once an address is typed")
            assertTrue(drawn("btn_restart_server") && drawn("btn_stop_server"))
            val gate = CountDownLatch(1).also { other.held = it }
            press(recent(third.elsewhere, "btn_connect_recent"))
            isIn("populated", ConnectionStatus.CONNECTED_REMOTE)

            type(other.url)
            press("btn_connect")
            isIn("loading", ConnectionStatus.CONNECTING)
            until("it is asked") { other.reads.get() == 1 }
            val (a, c) = here.reads.get() to third.reads.get()
            type(third.url)
            val off = listOf("btn_connect", "btn_restart_server", "btn_stop_server", recent(third.elsewhere, "btn_connect_recent"))
            until("the reasons") { off.all { text("${it}__reason") == "Connecting..." } }
            off.forEach { takesNoPress(it) }
            later()
            assertEquals(1, other.reads.get(), "the press's own read is the only one out")
            assertEquals(a to c, here.reads.get() to third.reads.get(), "and nobody else is asked")

            gate.countDown()
            isIn("populated", ConnectionStatus.CONNECTED_LOCAL)
            assertEquals(third.url, vm.state.value.typed, "what was typed while it was out stays")
            assertFalse(off.any { drawn("${it}__reason") })
            rounds(other)
        }
    }

    // csd-case: CSD-084 connect=refused
    @Test
    fun whatIsNoAddressMovesNothingAndSaysWhatOneLooksLike() {
        val here = node()
        val vm = model(client(here.url))
        page(vm) {
            isIn("populated", ConnectionStatus.CONNECTED_LOCAL)
            type("my phone")
            press("btn_connect")
            until("it is said") { text("txt_server_error").orEmpty().startsWith("What you typed isn't an address.") }
            rounds(here)
            assertTrue(drawn("txt_server_error"), "a round that reads the node as connected leaves the press's line")
            assertEquals("my phone", vm.state.value.typed, "what was typed stays")
            assertEquals(here.url, text("txt_server_url"))
            press("btn_server_error_close")
            until("closed") { !drawn("txt_server_error") }
        }
    }

    /** Typed or remembered: refused before anything is sent, with what to do; nothing moves and nothing is kept. */
    @Test
    fun anUnencryptedAddressOverTheInternetIsNotConnectedTo() {
        val here = node()
        val far = "http://192.0.2.7:4243"
        runBlocking { storage.save("recent_server_connections", """["$far"]""") }
        val client = client(here.url)
        val said = "$far would send everything unencrypted over the internet, so the app doesn't connect to it. Use an address that begins with https://. For a device at home, use its number, such as http://192.168.1.20:4243."
        page(model(client, Runtime(here.url))) {
            isIn("populated", ConnectionStatus.CONNECTED_LOCAL)
            for (act in listOf({ type("192.0.2.7"); press("btn_connect") }, { press(recent(far, "btn_connect_recent")) })) {
                act()
                until("it is said") { text("txt_server_error") == said }
                assertEquals(here.url, client.baseUrl)
                assertEquals("session-of-this-device", client.sessionToSend())
                assertNull(runBlocking { storage.get("current_server_url").getOrThrow() })
                press("btn_server_error_close")
                until("closed") { !drawn("txt_server_error") }
            }
        }
        client.updateBaseUrl(far)
        assertEquals(here.url, client.baseUrl, "and the last guard holds without the page")
    }

    /** The app opens on no such device, so its address isn't kept for the next start either. */
    // csd-case: CSD-084 connect=refused
    // csd-case: CSD-084 recall=refused
    @Test
    fun anAddressWhoseCirisIsTooOldIsNeitherMovedToNorKept() {
        val here = node(); val old = node()
        old.declares = 200 to Declares.OLD
        runBlocking { storage.save("recent_server_connections", """["${old.elsewhere}"]""") }
        val client = client(here.url)
        val vm = model(client, Runtime(here.url))
        fun stored(key: String) = runBlocking { storage.get(key).getOrThrow() }
        page(vm) {
            val said = "CIRIS on ${old.elsewhere} is too old for this app. Update CIRIS there, then try again."
            fun nothingMoved() {
                assertEquals(here.url to here.url, text("txt_server_url") to client.baseUrl)
                assertEquals("session-of-this-device", client.sessionToSend())
                assertEquals(null to """["${old.elsewhere}"]""", stored("current_server_url") to stored("recent_server_connections"))
                assertEquals(0, old.reads.get(), "it is asked what it is, and nothing else")
            }
            isIn("populated", ConnectionStatus.CONNECTED_LOCAL)
            type(old.elsewhere)
            press("btn_connect")
            until("it is said") { text("txt_server_error") == said }
            rounds(here)
            assertEquals(said, text("txt_server_error"), "a round that reads this device's own leaves the press's line")
            assertEquals(old.elsewhere, vm.state.value.typed, "what was typed stays")
            assertFalse(drawn("txt_server_outcome"))
            nothingMoved()

            press("btn_server_error_close")
            until("closed") { !drawn("txt_server_error") }
            press(recent(old.elsewhere, "btn_connect_recent"))
            until("a remembered one is refused as well") { text("txt_server_error") == said }
            nothingMoved()

            old.declares = 200 to Declares.TODAY
            press(recent(old.elsewhere, "btn_connect_recent"))
            isIn("populated", ConnectionStatus.CONNECTED_REMOTE)
            assertFalse(drawn("txt_server_error"))
            assertEquals(old.elsewhere, stored("current_server_url"), "updated, it is connected to and kept")
        }
    }

    /** What is no answer says nothing of its age: the page connects, and says what it always said of a silent address. */
    @Test
    fun anAddressThatDoesNotSayWhatItIsIsConnectedToAsBefore() {
        val here = node(); val other = node()
        for (answer in listOf(500 to "", 404 to "", 200 to "<html>", 200 to Declares.LATER)) {
            other.declares = answer
            page(model(client(here.url))) {
                type(other.elsewhere)
                press("btn_connect")
                until("connected: $answer") { text("txt_server_outcome") == "Connected to ${other.elsewhere}." }
                assertFalse(drawn("txt_server_error"))
            }
            kept.clear()
        }
    }

    /** The question before the move is the press's own: nothing else is asked meanwhile, and no second press is taken. */
    @Test
    fun whileTheOtherDeviceIsAskedWhatItIsNothingHasMoved() {
        val here = node(); val other = node()
        val out = CountDownLatch(1).also { other.declaresHeld = it }
        val client = client(here.url)
        page(model(client, Runtime(here.url))) {
            isIn("populated", ConnectionStatus.CONNECTED_LOCAL)
            type(other.elsewhere)
            press("btn_connect")
            until("it is asked") { other.asks.get() == 1 }
            until("the reasons") { listOf("btn_connect", "btn_restart_server", "btn_stop_server").all { text("${it}__reason") == "Connecting..." } }
            val before = here.reads.get()
            later()
            assertEquals(Triple(before, 1, 0), Triple(here.reads.get(), other.asks.get(), other.reads.get()))
            assertEquals(here.url to here.url, text("txt_server_url") to client.baseUrl)
            out.countDown()
            isIn("populated", ConnectionStatus.CONNECTED_REMOTE)
        }
    }

    /** Whoever wants to leave a device is let go, whatever this device's own CIRIS is. */
    @Test
    fun theWayBackToThisDeviceIsNeverAsked() {
        val here = node(); val other = node()
        here.declares = 200 to Declares.OLD
        page(model(client(here.url), Runtime(here.url))) {
            type(other.elsewhere)
            press("btn_connect")
            isIn("populated", ConnectionStatus.CONNECTED_REMOTE)
            press("btn_disconnect")
            isIn("populated", ConnectionStatus.CONNECTED_LOCAL)
            assertFalse(drawn("txt_server_error"))
            assertEquals(0, here.asks.get())
        }
    }

    // csd-case: CSD-084 connect=failed
    @Test
    fun anAddressThatCouldNotBeKeptIsNotMovedTo() {
        val here = node(); val other = node()
        val vm = model(client(here.url))
        page(vm) {
            isIn("populated", ConnectionStatus.CONNECTED_LOCAL)
            type(other.elsewhere)
            storageBroken = true
            press("btn_connect")
            until("it is said") { text("txt_server_error") == "This device couldn't save the change, so everything stays as it was." }
            rounds(here)
            assertEquals(here.url to 0, text("txt_server_url") to other.reads.get())
            assertEquals(other.elsewhere, vm.state.value.typed)
        }
    }

    @Test
    fun whatAPressCameToGoesWhenTheNodeFallsSilent() {
        val here = node(); val other = node()
        page(model(client(here.url))) {
            type(other.elsewhere)
            press("btn_connect")
            until("connected") { text("txt_server_outcome") == "Connected to ${other.elsewhere}." }
            rounds(other)
            assertTrue(drawn("txt_server_outcome"), "a round doesn't take it away")
            other.says = 500 to ""
            until("silent") { drawn("txt_server_error") }
            assertFalse(drawn("txt_server_outcome"), "connected and no answer are not both so")
        }
    }

    // csd-case: CSD-084 home=done
    @Test
    fun anAddressWhereNothingAnswersIsNotConnectedTo() {
        val here = node()
        val gone = Node().run { elsewhere.also { close() } }
        page(model(client(here.url), Runtime(here.url))) {
            isIn("populated", ConnectionStatus.CONNECTED_LOCAL)
            type(gone)
            press("btn_connect")
            until("why it stays") { text("txt_server_error") == "CIRIS doesn't answer at $gone, so everything stays as it was." }
            rounds(here)
            assertEquals(here.url, text("txt_server_url")); assertEquals(gone, text("input_server_url"), "what was typed can be mended")
            assertFalse(drawn("txt_server_outcome") || drawn("btn_disconnect"))
        }
    }

    /** Another device begins a session of its own (CSD-084 section 2.0): this one's client is never pointed at it. */
    @Test
    fun anotherDeviceIsKeptAndBegunAtAndThisClientStays() {
        val here = node(); val other = node(); val begun = CopyOnWriteArrayList<String>()
        val client = client(here.url)
        val vm = ServerConnectionViewModel(client, Runtime(here.url), storage, beginAt = { begun += it }).also { made += it; it.roundMs = 50 }
        page(vm) {
            type(other.elsewhere); press("btn_connect")
            until("begun there") { begun.toList() == listOf(other.elsewhere) }
            assertEquals(here.url, client.baseUrl.trimEnd('/'))
            // What the next session reads first.
            assertEquals(other.elsewhere, runBlocking { storage.get("current_server_url").getOrThrow() })
        }
        // In that session the way back is one press, and begins again too.
        val there = client(here.url)
        val next = ServerConnectionViewModel(there, Runtime(here.url), storage, beginAt = { begun += it }).also { made += it; it.roundMs = 50 }
        runBlocking { next.awaitRestored() }
        assertEquals(other.elsewhere, there.baseUrl)
        page(next) { press("btn_disconnect"); until("back") { begun.size == 2 }; assertEquals(other.elsewhere, there.baseUrl) }
    }

    @Test
    fun aPersonInACallIsAskedAndANoLeavesEverythingAsItWas() {
        val here = node(); val other = node(); val asked = CopyOnWriteArrayList<String>(); val begun = CopyOnWriteArrayList<String>()
        var answer = false
        val vm = ServerConnectionViewModel(client(here.url), Runtime(here.url), storage, mayLeave = { asked += it; answer }, beginAt = { begun += it })
            .also { made += it; it.roundMs = 50 }
        page(vm) {
            type(other.elsewhere); press("btn_connect")
            until("asked") { asked.size == 1 }; later()
            assertTrue(begun.isEmpty()); assertNull(runBlocking { storage.get("current_server_url").getOrNull() }, "nothing is kept")
            answer = true
            until("yes") { if (begun.isEmpty()) TestAutomation.triggerClick("btn_connect"); begun.toList() == listOf(other.elsewhere) }
        }
    }

    // ── this device's record ──

    // csd-case: CSD-084 setting=failed
    @Test
    fun aRecordThatCouldNotBeReadIsNotAnEmptyOne() {
        val here = node()
        storageBroken = true
        page(model(client(here.url), Runtime(here.url))) {
            isIn("populated", ConnectionStatus.CONNECTED_LOCAL)
            until("it is said") { text("txt_server_recent_unread") == "Couldn't read the addresses this device remembers." }
            listOf("txt_server_no_recent", "txt_server_url", "chip_server_place", "btn_restart_server", "btn_stop_server", "btn_disconnect")
                .forEach { assertFalse(drawn(it), "$it is said of a record nobody read") }
        }
    }

    // csd-case: CSD-084 setting=ok
    @Test
    fun everyVisitReadsTheRecordAgainAndForgetsTheLast() {
        val here = node(); val other = node()
        val vm = model(client(here.url))
        page(vm) {
            until("nothing is remembered") { text("txt_server_no_recent") == "No previous connections on this device." }
            type(other.elsewhere)
            press("btn_connect")
            until("connected") { drawn("txt_server_outcome") }
            type("half an addr")
        }
        runBlocking { storage.save("recent_server_connections", """["${here.url}"]""") }
        page(vm) {
            until("the record as it is now") { drawn(recent(here.url)) }
            assertFalse(drawn(recent(other.elsewhere)))
            assertFalse(drawn("txt_server_outcome"))
            assertEquals("", vm.state.value.typed)
        }
    }

    // csd-case: CSD-084 forget=done
    // csd-case: CSD-084 forget=failed
    @Test
    fun aForgottenAddressIsGoneAndOneThatCouldNotBeForgottenIsNot() {
        val here = node(); val other = node()
        runBlocking { storage.save("recent_server_connections", """["${here.url}","${other.elsewhere}"]""") }
        page(model(client(here.url))) {
            until("both") { drawn(recent(here.url)) && drawn(recent(other.elsewhere)) }
            storageBroken = true
            press(recent(other.elsewhere, "btn_remove_recent"))
            until("it is said") { text("txt_server_error") == "This device couldn't save the change, so everything stays as it was." }
            storageBroken = false
            press("btn_server_error_close")
        }
        page(model(client(here.url))) {
            until("both still") { drawn(recent(here.url)) && drawn(recent(other.elsewhere)) }
            press(recent(other.elsewhere, "btn_remove_recent"))
            until("one") { !drawn(recent(other.elsewhere)) }
            assertTrue(drawn(recent(here.url)))
        }
    }

    // ── the node this app runs here ──

    // csd-case: CSD-084 stop=done
    // csd-case: CSD-084 restart=done
    @Test
    fun aStoppedNodeIsNotAskedNorStartedUntilThePersonDoes() {
        val here = node()
        val runtime = Runtime(here.url, onStop = { here.close() }, onStart = { node(here.port); Result.success(here.url) })
        val vm = model(client(here.url), runtime)
        page(vm) {
            isIn("populated", ConnectionStatus.CONNECTED_LOCAL)
            press("btn_stop_server")
            isIn("idle", ConnectionStatus.DISCONNECTED)
            assertEquals("CIRIS has stopped on this device. It stays stopped until you start it again.", text("txt_server_outcome"))
            assertFalse(drawn("btn_stop_server"), "there is nothing to stop")
            assertTrue(BackendHold.active() && BackendHold.stoppedByPerson, "the app's own watcher doesn't start it either")
        }
        val again = node(here.port)
        page(vm) {
            isIn("idle", ConnectionStatus.DISCONNECTED)
            later()
            assertEquals(0, again.reads.get(), "nothing is asked, on the next visit either")
            assertFalse(drawn("txt_server_error"))
            again.close()

            press("btn_restart_server")
            until("started") { text("txt_server_outcome") == "CIRIS was restarted on this device." }
            isIn("populated", ConnectionStatus.CONNECTED_LOCAL)
            assertEquals(1, runtime.starts.get())
            until("the watcher is on again") { !BackendHold.active() }
            assertTrue(drawn("btn_stop_server"))
        }
    }

    // csd-case: CSD-084 stop=refused
    // csd-case: CSD-084 restart=refused
    @Test
    fun aNodeAnotherProgramStartedIsSaidToRunOn() {
        val here = node()
        page(model(client(here.url), Runtime(here.url, backendOwnership = BackendOwnership.ATTACHED))) {
            for (act in listOf("btn_stop_server", "btn_restart_server")) {
                isIn("populated", ConnectionStatus.CONNECTED_LOCAL)
                press(act)
                until("$act: it is said") { text("txt_server_error") == "CIRIS is still running on this device: another program started it, so the app doesn't stop it." }
                isIn("populated", ConnectionStatus.CONNECTED_LOCAL)
                assertFalse(drawn("txt_server_outcome") || BackendHold.active(), "$act: nothing stopped")
                press("btn_server_error_close")
            }
        }
    }

    // csd-case: CSD-084 stop=failed
    @Test
    fun aNodeThisAppCannotStopIsSaidToRunOn() {
        val here = node()
        val runtime = Runtime(here.url)
        page(model(client(here.url), runtime)) {
            isIn("populated", ConnectionStatus.CONNECTED_LOCAL)
            press("btn_stop_server")
            until("it is said") { text("txt_server_error") == "CIRIS is still running on this device: the app couldn't stop it." }
            isIn("populated", ConnectionStatus.CONNECTED_LOCAL)
            assertEquals(1 to 0, runtime.stops.get() to runtime.starts.get())
        }
    }

    /** Ended after all, by whoever started it: it isn't said to run on beside "Couldn't connect". */
    @Test
    fun aNodeSaidToRunOnIsSaidToBeSilentOnceItIs() {
        for (whose in listOf(BackendOwnership.ATTACHED, BackendOwnership.LAUNCHED)) {
            val here = node()
            page(model(client(here.url), Runtime(here.url, backendOwnership = whose))) {
                isIn("populated", ConnectionStatus.CONNECTED_LOCAL)
                press("btn_stop_server")
                until("$whose: it is said to run") { text("txt_server_error").orEmpty().startsWith("CIRIS is still running on this device") }
                rounds(here)
                assertTrue(drawn("txt_server_error"), "$whose: while it answers the line stays")

                here.close()
                isIn("error", ConnectionStatus.ERROR)
                assertEquals("CIRIS doesn't answer at ${here.url}. The app keeps trying.", text("txt_server_error"), "$whose")
            }
        }
    }

    /** A phone can't end the node in its own process: it offers no button that would only say so afterwards. */
    @Test
    fun onAPhoneNeitherIsOfferedAndTheScreenSaysHowCirisIsClosed() {
        val here = node()
        val runtime = Runtime(here.url, closesBy = "mobile.server_closes_android")
        page(model(client(here.url), runtime)) {
            isIn("populated", ConnectionStatus.CONNECTED_LOCAL)
            until("the sentence") { drawn("txt_server_closes") }
            assertEquals("When you leave CIRIS, it goes to sleep after about half a minute. To close it completely, open your phone's settings, then Apps, CIRIS, and press Force stop.", text("txt_server_closes"))
            assertFalse(drawn("btn_restart_server") || drawn("btn_stop_server"))
            here.close()
            isIn("error", ConnectionStatus.ERROR)
            assertFalse(drawn("btn_restart_server") || drawn("btn_stop_server"))
        }
        val other = node()
        page(model(client(other.elsewhere), Runtime(other.url, closesBy = "mobile.server_closes_android"))) {
            isIn("populated", ConnectionStatus.CONNECTED_REMOTE)
            assertFalse(drawn("txt_server_closes"), "the address set is another device's")
        }
    }

    // csd-case: CSD-084 restart=failed
    @Test
    fun aRestartThatEndsWithoutANodeSaysSo() {
        val here = node()
        val start = CompletableDeferred<Result<String>>()
        val runtime = Runtime(here.url, onStop = { here.close() }, onStart = { start.await() })
        page(model(client(here.url), runtime)) {
            isIn("populated", ConnectionStatus.CONNECTED_LOCAL)
            press("btn_restart_server")
            isIn("loading", ConnectionStatus.CONNECTING)
            until("both are off, with the word") { listOf("btn_restart_server", "btn_stop_server").all { text("${it}__reason") == "Connecting..." } }
            until("asked to start") { runtime.starts.get() == 1 }
            assertTrue(BackendHold.active() && !drawn("txt_server_error"), "nothing is said to have failed while it starts")

            start.complete(Result.failure(IllegalStateException("exit code 3")))
            until("it is said") { text("txt_server_error") == "CIRIS stopped on this device and didn't start again." }
            isIn("error", ConnectionStatus.ERROR)
            assertFalse(BackendHold.active() || drawn("txt_server_outcome") || drawn("btn_stop_server"))
            assertTrue(drawn("btn_restart_server"), "Restart is the act offered")
            later()
            assertTrue(drawn("txt_server_error"), "its line stays over the rounds that find nothing")

            node(here.port)
            isIn("populated", ConnectionStatus.CONNECTED_LOCAL)
            assertFalse(drawn("txt_server_error"), "the app's own watcher has started it: it isn't said not to run")
        }
    }

    @Test
    fun restartAndStopAreDrawnOnlyForANodeThisAppRunsAndIsConnectedTo() {
        val here = node()
        page(model(client(here.elsewhere), Runtime(here.url))) {
            isIn("populated", ConnectionStatus.CONNECTED_REMOTE)
            assertFalse(drawn("btn_restart_server") || drawn("btn_stop_server"), "the address set is another device's")
            assertTrue(drawn("btn_disconnect"))
        }
        page(model(client(here.url), Runtime("", runsNode = false))) {
            isIn("populated", ConnectionStatus.CONNECTED_LOCAL)
            assertFalse(drawn("btn_restart_server") || drawn("btn_stop_server"), "the web build runs no node")
        }
    }

    /** Off the web, Disconnect goes to this device's own node; on it, to the address the page came from. */
    @Test
    fun disconnectOnTheWebGoesBackToWhereThePageCameFrom() {
        val origin = node(); val other = node()
        page(model(client(origin.elsewhere), Runtime("", runsNode = false))) {
            isIn("populated", ConnectionStatus.CONNECTED_REMOTE)
            type("http://127.0.1:${other.port}")
            press("btn_connect")
            until("moved") { other.reads.get() > 0 && drawn("txt_server_outcome") }
            press("btn_disconnect")
            until("back") { text("txt_server_url") == origin.elsewhere && text("txt_server_status") == "CONNECTED_REMOTE" }
        }
    }

    /** Stopping takes a while: the word says so, and the press isn't given twice. */
    @Test
    fun aStopUnderWaySaysItIsStopping() {
        val here = node()
        val gate = CountDownLatch(1)
        val runtime = Runtime(here.url, onStop = { gate.await(20, TimeUnit.SECONDS); here.close() })
        page(model(client(here.url), runtime)) {
            isIn("populated", ConnectionStatus.CONNECTED_LOCAL)
            press("btn_stop_server")
            until("the word") { text("btn_stop_server__reason") == "Stopping..." && text("btn_restart_server__reason") == "Stopping..." }
            takesNoPress("btn_stop_server"); takesNoPress("btn_restart_server")
            gate.countDown()
            isIn("idle", ConnectionStatus.DISCONNECTED)
            assertEquals(1, runtime.stops.get())
            assertNull(text("txt_server_error"))
        }
    }
}
