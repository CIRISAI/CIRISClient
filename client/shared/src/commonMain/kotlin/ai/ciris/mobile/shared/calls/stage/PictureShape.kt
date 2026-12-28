package ai.ciris.mobile.shared.calls.stage

import kotlin.math.min
import kotlin.math.sqrt

/**
 * A PICTURE KEEPS THE WAY UP IT WAS SENT (CSD-134 §2.8): where the two pictures of a call of two stand.
 *
 * A function of shapes and of the page, with nothing drawn in it. A shape is a width over a height: over 1 lies, under 1
 * stands. Everything is in dp, from the page's top at the side one reads from.
 */
object PictureRule {
    /**
     * The least of a picture that is seen where the page is the same way up, trimmed there to fill more of it; on a page that
     * is the other way up it is whole. THE ONE VALUE for an upright phone's picture on an upright phone: at 0.6 it fills the
     * page again, and a third of it is cut.
     */
    const val SEEN_ON_ITS_PAGE = 0.9f
    /** One's own picture is at most this much of the other's. */
    const val OWN_AREA = 0.35f
    /** One's own picture stands in the block only with both its sides at least this long; else in the other's corner. */
    const val OWN_IN_BLOCK = 88f
    /** And is not drawn with a side shorter than this. */
    const val LEAST_OWN = 60f
    /** A page lower than this lends a picture its whole height: a phone on its side. */
    const val LOW_PAGE = 420f
    /** Too little between the top line and the controls to stand in: the picture goes behind them. */
    const val LEAST_ROOM = 160f
    /** How far a page goes past square before it counts as the other way up, so a window being resized does not flicker. */
    const val TURN_MARGIN = 0.06f
    /** Shapes closer than this are the same: rounding to even sizes moves nothing. */
    const val SAME = 0.02f
}

data class Place(val x: Float, val y: Float, val width: Float, val height: Float) {
    val right get() = x + width
    val bottom get() = y + height
    val area get() = width * height
}

/** The page: what the top line takes at its top and the controls at its foot, and how far down a notice stands. */
data class StagePage(
    val width: Float, val height: Float, val top: Float, val foot: Float, val notice: Float = top,
    /** Whether the page lies, as [pageLies] keeps it. */
    val lies: Boolean = width > height,
) {
    val low get() = height < PictureRule.LOW_PAGE
}

/** Whether a page of this size lies, given whether it did: it changes only some way past square. */
fun pageLies(width: Float, height: Float, before: Boolean?): Boolean {
    val shape = width / height.coerceAtLeast(1f)
    return when (before) {
        null -> shape > 1f
        true -> shape > 1f - PictureRule.TURN_MARGIN
        false -> shape > 1f + PictureRule.TURN_MARGIN
    }
}

/** The shape of a picture of this size, or [before] where that is as good as the same. */
fun shapeOf(width: Int, height: Int, before: Float?): Float? {
    if (width <= 0 || height <= 0) return before
    val now = width.toFloat() / height
    return if (before != null && now / before in 1f - PictureRule.SAME..1f + PictureRule.SAME) before else now
}

/** The whole of a picture of [shape] in a room, as large as goes. */
internal fun whole(shape: Float, width: Float, height: Float): Pair<Float, Float> =
    if (width / shape <= height) width to width / shape else height * shape to height

/** How much of a picture of [shape] is seen in a tile of this size. */
fun seenIn(shape: Float, width: Float, height: Float): Float = (width / height).let { min(it / shape, shape / it) }

/** The other's place, and one's own where there is one ([own] null: none is shown). */
data class PairOfPlaces(val other: Place, val own: Place?)

/** Where the other's picture and one's own stand on this page. [other] is null until its first picture: its place is the page. */
fun pair(other: Float?, own: Float?, page: StagePage): PairOfPlaces {
    val room = page.height - page.top - page.foot
    if (other == null) return withOwn(Place(0f, 0f, page.width, page.height), own, page, room)
    val itsPage = (other > 1f) == page.lies && other != 1f
    val behind = itsPage || page.low || room < PictureRule.LEAST_ROOM
    val high = if (behind) page.height else room
    val (w0, h0) = whole(other, page.width, high)
    // Trimmed towards the edge it does not reach, and never past square.
    val most = if (itsPage) 1f / PictureRule.SEEN_ON_ITS_PAGE else 1f
    val reaches = h0 >= high
    val w = if (!reaches) w0 else min(page.width, w0 * most).let { if (other < 1f) min(it, maxOf(w0, h0)) else it }
    val h = if (reaches) h0 else min(high, h0 * most).let { if (other > 1f) min(it, maxOf(h0, w0)) else it }
    val y = (page.top + (room - h) / 2).coerceIn(0f, (page.height - h).coerceAtLeast(0f))
    return withOwn(Place((page.width - w) / 2, y, w, h), own, page, room)
}

/** One's own picture with the other's: one block in the middle of the free room, or in the other's corner. */
private fun withOwn(alone: Place, own: Float?, page: StagePage, room: Float): PairOfPlaces {
    if (own == null) return PairOfPlaces(alone, null)
    val (w, h) = alone.width to alone.height

    fun ownIn(width: Float, height: Float): Pair<Float, Float>? {
        if (width <= 0f || height <= 0f) return null
        val (a, b) = whole(own, min(width, w), min(height, h))
        val less = min(1f, sqrt(PictureRule.OWN_AREA * w * h / (a * b)))
        return (a * less to b * less).takeIf { min(it.first, it.second) >= PictureRule.OWN_IN_BLOCK }
    }
    val gap = StageRule.GAP
    val under = ownIn(page.width - 2 * CORNER, room - h - gap)
    val beside = ownIn(page.width - 2 * CORNER - w - gap, room)
    fun area(of: Pair<Float, Float>?) = of?.let { it.first * it.second } ?: 0f
    val both = when {
        under == null && beside == null -> {
            // No room beside it: in its corner, clear of the controls.
            val (a, b) = if (page.lies) whole(own, (page.width * 0.19f).coerceIn(120f, 230f), min(130f, h * 0.6f)) else whole(own, 140f, min(144f, h * 0.6f))
            val x = min(alone.right - INSET, page.width - CORNER) - a
            PairOfPlaces(alone, Place(x, min(alone.bottom - INSET, page.height - page.foot) - b, a, b))
        }
        area(under) >= area(beside) -> {
            val (a, b) = under!!
            val top = page.top + (room - h - gap - b) / 2
            PairOfPlaces(alone.copy(y = top), Place((page.width - a) / 2, top + h + gap, a, b))
        }
        else -> {
            val (a, b) = beside!!
            val left = (page.width - w - gap - a) / 2
            val at = (alone.y + (h - b) / 2).coerceIn(page.top, page.top + room - b)
            PairOfPlaces(alone.copy(x = left), Place(left + w + gap, at, a, b))
        }
    }
    return both.copy(own = both.own?.let { underNotice(it, maxOf(page.notice, page.top)) })
}

/** One's own picture gives way to a notice: smaller, its foot where it was, and away where that is too small. */
private fun underNotice(own: Place, notice: Float): Place? {
    val high = min(own.height, own.bottom - notice)
    val wide = own.width * high / own.height
    if (min(high, wide) < PictureRule.LEAST_OWN) return null
    return Place(own.right - wide, own.bottom - high, wide, high)
}

private const val CORNER = 16f
private const val INSET = 12f

/**
 * A camera's tile beside a shared screen: its picture's shape, in the strip's own width at the side and in its height at the
 * foot, and in its share of the strip's length [along].
 */
fun besideShare(shape: Float, side: StripSide, along: Float, tiles: Int): Pair<Float, Float> {
    val each = (along + StageRule.GAP) / tiles.coerceAtLeast(1) - StageRule.GAP
    return if (side == StripSide.SIDE) whole(shape, StageRule.STRIP_WIDTH, each.coerceAtLeast(StageRule.STRIP_TILE_HEIGHT))
    else whole(shape, each.coerceAtLeast(StageRule.STRIP_TILE_WIDTH), StageRule.STRIP_TILE_HEIGHT)
}

/** The shapes a call has shown, by person, so that a tile keeps its own while a camera is off, and which way the page lies. */
class ShapesSeen {
    private val seen = mutableMapOf<String, Float>()
    private var lies: Boolean? = null

    fun of(id: String, width: Int?, height: Int?): Float? {
        shapeOf(width ?: 0, height ?: 0, seen[id])?.let { seen[id] = it }
        return seen[id]
    }

    fun lies(width: Float, height: Float): Boolean = pageLies(width, height, lies).also { lies = it }
}
