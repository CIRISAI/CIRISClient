package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.platform.whole
import ai.ciris.mobile.shared.models.drive.DriveListing
import ai.ciris.mobile.shared.models.drive.DriveRoom
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.drive.CustodyAnswer
import ai.ciris.mobile.shared.models.drive.FileCustody
import ai.ciris.mobile.shared.models.drive.FileWrite
import ai.ciris.mobile.shared.models.drive.FileWritten
import ai.ciris.mobile.shared.models.drive.MediaPolicy
import ai.ciris.mobile.shared.models.drive.NoteListing
import ai.ciris.mobile.shared.models.drive.OpenedFile

/**
 * The drive plane, as the Files and Notes view models need it.
 *
 * An interface of its own, rather than more members on the 12,000-line client
 * protocol, so the view models can be driven by a fake in tests. The
 * alternative, pointing the real client at a closed port, only works until
 * something is listening there (it did once, and a test minted a real identity
 * on a developer's node).
 *
 * Every call throws [NodeRefusal] with the server's id on a non-2xx answer.
 */
interface DriveApi {
    suspend fun readDrive(cohort: String? = null, roomId: String? = null, limit: Int = 100, after: String? = null): DriveListing
    /** `GET /v1/files/{id}`: [cohort] is the row's own (`DriveEntry.cohort`), never a default; [roomId] names the family or community room and is dropped for `self`. */
    suspend fun readFile(attestationId: String, cohort: String, roomId: String?): OpenedFile
    suspend fun writeFile(write: FileWrite): FileWritten

    /**
     * `POST /v1/files` as a streamed multipart upload: the fields, then `size`,
     * then the file, read from [file] as it goes. Any size the node takes; the
     * node refuses what it will not, by name. [onProgress] is (sent, total).
     */
    suspend fun writeFileStreamed(
        cohort: String,
        roomId: String?,
        mediaType: String,
        file: ai.ciris.mobile.shared.platform.PickedFileStream,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
    ): FileWritten = throw UnsupportedOperationException("streamed upload")
    suspend fun readNotes(): NoteListing
    suspend fun writeNote(body: String)

    /** `PUT /v1/notes/{id} {body}`: the author's edit of a note (CSD-008). */
    suspend fun editNote(attestationId: String, body: String): Unit =
        throw UnsupportedOperationException("editNote")

    /** `DELETE /v1/notes/{id}`: the author's withdraw of a note, one step (CSD-008). */
    suspend fun deleteNote(attestationId: String): Unit =
        throw UnsupportedOperationException("deleteNote")

    /** `GET /v1/files/{id}/meta`: one file's row without its bytes, as the node holds it now (CSD-007). */
    suspend fun readFileMeta(attestationId: String): ai.ciris.mobile.shared.models.drive.FileDetails =
        throw UnsupportedOperationException("readFileMeta")

    /** `GET /v1/media/policy`: this node's render policy (0.5.217, CIRISServer#643). Public; a 404 is a node that predates it. */
    suspend fun readMediaPolicy(): MediaPolicy

    /**
     * `GET /v1/files/{id}/custody` (CSD-107): which of the person's devices a file
     * is on. [cohort] is `self` | `family` | `community`; [roomId] names the
     * family or community room and is omitted for `self`. In v0.5.218 (tagged, not released); 0.5.217
     * answers a bare 404.
     */
    suspend fun readCustody(attestationId: String, cohort: String, roomId: String?): CustodyAnswer

    // Rename, move and replace are not here: every node answers 501
    // `files.revision_awaits_persist` to all three (CSD-007 §3.2), so nothing calls them.

    /** `POST /v1/chat/{room}/items/{id}/reveal`, the viewer's own consent to open one flagged room file. */
    suspend fun revealItem(roomId: String, itemId: String): Unit =
        throw UnsupportedOperationException("revealItem")

    /** `POST /v1/chat/{room}/items/{id}/hide`: that choice taken back, for this viewer alone (0.7.7). */
    suspend fun hideItem(roomId: String, itemId: String): Unit =
        throw UnsupportedOperationException("hideItem")

    /** `POST /v1/chat/{room}/items/{id}/flag` with the class, or `…/clear` when [contentClass] is null (0.5.246). */
    suspend fun moderateItem(roomId: String, itemId: String, contentClass: String?): Unit =
        throw UnsupportedOperationException("moderateItem")

    /** An appeal of a file's flag (0.5.246): `…/reconsider` with [grounds], or `…/rule` with [outcome]. */
    suspend fun appealItem(roomId: String, itemId: String, grounds: String?, outcome: String?): Unit =
        throw UnsupportedOperationException("appealItem")

    /**
     * What a withdraw does on this node: `withdraw_effect`, which `GET /v1/chat/{room}/messages` of the file's own room
     * carries and no drive route does (CSD-007 section 2.1). Null: the answer has no such member.
     */
    suspend fun readWithdrawEffect(roomId: String): ai.ciris.mobile.shared.models.chat.WithdrawEffect? =
        throw UnsupportedOperationException("readWithdrawEffect")

    /** `DELETE /v1/files/{id}`: withdraw; author only. */
    suspend fun withdrawFile(attestationId: String, cohort: String, roomId: String?): Unit =
        throw UnsupportedOperationException("withdrawFile")
}

/**
 * The real client, bound to the NODE. Every drive route is the node's
 * (`src/drive.rs`), and an agent at the api base does not serve them
 * (CIRISAgent#1213), so each call is sent to [nodeUrl] — read at call time,
 * because a node switch can move it while a view model lives.
 */
class ClientDrive(
    private val client: CIRISApiClient,
    /**
     * Which mesh the node is on, read at call time. On [NodeEdition.EDITION_2]
     * (CIRISServer 0.6) the drive is the person's self rooms and a file is a
     * `file:v1` row in a room: the reads and writes below go to the 0.6
     * routes and are mapped onto the same models, so the view models do not
     * branch. Anything else keeps the 0.5 routes.
     */
    private val edition: () -> NodeEdition = { NodeEdition.UNKNOWN },
    private val nodeUrl: () -> String = { CIRISApiClient.LOCAL_NODE_URL },
) : DriveApi {
    constructor(client: CIRISApiClient, nodeUrl: () -> String) : this(client, { NodeEdition.UNKNOWN }, nodeUrl)

    private val v62: Boolean get() = edition() == NodeEdition.EDITION_2

    override suspend fun readDrive(cohort: String?, roomId: String?, limit: Int, after: String?): DriveListing {
        if (!v62) return client.readDrive(cohort, roomId, limit, nodeUrl = nodeUrl(), after = after)
        // 0.6 pages nothing: one answer, and `after` has no next page to ask for.
        if (after != null) return DriveListing()
        if (roomId != null) {
            val room = client.listRoomFilesV62(roomId, nodeUrl())
            val c = cohort ?: "community"
            return DriveListing(
                rooms = listOf(DriveRoom(c, room.communityId.ifBlank { roomId })),
                entries = room.files.filter { it.status == "live" }.map { it.toEntry(c) },
                withdrawEffect = room.withdrawEffect,
            )
        }
        val drive = client.readDriveV62(nodeUrl())
        return DriveListing(
            rooms = drive.selfRooms.map { DriveRoom("self", it) },
            entries = drive.files.map { it.toEntry("self") },
            withdrawEffect = drive.withdrawEffect,
        )
    }

    override suspend fun readFile(attestationId: String, cohort: String, roomId: String?): OpenedFile =
        if (v62) client.readFileV62(attestationId, nodeUrl()).toOpened()
        else client.readFile(attestationId, cohort, roomId, nodeUrl = nodeUrl())

    override suspend fun writeFile(write: FileWrite): FileWritten {
        if (!v62) return client.writeFile(write, nodeUrl = nodeUrl())
        // A self file names no room: the node puts it in the person's self
        // room and founds that room on the first write (CIRISServer ec8ba2e1). A large one names it.
        val room = if (write.cohort == "self") { if (write.bytesBase64.length > UNNAMED_AT_MOST) ownRoom() else null } else write.roomId?.takeIf { it.isNotBlank() }
        return try {
            client.writeRoomFileV62(
                roomId = room,
                name = write.filename ?: "file",
                format = write.mediaType,
                dataBase64 = write.bytesBase64,
                nodeUrl = nodeUrl(),
            ).toWritten(write.cohort)
        } catch (e: NodeRefusal) {
            // The node's front door says no more than a number for a body it doesn't read: said in words, and never as "413".
            if (e.statusCode == 413 && e.reasonId == null) throw NodeRefusal("files_chunked_not_served", null, 413)
            throw e
        }
    }

    /**
     * The person's own room, for a file that `POST /v1/files` doesn't take: up to 0.7.9 it reads no body over 2 MB, and
     * the room's own route reads 140 MB (CSD-007). Where there is none yet, an empty file founds it: the node founds the room first and then
     * refuses the file (`files.empty`), so nothing is left behind. Null where the node made none.
     */
    private suspend fun ownRoom(): String? {
        client.readDriveV62(nodeUrl()).selfRooms.firstOrNull()?.let { return it }
        try {
            client.writeRoomFileV62(roomId = null, name = "file", format = "application/octet-stream", dataBase64 = "", nodeUrl = nodeUrl())
        } catch (e: NodeRefusal) {
            if (e.reasonId != "files.empty") throw e
        }
        return client.readDriveV62(nodeUrl()).selfRooms.firstOrNull()
    }

    private companion object {
        /** So many characters of base64, 1 MB of file, go to `POST /v1/files` on every node. */
        const val UNNAMED_AT_MOST = 1_400_000
    }

    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
    override suspend fun writeFileStreamed(
        cohort: String,
        roomId: String?,
        mediaType: String,
        file: ai.ciris.mobile.shared.platform.PickedFileStream,
        onProgress: (Long, Long) -> Unit,
    ): FileWritten {
        if (v62) {
            // 0.6 takes a file whole, as one write. The size limit is the node's own, from its
            // policy (`whole_read_max_bytes`, checked by the Files screen before it gets here) and
            // its refusal by id when it takes less. Server 0.6.4 takes up to its whole-read cap
            // (a 140 MB body); 0.6.0-0.6.3 refused past 1 MiB as `files_chunked_not_served`
            // themselves, so no compiled-in 1 MiB is needed to say so.
            val bytes = file.whole()
            onProgress(bytes.size.toLong(), file.sizeBytes)
            return writeFile(FileWrite(
                cohort = cohort,
                roomId = roomId,
                mediaType = mediaType,
                filename = file.name,
                bytesBase64 = kotlin.io.encoding.Base64.encode(bytes),
            ))
        }
        return client.writeFileStreamed(cohort, roomId, mediaType, file, onProgress, nodeUrl = nodeUrl())
    }

    override suspend fun readNotes(): NoteListing = client.readNotes(nodeUrl = nodeUrl())
    override suspend fun writeNote(body: String) = client.writeNote(body, nodeUrl = nodeUrl())
    override suspend fun editNote(attestationId: String, body: String) = client.editNote(attestationId, body, nodeUrl = nodeUrl())
    override suspend fun deleteNote(attestationId: String) = client.deleteNote(attestationId, nodeUrl = nodeUrl())
    override suspend fun readFileMeta(attestationId: String): ai.ciris.mobile.shared.models.drive.FileDetails =
        client.readFileMetaV62(attestationId, nodeUrl()).toDetails()
    override suspend fun readMediaPolicy(): MediaPolicy = client.readMediaPolicy(nodeUrl = nodeUrl())
    override suspend fun readCustody(attestationId: String, cohort: String, roomId: String?): CustodyAnswer =
        if (v62) CustodyAnswer.V62(client.readFileCustodyV62(attestationId, nodeUrl()))
        else CustodyAnswer.V5(client.readFileCustody(attestationId, cohort, roomId, nodeUrl = nodeUrl()))
    override suspend fun readWithdrawEffect(roomId: String) = client.listChatMessages(roomId, nodeUrl()).withdrawEffect
    override suspend fun withdrawFile(attestationId: String, cohort: String, roomId: String?) =
        client.withdrawFile(attestationId, cohort, roomId, nodeUrl())
    override suspend fun revealItem(roomId: String, itemId: String) =
        client.revealRoomItem(roomId, itemId, nodeUrl = nodeUrl())

    override suspend fun hideItem(roomId: String, itemId: String) =
        client.hideRoomItem(roomId, itemId, nodeUrl = nodeUrl())

    override suspend fun moderateItem(roomId: String, itemId: String, contentClass: String?) =
        client.moderateRoomItem(roomId, itemId, contentClass, nodeUrl = nodeUrl())

    override suspend fun appealItem(roomId: String, itemId: String, grounds: String?, outcome: String?) =
        client.appealRoomItem(roomId, itemId, grounds, outcome, nodeUrl = nodeUrl())
}
