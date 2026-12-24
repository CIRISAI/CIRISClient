package ai.ciris.mobile.shared.auth

import ai.ciris.mobile.shared.localization.Words
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** The words for a state of the AI assistant. It names its states in English, on the wire. */
private val STATE_WORDS = mapOf(
    "WAKEUP" to "mobile.interact_state_wakeup",
    "WORK" to "mobile.interact_state_work",
    "PLAY" to "mobile.interact_state_play",
    "SOLITUDE" to "mobile.interact_state_solitude",
    "DREAM" to "mobile.interact_state_dream",
    "SHUTDOWN" to "mobile.interact_state_shutdown",
)

/** What is said while the AI assistant is in [state]. One without words here, or none, is only waited for. */
fun waitingInState(state: String?): Words = when (val word = STATE_WORDS[state?.trim()?.uppercase()]) {
    null -> Words("mobile.status_waiting_agent")
    else -> Words("mobile.status_agent_state", named = mapOf("state" to word))
}

/**
 * After a sign-in on a device with an AI assistant: until the assistant works, for up to [asks] × [pauseMs]. It goes on
 * after that too: the wait is a courtesy, not a condition.
 *
 * @param withoutModel the AI assistant runs without a model ("degraded"). It then never reaches WORK, so there is
 *   nothing to wait for; home says what is missing.
 */
suspend fun waitUntilAssistantWorks(
    withoutModel: suspend () -> Boolean,
    state: suspend () -> String?,
    asks: Int = 150,
    pauseMs: Long = 200,
    say: (Words) -> Unit,
) {
    say(Words("mobile.status_waiting_agent"))
    if (answered(withoutModel) == true) return
    repeat(asks) {
        val now = answered { state().orEmpty() }
        if (now?.trim()?.uppercase() == "WORK") return
        say(if (now == null) Words("mobile.status_connecting") else waitingInState(now))
        delay(pauseMs)
    }
}

/** What [ask] answered, or null when nothing did. */
private suspend fun <T : Any> answered(ask: suspend () -> T): T? = try {
    ask()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}
