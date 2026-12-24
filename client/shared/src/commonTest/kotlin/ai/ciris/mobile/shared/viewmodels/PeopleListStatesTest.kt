package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ContactsApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.federation.AddContactResponse
import ai.ciris.mobile.shared.models.federation.AnnounceOwnershipResponse
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.models.federation.ContactCodeResponse
import ai.ciris.mobile.shared.models.federation.ContactListResponse
import ai.ciris.mobile.shared.models.federation.FederationPeerListResponse
import ai.ciris.mobile.shared.ui.screens.AddResult
import ai.ciris.mobile.shared.ui.screens.PeopleListState
import ai.ciris.mobile.shared.ui.screens.PeopleTags
import ai.ciris.mobile.shared.ui.screens.addCardShown
import ai.ciris.mobile.shared.ui.screens.addResultOf
import ai.ciris.mobile.shared.ui.screens.peopleListState
import ai.ciris.mobile.shared.ui.screens.visitShows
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
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val NODE = "http://node.invalid:4243"

/** A node whose list and add answer what the test says. The peer read answers at once, as a real one often does. */
private class PeopleNode(
    var list: suspend () -> ContactListResponse = { ContactListResponse() },
    var add: suspend (String) -> AddContactResponse = { AddContactResponse(keyId = "person-1", freshlyEmitted = true) },
    var peers: suspend () -> FederationPeerListResponse = { FederationPeerListResponse() },
) : ContactsApi {
    var listReads = 0
    override suspend fun listContacts(nodeUrl: String): ContactListResponse { listReads++; return list() }
    override suspend fun listPeers() = peers()
    override suspend fun addContact(nodeUrl: String, keyId: String): AddContactResponse = add(keyId)
    override suspend fun contactCode(nodeUrl: String, nodes: String?): ContactCodeResponse = throw NodeRefusal(null, null, 0)
    override suspend fun announceThisDevice(nodeUrl: String): AnnounceOwnershipResponse = throw NodeRefusal(null, null, 0)
}

/**
 * CSD-005 §2.1: the People list is in exactly one state, a bare 404 is a read that
 * failed, and what an add leaves on the card is one of three different outcomes.
 * Each test names the card case it holds.
 */
class PeopleListStatesTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private fun vm(node: PeopleNode) =
        ContactsViewModel(CIRISApiClient(baseUrl = NODE), { NODE }, node).also { made += it; it.load() }

    /** The state the screen draws, exactly as ContactsScreen computes it. */
    private fun ContactsViewModel.drawn() = peopleListState(
        listRead.value, contactsLoading.value,
        hasRows = contacts.value.isNotEmpty() || pendingContacts.value.isNotEmpty(),
    )

    private fun ContactsViewModel.addResult() = addResultOf(
        notKnown = addNotKnown.value,
        refused = addRefusalReasonId.value != null || addError.value != null,
        answered = justAdded.value != null || addOutcome.value != null,
    )

    // ── A visit draws its own answer (the group clip, 2026-12-21) ─────────

    @Test
    fun aHeldEmptyListIsNotThisVisitsAnswer() {
        // The view model is the app's: People can open over an empty answer read before someone was added elsewhere.
        // No read of the model's is out (loading is false); what differs is whether this visit's own read is back.
        fun drawn(visitBack: Boolean, rows: Boolean) = peopleListState(ContactsRead.Answered, loading = !visitBack, hasRows = rows)
        assertEquals(PeopleListState.LOADING, drawn(visitBack = false, rows = false),
            "until this visit's read is back, a held empty list draws loading, not \"No contacts yet\" and the add card")
        assertFalse(addCardShown(open = false, state = drawn(visitBack = false, rows = false), searching = false, addLineShowing = false),
            "the add card is not forced open over a list still being read")
        assertEquals(PeopleListState.EMPTY, drawn(visitBack = true, rows = false), "the visit's own read answered empty: now it is empty")
        assertEquals(PeopleListState.LOADING, drawn(visitBack = false, rows = true), "nor are held rows drawn as its answer (CSD/5 L3)")
        assertEquals(PeopleListState.POPULATED, drawn(visitBack = true, rows = true))
    }

    @Test
    fun aVisitsGroupsDrawLoadingUntilItHasAskedThem() {
        val earlier = GroupsRead.Listed(emptyList())
        assertEquals(GroupsRead.Loading, visitShows(earlier, asked = false), "an earlier visit's answer is not drawn")
        assertEquals(GroupsRead.Loading, visitShows(GroupsRead.NotAsked, asked = false), "nor a section with nothing in it")
        assertEquals(earlier, visitShows(earlier, asked = true))
        assertEquals(GroupsRead.NotAsked, visitShows(GroupsRead.NotAsked, asked = true),
            "once asked, NotAsked is the model's idle again (a node change, a sign-out)")
    }

    // ── The read ──────────────────────────────────────────────────────────

    @Test
    // csd-case: CSD-005 contacts=failed
    fun aBare404IsAReadThatFailedNotAKindOfNode() {
        val node = PeopleNode(list = { throw NodeRefusal(null, null, 404) })
        val vm = vm(node)
        assertIs<ContactsRead.Failed>(vm.listRead.value)
        assertEquals(PeopleListState.ERROR, vm.drawn(), "a 404 with no reason id is the error state, with its retry")
        // The retry is the same read again, and an answer then replaces the error.
        node.list = { ContactListResponse() }
        vm.refresh()
        assertEquals(ContactsRead.Answered, vm.listRead.value)
        assertEquals(PeopleListState.EMPTY, vm.drawn())
    }

    @Test
    // csd-case: CSD-005 contacts=failed
    fun noAnswerIsTheErrorStateAndNeverEmpty() {
        val vm = vm(PeopleNode(list = { throw IllegalStateException("connection reset") }))
        assertIs<ContactsRead.Failed>(vm.listRead.value)
        assertEquals(PeopleListState.ERROR, vm.drawn())
        assertNotEquals(PeopleListState.EMPTY, vm.drawn(), "a failed read is never drawn as no contacts")
    }

    @Test
    fun whatAServerWroteUnderABareStatusIsForTheLog() {
        val vm = vm(PeopleNode(list = { throw NodeRefusal(null, "Bad Gateway", 502) }))
        assertNull(assertIs<ContactsRead.Failed>(vm.listRead.value).detail)
    }

    /** The picker lists peers. The contacts, read beside them, used to end its loading and to put away or bring up its error. */
    @Test
    fun thePeersPickersLoadingAndErrorAreThePeersReadsAlone() {
        val contacts = CompletableDeferred<Unit>()
        val peers = CompletableDeferred<Unit>()
        val node = PeopleNode(
            list = { contacts.await(); ContactListResponse() },
            peers = { peers.await(); throw IllegalStateException("connection reset") },
        )
        val vm = vm(node)
        contacts.complete(Unit)
        assertTrue(vm.loading.value, "the peers are still being read: that is not yet \"no peers\"")
        assertNull(vm.error.value)

        node.list = { ContactListResponse() }
        peers.complete(Unit)
        assertFalse(vm.loading.value)
        assertEquals(READ_FAILED, vm.error.value, "in the bundle's words")
        vm.refreshContacts()
        assertEquals(READ_FAILED, vm.error.value, "the contacts answered, the peers did not")

        node.peers = { FederationPeerListResponse() }
        node.list = { throw NodeRefusal("contacts.store_unavailable", "x", 503) }
        vm.refreshPeers()
        vm.refreshContacts()
        assertIs<ContactsRead.Refused>(vm.listRead.value)
        assertNull(vm.error.value, "the peers were read")
    }

    @Test
    // csd-case: CSD-005 contacts=ok
    fun aRefusalIsAnAnswerDrawnByItsId() {
        val vm = vm(PeopleNode(list = { throw NodeRefusal("contacts.store_unavailable", "the directory could not be read", 503) }))
        val read = assertIs<ContactsRead.Refused>(vm.listRead.value)
        assertEquals("contacts.store_unavailable", read.refusal.reasonId)
        assertEquals(PeopleListState.REFUSED, vm.drawn())
    }

    @Test
    // csd-case: CSD-005 contacts=ok
    fun anAnsweredEmptyListIsDrawnAsEmptyWithTheAddCardBesideIt() {
        val vm = vm(PeopleNode())
        assertEquals(ContactsRead.Answered, vm.listRead.value)
        assertEquals(PeopleListState.EMPTY, vm.drawn(), "an answered empty list is drawn as empty, never as nothing")
        assertTrue(addCardShown(open = false, state = vm.drawn(), searching = false, addLineShowing = false))
    }

    @Test
    // csd-case: CSD-005 contacts=ok
    fun anAnsweredListWithRowsIsPopulated() {
        val vm = vm(PeopleNode(list = { ContactListResponse(listOf(Contact("person-1")), 1) }))
        assertEquals(PeopleListState.POPULATED, vm.drawn())
        assertFalse(addCardShown(open = false, state = vm.drawn(), searching = false, addLineShowing = false))
    }

    @Test
    fun theFirstReadInFlightIsLoadingAndNeverEmpty() {
        // The peer read answers at once and used to end the shared loading flag
        // while the contacts were still out: the list then drew no state at all.
        val gate = CompletableDeferred<Unit>()
        val vm = vm(PeopleNode(list = { gate.await(); ContactListResponse() }))
        assertTrue(vm.contactsLoading.value, "the contact read is still out")
        assertEquals(PeopleListState.LOADING, vm.drawn())
        assertFalse(
            addCardShown(open = false, state = vm.drawn(), searching = false, addLineShowing = false),
            "nothing is known about the list yet, so the add card does not open by itself",
        )
        gate.complete(Unit)
        assertFalse(vm.contactsLoading.value)
        assertEquals(PeopleListState.EMPTY, vm.drawn())
    }

    @Test
    fun theAddCardOpensByItselfOnlyOverAnAnsweredEmptyList() {
        for (state in PeopleListState.entries) {
            val forced = addCardShown(open = false, state = state, searching = false, addLineShowing = false)
            assertEquals(state == PeopleListState.EMPTY, forced, "forced open over $state")
        }
        // A search that matches nothing is empty too, and opens nothing.
        assertFalse(addCardShown(open = false, state = PeopleListState.EMPTY, searching = true, addLineShowing = false))
        // The person's own Add contact, and the last add's line, keep it up over anything.
        assertTrue(addCardShown(open = true, state = PeopleListState.ERROR, searching = false, addLineShowing = false))
        assertTrue(addCardShown(open = false, state = PeopleListState.POPULATED, searching = false, addLineShowing = true))
    }

    // ── The add ───────────────────────────────────────────────────────────

    @Test
    // csd-case: CSD-005 add=refused
    // csd-case: CSD-005 result=add_refused
    fun aRefusedAddIsARefusalByItsIdAndCanBeDismissed() {
        val node = PeopleNode(add = { throw NodeRefusal("contacts.self_contact", "that is you", 400) })
        val vm = vm(node)
        val before = node.listReads
        vm.addContact("CIRIS-V4-MINE")
        assertEquals(AddResult.REFUSED, vm.addResult())
        assertEquals("contacts.self_contact", vm.addRefusalReasonId.value)
        assertEquals(before, node.listReads, "a refusal changed nothing, so nothing is read again")
        vm.clearAddOutcome()
        assertEquals(AddResult.NONE, vm.addResult(), "the dismiss lets go of the refusal")
    }

    @Test
    // csd-case: CSD-005 add=failed
    // csd-case: CSD-005 result=add_failed
    fun anAddWithNoAnswerIsNotKnownNeverARefusalAndTheListIsReadAgain() {
        val node = PeopleNode(add = { throw IllegalStateException("connection reset") })
        val vm = vm(node)
        val before = node.listReads
        vm.addContact("CIRIS-V4-THEIRS")
        assertEquals(AddResult.FAILED, vm.addResult())
        assertNull(vm.addRefusalReasonId.value, "no answer is never drawn as a refusal")
        assertNull(vm.addError.value)
        assertEquals(before + 1, node.listReads, "the add may have landed, so the list is read again")
        vm.clearAddOutcome()
        assertEquals(AddResult.NONE, vm.addResult(), "the dismiss lets go of it")
    }

    @Test
    // csd-case: CSD-005 add=done:user
    // csd-case: CSD-005 result=added
    fun anAnsweredAddIsShownUntilItIsLetGo() {
        val vm = vm(PeopleNode())
        vm.addContact("CIRIS-V4-THEIRS")
        assertEquals(AddResult.ANSWERED, vm.addResult())
        // Leaving the screen, editing the code and Close all call this: nothing about the last add outlives them.
        vm.clearAddOutcome()
        assertEquals(AddResult.NONE, vm.addResult())
        assertNull(vm.justAdded.value)
    }

    @Test
    fun noAnswerAndARefusalNeverShareATag() {
        assertNotEquals(PeopleTags.ADD_REFUSAL, PeopleTags.ADD_NOT_KNOWN)
        assertEquals("txt_contacts_add_not_known", PeopleTags.ADD_NOT_KNOWN)
        assertEquals("btn_contacts_list_retry", PeopleTags.LIST_RETRY)
        // No answer wins over anything else that is set: it is never read as a refusal.
        assertEquals(AddResult.FAILED, addResultOf(notKnown = true, refused = true, answered = true))
    }

    // ── The list re-reads itself (CSD-005 §2.1, "The list reads itself again") ──

    @Test
    fun aPollPublishesANewContactWithoutEverLoading() {
        var rows = listOf(Contact("person-1"))
        var gate: CompletableDeferred<Unit>? = null
        val node = PeopleNode(list = { gate?.await(); ContactListResponse(rows, rows.size) })
        val vm = vm(node)
        assertEquals(1, vm.contacts.value.size)
        rows = listOf(Contact("person-1"), Contact("person-2"))
        gate = CompletableDeferred()
        vm.poll()
        assertFalse(vm.contactsLoading.value, "a quiet read never shows the spinner")
        assertEquals(PeopleListState.POPULATED, vm.drawn(), "the list on screen stays while the quiet read is out")
        assertEquals(1, vm.contacts.value.size)
        gate!!.complete(Unit)
        assertEquals(2, vm.contacts.value.size, "the new contact arrives without a press")
        assertFalse(vm.contactsLoading.value)
        assertIs<ContactsRead.Answered>(vm.listRead.value)
    }

    @Test
    fun aFailedOrRefusedPollKeepsTheListAndDrawsNothing() {
        for (err in listOf<Exception>(IllegalStateException("connection reset"), NodeRefusal(null, null, 503), NodeRefusal("contacts.store_unavailable", "x", 503))) {
            var fail = false
            val node = PeopleNode(list = { if (fail) throw err; ContactListResponse(listOf(Contact("person-1")), 1) })
            val vm = vm(node)
            fail = true
            vm.poll()
            assertEquals(1, vm.contacts.value.size, "$err: the list is kept")
            assertIs<ContactsRead.Answered>(vm.listRead.value, "$err: a quiet read never becomes the list's state")
            assertNull(vm.error.value, "$err: nothing is drawn for a quiet read that failed")
            // The person's own Refresh still reports it.
            vm.refreshContacts()
            assertTrue(vm.listRead.value !is ContactsRead.Answered, "$err: Refresh reports the failure as before")
        }
    }

    @Test
    fun aPollAnsweredAfterTheSessionChangedIsDiscarded() {
        var rows = listOf(Contact("person-1"))
        var gate: CompletableDeferred<Unit>? = null
        val node = PeopleNode(list = { gate?.await(); ContactListResponse(rows, rows.size) })
        val vm = vm(node)
        rows = listOf(Contact("person-1"), Contact("person-2"))
        gate = CompletableDeferred()
        vm.poll()
        vm.clearSessionState()
        gate!!.complete(Unit)
        assertTrue(vm.contacts.value.isEmpty(), "the signed-out screen is not repopulated by a late quiet read")
    }

    @Test
    fun aPollSendsNothingWhileAReadIsOutOrASheetIsOpenOrTheListIsNotAnswered() {
        val gate = CompletableDeferred<Unit>()
        val node = PeopleNode(list = { gate.await(); ContactListResponse(listOf(Contact("person-1")), 1) })
        val vm = vm(node)
        val reads = node.listReads
        vm.poll()
        assertEquals(reads, node.listReads, "a refresh is in flight: the poll stands back")
        gate.complete(Unit)
        vm.poll(sheetOpen = true)
        assertEquals(reads, node.listReads, "a confirm is open: no row is replaced under it")
        vm.poll()
        assertEquals(reads + 1, node.listReads)

        // A list whose read failed keeps its retry; a quiet read does not paper over it.
        val failed = PeopleNode(list = { throw NodeRefusal(null, null, 404) })
        val vm2 = vm(failed)
        val before = failed.listReads
        vm2.poll()
        assertEquals(before, failed.listReads)
    }
}
