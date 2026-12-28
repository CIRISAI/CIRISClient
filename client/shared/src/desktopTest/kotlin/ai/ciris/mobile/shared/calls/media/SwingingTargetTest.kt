package ai.ciris.mobile.shared.calls.media

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * `target_bps` as nodes really said it, played to the rule that sizes a camera (CSD-134 §2.9): how often does the picture change
 * its size or go away, and how long is more sent than the word allows. Every file in `call-target-rows/` is a row of its own:
 * `{"what": ..., "row": [[second, Mbit/s], ...]}`.
 */
class SwingingTargetTest {
    private class Told(val aMinute: Double, val overMs: Long, val average: Long, val offMs: Long, val openings: Double, val smallMs: Long) {
        override fun toString() = "%.1f changes and %.1f new encoders a minute, over the word for %d ms at most, %d kbit/s on average, %d ms without a picture, small for %d ms at most".format(aMinute, openings, overMs, average / 1000, offMs, smallMs)
    }

    /** A camera at 15 pictures a second, [large]: in a codec whose encoder takes a rate while it runs. */
    private fun play(ms: Long, large: Boolean, older: Boolean, bits: CallBitrate.Bits, bps: (Long) -> Long?): Told {
        var at = 0L
        val split = SendSplit()
        val sizing = StreamSizing(
            VideoKind.CAMERA, listOf(H264),
            limits = { VideoLimits(!older, 8 shl 20, split.camera(bps(at), null), "direct", listOf(Shows(H264, 2160), Shows(AV1, 720)), if (large) 0 else 1) },
            bits = bits, nowMs = { at },
        )
        var was: String? = null
        var changes = 0; var openings = 0
        var overSince: Long? = null; var longest = 0L
        var sent = 0L; var off = 0L
        var smallSince: Long? = null; var small = 0L
        while (at < ms) {
            val now = sizing.now()
            val what = when { now == null -> "off"; now.box.longSide <= VideoBox.SMALL_CAMERA.longSide -> "small"; else -> "usual" }
            if (was != null && what != was) changes++
            was = what
            if (now?.codecChanged == true) openings++
            // The voice always goes out: a word under its part is nothing the picture can keep to.
            if (SendSplit.SOUND_BPS + sizing.rate > maxOf(bps(at) ?: Long.MAX_VALUE, SendSplit.SOUND_BPS)) { val s = overSince ?: at.also { overSince = it }; longest = maxOf(longest, at - s) } else overSince = null
            sent += sizing.rate.toLong() * FRAME_MS
            if (now == null) off += FRAME_MS
            if (what != "usual") { val s = smallSince ?: at.also { smallSince = it }; small = maxOf(small, at + FRAME_MS - s) } else smallSince = null
            if (now != null) sizing.encoded(true)
            at += FRAME_MS
        }
        return Told(changes * 60_000.0 / ms, longest, sent / ms, off, openings * 60_000.0 / ms, small)
    }

    private fun forAll(say: String, ms: Long, bps: (Long) -> Long?, check: (String, Told) -> Unit) {
        for (large in listOf(false, true)) for (older in listOf(false, true)) for (bits in listOf(CallBitrate.Bits(80_000, 400_000), CallBitrate.Bits(70_000, 400_000))) {
            if (large && older) continue
            val told = play(ms, large, older, bits, bps)
            val what = "$say, ${if (large) "large" else "today's codec"}${if (older) ", an older device" else ""}, ${bits.unasked}"
            println("[row] $what: $told")
            check(what, told)
        }
    }

    @Test
    fun everyRowThatWasMeasuredPlayedTwice() {
        val files = File(assertNotNullUrl()).listFiles { f -> f.name.endsWith(".json") }!!.sortedBy { it.name }
        assertTrue(files.any { it.name == "target-swing-4p-1226.json" }, "the hard one is there")
        for (f in files) {
            val row = Json.parseToJsonElement(f.readText()).jsonObject.getValue("row").jsonArray.map { e ->
                e.jsonArray.let { (it[0].jsonPrimitive.double * 1000).toLong() to (it[1].jsonPrimitive.double * 1_000_000).toLong() }
            }
            assertTrue(row.size > 5 && row.zipWithNext().all { (a, b) -> a.first <= b.first }, "${f.name}: a row in time")
            val begin = row.first().first
            val once = row.last().first - begin + 500
            forAll(f.name, once * 2, { t -> (t % once + begin).let { now -> row.last { it.first <= now }.second } }) { what, told ->
                assertTrue(told.aMinute <= 2.0, "$what: $told")
                assertTrue(told.overMs <= 1_500 + 2 * FRAME_MS, "$what: $told")
            }
        }
    }

    /** Around each limit, as four people on a narrow line settle (105 to 127), and as a line that comes and goes. */
    @Test
    fun aTargetThatSwingsAroundALimitChangesThePictureAtMostTwiceAMinute() {
        val swings = listOf<Pair<String, (Long) -> Long>>(
            "105 to 127" to { t -> 116_000 + (11_000 * sin(t / 900.0)).toLong() },
            "95 to 110" to { t -> 102_000 + (8_000 * sin(t / 1_500.0)).toLong() },
            "118 to 142" to { t -> 130_000 + (12_000 * sin(t / 2_500.0)).toLong() },
            "80 and 125, every 4 s" to { t -> if (t / 4_000 % 2 == 0L) 125_000 else 80_000 },
            "0 and 160, every 12 s" to { t -> if (t / 12_000 % 2 == 0L) 160_000 else 0 },
            "a dip to 0 for half a second, every 5 s" to { t -> if (t % 5_000 >= 4_500) 0 else 1_000_000 },
        )
        for ((say, bps) in swings) forAll(say, 300_000, bps) { what, told ->
            assertTrue(told.aMinute <= 2.0, "$what: $told")
            if (say.startsWith("105")) assertEquals(0L, told.offMs, "$what: a small picture, and not none")
            if (say.startsWith("a dip")) assertEquals(0.0, told.aMinute, what)
        }
    }

    /** The node names a number for a moment and then no limit again, as on a good line. The picture is not small for long after it. */
    @Test
    fun afterOneDipOnAGoodLineThePictureIsSoonAsItWas() {
        for (low in listOf(50_000L, 60_000L, 100_000L, 120_000L)) forAll("$low for 2.5 s, then no limit", 120_000, { t -> if (t in 30_000 until 32_500) low else null }) { what, told ->
            assertTrue(told.smallMs <= 35_000, "$what: $told")
            assertTrue(told.aMinute <= 1.0, "once down and once up in two minutes: $what: $told")
        }
    }

    /** Several of them: the picture does not come and go with each, and it is back after the last. */
    @Test
    fun afterSeveralDipsItComesBackToo() {
        for (every in listOf(5_000L, 15_000L, 25_000L, 30_000L, 60_000L)) {
            val last = 30_000 + 4 * every
            forAll("four dips to 100 of 2.5 s, one every ${every / 1000} s", last + 120_000, { t -> if (t >= 30_000 && t < last && (t - 30_000) % every < 2_500) 100_000 else null }) { what, told ->
                assertTrue(told.aMinute <= 2.0, "$what: $told")
                assertTrue(told.smallMs <= last - 30_000 + 60_000, "$what: $told")
            }
        }
    }

    /** 50 in all is the word for "no picture fits": off after the short wait, and never a need to have heard it. */
    @Test
    fun fiftyMeansNoPicture() {
        val told = play(60_000, false, false, CallBitrate.Bits(80_000, 400_000)) { t -> if (t < 10_000) 2_000_000 else 50_000 }
        assertTrue(told.offMs in 48_000..48_700, "$told")
        assertEquals(1.0, told.aMinute, "$told")
    }

    private fun assertNotNullUrl() = kotlin.test.assertNotNull(javaClass.classLoader.getResource("call-target-rows"), "the rows").toURI()

    private companion object { const val FRAME_MS = 67L }
}
