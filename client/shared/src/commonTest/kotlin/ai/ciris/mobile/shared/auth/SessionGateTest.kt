package ai.ciris.mobile.shared.auth

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **A 401 is judged against the session held now** (CIRISClient#455): a request that crossed a swap of the
 * session is sent again once with the one that replaced it, a 401 that arrives during a swap waits for it, and
 * every other 401 stands.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionGateTest {

    @Test
    fun aRequestSentWithASessionSinceReplacedIsSentAgainWithTheOneHeldNow() = runTest {
        val gate = SessionGate()
        gate.sessionIs("sess:stored")
        gate.sessionIs("sess:renewed")
        assertEquals("sess:renewed", gate.afterRefusal("sess:stored"))
        // And one replaced a few swaps ago (a request that was slow to come back).
        gate.sessionIs("sess:later")
        assertEquals("sess:later", gate.afterRefusal("sess:stored"))
    }

    @Test
    fun aRefusalThatArrivesDuringASwapWaitsForItToSettle() = runTest {
        val gate = SessionGate()
        gate.sessionIs("sess:stored")
        // A renewal: the node has revoked the stored session; the new one reaches the client a second later.
        launch {
            gate.settling {
                delay(1_000)
                gate.sessionIs("sess:renewed")
            }
        }
        runCurrent()
        val retryWith = async { gate.afterRefusal("sess:stored") }
        runCurrent()
        assertFalse(retryWith.isCompleted, "judged before the swap settled")
        assertEquals("sess:renewed", retryWith.await())
        assertEquals(1_000, currentTime)
    }

    @Test
    fun aRefusalOfTheSessionHeldNowStandsWhereNothingCanReplaceIt() = runTest {
        val gate = SessionGate()
        gate.sessionIs("sess:held")
        assertNull(gate.afterRefusal("sess:held"))
    }

    @Test
    fun aTokenThatWasNeverThisClientsSessionIsNotSwappedForTheSession() = runTest {
        val gate = SessionGate()
        gate.sessionIs("sess:a")
        gate.sessionIs("sess:b")
        assertNull(gate.afterRefusal("sess:someone-else"))
        assertNull(gate.afterRefusal("hold:first-run"))
    }

    @Test
    fun afterSignOutNothingIsSentAgain() = runTest {
        val gate = SessionGate()
        gate.sessionIs("sess:a")
        gate.sessionIs(null)
        assertNull(gate.afterRefusal("sess:a"))
    }

    @Test
    fun onlyTheLastFewReplacedSessionsAreRemembered() = runTest {
        val gate = SessionGate()
        (0..SessionGate.FORMER_KEPT + 1).forEach { gate.sessionIs("sess:$it") }
        assertNull(gate.afterRefusal("sess:0"), "older than the gate remembers: its 401 stands")
        assertTrue(gate.afterRefusal("sess:1") != null)
    }
}
