package ai.ciris.mobile.shared.calls.media

/**
 * What this device says it can show, while the call goes on (CSD-134 §2.9): less when the others' sound comes late, and
 * more again, a step at a time, when it has been well for a while. The senders see only the smallest that everybody
 * shows, so this is how a listener makes a picture smaller for the sake of the sound. What the device can show at its
 * best may change too: a computer that finds out that it has to draw the old way shows less from then on.
 *
 * A function of what it is told, with the time handed in.
 */
class ShowsNow(
    /** What the device can show at its best, now. The first answer is what it said when it joined. */
    private val best: () -> List<Shows>,
) {
    private var cap = CAPS.first()
    private var said = best()
    private var saidMs: Long? = null
    private var badMs = Long.MIN_VALUE

    /** How it stands now: [lateMs], how much later the sound comes than it could. The list to say, whole as the route wants it, or null when there is nothing new to say. */
    fun look(lateMs: Long, nowMs: Long): List<Shows>? {
        val bad = lateMs >= LATE_MS
        if (bad || badMs == Long.MIN_VALUE) badMs = nowMs
        val sinceSaid = saidMs?.let { nowMs - it } ?: Long.MAX_VALUE
        if (sinceSaid < SAY_EVERY_MS) return null
        val at = CAPS.indexOf(cap)
        when {
            bad -> CAPS.getOrNull(at + 1)
            // Well for a while, since the last trouble and since the last word: one step more.
            nowMs - badMs >= WELL_MS && sinceSaid >= WELL_MS -> CAPS.getOrNull(at - 1)
            else -> null
        }?.let { cap = it }
        // A device that never showed more than this has nothing new to say by it.
        val now = list()
        if (now == said) return null
        said = now
        saidMs = nowMs
        return now
    }

    /** The list as it stands. A height nobody could name stays unnamed. */
    fun list(): List<Shows> = best().map { it.copy(maxHeight = it.maxHeight?.let { h -> minOf(h, cap) }) }

    companion object {
        private val CAPS = listOf(2160, 1080, 720, 480)
        /** Over what a call's own waiting ([AudioPlayout]) and a home network's unevenness make up. A judgement, to be measured. */
        const val LATE_MS = 400L
        const val SAY_EVERY_MS = 5_000L
        const val WELL_MS = 30_000L
    }
}

/**
 * How late the others' sound comes, against the earliest it came: each piece carries its sender's clock, so what the two
 * clocks differ by falls out. Two clocks also run apart, a second in some hours; so the earliest is let rise by
 * [DRIFT] of the time, and a lateness that never changes is forgotten after half an hour or more.
 */
class SoundLate {
    private class Voice { var earliest = Long.MAX_VALUE; var at = 0L; val recent = ArrayDeque<Pair<Long, Long>>() }
    private val voices = mutableMapOf<String, Voice>()

    /** A piece of [who]'s sound that was taken at [takenMs] by their clock arrived at [nowMs] by ours. */
    fun arrived(who: String, takenMs: Long, nowMs: Long) {
        val v = voices.getOrPut(who) { Voice() }
        val way = nowMs - takenMs
        v.earliest = if (v.earliest == Long.MAX_VALUE) way else minOf(v.earliest + (nowMs - v.at) * DRIFT / 1_000_000, way)
        // Whole pieces of a millisecond only: what is rounded away is kept for the next.
        if (v.at == 0L || (nowMs - v.at) * DRIFT >= 1_000_000 || way <= v.earliest) v.at = nowMs
        v.recent.addLast(nowMs to way - v.earliest)
        while (nowMs - v.recent.first().first > LAST_MS) v.recent.removeFirst()
    }

    /** The latest of the voices heard in the last second, each by the middle of its pieces: one late piece is no lateness. */
    fun nowMs(nowMs: Long): Long = voices.values.maxOfOrNull { v ->
        val late = v.recent.filter { nowMs - it.first <= LAST_MS }.map { it.second }.sorted()
        if (late.size < ENOUGH) 0 else late[late.size / 2]
    } ?: 0

    fun clear() = voices.clear()

    private companion object {
        /** In millionths: more than two clocks of ordinary devices run apart. */
        const val DRIFT = 200L
        const val LAST_MS = 1_000L
        const val ENOUGH = 10
    }
}
