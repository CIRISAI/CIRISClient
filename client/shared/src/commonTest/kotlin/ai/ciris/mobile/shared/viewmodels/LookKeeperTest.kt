package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.viewmodels.LookChoice.BRIGHTNESS
import ai.ciris.mobile.shared.viewmodels.LookChoice.CLASSIC_VIZ
import ai.ciris.mobile.shared.viewmodels.LookChoice.LIVE_BACKGROUND
import ai.ciris.mobile.shared.viewmodels.LookChoice.THEME
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * **What the app looks like after the last press is what this device keeps, or Settings says that it is not** (CSD-022). The
 * device here writes each value on its own time, as Android does: a write that began earlier can end later.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LookKeeperTest {

    private class Device(vararg found: Pair<LookChoice, String>) {
        val kept = mutableMapOf(*found)
        /** How long the writes that begin from now on take. */
        var takesMs = 1L
        var refuses: (LookChoice) -> Boolean = { false }
        var writes = 0
        private var out = 0
        var mostAtOnce = 0

        suspend fun save(choice: LookChoice, value: String): Boolean {
            writes++; out++; mostAtOnce = maxOf(mostAtOnce, out)
            val takes = takesMs; val refused = refuses(choice)
            try {
                delay(takes)
                if (!refused) kept[choice] = value
                return !refused
            } finally { out-- }
        }
    }

    private fun TestScope.keeper(device: Device, scope: CoroutineScope = this) =
        LookKeeper(scope, device::save).also { keeper -> device.kept.forEach { (choice, value) -> keeper.found(choice, value) } }

    @Test
    fun theLastChoiceIsTheOneKept() = runTest {
        val device = Device(THEME to "SCARLET")
        val keeper = keeper(device)
        device.takesMs = 50
        keeper.keep(THEME, "VAPOR"); runCurrent()
        device.takesMs = 1
        for (next in listOf("GOLD", "FOREST", "LAPIS")) keeper.keep(THEME, next)
        keeper.keep(BRIGHTNESS, "DARK")
        advanceUntilIdle()
        assertEquals(mapOf(THEME to "LAPIS", BRIGHTNESS to "DARK"), device.kept.toMap())
        assertEquals(1, device.mostAtOnce, "two writes were out at once")
        assertEquals(3, device.writes, "the first, the last of those that came while it was out, and the other choice's")
        assertEquals(emptySet(), keeper.notKept.value)
    }

    @Test
    fun aChoiceIsSaidUntilTheDeviceKeepsOne() = runTest {
        val device = Device(LIVE_BACKGROUND to "true", CLASSIC_VIZ to "false")
        val keeper = keeper(device)
        device.refuses = { true }
        keeper.keep(LIVE_BACKGROUND, "false"); keeper.keep(THEME, "GOLD"); advanceUntilIdle()
        assertEquals(setOf(LIVE_BACKGROUND, THEME), keeper.notKept.value)
        device.refuses = { false }
        keeper.keep(THEME, "GOLD"); advanceUntilIdle()
        assertEquals(setOf(LIVE_BACKGROUND), keeper.notKept.value, "one that is kept takes back its own line and no other")
    }

    /** Off, not kept, and on again: the next start brings what is drawn, so there is nothing to say. */
    @Test
    fun whatTheDeviceHoldsAnywayIsNotSaidToBeLost() = runTest {
        val device = Device(LIVE_BACKGROUND to "true")
        val keeper = keeper(device)
        device.refuses = { true }
        keeper.keep(LIVE_BACKGROUND, "false"); advanceUntilIdle()
        assertEquals(setOf(LIVE_BACKGROUND), keeper.notKept.value)
        keeper.keep(LIVE_BACKGROUND, "true"); advanceUntilIdle()
        assertEquals(emptySet(), keeper.notKept.value)
        assertEquals("true", device.kept[LIVE_BACKGROUND])
    }

    @Test
    fun onlyTheLastWriteSaysWhatItCameTo() = runTest {
        val device = Device(THEME to "SCARLET")
        val keeper = keeper(device)
        val said = mutableListOf<Set<LookChoice>>()
        backgroundScope.launch { keeper.notKept.toList(said) }
        runCurrent()
        device.refuses = { true }
        keeper.keep(THEME, "GOLD"); runCurrent()
        device.refuses = { false }
        keeper.keep(THEME, "LAPIS"); advanceUntilIdle()
        assertEquals(listOf(emptySet()), said, "a colour nobody sees any more is said not to be kept")
    }

    @Test
    fun aWriteThatHasBegunIsFinishedThoughTheAppLetsGo() = runTest {
        val device = Device()
        val app = CoroutineScope(coroutineContext + Job())
        val keeper = keeper(device, app)
        device.takesMs = 50
        keeper.keep(THEME, "GOLD"); runCurrent()
        keeper.keep(THEME, "LAPIS")
        app.cancel()
        advanceUntilIdle()
        assertEquals("LAPIS", device.kept[THEME])
    }
}
