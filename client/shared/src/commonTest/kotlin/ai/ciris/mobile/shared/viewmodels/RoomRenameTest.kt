package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ChatApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.chat.ChatCommunity
import ai.ciris.mobile.shared.models.chat.ChatTranscript
import ai.ciris.mobile.shared.models.chat.RoomRosterRead
import ai.ciris.mobile.shared.models.chat.SendChatMessageResult
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * What this person calls a room (CIRISClient#380): `PUT /v1/communities/{id}/name`, the reader's own label,
 * offered only where the room's own row carries `label` and never for a two-person chat.
 */
class RoomRenameTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private class Chat : ChatApi {
        override suspend fun find(nodeUrl: String, contactKeyId: String) = foundBy { open(nodeUrl, contactKeyId) }
        override suspend fun open(nodeUrl: String, contactKeyId: String) = ChatCommunity(communityId = "pair", memberKeyIds = listOf("me", contactKeyId))
        override suspend fun transcript(nodeUrl: String, communityId: String) = ChatTranscript(communityId = communityId, messages = emptyList(), total = 0, ready = true)
        override suspend fun send(nodeUrl: String, communityId: String, body: String) = SendChatMessageResult(attestationId = "a", communityId = communityId)
    }

    private var row = CommunityRoom(communityId = "room-1", name = "Allotment", memberCount = 3, labelServed = true)
    private val labels = mutableListOf<Triple<String, String, String?>>()
    private var refusal: Exception? = null

    private fun vm() = UserChatViewModel(
        CIRISApiClient(baseUrl = "http://agent.invalid:8080"), { "http://node.invalid:4243" }, Chat(),
        edition = { NodeEdition.EDITION_2 },
        roomRow = { _, _ -> row },
        contactNames = { emptyMap() },
        labelRoom = { node, id, name ->
            labels += Triple(node, id, name)
            refusal?.let { throw it }
            row = row.copy(label = name, name = name ?: "Allotment")
        },
    ).also { made += it }

    // csd-case: CSD-091 room=ok
    @Test
    fun renamingARoomWritesThisPersonsLabelAndTheRoomRowIsReadAgain() {
        val vm = vm()
        vm.enterRoom("room-1", name = "Allotment", memberCount = 3)
        assertTrue(vm.canRenameRoom())
        vm.startRoomRename()
        assertEquals("", vm.roomRename.value?.draft, "no label yet: the field is empty, not the room's shared name")
        vm.editRoomRename(" The plot ")
        vm.saveRoomRename()
        assertEquals(listOf(Triple("http://node.invalid:4243", "room-1", "The plot" as String?)), labels)
        assertNull(vm.roomRename.value)
        assertEquals("The plot", (vm.roster.value as RoomRosterRead.Known).room.label, "the room's row was read again")
        vm.startRoomRename()
        vm.editRoomRename("")
        vm.saveRoomRename()
        assertNull(labels.last().third, "an empty name clears the label")
    }

    @Test
    fun aRefusedRoomRenameSaysWhyAndATwoPersonChatOrAnOlderNodeOffersNone() {
        val vm = vm()
        vm.enterRoom("room-1", name = "Allotment", memberCount = 3)
        refusal = NodeRefusal(reasonId = "names.store_unavailable", detail = null, statusCode = 503)
        vm.startRoomRename()
        vm.editRoomRename("The plot")
        vm.saveRoomRename()
        assertEquals("names.store_unavailable", vm.roomRename.value?.refusal)
        assertNull((vm.roster.value as RoomRosterRead.Known).room.label)
        vm.cancelRoomRename()

        row = CommunityRoom(communityId = "room-2", name = "chat", memberCount = 2, isPairRoom = true, chatWith = "p", labelServed = true)
        vm.enterRoom("room-2", name = "", memberCount = 2)
        assertFalse(vm.canRenameRoom(), "a two-person chat is named by renaming the person, on People")
        row = CommunityRoom(communityId = "room-3", name = "Old", memberCount = 3)
        vm.enterRoom("room-3", name = "Old", memberCount = 3)
        assertFalse(vm.canRenameRoom(), "the row carries no `label`: this node takes none")
        vm.startRoomRename()
        assertNull(vm.roomRename.value)
    }
}
