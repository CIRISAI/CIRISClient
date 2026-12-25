package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.MembershipInvitesApi
import ai.ciris.mobile.shared.ceg.PersonNames
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.federation.GroupInvite
import ai.ciris.mobile.shared.models.federation.InboxInvite
import ai.ciris.mobile.shared.models.federation.InviteAnswer
import ai.ciris.mobile.shared.models.federation.InviteInbox
import ai.ciris.mobile.shared.models.federation.InviteState
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.PageThread
import ai.ciris.mobile.shared.viewmodels.GroupInvitesRead
import ai.ciris.mobile.shared.viewmodels.InboxRead
import ai.ciris.mobile.shared.viewmodels.InvitationsViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.foundation.layout.Column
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

/** Whose name stands on an invitation to a group, what a no means, and what became of the ones sent (CSD-106; CIRISClient#742). */
class InviterProofDrawnTest {
    private val made = mutableListOf<ViewModel>()
    private var words = LocalizationHelper.getManager()
    private val drawn get() = FirstRunKit.registered

    @BeforeTest fun setUp() {
        Dispatchers.setMain(PageThread)
        words = LocalizationHelper.getManager()
        LocalizationHelper.setManager(FirstRunKit.english)
        FirstRunKit.arm()
        PersonNames.learn(mapOf("ann" to "Ann"))
    }

    @AfterTest fun tearDown() {
        FirstRunKit.disarm()
        stopViewModels(made)
        LocalizationHelper.setManager(words)
        Dispatchers.resetMain()
    }

    private class Inbox(var row: InboxInvite) : MembershipInvitesApi {
        var asks = 0
        override suspend fun myInvites(): InviteInbox { asks += 1; return InviteInbox("me", listOf(row)) }
        override suspend fun accept(proposalId: String) = InviteAnswer("accepted", proposalId)
        override suspend fun decline(proposalId: String) = InviteAnswer("declined", proposalId)
    }

    private fun invite(proven: Boolean?, person: String? = "ann".takeIf { proven == true }) = InboxInvite(
        proposalId = "g", groupKind = "community", groupId = "g", groupName = "Garden", privateRoom = true, claimedProposerKeyId = "room-key",
        inviterProven = proven, claimsToBe = "ann", sentInviterPerson = person,
    )

    private fun page(api: Inbox, use: (FirstRunKit.Scene, InvitationsViewModel) -> Unit) {
        val vm = InvitationsViewModel(api).also { made += it }
        drawn.clear()
        FirstRunKit.Scene(420, 900, 1f) {
            FirstRunKit.Themed { InvitationsInbox(vm, InboxInvite.KIND_COMMUNITY, nameOf = { if (it == "ann") "Ann" else "?" }) }
        }.use { s ->
            val end = System.nanoTime() + 10_000_000_000L
            while (vm.inbox.value !is InboxRead.Loaded || "txt_layer_family_decline_means" !in drawn) {
                assertTrue(System.nanoTime() < end, "${drawn.keys}"); s.frames(1); Thread.sleep(5)
            }
            s.frames(4)
            use(s, vm)
        }
    }

    private fun row() = drawn["invitation_row_g"]?.text.orEmpty()
    private fun everything() = drawn.values.mapNotNull { it.text }.joinToString("\n")

    @Test
    fun aProvenPersonIsNamedAndTheNoSaysThatTheyCanAskAgain() = page(Inbox(invite(true))) { _, _ ->
        assertTrue("Ann invited you" in row(), row())
        val means = drawn["txt_layer_family_decline_means"]?.text.orEmpty()
        assertTrue("The same person can invite you to this group again." in means, means)
        assertFalse("won't show it" in means)
    }

    @Test
    fun anOlderDevicesNoIsForGood() = page(Inbox(invite(true, person = InboxInvite.PERSON_NOT_SENT))) { _, _ ->
        assertTrue("You're invited to a group" in row(), row())
        assertTrue("won't show it" in drawn["txt_layer_family_decline_means"]?.text.orEmpty())
    }

    /** "It isn't from them" is not "this device can't tell yet": the claimed name never titles the row. */
    @Test
    fun anInvitationThatIsNotFromThemSaysSo() = page(Inbox(invite(false))) { _, _ ->
        assertFalse("Ann invited you" in everything() || "who says they are Ann" in everything(), everything())
        assertEquals("This invitation says it's from Ann, but it isn't.", drawn["txt_layer_family_not_from_them.g"]?.text)
    }

    @Test
    fun aNameThatIsProvenLaterComesWithoutARefresh() {
        val api = Inbox(invite(null))
        page(api) { s, _ ->
            assertTrue("Someone who says they are Ann invited you" in row(), row())
            api.row = invite(true)
            // The inbox is asked again after 15 seconds of the page's own clock.
            val end = System.nanoTime() + 60_000_000_000L
            while ("Ann invited you" !in row() || "says" in row()) { assertTrue(System.nanoTime() < end, "${api.asks} ${row()}"); s.frames(20); Thread.sleep(5) }
        }
    }

    @Test
    fun whatBecameOfASentInvitationIsSaid() {
        val sent = listOf(InviteState.PENDING, InviteState.DECLINED, InviteState.EXPIRED, InviteState.JOINED).map { GroupInvite(proposalId = it, inviteeKeyId = "k-$it", state = it) }
        fun pending(edition: NodeEdition): Map<String, String?> {
            drawn.clear()
            return FirstRunKit.Scene(420, 900, 1f) {
                FirstRunKit.Themed {
                    Column { PendingInvites(GroupInvitesRead.Loaded(sent, null), null, quorum = true, busy = false, nameOf = { "Someone" }, edition = edition, onWithdraw = {}, onSeat = null) }
                }
            }.use { it.frames(4); drawn.mapValues { b -> b.value.text } }
        }
        val now = pending(NodeEdition.EDITION_2)
        for ((id, said) in mapOf("pending" to "Invited: waiting for them to accept", "declined" to "Declined", "expired" to "Expired", "joined" to "Joined")) {
            assertEquals(said, now["txt_layer_family_pending_status.$id"])
        }
        assertFalse(now.keys.any { it.startsWith("btn_invitation_withdraw") }, "a sent invitation can't be taken back")
        val before = pending(NodeEdition.EDITION_1)
        assertTrue("row_layer_family_pending.pending" in before)
        assertFalse("row_layer_family_pending.joined" in before, "before 0.6 the member's own row says it")
    }
}
