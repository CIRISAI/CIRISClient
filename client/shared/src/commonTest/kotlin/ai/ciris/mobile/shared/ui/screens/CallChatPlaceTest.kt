package ai.ciris.mobile.shared.ui.screens

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * CIRISClient#370: on an Android phone the in-call chat covered the call, so no video tile and no
 * Share screen was in view until the chat was closed. The chat is beside the call or below it, on
 * every window; it never takes the call's place.
 */
class CallChatPlaceTest {
    @Test
    fun onAPhoneTheChatGoesBelowTheCallAndNeverOverIt() {
        // A Medium Phone emulator (1080 x 2400 at 420 dpi) is 411 dp wide and compact.
        assertEquals(CallChatPlace.BELOW, callChatPlace(chatShown = true, compact = true, widthDp = 411f))
        // A compact window is below however wide it reports itself (a phone on its side).
        assertEquals(CallChatPlace.BELOW, callChatPlace(chatShown = true, compact = true, widthDp = 915f))
    }

    @Test
    fun aWideWindowKeepsTheChatBesideAndANarrowOneGoesBelow() {
        assertEquals(CallChatPlace.BESIDE, callChatPlace(chatShown = true, compact = false, widthDp = 1280f))
        assertEquals(CallChatPlace.BESIDE, callChatPlace(chatShown = true, compact = false, widthDp = 900f))
        assertEquals(CallChatPlace.BELOW, callChatPlace(chatShown = true, compact = false, widthDp = 899f))
    }

    @Test
    fun noChatTakesNoRoom() {
        for (compact in listOf(true, false)) {
            assertEquals(CallChatPlace.NONE, callChatPlace(chatShown = false, compact = compact, widthDp = 1280f))
        }
    }

    @Test
    fun everyPlaceLeavesTheCallOnScreen() {
        // The enum is the claim: there is no member for a chat that covers the call.
        assertEquals(setOf("NONE", "BESIDE", "BELOW"), CallChatPlace.entries.map { it.name }.toSet())
    }
}
