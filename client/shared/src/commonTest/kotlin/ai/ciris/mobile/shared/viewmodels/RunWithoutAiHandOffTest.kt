package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.approvals.ClaimAnchor
import ai.ciris.mobile.shared.approvals.ClaimAnchorResult
import ai.ciris.mobile.shared.models.SetupOptions
import ai.ciris.mobile.shared.platform.ActiveBackend
import ai.ciris.mobile.shared.platform.EnvReader
import ai.ciris.mobile.shared.platform.LOOPBACK_HOST
import ai.ciris.mobile.shared.platform.syncBackendFrom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * **The run-without-AI hand-off with an operator's pin** (CIRISClient#434).
 *
 * CIRISAgent run 49050096091, desktop: `CIRIS_NODE_URL=http://127.0.0.1:8080` (the agent), the wizard's
 * "no assistant", `completeSetup ... success=true`; the agent then wrote `CIRIS_RUN_WITHOUT_AI=true`, stopped
 * :8080 and the node served :4243. The app never followed: the hand-off was recorded only in
 * `onSetupComplete`, which runs when Apply FINISHES, and the base-link anchor after the agent's setup kept
 * looking for 60 s on :8080 (19 `[ClaimAnchor] base-link read failed (ConnectException)` lines). With no
 * hand-off recorded, `reconcileLocalNode` had nothing to follow and the supervisor revived :8080 in a loop.
 *
 * Here: the explicit pin on :8080, a run-without-AI Apply, then :8080 silent and :4243 serving. The hand-off
 * must be recorded the moment the agent's setup lands (before the anchor runs), the anchor must look once,
 * and the reconcile every wait polls (the supervisor, the post-setup hold) must follow the node. And #52's
 * rule must hold: a pin that still answers stays; both silent changes nothing.
 */
class RunWithoutAiHandOffTest {

    // An operator's pin on a custom port. It was the launcher's :8080 (the agent); since CIRISServer#1041
    // an address on the assistant's port IS its node (:4243), so that pin no longer differs from the
    // hand-off and #52's rule is held here with a pin that still does.
    private val pin = "http://127.0.0.1:4343"
    private val node = "http://$LOOPBACK_HOST:4243"
    private val made = mutableListOf<SetupViewModel>()
    private lateinit var api: CIRISApiClient

    private val optionsJson = """{"announce":{"default":true},"anonymous":{"available":false,"refusal_token":"onion_tier_unavailable_floor","relays_per_layer":[0,0,0]},"relay":{"can_opt_out":true,"default":{"off":true,"offering":true,"shaped_only":true},"is_fact":false},"shaping":{"classes":[],"default_position":"off","files_max_bytes":{},"link_count":8,"node_class":"home","positions":["off","offering","shaped_only"]}}"""

    @BeforeTest fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        ActiveBackend.reset()
        // The launcher's explicit CIRIS_NODE_URL, naming the agent (desktop-app.log line 5).
        CIRISApiClient.setLocalNodeUrl(pin, explicit = true)
        api = CIRISApiClient(pin, null)
    }

    @AfterTest fun tearDown() {
        made.forEach { it.resetState() }
        stopViewModels(made)
        Dispatchers.resetMain()
        ActiveBackend.reset()
        // Clears the hand-off too: setInferredLocalNodeUrl on a non-explicit address resets it.
        CIRISApiClient.setLocalNodeUrl(CIRISApiClient.DEFAULT_LOCAL_NODE_URL)
        CIRISApiClient.setInferredLocalNodeUrl(CIRISApiClient.DEFAULT_LOCAL_NODE_URL)
    }

    /** The home the agent wrote to after completeSetup. */
    private class Home(var content: String?) : EnvReader {
        override suspend fun readRawEnv(): String? = content
    }

    private class Run(val vm: SetupViewModel, val node: RecordingSetupNode, val handOffAtAnchor: () -> String?)

    /** A wizard whose agent-setup hook is the app's: re-read which backend serves from [home]. */
    private fun run(home: Home, wantsAssistant: Boolean): Run {
        val recording = RecordingSetupNode()
        var seen: String? = null
        // What the anchor sees when it runs: the hand-off must already be recorded by then.
        recording.anchor = { _ -> seen = CIRISApiClient.handOffUrl; ClaimAnchorResult.None }
        recording.complete = {
            // The agent's side of the contract, at the moment it answers.
            if (!wantsAssistant) home.content = "CIRIS_CONFIGURED=\"true\"\nCIRIS_RUN_WITHOUT_AI=true\n"
            SetupCompletionResult(success = true, message = "ok")
        }
        val vm = SetupViewModel(
            FakeCIRISApiClientForBilling(),
            hasAgent = true,
            nodeOverride = recording,
            addDeviceApiOverride = RecordingAddDevice(),
            setupOptionsOverride = RecordingOptions(SetupOptions.fromBody(Json.parseToJsonElement(optionsJson))),
            deviceStore = { _, _ -> },
            signInAlwaysRequired = false,
            nativeProviderSignIn = true,
            onAgentSetupLanded = { syncBackendFrom(home, api, agentAnswers = { false }) },
            addDevicePollMs = 5,
            itemTimeoutMs = 5_000,
            ownerStandingAskMs = 1,
            ownerStandingMaxAskMs = 2,
            ownerStandingWindowMs = 6,
        ).also { made += it }
        vm.useLocalSignIn()
        vm.setName("Ada Lovelace")
        vm.setAge(AgeAnswer.ADULT)
        vm.edit { it.copy(signIn = SignInChoice.Local("ada", "correct-horse", "correct-horse"), traces = TraceAnswers(share = false, beScored = false)) }
        vm.edit {
            it.copy(
                agent = if (wantsAssistant) it.agent.copy(wantsAssistant = true, llm = it.agent.llm.withProvider("local"))
                else it.agent.copy(wantsAssistant = false),
            )
        }
        while (!vm.state.value.isReview) assertTrue(vm.next(), "Next did not move from ${vm.state.value.step}: ${vm.state.value.missing}")
        return Run(vm, recording) { seen }
    }

    private suspend fun SetupViewModel.settled(): ApplyState = withContext(Dispatchers.Default) {
        withTimeout(10_000) { state.first { it.apply.phase != ApplyPhase.RUNNING && it.apply.phase != ApplyPhase.NOT_STARTED } }.apply
    }

    private suspend fun applyWithoutAi(): Run {
        val r = run(Home(null), wantsAssistant = false)
        assertTrue(r.vm.apply(claimPin = { "PIN-1234" }))
        assertEquals(ApplyPhase.FINISHED, r.vm.settled().phase)
        return r
    }

    @Test
    fun theHandOffIsRecordedWhenTheAgentsSetupLandsNotWhenApplyFinishes() = runBlocking {
        val r = applyWithoutAi()
        assertEquals(node, r.handOffAtAnchor(), "the anchor ran before the hand-off was recorded (the #434 order)")
        assertEquals(pin, CIRISApiClient.LOCAL_NODE_URL, "#52: the operator's pin is kept until it stops answering")
        assertEquals(node, CIRISApiClient.handOffUrl)
    }

    @Test
    fun runWithoutAiLooksForTheBaseLinkOnce() = runBlocking {
        assertEquals(0L, applyWithoutAi().node.lastAnchorLookMs, "no agent is left to open a deferral later")
    }

    @Test
    fun withAiTheAnchorLooksForTheFullWindowAndNoHandOffIsRecorded() = runBlocking {
        val withAi = run(Home(null), wantsAssistant = true)
        assertTrue(withAi.vm.apply(claimPin = { "PIN-1234" }))
        withAi.vm.settled()
        assertEquals(ClaimAnchor.CLAIM_LOOK_MS, withAi.node.lastAnchorLookMs)
        assertEquals(null, CIRISApiClient.handOffUrl, "a with-AI setup records no hand-off")
        assertEquals(pin, CIRISApiClient.LOCAL_NODE_URL)
    }

    @Test
    fun pinSilentAndNodeServingTheClientFollowsTheNode() = runBlocking {
        applyWithoutAi()
        // What the supervisor and the post-setup hold poll (CIRISApp, desktop Main.kt).
        val live = CIRISApiClient.reconcileLocalNode { it == node }
        assertEquals(node, live)
        assertEquals(node, CIRISApiClient.LOCAL_NODE_URL)
        assertEquals(null, CIRISApiClient.handOffUrl, "followed once; nothing left to reconcile")
        assertEquals(node, api.baseUrl, "ordinary calls go to the node too")
    }

    @Test
    fun pinStillAnsweringStays() = runBlocking {
        applyWithoutAi()
        assertEquals(pin, CIRISApiClient.reconcileLocalNode { true })
        assertEquals(pin, CIRISApiClient.LOCAL_NODE_URL)
        assertEquals(node, CIRISApiClient.handOffUrl, "still recorded: it is followed if the pin goes silent later")
    }

    @Test
    fun bothSilentStays() = runBlocking {
        applyWithoutAi()
        assertEquals(pin, CIRISApiClient.reconcileLocalNode { false })
        assertEquals(pin, CIRISApiClient.LOCAL_NODE_URL, "nothing has been learnt")
        assertEquals(node, CIRISApiClient.handOffUrl)
    }

    @Test
    fun theLaunchersPinOnTheAssistantIsAlreadyTheNode() = runBlocking {
        // CIRISServer#1041: the launcher's CIRIS_NODE_URL=:8080 is the node on :4243 from the start,
        // so a run-without-AI hand-off has nothing to move.
        CIRISApiClient.setLocalNodeUrl("http://127.0.0.1:8080", explicit = true)
        assertEquals(node, CIRISApiClient.LOCAL_NODE_URL)
        assertEquals(node, CIRISApiClient("http://127.0.0.1:8080", null).baseUrl)
    }
}
