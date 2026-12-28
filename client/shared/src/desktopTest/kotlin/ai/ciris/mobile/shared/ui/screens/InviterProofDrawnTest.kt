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
import ai.ciris.mobile.shared.viewmodels.Recorded079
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

    /** The invitation as server 0.7.9 sent it ([Recorded079]), proven or not. */
    private fun invite(proven: Boolean?, person: String? = "ann".takeIf { proven == true }) =
        Recorded079.firstOf("self-invites", "invites", InboxInvite.serializer()).also { assertTrue(it.inviterProven == true && it.inviter == it.claimsToBe) }
            .copy(proposalId = "g", inviterProven = proven, claimsToBe = "ann", sentInviterPerson = person)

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

    /** Somebody without a name is told how the others will see them, and nothing is said where the device didn't say so. */
    @Test
    fun whoHasNoNameIsToldHowTheOthersSeeThem() {
        class Me(val said: () -> Pair<String?, String?>) : ai.ciris.mobile.shared.viewmodels.OwnIdentityApi {
            override suspend fun readName(nodeUrl: String) = said()
            override suspend fun writeName(nodeUrl: String, name: String) = Unit
            override suspend fun code(nodeUrl: String, nodes: String?): String = error("not asked for here")
        }
        fun line(said: () -> Pair<String?, String?>): Pair<String?, Int> {
            val own = ai.ciris.mobile.shared.viewmodels.OwnIdentityViewModel(Me(said)) { "http://127.0.0.1:1" }.also { made += it }
            var gone = 0
            val vm = InvitationsViewModel(Inbox(invite(true))).also { made += it }
            drawn.clear()
            return FirstRunKit.Scene(420, 900, 1f) {
                FirstRunKit.Themed {
                    androidx.compose.runtime.CompositionLocalProvider(
                        ai.ciris.mobile.shared.ui.components.LocalOwnNameHint provides ai.ciris.mobile.shared.ui.components.OwnNameHint(own) { gone += 1 },
                    ) { InvitationsInbox(vm, InboxInvite.KIND_COMMUNITY, nameOf = { "Ann" }) }
                }
            }.use { s ->
                val end = System.nanoTime() + 10_000_000_000L
                while (own.identity.value.read in listOf(ai.ciris.mobile.shared.viewmodels.OwnNameRead.Idle, ai.ciris.mobile.shared.viewmodels.OwnNameRead.Loading) || "invitation_row_g" !in drawn) {
                    assertTrue(System.nanoTime() < end, "${drawn.keys}"); s.frames(1); Thread.sleep(5)
                }
                s.frames(6)
                ai.ciris.mobile.shared.platform.TestAutomation.triggerClick("btn_own_name_add")
                drawn["txt_own_name_missing"]?.text to gone
            }
        }
        assertEquals("You haven't set a name, so the others see you as: Member …" to 1, line { "me" to null })
        assertEquals(null to 0, line { "me" to "Mia" })
        assertEquals(null to 0, line { throw ai.ciris.mobile.shared.api.NodeRefusal(null, null, 502) })
        assertEquals(null to 0, line { null to null })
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

    /** "No proof that it is from them" is not "this device can't tell yet": the claimed name never titles the row. */
    @Test
    fun anInvitationWithoutProofSaysSoAndAccusesNobody() = page(Inbox(invite(false))) { _, _ ->
        assertFalse("Ann invited you" in everything() || "who says they are Ann" in everything(), everything())
        assertEquals("This invitation says it's from Ann, but this device found no proof of that.", drawn["txt_layer_family_not_from_them.g"]?.text)
    }

    /** An invitation that names nobody has nobody to deny: it can't be told who sent it, and no sentence accuses anybody. */
    @Test
    fun anInvitationThatNamesNobodyAccusesNobody() {
        val row = invite(false).copy(claimsToBe = null)
        assertFalse(row.notFromThem)
        page(Inbox(row)) { _, _ ->
            assertFalse("txt_layer_family_not_from_them.g" in drawn)
            assertEquals("You're invited to a group", row())
        }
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
        val said = Recorded079.firstOf("sent-declined", "invites", GroupInvite.serializer())
        assertEquals(InviteState.DECLINED to InviteState.JOINED, said.state to Recorded079.firstOf("sent-joined", "invites", GroupInvite.serializer()).state)
        val rows = listOf(InviteState.PENDING, InviteState.DECLINED, InviteState.EXPIRED, InviteState.JOINED).map { said.copy(proposalId = it, inviteeKeyId = "k-$it", state = it) }
        fun pending(edition: NodeEdition, sent: List<GroupInvite> = rows, joiningOpen: Boolean = false): Map<String, String?> {
            drawn.clear()
            return FirstRunKit.Scene(420, 900, 1f) {
                FirstRunKit.Themed {
                    Column { PendingInvites(GroupInvitesRead.Loaded(sent, null), null, quorum = true, busy = false, nameOf = { "Someone" }, edition = edition, onWithdraw = {}, onSeat = null, joiningOpen = joiningOpen, onInviteAgain = {}) }
                }
            }.use { it.frames(4); drawn.mapValues { b -> b.value.text } }
        }
        val now = pending(NodeEdition.EDITION_2)
        for ((id, said) in mapOf("pending" to "Invited: waiting for them to accept", "declined" to "Declined", "expired" to "Expired", "joined" to "Joined")) {
            assertEquals(said, now["txt_layer_family_pending_status.$id"])
        }
        // Accepted, and not in yet: for their turn or for the members, one true sentence, no date and no "Expired", whatever date came with it.
        val yes = pending(NodeEdition.EDITION_2, sent = listOf(rows[0].copy(proposalId = "yes", state = InviteState.ACCEPTED, expiresAt = "2020-01-01T00:00:00Z")), joiningOpen = true)
        assertEquals("Accepted: waiting to be let in", yes["txt_layer_family_pending_status.yes"])
        assertFalse(yes.keys.any { it.startsWith("invitation_expires_") } || yes.values.any { "xpire" in it.orEmpty() || "can't start" in it.orEmpty() }, "$yes")
        assertEquals("Accepted: waiting for the members to sign", pending(NodeEdition.EDITION_1, sent = listOf(rows[0].copy(proposalId = "yes", state = InviteState.ACCEPTED)))["txt_layer_family_pending_status.yes"])
        // A yes that can't be used any more, with "pending" or "expired": said as that, with no date, and a new invitation within reach. By this member alone.
        val lapsed = listOf(InviteState.PENDING, InviteState.EXPIRED, InviteState.JOINED, InviteState.DECLINED, InviteState.ACCEPTED).map { rows[0].copy(proposalId = "was-$it", inviteeKeyId = "k-$it", state = it, acceptedLapsed = true, expiresAt = "2030-01-01T00:00:00Z") }
        val back = pending(NodeEdition.EDITION_2, sent = lapsed)
        for (state in listOf("pending", "expired")) {
            assertEquals("This person had accepted, but isn't in the group. Invite them again.", back["txt_layer_family_pending_status.was_$state"])
            assertTrue("btn_invitation_again_was_$state" in back, "${back.keys}")
        }
        assertEquals(listOf("Joined", "Declined", "Accepted: waiting to be let in"), listOf("joined", "declined", "accepted").map { back["txt_layer_family_pending_status.was_$it"] })
        assertEquals(2, back.keys.count { it.startsWith("btn_invitation_again_") }); assertFalse(back.keys.any { it.startsWith("invitation_expires_") }, "$back")
        assertEquals(back["txt_layer_family_pending_status.was_pending"], pending(NodeEdition.EDITION_2, sent = lapsed, joiningOpen = true)["txt_layer_family_pending_status.was_pending"], "also while another joining is decided")
        // An older server doesn't say it, and nothing is made of that.
        assertFalse(now.keys.any { it.startsWith("btn_invitation_again_") })
        // While somebody else's joining is decided, whoever has accepted after them may not be listed as that yet: nobody is said not to have.
        val meanwhile = pending(NodeEdition.EDITION_2, joiningOpen = true)
        assertEquals("Invitation sent. They join only if they accept.", meanwhile["txt_layer_family_pending_status.pending"])
        assertEquals(now - "txt_layer_family_pending_status.pending", meanwhile - "txt_layer_family_pending_status.pending", "the others are said as ever")
        assertEquals("No sent invitation is listed here. Someone you invited shows up once they accept.", pending(NodeEdition.EDITION_2, sent = emptyList())["state_layer_family_roster__empty"])
        assertFalse("state_layer_family_roster__empty" in pending(NodeEdition.EDITION_2, sent = emptyList(), joiningOpen = true))
        assertFalse(now.keys.any { it.startsWith("btn_invitation_withdraw") }, "a sent invitation can't be taken back")
        val before = pending(NodeEdition.EDITION_1)
        assertTrue("row_layer_family_pending.pending" in before)
        assertFalse("row_layer_family_pending.joined" in before, "before 0.6 the member's own row says it")
    }
}
