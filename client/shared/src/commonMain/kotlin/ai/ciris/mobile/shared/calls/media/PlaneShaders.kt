package ai.ciris.mobile.shared.calls.media

/**
 * The shaders (Skia's SkSL) that make a picture's colours from its planes where it is drawn, on a computer and on an
 * iPhone (CSD-134 §2.9). The colours are [VideoFrame.toArgb]'s: BT.601, limited range.
 */
internal object PlaneShaders {
    private const val COLOURS = """
            half4 colour(float y, float u, float v) {
                y = 1.164 * (y - 0.0627); u -= 0.502; v -= 0.502;
                return half4(half3(clamp(float3(y + 1.598 * v, y - 0.391 * u - 0.813 * v, y + 2.016 * u), 0.0, 1.0)), 1.0);
            }"""

    /** Three planes: Y, U and V, each as alpha. [k] is the picture's size over the place it is drawn in. */
    const val PLANES = """uniform shader yp; uniform shader up; uniform shader vp; uniform float2 k;$COLOURS
            half4 main(float2 p) { float2 s = p * k; return colour(yp.eval(s).a, up.eval(s * 0.5).a, vp.eval(s * 0.5).a); }"""

    /** Two planes, as hardware decoders give them: Y as alpha, and U and V in turns as red and green. */
    const val PAIRS = """uniform shader yp; uniform shader uv; uniform float2 k;$COLOURS
            half4 main(float2 p) { float2 s = p * k; float2 c = uv.eval(s * 0.5).rg; return colour(yp.eval(s).a, c.x, c.y); }"""

    /** The one uniform beside the pictures, as the shader reads it: two floats, the lowest byte first. */
    fun scale(x: Float, y: Float): ByteArray = ByteArray(8) { i -> ((if (i < 4) x else y).toRawBits() ushr (8 * (i % 4))).toByte() }
}
