package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.LogOrigin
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
    private val agentSilent = withAgent.copy(logs = listOf(row(LogOrigin.DEVICE, 1, "node one")), unread = setOf(LogOrigin.AGENT))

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
                onNavigateBack = {},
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
            "nothing read" to LogsScreenState(error = "Failed to load logs: HTTP 502"),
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
            assertTrue(LogsTags.unread(LogOrigin.AGENT) in registered, "${registered.keys}")
            assertTrue(registered.keys.any { it.startsWith("logs_row_msg_") }, "and the device's lines are still drawn")
            assertFalse(LogsTags.unread(LogOrigin.DEVICE) in registered)
        }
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
