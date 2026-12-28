package ai.ciris.mobile.shared.calls.stage

import kotlin.math.max
import kotlin.math.min

/**
 * THE STAGE (CSD-134 §2.8): who is large, who is small, in which order and on which page.
 *
 * A function of what the call and the person say, with nothing drawn in it, so it is tested for one
 * person and for two hundred without a window. No number of people is a limit here: how many a call
 * holds and how many may be seen is the node's to say (`max_people`, `video_max_people`).
 */

/** The person's own choice; [AUTO] lets this device pick by how many are in the call. */
enum class Arrangement { AUTO, EVERYONE, FOCUS }

/** What a tile shows. A tile is keyed by [id], never by its place. */
sealed interface StageItem {
    val id: String

    data class Person(override val id: String) : StageItem
    /** One's own tile. */
    data class Self(override val id: String) : StageItem
    /** A shared screen or window, by its stream. */
    data class Share(override val id: String) : StageItem
}

data class StageInput(
    /** Everyone else, in the order this device keeps ([StageOrder]). */
    val others: List<String>,
    val self: String,
    /** The shares that live, oldest first. */
    val shares: List<String> = emptyList(),
    /** The person or the shared screen picked, who may be gone since. */
    val pinned: String? = null,
    /** Who holds the floor ([SpeakerPick]); never oneself. */
    val speaker: String? = null,
    val arrangement: Arrangement = Arrangement.AUTO,
    /** The stage's own size in dp, without the top line, the controls and a panel beside it. */
    val width: Float,
    val height: Float,
    val page: Int = 0,
)

enum class StripSide { NONE, SIDE, BOTTOM }

data class Stage(
    /** The large place; null when everyone is the same size. */
    val main: StageItem?,
    /** The small tiles, or all of them in the grid, in reading order. */
    val tiles: List<StageItem>,
    /** The grid's columns; 0 when there is no grid. */
    val columns: Int,
    val strip: StripSide,
    val page: Int,
    val pages: Int,
    /** How many people have no tile in the strip: "+30". */
    val more: Int,
    /** One's own picture stands in the corner of the large one. */
    val selfInCorner: Boolean = false,
) {
    /** What is on screen now, so what is decoded (CSD-134 §2.8, "What a picture costs"). */
    val drawn: List<StageItem> get() = listOfNotNull(main) + tiles
}

object StageRule {
    const val GAP = 8f
    /** A tile is not drawn narrower than this while there is another page to put it on. */
    const val MIN_TILE = 150f
    /** On a wide stage a tile is wider, so that a row holds at most [MAX_COLUMNS]. */
    const val MIN_WIDE_TILE = 190f
    const val MAX_COLUMNS = 5
    const val MAX_ROWS = 4
    const val STRIP_WIDTH = 142f
    const val STRIP_TILE_HEIGHT = 84f
    const val STRIP_TILE_WIDTH = 104f
    /** What a finger needs: on a low stage the strip's tiles are as low as this, and no lower. */
    const val LEAST_STRIP_TILE = 48f
    /** From this many others on, one person is large to begin with. */
    const val FOCUS_FROM = 5

    fun wide(width: Float, height: Float): Boolean = width > height

    /** How many tiles one page of the grid holds on a stage of this size: at least one. */
    fun capacity(width: Float, height: Float): Int = maxColumns(width, height) * maxRows(width, height)

    private fun maxColumns(w: Float, h: Float): Int {
        val least = if (wide(w, h)) MIN_WIDE_TILE else MIN_TILE
        return ((w + GAP) / (least + GAP)).toInt().coerceIn(1, MAX_COLUMNS)
    }

    private fun maxRows(w: Float, h: Float): Int {
        val least = if (wide(w, h)) MIN_WIDE_TILE * 9 / 16 else MIN_TILE * 3 / 4
        return ((h + GAP) / (least + GAP)).toInt().coerceIn(1, MAX_ROWS)
    }

    /** The columns that give [n] tiles the most room, a tile being at most 16:9 wide and never taller than 4:5. */
    fun columnsFor(n: Int, width: Float, height: Float): Int {
        if (n <= 1) return 1
        var best = 1
        var bestArea = -1f
        for (c in 1..min(n, maxColumns(width, height))) {
            val rows = (n + c - 1) / c
            val w = (width - (c - 1) * GAP) / c
            val h = (height - (rows - 1) * GAP) / rows
            if (h <= 0f) continue
            val usedW = min(w, h * 16 / 9)
            val usedH = min(h, w * 5 / 4)
            if (usedW * usedH > bestArea) { bestArea = usedW * usedH; best = c }
        }
        return best
    }

    /** How many tiles the strip beside or under the large place holds, "+30" included. */
    fun stripCapacity(width: Float, height: Float): Int {
        val room = if (wide(width, height)) (height + GAP) / (STRIP_TILE_HEIGHT + GAP) else (width + GAP) / (STRIP_TILE_WIDTH + GAP)
        val least = if (wide(width, height) && height < 2 * LEAST_STRIP_TILE + GAP) 1 else 2
        return room.toInt().coerceAtLeast(least)
    }
}

/** Where a page key goes: the arrow that points the way one reads turns forward. Pages go round. */
fun pageAfterArrow(page: Int, pages: Int, right: Boolean, rtl: Boolean): Int = turned(page, pages, if (right != rtl) 1 else -1)

/** [by] pages on from [page], round the end. */
fun turned(page: Int, pages: Int, by: Int): Int = if (pages <= 1) 0 else ((page + by) % pages + pages) % pages

fun stage(input: StageInput): Stage {
    val others = input.others.filter { it != input.self }.distinct()
    val shares = input.shares.distinct()
    val pinned = input.pinned?.takeIf { it in others || it == input.self }
    // A pick wins, of a person or of a shared screen. With none a shared screen stands large, of two that began at once the first.
    val share = input.pinned?.takeIf { it in shares } ?: shares.firstOrNull().takeIf { pinned == null }
    val speaker = input.speaker?.takeIf { it in others }
    val self = StageItem.Self(input.self)
    fun item(id: String): StageItem = if (id == input.self) self else StageItem.Person(id)

    val focus = pinned != null || share == input.pinned && share != null || when (input.arrangement) {
        // Chosen by the person, so it holds with a shared screen too.
        Arrangement.EVERYONE -> false
        Arrangement.FOCUS -> true
        Arrangement.AUTO -> shares.isNotEmpty() || others.size <= 1 || others.size >= StageRule.FOCUS_FROM
    }
    if (!focus) return everyone(shares, others, self, input)

    val main: StageItem = when {
        share != null -> StageItem.Share(share)
        pinned != null -> item(pinned)
        speaker != null -> item(speaker)
        // Nobody has spoken yet: the first in the order, so the place is never empty.
        others.isNotEmpty() -> item(others.first())
        else -> self
    }
    // Alone, or one other person and nothing else to show: the picture fills the stage.
    if (shares.isEmpty() && others.size <= 1) {
        val selfIsMain = main == self
        val small = if (selfIsMain && others.isNotEmpty()) listOf(item(others.first())) else emptyList()
        return Stage(main, small, 0, if (small.isEmpty()) StripSide.NONE else side(input), 0, 1, 0, selfInCorner = !selfIsMain)
    }

    // THE STRIP. The shares that are not large, the person picked, whoever speaks, then the rest in their order. One's own tile
    // is the last with a face, and "+30" stands after it.
    val lead = shares.filter { it != share }.map { StageItem.Share(it) } +
        listOfNotNull(pinned, speaker).distinct().filter { it != input.self }.map { item(it) }
    val faces = (lead + others.map { item(it) }).distinct().filter { it != main }
    val own = if (main == self) emptyList() else listOf(self)
    val room = StageRule.stripCapacity(input.width, input.height)
    if (faces.size + own.size <= room) return Stage(main, faces + own, 0, side(input), 0, 1, 0)
    // One tile and no more: another shared screen, else oneself. The others are behind the People control.
    if (room < 2) return Stage(main, (faces.filter { it is StageItem.Share } + own + faces).take(1), 0, side(input), 0, 1, 0)
    val places = max(0, room - own.size - 1)
    // Another shared screen is picked by its tile, so it has one before one's own picture does.
    val screens = faces.count { it is StageItem.Share }
    val mine = if (screens > places) emptyList() else own
    val short = faces.take(max(0, room - mine.size - 1))
    // The last place is the count's only where it counts somebody.
    val shown = if (faces.drop(short.size).any { it is StageItem.Person }) short else faces.take(room - mine.size)
    val hidden = faces.drop(shown.size).count { it is StageItem.Person }
    return Stage(main, shown + mine, 0, side(input), 0, 1, hidden)
}

private fun side(input: StageInput): StripSide =
    if (StageRule.wide(input.width, input.height)) StripSide.SIDE else StripSide.BOTTOM

/** The grid: what is shared, then the people. One's own tile is the last of the first page, wherever the others stand. */
private fun everyone(shares: List<String>, others: List<String>, self: StageItem.Self, input: StageInput): Stage {
    val room = StageRule.capacity(input.width, input.height)
    val all: List<StageItem> = shares.map { StageItem.Share(it) } + others.map { StageItem.Person(it) }
    if (all.size + 1 <= room || room < 2) {
        // A stage with room for one tile still shows everyone: one after another, a page each.
        val tiles: List<StageItem> = all + self
        if (tiles.size <= room) {
            return Stage(null, tiles, StageRule.columnsFor(tiles.size, input.width, input.height), StripSide.NONE, 0, 1, 0)
        }
        val page = input.page.coerceIn(0, tiles.size - 1)
        return Stage(null, listOf(tiles[page]), 1, StripSide.NONE, page, tiles.size, 0)
    }
    val first: List<StageItem> = all.take(room - 1) + self
    val rest = all.drop(room - 1).chunked(room)
    val page = input.page.coerceIn(0, rest.size)
    val tiles = if (page == 0) first else rest[page - 1]
    // A last page that is not full keeps the others' columns, so a tile has one size on every page.
    return Stage(null, tiles, StageRule.columnsFor(room, input.width, input.height), StripSide.NONE, page, rest.size + 1, 0)
}

/** How many of the others the first page shows: whom [StageOrder.bringIn] may put someone in the place of. */
fun firstPageOthers(input: StageInput): Int {
    val s = stage(input.copy(page = 0))
    return s.tiles.count { it is StageItem.Person }
}
