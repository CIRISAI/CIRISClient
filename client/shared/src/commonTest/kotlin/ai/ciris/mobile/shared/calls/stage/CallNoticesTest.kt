package ai.ciris.mobile.shared.calls.stage

import ai.ciris.mobile.shared.calls.Attendee
import ai.ciris.mobile.shared.calls.CallState
import ai.ciris.mobile.shared.calls.LeaveReason
import ai.ciris.mobile.shared.calls.MediaPathFailure
import ai.ciris.mobile.shared.calls.NoAnswer
import ai.ciris.mobile.shared.calls.PathRestored
import ai.ciris.mobile.shared.calls.RungState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** One notice at a time, and one line under the name (CSD-134 §2.8). */
class CallNoticesTest {
    private val call = CallState.InCall(
        callId = "c", myStreamId = "s", epoch = 1, frameBudgetBytes = 1, serviceTier = null, attendees = emptyMap(), ready = true,
    )
    private fun failure(who: String) = MediaPathFailure(
        member = who, cause = "other", reasonId = null, retryable = true, retryAfterS = null, detail = null, localNat = null, peerNat = null,
        relay = null, tried = emptyList(),
    )

    /** The call in which every kind is true at once. */
    private val everything = call.copy(
        strandedSaid = true, pathFailures = mapOf("a" to failure("a")), newCallWanted = true, videoAllowed = false, videoMaxPeople = 2,
        ownMediaWithheld = true, mustUpdate = setOf("b"), inOtherCall = setOf("c"), waits = setOf("d"), othersWait = true,
        attendees = mapOf("e" to Attendee("e", videoPaused = "call.shed")), pathRestored = mapOf("f" to PathRestored("f", "direct")),
        departed = mapOf("g" to LeaveReason.LEFT),
        people = listOf(ai.ciris.mobile.shared.calls.InCallPerson("a", listOf("a-1", "a-2"), connected = true)), older = setOf("a-1"),
    )
    private val allFacts = NoticeFacts(
        microphoneMissing = true, cameraMissing = true, audioOnly = true, talkingMuted = true, h264Needed = setOf("h"), nobodyCanShow = true,
        shareRefused = "call.share_unavailable", shareNotKnown = true, shareStopUnconfirmed = true,
    )

    @Test
    fun everyKindHasItsPlaceInTheOrder() {
        val said = rank(everything, allFacts)
        assertEquals(NoticeKind.entries.toList(), said.map { it.kind }, "each once, in the enum's order")
        assertEquals(said.map { it.kind.rank }, said.map { it.kind.rank }.sorted(), "to act on, to know, past")
        assertEquals(NoticeKind.STRANDED, said.first().kind)
    }

    /** CSD-134 §2.9: an older device keeps the shared screen from being sent, and the line is not blamed; the node's own word about the line wins. */
    @Test
    fun aShareThatWaitsForAnUpdateSaysThat() {
        fun said(c: CallState.InCall, f: NoticeFacts) = rank(c, f).single { it.kind == NoticeKind.OWN_WITHHELD }.detail
        assertEquals(SHARE_NEEDS_UPDATE, said(call, NoticeFacts(heldBack = true, shareNeedsUpdate = true)))
        assertEquals(null, said(call, NoticeFacts(heldBack = true)))
        assertEquals(null, said(call.copy(ownMediaWithheld = true), NoticeFacts(heldBack = true, shareNeedsUpdate = true)))
    }

    @Test
    fun aQuietCallSaysNothing() = assertTrue(rank(call, NoticeFacts()).isEmpty())

    @Test
    fun whatNeedsThePersonComesBeforeWhatIsPast() {
        val s = call.copy(departed = mapOf("b" to LeaveReason.LEFT, "a" to LeaveReason.LOST))
        assertEquals(listOf("a", "b"), rank(s, NoticeFacts()).map { it.who })
        assertEquals(NoticeKind.CAMERA, rank(s, NoticeFacts(cameraMissing = true)).first().kind)
    }

    /** The node says it twice of one person, as the ring's answer and as an event of its own; the person reads it once. */
    @Test
    fun whomTheRingFoundInAnotherCallIsSaidOnce() {
        val s = call.copy(inOtherCall = setOf("b", "c"), rung = mapOf("b" to RungState.BUSY, "c" to RungState.RINGING))
        assertEquals(listOf(NoticeKind.IN_OTHER_CALL to "c"), rank(s, NoticeFacts()).map { it.kind to it.who })
    }

    @Test
    fun aDeviceWaitingToBeLetInIsNotStranded() =
        assertFalse(rank(call.copy(strandedSaid = true, waiting = true), NoticeFacts()).any { it.kind == NoticeKind.STRANDED })

    @Test
    fun aPathThatCameBackIsNotAlsoBroken() {
        val s = call.copy(pathFailures = mapOf("a" to failure("a")), pathRestored = mapOf("a" to PathRestored("a", "direct")))
        assertEquals(listOf(NoticeKind.PATH_FAILED), rank(s, NoticeFacts()).map { it.kind })
    }

    @Test
    fun oneLineUnderTheName() {
        fun line(s: CallState.InCall, others: Int = 0, reconnecting: Int = 0, slow: Boolean = false) = statusLine(s, others, reconnecting, slow)
        val early = call.copy(ready = false)
        assertEquals(StatusLine.WAITING, line(call.copy(waiting = true), others = 2))
        assertEquals(StatusLine.RINGING, line(early.copy(rung = mapOf("a" to RungState.RINGING)), slow = true), "a ring is not a call that reached no one")
        assertEquals(StatusLine.NO_ANSWER, line(early.copy(rung = mapOf("a" to RungState.RINGING), noAnswer = NoAnswer.TIMEOUT)))
        assertEquals(StatusLine.RUNG, line(early.copy(rung = mapOf("a" to RungState.DECLINED))))
        assertEquals(StatusLine.CONNECTING, line(early, others = 1))
        assertEquals(StatusLine.NOT_REACHED, line(early, others = 1, slow = true))
        assertEquals(StatusLine.ALONE, line(call))
        assertEquals(StatusLine.CLOCK, line(call, others = 1))
        assertEquals(StatusLine.RECONNECTING, line(call, others = 1, reconnecting = 1))
        assertEquals(StatusLine.CLOCK, line(call, others = 3, reconnecting = 1), "with more, it is on that person's tile")
    }

    /** Two people talk and a third is still being rung: that is said before the time, until the ring is over. */
    @Test
    fun aRingThatStillGoesIsSaidBeforeTheTime() {
        fun line(how: RungState, noAnswer: NoAnswer? = null) =
            statusLine(call.copy(rung = mapOf("c" to how), noAnswer = noAnswer), others = 1, reconnecting = 0, slow = false)
        assertEquals(StatusLine.RINGING, line(RungState.RINGING))
        assertEquals(StatusLine.CLOCK, line(RungState.DECLINED), "what came of it is in People")
        assertEquals(StatusLine.CLOCK, line(RungState.RINGING, NoAnswer.TIMEOUT))
    }

    @Test
    fun everyoneWhosePictureCannotBeShownIsNamed() =
        assertEquals(listOf("a", "b"), rank(call, NoticeFacts(h264Needed = setOf("b", "a"))).map { it.who })

    @Test
    fun theClockReadsAsAClock() {
        assertEquals(listOf("0:00", "0:09", "2:14", "12:40", "1:02:03", "0:00"), listOf(0L, 9, 134, 760, 3_723, -5).map(::clockText))
    }

    @Test
    fun onesOwnMessagesAreNotUnread() {
        val messages = listOf("1" to false, "2" to true, "3" to false)
        assertEquals(2, unread(messages, emptySet()))
        assertEquals(1, unread(messages, setOf("1", "2")))
        assertEquals(0, unread(emptyList(), setOf("9")))
    }
}
