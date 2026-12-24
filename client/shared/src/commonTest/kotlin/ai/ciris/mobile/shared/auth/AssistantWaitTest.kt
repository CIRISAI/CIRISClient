package ai.ciris.mobile.shared.auth

import ai.ciris.mobile.shared.localization.Words
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * After a sign-in, until the AI assistant works (CSD-081, the sign-in's progress). The line under the spinner was made
 * of the state's wire name, "Agent: WAKEUP", and of a sentence in English for an assistant without a model.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AssistantWaitTest {
    private val waiting = Words("mobile.status_waiting_agent")
    private fun state(word: String) = Words("mobile.status_agent_state", named = mapOf("state" to "mobile.interact_state_$word"))

    @Test
    fun itEndsWhenTheAssistantWorks() = runTest {
        val states = ArrayDeque(listOf("WAKEUP", "WAKEUP", "WORK", "never asked"))
        val said = mutableListOf<Words>()
        waitUntilAssistantWorks({ false }, { states.removeFirst() }) { said += it }
        assertEquals(listOf(waiting, state("wakeup"), state("wakeup")), said)
        assertEquals(listOf("never asked"), states.toList())
        assertEquals(400L, currentTime)
    }

    @Test
    fun anAssistantWithoutAModelIsNotWaitedFor() = runTest {
        val said = mutableListOf<Words>()
        waitUntilAssistantWorks({ true }, { error("not asked") }) { said += it }
        assertEquals(listOf(waiting), said)
        assertEquals(0L, currentTime)
    }

    @Test
    fun aReadThatFailsIsWaitedOutAndTheWaitHasAnEnd() = runTest {
        val said = mutableListOf<Words>()
        waitUntilAssistantWorks({ error("no answer") }, { error("no answer") }, asks = 5) { said += it }
        assertEquals(listOf(waiting) + List(5) { Words("mobile.status_connecting") }, said)
        assertEquals(1_000L, currentTime)
    }

    @Test
    fun aStateWithoutAWordHereIsNotDrawnByItsWireName() {
        assertEquals(state("dream"), waitingInState(" dream "))
        for (name in listOf("BOOTING", "", null)) assertEquals(waiting, waitingInState(name), "$name")
    }
}
