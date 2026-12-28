package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.calls.CallFrames
import ai.ciris.mobile.shared.calls.CallJoinAnswer
import ai.ciris.mobile.shared.calls.CallSocket
import ai.ciris.mobile.shared.calls.CallSocketMessage
import ai.ciris.mobile.shared.calls.CallState
import ai.ciris.mobile.shared.calls.CallTransport
import ai.ciris.mobile.shared.calls.Layer
import ai.ciris.mobile.shared.calls.media.AudioSink
import ai.ciris.mobile.shared.calls.media.AudioSource
import ai.ciris.mobile.shared.calls.media.CallMediaDevices
import ai.ciris.mobile.shared.calls.media.CallVideoCodec
import ai.ciris.mobile.shared.calls.media.EncodedChunk
import ai.ciris.mobile.shared.calls.media.H264Download
import ai.ciris.mobile.shared.calls.media.VideoEncoder
import ai.ciris.mobile.shared.calls.media.VideoFrame
import ai.ciris.mobile.shared.calls.media.VideoKind
import ai.ciris.mobile.shared.calls.media.VideoSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * CSD-134: this device's camera is open exactly while its picture is being sent.
 * A camera that is open and unsent is a lit camera light that tells the person
 * something untrue, so every way sending stops is checked to let it go.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CallViewModelTest {

    private class FakeSocket : CallSocket {
        val inbox = Channel<CallSocketMessage>(Channel.UNLIMITED)
        val sent = mutableListOf<ByteArray>()
        override val incoming: Flow<CallSocketMessage> = inbox.receiveAsFlow()
        override fun send(bytes: ByteArray) { sent += bytes }
        override fun close() { inbox.close() }
    }

    private class FakeTransport(val answer: CallJoinAnswer) : CallTransport {
        /** One per opening of the frames socket; [socket] is the one in use. */
        val sockets = mutableListOf(FakeSocket())
        val socket get() = sockets.last()
        private var opens = 0
        /** The call the node is in and the answer a join there gets, for a call that gives way (CSD-134 §2.5). */
        var nowIn: String? = null
        var next: CallJoinAnswer? = null
        var joins = 0
        var leaves = 0
        override suspend fun join(room: String, video: Boolean) = (next ?: answer).also { joins++ }
        override suspend fun joinedCall(room: String) = nowIn
        override suspend fun leave(room: String) { leaves++ }
        override suspend fun openFrames(room: String): CallSocket {
            if (opens++ > 0) sockets += FakeSocket()
            return socket
        }
    }

    /**
     * One opening of the camera. As on desktop and in the browser, the device is
     * open, and its light on, from the moment the devices hand it over until
     * [stop], whether or not it was ever started.
     */
    private class FakeCamera : VideoSource {
        override val kind = VideoKind.CAMERA
        var onFrame: ((VideoFrame) -> Unit)? = null
        var everStarted = false
        var stops = 0
        val lit get() = stops == 0
        override fun start(onFrame: (VideoFrame) -> Unit) { this.onFrame = onFrame; everStarted = true }
        override fun stop() { onFrame = null; stops++ }
        var ended: (() -> Unit)? = null
        override fun whenEnded(ended: () -> Unit) { this.ended = ended }
        /** At the size the call opens the encoder at, so the encoder is not reopened. */
        fun deliver() = onFrame!!(VideoFrame(640, 480, ByteArray(640 * 480), ByteArray(640 * 480 / 4), ByteArray(640 * 480 / 4), 0))
    }

    private class FakeDevices : CallMediaDevices {
        val opened = mutableListOf<FakeCamera>()
        /** When set, [camera] waits on it: the browser asking the person. */
        var gate: CompletableDeferred<Unit>? = null
        var asked = 0
        var mic: AudioSource? = null
        var sink: AudioSink? = null
        /** When set, the camera does not open, and [failure] is what the platform's error said of it. */
        var notOpening = false
        var failure: ai.ciris.mobile.shared.calls.media.MediaOpenFailure? = null
        override val cameraFailure get() = failure
        override suspend fun microphone(): AudioSource? = mic
        override fun speaker(): AudioSink? = sink
        override suspend fun camera(): VideoSource? {
            asked++
            gate?.await()
            if (notOpening) return null
            return FakeCamera().also { opened += it }
        }
        val lit get() = opened.count { it.lit }
    }

    private class FakeEncoder(override val codecId: Int, val log: MutableList<String>) : VideoEncoder {
        override val codecName = if (codecId == CallVideoCodec.AV1_SVC) "av1" else "h264"
        override fun encode(frame: VideoFrame, forceKeyframe: Boolean, onChunk: (EncodedChunk) -> Unit) {
            log += if (forceKeyframe) "key" else "inter"
            onChunk(EncodedChunk(Layer.BASE, byteArrayOf(1, 2, 3), forceKeyframe))
        }
        override fun close() { log += "close" }
    }

    private class FakeH264 : H264Download {
        override val state = MutableStateFlow(H264Download.State.OFF)
        override val licence = ""
        override fun turnOn() { state.value = H264Download.State.ON }
        override fun turnOff() { state.value = H264Download.State.OFF }
    }

    private class Rig(scope: TestScope, answerJson: String = TWO_PEOPLE, h264: H264Download? = null) {
        val transport = FakeTransport(
            CallJoinAnswer.parse(kotlinx.serialization.json.Json.parseToJsonElement(answerJson) as kotlinx.serialization.json.JsonObject),
        )
        val devices = FakeDevices()
        val encoded = mutableListOf<String>()
        /** What each encoder was asked for, in bits per second. */
        val asked = mutableListOf<Int>()
        /** What this machine can encode right now; null is "nothing". */
        var codec: Int? = CallVideoCodec.AV1_SVC
        val vm = CallViewModel(
            room = "r",
            transport = { transport },
            devices = devices,
            h264 = h264,
            newEncoder = { _, _, _, bits -> asked += bits; codec?.let { FakeEncoder(it, encoded) } },
            scope = scope.backgroundScope,
            clock = { scope.testScheduler.currentTime },
        )
        suspend fun say(json: String) = transport.socket.inbox.send(CallSocketMessage.Text(json))
        val sentCodecs get() = transport.socket.sent.map { CallFrames.decodeOutgoing(it).codecId }
    }

    private companion object {
        const val TWO_PEOPLE = """{"call_id":"c","stream_id":"s","epoch":1,"frame_budget_bytes":244,"attendees":["alice"]}"""
        const val THREE_PEOPLE = """{"call_id":"c","stream_id":"s","epoch":1,"frame_budget_bytes":244,"attendees":["alice","bob"],
            "video_allowed":false,"video_max_people":2}"""
        const val READY = """{"type":"ready","frame_budget_bytes":244,"fragmenting":true}"""
        const val OTHER_CALL = """{"call_id":"c2","stream_id":"s2","epoch":1,"frame_budget_bytes":244,"attendees":["bob"],"already_joined":true}"""
        const val LIMITS = """{"type":"video_limits","large_frames":true,"frame_budget_bytes":8388608,"target_bps":null,"path":"local"}"""
        const val LEG_UP = """{"type":"leg_up","member":"alice","node":"node-a","path":"direct","opened_ms":40}"""
        const val LEG_UP_OTHER = """{"type":"leg_up","member":"bob","node":"node-b","path":"forwarded","opened_ms":900}"""
        const val REPLACED = """{"type":"call_replaced","call_id":"c2","why":"both_called"}"""
        const val HUNG_UP = """{"type":"call_ended","ended":"hung_up","reason_id":"call.end.hung_up"}"""
        const val TOO_MANY = """{"type":"video_allowed","allowed":false,"people":3,"max_people":2,"reason_id":"call.video_two_people_only"}"""
        const val TWO_AGAIN = """{"type":"video_allowed","allowed":true,"people":2,"max_people":2,"reason_id":"call.video_two_people_only"}"""
    }

    /** The targets stand in one place ([ai.ciris.mobile.shared.calls.media.CallBitrate]); a number of its own here would not follow it. */
    @Test fun theCameraAndAShareAreAskedForThisPlatformsBitrate() = runTest {
        val r = Rig(this)
        r.vm.join(video = true); runCurrent(); r.say(READY); runCurrent(); r.devices.opened[0].deliver()
        val here = ai.ciris.mobile.shared.platform.getPlatform()
        val rates = ai.ciris.mobile.shared.calls.media.CallBitrate
        assertTrue(r.asked.isNotEmpty() && r.asked.all { it == rates.camera(here) }, "the camera asked for ${r.asked}, wanted ${rates.camera(here)}")
        // Server 0.7.9 on a line of 0.6 Mbit/s: 150 from one device stays whole, 200 silences both.
        for (p in ai.ciris.mobile.shared.platform.Platform.entries) assertTrue(rates.camera(p) <= 150_000, "$p's camera leaves the voice its room")
    }

    /** Through the call itself: the node's first `video_limits`, an older device in the call, and a call that is replaced (a new socket). */
    @Test fun theCameraIsAskedForMoreOnlyOnceTheNodeHasSaidItsLimits() = runTest {
        val r = Rig(this)
        val few = ai.ciris.mobile.shared.calls.media.CallBitrate.camera(ai.ciris.mobile.shared.platform.getPlatform())
        r.vm.join(video = true); runCurrent(); r.say(READY); runCurrent()
        fun asked(): Int { r.devices.opened.last().deliver(); return r.asked.last() }
        assertEquals(few, asked())
        r.say(LIMITS); runCurrent()
        assertEquals(400_000, asked())
        r.say("""{"type":"member_older","member":"alice","node":"node-a","older":true,"what":["joins_out_of_turn"]}"""); runCurrent()
        assertEquals(400_000, asked(), "that word is for the notice alone")
        r.say(LIMITS.replace("true", "false")); runCurrent()
        assertEquals(400_000, asked(), "somebody may have joined, and be new")
        advanceTimeBy(2_100); runCurrent()
        assertEquals(few, asked())
        r.say(LIMITS); runCurrent()
        assertEquals(400_000, asked())
        r.transport.next = CallJoinAnswer.parse(kotlinx.serialization.json.Json.parseToJsonElement(OTHER_CALL) as kotlinx.serialization.json.JsonObject)
        r.transport.nowIn = "c2"
        r.say(REPLACED); runCurrent(); r.say(HUNG_UP); advanceTimeBy(1_000); runCurrent(); r.say(READY); runCurrent()
        assertTrue(r.transport.sockets.size > 1, "a new socket")
        assertEquals(few, asked())
    }

    /** Whatever the reason: the camera is let go and nothing is encoded. Known reasons end by the node's word, an unknown one by a press. */
    @Test fun anyRefusalOfVideoStopsItAndAPressAsksOnce() = runTest {
        for (id in listOf("call.of_tomorrow", "call.video_two_people_only")) {
            val r = Rig(this)
            r.vm.join(video = true); runCurrent(); r.say(READY); runCurrent()
            r.devices.opened[0].deliver()
            r.say("""{"type":"publish_refused","reason":"frame_over_budget","budget":244}"""); runCurrent()
            assertEquals(1, r.devices.lit, "one frame was too large, and that is all")
            val refused = """{"type":"publish_refused","reason":"x","reason_id":"$id","max_people":2}"""
            r.say(refused); runCurrent()
            assertEquals(0, r.devices.lit, id)
            val known = id == "call.video_two_people_only"
            assertEquals(!known, assertIs<CallState.InCall>(r.vm.state.value).videoAskable, id)
            r.vm.askForVideo(); runCurrent()
            assertEquals(if (known) 0 else 1, r.devices.lit, "$id: a press asks again only where nothing else would")
            if (known) continue
            r.devices.opened.last().deliver()
            assertEquals("key", r.encoded.last(), "the question is a picture")
            r.say(refused); runCurrent()
            assertEquals(0, r.devices.lit, "no once more")
            advanceTimeBy(60_000); runCurrent()
            assertEquals(0, r.devices.lit, "and nobody asks but the person")
        }
    }

    @Test fun theCameraIsHeldOnlyWhileThePersonHasItOnInAVideoCall() = runTest {
        val r = Rig(this)
        r.vm.join(video = true); runCurrent()
        // Open from the join, so the person sees themselves while the call connects
        // (Eric, 2026-11-26), and nothing sent until the node is ready for frames.
        assertEquals(1, r.devices.lit, "the camera opens at the join, for the person's own picture")
        r.devices.opened[0].deliver()
        assertTrue(r.encoded.isEmpty(), "nothing is encoded before the node is ready")
        assertTrue(r.sentCodecs.isEmpty())
        r.say(READY); runCurrent()
        assertEquals(1, r.devices.opened.size, "the same opening, not a second one")
        r.devices.opened[0].deliver(); r.devices.opened[0].deliver()
        assertEquals(listOf("key", "inter"), r.encoded, "the first frame sent is a keyframe")
        assertEquals(listOf(CallVideoCodec.AV1_SVC, CallVideoCodec.AV1_SVC), r.sentCodecs)

        // The person turns the camera off: the device's camera is let go, not just unsent.
        r.vm.setCameraOff(true); runCurrent()
        assertEquals(0, r.devices.lit, "camera off releases the camera")
        assertEquals(1, r.devices.opened[0].stops)
        assertEquals("close", r.encoded.last())

        // And on again: a new opening, and the others get a picture they can start from.
        r.vm.setCameraOff(false); runCurrent()
        assertEquals(2, r.devices.opened.size)
        assertEquals(1, r.devices.lit)
        r.encoded.clear()
        r.devices.opened[1].deliver()
        assertEquals(listOf("key"), r.encoded, "the first frame after reopening is a keyframe")

        // A third person joins: the node carries no video, so the camera is not held.
        r.say(TOO_MANY); runCurrent()
        assertFalse(assertIs<CallState.InCall>(r.vm.state.value).videoAllowed)
        assertEquals(0, r.devices.lit, "over the limit releases the camera")

        // Back to two, and the person never turned it off: it sends again.
        r.say(TWO_AGAIN); runCurrent()
        assertEquals(3, r.devices.opened.size)
        assertEquals(1, r.devices.lit)

        r.vm.leave(); runCurrent()
        assertEquals(0, r.devices.lit, "leaving releases the camera")
        assertTrue(r.devices.opened.all { it.stops == 1 }, "each opening is closed once")
    }

    /** An iPhone that is locked, or shows another app (CSD-134 §2): iOS stops the camera, the call goes on. */
    @Test fun awayTheCameraRestsAndComesBackOnlyIfItWasOn() = runTest {
        val r = Rig(this)
        r.vm.join(video = true); runCurrent(); r.say(READY); runCurrent()
        r.vm.setMuted(true)
        r.vm.cameraResting = true; runCurrent()
        assertEquals(0, r.devices.lit, "the camera is let go")
        assertIs<CallState.InCall>(r.vm.state.value)
        assertEquals(0, r.transport.leaves)
        assertFalse(r.vm.cameraOff.value, "the person did not turn it off, and nothing says so")
        assertTrue(r.vm.muted.value, "a muted microphone stays muted")
        r.vm.cameraResting = false; runCurrent()
        assertEquals(1, r.devices.lit, "back, and it goes on by itself")
        assertTrue(r.vm.muted.value)
        r.encoded.clear(); r.devices.opened.last().deliver()
        assertEquals("key", r.encoded.first(), "with a picture the others can start from")
        // Turned off by the person: coming back does not turn it on.
        r.vm.setCameraOff(true); runCurrent()
        r.vm.cameraResting = true; runCurrent(); r.vm.cameraResting = false; runCurrent()
        assertEquals(0, r.devices.lit)
        // The call ends while the app is away: nothing opens on coming back.
        r.vm.setCameraOff(false); runCurrent()
        r.vm.cameraResting = true; runCurrent()
        r.say(HUNG_UP); runCurrent()
        val opened = r.devices.opened.size
        r.vm.cameraResting = false; runCurrent()
        assertEquals(opened, r.devices.opened.size, "a call that is over opened the camera")
    }

    @Test fun aVoiceCallThatWasAwayOpensNoCamera() = runTest {
        val r = Rig(this)
        r.vm.join(video = false); runCurrent(); r.say(READY); runCurrent()
        r.vm.cameraResting = true; runCurrent(); r.vm.cameraResting = false; runCurrent()
        assertEquals(0, r.devices.asked)
    }

    @Test fun aCallOverTheLimitDoesNotOpenTheCameraUntilItIsAllowed() = runTest {
        val r = Rig(this, THREE_PEOPLE)
        r.vm.join(video = true); runCurrent()
        r.say(READY); runCurrent()
        assertEquals(0, r.devices.asked, "nothing would be sent, so the camera is not asked for")
        assertFalse(r.vm.videoUnavailable.value, "the call's size is not a fault of this device")
        r.say(TWO_AGAIN); runCurrent()
        assertEquals(1, r.devices.lit)
    }

    @Test fun aVoiceCallNeverOpensTheCamera() = runTest {
        val r = Rig(this)
        r.vm.join(video = false); runCurrent()
        r.say(READY); runCurrent()
        r.vm.setCameraOff(false); runCurrent()
        r.say(TWO_AGAIN); runCurrent()
        assertEquals(0, r.devices.asked)
    }

    /** No encoder: the camera is let go, the screen says so, and it is not opened again on every event. */
    @Test fun withNoEncoderTheCameraIsLetGoUntilSomethingChanges() = runTest {
        val h264 = FakeH264()
        val r = Rig(this, h264 = h264)
        r.codec = null
        r.vm.join(video = true); runCurrent()
        r.say(READY); runCurrent()
        assertEquals(1, r.devices.opened.size)
        assertEquals(0, r.devices.lit, "a camera with nothing to encode it is released")
        assertEquals(1, r.devices.opened[0].stops)
        assertFalse(r.devices.opened[0].everStarted)
        assertTrue(r.vm.videoUnavailable.value)

        r.say("""{"type":"attendee_joined","member":"carol","stream_id":"x"}"""); runCurrent()
        r.say(TWO_AGAIN); runCurrent()
        assertEquals(1, r.devices.opened.size, "not tried again on every event of the call")

        // The person turns H.264 on: now there is an encoder.
        r.codec = CallVideoCodec.TEMPORAL_LAYERED
        h264.turnOn(); runCurrent()
        assertEquals(2, r.devices.opened.size)
        assertEquals(1, r.devices.lit)
        assertFalse(r.vm.videoUnavailable.value)
        r.devices.opened[1].deliver()
        assertEquals(listOf(CallVideoCodec.TEMPORAL_LAYERED), r.sentCodecs)

        // And off again, while H.264 is what is sent: that stops, and AV1 goes if the machine can.
        r.codec = CallVideoCodec.AV1_SVC
        h264.turnOff(); runCurrent()
        assertEquals(1, r.devices.opened[1].stops)
        assertEquals(3, r.devices.opened.size)
        r.devices.opened[2].deliver()
        assertEquals(CallVideoCodec.AV1_SVC, r.sentCodecs.last())

        // Turning the camera on is asking again, too.
        r.codec = null
        r.vm.setCameraOff(true); runCurrent()
        r.vm.setCameraOff(false); runCurrent()
        assertEquals(0, r.devices.lit)
        assertTrue(r.vm.videoUnavailable.value)
        val tries = r.devices.opened.size
        r.codec = CallVideoCodec.AV1_SVC
        r.vm.setCameraOff(true); runCurrent()
        r.vm.setCameraOff(false); runCurrent()
        assertEquals(tries + 1, r.devices.opened.size)
        assertEquals(1, r.devices.lit)
    }

    /**
     * The camera is there and another program has it (CIRISClient#633: a Linux desktop,
     * `/dev/video0: Device or resource busy`). The call says so, in those words only because the
     * platform's error did, and Try again opens it once the other program has let it go.
     */
    @Test fun aCameraAnotherProgramHoldsSaysSoAndTryAgainOpensIt() = runTest {
        val r = Rig(this)
        r.devices.notOpening = true
        r.devices.failure = ai.ciris.mobile.shared.calls.media.MediaOpenFailure.IN_USE
        r.vm.join(video = true); runCurrent()
        r.say(READY); runCurrent()
        assertTrue(r.vm.videoUnavailable.value)
        assertEquals(ai.ciris.mobile.shared.calls.media.MediaOpenFailure.IN_USE, r.vm.cameraFailure.value)
        assertEquals(1, r.devices.asked, "not opened again on every event of the call")

        // Still held: the line stays, with the reason of this try.
        r.devices.failure = ai.ciris.mobile.shared.calls.media.MediaOpenFailure.NOT_STARTED
        r.vm.retryCamera(); runCurrent()
        assertEquals(2, r.devices.asked, "Try again asks the device again")
        assertTrue(r.vm.videoUnavailable.value)
        assertEquals(ai.ciris.mobile.shared.calls.media.MediaOpenFailure.NOT_STARTED, r.vm.cameraFailure.value)

        // The other program let it go.
        r.devices.notOpening = false
        r.vm.retryCamera(); runCurrent()
        assertEquals(1, r.devices.lit)
        assertFalse(r.vm.videoUnavailable.value)
        assertEquals(null, r.vm.cameraFailure.value)
        r.devices.opened[0].deliver()
        assertEquals(listOf(CallVideoCodec.AV1_SVC), r.sentCodecs, "and its picture is sent")

        // Try again with the camera open is not a second opening.
        r.vm.retryCamera(); runCurrent()
        assertEquals(1, r.devices.opened.size)
    }

    /** Where the platform gives no reason (no camera at all, a phone, the browser), none is made up. */
    @Test fun aCameraThatDidNotOpenWithNoReasonFromThePlatformKeepsTheGeneralLine() = runTest {
        val r = Rig(this)
        r.devices.notOpening = true
        r.vm.join(video = true); runCurrent()
        assertTrue(r.vm.videoUnavailable.value)
        assertEquals(null, r.vm.cameraFailure.value)
    }

    /** A camera that opened and has no encoder is not a camera that failed to start. */
    @Test fun noEncoderIsNotSaidAsACameraThatDidNotStart() = runTest {
        val r = Rig(this)
        r.codec = null
        r.devices.failure = ai.ciris.mobile.shared.calls.media.MediaOpenFailure.IN_USE // of an earlier try
        r.vm.join(video = true); runCurrent()
        assertTrue(r.vm.videoUnavailable.value)
        assertEquals(null, r.vm.cameraFailure.value)
    }

    /**
     * A microphone that is there and does not start (desktop: Java Sound throws when the line
     * will not open). It used to end the watcher of the call's state: no sound either way, no
     * camera, and no line on screen. The call goes on, says so, and Try again starts it.
     */
    @Test fun aMicrophoneThatDoesNotStartLeavesTheCallGoingAndSaysSo() = runTest {
        if (!ai.ciris.mobile.shared.calls.media.opusAvailable) return@runTest
        val r = Rig(this)
        var opens = true
        var starts = 0
        var stops = 0
        r.devices.mic = object : AudioSource {
            override fun start(onFrame: (ShortArray) -> Unit) { starts++; if (!opens) throw IllegalStateException("line unavailable") }
            override fun stop() { stops++ }
        }
        r.devices.sink = object : AudioSink {
            override fun play(publisher: String, pcm: ShortArray) = Unit
            override fun remove(publisher: String) = Unit
            override fun stop() = Unit
        }
        opens = false
        r.vm.join(video = true); runCurrent()
        r.say(READY); runCurrent()
        assertTrue(r.vm.audioUnavailable.value, "the screen says there is no microphone sound")
        assertIs<CallState.InCall>(r.vm.state.value)
        // The call is still watched: a third person joins and the camera is let go, as ever.
        assertEquals(1, r.devices.lit)
        r.say(TOO_MANY); runCurrent()
        assertEquals(0, r.devices.lit, "the call's events are still followed after the microphone failed")
        assertTrue(r.vm.microphoneFailed.value)

        opens = true
        r.vm.retryMicrophone(); runCurrent()
        assertEquals(2, starts, "Try again starts the microphone again")
        assertFalse(r.vm.microphoneFailed.value)
        assertFalse(r.vm.audioUnavailable.value)
        r.vm.leave(); runCurrent()
    }

    /**
     * An iPhone's microphone was open and gave nothing for a whole call, and the node heard "mic_on" (2026-12-26). It is told to the
     * person, and taken back when it gives again. A microphone that does not promise a piece every 20 ms is not judged.
     */
    @Test fun aMicrophoneThatIsOpenAndGivesNothingIsTold() = runTest {
        if (!ai.ciris.mobile.shared.calls.media.opusAvailable) return@runTest
        for (steady in listOf(true, false)) {
            val r = Rig(this)
            var give: ((ShortArray) -> Unit)? = null
            r.devices.mic = object : AudioSource {
                override val steady = steady
                override fun start(onFrame: (ShortArray) -> Unit) { give = onFrame }
                override fun stop() { give = null }
            }
            r.devices.sink = object : AudioSink {
                override fun play(publisher: String, pcm: ShortArray) = Unit
                override fun remove(publisher: String) = Unit
                override fun stop() = Unit
            }
            r.vm.join(video = false); runCurrent(); r.say(READY); runCurrent()
            r.vm.setMuted(true) // a muted microphone gives its pieces all the same
            suspend fun seconds(n: Int, gives: Boolean) = repeat(n) { if (gives) give!!(ShortArray(960)); testScheduler.advanceTimeBy(1_000); runCurrent() }
            seconds(5, gives = true)
            assertFalse(r.vm.microphoneFailed.value, "steady=$steady: it gives, though the person is muted")
            seconds(4, gives = false)
            assertEquals(steady, r.vm.microphoneFailed.value, "steady=$steady")
            assertEquals(steady, r.vm.audioUnavailable.value, "steady=$steady")
            seconds(2, gives = true)
            assertFalse(r.vm.microphoneFailed.value, "it gives again")
            assertFalse(r.vm.audioUnavailable.value)
            r.vm.leave(); runCurrent()
        }
    }

    /** Nobody may think they are seen when they aren't: a camera that stopped by itself takes the person's own picture with it. */
    @Test fun aCameraThatStopsDuringTheCallIsClosedAndSaid() = runTest {
        val r = Rig(this)
        r.vm.join(video = true); runCurrent(); r.say(READY); runCurrent()
        val first = r.devices.opened[0]
        first.deliver(); runCurrent()
        assertTrue(r.vm.selfPicture.value != null)
        first.ended!!(); runCurrent()
        assertEquals(0, r.devices.lit)
        assertEquals(null, r.vm.selfPicture.value, "no picture that stands still")
        assertTrue(r.vm.videoUnavailable.value)
        assertEquals(ai.ciris.mobile.shared.calls.media.MediaOpenFailure.NOT_STARTED, r.vm.cameraFailure.value)
        r.say(LEG_UP); runCurrent()
        assertEquals(1, r.devices.asked, "it is not opened again by itself")
        r.vm.retryCamera(); runCurrent()
        assertEquals(1, r.devices.lit)
        assertFalse(r.vm.videoUnavailable.value)
        first.ended!!(); runCurrent()
        assertEquals(1, r.devices.lit, "what the first one says late is not about the second")
        r.vm.leave(); runCurrent()
    }

    /**
     * Rejoin pressed inside a call (the stranded line, a failed path's Try again) leaves and joins
     * once. A second press while the first one's join is on its way does nothing (CIRISClient#633).
     */
    @Test fun rejoinPressedTwiceInsideACallLeavesAndJoinsOnce() = runTest {
        val r = Rig(this)
        r.vm.join(video = false); runCurrent()
        assertEquals(1, r.transport.joins)
        r.vm.rejoinInCall("stranded")
        r.vm.rejoinInCall("stranded")
        runCurrent()
        assertEquals(1, r.transport.leaves)
        assertEquals(2, r.transport.joins)
        assertIs<CallState.InCall>(r.vm.state.value)
    }

    /** The browser asks the person for the camera; by the time they answer, the call may be over. */
    @Test fun aCameraThatArrivesAfterTheCallEndedIsLetGoUnused() = runTest {
        val r = Rig(this)
        val gate = CompletableDeferred<Unit>()
        r.devices.gate = gate
        r.vm.join(video = true); runCurrent()
        r.say(READY); runCurrent()
        assertEquals(1, r.devices.asked)
        assertEquals(0, r.devices.opened.size, "still waiting on the person")

        r.vm.leave(); runCurrent()
        gate.complete(Unit); runCurrent()
        assertEquals(1, r.devices.opened.size)
        assertFalse(r.devices.opened[0].everStarted, "never started")
        assertEquals(1, r.devices.opened[0].stops, "and released")
        assertTrue(r.encoded.isEmpty())
    }

    /** The same wait, and the person turned the camera off while the browser was asking. */
    @Test fun aCameraThatArrivesAfterCameraOffIsLetGoUnused() = runTest {
        val r = Rig(this)
        val gate = CompletableDeferred<Unit>()
        r.devices.gate = gate
        r.vm.join(video = true); runCurrent()
        r.say(READY); runCurrent()
        r.vm.setCameraOff(true); runCurrent()
        gate.complete(Unit); runCurrent()
        assertEquals(0, r.devices.lit)
        assertEquals(1, r.devices.opened[0].stops)
        assertFalse(r.devices.opened[0].everStarted)
    }

    /**
     * CSD-134 §2.5: the call gives way to another call of the room. The person stays in the
     * call with what they had on: the same opening of the camera, the microphone as they set
     * it, and a picture the other call's people can start from.
     */
    @Test fun aCallThatGivesWayKeepsTheCameraAndTheMuteAndSendsAKeyframeInTheOtherCall() = runTest {
        val r = Rig(this)
        r.vm.join(video = true); runCurrent()
        r.say(READY); runCurrent()
        r.vm.setMuted(true)
        r.devices.opened[0].deliver()
        assertEquals(listOf("key"), r.encoded)

        r.transport.nowIn = "c2"
        r.transport.next = CallJoinAnswer.parse(kotlinx.serialization.json.Json.parseToJsonElement(OTHER_CALL) as kotlinx.serialization.json.JsonObject)
        r.say(REPLACED); runCurrent()
        r.say(HUNG_UP); runCurrent()
        // Between the two calls: still in the call, the camera still held, nothing encoded for nobody.
        assertIs<CallState.InCall>(r.vm.state.value)
        r.encoded.clear()
        r.devices.opened[0].deliver()
        assertTrue(r.encoded.isEmpty(), "nothing is encoded while there is no socket to send on")
        advanceTimeBy(100); runCurrent()

        assertEquals("c2", assertIs<CallState.InCall>(r.vm.state.value).callId)
        assertEquals(2, r.transport.sockets.size)
        assertEquals(1, r.devices.opened.size, "the same opening of the camera, not a second one")
        assertEquals(1, r.devices.lit)
        assertTrue(r.vm.muted.value, "muted stays muted")
        assertFalse(r.vm.cameraOff.value)
        r.devices.opened[0].deliver()
        assertTrue(r.encoded.isEmpty(), "and nothing until the other call's socket says ready")
        r.say(READY); runCurrent()
        r.devices.opened[0].deliver(); r.devices.opened[0].deliver()
        assertEquals(listOf("key", "inter"), r.encoded, "the first frame in the other call is a keyframe")
        assertEquals(2, r.transport.sockets[1].sent.size, "sent on the other call's socket")
    }

    /**
     * CSD-134 §2.6: a link came up, so someone has no picture to start from: the next frame is
     * a keyframe. Several links in a second are two keyframes, never one each.
     */
    @Test fun aLinkComingUpMakesTheNextFrameAKeyframeAndABurstOfLinksIsRateLimited() = runTest {
        val r = Rig(this)
        r.vm.join(video = true); runCurrent()
        r.say(READY); runCurrent()
        r.devices.opened[0].deliver(); r.devices.opened[0].deliver()
        assertEquals(listOf("key", "inter"), r.encoded)

        r.encoded.clear()
        r.say(LEG_UP); runCurrent()
        r.devices.opened[0].deliver(); r.devices.opened[0].deliver()
        assertEquals(listOf("key", "inter"), r.encoded, "the frame after a leg_up is a keyframe, and only that one")

        // Three more links inside the same second: one keyframe when the second is over, not three.
        r.encoded.clear()
        advanceTimeBy(100)
        r.say(LEG_UP); r.say(LEG_UP_OTHER); r.say(LEG_UP); runCurrent()
        r.devices.opened[0].deliver(); r.devices.opened[0].deliver()
        assertEquals(listOf("inter", "inter"), r.encoded, "inside the second after a keyframe none is forced")
        advanceTimeBy(ai.ciris.mobile.shared.calls.KeyframeAsks.EVERY_MS); runCurrent()
        r.devices.opened[0].deliver(); r.devices.opened[0].deliver()
        assertEquals(listOf("inter", "inter", "key", "inter"), r.encoded, "one keyframe for the three of them")
        advanceTimeBy(5_000); runCurrent()
        r.devices.opened[0].deliver()
        assertEquals("inter", r.encoded.last(), "and none after that")

        // A link that went down asks for nothing.
        r.encoded.clear()
        r.say("""{"type":"leg_down","node":"node-a","cause":"link_closed","up_for_ms":10}"""); runCurrent()
        r.devices.opened[0].deliver()
        assertEquals(listOf("inter"), r.encoded)
    }

    /** No camera on: a link coming up is nothing to this device's video, and breaks nothing. */
    @Test fun aLinkComingUpOnAVoiceCallOpensNoCamera() = runTest {
        val r = Rig(this)
        r.vm.join(video = false); runCurrent()
        r.say(READY); runCurrent()
        r.say(LEG_UP); runCurrent()
        advanceTimeBy(2_000); runCurrent()
        assertEquals(0, r.devices.asked)
        assertIs<CallState.InCall>(r.vm.state.value)
    }

    /** The move found no call to follow the node to: the call is over, and the camera is let go. */
    @Test fun aCallThatGivesWayToNothingEndsAndReleasesTheCamera() = runTest {
        val r = Rig(this)
        r.vm.join(video = true); runCurrent()
        r.say(READY); runCurrent()
        assertEquals(1, r.devices.lit)
        r.say(REPLACED); runCurrent()
        r.say(HUNG_UP); runCurrent()
        assertEquals(1, r.devices.lit, "held while the move is tried")
        advanceTimeBy(ai.ciris.mobile.shared.calls.CallSession.MOVE_READS * ai.ciris.mobile.shared.calls.CallSession.MOVE_READ_EVERY_MS + 500); runCurrent()
        assertIs<CallState.Left>(r.vm.state.value)
        assertEquals(0, r.devices.lit, "a call that ended releases the camera")
    }

    /** The screen going away ends the call and, before the scope ends, the camera. */
    @Test fun closingReleasesTheCamera() = runTest {
        val r = Rig(this)
        r.vm.join(video = true); runCurrent()
        r.say(READY); runCurrent()
        assertEquals(1, r.devices.lit)
        r.vm.close(); runCurrent()
        assertEquals(0, r.devices.lit)
        assertEquals(1, r.devices.opened[0].stops)
    }
}
