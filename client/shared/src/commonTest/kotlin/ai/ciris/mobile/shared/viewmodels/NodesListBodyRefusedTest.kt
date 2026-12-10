package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.NodeProfile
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

    @Test
    fun manageNodesStoresARefusedReadAsFailedSoItsUnverifiedNoteDraws() {
        val read = switcherReadFailed(NodeRefusal("auth.loopback_only", null, 403))
        assertIs<OwnedNodesRead.Failed>(read)
        assertEquals(NodesListBody.LIST_UNVERIFIED, nodesListBody(read, listOf(NodeProfile(id = "local", name = "This device", baseUrl = "http://127.0.0.1:4243", isLocal = true))))
    }

    @Test
    fun loadingWithNoProfilesIsLoadingNotEmpty() {
        assertEquals(NodesListBody.LOADING, nodesListBody(OwnedNodesRead.Loading, emptyList()))
    }
}
