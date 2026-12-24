package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ChatWithPerson
import ai.ciris.mobile.shared.api.ConnectRequestsApi
import ai.ciris.mobile.shared.api.ConsentWithdrawApi
import ai.ciris.mobile.shared.api.ContactRequestsApi
import ai.ciris.mobile.shared.api.ContactsApi
import ai.ciris.mobile.shared.api.FoundChat
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.drive.NoteListing
import ai.ciris.mobile.shared.models.federation.AddContactResponse
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.models.federation.ConnectRequest
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.models.federation.ContactListResponse
import ai.ciris.mobile.shared.models.federation.ContactRequest
import ai.ciris.mobile.shared.models.federation.ContactRequestIgnoreAnswer
import ai.ciris.mobile.shared.models.federation.ContactRequestList
import ai.ciris.mobile.shared.models.federation.FederationPeerListResponse
import ai.ciris.mobile.shared.models.federation.InboxInvite
import ai.ciris.mobile.shared.models.federation.InviteAnswer
import ai.ciris.mobile.shared.models.federation.InviteInbox
import ai.ciris.mobile.shared.models.federation.RemoveContactResponse
import ai.ciris.mobile.shared.models.federation.RequestRoute
import ai.ciris.mobile.shared.platform.QrCameraAccess
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.testing.TestAutomationState
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.ChatsApi
import ai.ciris.mobile.shared.viewmodels.ChatsViewModel
import ai.ciris.mobile.shared.viewmodels.ContactOpens
import ai.ciris.mobile.shared.viewmodels.ContactRequestsViewModel
import ai.ciris.mobile.shared.viewmodels.ContactsViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.use
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val NODE = "http://node.invalid:4243"
private const val ANN = "urn:ietf:params:oauth:ckt:sha-256:AnnAnnAnnAnnAnnAnnAnnAnnAnnAnnAnnAnnAnnAnn0"
private const val BEN = "urn:ietf:params:oauth:ckt:sha-256:BenBenBenBenBenBenBenBenBenBenBenBenBenBen0"
private const val CODE = "CIRIS-V4-AAAABBBBCCCCDDDDEEEEFFFFGGGG"

/** What the People page draws and what a press on it does (CSD-005, CSD-109), on the real screen and models with a node that answers as told. */
class PeopleScreenDrawnTest {
    private val drawn = mutableMapOf<String, String?>()
    private val made = mutableListOf<ViewModel>()

    private class Node : ContactsApi, ConsentWithdrawApi, ConnectRequestsApi {
        var rows = listOf(Contact(keyId = ANN, servedName = "Ann", identity = ANN, kind = "user"), Contact(keyId = BEN, servedName = "Ben", identity = BEN, kind = "user"))
        var listGate: CompletableDeferred<Unit>? = null
        var listError: Exception? = null
        var inbox = emptyList<InboxInvite>()
        var kept = emptyList<ConnectRequest>()
        var keptError: Exception? = null
        var addAnswer: (String) -> AddContactResponse = { AddContactResponse(keyId = "person-1", freshlyEmitted = true) }
        var declineError: Exception? = null
        val added = mutableListOf<String>()
        val removed = mutableListOf<String>()
        val declined = mutableListOf<String>()
        val keptActs = mutableListOf<String>()

        override suspend fun listContacts(nodeUrl: String): ContactListResponse {
            listGate?.await()
            listError?.let { throw it }
            return ContactListResponse(contacts = rows, total = rows.size)
        }
        override suspend fun listPeers() = FederationPeerListResponse()
        override suspend fun addContact(nodeUrl: String, keyId: String): AddContactResponse { added += keyId; return addAnswer(keyId) }
        override suspend fun contactCode(nodeUrl: String, nodes: String?) = throw NodeRefusal(null, null, 0)
        override suspend fun announceThisDevice(nodeUrl: String) = throw NodeRefusal(null, null, 0)
        override suspend fun pairRoomInvites(nodeUrl: String) = InviteInbox(invites = inbox)
        override suspend fun declinePairRoomInvite(nodeUrl: String, proposalId: String): InviteAnswer {
            declined += proposalId
            declineError?.let { throw it }
            inbox = emptyList()
            return InviteAnswer(state = "declined")
        }
        override suspend fun removeContact(nodeUrl: String, keyId: String): RemoveContactResponse {
            removed += keyId
            rows = rows.filterNot { it.keyId == keyId }
            return RemoveContactResponse(keyId = keyId, removed = listOf("node-1"), withdrawnEverywhere = true, withdrawalSignedBy = listOf("me"))
        }
        override suspend fun revokeGrant(nodeUrl: String, attestationId: String, token: String?) = throw NodeRefusal(null, null, 0)

        override suspend fun list(nodeUrl: String) = kept
        override suspend fun tryNow(nodeUrl: String, requestId: String) { keptActs += "try $requestId"; keptError?.let { throw it } }
        override suspend fun cancel(nodeUrl: String, requestId: String) { keptActs += "cancel $requestId"; keptError?.let { throw it } }
    }

    @BeforeTest
    fun arm() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        TestAutomation.configure(
            onRegister = { tag, _, _, _, _, text -> drawn[tag] = text },
            onUnregister = { drawn.remove(it) },
            onSetScreen = {},
            onClear = { drawn.clear() },
            isEnabled = { true },
        )
    }

    @AfterTest
    fun disarm() {
        TestAutomation.clearTextInputRequest()
        TestAutomation.configure(onRegister = { _, _, _, _, _, _ -> }, onUnregister = {}, onSetScreen = {}, onClear = {}, isEnabled = { false })
        stopViewModels(made)
        Dispatchers.resetMain()
    }

    private inner class Page(val look: () -> Unit) {
        fun press(tag: String) {
            assertTrue(TestAutomation.triggerClick(tag), "$tag is not there to press: ${drawn.keys}")
            look()
        }
        fun type(tag: String, text: String) {
            TestAutomation.requestTextInput(tag, text, clearFirst = true)
            look()
        }
        fun gone(tag: String) = assertFalse(TestAutomation.triggerClick(tag), "$tag still takes a press")
        fun scroll(direction: String) {
            TestAutomationState.requestScroll("", direction, 60_000, "people")
            repeat(3) { look() }
        }
    }

    private fun model(node: Node, ends: Boolean = true, edition: NodeEdition = NodeEdition.EDITION_2): Pair<ContactsViewModel, ContactOpens> {
        val opens = ContactOpens(
            nodeKeeps = { true }, kept = node, find = { _, _ -> FoundChat(ChatWithPerson.NONE) },
        ) { _, _, _ -> throw IllegalStateException("nothing here opens a chat") }.also { made += it }
        val vm = ContactsViewModel(
            CIRISApiClient(baseUrl = NODE), { NODE }, node, node, edition = { edition }, opens = opens, removalEndsContact = { ends },
            pendingWait = { awaitCancellation() },
        ).also { made += it }
        return vm to opens
    }

    /** People in English, as the shell's second place, kept up while [steps] press on it. */
    private fun people(
        vm: ContactsViewModel,
        requests: ContactRequestsViewModel? = null,
        onOpenChat: (Contact, String, String?) -> Unit = { _, _, _ -> },
        chats: ChatsViewModel? = null,
        steps: Page.() -> Unit,
    ) {
        drawn.clear()
        ImageComposeScene(900, 4200, Density(1.5f)) {
            FirstRunKit.Themed {
                ContactsScreen(vm, onBack = {}, onOpenChat = onOpenChat, requests = requests, chats = chats, destination = PeopleDestination(camera = QrCameraAccess.Granted, onOpenGroup = {}))
            }
        }.use { scene ->
            var at = 0L
            val look = { repeat(10) { scene.render(at).close(); at += 100_000_000L } }
            look()
            Page(look).steps()
        }
    }

    private fun facts(prefix: String) = (1..3).map { drawn["${prefix}_fact_$it"].orEmpty() }

    private fun outcomeLine(vm: ContactsViewModel) = outcomeTag(vm.outcome.value.result)?.let { drawn[it] }

    // ── An add signs, so it is asked first ───────────────────────────────

    @Test
    fun anAddIsAskedFirstAndSentOncePerConfirm() {
        val node = Node()
        val (vm, _) = model(node)
        people(vm) {
            press(PeopleTags.ADD_OPEN)
            type(PeopleTags.ADD_KEY, CODE)
            press(PeopleTags.ADD_SUBMIT)
            assertEquals("Add a Contact", drawn["sheet_contacts_add"])
            val (who, learn, signs) = facts("contacts_add")
            assertTrue("The person whose code this is: CIRIS-V4-AAAABBB" in who, who)
            assertEquals("Which devices are yours, and how to reach them. Adding someone also sends them a request to chat.", learn)
            assertEquals("You. This device signs the change as you.", signs)
            assertTrue(node.added.isEmpty(), "the press on Add sends nothing")
            press("btn_contacts_add_cancel")
            assertNull(drawn["sheet_contacts_add"])
            assertTrue(node.added.isEmpty(), "Cancel sends nothing, and the code stays in its field")
            press(PeopleTags.ADD_SUBMIT)
            press("btn_contacts_add_confirm")
            gone("btn_contacts_add_confirm")
            assertEquals(listOf(CODE), node.added)
        }
    }

    @Test
    fun aPersonsIdIsAddedUnderTheirOwnNameAndTheHintSaysThatItWorks() {
        val node = Node()
        val (vm, _) = model(node)
        people(vm) {
            press(PeopleTags.ADD_OPEN)
            val hint = drawn[PeopleTags.ADD_HINT].orEmpty()
            assertTrue("paste their federation ID" in hint && "this device then looks them up" in hint, hint)
            type(PeopleTags.ADD_KEY, ANN)
            press(PeopleTags.ADD_SUBMIT)
            assertEquals("Ann · AnnAnnAnnAnn…", facts("contacts_add")[0], "a person this device knows is named")
            press("btn_contacts_add_confirm")
        }
        assertTrue(node.added.isEmpty(), "Ann is a contact already: there is nothing to add")
    }

    @Test
    fun theAddsQuestionGoesWithItsCard() {
        val node = Node()
        val (vm, _) = model(node)
        people(vm) {
            press(PeopleTags.ADD_OPEN)
            type(PeopleTags.ADD_KEY, CODE)
            press(PeopleTags.ADD_SUBMIT)
            press(PeopleTags.ADD_OPEN)
            assertNull(drawn["sheet_contacts_add"], "the card was closed under it")
            press(PeopleTags.ADD_OPEN)
            assertNull(drawn["sheet_contacts_add"], "and opening the card asks nothing by itself")
        }
        assertTrue(node.added.isEmpty())
    }

    @Test
    // csd-case: CSD-005 retry=done
    fun askingAgainForAHeldCodeIsAskedFirstToo() {
        val node = Node()
        node.addAnswer = { AddContactResponse(keyId = "", reasonId = "contacts.awaiting_key_body") }
        val (vm, _) = model(node)
        people(vm) {
            press(PeopleTags.ADD_OPEN)
            type(PeopleTags.ADD_KEY, CODE)
            press(PeopleTags.ADD_SUBMIT)
            press("btn_contacts_add_confirm")
            assertEquals(listOf(CODE), node.added)
            val retry = drawn.keys.single { it.startsWith("btn_contacts_pending_retry_") }
            press(retry)
            assertEquals(3, facts("contacts_retry").count { it.isNotEmpty() })
            assertTrue("CIRIS-V4-AAAABBB" in facts("contacts_retry")[0], "the code the device named nobody for")
            assertEquals(1, node.added.size, "the press sends nothing")
            press("btn_contacts_retry_cancel")
            assertEquals(1, node.added.size)
            press(retry)
            press("btn_contacts_retry_confirm")
            assertEquals(listOf(CODE, CODE), node.added)
        }
    }

    // ── Ways out take one step, and say what they do ─────────────────────

    @Test
    // csd-case: CSD-005 result=removed
    fun removingIsOneStepSaidBeforehandAndTheLineOffersTheWayBack() {
        val node = Node()
        val (vm, _) = model(node)
        people(vm) {
            press(PeopleTags.receipt(ANN))
            assertEquals(
                "They are taken off your contacts on all your devices. Their devices are told that you ended it. " +
                    "Chats and groups you share stay, and you can both still write there.",
                drawn[PeopleTags.REMOVE_MEANS],
            )
            press(PeopleTags.receiptActRemove(ANN))
            assertEquals(listOf(ANN), node.removed, "one press, one removal, and no question before it")
            assertTrue(drawn.keys.none { it.startsWith("sheet_") }, "${drawn.keys}")
            assertEquals("Removed Ann from your contacts on all your devices.", outcomeLine(vm), "by name, though the list names her no more")
            press(PeopleTags.RESULT_ADD_AGAIN)
            assertNull(outcomeLine(vm))
            press(PeopleTags.ADD_SUBMIT)
            assertTrue("AnnAnnAnnAnn" in facts("contacts_add")[0], "her own ID is in the field: ${facts("contacts_add")}")
            press("btn_contacts_add_confirm")
            assertEquals(listOf(ANN), node.added)
        }
    }

    @Test
    fun whatRemoveDoesIsSaidByWhatThisDeviceDoes() {
        for ((edition, ends, said) in listOf(
            Triple(NodeEdition.EDITION_2, false, "They are taken off this device's list of contacts. Nothing is signed and nothing is sent to them."),
            Triple(NodeEdition.UNKNOWN, false, "They are taken off this device's list of contacts. Nothing is signed and nothing is sent to them."),
            Triple(NodeEdition.EDITION_1, false, "Your consent to share with them. Your messages and shared records stop replicating to them."),
        )) {
            val (vm, _) = model(Node(), ends = ends, edition = edition)
            people(vm) {
                press(PeopleTags.receipt(ANN))
                assertEquals(said, drawn[PeopleTags.REMOVE_MEANS], "$edition")
            }
        }
    }

    private fun fromBen() = InboxInvite(proposalId = "prop-ben", groupId = "room-ben", isPairRoom = true, claimedChatWith = BEN)

    @Test
    // csd-case: CSD-005 decline=done
    // csd-case: CSD-005 invites=ok
    fun decliningIsOneStepAndTheRowSaysBeforehandThatTheyAreTold() {
        val node = Node().apply { inbox = listOf(fromBen()) }
        val (vm, _) = model(node)
        people(vm) {
            assertEquals("If you decline, they will be told.", drawn[PeopleTags.chatDeclineTold(BEN)])
            assertNull(drawn[PeopleTags.chatDeclineTold(ANN)])
            press(PeopleTags.chatDecline(BEN))
            assertEquals(listOf("prop-ben"), node.declined)
            assertTrue(drawn.keys.none { it.startsWith("sheet_") }, "${drawn.keys}")
            gone(PeopleTags.chatDecline(BEN))
        }
    }

    @Test
    // csd-case: CSD-005 decline=refused
    fun aRefusedDeclineIsSaidAndTheInvitationStillWaits() {
        val node = Node().apply { inbox = listOf(fromBen()); declineError = NodeRefusal("auth.owner_gate.not_owner", "contacts and chat are owner (SYSTEM_ADMIN) surfaces", 403) }
        val (vm, _) = model(node)
        people(vm) {
            press(PeopleTags.chatDecline(BEN))
            assertEquals("You are signed in, but not as this device's owner. This act needs the owner account (full access).", outcomeLine(vm))
            assertTrue(PeopleTags.chatDecline(BEN) in drawn)
        }
    }

    @Test
    // csd-case: CSD-005 accept=refused
    fun aRowTheYesWasSaidOnOffersNeitherAnswerWhileTheDeviceStillListsIt() {
        val node = Node().apply { inbox = listOf(fromBen()) }
        val (vm, opens) = model(node)
        val opened = mutableListOf<String?>()
        people(vm, onOpenChat = { _, _, accept -> opened += accept }) {
            press(PeopleTags.chatAccept(BEN))
            assertEquals(3, facts("contacts_chat_accept").count { it.isNotEmpty() })
            press("btn_contacts_chat_accept_confirm")
            assertEquals(listOf<String?>("prop-ben"), opened)
            // The chat that opened says the yes; the inbox goes on listing the invitation for a while.
            val yes = CompletableDeferred<Unit>()
            val chat = CoroutineScope(Dispatchers.Unconfined)
            chat.launch { opens.sayYes(NODE, BEN, "room-ben", "prop-ben") { yes.await() } }
            look()
            gone(PeopleTags.chatAccept(BEN))
            gone(PeopleTags.chatDecline(BEN))
            yes.completeExceptionally(NodeRefusal("membership.expired", null, 410))
            look()
            chat.cancel()
            assertTrue(PeopleTags.chatAccept(BEN) in drawn, "the yes was refused, and the invitation still waits: ${drawn.keys}")
        }
    }

    // ── The list is the answer to the last ask ───────────────────────────

    @Test
    // csd-case: CSD-006 row=failed
    fun noRowStandsWhileTheListIsAskedAgainNorUnderAReadThatFailed() {
        val node = Node()
        val (vm, _) = model(node)
        people(vm) {
            assertTrue(PeopleTags.row(ANN) in drawn)
            node.listGate = CompletableDeferred()
            press(PeopleTags.REFRESH)
            assertEquals("loading", drawn[PeopleTags.LIST_STATE])
            assertFalse(PeopleTags.row(ANN) in drawn, "an old row is no answer to the new ask")
            node.listError = IllegalStateException("reset")
            node.listGate!!.complete(Unit)
            look()
            assertEquals("error", drawn[PeopleTags.LIST_STATE])
            assertFalse(PeopleTags.row(ANN) in drawn, "nor does it stand under a read that failed")
            assertFalse(PeopleTags.receipt(ANN) in drawn, "and no receipt opens over a list that was not read")
            node.listError = null
            press(PeopleTags.LIST_RETRY)
            assertEquals("populated", drawn[PeopleTags.LIST_STATE])
            assertTrue(PeopleTags.row(ANN) in drawn)
        }
    }

    @Test
    fun theListsOwnReadKeepsItsRowsAlsoWhereItFails() {
        val node = Node()
        val (vm, _) = model(node)
        people(vm) {
            node.listGate = CompletableDeferred()
            node.listError = IllegalStateException("reset")
            vm.poll()
            look()
            assertTrue("populated" == drawn[PeopleTags.LIST_STATE] && PeopleTags.row(ANN) in drawn, "nobody pressed anything: ${drawn.keys}")
            node.listGate!!.complete(Unit)
            look()
            assertTrue("populated" == drawn[PeopleTags.LIST_STATE] && PeopleTags.row(ANN) in drawn)
        }
    }

    @Test
    // csd-case: CSD-005 contacts.refused=true
    fun aListOnlyTheOwnerMayReadSaysSoWithoutRolesOrTokens() {
        val node = Node().apply { listError = NodeRefusal("auth.owner_gate.not_owner", "contacts and chat are owner (SYSTEM_ADMIN) surfaces", 403) }
        val (vm, _) = model(node)
        people(vm) {
            assertEquals("refused", drawn[PeopleTags.LIST_STATE])
            assertEquals("You are signed in, but not as this device's owner. This act needs the owner account (full access).", drawn[PeopleTags.LIST_REFUSED])
            assertTrue(drawn.values.none { "SYSTEM_ADMIN" in it.orEmpty() }, "$drawn")
        }
    }

    // ── A Cancel that did not go through ─────────────────────────────────

    @Test
    // csd-case: CSD-005 accept=done
    // csd-case: CSD-005 accept=failed
    fun sayingYesLeavesForTheirChatOnceAndWhatTheDeviceAnswersIsNotSaidHere() {
        for (answer in listOf<Exception?>(null, IllegalStateException("timeout"))) {
            val node = Node().apply { inbox = listOf(fromBen()) }
            val (vm, opens) = model(node)
            val opened = mutableListOf<String?>()
            people(vm, onOpenChat = { _, _, accept -> opened += accept }) {
                press(PeopleTags.chatAccept(BEN))
                press("btn_contacts_chat_accept_confirm")
                val chat = CoroutineScope(Dispatchers.Unconfined)
                chat.launch { opens.sayYes(NODE, BEN, "room-ben", "prop-ben") { answer?.let { throw it } } }
                look()
                chat.cancel()
                assertEquals(listOf<String?>("prop-ben"), opened, "$answer: one yes, one chat")
                assertNull(outcomeLine(vm), "$answer: it is the chat's to say")
                assertEquals(answer != null, PeopleTags.chatAccept(BEN) in drawn, "$answer: a yes that was taken is not asked for again, one nobody answered is")
            }
        }
    }

    /** A press came to a line on the row, or to the accept sheet. Coming back to People used to draw the line again, and to open the sheet by itself. */
    @Test
    fun peopleOpensOnTheWholeListWithNoLineOfTheLastVisit() {
        val node = Node()
        val vm = model(node).first
        people(vm) {
            type(PeopleTags.SEARCH, "Ann")
            assertFalse(PeopleTags.row(BEN) in drawn, "the search holds on its own visit: ${drawn.keys.sorted()}")
            press(PeopleTags.receipt(ANN))
            press(PeopleTags.receiptActRemove(ANN))
            assertTrue(outcomeLine(vm) != null, "${drawn.keys.sorted()}")
        }
        people(vm) {
            assertEquals("", drawn[PeopleTags.SEARCH].orEmpty())
            assertTrue(PeopleTags.row(BEN) in drawn, "${drawn.keys.sorted()}")
            assertFalse(PeopleTags.RESULT_REMOVE in drawn, "what was removed was said when it was pressed")
        }
    }

    @Test
    fun comingBackToPeopleSaysNoLineOfTheLastVisitAndOpensNoSheetOfIt() {
        val node = Node().apply { inbox = listOf(fromBen()) }
        val vm = model(node).first
        val chats = ChatsViewModel(object : ChatsApi {
            override suspend fun rooms() = emptyList<CommunityRoom>()
            override suspend fun notes() = NoteListing()
            override suspend fun agentHistory() = Unit
            override suspend fun contacts() = emptyList<Contact>()
            override suspend fun startChat(keyId: String) = throw UnsupportedOperationException()
            override suspend fun find(keyId: String) = FoundChat(if (keyId == BEN) ChatWithPerson.INVITED_BY_THEM else ChatWithPerson.NOT_KNOWN)
        }) { false }.also { made += it }
        fun pressed(keyId: String) = chats.pick(node.rows.first { it.keyId == keyId }) { _, _ -> error("there is no chat to open") }
        people(vm, chats = chats) {
            pressed(ANN); look()
            assertTrue(PeopleTags.look(ANN) in drawn, "${drawn.keys.sorted()}")
        }
        people(vm, chats = chats) {
            assertTrue(PeopleTags.look(ANN) !in drawn, "that was said on the last visit")
            pressed(BEN); look()
            assertTrue("sheet_${PeopleTags.ACCEPT_CONFIRM_PREFIX}" in drawn, "${drawn.keys.sorted()}")
            press("btn_${PeopleTags.ACCEPT_CONFIRM_PREFIX}_cancel")
            assertTrue("sheet_${PeopleTags.ACCEPT_CONFIRM_PREFIX}" !in drawn)
        }
        people(vm, chats = chats) {
            assertTrue(PeopleTags.chatAccept(BEN) in drawn, "his invitation still waits: ${drawn.keys.sorted()}")
            assertTrue("sheet_${PeopleTags.ACCEPT_CONFIRM_PREFIX}" !in drawn, "nobody pressed anything on this visit")
        }
    }

    @Test
    // csd-case: CSD-005 cancel_request=refused
    // csd-case: CSD-005 cancel_request=failed
    fun aCancelThatWasRefusedOrNeverAnsweredIsSaidOnTheRow() {
        val node = Node().apply { kept = listOf(ConnectRequest("req-ann", ANN, "out", "sending")) }
        val (vm, _) = model(node)
        val said = PeopleTags.requestNotDone(ANN)
        people(vm) {
            node.keptError = NodeRefusal("connect.owner_only", "the node's own English", 403)
            press(PeopleTags.requestCancel(ANN))
            assertEquals("That change was not made. Only you can see and change your connection requests.", drawn[said])
            node.keptError = IllegalStateException("timeout")
            press(PeopleTags.requestCancel(ANN))
            assertEquals("No answer: it isn't known whether this was done. The list was read again.", drawn[said])
            node.keptError = null
            node.kept = emptyList()
            press(PeopleTags.requestCancel(ANN))
            assertNull(drawn[said], "it is gone from the list: nothing is left to say")
            assertEquals(List(3) { "cancel req-ann" }, node.keptActs)
        }
        node.kept = listOf(ConnectRequest("req-ann", ANN, "out", "sending"))
        node.keptError = NodeRefusal("connect.owner_only", null, 403)
        people(vm) {
            press(PeopleTags.requestCancel(ANN))
            assertTrue(said in drawn)
        }
        people(vm) { assertNull(drawn[said], "what a press of the last visit met with is not said again") }
    }

    @Test
    fun whyARequestDidNotGoIsSaidInWordsAndNeverAsAReasonsId() {
        val node = Node()
        val (vm, _) = model(node)
        for ((reason, why) in listOf(
            "store.a_new_word" to "",
            "auth.owner_gate.not_owner" to " You are signed in, but not as this device's owner. This act needs the owner account (full access).",
        )) {
            node.kept = listOf(ConnectRequest("req-ann", ANN, "out", "stopped", reasonId = reason))
            people(vm) { assertEquals("Your request hasn't been sent yet.$why", drawn[PeopleTags.request(ANN)], reason) }
        }
    }

    // ── The requests above the list (CSD-109) ────────────────────────────

    private class Asks : ContactRequestsApi {
        var listed = listOf<ContactRequest>()
        var putAway = listOf<ContactRequest>()
        var unproven = listOf<InboxInvite>()
        var gate: CompletableDeferred<Unit>? = null
        var reads = 0
        val answers = mutableListOf<String>()
        override suspend fun list(nodeUrl: String): ContactRequestList { reads++; gate?.await(); return ContactRequestList(listed, listed.size, putAway) }
        override suspend fun accept(nodeUrl: String, request: ContactRequest): AddContactResponse {
            answers += "accept ${request.grantAttestationId}"
            return AddContactResponse(keyId = request.requesterKeyId, freshlyEmitted = true)
        }
        override suspend fun ignore(nodeUrl: String, grantAttestationId: String): ContactRequestIgnoreAnswer {
            answers += "ignore $grantAttestationId"
            return ContactRequestIgnoreAnswer("ignored", grantAttestationId)
        }
        override suspend fun unignore(nodeUrl: String, grantAttestationId: String) = throw NodeRefusal(null, null, 0)
        override suspend fun unproven(nodeUrl: String): List<InboxInvite> = unproven
        override suspend fun answerUnproven(nodeUrl: String, proposalId: String, accept: Boolean) { answers += (if (accept) "yes " else "no ") + proposalId }
    }

    private fun requestsOf(api: Asks) = ContactRequestsViewModel(api, { NODE }, wait = { awaitCancellation() }).also { made += it }

    private fun asks(id: String, ignorable: Boolean) = ContactRequest(
        grantAttestationId = id, requesterKeyId = "k-$id", requesterLabel = "Cleo", requestedAt = "2026-12-20T10:00:00Z",
        ignore = if (ignorable) RequestRoute("POST", "/v1/contacts/requests/$id/ignore") else null,
    )

    @Test
    fun ignoreIsOfferedOnlyWhereTheDeviceHasSomewhereToKeepIt() {
        val api = Asks().apply { listed = listOf(asks("g1", ignorable = true), asks("g2", ignorable = false)) }
        val (vm, _) = model(Node())
        people(vm, requestsOf(api)) {
            assertTrue(ContactRequestTags.ignore("g1") in drawn && ContactRequestTags.accept("g1") in drawn, "${drawn.keys}")
            assertTrue(ContactRequestTags.accept("g2") in drawn)
            assertFalse(ContactRequestTags.ignore("g2") in drawn, "its entry offers none, so a press could only be refused")
        }
    }

    @Test
    // csd-case: CSD-109 decline_unproven=done
    fun anInvitationNobodyProvedIsDeclinedInOneStepAndItsOutcomeIsClosed() {
        val stranger = InboxInvite(proposalId = "p", isPairRoom = true, inviterProven = null, claimsToBe = "nobody-known")
        val api = Asks().apply { unproven = listOf(stranger) }
        val (vm, _) = model(Node())
        people(vm, requestsOf(api)) {
            assertEquals("If you decline, they will be told.", drawn[ContactRequestTags.unprovenDeclineTold("p")])
            press(ContactRequestTags.unprovenDecline("p"))
            assertEquals(listOf("no p"), api.answers)
            assertTrue(drawn.keys.none { it.startsWith("sheet_") }, "${drawn.keys}")
            // The inbox goes on listing it for a while: the row that was answered offers nothing again.
            assertFalse(ContactRequestTags.unprovenDecline("p") in drawn)
            assertTrue(ContactRequestTags.NOTICE in drawn)
            press(ContactRequestTags.RESULT_CLOSE)
            assertFalse(ContactRequestTags.NOTICE in drawn || ContactRequestTags.RESULT_CLOSE in drawn, "${drawn.keys}")
        }
    }

    @Test
    fun anotherVisitDrawsNothingOfTheLastOne() {
        val api = Asks().apply { listed = listOf(asks("g1", ignorable = true), asks("g2", ignorable = true)) }
        val (vm, _) = model(Node())
        val requests = requestsOf(api)
        people(vm, requests) {
            press(ContactRequestTags.ignore("g1"))
            assertTrue(ContactRequestTags.NOTICE in drawn)
            press(ContactRequestTags.accept("g2"))
            assertTrue("sheet_contact_request_accept" in drawn)
        }
        api.gate = CompletableDeferred()
        val before = api.reads
        people(vm, requests) {
            assertTrue(api.reads > before, "People is open again, so its requests are asked again")
            assertFalse(ContactRequestTags.NOTICE in drawn, "the last visit's outcome")
            assertFalse("sheet_contact_request_accept" in drawn, "the last visit's question")
            assertFalse(ContactRequestTags.accept("g2") in drawn, "the last visit's rows, before the device has answered")
            api.gate!!.complete(Unit)
            look()
            assertTrue(ContactRequestTags.accept("g2") in drawn)
        }
        assertEquals(listOf("ignore g1"), api.answers)
    }

    @Test
    fun theIgnoredRequestsStayUnfoldedWhenThePageIsScrolledPastThem() {
        val node = Node().apply { rows = (1..90).map { Contact(keyId = "k$it", servedName = "Name $it", identity = "k$it", kind = "user") } }
        val api = Asks().apply { putAway = listOf(asks("g1", ignorable = true).copy(ignoreId = "i1")) }
        val (vm, _) = model(node)
        people(vm, requestsOf(api)) {
            press(ContactRequestTags.IGNORED_TOGGLE)
            assertTrue(ContactRequestTags.IGNORED_LIST in drawn, "${drawn.keys}")
            scroll("down")
            assertFalse(ContactRequestTags.IGNORED_LIST in drawn, "the end of the list is on screen: ${drawn.keys}")
            scroll("up")
            assertTrue(ContactRequestTags.IGNORED_LIST in drawn, "nobody folded it: ${drawn.keys}")
        }
    }

    @Test
    fun theQuestionBeforeAYesGoesWithItsRequest() {
        val api = Asks().apply { listed = listOf(asks("g1", ignorable = true)) }
        val (vm, _) = model(Node())
        val requests = requestsOf(api)
        people(vm, requests) {
            press(ContactRequestTags.accept("g1"))
            assertTrue("sheet_contact_request_accept" in drawn)
            api.listed = emptyList()
            requests.load()
            look()
            assertFalse("sheet_contact_request_accept" in drawn, "they took it back, or it was answered elsewhere")
        }
        assertTrue(api.answers.isEmpty())
    }
}
