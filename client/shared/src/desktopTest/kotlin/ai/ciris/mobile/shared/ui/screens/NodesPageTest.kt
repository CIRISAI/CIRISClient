package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.Declares
import ai.ciris.mobile.shared.api.DelegationsApi
import ai.ciris.mobile.shared.homeOffersFederationId
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.models.ClientMode
import ai.ciris.mobile.shared.models.NodeProfile
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.federation.CreateDelegationResponse
import ai.ciris.mobile.shared.models.federation.DelegationConstraints
import ai.ciris.mobile.shared.models.federation.DelegationDto
import ai.ciris.mobile.shared.platform.util.DecodedNodeCode
import ai.ciris.mobile.shared.platform.util.NodeCodeCodec
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.PageThread
import ai.ciris.mobile.shared.viewmodels.DelegationsViewModel
import ai.ciris.mobile.shared.viewmodels.DevicePagesWire
import ai.ciris.mobile.shared.viewmodels.NodeSwitcherViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.io.File
import java.nio.file.Files
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **The Nodes page against a real socket** (CSD-035): one read, drawn in two views, and a code that is checked at the device
 * it names.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NodesPageTest {
    private val made = mutableListOf<ViewModel>()
    private val wire = DevicePagesWire()
    private val savedNodeUrl = CIRISApiClient.LOCAL_NODE_URL
    private val savedWords = LocalizationHelper.getManager()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(PageThread)
        LocalizationHelper.setManager(FirstRunKit.english)
        CIRISApiClient.setLocalNodeUrl(wire.url)
        wire.answers[OWNED] = 200 to LISTED
    }

    @AfterTest
    fun tearDown() {
        stopViewModels(made)
        wire.close()
        CIRISApiClient.setLocalNodeUrl(savedNodeUrl)
        LocalizationHelper.setManager(savedWords)
        Dispatchers.resetMain()
    }

    private fun nodes() = NodeSwitcherViewModel(wire.client()).also { made += it }

    private fun page(
        vm: NodeSwitcherViewModel = nodes(),
        words: LocalizationManager = FirstRunKit.english,
        delegations: DelegationsViewModel? = null,
        width: Int = 900,
        height: Int = 2400,
        textScale: Float = 1f,
        reads: LayoutDirection = LayoutDirection.Ltr,
    ) = DevicePageOnScreen(words, width, height, textScale) {
        CompositionLocalProvider(LocalLayoutDirection provides reads) {
            ManageNodesScreen(viewModel = vm, onBack = {}, onClaimNode = {}, delegationsViewModel = delegations)
        }
    }

    private fun said(key: String, vararg params: Pair<String, String>) = FirstRunKit.english.getString(key, params.toMap())

    private val DevicePageOnScreen.state get() = this["state_nodes_owned"]
    private val DevicePageOnScreen.rows get() = tags.filter { it.startsWith("row_node_") }.toSet()
    private val DevicePageOnScreen.vertices get() = tags.filter { it.startsWith("node_graph_node_") }.toSet()

    private fun DevicePageOnScreen.settled(state: String) = await("the read is $state") { this.state == state }

    private fun DevicePageOnScreen.inBothViews(look: (view: String) -> Unit) {
        look("graph")
        press("btn_nodes_view_list")
        look("list")
    }

    private val thisDevice get() = "row_node_${NodeProfile.idFor(wire.url)}"

    // ── the read ─────────────────────────────────────────────────────────────

    @Test
    fun while_the_first_read_is_out_both_views_load_and_neither_says_there_is_nothing() {
        val answer = wire.hold(OWNED)
        page().use { page ->
            page.await("the device has the question") { wire.count(OWNED) == 1 }
            page.inBothViews { view ->
                assertEquals("loading", page.state, view)
                assertTrue("nodes_loading" in page, view)
                assertFalse("nodes_empty" in page, "$view: nothing says that there is no device yet")
                assertFalse("text_nodes_unverified" in page, view)
                assertEquals(emptySet(), page.rows, view)
                if (view == "graph") assertEquals(setOf(YOU), page.vertices, "only the person is known")
            }
            answer.countDown()
            page.settled("populated")
            assertFalse("nodes_loading" in page)
        }
    }

    // csd-case: CSD-035 owned=ok
    // csd-case: CSD-035 owned.answer=listed
    @Test
    fun the_devices_the_read_lists_are_drawn_in_both_views_from_one_question() {
        page().use { page ->
            page.settled("populated")
            assertEquals(setOf("node_graph_node_ada-1a2b3c", "node_graph_node_node-home-9", "node_graph_node_node-cabin-7"), page.vertices)
            page.press("node_graph_node_ada-1a2b3c")
            assertEquals("ada (you)", page["card_nodes_vertex_panel"], "the person's name is the one that read named")
            page.press("node_graph_node_node-cabin-7")
            assertEquals("Cabin", page["card_nodes_vertex_panel"], "the owner's own name for it")
            page.press("btn_nodes_view_list")
            assertEquals("list", page["nodes_list"])
            assertEquals(setOf(thisDevice, "row_node_node-cabin-7"), page.rows)
            assertFalse("btn_add_federation_id" in page, "the owner has a federation ID")
            page.press("btn_nodes_view_graph")
            assertEquals(3, page.vertices.size)
            assertEquals(1, wire.count(OWNED), "the page asks who owns this device once, whichever view is open")
        }
    }

    // csd-case: CSD-035 owned=failed
    @Test
    fun a_read_that_failed_says_so_where_the_page_opens_and_asks_for_nothing_the_page_cannot_do() {
        for (failure in listOf(500 to """{"error":"pool exhausted at 10.0.0.7"}""", 404 to "")) {
            wire.answers[OWNED] = failure
            page().use { page ->
                page.settled("error")
                page.inBothViews { view ->
                    val block = page["nodes_error"].orEmpty()
                    assertEquals(said("mobile.state_read_failed"), block, "$view, ${failure.first}: no code, no English of the device, no Refresh to try")
                    assertTrue("text_nodes_unverified" in page, view)
                    assertFalse("nodes_empty" in page, view)
                    assertFalse("nodes_not_on_this_node" in page, "$view: every device this app serves has the route")
                }
                assertEquals("list_unverified", page["nodes_list"])
                assertEquals(setOf(thisDevice), page.rows)
            }
        }
    }

    // csd-case: CSD-035 owned.answer=refused
    @Test
    fun the_devices_no_is_drawn_as_a_no_with_its_reason() {
        wire.answers[OWNED] = 403 to """{"error":"owner routes answer on loopback only","reason_id":"auth.loopback_only"}"""
        page().use { page ->
            page.settled("refused")
            page.inBothViews { view ->
                val block = page["state_nodes_owned__refused"].orEmpty()
                assertTrue(said("auth.loopback_only") in block, "$view: $block")
                assertFalse("owner routes" in block, "$view: the device's own English is not drawn")
                assertFalse("nodes_error" in page, view)
                assertTrue("text_nodes_unverified" in page, view)
            }
            assertEquals("list_unverified", page["nodes_list"])
        }
    }

    @Test
    fun an_answer_that_lists_no_device_is_empty_and_a_device_added_by_hand_stands_beside_it() {
        wire.answers[OWNED] = 200 to """{"owner":null,"nodes":[]}"""
        page().use { page ->
            page.settled("empty")
            assertEquals(said("mobile.manage_nodes_empty_graph"), page["nodes_empty"])
            assertEquals(setOf(YOU), page.vertices, "this device is not listed as theirs, so it is not drawn as theirs")
            page.press("btn_nodes_view_list")
            assertEquals(said("mobile.manage_nodes_empty"), page["nodes_empty"])
            assertFalse("nodes_list" in page)
            assertTrue(page.canPress("btn_add_federation_id"), "the device answered that nobody owns it with a key")
            page.press("btn_add_node_by_url")
            page.type("input_add_node_name", "Cabin")
            page.type("input_add_node_url", "http://192.0.2.7:4243")
            page.press("btn_add_node_url_save")
            val added = "row_node_${NodeProfile.idFor("http://192.0.2.7:4243")}"
            assertEquals(setOf(thisDevice, added), page.rows, "this device stays beside it: it is the way back")
            assertEquals("empty", page.state, "what the device answered is as it was")
            assertEquals(said("mobile.manage_nodes_empty_added"), page["nodes_empty"])
            page.press(added.replace("row_node_", "btn_node_remove_"))
            assertEquals(emptySet(), page.rows)
            assertEquals(said("mobile.manage_nodes_empty"), page["nodes_empty"])
        }
    }

    @Test
    fun a_read_that_is_out_again_draws_no_earlier_answer_and_a_caller_that_leaves_changes_nothing() {
        wire.answers[OWNED] = 200 to """{"owner":null,"nodes":[{"key_id":"node-home-9","is_self":true}]}"""
        val vm = nodes()
        page(vm).use { page ->
            page.settled("populated")
            page.press("btn_nodes_view_list")
            assertTrue("btn_add_federation_id" in page)
            wire.hold(OWNED)
            val leaving = CoroutineScope(Dispatchers.Main).launch { vm.reload() }
            page.settled("loading")
            assertFalse("nodes_list" in page, "what an earlier read listed is not this read's answer")
            assertFalse("btn_add_federation_id" in page, "nor is what it said of the owner")
            leaving.cancel()
            page.settled("populated")
            assertEquals(setOf(thisDevice), page.rows, "a caller that left asked for nothing in the end")
            wire.free(OWNED)
            wire.answers[OWNED] = 500 to ""
            CoroutineScope(Dispatchers.Main).launch { vm.reload() }
            page.settled("error")
            assertEquals("list_unverified", page["nodes_list"])
        }
    }

    @Test
    fun a_landing_on_home_that_is_left_before_its_answer_offers_no_federation_id() {
        wire.answers[OWNED] = 200 to """{"owner":null,"nodes":[]}"""
        val vm = nodes()
        page(vm).use { page ->
            page.settled("empty") // the question of the app's start: nobody owns this device with a key
            val offers = CopyOnWriteArrayList<Boolean>()
            fun land() = CoroutineScope(Dispatchers.Main).launch { offers += homeOffersFederationId(vm) }
            wire.hold(OWNED)
            val left = land()
            page.await("the landing has asked") { wire.count(OWNED) == 2 }
            left.cancel()
            page.await("the landing is over") { left.isCompleted }
            assertEquals(emptyList<Boolean>(), offers, "the person is on another page by now, and nothing takes them off it")
            wire.free(OWNED)
            land()
            page.await("the next landing has its answer") { offers.size == 1 }
            wire.answers[OWNED] = 200 to LISTED
            land()
            page.await("so has the one after") { offers.size == 2 }
            assertEquals(listOf(true, false), offers, "offered over an answer that names no owner, and over no other")
        }
    }

    // ── the graph ────────────────────────────────────────────────────────────

    @Test
    fun the_graph_says_which_links_it_did_not_read_and_draws_an_assistant_only_from_an_answer() {
        page(delegations = delegations { error("not reached") }).use { page ->
            page.settled("populated")
            assertEquals(said("mobile.manage_nodes_graph_unread"), page["txt_nodes_links_unread"], "nobody asked for the delegations")
        }
        val failed = delegations { error("reset by peer") }
        failed.refresh()
        page(delegations = failed).use { page ->
            page.settled("populated")
            assertEquals(said("mobile.manage_nodes_graph_unread"), page["txt_nodes_links_unread"], "a read that failed is no answer either")
        }
        val answered = delegations { listOf(DelegationDto(clientId = "scout-agent", scope = "owner:act-on-behalf")) }
        answered.refresh()
        page(delegations = answered).use { page ->
            page.settled("populated")
            assertEquals(said("mobile.manage_nodes_graph_unread_consent"), page["txt_nodes_links_unread"])
            assertTrue("node_graph_node_scout-agent" in page.vertices)
            page.press("btn_nodes_view_list")
            assertNull(page["txt_nodes_links_unread"], "it is said of the picture")
        }
    }

    private fun delegations(answer: suspend () -> List<DelegationDto>) = DelegationsViewModel(
        wire.client(),
        api = object : DelegationsApi by NothingElse {
            override suspend fun list() = answer()
        },
        edition = { NodeEdition.EDITION_1 },
    ).also { made += it }

    private object NothingElse : DelegationsApi {
        override suspend fun list(): List<DelegationDto> = error("not asked here")
        override suspend fun create(label: String, mode: String, existingKeyId: String?, constraints: DelegationConstraints?): CreateDelegationResponse =
            error("not asked here")
        override suspend fun approve(userCode: String, constraints: DelegationConstraints?) = error("not asked here")
        override suspend fun deny(userCode: String) = error("not asked here")
        override suspend fun revoke(clientId: String) = error("not asked here")
    }

    @Test
    fun the_pages_own_words_are_the_persons_language() {
        fun seen(words: LocalizationManager): List<List<Int>> = page(words = words).use { page ->
            page.settled("populated")
            val tab = page.picture("btn_nodes_view_list")
            val legend = page.picture("btn_graph_legend_toggle")
            page.press("node_graph_node_node-cabin-7")
            listOf(tab, legend, page.picture("card_nodes_vertex_panel"))
        }
        val (english, german) = seen(FirstRunKit.english) to seen(DevicePageOnScreen.german)
        listOf("the List tab", "the legend's name", "the panel of a device").forEachIndexed { i, what ->
            assertNotEquals(english[i], german[i], "$what is English in German")
        }
    }

    // ── Set active, and the two lines ────────────────────────────────────────

    // csd-case: CSD-035 switch=refused
    @Test
    fun set_active_pressed_in_the_graph_is_answered_in_the_graph() {
        page().use { page ->
            page.settled("populated")
            page.press("node_graph_node_node-cabin-7")
            page.press("btn_graph_node_switch_node-cabin-7")
            assertEquals(said("mobile.manage_nodes_switch_no_address", "name" to "Cabin"), page["card_nodes_banner"])
            page.press("btn_nodes_banner_close")
            assertFalse("card_nodes_banner" in page)
        }
    }

    // csd-case: CSD-035 switch=done
    @Test
    fun a_device_with_an_address_becomes_the_active_one_and_the_others_say_why_they_wait() {
        DevicePagesWire().use { other ->
            val api = wire.client()
            val vm = NodeSwitcherViewModel(api).also { made += it }
            page(vm).use { page ->
                page.settled("populated")
                vm.saveProfile("Cabin", other.url)
                page.press("btn_nodes_view_list")
                val id = NodeProfile.idFor(other.url)
                // Whether it is too old for the app is asked before anything changes, and how it serves after it became the active one.
                val asked = other.hold(CONFORMANCE)
                val slow = other.hold(HEALTH)
                val pressed = "btn_node_switch_$id"
                page.press(pressed)
                page.await("it is asked") { other.count(CONFORMANCE) == 1 && page["${pressed}__reason"] == said("mobile.state_loading") }
                assertTrue(vm.activeProfileId.value != id && api.baseUrl.trimEnd('/') == wire.url, "nothing has moved yet")
                other.free(CONFORMANCE)
                asked.countDown()
                page.await("it is the active one") { vm.activeProfileId.value == id && pressed !in page }
                assertEquals(other.url, api.baseUrl.trimEnd('/'))
                val back = "btn_node_switch_${NodeProfile.idFor(wire.url)}"
                page.await("the way back says why it waits") { !page.canPress(back) && page["${back}__reason"] == said("mobile.state_loading") }
                slow.countDown()
                page.await("the way back is open") { page.canPress(back) && "${back}__reason" !in page }
                assertFalse("card_nodes_banner" in page)
            }
        }
    }

    /** The app could draw nothing there but the page that turns it away: so it stays where it is, and says why. */
    // csd-case: CSD-035 switch=refused
    @Test
    fun a_device_that_is_too_old_is_not_switched_to_and_the_line_names_it() {
        DevicePagesWire().use { old ->
            old.answers[CONFORMANCE] = 200 to Declares.OLD
            val api = wire.client()
            val vm = NodeSwitcherViewModel(api).also { made += it }
            page(vm).use { page ->
                page.settled("populated")
                vm.saveProfile("Boat", old.url)
                page.press("btn_nodes_view_list")
                val before = vm.activeProfileId.value
                val pressed = "btn_node_switch_${NodeProfile.idFor(old.url)}"
                page.press(pressed)
                page.await("it is said") { page["card_nodes_banner"] == said("mobile.device_too_old_for_app", "name" to "Boat") }
                page.await("it can be tried again") { page.canPress(pressed) }
                assertEquals(before, vm.activeProfileId.value)
                assertEquals(wire.url to "tok", api.baseUrl.trimEnd('/') to api.sessionToSend())
                assertEquals(null, vm.switchedMode.value)
                assertEquals(setOf(CONFORMANCE), old.asked.map { "${it.method} ${it.path}" }.toSet(), "it was asked for nothing else")

                old.answers[CONFORMANCE] = 200 to Declares.TODAY
                page.press(pressed)
                page.await("updated, it is switched to") { api.baseUrl.trimEnd('/') == old.url && pressed !in page }
                assertFalse("card_nodes_banner" in page)
            }
        }
    }

    /** No answer, an error or a page that is no answer say nothing of its age: it is switched to, as it always was. */
    @Test
    fun a_device_that_does_not_say_what_it_is_is_switched_to_as_before() {
        fun isSwitchedTo(address: String, answer: String) {
            val api = wire.client()
            val vm = NodeSwitcherViewModel(api).also { made += it }
            page(vm).use { page ->
                page.settled("populated")
                vm.saveProfile("Boat", address)
                page.press("btn_nodes_view_list")
                page.press("btn_node_switch_${NodeProfile.idFor(address)}")
                page.await("it is the active one: $answer") { vm.activeProfileId.value == NodeProfile.idFor(address) }
                assertEquals(address, api.baseUrl.trimEnd('/'), answer)
                assertFalse("card_nodes_banner" in page, answer)
            }
        }
        for (answer in listOf(500 to "", 404 to "", 200 to "<html>")) {
            DevicePagesWire().use { it.answers[CONFORMANCE] = answer; isSwitchedTo(it.url, "$answer") }
        }
        isSwitchedTo(DevicePagesWire().run { url.also { close() } }, "nobody listens there")
    }

    @Test
    fun back_to_this_device_is_refused_in_its_own_words_when_its_ciris_is_too_old() {
        DevicePagesWire().use { other ->
            val api = wire.client()
            val vm = NodeSwitcherViewModel(api).also { made += it }
            page(vm).use { page ->
                page.settled("populated")
                vm.saveProfile("Boat", other.url)
                page.press("btn_nodes_view_list")
                page.press("btn_node_switch_${NodeProfile.idFor(other.url)}")
                val back = "btn_node_switch_${NodeProfile.idFor(wire.url)}"
                page.await("away") { api.baseUrl.trimEnd('/') == other.url && page.canPress(back) }
                wire.answers[CONFORMANCE] = 200 to Declares.OLD
                page.press(back)
                page.await("it is said") { page["card_nodes_banner"] == said("mobile.node_too_old_for_app") }
                assertEquals(other.url, api.baseUrl.trimEnd('/'))
            }
        }
    }

    /** What the device before said of itself, "with an AI assistant", would have the next one refused for not forwarding to one. */
    @Test
    fun what_one_device_is_says_nothing_of_the_next() {
        DevicePagesWire().use { barn ->
            DevicePagesWire().use { boat ->
                barn.answers[HEALTH] = 200 to """{"data":{"status":"ok","cognitive_state":"WORK"}}"""
                val vm = nodes()
                page(vm).use { page ->
                    page.settled("populated")
                    vm.saveProfile("Barn", barn.url)
                    vm.saveProfile("Boat", boat.url)
                    page.press("btn_nodes_view_list")
                    page.press("btn_node_switch_${NodeProfile.idFor(barn.url)}")
                    page.await("one with an AI assistant") { vm.switchedMode.value == ClientMode.AGENT && !vm.isSwitching.value }
                    val out = boat.hold(HEALTH)
                    page.press("btn_node_switch_${NodeProfile.idFor(boat.url)}")
                    page.await("the next one is asked") { boat.count(HEALTH) == 1 }
                    assertNull(vm.switchedMode.value, "nothing is known of it yet")
                    boat.free(HEALTH)
                    out.countDown()
                }
            }
        }
    }

    // csd-case: CSD-035 save_usb=done
    // csd-case: CSD-035 save_usb=failed
    // csd-case: CSD-035 restore_usb=done
    // csd-case: CSD-035 restore_usb=refused
    // csd-case: CSD-035 restore_usb=failed
    @Test
    fun the_usb_pair_says_what_came_of_it_in_the_persons_words() {
        val folder = Files.createTempDirectory("nodes-usb").toFile()
        val file = NodeSwitcherViewModel.NODE_LIST_FILENAME
        try {
            val vm = nodes()
            page(vm).use { page ->
                page.settled("populated")
                page.press("btn_nodes_view_list")
                vm.saveNodeListToUsb(folder.path)
                page.await("it is saved") { "card_nodes_notice" in page }
                assertEquals(said("mobile.manage_nodes_usb_saved", "file" to file, "count" to "1"), page["card_nodes_notice"])
                vm.saveNodeListToUsb(File(folder, "gone").path)
                page.await("it is not saved") { "card_nodes_banner" in page }
                assertEquals(said("mobile.manage_nodes_usb_not_saved", "file" to file), page["card_nodes_banner"])
                assertFalse("card_nodes_notice" in page, "the line about the press before it is gone")

                vm.restoreNodeListFromUsb(File(folder, "gone").path)
                page.await("there is no file") { page["card_nodes_banner"] == said("mobile.manage_nodes_usb_no_file", "file" to file) }
                File(folder, file).writeText("not json at line 1")
                vm.restoreNodeListFromUsb(folder.path)
                page.await("the file is no list") { page["card_nodes_banner"] == said("mobile.manage_nodes_usb_not_a_list", "file" to file) }
                File(folder, file).writeText("""{"nodes":[{"keyId":"node-cabin-7","name":"Cabin","baseUrl":""}]}""")
                vm.restoreNodeListFromUsb(folder.path)
                page.await("nothing to switch to") { page["card_nodes_notice"] == said("mobile.manage_nodes_usb_none", "file" to file) }
                File(folder, file).writeText("""{"nodes":[{"keyId":"node-barn-1","name":"Barn","baseUrl":"http://192.0.2.7:4243"}]}""")
                vm.restoreNodeListFromUsb(folder.path)
                page.await("it is added") { page["card_nodes_notice"] == said("mobile.manage_nodes_usb_restored", "file" to file, "count" to "1") }
                assertTrue("row_node_${NodeProfile.idFor("http://192.0.2.7:4243")}" in page.rows)
            }
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun what_a_press_at_the_end_of_the_list_came_to_is_in_sight() {
        val folder = Files.createTempDirectory("nodes-usb").toFile()
        try {
            val vm = nodes()
            page(vm, height = 500).use { page ->
                page.settled("populated")
                page.press("btn_nodes_view_list")
                assertFalse(page.inSight("btn_nodes_save_usb"), "the page is longer than this window")
                page.scrollToEnd()
                assertTrue(page.inSight("btn_nodes_save_usb"), "and this is where Save to USB is pressed")
                assertFalse(page.inSight(thisDevice), "with the top of the list scrolled away")
                vm.saveNodeListToUsb(File(folder, "gone").path)
                page.await("the line, where the person is looking") { page.inSight("card_nodes_banner") }
                vm.saveNodeListToUsb(folder.path)
                page.await("and the good news too") { page.inSight("card_nodes_notice") }
            }
        } finally {
            folder.deleteRecursively()
        }
    }

    // ── on a small phone ─────────────────────────────────────────────────────

    @Test
    fun every_button_of_the_list_is_there_to_be_read() = page(words = DevicePageOnScreen.german, width = 360).use { page ->
        page.settled("populated")
        page.press("btn_nodes_view_list")
        val ofOneDevice = listOf("switch", "edit", "remove").map { "btn_node_${it}_node-cabin-7" }
        val ofThePage = listOf("btn_add_node_by_code", "btn_add_node_by_url", "btn_nodes_save_usb", "btn_nodes_restore_usb")
        for (button in ofOneDevice + ofThePage) {
            val seen = page.box(button)
            assertTrue(seen.w > 48 && seen.h <= 48, "$button has its words on one line: $seen")
        }
    }

    @Test
    fun what_is_said_above_the_graph_leaves_it_half_of_the_room() {
        wire.answers[OWNED] = 500 to ""
        page(words = DevicePageOnScreen.german, width = 360, height = 640, textScale = 1.6f).use { page ->
            page.settled("error")
            assertTrue(page.inSight("nodes_error"))
            assertTrue(page.box("canvas_nodes_mesh").h > 640 / 3, "the graph: ${page.box("canvas_nodes_mesh")}")
            page.scrollToEnd("nodes_lines")
            assertTrue(page.inSight("txt_nodes_links_unread"), "the rest of it is one scroll away")
            assertFalse(page.inSight("nodes_error"))
        }
    }

    @Test
    fun in_a_low_window_the_end_of_a_devices_panel_can_be_reached_and_the_answer_to_its_button_is_in_sight() =
        page(words = DevicePageOnScreen.german, width = 360, height = 400, textScale = 1.6f).use { page ->
            page.settled("populated")
            page.scrollToEnd("nodes_lines")
            page.press("node_graph_node_node-cabin-7")
            assertFalse(page.inSight("btn_graph_node_remove_node-cabin-7"), "the panel is higher than the graph")
            page.scrollToEnd("nodes_vertex_panel")
            assertTrue(page.inSight("btn_graph_node_remove_node-cabin-7"))
            page.press("btn_graph_node_switch_node-cabin-7")
            page.await("the answer, though the lines were scrolled") { page.inSight("card_nodes_banner") }
        }

    @Test
    fun the_person_stays_in_the_middle_of_the_graph_while_the_lines_above_it_come_and_go() {
        fun DevicePageOnScreen.inTheMiddle(tag: String) {
            val (graph, vertex) = box("canvas_nodes_mesh") to box(tag)
            assertTrue(abs((graph.y + graph.h / 2) - (vertex.y + vertex.h / 2)) <= 2, "$tag: $vertex in $graph")
        }
        val answer = wire.hold(OWNED)
        page(height = 900).use { page ->
            page.await("the read is out") { page.state == "loading" }
            val before = page.box("canvas_nodes_mesh").h
            page.inTheMiddle(YOU)
            answer.countDown()
            page.settled("populated")
            assertTrue(page.box("canvas_nodes_mesh").h > before, "the loading above it is gone")
            page.inTheMiddle("node_graph_node_ada-1a2b3c")
        }
    }

    @Test
    fun where_one_reads_from_the_right_a_press_on_a_device_is_a_press_on_that_device() {
        wire.answers[OWNED] = 200 to """{"owner":"ada-1a2b3c","nodes":[{"key_id":"home-1","is_self":true},""" +
            """{"key_id":"cabin-2","is_self":false},{"key_id":"boat-3","is_self":false}]}"""
        fun places(reads: LayoutDirection) = page(reads = reads).use { page ->
            page.settled("populated")
            page.vertices.associateWith { page.box(it).x }
        }
        val drawn = places(LayoutDirection.Ltr)
        assertNotEquals(drawn["node_graph_node_cabin-2"], drawn["node_graph_node_boat-3"], "they stand side by side")
        assertEquals(drawn, places(LayoutDirection.Rtl), "the picture is the same one, so the places to press are too")
    }

    // ── a node by its code ───────────────────────────────────────────────────

    private fun code(key: String, address: String? = null, name: String? = null) = NodeCodeCodec.encode(
        DecodedNodeCode(
            keyId = key,
            pubkeyEd25519Base64 = Base64.getEncoder().encodeToString(ByteArray(32) { key.length.toByte() }),
            transportHint = address,
            aliasHint = name,
        ),
    )

    private fun DevicePagesWire.serves(code: String) {
        answers[NODE_CODE] = 200 to """{"code":"$code","qr_payload":"$code","key_id":"k","alias_hint":null}"""
    }

    private fun byCode(vm: NodeSwitcherViewModel = nodes(), look: (DevicePageOnScreen) -> Unit) = page(vm).use { page ->
        page.settled("populated")
        page.press("btn_nodes_view_list")
        page.press("btn_add_node_by_code")
        assertEquals("idle", page["state_nodes_pin"])
        look(page)
    }

    private fun DevicePageOnScreen.connect(code: String) {
        type("input_add_node_code", code)
        press("btn_add_node_code_connect")
    }

    private fun DevicePageOnScreen.pinned(state: String) = await("the pin is $state") { this["state_nodes_pin"] == state }

    // csd-case: CSD-035 pin=ok
    @Test
    fun a_code_is_added_when_the_device_at_its_address_names_the_same_key_and_declined_in_words_when_not() = byCode { page ->
        DevicePagesWire().use { cabin ->
            page.connect("CIRIS-V1-NOPE")
            page.pinned("refused")
            assertEquals(said("auth.claim.node_code_invalid"), page["state_nodes_pin__refused"])
            assertEquals(0, cabin.count(NODE_CODE))

            cabin.serves(code("another-node"))
            page.connect(code("node-cabin", cabin.url, "Cabin"))
            page.pinned("refused")
            assertEquals(said("mobile.manage_nodes_pin_mismatch", "address" to cabin.url), page["state_nodes_pin__refused"])
            assertEquals(2, page.rows.size, "a device that is not the one the code names is not added")

            cabin.serves(code("node-cabin"))
            page.press("btn_add_node_code_connect")
            page.pinned("populated")
            assertTrue("Cabin" in page["state_nodes_pin__populated"].orEmpty(), page["state_nodes_pin__populated"])
            assertFalse("state_nodes_pin__refused" in page)
            assertTrue("row_node_${NodeProfile.idFor(cabin.url)}" in page.rows)
        }
    }

    /** Before the press the page says where it goes, and nothing has gone there yet. */
    @Test
    fun a_code_says_where_it_leads_before_the_press_and_has_no_button_where_the_app_would_not_go() = byCode { page ->
        val line = "txt_nodes_code_leads"
        assertFalse(line in page, "an empty field leads nowhere")
        DevicePagesWire().use { cabin ->
            page.type("input_add_node_code", code("node-new", cabin.url))
            page.await("where it leads") { page[line] == said("mobile.code_leads_to", "address" to cabin.url) }
            // The name it has here, and not the one the code gives itself.
            page.type("input_add_node_code", code("node-cabin-7", cabin.url, "Somebody else's"))
            page.await("the device this person knows") { page[line] == said("mobile.code_leads_to_named", "name" to "Cabin", "address" to cabin.url) }
            page.type("input_add_node_code", code("node-new", "https://bank.example@far.example:8443/x?y"))
            page.await("the host it goes to") { page[line] == said("mobile.code_leads_to", "address" to "https://far.example:8443") }
            assertEquals(0, cabin.count(NODE_CODE), "nothing is asked to say it")
        }
        page.type("input_add_node_code", code("node-far", "http://far.example:4243"))
        page.await("why not") { page[line] == said("mobile.address_not_encrypted", "address" to "http://far.example:4243", "example" to "http://192.168.1.20:4243") }
        page.frames(3)
        assertFalse("btn_add_node_code_connect" in page)
        page.type("input_add_node_code", code("node-far"))
        page.await("a code without an address says so at the press") { line !in page && "btn_add_node_code_connect" in page }
    }

    // csd-case: CSD-035 pin=failed
    @Test
    fun a_device_that_gives_no_usable_answer_is_not_said_to_be_another_one() = byCode { page ->
        DevicePagesWire().use { cabin ->
            cabin.answers[NODE_CODE] = 500 to """{"error":"boom at line 9"}"""
            page.connect(code("node-cabin", cabin.url))
            page.pinned("error")
            assertEquals(said("mobile.manage_nodes_pin_no_answer", "address" to cabin.url), page["state_nodes_pin__error"])
            assertFalse("state_nodes_pin__refused" in page)
            assertEquals(2, page.rows.size)
        }
    }

    @Test
    fun while_a_code_is_checked_its_loading_stands_where_the_button_was() = byCode { page ->
        DevicePagesWire().use { cabin ->
            cabin.serves(code("node-cabin"))
            val answer = cabin.hold(NODE_CODE)
            page.connect(code("node-cabin", cabin.url))
            page.pinned("loading")
            assertTrue("state_nodes_pin__loading" in page)
            page.frames(8)
            assertFalse("btn_add_node_code_connect" in page, "no greyed button without a word")
            assertFalse("btn_add_node_code_connect__reason" in page, "and no \"Required\" under a code that is filled in")
            answer.countDown()
            page.pinned("populated")
            assertTrue(page.canPress("btn_add_node_code_connect"))
        }
    }

    @Test
    fun another_code_lets_the_answer_go_and_a_late_one_adds_nothing() = byCode { page ->
        DevicePagesWire().use { cabin ->
            DevicePagesWire().use { barn ->
                cabin.serves(code("node-cabin"))
                barn.serves(code("node-barn"))
                page.connect(code("node-cabin", cabin.url, "Cabin"))
                page.pinned("populated")
                page.type("input_add_node_code", code("node-barn", barn.url, "Barn"))
                assertEquals("idle", page["state_nodes_pin"])
                assertFalse("state_nodes_pin__populated" in page, "the line named a device this code does not")

                val late = barn.hold(NODE_CODE)
                page.press("btn_add_node_code_connect")
                page.pinned("loading")
                page.await("the first device has the question") { barn.count(NODE_CODE) == 1 }
                page.type("input_add_node_code", code("node-cabin", cabin.url, "Cabin"))
                assertEquals("idle", page["state_nodes_pin"])
                late.countDown()
                page.press("btn_add_node_code_connect")
                page.pinned("populated")
                page.await("the late answer was sent") { barn.answered(NODE_CODE) == 1 }
                Thread.sleep(200) // what must not come of it has no sign to wait for
                page.frames()
                assertTrue("Cabin" in page["state_nodes_pin__populated"].orEmpty(), page["state_nodes_pin__populated"])
                assertFalse("row_node_${NodeProfile.idFor(barn.url)}" in page.rows, "nobody asked for that one any more")
            }
        }
    }

    @Test
    fun the_address_typed_for_one_code_is_sent_with_that_code_only() = byCode { page ->
        DevicePagesWire().use { cabin ->
            DevicePagesWire().use { barn ->
                cabin.serves(code("node-cabin"))
                barn.serves(code("node-barn"))
                assertFalse("input_add_node_code_url" in page)
                page.connect(code("node-cabin", name = "Cabin"))
                page.pinned("refused")
                assertEquals(said("mobile.manage_nodes_pin_no_address"), page["state_nodes_pin__refused"])
                page.type("input_add_node_code_url", cabin.url)
                page.press("btn_add_node_code_connect")
                page.pinned("populated")
                assertEquals(1, cabin.count(NODE_CODE))
                assertFalse("input_add_node_code_url" in page)

                page.connect(code("node-barn", barn.url, "Barn"))
                page.pinned("populated")
                assertTrue("Barn" in page["state_nodes_pin__populated"].orEmpty(), page["state_nodes_pin__populated"])
                assertEquals(1, cabin.count(NODE_CODE), "the second code was asked at its own address")
                assertEquals(1, barn.count(NODE_CODE))
            }
        }
    }

    @Test
    fun the_two_buttons_that_are_off_say_why() = byCode { page ->
        assertFalse(page.canPress("btn_add_node_code_connect"))
        page.await("why Connect is off") { page["btn_add_node_code_connect__reason"] == said("mobile.common_required") }
        page.type("input_add_node_code", "CIRIS-V1-SOMETHING")
        page.await("it is on") { page.canPress("btn_add_node_code_connect") }
        assertFalse("btn_add_node_code_connect__reason" in page)
        page.press("btn_add_node_by_url")
        assertFalse(page.canPress("btn_add_node_url_save"))
        page.await("why Save is off") { page["btn_add_node_url_save__reason"] == said("mobile.common_required") }
        page.type("input_add_node_url", "http://192.0.2.7:4243")
        page.await("Save is on") { page.canPress("btn_add_node_url_save") }
        assertFalse("btn_add_node_url_save__reason" in page)
    }

    private companion object {
        const val OWNED = "GET /v1/setup/owned-nodes"
        const val NODE_CODE = "GET /v1/federation/node-code"
        const val CONFORMANCE = "GET /v1/federation/conformance"
        const val HEALTH = "GET /v1/system/health"
        const val YOU = "node_graph_node_fedid_self"
        const val LISTED = """{"owner":"ada-1a2b3c","nodes":[{"key_id":"node-home-9","is_self":true},""" +
            """{"key_id":"node-cabin-7","is_self":false,"label":"Cabin"}]}"""
    }
}
