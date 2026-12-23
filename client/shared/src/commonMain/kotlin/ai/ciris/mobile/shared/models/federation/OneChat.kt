package ai.ciris.mobile.shared.models.federation

/**
 * **The one chat with a person, where a node lists several rooms for them** (CSD-110 section 2.0). [rooms] are the rooms
 * with that person; [named] is the room their contact row names, or blank.
 *
 * In order: a chat that came to something before one that never did, one both people are in before one that waits for
 * somebody, the room the node names for the contact, then the lowest id, which is how a node before 0.7.8 settles two
 * rooms. The order the node lists them in never decides. A node with `chat:one-per-person` lists one, and it is taken.
 */
fun oneChatOf(rooms: List<CommunityRoom>, named: String = ""): CommunityRoom? = rooms.minWithOrNull(
    compareBy<CommunityRoom> { it.unfinishedChat }
        .thenBy { it.peopleCount < CommunityRoom.TWO_PEOPLE }
        .thenBy { named.isBlank() || it.communityId != named }
        .thenBy { it.communityId },
)
