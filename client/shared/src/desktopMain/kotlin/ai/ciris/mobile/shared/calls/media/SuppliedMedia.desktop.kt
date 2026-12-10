package ai.ciris.mobile.shared.calls.media

import java.io.File

/**
 * Desktop: `CIRIS_TEST_MEDIA_DIR`, else `$CIRIS_HOME/test-media`, else
 * `~/ciris/test-media`. Two clients on one host (call_video.py) each get their
 * own through their own environment. Reading only; parsing is common.
 */
actual fun platformMediaFiles(): MediaFiles = JvmMediaFiles {
    System.getenv("CIRIS_TEST_MEDIA_DIR")?.takeIf { it.isNotBlank() }
        ?: System.getenv("CIRIS_HOME")?.takeIf { it.isNotBlank() }?.let { "$it/test-media" }
        ?: "${System.getProperty("user.home") ?: "/tmp"}/ciris/test-media"
}

/** java.io for the JVM: a [java.io.RandomAccessFile] per opened file. */
internal class JvmMediaFiles(private val dir: () -> String?) : MediaFiles {
    override fun directory(): String? = dir()
    override fun exists(path: String): Boolean = File(path).isFile

    override fun open(path: String): MediaBytes {
        val f = File(path)
        if (!f.isFile) throw SuppliedMediaException(SuppliedMediaReason.NOT_FOUND, path)
        val raf = try {
            java.io.RandomAccessFile(f, "r")
        } catch (e: Exception) {
            throw SuppliedMediaException(SuppliedMediaReason.UNREADABLE, "$path: ${e.message}")
        }
        return object : MediaBytes {
            override val size: Long = raf.length()
            override fun read(offset: Long, length: Int): ByteArray = synchronized(raf) {
                try {
                    if (offset >= size) return ByteArray(0)
                    val out = ByteArray(minOf(length.toLong(), size - offset).toInt())
                    raf.seek(offset)
                    raf.readFully(out)
                    out
                } catch (e: java.io.IOException) {
                    throw SuppliedMediaException(SuppliedMediaReason.UNREADABLE, "$path: ${e.message}")
                }
            }
            override fun close() { runCatching { raf.close() } }
        }
    }

    override fun write(path: String, bytes: ByteArray) {
        try {
            val f = File(path)
            f.parentFile?.mkdirs()
            // Written beside it and renamed, so a reader never sees half a file.
            val tmp = File(f.parentFile, ".${f.name}.part")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) error("rename failed") }
        } catch (e: Exception) {
            throw SuppliedMediaException(SuppliedMediaReason.UNREADABLE, "could not write $path: ${e.message}")
        }
    }
}
