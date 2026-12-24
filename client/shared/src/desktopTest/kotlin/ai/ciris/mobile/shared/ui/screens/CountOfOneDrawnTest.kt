package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.ContextEnrichmentResponse
import ai.ciris.mobile.shared.api.EnrichmentCacheStatsData
import ai.ciris.mobile.shared.api.ScheduledTaskData
import ai.ciris.mobile.shared.api.ToolInfoData
import ai.ciris.mobile.shared.api.ToolsResult
import ai.ciris.mobile.shared.approvals.ApprovalKind
import ai.ciris.mobile.shared.approvals.PendingApproval
import ai.ciris.mobile.shared.approvals.RequestedBudget
import ai.ciris.mobile.shared.models.AgentRead
import ai.ciris.mobile.shared.models.LoadableAdapterData
import ai.ciris.mobile.shared.models.LoadableAdaptersData
import ai.ciris.mobile.shared.models.federation.LocalPeerState
import ai.ciris.mobile.shared.models.federation.PeerTrustState
import ai.ciris.mobile.shared.ui.components.AdapterWizardActions
import ai.ciris.mobile.shared.ui.components.AdapterWizardCard
import ai.ciris.mobile.shared.ui.components.PendingApprovalsCard
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.WordScene
import ai.ciris.mobile.shared.ui.screens.federation.FederationStreamControlBar
import ai.ciris.mobile.shared.ui.screens.federation.TransportList
import ai.ciris.mobile.shared.ui.screens.federation.TrustGraphPage
import ai.ciris.mobile.shared.viewmodels.AdaptersWizard
import ai.ciris.mobile.shared.viewmodels.EnvironmentInfoScreenState
import ai.ciris.mobile.shared.viewmodels.Reading
import ai.ciris.mobile.shared.viewmodels.SchedulerScreenState
import ai.ciris.mobile.shared.viewmodels.ToolsScreenState
import ai.ciris.mobile.shared.viewmodels.federation.FederationStreamConnectionState
import ai.ciris.mobile.shared.viewmodels.federation.PeerWithReachability
import ai.ciris.mobile.shared.viewmodels.federation.TransportRow
import ai.ciris.mobile.shared.viewmodels.federation.TransportStatus
import androidx.compose.runtime.Composable
import kotlinx.datetime.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertTrue

/** One of a thing has a sentence of its own: "1 peers" and "1 tasks" were drawn, and one is what a person often has. */
class CountOfOneDrawnTest {
    @BeforeTest fun setUp() = FirstRunKit.arm()
    @AfterTest fun tearDown() = FirstRunKit.disarm()

    /** [page] drawn with one thing says [one], and with two of them [two]. */
    private fun says(one: String, two: String, page: @Composable (Int) -> Unit) {
        for ((n, sentence) in listOf(1 to one, 2 to two)) {
            val words = WordScene(900, 2400) { FirstRunKit.Themed { page(n) } }.use { it.frames(); it.words() }
            assertTrue(sentence in words, "with $n, \"$sentence\" is not among $words")
        }
    }

    private fun peer(id: String, canonical: Boolean) =
        PeerWithReachability(LocalPeerState(id, "AAAA", canonical = canonical, trust = PeerTrustState.TRUSTED, firstSeen = Instant.parse("2026-12-24T09:00:00Z")))

    @Test
    fun peers_on_the_trust_graph() = says("1 peer · 1 canonical", "2 peers · 1 canonical") { n ->
        TrustGraphPage(Reading.Answered(List(n) { peer("ciris-node-$it", canonical = it == 0) }), Reading.Idle, selectedPeerId = null, onRefresh = {}, onPeerTap = {})
    }

    @Test
    fun peers_a_transport_reaches() = says("100% (1 peer)", "100% (2 peers)") { n ->
        TransportList(Reading.Answered(listOf(TransportRow("tcp", bytesIn = 10, bytesOut = 10, reachRatio = 1.0, peerCount = n)))) { TransportStatus.ACTIVE }
    }

    @Test
    fun events_of_a_stream() = says("1 event", "2 events") { n ->
        FederationStreamControlBar(paused = false, FederationStreamConnectionState.CONNECTED, eventCount = n, onPauseToggle = {}, onClear = {}, onReconnect = {})
    }

    @Test
    fun entries_of_the_record() = says("Showing 1 entry", "Showing 2 entries") { n ->
        val entries = List(n) { AuditEntryData("e$it", "AuditEventType.HANDLER_ACTION_SPEAK", "agent", "2026-09-04T11:02:19+00:00", "success") }
        AuditScreen(AuditScreenState(entries = entries, listed = true, totalEntries = n), onRefresh = {}, onLoadMore = {}, onFilterChange = {})
    }

    @Test
    fun scheduled_tasks() = says("1 task", "2 tasks") { n ->
        val tasks = List(n) {
            ScheduledTaskData(taskId = "t-$it", name = "Task $it", goalDescription = "Keep them alive", status = "PENDING", deferUntil = null,
                scheduleCron = "0 9 * * *", createdAt = "2026-12-24T09:00:00Z", isRecurring = true)
        }
        SchedulerScreen(SchedulerScreenState(list = Reading.Answered(tasks)), {}, { _, _, _, _, _ -> }, {}, {}, {})
    }

    @Test
    fun tools_that_match() = says("1 tool", "2 tools") { n ->
        val tools = List(n) { ToolInfoData("tool_$it", "Reads a file", "FileService", "files", 0.0, "When a file is named", emptyList()) }
        ToolsScreen(ToolsScreenState(list = Reading.Answered(ToolsResult(tools, listOf("FileService"), 1, n))), tools, listOf("files"), listOf("FileService"), {}, {}, {}, {})
    }

    @Test
    fun what_reports_to_the_environment_page() = says("Context Enrichment (1 source)", "Context Enrichment (2 sources)") { n ->
        val counts = EnrichmentCacheStatsData(n, hits = null, misses = null, hitRatePct = null, startupPopulated = null)
        val reports = ContextEnrichmentResponse(List(n) { "adapter_$it:status" to """{"count":1}""" }.toMap(), counts)
        EnvironmentInfoScreen(
            state = EnvironmentInfoScreenState(agentAttached = true, enrichment = reports), onRefresh = {}, onNavigateBack = {}, onCategorySelected = {},
            onAddItem = {}, onCreateItem = { _, _, _, _, _ -> }, onDeleteItem = {}, onDismissAddDialog = {}, onRemoveAsked = {},
        )
    }

    @Test
    fun steps_of_an_adapters_setup() = says("1 step", "2 steps") { n ->
        val type = LoadableAdapterData(
            "hosted", "hosted", "Hosted", requiresConfiguration = true, workflowType = null, stepCount = n, requiresOauth = false,
            serviceTypes = emptyList(), platformAvailable = true, missingDependencies = emptyList(),
        )
        AdapterWizardCard(
            AdaptersWizard(types = AgentRead.Ok(LoadableAdaptersData(listOf(type), 1, 1, 0))),
            AdapterWizardActions(),
        )
    }

    @Test
    fun budget_decisions_that_wait() = says(
        "1 of these needs a budget decision before the AI assistant can act.",
        "2 of these need a budget decision before the AI assistant can act.",
    ) { n ->
        PendingApprovalsCard(
            List(n) {
                PendingApproval("p$it", ApprovalKind.TICKET_PROPOSAL, "Buy seeds", "For the garden", "2026-12-24T09:00:00Z", "normal", "agent", "waiting",
                    requestedBudget = RequestedBudget("12.00", "EUR", "seeds", null))
            },
            onApprovalClick = {},
        )
    }
}
