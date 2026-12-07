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
}
