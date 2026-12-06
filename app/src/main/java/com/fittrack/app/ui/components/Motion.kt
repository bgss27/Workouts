package com.fittrack.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import com.fittrack.app.ui.theme.FitMotion
import com.fittrack.app.ui.theme.rememberReduceMotion
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * A number whose digits roll when they change, one digit at a time, instead of
 * the whole string cross-fading. Use a tabular [style] so the digits keep
 * their columns. [countsDown] rolls the other way, for a countdown.
 *
 * Reads as one piece of text to accessibility and keeps a fixed baseline, so
 * it can sit in a baseline-aligned row without jumping mid-roll.
 */
@Composable
fun RollingDigits(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    countsDown: Boolean = false,
) {
    if (rememberReduceMotion()) {
        Text(text = text, style = style, color = color, maxLines = 1, softWrap = false, modifier = modifier)
        return
    }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val resolved = LocalTextStyle.current.merge(style)
    val baseline = remember(resolved, density) {
        measurer.measure("0", resolved, density = density).firstBaseline.roundToInt()
    }
    Row(
        modifier = modifier
            .clearAndSetSemantics { this.text = AnnotatedString(text) }
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                layout(
                    placeable.width,
                    placeable.height,
                    mapOf(FirstBaseline to baseline, LastBaseline to baseline),
                ) { placeable.place(0, 0) }
            },
    ) {
        text.forEachIndexed { i, ch ->
            // Keyed from the right, so the ones digit stays the ones digit
            // when the number gains or loses a place.
            key(text.length - i) {
                if (ch.isDigit()) {
                    AnimatedContent(
                        targetState = ch,
                        transitionSpec = {
                            val dir = if (countsDown) -1 else 1
                            (slideInVertically(FitMotion.snappy(IntOffset.VisibilityThreshold)) { h -> dir * h } +
                                fadeIn(FitMotion.fade()))
                                .togetherWith(
                                    slideOutVertically(FitMotion.snappy(IntOffset.VisibilityThreshold)) { h -> -dir * h } +
                                        fadeOut(FitMotion.fade())
                                )
                        },
                        label = "digit",
                    ) { digit ->
                        Text(text = digit.toString(), style = style, color = color, maxLines = 1, softWrap = false)
                    }
                } else {
                    Text(text = ch.toString(), style = style, color = color, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

/**
 * Runs from 0 to 1 once, over the count-up time, when it enters composition
 * (and again when [key] changes). Multiply a stat by it to count the stat up.
 */
@Composable
fun rememberCountUp(key: Any? = Unit): Float {
    val reduce = rememberReduceMotion()
    val progress = remember(key) { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(key) { progress.animateTo(1f, FitMotion.countUp()) }
    return progress.value
}

/**
 * Snackbar host for the undo bar: it slides up from the bottom with a fade and
 * leaves the same way, instead of the default scale-in.
 */
@Composable
fun SlideUpSnackbarHost(hostState: SnackbarHostState, modifier: Modifier = Modifier) {
    val current = hostState.currentSnackbarData
    var shown by remember { mutableStateOf<SnackbarData?>(null) }
    if (current != null) shown = current
    // Timed snackbars dismiss themselves; indefinite ones are the caller's.
    LaunchedEffect(current) {
        val data = current ?: return@LaunchedEffect
        val millis = when (data.visuals.duration) {
            SnackbarDuration.Indefinite -> return@LaunchedEffect
            SnackbarDuration.Long -> 10_000L
            SnackbarDuration.Short -> 4_000L
        }
        delay(millis)
        data.dismiss()
    }
    AnimatedVisibility(
        visible = current != null,
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
        enter = slideInVertically(FitMotion.snappy(IntOffset.VisibilityThreshold)) { it } + fadeIn(FitMotion.fade()),
        exit = slideOutVertically(FitMotion.snappy(IntOffset.VisibilityThreshold)) { it } + fadeOut(FitMotion.fade()),
    ) {
        shown?.let { Snackbar(snackbarData = it) }
    }
}
