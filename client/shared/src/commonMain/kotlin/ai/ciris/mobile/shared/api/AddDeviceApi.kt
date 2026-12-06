package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.models.federation.AddDeviceProgress
import ai.ciris.mobile.shared.models.federation.ClaimedSessionGrant

/**
 * **The new device's half of "Add a device"** (CSD-093, CIRISServer 0.6 `e06b8e71`
 * `src/add_device.rs`): every call goes to THIS device's own node over loopback, with no
 * session, because first run has none.
 *
 * An interface so the wizard's view model is driven by a fake in tests; the real one is
 * [ClientAddDeviceSetup]. Every non-2xx is a [NodeRefusal].
 */
interface AddDeviceSetupApi {
    /**
     * `POST /v1/setup/add-device {code, label?, device_class}`: 202 `{state: "dialling", …}` plus
     * `session_pickup`, a credential held in memory only (it collects this device's owner session once).
     */
    suspend fun startSix(code: String, label: String?, deviceClass: String): AddDeviceProgress =
        throw UnsupportedOperationException("startSix is not provided")

    /** `GET /v1/setup/add-device`. */
    suspend fun status(): AddDeviceProgress

    /**
     * `POST /v1/setup/add-device/session {pickup}`: once, within 15 minutes of the seat, only while the
     * progress says `session: "waiting"`. The body is what `/v1/auth/login` answers.
     */
    suspend fun collectAddDeviceSession(pickup: String): ClaimedSessionGrant =
        throw UnsupportedOperationException("collectAddDeviceSession is not provided")

    /**
     * `DELETE /v1/setup/add-device`: stop this device's request. It tells the other device nothing
     * (`cancel_join`): that device keeps listing the code until it expires or its person denies it.
     */
    suspend fun cancel(): AddDeviceProgress

    // ---- Retired with 0.5: the claim PIN and `complete`. Left as refusing defaults only so test
    // doubles written against the old interface still compile; nothing in the app calls them.
    @Deprecated("0.5 is retired: a 0.6 node answers a bare 404") suspend fun start(contact: String, label: String?): AddDeviceProgress =
        throw UnsupportedOperationException("0.5 add-device is retired")
    @Deprecated("0.5 is retired: /v1/setup/add-device/complete is gone") suspend fun complete(ownerUsername: String? = null, ownerPassword: String? = null): AddDeviceProgress =
        throw UnsupportedOperationException("0.5 add-device is retired")
    @Deprecated("0.5 is retired: the pickup replaces the claim PIN") suspend fun collectSession(claimPin: String): ClaimedSessionGrant =
        throw UnsupportedOperationException("0.5 add-device is retired")
}

/** [AddDeviceSetupApi] over the real client, on the LOCAL node. */
class ClientAddDeviceSetup(private val client: CIRISApiClient) : AddDeviceSetupApi {
    override suspend fun startSix(code: String, label: String?, deviceClass: String) =
        client.addDeviceStartSix(code, label, deviceClass, CIRISApiClient.LOCAL_NODE_URL)
    override suspend fun status() = client.addDeviceStatus(CIRISApiClient.LOCAL_NODE_URL)
    override suspend fun collectAddDeviceSession(pickup: String) =
        client.collectAddDeviceSession(pickup, CIRISApiClient.LOCAL_NODE_URL)
    override suspend fun cancel() = client.addDeviceCancel(CIRISApiClient.LOCAL_NODE_URL)
}
