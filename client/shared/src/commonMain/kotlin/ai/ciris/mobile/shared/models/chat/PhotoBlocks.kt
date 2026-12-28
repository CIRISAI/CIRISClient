package ai.ciris.mobile.shared.models.chat

import kotlinx.datetime.Instant

/** A photo of the transcript, as far as putting it beside others goes: who sent it and when; [day] is its day in the chat. */
data class BlockPhoto(val by: String, val at: Instant?, val day: Any?)

/** The most photos in one block, and the most seconds from one to the next in it: those chosen together go straight after each other. */
const val PHOTO_BLOCK = 4
const val PHOTO_BLOCK_SECONDS = 10L

/**
 * Which rows are drawn together as one block (CSD-091 section 2.6): two to [PHOTO_BLOCK] photos by one person, one after the other with
 * nothing between them, on one day, no more than [PHOTO_BLOCK_SECONDS] apart. [rows] has null for every row that is no photo.
 * The answer names the first and the last row of each block; a photo that stands alone is in none.
 */
fun photoBlocks(rows: List<BlockPhoto?>): List<IntRange> {
    val out = mutableListOf<IntRange>()
    var from = 0
    while (from < rows.size) {
        var to = from
        while (to + 1 < rows.size && to - from + 1 < PHOTO_BLOCK && together(rows[to], rows[to + 1])) to++
        if (to > from) out += from..to
        from = to + 1
    }
    return out
}

private fun together(a: BlockPhoto?, b: BlockPhoto?): Boolean =
    a != null && b != null && a.by.isNotBlank() && a.by == b.by && a.day == b.day && a.at != null && b.at != null &&
        (b.at - a.at).inWholeSeconds in 0..PHOTO_BLOCK_SECONDS
