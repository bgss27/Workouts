package com.fittrack.app.ui.workout

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Share
import com.fittrack.app.share.ShareSummary
import com.fittrack.app.ui.components.PrimaryButton
import com.fittrack.app.ui.components.Stat
import com.fittrack.app.ui.components.StatRow
import com.fittrack.app.ui.theme.tabular
import com.fittrack.app.ui.components.TonalButton
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.fittrack.app.ui.components.rememberCountUp
import com.fittrack.app.ui.theme.FitMotion
import com.fittrack.app.ui.theme.Sky
import com.fittrack.app.ui.theme.Volt
import com.fittrack.app.ui.theme.rememberFitHaptics
import com.fittrack.app.ui.theme.rememberReduceMotion
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.fittrack.app.data.WeightUnits
import com.fittrack.app.domain.analysis.PRResult
import nl.dionsegijn.konfetti.compose.KonfettiView
import nl.dionsegijn.konfetti.core.Party
import nl.dionsegijn.konfetti.core.Position
import nl.dionsegijn.konfetti.core.emitter.Emitter
import java.util.concurrent.TimeUnit

/**
 * Full-screen wrap-up shown after every saved workout: confetti, the
 * session's headline stats, PR rows when any were hit, and Share / Continue.
 */
@Composable
fun PostWorkoutCelebration(
    prs: List<PRResult>,
    summary: ShareSummary?,
    displayUnit: String,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
    /** Non-null offers "Save as routine" (the workout did not start from a routine). */
    onSaveAsRoutine: (() -> Unit)? = null,
    /** The workout has just been saved as a routine: show that instead of the button. */
    savedAsRoutine: Boolean = false,
) {
    val haptics = rememberFitHaptics()
    val reduceMotion = rememberReduceMotion()

    // One success buzz as the wrap-up appears.
    LaunchedEffect(Unit) { haptics.success() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            // Confetti layer, in the brand colours only. Left out when the
            // system "Remove animations" setting is on.
            if (!reduceMotion) {
                val party = remember {
                    Party(
                        speed = 0f,
                        maxSpeed = 30f,
                        damping = 0.9f,
                        spread = 360,
                        colors = listOf(Volt.toArgb(), Color.White.toArgb(), Sky.toArgb()),
                        position = Position.Relative(0.5, 0.3),
                        emitter = Emitter(duration = 250, TimeUnit.MILLISECONDS).max(120),
                    )
                }
                KonfettiView(
                    modifier = Modifier.fillMaxSize(),
                    parties = listOf(party),
                )
            }

            // The card settles into place; the seal or trophy on it bounces once.
            var entered by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { entered = true }
            val scale by animateFloatAsState(
                targetValue = if (entered) 1f else 0.92f,
                animationSpec = FitMotion.snappy(),
                label = "celebrationCardScale",
            )
            val iconScale = remember { Animatable(if (reduceMotion) 1f else 0.6f) }
            LaunchedEffect(Unit) { iconScale.animateTo(1f, FitMotion.bouncy()) }
            // The three stats count up from zero.
            val count = rememberCountUp()

            Surface(
                modifier = Modifier
                    .padding(32.dp)
                    .scale(scale),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
                shadowElevation = 12.dp,
            ) {
                Column(
                    modifier = Modifier
                        // Scrolls rather than clipping when large text makes
                        // the card taller than the screen.
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 28.dp)
                        .widthIn(max = 360.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = if (prs.isNotEmpty()) Icons.Default.EmojiEvents else Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = if (prs.isNotEmpty()) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .size(72.dp)
                            .scale(iconScale.value),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = when {
                            prs.size == 1 -> "New Personal Record!"
                            prs.size > 1 -> "${prs.size} New PRs!"
                            else -> "Workout complete"
                        },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    if (summary != null) {
                        Spacer(modifier = Modifier.height(16.dp))
                        // volumeText is "4.2k kg": the number is the stat,
                        // the unit joins its label so three columns fit.
                        val volumeNumber = summary.volumeText.substringBeforeLast(' ')
                        val volumeUnit = summary.volumeText.substringAfterLast(' ', "")
                        val volumeLabel =
                            if (volumeUnit.isEmpty() || volumeUnit == volumeNumber) "volume" else "volume ($volumeUnit)"
                        val finalStats = listOf(
                            Stat("${summary.durationMinutes}", "min"),
                            Stat("${summary.setCount}", "sets"),
                            Stat(volumeNumber, volumeLabel),
                        )
                        StatRow(
                            stats = if (count >= 1f) finalStats else listOf(
                                Stat(countedUp("${summary.durationMinutes}", count), "min"),
                                Stat(countedUp("${summary.setCount}", count), "sets"),
                                Stat(countedUp(volumeNumber, count), volumeLabel),
                            ),
                            // Counting, not rolling; sized for the final values.
                            rolling = false,
                            measureAs = finalStats,
                        )
                        if (summary.streakWeeks > 0) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "\uD83D\uDD25 ${summary.streakWeeks}-week streak",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(20.dp))

                    prs.take(3).forEach { pr ->
                        PrRow(pr = pr, displayUnit = displayUnit)
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    if (prs.size > 3) {
                        Text(
                            text = "+${prs.size - 3} more",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    if (summary != null) {
                        TonalButton(text = "Share", icon = Icons.Default.Share, onClick = onShare)
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                    if (savedAsRoutine) {
                        Text(
                            text = "Saved to My routines",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    } else if (onSaveAsRoutine != null) {
                        TonalButton(
                            text = "Save as routine",
                            icon = Icons.Default.BookmarkAdd,
                            onClick = onSaveAsRoutine,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                    PrimaryButton(text = "Continue", onClick = onDismiss)
                }
            }
        }
    }
}

@Composable
private fun PrRow(pr: PRResult, displayUnit: String) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.4f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Default.TrendingUp,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = pr.exerciseName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Previous: ${WeightUnits.format(pr.previousBest1RM, displayUnit)}",
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = WeightUnits.format(pr.newBest1RM, displayUnit),
                    style = MaterialTheme.typography.titleMedium.tabular(),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "+${WeightUnits.format(pr.delta, displayUnit)}",
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

/**
 * [text] part-way through counting up: its leading number scaled by
 * [fraction], with the same number of decimals and any suffix kept
 * ("4.2k" at one half reads "2.1k"). Text with no leading number is returned
 * unchanged.
 */
private fun countedUp(text: String, fraction: Float): String {
    val match = LEADING_NUMBER.find(text) ?: return text
    val number = match.value
    val target = number.replace(',', '.').toDoubleOrNull() ?: return text
    val separator = number.firstOrNull { it == '.' || it == ',' }
    val decimals = if (separator == null) 0 else number.length - number.indexOf(separator) - 1
    val shown = "%.${decimals}f".format(java.util.Locale.ROOT, target * fraction)
    return (if (separator == null) shown else shown.replace('.', separator)) + text.substring(number.length)
}

private val LEADING_NUMBER = Regex("^\\d+(?:[.,]\\d+)?")
