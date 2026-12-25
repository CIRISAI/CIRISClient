package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import androidx.compose.ui.graphics.ImageBitmap
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** **A picture in the chat is the copy the person's own node made, or the file's row** (CSD-091 §2.5). The node is a stand-in. */
class ChatPicturesTest {
    private val pixel = byteArrayOf(1, 2, 3)
    private val hex = MessageDigest.getInstance("SHA-256").digest(pixel).joinToString("") { "%02x".format(it) }
    private var renditions = "true"
    private var sent: String? = hex
    private var status = 200
    private val asked = CopyOnWriteArrayList<String>()
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            asked += ex.requestURI.toString()
            val (code, body) = when {
                ex.requestURI.path == "/v1/media/policy" -> 200 to """{"policy_version":1,"tier_a":{"image/jpeg":{"max_bytes":1000}},"renditions":$renditions}""".toByteArray()
                "size=info" in ex.requestURI.query -> 200 to """{"width":400,"height":200,"placeholder":"AA=="}""".toByteArray()
                status != 200 -> status to """{"reason_id":"drive.no_rendition"}""".toByteArray()
                else -> { sent?.let { ex.responseHeaders.add("X-Ciris-Rendition-Sha256", it) }; 200 to pixel }
            }
            ex.sendResponseHeaders(code, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        start()
    }
    private val decoded = mutableListOf<List<Byte>>()
    private val picture = ImageBitmap(2, 1)

    @AfterTest fun stop() = server.stop(0)

    private fun pictures(): ChatPictures {
        val url = "http://127.0.0.1:${server.address.port}"
        return ChatPictures("r/1", CIRISApiClient(url, "tok").pictureSource(url), { decoded += it.toList(); picture })
    }

    @Test
    fun theCopyIsAskedForByItsMessageAndDrawnOnce() = runBlocking {
        val p = pictures()
        p.bring("m1", "image/jpeg"); p.bring("m1", "image/jpeg")
        assertEquals(PictureStand.Here(2f, picture), p.stands.value["m1"])
        assertEquals(
            listOf("/v1/media/policy", "/v1/chat/r%2F1/files/m1/rendition?size=info&play=still", "/v1/chat/r%2F1/files/m1/rendition?size=thumb&play=still"),
            asked.toList(),
        )
        assertEquals(listOf(pixel.toList()), decoded.toList())
        assertNotNull(p.whole("m1"))
        assertTrue(asked.last().endsWith("size=display&play=still"))
    }

    /** No node serves copies today: nothing but its policy is asked for, once, and the file's row stays. */
    @Test
    fun whereTheNodeMakesNoCopiesNoneIsAskedFor() = runBlocking {
        renditions = "false"
        val p = pictures()
        p.bring("m1", "image/jpeg"); p.bring("m2", "image/png")
        assertEquals(listOf("/v1/media/policy"), asked.toList())
        assertNull(p.whole("m1"))
        assertEquals(emptyMap(), p.stands.value)
    }

    @Test
    fun aFileThatIsNoPictureIsNotAskedFor() = runBlocking {
        val p = pictures()
        for (mime in listOf(null, "", "application/pdf", "video/mp4")) p.bring("m1", mime)
        assertEquals(emptyList(), asked.toList())
    }

    /** A digest that is missing or another's: the bytes never reach a decoder. */
    @Test
    fun bytesThatAreNotWhatTheNodeSaysAreNotDecoded() = runBlocking {
        for (other in listOf(null, "00".repeat(32))) {
            sent = other
            val p = pictures()
            p.bring("m1", "image/jpeg")
            assertNull(p.stands.value["m1"], "$other")
            assertNull(p.whole("m1"), "$other")
        }
        assertEquals(emptyList(), decoded.toList())
    }

    @Test
    fun aRefusedCopyLeavesTheFile() = runBlocking {
        status = 415
        val p = pictures()
        p.bring("m1", "image/jpeg")
        assertNull(p.stands.value["m1"])
    }

    /** Its size comes first, so the message has its height before the picture is there. */
    @Test
    fun theRoomIsKeptWhileThePictureIsOnItsWay() = runBlocking {
        val out = CompletableDeferred<PictureBytes>()
        val source = object : PictureSource {
            override suspend fun served() = true
            override suspend fun info(room: String, id: String) = PictureInfo(300, 400)
            override suspend fun copy(room: String, id: String, size: String) = out.await()
        }
        val p = ChatPictures("r", source, { picture })
        val job = async { p.bring("m1", "image/jpeg") }
        while (p.stands.value.isEmpty()) kotlinx.coroutines.yield()
        assertEquals(PictureStand.Coming(0.75f), p.stands.value["m1"])
        out.complete(PictureBytes(pixel, hex)); job.await()
        assertEquals(0.75f, assertIs<PictureStand.Here>(p.stands.value["m1"]).ratio)
    }
}
