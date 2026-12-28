package ai.ciris.mobile.shared.calls.media

import ai.ciris.mobile.shared.calls.CallEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** CSD-134 §2.9: what decides the size of a picture, and that a call settles on one. */
class VideoLadderTest {
    private val home = VideoLimits(largeFrames = true, frameBudgetBytes = 8 shl 20, targetBps = null, path = "local")
    private fun most(l: VideoLimits?, power: DevicePower = DevicePower(), beside: Boolean = false, lines: Int = 2160) = largestStep(l, power, beside, lines)

    /** Every case settled with the server, what each side of a call can meet. */
    @Test fun whatEverybodyCanShow() {
        val mac = listOf(H264)
        val none = emptyList<String>()
        fun said(silent: Int, vararg shows: Pair<String, Int?>) = home.copy(silent = silent, shows = shows.map { Shows(it.first, it.second) })
        val rows = listOf(
            Triple("an older node: no message", null, mac) to SendAs.Today(),
            Triple("nobody else yet", home, mac) to SendAs.Today(),
            Triple("one new device", said(0, H264 to 2160, AV1 to 720), mac) to SendAs.Large(H264, 2160),
            Triple("the same, and this device sends nothing large", said(0, H264 to 2160, AV1 to 720), none) to SendAs.Today(720),
            Triple("one older device", said(1, AV1 to null), mac) to SendAs.Today(),
            Triple("an older one and a weak new one", said(1, AV1 to 360), mac) to SendAs.Today(360),
            Triple("a silent one beside H.264: not believed", said(1, H264 to 2160, AV1 to 720), mac) to SendAs.Today(720),
            Triple("a silent one, and an empty list", said(1), mac) to SendAs.Today(),
            Triple("nobody shows H.264 larger than today", said(0, H264 to 480, AV1 to 720), mac) to SendAs.Today(720),
            Triple("H.264 without a size", said(0, H264 to null, AV1 to 720), mac) to SendAs.Today(720),
            Triple("AV1 only, without a size", said(0, AV1 to null), mac) to SendAs.Today(),
            Triple("both large: the larger", said(0, H264 to 1080, AV1 to 2160), listOf(H264, AV1)) to SendAs.Large(AV1, 2160),
            Triple("nothing fits everybody", said(0), mac) to SendAs.NothingFits,
            Triple("only a codec of tomorrow", said(0, "av2" to 2160), mac) to SendAs.NothingFits,
            Triple("H.264 only, and this device sends none", said(0, H264 to 2160), none) to SendAs.NothingFits,
        )
        for ((given, want) in rows) assertEquals(want, sendAs(given.second, given.third), given.first)
    }

    @Test fun todaysSizeIsNeverMadeCoarserThanAsked() {
        assertEquals(VideoBox.SHARE, todayBox(VideoKind.SCREEN, null), "a silent device does not make a share coarser")
        assertEquals(VideoBox.CAMERA, todayBox(VideoKind.CAMERA, 720))
        assertEquals("480x360", VideoSizing.sentSize(640, 480, 0, todayBox(VideoKind.CAMERA, 360)).toString())
        assertEquals("640x360", VideoSizing.sentSize(1920, 1080, 0, todayBox(VideoKind.SCREEN, 360)).toString(), "the height is the shorter side")
        assertEquals("360x640", VideoSizing.sentSize(1080, 1920, 0, todayBox(VideoKind.SCREEN, 360)).toString())
    }

    @Test fun theNodesWordDecidesTheMost() {
        assertEquals(VideoStep.TODAY, most(null), "an older node says nothing")
        assertEquals(VideoStep.TODAY, most(home, lines = 0), "sent as today")
        assertEquals(VideoStep.P1080, most(home, lines = 1080))
        assertEquals(VideoStep.P1080, most(home, lines = 1200), "a step is never over what is shown")
        assertEquals(VideoStep.P2160, most(home))
        val ways = listOf("local" to VideoStep.P2160, "direct" to VideoStep.P2160, "unknown" to VideoStep.P720, "relayed" to VideoStep.P720, "a word of tomorrow" to VideoStep.P720, null to VideoStep.TODAY)
        for ((path, want) in ways) assertEquals(want, most(home.copy(path = path)), "at most, on $path")
        assertEquals(VideoStep.TODAY, most(home.copy(largeFrames = false, frameBudgetBytes = 200_000)), "an older device in the call: a large picture mostly does not arrive")
        assertEquals(400_000, rateFor(VideoStep.TODAY, home.copy(largeFrames = false)))
    }

    @Test fun theLinesRateDecidesToo() {
        assertEquals(VideoStep.P2160, most(home.copy(targetBps = 12_000_000)))
        assertEquals(VideoStep.P1440, most(home.copy(targetBps = 11_999_999)))
        assertEquals(VideoStep.P720, most(home.copy(targetBps = 3_000_000)))
        assertEquals(VideoStep.TODAY, most(home.copy(targetBps = 0)))
        assertEquals(12_000_000, rateFor(VideoStep.P2160, home.copy(targetBps = 12_000_000)))
        assertEquals(20_000_000, rateFor(VideoStep.P2160, home))
        assertEquals(0, rateFor(VideoStep.TODAY, home.copy(targetBps = 0)), "never over the word: a stream with too little is paused")
    }

    @Test fun batteryHeatAndAShareTakeLess() {
        assertEquals(VideoStep.P1080, most(home, DevicePower(onBattery = true)))
        assertEquals(VideoStep.P1080, most(home, DevicePower(heat = DeviceHeat.WARM)))
        assertEquals(VideoStep.P720, most(home, DevicePower(heat = DeviceHeat.HOT)))
        assertEquals(VideoStep.P720, most(home, beside = true))
    }

    /** A stream as the call runs it, a picture every 100 ms, with a clock and a word of the node's that the test sets. */
    private inner class Stream(var says: VideoLimits?, power: () -> DevicePower = { DevicePower() }) {
        var at = 0L
        val sizing = StreamSizing(VideoKind.CAMERA, listOf(H264), limits = { says }, power = power, nowMs = { at })
        fun lines(): Int = sizing.now()!!.step.lines
        /** The lines after [ms] in which everything went well. */
        fun after(ms: Int): Int { repeat(ms / 100) { at += 100; sizing.now(); sizing.encoded(true) }; return lines() }
        /** One keyframe asked for. */
        fun asked(): Int { sizing.lost(); return lines() }
        /** Two, half a second apart. */
        fun lost(): Int { asked(); at += 500; return asked() }
    }
    private fun on(path: String?) = home.copy(path = path, shows = listOf(Shows(H264, 2160), Shows(AV1, 720)))
    /** Half a minute into a call where nothing complained: at 2160 lines and their whole rate, and for longer than what was on its way when it got there. */
    private fun atTheTop() = Stream(on("local")).also { it.lines(); assertEquals(2160, it.after(30_000)) }

    /** The same for a shared screen: lines, and pictures a second. */
    private inner class Shared(var says: VideoLimits?) {
        var at = 0L
        val sizing = StreamSizing(VideoKind.SCREEN, listOf(H264), limits = { says }, nowMs = { at })
        fun now(): Pair<Int, Int?> = sizing.now()!!.let { it.step.lines to it.perSecond }
        fun after(ms: Int): Pair<Int, Int?> { repeat(ms / 100) { at += 100; sizing.now(); sizing.encoded(true) }; return now() }
        fun lost(): Pair<Int, Int?> { at += 1_300; sizing.now(); sizing.lost(); sizing.now(); at += 500; sizing.lost(); return now() }
    }

    /** A camera, and a shared screen beside it, as the call runs them: each asks for its part of one number. */
    private inner class Both(val sharing: Boolean, val large: Boolean) {
        var at = 0L
        var total: Long? = null
        var path = "local"
        private fun part(kind: VideoKind, shareAsks: Int?) = split.part(on(path).copy(targetBps = total, silent = if (large) 0 else 1), kind, shareAsks)
        private val split = SendSplit()
        val share = StreamSizing(VideoKind.SCREEN, listOf(H264), limits = { part(VideoKind.SCREEN, null) }, bits = CallBitrate.Bits(800_000, 800_000), nowMs = { at })
        val camera = StreamSizing(VideoKind.CAMERA, listOf(H264), limits = { part(VideoKind.CAMERA, share.asks.takeIf { sharing }) }, besideShare = { sharing && share.asks != null }, nowMs = { at })
        fun turn() { at += 100; if (sharing && share.now() != null) share.encoded(true); if (camera.now() != null) camera.encoded(true) }
        fun after(ms: Int) = repeat(ms / 100) { turn() }
        fun sum(): Long = SendSplit.SOUND_BPS + camera.rate + if (sharing) share.rate else 0
    }

    @Test fun allThatIsSentTogetherIsNeverMoreThanTheNodesNumber() {
        for (large in listOf(true, false)) for (sharing in listOf(false, true)) for (total in listOf(5_000_000L, 2_500_000, 1_050_000, 1_049_999, 500_000, 160_000)) for (late in listOf(false, true)) {
            val b = Both(sharing, large)
            val what = "$total, sharing=$sharing, large=$large, named late=$late"
            if (late) b.after(12_000)
            b.total = total
            // A lower word counts once it has stood for 1.5 s: until then the encoders there are go on.
            repeat(1_200) { i -> b.turn(); if (!late || i > 16) assertTrue(b.sum() <= total, "$what: ${b.sum()} at ${b.at}") }
            assertTrue(if (sharing) b.share.rate >= 100_000 else true, "$what: the share is sent")
            if (!sharing) assertEquals(false, b.camera.paused, "$what: a small picture before none")
            assertEquals(b.camera.paused, b.camera.rate == 0, what)
        }
        val b = Both(sharing = true, large = true).also { it.total = 5_000_000; it.after(180_000) } // the share climbs a size in 10 s, and the camera waits for what it leaves
        assertEquals(3_333_330, b.share.rate, "the shared screen first, all its lines, five times a second")
        assertEquals(5_000_000 - 50_000 - 3_333_330, b.camera.rate, "and the camera from what is left")
        // With 1 Mbit/s or more after the sound the person's small picture stays; under it the share runs alone.
        for ((total, camera, share) in listOf(Triple(2_500_000L, 150_000, 2_300_000), Triple(1_050_000L, 150_000, 850_000), Triple(1_049_999L, 0, 999_999), Triple(500_000L, 0, 416_665), Triple(160_000L, 0, 110_000))) {
            val x = Both(true, true).also { it.total = total; it.after(180_000) }
            assertEquals(camera to share, x.camera.rate to x.share.rate, "$total")
            assertEquals(camera == 0, x.camera.paused, "$total")
        }
    }

    /** Around the limit the small picture goes once, and comes back once there is clearly more. */
    @Test fun besideAShareTheSmallPictureDoesNotGoOnAndOff() {
        val b = Both(sharing = true, large = true).also { it.total = 1_500_000; it.after(12_000) }
        assertTrue(!b.camera.paused)
        var turns = 0
        var was = false
        fun run(ms: Int) = repeat(ms / 100) { b.turn(); if (b.camera.paused != was) { turns++; was = b.camera.paused } }
        repeat(20) { b.total = 1_000_000; run(2_000); b.total = 1_200_000; run(2_000) }
        assertEquals(1, turns, "it went once")
        assertTrue(b.camera.paused)
        b.total = 1_600_000; run(30_000)
        assertEquals(2, turns, "and came back once")
        assertTrue(b.camera.rate >= 150_000)
    }

    @Test fun aCameraWithTooLittleIsPausedAndDoesNotGoOnAndOff() {
        val b = Both(sharing = false, large = true).also { it.after(12_000) }
        var turns = 0
        var was = false
        fun run(ms: Int) = repeat(ms / 100) { b.turn(); if (b.camera.paused != was) { turns++; was = b.camera.paused } }
        repeat(20) { b.total = 90_000; run(2_000); b.total = 400_000; run(2_000) }
        assertEquals(1, turns, "a swinging line pauses it once")
        assertTrue(b.camera.paused)
        b.total = 118_000; run(60_000)
        assertTrue(b.camera.paused, "a little more is not clearly more")
        b.total = null; run(30_000)
        assertEquals(2, turns, "and back once")
        assertTrue(b.camera.rate > 0)
    }

    /** With an older device in the call it is AV1, whose encoder takes a rate only at its opening. */
    @Test fun todaysPictureFollowsTheRateInAFewSteps() {
        val b = Both(sharing = false, large = false).also { it.after(5_000) }
        assertEquals(400_000, b.camera.rate)
        val rates = mutableListOf<Int>()
        var openings = 0
        fun run(ms: Int) = repeat(ms / 100) { b.at += 100; b.camera.now()?.let { n -> if (n.codecChanged) { openings++; rates += n.rate } } }
        for (total in listOf(350_000L, 290_000, 210_000)) { b.total = total; run(5_000) }
        assertEquals(listOf(250_000, 150_000), rates, "300 and 240 are both the step under them")
        b.total = 2_000_000; run(40_000)
        assertEquals(400_000, b.camera.rate)
        assertTrue(openings <= 4, "$openings openings, a keyframe each")
    }

    /** Until the node has said its limits nothing follows the line, so the voice comes first; the first word decides, and no version. */
    @Test fun theFirstWordOfTheNodeTurnsTheRateLoose() {
        for ((kind, bits) in listOf(VideoKind.CAMERA to CallBitrate.Bits(80_000, 400_000), VideoKind.SCREEN to CallBitrate.Bits(50_000, 800_000))) {
            var at = 0L
            var says: VideoLimits? = null
            val s = StreamSizing(kind, listOf(H264), limits = { says }, bits = bits, nowMs = { at })
            fun rates(ms: Int) = (1..ms / 100).map { at += 100; s.now()!!.rate }.toSet()
            assertEquals(bits.unasked, s.rate, "$kind: what the first encoder is opened with")
            assertEquals(setOf(bits.unasked), rates(60_000), "$kind: a server that says nothing, however long the call")
            says = on("local").copy(silent = 1)
            assertTrue(s.now()!!.codecChanged, "$kind: another encoder, since this one takes a rate only at its opening")
            assertEquals(setOf(bits.followed), rates(5_000), "$kind: at once, and not in steps")
            says = on("local").copy(silent = 1, targetBps = 260_000)
            assertEquals(setOf(bits.followed), rates(1_300), "$kind: a dip")
            rates(400)
            assertEquals(if (kind.isShare) 200_000 else 250_000, s.rate, "$kind: and then as the line allows")
            // Another call of this room, with a new socket: its node has said nothing yet.
            says = null
            assertEquals(setOf(bits.unasked), rates(30_000), "$kind: a new socket")
        }
    }

    /** `large_frames: false` with somebody linked is an older device. It throws late sound away for good, so the rate stays low. */
    @Test fun anOlderDeviceInTheCallKeepsTheRateDown() {
        var at = 0L
        var says = on("local").copy(silent = 1)
        val s = StreamSizing(VideoKind.CAMERA, listOf(H264), limits = { says }, bits = CallBitrate.Bits(70_000, 400_000), nowMs = { at })
        fun rate(): Int { at += 100; return s.now()!!.rate }
        assertEquals(400_000, rate())
        says = says.copy(largeFrames = false)
        repeat(20) { assertEquals(400_000, rate(), "somebody joined, and the node does not know yet that they are new") }
        assertEquals(70_000, rate())
        repeat(300) { assertEquals(70_000, rate()) }
        says = says.copy(largeFrames = true)
        assertEquals(400_000, rate(), "it has left")
    }

    /** Alone in the call, or with the last link closed: `large_frames` is about nobody then. */
    @Test fun nobodyLinkedIsNotTakenForAnOlderDevice() {
        var at = 0L
        var says = VideoLimits(largeFrames = false, frameBudgetBytes = 200_000, targetBps = null, path = null)
        val s = StreamSizing(VideoKind.CAMERA, listOf(H264), limits = { says }, bits = CallBitrate.Bits(70_000, 400_000), nowMs = { at })
        fun rate(): Int { at += 100; return s.now()!!.rate }
        assertEquals(70_000, rate(), "the first word, with nobody there: nothing goes out")
        says = on("local").copy(silent = 1)
        assertEquals(400_000, rate(), "at once with the first link")
        says = says.copy(largeFrames = false, path = null)
        repeat(100) { assertEquals(400_000, rate(), "alone again: no older one, and no other encoder for nothing") }
    }

    /**
     * What is safe for an older device is little: 130 kbit/s in all (CIRISServer, 2026-12-26), 80 after the voice. That is less than
     * a picture is paused under otherwise, and exactly what a phone's camera is asked for then. Not a bit less may pause it.
     */
    @Test fun whatIsSafeForAnOlderDeviceIsEnoughForTheSmallPicture() {
        for (p in ai.ciris.mobile.shared.platform.Platform.entries) {
            var at = 0L
            var total = 130_000L
            val split = SendSplit()
            val bits = CallBitrate.of(VideoKind.CAMERA, p)
            val s = StreamSizing(VideoKind.CAMERA, listOf(H264), limits = { on("local").copy(largeFrames = false, silent = 1, targetBps = split.camera(total, null)) }, bits = bits, nowMs = { at })
            fun run(ms: Int) = repeat(ms / 100) { at += 100; s.now(); assertTrue(SendSplit.SOUND_BPS + s.rate <= total, "$p: ${s.rate} of $total with the voice") }
            run(20_000)
            assertEquals(false to bits.unasked, s.paused to s.rate, "$p")
            total = SendSplit.SOUND_BPS + bits.unasked; run(10_000)
            assertEquals(false to bits.unasked, s.paused to s.rate, "$p: just enough")
            total -= 1; repeat(16) { at += 100; s.now() }
            assertEquals(false to 50_000, s.paused to s.rate, "$p: a bit less, and it is the small picture")
            assertEquals(VideoBox.SMALL_CAMERA, s.now()!!.box)
            total = 130_000; run(60_000)
            assertEquals(50_000, s.rate, "$p: enough, and not clearly more")
            total = 160_000; run(14_000)
            assertEquals(false to bits.unasked, s.paused to s.rate, "$p: and back")
            total = 99_999; repeat(16) { at += 100; s.now() }
            assertTrue(s.paused, "$p: the voice alone")
        }
    }

    @Test fun whatIsUnaskedGoesThroughTheLineThatWasMeasured() {
        for (p in ai.ciris.mobile.shared.platform.Platform.entries) {
            val camera = CallBitrate.of(VideoKind.CAMERA, p)
            assertTrue(camera.unasked <= 150_000 && camera.followed == 400_000, "$p $camera")
            for (kind in listOf(VideoKind.SCREEN, VideoKind.WINDOW)) assertEquals(CallBitrate.Bits(CallBitrate.share(p), 800_000), CallBitrate.of(kind, p))
        }
    }

    @Test fun aCodecThatChangesDuringAPauseIsNotForgotten() {
        val b = Both(sharing = false, large = true).also { it.after(3_000) }
        b.total = 90_000; b.after(2_000)
        assertTrue(b.camera.paused)
        var older = on("local")
        var at = 0L
        val s = StreamSizing(VideoKind.CAMERA, listOf(H264), limits = { older }, nowMs = { at })
        assertTrue(s.now()!!.codecChanged, "from today's codec to H.264")
        older = older.copy(targetBps = 40_000)
        repeat(17) { at += 100; s.now() }
        assertNull(s.now())
        older = older.copy(silent = 1)
        repeat(21) { at += 100; assertNull(s.now()) }
        older = older.copy(targetBps = null)
        var n = s.now()
        while (n == null && at < 60_000) { at += 100; n = s.now() }
        assertTrue(n!!.codecChanged, "back, and in another codec than before")
        assertNull(s.codec)
    }

    /** A device that joins has not said yet what it shows. Large pictures wait for its word and do not shrink for everybody. */
    @Test fun aJoiningDeviceDoesNotShrinkThePictureOfAll() {
        val s = atTheTop()
        s.says = s.says!!.copy(largeFrames = false, silent = 1)
        assertEquals(2160, s.after(1_900))
        s.says = on("local")
        assertEquals(2160, s.after(5_000), "it is a new one")
        s.says = s.says!!.copy(largeFrames = false, silent = 1)
        assertEquals(480, s.after(2_200), "it is an older one")
    }

    @Test fun aSharedScreenGivesUpPicturesBeforeLines() {
        val s = Shared(on("local")).also { it.now() }
        assertEquals(2160 to 30, s.after(30_000))
        assertEquals(listOf(2160 to 15, 2160 to 5, 1440 to 5), List(3) { s.lost() })
        assertEquals(1_000_000 * 12 / 30 * 5, s.sizing.rate, "fewer pictures, less of the line")
        assertEquals(1440 to 15, s.after(10_100), "and gets the pictures back first")
        assertEquals(1440 to 30, s.after(10_000))
        assertEquals(2160 to 30, s.after(20_000))
    }

    @Test fun aSharedScreenOnASlowLineStaysReadable() {
        // 5 Mbit/s: a camera would go to 1080 lines; a screen keeps all of its own and comes less often.
        val s = Shared(on("local")).also { it.now() }
        s.after(30_000)
        s.says = on("local").copy(targetBps = 5_000_000)
        s.after(3_000)
        assertEquals(2160 to 5, s.now())
        assertTrue(s.sizing.rate <= 5_000_000)
        s.says = on("local").copy(targetBps = 8_000_000)
        assertEquals(2160 to 15, s.after(8_000))
        val tiny = Shared(on("local").copy(targetBps = 1_000_000)).also { it.now() }
        assertEquals(1080 to 5, tiny.after(60_000), "and there is an end to it")
    }

    @Test fun aSharedScreenIsNeverSmallerThanTodaysNorThinnedWhereNothingIsLarge() {
        assertEquals("960x1280", VideoSizing.sentSize(1024, 1366, 0, VideoStep.P720.box(VideoKind.WINDOW)).toString())
        assertEquals(480 to null, Shared(null).now())
        assertEquals(480 to null, Shared(on("local").copy(silent = 1)).now())
    }

    @Test fun aSharedPictureOverTheBudgetIsMadeSmallerAtOnce() {
        val s = Shared(on("local")).also { it.now() }
        s.after(30_000)
        s.sizing.overBudget()
        assertEquals(1440 to 30, s.now(), "fewer pictures would make none of them smaller")
    }

    @Test fun aCameraIsSentAtTheRateOfWhatItGives() {
        // What the camera gives, and what goes out after a quiet half minute at home: lines asked for, and the rate.
        for ((camera, lines, bps) in listOf(
            Triple(VideoSize(3840, 2160), 2160, 20_000_000), Triple(VideoSize(1920, 1080), 1080, 8_000_000), Triple(VideoSize(1080, 1920), 1080, 8_000_000),
            Triple(VideoSize(1280, 720), 720, 2_500_000), Triple(VideoSize(640, 480), 720, 2_500_000), Triple(VideoSize(1440, 1080), 1080, 8_000_000),
        )) {
            var at = 0L
            val s = StreamSizing(VideoKind.CAMERA, listOf(H264), limits = { on("local") }, nowMs = { at })
            repeat(300) { at += 100; s.now(camera); s.encoded(true) }
            assertEquals(lines, s.now(camera)!!.step.lines, "$camera")
            assertEquals(bps, s.rate, "$camera")
        }
    }

    @Test fun aComputerThatGetsHotSendsLess() {
        assertEquals(listOf(DeviceHeat.COOL, DeviceHeat.COOL, DeviceHeat.WARM, DeviceHeat.HOT), List(4) { DevicePower.appleHeat(it.toLong()) })
        var at = 0L
        var asked = 0
        var heat = DeviceHeat.COOL
        val power = PowerNow({ at }) { asked++; DevicePower(heat = heat) }
        val s = StreamSizing(VideoKind.CAMERA, listOf(H264), limits = { on("local") }, power = power::get, nowMs = { at })
        fun after(ms: Int): Int { repeat(ms / 100) { at += 100; s.now(); s.encoded(true) }; return s.now()!!.step.lines }
        assertEquals(2160, after(30_000))
        assertTrue(asked <= 7, "not for every picture: $asked")
        heat = DeviceHeat.HOT
        assertEquals(720, after(5_100))
        heat = DeviceHeat.COOL
        assertEquals(2160, after(60_000), "and back when it has cooled")
    }

    @Test fun nobodyBeginsAtFullRate() {
        for (path in listOf("local", "direct")) {
            val s = Stream(on(path))
            assertEquals(720, s.lines(), path)
            assertEquals(1_500_000, s.sizing.rate, "$path: small until something says what the line carries")
            s.after(3_300)
            assertEquals(1_500_000, s.sizing.rate, path)
            s.after(300)
            assertEquals(720 to 2_250_000, s.lines() to s.sizing.rate, path)
        }
        assertEquals(480, Stream(on(null)).lines(), "nobody linked")
    }

    /** A number is a ceiling from its first word on, and no reason to be there at once. */
    @Test fun theNodesFirstWordIsACeiling() {
        for ((named, want) in listOf(1_200_000L to 1_200_000, 2_000_000L to 1_500_000, 9_000_000L to 1_500_000)) {
            val s = Stream(on("direct")).also { it.lines() }
            s.after(1_000)
            assertEquals(1_500_000, s.sizing.rate)
            s.says = on("direct").copy(targetBps = named)
            s.after(100)
            assertEquals(want, s.sizing.rate, "$named")
            repeat(400) { s.after(100); assertTrue(s.sizing.rate <= named, "$named: ${s.sizing.rate}") }
            if (named > 1_500_000) assertEquals(named.toInt(), s.sizing.rate, "$named, and it gets there")
        }
    }

    /**
     * The pace the server's session ran whole at home and at 25 Mbit/s (2026-12-26): half as much again every 3.5 s, on every way.
     * `local` means that nothing is in between, and not that the line is a fast one.
     */
    @Test fun theClimbIsTheOneThatWasTested() {
        for (path in listOf("local", "direct")) {
            val s = Stream(on(path)).also { it.lines() }
            val said = mutableListOf(s.lines() to s.sizing.rate)
            repeat(300) { s.after(100); (s.lines() to s.sizing.rate).let { if (it != said.last()) said += it } }
            // At a size its whole rate is asked for and no more, so the rate the climb has got to shows where the size has room for it.
            assertEquals(
                listOf(720 to 1_500_000, 720 to 2_250_000, 720 to 2_500_000, 1080 to 5_062_500, 1440 to 7_593_750, 1440 to 11_390_625, 2160 to 17_085_937, 2160 to 20_000_000),
                said, path,
            )
        }
    }

    /** Asked for by the coordinator: nothing in between, and yet a line of 2 Mbit/s, whose number falls once it has backed up. */
    @Test fun nothingInBetweenAndASlowLineAllTheSame() {
        val s = Stream(on("local")).also { it.lines() }
        while (s.sizing.rate <= 2_000_000) s.after(100)
        assertEquals(720, s.lines(), "it is noticed at the first step over the line")
        assertTrue(s.sizing.rate <= 2_250_000, "and by an eighth: ${s.sizing.rate}")
        s.after(1_500)
        for (word in listOf(1_500_000, 1_200_000, 900_000, 600_000)) {
            s.says = on("local").copy(targetBps = word.toLong())
            repeat(10) { s.after(100); assertTrue(s.sizing.rate <= word, "${s.sizing.rate} of $word") }
        }
        repeat(600) { s.after(100); assertTrue(s.sizing.rate <= 600_000, "${s.sizing.rate}") }
        assertEquals(480, s.lines())
        s.says = on("local")
        var before = s.sizing.rate
        repeat(100) { s.after(100); assertTrue(s.sizing.rate <= before * 3L / 2 + 1, "lifted, and no jump: ${s.sizing.rate} after $before"); before = s.sizing.rate }
    }

    private val othersLines = listOf("relayed", "unknown", "a word of tomorrow")

    /** Somebody else's line may carry the picture there: 720 lines and 1.5 Mbit/s are the end, whatever the number is. */
    @Test fun onSomebodyElsesLineAPictureHasItsOwnCeiling() {
        for (path in othersLines) for (named in listOf(null, 5_000_000L, 90_000_000L)) {
            val b = Both(sharing = false, large = true).also { it.path = path; it.total = named; it.turn() }
            repeat(600) { b.turn(); assertEquals(720 to 1_500_000, b.camera.now()!!.step.lines to b.camera.rate, "$path, $named, at ${b.at}") }
        }
        for (path in listOf("local", "direct")) {
            val b = Both(sharing = false, large = true).also { it.path = path; it.total = 5_050_000; it.after(60_000) }
            assertEquals(5_000_000, b.camera.rate, "$path: this device's own line")
        }
    }

    @Test fun aLowerNumberOfTheNodesStaysTheLimitThere() {
        for (path in othersLines + "direct") {
            val said = on(path).copy(targetBps = 800_000)
            assertEquals(said, said.onItsWay(), path)
            val b = Both(sharing = false, large = true).also { it.path = path; it.total = 800_000; it.after(60_000) }
            assertEquals(750_000L, SendSplit().part(said, VideoKind.CAMERA, null).targetBps, path)
            assertTrue(b.sum() <= 800_000, "$path: ${b.sum()}")
        }
        val alone = on(null)
        assertEquals(alone, alone.onItsWay(), "nobody linked: nothing is sent to anybody")
    }

    @Test fun cameraAndSharedScreenHaveItTogetherThere() {
        for (path in othersLines) for (large in listOf(true, false)) for (named in listOf(null, 5_000_000L)) {
            val b = Both(sharing = true, large = large).also { it.path = path; it.total = named }
            repeat(1_200) { b.turn(); assertTrue(b.camera.rate + b.share.rate <= 1_500_000, "$path, $named, large=$large: ${b.camera.rate} and ${b.share.rate} at ${b.at}") }
            assertTrue(b.share.rate >= 800_000 && b.camera.rate >= 150_000, "$path: both are sent, ${b.share.rate} and ${b.camera.rate}")
        }
    }

    /** At once when the way gets worse, with no wait for a dip to pass; and better is no jump, nor the slow climb of a line that complained. */
    @Test fun theWayGetsWorseAndBetterInTheMiddle() {
        for (path in othersLines) for (sharing in listOf(false, true)) {
            val b = Both(sharing, large = true).also { it.path = "direct"; it.after(60_000) }
            assertTrue(b.sum() > 8_000_000, "$path: ${b.sum()}")
            b.path = path
            b.turn()
            assertTrue(b.sum() - SendSplit.SOUND_BPS <= 1_500_000, "$path, sharing=$sharing: ${b.sum()} with the next picture")
            b.after(20_000)
            assertTrue(b.sum() - SendSplit.SOUND_BPS <= 1_500_000)
            b.path = "direct"
            var before = b.sum()
            repeat(20) { b.turn(); assertTrue(b.sum() <= before * 3 / 2 + 1, "$path: no jump, ${b.sum()} after $before"); before = b.sum() }
            b.after(90_000)
            assertTrue(b.sum() > 8_000_000, "$path: and back, ${b.sum()}")
        }
        // A call that begins on a relay and gets its direct way a moment later climbs as one that began on it.
        val b = Both(sharing = false, large = true).also { it.path = "relayed"; it.after(5_000); it.path = "direct" }
        b.after(25_000)
        assertEquals(2160 to 20_000_000, b.camera.now()!!.step.lines to b.camera.rate)
    }

    /** What the node takes back for a line that is full is a complaint there as well. */
    @Test fun aLineThatComplainsOnTheWayIsStillAComplaint() {
        val b = Both(sharing = false, large = true).also { it.path = "relayed"; it.after(5_000); it.total = 800_000; it.after(5_000) }
        b.path = "direct"; b.total = null
        b.after(9_000)
        assertTrue(b.camera.now()!!.step.lines <= 720, "after a complaint the climb is the slow one")
    }

    /** A size is opened once its rate looks good at it, and another encoder, with its keyframe, comes with a size and not with a rate. */
    @Test fun eachSizeWaitsForItsRateAndOpensOneEncoder() {
        var at = 0L
        val s = StreamSizing(VideoKind.CAMERA, listOf(H264), limits = { on("direct") }, nowMs = { at })
        var openings = 0
        var was: VideoStep? = null
        val rates = mutableSetOf<Int>()
        repeat(400) {
            at += 100
            val now = s.now()!!
            assertTrue(now.rate >= now.step.enoughBps, "${now.step} at ${now.rate}")
            if (now.codecChanged || now.step != was) openings++
            was = now.step
            rates += now.rate
            s.encoded(true)
        }
        assertEquals(4, openings, "720, 1080, 1440 and 2160 lines")
        assertTrue(rates.size > openings, "$rates")
    }

    /** The number fell, or came for the first time: something has backed up, and for 10 s nothing larger is tried. */
    @Test fun noSizeGoesUpWithinTenSecondsOfAFall() {
        val s = Stream(on("direct")).also { it.lines() }
        s.after(10_400)
        assertEquals(720, s.lines())
        s.says = on("direct").copy(targetBps = 9_000_000)
        assertEquals(720, s.after(9_900), "a first number, far over what is sent")
        assertEquals(1080, s.after(5_000))
        s.says = on("direct").copy(targetBps = 8_500_000)
        assertEquals(1080, s.after(9_900), "and a fall, over what is sent as well")
        // Gone altogether: still not the time, for the rate either.
        s.says = on("direct").copy(targetBps = 5_000_000)
        s.after(1_600)
        s.says = on("direct")
        val rate = s.sizing.rate
        s.after(8_000)
        assertEquals(1080 to rate, s.lines() to s.sizing.rate)
    }

    /** What was never sent tells nothing about the line. */
    @Test fun aRateThatCouldNotBeSentIsNotClimbedTo() {
        var hot = true
        val s = Stream(on("direct"), { DevicePower(heat = if (hot) DeviceHeat.HOT else DeviceHeat.COOL) }).also { it.lines() }
        s.after(120_000)
        hot = false
        s.after(100)
        assertEquals(720 to 2_500_000, s.lines() to s.sizing.rate)
        assertEquals(720, s.after(3_000))
        assertEquals(1080, s.after(5_000), "from 2.5 on at the same pace")
        assertTrue(s.sizing.rate <= 5_700_000, "${s.sizing.rate}")
    }

    /** Somebody joins who has not said what they show: for the 2 s that is waited nothing climbs. */
    @Test fun nothingClimbsWhileSomebodyJoins() {
        val s = Stream(on("direct")).also { it.lines() }
        s.after(3_400)
        s.says = s.says!!.copy(largeFrames = false, silent = 1)
        s.after(1_900)
        assertEquals(720 to 1_500_000, s.lines() to s.sizing.rate)
    }

    /** Without a number a camera and a shared screen climb as one. */
    @Test fun withoutANumberTheTwoTogetherClimbAtMostAQuarterFaster() {
        val b = Both(sharing = true, large = true)
        var pace = 1_500_000.0
        repeat(300) { i -> if (i > 0 && i % 35 == 0) pace *= 1.5; b.turn(); assertTrue(b.camera.rate + b.share.rate <= maxOf(pace * 1.25, pace + 150_000), "${b.camera.rate} and ${b.share.rate} at ${b.at}") }
    }

    /**
     * The line the server's session measured: 10 Mbit/s up. A picture over that starves the sound. Here the node does ask
     * for keyframes, once a second; where it says nothing at all, nothing in this file can know.
     */
    @Test fun aSlowUplinkIsLeftAloneSoon() {
        val s = Stream(on("local")).also { it.lines() }
        var over = 0
        repeat(600) { i ->
            s.after(100)
            if (s.sizing.rate > 10_000_000) { over += 100; if (i % 10 == 0) s.sizing.lost() }
        }
        assertTrue(over in 100..9_000, "$over ms of a minute over what the line carries")
        assertEquals(1080, s.lines(), "and at what it carries in the end")
    }

    /** Measured by CIRISServer 2026-12-25: two asks at the start of a call where all was well, 6 to 19 where the line was too small. */
    @Test fun oneKeyframeAskedForIsChanceAndTwoAreTooMuch() {
        val s = atTheTop()
        assertEquals(2160, s.asked(), "chance")
        s.at += 5_100
        assertEquals(2160, s.asked(), "and again chance, long after it")
        s.at += 4_900
        assertEquals(1440, s.asked(), "two within five seconds")
        s.at += 900
        assertEquals(1440, s.lost(), "what was on its way when the size changed")
        s.at += 1_000
        assertEquals(1080, s.lost(), "and still too much")
        assertEquals(1080, s.after(9_000), "no quick climb any more")
        // 19 of them in half a minute, as in the worst cell: down to the floor, and nothing under it.
        val worst = atTheTop()
        repeat(19) { worst.at += 1_600; worst.asked() }
        assertEquals(480, worst.lines())
    }

    /** The round of 2026-12-25: a side that sent 2.5 of 10 Mbit/s was asked once and went to 360 lines for half a minute. */
    @Test fun oneAskDoesNotTakeASmallPictureDown() {
        val s = Stream(on("direct")).also { it.lines() }
        s.after(5_000)
        assertEquals(720, s.asked())
        assertEquals(720, s.after(9_000), "though the climb waits")
        assertEquals(1080, s.after(5_000))
    }

    /** On a line of 5 Mbit/s the node named rates, then none, while the line was still full. */
    @Test fun aRateThatIsLiftedIsNoPermissionToJump() {
        val s = atTheTop()
        for (bps in listOf(6_900_000L, 3_900_000, 1_600_000, 360_000)) { s.says = on("local").copy(targetBps = bps); s.after(1_000) }
        s.after(3_000)
        val size = s.lines()
        val rate = s.sizing.rate
        s.says = on("local")
        assertEquals(size, s.lines())
        assertEquals(rate, s.sizing.rate, "the last rate stays")
        var before = s.sizing.rate
        var steps = 0
        repeat(1_200) { // two minutes
            val lines = s.lines()
            s.after(100)
            if (s.lines() != lines) steps++
            else assertTrue(s.sizing.rate <= maxOf(before * 3L / 2, 151_000L), "${s.sizing.rate} after $before")
            before = s.sizing.rate
        }
        assertEquals(2160, s.lines(), "and it gets there")
        assertEquals(20_000_000, s.sizing.rate)
        assertTrue(steps <= 4)
    }

    /** Where the picture asks for less than the line carries, the node's number grows without end. */
    @Test fun aHighRateIsACeilingAndNoReasonToHurry() {
        fun climb(then: VideoLimits): Int {
            val s = atTheTop()
            s.says = on("local").copy(targetBps = 2_000_000)
            s.after(4_000)
            assertEquals(720, s.lines())
            s.says = then
            var ms = 0
            while (s.lines() < 2160) { s.after(100); ms += 100 }
            return ms
        }
        val lifted = climb(on("local"))
        assertTrue(lifted > 25_000, "$lifted ms")
        val absurd = listOf(21_500_000L, 90_000_000, 4_000_000_000_000).map { climb(on("local").copy(targetBps = it)) }
        assertTrue(absurd.toSet().size == 1 && absurd[0] > 25_000, "$absurd")
        val fresh = Stream(on("local").copy(targetBps = 4_000_000_000_000)).also { it.lines() }
        assertEquals(1_500_000, fresh.sizing.rate, "nor at the beginning")
    }

    /** 21 Mbit/s into a line of 5: the link died after 9 s and was back after 26. */
    @Test fun aLinkThatDiedOfThePictureIsNotGivenItAgain() {
        val s = atTheTop()
        s.says = on(null)
        assertEquals(480, s.lines(), "at once")
        s.at += 26_000
        s.says = on("local")
        assertEquals(720, s.lines(), "from the beginning")
        assertEquals(1_500_000, s.sizing.rate)
        assertEquals(720, s.after(9_000), "and not as quickly")
        assertTrue(s.sizing.rate <= 2_500_000)
        assertEquals(2160, s.after(60_000), "though it gets there")
    }

    /** One picture goes to all: while one of several can't be reached the others keep it, and when they are back it begins small for all, for a while. */
    @Test fun oneOfSeveralGoesAndComesBack() {
        val s = atTheTop()
        assertEquals(2160, s.after(26_000), "their link closed: nothing changes for the others")
        s.sizing.linkBack()
        assertEquals(720, s.lines())
        assertEquals(1_500_000, s.sizing.rate)
        assertEquals(2160, s.after(60_000), "not for good")
        val small = Stream(on("direct")).also { it.lines() }
        small.after(3_000)
        small.sizing.linkBack()
        assertEquals(720, small.lines(), "no larger by it either")
    }

    @Test fun aKeyframeAskedForAtTheBeginningIsNoLoss() {
        val s = Stream(on("local")).also { it.lines() }
        s.after(500)
        assertEquals(720, s.lost(), "somebody has no picture yet")
        assertEquals(1080, s.after(9_600), "and the climb goes on")
    }

    @Test fun whatFailedRestsLongerEachTime() {
        val s = atTheTop()
        s.lost()
        assertEquals(1440, s.after(29_000))
        assertEquals(2160, s.after(2_000))
        s.after(1_500)
        s.lost()
        assertEquals(1440, s.after(59_000))
        assertEquals(2160, s.after(2_000))
    }

    @Test fun aRateTheNodeNames() {
        val named = Stream(on("direct").copy(targetBps = 50_000_000)).also { it.lines() }
        assertEquals(2160, named.after(31_000), "it is what the line carries, and that is enough")
        var before = 2160
        for ((bps, lines) in listOf(13_000_000 to 2160, 9_000_000 to 1440, 3_000_000 to 720)) {
            named.says = on("direct").copy(targetBps = bps.toLong())
            assertEquals(before, named.lines(), "$bps: the size waits")
            assertTrue(named.sizing.rate <= bps, "${named.sizing.rate} of $bps: the rate does not")
            assertEquals(before, named.after(2_400), "$bps, a little less than long enough")
            assertEquals(lines, named.after(200), "$bps, and it stayed")
            before = lines
        }
    }

    /** What CIRISEdge measured on a line of 10 Mbit/s: a first word soon after the start, then between 10 and 6.5, every four seconds. */
    @Test fun aRateThatSwingsMovesTheRateAndNotTheSize() {
        val s = Stream(on("local")).also { it.lines() }
        s.after(24_000)
        var changes = 0
        var last = s.lines()
        repeat(1_800) { i -> // three minutes
            val into = i % 40 / 40.0
            s.says = on("local").copy(targetBps = (10_000_000 - 3_500_000 * into).toLong())
            val now = s.after(100)
            assertTrue(s.sizing.rate <= s.says!!.targetBps!!, "the rate is obeyed each time")
            if (now != last) changes++
            last = now
            if (i > 60) assertEquals(1440, now, "at ${i / 10.0} s")
        }
        assertEquals(1, changes, "from 2160 to what the best of it carries, once")
        s.says = on("local")
        assertEquals(1440, s.after(9_000), "the limit is gone")
        assertEquals(2160, s.after(35_000), "and it climbs again")
    }

    @Test fun aSmallDropDoesNotEndTheClimb() {
        val s = Stream(on("local").copy(targetBps = 40_000_000)).also { it.lines() }
        s.after(1_000)
        s.says = on("local").copy(targetBps = 38_000_000)
        assertEquals(2160, s.after(21_000), "still the quick climb")
    }

    @Test fun theWayChangesInTheMiddle() {
        val s = atTheTop()
        s.says = on("direct")
        assertEquals(2160, s.lines(), "what has proved itself stays: the two ends may word one link differently")
        assertEquals(1440, s.lost())
        val other = atTheTop()
        other.says = on("relayed")
        assertEquals(720, other.lines(), "somebody else's line, at once")
        other.says = on("local")
        assertEquals(720, other.after(9_000), "and back up slowly, so a word that comes and goes makes no jumps")
        other.says = on(null)
        assertEquals(480, other.lines(), "nobody linked")
        other.says = on("local")
        assertEquals(720, other.lines(), "linked again: from the beginning")
        assertEquals(720, other.after(9_000), "and slowly")
        assertEquals(2160, other.after(50_000))
    }

    @Test fun anOlderDeviceComesAndGoes() {
        val s = atTheTop()
        s.says = on("local").copy(largeFrames = false, silent = 1, shows = listOf(Shows(AV1, null)))
        assertEquals(480, s.after(2_200))
        assertNull(s.sizing.codec, "and AV1 again")
        s.says = on("local")
        assertEquals(720, s.lines())
        assertEquals(2160, s.after(22_000), "it left")
    }

    /** At 2160 lines since the 3.9th second, 10.5 s after its beginning. */
    private fun top() = VideoLadder().also { l ->
        l.allow(VideoStep.P2160, -6_600, quickly = true)
        for (at in listOf(-3_100L, 400L, 3_900L)) l.encoded(true, at)
        assertEquals(VideoStep.P2160, l.step)
    }

    @Test fun lessTakesEffectAtOnceAndMoreIsClimbedTo() {
        val l = top()
        assertEquals(VideoStep.P1080, l.allow(VideoStep.P1080, 5_000, quickly = true))
        assertEquals(VideoStep.P1080, l.allow(VideoStep.P2160, 6_000, quickly = true))
        assertEquals(VideoStep.P1080, l.encoded(true, 14_999))
        assertEquals(VideoStep.P1440, l.encoded(true, 15_000))
        assertEquals(VideoStep.P1440, l.encoded(true, 24_999))
        assertEquals(VideoStep.P2160, l.encoded(true, 25_000))
        assertEquals(VideoStep.P2160, l.encoded(true, 99_000), "and there it stays")
    }

    @Test fun oneSlowPictureIsNoReasonTwoSecondsAre() {
        val l = top()
        assertEquals(VideoStep.P2160, l.encoded(false, 10_000))
        assertEquals(VideoStep.P2160, l.encoded(true, 10_033))
        assertEquals(VideoStep.P2160, l.encoded(false, 12_200), "the slow time began again")
        assertEquals(VideoStep.P2160, l.encoded(false, 14_199))
        assertEquals(VideoStep.P1440, l.encoded(false, 14_200))
    }

    @Test fun aSpellOfSlowPicturesEndsTheQuickClimbAndOneDoesNot() {
        val one = VideoLadder().also { it.allow(VideoStep.P2160, 0, quickly = true); it.encoded(false, 40); it.encoded(true, 80) }
        assertEquals(VideoStep.P1080, one.encoded(true, 3_500), "a new encoder's first picture is always late")
        val spell = VideoLadder().also { l -> l.allow(VideoStep.P2160, 0, quickly = true); for (at in 0L..300L step 50) l.encoded(false, at) }
        assertEquals(VideoStep.P720, spell.encoded(true, 9_000))
        assertEquals(VideoStep.P1080, spell.encoded(true, 10_300))
    }

    @Test fun aPictureOverTheBudgetIsAStepDownAtOnce() {
        val l = VideoLadder().also { it.allow(VideoStep.P1080, 0, quickly = true) }
        assertEquals(VideoStep.P1080, l.encoded(true, 3_500))
        assertEquals(VideoStep.P720, l.overBudget(3_600))
        assertEquals(VideoStep.TODAY, l.overBudget(3_640))
        assertEquals(VideoStep.TODAY, l.overBudget(3_680), "there is nothing under today's size")
    }

    /** A machine that can do 1440 and never 2160, for ten minutes: the tries get rarer, and it is at 1440 nearly all of the time. */
    @Test fun aCallSettles() {
        val l = VideoLadder()
        l.allow(VideoStep.P2160, 0, quickly = true)
        val tries = mutableListOf<Long>()
        var at = 0L
        var high = 0
        var before = l.step
        while (at < 600_000) {
            val now = l.encoded(l.step < VideoStep.P2160, at)
            if (now == VideoStep.P2160) high++
            if (now == VideoStep.P2160 && before != VideoStep.P2160) tries += at
            before = now
            assertTrue(at < 11_000 || now >= VideoStep.P1440, "never under what it manages: $now at $at")
            at += 33
        }
        val waits = tries.zipWithNext { a, b -> b - a }
        assertTrue(tries.size in 3..8, "tries at $tries")
        assertTrue(waits.zipWithNext().all { (a, b) -> b >= a - 100 }, "each wait is at least the one before: $waits")
        assertTrue(high * 33 < 20_000, "$high pictures at a size it cannot do")
    }

    @Test fun aSizeIsNamedOnlyWhereItIsThatSize() {
        assertEquals("4K", sizeName(3840, 2160))
        assertEquals("4K", sizeName(2160, 3840))
        assertEquals("1440p", sizeName(3838, 2158))
        assertEquals("1080p", sizeName(1920, 1080))
        assertEquals("720p", sizeName(1280, 720))
        assertNull(sizeName(640, 480))
    }

    @Test fun aSmallCameraIsNeverMadeLarger() {
        val box = VideoStep.P2160.box(VideoKind.CAMERA)
        assertEquals("1920x1080", VideoSizing.sentSize(1920, 1080, 0, box).toString())
        assertEquals("2160x3840", VideoSizing.sentSize(3840, 2160, 90, box).toString())
        assertEquals("640x360", VideoSizing.sentSize(3840, 2160, 0, VideoStep.TODAY.box(VideoKind.CAMERA)).toString())
        assertEquals("1280x720", VideoSizing.sentSize(3840, 2160, 0, VideoStep.TODAY.box(VideoKind.SCREEN)).toString())
    }

    @Test fun whatThisDeviceShowsIsSaidAsTheServerReadsIt() {
        assertEquals("""[{"codec":"h264","max_height":2160},{"codec":"av1"}]""", showsJson(listOf(Shows(H264, 2160), Shows(AV1, null))).toString())
    }

    @Test fun theMessageIsReadAsTheServerWroteIt() {
        assertEquals(
            CallEvent.VideoLimitsSaid(VideoLimits(false, 200_000, null, "local")),
            CallEvent.parse("""{"type":"video_limits","large_frames":false,"frame_budget_bytes":200000,"target_bps":null,"path":"local"}"""),
        )
        assertEquals(
            CallEvent.VideoLimitsSaid(VideoLimits(true, 8_388_608, 9_000_000, null)),
            CallEvent.parse("""{"type":"video_limits","large_frames":true,"frame_budget_bytes":8388608,"target_bps":9000000,"path":null}"""),
        )
        assertEquals(
            CallEvent.VideoLimitsSaid(VideoLimits(true, 8_388_608, null, "local", listOf(Shows("h264", 2160), Shows("av1", null)), silent = 1)),
            CallEvent.parse("""{"type":"video_limits","large_frames":true,"frame_budget_bytes":8388608,"target_bps":null,"path":"local","silent":1,"shows":[{"codec":"h264","max_height":2160},{"codec":"av1","max_height":null},{"max_height":3}]}"""),
        )
        assertEquals(null, (CallEvent.parse("""{"type":"video_limits","large_frames":true,"shows":null}""") as CallEvent.VideoLimitsSaid).limits.shows)
        // What cannot be read counts as the careful value, and never costs the message.
        assertEquals(CallEvent.VideoLimitsSaid(VideoLimits(false, null, null, null)), CallEvent.parse("""{"type":"video_limits","large_frames":"true","frame_budget_bytes":"many"}"""))
    }
}
