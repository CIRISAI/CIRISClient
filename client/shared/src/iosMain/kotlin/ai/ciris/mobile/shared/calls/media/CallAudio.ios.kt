@file:OptIn(ExperimentalForeignApi::class)

package ai.ciris.mobile.shared.calls.media

import kotlinx.cinterop.*
// Wildcards on purpose, as in QrScanner.ios.kt.
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.TestAutomation
import platform.AVFAudio.*
import platform.Foundation.NSError
import platform.Foundation.NSLock
import platform.Foundation.NSNotification
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSNumber
import platform.Foundation.NSRecursiveLock
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.NSObjectProtocol
import platform.darwin.dispatch_after
import platform.darwin.dispatch_async
import platform.darwin.dispatch_queue_create
import platform.darwin.dispatch_time
import kotlin.time.TimeSource
import kotlin.concurrent.AtomicInt

/**
 * The iOS microphone for a call: AVAudioEngine's input with voice processing
 * on (Apple's echo canceller, noise suppression and AGC), converted to 48 kHz
 * mono Int16 and cut into exactly [CallAudioFormat.FRAME_SAMPLES]-sample frames.
 *
 * Requires NSMicrophoneUsageDescription and granted record permission
 * (CallMediaPlatform asks). Frames arrive on the audio engine's tap thread.
 */
fun iosMicrophoneSource(): AudioSource = IosMicrophoneSource()

/**
 * The iOS speaker for a call: one AVAudioPlayerNode per publisher, mixed by the
 * engine's main mixer. Shares the microphone's engine so the echo canceller
 * hears exactly what is played.
 */
fun iosSpeakerSink(): AudioSink = IosSpeakerSink()

/**
 * One AVAudioEngine for the whole call, because voice processing cancels the
 * echo of what THIS engine plays. Held by the source and the sinks; the audio
 * session is ours only while somebody holds it.
 *
 * ON A REAL iPHONE THE START ALONE IS NOT ENOUGH (iPhone 14, iOS 27.2.1, 2026-12-26). With voice processing on and no player
 * attached, `start` reports success, the system changes the configuration 0.1 s later, and the engine is not running: no sound
 * from the microphone and none from the loudspeaker, for the whole call (5 of 5 runs). Started with a player attached and
 * connected it ran in 3 of 5; started again after that change, in 5 of 5. So two things, and the second is the one to rely on:
 *  - it starts right: a player of our own ([keeper]) and the tap are in place before the start;
 *  - it recovers: after a change of configuration or route, an interruption, or a reset of the system's sound, tap and players
 *    are put in place again and it is started again. [RestartPace] keeps it from going round in circles, and it never gives up.
 *
 * Threads: the system tells of a change on a thread of its own, while [hold] may have the lock, so that work goes to [queue] and
 * waits its turn there. When nobody holds the engine any more there is nothing to recover: a call that ends during a restart
 * leaves no session behind.
 */
internal object IosCallAudioEngine {
    private val lock = NSRecursiveLock()
    private val queue = dispatch_queue_create("ai.ciris.call.sound", null)
    private var users = 0
    private var engine: AVAudioEngine? = null
    private var keeper: AVAudioPlayerNode? = null
    private val players = mutableSetOf<AVAudioPlayerNode>()
    private var onInput: ((AVAudioPCMBuffer, AVAudioFormat) -> Unit)? = null
    private var observers = listOf<NSObjectProtocol>()

    /** Grows when the engine is a new one: the players of the old one are gone with it. */
    var generation = 0
        private set
    private var restarts = 0
    private var pace = RestartPace()
    private var waits = false

    /** What the system changed since the last start, each with its time: a restart's line says what it answers. */
    private val changes = mutableListOf<String>()
    private var firstChange = 0L
    private var lastChange = 0
    private var askedAt = TimeSource.Monotonic.markNow()
    private val played = AtomicInt(0)
    private val heard = AtomicInt(0)
    private val peak = AtomicInt(0)

    /** Float32 mono 48 kHz: what the player nodes are connected with. */
    val playFormat: AVAudioFormat by lazy {
        AVAudioFormat(commonFormat = AVAudioPCMFormatFloat32, sampleRate = CallAudioFormat.SAMPLE_RATE.toDouble(), channels = 1u, interleaved = false)
    }

    /** Int16 mono 48 kHz interleaved: what the call's frames are. */
    val callFormat: AVAudioFormat by lazy {
        AVAudioFormat(commonFormat = AVAudioPCMFormatInt16, sampleRate = CallAudioFormat.SAMPLE_RATE.toDouble(), channels = 1u, interleaved = true)
    }

    private inline fun <T> locked(block: () -> T): T { lock.lock(); try { return block() } finally { lock.unlock() } }

    /** One call of the system's that says by an error what went wrong. Nothing of it is dropped any more. */
    private fun tried(what: String, call: (CPointer<ObjCObjectVar<NSError?>>) -> Boolean): Boolean = memScoped {
        val error = alloc<ObjCObjectVar<NSError?>>()
        val ok = call(error.ptr)
        val e = error.value
        if (!ok || e != null) PlatformLogger.w(TAG, "[sound] $what: ${if (ok) "done, with a word" else "refused"} ${e?.domain ?: "-"} ${e?.code ?: "-"}")
        ok
    }

    /** The audio session is ours: only while a call's microphone or loudspeaker is held. From any thread. */
    val held: Boolean get() = locked { users > 0 }

    /** Something else of this app's that needs the audio session (the ring): in turn with the call, never beside it. */
    fun inTurn(block: () -> Unit) = dispatch_async(queue) { locked(block) }

    /** Takes the engine, for the microphone where [input] is given. False: it could not be started, and nothing is held. */
    fun hold(input: ((AVAudioPCMBuffer, AVAudioFormat) -> Unit)? = null): Boolean = locked {
        if (input != null) onInput = input
        val had = engine
        if (had == null) {
            if (!open()) { if (input != null) onInput = null; return@locked false }
        } else if (input != null) {
            // The loudspeaker had it first (the ring): the tap goes in now, and the engine is seen to run after that.
            tapInput(had)
            soon("the microphone joined")
        }
        users++
        true
    }

    /** Lets go. The last one ends the session, whatever was being restarted. */
    fun release(input: Boolean) = locked {
        if (users == 0) return@locked
        if (input) {
            onInput = null
            engine?.inputNode?.removeTapOnBus(0uL)
        }
        users--
        if (users > 0) return@locked
        val f = facts()
        close()
        tried("ending the session") { AVAudioSession.sharedInstance().setActive(false, it) }
        PlatformLogger.i(TAG, "[sound] off: nobody holds it any more; ${f?.line()}")
        ai.ciris.mobile.shared.calls.IosRingSound.callIsOver()
    }

    /** A player for one person, in place and playing where the engine runs. Null while there is no engine. */
    fun player(): AVAudioPlayerNode? = locked {
        val e = engine ?: return@locked null
        val p = AVAudioPlayerNode()
        e.attachNode(p)
        e.connect(p, e.mainMixerNode, playFormat)
        players += p
        if (e.running) p.play() else settle("a player joined")
        p
    }

    fun drop(p: AVAudioPlayerNode) = locked {
        if (!players.remove(p)) return@locked
        p.stop()
        engine?.detachNode(p)
    }

    fun oneMorePlayed() { if (played.incrementAndGet() == 1) first("piece was played") }

    /** How long a person waits for the sound after the call has it opened. The two numbers that say it, once a call each. */
    private fun first(what: String) = PlatformLogger.i(TAG, "[sound] the first $what ${askedAt.elapsedNow().inWholeMilliseconds} ms after the sound was asked for")

    fun facts(): SoundFacts? = locked {
        val e = engine ?: return@locked null
        val session = AVAudioSession.sharedInstance()
        val input = e.inputNode.outputFormatForBus(0uL)
        fun kinds(ports: List<*>) = ports.joinToString("+") { (it as? AVAudioSessionPortDescription)?.portType ?: "?" }
        SoundFacts(
            running = e.running, players = players.size, playing = players.count { it.playing }, played = played.value.toLong(), heard = heard.value.toLong(), restarts = restarts,
            inputHz = input.sampleRate.toInt(), inputChannels = input.channelCount.toInt(),
            route = kinds(session.currentRoute.outputs) + "/" + kinds(session.currentRoute.inputs), volume = session.outputVolume,
            level = if (looksAtMix) peak.getAndSet(0) / 1_000_000f else null,
        )
    }

    // ── everything below is called with the lock held ──

    private fun open(): Boolean {
        askedAt = TimeSource.Monotonic.markNow()
        ai.ciris.mobile.shared.calls.IosRingSound.letGo("a call takes the sound", toCall = true)
        val session = AVAudioSession.sharedInstance()
        tried("the category") { session.setCategory(AVAudioSessionCategoryPlayAndRecord, AVAudioSessionModeVoiceChat, AVAudioSessionCategoryOptionDefaultToSpeaker, it) }
        tried("48000 Hz") { session.setPreferredSampleRate(CallAudioFormat.SAMPLE_RATE.toDouble(), it) }
        tried("10 ms") { session.setPreferredIOBufferDuration(0.01, it) }
        if (!tried("the session") { session.setActive(true, it) }) return false
        restarts = 0; pace = RestartPace(); changes.clear(); firstChange = 0; played.value = 0; heard.value = 0
        if (!build()) {
            close()
            tried("ending the session") { session.setActive(false, it) }
            return false
        }
        listen()
        PlatformLogger.i(TAG, "[sound] on: ${facts()?.line()}")
        soon("just started", SETTLED_MS)
        return true
    }

    /** A new engine with everything in place, and only then its start. */
    private fun build(): Boolean {
        val e = AVAudioEngine()
        generation++
        players.clear()
        // Before anything reads the input's format: voice processing changes it.
        tried("voice processing") { e.inputNode.setVoiceProcessingEnabled(true, it) }
        val own = AVAudioPlayerNode()
        e.attachNode(own)
        e.connect(own, e.mainMixerNode, playFormat)
        engine = e
        keeper = own
        tapInput(e)
        if (looksAtMix) tapMix(e)
        return go(e)
    }

    private fun go(e: AVAudioEngine): Boolean {
        e.prepare()
        val ok = tried("the start") { e.startAndReturnError(it) }
        if (ok && e.running) {
            keeper?.play()
            players.forEach { it.play() }
        }
        return ok
    }

    private val looksAtMix: Boolean get() = TestAutomation.isEnabled() && realMediaInTest() != "plain"

    private fun tapInput(e: AVAudioEngine) {
        val use = onInput ?: return
        e.inputNode.removeTapOnBus(0uL)
        val format = e.inputNode.outputFormatForBus(0uL)
        // An empty format ends the app in installTap. It is what a phone without a microphone just now gives; the next change asks again.
        if (format.sampleRate <= 0.0 || format.channelCount == 0u) {
            PlatformLogger.w(TAG, "[sound] the microphone has no format now (${format.sampleRate.toInt()} Hz, ${format.channelCount} ch)")
            return
        }
        e.inputNode.installTapOnBus(0uL, 1024u, format) { buffer, _ ->
            if (buffer != null) {
                if (heard.incrementAndGet() == 1) first("piece came from the microphone")
                use(buffer, buffer.format)
            }
        }
    }

    /** Test mode: how loud the mix is. Only the loudest value is kept, until it is asked for. */
    private fun tapMix(e: AVAudioEngine) {
        e.mainMixerNode.installTapOnBus(0uL, 4096u, null) { buffer, _ ->
            val x = buffer?.floatChannelData?.get(0) ?: return@installTapOnBus
            var top = 0f
            for (i in 0 until buffer.frameLength.toInt()) { val v = x[i]; if (v > top) top = v else if (-v > top) top = -v }
            val now = (top * 1_000_000).toInt()
            if (now > peak.value) peak.value = now
        }
    }

    private fun close() {
        observers.forEach { NSNotificationCenter.defaultCenter.removeObserver(it) }
        observers = emptyList()
        engine?.let { e ->
            e.inputNode.removeTapOnBus(0uL)
            if (looksAtMix) e.mainMixerNode.removeTapOnBus(0uL)
            players.forEach { it.stop() }
            keeper?.stop()
            e.stop()
        }
        players.clear()
        keeper = null
        engine = null
    }

    private fun listen() {
        val center = NSNotificationCenter.defaultCenter
        fun on(name: String?, act: (NSNotification?) -> Unit) = center.addObserverForName(name, null, null) { n -> act(n) }
        observers = listOf(
            on(AVAudioEngineConfigurationChangeNotification!!) { changed("configuration") },
            on(AVAudioSessionRouteChangeNotification!!) { n -> changed("route/${(n?.userInfo?.get(AVAudioSessionRouteChangeReasonKey) as? NSNumber)?.unsignedLongValue ?: "?"}") },
            on(AVAudioSessionInterruptionNotification!!) { n ->
                val ended = (n?.userInfo?.get(AVAudioSessionInterruptionTypeKey) as? NSNumber)?.unsignedLongValue == AVAudioSessionInterruptionTypeEnded
                PlatformLogger.i(TAG, "[sound] an interruption ${if (ended) "ended" else "began"}")
                if (ended) soon("an interruption ended")
            },
            // The end of an interruption is not always told; a person who is back in the app is.
            on(UIApplicationDidBecomeActiveNotification) { soon("the app is in front again") },
            on(AVAudioSessionMediaServicesWereResetNotification!!) { dispatch_async(queue) { locked { if (users > 0) recover("the system's sound was reset", anew = true) } } },
        )
    }

    /** Looks at the engine on [queue], after whoever has the lock now, and starts it again where it does not run. */
    private fun soon(why: String, afterMs: Long = 0) {
        dispatch_after(dispatch_time(DISPATCH_TIME_NOW, afterMs * 1_000_000), queue) { locked { if (users > 0 && engine?.running == false) recover(why, anew = false) } }
    }

    private fun ms(): Long = askedAt.elapsedNow().inWholeMilliseconds

    private fun changed(what: String) = dispatch_async(queue) { locked { if (users > 0) { if (changes.size < 12) changes += "$what@${ms()}${if (engine?.running == true) "" else "!"}"; settle(what) } } }

    /**
     * The system's changes come in bunches, and an engine started into the middle of one is stopped by the next (five starts in
     * half a second, 2026-12-26). So the start waits until none has come for [CALM_MS], and at most [LONGEST_MS].
     */
    private fun settle(why: String) {
        val mine = ++lastChange
        if (firstChange == 0L) firstChange = ms().coerceAtLeast(1)
        val wait = CALM_MS.coerceAtMost((firstChange + LONGEST_MS - ms()).coerceAtLeast(0))
        dispatch_after(dispatch_time(DISPATCH_TIME_NOW, wait * 1_000_000), queue) {
            locked { if (mine == lastChange) { firstChange = 0; if (users > 0 && engine?.running == false) recover(why, anew = false) } }
        }
    }

    private fun format(): String = engine?.inputNode?.outputFormatForBus(0uL)?.let { "${it.sampleRate.toInt()}/${it.channelCount}" } ?: "-"

    private fun recover(why: String, anew: Boolean) {
        val wait = pace.waitMs(ms())
        if (wait > 0) {
            if (waits) return
            waits = true
            PlatformLogger.w(TAG, "[sound] not running ($why; $changes): the next start in $wait ms")
            dispatch_after(dispatch_time(DISPATCH_TIME_NOW, wait * 1_000_000), queue) { locked { waits = false; if (users > 0 && engine?.running == false) recover(why, anew) } }
            return
        }
        restarts++
        val before = "at ${ms()} ms, after $changes, input ${format()}"
        changes.clear()
        tried("the session") { AVAudioSession.sharedInstance().setActive(true, it) }
        val old = engine
        val ok = if (anew || old == null) { old?.stop(); build() } else { tapInput(old); go(old) }
        PlatformLogger.i(TAG, "[sound] started again ($why): ${if (ok) "done" else "refused"} $before to ${format()}, ${if (anew) "a new engine" else "the same engine"}, took to ${ms()} ms; ${facts()?.line()}")
        soon("the restart did not hold", SETTLED_MS)
    }

    private const val TAG = "CallAudio"
    /** The change that stopped the engine came 0.1 s after the start. */
    private const val SETTLED_MS = 400L
    private const val CALM_MS = 100L
    private const val LONGEST_MS = 500L
}

private class IosMicrophoneSource : AudioSource {
    private val lock = NSLock()
    private var on = false
    private val pending = ShortArray(CallAudioFormat.FRAME_SAMPLES)
    private var filled = 0
    private var converter: AVAudioConverter? = null
    private var from: AVAudioFormat? = null
    private var failed = false

    override val steady: Boolean get() = true

    override fun start(onFrame: (ShortArray) -> Unit) {
        lock.lock()
        try {
            if (on) return
            filled = 0
            // The format is each buffer's own: after a change of route it can be another one.
            if (!IosCallAudioEngine.hold { buffer, format -> convertAndCut(buffer, format, onFrame) }) throw IllegalStateException("the audio session or its engine did not start")
            on = true
        } finally {
            lock.unlock()
        }
    }

    private fun convertAndCut(buffer: AVAudioPCMBuffer, format: AVAudioFormat, onFrame: (ShortArray) -> Unit) {
        if (from?.isEqual(format) != true) {
            from = format
            converter = AVAudioConverter(fromFormat = format, toFormat = IosCallAudioEngine.callFormat)
            failed = false
        }
        val c = converter ?: return
        val capacity = (buffer.frameLength.toDouble() * CallAudioFormat.SAMPLE_RATE / format.sampleRate).toInt() + 64
        val out = AVAudioPCMBuffer(IosCallAudioEngine.callFormat, capacity.toUInt())
        var supplied = false
        memScoped {
            val error = alloc<ObjCObjectVar<NSError?>>()
            c.convertToBuffer(out, error.ptr) { _, status ->
                if (supplied) {
                    status?.pointed?.value = AVAudioConverterInputStatus_NoDataNow
                    null
                } else {
                    supplied = true
                    status?.pointed?.value = AVAudioConverterInputStatus_HaveData
                    buffer
                }
            }
            val e = error.value
            if (e != null && !failed) {
                failed = true
                PlatformLogger.w("CallAudio", "[sound] the microphone's ${format.sampleRate.toInt()} Hz, ${format.channelCount} ch do not convert: ${e.domain} ${e.code}")
            }
        }
        val samples = out.int16ChannelData?.get(0) ?: return
        val n = out.frameLength.toInt()
        var i = 0
        while (i < n) {
            val take = minOf(n - i, pending.size - filled)
            for (k in 0 until take) pending[filled + k] = samples[i + k]
            filled += take
            i += take
            if (filled == pending.size) {
                onFrame(pending.copyOf())
                filled = 0
            }
        }
    }

    override fun stop() {
        lock.lock()
        try {
            if (!on) return
            on = false
            IosCallAudioEngine.release(input = true)
        } finally {
            lock.unlock()
        }
    }
}

private class IosSpeakerSink : AudioSink {
    private class Stream(val player: AVAudioPlayerNode) {
        /** Buffers scheduled and not yet played: bounds latency when a stream bursts. */
        val queued = AtomicInt(0)
    }

    private val lock = NSLock()
    private var holds = false
    /** The call is over. A piece of sound that comes later opens nothing: it would hold the audio session again. */
    private var ended = false
    private var triedAt: TimeSource.Monotonic.ValueTimeMark? = null
    private var generation = -1
    private val streams = mutableMapOf<String, Stream>()

    override fun play(publisher: String, pcm: ShortArray) {
        lock.lock()
        try {
            if (ended) return
            if (!holds) {
                // Refused once is not refused for the whole call: asked again, though not with every piece.
                if (triedAt?.let { it.elapsedNow().inWholeMilliseconds < AGAIN_MS } == true) return
                triedAt = TimeSource.Monotonic.markNow()
                holds = IosCallAudioEngine.hold()
                if (!holds) return
            }
            if (generation != IosCallAudioEngine.generation) {
                generation = IosCallAudioEngine.generation
                streams.clear()
            }
            val stream = streams.getOrPut(publisher) { Stream(IosCallAudioEngine.player() ?: return) }
            // More than MAX_QUEUED frames behind: drop this one rather than grow the delay.
            if (stream.queued.value >= MAX_QUEUED) return
            val buf = AVAudioPCMBuffer(IosCallAudioEngine.playFormat, pcm.size.toUInt())
            buf.frameLength = pcm.size.toUInt()
            val dst = buf.floatChannelData?.get(0) ?: return
            for (i in pcm.indices) dst[i] = pcm[i] / 32768f
            stream.queued.incrementAndGet()
            stream.player.scheduleBuffer(buf) {
                stream.queued.decrementAndGet()
                IosCallAudioEngine.oneMorePlayed()
            }
        } finally {
            lock.unlock()
        }
    }

    override fun remove(publisher: String) {
        lock.lock()
        try {
            streams.remove(publisher)?.let { IosCallAudioEngine.drop(it.player) }
        } finally {
            lock.unlock()
        }
    }

    override fun stop() {
        lock.lock()
        try {
            ended = true
            streams.values.forEach { IosCallAudioEngine.drop(it.player) }
            streams.clear()
            if (holds) {
                holds = false
                IosCallAudioEngine.release(input = false)
            }
        } finally {
            lock.unlock()
        }
    }

    companion object {
        /** 10 × 20 ms: at most 200 ms queued per member. */
        const val MAX_QUEUED = 10
        const val AGAIN_MS = 1_000L
    }
}
