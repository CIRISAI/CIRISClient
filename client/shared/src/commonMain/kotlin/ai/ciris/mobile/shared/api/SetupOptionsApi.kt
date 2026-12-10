package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.models.SetupOptions
import ai.ciris.mobile.shared.models.SetupOptionsBody
import ai.ciris.mobile.shared.models.SetupOptionsWrite
import ai.ciris.mobile.shared.platform.isLoopbackUrl

/**
 * The two calls of the PRIVACY step (CSD-088 §3.1), at the NODE's URL. A seam so the view model
 * is driven by a scripted node in tests; the real one is [ClientSetupOptions].
 */
interface SetupOptionsApi {
    /** `GET /v1/setup/options`; null when it did not answer with the node's shape. */
    suspend fun read(): SetupOptions?

    /** `POST /v1/setup/options`. */
    suspend fun write(body: SetupOptionsBody): SetupOptionsWrite

    /**
     * Before the claim the node takes this write from this device only (loopback). A client pointed at a
     * node it does not run draws the step read-only and holds the answers for after the claim (CSD-088 §4.3).
     */
    val isThisDevice: Boolean
}

class ClientSetupOptions(private val client: CIRISApiClient) : SetupOptionsApi {
    override suspend fun read(): SetupOptions? = client.setupOptionsRead()
    override suspend fun write(body: SetupOptionsBody): SetupOptionsWrite = client.setupOptionsWrite(body)
    override val isThisDevice: Boolean get() = isLoopbackUrl(CIRISApiClient.LOCAL_NODE_URL)
}
