package ai.ciris.mobile.shared.ui.primitives

import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.rememberTestableScrollState
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.theme.CirisShape
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * PRIMITIVE · StepFlow (CSD/5 B14, prefix `step`, slots `next` `back`,
 * keyed by step) — the frame of a wizard: one step on screen, its content
 * scrolling, and a bar at the bottom: Back · "2 of 5" · Next.
 *
 * Three rules it holds so no screen has to:
 *
 *  1. **Next is never disabled for a missing answer.** The caller says what is
 *     missing ([missing], the tag of the first unanswered part and one
 *     sentence). Pressing Next then scrolls that part into view and marks it
 *     with the sentence beside it; [onNext] runs only when nothing is missing.
 *     A [Choice] or [Field] inside the flow is found by its own tag; anything
 *     else opts in with [Modifier.stepAnswer] and reads [rememberStepMark].
 *  2. **The position counts the steps present.** [steps] lists the keys of the
 *     steps that apply on this run; a step that does not apply is absent from
 *     it, not greyed, and is not counted ([stepPosition]).
 *  3. **More below the fold is signalled**: a soft fade and a "More below" cue
 *     at the foot of the content, gone once the end is in view. The cue scrolls
 *     a page when pressed.
 *
 * Tags, from the one [tag] given (`step_<surface>_<instance>`) and the step's
 * key: the step `tag.key` (its title), `tag__next.key`, `tag__back.key`, and
 * `tag__more.key` for the cue (a proposed slot; see the report that added it).
 *
 * Phone and desktop: the column is capped at a reading width and centred, so a
 * wide window gets air at the sides, not longer lines. The bar rides above the
 * keyboard (`imePadding`), and every label in it may grow with large text.
 */
@Immutable
data class StepMissing(
    /** The tag of the first unanswered part: a [Choice]'s or [Field]'s own tag. */
    val tag: String,
    /** One plain sentence drawn beside it once Next has been pressed. */
    val message: String,
)

/** Pure: the 1-based position of [current] among the steps present, and how many there are. */
fun stepPosition(steps: List<String>, current: String): Pair<Int, Int> {
    val i = steps.indexOf(current)
    require(i >= 0) { "step '$current' is not among the steps present: $steps" }
    return (i + 1) to steps.size
}

/** The widest a step's column reads at; beyond it the window gets margins, not longer lines. */
val STEP_READING_WIDTH = 600.dp

/** What a part inside a StepFlow is told about itself. */
@Stable
class StepFlowRegistry internal constructor() {
    internal var content: LayoutCoordinates? = null
    internal val offsets = mutableMapOf<String, Float>()
    /** The tag Next was last pressed against. */
    internal var pressed by mutableStateOf<String?>(null)
}

internal val LocalStepFlow = compositionLocalOf<StepFlowRegistry?> { null }

/** The missing answer that is marked now: the one Next was pressed against, while it is still missing. */
internal val LocalStepMark = compositionLocalOf<StepMissing?> { null }

/**
 * Lets a StepFlow find this element when it is the missing answer. [Choice]
 * and [Field] apply it themselves; use it on any other answer you draw.
 */
fun Modifier.stepAnswer(tag: String): Modifier = composed {
    val flow = LocalStepFlow.current
    if (flow == null) this else this.onGloballyPositioned { c ->
        val root = flow.content ?: return@onGloballyPositioned
        if (root.isAttached && c.isAttached) {
            flow.offsets[tag] = c.positionInRoot().y - root.positionInRoot().y
        }
    }
}

/** The sentence to draw beside [tag] when it is the marked missing answer, else null. */
@Composable
fun rememberStepMark(tag: String): String? {
    val m = LocalStepMark.current ?: return null
    return if (m.tag == tag) m.message else null
}

@Composable
fun StepFlow(
    tag: String,
    steps: List<String>,
    current: String,
    title: String,
    onNext: () -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    lead: String? = null,
    missing: StepMissing? = null,
    /**
     * Whether an answer is still missing AT THE PRESS, read from the source [missing] was drawn from. [missing] is
     * what the last frame drew; an answer given since (the last character of a password confirm, typed within the
     * frame before the press) is not in it yet, and a press decided on it marked an answer that was already given
     * and did not advance: the iOS card first run stopped at "Next" on the first step every time (local iOS leg,
     * 2026-12-10), and a second press a frame later moved. The default trusts the drawn [missing].
     */
    stillMissing: () -> Boolean = { true },
    nextLabel: String = localizedString("mobile.common_next"),
    showNext: Boolean = true,
    hero: (@Composable () -> Unit)? = null,
    /**
     * Whether the step drawn just before this one drew the same [hero] (the wizard's band on its last steps). The hero
     * then stays as it is and only the step's words and answers arrive; else it arrives with them.
     */
    heroContinues: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val reduced = LocalReducedMotion.current
    val density = LocalDensity.current
    val (n, total) = stepPosition(steps, current)
    val scope = rememberCoroutineScope()

    // One registry and one scroll per step: a new step opens at its top.
    key(current) {
        val registry = remember { StepFlowRegistry() }
        val scroll = rememberTestableScrollState(name = "$tag.$current")
        // A mark lasts while that answer is still the missing one; answering it clears it.
        val mark = missing?.takeIf { it.tag == registry.pressed }
        val arrive = remember { Animatable(if (reduced) 1f else ARRIVE_FROM) }
        LaunchedEffect(Unit) { arrive.animateTo(1f, arriveSpec(reduced)) }
        // The step's words and answers arrive; the hero arrives with them only where the step before did not draw it.
        // Faded with the step, a band both steps draw went out and came back at the change: a blink of the largest
        // thing on the screen.
        val heroArrives = remember { !heroContinues }

        val pressNext: () -> Unit = {
            val m = missing
            if (m == null || !stillMissing()) {
                onNext()
            } else {
                registry.pressed = m.tag
                val y = registry.offsets[m.tag]
                if (y != null) {
                    val target = (y - with(density) { 24.dp.toPx() }).toInt().coerceAtLeast(0)
                    scope.launch { if (reduced) scroll.scrollTo(target) else scroll.animateScrollTo(target) }
                }
            }
        }

        Column(modifier = modifier.fillMaxSize().background(t.ground).imePadding()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                CompositionLocalProvider(LocalStepFlow provides registry, LocalStepMark provides mark) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scroll)
                            .onGloballyPositioned { registry.content = it }
                            .testable("$tag.$current", title),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (hero != null) {
                            Box(Modifier.fillMaxWidth().graphicsLayer { alpha = if (heroArrives) arrive.value else 1f }) { hero() }
                        }
                        Column(
                            modifier = Modifier
                                .graphicsLayer { alpha = arrive.value }
                                .widthIn(max = STEP_READING_WIDTH)
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp)
                                .padding(top = if (hero != null) 8.dp else 40.dp, bottom = 48.dp),
                        ) {
                            if (eyebrow != null) {
                                Text(eyebrow.uppercase(), style = type.label, color = t.mute)
                                Spacer(Modifier.height(10.dp))
                            }
                            Text(title, style = type.display, color = t.ink)
                            if (lead != null) {
                                Spacer(Modifier.height(12.dp))
                                Text(lead, style = type.body.copy(fontSize = type.body.fontSize * 1.08f), color = t.dim)
                            }
                            Spacer(Modifier.height(32.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(28.dp), content = content)
                        }
                    }
                }
                MoreBelow(
                    visible = scroll.canScrollForward,
                    tag = "${tag}__more.$current",
                    onClick = {
                        val page = (scroll.viewportSize * 0.8f).toInt()
                        scope.launch { if (reduced) scroll.scrollTo(scroll.value + page) else scroll.animateScrollTo(scroll.value + page) }
                    },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
            StepBar(
                tag = tag,
                current = current,
                position = localizedString("mobile.step_position", mapOf("n" to "$n", "total" to "$total")),
                onBack = onBack,
                onNext = pressNext,
                nextLabel = nextLabel,
                showNext = showNext,
            )
        }
    }
}

/**
 * Where a step's arrival starts: never from nothing. The step before is gone at the change, and an animation moves
 * only from the frame after it starts, so from 0 the first frames of every step were an empty screen (one or two
 * frames of a 15 fps clip on a busy machine).
 */
private const val ARRIVE_FROM = 0.4f

/** The fade and the cue that say there is more below. Gone at the bottom. */
@Composable
private fun MoreBelow(visible: Boolean, tag: String, onClick: () -> Unit, modifier: Modifier) {
    val t = CirisTheme.tokens
    val reduced = LocalReducedMotion.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(quietSpec(reduced)),
        exit = fadeOut(quietSpec(reduced)),
        modifier = modifier,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(72.dp)
                .background(Brush.verticalGradient(listOf(t.ground.copy(alpha = 0f), t.ground.copy(alpha = 0.92f), t.ground))),
            contentAlignment = Alignment.BottomCenter,
        ) {
            val label = localizedString("mobile.step_more_below")
            Row(
                modifier = Modifier
                    .padding(bottom = 10.dp)
                    .clip(CirisShape.chip)
                    .background(t.raised)
                    .border(CirisShape.hairlineWidth, t.hairlineStrong, CirisShape.chip)
                    .testableClickable(tag, label) { onClick() }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(label, style = CirisTheme.type.label, color = t.dim)
                Chevron(down = true, modifier = Modifier.size(10.dp))
            }
        }
    }
}

/** A small open chevron, drawn: pointing down, or to where one reads on when [down] is false. */
@Composable
internal fun Chevron(down: Boolean, modifier: Modifier = Modifier, rotation: Float = 0f) {
    val c = CirisTheme.tokens.dim
    val on = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 90f else -90f
    Canvas(modifier.graphicsLayer { rotationZ = rotation + if (down) 0f else on }) {
        val w = size.width
        val h = size.height
        val stroke = 1.5.dp.toPx()
        drawLine(c, androidx.compose.ui.geometry.Offset(w * 0.1f, h * 0.3f), androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.72f), stroke, StrokeCap.Round)
        drawLine(c, androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.72f), androidx.compose.ui.geometry.Offset(w * 0.9f, h * 0.3f), stroke, StrokeCap.Round)
    }
}

/** Back · "2 of 5" · Next. Back and Next share the width equally, so the position sits in the middle. */
@Composable
private fun StepBar(
    tag: String,
    current: String,
    position: String,
    onBack: (() -> Unit)?,
    onNext: () -> Unit,
    nextLabel: String,
    showNext: Boolean,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    Column(Modifier.fillMaxWidth().background(t.ground).navigationBarsPadding()) {
        HorizontalDivider(thickness = CirisShape.hairlineWidth, color = t.hairline)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Row(
                modifier = Modifier
                    .widthIn(max = STEP_READING_WIDTH)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (onBack != null) {
                        CirisTextButton(localizedString("mobile.common_back"), tag = "${tag}__back.$current", onClick = onBack)
                    }
                }
                Text(
                    position,
                    style = type.label,
                    color = t.mute,
                    maxLines = 1,
                    overflow = TextOverflow.Visible,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    if (showNext) {
                        CirisButton(nextLabel, tag = "${tag}__next.$current", onClick = onNext)
                    }
                }
            }
        }
    }
}

/** The sentence beside a marked answer (or any error line): a glyph and one line in `danger`. */
@Composable
internal fun ErrorLine(text: String, tag: String, modifier: Modifier = Modifier) {
    val t = CirisTheme.tokens
    Row(
        modifier = modifier.testable(tag, text),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        ai.ciris.mobile.shared.ui.glyphs.Glyph(
            ai.ciris.mobile.shared.ui.glyphs.GlyphName.ERROR,
            tint = t.danger,
            size = 16.dp,
            modifier = Modifier.padding(top = 2.dp),
        )
        Text(text, style = CirisTheme.type.body, color = t.danger)
    }
}
