package ai.ciris.mobile.shared.api

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** What an AI assistant leaves out for whoever is no administrator (CIRISAgent 3.1.3): the answer is read all the same. */
@OptIn(ExperimentalCoroutinesApi::class)
class AssistantLeavesOutTest {
    @Test
    fun an_answer_with_the_private_parts_left_out_is_an_answer() = runTest {
        val node = FakeSessionNode(StandardTestDispatcher(testScheduler), route = { hit ->
            when (hit.path) {
                "/v1/system/adapters" -> FakeSessionNode.Reply(
                    200,
                    """{"data":{"adapters":[{"adapter_id":"cli_1","adapter_type":"cli","is_running":true,"loaded_at":null,"services_registered":[],
                    "config_params":{"adapter_type":"cli","enabled":true,"persist":false,"settings":{},"adapter_config":null},
                    "metrics":null,"last_activity":null,"tools":null}],"total_count":1,"running_count":1},"metadata":{"timestamp":"2026-12-25T08:00:00Z"}}""",
                )
                "/v1/telemetry/overview" -> FakeSessionNode.Reply(200, """{"data":{"uptime_seconds":5.0,"cognitive_state":"WORK","healthy_services":22,"current_task":null}}""")
                "/v1/agent/status" -> FakeSessionNode.Reply(
                    200,
                    """{"data":{"agent_id":"a","name":"Ally","version":"3.1.3","codename":"x","cognitive_state":"WORK","uptime_seconds":5.0,"messages_processed":1,
                    "last_activity":null,"current_task":null,"services_active":22,"memory_usage_mb":1.0,"multi_provider_services":null},"metadata":{"timestamp":"2026-12-25T08:00:00Z"}}""",
                )
                else -> null
            }
        })
        node.live += "s"
        val client = CIRISApiClient(node.url, "s", node.engine)
        assertEquals("cli_1", client.listAdapters().adapters.single().adapterId)
        assertEquals("WORK", client.getTelemetry().data.cognitive_state)
        assertEquals("WORK", client.getUnifiedTelemetry().cognitiveState)
        assertEquals(null, client.getAccordHalt(), "no halt was reported")
    }
}
