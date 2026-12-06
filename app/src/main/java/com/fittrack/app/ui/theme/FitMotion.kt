package com.fittrack.app.ui.theme

import android.os.Build
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView

/**
 * The app's motion tokens. Every animation spec comes from here so the app
 * moves one way: no ad-hoc tweens in screens.
 *
 *   snappy   controls and rows: a spring with no bounce, settles in ~0.25 s
 *   bouncy   the set check and the celebration: a spring with visible overshoot
 *   fade     opacity and colour changes: ~0.15 s
 *
 * The rest are the few timed pieces that are not springs (a count-up, a chart
 * drawing in, the two halves of a tab fade-through).
 *
 * With the system "Remove animations" setting on, Compose runs all of these
 * with a duration scale of zero, so they land instantly. Motion that is not a
 * Compose animation (confetti, a per-frame progress line) checks
 * [rememberReduceMotion] itself.
 */
object FitMotion {
    private const val SNAPPY_STIFFNESS = 700f
    private const val BOUNCY_STIFFNESS = Spring.StiffnessMediumLow
    private const val BOUNCY_DAMPING = Spring.DampingRatioMediumBouncy

    const val FADE_MILLIS = 150
    const val COUNT_UP_MILLIS = 600

    fun <T> snappy(visibilityThreshold: T? = null): SpringSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = SNAPPY_STIFFNESS,
        visibilityThreshold = visibilityThreshold,
    )

    fun <T> bouncy(visibilityThreshold: T? = null): SpringSpec<T> = spring(
        dampingRatio = BOUNCY_DAMPING,
        stiffness = BOUNCY_STIFFNESS,
        visibilityThreshold = visibilityThreshold,
    )

    fun <T> fade(): TweenSpec<T> = tween(durationMillis = FADE_MILLIS, easing = LinearOutSlowInEasing)

    /** Tab fade-through: the old tab leaves quickly, then the new one fades in. */
    fun <T> fadeThroughOut(): TweenSpec<T> = tween(durationMillis = FADE_MILLIS / 2, easing = LinearOutSlowInEasing)
    fun <T> fadeThroughIn(): TweenSpec<T> =
        tween(durationMillis = FADE_MILLIS, delayMillis = FADE_MILLIS / 2, easing = LinearOutSlowInEasing)

    /** Celebration stats counting up from zero. */
    fun <T> countUp(): TweenSpec<T> = tween(durationMillis = COUNT_UP_MILLIS, easing = FastOutSlowInEasing)

    /** A chart drawing itself in when its series changes. */
    fun <T> draw(): FiniteAnimationSpec<T> = tween(durationMillis = 800, easing = FastOutSlowInEasing)

    /** One leg of the looping exercise-movement illustration. */
    fun <T> illustrationLoop(): TweenSpec<T> = tween(durationMillis = 2000, easing = FastOutSlowInEasing)
}

/** True when the system "Remove animations" setting is on (animator scale 0). */
@Composable
fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/**
 * Haptics by what happened, not by which vibration to play. Uses the platform
 * feedback constants, so the system touch-feedback setting is respected; newer
 * constants fall back to older ones below their API level.
 */
class FitHaptics(private val view: View) {
    /** A set was ticked: one firm confirming tap. */
    fun setTicked() = perform(
        if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS
    )

    /** The tick was refused: the row has nothing to log yet. */
    fun rejected() = perform(
        when {
            Build.VERSION.SDK_INT >= 30 -> HapticFeedbackConstants.REJECT
            Build.VERSION.SDK_INT >= 27 -> HapticFeedbackConstants.TEXT_HANDLE_MOVE
            else -> HapticFeedbackConstants.CLOCK_TICK
        }
    )

    /** Rest finished, or the workout was saved: one strong buzz. */
    fun success() = perform(HapticFeedbackConstants.LONG_PRESS)

    /** A light tick for a selection: a chip, an RPE value, rest plus or minus 15. */
    fun selection() = perform(
        if (Build.VERSION.SDK_INT >= 27) HapticFeedbackConstants.TEXT_HANDLE_MOVE else HapticFeedbackConstants.CLOCK_TICK
    )

    /** One per second over the last seconds of a rest. */
    fun countdownTick() = perform(HapticFeedbackConstants.CLOCK_TICK)

    /** Scrubbing a chart onto another data point. */
    fun scrubTick() = perform(
        when {
            Build.VERSION.SDK_INT >= 34 -> HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
            Build.VERSION.SDK_INT >= 27 -> HapticFeedbackConstants.TEXT_HANDLE_MOVE
            else -> HapticFeedbackConstants.CLOCK_TICK
        }
    )

    private fun perform(constant: Int) {
        view.performHapticFeedback(constant)
    }
}

@Composable
fun rememberFitHaptics(): FitHaptics {
    val view = LocalView.current
    return remember(view) { FitHaptics(view) }
}
