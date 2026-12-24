package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.models.federation.AddDeviceList
import ai.ciris.mobile.shared.models.federation.CloseAddDeviceResponse
import ai.ciris.mobile.shared.models.federation.ConfirmAddDeviceResponse
import ai.ciris.mobile.shared.models.federation.DenyAddDeviceResponse
import ai.ciris.mobile.shared.models.federation.OpenAddDeviceResponse

/**
 * **The approving device's half of "Add a device"** (CSD-094): the owner's routes under
 * `/v1/self/add-device`, with the client's owner session. Every non-2xx is a [NodeRefusal];
 * the client keys on its `reasonId`, never the status or the detail.
 */
interface AddDeviceOwnerApi {
    /** `POST /v1/self/add-device {seconds?}`. */
    suspend fun open(seconds: Long?): OpenAddDeviceResponse

    /** `GET /v1/self/add-device`. */
    suspend fun list(): AddDeviceList

    /** `DELETE /v1/self/add-device`. */
    suspend fun close(): CloseAddDeviceResponse

    /** `POST /v1/self/add-device/{link}/confirm`. */
    suspend fun confirm(link: Long): ConfirmAddDeviceResponse

    /** `POST /v1/self/add-device/{link}/deny`. */
    suspend fun deny(link: Long): DenyAddDeviceResponse

    /** `GET /v1/self/age`: the age band on record for the person signed in here. Null where it can't be asked. Never logged. */
    suspend fun ageOnRecord(): String? = null
}

/**
 * [AddDeviceOwnerApi] over the real client, on the node the card is showing.
 *
 * The node is a PROVIDER, read on every call: the app's view model outlives a node-profile
 * switch, and a URL captured at construction sent a confirm to the PREVIOUS node while the
 * card showed the new one (Codex, PR #189). Confirming a device on the wrong node is an act on
 * the wrong identity, so the URL is never cached here.
 */
class ClientAddDeviceOwner(
    private val client: CIRISApiClient,
    private val nodeUrl: () -> String,
) : AddDeviceOwnerApi {
    /** A fixed node: tests, and a client that cannot switch. */
    constructor(client: CIRISApiClient, nodeBaseUrl: String = CIRISApiClient.LOCAL_NODE_URL) : this(client, { nodeBaseUrl })

    override suspend fun open(seconds: Long?) = client.openAddDevice(seconds, nodeUrl())
    override suspend fun list() = client.listAddDevice(nodeUrl())
    override suspend fun close() = client.closeAddDevice(nodeUrl())
    override suspend fun confirm(link: Long) = client.confirmAddDevice(link, nodeUrl())
    override suspend fun deny(link: Long) = client.denyAddDevice(link, nodeUrl())
    override suspend fun ageOnRecord(): String? = client.getAgeSelf(nodeUrl())
}
