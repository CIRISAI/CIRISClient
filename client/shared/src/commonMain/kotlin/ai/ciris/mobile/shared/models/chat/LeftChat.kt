package ai.ciris.mobile.shared.models.chat

/** A chat the person has just left, for the one line the Chats list says of it (CSD-110 section 2.1). */
data class LeftChat(val name: String, val back: Back) {
    enum class Back(val key: String) {
        /** A chat of two: nobody can be invited into it, the one who left neither (`community.pair_room_fixed`). */
        PAIR("mobile.chat_left_pair"),

        /** Somebody is still in it, and every member may invite, whoever founded it. */
        BY_INVITATION("mobile.chat_left_invite"),

        /** Nobody was in it besides, or how many isn't known here. */
        NONE("mobile.chat_left"),
    }
}

/** What to say of a chat that was left, from what the room's own row said while the person was in it; [listed] is the list's count. */
fun leftChat(name: String, isRoom: Boolean, read: RoomRosterRead, listed: Int?): LeftChat {
    val room = (read as? RoomRosterRead.Known)?.room
    val people = room?.let { maxOf(it.memberCount, it.members.size) } ?: listed ?: 0
    return LeftChat(
        name,
        when {
            !isRoom || room?.isPair == true -> LeftChat.Back.PAIR
            people > 1 -> LeftChat.Back.BY_INVITATION
            else -> LeftChat.Back.NONE
        },
    )
}
