package ai.ciris.mobile.shared.models.drive

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The drive plane (CIRISServer 0.5.215, `src/drive.rs`): one door to write a
 * file at a cohort, one listing of everything this person can reach, and
 * notes to self.
 *
 * Bare JSON on the wire, not the federation `{data: …}` envelope, and every
 * route is owner-session gated.
 */

/** Where a file's bytes are, relative to THIS device. The row can be here when the bytes are not. */
enum class ByteState {
    /** The bytes open on this node. */
    HERE,

    /** The file exists and its bytes are on another device; asking again later may succeed (409). */
    NOT_FETCHED,

    /** This device holds no grant for these bytes (403). A different truth from NOT_FETCHED. */
    NOT_GRANTED,

    /**
     * The bytes are HERE but this device's per-epoch key for them has not
     * arrived yet (ciris-server 0.5.220, persist v53 `ChunkKeyNotYetGranted`;
     * a read answers `409 drive.awaiting_key`). A wait, never a denial: the
     * key follows on its own, so the client names it and offers to ask again.
     */
    AWAITING_KEY,

    /** The bytes OPENED and are not UTF-8 text: the one note-only fact (0.5.217 `read_notes`, `src/drive.rs:2945`). Not "can't be opened" — they were. */
    UNREADABLE,

    /** Any other reason the server names (`withdrawn`, `evicted`, `seal_mismatch`, …); the row's `detail` says which, in words. */
    UNOPENED;

    companion object {
        /** The server's `bytes` token. An unknown token is UNOPENED, never HERE: a guess that the bytes are here is the one guess that must not be made. */
        fun of(token: String): ByteState = when (token) {
            "here" -> HERE
            "not_fetched" -> NOT_FETCHED
            "not_granted" -> NOT_GRANTED
            "awaiting_key" -> AWAITING_KEY
            "unreadable" -> UNREADABLE
            else -> UNOPENED
        }
    }
}

/** `GET /v1/drive`: the rooms the listing spans, and the rows. */
@Serializable
data class DriveListing(
    val rooms: List<DriveRoom> = emptyList(),
    val entries: List<DriveEntry> = emptyList(),
    /** The duties this viewer holds in the listed community room (0.5.243). Null when the node does not say. */
    @SerialName("viewer_duties") val viewerDuties: List<String>? = null,
    /** `null` when the drive is exhausted; otherwise passed back as `after` for the next page. */
    val resume: String? = null,
    /** What a withdraw does on this device, where the list says it (server 0.7.9). Null: the chat's own answer is asked. */
    @SerialName("withdraw_effect") val withdrawEffect: ai.ciris.mobile.shared.models.chat.WithdrawEffect? = null,
)

@Serializable
data class DriveRoom(
    /** `self` | `family` | `community`. */
    val cohort: String,
    val room: String,
)

@Serializable
data class DriveEntry(
    /** The cohort this row was listed from: `self` | `family` | `community`. */
    val cohort: String,
    /** The room id to pass back, WITH [cohort], to `GET /v1/files/{id}` (the node defaults a missing cohort to `self`). */
    @SerialName("room_id") val roomId: String,
    @SerialName("attestation_id") val attestationId: String,
    @SerialName("author_key_id") val authorKeyId: String,
    @SerialName("asserted_at") val assertedAt: String,
    val filename: String? = null,
    @SerialName("media_type") val mediaType: String? = null,
    /** `here`, or why not. Read it through [byteState]. */
    val bytes: String,
    /** The plain-words version of [bytes], written by the server for a client that renders state. */
    val detail: String = "",
    /** Absent when no moderator of the room ever flagged this file. */
    val moderation: ai.ciris.mobile.shared.models.chat.RoomModeration? = null,
    /**
     * 0.6: the node could not open the row itself (`unopened_reason`), so the
     * name inside it is unread — not absent. Never on the wire; set by
     * [V62FileRow.toEntry]. A null [filename] with this set is never "Untitled".
     */
    @kotlinx.serialization.Transient val nameUnread: Boolean = false,
    /** 0.6: the row's `unopened_reason`, beside [bytes] and [detail]. Set by [V62FileRow.toEntry]; null on a 0.5 listing. */
    @kotlinx.serialization.Transient val unopenedReason: String? = null,
    /** `bytes_in_row`: true when the bytes travel with the row. Null when the node did not say (an older node). */
    @SerialName("bytes_in_row") val bytesInRow: Boolean? = null,
    /**
     * The dimension the route fixes for every row it serves, when it fixes one
     * (0.6: [V62FileRow.ROW_DIMENSION]). Never on the wire: the row carries no
     * `dimension` member, so the receipt draws this as fixed by the rule, not
     * as sent. Null where no rule fixes it (a 0.5 listing).
     */
    @kotlinx.serialization.Transient val rowDimension: String? = null,
    /** 0.7.10: the picture's size where the row says it ([V62FileRow.picture]). */
    @kotlinx.serialization.Transient val picture: PictureInfo? = null,
) {
    val byteState: ByteState get() = ByteState.of(bytes)

    /**
     * A note to self, not a file: an UNNAMED `text/plain` row in the self room.
     * Both conditions, exactly as the node's `GET /v1/notes` reads them — a named
     * `.txt` the person uploaded stays a file, and nothing here guesses.
     */
    val isNote: Boolean
        get() = cohort == "self" && filename == null && mediaType?.startsWith("text/plain") == true
}

/**
 * `GET /v1/files/{attestation_id}` when the bytes open. Since 0.5.217 the node
 * states the PLAINTEXT digest of what it hands over (`content_digest`,
 * `content_digest_alg`; CIRISServer `src/drive.rs:2088-2089`, #641) — the
 * one thing CC 5.3.2.5's "verify the full SHA-256 before handing bytes to any
 * renderer" can be checked against. Null from an older node, and then the
 * client says so rather than pretending to have verified.
 */
@Serializable
data class OpenedFile(
    @SerialName("attestation_id") val attestationId: String,
    @SerialName("media_type") val mediaType: String? = null,
    val filename: String? = null,
    val size: Long? = null,
    @SerialName("content_digest") val contentDigest: String? = null,
    @SerialName("content_digest_alg") val contentDigestAlg: String? = null,
    @SerialName("bytes_base64") val bytesBase64: String,
)

/**
 * What comparing an opened file's bytes to the digest the node stated found.
 * Computed once, before any renderer sees the bytes; only [Verified] and the
 * two honest "could not check" outcomes reach a sheet, and a [Mismatch] is
 * shown as unreadable — never as an empty file, and never as bytes.
 */
sealed interface DigestCheck {
    /** The bytes hash to what the node said. [digest] is lowercase hex SHA-256. */
    data class Verified(val digest: String) : DigestCheck

    /** The node sent no digest: it predates 0.5.217. Nothing was verified, and the sheet says so. */
    data object NotSent : DigestCheck

    /** The node sent a digest in an algorithm this client cannot compute. Nothing was verified. */
    data class UnknownAlgorithm(val alg: String) : DigestCheck

    /** The bytes are NOT what the node said it sent. */
    data class Mismatch(val expected: String, val actual: String) : DigestCheck

    companion object {
        const val SHA_256 = "sha-256"

        /** Check [bytes] against what [file] states. Pure; the hash is [ai.ciris.mobile.shared.platform.util.Sha256]. */
        fun of(file: OpenedFile, bytes: ByteArray): DigestCheck {
            val expected = file.contentDigest?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return NotSent
            val alg = file.contentDigestAlg?.trim()?.lowercase() ?: SHA_256
            if (alg != SHA_256) return UnknownAlgorithm(alg)
            val actual = ai.ciris.mobile.shared.platform.util.Sha256.hex(bytes)
            return if (actual == expected) Verified(actual) else Mismatch(expected, actual)
        }
    }
}

/** `POST /v1/files`. Inline bytes only: the edge caps a write at [MAX_INLINE_BYTES]. */
@Serializable
data class FileWrite(
    /** `self` | `family` | `community`. */
    val cohort: String,
    /** The family or community id; omitted for `self`, where the room IS the owner. */
    @SerialName("room_id") val roomId: String? = null,
    @SerialName("bytes_base64") val bytesBase64: String,
    @SerialName("media_type") val mediaType: String,
    val filename: String? = null,
) {
    companion object {
        /** The edge's inline cap. A larger file is refused BEFORE upload, in words, rather than after, as a 413. */
        const val MAX_INLINE_BYTES: Long = 1L * 1024 * 1024
    }
}

/**
 * `POST /v1/files` answered. Three facts the server keeps apart, and so does
 * the UI: the row reached the audience ([crossed]); the bytes can be fetched
 * ([addressed]); and some devices hold no grant ([excluded]).
 */
@Serializable
data class FileWritten(
    @SerialName("attestation_id") val attestationId: String,
    val addressed: Boolean,
    val cohort: String,
    val room: String,
    val tier: String,
    /** **False means the file reached nobody**: it is local-tier and invisible to other devices AND to the drive. */
    val crossed: Boolean,
    val excluded: List<String> = emptyList(),
    val granted: Int = 0,
    /** `bytes_in_row` on the write's answer; null when the node did not say. */
    @SerialName("bytes_in_row") val bytesInRow: Boolean? = null,
)

/** `GET /v1/notes`: notes to self, in the self room. */
@Serializable
data class NoteListing(
    val room: String = "",
    val notes: List<Note> = emptyList(),
    /** Every room the answer names as the notes room (0.6 `self_rooms`); a 0.5 answer names [room] alone. */
    @kotlinx.serialization.Transient
    val selfRoomsNamed: List<String>? = null,
) {
    val selfRooms: List<String> get() = selfRoomsNamed ?: listOfNotNull(room.takeIf { it.isNotBlank() })
}

@Serializable
data class Note(
    @SerialName("attestation_id") val attestationId: String,
    @SerialName("asserted_at") val assertedAt: String,
    @SerialName("author_key_id") val authorKeyId: String,
    /** The note, when this device can open it; null with [state] saying why. */
    val body: String? = null,
    val state: String,
    val detail: String = "",
    /** The row's `viewer_ops` on 0.6: what this viewer may do to it. Empty when the node sent none. */
    @SerialName("viewer_ops") val viewerOps: List<String> = emptyList(),
    /**
     * The row's `cohort_scope` as the node sent it (0.6: `community`, the self room's scope), or null when
     * it sent none. The receipt draws this and never a scope of its own (CSD-006, CIRISClient#605 item 3).
     */
    @SerialName("cohort_scope") val cohortScope: String? = null,
    /** The row's `dimension` as the node sent it, or null when it sent none (CSD-006). */
    val dimension: String? = null,
) {
    /** The node lets this viewer replace the note's words (`supersede`): its author, on a live note. */
    val canEdit: Boolean get() = OP_SUPERSEDE in viewerOps
    /** The node lets this viewer delete the note (`withdraw`): its author, on a live note. */
    val canDelete: Boolean get() = OP_WITHDRAW in viewerOps

    /**
     * The notes surface says `open` where the drive listing says `here`: same
     * fact, different word on the wire (CIRISServer `drive.rs`). Every other
     * token is shared, and an unknown one is still never "here".
     */
    val byteState: ByteState get() = ByteState.of(if (state == "open") "here" else state)

    companion object {
        const val OP_SUPERSEDE = "supersede"
        const val OP_WITHDRAW = "withdraw"
    }
}

@Serializable
data class NoteWrite(val body: String)
