package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.RuntimeActionDeclined
import ai.ciris.mobile.shared.models.AgentRead
import ai.ciris.mobile.shared.models.ConnectorTestDto
import ai.ciris.mobile.shared.models.agentReadOf
import kotlin.test.Test
import kotlin.test.assertEquals

/** CSD-020 "How an answer is classified": a no has its reason, and everything else leaves open whether it was done. */
class NotDoneTest {
    private val sentences = setOf("connector.in_use")

    private fun of(status: Int, body: String = "") =
        NotDone.of(AnsweredError.of("API error: HTTP $status", status, body, carriedSession = true), known = { it in sentences })

    private fun says(words: String) = """{"detail":"$words"}"""

    @Test
    fun aNoHasTheBundlesSentenceOrTheAssistantsOwnWords() {
        for ((came, says) in listOf(
            of(403, says("Requires ADMIN role")) to NotDone.Declined(NotDone.ADMIN_ONLY),
            of(423, """{"detail":{"kind":"stopped_by_owner","message":"Held"}}""") to NotDone.Declined("notice.stop.text"),
            of(401, says("Invalid session token")) to NotDone.Declined("auth.session_expired"),
            of(429) to NotDone.Declined("mobile.state_too_many_requests"),
            of(409, """{"reason_id":"connector.in_use","detail":"In use"}""") to NotDone.Declined("connector.in_use"),
            of(403, """{"reason_id":"connector.in_use","detail":"In use"}""") to NotDone.Declined("connector.in_use"),
            of(400, says("Failed to unload adapter: busy")) to NotDone.Declined(words = "Failed to unload adapter: busy"),
            of(404, says("Connector c1 not found")) to NotDone.Declined(words = "Connector c1 not found"),
            of(501, says("Not for this adapter")) to NotDone.Declined(words = "Not for this adapter"),
            of(400) to NotDone.Declined(),
            NotDone.of(RuntimeActionDeclined("Reload failed: 4711"), safe = { it.replace("4711", "****") }) to NotDone.Declined(words = "Reload failed: ****"),
            NotDone.of(RuntimeActionDeclined("")) to NotDone.Declined(),
        )) assertEquals(says, came)
    }

    @Test
    fun noAnswerIsNotANo() {
        for (e in listOf(500, 502, 503, 504, 408).map { it to says("it broke") } + listOf(404 to "", 404 to says("Not Found")))
            assertEquals(NotDone.Unknown, of(e.first, e.second), "$e")
        assertEquals(NotDone.Unknown, NotDone.of(IllegalStateException("connection reset")))
    }

    /** A connector that had left read as "This isn't available here". */
    @Test
    fun anActOnAConnectorIsToldTheSameWay() {
        fun read(status: Int, body: String) = NotDone.of(agentReadOf(status, body, ConnectorTestDto.serializer()))
        assertEquals(NotDone.Declined(words = "Connector c1 not found"), read(404, says("Connector c1 not found")))
        assertEquals(NotDone.Declined(NotDone.ADMIN_ONLY), read(403, says("Requires ADMIN role")))
        assertEquals(NotDone.Declined("notice.stop.text"), read(423, """{"detail":{"kind":"stopped_by_owner"}}"""))
        for ((status, body) in listOf(404 to "", 404 to says("Not Found"), 500 to says("locked"), 200 to "not json")) assertEquals(NotDone.Unknown, read(status, body))
        assertEquals(null, read(200, """{"data":{"connector_id":"c1","success":true,"message":"ok","latency_ms":1.0,"tested_at":"t"}}"""))
        assertEquals(NotDone.Unknown, NotDone.of(AgentRead.Failed(ReadFailure.Failed("timeout"))))
    }
}
