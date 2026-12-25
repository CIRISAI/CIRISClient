package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.platform.answerForLog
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
 *  - a read that failed is [TrustStatus] not loaded, which the chip draws as not read ("…"), never as a level. So is
 *    this device's answer for itself, all there is beside an AI assistant before 3.1: the level in it is not the
 *    assistant's, and the trust page draws none of it either (CSD-052);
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

        /** What one read says to the chip. A read the AI assistant did not answer carries no level at all. */
        fun statusFrom(read: VerifyStatusResponse?): TrustStatus =
            if (read == null || !read.loaded || read.deviceAnswer) TrustStatus()
            else TrustStatus(
                maxLevel = read.maxLevel,
                isLoaded = true,
                keyStatus = read.keyStatus,
                attestationStatus = read.attestationStatus,
                levelPending = read.levelPending,
            )

        /**
         * How many reads in a row may answer "pending" at [PENDING_MS] (one minute's worth) before the pace
         * slows. A phone reported the level pending for a whole session (CIRISClient#476): at 5 s for good,
         * that one chip spent twelve of the thirty background requests a minute the agent allows.
         */
        const val PENDING_FAST_READS = 12

        /**
         * How long until the next read. [failures] counts the failed reads in a row, this one included;
         * [pendingReads] the reads in a row that answered with the level pending, this one included.
         */
        fun nextDelayMs(status: TrustStatus, failures: Int, pendingReads: Int = 0): Long = when {
            !status.isLoaded -> (RETRY_BASE_MS shl (failures - 1).coerceIn(0, 10)).coerceAtMost(SETTLED_MS)
            status.levelPending ->
                (PENDING_MS shl (pendingReads - PENDING_FAST_READS).coerceIn(0, 10)).coerceAtMost(SETTLED_MS)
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
        var pendingReads = 0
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
                if (status.levelPending) {
                    pendingReads++
                    onPending(status)
                } else {
                    pendingReads = 0
                }
            } else {
                failures++
                log("the trust read did not answer (${answer?.let { answerForLog(it.error.orEmpty()) } ?: "no answer"}); read $failures in a row, asking again")
            }
            if (waitOrWoken(nextDelayMs(status, failures, pendingReads))) {
                failures = 0
                pendingReads = 0
            }
        }
    }

    /** True when [readNow] ended the wait. */
    private suspend fun waitOrWoken(ms: Long): Boolean = withTimeoutOrNull(ms) { wake.receive() } != null
}

/**
 * **When the device attestation is asked for** (CIRISClient#476).
 *
 * The level stays pending until the device attests (Play Integrity on Android). It used to be asked for once
 * per process: an ask that failed, or whose answer never came back, was the last one, and the level stayed
 * pending for the session. Now a read that answers "pending" asks at once the first time, and again while the
 * level is still pending: [FIRST_RETRY_MS] after the ask before, doubling to [MAX_RETRY_MS] (each ask costs
 * the host a provider call, so a level that never settles is asked about seven times in the first hour and
 * hourly after). A level that settles starts it over. Nothing the person does waits on any of it.
 */
internal class DeviceAttestationAsk(private val clock: () -> Long) {
    companion object {
        const val FIRST_RETRY_MS = 60_000L
        const val MAX_RETRY_MS = 3_600_000L

        /** How long after ask number [asks] (1 is the first) the next one may go. */
        fun retryAfterMs(asks: Int): Long = (FIRST_RETRY_MS shl (asks - 1).coerceIn(0, 10)).coerceAtMost(MAX_RETRY_MS)
    }

    private var asks = 0
    private var lastAskMs = 0L

    /** A read answered with the level pending. True when the device attestation is to be asked for now. */
    fun dueOnPending(): Boolean {
        val now = clock()
        if (asks > 0 && now - lastAskMs < retryAfterMs(asks)) return false
        asks++
        lastAskMs = now
        return true
    }

    /** A read answered with the level settled: the next pending level is asked about at once. */
    fun settled() {
        asks = 0
    }
}
