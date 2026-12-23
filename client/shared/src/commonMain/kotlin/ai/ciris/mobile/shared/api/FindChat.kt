package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.models.federation.InboxInvite
import ai.ciris.mobile.shared.models.federation.oneChatOf
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Whether there is a chat with a person (CSD-110 section 2.0). Asking founds nothing and invites nobody. */
enum class ChatWithPerson {
    /** There is one, and both are in it. */
    CHAT,

    /** This person asked, and the other has not answered. Its room is there. */
    WAITING_FOR_THEM,

    /** This person said yes to their invitation, and the seat is on its way. Its room is known. */
    ACCEPTED,

    /** This person's own room is there and no invitation of theirs stands: it ran out, or none ever went. They may invite again. */
    INVITATION_ENDED,

    /** The other person asked, and this one has not answered. */
    INVITED_BY_THEM,

    /** The node read what it holds, and there is none. Only this may lead to offering to start one. */
    NONE,

    /** This device is still getting the person's chats from their other device: there may be one it has not seen. */
    GETTING_CHATS,

    /** There is a room of theirs, and the node is still checking who is in it: neither a chat to open nor none. */
    WAITING_FOR_DETAILS,

    /** Nobody could say. Never read as [NONE]. */
    NOT_KNOWN,
}

/** Only after these may the person be asked whether to start one. */
val ChatWithPerson.mayStart: Boolean get() = this == ChatWithPerson.NONE || this == ChatWithPerson.INVITATION_ENDED

/** `catching_up` (0.7.8: pending, CIRISServer): this device is getting the person's rows from another of their devices. */
@Serializable
data class CatchingUp(
    val from: String? = null,
    val since: String? = null,
    /** Rows came in the last seconds. */
    @SerialName("still_receiving") val stillReceiving: Boolean = false,
    /** False: the other device does not answer. */
    val reachable: Boolean = true,
)

data class FoundChat(
    val state: ChatWithPerson,
    val communityId: String? = null,
    val catchingUp: CatchingUp? = null,
)

/** Asks whether there is a chat with a person. NEVER FOUNDS: `create: true` is not reachable from here. */
fun interface FindChat {
    suspend fun find(nodeUrl: String, contactKeyId: String): FoundChat
}

/** The answer of `POST /v1/chat {"create": false}`. */
@Serializable
data class FindChatAnswer(
    val state: String? = null,
    @SerialName("community_id") val communityId: String? = null,
    @SerialName("already_member") val alreadyMember: Boolean = false,
    @SerialName("catching_up") val catchingUp: CatchingUp? = null,
    val proven: Boolean? = null,
    @SerialName("invitation_stands") val invitationStands: Boolean? = null,
) {
    fun found(): FoundChat {
        val id = communityId?.takeIf { it.isNotBlank() }
        val said = when (state) {
            "chat" -> ChatWithPerson.CHAT.takeIf { id != null }
            "waiting_for_them" -> (if (invitationStands == false) ChatWithPerson.INVITATION_ENDED else ChatWithPerson.WAITING_FOR_THEM).takeIf { id != null }
            "accepted" -> ChatWithPerson.ACCEPTED.takeIf { id != null }
            // One whose sender nobody proved is not theirs (CSD-109): it must not keep this person from reaching the real one.
            "invited_by_them" -> if (proven == false) ChatWithPerson.NONE else ChatWithPerson.INVITED_BY_THEM
            "waiting_for_details" -> ChatWithPerson.WAITING_FOR_DETAILS
            "none" -> ChatWithPerson.NONE
            "getting_chats" -> ChatWithPerson.GETTING_CHATS
            else -> null
        }
        // A word this app does not know, or a chat with no room, is not "none".
        return FoundChat(said ?: ChatWithPerson.NOT_KNOWN, id.takeIf { said != ChatWithPerson.NONE }, catchingUp)
    }
}

/**
 * The same question to a node without `chat:find`, answered from the lists it serves. "None" needs every list to have
 * answered and the contact's own row to say it (`chat_started: false`): a room list alone is the rooms this device has
 * so far, not proof that there is no other.
 */
fun findInLists(contactKeyId: String, rooms: List<CommunityRoom>, contacts: List<Contact>, invites: List<InboxInvite>): FoundChat {
    val contact = contacts.firstOrNull { it.keyId == contactKeyId }
    val theirs = rooms.filter { r ->
        !r.unfinishedChat && r.inviterProven == true &&
            ((r.isPair && r.chatWith == contactKeyId) || (contact != null && contact.chatCommunityId.isNotBlank() && r.communityId == contact.chatCommunityId))
    }
    val one = oneChatOf(theirs, contact?.chatCommunityId.orEmpty())
    if (one != null && one.peopleCount >= CommunityRoom.TWO_PEOPLE) return FoundChat(ChatWithPerson.CHAT, one.communityId)
    // `superseded` is not read: a node old enough to be asked this way also set it for a person who had started over.
    invites.sortedBy { it.superseded }.firstOrNull { it.isPairRoom && it.chatWith == contactKeyId }
        ?.let { return FoundChat(ChatWithPerson.INVITED_BY_THEM, it.groupId) }
    if (one != null) return FoundChat(ChatWithPerson.WAITING_FOR_THEM, one.communityId)
    return FoundChat(if (contact?.chatStarted == false) ChatWithPerson.NONE else ChatWithPerson.NOT_KNOWN)
}

/** [FindChat] over the real client. [asks] is whether the node names `Capability.CHAT_FIND`, read at each ask. */
class ClientFindChat(private val client: CIRISApiClient, private val asks: () -> Boolean) : FindChat {
    override suspend fun find(nodeUrl: String, contactKeyId: String): FoundChat = try {
        if (asks()) client.findChat(contactKeyId, nodeUrl).found()
        else findInLists(
            contactKeyId,
            client.listCommunities(nodeUrl).communities,
            client.listContacts(nodeUrl).contacts,
            client.listMyInvites(nodeUrl).invites,
        )
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        ai.ciris.mobile.shared.platform.PlatformLogger.i("FindChat", "not known: ${(e as? NodeRefusal)?.let { "${it.statusCode} ${it.reasonId}" } ?: e::class.simpleName}")
        FoundChat(ChatWithPerson.NOT_KNOWN)
    }
}
