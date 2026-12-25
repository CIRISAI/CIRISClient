package ai.ciris.mobile.shared.calls.stage

import ai.ciris.mobile.shared.calls.CallState
import ai.ciris.mobile.shared.calls.RungState

/**
 * ONE NOTICE AT A TIME (CSD-134 §2.8). Every line a call can have beside its status, in the order it is said: the
 * first that is true stands over the picture, the rest are counted and listed in More.
 *
 * The order is the enum's own. [line] is the card's value of `call.line` that the kind stands for, where it is one;
 * CallNoticesCardTest reads the card and fails for a value that has no place here, in [STATUS_LINES] or in
 * [NOT_LINES].
 */
enum class NoticeKind(val rank: Int, val line: String? = null) {
    // The call does not work, or something needs the person.
    STRANDED(1, "stranded"),
    PATH_FAILED(1, "path_failed"),
    MICROPHONE(1),
    CAMERA(1),
    NEW_CALL_WANTED(1, "new_call_wanted"),
    TALKING_MUTED(1, "talking_muted"),
    SHARE_REFUSED(1),
    SHARE_NOT_KNOWN(1),
    SHARE_STOP_UNCONFIRMED(1),
    H264_NEEDED(1, "h264_needed"),

    // Good to know.
    AUDIO_ONLY(2),
    VIDEO_LIMITED(2, "video_limited"),
    OWN_WITHHELD(2, "own_withheld"),
    MUST_UPDATE(2, "must_update"),
    IN_OTHER_CALL(2, "in_other_call"),
    MEMBER_WAITS(2, "member_waits"),
    MEMBERS_WAIT(2, "members_wait"),
    PAUSED(2, "paused"),

    // Past.
    PATH_RESTORED(3, "path_restored"),
    DEPARTED(3, "departed"),
    ;

    companion object {
        /** Values of `call.line` that are said in the line under the name, or on the person's own tile. */
        val STATUS_LINES = setOf("connecting", "waiting", "reconnecting")
        /** Values that say nothing: no line, a picture drawn, and the count beside the relay switch in More. */
        val NOT_LINES = setOf("none", "picture", "relaying_for")
    }
}

/** One notice; [who] is the person's key as the call names them, null where it is about nobody or nobody is named. */
data class Notice(val kind: NoticeKind, val who: String? = null, val detail: String? = null)

/** What the screen knows beside the call's own state. */
data class NoticeFacts(
    val microphoneMissing: Boolean = false,
    val cameraMissing: Boolean = false,
    val audioOnly: Boolean = false,
    val talkingMuted: Boolean = false,
    /** Whose H.264 video this device can't show, one notice each. */
    val h264Needed: Set<String> = emptySet(),
    val shareRefused: String? = null,
    val shareNotKnown: Boolean = false,
    val shareStopUnconfirmed: Boolean = false,
)

/** Every notice that is true now, first the one to say. The same call gives the same list. */
fun rank(s: CallState.InCall, facts: NoticeFacts): List<Notice> = buildList {
    if (s.stranded) add(Notice(NoticeKind.STRANDED))
    s.pathFailures.values.forEach { add(Notice(NoticeKind.PATH_FAILED, it.member, it.cause)) }
    if (facts.microphoneMissing) add(Notice(NoticeKind.MICROPHONE))
    if (facts.cameraMissing) add(Notice(NoticeKind.CAMERA))
    if (s.newCallWanted) add(Notice(NoticeKind.NEW_CALL_WANTED))
    if (facts.talkingMuted) add(Notice(NoticeKind.TALKING_MUTED))
    facts.shareRefused?.let { add(Notice(NoticeKind.SHARE_REFUSED, detail = it)) }
    if (facts.shareNotKnown) add(Notice(NoticeKind.SHARE_NOT_KNOWN))
    if (facts.shareStopUnconfirmed) add(Notice(NoticeKind.SHARE_STOP_UNCONFIRMED))
    facts.h264Needed.forEach { add(Notice(NoticeKind.H264_NEEDED, it)) }
    if (facts.audioOnly) add(Notice(NoticeKind.AUDIO_ONLY))
    if (!s.videoAllowed) add(Notice(NoticeKind.VIDEO_LIMITED, detail = s.videoMaxPeople?.toString()))
    if (s.ownMediaWithheld) add(Notice(NoticeKind.OWN_WITHHELD))
    s.mustUpdate.forEach { add(Notice(NoticeKind.MUST_UPDATE, it)) }
    // Of someone the ring found busy its own line says it, under the name or in People: it is said once (CSD-134 §2.7).
    s.inOtherCall.filter { s.rung[it] != RungState.BUSY }.forEach { add(Notice(NoticeKind.IN_OTHER_CALL, it)) }
    s.waits.forEach { add(Notice(NoticeKind.MEMBER_WAITS, it)) }
    if (s.othersWait) add(Notice(NoticeKind.MEMBERS_WAIT))
    s.attendees.values.forEach { a -> a.videoPaused?.takeIf { it.isNotEmpty() }?.let { add(Notice(NoticeKind.PAUSED, a.member, it)) } }
    s.pathRestored.filterKeys { it !in s.pathFailures }.forEach { (m, r) -> add(Notice(NoticeKind.PATH_RESTORED, m, r.via)) }
    s.departed.forEach { (m, why) -> add(Notice(NoticeKind.DEPARTED, m, why.wire)) }
}.sortedWith(compareBy({ it.kind.ordinal }, { it.who ?: "" }))

/** The one line under the name: the first of these that is true. */
enum class StatusLine { WAITING, NOT_REACHED, CONNECTING, RECONNECTING, RINGING, NO_ANSWER, RUNG, ALONE, CLOCK }

/**
 * [others] is how many other people have a tile, [reconnecting] how many of them read "Reconnecting…", and [slow] that
 * the node has not said ready for longer than a person should wait without a word.
 */
fun statusLine(s: CallState.InCall, others: Int, reconnecting: Int, slow: Boolean): StatusLine {
    val ringing = s.noAnswer == null && s.rung.values.any { it == RungState.RINGING }
    val told = s.rung.values.any { it == RungState.NOTIFIED } || s.alert == ai.ciris.mobile.shared.calls.CallAlert.OPEN
    return when {
        s.waiting -> StatusLine.WAITING
        others == 0 && ringing -> StatusLine.RINGING
        others == 0 && s.noAnswer != null -> StatusLine.NO_ANSWER
        others == 0 && s.rung.isNotEmpty() -> StatusLine.RUNG
        others == 0 && (told || s.ready) -> StatusLine.ALONE
        !s.ready -> if (slow && s.pathFailures.isEmpty()) StatusLine.NOT_REACHED else StatusLine.CONNECTING
        others == 1 && reconnecting == 1 -> StatusLine.RECONNECTING
        // Someone is still being rung while others talk.
        ringing -> StatusLine.RINGING
        else -> StatusLine.CLOCK
    }
}

/** `1:05`, `12:40`, `1:02:03`: digits a clock has in every language; the reading direction does not turn them. */
fun clockText(seconds: Long): String {
    val s = seconds.coerceAtLeast(0)
    fun two(n: Long) = n.toString().padStart(2, '0')
    return if (s >= 3600) "${s / 3600}:${two(s / 60 % 60)}:${two(s % 60)}" else "${s / 60}:${two(s % 60)}"
}

/** Messages that came while the chat was closed: by others, and not on screen when it was last open or the call began. */
fun unread(messages: List<Pair<String, Boolean>>, seen: Set<String>): Int = messages.count { (id, mine) -> !mine && id !in seen }
