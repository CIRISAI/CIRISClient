package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.Screen
import ai.ciris.mobile.shared.ThemePickerDialog
import ai.ciris.mobile.shared.api.*
import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.federation.LocalPeerState
import ai.ciris.mobile.shared.models.federation.PeerTrustState
import ai.ciris.mobile.shared.platform.EnvFileUpdater
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.components.ExpandableCardHeader
import ai.ciris.mobile.shared.ui.icons.CIRISMaterialIcons
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.WordScene
import ai.ciris.mobile.shared.ui.screens.federation.TrustGraphPage
import ai.ciris.mobile.shared.ui.shell.DestinationsShell
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar
import ai.ciris.mobile.shared.ui.theme.*
import ai.ciris.mobile.shared.viewmodels.*
import ai.ciris.mobile.shared.viewmodels.federation.PeerWithReachability
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Instant
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.prefs.AbstractPreferences
import kotlin.test.Test
import kotlin.test.fail

/** SCRATCH, never committed: pictures for a person to look at, told as lines of text because the machine keeps its files. */
@OptIn(ExperimentalCoroutinesApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
class ScratchPicturesTest {
    private val mb = mutableMapOf<String, LocalizationManager>()
    private fun words(l: String) = if (l == "en") FirstRunKit.english else mb.getOrPut(l) { WordScene.wordsIn(l) }

    private fun picture(name: String, width: Int = 360, height: Int = 780, size: Float = 1f, ground: Ground = Ground.PAPER, palette: ColorTheme = ColorTheme.DEFAULT, language: String = "en", density: Float = 1.5f, press: List<String> = emptyList(), frames: Int = 30, content: @Composable () -> Unit) {
        try {
            FirstRunKit.arm()
            FirstRunKit.Scene(width, height, density, size) {
                CompositionLocalProvider(LocalLocalization provides words(language)) {
                    CirisTheme(ground = ground, accent = palette) { Box(Modifier.fillMaxSize().background(CirisTheme.tokens.ground)) { content() } }
                }
            }.use { scene ->
                scene.frames(frames)
                for (tag in press) { if (!TestAutomation.triggerClick(tag)) println("PIC-NO|$name|$tag"); scene.frames(frames) }
                val told = Base64.getEncoder().encodeToString(scene.frames(1).encodeToData(EncodedImageFormat.JPEG, 72)!!.bytes)
                val parts = told.chunked(30_000)
                parts.forEachIndexed { at, part -> println("PIC|$name|${at + 1}/${parts.size}|$part") }
            }
        } catch (e: Throwable) { println("PIC-FAIL|$name|${e::class.simpleName}: ${e.message?.take(300)}") }
        FirstRunKit.disarm()
    }

    private val statuses = listOf("pending", "blocked", "deferred", "cancelled", "failed")
    private val tickets = TicketsScreenState(
        list = Reading.Answered(statuses.map { TicketData("T-2026-$it", "DSAR_ACCESS", "dsar", it, if (it == "blocked") 9 else 5, "ann@example.com", null, "2026-12-01T08:00:00Z", null, "2026-12-01T08:00:00Z", null, null, false) }),
        counts = Reading.Answered(TicketStatsData(total = 6, pending = 1, inProgress = 2, completed = 3, failed = 0, urgent = 4)),
        processes = Reading.Answered(listOf("DSAR_ACCESS", "DSAR_DELETE").map { TicketProcess(it, SOPMetadataData(it, "dsar", listOf("email"), 30, 8, "What is held about a person", 12)) }),
    )
    @Composable private fun Tickets() = TicketsScreen(tickets, {}, {}, {})

    private val tasks = SchedulerScreenState(
        agent = Reading.Answered("SOLITUDE"),
        counts = Reading.Answered(SchedulerStatsData(tasksCompletedTotal = 4, tasksPending = 7, recurringTasks = 1, tasksDeadLettered = 3)),
        list = Reading.Answered(listOf("PENDING", "ACTIVE", "FAILED", "CANCELLED").map { ScheduledTaskData(it, "Water the plants on the balcony", "Keep them alive", it, null, "0 9 * * *", createdAt = "2026-12-24T09:00:00Z", isRecurring = true, deferralCount = 2) }),
    )
    @Composable private fun Scheduler() = SchedulerScreen(tasks, {}, {}, {}, { _, _, _, _, _ -> }, {})

    private val tools = listOf("secrets", "memory", "communication", "system", "general", "weather").map { ToolInfoData("t_$it", "Reads a file", "FileService", it, 2.0, null, emptyList()) }
    @Composable private fun Tools() = ToolsScreen(ToolsScreenState(list = Reading.Answered(ToolsResult(tools, listOf("FileService"), 1, tools.size))), tools, listOf("files"), listOf("FileService"), {}, {}, {}, {})

    private fun requestsSchedulerTools() {
        for ((name, page) in listOf<Pair<String, @Composable () -> Unit>>("tickets" to { Tickets() }, "scheduler" to { Scheduler() }, "tools" to { Tools() })) {
            for (ground in Ground.entries) picture("$name-en-1.0-$ground", ground = ground, content = page)
            picture("$name-ta-1.0", language = "ta", content = page)
            picture("$name-de-1.6", size = 1.6f, language = "de", content = page)
            picture("$name-ru-2.0", size = 2f, language = "ru", content = page)
        }
        picture("tools-open-gold", palette = ColorTheme.GOLD, press = listOf("btn_tools_expand.t_memory")) { Tools() }
        picture("tickets-open", press = listOf("btn_tickets_expand.T-2026-blocked", "row_tickets_ticket.T-2026-blocked")) { Tickets() }
    }

    @Composable private fun Bar(title: String, count: String) = ScreenTopBar(
        title = { Column { Text(localizedString(title)); Text(count, style = MaterialTheme.typography.labelSmall) } },
        navigationIcon = { IconButton({}) { Icon(CIRISIcons.arrowBack, null) } },
        actions = { IconButton({}) { Icon(CIRISIcons.refresh, null) }; IconButton({}) { Icon(CIRISIcons.add, null) } },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primary, titleContentColor = MaterialTheme.colorScheme.onPrimary, actionIconContentColor = MaterialTheme.colorScheme.onPrimary, navigationIconContentColor = MaterialTheme.colorScheme.onPrimary),
    )

    private fun topBars() {
        for (language in listOf("en", "de", "ru", "ta", "ar")) for (size in listOf(1f, 1.6f, 2f)) picture("bar-$language-$size", height = 420, size = size, language = language, density = 1f) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Bar("mobile.nav_tools", "12 · 3"); Bar("network.trust_graph.title", localizedString("network.trust_graph.summary", mapOf("count" to "12", "canonical" to "3"))); Bar("mobile.screen_task_scheduler", "12 · 3")
            }
        }
        for ((language, size) in listOf("de" to 1f, "de" to 2f, "ru" to 1.6f)) picture("shell-$language-$size", size = size, language = language) {
            DestinationsShell(screen = Screen.Settings, hasAgent = true, hostsComposer = false, onBack = {}, onDestination = {}, onStop = {}, onOpen = {}, openedName = localizedString("network.trust_graph.title")) { Tickets() }
        }
    }

    // ── The settings ──
    private val home = File(System.getProperty("java.io.tmpdir"), "ciris-pics-${UUID.randomUUID()}")
    private val held = ConcurrentHashMap<String, String>()
    private inner class Store(parent: Store?, name: String) : AbstractPreferences(parent, name) {
        override fun putSpi(key: String, value: String) { check(false) { "the keyring is locked" } }
        override fun getSpi(key: String): String? = held[key]
        override fun removeSpi(key: String) { held -= key }
        override fun removeNodeSpi() = Unit
        override fun keysSpi(): Array<String> = held.keys.toTypedArray()
        override fun childrenNamesSpi(): Array<String> = emptyArray()
        override fun childSpi(name: String): AbstractPreferences = Store(this, name)
        override fun syncSpi() = Unit
        override fun flushSpi() = Unit
    }

    private fun settings() {
        Dispatchers.setMain(Dispatchers.Unconfined); home.mkdirs()
        val storage = SecureStorage(home, home) { Store(null, "") }
        val api = CIRISApiClient("http://127.0.0.1:9", "tok")
        val vm = SettingsViewModel(storage, api, EnvFileUpdater(home))
        for ((language, size) in listOf("en" to 1f, "de" to 1.3f, "ta" to 1f, "ru" to 2f)) picture("settings-$language-$size", height = 2600, size = size, language = language, density = 1f, press = listOf("chip_color_forest", "chip_brightness_dark", "switch_live_background")) {
            SettingsScreen(vm, api, storage, onNavigateBack = {}, onLogout = {}, onResetSetup = {}, hasAgent = false)
        }
        for ((language, size) in listOf("en" to 1f, "de" to 1f, "ru" to 1.6f)) picture("theme-$language-$size", size = size, language = language) {
            ThemePickerDialog(ColorTheme.GRIM, BrightnessPreference.DARK, {}, {}, {})
        }
        stopViewModels(listOf(vm)); Dispatchers.resetMain()
    }

    // ── The trust graph ──
    private fun peer(keyId: String, canonical: Boolean, alias: String? = null) = PeerWithReachability(
        LocalPeerState(keyId, "AA==", canonical = canonical, trust = PeerTrustState.TRUSTED, firstSeen = Instant.fromEpochSeconds(0), aliasOverride = alias), reachability = null)
    private fun graph() {
        val own = (1..6).map { "ciris-node-8$it-QmYwAPJzv5CZsnA625s3Xf2nemtYgPpHdWEz79ojWnPbdG" }
        for ((count, size) in listOf(3 to 1f, 3 to 1.6f, 6 to 1.6f, 3 to 2f, 1 to 2f)) picture("graph-$count-$size", size = size, height = 740) {
            TrustGraphPage(Reading.Answered(own.take(count).map { peer(it, true) } + listOf("anna", "berta", "carl").map { peer("$it-key-0123456789abcdef", false, it) }), Reading.Answered("ciris-device-3f9a1b2c4d5e6f"), selectedPeerId = null, onRefresh = {}, onPeerTap = {})
        }
    }

    // ── Rows that show an icon they didn't show ──
    private fun rows() {
        val report = """{"entities":[{"entity_id":"light.hall","friendly_name":"Hall","state":"on","domain":"light"},{"entity_id":"climate.hall","friendly_name":"Heating","state":"21","domain":"climate"},{"entity_id":"water_heater.tank","friendly_name":"Tank","state":"on","domain":"water_heater"}]}"""
        val state = EnvironmentInfoScreenState(agentAttached = true, enrichment = ContextEnrichmentResponse(mapOf("home_assistant:ha_list_entities" to report, "weather:current" to """{"count":1}"""), EnrichmentCacheStatsData(3, 2, 1, 66.7, true)))
        for ((size, language) in listOf(1f to "en", 2f to "de")) picture("environment-$size", height = 1100, size = size, language = language, press = listOf("enrichment_home_assistant:ha_list_entities")) {
            EnvironmentInfoScreen(state = state, onRefresh = {}, onNavigateBack = {}, onCategorySelected = {}, onAddItem = {}, onCreateItem = { _, _, _, _, _ -> }, onDeleteItem = {}, onDismissAddDialog = {}, onRemoveAsked = {})
        }
        for (size in listOf(1f, 2f)) picture("studio-de-$size", size = size, language = "de", height = 500, density = 1f) {
            Column { for (n in listOf("card_identity", "card_tools", "req_env", "req_bins", "card_instruct")) ExpandableCardHeader({ Icon(CIRISIcons.build, null) }, localizedString("mobile.skill_$n"), 3, false, {}) }
        }
        val adapters = listOf("api_1", "home_3").map { AdapterItem(it, "Name of $it", "API", "running", isHealthy = true) }
        for (size in listOf(1f, 2f)) picture("adapters-de-$size", size = size, language = "de") {
            AdaptersScreen(adapters = adapters, isLoading = false, expandedAdapterIds = emptySet(), adapterDetails = emptyMap(), onReloadAdapter = {}, onRemoveAdapter = {}, onToggleExpanded = {}, onEditConfig = {}, onAddAdapter = {}, onRefresh = {})
        }
    }

    private fun icons() {
        val all = Class.forName("ai.ciris.mobile.shared.ui.icons.CIRISMaterialIconsKt").declaredMethods.filter { it.returnType == ImageVector::class.java && it.parameterCount == 1 }
            .associate { it.name.removePrefix("get") to it.invoke(null, CIRISMaterialIcons.Filled) as ImageVector }.toSortedMap()
        for (ground in Ground.entries) picture("icons-$ground", width = 1200, height = 900, ground = ground, density = 1f, frames = 2) {
            FlowRow(maxItemsInEachRow = 12) {
                for ((name, vector) in all) Column(Modifier.width(100.dp).height(72.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(vector, null, Modifier.size(40.dp), tint = CirisTheme.tokens.ink); Text(name, fontSize = 10.sp, maxLines = 1, color = CirisTheme.tokens.ink)
                }
            }
        }
    }

    @Test fun first() { requestsSchedulerTools(); topBars(); settings(); graph(); rows(); icons(); fail("the pictures are in what this test printed") }
}
