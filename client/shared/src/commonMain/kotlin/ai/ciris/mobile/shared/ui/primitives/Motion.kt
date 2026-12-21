package ai.ciris.mobile.shared.ui.primitives

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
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

/** The tween the parts share: short, eased, never bouncy. A snap when motion is reduced. */
fun <T> quietSpec(reduced: Boolean, millis: Int = 220): FiniteAnimationSpec<T> =
    if (reduced) snap() else tween(durationMillis = millis, easing = FastOutSlowInEasing)

/**
 * A step's arrival: the same length, decelerating. A step comes in from nothing (the one before is gone at the
 * change), and [quietSpec]'s ease starts slowly, so its first tenth of a second read as an empty screen: a blink at
 * every step, two frames of nothing in a 15 fps clip. Decelerating, the words are half there in the first frames
 * and settle after. A snap when motion is reduced.
 */
fun <T> arriveSpec(reduced: Boolean, millis: Int = 240): FiniteAnimationSpec<T> =
    if (reduced) snap() else tween(durationMillis = millis, easing = LinearOutSlowInEasing)
