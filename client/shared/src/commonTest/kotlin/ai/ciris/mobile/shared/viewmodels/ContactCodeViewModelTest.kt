package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ContactsApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.ClientMode
import ai.ciris.mobile.shared.models.federation.AddContactResponse
import ai.ciris.mobile.shared.models.federation.AnnounceOwnershipResponse
import ai.ciris.mobile.shared.models.federation.ContactCodeIncludedNode
import ai.ciris.mobile.shared.models.federation.ContactCodeNode
import ai.ciris.mobile.shared.models.federation.ContactCodeResponse
import ai.ciris.mobile.shared.models.federation.ContactListResponse
import ai.ciris.mobile.shared.models.federation.chatLine
import ai.ciris.mobile.shared.models.federation.knownName
import ai.ciris.mobile.shared.models.federation.FederationPeerListResponse
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val AGENT_URL = "http://agent.invalid:8080"
private const val NODE_URL = "http://node.invalid:4243"
private const val OTHER_NODE_URL = "http://other-node.invalid:4243"
private const val PHONE = "node-phone"
private const val LAPTOP = "node-laptop"

/** A node that answers what it is told to, and records where and what it was asked. */
private class FakeContacts(
    /** The devices the person announced. The code carries whatever `nodes` selects of them. */
    var announced: List<String> = listOf(PHONE, LAPTOP),
    var codeError: (nodes: String?) -> NodeRefusal? = { null },
    var addError: NodeRefusal? = null,
    var freshlyEmitted: Boolean = true,
    /** When set, every code read waits here first — a slow node, released by the test. */
    var codeGate: CompletableDeferred<Unit>? = null,
    /** What the node lists as contacts. */
    var listed: List<ai.ciris.mobile.shared.models.federation.Contact> = emptyList(),
    /** The add's answer, when a test needs one other than the default. */
    var addAnswer: (() -> AddContactResponse)? = null,
    /** The rooms the node lists; null is a rooms read that fails. */
    var rooms: List<ai.ciris.mobile.shared.models.federation.CommunityRoom>? = emptyList(),
) : ContactsApi {
    val codeCalls = mutableListOf<Pair<String, String?>>()
    val addCalls = mutableListOf<Pair<String, String>>()
    val announceCalls = mutableListOf<String>()
    val listCalls = mutableListOf<String>()

    override suspend fun listContacts(nodeUrl: String): ContactListResponse {
        listCalls += nodeUrl
        return ContactListResponse(contacts = listed)
    }
    override suspend fun listPeers() = FederationPeerListResponse()
    val roomCalls = mutableListOf<String>()
    /** (node, key id, name) of every label written; [nameRefusal] is thrown in place of taking one. */
    val nameCalls = mutableListOf<Triple<String, String, String?>>()
    var nameRefusal: Exception? = null
    override suspend fun setContactName(nodeUrl: String, keyId: String, name: String?) {
        nameCalls += Triple(nodeUrl, keyId, name)
        nameRefusal?.let { throw it }
        listed = listed.map { if (it.keyId == keyId) it.copy(alias = name, servedName = name ?: it.givenName) else it }
    }
    override suspend fun listRooms(nodeUrl: String): List<ai.ciris.mobile.shared.models.federation.CommunityRoom> {
        roomCalls += nodeUrl
        return rooms ?: throw NodeRefusal(reasonId = null, detail = null, statusCode = 503)
    }

    override suspend fun addContact(nodeUrl: String, keyId: String): AddContactResponse {
        addCalls += nodeUrl to keyId
        addError?.let { throw it }
        addAnswer?.let { return it() }
        return AddContactResponse(keyId = "person-1", freshlyEmitted = freshlyEmitted, chatCommunityId = "pair-1")
    }

    override suspend fun contactCode(nodeUrl: String, nodes: String?): ContactCodeResponse {
        codeCalls += nodeUrl to nodes
        codeGate?.await()
        codeError(nodes)?.let { throw it }
        val named = when (nodes) {
            null -> announced
            "none" -> emptyList()
            else -> nodes.split(',')
        }
        return ContactCodeResponse(
            keyId = "person-me",
            code = "CIRIS-V3-AAAA-${named.size}",
            qrPayload = "CIRIS-V3-AAAA${named.size}",
            availableNodes = announced.map { ContactCodeNode(it, label = it.removePrefix("node-")) },
            includedNodes = named.map { ContactCodeIncludedNode(it) },
        )
    }

    override suspend fun announceThisDevice(nodeUrl: String): AnnounceOwnershipResponse {
        announceCalls += nodeUrl
        announced = announced + PHONE
        return AnnounceOwnershipResponse(announceOwnership = true, announceTakesEffect = "next_boot")
    }
}

/** The real client, its api base the AGENT (as on a with-AI install). The fake must answer every call. */
private fun agentFrontedClient() = CIRISApiClient(baseUrl = AGENT_URL)

class ContactCodeViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    /** Every view model a test makes: stopped AND joined before Main is reset (see [stopViewModels]). */
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private fun vm(api: FakeContacts, client: CIRISApiClient = agentFrontedClient()) =
        // The app hands the VM a provider that follows the ACTIVE node (CIRISApp's
        // effectiveNodeUrl); here the same rule, from the client's mode.
        // `load()` is the screen opening: the model reads nothing until then (CIRISClient#554).
        ContactsViewModel(client, { contactsNodeUrl(client.isNodeMode(), client.baseUrl, NODE_URL) }, api).also { made += it; it.load() }

    // ── A row says what the node said about its chat, and nothing where it did not (#372) ──

    // csd-case: CSD-005 contacts=ok
    @Test
    fun aContactWithAnOpenChatIsNotToldNoMessagesYet() {
        // The field report: a 0.6.6 row carries no `chat_started`, and the pair room holds nine messages.
        val sam = "urn:ietf:params:oauth:ckt:sha-256:SAMSAMSAMSAMSAMSAMSAMSAMSAMSAMSAMSAMSAMSAMS"
        val kim = "urn:ietf:params:oauth:ckt:sha-256:KIMKIMKIMKIMKIMKIMKIMKIMKIMKIMKIMKIMKIMKIMK"
        val pat = "urn:ietf:params:oauth:ckt:sha-256:PATPATPATPATPATPATPATPATPATPATPATPATPATPATP"
        val api = FakeContacts(
            listed = listOf(
                ai.ciris.mobile.shared.models.federation.Contact(keyId = sam),
                ai.ciris.mobile.shared.models.federation.Contact(keyId = kim),
                ai.ciris.mobile.shared.models.federation.Contact(keyId = pat, chatStarted = false),
            ),
            rooms = listOf(
                ai.ciris.mobile.shared.models.federation.CommunityRoom(communityId = "room-sam", name = "chat", memberCount = 2, isPairRoom = true, chatWith = sam),
            ),
        )
        val vm = vm(api)
        vm.refreshContacts()
        val rows = vm.contacts.value.associateBy { it.keyId }
        assertEquals(ai.ciris.mobile.shared.models.federation.ContactChatLine.OPEN, rows.getValue(sam).chatLine(), "the room with Sam is their open conversation")
        assertEquals("room-sam", rows.getValue(sam).chatCommunityId)
        assertNull(rows.getValue(kim).chatLine(), "the node did not say and no room is with Kim: the row says nothing")
        assertEquals(ai.ciris.mobile.shared.models.federation.ContactChatLine.NONE, rows.getValue(pat).chatLine(), "the node said none")
        assertEquals(sam, vm.contacts.value.first().keyId, "an open conversation sorts first")
        assertTrue(api.roomCalls.isNotEmpty() && api.roomCalls.all { it == NODE_URL }, "the rooms were read from the node: ${api.roomCalls}")
    }

    @Test
    fun theRoomsAreNotAskedWhenEveryRowSaidAndAFailedReadLeavesTheRowsUnsaid() {
        val said = FakeContacts(listed = listOf(ai.ciris.mobile.shared.models.federation.Contact(keyId = "a", chatStarted = true)))
        vm(said).refreshContacts()
        assertEquals(0, said.roomCalls.size, "every row said: no rooms read")

        val failing = FakeContacts(listed = listOf(ai.ciris.mobile.shared.models.federation.Contact(keyId = "b")), rooms = null)
        val vm = vm(failing)
        vm.refreshContacts()
        assertEquals(1, vm.contacts.value.size, "the list stands")
        assertNull(vm.contacts.value.single().chatLine(), "never 'No messages yet' for a chat nobody told this device about")
    }

    // ── What this person calls a contact (CIRISClient#380) ───────────────

    private fun served(key: String, given: String? = null, alias: String? = null) =
        ai.ciris.mobile.shared.models.federation.Contact(keyId = key, givenName = given, alias = alias, servedName = alias ?: given, nameServed = true)

    // csd-case: CSD-005 contacts=ok
    @Test
    fun renamingAContactWritesTheLabelToTheNodeAndTheListIsReadAgain() {
        val api = FakeContacts(listed = listOf(served("person-a", given = "Ada")))
        val vm = vm(api)
        vm.refreshContacts()
        vm.startRename(vm.contacts.value.single())
        assertEquals("", vm.rename.value?.draft, "the field starts from the owner's own label, and there is none yet")
        assertEquals("Ada", vm.rename.value?.who)
        vm.editRename("  Ada from work ")
        vm.saveRename()
        assertEquals(listOf(Triple(NODE_URL, "person-a", "Ada from work" as String?)), api.nameCalls, "PUT to the node, trimmed")
        assertNull(vm.rename.value, "the sheet closes on the node's answer")
        assertEquals("Ada from work", vm.contacts.value.single().knownName(), "the row shows what the node now serves")
        // An empty name clears the label: the person's own name shows again.
        vm.startRename(vm.contacts.value.single())
        assertEquals("Ada from work", vm.rename.value?.draft)
        vm.editRename("")
        vm.saveRename()
        assertNull(api.nameCalls.last().third, "empty clears the label")
        assertEquals("Ada", vm.contacts.value.single().knownName())
    }

    @Test
    fun aRefusedRenameKeepsTheSheetOpenWithTheNodesReasonAndANodeThatServesNoNamesOffersNone() {
        val api = FakeContacts(listed = listOf(served("person-a", given = "Ada"), ai.ciris.mobile.shared.models.federation.Contact(keyId = "person-b")))
        val vm = vm(api)
        vm.refreshContacts()
        val b = vm.contacts.value.first { it.keyId == "person-b" }
        vm.startRename(b)
        assertNull(vm.rename.value, "a row with no `display_name` member is a node that serves no names: no rename")
        api.nameRefusal = NodeRefusal(reasonId = "names.not_a_name", detail = "control characters", statusCode = 400)
        vm.startRename(vm.contacts.value.first { it.keyId == "person-a" })
        vm.editRename("bad\u0007name")
        vm.saveRename()
        assertEquals("names.not_a_name", vm.rename.value?.refusal)
        assertEquals(false, vm.rename.value?.saving)
        assertEquals("Ada", vm.contacts.value.first { it.keyId == "person-a" }.knownName(), "nothing changed")
        api.nameRefusal = IllegalStateException("connection reset")
        vm.saveRename()
        assertEquals(CHAT_NO_ANSWER, vm.rename.value?.refusal, "no answer is a sentence, never the transport's text")
        vm.cancelRename()
        assertNull(vm.rename.value)
    }

    // ── GET /v1/contacts is a NODE route, like the rest of People ─────────

    @Test
    fun theContactListIsReadFromTheNodeNotTheAgentFrontDoor() {
        // With an agent at the api base the list used to go to `$baseUrl`, which
        // the route gate charged to the agent front door (CIRISAgent#1213). It
        // follows the same provider as the add, the code and the removal.
        val api = FakeContacts()
        vm(api)
        assertEquals(listOf(NODE_URL), api.listCalls, "the list read names the node")
    }

    // ── A node switch closes the code (Codex, PR #116) ────────────────────

    @Test
    fun aNodeSwitchClosesTheOldNodesCode() {
        val api = FakeContacts()
        var node = NODE_URL
        val vm = ContactsViewModel(agentFrontedClient(), { node }, api).also { made += it }
        vm.openContactCode()
        assertIs<ContactCodeState.Ready>(vm.contactCode.value)

        node = OTHER_NODE_URL
        vm.nodeChanged()
        assertEquals(ContactCodeState.Closed, vm.contactCode.value, "node A's code stayed on screen, shareable as if it were B's")
        assertTrue(vm.contactCodeTicked.value.isEmpty(), "A's device picks are not B's")
    }

    @Test
    fun aCodeStillOutToTheOldNodeDoesNotLandOnTheNewNodesCard() {
        val gate = CompletableDeferred<Unit>()
        val api = FakeContacts(codeGate = gate)
        var node = NODE_URL
        val vm = ContactsViewModel(agentFrontedClient(), { node }, api).also { made += it }
        vm.openContactCode()
        assertEquals(ContactCodeState.Loading, vm.contactCode.value)

        node = OTHER_NODE_URL
        vm.nodeChanged()
        gate.complete(Unit) // node A answers after the switch
        assertEquals(ContactCodeState.Closed, vm.contactCode.value, "node A's code, answered late, was published over node B's card")
        assertEquals(listOf(NODE_URL), api.codeCalls.map { it.first }, "no code was asked of B until the person reopens the card")
    }

    // ── The picker ────────────────────────────────────────────────────────

    @Test
    fun thePickerDefaultsToEveryAnnouncedDeviceWithAllTicked() {
        val api = FakeContacts()
        val vm = vm(api)
        vm.openContactCode()
        assertEquals(ContactCodeNodes.ALL, vm.contactCodeNodes.value)
        assertEquals(listOf<String?>(null), api.codeCalls.map { it.second }, "the default leaves `nodes` absent")
        assertEquals(setOf(PHONE, LAPTOP), vm.contactCodeTicked.value, "every device starts ticked")
        val ready = assertIs<ContactCodeState.Ready>(vm.contactCode.value)
        assertEquals(2, ready.code.includedNodes.size)
    }

    @Test
    fun theNodesQueryIsBuiltFromThePicker() {
        val api = FakeContacts()
        val vm = vm(api)
        vm.openContactCode()
        vm.toggleContactCodeNode(LAPTOP) // from "all": untick one → the list of the rest
        assertEquals(ContactCodeNodes.LIST, vm.contactCodeNodes.value)
        vm.setContactCodeNodes(ContactCodeNodes.NONE)
        vm.setContactCodeNodes(ContactCodeNodes.ALL)
        vm.setContactCodeNodes(ContactCodeNodes.LIST)
        vm.toggleContactCodeNode(LAPTOP) // tick it back: both, sorted
        vm.toggleContactCodeNode(PHONE)
        vm.toggleContactCodeNode(LAPTOP) // nothing ticked is a code with no devices
        assertEquals(
            listOf(null, PHONE, "none", null, PHONE, "$LAPTOP,$PHONE", LAPTOP, "none"),
            api.codeCalls.map { it.second },
        )
    }

    @Test
    fun theQueryNeverSendsAnEmptyListAndSortsWhatItSends() {
        assertNull(contactCodeNodesQuery(ContactCodeNodes.ALL, setOf(PHONE)))
        assertEquals("none", contactCodeNodesQuery(ContactCodeNodes.NONE, setOf(PHONE)))
        assertEquals("none", contactCodeNodesQuery(ContactCodeNodes.LIST, emptySet()))
        assertEquals("$LAPTOP,$PHONE", contactCodeNodesQuery(ContactCodeNodes.LIST, setOf(PHONE, LAPTOP)))
        assertEquals(
            "$NODE_URL/v1/self/contact-code?nodes=$LAPTOP%2C$PHONE",
            CIRISApiClient.contactCodeUrl("$NODE_URL/", "$LAPTOP,$PHONE"),
        )
        assertEquals("$NODE_URL/v1/self/contact-code", CIRISApiClient.contactCodeUrl(NODE_URL, null))
    }

    // ── The honesty rule ──────────────────────────────────────────────────

    @Test
    fun withNothingAnnouncedNoCodeIsOfferedAndTheWayOutIsTheAnnounce() {
        val api = FakeContacts(announced = emptyList())
        val vm = vm(api)
        vm.openContactCode()
        assertEquals(ContactCodeState.Unreachable, vm.contactCode.value, "a code that reaches no one is not shown")
        vm.setContactCodeNodes(ContactCodeNodes.NONE)
        assertEquals(ContactCodeState.Unreachable, vm.contactCode.value, "nor is the no-device one")

        vm.makeThisDeviceReachable()
        assertEquals(listOf(NODE_URL), api.announceCalls)
        assertEquals(MakeReachableState.Done(nextStartAnnounced = false), vm.makeReachable.value, "the node promised no next start")
        assertIs<ContactCodeState.Ready>(vm.contactCode.value, "once a device is announced the code is re-read and shown")
    }

    @Test
    fun aNoDeviceCodeIsShownWhenSomethingIsAnnounced() {
        val vm = vm(FakeContacts())
        vm.openContactCode()
        vm.setContactCodeNodes(ContactCodeNodes.NONE)
        val ready = assertIs<ContactCodeState.Ready>(vm.contactCode.value, "the directory knows this person")
        assertTrue(ready.code.includedNodes.isEmpty())
    }

    // ── Where the calls go ────────────────────────────────────────────────

    @Test
    fun withAnAgentInFrontTheCallsGoToTheNodeNotTheApiBase() {
        val api = FakeContacts()
        val vm = vm(api)
        vm.openContactCode()
        vm.addContact("CIRIS-V3-THEIR-CODE")
        vm.makeThisDeviceReachable()
        assertEquals(listOf(NODE_URL), api.codeCalls.map { it.first }.distinct())
        assertEquals(listOf(NODE_URL to "CIRIS-V3-THEIR-CODE"), api.addCalls)
        assertEquals(listOf(NODE_URL), api.announceCalls)
    }

    @Test
    fun onANodeClientTheCallsFollowTheActiveNode() {
        val api = FakeContacts()
        val client = CIRISApiClient(baseUrl = "http://switched.invalid:4243").apply { setClientMode(ClientMode.NODE) }
        val vm = vm(api, client)
        vm.addContact("CIRIS-V3-THEIR-CODE")
        assertEquals("http://switched.invalid:4243", api.addCalls.single().first, "a grant goes to the node on screen")
    }

    // ── Refusals ──────────────────────────────────────────────────────────

    @Test
    fun aBare404IsAReadThatFailedNotAKindOfNode() {
        // Every node serves the route, so a 404 with no reason id is "did not answer".
        val vm = vm(FakeContacts(codeError = { NodeRefusal(null, null, 404) }))
        vm.openContactCode()
        assertEquals(ContactCodeState.Failed, vm.contactCode.value)
    }

    @Test
    fun a404WithAnIdIsARefusalNotAnOldNode() {
        val vm = vm(FakeContacts(codeError = { NodeRefusal("self.owner_session_required", "sign in", 404) }))
        vm.openContactCode()
        assertEquals(ContactCodeState.Refused("self.owner_session_required"), vm.contactCode.value)
    }

    @Test
    fun aStalePickerIsRefusedByNameAndReloaded() {
        val api = FakeContacts()
        val vm = vm(api)
        vm.openContactCode()
        // LAPTOP is made private elsewhere; the picker still offers it.
        api.announced = listOf(PHONE)
        api.codeError = { nodes ->
            if (nodes != null && LAPTOP in nodes.split(',')) {
                NodeRefusal(ContactsViewModel.NODE_NOT_ANNOUNCED, "not announced", 400)
            } else {
                null
            }
        }
        vm.setContactCodeNodes(ContactCodeNodes.LIST)
        assertEquals(ContactsViewModel.NODE_NOT_ANNOUNCED, vm.contactCodeRefusal.value?.reasonId, "said, by name")
        assertEquals(setOf(PHONE), vm.contactCodeTicked.value, "the private device is dropped")
        val ready = assertIs<ContactCodeState.Ready>(vm.contactCode.value, "and the code for what is left is shown")
        assertEquals(listOf(PHONE), ready.code.includedNodes.map { it.keyId })
        assertEquals(listOf(null, "$LAPTOP,$PHONE", null, PHONE), api.codeCalls.map { it.second })
    }

    // ── Adding someone ────────────────────────────────────────────────────

    @Test
    fun aNodeCodeIsRefusedAsUnresolvableAndNothingIsAdded() {
        val vm = vm(FakeContacts(addError = NodeRefusal("contacts.unresolvable", "does not resolve", 400)))
        vm.addContact("CIRIS-V1-A-NODE-CODE")
        assertEquals("contacts.unresolvable", vm.addRefusalReasonId.value)
        assertNull(vm.justAdded.value)
        assertNull(vm.addOutcome.value)
    }

    /** A whole V4 user code whose payload names version [version] (CIRISVerify `edition2::fedcode`). */
    private fun v4Code(version: Int): String {
        val payload = byteArrayOf(version.toByte(), 1) + ByteArray(32) { it.toByte() } + byteArrayOf(0)
        val crc = ai.ciris.mobile.shared.platform.util.ContactCodeFormat.crc16(payload)
        return "CIRIS-V4-" + ai.ciris.mobile.shared.platform.util.ContactCodeFormat
            .base32Encode(payload + byteArrayOf((crc shr 8).toByte(), crc.toByte())).chunked(4).joinToString("-")
    }

    @Test
    fun aWholeCodeFromANewerCirisSaysUpdateNotDidntComeThroughWhole() {
        // CIRISClient#409: today's node refuses a newer format as malformed_code.
        val vm = vm(FakeContacts(addError = NodeRefusal.fromBody(400, """{"error":"That code didn't come through whole.","reason_id":"contacts.malformed_code","detail":"fedcode_version"}""")))
        vm.addContact(v4Code(5))
        assertEquals("mobile.contacts_code_newer", vm.addRefusalReasonId.value)
        assertNull(vm.justAdded.value)
    }

    @Test
    fun aTruncatedCodeKeepsTheNodesDidntComeThroughWholeLine() {
        val vm = vm(FakeContacts(addError = NodeRefusal.fromBody(400, """{"error":"That code didn't come through whole.","reason_id":"contacts.malformed_code","detail":"fedcode_crc"}""")))
        vm.addContact(v4Code(5).dropLast(7))
        assertEquals("contacts.malformed_code", vm.addRefusalReasonId.value)
    }

    // ── CIRISClient#406: adding an existing person by federation ID is that contact, not a second pending row ──

    private val ericUrn = "urn:ietf:params:oauth:ckt:sha-256:9UyQcGYmCA7xAbCdEfGhIjKlMnOpQrStUvWxYz0123"

    @Test
    fun addingAnExistingContactByFederationIdIsThatContactWithNoRequestAndNoPendingRow() {
        val existing = ai.ciris.mobile.shared.models.federation.Contact(keyId = ericUrn, chatCommunityId = "pair-eric", aliasOverride = "Eric")
        val api = FakeContacts(listed = listOf(existing))
        val vm = vm(api)
        vm.addContact(ericUrn)
        assertEquals(AddContactOutcome.ALREADY, vm.addOutcome.value)
        assertEquals("pair-eric", vm.justAdded.value?.chatCommunityId, "the conversation already open is the one offered")
        assertTrue(api.addCalls.isEmpty(), "nothing is asked of the node")
        assertTrue(vm.pendingContacts.value.isEmpty(), "no second, never-resolving pending row")
    }

    @Test
    fun aNotYetThatNamesAListedPersonIsThatContactMatchedOnThePersonKey() {
        // A 0.6.7 row may carry the person under fed_id with the node under key_id.
        val existing = ai.ciris.mobile.shared.models.federation.Contact(keyId = "node-eric", fedId = ericUrn, chatCommunityId = "pair-eric")
        val api = FakeContacts(
            listed = listOf(existing),
            addAnswer = { AddContactResponse(keyId = ericUrn, fedId = ericUrn, reasonId = "contacts.awaiting_key_body") },
        )
        val vm = vm(api)
        vm.addContact("CIRIS-V4-ERICS-CODE")
        assertEquals(AddContactOutcome.ALREADY, vm.addOutcome.value)
        assertEquals("pair-eric", vm.justAdded.value?.chatCommunityId)
        assertTrue(vm.pendingContacts.value.isEmpty())
    }

    @Test
    fun aPendingRowNamesThePersonOrThisPersonNeverTheirUrn() {
        val p = PendingContact(code = "c", keyId = ericUrn, fedId = ericUrn, reasonId = "contacts.awaiting_key_body", detail = null, convergesOnItsOwn = true)
        assertNull(ai.ciris.mobile.shared.ui.screens.pendingWho(p), "no name known: the row says 'this person', never the urn")
        ai.ciris.mobile.shared.ceg.PersonNames.learn(mapOf(ericUrn to "Eric"))
        assertEquals("Eric", ai.ciris.mobile.shared.ui.screens.pendingWho(p))
        ai.ciris.mobile.shared.ceg.PersonNames.learn(emptyMap())
    }

    @Test
    fun addingTheSamePersonAgainIsAlreadyAddedNotAnError() {
        val api = FakeContacts(freshlyEmitted = false)
        val vm = vm(api)
        vm.addContact("CIRIS-V3-THEIR-CODE")
        assertEquals(AddContactOutcome.ALREADY, vm.addOutcome.value)
        assertNull(vm.addRefusalReasonId.value)
        assertNull(vm.addError.value)
        assertNotNull(vm.justAdded.value, "the chat is still offered")

        api.freshlyEmitted = true
        vm.addContact("CIRIS-V3-SOMEONE-NEW")
        assertEquals(AddContactOutcome.ADDED, vm.addOutcome.value)
    }

    // ── Session ───────────────────────────────────────────────────────────

    @Test
    fun signingOutClosesTheCardAndForgetsThePicker() {
        val vm = vm(FakeContacts())
        vm.openContactCode()
        vm.toggleContactCodeNode(PHONE)
        vm.clearSessionState()
        assertEquals(ContactCodeState.Closed, vm.contactCode.value)
        assertEquals(ContactCodeNodes.ALL, vm.contactCodeNodes.value)
        assertTrue(vm.contactCodeTicked.value.isEmpty())
    }
}
