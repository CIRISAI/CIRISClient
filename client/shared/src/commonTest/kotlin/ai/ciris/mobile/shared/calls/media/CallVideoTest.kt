package ai.ciris.mobile.shared.calls.media

import ai.ciris.mobile.shared.calls.Layer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** The shared half of call video: the test pattern, I420 to ARGB, and per-stream decoding. */
class CallVideoTest {
    /** SPS, PPS, IDR: an H.264 keyframe access unit in Annex B. */
    private val KEY = byteArrayOf(0, 0, 0, 1, 0x67, 0x42, 0, 0, 0, 1, 0x68, 0x42, 0, 0, 0, 1, 0x65, 0x11)
    /** An AV1 sequence header OBU then a frame OBU: what the format puts at a keyframe. */
    private val AV1_KEY = byteArrayOf(0x0A, 0x02, 0x00, 0x00, 0x32, 0x01, 0x00)
    /** A non-IDR slice only. */
    private val P_FRAME = byteArrayOf(0, 0, 0, 1, 0x41, 0x9A.toByte())

    @Test fun theTestPatternMovesFromFrameToFrame() {
        val p = TestPatternSource(kotlinx.coroutines.GlobalScope)
        val a = p.nextFrame()
        val b = p.nextFrame()
        assertEquals(320, a.width)
        assertEquals(180, a.height)
        assertTrue(!a.y.contentEquals(b.y), "the square swept")
    }

    @Test fun i420ToArgbKeepsWhiteWhiteAndBlackBlack() {
        val w = 2; val h = 2
        val white = VideoFrame(w, h, ByteArray(4) { 235.toByte() }, byteArrayOf(128.toByte()), byteArrayOf(128.toByte()), 0)
        val black = VideoFrame(w, h, ByteArray(4) { 16 }, byteArrayOf(128.toByte()), byteArrayOf(128.toByte()), 0)
        assertEquals(0xFFFFFFFF.toInt(), white.toArgb()[0])
        assertEquals(0xFF000000.toInt(), black.toArgb()[0])
    }

    private class CountingDecoder(val codec: Int, val log: MutableList<String>) : VideoDecoder {
        override fun decode(layer: Layer, bytes: ByteArray, onFrame: (VideoFrame) -> Unit) {
            log += "decode $codec"
            onFrame(VideoFrame(2, 2, ByteArray(4), ByteArray(1), ByteArray(1), 0))
        }
        override fun close() { log += "close $codec" }
    }

    private fun video(log: MutableList<String>, rendered: MutableList<String>, decodable: Set<Int> = setOf(0x01, 0x04)) = CallVideo(
        session = ai.ciris.mobile.shared.calls.CallSession("r", NoTransport, kotlinx.coroutines.GlobalScope),
        source = null, encoder = null, scope = kotlinx.coroutines.GlobalScope,
        render = { pub, _, _ -> rendered += pub },
        newDecoder = { c -> if (c in decodable) CountingDecoder(c, log) else null },
        undecodable = { pub, c -> rendered += "undecodable $pub $c" },
    )

    /** A member's camera and their share are two streams, two decoders, two tiles. */
    @Test fun eachStreamHasItsOwnDecoder() {
        val log = mutableListOf<String>(); val rendered = mutableListOf<String>()
        val v = video(log, rendered)
        v.receive("ada", ByteArray(32) { 1 }, 0x01, Layer.BASE, AV1_KEY)
        v.receive("ada", ByteArray(32) { 2 }, 0x04, Layer.BASE, KEY)
        v.receive("ada", ByteArray(32) { 1 }, 0x01, Layer.BASE, AV1_KEY)
        assertEquals(listOf("decode 1", "decode 4", "decode 1"), log)
        assertEquals(3, rendered.size)
    }

    /** A codec this device cannot decode is said, never a black tile. */
    @Test fun anUndecodableStreamIsSaid() {
        val log = mutableListOf<String>(); val rendered = mutableListOf<String>()
        val v = video(log, rendered, decodable = setOf(0x01))
        v.receive("sam", ByteArray(32) { 3 }, 0x04, Layer.BASE, KEY)
        assertEquals(listOf("undecodable sam 4"), rendered)
    }

    /** A decoder whose library isn't there costs its picture and not the call: said like one there is none for, and tried again where it changes. */
    @Test fun aDecoderThatCantBeMadeIsSaidAndTheCallGoesOn() {
        val log = mutableListOf<String>(); val rendered = mutableListOf<String>()
        val v = CallVideo(
            session = ai.ciris.mobile.shared.calls.CallSession("r", NoTransport, kotlinx.coroutines.GlobalScope),
            source = null, encoder = null, scope = kotlinx.coroutines.GlobalScope,
            render = { pub, _, _ -> rendered += pub },
            newDecoder = { c -> if (c == 0x04) throw Error("no such library") else CountingDecoder(c, log) },
            undecodable = { pub, c -> rendered += "undecodable $pub $c" },
        )
        v.receive("sam", ByteArray(32) { 3 }, 0x04, Layer.BASE, KEY)
        v.receive("ada", ByteArray(32) { 1 }, 0x01, Layer.BASE, AV1_KEY)
        assertEquals(listOf("undecodable sam 4", "ada"), rendered); assertEquals(listOf("decode 1"), log)
    }

    /** A codec change on the same stream replaces its decoder. */
    @Test fun aCodecChangeReplacesTheDecoder() {
        val log = mutableListOf<String>(); val rendered = mutableListOf<String>()
        val v = video(log, rendered)
        val s = ByteArray(32) { 1 }
        v.receive("ada", s, 0x01, Layer.BASE, AV1_KEY)
        v.receive("ada", s, 0x04, Layer.BASE, KEY)
        assertEquals(listOf("decode 1", "close 1", "decode 4"), log)
        assertNotEquals(0, rendered.size)
    }

    /** The witness CC asked for: a late joiner skips until its first keyframe, then decodes. */
    @Test fun aLateJoinerStartsAtTheFirstKeyframe() {
        val log = mutableListOf<String>(); val rendered = mutableListOf<String>()
        val v = video(log, rendered)
        val s = ByteArray(32) { 9 }
        v.receive("ada", s, 0x04, Layer.BASE, P_FRAME)
        v.receive("ada", s, 0x04, Layer(0, 1, 0), P_FRAME)
        assertEquals(emptyList(), log, "nothing before a keyframe")
        v.receive("ada", s, 0x04, Layer.BASE, KEY)
        v.receive("ada", s, 0x04, Layer(0, 1, 0), P_FRAME)
        assertEquals(listOf("decode 4", "decode 4"), log)
    }

    /**
     * A picture that never arrived: the ones after it are built on it, so the tile
     * holds what it has until a keyframe, instead of decoding a smear.
     */
    @Test fun aLostPictureHoldsTheTileUntilTheNextKeyframe() {
        val log = mutableListOf<String>(); val rendered = mutableListOf<String>()
        val v = video(log, rendered)
        val s = ByteArray(32) { 9 }
        v.receive("ada", s, 0x04, Layer.BASE, KEY, 0u)
        v.receive("ada", s, 0x04, Layer.BASE, P_FRAME, 1u)
        assertEquals(2, log.size)
        v.receive("ada", s, 0x04, Layer.BASE, P_FRAME, 3u) // 2 was lost
        v.receive("ada", s, 0x04, Layer.BASE, P_FRAME, 4u)
        assertEquals(2, log.size, "nothing is decoded on top of a missing picture")
        v.receive("ada", s, 0x04, Layer.BASE, KEY, 5u)
        v.receive("ada", s, 0x04, Layer.BASE, P_FRAME, 6u)
        assertEquals(4, log.size, "the next keyframe starts the picture again")
    }

    /**
     * CSD-134 §2.8, "what a picture costs": a picture that is not on screen is not decoded, and its decoder is let go.
     * Back in view it starts at a keyframe, as somebody who joins late does; what was sent meanwhile is not made up.
     */
    @Test fun aPictureThatIsNotOnScreenIsNotDecoded() {
        val log = mutableListOf<String>(); val rendered = mutableListOf<String>()
        val v = video(log, rendered)
        val ada = ByteArray(32) { 1 }; val bea = ByteArray(32) { 2 }
        val asked = mutableListOf<Pair<String, String>>()
        val onScreen = mutableSetOf("ada", "bea")
        v.setDrawn { publisher, stream -> asked += publisher to stream; publisher in onScreen }
        v.receive("ada", ada, 0x04, Layer.BASE, KEY); v.receive("bea", bea, 0x01, Layer.BASE, AV1_KEY)
        assertEquals(listOf("decode 4", "decode 1"), log)
        assertEquals("ada" to "01".repeat(32), asked.first(), "asked by who sends and which stream, so a share and a camera are two")

        onScreen -= "ada" // on another page now
        v.receive("ada", ada, 0x04, Layer.BASE, P_FRAME); v.receive("ada", ada, 0x04, Layer.BASE, KEY)
        v.receive("bea", bea, 0x01, Layer.BASE, AV1_KEY)
        assertEquals(listOf("decode 4", "decode 1", "close 4", "decode 1"), log, "closed once, nothing of it decoded, and bea's goes on")
        assertEquals(listOf("ada", "bea", "bea"), rendered)

        onScreen += "ada"
        v.receive("ada", ada, 0x04, Layer.BASE, P_FRAME)
        assertEquals(4, log.size, "a change to a picture this decoder never had")
        v.receive("ada", ada, 0x04, Layer.BASE, KEY); v.receive("ada", ada, 0x04, Layer.BASE, P_FRAME)
        assertEquals(listOf("decode 4", "decode 4"), log.drop(4))
    }

    /** A codec this device cannot decode is the page's business only while its picture would be drawn. */
    @Test fun aPictureThatIsNotOnScreenIsNotSaidToBeUndecodable() {
        val rendered = mutableListOf<String>()
        val v = video(mutableListOf(), rendered, decodable = setOf(0x01))
        v.setDrawn { _, _ -> false }
        v.receive("sam", ByteArray(32) { 3 }, 0x04, Layer.BASE, KEY)
        assertEquals(emptyList(), rendered)
    }

    private val T1 = Layer(0, 1, 0)
    private val T2 = Layer(0, 2, 0)

    /**
     * Each layer counts its own frames, so the base at 41 beside the layer above at
     * 3 is two healthy layers, not a loss. (Edge and the CC, 2026-11-10.)
     */
    @Test fun eachLayerCountsItsOwnFrames() {
        val log = mutableListOf<String>(); val rendered = mutableListOf<String>()
        val v = video(log, rendered)
        val s = ByteArray(32) { 9 }
        v.receive("ada", s, 0x04, Layer.BASE, KEY, 40u)
        v.receive("ada", s, 0x04, T1, P_FRAME, 2u)
        v.receive("ada", s, 0x04, Layer.BASE, P_FRAME, 41u)
        v.receive("ada", s, 0x04, T1, P_FRAME, 3u)
        v.receive("ada", s, 0x04, Layer.BASE, P_FRAME, 42u)
        assertEquals(5, log.size)
    }

    /**
     * A frame lost on a higher layer leaves that layer out, and the ones above it,
     * until the next keyframe. The layers below carry the picture on: no freeze.
     */
    @Test fun aLostFrameOnAHigherLayerDropsToTheLayersBelow() {
        val decoded = mutableListOf<Layer>()
        val v = CallVideo(
            session = ai.ciris.mobile.shared.calls.CallSession("r", NoTransport, kotlinx.coroutines.GlobalScope),
            source = null, encoder = null, scope = kotlinx.coroutines.GlobalScope,
            render = { _, _, _ -> },
            newDecoder = { _ ->
                object : VideoDecoder {
                    override fun decode(layer: Layer, bytes: ByteArray, onFrame: (VideoFrame) -> Unit) { decoded += layer }
                    override fun close() {}
                }
            },
        )
        val s = ByteArray(32) { 9 }
        v.receive("ada", s, 0x04, Layer.BASE, KEY, 0u)
        v.receive("ada", s, 0x04, T1, P_FRAME, 0u)
        v.receive("ada", s, 0x04, T2, P_FRAME, 0u)
        decoded.clear()
        v.receive("ada", s, 0x04, T1, P_FRAME, 2u) // T1's frame 1 was lost
        v.receive("ada", s, 0x04, T2, P_FRAME, 1u) // whole itself, but may be built on T1
        v.receive("ada", s, 0x04, Layer.BASE, P_FRAME, 1u)
        v.receive("ada", s, 0x04, T1, P_FRAME, 3u)
        assertEquals(listOf(Layer.BASE), decoded, "the base layer plays on; T1 and T2 wait")
        decoded.clear()
        v.receive("ada", s, 0x04, Layer.BASE, KEY, 2u)
        v.receive("ada", s, 0x04, T1, P_FRAME, 4u)
        v.receive("ada", s, 0x04, T2, P_FRAME, 2u)
        assertEquals(listOf(Layer.BASE, T1, T2), decoded, "a keyframe brings every layer back")
    }

    /** A layer that was not being sent (a cap, or the node shedding) comes back with a jump: it waits for a keyframe, and nothing freezes. */
    @Test fun aLayerThatComesBackWaitsForAKeyframe() {
        val log = mutableListOf<String>(); val rendered = mutableListOf<String>()
        val v = video(log, rendered)
        val s = ByteArray(32) { 9 }
        v.receive("ada", s, 0x04, Layer.BASE, KEY, 0u)
        v.receive("ada", s, 0x04, T1, P_FRAME, 0u)
        repeat(5) { v.receive("ada", s, 0x04, Layer.BASE, P_FRAME, (it + 1).toUInt()) } // T1 shed: no gap anywhere
        assertEquals(7, log.size)
        v.receive("ada", s, 0x04, T1, P_FRAME, 6u) // back, five frames on
        assertEquals(7, log.size, "not decoded on top of frames this device never had")
        v.receive("ada", s, 0x04, Layer.BASE, P_FRAME, 6u)
        assertEquals(8, log.size, "the base layer never stopped")
        v.receive("ada", s, 0x04, Layer.BASE, KEY, 7u)
        v.receive("ada", s, 0x04, T1, P_FRAME, 7u)
        assertEquals(10, log.size)
    }

    /** A picture starts at the base layer: keyframe bytes on a higher layer start nothing. */
    @Test fun aKeyframeOnAHigherLayerDoesNotRestartThePicture() {
        val log = mutableListOf<String>(); val rendered = mutableListOf<String>()
        val v = video(log, rendered)
        val s = ByteArray(32) { 9 }
        v.receive("ada", s, 0x04, T1, KEY, 0u)
        assertEquals(emptyList(), log, "a picture starts at the base layer")
    }

    /** The counter is 32 bits and wraps; the picture after the largest count is 0. */
    @Test fun theCountWrappingIsNotALostPicture() {
        val log = mutableListOf<String>(); val rendered = mutableListOf<String>()
        val v = video(log, rendered)
        val s = ByteArray(32) { 9 }
        v.receive("ada", s, 0x04, Layer.BASE, KEY, UInt.MAX_VALUE)
        v.receive("ada", s, 0x04, Layer.BASE, P_FRAME, 0u)
        v.receive("ada", s, 0x04, Layer.BASE, P_FRAME, 1u)
        assertEquals(3, log.size)
    }

    /** A node on Edge before v45 sends no count: nothing to judge by, so nothing is held. */
    @Test fun aStreamWithNoCountIsNeverHeld() {
        val log = mutableListOf<String>(); val rendered = mutableListOf<String>()
        val v = video(log, rendered)
        val s = ByteArray(32) { 9 }
        v.receive("ada", s, 0x04, Layer.BASE, KEY)
        repeat(3) { v.receive("ada", s, 0x04, Layer.BASE, P_FRAME) }
        assertEquals(4, log.size)
    }

    /** One stream's lost picture is that tile's alone. */
    @Test fun aLostPictureOnOneStreamLeavesTheOthersPlaying() {
        val log = mutableListOf<String>(); val rendered = mutableListOf<String>()
        val v = video(log, rendered)
        val cam = ByteArray(32) { 1 }; val share = ByteArray(32) { 2 }
        v.receive("ada", cam, 0x04, Layer.BASE, KEY, 0u)
        v.receive("ada", share, 0x04, Layer.BASE, KEY, 0u)
        v.receive("ada", cam, 0x04, Layer.BASE, P_FRAME, 5u) // the camera lost pictures
        v.receive("ada", share, 0x04, Layer.BASE, P_FRAME, 1u)
        assertEquals(3, log.size)
    }

    @Test fun keyframesAreReadFromTheBytes() {
        assertTrue(Keyframes.isKeyframe(0x04, KEY))
        assertTrue(!Keyframes.isKeyframe(0x04, P_FRAME))
        // AV1: sequence header OBU (type 1, has_size) then a frame OBU (type 6).
        val av1Key = byteArrayOf(0x0A, 0x02, 0x00, 0x00, 0x32, 0x01, 0x00)
        val av1Inter = byteArrayOf(0x32, 0x01, 0x00)
        assertTrue(Keyframes.isKeyframe(0x01, av1Key))
        assertTrue(!Keyframes.isKeyframe(0x01, av1Inter))
        assertEquals(listOf(1, 6), Keyframes.av1ObuTypes(av1Key))
    }

    /** Camera off takes effect on the very next frame: nothing is encoded, so nothing is sent. */
    @Test fun withTheCameraOffNothingIsEncoded() {
        var deliver: (VideoFrame) -> Unit = {}
        val source = object : VideoSource {
            override val kind = VideoKind.TEST_PATTERN
            override fun start(onFrame: (VideoFrame) -> Unit) { deliver = onFrame }
            override fun stop() {}
        }
        val encoded = mutableListOf<String>()
        val encoder = object : VideoEncoder {
            override val codecId = 0x01
            override val codecName = "fake"
            override fun encode(frame: VideoFrame, forceKeyframe: Boolean, onChunk: (EncodedChunk) -> Unit) {
                encoded += if (forceKeyframe) "key" else "inter"
            }
            override fun close() {}
        }
        val v = CallVideo(
            session = ai.ciris.mobile.shared.calls.CallSession("r", NoTransport, kotlinx.coroutines.GlobalScope),
            source = source, encoder = encoder, scope = kotlinx.coroutines.GlobalScope,
            render = { _, _, _ -> }, receive = false,
        )
        v.start()
        var n = 0L
        fun frame() = VideoFrame(2, 2, ByteArray(4), ByteArray(1), ByteArray(1), ++n * 66_000)
        deliver(frame()); deliver(frame())
        assertEquals(listOf("key", "inter"), encoded)
        v.cameraOff = true
        deliver(frame()); deliver(frame())
        assertEquals(listOf("key", "inter"), encoded, "nothing is encoded while the camera is off")
        v.cameraOff = false
        deliver(frame())
        assertEquals(listOf("key", "inter", "inter"), encoded)
    }

    /** CSD-134 §2.9: a shared page that stands still, 30 pictures a second from its source for 20 s, then a letter is typed. */
    @Test fun aSharedPageThatStandsStillCostsNextToNothing() {
        var deliver: (VideoFrame) -> Unit = {}
        val source = object : VideoSource {
            override val kind = VideoKind.SCREEN
            override fun start(onFrame: (VideoFrame) -> Unit) { deliver = onFrame }
            override fun stop() {}
        }
        val sentAt = mutableListOf<Pair<Long, Boolean>>()
        var at = 0L
        val encoder = object : VideoEncoder {
            override val codecId = CallVideoCodec.TEMPORAL_LAYERED
            override val codecName = H264
            override fun encode(frame: VideoFrame, forceKeyframe: Boolean, onChunk: (EncodedChunk) -> Unit) { sentAt += at to forceKeyframe }
            override fun close() {}
        }
        val limits = VideoLimits(true, 8 shl 20, null, "relayed", listOf(Shows(H264, 2160)))
        CallVideo(
            session = ai.ciris.mobile.shared.calls.CallSession("r", NoTransport, kotlinx.coroutines.GlobalScope),
            source = source, encoder = encoder, scope = kotlinx.coroutines.GlobalScope, render = { _, _, _ -> }, receive = false,
            sizing = StreamSizing(VideoKind.SCREEN, listOf(H264), limits = { limits }, nowMs = { at }),
        ).start()
        fun page(letter: Int) = VideoFrame(64, 32, ByteArray(64 * 32) { if (it == 100) letter.toByte() else 90 }, ByteArray(32 * 16), ByteArray(32 * 16), at * 1_000)
        for (i in 0 until 600) { at = i * 1_000L / 30; deliver(page(0)) }
        assertTrue(sentAt.size in 18..32, "${sentAt.size} of 600")
        assertTrue(sentAt.zipWithNext().all { (a, b) -> b.first - a.first <= 1_100 }, "never long enough for a viewer to take it away: $sentAt")
        val before = sentAt.size
        at += 33
        deliver(page(1))
        assertEquals(before + 1, sentAt.size, "a letter goes out at once")
        for (i in 2..31) { at += 33; deliver(page(i)) }
        assertTrue(sentAt.size - before >= 29, "and moving pages as often as they move: ${sentAt.size - before}")
    }

    /**
     * The node's word for the line can come before the call is ready, while the person already sees themselves: the first picture that is sent has its rate.
     * The pictures have the size the encoder was opened at, as a computer's 640x480 has: any other size opens a new one anyway, at the right rate.
     */
    @Test fun aWordFromBeforeTheCallIsReadyIsFollowed() {
        for (wordFirst in listOf(true, false)) {
            var deliver: (VideoFrame) -> Unit = {}
            val source = object : VideoSource {
                override val kind = VideoKind.CAMERA
                override fun start(onFrame: (VideoFrame) -> Unit) { deliver = onFrame }
                override fun stop() {}
            }
            val encoded = mutableListOf<Pair<Int, Boolean>>()
            fun at(rate: Int) = object : VideoEncoder {
                override val codecId = CallVideoCodec.AV1_SVC
                override val codecName = "fake"
                override fun encode(frame: VideoFrame, forceKeyframe: Boolean, onChunk: (EncodedChunk) -> Unit) { encoded += rate to forceKeyframe }
                override fun close() {}
            }
            var now = 0L
            var word: VideoLimits? = null
            var ready = false
            val sizing = StreamSizing(VideoKind.CAMERA, emptyList(), limits = { word }, bits = CallBitrate.Bits(70_000, 400_000), nowMs = { now })
            CallVideo(
                session = ai.ciris.mobile.shared.calls.CallSession("r", NoTransport, kotlinx.coroutines.GlobalScope),
                source = source, encoder = ResizingVideoEncoder(64, 48, at(sizing.rate)) { w, h -> assertEquals(64 to 48, w to h); at(sizing.rate) }, scope = kotlinx.coroutines.GlobalScope,
                render = { _, _, _ -> }, receive = false, canSend = { ready }, sizing = sizing,
            ).start()
            fun pictures(n: Int) = repeat(n) { now += 66; deliver(VideoFrame(64, 48, ByteArray(64 * 48), ByteArray(32 * 24), ByteArray(32 * 24), now * 1_000)) }
            pictures(3)
            if (wordFirst) word = VideoLimits(true, 8 shl 20, null, "local") else ready = true
            pictures(3)
            if (wordFirst) { assertEquals(emptyList(), encoded); ready = true } else word = VideoLimits(true, 8 shl 20, null, "local")
            val before = encoded.size
            pictures(3)
            assertEquals(listOf(400_000 to true, 400_000 to false, 400_000 to false), encoded.drop(before), "word first: $wordFirst")
        }
    }

    /** The sound goes the same way to the node as the picture: a picture that would only wait there is left out (CSD-134 §2.9). */
    @Test fun aPictureThatWouldWaitOnTheWayToTheNodeIsLeftOut() {
        var deliver: (VideoFrame) -> Unit = {}
        val source = object : VideoSource {
            override val kind = VideoKind.CAMERA
            override fun start(onFrame: (VideoFrame) -> Unit) { deliver = onFrame }
            override fun stop() {}
        }
        val encoded = mutableListOf<String>()
        val encoder = object : VideoEncoder {
            override val codecId = CallVideoCodec.AV1_SVC
            override val codecName = "fake"
            override fun encode(frame: VideoFrame, forceKeyframe: Boolean, onChunk: (EncodedChunk) -> Unit) { encoded += if (forceKeyframe) "key" else "inter" }
            override fun close() {}
        }
        var behind = 0L
        var out = 0
        CallVideo(
            session = ai.ciris.mobile.shared.calls.CallSession("r", NoTransport, kotlinx.coroutines.GlobalScope),
            source = source, encoder = encoder, scope = kotlinx.coroutines.GlobalScope,
            render = { _, _, _ -> }, receive = false, behindMs = { behind }, leftOut = { out },
        ).start()
        var n = 0L
        fun picture() = deliver(VideoFrame(2, 2, ByteArray(4), ByteArray(1), ByteArray(1), ++n * 33_000))
        picture(); picture()
        assertEquals(listOf("key", "inter"), encoded)
        behind = 150
        picture(); picture()
        assertEquals(2, encoded.size, "the frame before it is still on its way")
        behind = 0
        picture()
        assertEquals("inter", encoded.last(), "nothing that was encoded is missing, so nothing has to begin again")
        out = 1
        picture()
        assertEquals("key", encoded.last(), "a frame found no room: what follows needs nothing before it")
        picture()
        assertEquals("inter", encoded.last())
    }

    private object NoTransport :ai.ciris.mobile.shared.calls.CallTransport {
        override suspend fun join(room: String, video: Boolean) = error("not used")
        override suspend fun leave(room: String) = Unit
        override suspend fun openFrames(room: String) = error("not used")
    }

    /** An encoder that, like desktop's, refuses a frame of another size than its own. */
    private class StrictEncoder(val w: Int, val h: Int, val log: MutableList<String>) : VideoEncoder {
        override val codecId = CallVideoCodec.AV1_SVC
        override val codecName = "av1"
        override fun encode(frame: VideoFrame, forceKeyframe: Boolean, onChunk: (EncodedChunk) -> Unit) {
            require(frame.width == w && frame.height == h) { "encoder is ${w}x$h, frame ${frame.width}x${frame.height}" }
            log += "${w}x$h ${if (forceKeyframe) "key" else "inter"}"
        }
        override fun close() { log += "close ${w}x$h" }
    }

    private fun frame(w: Int, h: Int, timestampUs: Long = 0) =
        VideoFrame(w, h, ByteArray(w * h), ByteArray(w * h / 4), ByteArray(w * h / 4), timestampUs)

    /**
     * An encoder that answers later, as the web's does (WebCodecs): it holds the last
     * [HELD] frames it was given, and a frame's chunk comes out only when a later frame
     * pushes it. Told it is finished, it hands the held ones over in a task of its own
     * ([later], the page's queue, which the test runs when it chooses) and says it is
     * drained after them. Closed, it throws away what it still holds, as `close()` does.
     *
     * [finishes] false is the encoder as it was before it had a `finish` of its own:
     * the interface's, which holds nothing and so says drained at once.
     */
    private open class LateEncoder(
        val w: Int,
        val h: Int,
        val log: MutableList<String>,
        val later: MutableList<() -> Unit>,
        val finishes: Boolean = true,
    ) : VideoEncoder {
        private class Held(val n: Long, val key: Boolean, val onChunk: (EncodedChunk) -> Unit)
        private val held = ArrayDeque<Held>()
        private var closed = false

        override val codecId = CallVideoCodec.AV1_SVC
        override val codecName = "av1"

        init { log += "open ${w}x$h" }

        override fun encode(frame: VideoFrame, forceKeyframe: Boolean, onChunk: (EncodedChunk) -> Unit) {
            require(frame.width == w && frame.height == h) { "encoder is ${w}x$h, frame ${frame.width}x${frame.height}" }
            held.addLast(Held(frame.timestampUs / FRAME_US, forceKeyframe, onChunk))
            while (held.size > HELD) out(held.removeFirst())
        }

        private fun out(f: Held) {
            log += "${w}x$h frame ${f.n}${if (f.key) " key" else ""}"
            f.onChunk(EncodedChunk(Layer.BASE, byteArrayOf(f.n.toByte()), f.key))
        }

        override fun finish(onChunk: (EncodedChunk) -> Unit, onDrained: () -> Unit) {
            if (!finishes) return super.finish(onChunk, onDrained)
            later += {
                while (!closed && held.isNotEmpty()) out(held.removeFirst())
                onDrained()
            }
        }

        override fun close() {
            closed = true
            if (held.isNotEmpty()) log += "close ${w}x$h, ${held.size} frame(s) thrown away" else log += "close ${w}x$h"
            held.clear()
        }

        companion object {
            const val HELD = 3
            /** 15 pictures a second. */
            const val FRAME_US = 66_667L
        }
    }

    private fun MutableList<() -> Unit>.runAll() { while (isNotEmpty()) removeAt(0)() }

    /** Frame [n] of a 15-a-second source. */
    private fun nth(w: Int, h: Int, n: Int) = frame(w, h, n * LateEncoder.FRAME_US)

    @Test fun theFramesAnEncoderStillHoldsGoOutBeforeTheNewSizesKeyframe() {
        // Codex on PR #517: the web's encoder answers later, and closing it at a size change
        // threw away the frames it had accepted. A phone turned, a shared window resized.
        val log = mutableListOf<String>()
        val later = mutableListOf<() -> Unit>()
        val sent = mutableListOf<Int>()
        val e = ResizingVideoEncoder(640, 480, LateEncoder(640, 480, log, later)) { w, h -> LateEncoder(w, h, log, later) }
        for (n in 1..5) e.encode(nth(640, 480, n), n == 1) { sent += it.bytes[0].toInt() }
        assertEquals(listOf(1, 2), sent, "the encoder holds three")
        e.encode(nth(480, 640, 6), false) { sent += it.bytes[0].toInt() }
        assertEquals(listOf(1, 2), sent, "nothing can come out inside the call: the page has one thread")
        later.runAll()
        for (n in 7..9) e.encode(nth(480, 640, n), false) { sent += it.bytes[0].toInt() }
        println("[drain] sent: $sent")
        log.forEach { println("[drain] $it") }
        assertEquals(listOf(1, 2, 3, 4, 5, 6), sent, "every frame of the old size, then the new size's first")
        assertEquals(
            listOf(
                "open 640x480",
                "640x480 frame 1 key", "640x480 frame 2", "640x480 frame 3", "640x480 frame 4", "640x480 frame 5",
                "close 640x480",
                "open 480x640",
                "480x640 frame 6 key",
            ),
            log,
        )
    }

    @Test fun onlyTheNewestFrameWaitsAndASizeInBetweenGetsNoEncoder() {
        // A window dragged to a new size passes through many: none of those opens an encoder.
        val log = mutableListOf<String>()
        val later = mutableListOf<() -> Unit>()
        val sent = mutableListOf<Int>()
        val e = ResizingVideoEncoder(640, 480, LateEncoder(640, 480, log, later)) { w, h -> LateEncoder(w, h, log, later) }
        for (n in 1..4) e.encode(nth(640, 480, n), n == 1) { sent += it.bytes[0].toInt() }
        e.encode(nth(700, 500, 5), false) { sent += it.bytes[0].toInt() }
        e.encode(nth(800, 600, 6), false) { sent += it.bytes[0].toInt() }
        later.runAll()
        for (n in 7..9) e.encode(nth(800, 600, n), false) { sent += it.bytes[0].toInt() }
        assertEquals(listOf(1, 2, 3, 4, 6), sent)
        assertEquals(listOf("open 640x480", "open 800x600"), log.filter { it.startsWith("open") })
        assertTrue("800x600 frame 6 key" in log, "the frame that waited is the new size's keyframe: $log")
    }

    @Test fun anEncoderThatNeverSaysItIsDrainedCostsItsLastFramesAndNotTheStream() {
        val log = mutableListOf<String>()
        val later = mutableListOf<() -> Unit>()
        val sent = mutableListOf<Int>()
        val e = ResizingVideoEncoder(640, 480, LateEncoder(640, 480, log, later)) { w, h -> LateEncoder(w, h, log, later) }
        for (n in 1..4) e.encode(nth(640, 480, n), n == 1) { sent += it.bytes[0].toInt() }
        // The page never runs the task. The wait starts at frame 5; at 15 a second the limit
        // is passed between the 7th frame after it and the 8th.
        assertTrue(ResizingVideoEncoder.DRAIN_LIMIT_US in 7 * LateEncoder.FRAME_US..8 * LateEncoder.FRAME_US)
        for (n in 5..12) e.encode(nth(480, 640, n), false) { sent += it.bytes[0].toInt() }
        assertEquals(listOf(1), sent)
        assertEquals(listOf("open 640x480", "640x480 frame 1 key"), log, "still waiting at frame 12")
        for (n in 13..16) e.encode(nth(480, 640, n), false) { sent += it.bytes[0].toInt() }
        println("[drain] never drained: sent $sent")
        log.forEach { println("[drain] never drained: $it") }
        assertEquals(listOf(1, 13), sent, "the picture goes on from the frame that found the limit passed")
        assertEquals(
            listOf("open 640x480", "640x480 frame 1 key", "close 640x480, 3 frame(s) thrown away", "open 480x640", "480x640 frame 13 key"),
            log,
        )
        // The task runs after all: the encoder it belonged to is closed, and nothing is opened twice.
        later.runAll()
        assertEquals(2, log.count { it.startsWith("open") })
    }

    @Test fun closedWhileAnEncoderIsFinishingOpensNothing() {
        val log = mutableListOf<String>()
        val later = mutableListOf<() -> Unit>()
        val e = ResizingVideoEncoder(640, 480, LateEncoder(640, 480, log, later)) { w, h -> LateEncoder(w, h, log, later) }
        e.encode(nth(640, 480, 1), true) {}
        e.encode(nth(480, 640, 2), false) {}
        e.close()
        later.runAll()
        assertEquals(listOf("open 640x480", "close 640x480, 1 frame(s) thrown away"), log)
    }

    @Test fun anEncoderWithNoFinishOfItsOwnLosesWhatItHolds() {
        // What the web's encoder was: the interface's finish, which holds nothing to hand over.
        val log = mutableListOf<String>()
        val later = mutableListOf<() -> Unit>()
        val sent = mutableListOf<Int>()
        val e = ResizingVideoEncoder(640, 480, LateEncoder(640, 480, log, later, finishes = false)) { w, h -> LateEncoder(w, h, log, later, finishes = false) }
        for (n in 1..5) e.encode(nth(640, 480, n), n == 1) { sent += it.bytes[0].toInt() }
        e.encode(nth(480, 640, 6), false) { sent += it.bytes[0].toInt() }
        later.runAll()
        for (n in 7..9) e.encode(nth(480, 640, n), false) { sent += it.bytes[0].toInt() }
        assertEquals(listOf(1, 2, 6), sent, "frames 3, 4 and 5 were accepted and never sent")
        assertTrue("close 640x480, 3 frame(s) thrown away" in log, "$log")
    }

    @Test fun anEncoderFollowsTheSizeTheSourceReallySends() {
        // Run 45810495792: asked for 640x480, the test pattern sent 320x180, every frame refused.
        val log = mutableListOf<String>()
        val e = ResizingVideoEncoder(640, 480, StrictEncoder(640, 480, log)) { w, h -> StrictEncoder(w, h, log) }
        e.encode(frame(320, 180), false) {}
        e.encode(frame(320, 180), false) {}
        e.encode(frame(640, 480), false) {}
        assertEquals(listOf("close 640x480", "320x180 key", "320x180 inter", "close 320x180", "640x480 key"), log)
    }

    @Test fun aSizeWithNoEncoderSendsNothingAndTheNextSizeTriesAgain() {
        val log = mutableListOf<String>()
        val e = ResizingVideoEncoder(640, 480, StrictEncoder(640, 480, log)) { w, h -> if (w == 4) null else StrictEncoder(w, h, log) }
        e.encode(frame(4, 4), false) {}
        e.encode(frame(320, 180), false) {}
        assertEquals(listOf("close 640x480", "320x180 key"), log)
    }
}
