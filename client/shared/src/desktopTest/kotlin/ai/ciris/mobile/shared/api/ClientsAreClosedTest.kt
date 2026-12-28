package ai.ciris.mobile.shared.api

import io.ktor.client.engine.HttpClientEngineBase
import io.ktor.client.engine.HttpClientEngineCapability
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.engine.callContext
import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpProtocolVersion
import io.ktor.http.HttpStatusCode
import io.ktor.util.date.GMTDate
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.InternalAPI
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * EVERY CLIENT THAT IS MADE IS CLOSED. Each one brings an engine of its own, with threads and connections, and nothing takes
 * it back but its `close()`. The health read made one every 30 s and never closed it, and a desktop app that had been up for four
 * days held about 19,000 open connections.
 */
class ClientsAreClosedTest {
    @AfterTest fun tearDown() {
        AgentRateGovernor.clock = { kotlinx.datetime.Clock.System.now().toEpochMilliseconds() }
        runBlocking { AgentRateGovernor.resetForTests() }
    }

    /** Answers in turn: well, with an error, with something that is no JSON, with no data, and not at all. */
    private class Answers(private val on: CoroutineDispatcher, private val well: String) {
        var asked = 0
        val engine = object : HttpClientEngineBase("answers-in-turn") {
            override val config = HttpClientEngineConfig()
            override val dispatcher: CoroutineDispatcher get() = on
            override val supportedCapabilities: Set<HttpClientEngineCapability<*>> = setOf(HttpTimeoutCapability)

            @OptIn(InternalAPI::class)
            override suspend fun execute(data: HttpRequestData): HttpResponseData {
                val turn = asked++ % 5
                if (turn == 4) throw java.io.IOException("connection refused")
                val body = when (turn) { 1 -> """{"detail":"down"}"""; 2 -> "<html>no"; 3 -> """{"data":null}"""; else -> well }
                return HttpResponseData(
                    if (turn == 1) HttpStatusCode.ServiceUnavailable else HttpStatusCode.OK, GMTDate(),
                    Headers.build { append(HttpHeaders.ContentType, "application/json") },
                    HttpProtocolVersion.HTTP_1_1, ByteReadChannel(body.encodeToByteArray()), callContext(),
                )
            }
        }

        /** A client's job is a child of its engine's, and `close()` completes it. An engine that was handed in is not closed itself, so that would tell nothing. */
        fun open() = engine.coroutineContext.job.children.count { it.isActive }
    }

    private fun leavesNoneOpen(times: Int, well: String, ask: suspend CIRISApiClient.() -> Unit) = runTest {
        AgentRateGovernor.clock = { testScheduler.currentTime }
        AgentRateGovernor.resetForTests()
        val answers = Answers(StandardTestDispatcher(testScheduler), well)
        val client = CIRISApiClient("http://127.0.0.1:4243", "tok", answers.engine)
        val before = answers.open()
        var good = 0
        repeat(times) { if (runCatching { client.ask() }.isSuccess) good++ }
        testScheduler.advanceUntilIdle()
        assertTrue(answers.asked >= times, "${answers.asked} of $times went out")
        assertTrue(good > 0, "none was answered well: the test shows only failures")
        assertEquals(0, answers.open() - before, "clients left open after $times reads, $good of them answered well")
    }

    @Test fun theHealthReadLeavesNoClientOpenHoweverItEnds() =
        leavesNoneOpen(50, """{"data":{"status":"ok","cognitive_state":"work"}}""") { getSystemHealth() }

    @Test fun hostedServicesOffAndOnLeaveNoClientOpen() {
        leavesNoneOpen(10, """{"data":{"disabled":true}}""") { disableCirisServices() }
        leavesNoneOpen(10, """{"data":{"disabled":false}}""") { enableCirisServices() }
    }

    @Test fun theCountriesLeaveNoClientOpen() =
        leavesNoneOpen(10, """{"countries":[],"count":0}""") { getCountries() }

    // ── the source: one that is made and not closed is seen before it runs ──

    private data class Made(val by: String, val closed: Boolean, val inFinally: Boolean)

    /** Every client made inside a function of [source], and what that function does with it. */
    private fun madeIn(source: String): List<Made> {
        val lines = source.lines()
        fun indent(l: String) = l.length - l.trimStart().length
        return lines.mapIndexedNotNull { i, line ->
            val code = line.substringBefore("//")
            if (!MAKES.containsMatchIn(code) || line.trimStart().startsWith("*") || FUNCTION.containsMatchIn(code)) return@mapIndexedNotNull null
            val head = (i downTo 0).first { FUNCTION.containsMatchIn(lines[it]) && indent(lines[it]) < indent(line) }
            val by = Regex("""fun .*?(\w+)\(""").find(lines[head])?.groupValues?.get(1) ?: lines[head].trim()
            if (by in MAKERS) return@mapIndexedNotNull null // it hands the client to the function that asked
            val name = Regex("""val (\w+)(: \S+)? = """).find(code)?.groupValues?.get(1) ?: return@mapIndexedNotNull Made(by, closed = false, inFinally = false)
            val end = (i until lines.size).first { lines[it] == " ".repeat(indent(lines[head])) + "}" }
            val body = lines.subList(i, end).joinToString("\n")
            Made(by, "$name.close()" in body, Regex("""finally\s*\{[^}]*\b$name\.close\(\)""").containsMatchIn(body))
        }
    }

    private val source = File("src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt").readText()

    @Test fun everyFunctionThatMakesAClientClosesIt() {
        val made = madeIn(source)
        assertTrue(made.size > 200, "${made.size} clients found: the scan no longer reads this file")
        assertEquals(emptyList(), made.filterNot { it.closed }.map { it.by }, "these make a client and never close it")
        // One not closed in a `finally` stays open when the request fails. The list may only get shorter.
        assertEquals(CLOSED_ONLY_WHEN_ANSWERED, made.filter { it.closed && !it.inFinally }.map { it.by }.toSortedSet(), "closed, and not in a `finally`")
    }

    @Test fun theScanSeesOneThatIsNotClosed() {
        val at = source.indexOf("suspend fun getSystemHealth(")
        val close = source.indexOf(" finally {\n            client.close()\n        }", at)
        assertTrue(at > 0 && close > at && close < source.indexOf("\n    }\n", at), "getSystemHealth is not written as this test takes it apart")
        val asItWas = source.removeRange(close, close + " finally {\n            client.close()\n        }".length)
        assertEquals(listOf("getSystemHealth"), madeIn(asItWas).filterNot { it.closed }.map { it.by })
    }

    private companion object {
        val MAKERS = setOf("agentHttpClient", "federationHttpClient")
        val MAKES = Regex("""\b(agentHttpClient|federationHttpClient|HttpClient)\s*[({]""")
        val FUNCTION = Regex("""^\s*(\w+ )*fun """)

        val CLOSED_ONLY_WHEN_ANSWERED = sortedSetOf(
            "openSocket", // the open socket keeps it and closes it at its own end; a failed one closes it at once
            "addLlmProvider", "appleAuth", "cancelScheduledTask", "createEnvironmentItem", "createScheduledTask",
            "deleteEnvironmentItem", "deleteImportedSkill", "deleteLlmProvider", "deleteProvider", "discoverLocalLlmServers",
            "getCirisServicesStatus", "getContextEnrichment", "getGraphData", "getLlmBusStatus", "getLlmConfig",
            "getLlmProviders", "getLoadableAdapters", "getPlayIntegrityNonce", "getScheduledTasks", "getSchedulerStats",
            "getTools", "getWAStatus", "importSkill", "listImportedSkills", "listModels", "previewSkillImport",
            "queryEnvironmentItems", "reportPlayIntegrityFailed", "resetLlmCircuitBreaker", "startLocalLlmServer",
            "updateLlmCircuitBreakerConfig", "updateLlmConfig", "updateLlmDistributionStrategy", "updateLlmProviderPriority",
            "validateSkill", "verifyPlayIntegrity",
        )
    }
}
