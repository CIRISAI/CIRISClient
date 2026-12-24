package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AddDeviceOwnerApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.federation.AddDeviceList
import ai.ciris.mobile.shared.models.federation.AddDeviceRow
import ai.ciris.mobile.shared.models.federation.CloseAddDeviceResponse
import ai.ciris.mobile.shared.models.federation.ConfirmAddDeviceResponse
import ai.ciris.mobile.shared.models.federation.DenyAddDeviceResponse
import ai.ciris.mobile.shared.models.federation.OpenAddDeviceResponse
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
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
 * **Adding a device, on the device the person already has** (CSD-094), from the owner's routes
 * (`/v1/self/add-device`, CIRISServer `e06b8e71`).
 *
 * The window gates NEW codes only: a row already held stays decidable after it closes. Confirm goes through
 * a sheet first; deny is one step. A failed read leaves no rows; a refused or unanswered decision keeps them.
 */
class ApproveDeviceViewModelTest {

    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private class OwnerNode : AddDeviceOwnerApi {
        val calls = mutableListOf<String>()
        var listing = AddDeviceList()
        var listAnswer: () -> AddDeviceList = { listing }
        var openAnswer: () -> Unit = {}
        var closeAnswer: () -> Unit = {}
        var confirmAnswer: (Long) -> Unit = {}
        var denyAnswer: (Long) -> Unit = {}
        /** The band on record for the person signed in here. Null = none can be asked for. */
        var ageAnswer: () -> String? = { null }

        override suspend fun open(seconds: Long?): OpenAddDeviceResponse {
            calls += "open:${seconds ?: "default"}"
            openAnswer()
            listing = listing.copy(open = true, windowSecsLeft = seconds ?: 600)
            return OpenAddDeviceResponse(open = true, windowSecs = seconds ?: 600, code = "code-held-in-memory", qrPayload = "qr-held-in-memory")
        }

        override suspend fun list(): AddDeviceList {
            calls += "list"
            return listAnswer()
        }

        override suspend fun close(): CloseAddDeviceResponse {
            calls += "close"
            closeAnswer()
            listing = listing.copy(open = false, windowSecsLeft = null)
            return CloseAddDeviceResponse(open = false)
        }

        override suspend fun confirm(link: Long): ConfirmAddDeviceResponse {
            calls += "confirm:$link"
            confirmAnswer(link)
            listing = listing.copy(requests = listing.requests.map { if (it.link == link) it.copy(state = "confirmed") else it })
            return ConfirmAddDeviceResponse(confirmed = true, link = link)
        }

        override suspend fun ageOnRecord(): String? { calls += "age"; return ageAnswer() }

        override suspend fun deny(link: Long): DenyAddDeviceResponse {
            calls += "deny:$link"
            denyAnswer(link)
            listing = listing.copy(requests = listing.requests.map { if (it.link == link) it.copy(state = "denied") else it })
            return DenyAddDeviceResponse(denied = true, link = link)
        }
    }

    private val held = AddDeviceRow(link = 7, digits = "482913", words = listOf("amber", "otter", "lantern"), shownSecsAgo = 20, state = "held")

    private var now = 1_000_000L

    private suspend fun ApproveDeviceViewModel.until(what: String, pred: (ApproveDeviceUiState) -> Boolean) =
        withContext(Dispatchers.Default) {
            try {
                withTimeout(10_000) { state.first(pred) }
            } catch (e: Exception) {
                throw AssertionError("never reached: $what (${state.value})", e)
            }
        }

    private fun vm(node: OwnerNode) = ApproveDeviceViewModel(node, clock = { now }).also { made += it }

    @Test
    fun openingTheWindowHoldsTheCodeAndReReadsTheList(): Unit = runBlocking {
        // csd-case: CSD-094 open_window=done
        val node = OwnerNode()
        val vm = vm(node)

        vm.open()

        val s = vm.until("open") { it.open && it.contactCode != null }
        assertEquals(listOf("open:default", "list"), node.calls)
        assertEquals(600L, s.windowSecsLeftAt(now))
        assertNotNull(s.qrPayload)
    }

    @Test
    fun aRefusedOpenKeepsTheListAndNamesTheId() = runBlocking {
        // csd-case: CSD-094 open_window=refused
        val node = OwnerNode().apply {
            listing = AddDeviceList(requests = listOf(held))
            openAnswer = { throw NodeRefusal(statusCode = 409, reasonId = "add_device.no_transport", detail = null) }
        }
        val vm = vm(node)
        vm.refreshNow()

        vm.open()

        val s = vm.until("refusal") { it.refusal != null }
        assertEquals("add_device.no_transport", s.refusal?.reasonId)
        assertEquals(listOf(held), s.requests, "a refused decision keeps the list")
        assertNull(s.contactCode)
    }

    @Test
    fun anOpenWithNoAnswerIsNotARefusalAndTheListSettlesIt() = runBlocking {
        // csd-case: CSD-094 open_window=failed
        val node = OwnerNode().apply { openAnswer = { throw RuntimeException("timeout") } }
        val vm = vm(node)

        vm.open()

        val s = vm.until("no answer") { it.outcome is DeviceRequestOutcome.NoAnswer }
        assertNull(s.refusal)
        assertEquals("open", (s.outcome as DeviceRequestOutcome.NoAnswer).act)
        assertTrue("list" in node.calls, "the read settles whether it happened")
    }

    @Test
    fun theListShowsEachCodeWithItsDigitsAndWords() = runBlocking {
        // csd-case: CSD-094 requests=ok
        // csd-case: CSD-094 requests.phase=held
        val node = OwnerNode().apply { listing = AddDeviceList(open = true, windowSecsLeft = 300, requests = listOf(held)) }
        val vm = vm(node)

        vm.refreshNow()

        val s = vm.state.value
        assertTrue(s.loaded)
        assertEquals("482913", s.requests.single().digits)
        assertEquals("amber otter lantern", s.requests.single().wordsText())
        assertEquals(300L, s.windowSecsLeftAt(now))
    }

    @Test
    fun everyRowStateIsKeptAsTheNodeNamedIt() = runBlocking {
        // csd-case: CSD-094 requests.phase=confirmed
        // csd-case: CSD-094 requests.phase=awaiting_voice
        // csd-case: CSD-094 requests.phase=seated
        // csd-case: CSD-094 requests.phase=denied
        // csd-case: CSD-094 requests.phase=expired
        // csd-case: CSD-094 requests.phase=gone
        // csd-case: CSD-094 requests.phase=failed
        val states = listOf("confirmed", "awaiting_voice", "seated", "denied", "expired", "gone", "failed")
        val rows = states.mapIndexed { i, st -> held.copy(link = 100L + i, state = st, reasonId = if (st == "failed") "add_device.owner_pen_unavailable" else null) }
        val node = OwnerNode().apply { listing = AddDeviceList(requests = rows) }
        val vm = vm(node)

        vm.refreshNow()

        assertEquals(states, vm.state.value.requests.map { it.state })
        assertEquals("add_device.owner_pen_unavailable", vm.state.value.requests.last().reasonId)
    }

    @Test
    fun afterTheWindowClosesAHeldCodeIsStillListedAndDecidable() = runBlocking {
        val node = OwnerNode().apply { listing = AddDeviceList(open = true, windowSecsLeft = 5, requests = listOf(held)) }
        val vm = vm(node)
        vm.refreshNow()
        now += 10_000
        assertNull(vm.state.value.windowSecsLeftAt(now), "the local countdown closes the window")
        node.listing = AddDeviceList(open = false, windowSecsLeft = null, requests = listOf(held))
        vm.refreshNow()

        vm.askApprove(vm.state.value.requests.single())
        vm.confirm()

        vm.until("confirmed") { it.outcome is DeviceRequestOutcome.Confirmed }
        assertTrue("confirm:7" in node.calls)
    }

    @Test
    fun closingTheWindowKeepsTheRowsAndLetsGoOfTheCode() = runBlocking {
        // csd-case: CSD-094 close_window=done
        // csd-case: CSD-094 result=closed
        val node = OwnerNode().apply { listing = AddDeviceList(requests = listOf(held)) }
        val vm = vm(node)
        vm.open()
        vm.until("open") { it.contactCode != null }

        vm.close()

        val s = vm.until("closed") { it.outcome == DeviceRequestOutcome.Closed && !it.open }
        assertNull(s.contactCode, "the code is let go once the node says the window is closed")
        assertEquals(listOf(held), s.requests)
    }

    @Test
    fun copyingTheCodeSaysSoAndTheLineGoesWithTheCode() = runBlocking {
        // CIRISClient#375: Copy is local; nothing reaches the node, and the line is about this code only.
        val node = OwnerNode().apply { listing = AddDeviceList(requests = listOf(held)) }
        val vm = vm(node)
        vm.codeCopied()
        assertNull(vm.state.value.codeLine, "no code on screen, nothing was copied")

        vm.open()
        vm.until("open") { it.contactCode != null }
        val before = node.calls.toList()
        vm.codeCopied()
        assertEquals(CodeLine.COPIED, vm.state.value.codeLine)
        assertEquals(before, node.calls, "a copy asks the node nothing")

        vm.refreshNow()
        assertEquals(CodeLine.COPIED, vm.state.value.codeLine, "the 3 s read keeps the line while the window is open")

        vm.close()
        val s = vm.until("closed") { !it.open && it.contactCode == null }
        assertNull(s.codeLine, "the line is let go with the code")
    }

    @Test
    fun aReissuedCodeStartsWithNoLine(): Unit = runBlocking {
        val node = OwnerNode()
        val vm = vm(node)
        vm.open()
        vm.until("open") { it.contactCode != null }
        vm.codeCopied()

        vm.open() // "Show the code again": the node issues the code anew
        val s = vm.until("re-issued") { !it.opening && node.calls.count { c -> c.startsWith("open") } == 2 }
        assertNull(s.codeLine, "what was said about the last code goes with it")
        assertNotNull(s.contactCode)
    }

    @Test
    fun aShareSheetThatDidNotOpenSaysCopyInstead() = runBlocking {
        val node = OwnerNode()
        val vm = vm(node)
        vm.open()
        vm.until("open") { it.contactCode != null }

        vm.codeShared(opened = false)
        assertEquals(CodeLine.SHARE_FAILED, vm.state.value.codeLine)

        vm.codeShared(opened = true)
        assertNull(vm.state.value.codeLine, "a sheet that opened speaks for itself")
    }

    @Test
    fun aRefusedCloseNamesTheIdAndAnUnansweredOneIsNotRefused() = runBlocking {
        // csd-case: CSD-094 close_window=refused
        // csd-case: CSD-094 close_window=failed
        val node = OwnerNode().apply { closeAnswer = { throw NodeRefusal(statusCode = 403, reasonId = "auth.owner_gate.not_owner", detail = null) } }
        val vm = vm(node)
        vm.close()
        assertEquals("auth.owner_gate.not_owner", vm.until("refused") { it.refusal != null }.refusal?.reasonId)

        node.closeAnswer = { throw RuntimeException("dropped") }
        vm.close()
        val s = vm.until("no answer") { it.outcome is DeviceRequestOutcome.NoAnswer }
        assertNull(s.refusal)
    }

    @Test
    fun confirmingNeedsTheSheetAndSendsOneConfirm() = runBlocking {
        // csd-case: CSD-094 result=confirmed
        // csd-case: CSD-094 approve=done
        val node = OwnerNode().apply { listing = AddDeviceList(open = true, windowSecsLeft = 100, requests = listOf(held)) }
        val vm = vm(node)
        vm.refreshNow()

        vm.askApprove(held)
        assertEquals(held, vm.state.value.confirming?.row)
        assertFalse(node.calls.any { it.startsWith("confirm") }, "nothing is sent until the sheet is confirmed")
        vm.confirm()

        val s = vm.until("confirmed") { it.outcome is DeviceRequestOutcome.Confirmed }
        assertEquals(1, node.calls.count { it == "confirm:7" })
        assertNull(s.confirming)
        assertEquals("confirmed", s.requests.single().state, "the row says where it stands, never 'added' here")
    }

    /** The confirm makes this person the new device's owner, so their own age on record is read first (CC 3.2, CIRISClient#684). */
    @Test
    fun aPersonRecordedAsUnderEighteenApprovesNothingAndIsToldWhy() = runBlocking {
        for (band in MINOR_BANDS) {
            val node = OwnerNode().apply {
                listing = AddDeviceList(open = true, windowSecsLeft = 100, requests = listOf(held))
                ageAnswer = { band }
            }
            val vm = vm(node)
            vm.refreshNow()
            vm.askApprove(held)
            vm.confirm()

            val s = vm.until("refused") { it.refusal != null && it.working == null }
            assertEquals(ApproveDeviceViewModel.ADULT_REQUIRED, s.refusal?.reasonId)
            assertNull(s.outcome)
            assertEquals(listOf("list", "age"), node.calls, "$band: nothing is sent")
            assertEquals(listOf(held), s.requests, "$band: the code stays, for the person to deny")

            vm.deny(held)
            assertNull(vm.until("denied") { it.outcome is DeviceRequestOutcome.Denied }.refusal, "$band: turning it down is not asked about")
        }
    }

    @Test
    fun anAdultAndAnAgeThatIsNotKnownSendTheConfirmOnce() = runBlocking {
        val ages = mapOf<String, () -> String?>(
            "an adult" to { "adult" }, "none on record" to { "unknown" }, "none to ask for" to { null },
            "no answer" to { throw RuntimeException("timeout") },
            "refused" to { throw NodeRefusal(statusCode = 401, reasonId = "auth.not_signed_in", detail = null) },
        )
        for ((case, age) in ages) {
            val node = OwnerNode().apply {
                listing = AddDeviceList(open = true, windowSecsLeft = 100, requests = listOf(held))
                ageAnswer = age
            }
            val vm = vm(node)
            vm.refreshNow()
            vm.askApprove(held)
            vm.confirm()
            val s = vm.until("confirmed") { it.outcome is DeviceRequestOutcome.Confirmed && it.working == null }
            assertNull(s.refusal, case)
            assertEquals(listOf("list", "age", "confirm:7", "list"), node.calls, "$case: read once, then sent once")
        }
    }

    @Test
    fun aRowThatIsNotHeldCannotBeConfirmedOrDenied() = runBlocking {
        val node = OwnerNode()
        val vm = vm(node)
        vm.askApprove(held.copy(state = "confirmed"))
        vm.deny(held.copy(state = "seated"))
        assertNull(vm.state.value.confirming)
        assertTrue(node.calls.isEmpty())
    }

    @Test
    fun aRefusedConfirmNamesEveryIdAndKeepsTheList() = runBlocking {
        // csd-case: CSD-094 approve=refused
        // csd-case: CSD-094 result=refused
        // csd-case: CSD-094 result=refused:add_device.request_unknown
        // csd-case: CSD-094 result=refused:add_device.not_waiting
        // csd-case: CSD-094 result=refused:add_device.delegated_session
        // csd-case: CSD-094 result=refused:add_device.owner_pen_unavailable
        // csd-case: CSD-094 result=refused:add_device.no_transport
        // csd-case: CSD-094 result=refused:add_device.malformed_code
        // csd-case: CSD-094 result=refused:auth.owner_gate.invalid_session
        // csd-case: CSD-094 result=refused:auth.owner_gate.not_owner
        // csd-case: CSD-094 result=refused:auth.owner_gate.node_unowned
        val ids = listOf(
            "add_device.request_unknown", "add_device.not_waiting", "add_device.delegated_session",
            "add_device.owner_pen_unavailable", "add_device.no_transport", "add_device.malformed_code",
            "auth.owner_gate.invalid_session", "auth.owner_gate.not_owner", "auth.owner_gate.node_unowned",
        )
        for (id in ids) {
            val node = OwnerNode().apply {
                listing = AddDeviceList(open = true, windowSecsLeft = 100, requests = listOf(held))
                confirmAnswer = { throw NodeRefusal(statusCode = 409, reasonId = id, detail = null) }
            }
            val vm = vm(node)
            vm.refreshNow()
            vm.askApprove(held)
            vm.confirm()
            val s = vm.until("refused $id") { it.refusal != null && it.working == null }
            assertEquals(id, s.refusal?.reasonId)
            assertEquals(listOf(held.copy(state = "held")), s.requests.map { it.copy(state = "held") }, "the list is kept")
        }
    }

    @Test
    fun aConfirmWithNoAnswerIsNotRefusedAndTheListShowsWhereItStands() = runBlocking {
        // csd-case: CSD-094 approve=failed
        // csd-case: CSD-094 result=no_answer
        val node = OwnerNode().apply {
            listing = AddDeviceList(open = true, windowSecsLeft = 100, requests = listOf(held))
            confirmAnswer = { throw RuntimeException("timeout") }
        }
        val vm = vm(node)
        vm.refreshNow()
        vm.askApprove(held)
        vm.confirm()

        val s = vm.until("no answer") { it.outcome is DeviceRequestOutcome.NoAnswer }
        assertNull(s.refusal)
        assertTrue(node.calls.last() == "list", "re-read after the lost answer")
    }

    @Test
    fun aBareStatusWithNoReasonIdIsNoAnswerNotARefusal() = runBlocking {
        val node = OwnerNode().apply {
            listing = AddDeviceList(requests = listOf(held))
            denyAnswer = { throw NodeRefusal(statusCode = 404, reasonId = null, detail = null) }
        }
        val vm = vm(node)
        vm.refreshNow()
        vm.deny(held)
        val s = vm.until("no answer") { it.outcome is DeviceRequestOutcome.NoAnswer }
        assertNull(s.refusal)
    }

    @Test
    fun denyIsOneStepAndWritesNoConfirm() = runBlocking {
        // csd-case: CSD-094 result=denied
        // csd-case: CSD-094 deny=done
        val node = OwnerNode().apply { listing = AddDeviceList(requests = listOf(held)) }
        val vm = vm(node)
        vm.refreshNow()

        vm.deny(held)

        val s = vm.until("denied") { it.outcome is DeviceRequestOutcome.Denied }
        assertNull(s.confirming)
        assertEquals(listOf("list", "deny:7", "list"), node.calls)
    }

    @Test
    fun aRefusedDenyNamesTheId(): Unit = runBlocking {
        // csd-case: CSD-094 deny=refused
        // csd-case: CSD-094 deny=failed
        val node = OwnerNode().apply {
            listing = AddDeviceList(requests = listOf(held))
            denyAnswer = { throw NodeRefusal(statusCode = 404, reasonId = "add_device.request_unknown", detail = null) }
        }
        val vm = vm(node)
        vm.refreshNow()
        vm.deny(held)
        assertEquals("add_device.request_unknown", vm.until("refused") { it.refusal != null }.refusal?.reasonId)

        node.denyAnswer = { throw RuntimeException("dropped") }
        vm.deny(held)
        vm.until("no answer") { it.outcome is DeviceRequestOutcome.NoAnswer }
    }

    @Test
    fun aFailedReadLeavesNoRowsAndNoWindowLine() = runBlocking {
        // csd-case: CSD-094 requests=failed
        // csd-case: CSD-094 requests.kind=listed
        val node = OwnerNode().apply { listing = AddDeviceList(open = true, windowSecsLeft = 100, requests = listOf(held)) }
        val vm = vm(node)
        vm.refreshNow()
        assertEquals(1, vm.state.value.requests.size)

        node.listAnswer = { throw NodeRefusal(statusCode = 404, reasonId = null, detail = null) }
        vm.refreshNow()

        val s = vm.state.value
        assertTrue(s.listFailed)
        assertTrue(s.requests.isEmpty())
        assertFalse(s.open)
        assertNull(s.windowSecsLeftAt(now))
    }

    @Test
    fun aRefusedReadIsDrawnByItsId() = runBlocking {
        // csd-case: CSD-094 requests.kind=refused
        val node = OwnerNode().apply { listAnswer = { throw NodeRefusal(statusCode = 403, reasonId = "auth.owner_gate.node_unowned", detail = null) } }
        val vm = vm(node)
        vm.refreshNow()
        assertFalse(vm.state.value.listFailed)
        assertEquals("auth.owner_gate.node_unowned", vm.state.value.listRefusal?.reasonId)
    }

    @Test
    fun aPollKeepsTheRowsAndTheOpenSheetWhileTheHeldRowIsStillThere() = runBlocking {
        val node = OwnerNode().apply { listing = AddDeviceList(open = true, windowSecsLeft = 100, requests = listOf(held)) }
        val vm = vm(node)
        vm.refreshNow()
        vm.askApprove(held)
        vm.refreshNow()
        assertNotNull(vm.state.value.confirming)
        node.listing = AddDeviceList(requests = listOf(held.copy(state = "expired")))
        vm.refreshNow()
        assertNull(vm.state.value.confirming, "a sheet for a row no longer held has nothing to confirm")
    }

    @Test
    fun shownAgoIsTheNodesNumberAgedLocally(): Unit = runBlocking {
        val node = OwnerNode().apply { listing = AddDeviceList(requests = listOf(held)) }
        val vm = vm(node)
        vm.refreshNow()
        now += 30_000
        assertEquals(50L, vm.state.value.shownSecsAgoAt(held, now))
        assertIs<ApproveDeviceUiState>(vm.state.value)
    }
}
