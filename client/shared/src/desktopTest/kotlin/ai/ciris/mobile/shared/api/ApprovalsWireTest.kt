package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.approvals.BudgetGrantError
import ai.ciris.mobile.shared.approvals.BudgetGrantOutcome
import ai.ciris.mobile.shared.approvals.CIRISApprovalsApi
import ai.ciris.mobile.shared.approvals.TicketUpdateOutcome
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.models.ClientMode
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.viewmodels.IdentityResolveOutcome
import ai.ciris.mobile.shared.viewmodels.ProposalDecision
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

/**
 * **A decision without an answer is not a no, and a no keeps its reason** (CSD-041, CIRISClient#688). The real client
 * against a real socket that answers a decision the ways the AI assistant and the device do, or hangs up.
 */
class ApprovalsWireTest {

    private var status = 200
    private var body = ""
    private var hangUp = false
    private val asked = mutableListOf<String>()
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            ex.requestBody.use { it.readBytes() }
            synchronized(asked) { asked += "${ex.requestMethod} ${ex.requestURI.path}" }
            if (!hangUp) {
                val bytes = body.toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
                if (bytes.isNotEmpty()) ex.responseBody.write(bytes)
            }
            ex.close()
        }
        start()
    }
    private val client = CIRISApiClient("http://127.0.0.1:${server.address.port}", "tok").apply { setAccessToken("tok", from = baseUrl) }

    private val savedWords = LocalizationHelper.getManager()

    /** Whether a reason has a sentence is asked of the bundle, as in the app. */
    @BeforeTest fun words() = LocalizationHelper.setManager(FirstRunKit.english)

    @AfterTest fun stop() {
        server.stop(0)
        LocalizationHelper.setManager(savedWords)
        // One 429 and the app holds back what it asks of any server on this computer, in later tests too.
        runBlocking { AgentRateGovernor.resetForTests() }
    }

    private fun answers(status: Int, body: String) { this.status = status; this.body = body; hangUp = false }

    /** Both resolves, as the page is told of them. */
    private fun resolves(): List<IdentityResolveOutcome> = runBlocking {
        listOf(
            assertFailsWith<Exception> { client.resolveDeferral("d1", "approve", "It is safe") },
            assertFailsWith<Exception> { client.resolveIdentityDeferral("d1", "reject", "No", null) },
        ).map { IdentityResolveOutcome.of(it) }
    }

    private fun start(): TicketUpdateOutcome = runBlocking { client.updateTicketStatus("t1", "pending", null, "blocked") }

    private fun grant(): BudgetGrantOutcome = runBlocking { client.grantTicketBudget("t1", "25.00", "USDC", "The fee", 24) }

    // csd-case: CSD-041 deferrals.answer=not_here
    @Test
    fun aListThisDeviceDoesNotServeIsNotAnEmptyOne() {
        for (s in DEFERRALS_UNSERVED) {
            answers(s, "")
            val thrown = assertFailsWith<RouteNotOnThisHost>("$s") { runBlocking { client.getDeferralList() } }
            assertIs<ReadFailure.NotOnThisNode>(ReadFailure.of(thrown))
        }
        answers(503, """{"detail":"Wise Authority service not available"}""")
        assertIs<ReadFailure.Failed>(ReadFailure.of(assertFailsWith<Exception> { runBlocking { client.getDeferralList() } }))
    }

    // csd-case: CSD-041 deferrals.answer=declined
    // csd-case: CSD-041 deferrals.answer=limited
    // csd-case: CSD-041 proposals.answer=declined
    // csd-case: CSD-041 proposals.answer=limited
    @Test
    fun aListThatIsRefusedIsNotOneThatFailedAndSaysWhy() {
        for ((status, body, why) in listOf(
            Triple(401, """{"detail":"Invalid session token"}""", RefusedText.SESSION_ENDED),
            Triple(429, """{"detail":"Too many requests. Please wait 12 seconds before trying again.","error":"rate_limit_exceeded","retry_after":12}""", RefusedText.TOO_MANY_REQUESTS),
        )) {
            answers(status, body)
            for ((list, ask) in listOf<Pair<String, suspend () -> Any>>(
                "deferrals" to { client.getDeferralList() },
                "proposals" to { CIRISApprovalsApi(client).fetchProposals() },
            )) {
                val thrown = assertFailsWith<Exception>("$list, $status") { runBlocking { ask() } }
                assertEquals(why, assertIs<ReadFailure.Refused>(ReadFailure.of(thrown), "$list, $status").textKey, list)
            }
        }
    }

    // csd-case: CSD-041 status.answer=not_here
    @Test
    fun noStatusIsMadeUpForADeviceWithoutAnAssistant() {
        client.setClientMode(ClientMode.NODE)
        assertFailsWith<RouteNotOnThisHost> { runBlocking { client.getWAStatus() } }
        assertEquals(emptyList(), asked, "and it is not asked for one")
    }

    // csd-case: CSD-041 approve=refused
    // csd-case: CSD-041 identity_reject=refused
    @Test
    fun aRefusedDecisionKeepsItsReasonAndTheAssistantsWords() {
        val said = "Failed to resolve deferral d1, it may have already been resolved"
        answers(400, """{"detail":{"error":{"code":"BAD_REQUEST","message":"$said","details":null}}}""")
        for (o in resolves()) assertEquals(null to said, assertIs<IdentityResolveOutcome.Refused>(o).refusal.let { it.reasonId to it.detail })

        answers(400, """{"error":{"code":"BAD_REQUEST","message":"digest","details":{"reason_id":"wa.base_link_digest_mismatch"}}}""")
        for (o in resolves()) assertEquals("wa.base_link_digest_mismatch", assertIs<IdentityResolveOutcome.Refused>(o).refusal.reasonId)

        answers(423, STOPPED)
        for (o in resolves()) assertEquals(RefusedText.STOPPED, assertIs<IdentityResolveOutcome.Refused>(o).textKey)
    }

    /** The device refuses the row that carries the decision, and the AI assistant passes its reason on. */
    @Test
    fun theOwnerIsNotToldThatTheyAreNotTheOwner() {
        for ((id, said, why) in listOf(
            Triple("deferral.no_identity", "the owner has no federation ID yet", "deferral.no_identity"),
            Triple("deferral.refused", "the store refused the row: unknown key", "deferral.refused"),
            Triple("deferral.digest_on_rejection", "a rejection approves no text", null),
            Triple("deferral.resolver_has_no_key", "signed in, but this node holds no key for you", RefusedText.NOT_THE_OWNER),
            Triple("deferral.delegated", "a delegated session cannot answer a deferral", RefusedText.NOT_THE_OWNER),
        )) {
            answers(403, rowRefused("FORBIDDEN", id, said, "refused"))
            for (o in resolves()) {
                val refused = assertIs<IdentityResolveOutcome.Refused>(o, id)
                assertEquals(why, refused.textKey, id)
                assertEquals("The resolution was not recorded: $id: $said", refused.refusal.detail, "its own words, for a reason without a sentence")
            }
        }
    }

    // csd-case: CSD-041 approve=failed
    // csd-case: CSD-041 identity_reject=failed
    // csd-case: CSD-041 start=failed
    // csd-case: CSD-041 grant=failed
    @Test
    fun aDecisionThatWasNotAnsweredIsNotANo() {
        for ((s, said) in listOf(500, 502, 503).map { it to """{"detail":"boom"}""" } + LOST_ITS_ASSISTANT.map { 502 to it }) {
            answers(s, said)
            assertEquals(List(2) { IdentityResolveOutcome.Unknown() }, resolves(), "$s $said")
            assertEquals(TicketUpdateOutcome.UNKNOWN, start(), "$s $said")
            assertEquals(BudgetGrantOutcome(false, BudgetGrantError.NO_ANSWER), grant(), "$s $said")
        }
        hangUp = true
        assertEquals(List(2) { IdentityResolveOutcome.Unknown() }, resolves(), "no answer at all")
        assertEquals(TicketUpdateOutcome.UNKNOWN, start())
        assertEquals(BudgetGrantOutcome(false, BudgetGrantError.NO_ANSWER), grant())

        answers(200, """{"data":{"unexpected":true}}""")
        assertEquals(BudgetGrantOutcome(false, BudgetGrantError.NO_ANSWER), grant(), "a yes this app cannot read")

        answers(503, rowRefused("SERVICE_UNAVAILABLE", "deferral.store", "store: database is locked", "outage"))
        for (o in resolves()) assertEquals("deferral.store", assertIs<IdentityResolveOutcome.Refused>(o, "the assistant itself says that nothing was recorded").textKey)

        // It says the same of a signing it only stopped waiting for: that one goes on, and may still be recorded.
        answers(503, rowRefused("SERVICE_UNAVAILABLE", "deferral.timeout", "ciris_server.emit_deferral_response did not answer in 15s", "outage"))
        assertEquals(List(2) { IdentityResolveOutcome.Unknown("deferral.timeout") }, resolves())
    }

    // csd-case: CSD-041 start=refused
    // csd-case: CSD-041 grant=refused
    @Test
    fun aRefusedDecisionOnAProposalSaysWhy() {
        answers(403, """{"detail":"Changing a blocked ticket requires ADMIN or Wise Authority standing"}""")
        assertEquals(TicketUpdateOutcome.NOT_ALLOWED, start())
        assertEquals(BudgetGrantError.FORBIDDEN_ROLE to null, grant().let { it.error to it.reason }, "not a matter of who owns this device")
        answers(409, """{"detail":"Ticket is pending, not blocked"}""")
        assertEquals(TicketUpdateOutcome.CHANGED, start())
        answers(404, """{"detail":{"error_code":"TICKET_NOT_FOUND","message":"Ticket t1 not found"}}""")
        assertEquals(TicketUpdateOutcome.CHANGED, start())
        assertEquals(BudgetGrantError.TICKET_NOT_FOUND, grant().error)
        answers(422, """{"detail":"Grant exceeds the envelope"}""")
        assertEquals(BudgetGrantError.NESTING_VIOLATION, grant().error)

        answers(423, STOPPED)
        val stopped = ProposalDecision.of(assertFailsWith<AnsweredError> { start() }, sent = true)
        assertEquals(RefusedText.STOPPED, assertIs<ProposalDecision.Declined>(stopped).textKey)
        assertEquals(RefusedText.STOPPED, grant().reason)
    }

    private companion object {
        const val STOPPED = """{"detail":{"kind":"stopped_by_owner","message":"stopped","since":"2026-12-24T10:00:00Z"}}"""

        /** What the device answers for its AI assistant when the way to it broke, before or after the request went out. */
        val LOST_ITS_ASSISTANT = listOf(
            """{"error":"The AI assistant on this device isn't answering right now.","reason_id":"proxy.agent_not_answering"}""",
            """{"error":"The AI assistant answered, but this device couldn't pass the answer on.","reason_id":"proxy.agent_answer_not_passed"}""",
        )

        fun rowRefused(code: String, id: String, said: String, kind: String) =
            """{"detail":{"error":{"code":"$code","message":"The resolution was not recorded: $id: $said","details":{"reason_id":"$id","kind":"$kind"}}}}"""
    }
}
