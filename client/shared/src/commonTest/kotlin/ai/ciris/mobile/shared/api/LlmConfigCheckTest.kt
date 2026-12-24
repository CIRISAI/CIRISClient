package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.viewmodels.ModelInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** CSD-021 `check`: what an answered model list says of the key and of the models (`setup/llm_validation.py`, 3.1.1). */
class LlmConfigCheckTest {
    private fun check(source: String, models: Int, error: String? = null) = llmConfigCheckOf(
        CIRISApiClient.ModelListResult(List(models) { ModelInfo("m$it", "M$it") }, source, error),
    )

    @Test
    fun aLiveListIsProofOfTheKey() {
        val it = check("live", 2)
        assertEquals(CheckState.OK to CheckState.OK, it.key to it.models)
    }

    /** CSD-021 `no-models-drawn-as-failed`: the provider answered, and offers nothing to this key. */
    @Test
    fun aLiveListWithNothingInItIsAnAnswer() {
        val it = check("live", 0)
        assertEquals(CheckState.OK to CheckState.NONE, it.key to it.models)
        assertEquals("mobile.llm_check_models_none", it.modelsMessage)
    }

    @Test
    fun aSavedListSaysThatItIsSaved() {
        val it = check("static", 3, "Live query timed out after 5s. Showing cached model data.")
        assertEquals(CheckState.UNKNOWN to CheckState.DEGRADED, it.key to it.models)
        assertNull(it.keyMessage, "a provider that wasn't reached said nothing of the key")
        assertEquals("mobile.setup_agent_models_cached", it.modelsMessage)
    }

    @Test
    fun aRefusedKeyIsSaidOfTheKey() {
        for (said in listOf(
            "Live query failed: AuthenticationError: Error code: 401 - {'error': {'message': 'Incorrect API key provided: sk-ab***yz'}}. Showing cached model data.",
            "Live query failed: ClientError: 400 INVALID_ARGUMENT. API key not valid. Please pass a valid API key.. Showing cached model data.",
            "Invalid API key format",
        )) {
            val withSaved = check("static", 2, said)
            assertEquals(CheckState.FAILED to CheckState.DEGRADED, withSaved.key to withSaved.models, said)
            val withNone = check("static", 0, said)
            assertEquals(CheckState.FAILED to CheckState.UNKNOWN, withNone.key to withNone.models, said)
            assertNull(withNone.modelsMessage, "one fault, said once")
        }
    }

    @Test
    fun noListAndNoReasonIsAFailedQuestion() {
        val it = check("static", 0, "Live query failed: APIConnectionError: Connection error.. Showing cached model data.")
        assertEquals(CheckState.UNKNOWN to CheckState.FAILED, it.key to it.models)
        assertNotNull(it.modelsMessage)
    }

    /** What a provider says of a key can quote the key: none of it is kept, so none of it can be drawn or logged. */
    @Test
    fun noWordOfTheProvidersIsKept() {
        for (source in listOf("live", "static")) for (n in 0..1) {
            val it = check(source, n, "Live query failed: AuthenticationError: Incorrect API key provided: sk-ab***yz")
            assertTrue(listOfNotNull(it.keyMessage, it.modelsMessage).all { key -> key.startsWith("mobile.") }, "$it")
        }
    }
}
