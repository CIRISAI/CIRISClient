package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.federation.BlockAnswer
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
        override suspend fun refuses(person: String): Boolean {
            calls += "refuses $person"
            if (peersFail) throw NodeRefusal(null, null, 503)
            return person in refuses
        }
        override suspend fun rooms(): List<CommunityRoom> { calls += "rooms"; return rooms }
        override suspend fun block(person: String): PeerTrustAnswer {
            calls += "block $person"
            return PeerTrustAnswer(peer(person, true), block = answer())
        }
        override suspend fun unblock(person: String): PeerTrustAnswer {
            calls += "unblock $person"
            return PeerTrustAnswer(peer(person, false), labelKept = false, block = answer())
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
        assertEquals(listOf("refuses $ANN", "refuses urn:ben"), d.calls)
        d.refuses = emptySet()
        vm.look(listOf(ANN))
        assertTrue(vm.blocked.value.isEmpty(), "a later answer counts")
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
        vm.look(listOf(ANN)); vm.close(); vm.ask(ANN, "Ann"); vm.act()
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
        vm.look(listOf(ANN)); d.peersFail = true; vm.look(listOf(ANN))
        assertEquals(setOf(ANN), vm.blocked.value)
        vm.clearSessionState()
        assertTrue(vm.blocked.value.isEmpty())
    }
}
