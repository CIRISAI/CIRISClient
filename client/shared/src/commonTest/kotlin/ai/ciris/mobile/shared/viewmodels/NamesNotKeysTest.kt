package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.ceg.distinctDetail
import ai.ciris.mobile.shared.ceg.personFact
import ai.ciris.mobile.shared.ceg.unnamedPersonTitle
import ai.ciris.mobile.shared.models.chat.RoomNames
import ai.ciris.mobile.shared.models.chat.RoomRosterRead
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.models.federation.CommunityRoomMember
import ai.ciris.mobile.shared.models.federation.Contact
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The leftovers after #406 (CIRISClient#414): a Chats row titled by a key fragment, a two-person chat
 * titled "chat", the "(moderator)" badge in a chat of two, a refusal said twice, and a confirm whose
 * first fact was the whole urn.
 */
class NamesNotKeysTest {

    private val ada = "urn:ietf:params:oauth:ckt:sha-256:JNQtJsMCAIVqAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
    private val roomId = "urn:ietf:params:oauth:ckt:sha-256:RRRRRRRRRRRRRRRRRRRRRRRRRRRRRRRRRRRRRRRRRRR"

    private fun pair(served: String? = null, name: String = "chat") =
        CommunityRoom(communityId = roomId, name = served ?: name, servedName = served, memberCount = 2, isPairRoom = true, chatWith = ada)

    // csd-case: CSD-110 rooms=ok
    @Test
    fun aChatsRowIsTitledByANameOrTheStatedFallbackNeverAKey() {
        // A contact nobody has named: null, which the screen draws as "Someone you haven't named yet".
        val unnamed = Contact(keyId = ada, chatCommunityId = roomId, chatStarted = true)
        assertNull(CommunitiesViewModel.chatRowTitle(pair(), unnamed), "the founding name 'chat' is nobody's choice")
        assertNull(CommunitiesViewModel.chatRowTitle(pair(), null), "a pair with no contact is not titled by its id or by 'chat'")
        // The node served the other person's name for the room (0.6.7): that is the title.
        assertEquals("Ada", CommunitiesViewModel.chatRowTitle(pair(served = "Ada"), unnamed))
        // The contact's own name wins.
        assertEquals("Ada L.", CommunitiesViewModel.chatRowTitle(pair(served = "Ada"), unnamed.copy(servedName = "Ada L.")))
        // A served name that is a urn is not a name.
        assertNull(CommunitiesViewModel.chatRowTitle(pair(served = ada), unnamed))
        for (room in listOf(pair(), pair(served = ada))) {
            val title = CommunitiesViewModel.chatRowTitle(room, unnamed) ?: unnamedPersonTitle()
            assertFalse(title.contains("JNQtJsMCAIVq"), "no key fragment in a row's title: $title")
            assertFalse(title.startsWith("urn:"))
        }
    }

    // csd-case: CSD-110 rooms=ok
    @Test
    fun aRoomTheNodeDoesNotCallAPairIsStillItsContactsChat() {
        // A device that follows the room without having opened it: is_pair_room false, founding name "chat".
        val followed = CommunityRoom(communityId = roomId, name = "chat", servedName = "chat", memberCount = 2)
        val contact = Contact(keyId = ada, servedName = "Ada", chatCommunityId = roomId, chatStarted = true)
        assertEquals(contact, CommunitiesViewModel.chatContact(followed, listOf(contact)))
        assertEquals("Ada", CommunitiesViewModel.chatRowTitle(followed, contact))
        // The contact has no name yet: the row is not titled "chat".
        val nameless = contact.copy(servedName = null)
        assertNull(CommunitiesViewModel.chatRowTitle(followed, nameless))
        // A contact whose chat has not started names a derived id, not a room that exists: no match.
        assertNull(CommunitiesViewModel.chatContact(followed, listOf(contact.copy(chatStarted = false))))
        // A room of several keeps the name it was given.
        val group = CommunityRoom(communityId = "g", name = "Allotment", memberCount = 3)
        assertNull(CommunitiesViewModel.chatContact(group, listOf(contact)))
        assertEquals("Allotment", CommunitiesViewModel.chatRowTitle(group, null))
        assertNull(CommunitiesViewModel.chatRowTitle(group.copy(name = ""), null), "no name: the screen says 'Conversation', never the id")
    }

    // csd-case: CSD-091 room=ok
    @Test
    fun aDutyIsDrawnInARoomOfMoreThanTwoOnly() {
        fun names(room: CommunityRoom?, isPair: Boolean) =
            RoomNames(room?.let { RoomRosterRead.Known(it, emptyMap()) } ?: RoomRosterRead.NotAsked, emptyMap(), null, isPair)
        val three = CommunityRoom(communityId = "g", memberCount = 3)
        assertTrue(names(three, isPair = false).showsDuties)
        assertFalse(names(pair(), isPair = true).showsDuties)
        // Entered by its room id (the screen does not know it is a pair), and the room row says so.
        assertFalse(names(pair(), isPair = false).showsDuties, "the room row says it is a two-person chat")
        // The node does not call it a pair, and counts two people: still no one to moderate.
        val two = CommunityRoom(
            communityId = roomId, name = "chat", memberCount = 2,
            members = listOf(CommunityRoomMember(keyId = "a", isMe = true), CommunityRoomMember(keyId = "b")),
        )
        assertFalse(names(two, isPair = false).showsDuties)
        // A room whose row is not read yet is taken at the screen's word.
        assertTrue(names(null, isPair = false).showsDuties)
        assertFalse(names(null, isPair = true).showsDuties)
    }

    // csd-case: CSD-005 add_result=refused
    @Test
    fun aRefusalsDetailIsNotItsHeadlineSaidAgain() {
        val line = "That code didn't come through whole. Ask the person to share it again and paste the new one."
        assertNull(distinctDetail(line, line))
        assertNull(distinctDetail(line, "that code didn't come through whole"), "the node's shorter English for the same thing")
        assertNull(distinctDetail(line, "  "))
        assertNull(distinctDetail(line, null))
        assertEquals("fedcode_crc", distinctDetail(line, "fedcode_crc"), "a token the headline does not carry is kept")
        assertEquals("the node is busy", distinctDetail("Try again in a moment.", "the node is busy"))
    }

    @Test
    fun aConfirmNamesThePersonAndNeverTheWholeKey() {
        val named = personFact("Ada", ada)
        assertEquals("Ada · JNQtJsMCAIVq…", named)
        val unnamed = personFact(null, ada)
        assertTrue(unnamed.startsWith(unnamedPersonTitle()), unnamed)
        for (fact in listOf(named, unnamed, personFact(ada, ada), personFact("  ", ada))) {
            assertFalse(fact.contains("urn:"), "no urn in a confirm's fact: $fact")
            assertFalse(fact.contains(ada.substringAfterLast(':')), "the whole key is behind the receipt: $fact")
        }
        assertEquals(unnamedPersonTitle(), personFact(null, ""), "no key: just the person")
    }
}
