package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.ui.primitives.ImageComposeScene
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Density
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The line of who is in the room is redrawn often, with the same words in a new list. It is not measured again for that ([rememberNextWhenCut]). */
class ChatWhoLineTest {
    @Test fun theSameWordsInANewListHandOverTheSameFunction() {
        val turn = mutableStateOf(0)
        val handed = mutableListOf<Any>()
        ImageComposeScene(width = 100, height = 100, density = Density(1f)) {
            val lines = listOf("Ada, Bea and Sam", "3 people").also { turn.value }
            val step = remember(lines, 100) { mutableStateOf(0) }
            handed += rememberNextWhenCut(step, lines.lastIndex)
        }.use { scene ->
            var t = 0L
            for (i in 1..4) { turn.value = i; scene.render(t).close(); t += 16_000_000L }
        }
        assertTrue(handed.size >= 3, "it was redrawn: ${handed.size}")
        assertEquals(1, handed.map { System.identityHashCode(it) }.toSet().size)
    }
}
