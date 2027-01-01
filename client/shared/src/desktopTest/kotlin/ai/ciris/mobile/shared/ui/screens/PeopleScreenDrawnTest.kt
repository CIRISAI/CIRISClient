package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ChatWithPerson
import ai.ciris.mobile.shared.api.ConnectRequestsApi
import ai.ciris.mobile.shared.api.ConsentWithdrawApi
import ai.ciris.mobile.shared.api.ContactRequestsApi
import ai.ciris.mobile.shared.api.ContactsApi
import ai.ciris.mobile.shared.api.FoundChat
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.localization.LocalizationResourceLoader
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
import ai.ciris.mobile.shared.platform.RestingElements
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.testing.TestAutomationState
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.ImageComposeScene
import ai.ciris.mobile.shared.ui.primitives.ReceiptTags
import ai.ciris.mobile.shared.viewmodels.AddContactOutcome
import ai.ciris.mobile.shared.viewmodels.ChatsApi
import ai.ciris.mobile.shared.viewmodels.ChatsViewModel
import ai.ciris.mobile.shared.viewmodels.ContactOpens
import ai.ciris.mobile.shared.ui.nav.LocalInsideShell
import ai.ciris.mobile.shared.ui.nav.LocalIsCompactWindow
import ai.ciris.mobile.shared.ui.shell.Hands
import ai.ciris.mobile.shared.ui.shell.LocalHands
import ai.ciris.mobile.shared.viewmodels.ContactRequestsViewModel
import ai.ciris.mobile.shared.viewmodels.ContactsViewModel
import ai.ciris.mobile.shared.viewmodels.PeopleOutcome
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.Density
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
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
    /** How large each tag stands on the page. */
    private val sizes = mutableMapOf<String, Pair<Int, Int>>()
    private val made = mutableListOf<ViewModel>()

    private class Node : ContactsApi, ConsentWithdrawApi, ConnectRequestsApi {
        var rows = listOf(Contact(keyId = ANN, servedName = "Ann", identity = ANN, kind = "user"), Contact(keyId = BEN, servedName = "Ben", identity = BEN, kind = "user"))
        var listGate: CompletableDeferred<Unit>? = null
        var listError: Exception? = null
        var groupsError: Exception? = null
        var inbox = emptyList<InboxInvite>()
        var kept = emptyList<ConnectRequest>()
        var keptError: Exception? = null
        var addAnswer: (String) -> AddContactResponse = { AddContactResponse(keyId = "person-1", freshlyEmitted = true) }
        var declineError: Exception? = null
        var removeError: Exception? = null
        val added = mutableListOf<String>()
        val renamed = mutableListOf<String>()
        val removed = mutableListOf<String>()
        val declined = mutableListOf<String>()
        val keptActs = mutableListOf<String>()

        override suspend fun listContacts(nodeUrl: String): ContactListResponse {
            listGate?.await()
            listError?.let { throw it }
            return ContactListResponse(contacts = rows, total = rows.size)
        }
        var groups = emptyList<CommunityRoom>()
        override suspend fun listRooms(nodeUrl: String): List<CommunityRoom> { groupsError?.let { throw it }; return groups }
        override suspend fun listPeers() = FederationPeerListResponse()
        override suspend fun addContact(nodeUrl: String, keyId: String): AddContactResponse { added += keyId; return addAnswer(keyId) }
        override suspend fun contactCode(nodeUrl: String, nodes: String?) = throw NodeRefusal(null, null, 0)
        override suspend fun announceThisDevice(nodeUrl: String) = throw NodeRefusal(null, null, 0)
        override suspend fun pairRoomInvites(nodeUrl: String) = InviteInbox(invites = inbox)
        override suspend fun declinePairRoomInvite(nodeUrl: String, proposalId: String): InviteAnswer {
            declined += proposalId
            declineError?.let { throw it }
            inbox = inbox.filterNot { it.proposalId == proposalId }
            return InviteAnswer(state = "declined")
        }
        override suspend fun setContactName(nodeUrl: String, keyId: String, name: String?) { renamed += "$keyId $name" }
        override suspend fun removeContact(nodeUrl: String, keyId: String): RemoveContactResponse {
            removed += keyId
            removeError?.let { throw it }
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
            onRegister = { tag, _, _, w, h, text -> drawn[tag] = text; sizes[tag] = w to h },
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

    private inner class Page(val frame: () -> Unit) {
        fun look() = repeat(10) { frame() }
        fun press(tag: String) {
            assertTrue(TestAutomation.triggerClick(tag), "$tag is not there to press: ${drawn.keys}")
            look()
        }
        fun type(tag: String, text: String) {
            TestAutomation.requestTextInput(tag, text, clearFirst = true)
            look()
        }
        fun gone(tag: String) = assertFalse(TestAutomation.triggerClick(tag), "$tag still takes a press")
        /** Draws until [tag] takes a press: some buttons take none for a moment after they have come or moved. */
        fun stands(tag: String) {
            val end = System.nanoTime() + 20_000_000_000L
            while (RestingElements.isResting(tag)) {
                assertTrue(System.nanoTime() < end, "$tag never takes a press")
                Thread.sleep(20)
                look()
            }
        }
        /** Presses [tag] once it [stands], and draws until [came]. */
        fun pressOnceItStands(tag: String, came: () -> Boolean = { true }) {
            stands(tag)
            val end = System.nanoTime() + 20_000_000_000L
            assertTrue(TestAutomation.triggerClick(tag), "$tag is not there to press: ${drawn.keys}")
            do { frame(); assertTrue(System.nanoTime() < end, "$tag came to nothing: ${drawn.keys}") } while (!came())
        }
        /** Presses [tag] and, as soon as what came of it is drawn, [others]: the second of two quick presses. None of them takes it. */
        fun pressTwice(tag: String, vararg others: String, came: () -> Boolean = { tag !in drawn }) {
            pressOnceItStands(tag, came)
            frame()
            others.forEach(::gone)
            look()
        }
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

    /** Where each tag stands, top and bottom, on a page as high as a phone. */
    private val placed = mutableMapOf<String, Pair<Int, Int>>()

    /** People on a phone of [width] by [height], text at [size]; each part's place is in [placed]. */
    private fun onAPhone(vm: ContactsViewModel, requests: ContactRequestsViewModel, width: Int, height: Int, size: Float, seen: () -> Unit = {}, hands: Hands = Hands(), steps: Page.(ImageComposeScene) -> Unit) {
        placed.clear(); drawn.clear()
        TestAutomation.configure(
            onRegister = { tag, _, y, w, h, text -> drawn[tag] = text; sizes[tag] = w to h; placed[tag] = y to y + h },
            onUnregister = { drawn.remove(it); placed.remove(it) }, onSetScreen = {}, onClear = { drawn.clear() }, isEnabled = { true },
        )
        ImageComposeScene(width, height, Density(1f, size)) {
            FirstRunKit.Themed {
                CompositionLocalProvider(LocalIsCompactWindow provides true, LocalInsideShell provides true, LocalHands provides hands) {
                    ContactsScreen(vm, onBack = {}, onOpenChat = { _, _, _ -> }, requests = requests, destination = PeopleDestination(camera = QrCameraAccess.Granted, onOpenGroup = {}, onRequestsSeen = seen))
                }
            }
        }.use { scene ->
            var at = 0L
            val page = Page { scene.render(at).close(); at += 100_000_000L }
            page.look(); page.steps(scene)
        }
    }

    /** "be at the top of the contact screen, not the bottom, right now without scrolling there is no way to see an incoming connection request" (Eric, 2026-12-26). */
    @Test
    fun whoWantsToConnectIsSeenWithoutScrollingOnTheSmallestPhone() {
        // What the shell leaves of an iPhone SE's 568: its top bar and its bottom bar go off.
        // The device sends no name today; with one the sentence is longer.
        for (size in listOf(1f, 2f)) for (label in listOf(null, "Cleo")) {
            val api = Asks().apply { listed = listOf(asks("g1", ignorable = true), asks("g2", ignorable = true)).map { it.copy(requesterLabel = label) } }
            val node = Node().apply { groups = (1..6).map { CommunityRoom(communityId = "r$it", name = "Group $it") } }
            val (vm, _) = model(node)
            var seen = 0
            onAPhone(vm, requestsOf(api), 320, 568 - 48 - 60, size, seen = { seen++ }) { scene ->
                val row = placed.getValue(ContactRequestTags.row("g1"))
                for (tag in listOf(ContactRequestTags.accept("g1"), ContactRequestTags.ignore("g1"))) assertTrue(placed.getValue(tag).second <= 568 - 48 - 60, "text at $size: $tag at ${placed[tag]}, its row $row")
                placed[PeopleTags.GROUPS_STATE]?.let { assertTrue(it.first >= row.second, "Groups stand under it") }
                assertTrue(seen > 0, "it stands before the person's eyes")
                System.getenv("CIRIS_CHAT_PREVIEW")?.let { dir -> FirstRunKit.writePng(scene.render(9_000_000_000L), java.io.File(dir, "people-request-$size-$label.png")) }
            }
        }
    }

    @Test
    fun withNobodyAskingThereIsNoPartForThemAndNoGap() {
        val (vm, _) = model(Node()); val api = Asks()
        val requests = requestsOf(api)
        onAPhone(vm, requests, 360, 700, 1f) {
            assertFalse(ContactRequestTags.LIST in drawn)
            val alone = placed.getValue(PeopleTags.GROUPS_STATE).first
            api.listed = listOf(asks("g1", ignorable = true)); requests.load(); look()
            Thread.sleep(1100); look(); look()
            assertTrue(placed.getValue(ContactRequestTags.row("g1")).first <= alone + 40, "it takes the first place: ${placed[ContactRequestTags.row("g1")]} and $alone")
        }
    }

    /** One that comes while the page is open moves nothing under a hand, and is gone up to when the hand is off. */
    @Test
    fun aRequestThatComesMovesNothingUnderAHand() {
        val (vm, _) = model(Node()); val api = Asks()
        val requests = requestsOf(api)
        val hands = Hands()
        placed.clear()
        underHands(hands, vm, requests) { page, _ ->
            page.look()
            val before = placed.getValue(PeopleTags.GROUPS_STATE)
            hands.saw(pressed = true)
            api.listed = listOf(asks("g1", ignorable = true)); requests.load(); page.look()
            Thread.sleep(1200); page.look()
            assertEquals(before, placed.getValue(PeopleTags.GROUPS_STATE), "the page moved under a hand")
            hands.saw(pressed = false); page.look()
            assertEquals(before, placed.getValue(PeopleTags.GROUPS_STATE), "the hand has only just gone")
            val end = System.nanoTime() + 10_000_000_000L
            while ((placed[ContactRequestTags.accept("g1")]?.first ?: 0) < before.first) { assertTrue(System.nanoTime() < end, "it is not in sight: $placed"); Thread.sleep(50); page.look() }
        }
    }

    /** Seen on a real node: gone to another page and back, the request stood above what was in sight. It is on the page as it opens, each time. */
    @Test
    fun eachTimePeopleOpensWhoeverAsksIsInSight() {
        for (height in listOf(460, 700)) {
            val api = Asks().apply { listed = listOf(asks("g1", ignorable = true)); putAway = listOf(asks("g0", ignorable = true)) }
            val (vm, _) = model(Node().apply { rows = emptyList() })
            val requests = requestsOf(api)
            repeat(3) { visit ->
                // The device answers once the page stands: what comes then is put before what is there.
                val answer = CompletableDeferred<Unit>().also { api.gate = it }
                // The press that opened the page is a hand on it, too.
                onAPhone(vm, requests, 360, height, 1f, hands = Hands().apply { saw(pressed = false) }) {
                    look(); answer.complete(Unit)
                    val end = System.nanoTime() + 2_500_000_000L
                    while (System.nanoTime() < end) { Thread.sleep(50); frame() }
                    val list = placed.getValue(PeopleTags.LIST_STATE); val accept = placed[ContactRequestTags.accept("g1")]
                    assertTrue(accept != null && accept.first >= list.first && accept.second <= height, "visit $visit, $height: Accept at $accept, the list $list, Groups ${placed[PeopleTags.GROUPS_STATE]}")
                }
            }
        }
    }

    /** Somebody asked before the page opened, and nobody is a contact yet. Whatever the device's first answer was, they come into sight with nothing pressed. */
    @Test
    fun whoAskedBeforeThePageOpenedComesIntoSightWhateverTheFirstAnswer() {
        val one = listOf(asks("g1", ignorable = true))
        for (first in listOf("late", "without them", "without the invitations")) {
            val api = Asks(); val again = CompletableDeferred<Unit>(); val answer = CompletableDeferred<Unit>()
            when (first) {
                "late" -> { api.listed = one; api.gate = answer }
                "without the invitations" -> { api.listed = one; api.invitationsGate = CompletableDeferred() }
            }
            val asked = mutableListOf<Long>()
            val requests = requestsOf(api) { asked += it; if (asked.size == 1) again.await() else awaitCancellation() }
            val (vm, _) = model(Node().apply { rows = emptyList() })
            onAPhone(vm, requests, 360, 700, 1f, hands = Hands().apply { saw(pressed = false) }) {
                look()
                assertEquals("empty", drawn[PeopleTags.LIST_STATE]?.lowercase(), "nobody is a contact yet")
                when (first) {
                    "late" -> { assertFalse(ContactRequestTags.accept("g1") in placed); answer.complete(Unit) }
                    "without them" -> { assertFalse(ContactRequestTags.accept("g1") in placed); assertEquals(listOf(15_000L), asked); api.listed = one; again.complete(Unit) }
                }
                val end = System.nanoTime() + 2_500_000_000L
                while (System.nanoTime() < end) { Thread.sleep(50); frame() }
                val list = placed.getValue(PeopleTags.LIST_STATE); val accept = placed[ContactRequestTags.accept("g1")]
                assertTrue(accept != null && accept.first >= list.first && accept.second <= 700, "$first: Accept at $accept, the list $list")
            }
        }
    }

    private fun underHands(hands: Hands, vm: ContactsViewModel, requests: ContactRequestsViewModel, steps: (Page, ImageComposeScene) -> Unit) {
        TestAutomation.configure(
            onRegister = { tag, _, y, w, h, text -> drawn[tag] = text; sizes[tag] = w to h; placed[tag] = y to y + h },
            onUnregister = { drawn.remove(it); placed.remove(it) }, onSetScreen = {}, onClear = { drawn.clear() }, isEnabled = { true },
        )
        ImageComposeScene(360, 700, Density(1f)) {
            FirstRunKit.Themed {
                CompositionLocalProvider(LocalHands provides hands) {
                    ContactsScreen(vm, onBack = {}, onOpenChat = { _, _, _ -> }, requests = requests, destination = PeopleDestination(camera = QrCameraAccess.Granted, onOpenGroup = {}))
                }
            }
        }.use { scene -> var at = 0L; steps(Page { scene.render(at).close(); at += 100_000_000L }, scene) }
    }

    /** People in English unless [words] are others, as the shell's second place, kept up while [steps] press on it. */
    private fun people(
        vm: ContactsViewModel,
        requests: ContactRequestsViewModel? = null,
        onOpenChat: (Contact, String, String?) -> Unit = { _, _, _ -> },
        chats: ChatsViewModel? = null,
        words: LocalizationManager = FirstRunKit.english,
        width: Int = 900,
        density: Density = Density(1.5f),
        steps: Page.() -> Unit,
    ) {
        drawn.clear()
        sizes.clear()
        ImageComposeScene(width, 4200, density) {
            FirstRunKit.Themed {
                CompositionLocalProvider(LocalLocalization provides words) {
                    ContactsScreen(vm, onBack = {}, onOpenChat = onOpenChat, requests = requests, chats = chats, destination = PeopleDestination(camera = QrCameraAccess.Granted, onOpenGroup = {}))
                }
            }
        }.use { scene ->
            var at = 0L
            val page = Page { scene.render(at).close(); at += 100_000_000L }
            page.look()
            page.steps()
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

    /** The list from before the removal still held her, so the app said "Already in your contacts." and sent nothing. */
    @Test
    fun whoeverWasRemovedIsAddedAgainWhateverTheReadAfterItCameTo() {
        for (after in listOf("the read fails", "the read is still out", "neither the removal nor the read is answered")) {
            val node = Node()
            val (vm, _) = model(node)
            people(vm) {
                press(PeopleTags.receipt(ANN))
                if (after == "the read is still out") node.listGate = CompletableDeferred() else node.listError = IllegalStateException("reset")
                val known = !after.startsWith("neither")
                if (!known) node.removeError = IllegalStateException("timeout")
                press(PeopleTags.receiptActRemove(ANN))
                if (after == "the read is still out") assertFalse(PeopleTags.row(ANN) in drawn, "she goes with the answer to the removal")
                if (known) press(PeopleTags.RESULT_ADD_AGAIN) else { press(PeopleTags.ADD_OPEN); type(PeopleTags.ADD_KEY, ANN) }
                press(PeopleTags.ADD_SUBMIT)
                press("btn_contacts_add_confirm")
                assertEquals(listOf(ANN), node.added, after)
                assertEquals(AddContactOutcome.ADDED, (vm.outcome.value as? PeopleOutcome.Added)?.how, "$after: ${outcomeLine(vm)}")
                node.listGate?.complete(Unit)
            }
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

    /** One sheet said "kept on this device only. Nothing was signed." above "taken off your contacts on all your devices". */
    @Test
    fun aReceiptDoesNotSayNothingWasSignedWhereARemovalReachesEveryDevice() {
        for ((ends, said) in listOf(true to null, false to "A contact kept on this device only. Nothing was signed.")) {
            val (vm, _) = model(Node(), ends = ends)
            people(vm) {
                press(PeopleTags.receipt(ANN))
                assertEquals(ends, "on all your devices" in drawn[PeopleTags.REMOVE_MEANS].orEmpty())
                assertEquals(said, drawn["receipt_dimension"])
            }
        }
    }

    // ── What a row says of a person (CSD-005 section 2) ──────────────────────

    /** Beside "Open chat" there is no "Chat open", nobody has a question mark for a face, and their key's state is in the details. */
    @Test
    fun aRowShowsWhoItIsAndWhatIsNewAndTheKeysStateIsInTheDetails() {
        val node = Node().apply {
            rows = listOf(rows[0].copy(chatStarted = true), rows[1].copy(chatStarted = false, trust = ai.ciris.mobile.shared.models.federation.PeerTrustState.TRUSTED))
        }
        val (vm, _) = model(node)
        people(vm) {
            press("btn_receipt_$ANN")
            assertEquals("Ann", drawn[ReceiptTags.TITLE])
            assertFalse(PeopleTags.KEY_STATE in drawn)
            assertEquals("Not provided: attesting_key_id, cohort_scope, dimension, consent:scope, trust", drawn[ReceiptTags.NOT_PROVIDED])
            press("btn_receipt_close"); press("btn_receipt_$BEN")
            assertEquals("Key accepted", drawn[PeopleTags.KEY_STATE])
        }
    }

    /** The circle's name took the whole of a phone's row, and "Open" beside it was as wide as nothing. */
    @Test
    fun aGroupsOpenIsWholeOnAPhone() {
        val node = Node().apply { groups = listOf(CommunityRoom(communityId = "g1", name = "Hill walkers", memberCount = 5, cohortScope = "community", isNotesRoom = false)) }
        people(model(node).first, width = 720, density = Density(2f)) {
            val (w, h) = sizes.getValue(PeopleTags.groupOpen("g1"))
            assertTrue(w >= 60 && h >= 30, "Open is $w x $h: $sizes")
            assertTrue(PeopleTags.groupScope("g1") in drawn)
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
            pressOnceItStands(PeopleTags.chatDecline(BEN))
            look()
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
            pressOnceItStands(PeopleTags.chatDecline(BEN))
            look()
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
            // The chat that opened says the yes; what was read before it, and until the device has taken it, names the invitation.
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

    /**
     * From server 0.6 on an invitation goes by its room's id. So when Ben, whose chat this person has left, invites them back,
     * his invitation has the id of the one they said yes to, and his row offered neither answer until the app was started again.
     */
    @Test
    fun whoeverInvitesThemBackIntoAChatTheyLeftIsAnsweredLikeAnyOther() {
        val node = Node().apply { inbox = listOf(fromBen()) }
        val (vm, opens) = model(node)
        val chat = CoroutineScope(Dispatchers.Unconfined)
        val opened = mutableListOf<String?>()
        var sent = 0
        val yes = CompletableDeferred<Unit>()
        /** The chat with Ben opens and says the yes; the device takes it, and its list names the invitation no more. */
        fun saysYes() = chat.launch { opens.sayYes(NODE, BEN, "room-ben", "prop-ben") { sent++; yes.await(); node.inbox = emptyList() } }
        people(vm, onOpenChat = { _, _, accept -> opened += accept; saysYes() }) {
            press(PeopleTags.chatAccept(BEN))
            press("btn_contacts_chat_accept_confirm")
            vm.poll(); look()
            gone(PeopleTags.chatAccept(BEN))
            gone(PeopleTags.chatDecline(BEN))
            yes.complete(Unit); look()
            gone(PeopleTags.chatAccept(BEN))
        }
        // They chat, this person leaves, and Ben asks again. People was not open in between.
        node.inbox = listOf(fromBen())
        people(vm, onOpenChat = { _, _, accept -> opened += accept; saysYes() }) {
            assertTrue(PeopleTags.chatDecline(BEN) in drawn, "his new invitation waits: ${drawn.keys.sorted()}")
            press(PeopleTags.chatAccept(BEN))
            press("btn_contacts_chat_accept_confirm")
            assertEquals(listOf<String?>("prop-ben", "prop-ben"), opened)
            assertEquals(2, sent, "and is said yes to for itself")
            gone(PeopleTags.chatAccept(BEN))
            // The same with the page on screen all the while.
            vm.poll(); look()
            node.inbox = listOf(fromBen())
            vm.poll(); look()
            assertTrue(PeopleTags.chatAccept(BEN) in drawn && PeopleTags.chatDecline(BEN) in drawn, "${drawn.keys.sorted()}")
            pressOnceItStands(PeopleTags.chatDecline(BEN))
            assertEquals(listOf("prop-ben"), node.declined)
        }
        chat.cancel()
    }

    // ── The list is the answer to the last ask ───────────────────────────

    /** The whole list went away for the read after a new name or a removal and came back at its beginning. */
    @Test
    fun aNewNameOrARemovalFarDownALongListLeavesThePersonWhereTheyAre() {
        val node = Node().apply { rows = (10..99).map { Contact(keyId = "k$it", servedName = "Name $it", identity = "k$it", kind = "user", nameServed = true) } }
        val (vm, _) = model(node)
        people(vm) {
            scroll("down")
            val stays = { what: String -> assertTrue(PeopleTags.row("k99") in drawn && PeopleTags.row("k10") !in drawn, "$what: ${drawn.keys.sorted()}") }
            stays("at the end of the list")
            for ((what, act) in listOf<Pair<String, () -> Unit>>(
                "a new name" to {
                    press(PeopleTags.receipt("k95"))
                    press(PeopleTags.receiptActRename("k95"))
                    type("input_${PeopleTags.RENAME_PREFIX}", "Nele")
                    press("btn_${PeopleTags.RENAME_PREFIX}_save")
                    assertEquals(listOf("k95 Nele"), node.renamed)
                },
                "a removal" to {
                    press(PeopleTags.receipt("k96"))
                    press(PeopleTags.receiptActRemove("k96"))
                    assertFalse(PeopleTags.row("k96") in drawn, "the one who was removed is gone at once")
                },
            )) {
                node.listGate = CompletableDeferred()
                act()
                stays("$what, and the list is read again")
                node.listGate!!.complete(Unit); look()
                stays("$what, and the list was read")
            }
            // A read after their own act that fails is said, like any other.
            node.listError = IllegalStateException("reset")
            press(PeopleTags.receipt("k97"))
            press(PeopleTags.receiptActRemove("k97"))
            scroll("up")
            assertEquals("error", drawn[PeopleTags.LIST_STATE])
        }
    }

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
        var invitationsGate: CompletableDeferred<Unit>? = null
        override suspend fun unproven(nodeUrl: String): List<InboxInvite> { invitationsGate?.await(); return unproven }
        /** Like the server: an invitation is off its list before it says that it took the answer. */
        override suspend fun answerUnproven(nodeUrl: String, proposalId: String, accept: Boolean) {
            answers += (if (accept) "yes " else "no ") + proposalId
            unproven = unproven.filterNot { it.proposalId == proposalId }
        }
    }

    private fun stranger(id: String) = InboxInvite(proposalId = id, isPairRoom = true, inviterProven = null, claimsToBe = "nobody-known")

    private fun requestsOf(api: Asks, wait: suspend (Long) -> Unit = { awaitCancellation() }) = ContactRequestsViewModel(api, { NODE }, wait = wait).also { made += it }

    private fun asks(id: String, ignorable: Boolean) = ContactRequest(
        grantAttestationId = id, requesterKeyId = "k-$id", requesterLabel = "Cleo", requestedAt = "2026-12-20T10:00:00Z",
        ignore = if (ignorable) RequestRoute("POST", "/v1/contacts/requests/$id/ignore") else null,
    )

    /** Eric, 2026-12-30: "no freezing just a number and some options to address" (CSD-109 section 2.3). */
    @Test
    fun manyRequestsAreANumberAndAFewRows() {
        val api = Asks().apply { listed = (1..500).map { asks("g$it", ignorable = true) } }
        val (vm, _) = model(Node())
        fun rows() = drawn.keys.count { it.startsWith("row_contact_request_g") }
        people(vm, requestsOf(api)) {
            assertEquals(ContactRequestsViewModel.SHOWN, rows(), "a few rows, whatever the number")
            assertEquals("Want to connect: 500. Shown here: the newest 3.", drawn[ContactRequestTags.COUNT])
            press(ContactRequestTags.MORE)
            assertEquals(ContactRequestsViewModel.SHOWN + ContactRequestsViewModel.MORE, rows())
            assertEquals("Want to connect: 500. Shown here: the newest 13.", drawn[ContactRequestTags.COUNT])
        }
    }

    @Test
    fun manyIgnoredAreANumberAndTenRowsAtATime() {
        val api = Asks().apply { listed = listOf(asks("g1", ignorable = true)); putAway = (1..40).map { asks("i$it", ignorable = true) } }
        val (vm, _) = model(Node())
        fun rows() = drawn.keys.count { it.startsWith("row_contact_request_ignored_") }
        people(vm, requestsOf(api)) {
            assertTrue(ContactRequestTags.IGNORED_TOGGLE in drawn, "${drawn.keys}")
            press(ContactRequestTags.IGNORED_TOGGLE)
            assertEquals(ContactRequestsViewModel.MORE, rows())
            press(ContactRequestTags.IGNORED_MORE)
            assertEquals(2 * ContactRequestsViewModel.MORE, rows())
        }
    }

    /** A device with pages (`contacts:requests_paged`): the numbers are its own, and it answers for all of them. */
    private class Flood(var waiting: Int) : ContactRequestsApi {
        var away = 0
        var who = ai.ciris.mobile.shared.models.federation.WhoMayAsk.ANYONE
        val sent = mutableListOf<String>()
        private fun one(n: Int, ignored: Boolean) = ContactRequest(
            grantAttestationId = (if (ignored) "i" else "g") + n, requesterKeyId = "k$n", requestedAt = "2026-12-20T10:00:00Z", cursor = n.toString(),
            ignore = RequestRoute("POST", "/v1/contacts/requests/g$n/ignore"),
        )
        private val shown get() = if (who == ai.ciris.mobile.shared.models.federation.WhoMayAsk.NOBODY) 0 else waiting
        override suspend fun list(nodeUrl: String): ContactRequestList = error("asked for a page")
        override suspend fun page(nodeUrl: String, limit: Int, ignored: Boolean) = ContactRequestList(
            requests = if (ignored) emptyList() else (shown downTo maxOf(shown - limit + 1, 1)).map { one(it, false) }, total = shown,
            ignored = if (ignored) (away downTo maxOf(away - limit + 1, 1)).map { one(it, true) } else emptyList(), ignoredTotal = away,
        )
        override suspend fun ignoreAll(nodeUrl: String, upTo: String): ai.ciris.mobile.shared.models.federation.ContactRequestsForAll {
            sent += "ignore-all $upTo"; val n = waiting; away += n; waiting = 0
            return ai.ciris.mobile.shared.models.federation.ContactRequestsForAll(ignored = n, total = 0, ignoredTotal = away)
        }
        override suspend fun unignoreAll(nodeUrl: String): ai.ciris.mobile.shared.models.federation.ContactRequestsForAll {
            sent += "bring-back"; val n = away; waiting += n; away = 0
            return ai.ciris.mobile.shared.models.federation.ContactRequestsForAll(unignored = n, total = waiting, ignoredTotal = 0)
        }
        override suspend fun whoMayAsk(nodeUrl: String) = who
        override suspend fun setWhoMayAsk(nodeUrl: String, who: ai.ciris.mobile.shared.models.federation.WhoMayAsk) = who.also { sent += "who ${it.wire}"; this.who = it }
        override suspend fun accept(nodeUrl: String, request: ContactRequest): AddContactResponse = error("not here")
        override suspend fun ignore(nodeUrl: String, grantAttestationId: String): ContactRequestIgnoreAnswer = error("not here")
        override suspend fun unignore(nodeUrl: String, grantAttestationId: String): ContactRequestIgnoreAnswer = error("not here")
    }

    private fun floodOf(api: Flood) = ContactRequestsViewModel(api, { NODE }, wait = { awaitCancellation() }, paged = { true }).also { made += it }

    /** "just a number and some options to address": the options, on a device that gives them. */
    @Test
    fun aFloodIsIgnoredAtOnceAndBroughtBackFromIgnored() {
        val api = Flood(40_000)
        val (vm, _) = model(Node())
        people(vm, floodOf(api)) {
            assertEquals("Want to connect: 40000. Shown here: the newest 3.", drawn[ContactRequestTags.COUNT])
            press(ContactRequestTags.IGNORE_ALL)
            assertEquals(listOf("ignore-all 40000"), api.sent, "up to the newest the page holds")
            assertEquals("Ignored: 40000. Nobody is told. You can bring them back under Ignored.", drawn[ContactRequestTags.NOTICE])
            assertTrue(ContactRequestTags.COUNT !in drawn && ContactRequestTags.IGNORE_ALL !in drawn, "${drawn.keys}")
            assertTrue(ContactRequestTags.IGNORED_TOGGLE in drawn, "the ignored are a number on their toggle, and no rows until it is pressed: ${drawn.keys}")
            assertEquals(0, drawn.keys.count { it.startsWith("row_contact_request_ignored_") })
            press(ContactRequestTags.IGNORED_TOGGLE)
            assertEquals(ContactRequestsViewModel.MORE, drawn.keys.count { it.startsWith("row_contact_request_ignored_") })
            assertEquals("Brings back everybody you ignored with \"Ignore all\".", drawn[ContactRequestTags.BRING_BACK_HINT])
            press(ContactRequestTags.BRING_BACK)
            assertEquals("Brought back: 40000.", drawn[ContactRequestTags.NOTICE])
            assertEquals("Want to connect: 40000. Shown here: the newest 3.", drawn[ContactRequestTags.COUNT])
        }
    }

    @Test
    fun takingNoRequestsForNowIsSaidWithTheWayBack() {
        val api = Flood(9)
        val (vm, _) = model(Node())
        people(vm, floodOf(api)) {
            assertTrue(ContactRequestTags.WHO_NOBODY_NOW !in drawn)
            press(ContactRequestTags.WHO_SET_NOBODY)
            assertEquals(listOf("who nobody"), api.sent)
            assertEquals("You've set this device to take no requests. Whoever asks isn't told.", drawn[ContactRequestTags.WHO_NOBODY_NOW])
            assertEquals(0, drawn.keys.count { it.startsWith("row_contact_request_g") }, "none is shown")
            assertTrue(ContactRequestTags.WHO_SET_NOBODY !in drawn)
            press(ContactRequestTags.WHO_SET_ANYONE)
            assertTrue(ContactRequestTags.WHO_NOBODY_NOW !in drawn, "${drawn.keys}")
            assertEquals(ContactRequestsViewModel.SHOWN, drawn.keys.count { it.startsWith("row_contact_request_g") })
        }
    }

    @Test
    fun aDeviceThatAnswersOneAtATimeOffersNoAnswerForAll() {
        val api = Asks().apply { listed = (1..500).map { asks("g$it", ignorable = true) } }
        val (vm, _) = model(Node())
        people(vm, requestsOf(api)) {
            assertTrue(ContactRequestTags.COUNT in drawn)
            assertTrue(ContactRequestTags.IGNORE_ALL !in drawn && ContactRequestTags.WHO_SET_NOBODY !in drawn && ContactRequestTags.WHO_NOBODY_NOW !in drawn, "${drawn.keys}")
        }
    }

    @Test
    fun aFewRequestsHaveNoNumberAndNoMore() {
        val api = Asks().apply { listed = (1..3).map { asks("g$it", ignorable = true) } }
        val (vm, _) = model(Node())
        people(vm, requestsOf(api)) {
            assertTrue(ContactRequestTags.accept("g3") in drawn)
            assertFalse(ContactRequestTags.COUNT in drawn || ContactRequestTags.MORE in drawn, "${drawn.keys}")
        }
    }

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
        val api = Asks().apply { unproven = listOf(stranger("p")) }
        val (vm, _) = model(Node())
        people(vm, requestsOf(api)) {
            assertEquals("If you decline, they will be told.", drawn[ContactRequestTags.unprovenDeclineTold("p")])
            pressOnceItStands(ContactRequestTags.unprovenDecline("p"))
            look()
            assertEquals(listOf("no p"), api.answers)
            assertTrue(drawn.keys.none { it.startsWith("sheet_") }, "${drawn.keys}")
            assertFalse(ContactRequestTags.unprovenDecline("p") in drawn)
            assertTrue(ContactRequestTags.NOTICE in drawn)
            press(ContactRequestTags.RESULT_CLOSE)
            assertFalse(ContactRequestTags.NOTICE in drawn || ContactRequestTags.RESULT_CLOSE in drawn, "${drawn.keys}")
        }
    }

    /**
     * The next row stands where the answered one stood, and a line that comes above the rows moves them all. The second of two
     * quick presses turned another person down as well, unread and for good: the next stranger, or a contact under the last one.
     */
    @Test
    fun aSecondPressDeclinesNoOther() {
        val api = Asks().apply { unproven = listOf("p1", "p2").map(::stranger) }
        val node = Node().apply { inbox = listOf(fromBen(), InboxInvite(proposalId = "prop-ann", groupId = "room-ann", isPairRoom = true, claimedChatWith = ANN)) }
        val (vm, _) = model(node)
        val (p1, p2) = listOf("p1", "p2").map(ContactRequestTags::unprovenDecline)
        val (ann, ben) = listOf(ANN, BEN).map(PeopleTags::chatDecline)
        people(vm, requestsOf(api)) {
            pressTwice(p1, p2, ann, ben)
            pressTwice(p2, ann, ben)
            assertEquals(listOf("no p1", "no p2"), api.answers)
            node.declineError = NodeRefusal("membership.expired", null, 410)
            pressTwice(ben, ann, ben) { outcomeLine(vm) != null }
            node.declineError = null
            pressTwice(ann, ben)
            assertEquals(listOf("prop-ben", "prop-ann"), node.declined)
            pressOnceItStands(ben)
            assertEquals(listOf("prop-ben", "prop-ann", "prop-ben"), node.declined, "one that is meant is taken")
        }
    }

    /**
     * Not only an answer moves the rows: so does Try again above them, whose section changes, and Add contact, whose card opens there.
     * Who wants to connect stands above all that now, so nothing moves it, and its Decline stays the one that was meant.
     */
    @Test
    fun aSecondPressOnWhatMovesTheRowsDeclinesNobody() {
        val api = Asks().apply { unproven = listOf(stranger("p")) }
        val node = Node().apply { inbox = listOf(fromBen()); groupsError = IllegalStateException("reset"); listError = groupsError }
        val (vm, _) = model(node)
        val stranger = ContactRequestTags.unprovenDecline("p")
        val ben = PeopleTags.chatDecline(BEN)
        people(vm, requestsOf(api)) {
            stands(stranger)
            node.listError = null
            pressTwice(PeopleTags.LIST_RETRY, ben) { ben in drawn }
            stands(ben)
            node.groupsError = null
            pressTwice(PeopleTags.GROUPS_RETRY, ben)
            stands(ben)
            pressTwice(PeopleTags.ADD_OPEN, ben) { PeopleTags.ADD_KEY in drawn }
        }
        assertEquals(emptyList<String>(), api.answers + node.declined)
    }

    /**
     * Beside the text the second button had only the room the first one left: a letter in each line on a phone, and with large
     * text no room at all, so that an invitation could be accepted there but not declined.
     */
    @Test
    fun bothAnswersOfARowAreWholeOnASmallPhoneWithLargeText() {
        val german = LocalizationManager(CoroutineScope(Dispatchers.Default), SecureStorage(), LocalizationResourceLoader())
        runBlocking { german.initialize(); german.preloadLanguages(listOf("de")) }
        german.setTemporaryLanguage("de")
        val node = Node().apply {
            inbox = listOf(fromBen())
            addAnswer = { AddContactResponse(keyId = "", reasonId = "contacts.awaiting_key_body") }
        }
        val api = Asks().apply {
            listed = listOf(asks("g1", ignorable = true))
            unproven = listOf(stranger("p"))
        }
        val (vm, _) = model(node)
        val requests = requestsOf(api)
        fun answers(width: Int): Map<String, Pair<Int, Int>> {
            var found = emptyMap<String, Pair<Int, Int>>()
            people(vm, requests, words = german, width = width, density = Density(1f, 1.6f)) {
                if (vm.pendingContacts.value.isEmpty()) {
                    press(PeopleTags.ADD_OPEN)
                    type(PeopleTags.ADD_KEY, CODE)
                    press(PeopleTags.ADD_SUBMIT)
                    press("btn_contacts_add_confirm")
                }
                val held = vm.pendingContacts.value.single().rowId
                found = listOf(
                    PeopleTags.pendingRetry(held), PeopleTags.pendingForget(held),
                    ContactRequestTags.unprovenAccept("p"), ContactRequestTags.unprovenDecline("p"),
                    ContactRequestTags.accept("g1"), ContactRequestTags.ignore("g1"),
                    PeopleTags.chatAccept(BEN), PeopleTags.chatDecline(BEN),
                ).associateWith { sizes[it] ?: (0 to 0) }
            }
            return found
        }
        val whole = answers(width = 1200)
        assertTrue(whole.values.all { (w, h) -> h > 0 && w > h }, "$whole")
        assertEquals(whole, answers(width = 360))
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
