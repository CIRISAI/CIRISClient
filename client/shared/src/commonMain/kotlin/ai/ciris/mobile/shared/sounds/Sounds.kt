package ai.ciris.mobile.shared.sounds

import ai.ciris.mobile.shared.calls.RingPattern
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

/** How one tone begins and ends. */
sealed interface Shape {
    /** 20 ms in and out, so it does not click on or off. Today's ring. */
    data object Edge : Shape

    /** Struck: there in 5 ms, then dying away, down to about a third after each [tauMs]. */
    data class Decay(val tauMs: Int) : Shape

    /** Rising and falling over its whole length, with no edge at all. */
    data object Swell : Shape
}

/** One tone of a sound: from [startMs] for [ms], the sine waves in [hz] together (frequency to its share), at most [peak] of 32767. */
data class Tone(val startMs: Int, val ms: Int, val hz: List<Pair<Double, Double>>, val shape: Shape, val peak: Int)

/**
 * A sound as numbers, the same on every platform, as [RingPattern] is: nothing is recorded and no file comes from
 * anywhere else (CSD-155). A ring repeats every [cycleMs]; a message's sound is played once ([cycleMs] 0).
 */
data class Sound(val name: String, val tones: List<Tone>, val cycleMs: Int = 0) {
    /** How long it is played once: the cycle of a ring, the end of the last tone of a sound that does not repeat. */
    val lengthMs: Int get() = if (cycleMs > 0) cycleMs else tones.maxOf { it.startMs + it.ms }

    /** `count` samples starting at sample `from` (16-bit mono at [Sounds.SAMPLE_RATE]). A ring repeats; another sound is quiet after its end. */
    fun samples(from: Long, count: Int): ShortArray {
        val cycle = Sounds.SAMPLE_RATE.toLong() * cycleMs / 1000
        return ShortArray(count) { i ->
            val at = if (cycle > 0) (from + i) % cycle else from + i
            var v = 0.0
            for (tone in tones) v += tone.at(at)
            v.roundToInt().coerceIn(-32767, 32767).toShort()
        }
    }

    private fun Tone.at(at: Long): Double {
        val start = Sounds.SAMPLE_RATE.toLong() * startMs / 1000
        val length = Sounds.SAMPLE_RATE.toLong() * ms / 1000
        val into = at - start
        if (into < 0 || into >= length) return 0.0
        val t = into.toDouble() / Sounds.SAMPLE_RATE
        var sum = 0.0
        for ((f, share) in hz) sum += sin(2 * PI * f * t) * share
        val shape = when (val s = shape) {
            Shape.Edge -> minOf(1.0, into / 960.0, (length - into) / 960.0)
            is Shape.Decay -> minOf(1.0, into / 240.0, (length - into) / 240.0) * exp(-t * 1000.0 / s.tauMs)
            Shape.Swell -> 0.5 - 0.5 * cos(2 * PI * into / length)
        }
        return sum * peak * shape
    }

    /** The same as little-endian bytes, for a platform line that takes bytes. */
    fun bytes(from: Long, count: Int): ByteArray {
        val s = samples(from, count)
        return ByteArray(count * 2) { i -> if (i % 2 == 0) (s[i / 2].toInt() and 0xFF).toByte() else (s[i / 2].toInt() shr 8).toByte() }
    }

    /** Played once, with a WAV head, made in memory: for a player that takes a file, and for the files a phone's system needs. */
    fun wav(): ByteArray {
        val count = (Sounds.SAMPLE_RATE.toLong() * lengthMs / 1000).toInt()
        fun le(v: Int, n: Int) = ByteArray(n) { i -> (v shr (8 * i)).toByte() }
        fun s(t: String) = t.encodeToByteArray()
        return s("RIFF") + le(36 + count * 2, 4) + s("WAVEfmt ") + le(16, 4) + le(1, 2) + le(1, 2) + le(Sounds.SAMPLE_RATE, 4) + le(Sounds.SAMPLE_RATE * 2, 4) + le(2, 2) + le(16, 2) +
            s("data") + le(count * 2, 4) + bytes(0, count)
    }
}

/**
 * **The sounds a person can choose** (CSD-155; CIRISServer `FSD/NOTIFICATIONS.md` section 6): for a call that rings and
 * for a new message. The device keeps the chosen name and does not know this list; a name this app does not know plays
 * the first of its kind, and [NONE] is no sound (vibration only, where the device can). The first of each kind is
 * [DEFAULT]. A call's default is today's ring, sample for sample.
 */
object Sounds {
    const val SAMPLE_RATE = RingPattern.SAMPLE_RATE
    const val DEFAULT = "default"
    const val NONE = "none"

    private fun one(f: Double) = listOf(f to 1.0)
    /** A struck bar: its note, and two quieter ones above it. */
    private fun bell(f: Double) = listOf(f to 1.0, f * 2 to 0.5, f * 3 to 0.25)

    /** What a call rings with. Each repeats until the ring ends. */
    val calls: List<Sound> = listOf(
        // Two tones for 2 s, then 4 s of quiet: `RingPattern`, in these numbers.
        Sound(DEFAULT, listOf(Tone(0, RingPattern.ON_MS, listOf(440.0 to 1.0, 480.0 to 1.0), Shape.Edge, RingPattern.PEAK / 2)), RingPattern.CYCLE_MS),
        // Two strokes of a bell, a second apart.
        Sound("bell", listOf(Tone(0, 1_000, bell(660.0), Shape.Decay(320), 4_500), Tone(1_000, 1_400, bell(660.0), Shape.Decay(320), 4_500)), 5_000),
        // Four short tones, the way a pager calls.
        Sound("pulse", (0 until 4).map { Tone(it * 400, 220, one(587.33), Shape.Edge, 6_000) }, 4_000),
        // One low chord that comes and goes, at half the strength of the others.
        Sound("soft", listOf(Tone(0, 1_800, listOf(329.63 to 1.0, 392.0 to 1.0), Shape.Swell, 2_000)), 5_000),
    )

    /** What a new message sounds like. Each is played once and is over within a second. */
    val messages: List<Sound> = listOf(
        // Two notes, the second higher.
        Sound(DEFAULT, listOf(Tone(0, 140, one(659.25), Shape.Decay(120), 7_000), Tone(140, 320, one(880.0), Shape.Decay(160), 7_000))),
        // One stroke of a small bell.
        Sound("chime", listOf(Tone(0, 800, bell(987.77), Shape.Decay(220), 4_500))),
        // A tick, as short as a sound can be and still be heard.
        Sound("tick", listOf(Tone(0, 60, one(1_500.0), Shape.Decay(15), 8_000))),
        // One note that comes and goes.
        Sound("soft", listOf(Tone(0, 450, one(440.0), Shape.Swell, 3_000))),
    )

    /** The ring for [name]: the default for a name this app does not know, and for none given. Null for [NONE]. */
    fun call(name: String?): Sound? = if (name == NONE) null else calls.firstOrNull { it.name == name } ?: calls.first()

    /** The same for a message's sound. */
    fun message(name: String?): Sound? = if (name == NONE) null else messages.firstOrNull { it.name == name } ?: messages.first()

    /** A name the device will keep: `a-z 0-9 _ -`, up to 64 (its own check, so a refusal is known before it is sent). */
    fun nameIsKept(name: String): Boolean = name.length in 1..64 && name.all { it in 'a'..'z' || it in '0'..'9' || it == '_' || it == '-' }
}
