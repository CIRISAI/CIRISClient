package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.safety.AgeBand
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
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The self-claim path against a node answering in process (CODE BATCH B review F11):
 * the age write's outcomes through the real client, the settle timeout on the
 * new-ID path (both branches), and that no log line carries the person's age answer.
 */
class SetupSelfClaimEngineTest {

    private class Reply(val status: Int, val body: String)

    /** A node that answers by path; a null answer never comes (the call hangs until cancelled). */
    private class Node {
        val calls = mutableListOf<String>()
        var claim: () -> Reply? = { Reply(200, """{"wa_id":"wa-1","role":"SYSTEM_ADMIN","access_token":"tok-owner"}""") }
        var age: () -> Reply? = { Reply(200, """{"ok":true}""") }
        /** GET /v1/setup/owned-nodes and /v1/setup/status, asked after a refused mint (CSD-082 owner probe). A bare 404 plays a node older than the route. */
        var owned: () -> Reply = { Reply(404, "") }
        var setupStatus: () -> Reply = { Reply(200, """{"data":{"setup_required":true}}""") }
        /** A node with no owner: the probe finds nothing, and the mint's own failure stands. */
        fun fresh() { owned = { Reply(200, """{"owner":null,"nodes":[]}""") } }
        /** The capacity-analysis route, by verb. A null answer never comes. */
        var capacity: (String) -> Reply? = { verb ->
            if (verb == "GET") Reply(200, """{"scope":"analyze:capacity","for_key":"k-agent","stance":"granted","row":null}""")
            else Reply(200, """{"scope":"analyze:capacity","for_key":"k-agent","stance":"granted","row":"row-1"}""")
        }
        val bodies = mutableMapOf<String, String>()
        val auths = mutableMapOf<String, String?>()
        var mint: () -> Reply? = { Reply(200, """{"key_id":"k-1","fedcode":"CIRIS-V2-X"}""") }

        val engine = object : HttpClientEngineBase("scripted-node") {
            override val config = HttpClientEngineConfig()
            override val dispatcher: CoroutineDispatcher get() = Dispatchers.Default
            override val supportedCapabilities: Set<HttpClientEngineCapability<*>> = setOf(HttpTimeoutCapability)

            @OptIn(InternalAPI::class)
            override suspend fun execute(data: HttpRequestData): HttpResponseData {
                val path = data.url.encodedPath
                calls += "${data.method.value} $path"
                val body = when (val b = data.body) {
                    is TextContent -> b.text
                    is OutgoingContent.ByteArrayContent -> b.bytes().decodeToString()
                    else -> ""
                }
                val reply: Reply? = when (path) {
                    "/v1/self/identity" -> mint()
                    "/v1/self/consent/capacity-analysis" -> {
                        bodies["${data.method.value} $path"] = body
                        auths["${data.method.value} $path"] = data.headers["Authorization"]
                        capacity(data.method.value)
                    }
                    "/v1/setup/claim-remote" -> claim()
                    "/v1/self/age" -> { bodies["POST $path"] = body; age() }
                    "/v1/setup/owned-nodes" -> owned()
                    "/v1/setup/status" -> setupStatus()
                    else -> Reply(404, "")
                }
                if (reply == null) awaitCancellation()
                return HttpResponseData(
                    HttpStatusCode.fromValue(reply.status), GMTDate(),
                    Headers.build { append("Content-Type", "application/json") },
                    HttpProtocolVersion.HTTP_1_1, ByteReadChannel(reply.body.encodeToByteArray()), callContext(),
                )
            }
        }
    }

    private val made = mutableListOf<SetupViewModel>()
    private var savedUrl: String = ""

    @BeforeTest fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        savedUrl = CIRISApiClient.LOCAL_NODE_URL
        CIRISApiClient.setLocalNodeUrl("http://node.test:4243")
    }

    @AfterTest fun tearDown() {
        made.forEach { it.resetState() }
        stopViewModels(made)
        CIRISApiClient.setLocalNodeUrl(savedUrl)
        Dispatchers.resetMain()
    }

    private fun vm(
        node: Node, settleMs: Long = 90_000, band: AgeBand? = AgeBand.ADULT,
        ownerProbe: (suspend () -> ai.ciris.mobile.shared.models.NodeOwnershipProbe)? = null,
        edition: ai.ciris.mobile.shared.models.capability.NodeEdition? = null,
    ): SetupViewModel {
        val api = CIRISApiClient("http://node.test:4243", "setup-tok", node.engine)
        val provider: (suspend () -> ai.ciris.mobile.shared.models.capability.NodeEdition)? = edition?.let { e -> suspend { e } }
        val vm = SetupViewModel(api, hasAgent = false, claimSettleTimeoutMs = settleMs, ownerProbeProvider = ownerProbe, nodeEditionProvider = provider).also { made += it }
        if (band != null) vm.setAgeRange(band)
        vm.setAnnounceOwnership(false)
        vm.setAccordMetricsConsent(false)
        return vm
    }

    private suspend fun SetupViewModel.run(): SetupFormState {
        retryClaim(claimPinProvider = { "7F3K-Q9MZ" }, nodeCodeProvider = { "CIRIS-V1-NODE" }, submit = { SetupCompletionResult(true, "ok") })
        return withContext(Dispatchers.Default) {
            withTimeout(15_000) { state.first { s -> !s.ownershipClaim.inProgress && !s.isSubmitting && s.ownershipClaim.let { it.claimed || it.error != null } } }
        }
    }

    /** Everything printed while [body] runs, both streams. */
    private fun captured(body: () -> Unit): String {
        val out = ByteArrayOutputStream()
        val err = ByteArrayOutputStream()
        val o = System.out
        val e = System.err
        System.setOut(PrintStream(out, true)); System.setErr(PrintStream(err, true))
        try { body() } finally { System.setOut(o); System.setErr(e) }
        return out.toString() + err.toString()
    }

    // ── The age write's outcomes ─────────────────────────────────────────────

    // csd-case: CSD-147 age=done @CSD-083(mode=node)
    // csd-case: CSD-147 age_result=recorded @CSD-083(mode=node)
    @Test
    fun theWizardSendsOnlyBandsTheNodeTakes() = runBlocking<Unit> {
        val takes = setOf("minor", "under_13", "13_15", "16_17", "adult")
        assertEquals(takes, AgeBandWire.TOKENS)
        // Every enum value maps into the set. A minor never reaches the claim (the fail-secure under-18 gate
        // stops a self-claim, CSD-083), so its token is checked at the mapping; an adult goes through the wire.
        for (b in AgeBand.values()) assertTrue(AgeBandWire.tokenOf(b) in takes, "band $b maps outside the set")
        val node = Node()
        val s = vm(node, band = AgeBand.ADULT).run()
        val sent = Regex(""""band":"([^"]*)"""").find(node.bodies["POST /v1/self/age"] ?: "")?.groupValues?.get(1)
        assertEquals("adult", sent)
        assertTrue(sent in takes)
        assertEquals(StepOutcomeKind.DONE, s.ownershipClaim.age.kind)
        assertFalse(AgeBandWire.sendable("child"))
        assertFalse(AgeBandWire.sendable(null))
        assertFalse(AgeBandWire.sendable("Adult"))
    }

    @Test
    fun aBandOutsideTheSetIsNeverSent() = runBlocking<Unit> {
        val node = Node()
        val api = CIRISApiClient("http://node.test:4243", "setup-tok", node.engine)
        assertFailsWith<IllegalArgumentException> { api.setAgeSelf("teen", "http://node.test:4243", "t") }
        assertFalse("POST /v1/self/age" in node.calls, "nothing outside the set reaches the node")
    }

    // csd-case: CSD-147 age_result=recorded @CSD-083(mode=node)
    // csd-case: CSD-147 age_result=refused @CSD-083(mode=node)
    @Test
    fun youToldUsIsDrawnFromOurOwn200NotFromARead() = runBlocking<Unit> {
        val node = Node()
        val s = vm(node, band = AgeBand.ADULT).run()
        assertEquals("adult", s.ownershipClaim.ageRecordedBand)
        assertFalse("GET /v1/self/age" in node.calls, "the age is never read back to draw it")
        // a refused write records nothing to draw
        val refused = Node().apply { age = { Reply(403, """{"error":"nope","reason_id":"auth.owner_gate.not_owner"}""") } }
        val s2 = vm(refused, band = AgeBand.ADULT).run()
        assertEquals(null, s2.ownershipClaim.ageRecordedBand)
        assertEquals(StepOutcomeKind.REFUSED, s2.ownershipClaim.age.kind)
        assertEquals("auth.owner_gate.not_owner", s2.ownershipClaim.age.reasonId)
    }

    @Test
    fun aTakenAgeAnswerIsDone() = runBlocking<Unit> {
        val node = Node()
        val s = vm(node).run()
        assertEquals(StepOutcomeKind.DONE, s.ownershipClaim.age.kind)
        assertTrue("POST /v1/self/age" in node.calls)
    }

    @Test
    fun anEmptyFourOhFourIsNotServedAndSetupGoesOn() = runBlocking<Unit> {
        val node = Node().apply { age = { Reply(404, "") } }
        val s = vm(node).run()
        assertEquals(StepOutcomeKind.NOT_SERVED, s.ownershipClaim.age.kind)
        assertTrue(s.ownershipClaim.claimed)
        assertNotNullAndPending(s)
    }

    private fun assertNotNullAndPending(s: SetupFormState) {
        assertTrue(s.ownershipClaim.hasPendingStepNote, "the line is read before leaving")
        assertFalse(shouldAutoFinishSetup(s.ownershipClaim, addDevicePath = false))
    }

    @Test
    fun aFourOhFourWithABodyIsAnOrdinaryRefusal() = runBlocking<Unit> {
        val node = Node().apply { age = { Reply(404, """{"detail":"Not Found"}""") } }
        val s = vm(node).run()
        assertEquals(StepOutcomeKind.REFUSED, s.ownershipClaim.age.kind)
        assertEquals("http.404", s.ownershipClaim.age.reasonId)
    }

    @Test
    fun aRefusalKeepsTheNodesReasonId() = runBlocking<Unit> {
        val node = Node().apply { age = { Reply(403, """{"error":"nope","reason_id":"auth.owner_gate.not_owner"}""") } }
        val s = vm(node).run()
        assertEquals(StepOutcomeKind.REFUSED, s.ownershipClaim.age.kind)
        assertEquals("auth.owner_gate.not_owner", s.ownershipClaim.age.reasonId)
    }

    @Test
    fun noOwnerSessionMeansTheAgeAnswerWasNotSent() = runBlocking<Unit> {
        val node = Node().apply { claim = { Reply(200, """{"wa_id":"wa-1","role":"SYSTEM_ADMIN"}""") } }
        val s = vm(node).run()
        assertEquals(StepOutcomeKind.FAILED, s.ownershipClaim.age.kind)
        assertEquals(SetupViewModel.NO_OWNER_SESSION, s.ownershipClaim.age.reasonId)
        assertFalse("POST /v1/self/age" in node.calls, "nothing was sent")
    }

    // ── The mint before the claim (alias_held carries on; anything else ends the attempt) ──

    private fun held(alias: String = "alice", backend: String = "software", keyId: String? = "k-held", active: Boolean = true) =
        Reply(409, """{"error":"This home already has a key with that name.","reason_id":"self_identity.alias_held","detail":"alice","held":{"alias":"$alias","backend":"$backend","key_id":${keyId?.let { "\"$it\"" } ?: "null"},"active":$active}}""")

    private suspend fun heldRun(r: Reply, hardware: Boolean = false): Pair<Node, SetupFormState> {
        val node = Node().apply { mint = { r } }
        val v = vm(node).also { if (hardware) it.setSecureWith2FA(true) }
        return node to v.run()
    }

    // csd-case: CSD-147 held_key=ok @CSD-083(mode=node)
    @Test
    fun aHeldKeyTheNodeConfirmsAsTheChosenOneStillClaimsOnce() = runBlocking<Unit> {
        val (node, s) = heldRun(held())
        val c = s.ownershipClaim
        assertTrue(c.claimed, "the claim goes on with the held key: ${c.error}")
        assertEquals(StepOutcome(StepOutcomeKind.DONE, SetupViewModel.ALIAS_HELD), c.mint)
        assertEquals("k-held", c.mintHeldKeyId, "the key id is drawn on the mint line")
        assertEquals(null, c.error, "no error line")
        assertEquals(1, node.calls.count { it == "POST /v1/self/identity" })
        assertEquals(1, node.calls.count { it == "POST /v1/setup/claim-remote" })
        assertTrue(s.federationIdentity.minted && s.federationIdentity.error == null)
    }

    @Test
    fun aHeldKeyWithNoKeyIdClaimsAndDrawsItsName() = runBlocking<Unit> {
        val (node, s) = heldRun(held(backend = "yubikey-1", keyId = null), hardware = true)
        assertTrue(s.ownershipClaim.claimed, "${s.ownershipClaim.error}")
        assertEquals(null, s.ownershipClaim.mintHeldKeyId)
        assertEquals("alice", s.ownershipClaim.mintHeldAlias)
        assertEquals(1, node.calls.count { it == "POST /v1/setup/claim-remote" })
    }

    // csd-case: CSD-147 held_key=ok @CSD-083(mode=node)
    @Test
    fun aHeldKeyThatIsNotTheActiveOneIsNotClaimedWith() = runBlocking<Unit> {
        val (node, s) = heldRun(held(active = false))
        assertFalse(s.ownershipClaim.claimed)
        assertEquals(StepOutcomeKind.REFUSED, s.ownershipClaim.mint.kind)
        assertTrue(s.ownershipClaim.errorRecoverable)
        assertEquals(ai.ciris.mobile.shared.localization.LocalizationHelper.getString("mobile.setup_alias_held_not_active"), s.ownershipClaim.error)
        assertFalse("POST /v1/setup/claim-remote" in node.calls, "ownership is not bound to a key nobody chose")
    }

    @Test
    fun aHeldSoftwareKeyIsNotClaimedWithWhenTheCustodyChosenIsHardware() = runBlocking<Unit> {
        val (node, s) = heldRun(held(backend = "software"), hardware = true)
        assertFalse(s.ownershipClaim.claimed)
        assertEquals(ai.ciris.mobile.shared.localization.LocalizationHelper.getString("mobile.setup_alias_held_wrong_kind"), s.ownershipClaim.error)
        assertFalse("POST /v1/setup/claim-remote" in node.calls)
        // the same key with a hardware kind goes on
        val (ok, s2) = heldRun(held(backend = "pkcs11:yk", keyId = "k-yk"), hardware = true)
        assertTrue(s2.ownershipClaim.claimed)
        assertEquals(1, ok.calls.count { it == "POST /v1/setup/claim-remote" })
    }

    // csd-case: CSD-147 held_key=failed @CSD-083(mode=node)
    @Test
    fun aRefusalWithNoHeldMemberIsNotClaimedWith() = runBlocking<Unit> {
        val (node, s) = heldRun(Reply(409, """{"error":"This home already has a key with that name.","reason_id":"self_identity.alias_held","detail":"alice"}"""))
        assertFalse(s.ownershipClaim.claimed)
        assertEquals(StepOutcomeKind.REFUSED, s.ownershipClaim.mint.kind)
        assertEquals(ai.ciris.mobile.shared.localization.LocalizationHelper.getString("mobile.setup_alias_held_unverified"), s.ownershipClaim.error)
        assertFalse("POST /v1/setup/claim-remote" in node.calls)
    }

    // csd-case: CSD-147 mint=refused @CSD-083(mode=node)
    // csd-case: CSD-147 mint_result=refused @CSD-083(mode=node)
    @Test
    fun anyOtherMintRefusalEndsTheAttemptBeforeTheClaim() = runBlocking<Unit> {
        val node = Node().apply { mint = { Reply(403, """{"error":"owner only","reason_id":"auth.owner_gate.not_owner"}""") } }
        node.fresh()
        val s = vm(node).run()
        val c = s.ownershipClaim
        assertFalse(c.claimed)
        assertEquals(StepOutcome(StepOutcomeKind.REFUSED, "auth.owner_gate.not_owner", 403), c.mint)
        assertTrue(c.error!!.startsWith("Could not create your federation identity"), "error: ${c.error}")
        assertTrue(c.errorRecoverable)
        assertFalse("POST /v1/setup/claim-remote" in node.calls, "claim-remote is not called")
    }

    // csd-case: CSD-147 owner_probe=ok @CSD-083(mode=node)
    // csd-case: CSD-147 mint=refused @CSD-083(mode=node)
    @Test
    fun aRefusedMintOnANodeThatCannotSayWhoOwnsItIsSettledAsTooOldAndStillSendsNoClaim() = runBlocking<Unit> {
        // CSD-082 owner probe: a bare 404 on owned-nodes is claim.node_too_old. The claim is still never sent.
        val node = Node().apply { mint = { Reply(403, """{"error":"owner only","reason_id":"auth.owner_gate.not_owner"}""") } }
        val s = vm(node).run()
        assertFalse(s.ownershipClaim.claimed)
        assertEquals("claim.node_too_old", s.ownershipClaim.errorId)
        assertFalse("POST /v1/setup/claim-remote" in node.calls)
    }

    // csd-case: CSD-147 mint=refused @CSD-083(mode=node)
    @Test
    fun aMintRefusalWithNoIdIsStillARefusalNotAliasHeld() = runBlocking<Unit> {
        val node = Node().apply { mint = { Reply(409, """{"error":"conflict"}""") } }
        node.fresh()
        val s = vm(node).run()
        assertFalse(s.ownershipClaim.claimed)
        assertEquals(StepOutcomeKind.REFUSED, s.ownershipClaim.mint.kind)
        assertFalse("POST /v1/setup/claim-remote" in node.calls)
    }

    // csd-case: CSD-147 mint=failed @CSD-083(mode=node)
    // csd-case: CSD-147 mint_result=failed @CSD-083(mode=node)
    @Test
    fun aMintThatFailsWithoutARefusalIsAFailureAsBefore() = runBlocking<Unit> {
        val node = Node().apply { mint = { Reply(200, "this is not json") } }
        node.fresh()
        val s = vm(node).run()
        val c = s.ownershipClaim
        assertFalse(c.claimed)
        assertEquals(StepOutcome(StepOutcomeKind.FAILED), c.mint)
        assertTrue(c.error!!.startsWith("Could not create your federation identity"), "error: ${c.error}")
        assertFalse("POST /v1/setup/claim-remote" in node.calls)
    }

    // ── Trace consent on 0.6: one POST to the node, never the canonical lookup ──

    private val cap = "/v1/self/consent/capacity-analysis"
    private val e2 = ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2

    private fun yesVm(node: Node, edition: ai.ciris.mobile.shared.models.capability.NodeEdition) =
        vm(node, edition = edition).also { it.setAccordMetricsConsent(true); it.setTraceAnalyze(true) }

    @Test
    fun onEdition2TheYesPostsAnEmptyBodyOnceWithTheOwnerSession() = runBlocking<Unit> {
        val node = Node()
        val s = yesVm(node, e2).run()
        assertEquals(1, node.calls.count { it == "POST $cap" })
        assertEquals("{}", node.bodies["POST $cap"])
        assertEquals("Bearer tok-owner", node.auths["POST $cap"], "the owner session the claim returned")
        assertEquals(StepOutcome(StepOutcomeKind.DONE), s.ownershipClaim.analysis)
        assertFalse(node.calls.any { it.contains("canonical/servers") || it.contains("/v1/federation/consent") }, "no canonical lookup on 0.6")
        assertFalse(node.calls.any { it == "GET $cap" }, "no re-read after an answer")
    }

    @Test
    fun onEdition2AYesWithoutTheScoredBoxSendsNothingAndSaysSo() = runBlocking<Unit> {
        val node = Node()
        val v = vm(node, edition = e2).also { it.setAccordMetricsConsent(true) } // traces Yes, "be scored" not ticked
        val s = v.run()
        assertFalse(node.calls.any { it.endsWith(cap) || it.contains("canonical") || it.contains("/v1/federation/consent") }, "calls: ${node.calls}")
        assertEquals(StepOutcome(StepOutcomeKind.DONE, ANALYSIS_NOT_ASKED), s.ownershipClaim.analysis)
        assertFalse(s.ownershipClaim.hasPendingStepNote, "nothing to read: scoring was not asked for")
        // with the box ticked as well, one POST
        val ticked = Node()
        yesVm(ticked, e2).run()
        assertEquals(1, ticked.calls.count { it == "POST $cap" })
    }

    @Test
    fun onEdition1TheYesKeepsTheOldCall() = runBlocking<Unit> {
        val node = Node()
        yesVm(node, ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_1).run()
        assertTrue("GET /v1/accord/canonical/servers" in node.calls, "calls: ${node.calls}")
        assertFalse(node.calls.any { it.endsWith(cap) })
    }

    @Test
    fun anUnreadEditionSendsNothingAndSaysNotKnown() = runBlocking<Unit> {
        val node = Node()
        val s = yesVm(node, ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN).run()
        assertFalse(node.calls.any { it.endsWith(cap) || it.contains("canonical") || it.contains("/v1/federation/consent") })
        assertEquals(StepOutcome(StepOutcomeKind.FAILED, ANALYSIS_EDITION_UNKNOWN), s.ownershipClaim.analysis)
        assertTrue(s.ownershipClaim.hasPendingStepNote)
    }

    @Test
    fun eachRefusalKeepsItsReasonId() = runBlocking<Unit> {
        for ((status, id) in listOf(
            403 to "consent.consent_signer_not_owner", 409 to "consent.single_key_node", 409 to "consent.agent_binding_held",
            503 to "consent.agent_binding_failed", 409 to "consent.consent_row_invalid", 409 to "consent.consent_put_refused",
            503 to "consent.store_unavailable",
        )) {
            val node = Node().apply { capacity = { Reply(status, """{"error":"x","reason_id":"$id"}""") } }
            val s = yesVm(node, e2).run()
            assertEquals(StepOutcome(StepOutcomeKind.REFUSED, id, status), s.ownershipClaim.analysis, id)
            assertEquals(1, node.calls.count { it == "POST $cap" }, "never re-sent: $id")
            assertFalse(node.calls.any { it == "GET $cap" }, "a refusal is an answer: $id")
            assertTrue(s.ownershipClaim.claimed, "setup goes on")
        }
    }

    @Test
    fun noAnswerReadsOnceAndNeverResends() = runBlocking<Unit> {
        // a 5xx with no id, then the read says granted: it took
        val took = Node().apply { capacity = { v -> if (v == "POST") Reply(503, "") else Reply(200, """{"stance":"granted"}""") } }
        assertEquals(StepOutcome(StepOutcomeKind.DONE), yesVm(took, e2).run().ownershipClaim.analysis)
        assertEquals(1, took.calls.count { it == "POST $cap" })
        assertEquals(1, took.calls.count { it == "GET $cap" })

        // the read says it did not
        val notTaken = Node().apply { capacity = { v -> if (v == "POST") Reply(502, "") else Reply(200, """{"stance":"unspecified"}""") } }
        val s2 = yesVm(notTaken, e2).run()
        assertEquals(StepOutcome(StepOutcomeKind.FAILED, ANALYSIS_NOT_GRANTED), s2.ownershipClaim.analysis)
        assertEquals(1, notTaken.calls.count { it == "GET $cap" })

        // the read fails too: not known, no id
        val blind = Node().apply { capacity = { v -> if (v == "POST") Reply(503, "") else Reply(503, "") } }
        val s3 = yesVm(blind, e2).run()
        assertEquals(StepOutcome(StepOutcomeKind.FAILED), s3.ownershipClaim.analysis)
        assertEquals(1, blind.calls.count { it == "POST $cap" })
        assertEquals(1, blind.calls.count { it == "GET $cap" })
    }

    @Test
    fun aBareFourOhFourIsNotOnThisNode() = runBlocking<Unit> {
        val node = Node().apply { capacity = { Reply(404, "") } }
        val s = yesVm(node, e2).run()
        assertEquals(StepOutcomeKind.NOT_SERVED, s.ownershipClaim.analysis.kind)
        assertEquals(1, node.calls.count { it == "POST $cap" })
    }

    // ── Age on 0.6, before its producer lands ──

    @Test
    fun aFiveOhOneAgeAwaitsPersistIsNotRecordedYetAndSetupGoesOn() = runBlocking<Unit> {
        val node = Node().apply { age = { Reply(501, """{"error":"awaits persist","reason_id":"self.age_awaits_persist"}""") } }
        val s = vm(node).run()
        val c = s.ownershipClaim
        assertEquals(StepOutcome(StepOutcomeKind.NOT_SERVED, SetupViewModel.AGE_AWAITS_PERSIST, 501), c.age)
        assertTrue(c.claimed, "the claim stands and the wizard goes on to complete")
        assertEquals(null, c.error)
        assertEquals(null, s.ageRange.error, "not drawn as a failure of the answer")
        assertTrue(c.hasPendingStepNote, "the line is read before leaving")
        // a bare 404 stays NOT_SERVED with no id, as before
        val bare = Node().apply { age = { Reply(404, "") } }
        assertEquals(StepOutcome(StepOutcomeKind.NOT_SERVED, null, 404), vm(bare).run().ownershipClaim.age)
    }

    // ── A claim with no answer is "not known" until the owner is read ────────

    private fun probe(p: ai.ciris.mobile.shared.models.NodeOwnershipProbe) = suspend { p }
    private fun known(o: ai.ciris.mobile.shared.models.NodeOwnership) = ai.ciris.mobile.shared.models.NodeOwnershipProbe.Known(o)

    @Test
    fun aClaimThatGotNoAnswerAndTheReadFindsAnOwnerIsSaidAsOwnedWithNoRetry() = runBlocking<Unit> {
        val node = Node().apply { claim = { Reply(503, "") } }
        val s = vm(node, ownerProbe = probe(known(ai.ciris.mobile.shared.models.NodeOwnership.CLAIMED))).run()
        val c = s.ownershipClaim
        assertFalse(c.claimed)
        assertEquals(ai.ciris.mobile.shared.models.OwnedNodeClaim.ALREADY_CLAIMED, c.errorId)
        assertTrue(c.ownerSignIn)
        assertFalse(c.errorRecoverable, "no Retry over a node that has an owner")
    }

    @Test
    fun aClaimThatGotNoAnswerAndTheReadFindsNoOwnerOffersRetry() = runBlocking<Unit> {
        val node = Node().apply { claim = { Reply(503, "") } }
        val s = vm(node, ownerProbe = probe(known(ai.ciris.mobile.shared.models.NodeOwnership.FRESH))).run()
        val c = s.ownershipClaim
        assertFalse(c.claimed)
        assertTrue(c.errorRecoverable, "the read shows no owner: Retry is true")
        assertNotNull(c.error)
        assertEquals(1, node.calls.count { it == "POST /v1/setup/claim-remote" }, "never retried by itself")
    }

    @Test
    fun aClaimThatGotNoAnswerAndAReadThatGotNoAnswerStaysNotKnownWithNoRetry() = runBlocking<Unit> {
        val node = Node().apply { claim = { Reply(503, "") } }
        val s = vm(node, ownerProbe = probe(ai.ciris.mobile.shared.models.NodeOwnershipProbe.Unknown("no answer"))).run()
        val c = s.ownershipClaim
        assertEquals(SetupViewModel.CLAIM_NOT_KNOWN, c.errorId)
        assertFalse(c.errorRecoverable)
        assertFalse(c.claimed)
        assertEquals(1, node.calls.count { it == "POST /v1/setup/claim-remote" })
    }

    // ── No log line carries the age answer or the claim's secrets ────────────

    @Test
    fun noLogLineCarriesTheAgeAnswer() {
        val log = captured {
            runBlocking {
                for (age in listOf<() -> Reply?>(
                    { Reply(200, "{}") },
                    { Reply(404, "") },
                    { Reply(403, """{"error":"band adult refused","reason_id":"auth.x"}""") },
                )) {
                    val node = Node().apply { this.age = age }
                    vm(node).run()
                }
            }
        }
        assertTrue(log.isNotBlank(), "something was logged, so the check is not vacuous")
        assertFalse(log.contains("band=", ignoreCase = true), "no band= in any line")
        assertFalse(log.contains("adult", ignoreCase = true), "the answer never reaches a log line")
        assertFalse(log.contains("7F3K-Q9MZ"), "the claim PIN is never logged")
    }

    // ── The settle timeout on the new-ID path ────────────────────────────────

    @Test
    fun aClaimThatNeverAnswersEndsAsFailedAndIsRetryable() = runBlocking<Unit> {
        val node = Node().apply { claim = { null } }
        val s = vm(node, settleMs = 200).run()
        val c = s.ownershipClaim
        assertFalse(c.claimed)
        assertFalse(c.inProgress)
        assertEquals(SetupViewModel.CLAIM_SETTLE_TIMEOUT, c.errorId)
        assertTrue(c.errorRecoverable, "Retry is offered")
        assertNotNull(c.error)
    }

    @Test
    fun aFollowUpThatNeverAnswersLeavesTheClaimStandingAndNamesTheStep() = runBlocking<Unit> {
        val node = Node().apply { age = { null } }
        val s = vm(node, settleMs = 300).run()
        val c = s.ownershipClaim
        assertTrue(c.claimed, "the node confirmed the claim")
        assertFalse(c.inProgress)
        assertEquals(StepOutcomeKind.FAILED, c.age.kind)
        assertEquals(SetupViewModel.STEP_TIMED_OUT, c.age.reasonId)
    }
}
