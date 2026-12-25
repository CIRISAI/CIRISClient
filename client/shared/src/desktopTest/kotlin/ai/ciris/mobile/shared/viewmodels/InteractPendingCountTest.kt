package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AgentRateGovernor
import ai.ciris.mobile.shared.api.CIRISApiClient
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.job
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * **The chat's banner counts what its page lists** (CIRISClient#410). A shipped template's base link is approved without
 * asking anybody, so nobody is told that it waits for them; the AI assistant's own count held it until it was approved.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class InteractPendingCountTest {

    // lint: test-scheduler-main -- Main is a StandardTestDispatcher on runTest's scheduler: the view model is cancelled and the scheduler drained before asserting, so nothing outlives it.
    @AfterTest fun tearDown() {
        Dispatchers.resetMain()
        AgentRateGovernor.clock = { kotlinx.datetime.Clock.System.now().toEpochMilliseconds() }
        kotlinx.coroutines.runBlocking { AgentRateGovernor.resetForTests() }
    }

    @Test
    fun aBaseLinkNobodyIsAskedAboutIsNotCounted() = runTest {
        AgentRateGovernor.resetForTests()
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        AgentRateGovernor.clock = { testScheduler.currentTime }
        val agent = FakeRateLimitedAgent(dispatcher, { testScheduler.currentTime })
        agent.override = { _, path ->
            when (path) {
                "/v1/wa/status" -> FakeRateLimitedAgent.Reply(200, STATUS)
                "/v1/wa/deferrals" -> FakeRateLimitedAgent.Reply(200, """{"data":{"deferrals":[$BASE_LINK,${row("d1")}],"total":2}}""")
                else -> null
            }
        }
        val vm = InteractViewModel(CIRISApiClient(agent.url, "tok", agent.engine))
        vm.startPolling()
        advanceTimeBy(20_000)
        val counted = vm.pendingDeferrals.value
        vm.viewModelScope.coroutineContext.job.cancel()
        advanceUntilIdle()
        assertEquals(1, counted, "asked: ${agent.hits.map { it.path }.filter { "wa/" in it }}")
    }

    private companion object {
        val DIGEST = "d".repeat(64)
        const val STATUS =
            """{"data":{"service_healthy":true,"active_was":1,"pending_deferrals":2,"deferrals_24h":2,"average_resolution_time_minutes":0.0,"timestamp":"2026-12-24T08:00:00Z","subscribers":[]}}"""

        fun row(id: String, task: String = "task-$id", context: String = "null") =
            """{"deferral_id":"$id","created_at":"2026-12-24T08:00:00Z","deferred_by":"agent","task_id":"$task","thought_id":"th-$id","reason":"It asks","priority":"high","status":"pending","question":"May I?","context":$context}"""

        fun quoted(json: String) = "\"" + json.replace("\"", "\\\"") + "\""

        val BASE_LINK = row(
            "d-base", task = "BASE_LINK_${DIGEST.take(16)}_20261224",
            context = """{"proposed_base_link":${quoted("""{"template_name":"default","template_version":"3.0","manifest_digest":"$DIGEST","pre_approved":true}""")},
                "identity_change":${quoted("""{"kind":"base_link","template":{"template_name":"default","template_version":"3.0","manifest_digest":"$DIGEST"}}""")}}""",
        )
    }
}
