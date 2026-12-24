package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ClientSelfRoster
import ai.ciris.mobile.shared.api.SelfRosterApi
import ai.ciris.mobile.shared.models.federation.RosterAnswerResponse
import ai.ciris.mobile.shared.models.federation.RosterDecision
import ai.ciris.mobile.shared.models.federation.RosterProposal
import ai.ciris.mobile.shared.models.federation.RosterProposalsResponse
import ai.ciris.mobile.shared.models.federation.RosterStanding
import ai.ciris.mobile.shared.viewmodels.SelfRosterViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.lifecycle.ViewModel
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Changes to your keys (CSD-095), drawn and pressed: what stands there while something is out, and what a removal does to its device. */
@OptIn(ExperimentalCoroutinesApi::class)
class RosterCardDrawnTest {

    private val made = mutableListOf<ViewModel>()

    @BeforeTest fun setUp() = Dispatchers.setMain(Dispatchers.Unconfined)
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private class Node : SelfRosterApi {
        var list = CompletableDeferred(Unit)
        var answer = CompletableDeferred(Unit)
        var answerFails = false
        var changes = listOf("p1", "p2")

        override suspend fun proposals(): RosterProposalsResponse {
            list.await()
            return RosterProposalsResponse(identityKeyId = "owner", roster = listOf("owner", "key-a"), proposals = changes.map(::open))
        }
        override suspend fun assent(proposalId: String) = answered(proposalId, "assent")
        override suspend fun objectTo(proposalId: String) = answered(proposalId, "object")

        private suspend fun answered(id: String, answer: String): RosterAnswerResponse {
            this.answer.await()
            if (answerFails) throw java.io.IOException("connection reset")
            return RosterAnswerResponse(id, answer, "att-$id", settled = false, proposal = open(id))
        }
        private fun open(id: String) = RosterStanding(
            proposal = RosterProposal(id = id, kind = "add", proposer = "key-a", target = "key-$id"),
            decision = RosterDecision(outcome = "pending", needs = 1, earliestLoneAt = "2026-10-21T15:00:00Z"),
            outcome = "pending",
        )
    }

    private fun viewModel(api: SelfRosterApi) = SelfRosterViewModel(api).also { made += it }

    private fun <T> card(vm: SelfRosterViewModel, read: TaggedPage.() -> T): T =
        TaggedPage.of(content = { SelfRosterCard(vm, mapOf("key-x" to "Old laptop")) }, read = read)

    // csd-case: CSD-095 proposals=ok
    // csd-case: CSD-095 proposals.kind=listed
    @Test
    fun beforeTheFirstAnswerTheCardSaysThatItReadsAndALaterReadKeepsTheRows() {
        val node = Node().apply { list = CompletableDeferred() }
        val vm = viewModel(node)
        card(vm) {
            assertEquals("loading", tags["state_identity_management_roster_list"])
            assertTrue("state_identity_management_roster_list__loading" in this, "drawn: ${tags.keys.sorted()}")
            assertFalse("self_roster_empty" in this, "nothing says that no change is waiting before the device has")
            node.list.complete(Unit)
            settle()
            assertFalse("state_identity_management_roster_list__loading" in this)
            assertTrue("self_roster_row_p1" in this)
            node.list = CompletableDeferred()
            vm.refresh()
            settle()
            assertEquals("loading", tags["state_identity_management_roster_list"])
            assertTrue("self_roster_row_p1" in this, "a later read keeps what stands there")
            assertFalse("state_identity_management_roster_list__loading" in this)
            node.list.complete(Unit)
        }
    }

    // csd-case: CSD-095 assent=done
    // csd-case: CSD-095 result=assent
    @Test
    fun whileOneAnswerIsSignedEveryButtonIsOffAndSaysWhy() {
        val node = Node()
        card(viewModel(node)) {
            assertTrue(canPress("btn_self_roster_assent_p1"))
            assertFalse("txt_identity_management_roster_signing.p1" in this)
            node.answer = CompletableDeferred()
            press("btn_self_roster_assent_p1")
            press("btn_confirm_roster_answer_confirm")
            for (id in listOf("p1", "p2")) {
                assertFalse(canPress("btn_self_roster_assent_$id"))
                assertFalse(canPress("btn_self_roster_object_$id"))
                assertEquals("mobile.roster_signing", tags["txt_identity_management_roster_signing.$id"])
            }
            node.answer.complete(Unit)
            settle()
            assertEquals("assent", tags["text_self_roster_answer_outcome"])
            assertFalse("txt_identity_management_roster_signing.p1" in this)
            assertTrue(canPress("btn_self_roster_assent_p2"), "the other change can be answered now")
            assertEquals("mobile.roster_already_answered", tags["txt_self_roster_already_answered_p1"])
        }
    }

    // csd-case: CSD-095 object=failed
    // csd-case: CSD-095 result=unknown
    @Test
    fun openingEitherSheetPutsTheLastAnswerAway() {
        val node = Node().apply { answerFails = true }
        card(viewModel(node)) {
            for (kind in listOf("assent" to "answer", "object" to "object")) {
                press("btn_self_roster_object_p1")
                press("btn_confirm_roster_object_confirm")
                assertTrue("txt_identity_management_answer_unknown" in this, "drawn: ${tags.keys.sorted()}")
                press("btn_self_roster_${kind.first}_p1")
                assertFalse("txt_identity_management_answer_unknown" in this, "what the last answer came to is about the last answer")
                press("btn_confirm_roster_${kind.second}_cancel")
            }
        }
    }

    /** The node's own words for it, `released_nodes`, over a socket: on the answer that landed a removal, and on a later read. */
    @Test
    fun aRemovalThatLetGoOfItsDeviceSaysThatTheDeviceErasesItself() {
        var list = listing(REMOVAL)
        var answer = """{"proposal_id":"p1","answer":"assent","answer_attestation_id":"att-1","settled":true,"proposal":null,"released_nodes":["node-x"]}"""
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex ->
                ex.requestBody.readBytes()
                val bytes = (if (ex.requestMethod == "GET") list else answer.also { list = listing("") }).toByteArray()
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
            start()
        }
        try {
            val url = "http://127.0.0.1:${server.address.port}"
            /** The card after its first read; [read] gets its view model, for the reads and answers to wait for. */
            fun drawn(read: TaggedPage.(SelfRosterViewModel) -> Unit) {
                val vm = viewModel(ClientSelfRoster(CIRISApiClient(url, null)) { url })
                runBlocking { vm.refreshNow() }
                card(vm) { read(vm) }
            }
            fun TaggedPage.readAgain(vm: SelfRosterViewModel) { runBlocking { vm.refreshNow() }; settle() }
            fun TaggedPage.answer(vm: SelfRosterViewModel, how: String, sheet: String) {
                press("btn_self_roster_${how}_p1")
                press("btn_confirm_roster_${sheet}_confirm")
                val until = System.currentTimeMillis() + 20_000
                while (vm.state.value.working != null && System.currentTimeMillis() < until) settle()
                settle()
            }
            drawn { vm -> answer(vm, "assent", "answer"); assertEquals("released", tags["text_self_roster_settled_p1"]) }

            // Landed by itself: the read that finds the change gone names the node, or a later one, once the roster shows it.
            for (late in listOf(false, true)) {
                list = listing(REMOVAL)
                drawn { vm ->
                    if (late) {
                        list = listing("", roster = "\"owner\",\"key-x\"")
                        readAgain(vm)
                        assertEquals("closed", tags["text_self_roster_settled_p1"])
                    }
                    for (node in listOf("node-x", "node-y")) {
                        list = listing("", released = "\"$node\"")
                        readAgain(vm)
                        assertEquals("released", tags["text_self_roster_settled_p1"])
                    }
                }
            }

            // Nothing was let go of, or it can't be told which: only that it is done.
            for ((change, released) in listOf(REMOVAL to "", REMOVAL to "\"node-x\",\"node-y\"", REMOVAL.replace("evict", "add") to "\"node-x\"")) {
                list = listing(change)
                drawn { vm ->
                    list = listing("", released, roster = if ("evict" in change) "\"owner\"" else "\"owner\",\"key-x\"")
                    readAgain(vm)
                    assertEquals("landed", tags["text_self_roster_settled_p1"], "$change $released")
                }
            }

            // An objection that ends a change lets go of nothing.
            list = listing(REMOVAL)
            answer = answer.replace("\"assent\"", "\"object\"")
            drawn { vm ->
                assertNull(tags["text_self_roster_settled_p1"])
                answer(vm, "object", "object")
                assertTrue(tags["text_self_roster_settled_p1"] in listOf("closed", "landed"), "drawn: ${tags["text_self_roster_settled_p1"]}")
            }
        } finally {
            server.stop(0)
        }
    }

    private fun listing(changes: String, released: String = "", roster: String = if (changes.isEmpty()) "\"owner\"" else "\"owner\",\"key-x\"") =
        """{"identity_key_id":"owner","roster":[$roster],"w_self_secs":86400,"released_nodes":[$released],"proposals":[$changes]}"""

    private companion object {
        const val REMOVAL = """{"proposal":{"id":"p1","kind":"evict","proposer":"key-a","target":"key-x"},""" +
            """"decision":{"outcome":"pending","needs":1,"earliest_lone_at":null},"approvers":[],"objectors":[],"outcome":"pending","lands":false}"""
    }
}
