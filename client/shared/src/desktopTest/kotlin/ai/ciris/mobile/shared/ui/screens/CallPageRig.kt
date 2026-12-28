package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.ui.primitives.readOr
import ai.ciris.mobile.shared.Screen
import ai.ciris.mobile.shared.ShellDestination
import ai.ciris.mobile.shared.calls.ActiveCalls
import ai.ciris.mobile.shared.calls.CallAlert
import ai.ciris.mobile.shared.calls.CallJoinAnswer
import ai.ciris.mobile.shared.calls.CallShareAnswer
import ai.ciris.mobile.shared.calls.CallSocket
import ai.ciris.mobile.shared.calls.CallSocketMessage
import ai.ciris.mobile.shared.calls.CallTransport
import ai.ciris.mobile.shared.calls.Layer
import ai.ciris.mobile.shared.calls.LeaveReason
import ai.ciris.mobile.shared.calls.ReachMember
import ai.ciris.mobile.shared.calls.RelayChoiceStore
import ai.ciris.mobile.shared.calls.media.AudioSink
import ai.ciris.mobile.shared.calls.media.AudioSource
import ai.ciris.mobile.shared.calls.media.CallMediaDevices
import ai.ciris.mobile.shared.calls.media.CallVideoCodec
import ai.ciris.mobile.shared.calls.media.EncodedChunk
import ai.ciris.mobile.shared.calls.media.H264Download
import ai.ciris.mobile.shared.calls.media.MediaOpenFailure
import ai.ciris.mobile.shared.calls.media.ShareChoice
import ai.ciris.mobile.shared.calls.media.SharePicker
import ai.ciris.mobile.shared.calls.media.VideoEncoder
import ai.ciris.mobile.shared.calls.media.VideoFrame
import ai.ciris.mobile.shared.calls.media.VideoKind
import ai.ciris.mobile.shared.calls.media.VideoSource
import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.localization.LocalizationResourceLoader
import ai.ciris.mobile.shared.platform.CallKind
import ai.ciris.mobile.shared.platform.CallMediaPlatform
import ai.ciris.mobile.shared.platform.MediaAccess
import ai.ciris.mobile.shared.platform.MediaSource
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.screenHostsComposer
import ai.ciris.mobile.shared.tag
import ai.ciris.mobile.shared.ui.nav.LocalInsideShell
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.ImageComposeScene
import ai.ciris.mobile.shared.ui.primitives.PageThread
import ai.ciris.mobile.shared.ui.primitives.contrast
import ai.ciris.mobile.shared.ui.shell.DestinationsShell
import ai.ciris.mobile.shared.ui.shell.LocalImeInsets
import ai.ciris.mobile.shared.ui.theme.Ground
import ai.ciris.mobile.shared.ui.theme.LayoutBand
import ai.ciris.mobile.shared.ui.theme.LocalLayoutBand
import ai.ciris.mobile.shared.viewmodels.CallViewModel
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.currentComposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.jetbrains.skia.Image
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The people of the drawn calls: made up, each named by the fed-ID the node sends beside their room key. */
internal val CALL_NAMES: Map<String, String> = linkedMapOf(
    "sam" to "Sam Rivera", "ada" to "Ada Lin", "bo" to "Bo Nakamura", "cleo" to "Cleo Adebayo", "dana" to "Dana Novak",
    "eli" to "Eli Fischer", "fay" to "Fay Okafor", "gus" to "Gus Moreau", "hana" to "Hana Sato", "ivo" to "Ivo Petrov",
    "june" to "June Park", "kofi" to "Kofi Mensah",
)

/** A node as a call sees it (CSD-134 §3): it answers what the test says, and keeps what it was asked. */
internal class PretendNode : CallTransport {
    data class Join(val video: Boolean, val alert: CallAlert?)

    class Socket : CallSocket {
        val inbox = Channel<CallSocketMessage>(Channel.UNLIMITED)
        var sent = 0
        override val incoming: Flow<CallSocketMessage> = inbox.receiveAsFlow()
        override fun send(bytes: ByteArray) { sent++ }
        override fun close() { inbox.close() }
    }

    val joins = mutableListOf<Join>()
    /** A join's answer, or what it throws. */
    var onJoin: suspend () -> CallJoinAnswer = { answer() }
    val leaves = mutableListOf<LeaveReason>()
    var onLeave: suspend () -> Unit = {}
    var reads = 0
    var onReach: suspend () -> List<ReachMember>? = { null }
    var shares = 0
    var onShare: suspend () -> CallShareAnswer = { CallShareAnswer("ab".repeat(32), 244) }
    var stops = 0
    var onStop: suspend () -> Unit = {}
    val sockets = mutableListOf<Socket>()

    override suspend fun join(room: String, video: Boolean) = join(room, video, null, null)
    override suspend fun join(room: String, video: Boolean, relay: Boolean?, alert: CallAlert?): CallJoinAnswer {
        joins += Join(video, alert)
        return onJoin()
    }
    override suspend fun reach(room: String): List<ReachMember>? { reads++; return onReach() }
    override suspend fun leave(room: String) = leave(room, LeaveReason.LEFT)
    override suspend fun leave(room: String, reason: LeaveReason) { leaves += reason; onLeave() }
    override suspend fun openFrames(room: String): CallSocket = Socket().also { sockets += it }
    override suspend fun startShare(room: String): CallShareAnswer { shares++; return onShare() }
    override suspend fun openShareFrames(room: String): CallSocket = Socket()
    override suspend fun stopShare(room: String) { stops++; onStop() }

    companion object {
        private fun person(who: String) = """{"room_key":"$who","person":"$who-fed","nodes":["$who-node"],"connected":true}"""

        /** The join's answer, with [others] in the call already. */
        fun answer(vararg others: String, video: Boolean = true): CallJoinAnswer = CallJoinAnswer.parse(
            kotlinx.serialization.json.Json.parseToJsonElement(
                """{"call_id":"c","stream_id":"5e1f","epoch":1,"frame_budget_bytes":244,
                "attendees":[${others.joinToString(",") { "\"$it\"" }}],"video_allowed":$video,"video_max_people":2,
                "in_call":{"me":{"node":"me-node","room_key":"me"},"people":[${others.joinToString(",", transform = ::person)}]}}""",
            ) as kotlinx.serialization.json.JsonObject,
        )

        const val READY = """{"type":"ready","frame_budget_bytes":244,"fragmenting":true}"""
        fun joined(who: String) = """{"type":"attendee_joined","member":"$who","node":"$who-node","person":"$who-fed","stream_id":"$who-1"}"""
        fun left(who: String, how: String = "left") = """{"type":"attendee_left","member":"$who","node":"$who-node","person":"$who-fed","stream_id":"$who-1","left":"$how"}"""
        fun ringing(vararg who: Pair<String, String>) =
            """{"type":"ringing","members":[${who.joinToString(",") { (m, s) -> """{"member":"$m","person":"$m-fed","state":"$s"}""" }}]}"""
        fun declined(who: String) = """{"type":"declined","member":"$who","node":"$who-node","person":"$who-fed","reason":"declined"}"""
        fun shares(who: String, stream: String) = """{"type":"share_started","member":"$who","node":"$who-node","person":"$who-fed","stream_id":"$stream"}"""
        fun stopsSharing(who: String, stream: String) = """{"type":"share_stopped","member":"$who","node":"$who-node","stream_id":"$stream","left":"left"}"""
        fun noVideo(max: Int, cause: String? = null, id: String? = "call.video_two_people_only") =
            """{"type":"video_allowed","allowed":false,"people":${max + 1},"max_people":$max${id?.let { ""","reason_id":"$it"""" }.orEmpty()}${cause?.let { ""","cause":"$it"""" }.orEmpty()}}"""
        const val VIDEO_AGAIN = """{"type":"video_allowed","allowed":true,"people":3,"max_people":4}"""
        fun legDown(who: String) = """{"type":"leg_down","node":"$who-node","member":"$who","cause":"link_closed"}"""
        fun legUp(who: String) = """{"type":"leg_up","node":"$who-node","member":"$who","path":"direct"}"""
        fun ended(how: String, reason: String) = """{"type":"call_ended","ended":"$how","reason_id":"$reason"}"""
    }
}

/** This device: a microphone the test speaks into, a loudspeaker nobody hears, and a camera where one is wanted. */
internal class PretendDevices : CallMediaDevices {
    var hasMicrophone = true
    var hasCamera = true
    /** The microphone is there and does not start. */
    var microphoneBroken = false
    var why: MediaOpenFailure? = null
    var askedMicrophone = 0
    var askedCamera = 0
    var hears: ((ShortArray) -> Unit)? = null
    /** Loudspeakers handed out and not let go: on an iPhone each holds the audio session. */
    val speakersHeld = java.util.concurrent.atomic.AtomicInteger()
    var sees: ((VideoFrame) -> Unit)? = null

    override val cameraFailure get() = why
    override suspend fun microphone(): AudioSource? {
        askedMicrophone++
        if (!hasMicrophone) return null
        return object : AudioSource {
            override fun start(onFrame: (ShortArray) -> Unit) {
                if (microphoneBroken) throw IllegalStateException("busy")
                hears = onFrame
            }
            override fun stop() { hears = null }
        }
    }
    override fun speaker(): AudioSink? = object : AudioSink {
        private val held = java.util.concurrent.atomic.AtomicBoolean(true).also { speakersHeld.incrementAndGet() }
        override fun play(publisher: String, pcm: ShortArray) = Unit
        override fun remove(publisher: String) = Unit
        override fun stop() { if (held.getAndSet(false)) speakersHeld.decrementAndGet() }
    }
    override suspend fun camera(): VideoSource? {
        askedCamera++
        return if (hasCamera) PretendPicture(VideoKind.CAMERA) { sees = it } else null
    }
}

internal class PretendPicture(override val kind: VideoKind, private val given: (((VideoFrame) -> Unit)?) -> Unit = {}) : VideoSource {
    override fun start(onFrame: (VideoFrame) -> Unit) = given(onFrame)
    override fun stop() = given(null)
}

/** What a screen shares: the desktop's own list, or a system's picker (no choices), or nothing. */
internal class PretendPicker(private val list: List<ShareChoice>, override val unavailable: String? = null) : SharePicker {
    val picked = mutableListOf<String?>()
    /** The system's question stays open until the test answers it, through [question]. */
    var waits = false
    var question: ((VideoSource?) -> Unit)? = null
    override fun choices() = list
    override fun pick(choice: ShareChoice?, onSource: (VideoSource?) -> Unit) {
        picked += choice?.id
        if (waits) question = onSource else onSource(PretendPicture(choice?.kind ?: VideoKind.SCREEN))
    }
}

/** The person's switch for H.264, as the download stands. */
internal class PretendH264(first: H264Download.State = H264Download.State.OFF) : H264Download {
    override val state = MutableStateFlow(first)
    override val licence = "The licence, word for word."
    var on = 0
    override fun turnOn() { on++; state.value = H264Download.State.DOWNLOADING }
    override fun turnOff() { state.value = H264Download.State.OFF }
}

/** What the system says of the microphone and the camera when it is asked. */
internal class PretendAccess(
    var microphone: MediaAccess = MediaAccess.Granted, var camera: MediaAccess = MediaAccess.Granted,
    /** What asking changes [microphone] and [camera] to; null leaves the system's question open. */
    var said: ((MediaSource) -> Boolean)? = { true },
) : CallMediaPlatform {
    val asked = mutableListOf<MediaSource>()
    override fun access(source: MediaSource) = if (source == MediaSource.MICROPHONE) microphone else camera
    override fun requestAccess(source: MediaSource, onResult: (granted: Boolean) -> Unit) {
        asked += source
        val yes = said?.invoke(source) ?: return
        if (yes) { if (source == MediaSource.MICROPHONE) microphone = MediaAccess.Granted else camera = MediaAccess.Granted }
        onResult(yes)
    }
}

/** What a screen reader finds on a drawn page. [applier] is the composition's own (`currentComposer.applier.current`): there is no public way to it. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
internal fun drawnNodes(applier: Any): Sequence<SemanticsNode> {
    fun Any.ask(name: String): Any = assertNotNull(javaClass.methods.first { it.name.startsWith(name) && it.parameterCount == 0 }.apply { isAccessible = true }.invoke(this), name)
    return (applier.ask("getOwner").ask("getRootForTest") as RootForTest).semanticsOwner.unmergedRootSemanticsNode.andUnder()
}
internal fun SemanticsNode.andUnder(): Sequence<SemanticsNode> = sequence { yield(this@andUnder); children.forEach { yieldAll(it.andUnder()) } }

/** The words of the call's own parts, and not of the shell round it or of the room's chat in it. */
internal fun Sequence<SemanticsNode>.ofTheCall(): Sequence<SemanticsNode> = firstOrNull()?.inTheCall(false).orEmpty()
private fun SemanticsNode.inTheCall(within: Boolean): Sequence<SemanticsNode> = sequence {
    val tag = config.getOrNull(SemanticsProperties.TestTag).orEmpty()
    val inside = tag != "card_call_chat" && (within || tag in CALL_PARTS)
    if (inside && config.getOrNull(SemanticsProperties.Text)?.any { it.text.isNotBlank() } == true) yield(this@inTheCall)
    children.forEach { yieldAll(it.inTheCall(inside)) }
}
private val CALL_PARTS = setOf(
    "call_screen", "card_call_people_sheet", "card_call_more_sheet", "card_call_share_sheet", "card_call_bar", "card_call_incoming", "txt_call_left_unconfirmed",
)

/**
 * Which of these words read less than [least] to 1 on what they stand on, measured on the drawn page: the ground is the
 * commonest colour round the letters, the ink the one furthest from it. Thin letters never reach their full colour, so
 * [least] is under the 4.5 that the colours themselves have.
 */
internal fun Sequence<SemanticsNode>.faint(image: Image, least: Double = 3.0): List<String> {
    val page = org.jetbrains.skia.Bitmap.makeFromImage(image)
    return mapNotNull { n ->
        val b = n.boundsInRoot
        val across = b.left.toInt().coerceAtLeast(0) until b.right.toInt().coerceAtMost(page.width)
        val down = b.top.toInt().coerceAtLeast(0) until b.bottom.toInt().coerceAtMost(page.height)
        // Cut away by an edge: there is nothing to read there.
        if (across.count() < 6 || down.count() < 9) return@mapNotNull null
        val seen = down.flatMap { y -> across.map { x -> page.getColor(x, y) } }.groupingBy { it }.eachCount()
        val ground = seen.maxBy { it.value }.key
        val best = seen.keys.maxOf { contrast(it, ground) }
        if (best < least) "`${n.reads().take(40)}` reads ${"%.1f".format(best)} to 1" else null
    }.toList()
}
/** The words of this one node: what is written there, else what is said of it. */
internal fun SemanticsNode.reads(): String = config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }.orEmpty()
    .ifBlank { config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ").orEmpty() }

/**
 * Words whose line was given less room than its letters need, so that they are cut along an edge. What a scroll hides was
 * given all it needs, and three dots at the end of a line are no cut.
 */
internal fun Sequence<SemanticsNode>.cut(): List<String> = mapNotNull { n ->
    val laid = mutableListOf<TextLayoutResult>()
    n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(laid)
    val l = laid.firstOrNull() ?: return@mapNotNull null
    val wide = (0 until l.lineCount).maxOf { l.getLineRight(it) - l.getLineLeft(it) }
    if (l.size.height + 1 < l.multiParagraph.height || l.size.width + 1 < wide) "`${n.reads().take(40)}` is cut: it has ${l.size.width}x${l.size.height} and needs ${wide.toInt()}x${l.multiParagraph.height.toInt()}" else null
}.toList()

/**
 * What stands half over another thing on the drawn page: a control over a control, or over words that have a tag of their
 * own. A tile lies under what stands on the picture, and an act belongs to the notice that is round it.
 */
internal fun overEachOther(): List<String> {
    val all = FirstRunKit.registered.filter { (tag, b) -> b.w > 0 && b.h > 0 && TILE_TAGS.none { tag.startsWith(it) } }
    val controls = all.filterKeys { it.startsWith("btn_call_") || it.startsWith("btn_stop_") }
    val words = all.filterKeys { it.startsWith("txt_call_") || it.startsWith("row_call_") || it.startsWith("state_call_alone") }
    // A place is told in whole dp, so an edge may be one off.
    fun FirstRunKit.Box.within(o: FirstRunKit.Box) = x >= o.x - 1 && y >= o.y - 1 && x + w <= o.x + o.w + 1 && y + h <= o.y + o.h + 1
    fun FirstRunKit.Box.meets(o: FirstRunKit.Box) = x + 1 < o.x + o.w && o.x + 1 < x + w && y + 1 < o.y + o.h && o.y + 1 < y + h
    return controls.flatMap { (a, box) ->
        (controls.filterKeys { it > a } + words).filterValues { it.meets(box) && !it.within(box) && !box.within(it) }.map { (b, other) -> "$a at $box and $b at $other stand over each other" }
    }
}
private val TILE_TAGS = listOf("btn_call_pin.", "btn_call_unpin", "row_call_tile.", "btn_call_people_rest", "txt_call_tile_reconnecting.")

/** The windows the calls are drawn in, in dp: the app's own window to begin with, a phone, a small one, and a phone on its side. */
internal enum class CallWindow(val width: Int, val height: Int, val phone: Boolean) {
    DESK(1200, 800, false), PHONE(390, 844, true), SMALL(360, 640, true), FLAT(844, 390, true), SMALLEST(320, 568, true),
}

/**
 * THE CALL'S PAGE, DRAWN AND PRESSED (CSD-134). The real shell, page, bar and held call, put together as `CIRISApp` does,
 * against [PretendNode]. One thread and one clock: [later] moves the delays, the frames and the call's own time
 * together. A press is a pointer where the thing stands, and [words] is what a person reads there.
 */
@OptIn(ExperimentalCoroutinesApi::class, ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
internal class CallPageRig(
    private val window: CallWindow = CallWindow.DESK,
    private val height: Int = window.height,
    private val title: String = "Sam Rivera",
    /** The contact whose chat the room is. */
    private val with: String? = null,
    private val roomPeople: Int? = null,
    private val alertOffered: Boolean = true,
    private val answer: CallKind? = null,
    /** Whether the app's going to the background ends the call: a phone, never a computer. */
    private val endsAway: Boolean = window.phone,
    h264: H264Download? = null,
    private val access: CallMediaPlatform = PretendAccess(),
    /** A computer lists its screens and windows; a phone's system asks by itself. */
    val picker: SharePicker = PretendPicker(
        if (window.phone) emptyList() else listOf(ShareChoice("screen_1", "Screen 1", VideoKind.SCREEN), ShareChoice("window_7", "Notes", VideoKind.WINDOW)),
    ),
    private val language: LocalizationManager = FirstRunKit.english,
    private val rtl: Boolean = false,
    private val ground: Ground = Ground.PAPER,
    font: Float = 1f,
    private val chat: (@Composable (onClose: () -> Unit) -> Unit)? = { Box(Modifier.fillMaxSize().testable("the_chat")) },
    /** What stands on the page the person is on instead of the call's. */
    private val room: @Composable () -> Unit = { Box(Modifier.fillMaxSize().testable("the_room")) },
    /** False: a node without the call routes. */
    withCall: Boolean = true,
    /** For what a call keeps on ([screenKept]). */
    private val runsOn: ai.ciris.mobile.shared.platform.Platform = ai.ciris.mobile.shared.platform.Platform.DESKTOP,
    /** What the node answers from the start. */
    prepare: PretendNode.() -> Unit = {},
) : AutoCloseable {
    private val scheduler = TestCoroutineScheduler()
    private val dispatcher = StandardTestDispatcher(scheduler)
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    val node = PretendNode().apply(prepare)
    val devices = PretendDevices()
    val calls = ActiveCalls<CallViewModel>(leavesOnBackground = endsAway)
    val vm: CallViewModel? = if (!withCall) null else CallViewModel(
        room = "r", transport = { node }, devices = devices, h264 = h264,
        newEncoder = { _, _, _, _ -> PretendEncoder() }, scope = scope,
        relayStore = object : RelayChoiceStore {
            override suspend fun load(): Boolean? = null
            override suspend fun save(on: Boolean) = Unit
        },
        network = { flowOf(null) }, clock = { scheduler.currentTime },
    )
    val call: CallViewModel get() = vm!!

    private val width = window.width
    private val route = Screen.UserChat(contactKeyId = with, communityId = "r", contactLabel = title, memberCount = roomPeople)
    /** Which page the app shows: the call's, or [away]. */
    var onCall by mutableStateOf(true)
    /** The other page: the call's room, or any other. */
    var away: Screen by mutableStateOf(route)
    /** The room's messages as the chat read them: each one's id, and whether it is this person's own. */
    var messages by mutableStateOf<List<Pair<String, Boolean>>?>(emptyList())
    var names by mutableStateOf(CALL_NAMES.mapKeys { "${it.key}-fed" })
    /** This device's contacts, as far as it has read them: what names the room. */
    var contacts by mutableStateOf(emptyList<ai.ciris.mobile.shared.models.federation.Contact>())
    private fun titleNow() = ai.ciris.mobile.shared.models.federation.callTitle(route.contactLabel, route.contactKeyId, route.communityId, contacts)
    /** How high a phone's keyboard stands over the page. */
    var keyboard by mutableStateOf(0)
    /** How often the screen is kept from turning itself off now: once, or not. */
    var screenKept = 0
    /** How often the page asked for the contacts again. */
    var unnamed = 0
    /** How often the shell's stop was pressed. */
    var stops = 0

    private var root: Any? = null
    private var t = 0L
    private var last: Image? = null
    private val scene = PageThread.run {
        ImageComposeScene(width, height, Density(1f, font), dispatcher) {
            root = currentComposer.applier.current
            FirstRunKit.Themed(ground) {
                CompositionLocalProvider(
                    LocalLocalization provides language,
                    LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                    LocalImeInsets provides WindowInsets(0, 0, 0, keyboard),
                ) { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { App() } }
            }
        }
    }

    @Composable
    private fun App() {
        val screen = if (onCall) Screen.Call(route, answer) else away
        DestinationsShell(
            screen = screen, hasAgent = false, hostsComposer = screenHostsComposer(screen),
            onBack = { onCall = false }, onDestination = { onCall = false; away = ai.ciris.mobile.shared.firstPage(it) }, onStop = { stops++ }, onOpen = {},
        ) {
            CompositionLocalProvider(LocalInsideShell provides true) {
                val top = callBarOnTop(LocalLayoutBand.current, screen)
                Column(Modifier.fillMaxSize()) {
                    if (top) Bar()
                    Box(Modifier.weight(1f).fillMaxWidth()) { if (onCall) Call() else room() }
                    if (!top) Bar()
                }
            }
        }
    }

    @Composable
    private fun Bar() {
        val held by calls.active.collectAsState()
        val state = held?.call?.state.readOr(null)
        LaunchedEffect(held, state, onCall) { calls.endedAway(onCall) }
        val left by calls.lastLeft.collectAsState()
        left?.let { CallLeftUnconfirmed(it, onClose = calls::leftSeen) }
        held?.let { if (!onCall && state != null && ActiveCalls.goesOn(state)) CallBar(titleNow(), it.call, onReturn = { onCall = true }, onLeave = { calls.leave() }) }
    }

    @Composable
    private fun Call() {
        if (vm != null) {
            LaunchedEffect(vm) { calls.hold("r", "n", title, vm) }
            DisposableEffect(vm) { onDispose { calls.screenLeft(vm) } }
        }
        CallScreen(
            roomLabel = titleNow(), answer = answer, roomPeople = roomPeople, alertOffered = alertOffered,
            onBack = { onCall = false }, onLeave = { calls.leave(); onCall = false }, call = vm,
            nameOf = { names[it] }, onUnnamed = { unnamed++ }, messages = messages, chat = chat,
            media = access, endsAway = endsAway, picker = { picker },
            runsOn = runsOn, screenOn = { DisposableEffect(Unit) { screenKept++; onDispose { screenKept-- } } },
        )
    }

    init { frames(8) }

    fun frames(n: Int = 6): Image = PageThread.run {
        repeat(n) {
            goOn(16)
            val next = scene.render(t)
            last?.close(); last = next
            t += 16_000_000L
        }
        last!!
    }
    private fun goOn(ms: Long) { scheduler.advanceTimeBy(ms); scheduler.runCurrent() }

    /** [ms] go by, for the call and for what is on screen. */
    fun later(ms: Long): Image { PageThread.run { goOn(ms) }; return frames() }

    /** The node says this on the call's socket. */
    fun say(vararg json: String) {
        json.forEach { node.sockets.last().inbox.trySend(CallSocketMessage.Text(it)) }
        frames()
    }

    /** Speech into this device's microphone, for [ms]. */
    fun speak(ms: Long) = hum(ms, 9000.0)
    fun silence(ms: Long) = hum(ms, 0.0)
    private fun hum(ms: Long, loud: Double) {
        var at = 0
        PageThread.run {
            repeat((ms / 20).toInt()) {
                // Speech and not one steady tone: it swells and fades.
                devices.hears?.invoke(ShortArray(960) { val s = at++ / 48_000.0; (loud * (0.6 + 0.4 * sin(2 * PI * 4 * s)) * sin(2 * PI * 220 * s)).toInt().toShort() })
                goOn(20)
            }
        }
        frames()
    }

    // ── what is on screen ──

    val tags: Set<String> get() = FirstRunKit.registered.keys.toSet()
    fun has(tag: String) = tag in FirstRunKit.registered
    /** The tag's own value, as a runner reads it. */
    fun value(tag: String): String? = FirstRunKit.registered[tag]?.text
    /** Those of [tags] that begin with one of [starts]. */
    fun these(vararg starts: String): Set<String> = tags.filter { t -> starts.any { t.startsWith(it) } }.toSortedSet()

    fun all(): Sequence<SemanticsNode> = drawnNodes(assertNotNull(root, "the page was drawn"))
    private fun SemanticsNode.tag() = config.getOrNull(SemanticsProperties.TestTag)

    private fun node(tag: String) = assertNotNull(all().firstOrNull { it.tag() == tag }, "$tag is not drawn; there is $tags")

    /** Every word in the thing tagged [tag], in the order they are drawn. */
    fun words(tag: String): String = node(tag).andUnder().map { it.reads() }.filter { it.isNotBlank() }.joinToString(" ")
    /** The words that are drawn in it, without what is only said of it. */
    fun written(tag: String): String = node(tag).andUnder().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.joinToString(" ") { it.text }
    /** Every word on the page. */
    fun page(): String = said().joinToString(" | ")
    fun said(): List<String> = all().map { it.reads() }.filter { it.isNotBlank() }.toList()
    /** Where the thing tagged [tag] stands, as much of it as is in sight. */
    fun box(tag: String): FirstRunKit.Box = assertNotNull(FirstRunKit.registered[tag], "$tag is not drawn; there is $tags")
    /** The page ends where the navigation begins, if that is at the bottom. */
    fun foot(): Int = FirstRunKit.registered[ShellDestination.CHATS.tag]?.y?.takeIf { window.width < LayoutBand.RAIL_AT.value } ?: height
    /** What a screen reader adds to it: on, off, picked, and who speaks. */
    fun state(tag: String): String? = node(tag).config.getOrNull(SemanticsProperties.StateDescription)
    fun picked(tag: String): Boolean? = node(tag).config.getOrNull(SemanticsProperties.Selected)
    /** What is read out without being asked for. */
    fun readOut(): List<String> = all().filter { it.config.getOrNull(SemanticsProperties.LiveRegion) != null }.map { it.reads() }.toList()

    /** The one line under the name, its tag and its words; never two of them. */
    fun line(): Pair<String, String> {
        val there = these(
            "txt_call_waiting", "txt_call_not_reached", "txt_call_connecting", "txt_call_tile_reconnecting.", "row_call_rung.",
            "state_call_alone", "txt_call_no_answer", "txt_call_clock",
        )
        assertEquals(1, there.size, "one line under the name, and never two: $there")
        return there.single() to words(there.single())
    }

    // ── what a hand does ──

    private fun middle(tag: String): Offset {
        fun edge() = if (tag.startsWith("destination_")) height else foot()
        // As a person does it: what is under that edge is scrolled to first, with the wheel over its own part of the page.
        var turns = 0
        while (box(tag).let { it.y + it.h > edge() } && turns++ < 40) {
            mouse(PointerEventType.Scroll, Offset(box(tag).let { it.x + it.w / 2f }, edge() * 0.7f), Offset(0f, 2f)); frames(2)
        }
        val b = box(tag)
        assertTrue(b.w > 0 && b.h > 0 && b.x + b.w / 2 in 0 until width && b.y + b.h / 2 in 0 until height, "$tag at $b is not where a hand can reach it")
        return Offset(b.x + b.w / 2f, b.y + b.h / 2f)
    }

    private fun mouse(does: PointerEventType, at: Offset, by: Offset = Offset.Zero) { PageThread.run { scene.sendPointerEvent(does, at, scrollDelta = by) } }

    fun press(tag: String) = press(middle(tag))
    fun press(at: Offset) {
        mouse(PointerEventType.Move, at)
        mouse(PointerEventType.Press, at)
        frames(1)
        mouse(PointerEventType.Release, at)
        frames()
    }
    /** Twice in one breath: before the page was drawn again. */
    fun pressTwice(tag: String) {
        val at = middle(tag)
        PageThread.run { repeat(2) { mouse(PointerEventType.Press, at); mouse(PointerEventType.Release, at) } }
        frames()
    }
    fun key(key: Key) {
        PageThread.run { scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown)); scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp)) }
        frames()
    }
    fun wheel(tag: String, by: Float) { mouse(PointerEventType.Scroll, middle(tag), Offset(0f, by)); frames() }

    // ── a call that goes on ──

    /** In a call with [others], the node ready. */
    fun talk(vararg others: String, video: Boolean = false, carriesVideo: Boolean = true): CallPageRig {
        node.onJoin = { PretendNode.answer(*others, video = carriesVideo) }
        press(if (video) "btn_call_video" else "btn_call_voice")
        say(PretendNode.READY)
        return this
    }

    override fun close() {
        vm?.close()
        frames(2)
        PageThread.run { last?.close(); last = null; scene.close(); scope.cancel() }
        FirstRunKit.registered.clear()
    }

    private class PretendEncoder : VideoEncoder {
        override val codecId = CallVideoCodec.AV1_SVC
        override val codecName = "av1"
        override fun encode(frame: VideoFrame, forceKeyframe: Boolean, onChunk: (EncodedChunk) -> Unit) = onChunk(EncodedChunk(Layer.BASE, byteArrayOf(1, 2, 3), forceKeyframe))
        override fun close() = Unit
    }

    companion object {
        /** The app's words in [code], loaded as the app loads them and kept nowhere. */
        fun language(code: String): LocalizationManager = LocalizationManager(CoroutineScope(Dispatchers.Default), SecureStorage(), LocalizationResourceLoader()).also {
            runBlocking { it.initialize(); it.preloadLanguages(listOf(code)) }
            it.setTemporaryLanguage(code)
        }
        /** The app's own English for [key]. */
        fun en(key: String, vararg params: Pair<String, String>): String = FirstRunKit.english.getString(key, params.toMap())
    }
}
