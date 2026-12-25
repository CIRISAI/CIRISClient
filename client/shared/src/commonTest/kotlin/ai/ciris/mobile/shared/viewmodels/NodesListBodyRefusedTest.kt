package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.NodeProfile
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class NodesListBodyRefusedTest {
    @Test
    fun aRefusedOwnedNodesReadIsUnverifiedNotAPlainList() {
        val refused = OwnedNodesRead.Refused(NodeRefusal("auth.loopback_only", null, 403))
        assertEquals(NodesListBody.LIST_UNVERIFIED, nodesListBody(refused, emptyList()))
    }

    @Test
    fun aThrownRefusalWithAnIdIsRefusedAndAPlainErrorIsFailed() {
        assertIs<OwnedNodesRead.Refused>(ownedNodesReadFailed(NodeRefusal("auth.loopback_only", null, 403)))
        assertIs<OwnedNodesRead.Failed>(ownedNodesReadFailed(RuntimeException("reset")))
        assertIs<OwnedNodesRead.Failed>(ownedNodesReadFailed(NodeRefusal(null, null, 500)))
    }

    // csd-case: CSD-035 owned.answer=refused
    @Test
    fun theNodesPageKeepsTheDevicesNoAsANoAndItsRowsUnverified() {
        val read = assertIs<OwnedNodesRead.Refused>(switcherReadFailed(NodeRefusal("auth.loopback_only", null, 403)))
        assertEquals("auth.loopback_only", read.refusal.reasonId)
        assertEquals(NodesListBody.LIST_UNVERIFIED, nodesListBody(read, listOf(NodeProfile(id = "local", name = "This device", baseUrl = "http://127.0.0.1:4243", isLocal = true))))
    }

    @Test
    fun aBare404IsAReadThatFailedBecauseEveryDeviceServesTheRoute() {
        val read = assertIs<OwnedNodesRead.Failed>(switcherReadFailed(NodeRefusal(null, null, 404)))
        assertIs<ReadFailure.Failed>(read.failure)
        assertIs<OwnedNodesRead.Failed>(switcherReadFailed(RuntimeException("reset")))
    }

    @Test
    fun loadingWithNoProfilesIsLoadingNotEmpty() {
        assertEquals(NodesListBody.LOADING, nodesListBody(OwnedNodesRead.Loading, emptyList()))
    }
}
