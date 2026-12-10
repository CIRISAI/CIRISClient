package ai.ciris.mobile.shared.ui.primitives

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * MOTION, QUIET OR NONE.
 *
 * The first-run parts move in exactly three places: a step fades in, a
 * Disclosure opens, and the school swims. All three read this one flag. When
 * it is true nothing tweens and the school is drawn as one still frame.
 *
 * Provided by the host: the platform's own setting (Android's animator scale
 * at 0, iOS "Reduce Motion", a desktop preference) is read where the app is
 * assembled, not here. Until a host provides it, motion is on.
 */
val LocalReducedMotion = staticCompositionLocalOf { false }

/** The one tween the parts share: short, eased, never bouncy. A snap when motion is reduced. */
fun <T> quietSpec(reduced: Boolean, millis: Int = 220): FiniteAnimationSpec<T> =
    if (reduced) snap() else tween(durationMillis = millis, easing = FastOutSlowInEasing)
