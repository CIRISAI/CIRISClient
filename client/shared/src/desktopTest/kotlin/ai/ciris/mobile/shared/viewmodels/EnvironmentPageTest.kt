package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.viewmodels.PageWire.Companion.awaitThat
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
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

/** The environment page over a real socket (CSD-002): what it reads, what it sends, and what a write came to. */
@OptIn(ExperimentalCoroutinesApi::class)
class EnvironmentPageTest {
    private val made = mutableListOf<ViewModel>()

    @BeforeTest fun setUp() = Dispatchers.setMain(Dispatchers.Unconfined)
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private val list = "/v1/memory/query"
    private val store = "/v1/memory/store"
    private val surroundings = "/v1/system/adapters/context-enrichment"

    private fun node(id: String, attributes: String, type: String = "concept") =
        """{"id":"$id","type":"$type","scope":"environment","attributes":$attributes,"version":1,"updated_by":"system","updated_at":"2026-12-24T00:00:00Z"}"""
    private fun listing(vararg nodes: String) = 200 to """{"data":[${nodes.joinToString(",")}]}"""
    private val drill = node("item_1", """{"name":"Drill","category":"can_borrow"}""")
    private val tools = "/v1/system/adapters"
    private val noSources = 200 to """{"data":{"entries":{},"stats":{"entry_count":0,"hits":0,"misses":1,"hit_rate_pct":0.0,"startup_populated":true}}}"""
    private fun running(vararg types: Pair<String, Boolean>) = 200 to types.joinToString(",", """{"data":{"adapters":[""", """],"total_count":${types.size},"running_count":${types.count { it.second }}},$META}""") { (type, on) ->
        """{"adapter_id":"${type}_1","adapter_type":"$type","is_running":$on,"services_registered":[]}"""
    }

    /** The page's list and its surroundings answer as they should; [more] says what else a test needs. */
    private fun page(items: () -> Pair<Int, String> = { listing(drill) }, more: (PageWire.Ask) -> Pair<Int, String>? = { null }): (PageWire.Ask) -> Pair<Int, String> =
        { ask -> more(ask) ?: when (ask.path) { list -> items(); surroundings -> noSources; tools -> running("weather" to true); else -> 404 to "{}" } }

    private fun on(answer: (PageWire.Ask) -> Pair<Int, String>, agent: Boolean = true, block: suspend (PageWire, EnvironmentInfoViewModel) -> Unit) =
        PageWire(answer).use { wire ->
            runBlocking {
                val vm = EnvironmentInfoViewModel(CIRISApiClient(wire.url, "tok")).also { made += it }
                vm.setAgentAttached(agent)
                block(wire, vm)
            }
        }

    private suspend fun EnvironmentInfoViewModel.read() {
        startPolling()
        settled()
    }

    private suspend fun EnvironmentInfoViewModel.settled() = awaitThat("the page read") { !state.value.isLoading && !state.value.enrichmentReading && (!state.value.agentAttached || state.value.weatherOff != null || state.value.toolsUnread) }

    // ── What the person gave, and nothing else (CIRISClient#691) ──

    /** The app filled in "good", 1 and "have" for whatever the person had left out. */
    @Test
    fun anAddSendsOnlyWhatThePersonGave() = on(page { if (it.path == store) 200 to """{"data":{"status":"ok"}}""" else null }) { wire, vm ->
        fun sent(n: Int): JsonObject =
            Json.parseToJsonElement(wire.asked.filter { it.path == store }[n].body).jsonObject["node"]!!.jsonObject["attributes"]!!.jsonObject
        vm.read()
        vm.createItem("Drill", "can_borrow", null, null, null)
        awaitThat("the add was done") { !vm.state.value.isCreating && wire.count("POST", store) == 1 }
        assertEquals("""{"name":"Drill","category":"can_borrow"}""", sent(0).toString())
        vm.createItem("Nails", "need", 40, "new", "the long ones")
        awaitThat("the second add was done") { !vm.state.value.isCreating && wire.count("POST", store) == 2 }
        assertEquals("""{"name":"Nails","category":"need","quantity":40,"condition":"new","notes":"the long ones"}""", sent(1).toString())
    }

    /** Every node of the scope was a thing the circle "has", in good condition, one of it, under its id. */
    // csd-case: CSD-002 items.answer=listed
    @Test
    fun aNodeIsDrawnAsItWasSentAndOneWithoutACategoryIsNoItem() = on(page({
        listing(
            drill,
            node("item_2", """{"name":"Nails","category":"need","quantity":40,"condition":"new","notes":"the long ones"}"""),
            node("item_3", """{"category":"want","name":null,"condition":null,"notes":""}"""),
            node("user_identity:mail:someone@example.org", """{"user_id":"wa-1"}""", type = "identity"),
            node("item_4", """{"name":"Left over","category":"borrowed"}"""),
        )
    })) { _, vm ->
        vm.read()
        val items = assertNotNull(vm.state.value.items)
        assertEquals(listOf("item_1", "item_2", "item_3"), items.map { it.id })
        assertEquals(listOf(null, "new", null), items.map { it.condition })
        assertEquals(listOf(null, 40, null), items.map { it.quantity })
        assertEquals(listOf("Drill", "Nails", null), items.map { it.name })
        assertEquals(listOf(null, "the long ones", null), items.map { it.notes })
        assertEquals(mapOf<String?, Int>("can_borrow" to 1, "need" to 1, "want" to 1), vm.state.value.categoryCounts)
    }

    // ── The list ──

    /**
     * An answer holds 500 nodes at most, and not every node of the scope is an item: the page asked for 100 and said
     * "This device lists no items." of a device whose items had not fitted.
     */
    @Test
    fun anAnswerAsLongAsOneGetsMayNotHoldEveryItem() {
        var sent = 500
        on(page({ listing(*Array(sent) { node("user_identity:mail:$it", """{"user_id":"wa-$it"}""", type = "identity") }) })) { wire, vm ->
            vm.read()
            assertEquals("500", Json.parseToJsonElement(wire.asked.first { it.path == list }.body).jsonObject["limit"].toString())
            assertEquals(emptyList(), vm.state.value.items)
            assertTrue(vm.state.value.itemsCut)
            sent = 499
            vm.refresh()
            assertFalse(vm.state.value.itemsCut, "nothing is known of a list that is being read")
            vm.settled()
            assertEquals(emptyList(), vm.state.value.items)
            assertFalse(vm.state.value.itemsCut, "the whole scope came")
        }
    }

    // csd-case: CSD-002 items=failed
    @Test
    fun anAnswerWithoutAListIsAReadThatFailedAndNotAnEmptyList() = on(page({ 200 to """{"metadata":{}}""" })) { wire, vm ->
        vm.read()
        assertIs<ReadFailure.Failed>(vm.state.value.itemsFailure)
        assertNull(vm.state.value.items)
        assertNull(vm.state.value.categoryCounts)
        wire.answer = page({ listing() })
        vm.refresh()
        vm.settled()
        assertEquals(emptyList(), vm.state.value.items)
        assertNull(vm.state.value.itemsFailure)
    }

    // csd-case: CSD-002 items.answer=refused
    @Test
    fun theOwnersStopIsARefusalInItsOwnWords() =
        on(page({ 423 to """{"detail":{"kind":"stopped_by_owner","message":"Stopped","since":"2026-12-24T00:00:00Z"}}""" })) { _, vm ->
            vm.read()
            assertEquals("notice.stop.text", assertIs<ReadFailure.Refused>(vm.state.value.itemsFailure).textKey)
        }

    // csd-case: CSD-002 items.answer=declined
    @Test
    fun aSessionThatIsNotTheOwnersIsARefusalInItsOwnWords() =
        on(page({ 403 to """{"error":"federation peer sideband writes require the owner (SYSTEM_ADMIN) role"}""" }), agent = false) { _, vm ->
            vm.read()
            assertEquals("auth.not_the_owner", assertIs<ReadFailure.Refused>(vm.state.value.itemsFailure).textKey)
        }

    /** The list was asked once, for as long as the app ran. */
    // csd-case: CSD-002 items=ok
    @Test
    fun everyVisitAsksAgainAndStartsFromNothing() = on(page()) { wire, vm ->
        vm.read()
        vm.setCategory("need")
        vm.showAddDialog(true)
        assertEquals(1, wire.count("POST", list))
        val second = CountDownLatch(1)
        wire.answer = { PageWire.held(second); page({ listing() })(it) }
        vm.startPolling()
        assertNull(vm.state.value.items, "the last visit's rows")
        assertNull(vm.state.value.enrichment, "the last visit's sources")
        assertNull(vm.state.value.selectedCategory)
        assertFalse(vm.state.value.showAddDialog)
        assertTrue(vm.state.value.agentAttached)
        second.countDown()
        vm.settled()
        assertEquals(2, wire.count("POST", list))
        assertEquals(emptyList(), vm.state.value.items)
    }

    /** What was read before is not this answer: it goes when a refresh asks. */
    // csd-case: CSD-002 enrichment=ok
    // csd-case: CSD-002 enrichment.answer=listed
    @Test
    fun aRefreshDropsTheRowsAndTheSourcesItAsksAgain() {
        val sources = 200 to """{"data":{"entries":{"weather:weather:my_location":{"temperature":4}},"stats":{"entry_count":1}}}"""
        on(page { if (it.path == surroundings) sources else null }) { wire, vm ->
            vm.read()
            assertEquals(setOf("weather:weather:my_location"), vm.state.value.enrichment?.entries?.keys)
            val again = CountDownLatch(1)
            wire.answer = { PageWire.held(again); 500 to "{}" }
            vm.refresh()
            assertNull(vm.state.value.items)
            assertNull(vm.state.value.enrichment)
            assertTrue(vm.state.value.isLoading && vm.state.value.enrichmentReading)
            again.countDown()
            vm.settled()
            assertIs<ReadFailure.Failed>(vm.state.value.itemsFailure)
            assertIs<ReadFailure.Failed>(vm.state.value.enrichmentFailure)
        }
    }

    // ── What the AI assistant's adapters report ──

    /** Every opening of the page ran every tool of the AI assistant again, and each asked an outside service. */
    @Test
    fun openingShowsWhatIsHeldAndOnlyRefreshLooksAgain() = on(page()) { wire, vm ->
        fun asked() = wire.asked.filter { it.path == surroundings }.map { it.query }
        vm.read()
        assertEquals(listOf<String?>("refresh=false"), asked())
        vm.refresh()
        vm.settled()
        assertEquals(listOf<String?>("refresh=false", "refresh=true"), asked())
        vm.askNowAgain()
        vm.settled()
        assertEquals("refresh=true", asked().last(), "a new place was kept")
        assertEquals(2, wire.count("POST", list), "the list has nothing to do with it")
    }

    // csd-case: CSD-002 tools=ok
    // csd-case: CSD-002 tools=failed
    @Test
    fun whetherTheWeatherIsOffIsReadAndNotGuessed() {
        for ((answer, off) in listOf(running("weather" to true) to false, running("weather" to false) to true, running("api" to true) to true, (500 to "{}") to null)) {
            on(page { if (it.path == tools) answer else null }) { _, vm ->
                vm.read()
                assertEquals(off, vm.state.value.weatherOff, "$answer")
                assertEquals(off == null, vm.state.value.toolsUnread, "$answer")
            }
        }
        for ((answer, on) in listOf(running("navigation" to true) to true, running("navigation" to false) to false, running("weather" to true) to false, (500 to "{}") to false)) {
            on(page { if (it.path == tools) answer else null }) { _, vm ->
                vm.read()
                assertEquals(on, vm.state.value.directionsOn, "$answer")
            }
        }
        on(page(), agent = false) { wire, vm ->
            vm.read()
            assertEquals(0, wire.count("GET", tools), "a device without an AI assistant is not asked")
            assertNull(vm.state.value.weatherOff)
        }
    }

    /** The place stands under "Where you are"; a tool's words to the AI assistant are not what is around a person. */
    @Test
    fun onlyWhatHasSomethingToShowIsABox() {
        val held = mapOf(
            "weather:weather:my_location" to """{"temperature":4}""",
            "navigation:navigation:my_location" to """{"latitude":48.9,"longitude":2.3}""",
            "home_assistant:ma_play" to """{"_tool_highlight":true,"description":"Play music"}""",
            "home_assistant:ha_list_entities" to """{"entities":[]}""",
            "a:nothing" to "null", "a:empty" to "{}", "a:blank" to " ", "a:words" to "mild",
        )
        assertEquals(setOf("weather:weather:my_location", "home_assistant:ha_list_entities", "a:words"), sourcesToShow(held).keys)
    }

    // csd-case: CSD-002 enrichment=failed
    @Test
    fun surroundingsThatCouldNotBeReadAreNotSurroundingsWithNothingInThem() {
        for (answer in listOf(500 to """{"detail":"boom"}""", 200 to """{"data":{}}""", 200 to "{}")) {
            on(page { if (it.path == surroundings) answer else null }) { _, vm ->
                vm.read()
                assertIs<ReadFailure.Failed>(vm.state.value.enrichmentFailure, "$answer")
                assertNull(vm.state.value.enrichment)
                assertEquals(1, vm.state.value.items?.size, "the list is its own read")
            }
        }
    }

    // csd-case: CSD-002 enrichment.answer=refused
    @Test
    fun theOwnersStopIsSaidOfTheSurroundingsToo() =
        on(page { if (it.path == surroundings) 423 to """{"detail":{"kind":"stopped_by_owner"}}""" else null }) { _, vm ->
            vm.read()
            assertEquals("notice.stop.text", assertIs<ReadFailure.Refused>(vm.state.value.enrichmentFailure).textKey)
        }

    // ── Remove ──

    // csd-case: CSD-002 remove=done
    @Test
    fun aRemoveIsSentOnceAndTheRowGoesBecauseTheListNoLongerHasIt() {
        val gone = CountDownLatch(1)
        val odd = "item_a/b?c#d"
        on(page({ listing(node(odd, """{"name":"Drill","category":"have"}""")) }) { if (it.method == "DELETE") { PageWire.held(gone); 200 to """{"data":{"status":"ok"}}""" } else null }) { wire, vm ->
            vm.read()
            vm.deleteItem(odd)
            vm.deleteItem(odd)
            awaitThat("the remove is out") { wire.asked.any { it.method == "DELETE" } }
            assertEquals(1, vm.state.value.items?.size, "the row stays until the device no longer lists it")
            assertEquals(setOf(odd), vm.state.value.removing)
            wire.answer = page({ listing() })
            gone.countDown()
            awaitThat("the list was read again") { vm.state.value.items?.isEmpty() == true }
            val sent = wire.asked.filter { it.method == "DELETE" }
            assertEquals(listOf("/v1/memory/item_a%2Fb%3Fc%23d"), sent.map { it.path }, "one remove, of that item and no other")
            assertEquals("scope=environment", sent.single().query)
            assertNull(vm.state.value.removeOutcome)
            assertEquals(emptySet(), vm.state.value.removing)
        }
    }

    // csd-case: CSD-002 remove=refused
    // csd-case: CSD-002 remove=failed
    // csd-case: CSD-002 remove_result=declined
    // csd-case: CSD-002 remove_result=unknown
    @Test
    fun aRemoveThatWasNotDoneSaysWhichAndTheListIsReadAgain() {
        for ((answer, said) in listOf(
            (200 to """{"data":{"status":"denied","reason":"boom"}}""") to EnvironmentWrite.Declined(null),
            (403 to """{"detail":"Insufficient permissions. Requires ADMIN role or higher."}""") to EnvironmentWrite.Declined("auth.not_the_owner"),
            (423 to """{"detail":{"kind":"stopped_by_owner"}}""") to EnvironmentWrite.Declined("notice.stop.text"),
            (500 to """{"detail":"boom"}""") to EnvironmentWrite.Unknown,
            (200 to "{}") to EnvironmentWrite.Unknown,
        )) {
            on(page { if (it.method == "DELETE") answer else null }) { wire, vm ->
                vm.read()
                vm.deleteItem("item_1")
                awaitThat("the remove was answered") { vm.state.value.removeOutcome != null }
                assertEquals(said, vm.state.value.removeOutcome, "$answer")
                awaitThat("$answer: the list was read again") { wire.count("POST", list) == 2 && !vm.state.value.isLoading }
                assertEquals(listOf("item_1"), vm.state.value.items?.map { it.id }, "$answer: the row it still holds")
                vm.removeAsked()
                assertNull(vm.state.value.removeOutcome, "the earlier line goes when the next remove starts")
            }
        }
    }

    // ── Add ──

    // csd-case: CSD-002 add=refused
    // csd-case: CSD-002 add=failed
    // csd-case: CSD-002 add_result=declined
    // csd-case: CSD-002 add_result=unknown
    @Test
    fun anAddThatWasNotDoneKeepsTheFormAndSaysWhich() {
        for ((answer, said, reads) in listOf(
            Triple(200 to """{"data":{"status":"denied"}}""", EnvironmentWrite.Declined(null), 1),
            Triple(403 to """{"detail":"Insufficient permissions."}""", EnvironmentWrite.Declined("auth.not_the_owner"), 1),
            Triple(500 to """{"detail":"boom"}""", EnvironmentWrite.Unknown, 2),
        )) {
            on(page { if (it.path == store) answer else null }) { wire, vm ->
                vm.read()
                vm.showAddDialog(true)
                vm.createItem("Drill", "have", null, null, null)
                awaitThat("the add was answered") { vm.state.value.addOutcome != null }
                assertEquals(said, vm.state.value.addOutcome, "$answer")
                assertTrue(vm.state.value.showAddDialog, "what was typed is still there")
                awaitThat("$answer: the list was read $reads times") { wire.count("POST", list) == reads && !vm.state.value.isLoading }
                delay(200)
                assertEquals(reads, wire.count("POST", list), "$answer: read again only when nobody knows")
                assertEquals(1, wire.count("POST", store), "$answer: not sent again by itself")
                assertEquals(1, vm.state.value.items?.size, "$answer: no row the device does not list")
                vm.showAddDialog(false)
                assertNull(vm.state.value.addOutcome)
            }
        }
    }

    // csd-case: CSD-002 add=done
    @Test
    fun anAddThatWasDoneClosesTheFormAndTheListIsReadAgain() = on(page { if (it.path == store) 200 to """{"data":{"status":"ok"}}""" else null }) { wire, vm ->
        vm.read()
        vm.showAddDialog(true)
        wire.answer = page({ listing(drill, node("item_9", """{"name":"Saw","category":"have"}""")) }) { if (it.path == store) 200 to """{"data":{"status":"ok"}}""" else null }
        vm.createItem("Saw", "have", null, null, null)
        awaitThat("the new list") { vm.state.value.items?.size == 2 }
        assertFalse(vm.state.value.showAddDialog)
        assertEquals(1, wire.count("POST", store))
        assertEquals("item_9", vm.state.value.items?.last()?.id, "the row the device lists, under the device's id")
    }

    private companion object {
        const val META = """"metadata":{"timestamp":"2026-12-28T08:00:00Z","request_id":"r","duration_ms":1}"""
    }
}
