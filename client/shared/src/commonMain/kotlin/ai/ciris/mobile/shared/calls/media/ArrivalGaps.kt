package ai.ciris.mobile.shared.calls.media

/**
 * The longest time without a piece from each sender, for the log: both apps of a call say it, so both directions are seen.
 * Numbers only. A sender is the first, second, third one heard in this call, never a name or an id.
 */
class ArrivalGaps {
    enum class What { VOICE, PICTURES, SCREEN }

    private class Way { var last = 0L; var longest = 0L }
    private val senders = LinkedHashMap<String, MutableMap<What, Way>>()

    fun arrived(who: String, what: What, nowMs: Long) {
        val ways = senders.getOrPut(who) { mutableMapOf() }
        val w = ways[what]
        if (w == null) ways[what] = Way().also { it.last = nowMs }
        else {
            w.longest = maxOf(w.longest, nowMs - w.last)
            w.last = nowMs
        }
    }

    /**
     * What it was since the last line, a silence that still goes on counted as long as it is by now. Null where nothing has come yet.
     * What has been gone for [GONE_MS] is left out until it comes again: a camera turned off, or somebody who left.
     */
    fun line(nowMs: Long): String? = senders.values.mapIndexedNotNull { i, ways ->
        ways.entries.sortedBy { it.key }.mapNotNull { (what, w) ->
            val now = nowMs - w.last
            if (now > GONE_MS) { w.longest = 0; return@mapNotNull null }
            "${what.name.lowercase()} ${maxOf(w.longest, now)}".also { w.longest = 0 }
        }.takeIf { it.isNotEmpty() }?.joinToString(" ", prefix = "${i + 1}: ")
    }.takeIf { it.isNotEmpty() }?.joinToString(" | ")

    companion object {
        const val EVERY_MS = 5_000L
        const val GONE_MS = 30_000L
    }
}
