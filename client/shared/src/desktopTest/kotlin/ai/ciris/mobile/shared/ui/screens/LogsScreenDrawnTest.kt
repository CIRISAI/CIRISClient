package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.LogOrigin
import ai.ciris.mobile.shared.api.RefusedText
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.viewmodels.LocalCause
import ai.ciris.mobile.shared.viewmodels.LogsDownloadState
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.use
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * **What System Logs draws** (CSD-029; the owner's ruling of 2026-12-14, CIRISClient#477).
 *
 * In 0.6.11 Download was drawn only when the source was Agent
 * (`onDownload != null && !isNodeMode`), so a person looking at the node's logs
 * had no way to send them. The real screen is composed here in every install
 * and download state and read through the tags a driver sees.
 */
class LogsScreenDrawnTest {

    private val registered = mutableMapOf<String, String?>()

    @AfterTest
    fun disarm() = TestAutomation.configure(
        onRegister = { _, _, _, _, _, _ -> },
        onUnregister = {},
        onSetScreen = {},
        onClear = {},
        isEnabled = { false },
    )

    private fun row(origin: LogOrigin, second: Int, message: String) = LogEntryData(
        id = "${origin.name}_$second", timestamp = "2026-12-14T08:00:0${second}Z", level = "INFO", service = "svc",
        message = message, origin = origin,
    )

    private val deviceOnly = LogsScreenState(logs = listOf(row(LogOrigin.DEVICE, 1, "node one")), origins = listOf(LogOrigin.DEVICE))
    private val withAgent = LogsScreenState(
        logs = listOf(row(LogOrigin.DEVICE, 1, "node one"), row(LogOrigin.AGENT, 2, "agent two")),
        origins = listOf(LogOrigin.DEVICE, LogOrigin.AGENT),
    )
    private val agentSilent = withAgent.copy(
        logs = listOf(row(LogOrigin.DEVICE, 1, "node one")), unread = setOf(LogOrigin.AGENT), silent = setOf(LogOrigin.AGENT), answered = mapOf(LogOrigin.DEVICE to 1),
    )
    private val agentStopped = agentSilent.copy(silent = emptySet(), refused = mapOf(LogOrigin.AGENT to ReadFailure.Refused(RefusedText.STOPPED, "API error: HTTP 423")))

    private fun <T> render(
        state: LogsScreenState,
        download: LogsDownloadState = LogsDownloadState.Idle,
        canShare: Boolean = false,
        canReveal: Boolean = false,
        onDownload: () -> Unit = {},
        onShare: () -> Unit = {},
        read: () -> T,
    ): T {
        registered.clear()
        TestAutomation.configure(
            onRegister = { tag, _, _, _, _, text -> registered[tag] = text },
            onUnregister = { registered.remove(it) },
            onSetScreen = {},
            onClear = { registered.clear() },
            isEnabled = { true },
        )
        return ImageComposeScene(width = 420, height = 1400) {
            LogsScreen(
                logsState = state,
                onRefresh = {},
                onFilterChange = {},
                onSearchChange = {},
                onToggleAutoScroll = {},
                onDownload = onDownload,
                downloadState = download,
                onShare = if (canShare) onShare else null,
                onShowInFolder = if (canReveal) ({}) else null,
            )
        }.use {
            it.render().close()
            it.render().close() // onGloballyPositioned lands after the first layout pass
            read()
        }
    }

    private val everyDownloadState = listOf(
        LogsDownloadState.Idle, LogsDownloadState.Working, LogsDownloadState.Saved("Downloads/ciris-logs.zip", 3),
        LogsDownloadState.SavedLocal("Downloads/device.txt", null, LocalCause.NO_AGENT),
        LogsDownloadState.SavedLocal("Downloads/device.txt", null), LogsDownloadState.NotWritten("f"),
        LogsDownloadState.AgentTooOld, LogsDownloadState.NotOwner, LogsDownloadState.Failed("why"),
    )

    @Test
    fun download_is_drawn_on_every_install_in_every_state() {
        val installs = mapOf(
            "no agent" to deviceOnly,
            "with an agent" to withAgent,
            "agent silent" to agentSilent,
            "agent stopped" to agentStopped,
            "nothing read" to LogsScreenState(error = ReadFailure.Failed("Failed to load logs: HTTP 502")),
            "loading" to LogsScreenState(isLoading = true),
            "filtered to the device" to withAgent.copy(filter = LogsFilter(origin = LogOrigin.DEVICE)),
            "filtered to the agent" to withAgent.copy(filter = LogsFilter(origin = LogOrigin.AGENT, level = "ERROR")),
        )
        for ((name, state) in installs) for (download in everyDownloadState) {
            render(state, download) {
                assertTrue(LogsTags.DOWNLOAD in registered, "Download must be drawn ($name, $download): ${registered.keys}")
            }
        }
    }

    @Test
    fun download_is_pressable_with_no_agent() {
        var asked = 0
        render(deviceOnly, onDownload = { asked++ }) {
            assertTrue(TestAutomation.triggerClick(LogsTags.DOWNLOAD), "Download must accept a /click")
        }
        assertEquals(1, asked)
    }

    @Test
    fun the_download_line_is_tagged_by_what_it_says() {
        val kinds = mapOf(
            LogsDownloadState.Working to "txt_logs_downloading",
            LogsDownloadState.Saved("Downloads/ciris-logs.zip", 3) to "txt_logs_saved",
            LogsDownloadState.SavedLocal("Downloads/device.txt", null, LocalCause.NO_AGENT) to "txt_logs_saved",
            LogsDownloadState.SavedLocal("Downloads/device.txt", null, LocalCause.AGENT_SILENT) to "txt_logs_saved_unanswered",
            LogsDownloadState.SavedLocal("Downloads/device.txt", null, LocalCause.NOT_OWNER) to "txt_logs_saved_own_only",
        )
        for ((state, tag) in kinds) render(withAgent, state) {
            assertEquals(listOf(tag), registered.keys.filter { it.startsWith("txt_logs_saved") || it == "txt_logs_downloading" }, "$state")
            assertEquals(registered["logs_download_result"], registered[tag])
        }
    }

    @Test
    fun each_read_says_its_state_and_the_count_waits_for_an_answer() {
        val both = mapOf(LogOrigin.DEVICE to 1, LogOrigin.AGENT to 1)
        render(withAgent.copy(answered = both)) {
            assertEquals("populated", registered["state_logs_device"])
            assertEquals("populated", registered["state_logs_agent"])
        }
        render(withAgent.copy(logs = emptyList(), isLoading = true)) {
            assertEquals("loading", registered["state_logs_agent"])
            assertTrue("txt_logs_count" in registered)
        }
        // No words are loaded in this test, so the number itself is asked of the rule the line draws from.
        assertEquals(null, logsCount(withAgent.copy(logs = emptyList(), isLoading = true)))
        assertEquals(0, logsCount(withAgent.copy(logs = emptyList(), answered = both)))
        assertEquals(2, logsCount(withAgent))
        render(deviceOnly.copy(answered = mapOf(LogOrigin.DEVICE to 1))) {
            assertFalse("state_logs_agent" in registered, "no assistant here, so nothing is said about one")
        }
        render(agentSilent) { assertEquals("error", registered["state_logs_agent"]) }
        render(agentStopped) { assertEquals("refused", registered["state_logs_agent"]) }
    }

    @Test
    fun there_is_no_source_selector() {
        for (state in listOf(deviceOnly, withAgent, agentSilent)) render(state) {
            val source = registered.keys.filter { it.startsWith("dropdown_logs_source") || it.startsWith("menu_logs_source") }
            assertTrue(source.isEmpty(), "the source selector is gone (CIRISClient#477): $source")
        }
    }

    @Test
    fun each_line_says_where_it_came_from() {
        render(withAgent) {
            val origins = registered.filterKeys { it.startsWith("txt_logs_row_origin_") }.values.filterNotNull().sortedDescending()
            assertEquals(listOf("device", "agent"), origins, "one label per line: $registered")
        }
    }

    @Test
    fun a_silent_agent_is_said_above_the_devices_lines() {
        render(agentSilent) {
            assertTrue(LogsTags.UNREAD_AGENT in registered, "${registered.keys}")
            assertTrue(registered.keys.any { it.startsWith("logs_row_msg_") }, "and the device's lines are still drawn")
            assertFalse(LogsTags.UNREAD_DEVICE in registered)
            assertFalse(LogsTags.MISSING_AGENT in registered || LogsTags.REFUSED_AGENT in registered, "it said nothing, so no no is said of it")
        }
    }

    /** What is said above the list about an origin without lines, top to bottom. */
    private fun saidAbout() = registered.filterKeys { it.startsWith("txt_logs_unread") || it.startsWith("txt_logs_missing") || it.endsWith("__refused") || it == "logs_error" }

    /** CIRISClient#699: whose lines are missing, then why, in the bundle's words (the key stands for them here) and never a status. */
    @Test
    fun an_origin_that_said_no_has_its_reason_and_the_others_lines_stay() {
        render(agentStopped) {
            assertEquals(mapOf<String, String?>(LogsTags.MISSING_AGENT to "mobile.logs_missing_agent", LogsTags.REFUSED_AGENT to RefusedText.STOPPED), saidAbout())
            assertTrue(registered.keys.any { it.startsWith("logs_row_msg_") }, "and the device's lines are still drawn")
        }
        // The one origin of an install: there is nobody else whose lines they could be.
        val deviceRefused = LogsScreenState(unread = setOf(LogOrigin.DEVICE), refused = mapOf(LogOrigin.DEVICE to ReadFailure.Refused(RefusedText.NOT_THE_OWNER)), refreshIntervalSeconds = 0)
        render(deviceRefused) {
            assertEquals(mapOf<String, String?>(LogsTags.REFUSED_DEVICE to RefusedText.NOT_THE_OWNER), saidAbout())
            assertFalse("logs_empty" in registered)
            assertFalse("txt_logs_auto_refresh" in registered, "nothing is asked again by itself")
        }
        // One said no and the other fell silent: each is said, and the silent one is not "only the other's lines are shown".
        val both = agentStopped.copy(logs = emptyList(), answered = emptyMap(), silent = setOf(LogOrigin.DEVICE), unread = linkedSetOf(LogOrigin.AGENT, LogOrigin.DEVICE), error = ReadFailure.Failed("API error: HTTP 502"))
        render(both) {
            assertEquals(setOf(LogsTags.MISSING_AGENT, LogsTags.REFUSED_AGENT, LogsTags.MISSING_DEVICE, "logs_error"), saidAbout().keys)
            assertEquals("mobile.state_read_failed\nmobile.state_read_failed_body", registered["logs_error"], "no status, no exception")
        }
        // Lines read before the failure are still a reading.
        render(both.copy(logs = agentStopped.logs)) { assertEquals("mobile.state_read_failed", registered["logs_error"]) }
    }

    @Test
    fun share_is_the_act_after_a_saved_download_on_a_phone() {
        var sharedTimes = 0
        // Android (the logs FileProvider) and iOS: canShareFiles() is true.
        for (saved in listOf(LogsDownloadState.Saved("Downloads/ciris-logs.zip", 3), LogsDownloadState.SavedLocal("Downloads/device.txt", null, LocalCause.NO_AGENT))) {
            render(deviceOnly, saved, canShare = true, onShare = { sharedTimes++ }) {
                assertTrue(LogsTags.SHARE in registered, "Share follows a saved download ($saved): ${registered.keys}")
                assertTrue(TestAutomation.triggerClick(LogsTags.SHARE))
                assertFalse(LogsTags.SHOW_IN_FOLDER in registered)
            }
        }
        assertEquals(2, sharedTimes)
        // Before anything is saved there is nothing to share.
        render(deviceOnly, LogsDownloadState.Idle, canShare = true) { assertFalse(LogsTags.SHARE in registered) }
        // Desktop: no share sheet; the folder.
        render(deviceOnly, LogsDownloadState.Saved("/home/me/Downloads/ciris-logs.zip", 3), canReveal = true) {
            assertTrue(LogsTags.SHOW_IN_FOLDER in registered)
            assertFalse(LogsTags.SHARE in registered)
        }
    }

    @Test
    fun the_level_the_list_is_cut_at_is_said_with_the_filter_closed() {
        render(deviceOnly) { assertEquals("INFO+", registered[LogsTags.LEVEL_SHOWN]) }
        render(deviceOnly.copy(filter = LogsFilter(level = null))) { assertEquals("ALL", registered[LogsTags.LEVEL_SHOWN]) }
    }

    @Test
    fun a_call_pauses_the_list_and_the_screen_says_so() {
        render(deviceOnly.copy(pausedForCall = true)) { assertTrue(LogsTags.PAUSED in registered) }
        render(deviceOnly) { assertFalse(LogsTags.PAUSED in registered) }
    }
}
