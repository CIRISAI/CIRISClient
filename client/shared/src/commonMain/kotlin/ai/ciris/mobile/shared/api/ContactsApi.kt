package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.models.federation.AddContactResponse
import ai.ciris.mobile.shared.models.federation.AnnounceOwnershipResponse
import ai.ciris.mobile.shared.models.federation.ContactCodeResponse
import ai.ciris.mobile.shared.models.federation.ContactListResponse
import ai.ciris.mobile.shared.models.federation.FederationPeerListResponse
import ai.ciris.mobile.shared.models.federation.InviteAnswer
import ai.ciris.mobile.shared.models.federation.InviteInbox

/**
 * What the People screen asks a node (CSD-005, CSD-092).
 *
 * An interface of its own, like [SelfDevicesApi], so the view model can be
 * driven by a fake in tests and no test touches whatever is listening on the
 * local node's port. The calls that name a [nodeUrl] take it from the caller,
 * which is what lets a test see WHERE a call went.
 *
 * Refusals throw [NodeRefusal] with the server's id.
 */
interface ContactsApi {
    /** `GET {nodeUrl}/v1/contacts` — the node's, like every other People call (CSD-005). */
    suspend fun listContacts(nodeUrl: String): ContactListResponse

    /** `GET /v1/federation/peers` — the picker's known identities. */
    suspend fun listPeers(): FederationPeerListResponse

    /**
     * `GET {nodeUrl}/v1/communities`: the rooms this person is in, read for the contacts whose row did
     * not say whether their chat is open (CIRISClient#372). A seam that reads none answers none.
     */
    suspend fun listRooms(nodeUrl: String): List<ai.ciris.mobile.shared.models.federation.CommunityRoom> = emptyList()

    /**
     * `GET {nodeUrl}/v1/notes`, read for `self_rooms` only: which listed room is the notes room a 0.6 node keeps
     * (CSD-005 `notes`, CIRISServer#1027). A node that names none (0.5 answers one `room`) answers that one or none.
     */
    suspend fun notesRooms(nodeUrl: String): List<String> = emptyList()

    /** `PUT {nodeUrl}/v1/contacts/{key_id}/name {display_name}`: the owner's own label for a person; null clears it (#380). */
    suspend fun setContactName(nodeUrl: String, keyId: String, name: String?): Unit =
        throw UnsupportedOperationException("setContactName")

    /** `POST {nodeUrl}/v1/contacts {key_id}` — a fed-ID or a contact code. */
    suspend fun addContact(nodeUrl: String, keyId: String): AddContactResponse

    /** [addContact], carrying the attempt's [requestId] so both sides' logs can be read together. */
    suspend fun addContact(nodeUrl: String, keyId: String, requestId: String): AddContactResponse = addContact(nodeUrl, keyId)

    /** [addContact] with `connect_request: true`: the node also sends the request and keeps it. */
    suspend fun addAndConnect(nodeUrl: String, keyId: String, requestId: String): AddContactResponse = addContact(nodeUrl, keyId, requestId)

    /** `GET {nodeUrl}/v1/self/contact-code?nodes=` — null = every announced device. */
    suspend fun contactCode(nodeUrl: String, nodes: String?): ContactCodeResponse

    /** `POST {nodeUrl}/v1/federation/announce` — make THIS device reachable. */
    suspend fun announceThisDevice(nodeUrl: String): AnnounceOwnershipResponse

    /**
     * Whether this device is among the ones its owner made known: asked after an announce that got no answer
     * (`GET {nodeUrl}/v1/federation/people/{fed_id}/nodes`). Throws when that can't be read: not known, never a no.
     */
    suspend fun thisDeviceIsAnnounced(nodeUrl: String): Boolean =
        throw UnsupportedOperationException("thisDeviceIsAnnounced")

    /**
     * `GET {nodeUrl}/v1/self/invites` (0.5.218) — the invitations waiting for
     * this person, of which People shows the PAIR-ROOM ones on their contact's
     * row (CSD-005, CSD-091). The same client method as CSD-106's hubs
     * (`listMyInvites`). Defaulted so a fake that does not care answers
     * "none"; the real client reads the node.
     */
    suspend fun pairRoomInvites(nodeUrl: String): InviteInbox = InviteInbox()

    /**
     * `POST {nodeUrl}/v1/self/invites/{proposal_id}/decline` — the person's own
     * signed decline, through the ONE client method for it (CSD-106's
     * `declineInvite`): a pair room's decline and a household's are one act.
     */
    suspend fun declinePairRoomInvite(nodeUrl: String, proposalId: String): InviteAnswer =
        throw UnsupportedOperationException("declinePairRoomInvite")
}

/** [ContactsApi] over the real client, with the client's session. */
class ClientContactsApi(private val client: CIRISApiClient) : ContactsApi {
    override suspend fun listContacts(nodeUrl: String): ContactListResponse = client.listContacts(nodeUrl)
    override suspend fun listPeers(): FederationPeerListResponse = client.listFederationPeers()
    override suspend fun listRooms(nodeUrl: String) = client.listCommunities(nodeUrl).communities
    override suspend fun notesRooms(nodeUrl: String): List<String> = client.readNotes(nodeUrl).selfRooms
    override suspend fun setContactName(nodeUrl: String, keyId: String, name: String?) = client.putContactName(keyId, name, nodeUrl)
    override suspend fun addContact(nodeUrl: String, keyId: String): AddContactResponse =
        client.addContact(keyId, nodeUrl = nodeUrl)
    override suspend fun addContact(nodeUrl: String, keyId: String, requestId: String): AddContactResponse =
        client.addContact(keyId, nodeUrl = nodeUrl, requestId = requestId)
    override suspend fun addAndConnect(nodeUrl: String, keyId: String, requestId: String): AddContactResponse =
        client.addContact(keyId, nodeUrl = nodeUrl, requestId = requestId, connectRequest = true)
    override suspend fun contactCode(nodeUrl: String, nodes: String?): ContactCodeResponse =
        client.getContactCode(nodes, nodeUrl = nodeUrl)
    override suspend fun announceThisDevice(nodeUrl: String): AnnounceOwnershipResponse =
        client.announceOwnership(localNodeUrl = nodeUrl)
    override suspend fun thisDeviceIsAnnounced(nodeUrl: String): Boolean {
        val own = client.getOwnedNodes(nodeUrl)
        val owner = own.owner ?: throw IllegalStateException("this device names no owner")
        val here = own.nodes.firstOrNull { it.isSelf }?.keyId ?: throw IllegalStateException("this device is not on its own list")
        return here in client.getAnnouncedNodes(owner, nodeUrl)
    }
    override suspend fun pairRoomInvites(nodeUrl: String): InviteInbox =
        client.listMyInvites(nodeUrl)
    override suspend fun declinePairRoomInvite(nodeUrl: String, proposalId: String): InviteAnswer =
        client.declineInvite(proposalId, nodeUrl)
}
