package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.ChatWithPerson
import ai.ciris.mobile.shared.api.FoundChat
import ai.ciris.mobile.shared.models.chat.ChatCommunity
import ai.ciris.mobile.shared.models.chat.PairPhase
import ai.ciris.mobile.shared.models.chat.pairPhase

/** What a node that would answer [open] so says when it is only asked whether there is a chat. For tests that script one answer. */
suspend fun foundBy(open: suspend () -> ChatCommunity): FoundChat {
    val c = open()
    return when {
        c.communityId.isBlank() -> FoundChat(ChatWithPerson.NONE)
        c.pairPhase() == PairPhase.OPEN -> FoundChat(ChatWithPerson.CHAT, c.communityId)
        else -> FoundChat(ChatWithPerson.WAITING_FOR_THEM, c.communityId)
    }
}
