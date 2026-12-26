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
    fun a_room_a_group_a_files_list_and_me_or_mores_page_return_as_they_were() {
        val carried = listOf(
            room,
            // The group stands in the route (CSD-103 §1): the page made again is that group's, never another's and never every group's.
            Screen.CommunityRoster("group-1", "Book club"),
            Screen.AffiliationsRoster("group-2", "Choir"),
            Screen.Files("family"),
            Screen.MePage(),
            Screen.MePage("devices"),
            Screen.MorePage("device"),
        )
        for (s in carried) assertEquals(s, resumeTarget(s, backendAlreadyServing = true))
    }

    @Test
    fun a_call_returns_to_its_room() {
        // The call ended with the screen that held it; rejoining is the person's to choose.
        assertEquals(room, resumeTarget(Screen.Call(room), backendAlreadyServing = true))
    }

    @Test
    fun a_groups_page_without_its_group_is_people() {
        for (s in listOf(Screen.CommunityRoster(), Screen.AffiliationsRoster())) {
            assertEquals(Screen.Contacts, resumeTarget(s, backendAlreadyServing = true), "$s names no group: the list it is opened from")
        }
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
    fun a_held_route_the_shell_no_longer_offers_lands_on_home() {
        // The wallet was a card until it was removed (#453), and `Screen.Wallet` is
        // gone with it. A route like it, held from before, must not open a blank
        // page or throw: null is "the ordinary landing", which is home.
        val unknown = listOf(
            Screen.MorePage("wallet"),                  // no such row
            Screen.MePage("wallet"),                    // no such entry
            Screen.AddFederationId,                     // a page that belongs to no card
            Screen.LayerAgent,                          // a card §2.8 gives no row
        )
        for (s in unknown) assertNull(resumeTarget(s, backendAlreadyServing = true), "$s is not a route the shell offers")
        // A room opened from a page that is gone is still its room: the room is what is read.
        val orphaned = room.copy(from = Screen.MorePage("wallet"))
        assertEquals(orphaned, resumeTarget(orphaned, backendAlreadyServing = true))
    }

    @Test
    fun every_card_the_shell_lists_returns_as_a_screen() {
        // The other direction: nothing the shell does offer is refused.
        val listed = ShellEntry.entries.flatMap { it.surfaces } + listOf(
            ai.ciris.mobile.shared.ui.nav.NavSurface.CommunityChats, ai.ciris.mobile.shared.ui.nav.NavSurface.Interact,
            ai.ciris.mobile.shared.ui.nav.NavSurface.Notes, ai.ciris.mobile.shared.ui.nav.NavSurface.Contacts,
        )
        for (surface in listed) {
            val card = surfaceToScreen(surface)
            assertEquals(
                surfaceToScreen(screenToSurface(card)!!), resumeTarget(card, backendAlreadyServing = true),
                "${surface.id} is listed by the shell and must be returned to",
            )
        }
    }

    @Test
    fun a_screen_with_no_card_resumes_nothing() {
        // No single parent (CSD-085 §2): the caller lands on home.
        assertNull(resumeTarget(Screen.AddFederationId, backendAlreadyServing = true))
    }
}
