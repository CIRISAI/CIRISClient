package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.platform.util.DecodedNodeCode
import ai.ciris.mobile.shared.platform.util.NodeCodeCodec
import ai.ciris.mobile.shared.ui.screens.ClaimNodeScreen
import ai.ciris.mobile.shared.ui.screens.TaggedPage
import androidx.lifecycle.ViewModel
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * **A claim that got no answer is not a refused claim** (CSD-085, CIRISClient#680): this device's own list is read once
 * and the page says what it holds, and the claim is not sent again. The page is drawn and pressed, and every request
 * goes over a socket.
 */
@OptIn(ExperimentalCoroutinesApi::class, ExperimentalEncodingApi::class)
class ClaimWithoutAnAnswerTest {

    private var savedNodeUrl = CIRISApiClient.LOCAL_NODE_URL
    private val made = mutableListOf<ViewModel>()
    private val threads = Executors.newCachedThreadPool()
    private lateinit var server: HttpServer
    private lateinit var url: String
    private lateinit var code: String

    private val asked = CopyOnWriteArrayList<String>()
    /** What the claim is answered with; null closes the connection without a word. */
    @Volatile private var claim: Pair<Int, String>? = null
    @Volatile private var owned: Pair<Int, String> = 200 to listing()
    /** The device's own node says nothing until this opens. */
    @Volatile private var signer = CountDownLatch(0)

    private fun listing(vararg others: String) =
        (listOf("""{"key_id":"this-device","is_self":true}""") + others.map { """{"key_id":"$it","is_self":false}""" })
            .joinToString(",", prefix = """{"owner":"mira","nodes":[""", postfix = "]}")

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        savedNodeUrl = CIRISApiClient.LOCAL_NODE_URL
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            executor = threads
            createContext("/") { ex ->
                val what = "${ex.requestMethod} ${ex.requestURI.path}"
                asked += what
                ex.requestBody.readBytes()
                val answer: Pair<Int, String>? = when (what) {
                    "GET /v1/identity" -> { signer.await(20, TimeUnit.SECONDS); 200 to "{}" }
                    "GET /v1/setup/status" -> 200 to """{"data":{"setup_required":false}}"""
                    "GET /v1/federation/node-code" -> 200 to """{"data":{"code":"$code","qr_payload":"$code","key_id":"$TARGET"}}"""
                    "GET /v1/setup/owned-nodes" -> owned
                    "POST /v1/setup/claim-remote" -> claim
                    else -> 404 to ""
                }
                if (answer != null) {
                    val bytes = answer.second.toByteArray()
                    ex.sendResponseHeaders(answer.first, if (bytes.isEmpty()) -1 else bytes.size.toLong())
                    if (bytes.isNotEmpty()) ex.responseBody.use { it.write(bytes) }
                }
                ex.close()
            }
            start()
        }
        url = "http://127.0.0.1:${server.address.port}"
        code = NodeCodeCodec.encode(DecodedNodeCode(keyId = TARGET, pubkeyEd25519Base64 = Base64.encode(ByteArray(32) { 7 }), transportHint = url, aliasHint = "Study"))
        CIRISApiClient.setLocalNodeUrl(url)
    }

    @AfterTest
    fun tearDown() {
        signer.countDown()
        CIRISApiClient.setLocalNodeUrl(savedNodeUrl)
        stopViewModels(made)
        server.stop(0)
        threads.shutdownNow()
        Dispatchers.resetMain()
    }

    /** With the list it reads when it is made already answered: the reads counted here are the claim's. */
    private fun viewModel() = NodeSwitcherViewModel(CIRISApiClient(url, null), ageBandReader = { "adult" }).also { vm ->
        made += vm
        runBlocking { withTimeout(60_000) { vm.ownedNodesRead.first { it != null } } }
    }

    private fun count(what: String) = asked.count { it == what }

    private fun <T> page(vm: NodeSwitcherViewModel = viewModel(), read: TaggedPage.() -> T): T =
        TaggedPage.of(content = { ClaimNodeScreen(viewModel = vm, onBack = {}) }, read = read)

    private fun TaggedPage.fillIn() {
        type("input_claim_node_code", code)
        type("input_claim_node_pin", "1234-5678")
    }

    /** The page says where Claim goes, and has no Claim for an address the app doesn't connect to. */
    @Test
    fun theCodeSaysWhereItLeadsBeforeTheClaim() = page {
        type("input_claim_node_code", code)
        until("where it leads") { "txt_claim_node_code_leads" in this }
        until("the button") { "btn_claim_node_submit" in this }
        type("input_claim_node_code", NodeCodeCodec.encode(DecodedNodeCode(keyId = TARGET, pubkeyEd25519Base64 = Base64.encode(ByteArray(32) { 7 }), transportHint = "http://far.example:4243")))
        until("no Claim there") { "btn_claim_node_submit" !in this && "txt_claim_node_code_leads" in this }
        assertTrue(asked.none { "node-code" in it }, "$asked")
    }

    /** Fill in, press Claim, and draw until the page has said what came of it. */
    private fun TaggedPage.claimIt(vm: NodeSwitcherViewModel) {
        fillIn()
        until("a device that can sign") { canPress("btn_claim_node_submit") }
        asked.clear()
        press("btn_claim_node_submit")
        untilSaid(vm)
    }

    private fun TaggedPage.untilSaid(vm: NodeSwitcherViewModel) = until("what came of the claim") {
        val now = vm.bootstrap.value
        !now.inProgress && !now.claimInProgress && now.claimNoAnswer != ClaimAfterNoAnswer.READING && "txt_claim_node_claim_error" in this
    }

    /** What the page says after a claim that wasn't answered, with the owner's list answering [list]. */
    private fun said(list: Pair<Int, String>, answer: Pair<Int, String>? = null): String? {
        claim = answer
        val vm = viewModel()
        owned = list
        return page(vm) {
            claimIt(vm)
            assertEquals(1, count("POST /v1/setup/claim-remote"), "the claim leaves this device once: $asked")
            assertEquals(1, count("GET /v1/setup/owned-nodes"), "and its list is read once: $asked")
            assertFalse("btn_claim_node_another" in this, "nothing says it is claimed but the list")
            tags["txt_claim_node_claim_error"]
        }
    }

    // csd-case: CSD-085 claim=failed
    // csd-case: CSD-085 claim_result=failed
    // csd-case: CSD-085 owned=ok
    @Test
    fun aLostAnswerSaysWhatThisDevicesOwnListHolds() {
        assertEquals("mobile.claim_node_no_answer_yours", said(200 to listing(TARGET)))
        assertEquals("mobile.claim_node_no_answer_not_listed", said(200 to listing("another-device")))
        assertEquals("mobile.claim_node_no_answer_not_listed", said(200 to """{"owner":null,"nodes":[]}"""))
    }

    // csd-case: CSD-085 claim=failed
    // csd-case: CSD-085 owned=failed
    @Test
    fun aListThatCannotBeReadEitherIsNotKnown() {
        assertEquals("mobile.claim_node_no_answer_not_known", said(503 to ""))
        assertEquals("mobile.claim_node_no_answer_not_known", said(403 to """{"error":"loopback only","reason_id":"auth.loopback_only"}"""))
    }

    /** A 5xx that names no reason says no more than silence; one that names it, and every 4xx, is a no. */
    @Test
    fun aServerErrorWithoutAReasonIsNoAnswerAndOneWithAReasonIsARefusal() {
        assertEquals("mobile.claim_node_no_answer_yours", said(200 to listing(TARGET), answer = 502 to "<html>Bad Gateway</html>"))

        fun refused(status: Int, body: String): String? {
            claim = status to body
            val vm = viewModel()
            return page(vm) { claimIt(vm); assertEquals(0, count("GET /v1/setup/owned-nodes"), "a no needs no list"); tags["txt_claim_node_claim_error"] }
        }
        // The code named no address, so nothing was sent.
        assertEquals("claim.target_unreachable", refused(400, """{"error":"english","reason_id":"claim.no_route"}"""))
        assertEquals("claim.node_code_invalid", refused(400, """{"error":"english","reason_id":"claim.node_code_invalid"}"""))
        assertEquals("mobile.claim_node_err_already_claimed", refused(409, """{"error":"english","reason_id":"auth.claim.already_claimed"}"""))
    }

    /**
     * This device answers [LOST] too when the other one took the claim and its answer was lost between the two (CIRISServer
     * 0.7.8, `src/claim_remote.rs`): what it says stands, with what the list holds beside it.
     */
    // csd-case: CSD-085 claim=failed
    // csd-case: CSD-085 claim_result=failed
    @Test
    fun anotherDeviceThatWasNotReachedMayHaveTakenTheClaimAllTheSame() {
        assertEquals("claim.target_unreachable mobile.claim_node_no_answer_not_listed", said(200 to listing("another-device"), answer = LOST))
        assertEquals("claim.target_unreachable mobile.claim_node_no_answer_not_known", said(503 to "", answer = LOST))
        assertEquals("mobile.claim_node_no_answer_yours", said(200 to listing(TARGET), answer = LOST), "it is theirs: nothing to try again")
    }

    /** After a claim that got no answer, "it has an owner" can mean this person, and the page doesn't leave them with somebody else. */
    @Test
    fun anOwnerFoundAfterALostAnswerMayBeThisPerson() {
        for (first in listOf(null, LOST)) {
            claim = first
            val vm = viewModel()
            page(vm) {
                claimIt(vm)
                claim = 409 to """{"error":"english","reason_id":"auth.claim.already_claimed"}"""
                claimIt(vm)
                assertEquals("mobile.claim_node_err_already_claimed mobile.claim_node_no_answer_not_known", tags["txt_claim_node_claim_error"])
                assertEquals(1, count("POST /v1/setup/claim-remote"), "one press, one claim: $asked")
            }
        }
    }

    /** A second press at the same device leaves the phase and the device as they were: it claims all the same, and once. */
    @Test
    fun aSecondPressClaimsWhenTheDeviceIsReachedBeforeTheNextFrame() {
        claim = 409 to """{"error":"english","reason_id":"auth.claim.pin_invalid"}"""
        val vm = viewModel()
        page(vm) {
            claimIt(vm)
            asked.clear()
            assertTrue(TestAutomation.triggerClick("btn_claim_node_submit"))
            // No frame is drawn until the device stands pinned again.
            repeat(1200) { if (vm.bootstrap.value.phase != BootstrapPhase.PINNED) Thread.sleep(50) }
            assertEquals(BootstrapPhase.PINNED, vm.bootstrap.value.phase, vm.bootstrap.value.error)
            // The page still says what came of the first claim: the second one is waited for by its request.
            until("the press is not lost") { count("POST /v1/setup/claim-remote") > 0 }
            untilSaid(vm)
            assertEquals(1, count("POST /v1/setup/claim-remote"), "the press is not lost, and claims once: $asked")
            assertEquals("mobile.claim_node_err_pin_rejected", tags["txt_claim_node_claim_error"])
        }
    }

    // csd-case: CSD-085 signer=ok
    @Test
    fun claimIsOffUntilThisDeviceCanSignAndUntilBothFieldsAreFilledAndSaysWhy() {
        signer = CountDownLatch(1)
        page {
            fillIn()
            assertFalse(canPress("btn_claim_node_submit"), "the device's own node hasn't said that it can sign")
            until("why Claim is off") { "btn_claim_node_submit__reason" in this }
            assertEquals("mobile.state_loading", tags["btn_claim_node_submit__reason"])
            assertFalse("card_claim_no_signer" in this, "it hasn't said no either")
            signer.countDown()
            until("a device that can sign") { canPress("btn_claim_node_submit") }
            assertFalse("btn_claim_node_submit__reason" in this)
            type("input_claim_node_pin", " ")
            assertFalse(canPress("btn_claim_node_submit"))
            assertEquals("mobile.claim_node_needs_code_and_pin", tags["btn_claim_node_submit__reason"])
        }
        assertEquals(0, count("POST /v1/setup/claim-remote"))
    }

    // csd-case: CSD-085 signer=failed
    @Test
    fun withoutTheDevicesOwnNodeClaimIsOffAndTheCardSaysWhy() {
        CIRISApiClient.setLocalNodeUrl("http://127.0.0.1:1")
        page {
            fillIn()
            until("the card that says so") { "card_claim_no_signer" in this }
            assertFalse(canPress("btn_claim_node_submit"))
            assertFalse("btn_claim_node_submit__reason" in this, "the card says it once")
        }
    }

    @Test
    fun theNextOpeningStartsAfreshAndClaimsNothing() {
        val vm = viewModel()
        owned = 200 to listing("another-device")
        page(vm) { claimIt(vm); assertEquals("mobile.claim_node_no_answer_not_listed", tags["txt_claim_node_claim_error"]) }
        page(vm) { assertFalse("txt_claim_node_claim_error" in this, "the last visit's outcome is put away: ${tags["txt_claim_node_claim_error"]}") }
        // Another page connected to a device by its code: it stands pinned, and nobody pressed Claim.
        vm.connectByNodeCode(code)
        repeat(1200) { if (vm.bootstrap.value.phase != BootstrapPhase.PINNED) Thread.sleep(50) }
        assertEquals(BootstrapPhase.PINNED, vm.bootstrap.value.phase, vm.bootstrap.value.error)
        asked.clear()
        page(vm) {
            until("a device that can sign") { vm.localSignerReady.value == true }
            assertEquals(NodeBootstrapState(), vm.bootstrap.value, "the page starts afresh, and nothing went on by itself")
            assertFalse("txt_claim_node_claim_error" in this)
        }
        assertEquals(0, count("POST /v1/setup/claim-remote"), "$asked")
    }

    private companion object {
        const val TARGET = "study-device"
        val LOST = 502 to """{"error":"claim-remote failed: english","reason_id":"claim.target_unreachable"}"""
    }
}
