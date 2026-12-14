package ai.ciris.mobile.shared.platform

import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * **iOS can hand a file over** (CIRISClient#477). Before, `canShareFiles()` was
 * false on iOS and a downloaded log zip sat in Documents, which Files cannot
 * see. The sheet itself needs a window and is not presented here; what is held
 * is that Share is offered, and that the copy handed to it is written under the
 * temporary directory and never under Documents, where the node's home is.
 */
class ShareFileIosTest {

    @Test
    fun share_is_offered_on_ios() {
        assertTrue(canShareFiles(), "System Logs offers Share after a download on iOS")
    }

    @Test
    fun the_copy_to_share_is_written_outside_documents_and_only_one_is_kept() {
        val documents = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true).firstOrNull() as? String
        val dir = shareCopyDirectory()
        if (documents != null) assertFalse(dir.startsWith(documents), "never Documents: $dir")

        val first = assertNotNull(writeShareCopy("ciris-logs-1.zip", byteArrayOf(1, 2, 3)))
        assertTrue(first.startsWith(dir), first)
        assertTrue(NSFileManager.defaultManager.fileExistsAtPath(first))

        // A name with a path in it is written under the directory, by its last segment.
        val second = assertNotNull(writeShareCopy("../../Documents/ciris-logs-2.zip", byteArrayOf(4)))
        assertEquals("$dir/ciris-logs-2.zip", second)
        assertFalse(NSFileManager.defaultManager.fileExistsAtPath(first), "the copy before it is removed")

        // An empty file is still a file.
        assertNotNull(writeShareCopy("empty.txt", ByteArray(0)))
    }
}
