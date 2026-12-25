package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.federation.BlockAnswer
import ai.ciris.mobile.shared.models.federation.BlockedPerson
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.models.federation.CommunityRoomMember
import ai.ciris.mobile.shared.models.federation.HeldInvitation
import ai.ciris.mobile.shared.models.federation.LocalPeerState
import ai.ciris.mobile.shared.models.federation.PeerTrustAnswer
import ai.ciris.mobile.shared.models.federation.PeerTrustState
import ai.ciris.mobile.shared.models.federation.RoomNotLeft
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val ANN = "urn:ann"

/** Blocking a person, from the panel's words to what came of it (CSD-152). */
class BlockPersonViewModelTest {
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private fun peer(key: String, refused: Boolean, trust: PeerTrustState = PeerTrustState.TRUSTED) =
        LocalPeerState(keyId = key, pubkeyEd25519Base64 = "AA==", canonical = false, trust = trust, firstSeen = Instant.fromEpochMilliseconds(0), refused = refused)

    private fun room(id: String, name: String, vararg people: String) = CommunityRoom(
        communityId = id, name = name, memberCount = people.size,
        members = people.map { CommunityRoomMember(keyId = "room-$it", person = it, isMe = it == "me") },
    )

    private inner class Device(
        var refuses: Set<String> = emptySet(),
        var answer: () -> BlockAnswer? = { BlockAnswer(refused = true) },
        var rooms: List<CommunityRoom> = emptyList(),
        var peersFail: Boolean = false,
    ) : BlockPersonApi {
        val calls = mutableListOf<String>()
        /** Server 0.7.9 as released has the list; the ones before it do not. */
        var hasList = false
        override suspend fun everybody(): List<BlockedPerson>? {
            calls += "everybody"
            if (peersFail) throw NodeRefusal(null, null, 503)
            return refuses.takeIf { hasList }?.map { BlockedPerson(it) }
        }
        override suspend fun refuses(person: String): Boolean {
            calls += "refuses $person"
            if (peersFail) throw NodeRefusal(null, null, 503)
            return person in refuses
        }
        override suspend fun rooms(): List<CommunityRoom> { calls += "rooms"; return rooms }
        override suspend fun block(person: String): PeerTrustAnswer {
            calls += "block $person"
            val said = answer()
            if (said?.refused == true) refuses = refuses + person
            return PeerTrustAnswer(peer(person, true), block = said)
        }
        override suspend fun unblock(person: String): PeerTrustAnswer {
            calls += "unblock $person"
            val said = answer()
            if (said?.refused != true) refuses = refuses - person
            return PeerTrustAnswer(peer(person, false), labelKept = false, block = said)
        }
    }

    private var changed = 0
    private fun vm(d: Device, served: Boolean = true) = BlockPersonViewModel(d, { served }, { changed += 1 }).also { made += it }

    @Test
    fun withoutTheWordNothingIsAskedAndNothingIsOffered() {
        val d = Device(refuses = setOf(ANN))
        val vm = vm(d, served = false)
        vm.look(listOf(ANN)); vm.ask(ANN, "Ann"); vm.act()
        assertNull(vm.panel.value)
        assertTrue(vm.blocked.value.isEmpty() && d.calls.isEmpty(), "${d.calls}")
    }

    /** The list of peers holds no person, so each one a page draws is asked about by themselves. */
    // csd-case: CSD-152 peers=ok
    @Test
    fun onlyWhomTheDeviceRefusesIsBlocked() {
        val d = Device(refuses = setOf(ANN))
        val vm = vm(d)
        vm.look(listOf(ANN, "urn:ben", ""))
        assertEquals(setOf(ANN), vm.blocked.value)
        assertEquals(listOf("everybody", "refuses $ANN", "refuses urn:ben"), d.calls, "no list on this server, so each by themselves")
        vm.look(listOf(ANN, "urn:ben"))
        assertEquals(3, d.calls.size, "a row that comes up again asks nothing: its answer still stands")
        vm.look(listOf("urn:cy"))
        assertEquals("refuses urn:cy", d.calls.last())
        assertEquals(1, d.calls.count { it == "everybody" }, "a list that isn't there is not asked for again")
    }

    /** One read for everybody. It says who is blocked before anybody is drawn, so a member not known yet is told apart from "nobody is blocked". */
    @Test
    fun theDevicesListAnswersForEverybodyAtOnce() {
        val d = Device(refuses = setOf(ANN)).apply { hasList = true }
        val vm = vm(d)
        vm.look(emptyList())
        assertEquals(setOf(ANN), vm.blocked.value)
        vm.look(listOf(ANN, "urn:ben"))
        assertEquals(listOf("everybody"), d.calls)
    }

    /** The page that lists them: read when it opens, after every unblock, and not at all where the server has no list. */
    // csd-case: CSD-152 peers.kind=listed
    // csd-case: CSD-152 peers.kind=not_mounted
    // csd-case: CSD-152 peers.kind=refused
    @Test
    fun thePageOfTheBlockedFollowsTheDevicesList() {
        val d = Device(refuses = setOf(ANN), answer = { BlockAnswer(refused = false) }).apply { hasList = true }
        val vm = vm(d)
        vm.openList()
        assertEquals(BlockedList.Loaded(listOf(BlockedPerson(ANN))), vm.everybody.value)
        vm.ask(ANN, "Ann", lifting = true); vm.act()
        assertEquals(BlockedList.Loaded(emptyList()), vm.everybody.value)
        d.peersFail = true; vm.openList()
        assertIs<BlockedList.Failed>(vm.everybody.value)
        val older = vm(Device(refuses = setOf(ANN)))
        older.openList()
        assertEquals(BlockedList.NotServed, older.everybody.value)
        vm.clearSessionState()
        assertEquals(BlockedList.NotAsked, vm.everybody.value)
    }

    /** 503 is never "nobody is blocked": the last list stays, and of the others it can't be told now. */
    @Test
    fun aListThatCantBeReadBlocksAsBeforeAndSaysThatItCantTell() {
        val d = Device(refuses = setOf(ANN), answer = { BlockAnswer(refused = true) }).apply { hasList = true }
        val vm = vm(d)
        d.peersFail = true; vm.look(listOf("urn:ben"))
        assertTrue(vm.blocked.value.isEmpty() && BlockPersonViewModel.EVERYBODY in vm.unread.value && "urn:ben" in vm.unread.value)
        d.peersFail = false; vm.look(listOf("urn:ben"))
        assertEquals(setOf(ANN) to emptySet<String>(), vm.blocked.value to vm.unread.value)
        d.peersFail = true
        vm.ask("urn:cy", null); vm.act()
        assertEquals(setOf(ANN, "urn:cy"), vm.blocked.value)
        assertTrue(BlockPersonViewModel.EVERYBODY in vm.unread.value)
    }

    @Test
    fun openingThePanelSendsNothingAndNamesTheGroupsBothAreIn() {
        val d = Device(rooms = listOf(room("g", "Garden", "me", ANN, "urn:cy"), room("two", "Two of us", "me", ANN), room("h", "Hikers", "me", "urn:cy", "urn:di")))
        val vm = vm(d)
        vm.ask(ANN, "Ann")
        assertEquals(BlockPanel(ANN, "Ann", lifting = false, BlockStage.Explained, together = listOf("Garden")), vm.panel.value)
        assertEquals(listOf("rooms"), d.calls)
        vm.close()
        assertNull(vm.panel.value)
    }

    // csd-case: CSD-152 block=done
    // csd-case: CSD-152 result=blocked
    @Test
    fun whatCameOfABlockIsSaidFromTheDevicesAnswer() {
        val d = Device(rooms = listOf(room("g", "Garden", "me", ANN, "urn:cy"), room("n", "Nameless to us", "me", "room-x", "urn:cy")), answer = {
            BlockAnswer(true, leftRooms = listOf("pair"), stillTogether = listOf("g", "n", "unknown-here"), heldInvitations = listOf(HeldInvitation("p")))
        })
        val vm = vm(d)
        vm.ask(ANN, "Ann"); vm.act()
        assertEquals(1, d.calls.count { it == "block $ANN" })
        assertEquals("refuses $ANN", d.calls.last(), "and the device is asked once more after it")
        assertEquals(
            BlockStage.Blocked(leftChat = true, notLeft = false, notLeftReason = null, together = listOf("Garden", "Nameless to us"), invitationsLeft = true),
            vm.panel.value?.stage,
        )
        assertEquals(setOf(ANN), vm.blocked.value)
        assertEquals(1, changed)
        vm.act()
        assertEquals(1, d.calls.count { it == "block $ANN" }, "the panel that says what came of it blocks nobody again")
    }

    /** `rooms_not_left` is a chat of two that could not be left, and never a larger group. */
    @Test
    fun aChatThatCouldNotBeLeftIsToldApartFromTheGroups() {
        val d = Device(rooms = listOf(room("g", "Garden", "me", ANN, "urn:cy")), answer = {
            BlockAnswer(true, roomsNotLeft = listOf(RoomNotLeft("pair", "community.undecided")))
        })
        val vm = vm(d)
        vm.ask(ANN, null); vm.act()
        val b = assertIs<BlockStage.Blocked>(vm.panel.value?.stage)
        assertEquals(Triple(false, true, "community.undecided"), Triple(b.leftChat, b.notLeft, b.notLeftReason))
        assertEquals(listOf("Garden"), b.together, "a server that names no larger rooms: the rooms' own rows do")
    }

    // csd-case: CSD-152 block=refused
    // csd-case: CSD-152 block=failed
    // csd-case: CSD-152 result=refused
    // csd-case: CSD-152 result=failed
    @Test
    fun aNoAndNoAnswerAreTwoThingsAndNeitherIsABlock() {
        val no = vm(Device(answer = { throw NodeRefusal("peer.block_self", "x", 400) }))
        no.ask(ANN, "Ann"); no.act()
        assertEquals(BlockStage.Refused("peer.block_self"), no.panel.value?.stage)
        assertTrue(no.blocked.value.isEmpty())
        assertEquals(0, changed)
        val lost = vm(Device(answer = { throw NodeRefusal(null, null, 502) }))
        lost.ask(ANN, "Ann"); lost.act()
        assertEquals(BlockStage.NotKnown, lost.panel.value?.stage)
        val mark = vm(Device(answer = { null }))
        mark.ask(ANN, "Ann"); mark.act()
        assertEquals(BlockStage.NotKnown, mark.panel.value?.stage, "an answer that doesn't say that they are refused is no block")
    }

    // csd-case: CSD-152 unblock=done
    // csd-case: CSD-152 unblock=refused
    // csd-case: CSD-152 unblock=failed
    // csd-case: CSD-152 result=unblocked
    @Test
    fun unblockingLiftsItAndABlockThatStandsIsNeverSaidToBeGone() {
        assertEquals(PeerTrustState.UNKNOWN, UNBLOCK_WORD, "nothing is said of a person that this person didn't choose")
        val d = Device(refuses = setOf(ANN), answer = { BlockAnswer(refused = false) })
        val vm = vm(d)
        vm.look(listOf(ANN)); vm.ask(ANN, "Ann")
        assertTrue(vm.panel.value!!.lifting)
        vm.act()
        assertEquals(BlockStage.Unblocked, vm.panel.value?.stage)
        assertTrue(vm.blocked.value.isEmpty())
        d.answer = { BlockAnswer(refused = true) }
        d.refuses = setOf(ANN)
        vm.close(); vm.ask(ANN, "Ann", lifting = true); vm.act()
        assertEquals(BlockStage.Refused(null), vm.panel.value?.stage)
        assertEquals(setOf(ANN), vm.blocked.value)
        d.answer = { throw NodeRefusal(null, null, 502) }
        vm.close(); vm.ask(ANN, "Ann"); vm.act()
        assertEquals(BlockStage.NotKnown, vm.panel.value?.stage)
        assertEquals(setOf(ANN), vm.blocked.value, "no answer: whoever was blocked is, until the device says otherwise")
    }

    /** A slow device brings no hidden message up. */
    // csd-case: CSD-152 peers=failed
    @Test
    fun aReadThatFailsKeepsWhoIsBlockedAndASignOutForgetsThem() {
        val d = Device(refuses = setOf(ANN))
        val vm = vm(d)
        vm.look(listOf(ANN)); d.peersFail = true
        vm.look(listOf(ANN, "urn:ben"))
        assertEquals(setOf(ANN), vm.blocked.value)
        assertEquals(setOf("urn:ben"), vm.unread.value, "no answer for them: not known, and not \"not blocked\"")
        d.peersFail = false; vm.look(listOf("urn:ben"))
        assertTrue(vm.unread.value.isEmpty())
        vm.clearSessionState()
        assertTrue(vm.blocked.value.isEmpty())
    }
}
