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
 * **A 401 is judged against the session held now** (CIRISClient#455, #443): a request that crossed a swap of
 * the session is sent again once with the one that replaced it, a 401 that arrives during a swap waits for it,
 * a session that has ended is traded for once however many requests it refused, and every other 401 stands.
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
    fun everyRefusalOfAnEndedSessionWaitsOnOneExchange() = runTest {
        // CIRISClient#443: the session held now has ended, and a remember token can replace it.
        val gate = SessionGate()
        gate.sessionIs("sess:ended")
        var exchanges = 0
        val adopted = mutableListOf<String>()
        gate.recovery = SessionRecovery(
            launch = {
                exchanges++
                delay(250)
                LaunchSession.Use("sess:new", fromRemember = true)
            },
            adopt = { adopted += it },
        )

        val answers = (1..10).map { async { gate.afterRefusal("sess:ended") } }.map { it.await() }

        assertEquals(List(10) { "sess:new" }, answers)
        assertEquals(1, exchanges)
        assertEquals(listOf("sess:new"), adopted)
        assertEquals(250, currentTime)
    }

    @Test
    fun aDeadRememberTokenAsksForSignInOnceAndTheRefusalStands() = runTest {
        val gate = SessionGate()
        gate.sessionIs("sess:ended")
        var exchanges = 0
        val ended = mutableListOf<String?>()
        gate.recovery = SessionRecovery(
            launch = { exchanges++; LaunchSession.SignIn(RememberResume.Ended(REMEMBER_UNKNOWN)) },
            adopt = { error("nothing to adopt") },
            ended = { ended += it },
        )

        assertEquals(List<String?>(5) { null }, (1..5).map { gate.afterRefusal("sess:ended") })
        assertEquals(1, exchanges)
        assertEquals(listOf<String?>(REMEMBER_UNKNOWN), ended)
    }

    @Test
    fun anExchangeThatThrowsLeavesTheRefusalAsItIs() = runTest {
        val gate = SessionGate()
        gate.sessionIs("sess:ended")
        gate.recovery = SessionRecovery(launch = { throw IllegalStateException("store unreadable") }, adopt = {})
        assertNull(gate.afterRefusal("sess:ended"))
    }

    @Test
    fun aSessionTheNodeDoesNotRefuseIsNotTradedFor() = runTest {
        // The 401 was a route's own: the launch's check says the session is live (or could not say).
        val gate = SessionGate()
        gate.sessionIs("sess:live")
        var asked = 0
        gate.recovery = SessionRecovery(
            launch = { refused -> asked++; LaunchSession.Use(refused, fromRemember = false) },
            adopt = { error("nothing to adopt") },
            ended = { error("nothing ended") },
        )
        assertEquals(List<String?>(4) { null }, (1..4).map { gate.afterRefusal("sess:live") })
        assertEquals(1, asked, "asked once for that session, not once a poll")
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
