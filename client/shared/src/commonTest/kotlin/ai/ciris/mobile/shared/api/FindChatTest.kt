package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.api.ChatWithPerson.*
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.models.federation.InboxInvite
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Is there a chat with this person: asked of a node, answered without founding anything (CSD-110 section 2.0). */
class FindChatTest {
    private val ann = Contact(keyId = "k-ann", chatStarted = false)
    private fun room(id: String, people: Int) = CommunityRoom(communityId = id, isPairRoom = true, chatWith = "k-ann", memberCount = people)
    private val invite = InboxInvite(proposalId = "p", groupId = "theirs", isPairRoom = true, claimedChatWith = "k-ann")

    private fun find(rooms: List<CommunityRoom> = emptyList(), contacts: List<Contact> = listOf(ann), invites: List<InboxInvite> = emptyList()) =
        findInLists("k-ann", rooms, contacts, invites)

    @Test
    fun theListsOfAnOlderNodeAnswer() {
        assertEquals(FoundChat(CHAT, "both"), find(listOf(room("alone", 1), room("both", 2)), invites = listOf(invite)), "a chat both are in comes before a dead invitation")
        assertEquals(FoundChat(INVITED_BY_THEM, "theirs"), find(listOf(room("mine", 1)), invites = listOf(invite)))
        assertEquals(FoundChat(WAITING_FOR_THEM, "mine"), find(listOf(room("mine", 1))))
        assertEquals(FoundChat(NONE), find())
    }

    @Test
    fun noChatIsSaidOnlyWhereTheNodeSaidIt() {
        assertEquals(NOT_KNOWN, find(contacts = listOf(ann.copy(chatStarted = null))).state, "the node could not say")
        assertEquals(NOT_KNOWN, find(contacts = listOf(ann.copy(chatStarted = true))).state, "it says there is one, and this device has not seen the room")
        assertEquals(NOT_KNOWN, find(contacts = emptyList()).state)
        assertEquals(INVITED_BY_THEM, find(invites = listOf(invite.copy(superseded = true))).state, "an older node also marked a person who started over")
        assertEquals(CHAT, find(listOf(room("both", 2)), invites = listOf(invite.copy(superseded = true))).state)
        assertEquals(NONE, find(invites = listOf(invite.copy(inviterProven = false))).state, "a claim nobody proved is not theirs")
        assertEquals(NONE, find(listOf(room("left", 1).copy(unfinishedChat = true))).state)
    }

    // ── the node's own answer ────────────────────────────────────────────────────────────────────────────────

    private fun TestScope.asked(feature: Boolean, posts: MutableList<String>, answer: (String) -> FakeSessionNode.Reply): ClientFindChat {
        val node = FakeSessionNode(StandardTestDispatcher(testScheduler)) { hit -> if (hit.method != "GET") posts += "${hit.path} ${hit.body}"; answer(hit.path) }
        return ClientFindChat(CIRISApiClient(node.url, "owner", node.engine)) { feature }
    }

    @Test
    fun aNodeWithTheFeatureIsAskedNotToCreate() = runTest {
        for ((body, want) in mapOf(
            """{"state":"chat","already_member":true,"community_id":"c"}""" to FoundChat(CHAT, "c"),
            """{"state":"waiting_for_them","community_id":"c"}""" to FoundChat(WAITING_FOR_THEM, "c"),
            """{"state":"invited_by_them","community_id":"c","proven":true}""" to FoundChat(INVITED_BY_THEM, "c"),
            """{"state":"invited_by_them","community_id":"c","proven":false}""" to FoundChat(NONE),
            """{"state":"waiting_for_them","community_id":"c","invitation_stands":false}""" to FoundChat(INVITATION_ENDED, "c"),
            """{"state":"waiting_for_them","community_id":"c","invitation_stands":true}""" to FoundChat(WAITING_FOR_THEM, "c"),
            """{"state":"waiting_for_details","community_id":"c"}""" to FoundChat(WAITING_FOR_DETAILS, "c"),
            """{"state":"accepted","community_id":"c"}""" to FoundChat(ACCEPTED, "c"),
            """{"state":"none","community_id":null}""" to FoundChat(NONE),
            """{"state":"getting_chats","community_id":null,"catching_up":{"from":"other_device","since":"2026-12-24T10:00:00Z","still_receiving":false,"reachable":false}}""" to
                FoundChat(GETTING_CHATS, catchingUp = CatchingUp("other_device", "2026-12-24T10:00:00Z", stillReceiving = false, reachable = false)),
            """{"state":"a_new_word","community_id":null}""" to FoundChat(NOT_KNOWN),
            """{"state":"chat","community_id":null}""" to FoundChat(NOT_KNOWN),
        )) {
            val posts = mutableListOf<String>()
            assertEquals(want, asked(true, posts) { FakeSessionNode.Reply(200, body) }.find("http://fake-node.test:4243", "k-ann"), body)
            assertEquals(listOf("""/v1/chat {"key_id":"k-ann","create":false}"""), posts)
        }
        val posts = mutableListOf<String>()
        assertEquals(NOT_KNOWN, asked(true, posts) { FakeSessionNode.Reply(503, """{"error":"x","reason_id":"chat.store_unavailable"}""") }.find("http://fake-node.test:4243", "k-ann").state)
    }

    @Test
    fun aNodeWithoutTheFeatureIsAskedWithReadsAlone() = runTest {
        val posts = mutableListOf<String>()
        val found = asked(false, posts) { path ->
            FakeSessionNode.Reply(200, when (path) {
                "/v1/contacts" -> """{"contacts":[{"key_id":"k-ann","chat_started":false}],"total":1}"""
                "/v1/communities" -> """{"communities":[],"total":0}"""
                else -> """{"invites":[]}"""
            })
        }.find("http://fake-node.test:4243", "k-ann")
        assertEquals(NONE, found.state)
        assertTrue(posts.isEmpty(), "it would found the chat: $posts")
        assertFalse(found.catchingUp != null)
        assertEquals(NOT_KNOWN, asked(false, posts) { FakeSessionNode.Reply(503) }.find("http://fake-node.test:4243", "k-ann").state)
    }
}
