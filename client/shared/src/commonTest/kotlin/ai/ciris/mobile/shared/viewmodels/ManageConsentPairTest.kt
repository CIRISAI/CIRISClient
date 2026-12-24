package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ConsentWithdrawApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.PeeringApi
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.federation.OwnedNodeDto
import ai.ciris.mobile.shared.models.federation.OwnedNodesDto
import ai.ciris.mobile.shared.models.federation.PeeringRequest
import ai.ciris.mobile.shared.models.federation.PeeringResponse
import ai.ciris.mobile.shared.models.federation.RemoveContactResponse
import ai.ciris.mobile.shared.models.federation.RevokeGrantResponse
import ai.ciris.mobile.shared.models.federation.SignedKeyRecord
import ai.ciris.mobile.shared.ui.screens.ReadFailure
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val B_KEY = "urn:ietf:params:oauth:ckt:sha-256:AbCdEfGhIjKlMnOpQrStUvWxYz0123456789abcdefg"

/** A device that answers what the test says, and counts what it was asked. */
private class PairDevice : PeeringApi, ConsentWithdrawApi {
    var devices: suspend () -> List<OwnedNodeDto> = { listOf(OwnedNodeDto("key-a", isSelf = true), OwnedNodeDto(B_KEY, label = "Kitchen tablet")) }
    var says: NodeEdition = NodeEdition.EDITION_1
    var keyRecord: suspend (url: String) -> SignedKeyRecord = { SignedKeyRecord(keyId = "key-of-$it") }
    var grant: suspend (call: Int) -> PeeringResponse = { PeeringResponse(grantAttestationId = "grant-$it") }
    var asked = 0
    val sent = mutableListOf<String>()

    override suspend fun ownedNodes(): OwnedNodesDto { asked += 1; return OwnedNodesDto(owner = "me", nodes = devices()) }
    override suspend fun edition(nodeUrl: String) = says
    override suspend fun selfKeyRecord(nodeUrl: String, token: String?): SignedKeyRecord = keyRecord(nodeUrl)
    override suspend fun peer(nodeUrl: String, token: String?, request: PeeringRequest): PeeringResponse { sent += nodeUrl; return grant(sent.size) }
    override suspend fun removeContact(nodeUrl: String, keyId: String): RemoveContactResponse = throw UnsupportedOperationException()
    var revokeWaits: CompletableDeferred<Unit>? = null
    override suspend fun revokeGrant(nodeUrl: String, attestationId: String, token: String?): RevokeGrantResponse {
        revokeWaits?.await()
        return RevokeGrantResponse(attestationId, withdraws = "w-$attestationId")
    }
}

/**
 * **What Manage consent holds of the person's two devices** (CSD-053, CIRISClient#727): the read of the pair in its own
 * states, one visit at a time, and a set-up that says what was sent.
 */
class ManageConsentPairTest {
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private val device = PairDevice()
    private fun vm(initial: ConsentObjectsState = ConsentObjectsState()) =
        ConsentObjectsViewModel(CIRISApiClient(baseUrl = "http://127.0.0.1:9"), withdraw = device, peering = device, initialState = initial).also { made += it }

    @Test
    // csd-case: CSD-053 nodes=failed
    fun aReadThatFailedIsNotAnAnswerThatNamedOneDevice() {
        device.devices = { throw NodeRefusal(null, null, 404) }
        val vm = vm()
        val read = assertIs<NodesRead.Failed>(vm.state.value.nodes)
        assertIs<ReadFailure.Failed>(read.failure, "every device serves this read, so a 404 is a failure and not \"it isn't here\"")
        assertFalse(vm.state.value.offersSetup)

        device.devices = { listOf(OwnedNodeDto("key-a", isSelf = true)) }
        vm.refresh()
        assertEquals(NodesRead.Answered, vm.state.value.nodes, "Refresh asks again")
        assertNull(vm.state.value.nodeB, "and only now is it known that there is one device")
    }

    @Test
    fun whileTheReadIsOutNothingOfTheLastAnswerIsHeld() {
        val vm = vm()
        assertEquals("Kitchen tablet", vm.state.value.nodeB?.name)
        val gate = CompletableDeferred<Unit>()
        device.devices = { gate.await(); listOf(OwnedNodeDto("key-a", isSelf = true), OwnedNodeDto(B_KEY)) }
        val before = device.asked
        vm.refresh()
        assertEquals(NodesRead.Pending, vm.state.value.nodes)
        assertNull(vm.state.value.nodeA)
        assertNull(vm.state.value.nodeB)
        assertNull(vm.state.value.edition)
        vm.refresh()
        assertEquals(before + 1, device.asked, "a second press while it is out asks nothing")
        gate.complete(Unit)
        assertEquals(NodesRead.Answered, vm.state.value.nodes)
    }

    /** CIRISClient#701. Opened twice: the second visit starts empty, asks anew, and the first visit's answer can't land in it. */
    @Test
    fun everyOpeningIsAVisitOfItsOwn() {
        val vm = vm()
        val first = CompletableDeferred<List<OwnedNodeDto>>()
        device.devices = { first.await() }
        vm.enter()
        val second = CompletableDeferred<List<OwnedNodeDto>>()
        device.devices = { second.await() }
        vm.enter()
        first.complete(listOf(OwnedNodeDto("key-a", isSelf = true), OwnedNodeDto("old", label = "Sold phone")))
        assertEquals(NodesRead.Pending, vm.state.value.nodes, "the answer to the visit before is not this visit's")
        assertNull(vm.state.value.nodeB)
        second.complete(listOf(OwnedNodeDto("key-a", isSelf = true), OwnedNodeDto("new", label = "New phone")))
        assertEquals("New phone", vm.state.value.nodeB?.name)
    }

    @Test
    fun whatARevokeCameToIsSaidInItsVisitAndTheNamedGrantOutlivesIt() {
        val vm = vm()
        vm.runBilateralPeering()
        assertEquals("mobile.manage_consent_msg_ratified", vm.state.value.message)
        vm.enter()
        assertNull(vm.state.value.message, "a new visit starts without the last one's lines")
        assertTrue(vm.state.value.isRatified, "the device lists no grants, so what this session was told is kept")
        assertTrue(vm.state.value.canRevoke)
        vm.revokeAToB()
        assertEquals("w-grant-1", vm.state.value.withdrawnBy)
        vm.enter()
        assertNull(vm.state.value.withdrawnBy)
        assertFalse(vm.state.value.canRevoke)
    }

    // csd-case: CSD-053 edition=ok
    // csd-case: CSD-053 edition=failed
    @Test
    fun onlyADeviceThatLinksTwoDevicesThisWayIsAskedTo() {
        for (edition in listOf(NodeEdition.EDITION_2, NodeEdition.UNKNOWN)) {
            device.says = edition
            var read = 0
            device.keyRecord = { read += 1; SignedKeyRecord(keyId = it) }
            val vm = vm()
            assertEquals(edition, vm.state.value.edition)
            assertFalse(vm.state.value.offersSetup, "$edition")
            vm.runBilateralPeering()
            assertEquals(0, read + device.sent.size, "$edition: nothing goes out")
            assertFalse(vm.state.value.isRunning)
        }
        device.says = NodeEdition.EDITION_1
        assertTrue(vm().state.value.canRun)
    }

    @Test
    // csd-case: CSD-053 setup=failed
    // csd-case: CSD-053 setup_result=failed
    fun aSetUpThatEndedAtAKeyRecordSaysThatNothingWasSent() {
        // The other device has no address in the answer, so its record is the read that fails today; a refusal is no different.
        for (why in listOf<Exception>(IllegalStateException("no host"), NodeRefusal("federation.no", "no", 403))) {
            device.keyRecord = { url -> if (url.isEmpty()) throw why else SignedKeyRecord(keyId = url) }
            val vm = vm()
            val reads = device.asked
            vm.runBilateralPeering()
            val s = vm.state.value
            assertEquals("mobile.manage_consent_msg_nothing_sent", s.error, "$why")
            assertNull(s.message)
            assertEquals(emptyList(), device.sent)
            assertEquals(GrantDirectionState.IDLE to GrantDirectionState.IDLE, s.aToB to s.bToA, "no direction failed: none was asked for")
            assertFalse(s.isRunning)
            assertTrue(device.asked > reads, "and the pair is read again")
        }
    }

    @Test
    fun aGrantNarrowerThanAskedNamesTheKindsThatLanded() {
        device.grant = { PeeringResponse(grantAttestationId = "g$it", attestationPrefixes = if (it == 1) listOf("capacity:") else listOf("health:")) }
        val vm = vm()
        vm.runBilateralPeering()
        assertEquals(listOf("capacity:"), vm.state.value.aToBOnly)
        assertNull(vm.state.value.bToAOnly, "all that was asked for landed")

        assertNull(PeeringResponse(grantAttestationId = "g").narrowerThan(listOf("trace:")), "an answer that names no kinds says nothing about them")
    }

    @Test
    fun theLineAboutBothDirectionsIsMadeOfWords() {
        device.grant = { if (it == 1) PeeringResponse(grantAttestationId = "g1") else throw NodeRefusal("federation.no", "no", 403) }
        val vm = vm()
        vm.runBilateralPeering()
        assertEquals("mobile.manage_consent_msg_partial", vm.state.value.message)
        assertEquals(mapOf("a" to "mobile.manage_consent_granted", "b" to "mobile.manage_consent_failed"), vm.state.value.messageParams)
    }

    @Test
    fun aRefusedSecondSetUpTakesNoGrantAway() {
        val vm = vm()
        vm.runBilateralPeering()
        device.grant = { throw NodeRefusal("federation.no", "no", 403) }
        vm.runBilateralPeering()
        val s = vm.state.value
        assertEquals("grant-1", s.aToBGrantId, "the grant from before still stands, and can still be withdrawn")
        assertEquals(GrantDirectionState.GRANTED, s.aToB)
        assertEquals("mobile.manage_consent_msg_partial", s.message)
    }

    /** The answer of a revoke clears the grant's name, so a set-up that ran beside it could lose the name of its new grant. */
    @Test
    fun oneChangeAtATime() {
        val vm = vm(ConsentObjectsState(aToB = GrantDirectionState.GRANTED, bToA = GrantDirectionState.GRANTED, aToBGrantId = "grant-old"))
        val out = CompletableDeferred<Unit>()
        device.revokeWaits = out
        vm.revokeAToB()
        assertTrue(vm.state.value.isRevoking)
        assertTrue(vm.state.value.offersSetup, "it stays on the page, and is off")
        assertFalse(vm.state.value.canRun)
        vm.runBilateralPeering()
        assertEquals(emptyList(), device.sent)
        out.complete(Unit)
        assertTrue(vm.state.value.canRun)
        assertEquals("w-grant-old", vm.state.value.withdrawnBy)
    }

    @Test
    fun theOtherDeviceIsCalledByTheNameItsOwnerGaveIt() {
        assertEquals("Kitchen tablet", vm().state.value.nodeB?.name)
        device.devices = { listOf(OwnedNodeDto("key-a", isSelf = true), OwnedNodeDto(B_KEY, label = " ")) }
        val b = vm().state.value.nodeB
        assertEquals("AbCdEfGh…defg", b?.name, "without a name its key, cut short")
        assertEquals(B_KEY, b?.pinnedKeyId)
    }
}
