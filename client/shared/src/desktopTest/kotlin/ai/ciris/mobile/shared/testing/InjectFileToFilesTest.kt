package ai.ciris.mobile.shared.testing

import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.screens.files.FilesTags
import ai.ciris.mobile.shared.ui.screens.files.NotesTags
import io.ktor.utils.io.toByteArray
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * `/inject-file` with `target: files` (CIRISClient#395): the Files screen's add
 * takes an injected file as if the person had picked it.
 *
 * On Files the press is the act (CSD-007 `add`), so the route ARMS the add and
 * the runner presses it; the press takes the armed file in place of the picker.
 * The "Files screen" here is a registered `btn_files_add` whose press does what
 * FilesScreen's does: take the armed file, else open the picker.
 */
class InjectFileToFilesTest {

    private val uploaded = mutableListOf<Triple<String, Long, ByteArray>>()
    private var pickerOpened = 0

    private fun aFilesScreenWithItsAdd() {
        TestAutomation.registerClickHandler(FilesTags.ADD) {
            val armed = TestAutomationState.takeArmedDriveFile()
            if (armed == null) {
                pickerOpened++
            } else {
                val bytes = runBlocking { armed.open().toByteArray() }
                uploaded += Triple(armed.name, armed.sizeBytes, bytes)
            }
        }
    }

    private fun file(
        name: String,
        b64: String = "aGVsbG8=",
        size: Long = 5,
        target: String = InjectFileRequest.TARGET_FILES,
    ) = InjectFileRequest(name, "text/plain", b64, size, target)

    @BeforeTest fun setUp() {
        TestAutomationState.takeArmedDriveFile()
        TestAutomation.clearFileInjectionRequest()
    }

    @AfterTest fun tearDown() {
        TestAutomation.unregisterClickHandler(FilesTags.ADD)
        TestAutomationState.takeArmedDriveFile()
        TestAutomation.clearFileInjectionRequest()
    }

    @Test
    fun the_route_names_the_tag_the_screen_draws() {
        assertEquals(FilesTags.ADD, TestAutomationHandler.FILES_ADD_TAG)
    }

    @Test
    fun an_armed_file_is_what_the_next_press_of_add_uploads_and_only_that_press() = runBlocking<Unit> {
        aFilesScreenWithItsAdd()
        val r = TestAutomationHandler.handleInjectFile(file("notes.txt"))
        assertTrue(r.success, r.error)
        assertTrue(TestAutomation.triggerClick(FilesTags.ADD))
        assertEquals(listOf("notes.txt"), uploaded.map { it.first })
        assertContentEquals("hello".encodeToByteArray(), uploaded.single().third)
        assertEquals(5L, uploaded.single().second, "the declared length is the bytes' length")
        assertEquals(0, pickerOpened, "an armed press does not open the picker")
        assertTrue(TestAutomation.triggerClick(FilesTags.ADD))
        assertEquals(1, pickerOpened, "the file is taken once; the next press is the picker's")
        assertEquals(1, uploaded.size)
    }

    /** Photo in a chat and in Notes to self takes the armed file too, in place of the system's picker. */
    @Test
    fun a_photo_can_be_armed_wherever_photo_is_drawn() = runBlocking<Unit> {
        assertEquals(NotesTags.PHOTO, TestAutomationHandler.NOTES_PHOTO_TAG)
        for (tag in listOf(TestAutomationHandler.CHAT_PHOTO_TAG, NotesTags.PHOTO)) {
            TestAutomation.registerClickHandler(tag) { TestAutomationState.takeArmedDriveFile()?.let { uploaded += Triple(it.name, it.sizeBytes, ByteArray(0)) } }
            try {
                val r = TestAutomationHandler.handleInjectFile(file("photo.jpg"))
                assertTrue(r.success, r.error); assertEquals(tag, r.element)
                assertTrue(TestAutomation.triggerClick(tag))
            } finally {
                TestAutomation.unregisterClickHandler(tag)
            }
        }
        assertEquals(2, uploaded.size)
    }

    @Test
    fun with_no_add_drawn_it_says_so_and_arms_nothing() = runBlocking<Unit> {
        val r = TestAutomationHandler.handleInjectFile(file("notes.txt"))
        assertFalse(r.success)
        assertTrue((r.error ?: "").contains("btn_files_add"), r.error ?: "")
        assertNull(TestAutomationState.armedDriveFile.value)
    }

    @Test
    fun a_files_injection_never_reaches_the_chat_paperclip() = runBlocking<Unit> {
        aFilesScreenWithItsAdd()
        assertTrue(TestAutomationHandler.handleInjectFile(file("notes.txt")).success)
        assertNull(TestAutomation.fileInjectionRequests.value)
        assertNotNull(TestAutomationState.armedDriveFile.value)
    }

    @Test
    fun not_base64_and_an_unknown_target_are_refused() = runBlocking<Unit> {
        aFilesScreenWithItsAdd()
        assertFalse(TestAutomationHandler.handleInjectFile(file("x.txt", b64 = "@@not base64@@")).success)
        assertNull(TestAutomationState.armedDriveFile.value)
        val r = TestAutomationHandler.handleInjectFile(file("x.txt", target = "desktop"))
        assertFalse(r.success)
        assertTrue((r.error ?: "").contains("target"), r.error ?: "")
    }

    @Test
    fun over_the_ceiling_is_refused_before_anything_is_armed() = runBlocking<Unit> {
        aFilesScreenWithItsAdd()
        val r = TestAutomationHandler.handleInjectFile(file("big.bin", size = TestAutomationHandler.INJECT_ARMED_MAX_BYTES + 1))
        assertFalse(r.success)
        assertNull(TestAutomationState.armedDriveFile.value)
    }

    /** Files and Photo take what the paperclip of the AI assistant's chat doesn't. */
    @Test
    fun a_photo_of_twenty_megabytes_can_be_armed() = runBlocking<Unit> {
        aFilesScreenWithItsAdd()
        assertTrue(TestAutomationHandler.handleInjectFile(file("big.jpg", size = 24_000_000)).success)
        assertFalse(TestAutomationHandler.handleInjectFile(file("big.jpg", size = 24_000_000, target = InjectFileRequest.TARGET_CHAT)).success)
    }

    @Test
    fun the_default_target_is_still_the_chat() {
        assertEquals(InjectFileRequest.TARGET_CHAT, InjectFileRequest("a", "b", "c", 1).target)
    }
}
