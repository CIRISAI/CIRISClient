package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.models.ClaimFailure
import ai.ciris.mobile.shared.models.NodeProfile
import ai.ciris.mobile.shared.models.OwnedNodeClaim
import ai.ciris.mobile.shared.ui.primitives.ApplyStatus
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.AgeAnswer
import ai.ciris.mobile.shared.viewmodels.ApplyItem
import ai.ciris.mobile.shared.viewmodels.ApplyPhase
import ai.ciris.mobile.shared.viewmodels.ApplyState
import ai.ciris.mobile.shared.viewmodels.ClientSetupNode
import ai.ciris.mobile.shared.viewmodels.ItemOutcome
import ai.ciris.mobile.shared.viewmodels.NodeSwitcherViewModel
import ai.ciris.mobile.shared.viewmodels.RecordingAddDevice
import ai.ciris.mobile.shared.viewmodels.RecordingOptions
import ai.ciris.mobile.shared.viewmodels.RecordingSetupNode
import ai.ciris.mobile.shared.viewmodels.SetupApplyRunner
import ai.ciris.mobile.shared.viewmodels.SetupNode
import ai.ciris.mobile.shared.viewmodels.SetupViewModel
import ai.ciris.mobile.shared.viewmodels.SignInChoice
import ai.ciris.mobile.shared.viewmodels.FakeCIRISApiClientForBilling
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.lifecycle.ViewModel
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **A refused claim is said, not drawn as "no answer"** (CIRISClient#642). The claim and the owner question go through
 * the real [CIRISApiClient] to a real socket, from both places a claim is sent: first run's Apply (this device,
 * CSD-147) and Claim a node (another device, CSD-085). A fake that throws the right type hid the fault once.
 */
class ClaimRefusalWireTest {

    private var savedNodeUrl = CIRISApiClient.LOCAL_NODE_URL
    private var savedWords = LocalizationHelper.getManager()
    private val viewModels = mutableListOf<ViewModel>()
    private val servers = mutableListOf<HttpServer>()

    @BeforeTest fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        savedNodeUrl = CIRISApiClient.LOCAL_NODE_URL
        savedWords = LocalizationHelper.getManager()
        LocalizationHelper.setManager(FirstRunKit.english)
    }

    @AfterTest fun tearDown() {
        stopViewModels(viewModels)
        servers.forEach { it.stop(0) }
        CIRISApiClient.setLocalNodeUrl(savedNodeUrl)
        LocalizationHelper.setManager(savedWords)
        Dispatchers.resetMain()
    }

    /** What `GET /v1/setup/owned-nodes` says: nobody owns this device, somebody does, or no usable answer. */
    private enum class Owner { NOBODY, SOMEBODY, NO_ANSWER, ROUTE_ABSENT }

    private val asked = CopyOnWriteArrayList<String>()

    private fun serve(status: Int, body: String, owner: Owner): String {
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex ->
                ex.requestBody.use { it.readBytes() }
                val call = "${ex.requestMethod} ${ex.requestURI.path}"
                asked += call
                val (code, out) = when (call) {
                    "POST /v1/setup/claim-remote" -> status to body
                    "GET /v1/setup/owned-nodes" -> when (owner) {
                        Owner.NOBODY -> 200 to """{"owner":null,"nodes":[]}"""
                        Owner.SOMEBODY -> 200 to """{"owner":"k-owner","nodes":[]}"""
                        Owner.NO_ANSWER -> 500 to ""
                        Owner.ROUTE_ABSENT -> 404 to ""
                    }
                    "GET /v1/setup/status" -> 200 to """{"data":{"setup_required":true}}"""
                    else -> 404 to ""
                }
                val bytes = out.toByteArray()
                ex.sendResponseHeaders(code, if (bytes.isEmpty()) -1 else bytes.size.toLong())
                if (bytes.isNotEmpty()) ex.responseBody.use { it.write(bytes) }
                ex.close()
            }
            start()
        }
        servers += s
        return "http://127.0.0.1:${s.address.port}"
    }

    private fun named(id: String, english: String = "english for it") = """{"error":"$english","reason_id":"$id"}"""

    /** Everything recorded but the claim and the owner question, which go over the wire. */
    private class WireClaim(rest: RecordingSetupNode, private val wire: ClientSetupNode) : SetupNode by rest {
        override suspend fun ownerProbe() = wire.ownerProbe()
        override suspend fun claim(
            nodeCode: String, claimPin: String, cohortScope: String, ownerUsername: String?, ownerPassword: String?,
            ownerOauthProvider: String?, ownerOauthSubject: String?,
        ) = wire.claim(nodeCode, claimPin, cohortScope, ownerUsername, ownerPassword, ownerOauthProvider, ownerOauthSubject)
    }

    /** How Apply ended, and the claim line's reason as the screen words it. */
    private fun applyAt(url: String): Pair<ApplyState, String> {
        CIRISApiClient.setLocalNodeUrl(url)
        val vm = SetupViewModel(
            FakeCIRISApiClientForBilling(), hasAgent = false,
            nodeOverride = WireClaim(RecordingSetupNode(), ClientSetupNode(CIRISApiClient(url, null))),
            addDeviceApiOverride = RecordingAddDevice().also {
                it.statusAnswer = { ai.ciris.mobile.shared.models.federation.AddDeviceProgress(state = "idle") }
            },
            setupOptionsOverride = RecordingOptions(), deviceStore = { _, _ -> },
            signInAlwaysRequired = false, nativeProviderSignIn = false, itemTimeoutMs = 20_000,
        ).also { viewModels += it }
        vm.useLocalSignIn()
        vm.setName("Grace Hopper")
        vm.setAge(AgeAnswer.ADULT)
        vm.edit { it.copy(signIn = SignInChoice.Local("grace", "correct-horse", "correct-horse")) }
        vm.goTo(ai.ciris.mobile.shared.viewmodels.WizardStep.REVIEW)
        assertTrue(vm.apply(claimPin = { "PIN-1234" }))
        val s = runBlocking {
            withTimeout(30_000) { vm.state.first { it.apply.phase != ApplyPhase.RUNNING && it.apply.phase != ApplyPhase.NOT_STARTED } }
        }
        var drawn: ApplyStatus? = null
        FirstRunKit.Scene(100, 100, 1f) {
            FirstRunKit.Themed { drawn = applyStatus(ApplyItem.CLAIM, s.apply.outcome(ApplyItem.CLAIM), s) }
        }.use { it.frames(3) }
        return s.apply to (drawn as ApplyStatus.Failed).reason
    }

    private fun check(url: String, outcome: ItemOutcome, words: String, phase: ApplyPhase = ApplyPhase.STOPPED): ApplyState {
        val (a, said) = applyAt(url)
        assertEquals(outcome, a.outcome(ApplyItem.CLAIM))
        assertEquals(words, said)
        assertEquals(phase, a.phase)
        return a
    }

    // csd-case: CSD-147 claim=refused @CSD-083(mode=node)
    // csd-case: CSD-147 claim_result=refused @CSD-083(mode=node)
    // csd-case: CSD-147 owner_probe=ok @CSD-083(mode=node)
    @Test
    fun a5xxWithAReasonSaysTheReasonAboutThisDevice() {
        check(
            serve(500, named("claim.binding_unsigned"), Owner.NOBODY),
            ItemOutcome.Failed("claim.binding_unsigned", retryable = true),
            "This device couldn't sign the claim with your CIRIS ID, so nothing was claimed. Wait a minute, then try again.",
        )
        assertTrue("GET /v1/setup/owned-nodes" in asked, "who owns the device is asked first: $asked")
    }

    @Test
    fun aFinal4xxSaysSoAndOffersNoTryAgain() {
        for (status in listOf(409, 401)) check(
            serve(status, named("auth.claim.pin_invalid"), Owner.NOBODY),
            ItemOutcome.Refused("auth.claim.pin_invalid", status, retryable = false),
            "This device didn't accept its own claim PIN, so nothing was claimed. Close CIRIS, open it again, then try again.",
        )
    }

    @Test
    fun aRefusalOnADeviceThatHasAnOwnerEndsOnTheOwnersSignIn() {
        // By id, and as a device with an owner answers a claim that carries no session: an error with no id.
        for ((status, body) in listOf(409 to named("auth.claim.already_claimed"), 401 to """{"error":"missing session"}""", 500 to named("claim.binding_unsigned"))) {
            val a = check(
                serve(status, body, Owner.SOMEBODY),
                ItemOutcome.Refused(OwnedNodeClaim.ALREADY_CLAIMED, retryable = false),
                "This device is already claimed, so there is no claim PIN to read. Sign in as its owner to continue.",
                ApplyPhase.OWNER_SIGN_IN,
            )
            assertEquals(OwnedNodeClaim.ALREADY_CLAIMED, a.ownerSignIn)
        }
    }

    @Test
    fun a5xxWithNoReasonIsNotARefusalAndA4xxIs() {
        val html = "<html><body>502 Bad Gateway</body></html>"
        check(
            serve(502, html, Owner.NOBODY),
            ItemOutcome.Failed(SetupApplyRunner.CLAIM_DID_NOT_LAND, retryable = true),
            "This device still has no owner, so the claim didn't happen. Try again.",
        )
        // Nothing says whether it landed: not known, and no Try again.
        check(serve(502, html, Owner.NO_ANSWER), ItemOutcome.Failed(SetupViewModel.CLAIM_NOT_KNOWN, retryable = false), NOT_KNOWN)
        check(serve(400, html, Owner.NOBODY), ItemOutcome.Refused("http.400", 400, retryable = true), "This was refused.")
    }

    // csd-case: CSD-147 claim=failed @CSD-083(mode=node)
    // csd-case: CSD-147 claim_result=failed @CSD-083(mode=node)
    // csd-case: CSD-147 owner_probe=failed @CSD-083(mode=node)
    @Test
    fun aClosedPortIsNoAnswerAsBefore() {
        check(
            CLOSED, ItemOutcome.Failed(SetupViewModel.CLAIM_NOT_KNOWN, retryable = false),
            NOT_KNOWN,
        )
    }

    // csd-case: CSD-147 owner_probe=failed @CSD-083(mode=node)
    @Test
    fun anOwnerQuestionNobodyCanAnswerLeavesTheRefusalSaid() {
        for (owner in listOf(Owner.NO_ANSWER, Owner.ROUTE_ABSENT)) {
            check(
                serve(409, named("auth.claim.pin_invalid"), owner),
                ItemOutcome.Refused("auth.claim.pin_invalid", 409, retryable = false),
                "This device didn't accept its own claim PIN, so nothing was claimed. Close CIRIS, open it again, then try again.",
            )
            check(
                serve(502, named("claim.target_unreachable"), owner),
                ItemOutcome.Failed("claim.target_unreachable", retryable = true),
                "This device couldn't reach its own address to finish the claim. Wait a minute, then try again.",
            )
        }
    }

    @Test
    fun anIdWithASentenceInTheBundleIsDrawnWithNoCodeForItAndAnUnknownOneNeverSaysNoAnswer() {
        check(
            serve(500, named("claim.signer_unavailable"), Owner.NOBODY),
            ItemOutcome.Failed("claim.signer_unavailable", retryable = true),
            "Your identity couldn't be opened to sign the claim.",
        )
        for (status in listOf(503, 409)) assertEquals("This was refused.", applyAt(serve(status, named("claim.not_in_any_bundle"), Owner.NOBODY)).second)
    }

    // ── Claim a node: the other device (CSD-085) ─────────────────────────────────────────────

    private fun claimAnother(url: String): ai.ciris.mobile.shared.viewmodels.NodeBootstrapState {
        CIRISApiClient.setLocalNodeUrl(url)
        val vm = NodeSwitcherViewModel(CIRISApiClient(url, null), ageBandReader = { "adult" }).also { viewModels += it }
        val target = NodeProfile(id = "n1", name = "n1", baseUrl = CLOSED, pinnedKeyId = "k", pinnedPubkeyBase64 = "AAAA")
        runBlocking { vm.sendClaim(target, "CIRIS-V1-CODE", "1234-5678", "self") }
        assertFalse(vm.bootstrap.value.claimInProgress)
        assertNull(vm.bootstrap.value.claimedRole)
        return vm.bootstrap.value
    }

    // csd-case: CSD-085 claim=refused
    // csd-case: CSD-085 claim_result=refused
    @Test
    fun claimingAnotherDeviceTellsTheSameOutcomesApart() {
        fun failure(status: Int, body: String) = claimAnother(serve(status, body, Owner.NOBODY)).claimFailure
        val long = "x".repeat(400)
        assertEquals(ClaimFailure.PIN_REJECTED, failure(409, named("auth.claim.pin_invalid")))
        assertEquals(ClaimFailure.PIN_REJECTED, failure(409, named("auth.claim.pin_invalid", long)), "however long the English is")
        assertEquals(ClaimFailure.ALREADY_CLAIMED, failure(409, named("auth.claim.already_claimed")))
        assertEquals(ClaimFailure.UNREACHABLE, failure(502, named("claim.target_unreachable")))
        assertEquals(ClaimFailure.BAD_NODE_CODE, failure(400, named("claim.node_code_invalid")))
        // An older node: a sentence and no id.
        assertEquals(ClaimFailure.ALREADY_CLAIMED, failure(401, """{"error":"this node is not armed for a first-run claim (no one-time PIN)"}"""))
    }

    @Test
    fun aRefusalItDoesNotKnowIsWordedByIdThenByTheEnglishThenByStatus() {
        fun words(status: Int, body: String) = claimAnother(serve(status, body, Owner.NOBODY)).also { assertEquals(ClaimFailure.UNKNOWN, it.claimFailure) }.claimError
        assertEquals("The owner binding couldn't be signed, so the other device wasn't claimed.", words(500, named("claim.binding_unsigned")))
        assertEquals("the node's own words", words(409, named("claim.not_in_any_bundle", "the node's own words")))
        assertEquals("The request was refused (409).", words(409, """{"reason_id":"claim.not_in_any_bundle"}"""))
    }

    @Test
    fun aClosedPortAndA5xxWithoutAReasonAreNoAnswerAndTheListIsRead() {
        for ((url, found) in listOf(
            CLOSED to ai.ciris.mobile.shared.viewmodels.ClaimAfterNoAnswer.UNREAD,
            serve(502, "<html><body>502 Bad Gateway</body></html>", Owner.NOBODY) to ai.ciris.mobile.shared.viewmodels.ClaimAfterNoAnswer.NOT_LISTED,
        )) {
            val b = claimAnother(url)
            assertEquals(found, b.claimNoAnswer)
            assertNull(b.claimFailure)
            assertNull(b.claimError)
        }
    }

    private companion object {
        const val CLOSED = "http://127.0.0.1:1"
        const val NOT_KNOWN = "No answer came back, so it is not known whether this device was claimed. Check that CIRIS is running on it before trying again."
    }
}
