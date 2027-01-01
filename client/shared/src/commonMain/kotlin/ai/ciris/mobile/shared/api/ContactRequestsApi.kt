package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.models.chat.unprovenPairRooms
import ai.ciris.mobile.shared.models.federation.AddContactResponse
import ai.ciris.mobile.shared.models.federation.ContactRequest
import ai.ciris.mobile.shared.models.federation.ContactRequestIgnoreAnswer
import ai.ciris.mobile.shared.models.federation.ContactRequestList
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * What People asks a node about contact requests (CSD-109). An interface of
 * its own, like [ContactsApi], so the view model is driven by a fake in tests.
 * Every call names the [nodeUrl] it goes to. Refusals throw [NodeRefusal].
 */
interface ContactRequestsApi {
    /** `GET {nodeUrl}/v1/contacts/requests`. */
    suspend fun list(nodeUrl: String): ContactRequestList

    /** The entry's own `accept` route: `POST {nodeUrl}/v1/contacts {key_id}` (CSD-005's add). */
    suspend fun accept(nodeUrl: String, request: ContactRequest): AddContactResponse

    /** `POST {nodeUrl}/v1/contacts/requests/{grant_attestation_id}/ignore`. */
    suspend fun ignore(nodeUrl: String, grantAttestationId: String): ContactRequestIgnoreAnswer

    /**
     * [accept] under the attempt's [requestId]; with [connect] the node also sends the request to chat and keeps it
     * (`connect_request: true`), as the add does.
     */
    suspend fun accept(nodeUrl: String, request: ContactRequest, requestId: String, connect: Boolean): AddContactResponse =
        accept(nodeUrl, request)

    /** `GET {nodeUrl}/v1/self/invites`: the two-person invitations whose sender this node did not prove. */
    suspend fun unproven(nodeUrl: String): List<ai.ciris.mobile.shared.models.federation.InboxInvite> = emptyList()

    /**
     * `POST {nodeUrl}/v1/self/invites/{proposal_id}/{accept,decline}`: the one door an unproven invitation is answered
     * by. `POST /v1/chat` names the person it claims to be from, so it is never used for one.
     */
    suspend fun answerUnproven(nodeUrl: String, proposalId: String, accept: Boolean): Unit = throw UnsupportedOperationException("answerUnproven")

    /** `DELETE {nodeUrl}/v1/contacts/requests/{grant_attestation_id}/ignore`. */
    suspend fun unignore(nodeUrl: String, grantAttestationId: String): ContactRequestIgnoreAnswer

    // ── However many ask (CSD-109 section 2.3): only on a device that names `contacts:requests_paged` ──

    /** `GET {nodeUrl}/v1/contacts/requests?limit=`, with `&ignored=true` for the ignored ones: the last [limit] to arrive. */
    suspend fun page(nodeUrl: String, limit: Int, ignored: Boolean = false): ContactRequestList = list(nodeUrl)

    /** `POST {nodeUrl}/v1/contacts/requests/ignore-all {up_to}`: every request up to that one. One that came after it stays. */
    suspend fun ignoreAll(nodeUrl: String, upTo: String): ai.ciris.mobile.shared.models.federation.ContactRequestsForAll =
        throw UnsupportedOperationException("ignore-all is not served")

    /** `DELETE {nodeUrl}/v1/contacts/requests/ignore-all`: those come back. Who was ignored by itself stays ignored. */
    suspend fun unignoreAll(nodeUrl: String): ai.ciris.mobile.shared.models.federation.ContactRequestsForAll =
        throw UnsupportedOperationException("ignore-all is not served")

    /** `GET {nodeUrl}/v1/contacts/requests/settings`. Null for a word this app does not know. */
    suspend fun whoMayAsk(nodeUrl: String): ai.ciris.mobile.shared.models.federation.WhoMayAsk? = null

    /** `PUT {nodeUrl}/v1/contacts/requests/settings {who_may_ask}`: what the device holds after it. */
    suspend fun setWhoMayAsk(nodeUrl: String, who: ai.ciris.mobile.shared.models.federation.WhoMayAsk): ai.ciris.mobile.shared.models.federation.WhoMayAsk? =
        throw UnsupportedOperationException("the setting is not served")
}

/** The add route an `accept` may name. Anything else is refused locally, never sent. */
internal const val CONTACT_REQUEST_ACCEPT_PATH = "/v1/contacts"

/**
 * The key an entry's `accept` route adds: its body's `key_id`, else the
 * requester's. Null when the route is not `POST /v1/contacts` — the client
 * sends the server's own body, but only to the one route this card names.
 */
fun acceptKeyOf(request: ContactRequest): String? {
    val route = request.accept
    if (route != null && (!route.method.equals("POST", ignoreCase = true) || route.path != CONTACT_REQUEST_ACCEPT_PATH)) {
        return null
    }
    val fromBody = (route?.body?.get("key_id") as? JsonPrimitive)?.contentOrNull
    return fromBody?.takeIf { it.isNotBlank() } ?: request.requesterKeyId.takeIf { it.isNotBlank() }
}

/** [ContactRequestsApi] over the real client, with the client's session. */
class ClientContactRequestsApi(private val client: CIRISApiClient) : ContactRequestsApi {
    override suspend fun list(nodeUrl: String): ContactRequestList = client.listContactRequests(nodeUrl)

    override suspend fun accept(nodeUrl: String, request: ContactRequest): AddContactResponse = send(nodeUrl, request, null, false)

    override suspend fun accept(nodeUrl: String, request: ContactRequest, requestId: String, connect: Boolean): AddContactResponse =
        send(nodeUrl, request, requestId, connect)

    private suspend fun send(nodeUrl: String, request: ContactRequest, requestId: String?, connect: Boolean): AddContactResponse {
        val key = acceptKeyOf(request)
            ?: throw IllegalStateException(
                "accept route ${request.accept?.method} ${request.accept?.path} is not POST $CONTACT_REQUEST_ACCEPT_PATH; not sent"
            )
        return client.addContact(key, nodeUrl = nodeUrl, requestId = requestId, connectRequest = connect)
    }

    override suspend fun unproven(nodeUrl: String) = client.listMyInvites(nodeUrl).unprovenPairRooms

    override suspend fun answerUnproven(nodeUrl: String, proposalId: String, accept: Boolean) {
        if (accept) client.acceptInvite(proposalId, nodeUrl) else client.declineInvite(proposalId, nodeUrl)
    }

    override suspend fun ignore(nodeUrl: String, grantAttestationId: String): ContactRequestIgnoreAnswer =
        client.ignoreContactRequest(grantAttestationId, nodeUrl)

    override suspend fun unignore(nodeUrl: String, grantAttestationId: String): ContactRequestIgnoreAnswer =
        client.unignoreContactRequest(grantAttestationId, nodeUrl)

    override suspend fun page(nodeUrl: String, limit: Int, ignored: Boolean) = client.pageContactRequests(limit, ignored, nodeUrl)
    override suspend fun ignoreAll(nodeUrl: String, upTo: String) = client.ignoreAllContactRequests(upTo, nodeUrl)
    override suspend fun unignoreAll(nodeUrl: String) = client.unignoreAllContactRequests(nodeUrl)
    override suspend fun whoMayAsk(nodeUrl: String) = client.getWhoMayAsk(nodeUrl)
    override suspend fun setWhoMayAsk(nodeUrl: String, who: ai.ciris.mobile.shared.models.federation.WhoMayAsk) = client.putWhoMayAsk(who, nodeUrl)
}
