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
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val NODE_URL = "http://node.invalid:4243"

/** A node that answers 401 `auth.owner_gate.missing_bearer` until [signedIn], and counts every list read. */
private class OwnerGatedNode : ContactsApi {
    var signedIn = false
    var listReads = 0
    override suspend fun listContacts(nodeUrl: String): ContactListResponse {
        listReads++
        if (!signedIn) throw NodeRefusal("auth.owner_gate.missing_bearer", "missing bearer session token", 401)
        return ContactListResponse(contacts = listOf(Contact(keyId = "person-1")))
    }
    override suspend fun listPeers() = FederationPeerListResponse()
    override suspend fun addContact(nodeUrl: String, keyId: String): AddContactResponse = throw NodeRefusal(null, null, 0)
    override suspend fun contactCode(nodeUrl: String, nodes: String?): ContactCodeResponse = throw NodeRefusal(null, null, 0)
    override suspend fun announceThisDevice(nodeUrl: String): AnnounceOwnershipResponse = throw NodeRefusal(null, null, 0)
}

/**
 * CIRISClient#554: the app builds this model at startup, before the owner has a session. A read then is refused
 * (401, no bearer), and that refusal was what Contacts drew right after the first run. Nothing is read until the
 * screen opens or a session arrives (CSD-005: the screen asks when it opens, so `idle` lasts until then).
 */
class ContactsReadBeforeSessionTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private fun vm(node: OwnerGatedNode) =
        ContactsViewModel(CIRISApiClient(baseUrl = NODE_URL), { NODE_URL }, node).also { made += it }

    @Test
    fun building_the_model_reads_nothing() {
        val node = OwnerGatedNode()
        val vm = vm(node)
        assertEquals(0, node.listReads, "the model is built before any session; a read now is refused")
        assertEquals(ContactsRead.NotAsked, vm.listRead.value)
        assertNull(vm.error.value)
    }

    @Test
    fun the_apps_first_node_announcement_reads_nothing_either() {
        val node = OwnerGatedNode()
        val vm = vm(node)
        vm.nodeChanged()
        assertEquals(0, node.listReads, "nodeChanged at first composition is before the session")
        assertEquals(ContactsRead.NotAsked, vm.listRead.value)
    }

    @Test
    fun the_session_arriving_is_the_first_read() {
        val node = OwnerGatedNode()
        val vm = vm(node)
        node.signedIn = true
        vm.sessionStarted()
        assertEquals(1, node.listReads)
        assertEquals(ContactsRead.Answered, vm.listRead.value)
        assertEquals(listOf("person-1"), vm.contacts.value.map { it.keyId })
        // The screen's own read on entry is the same read again, and a node switch after it reads too.
        vm.nodeChanged()
        assertEquals(1, node.listReads, "the same node: no second read")
    }

    @Test
    fun a_refusal_is_cleared_by_the_next_read_that_answers() {
        val node = OwnerGatedNode()
        val vm = vm(node)
        vm.load()
        assertEquals("auth.owner_gate.missing_bearer", (vm.listRead.value as ContactsRead.Refused).refusal.reasonId)
        node.signedIn = true
        vm.sessionStarted()
        assertEquals(ContactsRead.Answered, vm.listRead.value, "the 401 does not stay drawn once a read answers")
        assertNull(vm.error.value)
    }
}
