package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ContactsApi
import ai.ciris.mobile.shared.models.federation.AddContactResponse
import ai.ciris.mobile.shared.models.federation.AnnounceOwnershipResponse
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.models.federation.ContactCodeResponse
import ai.ciris.mobile.shared.models.federation.ContactListResponse
import ai.ciris.mobile.shared.models.federation.FederationPeerListResponse
import ai.ciris.mobile.shared.models.federation.mergeContactsByKey
import ai.ciris.mobile.shared.ui.screens.AddResult
import ai.ciris.mobile.shared.ui.screens.PeopleTags
import ai.ciris.mobile.shared.ui.screens.addResultOf
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import ai.ciris.mobile.shared.ui.screens.ContactPress
import ai.ciris.mobile.shared.ui.screens.contactPress
import kotlinx.serialization.json.Json
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val NODE_URL = "http://node.invalid:4243"
private const val DEVICE = "urn:ciris:ckt:sha-256:DDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDD"
private const val PERSON = "urn:ciris:ckt:sha-256:PPPPPPPPPPPPPPPPPPPPPPPPPPPPPPPPPPPPPPPPPPP"

/** A node whose add answers what the test gives it, and whose list is whatever the test sets. */
private class AnsweringNode(val answer: AddContactResponse) : ContactsApi {
    var contacts: List<Contact> = emptyList()
    var listReads = 0

    override suspend fun listContacts(nodeUrl: String): ContactListResponse {
        listReads += 1
        return ContactListResponse(contacts = contacts, total = contacts.size)
    }
    override suspend fun listPeers() = FederationPeerListResponse()
    override suspend fun addContact(nodeUrl: String, keyId: String) = answer
    override suspend fun contactCode(nodeUrl: String, nodes: String?) = ContactCodeResponse(keyId = "me", code = "x", qrPayload = "x")
    override suspend fun announceThisDevice(nodeUrl: String) = AnnounceOwnershipResponse(announceOwnership = true)
}

/**
 * **A device's code pasted into People's add is answered 200 `kind: node`: the card says
 * it is a device's code, publishes no contact and offers no chat** (CSD-005 §2.1, §3.1).
 * The node did record the device, so the list is read again and the row is drawn as a device.
 */
class ContactDeviceCodeTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val made = mutableListOf<ViewModel>()
    private val json = Json { ignoreUnknownKeys = true }
    @BeforeTest fun setup() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private fun vm(node: AnsweringNode) = ContactsViewModel(
        CIRISApiClient(baseUrl = NODE_URL), { NODE_URL }, node,
        pendingWait = { },
    ).also { made += it; it.load() }

    private fun wire(kind: String, freshlyAdded: Boolean = true) = json.decodeFromString(
        AddContactResponse.serializer(),
        """{"key_id":"$DEVICE","kind":"$kind","nodes":[{"node":"$DEVICE","dial_hints":1}],"contact":true,"freshly_added":$freshlyAdded}""",
    )

    // csd-case: CSD-005 add=done:node
    // csd-case: CSD-005 add_result=device_code
    @Test
    fun aDeviceCodeIsAnsweredAsADeviceAndPublishesNoContact() {
        val node = AnsweringNode(wire("node"))
        val vm = vm(node)
        val readsBefore = node.listReads
        vm.addContact("CIRIS-V4-A-DEVICE-CODE")
        assertEquals(AddContactOutcome.DEVICE_CODE, vm.addOutcome.value)
        assertNull(vm.justAdded.value, "there is no person, so nothing offers a chat")
        assertNull(vm.addRefusalReasonId.value, "the node answered 200: this is not a refusal")
        assertFalse(vm.addNotKnown.value)
        assertTrue(node.listReads > readsBefore, "the node recorded the device, so the list is read again")
        // The card's line is an answer's line, never the refusal's or the no-answer's.
        assertEquals(
            AddResult.ANSWERED,
            addResultOf(notKnown = vm.addNotKnown.value, refused = vm.addRefusalReasonId.value != null, answered = vm.addOutcome.value != null),
        )
    }

    // csd-case: CSD-005 add=done:node
    // csd-case: CSD-005 add_result=device_code
    @Test
    fun aDeviceCodeAlreadyRecordedIsStillADeviceCodeAndNeverAlready() {
        val vm = vm(AnsweringNode(wire("node", freshlyAdded = false)))
        vm.addContact("CIRIS-V4-A-DEVICE-CODE")
        assertEquals(AddContactOutcome.DEVICE_CODE, vm.addOutcome.value)
        assertNull(vm.justAdded.value)
    }

    // csd-case: CSD-005 add=done:user
    // csd-case: CSD-005 add_result=answered
    @Test
    fun aPersonsCodeIsStillAddedWithAChatToOpen() {
        val vm = vm(AnsweringNode(wire("user").copy(keyId = PERSON)))
        vm.addContact("CIRIS-V4-A-PERSON-CODE")
        assertEquals(AddContactOutcome.ADDED, vm.addOutcome.value)
        assertEquals(PERSON, assertNotNull(vm.justAdded.value).keyId)
    }

    // csd-case: CSD-005 contacts=ok
    @Test
    fun aRowOfOnlyNodeRecordsIsADeviceAndARowWithAUserRecordIsAPerson() {
        assertTrue(Contact(DEVICE, kind = "node").deviceOnly)
        assertFalse(Contact(PERSON, kind = "user").deviceOnly)
        assertFalse(Contact(PERSON).deviceOnly, "a row with no kind says nothing about being a device")
        // A person reached on two nodes, one record of each kind, is a person.
        val folded = mergeContactsByKey(listOf(Contact(PERSON, kind = "user", node = "a"), Contact(PERSON, kind = "node", node = "b")))
        assertFalse(folded.single().deviceOnly)
        val twoDevices = mergeContactsByKey(listOf(Contact(DEVICE, kind = "node", node = "a"), Contact(DEVICE, kind = "node", node = "b")))
        assertTrue(twoDevices.single().deviceOnly)
    }

    @Test
    fun theDeviceLinesHaveTheirOwnTags() {
        assertEquals("txt_contacts_add_device_code", PeopleTags.ADD_DEVICE_CODE)
        assertEquals("txt_contacts_device.$DEVICE", PeopleTags.device(DEVICE))
    }

    /**
     * CSD-005: pressing a contact's row does what its chip does. A row with an invitation
     * waiting opens the accept sheet (opening the chat would accept it), never nothing.
     */
    @Test
    fun pressingARowDoesWhatItsChipDoes() {
        assertEquals(ContactPress.ACCEPT_INVITATION, contactPress(invited = true, deviceOnly = false))
        assertEquals(ContactPress.OPEN_CHAT, contactPress(invited = false, deviceOnly = false))
        assertEquals(ContactPress.NOTHING, contactPress(invited = false, deviceOnly = true))
        assertEquals(ContactPress.NOTHING, contactPress(invited = true, deviceOnly = true))
    }
}
