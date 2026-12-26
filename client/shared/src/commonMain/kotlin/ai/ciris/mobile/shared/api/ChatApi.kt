package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.models.chat.ChatCommunity
import ai.ciris.mobile.shared.models.chat.ChatMessageHistory
import ai.ciris.mobile.shared.models.chat.ChatTranscript
import ai.ciris.mobile.shared.models.chat.SendChatMessageResult

/**
 * What the chat screen asks a node (CSD-091).
 *
 * An interface of its own, like [ContactsApi], so the view model can be driven
 * by a fake that records WHERE each call went: every route here is the NODE's
 * (`src/contacts_chat.rs`), and on a with-AI install the client's api base is
 * the agent (CIRISAgent#1213). The caller names the node.
 *
 * Refusals throw [NodeRefusal] with the server's id.
 */
interface ChatApi {
    /**
     * `POST {nodeUrl}/v1/chat {key_id}` — get-or-create the PAIR room with a
     * contact. Pair-only by construction: an N-member room is never opened
     * here, it is entered by its id through [transcript] (CIRISServer#594).
     */
    suspend fun open(nodeUrl: String, contactKeyId: String): ChatCommunity

    /** [open], carrying the attempt's [requestId] so both sides' logs can be read together. */
    suspend fun open(nodeUrl: String, contactKeyId: String, requestId: String): ChatCommunity = open(nodeUrl, contactKeyId)

    /** Whether there is a chat with that person. Founds nothing and invites nobody ([FindChat]). */
    suspend fun find(nodeUrl: String, contactKeyId: String): FoundChat

    /** `POST {nodeUrl}/v1/self/invites/{id}/accept`: this person's yes to one invitation, and to no other. */
    suspend fun accept(nodeUrl: String, proposalId: String): Unit = throw UnsupportedOperationException("accept")

    /** `GET {nodeUrl}/v1/chat/{id}/messages` — a pair room or an N-member room, by id. */
    suspend fun transcript(nodeUrl: String, communityId: String): ChatTranscript

    /** `POST {nodeUrl}/v1/chat/{id}/messages`. */
    suspend fun send(nodeUrl: String, communityId: String, body: String): SendChatMessageResult

    /** The same route, answering the message [replyTo] (0.6: `reply_to`, a row id). */
    suspend fun reply(nodeUrl: String, communityId: String, body: String, replyTo: String): SendChatMessageResult =
        throw UnsupportedOperationException("reply")

    /** The same route, carrying a file already in this room ([body] is its caption, and may be blank). */
    suspend fun sendAttachment(nodeUrl: String, communityId: String, body: String, attachmentId: String): SendChatMessageResult =
        throw UnsupportedOperationException("sendAttachment")

    /** `POST {nodeUrl}/v1/chat/{id}/items/{itemId}/reveal`: this viewer's own consent to see one flagged item. */
    suspend fun reveal(nodeUrl: String, communityId: String, itemId: String): Unit =
        throw UnsupportedOperationException("reveal")

    /** `POST …/items/{itemId}/hide`: the choice to see it taken back, for this viewer alone (0.7.7). */
    suspend fun hide(nodeUrl: String, communityId: String, itemId: String): Unit =
        throw UnsupportedOperationException("hide")

    /**
     * A room moderator's decision on one item (0.5.246): `…/items/{itemId}/flag`
     * with [contentClass] `reported` or `infohazard`, or `…/clear` when it is null.
     */
    suspend fun moderateItem(nodeUrl: String, communityId: String, itemId: String, contentClass: String?): Unit =
        throw UnsupportedOperationException("moderateItem")

    /** An appeal of a flag (0.5.246): `…/reconsider` with [grounds], or `…/rule` with [outcome]. Exactly one is given. */
    suspend fun appealItem(nodeUrl: String, communityId: String, itemId: String, grounds: String?, outcome: String?): Unit =
        throw UnsupportedOperationException("appealItem")

    /**
     * `GET {nodeUrl}/v1/chat/{id}/messages/{attestationId}/history`, oldest first;
     * null when the node predates the route (a bare 404).
     */
    suspend fun history(nodeUrl: String, communityId: String, attestationId: String): ChatMessageHistory? = null

    /**
     * `POST {nodeUrl}/v1/communities/{id}/leave`: this person's own resignation from the room. Any room,
     * a two-person chat included: a person can always leave a room (the owner's ruling, CIRISServer#1071).
     */
    suspend fun leave(nodeUrl: String, communityId: String): Unit = throw UnsupportedOperationException("leave")

    /**
     * `POST {nodeUrl}/v1/chat/{id}/messages/{attestationId}/{op}` — `supersede`
     * (with [body]), `withdraw` or `recant` (with an optional [reason] code).
     * Returns the new row's attestation id.
     */
    suspend fun revise(
        nodeUrl: String,
        communityId: String,
        attestationId: String,
        op: String,
        body: String? = null,
        reason: String? = null,
    ): String = throw UnsupportedOperationException("revise")
}

/** [ChatApi] over the real client, with the client's session. */
class ClientChatApi(private val client: CIRISApiClient) : ChatApi {
    // Without the node's word that it has the question, it is answered from the lists: right on every node.
    override suspend fun find(nodeUrl: String, contactKeyId: String): FoundChat = ClientFindChat(client) { false }.find(nodeUrl, contactKeyId)
    override suspend fun open(nodeUrl: String, contactKeyId: String): ChatCommunity =
        client.startChat(contactKeyId, nodeUrl = nodeUrl)
    override suspend fun open(nodeUrl: String, contactKeyId: String, requestId: String): ChatCommunity =
        client.startChat(contactKeyId, nodeUrl = nodeUrl, requestId = requestId)
    override suspend fun accept(nodeUrl: String, proposalId: String) { client.acceptInvite(proposalId, nodeUrl) }
    override suspend fun transcript(nodeUrl: String, communityId: String): ChatTranscript =
        client.listChatMessages(communityId, nodeUrl = nodeUrl)
    override suspend fun send(nodeUrl: String, communityId: String, body: String): SendChatMessageResult =
        client.sendChatMessage(communityId, body, nodeUrl = nodeUrl)
    override suspend fun reply(nodeUrl: String, communityId: String, body: String, replyTo: String): SendChatMessageResult =
        client.sendChatMessage(communityId, body, nodeUrl = nodeUrl, replyTo = replyTo)
    override suspend fun sendAttachment(nodeUrl: String, communityId: String, body: String, attachmentId: String): SendChatMessageResult =
        client.sendChatMessage(communityId, body, attachmentId = attachmentId, nodeUrl = nodeUrl)
    override suspend fun reveal(nodeUrl: String, communityId: String, itemId: String) =
        client.revealRoomItem(communityId, itemId, nodeUrl = nodeUrl)

    override suspend fun hide(nodeUrl: String, communityId: String, itemId: String) =
        client.hideRoomItem(communityId, itemId, nodeUrl = nodeUrl)

    override suspend fun moderateItem(nodeUrl: String, communityId: String, itemId: String, contentClass: String?) =
        client.moderateRoomItem(communityId, itemId, contentClass, nodeUrl = nodeUrl)

    override suspend fun appealItem(nodeUrl: String, communityId: String, itemId: String, grounds: String?, outcome: String?) =
        client.appealRoomItem(communityId, itemId, grounds, outcome, nodeUrl = nodeUrl)
    override suspend fun history(nodeUrl: String, communityId: String, attestationId: String): ChatMessageHistory? =
        client.getChatMessageHistory(communityId, attestationId, nodeUrl = nodeUrl)
    override suspend fun leave(nodeUrl: String, communityId: String) {
        client.leaveCommunity(communityId, nodeUrl)
    }
    override suspend fun revise(
        nodeUrl: String,
        communityId: String,
        attestationId: String,
        op: String,
        body: String?,
        reason: String?,
    ): String = client.reviseChatMessage(communityId, attestationId, op, body, reason, nodeUrl = nodeUrl)
}
