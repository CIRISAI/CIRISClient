package ai.ciris.mobile.shared.backend

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.datetime.Clock

/**
 * A RESTART SOMEONE ASKED FOR HOLDS THE SUPERVISOR BACK (CIRISClient#643).
 *
 * Start over, Erase everything and a restart from the connection screen stop CIRIS on purpose and start it again.
 * [BackendSupervisor] saw the stop as a death and started a node of its own beside the one being started: two nodes in
 * one home, one on the API port and one on the mesh port. While this is held it neither judges nor revives.
 *
 * Held BEFORE the act that stops CIRIS, because the node ends itself a moment after it answers a reset. Released when
 * the start that follows has ended, well or badly, or when the act did not happen. It ends by itself after
 * [LONGEST_MS]: a flow that was given up halfway must not leave the app without its supervisor.
 *
 * A Stop is not a restart: what a person stopped on the connection screen stays stopped ([stop]) until they start it
 * again there, or with the banner's Try again ([BackendSupervisor.retryNow]) (CSD-084).
 */
object BackendHold {
    const val LONGEST_MS = 180_000L

    private const val NEVER = Long.MAX_VALUE

    private val until = MutableStateFlow(0L)

    /** A person stopped CIRIS on this device: held without an end of its own. */
    fun stop() { until.value = NEVER }

    val stoppedByPerson: Boolean get() = until.value == NEVER

    fun hold(nowMs: Long = nowMs()) { until.value = nowMs + LONGEST_MS }

    fun release() { until.value = 0L }

    fun active(nowMs: Long = nowMs()): Boolean = nowMs < until.value

    private fun nowMs(): Long = Clock.System.now().toEpochMilliseconds()
}
