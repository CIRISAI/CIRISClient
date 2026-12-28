package ai.ciris.mobile.shared.models.drive

import ai.ciris.mobile.shared.models.chat.RoomModeration
import ai.ciris.mobile.shared.models.chat.isHeld
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The drive and room files on an edition-2 node (CIRISServer 0.6,
 * `src/communities.rs`, rev 17 and REV9 §2.3). 0.6 has no drive object: a file
 * is a `file:v1` row in one of the person's rooms, and its bytes are one blob
 * at the row's digest. The person's "self rooms" are the rooms whose roster is
 * one seat.
 *
 * These are the wire shapes only. [ai.ciris.mobile.shared.api.ClientDrive]
 * maps them onto the 0.5 models the view models already read, so the screens
 * do not branch on the edition.
 */
@Serializable
data class V62Drive(
    @SerialName("self_rooms") val selfRooms: List<String> = emptyList(),
    val files: List<V62FileRow> = emptyList(),
    val total: Int = 0,
    /** What a withdraw does here (server 0.7.9), as beside the messages of a chat. */
    @SerialName("withdraw_effect") val withdrawEffect: ai.ciris.mobile.shared.models.chat.WithdrawEffect? = null,
)

/** `GET /v1/chat/{room}/files`. */
@Serializable
data class V62RoomFiles(
    @SerialName("community_id") val communityId: String = "",
    val files: List<V62FileRow> = emptyList(),
    /** What a withdraw does here (server 0.7.9), as beside the messages of a chat. */
    @SerialName("withdraw_effect") val withdrawEffect: ai.ciris.mobile.shared.models.chat.WithdrawEffect? = null,
)

/**
 * Server 0.7.8: the row is here and its text (a file's name, a note's words) did not come with it; the node
 * asks for it again until it has it. "On another device", so, and not "can't be opened here".
 */
private const val NOT_FETCHED = "not_fetched"

/** One `file:v1` row (`file_json` in the server). */
@Serializable
data class V62FileRow(
    @SerialName("attestation_id") val attestationId: String,
    @SerialName("community_id") val communityId: String = "",
    val author: String? = null,
    val name: String? = null,
    val format: String? = null,
    val size: Long? = null,
    val sha256: String? = null,
    val digest: String? = null,
    /** `live`, or the state the row was moved to (`withdrawn`, `recanted`, …). */
    val status: String = "live",
    /** Why the row did not open for this reader, or null when it did. */
    @SerialName("unopened_reason") val unopenedReason: String? = null,
    @SerialName("asserted_at") val assertedAt: String = "",
    /** True: the bytes travel with the row and open on every device that has it. Null: the node did not say. */
    @SerialName("bytes_in_row") val bytesInRow: Boolean? = null,
    /** 0.7.7: how the room's moderators stand on this file; absent when nobody flagged it. */
    val moderation: RoomModeration? = null,
    /** 0.7.10: how large the picture is, once this device has looked at it; null before, and for any other file. */
    val picture: PictureInfo? = null,
) {
    /** Held: the row stays and its content does not, whatever else the node sent beside it. */
    private val held: Boolean get() = isHeld(unopenedReason, moderation)

    /** The 0.5 `bytes` token this row reads as: an unopened or non-live row is never `here`. */
    val bytesToken: String
        get() = when {
            unopenedReason == NOT_FETCHED -> NOT_FETCHED
            unopenedReason != null || held -> "unopened"
            status != "live" -> status
            else -> "here"
        }

    fun toEntry(cohort: String): DriveEntry = DriveEntry(
        cohort = cohort,
        roomId = communityId,
        attestationId = attestationId,
        authorKeyId = author.orEmpty(),
        assertedAt = assertedAt,
        filename = name.takeUnless { held },
        mediaType = format.takeUnless { held },
        bytes = bytesToken,
        detail = unopenedReason ?: if (status != "live") status else "",
        moderation = moderation,
        nameUnread = held || unopenedReason != null && name == null,
        unopenedReason = unopenedReason,
        bytesInRow = bytesInRow,
        rowDimension = ROW_DIMENSION,
        picture = picture.takeUnless { held },
    )

    /** What a receipt draws of this row (CSD-007 `details`), from `GET /v1/files/{row}/meta`. */
    fun toDetails(): FileDetails = FileDetails(
        attestationId = attestationId,
        size = size.takeUnless { held },
        format = format.takeUnless { held },
        sha256 = sha256.takeUnless { held },
        status = status,
        assertedAt = assertedAt,
        unopenedReason = unopenedReason,
        bytesInRow = bytesInRow,
    )

    companion object {
        /**
         * What every row of the 0.6 file reads is: `GET /v1/drive`, `GET /v1/chat/{room}/files`
         * and `GET /v1/files/{row}/meta` serve only rows whose dimension is the server's
         * `FILE_DIMENSION` (CIRISServer `src/rooms.rs`, `src/communities.rs` `files`,
         * `read_drive`, `find_file`). The row itself has no `dimension` member.
         */
        const val ROW_DIMENSION = "file:v1"

        /** The section that makes a file a `file:{version}` row (`ceg/Dimensions.kt` `fileVersion`). */
        const val ROW_DIMENSION_CC = "CC 3.1.3.4"
    }
}

/**
 * One file's row without its bytes, as the node holds it NOW: read when a receipt
 * opens, so a file withdrawn since the list was read says so (CSD-007 §2.1).
 * A member the node did not send is null and is drawn as not sent, never guessed.
 */
data class FileDetails(
    val attestationId: String,
    val size: Long?,
    val format: String?,
    val sha256: String?,
    /** `live`, or what the row was moved to (`withdrawn`, `recanted`). */
    val status: String,
    val assertedAt: String,
    val unopenedReason: String?,
    /** `bytes_in_row` as the node sent it; null when it did not. */
    val bytesInRow: Boolean? = null,
) {
    val live: Boolean get() = status == "live"
}

/** `GET /v1/chat/{room}/files/{row}` and `GET /v1/files/{row}`: the bytes, with the SHA-256 of the plaintext. */
@Serializable
data class V62FileBytes(
    @SerialName("attestation_id") val attestationId: String,
    @SerialName("community_id") val communityId: String = "",
    val name: String? = null,
    val format: String? = null,
    val size: Long? = null,
    val sha256: String? = null,
    /** Null when the file is held (0.7.7): the answer then says why, and carries no content. */
    @SerialName("data_base64") val dataBase64: String? = null,
    @SerialName("unopened_reason") val unopenedReason: String? = null,
    val moderation: RoomModeration? = null,
) {
    /** The file, or [HeldFile] when a moderator's notice holds it. */
    fun toOpened(): OpenedFile = if (dataBase64 == null || isHeld(unopenedReason, moderation)) throw HeldFile(unopenedReason, moderation) else OpenedFile(
        attestationId = attestationId,
        mediaType = format,
        filename = name,
        size = size,
        contentDigest = sha256,
        contentDigestAlg = sha256?.let { DigestCheck.SHA_256 },
        bytesBase64 = dataBase64,
    )
}

/** The node answered a file's read with no bytes: the file is held, and [unopenedReason] and [moderation] say why. */
class HeldFile(val unopenedReason: String?, val moderation: RoomModeration?) : RuntimeException("held: ${unopenedReason ?: "no bytes"}")

/** `POST /v1/chat/{room}/files` → 201. */
@Serializable
data class V62FileWritten(
    @SerialName("attestation_id") val attestationId: String,
    @SerialName("community_id") val communityId: String = "",
    val size: Long? = null,
    val inline: Boolean = false,
    /** `bytes_in_row` on the write's answer; null when the node did not say. */
    @SerialName("bytes_in_row") val bytesInRow: Boolean? = null,
) {
    /**
     * As the 0.5 answer the Files view model reads. 0.6 has no local tier: a
     * 201 is a `file:v1` row in the room on the node, which the mesh carries to
     * the room's seats, so it is never 0.5's "only on this device"
     * ([FileWritten.crossed] true). 0.6 names no excluded devices at write
     * time, so the screen says plainly "Added", with no reach claimed.
     */
    fun toWritten(cohort: String): FileWritten = FileWritten(
        attestationId = attestationId,
        addressed = true,
        cohort = cohort,
        room = communityId,
        tier = if (inline) "inline" else "blob",
        crossed = true,
        bytesInRow = bytesInRow,
    )
}

/** `GET /v1/notes` on 0.6: the live text rows of the self rooms, each in the chat message shape. */
@Serializable
data class V62Notes(
    @SerialName("self_rooms") val selfRooms: List<String> = emptyList(),
    val notes: List<V62NoteRow> = emptyList(),
) {
    fun toListing(): NoteListing = NoteListing(
        room = selfRooms.firstOrNull().orEmpty(),
        notes = notes.map { it.toNote() },
        selfRoomsNamed = selfRooms,
    )
}

/** One text row as `message_json` writes it. */
@Serializable
data class V62NoteRow(
    @SerialName("attestation_id") val attestationId: String,
    @SerialName("asserted_at") val assertedAt: String = "",
    val author: String? = null,
    @SerialName("attesting_key_id") val attestingKeyId: String? = null,
    val body: String? = null,
    val status: String = "live",
    @SerialName("unopened_reason") val unopenedReason: String? = null,
    /**
     * What this viewer may do to the row: `supersede`, `withdraw`, `recant` for a
     * live row they wrote in their own session, else empty (`message_json`).
     */
    @SerialName("viewer_ops") val viewerOps: List<String> = emptyList(),
    /** `community` on v0.7.5 (`message_json`): a self room is a room. Drawn on the receipt as sent. */
    @SerialName("cohort_scope") val cohortScope: String? = null,
    /** The row's dimension (`message_json`, persist's envelope path `dimension`). Drawn on the receipt as sent. */
    val dimension: String? = null,
) {
    /** `open` only when the body opened; an unopened row says why in [Note.detail]. */
    fun toNote(): Note = Note(
        attestationId = attestationId,
        assertedAt = assertedAt,
        authorKeyId = author ?: attestingKeyId.orEmpty(),
        body = body,
        state = when {
            unopenedReason == NOT_FETCHED -> NOT_FETCHED
            unopenedReason != null -> "unopened"
            status != "live" -> status
            body == null -> "unopened"
            else -> "open"
        },
        detail = unopenedReason.orEmpty(),
        viewerOps = viewerOps,
        cohortScope = cohortScope,
        dimension = dimension,
    )
}
