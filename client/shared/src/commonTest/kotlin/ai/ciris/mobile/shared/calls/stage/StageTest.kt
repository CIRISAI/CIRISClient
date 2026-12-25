package ai.ciris.mobile.shared.calls.stage

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The stage as a function (CSD-134 §2.8), for one person and for two hundred, on a phone and on a window. */
class StageTest {
    private val sizes = mapOf(
        "phone upright" to (374f to 520f), "phone on its side" to (700f to 230f),
        "small window" to (560f to 420f), "window" to (1000f to 600f), "wide screen" to (1900f to 900f),
    )
    private val counts = listOf(1, 2, 3, 4, 5, 9, 12, 34, 200)

    private fun others(n: Int) = (1..n).map { "p" + it.toString().padStart(3, '0') }
    private fun input(n: Int, size: Pair<Float, Float> = 1000f to 600f) =
        StageInput(others = others(n), self = "me", width = size.first, height = size.second)

    /** Every number of others, size and arrangement, on each of its pages. */
    private fun walk(check: (String, StageInput, List<Stage>) -> Unit) {
        for ((name, size) in sizes) for (n in counts) for (a in Arrangement.entries) {
            val i = input(n, size).copy(arrangement = a)
            val pages = (0 until stage(i).pages).map { stage(i.copy(page = it)) }
            check("$n others, $name, $a", i, pages)
        }
    }

    @Test
    fun nobodyIsLostAndNobodyIsTwice() = walk { what, i, pages ->
        for (p in pages) assertEquals(p.drawn.size, p.drawn.map { it.id }.toSet().size, "$what: a tile twice on one page")
        val seen = pages.flatMap { it.drawn }.toSet()
        assertTrue(StageItem.Self("me") in seen || pages.first().selfInCorner, "$what: oneself is nowhere")
        val people = seen.count { it is StageItem.Person }
        assertEquals(i.others.size, people + pages.first().more, "$what: people drawn and people counted")
    }

    @Test
    fun aTileIsNeverNarrowerThanItMayBe() = walk { what, i, pages ->
        for (p in pages) if (p.columns > 1) {
            val w = (i.width - (p.columns - 1) * StageRule.GAP) / p.columns
            assertTrue(w >= StageRule.MIN_TILE, "$what: a tile $w wide in ${p.columns} columns")
        }
    }

    @Test
    fun oneselfKeepsThePlaceAtTheEndOfTheFirstPage() = walk { what, _, pages ->
        val first = pages.first()
        if (first.main == null) assertEquals(StageItem.Self("me"), first.tiles.last(), what)
        for (p in pages.drop(1)) if (first.tiles.size > 1) assertFalse(StageItem.Self("me") in p.tiles, "$what: page ${p.page}")
    }

    @Test
    fun whatItBeginsWith() {
        val one = stage(input(1))
        assertEquals(StageItem.Person("p001"), one.main)
        assertTrue(one.selfInCorner && one.tiles.isEmpty())
        for (n in 2..4) assertNull(stage(input(n)).main, "$n others are a grid")
        for (n in listOf(5, 9, 34)) assertNotNull(stage(input(n)).main, "$n others have one large")
        // Alone, one's own picture fills it until somebody comes.
        assertEquals(StageItem.Self("me"), stage(input(0)).main)
    }

    @Test
    fun thePersonsOwnChoiceWins() {
        assertNull(stage(input(34).copy(arrangement = Arrangement.EVERYONE)).main)
        assertNotNull(stage(input(3).copy(arrangement = Arrangement.FOCUS)).main)
        assertEquals(2, stage(input(1).copy(arrangement = Arrangement.EVERYONE)).tiles.size)
    }

    @Test
    fun theLargePlaceIsNeverEmpty() {
        assertEquals(StageItem.Person("p001"), stage(input(9)).main, "nobody has spoken: the first in the order")
        assertEquals(StageItem.Person("p007"), stage(input(9).copy(speaker = "p007")).main)
        assertEquals(StageItem.Person("p001"), stage(input(9).copy(speaker = "gone")).main, "who spoke has left")
        assertEquals(StageItem.Person("p001"), stage(input(9).copy(speaker = "me")).main, "never oneself by speaking")
    }

    @Test
    fun aPickBeatsWhoeverSpeaksUntilThePersonIsGone() {
        val i = input(9).copy(speaker = "p007", pinned = "p003")
        assertEquals(StageItem.Person("p003"), stage(i).main)
        assertEquals(StageItem.Person("p007"), stage(i).tiles.first(), "who speaks leads the strip")
        assertEquals(StageItem.Person("p007"), stage(i.copy(others = i.others - "p003")).main)
        assertEquals(StageItem.Self("me"), stage(i.copy(pinned = "me")).main, "one may pick oneself")
        assertEquals(StageItem.Person("p002"), stage(input(3).copy(pinned = "p002")).main, "from the grid too")
    }

    @Test
    fun aSharedScreenTakesTheLargePlace() {
        val i = input(9).copy(shares = listOf("s1"), speaker = "p007")
        assertEquals(StageItem.Share("s1"), stage(i).main)
        assertEquals(StageItem.Person("p007"), stage(i).tiles.first())
        val pinned = stage(i.copy(pinned = "p003"))
        assertEquals(StageItem.Share("s1"), pinned.main)
        assertEquals(listOf("p003", "p007"), pinned.tiles.take(2).map { it.id }, "the picked person stays beside it")
        val two = stage(i.copy(shares = listOf("s1", "s2")))
        assertEquals(StageItem.Share("s2"), two.main, "the newest in front")
        assertEquals(StageItem.Share("s1"), two.tiles.first(), "the other a tile")
        // One other person and a share: their picture and one's own are both small.
        assertEquals(listOf("p001", "me"), stage(input(1).copy(shares = listOf("s1"))).tiles.map { it.id })
        assertNull(stage(input(3).copy(shares = emptyList())).main, "when it ends the grid is back")
    }

    @Test
    fun theStripStandsWhereThereIsRoom() {
        assertEquals(StripSide.SIDE, stage(input(9)).strip)
        assertEquals(StripSide.BOTTOM, stage(input(9, sizes.getValue("phone upright"))).strip)
        assertEquals(StripSide.SIDE, stage(input(9, sizes.getValue("phone on its side"))).strip)
        val phone = stage(input(34, sizes.getValue("phone upright")))
        assertEquals(phone.tiles.size + 1, StageRule.stripCapacity(374f, 520f), "the last place is the count")
        assertEquals(34 - 1 - (phone.tiles.size - 1), phone.more)
    }

    @Test
    fun aPageThatIsGoneIsTheLastOne() {
        val i = input(34).copy(arrangement = Arrangement.EVERYONE, page = 99)
        assertEquals(stage(i).pages - 1, stage(i).page)
    }

    @Test
    fun arrowsFollowTheReadingDirection() {
        assertEquals(1, pageAfterArrow(0, 3, right = true, rtl = false))
        assertEquals(2, pageAfterArrow(0, 3, right = true, rtl = true), "round the end")
        assertEquals(1, pageAfterArrow(0, 3, right = false, rtl = true))
        assertEquals(0, pageAfterArrow(0, 1, right = true, rtl = false))
    }
}
