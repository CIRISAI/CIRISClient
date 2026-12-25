package ai.ciris.mobile.shared.ui.primitives

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** A flow that comes late, goes or is replaced is read as itself at once, and the reads after it keep their own values. */
class ReadOrTest {
    @BeforeTest fun setUp() { Dispatchers.setMain(PageThread); FirstRunKit.arm() }
    @AfterTest fun tearDown() { FirstRunKit.disarm(); Dispatchers.resetMain() }

    @Test
    fun aFlowThatComesLateTakesNobodysPlace() {
        var late by mutableStateOf<StateFlow<Map<String, Int>>?>(null)
        val word = MutableStateFlow<String?>("a word")
        val number = MutableStateFlow(7)
        val read = mutableListOf<List<Any?>>()
        FirstRunKit.Scene(100, 100, 1f) {
            val map = late.readOr(emptyMap())
            val text by word.collectAsState()
            val count by number.collectAsState()
            read += listOf(map, text, count)
        }.use { s ->
            s.frames(3)
            late = MutableStateFlow(mapOf("a" to 1)); s.frames(4)
            late = MutableStateFlow(mapOf("b" to 2)); s.frames(4)
            late = null; s.frames(4)
        }
        assertEquals(listOf(emptyMap(), mapOf("a" to 1), mapOf("b" to 2), emptyMap<String, Int>()).map { listOf(it, "a word", 7) }, read.filterIndexed { i, r -> i == 0 || r != read[i - 1] })
    }
}
