package ai.ciris.mobile.shared.calls.media

import ai.ciris.mobile.shared.platform.TestAutomation

/**
 * For a runner that measures a call's delay on one computer: a film whose pictures carry their number as six squares, and
 * a line in the file named by `CIRIS_TEST_PICTURE_TIMES` for each picture taken, decoded and drawn: what, the number, the
 * clock both apps share, the size. Test mode only; without the name nothing is read and nothing written.
 */
internal object PictureTimes {
    private val out: java.io.Writer? by lazy {
        System.getenv("CIRIS_TEST_PICTURE_TIMES")?.takeIf { it.isNotBlank() && TestAutomation.isEnabled() }
            ?.let { java.io.File(it).bufferedWriter() }
    }

    /** `taken` for this device's own picture, `decoded` for another's, `drawn` when that came to be drawn for its first time. */
    fun note(what: String, f: VideoFrame) {
        val to = out ?: return
        val now = System.nanoTime()
        val side = 320 * f.width / 3840
        if (side < 8 || f.width * 9 != f.height * 16) return
        val left = (f.width - 6 * side) / 2
        val row = (320 * f.width / 3840 + side / 2) * f.width
        var n = 0
        for (b in 0 until 6) if ((f.y[row + left + b * side + side / 2].toInt() and 0xFF) > 128) n = n or (1 shl b)
        synchronized(this) { to.write("$what $n $now ${f.width}x${f.height}\n"); to.flush() }
    }
}
