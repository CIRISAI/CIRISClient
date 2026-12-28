package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.calls.stage.Arrangement
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.nav.NavTags
import ai.ciris.mobile.shared.ui.primitives.PageThread
import ai.ciris.mobile.shared.ui.shell.StopEverything
import ai.ciris.mobile.shared.ui.theme.Ground
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.currentComposer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The stage drawn for one person and for thirty-four, on a window and on a phone, at twice the text size and right to
 * left (CSD-134 §2.8). Each picture is checked for what must be on it and reachable; with `CIRIS_CALL_PREVIEW=<dir>` it
 * is also written there, to be looked at. The people are drawn figures and every picture says PREVIEW.
 */
class CallStagePreviewTest {
    @BeforeTest fun arm() = FirstRunKit.arm()
    @AfterTest fun disarm() = FirstRunKit.disarm()

    private data class Shot(
        val name: String, val w: Int, val h: Int, val view: StageView, val font: Float = 1f, val rtl: Boolean = false, val ground: Ground = Ground.PAPER,
        /** Too low for any row of pictures. */
        val lowest: Boolean = false,
    )

    private fun face(v: StageView, i: Int, change: (StageFace) -> StageFace) = v.copy(others = v.others.mapIndexed { k, f -> if (k == i) change(f) else f })

    private val shots: List<Shot> = buildList {
        val desk = 992 to 716
        val tall = 390 to 760
        val flat = 800 to 360
        for (n in listOf(1, 2, 4, 9, 12, 34)) {
            add(Shot("desk-$n", desk.first, desk.second, PretendCall.view(n)))
            add(Shot("phone-$n", tall.first, tall.second, PretendCall.view(n, compact = true)))
        }
        add(Shot("desk-0-waiting", desk.first, desk.second, PretendCall.view(0).copy(title = "Sam Rivera", status = StageStatus("state_call_alone", "Waiting for others to join."))))
        add(Shot("desk-1-voice", desk.first, desk.second, PretendCall.view(1, voice = true)))
        add(Shot("phone-1-voice", tall.first, tall.second, PretendCall.view(1, compact = true, voice = true)))
        add(Shot("desk-34-everyone", desk.first, desk.second, PretendCall.view(34, cameras = 9).copy(arrangement = Arrangement.EVERYONE)))
        add(Shot("phone-34-everyone", tall.first, tall.second, PretendCall.view(34, compact = true).copy(arrangement = Arrangement.EVERYONE)))
        val slide = listOf(StageShare("s1", "Sam Rivera", androidx.compose.ui.graphics.painter.BitmapPainter(PretendCall.slide())))
        add(Shot("desk-34-share", desk.first, desk.second, PretendCall.view(34).copy(shares = slide)))
        add(Shot("phone-34-share", tall.first, tall.second, PretendCall.view(34, compact = true).copy(shares = slide)))
        add(Shot("desk-1-share", desk.first, desk.second, PretendCall.view(1).copy(shares = slide)))
        add(Shot("flat-1", flat.first, flat.second, PretendCall.view(1, compact = true)))
        add(Shot("flat-9", flat.first, flat.second, PretendCall.view(9, compact = true)))
        val said = StageNotice("txt_call_video_unavailable", "The camera couldn't be started because another program is using it. Close that program, then try again.", act = StageAct("btn_call_camera_retry", "Try again") {})
        val past = StageNotice("row_call_departed.x", "Guest B left the call.")
        add(Shot("desk-4-notice", desk.first, desk.second, face(PretendCall.view(4), 1) { it.copy(speaking = true) }.copy(notices = listOf(said, past, past), unread = 3)))
        add(Shot("phone-4-notice", tall.first, tall.second, PretendCall.view(4, compact = true).copy(notices = listOf(said, past), unread = 120)))
        val sharing = StageNotice("txt_call_sharing", "You're sharing your whole screen, including this call.", act = StageAct("btn_call_share_stop", "Stop sharing") {})
        add(Shot("desk-1-sharing", desk.first, desk.second, PretendCall.view(1).copy(sharing = sharing)))
        add(Shot("phone-1-sharing", tall.first, tall.second, PretendCall.view(1, compact = true).copy(sharing = sharing, notices = listOf(past))))
        add(Shot("desk-9-pinned", desk.first, desk.second, face(PretendCall.view(9), 4) { it.copy(says = "Reconnecting…") }.copy(pinned = "pretend-001", muted = true, cameraOff = true)))
        add(Shot("phone-4-text200", tall.first, tall.second, PretendCall.view(4, compact = true).copy(notices = listOf(said)), font = 2f))
        // One picture is the page: a notice may reach down to the controls, and one's own picture gives way to it.
        add(Shot("phone-1-notice", tall.first, tall.second, PretendCall.view(1, compact = true).copy(notices = listOf(said, past))))
        add(Shot("phone-1-notice-text200", tall.first, tall.second, PretendCall.view(1, compact = true).copy(notices = listOf(said, past)), font = 2f))
        add(Shot("flat-1-notice", flat.first, flat.second, PretendCall.view(1, compact = true).copy(notices = listOf(said, past))))
        // A call of two, each picture the way up it was sent: a phone's 3:4, a computer's 16:9.
        fun two(theirs: Pair<Int, Int>?, own: Pair<Int, Int>?, compact: Boolean) = PretendCall.view(1, compact = compact).let { v ->
            face(v, 0) { it.copy(picture = theirs?.let { (w, h) -> androidx.compose.ui.graphics.painter.BitmapPainter(PretendCall.figure("sam", w, h)) }) }
                .let { it.copy(self = it.self.copy(picture = own?.let { (w, h) -> androidx.compose.ui.graphics.painter.BitmapPainter(PretendCall.figure("me", w, h)) }), cameraOff = own == null) }
        }
        val up = 480 to 640; val lying = 640 to 480; val wide = 640 to 360
        for ((page, size) in listOf("phone" to tall, "small" to (320 to 568), "flat" to flat, "desk" to desk, "half" to (422 to 390))) for ((name, theirs) in listOf("up" to up, "lying" to lying, "wide" to wide)) {
            val v = two(theirs, if (size.first < size.second) up else if (page == "desk") wide else lying, page != "desk")
            add(Shot("two-$page-$name", size.first, size.second, v))
            add(Shot("two-$page-$name-notice", size.first, size.second, v.copy(notices = listOf(said, past))))
            if (page != "half") add(Shot("two-$page-$name-text200", size.first, size.second, v, font = 2f))
            if (page == "phone" || page == "desk") add(Shot("two-$page-$name-share", size.first, size.second, v.copy(shares = slide)))
            if (page == "phone" || page == "desk") add(Shot("two-$page-$name-everyone", size.first, size.second, v.copy(arrangement = Arrangement.EVERYONE)))
        }
        add(Shot("two-phone-room", tall.first, tall.second, two(wide, up, true).copy(title = "Garden club"), rtl = true))
        add(Shot("two-flat-room", flat.first, flat.second, two(up, lying, true).copy(title = "Garden club", pinned = "pretend-000")))
        // One person of a bigger room, and nobody yet with one's own camera on.
        add(Shot("desk-1-room", desk.first, desk.second, PretendCall.view(1).copy(title = "Garden club")))
        add(Shot("phone-1-room", tall.first, tall.second, PretendCall.view(1, compact = true).copy(title = "Garden club")))
        add(Shot("phone-0-camera", tall.first, tall.second, PretendCall.view(0, compact = true).copy(title = "Sam Rivera")))
        // Half a page: the stage beside a panel on a phone on its side, and over one on a small upright phone.
        add(Shot("half-1", 422, 390, PretendCall.view(1, compact = true)))
        add(Shot("half-4", 422, 390, PretendCall.view(4, compact = true)))
        add(Shot("half-1-low", 360, 288, PretendCall.view(1, compact = true, voice = true)))
        // Too low for everything: the words under the controls go, then the line with the pages, then the notice waits.
        val told = said.copy(act = StageAct("btn_call_camera_retry", "Try again", note = "Video call · Ring them") {})
        add(Shot("low-1-notice", 360, 288, PretendCall.view(1, compact = true).copy(notices = listOf(told, past), unread = 3)))
        add(Shot("low-9-notice", 360, 288, PretendCall.view(9, compact = true).copy(notices = listOf(told, past), arrangement = Arrangement.EVERYONE), lowest = true))
        add(Shot("low-9", 390, 380, PretendCall.view(9, compact = true).copy(arrangement = Arrangement.EVERYONE)))
        add(Shot("low-9-share", 390, 380, PretendCall.view(9, compact = true).copy(shares = slide)))
        add(Shot("low-1-keyboard", 360, 171, PretendCall.view(1, compact = true).copy(notices = listOf(told, past), unread = 12)))
        add(Shot("low-4-keyboard-text200", 390, 245, PretendCall.view(4, compact = true).copy(notices = listOf(told)), font = 2f, lowest = true))
        add(Shot("desk-9-rtl", desk.first, desk.second, PretendCall.view(9).copy(notices = listOf(said)), rtl = true, ground = Ground.INSTRUMENT))
        add(Shot("phone-34-rtl", tall.first, tall.second, PretendCall.view(34, compact = true).copy(arrangement = Arrangement.EVERYONE), rtl = true))
    }

    @Test
    fun everyStageHasItsControlsAndNobodyIsCutOff() {
        // Every picture is drawn and judged, so one run names all that is wrong.
        val wrong = mutableListOf<String>()
        fun check(ok: Boolean, says: String) { if (!ok) wrong += says }
        val out = System.getenv("CIRIS_CALL_PREVIEW")?.let { File(it) }
        for (s in shots) {
            FirstRunKit.registered.clear()
            var root: Any? = null
            PageThread.run {
                FirstRunKit.Scene(s.w, s.h, 1f, s.font) {
                    root = currentComposer.applier.current
                    FirstRunKit.Themed(ground = s.ground) {
                        CompositionLocalProvider(LocalLayoutDirection provides if (s.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                            CallStage(s.view, StageActs(), stop = { StopEverything({}, compact = s.view.compact) })
                        }
                    }
                }
            }.use { scene ->
                // The rooms of the top line, the notice and the controls are measured first, and the tiles follow a few frames later.
                val image = PageThread.run { scene.frames(8) }
                if (out != null) FirstRunKit.writePng(image, File(out, "${s.name}.png"))
                val tags = FirstRunKit.registered.toMap()
                for (t in listOf("btn_call_mute", "btn_call_people", "btn_call_chat", "btn_call_more", "btn_call_leave", "btn_call_back_in_call", "txt_call_save_state", NavTags.STOP_TAG)) {
                    val b = tags[t]
                    if (b == null) { wrong += "${s.name}: $t is not drawn"; continue }
                    check(b.x >= 0 && b.y >= 0 && b.x + b.w <= s.w && b.y + b.h <= s.h, "${s.name}: $t at $b is off a ${s.w}x${s.h} page")
                }
                for ((t, b) in tags) if (t.startsWith("btn_call_")) check(b.w >= 48 && b.h >= 48, "${s.name}: $t is $b, too small to press")
                overEachOther().forEach { wrong += "${s.name}: $it" }
                drawnNodes(root!!).cut().forEach { wrong += "${s.name}: $it" }
                // On a page too low for a row of pictures there is none, and beside a shared screen on a low one the others are in "+9".
                check(tags.keys.any { it.startsWith("row_call_tile.") || it == "btn_call_people_rest" } || s.view.others.isEmpty() || s.lowest, "${s.name}: nobody has a tile")
                if (s.lowest) check(tags.keys.none { it.startsWith("row_call_tile.") }, "${s.name}: a row of pictures too low to press")
            }
        }
        assertTrue(wrong.isEmpty(), wrong.joinToString("\n"))
    }
}
