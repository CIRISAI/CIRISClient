package ai.ciris.mobile.shared.ui.screens.files

import ai.ciris.mobile.shared.api.DriveApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.models.drive.DriveEntry
import ai.ciris.mobile.shared.models.drive.DriveListing
import ai.ciris.mobile.shared.models.drive.DriveRoom
import ai.ciris.mobile.shared.models.drive.FileWrite
import ai.ciris.mobile.shared.models.drive.FileWritten
import ai.ciris.mobile.shared.models.drive.Note
import ai.ciris.mobile.shared.models.drive.NoteListing
import ai.ciris.mobile.shared.models.drive.OpenedFile
import ai.ciris.mobile.shared.models.drive.PictureInfo
import ai.ciris.mobile.shared.platform.PickedPhoto
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.ChatPictures
import ai.ciris.mobile.shared.viewmodels.FilesCohort
import ai.ciris.mobile.shared.viewmodels.FilesViewModel
import ai.ciris.mobile.shared.viewmodels.NoteRow
import ai.ciris.mobile.shared.viewmodels.NotesState
import ai.ciris.mobile.shared.viewmodels.NotesViewModel
import ai.ciris.mobile.shared.viewmodels.PictureBytes
import ai.ciris.mobile.shared.viewmodels.PictureSource
import ai.ciris.mobile.shared.viewmodels.noteRows
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.security.MessageDigest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** **A photo or a file put into Notes to self stands there in its order and in Files, and is one thing** (CSD-008 section 2.1, CSD-007). */
class NotesFilesDrawnTest {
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

    /** The person's own room: what is written stands in it, what is withdrawn is gone. */
    private class Own(val notes: MutableList<Note> = mutableListOf(), val files: MutableList<DriveEntry> = mutableListOf()) : DriveApi {
        var filesNo: Exception? = null
        val removed = mutableListOf<String>()
        var clock = 30
        override suspend fun readNotes() = NoteListing(notes = notes.toList(), selfRoomsNamed = listOf(ROOM))
        override suspend fun writeNote(body: String) { notes += note("n${clock}", body, "2026-12-25T10:${clock++}:00Z") }
        override suspend fun readDrive(cohort: String?, roomId: String?, limit: Int, after: String?): DriveListing {
            filesNo?.let { throw it }
            // The route lists the notes too: they are not files.
            return DriveListing(rooms = listOf(DriveRoom("self", ROOM)), entries = files + notes.map { DriveEntry("self", ROOM, it.attestationId, ME, it.assertedAt, null, "text/plain", "here") })
        }
        override suspend fun readMediaPolicy(): ai.ciris.mobile.shared.models.drive.MediaPolicy = throw NodeRefusal(null, null, 404)
        override suspend fun readCustody(attestationId: String, cohort: String, roomId: String?): ai.ciris.mobile.shared.models.drive.CustodyAnswer = throw NodeRefusal(null, null, 404)
        override suspend fun readFile(attestationId: String, cohort: String, roomId: String?) = OpenedFile(attestationId, "text/plain", "a.txt", bytesBase64 = "aGVsbG8=")
        override suspend fun writeFile(write: FileWrite): FileWritten {
            assertEquals("self" to null, write.cohort to write.roomId)
            files += file("w$clock", "2026-12-25T10:${clock++}:00Z", write.filename!!, write.mediaType)
            return FileWritten("w", addressed = true, cohort = "self", room = ROOM, tier = "Self", crossed = true)
        }
        override suspend fun withdrawFile(attestationId: String, cohort: String, roomId: String?) { removed += attestationId; files.removeAll { it.attestationId == attestationId } }
    }

    private class Copies(val makes: Boolean = true, val sizeComes: kotlinx.coroutines.CompletableDeferred<Unit>? = null) : PictureSource {
        val asked = java.util.concurrent.CopyOnWriteArraySet<String>()
        override suspend fun served() = makes
        override suspend fun info(room: String, id: String): PictureInfo { sizeComes?.await(); return PictureInfo(400, 300, null) }
        override suspend fun copy(room: String, id: String, size: String): PictureBytes { asked += "$room $size"; return PictureBytes(BYTES, HEX) }
        override suspend fun original(room: String, id: String) = throw NodeRefusal(null, null, 404)
    }

    private companion object {
        const val ROOM = "own"
        const val ME = "me-key"
        val BYTES = byteArrayOf(7)
        val HEX = MessageDigest.getInstance("SHA-256").digest(BYTES).joinToString("") { "%02x".format(it) }
        fun note(id: String, body: String, at: String) = Note(id, at, ME, body, "open", viewerOps = listOf("supersede", "withdraw"))
        fun file(id: String, at: String, name: String = "$id.jpg", type: String = "image/jpeg") = DriveEntry("self", ROOM, id, ME, at, name, type, "here")
        fun day(minute: Int, second: Int = 0) = "2026-12-25T10:%02d:%02dZ".format(minute, second)
    }

    private fun sky() = ImageBitmap(400, 300).also {
        val c = Canvas(it)
        c.drawRect(0f, 0f, 400f, 300f, Paint().apply { color = Color(0xFF6CA6D9) })
        c.drawRect(0f, 200f, 400f, 300f, Paint().apply { color = Color(0xFF6B8E4E) })
    }

    private fun page(own: Own, copies: Copies = Copies(), high: Int = 900, picture: String? = null, steps: (NotesViewModel, FilesViewModel, () -> Unit) -> Unit) {
        val vm = NotesViewModel(own).also { made += it }
        val files = FilesViewModel(own, FilesCohort.SELF).also { made += it }
        FirstRunKit.Scene(420, high, 1f) {
            FirstRunKit.Themed { NotesScreen(vm, files = files, pictures = { ChatPictures(it, copies, { sky() }, pause = { awaitCancellation() }) }) }
        }.use { s ->
            s.frames(12)
            steps(vm, files) { s.frames(12) }
            System.getenv("CIRIS_CHAT_PREVIEW")?.let { dir -> picture?.let { FirstRunKit.writePng(s.frames(8), java.io.File(dir, "$it.png")) } }
        }
    }

    private fun until(look: () -> Unit, what: () -> Boolean) {
        var n = 0
        while (!what()) { check(n++ < 200) { "never happened; drawn: ${seen.mapValues { it.value.text }.toSortedMap()}" }; Thread.sleep(5); look() }
    }

    private fun press(tag: String) = assertTrue(TestAutomation.triggerClick(tag), "$tag is not there to press: ${seen.keys.sorted()}")
    private fun top(tag: String) = seen.getValue(tag).y

    @Test
    fun photosAndFilesStandAmongTheNotesInTheirOrder() {
        val own = Own(
            mutableListOf(note("a", "The hedge is cut.", day(0)), note("b", "Paint the gate.", day(10))),
            mutableListOf(file("p1", day(5)), file("p2", day(5, 3)), file("list", day(12), "list.pdf", "application/pdf")),
        )
        val copies = Copies()
        page(own, copies, picture = "notes") { _, _, look ->
            until(look) { copies.asked.isNotEmpty() && "media_chat_photo.p2" in seen }; look()
            assertTrue(top("notes_row_a") < top("media_chat_photo.p1") && top("media_chat_photo.p1") < top("notes_row_b") && top("notes_row_b") < top("btn_notes_file_open.list"), "${seen.keys.sorted()}")
            // Two put in together: one block, beside each other.
            assertEquals(top("media_chat_photo.p1"), top("media_chat_photo.p2"))
            assertTrue(copies.asked.all { it.startsWith("$ROOM ") }, "${copies.asked}")
            until(look) { TestAutomation.triggerClick("media_chat_picture.p2") }; look()
            assertEquals("2 of 2", seen["txt_chat_picture_position"]?.text)
            press("btn_chat_picture_close"); look()
        }
    }

    /** Removed here it is gone from Files, and the question says both; removed there it is gone from here. */
    @Test
    fun removedInOnePlaceItIsGoneFromBoth() {
        val own = Own(mutableListOf(note("a", "words", day(0))), mutableListOf(file("p1", day(5)), file("list", day(6), "list.pdf", "application/pdf")))
        page(own) { _, files, look ->
            until(look) { "media_chat_photo.p1" in seen }
            press("btn_notes_file_menu.p1"); look(); press("btn_notes_file_remove.p1"); look()
            assertEquals("It is in Notes to self and in Files, and goes from both.", seen["txt_files_remove_both"]?.text)
            assertTrue(own.removed.isEmpty(), "asked first")
            until(look) { TestAutomation.triggerClick(FilesTags.WITHDRAW_CONFIRM) }
            until(look) { "media_chat_photo.p1" !in seen }
            assertEquals(listOf("p1"), own.removed)
            assertTrue("notes_row_a" in seen && "btn_notes_file_open.list" in seen, "only that one: ${seen.keys.sorted()}")
            assertEquals(listOf("list"), assertIs<ai.ciris.mobile.shared.viewmodels.FilesState.Listed>(files.state.value).groups.flatMap { g -> g.entries.map { it.attestationId } })
            press("btn_file_act_result_close"); look()
            // From Files, over the page.
            press("btn_notes_file_open.list"); look()
            assertTrue("card_notes_files" in seen)
            files.closeFile(); look()
            files.askWithdraw(own.files.single()); look()
            assertEquals("It is in Notes to self and in Files, and goes from both.", seen["txt_files_remove_both"]?.text)
            until(look) { TestAutomation.triggerClick(FilesTags.WITHDRAW_CONFIRM) }; look()
            files.dismissAct(); look()
            press("btn_notes_files_close")
            until(look) { "btn_notes_file_open.list" !in seen && "notes_row_a" in seen }
        }
    }

    /** The chat's field: the paperclip with Photo and File, the photos over it, and what is typed stays for its own note. */
    @Test
    fun aPhotoIsPutInFromTheFieldAndTheWordsStay() {
        val own = Own(mutableListOf(note("a", "words", day(0))))
        page(own, picture = "notes-put-in") { vm, _, look ->
            until(look) { "btn_notes_attach" in seen }
            press("btn_notes_attach"); look()
            assertTrue("btn_notes_photo" in seen && "btn_notes_file" in seen, "${seen.keys.sorted()}")
            vm.photosToSend.choose(listOf(PickedPhoto("garden.jpg", jpeg())), 0)
            until(look) { "btn_chat_photo_send" in seen }
            assertFalse("btn_note_save" in seen, "one way to send at a time")
            assertTrue(vm.hasUnsent)
            press("btn_chat_photo_send")
            until(look) { seen.keys.any { it.startsWith("media_chat_photo.w") } }
            assertEquals("garden.jpg", own.files.single().filename)
            assertTrue("btn_note_save" in seen && "card_chat_photos" !in seen && !vm.hasUnsent, "${seen.keys.sorted()}")
            assertTrue(seen.keys.first { it.startsWith("media_chat_photo.w") }.let { top(it) } > top("notes_row_a"))
        }
    }

    /** No copies, no photo: the paperclip opens the files at once, and a photo that is there is a row with its name. */
    @Test
    fun whereNoCopiesAreMadeTheSignOpensTheFiles() {
        page(Own(files = mutableListOf(file("p1", day(5)))), Copies(makes = false)) { _, _, look ->
            until(look) { "btn_notes_file_open.p1" in seen }
            assertFalse("media_chat_photo.p1" in seen || "notes_empty" in seen)
            press("btn_notes_attach"); look()
            assertTrue("card_notes_files" in seen && "btn_notes_photo" !in seen, "${seen.keys.sorted()}")
        }
    }

    /** The notes came and the files didn't: the notes stand, and it is said. With no notes nothing is known: never "No notes yet". */
    @Test
    fun filesThatDidntComeAreSaid() {
        page(Own(mutableListOf(note("a", "words", day(0)))).also { it.filesNo = NodeRefusal(null, null, 503) }) { _, _, look ->
            until(look) { "txt_notes_files_unread" in seen }
            assertTrue("notes_row_a" in seen)
        }
        seen.clear()
        page(Own().also { it.filesNo = NodeRefusal(null, null, 503) }) { _, _, look ->
            until(look) { "notes_error" in seen }
            assertFalse("notes_empty" in seen)
        }
        seen.clear()
        page(Own()) { _, _, look -> until(look) { "notes_empty" in seen } }
    }

    /** A photo is put in while the page stands: nothing goes away and comes back, and a read that fails leaves what is there. */
    @Test
    fun theListStaysWhileItIsReadAgain() {
        val own = Own(mutableListOf(note("a", "words", day(0))))
        val vm = NotesViewModel(own).also { made += it; it.refresh() }
        val was = mutableListOf<NotesState>()
        val job = vm.state.onEach { was += it }.launchIn(kotlinx.coroutines.CoroutineScope(Dispatchers.Unconfined))
        own.files += file("p1", day(5)); vm.fileChanged()
        assertEquals(1, assertIs<NotesState.Listed>(vm.state.value).files.size)
        assertFalse(NotesState.Loading in was, "$was")
        job.cancel()
    }

    /** Opens at its end, and whoever stands there still does when photos are chosen over the field. */
    @Test
    fun thePageOpensAtItsEnd() {
        page(Own((0..39).map { note("n$it", "line $it", day(it)) }.toMutableList()), high = 700) { vm, _, look ->
            until(look) { "notes_row_n39" in seen }
            fun bottom() = seen.getValue("notes_row_n39").let { it.y + it.h }
            assertTrue(bottom() <= seen.getValue("input_note").y)
            vm.photosToSend.choose(listOf(PickedPhoto("a.jpg", jpeg())), 0)
            until(look) { "btn_chat_photo_send" in seen }; repeat(4) { look() }
            assertTrue(bottom() <= seen.getValue("card_chat_photos").y, "${seen["notes_row_n39"]} ${seen["card_chat_photos"]}")
        }
    }

    /** Seen on a real node after closing and opening: a photo further up gets its height later, and the page still stands at its end. */
    @Test
    fun aPhotoThatGrowsLaterDoesNotPushTheEndAway() {
        val size = kotlinx.coroutines.CompletableDeferred<Unit>()
        val own = Own((1..3).map { note("n$it", "line $it", day(it)) }.toMutableList(), (1..4).map { file("p$it", "2026-12-25T09:0$it:00Z") }.toMutableList())
        page(own, Copies(sizeComes = size), high = 700) { _, _, look ->
            until(look) { "notes_row_n3" in seen }; repeat(6) { look() }
            size.complete(Unit); until(look) { seen.keys.any { it.startsWith("media_chat_picture.") } }; repeat(40) { look(); Thread.sleep(2) }
            val last = seen.getValue("notes_row_n3")
            assertTrue(last.y + last.h <= seen.getValue("input_note").y, "$last ${seen["input_note"]}")
        }
    }

    /** Signed out, nothing chosen or read stays for whoever comes next. */
    @Test
    fun nothingStaysAfterSigningOut() {
        val vm = NotesViewModel(Own(mutableListOf(note("a", "words", day(0))))).also { made += it; it.refresh() }
        vm.photosToSend.choose(listOf(PickedPhoto("a.jpg", jpeg())), 0)
        var n = 0; while (vm.photosToSend.photos.value.isEmpty()) { check(n++ < 400); Thread.sleep(5) }
        vm.clearSessionState()
        assertTrue(vm.photosToSend.photos.value.isEmpty() && vm.state.value == NotesState.Loading && vm.room.value == null && !vm.hasUnsent)
    }

    /** The node speaks of London's time; the page says the person's, across midnight too. */
    @Test
    fun theTimeIsThePersonsOwn() {
        fun here(at: String, zone: String) = ai.ciris.mobile.shared.ceg.timeHere(at, kotlinx.datetime.TimeZone.of(zone))
        assertEquals("2026-12-25 11:05", here("2026-12-25T10:05:33.555+00:00", "Europe/Berlin"))
        assertEquals("2026-12-24 21:05", here("2026-12-25T03:05:00Z", "America/Chicago"))
        assertEquals("soon", here("soon", "Europe/Berlin"))
    }

    @Test
    fun aFileStandsAfterTheLastNoteThatIsNoYounger() {
        fun ids(rows: List<NoteRow>) = rows.map { r -> when (r) { is NoteRow.Words -> r.note.attestationId; is NoteRow.Files -> r.files.joinToString("+") { it.attestationId } } }
        val notes = listOf(note("a", "x", day(0)), note("edited", "x", day(50)), note("b", "x", day(10)))
        // An edited note keeps its place; same second: the note first; no time that can be read: at the end.
        assertEquals(listOf("before", "a", "early", "edited", "b", "late"), ids(noteRows(notes, listOf(file("late", day(55)), file("early", day(5)), file("before", "2026-12-25T09:00:00Z")), { true })))
        assertEquals(listOf("a", "same", "b"), ids(noteRows(listOf(note("a", "x", day(0)), note("b", "x", day(10))), listOf(file("same", day(0))), { true })))
        assertEquals(listOf("a", "odd"), ids(noteRows(listOf(note("a", "x", day(0))), listOf(file("odd", "?")), { true })))
        // Together: a run of photos; a file between them ends it, and so do more than ten seconds and a note.
        val run = listOf(file("p1", day(1)), file("p2", day(1, 4)), file("doc", day(1, 6)), file("p3", day(1, 8)), file("p4", day(1, 30)))
        assertEquals(listOf("p1+p2", "doc", "p3", "p4"), ids(noteRows(emptyList(), run, { it.attestationId != "doc" })))
        assertEquals(listOf("p1", "n", "p2"), ids(noteRows(listOf(note("n", "x", day(1, 2))), run.take(2), { true })))
    }

    private fun jpeg(): ByteArray {
        val i = java.awt.image.BufferedImage(300, 200, 1).apply { createGraphics().apply { color = java.awt.Color(0x6090C0); fillRect(0, 0, 300, 200); dispose() } }
        return java.io.ByteArrayOutputStream().also { javax.imageio.ImageIO.write(i, "jpg", it) }.toByteArray()
    }
}
