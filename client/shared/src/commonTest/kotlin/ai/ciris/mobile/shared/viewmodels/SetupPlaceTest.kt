package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.LocationResultData
import ai.ciris.mobile.shared.models.CompleteSetupRequest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** "Where are you?" and whether it is shared: what of it reaches the assistant's setup (CSD-083). */
class SetupPlaceTest {
    private val withAgent = SetupBuild(hasAgent = true, signInAlwaysRequired = false, nativeProviderSignIn = false)
    private val withNone = withAgent.copy(hasAgent = false)
    private val paris = LocationResultData("Paris", "Ile-de-France", "France", "FR", 48.85341, 2.3488, 2138551, "Europe/Paris", "Paris, Ile-de-France, France")

    private fun body(changes: SetupChanges): CompleteSetupRequest = completeSetupRequest(withAgent, changes, "pw")
    private fun wants(agent: AgentAnswers = AgentAnswers(), place: PlaceAnswer = PlaceAnswer()) =
        SetupChanges(agent = agent.copy(wantsAssistant = true, freeTools = toolsOfAnAssistantThatNamesNone()), place = place)

    private fun CompleteSetupRequest.place() =
        listOf(location_city, location_region, location_country, location_latitude, location_longitude, timezone)

    @Test
    fun aPickedPlaceGoesIntoTheSetupWhole() {
        val sent = body(wants(place = PlaceAnswer(paris.displayName, paris)))
        assertEquals(listOf<Any?>("Paris", "Ile-de-France", "France", 48.85341, 2.3488, "Europe/Paris"), sent.place())
    }

    @Test
    fun withoutAPickNoPlaceIsSentAndATypedNameIsNoPick() {
        for (place in listOf(PlaceAnswer(), PlaceAnswer("Paris"))) {
            val sent = body(wants(place = place))
            assertTrue(sent.place().all { it == null }, "$place: ${sent.place()}")
            assertTrue("weather" in sent.enabled_adapters, "the weather works for a place named in the question")
        }
    }

    @Test
    fun sharingIsNeverReadFromAPlace() {
        val placed = SetupChanges(place = PlaceAnswer(paris.displayName, paris)).normalized()
        assertEquals(LocalCommunityIntent.UNANSWERED, placed.privacy.localCommunity)
        // And a yes to sharing names no place.
        val yes = SetupChanges(privacy = PrivacyAnswers(localCommunity = LocalCommunityIntent.YES))
        assertTrue(body(yes).place().all { it == null })
    }

    @Test
    fun aDeviceWithNoAssistantKeepsWhatWasTypedAndOneWithAnAssistantDoesNot() {
        val typed = SetupChanges(place = PlaceAnswer("  Lagos "))
        assertEquals("Lagos", placeKeptHere(withNone, typed))
        assertNull(placeKeptHere(withAgent, typed))
        assertNull(placeKeptHere(withNone, SetupChanges(place = PlaceAnswer("  "))))
        assertTrue(ApplyItem.PRIVACY in applyItems(withNone, typed, null))
        assertFalse(ApplyItem.PRIVACY in applyItems(withNone, SetupChanges(), null))
    }

    @Test
    fun aPlaceIsNeverPrinted() {
        for (place in listOf(PlaceAnswer("Paris"), PlaceAnswer(paris.displayName, paris))) {
            assertFalse("Paris" in SetupChanges(place = place).toString() || "48.8" in SetupChanges(place = place).toString())
        }
    }
}
