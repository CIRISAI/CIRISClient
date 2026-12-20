package ai.ciris.mobile.shared.ui.primitives

import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.nav.CohortScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.use
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * A ROW'S TITLE IS NEVER MEASURED AT ZERO (CIRISClient#547, the A/B lane's runs 50528386203, 50536730897 and
 * 50546899330, leg android-b, still `chats`).
 *
 * On a phone's compact window Chats drew a two-person chat's row with its glyph, its "Two people" chip and its
 * "Communities and affiliations" pill, and no name. The name was known (the row's testable text said it): ItemRow's
 * Row measured the trailing pill and the chip before the title, whose `weight(1f, fill = false)` got what was left,
 * which was nothing. Rendered here at a phone's width with the same parts RoomRow passes (ChatsScreen.kt), and read
 * back through the registration a harness sees: the chip sits after a drawn title (or under it), and the pill keeps
 * to its share of the row.
 */
class ItemRowNarrowTest {

    private data class Bounds(val x: Int, val y: Int, val w: Int, val h: Int)

    private val registered = mutableMapOf<String, Bounds>()
    private val density = 3f

    @BeforeTest
    fun arm() = TestAutomation.configure(
        onRegister = { tag, x, y, w, h, _ -> registered[tag] = Bounds(x, y, w, h) },
        onUnregister = { registered.remove(it) },
        onSetScreen = {},
        onClear = { registered.clear() },
        isEnabled = { true },
    )

    @AfterTest
    fun disarm() = TestAutomation.configure(
        onRegister = { _, _, _, _, _, _ -> },
        onUnregister = {},
        onSetScreen = {},
        onClear = {},
        isEnabled = { false },
    )

    /** A pair room's row as RoomRow draws it, in a window [widthDp] wide. */
    private fun render(widthDp: Int, title: String = "Sam Rivera"): Map<String, Bounds> {
        registered.clear()
        val px = (widthDp * density).toInt()
        return ImageComposeScene(width = px, height = (200 * density).toInt(), density = Density(density)) {
            Box(Modifier.width(widthDp.dp)) {
                ItemRow(
                    glyph = GlyphName.SEND,
                    title = title,
                    chips = listOf(ChipSpec("Two people", tag = "txt_community_chats_two_people.k")),
                    trailing = { ScopePill(CohortScope.GLOBAL_COMMUNITIES, tag = "scope_community_chats_room_scope.k") },
                    tag = "btn_community_chats_open_pair.k",
                    onClick = {},
                )
            }
        }.use {
            repeat(3) { _ -> it.render().close() }
            registered.toMap()
        }
    }

    @Test
    fun theTextColumnKeepsHalfTheRowOrItsFloor() {
        assertEquals(500, rowTextMinWidth(1000, 360), "half the row on a wide one")
        assertEquals(360, rowTextMinWidth(500, 360), "never less than the floor")
        assertEquals(200, rowTextMinWidth(200, 360), "and never more than the row")
        assertEquals(0, rowTextMinWidth(0, 360))
    }

    // csd-case: CSD-110 rooms=ok
    @Test
    fun onAPhoneATwoPersonChatsRowDrawsItsNameBeforeItsChipAndPill() {
        for (width in listOf(320, 360, 411)) {
            val seen = render(width)
            val row = assertNotNull(seen["btn_community_chats_open_pair.k"], "$width dp: the row never registered: ${seen.keys}")
            val chip = assertNotNull(seen["txt_community_chats_two_people.k"], "$width dp: the chip never registered: ${seen.keys}")
            val pill = assertNotNull(seen["scope_community_chats_room_scope.k"], "$width dp: the pill never registered: ${seen.keys}")
            // Where the text column starts: the row's 12 dp padding, the 36 dp tile and the 12 dp gap.
            val textStart = row.x + ((12 + 36 + 12) * density).toInt()
            val titleBeforeChip = chip.x - textStart
            val chipUnderTitle = chip.y > row.y + (10 * density).toInt() + (12 * density).toInt()
            assertTrue(
                titleBeforeChip >= (24 * density).toInt() || chipUnderTitle,
                "$width dp: the chip sits where the title should be (chip at $chip, text column from x=$textStart): " +
                    "the title was measured at zero width",
            )
            val textWidth = pill.x - textStart
            assertTrue(
                textWidth >= (rowTextMinWidth(row.w - ((12 + 6 + 36 + 12) * density).toInt(), (120 * density).toInt())),
                "$width dp: the pill took the text column's share: pill $pill, text column ${textWidth}px of row $row",
            )
            assertTrue(pill.x + pill.w <= row.x + row.w, "$width dp: the pill runs off the row: $pill vs $row")
        }
    }

    @Test
    fun onAWideWindowTheNameTheChipAndThePillShareOneLine() {
        val seen = render(900)
        val row = assertNotNull(seen["btn_community_chats_open_pair.k"])
        val chip = assertNotNull(seen["txt_community_chats_two_people.k"])
        val textStart = row.x + ((12 + 36 + 12) * density).toInt()
        assertTrue(chip.x - textStart >= (24 * density).toInt(), "the chip is not after the title: $chip")
        assertTrue(chip.y + chip.h <= row.y + row.h && chip.y >= row.y, "the chip left the row: $chip vs $row")
    }
}
