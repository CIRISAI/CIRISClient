package ai.ciris.mobile.shared.ui.primitives

import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.ui.theme.OceanTokens
import ai.ciris.mobile.shared.ui.theme.ocean
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotateRad
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * PRIMITIVE · SchoolBand — the quiet picture at the top of the first and the
 * last step of first run: a small school of fish turning together under soft
 * light, the ciris.ai hero brought home ("Choose what moves you").
 *
 * Ported from the site (`src/app/components/ocean/school.ts`, `art.ts`,
 * `scene.ts`), natively, and cut down to what a header band needs: one school
 * on a phone and two on a wide window, no whale and no signet. Each fish steers
 * by its seven nearest schoolmates (Ballerini et al., 2008), keeps its room,
 * matches heading and follows a slow current, as on the site.
 *
 * Cheap, because this app runs on 32-bit ARM phones:
 *  · at most [SCHOOL_MAX_FISH] fish, every one in preallocated float arrays;
 *  · a fixed 30 Hz step, drawn interpolated, and nothing allocated per frame
 *    (paths, brushes and the light are built once per size);
 *  · the loop runs only while the band is on screen, and not at all when
 *    motion is reduced ([LocalReducedMotion]) — then it is one still frame.
 *
 * Paints come from [OceanTokens] for the ground in force; the band fades into
 * the ground at its foot, and no text is ever drawn on it. Decorative: it has
 * no semantics and carries no tag.
 */
@Composable
fun SchoolBand(
    modifier: Modifier = Modifier,
    height: Dp = 184.dp,
    // In test mode the school is one still frame (UxVariants.holdsStill), so two runs take the same still.
    reducedMotion: Boolean = LocalReducedMotion.current || ai.ciris.mobile.shared.testing.UxVariants.holdsStill(),
    // The first run's one school where the app provides it ([LocalFirstRunBand]), so it swims on from one band to
    // the next; else this band's own.
    school: SchoolSim = LocalFirstRunBand.current?.school ?: remember { SchoolSim() },
) {
    val ocean = CirisTheme.ground.ocean
    val ground = CirisTheme.tokens.ground
    var visible by remember { mutableStateOf(true) }
    val tick = remember { mutableLongStateOf(0L) }

    LaunchedEffect(school, visible, reducedMotion) {
        if (!visible || reducedMotion) return@LaunchedEffect
        var last = -1L
        val onFrame: (Long) -> Unit = { now ->
            val dt = if (last < 0) 0f else min(0.064f, (now - last) / 1e9f)
            last = now
            school.advance(dt)
            tick.longValue = now
        }
        while (isActive) withFrameNanos(onFrame)
    }

    androidx.compose.foundation.layout.Spacer(
        modifier
            .fillMaxWidth()
            .height(height)
            .clipToBounds()
            .onGloballyPositioned { c ->
                val b = c.boundsInWindow()
                visible = b.height > 1f && b.width > 1f
            }
            .drawWithCache {
                val wDp = size.width / density
                val hDp = size.height / density
                school.layout(wDp, hDp)
                val art = WaterArt(this, ocean, ground, school)
                onDrawBehind {
                    tick.longValue // the frame this draw belongs to
                    art.draw(this, school, density, reducedMotion)
                }
            },
    )
}

/**
 * The first run's band, one for the app, provided where the app is assembled ([LocalFirstRunBand]).
 *
 * Its [school] is the one every [SchoolBand] of the first run draws. A band is drawn by each step that has one and
 * then by the pass after the wizard (StartupScreen), each its own composition, so a band of its own would start its
 * school again at every change: the fish would jump back to where they start. With this one the band stays as it is
 * across those changes and the school swims on. Bands of one size share it safely ([SchoolSim.layout] does nothing
 * when the size is unchanged), and one band is drawn at a time.
 *
 * [shownLast] says whether the step drawn last drew the band, so a step that draws it knows whether it arrives or
 * was already there (StepFlow `heroContinues`). With none provided each band is its own, as in the parts' tests.
 */
class FirstRunBand {
    val school = SchoolSim()
    var shownLast = false
}

/** The app's [FirstRunBand]; null where none is provided. */
val LocalFirstRunBand = staticCompositionLocalOf<FirstRunBand?> { null }

/** The cap on fish, whatever the width. */
const val SCHOOL_MAX_FISH = 56

/** Fish a band of [widthDp] carries: one school on a phone, two on a wide window. */
fun schoolCounts(widthDp: Float): IntArray = if (widthDp < 580f) intArrayOf(34) else intArrayOf(30, 26)

private const val K = 7
private const val STEP = 1f / 30f
private const val TAU = (2 * PI).toFloat()

/**
 * The simulation, apart from any drawing so it can be stepped in a test.
 * Units are dp, the site's CSS pixels. Deterministic: the same seed and the
 * same sizes give the same school.
 */
class SchoolSim(private val seed: Int = 8702) {
    var n = 0; private set
    private var groups = 1
    var w = 0f; private set
    var h = 0f; private set
    /** How far between the last two steps the picture sits, 0..1. */
    var k = 1f; private set
    var time = 0f; private set
    private var lag = 0f

    val x = FloatArray(SCHOOL_MAX_FISH); val y = FloatArray(SCHOOL_MAX_FISH)
    val px = FloatArray(SCHOOL_MAX_FISH); val py = FloatArray(SCHOOL_MAX_FISH)
    private val vx = FloatArray(SCHOOL_MAX_FISH); private val vy = FloatArray(SCHOOL_MAX_FISH)
    private val nx = FloatArray(SCHOOL_MAX_FISH); private val ny = FloatArray(SCHOOL_MAX_FISH)
    val heading = FloatArray(SCHOOL_MAX_FISH); val pHeading = FloatArray(SCHOOL_MAX_FISH)
    val roll = FloatArray(SCHOOL_MAX_FISH); val pRoll = FloatArray(SCHOOL_MAX_FISH)
    val phase = FloatArray(SCHOOL_MAX_FISH); val depth = FloatArray(SCHOOL_MAX_FISH)
    private val spacing = FloatArray(SCHOOL_MAX_FISH)
    val size = FloatArray(SCHOOL_MAX_FISH)
    private val group = IntArray(SCHOOL_MAX_FISH)
    private val nearest = IntArray(K)
    private val nearD = FloatArray(K)
    private var personal = 13f

    private var rng = seed
    private fun random(): Float {
        rng = rng * 1664525 + 1013904223
        return (rng.toLong() and 0xFFFFFFFFL).toFloat() / 4294967296f
    }

    /** Fits the school to a band of [wDp] × [hDp]. A new layout repopulates; the same one is a no-op. */
    fun layout(wDp: Float, hDp: Float) {
        if (wDp <= 0f || hDp <= 0f) return
        val counts = schoolCounts(wDp)
        if (n > 0 && counts.size == groups) {
            if (wDp == w && hDp == h) return
            val kx = wDp / w; val ky = hDp / h
            for (i in 0 until n) { x[i] *= kx; px[i] *= kx; y[i] *= ky; py[i] *= ky }
            w = wDp; h = hDp
            personal = max(13f, min(w * 0.081f, h * 0.086f))
            return
        }
        w = wDp; h = hDp
        personal = max(13f, min(w * 0.081f, h * 0.086f))
        populate(counts)
        // Open on a school already formed, not on the scatter it starts from.
        repeat(120) { stepOnce() }
        k = 1f
    }

    private fun populate(counts: IntArray) {
        rng = seed
        groups = counts.size
        n = min(SCHOOL_MAX_FISH, counts.sum())
        var i = 0
        for (g in counts.indices) {
            val c = CURRENTS[g]
            for (j in 0 until counts[g]) {
                if (i >= n) break
                val u = random() * 2 - 1
                val v = random() + random() + random() - 1.5f
                val scale = random()
                val layer = random()
                x[i] = w * (c[0] + u * c[6]); px[i] = x[i]
                y[i] = h * (c[1] + v * (0.052f + 0.106f * (1 - u * u)) - sin(u * 2.9f) * 0.057f * c[2]); py[i] = y[i]
                vx[i] = c[2] * h * (0.06f + random() * 0.045f)
                vy[i] = h * (random() - 0.5f) * 0.045f
                heading[i] = atan2(vy[i], vx[i]); pHeading[i] = heading[i]
                roll[i] = 0f; pRoll[i] = 0f
                phase[i] = random() * TAU
                depth[i] = c[5] * (0.34f + layer * 0.66f)
                spacing[i] = 0.73f + 0.53f * random()
                size[i] = (6.0f + scale * 6.5f) * (0.73f + 0.32f * layer)
                group[i] = g
                i++
            }
        }
        time = 0f; lag = 0f
    }

    /** Advances real time [dt] seconds in fixed steps; the picture interpolates between the last two. */
    fun advance(dt: Float) {
        if (n == 0) return
        lag += dt
        while (lag >= STEP) { stepOnce(); lag -= STEP }
        k = lag / STEP
    }

    private fun stepOnce() {
        time += STEP
        val dt = STEP
        for (g in 0 until groups) {
            val cur = CURRENTS[g]
            val a = time * cur[4] + cur[3]
            val guideX = w * (0.5f + sin(a) * 0.3f)
            val guideY = h * (cur[1] + sin(a * 1.35f + g * 0.61f) * 0.07f)
            val cruiseX = cos(a) * h * 0.092f
            val cruiseY = cos(a * 1.35f + g * 0.61f) * h * 0.037f
            for (i in 0 until n) {
                if (group[i] != g) continue
                val fx0 = x[i]; val fy0 = y[i]
                // The seven nearest schoolmates, by insertion into a fixed array.
                var found = 0
                for (j in 0 until n) {
                    if (j == i || group[j] != g) continue
                    val dx = x[j] - fx0; val dy = y[j] - fy0
                    val d = dx * dx + dy * dy
                    if (found == K && d >= nearD[K - 1]) continue
                    var s = if (found < K) found++ else K - 1
                    while (s > 0 && d < nearD[s - 1]) { nearD[s] = nearD[s - 1]; nearest[s] = nearest[s - 1]; s-- }
                    nearD[s] = d; nearest[s] = j
                }
                var cohX = 0f; var cohY = 0f; var aliX = 0f; var aliY = 0f; var sepX = 0f; var sepY = 0f
                val room = personal * spacing[i]
                for (s in 0 until found) {
                    val j = nearest[s]
                    val dx = x[j] - fx0; val dy = y[j] - fy0
                    val d = max(0.01f, sqrt(nearD[s]))
                    cohX += dx; cohY += dy
                    aliX += vx[j] - vx[i]; aliY += vy[j] - vy[i]
                    val crowd = max(0f, 1 - d / room)
                    sepX -= dx / d * crowd * crowd; sepY -= dy / d * crowd * crowd
                }
                val wave = sin(fx0 / w * 9 - time * 1.05f + g * 1.5f)
                val eddy = sin(fy0 / h * 8 + fx0 / w * 5 + time * 0.54f + g * 0.71f)
                var fx = cohX * 0.077f + aliX * 0.16f + sepX * h * 0.39f + (cruiseX - vx[i]) * 0.48f + (guideX - fx0) * 0.12f + eddy * h * 0.022f
                var fy = cohY * 0.11f + aliY * 0.16f + sepY * h * 0.39f + (cruiseY - vy[i]) * 0.49f + (guideY - fy0) * 0.34f + wave * h * 0.056f
                // Walls: the sides, the surface, and well above the fade at the foot.
                fx += max(0f, w * 0.045f - fx0) * 1.5f - max(0f, fx0 - w * 0.955f) * 1.5f
                fy += max(0f, h * 0.16f - fy0) * 1.6f - max(0f, fy0 - h * 0.66f) * 1.6f
                var ux = vx[i] + fx * dt; var uy = vy[i] + fy * dt
                val speed = sqrt(ux * ux + uy * uy)
                val top = h * 0.215f
                if (speed > top) { ux *= top / speed; uy *= top / speed }
                nx[i] = ux; ny[i] = uy
            }
        }
        // Everyone read the same frame; now everyone moves together.
        for (i in 0 until n) {
            px[i] = x[i]; py[i] = y[i]; pHeading[i] = heading[i]; pRoll[i] = roll[i]
            vx[i] = nx[i]; vy[i] = ny[i]
            val speed = sqrt(vx[i] * vx[i] + vy[i] * vy[i])
            val yaw = atan2(vy[i], vx[i]) - heading[i]
            val turn = atan2(sin(yaw), cos(yaw))
            heading[i] += turn * (1 - exp(-dt * min(6.8f, speed * 0.25f)))
            val ripple = 0.16f + 0.15f * sin(x[i] / w * 9 - time * 1.05f + group[i] * 1.5f + phase[i] * 0.39f)
            roll[i] += (min(0.9f, ripple + abs(turn) * 0.53f) - roll[i]) * (1 - exp(-dt * 4.6f))
            x[i] += vx[i] * dt; y[i] += vy[i] * dt
        }
    }

    private companion object {
        /** x, y, dir, phase, rate, depth, span — the site's first two currents. */
        val CURRENTS = arrayOf(
            floatArrayOf(0.36f, 0.40f, 1f, -0.75f, 0.235f, 0.89f, 0.27f),
            floatArrayOf(0.68f, 0.48f, -1f, 2.39f, 0.206f, 0.72f, 0.25f),
        )
    }
}

private const val FRAMES = 8

/** Everything the band paints that depends only on its size and ground: built once per size. */
private class WaterArt(scope: androidx.compose.ui.draw.CacheDrawScope, private val o: OceanTokens, ground: Color, sim: SchoolSim) {
    private val w = scope.size.width
    private val h = scope.size.height
    private val d = scope.density

    private val water = Brush.verticalGradient(
        0f to o.waterTop, 0.45f to o.waterMid, 1f to o.waterDeep, startY = 0f, endY = h,
    )
    private val glow = Brush.radialGradient(
        0f to o.haze.copy(alpha = 0.23f + 0.49f * o.lightStrength), 1f to o.haze.copy(alpha = 0f),
        center = Offset(w * 0.48f, 0f), radius = max(w * 0.69f, h * 0.96f).coerceAtLeast(1f),
    )
    private val fade = Brush.verticalGradient(
        0f to ground.copy(alpha = 0f), 0.55f to ground.copy(alpha = 0.6f), 1f to ground,
        startY = h * 0.5f, endY = h,
    )

    // Light shafts: soft trapezoids from above the surface, drawn twice (wide and faint, then narrow).
    private val shaftCount = if (sim.w < 580f) 7 else 13
    private val shafts = Array(shaftCount) { Path() }
    private val shaftCores = Array(shaftCount) { Path() }
    private val shaftBrush = Array(shaftCount) { Brush.verticalGradient(listOf(o.beam, o.beam.copy(alpha = 0f))) }
    private val shaftAlpha = FloatArray(shaftCount)
    private val shaftPhase = FloatArray(shaftCount)

    // Motes.
    private val moteCount = if (sim.w < 580f) 14 else 28
    private val moteX = FloatArray(moteCount); private val moteY = FloatArray(moteCount)
    private val moteR = FloatArray(moteCount); private val moteSpeed = FloatArray(moteCount)

    // One fish per tail-beat frame, in unit space: body, tail, fins.
    private val bodies = Array(FRAMES) { Path() }
    private val tails = Array(FRAMES) { Path() }
    private val fins = Path()
    private val bodyBrush = Brush.verticalGradient(
        0f to lerp(o.shoal, o.waterDeep, 0.35f), 0.3f to o.shoal, 0.6f to lerp(o.shoal, o.rim, 0.4f), 1f to lerp(o.shoal, o.rim, 0.7f),
        startY = -0.29f, endY = 0.25f,
    )
    private val tailColor = lerp(o.shoal, o.waterDeep, 0.3f)

    init {
        var r = 987
        fun rnd(): Float { r = r * 1664525 + 1013904223; return (r.toLong() and 0xFFFFFFFFL).toFloat() / 4294967296f }
        for (i in 0 until shaftCount) {
            val sx = w * (0.02f + (i + rnd() * 0.8f) / shaftCount * 0.96f)
            val width = (10f * d) + rnd() * w * 0.05f
            val reach = h * (0.5f + rnd() * 0.45f)
            val tilt = (0.2f + rnd() * 0.23f) * reach
            fun trap(p: Path, k: Float) {
                p.moveTo(sx - width * 0.18f * k, -h * 0.1f)
                p.lineTo(sx + width * 0.18f * k, -h * 0.1f)
                p.lineTo(sx + width * 0.68f * k - tilt, reach)
                p.lineTo(sx - width * 0.68f * k - tilt, reach)
                p.close()
            }
            trap(shafts[i], 1.8f)
            trap(shaftCores[i], 0.8f)
            shaftBrush[i] = Brush.verticalGradient(listOf(o.beam, o.beam.copy(alpha = 0f)), startY = -h * 0.1f, endY = reach)
            shaftAlpha[i] = (0.1f + rnd() * 0.18f) * (0.35f + 0.65f * o.lightStrength)
            shaftPhase[i] = rnd() * TAU
        }
        for (i in 0 until moteCount) {
            moteX[i] = rnd(); moteY[i] = 0.1f + rnd() * 0.6f
            moteR[i] = (0.5f + rnd() * 1.2f) * d; moteSpeed[i] = (1f + rnd() * 4f) * d
        }
        for (f in 0 until FRAMES) {
            val ph = f * TAU / FRAMES
            val swing = sin(ph); val far = sin(ph - 0.62f)
            val tail = -0.7f + 0.047f * cos(ph)
            val neck = swing * 0.075f
            val tip = far * 0.21f
            bodies[f].apply {
                moveTo(.89f, -.009f)
                cubicTo(.871f, -.071f, .753f, -.127f, .615f, -.178f)
                cubicTo(.432f, -.24f, .274f, -.287f, .083f, -.263f)
                cubicTo(-.185f, -.234f, -.39f, -.102f, tail, neck - 0.043f)
                lineTo(tail - 0.014f, neck + 0.033f)
                cubicTo(-.458f, .097f, -.225f, .187f, .045f, .213f)
                cubicTo(.34f, .244f, .618f, .147f, .773f, .060f)
                quadraticTo(.843f, .041f, .89f, -.009f)
                close()
            }
            tails[f].apply {
                moveTo(tail + 0.07f, neck - 0.041f)
                cubicTo(-.86f, neck - 0.066f, -.918f, tip - 0.231f, -1.17f, tip - 0.318f)
                quadraticTo(-1.105f, tip - 0.132f, -1.0f, tip + 0.013f)
                quadraticTo(-1.075f, tip + 0.108f, -1.164f, tip + 0.29f)
                quadraticTo(-.965f, tip + 0.23f, -.873f, neck + 0.082f)
                lineTo(tail + 0.06f, neck + 0.047f)
                close()
            }
        }
        fins.apply {
            moveTo(.38f, .047f); quadraticTo(.208f, .23f, -.18f, .324f); cubicTo(-.1f, .20f, .026f, .108f, .099f, .058f); close()
            moveTo(.32f, -.221f); quadraticTo(.164f, -.345f, -.019f, -.422f); quadraticTo(.018f, -.312f, -.132f, -.235f); close()
        }
    }

    fun draw(s: DrawScope, sim: SchoolSim, density: Float, still: Boolean) = with(s) {
        val time = sim.time
        drawRect(water)
        drawRect(glow)
        for (i in 0 until shaftCount) {
            val sway = if (still) 0f else sin(time * 0.12f + shaftPhase[i]) * 5f * density
            val breathe = if (still) 1f else 0.8f + 0.2f * sin(time * 0.3f + shaftPhase[i])
            translate(left = sway) {
                drawPath(shafts[i], shaftBrush[i], alpha = shaftAlpha[i] * 0.45f * breathe)
                drawPath(shaftCores[i], shaftBrush[i], alpha = shaftAlpha[i] * breathe)
            }
        }
        for (i in 0 until moteCount) {
            val mx = (moteX[i] * w + time * moteSpeed[i]) % w
            val my = moteY[i] * h + 3f * density * sin(time * 0.4f + moteX[i] * TAU)
            drawCircle(o.dust, radius = moteR[i], center = Offset(mx, my), alpha = 0.16f)
        }
        val k = if (still) 1f else sim.k
        // Deepest first, so the near fish swim over the far ones.
        for (i in sim.n - 1 downTo 0) {
            val fx = (sim.px[i] + (sim.x[i] - sim.px[i]) * k) * density
            val fy = (sim.py[i] + (sim.y[i] - sim.py[i]) * k) * density
            val dir = sim.pHeading[i] + (sim.heading[i] - sim.pHeading[i]) * k
            val roll = sim.pRoll[i] + (sim.roll[i] - sim.pRoll[i]) * k
            val sz = sim.size[i] * density
            val facing = if (cos(dir) < 0f) -1f else 1f
            val a = if (facing < 0f) dir + PI.toFloat() else dir
            val beat = time * (8f + sim.depth[i] * 4f) + sim.phase[i]
            var cell = floor(beat / TAU * FRAMES).toInt() % FRAMES
            if (cell < 0) cell += FRAMES
            val alpha = (0.2f + sim.depth[i] * 0.55f + roll * 0.065f).coerceAtMost(1f)
            translate(fx, fy) {
                rotateRad(a, pivot = Offset.Zero) {
                    scale(facing * (1 - 0.09f * roll) * sz, (1 - 0.32f * roll) * sz, pivot = Offset.Zero) {
                        drawPath(fins, o.shoal, alpha = alpha * 0.55f)
                        drawPath(tails[cell], tailColor, alpha = alpha * 0.85f)
                        drawPath(bodies[cell], bodyBrush, alpha = alpha)
                    }
                }
            }
        }
        drawRect(fade)
    }
}
