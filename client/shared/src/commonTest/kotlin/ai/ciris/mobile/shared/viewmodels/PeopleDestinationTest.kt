package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ConsentWithdrawApi
import ai.ciris.mobile.shared.api.ContactsApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.federation.AddContactResponse
import ai.ciris.mobile.shared.models.federation.AnnounceOwnershipResponse
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.models.federation.ContactCodeResponse
import ai.ciris.mobile.shared.models.federation.ContactListResponse
import ai.ciris.mobile.shared.models.federation.FederationPeerListResponse
import ai.ciris.mobile.shared.models.federation.InboxInvite
import ai.ciris.mobile.shared.models.federation.InviteAnswer
import ai.ciris.mobile.shared.models.federation.InviteInbox
import ai.ciris.mobile.shared.models.federation.RemoveContactResponse
import ai.ciris.mobile.shared.models.federation.RevokeGrantResponse
import ai.ciris.mobile.shared.platform.QrCameraAccess
import ai.ciris.mobile.shared.platform.QrScanUnavailable
import ai.ciris.mobile.shared.ui.screens.CameraContext
import ai.ciris.mobile.shared.ui.screens.GroupsSectionState
import ai.ciris.mobile.shared.ui.screens.PeopleTags
import ai.ciris.mobile.shared.ui.screens.cameraContextOf
import ai.ciris.mobile.shared.ui.screens.cameraNoneMessageKey
import ai.ciris.mobile.shared.ui.screens.groupsSectionState
import ai.ciris.mobile.shared.ui.screens.outcomeActKey
import ai.ciris.mobile.shared.ui.screens.outcomeTag
import ai.ciris.mobile.shared.ui.screens.rowsThatShowTheirKey
import ai.ciris.mobile.shared.ui.screens.settledCameraAccess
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
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val NODE = "http://node.invalid:4243"

private fun room(id: String, name: String, pair: Boolean = false, people: Int = 3) =
    CommunityRoom(communityId = id, name = name, isPairRoom = pair, memberCount = people)

/** A node whose every answer is the test's. */
private class DestinationNode(
    var rooms: suspend () -> List<CommunityRoom> = { emptyList() },
    var notes: suspend () -> List<String> = { emptyList() },
    var list: suspend () -> ContactListResponse = { ContactListResponse() },
    var add: suspend (String) -> AddContactResponse = { AddContactResponse(keyId = "person-1", freshlyEmitted = true) },
    var remove: suspend (String) -> RemoveContactResponse = { RemoveContactResponse(keyId = it, removed = listOf("node-1")) },
    var invites: suspend () -> InviteInbox = { InviteInbox() },
    var decline: suspend (String) -> InviteAnswer = { InviteAnswer(state = "declined") },
    var rename: suspend () -> Unit = {},
) : ContactsApi, ConsentWithdrawApi {
    var roomReads = 0
    var noteReads = 0
    override suspend fun listContacts(nodeUrl: String) = list()
    override suspend fun listPeers() = FederationPeerListResponse()
    override suspend fun listRooms(nodeUrl: String): List<CommunityRoom> { roomReads++; return rooms() }
    override suspend fun notesRooms(nodeUrl: String): List<String> { noteReads++; return notes() }
    override suspend fun addContact(nodeUrl: String, keyId: String) = add(keyId)
    override suspend fun contactCode(nodeUrl: String, nodes: String?): ContactCodeResponse = throw NodeRefusal(null, null, 0)
    override suspend fun announceThisDevice(nodeUrl: String): AnnounceOwnershipResponse = throw NodeRefusal(null, null, 0)
    override suspend fun pairRoomInvites(nodeUrl: String) = invites()
    override suspend fun declinePairRoomInvite(nodeUrl: String, proposalId: String) = decline(proposalId)
    override suspend fun removeContact(nodeUrl: String, keyId: String) = remove(keyId)
    override suspend fun setContactName(nodeUrl: String, keyId: String, name: String?) = rename()
    override suspend fun revokeGrant(nodeUrl: String, attestationId: String, token: String?): RevokeGrantResponse =
        throw NodeRefusal(null, null, 0)
}

/**
 * People as a destination (CSD-005 §2 and §2.1; CIRISClient#383): the Groups section's own read and the notes rule,
 * the camera as context, and the one outcome line on the ruling's conditions (CIRISConstitution#282).
 */
class PeopleDestinationTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    /** The model with its first read made, as the screen opening makes it (`load`; no read in init, CIRISClient#554). */
    private fun vm(node: DestinationNode) =
        ContactsViewModel(CIRISApiClient(baseUrl = NODE), { NODE }, node, node).also { made += it; it.load() }

    private fun ContactsViewModel.section() = groupsSectionState(groupsRead.value)
    private fun ContactsViewModel.rows() =
        groupRows((groupsRead.value as? GroupsRead.Listed)?.groups.orEmpty(), notesRooms.value).map { it.communityId }

    // ── Groups: its own read ──────────────────────────────────────────────

    @Test
    fun todaysGridReadsNoGroupsAndNoNotes() {
        val node = DestinationNode(rooms = { listOf(room("g1", "Book club")) })
        val vm = vm(node)
        vm.refresh()
        assertEquals(GroupsRead.NotAsked, vm.groupsRead.value, "nothing asks the groups until the People destination does")
        assertEquals(GroupsSectionState.IDLE, vm.section())
        assertEquals(0, node.noteReads)
    }

    @Test
    // csd-case: CSD-005 groups=ok
    fun aGroupIsEveryRoomTheNodeDoesNotCallAPairInTheOrderOfTheirNames() {
        val node = DestinationNode(rooms = {
            listOf(room("g-z", "walkers"), room("p1", "Sam", pair = true), room("g-two", "Allotment", people = 2), room("g-b", "Book club"))
        })
        val vm = vm(node)
        vm.loadGroups()
        assertEquals(GroupsSectionState.POPULATED, vm.section())
        // A pair is a conversation, on Chats. A room of two the node does not call a pair is a group (CIRISClient#523).
        assertEquals(listOf("g-two", "g-b", "g-z"), vm.rows())
        assertEquals(1, node.noteReads, "the notes are asked once the groups answered with any group")
    }

    @Test
    // csd-case: CSD-005 groups.kind=listed
    fun anAnsweredListWithNoGroupIsEmptyAndAsksNoNotes() {
        val node = DestinationNode(rooms = { listOf(room("p1", "Sam", pair = true)) })
        val vm = vm(node)
        vm.loadGroups()
        assertEquals(GroupsSectionState.EMPTY, vm.section())
        assertEquals(0, node.noteReads, "only a list that holds a group can hold the notes room")
        assertEquals(NotesRoomsRead.NotAsked, vm.notesRooms.value)
    }

    @Test
    // csd-case: CSD-005 groups=failed
    fun aGroupsReadThatFailedIsTheSectionsErrorAndTheContactsStay() {
        val node = DestinationNode(
            rooms = { throw NodeRefusal(null, "Not Found", 404) },
            list = { ContactListResponse(contacts = listOf(Contact(keyId = "person-1"))) },
        )
        val vm = vm(node)
        vm.loadGroups()
        val failed = assertIs<GroupsRead.Failed>(vm.groupsRead.value, "a 404 with no reason id is a read that failed, never a kind of node")
        assertNull(failed.detail, "what the server wrote under it is for the log")
        assertEquals(GroupsSectionState.ERROR, vm.section())
        assertNotEquals(GroupsSectionState.EMPTY, vm.section(), "a failed read is never drawn as no groups")
        assertEquals(ContactsRead.Answered, vm.listRead.value)
        assertEquals(listOf("person-1"), vm.contacts.value.map { it.keyId }, "nothing in one section is drawn from the other's read")
        // The section's own Try again is the same read again.
        node.rooms = { listOf(room("g1", "Book club")) }
        vm.loadGroups()
        assertEquals(GroupsSectionState.POPULATED, vm.section())
    }

    @Test
    // csd-case: CSD-005 groups.kind=refused
    fun aRefusedGroupsReadIsAnAnswerDrawnByItsId() {
        val vm = vm(DestinationNode(rooms = { throw NodeRefusal("chat.store_unavailable", "the rooms could not be read", 503) }))
        vm.loadGroups()
        val read = assertIs<GroupsRead.Refused>(vm.groupsRead.value)
        assertEquals("chat.store_unavailable", read.refusal.reasonId)
        assertEquals(GroupsSectionState.REFUSED, vm.section())
    }

    @Test
    fun aContactsReadThatFailedLeavesTheGroupsDrawn() {
        val node = DestinationNode(rooms = { listOf(room("g1", "Book club")) }, list = { throw IllegalStateException("reset") })
        val vm = vm(node)
        vm.loadGroups()
        assertIs<ContactsRead.Failed>(vm.listRead.value)
        assertEquals(listOf("g1"), vm.rows())
    }

    @Test
    fun askingAgainDropsTheLastAnswerAndDrawsLoadingUntilTheNodeAnswers() {
        val gate = CompletableDeferred<List<CommunityRoom>>()
        val node = DestinationNode(rooms = { listOf(room("g1", "Book club")) })
        val vm = vm(node)
        vm.loadGroups()
        node.rooms = { gate.await() }
        vm.refresh()
        assertEquals(GroupsSectionState.LOADING, vm.section(), "Refresh asks the groups with the contacts, and the old rows go")
        assertEquals(NotesRoomsRead.NotAsked, vm.notesRooms.value, "every ask of the groups lets the notes answer go")
        gate.complete(listOf(room("g2", "Choir")))
        assertEquals(listOf("g2"), vm.rows())
        assertEquals(2, node.noteReads, "and the notes are asked again after")
    }

    // ── The notes room ────────────────────────────────────────────────────

    @Test
    // csd-case: CSD-005 notes=ok
    fun theRoomTheNotesAnswerNamesIsNeverAGroupRow() {
        val node = DestinationNode(rooms = { listOf(room("g1", "Book club"), room("self-1", "Notes", people = 1)) }, notes = { listOf("self-1") })
        val vm = vm(node)
        vm.loadGroups()
        assertEquals(NotesRoomsRead.Answered(setOf("self-1")), vm.notesRooms.value)
        assertEquals(listOf("g1"), vm.rows())
        assertEquals(GroupsSectionState.POPULATED, vm.section())
    }

    @Test
    // csd-case: CSD-005 notes=failed
    fun whereTheNotesReadDidNotAnswerTheRoomIsDrawnAsAGroupOfOne() {
        val node = DestinationNode(rooms = { listOf(room("self-1", "Notes", people = 1)) }, notes = { throw NodeRefusal(null, null, 0) })
        val vm = vm(node)
        vm.loadGroups()
        assertEquals(NotesRoomsRead.Failed, vm.notesRooms.value, "the section then says the notes could not be loaded")
        assertEquals(listOf("self-1"), vm.rows(), "it cannot be told from a group of one")
    }

    @Test
    fun whileTheNotesReadIsOutTheRoomIsStillARow() {
        val gate = CompletableDeferred<List<String>>()
        val node = DestinationNode(rooms = { listOf(room("self-1", "Notes", people = 1)) }, notes = { gate.await() })
        val vm = vm(node)
        vm.loadGroups()
        assertEquals(NotesRoomsRead.Loading, vm.notesRooms.value)
        assertEquals(listOf("self-1"), vm.rows())
        gate.complete(listOf("self-1"))
        assertTrue(vm.rows().isEmpty())
    }

    // ── The camera is context ─────────────────────────────────────────────

    @Test
    fun theCameraIsOneOfTwoValuesAndNeverAReadsOutcome() {
        assertEquals(CameraContext.READY, cameraContextOf(QrCameraAccess.Granted))
        assertEquals(CameraContext.READY, cameraContextOf(QrCameraAccess.Askable), "a camera the person can still be asked for draws the scan control")
        assertEquals(CameraContext.NONE, cameraContextOf(QrCameraAccess.Denied))
        for (why in QrScanUnavailable.entries) assertEquals(CameraContext.NONE, cameraContextOf(QrCameraAccess.Unavailable(why)))
        assertEquals(setOf(CameraContext.READY, CameraContext.NONE), CameraContext.entries.toSet(), "no loading and no error of it")
    }

    @Test
    fun whereThereIsNoCameraTheSentenceSaysToPaste() {
        assertEquals("mobile.qr_scan_unavailable_no_camera", cameraNoneMessageKey(QrCameraAccess.Unavailable(QrScanUnavailable.NO_CAMERA)))
        assertEquals("mobile.qr_scan_denied", cameraNoneMessageKey(QrCameraAccess.Denied))
    }

    @Test
    fun aRunCanSayWhichValueTheContextHas() {
        val platform = QrCameraAccess.Askable
        assertEquals(platform, settledCameraAccess(platform, forced = "control"))
        assertEquals(CameraContext.NONE, cameraContextOf(settledCameraAccess(platform, forced = "none")))
        assertEquals(CameraContext.READY, cameraContextOf(settledCameraAccess(QrCameraAccess.Denied, forced = "ready")))
    }

    // ── The one outcome line ──────────────────────────────────────────────

    @Test
    // csd-case: CSD-005 result=added
    fun anAnsweredAddIsTheLineWithOpenChat() {
        val vm = vm(DestinationNode())
        vm.addContact("CIRIS-V4-AAAA")
        val o = assertIs<PeopleOutcome.Added>(vm.outcome.value)
        assertEquals(AddContactOutcome.ADDED, o.how)
        assertEquals("person-1", o.contact?.keyId, "Open chat is offered while the line says a person was added")
        assertEquals(PeopleTags.RESULT_ADD_ANSWERED, outcomeTag(o.result))
    }

    @Test
    // csd-case: CSD-005 result=device_code
    fun aDevicesCodeIsItsOwnLineAndOffersNoChat() {
        val vm = vm(DestinationNode(add = { AddContactResponse(keyId = "node-9", kind = "node") }))
        vm.addContact("CIRIS-V4-NODE")
        assertEquals(PeopleOutcome.DeviceCode, vm.outcome.value)
        assertEquals(PeopleTags.ADD_DEVICE_CODE, outcomeTag(vm.outcome.value.result))
    }

    @Test
    // csd-case: CSD-005 result=add_refused
    fun aRefusedAddIsDrawnByItsReasonId() {
        val vm = vm(DestinationNode(add = { throw NodeRefusal("contacts.self_contact", "that is you", 400) }))
        vm.addContact("CIRIS-V4-ME")
        val o = assertIs<PeopleOutcome.AddRefused>(vm.outcome.value)
        assertEquals("contacts.self_contact", o.reasonId)
        assertEquals(PeopleTags.RESULT_ADD_REFUSED, outcomeTag(o.result))
    }

    @Test
    // csd-case: CSD-005 result=add_failed
    fun noAnswerToAnAddIsNeverDrawnAsARefusal() {
        val vm = vm(DestinationNode(add = { throw IllegalStateException("timeout") }))
        vm.addContact("CIRIS-V4-AAAA")
        assertEquals(PeopleOutcome.AddFailed, vm.outcome.value)
        assertEquals(PeopleTags.ADD_NOT_KNOWN, outcomeTag(PeopleResult.ADD_FAILED))
        assertNotEquals(outcomeTag(PeopleResult.ADD_REFUSED), outcomeTag(PeopleResult.ADD_FAILED), "two outcomes, two tags")
    }

    private fun listed(vararg keys: String) = ContactListResponse(contacts = keys.map { Contact(keyId = it) })

    @Test
    // csd-case: CSD-005 result=removed
    fun aRemovalsAnswerReplacesTheAddsLine() {
        val node = DestinationNode(list = { listed("person-1") })
        val vm = vm(node)
        vm.addContact("CIRIS-V4-AAAA")
        assertIs<PeopleOutcome.Added>(vm.outcome.value)
        vm.removeContact("person-1")
        val o = assertIs<PeopleOutcome.Removed>(vm.outcome.value, "one line: the next write's result replaces the last")
        assertIs<ContactRemoval.RemovedFromList>(o.removal)
    }

    @Test
    // csd-case: CSD-005 result=remove_refused
    fun aRefusedRemovalIsDrawnByItsReasonId() {
        val node = DestinationNode(list = { listed("person-1") }, remove = { throw NodeRefusal("contacts.no_contact_record", "not a contact", 404) })
        val vm = vm(node)
        vm.removeContact("person-1")
        val o = assertIs<PeopleOutcome.RemoveRefused>(vm.outcome.value)
        assertEquals("contacts.no_contact_record", o.reasonId)
    }

    @Test
    // csd-case: CSD-005 result=remove_failed
    fun noAnswerToARemovalIsKeptApartFromARefusal() {
        val node = DestinationNode(list = { listed("person-1") }, remove = { throw NodeRefusal(null, null, 502) })
        val vm = vm(node)
        vm.removeContact("person-1")
        assertEquals(PeopleOutcome.RemoveFailed("person-1"), vm.outcome.value)
    }

    private fun invited(node: DestinationNode) {
        node.list = { ContactListResponse(contacts = listOf(Contact(keyId = "person-1", chatCommunityId = "chat:pair:v1:1"))) }
        node.invites = { InviteInbox(invites = listOf(InboxInvite(proposalId = "prop-1", groupId = "chat:pair:v1:1", isPairRoom = true))) }
    }

    @Test
    // csd-case: CSD-005 result=decline_refused
    fun aRefusedDeclineIsDrawnByItsReasonIdAndReplacesARefusalNobodyClosed() {
        val node = DestinationNode(add = { throw NodeRefusal("contacts.malformed_code", null, 400) })
        invited(node)
        node.decline = { throw NodeRefusal("membership.invite_expired", "expired", 409) }
        val vm = vm(node)
        vm.addContact("nope")
        assertIs<PeopleOutcome.AddRefused>(vm.outcome.value)
        vm.declinePairInvite("person-1")
        val o = assertIs<PeopleOutcome.DeclineRefused>(vm.outcome.value, "a refusal can be replaced by a later result")
        assertEquals("membership.invite_expired", o.reasonId)
        assertEquals("mobile.people_result_decline", outcomeActKey(o.result), "the line names the act it answers")
    }

    @Test
    // csd-case: CSD-005 result=decline_failed
    fun noAnswerToADeclineIsKeptApartFromARefusal() {
        val node = DestinationNode()
        invited(node)
        node.decline = { throw IllegalStateException("reset") }
        val vm = vm(node)
        vm.declinePairInvite("person-1")
        assertEquals(PeopleOutcome.DeclineFailed, vm.outcome.value)
    }

    @Test
    fun anAnsweredDeclineClearsTheLine() {
        val node = DestinationNode(add = { throw NodeRefusal("contacts.malformed_code", null, 400) })
        invited(node)
        val vm = vm(node)
        vm.addContact("nope")
        val before = vm.outcomeSeq.value
        vm.declinePairInvite("person-1")
        assertEquals(PeopleOutcome.None, vm.outcome.value, "it is shown by the invitation leaving the row")
        assertTrue(vm.outcomeSeq.value > before)
    }

    @Test
    fun closeIsOneActThatChangesNothingElse() {
        val node = DestinationNode(add = { throw NodeRefusal("contacts.malformed_code", null, 400) })
        val vm = vm(node)
        vm.addContact("nope")
        vm.dismissOutcome()
        assertEquals(PeopleOutcome.None, vm.outcome.value)
        // Today's grid still reads its own three lines; the one Close is not theirs.
        assertEquals("contacts.malformed_code", vm.addRefusalReasonId.value)
    }

    @Test
    fun aHeldCodesRetryDoesNotWriteToTheLine() {
        var answers = 0
        val node = DestinationNode(add = {
            if (answers++ == 0) AddContactResponse(keyId = "person-2", reasonId = "contacts.awaiting_key_body")
            else AddContactResponse(keyId = "person-2", freshlyEmitted = true)
        })
        val waits = mutableListOf<Long>()
        val vm = ContactsViewModel(CIRISApiClient(baseUrl = NODE), { NODE }, node, node, pendingWait = { waits += it }).also { made += it }
        vm.load()
        vm.addContact("CIRIS-V3-HELD")
        val o = assertIs<PeopleOutcome.Added>(vm.outcome.value)
        // The node completed it on the re-POST, which is shown on the held row and the list, not on the line.
        assertEquals(AddContactOutcome.PENDING, o.how)
        assertNull(o.contact, "nothing was added when the line was written, so no Open chat")
    }

    // ── A visit of its own (CIRISClient#701) ──────────────────────────────

    @Test
    fun peopleOpensWithNothingOfTheLastVisit() {
        val node = DestinationNode(list = { ContactListResponse(listOf(Contact(keyId = "person-1", nameServed = true))) })
        val vm = vm(node)
        vm.removeContact("person-1")
        assertIs<PeopleOutcome.Removed>(vm.outcome.value)
        assertNotNull(vm.removal.value, "drawn over the peers picker too, which reads the same model")
        vm.startRename(vm.contacts.value.single())
        vm.openContactCode()
        vm.setSearchQuery("zz")
        assertTrue(vm.contacts.value.isEmpty())
        vm.load()
        assertEquals(PeopleOutcome.None, vm.outcome.value)
        assertNull(vm.removal.value)
        assertNull(vm.rename.value)
        assertEquals(ContactCodeState.Closed, vm.contactCode.value)
        assertEquals("", vm.searchQuery.value)
        assertEquals(1, vm.contacts.value.size, "the whole list, not the last search's")
    }

    /** They were sent from a visit that is over: nothing takes them back, and nothing here was pressed. */
    @Test
    fun whatTheWritesOfTheLastVisitDidIsInTheListAndIsNotSaid() {
        val answered = CompletableDeferred<Unit>()
        val node = DestinationNode()
        invited(node)
        node.add = { answered.await(); throw NodeRefusal("contacts.malformed_code", null, 400) }
        node.remove = { answered.await(); RemoveContactResponse(keyId = it, removed = listOf("node-1")) }
        node.decline = { answered.await(); throw NodeRefusal("community.invite_expired", null, 409) }
        val vm = vm(node)
        vm.addContact("CIRIS-V4-AAAA")
        vm.removeContact("person-1")
        vm.declinePairInvite("person-1")
        vm.endVisit()
        vm.load()
        val line = vm.outcomeSeq.value
        node.list = { ContactListResponse() }
        answered.complete(Unit)
        assertEquals(PeopleOutcome.None, vm.outcome.value)
        assertEquals(line, vm.outcomeSeq.value, "nothing empties the field the person types in now")
        assertNull(vm.removal.value)
        assertNull(vm.declineRefusal.value)
        assertNull(vm.addRefusalReasonId.value)
        assertTrue(vm.contacts.value.isEmpty(), "the removal shows in the list, which is read again")
        assertTrue(!vm.addBusy.value && vm.removing.value == null && vm.declining.value == null, "and the next one can go")
    }

    @Test
    fun aNameSavedOnTheLastVisitOpensNoSheetAndClosesNone() {
        for (fails in listOf(true, false)) {
            val answered = CompletableDeferred<Unit>()
            val node = DestinationNode(
                list = { ContactListResponse(listOf(Contact(keyId = "person-1", nameServed = true), Contact(keyId = "person-2", nameServed = true))) },
                rename = { answered.await(); if (fails) throw NodeRefusal(null, null, 502) },
            )
            val vm = vm(node)
            vm.startRename(vm.contacts.value.first { it.keyId == "person-1" })
            vm.saveRename()
            vm.load()
            vm.startRename(vm.contacts.value.first { it.keyId == "person-2" })
            answered.complete(Unit)
            assertEquals("person-2", vm.rename.value?.target, "fails=$fails: the sheet that is open is about someone else")
            assertNull(vm.rename.value?.refusal)
        }
    }

    // ── A row shows a name; the key's fragment only where it tells rows apart ──

    @Test
    fun aRowWithAKnownNameNobodySharesShowsNoKey() {
        assertEquals(emptySet(), rowsThatShowTheirKey(listOf("Sam Rivera", "Ada", "Book club")))
        assertEquals(emptySet(), rowsThatShowTheirKey(emptyList()))
    }

    @Test
    fun aRowWithNoKnownNameKeepsItsKey() {
        // "Someone you haven't named yet" twice is two people a person can only tell apart by the fragment.
        assertEquals(setOf(1, 3), rowsThatShowTheirKey(listOf("Sam Rivera", null, "Ada", null)))
        assertEquals(setOf(0), rowsThatShowTheirKey(listOf("  ")), "a blank name is no name")
    }

    @Test
    fun twoRowsWithOneNameBothKeepTheirKeyAndNobodyElseDoes() {
        assertEquals(setOf(0, 2), rowsThatShowTheirKey(listOf("Sam Rivera", "Ada", "Sam Rivera")))
        // Compared as a person reads them: the case and the spaces around a name do not make two names.
        assertEquals(setOf(0, 1), rowsThatShowTheirKey(listOf("sam rivera ", "Sam Rivera", "Ada")))
        assertEquals(setOf(0, 1, 2), rowsThatShowTheirKey(listOf("Ada", "Ada", null, "Bo")))
    }

    @Test
    fun everyResultHasOneTagAndNamesItsAct() {
        for (r in PeopleResult.entries) {
            if (r == PeopleResult.NONE) { assertNull(outcomeTag(r)); assertNull(outcomeActKey(r)); continue }
            assertTrue(outcomeTag(r)!!.startsWith("txt_contacts_"), "$r")
            assertTrue(outcomeActKey(r) != null, "$r names the act it answers")
        }
    }
}
