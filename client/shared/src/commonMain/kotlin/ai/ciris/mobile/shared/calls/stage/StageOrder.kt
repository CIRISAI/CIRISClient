package ai.ciris.mobile.shared.calls.stage

/**
 * The order of the tiles (CSD-134 §2.8): as this device first saw the people, those already there by their keys. The
 * node sends no time of joining, and its list whole each time, so the list is compared by key and a tile that stays
 * keeps its place.
 */
object StageOrder {
    /** [now] in the order of [before]; who is new comes after, by key; who left goes. */
    fun settle(before: List<String>, now: Collection<String>): List<String> {
        val here = now.toSet()
        val kept = before.filter { it in here }
        return kept + (here - kept.toSet()).sorted()
    }

    const val SWAP_EVERY_MS = 3_000L

    /**
     * [speaker] changes places with whoever among the first [firstPage] has been silent longest, when they have no tile
     * there: the order after, or null for no change. Someone who never spoke has been silent longest, and of two the
     * later in the order gives way, so the first tiles stay.
     */
    fun bringIn(
        order: List<String>,
        firstPage: Int,
        speaker: String?,
        lastSpokeMs: Map<String, Long>,
        lastSwapMs: Long?,
        nowMs: Long,
        keep: Set<String> = emptySet(),
    ): List<String>? {
        val from = order.indexOf(speaker ?: return null)
        if (from < firstPage || firstPage <= 0) return null
        if (lastSwapMs != null && nowMs - lastSwapMs < SWAP_EVERY_MS) return null
        val to = (0 until minOf(firstPage, order.size)).filter { order[it] !in keep }
            .maxWithOrNull(compareBy<Int> { -(lastSpokeMs[order[it]] ?: Long.MIN_VALUE / 2) }.thenBy { it }) ?: return null
        return order.toMutableList().also { it[to] = order[from]; it[from] = order[to] }
    }
}

/**
 * Who speaks, worked out on this device from the sound it plays (CSD-134 §2.8). Nothing here is sent or logged.
 * A frame is loud when its mean level is over [FLOOR]; someone speaks after [FRAMES] loud frames, and goes on
 * speaking through a gap of [GAP_MS], which is a breath and not an end.
 */
class SpeakingSense {
    private class Voice(var loud: Int = 0, var lastLoudMs: Long = Long.MIN_VALUE / 2, var since: Long? = null)

    private val voices = mutableMapOf<String, Voice>()

    fun heard(who: String, level: Double, nowMs: Long) {
        val v = voices.getOrPut(who) { Voice() }
        if (nowMs - v.lastLoudMs > GAP_MS) { v.loud = 0; v.since = null }
        if (level < FLOOR) return
        v.loud++
        v.lastLoudMs = nowMs
        if (v.loud >= FRAMES && v.since == null) v.since = nowMs
    }

    fun forget(who: String) { voices.remove(who) }

    /** Who speaks at [nowMs], with since when. */
    fun speaking(nowMs: Long): Map<String, Long> =
        voices.mapNotNull { (k, v) -> v.since?.takeIf { nowMs - v.lastLoudMs <= GAP_MS }?.let { k to it } }.toMap()

    companion object {
        /** Mean of a frame's absolute samples: speech is in the thousands, a quiet room in the tens. */
        const val FLOOR = 350.0
        const val FRAMES = 3
        const val GAP_MS = 600L

        fun level(pcm: ShortArray): Double {
            if (pcm.isEmpty()) return 0.0
            var sum = 0L
            for (s in pcm) sum += if (s < 0) -s.toInt() else s.toInt()
            return sum.toDouble() / pcm.size
        }
    }
}

/** Who has the large place while nobody is picked: after [TAKE_MS] of speech, kept for at least [HOLD_MS]. */
data class SpeakerPick(val who: String? = null, val sinceMs: Long = 0) {
    /** [speaking] is who speaks now, with since when; oneself is not in it. */
    fun next(speaking: Map<String, Long>, here: Set<String>, nowMs: Long): SpeakerPick {
        val now = if (who != null && who !in here) SpeakerPick() else this
        if (now.who != null && nowMs - now.sinceMs < HOLD_MS) return now
        if (now.who != null && now.who in speaking) return now
        // Who has spoken longest takes the place; of two, the key decides, so two looks give one answer.
        val next = speaking.filter { (k, since) -> k in here && nowMs - since >= TAKE_MS }.entries
            .sortedWith(compareBy({ it.value }, { it.key })).firstOrNull()?.key
        return if (next == null || next == now.who) now else SpeakerPick(next, nowMs)
    }

    companion object {
        const val TAKE_MS = 1_500L
        const val HOLD_MS = 3_000L
    }
}

/** "You're muted": said once for each time the person speaks while Mute is on, until they have been silent. */
class MutedSpeech(private val sense: SpeakingSense = SpeakingSense()) {
    private var said = false

    /** True while the notice is due. [level] is the microphone's own frame; it is kept nowhere. */
    fun heard(level: Double, muted: Boolean, nowMs: Long): Boolean {
        if (!muted) { sense.forget(ME); said = false; return false }
        sense.heard(ME, level, nowMs)
        val since = sense.speaking(nowMs)[ME]
        if (since == null) said = false else if (nowMs - since >= AFTER_MS) said = true
        return said
    }

    private companion object {
        const val ME = "me"
        const val AFTER_MS = 700L
    }
}
