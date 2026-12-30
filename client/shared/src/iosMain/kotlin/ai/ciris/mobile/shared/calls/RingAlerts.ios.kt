@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package ai.ciris.mobile.shared.calls

import ai.ciris.mobile.shared.calls.media.IosCallAudioEngine
import ai.ciris.mobile.shared.platform.AppVisibility
import ai.ciris.mobile.shared.platform.PlatformLogger
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.CoroutineScope
// Wildcards on purpose, as in QrScanner.ios.kt.
import platform.AVFAudio.*
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSNotification
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSNumber
import platform.Foundation.create
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.darwin.NSObjectProtocol

/**
 * iOS rings while the app is open. A closed or suspended app is not rung: that takes a push and CallKit
 * (CIRISClient#458), and nothing here stands in for them.
 */
internal actual fun platformRingSound(scope: CoroutineScope): RingSound = IosRingSound

/**
 * The ring has a player of its own, for playing only: NO MICROPHONE BEFORE THIS PERSON HAS ACCEPTED (CSD-134 "Ringing").
 * It used to go through the call's loudspeaker, whose engine takes the microphone for its echo canceller: iOS then counts the
 * app as recording from the first ring on, though nobody has answered.
 *
 * The audio session is one for the whole app, so the ring and the call take it in turns, under the call engine's lock and on its
 * queue: the call's engine lets the ring go before it opens ([letGo]); a ring that is told to stop after that leaves the call's
 * session alone; and a ring asked for while a call holds the sound waits until it has let go ([RingInTurn]).
 */
internal object IosRingSound : RingSound {
    private val turn = RingInTurn(
        inTurn = IosCallAudioEngine::inTurn,
        callHasIt = { IosCallAudioEngine.held },
        // On a queue of its own nothing else would catch it, and a ring without a sound is better than an app that ends.
        open = { runCatching { open() }.onFailure { PlatformLogger.w(TAG, "[ring] did not start: ${it::class.simpleName}") } },
        close = { letGo("it is over") },
        onWait = { PlatformLogger.i(TAG, "[ring] no sound yet: a call has it") },
    )
    private var player: AVAudioPlayer? = null
    private var observers = listOf<NSObjectProtocol>()

    private val wav: NSData by lazy {
        val count = RingPattern.SAMPLE_RATE * RingPattern.CYCLE_MS / 1000
        data(RingPattern.wav(count))
    }

    private fun data(bytes: ByteArray): NSData = bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }

    /** The ring the person chose (CSD-155), for the ring that opens next: one cycle of it, looped as today's is. Null is today's. */
    private var chosen: NSData? = null

    override fun start() {
        IosCallAudioEngine.inTurn { chosen = null }
        turn.start()
    }

    override fun start(sound: ai.ciris.mobile.shared.sounds.Sound) {
        // Made here, and set in turn before the ring opens: both go through the engine's queue, in this order.
        val made = runCatching { data(sound.wav()) }.getOrNull()
        IosCallAudioEngine.inTurn { chosen = made }
        turn.start()
    }
    override fun stop() = turn.stop()

    /** The call's engine has let the sound go: a ring that waited for that is heard now. */
    fun callIsOver() = turn.callIsOver()

    private fun tried(what: String, call: (kotlinx.cinterop.CPointer<ObjCObjectVar<NSError?>>) -> Boolean): Boolean = memScoped {
        val error = alloc<ObjCObjectVar<NSError?>>()
        val ok = call(error.ptr)
        if (!ok || error.value != null) PlatformLogger.w(TAG, "[ring] $what: ${if (ok) "done, with a word" else "refused"} ${error.value?.domain ?: "-"} ${error.value?.code ?: "-"}")
        ok
    }

    private fun open() {
        if (player != null) return
        val session = AVAudioSession.sharedInstance()
        // Playing only, and SILENT ON A PHONE SET TO SILENT (Eric, 2026-12-26): a ring aloud in a meeting is worse than one missed.
        // The call's own sound does not follow the switch. iOS does not tell the app where the switch stands.
        tried("the category") { session.setCategory(AVAudioSessionCategorySoloAmbient, AVAudioSessionModeDefault, 0uL, it) }
        if (!tried("the session") { session.setActive(true, it) }) return
        val p = memScoped { val error = alloc<ObjCObjectVar<NSError?>>(); AVAudioPlayer(chosen ?: wav, error.ptr).also { error.value?.let { e -> PlatformLogger.w(TAG, "[ring] the player: ${e.domain} ${e.code}") } } }
        p.numberOfLoops = -1
        p.meteringEnabled = true
        player = p
        val ok = p.play()
        listen()
        PlatformLogger.i(TAG, "[ring] on: ${line(p)}${if (ok) "" else " refused"}")
    }

    /** With the engine's lock held. Nothing to do where no ring sounds: then the session is somebody else's. */
    fun letGo(why: String, toCall: Boolean = false) {
        val p = player ?: return
        observers.forEach { NSNotificationCenter.defaultCenter.removeObserver(it) }
        observers = emptyList()
        val last = line(p)
        p.stop()
        player = null
        // Whoever played music before is told that it can go on, unless a call takes the sound now.
        val to = if (toCall) 0uL else AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation
        tried("ending the session") { AVAudioSession.sharedInstance().setActive(false, to, it) }
        PlatformLogger.i(TAG, "[ring] off: $why; $last")
    }

    /** What the player does, not what was asked of it: where it stands in the pattern and how loud that is, in dB. */
    private fun line(p: AVAudioPlayer): String {
        p.updateMeters()
        val session = AVAudioSession.sharedInstance()
        return "playing=${p.playing} at_ms=${(p.currentTime * 1000).toInt()} db=${p.peakPowerForChannel(0uL).toInt()} category=${session.category} " +
            "route=${session.currentRoute.outputs.joinToString("+") { (it as? AVAudioSessionPortDescription)?.portType ?: "?" }} volume=${(session.outputVolume * 100).toInt()}%"
    }

    /** The system stops a player for a phone call, for a headphone pulled out, and in the background. While it still rings it goes on. */
    private fun again(why: String) = IosCallAudioEngine.inTurn {
        val p = player ?: return@inTurn
        if (!turn.wanted || p.playing) return@inTurn
        tried("the session") { AVAudioSession.sharedInstance().setActive(true, it) }
        val ok = p.play()
        PlatformLogger.i(TAG, "[ring] again ($why): ${line(p)}${if (ok) "" else " refused"}")
    }

    private fun listen() {
        val center = NSNotificationCenter.defaultCenter
        fun on(name: String?, act: (NSNotification?) -> Unit) = center.addObserverForName(name, null, null) { n -> act(n) }
        observers = listOf(
            on(AVAudioSessionRouteChangeNotification!!) { again("the route changed") },
            on(AVAudioSessionInterruptionNotification!!) { n ->
                if ((n?.userInfo?.get(AVAudioSessionInterruptionTypeKey) as? NSNumber)?.unsignedLongValue == AVAudioSessionInterruptionTypeEnded) again("an interruption ended")
            },
            on(UIApplicationDidBecomeActiveNotification) { again("the app is in front again") },
        )
    }

    private const val TAG = "RingAlerts"
}

internal actual fun platformRingNotifier(): RingNotifier = RingNotifier.None

internal actual fun platformAppInFront(): Boolean = AppVisibility.state.value.visible
