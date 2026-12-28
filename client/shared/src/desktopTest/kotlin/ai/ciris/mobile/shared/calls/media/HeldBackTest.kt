package ai.ciris.mobile.shared.calls.media

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * A camera and a shared screen on one number (CSD-134 §2.9): what was held back comes back. With only the voice going out the
 * node's number is 150 kbit/s at the most, and it grows only once pictures fill it, so nothing may wait for more than that.
 */
class HeldBackTest {
    /** What this device sends, wired as the call wires it. */
    private class Sender(val camera: Boolean, val share: Boolean, private val large: Boolean, private val older: Boolean, val word: () -> Long?, val now: () -> Long, val shareUntil: Long = Long.MAX_VALUE) {
        private val sharing get() = share && now() < shareUntil
        private val split = SendSplit()
        private fun limits(kind: VideoKind, asks: Int?) =
            split.part(VideoLimits(!older, 8 shl 20, word(), "direct", listOf(Shows(H264, 2160), Shows(AV1, 720)), if (large) 0 else 1), kind, asks)
        private val shared: StreamSizing? = if (!share) null else StreamSizing(
            VideoKind.SCREEN, listOf(H264), limits = { limits(VideoKind.SCREEN, null) }, bits = CallBitrate.Bits(800_000, 800_000),
            besideCamera = { camera }, nowMs = now,
        )
        private val face: StreamSizing? = if (!camera) null else StreamSizing(
            VideoKind.CAMERA, listOf(H264), limits = { limits(VideoKind.CAMERA, shared?.asks?.takeIf { sharing }) }, bits = CallBitrate.Bits(80_000, 400_000),
            besideShare = { sharing && shared?.asks != null }, nowMs = now,
        )
        /** What was sent at each change: "camera usual", "share", or both. */
        val told = mutableListOf<Pair<Long, String>>()
        var bps = SendSplit.SOUND_BPS
            private set
        private var tick = 0

        fun turn() {
            if (tick++ % 3 == 0 && sharing) shared?.now()?.let { shared.encoded(true) }
            val c = face?.now()?.also { face.encoded(true) }
            val s = shared?.asks?.takeIf { sharing }
            bps = SendSplit.SOUND_BPS + (face?.asks ?: 0) + (s ?: 0)
            val what = listOfNotNull(c?.let { if (it.box.longSide <= VideoBox.SMALL_CAMERA.longSide) "camera small" else "camera usual" }, s?.let { "share" }).joinToString(" and ")
            if (told.lastOrNull()?.second != what) told += now() to what
        }
        /** How long nothing but the voice went out at most, from [from] on. */
        fun without(from: Long, until: Long): Long = told.indices.filter { told[it].second.isEmpty() }
            .maxOfOrNull { i -> (told.getOrNull(i + 1)?.first ?: until) - maxOf(told[i].first, from) }?.coerceAtLeast(0) ?: 0
    }

    /** Every way to send: H.264 for large pictures, today's codec, and today's beside an older device. */
    private fun ways(act: (large: Boolean, older: Boolean, say: String) -> Unit) {
        act(true, false, "large"); act(false, false, "today's codec"); act(false, true, "beside an older device")
    }

    private fun play(camera: Boolean, share: Boolean, large: Boolean, older: Boolean, ms: Long, shareUntil: Long = Long.MAX_VALUE, word: (Long) -> Long?): Sender {
        var at = 0L
        val s = Sender(camera, share, large, older, { word(at) }, { at }, shareUntil)
        while (at < ms) { s.turn(); at += FRAME_MS }
        return s
    }

    /** A stream that had no part says nothing about the line: with a part it begins with that at once, and not after a climb's wait. */
    @Test fun aPartAfterNoneIsTakenAtOnce() {
        val line = LineRate()
        line.now(null, 0)
        assertEquals(0L, line.now(0, 1_000), "no part, nothing sent")
        assertEquals(90_000L, line.now(90_000, 1_100))
        assertEquals(0L, line.now(0, 1_200))
        assertEquals(150_000L, line.now(2_000_000, 1_300), "and no more than the least there is, however much is named")
    }

    /** As it was in a call of 2026-12-28: no limit, 100 for 5 s, and 150 from then on. */
    @Test fun theCameraIsBackWhereTheSharedScreenIsNotSent() = ways { large, older, say ->
        val s = play(camera = true, share = true, large, older, 240_000) { t -> if (t < 30_000) null else if (t < 35_000) 100_000 else 150_000 }
        println("[held] $say: ${s.told}")
        val back = assertNotNull(s.told.firstOrNull { it.first > 32_000 && it.second.startsWith("camera") }, "$say: ${s.told}")
        assertTrue(back.first <= 47_000, "$say: within 12 s: ${s.told}")
        assertEquals("camera usual", s.told.last().second, "$say: ${s.told}")
        assertTrue(s.told.count { it.first > 35_000 } <= 2, "$say: and it stays: ${s.told}")
    }

    /** The same call, a moment later: 100 for 22 s with the sharing stopped after 20, 150, and then no limit. */
    @Test fun theCameraIsBackWhenTheSharingIsStopped() = ways { large, older, say ->
        val s = play(camera = true, share = true, large, older, 150_000, shareUntil = 50_000) { t -> if (t < 30_000) null else if (t < 52_000) 100_000 else if (t < 64_000) 150_000 else null }
        println("[held] $say: ${s.told}")
        val back = assertNotNull(s.told.firstOrNull { it.first > 32_000 && it.second.isNotEmpty() }, "$say: ${s.told}")
        assertTrue(back.first <= 64_000, "$say: ${s.told}")
        assertEquals("camera usual", s.told.last().second, "$say: ${s.told}")
        assertTrue(s.told.last().first <= 76_000, "$say: ${s.told}")
    }

    @Test fun aSharedScreenByItselfIsBackToo() = ways { large, older, say ->
        val s = play(camera = false, share = true, large, older, 240_000) { t -> if (t < 30_000) null else if (t < 35_000) 100_000 else 150_000 }
        println("[held] $say: ${s.told}")
        assertEquals("share", s.told.last().second, "$say: ${s.told}")
        assertTrue(s.told.last().first in 44_900..47_000, "$say: ${s.told}")
    }

    /** The camera first, and the shared screen from 200 of its own, once. */
    @Test fun theSharedScreenComesBackOnceWhenThereIsRoom() = ways { large, older, say ->
        val s = play(camera = true, share = true, large, older, 300_000) { t -> if (t < 30_000) null else if (t < 35_000) 100_000 else if (t < 90_000) 150_000 else if (t < 180_000) 300_000 else null }
        println("[held] $say: ${s.told}")
        fun shared(w: String) = w.endsWith("share")
        val began = s.told.zipWithNext().filter { (a, b) -> !shared(a.second) && shared(b.second) }.map { it.second.first }
        assertEquals(1, began.size, "$say: ${s.told}")
        assertTrue(began.single() in 99_000..110_000, "$say: ${s.told}")
        assertTrue(s.told.none { it.first in 35_000..89_000 && shared(it.second) }, "$say: ${s.told}")
        assertEquals("camera usual and share", s.told.last().second, "$say: ${s.told}")
    }

    /** 130 for the whole call beside an older device: a computer's share is not sent, and the line is not blamed for it. */
    @Test fun besideAnOlderDeviceTheShareWaitsForTheirUpdateAndNotForTheLine() {
        for ((older, word, unasked, needs) in listOf(Case(true, 130_000, 800_000, true), Case(false, 130_000, 800_000, false), Case(true, 130_000, 50_000, false), Case(true, 60_000, 50_000, false))) {
            var at = 0L
            val split = SendSplit()
            val share = StreamSizing(
                VideoKind.SCREEN, listOf(H264), limits = { split.part(VideoLimits(!older, 244, word, "direct"), VideoKind.SCREEN, null) },
                bits = CallBitrate.Bits(unasked, 800_000), nowMs = { at },
            )
            while (at < 20_000) { share.now(); at += 200 }
            assertEquals(needs, share.needsUpdate, "older=$older, $word, asked for $unasked: paused=${share.paused}")
            assertEquals(word < 100_000 || unasked > 80_000, share.paused, "older=$older, $word, asked for $unasked")
        }
    }
    private data class Case(val older: Boolean, val word: Long, val unasked: Int, val needs: Boolean)

    /** At exactly 100 in all the voice has its 50 and the small picture the other 50. */
    @Test fun oneHundredIsEnoughForTheSmallPicture() = ways { large, older, say ->
        val s = play(camera = true, share = false, large, older, 120_000) { t -> if (t < 30_000) null else 100_000 }
        assertEquals("camera small", s.told.last().second, "$say: ${s.told}")
        assertEquals(0L, s.without(0, 120_000), "$say: ${s.told}")
    }

    /** Each time it is sent again the number falls: it is tried after 10 s, then 20, then 40 and no sooner. */
    @Test fun aSharedScreenTheLineDoesNotCarryIsNotTriedAgainAndAgain() = ways { large, older, say ->
        var at = 0L
        var sent = false
        val s = Sender(false, true, large, older, { if (at < 30_000) null else if (sent) 100_000 else 150_000 }, { at })
        while (at < 600_000) { s.turn(); sent = s.bps > SendSplit.SOUND_BPS; at += FRAME_MS }
        println("[held] $say: ${s.told}")
        val tries = s.told.filter { it.second == "share" && it.first > 30_000 }.map { it.first }
        val apart = tries.zipWithNext { a, b -> b - a }
        assertTrue(tries.size in 5..20, "$say: ${s.told}")
        assertTrue(apart.drop(3).all { it >= 40_000 }, "$say: $apart")
    }

    /** The camera is sent, the shared screen returns, the camera steps back, the number falls: and so on. */
    @Test fun theTwoDoNotTakeTurnsAllTheTime() = ways { large, older, say ->
        var at = 0L
        var shared = false
        val s = Sender(true, true, large, older, { if (at < 30_000) null else if (shared) 120_000 else 300_000 }, { at })
        while (at < 600_000) { s.turn(); shared = s.told.last().second.endsWith("share"); at += FRAME_MS }
        println("[held] $say: ${s.told}")
        val tries = s.told.zipWithNext().count { (a, b) -> b.first > 40_000 && !a.second.endsWith("share") && b.second.endsWith("share") }
        assertTrue(tries in 5..15, "$say: $tries, ${s.told}")
        assertTrue(s.without(30_000, at) <= 14_000, "$say: the camera makes room for each try, and does not wait longer for that: ${s.told}")
    }

    /** Every row that was measured, with a shared screen beside the camera. */
    @Test fun theMeasuredRowsWithASharedScreen() {
        val files = File(assertNotNull(javaClass.classLoader.getResource("call-target-rows")).toURI()).listFiles { f -> f.name.endsWith(".json") }!!
        assertTrue(files.isNotEmpty())
        for (f in files) {
            val row = Json.parseToJsonElement(f.readText()).jsonObject.getValue("row").jsonArray.map { e ->
                e.jsonArray.let { (it[0].jsonPrimitive.double * 1000).toLong() to (it[1].jsonPrimitive.double * 1_000_000).toLong() }
            }
            val begin = row.first().first
            val once = row.last().first - begin + 500
            for (camera in listOf(true, false)) ways { large, older, say ->
                val s = play(camera, true, large, older, once * 6) { t -> (t % once + begin).let { now -> row.last { it.first <= now }.second } }
                println("[held] ${f.name}, camera=$camera, $say: ${s.told}")
                assertTrue(s.told.size * 60_000.0 / (once * 6) <= 4.0, "${f.name}, camera=$camera, $say: ${s.told}")
            }
        }
    }

    /**
     * The node's number as CIRISServer reads it from CIRISEdge (2026-12-28): with only the voice it rests at 150. What is sent
     * fills it from 70 % on, and then it grows every 5 s, by half and after that to twice as much; pictures that stay under
     * that for 10 s end the limit. After one dip no call may be left without a picture, whatever was on.
     */
    @Test fun noOneDipLeavesACallWithoutAPicture() {
        for (camera in listOf(true, false)) for (share in listOf(true, false)) if (camera || share)
            for (low in listOf(0L, 50_000L, 99_000L, 100_000L, 120_000L, 149_000L)) for (dip in listOf(1_000L, 2_500L, 5_000L, 30_000L)) for (start in listOf<Long?>(null, 300_000, 800_000, 1_200_000, 3_000_000))
                ways { large, older, say ->
                    var at = 0L
                    var number = start
                    var full = 0L; var under = 0L; var grew = false
                    val s = Sender(camera, share, large, older, { number }, { at })
                    while (at < 180_000) {
                        s.turn()
                        at += FRAME_MS
                        val n = number
                        if (at in 30_000 until 30_000 + dip) number = low
                        else if (at >= 30_000 && n != null) {
                            val fills = s.bps * 10 >= n * 7
                            full = if (fills) full + FRAME_MS else 0
                            under = if (!fills && s.bps > SendSplit.SOUND_BPS) under + FRAME_MS else 0
                            if (n < 150_000) number = 150_000
                            else if (full >= 5_000) { full = 0; number = if (grew) n * 2 else n * 3 / 2; grew = true }
                            else if (under >= 10_000) number = null
                        }
                    }
                    val what = "camera=$camera, share=$share, $say, $start, $low for $dip ms: ${s.told}, at last $number"
                    if (dip == 5_000L && start == null) println("[held] $what")
                    assertTrue(s.told.last().second.isNotEmpty(), what)
                    if (!older) assertEquals(listOfNotNull("camera usual".takeIf { camera }, "share".takeIf { share }).joinToString(" and "), s.told.last().second, what)
                    assertTrue(s.without(30_000 + dip, at) <= 14_000, what)
                }
    }

    private companion object { const val FRAME_MS = 67L }
}
