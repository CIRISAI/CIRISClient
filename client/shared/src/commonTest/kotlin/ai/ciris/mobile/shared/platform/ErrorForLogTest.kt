package ai.ciris.mobile.shared.platform

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.DeviceAuthRefused
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.RuntimeActionDeclined
import ai.ciris.mobile.shared.calls.CallRefusal
import ai.ciris.mobile.shared.viewmodels.RelayRefusal
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.http.HeadersBuilder
import io.ktor.http.Url
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.MissingFieldException
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * [errorForLog]: what failed, and nothing a person typed, wrote or is called. Each text here is one that stood in the
 * app's log, or one a library was seen to write.
 */
class ErrorForLogTest {
    private fun says(expected: String, e: Throwable) = assertEquals(expected, errorForLog(e))

    /** None of what a person typed is left, neither in the line nor in the frames beside it. */
    private fun holdsNoWord(e: Throwable) {
        val words = Regex("martha|anna|miller|tablets|EXAMPLE|s3cret|letter|berlin|eyJ", RegexOption.IGNORE_CASE)
        assertTrue(words.containsMatchIn(e.message.orEmpty()), "the case has nothing to hide: ${e.message}")
        assertEquals(null, words.find(errorForLog(e))?.value, errorForLog(e))
        assertEquals(null, words.find(framesForLog(e))?.value, framesForLog(e))
    }

    private fun answered(status: Int, body: String) = AnsweredError.of("Failed to create task: $body", status, body, carriedSession = true)

    @Test
    fun aRefusalIsItsStatusAndItsReason() {
        // A refused form comes back whole: the prompt of a scheduled task stood in the log three times.
        val form = """{"detail":[{"type":"string_too_long","loc":["body","goal_description"],"msg":"String should have at most 3000 characters","input":"ask Martha: did you take the tablets"}]}"""
        says("AnsweredError: status=422 reason_id=<none> detail=[body.goal_description: string_too_long] ${form.length} characters", answered(422, form))
        // The AI assistant's reader of a skill quotes the line it stopped at.
        val yaml = "Invalid YAML frontmatter: mapping values are not allowed here, line 2:\\n    description: ask Martha: did you take the tablets"
        val skill = """{"detail":"$yaml"}"""
        says("AnsweredError: status=400 reason_id=<none> detail=${yaml.length - 1} characters ${skill.length} characters", answered(400, skill))
        says(
            "NodeRefusal: status=409 reason_id=auth.login.ambiguous_name",
            NodeRefusal.fromBody(409, """{"error":"2 certificates answer to the name \"Martha Lang\"","reason_id":"auth.login.ambiguous_name"}"""),
        )
        says("AnsweredError: status=502 reason_id=<none> 35 characters", answered(502, "<html>Bad gateway for Martha</html>"))
    }

    /** A page reads the class of an error, so some are thrown as a plain one with the refusal behind it. */
    @Test
    fun aRefusalBehindAPlainErrorIsSaidTheSame() {
        val e = RuntimeException("add failed: 403: Martha's key", AnsweredError.of("x", 403, """{"error":"Martha's key","reason_id":"accord.touch_missing"}""", true))
        says("RuntimeException: status=403 reason_id=accord.touch_missing", e)
        assertEquals("add failed: 403: Martha's key", e.message, "the page keeps its words")
    }

    @Test
    fun aSentenceOfSomebodyElseIsItsLength() {
        says("RuntimeActionDeclined: 45 characters", RuntimeActionDeclined("Skill 'Letters to Martha' could not be loaded"))
        says("DeviceAuthRefused: 35 characters", DeviceAuthRefused("no node at https://martha.example/x"))
        says("CallRefusal: reason_id=chat.call_full", CallRefusal("chat.call_full", "Martha's call is full"))
        says("RelayRefusal: status=404 token=not_found", RelayRefusal(404, "not_found", "Martha's list is gone"))
    }

    @Test
    fun anAddressKeepsNeitherItsQueryNorAPassword() {
        // ktor says the whole address: what was searched for stood in the log after ten seconds without an answer.
        says(
            "HttpRequestTimeoutException: Request timeout has expired [url=http://localhost:8080/v1/setup/location-search?...",
            HttpRequestTimeoutException("http://localhost:8080/v1/setup/location-search?q=Martha%27s%20street%2012&limit=10", 10_000L),
        )
        holdsNoWord(HttpRequestTimeoutException("http://localhost:8080/v1/users?search=Anna Miller, Berlin&limit=20", 30_000L))
        says("IllegalStateException: unexpected end of stream on http://nas:4243/v1/x", IllegalStateException("unexpected end of stream on http://anna:s3cret@nas:4243/v1/x"))
        // The one-time ticket of a call's socket, and the status it was refused with (a call that failed there once left nothing in the log).
        says(
            "IllegalStateException: Handshake exception, expected status code 101 but was 403 (ws://localhost:8080/v1/chat/room/call/frames?...",
            IllegalStateException("Handshake exception, expected status code 101 but was 403 (ws://localhost:8080/v1/chat/room/call/frames?ticket=abcDEF-123_x&v=1)"),
        )
        // An address nobody can read is most of what its error says.
        says("URLParserException", assertFailsWith<Throwable> { Url("http://exa mple:abc/Martha?x=y") })
    }

    @Test
    fun aHeaderKeepsNoCredential() {
        holdsNoWord(assertFailsWith<Throwable> { HeadersBuilder().append("Authorization", "Bearer tok-EXAMPLE-1234567890\n") })
        says("IllegalArgumentException: Illegal header value b...", IllegalArgumentException("Illegal header value b'Bearer tok-EXAMPLE-1234567890 '"))
        says(
            "IllegalArgumentException: Unexpected char 0x0a at 18 in X-API-Key value: ...",
            IllegalArgumentException("Unexpected char 0x0a at 18 in X-API-Key value: tok-EXAMPLE-1234567890\n"),
        )
        says("IllegalStateException: could not send ... to the node", IllegalStateException("could not send Bearer tok-EXAMPLE-1234567890 to the node"))
    }

    @Test
    fun aTextNobodyCouldReadIsNotRepeated() {
        holdsNoWord(assertFailsWith<Throwable> { Json.decodeFromString<List<Double>>("Anna's flat is not JSON") })
        holdsNoWord(assertFailsWith<Throwable> { Json.decodeFromString<List<Double>>("""["Anna's flat"]""") })
        holdsNoWord(assertFailsWith<Throwable> { Json.decodeFromString<Map<String, Double>>("""{"Anna's flat":"no"}""") })
        holdsNoWord(assertFailsWith<Throwable> { Json.decodeFromString<Map<String, Map<String, Double>>>("""{"Martha":{"Anna's flat":["Berlin"]}}""") })
        // Android's reader ends with the whole text, or puts the value into the middle.
        says("IllegalStateException: Unterminated string at character 17 of ...", IllegalStateException("Unterminated string at character 17 of {\"access_token\":\"tok-EXAMPLE"))
        says(
            "IllegalStateException: Value ... of type java.lang.String cannot be converted to JSONObject",
            IllegalStateException("Value Anna's of type java.lang.String cannot be converted to JSONObject"),
        )
        // ktor, for an answer that is a proxy's page and not JSON: the status is worth keeping.
        says(
            "IllegalStateException: Expected response body of the type ... status=502",
            IllegalStateException("Expected response body of the type 'class ai.X' but was 'class io.Y'\nIn response from `http://localhost:4243/v1/x?q=Martha`\nResponse status `502 Bad Gateway`\nResponse header `ContentType: text/html`"),
        )
    }

    /** What an answer lacks is a name of the app's own, and says which part of an answer changed. */
    @OptIn(ExperimentalSerializationApi::class)
    @Test
    fun aMissingMemberIsNamed() = says(
        "MissingFieldException: Field 'lat' is required for type with serial name 'ai.ciris.mobile.shared.models.Place', but it was missing at path: $[...]",
        MissingFieldException(listOf("lat"), "Field 'lat' is required for type with serial name 'ai.ciris.mobile.shared.models.Place', but it was missing at path: $['Anna']", null),
    )

    @Test
    fun theSystemsWordsKeepNoFolderAndNoAddress() {
        says("IllegalStateException: not deleted: ...", IllegalStateException("not deleted: /home/anna/ciris/.env"))
        says("IllegalStateException: not deleted: ...", IllegalStateException("not deleted: C:/Users/anna/x"))
        says("IllegalStateException: no access: ...", IllegalStateException("no access: \\\\nas\\anna\\x"))
        says("IllegalStateException: no mail to ...", IllegalStateException("no mail to anna.miller@example.org"))
        // An iPhone, with its own quotation marks and an apostrophe behind them.
        holdsNoWord(IllegalStateException("The file \u201cLetter.pdf\u201d couldn\u2019t be opened because there is no such file."))
        holdsNoWord(IllegalStateException("Exception in http request: Error Domain=NSURLErrorDomain Code=-1004 \"Could not connect to the server.\" UserInfo={NSErrorFailingURLKey=http://localhost:4243/v1/x?q=Martha}"))
    }

    @Test
    fun theAppsOwnSentenceStays() {
        says("IllegalStateException: Connection refused", IllegalStateException("Connection refused"))
        says("RuntimeException: API error: HTTP 404", RuntimeException("API error: HTTP 404"))
        says("IllegalStateException: Couldn't open the camera", IllegalStateException("Couldn't open the camera"))
        says(
            "IllegalStateException: /v1/data/x is not served by this node (it runs without an agent)",
            IllegalStateException("/v1/data/x is not served by this node (it runs without an agent)"),
        )
        says("IllegalStateException", IllegalStateException())
    }

    /** `e(tag, message, throwable)` writes these below the line: where it came from, and never what was said there. */
    @Test
    fun framesHaveNoWords() {
        val frames = framesForLog(IllegalStateException("Martha's flat", IllegalArgumentException("Anna Miller")))
        assertTrue("IllegalStateException" in frames && "Martha" !in frames && "Anna" !in frames, frames)
        assertEquals("", framesForLog(Looping()), "an iPhone never comes back from causes that loop")
    }

    private class Looping : Exception("loop") {
        override val cause: Throwable get() = this
    }

    /** What a start that failed says is kept, on each of its lines, without what is somebody's own (CSD-080 section 1). */
    @Test
    fun theWordsOfAStartStay() = assertEquals(
        "Traceback (most recent call last):\n  File \"~/ciris/kmp_main.py\", line 12\nOSError: no answer from http://127.0.0.1:4243/v1/x?...\nsent ... for ...",
        wordsForLog(
            "Traceback (most recent call last):\n  File \"/home/anna/ciris/kmp_main.py\", line 12\nOSError: no answer from http://anna:s3cret@127.0.0.1:4243/v1/x?code=EXAMPLE\n" +
                "sent Bearer tok-EXAMPLE-1 for anna.miller@example.org",
        ),
    )

    @Test
    fun aFolderHasNoAccount() {
        assertEquals("~/ciris/logs", folderForLog("/home/anna/ciris/logs"))
        assertEquals("~/ciris", folderForLog("/Users/anna/ciris"))
        assertEquals("~\\ciris", folderForLog("C:\\Users\\Anna Miller\\ciris"))
        assertEquals("/data/data/ai.ciris.mobile/files/ciris", folderForLog("/data/data/ai.ciris.mobile/files/ciris"))
    }

    /** Before 0.8 the Server Connection page kept an address with a name and a password in it. */
    @Test
    fun noLineHasAPasswordInAnAddress() {
        assertEquals("[getState] GET http://nas:4243/v1/system/state", lineForLog("[getState] GET http://anna:s3cret@nas:4243/v1/system/state"))
        for (line in listOf("GET http://nas:4243/v1/contacts/a@b", "to anna@nas", "[x] 5 @ http://nas:4243")) assertEquals(line, lineForLog(line))
    }
}
