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

    /** Three others and two shared screens on the smallest phone: the second screen can be picked, though the strip holds two tiles. */
    @Test
    fun whereRoomIsShortTheOtherSharedScreenComesBeforeOnesOwnPicture() {
        val i = input(3).copy(shares = listOf("s1", "s2"), width = 292f, height = 330f)
        val s = stage(i)
        assertEquals(StageItem.Share("s1"), s.main)
        assertEquals(listOf<StageItem>(StageItem.Share("s2")), s.tiles)
        assertEquals(3, s.more, "the people are behind the last tile")
        assertEquals(setOf("s1", "s2"), s.drawn.map { it.id }.toSet(), "and nothing is decoded for them")
        val other = stage(i.copy(pinned = "s2"))
        assertEquals(StageItem.Share("s2") to listOf<StageItem>(StageItem.Share("s1")), other.main to other.tiles)
        // A panel is open on that phone, and the stage is low: two tiles that can be pressed, else one.
        assertEquals(listOf("s2") to 3, stage(i.copy(height = 119f)).let { t -> t.tiles.map { it.id } to t.more })
        assertEquals(listOf("s2") to 0, stage(i.copy(height = 100f)).let { t -> t.tiles.map { it.id } to t.more })
        assertEquals(listOf("me") to 0, stage(i.copy(height = 100f, shares = listOf("s1"))).let { t -> t.tiles.map { it.id } to t.more })
        // With one shared screen, as ever.
        assertEquals(listOf<StageItem>(StageItem.Self("me")), stage(i.copy(shares = listOf("s1"))).tiles)
    }

    @Test
    fun aSharedScreenTakesTheLargePlace() {
        val i = input(9).copy(shares = listOf("s1"), speaker = "p007")
        assertEquals(StageItem.Share("s1"), stage(i).main)
        assertEquals(StageItem.Person("p007"), stage(i).tiles.first())
        val two = stage(i.copy(shares = listOf("s1", "s2")))
        assertEquals(StageItem.Share("s1"), two.main, "the first in front")
        assertEquals(StageItem.Share("s2"), two.tiles.first(), "the other a tile")
        val picked = stage(i.copy(shares = listOf("s1", "s2"), pinned = "s2"))
        assertEquals(StageItem.Share("s2") to StageItem.Share("s1"), picked.main to picked.tiles.first(), "until it is picked")
        assertEquals(StageItem.Share("s1"), stage(i.copy(shares = listOf("s1"), pinned = "s2")).main, "and when the picked one ends the other is there")
        // One other person and a share: their picture and one's own are both small.
        assertEquals(listOf("p001", "me"), stage(input(1).copy(shares = listOf("s1"))).tiles.map { it.id })
        assertNull(stage(input(3).copy(shares = emptyList())).main, "when it ends the grid is back")
    }

    /** Every number of others and size, with one shared screen and with two. */
    private fun walkShared(check: (String, StageInput) -> Unit) {
        for ((name, size) in sizes + ("smallest phone" to (292f to 330f))) for (n in counts) for (k in 1..2)
            check("$n others, $k shared, $name", input(n, size).copy(shares = (1..k).map { "s$it" }, speaker = "p001"))
    }

    @Test
    fun aPickWinsOverASharedScreenWhichIsThenTheFirstTile() = walkShared { what, i ->
        for (a in Arrangement.entries) for (who in listOf(i.others.last(), "me")) {
            val s = stage(i.copy(pinned = who, arrangement = a))
            assertEquals(who, s.main?.id, "$what, $a: the one picked")
            assertEquals(StageItem.Share("s1"), s.tiles.first(), "$what, $a: what is shared can be pressed")
            assertEquals(s.drawn.size, s.drawn.map { it.id }.toSet().size, "$what, $a: twice")
            // Nobody jumps when it begins later, and pressing it gives it the place.
            assertEquals(s.main, stage(i.copy(pinned = who, arrangement = a, shares = emptyList())).main, "$what, $a")
            assertEquals(StageItem.Share("s1"), stage(i.copy(pinned = "s1", arrangement = a)).main, "$what, $a: pressed")
            if (a != Arrangement.EVERYONE) for (gone in listOf(null, "gone"))
                assertEquals(StageItem.Share("s1"), stage(i.copy(pinned = gone, arrangement = a)).main, "$what, $a: let go, or left")
        }
    }

    @Test
    fun everyoneHoldsWithASharedScreenWhichStandsFirst() = walkShared { what, i ->
        val e = i.copy(arrangement = Arrangement.EVERYONE)
        val pages = (0 until stage(e).pages).map { stage(e.copy(page = it)) }
        for (p in pages) assertNull(p.main, what)
        val first = pages.first().tiles
        if (first.size > 1) {
            assertEquals(StageItem.Self("me"), first.last(), what)
            assertEquals(i.shares, pages.flatMap { it.tiles }.filter { it != StageItem.Self("me") }.take(i.shares.size).map { it.id }, what)
        }
        val seen = pages.flatMap { it.tiles }
        assertEquals((i.shares + i.others + "me").sorted(), seen.map { it.id }.sorted(), "$what: each once")
        assertEquals(StageItem.Share("s1"), first.first(), what)
        assertEquals(first.count { it is StageItem.Person }, firstPageOthers(e), what)
    }

    /** Four people and a shared screen on a phone: all of them at once. */
    @Test
    fun aPhoneShowsFourPeopleAndTheSharedScreenTogether() {
        val s = stage(input(3, sizes.getValue("phone upright")).copy(shares = listOf("s1"), arrangement = Arrangement.EVERYONE))
        assertEquals(listOf("s1", "p001", "p002", "p003", "me"), s.tiles.map { it.id })
        assertEquals(1 to 0, s.pages to s.more)
    }

    /** One other person, picked, and two shared screens on the smallest phone: no place is kept for a count of nobody. */
    @Test
    fun whereNobodyIsHiddenNoPlaceIsKeptForTheCount() {
        val s = stage(input(1, 292f to 330f).copy(shares = listOf("s1", "s2"), pinned = "p001"))
        assertEquals(listOf("s1", "s2") to 0, s.tiles.map { it.id } to s.more)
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
