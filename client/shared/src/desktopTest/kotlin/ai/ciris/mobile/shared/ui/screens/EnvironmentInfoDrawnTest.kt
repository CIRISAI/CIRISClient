package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.ContextEnrichmentResponse
import ai.ciris.mobile.shared.api.ENVIRONMENT_CATEGORIES
import ai.ciris.mobile.shared.api.EnvironmentGraphNodeData
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.Text
import ai.ciris.mobile.shared.ui.primitives.WordScene
import ai.ciris.mobile.shared.viewmodels.EnvironmentInfoScreenState
import ai.ciris.mobile.shared.viewmodels.EnvironmentWrite
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the environment page draws and what its controls do (CSD-002), with the real English words. */
class EnvironmentInfoDrawnTest {

    @BeforeTest fun setUp() = FirstRunKit.arm()
    @AfterTest fun tearDown() = FirstRunKit.disarm()

    private fun item(id: String, vararg attributes: Pair<String, Any>) =
        EnvironmentGraphNodeData(id = id, type = "concept", attributes = mapOf(*attributes), createdAt = null)
    private val drill = item("item_1", "name" to "Drill", "category" to "can_borrow")
    private val nails = item("item_2", "name" to "Nails", "category" to "need", "quantity" to 40, "condition" to "new", "notes" to "the long ones")

    private val drawn get() = FirstRunKit.registered.toMap()
    private fun text(tag: String) = FirstRunKit.registered[tag]?.text

    /** The page, up while [steps] looks at it, presses and changes what it is given. */
    private inner class Page(first: EnvironmentInfoScreenState) {
        var state by mutableStateOf(first)
        val added = mutableListOf<List<Any?>>()
        val removed = mutableListOf<String>()
        var asked = 0
        var toolsOpened = 0
        val links = mutableListOf<String>()
        lateinit var scene: FirstRunKit.Scene

        fun press(tag: String) {
            assertTrue(TestAutomation.triggerClick(tag), "$tag is not there to press; drawn: ${drawn.keys.sorted()}")
            scene.frames(20)
        }
        fun type(tag: String, words: String) {
            TestAutomation.requestTextInput(tag, words, clearFirst = true)
            scene.frames(10)
        }
        fun show(next: EnvironmentInfoScreenState) { state = next; scene.frames(10) }
    }

    private fun page(first: EnvironmentInfoScreenState, steps: Page.() -> Unit) {
        FirstRunKit.registered.clear()
        val page = Page(first)
        FirstRunKit.Scene(900, 2400, 1f) {
            FirstRunKit.Themed {
                EnvironmentInfoScreen(
                    state = page.state, onRefresh = {}, onNavigateBack = {}, onCategorySelected = {}, onAddItem = {},
                    onCreateItem = { name, category, quantity, condition, notes -> page.added += listOf(name, category, quantity, condition, notes) },
                    onDeleteItem = { page.removed += it }, onDismissAddDialog = {}, onRemoveAsked = { page.asked++ },
                    onOpenTools = { page.toolsOpened++ }, onOpenLink = { page.links += it }, where = { Text("place", Modifier.testable("the_place")) },
                )
            }
        }.use {
            page.scene = it
            it.frames(20)
            page.steps()
        }
    }

    // ── The list ──

    @Test
    fun theListIsInOneStateAndNoNumberIsDrawnBeforeItWasRead() = page(EnvironmentInfoScreenState()) {
        val block = "state_environment_graph_list"
        fun numbers() = setOf(text("stat_environment_graph_listed"), text("stat_environment_graph_count.need"), text("stat_environment_graph_count.can_borrow"))
        assertEquals("idle", text(block))
        assertEquals(setOf<String?>("—"), numbers())
        assertFalse("${block}__empty" in drawn, "nothing was asked yet")

        show(EnvironmentInfoScreenState(isLoading = true))
        assertEquals("loading", text(block))
        assertTrue("${block}__loading" in drawn)
        assertEquals(setOf<String?>("—"), numbers())

        show(EnvironmentInfoScreenState(itemsFailure = ReadFailure.Failed("HTTP 500")))
        assertEquals("error", text(block))
        assertTrue("environment_items_error" in drawn)
        assertEquals(setOf<String?>("—"), numbers())

        show(EnvironmentInfoScreenState(itemsFailure = ReadFailure.Refused("auth.not_the_owner")))
        assertEquals("refused", text(block))
        assertTrue("${block}__refused" in drawn && "environment_items_error" !in drawn)

        show(EnvironmentInfoScreenState(items = emptyList()))
        assertEquals("empty", text(block))
        assertTrue("${block}__empty" in drawn)
        assertEquals(setOf<String?>("0"), numbers())

        show(EnvironmentInfoScreenState(items = listOf(drill, nails)))
        assertEquals("populated", text(block))
        assertEquals("2", text("stat_environment_graph_listed"))
        assertEquals("1", text("stat_environment_graph_count.need"))
        assertEquals("0", text("stat_environment_graph_count.want"))
        assertEquals("Drill", text("row_environment_graph_item.item_1"))
    }

    /** "Good", "x1" and a switch that shared with nobody were drawn for what the device had not sent (CIRISClient#691). */
    @Test
    fun whatTheDeviceDidNotSendIsDrawnAsNotSent() =
        page(EnvironmentInfoScreenState(items = listOf(drill, nails, item("item_3", "category" to "want")))) {
            assertEquals("Condition: Unknown", text("txt_environment_graph_item_condition.item_1"))
            assertEquals("New", text("txt_environment_graph_item_condition.item_2"))
            assertNull(text("txt_environment_graph_item_quantity.item_1"))
            assertEquals("x40", text("txt_environment_graph_item_quantity.item_2"))
            assertFalse("txt_environment_graph_item_notes.item_1" in drawn)
            assertEquals("the long ones", text("txt_environment_graph_item_notes.item_2"))
            assertEquals("Item Name: Unknown", text("row_environment_graph_item.item_3"), "never the id")
        }

    /** The rows and the counts were short of what did not fit into the answer, and "This device lists no items." stood for none that fitted. */
    @Test
    fun aListThatMayNotBeAllSaysSoInPlaceOfNone() = page(EnvironmentInfoScreenState(items = listOf(drill), itemsCut = true)) {
        val said = "This list may not be complete. This device may hold more items."
        assertEquals(said, text("txt_environment_graph_cut"))
        show(state.copy(selectedCategory = "need"))
        assertEquals(said, text("txt_environment_graph_cut"), "a category without a row")
        show(state.copy(items = emptyList(), selectedCategory = null))
        assertEquals("empty", text("state_environment_graph_list"))
        assertEquals(said, text("txt_environment_graph_cut"))
        assertEquals(said, text("state_environment_graph_list__empty"), "and not that there are none")
        show(state.copy(itemsCut = false))
        assertEquals("This device lists no items.", text("state_environment_graph_list__empty"))
        assertFalse("txt_environment_graph_cut" in drawn)
    }

    /** "Good" and "fair" were one word in Japanese, "want" and "need" one in Thai: two choices nobody could tell apart. */
    @Test
    fun everyChoiceOfTheFormHasAWordOfItsOwnInEveryLanguage() {
        val bundles = File("src/desktopMain/resources/localization").listFiles { file -> file.extension == "json" && file.name != "manifest.json" }.orEmpty()
        assertEquals(29, bundles.size)
        for (bundle in bundles) {
            val words = Json.parseToJsonElement(bundle.readText()).jsonObject.getValue("mobile").jsonObject
            for (choices in listOf(ENVIRONMENT_CATEGORIES.map { "env_cat_$it" }, listOf("new", "good", "fair", "poor", "broken").map { "env_cond_$it" })) {
                val drawn = choices.map { words.getValue(it).jsonPrimitive.content }
                assertEquals(drawn.distinct(), drawn, bundle.name)
            }
        }
    }

    // ── What the adapters report ──

    @Test
    fun theSurroundingsSayTheirStateWhereAnAssistantIsAttachedAndNothingWhereNoneIs() = page(EnvironmentInfoScreenState(items = listOf(drill))) {
        val block = "state_environment_graph_enrichment"
        assertTrue(drawn.keys.none { it.startsWith(block) })
        assertEquals("The weather and your home's devices need an AI assistant. This device has none.", text("txt_environment_graph_now_needs_assistant"))

        show(EnvironmentInfoScreenState(agentAttached = true, enrichmentReading = true))
        assertEquals("loading", text(block))
        assertTrue("${block}__loading" in drawn)

        show(EnvironmentInfoScreenState(agentAttached = true, enrichmentFailure = ReadFailure.Failed("HTTP 500")))
        assertEquals("error", text(block))
        assertTrue("environment_enrichment_error" in drawn)

        show(EnvironmentInfoScreenState(agentAttached = true, enrichmentFailure = ReadFailure.Refused("notice.stop.text")))
        assertEquals("refused", text(block))
        assertTrue("${block}__refused" in drawn)

        show(EnvironmentInfoScreenState(agentAttached = true, enrichment = ContextEnrichmentResponse(emptyMap())))
        assertEquals("empty", text(block))
        assertEquals("Nothing to show right now. Refresh looks again.", text("${block}__empty"))
        assertTrue(drawn.keys.none { "_cache_" in it }, "what the AI assistant's memory did is not what is around a person")

        val key = "home_assistant:ha_list_entities"
        val report = """{"count":70,"truncated":true,"entities":[{"entity_id":"light.hall","friendly_name":"Hall","state":"on","domain":"light"}]}"""
        show(EnvironmentInfoScreenState(agentAttached = true, enrichment = ContextEnrichmentResponse(mapOf(key to report))))
        assertEquals("populated", text(block))
        assertEquals("Home Assistant (1/70)", text("row_environment_graph_source.$key"))
        assertEquals("light", text("txt_environment_graph_source_report.$key"))
    }

    /** A weather that is off and one with nothing to say looked alike. */
    @Test
    fun aWeatherThatIsOffIsOneLineWithTheWayToTurnItOn() = page(EnvironmentInfoScreenState(agentAttached = true, enrichment = ContextEnrichmentResponse(emptyMap()))) {
        val tags = listOf("txt_environment_graph_weather_off", "txt_environment_graph_tools_unread", "txt_environment_graph_now_needs_assistant")
        assertTrue(tags.none { it in drawn }, "nothing is known of it yet")
        show(state.copy(weatherOff = false))
        assertTrue(tags.none { it in drawn })
        show(state.copy(weatherOff = true))
        assertEquals("The weather is off.", text("txt_environment_graph_weather_off"))
        press("btn_environment_graph_open_tools")
        assertEquals(1, toolsOpened)
        show(state.copy(weatherOff = null, toolsUnread = true))
        assertEquals("Couldn't read whether the weather is on.", text("txt_environment_graph_tools_unread"))
        assertFalse("txt_environment_graph_weather_off" in drawn)
    }

    /** Two conditions of the volunteers who run the map and the timetables: a link to each, where directions are shown. */
    @Test
    fun directionsThatAreOnNameTheirTwoServicesWithALinkEach() = page(EnvironmentInfoScreenState(agentAttached = true, enrichment = ContextEnrichmentResponse(emptyMap()))) {
        val tags = listOf("txt_environment_graph_directions", "btn_environment_graph_fix_map", "btn_environment_graph_transit_from")
        assertTrue(tags.none { it in drawn }, "directions are off, or not read")
        show(state.copy(directionsOn = true))
        assertTrue(tags.all { it in drawn }, "${drawn.keys}")
        press(tags[1])
        press(tags[2])
        assertEquals(listOf("https://www.openstreetmap.org/fixthemap", "https://transitous.org/sources"), links)
    }

    /** Where you are, Now, Here: the order the page answers in (CSD-002). */
    @Test
    fun thePageIsThreeSectionsInTheirOrder() = page(EnvironmentInfoScreenState(agentAttached = true, items = listOf(drill), enrichment = ContextEnrichmentResponse(mapOf("weather:weather:my_location" to "mild")))) {
        val order = listOf("the_place", "card_environment_graph_now", "enrichment_weather:weather:my_location", "card_environment_graph_here", "row_environment_graph_item.item_1")
        val tops = order.map { drawn.getValue(it).y }
        assertEquals(tops.sorted(), tops, "$order")
        assertEquals(listOf("Now", "Here"), listOf(text("card_environment_graph_now"), text("card_environment_graph_here")))
    }

    /** The signs of these rows were not drawn before, and a long name took the row: the arrow at its end had no width. */
    @Test
    fun aLongNameLeavesTheSignsOfItsRowTheirRoomOnAPhone() {
        val source = "house:everything_that_is_switched_on_in_the_garden_house"
        val group = "water_heater_and_everything_that_belongs_to_it"
        val report = """{"entities":[{"entity_id":"$group.hall","friendly_name":"Hall","state":"on","domain":"$group"}]}"""
        val state = EnvironmentInfoScreenState(agentAttached = true, enrichment = ContextEnrichmentResponse(mapOf(source to report)))
        for (size in listOf(1f, 1.6f, 2f)) WordScene(360, 2400) {
            FirstRunKit.Themed {
                CompositionLocalProvider(LocalDensity provides Density(1f, size)) {
                    EnvironmentInfoScreen(
                        state = state, onRefresh = {}, onNavigateBack = {}, onCategorySelected = {}, onAddItem = {},
                        onCreateItem = { _, _, _, _, _ -> }, onDeleteItem = {}, onDismissAddDialog = {}, onRemoveAsked = {},
                    )
                }
            }
        }.use { page ->
            page.frames()
            for ((row, sign) in listOf("enrichment_$source" to 24, "group_$group" to 18)) {
                val (x, _, w) = drawn.getValue(row)
                val said = page.laid(row)
                assertTrue(said.all { it.place.left >= x + sign - 4 && it.place.right <= x + w - sign }, "$row, text at $size: $said in $x to ${x + w}")
                assertTrue(said.all { it.broken().isEmpty() && !it.cut }, "$row, text at $size: $said")
            }
            assertEquals(1, page.laid("group_$group").last().text.lineCount, "how many there are, in one piece")
        }
    }

    // ── Refresh, add and remove ──

    @Test
    fun refreshSaysWhyItIsOffWhileAReadIsOut() = page(EnvironmentInfoScreenState(isLoading = true)) {
        // It comes after a moment of real time: an answer that is quick must not make the bar flicker.
        var waited = 0
        while ("btn_environment_refresh__reason" !in drawn && waited++ < 200) { Thread.sleep(20); scene.frames(2) }
        assertEquals("Loading...", text("btn_environment_refresh__reason"))
        assertFalse(TestAutomation.triggerClick("btn_environment_refresh"))
        show(EnvironmentInfoScreenState(items = emptyList()))
        assertFalse("btn_environment_refresh__reason" in drawn)
        press("btn_environment_refresh")
    }

    @Test
    fun aRemoveGoesOnlyFromItsSheetWhichNamesTheItemAndSaysThereIsNoWayBack() =
        page(EnvironmentInfoScreenState(agentAttached = true, items = listOf(drill, nails), removeOutcome = EnvironmentWrite.Unknown)) {
            assertEquals("No answer: it isn't known whether this was done.", text("txt_environment_graph_remove_unknown"))
            press("btn_delete_item_item_2")
            assertEquals(1, asked, "the earlier line goes when the next remove starts")
            assertEquals(emptyList<String>(), removed)
            assertTrue("sheet_environment_graph_remove_item" in drawn, "${drawn.keys}")
            assertTrue(text("environment_graph_remove_item_fact_1").orEmpty().contains("Nails"), text("environment_graph_remove_item_fact_1"))
            assertEquals("It can't be undone.", text("environment_graph_remove_item_note"))
            press("btn_environment_graph_remove_item_cancel")
            assertFalse("sheet_environment_graph_remove_item" in drawn)
            assertEquals(emptyList<String>(), removed)
            press("btn_delete_item_item_2")
            press("btn_environment_graph_remove_item_confirm")
            assertEquals(listOf("item_2"), removed)
            assertFalse("sheet_environment_graph_remove_item" in drawn)

            show(state.copy(removing = setOf("item_2"), removeOutcome = EnvironmentWrite.Declined("notice.stop.text")))
            assertFalse("btn_delete_item_item_2" in drawn, "one remove of a row at a time")
            assertTrue("btn_delete_item_item_1" in drawn)
            assertTrue(text("txt_environment_graph_remove_declined").orEmpty().startsWith("The change was refused. "), text("txt_environment_graph_remove_declined"))
        }

    /** The form began at "Have", "Good" and 1, and sent them unseen. */
    @Test
    fun theFormPicksNothingForThePersonAndSaysWhyAddIsOff() =
        page(EnvironmentInfoScreenState(agentAttached = true, items = emptyList(), showAddDialog = true)) {
            assertEquals("none", text("opt_environment_graph_category"))
            assertEquals("none", text("opt_environment_graph_condition"))
            assertEquals("", text("input_environment_graph_quantity").orEmpty())
            val reason = "Name the item and pick its category first."
            assertEquals(reason, text("btn_environment_graph_add_submit__reason"))
            assertFalse(TestAutomation.triggerClick("btn_environment_graph_add_submit"))
            type("input_environment_graph_name", "Drill")
            assertEquals(reason, text("btn_environment_graph_add_submit__reason"), "no category yet")
            press("opt_environment_graph_category")
            press("opt_environment_graph_category.can_borrow")
            assertEquals("can_borrow", text("opt_environment_graph_category"))
            assertFalse("btn_environment_graph_add_submit__reason" in drawn)
            press("btn_environment_graph_add_submit")
            assertEquals(listOf<List<Any?>>(listOf("Drill", "can_borrow", null, null, null)), added)

            type("input_environment_graph_quantity", "3 pieces")
            assertEquals("3", text("input_environment_graph_quantity"))
            press("opt_environment_graph_condition")
            press("opt_environment_graph_condition.fair")
            press("btn_environment_graph_add_submit")
            assertEquals(listOf<Any?>("Drill", "can_borrow", 3, "fair", null), added.last())
            press("opt_environment_graph_condition")
            press("opt_environment_graph_condition.none")
            assertEquals("none", text("opt_environment_graph_condition"), "a condition can be taken back")

            show(state.copy(isCreating = true))
            assertFalse(TestAutomation.triggerClick("btn_environment_graph_add_submit"), "an add is out")
            show(state.copy(isCreating = false, addOutcome = EnvironmentWrite.Declined(null)))
            assertEquals("The change was refused.", text("txt_environment_graph_add_declined"))
            show(state.copy(addOutcome = EnvironmentWrite.Unknown))
            assertEquals("No answer: it isn't known whether this was done.", text("txt_environment_graph_add_unknown"), "the list is behind the form, and not read yet")
            assertFalse("txt_environment_graph_add_declined" in drawn)
        }

    // ── A source's report in words ──

    private fun read(report: String) = parseEnrichmentData(report, "Yes", "No")

    @Test
    fun aReportIsDrawnInWordsAndNeverAsTheJsonItCameIn() {
        val weather = read("""{"location":{"city":"Bern","state":null},"temperature":4.5,"raining":false,"_cached":true,"alerts":["wind","ice"]}""")
        assertEquals(
            listOf("Location · City" to "Bern", "Temperature" to "4.5", "Raining" to "No", "Alerts" to "wind, ice"),
            (weather as ParsedEnrichmentData.KeyValueData).pairs,
        )
        assertNull(weather.listed)
        assertEquals(ParsedEnrichmentData.Words("nothing to say"), read("nothing to say"))

        val players = read("""{"success":true,"players":[{"entity_id":"media_player.mass_hall","name":"Hall","state":"playing",
            "attributes":{"volume_level":0.35,"media_title":"Blue","supported_features":4127295}},"a word"]}""") as ParsedEnrichmentData.ItemList
        assertEquals("2", players.listed)
        assertEquals(listOf("Hall", "a word"), players.items.map { it.name })
        assertEquals(listOf("Volume level" to "35%", "Media title" to "Blue"), players.items.first().extraFields)

        val none = read("""{"count":0,"entities":[]}""") as ParsedEnrichmentData.ItemList
        assertEquals("0", none.listed)
        assertEquals("size: 2", (read("""[{"size":2}]""") as ParsedEnrichmentData.ItemList).items.single().name.lowercase())
    }
}
