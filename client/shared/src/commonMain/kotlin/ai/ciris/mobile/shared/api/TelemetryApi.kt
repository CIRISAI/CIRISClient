package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.models.ExportDestination
import ai.ciris.mobile.shared.models.ExportDestinationCreate
import ai.ciris.mobile.shared.models.ExportDestinationUpdate
import ai.ciris.mobile.shared.models.TelemetryResponse
import ai.ciris.mobile.shared.models.TestResult

/**
 * The two READS the Telemetry card draws from (CSD-030), the overview and the
 * export destinations, and what it does to a destination. Every one of them
 * throws what the answer was, so a no and no answer can be told apart.
 *
 * An interface of its own, like [ContactsApi] and [PeeringApi], so
 * `TelemetryViewModel` can be driven by a fake — the failed-read state the
 * card must publish is then asserted on directly, not awaited against a stub
 * server on a clock (the 15 s `awaitThat` in `HonestStatesTest` timed out on
 * CI twice, #98 and #122) — and so the calls stay statically traceable for
 * `packaging/check_csd_routes.py`, which follows an interface to its
 * implementor and on to the client method.
 *
 * A served 404 throws with the status in the message, as the client does, so
 * `ReadFailure.of` reads it as "not on this node".
 */
interface TelemetryApi {
    /** `GET /v1/telemetry/overview`. */
    suspend fun overview(): TelemetryResponse

    /** `GET /v1/telemetry/export/destinations`. */
    suspend fun exportDestinations(): List<ExportDestination>

    /** `POST /v1/telemetry/export/destinations`. */
    suspend fun createDestination(destination: ExportDestinationCreate)

    /** `PUT /v1/telemetry/export/destinations/{id}`: only what [update] names; [clearCredential] drops the stored credential. */
    suspend fun updateDestination(id: String, update: ExportDestinationUpdate, clearCredential: Boolean)

    /** `DELETE /v1/telemetry/export/destinations/{id}`. */
    suspend fun deleteDestination(id: String)

    /** `POST /v1/telemetry/export/destinations/{id}/test`: what the endpoint did, as the AI assistant saw it. */
    suspend fun testDestination(id: String): TestResult
}

/** [TelemetryApi] over the real client, with the client's session. */
class ClientTelemetryApi(private val client: CIRISApiClient) : TelemetryApi {
    override suspend fun overview(): TelemetryResponse = client.getTelemetry()
    override suspend fun exportDestinations(): List<ExportDestination> = client.getExportDestinations()
    override suspend fun createDestination(destination: ExportDestinationCreate) { client.createExportDestination(destination) }
    override suspend fun updateDestination(id: String, update: ExportDestinationUpdate, clearCredential: Boolean) {
        client.updateExportDestination(id, update, clearCredential)
    }
    override suspend fun deleteDestination(id: String) = client.deleteExportDestination(id)
    override suspend fun testDestination(id: String): TestResult = client.testExportDestination(id)
}
