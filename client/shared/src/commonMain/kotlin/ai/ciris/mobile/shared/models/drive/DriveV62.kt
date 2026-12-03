package ai.ciris.mobile.shared.models.drive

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
)

/** `GET /v1/chat/{room}/files`. */
@Serializable
data class V62RoomFiles(
    @SerialName("community_id") val communityId: String = "",
    val files: List<V62FileRow> = emptyList(),
)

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
) {
    /** The 0.5 `bytes` token this row reads as: an unopened or non-live row is never `here`. */
    val bytesToken: String
        get() = when {
            unopenedReason != null -> "unopened"
            status != "live" -> status
            else -> "here"
        }

    fun toEntry(cohort: String): DriveEntry = DriveEntry(
        cohort = cohort,
        roomId = communityId,
        attestationId = attestationId,
        authorKeyId = author.orEmpty(),
        assertedAt = assertedAt,
        filename = name,
        mediaType = format,
        bytes = bytesToken,
        detail = unopenedReason ?: if (status != "live") status else "",
    )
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
    @SerialName("data_base64") val dataBase64: String,
) {
    fun toOpened(): OpenedFile = OpenedFile(
        attestationId = attestationId,
        mediaType = format,
        filename = name,
        size = size,
        contentDigest = sha256,
        contentDigestAlg = sha256?.let { DigestCheck.SHA_256 },
        bytesBase64 = dataBase64,
    )
}

/** `POST /v1/chat/{room}/files` → 201. */
@Serializable
data class V62FileWritten(
    @SerialName("attestation_id") val attestationId: String,
    @SerialName("community_id") val communityId: String = "",
    val size: Long? = null,
    val inline: Boolean = false,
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
) {
    /** `open` only when the body opened; an unopened row says why in [Note.detail]. */
    fun toNote(): Note = Note(
        attestationId = attestationId,
        assertedAt = assertedAt,
        authorKeyId = author ?: attestingKeyId.orEmpty(),
        body = body,
        state = when {
            unopenedReason != null -> "unopened"
            status != "live" -> status
            body == null -> "unopened"
            else -> "open"
        },
        detail = unopenedReason.orEmpty(),
    )
}
