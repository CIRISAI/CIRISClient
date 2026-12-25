package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ClientDrive
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.federation.InviteState
import ai.ciris.mobile.shared.models.federation.LocalPeerState
import ai.ciris.mobile.shared.models.federation.PeerTrustState
import ai.ciris.mobile.shared.models.federation.sayWhichIsNotes
import ai.ciris.mobile.shared.models.federation.sharedWith
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.rosterInvites
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Server 0.7.9's answers through the real client, and what the app sends it (CIRISClient#512, #736, #742). Each new member is read by itself. */
class Server079WireTest {
    private val answers = mutableMapOf<String, Pair<Int, String>>()
    private val asked = CopyOnWriteArrayList<String>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            val body = ex.requestBody.use { it.readBytes() }.decodeToString()
            val call = "${ex.requestMethod} ${ex.requestURI.path}"
            asked += if (body.isEmpty()) call else "$call ${body.filterNot { it.isWhitespace() }}"
            val (status, said) = answers[call] ?: (404 to "")
            val bytes = said.toByteArray()
            ex.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            if (bytes.isNotEmpty()) ex.responseBody.use { it.write(bytes) }
            ex.close()
        }
        start()
    }
    private val url = "http://127.0.0.1:${server.address.port}"
    private var before = CIRISApiClient.LOCAL_NODE_URL
    private val client = CIRISApiClient(url, "tok")

    @BeforeTest fun setUp() { before = CIRISApiClient.LOCAL_NODE_URL; CIRISApiClient.setLocalNodeUrl(url) }
    @AfterTest fun tearDown() { CIRISApiClient.setLocalNodeUrl(before); server.stop(0) }

    private fun peer(refused: Boolean?, trust: String = "trusted") =
        """{"key_id":"k","pubkey_ed25519_base64":"AA==","canonical":false,"trust":"$trust","first_seen":"2026-12-24T00:00:00Z"${refused?.let { ""","refused":$it""" }.orEmpty()}}"""

    /** `refuse` goes out only with a block that stops: an older server answers a member it doesn't know with 400. */
    @Test
    fun aBlockAsksToRefuseAndNothingElseDoes() = runBlocking {
        answers["PUT /v1/federation/peers/k/trust"] = 200 to """{"data":${peer(true, "blocked")},"block":{"refused":true,"refusal_rows":["r"],"already_refused":false,
            "left_rooms":["pair"],"rooms_not_left":[{"community_id":"other","reason_id":"community.undecided","detail":"x"}],"still_together":["g"],
            "refuses":["rows"],"not_yet":[],"held_invitations":[{"proposal_id":"p","group_id":"p","is_pair_room":false}]}}"""
        val api = ClientBlockPerson(client) { url }
        val said = api.block("k")
        assertEquals("""PUT /v1/federation/peers/k/trust {"trust":"blocked","refuse":true}""", asked.last())
        val b = assertNotNull(said.block)
        assertEquals(true, b.refused)
        assertEquals(listOf("pair") to listOf("g"), b.leftRooms to b.stillTogether)
        assertEquals("community.undecided", b.roomsNotLeft.single().reasonId)
        assertEquals("p", b.heldInvitations.single().proposalId)
        assertTrue(said.peer.refused)
        api.unblock("k")
        assertEquals("""PUT /v1/federation/peers/k/trust {"trust":"unknown"}""", asked.last())
        client.setFederationPeerTrust("k", PeerTrustState.BLOCKED)
        assertEquals("""PUT /v1/federation/peers/k/trust {"trust":"blocked"}""", asked.last(), "without the word it stays the mark it was")
    }

    /** With what the servers really said, before the block, during it and after it. The list of peers named nobody all along. */
    @Test
    fun whoIsBlockedIsReadFromWhatTheServerSaysOfThem() = runBlocking {
        RecordedServer079(hasList = false).use { server ->
            val api = ClientBlockPerson(server.client) { server.url }
            assertNull(api.everybody(), "a server without the list")
            assertFalse(api.refuses(Recorded079.ANN))
            val said = api.block(Recorded079.ANN)
            assertEquals(listOf("group-pair") to listOf(Recorded079.GARDEN), said.block!!.leftRooms to said.block!!.stillTogether)
            assertTrue(api.refuses(Recorded079.ANN))
            assertTrue(server.client.listFederationPeers().peers.none { it.refused || it.keyId == Recorded079.ANN }, "the list of peers holds no person")
            assertEquals(listOf("Garden"), api.rooms().sharedWith(Recorded079.ANN).map { it.name })
            assertFalse(api.unblock(Recorded079.ANN).labelKept)
            assertFalse(api.refuses(Recorded079.ANN))
            assertFailsWith<ai.ciris.mobile.shared.api.AnsweredError>("no record of somebody is not \"not blocked\"") { api.refuses("urn:nobody") }
        }
        Unit
    }

    /** The list as the server said it with nobody blocked, with Ann, and after she was unblocked. */
    @Test
    fun theListOfTheBlockedAsTheServerSaidIt() = runBlocking {
        RecordedServer079().use { server ->
            val api = ClientBlockPerson(server.client) { server.url }
            assertEquals(emptyList(), api.everybody())
            api.block(Recorded079.ANN)
            val ann = api.everybody()!!.single()
            assertEquals(Recorded079.ANN to null, ann.keyId to ann.displayName)
            assertEquals("2026-12-25T04:11:16.054Z", ann.sinceWhen().toString())
            api.unblock(Recorded079.ANN)
            assertEquals(emptyList(), api.everybody())
        }
        assertEquals(emptyList(), Recorded079.of("blocked-none", ai.ciris.mobile.shared.models.federation.BlockedPeople.serializer()).blocked)
    }

    /** What else the list can carry or fail with; these are written, not recorded. */
    @Test
    fun theListOfTheBlockedIsOneReadAndNoAnswerIsNoEmptyList() = runBlocking {
        val api = ClientBlockPerson(client) { url }
        assertNull(api.everybody(), "404: a server without the route")
        answers["GET /v1/self/blocked"] = 200 to """{"blocked":[{"key_id":"ann","display_name":"Ann","since":"2026-12-24T00:00:00Z","refusal_rows":["r"]}],"total":1}"""
        val ann = api.everybody()!!.single()
        assertEquals(listOf("ann", "Ann", "2026-12-24T00:00:00Z"), listOf(ann.keyId, ann.displayName, ann.sinceWhen().toString()))
        answers["GET /v1/self/blocked"] = 200 to """{"blocked":[{"key_id":"ann","since":1798070400000},{"key_id":"bob","since":"soon"}],"total":2}"""
        assertEquals(listOf("2026-12-24T00:00:00Z", "null"), api.everybody()!!.map { it.sinceWhen().toString() })
        answers["GET /v1/self/blocked"] = 200 to """{"blocked":[],"total":0}"""
        assertEquals(emptyList(), api.everybody())
        for (no in listOf(503 to """{"error":"store"}""", 200 to "{}")) {
            answers["GET /v1/self/blocked"] = no
            assertFailsWith<Exception>("$no") { api.everybody() }
        }
    }

    /** `trusted` on an id nobody could choose a word for is not this person's judgment. */
    @Test
    fun aWordNobodyChoseIsNeverDrawnAsAJudgment() = runBlocking {
        answers["GET /v1/federation/peers"] = 200 to """{"peers":[${peer(null)}],"total":1}"""
        val plain = client.listFederationPeers().peers.single()
        assertFalse(plain.refused, "a server before 0.7.7 says nothing of it")
        assertEquals(PeerTrustState.TRUSTED, plain.shownTrust)
        val person: LocalPeerState = plain.copy(keyId = "urn:ietf:params:oauth:ckt:sha-256:abc")
        assertFalse(person.keepsAWord)
        assertEquals(PeerTrustState.UNKNOWN, person.shownTrust)
        assertEquals(PeerTrustState.BLOCKED, person.copy(refused = true).shownTrust)
    }

    /** The recorded answers, whole, through what the app reads them with. */
    @Test
    fun theRecordedAnswersAreRead() {
        val halt = Recorded079["halt-status"]
        assertEquals("true" to "3", halt["armed"].toString() to halt["holders"].toString())
        val held = Recorded079.firstOf("messages-held", "messages", ai.ciris.mobile.shared.models.chat.CegChatMessage.serializer())
        assertTrue(held.body.isEmpty() && held.moderation!!.mayReveal == true && held.moderation!!.heldBy(Recorded079.MY_KEY))
        val shown = Recorded079.firstOf("messages-revealed", "messages", ai.ciris.mobile.shared.models.chat.CegChatMessage.serializer())
        assertTrue(shown.body.isNotEmpty() && shown.moderation!!.shownByChoice && !shown.moderation!!.heldBy(Recorded079.MY_KEY))
        assertEquals(Recorded079.ANN, shown.authorPerson)
        assertTrue(Recorded079.of("flags", ai.ciris.mobile.shared.models.chat.RoomFlags.serializer()).items.single().flags.single().let { it.byModerator && it.stands })
    }

    private fun invite(more: String) = """{"invitee_key_id":"me","invites":[{"proposal_id":"g","group_kind":"community","group_id":"g","group_name":"Garden",
        "is_pair_room":false,"private":true,"role":null,"proposer_key_id":"room-key"$more}]}"""

    @Test
    fun whoInvitesIsNamedOnlyFromWhatTheDeviceProved() = runBlocking {
        suspend fun read(more: String): ai.ciris.mobile.shared.models.federation.InboxInvite {
            answers["GET /v1/self/invites"] = 200 to invite(more)
            return client.listMyInvites(url).invites.single()
        }
        val proven = read(""","claims_to_be":"ann","inviter_proven":true,"inviter_person":"ann"""")
        assertEquals("ann", proven.inviter)
        assertNull(proven.proposerKeyId, "the key of a private room names nobody")
        assertTrue(proven.asksAgain && !proven.stillChecked && !proven.notFromThem)
        val unknown = read(""","claims_to_be":"ann","inviter_proven":null,"inviter_person":null""")
        assertNull(unknown.inviter)
        assertTrue(unknown.stillChecked && !unknown.notFromThem && unknown.asksAgain, "a null is sent, and says that a no is asked again")
        val false_ = read(""","claims_to_be":"ann","inviter_proven":false,"inviter_person":null""")
        assertTrue(false_.notFromThem && !false_.stillChecked)
        assertNull(false_.inviter)
        val lying = read(""","claims_to_be":"ann","inviter_proven":null,"inviter_person":"ann"""")
        assertNull(lying.inviter, "a name beside an unproven invitation is still a claim")
        val older = read(""","claims_to_be":"ann","inviter_proven":true""")
        assertFalse(older.asksAgain, "0.7.8 sends no such member, and there a no is for good")
        assertNull(older.inviter)
    }

    @Test
    fun aSentInvitationSaysWhatBecameOfIt() = runBlocking {
        fun row(id: String, state: String) = """{"proposal_id":"$id","invitee_key_id":"$id","role":null,"proposer_key_id":"me","proposed_at":"2026-12-24T00:00:00Z","expires_at":"2026-12-31T00:00:00Z","state":"$state"}"""
        answers["GET /v1/communities/g/invites"] = 200 to """{"community_id":"g","invites":[${listOf("joined", "declined", "expired", "pending").joinToString(",") { row(it, it) }}]}"""
        val read = client.listCommunityInvites("g", url)
        assertEquals(listOf(InviteState.PENDING, InviteState.DECLINED, InviteState.EXPIRED, InviteState.JOINED), rosterInvites(read.invites, joined = true).map { it.state })
        assertEquals(3, rosterInvites(read.invites).size, "before 0.6 a member's row says that they joined")
        assertNull(read.viewerKeyId, "nothing is offered to be taken back")
    }

    @Test
    fun theFlagsOfARoomAndHidingAgainAreAsked() = runBlocking {
        answers["GET /v1/chat/r/flags"] = 200 to """{"community_id":"r","items":[{"community_id":"r","item_attestation_id":"i","waiting":[],
            "flags":[{"flag_attestation_id":"f","class":"infohazard","flagged_by":"k","by_moderator":true,"retractions":["x"],"cleared":true,"asserted_at_ms":7}]}],"hold_served":true}"""
        answers["POST /v1/chat/r/items/i/hide"] = 200 to "{}"
        val flag = client.listRoomFlags("r", url).items.single().flags.single()
        assertTrue(flag.byModerator && !flag.stands)
        client.hideRoomItem("r", "i", url)
        assertEquals("POST /v1/chat/r/items/i/hide", asked.last())
    }

    @Test
    fun theNotesRoomIsKnownFromItsRow() = runBlocking {
        fun rooms(notes: String?) = """{"communities":[{"community_id":"n","name":"notes","member_count":1${notes?.let { ""","is_notes_room":$it""" }.orEmpty()}},
            {"community_id":"g","name":"Garden","member_count":1${notes?.let { ""","is_notes_room":false""" }.orEmpty()}}],"total":2}"""
        answers["GET /v1/communities"] = 200 to rooms("true")
        val said = client.listCommunities(url).communities
        assertTrue(said.sayWhichIsNotes())
        assertEquals(listOf("g"), peopleGroups(said).map { it.communityId })
        assertEquals(listOf("g"), ChatsList.roomRows(said, emptyList(), selfRoom = null, "someone", "a room").map { it.room.communityId })
        answers["GET /v1/communities"] = 200 to rooms(null)
        val silent = client.listCommunities(url).communities
        assertFalse(silent.sayWhichIsNotes(), "an older server: the notes' own answer names it")
        assertEquals(2, peopleGroups(silent).size)
    }

    @Test
    fun aListOfFilesSaysWhatAWithdrawDoes() = runBlocking {
        val effect = """"withdraw_effect":{"message":"words_removed_except_signer","file":"bytes_removed_except_signer"}"""
        answers["GET /v1/chat/r/files"] = 200 to """{"community_id":"r","files":[],$effect}"""
        answers["GET /v1/drive"] = 200 to """{"self_rooms":["n"],"files":[],"total":0}"""
        val drive = ClientDrive(client, { NodeEdition.EDITION_2 }) { url }
        assertEquals(ContentsAfterWithdraw.REMOVED_EXCEPT_SIGNER, ContentsAfterWithdraw.of(drive.readDrive("community", "r").withdrawEffect))
        assertNull(drive.readDrive("self").withdrawEffect, "an older server says nothing here, and the chat's answer is asked")
    }

    /** Every reason `POST /v1/self/identity` gives has a sentence for a person, and never the server's cause. */
    @Test
    fun eachReasonForNoIdentityHasItsSentence() = runBlocking {
        val held = LocalizationHelper.getManager()
        LocalizationHelper.setManager(FirstRunKit.english)
        try {
            val self = mapOf("backend_unknown" to 400, "malformed" to 400, "no_place" to 500, "mint_failed" to 500, "not_finished" to 500)
            val gate = mapOf("invalid_session" to 401, "missing_bearer" to 401, "not_owner" to 403, "store_unavailable" to 503)
            for ((id, status) in self.mapKeys { "self_identity.${it.key}" } + gate.mapKeys { "auth.owner_gate.${it.key}" }) {
                answers["POST /v1/self/identity"] = status to """{"error":"server words","reason_id":"$id","detail":"cause: /private/path"}"""
                val no = assertFailsWith<NodeRefusal> { client.mintUserIdentity(localNodeUrl = url) }
                assertEquals(id, no.reasonId)
                val said = assertNotNull(ai.ciris.mobile.shared.api.declinedBecause(no), id)
                assertFalse("cause" in said || id in said || "bearer" in said || "SYSTEM_ADMIN" in said, "$id: $said")
            }
        } finally {
            held?.let { LocalizationHelper.setManager(it) }
        }
    }
}
