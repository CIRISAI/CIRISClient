package ai.ciris.mobile.shared.calls.media

import kotlin.test.Test
import kotlin.test.assertEquals

/** The page's script asks the call's one rule for its sizes ([sentSizePacked]). */
class WebVideoSizeTest {
    private fun fit(w: Int, h: Int, a: Int, b: Int): String = sentSizePacked(w, h, a, b).let { "${it ushr 16}x${it and 0xFFFF}" }

    @Test fun theScriptGetsTheRulesSizes() {
        assertEquals("640x360", fit(1280, 720, 640, 480))
        // A portrait camera gets the box turned: it was 270x480.
        assertEquals("360x640", fit(720, 1280, 640, 480))
        assertEquals("640x360", fit(1279, 719, 640, 480))
        assertEquals("1280x800", fit(2560, 1600, 1280, 1280))
        assertEquals("576x1280", fit(1080, 2400, 1280, 1280))
        assertEquals("1278x718", fit(1279, 719, 1280, 1280))
        // A track that has no size yet.
        assertEquals("2x2", fit(0, 0, 640, 480))
    }
}
