package ai.ciris.mobile.shared.viewmodels

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Against what the reference decoder (evanw/thumbhash, `js/thumbhash.js`) makes of the same three, run on 2026-12-25. */
@OptIn(ExperimentalEncodingApi::class)
class ThumbhashTest {
    private fun near(want: Long, got: Int, where: String) {
        for (shift in listOf(24, 16, 8, 0)) {
            val w = (want shr shift and 0xff).toInt(); val g = got ushr shift and 0xff
            assertTrue(abs(w - g) <= 2, "$where, $shift: $w, not $g")
        }
    }

    @Test
    fun theColoursAreTheReferences() {
        for ((hash, w, h, corners) in listOf(
            Row("1QcSHQRnh493V4dIh4eXh1h4kJUI", 23, 32, listOf(0xff404d71, 0xff546d8b, 0xff8c6d58, 0xff000427)),
            Row("3OcRJYB4d3h/iIeHeEh3eIhw+j3A", 32, 23, listOf(0xff7c889f, 0xff7c889f, 0xff707c8b, 0xff56632e)),
            // With transparency: at its edges only how much of it there is can be compared, for the colours there run out of range.
            Row("YJqGPQw7sFlslqhFafSE+Q6oJ1h2iHB2Rw", 32, 32, listOf(0x00e44b33, 0x00c0a717, 0xff6b666d, 0x00ff8800)),
        )) {
            val p = assertNotNull(thumbhashColours(Base64.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL).decode(hash)), hash)
            assertEquals(w to h, p.width to p.height, hash)
            val at = listOf(0 to 0, w - 1 to 0, w / 2 to h / 2, w - 1 to h - 1)
            for ((n, xy) in at.withIndex()) near(corners[n], p.colours[xy.second * w + xy.first], "$hash $xy")
        }
    }

    private data class Row(val hash: String, val w: Int, val h: Int, val corners: List<Long>)

    @Test
    fun bytesThatAreNoHashAreNoPicture() {
        assertNull(thumbhashColours(ByteArray(0)))
        assertNull(thumbhashColours(ByteArray(4)))
        assertNull(thumbhashColours(ByteArray(6) { -1 }))
        // Whatever a hash of a full length says, it is made into something small, and never more.
        for (seed in 0 until 200) thumbhashColours(ByteArray(25) { ((seed * 31 + it * 17) and 0xff).toByte() })?.let { assertTrue(it.width in 1..32 && it.height in 1..32) }
    }
}
