package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.platform.PickedFileStream
import com.sun.net.httpserver.HttpServer
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The 0.6 drive over the wire (CIRISServer 0.6, `src/communities.rs`): a file
 * picked on the Files screen arrives as a stream, and on an edition-2 node it
 * goes whole to `POST /v1/files` with no `community_id` (the node founds the
 * self room, ec8ba2e1), or to the room's own route; its size limit is the node's (policy and refusal),
 * never a compiled-in 1 MiB.
 */
class DriveV62WireTest {
    private class Node {
        val seen: MutableList<Pair<String, String>> = CopyOnWriteArrayList()
        val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex ->
                val body = ex.requestBody.readBytes().decodeToString()
                seen += "${ex.requestMethod} ${ex.requestURI.rawPath}" to body
                val out = """{"attestation_id":"ab","community_id":"group-self","size":5,"inline":false}""".toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(201, out.size.toLong())
                ex.responseBody.use { it.write(out) }
            }
            start()
        }
        val url get() = "http://127.0.0.1:${server.address.port}"
    }

    private fun stream(bytes: ByteArray, size: Long = bytes.size.toLong()) =
        PickedFileStream("a.txt", "text/plain", size, bytes.copyOf(minOf(bytes.size, 4096))) { ByteReadChannel(bytes) }

    @Test
    fun aPickedSelfFileGoesWholeToTheSelfRoomWithNoRoomNamed() {
        val node = Node()
        try {
            val drive = ClientDrive(CIRISApiClient(node.url), { NodeEdition.EDITION_2 }) { node.url }
            val w = runBlocking { drive.writeFileStreamed("self", null, "text/plain", stream("hello".encodeToByteArray())) }
            assertEquals("group-self", w.room)
            val (line, body) = node.seen.single()
            assertEquals("POST /v1/files", line)
            assertTrue(body.contains("\"data_base64\":\"aGVsbG8=\""), body)
            assertTrue(!body.contains("community_id"), "a self file names no room: $body")
        } finally { node.server.stop(0) }
    }

    @Test
    fun aRoomFileGoesToTheRoomsRoute() {
        val node = Node()
        try {
            val drive = ClientDrive(CIRISApiClient(node.url), { NodeEdition.EDITION_2 }) { node.url }
            runBlocking { drive.writeFileStreamed("community", "group-x", "text/plain", stream("hello".encodeToByteArray())) }
            assertEquals("POST /v1/chat/group-x/files", node.seen.single().first)
        } finally { node.server.stop(0) }
    }

    /** Server 0.6.4 takes files past 1 MiB (its whole-read cap); the node's limit decides, not a compiled 1 MiB. */
    @Test
    fun aFilePastOneMiBIsSentWholeAndTheNodeDecides() {
        val node = Node()
        try {
            val drive = ClientDrive(CIRISApiClient(node.url), { NodeEdition.EDITION_2 }) { node.url }
            val big = ByteArray((2 shl 20) + 1) { (it % 251).toByte() }
            runBlocking { drive.writeFileStreamed("community", "group-x", "application/octet-stream", stream(big)) }
            val (line, body) = node.seen.single()
            assertEquals("POST /v1/chat/group-x/files", line)
            assertTrue(body.contains(java.util.Base64.getEncoder().encodeToString(big)), "the whole file is in the one write")
        } finally { node.server.stop(0) }
    }

    /**
     * A node as 0.7.9 answers for the person's own files: `/v1/files` reads no body over 2 MB, and an empty file founds the
     * room before it is refused (played on 0.7.9 and on 4c31c1a2, 2026-12-25). [founds] false: one that makes no room.
     */
    private class OwnFiles(var room: Boolean, val founds: Boolean = true) {
        val seen: MutableList<String> = CopyOnWriteArrayList()
        val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex ->
                val body = ex.requestBody.readBytes().decodeToString()
                val line = "${ex.requestMethod} ${ex.requestURI.rawPath}"
                val empty = body.contains("\"data_base64\":\"\"")
                seen += line + if (empty) " empty" else ""
                val (status, out) = when {
                    line == "GET /v1/drive" -> 200 to """{"self_rooms":[${if (room) "\"own\"" else ""}],"files":[],"total":0}"""
                    line == "POST /v1/files" && body.length > 2_097_152 -> 413 to "Failed to buffer the request body: length limit exceeded"
                    line == "POST /v1/files" && empty -> { room = room || founds; 400 to """{"error":"A file can't be empty.","reason_id":"files.empty"}""" }
                    else -> 201 to """{"attestation_id":"ab","community_id":"own","size":5,"inline":false}"""
                }
                val b = out.toByteArray()
                ex.responseHeaders.add("Content-Type", if (status == 413) "text/plain" else "application/json")
                ex.sendResponseHeaders(status, b.size.toLong()); ex.responseBody.use { it.write(b) }
            }
            start()
        }
        val url get() = "http://127.0.0.1:${server.address.port}"
        fun put(bytes: Int) = runBlocking {
            ClientDrive(CIRISApiClient(url), { NodeEdition.EDITION_2 }) { url }
                .writeFile(ai.ciris.mobile.shared.models.drive.FileWrite("self", null, java.util.Base64.getEncoder().encodeToString(ByteArray(bytes)), "image/jpeg", "a.jpg"))
        }
    }

    /** **A large file of one's own goes in, also as the first thing ever, and a small one asks nothing more than before.** */
    @Test
    fun aLargeFileOfOnesOwnGoesByTheRoomsOwnRoute() {
        for ((room, bytes, want) in listOf(
            Triple(true, 900_000, listOf("POST /v1/files")),
            Triple(true, 3_000_000, listOf("GET /v1/drive", "POST /v1/chat/own/files")),
            Triple(false, 3_000_000, listOf("GET /v1/drive", "POST /v1/files empty", "GET /v1/drive", "POST /v1/chat/own/files")),
        )) {
            val node = OwnFiles(room)
            try {
                assertEquals("own", node.put(bytes).room)
                assertEquals(want, node.seen.toList(), "room=$room bytes=$bytes")
            } finally { node.server.stop(0) }
        }
    }

    /** Where the node makes no room, what comes back is an id with a sentence, never a bare number. */
    @Test
    fun aBodyTheNodeDoesntReadIsSaidInWords() {
        val node = OwnFiles(room = false, founds = false)
        try {
            val e = kotlin.test.assertFailsWith<NodeRefusal> { node.put(3_000_000) }
            assertEquals("files_chunked_not_served", e.reasonId)
        } finally { node.server.stop(0) }
    }
}
