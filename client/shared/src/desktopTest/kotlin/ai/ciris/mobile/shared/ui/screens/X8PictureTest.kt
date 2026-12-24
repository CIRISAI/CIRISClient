package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.LogOrigin
import ai.ciris.mobile.shared.api.RefusedText
import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.models.NodeStateReadout
import ai.ciris.mobile.shared.models.TelemetryOverview
import ai.ciris.mobile.shared.models.parseNodePlanes
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.WordScene
import ai.ciris.mobile.shared.ui.theme.Ground
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import org.jetbrains.skia.EncodedImageFormat
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.fail

/** Never committed: hands the pictures of two pages over through the log. */
@OptIn(ExperimentalEncodingApi::class)
class X8PictureTest {
    @BeforeTest fun on() = FirstRunKit.arm()
    @AfterTest fun off() = FirstRunKit.disarm()

    private val whole = """{"node":{"version":"0.7.8","identity":{"started_at":"2026-12-20T08:15:30.125Z"}},"owner":{"owned":true},
        "mesh":{"started":true,"links":3,"attributed_peers":2},"rooms":{"count":5},
        "disk":{"level":"low","free_bytes":40867368960,"left_bytes":3400000000,"cap_bytes":5000000000,"footprint_bytes":6420430,
        "footprint":{"database":4349952,"wal":564472,"logs":169646,"other":1336360}},
        "lifecycle":{"phase":"foreground","loops_in_pass":0,"load_pressure":"normal","cpu_level":"warning"}}"""
    private val broken = """{"node":{"version":"0.7.8","identity":{"started_at":"2026-12-20T08:15:30.125Z"}},"owner":{"owned":false},
        "mesh":{"started":false},"rooms":{"count":0,"why":"no owner: rooms are a person's"},
        "disk":{"unreadable":"the free disk space could not be read"},"lifecycle":{"phase":"background","loops_in_pass":2,"load_pressure":"critical"}}"""
    private val data = SystemScreenData(
        health = "ok", agentAttached = true, healthLoading = false, agentLoading = false, channelsLoading = false,
        overview = TelemetryOverview(uptimeSeconds = 11520.0, cognitiveState = "WORK", cpuPercent = 12.4, memoryMb = 300.0),
        cognitiveState = "WORK",
    )
    private fun row(origin: LogOrigin, n: Int, text: String) = LogEntryData("r$n", "2026-12-24T07:40:0${n}Z", "INFO", "svc", text, origin = origin)

    private fun shot(name: String, language: String, ground: Ground, width: Int, height: Int, font: Float = 1f, content: @Composable () -> Unit) {
        val words = WordScene.wordsIn(language)
        val way = if (language in setOf("ar", "fa", "ur")) LayoutDirection.Rtl else LayoutDirection.Ltr
        FirstRunKit.Scene(width, height, 1.25f, fontScale = font, content = {
            FirstRunKit.Themed(ground) { CompositionLocalProvider(LocalLocalization provides words, LocalLayoutDirection provides way, content = content) }
        }).use { scene ->
            val bytes = scene.frames(40).encodeToData(EncodedImageFormat.PNG)!!.use { it.bytes }
            Base64.encode(bytes).chunked(6000).forEachIndexed { n, part -> println("PIC|$name|$n|$part") }
        }
    }

    @Composable private fun System(raw: String) =
        SystemScreen(data, isLoading = false, onOpenRuntime = {}, onRefresh = {}, onNavigateBack = {}, nodeState = NodeStateReadout.Planes(parseNodePlanes(raw)!!), noAssistant = false)

    @Composable private fun Logs(state: LogsScreenState) =
        LogsScreen(state, onRefresh = {}, onFilterChange = {}, onSearchChange = {}, onToggleAutoScroll = {}, onDownload = {})

    @Test fun pictures() {
        shot("sys-en", "en", Ground.PAPER, 390, 1500) { System(whole) }
        shot("sys-en-broken", "en", Ground.entries.last(), 390, 1100) { System(broken) }
        shot("sys-de-large", "de", Ground.PAPER, 360, 1900, 1.3f) { System(whole) }
        shot("sys-ru", "ru", Ground.PAPER, 390, 1500) { System(whole) }
        shot("sys-ar-broken", "ar", Ground.PAPER, 390, 1100) { System(broken) }
        val stopped = LogsScreenState(
            logs = listOf(row(LogOrigin.DEVICE, 1, "the first line of this device"), row(LogOrigin.DEVICE, 2, "and the second")),
            origins = listOf(LogOrigin.DEVICE, LogOrigin.AGENT), unread = setOf(LogOrigin.AGENT), answered = mapOf(LogOrigin.DEVICE to 2),
            refused = mapOf(LogOrigin.AGENT to ReadFailure.Refused(RefusedText.STOPPED)), refreshIntervalSeconds = 10,
        )
        val both = stopped.copy(logs = emptyList(), answered = emptyMap(), silent = setOf(LogOrigin.DEVICE), unread = linkedSetOf(LogOrigin.AGENT, LogOrigin.DEVICE), error = ReadFailure.Failed("API error: HTTP 502"))
        shot("logs-en-stopped", "en", Ground.PAPER, 390, 700) { Logs(stopped) }
        shot("logs-de-both", "de", Ground.INSTRUMENT, 390, 800) { Logs(both) }
        fail("the pictures are in the log")
    }
}
