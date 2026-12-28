package ai.ciris.mobile.shared.calls.media

/*
 * How large a picture this device sends, up to 4K (CSD-134 §2.9). Functions of
 * what the node, the encoder and the system say, with the time handed in: nothing
 * here reads a clock, a socket or a device.
 */

/** The node's `video_limits` on the call's socket. A node that sends none is an older one: today's sizes. */
data class VideoLimits(
    /** Every device in the call takes large frames now. It can change in the middle, both ways. */
    val largeFrames: Boolean,
    /** The largest single frame, a keyframe included, that reaches everybody; null where the node named none. */
    val frameBudgetBytes: Int?,
    /** Null: no limit. */
    val targetBps: Long?,
    /** `local`, `direct`, `relayed`, `unknown`, or null while nobody is linked: the worst among the members ([lineOf]). */
    val path: String?,
    /**
     * What ALL the other devices can show: per codec the smallest height anybody named, null where
     * nobody named one. Null itself: the node has not said (nobody else yet, or an earlier node).
     * Empty: nothing fits everybody.
     */
    val shows: List<Shows>? = null,
    /** How many of the other devices have not said what they show: older ones, or their word is on its way. */
    val silent: Int = 0,
    /** [targetBps] is what this device allows itself on the way there ([VideoLimits.onItsWay]), and no word about the line. */
    val ownLimit: Boolean = false,
)

/** One codec a device can show, and the largest SHORTER side it manages; null where that is not known. */
data class Shows(val codec: String, val maxHeight: Int?)

/** What a stream is sent as, before the line, the battery and the encoder have their say. */
sealed interface SendAs {
    /** AV1 at today's size, and no higher than [maxHeight] where a device named one. */
    data class Today(val maxHeight: Int? = null) : SendAs
    /** [codec], one this device can send large, up to [maxHeight] lines. */
    data class Large(val codec: String, val maxHeight: Int) : SendAs
    /** Nothing this device sends can be shown by everybody: the person is told. */
    data object NothingFits : SendAs
}

/**
 * The one place that decides what everybody can show (CSD-134 §2.9; settled with CIRISServer
 * 2026-12-25). [large] is what this device can encode at more than today's size, best first.
 */
fun sendAs(limits: VideoLimits?, large: List<String>): SendAs {
    val shows = limits?.shows ?: return SendAs.Today()
    val av1 = shows.firstOrNull { it.codec == AV1 }
    if (limits.silent > 0) return SendAs.Today(av1?.maxHeight)
    if (shows.isEmpty()) return SendAs.NothingFits
    val best = large.mapNotNull { mine -> shows.firstOrNull { it.codec == mine && (it.maxHeight ?: 0) >= VideoStep.P720.lines } }
        .maxByOrNull { it.maxHeight ?: 0 }
    if (best != null) return SendAs.Large(best.codec, best.maxHeight ?: 0)
    // Every device sends AV1 at today's size; where somebody cannot show even that, nothing fits.
    return if (av1 != null) SendAs.Today(av1.maxHeight) else SendAs.NothingFits
}

const val AV1 = "av1"
const val H264 = "h264"

/** The box of a picture sent as today, made smaller where a device named less. Even, as every size is. */
fun todayBox(kind: VideoKind, maxHeight: Int?): VideoBox {
    val box = VideoBox.of(kind)
    // The height named is the picture's shorter side, whatever its shape: a wide screen keeps its width to it.
    return VideoBox(box.longSide, minOf((maxHeight ?: return box).coerceAtLeast(2), box.shortSide))
}

/**
 * One step: [lines] is the picture's short side at most, [longSide] its long one.
 * [bps] is asked of the encoder at 30 pictures a second. The 2160 and 1080 rates
 * are measured (`spike/video4k`, H.264 by Apple's encoder); 1440 lies between them
 * by judgement. Under [enoughBps], 60 % of it, the next
 * smaller size is taken to look better: a judgement too.
 */
enum class VideoStep(val lines: Int, val longSide: Int, val bps: Int) {
    /** The sizes of [VideoBox.CAMERA] and [VideoBox.SHARE], which every version sends. */
    TODAY(480, 640, CallBitrate.FOLLOWED_CAMERA),
    /** Where every large stream begins: small enough for most uplinks to carry it beside the sound. */
    P720(720, 1280, 2_500_000),
    P1080(1080, 1920, 8_000_000),
    P1440(1440, 2560, 12_000_000),
    P2160(2160, 3840, 20_000_000);

    val enoughBps: Long get() = if (this == TODAY) 0 else bps * 6L / 10

    /** The room a picture of [kind] has at this step. */
    fun box(kind: VideoKind): VideoBox = when {
        this == TODAY -> VideoBox.of(kind)
        // A share has 1280 both ways today, whatever its shape: the first large step is never less than that.
        this == P720 && kind.isShare -> VideoBox.SHARE
        else -> VideoBox(longSide, lines)
    }

    companion object {
        /** The smallest large step that holds a picture of [size] whole; the largest one where none does. */
        fun holding(size: VideoSize): VideoStep = entries.firstOrNull {
            it > TODAY && minOf(size.width, size.height) <= it.lines && maxOf(size.width, size.height) <= it.longSide
        } ?: P2160
    }

    fun down(): VideoStep = entries[(ordinal - 1).coerceAtLeast(0)]
    fun up(): VideoStep = entries[(ordinal + 1).coerceAtMost(entries.size - 1)]
}

/** What the system says of this device: nothing of it is sent anywhere. */
enum class DeviceHeat { COOL, WARM, HOT }

data class DevicePower(val onBattery: Boolean = false, val heat: DeviceHeat = DeviceHeat.COOL) {
    companion object {
        /**
         * Apple's four words for heat (`NSProcessInfo.thermalState`): nominal, fair, serious, critical. "Fair" is a computer at
         * work, its system asks for nothing yet; from "serious" on it asks apps to do less.
         */
        fun appleHeat(state: Long): DeviceHeat = when {
            state >= 3 -> DeviceHeat.HOT
            state == 2L -> DeviceHeat.WARM
            else -> DeviceHeat.COOL
        }
    }
}

/** Asks the system no more than once in [EVERY_MS]: the answer is wanted for every picture. */
class PowerNow(private val nowMs: () -> Long, private val ask: () -> DevicePower) {
    private var last = DevicePower()
    private var askedMs: Long? = null
    fun get(): DevicePower {
        val now = nowMs()
        if (askedMs?.let { now - it < EVERY_MS } != true) {
            askedMs = now
            last = ask()
        }
        return last
    }
    private companion object { const val EVERY_MS = 5_000L }
}

/**
 * The most a stream may climb to, by the node's word for the way. No word is a proof of what the line carries, and no line begins at
 * full rate: with an uplink of 10 Mbit/s and a picture of 21, 9 of 100 pieces of the SOUND arrived, three seconds late, and nothing
 * told the sender for 45 s (measured by the server's session, 2026-12-25). `local` says only that nothing is in between: a home
 * network, or a device that was dialled over the internet (CIRISServer, 2026-12-26). So it climbs as `direct` does ([LineRate]). On
 * `relayed` somebody else's line carries the call, so it stays at 720 lines ([OTHERS_LINE_BPS]). `unknown` counts as that: a direct
 * way between two networks always reads `direct`, so it is a relay, or one network that has no entry for it (CIRISServer, 2026-12-27).
 * So does a word this client does not know. Nobody linked: today's size.
 */
fun lineOf(path: String?): VideoStep = when (path) {
    "local", "direct" -> VideoStep.P2160
    null -> VideoStep.TODAY
    else -> VideoStep.P720
}

/** The most this device's camera and shared screen ask for together where somebody else's line may carry them (agreed with CIRISServer, 2026-12-27). */
const val OTHERS_LINE_BPS = 1_500_000L

/** The node's word with that limit in it. It is a lower total from before it is divided, so whoever reads a rate reads this one. */
fun VideoLimits.onItsWay(): VideoLimits {
    val most = OTHERS_LINE_BPS + SendSplit.SOUND_BPS
    val named = targetBps
    return if (path == null || lineOf(path) > VideoStep.P720 || named != null && named <= most) this else copy(targetBps = most, ownLimit = true)
}

/** The largest step allowed now, whatever the encoder manages. */
fun largestStep(
    limits: VideoLimits?,
    power: DevicePower,
    /** This is the camera, and this device shares a screen as well: one encoder does both. */
    besideShare: Boolean,
    /** The lines [sendAs] allows; 0 where the stream goes as today. */
    shownLines: Int,
): VideoStep {
    // Without large frames for everybody a large picture mostly does not arrive: with one side on 0.7.9 the server
    // measured 1080 lines at 3 Mbit/s arriving to 37 to 68 of 100, and 4K at 20 to 6. So it is today's size and rate.
    if (limits == null || !limits.largeFrames || shownLines < VideoStep.P720.lines) return VideoStep.TODAY
    var most = lineOf(limits.path)
    while (most.lines > shownLines) most = most.down()
    if (power.onBattery || power.heat == DeviceHeat.WARM) most = minOf(most, VideoStep.P1080)
    if (power.heat == DeviceHeat.HOT || besideShare) most = minOf(most, VideoStep.P720)
    val target = limits.targetBps ?: return most
    while (target < most.enoughBps) most = most.down()
    return most
}

/**
 * The node's `target_bps` is for EVERYTHING this device sends, the sound counted in and not taken off (CIRISEdge, e395df7f).
 * This is the one place that divides it (CSD-134 §2.9): the sound first, then a shared screen, then the camera from what is
 * left, which beside a share is a little at least, or nothing. No margin of our own: the node's number has one.
 */
class SendSplit {
    /** Beside a shared screen: there is enough that the person's small picture stays. */
    @kotlin.concurrent.Volatile
    private var both = true

    /** What is left after the sound; [both] is looked at again with it. */
    private fun left(total: Long): Long {
        val left = (total - SOUND_BPS).coerceAtLeast(0)
        both = left >= if (both) BOTH_FROM_BPS else BOTH_AGAIN_BPS
        return left
    }

    /** [said] for one stream: the limit of the way there first, then this stream's part of it. [shareAsks] as in [camera]. */
    fun part(said: VideoLimits, kind: VideoKind, shareAsks: Int?): VideoLimits =
        said.onItsWay().let { it.copy(targetBps = if (kind.isShare) share(it.targetBps) else camera(it.targetBps, shareAsks)) }

    /** The shared screen's part: all that is left, less what the camera keeps while there is enough for both. */
    fun share(total: Long?): Long? = total?.let { left(it) - if (both) CAMERA_KEEPS_BPS else 0 }

    /**
     * The camera's part. [shareAsks]: what the shared screen's encoder is asked for now; null where nothing is shared, or where it
     * is and is not sent ([StreamSizing.asks]): else both would wait for room that the other one keeps. Without a
     * number the two climb as one: the camera has a quarter of what the share has got to.
     */
    fun camera(total: Long?, shareAsks: Int?): Long? = when {
        total == null -> shareAsks?.let { maxOf(it / 4L, CAMERA_KEEPS_BPS) }
        shareAsks == null -> (total - SOUND_BPS).coerceAtLeast(0)
        else -> left(total).let { l -> if (both) (l - shareAsks).coerceAtLeast(0) else 0 }
    }

    companion object {
        /** One Opus stream of 28 kbit/s in 50 pieces a second, with what each is wrapped in. */
        const val SOUND_BPS = 50_000L
        const val CAMERA_KEEPS_BPS = 150_000L
        /** Measured with a page of small text, standing and scrolling, 2026-12-25: at 850 kbit/s it reads as at 1,000, both at 1080 lines. */
        const val BOTH_FROM_BPS = 1_000_000L
        /** Once the share runs alone, clearly more than that before the camera is beside it again. */
        const val BOTH_AGAIN_BPS = 1_250_000L
    }
}

/** What the encoder is asked for at [step]: never over what the stream has of the node's word. */
fun rateFor(step: VideoStep, limits: VideoLimits?): Int =
    minOf(step.bps.toLong(), limits?.targetBps ?: Long.MAX_VALUE).toInt()

/** A whole screen or one window: it is read, so its lines matter more than how often it comes. */
val VideoKind.isShare: Boolean get() = this == VideoKind.SCREEN || this == VideoKind.WINDOW

/** How many pictures a second a share sends: 30, then 15, then 5, before a line of it is given up. */
class SharePace {
    private var at = 0
    val perSecond: Int get() = PACES[at]
    val whole: Boolean get() = at == 0
    /** Fewer; false where there are no fewer. */
    fun less(): Boolean = (at < PACES.size - 1).also { if (it) at++ }
    fun more() { if (at > 0) at-- }

    companion object {
        private val PACES = listOf(30, 15, 5)
        const val LEAST = 5
        /** The most a rate of [bps] carries at [step], no more than [perSecond]. */
        fun carried(bps: Long?, step: VideoStep, perSecond: Int): Int =
            PACES.filter { it <= perSecond }.firstOrNull { bps == null || bps >= step.enoughBps * it / 30 } ?: LEAST
    }
}

/**
 * The step one stream is at. Down is quick and up is slow, and a step that failed
 * is left alone for longer each time, so a call settles and does not swing.
 */
class VideoLadder(
    first: VideoStep = VideoStep.TODAY,
    /** What gives way before the size does, and is given back before the next size: a share's pictures a second ([SharePace]). */
    private val pace: SharePace? = null,
) {
    var step: VideoStep = first
        private set
    private var most: VideoStep = first
    private var started = false

    /** The last time there was a reason to go down, or the step changed. */
    private var quietSinceMs = 0L
    private var slowSinceMs: Long? = null
    /** Steps that failed here: when each may be tried again, and how long the next wait is. */
    private val resting = mutableMapOf<VideoStep, Long>()
    private val rest = mutableMapOf<VideoStep, Long>()

    private var begunMs = 0L
    private var changedMs = 0L
    /** The first climb. The first complaint, or a number that holds it back, ends it, and from then on every step is a slow one. */
    var quick = false
        private set

    /**
     * The most that is allowed now ([largestStep]). Less takes effect at once; more is climbed to, from [BEGINS] on.
     * [quickly]: nothing has held this stream back yet. [climbTo]: how far to climb, where that is less
     * than what may stay: a line whose rate swings carries a size it is at, and not yet the next.
     */
    fun allow(largest: VideoStep, nowMs: Long, quickly: Boolean = false, climbTo: VideoStep = largest): VideoStep {
        most = minOf(largest, climbTo)
        if (!started) {
            // Today's size is no beginning: once more is allowed, the stream begins then.
            started = largest > VideoStep.TODAY
            var first = minOf(largest, BEGINS)
            // After a link that dropped: what failed a moment ago is not begun with again.
            while (first > VideoStep.TODAY && rests(first, nowMs)) first = first.down()
            begunMs = nowMs
            quick = quickly
            go(first, nowMs)
        } else {
            // The word for the way got worse in the middle: what has proved itself stays, and the rest is climbed slowly.
            if (!quickly) quick = false
            if (step > largest) { quick = false; go(largest, nowMs) }
        }
        return step
    }

    /** Nobody is linked: the next line begins anew. */
    fun unlinked() { started = false }

    /** Not the time to climb: something complains, though not enough to go down. */
    fun hold(nowMs: Long) { quietSinceMs = nowMs; quick = false }

    /**
     * Something did not arrive: the node asked for a keyframe, and no link had just come up. Once is chance, and only ends
     * the climb for a while; twice within [LOST_WITHIN_MS] is too much for the way there, and one step down. Not in the
     * first moments, where a keyframe is asked for because somebody has none yet; and not for what was already on its way
     * when the size last changed.
     */
    fun lost(nowMs: Long): VideoStep {
        if (nowMs - begunMs < BEGINNING_MS) return step
        hold(nowMs)
        if (nowMs - changedMs < ON_ITS_WAY_MS) return step
        val before = lostMs
        lostMs = nowMs
        if (before != null && nowMs - before <= LOST_WITHIN_MS) {
            lostMs = null
            failed(nowMs)
        }
        return step
    }
    private var lostMs: Long? = null

    /** A link that had died is back: what it died of is not sent into it again. From [BEGINS] on, slowly, and the size it had rests first. */
    fun linkBack(nowMs: Long): VideoStep {
        hold(nowMs)
        if (step > BEGINS) {
            rested(nowMs)
            go(BEGINS, nowMs)
        }
        return step
    }

    /** One picture went its way; [keptUp] is false when the encoder or the way to the node took longer than a picture may, or it was left out for that. */
    fun encoded(keptUp: Boolean, nowMs: Long): VideoStep {
        if (keptUp) {
            slowSinceMs = null
            return climb(nowMs)
        }
        val since = slowSinceMs ?: nowMs.also { slowSinceMs = it }
        // One late picture is nothing (a new encoder's first one always is); a spell of them is a complaint.
        if (nowMs - since >= SPELL_MS) hold(nowMs)
        if (nowMs - since >= SLOW_MS) failed(nowMs)
        return step
    }

    /** One picture came out larger than the node takes. It was not sent. */
    fun overBudget(nowMs: Long): VideoStep {
        // Fewer pictures make none of them smaller.
        failed(nowMs, sizeOnly = true)
        return step
    }

    private fun rests(step: VideoStep, nowMs: Long): Boolean = resting[step]?.let { nowMs < it } == true

    private fun climb(nowMs: Long): VideoStep {
        val next = step.up()
        if (pace != null && !pace.whole && step > VideoStep.TODAY) {
            if (nowMs - quietSinceMs >= UP_AFTER_MS) { pace.more(); quietSinceMs = nowMs }
            return step
        }
        if (step < most && nowMs - quietSinceMs >= (if (quick) QUICK_UP_AFTER_MS else UP_AFTER_MS) && !rests(next, nowMs)) go(next, nowMs)
        return step
    }

    private fun failed(nowMs: Long, sizeOnly: Boolean = false) {
        quick = false
        // Today's size is the floor: there is nothing under it to go to.
        if (step == VideoStep.TODAY) return
        if (!sizeOnly && pace?.less() == true) {
            changedMs = nowMs
            hold(nowMs)
            slowSinceMs = null
            return
        }
        rested(nowMs)
        go(step.down(), nowMs)
    }

    /** The size it is at is left alone for a while, longer each time. */
    private fun rested(nowMs: Long) {
        val wait = rest[step] ?: FIRST_REST_MS
        resting[step] = nowMs + wait
        rest[step] = (wait * 2).coerceAtMost(LONGEST_REST_MS)
    }

    private fun go(to: VideoStep, nowMs: Long) {
        if (to != step) changedMs = nowMs
        step = to
        quietSinceMs = nowMs
        slowSinceMs = null
    }

    companion object {
        /** Measured by CIRISServer: two keyframes asked for in a call where all was well, at its start; 6 to 19 where the line was too small. */
        const val LOST_WITHIN_MS = 5_000L
        const val SPELL_MS = 250L
        const val SLOW_MS = 2_000L
        const val UP_AFTER_MS = 10_000L
        /**
         * Longer than a warning takes: the first `target_bps` on a line that is too slow came after 1.1 to 2.8 s (measured
         * 2026-12-25). The rate climbs in the same beat ([LineRate]), and a size waits for its rate as well: 4K stands after 21 s.
         */
        const val QUICK_UP_AFTER_MS = 3_500L
        const val FIRST_REST_MS = 30_000L
        const val LONGEST_REST_MS = 120_000L
        val BEGINS = VideoStep.P720
        /**
         * What a stream asks for at first, whatever the node says, and climbs from ([LineRate]): what comes before the first word goes
         * into the line unseen, and on a slow one it is the sound that waits (CIRISServer, 2026-12-25: begin at 1 to 2 Mbit/s).
         * At 720 lines Apple's encoder makes a decent picture of it: likeness 0.95, at 2.5 Mbit/s 0.97, at 1 Mbit/s 0.93.
         */
        const val BEGIN_BPS = 1_500_000
        /** A keyframe asked for this soon after the beginning is somebody's first, not a loss. */
        const val BEGINNING_MS = 2_000L
        /** What was sent before a change of size may still be missed this long after it. The node asks at most once a second. */
        const val ON_ITS_WAY_MS = 1_200L
    }
}

/**
 * What More says of the picture that goes out, in the words cameras are sold by:
 * null where the size has no such name. [sentWidth] and [sentHeight] are the encoded
 * picture's, which is never larger than its source, so "4K" is never a scaled-up picture.
 */
fun sizeName(sentWidth: Int, sentHeight: Int): String? {
    val long = maxOf(sentWidth, sentHeight)
    val short = minOf(sentWidth, sentHeight)
    return when {
        short >= 2160 && long >= 3840 -> "4K"
        short >= 1440 && long >= 2560 -> "1440p"
        short >= 1080 && long >= 1920 -> "1080p"
        short >= 720 && long >= 1280 -> "720p"
        else -> null
    }
}
