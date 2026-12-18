package ai.ciris.mobile.shared.calls.media

import kotlin.math.exp
import kotlin.math.log10

/*
 * Noise suppression for the desktop microphone, where Java Sound has none.
 *
 * Android (NoiseSuppressor), iOS (voice processing I/O) and the browser
 * (getUserMedia noiseSuppression) use the platform's. A desktop call without
 * one sends the fan, the room and the laptop's own hiss at full level whenever
 * nobody is talking.
 *
 * It is written here from the published methods, not ported from a library:
 *
 *  - The noise in each frequency bin is tracked by speech presence probability
 *    (Gerkmann & Hendriks, "Unbiased MMSE-based noise power estimation with low
 *    complexity and low tracking delay", IEEE TASLP 2012): a bin that is
 *    probably speech leaves the estimate alone, a bin that is probably noise
 *    moves it.
 *  - That test alone takes four seconds to believe a noise that came on (measured
 *    here, 20 dB up), because the new noise looks like speech to it. So the
 *    estimate is also never allowed below the least the bin has been over the
 *    last one to two seconds: speech lets every bin fall back to the room that
 *    often, a fan does not (Martin's minimum statistics, IEEE TSAP 2001, used
 *    here only as that floor).
 *  - The gain is Wiener's, from the "decision-directed" a priori signal to noise
 *    ratio (Ephraim & Malah, IEEE TASSP 1984). That ratio is mostly the last
 *    block's result, so a bin of noise that happens to be loud for one block does
 *    not open: no isolated tones flickering in the residue ("musical noise").
 *    Its one-block lag dulls the starts of words, so the gain is then worked out
 *    a second time from the first answer applied to this block (Plapous, Marro &
 *    Scalart's two-step refinement, IEEE TASLP 2006).
 *  - The gain never goes below [FLOOR]: the noise is turned down, not gated out,
 *    so what is left sounds like the same room, only further away.
 *
 * It has no transform of its own. It is given the power spectrum the residual
 * echo suppressor already has (960 points, 50 Hz a bin, square-root Hann at 50%
 * overlap) and returns a gain per bin, which that suppressor applies with its
 * own: no second delay, and the noise is measured before echo suppression, so
 * the estimate does not fall every time the far end talks and rise again after
 * (the noise would come back for a second after every sentence).
 *
 * What it does not do. A noise that is not steady (typing, a door, a dog,
 * another voice) passes, because nothing here knows what a voice is. A steady
 * sound held longer than one to two seconds (a held note, a test tone) is taken
 * for noise and turned down, as with every suppressor of this kind. And a voice
 * in noise nearly as loud as itself comes out thinner: where the noise is above
 * the voice in a bin, that bin goes (NoiseSuppressorTest prints the figures).
 */
internal class NoiseSuppressor(private val n: Int = AEC_BLOCK) {
    private val size = 2 * n

    /** The noise's power per bin, 0..n (the spectrum of a real signal mirrors above n). */
    private val noise = DoubleArray(n + 1)
    /** Last block's estimated speech power over noise power, the decision-directed memory. */
    private val prior = DoubleArray(n + 1)
    /** The bin's power lightly smoothed, and its least value in this stretch and the one before. */
    private val smooth = DoubleArray(n + 1)
    private val leastNow = DoubleArray(n + 1) { Double.MAX_VALUE }
    private val leastBefore = DoubleArray(n + 1) { Double.MAX_VALUE }
    private val gain = DoubleArray(size) { 1.0 }
    private var blocks = 0L

    /** Sums over the report window: the noise at the microphone, and what the gain left of it. */
    private var windowNoise = 0.0
    private var windowLeft = 0.0
    private var windowBlocks = 0L

    fun reset() {
        noise.fill(0.0); prior.fill(0.0); smooth.fill(0.0); gain.fill(1.0)
        leastNow.fill(Double.MAX_VALUE); leastBefore.fill(Double.MAX_VALUE)
        blocks = 0; windowNoise = 0.0; windowLeft = 0.0; windowBlocks = 0
    }

    /**
     * One block: [power] is |FFT|² of the windowed signal, [size] bins. Returns the
     * gain per bin (amplitude, [FLOOR]..1), valid until the next call. A block
     * that is not [counted] is suppressed like any other and left out of [report].
     */
    fun gains(power: DoubleArray, counted: Boolean = true): DoubleArray {
        blocks++
        if (blocks <= LEARN_BLOCKS) {
            // The first tenth of a second is taken as the room: nobody is in the call yet.
            for (k in 0..n) {
                noise[k] += (power[k] - noise[k]) / blocks
                smooth[k] = noise[k]
            }
            return gain
        }
        val sinceLearned = blocks - LEARN_BLOCKS
        if (sinceLearned % LEAST_BLOCKS == 0L) {
            leastNow.copyInto(leastBefore)
            leastNow.fill(Double.MAX_VALUE)
        }
        var sumNoise = 0.0
        var sumLeft = 0.0
        for (k in 0..n) {
            val p = power[k]
            // Speech presence, with the fixed 15 dB prior of the paper.
            val post = minOf(p / (noise[k] + TINY), MAX_POST) // a posteriori SNR
            val present = 1.0 / (1.0 + (1.0 + PRIOR_SNR) * exp(-post * PRIOR_SNR / (1.0 + PRIOR_SNR)))
            noise[k] = NOISE_SMOOTH * noise[k] + (1 - NOISE_SMOOTH) * (present * noise[k] + (1 - present) * p)
            // The floor under the estimate: the least this bin has been lately.
            smooth[k] = LEAST_SMOOTH * smooth[k] + (1 - LEAST_SMOOTH) * p
            if (smooth[k] < leastNow[k]) leastNow[k] = smooth[k]
            if (sinceLearned >= LEAST_BLOCKS) {
                val least = if (leastNow[k] < leastBefore[k]) leastNow[k] else leastBefore[k]
                if (noise[k] < least) noise[k] = least
            }

            // Wiener gain from the decision-directed a priori SNR, then once more from
            // that gain on this block.
            val postNow = minOf(p / (noise[k] + TINY), MAX_POST)
            var snr = DD * prior[k] + (1 - DD) * maxOf(postNow - 1.0, 0.0)
            if (snr < MIN_SNR) snr = MIN_SNR
            var g = snr / (1.0 + snr)
            val second = g * g * postNow
            g = second / (1.0 + second)
            if (g < FLOOR) g = FLOOR
            prior[k] = g * g * postNow
            gain[k] = g
            if (k in 1 until n) gain[size - k] = g
            val weight = if (k == 0 || k == n) 1.0 else 2.0
            sumNoise += weight * noise[k]
            sumLeft += weight * g * g * noise[k]
        }
        if (counted) {
            windowNoise += sumNoise
            windowLeft += sumLeft
            windowBlocks++
        }
        return gain
    }

    /** The gain of bin [k] at the last block, for tests. */
    internal fun gainAt(k: Int) = gain[k]

    /**
     * The noise at the microphone over the window since the last call, in dBFS
     * (root mean square against full scale), and how many dB of it the gain took
     * off. Null before anything was measured, when the microphone gave pure
     * silence, or when the speaker played through the whole window. Clears the window.
     */
    fun report(): Pair<Double, Double>? {
        val b = windowBlocks
        val total = windowNoise
        val left = windowLeft
        windowNoise = 0.0; windowLeft = 0.0; windowBlocks = 0
        if (b == 0L || total <= 0.0 || left <= 0.0) return null
        // Parseval, with the window's energy (n for a square-root Hann of 2n points).
        val meanSquare = READS_LOW * total / b / (size.toDouble() * n)
        return 10 * log10(meanSquare / (FULL_SCALE * FULL_SCALE)) to 10 * log10(total / left)
    }

    internal companion object {
        /**
         * -15 dB: the most a bin is turned down. SpeexDSP's default and WebRTC's
         * "high" are the same figure. Lower sounds cleaner in a pause and costs the
         * quiet ends of words; this is where the two cross for a voice call.
         */
        const val FLOOR = 0.1778
        const val FLOOR_DB = 15.0
        /** 100 ms. */
        const val LEARN_BLOCKS = 10
        /** 15 dB, the a priori SNR the presence test assumes when speech is there. */
        val PRIOR_SNR = Math.pow(10.0, 1.5)
        /** The paper's 0.8 at a 16 ms hop, for this 10 ms hop. */
        const val NOISE_SMOOTH = 0.87
        /**
         * One second a stretch, so the least is over the last one to two seconds: a
         * vowel held a second is still a vowel, and a fan that came on is noise
         * within about two (measured: 2.0 s to 10 dB of reduction, 20 dB up).
         */
        const val LEAST_BLOCKS = 100
        const val LEAST_SMOOTH = 0.8
        /** The decision-directed weight on the past (Ephraim & Malah's 0.98). */
        const val DD = 0.98
        /** -25 dB, the least a priori SNR (Cappé 1994): below the floor, so it only bounds the memory. */
        const val MIN_SNR = 0.00316
        const val MAX_POST = 1000.0
        /**
         * The estimate reads 1.0 dB low in steady noise, because the loudest blocks
         * of the noise itself are taken for speech and left out (measured: -51.0 for
         * white noise at -50.0 dBFS). The reported floor is corrected by it; the
         * gain is not, since a larger estimate costs the voice (measured: amplitude
         * kept 0.90 against 0.92, noise 15 dB below a voice).
         */
        const val READS_LOW = 1.26
        const val TINY = 1e-3
        const val FULL_SCALE = 32768.0
    }
}
