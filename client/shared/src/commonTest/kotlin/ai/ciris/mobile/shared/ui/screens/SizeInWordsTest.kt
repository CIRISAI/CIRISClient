package ai.ciris.mobile.shared.ui.screens

import kotlin.test.Test
import kotlin.test.assertEquals

/** The size of a file and the room left on this device, as Files, Storage and Network operations write them. */
class SizeInWordsTest {

    /** A note of forty kilobytes stood as "0.0 MB". */
    @Test
    fun a_small_file_is_not_drawn_as_nothing() {
        assertEquals("812 B", formatBytes(812))
        assertEquals("1.0 KB", formatBytes(1024))
        assertEquals("40.0 KB", formatBytes(40 * 1024))
        assertEquals("1023.9 KB", formatBytes(1024 * 1024 - 1))
        assertEquals("1.0 MB", formatBytes(1024 * 1024))
        assertEquals("1.5 GB", formatBytes(3L * 1024 * 1024 * 1024 / 2))
        assertEquals("2048.0 GB", formatBytes(2L * 1024 * 1024 * 1024 * 1024))
    }

    /** No room left is what the device said; only a figure it didn't send is the dash. */
    @Test
    fun nothing_free_is_a_reading_and_a_missing_figure_is_not() {
        assertEquals("0 B", formatBytes(0))
        assertEquals(NOT_READ, formatBytes(null))
        assertEquals("0 B", netopsBytes(0))
        assertEquals(NOT_READ, netopsBytes(null))
    }
}
