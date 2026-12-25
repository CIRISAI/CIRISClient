package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.calls.DeclineAnswer
import ai.ciris.mobile.shared.calls.DeclineReason
import ai.ciris.mobile.shared.calls.IncomingRing
import ai.ciris.mobile.shared.calls.RingEvent
import ai.ciris.mobile.shared.calls.RingTransport
import ai.ciris.mobile.shared.calls.RingWatcher
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.ImageComposeScene
import ai.ciris.mobile.shared.ui.primitives.PageThread
import ai.ciris.mobile.shared.ui.screens.CallPageRig.Companion.en
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.currentComposer
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * **A ring that comes in, performed** (CSD-134 §2.2, §2.8): who calls and what kind of call it is, and that Answer,
 * Decline and a notice's two acts do what they say, once, and for that call and no other. How it looks is
 * [CallPagePreviewTest]'s.
 */
@OptIn(ExperimentalComposeUiApi::class)
class IncomingCallDrawnTest {
    @BeforeTest fun arm() = FirstRunKit.arm()
    @AfterTest fun disarm() = FirstRunKit.disarm()

    private class Node : RingTransport {
        val declined = mutableListOf<Pair<String, DeclineReason>>()
        override suspend fun stream(onEvent: suspend (RingEvent) -> Unit) = Unit
        override suspend fun ringingNow(): List<IncomingRing> = emptyList()
        override suspend fun decline(room: String, reason: DeclineReason): DeclineAnswer { declined += room to reason; return DeclineAnswer.Declined(true) }
    }

    /** The banner on a phone, over an empty page, with whoever rings. */
    private class Drawn(inCallRoom: String? = null) : AutoCloseable {
        val node = Node()
        val watcher = RingWatcher(node, CoroutineScope(Dispatchers.Unconfined))
        val answered = mutableListOf<String>()
        private var root: Any? = null
        private var t = 0L
        private val scene = PageThread.run {
            ImageComposeScene(390, 844, Density(1f)) {
                root = currentComposer.applier.current
                FirstRunKit.Themed {
                    Box(Modifier.fillMaxSize()) {
                        IncomingCallBanner(
                            watcher, inCallRoom, nameOf = { p, _ -> CALL_NAMES[p?.removeSuffix("-fed")] }, onAnswer = { answered += it.room }, modifier = Modifier.align(Alignment.TopCenter),
                        )
                    }
                }
            }
        }

        fun frames() = PageThread.run { repeat(8) { scene.render(t).close(); t += 16_000_000L } }
        fun rings(who: String, video: Boolean = true, told: Boolean = false) {
            val ring = IncomingRing("room-$who", "c-$who", "$who-node", "$who-fed", video, null)
            runBlocking { watcher.apply(if (told) RingEvent.Notice(ring) else RingEvent.Ringing(ring)) }
            frames()
        }
        fun press(tag: String, times: Int = 1) {
            val b = FirstRunKit.registered.getValue(tag)
            val at = Offset(b.x + b.w / 2f, b.y + b.h / 2f)
            PageThread.run { repeat(times) { scene.sendPointerEvent(PointerEventType.Press, at); scene.sendPointerEvent(PointerEventType.Release, at) } }
            frames()
        }
        fun has(tag: String) = tag in FirstRunKit.registered
        fun said(): List<String> = drawnNodes(root!!).map { it.reads() }.filter { it.isNotBlank() }.toList()
        override fun close() { watcher.stop(); PageThread.run { scene.close() } }
    }

    private fun on(d: Drawn, run: Drawn.() -> Unit) = d.use { it.run() }

    @Test fun aRingSaysWhoCallsAndWhatKindOfCallItIs() = on(Drawn()) {
        rings("sam")
        assertEquals("video", FirstRunKit.registered.getValue("row_call_incoming_room-sam").text)
        assertTrue("Sam Rivera" in said() && en("mobile.call_video") in said(), said().toString())
        rings("stranger", video = false)
        assertTrue(en("mobile.call_someone") in said() && en("mobile.call_voice") in said(), said().toString())
        assertFalse(said().any { "stranger" in it }, "nobody's key is a name: ${said()}")
    }

    @Test fun declineTellsThatCallerOnceAndLeavesTheOtherRing() = on(Drawn()) {
        rings("sam"); rings("ada")
        press("btn_call_decline_room-ada", times = 2)
        assertEquals(listOf("room-ada" to DeclineReason.DECLINED), node.declined)
        assertTrue(has("btn_call_answer_room-sam"))
        assertFalse(has("row_call_incoming_room-ada"), "gone at once, whatever the node answers")
        assertTrue(answered.isEmpty())
    }

    @Test fun answerOpensThatCallAndDeclinesNone() = on(Drawn()) {
        rings("sam"); rings("ada")
        press("btn_call_answer_room-ada")
        assertEquals(listOf("room-ada"), answered)
        assertFalse(has("row_call_incoming_room-ada"))
        assertTrue(has("row_call_incoming_room-sam"))
        assertTrue(node.declined.isEmpty())
    }

    @Test fun inAnotherCallAnsweringSaysThatItLeavesItAndDecliningSaysBusy() = on(Drawn(inCallRoom = "room-bo")) {
        rings("sam")
        assertTrue(en("mobile.call_incoming_leaves_current") in said(), said().toString())
        press("btn_call_decline_room-sam")
        assertEquals(listOf("room-sam" to DeclineReason.BUSY), node.declined)
        // The call this device is in already does not ring here.
        rings("bo")
        assertFalse(has("card_call_incoming"))
    }

    @Test fun aNoticeIsJoinedOrPutAwayAndNobodyIsTold() = on(Drawn()) {
        rings("sam", told = true); rings("ada", told = true)
        assertTrue(en("mobile.call_notice", "who" to "Sam Rivera") in said(), said().toString())
        assertFalse(said().contains(en("mobile.call_answer")), "it does not ring: ${said()}")
        press("btn_call_notice_dismiss_room-sam")
        assertFalse(has("row_call_notice_room-sam"))
        press("btn_call_notice_join_room-ada")
        assertEquals(listOf("room-ada"), answered)
        assertFalse(has("row_call_notice_room-ada"))
        assertTrue(node.declined.isEmpty())
    }
}
