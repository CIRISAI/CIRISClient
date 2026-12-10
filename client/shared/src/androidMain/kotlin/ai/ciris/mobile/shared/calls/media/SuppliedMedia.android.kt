package ai.ciris.mobile.shared.calls.media

import ai.ciris.mobile.shared.platform.androidAppFilesDir
import java.io.File

/**
 * Android: `<the app's files dir>/test-media`. Environment variables do not reach
 * an app started by `am start`, so a runner puts files there with
 * `adb push` + `adb shell run-as <package> cp`, or sends them with
 * `/inject-media`. Reading only; parsing is common.
 */
actual fun platformMediaFiles(): MediaFiles = AndroidMediaFiles { androidAppFilesDir()?.let { "${it.absolutePath}/test-media" } }

/** java.io: a [java.io.RandomAccessFile] per opened file. The same as desktop's; there is no shared JVM source set. */
internal class AndroidMediaFiles(private val dir: () -> String?) : MediaFiles {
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
            val tmp = File(f.parentFile, ".${f.name}.part")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) error("rename failed") }
        } catch (e: Exception) {
            throw SuppliedMediaException(SuppliedMediaReason.UNREADABLE, "could not write $path: ${e.message}")
        }
    }
}
