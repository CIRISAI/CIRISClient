package ai.ciris.mobile.shared.ui.primitives

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** [wholeWords]: a word takes the room there is to the last pixel, and is drawn no smaller than it must be. */
class WholeWordsDrawnTest {
    /** Rounded the wrong way, the place was one pixel too narrow at some widths, and the last letter stood on a line of its own. */
    @Test
    fun aWordIsWholeInEachWidthThatHoldsItAtNormalSize() {
        var title by mutableStateOf("")
        var room by mutableStateOf(0)
        WordScene(400, 600) {
            MaterialTheme {
                CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                    Box(Modifier.width(room.dp)) { Text(title, Modifier.testTag("title").wholeWords(), style = MaterialTheme.typography.titleLarge) }
                }
            }
        }.use { page ->
            val wrong = mutableListOf<String>()
            var smaller = 0
            for (said in listOf("Тикеты и конфиденциальность", "Vertrauensgraph", "Datenschutzanfragen", "Data")) {
                title = said
                for (width in 360 downTo 60) {
                    room = width
                    page.frames(2)
                    val line = page.laid("title").single()
                    val longest = line.text.multiParagraph.minIntrinsicWidth
                    val drawnAt = line.place.width / line.text.size.width
                    if (line.place.right > width) wrong += "$line is wider than $width"
                    if (longest / 2 <= width && line.broken().isNotEmpty()) wrong += "$width dp: ${line.broken()}"
                    if (longest <= width && line.place.width.toInt() != line.text.size.width) wrong += "$width dp: $line fits, and is drawn at $drawnAt"
                    if (longest > width) smaller++
                }
            }
            assertEquals(emptyList(), wrong)
            assertTrue(smaller > 300, "of the widths tried, $smaller were narrower than the longest word")
        }
    }
}
