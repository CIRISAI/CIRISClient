package ai.ciris.mobile.shared.models.chat

import ai.ciris.mobile.shared.ceg.keyLabel
import ai.ciris.mobile.shared.models.federation.CommunityRoom

/**
 * Where the read of a room's own row stands (CSD-110 section 2.3). The chat answer and the transcript carry
 * no roster on 0.6; the room row does (`is_pair_room`, `chat_with`, `member_count`, `members[]`).
 */
sealed interface RoomRosterRead {
    data object NotAsked : RoomRosterRead
    data object Loading : RoomRosterRead
    data object Failed : RoomRosterRead

    /** [aliases] is contact key id to the name this person gave the contact; a key with none is absent. */
    data class Known(val room: CommunityRoom, val aliases: Map<String, String>) : RoomRosterRead
}

/** What the chat's top bar says about who is in the room (CSD-110 section 2.3). The text is chosen by the screen. */
sealed interface RosterLine {
    /** "You and {who}". The count never appears for a pair. */
    data class Pair(val who: String) : RosterLine

    /** "{count} people: {names}" and its two shorter forms; [unnamed] is how many this device cannot name. */
    data class Room(val count: Int, val names: List<String>, val unnamed: Int) : RosterLine

    /** Nothing known: the read is pending or failed. Never a count of one. */
    data object Unknown : RosterLine
}

/**
 * The line for a 0.6 room, from the room row read; null when the row has nothing to say about it. A pair is
 * named from [RoomRosterRead.Known.room]'s `chat_with`, [pairName] first when the screen already has the
 * contact's name. A room says `member_count` and names only the members it has a name for.
 */
fun rosterLineFor(read: RoomRosterRead, isPair: Boolean, pairName: String?, listedCount: Int?): RosterLine {
    if (read is RoomRosterRead.Known) {
        val room = read.room
        if (isPair || room.isPair) {
            val who = pairName?.takeIf { it.isNotBlank() }
                ?: room.chatWith?.takeIf { it.isNotBlank() }?.let { read.aliases[it] ?: ai.ciris.mobile.shared.ceg.personName(it) }
            return if (who != null) RosterLine.Pair(who) else RosterLine.Unknown
        }
        val others = room.members.filter { !it.isMe }
        // By name only: this person's own for them, else the one they gave themselves. Whoever has none is in the count; a
        // piece of their key is no name (their messages say "Member {key}").
        val named = others.filter { !it.person.isNullOrBlank() }
            .mapNotNull { m -> read.aliases[m.contactKey] ?: m.servedName?.takeIf { it.isNotBlank() && !it.startsWith("urn:") } }
        val count = maxOf(room.memberCount, room.members.size)
        if (count < 2) return RosterLine.Unknown
        return RosterLine.Room(count, named, (count - 1 - named.size).coerceAtLeast(0))
    }
    if (isPair) return pairName?.takeIf { it.isNotBlank() }?.let { RosterLine.Pair(it) } ?: RosterLine.Unknown
    // The room list already said how many; the people are not read yet, so nobody is named.
    return if (listedCount != null && listedCount >= 2) RosterLine.Room(listedCount, emptyList(), listedCount - 1) else RosterLine.Unknown
}

/**
 * Names a person for a message's sender line or a call or file row (CSD-110 section 2.3): the contact's name
 * where the person is a contact, "Member {short key}" where no name is known so that it reads as a person.
 * In a pair every key but this person's is the contact on the other side.
 */
class RoomNames(
    private val read: RoomRosterRead,
    private val aliases: Map<String, String>,
    /** The other person's name when this is a pair and the screen knows it (alias or short key). */
    private val pairName: String?,
    private val isPair: Boolean,
) {
    /** The room's own word that it is private, so that what is written in it is encrypted for its members; null where nothing says. */
    val isPrivate: Boolean? get() = (read as? RoomRosterRead.Known)?.room?.isPrivate

    /** A two-person chat (no roles to show in it). */
    val isPairRoom: Boolean get() = isPair

    /**
     * Whether a duty ("(moderator)") is drawn beside an author here: in a room of more than two only
     * (CSD-091). A two-person chat has no one to moderate, and that holds for a chat entered by its room id
     * too: the room row says it is a pair, or counts two people (CIRISClient#414). A room whose row is not
     * read yet is taken at the screen's word.
     */
    val showsDuties: Boolean
        get() {
            if (isPair) return false
            val room = (read as? RoomRosterRead.Known)?.room ?: return true
            return !room.isPair && maxOf(room.memberCount, room.members.size) > 2
        }

    /**
     * [key] is the speaker's key as the row names it; [person] is `author_person` when the node sent it. The
     * roster maps a room key to a person, and the person to the contact's name.
     */
    fun resolve(key: String, person: String? = null, mine: Boolean = false, served: String? = null): RoomName {
        if (isPair && !mine && !pairName.isNullOrBlank()) return RoomName(pairName, keyLabel(key))
        val known = person?.takeIf { it.isNotBlank() }
            ?: (read as? RoomRosterRead.Known)?.room?.members?.firstOrNull { it.keyId == key }?.person?.takeIf { it.isNotBlank() }
        // A name the owner saved wins; then the name the node sent on the row itself (0.6.7).
        val sent = served?.takeIf { it.isNotBlank() && !it.startsWith("urn:") }
        return RoomName(known?.let { aliases[it] } ?: aliases[key] ?: sent, keyLabel(known ?: key))
    }
}

/** The person behind [key], where the room's own row or the message itself ([person]) names one; else null. Never a guess. */
fun RoomRosterRead.personBehind(key: String, person: String? = null): String? = person?.takeIf { it.isNotBlank() }
    ?: (this as? RoomRosterRead.Known)?.room?.members?.firstOrNull { it.keyId == key }?.person?.takeIf { it.isNotBlank() }

/** What this viewer may do in the room, by the room's own row (0.6: `duty_holders` and `my_key_id`); null where it doesn't say. */
fun RoomRosterRead.viewerDuties(): List<String>? = (this as? RoomRosterRead.Known)?.room?.let { r ->
    val mine = r.myKeyId ?: return null
    r.dutyHolders?.filterValues { mine in it }?.keys?.toList()
}

/** [name] is the contact's name when one is known; [shortKey] is what the "Member {key}" line shows otherwise. */
data class RoomName(val name: String?, val shortKey: String)

/** The phase of a pair room that is not open yet, as the top-bar subtitle key (CSD-110 section 2.3); null when open. */
fun PairPhase.subtitleKey(): String? = when (this) {
    PairPhase.OPEN -> null
    PairPhase.WAITING_FOR_THEM -> "mobile.chat_subtitle_waiting_accept"
    PairPhase.JOINING -> "mobile.chat_subtitle_joining"
    PairPhase.WAITING_FOR_THEIR_SIDE -> "mobile.chat_subtitle_awaiting_their_side"
}
