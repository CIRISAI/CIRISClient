package ai.ciris.mobile.shared.calls

import ai.ciris.mobile.shared.platform.PlatformLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The sound of an incoming call (CSD-134 "Ringing"; CIRISClient#510). A seam: each
 * platform has its own, a test has one that records, and the test runner's makes no
 * sound at all, so a run never rings a room at night.
 */
interface RingSound {
    fun start()
    fun stop()

    /** The ring the person chose (CSD-155). A platform that has only the one ring plays that. */
    fun start(sound: ai.ciris.mobile.shared.sounds.Sound) = start()
}

/**
 * The system's notice of a ring while the app is not in front: a tray notice on a
 * desktop, a notification on Android. Nothing on a platform that has no simple one
 * for a running app; iOS needs a push and CallKit to ring a closed app (CIRISClient#458).
 */
interface RingNotifier {
    fun show(room: String, title: String, text: String)
    fun clear(room: String)

    object None : RingNotifier {
        override fun show(room: String, title: String, text: String) = Unit
        override fun clear(room: String) = Unit
    }
}

/** A ring as the notice says it: the room, the two lines in the person's language, and what the device says it does here. */
data class RingNotice(val room: String, val title: String, val text: String, val tell: Tell? = null)

/**
 * What an incoming ring does beyond its banner. One rule, in one place:
 *
 *  * the sound plays while something rings here and this device is not in a call
 *    (there the banner alone says it), and stops when nothing rings any more:
 *    answered, declined, timed out, the caller gave up, answered on another device;
 *  * a ring that arrives while the app is not in front is also given to the system's
 *    notifier, once, and taken back when that ring ends;
 *  * where the device says what a ring does here ([Tell], CSD-155), that is done: no sound
 *    for a ring it says is silent, the sound it names for one that sounds, and no notice
 *    of the system's for one it says is not shown. The banner in the app is the app's own
 *    and stays. Without a [Tell] a ring does what it always did.
 *
 * [update] is called with what is ringing now; it starts and stops through the seams
 * and never twice in a row.
 */
class RingAlerts(
    private val sound: RingSound,
    private val notifier: RingNotifier = RingNotifier.None,
    private val inFront: () -> Boolean = { true },
) {
    private val _sounding = MutableStateFlow(false)
    /** True while the sound has been started and not stopped: what the banner's test tag reports. */
    val sounding: StateFlow<Boolean> = _sounding.asStateFlow()
    private val notified = mutableSetOf<String>()

    fun update(rings: List<RingNotice>, inCall: Boolean) {
        // The first ring that sounds says with which sound; one that comes while it plays does not change it.
        val heard = rings.firstNotNullOfOrNull { ring ->
            val tell = ring.tell ?: return@firstNotNullOfOrNull ai.ciris.mobile.shared.sounds.Sounds.call(null)
            if (tell.show && tell.sound != null) ai.ciris.mobile.shared.sounds.Sounds.call(tell.sound) else null
        }
        val want = heard != null && !inCall
        if (want != _sounding.value) {
            _sounding.value = want
            PlatformLogger.i(TAG, "[ring] sound ${if (want) "start ${heard?.name}" else "stop"} rings=${rings.size} in_call=$inCall")
            runCatching { if (heard != null && want) sound.start(heard) else sound.stop() }
                .onFailure { PlatformLogger.w(TAG, "[ring] sound failed: ${it::class.simpleName}") }
        }
        val rooms = rings.map { it.room }.toSet()
        (notified - rooms).forEach { room ->
            notified.remove(room)
            runCatching { notifier.clear(room) }
        }
        if (rings.none { it.room !in notified }) return
        val front = runCatching { inFront() }.getOrDefault(true)
        rings.filter { it.room !in notified }.forEach { ring ->
            // Decided once per ring, when it arrives: a notice is not sent late for a ring
            // the person has been looking at.
            notified.add(ring.room)
            if (!front && ring.tell?.show != false) {
                PlatformLogger.i(TAG, "[ring] system notice room=${ring.room}")
                runCatching { notifier.show(ring.room, ring.title, ring.text) }
                    .onFailure { PlatformLogger.w(TAG, "[ring] notice failed: ${it::class.simpleName}") }
            }
        }
    }

    /** The surface is gone: no sound, and every notice taken back. */
    fun stop() = update(emptyList(), inCall = false)

    private companion object {
        const val TAG = "RingAlerts"
    }
}

/** The ring's sound as numbers, the same on every platform: two tones for 2 s, then 4 s of quiet. */
object RingPattern {
    const val SAMPLE_RATE = 48_000
    const val ON_MS = 2_000
    const val CYCLE_MS = 6_000
    /** Peak of the two tones together, of 32767: about a quarter of full scale. */
    const val PEAK = 8_000

    /** `count` samples starting at sample `from` of the repeating pattern (16-bit mono). */
    fun samples(from: Long, count: Int): ShortArray {
        val cycle = SAMPLE_RATE.toLong() * CYCLE_MS / 1000
        val on = SAMPLE_RATE.toLong() * ON_MS / 1000
        return ShortArray(count) { i ->
            val at = (from + i) % cycle
            if (at >= on) 0 else {
                val t = at.toDouble() / SAMPLE_RATE
                // 20 ms in and out, so the tone does not click on or off.
                val edge = minOf(1.0, at / 960.0, (on - at) / 960.0)
                ((sin(2 * PI * 440 * t) + sin(2 * PI * 480 * t)) * (PEAK / 2) * edge).roundToInt().toShort()
            }
        }
    }

    /** The same as little-endian bytes, for a platform line that takes bytes. */
    fun bytes(from: Long, count: Int): ByteArray {
        val s = samples(from, count)
        return ByteArray(count * 2) { i -> if (i % 2 == 0) (s[i / 2].toInt() and 0xFF).toByte() else (s[i / 2].toInt() shr 8).toByte() }
    }

    /** The same with a WAV head, made in memory, for a player that takes a file. */
    fun wav(count: Int): ByteArray {
        fun le(v: Int, n: Int) = ByteArray(n) { i -> (v shr (8 * i)).toByte() }
        fun s(t: String) = t.encodeToByteArray()
        return s("RIFF") + le(36 + count * 2, 4) + s("WAVEfmt ") + le(16, 4) + le(1, 2) + le(1, 2) + le(SAMPLE_RATE, 4) + le(SAMPLE_RATE * 2, 4) + le(2, 2) + le(16, 2) +
            s("data") + le(count * 2, 4) + bytes(0, count)
    }
}

/**
 * The test runner's ring: started and stopped like any other, and silent. A run on a
 * desk at night, or on a CI machine with no speaker, rings nobody; what it asserts is
 * the banner's tag, which reports [RingAlerts.sounding].
 */
object QuietRingSound : RingSound {
    override fun start() = Unit
    override fun stop() = Unit
}

/** The ring through the call speaker ([RingTone]): where a platform has no sound of its own for it. */
class SpeakerRingSound(private val tone: RingTone) : RingSound {
    override fun start() = tone.start()
    override fun stop() = tone.stop()
}

/** This platform's ring sound. Started and stopped by [RingAlerts] only. */
internal expect fun platformRingSound(scope: CoroutineScope): RingSound

/** This platform's notice of a ring while the app is not in front, or [RingNotifier.None]. */
internal expect fun platformRingNotifier(): RingNotifier

/** Whether the person is looking at the app, as far as this platform can tell. */
internal expect fun platformAppInFront(): Boolean
