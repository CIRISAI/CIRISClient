package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.calls.CallAlert
import ai.ciris.mobile.shared.calls.CallRefusal
import ai.ciris.mobile.shared.calls.LeaveReason
import ai.ciris.mobile.shared.calls.ReachMember
import ai.ciris.mobile.shared.calls.media.H264Download
import ai.ciris.mobile.shared.calls.media.MediaOpenFailure
import ai.ciris.mobile.shared.platform.CallKind
import ai.ciris.mobile.shared.platform.MediaAccess
import ai.ciris.mobile.shared.platform.MediaSource
import ai.ciris.mobile.shared.platform.MediaUnavailable
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.CallPageRig.Companion.en
import kotlinx.coroutines.CompletableDeferred
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * **A call's page, performed** (CSD-134): before it, on the way into it, and after it. The page is the real one, drawn
 * against a node that answers what the test says ([PretendNode]); a press is a pointer where the control stands, and
 * what is compared is the words a person reads. The call itself is [CallStageDrawnTest]'s.
 */
class CallPageDrawnTest {
    @BeforeTest fun arm() = FirstRunKit.arm()
    @AfterTest fun disarm() = FirstRunKit.disarm()

    private fun on(rig: CallPageRig, run: CallPageRig.() -> Unit) = rig.use { it.run() }

    private fun reach(who: String, now: Boolean?, ago: Long?, state: String?) = ReachMember("$who-fed", listOf("$who-node"), false, ago, now, state)

    // ── before a call ────────────────────────────────────────────────────

    // csd-case: CSD-134 reach=ok
    @Test fun beforeACallThePageSaysWhoCanBeReachedAsTheNodeAnsweredIt() = on(
        CallPageRig { onReach = { listOf(reach("sam", true, null, "live"), reach("ada", null, 3 * 3_600_000L, "unknown")) } },
    ) {
        assertEquals("idle", value("state_call_devices"))
        assertEquals(setOf("row_call_reach_ada-fed", "row_call_reach_sam-fed"), these("row_call_reach_"))
        assertEquals(en("mobile.call_reach_now", "who" to "Sam Rivera"), words("row_call_reach_sam-fed"))
        assertEquals("live", value("row_call_reach_sam-fed"))
        assertEquals(en("mobile.call_reach_heard_hours", "who" to "Ada Lin", "n" to "3"), words("row_call_reach_ada-fed"))
        assertTrue(has("btn_call_voice") && has("btn_call_video"))
        assertEquals(1, node.reads, "read once when the page opens")
        assertTrue(node.joins.isEmpty() && devices.askedMicrophone == 0, "nothing is asked for before the person chooses")
    }

    // csd-case: CSD-134 reach=failed
    @Test fun aReadThatFailedSaysNothingOfAnybodyAndACallCanStillBeMade() = on(
        CallPageRig { onReach = { throw IllegalStateException("HTTP 502") } },
    ) {
        assertEquals(emptySet(), these("row_call_reach_"))
        assertFalse("502" in page(), "no raw error: ${page()}")
        press("btn_call_voice")
        assertEquals(listOf(PretendNode.Join(video = false, alert = CallAlert.RING)), node.joins)
    }

    @Test fun theNameStandsOnceAndTheTwoWaysToCallAreInSightInEveryWindow() {
        for (window in CallWindow.entries) on(CallPageRig(window)) {
            assertEquals(1, said().count { it == "Sam Rivera" }, "$window: ${page()}")
            for (tag in listOf("btn_call_voice", "btn_call_video")) box(tag).let { assertTrue(it.h >= 48 && it.y + it.h <= foot(), "$window: $tag at $it, the page ends at ${foot()}") }
        }
    }

    // csd-case: CSD-134 host=ok
    @Test fun thatACallEndsWithTheAppInTheBackgroundIsSaidOnlyWhereItDoes() {
        on(CallPageRig(CallWindow.PHONE)) { assertEquals(en("mobile.call_ends_away"), words("txt_call_ends_away")) }
        // A computer keeps the call however narrow its window is (CIRISClient#584).
        on(CallPageRig(CallWindow.PHONE, endsAway = false)) { assertFalse(has("txt_call_ends_away")) }
    }

    @Test fun theOthersHearOfItAsTheRowSaysAndTheThreeChoicesAreFoldedUnderIt() {
        on(CallPageRig()) {
            // A pair rings to begin with, and the page says so in one row.
            assertEquals("ring", value("btn_call_alerts"))
            assertEquals(en("mobile.call_alert_ring"), words("btn_call_alerts"))
            assertEquals(emptySet(), these("btn_call_alert_", "opt_call_alert", "txt_call_alert_says"))
            press("btn_call_alerts")
            assertEquals(setOf("btn_call_alert_notify", "btn_call_alert_open", "btn_call_alert_ring"), these("btn_call_alert_"))
            assertFalse(has("btn_call_alerts"))
            press("btn_call_alert_notify")
            assertEquals("notify", value("opt_call_alert"))
            assertEquals(en("mobile.call_alert_notify_says"), words("txt_call_alert_says"))
            press("btn_call_voice")
            assertEquals(listOf(PretendNode.Join(video = false, alert = CallAlert.NOTIFY)), node.joins, "what the row said is what is sent")
        }
        // A bigger room is told, and one press sends that.
        on(CallPageRig(title = "Garden group", roomPeople = 12)) {
            assertEquals(en("mobile.call_alert_notify"), words("btn_call_alerts"))
            press("btn_call_video")
            assertEquals(listOf(PretendNode.Join(video = true, alert = CallAlert.NOTIFY)), node.joins)
        }
        // A node without the choice decides by itself, and the page offers none.
        on(CallPageRig(alertOffered = false)) {
            assertFalse(has("btn_call_alerts"))
            press("btn_call_voice")
            assertEquals(listOf(PretendNode.Join(video = false, alert = null)), node.joins)
        }
    }

    // ── the devices ──────────────────────────────────────────────────────

    // csd-case: CSD-134 access=ok
    @Test fun theDevicesACallNeedsAreAskedForAtThePressAndTheCallIsJoinedOnce() {
        val access = PretendAccess(MediaAccess.Askable, MediaAccess.Askable)
        on(CallPageRig(access = access)) {
            assertEquals(emptyList<MediaSource>(), access.asked)
            pressTwice("btn_call_video")
            assertEquals(listOf(MediaSource.MICROPHONE, MediaSource.CAMERA), access.asked)
            assertEquals(listOf(PretendNode.Join(video = true, alert = CallAlert.RING)), node.joins, "two quick presses are one call")
            assertEquals("populated", value("state_call_devices"))
            assertEquals("video", value("call_ready"))
        }
    }

    @Test fun whileTheSystemAsksThePageSaysForWhat() {
        val access = PretendAccess(MediaAccess.Askable, MediaAccess.Askable, said = null)
        on(CallPageRig(access = access)) {
            press("btn_call_video")
            assertEquals("loading", value("state_call_devices"))
            assertEquals(en("mobile.call_asking_microphone"), words("call_asking"))
            assertTrue(node.joins.isEmpty())
        }
    }

    @Test fun withoutTheMicrophoneNobodyIsCalledAndItCanBeTriedAgain() {
        val access = PretendAccess(MediaAccess.Denied)
        on(CallPageRig(access = access)) {
            press("btn_call_voice")
            assertEquals("refused", value("state_call_devices"))
            assertEquals(en("mobile.call_microphone_denied"), words("call_microphone_denied"))
            assertTrue(node.joins.isEmpty())
            press("btn_call_try_again")
            assertEquals("idle", value("state_call_devices"))
            access.microphone = MediaAccess.Granted
            press("btn_call_voice")
            assertEquals(1, node.joins.size)
        }
    }

    // csd-case: CSD-134 access=failed
    @Test fun whereADeviceCannotBeAskedForThePageSaysSoAndGoesBackToTheChat() {
        for ((why, key, stands) in listOf(
            Triple(MediaUnavailable.PLATFORM, "mobile.call_unavailable_platform", "error"),
            Triple(MediaUnavailable.NO_DEVICE, "mobile.call_unavailable_no_device", "not_on_this_node"),
        )) on(CallPageRig(access = PretendAccess(MediaAccess.Unavailable(why)))) {
            press("btn_call_video")
            assertEquals(stands, value("state_call_devices"))
            assertEquals(en(key), words("call_unavailable"))
            assertEquals(emptySet(), these("btn_call_voice", "btn_call_video", "btn_call_try_again"), "nothing that cannot work is offered")
            press("btn_call_to_chat")
            assertTrue(has("the_room") && node.joins.isEmpty())
        }
    }

    @Test fun aVideoCallWhoseCameraWasRefusedGoesOnAsAVoiceCallAndSaysSo() = on(CallPageRig(access = PretendAccess(camera = MediaAccess.Denied))) {
        talk("sam", video = true)
        assertEquals(listOf(PretendNode.Join(video = false, alert = CallAlert.RING)), node.joins)
        assertEquals("voice", value("call_ready"))
        assertEquals(en("mobile.call_audio_only"), words("txt_call_audio_only"))
        assertEquals(0, devices.askedCamera)
        assertFalse(has("btn_call_camera"), "there is no camera to turn on or off")
    }

    @Test fun answeringARingGoesStraightInAndAlertsNobody() = on(CallPageRig(answer = CallKind.VIDEO) { onJoin = { PretendNode.answer("sam") } }) {
        assertEquals(listOf(PretendNode.Join(video = true, alert = null)), node.joins)
        assertEquals("populated", value("state_call_join"))
    }

    // ── the join's answers ───────────────────────────────────────────────

    // csd-case: CSD-134 open_call=done
    // csd-case: CSD-134 call=ok
    @Test fun aCallThatWasJoinedIsTheStageWithNobodyAndThenWithWhoCame() = on(CallPageRig()) {
        press("btn_call_voice")
        assertEquals("empty", value("state_call_join"))
        assertEquals("txt_call_connecting", line().first)
        say(PretendNode.READY)
        assertEquals("state_call_alone" to en("mobile.call_alone"), line())
        assertTrue("Sam Rivera" in page(), "the page is still the room's")
        say(PretendNode.joined("sam"))
        assertEquals("populated", value("state_call_join"))
        assertEquals(setOf("row_call_tile.sam"), these("row_call_tile."))
        assertEquals(1, node.joins.size)
    }

    // csd-case: CSD-134 open_call=refused
    // csd-case: CSD-134 call.phase=refused
    @Test fun aRefusedJoinSaysTheNodesReasonInWordsAndOffersNoCallThatCannotCome() {
        on(CallPageRig { onJoin = { throw CallRefusal("call_room_has_no_key", "room has no key: 409") } }) {
            press("btn_call_voice")
            assertEquals("refused", value("state_call_join"))
            assertEquals("call_room_has_no_key", value("state_call_refused"))
            assertEquals(en("call_room_has_no_key"), words("state_call_refused"))
            assertFalse("409" in page(), "the node's own text is not shown: ${page()}")
            assertEquals(emptySet(), these("btn_call_rejoin", "btn_call_voice", "btn_call_video"))
            press("btn_call_to_chat")
            assertTrue(has("the_room"))
            assertFalse(has("card_call_bar"), "there is no call to go back to")
        }
        on(CallPageRig { onJoin = { throw CallRefusal("call.full", maxPeople = 4) } }) {
            press("btn_call_voice")
            assertEquals(en("call.full", "max_people" to "4"), words("state_call_refused"))
        }
    }

    // csd-case: CSD-134 open_call=failed
    // csd-case: CSD-134 call=failed
    @Test fun aJoinWithNoAnswerIsNotCalledARefusalAndCallAgainSendsWhatItSays() = on(CallPageRig { onJoin = { throw java.io.IOException("HTTP 503 upstream") } }) {
        press("btn_call_alerts"); press("btn_call_alert_open"); press("btn_call_video")
        assertEquals("error", value("state_call_join"))
        assertEquals(en("call.end.not_started"), words("txt_call_not_started"))
        assertFalse(has("state_call_refused") || has("call_not_connecting"), "a node that did not answer refused nothing: $tags")
        assertFalse("503" in page(), page())
        // What the press sends stands under the button before it is pressed (L12).
        assertEquals("${en("mobile.call_video")} · ${en("mobile.call_alert_open")}", words("txt_call_rejoin_sends"))
        node.onJoin = { PretendNode.answer("sam") }
        pressTwice("btn_call_rejoin")
        assertEquals(List(2) { PretendNode.Join(video = true, alert = CallAlert.OPEN) }, node.joins, "one press, one join, the same kind and alert")
        assertEquals("populated", value("state_call_join"))
    }

    @Test fun aNodeWithoutCallsSaysThatAndNothingElse() = on(CallPageRig(withCall = false)) {
        press("btn_call_voice")
        assertEquals(en("mobile.call_not_connecting"), words("call_not_connecting"))
        assertEquals(emptySet(), these("txt_call_not_started", "btn_call_rejoin"))
        press("btn_call_to_chat")
        assertTrue(has("the_room"))
    }

    // ── on the way in ────────────────────────────────────────────────────

    @Test fun leavingOnTheWayInIsOutAtOnceAndTakesTheJoinBackOnce() {
        val answer = CompletableDeferred<Unit>()
        on(CallPageRig { onJoin = { answer.await(); PretendNode.answer("sam") } }) {
            press("btn_call_voice")
            assertEquals("loading", value("state_call_join"))
            assertEquals(en("mobile.call_joining"), words("state_call_connecting"))
            assertEquals(emptySet(), these("btn_call_mute", "btn_call_chat", "btn_call_more"), "nothing that cannot work yet")
            press("btn_call_leave")
            assertTrue(has("the_room"))
            assertFalse(has("card_call_bar"))
            assertEquals(emptyList<LeaveReason>(), node.leaves, "there is no call to leave until the node has answered")
            answer.complete(Unit); frames()
            assertEquals(listOf(LeaveReason.LEFT), node.leaves)
            assertEquals(1, node.joins.size)
            assertEquals(emptySet(), these("card_call_bar", "txt_call_left_unconfirmed"))
        }
    }

    @Test fun goingBackOnTheWayInKeepsTheCallAsTheBarAndTheBarLeadsBackToIt() {
        val answer = CompletableDeferred<Unit>()
        on(CallPageRig { onJoin = { answer.await(); PretendNode.answer("sam") } }) {
            press("btn_call_voice"); press("btn_call_back_in_call")
            assertEquals("joining", value("card_call_bar"))
            assertTrue(en("mobile.call_joining") in words("btn_call_bar_return"))
            assertEquals(emptySet(), these("btn_call_bar_mute", "btn_call_bar_camera"))
            answer.complete(Unit); frames()
            assertEquals("in_call", value("card_call_bar"))
            assertTrue(en("mobile.call_bar_people", "count" to "2") in words("btn_call_bar_return"), words("btn_call_bar_return"))
            press("btn_call_bar_return")
            assertTrue(has("card_call_controls"), "the page opens on the call, not on Voice or Video: $tags")
            assertEquals(1, node.joins.size)
        }
    }

    /** On a device that was just added the chat is there before the other person's name, and the name can come during the call. */
    @Test fun aNameThatComesDuringTheCallIsItsTitleOnThePageAndOnTheBar() {
        val nobody = ai.ciris.mobile.shared.ceg.unnamedPersonTitle()
        fun sam(name: String?) = listOf(ai.ciris.mobile.shared.models.federation.Contact(keyId = "sam-fed", servedName = name, chatCommunityId = "r"))
        // Opened from their chat, and by answering a ring that no contact was known for.
        for (with in listOf("sam-fed", null)) on(CallPageRig(title = nobody, with = with)) {
            names = emptyMap(); contacts = sam(null); frames()
            press("btn_call_voice"); say(PretendNode.READY, PretendNode.joined("sam"))
            assertTrue(nobody in said(), page())
            names = mapOf("sam-fed" to "Cleo Adebayo"); contacts = sam("Cleo Adebayo"); frames()
            assertTrue("Cleo Adebayo" in said() && nobody !in page(), page())
            press("btn_call_back_in_call")
            assertTrue("Cleo Adebayo" in words("btn_call_bar_return") && nobody !in page(), words("btn_call_bar_return"))
        }
        // A room of several keeps its name, and somebody who never gets one stays unnamed.
        fun title(label: String, with: String?, room: String) = ai.ciris.mobile.shared.models.federation.callTitle(label, with, room, sam("Cleo Adebayo") )
        assertEquals("Choir", title("Choir", null, "another"))
        assertEquals(nobody, title(nobody, "bo-fed", "another"))
        // Answered from a ring, the label is the caller's name. A room of several is called what the list calls it; a chat of two is not.
        fun rung(people: Int, name: String) = ai.ciris.mobile.shared.models.federation.callTitle(
            "Sam Rivera", null, "g", emptyList(), listOf(ai.ciris.mobile.shared.models.federation.CommunityRoom(communityId = "g", name = name, memberCount = people)),
        )
        assertEquals(listOf("Choir", "Sam Rivera", "Sam Rivera"), listOf(rung(4, "Choir"), rung(2, "chat"), rung(4, "")))
        // The app's own page and bar are put together as they are here.
        val app = java.io.File("src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt").readText()
        for (live in listOf("val title = titleNow(call.room, contacts)", "roomLabel = title,", "roomLabel = titleNow(room, contacts),")) assertTrue(live in app, live)
    }

    // ── leaving ──────────────────────────────────────────────────────────

    // csd-case: CSD-134 leave=done
    @Test fun leaveGoesBackToTheRoomAtOnceAndTheNodeIsToldOnce() = on(CallPageRig()) {
        talk("sam")
        pressTwice("btn_call_leave")
        assertTrue(has("the_room"))
        assertEquals(listOf(LeaveReason.LEFT), node.leaves)
        assertEquals(emptySet(), these("card_call_bar", "txt_call_left_unconfirmed", "state_call_left"), "they know that it ended")
        assertEquals(1, node.joins.size)
    }

    // csd-case: CSD-134 leave=failed
    // csd-case: CSD-134 reach_recheck=ok
    @Test fun aLeaveWithNoAnswerIsSaidInTheRoomUntilItIsPutAway() {
        val gate = CompletableDeferred<Unit>()
        on(CallPageRig { onLeave = { gate.await(); throw java.io.IOException("timeout") } }) {
            talk("sam")
            val before = node.reads
            press("btn_call_leave")
            assertTrue(has("the_room"), "the person is out before the node has said a word")
            assertFalse(has("txt_call_left_unconfirmed"), "nothing is said to be missing while the answer can still come")
            gate.complete(Unit); frames()
            assertEquals(en("mobile.call_left_unconfirmed"), words("txt_call_left_unconfirmed"))
            assertEquals(before + 1, node.reads, "the call is read again")
            assertEquals(1, node.leaves.size, "and the leave is not sent again")
            press("btn_call_left_close")
            assertEquals(emptySet(), these("txt_call_left_unconfirmed", "btn_call_left_close"))
        }
    }

    // csd-case: CSD-134 leave=refused
    // csd-case: CSD-134 reach_recheck=failed
    @Test fun aRefusedLeaveOnTheBarIsSaidWhereTheBarStoodWhateverTheCallReadsNext() = on(
        CallPageRig { onLeave = { throw CallRefusal("call.not_joined", "not joined: 409") } },
    ) {
        talk("sam")
        press("btn_call_back_in_call")
        node.onReach = { throw java.io.IOException("HTTP 502") }
        val before = node.reads
        press("btn_call_bar_leave")
        assertFalse(has("card_call_bar"))
        assertEquals(en("mobile.call_left_unconfirmed"), words("txt_call_left_unconfirmed"))
        assertEquals(before + 1, node.reads)
        assertFalse("409" in page() || "502" in page(), page())
        // The next call puts the line away: it was about the last one.
        onCall = true; frames()
        onCall = false; frames()
        assertFalse(has("txt_call_left_unconfirmed"))
        assertEquals(1, node.leaves.size)
    }

    // ── after a call ─────────────────────────────────────────────────────

    // csd-case: CSD-134 call.phase=left
    @Test fun aCallThatEndedByItselfSaysHowLongItWasAndWhyAndOffersItAgain() = on(CallPageRig()) {
        talk("sam", video = true)
        later(65_000)
        say(PretendNode.ended("lost", "call.end.start_a_new_call"))
        assertEquals("ended", value("state_call_join"))
        assertTrue(en("mobile.call_ended") in page())
        assertEquals("1:05", words("txt_call_lasted"))
        assertEquals(en("call.end.start_a_new_call"), words("state_call_left"))
        assertEquals("${en("mobile.call_video")} · ${en("mobile.call_alert_ring")}", words("txt_call_rejoin_sends"))
        assertFalse(has("btn_call_back_in_call") || has("btn_call_mute"))
        press("btn_call_rejoin")
        assertEquals(List(2) { PretendNode.Join(video = true, alert = CallAlert.RING) }, node.joins)
        assertEquals("populated", value("state_call_join"))
    }

    @Test fun onAPhoneOnItsSideCallAgainIsInSightAfterACall() = on(CallPageRig(CallWindow.FLAT)) {
        talk("sam")
        later(65_000)
        say(PretendNode.ended("lost", "call.end.start_a_new_call"))
        val page = box("call_screen")
        val again = box("btn_call_rejoin")
        // One that the page's end cuts is registered with the part in sight, so it would end with the page.
        assertTrue(again.h >= 40 && again.y + again.h < page.y + page.h, "$again on $page")
    }

    @Test fun thatSomebodyLeftIsSaidByTheEndItselfAndLeavesNoEmptyLine() = on(CallPageRig(CallWindow.PHONE)) {
        talk("sam")
        later(5_000)
        call.leave(LeaveReason.LEFT); frames()
        assertEquals("left", value("state_call_left"))
        assertEquals(en("mobile.call_ended"), words("state_call_left"))
        assertEquals("0:05", words("txt_call_lasted"))
    }

    @Test fun anEndThatAPressCannotUndoOffersNoCallAgain() = on(CallPageRig()) {
        talk("sam")
        say(PretendNode.ended("removed", "call.end.removed"))
        assertEquals(en("call.end.removed"), words("state_call_left"))
        assertEquals(emptySet(), these("btn_call_rejoin", "txt_call_rejoin_sends"))
        press("btn_call_to_chat")
        assertTrue(has("the_room"))
        assertFalse(has("card_call_bar"))
    }

    @Test fun aCallNobodyCameToHasNoLength() = on(CallPageRig()) {
        talk()
        say(PretendNode.ringing("sam" to "ringing"))
        later(45_000)
        say("""{"type":"no_answer","why":"timeout"}""", PretendNode.ended("no_answer", "call.no_answer"))
        assertEquals("ended", value("state_call_join"))
        assertFalse(has("txt_call_lasted"), "nobody else was ever in it")
        assertEquals("no_answer", value("state_call_left"))
        assertTrue(has("btn_call_rejoin"))
    }

    /** Android, whose rule this is. */
    @Test fun aPhoneLeavesInTheBackgroundAndItsPageSaysSoWhenThePersonIsBack() {
        on(CallPageRig(CallWindow.PHONE) { onLeave = { throw java.io.IOException("asleep") } }) {
            talk("sam")
            calls.inSight(false); frames()
            assertEquals(listOf(LeaveReason.BACKGROUNDED), node.leaves)
            calls.inSight(true); frames()
            assertEquals(en("mobile.call_you_backgrounded"), words("state_call_left"))
            assertEquals(en("mobile.call_left_unconfirmed"), words("txt_call_left_unconfirmed"))
            assertTrue(has("btn_call_rejoin"))
        }
        // A computer's window that is minimised is still in the call.
        on(CallPageRig()) {
            talk("sam")
            calls.inSight(false); frames()
            assertEquals(emptyList<LeaveReason>(), node.leaves)
            assertTrue(has("btn_call_mute"))
        }
    }

    /** Whatever ends a call lets the microphone and the loudspeaker go: on an iPhone they hold the audio session, and that keeps the app awake. */
    @Test fun nothingKeepsTheSoundAfterACallHoweverItEnds() {
        val endings: Map<String, CallPageRig.() -> Unit> = mapOf(
            "left with the button" to { press("btn_call_leave") },
            "the other side hung up" to { say(PretendNode.ended("hung_up", "call.end.hung_up")) },
            "removed" to { say(PretendNode.ended("removed", "call.end.removed")) },
            "the page was left, then the bar's Leave" to { onCall = false; frames(); calls.leave(); frames() },
            "ended while the app was away" to { calls.inSight(false); frames(); say(PretendNode.ended("hung_up", "call.end.hung_up")); calls.inSight(true); frames() },
            "the node changed" to { calls.nodeChanged("other"); frames() },
        )
        for ((how, end) in endings) on(CallPageRig(CallWindow.PHONE, endsAway = false)) {
            talk("sam")
            assertTrue(devices.hears != null && devices.speakersHeld.get() == 1, "$how: the call has its sound")
            calls.inSight(false); frames(); calls.inSight(true); frames()
            assertTrue(devices.hears != null && devices.speakersHeld.get() == 1, "$how: away and back, and the sound went on")
            end()
            val until = System.nanoTime() + 5_000_000_000
            while (devices.speakersHeld.get() > 0 && System.nanoTime() < until) { frames(1); Thread.sleep(5) }
            assertEquals(0, devices.speakersHeld.get(), "$how: a loudspeaker is still held")
            assertEquals(null, devices.hears, "$how: the microphone is still held")
        }
    }

    // ── what did not start ───────────────────────────────────────────────

    @Test fun aMicrophoneThatDidNotStartIsSaidAndAskedForOnceMoreAtThePress() = on(CallPageRig()) {
        devices.microphoneBroken = true
        talk("sam")
        assertEquals(en("mobile.call_microphone_not_started"), words("txt_call_audio_unavailable").removeSuffix(" " + en("mobile.call_try_again")))
        val before = devices.askedMicrophone
        devices.microphoneBroken = false
        pressTwice("btn_call_microphone_retry")
        assertEquals(before + 1, devices.askedMicrophone, "the second press finds it started")
        assertFalse(has("txt_call_audio_unavailable"))
    }

    @Test fun aCameraThatDidNotStartIsSaidWithItsReasonAndNotInACallThatCarriesNoVideo() {
        on(CallPageRig()) {
            devices.hasCamera = false; devices.why = MediaOpenFailure.IN_USE
            talk("sam", video = true)
            assertTrue(words("txt_call_video_unavailable").startsWith(en("mobile.call_camera_in_use")), words("txt_call_video_unavailable"))
            assertFalse(has("btn_call_camera"), "a camera that is not there has no switch")
            devices.hasCamera = true
            press("btn_call_camera_retry")
            assertFalse(has("txt_call_video_unavailable"))
            assertTrue(has("btn_call_camera"))
        }
        on(CallPageRig()) {
            devices.hasCamera = false
            talk("sam", video = true)
            say(PretendNode.joined("ada"), """{"type":"video_allowed","allowed":false,"people":3,"max_people":2,"reason_id":"call.video_two_people_only"}""")
            assertFalse(has("txt_call_video_unavailable") || has("btn_call_camera_retry"), "asking again would do nothing: $tags")
            assertEquals(en("call.video_two_people_only"), words("txt_call_video_limited"))
            assertEquals(emptySet(), these("btn_call_camera", "btn_call_share"))
        }
    }

    // ── the codec ────────────────────────────────────────────────────────

    // csd-case: CSD-134 h264=ok
    @Test fun theH264SwitchIsInMoreAndSaysHowItStands() {
        val h264 = PretendH264()
        on(CallPageRig(h264 = h264, height = 1400)) {
            talk("sam", video = true)
            assertFalse(has("state_call_h264"), "it is an option, not the state of the call")
            press("btn_call_more")
            assertEquals("idle", value("state_call_h264"))
            assertEquals(H264Download.ATTRIBUTION, words("txt_call_h264_attribution"), "Cisco's sentence, word for word")
            press("btn_call_h264_on")
            assertEquals("loading", value("state_call_h264"))
            assertEquals(emptySet(), these("btn_call_h264_on", "btn_call_h264_off"), "nothing to press while it comes")
            h264.state.value = H264Download.State.ON; frames()
            assertEquals("populated", value("state_call_h264"))
            assertEquals(en("mobile.call_h264_on"), words("txt_call_h264_state"))
            press("btn_call_h264_licence")
            assertEquals(h264.licence, words("txt_call_h264_licence"))
            press("btn_call_h264_off")
            assertEquals("idle", value("state_call_h264"))
            assertEquals(1, h264.on)
        }
    }

    // csd-case: CSD-134 h264=failed
    @Test fun aDownloadThatFailedSaysSoAndCanBeTriedAgain() {
        val h264 = PretendH264()
        on(CallPageRig(h264 = h264, height = 1400)) {
            talk("sam", video = true)
            press("btn_call_more"); press("btn_call_h264_on")
            for ((state, stands, key) in listOf(
                Triple(H264Download.State.FAILED_DOWNLOAD, "error", "mobile.call_h264_failed_download"),
                Triple(H264Download.State.FAILED_CHECK, "refused", "mobile.call_h264_failed_check"),
                Triple(H264Download.State.FAILED_LOAD, "refused", "mobile.call_h264_failed_load"),
            )) {
                h264.state.value = state; frames()
                assertEquals(stands, value("state_call_h264"))
                assertEquals(en(key), words("txt_call_h264_state"))
                assertEquals(en("mobile.call_try_again"), words("btn_call_h264_on"))
                assertEquals(state == H264Download.State.FAILED_LOAD, has("btn_call_h264_off"), "$state")
            }
            press("btn_call_h264_on")
            assertEquals(2, h264.on)
        }
    }
}
