package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ChatApi
import ai.ciris.mobile.shared.api.ChatWithPerson
import ai.ciris.mobile.shared.api.DriveApi
import ai.ciris.mobile.shared.api.FoundChat
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.chat.CegChatMessage
import ai.ciris.mobile.shared.models.chat.ChatCommunity
import ai.ciris.mobile.shared.models.chat.ChatInlineFile
import ai.ciris.mobile.shared.models.chat.ChatTranscript
import ai.ciris.mobile.shared.models.chat.RoomModeration
import ai.ciris.mobile.shared.models.chat.SendChatMessageResult
import ai.ciris.mobile.shared.models.drive.DriveEntry
import ai.ciris.mobile.shared.models.drive.DriveListing
import ai.ciris.mobile.shared.models.drive.OpenedFile
import ai.ciris.mobile.shared.models.drive.PictureInfo
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.models.federation.CommunityRoomMember
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.ChatPictures
import ai.ciris.mobile.shared.viewmodels.PictureBytes
import ai.ciris.mobile.shared.viewmodels.PictureOnItsWay
import ai.ciris.mobile.shared.viewmodels.PictureSource
import ai.ciris.mobile.shared.viewmodels.UserChatViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.security.MessageDigest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** **A photo of a room is drawn like a message, in its place from the start, and goes at once when it is taken back or held** (CSD-091 §2.6). */
class ChatPhotosDrawnTest {
    private val made = mutableListOf<ViewModel>()
    private var savedWords = LocalizationHelper.getManager()
    private val seen get() = FirstRunKit.registered

    @BeforeTest fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        savedWords = LocalizationHelper.getManager()
        LocalizationHelper.setManager(FirstRunKit.english)
        FirstRunKit.arm()
    }

    @AfterTest fun tearDown() {
        FirstRunKit.disarm()
        stopViewModels(made)
        LocalizationHelper.setManager(savedWords)
        Dispatchers.resetMain()
    }

    private class Room(var messages: List<CegChatMessage>, val takesFiles: Boolean = true) : ChatApi {
        override suspend fun find(nodeUrl: String, contactKeyId: String) = FoundChat(ChatWithPerson.CHAT, ROOM)
        override suspend fun open(nodeUrl: String, contactKeyId: String): ChatCommunity = throw IllegalStateException("opening a chat founds none")
        override suspend fun transcript(nodeUrl: String, communityId: String) = ChatTranscript(communityId = communityId, messages = messages, total = messages.size, ready = true, acceptsAttachments = takesFiles)
        override suspend fun send(nodeUrl: String, communityId: String, body: String) = SendChatMessageResult(attestationId = "x", communityId = communityId)
    }

    /** The node's copies: [part] of the picture is there, all of it, or a refusal. */
    private inner class Copies(var makes: Boolean = true) : PictureSource {
        var no: Exception? = null
        override suspend fun served() = makes
        override suspend fun info(room: String, id: String) = PictureInfo(400, 300, "1QcSHQRnh493V4dIh4eXh1h4kJUI")
        override suspend fun copy(room: String, id: String, size: String) = no?.let { throw it } ?: PictureBytes(BYTES, HEX)
        override suspend fun original(room: String, id: String) = OpenedFile(id, "text/plain", "a.txt", 5, sha("words".toByteArray()), "sha-256", java.util.Base64.getEncoder().encodeToString("words".toByteArray()))
    }

    private companion object {
        const val ROOM = "garden"
        val BYTES = byteArrayOf(7)
        fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
        val HEX = sha(BYTES)
        fun said(id: String, at: String, author: String = "bo-key", person: String = "bo") =
            CegChatMessage(attestationId = id, body = "words $id", author = author, authorPerson = person, attestingKeyId = "node", communityId = ROOM, authorKind = "person", assertedAt = at)
        fun photo(id: String, author: String = "bo-key", at: String = "2026-12-25T10:01:00Z", type: String = "image/jpeg") =
            DriveEntry("community", ROOM, id, author, at, "p-$id.jpg", type, "here")
    }

    private fun sky(): ImageBitmap = ImageBitmap(400, 300).also {
        val c = Canvas(it)
        c.drawRect(0f, 0f, 400f, 300f, Paint().apply { color = Color(0xFF6CA6D9) })
        c.drawRect(0f, 200f, 400f, 300f, Paint().apply { color = Color(0xFF6B8E4E) })
        c.drawCircle(androidx.compose.ui.geometry.Offset(300f, 70f), 30f, Paint().apply { color = Color(0xFFF6D860) })
    }

    private fun chat(room: Room, files: () -> List<DriveEntry>, copies: PictureSource, picture: String? = null, attach: Boolean = false, steps: (vm: UserChatViewModel, look: () -> Unit) -> Unit) {
        val drive = java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(DriveApi::class.java)) { _, m, _ ->
            if (m.name == "readDrive") DriveListing(entries = files()) else throw NodeRefusal(null, null, 404)
        } as DriveApi
        fun member(who: String, me: Boolean = false) = CommunityRoomMember("$who-key", person = who, servedName = who.replaceFirstChar { it.uppercase() }, isMe = me)
        val row = CommunityRoom(communityId = ROOM, name = "Garden", memberCount = 3, members = listOf(member("me", true), member("bo"), member("ada")), myKeyId = "me-key")
        val vm = UserChatViewModel(CIRISApiClient("http://x"), { "http://x" }, room, edition = { NodeEdition.EDITION_2 }, driveAt = { drive }, roomRow = { _, _ -> row }, contactNames = { emptyMap() }).also { made += it }
        FirstRunKit.Scene(420, 900, 1f) {
            FirstRunKit.Themed {
                ChatScreen(viewModel = vm, contactKeyId = null, communityId = ROOM, contactLabel = "Garden", memberCount = 3, roomFiles = if (!attach) null else ({ ai.ciris.mobile.shared.viewmodels.FilesViewModel(drive, ai.ciris.mobile.shared.viewmodels.FilesCohort.COMMUNITY, room = it).also { v -> made += v } }), pictures = { ChatPictures(it, copies, { sky() }, pause = { awaitCancellation() }, write = { n, _, _ -> "Downloads/$n" }) })
            }
        }.use { s ->
            s.frames(12)
            steps(vm) { s.frames(12) }
            System.getenv("CIRIS_CHAT_PREVIEW")?.let { dir -> picture?.let { FirstRunKit.writePng(s.frames(8), java.io.File(dir, "$it.png")) } }
        }
    }

    /** The digest is checked and the picture made on another thread: the page is drawn until [what] is so. */
    private fun until(look: () -> Unit, what: () -> Boolean) {
        var n = 0
        while (!what()) { check(n++ < 200) { "never happened; drawn: ${seen.mapValues { it.value.text }.toSortedMap()}" }; Thread.sleep(5); look() }
    }

    private fun opens(tag: String, look: () -> Unit) { until(look) { TestAutomation.triggerClick(tag) }; look() }

    private fun press(tag: String) = assertTrue(TestAutomation.triggerClick(tag), "$tag is not there to press: ${seen.keys.sorted()}")

    @Test
    fun aPhotoStandsInItsAuthorsRunAndOpensWhole() {
        val room = Room(listOf(said("m1", "2026-12-25T10:00:00Z"), said("m2", "2026-12-25T10:02:00Z")))
        chat(room, { listOf(photo("f1"), photo("f2", author = "me-key", at = "2026-12-25T10:03:00Z")) }, Copies(), picture = "photos") { _, look ->
            assertTrue("media_chat_photo.f1" in seen && "media_chat_picture.f1" in seen && "note_chat_file_added.f1" !in seen, "${seen.keys.sorted()}")
            // One run of Bo's: the time stands under its last alone.
            assertEquals(listOf("txt_chat_time.f2", "txt_chat_time.m2"), seen.keys.filter { it.startsWith("txt_chat_time.") }.sorted())
            // One's own, told by the room's row: this person wrote nothing here.
            fun right(tag: String) = seen.getValue(tag).let { it.x + it.w }
            assertTrue(right("media_chat_picture.f2") > right("media_chat_picture.f1") + 20, "${seen["media_chat_picture.f2"]} ${seen["media_chat_picture.f1"]}")
            opens("media_chat_picture.f1", look)
            assertTrue("sheet_chat_picture" in seen)
            press("btn_chat_picture_save"); until(look) { "txt_chat_picture_saved" in seen }
            assertEquals("Saved to Downloads/a.txt", seen["txt_chat_picture_saved"]?.text)
            press("btn_chat_picture_close"); look()
            assertFalse("sheet_chat_picture" in seen)
        }
    }

    @Test
    fun whileItIsOnItsWayItsPlaceIsKeptAndSaysHowMuchIsThere() {
        for ((no, want) in listOf(
            PictureOnItsWay(1_300_000, 3_600_000) to "1.2 MB of 3.4 MB", PictureOnItsWay(null, null) to "On its way", NodeRefusal("files.bytes_not_held", null, 404) to "Not here yet",
        )) {
            chat(Room(emptyList()), { listOf(photo("f1")) }, Copies().also { it.no = no }, picture = "photo-coming".takeIf { want.startsWith("1.2") }) { _, look ->
                until(look) { seen["txt_media_chat_picture.f1"]?.text == want }
                assertEquals(want, seen["txt_media_chat_picture.f1"]?.text, "${seen.keys.sorted()}")
                val b = seen.getValue("media_chat_picture.f1")
                assertEquals(4f / 3, b.w / b.h.toFloat(), 0.05f)
                assertFalse(TestAutomation.triggerClick("media_chat_picture.f1"), "there is nothing to open yet")
            }
        }
    }

    /** Every released node, any other file, and a picture nothing can be made of: the line, as before. */
    @Test
    fun whereNoPictureCanComeTheLineStays() {
        for ((what, copies, type) in listOf(
            Triple("no copies", Copies(makes = false), "image/jpeg"), Triple("no picture", Copies(), "application/pdf"),
            Triple("HEIC", Copies().also { it.no = NodeRefusal("drive.no_rendition", null, 415) }, "image/heic"),
        )) chat(Room(emptyList()), { listOf(photo("f1", type = type)) }, copies) { _, look ->
            until(look) { "note_chat_file_added.f1" in seen }
            assertTrue("note_chat_file_added.f1" in seen && "media_chat_photo.f1" !in seen, "$what: ${seen.keys.sorted()}")
        }
    }

    /** Taken back, held, or its row gone, while it is open whole: the view closes and the picture is in the chat no more. */
    @Test
    fun aPhotoThatIsTakenBackOrHeldIsGoneAtOnceTheLargeViewToo() {
        val held = photo("f1").copy(filename = null, mediaType = null, bytes = "unopened", nameUnread = true, unopenedReason = "withheld_by_moderation", moderation = RoomModeration(itemAttestationId = "f1", withheld = true))
        for ((what, after) in listOf("taken back" to listOf(photo("f1").copy(bytes = "withdrawn", filename = null, mediaType = null)), "held" to listOf(held), "gone" to emptyList())) {
            var now = listOf(photo("f1"))
            chat(Room(emptyList()), { now }, Copies()) { vm, look ->
                opens("media_chat_picture.f1", look)
                assertTrue("sheet_chat_picture" in seen, what)
                now = after
                vm.refreshRoomFiles(); look(); look()
                assertFalse("sheet_chat_picture" in seen || "media_chat_picture.f1" in seen, "$what: ${seen.keys.sorted()}")
            }
        }
    }

    /** Its size isn't known at first: when it is, whoever stood at the end of a long chat still sees the end of the photo, and whoever read further up is left where they are. */
    @Test
    fun whenThePlaceTakesItsSizeTheEndIsStillTheEnd() {
        val many = (10..40).map { said("m$it", "2026-12-25T09:$it:00Z") }
        val size = kotlinx.coroutines.CompletableDeferred<PictureInfo>()
        val slow = object : PictureSource by Copies() { override suspend fun info(room: String, id: String) = size.await() }
        chat(Room(many), { listOf(photo("f1")) }, slow) { _, look ->
            until(look) { "media_chat_picture.f1" in seen }
            fun bottom() = seen.getValue("media_chat_picture.f1").let { it.y + it.h }
            val before = bottom(); val high = seen.getValue("media_chat_picture.f1").h
            size.complete(PictureInfo(300, 500)); until(look) { seen["media_chat_picture.f1"]?.h != high }; look()
            assertTrue(seen.getValue("media_chat_picture.f1").h > high + 40, "premise: it grew")
            assertTrue(kotlin.math.abs(bottom() - before) <= 2, "$before, then ${bottom()}")
        }
    }

    /** Whoever has scrolled up to read is left where they are, whatever grows below or comes in. */
    @Test
    fun whoeverReadsFurtherUpIsNotMoved() {
        val many = (10..40).map { said("m$it", "2026-12-25T09:$it:00Z") }
        val size = kotlinx.coroutines.CompletableDeferred<PictureInfo>()
        val slow = object : PictureSource by Copies() { override suspend fun info(room: String, id: String) = size.await() }
        var files = listOf(photo("f1"))
        chat(Room(many), { files }, slow) { vm, look ->
            until(look) { "media_chat_picture.f1" in seen }
            ai.ciris.mobile.shared.testing.TestAutomationState.requestScroll("", "up", 1500, container = "chat_list"); repeat(8) { look() }
            // A row out of sight keeps a box of nothing: the first that has a height is the one at the top.
            fun first() = seen.filter { it.key.startsWith("chat_msg_m") && it.value.h > 0 && it.value.y > 60 }.minByOrNull { it.value.y }?.let { it.key to it.value.y }
            assertNotNull(first(), "${seen.filterKeys { it.startsWith("chat_msg") }}")
            val before = first()
            assertTrue("media_chat_picture.f1" !in seen || seen.getValue("media_chat_picture.f1").y > 900, "premise: the end is out of sight")
            files = listOf(photo("f1"), photo("f2", at = "2026-12-25T10:20:00Z")); vm.refreshRoomFiles()
            size.complete(PictureInfo(300, 500)); repeat(8) { look() }
            assertEquals(before, first())
        }
    }

    /** Two to four sent together are one block, whose size doesn't hang on the photos; each has its own press and its own menu. */
    @Test
    fun photosSentTogetherAreOneBlock() {
        for (n in 2..5) {
            val ids = (1..n).map { "f$it" }
            chat(Room(listOf(said("m1", "2026-12-25T10:00:00Z"))), { ids.mapIndexed { i, id -> photo(id, at = "2026-12-25T10:01:0${i}Z") } }, Copies(), picture = "photos-$n") { _, look ->
                until(look) { ids.all { "media_chat_picture.$it" in seen } }
                val b = ids.map { seen.getValue("media_chat_picture.$it") }
                assertTrue(b[1].x > b[0].x + 100 && b[1].y == b[0].y, "$n: beside each other: $b")
                assertEquals(listOf("txt_chat_time.f${if (n == 5) 5 else 1}"), seen.keys.filter { it.startsWith("txt_chat_time.") }, "$n: the time stands once, under all")
                if (n == 3) assertTrue(b[2].x == b[1].x && b[2].y > b[1].y && b[0].h > b[1].h * 1.8, "$b")
                if (n == 4) assertTrue(b[2].x == b[0].x && b[3].x == b[1].x && b[2].y == b[3].y && b[2].y > b[0].y, "$b")
                press("card_menu_f2"); look(); press("mi_chat_photo_open_f2"); look()
                assertEquals("p-f2.jpg", seen["sheet_chat_picture"]?.text)
                assertEquals("2 of $n", seen["txt_chat_picture_position"]?.text)
                repeat(n - 2) { press("btn_chat_picture_next"); repeat(4) { look() } }
                until(look) { seen["sheet_chat_picture"]?.text == "p-f$n.jpg" }
                assertFalse("btn_chat_picture_next" in seen, "$n: there is no next")
                press("btn_chat_picture_before"); until(look) { seen["sheet_chat_picture"]?.text == "p-f${n - 1}.jpg" }
                press("btn_chat_picture_close"); look()
                assertFalse("sheet_chat_picture" in seen)
            }
        }
    }

    /** One of a block that is taken back leaves it, and the view that has it open closes; the others stand in the block that is left. */
    @Test
    fun aPhotoTakenBackLeavesItsBlock() {
        var now = listOf(photo("f1"), photo("f2"), photo("f3"))
        chat(Room(emptyList()), { now }, Copies()) { vm, look ->
            opens("media_chat_picture.f2", look)
            now = listOf(photo("f1"), photo("f2").copy(bytes = "withdrawn", filename = null, mediaType = null), photo("f3"))
            vm.refreshRoomFiles(); until(look) { "sheet_chat_picture" !in seen }
            assertTrue("media_chat_picture.f2" !in seen && "media_chat_picture.f1" in seen && "media_chat_picture.f3" in seen, "${seen.keys.sorted()}")
        }
    }

    private fun jpeg(name: String): ByteArray {
        val i = java.awt.image.BufferedImage(300, 200, 1).apply { createGraphics().apply { color = java.awt.Color(name.hashCode() or 0x404040); fillRect(0, 0, 300, 200); dispose() } }
        return java.io.ByteArrayOutputStream().also { javax.imageio.ImageIO.write(i, "jpg", it) }.toByteArray()
    }

    /** Photos chosen: each can be taken out again, what they say is said, and there are two ways to send them, or one where they say nothing. */
    @Test
    fun chosenPhotosSayWhatTheyHoldBeforeTheyGo() {
        val said = { b: ByteArray -> b.copyOf(2) + byteArrayOf(-1, 0xe1.toByte(), 0, 70) + ("http://ns.adobe.com/xap/1.0/\u0000 exif:GPSLatitude xmp:CreateDate ".padEnd(68)).toByteArray() + b.copyOfRange(2, b.size) }
        chat(Room(listOf(said("m1", "2026-12-25T10:00:00Z"))), { emptyList() }, Copies(), picture = "photos-chosen") { vm, look ->
            val p = assertNotNull(vm.photosToSend())
            p.choose(listOf(ai.ciris.mobile.shared.platform.PickedPhoto("a.jpg", jpeg("a")), ai.ciris.mobile.shared.platform.PickedPhoto("b.jpg", jpeg("b"))), 0)
            until(look) { "btn_chat_photo_send" in seen }
            assertTrue("btn_chat_photo_with" !in seen && "txt_chat_photos_say" !in seen, "they say nothing: one button, and no word")
            p.choose(listOf(ai.ciris.mobile.shared.platform.PickedPhoto("c.jpg", said(jpeg("c")))), 1)
            until(look) { "btn_chat_photo_without" in seen }
            assertTrue("btn_chat_photo_with" in seen && "btn_chat_photo_send" !in seen, "${seen.keys.sorted()}")
            assertEquals("These photos also contain: the place, the time", seen["txt_chat_photos_say"]?.text)
            assertTrue("btn_chat_send" !in seen, "there is one way to send while they wait for the choice")
            assertEquals("Photos this device couldn't read: 1", seen["txt_chat_photos_unread"]?.text)
            val one = seen.getValue("btn_chat_photo_without"); val other = seen.getValue("btn_chat_photo_with")
            assertEquals(one.h, other.h, "neither is the larger")
            assertTrue(vm.hasUnsent, "leaving the app asks about them")
            press("btn_chat_photo_remove.3"); look()
            for (k in 1..2) { press("btn_chat_photo_remove.$k"); look() }
            assertTrue("btn_chat_send" in seen && "card_chat_photos" !in seen, "none chosen: the field's own is back")
            p.choose(listOf(ai.ciris.mobile.shared.platform.PickedPhoto("a.jpg", jpeg("a")), ai.ciris.mobile.shared.platform.PickedPhoto("b.jpg", jpeg("b"))), 0); until(look) { "btn_chat_photo_send" in seen }
            assertTrue("btn_chat_photo_send" in seen && "btn_chat_photo_with" !in seen, "the one that said something is out: ${seen.keys.sorted()}")
            p.choose(listOf(ai.ciris.mobile.shared.platform.PickedPhoto("c.jpg", said(jpeg("c")))), 0); until(look) { "btn_chat_photo_with" in seen }
        }
    }

    /** On the smallest phone, with large text and in every language, both buttons are there whole: beside each other or one under the other. */
    @Test
    fun bothWaysToSendFitOnASmallPhone() {
        val said = jpeg("c").let { b -> b.copyOf(2) + byteArrayOf(-1, 0xe1.toByte(), 0, 70) + ("http://ns.adobe.com/xap/1.0/\u0000 exif:GPSLatitude xmp:CreateDate ".padEnd(68)).toByteArray() + b.copyOfRange(2, b.size) }
        val p = ai.ciris.mobile.shared.viewmodels.PhotosToSend(kotlinx.coroutines.CoroutineScope(Dispatchers.Default), write = { _, _, _ -> }, sent = {})
        p.choose(listOf(ai.ciris.mobile.shared.platform.PickedPhoto("c.jpg", said)), 0)
        while (p.photos.value.isEmpty()) Thread.sleep(5)
        val home = java.io.File(System.getProperty("java.io.tmpdir"), "ciris-photo-words-${java.util.UUID.randomUUID()}")
        val kept = ai.ciris.mobile.shared.testhome.MemoryPreferences()
        val words = ai.ciris.mobile.shared.localization.LocalizationManager(kotlinx.coroutines.CoroutineScope(Dispatchers.Default), ai.ciris.mobile.shared.platform.SecureStorage(home, home) { kept }, ai.ciris.mobile.shared.localization.LocalizationResourceLoader()).also { kotlinx.coroutines.runBlocking { it.initialize() } }
        val languages = listOf("en", "de", "ru", "ta", "my", "ar", "fr", "sw")
        kotlinx.coroutines.runBlocking { words.preloadLanguages(languages) }
        for (language in languages) for (scale in listOf(1f, 1.6f)) {
            words.setLanguage(language)
            while (words.getString("mobile.chat_photo_with") != kotlinx.coroutines.runBlocking { words.getStringInLanguage(language, "mobile.chat_photo_with") }) Thread.sleep(5)
            LocalizationHelper.setManager(words)
            seen.clear()
            FirstRunKit.Scene(320, 700, 1f, scale) { FirstRunKit.Themed { ai.ciris.mobile.shared.ui.primitives.InTheLanguage(words) { ChatPhotosStrip(p, open = true) } } }.use { s ->
                s.frames(6)
                if (language == "en") assertEquals("This photo also contains: the place, the time", seen["txt_chat_photos_say"]?.text)
                val a = seen.getValue("btn_chat_photo_without"); val b = seen.getValue("btn_chat_photo_with")
                for (x in listOf(a, b)) assertTrue(x.x >= 0 && x.x + x.w <= 320 && x.h >= 44, "$language $scale: $x")
                assertTrue(a.x + a.w <= b.x || b.x + b.w <= a.x || a.y + a.h <= b.y, "$language $scale: one over the other: $a $b")
            }
        }
    }

    /** The photos over the field take room from the chat: its end stays in sight, not behind them. */
    @Test
    fun theEndStaysInSightWhenPhotosAreChosen() {
        chat(Room((10..40).map { said("m$it", "2026-12-25T09:$it:00Z") }), { emptyList() }, Copies()) { vm, look ->
            fun bottom() = seen.getValue("chat_msg_m40").let { it.y + it.h }
            assertTrue(bottom() <= seen.getValue("input_chat_body").y)
            assertNotNull(vm.photosToSend()).choose(listOf(ai.ciris.mobile.shared.platform.PickedPhoto("a.jpg", jpeg("a"))), 0)
            until(look) { "btn_chat_photo_send" in seen }; repeat(4) { look() }
            assertTrue(bottom() <= seen.getValue("card_chat_photos").y, "${seen["chat_msg_m40"]} ${seen["card_chat_photos"]}")
        }
    }

    /** Photo is offered only where the node makes copies: elsewhere nobody would see it. The sign opens the files at once there, as before. */
    @Test
    fun photoIsOfferedOnlyWhereItCanBeShown() {
        // A 0.6 node's messages carry no file of the room: the sign is there for Photo all the same, and not there where neither can be.
        for ((makes, takes) in listOf(true to true, true to false, false to true, false to false)) chat(Room(emptyList(), takes), { emptyList() }, Copies(makes), attach = true) { _, look ->
            repeat(4) { look() }
            assertEquals(makes || takes, "btn_chat_attach" in seen, "$makes $takes")
            if (!makes && !takes) return@chat
            press("btn_chat_attach"); look()
            assertEquals(makes, "btn_chat_photo" in seen && "btn_chat_attach_file" in seen, "$makes $takes: ${seen.keys.sorted()}")
            assertEquals(!makes, "chat_room_files_panel" in seen)
        }
    }

    /** The same for a small one that rode in its message. */
    @Test
    fun aMessagesPictureThatIsTakenBackClosesTheLargeViewToo() {
        val m = said("m1", "2026-12-25T10:00:00Z").copy(body = "", file = ChatInlineFile("s.png", "image/png", 90))
        val room = Room(listOf(m))
        chat(room, { emptyList() }, Copies()) { vm, look ->
            opens("media_chat_picture.m1", look)
            assertTrue("sheet_chat_picture" in seen)
            room.messages = listOf(m.copy(file = null, status = CegChatMessage.STATUS_WITHDRAWN))
            vm.refresh(); until(look) { "sheet_chat_picture" !in seen }
            assertFalse("sheet_chat_picture" in seen || "media_chat_picture.m1" in seen, "${seen.keys.sorted()}")
        }
    }
}
