package ai.ciris.mobile.shared.ui.screens.federation

import ai.ciris.mobile.shared.api.AgentRateGovernor
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.ImageComposeScene
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Bitmap
import java.net.InetSocketAddress
import java.util.Collections
import java.util.concurrent.Executors
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/** This device on a real socket: it answers as it is told, can keep an answer back, and remembers what it was asked. */
internal class AskedDevice : AutoCloseable {
    data class Asked(val verb: String, val path: String, val body: String)

    /** The answer to a call. Unless told, there is no such route here. */
    @Volatile var says: (Asked) -> Pair<Int, String> = { NO_ROUTE }

    /** The calls that wait for their answer until this is false for them. */
    @Volatile var holds: (Asked) -> Boolean = { false }

    private val calls: MutableList<Asked> = Collections.synchronizedList(mutableListOf())
    private val ended: MutableList<Asked> = Collections.synchronizedList(mutableListOf())
    private val threads = Executors.newCachedThreadPool()
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = threads
        createContext("/") { exchange ->
            val asked = Asked(exchange.requestMethod, exchange.requestURI.rawPath, exchange.requestBody.readBytes().decodeToString())
            calls += asked
            try {
                while (holds(asked)) Thread.sleep(10)
                val (status, body) = says(asked)
                val bytes = body.toByteArray()
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
                if (bytes.isNotEmpty()) exchange.responseBody.write(bytes)
            } catch (_: Exception) {
                // The app gave the call up, or the test is over.
            } finally {
                exchange.close()
                ended += asked
            }
        }
        start()
    }

    /** The app's client for it, as this device's own and as the one its AI assistant stands behind. */
    val client: CIRISApiClient = "http://127.0.0.1:${server.address.port}".let {
        CIRISApiClient.setLocalNodeUrl(it)
        CIRISApiClient(it)
    }

    fun asked(verb: String, path: String): Int = synchronized(calls) { calls.count { it.verb == verb && it.path == path } }

    /** How many of those calls have had their answer. The app may still be reading it. */
    fun answered(verb: String, path: String): Int = synchronized(ended) { ended.count { it.verb == verb && it.path == path } }

    /** Answers [routes] by their path and nothing else. */
    fun answers(vararg routes: Pair<String, Pair<Int, String>>) {
        val told = routes.toMap()
        says = { told[it.path] ?: NO_ROUTE }
    }

    override fun close() {
        threads.shutdownNow()
        server.stop(0)
        CIRISApiClient.setLocalNodeUrl(CIRISApiClient.DEFAULT_LOCAL_NODE_URL)
        // Once a device has said "too many", the app holds back what it asks of any at this address, in later tests too.
        runBlocking { AgentRateGovernor.resetForTests() }
    }

    companion object {
        /** A route the device does not have, as it says so: a 404 with nothing in it. */
        val NO_ROUTE = 404 to ""

        /** A device that is there and could not do it, with the words of a log in its answer. */
        val BROKEN = 503 to """{"error":"store: database is locked"}"""
        const val BROKEN_WORDS = "database is locked"

        /** The gate in front of the reads, to a caller who is not on the device and has no session of its owner. */
        val NO_SESSION = 401 to """{"error":"missing bearer session token"}"""
        val NOT_THE_OWNER = 403 to """{"error":"federation peer sideband writes require the owner (SYSTEM_ADMIN) role"}"""

        const val KEY = "urn:ietf:params:oauth:ckt:sha-256:lLo3pNFm13WBLj8EMexPrcRElIZBsTVHBTJ61njYxVI"
        const val ADA = "urn:ietf:params:oauth:ckt:sha-256:8ZPurYCgASR2uCeIl2QYdaoPLG9u_Vp0UXj0Trwu-cg"
        const val BO = "urn:ietf:params:oauth:ckt:sha-256:NWiQa6HRKsQj1HukGCHQilY5rVgzM5xljZmaHu3tr9I"

        private fun peer(keyId: String, canonical: Boolean, trust: String, alias: String? = null) =
            """{"alias_override":${alias?.let { "\"$it\"" }},"appearance":null,"canonical":$canonical,"first_seen":"2026-12-24T07:27:08.747+00:00",""" +
                """"key_id":"$keyId","last_seen":null,"notes":null,"pubkey_ed25519_base64":"cmgamObRjsbqzcpiUVNRE7ys7aqtWzrIajfzB7Sq/Rw=",""" +
                """"pubkey_ml_dsa_65_base64":null,"refused":false,"trust":"$trust"}"""

        /** Two peers, as a 0.7.8 device lists them: one of the network's own, one the owner trusts. */
        val PEERS = 200 to """{"peers":[${peer(ADA, canonical = true, trust = "trusted")},${peer(BO, canonical = false, trust = "trusted")}],"total":2}"""
        val NO_PEERS = 200 to """{"peers":[],"total":0}"""
    }
}

/** The bundle's English sentence for [key]. */
internal fun sentence(key: String): String = FirstRunKit.english.getString(key)

/** A network page that stays up while a test reads it, types into it and presses it, by the tags a driver has; in English. */
internal class NetworkPage(width: Int = 480, density: Float = 1f, content: @Composable () -> Unit) : AutoCloseable {
    /** What is drawn now: each tag with the text it carries. */
    val drawn = mutableMapOf<String, String?>()
    private val places = mutableMapOf<String, IntRect>()
    private val scene: ImageComposeScene
    private var at = 0L

    init {
        TestAutomation.configure(
            onRegister = { tag, x, y, w, h, text ->
                drawn[tag] = text
                places[tag] = IntRect(x, y, x + w, y + h)
            },
            onUnregister = {
                drawn.remove(it)
                places.remove(it)
            },
            onSetScreen = {},
            onClear = {
                drawn.clear()
                places.clear()
            },
            isEnabled = { true },
        )
        scene = ImageComposeScene(width = width, height = 1600, density = Density(density)) { FirstRunKit.Themed(content = content) }
        frames()
    }

    fun frames() = repeat(6) {
        scene.render(at).close()
        at += 100_000_000L
    }

    fun has(tag: String): Boolean = tag in drawn

    fun text(tag: String): String = drawn[tag] ?: fail("$tag is not drawn, or says nothing: ${drawn.keys.sorted()}")

    /** Where [tag] stands in the picture, in its pixels. */
    fun place(tag: String): IntRect = places[tag] ?: fail("$tag is not drawn: ${drawn.keys.sorted()}")

    /** Whether [area] of the picture is one flat colour: nothing is drawn there. */
    fun isBlank(area: IntRect): Boolean {
        val picture = scene.render(at).use { Bitmap.makeFromImage(it) }
        val ground = picture.getColor(area.left, area.top)
        return (area.top until area.bottom).all { y -> (area.left until area.right).all { x -> picture.getColor(x, y) == ground } }
    }

    /** How far under the upper edge of [tag] the first pixel in [colour] stands. */
    fun depth(tag: String, colour: Color): Int = scene.render(at).use { Bitmap.makeFromImage(it) }.use { picture ->
        val area = place(tag)
        val first = (area.top until area.bottom).firstOrNull { y -> (area.left until area.right).any { x -> picture.getColor(x, y) == colour.toArgb() } }
        (first ?: fail("nothing in $tag is drawn in $colour")) - area.top
    }

    fun canPress(tag: String): Boolean = has(tag) && TestAutomation.hasClickHandler(tag)

    fun press(tag: String) {
        assertTrue(TestAutomation.triggerClick(tag), "$tag cannot be pressed; drawn: ${drawn.keys.sorted()}")
        frames()
    }

    fun type(tag: String, text: String) {
        assertTrue(TestAutomation.hasInputSink(tag), "$tag cannot be typed into; drawn: ${drawn.keys.sorted()}")
        TestAutomation.requestTextInput(tag, text, clearFirst = true)
        frames()
    }

    /** For what comes after a real wait. */
    fun until(what: String, condition: NetworkPage.() -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!condition()) {
            if (System.currentTimeMillis() > end) fail("$what never came; drawn: ${drawn.toSortedMap()}")
            Thread.sleep(20)
            frames()
        }
    }

    /** Waits until the block with this root tag is in [state], in the cards' word for it. */
    fun until(block: String, state: String) = until("$block = $state") { drawn[block] == state }

    /** The failed read's own words, under [tag], with what the person can do now ([next]), and nothing of what the device answered. */
    fun saysItCouldNotRead(tag: String, next: String = "mobile.state_read_failed_body") {
        assertEquals(sentence("mobile.state_read_failed") + "\n" + sentence(next), text(tag))
        saysNothingOf(AskedDevice.BROKEN_WORDS)
    }

    /** That nothing drawn holds [words]: what a device logs is not for a person. */
    fun saysNothingOf(words: String) =
        assertTrue(drawn.values.none { it != null && words in it }, "a person is shown '$words': ${drawn.filterValues { it != null && words in it }}")

    override fun close() {
        scene.close()
        FirstRunKit.disarm()
    }
}
