package ai.ciris.mobile.shared.ui.screens.graph

import ai.ciris.api.models.GraphScope
import ai.ciris.api.models.NodeType
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What the memory picture's page draws in each of its states (CSD-028), with the real English words. */
class GraphMemoryDrawnTest {

    @BeforeTest fun setUp() = FirstRunKit.arm()
    @AfterTest fun tearDown() = FirstRunKit.disarm()

    private fun point(id: String, scope: GraphScope, x: Float) =
        GraphNodeDisplay(id = id, type = NodeType.CONCEPT, scope = scope, label = "words of $id", color = Color.Red, x = x, y = 300f)
    /** A layout that stands still: the cylinder turns by itself. */
    private val picture = GraphDisplayState(
        nodes = listOf(point("m1", GraphScope.LOCAL, 200f), point("m2", GraphScope.LOCAL, 300f), point("m3", GraphScope.COMMUNITY, 400f)),
        layout = GraphLayout.TIMELINE, asked = true,
    )
    private val counted = GraphStats(totalNodes = 3, totalEdges = 1, nodesByScope = mapOf(GraphScope.LOCAL to 2, GraphScope.COMMUNITY to 1))

    private val drawn get() = FirstRunKit.registered.toMap()
    private fun text(tag: String) = FirstRunKit.registered[tag]?.text

    private inner class Page {
        var state by mutableStateOf(GraphDisplayState())
        var stats by mutableStateOf<GraphStats?>(null)
        lateinit var scene: FirstRunKit.Scene

        fun press(tag: String) {
            assertTrue(TestAutomation.triggerClick(tag), "$tag is not there to press; drawn: ${drawn.keys.sorted()}")
            scene.frames(20)
        }
        fun show(next: GraphDisplayState, counts: GraphStats? = null) { state = next; stats = counts; scene.frames(10) }
    }

    private fun page(width: Int = 900, textSize: Float = 1f, steps: Page.() -> Unit) {
        FirstRunKit.registered.clear()
        val page = Page()
        FirstRunKit.Scene(width, 700, 1f, textSize) {
            FirstRunKit.Themed {
                GraphMemoryScreen(
                    state = page.state, filter = GraphFilter(), stats = page.stats, cylinderLayout = CylinderLayout(), onRefresh = {}, onFilterChange = {},
                    onLayoutChange = {}, onNodeSelected = {}, onViewportChange = {}, onNodeDragStart = {}, onNodeDrag = { _, _, _ -> }, onNodeDragEnd = {},
                    onStartSimulation = {}, onStopSimulation = {}, onSwitchToList = {},
                )
            }
        }.use {
            page.scene = it
            it.frames(20)
            page.steps()
        }
    }

    private val block = "state_graph_memory_memories"
    private val parts = setOf(
        "graph_canvas", "graph_loading", "graph_memory_empty", "${block}__error", "${block}__refused", "${block}__not_on_this_node", "${block}__unknown",
    )

    /** The first frame said "No graph data", a read that was out or had failed was drawn over the last picture, and the counts began at 0. */
    @Test
    fun thePageIsInOneStateAndCountsOnlyWhatWasListed() = page {
        fun shows(word: String, part: String?, memories: String = "Nodes: —", links: String = "Edges: —") {
            assertEquals(word, text(block))
            assertEquals(setOfNotNull(part), drawn.keys intersect parts, word)
            assertEquals(memories to links, text("stat_graph_memory_memory_count") to text("stat_graph_memory_link_count"), word)
        }
        shows("idle", null)
        show(GraphDisplayState(asked = true, isLoading = true)); shows("loading", "graph_loading")
        show(GraphDisplayState(asked = true, failure = ReadFailure.Failed("HTTP 500"))); shows("error", "${block}__error")
        show(GraphDisplayState(asked = true, failure = ReadFailure.Refused("auth.not_the_owner"))); shows("refused", "${block}__refused")
        show(GraphDisplayState(asked = true, failure = ReadFailure.NotOnThisNode("HTTP 501", because = "memory.no_graph_backend")))
        shows("not_on_this_node", "${block}__not_on_this_node")
        show(GraphDisplayState(asked = true, failure = ReadFailure.Failed("HTTP 503", because = "memory.graph_unreadable"))); shows("unknown", "${block}__unknown")
        show(GraphDisplayState(asked = true), GraphStats()); shows("empty", "graph_memory_empty", "Nodes: 0", "Edges: 0")
        assertTrue(drawn.keys.none { it.startsWith("stat_graph_memory_by_scope.") })
        show(picture, counted); shows("populated", "graph_canvas", "Nodes: 3", "Edges: 1")
    }

    /** Eighteen memories filed under community are what a person would act on, and nothing drew it. */
    @Test
    fun thePictureCountsEachScopeAndSaysWhenItIsNotTheWholeRange() = page {
        show(picture, counted)
        assertEquals(
            listOf("Local: 2", "Identity: 0", "Environment: 0", "Community: 1"),
            GraphScope.entries.map { text("stat_graph_memory_by_scope.${it.value}") },
        )
        assertFalse("txt_graph_memory_cut" in drawn)
        show(picture.copy(cut = true), counted)
        assertEquals("Showing the newest 3 memories. There are more in this time range.", text("txt_graph_memory_cut"))
    }

    /** Its id and the time it last changed were drawn without the id and the time. */
    @Test
    fun aSelectedMemorySaysItsIdAndItsScope() = page {
        show(picture.copy(selectedNodeId = "m3"), counted)
        assertEquals("ID: m3", text("txt_graph_memory_opened_id"))
        assertEquals("Community", text("chip_graph_memory_opened_scope"))
        assertEquals("words of m3", text("txt_graph_memory_opened_words"))
    }

    /** Play was drawn in every layout and did nothing in four of the five. */
    @Test
    fun playIsDrawnOnlyWhereItSettles() = page {
        for (layout in GraphLayout.entries.filter { it != GraphLayout.CYLINDER }) {
            show(picture.copy(layout = layout), counted)
            assertEquals(layout == GraphLayout.FORCE, "btn_graph_memory_settle" in drawn, layout.name)
        }
    }

    /** With the words beside it the bar is wider than a narrow phone: Refresh is what stays in sight. */
    @Test
    fun aNarrowPhoneShowsTheSwitchToTheListAndRefresh() = page(width = 360) {
        show(picture.copy(layout = GraphLayout.FORCE), counted)
        for (tag in listOf("btn_graph_memory_switch_list", "btn_graph_memory_refresh")) {
            val box = drawn.getValue(tag)
            assertTrue(box.x >= 0 && box.x + box.w <= 360 && box.w >= 40, "$tag: $box")
        }
    }

    /** The panel was placed 64 dp down, over the end of a bar that is 80 dp high, and more with larger text. */
    @Test
    fun theFiltersOpenUnderTheBarAtEveryTextSize() {
        for (textSize in listOf(1f, 1.3f, 1.6f, 2f)) for (width in listOf(360, 900)) page(width, textSize) {
            show(picture, counted)
            press("btn_graph_memory_toggle_filters")
            val controls = listOf("switch_list", "toggle_filters", "open_layouts", "refresh").maxOf { drawn.getValue("btn_graph_memory_$it").run { y + h } }
            // The bar ends 8 dp under its controls, and the panel's own margin above its first line is 12 dp.
            val panel = drawn.getValue("btn_graph_memory_close_filters").y - 12
            assertTrue(panel >= controls + 8, "the panel starts at $panel, the bar ends at ${controls + 8}: $width dp, text at $textSize")
        }
    }

    @Test
    fun refreshSaysWhyItIsOff() = page {
        show(GraphDisplayState(asked = true, isLoading = true))
        var waited = 0
        while ("btn_graph_memory_refresh__reason" !in drawn && waited++ < 200) { Thread.sleep(20); scene.frames(2) }
        assertEquals("Loading...", text("btn_graph_memory_refresh__reason"))
        assertFalse(TestAutomation.triggerClick("btn_graph_memory_refresh"))
        show(picture, counted)
        assertFalse("btn_graph_memory_refresh__reason" in drawn)
        press("btn_graph_memory_refresh")
    }
}
