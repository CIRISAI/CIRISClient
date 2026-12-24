package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.UsersScreenState
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.use
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A search box asks when its text is entered with the keyboard's key (CSD-027 `search`, CSD-043 `search_submit`). */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class SearchIsAskedTest {

    @BeforeTest fun setUp() = FirstRunKit.arm()
    @AfterTest fun tearDown() = FirstRunKit.disarm()

    /** Draws [page], puts the cursor into [field] and presses Enter. */
    private fun enterIn(field: String, page: @Composable () -> Unit) {
        ImageComposeScene(width = 900, height = 800, density = Density(1f), content = { FirstRunKit.Themed { page() } }).use { scene ->
            var t = 0L
            fun frames(n: Int) = repeat(n) { _ -> scene.render(t).close(); t += 16_000_000L }
            frames(20)
            val box = FirstRunKit.registered[field] ?: error("no $field; drawn: ${FirstRunKit.registered.keys.sorted()}")
            val at = Offset(box.x + box.w / 2f, box.y + box.h / 2f)
            scene.sendPointerEvent(PointerEventType.Press, at); scene.sendPointerEvent(PointerEventType.Release, at)
            frames(10)
            scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyDown)); scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyUp))
            frames(5)
        }
    }

    @Test
    fun enterAsksForUsers() {
        val asked = mutableListOf<String>()
        enterIn("input_users_search") {
            UsersScreen(
                state = UsersScreenState(), onRefresh = {}, onSearch = { asked += it }, onFilterChange = {}, onSelectUser = {},
                onClearSelection = {}, onNextPage = {}, onPreviousPage = {}, onNavigateBack = {},
            )
        }
        assertEquals(1, asked.size, "the list was asked once")
    }

    @Test
    fun noUsersIsSaidOnlyAfterTheListWasAsked() {
        fun drawn(state: UsersScreenState): Map<String, FirstRunKit.Box> {
            FirstRunKit.registered.clear()
            return FirstRunKit.Scene(900, 800, 1f) {
                FirstRunKit.Themed {
                    UsersScreen(
                        state = state, onRefresh = {}, onSearch = {}, onFilterChange = {}, onSelectUser = {},
                        onClearSelection = {}, onNextPage = {}, onPreviousPage = {}, onNavigateBack = {},
                    )
                }
            }.use { it.frames(10); FirstRunKit.registered.toMap() }
        }
        val before = drawn(UsersScreenState())
        assertEquals("idle", before["state_users_list"]?.text)
        assertFalse("users_empty" in before)
        val after = drawn(UsersScreenState(asked = true))
        assertEquals("empty", after["state_users_list"]?.text)
        assertTrue("users_empty" in after)
    }

    @Test
    fun enterAsksForMemories() {
        val asked = mutableListOf<String>()
        enterIn("input_memory_search") {
            MemoryScreen(
                memoryState = MemoryScreenState(), onRefresh = {}, onSearch = { asked += it }, onFilterChange = {}, onNodeSelect = {},
                onClearSelection = {}, onNavigateBack = {},
            )
        }
        assertEquals(1, asked.size, "the memories were asked once")
    }
}
