package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.calls.CallSession
import ai.ciris.mobile.shared.calls.CallState
import ai.ciris.mobile.shared.calls.CallTransport
import ai.ciris.mobile.shared.calls.RelayAsk
import ai.ciris.mobile.shared.calls.RelayChoice
import ai.ciris.mobile.shared.calls.RelayChoiceStore
import ai.ciris.mobile.shared.calls.RelayNode
import ai.ciris.mobile.shared.calls.networkMetered
import ai.ciris.mobile.shared.calls.media.AudioSource
import ai.ciris.mobile.shared.calls.media.CallAudio
import ai.ciris.mobile.shared.calls.media.CallMediaDevices
import ai.ciris.mobile.shared.calls.media.CallVideoCodec
import ai.ciris.mobile.shared.calls.media.H264Download
import ai.ciris.mobile.shared.calls.media.MeasuringSink
import ai.ciris.mobile.shared.calls.media.opusAvailable
import ai.ciris.mobile.shared.calls.media.toPainter
import ai.ciris.mobile.shared.calls.personKeyOf
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * One call in one room, on the screen (CSD-134): joins through [transport],
 * runs audio through this device's [devices], and leaves when [close] is called,
 * which the screen does when it goes away. A call never runs on unseen.
 *
 * Audio starts once the node says `ready`. Where this platform has no microphone
 * or no Opus yet, the call still joins and hears nothing it cannot play, and
 * [audioUnavailable] says so on screen.
 */
class CallViewModel(
    private val room: String,
    transport: (CoroutineScope) -> CallTransport,
    private val devices: CallMediaDevices,
    /** The person's switch for H.264 where it is a separate download (desktop); null elsewhere. */
    val h264: H264Download? = ai.ciris.mobile.shared.calls.media.h264Download(),
    /** The platform's video encoder, for the camera and for a share; a test passes its own. */
    private val newEncoder: (width: Int, height: Int, fps: Int, bitrate: Int) -> ai.ciris.mobile.shared.calls.media.VideoEncoder? =
        { w, h, fps, bitrate -> ai.ciris.mobile.shared.calls.media.createVideoEncoder(w, h, fps, bitrate) },
    /** What this device can send larger than today's sizes; a test passes its own. */
    private val largeCodecs: List<String> = ai.ciris.mobile.shared.calls.media.largeVideoCodecs(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + kotlinx.coroutines.Dispatchers.Default),
    /** The node this call runs on: whose relay choice it is, and whether this phone's network counts. */
    val relayNode: RelayNode = RelayNode(key = "here", onThisDevice = true, ownPhone = false),
    /** Where the person's relay choice for that node is remembered; a test passes its own. */
    private val relayStore: RelayChoiceStore = RelayChoiceStore.device(relayNode),
    /** This phone's connection as it changes; a test passes its own. */
    network: () -> Flow<Boolean?> = { networkMetered() },
    /** This device's clock, for how long the call goes on and whose picture stopped; a test passes its own. */
    private val clock: () -> Long = { kotlinx.datetime.Clock.System.now().toEpochMilliseconds() },
) : ai.ciris.mobile.shared.calls.HeldCall {
    private val _reach = MutableStateFlow<List<ai.ciris.mobile.shared.calls.ReachMember>?>(null)
    private val transportRef: CallTransport = transport(scope)
    /** A leave the node did not confirm reads the call again (CSD-134 §2.3): the line stands, whatever the answer. */
    val session = CallSession(room, transportRef, scope, rereadAfterLeave = { _reach.value = transportRef.reach(room) })

    /** How reachable the room's other people are before this device calls (CIRISServer 0.5.255); null until read, or where the node has none. */
    val reach: StateFlow<List<ai.ciris.mobile.shared.calls.ReachMember>?> = _reach

    /** Read once when the call screen opens, before any choice is made. */
    fun loadReach() {
        scope.launch { _reach.value = runCatching { transportRef.reach(room) }.getOrNull() }
    }
    override val state: StateFlow<CallState> = session.state

    /**
     * What the devices allowed when this call was started, so its screen opens on the call
     * again when the person comes back to it from elsewhere in the app (CSD-134 §2.3), not
     * on the choice of Voice or Video.
     */
    var ready: ai.ciris.mobile.shared.platform.CallPermissionState.Ready? = null

    private val _relayChoice = MutableStateFlow(RelayChoice.Choice())
    /** The person's own relay choice for the node that carries this call. */
    val relayChoice: StateFlow<RelayChoice.Choice> = _relayChoice.asStateFlow()

    private val _meteredNetwork = MutableStateFlow<Boolean?>(null)
    /** This phone's connection while it carries its own call; null where not known, or not this phone's to say. */
    val meteredNetwork: StateFlow<Boolean?> = _meteredNetwork.asStateFlow()

    /** What the node was last asked, so it is asked again only when that changes. */
    @kotlin.concurrent.Volatile
    private var relaySent: Boolean? = null
    /** Which join [relaySent] belongs to: an answer about an earlier call says nothing about this one. */
    @kotlin.concurrent.Volatile
    private var relayJoin = 0
    private val relayTaps = MutableStateFlow(0)
    private val relayRead = CompletableDeferred<Unit>()
    private val relaySaveLock = Mutex()

    private fun relayWanted(): Boolean? = RelayChoice.wanted(relayNode, _relayChoice.value, _meteredNetwork.value)

    private data class RelayWish(val want: Boolean?, val inCall: Boolean, val taps: Int)

    init {
        // Watched for the whole call, and only where this phone carries it: Wi-Fi to mobile
        // data in the middle of one stops relaying, and back again starts it.
        if (relayNode.ownPhone) network().onEach { _meteredNetwork.value = it }.launchIn(scope)
        scope.launch {
            try {
                val stored = relayStore.load()
                // The person's tap, if it came first, is newer than what was stored.
                _relayChoice.compareAndSet(RelayChoice.Choice(), RelayChoice.Choice(known = true, on = stored))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Not read is not "no choice": a phone stays off until the person says.
                PlatformLogger.w(CALL_LOG_TAG, "[relay] stored choice not read: ${e::class.simpleName}")
            } finally {
                relayRead.complete(Unit)
            }
        }
        scope.launch {
            val wishes = combine(
                _relayChoice, _meteredNetwork, state.map { it is CallState.InCall }.distinctUntilChanged(), relayTaps,
            ) { choice, metered, inCall, taps -> RelayWish(RelayChoice.wanted(relayNode, choice, metered), inCall, taps) }
                .stateIn(this)
            // One ask at a time, always the newest: two in flight could land in the wrong order.
            wishes.collect { settleRelay(it, wishes) }
        }
    }

    /** Tells the node, until it hears: a phone that moved to mobile data must not go on relaying because one request was lost. */
    private suspend fun settleRelay(wish: RelayWish, wishes: StateFlow<RelayWish>) {
        val want = wish.want ?: return
        if (!wish.inCall) return
        var wait = RELAY_RETRY_MS
        while (want != relaySent) {
            val join = relayJoin
            when (session.setRelay(want)) {
                RelayAsk.ANSWERED -> {
                    if (join == relayJoin) relaySent = want
                    return
                }
                RelayAsk.REFUSED -> return
                // It may have reached the node: what the node was told is not known now.
                RelayAsk.FAILED -> if (join == relayJoin) relaySent = null
            }
            if (withTimeoutOrNull(wait) { wishes.first { it != wish } } != null) return
            wait = minOf(wait * 2, RELAY_RETRY_MAX_MS)
        }
    }

    /** What the join says. The stored choice is read first, so a join never says what the person did not choose. */
    private suspend fun relayForJoin(): Boolean? {
        withTimeoutOrNull(RELAY_READ_MS) { relayRead.await() }
        return relayWanted().also {
            relayJoin++
            relaySent = it
        }
    }

    /** The relay switch: remembered for the node that carries this call, and applied to it at once. */
    fun setRelay(on: Boolean) {
        _relayChoice.value = RelayChoice.Choice(known = true, on = on)
        relaySent = null // a tap is always asked, even where the node was asked the same before
        relayTaps.update { it + 1 }
        scope.launch {
            // In order, and to the end: leaving the screen must not lose the choice.
            withContext(NonCancellable) {
                relaySaveLock.withLock {
                    runCatching { _relayChoice.value.on?.let { relayStore.save(it) } }
                        .onFailure { PlatformLogger.w(CALL_LOG_TAG, "[relay] choice not saved: ${it::class.simpleName}") }
                }
            }
        }
    }

    private var audio: CallAudio? = null
    private var starting = false

    // ── the stage (CSD-134 §2.8) ─────────────────────────────────────────

    private val director = ai.ciris.mobile.shared.calls.stage.StageDirector()
    /** The order of the tiles, who speaks, who has the large place, and speech while muted. */
    val look: StateFlow<ai.ciris.mobile.shared.calls.stage.StageDirector.Look> = director.look
    private val _arrangement = MutableStateFlow(ai.ciris.mobile.shared.calls.stage.Arrangement.AUTO)
    /** The person's own choice; it lasts for the call. */
    val arrangement: StateFlow<ai.ciris.mobile.shared.calls.stage.Arrangement> = _arrangement.asStateFlow()
    private val _pinned = MutableStateFlow<String?>(null)
    val pinned: StateFlow<String?> = _pinned.asStateFlow()
    private val _startedMs = MutableStateFlow<Long?>(null)
    /** When this device and someone else were first both in the call, for the running time; null before. */
    val startedMs: StateFlow<Long?> = _startedMs.asStateFlow()
    private val _endedMs = MutableStateFlow<Long?>(null)
    val endedMs: StateFlow<Long?> = _endedMs.asStateFlow()
    /** What is on screen: people and shares by their ids. Null while no stage says so: then everything is decoded. */
    private val onScreen = MutableStateFlow<Set<String>?>(null)
    private val firstPage = MutableStateFlow(0)
    /** Loudness on its way to the director: a level each frame, from the sound's own thread. Null is this microphone. */
    private val levels = kotlinx.coroutines.channels.Channel<Pair<String?, Double>>(256, kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST)
    private var directing: kotlinx.coroutines.Job? = null

    fun arrange(value: ai.ciris.mobile.shared.calls.stage.Arrangement) { _arrangement.value = value; _pinned.value = null }
    fun pin(who: String?) { _pinned.value = who }
    /** The stage's word for what it draws: nothing while another page of the app is open. */
    fun drawn(ids: Set<String>?, first: Int = 0) { onScreen.value = ids; firstPage.value = first }
    /** The app's window is minimised: whatever the stage draws, nobody sees it, and nothing is decoded for it. */
    @kotlin.concurrent.Volatile
    override var windowHidden: Boolean = false

    /** Let go while the app is away, and opened again on coming back if the person had it on; [cameraOff] stays theirs. */
    @kotlin.concurrent.Volatile
    override var cameraResting: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (value) camera?.cameraOff = true // no picture after this one; letting the camera go follows
            scope.launch { videoLock.withLock { if (state.value is CallState.InCall) syncCamera() }; if (statsJob != null) postStats() }
        }

    private val _seen = MutableStateFlow<Set<String>?>(null)
    /**
     * The room's messages that were on screen: those there when the call began, and every one the chat has shown
     * since, beside the call or on its own page. What is not among them is counted on Chat (CSD-134 §2.8). Kept here
     * and not on the call's page, so a look at another page loses none. Null until the room was read once.
     */
    val seen: StateFlow<Set<String>?> = _seen.asStateFlow()
    fun saw(messages: Collection<String>) { _seen.value = messages.toSet() }

    internal fun nowMs(): Long = clock()

    /** One coroutine tells the director everything, so it is never asked from two threads. */
    private fun direct() {
        if (directing != null) return
        directing = scope.launch {
            var looked = 0L
            while (true) {
                val level = kotlinx.coroutines.withTimeoutOrNull(LOOK_EVERY_MS) { levels.receive() }
                val now = nowMs()
                val call = state.value as? CallState.InCall
                if (level != null && call != null) {
                    val (from, loud) = level
                    if (from == null) director.microphone(loud, _muted.value, now)
                    else director.heard(call.stageKey(from), loud, now)
                }
                if (now - looked < LOOK_EVERY_MS) continue
                looked = now
                if (call == null) continue
                if (!_muted.value) director.microphone(0.0, false, now)
                director.people(ai.ciris.mobile.shared.calls.CallSession.tilesFor(call).map { it.stageId })
                director.look(now, firstPage.value, _pinned.value)
            }
        }
    }
    /** Other people's video: their decoders and tiles. It never holds this device's camera. */
    private var video: ai.ciris.mobile.shared.calls.media.CallVideo? = null
    /**
     * This device's camera, being sent. It exists only while its picture is going
     * out, so the camera is held, and its light is on, only then. Set and cleared
     * only with [videoLock] held.
     */
    @kotlin.concurrent.Volatile
    private var camera: ai.ciris.mobile.shared.calls.media.CallVideo? = null
    /** The codec this device's camera is being sent in, or null when it is not sending. */
    private var videoCodec: Int? = null
    /** The camera's codec token (`av1`, `h264`, …) while it sends, for the call's stats: asked each time, since it can change. */
    private var videoCodecName: (() -> String)? = null
    /** The last try found no camera or no encoder. It is not tried again until something changes. */
    private var cameraFailed = false
    private val videoLock = Mutex()
    private var wantsVideo = false
    /** A video call: this device's camera is its to turn on and off. A voice call has none, so no control for one. */
    val videoCall: Boolean get() = wantsVideo
    private var wantsAlert: ai.ciris.mobile.shared.calls.CallAlert? = null
    private var share: ai.ciris.mobile.shared.calls.CallShare? = null
    private var shareVideo: ai.ciris.mobile.shared.calls.media.CallVideo? = null
    private var shareCodec: Int? = null
    private val _shareKind = MutableStateFlow<ai.ciris.mobile.shared.calls.media.VideoKind?>(null)
    /** What this device shares, a whole screen or one window: the call's page and the call bar say the same. */
    val shareKind: StateFlow<ai.ciris.mobile.shared.calls.media.VideoKind?> = _shareKind.asStateFlow()
    /** The id of the call that is giving way, while this device follows its node to the other one. */
    private var movingFrom: String? = null
    /** Keyframes this device sends unasked: when a link comes up, and when the call moved. */
    private val keyframes = ai.ciris.mobile.shared.calls.KeyframeAsks(scope) {
        camera?.requestKeyframe()
        shareVideo?.requestKeyframe()
    }

    /** The latest picture per stream (hex id), with whose it is: one tile each, camera or share. */
    data class Picture(val publisher: String, val image: androidx.compose.ui.graphics.painter.Painter)

    /** A picture goes when its stream ends or its frames stop (CSD-134): never a frozen last frame. */
    private val _pictures = ai.ciris.mobile.shared.calls.StreamPictures<Picture> { clock() }
    val pictures: StateFlow<Map<String, Picture>> = _pictures.state
    private var pruneJob: kotlinx.coroutines.Job? = null

    private val _shareState = MutableStateFlow<ai.ciris.mobile.shared.calls.CallShare.State>(ai.ciris.mobile.shared.calls.CallShare.State.Idle)
    val shareState: StateFlow<ai.ciris.mobile.shared.calls.CallShare.State> = _shareState.asStateFlow()
    private val _shareStopUnconfirmed = MutableStateFlow(false)
    /** This device stopped sharing; the node did not answer the stop. */
    val shareStopUnconfirmed: StateFlow<Boolean> = _shareStopUnconfirmed.asStateFlow()

    private val _selfPicture = MutableStateFlow<androidx.compose.ui.graphics.painter.Painter?>(null)
    /** This device's own camera, as the person sees themselves; null while it is not open. */
    val selfPicture: StateFlow<androidx.compose.ui.graphics.painter.Painter?> = _selfPicture.asStateFlow()

    private val _sentSize = MutableStateFlow<ai.ciris.mobile.shared.calls.media.VideoSize?>(null)
    /** The size this device's camera goes out in now, as encoded; null while none goes out. More says it (CSD-134 §2.9). */
    val sentSize: StateFlow<ai.ciris.mobile.shared.calls.media.VideoSize?> = _sentSize.asStateFlow()

    private val _cameraOff = MutableStateFlow(false)
    val cameraOff: StateFlow<Boolean> = _cameraOff.asStateFlow()

    /** True when a video call found no camera or no encoder here: the call goes on as voice, and says so. */
    private val _videoUnavailable = MutableStateFlow(false)
    val videoUnavailable: StateFlow<Boolean> = _videoUnavailable.asStateFlow()

    private val _cameraFailure = MutableStateFlow<ai.ciris.mobile.shared.calls.media.MediaOpenFailure?>(null)
    /**
     * Why, while [videoUnavailable] and where the platform's own error says: the camera is in
     * use by another program, or it is there and did not start. Null where the platform gave
     * no reason (no camera, no encoder): the screen keeps its general line.
     */
    val cameraFailure: StateFlow<ai.ciris.mobile.shared.calls.media.MediaOpenFailure?> = _cameraFailure.asStateFlow()

    private val _microphoneFailed = MutableStateFlow(false)
    /**
     * True when this device has a microphone and it did not start when the call's audio did.
     * The call goes on and the others are still heard; nothing of this person's is sent.
     */
    val microphoneFailed: StateFlow<Boolean> = _microphoneFailed.asStateFlow()
    private var sink: MeasuringSink? = null

    /** What this device measured since the last stats post (CIRISServer 0.6 `…/call/stats`). */
    private val stats = ai.ciris.mobile.shared.calls.CallStatsWindow { kotlinx.datetime.Clock.System.now().toEpochMilliseconds() }
    private var statsJob: kotlinx.coroutines.Job? = null
    /** The node has no stats route: not asked again in this call. */
    @kotlin.concurrent.Volatile
    private var statsNotServed = false

    private val unseen = ai.ciris.mobile.shared.calls.StreamPictures<Unit> { clock() }
    /**
     * Whose H.264 video arrives now while this device has H.264 turned off, so their tile has no picture, by the
     * publisher of the stream. The screen names the person and offers the switch. Nobody is named for a camera that
     * was turned off since: like a picture, it goes when its frames stop.
     */
    val h264Needed: StateFlow<Set<String>> = unseen.state.map { it.keys }.stateIn(scope, SharingStarted.Eagerly, emptySet())

    private val _muted = MutableStateFlow(false)
    val muted: StateFlow<Boolean> = _muted.asStateFlow()

    private val _audioUnavailable = MutableStateFlow(!opusAvailable)

    /**
     * True when this device cannot capture or play call audio: no Opus on this
     * platform yet, no microphone or speaker when the call started, or a microphone
     * that did not start ([microphoneFailed]). Said on screen, never silent. Found
     * out when audio starts, not by opening devices early.
     */
    val audioUnavailable: StateFlow<Boolean> = _audioUnavailable.asStateFlow()

    init {
        // The node asks for a keyframe on this device's camera stream when its video resumes
        // after edge held some (edge 45.3): the next frame is one, so nobody waits seconds for a picture.
        session.keyframeWanted.onEach { asked ->
            val stream = asked.streamId
            // A link that came up needs a picture to start from and has lost nothing.
            fun ask(v: ai.ciris.mobile.shared.calls.media.CallVideo?) = if (asked.why == "leg_up") v?.requestKeyframe() else v?.keyframeAfterLoss()
            // Matched by stream id against this device's own streams: the camera, and a share.
            val mine = (session.state.value as? ai.ciris.mobile.shared.calls.CallState.InCall)?.myStreamId
            val sharing = (share?.state?.value as? ai.ciris.mobile.shared.calls.CallShare.State.Sharing)?.streamId
            when (stream) {
                mine -> ask(camera)
                sharing -> ask(shareVideo)
            }
        }.launchIn(scope)
        // A link came up: whoever is behind it has no picture of this device to start from. A
        // keyframe on each of this device's own video streams, the camera and a share, at most
        // one a second however many links come up (CSD-134 §2.6). A node that also asks by
        // `keyframe_wanted` gets the same one: a keyframe asked for twice before the next
        // frame is one keyframe.
        session.linkUp.onEach { keyframes.want() }.launchIn(scope)
        session.linkBack.onEach { camera?.linkBack(); shareVideo?.linkBack() }.launchIn(scope)
        // The call gave way to another call of the room and this device followed it there (CSD-134
        // §2.5): what the person had on goes on. Audio and camera send on the session's socket and
        // need nothing but a keyframe for the people there; a share is its own stream and is
        // started again in the call the node joined.
        state.map { (it as? CallState.InCall)?.let { c -> c.callId to c.moving } }.distinctUntilChanged().onEach { now ->
            val (callId, moving) = now ?: run { movingFrom = null; return@onEach }
            val from = movingFrom
            if (moving) {
                if (from == null) movingFrom = callId
            } else if (from != null) {
                movingFrom = null
                val moved = callId != from
                share?.afterMove(moved)
                if (moved) keyframes.want()
            }
        }.launchIn(scope)
        // Audio follows the node's ready; a member's departure releases their slot.
        state.onEach { s ->
            // Calls keep the session alive (the owner's ruling): joining or in the call,
            // the request gate stays open with the app in the background (AppVisibility).
            ai.ciris.mobile.shared.platform.AppVisibility.hold(this@CallViewModel, s is CallState.Joining || s is CallState.InCall)
            if (s is CallState.InCall && s.ready && audio == null && !starting) {
                starting = true
                audioLock.withLock { startAudio() }
                videoLock.withLock { startReceiving() }
                startStats()
                startShows()
                startGaps()
            }
            if (s is CallState.InCall) {
                direct()
                _endedMs.value = null
                if (_startedMs.value == null && s.ready && ai.ciris.mobile.shared.calls.CallSession.tilesFor(s).isNotEmpty()) _startedMs.value = nowMs()
                _pictures.end(s.endedStreams)
                if (pruneJob == null) pruneJob = scope.launch {
                    while (true) { kotlinx.coroutines.delay(ai.ciris.mobile.shared.calls.StreamPictures.PRUNE_EVERY_MS); _pictures.prune(); unseen.prune(); lookHeldBack() }
                }
                s.departed.keys.forEach { audio?.forget(it) }
                // More people than the node carries video for: the camera is released and a
                // share ends. Back under it, the camera sends again if the person left it on.
                if (!s.videoAllowed && share != null) { stopShare(); shareTaken(s) }
                videoLock.withLock { syncCamera() }
            }
            if (s is CallState.Left || s is CallState.Refused || s is CallState.NotConnected) {
                pruneJob?.cancel(); pruneJob = null
                directing?.cancel(); directing = null
                if (_endedMs.value == null) _endedMs.value = nowMs()
                _pictures.clear(); unseen.clear()
                statsJob?.cancel(); statsJob = null
                showsJob?.cancel(); showsJob = null
                gapsJob?.cancel(); gapsJob = null
                stopAudio()
                videoLock.withLock { stopCamera(); cameraFailed = false }
            }
        }.launchIn(scope)
        // H.264 turned on or off during a call. Receiving needs nothing here: the next
        // H.264 frame finds a decoder or does not. Sending does, when H.264 is what this
        // device sends (or would, having had no encoder until now).
        h264?.state?.onEach { st ->
            val on = st == H264Download.State.ON
            if (on) unseen.clear()
            videoLock.withLock {
                if (video == null) return@withLock
                // On, after a try that found no encoder: try again. Off, while H.264 is
                // what the camera is sent in: stop, and send AV1 if this machine can.
                val again = if (on) cameraFailed else videoCodec == CallVideoCodec.TEMPORAL_LAYERED
                if (again) {
                    stopCamera()
                    cameraFailed = false
                    _videoUnavailable.value = false
                    syncCamera()
                }
            }
            if (!on && shareCodec == CallVideoCodec.TEMPORAL_LAYERED) stopShare()
        }?.launchIn(scope)
    }

    /** [alert] is how the room hears of the call when this join starts it; null leaves it to the node. */
    fun join(video: Boolean, alert: ai.ciris.mobile.shared.calls.CallAlert? = null) {
        wantsVideo = video
        wantsAlert = alert
        session.join(video, alert) { relayForJoin() }
    }

    fun setCameraOff(value: Boolean) {
        _cameraOff.value = value
        camera?.cameraOff = value // no frame after this one; releasing the camera follows
        if (!value) cameraFailed = false // turning it on is asking again
        scope.launch { videoLock.withLock { syncCamera() }; postStats() }
    }

    /**
     * Try again, pressed under the line that says the camera could not be started: the device
     * is asked once more. The line stays until the camera opens, and comes back with the new
     * reason if it does not.
     */
    fun retryCamera() {
        scope.launch {
            videoLock.withLock {
                if (camera != null) return@withLock
                cameraFailed = false
                syncCamera()
            }
            postStats()
        }
    }

    private fun hex(id: ByteArray) = id.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    /** Always decode others' video, even on a voice call: they may have their camera on. */
    private fun startReceiving() {
        video = ai.ciris.mobile.shared.calls.media.CallVideo(
            session = session,
            source = null,
            encoder = null,
            scope = scope,
            render = { publisher, streamId, frame ->
                picturesSeen++
                // They send something this device shows after all: the codec they changed to.
                unseen.end(listOf(publisher))
                stats.decodedFrame(frame.width, frame.height)
                val image = frame.toPainterSafe() ?: return@CallVideo
                _pictures.put(hex(streamId), Picture(publisher, image))
            },
            undecodable = { publisher, codecId ->
                if (codecId == CallVideoCodec.TEMPORAL_LAYERED && h264 != null && h264.state.value != H264Download.State.ON) unseen.put(publisher, Unit)
            },
        ).also { v ->
            v.setDrawn { publisher, stream ->
                if (windowHidden) return@setDrawn false
                val seen = onScreen.value ?: return@setDrawn true
                val call = state.value as? CallState.InCall ?: return@setDrawn true
                if (stream in call.shares) stream in seen else call.stageKey(publisher) in seen
            }
            v.start()
        }
    }

    /**
     * The camera is held exactly while its picture is being sent: a video call,
     * the person's camera on, and a call the node carries video for. At any other
     * time it is released, so the device's camera light is on only when someone
     * can see the picture. Called with [videoLock] held, whenever one of those changes.
     */
    private suspend fun syncCamera() {
        if (!cameraWanted()) {
            stopCamera()
            return
        }
        if (camera != null || cameraFailed) return
        val source = devices.camera()
        // Getting the camera can wait on the person (the browser asks them). If the call
        // ended, grew, or they turned the camera off meanwhile, it is let go unused.
        if (!cameraWanted()) {
            source?.stop()
            return
        }
        // Opened at the size asked for, and reopened at the size the camera really sends.
        val sizing = sizingOf(ai.ciris.mobile.shared.calls.media.VideoKind.CAMERA).also { cameraSizing = it }
        val encoder = source?.let {
            newEncoder(640, 480, 15, sizing.rate)?.let { first ->
                ai.ciris.mobile.shared.calls.media.ResizingVideoEncoder(640, 480, first) { w, h -> encoderFor(sizing, w, h, 15) }
            }
        }
        if (source == null || encoder == null) {
            // The encoder is tried only once a camera opened; when there is none the
            // platform has already logged why ("[camera] not opened: ...").
            PlatformLogger.w(
                CALL_LOG_TAG,
                if (source == null) "[camera] unavailable: no camera opened" else "[camera] unavailable: the camera opened but no encoder did",
            )
            // Getting the source may already have opened the camera (desktop, the browser): let it go.
            source?.stop()
            cameraFailed = true
            _cameraFailure.value = if (source == null) devices.cameraFailure else null
            _videoUnavailable.value = true
            return
        }
        _videoUnavailable.value = false
        _cameraFailure.value = null
        videoCodec = encoder.codecId
        videoCodecName = { encoder.codecName }
        PlatformLogger.i(CALL_LOG_TAG, "[camera] opened; encoder ${encoder.codecName} opened at 640x480")
        var firstSent = false
        cameraSource = source
        source.whenEnded { scope.launch { cameraEnded(source) } }
        camera = ai.ciris.mobile.shared.calls.media.CallVideo(
            session = session, source = source, encoder = encoder, scope = scope,
            render = { _, _, _ -> }, receive = false,
            publish = { f ->
                session.publish(f).also { sent ->
                    if (sent) {
                        stats.sent(f.payload.size)
                        cameraBytes += f.payload.size
                        camera?.sendStats?.let { _sentSize.value = ai.ciris.mobile.shared.calls.media.VideoSize(it.sentWidth, it.sentHeight) }
                        if (!firstSent) {
                            firstSent = true
                            PlatformLogger.i(CALL_LOG_TAG, "[camera] first video frame sent (${f.payload.size} bytes)")
                        }
                    }
                }
            },
            preview = { frame ->
                stats.captured(frame.width, frame.height)
                frame.toPainterSafe()?.let { _selfPicture.value = it }
            },
            canSend = ::canSendVideo,
            sizing = sizing,
            behindMs = { session.behindMs }, leftOut = { session.leftOut },
        ).also { it.start() }
    }

    /**
     * The camera is held while the person has it on, the app is not away ([cameraResting]), in a video call the node carries
     * video for: from the moment the call is joined, so they see themselves while it
     * connects (Eric, 2026-11-26: "I do not see my video preview"). Frames go out only
     * once the node says ready ([canSendVideo]).
     */
    private fun cameraWanted(): Boolean {
        val call = state.value as? CallState.InCall ?: return false
        return call.videoAllowed && wantsVideo && !_cameraOff.value && !cameraResting
    }

    /** Whether [call]'s others can show nothing this device could send: the camera's picture then goes to nobody, and the page says so. */
    fun nobodyCanShow(call: CallState.InCall): Boolean =
        ai.ciris.mobile.shared.calls.media.sendAs(ai.ciris.mobile.shared.calls.media.limitsInTest(call.videoLimits), largeCodecs) == ai.ciris.mobile.shared.calls.media.SendAs.NothingFits

    /** What size and codec a stream of [kind] has while the call goes on (CSD-134 §2.9). */
    private fun sizingOf(kind: ai.ciris.mobile.shared.calls.media.VideoKind) = ai.ciris.mobile.shared.calls.media.StreamSizing(
        kind, largeCodecs,
        limits = {
            val call = state.value as? CallState.InCall
            // The last link closed: nobody is linked, whether or not the node has said its limits again by now.
            val alone = call != null && session.everyLinkClosed(call)
            ai.ciris.mobile.shared.calls.media.limitsInTest(call?.videoLimits)?.let { said ->
                split.part(if (alone) said.copy(path = null) else said, kind, shareSizing?.asks)
            }
        },
        power = ai.ciris.mobile.shared.calls.media.PowerNow({ clock() }) { ai.ciris.mobile.shared.calls.media.devicePower() }::get,
        // One encoder does both, and what is shared is to be read: the camera gives way.
        // One that is not sent takes nothing.
        besideShare = { kind == ai.ciris.mobile.shared.calls.media.VideoKind.CAMERA && shareSizing?.asks != null },
        besideCamera = { camera != null && cameraSizing?.gives == true },
        bits = ai.ciris.mobile.shared.calls.media.CallBitrate.of(kind, ai.ciris.mobile.shared.platform.getPlatform()),
        nowMs = { clock() },
    )

    /** The encoder for the next pictures: a large one where [sizing] says so, else the one every version sends with. */
    private fun encoderFor(sizing: ai.ciris.mobile.shared.calls.media.StreamSizing, w: Int, h: Int, fps: Int): ai.ciris.mobile.shared.calls.media.VideoEncoder? {
        val codec = sizing.codec ?: return newEncoder(w, h, fps, sizing.rate)
        val rate = sizing.rate
        return ai.ciris.mobile.shared.calls.media.createLargeVideoEncoder(codec, w, h, 30, rate).also {
            PlatformLogger.i(CALL_LOG_TAG, "[video] ${w}x$h in $codec at $rate bit/s: ${if (it == null) "no encoder" else "opened"}")
        }
    }

    private fun lookHeldBack() {
        val camera = camera != null && cameraSizing?.paused == true
        if (camera) _sentSize.value = null // More names the size that goes out, and none does
        val share = shareVideo != null && shareSizing?.paused == true
        _heldBack.value = camera || share
        _shareNeedsUpdate.value = share && !camera && shareSizing?.needsUpdate == true
    }

    private fun canSendVideo(): Boolean = (state.value as? CallState.InCall)?.let { it.ready && it.videoAllowed } ?: false

    private var cameraSource: ai.ciris.mobile.shared.calls.media.VideoSource? = null

    /**
     * The camera stopped by itself. The person's own picture would stand still and look as if they were seen, so it goes, and the page
     * says what it says of a camera that did not start, with Try again (CSD-134 §2).
     */
    private suspend fun cameraEnded(source: ai.ciris.mobile.shared.calls.media.VideoSource) {
        videoLock.withLock {
            if (cameraSource !== source) return
            PlatformLogger.w(CALL_LOG_TAG, "[camera] stopped giving pictures: closed, and the page says so")
            stopCamera()
            cameraFailed = true
            _cameraFailure.value = ai.ciris.mobile.shared.calls.media.MediaOpenFailure.NOT_STARTED
            _videoUnavailable.value = true
        }
        postStats()
    }

    /** With [videoLock] held. */
    private fun stopCamera() {
        camera?.stop()
        camera = null
        cameraSource = null
        videoCodec = null
        videoCodecName = null
        _sentSize.value = null
        _selfPicture.value = null
    }

    /**
     * Share a screen or a window as its own stream (CSD-134): a second socket, a
     * low frame rate, and a tile for everyone else. Waits on the node for the
     * route (Edge 45.1); a node without it refuses by name.
     */
    fun startShare(source: ai.ciris.mobile.shared.calls.media.VideoSource, width: Int = 1280, height: Int = 720) {
        if (share != null) return
        _shareTaken.value = false
        askForVideo()
        val sh = ai.ciris.mobile.shared.calls.CallShare(
            room, transportRef, scope,
            // The call is read again (what reach reads) after a share write with no answer.
            reread = { _reach.value = transportRef.reach(room) },
            // The share's socket can close before this device has read `call_replaced` on the
            // call's own socket: it waits a moment for the call to say which it is, moving or over.
            moving = {
                (state.value as? CallState.InCall)?.moving == true ||
                    (withTimeoutOrNull(SHARE_HOLD_MS) { state.first { it !is CallState.InCall || it.moving } } as? CallState.InCall)?.moving == true
            },
        )
        share = sh
        // A screen that gives nothing any more is no longer shared: the others would go on looking at a picture that stands still.
        source.whenEnded { scope.launch { if (share === sh) stopShare() } }
        _shareKind.value = source.kind
        sh.stopUnconfirmed.onEach { _shareStopUnconfirmed.value = it }.launchIn(scope)
        sh.state.onEach { st ->
            _shareState.value = st
            if (st is ai.ciris.mobile.shared.calls.CallShare.State.Sharing && shareVideo == null) {
                val sizing = sizingOf(source.kind).also { shareSizing = it }
                val enc = newEncoder(width, height, 5, sizing.rate)?.let { first ->
                    // A window's size is its own, and changes when it is resized.
                    ai.ciris.mobile.shared.calls.media.ResizingVideoEncoder(width, height, first) { w, h -> encoderFor(sizing, w, h, 5) }
                }
                if (enc == null) { shareSizing = null; sh.stop(); return@onEach }
                shareCodec = enc.codecId
                shareVideo = ai.ciris.mobile.shared.calls.media.CallVideo(
                    session = session, source = source, encoder = enc, scope = scope,
                    render = { _, _, _ -> }, publish = sh::publish, receive = false, sizing = sizing,
                    behindMs = { sh.behindMs }, leftOut = { sh.leftOut },
                ).also { it.start() }
            }
            if (st is ai.ciris.mobile.shared.calls.CallShare.State.Stopped ||
                st is ai.ciris.mobile.shared.calls.CallShare.State.Refused ||
                st is ai.ciris.mobile.shared.calls.CallShare.State.NotKnown
            ) {
                shareVideo?.stop(); shareVideo = null; shareCodec = null; shareSizing = null
                // Refused too: kept, it made every later press of Share do nothing.
                if (share === sh) share = null
            }
        }.launchIn(scope)
        sh.start()
    }

    private val _shareTaken = MutableStateFlow(false)
    /** The node took this device's share away a moment ago, and the line about the video says nothing of a screen. */
    val shareTaken: StateFlow<Boolean> = _shareTaken.asStateFlow()

    private fun shareTaken(s: CallState.InCall) {
        // The line about too many people names screen sharing itself.
        if (s.videoOff == ai.ciris.mobile.shared.calls.VideoOff.TOO_MANY || s.videoOff == ai.ciris.mobile.shared.calls.VideoOff.DEVICE_LIMIT) return
        _shareTaken.value = true
        scope.launch { kotlinx.coroutines.delay(SHARE_TAKEN_MS); _shareTaken.value = false }
    }

    /** Pressed where the node refused video for a reason nothing here will take back: asked once more, by sending. */
    fun askForVideo() = session.askForVideo()

    fun stopShare() {
        shareVideo?.stop(); shareVideo = null; shareCodec = null; shareSizing = null
        share?.stop(); share = null
    }

    fun setMuted(value: Boolean) {
        _muted.value = value
        audio?.muted = value
        if (statsJob != null) scope.launch { postStats() }
    }

    /** Every [CallStatsWindow.PERIOD_MS] while in the call, so the node's log holds what this device saw. */
    private fun startStats() {
        if (statsJob != null || statsNotServed) return
        stats.take(null, false, false, false) // a fresh window from the call's start
        statsJob = scope.launch {
            while (true) {
                kotlinx.coroutines.delay(ai.ciris.mobile.shared.calls.CallStatsWindow.PERIOD_MS)
                if (!postStats()) break
            }
        }
    }

    /**
     * Says what this device can show, when that changes in the middle of the call: less while the others' sound comes late, or
     * where large pictures turn out to be too much for this computer; and more again (CSD-134 §2.9). A device that said
     * nothing at the join counts as an older one and says nothing here.
     */
    private fun startShows() {
        if (showsJob != null || ai.ciris.mobile.shared.calls.media.deviceShows() == null) return
        val late = ai.ciris.mobile.shared.calls.media.SoundLate()
        val shows = ai.ciris.mobile.shared.calls.media.ShowsNow { ai.ciris.mobile.shared.calls.media.deviceShows().orEmpty() }
        val lock = Mutex()
        var pieces = 0
        showsJob = scope.launch {
            launch {
                session.frames.collect { f ->
                    if (f.codecId == ai.ciris.mobile.shared.calls.CallFrames.CODEC_OPAQUE && f.sourceTsMs > 0uL) lock.withLock { pieces++; late.arrived(f.publisher, f.sourceTsMs.toLong(), nowMs()) }
                }
            }
            var looks = 0
            while (true) {
                kotlinx.coroutines.delay(SHOWS_LOOK_MS)
                val ms = lock.withLock { late.nowMs(nowMs()) }
                // For a round that measures a slow line: once a second, in test mode only.
                if (++looks % 2 == 0 && ai.ciris.mobile.shared.platform.TestAutomation.isEnabled()) {
                    val heard = lock.withLock { pieces.also { pieces = 0 } }
                    val size = _sentSize.value
                    PlatformLogger.i(
                        CALL_LOG_TAG,
                        "[line] target=${(state.value as? CallState.InCall)?.videoLimits?.targetBps ?: "-"} asked=${cameraSizing?.rate ?: "-"} sent=${cameraBytes * 8} " +
                            "size=${size?.let { "${it.width}x${it.height}" } ?: "-"} sound=$heard late=$ms seen=$picturesSeen",
                    )
                    cameraBytes = 0
                    picturesSeen = 0
                }
                val said = shows.look(ms, nowMs()) ?: continue
                PlatformLogger.i(CALL_LOG_TAG, "[shows] sound $ms ms late: ${said.joinToString(" ") { "${it.codec} ${it.maxHeight ?: "-"}" }}")
                transportRef.sayShows(room, said)
            }
        }
    }
    private var showsJob: kotlinx.coroutines.Job? = null
    private var gapsJob: kotlinx.coroutines.Job? = null

    /** The longest silence of each sender's voice and pictures, every five seconds, for the log only ([ai.ciris.mobile.shared.calls.media.ArrivalGaps]). */
    private fun startGaps() {
        if (gapsJob != null) return
        val gaps = ai.ciris.mobile.shared.calls.media.ArrivalGaps()
        val lock = Mutex()
        gapsJob = scope.launch {
            launch {
                session.frames.collect { f ->
                    val what = when {
                        f.codecId == ai.ciris.mobile.shared.calls.CallFrames.CODEC_OPAQUE -> ai.ciris.mobile.shared.calls.media.ArrivalGaps.What.VOICE
                        hex(f.streamId) in (state.value as? CallState.InCall)?.shares.orEmpty() -> ai.ciris.mobile.shared.calls.media.ArrivalGaps.What.SCREEN
                        else -> ai.ciris.mobile.shared.calls.media.ArrivalGaps.What.PICTURES
                    }
                    lock.withLock { gaps.arrived(f.publisher, what, nowMs()) }
                }
            }
            while (true) {
                kotlinx.coroutines.delay(ai.ciris.mobile.shared.calls.media.ArrivalGaps.EVERY_MS)
                lock.withLock { gaps.line(nowMs()) }?.let { PlatformLogger.i(CALL_LOG_TAG, "[gaps] longest silence in ms, $it") }
            }
        }
    }
    /** What the camera's stream was asked for and what it sent since the last look: for a round's log only. */
    private var cameraSizing: ai.ciris.mobile.shared.calls.media.StreamSizing? = null
    /** The shared screen's stream: what it asks for is not there for the camera ([ai.ciris.mobile.shared.calls.media.SendSplit]). */
    @kotlin.concurrent.Volatile
    private var shareSizing: ai.ciris.mobile.shared.calls.media.StreamSizing? = null
    private val split = ai.ciris.mobile.shared.calls.media.SendSplit()
    private val _heldBack = MutableStateFlow(false)
    /** This device's camera or shared screen is on and not sent, because the line has too little left for it (CSD-134 §2.9). */
    val heldBack: StateFlow<Boolean> = _heldBack.asStateFlow()
    private val _shareNeedsUpdate = MutableStateFlow(false)
    /** Of [heldBack]: only the shared screen, and because somebody's device is older. The line is not slow. */
    val shareNeedsUpdate: StateFlow<Boolean> = _shareNeedsUpdate.asStateFlow()
    @kotlin.concurrent.Volatile
    private var cameraBytes = 0L
    /** The others' pictures decoded since the last look; for the same log. */
    @kotlin.concurrent.Volatile
    private var picturesSeen = 0

    /** One stats post; false once the node says it has no such route. */
    private suspend fun postStats(): Boolean {
        if (statsNotServed || state.value !is CallState.InCall) return !statsNotServed
        val sending = camera != null && !_cameraOff.value
        val reading = stats.take(
            codec = if (sending) videoCodecName?.invoke() else if (audio != null) "opus" else null,
            cameraOn = sending,
            micOn = audio != null && !_microphoneFailed.value && !_muted.value,
            sending = sending,
        )
        val answer = transportRef.postStats(room, reading)
        if (answer == ai.ciris.mobile.shared.calls.StatsAnswer.NOT_SERVED) {
            statsNotServed = true
            PlatformLogger.i(CALL_LOG_TAG, "[stats] this node has no call stats route; not posting in this call")
            return false
        }
        return true
    }

    /** What has been heard from [member]: frames and pitch, for the screen's test tags. */
    fun heard(member: String): MeasuringSink.Heard? = sink?.heard(member)

    private suspend fun startAudio() {
        if (!opusAvailable) {
            PlatformLogger.w(CALL_LOG_TAG, "[audio] no Opus codec on this device: no call audio")
            return
        }
        val mic = devices.microphone()
        val speaker = devices.speaker()
        PlatformLogger.i(CALL_LOG_TAG, "[audio] microphone=${mic != null} speaker=${speaker != null}")
        // Left while the device was asked for (the browser asks the person): it is not opened for a call that is over.
        if (state.value !is CallState.InCall) {
            runCatching { mic?.stop() }
            return
        }
        _microphoneFailed.value = false
        // Said again at each start: a device that was missing may be there at a Try again.
        _audioUnavailable.value = mic == null || speaker == null
        if (mic == null) return
        val s = MeasuringSink(speaker) { publisher, level -> levels.trySend(publisher to level) }
        sink = s
        var started = true
        // The device is there and may still not open (desktop: the line is opened at start, and
        // Java Sound throws). That was not caught: it ended the watcher of the call's state, so
        // the call had no sound either way, no camera, and nothing on screen said so
        // (CIRISClient#633). Now the call's audio starts without it, so the others are still
        // heard, and the screen says the microphone could not be started. No platform's error
        // says another program has the microphone, so that is never said.
        val guarded = object : AudioSource {
            override val steady get() = mic.steady
            override fun start(onFrame: (ShortArray) -> Unit) {
                try {
                    mic.start { micPieces++; onFrame(it) }
                } catch (e: Exception) {
                    started = false
                    PlatformLogger.w(CALL_LOG_TAG, "[audio] the microphone did not start: ${errorForLog(e)}")
                    runCatching { mic.stop() }
                }
            }
            override fun stop() = mic.stop()
        }
        audio = CallAudio(session, guarded, s, scope, onMutedLevel = { levels.trySend(null to it) }).also { it.muted = _muted.value; it.start() }
        if (!started) {
            _microphoneFailed.value = true
            _audioUnavailable.value = true
        }
        watchSound(mic.steady && started, speaker != null)
    }

    @kotlin.concurrent.Volatile
    private var micPieces = 0L
    private var soundJob: kotlinx.coroutines.Job? = null

    /**
     * A microphone that is open and gives nothing is told to the person and, with the next stats, to the node: "mic_on" was true
     * through a whole call in which an iPhone sent no sound (2026-12-26). It is taken back when it gives again. And what the
     * sound really does goes into the log, a line every ten seconds: numbers, no sound and no name.
     */
    private fun watchSound(steady: Boolean, speaker: Boolean) {
        soundJob?.cancel()
        val silent = ai.ciris.mobile.shared.calls.media.SilentMicrophone()
        soundJob = scope.launch {
            var looks = 0
            var said = false
            while (audio != null) {
                kotlinx.coroutines.delay(ai.ciris.mobile.shared.calls.media.SilentMicrophone.EVERY_MS)
                if (steady) {
                    val nothing = silent.look(micPieces)
                    if (nothing != said) {
                        said = nothing
                        PlatformLogger.w(CALL_LOG_TAG, if (nothing) "[audio] the microphone is open and gives nothing" else "[audio] the microphone gives sound again")
                        _microphoneFailed.value = nothing
                        _audioUnavailable.value = nothing || !speaker
                        postStats()
                    }
                }
                if (++looks % SOUND_LINE_EVERY == 0) devices.sound()?.let { PlatformLogger.i(CALL_LOG_TAG, "[sound] ${it.line()}") }
            }
        }
    }

    /** What the sound does behind the counting of what arrives ([ai.ciris.mobile.shared.calls.media.SoundFacts]). */
    fun sound(): ai.ciris.mobile.shared.calls.media.SoundFacts? = devices.sound()

    /**
     * Whether asking the devices again can change [audioUnavailable]: not where this platform
     * has no Opus codec, which no press brings. The screen offers Try again only where it can.
     */
    val audioRetryable: Boolean get() = opusAvailable

    /**
     * Try again, pressed under the line that says the microphone could not be started, or that
     * this device has no call audio: the microphone and the speaker are asked for once more.
     */
    fun retryMicrophone() {
        scope.launch {
            // One after the other: a second press right after the first finds the microphone started, not half started.
            audioLock.withLock {
                if (!audioRetryable || !_audioUnavailable.value || (state.value as? CallState.InCall)?.ready != true) return@launch
                audio?.stop()
                audio = null
                startAudio()
            }
            postStats()
        }
    }

    private val audioLock = Mutex()

    private fun stopAudio() {
        soundJob?.cancel()
        soundJob = null
        audio?.stop()
        audio = null
        video?.stop()
        video = null
        // The camera sends nothing from here; it is released under the lock, by the
        // state's change to Left (and by close()), since a sync may be using it now.
        camera?.cameraOff = true
        stopShare()
    }

    /** This device left but the node did not answer the leave. */
    override val leaveUnconfirmed: StateFlow<Boolean> get() = session.leaveUnconfirmed

    override fun leave(reason: ai.ciris.mobile.shared.calls.LeaveReason) {
        stopAudio()
        session.leave(reason)
    }

    /**
     * How the room hears of a call this device rejoins, which the button says at the press (CSD-134, L12): the
     * opener's choice, else the node's own default for a room of [roomPeople].
     */
    fun rejoinAlert(roomPeople: Int?): ai.ciris.mobile.shared.calls.CallAlert =
        wantsAlert ?: ai.ciris.mobile.shared.calls.CallAlert.defaultFor(roomPeople)

    /**
     * A new stream after leaving: rejoining is never the old stream resumed. [alert] is what the button said; null
     * where the node offers no choice, and it decides. What the person arranged was the call's before. A second press
     * finds the call on its way, or there, and changes nothing of it.
     */
    fun rejoin(alert: ai.ciris.mobile.shared.calls.CallAlert? = wantsAlert) {
        if (state.value is CallState.Joining || state.value is CallState.InCall) return
        starting = false
        _startedMs.value = null
        _endedMs.value = null
        statsNotServed = false
        arrange(ai.ciris.mobile.shared.calls.stage.Arrangement.AUTO)
        _shareState.value = ai.ciris.mobile.shared.calls.CallShare.State.Idle
        _shareStopUnconfirmed.value = false
        session.join(wantsVideo, alert) { relayForJoin() }
    }

    /**
     * Rejoin pressed inside a call: under the line that says this device can't reach the others
     * (CSD-134 §2.4), or as a failed path's Try again (§2.1). This device leaves and joins
     * again as a new stream; the join goes out once the node has answered the leave
     * ([CallSession.join]). [from] names the control in the log: a leave with a join right
     * after it used to read the same whichever was pressed (CIRISClient#633). A press that
     * finds no call to leave (the first press's join is on its way) does nothing.
     */
    fun rejoinInCall(from: String, alert: ai.ciris.mobile.shared.calls.CallAlert? = wantsAlert) {
        if (state.value !is CallState.InCall) return
        PlatformLogger.i(CALL_LOG_TAG, "[rejoin] pressed in the call, from=$from: leaving, then joining as a new stream")
        leave()
        rejoin(alert)
    }

    private var closed = false

    override fun close() {
        leave()
        ai.ciris.mobile.shared.platform.AppVisibility.hold(this, false)
        if (closed) return
        closed = true
        // The scope ends only once the camera is let go, since a sync may be holding it right now, and once the node
        // has heard the leave: cut off with the page, the request was lost on its way and nobody was told.
        scope.launch {
            videoLock.withLock { stopCamera() }
            session.leaveTold()
        }.invokeOnCompletion { scope.cancel() }
    }
}

/** How long the page says that this device's share was taken away, before the line that says why. */
private const val SHARE_TAKEN_MS = 8_000L

/** Looks of a second between two lines about the sound. */
private const val SOUND_LINE_EVERY = 10

/** How often the stage is looked at again. */
private const val LOOK_EVERY_MS = 250L

/** The id a tile is keyed by: the person, or the publisher while the node has not said whose it is. */
internal val ai.ciris.mobile.shared.calls.Attendee.stageId: String get() = person ?: member

/** The tile a publisher's sound or picture belongs to. */
internal fun CallState.InCall.stageKey(publisher: String): String =
    personKeyOf(publisher) ?: attendees[publisher]?.person ?: publisher

/** A frame that cannot be converted costs one picture, never the call. */
private fun ai.ciris.mobile.shared.calls.media.VideoFrame.toPainterSafe(): androidx.compose.ui.graphics.painter.Painter? =
    runCatching { toPainter() }.getOrNull()

private const val CALL_LOG_TAG = "CallViewModel"
private const val SHOWS_LOOK_MS = 500L

/** How long a join waits for the stored relay choice. A phone that has not read it says off. */
private const val RELAY_READ_MS = 3_000L
private const val RELAY_RETRY_MS = 2_000L
private const val RELAY_RETRY_MAX_MS = 30_000L

/** How long a share whose socket the node closed waits to learn whether the call is moving or over. */
private const val SHARE_HOLD_MS = 1_500L
