package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.AgentRateGovernor
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.WordScene
import androidx.compose.runtime.CompositionLocalProvider
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.net.InetSocketAddress
import java.util.TimeZone
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Storage (CSD-040), drawn over a real socket: how much this device's memory holds, and the disk facts its AI assistant
 * has. Two reads that end each on its own, and a no that is said as a no.
 */
class StorageDrawnTest {
    private val servers = mutableListOf<HttpServer>()
    private val threads = Executors.newCachedThreadPool { Thread(it).also { t -> t.isDaemon = true } }

    private val savedWords = LocalizationHelper.getManager()

    @BeforeTest fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        FirstRunKit.arm()
        LocalizationHelper.setManager(FirstRunKit.english) // what asks whether a reason has a sentence
    }
    @AfterTest fun tearDown() {
        LocalizationHelper.setManager(savedWords)
        servers.forEach { it.stop(0) }
        threads.shutdownNow()
        // One 429 and the app holds back what it asks of any server on this computer, in later tests too.
        runBlocking { AgentRateGovernor.resetForTests() }
        FirstRunKit.disarm()
        Dispatchers.resetMain()
    }

    /** What a read is answered with, held back until [after] opens. */
    private class Answer(val status: Int, val body: String = "", val after: CountDownLatch? = null)

    private val asked = CopyOnWriteArrayList<String>()

    private fun page(stats: Answer, disk: Answer, words: LocalizationManager = FirstRunKit.english, check: (WordScene) -> Unit) {
        asked.clear()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            executor = threads
            createContext("/") { ex ->
                asked += "${ex.requestMethod} ${ex.requestURI.path}"
                val a = when (ex.requestURI.path) { "/v1/memory/stats" -> stats; "/v1/system/agent-mode" -> disk; else -> Answer(404) }
                a.after?.await(30, TimeUnit.SECONDS)
                val bytes = a.body.toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(a.status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
                if (bytes.isNotEmpty()) ex.responseBody.use { it.write(bytes) }
                ex.close()
            }
            start()
        }
        servers += server
        val api = CIRISApiClient("http://127.0.0.1:${server.address.port}", "tok-owner")
        WordScene(420, 1600) {
            FirstRunKit.Themed { CompositionLocalProvider(LocalLocalization provides words) { StorageScreen(api) } }
        }.use { it.frames(5); check(it) }
        server.stop(0)
    }

    private fun drawn(tag: String) = tag in FirstRunKit.registered
    private fun text(tag: String) = FirstRunKit.registered[tag]?.text
    private fun english(key: String) = FirstRunKit.english.getString(key).also { assertFalse(it == key, "$key has no sentence") }

    /** Both blocks have an answer: the graph's state, then the disk's. */
    private fun WordScene.settled(): Pair<String?, String?> {
        until("both reads to end") { text(STORE) !in OUT && text(DISK) !in OUT }
        return text(STORE) to text(DISK)
    }

    // csd-case: CSD-040 stats=ok
    // csd-case: CSD-040 stats.answer=counted
    // csd-case: CSD-040 mode=ok
    // csd-case: CSD-040 mode.answer=measured
    @Test
    fun whatIsHeldAndWhereItLiesIsSaidInWordsAPersonUses() = page(COUNTED, MEASURED) { s ->
        assertEquals("populated" to "populated", s.settled())
        assertEquals(listOf("Memories", "In total", "18422", "Changed in the last 24 hours", "96"), s.words("card_storage_graph").take(5))
        assertEquals(listOf("Memories by type", "Measurements", "18400", "Concepts", "12", "Audit entries", "10"), s.words("card_storage_by_type"))
        assertEquals(listOf("Memories by scope", "Local", "18405", "Identity", "17"), s.words("card_storage_by_scope"))
        assertEquals(listOf("On disk", "Data folder", "/home/ada/ciris", "Free space", "200.0 GB"), s.words("card_storage_disk"))
        assertTrue(s.words().none { w -> listOf("node", "cirispersist", "graph store").any { it in w.lowercase() } }, "a word of the system's: ${s.words()}")
        assertEquals(setOf("GET /v1/memory/stats", "GET /v1/system/agent-mode"), asked.toSet(), "each read once: $asked")
        assertEquals(2, asked.size, "each read once: $asked")
    }

    /** "2025-11-04T08:12:00Z" stood there as the device sent it: another time than the clock beside the page shows. */
    @Test
    fun theOldestAndTheNewestAreDatedByThisDevicesClock() {
        val zone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
        try {
            page(COUNTED, MEASURED) { s ->
                s.settled()
                assertEquals(listOf("Oldest (approx.)", "2025-11-04 17:12"), s.words("row_storage_oldest"))
                assertEquals(listOf("Newest (approx.)", "2026-09-25 15:40"), s.words("row_storage_newest"))
            }
        } finally {
            TimeZone.setDefault(zone)
        }
    }

    @Test
    fun thePageSpeaksThePersonsLanguage() {
        val german = WordScene.wordsIn("de")
        page(COUNTED, MEASURED, german) { s ->
            s.settled()
            val words = s.words()
            for (key in listOf("memories", "total", "changed_24h", "by_type", "by_scope", "on_disk", "data_folder", "free_space")) {
                assertTrue(german.getString("mobile.storage_$key") in words, "mobile.storage_$key is not on the page: $words")
                assertFalse(english("mobile.storage_$key") in words, "mobile.storage_$key is drawn in English")
            }
            assertEquals(listOf("Messwerte", "18400", "Konzepte", "12", "Prüfungseinträge", "10"), s.words("card_storage_by_type").drop(1))
            assertEquals(listOf("Lokal", "18405", "Identität", "17"), s.words("card_storage_by_scope").drop(1))
        }
        page(Answer(500), Answer(500), german) { s ->
            s.settled()
            assertEquals(2, s.words().count { it == german.getString("mobile.storage_read_failed_body") }, "${s.words()}")
        }
    }

    /** Every type the AI assistant writes (3.1.1, `NodeType`) and every scope the device counts has a word in every language. */
    @Test
    fun everyKindOfMemoryHasAWord() {
        val types = ("agent user channel concept config tsdb_data tsdb_summary conversation_summary trace_summary audit_summary task_summary audit_entry " +
            "identity_snapshot behavioral social identity identity_amendment observation consent decay moderation safety_score").split(" ")
        val keys = types.map { "mobile.memory_type_$it" } + listOf("local", "identity", "environment", "community").map { "mobile.memory_scope_name_$it" }
        for (language in listOf("am", "ar", "bn", "de", "en", "es", "fa", "fr", "ha", "hi", "id", "it", "ja", "ko", "mr", "my", "pa", "pt", "ru", "sw", "ta", "te", "th", "tr", "uk", "ur", "vi", "yo", "zh")) {
            val words = WordScene.wordsIn(language)
            for (key in keys) assertFalse(words.getString(key).let { it == key || "_" in it || it.startsWith("[") }, "$language $key: ${words.getString(key)}")
        }
    }

    /** A type or a scope newer than this app is still counted, under the word the device sent. */
    @Test
    fun aKindThisAppHasNoWordForIsDrawnAsItCame() = page(
        Answer(200, """{"data":{"total_nodes":3,"nodes_by_type":{"concept":2,"lantern":1},"nodes_by_scope":{"orchard":3},"recent_nodes_24h":0,"oldest_node_date":null,"newest_node_date":null}}"""),
        MEASURED,
    ) { s ->
        s.settled()
        assertEquals(listOf("Memories by type", "Concepts", "2", "lantern", "1"), s.words("card_storage_by_type"))
        assertEquals(listOf("Memories by scope", "orchard", "3"), s.words("card_storage_by_scope"))
        assertTrue(drawn("row_storage_type_lantern") && drawn("row_storage_scope_orchard"))
    }

    /** Each read says that it is out, in its own place, and neither waits for the other. */
    @Test
    fun eachBlockLoadsAndEndsOnItsOwn() {
        val stats = CountDownLatch(1)
        val disk = CountDownLatch(1)
        page(Answer(500, after = stats), Answer(200, MEASURED.body, after = disk)) { s ->
            assertEquals("loading" to "loading", text(STORE) to text(DISK), "both are asked as the page opens")
            assertEquals("Memories · Loading", text("storage_loading"))
            assertEquals("On disk · Loading", text("state_storage_disk_read__loading"))

            // The graph's read fails while the disk's is still out: the one is over, the other still says it is out.
            stats.countDown()
            s.until("the graph's read to end") { text(STORE) == "error" }
            assertFalse(drawn("storage_loading"), "nothing turns above a read that is over")
            assertTrue(drawn("storage_error"))
            assertEquals("loading", text(DISK))
            assertTrue(drawn("state_storage_disk_read__loading"))

            disk.countDown()
            s.until("the disk's read to end") { text(DISK) == "populated" }
            assertFalse(drawn("state_storage_disk_read__loading"))
            assertTrue(drawn("card_storage_disk"))
            assertEquals("error", text(STORE))
        }
    }

    @Test
    fun aFreshDeviceHoldsNothingYetAndShowsNoZero() =
        page(Answer(200, """{"data":{"total_nodes":0,"nodes_by_type":{},"nodes_by_scope":{},"recent_nodes_24h":0,"oldest_node_date":null,"newest_node_date":null}}"""), NO_ASSISTANT) { s ->
            assertEquals("empty" to "not_on_this_node", s.settled())
            assertEquals(listOf(english("mobile.storage_empty")), s.words("storage_empty"))
            assertFalse(drawn("card_storage_graph") || drawn("row_storage_total_nodes"))
        }

    // csd-case: CSD-040 stats.answer=refused
    // csd-case: CSD-040 stats.answer=declined
    @Test
    fun aNoToTheCountIsSaidAsANoByItsReason() {
        for ((answer, sentence) in listOf(
            Answer(501, """{"error":"no graph here","reason_id":"memory.no_graph_backend"}""") to "memory.no_graph_backend",
            Answer(503, """{"error":"cannot count","reason_id":"memory.graph_unreadable","detail":"scope local"}""") to "memory.graph_unreadable",
            // The operator gate answers in prose and gives no id (server 0.7.8, federation_peers.rs).
            Answer(401, """{"error":"invalid or expired session"}""") to "auth.session_expired",
            Answer(403, """{"error":"this needs the owner (SYSTEM_ADMIN) role"}""") to "auth.not_the_owner",
        )) page(answer, NO_ASSISTANT) { s ->
            assertEquals("refused", s.settled().first, "${answer.status}")
            assertEquals(listOf(english(sentence)), s.words("state_storage_store__refused"), "${answer.status}: the sentence for it, and nothing else")
            assertFalse(drawn("storage_error") || drawn("card_storage_graph"), "${answer.status}: neither a failure nor a count")
        }
    }

    // csd-case: CSD-040 stats=failed
    // csd-case: CSD-040 mode=failed
    @Test
    fun aReadThatFailedSaysWhatCanBeDoneOnAPageWithoutARefresh() = page(Answer(500, "boom"), Answer(502, "")) { s ->
        assertEquals("error" to "error", s.settled())
        for (tag in listOf("storage_error", "storage_disk_error")) {
            val said = s.words(tag).drop(1) // under the block's own heading
            assertEquals(listOf(english("mobile.state_read_failed"), english("mobile.storage_read_failed_body")), said.take(2), "$tag: $said")
        }
        assertFalse(s.words().any { "refresh" in it.lowercase() }, "there is nothing to refresh here: ${s.words()}")
        assertFalse(s.words().any { "failed to load graph stats" in it }, "${s.words()}")
    }

    // csd-case: CSD-040 mode.answer=refused
    // csd-case: CSD-040 mode.answer=declined
    // csd-case: CSD-040 mode.answer=limited
    @Test
    fun aNoToTheDiskFactsIsSaidAsANoAndTheCountStands() {
        for ((answer, sentence) in listOf(
            Answer(423, """{"detail":{"kind":"stopped_by_owner","message":"stopped","since":"2026-12-24T00:00:00Z"}}""") to "notice.stop.text",
            Answer(401, """{"detail":"Invalid session token"}""") to "auth.session_expired",
            Answer(429, """{"detail":"Rate limit exceeded","error":"rate_limit_exceeded","retry_after":3}""") to "mobile.state_too_many_requests",
        )) page(COUNTED, answer) { s ->
            assertEquals("populated" to "refused", s.settled(), "${answer.status}")
            assertEquals(listOf(english(sentence)), s.words("state_storage_disk_read__refused"), "${answer.status}")
            assertFalse(drawn("storage_disk_error") || drawn("card_storage_disk"), "${answer.status}")
        }
    }

    // csd-case: CSD-040 mode.answer=not_here
    @Test
    fun aDeviceWithoutAnAssistantSaysWhoseTheDiskFactsAre() = page(COUNTED, NO_ASSISTANT) { s ->
        assertEquals("populated" to "not_on_this_node", s.settled())
        assertEquals(listOf(english("mobile.storage_disk_not_on_this_node")), s.words("storage_disk_not_on_this_node"))
        assertFalse(drawn("card_storage_disk"))
    }

    private companion object {
        const val STORE = "state_storage_store"
        const val DISK = "state_storage_disk_read"
        val OUT = setOf(null, "idle", "loading")
        val COUNTED = Answer(
            200,
            """{"data":{"total_nodes":18422,"nodes_by_type":{"concept":12,"tsdb_data":18400,"audit_entry":10},"nodes_by_scope":{"identity":17,"local":18405},"recent_nodes_24h":96,"oldest_node_date":"2025-11-04T08:12:00Z","newest_node_date":"2026-09-25T06:40:11Z"}}""",
        )
        val MEASURED = Answer(
            200,
            """{"data":{"mode":"PROXY","available_disk_bytes":214748364800,"server_minimum_disk_bytes":1000,"server_eligible":true,"data_dir":"/home/ada/ciris"}}""",
        )
        /** A device without an AI assistant has no such route. */
        val NO_ASSISTANT = Answer(404)
    }
}
