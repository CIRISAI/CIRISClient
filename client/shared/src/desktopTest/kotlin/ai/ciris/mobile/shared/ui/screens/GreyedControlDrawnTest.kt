package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.DeferralData
import ai.ciris.mobile.shared.approvals.DeferralListMeta
import ai.ciris.mobile.shared.approvals.IdentityCapabilities
import ai.ciris.mobile.shared.approvals.IdentityChange
import ai.ciris.mobile.shared.approvals.IdentityProfile
import ai.ciris.mobile.shared.approvals.IdentityProfileStatus
import ai.ciris.mobile.shared.models.AgentRead
import ai.ciris.mobile.shared.models.PartnershipOptionsDto
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.federation.OwnedNodesDto
import ai.ciris.mobile.shared.models.safety.AgeBand
import ai.ciris.mobile.shared.models.safety.ExistenceVerdict
import ai.ciris.mobile.shared.models.safety.ModerationDuty
import ai.ciris.mobile.shared.models.safety.ModerationResponse
import ai.ciris.mobile.shared.models.safety.NamedModeratorResponse
import ai.ciris.mobile.shared.models.safety.SafetyStatusResponse
import ai.ciris.mobile.shared.models.safety.WatchlistClass
import ai.ciris.mobile.shared.models.safety.WatchlistListResponse
import ai.ciris.mobile.shared.models.safety.WatchlistMode
import ai.ciris.mobile.shared.models.safety.WatchlistResponse
import ai.ciris.mobile.shared.platform.DisabledControls
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.SensitiveInputs
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.util.DecodedNodeCode
import ai.ciris.mobile.shared.platform.util.NodeCodeCodec
import ai.ciris.mobile.shared.ui.primitives.CirisTextField
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.ImageComposeScene
import ai.ciris.mobile.shared.viewmodels.AdminLadderViewModel
import ai.ciris.mobile.shared.viewmodels.NodeSwitcherViewModel
import ai.ciris.mobile.shared.viewmodels.SafetyApi
import ai.ciris.mobile.shared.viewmodels.SafetyViewModel
import ai.ciris.mobile.shared.viewmodels.ServerConnectionViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import androidx.lifecycle.ViewModel
import io.ktor.client.engine.HttpClientEngineBase
import io.ktor.client.engine.HttpClientEngineCapability
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.utils.io.InternalAPI
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.util.prefs.Preferences
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **Nobody starts a greyed control** (CIRISClient#629, point 8): not Tab and Enter, not a mouse on its rim, not a
 * test's press. One that is on runs its act once for each of them.
 *
 * Real pages, drawn: a report and an identity decision that are on their way are not sent a second time; the consent
 * page's greyed buttons do nothing; and the claim page, whose PIN is never read back, takes nothing while it works.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class GreyedControlDrawnTest {

    private val made = mutableListOf<ViewModel>()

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

    private fun draw(content: @Composable () -> Unit, height: Int = 2400, then: Page.() -> Unit) =
        ImageComposeScene(width = 900, height = height, density = Density(1f), content = { FirstRunKit.Themed { content() } })
            .use { scene -> Page(scene).apply { frames(10) }.then() }

    private class Page(private val scene: ImageComposeScene) {
        private var clock = 0L

        fun frames(n: Int = 3) = repeat(n) {
            scene.render(clock).close()
            clock += 16_000_000L
        }

        private fun key(key: Key, shift: Boolean = false) {
            for (type in listOf(KeyEventType.KeyDown, KeyEventType.KeyUp)) {
                scene.sendKeyEvent(KeyEvent(key, type, isShiftPressed = shift))
            }
            frames(1)
        }

        /**
         * Tab from stop to stop over the page with an Enter at each, until [ran]; then round the other way with
         * Shift+Tab, because a field of several lines keeps the Tab for itself.
         */
        fun keyboard(ran: () -> Boolean) {
            for (back in listOf(false, true)) repeat(24) {
                key(Key.Tab, shift = back)
                key(Key.Enter)
                if (ran()) return
            }
        }

        /** Enter, where the caret stands. */
        fun enter() = key(Key.Enter)

        /** A mouse on the middle of [tag], or on the [rim]: the few pixels between the drawn control and its 48 dp. */
        fun mouse(tag: String, rim: Boolean) {
            val box = FirstRunKit.registered[tag] ?: error("no $tag; drawn: ${FirstRunKit.registered.keys.sorted()}")
            val at = Offset(box.x + box.w / 2f, if (rim) box.y + 1f else box.y + box.h / 2f)
            for (type in listOf(PointerEventType.Move, PointerEventType.Press, PointerEventType.Release)) scene.sendPointerEvent(type, at)
            frames()
        }

        /** The press the test server makes; false when the control has none to give. */
        fun server(tag: String): Boolean = TestAutomation.triggerClick(tag).also { frames() }

        /** The text the test server types. */
        fun type(tag: String, text: String) {
            assertTrue(TestAutomation.hasInputSink(tag), "$tag takes no text from a test")
            TestAutomation.requestTextInput(tag, text, clearFirst = true)
            frames()
        }

        /** [tags] are greyed: whatever is pressed, [act], what the page did with them so far, stays as it is. */
        fun startNothing(vararg tags: String, act: () -> Any) {
            val before = act()
            keyboard { act() != before }
            assertEquals(before, act(), "Tab and Enter started one of ${tags.toList()}, which are greyed")
            for (tag in tags) {
                mouse(tag, rim = true)
                assertEquals(before, act(), "a mouse on its rim started the greyed $tag")
                mouse(tag, rim = false)
                assertEquals(before, act(), "a mouse started the greyed $tag")
                assertFalse(server(tag), "a test may press the greyed $tag")
                assertTrue(DisabledControls.isDisabled(tag), "the test server is not told that $tag is off")
            }
        }

        /** [tag] is on: each way to press it runs [act], a count, once. */
        fun runsOnce(tag: String, act: () -> Int) {
            fun once(way: String, press: (before: Int) -> Unit) {
                val before = act()
                press(before)
                assertEquals(before + 1, act(), "$way on $tag")
            }
            once("Tab and Enter") { before -> keyboard { act() != before } }
            once("a mouse") { mouse(tag, rim = false) }
            once("a test") { assertTrue(server(tag), "$tag takes no press from a test") }
        }
    }

    // ── the moderation page: every button of it took no press from a test ──

    /** The node, as far as a report needs it: each one is kept, and answered when [answer] is. */
    private class Node : SafetyApi {
        val reports = mutableListOf<String>()
        var answer = CompletableDeferred(Unit)
        override suspend fun fileModeration(
            signerKeyId: String, communityKeyId: String, duty: ModerationDuty, allegationType: String,
            targetKeyIds: List<String>, note: String?,
        ): ModerationResponse {
            reports += "$allegationType in $communityKeyId"
            answer.await()
            return ModerationResponse("att-1", duty)
        }
        override suspend fun ownedNodes() = OwnedNodesDto(owner = "owner-id")
        override suspend fun selfKeyId() = "node-signer"
        override suspend fun safetyStatus(keyId: String) = SafetyStatusResponse(keyId)
        override suspend fun namedModerator(communityKeyId: String) =
            NamedModeratorResponse(communityKeyId, ExistenceVerdict("operate", moderatorPresent = true))
        override suspend fun watchlist(groupKeyId: String): WatchlistListResponse = error("not asked")
        override suspend fun setWatchlist(
            signerKeyId: String, groupKeyId: String, watchlistId: String, watchlistClass: WatchlistClass,
            enabled: Boolean, mode: WatchlistMode, routeToModerator: String?,
        ): WatchlistResponse = error("not asked")
        override suspend fun flagSubject(
            signerKeyId: String, communityKeyId: String, subjectKeyId: String, contentClass: String, action: String,
        ): String = error("not asked")
        override suspend fun setAgeSelf(band: AgeBand): String = error("not asked")
    }

    @Test
    fun aReportOnItsWayIsNotSentAgain() {
        val node = Node()
        val client = nodeThatNeverAnswers()
        val viewModel = SafetyViewModel(client, node).also { made += it }
        val ladder = AdminLadderViewModel(client, edition = { NodeEdition.EDITION_2 }).also { made += it }
        draw({ ModerationScreen(viewModel, ladder, NodeEdition.EDITION_2) }) {
            type("input_moderation_community", "wa-comm-1")
            type("input_allegation_type", "spam")
            runsOnce("btn_file_moderation") { node.reports.size }

            node.answer = CompletableDeferred()
            assertTrue(server("btn_file_moderation"))
            assertEquals(List(4) { "spam in wa-comm-1" }, node.reports, "what a test typed is what was sent")
            startNothing("btn_file_moderation") { node.reports.size }

            node.answer.complete(Unit)
            frames()
            runsOnce("btn_file_moderation") { node.reports.size }
        }
    }

    // ── an identity change: Approve, Reject and Cancel ──

    @Test
    fun aDecisionOnItsWayIsNotSentAgain() {
        val sent = mutableListOf<String>()
        var closed = 0
        val waiting = mutableStateOf(false)
        val change = IdentityChange.Amendment(null, "I serve.", "why", waEdited = false, objection = null)
        val meta = DeferralListMeta(
            profile = IdentityProfile(IdentityProfileStatus.ANCHORED, null),
            capabilities = IdentityCapabilities(true, true, true),
        )
        val deferral = DeferralData(
            deferralId = "d-1", createdAt = "2026-12-20T00:00:00Z", deferredBy = "agent", taskId = "t-1", thoughtId = "th-1",
            reason = "identity", channelId = null, userId = null, priority = "high", assignedWaId = null, requiresRole = null,
            status = "pending", resolution = null, resolvedAt = null, question = null, context = null, timeoutAt = null,
        )
        draw({
            IdentityChangeDialog(
                deferral, change, meta, isResolving = waiting.value,
                onDismiss = { closed += 1 }, onResolve = { decision, _, _ -> sent += decision },
            )
        }, height = 1000) {
            runsOnce("btn_identity_approve") { sent.count { it == "approve" } }
            startNothing("btn_identity_reject") { sent.count { it == "reject" } } // it wants a reason first
            type("input_identity_guidance", "It says too little.")
            runsOnce("btn_identity_reject") { sent.count { it == "reject" } }

            waiting.value = true
            frames()
            startNothing("btn_identity_approve", "btn_identity_reject", "btn_identity_cancel") { sent.size to closed }
            assertFalse(TestAutomation.hasInputSink("input_identity_guidance"), "its greyed field still takes text from a test")
        }
    }

    // ── the consent page: the arrangement the person is on ──

    @Test
    fun theConsentPagesGreyedButtonsStartNothing() {
        var asked = 0
        var read = 0
        val current = mutableStateOf("temporary")
        val loading = mutableStateOf(false)
        val named = AgentRead.Ok(PartnershipOptionsDto(requiredCategories = listOf("interaction")))
        draw({
            ConsentScreen(
                consentData = ConsentScreenData(
                    hasConsent = true, currentStream = current.value,
                    availableStreams = listOf(ConsentStreamInfo("partnered", "Partnered", "You both agree.")),
                ),
                isLoading = loading.value, onStreamSelect = {}, onRequestPartnership = { asked += 1 },
                onRefresh = { read += 1 }, onNavigateBack = {}, partnershipOptions = named,
            )
        }) {
            runsOnce("btn_stream_partnered") { asked }
            runsOnce("btn_consent_refresh") { read }

            current.value = "partnered"
            frames()
            startNothing("btn_stream_partnered") { asked }

            // While a read is out its cards are gone (CSD-054), and only the refresh stands, off.
            loading.value = true
            frames()
            startNothing("btn_consent_refresh") { asked to read }
        }
    }

    // ── the claim page: a PIN, and the rows that choose who the device is for ──

    @Test
    fun aPinIsNeverReadBackNotEvenWhileItsFieldTakesNothing() {
        val pin = "input_claim_node_pin"
        val fields = listOf("input_claim_node_code", "input_claim_node_displayname", pin)
        val code = NodeCodeCodec.encode(DecodedNodeCode("study", "A".repeat(43) + "=", transportHint = "http://no-node.local:1"))
        val viewModel = NodeSwitcherViewModel(nodeThatNeverAnswers(), ageBandReader = { "adult" }).also { made += it }
        fun saysNothing(whenIs: String) {
            assertTrue(SensitiveInputs.isSensitive(pin), "$whenIs: the PIN is marked a secret")
            assertNull(TestAutomation.inputValue(pin), "$whenIs: what the PIN's field holds")
            assertNull(FirstRunKit.registered.getValue(pin).text, "$whenIs: the PIN on the page")
        }
        draw({ ClaimNodeScreen(viewModel, onBack = {}) }) {
            fields.zip(listOf(code, "Mira", "1234-5678")).forEach { (tag, text) -> type(tag, text) }
            assertNull(TestAutomation.textInputRequests.value, "the field took the PIN")
            assertTrue(server("btn_cohort_advanced"))
            saysNothing("on")

            viewModel.connectByNodeCode(code)
            frames()
            assertTrue(viewModel.bootstrap.value.inProgress, "the device was asked and has not answered")
            // A press that got through would take one of the two off the page.
            val choice = listOf("radio_cohort_family", "btn_cohort_advanced")
            assertEquals(choice, choice.filter { it in FirstRunKit.registered })
            startNothing("radio_cohort_family", "btn_cohort_advanced") { choice.filter { it in FirstRunKit.registered } }
            for (tag in fields) assertFalse(TestAutomation.hasInputSink(tag), "the greyed $tag still takes text from a test")
            saysNothing("greyed")
        }
    }

    /** The password at sign-in, and any field that says it holds a secret, one drawn greyed from the start included. */
    @Test
    fun aSecretIsTypedAndNeverReadBack() {
        val sent = mutableListOf<Pair<String, String>>()
        draw({
            LoginScreen(
                onGoogleSignIn = {}, onLocalLogin = {}, onLocalLoginSubmit = { name, password -> sent += name to password },
                showLocalLoginForm = true, isFirstRun = false,
            )
        }) {
            type("input_username", "anna")
            type("input_password", "correct horse")
            assertEquals("anna", TestAutomation.inputValue("input_username"), "the name is no secret")
            assertTrue(server("btn_login_submit"))
            assertEquals(listOf("anna" to "correct horse"), sent, "the password was typed")
            assertNull(TestAutomation.inputValue("input_password"), "what the password's field holds")
            assertNull(FirstRunKit.registered.getValue("input_password").text, "the password on the page")
        }
        draw({ CirisTextField("input_kept_secret", "s3cret", onValueChange = {}, enabled = false, sensitive = true) }) {
            assertTrue(SensitiveInputs.isSensitive("input_kept_secret"))
            assertNull(TestAutomation.inputValue("input_kept_secret"), "a greyed secret")
            assertFalse(TestAutomation.hasInputSink("input_kept_secret"))
        }
    }

    /** Enter in the password is another way to press Log in, and does nothing while that is greyed. */
    @Test
    fun enterSignsInOnlyWithANameAndAPassword() {
        val sent = mutableListOf<Pair<String, String>>()
        draw({
            LoginScreen(
                onGoogleSignIn = {}, onLocalLogin = {}, onLocalLoginSubmit = { name, password -> sent += name to password },
                showLocalLoginForm = true, isFirstRun = false,
            )
        }) {
            type("input_password", "correct horse")
            mouse("input_password", rim = false)
            enter()
            assertEquals(emptyList(), sent, "Enter signed in without a name")
            type("input_username", "anna")
            enter()
            assertEquals(listOf("anna" to "correct horse"), sent)
        }
    }

    // ── the address of a device: Enter is another way to press Connect ──

    @Test
    fun enterStartsNoSecondConnectWhileTheFirstIsOut() {
        val asked = mutableListOf<String>()
        val pressed = Job()
        val home = Files.createTempDirectory("greyed-").toFile()
        val kept = Preferences.userRoot().node("ai.ciris.test.greyed")
        try {
            val viewModel = ServerConnectionViewModel(nodeThatNeverAnswers(asked, pressed), null, SecureStorage(home, home) { kept })
                .also { made += it }
            draw({ ServerConnectionScreen(viewModel, onBack = {}) }) {
                type("input_server_url", "http://other-device.local:4243")
                val before = asked.size
                mouse("input_server_url", rim = false)
                enter()
                assertTrue(viewModel.state.value.press != null, "Enter connects")
                assertEquals(before + 1, asked.size, "the other device is asked once: $asked")

                // The next address, typed while the first is still asked.
                type("input_server_url", "http://third-device.local:4243")
                enter()
                assertEquals(before + 1, asked.size, "Enter asked a second time while Connect was greyed: $asked")
                startNothing("btn_connect") { asked.size }
            }
        } finally {
            pressed.complete()
            kept.removeNode()
            home.deleteRecursively()
        }
    }

    // ── the fault itself ──

    /** A greyed button whose modifier was left on: all three find it, so the pages above would show it. */
    @Test
    fun aGreyedButtonLeftOnIsFoundByEachOfThem() {
        var ran = 0
        draw({
            Button(onClick = {}, enabled = false, modifier = Modifier.testableClickable("btn_left_on") { ran += 1 }) { Text("Send") }
        }) {
            keyboard { ran > 0 }
            assertEquals(1, ran, "Tab and Enter")
            mouse("btn_left_on", rim = true)
            assertEquals(2, ran, "a mouse on its rim")
            assertTrue(server("btn_left_on"))
            assertEquals(3, ran, "a test")
        }
    }

    /**
     * A client whose every request waits, and is written to [asked]: nothing on this machine is asked. The app gives a request
     * up after ten seconds; with [over] it waits for that, for on a busy machine a page is drawn and pressed for longer.
     */
    private fun nodeThatNeverAnswers(asked: MutableList<String> = mutableListOf(), over: Job? = null) = CIRISApiClient(
        "http://no-node.local:1", null,
        object : HttpClientEngineBase("never-answers") {
            override val config = HttpClientEngineConfig()
            // Its clock stands still. The ten seconds the app gives a request passed while a test walked over the page on a
            // slow machine: the page was free again, and an Enter on it counted as a second one.
            override val dispatcher: CoroutineDispatcher = UnconfinedTestDispatcher()
            override val supportedCapabilities: Set<HttpClientEngineCapability<*>> = setOf(HttpTimeoutCapability)

            @OptIn(InternalAPI::class)
            override suspend fun execute(data: HttpRequestData): HttpResponseData {
                asked += data.url.toString()
                if (over != null) withContext(NonCancellable) { over.join() }
                awaitCancellation()
            }
        },
    )
}
