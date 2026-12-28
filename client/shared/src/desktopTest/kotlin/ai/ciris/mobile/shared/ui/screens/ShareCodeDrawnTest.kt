package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ClientContactsApi
import ai.ciris.mobile.shared.api.ContactsApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.federation.AddContactResponse
import ai.ciris.mobile.shared.models.federation.AnnounceOwnershipResponse
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.models.federation.ContactCodeIncludedNode
import ai.ciris.mobile.shared.models.federation.ContactCodeNode
import ai.ciris.mobile.shared.models.federation.ContactCodeResponse
import ai.ciris.mobile.shared.models.federation.ContactListResponse
import ai.ciris.mobile.shared.models.federation.FederationPeerListResponse
import ai.ciris.mobile.shared.ui.components.OwnIdentityBlock
import ai.ciris.mobile.shared.viewmodels.ContactCodeState
import ai.ciris.mobile.shared.viewmodels.ContactsViewModel
import ai.ciris.mobile.shared.viewmodels.MakeReachableState
import ai.ciris.mobile.shared.viewmodels.OwnIdentityApi
import ai.ciris.mobile.shared.viewmodels.OwnIdentityViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModel
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * **Share my contact code (CSD-092), drawn**: nothing is stated to the federation before a yes, a no and a lost answer
 * are two lines, and the name and the codes say what the last read came to.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ShareCodeDrawnTest {

    private val made = mutableListOf<ViewModel>()

    @BeforeTest
    fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined) }

    @AfterTest
    fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private class Node : ContactsApi {
        var offered = emptyList<String>()
        /** What the node says of the devices it offers. */
        var listedPublicly = true
        var included = emptyList<String>()
        var codeError: Exception? = null
        var codeReads = 0
        var announce: suspend () -> AnnounceOwnershipResponse = { AnnounceOwnershipResponse(announceOwnership = true) }
        var announced = 0
        var listed: suspend () -> Boolean = { throw IOException("not asked in this test") }
        var listReads = 0

        override suspend fun listContacts(nodeUrl: String) = ContactListResponse()
        override suspend fun listPeers() = FederationPeerListResponse()
        override suspend fun listRooms(nodeUrl: String): List<CommunityRoom> = emptyList()
        override suspend fun addContact(nodeUrl: String, keyId: String): AddContactResponse = error("not asked")
        override suspend fun contactCode(nodeUrl: String, nodes: String?): ContactCodeResponse {
            codeReads += 1
            codeError?.let { throw it }
            return ContactCodeResponse(keyId = "mira", code = "CIRIS-V4-AAAA", qrPayload = "CIRIS-V4-AAAA", availableNodes = offered.map { ContactCodeNode(it, label = it, announced = listedPublicly, thisNode = true) },
                includedNodes = included.map { ContactCodeIncludedNode(it) })
        }
        override suspend fun announceThisDevice(nodeUrl: String): AnnounceOwnershipResponse { announced += 1; return announce() }
        override suspend fun thisDeviceIsAnnounced(nodeUrl: String): Boolean { listReads += 1; return listed() }
    }

    private class Me : OwnIdentityApi {
        var name: suspend () -> Pair<String?, String?> = { "mira-key" to "Mira" }
        var nameReads = 0
        var code: suspend () -> String = { "CIRIS-V4-MIRA" }
        var write: suspend () -> Unit = {}
        val written = mutableListOf<String>()
        override suspend fun readName(nodeUrl: String): Pair<String?, String?> { nameReads += 1; return name() }
        override suspend fun writeName(nodeUrl: String, name: String) { written += name; write() }
        override suspend fun code(nodeUrl: String, nodes: String?) = code()
    }

    private fun contacts(node: Node) =
        ContactsViewModel(CIRISApiClient("http://127.0.0.1:9"), { "http://127.0.0.1:9" }, node).also { made += it }
    private fun own(me: Me) = OwnIdentityViewModel(me) { "http://127.0.0.1:9" }.also { made += it }

    @Composable
    private fun Block(vm: OwnIdentityViewModel) {
        val identity by vm.identity.collectAsState()
        val rename by vm.rename.collectAsState()
        LaunchedEffect(Unit) { vm.load() }
        OwnIdentityBlock(identity, rename, vm::startRename, vm::editDraft, vm::askConfirm, vm::confirm, vm::cancel)
    }

    @Composable
    private fun Card(vm: ContactsViewModel, own: OwnIdentityViewModel?) {
        val state by vm.contactCode.collectAsState()
        val nodes by vm.contactCodeNodes.collectAsState()
        val ticked by vm.contactCodeTicked.collectAsState()
        val refusal by vm.contactCodeRefusal.collectAsState()
        val reach by vm.makeReachable.collectAsState()
        // People draws the card while the code is open, and its list otherwise.
        if (state == ContactCodeState.Closed) return
        ContactCodeCard(
            state, nodes, ticked, refusal, reach, vm::setContactCodeNodes, vm::toggleContactCodeNode,
            vm::makeThisDeviceReachable, vm::closeContactCode, ownBlock = own?.let { { Block(it) } },
        )
    }

    private fun <T> card(node: Node, vm: ContactsViewModel = contacts(node), own: OwnIdentityViewModel? = null, read: TaggedPage.() -> T): T {
        vm.openContactCode()
        return TaggedPage.of(content = { Card(vm, own) }, read = read)
    }

    // ── Make this device reachable ──────────────────────────────────────────

    // csd-case: CSD-092 announce=done
    // csd-case: CSD-092 reach_result=done
    // csd-case: CSD-092 code.kind=unreachable
    @Test
    fun nothingIsStatedToTheFederationBeforeTheYes() {
        val node = Node()
        card(node) {
            press("btn_contact_code_make_reachable")
            assertEquals(0, node.announced, "the press opens a sheet and sends nothing")
            assertTrue("sheet_contacts_share_reach_sheet" in this, "drawn: ${tags.keys.sorted()}")
            for (n in 1..3) assertTrue("contacts_share_reach_sheet_fact_$n" in this, "fact $n")
            assertEquals("mobile.announce_take_back", tags["contacts_share_reach_sheet_note"], "and whether it can be taken back")
            press("btn_contacts_share_reach_sheet_cancel")
            assertFalse("sheet_contacts_share_reach_sheet" in this)
            assertEquals(0, node.announced)

            press("btn_contact_code_make_reachable")
            press("btn_contacts_share_reach_sheet_confirm")
            assertEquals(1, node.announced)
            assertFalse("sheet_contacts_share_reach_sheet" in this)
            assertEquals("mobile.contact_code_reach_done", tags["text_contact_code_reachable_status"], "no promise the device didn't make")
            assertEquals(2, node.codeReads, "a done announce reads the code again")
        }
    }

    // csd-case: CSD-092 announce=done
    @Test
    fun theNextStartIsPromisedOnlyWhereTheAnswerSaysSo() {
        for ((said, line) in listOf(true to "mobile.contact_code_reach_done_next_start", false to "mobile.contact_code_reach_done", null to "mobile.contact_code_reach_done")) {
            val node = Node().apply { announce = { AnnounceOwnershipResponse(announceOwnership = true, nextStartAnnounced = said) } }
            card(node) {
                press("btn_contact_code_make_reachable"); press("btn_contacts_share_reach_sheet_confirm")
                assertEquals(line, tags["text_contact_code_reachable_status"], "next_start_announced=$said")
            }
        }
    }

    // csd-case: CSD-092 announce=refused
    // csd-case: CSD-092 reach_result=refused
    @Test
    fun aRefusedAnnounceIsSaidByItsIdAndNothingIsReadAgain() {
        fun said(refusal: NodeRefusal): String? {
            val node = Node().apply { announce = { throw refusal } }
            return card(node) {
                press("btn_contact_code_make_reachable"); press("btn_contacts_share_reach_sheet_confirm")
                assertEquals(0, node.listReads, "a no needs no second look")
                assertFalse("txt_contacts_share_reach_unknown" in this)
                tags["text_contact_code_reachable_status"]
            }
        }
        assertEquals("mobile.contact_code_reach_anonymous", said(NodeRefusal("setup_anonymous_requires_unannounced", "go back", 409)))
        assertEquals("mobile.contact_code_make_reachable_failed", said(NodeRefusal("some.id_without_words", "english with a key id", 409)), "neither the id nor the device's English")
        assertEquals("mobile.contact_code_make_reachable_failed", said(NodeRefusal(null, "invalid or expired session", 401)))
    }

    // csd-case: CSD-092 announce=failed
    // csd-case: CSD-092 reach_result=failed
    // csd-case: CSD-092 bound=ok
    // csd-case: CSD-092 bound=failed
    // csd-case: CSD-092 bound.kind=listed
    // csd-case: CSD-092 bound.kind=refused
    @Test
    fun aLostAnswerIsNotKnownAndTheDeviceIsAskedWhatItHolds() {
        fun checked(answer: Exception, listed: suspend () -> Boolean): String? {
            val node = Node().apply { announce = { throw answer }; this.listed = listed }
            return card(node) {
                press("btn_contact_code_make_reachable"); press("btn_contacts_share_reach_sheet_confirm")
                assertEquals("mobile.data_act_no_answer", tags["txt_contacts_share_reach_unknown"])
                assertFalse("text_contact_code_reachable_status" in this, "neither done nor refused")
                assertEquals(1, node.listReads)
                assertEquals(1, node.announced, "nothing is sent again")
                assertTrue(canPress("btn_contact_code_make_reachable"))
                tags["txt_contacts_share_reach_checked"]
            }
        }
        assertEquals("mobile.contact_code_reach_found", checked(IOException("reset")) { true })
        assertEquals("mobile.contact_code_reach_not_found", checked(IOException("reset")) { false })
        assertEquals("mobile.contact_code_reach_found", checked(NodeRefusal(null, "set net.announce_ownership failed", 500)) { true })
        assertEquals(null, checked(IOException("reset")) { throw NodeRefusal("federation.people_nodes_unavailable", "english", 503) })
        assertEquals(null, checked(IOException("reset")) { throw IOException("reset") })
    }

    @Test
    fun anAnswerToAClosedCardOpensNothingAndIsNotSentTwice() {
        val answer = CompletableDeferred<AnnounceOwnershipResponse>()
        val node = Node().apply { announce = { answer.await() } }
        val vm = contacts(node)
        card(node, vm) {
            press("btn_contact_code_make_reachable"); press("btn_contacts_share_reach_sheet_confirm")
            assertFalse(canPress("btn_contact_code_make_reachable"), "off while it is out")
            press("btn_contact_code_close")
            // Opened again while the first is still out: it says so, and can't be pressed a second time.
            vm.openContactCode(); settle()
            assertFalse(canPress("btn_contact_code_make_reachable"))
            press("btn_contact_code_close")
            val reads = node.codeReads
            answer.complete(AnnounceOwnershipResponse(announceOwnership = true))
            settle()
            assertEquals(ContactCodeState.Closed, vm.contactCode.value, "the card stays closed")
            assertEquals(reads, node.codeReads)
            assertEquals(MakeReachableState.Idle, vm.makeReachable.value, "the next opening starts afresh")
        }
        assertEquals(1, node.announced)
    }

    // ── A device that isn't listed ─────────────────────────────────────────

    /** The node offers this device with `announced: false`: its code reaches it, so it is drawn, and the lines say how it stands. */
    // csd-case: CSD-092 code.kind=ready
    @Test
    fun aDeviceThatIsNotListedHasACodeAndTheLinesSayHowItStands() {
        val node = Node().apply { offered = listOf("phone"); listedPublicly = false; included = listOf("phone") }
        val vm = contacts(node)
        card(node, vm) {
            assertTrue(vm.contactCode.value is ContactCodeState.Ready)
            assertEquals("populated", tags["state_contacts_share_code"])
            for (tag in listOf("card_contact_code", "qr_contact_code", "text_contact_code", "btn_contact_code_copy", "row_contact_code_node_phone")) assertTrue(tag in this, "$tag of ${tags.keys.sorted()}")
            for (tag in listOf("contact_code_unreachable", "btn_contact_code_make_reachable")) assertFalse(tag in this, tag)
            assertEquals("mobile.contact_code_unlisted_note", tags["text_contact_code_private_note"])
        }
        // A code that names no device: the directory doesn't have this one either.
        card(Node().apply { offered = listOf("phone"); listedPublicly = false }) {
            assertEquals("mobile.contact_code_included_none_unlisted", tags["text_contact_code_included"])
        }
    }

    @Test
    fun aListedDeviceKeepsItsLines() = card(Node().apply { offered = listOf("phone") }) {
        assertEquals("mobile.contact_code_private_note", tags["text_contact_code_private_note"])
        assertEquals("mobile.contact_code_included_none", tags["text_contact_code_included"])
    }

    // ── The code read ───────────────────────────────────────────────────────

    // csd-case: CSD-092 code=failed
    // csd-case: CSD-092 code.kind=refused
    @Test
    fun aRefusedCodeIsItsOwnStateAndDrawsNothingTheDeviceWrote() {
        card(Node().apply { codeError = NodeRefusal("self.contact_code_unencodable", "key ckt:9Uy… half absent", 409) }) {
            assertEquals("refused", tags["state_contacts_share_code"])
            assertTrue("state_contacts_share_code__refused" in this, "drawn: ${tags.keys.sorted()}")
            assertFalse("contact_code_error" in this)
            assertFalse(tags.values.any { it != null && "half absent" in it }, "$tags")
        }
        for (e in listOf(IOException("reset"), NodeRefusal(null, null, 404))) card(Node().apply { codeError = e }) {
            assertEquals("error", tags["state_contacts_share_code"])
            assertTrue(tags["contact_code_error"].orEmpty().contains("mobile.contact_code_no_answer"), "${tags["contact_code_error"]}")
            assertFalse("state_contacts_share_code__refused" in this)
        }
    }

    // ── Who the code is ─────────────────────────────────────────────────────

    // csd-case: CSD-092 name.kind=named
    // csd-case: CSD-092 name.kind=unnamed
    // csd-case: CSD-092 name.kind=refused
    // csd-case: CSD-092 name=failed
    @Test
    fun theNameSaysWhatTheReadCameTo() {
        fun line(me: Me): Triple<String?, String?, Boolean> = card(Node(), own = own(me)) {
            val state = tags["state_contacts_own_name"]
            Triple(state, tags["txt_own_id_name"] ?: tags["state_contacts_own_name__$state"], canPress("btn_own_id_rename"))
        }
        val out = CompletableDeferred<Pair<String?, String?>>()
        assertEquals(Triple("loading", "mobile.common_loading", false), line(Me().apply { name = { out.await() } }))
        assertEquals(Triple("populated", "Mira", true), line(Me()))
        assertEquals(Triple("empty", "mobile.own_id_name_none", true), line(Me().apply { name = { "mira-key" to null } }))
        assertEquals("refused", line(Me().apply { name = { throw NodeRefusal("auth.owner_gate.not_owner", "english", 403) } }).first)
        assertEquals(Triple("error", "mobile.own_id_name_unread", false), line(Me().apply { name = { throw IOException("reset") } }))
    }

    // csd-case: CSD-092 long_code=failed
    // csd-case: CSD-092 short_code=failed
    @Test
    fun eachOpeningReadsTheNameAndBothCodesAfreshAndKeepsNothingOfTheLast() {
        val me = Me()
        val vm = own(me)
        card(Node(), own = vm) {
            assertTrue(canPress("btn_own_id_copy_long") && canPress("btn_own_id_copy_short") && canPress("btn_own_id_copy_urn"))
            press("btn_own_id_rename")
            type("input_own_id_name", "Mira B.")
        }
        me.name = { throw IOException("reset") }
        me.code = { throw IOException("reset") }
        card(Node(), own = vm) {
            assertEquals("error", tags["state_contacts_own_name"])
            assertFalse("input_own_id_name" in this, "the rename starts closed")
            for (old in listOf("txt_own_id_name", "txt_own_id_short", "btn_own_id_copy_name", "btn_own_id_copy_long", "btn_own_id_copy_short", "btn_own_id_copy_urn", "btn_own_id_rename")) {
                assertFalse(old in this, "$old is of the last visit")
            }
        }
        assertEquals(2, me.nameReads)
    }

    // csd-case: CSD-092 rename=failed
    // csd-case: CSD-092 rename_result=failed
    @Test
    fun aRenameWithoutAnAnswerReadsTheNameAgain() {
        for (lost in listOf(IOException("reset"), NodeRefusal(null, null, 502))) {
            val me = Me().apply { write = { throw lost } }
            card(Node(), own = own(me)) {
                press("btn_own_id_rename"); type("input_own_id_name", "Mira B."); press("btn_own_id_rename_save")
                me.name = { "mira-key" to "Mira B." }
                press("btn_own_id_rename_confirm")
                assertEquals(listOf("Mira B."), me.written, "sent once")
                assertEquals("mobile.own_id_rename_no_answer", tags["txt_own_id_rename_outcome"])
                assertEquals("Mira B.", tags["txt_own_id_name"], "what the device holds now")
                assertEquals(2, me.nameReads)
            }
        }
    }

    // csd-case: CSD-092 rename=refused
    // csd-case: CSD-092 rename_result=refused
    @Test
    fun aRefusedRenameReadsNothingAgain() {
        val me = Me().apply { write = { throw NodeRefusal("names.not_a_name", "english", 400) } }
        card(Node(), own = own(me)) {
            press("btn_own_id_rename"); type("input_own_id_name", "Mira B."); press("btn_own_id_rename_save"); press("btn_own_id_rename_confirm")
            assertEquals("mobile.setup_apply_refused", tags["txt_own_id_rename_outcome"], "without words loaded its id has no sentence, and the id is never drawn")
            assertEquals("Mira", tags["txt_own_id_name"])
            assertEquals(1, me.nameReads)
        }
    }

    @Test
    fun saveSaysWhyItIsOff() {
        card(Node(), own = own(Me())) {
            press("btn_own_id_rename")
            assertFalse(canPress("btn_own_id_rename_save"))
            assertEquals("mobile.own_id_rename_needs_name", tags["btn_own_id_rename_save__reason"], "it still holds the name")
            type("input_own_id_name", " ")
            assertEquals("mobile.own_id_rename_needs_name", tags["btn_own_id_rename_save__reason"], "it is blank")
            type("input_own_id_name", "Mira B.")
            assertTrue(canPress("btn_own_id_rename_save"))
            assertFalse("btn_own_id_rename_save__reason" in this)
        }
    }

    // ── Over the wire ───────────────────────────────────────────────────────

    // csd-case: CSD-092 bound=ok
    @Test
    fun whetherTheDeviceIsAnnouncedIsReadFromTheOwnersList() {
        val asked = CopyOnWriteArrayList<String>()
        val owner = "urn:ietf:params:oauth:ckt:sha-256:9Uy/Q"
        var people: Pair<Int, String> = 200 to """{"nodes":["laptop","this-device"]}"""
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex ->
                asked += "${ex.requestMethod} ${ex.requestURI.rawPath}"
                val (status, body) = when {
                    ex.requestURI.path == "/v1/setup/owned-nodes" -> 200 to """{"owner":"$owner","nodes":[{"key_id":"laptop"},{"key_id":"this-device","is_self":true}]}"""
                    ex.requestURI.path.startsWith("/v1/federation/people/") -> people
                    ex.requestURI.path == "/v1/federation/announce" -> 200 to """{"announce_ownership":true,"announce_takes_effect":"next_boot","next_start_announced":true}"""
                    else -> 404 to ""
                }
                val bytes = body.toByteArray()
                ex.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
                if (bytes.isNotEmpty()) ex.responseBody.use { it.write(bytes) }
                ex.close()
            }
            start()
        }
        try {
            val url = "http://127.0.0.1:${server.address.port}"
            val api = ClientContactsApi(CIRISApiClient(url, null))
            runBlocking {
                assertTrue(api.thisDeviceIsAnnounced(url))
                assertEquals("GET /v1/federation/people/urn:ietf:params:oauth:ckt:sha-256:9Uy%2FQ/nodes", asked.last())
                people = 200 to """{"nodes":["laptop"]}"""
                assertFalse(api.thisDeviceIsAnnounced(url))
                people = 501 to """{"error":"english","reason_id":"federation.people_nodes_not_in_62"}"""
                assertEquals("federation.people_nodes_not_in_62", assertFailsWith<NodeRefusal> { api.thisDeviceIsAnnounced(url) }.reasonId)
                assertEquals(true, api.announceThisDevice(url).nextStartAnnounced)
            }
        } finally {
            server.stop(0)
        }
    }
}
