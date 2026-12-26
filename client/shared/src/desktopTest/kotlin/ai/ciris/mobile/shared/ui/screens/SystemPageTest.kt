package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.RefusedText
import ai.ciris.mobile.shared.models.DiskFacts
import ai.ciris.mobile.shared.models.LifecycleFacts
import ai.ciris.mobile.shared.models.MeshFacts
import ai.ciris.mobile.shared.models.NodeFacts
import ai.ciris.mobile.shared.models.NodePlane
import ai.ciris.mobile.shared.models.NodePlanes
import ai.ciris.mobile.shared.models.NodeStateReadout
import ai.ciris.mobile.shared.models.OwnerFacts
import ai.ciris.mobile.shared.models.RoomsFacts
import ai.ciris.mobile.shared.models.TelemetryOverview
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.SystemViewModel
import ai.ciris.mobile.shared.viewmodels.awaitThat
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.util.concurrent.CountDownLatch
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **System: what was read, and nothing that was not** (CSD-025). A verdict comes from the health read alone, a figure
 * the AI assistant did not send is a dash and no 0, a refusal says why in the person's language, and no answer of a
 * last visit or a last round stands as this one's (CIRISClient#704, #707, #709, #711).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SystemPageTest {

    private val made = mutableListOf<ViewModel>()
    private val on get() = FirstRunKit.registered
    private fun text(tag: String): String? = on[tag]?.text

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        FirstRunKit.arm()
    }

    @AfterTest
    fun tearDown() {
        FirstRunKit.disarm()
        stopViewModels(made)
        Dispatchers.resetMain()
    }

    // ── The reads, on a real socket ─────────────────────────────────────────

    private val well = "/v1/system/health" to (200 to """{"data":{"status":"ok","cognitive_state":"work"}}""")
    private val overview = "/v1/telemetry/overview" to (200 to """{"data":{"uptime_seconds":11520.0,"cognitive_state":"WORK","healthy_services":21,"degraded_services":0,"cpu_percent":12.4,"memory_mb":300.0}}""")
    private val channels = "/v1/agent/channels" to (200 to """{"data":{"channels":[{"channel_id":"discord:general","channel_type":"discord","display_name":"general","is_active":true,"message_count":3},{"channel_id":"api_1","channel_type":"api"}],"total_count":2}}""")
    private val state = "/v1/node/state" to (200 to """{"data":{"band":"green"}}""")

    private fun reading(device: PageDevice, agent: Boolean = true, session: String? = null, block: suspend (SystemViewModel) -> Unit) = device.use {
        val client = CIRISApiClient(device.url).also { c -> session?.let { c.setAccessToken(it, from = device.url) } }
        val vm = SystemViewModel(client).also { made += it }
        vm.setAgentAttached(agent)
        runBlocking { block(vm) }
    }

    // csd-case: CSD-025 node_state=ok
    // csd-case: CSD-025 health=ok
    // csd-case: CSD-025 telemetry=ok
    // csd-case: CSD-025 telemetry.answer=read
    // csd-case: CSD-025 channels=ok
    // csd-case: CSD-025 channels.answer=listed
    @Test
    fun a_second_visit_starts_with_nothing_read() {
        val device = PageDevice(well, overview, channels, state)
        reading(device) { vm ->
            vm.startPolling()
            awaitThat("the first visit's answers") { !vm.systemData.value.channelsLoading && vm.nodeState.value is NodeStateReadout.Present && !vm.isLoading.value }
            assertEquals("ok", vm.systemData.value.health)
            vm.stopPolling()
            device.hold = CountDownLatch(1)
            vm.startPolling()
            val again = vm.systemData.value
            assertEquals(listOf("loading", "loading", "loading"), listOf(again.healthState, again.agentState, again.channelsState))
            assertNull(again.health, "the last visit's verdict is no answer to this one")
            assertNull(again.overview)
            assertEquals(emptyList(), again.channels)
            assertIs<NodeStateReadout.Loading>(vm.nodeState.value)
            assertTrue(vm.isLoading.value)
        }
    }

    @Test
    fun a_press_of_refresh_puts_every_block_back_to_loading_until_its_answer() {
        val device = PageDevice(well, overview, channels, state)
        reading(device) { vm ->
            vm.refresh()
            awaitThat("the answers") { !vm.isLoading.value && vm.nodeState.value is NodeStateReadout.Present }
            device.hold = CountDownLatch(1)
            vm.refresh()
            assertNull(vm.systemData.value.overview)
            assertEquals("loading", vm.systemData.value.healthState)
            assertIs<NodeStateReadout.Loading>(vm.nodeState.value)
            device.hold!!.countDown()
            awaitThat("the answers again") { !vm.isLoading.value && vm.nodeState.value is NodeStateReadout.Present }
            assertEquals("ok", vm.systemData.value.health)
        }
    }

    /** One read of the overview for a round, and a figure it does not carry stays unsaid. */
    @Test
    fun the_overview_is_asked_once_and_what_it_did_not_send_is_no_zero() {
        val device = PageDevice(well, overview, channels, state)
        reading(device) { vm ->
            vm.loadSystemData()
            awaitThat("the round") { !vm.systemData.value.channelsLoading }
            assertEquals(1, device.askedFor("/v1/telemetry/overview"))
            val read = assertNotNull(vm.systemData.value.overview)
            assertEquals(12.4, read.cpuPercent)
            assertNull(read.diskUsedMb)
            assertNull(read.costLastHourCents)
            assertNull(read.tokens24h)
            val quiet = vm.systemData.value.channels.single { it.channelId == "api_1" }
            assertNull(quiet.isActive, "nobody said that this channel is active")
            assertNull(quiet.messageCount)
            assertEquals("api_1", quiet.displayName)
        }
    }

    /** The node's health failed; the AI assistant's service counts are no verdict on the node. */
    // csd-case: CSD-025 health=failed
    @Test
    fun without_the_health_read_there_is_no_verdict() {
        reading(PageDevice("/v1/system/health" to (500 to "{}"), overview, channels, state)) { vm ->
            vm.loadSystemData()
            awaitThat("the round") { !vm.systemData.value.channelsLoading }
            assertNull(vm.systemData.value.health, "a health word was made from service counts")
            assertEquals("error", vm.systemData.value.healthState)
            assertEquals("WORK", vm.systemData.value.cognitiveState, "the state is still the overview's to say")
        }
    }

    // csd-case: CSD-025 telemetry=failed
    // csd-case: CSD-025 telemetry.answer=refused
    // csd-case: CSD-025 telemetry.answer=declined
    // csd-case: CSD-025 telemetry.answer=limited
    // csd-case: CSD-025 telemetry.answer=not_here
    // csd-case: CSD-025 channels=failed
    // csd-case: CSD-025 channels.answer=refused
    // csd-case: CSD-025 channels.answer=declined
    // csd-case: CSD-025 channels.answer=limited
    // csd-case: CSD-025 channels.answer=not_here
    @Test
    fun each_half_says_how_its_own_read_ended() {
        val device = PageDevice(well, state)
        reading(device) { vm ->
            listOf(
                Triple(503, "{}", "error"),
                Triple(423, """{"detail":{"kind":"stopped_by_owner"}}""", "refused"),
                Triple(401, """{"detail":"Invalid token"}""", "refused"),
                Triple(429, """{"detail":"Rate limit exceeded"}""", "refused"),
                Triple(404, """{"detail":"Not Found"}""", "not_on_this_node"),
            ).forEach { (status, body, word) ->
                device.routes["/v1/telemetry/overview"] = status to body
                device.routes["/v1/agent/channels"] = status to body
                vm.refresh()
                awaitThat("both reads after $status") { !vm.isLoading.value }
                val data = vm.systemData.value
                assertEquals(listOf(word, word), listOf(data.agentState, data.channelsState), "$status")
                assertNull(data.overview, "$status draws no figure")
            }
        }
    }

    /** The node's no: what this device sent decides the sentence. Anything else that is not the reading is a failed read. */
    // csd-case: CSD-025 node_state=failed
    @Test
    fun the_nodes_no_is_told_by_what_was_sent_and_an_answer_is_not_a_silence() {
        val device = PageDevice(well, "/v1/node/state" to (401 to """{"detail":"missing bearer"}"""))
        fun read(session: String?, answer: Pair<Int, String>): NodeStateReadout = runBlocking {
            device.routes["/v1/node/state"] = answer
            CIRISApiClient(device.url).also { c -> session?.let { c.setAccessToken(it, from = device.url) } }.getNodeOperatorState()
        }
        device.use {
            val no = 401 to """{"detail":"missing bearer"}"""
            assertEquals(NodeStateReadout.Refused(RefusedText.NOT_SIGNED_IN), read(null, no))
            assertEquals(NodeStateReadout.Refused(RefusedText.SESSION_ENDED), read("a-session", no))
            assertEquals(NodeStateReadout.Refused(RefusedText.NOT_THE_OWNER), read("a-session", 403 to """{"detail":"owner only"}"""))
            assertIs<NodeStateReadout.Failed>(read("a-session", 503 to "{}"), "it answered: 'not reached' would be untrue")
            assertIs<NodeStateReadout.Failed>(read("a-session", 404 to "{}"), "every node serves the route: a 404 is no older build")
        }
        assertIs<NodeStateReadout.Unreachable>(runBlocking { CIRISApiClient(device.url).getNodeOperatorState() })
    }

    /** The device answers in six blocks since 0.6. Read as 0.5's answer they were a band, "UNKNOWN", that no device had sent. */
    // csd-case: CSD-025 node_state=ok
    @Test
    fun an_answer_in_blocks_is_read_as_blocks_and_never_as_an_empty_older_one() {
        val blocks = """{"node":{"key_id":"dev-key","version":"0.7.8","identity":{"started_at":"2026-12-20T08:15:30.125Z"}},"owner":{"owned":false},
            "rooms":{"count":0,"why":"no owner: rooms are a person's"},"disk":{"unreadable":"the free disk space could not be read"}}"""
        val band = """{"data":{"band":"green"}}"""
        val device = PageDevice(well)
        var edition = NodeEdition.UNKNOWN
        device.use {
            val vm = SystemViewModel(CIRISApiClient(device.url), edition = { edition }).also { made += it }
            fun answerTo(body: String): NodeStateReadout {
                device.routes["/v1/node/state"] = 200 to body
                runBlocking { vm.loadNodeState().join() }
                return vm.nodeState.value
            }
            val planes = assertIs<NodeStateReadout.Planes>(answerTo(blocks)).planes
            assertEquals(NodePlane.Read(NodeFacts("0.7.8", "2026-12-20T08:15:30.125Z")), planes.node)
            assertEquals(NodePlane.Read(RoomsFacts(null)), planes.rooms)
            assertEquals(NodePlane.Unread("the free disk space could not be read"), planes.disk)
            assertNull(planes.mesh, "it was not sent")
            edition = NodeEdition.EDITION_2
            assertIs<NodeStateReadout.Planes>(answerTo(blocks))
            assertIs<NodeStateReadout.Malformed>(answerTo(band), "nothing of an edition-2 device is drawn as an older one's")
            edition = NodeEdition.EDITION_1
            assertIs<NodeStateReadout.Present>(answerTo(band))
            assertIs<NodeStateReadout.Malformed>(answerTo("""{"data":{"status":"ok"}}"""), "neither a band nor a block is no reading")
        }
    }

    // ── The page, drawn ─────────────────────────────────────────────────────

    private fun drawn(content: @Composable () -> Unit, until: String? = null, look: () -> Unit) {
        on.clear()
        FirstRunKit.Scene(500, 3000, 1f, content = content).use { scene ->
            scene.frames(40)
            if (until != null) scene.framesUntil { until in on }
            look()
        }
    }

    @Composable
    private fun Page(data: SystemScreenData, loading: Boolean = false, node: NodeStateReadout = NodeStateReadout.Loading, none: Boolean = false) =
        SystemScreen(data, isLoading = loading, onOpenRuntime = {}, onRefresh = {}, onNavigateBack = {}, nodeState = node, noAssistant = none)

    private val read = SystemScreenData(
        health = "ok", agentAttached = true, healthLoading = false, agentLoading = false, channelsLoading = false,
        overview = TelemetryOverview(uptimeSeconds = 11520.0, cognitiveState = "WORK", cpuPercent = 12.4, memoryMb = 300.0,
            costLastHourCents = 1.8, carbonLastHourGrams = 4.1, energyLastHourKwh = 0.012, tokens24h = 9000.0),
        cognitiveState = "WORK",
        channels = listOf(SystemChannelInfo("discord:general", "general", "discord", isActive = true, messageCount = 3)),
    )

    @Test
    fun what_was_sent_is_drawn_in_the_persons_words_and_the_rest_is_a_dash() = drawn({
        FirstRunKit.Themed { Page(read) }
    }) {
        assertEquals("Healthy", text("chip_system_verdict"), "ok is what a well node says")
        assertEquals("3h 12m", text("stat_system_uptime"))
        assertEquals("12%", text("stat_system_cpu"))
        assertEquals("300 MB", text("stat_system_memory"))
        assertEquals("—", text("stat_system_disk"), "nobody sent a disk figure")
        assertEquals("$\u00a00.02", text("stat_system_cost"))
        assertEquals("0.004 kg", text("stat_system_carbon"))
        assertEquals("0.0120 kWh", text("stat_system_energy"))
        assertEquals("9000", text("stat_system_tokens_24h"))
        assertEquals("—", text("stat_system_tokens_hour"))
        assertTrue("row_system_channel.discord:general" in on)
    }

    /** Without a bundle every sentence is its key: English has "WORK" for the wire's WORK, so only the key tells them apart. */
    @Test
    fun the_state_is_the_bundles_word_and_not_the_wires() = drawn({ Page(read) }) {
        assertEquals("mobile.interact_state_work", text("chip_system_cognitive_state"))
    }

    /** The same for the figures: "3h 12m" and "12%" written by this screen would look right in English, and stay English in every language. */
    @Test
    fun the_time_it_has_run_and_every_unit_are_the_bundles() = drawn({ Page(read) }) {
        assertEquals("mobile.services_healthy", text("chip_system_verdict"))
        assertEquals("mobile.unit_hours_minutes", text("stat_system_uptime"))
        assertEquals(
            listOf("mobile.unit_percent", "mobile.setup_privacy_unit_mb", "mobile.unit_kg", "mobile.unit_kwh", "mobile.unit_dollars"),
            listOf("cpu", "memory", "carbon", "energy", "cost").map { text("stat_system_$it") },
        )
    }

    /** Where the words of a row were long, or large, its last figure got what the others had left: no room at all for what the AI assistant cost. */
    @Test
    fun a_figure_has_the_same_room_on_a_narrow_phone_with_large_text_as_on_a_wide_screen() {
        val figures = listOf("uptime", "carbon", "energy", "cost", "tokens_24h", "tokens_hour").map { "stat_system_$it" }
        fun boxes(width: Int): List<FirstRunKit.Box> {
            on.clear()
            return FirstRunKit.Scene(width, 3000, 1f, fontScale = 1.3f, content = { FirstRunKit.Themed { Page(read) } }).use { scene ->
                scene.frames(40)
                figures.map(on::getValue)
            }
        }
        val narrow = boxes(320)
        assertEquals(boxes(900).map { it.w }, narrow.map { it.w })
        assertTrue(narrow.all { it.x >= 0 && it.x + it.w <= 320 }, "$narrow")
    }

    @Test
    fun a_small_figure_is_rounded_and_not_cut_off_or_written_with_an_exponent() {
        assertEquals(listOf("0.02", "0.0002", "0.001", "12.0", "-0.4"),
            listOf(decimalWord(0.018, 2), decimalWord(0.0002, 4), decimalWord(0.0009, 3), decimalWord(11.96, 1), decimalWord(-0.36, 1)))
    }

    @Test
    fun a_health_read_that_failed_or_is_out_draws_no_verdict() {
        drawn({ Page(read.copy(health = null, healthFailure = ReadFailure.Failed("HTTP 500"))) }) {
            assertTrue("state_system_health__error" in on, "${on.keys}")
            assertFalse("chip_system_verdict" in on)
            assertFalse("HTTP 500" in text("state_system_health__error").orEmpty(), "a status is not for a person")
            assertEquals("error", text("state_system_health"))
        }
        drawn({ Page(SystemScreenData(agentAttached = true), loading = true) }, until = "btn_system_refresh__reason") {
            assertTrue("state_system_health__loading" in on)
            assertTrue("state_system_agent__loading" in on)
            assertFalse("chip_system_verdict" in on)
            assertEquals("—", text("stat_system_uptime"))
            assertEquals("mobile.state_loading", text("btn_system_refresh__reason"), "a button that is off says why")
        }
    }

    @Test
    fun there_is_no_ai_assistant_here_only_once_the_device_said_so() {
        drawn({ Page(SystemScreenData()) }) { assertFalse("system_agent_half_absent" in on, "a mode nobody knows yet is not none") }
        drawn({ Page(SystemScreenData(), none = true) }) { assertTrue("system_agent_half_absent" in on, "${on.keys}") }
    }

    @Test
    fun an_ai_assistant_that_lists_no_channels_is_not_called_missing() = drawn({
        Page(read.copy(channels = emptyList(), channelsFailure = ReadFailure.NotOnThisNode()))
    }) {
        assertEquals("mobile.system_channels_not_listed", text("system_channels_not_on_this_node"))
        assertEquals("not_on_this_node", text("state_system_channels"))
    }

    @Test
    fun a_reading_of_the_node_that_was_not_had_is_one_state_with_its_own_words() {
        fun page(node: NodeStateReadout, look: () -> Unit) = drawn({ Page(read, node = node) }, look = look)
        page(NodeStateReadout.Refused(RefusedText.SESSION_ENDED)) {
            assertEquals("operator_ui.refused_title\n${RefusedText.SESSION_ENDED}", text("node_state_refused"))
            assertEquals("refused", text("state_system_node_state"))
        }
        page(NodeStateReadout.Unreachable("ConnectException: refused")) {
            assertEquals("operator_ui.unreachable_title\noperator_ui.unreachable_body", text("state_system_node_state__error"))
        }
        page(NodeStateReadout.Failed("HTTP 503: {}")) {
            assertEquals("mobile.state_read_failed\nmobile.state_read_failed_body", text("state_system_node_state__error"))
        }
        page(NodeStateReadout.Malformed("bad json")) {
            assertEquals("operator_ui.malformed_title\noperator_ui.malformed_body", text("state_system_node_state__error"))
            assertEquals("error", text("state_system_node_state"))
        }
    }

    // ── What an edition-2 device says of itself ─────────────────────────────

    private val planes = NodePlanes(
        node = NodePlane.Read(NodeFacts("0.7.8", "2026-12-20T08:15:30.125Z")),
        owner = NodePlane.Read(OwnerFacts(owned = true)),
        mesh = NodePlane.Read(MeshFacts(running = true, connections = 3, identified = 2)),
        rooms = NodePlane.Read(RoomsFacts(5)),
        disk = NodePlane.Read(DiskFacts(level = "low", free = 40_867_368_960, left = 3_400_000_000, limit = 5_000_000_000,
            used = 6_420_430, database = 4_349_952, journal = 564_472, logs = 0, other = 1_336_360)),
        lifecycle = NodePlane.Read(LifecycleFacts(phase = "background", jobs = 0, load = "normal", cpu = "critical")),
    )
    private fun facts(block: String): String? = text("txt_system_plane_facts.$block")

    @Test
    fun each_block_the_device_sent_is_a_card_with_its_facts_in_the_persons_words() = drawn({
        FirstRunKit.Themed { Page(read, node = NodeStateReadout.Planes(planes)) }
    }) {
        assertEquals(
            listOf("This device", "Owner", "Network", "Rooms", "Storage", "Activity"),
            listOf("node", "owner", "mesh", "rooms", "disk", "lifecycle").map { text("card_system_plane.$it") },
        )
        assertEquals("Version: 0.7.8\nRunning since: ${rosterTimeText("2026-12-20T08:15:30.125Z")}", facts("node"))
        assertEquals("Has an owner: Yes", facts("owner"))
        assertEquals("State: Running\nOpen connections: 3\nOf these, to identified devices: 2", facts("mesh"))
        assertEquals("Rooms the owner is in: 5", facts("rooms"))
        assertEquals(
            "Storage space: Low\nFree space: 40.9 GB\nLimit set for CIRIS: 5.0 GB\nCIRIS can still use: 3.4 GB\nUsed by CIRIS: 6 MB\n" +
                "Database: 4 MB\nDatabase journal: Under 1 MB\nLogs: 0 MB\nOther files: 1 MB",
            facts("disk"),
        )
        assertEquals("State: In the background\nRegular jobs running now: 0\nLoad: Normal\nCPU Usage: Very high", facts("lifecycle"))
        assertEquals("populated", text("state_system_node_state"))
        assertEquals(emptyList(), on.keys.filter { it.startsWith("node_state_") || it.startsWith("txt_system_plane_unreadable") }, "a band, or a gap, nobody sent")
    }

    @Test
    fun a_block_that_could_not_be_read_says_so_and_what_was_not_sent_is_not_drawn() = drawn({
        FirstRunKit.Themed {
            Page(read, node = NodeStateReadout.Planes(NodePlanes(
                owner = NodePlane.Unread("store: closed"), mesh = NodePlane.Read(MeshFacts(running = false)), rooms = NodePlane.Read(RoomsFacts(null)),
                disk = NodePlane.Read(DiskFacts(free = 900_000, left = 800_000)), lifecycle = NodePlane.Unread(),
            )))
        }
    }) {
        assertEquals("This part couldn't be read.\nThis device says: store: closed", text("txt_system_plane_unreadable.owner"))
        assertEquals("This part couldn't be read.", text("txt_system_plane_unreadable.lifecycle"))
        assertEquals("State: Stopped", facts("mesh"), "a network that does not run counts no connections")
        assertEquals("This device has no owner yet.", facts("rooms"), "and no rooms: that is not 0 of them")
        assertEquals("Free space: Under 1 MB", facts("disk"), "without a limit, what is left is the free space again")
        assertNull(facts("owner"))
        assertFalse("card_system_plane.node" in on, "it was not sent")
    }

    /** Without a bundle every word is its key, so a word of the wire that this screen drew itself would show. */
    @Test
    fun the_devices_words_are_the_bundles_and_one_nobody_knows_is_as_it_was_sent() {
        fun page(planes: NodePlanes, look: () -> Unit) = drawn({ Page(read, node = NodeStateReadout.Planes(planes)) }, look = look)
        listOf("normal", "low", "very_low", "full").forEach { level ->
            page(NodePlanes(disk = NodePlane.Read(DiskFacts(level = level)))) { assertEquals("operator_ui.space: operator_ui.space_$level", facts("disk")) }
        }
        page(NodePlanes(lifecycle = NodePlane.Read(LifecycleFacts(phase = "foreground", load = "warning", cpu = "critical")))) {
            assertEquals("mobile.telemetry_state: network.interfaces.status.active\noperator_ui.load: operator_ui.load_high\nmobile.telemetry_cpu_usage: operator_ui.load_very_high", facts("lifecycle"))
        }
        page(NodePlanes(owner = NodePlane.Read(OwnerFacts(owned = false)), lifecycle = NodePlane.Read(LifecycleFacts(phase = "hibernating")))) {
            assertEquals("mobile.telemetry_state: hibernating", facts("lifecycle"))
            assertEquals("operator_ui.has_owner: mobile.files_custody_no", facts("owner"))
        }
    }
}
