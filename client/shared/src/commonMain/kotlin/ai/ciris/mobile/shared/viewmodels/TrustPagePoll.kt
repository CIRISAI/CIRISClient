package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.platform.PollPace
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull

/**
 * **The trust page's one reader, while the page is open** (CSD-052, CIRISClient#638).
 *
 * It reads as the page opens and again while the answer says a check is still waiting: every 5 s for a minute, then
 * doubling to every 60 s ([TrustChipPoll]'s pace). Any other answer ends it until the person asks. Leaving the page
 * cancels it. A read that failed is asked again where there is an AI assistant (its answer says "not finished yet" by
 * failing, CIRISAgent 3.1), and where the answer before it was still waiting.
 */
internal class TrustPagePoll(
    private val read: suspend (refresh: Boolean) -> VerifyStatusResponse,
    private val nodeOnly: () -> Boolean,
    private val publish: (VerifyStatusResponse) -> Unit,
    /** Before the mode is probed the answer may be the wrong one of the two, so the page reads again. */
    private val modeKnown: () -> Boolean = { true },
) {
    companion object {
        /** A check the page is waiting for: this device's, the AI assistant's, or its level. */
        fun waiting(answer: VerifyStatusResponse, nodeOnly: Boolean): Boolean =
            answer.manifest?.state == SoftwareState.WAITING.wire ||
                (!nodeOnly && (answer.agentManifest?.state == SoftwareState.WAITING.wire ||
                    answer.levelPending || answer.attestationNotRunYet))

        /** The wait before read number [waitingReads] + 1 of a row that is still waiting. */
        fun paceMs(waitingReads: Int): Long =
            TrustChipPoll.nextDelayMs(TrustStatus(isLoaded = true, levelPending = true), 0, waitingReads)
    }

    private val asked = Channel<Boolean>(Channel.CONFLATED)

    /** The person asked. [refresh] asks the device to check again; it starts at most one check a minute. */
    fun ask(refresh: Boolean) {
        asked.trySend(refresh)
    }

    /** Runs until cancelled. */
    suspend fun run() {
        var refresh = false
        var waitingReads = 0
        var wasWaiting = false
        while (true) {
            val pace = PollPace()
            val answer = read(refresh)
            // Asked while this read was out: the next one is the one to draw.
            val askedMeanwhile = asked.tryReceive().getOrNull()
            if (askedMeanwhile != null) {
                refresh = askedMeanwhile
                waitingReads = 0
                continue
            }
            publish(answer)
            if (answer.loaded) wasWaiting = waiting(answer, nodeOnly())
            val again = !modeKnown() || wasWaiting || (!answer.loaded && !nodeOnly())
            var pressed: Boolean? = null
            // Counted from the answer, and as long as that answer took where it was longer (CIRISClient#647).
            if (again) pace.pause(paceMs(++waitingReads)) { wait -> pressed = withTimeoutOrNull(wait) { asked.receive() } }
            else pressed = asked.receive()
            if (pressed != null) waitingReads = 0
            refresh = pressed == true
        }
    }
}
