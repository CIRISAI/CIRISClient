package ai.ciris.mobile.shared.calls.media

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.calls.CallSession
import ai.ciris.mobile.shared.calls.CallShare
import ai.ciris.mobile.shared.calls.CallState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The call matrix (CSD-134): two clients in one call through two real nodes,
 * one cell at a time, each cell saying what it MEASURED at the other end.
 *
 *     python3 -m testing.gate.call_matrix --node-binary <ciris-server> --work <dir>
 *
 * stands the two nodes up, claims and pairs them, and runs this test with
 * `CIRIS_CALL_MATRIX` naming the run (node addresses, sessions, the room, the
 * cells asked for, where the results go). Without it this test says "not run".
 *
 * What is real: the node's call routes and frames sockets ([CIRISApiClient]'s
 * call transport), [CallSession], [CallShare], [CallAudio], [CallVideo], this
 * desktop's Opus and AV1, and test mode's supplied media ([SuppliedMedia], the
 * files `/inject-media` names): a recording for the microphone and a Y4M clip
 * for the camera or the screen. What is not: the screen ([CallViewModel] and
 * the call screens are another check's) and the sound card.
 *
 * By default the two join ONE call and every cell is run in it: a cell is about
 * what a call carries. With `call_per_cell` in the run's file (the runner's
 * `--call-per-cell`) each cell is run in a call of its own, made
 * `wait_between_calls_s` seconds after the leaves of the call before were answered;
 * each row then says when its call was started and whether the two saw each
 * other, and the `call_again` row says how many of those calls connected. (On
 * ciris-server 0.7.1, edge 47.4.4, a call made at once after another mostly did
 * not: CIRISEdge#1148.)
 *
 * A cell waits for what it needs to have happened (a quiet line, so many frames
 * heard, so many pictures decoded) and fails by naming what did not. It never
 * sleeps for a fixed time and judges what happened to be there.
 */
class CallMatrixTest {
    private class Clip(val w: Int, val h: Int, val frames: Int = 15, val fps: Int = 15)

    /** What one side brings to a cell. */
    private class Setup(
        /** The microphone's recording is this pitch; null is no microphone at all. */
        val voiceHz: Int? = null,
        val camera: Clip? = null,
        /** The camera's clip changes to this one once the first has been seen. */
        val cameraThen: Clip? = null,
        val share: Clip? = null,
        /** The camera was asked for and did not open (in use by another program). */
        val cameraBusy: Boolean = false,
        /** The microphone hears the speaker through a room, and an echo canceller is between it and the call. */
        val echoRoom: Boolean = false,
        /** The recording is a voice of this many seconds, not a tone. */
        val voiceSeconds: Double = 0.0,
    )

    private class Cell(val name: String, val what: String, val a: Setup, val b: Setup, val judge: Judge.() -> Unit)

    /** One stream of pictures as the other side decoded it. */
    private class Pictures {
        val sizes = mutableListOf<String>()
        val numbers = mutableListOf<Int>()
        var count = 0
        var sideways = 0
        var firstNanos = 0L
        var lastCorners = listOf<Int>()
    }

    /** What one side received. */
    private class Received {
        val audioFrames = ConcurrentHashMap<String, Int>()
        val pitches = mutableListOf<Double>()
        var loudSum = 0.0
        var loudCount = 0L
        var allSum = 0.0
        var allCount = 0L
        val video = LinkedHashMap<String, Pictures>()

        @Synchronized fun heard(publisher: String, pcm: ShortArray) {
            audioFrames.merge(publisher, 1, Int::plus)
            var e = 0.0
            for (s in pcm) e += s.toDouble() * s
            allSum += e; allCount += pcm.size
            MeasuringSink.pitchOf(pcm)?.let { pitches += it; loudSum += e; loudCount += pcm.size }
        }

        @Synchronized fun saw(stream: ByteArray, f: VideoFrame) {
            val p = video.getOrPut(stream.joinToString("") { "%02x".format(it) }) { Pictures() }
            if (p.count == 0) p.firstNanos = System.nanoTime()
            p.count++
            val size = "${f.width}x${f.height}"
            if (p.sizes.lastOrNull() != size) p.sizes += size
            p.numbers += MarkedPicture.number(f)
            p.lastCorners = MarkedPicture.corners(f)
            if (!MarkedPicture.upright(f)) p.sideways++
        }

        @Synchronized fun frames() = audioFrames.values.sum()
        @Synchronized fun pitch(): Double? = pitches.takeIf { it.size >= 10 }?.sorted()?.let { it[it.size / 2] }
        @Synchronized fun loudDbfs(): Double? = if (loudCount == 0L) null else dbfs(loudSum, loudCount)
        @Synchronized fun allDbfs(): Double? = if (allCount == 0L) null else dbfs(allSum, allCount)
        @Synchronized fun pictures(): List<Pictures> = video.values.toList()
        @Synchronized fun camera(): Pictures? = video.values.firstOrNull()
    }

    /** The findings of a cell, and the words for what failed. */
    private class Judge(val a: Side, val b: Side) {
        val measured = LinkedHashMap<String, String>()
        fun note(key: String, value: Any?) { measured[key] = value.toString() }
        fun check(ok: Boolean, what: () -> String) { if (!ok) throw AssertionError(what()) }
    }

    private class Failed(message: String) : Exception(message)

    /**
     * One person's device for the whole run: its node, its session, and the one call
     * every cell is run in. Setting a call up and taking it down is the session's
     * business and has its own check; a cell here is about what the call carries.
     */
    private inner class Client(val name: String, val url: String, token: String, val room: String) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private val api = CIRISApiClient(url, token)
        /** What the node's share route answered when it was not a share, which [CallShare] keeps to itself. */
        @Volatile var shareStartFailure: String? = null
        /** Share stops the node has been asked for and the asking is over, so a new start is not undone by an old stop. */
        val shareStops = java.util.concurrent.atomic.AtomicInteger()
        val transport: ai.ciris.mobile.shared.calls.CallTransport = api.callTransport(url, scope).let { real ->
            object : ai.ciris.mobile.shared.calls.CallTransport by real {
                override suspend fun startShare(room: String) = try {
                    real.startShare(room)
                } catch (e: Exception) {
                    // The kind of failure and its words; a share's route carries no ticket.
                    shareStartFailure = "${e::class.simpleName}: ${e.message?.take(160)}"
                    throw e
                }
                override suspend fun stopShare(room: String) = try { real.stopShare(room) } finally { shareStops.incrementAndGet() }
            }
        }
        val session = CallSession(room, transport, scope)
        /** When a frame last came in, so a cell starts on a quiet line and not on the last cell's tail. */
        @Volatile var lastFrameNanos = 0L

        init {
            scope.launch { session.frames.collect { lastFrameNanos = System.nanoTime() } }
        }

        fun inCall(): CallState.InCall? = session.state.value as? CallState.InCall

        /**
         * Out of the call, and the node has said so before this returns. [CallSession.leave]
         * is "left" at once and tells the node in the background; a run that closed before
         * that reached the node left the node holding a member who had gone.
         */
        fun leave(): String? {
            val wasIn = inCall() != null
            runCatching { session.leave() }
            val unanswered = if (!wasIn) null else runCatching {
                runBlocking { kotlinx.coroutines.withTimeout(15_000) { transport.leave(room, ai.ciris.mobile.shared.calls.LeaveReason.LEFT) } }
            }.exceptionOrNull()?.let { "$name's leave was not answered by the node: ${it::class.simpleName}" }
            scope.cancel()
            return unanswered
        }
    }

    /** One person's device in one cell: what it sends there and what it received there. */
    private inner class Side(val client: Client, val setup: Setup) {
        val name = client.name
        private val room = client.room
        val scope = CoroutineScope(SupervisorJob(client.scope.coroutineContext[kotlinx.coroutines.Job]) + Dispatchers.Default)
        val dir: File = Files.createTempDirectory("ciris-matrix-$name").toFile()
        private val transport = client.transport
        val session = client.session
        private val shareOf = CallShare(room, transport, scope)
        val received = Received()
        val media = SuppliedMedia({ true }, JvmMediaFiles { dir.absolutePath })
        private val devices = TestModeDevices(object : CallMediaDevices {
            override suspend fun microphone(): AudioSource? = null
            override fun speaker(): AudioSink? = null
            override suspend fun camera(): VideoSource? = null
        }, scope, media)
        private var audio: CallAudio? = null
        var video: CallVideo? = null
        private var shareVideo: CallVideo? = null
        private var cameraSource: SwitchingSource? = null
        var sentAudioDbfs: Double? = null
        val echoLines = mutableListOf<String>()
        var cameraFailure: String? = null
        @Volatile var firstSentNanos = 0L
        @Volatile var keyframesAsked = 0

        fun writeFiles() {
            val hz = setup.voiceHz
            if (hz != null) {
                val pcm = if (setup.voiceSeconds > 0) {
                    TestVoice.voice(setup.voiceSeconds, seed = 3, pitchHz = hz.toDouble(), level = -20.0).map { it.roundToInt().coerceIn(-32768, 32767).toShort() }.toShortArray()
                } else {
                    ShortArray(48_000) { i -> (sin(2 * PI * hz * i / 48_000) * 8000).roundToInt().toShort() }
                }
                var e = 0.0
                for (s in pcm) e += s.toDouble() * s
                sentAudioDbfs = dbfs(e, pcm.size.toLong())
                val bytes = ByteArray(pcm.size * 2)
                for (i in pcm.indices) { bytes[2 * i] = pcm[i].toByte(); bytes[2 * i + 1] = (pcm[i].toInt() shr 8).toByte() }
                File(dir, "microphone.wav").writeBytes(TestClips.wav(bytes))
            }
            setup.camera?.let { MarkedPicture.writeY4m(File(dir, "camera.y4m"), it.w, it.h, it.frames, it.fps) }
            setup.cameraThen?.let { MarkedPicture.writeY4m(File(dir, "camera-then.y4m"), it.w, it.h, it.frames, it.fps) }
            setup.share?.let { MarkedPicture.writeY4m(File(dir, "screen.y4m"), it.w, it.h, it.frames, 5) }
        }

        /** Sound and pictures start, as they do once the node says the call is on. */
        fun startMedia() = runBlocking {
            val sink = object : AudioSink {
                override fun play(publisher: String, pcm: ShortArray) = received.heard(publisher, pcm)
                override fun remove(publisher: String) {}
                override fun stop() {}
            }
            val mic: AudioSource = when {
                setup.echoRoom -> EchoRoomMicrophone(echoLines)
                setup.voiceHz == null -> NoMicrophone
                else -> devices.microphone() ?: throw Failed("$name: the supplied recording was refused: ${media.nameOf(SuppliedKind.MICROPHONE)}")
            }
            val speaker: AudioSink = if (mic is EchoRoomMicrophone) mic.speaker(sink) else sink
            audio = CallAudio(session, mic, speaker, scope).also { it.start() }
            var source: VideoSource? = null
            if (setup.cameraBusy) {
                // What a camera another program holds gives: a device that does not open, and says why.
                val busy = FfmpegCaptureSource(VideoKind.CAMERA, "image2", File(dir, "no-such-camera").absolutePath, listOf(emptyMap()), 15)
                if (!busy.open()) cameraFailure = busy.failure else source = busy
            } else if (setup.camera != null) {
                val first = devices.camera() ?: throw Failed("$name: the supplied clip was refused")
                source = SwitchingSource(first).also { cameraSource = it }
            }
            val encoder = source?.let {
                val open = { w: Int, h: Int -> createDesktopVideoEncoder(DesktopVideoCodec.AV1, w, h, 15, 400_000) }
                ResizingVideoEncoder(640, 480, open(640, 480) ?: throw Failed("$name: no AV1 encoder on this machine"), open)
            }
            video = CallVideo(
                session = session, source = source, encoder = encoder, scope = scope,
                render = { _, stream, frame -> received.saw(stream, frame) },
                publish = { f -> if (firstSentNanos == 0L) firstSentNanos = System.nanoTime(); session.publish(f) },
            ).also { it.start() }
            // The node asks for a keyframe when someone starts to watch; the call screen's
            // model passes that on to the sender, and so does this.
            scope.launch { session.keyframeWanted.collect { keyframesAsked++; video?.requestKeyframe(); shareVideo?.requestKeyframe() } }
        }

        /** The camera's second clip takes over from the first (a size change mid-call). */
        fun switchCamera() {
            val clip = Y4mClip.open(JvmMediaFiles { dir.absolutePath }.open(File(dir, "camera-then.y4m").absolutePath))
            cameraSource?.switchTo(FileVideoSource(scope, clip, VideoKind.CAMERA, SuppliedMedia.CAMERA_MAX_W, SuppliedMedia.CAMERA_MAX_H))
        }

        /** Each start of the share that the node did not answer usably, in this cell. */
        val shareStartsLost = mutableListOf<String>()

        /**
         * The share is started, as a person would start it again when it did not take:
         * up to three times. A start that got no usable answer is kept in
         * [shareStartsLost] and FAILS the cell at its end; trying again is only so that
         * what the share carries is still measured on a run where a start was lost.
         */
        fun startShare() {
            for (attempt in 1..SHARE_STARTS) {
                client.shareStartFailure = null
                val stops = client.shareStops.get()
                shareOf.start()
                await("$name's share to be started by the node", 30.0, { "state ${shareOf.state.value}" }) {
                    val s = shareOf.state.value
                    if (s is CallShare.State.Refused) throw Failed("$name's share was refused: ${s.reasonId}")
                    s is CallShare.State.Sharing || s is CallShare.State.NotKnown
                }
                if (shareOf.state.value is CallShare.State.Sharing) break
                shareStartsLost += client.shareStartFailure ?: "no reason kept"
                if (attempt == SHARE_STARTS) throw Failed("$name's share did not start in $SHARE_STARTS tries: $shareStartsLost")
                // CallShare tells the node to stop what it may have started; that is over before the next start.
                await("$name's lost start to be cleared at the node", 20.0) { client.shareStops.get() > stops }
            }
            val screen = when (val s = media.video(SuppliedKind.SCREEN, scope, SuppliedMedia.SCREEN_MAX_W, SuppliedMedia.SCREEN_MAX_H)) {
                is Supply.Ready -> s.source
                else -> throw Failed("$name: the supplied screen clip was not taken: $s")
            }
            val open = { w: Int, h: Int -> createDesktopVideoEncoder(DesktopVideoCodec.AV1, w, h, 5, 800_000) }
            val enc = ResizingVideoEncoder(1280, 720, open(1280, 720) ?: throw Failed("$name: no AV1 encoder at 1280x720"), open)
            shareVideo = CallVideo(
                session = session, source = screen, encoder = enc, scope = scope,
                render = { _, _, _ -> }, publish = shareOf::publish, receive = false,
            ).also { it.start() }
        }

        /**
         * The share is started and stopped [times] times, nothing sent on it: what is
         * counted is the node's answer to each start. Returns what each lost start got.
         */
        fun shareStarts(times: Int): List<String> {
            val lost = mutableListOf<String>()
            repeat(times) { i ->
                client.shareStartFailure = null
                val stops = client.shareStops.get()
                shareOf.start()
                await("$name's share start ${i + 1} of $times to be answered", 30.0, { "state ${shareOf.state.value}" }) {
                    val s = shareOf.state.value
                    if (s is CallShare.State.Refused) throw Failed("$name's share start ${i + 1} was refused: ${s.reasonId}")
                    s is CallShare.State.Sharing || s is CallShare.State.NotKnown
                }
                // A start that took is stopped by this; one that did not, CallShare has already asked the node to stop.
                if (shareOf.state.value is CallShare.State.Sharing) shareOf.stop() else lost += client.shareStartFailure ?: "no reason kept"
                await("$name's share stop ${i + 1} of $times to be answered", 20.0) { client.shareStops.get() > stops }
            }
            return lost
        }

        /** This cell's sound and pictures stop; the call stays up for the next cell. */
        fun stopMedia() {
            runCatching { shareVideo?.stop() }
            runCatching { shareOf.stop() }
            runCatching { video?.stop() }
            runCatching { audio?.stop() }
        }

        fun close() {
            scope.cancel()
            dir.deleteRecursively()
        }
    }

    /** A person with no microphone: the call is joined and nothing is said. */
    private object NoMicrophone : AudioSource {
        override fun start(onFrame: (ShortArray) -> Unit) {}
        override fun stop() {}
    }

    /** A camera source whose clip can be replaced while it runs. */
    private class SwitchingSource(private var current: VideoSource) : VideoSource {
        override val kind get() = current.kind
        private var onFrame: ((VideoFrame) -> Unit)? = null
        override fun start(onFrame: (VideoFrame) -> Unit) { this.onFrame = onFrame; current.start(onFrame) }
        fun switchTo(next: VideoSource) {
            current.stop()
            current = next
            onFrame?.let { next.start(it) }
        }
        override fun stop() = current.stop()
    }

    /**
     * A microphone in a room with the speaker: what the call plays comes back
     * 120 ms later with two reflections and a little room noise, nobody here is
     * talking, and this desktop's [EchoCanceller] stands between the microphone
     * and the call, as it does on a real desktop. Its ten-second log lines are kept.
     */
    private class EchoRoomMicrophone(private val lines: MutableList<String>) : AudioSource {
        private val aec = EchoCanceller().also { c -> c.report = { synchronized(lines) { lines += it } } }
        private val played = FloatArray(48_000 * 4)
        private var written = 0L
        private val queue = LinkedBlockingQueue<ShortArray>()
        private var thread: Thread? = null
        @Volatile private var running = false
        private val rnd = java.util.Random(11)

        fun speaker(inner: AudioSink) = object : AudioSink {
            override fun play(publisher: String, pcm: ShortArray) {
                inner.play(publisher, pcm)
                aec.farEnd(pcm)
                val mic = ShortArray(pcm.size)
                synchronized(played) {
                    for (s in pcm) { played[(written % played.size).toInt()] = s.toFloat(); written++ }
                    for (i in pcm.indices) {
                        val at = written - pcm.size + i
                        var v = rnd.nextGaussian() * NOISE
                        for ((delay, gain) in PATH) if (at - delay >= 0) v += gain * played[((at - delay) % played.size).toInt()]
                        mic[i] = v.roundToInt().coerceIn(-32768, 32767).toShort()
                    }
                }
                queue.offer(mic)
            }
            override fun remove(publisher: String) = inner.remove(publisher)
            override fun stop() = inner.stop()
        }

        override fun start(onFrame: (ShortArray) -> Unit) {
            running = true
            thread = Thread {
                while (running) {
                    val mic = queue.poll(100, TimeUnit.MILLISECONDS) ?: continue
                    onFrame(aec.capture(mic))
                }
            }.also { it.isDaemon = true; it.start() }
        }

        override fun stop() { running = false }

        private companion object {
            /** Samples of delay and gain: the direct path at 120 ms and two reflections. */
            val PATH = listOf(5760 to 0.5, 6490 to 0.2, 7930 to 0.1)
            /** Room noise at about -55 dBFS. */
            const val NOISE = 58.0
        }
    }

    private fun await(what: String, seconds: Double, detail: () -> String = { "" }, done: () -> Boolean) {
        val deadline = System.nanoTime() + (seconds * 1e9).toLong()
        while (true) {
            if (done()) return
            if (System.nanoTime() > deadline) throw Failed("waited ${seconds.roundToInt()} s for $what" + detail().let { if (it.isEmpty()) "" else " ($it)" })
            Thread.sleep(25)
        }
    }

    private fun cells(): List<Cell> {
        fun video(name: String, clip: Clip, want: String) = Cell(
            name, "A's camera hands over ${clip.w}x${clip.h}; B decodes it",
            Setup(voiceHz = 660, camera = clip), Setup(voiceHz = 880),
        ) {
            await("B to decode 30 pictures from A", 40.0, { "decoded ${b.received.camera()?.count ?: 0}" }) { (b.received.camera()?.count ?: 0) >= 30 }
            val p = b.received.camera()!!
            pictures("B decoded", p, a)
            check(p.sizes == listOf(want)) { "B decoded ${p.sizes}, and the rule gives $want for ${clip.w}x${clip.h}" }
            inOrder("B", p, clip.frames)
            audioBothWays()
        }
        return listOf(
            Cell("audio_only", "both talk, no camera", Setup(voiceHz = 660), Setup(voiceHz = 880)) {
                audioBothWays()
                check(a.received.pictures().isEmpty() && b.received.pictures().isEmpty()) { "a picture was decoded in a call with no camera" }
            },
            video("video_640x480", Clip(640, 480), "640x480"),
            video("video_1280x720", Clip(1280, 720), "640x360"),
            video("video_1920x1080", Clip(1920, 1080, frames = 8), "640x360"),
            video("video_portrait_480x640", Clip(480, 640), "480x640"),
            video("video_portrait_720x1280", Clip(720, 1280), "360x640"),
            video("video_not_16_854x480", Clip(854, 480), "640x360"),
            Cell(
                "video_size_changes", "A's camera changes from 640x480 to portrait 480x640 mid-call",
                Setup(voiceHz = 660, camera = Clip(640, 480), cameraThen = Clip(480, 640)), Setup(voiceHz = 880),
            ) {
                await("B to decode 20 pictures at the first size", 40.0) { (b.received.camera()?.count ?: 0) >= 20 }
                a.switchCamera()
                await("B to decode 20 pictures at the second size", 40.0, { "sizes ${b.received.camera()?.sizes}" }) {
                    val p = b.received.camera()!!
                    synchronized(b.received) { p.sizes.size >= 2 && p.numbers.size >= 45 }
                }
                val p = b.received.camera()!!
                pictures("B decoded", p, a)
                check(p.sizes == listOf("640x480", "480x640")) { "B decoded ${p.sizes}: each size once, the old one never again" }
                check(p.sideways == 0) { "${p.sideways} pictures were not upright" }
                note("size changes A counted", a.video?.sendStats?.sizeChanges)
                check(a.video?.sendStats?.sizeChanges == 1L) { "A counted ${a.video?.sendStats?.sizeChanges} size changes, and there was one" }
            },
            Cell(
                "screen_share", "A shares a 1920x1080 screen beside its camera",
                Setup(voiceHz = 660, camera = Clip(640, 480), share = Clip(1920, 1080, frames = 6, fps = 5)), Setup(voiceHz = 880),
            ) {
                a.startShare()
                await("B to decode two streams from A, 10 pictures of the share", 60.0, { "streams ${b.received.pictures().map { it.sizes to it.count }}" }) {
                    b.received.pictures().any { "1280x720" in it.sizes && it.count >= 10 } && b.received.pictures().any { "640x480" in it.sizes && it.count >= 20 }
                }
                val share = b.received.pictures().first { "1280x720" in it.sizes }
                val camera = b.received.pictures().first { "640x480" in it.sizes }
                pictures("B decoded the share", share, null)
                pictures("B decoded the camera", camera, a)
                check(share.sizes == listOf("1280x720")) { "the share was decoded at ${share.sizes}, and the rule gives 1280x720" }
                inOrder("the share at B", share, 6)
                inOrder("the camera at B", camera, 15)
                note("A's share started on try", a.shareStartsLost.size + 1)
                check(a.shareStartsLost.isEmpty()) { "the share was measured, but A had to start it ${a.shareStartsLost.size + 1} times: the node's answer to a start was lost (${a.shareStartsLost.joinToString("; ")})" }
            },
            Cell(
                "share_starts", "A starts and stops a share twenty times: every start is answered",
                Setup(voiceHz = 660), Setup(voiceHz = 880),
            ) {
                val lost = a.shareStarts(SHARE_STARTS_COUNTED)
                val kinds = lost.groupingBy { it }.eachCount().map { "${it.value} x ${it.key}" }.joinToString("; ")
                note("share starts answered", "${SHARE_STARTS_COUNTED - lost.size} of $SHARE_STARTS_COUNTED")
                if (lost.isNotEmpty()) note("what the lost starts got", kinds)
                check(lost.isEmpty()) { "${lost.size} of $SHARE_STARTS_COUNTED share starts got no usable answer from the node ($kinds)" }
            },
            Cell("camera_missing", "A has no camera; B has one", Setup(voiceHz = 660), Setup(voiceHz = 880, camera = Clip(640, 480))) {
                await("A to decode 30 pictures from B", 40.0) { (a.received.camera()?.count ?: 0) >= 30 }
                audioBothWays()
                pictures("A decoded", a.received.camera()!!, b)
                check(b.received.pictures().isEmpty()) { "B decoded a picture from A, who has no camera" }
                note("B decoded from A", "0 pictures")
            },
            Cell("camera_busy", "A's camera does not open; the call goes on with sound", Setup(voiceHz = 660, cameraBusy = true), Setup(voiceHz = 880, camera = Clip(640, 480))) {
                await("A to decode 30 pictures from B", 40.0) { (a.received.camera()?.count ?: 0) >= 30 }
                audioBothWays()
                check(!a.cameraFailure.isNullOrBlank()) { "the camera that did not open gave no reason" }
                note("A's camera said", a.cameraFailure?.take(80))
                check(b.received.pictures().isEmpty()) { "B decoded a picture from A, whose camera did not open" }
            },
            Cell("microphone_missing", "A has no microphone; B talks", Setup(voiceHz = null, camera = Clip(640, 480)), Setup(voiceHz = 880)) {
                await("A to hear 100 frames from B", 40.0, { "heard ${a.received.frames()}" }) { a.received.frames() >= 100 }
                await("B to decode 30 pictures from A", 40.0) { (b.received.camera()?.count ?: 0) >= 30 }
                heard("A", a, b, 880)
                note("B heard from A", "${b.received.frames()} frames")
                check(b.received.frames() == 0) { "B heard ${b.received.frames()} frames from A, who has no microphone" }
            },
            Cell("clip_ends", "A's one-second clip ends and starts again, twice", Setup(voiceHz = 660, camera = Clip(640, 480, frames = 15)), Setup(voiceHz = 880)) {
                await("B to decode 50 pictures from A (the clip three times over)", 40.0) { (b.received.camera()?.count ?: 0) >= 50 }
                val p = b.received.camera()!!
                pictures("B decoded", p, a)
                inOrder("B", p, 15)
                note("the clip ran", "${"%.1f".format(p.numbers.size / 15.0)} times")
                audioBothWays()
            },
            Cell(
                "both_sending", "both cameras and both voices at once",
                Setup(voiceHz = 660, camera = Clip(640, 480)), Setup(voiceHz = 880, camera = Clip(480, 640)),
            ) {
                await("each to decode 30 pictures from the other", 40.0, { "A ${a.received.camera()?.count ?: 0}, B ${b.received.camera()?.count ?: 0}" }) {
                    (a.received.camera()?.count ?: 0) >= 30 && (b.received.camera()?.count ?: 0) >= 30
                }
                pictures("A decoded", a.received.camera()!!, b)
                pictures("B decoded", b.received.camera()!!, a)
                check(a.received.camera()!!.sizes == listOf("480x640")) { "A decoded ${a.received.camera()!!.sizes}, sent 480x640" }
                check(b.received.camera()!!.sizes == listOf("640x480")) { "B decoded ${b.received.camera()!!.sizes}, sent 640x480" }
                inOrder("A", a.received.camera()!!, 15)
                inOrder("B", b.received.camera()!!, 15)
                audioBothWays()
            },
            Cell(
                "echo", "B talks for 22 s; A's microphone hears B through a room, behind the echo canceller",
                Setup(echoRoom = true), Setup(voiceHz = 125, voiceSeconds = 22.0),
            ) {
                await("the second [echo] line from A's canceller (20 s of call)", 45.0, { "lines ${a.echoLines.size}" }) {
                    synchronized(a.echoLines) { a.echoLines.count { it.startsWith("[echo]") } >= 2 }
                }
                val lines = synchronized(a.echoLines) { a.echoLines.toList() }
                val reductions = lines.filter { it.startsWith("[echo]") }.mapNotNull { Regex("reduction=(-?[0-9.]+)dB").find(it)?.groupValues?.get(1)?.toDouble() }
                note("[echo] lines", lines.filter { it.startsWith("[echo]") }.joinToString(" | "))
                note("[noise] lines", lines.filter { it.startsWith("[noise]") }.joinToString(" | "))
                note("B's voice as sent", "${f1(b.sentAudioDbfs)} dBFS")
                note("A heard B at", "${f1(a.received.loudDbfs())} dBFS over ${a.received.frames()} frames")
                note("B heard its own voice back at", "${f1(b.received.allDbfs())} dBFS over ${b.received.frames()} frames")
                check(reductions.size >= 2 && reductions[1] >= ECHO_DB) { "the [echo] line's reduction in the second ten seconds is ${reductions.getOrNull(1)} dB, under $ECHO_DB: $reductions" }
            },
        )
    }

    private fun f1(v: Double?) = v?.let { "%.1f".format(it) } ?: "nothing"

    /** [who] heard [from]'s recording: frames, its pitch, and its level against what was sent. */
    private fun Judge.heard(who: String, listener: Side, from: Side, hz: Int) {
        val r = listener.received
        val pitch = r.pitch()
        val level = r.loudDbfs()
        note("$who heard", "${r.frames()} frames, ${pitch?.roundToInt()} Hz (sent $hz), ${f1(level)} dBFS (sent ${f1(from.sentAudioDbfs)})")
        check(pitch != null && abs(pitch - hz) < 40) { "$who heard ${pitch?.roundToInt()} Hz over ${r.pitches.size} loud frames, and ${from.name} sent $hz Hz" }
        check(level != null && abs(level - from.sentAudioDbfs!!) < LEVEL_DB) { "$who heard ${f1(level)} dBFS, and ${from.name} sent ${f1(from.sentAudioDbfs)} dBFS: more than $LEVEL_DB dB apart" }
    }

    private fun Judge.audioBothWays() {
        await("each to hear 100 frames (2 s) from the other", 40.0, { "A heard ${a.received.frames()}, B heard ${b.received.frames()}" }) {
            a.received.frames() >= 100 && b.received.frames() >= 100
        }
        heard("A", a, b, b.setup.voiceHz!!)
        heard("B", b, a, a.setup.voiceHz!!)
    }

    /** The picture's facts into the record, and upright checked. [sender] gives the time to the first picture. */
    private fun Judge.pictures(label: String, p: Pictures, sender: Side?) {
        val first = sender?.takeIf { it.firstSentNanos != 0L }?.let { " first picture ${(p.firstNanos - it.firstSentNanos) / 1_000_000} ms after the first encoded frame left," } ?: ""
        note(label, "${p.count} pictures at ${p.sizes},$first corners ${p.lastCorners}, ${p.sideways} not upright" +
            (sender?.let { "; the node asked ${it.name} for a keyframe ${it.keyframesAsked} time(s)" } ?: ""))
        check(p.sideways == 0) { "$label ${p.sideways} of ${p.count} pictures that were not upright (corners ${p.lastCorners}, sent ${MarkedPicture.CORNERS})" }
    }

    /**
     * Every picture once and in turn: none frozen, none going back. [wrap] is the
     * clip's length, after which it starts again. A frame that never arrived is a
     * gap, and is counted.
     */
    private fun Judge.inOrder(who: String, p: Pictures, wrap: Int) {
        val n = synchronized(p) { p.numbers.toList() }
        var repeats = 0; var back = 0; var gaps = 0
        for (i in 1 until n.size) {
            val step = ((n[i] % wrap) - (n[i - 1] % wrap) + wrap) % wrap
            when {
                step == 1 -> {}
                step == 0 -> repeats++
                step > wrap / 2 -> back++
                else -> gaps++
            }
        }
        note("$who's pictures in turn", "${n.size} pictures: $repeats repeated, $back out of turn, $gaps gaps")
        check(repeats == 0 && back == 0) { "$who saw $repeats pictures repeated and $back out of turn of ${n.size}: ${n.takeLast(40)}" }
        check(gaps <= n.size / 20) { "$who saw $gaps gaps in ${n.size} pictures: ${n.takeLast(40)}" }
    }

    private fun run(cell: Cell, a: Side, b: Side, ofTheCall: Map<String, String> = emptyMap()): JsonObject {
        val judge = Judge(a, b)
        judge.measured += ofTheCall
        val t0 = System.nanoTime()
        var failure: String? = null
        try {
            for (side in listOf(a, b)) {
                val st = side.session.state.value
                if (st !is CallState.InCall) throw Failed("${side.name} is no longer in the call: $st")
            }
            a.writeFiles(); b.writeFiles()
            // The last cell's frames have all arrived, so none of them is counted as this cell's.
            await("the line to be quiet after the last cell", 15.0) {
                val now = System.nanoTime()
                now - a.client.lastFrameNanos > QUIET_NANOS && now - b.client.lastFrameNanos > QUIET_NANOS
            }
            a.startMedia(); b.startMedia()
            cell.judge(judge)
        } catch (e: Failed) {
            failure = e.message
        } catch (e: AssertionError) {
            failure = e.message
        } catch (e: Exception) {
            failure = "${e::class.simpleName}: ${e.message}"
        } finally {
            a.stopMedia(); b.stopMedia()
            a.close(); b.close()
        }
        val seconds = (System.nanoTime() - t0) / 1e9
        println("[matrix] ${cell.name}: ${if (failure == null) "ran" else "FAILED: $failure"} (${"%.1f".format(seconds)} s)")
        for ((k, v) in judge.measured) println("[matrix]   $k: $v")
        return buildJsonObject {
            put("name", cell.name)
            put("what", cell.what)
            put("status", if (failure == null) "ran" else "failed")
            failure?.let { put("failure", it) }
            put("seconds", seconds)
            put("measured", JsonObject(judge.measured.mapValues { JsonPrimitive(it.value) }))
        }
    }

    /**
     * Both join, and each sees the other within [seesWithin] seconds. Returns what
     * did not happen, in its own words, or null; [facts] takes what it took.
     */
    private fun setUp(a: Client, b: Client, seesWithin: Double, facts: MutableMap<String, String>): String? {
        val t0 = System.nanoTime()
        return try {
            a.session.join(true)
            await("A to be in the call", 60.0, { "state ${a.session.state.value::class.simpleName}" }) { refusedOr(a) }
            facts["A's join was answered after"] = "${(System.nanoTime() - t0) / 1_000_000} ms"
            b.session.join(true)
            await("B to be in the call", 60.0, { "state ${b.session.state.value::class.simpleName}" }) { refusedOr(b) }
            facts["both joined after"] = "${(System.nanoTime() - t0) / 1_000_000} ms"
            await("each to see the other in the call", seesWithin, { "A sees ${a.inCall()?.attendees?.size}, B sees ${b.inCall()?.attendees?.size}" }) {
                a.inCall()?.attendees?.isNotEmpty() == true && b.inCall()?.attendees?.isNotEmpty() == true
            }
            facts["each saw the other after"] = "${(System.nanoTime() - t0) / 1_000_000} ms"
            null
        } catch (e: Failed) {
            e.message
        }
    }

    private fun refusedOr(s: Client): Boolean {
        val st = s.session.state.value
        if (st is CallState.Refused) throw Failed("${s.name}'s join was refused: ${st.reasonId}")
        if (st is CallState.NotConnected) throw Failed("${s.name}'s join got no answer, or its frames socket did not open")
        if (st is CallState.Left) throw Failed("${s.name} left the call as it joined: ${st.reason}")
        return st is CallState.InCall
    }

    @Test fun theMatrix() {
        val path = System.getenv("CIRIS_CALL_MATRIX")?.takeIf { it.isNotBlank() }
            ?: return println("[matrix] not run: CIRIS_CALL_MATRIX names no run (python3 -m testing.gate.call_matrix stands two nodes up and sets it)")
        if (!Ffmpeg.loaded) error("the matrix needs this desktop's codecs: ${Ffmpeg.error}")
        val spec = Json.parseToJsonElement(File(path).readText()).jsonObject
        fun text(o: JsonObject, k: String) = o.getValue(k).jsonPrimitive.content
        val room = text(spec, "room")
        val asked = spec["cells"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
        val all = cells()
        val unknown = asked - all.map { it.name }.toSet()
        check(unknown.isEmpty()) { "no such cell: $unknown (cells: ${all.map { it.name }})" }
        val results = mutableListOf<JsonObject>()
        fun client(name: String, key: String) = spec.getValue(key).jsonObject.let { Client(name, text(it, "url"), text(it, "token"), room) }
        val perCell = spec["call_per_cell"]?.jsonPrimitive?.content == "true"
        val waitBetween = spec["wait_between_calls_s"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: 0.0
        fun row(name: String, t0: Long, facts: Map<String, String>, failure: String?) = buildJsonObject {
            put("name", name)
            put("status", if (failure == null) "ran" else "failed")
            failure?.let { put("failure", it) }
            put("seconds", (System.nanoTime() - t0) / 1e9)
            put("measured", JsonObject(facts.mapValues { JsonPrimitive(it.value) }))
        }
        fun notStarted(cell: Cell, why: String, facts: Map<String, String> = emptyMap()) = buildJsonObject {
            // No call, no cell: said for each one, so the board has no hole a reader takes for a pass.
            put("name", cell.name); put("status", "failed"); put("seconds", 0.0)
            put("failure", "not started: $why")
            put("measured", JsonObject(facts.mapValues { JsonPrimitive(it.value) }))
        }
        val wanted = all.filter { asked.isEmpty() || it.name in asked }
        if (!perCell) {
            // One call for the run. Getting into it is the first row of the matrix.
            val a = client("A", "a")
            val b = client("B", "b")
            val t0 = System.nanoTime()
            val facts = LinkedHashMap<String, String>()
            val setup = setUp(a, b, 60.0, facts)
            println("[matrix] call_setup: ${setup?.let { "FAILED: $it" } ?: "ran"}")
            results += row("call_setup", t0, facts, setup)
            for (cell in wanted) {
                results += if (setup != null) notStarted(cell, "the call was not set up ($setup)") else run(cell, Side(a, cell.a), Side(b, cell.b))
            }
            val unanswered = listOfNotNull(a.leave(), b.leave())
            if (unanswered.isNotEmpty()) println("[matrix] ${unanswered.joinToString("; ")}")
        } else {
            // A call per cell: the first call is `call_setup`, and every cell after it is a call made
            // again in the same room, [waitBetween] seconds after the leaves of the one before.
            class Again(val cell: String, val startedAfterMs: Long, val sawAfterMs: Long?)
            val again = mutableListOf<Again>()
            var leavesAnswered = 0L
            val tAll = System.nanoTime()
            kotlin.run {
                val a = client("A", "a")
                val b = client("B", "b")
                val t0 = System.nanoTime()
                val facts = LinkedHashMap<String, String>()
                var setup = setUp(a, b, 60.0, facts)
                val unanswered = listOfNotNull(a.leave(), b.leave())
                if (setup == null && unanswered.isNotEmpty()) setup = unanswered.joinToString("; ")
                leavesAnswered = System.nanoTime()
                println("[matrix] call_setup: ${setup?.let { "FAILED: $it" } ?: "ran"}")
                results += row("call_setup", t0, facts, setup)
            }
            for (cell in wanted) {
                // The wait IS what this run varies (0 is "at once"), so it is a stated time and not a condition.
                while ((System.nanoTime() - leavesAnswered) / 1e9 < waitBetween) Thread.sleep(20)
                val a = client("A", "a")
                val b = client("B", "b")
                val startedAfterMs = (System.nanoTime() - leavesAnswered) / 1_000_000
                val t0 = System.nanoTime()
                val facts = LinkedHashMap<String, String>()
                facts["this call was started"] = "$startedAfterMs ms after the leaves of the call before were answered"
                val setup = setUp(a, b, SEES_AGAIN_S, facts)
                val saw = if (setup == null) (System.nanoTime() - t0) / 1_000_000 else null
                facts["the two saw each other"] = saw?.let { "yes, $it ms after the first join" }
                    ?: "no: A sees ${a.inCall()?.attendees?.size}, B sees ${b.inCall()?.attendees?.size}"
                again += Again(cell.name, startedAfterMs, saw)
                var result = if (setup != null) notStarted(cell, "this call was not set up ($setup)", facts) else run(cell, Side(a, cell.a), Side(b, cell.b), facts)
                val unanswered = listOfNotNull(a.leave(), b.leave())
                leavesAnswered = System.nanoTime()
                if (unanswered.isNotEmpty() && result.getValue("status").jsonPrimitive.content == "ran") {
                    result = JsonObject(result + mapOf("status" to JsonPrimitive("failed"), "failure" to JsonPrimitive(unanswered.joinToString("; "))))
                }
                results += result
            }
            // The plain statement: of the calls made again, how many connected the two.
            val connected = again.filter { it.sawAfterMs != null }
            val facts = LinkedHashMap<String, String>()
            facts["asked to wait between calls"] = "${"%.0f".format(waitBetween)} s"
            facts["calls made after another call"] = "${again.size}"
            facts["of them, the two saw each other in"] = "${connected.size} of ${again.size}"
            if (again.isNotEmpty()) {
                facts["started after the leaves of the call before"] = "${again.minOf { it.startedAfterMs }} to ${again.maxOf { it.startedAfterMs }} ms"
            }
            if (connected.isNotEmpty()) {
                facts["time to see each other, where they did"] = "${connected.minOf { it.sawAfterMs!! }} to ${connected.maxOf { it.sawAfterMs!! }} ms after the first join"
            }
            val lost = again.filter { it.sawAfterMs == null }
            if (lost.isNotEmpty()) facts["the calls that did not connect"] = lost.joinToString(", ") { "${it.cell} (${it.startedAfterMs} ms after)" }
            val failure = when {
                again.isEmpty() -> "no call was made again: no cell was asked for"
                lost.isNotEmpty() -> "${lost.size} of ${again.size} calls made ${"%.0f".format(waitBetween)} s after the call before did not connect: " +
                    "the two sides did not see each other within ${"%.0f".format(SEES_AGAIN_S)} s of joining"
                else -> null
            }
            println("[matrix] call_again: ${failure?.let { "FAILED: $it" } ?: "ran"}")
            for ((k, v) in facts) println("[matrix]   $k: $v")
            results += row("call_again", tAll, facts, failure)
        }
        File(text(spec, "results")).writeText(buildJsonObject { put("cells", JsonArray(results)) }.toString())
        val failed = results.filter { it.getValue("status").jsonPrimitive.content != "ran" }
        assertTrue(failed.isEmpty(), "cells that failed: " + failed.joinToString("; ") { "${it.getValue("name").jsonPrimitive.content}: ${it["failure"]?.jsonPrimitive?.content}" })
    }

    private companion object {
        /** What is heard is within this of what was sent: Opus at a call's rate keeps a tone's level to a decibel or two. */
        const val LEVEL_DB = 3.0
        /** The canceller's second ten seconds through a real call. The simulated room alone reads 23 to 29. */
        const val ECHO_DB = 15.0
        /** A line with no frame for this long has delivered everything the last cell sent. */
        const val QUIET_NANOS = 400_000_000L
        /** How long a call made again is given for its two sides to see each other. */
        const val SEES_AGAIN_S = 30.0
        /** How often a person would press share again before giving up. */
        const val SHARE_STARTS = 3
        /** Enough starts that a start lost one time in ten shows. */
        const val SHARE_STARTS_COUNTED = 20

        fun dbfs(energy: Double, samples: Long): Double = 20 * log10(sqrt(energy / samples).coerceAtLeast(1e-3) / 32768.0)
    }
}
