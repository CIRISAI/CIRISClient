package ai.ciris.mobile.shared.models.chat

import ai.ciris.mobile.shared.models.federation.InviteInbox
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 0.6 pair chats (CIRISServer d05e8183): `invitation_refused` on open, `chat_with` on the invitee's row. */
class ChatPairV62Test {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun an_open_that_did_not_invite_says_why() {
        val c = json.decodeFromString(ChatCommunity.serializer(), """
            {"community_id":"group-x","community_name":"chat","freshly_created":true,"invitation_id":null,
             "invitation_refused":{"reason_id":"membership.invitee_has_no_binding_key","error":"no live device occurrence"}}
        """.trimIndent())
        assertEquals("membership.invitee_has_no_binding_key", c.invitationRefused?.reasonId)
    }

    @Test
    fun an_open_that_invited_has_no_refusal() {
        val c = json.decodeFromString(ChatCommunity.serializer(), """{"community_id":"group-x","invitation_id":"a3","invitation_refused":null}""")
        assertNull(c.invitationRefused)
    }

    @Test
    fun a_06_pair_invite_is_a_pair_room_keyed_by_chat_with() {
        val inbox = json.decodeFromString(InviteInbox.serializer(), """
            {"invites":[
              {"group_id":"group-I7eR","group_kind":"community","group_name":"chat","is_pair_room":true,"chat_with":"urn:a","proposal_id":"group-I7eR","proposer_key_id":"urn:roomkey"},
              {"group_id":"group-zb8Z","group_kind":"community","group_name":"chat","is_pair_room":false,"chat_with":null,"proposal_id":"group-zb8Z"}]}
        """.trimIndent())
        val pairs = inbox.pairRooms
        assertEquals(listOf("group-I7eR"), pairs.map { it.groupId })
        assertEquals("urn:a", pairs.single().chatWith)
    }

    @Test
    fun a_pair_invite_that_lost_the_race_offers_nothing_to_accept() {
        val inbox = json.decodeFromString(InviteInbox.serializer(), """
            {"invites":[
              {"group_id":"group-B","is_pair_room":true,"chat_with":"urn:a","proposal_id":"group-B","superseded":true},
              {"group_id":"group-C","is_pair_room":true,"chat_with":"urn:c","proposal_id":"group-C"}]}
        """.trimIndent())
        assertEquals(listOf("group-C"), inbox.pairRooms.map { it.groupId })
    }

    @Test
    fun a_call_row_with_a_null_body_does_not_cost_the_transcript() {
        val t = json.decodeFromString(ChatTranscript.serializer(), """
            {"messages":[
              {"attestation_id":"m1","body":"hello","kind":"message"},
              {"attestation_id":"c1","body":null,"kind":"message","dimension":"chat:call:v1","author":"urn:a"}]}
        """.trimIndent())
        assertEquals(listOf("hello", ""), t.messages.map { it.body })
        assertEquals(listOf(false, true), t.messages.map { it.isCallRow })
    }

    @Test
    fun a_reaction_row_is_left_out_and_a_file_or_withdrawn_row_is_not() {
        val t = json.decodeFromString(ChatTranscript.serializer(), """
            {"messages":[
              {"attestation_id":"r1","body":null,"dimension":"chat:message:v1","reaction":"+1","reply_to":"m1"},
              {"attestation_id":"f1","body":"","dimension":"file:v1"},
              {"attestation_id":"w1","body":null,"dimension":"chat:message:v1","status":"withdrawn"},
              {"attestation_id":"u1","body":null,"dimension":"chat:message:v1","unopened_reason":"no_key"},
              {"attestation_id":"o1","body":"","kind":"message"}]}
        """.trimIndent())
        assertEquals(listOf(true, false, false, false, false), t.messages.map { it.isWordless })
    }
}
