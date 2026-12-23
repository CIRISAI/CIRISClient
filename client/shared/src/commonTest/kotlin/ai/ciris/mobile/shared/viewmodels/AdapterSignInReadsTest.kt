package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.FakeSessionNode
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * While an adapter's sign-in waits for the browser, two callers ask where its session stands: the view model's own
 * poll and the wizard dialog's check. One status read is open at a time between them (CIRISClient#647).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AdapterSignInReadsTest {
    // lint: test-scheduler-main -- Main is a StandardTestDispatcher on runTest's scheduler: the test cancels its view model and drains the scheduler, so nothing outlives it.
    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun theDialogsCheckAndThePollNeverHaveTwoStatusReadsOpen() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        var open = 0; var worst = 0; var reads = 0
        val session = """"session_id":"s1","adapter_type":"home_assistant","status":"active","current_step_index":0,"total_steps":3"""
        val node = FakeSessionNode(dispatcher) { hit ->
            FakeSessionNode.Reply(200, when {
                hit.path.endsWith("/configure/start") -> """{"data":{$session}}"""
                hit.path.endsWith("/step") -> """{"data":{"step_id":"oauth","success":true,"awaiting_callback":true,"data":{"oauth_url":"https://sign-in.test/"}}}"""
                hit.path.endsWith("/configure/s1") -> {
                    reads++; open++; worst = maxOf(worst, open)
                    try { delay(5_000) } finally { open-- }
                    """{"data":{$session}}"""
                }
                else -> "{}"
            })
        }
        val vm = AdaptersViewModel(CIRISApiClient(node.url, "session-a", node.engine), node.url)
        vm.startWizard("home_assistant")
        advanceTimeBy(100)
        vm.initiateOAuthStep()
        advanceTimeBy(100)
        assertEquals(true, vm.awaitingOAuthCallback.value)
        backgroundScope.launch { while (true) { delay(2_000); vm.checkOAuthOnResume() } }
        advanceTimeBy(60_000)
        vm.viewModelScope.coroutineContext.job.cancel()
        advanceUntilIdle()
        assertEquals(1, worst)
        assertTrue(reads >= 8, "it goes on asking: $reads")
    }
}
