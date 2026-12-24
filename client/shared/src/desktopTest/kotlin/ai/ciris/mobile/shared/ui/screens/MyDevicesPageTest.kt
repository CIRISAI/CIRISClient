package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.ShellDestination
import ai.ciris.mobile.shared.ShellEntry
import ai.ciris.mobile.shared.entryPage
import ai.ciris.mobile.shared.openEntry
import ai.ciris.mobile.shared.api.AddDeviceOwnerApi
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.SelfDevicesApi
import ai.ciris.mobile.shared.api.SelfRosterApi
import ai.ciris.mobile.shared.models.federation.AssociateResponse
import ai.ciris.mobile.shared.models.federation.LabelOccurrenceResponse
import ai.ciris.mobile.shared.models.federation.OwnedNodeDto
import ai.ciris.mobile.shared.models.federation.OwnedNodesDto
import ai.ciris.mobile.shared.models.federation.ReleaseNodeResponse
import ai.ciris.mobile.shared.models.federation.RevokeOccurrenceResponse
import ai.ciris.mobile.shared.models.federation.SelfOccurrencesResponse
import ai.ciris.mobile.shared.models.federation.AddDeviceList
import ai.ciris.mobile.shared.models.federation.AddDeviceRow
import ai.ciris.mobile.shared.models.federation.CloseAddDeviceResponse
import ai.ciris.mobile.shared.models.federation.ConfirmAddDeviceResponse
import ai.ciris.mobile.shared.models.federation.DenyAddDeviceResponse
import ai.ciris.mobile.shared.models.federation.OpenAddDeviceResponse
import ai.ciris.mobile.shared.models.federation.RosterAnswerResponse
import ai.ciris.mobile.shared.models.federation.RosterProposalsResponse
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.viewmodels.ApproveDeviceUiState
import ai.ciris.mobile.shared.viewmodels.ApproveDeviceViewModel
import ai.ciris.mobile.shared.viewmodels.IdentityManagementViewModel
import ai.ciris.mobile.shared.viewmodels.SelfRosterViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.shell.LocalShellPageRows
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.use
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * **The devices page** (CSD-133; CIRISClient#544). Under the destinations shell, My devices opens on this page and
 * adding a device happens on it: CSD-094's card, with "Add a device" and each request's Approve, is drawn above the
 * list, and CSD-095's held changes under it (CSD-149 §2.11). On today's grid the page is what it was: a link to My
 * keys, Claim and the list.
 *
 * The real screen is composed over fakes in each state and read through the tags a driver sees.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MyDevicesPageTest {

    private val registered = mutableMapOf<String, String?>()
    /** Where each tag is drawn, top edge, in the scene's pixels. */
    private val top = mutableMapOf<String, Int>()
    private val made = mutableListOf<ViewModel>()

    @BeforeTest
    fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined) }

    @AfterTest
    fun tearDown() {
        TestAutomation.configure(onRegister = { _, _, _, _, _, _ -> }, onUnregister = {}, onSetScreen = {}, onClear = {}, isEnabled = { false })
        stopViewModels(made)
        Dispatchers.resetMain()
    }

    private class Devices(var nodes: List<OwnedNodeDto>, var ownedError: Throwable? = null) : SelfDevicesApi {
        /** The page's later reads come on another thread than the test's. */
        @Volatile var ownedReads = 0
        /** When set, [nodes] becomes this once the devices have been read [listedFromRead] times. */
        var later: List<OwnedNodeDto>? = null
        var listedFromRead = 0
        /** The read with this number is out until the test answers it with [answerHeld]. */
        @Volatile var heldRead = 0
        private val held = CompletableDeferred<Unit>()
        fun answerHeld() { held.complete(Unit) }
        override suspend fun ownedNodes(): OwnedNodesDto {
            ownedReads += 1
            if (ownedReads == heldRead) held.await()
            ownedError?.let { throw it }
            later?.let { if (ownedReads >= listedFromRead) nodes = it }
            return OwnedNodesDto(owner = "owner-id", nodes = nodes)
        }
        override suspend fun occurrences(identityKeyId: String) = SelfOccurrencesResponse(identityKeyId, emptyList())
        override suspend fun labelOccurrence(occurrenceKeyId: String, label: String): LabelOccurrenceResponse = error("not asked")
        override suspend fun releaseNode(nodeKeyId: String, forceSelf: Boolean): ReleaseNodeResponse = error("not asked")
        override suspend fun revokeOccurrence(identityKeyId: String, occurrenceKeyId: String, reason: String?, forceSelf: Boolean): RevokeOccurrenceResponse =
            error("not asked")
        override suspend fun associate(sourceDir: String, device: String?): AssociateResponse = error("not asked")
    }

    private class Owner(var listing: AddDeviceList = AddDeviceList(), var listError: Throwable? = null) : AddDeviceOwnerApi {
        val calls = mutableListOf<String>()
        override suspend fun open(seconds: Long?): OpenAddDeviceResponse {
            calls += "open"
            listing = listing.copy(open = true, windowSecsLeft = 600)
            return OpenAddDeviceResponse(open = true, windowSecs = 600, code = "the-contact-code", qrPayload = "the-qr")
        }
        override suspend fun list(): AddDeviceList {
            listError?.let { throw it }
            return listing
        }
        override suspend fun close(): CloseAddDeviceResponse = CloseAddDeviceResponse(open = false)
        override suspend fun confirm(link: Long): ConfirmAddDeviceResponse {
            calls += "confirm:$link"
            return ConfirmAddDeviceResponse(confirmed = true, link = link)
        }
        override suspend fun deny(link: Long): DenyAddDeviceResponse = DenyAddDeviceResponse(denied = true, link = link)
    }

    private object NoChanges : SelfRosterApi {
        override suspend fun proposals() = RosterProposalsResponse(identityKeyId = "owner-id")
        override suspend fun assent(proposalId: String): RosterAnswerResponse = error("not asked")
        override suspend fun objectTo(proposalId: String): RosterAnswerResponse = error("not asked")
    }

    private val here = OwnedNodeDto("node-here", isSelf = true)
    private val phone = OwnedNodeDto("node-phone")
    private val held = AddDeviceRow(link = 7, digits = "482913", words = listOf("amber", "otter", "lantern"), shownSecsAgo = 20, state = "held")

    private fun identity(devices: Devices) =
        IdentityManagementViewModel(CIRISApiClient(baseUrl = "http://127.0.0.1:9"), "http://127.0.0.1:9", devices).also { made += it }
    private fun approving(owner: Owner) = ApproveDeviceViewModel(owner).also { made += it }
    private fun roster() = SelfRosterViewModel(NoChanges).also { made += it }

    /** Compose the page, on today's grid ([owner] null) or under the destinations shell, and read its tags. */
    private fun <T> page(
        devices: Devices,
        owner: Owner? = null,
        onAddDevice: () -> Unit = {},
        approve: ApproveDeviceViewModel? = owner?.let { approving(it) },
        onOpenThisDevice: (() -> Unit)? = null,
        read: (ImageComposeScene) -> T,
    ): T {
        registered.clear()
        TestAutomation.configure(
            onRegister = { tag, _, y, _, _, text -> registered[tag] = text; top[tag] = y },
            onUnregister = { registered.remove(it) },
            onSetScreen = {},
            onClear = { registered.clear() },
            isEnabled = { true },
        )
        val vm = identity(devices)
        val changes = approve?.let { roster() }
        return ImageComposeScene(width = 900, height = 2400) {
            // Under the destinations shell the frame hands the page its last row (the entry's other cards).
            val lastRow: (@Composable () -> Unit)? =
                if (approve == null) null else ({ Box(Modifier.testable("nav_epistemic_owned_agents")) { Text("AI assistants you own") } })
            CompositionLocalProvider(LocalShellPageRows provides lastRow) {
                MyDevicesScreen(
                    viewModel = vm, onAddDevice = onAddDevice, onClaim = {}, approveDevice = approve, selfRoster = changes,
                    seatReadAfterMs = readAfterMs, onOpenThisDevice = onOpenThisDevice,
                )
            }
        }.use {
            settle(it)
            read(it)
        }
    }

    /** The reads answer on other threads than the scene's: draw until two frames in a row register the same tags. */
    private fun settle(scene: ImageComposeScene) {
        var last = emptySet<String>()
        var same = 0
        repeat(60) {
            scene.render().close()
            Thread.sleep(20)
            val now = registered.keys.toSet()
            same = if (now == last) same + 1 else 0
            last = now
            if (same >= 8) return
        }
    }

    /** The page's reads after a device is added, shortened: the delays are real time. */
    private val readAfterMs = listOf(0L, 300L, 600L)

    /** Let [ms] pass, drawing frames. */
    private fun pass(scene: ImageComposeScene, ms: Long) {
        val until = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < until) {
            scene.render().close()
            Thread.sleep(20)
        }
        settle(scene)
    }

    /** Draw until [there] holds, then settle: what a test waits for comes when it comes, however busy the machine is. */
    private fun until(scene: ImageComposeScene, what: String, there: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!there()) {
            assertTrue(System.currentTimeMillis() < end, "it never came: $what; ${registered.keys}")
            scene.render().close()
            Thread.sleep(20)
        }
        settle(scene)
    }

    private val approveCard = AddDeviceTags.APPROVE_CARD
    private val changesCard = RosterTags.CARD

    // ── The page's parts ────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun the_parts_of_the_page_in_each_shell() {
        assertEquals(
            listOf(DevicesPagePart.TITLE, DevicesPagePart.ADD_LINK, DevicesPagePart.CLAIM, DevicesPagePart.LIST),
            devicesPageParts(addingHere = false),
            "today's grid: the page's title, the link to My keys, Claim, the list",
        )
        assertEquals(
            listOf(DevicesPagePart.APPROVE_CARD, DevicesPagePart.ROSTER_CHANGES, DevicesPagePart.CLAIM, DevicesPagePart.LIST),
            devicesPageParts(addingHere = true),
            "the destinations shell: CSD-094's card above the list, CSD-095's held changes under it (CSD-149 §2.11)",
        )
        assertFalse(DevicesPagePart.TITLE in devicesPageParts(addingHere = true), "the shell's top bar names the page, once")
    }

    // ── Today's grid: what it drew before, and nothing else ─────────────────────────────────────────────────────

    @Test
    fun on_todays_grid_the_page_is_the_link_claim_and_the_list() {
        var left = 0
        page(Devices(listOf(here, phone)), onAddDevice = { left++ }) {
            assertTrue("btn_my_devices_add" in registered, "${registered.keys}")
            assertTrue("btn_my_devices_claim" in registered)
            assertTrue("identity_node_row_node-here" in registered && "identity_node_row_node-phone" in registered, "${registered.keys}")
            assertFalse(approveCard in registered, "CSD-094's card is on My keys on today's grid")
            assertFalse(changesCard in registered, "and so are CSD-095's held changes")
            assertFalse(AddDeviceTags.APPROVE_OPEN in registered)
            assertTrue(TestAutomation.triggerClick("btn_my_devices_add"))
        }
        assertEquals(1, left, "Add a device leaves for My keys")
    }

    // ── The destinations shell ──────────────────────────────────────────────────────────────────────────────────

    @Test
    fun under_the_destinations_shell_adding_a_device_is_on_the_page() {
        val owner = Owner()
        var left = 0
        page(Devices(listOf(here)), owner, onAddDevice = { left++ }) { scene ->
            assertTrue(approveCard in registered, "CSD-094's card is drawn on the devices page: ${registered.keys}")
            assertTrue(changesCard in registered, "CSD-095's held changes are drawn under it")
            assertFalse("btn_my_devices_add" in registered, "one Add a device, and it is the card's")
            assertTrue("btn_my_devices_claim" in registered)
            assertTrue("identity_node_row_node-here" in registered, "the list is still the page's: ${registered.keys}")
            assertEquals("closed", registered[AddDeviceTags.APPROVE_WINDOW])
            assertEquals("empty", registered[AddDeviceTags.APPROVE_STATE], "no request is waiting")
            // "Add a device" opens the window here: the code is drawn on this page.
            assertTrue(TestAutomation.triggerClick(AddDeviceTags.APPROVE_OPEN), "Add a device must accept a press")
            settle(scene)
            assertEquals(listOf("open"), owner.calls)
            assertEquals("open", registered[AddDeviceTags.APPROVE_WINDOW])
            assertTrue(AddDeviceTags.APPROVE_CONTACT_CODE in registered, "the contact code is shown here: ${registered.keys}")
        }
        assertEquals(0, left, "nothing leaves for My keys")
    }

    @Test
    fun a_request_that_waits_is_drawn_on_the_page_with_its_approve() {
        val owner = Owner(AddDeviceList(open = true, windowSecsLeft = 500, requests = listOf(held)))
        page(Devices(listOf(here)), owner) { scene ->
            assertEquals("populated", registered[AddDeviceTags.APPROVE_STATE], "${registered.keys}")
            assertEquals("held", registered[AddDeviceTags.requestRow("7")])
            assertEquals("amber otter lantern", registered[AddDeviceTags.requestWords("7")])
            assertTrue(AddDeviceTags.approve("7") in registered, "the request's Approve is on this page")
            // Approve opens CSD-094's sheet; nothing is sent until its confirm.
            assertTrue(TestAutomation.triggerClick(AddDeviceTags.approve("7")))
            settle(scene)
            assertTrue(registered.keys.any { it.startsWith(AddDeviceTags.CONFIRM_PREFIX) }, "the confirm sheet is open: ${registered.keys}")
            assertEquals(emptyList(), owner.calls, "a press on Approve signs nothing before the sheet's confirm")
        }
    }

    @Test
    fun the_list_keeps_its_own_states_under_the_card() {
        // An answered list with no device: the empty sentence, under the card.
        page(Devices(emptyList()), Owner()) {
            assertTrue("identity_nodes_empty" in registered, "${registered.keys}")
            assertTrue(approveCard in registered)
        }
        // A read of the devices that failed is said as that, and adding a device is still offered.
        page(Devices(emptyList(), ownedError = IOException("no answer")), Owner()) {
            assertTrue(MyDevicesTags.ERROR in registered, "${registered.keys}")
            assertTrue(MyDevicesTags.RETRY in registered)
            assertFalse("identity_nodes_empty" in registered, "a failed read is never the empty sentence")
            assertTrue(AddDeviceTags.APPROVE_OPEN in registered, "the requests are another read: ${registered.keys}")
        }
        // A read of the requests that failed is the card's own error, and the devices are still listed.
        page(Devices(listOf(here)), Owner(listError = IOException("no answer"))) {
            assertTrue(AddDeviceTags.APPROVE_RETRY in registered, "${registered.keys}")
            assertFalse(AddDeviceTags.APPROVE_WINDOW in registered, "no window line under a read that failed")
            assertFalse(AddDeviceTags.APPROVE_OPEN in registered)
            assertTrue("identity_node_row_node-here" in registered)
        }
    }

    /** CSD-149 §2.2: this device is one page with two doors, More's "This device" and this device's row here. */
    @Test
    fun this_devices_row_opens_its_page_and_no_other_row_does() {
        var opened = 0
        page(Devices(listOf(here, phone)), Owner(), onOpenThisDevice = { opened++ }) {
            assertEquals(listOf("btn_my_devices_open_this_device.node-here"), registered.keys.filter { "open_this_device" in it })
            assertTrue(TestAutomation.triggerClick("btn_my_devices_open_this_device.node-here"))
        }
        assertEquals(1, opened)
        assertEquals(entryPage(ShellEntry.MORE_DEVICE, ShellDestination.MORE), openEntry(ShellEntry.MORE_DEVICE, hasAgent = false), "the page More's row opens")
    }

    // ── A request that waits is the first thing in the card ─────────────────────────────────────────────────────

    @Test
    fun under_the_destinations_shell_a_waiting_request_is_drawn_above_the_code() {
        // Run 50469585585's still: on a 1200 x 800 window the request was under the QR and the long code.
        val owner = Owner(AddDeviceList(open = true, windowSecsLeft = 500, requests = listOf(held)))
        val approve = approving(owner)
        runBlocking { approve.open() ; approve.refreshNow() }
        page(Devices(listOf(here)), owner, approve = approve) {
            val request = top.getValue(AddDeviceTags.requestRow("7"))
            val window = top.getValue(AddDeviceTags.APPROVE_WINDOW)
            val code = top.getValue(AddDeviceTags.APPROVE_CONTACT_CODE)
            assertTrue(request < window && request < code, "the request ($request) is above the window line ($window) and the code ($code)")
            assertTrue(top.getValue(AddDeviceTags.approve("7")) < code, "and so is its Approve")
        }
        assertTrue(requestRowsFirst(requestsFirst = true, rows = 1))
        assertFalse(requestRowsFirst(requestsFirst = true, rows = 0), "the empty sentence stays under the window line it speaks about")
        assertFalse(requestRowsFirst(requestsFirst = false, rows = 3), "My keys on today's grid keeps the rows under the code")
    }

    @Test
    fun with_no_request_the_empty_sentence_stays_under_the_window_line() {
        page(Devices(listOf(here)), Owner()) {
            assertTrue(top.getValue(AddDeviceTags.APPROVE_WINDOW) < top.getValue(AddDeviceTags.APPROVE_EMPTY), "$top")
        }
    }

    @Test
    fun on_my_keys_the_card_keeps_the_rows_under_the_code() {
        val owner = Owner(AddDeviceList(open = true, windowSecsLeft = 500, requests = listOf(held)))
        val approve = approving(owner)
        runBlocking { approve.open(); approve.refreshNow() }
        registered.clear(); top.clear()
        TestAutomation.configure(
            onRegister = { tag, _, y, _, _, text -> registered[tag] = text; top[tag] = y },
            onUnregister = { registered.remove(it) }, onSetScreen = {}, onClear = { registered.clear() }, isEnabled = { true },
        )
        ImageComposeScene(width = 900, height = 2400) { ApproveDeviceCard(viewModel = approve) }.use {
            settle(it)
            assertTrue(top.getValue(AddDeviceTags.APPROVE_CONTACT_CODE) < top.getValue(AddDeviceTags.requestRow("7")), "$top")
        }
    }

    @Test
    fun the_entrys_other_card_is_the_pages_last_row() {
        // CSD-149 §2.11 and §6.3, 12: the AI assistants you own are a row under the device list, not above the page.
        val owner = Owner(AddDeviceList(open = true, windowSecsLeft = 500, requests = listOf(held)))
        page(Devices(listOf(here, phone)), owner) {
            val row = top.getValue("nav_epistemic_owned_agents")
            assertTrue(row > top.getValue("identity_node_row_node-phone"), "under the last device: $top")
            assertTrue(row > top.getValue(AddDeviceTags.requestRow("7")), "and under the request that waits")
        }
        // Today's grid hands the page no row, and it draws none.
        page(Devices(listOf(here))) { assertFalse("nav_epistemic_owned_agents" in registered) }
    }

    // ── The device a person approved is listed ──────────────────────────────────────────────────────────────────

    @Test
    fun a_request_that_becomes_seated_reads_the_devices_again() {
        val watch = SeatedWatch()
        fun state(loaded: Boolean, vararg rows: AddDeviceRow) = ApproveDeviceUiState(loaded = loaded, requests = rows.toList())
        assertFalse(watch.added(state(false)), "nothing is known before the list answers")
        assertFalse(watch.added(state(true, held.copy(link = 3, state = "seated"))), "seated before the page opened: the page's own read has it")
        assertFalse(watch.added(state(true, held, held.copy(link = 3, state = "seated"))), "a request that waits adds nothing")
        assertFalse(watch.added(state(true, held.copy(state = "confirmed"), held.copy(link = 3, state = "seated"))), "approved is not yet added")
        assertTrue(watch.added(state(true, held.copy(state = "seated"), held.copy(link = 3, state = "seated"))), "seated: the device was added")
        assertFalse(watch.added(state(true, held.copy(state = "seated"), held.copy(link = 3, state = "seated"))), "and it is said once")
        assertEquals(setOf(7L), seatedRequests(state(true, held.copy(state = "seated"), held.copy(link = 9, state = "denied"))))
    }

    @Test
    fun the_new_device_is_listed_once_its_request_is_seated() {
        val devices = Devices(listOf(here))
        val owner = Owner(AddDeviceList(requests = listOf(held.copy(state = "confirmed"))))
        val approve = approving(owner)
        page(devices, owner, approve = approve) { scene ->
            assertFalse("identity_node_row_node-phone" in registered)
            val before = devices.ownedReads
            devices.nodes = listOf(here, phone)
            owner.listing = AddDeviceList(requests = listOf(held.copy(state = "seated")))
            runBlocking { approve.refreshNow() }
            settle(scene)
            assertTrue(devices.ownedReads > before, "the devices are read again when the request is seated")
            assertTrue("identity_node_row_node-phone" in registered, "the new device is in the list: ${registered.keys}")
        }
    }

    @Test
    fun a_node_that_lists_the_new_device_a_few_seconds_later_is_read_again_until_it_does() {
        // ciris-server 0.7.2, 2026-12-19: the request read `seated` and the owner's devices still listed one.
        val devices = Devices(listOf(here))
        val owner = Owner(AddDeviceList(requests = listOf(held.copy(state = "confirmed"))))
        val approve = approving(owner)
        page(devices, owner, approve = approve) { scene ->
            val before = devices.ownedReads
            devices.later = listOf(here, phone)
            devices.listedFromRead = before + 2
            devices.heldRead = before + 2
            owner.listing = AddDeviceList(requests = listOf(held.copy(state = "seated")))
            runBlocking { approve.refreshNow() }
            until(scene, "a read at once, and after its answer a second one") { devices.ownedReads == before + 2 }
            assertFalse("identity_node_row_node-phone" in registered, "the node does not list it yet")
            devices.answerHeld()
            until(scene, "the new device in the list") { "identity_node_row_node-phone" in registered }
            pass(scene, readAfterMs[2] + 600)
            assertEquals(before + 2, devices.ownedReads, "once it is listed the page stops asking")
        }
    }

    @Test
    fun a_node_that_never_lists_it_is_asked_a_bounded_number_of_times() {
        val devices = Devices(listOf(here))
        val owner = Owner(AddDeviceList(requests = listOf(held.copy(state = "confirmed"))))
        val approve = approving(owner)
        page(devices, owner, approve = approve) { scene ->
            val before = devices.ownedReads
            owner.listing = AddDeviceList(requests = listOf(held.copy(state = "seated")))
            runBlocking { approve.refreshNow() }
            until(scene, "the last read") { devices.ownedReads == before + readAfterMs.size }
            pass(scene, readAfterMs.max() + 600)
            assertEquals(before + readAfterMs.size, devices.ownedReads, "and none after it")
            assertEquals(listOf(0L, 3_000L, 8_000L), SEAT_READ_AFTER_MS, "what a person's app waits")
            assertTrue("identity_node_row_node-here" in registered, "the list is what the node said: ${registered.keys}")
        }
    }
}
