package ai.ciris.mobile.shared.models.chat

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** What stands in the transcript, as far as putting it in runs goes. */
sealed interface ChatItem {
    val key: String
    val at: Instant?

    /** [speaker]: who says it, null where that isn't known, which never joins a run. */
    data class Said(override val key: String, override val at: Instant?, val speaker: String?) : ChatItem

    /** Anything else: a file somebody added, a call, the device's own note, a message somebody blocked is behind. */
    data class Note(override val key: String, override val at: Instant?) : ChatItem
}

/** Where one item stands: under a new day's line, and where in its run. */
data class ChatPlace(val key: String, val newDay: LocalDate?, val first: Boolean, val last: Boolean)

/** One person's messages stand together while no more than this lies between two of them. */
const val RUN_GAP_MINUTES = 5

/**
 * The transcript in days and runs (CSD-091 §2.5). A run is one speaker's messages with nothing between them, on one day,
 * no more than [RUN_GAP_MINUTES] apart; its first carries the name, its last the time. A message with no readable time
 * stands by itself: it is never given a neighbour's.
 */
fun chatPlaces(items: List<ChatItem>, zone: TimeZone = TimeZone.currentSystemDefault()): List<ChatPlace> {
    fun day(i: ChatItem) = i.at?.toLocalDateTime(zone)?.date
    fun joined(a: ChatItem?, b: ChatItem?): Boolean =
        a is ChatItem.Said && b is ChatItem.Said && a.speaker != null && a.speaker == b.speaker &&
            a.at != null && b.at != null && day(a) == day(b) && (b.at - a.at).inWholeMinutes in 0..RUN_GAP_MINUTES
    var shownDay: LocalDate? = null
    return items.mapIndexed { n, item ->
        val d = day(item)
        val newDay = d?.takeIf { it != shownDay }
        if (d != null) shownDay = d
        ChatPlace(item.key, newDay, first = !joined(items.getOrNull(n - 1), item), last = !joined(item, items.getOrNull(n + 1)))
    }
}
