package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.federation.CommunityChangeOutcome
import androidx.lifecycle.ViewModel
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * **Communities and affiliations against a real socket** (CSD-102, CSD-103).
 *
 * The defects this card can have live in how a served body travels into the
 * view model, so these drive the REAL client over HTTP, as HonestStatesTest
 * does: a bare 404 must read as "this node doesn't serve communities", not as
 * "you are in none"; a `community.quorum_pending` must be HELD as a pending
 * change with its envelope, not shown as a refusal that drops the only copy;
 * and every call must go to the NODE URL, never the client's base URL (on a
 * with-AI install that is the agent, which does not proxy these —
 * CIRISAgent#1213).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CommunitiesViewModelTest {

    /** Every view model a test makes: stopped AND joined before Main is reset (see [stopViewModels]). */
    private val made = mutableListOf<ViewModel>()
    @BeforeTest
    fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined) }

    @AfterTest
    fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private class Served(val method: String, val path: String, val body: String)

    /** Serves "METHOD /path" → status to body; anything else gets [fallback]. Records every request. */
    private fun serving(
        routes: Map<String, Pair<Int, String>>,
        fallback: Pair<Int, String> = 404 to "",
        log: MutableList<Served> = CopyOnWriteArrayList(),
    ): Pair<HttpServer, MutableList<Served>> {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex ->
                val body = ex.requestBody.readBytes().decodeToString()
                log += Served(ex.requestMethod, ex.requestURI.rawPath, body)
                val (status, out) = routes["${ex.requestMethod} ${ex.requestURI.rawPath}"] ?: fallback
                val bytes = out.toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
                if (bytes.isNotEmpty()) ex.responseBody.use { it.write(bytes) } else ex.close()
            }
            start()
        }
        return server to log
    }

    private fun HttpServer.url() = "http://127.0.0.1:${address.port}"

    private suspend fun awaitThat(what: String, condition: () -> Boolean) {
        try {
            withTimeout(15_000) { while (!condition()) delay(20) }
        } catch (e: Exception) {
            fail("timed out waiting for: $what")
        }
    }

    private val room = """
        {"community_id":"chat:room:v1:abc","name":"Allotment","kind":"room","tier":"community",
         "consensus_protocol":"quorum:2/3","founded_at":"2026-09-01T00:00:00Z","member_count":3,
         "my_role":"founder","members":[
           {"key_id":"k-me","role":"founder","joined_at":"2026-09-01T00:00:00Z"},
           {"key_id":"k-ann","role":"member","joined_at":"2026-09-01T00:00:00Z"},
           {"key_id":"k-bo","role":"member","joined_at":"2026-09-02T00:00:00Z"}],
         "roles":{"founder":["k-me"],"member":["k-ann","k-bo"]}}
    """.trimIndent()

    private val pendingBody = """
        {"error":"1 of 2 required signature(s) under quorum:2/3","reason_id":"community.quorum_pending",
         "change_envelope":{"op":"add","key_id":"k-cy","prior_persist_row_hash":"h1"},
         "signing_bytes_base64":"AA==","signatures":[{"signer":"k-me","sig":"s1"}],
         "valid":1,"required":2,"eligible_signers":["k-ann","k-bo","k-me"],"consensus_protocol":"quorum:2/3"}
    """.trimIndent()

    @Test
    fun a_node_without_the_route_is_not_a_person_in_no_communities() {
        val (node, _) = serving(emptyMap())
        try {
            runBlocking {
                val vm = CommunitiesViewModel(CIRISApiClient(node.url()), "community") { node.url() }.also { made += it }
                vm.refresh()
                awaitThat("the list read settles") { vm.rooms.value is CommunityListRead.Failed }
                val failed = assertIs<CommunityListRead.Failed>(vm.rooms.value)
                assertEquals(CommunityReadFailure.NotOnThisNode, failed.failure)
            }
        } finally { node.stop(0) }
    }

    @Test
    fun a_refusal_with_an_id_is_a_refusal_not_a_missing_route() {
        val (node, _) = serving(mapOf(
            "GET /v1/communities" to (503 to """{"error":"down","reason_id":"community.store_unavailable"}"""),
        ))
        try {
            runBlocking {
                val vm = CommunitiesViewModel(CIRISApiClient(node.url()), "community") { node.url() }.also { made += it }
                vm.refresh()
                awaitThat("the list read settles") { vm.rooms.value is CommunityListRead.Failed }
                val refused = assertIs<CommunityReadFailure.Refused>((vm.rooms.value as CommunityListRead.Failed).failure)
                assertEquals("community.store_unavailable", refused.reasonId)
            }
        } finally { node.stop(0) }
    }

    @Test
    fun every_call_goes_to_the_node_url_not_the_base_url() {
        val (node, nodeLog) = serving(mapOf("GET /v1/communities" to (200 to """{"communities":[$room],"total":1}""")))
        val (agent, agentLog) = serving(emptyMap())
        try {
            runBlocking {
                // The client's base URL is the AGENT; the view model is told the node.
                val vm = CommunitiesViewModel(CIRISApiClient(agent.url()), "community") { node.url() }.also { made += it }
                vm.refresh()
                awaitThat("rooms load") { vm.rooms.value is CommunityListRead.Loaded }
                assertTrue(nodeLog.any { it.path == "/v1/communities" })
                assertTrue(agentLog.none { it.path.startsWith("/v1/communities") }, "a /v1/communities call reached the agent")
            }
        } finally { node.stop(0); agent.stop(0) }
    }

    @Test
    fun a_quorum_pending_add_is_held_then_assembled() {
        val applied = """{"community_id":"chat:room:v1:abc","op":"add","applied":true,"members":[]}"""
        val (node, log) = serving(mapOf(
            "GET /v1/communities" to (200 to """{"communities":[$room],"total":1}"""),
            "POST /v1/communities/chat:room:v1:abc/members" to (409 to pendingBody),
            "POST /v1/communities/chat:room:v1:abc/changes/assemble" to (200 to applied),
        ))
        try {
            runBlocking {
                val vm = CommunitiesViewModel(CIRISApiClient(node.url()), "community") { node.url() }.also { made += it }
                vm.editionForTests(ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_1)
                vm.addMember("chat:room:v1:abc", "k-cy")
                awaitThat("the add settles") { !vm.busy.value && (vm.pending.value.isNotEmpty() || vm.refusal.value != null) }
                assertNull(vm.refusal.value, "quorum_pending is not a refusal")
                val p = vm.pending.value["chat:room:v1:abc"] ?: fail("the pending change was dropped")
                assertEquals(1, p.signatures.size)
                assertEquals(2, p.required)
                assertEquals(listOf("k-ann", "k-bo", "k-me"), p.eligibleSigners)

                // Ann's signature comes back as her node's cosign response.
                assertTrue(vm.addSignature("chat:room:v1:abc", """{"community_id":"chat:room:v1:abc","op":"add","signature":{"signer":"k-ann","sig":"s2"}}"""))
                assertEquals(2, vm.pending.value.getValue("chat:room:v1:abc").signatures.size)

                vm.assemble("chat:room:v1:abc")
                awaitThat("the assemble applies") { vm.applied.value != null || vm.refusal.value != null }
                assertEquals("add", vm.applied.value)
                assertTrue(vm.pending.value.isEmpty(), "an applied change is no longer pending")
                val sent = log.last { it.path.endsWith("/changes/assemble") }.body
                assertTrue("\"k-ann\"" in sent && "\"k-me\"" in sent, "assemble must carry both signatures: $sent")
                assertTrue("\"prior_persist_row_hash\":\"h1\"" in sent, "assemble must carry the envelope unchanged: $sent")
            }
        } finally { node.stop(0) }
    }

    /** One outcome is said at a time: a "Done" beside the refusal of the next act told two stories (CSD-102 `result`). */
    @Test
    fun the_last_acts_done_goes_as_the_next_one_starts() {
        val (node, _) = serving(mapOf(
            "GET /v1/communities" to (200 to """{"communities":[$room],"total":1}"""),
            "GET /v1/communities/chat:room:v1:abc" to (200 to room),
            "POST /v1/communities" to (200 to room),
            "POST /v1/communities/chat:room:v1:abc/leave" to (403 to """{"error":"no","reason_id":"community.not_a_member"}"""),
        ))
        try {
            runBlocking {
                val vm = CommunitiesViewModel(CIRISApiClient(node.url()), "community") { node.url() }.also { made += it }
                vm.create("Allotment", listOf("k-ann"), null)
                awaitThat("the group is made") { !vm.busy.value && (vm.applied.value != null || vm.refusal.value != null) }
                assertEquals("create", vm.applied.value)
                vm.leave("chat:room:v1:abc")
                awaitThat("the leave is answered") { !vm.busy.value && vm.refusal.value != null }
                assertNull(vm.applied.value, "the group's \"Done\" stood beside the refusal")
            }
        } finally { node.stop(0) }
    }

    @Test
    fun a_withdraw_or_invite_with_no_answer_reads_the_invitations_again() {
        val (node, log) = serving(mapOf(
            "DELETE /v1/communities/chat:room:v1:abc/invites/p1" to (502 to ""),
            "POST /v1/communities/chat:room:v1:abc/invites" to (503 to ""),
            "GET /v1/communities/chat:room:v1:abc/invites" to (200 to """{"invites":[]}"""),
        ))
        try {
            runBlocking {
                val vm = CommunitiesViewModel(CIRISApiClient(node.url()), "community") { node.url() }.also { made += it }
                vm.editionForTests(ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_1)
                val room = "chat:room:v1:abc"
                fun reads() = log.count { it.method == "GET" && it.path.endsWith("/invites") }
                vm.withdrawInvite(room, "p1")
                awaitThat("the withdraw is answered and the invitations are read again") { reads() >= 1 && !vm.busy.value }
                assertEquals(false, vm.refusal.value?.answered, "no answer is not a refusal")
                val afterWithdraw = reads()
                vm.invite(room, "k-cy")
                awaitThat("the send is answered and the invitations are read again") { reads() > afterWithdraw && !vm.busy.value }
            }
        } finally { node.stop(0) }
    }

    @Test
    fun a_room_you_are_not_in_is_its_own_state() {
        val (node, _) = serving(mapOf(
            "GET /v1/communities/chat:room:v1:gone" to (404 to """{"error":"no community","reason_id":"community.not_found"}"""),
        ))
        try {
            runBlocking {
                val vm = CommunitiesViewModel(CIRISApiClient(node.url()), "community") { node.url() }.also { made += it }
                vm.select("chat:room:v1:gone")
                awaitThat("the detail settles") { vm.detail.value !is CommunityDetailRead.Loading && vm.detail.value !is CommunityDetailRead.NotAsked }
                assertEquals(CommunityDetailRead.NotFound, vm.detail.value)
            }
        } finally { node.stop(0) }
    }

    @Test
    fun the_split_between_pending_and_refused_is_by_id() {
        val api = CIRISApiClient("http://127.0.0.1:1")
        assertIs<CommunityChangeOutcome.Pending>(api.communityChangeOutcome(409, pendingBody))
        assertNull(api.communityChangeOutcome(409, """{"error":"x","reason_id":"community.change_stale"}"""))
        assertIs<CommunityChangeOutcome.Applied>(api.communityChangeOutcome(200, """{"community_id":"c","op":"remove","applied":true}"""))
    }

    @Test
    fun after_the_person_approves_a_stale_can_approve_answer_never_offers_approve_again() {
        // The decisions read answers "you have not answered" every time, as a node
        // would until the held signature lands; the SECOND read is held back.
        val second = java.util.concurrent.CountDownLatch(1)
        val reads = java.util.concurrent.atomic.AtomicInteger(0)
        val decision = """{"decisions":[{"decision_id":"quorum_cosign:p1","kind":"quorum_cosign","circle":"chat:room:v1:abc","required":2,"signed":0}]}"""
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex ->
                ex.requestBody.readBytes()
                val key = "${ex.requestMethod} ${ex.requestURI.rawPath}"
                val (status, out) = when (key) {
                    "GET /v1/self/decisions" -> {
                        if (reads.incrementAndGet() >= 2) second.await(15, java.util.concurrent.TimeUnit.SECONDS)
                        200 to decision
                    }
                    "POST /v1/self/decisions/quorum_cosign:p1/answer",
                    "POST /v1/self/decisions/quorum_cosign%3Ap1/answer" -> 202 to """{"decision_id":"quorum_cosign:p1","answer":"approve","state":"awaiting_members","required":2,"signed":1}"""
                    else -> 404 to ""
                }
                val bytes = out.toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
                if (bytes.isNotEmpty()) ex.responseBody.use { it.write(bytes) } else ex.close()
            }
            start()
        }
        try {
            runBlocking {
                val vm = CommunitiesViewModel(CIRISApiClient(server.url()), "community") { server.url() }.also { made += it }
                vm.editionForTests(ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_1)
                val room = "chat:room:v1:abc"
                vm.loadDecisions(room)
                awaitThat("the first read lands") { vm.decisions.value[room] is DecisionsRead.Loaded }
                vm.approveSeat(room, "quorum_cosign:p1")
                awaitThat("the re-read is asked for") { reads.get() >= 2 }
                // The act is over, the re-read has not answered: the old answer must not stand.
                awaitThat("busy clears") { !vm.busy.value }
                assertTrue(vm.decisions.value[room] !is DecisionsRead.Loaded, "a stale Loaded keeps Approve enabled: ${vm.decisions.value[room]}")
                second.countDown()
                awaitThat("the re-read lands") { vm.decisions.value[room] is DecisionsRead.Loaded }
            }
        } finally { second.countDown(); server.stop(0) }
    }

    // ── 0.6: a held removal, a write with no answer, the viewer's own row ──────────

    private val held06 = """{"error":"waiting for more signatures","reason_id":"community.quorum_pending"}"""

    @Test
    fun a_06_quorum_pending_body_has_no_envelope_and_is_drawn_pending_not_failed() {
        val api = CIRISApiClient("http://127.0.0.1:1")
        val out = assertIs<CommunityChangeOutcome.Pending>(api.communityChangeOutcome(409, held06))
        assertNull(out.change.changeEnvelope)
        assertTrue(!CommunitiesViewModel.heldHere(out.change), "the node holds it: nothing to sign here")
        val (node, _) = serving(mapOf(
            "GET /v1/communities" to (200 to """{"communities":[$room],"total":1}"""),
            "DELETE /v1/communities/chat:room:v1:abc/members/k-bo" to (409 to held06),
        ))
        try {
            runBlocking {
                val vm = CommunitiesViewModel(CIRISApiClient(node.url()), "community") { node.url() }.also { made += it }
                vm.removeMember("chat:room:v1:abc", "k-bo")
                awaitThat("the removal settles") { !vm.busy.value && (vm.pending.value.isNotEmpty() || vm.refusal.value != null) }
                assertNull(vm.refusal.value, "a removal the node holds is not a refusal")
                assertTrue("chat:room:v1:abc" in vm.pending.value)
            }
        } finally { node.stop(0) }
    }

    @Test
    fun a_5xx_or_a_dropped_connection_is_not_known_never_a_refusal() {
        val (node, _) = serving(mapOf(
            "GET /v1/communities" to (200 to """{"communities":[$room],"total":1}"""),
            "DELETE /v1/communities/chat:room:v1:abc/members/k-bo" to (502 to """{"error":"x","reason_id":"chat.write_failed"}"""),
            "DELETE /v1/communities/chat:room:v1:abc/members/k-ann" to (409 to """{"error":"x","reason_id":"community.pair_room_fixed"}"""),
        ))
        try {
            runBlocking {
                val vm = CommunitiesViewModel(CIRISApiClient(node.url()), "community") { node.url() }.also { made += it }
                vm.removeMember("chat:room:v1:abc", "k-bo")
                awaitThat("the 502 settles") { !vm.busy.value && vm.refusal.value != null }
                assertEquals(false, vm.refusal.value!!.answered)
                vm.removeMember("chat:room:v1:abc", "k-ann")
                awaitThat("the 409 settles") { !vm.busy.value && vm.refusal.value?.reasonId == "community.pair_room_fixed" }
                assertEquals(true, vm.refusal.value!!.answered)
            }
        } finally { node.stop(0) }
        // Nothing listening at all: no answer, so not a refusal either.
        runBlocking {
            val vm = CommunitiesViewModel(CIRISApiClient("http://127.0.0.1:1"), "community") { "http://127.0.0.1:1" }.also { made += it }
            vm.removeMember("chat:room:v1:abc", "k-bo")
            awaitThat("the dead node settles") { !vm.busy.value && vm.refusal.value != null }
            assertEquals(false, vm.refusal.value!!.answered)
        }
    }

    @Test
    fun the_viewers_own_row_has_no_remove_on_06_and_on_05() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val r06 = json.decodeFromString(ai.ciris.mobile.shared.models.federation.CommunityRoom.serializer(),
            """{"community_id":"c","my_key_id":"room-key-me","members":[{"key_id":"room-key-me","role":"founder"},{"key_id":"k-ann","role":"member"}]}""")
        val r05 = json.decodeFromString(ai.ciris.mobile.shared.models.federation.CommunityRoom.serializer(),
            """{"community_id":"c","members":[{"key_id":"owner-key","role":"founder"},{"key_id":"k-ann","role":"member"}]}""")
        assertTrue(ai.ciris.mobile.shared.ui.screens.isOwnRow(r06, r06.members[0], null))
        assertTrue(!ai.ciris.mobile.shared.ui.screens.isOwnRow(r06, r06.members[1], "k-ann"), "0.6 trusts my_key_id, not the owner key")
        assertTrue(ai.ciris.mobile.shared.ui.screens.isOwnRow(r05, r05.members[0], "owner-key"))
        assertTrue(!ai.ciris.mobile.shared.ui.screens.isOwnRow(r05, r05.members[1], "owner-key"))
    }

    @Test
    fun an_empty_404_is_not_served_but_a_404_with_a_body_is_a_refusal() {
        for ((body, expectNotServed) in listOf("" to true, """{"error":"x","reason_id":"community.store_unavailable"}""" to false)) {
            val (node, _) = serving(mapOf("GET /v1/communities" to (404 to body)))
            try {
                runBlocking {
                    val vm = CommunitiesViewModel(CIRISApiClient(node.url()), "community") { node.url() }.also { made += it }
                    vm.refresh()
                    awaitThat("the list read settles") { vm.rooms.value is CommunityListRead.Failed }
                    val f = assertIs<CommunityListRead.Failed>(vm.rooms.value).failure
                    if (expectNotServed) assertEquals(CommunityReadFailure.NotOnThisNode, f)
                    else assertIs<CommunityReadFailure.Refused>(f)
                }
            } finally { node.stop(0) }
        }
    }

    /** A write with no answer may have changed the open room too: it is read again, not just the list. */
    @Test
    fun a_write_with_no_answer_reads_the_open_room_again() {
        val c = "chat:room:v1:abc"
        val (node, log) = serving(mapOf(
            "GET /v1/communities" to (200 to """{"communities":[$room],"total":1}"""),
            "GET /v1/communities/$c" to (200 to room),
            "DELETE /v1/communities/$c/members/k-bo" to (503 to """{"error":"x","reason_id":"chat.store_unavailable"}"""),
        ), fallback = 404 to "")
        try {
            runBlocking {
                val vm = CommunitiesViewModel(CIRISApiClient(node.url()), "community") { node.url() }.also { made += it }
                vm.select(c)
                awaitThat("the room is read") { log.count { it.method == "GET" && it.path == "/v1/communities/$c" } == 1 }
                vm.removeMember(c, "k-bo")
                awaitThat("the write settles") { !vm.busy.value && vm.refusal.value?.op == "remove" }
                awaitThat("the open room is read again") { log.count { it.method == "GET" && it.path == "/v1/communities/$c" } >= 2 }
                assertEquals(false, vm.refusal.value!!.answered)
            }
        } finally { node.stop(0) }
    }

    @Test
    fun every_write_with_a_5xx_is_not_known_and_a_bare_404_is_not_served() {
        val c = "chat:room:v1:abc"
        val five = 503 to """{"error":"x","reason_id":"chat.store_unavailable"}"""
        val (node, _) = serving(mapOf(
            "GET /v1/communities" to (200 to """{"communities":[$room],"total":1}"""),
            "POST /v1/communities" to five,
            "POST /v1/communities/$c/leave" to five,
            "DELETE /v1/communities/$c/members/k-bo" to five,
            "POST /v1/communities/$c/changes/cosign" to five,
            "POST /v1/communities/$c/changes/assemble" to five,
        ), fallback = 404 to "")
        try {
            runBlocking {
                val vm = CommunitiesViewModel(CIRISApiClient(node.url()), "community") { node.url() }.also { made += it }
                vm.editionForTests(ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_1)
                val writes: List<Pair<String, () -> Unit>> = listOf(
                    "create" to { vm.create("n", emptyList(), null) },
                    "leave" to { vm.leave(c) },
                    "remove" to { vm.removeMember(c, "k-bo") },
                    "cosign" to { vm.cosign(c, """{"op":"add","key_id":"k"}""") },
                )
                for ((op, go) in writes) {
                    vm.clearOutcome(); go()
                    awaitThat("$op settles") { !vm.busy.value && vm.refusal.value?.op == op }
                    assertEquals(false, vm.refusal.value!!.answered, "$op: a 5xx is not an answer")
                }
                // A bare 404 on a write: answered, with no reason id, status 404 (drawn "not served").
                vm.clearOutcome(); vm.dissolve(c)
                awaitThat("dissolve settles") { !vm.busy.value && vm.refusal.value?.op == "dissolve" }
                assertEquals(404, vm.refusal.value!!.statusCode)
                assertNull(vm.refusal.value!!.reasonId)
            }
        } finally { node.stop(0) }
    }

    @Test
    fun the_edition_is_read_from_conformance_and_unread_stays_unknown() {
        val (node, _) = serving(mapOf(
            "GET /v1/communities" to (200 to """{"communities":[],"total":0}"""),
            "GET /v1/federation/conformance" to (200 to """{"edition":2}"""),
        ))
        try {
            runBlocking {
                val vm = CommunitiesViewModel(CIRISApiClient(node.url()), "community") { node.url() }.also { made += it }
                assertEquals(ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN, vm.edition.value)
                vm.refresh()
                awaitThat("edition read") { vm.edition.value == ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2 }
            }
        } finally { node.stop(0) }
    }

    @Test
    fun voices_needed_is_drawn_as_sent_including_null_and_absent() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        fun r(body: String) = json.decodeFromString(ai.ciris.mobile.shared.models.federation.CommunityRoom.serializer(), body)
        assertEquals(2, r("""{"community_id":"c","removal":{"voices_needed":2,"floor":2,"counted_over":2}}""").removal!!.voicesNeeded)
        val none = r("""{"community_id":"c","removal":{"voices_needed":null,"floor":2,"counted_over":1}}""")
        assertTrue(none.removal != null && none.removal!!.voicesNeeded == null, "a null is a room where no removal can conclude")
        assertNull(r("""{"community_id":"c"}""").removal, "an older node sends none: the words-only line stands")
    }

    @Test
    fun a_pair_room_is_the_nodes_word_and_names_its_contact() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val room = json.decodeFromString(ai.ciris.mobile.shared.models.federation.CommunityRoom.serializer(),
            """{"community_id":"c","kind":"room","is_pair_room":true,"chat_with":"k-ann"}""")
        assertTrue(room.isPair)
        assertEquals(listOf<ai.ciris.mobile.shared.models.federation.CommunityRoom>(), CommunitiesViewModel.roomsFor(listOf(room), "community", includePairs = false))
        assertTrue(!json.decodeFromString(ai.ciris.mobile.shared.models.federation.CommunityRoom.serializer(), """{"community_id":"d","kind":"room"}""").isPair)
    }

    @Test
    fun the_new_refusal_ids_have_english_and_founding_refusal_is_answered() {
        val en = kotlinx.serialization.json.Json.parseToJsonElement(
            CommunitiesViewModelTest::class.java.classLoader.getResourceAsStream("localization/en.json")!!.readBytes().decodeToString(),
        ) as kotlinx.serialization.json.JsonObject
        val community = en["community"] as kotlinx.serialization.json.JsonObject
        for (id in listOf("pair_room_fixed", "consensus_protocol_unsupported", "delegate_may_not_author", "delegation_denied")) {
            assertTrue(id in community, "community.$id has English")
        }
        assertTrue("delegation_denied" in en, "the bare delegation_denied a delegated 403 carries has English")
        val (node, _) = serving(mapOf(
            "POST /v1/communities" to (400 to """{"error":"x","reason_id":"community.consensus_protocol_unsupported"}"""),
        ))
        try {
            runBlocking {
                val vm = CommunitiesViewModel(CIRISApiClient(node.url()), "community") { node.url() }.also { made += it }
                vm.create("n", emptyList(), "quorum:2/3")
                awaitThat("create settles") { !vm.busy.value && vm.refusal.value != null }
                assertEquals("community.consensus_protocol_unsupported", vm.refusal.value!!.reasonId)
                assertEquals(true, vm.refusal.value!!.answered)
            }
        } finally { node.stop(0) }
    }

    @Test
    fun edition_two_and_unread_send_nothing_to_the_duty_routes_and_edition_one_does() {
        val hits = CopyOnWriteArrayList<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex -> hits += ex.requestURI.rawPath; ex.requestBody.readBytes(); ex.sendResponseHeaders(404, -1); ex.close() }
            start()
        }
        val url = "http://127.0.0.1:${server.address.port}"
        val before = CIRISApiClient.LOCAL_NODE_URL
        CIRISApiClient.setLocalNodeUrl(url)
        try {
            runBlocking {
                val api = CIRISApiClient(url)
                fun ready(e: ai.ciris.mobile.shared.models.capability.NodeEdition) =
                    DutyConferralViewModel(api) { e }.also {
                        made += it
                        it.setSubjectKeyId("k"); it.setHolderKeyId("h"); it.setUsbPath("/u")
                        it.setPartial(kotlinx.serialization.json.JsonObject(emptyMap()))
                    }
                for (e in listOf(ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2, ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN)) {
                    val vm = ready(e)
                    vm.load(); vm.propose(); vm.cosign()
                    delay(400)
                    if (e == ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN) assertEquals(DutyConferralViewModel.ERROR_EDITION_UNREAD, vm.error.value, "an unread edition says so")
                }
                assertTrue(hits.none { it.contains("/accord") }, "no accord or duty request on edition 2 or unread: $hits")
                val one = ready(ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_1)
                one.load(); one.propose(); one.cosign()
                awaitThat("edition 1 asks the accord routes") { hits.any { it.contains("/accord") } }
            }
        } finally { CIRISApiClient.setLocalNodeUrl(before); server.stop(0) }
    }

    // ── 0.6.0 does not carry these doors: nothing is sent, and the named 501 is "not on this node" ──

    private val ROOM = "chat:room:v1:abc"
    private val E2 = ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2
    private val UNREAD = ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN

    private fun noRemovedRoutes(log: List<Served>) {
        val gone = log.filter {
            it.path.endsWith("/changes/cosign") || it.path.endsWith("/changes/assemble") ||
                (it.method == "DELETE" && "/invites/" in it.path) || it.path.startsWith("/v1/self/decisions")
        }
        assertTrue(gone.isEmpty(), "a route 0.6.0 does not carry was called: ${gone.map { it.method + " " + it.path }}")
    }

    @Test
    fun on_edition_2_and_while_the_edition_is_unread_none_of_the_removed_routes_is_called() {
        for (edition in listOf(E2, UNREAD)) {
            val (node, log) = serving(emptyMap())
            try {
                runBlocking {
                    val vm = CommunitiesViewModel(CIRISApiClient(node.url()), "community") { node.url() }.also { made += it }
                    vm.editionForTests(edition)
                    vm.changeRole(ROOM, "k-ann", "mod")
                    vm.dissolve(ROOM)
                    vm.cosign(ROOM, """{"op":"add","key_id":"k"}""")
                    vm.assemble(ROOM)
                    vm.withdrawInvite(ROOM, "p1")
                    vm.loadDecisions(ROOM)
                    delay(150)
                    noRemovedRoutes(log)
                    if (edition == E2) {
                        assertEquals("community.changes_not_in_0_6", vm.refusal.value?.reasonId, "edition 2 says why, by the node's own id")
                    }
                    if (edition == UNREAD) assertEquals(0, log.size, "an unread edition asks nothing at all")
                }
            } finally { node.stop(0) }
        }
    }

    @Test
    fun the_named_501s_read_as_not_on_this_node_and_hide_their_doors() {
        val (node, _) = serving(mapOf(
            "GET /v1/self/decisions" to (501 to """{"error":"x","reason_id":"self.decisions_not_in_0_6"}"""),
            "DELETE /v1/communities/$ROOM/invites/p1" to (501 to """{"error":"x","reason_id":"community.invite_withdraw_not_in_0_6"}"""),
            "DELETE /v1/communities/$ROOM" to (501 to """{"error":"x","reason_id":"community.changes_not_in_0_6"}"""),
        ))
        try {
            runBlocking {
                val vm = CommunitiesViewModel(CIRISApiClient(node.url()), "community") { node.url() }.also { made += it }
                vm.editionForTests(ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_1)
                vm.loadDecisions(ROOM)
                awaitThat("the queue read settles") { vm.decisions.value[ROOM] is DecisionsRead.NotOnThisNode }
                vm.withdrawInvite(ROOM, "p1")
                awaitThat("the withdraw is answered") { !vm.busy.value && vm.refusal.value?.op == "withdraw" }
                vm.dissolve(ROOM)
                awaitThat("the dissolve is answered") { !vm.busy.value && vm.refusal.value?.op == "dissolve" }
                assertEquals(
                    setOf("self.decisions_not_in_0_6", "community.invite_withdraw_not_in_0_6", "community.changes_not_in_0_6"),
                    vm.notIn06.value,
                )
                assertEquals(false, CommunitiesViewModel.governanceServed(ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_1, vm.notIn06.value))
                val mine = ai.ciris.mobile.shared.models.federation.GroupInvite(proposalId = "p1", inviteeKeyId = "cy", proposerKeyId = "me", state = "pending")
                assertEquals(false, ai.ciris.mobile.shared.ui.screens.withdrawShown(mine, "me", ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_1, withdrawGone = true))
            }
        } finally { node.stop(0) }
        for (id in listOf("self.decisions_not_in_0_6", "community.invite_withdraw_not_in_0_6", "community.changes_not_in_0_6", "families.not_in_0_6")) {
            assertTrue(ai.ciris.mobile.shared.ui.screens.isInviteRouteMissing(ai.ciris.mobile.shared.api.NodeRefusal(id, null, 501)), id)
        }
        assertEquals(false, ai.ciris.mobile.shared.ui.screens.isInviteRouteMissing(ai.ciris.mobile.shared.api.NodeRefusal("community.not_found", null, 404)))
    }

    @Test
    fun on_edition_2_the_seat_queue_is_the_rooms_pending_list_and_approval_is_a_voice() {
        val list = """{"community_id":"$ROOM","pending":[
            {"row":"w1","leaf":"widening","member":"k-cy","voices":["k-ann"],"voiced":false,"may_voice":true},
            {"row":"r1","leaf":"removal","member":"k-bo","voices":["k-dee"],"voiced":false,"may_voice":true}],"waiting_on_you":2}"""
        val (node, log) = serving(mapOf(
            "GET /v1/chat/$ROOM/pending" to (200 to list),
            "POST /v1/chat/$ROOM/pending/w1/voice" to (200 to """{"community_id":"$ROOM","attestation_id":"a1","leaf":"widening","concluded":true,"voices":["k-ann","k-me"]}"""),
            "GET /v1/communities" to (200 to """{"communities":[$room],"total":1}"""),
        ))
        try {
            runBlocking {
                val vm = CommunitiesViewModel(CIRISApiClient(node.url()), "community") { node.url() }.also { made += it }
                vm.editionForTests(E2)
                vm.loadDecisions(ROOM)
                awaitThat("the pending list lands") { vm.roomPending.value[ROOM] is RoomPendingRead.Loaded }
                val read = vm.roomPending.value[ROOM] as RoomPendingRead.Loaded
                assertEquals(listOf("w1"), read.widenings.map { it.row }, "only widenings are seats; a removal is not")
                assertEquals(listOf("k-ann"), read.widenings.single().voices)
                // CIRISClient#605, item 2: the held removal is kept, with its voices, and found by its member.
                assertEquals(listOf("r1"), read.removals.map { it.row }, "a held removal is kept, not dropped")
                assertEquals(listOf("k-dee"), read.removalFor("k-bo")?.voices)
                assertEquals(null, read.removalFor("k-cy"), "a widening is not a removal")
                vm.approveSeat(ROOM, "w1")
                awaitThat("the voice is sent and the room read again") { !vm.busy.value && log.count { it.method == "GET" && it.path == "/v1/chat/$ROOM/pending" } >= 2 }
                assertTrue(log.any { it.method == "POST" && it.path == "/v1/chat/$ROOM/pending/w1/voice" })
                assertEquals(CommunitiesViewModel.NOTICE_SEATED, vm.inviteNotice.value, "concluded true is a seat")
                noRemovedRoutes(log)
            }
        } finally { node.stop(0) }
    }

    @Test
    fun a_pending_read_that_failed_or_is_not_served_is_its_own_state() {
        for ((answer, check) in listOf<Pair<Pair<Int, String>, (RoomPendingRead?) -> Boolean>>(
            (503 to """{"error":"x","reason_id":"community.undecided"}""") to { it is RoomPendingRead.Failed },
            (404 to "") to { it is RoomPendingRead.NotOnThisNode },
        )) {
            val (node, _) = serving(mapOf("GET /v1/chat/$ROOM/pending" to answer))
            try {
                runBlocking {
                    val vm = CommunitiesViewModel(CIRISApiClient(node.url()), "community") { node.url() }.also { made += it }
                    vm.editionForTests(E2)
                    vm.loadRoomPending(ROOM)
                    awaitThat("the read settles") { check(vm.roomPending.value[ROOM]) }
                }
            } finally { node.stop(0) }
        }
    }

    @Test
    fun the_removal_count_is_the_nodes_own() {
        val r = Json { ignoreUnknownKeys = true }.decodeFromString(
            ai.ciris.mobile.shared.models.federation.CommunityRoom.serializer(),
            """{"community_id":"c","removal":{"voices_needed":2,"floor":2,"counted_over":3}}""",
        )
        assertEquals(Triple(2, 2, 3), Triple(r.removal!!.voicesNeeded, r.removal!!.floor, r.removal!!.countedOver))
    }
}
