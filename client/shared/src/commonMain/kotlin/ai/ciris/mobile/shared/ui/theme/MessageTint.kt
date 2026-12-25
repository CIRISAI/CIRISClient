package ai.ciris.mobile.shared.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import kotlin.math.cbrt
import kotlin.math.pow
import kotlin.math.sqrt

/** Nearer than this to the warning's ground, and the two read as one colour. */
const val TINT_APART = 0.022f

/** The ground of a warning, a message that was not sent or did not check out: the same as Material's error container here. */
fun CirisTokens.warningGround(): Color = danger.copy(alpha = 0.12f).compositeOver(sunken)

/**
 * The ground of one's own messages, and of Send (CSD-091 section 2.5): a soft tint of the theme's own colour. Where that
 * comes near the warning's ground, as in the red theme, a neutral one: a message of one's own must not look like one
 * that failed.
 */
fun CirisTokens.ownMessageGround(accent: Color): Color {
    val tint = accent.copy(alpha = 0.16f).compositeOver(sunken)
    return if (colourDistance(tint, warningGround()) >= TINT_APART) tint else hairlineStrong.copy(alpha = 0.45f).compositeOver(sunken)
}

/** How far apart two colours look, in OKLab: about 0.02 is the least that is seen side by side. */
fun colourDistance(a: Color, b: Color): Float {
    val x = a.oklab(); val y = b.oklab()
    return sqrt((0..2).sumOf { ((x[it] - y[it]) * (x[it] - y[it])).toDouble() }).toFloat()
}

private fun Color.oklab(): FloatArray {
    fun linear(c: Float) = if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
    val r = linear(red); val g = linear(green); val b = linear(blue)
    val l = cbrt(0.41222147f * r + 0.53633254f * g + 0.05144599f * b)
    val m = cbrt(0.2119035f * r + 0.6806995f * g + 0.10739696f * b)
    val s = cbrt(0.08830246f * r + 0.28171884f * g + 0.6299787f * b)
    return floatArrayOf(
        0.21045426f * l + 0.7936178f * m - 0.00407205f * s,
        1.9779985f * l - 2.4285922f * m + 0.4505937f * s,
        0.02590404f * l + 0.78277177f * m - 0.80867577f * s,
    )
}
