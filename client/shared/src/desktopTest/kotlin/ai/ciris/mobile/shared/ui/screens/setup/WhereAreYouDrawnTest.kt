package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.api.LocationResultData
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.testing.TestAutomationState
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.setup.SetupCase.Companion.english
import ai.ciris.mobile.shared.viewmodels.FREE_TOOL_TITLES
import ai.ciris.mobile.shared.viewmodels.LocalCommunityIntent
import ai.ciris.mobile.shared.viewmodels.PlaceHereStore
import ai.ciris.mobile.shared.viewmodels.WizardStep
import ai.ciris.mobile.shared.viewmodels.freeToolsAnswered
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The place on Private, the free tools on Your agent, and Review's lines of them, pressed as a person does. */
class WhereAreYouDrawnTest {

    @BeforeTest fun arm() { Dispatchers.setMain(Dispatchers.Unconfined); FirstRunKit.arm() }
    @AfterTest fun disarm() { FirstRunKit.disarm(); Dispatchers.resetMain() }

    private val seen get() = FirstRunKit.registered
    private val review = SetupTags.REVIEW

    private fun next(step: String) = "step_setup_${step}__next.$step"

    private fun click(s: FirstRunKit.Scene, tag: String) {
        assertTrue(TestAutomation.triggerClick(tag), "no handler for $tag; registered: ${seen.keys.sorted()}")
        s.frames(20)
    }

    private fun type(s: FirstRunKit.Scene, tag: String, text: String) {
        TestAutomation.requestTextInput(tag, text, clearFirst = true)
        s.frames(10)
    }

    private fun until(s: FirstRunKit.Scene, what: String, ready: () -> Boolean) {
        val end = System.nanoTime() + 20_000_000_000L
        while (!ready()) {
            assertTrue(System.nanoTime() < end, "not in time: $what; ${seen.keys.sorted()}")
            Thread.sleep(5); s.frames(1)
        }
        s.frames(6)
    }

    private fun city(name: String, lat: Double) = LocationResultData(name, "Region", "Country", "CC", lat, 2.5, 50_000, "Europe/Paris", "$name, Region, Country")
    private val ten = (1..10).map { city("Par$it", it.toDouble()) }

    @Test
    fun whatAPlaceGetsIsGreyUntilItIsGivenAndThenOn() {
        val list = """{"data":{"free_tools":[
            {"id":"weather","default_on":true,"asks":["NOAA"],"sends":"place_rough"},
            {"id":"navigation","default_on":true,"asks":["OpenStreetMap"],"sends":"place_exact"},
            {"id":"web_search","default_on":true,"asks":["A search service"],"sends":"question"}]}}"""
        SetupRig(hasAgent = true, nativeProvider = false, cities = { ten }, freeTools = { freeToolsAnswered(200, list) }).use { r ->
            r.scene().use { s ->
                s.frames(30)
                r.vm.goTo(WizardStep.PRIVATE)
                until(s, "what a place gets") { SetupTags.PLACE_GETS in seen }
                assertEquals("waiting", seen[SetupTags.PLACE_GETS]?.text)
                assertEquals("Weather", seen[SetupTags.placeGets("weather")]?.text)
                assertNotNull(seen[SetupTags.placeGets("navigation")])
                assertNull(seen[SetupTags.placeGets("web_search")], "it does not use the place")
                assertNull(seen[SetupTags.placeTool("weather")], "nothing to press before a place is given")

                type(s, SetupTags.PLACE, "Par")
                val second = SetupTags.placeFound("2.0_2.5")
                until(s, "the cities") { second in seen }
                click(s, second)
                assertEquals("on", seen[SetupTags.PLACE_GETS]?.text)
                assertEquals("yes", seen[SetupTags.placeTool("weather")]?.text)
                assertEquals("yes", seen[SetupTags.placeTool("navigation")]?.text)

                click(s, "${SetupTags.placeTool("navigation")}.no")
                assertEquals("no", seen[SetupTags.placeTool("navigation")]?.text)
                assertEquals(mapOf("navigation" to false), r.vm.state.value.changes.agent.toolAnswers, "the one answer, for Your agent too")
            }
        }
        // No assistant on this device: nothing here uses the place, and nothing is promised.
        SetupRig(hasAgent = false, nativeProvider = false).use { r ->
            r.scene().use { s ->
                s.frames(30); r.vm.goTo(WizardStep.PRIVATE); s.frames(30)
                assertNotNull(seen[SetupTags.PLACE]); assertNull(seen[SetupTags.PLACE_GETS])
            }
        }
    }

    @Test
    fun aCityIsSearchedPickedAndReviewedAndSharingStaysAnotherQuestion() {
        val asked = mutableListOf<String>()
        SetupRig(hasAgent = true, nativeProvider = false, cities = { asked += it; ten }).use { r ->
            r.scene().use { s ->
                s.frames(30)
                r.vm.goTo(WizardStep.PRIVATE); s.frames(20)
                // Both stand in the open: nobody opened Advanced.
                assertNotNull(seen[SetupTags.PLACE]); assertNotNull(seen[SetupTags.LOCATION])
                assertEquals("", seen[SetupTags.LOCATION]?.text.orEmpty(), "nobody answered it for the person")
                type(s, SetupTags.PLACE, "P")
                assertNull(seen[SetupTags.PLACE_SEARCH], "one letter is not searched")
                type(s, SetupTags.PLACE, "Par")
                val second = SetupTags.placeFound("2.0_2.5")
                until(s, "the cities") { second in seen }
                assertEquals(listOf("Par"), asked)
                click(s, second)
                assertEquals("Par2, Region, Country", seen[SetupTags.PLACE]?.text)
                assertNotNull(seen[SetupTags.PLACE_PICKED])
                assertTrue(seen.keys.none { it.startsWith(SetupTags.placeFound("")) }, "the list closes")
                assertEquals(LocalCommunityIntent.UNANSWERED, r.vm.state.value.changes.privacy.localCommunity, "a place is no yes to sharing it")

                click(s, "${SetupTags.LOCATION}.yes")
                r.vm.goTo(WizardStep.REVIEW); s.frames(20)
                assertNotNull(seen["$review.place"]); assertNotNull(seen["$review.share_place"])
                assertTrue(r.node.writes.isEmpty() && r.options.writes.isEmpty(), "nothing is sent for any of it")

                // Another text lets the pick go.
                r.vm.goTo(WizardStep.PRIVATE); s.frames(20)
                type(s, SetupTags.PLACE, "Pari")
                assertNull(r.vm.state.value.changes.place.found)
                assertNull(seen[SetupTags.PLACE_PICKED])
            }
        }
    }

    @Test
    fun aSearchThatFindsNothingAndOneThatFailsSaySoAndNeitherHoldsNext() {
        for ((case, cities, key) in listOf<Triple<String, (String) -> List<LocationResultData>, String>>(
            Triple("none", { emptyList() }, "mobile.settings_places_none"),
            Triple("failed", { throw RuntimeException("connection reset") }, "mobile.settings_places_failed"),
        )) SetupRig(hasAgent = true, nativeProvider = false, cities = cities).use { r ->
            r.scene().use { s ->
                s.frames(30)
                r.vm.goTo(WizardStep.PRIVATE); s.frames(20)
                type(s, SetupTags.PLACE, "zzzz")
                until(s, case) { english(key) in seen[SetupTags.PLACE_SEARCH]?.text.orEmpty() }
                click(s, next("private"))
                assertEquals(WizardStep.AGENT, r.vm.state.value.step, case)
            }
        }
    }

    @Test
    fun withNoAssistantThePlaceIsTypedNothingIsSearchedAndItIsKeptHere() {
        val asked = mutableListOf<String>()
        SetupRig(hasAgent = false, nativeProvider = false, cities = { asked += it; ten }).use { r ->
            r.scene().use { s ->
                s.frames(30)
                click(s, "${SetupTags.AGE}.adult")
                type(s, SetupTags.NAME, "Grace Hopper"); type(s, SetupTags.USERNAME, "grace")
                type(s, SetupTags.PASSWORD, "correct-horse"); type(s, SetupTags.CONFIRM, "correct-horse")
                click(s, next("you")); click(s, next("secure"))
                assertNotNull(seen[SetupTags.LOCATION], "sharing is asked on this device too")
                type(s, SetupTags.PLACE, "Lagos")
                Thread.sleep(400); s.frames(10)
                assertEquals(emptyList(), asked)
                assertNull(seen[SetupTags.PLACE_SEARCH])
                click(s, next("private"))
                assertNotNull(seen["$review.place"])
                assertNull(r.kept[PlaceHereStore.STORAGE_KEY], "nothing is kept before Apply")
                click(s, next("review"))
                until(s, "the place is kept") { r.kept[PlaceHereStore.STORAGE_KEY] == "Lagos" }
            }
        }
    }

    @Test
    fun weatherIsOnDirectionsAreOffWhereTheAssistantNamesNone() {
        SetupRig(hasAgent = true, nativeProvider = false).use { r ->
            r.vm.useLocalSignIn()
            r.scene().use { s ->
                s.frames(30)
                r.vm.goTo(WizardStep.AGENT); s.frames(20)
                assertNull(seen[WEATHER], "nobody wants an assistant yet")
                click(s, "${SetupTags.WANT}.yes")
                until(s, "the tools") { WEATHER in seen }
                assertEquals("yes", seen[WEATHER]?.text)
                assertEquals("no", seen[DIRECTIONS]?.text)
                assertNull(seen[SEARCH]); assertNull(seen[SetupTags.TOOLS_UNREAD])
                click(s, "$WEATHER.no"); click(s, "$DIRECTIONS.yes")
                assertEquals(listOf("navigation"), r.vm.state.value.changes.agent.adapters.filter { it in FREE_TOOL_TITLES })
                r.vm.goTo(WizardStep.REVIEW); s.frames(20)
                assertNotNull(seen["$review.weather"]); assertNotNull(seen["$review.navigation"])
                r.vm.goTo(WizardStep.AGENT); s.frames(20)
                assertEquals("no", seen[WEATHER]?.text, "coming back keeps the answer")
                click(s, "${SetupTags.WANT}.no")
                assertNull(seen[WEATHER])
                r.vm.goTo(WizardStep.REVIEW); s.frames(20)
                assertNull(seen["$review.weather"], "no line of an assistant nobody wanted")
            }
        }
    }

    /** What the assistant names is what is drawn: a third tool needs no code of its own here. */
    @Test
    fun theAssistantsOwnListIsDrawnAndAnUnreadOneIsAllOff() {
        var body = "not a list"
        var status = 500
        SetupRig(hasAgent = true, nativeProvider = false, freeTools = { freeToolsAnswered(status, body) }).use { r ->
            r.vm.useLocalSignIn()
            r.scene().use { s ->
                s.frames(30)
                r.vm.goTo(WizardStep.AGENT); s.frames(20)
                click(s, "${SetupTags.WANT}.yes")
                until(s, "the line") { SetupTags.TOOLS_UNREAD in seen }
                assertEquals(listOf("no", "no"), listOf(seen[WEATHER]?.text, seen[DIRECTIONS]?.text))
                // The next visit asks again.
                status = 200
                body = """{"data":{"free_tools":[{"id":"weather","default_on":true,"asks":["MET Norway"],"sends":"place_rough"},""" +
                    """{"id":"web_search","default_on":true,"asks":["Mwmbl","Wikipedia"],"sends":"question"}]}}"""
                r.vm.goTo(WizardStep.PRIVATE); s.frames(20)
                r.vm.goTo(WizardStep.AGENT); s.frames(20)
                until(s, "web search") { SEARCH in seen }
                // A local sign-in has a provider of its own, never CIRIS hosted AI, so web search waits for the person's yes.
                assertEquals("no", seen[SEARCH]?.text)
                click(s, "$SEARCH.yes")
                assertEquals("yes", seen[SEARCH]?.text)
                assertNull(seen[DIRECTIONS], "the assistant has none"); assertNull(seen[SetupTags.TOOLS_UNREAD])
                r.vm.goTo(WizardStep.REVIEW); s.frames(20)
                assertNotNull(seen["$review.web_search"])
            }
        }
    }

    /** A small phone: the last row of the list, the question under it and Advanced come into view over the bar. */
    @Test
    fun everyRowIsReachedOnASmallPhone() {
        SetupRig(hasAgent = true, nativeProvider = false, cities = { ten }).use { r ->
            r.scene(w = 320, h = 568).use { s ->
                s.frames(30)
                fun reached(step: WizardStep, tags: List<String>) {
                    val bar = assertNotNull(seen[next(step.name.lowercase())]).y
                    val left = tags.toMutableSet()
                    repeat(80) {
                        left.removeAll { t -> seen[t]?.let { it.h > 0 && it.y >= 0 && it.y + it.h <= bar } == true }
                        if (left.isEmpty()) return
                        TestAutomationState.requestScroll(testTag = "", direction = "down", amount = 60, container = null)
                        s.frames(12)
                    }
                    assertEquals(emptySet(), left.toSet(), "$step: never in view over the bar")
                }
                r.vm.goTo(WizardStep.PRIVATE); s.frames(20)
                type(s, SetupTags.PLACE, "Par")
                until(s, "the cities") { SetupTags.placeFound("10.0_2.5") in seen }
                reached(WizardStep.PRIVATE, ten.map { SetupTags.placeFound("${it.latitude}_${it.longitude}") } +
                    listOf("${SetupTags.LOCATION}.yes", "${SetupTags.LOCATION}.no", SetupTags.PRIVATE_ADVANCED))
                r.vm.goTo(WizardStep.AGENT); s.frames(20)
                click(s, "${SetupTags.WANT}.yes")
                reached(WizardStep.AGENT, listOf("$WEATHER.no", "$DIRECTIONS.yes", SetupTags.AGENT_ADVANCED))
            }
        }
    }

    private companion object {
        val WEATHER = SetupTags.tool("weather")
        val DIRECTIONS = SetupTags.tool("navigation")
        val SEARCH = SetupTags.tool("web_search")
    }
}
