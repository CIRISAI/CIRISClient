package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AccordSettingsData
import ai.ciris.mobile.shared.api.AccordSettingsUpdateResult
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.CaptureNotApplied
import ai.ciris.mobile.shared.api.CaptureSetting
import ai.ciris.mobile.shared.api.CaptureSwitchRefusal
import ai.ciris.mobile.shared.api.CaptureWrite
import ai.ciris.mobile.shared.api.LensIdentifierData
import ai.ciris.mobile.shared.api.TraceCaptureWire
import ai.ciris.mobile.shared.api.accordSettingsBody
import ai.ciris.mobile.shared.api.captureIsUnknown
import ai.ciris.mobile.shared.api.readsLocalRevoked
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.platform.EnvFileUpdater
import ai.ciris.mobile.shared.platform.SecureStorage
import io.ktor.client.engine.HttpClientEngineBase
import io.ktor.client.engine.HttpClientEngineCapability
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.engine.callContext
import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.Headers
import io.ktor.http.HttpProtocolVersion
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.content.TextContent
import io.ktor.util.date.GMTDate
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.InternalAPI
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
 * The trace capture switch on a 0.6 node (CSD-039 section 2.2, CSD-082 trace row).
 * The wire readers, the client's two node calls against an in-process node, the
 * Data screen's view model, and the wizard's write after the claim.
 */
class TraceCaptureTest {

    // ── A node answering in process ──────────────────────────────────────────

    private class Reply(val status: Int, val body: String)

    private class Node {
        /** "METHOD /path" of every request, in order. */
        val calls = mutableListOf<String>()
        val bodies = mutableListOf<String>()
        val auths = mutableListOf<String?>()
        val hosts = mutableListOf<String>()
        /** `host METHOD path`, for telling which host took which request. */
        val hostCalls = mutableListOf<String>()
        var complete: () -> Reply = { Reply(200, """{"success":true,"data":{"status":"completed","message":"ok"}}""") }
        var get: () -> Reply? = { Reply(404, "") }
        var put: () -> Reply? = { Reply(200, """{"key":"traces.capture","value":true,"version":1}""") }
        var claim: () -> Reply = { Reply(200, """{"wa_id":"wa-1","role":"SYSTEM_ADMIN","access_token":"tok-owner"}""") }

        val engine = object : HttpClientEngineBase("scripted-node") {
            override val config = HttpClientEngineConfig()
            override val dispatcher: CoroutineDispatcher get() = Dispatchers.Default
            override val supportedCapabilities: Set<HttpClientEngineCapability<*>> = setOf(HttpTimeoutCapability)

            @OptIn(InternalAPI::class)
            override suspend fun execute(data: HttpRequestData): HttpResponseData {
                val path = data.url.encodedPath
                calls += "${data.method.value} $path"
                auths += data.headers["Authorization"]
                hosts += data.url.host
                hostCalls += "${data.url.host} ${data.method.value} $path"
                bodies += when (val b = data.body) {
                    is TextContent -> b.text
                    is OutgoingContent.ByteArrayContent -> b.bytes().decodeToString()
                    else -> ""
                }
                val reply: Reply? = when ("${data.method.value} $path") {
                    "GET /v1/config/traces.capture" -> get()
                    "PUT /v1/config/traces.capture" -> put()
                    "POST /v1/self/identity" -> Reply(200, """{"key_id":"k-1","fedcode":"CIRIS-V2-X"}""")
                    "GET /v1/self/identity" -> Reply(200, """{"key_id":"k-1","fedcode":"CIRIS-V2-X"}""")
                    "POST /v1/setup/claim-remote" -> claim()
                    "POST /v1/setup/complete" -> complete()
                    "POST /v1/self/age" -> Reply(200, "{}")
                    else -> Reply(404, "")
                }
                // No answer: the connection fails, as a node that is gone would.
                if (reply == null) throw java.io.IOException("no answer")
                return HttpResponseData(
                    HttpStatusCode.fromValue(reply.status), GMTDate(),
                    Headers.build { append("Content-Type", "application/json") },
                    HttpProtocolVersion.HTTP_1_1, ByteReadChannel(reply.body.encodeToByteArray()), callContext(),
                )
            }
        }
    }

    private val dispatcher = UnconfinedTestDispatcher()
    private val made = mutableListOf<androidx.lifecycle.ViewModel>()
    private var savedUrl = ""

    @BeforeTest fun setUp() {
        Dispatchers.setMain(dispatcher)
        savedUrl = CIRISApiClient.LOCAL_NODE_URL
        CIRISApiClient.setLocalNodeUrl("http://node.test:4243")
    }

    @AfterTest fun tearDown() {
        made.filterIsInstance<SetupViewModel>().forEach { it.resetState() }
        stopViewModels(made)
        CIRISApiClient.setLocalNodeUrl(savedUrl)
        Dispatchers.resetMain()
    }

    // The AGENT's base is not the node's: a write that went to the agent's host would show here.
    private fun api(node: Node) = CIRISApiClient("http://agent.test:8080", "owner-tok", node.engine)

    // ── The wire readers ─────────────────────────────────────────────────────

    @Test
    fun theNodeEntryIsReadByItsValueAndFourOhFourIsOff() {
        assertEquals(CaptureSetting.ON, TraceCaptureWire.readNodeEntry(200, """{"key":"traces.capture","value":true,"version":3,"updated_by":"x","scope":"self","previous_version":2}"""))
        assertEquals(CaptureSetting.OFF, TraceCaptureWire.readNodeEntry(200, """{"key":"traces.capture","value":false,"version":4}"""))
        assertEquals(CaptureSetting.ON, TraceCaptureWire.readNodeEntry(200, """{"data":{"key":"traces.capture","value":true}}"""))
        assertEquals(CaptureSetting.OFF, TraceCaptureWire.readNodeEntry(404, """{"error":"not set"}"""))
        assertEquals(CaptureSetting.OFF, TraceCaptureWire.readNodeEntry(404, ""))
    }

    @Test
    fun everyOtherAnswerIsNotKnownNeverOffAndNeverOn() {
        for (status in listOf(401, 403, 500, 502, 503)) {
            assertEquals(CaptureSetting.NOT_KNOWN, TraceCaptureWire.readNodeEntry(status, """{"value":true}"""), "status $status")
        }
        assertEquals(CaptureSetting.NOT_KNOWN, TraceCaptureWire.readNodeEntry(200, "not json"))
        assertEquals(CaptureSetting.NOT_KNOWN, TraceCaptureWire.readNodeEntry(200, """{"value":"true"}"""), "a string is not a boolean")
        assertEquals(CaptureSetting.NOT_KNOWN, TraceCaptureWire.readNodeEntry(200, """{"key":"traces.capture"}"""))
        assertTrue(captureIsUnknown(CaptureSetting.NOT_KNOWN))
        assertFalse(captureIsUnknown(CaptureSetting.OFF))
    }

    @Test
    fun theAgentsCaptureMemberIsTrueFalseOrNull() {
        assertEquals(CaptureSetting.ON, TraceCaptureWire.readAgentCapture(true))
        assertEquals(CaptureSetting.OFF, TraceCaptureWire.readAgentCapture(false))
        assertEquals(CaptureSetting.NOT_KNOWN, TraceCaptureWire.readAgentCapture(null))
    }

    @Test
    fun theDrawnSettingComesFromTheCaptureSettingAndNotFromConsentGiven() {
        // Edition 2: consent_given false, the node says on: ON.
        assertEquals(CaptureSetting.ON, TraceCaptureWire.settingOf(NodeEdition.EDITION_2, CaptureSetting.ON, null, false))
        // consent_given true, the node says off (404): OFF.
        assertEquals(CaptureSetting.OFF, TraceCaptureWire.settingOf(NodeEdition.EDITION_2, CaptureSetting.OFF, null, true))
        // The node did not answer: the agent's member; null there too is not known, whatever consent_given says.
        assertEquals(CaptureSetting.ON, TraceCaptureWire.settingOf(NodeEdition.EDITION_2, CaptureSetting.NOT_KNOWN, true, false))
        assertEquals(CaptureSetting.NOT_KNOWN, TraceCaptureWire.settingOf(NodeEdition.EDITION_2, CaptureSetting.NOT_KNOWN, null, true))
        assertEquals(CaptureSetting.NOT_KNOWN, TraceCaptureWire.settingOf(NodeEdition.EDITION_2, null, null, true))
        // Edition 1 is as it was: consent_given.
        assertEquals(CaptureSetting.ON, TraceCaptureWire.settingOf(NodeEdition.EDITION_1, null, null, true))
        assertEquals(CaptureSetting.OFF, TraceCaptureWire.settingOf(NodeEdition.EDITION_1, null, null, false))
    }

    @Test
    fun theAgentsNodeConfigRefusalIsReadUnderDetailOrBare() {
        val wrapped = """{"detail":{"error":"capture_switch_is_node_config","message":"x","config_key":"traces.capture","route":"/v1/config/traces.capture","requested":true,"switch":"unset"}}"""
        assertEquals(CaptureSwitchRefusal(requested = true, switch = "unset"), TraceCaptureWire.readSwitchRefusal(409, wrapped))
        assertEquals(CaptureSwitchRefusal(false, "on"), TraceCaptureWire.readSwitchRefusal(409, """{"error":"capture_switch_is_node_config","requested":false,"switch":"on"}"""))
        assertNull(TraceCaptureWire.readSwitchRefusal(409, """{"detail":{"error":"something_else"}}"""))
        assertNull(TraceCaptureWire.readSwitchRefusal(500, wrapped), "only a 409 is this answer")
        assertNull(TraceCaptureWire.readSwitchRefusal(409, "<html>"))
    }

    @Test
    fun accordSettingsNeverCarriesConsentGivenOnEdition2() {
        assertNull(accordSettingsBody(NodeEdition.EDITION_2, consentGiven = true, traceLevel = null), "nothing left to send")
        val body = assertNotNull(accordSettingsBody(NodeEdition.EDITION_2, consentGiven = true, traceLevel = "detailed"))
        assertNull(body.consentGiven)
        assertEquals("detailed", body.traceLevel)
        assertEquals(true, accordSettingsBody(NodeEdition.EDITION_1, true, null)?.consentGiven, "0.5.x unchanged")
    }

    @Test
    fun theDeletionAnswersLocalRevokedIsReadOnEditionOneOnly() {
        assertTrue(readsLocalRevoked(NodeEdition.EDITION_1))
        assertFalse(readsLocalRevoked(NodeEdition.EDITION_2))
        assertFalse(readsLocalRevoked(NodeEdition.UNKNOWN))
    }

    @Test
    fun theSetupAnswersNotAppliedMemberIsReadOrAbsent() {
        val data = kotlinx.serialization.json.Json.parseToJsonElement(
            """{"status":"completed","trace_capture_not_applied":{"error":"capture_switch_is_node_config","message":"m","requested":true,"switch":"unset"}}""",
        ) as kotlinx.serialization.json.JsonObject
        assertEquals(CaptureNotApplied(switch = "unset", requested = true), TraceCaptureWire.readNotApplied(data))
        val none = kotlinx.serialization.json.Json.parseToJsonElement("""{"status":"completed"}""") as kotlinx.serialization.json.JsonObject
        assertNull(TraceCaptureWire.readNotApplied(none))
        assertNull(TraceCaptureWire.readNotApplied(null))
    }

    // ── The client's two node calls ──────────────────────────────────────────

    @Test
    fun readingTheSwitchAsksTheNodeWithTheOwnerSession() = runBlocking {
        val node = Node().apply { get = { Reply(200, """{"key":"traces.capture","value":true,"version":1,"updated_by":"o","scope":"self","previous_version":null}""") } }
        assertEquals(CaptureSetting.ON, api(node).getTraceCapture("http://node.test:4243"))
        assertEquals(listOf("GET /v1/config/traces.capture"), node.calls)
        assertEquals("Bearer owner-tok", node.auths.single())
    }

    @Test
    fun readAnswersFalseFourOhFourForbiddenAndNoAnswer() = runBlocking {
        val node = Node()
        val c = api(node)
        node.get = { Reply(200, """{"value":false}""") }
        assertEquals(CaptureSetting.OFF, c.getTraceCapture("http://node.test:4243"))
        node.get = { Reply(404, """{"error":"not set"}""") }
        assertEquals(CaptureSetting.OFF, c.getTraceCapture("http://node.test:4243"), "unset is off")
        node.get = { Reply(403, """{"error":"no owner","reason_id":"config.node_unowned"}""") }
        assertEquals(CaptureSetting.NOT_KNOWN, c.getTraceCapture("http://node.test:4243"))
        node.get = { Reply(503, "") }
        assertEquals(CaptureSetting.NOT_KNOWN, c.getTraceCapture("http://node.test:4243"))
        node.get = { null }
        assertEquals(CaptureSetting.NOT_KNOWN, c.getTraceCapture("http://node.test:4243"), "no answer is not off")
    }

    @Test
    fun writingSendsOnlyTheValueToTheNodeBase() = runBlocking {
        val node = Node()
        assertEquals(CaptureWrite.Done(true), api(node).putTraceCapture(true, "http://node.test:4243"))
        assertEquals(listOf("PUT /v1/config/traces.capture"), node.calls)
        assertEquals(listOf("node.test"), node.hosts, "the node's base, not the agent's")
        assertEquals("""{"value":true}""", node.bodies.single())
        assertEquals("Bearer owner-tok", node.auths.single())
        assertEquals(CaptureWrite.Done(false), api(node).putTraceCapture(false, "http://node.test:4243"))
        assertEquals("""{"value":false}""", node.bodies.last())
    }

    @Test
    fun aRefusedWriteKeepsStatusAndReasonIdAndNotTheSentence() = runBlocking {
        val node = Node().apply { put = { Reply(403, """{"error":"Only the owner's own session may set this.","reason_id":"config.delegated_session"}""") } }
        val w = api(node).putTraceCapture(true, "http://node.test:4243")
        assertEquals(CaptureWrite.Refused(403, "config.delegated_session"), w)
        // today's refusal: a sentence and no id
        node.put = { Reply(403, """{"error":"no responsible party"}""") }
        assertEquals(CaptureWrite.Refused(403, null), api(node).putTraceCapture(true, "http://node.test:4243"))
    }

    @Test
    fun aBareFourOhFourOnTheWriteIsNotServedButOnTheReadItIsOff() = runBlocking {
        val node = Node().apply { put = { Reply(404, "") }; get = { Reply(404, "") } }
        assertEquals(CaptureWrite.NotServed, api(node).putTraceCapture(true, "http://node.test:4243"), "no route here")
        assertEquals(CaptureSetting.OFF, api(node).getTraceCapture("http://node.test:4243"), "the key unset is off")
        // a 404 that carries an answer is still a refusal
        node.put = { Reply(404, """{"error":"x","reason_id":"config.not_set"}""") }
        assertEquals(CaptureWrite.Refused(404, "config.not_set"), api(node).putTraceCapture(true, "http://node.test:4243"))
    }

    @Test
    fun aWriteWithNoAnswerIsNoAnswer() = runBlocking {
        val node = Node().apply { put = { null } }
        assertEquals(CaptureWrite.NoAnswer, api(node).putTraceCapture(true, "http://node.test:4243"))
    }

    // ── The Data screen's view model ─────────────────────────────────────────

    private fun lens(consent: Boolean, capture: Boolean?, present: Boolean) = LensIdentifierData(
        agentIdHash = "abcdef0123456789", agentId = "a", consentGiven = consent, consentTimestamp = null,
        traceLevel = null, tracesSent = 0, endpointUrl = null, captureOnAgent = capture,
        federationConsentsPresent = present,
    )

    private fun settings(consent: Boolean) = AccordSettingsData("abcdef0123456789", consent, null, null, null, 0, 0, 0)

    private class Calls {
        var nodeReads = 0
        val nodeWrites = mutableListOf<Boolean>()
        val agentWrites = mutableListOf<Pair<Boolean?, NodeEdition>>()
    }

    private fun dataVm(
        edition: NodeEdition,
        consent: Boolean = false,
        agentCapture: Boolean? = null,
        present: Boolean = agentCapture != null,
        read: suspend () -> CaptureSetting = { CaptureSetting.NOT_KNOWN },
        write: suspend (Boolean) -> CaptureWrite = { CaptureWrite.Done(it) },
        agent: suspend (Boolean?, NodeEdition) -> AccordSettingsUpdateResult = { _, _ -> AccordSettingsUpdateResult(true, "ok", emptyList()) },
        calls: Calls = Calls(),
    ): DataManagementViewModel = DataManagementViewModel(
        CIRISApiClient(baseUrl = "http://127.0.0.1:9"), SecureStorage(), EnvFileUpdater(),
        readLensIdentifier = { lens(consent, agentCapture, present) },
        readAccordSettings = { settings(consent) },
        edition = { edition },
        nodeUrl = { "http://node.test:4243" },
        readNodeCapture = { calls.nodeReads++; read() },
        writeNodeCapture = { _, v -> calls.nodeWrites += v; write(v) },
        writeAccordSettings = { c, _, e -> calls.agentWrites += (c to e); agent(c, e) },
    ).also { made += it }

    @Test
    fun onEdition2TheSwitchIsDrawnFromTheNodeNotFromConsentGiven() {
        val on = dataVm(NodeEdition.EDITION_2, consent = false, read = { CaptureSetting.ON }).also { it.refresh() }
        assertEquals(CaptureSetting.ON, on.capture.value, "consent_given false, the node says on")
        val off = dataVm(NodeEdition.EDITION_2, consent = true, read = { CaptureSetting.OFF }).also { it.refresh() }
        assertEquals(CaptureSetting.OFF, off.capture.value, "consent_given true, the node says off (404)")
    }

    @Test
    fun aSettingThatCouldNotBeReadIsNotKnown() {
        val vm = dataVm(NodeEdition.EDITION_2, consent = true, agentCapture = null, read = { throw RuntimeException("boom") }).also { it.refresh() }
        assertEquals(CaptureSetting.NOT_KNOWN, vm.capture.value)
        val viaAgent = dataVm(NodeEdition.EDITION_2, consent = false, agentCapture = true, read = { CaptureSetting.NOT_KNOWN }).also { it.refresh() }
        assertEquals(CaptureSetting.ON, viaAgent.capture.value, "the agent's federation_consents.capture is accepted")
    }

    @Test
    fun onEdition1NothingChanges() {
        val calls = Calls()
        val vm = dataVm(NodeEdition.EDITION_1, consent = true, calls = calls).also { it.refresh() }
        assertEquals(CaptureSetting.ON, vm.capture.value)
        assertEquals(0, calls.nodeReads, "the node's config route is not asked on 0.5.x")
        vm.setTraceCapture(false)
        assertEquals(listOf<Pair<Boolean?, NodeEdition>>(false to NodeEdition.EDITION_1), calls.agentWrites)
        assertTrue(calls.nodeWrites.isEmpty())
        assertNull(vm.captureWrite.value, "nothing is said about the node after an agent write")
    }

    @Test
    fun anEditionNotReadFollowsTheAgentsCaptureMemberAndNotConsentGiven() {
        // 0.6 agent, edition not read: consent_given false, the agent says capture is on.
        val vm = dataVm(NodeEdition.UNKNOWN, consent = false, agentCapture = true).also { it.refresh() }
        assertEquals(CaptureSetting.ON, vm.capture.value)
        // the agent sends the member as null: not known, whatever consent_given says
        val nul = dataVm(NodeEdition.UNKNOWN, consent = true, agentCapture = null, present = true).also { it.refresh() }
        assertEquals(CaptureSetting.NOT_KNOWN, nul.capture.value)
        // a 0.5.x agent has no member: consent_given as before
        val old = dataVm(NodeEdition.UNKNOWN, consent = true, present = false).also { it.refresh() }
        assertEquals(CaptureSetting.ON, old.capture.value)
    }

    @Test
    fun afterTheAgents409TheReReadIsTheNodesRowNotConsentGiven() {
        val calls = Calls()
        var row = CaptureSetting.OFF
        val vm = dataVm(
            NodeEdition.UNKNOWN, consent = false, agentCapture = true, calls = calls,
            read = { row },
            write = { row = CaptureSetting.ON; CaptureWrite.Done(it) },
            agent = { _, _ -> AccordSettingsUpdateResult(false, "409", emptyList(), captureRefusal = CaptureSwitchRefusal(true, "unset")) },
        ).also { it.refresh() }
        assertEquals(0, calls.nodeReads, "edition not read and no 409 yet: the agent's member is drawn")
        assertEquals(CaptureSetting.ON, vm.capture.value)
        vm.setTraceCapture(true)
        assertEquals(listOf(true), calls.nodeWrites)
        assertTrue(calls.nodeReads >= 1, "the node is asked for the re-read")
        assertEquals(CaptureSetting.ON, vm.capture.value)
    }

    // csd-case: CSD-039 capture=done
    @Test
    fun onEdition2TheToggleWritesTheNodeAndSendsTheAgentNothing() {
        val calls = Calls()
        val vm = dataVm(NodeEdition.EDITION_2, calls = calls).also { it.refresh() }
        vm.setTraceCapture(true)
        assertEquals(listOf(true), calls.nodeWrites)
        assertTrue(calls.agentWrites.isEmpty(), "consent_given is not sent")
        assertEquals(CaptureWrite.Done(true), vm.captureWrite.value)
    }

    // csd-case: CSD-039 capture=refused
    @Test
    fun aRefusedNodeWriteIsKeptWithItsReasonId() {
        val vm = dataVm(NodeEdition.EDITION_2, write = { CaptureWrite.Refused(403, "config.not_owner") }).also { it.refresh() }
        vm.setTraceCapture(true)
        assertEquals(CaptureWrite.Refused(403, "config.not_owner"), vm.captureWrite.value)
    }

    // csd-case: CSD-039 capture=failed
    @Test
    fun aNodeWriteWithNoAnswerIsKeptAsNoAnswer() {
        val vm = dataVm(NodeEdition.EDITION_2, write = { CaptureWrite.NoAnswer }).also { it.refresh() }
        vm.setTraceCapture(false)
        assertEquals(CaptureWrite.NoAnswer, vm.captureWrite.value)
    }

    // csd-case: CSD-039 capture=done
    @Test
    fun anAgentSaying409NodeConfigIsAnAnswerAndTheWriteGoesToTheNode() {
        val calls = Calls()
        val vm = dataVm(
            NodeEdition.UNKNOWN, calls = calls,
            agent = { _, _ -> AccordSettingsUpdateResult(false, "API error: HTTP 409", emptyList(), captureRefusal = CaptureSwitchRefusal(true, "unset")) },
        ).also { it.refresh() }
        vm.setTraceCapture(true)
        assertEquals(listOf(true), calls.nodeWrites)
        assertNull(vm.errorMessage.value, "not drawn as a failed save")
        assertEquals(CaptureWrite.Done(true), vm.captureWrite.value)
    }

    // ── The wizard: the node write after the claim ───────────────────────────

    private fun setupVm(node: Node, asked: Boolean): SetupViewModel {
        val vm = SetupViewModel(api(node), hasAgent = true, claimSettleTimeoutMs = 20_000).also { made += it }
        vm.setAnnounceOwnership(false)
        vm.setAccordMetricsConsent(asked)
        return vm
    }

    /** The node's calls already made when the agent's completion was asked, per run (CIRISClient#366). */
    private var callsAtCompletion: List<String>? = null

    private suspend fun SetupViewModel.runWith(result: SetupCompletionResult, node: Node? = null): SetupFormState {
        callsAtCompletion = null
        retryClaim(claimPinProvider = { "7F3K-Q9MZ" }, nodeCodeProvider = { "CIRIS-V1-NODE" }, submit = {
            if (callsAtCompletion == null) callsAtCompletion = node?.calls?.toList()
            result
        })
        return withContext(Dispatchers.Default) {
            withTimeout(15_000) {
                state.first { s ->
                    val p = s.ownershipClaim.setupComplete.phase
                    !s.ownershipClaim.inProgress && p != SetupCompletePhase.NOT_ASKED && p != SetupCompletePhase.ASKING
                }
            }
        }
    }

    private val notApplied = SetupCompletionResult(true, "ok", traceCaptureNotApplied = CaptureNotApplied("unset", true))

    // csd-case: CSD-147 capture=done @CSD-082(mode=agent)
    // csd-case: CSD-147 capture_result=applied @CSD-082(mode=agent)
    @Test
    fun theNodeRowIsWrittenAfterTheClaimAndBeforeTheCompletion() = runBlocking {
        val node = Node()
        val s = setupVm(node, asked = true).runWith(notApplied, node)
        assertEquals(StepOutcomeKind.DONE, s.ownershipClaim.capture.kind, "the node answered 200")
        val claimAt = node.calls.indexOf("POST /v1/setup/claim-remote")
        val putAt = node.calls.indexOf("PUT /v1/config/traces.capture")
        assertTrue(claimAt >= 0 && putAt > claimAt, "after the claim: ${node.calls}")
        // CIRISClient#366: a run-without-AI agent hands over to the node right after completing, so the
        // write is sent before the completion is asked, never after it.
        assertTrue("PUT /v1/config/traces.capture" in (callsAtCompletion ?: emptyList()), "before the completion: $callsAtCompletion")
        assertEquals(1, node.calls.count { it == "PUT /v1/config/traces.capture" }, "written once: ${node.calls}")
        assertEquals("""{"value":true}""", node.bodies[putAt])
        assertTrue(node.auths[putAt]?.startsWith("Bearer ") == true, "sent with a session")
        assertEquals(SetupCompletePhase.DONE, s.ownershipClaim.setupComplete.phase)
    }

    // csd-case: CSD-147 capture=refused @CSD-082(mode=agent)
    // csd-case: CSD-147 capture_result=refused @CSD-082(mode=agent)
    @Test
    fun aRefusedNodeWriteIsNotAppliedWithItsReasonAndHoldsTheLeave() = runBlocking {
        val node = Node().apply { put = { Reply(403, """{"error":"x","reason_id":"config.delegated_session"}""") } }
        val s = setupVm(node, asked = true).runWith(notApplied)
        val c = s.ownershipClaim
        assertEquals(StepOutcomeKind.REFUSED, c.capture.kind)
        assertEquals("config.delegated_session", c.capture.reasonId)
        assertEquals(403, c.capture.status)
        assertTrue(c.hasPendingStepNote, "the line is read before leaving")
        assertFalse(shouldAutoFinishSetup(c, addDevicePath = false, needsSetupComplete = true))
    }

    // csd-case: CSD-147 capture=failed @CSD-082(mode=agent)
    // csd-case: CSD-147 capture_result=failed @CSD-082(mode=agent)
    @Test
    fun aNodeWriteWithNoAnswerIsNeverDrawnAsApplied() = runBlocking {
        val node = Node().apply { put = { null } }
        val s = setupVm(node, asked = true).runWith(notApplied)
        assertEquals(StepOutcomeKind.FAILED, s.ownershipClaim.capture.kind)
        assertTrue(s.ownershipClaim.hasPendingStepNote)
    }

    // csd-case: CSD-147 capture_result=not_served @CSD-082(mode=agent)
    @Test
    fun aBareFourOhFourOnTheNodeRowIsNotServedAndNotARefusal() = runBlocking {
        val node = Node().apply { put = { Reply(404, "") } }
        val s = setupVm(node, asked = true).runWith(notApplied)
        assertEquals(StepOutcomeKind.NOT_SERVED, s.ownershipClaim.capture.kind)
        assertEquals(listOf("agent.test GET /v1/wa/deferrals"), node.hostCalls.filter { it.startsWith("agent.test") }, "only the base-link read goes to the agent (CSD-082 anchor); every node row went to the node base: ${node.hostCalls}")
    }

    // csd-case: CSD-147 capture=done @CSD-082(mode=agent)
    @Test
    fun theRowGoesToTheNodeBaseAndNotTheAgentsOwn() = runBlocking {
        val node = Node()
        setupVm(node, asked = true).runWith(notApplied)
        // The agent's own deferral list is read once for the template base link (CSD-082 anchor); nothing else is.
        assertEquals(listOf("agent.test GET /v1/wa/deferrals"), node.hostCalls.filter { it.startsWith("agent.test") }, "nothing but the base-link read went to the agent base: ${node.hostCalls}")
        assertTrue(node.hostCalls.any { it == "node.test PUT /v1/config/traces.capture" }, "the row went to the node base: ${node.hostCalls}")
    }

    @Test
    fun aSkippedClaimWithACaptureLineStillHasAWayOut() {
        val c = NodeOwnershipClaimState(
            skipped = true,
            capture = StepOutcome(StepOutcomeKind.FAILED, SetupViewModel.NO_OWNER_SESSION),
            setupComplete = SetupCompleteOutcome(SetupCompletePhase.DONE),
        )
        assertTrue("continue" in completeActions(c, needsSetupComplete = true))
        assertFalse(shouldAutoFinishSetup(c, addDevicePath = false, needsSetupComplete = true), "the line is read first")
        // a claim that landed with no session behind it: the same
        val landed = c.copy(skipped = false, claimed = true)
        assertTrue("continue" in completeActions(landed, needsSetupComplete = true))
        // nothing pending: no button, it leaves by itself
        val clean = landed.copy(capture = StepOutcome())
        assertFalse("continue" in completeActions(clean, needsSetupComplete = true))
    }

    @Test
    fun aRealTwoHundredBodyThroughCompleteSetupWithAndWithoutTheMember() = runBlocking {
        val req = ai.ciris.mobile.shared.models.CompleteSetupRequest(
            llm_provider = "openai", llm_api_key = "", template_id = "default",
            enabled_adapters = listOf("api"), system_admin_password = "p", admin_username = "u",
        )
        val node = Node().apply {
            complete = {
                Reply(200, """{"success":true,"data":{"status":"completed","message":"ok","username":"u","trace_capture_not_applied":{"error":"capture_switch_is_node_config","message":"m","config_key":"traces.capture","route":"/v1/config/traces.capture","requested":true,"switch":"unset"}}}""")
            }
        }
        val with = api(node).completeSetup(req)
        assertTrue(with.success)
        assertEquals("u", with.adminUserId)
        assertEquals(CaptureNotApplied(switch = "unset", requested = true), with.traceCaptureNotApplied)
        node.complete = { Reply(200, """{"success":true,"data":{"status":"completed","message":"ok","username":"u"}}""") }
        val without = api(node).completeSetup(req)
        assertTrue(without.success)
        assertNull(without.traceCaptureNotApplied)
    }

    @Test
    fun theRowIsWrittenWhetherOrNotTheCompletionSaysNotApplied() = runBlocking {
        // The write goes before the completion, so it cannot wait on what the completion says.
        val node = Node()
        val s = setupVm(node, asked = true).runWith(SetupCompletionResult(true, "ok"), node)
        assertEquals(StepOutcomeKind.DONE, s.ownershipClaim.capture.kind)
        assertEquals(1, node.calls.count { it == "PUT /v1/config/traces.capture" })
    }

    @Test
    fun ifTheyDidNotAskForTracesNothingIsWritten() = runBlocking {
        val node = Node()
        val s = setupVm(node, asked = false).runWith(notApplied)
        assertEquals(StepOutcomeKind.NONE, s.ownershipClaim.capture.kind)
        assertFalse("PUT /v1/config/traces.capture" in node.calls)
    }

    @Test
    fun noOwnerSessionMeansTheRowWasNotSentAndSaysSo() = runBlocking {
        val node = Node().apply { claim = { Reply(200, """{"wa_id":"wa-1","role":"SYSTEM_ADMIN"}""") } }
        val s = setupVm(node, asked = true).runWith(notApplied)
        assertEquals(StepOutcomeKind.FAILED, s.ownershipClaim.capture.kind)
        assertEquals(SetupViewModel.NO_OWNER_SESSION, s.ownershipClaim.capture.reasonId)
        assertFalse("PUT /v1/config/traces.capture" in node.calls)
    }
}
