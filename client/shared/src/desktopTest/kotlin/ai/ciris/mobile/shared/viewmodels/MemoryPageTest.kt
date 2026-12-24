package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.MemoryRead
import ai.ciris.mobile.shared.ui.screens.MemoryScreenState
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.memoryFailureWord
import ai.ciris.mobile.shared.viewmodels.PageWire.Companion.awaitThat
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import java.util.concurrent.CountDownLatch
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.test.fail

/** The memory page over a real socket (CSD-027): four questions, each asked, answered and let go by itself. */
@OptIn(ExperimentalCoroutinesApi::class)
class MemoryPageTest {
    private val made = mutableListOf<ViewModel>()
    private val words = LocalizationHelper.getManager()

    /** With the bundle: which of the device's reasons has a sentence is asked of it. */
    @BeforeTest fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        LocalizationHelper.setManager(FirstRunKit.english)
    }
    @AfterTest fun tearDown() {
        stopViewModels(made)
        Dispatchers.resetMain()
        LocalizationHelper.setManager(words)
    }

    private val totals = "/v1/memory/stats"
    private val timeline = "/v1/memory/timeline"
    private val query = "/v1/memory/query"
    private val one = "/v1/memory/found"

    private fun node(id: String) =
        """{"id":"$id","type":"concept","scope":"local","attributes":{"content":"a note"},"version":1,"updated_by":"system","updated_at":"2026-12-24T10:00:00Z"}"""

    private fun page(more: (PageWire.Ask) -> Pair<Int, String>? = { null }): (PageWire.Ask) -> Pair<Int, String> = { ask ->
        more(ask) ?: when (ask.path) {
            totals -> 200 to """{"data":{"total_nodes":7,"nodes_by_type":{"concept":7},"nodes_by_scope":{"local":7},"recent_nodes_24h":2}}"""
            timeline -> 200 to """{"data":{"memories":[${node("recent")}],"edges":[],"start_time":"a","end_time":"b","total":1,"buckets":null,"truncated":false}}"""
            query -> 200 to """{"data":[${node("found")}]}"""
            one -> 200 to """{"data":${node("found")}}"""
            else -> 404 to "{}"
        }
    }

    private fun on(answer: (PageWire.Ask) -> Pair<Int, String> = page(), block: suspend (PageWire, MemoryViewModel) -> Unit) = PageWire(answer).use { wire ->
        runBlocking { block(wire, MemoryViewModel(CIRISApiClient(wire.url, "tok")).also { made += it }) }
    }

    private suspend fun MemoryViewModel.visit() { startPolling(); settled() }
    private suspend fun MemoryViewModel.find(what: String) { search(what); settled() }
    private suspend fun MemoryViewModel.open(id: String) { selectNode(id); settled() }
    private suspend fun MemoryViewModel.settled() = awaitThat("every question was answered") {
        state.value.run { listOf(stats, recent, found, opened) }.none { it is MemoryRead.Asking }
    }

    private fun <T> got(read: MemoryRead<T>): T = (read as? MemoryRead.Got ?: fail("no answer: $read")).answer
    private val MemoryScreenState.recentIds get() = got(recent).memories.map { it.id }
    private val MemoryScreenState.foundIds get() = got(found).memories.map { it.id }

    // csd-case: CSD-027 stats=ok
    // csd-case: CSD-027 timeline=ok
    // csd-case: CSD-027 results=ok
    // csd-case: CSD-027 results.answer=listed
    // csd-case: CSD-027 detail=ok
    @Test
    fun eachQuestionHasItsOwnAnswer() = on { _, vm ->
        vm.visit()
        assertEquals(7, got(vm.state.value.stats).totalNodes)
        assertEquals(listOf("recent"), vm.state.value.recentIds)
        assertEquals(MemoryRead.Idle, vm.state.value.found, "nothing was searched")
        vm.find("note")
        assertEquals(listOf("found"), vm.state.value.foundIds)
        assertEquals(listOf("recent"), vm.state.value.recentIds, "under it, for when the search is cleared")
        vm.open("found")
        assertEquals("found", got(vm.state.value.opened).id)
        vm.clearSelection()
        assertEquals(MemoryRead.Idle, vm.state.value.opened)
        assertEquals(listOf("found"), vm.state.value.foundIds, "a memory that is closed gives the search's answer back")
    }

    /** One error was for the whole page: totals that failed were only logged, and the last count stayed as if current. */
    // csd-case: CSD-027 stats=failed
    // csd-case: CSD-027 timeline=failed
    // csd-case: CSD-027 results=failed
    // csd-case: CSD-027 detail=failed
    @Test
    fun aReadThatFailedFailsAloneAndLeavesNothingOldBehind() = on { wire, vm ->
        fun failure(read: MemoryRead<*>) = assertIs<ReadFailure.Failed>(assertIs<MemoryRead.No>(read).failure)
        vm.visit()
        wire.answer = page { if (it.path == totals) 500 to """{"detail":"boom"}""" else null }
        vm.refresh(); vm.settled()
        failure(vm.state.value.stats)
        assertEquals(listOf("recent"), vm.state.value.recentIds)

        wire.answer = page { if (it.path == timeline) 200 to """{"metadata":{}}""" else null }
        vm.refresh(); vm.settled()
        failure(vm.state.value.recent)
        assertEquals(7, got(vm.state.value.stats).totalNodes)

        wire.answer = page { if (it.path == query || it.path == one) 500 to "upstream" else null }
        vm.find("note")
        failure(vm.state.value.found)
        vm.open("found")
        failure(vm.state.value.opened)
    }

    // csd-case: CSD-027 results.answer=refused
    // csd-case: CSD-027 results.answer=declined
    // csd-case: CSD-027 results.answer=not_kept
    // csd-case: CSD-027 results.answer=unreadable
    @Test
    fun whatTheDeviceSaysOfItselfIsNotAReadThatFailed() = on { wire, vm ->
        suspend fun came(status: Int, body: String): ReadFailure {
            wire.answer = { status to body }
            vm.find("note")
            return assertIs<MemoryRead.No>(vm.state.value.found).failure
        }
        val stopped = came(423, """{"detail":{"kind":"stopped_by_owner","message":"Stopped","since":"2026-12-24T00:00:00Z"}}""")
        assertEquals("notice.stop.text", assertIs<ReadFailure.Refused>(stopped).textKey)
        val notTheOwner = came(403, """{"error":"federation peer sideband writes require the owner (SYSTEM_ADMIN) role"}""")
        assertEquals("auth.not_the_owner", assertIs<ReadFailure.Refused>(notTheOwner).textKey)
        val notKept = came(501, """{"error":"no graph","reason_id":"memory.no_graph_backend"}""")
        assertEquals("memory.no_graph_backend", assertIs<ReadFailure.NotOnThisNode>(notKept).because)
        val unreadable = came(503, """{"error":"cannot read","reason_id":"memory.graph_unreadable"}""")
        assertEquals("memory.graph_unreadable", assertIs<ReadFailure.Failed>(unreadable).because)
        assertEquals("unknown", memoryFailureWord(unreadable))

        wire.answer = { 404 to """{"error":"no such node","reason_id":"memory.node_not_found"}""" }
        vm.open("gone")
        assertEquals("memory.node_not_found", assertIs<ReadFailure.NotOnThisNode>(assertIs<MemoryRead.No>(vm.state.value.opened).failure).because)
    }

    /** The page asked for fifty and drew the fifty that came as all there were. */
    @Test
    fun aSearchAsksForOneMoreThanItDrawsToKnowWhetherThereAreMore() = on { wire, vm ->
        fun found(count: Int) = page { ask -> if (ask.path == query) 200 to """{"data":[${(1..count).joinToString(",") { node("n$it") }}]}""" else null }
        vm.visit()
        wire.answer = found(51)
        vm.find("note")
        assertEquals("51", Json.parseToJsonElement(wire.asked.last { it.path == query }.body).jsonObject["limit"].toString())
        assertEquals((1..50).map { "n$it" }, vm.state.value.foundIds)
        assertTrue(got(vm.state.value.found).cut)
        wire.answer = found(50)
        vm.find("notes")
        assertEquals(50, vm.state.value.foundIds.size)
        assertFalse(got(vm.state.value.found).cut, "these are all")
    }

    /** The view model lives as long as the app: a visit opened on the last one's search and the memory left open. */
    @Test
    fun everyVisitStartsWithNothingSearchedOpenedOrPicked() = on { wire, vm ->
        vm.visit()
        vm.updateFilter(vm.state.value.filter.copy(scope = "identity", hours = 48))
        vm.find("note")
        vm.open("found")
        vm.stopPolling()

        val release = CountDownLatch(1)
        wire.answer = page { PageWire.held(release); null }
        vm.startPolling()
        assertEquals(MemoryScreenState(stats = MemoryRead.Asking, recent = MemoryRead.Asking), vm.state.value)
        release.countDown()
        vm.settled()
        assertEquals(listOf("recent"), vm.state.value.recentIds)
    }

    /** A search's answer stayed under words, or under a scope, that it was not asked over. */
    @Test
    fun aPickOrAnEditLetsGoOfTheAnswerToAnotherQuestion() = on { wire, vm ->
        fun hold() = CountDownLatch(1).also { release -> wire.answer = page { if (it.path == timeline) PageWire.held(release); null } }
        vm.visit()
        vm.find("note")
        val first = hold()
        vm.updateFilter(vm.state.value.filter.copy(hours = 48))
        assertEquals(MemoryRead.Asking, vm.state.value.recent)
        assertEquals(listOf("found"), vm.state.value.foundIds, "a search is asked over no range")
        first.countDown()
        vm.settled()
        vm.updateFilter(vm.state.value.filter.copy(hours = 48))
        assertEquals(listOf("recent"), vm.state.value.recentIds, "the pick that stands asks nothing")

        val second = hold()
        vm.updateFilter(vm.state.value.filter.copy(scope = "identity"))
        assertEquals(MemoryRead.Idle, vm.state.value.found)
        assertEquals(MemoryRead.Asking, vm.state.value.recent)
        second.countDown()
        vm.settled()
        assertTrue("scope=identity" in wire.asked.last { it.path == timeline }.query)
        vm.find("note")
        assertTrue("\"identity\"" in wire.asked.last { it.path == query }.body)
        vm.search("")
        assertEquals(MemoryRead.Idle, vm.state.value.found)
    }

    @Test
    fun anAnswerThatIsNoLongerWaitedForIsNotDrawn() = on { wire, vm ->
        vm.visit()
        val release = CountDownLatch(1)
        wire.answer = page { ask ->
            if (ask.path == one || "first" in ask.body) PageWire.held(release)
            null
        }
        vm.search("first")
        vm.search("")
        vm.selectNode("found")
        assertEquals(MemoryRead.Asking, vm.state.value.opened)
        vm.clearSelection()
        release.countDown()
        delay(500)
        assertEquals(MemoryRead.Idle, vm.state.value.found, "the search was cleared while it was out")
        assertEquals(MemoryRead.Idle, vm.state.value.opened, "the memory was closed while it was asked for")
    }
}
