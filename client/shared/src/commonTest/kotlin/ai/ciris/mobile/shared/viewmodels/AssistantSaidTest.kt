package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.RuntimeActionDeclined
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** What a write to the AI assistant came to (CSD-015, CSD-021): a no and no answer are told apart, and never by a status. */
class AssistantSaidTest {
    private fun answered(status: Int, body: String) = AssistantSaid.of(AnsweredError.of("API error: HTTP $status", status, body, carriedSession = true))

    @Test
    fun aNoIsDeclinedWithItsOwnReason() {
        assertEquals(AssistantSaid.Declined("Provider 'a' already exists"), answered(409, """{"detail":"Provider 'a' already exists"}"""))
        assertEquals(AssistantSaid.Declined("Provider 'a' not found"), answered(404, """{"detail":"Provider 'a' not found"}"""))
        assertEquals(AssistantSaid.Declined("Still answering."), AssistantSaid.of(RuntimeActionDeclined("Still answering.")), "a 200 whose success is false")
        assertEquals(AssistantSaid.Declined(null), AssistantSaid.of(RuntimeActionDeclined("")), "and one that gives no reason has none")
    }

    /** The sentence the bundle has for a reason travels apart from the AI assistant's own English, for a page that draws only the first. */
    @Test
    fun aReasonWithASentenceOfItsOwnIsNamed() {
        assertEquals("auth.not_the_owner", assertIs<AssistantSaid.Declined>(answered(403, """{"detail":"Insufficient permissions."}""")).reasonKey)
        assertEquals("notice.stop.text", assertIs<AssistantSaid.Declined>(answered(423, """{"detail":{"kind":"stopped_by_owner"}}""")).reasonKey)
        assertEquals(null, assertIs<AssistantSaid.Declined>(answered(404, """{"detail":"Imported skill 'a' not found"}""")).reasonKey)
    }

    /** It may have been done: a 5xx comes after the write too, and a bare 404 is this device with no assistant behind it. */
    @Test
    fun whatDoesNotSayIsNotANo() {
        assertEquals(AssistantSaid.Unknown, answered(500, """{"detail":"boom"}"""))
        assertEquals(AssistantSaid.Unknown, answered(503, """{"detail":"LLM bus not available"}"""))
        assertEquals(AssistantSaid.Unknown, answered(404, """{"detail":"Not Found"}"""))
        assertEquals(AssistantSaid.Unknown, answered(404, ""))
        assertEquals(AssistantSaid.Unknown, answered(408, """{"detail":"slow"}"""))
        assertEquals(AssistantSaid.Unknown, AssistantSaid.of(RuntimeException("connection reset")))
    }
}
