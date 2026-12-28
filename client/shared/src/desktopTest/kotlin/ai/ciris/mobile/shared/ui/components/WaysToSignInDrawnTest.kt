package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.auth.SignInWays
import ai.ciris.mobile.shared.auth.WaysAnswer
import ai.ciris.mobile.shared.auth.WaysOffer
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.FakeSeen
import ai.ciris.mobile.shared.viewmodels.FakeWays
import ai.ciris.mobile.shared.viewmodels.WaysToSignInViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What the card and its questions draw, and that nothing is sent before a question is answered (CSD-154). */
class WaysToSignInDrawnTest {
    private val made = mutableListOf<ViewModel>()
    private var savedWords = LocalizationHelper.getManager()
    private val seen get() = FirstRunKit.registered

    @BeforeTest fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        savedWords = LocalizationHelper.getManager()
        LocalizationHelper.setManager(FirstRunKit.english)
        FirstRunKit.arm()
    }

    @AfterTest fun tearDown() {
        FirstRunKit.disarm()
        stopViewModels(made)
        LocalizationHelper.setManager(savedWords)
        Dispatchers.resetMain()
    }

    private fun page(api: FakeWays, known: Set<String>? = null, picture: String? = null, steps: (WaysToSignInViewModel, () -> Unit) -> Unit) {
        val vm = WaysToSignInViewModel(api, FakeSeen(known), intervalMs = 1).also { made += it }
        FirstRunKit.Scene(420, 1000, 1f) {
            FirstRunKit.Themed { Box(Modifier.padding(16.dp)) { WaysToSignInCard(vm, openBrowser = { true }) }; WaysToSignInHost(vm) }
        }.use { s ->
            s.frames(8)
            steps(vm) { s.frames(8) }
            System.getenv("CIRIS_CHAT_PREVIEW")?.let { dir -> picture?.let { FirstRunKit.writePng(s.frames(8), java.io.File(dir, "$it.png")) } }
        }
    }

    private fun press(tag: String) = assertTrue(TestAutomation.triggerClick(tag), "$tag is not there to press: ${seen.keys.sorted()}")

    // csd-case: CSD-154 ways=ok
    @Test
    fun eachWayHasItsRowAndRemovingOneSaysWhatEnds() {
        val api = FakeWays(SignInWays(listOf(FakeWays.GOOGLE, FakeWays.APPLE), password = true))
        page(api, picture = "ways") { _, look ->
            assertTrue(listOf("row_signin_way.g1", "row_signin_way.a1", "row_signin_ways_password", "btn_signin_ways_add_google", "btn_signin_ways_out_else", "btn_signin_ways_out_all").all { it in seen }, "${seen.keys.sorted()}")
            press("btn_signin_way_remove.g1"); look()
            assertEquals("Google · e…c@example.com no longer signs you in on this device. Your other sign-ins to this device end too. Here you stay signed in.", seen["txt_signin_ways_ask"]?.text)
            press("btn_signin_ways_ask_no"); look(); assertTrue(api.asked.isEmpty())
            press("btn_signin_way_remove.g1"); look(); press("btn_signin_ways_ask_yes"); look()
            assertEquals(listOf("remove g1"), api.asked); assertFalse("row_signin_way.g1" in seen)
            press("btn_signin_ways_out_all"); look()
            assertEquals("Ends every sign-in on this device but this one, other people's too. They have to sign in again.", seen["txt_signin_ways_ask"]?.text)
            press("btn_signin_ways_ask_no"); look()
        }
    }

    @Test
    fun theOnlyWayCantBeRemovedAndSaysWhy() {
        page(FakeWays()) { _, look ->
            assertFalse(TestAutomation.triggerClick("btn_signin_way_remove.g1"))
            assertEquals("This is your only way to sign in. Add another one or set a password before you remove it.", seen["txt_signin_ways_last"]?.text)
            press("btn_signin_ways_password"); look()
            assertTrue("input_signin_ways_username" in seen && "input_signin_ways_password" in seen)
            assertFalse(TestAutomation.triggerClick("btn_signin_ways_ask_yes"), "nothing typed yet")
        }
    }

    /** The first password goes with a name and says before what ends; a change has no name. Where the others stayed, the way to end them stands beside it. */
    @Test
    fun aPasswordSaysWhatEndsAndWhatDidnt() {
        val api = FakeWays().also { it.answer = WaysAnswer.Done(othersEnded = false) }
        page(api) { vm, look ->
            press("btn_signin_ways_password"); look()
            assertEquals("Your other sign-ins to this device end too. Here you stay signed in.", seen["txt_signin_ways_ask"]?.text)
            for ((tag, text) in listOf("input_signin_ways_username" to "eric", "input_signin_ways_password" to "long enough")) { TestAutomation.requestTextInput(tag, text, true); look() }
            press("btn_signin_ways_ask_yes"); look()
            assertEquals(listOf("password for eric"), api.asked)
            assertEquals("The password is set, but your other sign-ins to this device couldn't be ended.", seen["txt_signin_ways_said"]?.text)
            press("btn_signin_ways_said_out_else"); look(); assertEquals("end everybody=false", api.asked.last())
            press("btn_signin_ways_password"); look()
            assertFalse("input_signin_ways_username" in seen, "a change asks for no name")
            TestAutomation.requestTextInput("input_signin_ways_password", "another one", true); look(); press("btn_signin_ways_ask_yes"); look()
            assertEquals("password for null", api.asked.last())
            api.answer = WaysAnswer.Refused("auth.owner_password.username_taken"); vm.setPassword("long enough", "ada"); look()
            assertEquals("That sign-in name belongs to another account here.", seen["txt_signin_ways_said"]?.text)
        }
    }

    /** Told over any page, and a press beside it is no answer. */
    @Test
    fun aNewWayIsToldWithItsDay() {
        val api = FakeWays(SignInWays(listOf(FakeWays.GOOGLE, FakeWays.APPLE)))
        page(api, known = setOf("g1"), picture = "ways-new") { _, look ->
            assertEquals("A new way to sign in was added on ${ai.ciris.mobile.shared.ceg.formatDate(kotlinx.datetime.Instant.parse("2026-12-25T10:00:00Z"))}: Apple.", seen["txt_signin_ways_new"]?.text)
            press("btn_signin_ways_new_not_mine"); look()
            assertEquals("This removes Apple and ends all your other sign-ins to this device.", seen["txt_signin_ways_ask"]?.text)
            press("btn_signin_ways_ask_yes"); look()
            assertEquals(listOf("remove a1"), api.asked); assertFalse("txt_signin_ways_new" in seen || "sheet_signin_ways_ask" in seen)
        }
        page(FakeWays(SignInWays(listOf(FakeWays.GOOGLE.copy(linkedAt = null)))), known = emptySet()) { _, _ ->
            assertEquals("A new way to sign in was added: Google · e…c@example.com.", seen["txt_signin_ways_new"]?.text)
        }
    }

    @Test
    fun onlyWhatTheDeviceOffersIsDrawn() {
        page(FakeWays().also { it.offers = null }) { _, _ -> assertFalse(seen.keys.any { "signin_way" in it }, "${seen.keys.sorted()}") }
        seen.clear()
        page(FakeWays().also { it.offers = WaysOffer() }) { _, _ ->
            assertTrue("row_signin_way.g1" in seen)
            assertFalse(seen.keys.any { it.startsWith("btn_signin_ways_add") || it.startsWith("btn_signin_ways_out") || it == "btn_signin_ways_password" }, "${seen.keys.sorted()}")
        }
    }

    /** Each way to end sign-ins by its own word: a device that can only end everybody's shows that alone, and no list. */
    @Test
    fun aDeviceThatCanOnlyEndEverybodysShowsThatAlone() {
        val api = FakeWays().also { it.offers = WaysOffer(endEverybody = true, list = false) }
        page(api, picture = "ways-everybody") { _, look ->
            assertEquals(setOf("btn_signin_ways_out_all", "txt_signin_ways_out_all_says", "card_signin_ways", "state_signin_ways_list"), seen.keys.filter { "signin_way" in it }.toSet())
            press("btn_signin_ways_out_all"); look(); press("btn_signin_ways_ask_yes"); look()
            assertEquals(listOf("end everybody=true"), api.asked); assertEquals(0, api.reads, "no list is asked for")
            assertEquals("Everybody else is signed out.", seen["txt_signin_ways_said"]?.text)
        }
        seen.clear()
        page(FakeWays().also { it.offers = WaysOffer(password = true, endOthers = true) }) { _, _ -> assertTrue("btn_signin_ways_out_else" in seen); assertFalse("btn_signin_ways_out_all" in seen) }
    }

    @Test
    fun aReasonIsSaidInWords() {
        val api = FakeWays().also { it.answer = WaysAnswer.Refused("auth.oauth.link_taken") }
        page(api) { vm, look ->
            vm.addWithToken("google", "t"); look()
            assertEquals("This sign-in can't be added to your CIRIS ID: it is already linked to an account.", seen["txt_signin_ways_said"]?.text)
            press("btn_signin_ways_said_close"); look(); assertFalse("txt_signin_ways_said" in seen)
        }
    }
}
