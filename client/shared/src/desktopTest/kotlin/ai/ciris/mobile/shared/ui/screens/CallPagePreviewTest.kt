package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.Screen
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ChatApi
import ai.ciris.mobile.shared.calls.CallRefusal
import ai.ciris.mobile.shared.calls.DeclineAnswer
import ai.ciris.mobile.shared.calls.DeclineReason
import ai.ciris.mobile.shared.calls.IncomingRing
import ai.ciris.mobile.shared.calls.ReachMember
import ai.ciris.mobile.shared.calls.RingEvent
import ai.ciris.mobile.shared.calls.RingTransport
import ai.ciris.mobile.shared.calls.RingWatcher
import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.models.chat.CegChatMessage
import ai.ciris.mobile.shared.models.chat.ChatCommunity
import ai.ciris.mobile.shared.models.chat.ChatTranscript
import ai.ciris.mobile.shared.models.chat.SendChatMessageResult
import ai.ciris.mobile.shared.platform.MediaAccess
import ai.ciris.mobile.shared.platform.MediaUnavailable
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.PageThread
import ai.ciris.mobile.shared.ui.theme.Ground
import ai.ciris.mobile.shared.viewmodels.UserChatViewModel
import ai.ciris.mobile.shared.viewmodels.foundBy
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.currentComposer
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.jetbrains.skia.Image
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The rest of the call's page drawn to be looked at (CSD-134): before a call, on the way into it, the ring that comes in,
 * the panels, the bar, and after it; on a window and on a phone, in four languages, at twice the text size and on both
 * grounds. With `CIRIS_CALL_PREVIEW=<dir>` each is written there. What needs no eyes is held here for every one of them:
 * no word is missing its translation, what is pressed is large enough and on the page, and what is written can be told
 * from what it stands on. The people are made up.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CallPagePreviewTest {
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun arm() { Dispatchers.setMain(UnconfinedTestDispatcher()); FirstRunKit.arm() }
    @AfterTest fun disarm() { FirstRunKit.disarm(); stopViewModels(made); Dispatchers.resetMain() }

    private val wrong = mutableListOf<String>()
    private val out = System.getenv("CIRIS_CALL_PREVIEW")?.let { File(it) }

    /** Writes the picture, and judges what can be judged without looking. The page ends at [foot]. */
    private fun keep(name: String, image: Image, nodes: Sequence<SemanticsNode>, w: Int, foot: Int) {
        out?.let { FirstRunKit.writePng(image, File(it, "$name.png")) }
        nodes.map { it.reads() }.filter { KEY.matches(it.trim()) }.forEach { wrong += "$name: `$it` has no words" }
        nodes.ofTheCall().faint(image).forEach { wrong += "$name: $it" }
        nodes.cut().forEach { wrong += "$name: $it" }
        for ((tag, b) in FirstRunKit.registered) {
            if (PRESSED.none { tag.startsWith(it) } || b.w == 0 || b.h == 0) continue
            if (b.x < 0 || b.x + b.w > w) wrong += "$name: $tag at $b is off the side of a $w wide page"
            // What the lower edge cuts is reached by scrolling; the page ends a little over the navigation's words.
            else if (b.w < 48 || (b.h < 48 && b.y + b.h < foot - 8 && b.y > 0)) wrong += "$name: $tag is $b, too small to press"
        }
        overEachOther().forEach { wrong += "$name: $it" }
    }

    private class Look(val code: String, val rtl: Boolean = false)
    private val de = Look("de"); private val ja = Look("ja"); private val ar = Look("ar", rtl = true); private val en = Look("en")
    private val words = mutableMapOf<String, LocalizationManager>()
    private fun words(l: Look) = words.getOrPut(l.code) { if (l.code == "en") FirstRunKit.english else CallPageRig.language(l.code) }

    private fun shot(name: String, window: CallWindow, l: Look, font: Float, ground: Ground, title: String, prepare: PretendNode.() -> Unit, access: PretendAccess, act: CallPageRig.() -> Unit) = CallPageRig(
        window, title = title, access = access, language = words(l), rtl = l.rtl, ground = ground, font = font,
        // A phone takes H.264 from its own system.
        h264 = if (window.phone) null else PretendH264(), chat = chat, room = { chat({}) }, prepare = prepare,
    ).use {
        it.act()
        val image = it.frames(10)
        keep(name, image, it.all(), window.width, it.foot())
    }

    private fun desk(name: String, l: Look = en, font: Float = 1f, ground: Ground = Ground.PAPER, title: String = "Sam Rivera", prepare: PretendNode.() -> Unit = {}, access: PretendAccess = PretendAccess(), act: CallPageRig.() -> Unit = {}) =
        shot(name, CallWindow.DESK, l, font, ground, title, prepare, access, act)

    private fun phone(name: String, l: Look = en, font: Float = 1f, ground: Ground = Ground.PAPER, title: String = "Sam Rivera", prepare: PretendNode.() -> Unit = {}, access: PretendAccess = PretendAccess(), window: CallWindow = CallWindow.PHONE, act: CallPageRig.() -> Unit = {}) =
        shot(name, window, l, font, ground, title, prepare, access, act)

    /** The room's own chat, with a few words in it: the real page over a node that holds one room. */
    private val chat: @Composable (onClose: () -> Unit) -> Unit = {
        val vm = remember { UserChatViewModel(CIRISApiClient("http://127.0.0.1:1"), { "http://127.0.0.1:1" }, OneRoom).also { made += it } }
        ChatScreen(viewModel = vm, contactKeyId = null, communityId = "r", contactLabel = "Sam Rivera", memberCount = 2)
    }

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

    private val reach: PretendNode.() -> Unit = { onReach = { listOf(ReachMember("sam-fed", listOf("n"), false, 26 * 3_600_000L, false, "unreachable")) } }
    private val both: PretendNode.() -> Unit = {
        onReach = { listOf(ReachMember("sam-fed", listOf("n"), false, null, true, "live"), ReachMember("ada-fed", listOf("m"), false, 9 * 60_000L, null, "unknown")) }
    }

    @Test fun beforeACall() {
        desk("before-desk", title = "Garden club", prepare = both)
        desk("before-desk-alerts", ground = Ground.INSTRUMENT, prepare = both) { press("btn_call_alerts") }
        phone("before-phone", prepare = reach)
        for (l in listOf(de, ja, ar)) phone("before-phone-${l.code}", l, prepare = reach) { press("btn_call_alerts") }
        phone("before-phone-200", font = 2f, prepare = reach)
        phone("before-phone-small-de", de, prepare = both, window = CallWindow.SMALL)
        phone("before-phone-flat", prepare = reach, window = CallWindow.FLAT)
        phone("before-phone-asking", access = PretendAccess(MediaAccess.Askable, said = null)) { press("btn_call_voice") }
        phone("before-phone-denied-de", de, access = PretendAccess(MediaAccess.Denied)) { press("btn_call_voice") }
        desk("before-desk-unavailable", access = PretendAccess(MediaAccess.Unavailable(MediaUnavailable.NO_DEVICE))) { press("btn_call_voice") }
        done()
    }

    @Test fun onTheWayIntoACall() {
        val never = CompletableDeferred<Unit>()
        val waits: PretendNode.() -> Unit = { onJoin = { never.await(); PretendNode.answer() } }
        desk("joining-desk", prepare = waits) { press("btn_call_voice") }
        phone("joining-phone-ar", ar, prepare = waits) { press("btn_call_voice") }
        phone("joining-phone-200", font = 2f, prepare = waits) { press("btn_call_voice") }
        val rung: CallPageRig.() -> Unit = { talk(); say(PretendNode.ringing("sam" to "ringing")) }
        desk("ringing-desk", act = rung)
        phone("ringing-phone", act = rung)
        phone("ringing-phone-de", de, act = rung)
        phone("ringing-phone-200", font = 2f, act = rung)
        phone("refused-phone", prepare = { onJoin = { throw CallRefusal("call.full", maxPeople = 4) } }) { press("btn_call_voice") }
        desk("notstarted-desk", prepare = { onJoin = { throw java.io.IOException("x") } }) { press("btn_call_video") }
        phone("notstarted-phone-ar", ar, prepare = { onJoin = { throw java.io.IOException("x") } }) { press("btn_call_video") }
        done()
    }

    // ── a ring that comes in ──

    private object Quiet : RingTransport {
        override suspend fun stream(onEvent: suspend (RingEvent) -> Unit) = Unit
        override suspend fun ringingNow(): List<IncomingRing> = emptyList()
        override suspend fun decline(room: String, reason: DeclineReason): DeclineAnswer = DeclineAnswer.Declined(true)
    }

    private fun ring(name: String, w: Int, h: Int, l: Look = en, font: Float = 1f, ground: Ground = Ground.PAPER, video: Boolean = true, inCall: Boolean = false, told: Boolean = false, vararg who: String = arrayOf("sam")) {
        val watcher = RingWatcher(Quiet, CoroutineScope(Dispatchers.Unconfined))
        for (p in who) {
            val ringing = IncomingRing("room-$p", "c", "$p-node", "$p-fed", video, null)
            runBlocking { watcher.apply(if (told) RingEvent.Notice(ringing) else RingEvent.Ringing(ringing)) }
        }
        FirstRunKit.registered.clear()
        var root: Any? = null
        val said = words(l)
        PageThread.run {
            FirstRunKit.Scene(w, h, 1f, font) {
                root = currentComposer.applier.current
                FirstRunKit.Themed(ground) {
                    CompositionLocalProvider(
                        LocalLocalization provides said,
                        LocalLayoutDirection provides if (l.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                    ) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                            IncomingCallBanner(watcher, inCallRoom = if (inCall) "other" else null, nameOf = { p, _ -> CALL_NAMES[p?.removeSuffix("-fed")] }, onAnswer = {}, modifier = Modifier.align(Alignment.TopCenter))
                        }
                    }
                }
            }
        }.use {
            val image = PageThread.run { it.frames(8) }
            keep(name, image, drawnNodes(root!!), w, h)
            // Whoever is called can always answer and always decline, at any text size and in any language.
            if (!told) for (act in listOf("btn_call_decline_room-", "btn_call_answer_room-")) {
                val b = FirstRunKit.registered[act + who.first()]
                if (b == null || b.h < 48 || b.y + b.h > h) wrong += "$name: ${act + who.first()} is not in sight: $b"
            }
        }
        watcher.stop()
    }

    @Test fun theRingThatComesIn() {
        ring("ring-desk", 992, 300)
        ring("ring-desk-incall", 992, 300, ground = Ground.INSTRUMENT, inCall = true, video = false)
        ring("ring-desk-told", 992, 300, told = true)
        ring("ring-phone", 390, 300)
        for (l in listOf(de, ja, ar)) ring("ring-phone-${l.code}", 390, 300, l, inCall = true)
        ring("ring-phone-200", 390, 420, font = 2f, inCall = true)
        ring("ring-small-de-200", 360, 640, de, font = 2f, inCall = true)
        ring("ring-phone-two", 390, 300, ground = Ground.INSTRUMENT, who = arrayOf("sam", "ada"))
        ring("ring-phone-noname", 390, 300, who = arrayOf("nobody"))
        ring("ring-phone-told-de-200", 390, 420, de, font = 2f, told = true)
        done()
    }

    // ── the panels ──

    private val everybody = CALL_NAMES.keys.take(11).toTypedArray()
    private val rungToo: CallPageRig.() -> Unit = { say(PretendNode.ringing("kofi" to "ringing"), PretendNode.declined("kofi"), PretendNode.legDown("ada")) }

    @Test fun thePeople() {
        desk("people-desk", title = "Garden club") { talk("sam", "ada", "bo"); rungToo(); press("btn_call_people"); press("btn_call_pin_person.bo") }
        desk("people-desk-dark", ground = Ground.INSTRUMENT, title = "Garden club") { talk(*everybody); rungToo(); press("btn_call_people") }
        phone("people-phone", title = "Garden club") { talk(*everybody); rungToo(); press("btn_call_people") }
        for (l in listOf(de, ja, ar)) phone("people-phone-${l.code}", l, title = "Garden club") { talk("sam", "ada", "bo"); rungToo(); press("btn_call_people"); press("btn_call_pin_person.bo") }
        phone("people-phone-200", font = 2f, title = "Garden club") { talk("sam", "ada", "bo"); rungToo(); press("btn_call_people") }
        phone("people-phone-flat", window = CallWindow.FLAT, title = "Garden club") { talk(*everybody); rungToo(); press("btn_call_people") }
        done()
    }

    @Test fun theChat() {
        val open: CallPageRig.() -> Unit = { talk("sam"); press("btn_call_chat"); later(500) }
        desk("chat-desk", act = open)
        desk("chat-desk-dark-ar", ar, ground = Ground.INSTRUMENT, act = open)
        phone("chat-phone", act = open)
        phone("chat-phone-de", de, act = open)
        phone("chat-phone-200", font = 2f, act = open)
        phone("chat-phone-flat", window = CallWindow.FLAT, act = open)
        phone("chat-phone-keyboard") { open(); keyboard = 300; later(500) }
        phone("chat-small-keyboard-de", de, window = CallWindow.SMALL) { open(); keyboard = 260; later(500) }
        phone("chat-phone-keyboard-notice-de", de) { open(); say("""{"type":"stranded"}"""); keyboard = 300; later(500) }
        phone("chat-flat-keyboard", window = CallWindow.FLAT) { open(); say("""{"type":"stranded"}"""); keyboard = 190; later(500) }
        phone("chat-flat-keyboard-low-de", de, window = CallWindow.FLAT) { open(); keyboard = 230; later(500) }
        phone("chat-phone-keyboard-200", font = 2f) { open(); keyboard = 300; later(500) }
        phone("chat-small-200", font = 2f, window = CallWindow.SMALL, act = open)
        done()
    }

    private val noPath = """{"type":"media_path_failed","member":"ada","node":"ada-node","person":"ada-fed","cause":"punch_no_answer","retryable":true,"tried":[{"kind":"punch","outcome":"no_answer"}],"local_nat":{"class":"symmetric"},"relay":"none_available"}"""
    private val manyNotices: CallPageRig.() -> Unit = {
        talk("sam", "ada")
        say("""{"type":"stranded"}""", noPath, """{"type":"member_must_update","member":"bo","node":"bo-node","person":"bo-fed"}""", PretendNode.left("sam"))
    }

    /** The longest line there is of a device that is too old (§2.7), with names and without, on every width and in the languages that need most room. */
    @Test fun whoseCirisIsTooOld() {
        fun inCall(mine: String) = """{"type":"in_call","me":{"node":"me-node","room_key":"me","other_devices":[$mine]},"people":[{"room_key":"sam","person":"sam-fed","nodes":["sam-node"],"connected":true},{"room_key":"ada","person":"ada-fed","nodes":["ada-node"],"connected":true}]}"""
        fun older(node: String) = """{"type":"member_older","member":"x","node":"$node","older":true,"what":["joins_out_of_turn"]}"""
        val two: CallPageRig.() -> Unit = { talk("sam", "ada"); say(inCall(""), older("sam-node"), older("ada-node")) }
        val own: CallPageRig.() -> Unit = { talk("sam", "ada"); say(inCall("\"me-2\""), older("me-2"), older("ada-node")) }
        desk("older-desk", title = "Garden club", act = two)
        phone("older-phone", title = "Garden club", act = two)
        phone("older-phone-own-dark", ground = Ground.INSTRUMENT, title = "Garden club", act = own)
        for (l in listOf(de, ja, ar)) phone("older-small-${l.code}", l, title = "Garden club", window = CallWindow.SMALL, act = own)
        phone("older-small-200", font = 2f, title = "Garden club", window = CallWindow.SMALL, act = two)
        phone("older-flat", title = "Garden club", window = CallWindow.FLAT, act = two)
        done()
    }

    /** Three others and two shared screens on the smallest phone, and what is said of the video there. */
    @Test fun fourPeopleAndTwoSharedScreens() {
        val two: CallPageRig.() -> Unit = {
            talk("sam", "ada", "bo", video = true)
            say(PretendNode.shares("sam", "a1".repeat(32)), PretendNode.shares("ada", "b2".repeat(32)))
        }
        for (l in listOf(en, de, ar)) {
            phone("shares-two-smallest-${l.code}", l, title = "Garden club", window = CallWindow.SMALLEST, act = two)
            phone("shares-one-more-smallest-${l.code}", l, title = "Garden club", window = CallWindow.SMALLEST) { two(); press("btn_call_more") }
            phone("video-off-smallest-${l.code}", l, title = "Garden club", window = CallWindow.SMALLEST) { talk("sam", "ada", "bo", video = true); say(PretendNode.noVideo(3)) }
        }
        phone("shares-two-smallest-200", font = 2f, title = "Garden club", window = CallWindow.SMALLEST, act = two)
        desk("shares-two-desk", title = "Garden club", act = two)
        done()
    }

    @Test fun whatIsInMore() {
        desk("more-desk", title = "Garden club") { manyNotices(); press("btn_call_more") }
        desk("more-desk-quiet", ground = Ground.INSTRUMENT) { talk("sam", video = true); press("btn_call_more") }
        phone("more-phone") { talk("sam", video = true); press("btn_call_more") }
        for (l in listOf(de, ja, ar)) phone("more-phone-${l.code}", l, title = "Garden club") { manyNotices(); press("btn_call_more") }
        phone("more-phone-200", font = 2f) { talk("sam", video = true); press("btn_call_more") }
        phone("more-phone-small-de", de, title = "Garden club", window = CallWindow.SMALL) { manyNotices(); press("btn_call_more") }
        phone("more-phone-small-200", font = 2f, title = "Garden club", window = CallWindow.SMALL) { manyNotices(); press("btn_call_more") }
        phone("more-phone-dark", ground = Ground.INSTRUMENT, title = "Garden club") { manyNotices(); press("btn_call_more") }
        phone("more-phone-flat", window = CallWindow.FLAT, title = "Garden club") { manyNotices(); press("btn_call_more") }
        desk("share-desk") { talk("sam", video = true); press("btn_call_share") }
        done()
    }

    // ── the call itself in other languages, and its bar ──

    @Test fun theCallInOtherLanguages() {
        for (l in listOf(de, ja, ar)) {
            phone("call-phone-${l.code}", l) { talk("sam", video = true); say("""{"type":"stranded"}"""); later(75_000); messages = listOf("m1" to false); frames() }
            desk("call-desk-${l.code}", l, title = "Garden club") {
                talk("sam", "ada", "bo", "cleo", "dana", "eli"); press("btn_call_mute"); speak(1_600)
                messages = listOf("m1" to false); frames()
            }
        }
        phone("call-phone-200", font = 2f) { talk("sam", video = true); say("""{"type":"stranded"}""") }
        phone("call-phone-small-de", de, window = CallWindow.SMALL) { talk("sam", video = true); say("""{"type":"stranded"}"""); messages = listOf("m1" to false); frames() }
        phone("call-phone-flat", window = CallWindow.FLAT) { talk("sam", "ada", "bo", video = true); messages = listOf("m1" to false); frames() }
        done()
    }

    @Test fun theBarOnAnotherPage() {
        val bar: CallPageRig.() -> Unit = { talk("sam", video = true); press("btn_call_back_in_call"); later(500) }
        val elsewhere: CallPageRig.() -> Unit = { bar(); away = Screen.Contacts; frames() }
        desk("bar-desk", act = bar)
        desk("bar-desk-dark-sharing", ground = Ground.INSTRUMENT) { talk("sam", video = true); press("btn_call_share"); press("btn_call_share_pick_screen_1"); press("btn_call_back_in_call") }
        phone("bar-phone", act = bar)
        for (l in listOf(de, ja, ar)) phone("bar-phone-${l.code}", l, act = bar)
        phone("bar-phone-200", font = 2f, act = bar)
        phone("bar-phone-dark", ground = Ground.INSTRUMENT, act = bar)
        phone("bar-phone-people", act = elsewhere)
        phone("bar-phone-people-small-de", de, window = CallWindow.SMALL, act = elsewhere)
        phone("bar-phone-unconfirmed", prepare = { onLeave = { throw java.io.IOException("x") } }) { talk("sam"); press("btn_call_leave") }
        done()
    }

    // ── after a call ──

    @Test fun afterACall() {
        val lost: CallPageRig.() -> Unit = { talk("sam", video = true); later(754_000); say(PretendNode.ended("lost", "call.end.start_a_new_call")) }
        desk("after-desk-lost", act = lost)
        desk("after-desk-removed-dark", ground = Ground.INSTRUMENT, title = "Garden club") { talk("sam"); later(61_000); say(PretendNode.ended("removed", "call.end.removed")) }
        phone("after-phone-noanswer") { talk(); say(PretendNode.ringing("sam" to "ringing"), """{"type":"no_answer","why":"timeout"}""", PretendNode.ended("no_answer", "call.no_answer")) }
        phone("after-phone-away", prepare = { onLeave = { throw java.io.IOException("x") } }) { talk("sam"); later(3_700_000); calls.inSight(false); frames(); calls.inSight(true) }
        for (l in listOf(de, ja, ar)) phone("after-phone-${l.code}", l, act = lost)
        phone("after-phone-200", font = 2f, act = lost)
        phone("after-phone-flat", window = CallWindow.FLAT, act = lost)
        done()
    }

    // What judges the pictures is tried itself: it finds a line with half its height, and leaves one that ends in dots or is scrolled.
    @Test fun aLineThatIsCutIsFoundAndNoOther() {
        var root: Any? = null
        PageThread.run {
            FirstRunKit.Scene(200, 200, 1f) {
                root = currentComposer.applier.current
                FirstRunKit.Themed {
                    Column {
                        Text("cut along its edge", Modifier.height(8.dp), maxLines = 1)
                        Text("a line much too long for so narrow a page, which ends in dots", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Column(Modifier.height(8.dp).verticalScroll(rememberScrollState())) { Text("scrolled") }
                    }
                }
            }
        }.use {
            PageThread.run { it.frames(3) }
            val found = drawnNodes(root!!).cut()
            assertEquals(listOf(true), found.map { "cut along its edge" in it }, found.toString())
        }
    }

    private fun done() = assertTrue(wrong.isEmpty(), wrong.joinToString("\n"))

    private companion object {
        /** A key that was drawn as it is, because no language has it. */
        val KEY = Regex("(mobile|call|common|nav|call_room)[._][a-z0-9_.]+")
        val PRESSED = listOf("btn_call_", "opt_call_layout.", "row_call_relay__act.")
    }
}
