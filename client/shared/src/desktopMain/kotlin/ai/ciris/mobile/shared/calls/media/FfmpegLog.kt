package ai.ciris.mobile.shared.calls.media

import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import org.bytedeco.ffmpeg.avutil.LogCallback
import org.bytedeco.ffmpeg.global.avutil.av_log_get_level
import org.bytedeco.ffmpeg.global.avutil.setLogCallback
import org.bytedeco.javacpp.BytePointer

/**
 * **FFmpeg's own log, one line per kind and not one per frame.** A Windows `dshow` camera
 * that sends MJPEG makes the decoder say `[mjpeg @ 0000015a…] unable to decode APP fields:
 * Invalid data found when processing input` for every frame, at error level, though the
 * frame decodes. FFmpeg wrote it straight to stderr: 11,378 lines in one call's desktop
 * log (CIRISAgent 3.0.12, the owner's Windows call), some of them cut into the middle of
 * the app's own lines.
 *
 * The same kind of line (the same text once pointers and numbers are taken out) is let
 * through [burst] times in each [windowMs]; past that it is counted, and the next one
 * after the window closes is preceded by how many were held back. Different lines are
 * never held back by each other.
 */
internal class FfmpegLogLimiter(
    private val burst: Int = 3,
    private val windowMs: Long = 60_000,
    private val now: () -> Long = { System.currentTimeMillis() },
) {
    private class Seen(var windowStart: Long, var passed: Int, var held: Int)

    /** Kinds in the order first seen; the oldest is forgotten past [MAX_KINDS], so a stream of unique lines cannot grow it. */
    private val seen = HashMap<String, Seen>()
    private val order = ArrayDeque<String>()

    private fun remember(k: String, s: Seen) {
        seen[k] = s
        order.addLast(k)
        while (order.size > MAX_KINDS) seen.remove(order.removeFirst())
    }

    /** The lines to write for [line], in order: none while it is held back; a count of those held, then the line. */
    @Synchronized
    fun admit(line: String): List<String> {
        val t = now()
        val k = kind(line)
        val s = seen[k] ?: Seen(t, 0, 0).also { remember(k, it) }
        val out = ArrayList<String>(2)
        if (t - s.windowStart >= windowMs) {
            if (s.held > 0) out += "$line (and ${s.held} more like it in the last ${(t - s.windowStart) / 1000} s, not written)"
            s.windowStart = t
            s.passed = 0
            s.held = 0
            if (out.isNotEmpty()) { s.passed = 1; return out }
        }
        if (s.passed < burst) {
            s.passed++
            out += if (s.passed == burst) "$line (repeats of this are counted, not written, for ${windowMs / 1000} s)" else line
        } else {
            s.held++
        }
        return out
    }

    companion object {
        const val MAX_KINDS = 64
        private val POINTER = Regex("""@ (0x)?[0-9A-Fa-f]+""")
        private val NUMBER = Regex("""\d+""")

        /** A line's kind: its text with the context pointer (`[mjpeg @ 0000015a…]`) and every number taken out. */
        fun kind(line: String): String = NUMBER.replace(POINTER.replace(line, "@"), "#")
    }
}

/**
 * FFmpeg's line without the name of what it did not find: a shared window is named by its title, which holds the name of
 * the document in it, and a camera by the name somebody gave it.
 */
internal fun ffmpegLineForLog(line: String): String = line.replace(NAMED, "$1...$2")

private val NAMED = Regex("""(window '|with name \[).*('|])""")

/** Puts FFmpeg's log through [FfmpegLogLimiter] into the app's log, in place of FFmpeg's raw stderr. */
internal object FfmpegLog {
    private val limiter = FfmpegLogLimiter()

    private object Callback : LogCallback() {
        override fun call(level: Int, msg: BytePointer) {
            try {
                if (level > av_log_get_level()) return
                val line = msg.string.trimEnd()
                if (line.isEmpty()) return
                limiter.admit(ffmpegLineForLog(line)).forEach { PlatformLogger.w("FFmpeg", it) }
            } catch (_: Throwable) {
                // Never let a log line throw back into native code.
            }
        }
    }

    /** False when the natives have no log hook: FFmpeg then writes to stderr as before. */
    fun install(): Boolean = try {
        Callback.retainReference<LogCallback>()
        setLogCallback(Callback)
        true
    } catch (t: Throwable) {
        PlatformLogger.w("FFmpeg", "log hook not installed: ${errorForLog(t)}")
        false
    }
}
