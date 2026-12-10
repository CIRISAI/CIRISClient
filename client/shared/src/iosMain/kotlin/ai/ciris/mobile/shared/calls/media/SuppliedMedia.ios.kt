@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package ai.ciris.mobile.shared.calls.media

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import platform.Foundation.NSFileManager
import platform.Foundation.NSHomeDirectory
import platform.posix.SEEK_SET
import platform.posix.S_IFMT
import platform.posix.S_IFREG
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fread
import platform.posix.fseeko
import platform.posix.fwrite
import platform.posix.rename
import platform.posix.stat

/**
 * iOS: `Documents/test-media` in the app's container. A runner on the simulator
 * copies files there (`xcrun simctl get_app_container booted <bundle> data`), or
 * sends them with `/inject-media`. POSIX reads; parsing is common.
 */
actual fun platformMediaFiles(): MediaFiles = object : MediaFiles {
    override fun directory(): String? = "${NSHomeDirectory()}/Documents/test-media"

    override fun exists(path: String): Boolean = sizeOf(path) != null

    override fun open(path: String): MediaBytes {
        val size = sizeOf(path) ?: throw SuppliedMediaException(SuppliedMediaReason.NOT_FOUND, path)
        val file = fopen(path, "rb") ?: throw SuppliedMediaException(SuppliedMediaReason.UNREADABLE, path)
        return object : MediaBytes {
            override val size: Long = size

            override fun read(offset: Long, length: Int): ByteArray {
                if (offset >= size) return ByteArray(0)
                val n = minOf(length.toLong(), size - offset).toInt()
                val out = ByteArray(n)
                if (n == 0) return out
                if (fseeko(file, offset, SEEK_SET) != 0) {
                    throw SuppliedMediaException(SuppliedMediaReason.UNREADABLE, "$path: seek to $offset")
                }
                val got = out.usePinned { fread(it.addressOf(0), 1u, n.toULong(), file) }.toInt()
                return if (got == n) out else out.copyOf(got)
            }

            override fun close() { fclose(file) }
        }
    }

    override fun write(path: String, bytes: ByteArray) {
        val dir = path.substringBeforeLast('/')
        NSFileManager.defaultManager.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
        val tmp = "$dir/.${path.substringAfterLast('/')}.part"
        val f = fopen(tmp, "wb") ?: throw SuppliedMediaException(SuppliedMediaReason.UNREADABLE, "could not write $tmp")
        val wrote = if (bytes.isEmpty()) 0 else bytes.usePinned { fwrite(it.addressOf(0), 1u, bytes.size.toULong(), f) }.toInt()
        fclose(f)
        if (wrote != bytes.size || rename(tmp, path) != 0) {
            throw SuppliedMediaException(SuppliedMediaReason.UNREADABLE, "could not write $path")
        }
    }

    private fun sizeOf(path: String): Long? = memScoped {
        val st = alloc<stat>()
        if (stat(path, st.ptr) != 0) return@memScoped null
        if ((st.st_mode.toInt() and S_IFMT) != S_IFREG) return@memScoped null
        st.st_size
    }
}
