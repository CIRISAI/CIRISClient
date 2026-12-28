package ai.ciris.mobile.shared.calls.media

import ai.ciris.mobile.shared.platform.PlatformLogger

/** The node's word, or in a test on a node that does not say it yet, one the runner's switch makes up. Never in a person's app. */
fun limitsInTest(said: VideoLimits?): VideoLimits? = pretendLimits?.invoke(said) ?: said

/** Set by a platform's test switch only ([largeVideoCodecs] on a Mac); null everywhere else. */
@kotlin.concurrent.Volatile
internal var pretendLimits: ((VideoLimits?) -> VideoLimits?)? = null

/** How long a rate must be too low for a size before the size is left. */
private const val LEAVE_AFTER_MS = 2_500L

/** A word lower than the ones before it counts once it has stood this long: it swings, and now and then it is 0 for half a second (four people, CIRISServer 2026-12-26). */
private const val DIP_MS = 1_500L

/** A source that has given no picture for so long is sent nothing of, whatever its encoder is asked for. */
private const val GIVES_NOTHING_MS = 5_000L

/** The node's number with an older device in the call, as CIRISServer reads it from CIRISEdge (2026-12-28). */
private const val WITH_AN_OLDER_ONE = 130_000L

/** How long the node needs to know that a device that joined is a new one. */
private const val JOIN_MS = 2_000L

/** The node's `target_bps` over the last moments: null is no limit, which is more than any number. */
internal class TargetWords {
    /** Since when each word holds, the newest last. */
    private val words = ArrayDeque<Pair<Long, Long?>>()

    fun said(bps: Long?, nowMs: Long) {
        if (words.isEmpty() || words.last().second != bps) words.addLast(nowMs to bps)
        // What ended before the longest look back is of no use; the word that held then still is.
        while (words.size > 1 && nowMs - words[1].first > KEPT_MS) words.removeFirst()
    }

    /** The highest that held at any time in the last [ms]. */
    fun best(ms: Long, nowMs: Long): Long? = held(ms, nowMs).let { w -> if (w.any { it == null }) null else w.maxOf { it!! } }

    /** The lowest that held at any time in the last [ms]. */
    fun worst(ms: Long, nowMs: Long): Long? = held(ms, nowMs).filterNotNull().minOrNull()

    private fun held(ms: Long, nowMs: Long): List<Long?> =
        words.filterIndexed { i, _ -> i == words.size - 1 || words[i + 1].first > nowMs - ms }.map { it.second }

    private companion object { const val KEPT_MS = 15_000L }
}

/**
 * What this stream takes the line to carry. It begins at [VideoLadder.BEGIN_BPS] and climbs half as much again every 3.5 s: that pace
 * was run whole on a home network, and at 25 Mbit/s with 1 % loss 98 of 100 pictures came (CIRISServer, 2026-12-26). The node's number
 * is a ceiling and obeyed when it is lower. On a good line it names none for the whole call, so a missing number is no reason to
 * stop. One that is lifted is no reason to jump: the line may still be full, and the sound would wait. It climbs on from there.
 */
internal class LineRate {
    /** Null: it has climbed past the largest there is. */
    private var held: Long? = VideoLadder.BEGIN_BPS.toLong()
    private var grownMs: Long? = null
    /** A number has come, or fallen: something has backed up on this line. */
    var heldBack = false
        private set
    private var last: Long? = null
    private var fellMs: Long? = null

    /** The number fell a moment ago, or was the first one. No larger picture then, and without a number no higher rate. */
    fun fellJustNow(nowMs: Long): Boolean = fellMs?.let { nowMs - it < FRESH_MS } == true

    /**
     * [upTo]: what the largest picture allowed now asks for. A rate that was never sent tells nothing about the line, so it climbs no
     * further. [word]: the number with its short dips, which are no reason to go down and one not to go up. [climbs]: false while somebody who joined has not said yet what they show.
     * [ownLimit]: the number is this device's own ([VideoLimits.ownLimit]). It is kept to like any other, but nothing has backed up.
     */
    fun now(named: Long?, nowMs: Long, upTo: Long = ALL, word: Long? = named, climbs: Boolean = true, ownLimit: Boolean = false): Long? {
        if ((held ?: ALL) > upTo) { held = upTo; grownMs = nowMs }
        if (!ownLimit && word != null && word < minOf(last ?: ALL, ALL)) { fellMs = nowMs; heldBack = true }
        last = word
        val h = held
        val since = grownMs ?: nowMs.also { grownMs = it }
        if (h == 0L && named != null && named > 0) {
            // It had no part at all, which says nothing about the line: it begins with what it is given now.
            held = minOf(named, word ?: named, minOf(LEAST * 3 / 2, upTo))
            grownMs = nowMs
        } else if (named != null && named < (h ?: ALL)) {
            held = named
            grownMs = nowMs
        } else if (!climbs) grownMs = nowMs
        else if (h != null && nowMs - since >= GROW_EVERY_MS && !(word == null && fellJustNow(nowMs))) {
            val more = maxOf(h, LEAST) * 3 / 2
            held = minOf(more, minOf(named ?: more, word ?: more), upTo).coerceAtLeast(h).takeIf { it < ALL }
            grownMs = nowMs
        }
        return held
    }

    /** Something did not arrive, or came late: no more for a while. */
    fun complained(nowMs: Long) { grownMs = nowMs + CALM_MS - GROW_EVERY_MS }

    /** Large pictures may be sent now, or a link that had died is back: from the beginning. A lower rate that was held stays. */
    fun beginAgain(nowMs: Long) {
        held = minOf(held ?: ALL, VideoLadder.BEGIN_BPS.toLong())
        grownMs = nowMs
    }

    private companion object {
        val ALL = VideoStep.P2160.bps.toLong()
        const val GROW_EVERY_MS = VideoLadder.QUICK_UP_AFTER_MS
        const val CALM_MS = 10_000L
        const val FRESH_MS = 10_000L
        const val LEAST = 100_000L
    }
}

/** How much of a stream is sent: nothing, a camera's small picture, or the picture as the ladder has it. */
internal enum class Sent { OFF, SMALL, USUAL }

/**
 * A smaller picture before none, and neither coming and going (CSD-134 §2.9). A stream with less than its smallest encoder makes is
 * not sent: it is the sound that would wait. What it has is the node's word without its short dips ([StreamSizing.now]), so a level
 * is left as soon as that is too low. It is gone up to only when the word, dips and all, has been [UP_FACTOR] over the limit for a while; where
 * that did not last, for twice as long the next time.
 */
internal class Room(
    /** The least the usual picture needs; [asks] in [now] may be less. */
    private val usual: Long,
    /** The least the small one needs; null: there is no small one. */
    private val small: Long?,
    /** From how much the usual picture comes back, given its least. */
    private val clearlyMore: (Long) -> Long,
    /** A share takes its part beside this one now. */
    private val besideShare: () -> Boolean = { false },
) {
    var level = Sent.USUAL
        private set
    private var roomSinceMs: Long? = null
    private var roomFor = Sent.OFF
    private var waitMs = UP_AFTER_MS
    private var cameUpMs: Long? = null
    private var cameUpBeside = false

    /** [bps]: what there is, without short dips. [word]: the same with them. [asks]: the usual picture is asked for no more than that now. */
    fun now(bps: Long?, word: Long?, nowMs: Long, asks: Long? = null): Sent {
        val need = minOf(usual, asks ?: usual)
        fun fits(b: Long?, limit: (Long) -> Long) = when {
            b == null || b >= limit(need) -> Sent.USUAL
            small != null && b >= limit(small) -> Sent.SMALL
            else -> Sent.OFF
        }
        val now = fits(bps) { it }
        if (now < level) {
            // Making room for a share that is sent again says nothing about the line: no longer wait for that.
            waitMs = if (cameUpMs?.let { nowMs - it < LASTED_MS } == true && besideShare() == cameUpBeside) minOf(waitMs * 2, LONGEST_WAIT_MS) else UP_AFTER_MS
            level = now
            roomSinceMs = null
            return level
        }
        val more = minOf(fits(bps, clearlyMore), fits(word, clearlyMore))
        if (more <= level) roomSinceMs = null
        else {
            if (roomSinceMs == null) { roomSinceMs = nowMs; roomFor = more }
            roomFor = minOf(roomFor, more)
            if (nowMs - roomSinceMs!! >= waitMs) { level = roomFor; cameUpMs = nowMs; cameUpBeside = besideShare(); roomSinceMs = null }
        }
        return level
    }

    companion object {
        const val UP_AFTER_MS = 10_000L
        /** A level that was left again sooner than this did not last. */
        const val LASTED_MS = 30_000L
        const val LONGEST_WAIT_MS = 40_000L
        /** A fifth more in all, the voice included. */
        private fun aFifthMore(least: Long) = (least + SendSplit.SOUND_BPS) * 6 / 5 - SendSplit.SOUND_BPS
        /**
         * What the node's word is while only the voice goes out, less that: it means "the pictures may come back", and it grows
         * only once they fill it. So the usual picture asks for no more than this to come back, and so does a share by itself.
         */
        private const val RESTS_AT = 150_000L - SendSplit.SOUND_BPS
        /**
         * Beside a share the camera's part is what is kept for it, and [SendSplit] is what waits for clearly more. Beside a
         * camera that is on, sent or not, a share waits for twice its least: the camera comes back first.
         */
        fun of(kind: VideoKind, besideShare: () -> Boolean, besideCamera: () -> Boolean = { true }) =
            if (kind.isShare) Room(100_000, null, { if (besideCamera()) it * 2 else it })
            else Room(CallBitrate.PHONE_CAMERA.toLong(), CallBitrate.SMALL_CAMERA.toLong(), { if (besideShare()) it else minOf(aFifthMore(it), RESTS_AT) }, besideShare)
    }
}

/**
 * The rate at today's size in today's codec. That encoder (libaom, and the others that make AV1) takes a rate only when it is
 * opened, and an opening is a keyframe. So the rate goes in a few steps: down at once, up when the next has had room for a while.
 */
internal class TodayRate(private val full: Int) {
    var bps = full
        private set
    private var roomSinceMs: Long? = null

    /** [most]: what there is, without short dips. [word]: the same with them, for going up. */
    fun now(most: Long?, word: Long?, nowMs: Long): Int {
        fun step(b: Long?) = STEPS.map { full / 8 * it }.let { all -> all.firstOrNull { b == null || it <= b } ?: all.last() }
        val fits = step(most)
        if (fits <= bps) { bps = fits; roomSinceMs = null }
        else if (step(word) <= bps) roomSinceMs = null
        else {
            val since = roomSinceMs ?: nowMs.also { roomSinceMs = it }
            if (nowMs - since >= VideoLadder.UP_AFTER_MS) { bps = fits; roomSinceMs = null }
        }
        return bps
    }
    private companion object { val STEPS = listOf(8, 5, 3, 2, 1) }
}

/**
 * One stream's size and codec while the call goes on (CSD-134 §2.9): it asks what the node, the
 * system and the encoder say, and answers for each picture. Used by the one thread that hands
 * the pictures over; [VideoLadder] and [sendAs] hold the rules.
 */
class StreamSizing(
    private val kind: VideoKind,
    /** What this device can send large, best first ([largeVideoCodecs]). */
    private val large: List<String>,
    /** The node's word, its `target_bps` already this stream's own part ([SendSplit]). */
    private val limits: () -> VideoLimits?,
    private val power: () -> DevicePower = { DevicePower() },
    /** This is a camera and a screen is shared, and sent, as well ([asks]). */
    private val besideShare: () -> Boolean = { false },
    /** This is a share and a camera is on as well, sent or not. */
    private val besideCamera: () -> Boolean = { true },
    /** What today's size is asked for, before the node has said anything about the line and after ([CallBitrate]). */
    private val bits: CallBitrate.Bits = CallBitrate.Bits(VideoStep.TODAY.bps, VideoStep.TODAY.bps),
    private val nowMs: () -> Long,
) {
    /** A share gives up pictures before lines: it is there to be read. */
    private val pace = if (kind.isShare) SharePace() else null
    private val ladder = VideoLadder(pace = pace)
    private var said: SendAs = SendAs.Today()
    private var begun = false
    private val target = TargetWords()
    private val grown = TargetWords()
    /** The node's last word named a rate. */
    private var named = false
    private val carries = LineRate()
    private val room = Room.of(kind, besideShare, besideCamera)
    private var sent = Sent.USUAL
    private val today = TodayRate(bits.followed)
    private val words = TargetWords()
    private var settled: VideoLimits? = null
    private var worseSinceMs: Long? = null
    /** There is too little for this stream, and it is not sent ([Room]). */
    @kotlin.concurrent.Volatile
    var paused: Boolean = false
        private set
    @kotlin.concurrent.Volatile
    private var givenMs = nowMs()
    /** Its source gives pictures, whether or not they are sent. */
    val gives: Boolean get() = nowMs() - givenMs < GIVES_NOTHING_MS
    /** What this stream takes of the line now: null where nothing of it is sent, so that another may have it. */
    val asks: Int? get() = rate.takeIf { !paused && gives }
    /**
     * It is not sent because of an older device in the call, and not because of the line: beside one the node's number is
     * [WITH_AN_OLDER_ONE] for the whole call, and this stream needs more (CSD-134 §2.9).
     */
    val needsUpdate: Boolean get() = paused && nowLinked && !follows && minOf(bits.unasked.toLong(), if (kind.isShare) 100_000 else 0) > WITH_AN_OLDER_ONE - SendSplit.SOUND_BPS
    /** What the encoder there is was opened for: its codec, and in today's codec its rate. */
    private var openedFor: Pair<String?, Int> = null to bits.unasked
    @kotlin.concurrent.Volatile
    private var lossSaid = false

    /**
     * Whether the rate goes by the node's word yet ([CallBitrate]). Not before it has said its limits in this call, and not while an
     * older device is linked, which throws late sound away for good: `large_frames: false` says that as soon as the link is up.
     * With nobody linked `large_frames` says nothing about anybody, and it stays as it was.
     */
    @kotlin.concurrent.Volatile
    private var follows = false
    private var climbed = false

    /** The node asked for a keyframe because something did not arrive. From any thread: it counts with the next picture. */
    fun lost() { lossSaid = true }

    /** Whether anybody has been linked in this call, and is by the last word. */
    private var wasLinked = false
    @kotlin.concurrent.Volatile
    private var nowLinked = false
    @kotlin.concurrent.Volatile
    private var linkBackSaid = false

    /**
     * The link to one of several people closed and is up again. While it was closed nothing changed for the others: a
     * picture this device sends once for all is not made smaller for somebody it can't reach. Now it is: the way there may
     * have died of its size. So it begins at 720 lines again, and climbs for everybody as that way allows.
     */
    fun linkBack() { linkBackSaid = true }

    /** The codec to open the next encoder in; null for the one this device sends today. */
    val codec: String? get() = (said as? SendAs.Large)?.codec

    /** What an encoder opened now in [codec] is asked for: it opens with it, since [CallVideo] tells only one that is there of a change. 0 while nothing is sent. */
    @kotlin.concurrent.Volatile
    var rate: Int = bits.unasked
        private set

    /** What the next picture may be. Null: nothing fits everybody, and nothing is sent. */
    class Now(
        val box: VideoBox, val step: VideoStep, val rate: Int, val frameBudget: Int?,
        /** The next picture needs another encoder: the codec changed, or the rate of one that can't change it. */
        val codecChanged: Boolean,
        /** At most so many pictures a second; null: as many as the source gives. */
        val perSecond: Int? = null,
    )

    /**
     * Who joins has not said yet what it shows, and the node cannot know at once that it is new. So a word that takes the large
     * pictures from everybody counts only once it has stood for [JOIN_MS], and nobody's picture shrinks at each joining. The first
     * word of a call counts at once, and so does everything else in a word.
     */
    private fun joined(word: VideoLimits?): VideoLimits? {
        val before = settled
        fun VideoLimits.whole() = largeFrames && silent == 0
        val worse = word != null && before != null && before.path != null && word.path != null &&
            (before.largeFrames && !word.largeFrames || before.whole() && !word.whole())
        val since = if (worse) worseSinceMs ?: nowMs() else null
        worseSinceMs = since
        if (since == null || nowMs() - since >= JOIN_MS) { settled = word; worseSinceMs = null; return word }
        return word!!.copy(largeFrames = before!!.largeFrames, silent = before.silent, shows = before.shows)
    }

    /** [source]: the picture as it was taken, upright or not. No step goes beyond it: a camera of 1080 lines is not sent at the rate of 2160. */
    fun now(source: VideoSize? = null): Now? {
        givenMs = nowMs()
        val word = joined(limits())
        if (word != null) words.said(word.targetBps, nowMs())
        // Nobody is linked any more, or somebody who was is linked again: begin as at the beginning, but not as quickly.
        val linked = word?.path != null
        if (linked && (wasLinked && !nowLinked || linkBackSaid)) {
            carries.beginAgain(nowMs())
            moved("a link that had closed is back") { ladder.linkBack(nowMs()) }
        }
        linkBackSaid = false
        if (word == null) follows = false else if (linked) follows = word.largeFrames
        if (word != null) nowLinked = linked
        if (linked) wasLinked = true
        said = sendAs(word, large)
        val lines = ((said as? SendAs.Large)?.maxHeight ?: 0).let { shown -> if (source == null || shown == 0) shown else minOf(shown, VideoStep.holding(source).lines) }
        // Nobody linked, or somebody here who takes nothing large: when that ends, the line begins anew.
        val climbing = word?.path != null && word.largeFrames && lines > 0
        if (climbing && !climbed) carries.beginAgain(nowMs())
        climbed = climbing
        val waiting = worseSinceMs != null
        val upTo = maxOf(VideoLadder.BEGIN_BPS, largestStep(word?.copy(targetBps = null), power(), besideShare(), lines).bps).toLong()
        val l = word?.copy(targetBps = carries.now(words.best(DIP_MS, nowMs()), nowMs(), upTo, word.targetBps, climbs = !waiting, ownLimit = word.ownLimit))
        if (l != null || begun) {
            // Until the node has spoken the call is at today's size, and that is no step the ladder took.
            begun = true
            val was = ladder.step
            if (!climbing) ladder.unlinked()
            // The rate follows the node's word at once (below); the size only when that word stays. It swings: on a line of
            // 10 Mbit/s between 6.5 and 10, every four seconds or so (measured by CIRISEdge). So a step is left when even the
            // best word of the last moments is too low for it, and climbed to when the worst of a longer while is enough.
            // For leaving, the node's own words count, and what is held where it says none; for climbing, what is held.
            // "No limit" is a word as well, and never by itself a reason to go down: what is held has to be too low for a while after it.
            if (named && word != null && word.targetBps == null) target.said(null, nowMs())
            if (word != null) named = word.targetBps != null
            target.said(word?.targetBps ?: l?.targetBps, nowMs())
            grown.said(l?.targetBps, nowMs())
            // What carries a size at 30 pictures a second carries a share six times over at its slowest.
            fun most(bps: Long?) = largestStep(l?.copy(targetBps = if (pace == null) bps else bps?.times(30 / SharePace.LEAST)), power(), besideShare(), lines)
            val largest = most(target.best(LEAVE_AFTER_MS, nowMs()))
            // While no number has held it back the size goes up as soon as the rate is there; after that, once it has stayed there.
            val enough = if (!carries.heldBack) l?.targetBps else grown.worst(VideoLadder.UP_AFTER_MS, nowMs())
            val step = ladder.allow(largest, nowMs(), !carries.heldBack, climbTo = if (waiting || carries.fellJustNow(nowMs())) minOf(ladder.step, largest) else most(enough))
            if (step != was) say(was, step, "path ${l?.path ?: "-"}, target ${word?.targetBps ?: "-"} (held at ${l?.targetBps ?: "-"}), at most ${largest.lines}")
        }
        if (lossSaid) {
            lossSaid = false
            moved("pictures were lost") { ladder.lost(nowMs()) }
            // One asked for at the very beginning is somebody's first, and ends nothing.
            if (!ladder.quick) carries.complained(nowMs())
        }
        val step = ladder.step
        val steps = today.now(l?.targetBps, word?.targetBps, nowMs())
        val level = room.now(l?.targetBps, word?.targetBps, nowMs(), if (follows) null else bits.unasked.toLong())
        if (level != sent) {
            sent = level
            paused = level == Sent.OFF
            val now = when (level) { Sent.OFF -> "not sent: too little is left for it"; Sent.SMALL -> "sent small"; Sent.USUAL -> "sent as usual" }
            PlatformLogger.i("CallVideo", "[video] ${kind.name.lowercase()} $now (${l?.targetBps ?: "no limit"})")
        }
        if (paused) { rate = 0; return null }
        val box = when (val s = said) {
            SendAs.NothingFits -> { rate = 0; return null }
            is SendAs.Today -> todayBox(kind, s.maxHeight)
            is SendAs.Large -> step.box(kind)
        }.let { if (level == Sent.SMALL) VideoBox(minOf(it.longSide, VideoBox.SMALL_CAMERA.longSide), minOf(it.shortSide, VideoBox.SMALL_CAMERA.shortSide)) else it }
        // At today's size a share comes as often as its source gives it, as ever.
        val perSecond = pace?.takeIf { codec != null && step > VideoStep.TODAY }?.let { SharePace.carried(target.worst(LEAVE_AFTER_MS, nowMs()), step, it.perSecond) }
        rate = when {
            level == Sent.SMALL -> CallBitrate.SMALL_CAMERA
            // The steps are of the larger rate and miss this one: 80 fits into 80, though the step under it is 50.
            codec == null && follows -> maxOf(steps, least())
            codec == null -> if ((l?.targetBps ?: Long.MAX_VALUE) >= bits.unasked) bits.unasked else minOf(steps, bits.unasked)
            else -> rateFor(step, l).let { r -> if (perSecond == null) r else minOf(r, step.bps / 30 * perSecond) }
                // This encoder takes another rate while it runs, so a dip is obeyed at once.
                .let { r -> minOf(r.toLong(), word?.targetBps ?: r.toLong()).toInt().coerceAtLeast(least()) }
        }
        val wanted = codec to if (codec == null) rate else 0
        val another = wanted != openedFor
        openedFor = wanted
        return Now(box, step, rate, if (codec != null) l?.frameBudgetBytes else null, another, perSecond)
    }

    /** Under this the usual picture is not sent at all, so no encoder is asked for less. */
    private fun least(): Int = if (kind.isShare) 100_000 else minOf(CallBitrate.PHONE_CAMERA, bits.unasked)

    fun encoded(keptUp: Boolean) = moved(if (keptUp) "nothing complained" else "the encoder or the way to the node is behind") { ladder.encoded(keptUp, nowMs()) }

    fun overBudget() = moved("a picture over the frame budget") { ladder.overBudget(nowMs()) }

    private inline fun moved(why: String, act: () -> VideoStep) {
        val was = ladder.step
        val step = act()
        if (step < was) carries.complained(nowMs())
        if (step != was) say(was, step, why)
    }

    private fun say(was: VideoStep, step: VideoStep, why: String) =
        PlatformLogger.i("CallVideo", "[video] ${kind.name.lowercase()} step ${was.lines} to ${step.lines}: $why")
}
