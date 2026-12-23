package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.models.federation.ConnectRequest

/** The requests a node keeps (`contacts:connect-request`; 0.7.7: pending, CIRISServer). Refusals throw [NodeRefusal]. */
interface ConnectRequestsApi {
    /** `GET {nodeUrl}/v1/contacts/connect-requests`. */
    suspend fun list(nodeUrl: String): List<ConnectRequest>

    /** `POST {nodeUrl}/v1/contacts/connect-requests/{request_id}/try`: try now. */
    suspend fun tryNow(nodeUrl: String, requestId: String)

    /** `DELETE {nodeUrl}/v1/contacts/connect-requests/{request_id}`. An invitation a mail node already has is not called back. */
    suspend fun cancel(nodeUrl: String, requestId: String)
}

/** [ConnectRequestsApi] over the real client, with the client's session. */
class ClientConnectRequestsApi(private val client: CIRISApiClient) : ConnectRequestsApi {
    override suspend fun list(nodeUrl: String) = client.listConnectRequests(nodeUrl)
    override suspend fun tryNow(nodeUrl: String, requestId: String) = client.tryConnectRequest(requestId, nodeUrl)
    override suspend fun cancel(nodeUrl: String, requestId: String) = client.cancelConnectRequest(requestId, nodeUrl)
}
