package ai.ciris.mobile.shared.ui.screens.graph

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
 * **What the page draws after the last move is what this device keeps** (CSD-026, `saves-race`; CIRISClient#703). The device
 * here writes each value on its own time, as Android does: a write that began earlier can end later.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CellVizKeeperTest {

    private class Device {
        val kept = mutableMapOf<String, String>()
        /** How long a value takes in the writes that begin from now on. */
        var takesMs = 1L
        var refuses: (String) -> Boolean = { false }
        var writes = 0
        private var out = 0
        var mostAtOnce = 0

        private suspend fun one(act: suspend (step: suspend (String, () -> Unit) -> Result<Unit>) -> List<String>): List<String> {
            writes++; out++; mostAtOnce = maxOf(mostAtOnce, out)
            val takes = takesMs; val refused = refuses
            return try {
                act { key, change ->
                    delay(takes)
                    if (refused(key)) Result.failure(IllegalStateException("the keyring is locked")) else { change(); Result.success(Unit) }
                }
            } finally { out-- }
        }
        suspend fun save(config: CellVizConfig): List<String> = one { step -> CellVizConfigStore.saveWith(config) { k, v -> step(k) { kept[k] = v } } }
        suspend fun clear(): List<String> = one { step -> CellVizConfigStore.clearWith { k -> step(k) { kept -= k } } }
        fun nextStart(): CellVizConfig = CellVizConfigStore.fromMap(kept)
    }

    private fun turning(degPerSec: Int) = CellVizConfig.DEFAULT.copy(rotationDegPerSec = degPerSec.toFloat())
    private fun TestScope.keeper(device: Device, scope: CoroutineScope = this) = CellVizKeeper(scope, device::save, device::clear)

    @Test
    fun theLastPositionIsTheOneKept() = runTest {
        val device = Device()
        val keeper = keeper(device)
        device.takesMs = 50
        keeper.keep(turning(10))
        runCurrent()
        device.takesMs = 1
        for (at in 11..20) keeper.keep(turning(at))
        advanceUntilIdle()

        assertEquals(turning(20), device.nextStart())
        assertEquals(1, device.mostAtOnce, "two writes were out at once")
        assertEquals(2, device.writes, "the first, and the last of those that came while it was out")
    }

    @Test
    fun aResetAndAMoveKeepTheirOrder() = runTest {
        val device = Device()
        val keeper = keeper(device)
        device.takesMs = 50
        keeper.keep(turning(10)); runCurrent()
        device.takesMs = 1
        keeper.forget(); advanceUntilIdle()
        assertEquals(emptyMap(), device.kept, "the move before the reset was written after it")

        device.takesMs = 50
        keeper.forget(); runCurrent()
        device.takesMs = 1
        keeper.keep(turning(30)); advanceUntilIdle()
        assertEquals(turning(30), device.nextStart(), "the reset took the move after it away")
        assertEquals(1, device.mostAtOnce)
    }

    @Test
    fun onlyTheLastWriteSaysWhatItCameTo() = runTest {
        val device = Device()
        val keeper = keeper(device)
        val said = mutableListOf<Int>()
        backgroundScope.launch { keeper.notKept.toList(said) }
        runCurrent()

        device.refuses = { it == CellVizConfigStore.KEY_ROTATION_DEG_PER_SEC }
        keeper.keep(turning(10)); runCurrent()
        device.refuses = { false }
        keeper.keep(turning(11)); advanceUntilIdle()
        assertEquals(listOf(0), said, "a position nobody sees any more is said not to be kept")

        device.refuses = { it == CellVizConfigStore.KEY_ROTATION_DEG_PER_SEC || it == CellVizConfigStore.KEY_MIN_OPENINGS }
        keeper.keep(turning(12)); advanceUntilIdle()
        assertEquals(2, keeper.notKept.value)
        keeper.forget(); advanceUntilIdle()
        assertEquals(2, keeper.notKept.value, "what a reset could not remove is not kept as drawn either")
        device.refuses = { false }
        keeper.forget(); advanceUntilIdle()
        assertEquals(0, keeper.notKept.value)
    }

    /** Seven values are kept and not offered: a person can't look for a setting the page doesn't have. */
    @Test
    fun aSettingThePageDoesNotOfferIsNotCounted() = runTest {
        val device = Device()
        val keeper = keeper(device)
        device.refuses = { it !in CellVizConfigStore.OFFERED_KEYS }
        keeper.keep(turning(10)); advanceUntilIdle()
        assertEquals(0, keeper.notKept.value)
        device.refuses = { true }
        keeper.keep(turning(11)); advanceUntilIdle()
        assertEquals(23, keeper.notKept.value)
    }

    @Test
    fun aWriteThatHasBegunIsFinishedThoughTheAppLetsGo() = runTest {
        val device = Device()
        val app = CoroutineScope(coroutineContext + Job())
        val keeper = keeper(device, app)
        device.takesMs = 50
        keeper.keep(turning(10)); runCurrent()
        keeper.keep(turning(20))
        app.cancel()
        advanceUntilIdle()
        assertEquals(turning(20), device.nextStart())
    }
}
