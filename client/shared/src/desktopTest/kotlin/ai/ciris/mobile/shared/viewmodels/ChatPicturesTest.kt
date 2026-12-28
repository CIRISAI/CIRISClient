package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.drive.PictureInfo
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
    private var sizes = ""
    private var refusal = """{"reason_id":"drive.no_rendition"}"""
    private var original = "{}"
    private val asked = CopyOnWriteArrayList<String>()
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            asked += ex.requestURI.toString()
            val (code, body) = when {
                ex.requestURI.path == "/v1/media/policy" -> 200 to """{"policy_version":1,"tier_a":{"image/jpeg":{"max_bytes":1000}},"renditions":$renditions$sizes}""".toByteArray()
                "/rendition" !in ex.requestURI.path -> 200 to original.toByteArray()
                "size=info" in ex.requestURI.query -> 200 to """{"width":400,"height":200,"placeholder":"AA=="}""".toByteArray()
                status != 200 -> status to refusal.toByteArray()
                else -> { sent?.let { ex.responseHeaders.add("X-Ciris-Rendition-Sha256", it) }; 200 to pixel }
            }
            ex.sendResponseHeaders(code, if (body.isEmpty()) -1 else body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        start()
    }
    private val decoded = mutableListOf<List<Byte>>()
    private val picture = ImageBitmap(2, 1)

    @AfterTest fun stop() = server.stop(0)

    private fun pictures(): ChatPictures {
        val url = "http://127.0.0.1:${server.address.port}"
        return ChatPictures("r/1", CIRISApiClient(url, "tok").pictureSource(url), { decoded += it.toList(); picture }, pause = { throw AssertionError("it would be asked for again") })
    }

    @Test
    fun theCopyIsAskedForByItsMessageAndDrawnOnce() = runBlocking {
        val p = pictures()
        p.bring("m1", "image/jpeg"); p.bring("m1", "image/jpeg")
        assertEquals(PictureStand.Here(2f, picture), p.stands.value["m1"])
        assertEquals(
            listOf("/v1/media/policy", "/v1/chat/r%2F1/files/m1/rendition?size=info&play=still", "/v1/chat/r%2F1/files/m1/rendition?size=display&play=still"),
            asked.toList(),
        )
        assertEquals(listOf(pixel.toList()), decoded.toList())
        assertNotNull(p.whole("m1"))
        assertTrue(asked.last().endsWith("size=display&play=still"))
    }

    /** The size a chat draws is asked for only where the node names it; the large view has the large one either way. */
    @Test
    fun theChatsOwnSizeIsTakenWhereTheNodeNamesIt() = runBlocking {
        for ((said, want) in listOf(""","rendition_sizes":["info","thumb","chat","display"]""" to "chat", ""","rendition_sizes":["info","thumb","display"]""" to "display", "" to "display")) {
            sizes = said
            val p = pictures()
            p.bring("m1", "image/jpeg")
            assertTrue(asked.last().endsWith("size=$want&play=still"), "$said: ${asked.last()}")
            p.whole("m1")
            assertTrue(asked.last().endsWith("size=display&play=still"))
        }
    }

    /** What is kept is no larger than what is drawn. */
    @Test
    fun aLargeCopyIsKeptSmaller() = runBlocking {
        val p = ChatPictures("r", Script({ PictureBytes(pixel, hex) }), { ImageBitmap(2048, 1536) })
        p.edge = 600
        p.bring("a", "image/jpeg")
        val kept = assertIs<PictureStand.Here>(p.stands.value["a"]).image
        assertEquals(600 to 450, kept.width to kept.height)
        assertEquals(2048, assertNotNull(p.whole("a")).width)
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
            assertEquals(PictureStand.None, p.stands.value["m1"], "$other")
            assertNull(p.whole("m1"), "$other")
        }
        assertEquals(emptyList(), decoded.toList())
    }

    /** Taken back, held, or no picture at all: the row says it, and nothing is asked for again. */
    @Test
    fun aNoIsFinal() = runBlocking {
        for (no in listOf(400, 403, 404, 410, 413, 415, 422)) {
            status = no
            asked.clear()
            val p = pictures()
            p.bring("m1", "image/jpeg")
            assertEquals(PictureStand.None, p.stands.value["m1"], "$no")
            val once = asked.size
            p.bring("m1", "image/jpeg")
            assertEquals(once, asked.size, "$no")
            // Held and let go again: the page has dropped it meanwhile, and it is asked for anew.
            p.only(emptySet())
            status = 200
            p.bring("m1", "image/jpeg")
            assertIs<PictureStand.Here>(p.stands.value["m1"], "$no")
        }
    }

    /** What the wire says while it is on its way, as the server's next build sends it: 409, with how much is there, or without. */
    @Test
    fun onItsWayIsReadByItsStatus() = runBlocking {
        val url = "http://127.0.0.1:${server.address.port}"
        val source = CIRISApiClient(url, "tok").pictureSource(url)
        status = 409
        for ((body, want) in listOf(
            """{"reason_id":"files.bytes_not_held","received":1200000,"size":3400000}""" to (1_200_000L to 3_400_000L),
            """{"reason_id":"files.chunks_pending"}""" to (null to null), "" to (null to null), """{"received":null,"size":"x"}""" to (null to null),
        )) {
            refusal = body
            val e = runCatching { source.copy("r", "m1", PICTURE_THUMB) }.exceptionOrNull()
            assertIs<PictureOnItsWay>(e, body)
            assertEquals(want to false, e.received to e.size to e.nobody, body)
        }
        refusal = """{"reason_id":"blob_no_candidate_holder"}"""
        assertTrue(assertIs<PictureOnItsWay>(runCatching { source.info("r", "m1") }.exceptionOrNull() ?: runCatching { source.copy("r", "m1", PICTURE_THUMB) }.exceptionOrNull()).nobody, "nobody could be asked")
    }

    private class Script(vararg val answers: () -> PictureBytes) : PictureSource {
        var n = 0
        var infos = 0
        override suspend fun served() = true
        override suspend fun info(room: String, id: String) = PictureInfo(300, 400).also { infos++ }
        override suspend fun copy(room: String, id: String, size: String) = answers[minOf(n++, answers.lastIndex)]()
    }

    /** It is asked for again as long as it can still come, sooner while it is on its way and later while nobody has it. */
    @Test
    fun whatIsOnItsWayIsAskedForAgainAndDrawnWhenItIsHere() = runBlocking {
        val waits = mutableListOf<Long>()
        val seen = mutableListOf<PictureStand?>()
        val s = Script(
            { throw PictureOnItsWay(null, null) }, { throw PictureOnItsWay(5, 10) }, { throw NodeRefusal("files.bytes_not_held", null, 404) },
            { throw NodeRefusal("files.bytes_not_held", null, 404) }, { throw java.io.IOException("no answer") }, { throw NodeRefusal(null, null, 503) },
            { throw PictureOnItsWay(9, 10) }, { throw PictureOnItsWay(null, null, nobody = true) }, { PictureBytes(pixel, hex) },
        )
        lateinit var p: ChatPictures
        p = ChatPictures("r", s, { picture }, pause = { waits += it; seen += p.stands.value["m1"] })
        p.bring("m1", "image/jpeg")
        assertEquals(PictureStand.Here(0.75f, picture), p.stands.value["m1"])
        assertEquals(listOf<Long>(1_000, 1_000, 60_000, 120_000, 300_000, 600_000, 1_000, 60_000), waits)
        assertEquals(PictureStand.Coming(0.75f), seen[0])
        assertEquals(PictureStand.Coming(0.75f, received = 5, size = 10), seen[1])
        assertEquals(PictureStand.Coming(0.75f, nobodyHere = true), seen[2])
        assertEquals(PictureStand.Coming(0.75f, received = 9, size = 10), seen[6])
        assertEquals(PictureStand.Coming(0.75f, nobodyHere = true), seen[7])
        assertEquals(1, s.infos, "its size is asked for once")
    }

    /** The row says how large it is: nothing is asked before the place is there. */
    @Test
    fun aSizeTheRowSaysIsNotAskedFor() = runBlocking {
        val s = Script({ PictureBytes(pixel, hex) })
        val p = ChatPictures("r", s, { picture })
        p.bring("f1", "image/jpeg", PictureInfo(200, 100, "1QcSHQRnh493V4dIh4eXh1h4kJUI"))
        assertEquals(0, s.infos)
        assertEquals(2f, assertIs<PictureStand.Here>(p.stands.value["f1"]).ratio)
    }

    /** Taken back while the page holds it: gone from memory with the next look at the room, and asked for no more. */
    @Test
    fun onlyWhatTheRoomStillHasIsKept() = runBlocking {
        val p = ChatPictures("r", Script({ PictureBytes(pixel, hex) }), { picture })
        p.bring("a", "image/jpeg"); p.bring("b", "image/png")
        p.only(setOf("b"))
        assertEquals(setOf("b"), p.stands.value.keys)
    }

    /** One that had to make room for newer ones comes back when its row does. */
    @Test
    fun aPictureThatMadeRoomComesAgain() = runBlocking {
        val s = Script({ PictureBytes(pixel, hex) })
        val p = ChatPictures("r", s, { picture }, keep = 2)
        for (id in listOf("a", "b", "c")) p.bring(id, "image/jpeg")
        assertEquals(setOf("b", "c"), p.stands.value.keys)
        p.bring("a", "image/jpeg")
        assertEquals(setOf("c", "a"), p.stands.value.keys)
    }

    /** What is saved is the file as it was sent, and it is given to no decoder; one that isn't what its digest says is not written. */
    @Test
    fun theOriginalIsSavedAndNotDecoded() = runBlocking {
        val png = java.io.ByteArrayOutputStream().also { javax.imageio.ImageIO.write(java.awt.image.BufferedImage(2, 2, 1), "png", it) }.toByteArray()
        fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
        val written = mutableListOf<Triple<String, String, List<Byte>>>()
        for ((digest, want) in listOf(sha(png) to PictureSaved.To("Downloads/p.png"), "00".repeat(32) to PictureSaved.Failed, null to PictureSaved.Failed)) {
            original = """{"attestation_id":"m1","name":"p.png","format":"image/png","sha256":${digest?.let { "\"$it\"" }},"data_base64":"${java.util.Base64.getEncoder().encodeToString(png)}"}"""
            val url = "http://127.0.0.1:${server.address.port}"
            val p = ChatPictures("r/1", CIRISApiClient(url, "tok").pictureSource(url), { throw AssertionError("decoded") }, write = { n, t, b -> written += Triple(n, t, b.toList()); "Downloads/$n" })
            assertEquals(want, p.save("m1", "photo"), "$digest")
        }
        assertEquals("/v1/chat/r%2F1/files/m1", asked.last())
        assertEquals(listOf(Triple("p.png", "image/png", png.toList())), written.toList())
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

    /**
     * The app was packed without what reads a picture (the Android library's list of libraries, 2026-12-25), or a large one finds no
     * memory: no Exception, and it costs that picture and not the app. The file's line stands, and the log says what it was.
     */
    @Test
    fun whatIsNoExceptionCostsThePictureAndIsInTheLog() = runBlocking {
        for (gone in listOf(NoClassDefFoundError("org/jetbrains/compose/resources/ImageResourcesKt"), OutOfMemoryError("Java heap space"), UnsatisfiedLinkError("skiko"))) {
            val name = gone::class.simpleName!!
            ai.ciris.mobile.shared.platform.DebugLogBuffer.clear()
            // Where it is read, and wherever else on the way it is thrown.
            val read = ChatPictures("r", Script({ PictureBytes(pixel, hex) }), { throw gone }, pause = { throw AssertionError("asked again") })
            read.bring("m1", "image/jpeg"); assertEquals(PictureStand.None, read.stands.value["m1"], name); assertEquals(null, read.whole("m1"))
            val asked = ChatPictures("r", Script({ throw gone }), { picture }, pause = { throw AssertionError("asked again") })
            asked.bring("m1", "image/jpeg"); assertEquals(PictureStand.None, asked.stands.value["m1"], name); assertEquals(null, asked.whole("m1"))
            val said = ai.ciris.mobile.shared.platform.DebugLogBuffer.getFiltered(tag = "ChatPictures").map { it.message }
            assertEquals(4, said.count { name in it }, "$said")
        }
    }
}
