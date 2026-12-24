package ai.ciris.mobile.shared.viewmodels

import ai.ciris.api.models.GraphScope
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.graph.GraphBody
import ai.ciris.mobile.shared.ui.screens.graph.GraphLayout
import ai.ciris.mobile.shared.ui.screens.graph.graphBody
import ai.ciris.mobile.shared.ui.screens.memoryFailureWord
import ai.ciris.mobile.shared.viewmodels.PageWire.Companion.awaitThat
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.util.concurrent.CountDownLatch
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The memory picture's one question over a real socket (CSD-028): what is asked, and what is left of an old answer. */
@OptIn(ExperimentalCoroutinesApi::class)
class MemoryPicturePageTest {
    private val made = mutableListOf<ViewModel>()
    private val words = LocalizationHelper.getManager()

    @BeforeTest fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        LocalizationHelper.setManager(FirstRunKit.english)
    }
    @AfterTest fun tearDown() {
        stopViewModels(made)
        Dispatchers.resetMain()
        LocalizationHelper.setManager(words)
    }

    private fun node(id: String, scope: String = "local", at: String = "2026-12-24T10:00:00Z") =
        """{"id":"$id","type":"concept","scope":"$scope","attributes":{"content":"words of $id"},"version":1,"updated_by":"system","updated_at":"$at"}"""
    private fun answer(nodes: List<String>, edges: String = "", truncated: String = "") =
        200 to """{"data":{"memories":[${nodes.joinToString(",")}],"edges":[$edges],"start_time":"a","end_time":"b","total":${nodes.size},"buckets":null$truncated}}"""
    private val three = answer(
        listOf(node("m1"), node("m2"), node("m3", "community", "2026-12-20T10:00:00Z")),
        """{"source":"m1","target":"m3","relationship":"related_to","scope":"local","weight":1.0}""",
    )

    private fun on(first: Pair<Int, String> = three, block: suspend (PageWire, GraphMemoryViewModel) -> Unit) = PageWire { first }.use { wire ->
        runBlocking { block(wire, GraphMemoryViewModel(CIRISApiClient(wire.url, "tok")).also { made += it }) }
    }
    private suspend fun GraphMemoryViewModel.settled() = awaitThat("the picture was answered") { !displayState.value.isLoading }
    private suspend fun GraphMemoryViewModel.visit() { loadGraphData(); settled() }
    private val GraphMemoryViewModel.ids get() = displayState.value.nodes.map { it.id }

    // csd-case: CSD-028 graph=ok
    @Test
    fun thePictureIsOfAllFourScopesAndCountsEach() = on { wire, vm ->
        assertEquals(GraphBody.IDLE, graphBody(vm.displayState.value), "nobody has asked yet, so nothing says that the range is empty")
        assertNull(vm.stats.value)
        vm.visit()
        val asked = wire.asked.single()
        assertEquals("/v1/memory/timeline", asked.path)
        assertEquals(setOf("hours=168", "include_edges=true", "include_metrics=false"), asked.query.split("&").toSet(), "no scope: there is none to pick")
        assertEquals(listOf("m1", "m2", "m3"), vm.ids)
        val counted = assertNotNull(vm.stats.value)
        assertEquals(3 to 1, counted.totalNodes to counted.totalEdges)
        assertEquals(mapOf(GraphScope.LOCAL to 2, GraphScope.COMMUNITY to 1), counted.nodesByScope)
        assertFalse(vm.displayState.value.cut)
    }

    /** CIRISClient#627: the device's own cut was not read, and the app's was not said. */
    @Test
    fun aPictureThatIsNotTheWholeRangeIsKnownToBe() = on(answer(listOf(node("m1")), truncated = ""","truncated":true""")) { wire, vm ->
        vm.visit()
        assertTrue(vm.displayState.value.cut)
        wire.answer = { answer(listOf(node("m1")), truncated = ""","truncated":false""") }
        vm.refresh(); vm.settled()
        assertFalse(vm.displayState.value.cut)
        wire.answer = { answer((1..1001).map { node("n$it") }) }
        vm.refresh(); vm.settled()
        assertEquals(1000, vm.ids.size)
        assertEquals("n1", vm.ids.first(), "the newest are kept")
        assertTrue(vm.displayState.value.cut, "a device before 0.7.7 does not say it, but one was left out here")
    }

    /** The old picture, its counts and the memory selected stayed while a new answer was out, and under a read that failed. */
    // csd-case: CSD-028 graph=failed
    @Test
    fun aNewQuestionLetsThePictureOfTheOldOneGo() = on { wire, vm ->
        vm.visit()
        vm.selectNode("m1")
        assertEquals("m1", vm.displayState.value.selectedNode?.id)
        val release = CountDownLatch(1)
        wire.answer = { PageWire.held(release); 500 to """{"detail":"boom"}""" }
        vm.updateFilter(vm.filter.value.copy(hours = 6))
        fun nothingOld() {
            assertEquals(emptyList(), vm.ids)
            assertEquals(emptyList(), vm.displayState.value.edges)
            assertNull(vm.displayState.value.selectedNodeId)
            assertNull(vm.stats.value)
        }
        assertEquals(GraphBody.LOADING, graphBody(vm.displayState.value))
        nothingOld()
        release.countDown()
        vm.settled()
        assertEquals(GraphBody.FAILED, graphBody(vm.displayState.value))
        assertEquals("error", memoryFailureWord(assertNotNull(vm.displayState.value.failure)))
        nothingOld()
        wire.answer = { three }
        vm.refresh(); vm.settled()
        assertEquals(GraphBody.POPULATED, graphBody(vm.displayState.value))
        assertNull(vm.displayState.value.failure)
    }

    /** Whatever the device answered came out as "Failed to load graph:" and the exception's words. */
    @Test
    fun whatTheDeviceSaysOfItselfIsNotAReadThatFailed() = on { wire, vm ->
        suspend fun came(status: Int, body: String): ReadFailure {
            wire.answer = { status to body }
            vm.visit()
            return assertNotNull(vm.displayState.value.failure)
        }
        assertEquals("auth.not_the_owner", assertIs<ReadFailure.Refused>(came(403, """{"error":"federation peer sideband writes require the owner (SYSTEM_ADMIN) role"}""")).textKey)
        assertEquals("memory.no_graph_backend", assertIs<ReadFailure.NotOnThisNode>(came(501, """{"error":"no graph","reason_id":"memory.no_graph_backend"}""")).because)
        val unreadable = came(503, """{"error":"cannot read","reason_id":"memory.graph_unreadable"}""")
        assertEquals("unknown", memoryFailureWord(unreadable))
        assertIs<ReadFailure.Failed>(came(200, """{"metadata":{}}"""))
    }

    @Test
    fun theSlowerAnswerToAnEarlierPickIsNotDrawn() = on { wire, vm ->
        val release = CountDownLatch(1)
        wire.answer = { if ("hours=6&" in it.query) { PageWire.held(release); answer(listOf(node("of-the-first-pick"))) } else answer(listOf(node("of-the-last-pick"))) }
        vm.updateFilter(vm.filter.value.copy(hours = 6))
        vm.updateFilter(vm.filter.value.copy(hours = 24))
        vm.settled()
        release.countDown()
        delay(500)
        assertEquals(listOf("of-the-last-pick"), vm.ids)
    }

    @Test
    fun aPageThatIsLeftKeepsWhatWasPickedAndNotThePicture() = on { _, vm ->
        vm.updateFilter(vm.filter.value.copy(hours = 24, includeTelemetry = true))
        vm.settled()
        vm.changeLayout(GraphLayout.TIMELINE)
        vm.selectNode("m1")
        vm.dropPicture()
        assertEquals(GraphBody.IDLE, graphBody(vm.displayState.value), "the next visit does not open on this one's picture")
        assertNull(vm.displayState.value.selectedNodeId)
        assertEquals(24 to true, vm.filter.value.hours to vm.filter.value.includeTelemetry)
        assertEquals(GraphLayout.TIMELINE, vm.displayState.value.layout)
    }

    /** After a refresh the points of a timeline stood in a ring of chance, and picking the force layout did not start it. */
    @Test
    fun aNewAnswerIsDrawnInTheLayoutPickedAndTheForceLayoutSettles() = on { _, vm ->
        vm.setCanvasSize(800f, 600f)
        vm.changeLayout(GraphLayout.TIMELINE)
        vm.visit()
        assertEquals(listOf(400f, 740f, 60f), vm.displayState.value.nodes.map { it.x }, "by the time each last changed, the oldest at the left")

        assertFalse(vm.displayState.value.isSimulationRunning)
        vm.changeLayout(GraphLayout.FORCE)
        assertTrue(vm.displayState.value.isSimulationRunning)
    }
}
