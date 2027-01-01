package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ScriptedAssistant
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.AroundYouViewModel
import ai.ciris.mobile.shared.viewmodels.EnvironmentInfoViewModel
import ai.ciris.mobile.shared.viewmodels.LocalCommunityIntent
import ai.ciris.mobile.shared.viewmodels.LocalCommunityIntentStore
import ai.ciris.mobile.shared.viewmodels.PlaceHereStore
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.prefs.Preferences
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * **Around you, the one place where the location is managed** (CSD-002, CIRISClient#757): the real page with its two view
 * models and the real client, against an AI assistant that answers by a script, and on a device that has none.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AroundYouPageTest {
    private val prefs = Preferences.userRoot().node("ai/ciris/test-around-you-${UUID.randomUUID()}")
    private val home = File(System.getProperty("java.io.tmpdir"), "ciris-around-you-${UUID.randomUUID()}")
    private val made = mutableListOf<ViewModel>()
    private val agent = ScriptedAssistant()

    @BeforeTest fun arm() { Dispatchers.setMain(Dispatchers.Unconfined); home.mkdirs(); FirstRunKit.arm(); healthy() }
    @AfterTest fun disarm() {
        FirstRunKit.disarm(); stopViewModels(made); Dispatchers.resetMain(); agent.close()
        runCatching { prefs.removeNode(); prefs.flush() }
        home.deleteRecursively()
    }

    private val place = "GET /v1/setup/location"
    private val setPlace = "POST /v1/setup/location"
    private val search = "GET /v1/setup/location-search"
    private val now = "GET /v1/system/adapters/context-enrichment"

    private val field = "input_environment_graph_search"
    private val state = "state_environment_graph_place_state"
    private val found = "state_environment_graph_places_state"
    private val held = "txt_environment_graph_place"
    private val parisRow = "btn_environment_graph_pick_place.48.85341_2.3488"

    private val paris = """{"city":"Paris","region":"Île-de-France","country":"France","country_code":"FR","latitude":48.85341,"longitude":2.3488,
        "population":2138551,"timezone":"Europe/Paris","display_name":"Paris, Île-de-France, France"}"""
    private fun holds(name: String) =
        """{"configured":true,"city":"$name","region":null,"country":"France","latitude":48.85341,"longitude":2.3488,"timezone":"Europe/Paris","display_name":"$name, France"}"""
    private val noPlace = """{"configured":false,"city":null,"region":null,"country":null,"latitude":null,"longitude":null,"timezone":null,"display_name":null}"""
    private fun cities(vararg rows: String) = """{"results":[${rows.joinToString()}],"query":"par","count":${rows.size}}"""

    private fun healthy() {
        agent.answer(place, holds("Lyon"))
        agent.answer(search, cities(paris))
        agent.answer(setPlace, """{"success":true,"message":"Location updated successfully","location_display":"Paris, Île-de-France, France"}""")
        agent.answer(now, """{"data":{"entries":{"weather:weather:my_location":{"temperature":4}},"stats":{"entry_count":1}}}""")
        agent.answer("POST /v1/memory/query", """{"data":[]}""")
    }

    private inner class Page(val scene: FirstRunKit.Scene) {
        fun until(what: String, holds: () -> Boolean) {
            val end = System.currentTimeMillis() + 15_000
            while (!holds()) {
                assertTrue(System.currentTimeMillis() < end, "$what did not come: ${FirstRunKit.registered.mapValues { it.value.text }}\nasked: ${agent.asked}")
                scene.frames(2)
                Thread.sleep(8)
            }
            scene.frames(3)
        }
        fun untilText(tag: String, text: String) = until("$tag = $text") { this[tag] == text }
        operator fun get(tag: String): String? = FirstRunKit.registered[tag]?.text
        operator fun contains(tag: String) = tag in FirstRunKit.registered
        fun press(tag: String) {
            until(tag) { tag in this }
            assertTrue(TestAutomation.triggerClick(tag), "$tag can't be pressed")
            scene.frames(4)
        }
        fun type(text: String) {
            until(field) { field in this }
            TestAutomation.requestTextInput(field, text, clearFirst = true)
            scene.frames(10)
        }
    }

    private val api by lazy { CIRISApiClient(agent.url, "tok") }
    private val storage by lazy { SecureStorage(home, home) { prefs } }
    private val around by lazy { AroundYouViewModel(api, storage).also { made += it } }
    private val items by lazy { EnvironmentInfoViewModel(api).also { made += it } }

    private fun visit(hasAgent: Boolean = true, check: Page.() -> Unit) {
        FirstRunKit.registered.clear()
        FirstRunKit.Scene(520, 3000, 1f) {
            FirstRunKit.Themed { AroundYouPage(around, items, hasAgent, onNavigateBack = {}, onOpenTools = {}) }
        }.use { Page(it).check() }
    }

    private fun kept() = runBlocking { PlaceHereStore.stored(storage).load() }

    // ── With an AI assistant ──

    // csd-case: CSD-002 place=ok
    // csd-case: CSD-002 places=ok
    // csd-case: CSD-002 set_place=done
    // csd-case: CSD-002 place_result=moved
    @Test
    fun thePlaceIsChangedByPickingACityAndIsReadAgain() = visit {
        untilText(held, "Lyon, France")
        assertFalse(field in this, "the question is there once it is asked for")
        assertFalse("btn_environment_graph_remove_place" in this, "no route takes it away (CIRISAgent#1525)")
        press("btn_environment_graph_change_place")
        val out = CountDownLatch(1)
        agent.answer(search, cities(paris), held = out)
        type("Par")
        untilText(found, "loading")
        out.countDown()
        until("the city found") { parisRow in this }
        assertEquals(emptyList(), agent.writes().filter { it == setPlace }, "what is typed counts for nothing")
        val looked = agent.asked.count { it.what == now }

        // Its yes is no reading: what it holds is what it answers when it is asked.
        agent.answer(place, holds("Paris"))
        press(parisRow)
        untilText(held, "Paris, France")
        untilText("txt_environment_graph_place_moved", "Saved. The weather can take a few minutes to follow.")
        assertEquals(1, agent.writes().count { it == setPlace })
        assertTrue("\"Paris\"" in agent.bodies(setPlace).single())
        until("what is around the new place") { agent.asked.count { it.what == now } == looked + 1 }
        for (tag in listOf(field, found, parisRow)) assertFalse(tag in this, "$tag after the pick")
    }

    @Test
    fun cancelLeavesThePlaceAsItIs() = visit {
        press("btn_environment_graph_change_place")
        type("Par")
        until("the city found") { parisRow in this }
        press("btn_environment_graph_keep_as_is")
        until("no question") { field !in this }
        assertEquals("Lyon, France", this[held])
        press("btn_environment_graph_change_place")
        until("the question") { field in this }
        assertEquals("", this[field].orEmpty(), "what was typed is gone")
        assertEquals(0, agent.writes().count { it == setPlace })
    }

    // csd-case: CSD-002 place=failed
    @Test
    fun aPlaceThatWasNotAnsweredIsNotAPlaceNeverSet() {
        agent.answer(place, """{"detail":"AI service unavailable."}""", status = 503)
        visit {
            untilText(state, "error")
            assertTrue("Couldn't read where you are." in this["${state}__error"].orEmpty())
            assertFalse(field in this, "it may hold one")
            agent.answer(place, noPlace)
            press("btn_environment_graph_place_retry")
            untilText(state, "empty")
            assertTrue(field in this, "with none held the question is there at once")
            assertFalse("btn_environment_graph_change_place" in this)
        }
    }

    // csd-case: CSD-002 places=failed
    @Test
    fun aSearchThatFailedAndOneThatFoundNothingAreTwoThingsToSee() {
        agent.answer(place, noPlace)
        visit {
            agent.answer(search, cities())
            type("zzzz")
            untilText(found, "empty")
            assertEquals("No city matches what you typed.", this["${found}__empty"])
            agent.answer(search, """{"detail":"boom"}""", status = 500)
            type("zzz")
            untilText(found, "error")
            assertTrue("The search didn't work." in this["${found}__error"].orEmpty(), "${this["${found}__error"]}")
        }
    }

    // csd-case: CSD-002 set_place=refused
    // csd-case: CSD-002 place_result=not_saved
    // csd-case: CSD-002 set_place=failed
    // csd-case: CSD-002 place_result=unknown
    @Test
    fun aPickThatWasNotSavedIsSaidAndNoAnswerIsNotANo() = visit {
        for ((status, body, line) in listOf(
            Triple(200, """{"success":false,"message":"Failed to update location","location_display":""}""", "txt_environment_graph_place_not_saved" to "The AI assistant didn't save Paris, Île-de-France, France."),
            Triple(500, """{"detail":"Internal Server Error"}""", "txt_environment_graph_place_unknown" to "No answer came back, so it isn't known whether Paris, Île-de-France, France was saved."),
        )) {
            agent.answer(setPlace, body, status = status)
            press("btn_environment_graph_change_place")
            assertTrue(listOf("not_saved", "unknown").none { "txt_environment_graph_place_$it" in this }, "the last pick's line goes with the next")
            type("Par")
            press(parisRow)
            untilText(line.first, line.second)
            untilText(held, "Lyon, France")
            assertFalse("txt_environment_graph_place_moved" in this)
        }
    }

    // ── Without one ──

    // csd-case: CSD-002 place_kept=ok
    @Test
    fun withNoAssistantThePersonsOwnWordsAreKeptHereAndTakenAwayAgain() = visit(hasAgent = false) {
        until("the question") { field in this }
        assertTrue("btn_environment_graph_save_place__reason" in this)
        assertFalse(TestAutomation.triggerClick("btn_environment_graph_save_place"), "nothing is typed")
        type("Bern")
        assertEquals("", kept(), "not before Save")
        press("btn_environment_graph_save_place")
        untilText(held, "Bern")
        assertEquals("Bern", kept())
        assertFalse(field in this)
        assertTrue("txt_environment_graph_now_needs_assistant" in this)

        press("btn_environment_graph_remove_place")
        until("the question again") { field in this }
        assertFalse(held in this)
        assertEquals("", kept())
        assertEquals(listOf("POST /v1/memory/query"), agent.asked.map { it.what }.distinct(), "nobody is told of the place")
    }

    // csd-case: CSD-002 place_kept=failed
    @Test
    fun aDeviceThatCannotReadItsOwnStoreDoesNotSayThatNoPlaceIsHeld() {
        PlaceHereStore.STORAGE_KEY.let { key -> runBlocking { storage.save(key, "Bern") } }
        var broken = true
        val unsteady = SecureStorage(home, home) { if (broken) error("the store is away") else prefs }
        val vm = AroundYouViewModel(api, unsteady).also { made += it }
        FirstRunKit.registered.clear()
        FirstRunKit.Scene(520, 3000, 1f) { FirstRunKit.Themed { AroundYouPage(vm, items, false, onNavigateBack = {}, onOpenTools = {}) } }.use {
            Page(it).run {
                until("the line") { "txt_environment_graph_place_here_unread" in this }
                assertTrue("Couldn't read where you are." in this["txt_environment_graph_place_here_unread"].orEmpty())
                assertFalse(field in this, "it may hold one")
                broken = false
                press("btn_environment_graph_place_here_retry")
                untilText(held, "Bern")
            }
        }
    }

    /** First run's question and answer, on every build. */
    @Test
    fun theAnswerAboutLocalCommunitiesIsShownAndChangedHere() {
        runBlocking { LocalCommunityIntentStore.stored(storage).set(LocalCommunityIntent.YES) }
        for (hasAgent in listOf(true, false)) visit(hasAgent) {
            untilText("opt_environment_graph_communities", if (hasAgent) "yes" else "no")
            press("opt_environment_graph_communities.no")
            untilText("opt_environment_graph_communities", "no")
        }
        assertEquals("no", runBlocking { storage.get(LocalCommunityIntentStore.STORAGE_KEY).getOrNull() })
    }

    @Test
    fun theNextVisitOpensWithNothingOfTheLast() {
        visit {
            press("btn_environment_graph_change_place")
            type("Par")
            press(parisRow)
            until("saved") { "txt_environment_graph_place_moved" in this }
            press("btn_environment_graph_change_place")
        }
        visit {
            untilText(held, "Lyon, France")
            for (tag in listOf(field, found, "txt_environment_graph_place_moved")) assertFalse(tag in this, "$tag of the last visit")
        }
    }
}
