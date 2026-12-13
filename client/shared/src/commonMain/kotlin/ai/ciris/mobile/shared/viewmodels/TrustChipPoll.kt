package ai.ciris.mobile.shared.viewmodels

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull

/**
 * **The trust chip's one reader** (CIRISClient#456).
 *
 * The chip states a fact about this install, so it draws only what a read answered. The loop that read it used to
 * take a read that FAILED for "nothing is pending" and stop: after two `/v1/system/verify-status` timeouts nothing
 * asked for the device attestation again, and the level stayed where the node had left it for the session. Now:
 *
 *  - a read that failed is [TrustStatus] not loaded, which the chip draws as not read ("…"), never as a level;
 *  - the loop never stops: it reads every [PENDING_MS] while an attestation is pending, every [SETTLED_MS] once
 *    the level is settled, and after a failed read backs off from [RETRY_BASE_MS], doubling to [SETTLED_MS];
 *  - [readNow] cuts the wait short (the screen opening, the app coming back to the foreground, an attestation
 *    that just finished) and starts the back-off over.
 */
internal class TrustChipPoll(
    private val read: suspend () -> VerifyStatusResponse,
    private val publish: (TrustStatus) -> Unit,
    /** A read that answered with the level still pending: the place the device attestation is asked for. */
    private val onPending: (TrustStatus) -> Unit = {},
    private val log: (String) -> Unit = {},
) {
    companion object {
        const val PENDING_MS = 5_000L
        const val SETTLED_MS = 60_000L
        const val RETRY_BASE_MS = 5_000L

        /** What one read says to the chip. A read that did not answer carries no level at all. */
        fun statusFrom(read: VerifyStatusResponse?): TrustStatus =
            if (read == null || !read.loaded) TrustStatus()
            else TrustStatus(
                maxLevel = read.maxLevel,
                isLoaded = true,
                keyStatus = read.keyStatus,
                attestationStatus = read.attestationStatus,
                levelPending = read.levelPending,
            )

        /** How long until the next read. [failures] counts the failed reads in a row, this one included. */
        fun nextDelayMs(status: TrustStatus, failures: Int): Long = when {
            !status.isLoaded -> (RETRY_BASE_MS shl (failures - 1).coerceIn(0, 10)).coerceAtMost(SETTLED_MS)
            status.levelPending -> PENDING_MS
            else -> SETTLED_MS
        }
    }

    private val wake = Channel<Unit>(Channel.CONFLATED)

    /** Read as soon as the read under way (if any) is done, and start the back-off over. */
    fun readNow() {
        wake.trySend(Unit)
    }

    /** Runs until cancelled. No answer ends it. */
    suspend fun run(initialDelayMs: Long = 0L) {
        if (initialDelayMs > 0) waitOrWoken(initialDelayMs)
        var failures = 0
        while (true) {
            // A wake that arrived before this read is answered by it.
            wake.tryReceive()
            val answer = try {
                read()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            val status = statusFrom(answer)
            publish(status)
            if (status.isLoaded) {
                failures = 0
                if (status.levelPending) onPending(status)
            } else {
                failures++
                log("the trust read did not answer (${answer?.error ?: "no answer"}); read $failures in a row, asking again")
            }
            if (waitOrWoken(nextDelayMs(status, failures))) failures = 0
        }
    }

    /** True when [readNow] ended the wait. */
    private suspend fun waitOrWoken(ms: Long): Boolean = withTimeoutOrNull(ms) { wake.receive() } != null
}
