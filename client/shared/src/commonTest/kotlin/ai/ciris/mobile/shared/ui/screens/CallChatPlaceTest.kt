package ai.ciris.mobile.shared.ui.screens

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * CIRISClient#370: on an Android phone the in-call chat covered the call, so no video tile and no
 * Share screen was in view until the chat was closed. The chat is beside the call or below it, on
 * every window; it never takes the call's place. On a phone on its side it is beside: below, the half
 * of so low a page had room for the field to write in and for no message.
 */
class CallChatPlaceTest {
    @Test
    fun onAnUprightPhoneTheChatGoesBelowTheCallAndNeverOverIt() {
        // A Medium Phone emulator (1080 x 2400 at 420 dpi) is 411 dp wide and compact.
        assertEquals(CallChatPlace.BELOW, callChatPlace(chatShown = true, compact = true, widthDp = 411f, heightDp = 914f))
        // A window as narrow, however low it is, has no room for both beside each other.
        assertEquals(CallChatPlace.BELOW, callChatPlace(chatShown = true, compact = true, widthDp = 559f, heightDp = 400f))
        // Upright, a compact window is below however wide it reports itself.
        assertEquals(CallChatPlace.BELOW, callChatPlace(chatShown = true, compact = true, widthDp = 915f, heightDp = 1200f))
    }

    @Test
    fun onAPhoneOnItsSideTheChatIsBesideTheCall() {
        for (wide in listOf(568f, 640f, 844f, 915f)) assertEquals(CallChatPlace.BESIDE, callChatPlace(chatShown = true, compact = true, widthDp = wide, heightDp = 390f), "$wide")
    }

    @Test
    fun aWideWindowKeepsTheChatBesideAndANarrowOneGoesBelow() {
        assertEquals(CallChatPlace.BESIDE, callChatPlace(chatShown = true, compact = false, widthDp = 1280f, heightDp = 800f))
        assertEquals(CallChatPlace.BESIDE, callChatPlace(chatShown = true, compact = false, widthDp = 900f, heightDp = 800f))
        assertEquals(CallChatPlace.BELOW, callChatPlace(chatShown = true, compact = false, widthDp = 899f, heightDp = 800f))
    }

    @Test
    fun noChatTakesNoRoom() {
        for (compact in listOf(true, false)) {
            assertEquals(CallChatPlace.NONE, callChatPlace(chatShown = false, compact = compact, widthDp = 1280f, heightDp = 400f))
        }
    }

    @Test
    fun everyPlaceLeavesTheCallOnScreen() {
        // The enum is the claim: there is no member for a chat that covers the call.
        assertEquals(setOf("NONE", "BESIDE", "BELOW"), CallChatPlace.entries.map { it.name }.toSet())
    }
}
