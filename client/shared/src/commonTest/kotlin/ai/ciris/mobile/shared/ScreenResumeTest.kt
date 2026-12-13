package ai.ciris.mobile.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * A screen recreated over a running backend returns the person to where they
 * were (CIRISClient#459). `currentScreen` belongs to one composition; the
 * process holds the route, and these are the two rules it holds it by.
 */
class ScreenResumeTest {

    private val room = Screen.UserChat(
        contactKeyId = "key-a", communityId = "pair-ab", contactLabel = "Ada", from = Screen.Contacts,
    )

    // ── what the process holds ──────────────────────────────────────────────

    @Test
    fun a_new_composition_starting_on_Startup_keeps_what_the_process_held() {
        // Every composition begins on Startup; that says nothing about where the person was.
        assertEquals(room, heldAfter(held = room, shown = Screen.Startup, landed = false))
    }

    @Test
    fun a_screen_inside_the_shell_is_held() {
        assertEquals(room, heldAfter(held = Screen.Contacts, shown = room, landed = true))
        assertEquals(Screen.Settings, heldAfter(held = null, shown = Screen.Settings, landed = false))
    }

    @Test
    fun leaving_the_shell_holds_nothing() {
        for (outside in listOf(Screen.Login, Screen.Setup, Screen.ServerConnection, Screen.MeshUpgraded(Screen.Setup))) {
            assertNull(heldAfter(held = room, shown = outside, landed = true), "$outside is outside the shell")
        }
    }

    @Test
    fun a_return_to_Startup_is_a_restart_and_holds_nothing() {
        // Retry, a reset, a change of node: the composition goes back to Startup itself.
        assertNull(heldAfter(held = room, shown = Screen.Startup, landed = true))
    }

    // ── where a recreated screen returns the person ─────────────────────────

    @Test
    fun nothing_is_resumed_after_a_real_start() {
        assertNull(resumeTarget(room, backendAlreadyServing = false))
    }

    @Test
    fun nothing_held_resumes_nothing() {
        assertNull(resumeTarget(null, backendAlreadyServing = true))
    }

    @Test
    fun a_room_a_tab_an_instrument_and_a_files_list_return_as_they_were() {
        val carried = listOf(
            room,
            Screen.CircleTab("family", "chats"),
            Screen.Instrument("this-node"),
            Screen.Files("family"),
        )
        for (s in carried) assertEquals(s, resumeTarget(s, backendAlreadyServing = true))
    }

    @Test
    fun a_call_returns_to_its_room() {
        // The call ended with the screen that held it; rejoining is the person's to choose.
        assertEquals(room, resumeTarget(Screen.Call(room), backendAlreadyServing = true))
    }

    @Test
    fun a_card_returns_as_itself() {
        for (card in listOf(Screen.Interact, Screen.Contacts, Screen.Settings, Screen.ManageNodes, Screen.Notes)) {
            assertEquals(card, resumeTarget(card, backendAlreadyServing = true), "$card is opened by its name alone")
        }
    }

    @Test
    fun a_leaf_returns_as_the_card_it_is_a_leaf_of() {
        // Entered with state the old screen held: the nearest place the shell can open.
        assertEquals(Screen.ManageNodes, resumeTarget(Screen.ClaimNode, backendAlreadyServing = true))
        assertEquals(Screen.MyDevices, resumeTarget(Screen.RemoteNode("key-b", "Shed"), backendAlreadyServing = true))
        assertEquals(Screen.LayerGlobalCommons, resumeTarget(Screen.NetworkPeerDetail("key-c"), backendAlreadyServing = true))
    }

    @Test
    fun a_screen_with_no_card_resumes_nothing() {
        // No single parent (CSD-085 §2): the caller lands on home.
        assertNull(resumeTarget(Screen.AddFederationId, backendAlreadyServing = true))
    }
}
