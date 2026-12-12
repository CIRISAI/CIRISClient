package ai.ciris.mobile.shared.models.federation

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * A People row and the conversation it opens (CIRISClient#372): the field report was a row reading
 * "No messages yet" beside a two-person chat with nine messages. The row's `chat_started` was absent
 * (server 0.6.6 sends none; 0.6.7 leaves it out when it cannot read the pair) and absent was read as false.
 */
class ContactChatLineTest {
    private val json = Json { ignoreUnknownKeys = true }
    private fun row(extra: String) =
        json.decodeFromString(Contact.serializer(), """{"key_id":"urn:ietf:params:oauth:ckt:sha-256:AAAA","contact":true$extra}""")

    // csd-case: CSD-005 contacts=ok
    @Test
    fun anAbsentChatStartedIsNotFalse() {
        assertNull(row("").chatStarted, "a 0.6.6 row: the node did not say")
        assertNull(row("").chatLine(), "so the row says nothing about the chat")
        assertEquals(ContactChatLine.NONE, row(""","chat_started":false""").chatLine())
        assertEquals(ContactChatLine.OPEN, row(""","chat_started":true,"chat_community_id":"r"""").chatLine())
    }

    @Test
    fun theRoomsSayWhichChatsAreOpenAndNeverThatOneIsNot() {
        val a = Contact(keyId = "person-a")
        val b = Contact(keyId = "node-b", fedId = "person-b")
        val c = Contact(keyId = "person-c", chatCommunityId = "room-c")
        val d = Contact(keyId = "person-d")
        val e = Contact(keyId = "person-e", chatStarted = false)
        val rooms = listOf(
            CommunityRoom(communityId = "room-a", isPairRoom = true, chatWith = "person-a"),
            CommunityRoom(communityId = "room-b", isPairRoom = true, chatWith = "person-b"),
            CommunityRoom(communityId = "room-c"),
            CommunityRoom(communityId = "group", memberCount = 3),
            CommunityRoom(communityId = "room-e", isPairRoom = true, chatWith = "person-e"),
        )
        val out = listOf(a, b, c, d, e).withChatsFrom(rooms).associateBy { it.keyId }
        assertEquals(true, out.getValue("person-a").chatStarted)
        assertEquals("room-a", out.getValue("person-a").chatCommunityId)
        assertEquals(true, out.getValue("node-b").chatStarted, "matched on the person the room is with")
        assertEquals(true, out.getValue("person-c").chatStarted, "matched on the room the row names")
        assertNull(out.getValue("person-d").chatStarted, "no room is not proof that none was ever opened")
        assertEquals(false, out.getValue("person-e").chatStarted, "what the node said on the row stands")
    }

    @Test
    fun rowsOfOnePersonKeepAnOpenChatWhenMerged() {
        val merged = mergeContactsByKey(listOf(Contact(keyId = "p", node = "n1"), Contact(keyId = "p", node = "n2", chatStarted = true)))
        assertEquals(true, merged.single().chatStarted)
        val unsaid = mergeContactsByKey(listOf(Contact(keyId = "q", node = "n1"), Contact(keyId = "q", node = "n2")))
        assertNull(unsaid.single().chatStarted)
        val no = mergeContactsByKey(listOf(Contact(keyId = "r", node = "n1"), Contact(keyId = "r", node = "n2", chatStarted = false)))
        assertEquals(false, no.single().chatStarted)
    }
}
