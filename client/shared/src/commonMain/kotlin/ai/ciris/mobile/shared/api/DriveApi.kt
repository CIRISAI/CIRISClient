package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.models.drive.DriveListing
import io.ktor.utils.io.readAvailable
import ai.ciris.mobile.shared.models.drive.DriveRoom
import ai.ciris.mobile.shared.models.capability.NodeEdition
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

    /** `GET /v1/media/policy`: this node's render policy (0.5.217, CIRISServer#643). Public; a 404 is a node that predates it. */
    suspend fun readMediaPolicy(): MediaPolicy

    /**
     * `GET /v1/files/{id}/custody` (CSD-107): which of the person's devices a file
     * is on. [cohort] is `self` | `family` | `community`; [roomId] names the
     * family or community room and is omitted for `self`. In v0.5.218 (tagged, not released); 0.5.217
     * answers a bare 404.
     */
    suspend fun readCustody(attestationId: String, cohort: String, roomId: String?): FileCustody

    /** `POST /v1/files/{id}/rename {filename}` — author only (0.5.242). */
    suspend fun renameFile(attestationId: String, cohort: String, roomId: String?, filename: String): Unit =
        throw UnsupportedOperationException("renameFile")

    /** `POST /v1/files/{id}/move {cohort, room_id?, keep_source}` — author only, and a member of the target (0.5.242). */
    suspend fun moveFile(attestationId: String, cohort: String, roomId: String?, toCohort: String, toRoomId: String?, keepSource: Boolean): Unit =
        throw UnsupportedOperationException("moveFile")

    /** `DELETE /v1/files/{id}?cohort&room_id` — withdraw; author only. */
    /** `POST /v1/chat/{room}/items/{id}/reveal`, the viewer's own consent to open one flagged room file. */
    suspend fun revealItem(roomId: String, itemId: String): Unit =
        throw UnsupportedOperationException("revealItem")

    /** `POST /v1/chat/{room}/items/{id}/flag` with the class, or `…/clear` when [contentClass] is null (0.5.246). */
    suspend fun moderateItem(roomId: String, itemId: String, contentClass: String?): Unit =
        throw UnsupportedOperationException("moderateItem")

    /** An appeal of a file's flag (0.5.246): `…/reconsider` with [grounds], or `…/rule` with [outcome]. */
    suspend fun appealItem(roomId: String, itemId: String, grounds: String?, outcome: String?): Unit =
        throw UnsupportedOperationException("appealItem")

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
            )
        }
        val drive = client.readDriveV62(nodeUrl())
        return DriveListing(
            rooms = drive.selfRooms.map { DriveRoom("self", it) },
            entries = drive.files.map { it.toEntry("self") },
        )
    }

    override suspend fun readFile(attestationId: String, cohort: String, roomId: String?): OpenedFile =
        if (v62) client.readFileV62(attestationId, nodeUrl()).toOpened()
        else client.readFile(attestationId, cohort, roomId, nodeUrl = nodeUrl())

    override suspend fun writeFile(write: FileWrite): FileWritten {
        if (!v62) return client.writeFile(write, nodeUrl = nodeUrl())
        // A self file names no room: the node puts it in the person's self
        // room and founds that room on the first write (CIRISServer ec8ba2e1).
        val room = write.roomId?.takeIf { it.isNotBlank() && write.cohort != "self" }
        return client.writeRoomFileV62(
            roomId = room,
            name = write.filename ?: "file",
            format = write.mediaType,
            dataBase64 = write.bytesBase64,
            nodeUrl = nodeUrl(),
        ).toWritten(write.cohort)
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
            // 0.6 takes a file whole, up to 1 MiB, and refuses a larger one as
            // `files_chunked_not_served` (REV9 §2.3). The Files screen picks
            // every file as a stream, so read it whole here and send it as one
            // write; past the cap, say the node's refusal before sending.
            if (file.sizeBytes > FileWrite.MAX_INLINE_BYTES) throw NodeRefusal(
                statusCode = 413,
                reasonId = "files_chunked_not_served",
                detail = "This node takes files up to 1 MiB for now.",
            )
            val bytes = readWhole(file)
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
    private suspend fun readWhole(file: ai.ciris.mobile.shared.platform.PickedFileStream): ByteArray {
        val ch = file.open()
        val out = ByteArray(file.sizeBytes.toInt())
        var at = 0
        while (at < out.size) {
            val n = ch.readAvailable(out, at, out.size - at)
            if (n < 0) break
            at += n
        }
        return if (at == out.size) out else out.copyOf(at)
    }

    override suspend fun readNotes(): NoteListing = client.readNotes(nodeUrl = nodeUrl())
    override suspend fun writeNote(body: String) = client.writeNote(body, nodeUrl = nodeUrl())
    override suspend fun readMediaPolicy(): MediaPolicy = client.readMediaPolicy(nodeUrl = nodeUrl())
    override suspend fun readCustody(attestationId: String, cohort: String, roomId: String?): FileCustody =
        client.readFileCustody(attestationId, cohort, roomId, nodeUrl = nodeUrl())
    override suspend fun renameFile(attestationId: String, cohort: String, roomId: String?, filename: String) =
        client.fileAct(attestationId, "rename", cohort, roomId,
            kotlinx.serialization.json.buildJsonObject { put("filename", kotlinx.serialization.json.JsonPrimitive(filename)) }, nodeUrl())
    override suspend fun moveFile(attestationId: String, cohort: String, roomId: String?, toCohort: String, toRoomId: String?, keepSource: Boolean) =
        client.fileAct(attestationId, "move", cohort, roomId,
            kotlinx.serialization.json.buildJsonObject {
                put("cohort", kotlinx.serialization.json.JsonPrimitive(toCohort))
                toRoomId?.let { put("room_id", kotlinx.serialization.json.JsonPrimitive(it)) }
                put("keep_source", kotlinx.serialization.json.JsonPrimitive(keepSource))
            }, nodeUrl())
    override suspend fun withdrawFile(attestationId: String, cohort: String, roomId: String?) =
        client.fileAct(attestationId, "withdraw", cohort, roomId, null, nodeUrl())
    override suspend fun revealItem(roomId: String, itemId: String) =
        client.revealRoomItem(roomId, itemId, nodeUrl = nodeUrl())

    override suspend fun moderateItem(roomId: String, itemId: String, contentClass: String?) =
        client.moderateRoomItem(roomId, itemId, contentClass, nodeUrl = nodeUrl())

    override suspend fun appealItem(roomId: String, itemId: String, grounds: String?, outcome: String?) =
        client.appealRoomItem(roomId, itemId, grounds, outcome, nodeUrl = nodeUrl())
}
