package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What the memory page draws in each of its states and what its controls do (CSD-027), with the real English words. */
class MemoryDrawnTest {

    @BeforeTest fun setUp() = FirstRunKit.arm()
    @AfterTest fun tearDown() = FirstRunKit.disarm()

    private fun memory(id: String, changed: String? = "2026-12-24T10:00:00Z") =
        MemoryNodeData(id = id, type = "concept", scope = "local", contentPreview = "words of $id", attributesJson = "content: words of $id", updatedAt = changed)
    private fun list(vararg memories: MemoryNodeData, cut: Boolean = false) = MemoryRead.Got(MemoryList(memories.toList(), cut))
    private val unreadable = MemoryRead.No(ReadFailure.Failed("HTTP 503", because = "memory.graph_unreadable"))
    private val broken = MemoryRead.No(ReadFailure.Failed("HTTP 500"))
    private val refused = MemoryRead.No(ReadFailure.Refused("auth.not_the_owner"))
    private val notKept = MemoryRead.No(ReadFailure.NotOnThisNode("HTTP 501", because = "memory.no_graph_backend"))

    private val drawn get() = FirstRunKit.registered.toMap()
    private fun text(tag: String) = FirstRunKit.registered[tag]?.text

    private inner class Page(first: MemoryScreenState) {
        var state by mutableStateOf(first)
        val searched = mutableListOf<String>()
        val picked = mutableListOf<MemoryFilter>()
        var closed = 0
        lateinit var scene: FirstRunKit.Scene

        fun press(tag: String) {
            assertTrue(TestAutomation.triggerClick(tag), "$tag is not there to press; drawn: ${drawn.keys.sorted()}")
            scene.frames(20)
        }
        fun type(words: String) {
            TestAutomation.requestTextInput("input_memory_search", words, clearFirst = true)
            scene.frames(10)
        }
        fun show(next: MemoryScreenState) { state = next; scene.frames(10) }
    }

    private fun page(first: MemoryScreenState, steps: Page.() -> Unit) {
        FirstRunKit.registered.clear()
        val page = Page(first)
        FirstRunKit.Scene(900, 1600, 1f) {
            FirstRunKit.Themed {
                MemoryScreen(
                    memoryState = page.state, onRefresh = {}, onSearch = { page.searched += it }, onFilterChange = { page.picked += it },
                    onNodeSelect = {}, onClearSelection = { page.closed++ },
                )
            }
        }.use {
            page.scene = it
            it.frames(20)
            page.steps()
        }
    }

    /** Each answer that was not a list came out as one English sentence in one banner. */
    @Test
    fun theRecentListIsInOneState() = page(MemoryScreenState()) {
        val block = "state_memory_recent"
        val parts = setOf("memory_loading", "memory_empty", "memory_list", "${block}__error", "${block}__refused", "${block}__not_on_this_node", "${block}__unknown")
        fun shows(word: String, part: String?) {
            assertEquals(word, text(block))
            assertEquals(setOfNotNull(part), drawn.keys intersect parts, word)
        }
        shows("idle", null)
        show(MemoryScreenState(recent = MemoryRead.Asking)); shows("loading", "memory_loading")
        show(MemoryScreenState(recent = broken)); shows("error", "${block}__error")
        show(MemoryScreenState(recent = refused)); shows("refused", "${block}__refused")
        show(MemoryScreenState(recent = notKept)); shows("not_on_this_node", "${block}__not_on_this_node")
        assertTrue("This device's store has no memory graph to read." in text("${block}__not_on_this_node").orEmpty(), text("${block}__not_on_this_node"))
        show(MemoryScreenState(recent = unreadable)); shows("unknown", "${block}__unknown")
        show(MemoryScreenState(recent = list())); shows("empty", "memory_empty")
        show(MemoryScreenState(recent = list(memory("m1")))); shows("populated", "memory_list")
        assertEquals("2026-12-24 10:00:00", text("txt_memory_recent_changed.m1"))
        assertEquals("Local", text("chip_memory_recent_scope.m1"))
        assertFalse("txt_memory_recent_cut" in drawn, "the device says that this is all")
    }

    /** CIRISClient#627. */
    @Test
    fun aListThatIsCutSaysSo() = page(MemoryScreenState(recent = list(memory("m1"), memory("m2", changed = null), cut = true))) {
        assertEquals("Showing the newest 2 memories. There are more in this time range.", text("txt_memory_recent_cut"))
        assertEquals("Unknown", text("txt_memory_recent_changed.m2"))
    }

    /** "Search Results (50)" stood over the first fifty of any number, and nothing said that there were more. */
    @Test
    fun aSearchThatFoundMoreThanIsDrawnSaysSo() = page(MemoryScreenState(found = list(memory("m1"), memory("m2"), cut = true))) {
        assertEquals("Showing 2 memories. There are more that match this search.", text("txt_memory_found_cut"))
        show(MemoryScreenState(found = list(memory("m1"), memory("m2"))))
        assertTrue("item_memory_node_m2" in drawn && "txt_memory_found_cut" !in drawn, "these are all")
    }

    /** Totals that nobody had counted were not drawn at all, so nothing said that they were missing. */
    @Test
    fun theTotalIsADashUntilTheDeviceCounted() = page(MemoryScreenState()) {
        assertEquals("—", text("stat_memory_total"))
        show(MemoryScreenState(stats = broken))
        assertEquals("—", text("stat_memory_total"))
        show(MemoryScreenState(stats = MemoryRead.Got(MemoryStatsData(totalNodes = 0))))
        assertEquals("0", text("stat_memory_total"))
        show(MemoryScreenState(stats = MemoryRead.Got(MemoryStatsData(totalNodes = 7, nodesByType = mapOf("concept" to 7)))))
        assertEquals("7", text("stat_memory_total"))
        assertEquals("concept: 7", text("stat_memory_by_type.concept"))
    }

    /** A search that found nothing drew the recent list, as if those were what it had found. */
    @Test
    fun aSearchIsAnsweredInPlaceOfTheRecentList() = page(MemoryScreenState(recent = list(memory("m1")), found = list())) {
        val rest = state
        assertEquals("empty", text("state_memory_found"))
        assertEquals("No memories match this search.", text("state_memory_found__empty"))
        assertFalse("item_memory_node_m1" in drawn)
        show(rest.copy(found = MemoryRead.Asking))
        assertTrue("state_memory_found__loading" in drawn && "item_memory_node_m1" !in drawn)
        show(rest.copy(found = broken))
        assertTrue("state_memory_found__error" in drawn && "item_memory_node_m1" !in drawn)
        show(rest.copy(found = list(memory("m2"))))
        assertEquals("populated", text("state_memory_found"))
        assertTrue("item_memory_node_m2" in drawn && "item_memory_node_m1" !in drawn)
        assertEquals("words of m2", text("txt_memory_found_words.m2"))
        show(rest.copy(found = MemoryRead.Idle))
        assertTrue("item_memory_node_m1" in drawn)
    }

    @Test
    fun theSearchsAnswerGoesWhenItsWordsAreEdited() = page(MemoryScreenState(recent = list(memory("m1")))) {
        type("note")
        press("btn_memory_search")
        assertEquals("note", searched.last())
        type("notes")
        assertEquals("", searched.last(), "the answer was to other words")
        press("btn_memory_search")
        press("btn_memory_clear_search")
        assertEquals("", searched.last())
        assertEquals("", text("input_memory_search"))
    }

    /** Nothing was drawn while a memory was asked for, and a memory that could not be read looked like a press without effect. */
    @Test
    fun aMemoryThatWasOpenedIsInOneStateAndCanBeClosedInEach() = page(MemoryScreenState(recent = list(memory("m1")), opened = MemoryRead.Asking)) {
        val rest = state
        var closes = 0
        fun shows(word: String, part: String) {
            assertEquals(word, text("state_memory_opened"))
            assertTrue(part in drawn, "$word; drawn: ${drawn.keys.sorted()}")
            assertFalse("item_memory_node_m1" in drawn, "in place of the lists")
            press("btn_memory_close_details")
            assertEquals(++closes, closed)
        }
        shows("loading", "state_memory_opened__loading")
        show(rest.copy(opened = broken)); shows("error", "state_memory_opened__error")
        show(rest.copy(opened = refused)); shows("refused", "state_memory_opened__refused")
        show(rest.copy(opened = unreadable)); shows("unknown", "state_memory_opened__unknown")
        show(rest.copy(opened = MemoryRead.No(ReadFailure.NotOnThisNode("HTTP 404", because = "memory.node_not_found"))))
        shows("not_on_this_node", "state_memory_opened__not_on_this_node")
        show(rest.copy(opened = MemoryRead.Got(memory("m1")))); shows("populated", "txt_memory_opened_id")
        assertEquals("Unknown", text("txt_memory_opened_created"), "the device did not say when it was made")
        assertEquals("2026-12-24 10:00:00", text("txt_memory_opened_changed"))
        assertEquals("content: words of m1", text("txt_memory_opened_attributes"))
    }

    @Test
    fun refreshSaysWhyItIsOffAndTheShellHoldsTheWayBack() = page(MemoryScreenState(stats = MemoryRead.Asking, recent = MemoryRead.Asking)) {
        var waited = 0
        while ("btn_memory_refresh__reason" !in drawn && waited++ < 200) { Thread.sleep(20); scene.frames(2) }
        assertEquals("Loading...", text("btn_memory_refresh__reason"))
        assertFalse(TestAutomation.triggerClick("btn_memory_refresh"))
        assertFalse("btn_memory_back" in drawn, "CSD-149 section 2.1, 1")
        show(MemoryScreenState(stats = broken, recent = list()))
        assertFalse("btn_memory_refresh__reason" in drawn)
        press("btn_memory_refresh")
    }

    /** A scope once picked could be changed for another but never let go of. */
    @Test
    fun aScopeCanBeLetGoOfAgain() = page(MemoryScreenState(filter = MemoryFilter(scope = "identity"))) {
        press("btn_memory_toggle_filters")
        press("chip_memory_scope_all")
        assertEquals(null, picked.single().scope)
    }
}
