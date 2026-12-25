package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ChatWithPerson
import ai.ciris.mobile.shared.api.ClientMembershipInvites
import ai.ciris.mobile.shared.api.FoundChat
import ai.ciris.mobile.shared.models.chat.ChatCommunity
import ai.ciris.mobile.shared.viewmodels.ChatsApi
import ai.ciris.mobile.shared.viewmodels.ChatsViewModel
import ai.ciris.mobile.shared.viewmodels.CommunitiesViewModel
import ai.ciris.mobile.shared.viewmodels.GroupNode
import ai.ciris.mobile.shared.viewmodels.InvitationsViewModel
import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel

/**
 * Chats over [node] as the app draws it where no AI assistant is attached: its models ask the node what `CIRISApp.kt` has them
 * ask. No chat of two is looked for or started from here.
 */
internal class ChatsOnNode(node: GroupNode) {
    private val api = CIRISApiClient(node.url)

    private val chats = ChatsViewModel(object : ChatsApi {
        override suspend fun rooms() = api.listCommunities(node.url).communities
        override suspend fun notes() = api.readNotes(node.url)
        override suspend fun agentHistory() = Unit
        override suspend fun contacts() = api.listContacts(node.url).contacts
        override suspend fun find(keyId: String) = FoundChat(ChatWithPerson.NONE)
        override suspend fun startChat(keyId: String): ChatCommunity = throw UnsupportedOperationException("startChat")
    }) { false }

    /** What founds a group from here and from People. */
    val founding = CommunitiesViewModel(api, "community") { node.url }

    /** The invitations addressed to the person. */
    val invitations = InvitationsViewModel(ClientMembershipInvites(api, node.url))

    /** All of them, for a test to stop. */
    val models: List<ViewModel> = listOf(chats, founding, invitations)

    @Composable
    fun Page() = ChatsScreen(
        chats, founding, hasAgent = false, onOpenPairChat = { _, _ -> }, onOpenRoom = {}, onOpenNotes = {}, onOpenAgent = {},
        onStarted = { _, _ -> }, invitations = invitations,
    )

    companion object {
        const val ROOMS_STATE = "state_community_chats_rooms"
        const val NEW_GROUP = "btn_community_chats_found_open"
        const val REFRESH = "btn_community_chats_refresh"
        fun room(id: String) = "row_community_chats_room.$id"
    }
}
