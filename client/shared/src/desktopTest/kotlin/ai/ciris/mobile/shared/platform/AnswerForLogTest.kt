package ai.ciris.mobile.shared.platform

import kotlin.test.Test
import kotlin.test.assertEquals

/** [answerForLog]: the reason, the field and the length, never the answer. */
class AnswerForLogTest {
    private fun says(expected: String, answer: String) = assertEquals("$expected${answer.length} characters", answerForLog(answer))

    @Test
    fun aRefusalIsSaidByItsReason() {
        says("reason_id=auth.not_signed_in error=sign in first ", """{"error":"sign in first","reason_id":"auth.not_signed_in"}""")
        says("detail=User not found ", """{"detail":"User not found"}""")
        says("kind=stopped_by_owner message=Stopped ", """{"detail":{"kind":"stopped_by_owner","message":"Stopped","since":"2026-12-24"}}""")
        says("reason_id=chat.write_failed error=no detail=disk full ", """{"error":"no","reason_id":"chat.write_failed","detail":"disk full"}""")
    }

    @Test
    fun aRefusedFormIsSaidByItsFields() = says(
        "detail=[body.admin_password: string_too_short, body.port: ?] ",
        """{"detail":[{"type":"string_too_short","loc":["body","admin_password"],"msg":"got hunter2","input":"hunter2","ctx":{"given":"hunter2"}},{"loc":["body","port"]}]}""",
    )

    @Test
    fun anythingElseIsALength() {
        for (answer in listOf("", "<html>502 for bo@example.org</html>", """["bo"]""", """{"data":{"name":"Bo"}}""", """{"access_token":"abc","error":5}""", "{\"error\":")) says("", answer)
    }

    @Test
    fun aLongSentenceIsCut() = says("detail=${"x".repeat(200)} ", """{"detail":"${"x".repeat(500)}"}""")
}
