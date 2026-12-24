package ai.ciris.mobile.shared.api

import io.ktor.client.engine.cio.CIO
import kotlinx.coroutines.runBlocking
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The AI assistant gives a provider 30 s for its list of models, and a person's own server as long for a check. Neither
 * request named a limit, so each engine's own ended it: 10 s on Android, 15 s on a computer, and "That didn't work" was said
 * of an answer that was still coming (CSD-021 `check`). Here the engine's own limit is 300 ms and the answer takes longer.
 */
class ProviderCheckTimeoutTest {
    private val agent = ScriptedAssistant()

    @AfterTest fun stop() = agent.close()

    /** The answer to [what], given after three times the engine's own limit. */
    private fun answersLate(what: String, body: String) {
        val held = CountDownLatch(1)
        agent.answer(what, body, held = held)
        thread(isDaemon = true) { Thread.sleep(900); held.countDown() }
    }

    private fun client() = CIRISApiClient(agent.url, "tok", CIO.create { requestTimeout = 300 })

    @Test fun the_wait_is_longer_than_the_ai_assistants() {
        assertTrue(PROVIDER_CHECK_TIMEOUT_MS > AGENT_PROVIDER_WAIT_MS)
    }

    @Test fun a_list_of_models_outlasts_the_engines_own_limit() = runBlocking {
        answersLate(
            "POST /v1/setup/list-models",
            """{"data":{"provider":"openrouter","models":[{"id":"m-1","display_name":"M 1"}],"total_count":1,"source":"live","error":null}}""",
        )
        val listed = client().listModels(provider = "openrouter", apiKey = "k", baseUrl = null)
        assertEquals("live" to listOf("m-1"), listed.source to listed.models.map { it.id })
    }

    @Test fun a_check_of_a_key_outlasts_it_too() = runBlocking {
        answersLate("POST /v1/setup/validate-llm", """{"data":{"valid":true,"message":"Connection successful","error":null}}""")
        val checked = client().validateLlmConfiguration(provider = "local", apiKey = "k", baseUrl = "http://10.0.0.2:11434/v1", model = "m")
        assertEquals(true to true, checked.answered to checked.valid)
    }
}
