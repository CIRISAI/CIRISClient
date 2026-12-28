package ai.ciris.mobile.shared.calls.media

import ai.ciris.mobile.shared.platform.PlatformLogger

/**
 * Which way large pictures are drawn on this computer: by the shader, or as the bitmap every version
 * drew (CSD-134 §2.9). A black or a slow tile is worse than a costly one, so the shader has to earn it:
 *
 *  - before the first picture [works] says whether it can: the window has graphics hardware, and a
 *    small picture comes out in the right colours. Where not, it is never used;
 *  - then [TRIAL] pictures are counted, made and really drawn, after a [WARM_UP] of as many. Enough
 *    drawn, and it stays. Too few, and the bitmap gets the same; whichever drew more stays;
 *  - a picture that fails while it is drawn ends it at once.
 *
 * Only OTHERS' pictures count: they are decoded only while the page draws them. This device's own is
 * made whether anybody sees it or not, and at a call's opening nobody does: counting those, one of two
 * apps on the same Mac gave up the shader, and drew half its pictures half a second late.
 *
 * Said once in the log. Pictures at today's sizes never come here: they are drawn as they always were.
 */
internal class PictureWay(private val works: () -> String?, private val say: (String) -> Unit) {
    private enum class Phase { NEW, SHADER, BITMAP, SETTLED }

    private var phase = Phase.NEW
    private var shader = true
    private var made = 0
    private var drawn = 0
    private var shaderDrew = 0

    private fun begin() {
        if (phase != Phase.NEW) return
        phase = Phase.SHADER
        works()?.let { settle(false, it) }
    }

    /** Whether this computer draws the largest pictures in time, as far as it is known: the shader has not lost. Asked before a call says what it can show. */
    @Synchronized
    fun drawsLarge(): Boolean { begin(); return phase != Phase.SETTLED || shader }

    /** A large picture is about to be made: by the shader? [counts]: it is another person's. */
    @Synchronized
    fun next(counts: Boolean): Boolean {
        begin()
        if (phase == Phase.SETTLED || !counts) return shader
        if (made == WARM_UP + TRIAL) {
            if (phase == Phase.SHADER) {
                if (drawn >= ENOUGH) settle(true, "$drawn of $TRIAL drawn")
                else { shaderDrew = drawn; made = 0; drawn = 0; shader = false; phase = Phase.BITMAP }
            } else {
                settle(shaderDrew >= drawn, "of $TRIAL pictures the shader drew $shaderDrew, the bitmap $drawn")
            }
        }
        if (phase != Phase.SETTLED) made++
        return shader
    }

    /** Another person's picture that [next] was asked for came to be drawn, for its first time. */
    @Synchronized
    fun drawn(byShader: Boolean) {
        if (phase != Phase.SETTLED && byShader == shader && made > WARM_UP) drawn = (drawn + 1).coerceAtMost(TRIAL)
    }

    /** The shader threw while it drew. */
    @Synchronized
    fun failed(why: String) { if (shader || phase != Phase.SETTLED) settle(false, why) }

    private fun settle(byShader: Boolean, why: String) {
        phase = Phase.SETTLED
        shader = byShader
        say("[video] large pictures are drawn ${if (byShader) "by the shader" else "as bitmaps"}: $why")
    }

    companion object {
        /** Two seconds at 30 a second, each: the first of a call are drawn while its page still opens. */
        const val WARM_UP = 60
        const val TRIAL = 60
        const val ENOUGH = 42

        val here = PictureWay({
            when {
                softwareOnly() -> "this window has no graphics hardware"
                !PlanesPainter.drawsRight() -> "the shader does not draw the right colours here"
                else -> null
            }
        }) { PlatformLogger.i("CallVideo", it) }

        /** True where every window of the app is drawn by the processor: there a shader is the slower way. */
        private fun softwareOnly(): Boolean = try {
            fun layers(c: java.awt.Component): List<org.jetbrains.skiko.SkiaLayer> =
                (if (c is org.jetbrains.skiko.SkiaLayer) listOf(c) else emptyList()) + ((c as? java.awt.Container)?.components?.flatMap { layers(it) } ?: emptyList())
            val all = java.awt.Window.getWindows().flatMap { layers(it) }
            all.isNotEmpty() && all.all { it.renderApi == org.jetbrains.skiko.GraphicsApi.SOFTWARE_COMPAT || it.renderApi == org.jetbrains.skiko.GraphicsApi.SOFTWARE_FAST }
        } catch (e: Exception) {
            false // not known: the counting still decides
        }
    }
}
