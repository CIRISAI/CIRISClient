package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ChatApi
import ai.ciris.mobile.shared.calls.ActiveCalls
import ai.ciris.mobile.shared.calls.CallJoinAnswer
import ai.ciris.mobile.shared.calls.CallRefusal
import ai.ciris.mobile.shared.calls.CallSocketMessage
import ai.ciris.mobile.shared.calls.CallState
import ai.ciris.mobile.shared.calls.DeclineAnswer
import ai.ciris.mobile.shared.calls.DeclineReason
import ai.ciris.mobile.shared.calls.IncomingRing
import ai.ciris.mobile.shared.calls.LeaveReason
import ai.ciris.mobile.shared.calls.RelayChoiceStore
import ai.ciris.mobile.shared.calls.RingEndReason
import ai.ciris.mobile.shared.calls.RingEvent
import ai.ciris.mobile.shared.calls.RingTransport
import ai.ciris.mobile.shared.calls.RingWatcher
import ai.ciris.mobile.shared.calls.media.AudioSink
import ai.ciris.mobile.shared.calls.media.AudioSource
import ai.ciris.mobile.shared.calls.media.CallMediaDevices
import ai.ciris.mobile.shared.calls.media.ShareChoice
import ai.ciris.mobile.shared.calls.media.SharePicker
import ai.ciris.mobile.shared.calls.media.VideoFrame
import ai.ciris.mobile.shared.calls.media.VideoKind
import ai.ciris.mobile.shared.calls.media.VideoSource
import ai.ciris.mobile.shared.models.chat.CegChatMessage
import ai.ciris.mobile.shared.models.chat.ChatCommunity
import ai.ciris.mobile.shared.models.chat.ChatTranscript
import ai.ciris.mobile.shared.models.chat.SendChatMessageResult
import ai.ciris.mobile.shared.platform.CallKind
import ai.ciris.mobile.shared.platform.MediaAccess
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.PageThread
import ai.ciris.mobile.shared.viewmodels.CallViewModel
import ai.ciris.mobile.shared.viewmodels.UserChatViewModel
import ai.ciris.mobile.shared.viewmodels.foundBy
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/** A second reader's probes: each says what should hold, so a fault shows as a failing test. */
@OptIn(ExperimentalCoroutinesApi::class)
class ZzCallUseProbeTest {
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun arm() { Dispatchers.setMain(UnconfinedTestDispatcher()); FirstRunKit.arm() }
    @AfterTest fun disarm() { FirstRunKit.disarm(); stopViewModels(made); Dispatchers.resetMain() }

    private fun on(rig: CallPageRig, run: CallPageRig.() -> Unit) = rig.use { it.run() }
    private val noRelay = object : RelayChoiceStore { override suspend fun load(): Boolean? = null; override suspend fun save(on: Boolean) = Unit }

    /** A share source that says whether it was let go, handed over at once as a browser's is: capturing already. */
    private class Counted(private val listed: Boolean = true) : SharePicker {
        class Given : VideoSource {
            var started = 0; var stopped = 0
            override val kind = VideoKind.SCREEN
            override fun start(onFrame: (VideoFrame) -> Unit) { started++ }
            override fun stop() { stopped++ }
        }
        val given = mutableListOf<Given>()
        override val unavailable: String? = null
        override fun choices() = if (listed) listOf(ShareChoice("screen_1", "Screen 1", VideoKind.SCREEN)) else emptyList()
        override fun pick(choice: ShareChoice?, onSource: (VideoSource?) -> Unit) = onSource(Given().also { given += it })
    }

    private fun CallPageRig.picture() = PageThread.run {
        devices.sees?.invoke(VideoFrame(640, 480, ByteArray(640 * 480), ByteArray(640 * 480 / 4), ByteArray(640 * 480 / 4), System.nanoTime() / 1000))
    }

    // ── 1: Leave while the microphone is being opened, on real threads as in the app ──
    private class SlowMic(private val opens: Long) : CallMediaDevices {
        @Volatile var open = false
        @Volatile var opening = false
        override suspend fun microphone(): AudioSource = object : AudioSource {
            override fun start(onFrame: (ShortArray) -> Unit) { opening = true; Thread.sleep(opens); open = true }
            override fun stop() { open = false }
        }
        override fun speaker(): AudioSink = object : AudioSink {
            override fun play(publisher: String, pcm: ShortArray) = Unit
            override fun remove(publisher: String) = Unit
            override fun stop() = Unit
        }
        override suspend fun camera(): VideoSource? = null
    }

    private fun leftAfter(leaveAt: Long): Pair<Boolean, String> = runBlocking {
        val node = PretendNode().apply { onJoin = { PretendNode.answer("sam") } }
        val devices = SlowMic(400)
        val calls = ActiveCalls<CallViewModel>(leavesOnBackground = false)
        val vm = CallViewModel(room = "r", transport = { node }, devices = devices, h264 = null, newEncoder = { _, _, _, _ -> null },
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default), relayStore = noRelay, network = { flowOf(null) })
        calls.hold("r", "n", "Sam", vm)
        vm.join(video = false)
        while (node.sockets.isEmpty()) delay(5)
        node.sockets.last().inbox.trySend(CallSocketMessage.Text(PretendNode.READY))
        while (!devices.opening) delay(2)
        delay(leaveAt)
        calls.leave()
        delay(1_800)
        devices.open to "state=${vm.state.value} leaves=${node.leaves}"
    }

    @Test fun p01_theMicrophoneIsClosedAfterALeaveWhileItOpened() {
        // Left once it was open: closed. That is the way the call lets it go.
        leftAfter(700).let { (open, how) -> assertEquals(false, open, "SANITY: left with it open: $how") }
        leftAfter(100).let { (open, how) -> assertEquals(false, open, "the microphone is still open 1.8 s after Leave: $how") }
    }

    // ── 2: Mute pressed while the microphone is being opened ──
    @Test fun p02_mutePressedWhileTheMicrophoneOpensMutes() {
        on(CallPageRig()) {
            talk("sam"); val before = node.sockets.last().sent; speak(200)
            assertTrue(node.sockets.last().sent > before, "SANITY: speech goes out")
            press("btn_call_mute"); val muted = node.sockets.last().sent; speak(200)
            assertEquals(muted, node.sockets.last().sent, "SANITY: muted, nothing goes out")
        }
        on(CallPageRig()) {
            devices.onStart = { call.setMuted(true) }
            talk("sam")
            assertEquals(CallPageRig.en("mobile.call_unmute"), words("btn_call_mute"), "SANITY: the page says muted")
            val before = node.sockets.last().sent
            speak(200)
            assertEquals(before, node.sockets.last().sent, "the page says muted and sound went out")
        }
    }

    // ── 3: what was picked to share is let go when the share is refused, unanswered or cannot be encoded ──
    @Test fun p03_whatWasPickedIsLetGoWhenTheShareIsRefused() {
        val said = mutableListOf<String>()
        val good = Counted()
        on(CallPageRig(picker = good)) {
            talk("sam", video = true); press("btn_call_share"); press("btn_call_share_pick_screen_1")
            assertEquals(1, good.given.single().started, "SANITY: it is shared"); press("btn_call_share_stop")
            assertTrue(good.given.single().stopped >= 1, "SANITY: a stop lets it go")
        }
        for ((name, how) in listOf<Pair<String, Exception>>(
            "refused" to CallRefusal("call.share_unavailable"), "already live" to CallRefusal("call.share_already_live"), "no answer" to java.io.IOException("HTTP 504"),
        )) {
            val picker = Counted()
            on(CallPageRig(picker = picker) { onShare = { throw how } }) {
                talk("sam", video = true); press("btn_call_share"); press("btn_call_share_pick_screen_1"); later(500)
                if (picker.given.single().stopped == 0) said += "$name: never let go (while in the call; page says ${these("txt_call_shar")})"
                press("btn_call_leave"); later(2_000)
                if (picker.given.single().stopped == 0) said += "$name: never let go after the call either"
            }
        }
        assertTrue(said.isEmpty(), said.joinToString("\n"))
    }

    // ── 4: Answer pressed while a call's page is open ──
    @Test fun p04a_answerOnThePageOfAnEndedCallOfTheRoomJoins() = on(CallPageRig()) {
        talk("sam")
        say(PretendNode.ended("lost", "call.end.start_a_new_call"))
        assertTrue(has("btn_call_rejoin"), "SANITY: the page after the call")
        // The banner's Answer: the same room, the kind of the ring.
        answer = CallKind.VOICE; frames(); later(3_000)
        assertEquals(2, node.joins.size, "Answer joined nothing; the page has ${tags.filter { it.startsWith("btn_call") || it.startsWith("state_call") }}")
    }

    @Test fun p04a2_answerOnThePageOfACallThatDidNotStartJoins() = on(CallPageRig { onJoin = { throw java.io.IOException("x") } }) {
        press("btn_call_voice")
        assertTrue(has("txt_call_not_started"), "SANITY")
        node.onJoin = { PretendNode.answer("sam") }
        answer = CallKind.VOICE; frames(); later(3_000)
        assertEquals(2, node.joins.size, "Answer joined nothing; the page has ${tags.filter { it.startsWith("btn_call") || it.startsWith("state_call") || it.startsWith("txt_call") }}")
    }

    @Test fun p04b_answeringARingOfAnotherRoomFromTheCallOneAnsweredJoinsIt() {
        // Begun by hand: the ring's answer joins the other room.
        on(CallPageRig { onJoin = { PretendNode.answer("sam") } }) {
            talk("sam")
            val there = PretendNode().apply { onJoin = { PretendNode.answer("ada") } }
            val other = another(there)
            calls.leave(); second = other; answer = CallKind.VOICE; frames(); later(1_000)
            assertEquals(1, there.joins.size, "SANITY: from a call begun by hand it joins")
        }
        // Answered itself, the same kind.
        on(CallPageRig(answer = CallKind.VOICE) { onJoin = { PretendNode.answer("sam") } }) {
            say(PretendNode.READY)
            assertEquals(1, node.joins.size, "SANITY: the first ring was answered")
            val there = PretendNode().apply { onJoin = { PretendNode.answer("ada") } }
            val other = another(there)
            calls.leave(); second = other; answer = CallKind.VOICE; frames(); later(1_000)
            assertEquals(1, there.joins.size, "the second ring was answered and nothing was joined; the page has ${tags.filter { it.startsWith("btn_call") || it.startsWith("state_call") }}")
        }
    }

    // ── 5: the page is not drawn anew each frame while nothing happens ──
    @Test fun p05_thePageRestsWhileNothingHappens() {
        val said = mutableListOf<String>()
        for (window in listOf(CallWindow.DESK, CallWindow.PHONE)) {
            var chat = 0; var room = 0
            on(CallPageRig(window, chat = { SideEffect { chat++ }; Box(Modifier.fillMaxSize().testable("the_chat")) }, room = { SideEffect { room++ }; Box(Modifier.fillMaxSize().testable("the_room")) })) {
                talk("sam"); press("btn_call_chat"); frames(20)
                val c = chat; frames(60); val inCall = chat - c
                // The same call, as the bar over another page: there the shell has its own bars.
                press("btn_call_back_in_call"); frames(20)
                val r = room; frames(60); val elsewhere = room - r
                println("PROBE p05 $window: in 60 frames the chat beside the call was composed $inCall times, the page under the bar $elsewhere times")
                assertTrue(has("card_call_bar") && elsewhere <= 6, "SANITY: another page rests: $elsewhere in 60 frames")
                if (inCall > 10) said += "$window: in 60 frames (one second) in which nothing happened the chat beside the call was composed $inCall times; another page of the app with the same call: $elsewhere"
            }
        }
        assertTrue(said.isEmpty(), said.joinToString("\n"))
    }

    // ── 6: Rejoin pressed in a video call: the camera sends in the new one ──
    @Test fun p06_theCameraSendsAfterARejoin() = on(CallPageRig()) {
        talk("sam", video = true); later(300)
        val first = node.sockets.last(); val a = first.sent
        picture(); later(100)
        assertTrue(first.sent > a, "SANITY: a picture goes out")
        say("""{"type":"stranded"}""")
        press("btn_call_rejoin_stranded"); say(PretendNode.READY); later(1_000)
        val now = node.sockets.last()
        assertTrue(now !== first && !call.cameraOff.value && has("btn_call_camera"), "SANITY: in the new call, and the page says the camera is on")
        val b = now.sent
        repeat(5) { picture(); later(100) }
        assertTrue(now.sent > b, "the camera is open (${devices.sees != null}), asked for ${devices.askedCamera} times, the page says it is on (${words("btn_call_camera")}), and no picture goes out")
    }

    // ── 7: where the shell's notice stands while the stage is up ──
    @Test fun p07_theNoticeKeepsItsPlaceUnderTheTopOfThePage() = on(CallPageRig(CallWindow.PHONE, notice = { Box(Modifier.fillMaxWidth().height(40.dp).testable("the_notice")) })) {
        val before = box("the_notice").y
        assertTrue(before > 40, "SANITY: under the top bar: $before")
        talk("sam")
        println("PROBE p07 before=$before in the call=${box("the_notice")} stage=${box("call_ready")}")
        assertTrue(box("the_notice").y > 0, "the notice stands at the very top edge of the page, where a phone's status bar is: ${box("the_notice")}; the stage begins at ${box("call_ready")}")
    }

    // ── 8: the app put away while the call is on its way ──
    @Test fun p08_theAppPutAwayOnTheWayInEndsTheCall() {
        val gate = CompletableDeferred<Unit>()
        on(CallPageRig(CallWindow.PHONE) { onJoin = { gate.await(); PretendNode.answer("sam") } }) {
            assertTrue(has("txt_call_ends_away"), "SANITY: the page promises it")
            press("btn_call_voice")
            assertEquals("loading", value("state_call_join"), "SANITY")
            calls.inSight(false); frames()
            gate.complete(Unit); later(500)
            if (node.sockets.isNotEmpty() && !node.sockets.last().inbox.isClosedForSend) say(PretendNode.READY)
            later(1_000)
            val open = devices.hears != null
            if (open) speak(200)
            assertEquals(listOf(LeaveReason.BACKGROUNDED), node.leaves, "away from the screen: state=${value("state_call_join")}, microphone open=$open, sent=${node.sockets.lastOrNull()?.sent}")
        }
    }

    // ── 11: a later call of a room whose ring was answered or declined, known from the list only ──
    private class Rings : RingTransport {
        var now = emptyList<IncomingRing>()
        override suspend fun stream(onEvent: suspend (RingEvent) -> Unit) = Unit
        override suspend fun ringingNow() = now
        override suspend fun decline(room: String, reason: DeclineReason): DeclineAnswer = DeclineAnswer.Declined(true)
    }
    private fun ring(call: String) = IncomingRing("room", call, "n", "p", false, null)

    @Test fun p11_aLaterCallOfTheRoomIsHeldFromTheList() = runBlocking {
        val said = mutableListOf<String>()
        for (how in listOf("declined", "answered")) {
            val w = RingWatcher(Rings(), CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
            w.apply(RingEvent.Ringing(ring("c1")))
            if (how == "declined") w.decline("room", DeclineReason.DECLINED) else w.answered("room")
            w.apply(RingEvent.Now(listOf(ring("c1"))))
            assertTrue(w.ringing.value.isEmpty(), "SANITY: the same call's ring stays away")
            w.apply(RingEvent.Ended("room", "c1", RingEndReason.of(how)))
            // The stream dropped; another call of the room rings when it is back. Its opening frame lists it.
            w.apply(RingEvent.Now(listOf(ring("c2"))))
            if (w.ringing.value.map { it.callId } != listOf("c2")) said += "$how: the later call c2 is not shown: ${w.ringing.value}"
            w.stop()
        }
        assertTrue(said.isEmpty(), said.joinToString("\n"))
    }

    // ── 12: what is past does not stay over the picture, and does not hide what is new ──
    @Test fun p12_thatSomebodyLeftIsSaidAndGoes() = on(CallPageRig(title = "Garden club", roomPeople = 6)) {
        talk("sam", "ada", "bo")
        say(PretendNode.left("ada"))
        assertTrue(has("row_call_departed.ada"), "SANITY")
        later(600_000)
        val still = has("row_call_departed.ada")
        say(PretendNode.left("sam"))
        assertTrue(!still && has("row_call_departed.sam"), "ten minutes on, that Ada left still stands over the picture=$still; then Sam leaves: said on the stage=${has("row_call_departed.sam")}; on it is ${these("row_call_departed.")}, and more=${value("btn_call_more_notices")}")
    }

    // ── 13: after an answered ring whose microphone was refused ──
    @Test fun p13_whatTheRowSaysAfterARefusedMicrophoneIsWhatIsSent() {
        val access = PretendAccess(MediaAccess.Denied)
        on(CallPageRig(answer = CallKind.VOICE, access = access)) {
            assertTrue(has("btn_call_try_again"), "SANITY: the microphone was refused")
            press("btn_call_try_again")
            access.microphone = MediaAccess.Granted
            if (!has("btn_call_alerts")) return@on
            press("btn_call_alerts"); press("btn_call_alert_notify")
            val says = value("opt_call_alert")
            press("btn_call_voice")
            assertEquals("notify", says, "SANITY")
            assertEquals("notify", node.joins.single().alert?.wire, "the page says `$says` and sends ${node.joins.single().alert}")
        }
    }

    // ── 10: a phone on its side, the chat beside the call, the keyboard open ──
    private object OneRoom : ChatApi {
        private fun said(id: String, who: String?, body: String) = CegChatMessage(
            attestationId = id, author = who ?: "me", authorName = who?.let { CALL_NAMES[it] }, body = body, communityId = "r", mine = who == null, assertedAt = "2026-12-24T16:0${id.last()}:00Z",
        )
        override suspend fun find(nodeUrl: String, contactKeyId: String) = foundBy { open(nodeUrl, contactKeyId) }
        override suspend fun open(nodeUrl: String, contactKeyId: String) = ChatCommunity(communityId = "r", memberKeyIds = listOf("me", "sam"))
        override suspend fun transcript(nodeUrl: String, communityId: String) = ChatTranscript(
            communityId = "r", total = 3, ready = true,
            messages = listOf(said("m1", "sam", "Shall we go through the list?"), said("m2", null, "Yes, I have it open here."), said("m3", "sam", "The second line is the one I meant: the seeds have to be ordered before March.")),
        )
        override suspend fun send(nodeUrl: String, communityId: String, body: String) = SendChatMessageResult(attestationId = "x", communityId = communityId)
    }
    private val chat: @Composable (onClose: () -> Unit) -> Unit = {
        val vm = remember { UserChatViewModel(CIRISApiClient("http://127.0.0.1:1"), { "http://127.0.0.1:1" }, OneRoom).also { made += it } }
        ChatScreen(viewModel = vm, contactKeyId = null, communityId = "r", contactLabel = "Sam Rivera", memberCount = 2)
    }

    @Test fun p10_whatIsReadWithTheKeyboardOpenOnAPhoneOnItsSide() {
        val table = mutableListOf<String>(); val none = mutableListOf<Int>()
        for (high in listOf(0, 160, 190, 209, 230)) on(CallPageRig(CallWindow.FLAT, chat = chat, room = { chat({}) })) {
            talk("sam"); press("btn_call_chat"); later(500)
            keyboard = high; later(800); frames(20)
            val panel = box("card_call_chat")
            val bodies = all().filter { it.reads().let { t -> "second line" in t || "open here" in t || "go through" in t } }
                .map { n -> val b = n.boundsInRoot; "${n.reads().take(12)}: ${b.height.toInt()} of ${n.size.height}" }.toList()
            val field = FirstRunKit.registered["input_chat_body"]
            table += "keyboard $high: panel ${panel.w}x${panel.h}; field $field; send ${FirstRunKit.registered["btn_chat_send"]}; refresh ${FirstRunKit.registered["btn_chat_refresh"]}; words in sight $bodies"
            if (bodies.none { it.substringAfter(": ").substringBefore(" of").toInt() >= 14 }) none += high
        }
        println("PROBE p10\n" + table.joinToString("\n"))
        assertTrue(none.isEmpty(), "with the keyboard at $none not one line of a message can be read:\n" + table.joinToString("\n"))
    }

    // ── a long walk: any button, anything the node may say, in any order, and what has to hold after each step ──
    @Test fun p20_aLongWalk() = walk(0)
    @Test fun p21_aLongWalkOn() = walk(1_000)
    @Test fun p22_aLongWalkOn() = walk(2_000)

    private fun walk(from: Int) {
        val wrong = linkedMapOf<String, String>()
        val began = System.nanoTime(); var steps = 0; var walks = 0
        for (seed in from until from + 400) {
            if ((System.nanoTime() - began) / 1_000_000_000L > 130) break
            walks++
            val rnd = Random(seed); val trace = mutableListOf<String>()
            val window = CallWindow.entries[seed % 4]
            val picker = Counted(listed = !window.phone)
            var slow = false
            suspend fun <T> maybe(ok: T, refusal: String): T {
                val r = rnd.nextInt(10)
                if (r < 2) { slow = true; delay(rnd.nextLong(200, 6_000)) }
                if (r == 2) throw java.io.IOException("HTTP 504")
                if (r == 3) throw CallRefusal(refusal)
                return ok
            }
            fun note(what: String) { wrong.getOrPut(what) { "seed $seed $window: " + trace.takeLast(14).joinToString(" > ") } }
            try {
                CallPageRig(window, picker = picker, prepare = {
                    onJoin = { maybe(PretendNode.answer(*listOf("sam", "ada").take(rnd.nextInt(3)).toTypedArray(), video = rnd.nextInt(5) > 0), "call.plumbing") }
                    onLeave = { maybe(Unit, "call.plumbing") }
                    onShare = { maybe(ai.ciris.mobile.shared.calls.CallShareAnswer("ab".repeat(32), 244), "call.share_unavailable") }
                    onStop = { maybe(Unit, "call.plumbing") }
                }).use { rig ->
                    with(rig) {
                        for (step in 0 until 45) {
                            steps++
                            val live = node.sockets.lastOrNull()?.takeIf { !it.inbox.isClosedForSend }
                            val r = rnd.nextInt(100)
                            when {
                                r < 52 -> {
                                    val can = FirstRunKit.registered.filter { (t, b) -> t.startsWith("btn_call_") && b.w > 0 && b.h > 0 && b.x >= 0 && b.x + b.w <= window.width && b.y >= 0 && b.y + b.h <= foot() }.keys.sorted()
                                    if (can.isEmpty()) { trace += "nothing to press"; if (!onCall) { onCall = true; frames() } }
                                    else {
                                        val t = can[rnd.nextInt(can.size)]
                                        if (rnd.nextInt(6) == 0) { trace += "twice $t"; pressTwice(t) } else { trace += t; press(t) }
                                    }
                                }
                                r < 80 && live != null -> {
                                    val who = listOf("sam", "ada", "bo")[rnd.nextInt(3)]
                                    val json = listOf(
                                        PretendNode.READY, PretendNode.READY, PretendNode.READY, PretendNode.joined(who), PretendNode.joined(who), PretendNode.left(who), PretendNode.left(who, "lost"), PretendNode.legDown(who), PretendNode.legUp(who),
                                        """{"type":"stranded"}""", """{"type":"stranded_over"}""", PretendNode.ringing(who to "ringing"), PretendNode.declined(who), """{"type":"no_answer","why":"timeout"}""",
                                        """{"type":"video_allowed","allowed":false,"people":3,"max_people":2,"reason_id":"call.video_two_people_only"}""", """{"type":"video_allowed","allowed":true,"people":2,"max_people":2,"reason_id":"call.video_two_people_only"}""",
                                        """{"type":"share_started","member":"$who","stream_id":"77","person":"$who-fed"}""", """{"type":"share_stopped","member":"$who","stream_id":"77"}""",
                                        PretendNode.ended("lost", "call.end.start_a_new_call"), PretendNode.ended("removed", "call.end.removed"),
                                    ).let { it[rnd.nextInt(it.size)] }
                                    trace += "node: " + json.substringAfter("\"type\":\"").substringBefore("\"") + (if ("member" in json) " $who" else "")
                                    say(json)
                                }
                                r < 84 && live != null && rnd.nextInt(3) == 0 -> { trace += "the socket closes"; live.inbox.close(); frames() }
                                r < 90 -> { val ms = rnd.nextLong(20, 7_000); trace += "$ms ms"; later(ms) }
                                r < 93 -> { trace += "out of sight and back"; calls.inSight(false); frames(); later(rnd.nextLong(10, 2_000)); calls.inSight(true); frames() }
                                r < 96 -> { keyboard = if (keyboard == 0) 190 else 0; trace += "keyboard $keyboard"; frames() }
                                else -> { trace += "speaks"; speak(200) }
                            }
                            // ── what holds at once ──
                            val s = call.state.value
                            val inCall = s is CallState.InCall
                            if (devices.hears != null && !inCall) note("the microphone is open and this device is in no call (${s::class.simpleName})")
                            val open = node.sockets.count { !it.inbox.isClosedForSend }
                            if (open > 1) note("$open call sockets are open at once")
                            if (open > 0 && !inCall && s !is CallState.Joining) note("a call socket is open in ${s::class.simpleName}")
                            // ── once what was set off has settled ──
                            later(400)
                            val now = call.state.value
                            val here = now is CallState.InCall
                            val page = onCall && calls.active.value != null
                            if (devices.sees != null && (!here || call.cameraOff.value || !call.videoCall || !(now as CallState.InCall).videoAllowed)) note("the camera is open: in a call=$here, camera off=${call.cameraOff.value}, video call=${call.videoCall}")
                            if (devices.hears != null && !here) note("the microphone is open 400 ms on, in ${now::class.simpleName}")
                            val sharing = has("txt_call_sharing") || has("txt_call_bar_sharing")
                            val held = picker.given.filter { it.started > 0 && it.stopped == 0 }.size
                            if (held > (if (sharing) 1 else 0) ) note("$held shared screens are being read and the page says sharing=$sharing")
                            if (sharing && held == 0) note("the page says you are sharing and nothing is read")
                            if (picker.given.count { it.started == 0 && it.stopped == 0 } > (if (call.shareState.value is ai.ciris.mobile.shared.calls.CallShare.State.Starting) 1 else 0)) note("KNOWN 3: what was picked to share was not taken and is not let go")
                            if (here && (now as CallState.InCall).ready) {
                                val sock = node.sockets.last()
                                if (devices.hears != null) {
                                    val before = sock.sent; speak(60); val went = sock.sent - before
                                    if (call.muted.value && went > 0) note("muted, and $went frames of sound went out")
                                    if (!call.muted.value && went == 0 && call.state.value is CallState.InCall) note("not muted, the microphone is open and nothing goes out")
                                    if (page && has("btn_call_mute")) { val w = words("btn_call_mute"); if ((w == CallPageRig.en("mobile.call_unmute")) != call.muted.value && w.isNotBlank()) note("the page says `$w` and muted=${call.muted.value}") }
                                } else if (!call.audioUnavailable.value) note("in a call that is ready, the microphone is not open and the page does not say so")
                                if (call.videoCall && now.videoAllowed && !call.cameraOff.value && !call.videoUnavailable.value) {
                                    if (devices.sees == null) note("the page says the camera is on and it is not open")
                                    else { val before = sock.sent; picture(); picture(); if (sock.sent == before && call.state.value is CallState.InCall) note("KNOWN 6?: the camera is open, the page says it is on, and no picture goes out") }
                                }
                            }
                            // ── what is drawn ──
                            all().map { it.reads().trim() }.firstOrNull { RAW.matches(it) }?.let { note("raw words on the page: $it") }
                            overEachOther().firstOrNull()?.let { note("over each other: " + it.replace(Regex("Box\\([^)]*\\)"), "_") + " KEYBOARD=$keyboard") }
                            if (has("call_ready") && !has("card_call_people_sheet") && !has("card_call_more_sheet")) runCatching { line() }.onFailure { note("the line: ${it.message?.take(160)}") }
                            if (calls.active.value == null && !onCall) break
                        }
                        trace += "END"
                        // Whoever is out of it has told the node, or was told by it.
                        later(20_000)
                        if (calls.active.value == null) {
                            if (devices.hears != null || devices.sees != null) note("after the call: microphone ${devices.hears != null}, camera ${devices.sees != null}")
                            if (picker.given.any { it.started > 0 && it.stopped == 0 }) note("after the call a screen is still read")
                            if (node.sockets.any { !it.inbox.isClosedForSend }) note("after the call a socket is open")
                        }
                    }
                }
            } catch (e: Throwable) {
                note("thrown: ${e::class.simpleName}: ${e.message?.take(220)?.replace("\n", " ")} at ${e.stackTrace.firstOrNull { "ciris" in it.className && "Probe" !in it.className }}")
            }
        }
        val told = "$walks walks, $steps steps\n" + wrong.entries.joinToString("\n") { "* ${it.key}\n    ${it.value}" }
        println("PROBE p2x from $from: $told")
        assertTrue(wrong.isEmpty(), told)
    }

    private companion object { val RAW = Regex("(mobile|call|common|nav|call_room)[._][a-z0-9_.]+") }
}
