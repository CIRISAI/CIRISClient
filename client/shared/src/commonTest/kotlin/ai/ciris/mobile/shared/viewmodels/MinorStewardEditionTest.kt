package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.capability.NodeEdition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The minor's steward request on 0.6: the device-delegation routes answer 501 on edition 2, so
 * nothing is sent, the account stays paused, and nothing self-claims. Edition 1 is the control.
 */
class MinorStewardEditionTest {
    private var saved = ""
    private val made = mutableListOf<SetupViewModel>()

    @BeforeTest fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        saved = CIRISApiClient.LOCAL_NODE_URL
        // Port 1: nothing listens. A request that WAS sent fails; one that was not never fails.
        CIRISApiClient.setLocalNodeUrl("http://127.0.0.1:1")
    }

    @AfterTest fun tearDown() {
        made.forEach { it.resetState() }
        stopViewModels(made)
        CIRISApiClient.setLocalNodeUrl(saved)
        Dispatchers.resetMain()
    }

    private fun vm(edition: NodeEdition) =
        SetupViewModel(CIRISApiClient("http://127.0.0.1:1", null), hasAgent = false, nodeEditionProvider = { edition })
            .also { made += it }

    private suspend fun SetupViewModel.settled(): MinorStewardshipState = withContext(Dispatchers.Default) {
        withTimeout(15_000) { state.first { !it.minorStewardship.inProgress && (it.minorStewardship.notAvailableHere || it.minorStewardship.editionUnread || it.minorStewardship.error != null || it.minorStewardship.requested) } }
            .minorStewardship
    }

    @Test
    fun edition1TriesTheRequestAndFailsAtTheDeadPortWhichProvesItWasSent() = runBlocking<Unit> {
        val vm = vm(NodeEdition.EDITION_1)
        vm.requestMinorSteward()
        val s = vm.settled()
        assertFalse(s.notAvailableHere)
        assertNotNull(s.error, "the control: the 0.5 path went out and could not be answered")
        assertTrue(s.error!!.startsWith("Couldn't create your stewardship request"))
    }

    @Test
    fun edition2SendsNothingSaysSoAndNeverClaims() = runBlocking<Unit> {
        val vm = vm(NodeEdition.EDITION_2)
        vm.requestMinorSteward()
        val s = vm.settled()
        assertTrue(s.notAvailableHere)
        assertNull(s.error, "not an error")
        assertFalse(s.requested)
        assertFalse(s.stewardAccepted, "the account stays paused")
        assertFalse(vm.state.value.ownershipClaim.claimed, "never a self-claim")
    }

    @Test
    fun anUnreadableEditionSendsNothingEitherWithoutClaimingItIsUnavailable() = runBlocking<Unit> {
        val vm = vm(NodeEdition.UNKNOWN)
        vm.requestMinorSteward()
        val s = vm.settled()
        assertFalse(s.notAvailableHere)
        assertTrue(s.editionUnread, "its own state, drawn by its own line")
        assertNull(s.error)
        assertFalse(s.requested)
    }

    @Test
    fun anUnreadableEditionIsReadAgainOnTryAgainAndThenSends() = runBlocking<Unit> {
        var edition = NodeEdition.UNKNOWN
        val vm = SetupViewModel(CIRISApiClient("http://127.0.0.1:1", null), hasAgent = false, nodeEditionProvider = { edition })
            .also { made += it }
        vm.requestMinorSteward()
        assertTrue(vm.settled().editionUnread)
        edition = NodeEdition.EDITION_1
        vm.requestMinorSteward()
        val s = withContext(Dispatchers.Default) {
            withTimeout(15_000) { vm.state.first { it.minorStewardship.error != null } }
        }.minorStewardship
        assertFalse(s.editionUnread, "the unread line is gone once the edition reads")
        assertTrue(s.error!!.startsWith("Couldn't create your stewardship request"), "and the 0.5 request went out")
    }
}
