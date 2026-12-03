package ai.ciris.mobile.shared.calls

import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** `POST /v1/chat/{room}/call/stats` (CIRISServer 0.6): what is sent, and what an answer means. */
class CallStatsTest {
    @Test
    fun an_unknown_field_is_left_out_not_sent_as_zero() {
        val o = CallStats(codec = "opus", cameraOn = false, micOn = true).toJson()
        assertEquals(setOf("codec", "camera_on", "mic_on"), o.keys)
        assertEquals(JsonPrimitive("opus"), o["codec"])
    }

    @Test
    fun a_window_reads_fps_and_bitrate_over_its_own_length() {
        var t = 0L
        val w = CallStatsWindow { t }
        repeat(75) { w.decodedFrame(640, 480) }
        w.captured(1280, 720)
        w.sent(250_000) // 2,000,000 bits
        t = 5_000
        val s = w.take(codec = "av1", cameraOn = true, micOn = true, sending = true)
        assertEquals(640, s.width)
        assertEquals(480, s.height)
        assertEquals(15f, s.decodedFps)
        assertEquals(400_000L, s.encoderBps)
        assertEquals(1280, s.sentWidth)
        assertEquals(720, s.sentHeight)
        val o = s.toJson()
        assertEquals(JsonPrimitive(15f), o["decoded_fps"])
        assertEquals(JsonPrimitive(400_000L), o["encoder_bps"])
    }

    @Test
    fun the_next_window_starts_empty_and_a_voice_call_sends_no_video_numbers() {
        var t = 0L
        val w = CallStatsWindow { t }
        w.captured(640, 480)
        w.sent(1_000)
        t = 5_000
        w.take(null, false, true, sending = true)
        t = 10_000
        val s = w.take(codec = "opus", cameraOn = false, micOn = true, sending = false)
        assertNull(s.decodedFps) // nothing decoded yet in this call
        assertNull(s.encoderBps) // the camera is not sending
        assertFalse(s.toJson().containsKey("width"))
        assertFalse(s.toJson().containsKey("sent_width")) // the camera is not sending
    }

    @Test
    fun only_a_missing_route_stops_the_posting() {
        assertEquals(StatsAnswer.SENT, StatsAnswer.of(204))
        assertEquals(StatsAnswer.NOT_JOINED, StatsAnswer.of(409))
        assertEquals(StatsAnswer.NOT_SERVED, StatsAnswer.of(404))
        assertEquals(StatsAnswer.FAILED, StatsAnswer.of(503))
        assertTrue(StatsAnswer.entries.size == 4)
    }
}
