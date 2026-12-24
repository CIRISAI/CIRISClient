package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.hostedOffAfterwards
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * CSD-021: LLMSettings turned a failed `GET /v1/system/adapters` or
 * `GET /v1/system/llm/providers` into an empty list, so "the agent has none"
 * and "the client could not ask" rendered the same sentence; and it said the
 * first before either was asked at all (`empty-before-answer`).
 */
class LlmSettingsReadStateTest {

    @Test
    fun aFailedReadIsAnErrorNotAnEmptyList() {
        val failed = LlmRead.Failed(ReadFailure.Failed("HTTP 503"))
        assertEquals("error", failed.stateWord())
        assertNull(failed.answer())
    }

    @Test
    fun anAnsweredEmptyReadIsEmpty() {
        assertEquals("empty", LlmRead.Ok(emptyList<String>()).stateWord())
    }

    @Test
    fun aPopulatedReadIsPopulated() {
        assertEquals("populated", LlmRead.Ok(listOf("a")).stateWord())
        assertEquals("populated", LlmRead.Ok(false).stateWord(), "an answer that is no list is there or it isn't")
    }

    @Test
    fun beforeAnAnswerNothingIsSaidOfWhatThereIs() {
        assertEquals("idle", LlmRead.Idle.stateWord())
        assertEquals("loading", LlmRead.Loading.stateWord())
        assertNull(LlmRead.Loading.answer())
    }

    /** `services_registered` as the agent fills it: the service's name and its capabilities, or one name for all handlers. */
    @Test
    fun anAdapterBringsAModelWhenItRegistersTheLlmService() {
        assertTrue(bringsModel(listOf("LLM", "call_llm_structured")))
        assertTrue(bringsModel(listOf("global:llm:MobileLocalLLMService")))
        assertFalse(bringsModel(listOf("TOOL", "global:tool:WeatherService")))
        assertFalse(bringsModel(emptyList()))
        assertFalse(bringsModel(listOf("global:tool:SmallmodelHelper")), "a name that only holds the letters is another service")
    }

    /** Turning hosted AI off: "you can turn it back on" is said only to an owner who can (CIRISClient#389). */
    @Test
    fun onlyAnOwnerWhoCanTurnItOnAgainIsToldSo() {
        assertEquals("mobile.llm_settings_disable_ciris_reversible", hostedOffAfterwards(HostedAiOffer.OFFERED))
        assertEquals("mobile.setup_agent_hosted_absent", hostedOffAfterwards(HostedAiOffer.LOCAL_OWNER))
        assertNull(hostedOffAfterwards(HostedAiOffer.UNKNOWN))
    }
}
