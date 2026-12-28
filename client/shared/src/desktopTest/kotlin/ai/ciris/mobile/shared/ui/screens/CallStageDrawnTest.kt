package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.Screen
import ai.ciris.mobile.shared.ShellDestination
import ai.ciris.mobile.shared.calls.CallAlert
import ai.ciris.mobile.shared.calls.CallRefusal
import ai.ciris.mobile.shared.calls.LeaveReason
import ai.ciris.mobile.shared.calls.media.VideoKind
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.tag
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.ImageComposeScene
import ai.ciris.mobile.shared.ui.primitives.PageThread
import ai.ciris.mobile.shared.ui.primitives.PlateButton
import ai.ciris.mobile.shared.ui.screens.CallPageRig.Companion.en
import ai.ciris.mobile.shared.ui.theme.PaperTokens
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.CompletableDeferred
import org.jetbrains.skia.Bitmap
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **A call that goes on, performed** (CSD-134 §2.8): what the stage says of it, one line and one notice at a time, and
 * what each control does. The page, the bar and the held call are the real ones; the node answers what the test says
 * ([CallPageRig]). How it looks is [CallStagePreviewTest]'s; before and after a call is [CallPageDrawnTest]'s.
 */
class CallStageDrawnTest {
    @BeforeTest fun arm() = FirstRunKit.arm()
    @AfterTest fun disarm() = FirstRunKit.disarm()

    private fun on(rig: CallPageRig, run: CallPageRig.() -> Unit) = rig.use { it.run() }

    // ── the line under the name ──────────────────────────────────────────

    // csd-case: CSD-134 call.phase=in_call
    @Test fun theLineUnderTheNameSaysOneThingAtATime() = on(CallPageRig()) {
        press("btn_call_voice")
        assertEquals("txt_call_connecting" to en("mobile.claim_node_connecting"), line())
        say(PretendNode.ringing("sam" to "ringing"))
        assertEquals("row_call_rung.sam" to en("mobile.call_rung_ringing", "who" to "Sam Rivera"), line())
        say(PretendNode.READY)
        assertEquals("row_call_rung.sam", line().first, "nobody is there yet, so nothing else is to be said")
        say(PretendNode.declined("sam"))
        assertEquals("row_call_rung.sam" to en("mobile.call_rung_declined", "who" to "Sam Rivera"), line())
        say("""{"type":"no_answer","why":"declined"}""")
        assertEquals("txt_call_no_answer" to en("mobile.call_no_answer_declined"), line())
        // They came after all: the time runs from now on, and nothing of the ring is left.
        say(PretendNode.joined("sam"), PretendNode.legUp("sam"))
        assertEquals("txt_call_clock", line().first)
        later(61_000)
        assertEquals("1:01", line().second)
        say(PretendNode.legDown("sam"))
        assertEquals("txt_call_tile_reconnecting.sam" to en("mobile.call_tile_reconnecting"), line())
        say(PretendNode.legUp("sam"), PretendNode.joined("ada"))
        assertEquals("1:01 · " + en("mobile.community_chat_room", "count" to "3"), line().second)
        // Several people: who is being connected again is said on their own tile, and the time goes on.
        say(PretendNode.legDown("sam"))
        assertEquals("link_closed", value("txt_call_tile_reconnecting.sam"))
        assertEquals("1:01", value("txt_call_clock"))
    }

    @Test fun aCallThatReachesNobodySaysSoOnceItHasHadItsTime() = on(CallPageRig { onJoin = { PretendNode.answer("sam") } }) {
        press("btn_call_voice")
        assertEquals("txt_call_connecting", line().first)
        later(19_000)
        assertEquals("txt_call_connecting", line().first)
        later(2_000)
        assertEquals("txt_call_not_reached" to en("mobile.call_not_reached"), line())
        say(PretendNode.READY)
        assertEquals("txt_call_clock", line().first)
    }

    @Test fun waitingToBeLetInIsSaidBeforeAnythingElse() = on(CallPageRig()) {
        talk("sam")
        say("""{"type":"call_waiting","cause":"key"}""")
        assertEquals("txt_call_waiting" to en("mobile.call_waiting"), line())
        say("""{"type":"call_started"}""")
        assertEquals("txt_call_clock", line().first)
    }

    // ── the notice ───────────────────────────────────────────────────────

    @Test fun oneNoticeStandsOnTheStageInItsOrderAndTheRestAreInMore() = on(CallPageRig()) {
        talk("sam", "ada")
        assertEquals(emptySet(), these("btn_call_more_notices"))
        say(PretendNode.left("ada"))
        assertEquals(en("mobile.call_member_left", "who" to "Ada Lin"), words("row_call_departed.ada"))
        say("""{"type":"member_must_update","member":"bo","node":"bo-node","person":"bo-fed"}""", """{"type":"stranded"}""")
        // What does not work comes first, then what is good to know, then what is past.
        assertTrue(words("txt_call_stranded").startsWith(en("mobile.call_cannot_reach_others")), words("txt_call_stranded"))
        assertEquals("2", value("btn_call_more_notices"))
        assertEquals(en("mobile.call_more_notices", "count" to "2"), words("btn_call_more_notices"))
        assertEquals(emptySet(), these("txt_call_must_update.", "row_call_departed."), "one at a time")
        press("btn_call_more_notices")
        assertTrue(has("card_call_more_sheet"))
        assertEquals(en("mobile.call_member_must_update", "name" to "Bo Nakamura"), words("txt_call_must_update.bo"))
        assertEquals(en("mobile.call_member_left", "who" to "Ada Lin"), words("row_call_departed.ada"))
        assertTrue(FirstRunKit.registered.getValue("txt_call_must_update.bo").y < FirstRunKit.registered.getValue("row_call_departed.ada").y, "in the same order")
        assertFalse(has("btn_call_more_notices"), "they are here: there is nothing to open")
        press("btn_call_panel_close")
        // The first is over: the next one takes its place, and one fewer is left.
        say(PretendNode.legUp("sam"))
        assertFalse(has("txt_call_stranded"))
        assertTrue(words("txt_call_must_update.bo").startsWith(en("mobile.call_member_must_update", "name" to "Bo Nakamura")))
        assertEquals("1", value("btn_call_more_notices"))
    }

    private fun inCall(mine: List<String>, vararg others: String) = """{"type":"in_call","me":{"node":"me-node","room_key":"me","other_devices":[${mine.joinToString(",") { "\"$it\"" }}]},""" +
        """"people":[${others.joinToString(",") { """{"room_key":"$it","person":"$it-fed","nodes":["$it-node"],"connected":true}""" }}]}"""
    private fun older(node: String, older: Boolean = true) = """{"type":"member_older","member":"x","node":"$node","older":$older,"what":["joins_out_of_turn"]}"""

    /** Whose CIRIS is too old for a call of three: one line, by name, and what the reader can change themselves first (§2.7). */
    @Test fun whoseCirisIsTooOldIsOneLineWithNames() = on(CallPageRig(title = "Garden club", roomPeople = 6)) {
        talk("sam")
        fun says(key: String, vararg names: Pair<String, String>) = assertEquals(en("mobile.call_older_$key", *names), words("txt_call_older_device"))
        say(inCall(emptyList(), "sam"), older("sam-node"))
        assertFalse(has("txt_call_older_device"), "two devices")
        say(PretendNode.joined("ada"), inCall(emptyList(), "sam", "ada"))
        says("one", "name" to "Sam Rivera")
        assertEquals("own=false people=1", value("txt_call_older_device"))
        say(older("ada-node"))
        says("two", "name" to "Ada Lin", "other" to "Sam Rivera")
        say(PretendNode.joined("bo"), inCall(listOf("me-2"), "sam", "ada", "bo"), older("bo-node"))
        says("many")
        say(older("me-2"))
        says("own_and_others")
        for (n in listOf("sam", "ada", "bo")) say(older("$n-node", older = false))
        says("own")
        assertFalse(listOf("btn_call_older", "row_call_older").any { b -> these(b).isNotEmpty() }, "there is nothing to press")
        say(older("me-2", older = false))
        assertFalse(has("txt_call_older_device"))
    }

    /** On the smallest phone, with the text twice as large, on its side, and behind a line that comes first: it covers no control and can be read whole. */
    @Test fun itIsReachedOnASmallPhoneAndCoversNoControl() {
        for ((window, font) in listOf(CallWindow.SMALL to 1f, CallWindow.SMALL to 2f, CallWindow.FLAT to 1f)) on(CallPageRig(window, title = "Garden club", roomPeople = 6, font = font)) {
            talk("sam", "ada")
            say(inCall(listOf("me-2"), "sam", "ada"), older("sam-node"), older("me-2"))
            assertEquals(emptyList(), overEachOther(), "$window $font")
            if (!has("txt_call_older_device")) press("btn_call_more")
            assertEquals(en("mobile.call_older_own_and_others"), words("txt_call_older_device"), "$window $font")
        }
        on(CallPageRig(CallWindow.SMALL, title = "Garden club", roomPeople = 6)) {
            talk("sam", "ada")
            say(inCall(emptyList(), "sam", "ada"), older("sam-node"), """{"type":"stranded"}""")
            assertFalse(has("txt_call_older_device"), "what doesn't work comes first")
            press("btn_call_more_notices")
            assertEquals(en("mobile.call_older_one", "name" to "Sam Rivera"), words("txt_call_older_device"))
            assertEquals(emptyList(), overEachOther())
        }
    }

    @Test fun rejoinUnderTheLineSaysWhatItSendsAndIsOneLeaveAndOneJoin() = on(CallPageRig()) {
        talk("sam", video = true)
        say("""{"type":"stranded"}""")
        val sends = "${en("mobile.call_video")} · ${en("mobile.call_alert_ring")}"
        assertTrue(words("btn_call_rejoin_stranded").contains(en("mobile.call_rejoin")))
        assertTrue(words("txt_call_stranded").contains(sends), "what the press sends stands beside it: ${words("txt_call_stranded")}")
        pressTwice("btn_call_rejoin_stranded")
        assertEquals(listOf(LeaveReason.LEFT), node.leaves)
        assertEquals(List(2) { PretendNode.Join(video = true, alert = CallAlert.RING) }, node.joins)
        assertEquals("populated", value("state_call_join"))
        assertFalse(has("txt_call_stranded"))
    }

    @Test fun peopleAreNamedInWhatIsSaidOfThemAndNoKeyIsShown() = on(CallPageRig()) {
        talk("sam", "zz9placeholderkey")
        // Nobody this device knows: the contacts are read again, once, and the tile says a piece of the key until then.
        assertEquals(1, unnamed)
        names = names + ("zz9placeholderkey-fed" to "Zoe Zeller"); frames()
        assertTrue("Zoe Zeller" in words("btn_call_pin.zz9placeholderkey"), words("btn_call_pin.zz9placeholderkey"))
        say(PretendNode.left("zz9placeholderkey", "lost"), PretendNode.left("zz9placeholderkey"))
        assertEquals(en("mobile.call_member_left", "who" to "Zoe Zeller"), words("row_call_departed.zz9placeholderkey"))
        assertEquals(1, unnamed, "the contacts are read once for a person")
        assertFalse("zz9" in page(), page())
    }

    /** Of someone who is not in the call there is no tile: a sentence about them has a name in it, or "Someone in this room" (§2.7). */
    @Test fun whoCannotComeIsSaidByNameOrAsSomeoneAndNeverByAKey() = on(CallPageRig(title = "Garden club", roomPeople = 6)) {
        talk("sam")
        say("""{"type":"member_must_update","member":"zz9placeholderkey","node":"zz9placeholderkey-node","person":"zz9placeholderkey-fed"}""")
        assertEquals(1, unnamed, "the node says who it is, so the contacts are read again for them")
        fun update(who: String) = en("mobile.call_member_must_update", "name" to who)
        assertEquals(update(en("mobile.call_someone")), words("txt_call_must_update.zz9placeholderkey"))
        names = names + ("zz9placeholderkey-fed" to "Zoe Zeller"); frames()
        assertEquals(update("Zoe Zeller"), words("txt_call_must_update.zz9placeholderkey"))
        // Where the node knows no person there is nobody to look up.
        say("""{"type":"member_in_other_call","member":null,"node":"zz9device"}""", """{"type":"member_waits","member":"zz9nobody","cause":"device_not_seated"}""")
        press("btn_call_more_notices")
        assertEquals(en("mobile.call_rung_busy", "who" to en("mobile.call_someone")), words("txt_call_in_other_call.zz9device"))
        assertEquals(en("mobile.call_member_waits", "name" to en("mobile.call_someone")), words("txt_call_member_waits.zz9nobody"))
        assertEquals(1, unnamed)
        assertFalse("zz9" in page(), page())
    }

    @Test fun thatSomeoneIsInAnotherCallIsSaidOnce() = on(CallPageRig()) {
        talk()
        say(PretendNode.ringing("sam" to "busy"), """{"type":"member_in_other_call","member":"sam","node":"sam-node","person":"sam-fed"}""")
        val busy = en("mobile.call_rung_busy", "who" to "Sam Rivera")
        assertEquals("row_call_rung.sam" to busy, line())
        assertEquals(1, said().count { busy in it }, page())
        // Somebody else came: the line is the time's now, and the same is in People.
        say(PretendNode.joined("ada"))
        press("btn_call_people")
        assertEquals(1, said().count { busy in it }, page())
    }

    @Test fun whoFillsThePageIsNamedOnItWhereTheTopLineSaysAnotherName() {
        on(CallPageRig(title = "Garden club", roomPeople = 5)) {
            talk()
            assertEquals(0, said().count { it == en("mobile.call_you") }, "there is nothing of oneself to see, so nothing to name")
            say(PretendNode.joined("sam"))
            assertEquals(1, said().count { it == "Sam Rivera" }, page())
            assertEquals(1, said().count { it == "Garden club" }, page())
        }
        // The top line names a pair's other person already.
        on(CallPageRig()) {
            talk("sam")
            assertEquals(1, said().count { it == "Sam Rivera" }, page())
        }
    }

    // ── muted ────────────────────────────────────────────────────────────

    @Test fun speakingIntoAMutedMicrophoneIsSaidWithTheWayOutOfIt() = on(CallPageRig()) {
        talk("sam")
        speak(1_500)
        assertFalse(has("txt_call_talking_muted"), "nothing is muted")
        press("btn_call_mute")
        assertEquals(en("mobile.call_unmute"), words("btn_call_mute"))
        silence(2_000)
        assertFalse(has("txt_call_talking_muted"), "a quiet room says nothing")
        speak(400)
        assertFalse(has("txt_call_talking_muted"), "a cough is not speech")
        speak(1_200)
        assertTrue(words("txt_call_talking_muted").startsWith(en("mobile.call_talking_muted")), words("txt_call_talking_muted"))
        press("btn_call_unmute")
        assertFalse(has("txt_call_talking_muted"))
        assertEquals(en("mobile.call_mute"), words("btn_call_mute"))
    }

    @Test fun muteAndTheCameraStandTheSameOnTheStageAndOnTheBar() {
        on(CallPageRig()) {
            talk("sam", video = true)
            press("btn_call_mute"); press("btn_call_camera")
            assertEquals(en("mobile.call_video_start"), words("btn_call_camera"))
            press("btn_call_back_in_call")
            assertEquals(en("mobile.call_unmute"), words("btn_call_bar_mute"))
            assertEquals(en("mobile.call_video_start"), words("btn_call_bar_camera"))
            press("btn_call_bar_mute"); press("btn_call_bar_camera")
            assertEquals(en("mobile.call_mute"), words("btn_call_bar_mute"))
            press("btn_call_bar_return")
            assertEquals(en("mobile.call_mute"), words("btn_call_mute"))
            assertEquals(en("mobile.call_video_stop"), words("btn_call_camera"))
        }
        // A voice call has no camera to turn on, here or there.
        on(CallPageRig()) {
            talk("sam")
            assertFalse(has("btn_call_camera"))
            press("btn_call_back_in_call")
            assertTrue(has("btn_call_bar_mute"))
            assertFalse(has("btn_call_bar_camera"))
        }
    }

    // ── sharing ──────────────────────────────────────────────────────────

    // csd-case: CSD-134 share_start=done
    @Test fun whatIsSharedIsSaidOnTheTopLineAndOnTheBarUntilItIsStopped() = on(CallPageRig()) {
        talk("sam", video = true)
        press("btn_call_share")
        assertEquals("beside", value("card_call_share_sheet"))
        assertEquals("Notes", words("btn_call_share_pick_window_7"))
        assertEquals(0, node.shares, "nothing is shared before it is chosen")
        pressTwice("btn_call_share_pick_window_7")
        assertEquals(listOf<String?>("window_7"), (picker as PretendPicker).picked, "one press, one share, of what was pressed")
        assertEquals(1, node.shares)
        assertFalse(has("card_call_share_sheet"))
        assertEquals("window", value("txt_call_sharing"))
        assertEquals(en("mobile.call_sharing_window"), words("txt_call_sharing"))
        assertFalse(has("btn_call_share"), "one share at a time")
        press("btn_call_back_in_call")
        assertEquals("window", value("txt_call_bar_sharing"))
        assertEquals(en("mobile.call_sharing_window"), words("txt_call_bar_sharing"))
        press("btn_call_bar_share_stop")
        assertEquals(1, node.stops)
        assertEquals(emptySet(), these("txt_call_bar_sharing", "btn_call_bar_share_stop", "txt_call_bar_share_unconfirmed"))
        press("btn_call_bar_return")
        assertFalse(has("txt_call_sharing"))
        assertTrue(has("btn_call_share"))
    }

    /** Why there is no video is one line, always a sentence, and it changes with the node's word while the video stays off. */
    @Test fun whyThereIsNoVideoIsAlwaysASentenceAndOneLine() = on(CallPageRig(title = "Garden club", roomPeople = 6)) {
        talk("sam", "ada", video = true)
        fun says() = words("txt_call_video_limited")
        say(PretendNode.noVideo(2, "call.video_all_must_update"))
        assertEquals(en("mobile.call_video_all_must_update"), says())
        assertFalse(has("btn_call_camera"), "a press would change nothing")
        say(PretendNode.noVideo(3, "call.video_device_limit"))
        assertEquals(en("mobile.call_video_up_to", "count" to "3"), says())
        // One device shows two at most: whose, or that it is old, is not said.
        say(PretendNode.noVideo(2, "call.video_device_limit"))
        assertEquals(en("mobile.call_video_device_two"), says())
        say(PretendNode.noVideo(4))
        assertEquals(en("mobile.call_video_up_to", "count" to "4"), says())
        say(PretendNode.noVideo(2))
        assertEquals(en("call.video_two_people_only"), says())
        say(PretendNode.noVideo(4, id = "call.of_tomorrow"))
        assertEquals(en("mobile.call_video_not_taken"), says())
        assertFalse("of_tomorrow" in page(), page())
        press("btn_call_camera")
        assertFalse(has("txt_call_video_limited"), "asked again")
        say("""{"type":"publish_refused","reason":"x","reason_id":"call.of_tomorrow"}""")
        assertEquals(en("mobile.call_video_not_taken"), says())
        // Who has to update is known: their line says it all.
        say(PretendNode.noVideo(2, "call.video_all_must_update"), inCall(emptyList(), "sam", "ada"), older("ada-node"))
        assertEquals(emptySet(), these("txt_call_video_limited"))
        assertEquals(en("mobile.call_older_one", "name" to "Ada Lin") + " " + en("mobile.call_video_off_too"), words("txt_call_older_device"))
        say(PretendNode.VIDEO_AGAIN)
        assertEquals(en("mobile.call_older_one", "name" to "Ada Lin"), words("txt_call_older_device"))
    }

    /** Nobody believes to be sharing still: the mark goes with the node's word, and the page says that the screen isn't shown. */
    @Test fun aShareTheNodeEndsIsSaidAndItsMarkGoes() = on(CallPageRig(title = "Garden club", roomPeople = 6)) {
        talk("sam", video = true)
        fun share() { press("btn_call_share"); press("btn_call_share_pick_screen_1"); assertTrue(has("txt_call_sharing")) }
        share()
        say(PretendNode.noVideo(2, "call.video_all_must_update"))
        assertEquals(emptySet(), these("txt_call_sharing", "btn_call_share_stop"))
        assertEquals(1, node.stops)
        assertEquals(en("mobile.call_share_not_taken"), words("txt_call_share_refused").substringBefore(" " + en("mobile.call_more_notices", "count" to "1")))
        later(8_500)
        assertFalse(has("txt_call_share_refused"))
        assertTrue(has("txt_call_video_limited"))
        say(PretendNode.VIDEO_AGAIN)
        assertFalse(has("txt_call_sharing"), "it does not come back by itself")
        share()
        say(PretendNode.noVideo(3))
        assertFalse(has("txt_call_share_refused"), "this sentence names screen sharing itself")
        assertTrue(has("txt_call_video_limited"))
    }

    @Test fun aRefusedShareWithAReasonOfTomorrowIsASentenceToo() = on(CallPageRig { onShare = { throw CallRefusal("call.of_tomorrow") } }) {
        talk("sam", video = true)
        press("btn_call_share"); press("btn_call_share_pick_screen_1")
        assertEquals(en("mobile.call_share_not_taken"), words("txt_call_share_refused"))
        assertFalse("of_tomorrow" in page(), page())
    }

    /** Three others and two shared screens at once, as when two begin together: on the smallest phone and in Arabic too. */
    @Test fun twoSharedScreensAndThreePeopleHaveTheirPlacesInEveryWindow() {
        val s1 = "a1".repeat(32); val s2 = "b2".repeat(32)
        for (window in CallWindow.entries) for (arabic in listOf(false, true)) on(
            if (arabic) CallPageRig(window, title = "Garden club", roomPeople = 6, rtl = true, language = CallPageRig.language("ar")) else CallPageRig(window, title = "Garden club", roomPeople = 6),
        ) {
            val where = "$window, arabic=$arabic"
            talk("sam", "ada", "bo", video = true)
            say(PretendNode.shares("sam", s1), PretendNode.shares("ada", s2))
            assertTrue(has("btn_call_show_share.$s2"), "$where: ${these("btn_call_")}")
            assertFalse(has("btn_call_show_share.$s1"), "$where: the first is the large one")
            assertEquals(emptyList(), overEachOther(), where)
            assertFalse(has("btn_call_share"), "$where: one at a time")
            press("btn_call_show_share.$s2")
            assertTrue(has("btn_call_show_share.$s1") && !has("btn_call_show_share.$s2"), "$where: picked")
            say(PretendNode.stopsSharing("ada", s2))
            assertEquals(emptySet(), these("btn_call_show_share."), "$where: one is left, and it is large")
            press("btn_call_more")
            assertEquals("other", value("txt_call_share_one"), where)
            if (!arabic) assertEquals(en("mobile.call_share_one_at_a_time", "who" to "Sam Rivera"), words("txt_call_share_one"))
            assertFalse(has("btn_call_share"), where)
            say(PretendNode.stopsSharing("sam", s1))
            assertFalse(has("txt_call_share_one"), where)
        }
    }

    /** Shared and nothing of it sent, as on a slow line: the people are seen, and no empty area stands in front of them. */
    @Test fun aSharedScreenWithoutAPictureGivesItsPlaceBack() {
        val s1 = "a1".repeat(32); val s2 = "b2".repeat(32)
        for (window in listOf(CallWindow.PHONE, CallWindow.DESK)) on(CallPageRig(window, title = "Garden club", roomPeople = 6)) {
            fun placed(who: String) = all().any { it.reads() == en("mobile.call_someones_screen", "who" to who) }
            talk("sam", "ada", "bo", video = true)
            say(PretendNode.shares("sam", s1))
            assertTrue(placed("Sam Rivera"), "$window: it is given the time for its first picture")
            // The large place comes before the tiles; on a phone the sharer's own tile may be behind "+2".
            val read = all().map { it.reads() }.filter { it.isNotBlank() }.toList()
            assertEquals("SR", read.getOrNull(read.indexOf(en("mobile.call_someones_screen", "who" to "Sam Rivera")) - 1), "$window: the initials stand there meanwhile: $read")
            later(5_500); later(500)
            assertFalse(placed("Sam Rivera"), "$window: ${these("btn_call_")}")
            assertEquals(3, these("btn_call_pin.").size, "$window: everyone is seen: ${these("btn_call_pin.")}")
            // Picked, it stays; the other one goes.
            say(PretendNode.stopsSharing("sam", s1), PretendNode.shares("sam", "c3".repeat(32)), PretendNode.shares("ada", s2))
            press("btn_call_show_share.$s2")
            later(5_500); later(500)
            assertTrue(placed("Ada Lin") && !placed("Sam Rivera"), "$window: ${these("btn_call_")}")
        }
    }

    /** Somebody shares and this person wants to see a face: whom they pick is large, also behind "+2", and the screen a press away. */
    @Test fun aPersonIsPickedWhileAScreenIsShared() {
        val s1 = "a1".repeat(32)
        for (window in CallWindow.entries) on(CallPageRig(window, title = "Garden club", roomPeople = 6)) {
            fun shareIsATile() = has("btn_call_show_share.$s1")
            talk("sam", "ada", "bo", video = true)
            say(PretendNode.shares("sam", s1))
            assertFalse(shareIsATile(), "$window: it is large where nobody is picked")
            // By the name in People, which "+2" opens where the strip has no place for everyone.
            press(if (has("btn_call_people_rest")) "btn_call_people_rest" else "btn_call_people")
            press("btn_call_pin_person.bo"); press("btn_call_panel_close")
            assertEquals("bo", call.pinned.value, "$window")
            assertTrue(has("btn_call_unpin") && "Bo Nakamura" in words("btn_call_unpin"), "$window: ${these("btn_call_")}")
            assertTrue(shareIsATile(), "$window: ${these("btn_call_")}")
            assertTrue(en("mobile.call_someones_screen", "who" to "Sam Rivera") in words("btn_call_show_share.$s1"), "$window: with its name")
            assertEquals(emptyList(), overEachOther(), "$window")
            press("btn_call_show_share.$s1")
            assertFalse(shareIsATile() || has("btn_call_unpin"), "$window: large again, and the person is let go")
            // Somebody is picked first, and then it begins: nothing jumps.
            say(PretendNode.stopsSharing("sam", s1)); call.pin("ada"); frames()
            say(PretendNode.shares("sam", s1))
            assertTrue(shareIsATile() && "Ada Lin" in words("btn_call_unpin"), "$window: ${these("btn_call_")}")
            say(PretendNode.left("ada"))
            assertFalse(shareIsATile(), "$window: who was picked has left")
        }
    }

    /** Everyone, chosen: four people and the shared screen at once, on a phone too. */
    @Test fun everyoneShowsTheSharedScreenAndAllThePeople() {
        val s1 = "a1".repeat(32)
        for (window in listOf(CallWindow.PHONE, CallWindow.DESK)) on(CallPageRig(window, title = "Garden club", roomPeople = 6)) {
            talk("sam", "ada", "bo", video = true)
            if (window.phone) press("btn_call_more")
            press("opt_call_layout.everyone")
            if (window.phone) press("btn_call_panel_close")
            say(PretendNode.shares("sam", s1))
            assertEquals(3, these("btn_call_pin.").size, "$window: ${these("btn_call_")}")
            val share = box("btn_call_show_share.$s1")
            for (who in these("btn_call_pin.")) box(who).let { assertTrue(it.y > share.y || it.y == share.y && it.x > share.x, "$window: $who stands before it") }
            assertFalse(has("btn_call_people_rest"), "$window")
            assertEquals(emptyList(), overEachOther(), "$window")
            press("btn_call_show_share.$s1")
            assertFalse(has("btn_call_show_share.$s1"), "$window: large")
        }
    }

    /** With one other person both may share, as ever. */
    @Test fun withOneOtherPersonBothMayShare() = on(CallPageRig()) {
        talk("sam", video = true)
        say(PretendNode.shares("sam", "a1".repeat(32)))
        assertTrue(has("btn_call_share"))
    }

    @Test fun aWholeScreenIsSaidAsThat() = on(CallPageRig()) {
        talk("sam", video = true)
        press("btn_call_share"); press("btn_call_share_pick_screen_1")
        assertEquals("screen", value("txt_call_sharing"))
        assertEquals(en("mobile.call_sharing_screen"), words("txt_call_sharing"))
        press("btn_call_share_stop")
        assertEquals(1, node.stops)
        assertFalse(has("txt_call_sharing"))
    }

    // csd-case: CSD-134 share_start=refused
    @Test fun aRefusedShareSaysWhyAndCanBeStartedAgain() = on(CallPageRig { onShare = { throw CallRefusal("call.share_unavailable", "edge 45: 501") } }) {
        talk("sam", video = true)
        press("btn_call_share"); press("btn_call_share_pick_screen_1")
        assertEquals("call.share_unavailable", value("txt_call_share_refused"))
        assertEquals(en("call.share_unavailable"), words("txt_call_share_refused"))
        assertFalse("501" in page(), page())
        assertFalse(has("txt_call_sharing"))
        node.onShare = { ai.ciris.mobile.shared.calls.CallShareAnswer("cd".repeat(32), 244) }
        press("btn_call_share"); press("btn_call_share_pick_screen_1")
        assertFalse(has("txt_call_share_refused"))
        assertEquals("screen", value("txt_call_sharing"))
        assertEquals(2, node.shares)
    }

    // csd-case: CSD-134 share_start=failed
    @Test fun aShareWithNoAnswerSaysThatItIsNotKnownAndSendsNothing() = on(CallPageRig { onShare = { throw java.io.IOException("HTTP 504") } }) {
        talk("sam", video = true)
        press("btn_call_share"); press("btn_call_share_pick_screen_1")
        assertEquals(en("mobile.call_share_not_known"), words("txt_call_share_not_known"))
        assertFalse(has("txt_call_sharing"))
        assertEquals(1, node.shares, "it is not started again by itself")
        assertTrue(has("btn_call_share"))
    }

    // csd-case: CSD-134 share_stop=failed
    @Test fun aStopWithNoAnswerIsSaidOnTheStageAndOnTheBar() = on(CallPageRig { onStop = { throw java.io.IOException("HTTP 504") } }) {
        talk("sam", video = true)
        press("btn_call_share"); press("btn_call_share_pick_screen_1"); pressTwice("btn_call_share_stop")
        assertFalse(has("txt_call_sharing"), "this device sends nothing any more")
        assertEquals(en("mobile.call_share_stop_unconfirmed"), words("txt_call_share_stop_unconfirmed"))
        assertEquals(1, node.stops)
        press("btn_call_back_in_call")
        assertEquals(en("mobile.call_share_stop_unconfirmed"), words("txt_call_bar_share_unconfirmed"))
    }

    @Test fun onAPhoneShareIsInMoreAndTheSystemAsksWhat() = on(CallPageRig(CallWindow.PHONE)) {
        talk("sam", video = true)
        assertFalse(has("btn_call_share"))
        press("btn_call_more")
        assertEquals("below", value("card_call_more_sheet"))
        press("btn_call_share")
        assertEquals(listOf<String?>(null), (picker as PretendPicker).picked)
        assertEquals("screen", value("txt_call_sharing"))
    }

    @Test fun theSystemIsAskedWhatToShareOnceWhileItsQuestionIsOpen() = on(CallPageRig(CallWindow.PHONE)) {
        val system = picker as PretendPicker
        system.waits = true
        talk("sam", video = true)
        press("btn_call_more"); pressTwice("btn_call_share"); press("btn_call_share")
        assertEquals(1, system.picked.size, "its question is still open")
        system.question!!(null); frames()
        assertEquals(0, node.shares, "they chose nothing")
        assertFalse(has("txt_call_sharing"))
        press("btn_call_share")
        assertEquals(2, system.picked.size, "and can be asked again")
        system.question!!(PretendPicture(VideoKind.SCREEN)); frames()
        assertEquals("screen", value("txt_call_sharing"))
        assertEquals(1, node.shares)
    }

    // ── the chat ─────────────────────────────────────────────────────────

    @Test fun messagesThatCameWhileTheChatIsClosedAreCountedUntilItIsOpened() = on(CallPageRig()) {
        messages = null
        talk("sam")
        assertEquals("", value("btn_call_chat"), "not read yet: nothing is new")
        messages = listOf("m1" to false, "m2" to false); frames()
        assertEquals("", value("btn_call_chat"), "what was there before is not new")
        messages = messages!! + listOf("m3" to false, "mine" to true, "m4" to false); frames()
        assertEquals("2 unread", value("btn_call_chat"), "one's own is not counted")
        assertEquals(en("mobile.call_unread", "count" to "2"), state("btn_call_chat"))
        assertTrue(en("mobile.call_unread", "count" to "2") in readOut())
        // Another page of the app and back: they are still unread.
        onCall = false; frames(); onCall = true; frames()
        assertEquals("2 unread", value("btn_call_chat"))
        press("btn_call_chat")
        assertTrue(has("the_chat"))
        assertEquals("", value("btn_call_chat"))
        messages = messages!! + ("m5" to false); frames()
        assertEquals("", value("btn_call_chat"), "read as it comes")
        press("btn_call_panel_close")
        messages = messages!! + ("m6" to false); frames()
        assertEquals("1 unread", value("btn_call_chat"))
    }

    @Test fun theNumberOnChatIsWholeAndNotCutByItsControl() = on(CallPageRig(CallWindow.PHONE)) {
        messages = emptyList()
        talk("sam")
        messages = List(8) { "m$it" to false }
        val page = Bitmap.makeFromImage(frames())
        val b = box("btn_call_chat")
        val pink = PaperTokens.brand.toArgb()
        val dots = (b.y - 8 until b.y + b.h).flatMap { y -> (b.x - 8 until b.x + b.w + 12).map { x -> x to y } }.filter { (x, y) -> page.getColor(x, y) == pink }
        assertTrue(dots.isNotEmpty(), "there is a number")
        val x = dots.minOf { it.first } to dots.maxOf { it.first }
        val y = dots.minOf { it.second } to dots.maxOf { it.second }
        // An eight is the same on both sides, so the circle round it is too, where nothing cuts it.
        fun upper(right: Boolean) = dots.count { (dx, dy) -> (dx * 2 > x.first + x.second) == right && dy * 2 < y.first + y.second }
        assertTrue(upper(true) > upper(false) * 0.8, "its upper right quarter has ${upper(true)} dots and the left one ${upper(false)}")
    }

    // ── a page too low for everything ────────────────────────────────────

    @Test fun whereTheStageIsTooLowTheWordsUnderTheControlsGoTogetherAndAreStillHeard() = on(CallPageRig(CallWindow.SMALL, language = CallPageRig.language("de"))) {
        val controls = listOf("btn_call_mute", "btn_call_people", "btn_call_chat", "btn_call_more", "btn_call_leave")
        talk("sam")
        val words = controls.associateWith { written(it) }
        assertTrue(words.values.none { it.isBlank() }, "$words")
        press("btn_call_chat")
        keyboard = 260; frames()
        for (c in controls) {
            assertEquals("", written(c), "all of them at once")
            assertEquals(words[c], words(c), "a screen reader hears it all the same")
            assertTrue(box(c).let { it.w >= 48 && it.h >= 48 }, "$c: ${box(c)}")
        }
        assertEquals(1, controls.map { box(it).y }.distinct().size, "in one row")
        assertEquals(emptyList(), overEachOther())
        assertTrue(box("btn_call_mute").y >= box("txt_call_clock").let { it.y + it.h }, "under the top line: ${box("btn_call_mute")}, ${box("txt_call_clock")}")
        press("btn_call_mute")
        assertTrue(call.muted.value, "and they are pressed as before")
        press("btn_call_mute")
        keyboard = 0; frames()
        press("btn_call_panel_close")
        assertEquals(words, controls.associateWith { written(it) }, "with the room they are back")
    }

    @Test fun aNoticeTheStageHasNoRoomForWaitsAndIsInMoreMeanwhile() = on(CallPageRig(CallWindow.SMALL, font = 2f)) {
        talk("sam", "ada")
        say("""{"type":"stranded"}""", PretendNode.left("ada"))
        fun foot(tag: String) = box(tag).let { it.y + it.h }
        assertTrue(foot("txt_call_stranded") <= box("btn_call_mute").y, "on the stage: ${box("txt_call_stranded")}, ${box("btn_call_mute")}")
        assertEquals("1", value("btn_call_more_notices"))
        press("btn_call_more")
        assertFalse(has("btn_call_more_notices"))
        assertTrue(box("txt_call_stranded").y >= box("card_call_more_sheet").y, "in the panel now: ${box("txt_call_stranded")}, ${box("card_call_more_sheet")}")
        assertTrue(words("txt_call_stranded").startsWith(en("mobile.call_cannot_reach_others")))
        assertEquals(emptyList(), overEachOther())
        press("btn_call_panel_close")
        assertTrue(foot("txt_call_stranded") <= box("btn_call_mute").y, "and back on the stage")
        press("btn_call_rejoin_stranded")
        assertEquals(listOf(LeaveReason.LEFT), node.leaves)
        assertEquals(2, node.joins.size)
    }

    @Test fun aWayThatFailedIsSaidOnceInMoreWithWhatIsKnownOfItUnderIt() = on(CallPageRig(height = 1600)) {
        talk("sam", "ada")
        val noPath = { who: String -> """{"type":"media_path_failed","member":"$who","node":"$who-node","person":"$who-fed","cause":"punch_no_answer","retryable":true,"relay":"none_available"}""" }
        say(noPath("ada"), noPath("sam"))
        val onStage = these("row_call_path.").single()
        val other = if (onStage.endsWith(".ada")) "sam" else "ada"
        press("btn_call_more")
        val said = written("row_call_path.$other")
        assertTrue(CALL_NAMES.getValue(other) in said, said)
        assertEquals(1, written("card_call_more_sheet").split(said).size - 1, "once in the panel: ${written("card_call_more_sheet")}")
        // What is known of the one that stands on the stage is here with the sentence it belongs to.
        assertEquals(1, written("card_call_more_sheet").split(said.replace(CALL_NAMES.getValue(other), CALL_NAMES.getValue(onStage.substringAfterLast('.')))).size - 1)
        assertEquals(2, written("card_call_more_sheet").split("cause=punch_no_answer").size - 1, "the details of both")
    }

    // In Japanese "Everyone" is two letters, and in a narrow font its button was 45 wide.
    @Test fun aButtonIsWideEnoughToPressHoweverShortItsWordIs() {
        on(CallPageRig(language = CallPageRig.language("ja"), font = 0.5f)) {
            talk("sam", "lena")
            for (tag in listOf("opt_call_layout.everyone", "opt_call_layout.focus")) assertTrue(box(tag).w >= 48 && box(tag).h >= 48, "$tag is ${box(tag)}")
        }
        PageThread.run { FirstRunKit.Scene(300, 100, 1f) { FirstRunKit.Themed { PlateButton("i", tag = "btn_call_notice_more", onClick = {}) } } }.use { scene ->
            PageThread.run { scene.frames(4) }
            val b = FirstRunKit.registered.getValue("btn_call_notice_more")
            assertTrue(b.w >= 48 && b.h >= 48, "a notice's act is $b")
        }
    }

    @Test fun aMouseThatRestsOnTheLargePictureDoesNotChangeItsColours() {
        val picture = Bitmap().apply { allocN32Pixels(64, 48); erase(0xFF336699.toInt()) }.asComposeImageBitmap().let { androidx.compose.ui.graphics.painter.BitmapPainter(it) }
        for (arrangement in listOf(ai.ciris.mobile.shared.calls.stage.Arrangement.AUTO, ai.ciris.mobile.shared.calls.stage.Arrangement.FOCUS)) {
            val alone = arrangement == ai.ciris.mobile.shared.calls.stage.Arrangement.AUTO
            val people = listOf("sam", "ada", "bo").take(if (alone) 1 else 3).map { StageFace(it, CALL_NAMES.getValue(it), picture = picture, stream = it) }
            val view = StageView("Garden club", StageStatus("txt_call_clock", "1:05"), saved = "Not saved", self = StageFace("self", "You"), others = people, arrangement = arrangement)
            FirstRunKit.registered.clear()
            val scene = PageThread.run { ImageComposeScene(992, 716, Density(1f)) { FirstRunKit.Themed { CallStage(view, StageActs()) } } }
            var t = 0L
            fun colour(at: Offset): Int = PageThread.run {
                repeat(20) { scene.render(t).close(); t += 16_000_000L }
                val image = scene.render(t)
                Bitmap.makeFromImage(image).getColor(at.x.toInt(), at.y.toInt()).also { image.close() }
            }
            fun moveTo(at: Offset) { PageThread.run { scene.sendPointerEvent(PointerEventType.Move, at) } }
            try {
                val middle = Offset(300f, 340f)
                val before = colour(middle)
                moveTo(middle)
                assertEquals(before, colour(middle), "$arrangement")
                // The same mouse does change what is only a control.
                val corner = FirstRunKit.registered.getValue("btn_call_mute").let { Offset(it.x + 3f, it.y + it.h * 0.6f) }
                val still = colour(corner)
                moveTo(corner)
                assertNotEquals(still, colour(corner), "the page sees the mouse")
            } finally { PageThread.run { scene.close() } }
        }
    }

    // ── the panels ───────────────────────────────────────────────────────

    @Test fun oneOfThePanelsIsOpenAtATimeAndTheCallStaysInView() {
        for (window in CallWindow.entries) on(CallPageRig(window)) {
            talk("sam", "ada", video = true)
            val panels = mapOf("btn_call_people" to "card_call_people_sheet", "btn_call_chat" to "card_call_chat", "btn_call_more" to "card_call_more_sheet") +
                if (window.phone) emptyMap<String, String>() else mapOf("btn_call_share" to "card_call_share_sheet")
            fun open() = these(*panels.values.toTypedArray())
            assertEquals(emptySet(), open(), "nothing is open to begin with")
            for ((control, panel) in panels) {
                press(control)
                assertEquals(setOf(panel), open(), "one at a time")
                assertEquals(if (window in listOf(CallWindow.PHONE, CallWindow.SMALL, CallWindow.SMALLEST)) "below" else "beside", value(panel))
                assertTrue(has("card_call_tiles") && has("btn_call_leave") && has("btn_call_mute"), "the call stays: $tags")
            }
            // The control of the open one closes it, and so does the panel's own close.
            for ((control, panel) in panels) {
                if (panel !in open()) press(control)
                press(control)
                assertEquals(emptySet(), open(), control)
            }
            press("btn_call_people"); press("btn_call_panel_close")
            assertEquals(emptySet(), open())
            assertEquals(emptyList(), (picker as PretendPicker).picked, "to open a list is not to share")
            assertEquals(1, node.joins.size)
        }
    }

    @Test fun onAPhoneOnItsSideTheChatIsBesideTheCallAndHasRoomToBeRead() = on(CallPageRig(CallWindow.FLAT)) {
        talk("sam", "ada")
        press("btn_call_chat")
        val chat = box("the_chat")
        assertTrue(chat.w >= 400 && chat.h >= 300, "$chat")
        assertTrue(box("btn_call_leave").let { it.x + it.w } <= chat.x, "the controls are on the call's half: ${box("btn_call_leave")}, $chat")
    }

    @Test fun aPhonesKeyboardTakesItsRoomFromTheWholePageAndNotFromTheChatAlone() {
        for ((window, high) in listOf(CallWindow.PHONE to 300, CallWindow.SMALL to 260)) on(CallPageRig(window)) {
            talk("sam")
            press("btn_call_chat")
            val closed = box("the_chat")
            keyboard = high; frames()
            val chat = box("the_chat")
            assertTrue(chat.y + chat.h <= window.height - high, "$window: over the keyboard: $chat")
            assertTrue(chat.h >= 140, "$window: what is written stays in sight: $chat")
            assertEquals("below", value("card_call_chat"))
            assertTrue(box("btn_call_leave").let { it.y + it.h } <= box("card_call_chat").y, "$window: the controls stay on the call")
            keyboard = 0; frames()
            assertEquals(closed, box("the_chat"))
        }
    }

    // The name and the close took what the field to write in needs: its line was cut on a phone on its side.
    @Test fun whereTheKeyboardLeavesLittleTheChatHasTheWholePanelAndItsControlClosesIt() = on(CallPageRig(CallWindow.FLAT)) {
        talk("sam")
        press("btn_call_chat")
        assertTrue(has("btn_call_panel_close"))
        keyboard = 190; frames()
        assertFalse(has("btn_call_panel_close"), "there is no room for it")
        assertEquals(box("card_call_chat").let { it.y to it.h }, box("the_chat").let { it.y to it.h }, "the chat has the whole panel")
        assertTrue(box("btn_call_chat").let { it.y + it.h } <= 200, "its control is in sight: ${box("btn_call_chat")}")
        keyboard = 0; frames()
        assertTrue(has("btn_call_panel_close"), "there is room for it again")
        keyboard = 190; frames()
        press("btn_call_chat")
        assertFalse(has("the_chat"), "its control closes it")
        assertTrue(has("call_ready"), "and the call goes on")
    }

    @Test fun theChatPanelsOwnCloseIsWhatTheChatIsGiven() = on(
        CallPageRig(chat = { close -> TextButton(onClick = close, modifier = Modifier.testable("the_close")) { Text("x") } }),
    ) {
        talk("sam")
        press("btn_call_chat"); press("the_close")
        assertFalse(has("card_call_chat"))
    }

    // ── who is large ─────────────────────────────────────────────────────

    @Test fun aPressOnAPersonGivesThatPersonTheLargePlace() = on(CallPageRig()) {
        talk("sam", "ada", "bo", "cleo")
        assertNull(value("txt_call_pinned"))
        assertFalse(has("txt_call_pinned"))
        press("btn_call_pin.bo")
        assertEquals("bo", call.pinned.value)
        assertTrue(has("txt_call_pinned") && has("btn_call_unpin"))
        assertTrue("Bo Nakamura" in words("btn_call_unpin"), "the one that is let go is the one that was picked: ${words("btn_call_unpin")}")
        press("btn_call_unpin")
        assertNull(call.pinned.value)
        // The same from the list, where the name is what is pressed.
        press("btn_call_people")
        assertTrue("Cleo Adebayo" in words("btn_call_pin_person.cleo"))
        press("btn_call_pin_person.cleo")
        assertEquals("cleo", call.pinned.value)
        assertEquals(true, picked("btn_call_pin_person.cleo"))
        press("btn_call_pin_person.sam")
        assertEquals("sam", call.pinned.value, "one at a time")
        assertEquals(false, picked("btn_call_pin_person.cleo"))
        press("btn_call_pin_person.sam")
        assertNull(call.pinned.value)
    }

    @Test fun everyoneOrFocusIsTheirChoiceAndNeitherIsOnUntilThen() = on(CallPageRig()) {
        talk("sam", "ada", "bo")
        assertEquals("auto", value("opt_call_layout"))
        assertEquals(listOf(false, false), listOf(picked("opt_call_layout.everyone"), picked("opt_call_layout.focus")))
        press("btn_call_pin.bo")
        press("opt_call_layout.everyone")
        assertEquals("everyone", value("opt_call_layout"))
        assertNull(call.pinned.value, "to see everyone is to let go of the one")
        press("opt_call_layout.focus")
        assertEquals(listOf(false, true), listOf(picked("opt_call_layout.everyone"), picked("opt_call_layout.focus")))
    }

    @Test fun morePeopleThanFitStandOnPagesThatTheArrowKeysTurn() {
        val many = CALL_NAMES.keys.toTypedArray()
        for (rtl in listOf(false, true)) on(CallPageRig(CallWindow.PHONE, rtl = rtl)) {
            talk(*many)
            press("btn_call_more"); press("opt_call_layout.everyone"); press("btn_call_panel_close")
            val pages = value("txt_call_pages")!!.substringAfter('/').toInt()
            assertTrue(pages > 1, "twelve people on a phone")
            fun at() = value("txt_call_pages")!!.substringBefore('/').toInt()
            assertEquals(1, at())
            val first = these("row_call_tile.")
            press("btn_call_page_next")
            assertEquals(2, at())
            assertTrue(these("row_call_tile.").intersect(first).isEmpty(), "other people: ${these("row_call_tile.")}")
            press("btn_call_page_back")
            assertEquals(1, at())
            // The key that points the way one reads turns forward.
            key(if (rtl) Key.DirectionLeft else Key.DirectionRight)
            assertEquals(2, at())
            key(if (rtl) Key.DirectionRight else Key.DirectionLeft)
            assertEquals(1, at())
        }
    }

    // ── the pages around it ──────────────────────────────────────────────

    @Test fun theStageIsThePageAndTheStopOfEveryPageStandsOnItOnce() {
        for (window in CallWindow.entries) on(CallPageRig(window)) {
            assertTrue(has("shell_card_header") && has("btn_nav_back"), "before the call the page is in the shell's frame")
            talk("sam")
            assertEquals(emptySet(), these("shell_card_header", "btn_nav_back"), "$window: the shell's own back is not beside the stage's")
            assertEquals(window == CallWindow.DESK, has(ShellDestination.CHATS.tag), "$window: only the rail is beside a call")
            press("btn_stop_everything")
            assertEquals(1, stops)
            assertEquals(emptyList<LeaveReason>(), node.leaves, "the stop is not Leave")
        }
    }

    @Test fun theCallBarStandsAboveAPhonesNavigationAndAcrossTheTopOfAWindowAndOfAChat() {
        on(CallPageRig(CallWindow.PHONE)) {
            talk("sam"); press("btn_call_back_in_call")
            // In a chat the composer has the bottom edge, and a keyboard over it.
            assertTrue(box("card_call_bar").y - box("shell_card_header").let { it.y + it.h } in 0..8, "under the chat's name: ${box("card_call_bar")}, ${box("shell_card_header")}")
            assertTrue(box("card_call_bar").let { it.y + it.h } <= box("the_room").y)
            away = Screen.Contacts; frames()
            val bar = box("card_call_bar")
            assertTrue(bar.y + bar.h <= box(ShellDestination.PEOPLE.tag).y, "above the navigation: $bar, ${box(ShellDestination.PEOPLE.tag)}")
            assertTrue(box("the_room").let { it.y + it.h } <= bar.y, "beside the page and not over it")
        }
        on(CallPageRig()) {
            talk("sam"); press("btn_call_back_in_call")
            away = Screen.Contacts; frames()
            assertTrue(box("card_call_bar").let { it.y + it.h } <= box("the_room").y)
        }
    }

    // ── ending it from elsewhere ─────────────────────────────────────────

    @Test fun aCallThatEndsWhileAnotherPageIsOpenTakesTheBarWithIt() = on(CallPageRig()) {
        talk("sam")
        press("btn_call_back_in_call")
        assertTrue(has("card_call_bar"))
        say(PretendNode.ended("removed", "call.end.removed"))
        assertFalse(has("card_call_bar"))
        assertTrue(node.leaves.isEmpty(), "the node ended it: it is told nothing")
    }

    @Test fun rejoinWaitsForTheAnswerToTheLeave() {
        val left = CompletableDeferred<Unit>()
        on(CallPageRig { onLeave = { left.await() } }) {
            talk("sam")
            say("""{"type":"stranded"}""")
            press("btn_call_rejoin_stranded")
            assertEquals(1, node.joins.size, "the leave goes first, and is answered first")
            assertEquals("loading", value("state_call_join"))
            left.complete(Unit); frames()
            assertEquals(2, node.joins.size)
        }
    }
}
