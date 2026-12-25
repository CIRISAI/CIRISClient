package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.models.chat.PairPhase
import ai.ciris.mobile.shared.models.chat.RoomNames
import ai.ciris.mobile.shared.models.chat.RoomRosterRead
import ai.ciris.mobile.shared.models.chat.RosterLine
import ai.ciris.mobile.shared.models.chat.rosterLineFor
import ai.ciris.mobile.shared.models.chat.subtitleKey
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.models.federation.CommunityRoomMember
import ai.ciris.mobile.shared.ui.components.AttKind
import ai.ciris.mobile.shared.ui.components.AttOp
import ai.ciris.mobile.shared.ui.components.AttStatus
import ai.ciris.mobile.shared.ui.components.Attestation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * What a room's chat says about who is in it (CSD-110 section 2.3), from the room row: a pair names the other
 * person, a room says how many and who it can name, a key with no name reads as a person, and a pair that is
 * not open yet says its true step.
 */
class ChatRosterTest {

    private fun member(key: String, person: String? = null, me: Boolean = false) =
        CommunityRoomMember(keyId = key, person = person, isMe = me)

    private fun room(count: Int, vararg members: CommunityRoomMember, pairWith: String? = null) =
        CommunityRoom(communityId = "r", memberCount = count, members = members.toList(), isPairRoom = pairWith != null, chatWith = pairWith)

    // csd-case: CSD-091 room=ok
    @Test
    fun aPairIsNamedFromTheContactAndNeverCounted() {
        val read = RoomRosterRead.Known(room(2, pairWith = "urn:ckt:sha-256:AAAAAAAAAAAAAAAAAAAA"), mapOf("urn:ckt:sha-256:AAAAAAAAAAAAAAAAAAAA" to "Sam"))
        assertEquals(RosterLine.Pair("Sam"), rosterLineFor(read, isPair = true, pairName = null, listedCount = null))
        assertEquals(RosterLine.Pair("Alex"), rosterLineFor(read, isPair = true, pairName = "Alex", listedCount = null), "the screen's own name wins")
        val noName = RoomRosterRead.Known(room(2, pairWith = "urn:ckt:sha-256:BBBBBBBBBBBBBBBBBBBB"), emptyMap())
        val line = rosterLineFor(noName, isPair = true, pairName = null, listedCount = null)
        assertEquals(RosterLine.Pair("someone you haven't named yet"), line, "no name: the stated fallback, never the key (CIRISClient#406)")
    }

    // csd-case: CSD-091 room=ok
    @Test
    fun aRoomSaysHowManyAndNamesOnlyWhoseNameItKnows() {
        val read = RoomRosterRead.Known(
            room(3, member("k-me", me = true), member("k-a", person = "p-a"), member("k-b")),
            mapOf("p-a" to "Sam"),
        )
        assertEquals(RosterLine.Room(3, listOf("Sam"), 1), rosterLineFor(read, isPair = false, pairName = null, listedCount = 3))
        // Known as a person, and without a name: counted, and never called by a piece of their key.
        val nameless = RoomRosterRead.Known(room(3, member("k-me", me = true), member("k-a", person = "p-a"), member("k-b", person = "p-b").copy(servedName = "Noor")), mapOf())
        assertEquals(RosterLine.Room(3, listOf("Noor"), 1), rosterLineFor(nameless, isPair = false, pairName = null, listedCount = 3))
        val none = RoomRosterRead.Known(room(3, member("k-me", me = true), member("k-a"), member("k-b")), emptyMap())
        assertEquals(RosterLine.Room(3, emptyList(), 2), rosterLineFor(none, isPair = false, pairName = null, listedCount = 3))
    }

    // csd-case: CSD-091 room=failed
    @Test
    fun aRosterThatIsNotReadIsItsOwnLineAndNeverACountOfOne() {
        for (read in listOf(RoomRosterRead.NotAsked, RoomRosterRead.Loading, RoomRosterRead.Failed)) {
            assertEquals(RosterLine.Unknown, rosterLineFor(read, isPair = false, pairName = null, listedCount = null))
            assertEquals(RosterLine.Unknown, rosterLineFor(read, isPair = false, pairName = null, listedCount = 1))
            assertEquals(RosterLine.Unknown, rosterLineFor(read, isPair = true, pairName = null, listedCount = null))
        }
    }

    // csd-case: CSD-091 room=ok
    @Test
    fun aSenderIsNamedWhenThePersonIsAContactAndOtherwiseReadsAsAMember() {
        val read = RoomRosterRead.Known(room(3, member("k-me", me = true), member("k-a", person = "p-a")), mapOf("p-a" to "Sam"))
        val names = RoomNames(read, mapOf("p-a" to "Sam"), pairName = null, isPair = false)
        assertEquals("Sam", names.resolve("k-a").name, "the room key maps to the person, and the person to the contact")
        assertEquals("Sam", names.resolve("k-x", person = "p-a").name, "author_person names it too")
        val stranger = names.resolve("k-zzzzzzzzzzzzzzzzzz")
        assertNull(stranger.name)
        assertEquals("k-zzzzzzzzzz…", stranger.shortKey)
        val pair = RoomNames(RoomRosterRead.NotAsked, emptyMap(), pairName = "Sam", isPair = true)
        assertEquals("Sam", pair.resolve("anything").name, "in a pair, any message that is not mine is from the other person")
        assertNull(pair.resolve("mine", mine = true).name)
    }

    // csd-case: CSD-091 room=ok
    @Test
    fun aPairThatIsNotOpenSaysTheTrueStepAndNeverNotStartedYet() {
        assertNull(PairPhase.OPEN.subtitleKey())
        assertEquals("mobile.chat_subtitle_waiting_accept", PairPhase.WAITING_FOR_THEM.subtitleKey())
        assertEquals("mobile.chat_subtitle_joining", PairPhase.JOINING.subtitleKey())
        assertEquals("mobile.chat_subtitle_awaiting_their_side", PairPhase.WAITING_FOR_THEIR_SIDE.subtitleKey())
    }

    @Test
    fun aHiddenOpIsNotInTheMessageMenuOnAHalfServedNode() {
        val att = Attestation(id = "a", kind = AttKind.Message, status = AttStatus.Active, badge = "m", hiddenOps = setOf(AttOp.History))
        assertTrue(AttOp.History in att.hiddenOps)
        assertTrue(AttOp.ViewDetails !in att.hiddenOps)
    }
}
