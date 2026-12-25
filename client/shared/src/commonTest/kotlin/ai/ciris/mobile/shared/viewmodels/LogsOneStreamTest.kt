package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.LogOrigin
import ai.ciris.mobile.shared.api.LogsAsk
import ai.ciris.mobile.shared.api.LogsDownload
import ai.ciris.mobile.shared.api.LogsDownloadApi
import ai.ciris.mobile.shared.api.LogsReadApi
import ai.ciris.mobile.shared.api.LogsRoute
import ai.ciris.mobile.shared.api.RefusedText
import ai.ciris.mobile.shared.api.SystemLogApiData
import ai.ciris.mobile.shared.api.SystemLogsData
import ai.ciris.mobile.shared.api.logTimeMicros
import ai.ciris.mobile.shared.api.logsAsks
import ai.ciris.mobile.shared.api.mergeLogLines
import ai.ciris.mobile.shared.api.wireLevelsAtOrAbove
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.platform.AppVisibility
import ai.ciris.mobile.shared.ui.screens.LogsAfterDownload
import ai.ciris.mobile.shared.ui.screens.LogsFilter
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.logsAfterDownload
import ai.ciris.mobile.shared.ui.screens.logsDownloadEnabled
import ai.ciris.mobile.shared.ui.screens.logsReadState
import ai.ciris.mobile.shared.ui.screens.logsShowsEmpty
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **System Logs is one stream, and Download always writes a file** (CSD-029; the owner's ruling
 * of 2026-12-14, CIRISClient#477). A person on an Android phone could not send logs for a call
 * problem: Download was hidden whenever the source was Node. These drive the real view model
 * against a fake of the two log routes and the agent's download, on virtual time, and count what
 * is asked.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LogsOneStreamTest {

    private val made = mutableListOf<LogsViewModel>()

    @BeforeTest fun setup() { Dispatchers.setMain(StandardTestDispatcher()) }

    // lint: test-scheduler-main — Main is a StandardTestDispatcher: a cancelled poll's resume is
    // queued on the test scheduler, which nothing advances after the test.
    @AfterTest fun tearDown() {
        made.forEach { it.stopPolling() }
        AppVisibility.resetForTests()
        Dispatchers.resetMain()
    }

    private fun line(ts: String, level: String, message: String, service: String = "svc") =
        SystemLogApiData(timestamp = ts, level = level, service = service, message = message)

    /** The two log routes. Each answers the lines it holds at the level asked, newest [limit]; null refuses. */
    private class Host(
        var node: List<SystemLogApiData>? = emptyList(),
        var brain: List<SystemLogApiData>? = emptyList(),
        /** The node answers newest first, as CIRISServer does. */
        val nodeNewestFirst: Boolean = true,
    ) : LogsReadApi {
        val asked = mutableListOf<String>()
        /** Set: the assistant's answer comes when this is completed. */
        var brainWaits: CompletableDeferred<Unit>? = null
        /** Set: that route answers no, as the client throws it. */
        var nodeSaysNo: AnsweredError? = null
        var brainSaysNo: AnsweredError? = null
        private fun page(all: List<SystemLogApiData>, level: String?, service: String?, limit: Int): List<SystemLogApiData> =
            all.filter { level == null || it.level.equals(level, ignoreCase = true) }
                .filter { service == null || service in it.service }.takeLast(limit)
        override suspend fun brainLogs(level: String?, service: String?, limit: Int): SystemLogsData {
            asked += "brain:${level ?: "*"}"
            brainWaits?.await()
            brainSaysNo?.let { throw it }
            val got = page(brain ?: throw RuntimeException("API error: HTTP 502"), level, service, limit)
            return SystemLogsData(got, got.size, false)
        }
        override suspend fun nodeLogs(level: String?, service: String?, limit: Int): SystemLogsData {
            asked += "node:${level ?: "*"}"
            nodeSaysNo?.let { throw it }
            val got = page(node ?: throw RuntimeException("API error: HTTP 401"), level, service, limit)
            return SystemLogsData(if (nodeNewestFirst) got.reversed() else got, got.size, false)
        }
    }

    private class Agent(val answer: LogsDownload) : LogsDownloadApi {
        var asked = 0
        override suspend fun download(tailKib: Int): LogsDownload { asked++; return answer }
    }

    private val saved = mutableListOf<Pair<String, String>>()
    private val shared = mutableListOf<Pair<String, String>>()
    private val revealed = mutableListOf<String>()

    private fun vm(
        host: Host = Host(),
        agent: Agent = Agent(LogsDownload.Got(ByteArray(4), "ciris-logs.zip", 3)),
        edition: NodeEdition = NodeEdition.EDITION_2,
        hasAgent: Boolean = true,
        writes: Boolean = true,
        canShare: Boolean = true,
        canReveal: Boolean = false,
    ) = LogsViewModel(
        CIRISApiClient("http://127.0.0.1:9", "tok"), agent,
        save = { n, t, _ -> saved += n to t; if (writes) "Downloads/$n" else null },
        share = { n, t, _ -> shared += n to t; true },
        canShare = canShare,
        localBundle = { why -> "device.txt" to "logs download: $why" },
        reads = host,
        edition = { edition },
        redact = { it },
        hasAgent = { hasAgent },
        canReveal = canReveal,
        reveal = { revealed += it; true },
    ).also { made += it }

    private fun TestScope.open(vm: LogsViewModel) { vm.startPolling(); runCurrent() }

    /**
     * `runTest`, with every screen closed before it returns: `runTest` runs the scheduler dry
     * when its body ends, and a list that re-reads itself on a timer never runs dry.
     */
    private fun stream(body: suspend TestScope.() -> Unit) = runTest {
        try {
            body()
        } finally {
            made.forEach { it.stopPolling() }
        }
    }

    // ── One stream ────────────────────────────────────────────────────────────

    @Test fun the_two_origins_are_one_list_ordered_by_time_and_each_line_keeps_its_origin() = stream {
        val host = Host(
            node = listOf(
                line("2026-12-14T08:00:01.000100Z", "INFO", "node one"),
                line("2026-12-14T08:00:03.000000Z", "WARN", "node three"),
            ),
            // The agent writes an offset, not Z, and answers oldest first.
            brain = listOf(
                line("2026-12-14T08:00:02.500000+00:00", "INFO", "agent two"),
                line("2026-12-14T08:00:04+00:00", "ERROR", "agent four"),
            ),
        )
        val vm = vm(host); open(vm)
        val logs = vm.state.value.logs
        assertEquals(listOf("node one", "agent two", "node three", "agent four"), logs.map { it.message })
        assertEquals(listOf(LogOrigin.DEVICE, LogOrigin.AGENT, LogOrigin.DEVICE, LogOrigin.AGENT), logs.map { it.origin })
        assertEquals(logs.map { logTimeMicros(it.timestamp) }, logs.map { logTimeMicros(it.timestamp) }.sortedBy { it })
        assertEquals(listOf(LogOrigin.DEVICE, LogOrigin.AGENT), vm.state.value.origins)
        assertTrue(vm.state.value.unread.isEmpty())
        assertNull(vm.state.value.error)
    }

    @Test fun the_filter_by_origin_shows_only_that_origins_lines_and_asks_only_its_route() = stream {
        val host = Host(
            node = listOf(line("2026-12-14T08:00:01Z", "INFO", "node one")),
            brain = listOf(line("2026-12-14T08:00:02Z", "INFO", "agent two")),
        )
        val vm = vm(host); open(vm)
        host.asked.clear()
        vm.updateFilter(LogsFilter(origin = LogOrigin.AGENT)); runCurrent()
        assertEquals(listOf("agent two"), vm.state.value.logs.map { it.message })
        assertTrue(vm.state.value.logs.all { it.origin == LogOrigin.AGENT })
        assertEquals(listOf("brain:*"), host.asked, "the device's route is not asked for lines that will not be shown")
        host.asked.clear()
        vm.updateFilter(LogsFilter(origin = LogOrigin.DEVICE)); runCurrent()
        assertEquals(listOf("node one"), vm.state.value.logs.map { it.message })
        assertEquals(listOf("node:*"), host.asked)
        vm.updateFilter(LogsFilter()); runCurrent()
        assertEquals(2, vm.state.value.logs.size)
    }

    /** What an AI assistant from 3.1.1 answers: its own lines and, under `ciris_node`, the node's. */
    private val bothAtTheAssistant = listOf(
        line("2026-12-14T08:00:01.000+00:00", "INFO", "ciris_server::http_log: node one", service = "ciris_node"),
        line("2026-12-14T08:00:02+00:00", "INFO", "agent two"),
    )

    @Test fun the_devices_lines_in_the_assistants_answer_are_not_drawn_a_second_time() = stream {
        val host = Host(node = listOf(line("2026-12-14T08:00:01.000100Z", "INFO", "node one")), brain = bothAtTheAssistant)
        val vm = vm(host); open(vm)
        assertEquals(listOf("node one", "agent two"), vm.state.value.logs.map { it.message })
        assertEquals(listOf(LogOrigin.DEVICE, LogOrigin.AGENT), vm.state.value.logs.map { it.origin })
        host.asked.clear()
        vm.updateFilter(LogsFilter(origin = LogOrigin.AGENT)); runCurrent()
        assertEquals(listOf("agent two"), vm.state.value.logs.map { it.message }, "the device's lines are not the assistant's")
        assertEquals(listOf("brain:*"), host.asked)
        host.asked.clear()
        vm.updateFilter(LogsFilter(origin = LogOrigin.DEVICE)); runCurrent()
        assertEquals(listOf("node one"), vm.state.value.logs.map { it.message })
        assertEquals(listOf("node:*"), host.asked, "the device's own answer is enough")
    }

    @Test fun a_node_inside_the_assistants_process_has_its_lines_in_the_assistants_answer_and_they_are_the_devices() = stream {
        val host = Host(node = emptyList(), brain = bothAtTheAssistant)
        val vm = vm(host); open(vm)
        assertEquals(listOf(LogOrigin.DEVICE, LogOrigin.AGENT), vm.state.value.logs.map { it.origin })
        vm.updateFilter(LogsFilter(origin = LogOrigin.DEVICE)); runCurrent()
        assertEquals(listOf(LogOrigin.DEVICE), vm.state.value.logs.map { it.origin })
        assertNull(vm.state.value.error)
        // The device's own route silent: its lines came all the same, and nothing is said to be missing.
        host.node = null
        vm.updateFilter(LogsFilter()); runCurrent()
        assertEquals(2, vm.state.value.logs.size)
        assertTrue(vm.state.value.unread.isEmpty())
        // Nobody has a line of the device's, and its route does not answer: that is a failure, not an empty list.
        host.brain = listOf(line("2026-12-14T08:00:02+00:00", "INFO", "agent two"))
        vm.updateFilter(LogsFilter(origin = LogOrigin.DEVICE)); runCurrent()
        assertTrue(vm.state.value.error != null)
    }

    @Test fun a_line_keeps_its_id_when_newer_ones_come_and_two_alike_do_not_share_one() = stream {
        val twice = line("2026-12-14T08:00:01Z", "INFO", "same words")
        val host = Host(node = listOf(twice, twice))
        val vm = vm(host, hasAgent = false); open(vm)
        val first = vm.state.value.logs.map { it.id }
        assertEquals(2, first.toSet().size)
        host.node = listOf(line("2026-12-14T08:00:00Z", "INFO", "late to arrive"), twice, twice, line("2026-12-14T08:00:02Z", "INFO", "newer"))
        vm.refresh(); runCurrent()
        assertEquals(first, vm.state.value.logs.filter { it.message == "same words" }.map { it.id })
    }

    @Test fun a_changed_filter_lets_go_of_the_lines_that_answered_the_last_one() = stream {
        val host = Host(node = listOf(line("2026-12-14T08:00:01Z", "INFO", "only info")))
        val vm = vm(host, hasAgent = false); open(vm)
        assertEquals("populated", logsReadState(vm.state.value, LogOrigin.DEVICE))
        vm.updateFilter(LogsFilter(level = "ERROR"))
        assertTrue(vm.state.value.logs.isEmpty(), "INFO lines are not the answer to ERROR+")
        host.node = null
        runCurrent()
        assertEquals("error", logsReadState(vm.state.value, LogOrigin.DEVICE))
        assertTrue(vm.state.value.logs.isEmpty(), "and none stands under the failure")
    }

    @Test fun a_slow_assistant_does_not_hold_back_the_devices_lines() = stream {
        val host = Host(node = listOf(line("2026-12-14T08:00:01Z", "INFO", "node one")), brain = listOf(line("2026-12-14T08:00:02Z", "INFO", "agent two")))
        host.brainWaits = CompletableDeferred()
        val vm = vm(host); open(vm)
        assertEquals(listOf("node one"), vm.state.value.logs.map { it.message }, "shown while the assistant is awaited")
        assertEquals("populated", logsReadState(vm.state.value, LogOrigin.DEVICE))
        assertEquals("loading", logsReadState(vm.state.value, LogOrigin.AGENT))
        assertTrue(vm.state.value.unread.isEmpty(), "still awaited is not missing")
        host.brainWaits!!.complete(Unit); host.brainWaits = null; runCurrent()
        assertEquals(listOf("node one", "agent two"), vm.state.value.logs.map { it.message })
        assertFalse(vm.state.value.isLoading)
    }

    @Test fun the_screen_opens_afresh_and_not_on_the_last_visits_search_and_filter() = stream {
        val host = Host(node = listOf(line("2026-12-14T08:00:01Z", "INFO", "one"), line("2026-12-14T08:00:02Z", "ERROR", "two")))
        val vm = vm(host, hasAgent = false); open(vm)
        vm.updateFilter(LogsFilter(level = "ERROR")); runCurrent()
        vm.updateSearch("nothing has this")
        assertTrue(logsShowsEmpty(vm.state.value))
        vm.stopPolling()
        assertTrue(vm.state.value.logs.isEmpty(), "nothing of the last visit is drawn before this one's answer")
        open(vm)
        assertEquals(listOf("one", "two"), vm.state.value.logs.map { it.message })
        assertEquals(LogsFilter(), vm.state.value.filter)
        assertEquals("", vm.state.value.searchQuery)
    }

    @Test fun a_picked_service_can_be_changed_and_taken_off_when_it_has_no_line() = stream {
        val host = Host(node = listOf(line("2026-12-14T08:00:01Z", "INFO", "a", service = "ciris_server::http_log"), line("2026-12-14T08:00:02Z", "INFO", "b", service = "ciris_server::relay")))
        val vm = vm(host, hasAgent = false); open(vm)
        assertEquals(listOf("ciris_server::http_log", "ciris_server::relay"), vm.state.value.availableServices)
        vm.updateFilter(LogsFilter(service = "ciris_server::relay", level = "ERROR")); runCurrent()
        assertTrue(vm.state.value.logs.isEmpty())
        assertEquals(listOf("ciris_server::http_log", "ciris_server::relay"), vm.state.value.availableServices)
    }

    // csd-case: CSD-029 device=ok
    // csd-case: CSD-029 agent=ok
    // csd-case: CSD-029 agent.answer=listed
    @Test fun each_origins_read_says_its_own_state() = stream {
        val host = Host(node = emptyList(), brain = null)
        val vm = vm(host)
        assertEquals("idle", logsReadState(vm.state.value, LogOrigin.DEVICE))
        open(vm)
        assertEquals("empty", logsReadState(vm.state.value, LogOrigin.DEVICE))
        assertEquals("error", logsReadState(vm.state.value, LogOrigin.AGENT))
        assertFalse(logsShowsEmpty(vm.state.value), "nothing here and one that did not answer is not an empty log")
        host.brain = listOf(line("2026-12-14T08:00:02Z", "INFO", "agent two"))
        vm.refresh(); runCurrent()
        assertEquals("populated", logsReadState(vm.state.value, LogOrigin.AGENT))
        vm.updateSearch("no such words")
        assertTrue(logsShowsEmpty(vm.state.value))
        assertEquals("populated", logsReadState(vm.state.value, LogOrigin.AGENT), "the search asks nothing and changes no read")
        vm.updateFilter(LogsFilter(origin = LogOrigin.AGENT)); runCurrent()
        assertNull(logsReadState(vm.state.value, LogOrigin.DEVICE), "not asked, not said")
    }

    @Test fun when_the_agent_does_not_answer_the_devices_lines_still_show_and_the_screen_says_whose_are_missing() = stream {
        val host = Host(node = listOf(line("2026-12-14T08:00:01Z", "INFO", "node is fine")), brain = null)
        val vm = vm(host); open(vm)
        assertEquals(listOf("node is fine"), vm.state.value.logs.map { it.message })
        assertEquals(setOf(LogOrigin.AGENT), vm.state.value.unread)
        assertNull(vm.state.value.error, "one origin answering is not a failed read")
    }

    // csd-case: CSD-029 device=failed
    // csd-case: CSD-029 agent=failed
    @Test fun when_nothing_answers_it_is_an_error_and_never_an_empty_list() = stream {
        val vm = vm(Host(node = null, brain = null)); open(vm)
        assertEquals<ReadFailure?>(ReadFailure.Failed("API error: HTTP 401"), vm.state.value.error)
        assertFalse(ai.ciris.mobile.shared.ui.screens.logsShowsEmpty(vm.state.value))
    }

    // ── A no is not a failure (CIRISClient#699) ───────────────────────────────

    /** The owner's stop, as every route of the assistant but a few answers it (ciris_agent 3.1.1, `held_allowlist.py`). */
    private val stopped = AnsweredError.of(
        "API error: HTTP 423", 423, """{"detail":{"kind":"stopped_by_owner","message":"This agent was stopped","since":"2026-12-24T07:40:00Z"}}""", carriedSession = true,
    )
    private val tooMany = AnsweredError.of("API error: HTTP 429", 429, """{"error":"rate_limit_exceeded","retry_after":1}""", carriedSession = true)
    /** The device's own route, asked from another computer without the owner's session (CIRISServer 0.7.8, `operator_gate.rs`). */
    private val notTheOwner = AnsweredError.of(
        "API error: HTTP 403", 403, """{"error":"federation peer sideband writes require the owner (SYSTEM_ADMIN) role"}""", carriedSession = true,
    )
    private val nodeOne = listOf(line("2026-12-14T08:00:01Z", "INFO", "node one"))
    private val agentTwo = listOf(line("2026-12-14T08:00:02Z", "INFO", "agent two"))

    // csd-case: CSD-029 agent.answer=refused
    @Test fun a_stopped_assistant_is_said_as_that_and_hides_nothing_of_the_device() = stream {
        val host = Host(node = nodeOne, brain = agentTwo).apply { brainSaysNo = stopped }
        val vm = vm(host); open(vm)
        assertEquals(listOf("node one"), vm.state.value.logs.map { it.message })
        assertEquals(setOf(LogOrigin.AGENT), vm.state.value.unread, "whose lines are missing")
        assertEquals(RefusedText.STOPPED, vm.state.value.refused[LogOrigin.AGENT]?.textKey, "and why")
        assertNull(vm.state.value.error)
        assertEquals("refused", logsReadState(vm.state.value, LogOrigin.AGENT))
        assertEquals("populated", logsReadState(vm.state.value, LogOrigin.DEVICE))
        // It can be resumed at any time, so it is asked again, and its lines come back by themselves.
        host.asked.clear()
        advanceTimeBy(LogsViewModel.POLL_INTERVAL_MS + 1)
        assertEquals(listOf("node:*", "brain:*"), host.asked)
        host.brainSaysNo = null
        advanceTimeBy(LogsViewModel.POLL_INTERVAL_MS + 1)
        assertEquals(listOf("node one", "agent two"), vm.state.value.logs.map { it.message })
        assertTrue(vm.state.value.refused.isEmpty() && vm.state.value.unread.isEmpty())
    }

    // csd-case: CSD-029 agent.answer=limited
    @Test fun too_many_requests_is_said_as_that_and_asked_again() = stream {
        val host = Host(node = emptyList()).apply { brainSaysNo = tooMany }
        val vm = vm(host); open(vm)
        assertEquals(RefusedText.TOO_MANY_REQUESTS, vm.state.value.refused[LogOrigin.AGENT]?.textKey)
        assertFalse(logsShowsEmpty(vm.state.value), "nothing here and one that said no is not an empty log")
        host.asked.clear()
        advanceTimeBy(LogsViewModel.POLL_INTERVAL_MS + 1)
        assertTrue("brain:*" in host.asked)
    }

    @Test fun a_no_that_asking_again_cannot_change_is_not_asked_by_the_timer_and_its_reason_stays() = stream {
        val host = Host(node = nodeOne, brain = agentTwo).apply { nodeSaysNo = notTheOwner }
        val vm = vm(host); open(vm)
        assertEquals(listOf("agent two"), vm.state.value.logs.map { it.message })
        assertEquals(RefusedText.NOT_THE_OWNER, vm.state.value.refused[LogOrigin.DEVICE]?.textKey)
        host.asked.clear()
        advanceTimeBy(3 * LogsViewModel.POLL_INTERVAL_MS + 1)
        assertEquals(listOf("brain:*", "brain:*", "brain:*"), host.asked, "the assistant's lines are still read again")
        assertEquals("refused", logsReadState(vm.state.value, LogOrigin.DEVICE))
        assertEquals(setOf(LogOrigin.DEVICE), vm.state.value.unread)
        assertTrue(vm.state.value.refreshIntervalSeconds > 0)
        // Refresh is the person asking.
        host.nodeSaysNo = null
        host.asked.clear()
        vm.refresh(); runCurrent()
        assertEquals(listOf("node:*", "brain:*"), host.asked)
        assertEquals(listOf("node one", "agent two"), vm.state.value.logs.map { it.message })
        assertTrue(vm.state.value.refused.isEmpty())
    }

    @Test fun where_everyone_said_a_no_that_stands_the_list_does_not_say_it_refreshes_itself() = stream {
        val host = Host().apply { nodeSaysNo = notTheOwner }
        val vm = vm(host, hasAgent = false); open(vm)
        assertNull(vm.state.value.error, "nothing failed")
        assertEquals("refused", logsReadState(vm.state.value, LogOrigin.DEVICE))
        assertFalse(logsShowsEmpty(vm.state.value))
        assertEquals(0, vm.state.value.refreshIntervalSeconds)
        host.asked.clear()
        advanceTimeBy(3 * LogsViewModel.POLL_INTERVAL_MS + 1)
        assertTrue(host.asked.isEmpty(), "${host.asked}")
        // A changed filter is another question, and the person's.
        vm.updateFilter(LogsFilter(level = "ERROR")); runCurrent()
        assertEquals(listOf("node:*"), host.asked)
        // So is the screen opened again.
        host.nodeSaysNo = null; host.node = nodeOne
        vm.stopPolling(); open(vm)
        assertEquals(listOf("node one"), vm.state.value.logs.map { it.message })
        assertTrue(vm.state.value.refreshIntervalSeconds > 0)
    }

    @Test fun one_that_says_no_and_one_that_does_not_answer_are_told_apart() = stream {
        val host = Host(node = nodeOne, brain = agentTwo)
        val vm = vm(host); open(vm)
        assertEquals(2, vm.state.value.logs.size)
        host.node = null
        host.brainSaysNo = stopped
        advanceTimeBy(LogsViewModel.POLL_INTERVAL_MS + 1)
        // The device's lines were read before it fell silent and stay under the failure; the assistant answered, and its answer is no.
        assertEquals(listOf("node one"), vm.state.value.logs.map { it.message })
        assertEquals("error", logsReadState(vm.state.value, LogOrigin.DEVICE))
        assertEquals("refused", logsReadState(vm.state.value, LogOrigin.AGENT))
        assertEquals(setOf(LogOrigin.AGENT), vm.state.value.unread)
        assertTrue(vm.state.value.error is ReadFailure.Failed)
        // Nothing read before: both are missing, the one with a reason first.
        vm.stopPolling(); open(vm)
        assertTrue(vm.state.value.logs.isEmpty())
        assertEquals(listOf(LogOrigin.AGENT, LogOrigin.DEVICE), vm.state.value.unread.toList())
    }

    @Test fun a_device_that_says_no_misses_nothing_where_the_assistant_hands_over_its_lines() = stream {
        val host = Host(brain = bothAtTheAssistant).apply { nodeSaysNo = notTheOwner }
        val vm = vm(host); open(vm)
        assertEquals(listOf(LogOrigin.DEVICE, LogOrigin.AGENT), vm.state.value.logs.map { it.origin })
        assertTrue(vm.state.value.unread.isEmpty(), "nothing is missing, so nothing is said to be")
        // Narrowed to the device its lines come from there too, and go on coming.
        vm.updateFilter(LogsFilter(origin = LogOrigin.DEVICE)); runCurrent()
        assertEquals(listOf(LogOrigin.DEVICE), vm.state.value.logs.map { it.origin })
        host.asked.clear()
        advanceTimeBy(LogsViewModel.POLL_INTERVAL_MS + 1)
        assertEquals(listOf("brain:*"), host.asked)
        assertTrue(vm.state.value.refreshIntervalSeconds > 0)
    }

    @Test fun an_install_with_no_agent_asks_the_device_only() = stream {
        val host = Host(node = listOf(line("2026-12-14T08:00:01Z", "INFO", "node one")))
        val vm = vm(host, hasAgent = false); open(vm)
        assertEquals(listOf("node:*"), host.asked)
        assertEquals(listOf(LogOrigin.DEVICE), vm.state.value.origins)
        assertEquals(listOf(LogOrigin.DEVICE), vm.state.value.logs.map { it.origin })
    }

    @Test fun which_routes_are_asked_follows_the_edition_and_whether_there_is_an_agent() {
        val device = LogsAsk(LogOrigin.DEVICE, LogsRoute.NODE_OWN)
        val agent = LogsAsk(LogOrigin.AGENT, LogsRoute.BRAIN)
        assertEquals(listOf(device, agent), logsAsks(hasAgent = true, edition = NodeEdition.EDITION_2))
        assertEquals(listOf(device), logsAsks(hasAgent = false, edition = NodeEdition.EDITION_2))
        // Before edition 2, and with the edition unread, /v1/telemetry/logs is the only route.
        assertEquals(listOf(agent), logsAsks(hasAgent = true, edition = NodeEdition.EDITION_1))
        assertEquals(listOf(agent), logsAsks(hasAgent = true, edition = NodeEdition.UNKNOWN))
        assertEquals(listOf(LogsAsk(LogOrigin.DEVICE, LogsRoute.BRAIN)), logsAsks(hasAgent = false, edition = NodeEdition.EDITION_1))
    }

    @Test fun the_merge_keeps_the_newest_page_and_a_line_with_no_time_is_the_oldest() {
        val merged = mergeLogLines(
            mapOf(
                LogOrigin.DEVICE to listOf(line("2026-12-14T08:00:03Z", "INFO", "c"), line("", "INFO", "no time")),
                LogOrigin.AGENT to listOf(line("2026-12-14 08:00:01.250", "INFO", "a"), line("2026-12-14T08:00:02Z", "INFO", "b")),
            ),
            limit = 3,
        )
        assertEquals(listOf("a", "b", "c"), merged.map { it.line.message })
        assertEquals(listOf(LogOrigin.AGENT, LogOrigin.AGENT, LogOrigin.DEVICE), merged.map { it.origin })
    }

    // ── The level is a minimum, INFO by default, and what it costs ────────────

    @Test fun the_default_level_is_info_and_hides_debug() = stream {
        assertEquals("INFO", LogsFilter().level)
        val host = Host(
            node = listOf(
                line("2026-12-14T08:00:01Z", "DEBUG", "PKT_TX"),
                line("2026-12-14T08:00:02Z", "INFO", "listening"),
                line("2026-12-14T08:00:03Z", "ERROR", "boom"),
            ),
        )
        val vm = vm(host, hasAgent = false); open(vm)
        assertEquals(listOf("listening", "boom"), vm.state.value.logs.map { it.message })
        assertEquals(listOf("node:*"), host.asked, "a page that is not full is the whole answer: one request")
        vm.updateFilter(LogsFilter(level = null)); runCurrent()
        assertEquals(3, vm.state.value.logs.size)
    }

    @Test fun a_page_crowded_by_debug_is_asked_once_per_level_from_then_on() = stream {
        // The field report: a DEBUG line a millisecond. The newest page of everything holds no INFO at all.
        val flood = (0 until 300).map { line("2026-12-14T08:00:10.${it.toString().padStart(3, '0')}Z", "DEBUG", "PKT_TX $it") }
        val real = listOf(line("2026-12-14T08:00:01Z", "INFO", "listening"), line("2026-12-14T08:00:02Z", "WARN", "slow"), line("2026-12-14T08:00:03Z", "ERROR", "boom"))
        val host = Host(node = real + flood)
        val vm = vm(host, hasAgent = false); open(vm)
        assertEquals(listOf("listening", "slow", "boom"), vm.state.value.logs.map { it.message })
        assertEquals(listOf("node:*", "node:INFO", "node:WARN", "node:ERROR"), host.asked)
        // The next refresh does not ask for everything again: one request per level, three.
        host.asked.clear()
        advanceTimeBy(LogsViewModel.POLL_INTERVAL_MS + 1)
        assertEquals(listOf("node:INFO", "node:WARN", "node:ERROR"), host.asked)
        assertTrue(vm.state.value.logs.size <= LogsFilter().limit, "the list never holds more than a page")
    }

    @Test fun the_level_spellings_asked_are_each_hosts_own() {
        val e2 = NodeEdition.EDITION_2
        assertEquals(listOf<String?>("INFO", "WARN", "ERROR"), wireLevelsAtOrAbove("INFO", LogsRoute.NODE_OWN, e2))
        assertEquals(listOf<String?>("INFO", "WARNING", "ERROR", "CRITICAL"), wireLevelsAtOrAbove("INFO", LogsRoute.BRAIN, e2))
        assertEquals(listOf<String?>("ERROR", "CRITICAL"), wireLevelsAtOrAbove("ERROR", LogsRoute.BRAIN, e2))
        // Before edition 2 the one route may be either host: both spellings of a warning.
        assertEquals(listOf<String?>("WARNING", "WARN", "ERROR", "CRITICAL"), wireLevelsAtOrAbove("WARN", LogsRoute.BRAIN, NodeEdition.UNKNOWN))
        assertEquals(listOf<String?>(null), wireLevelsAtOrAbove(null, LogsRoute.BRAIN, e2))
    }

    // ── Nothing is fetched in the background or during a call ─────────────────

    @Test fun nothing_is_fetched_while_the_app_is_in_the_background_or_a_call_is_live() = stream {
        AppVisibility.resetForTests(clock = { testScheduler.currentTime }, enforced = true)
        val host = Host(node = listOf(line("2026-12-14T08:00:01Z", "INFO", "n")), brain = listOf(line("2026-12-14T08:00:02Z", "INFO", "a")))
        val vm = vm(host); open(vm)
        assertEquals(2, host.asked.size, "opening the screen reads each origin once")
        advanceTimeBy(LogsViewModel.POLL_INTERVAL_MS + 1)
        assertEquals(4, host.asked.size, "and it refreshes itself while it is in front")

        // The app leaves the screen. Well past the 30 s grace: not one request.
        AppVisibility.reportBackground()
        advanceTimeBy(AppVisibility.GRACE_MS + 20 * LogsViewModel.POLL_INTERVAL_MS)
        assertEquals(4, host.asked.size, "nothing is fetched in the background: ${host.asked}")
        AppVisibility.reportForeground(); runCurrent()
        assertEquals(6, host.asked.size, "back in front, it reads again")

        // A call is live, with the app in front: the list does not re-read itself.
        val call = Any()
        AppVisibility.hold(call, true)
        advanceTimeBy(20 * LogsViewModel.POLL_INTERVAL_MS)
        assertEquals(6, host.asked.size, "nothing is fetched during a call: ${host.asked}")
        assertTrue(vm.state.value.pausedForCall, "and the screen says it is paused")
        // Refresh is the person asking: one read, during the call too.
        vm.refresh(); runCurrent()
        assertEquals(8, host.asked.size)
        AppVisibility.hold(call, false); runCurrent()
        assertEquals(10, host.asked.size, "the call over, it reads again")
        assertFalse(vm.state.value.pausedForCall)
    }

    @Test fun leaving_the_screen_stops_the_reads() = stream {
        val host = Host(node = listOf(line("2026-12-14T08:00:01Z", "INFO", "n")))
        val vm = vm(host, hasAgent = false); open(vm)
        vm.stopPolling()
        advanceTimeBy(20 * LogsViewModel.POLL_INTERVAL_MS)
        assertEquals(1, host.asked.size)
    }

    // ── Download: always, in every mode ───────────────────────────────────────

    @Test fun download_may_be_pressed_in_every_state_but_a_download_in_progress() {
        val states = listOf(
            LogsDownloadState.Idle, LogsDownloadState.Saved("x", 1), LogsDownloadState.SavedLocal("x", null),
            LogsDownloadState.NotWritten("f"), LogsDownloadState.AgentTooOld, LogsDownloadState.NotOwner, LogsDownloadState.Failed("why"),
        )
        states.forEach { assertTrue(logsDownloadEnabled(it), "$it") }
        assertFalse(logsDownloadEnabled(LogsDownloadState.Working))
    }

    @Test fun with_no_agent_download_writes_this_devices_own_logs_and_asks_no_agent() = stream {
        val host = Host(node = listOf(line("2026-12-14T08:00:01Z", "INFO", "node line")))
        val agent = Agent(LogsDownload.AgentTooOld)
        val vm = vm(host, agent, hasAgent = false)
        vm.downloadLogs(); runCurrent()
        assertEquals(LogsDownloadState.SavedLocal("Downloads/device.txt", null, LocalCause.NO_AGENT), vm.download.value)
        assertEquals(0, agent.asked, "an install with no agent has no agent route to ask")
        assertEquals(listOf("device.txt" to "text/plain"), saved)
        assertEquals(listOf("node:*"), host.asked, "the node's own lines go in the file")
    }

    @Test fun with_no_agent_on_an_earlier_node_the_file_still_carries_the_nodes_lines() = stream {
        val host = Host(brain = listOf(line("2026-12-14T08:00:01Z", "INFO", "node line")))
        val vm = vm(host, hasAgent = false, edition = NodeEdition.EDITION_1)
        vm.downloadLogs(); runCurrent()
        assertEquals(LocalCause.NO_AGENT, (vm.download.value as LogsDownloadState.SavedLocal).cause)
        assertEquals(listOf("brain:*"), host.asked)
    }

    // csd-case: CSD-029 download=done
    // csd-case: CSD-029 download_result=saved
    @Test fun with_an_agent_download_saves_its_zip() = stream {
        val vm = vm()
        vm.downloadLogs(); runCurrent()
        assertEquals(LogsDownloadState.Saved("Downloads/ciris-logs.zip", 3), vm.download.value)
    }

    // csd-case: CSD-029 download=refused
    // csd-case: CSD-029 download_result=own_only
    // csd-case: CSD-029 download=failed
    // csd-case: CSD-029 download_result=unanswered
    @Test fun every_answer_but_the_zip_still_ends_with_a_file_and_says_why_it_is_the_devices() = stream {
        val cases = listOf(
            LogsDownload.AgentNotAnswering to LocalCause.AGENT_SILENT,
            LogsDownload.AgentTooOld to LocalCause.AGENT_TOO_OLD,
            LogsDownload.NotOwner("Insufficient permissions.") to LocalCause.NOT_OWNER,
            LogsDownload.Failed(500, "disk") to LocalCause.AGENT_REFUSED,
            LogsDownload.Failed(0, "Connection reset by peer") to LocalCause.AGENT_SILENT,
        )
        for ((answer, cause) in cases) {
            val vm = vm(agent = Agent(answer))
            vm.downloadLogs(); runCurrent()
            val state = vm.download.value
            assertTrue(state is LogsDownloadState.SavedLocal && state.cause == cause && state.where == "Downloads/device.txt", "$answer -> $state")
        }
    }

    @Test fun where_nothing_can_be_written_the_screen_says_so_and_offers_no_share() = stream {
        val vm = vm(hasAgent = false, writes = false)
        vm.downloadLogs(); runCurrent()
        assertEquals(LogsDownloadState.NotWritten("device.txt"), vm.download.value)
        assertTrue(logsAfterDownload(vm.download.value, canShare = true, canReveal = true).isEmpty())
        assertFalse(vm.shareLogs())
    }

    // ── Share is the act after a download ─────────────────────────────────────

    @Test fun share_is_offered_after_a_saved_download_wherever_the_app_can_share() {
        val zip = LogsDownloadState.Saved("Downloads/ciris-logs.zip", 3)
        val own = LogsDownloadState.SavedLocal("Downloads/device.txt", null, LocalCause.NO_AGENT)
        // Android (with the logs FileProvider) and iOS: canShareFiles() is true.
        assertEquals(listOf(LogsAfterDownload.SHARE), logsAfterDownload(zip, canShare = true, canReveal = false))
        assertEquals(listOf(LogsAfterDownload.SHARE), logsAfterDownload(own, canShare = true, canReveal = false))
        // Desktop: no share sheet, the folder.
        assertEquals(listOf(LogsAfterDownload.SHOW_IN_FOLDER), logsAfterDownload(zip, canShare = false, canReveal = true))
        // Nothing saved, nothing to share.
        listOf(LogsDownloadState.Idle, LogsDownloadState.Working, LogsDownloadState.NotWritten("f"), LogsDownloadState.AgentTooOld,
            LogsDownloadState.NotOwner, LogsDownloadState.Failed("why")).forEach {
            assertTrue(logsAfterDownload(it, canShare = true, canReveal = true).isEmpty(), "$it")
        }
    }

    @Test fun share_hands_over_the_devices_own_file_when_that_is_what_was_saved() = stream {
        val vm = vm(hasAgent = false)
        assertFalse(vm.shareLogs(), "nothing to share before a download")
        vm.downloadLogs(); runCurrent()
        assertTrue(vm.shareLogs())
        assertEquals(listOf("device.txt" to "text/plain"), shared)
    }

    @Test fun the_folder_is_opened_on_the_saved_path_where_there_is_one() = stream {
        val vm = vm(canShare = false, canReveal = true)
        assertFalse(vm.showInFolder())
        vm.downloadLogs(); runCurrent()
        assertTrue(vm.showInFolder())
        assertEquals(listOf("Downloads/ciris-logs.zip"), revealed)
    }

    // ── the second reader's two tries (thrown away afterwards) ──

    @Test fun rv_after_the_session_was_replaced_the_timer_asks_again() = stream {
        val ended = AnsweredError.of("API error: HTTP 401", 401, """{"detail":"Invalid session token"}""", carriedSession = true)
        val host = Host(
            node = listOf(line("2026-12-14T08:00:01Z", "INFO", "node one")),
            brain = listOf(line("2026-12-14T08:00:02Z", "INFO", "agent two")),
        ).apply { brainSaysNo = ended; nodeSaysNo = ended }
        val vm = vm(host); open(vm)
        assertEquals(RefusedText.SESSION_ENDED, vm.state.value.refused[LogOrigin.AGENT]?.textKey)
        host.brainSaysNo = null; host.nodeSaysNo = null // the app holds a new session now
        host.asked.clear()
        advanceTimeBy(6 * LogsViewModel.POLL_INTERVAL_MS + 1)
        assertEquals(
            listOf("node one", "agent two"), vm.state.value.logs.map { it.message },
            "a minute after the new session: asked ${host.asked}, still said ${vm.state.value.refused}, refresh every ${vm.state.value.refreshIntervalSeconds} s",
        )
    }

    @Test fun rv_a_device_inside_the_assistants_process_is_named_missing_with_the_stopped_assistant() = stream {
        val stopped = AnsweredError.of("API error: HTTP 423", 423, """{"detail":{"kind":"stopped_by_owner","message":"stopped"}}""", carriedSession = true)
        val vm = vm(Host(node = emptyList()).apply { brainSaysNo = stopped }); open(vm)
        assertEquals(RefusedText.STOPPED, vm.state.value.refused[LogOrigin.AGENT]?.textKey)
        assertEquals(emptyList(), vm.state.value.logs)
        assertEquals(setOf(LogOrigin.DEVICE, LogOrigin.AGENT), vm.state.value.unread, "whose lines the page says are missing")
    }
}
