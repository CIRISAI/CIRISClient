package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ChatApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.chat.ChatCommunity
import ai.ciris.mobile.shared.models.chat.ChatTranscript
import ai.ciris.mobile.shared.models.chat.SendChatMessageResult
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.UserChatViewModel
import ai.ciris.mobile.shared.viewmodels.foundBy
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * **A refused Leave is about the act, not the chat** (CSD-091 `write_refused`). The chat still waits for the other
 * person: the reason stands above, and who it waits for stays on the page. Before, an empty conversation was drawn.
 */
class ChatLeaveRefusedWhileWaitingTest {

    private val made = mutableListOf<ViewModel>()
    private var savedWords = LocalizationHelper.getManager()
    private val seen get() = FirstRunKit.registered

    @BeforeTest fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        savedWords = LocalizationHelper.getManager()
        LocalizationHelper.setManager(FirstRunKit.english)
        FirstRunKit.arm()
    }

    @AfterTest fun tearDown() {
        FirstRunKit.disarm()
        stopViewModels(made)
        LocalizationHelper.setManager(savedWords)
        Dispatchers.resetMain()
    }

    /** A node whose one chat is still an invitation out, and which refuses to let this person leave it. */
    private class StillWaiting : ChatApi {
        override suspend fun find(nodeUrl: String, contactKeyId: String) = foundBy { open(nodeUrl, contactKeyId) }
        override suspend fun open(nodeUrl: String, contactKeyId: String) =
            ChatCommunity(communityId = "pair-1", memberKeyIds = listOf("me"), state = ChatCommunity.STATE_INVITED, proposalId = "prop-1")
        override suspend fun transcript(nodeUrl: String, communityId: String) = ChatTranscript(communityId = communityId, messages = emptyList(), total = 0, ready = true)
        override suspend fun send(nodeUrl: String, communityId: String, body: String) = SendChatMessageResult(attestationId = "x", communityId = communityId)
        override suspend fun leave(nodeUrl: String, communityId: String) = throw NodeRefusal(reasonId = "community.pair_room_fixed", detail = "a pair room is fixed", statusCode = 409)
    }

    @Test
    fun theWaitStaysOnThePageUnderTheReason() {
        val none = "http://127.0.0.1:1"
        val vm = UserChatViewModel(CIRISApiClient(none), { none }, StillWaiting(), edition = { NodeEdition.EDITION_2 }).also { made += it }
        FirstRunKit.Scene(420, 900, 1f) {
            FirstRunKit.Themed { ChatScreen(viewModel = vm, contactKeyId = "peer-1", communityId = "", contactLabel = "Bo", onBack = {}) }
        }.use { s ->
            var n = 0
            while ("chat_pair_waiting" !in seen) { check(n++ < 300) { "never waited; drawn: ${seen.keys.sorted()}" }; s.frames(4); Thread.sleep(10) }
            assertEquals("waiting", seen["state_chat_room"]?.text)
            vm.leaveRoom()
            s.frames(6)
            assertTrue("chat_refusal" in seen, "the reason is said: ${seen.keys.sorted()}")
            assertTrue("chat_pair_waiting" in seen, "and the chat still says who it waits for")
            assertEquals("waiting", seen["state_chat_room"]?.text, "Leave was refused, not the room")
        }
    }
}
