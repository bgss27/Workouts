package com.fittrack.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fittrack.app.ui.theme.Numeric
import com.fittrack.app.ui.theme.tabular
import kotlinx.coroutines.delay

private val PRESET_SECONDS = listOf(60, 90, 120, 180, 300)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RestTimerSheet(
    endsAtMillis: Long?,
    onStartTimer: (Long) -> Unit,
    onCancelTimer: () -> Unit,
    onDismiss: () -> Unit,
) {
    val remaining = rememberCountdown(endsAtMillis)
    val isRunning = endsAtMillis != null && remaining > 0
    val isFinished = endsAtMillis != null && remaining == 0

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ScreenGutter, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Rest Timer", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = formatRestTime(remaining),
                style = MaterialTheme.typography.displayLarge.tabular(),
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                color = if (isFinished) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(24.dp))
            Text("Quick start", style = MaterialTheme.typography.labelMedium)
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                PRESET_SECONDS.forEach { seconds ->
                    PresetChip(
                        seconds = seconds,
                        modifier = Modifier.weight(1f),
                        onClick = { onStartTimer(System.currentTimeMillis() + seconds * 1000L) }
                    )
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
            if (isRunning) {
                TonalButton(text = "Cancel timer", icon = Icons.Default.Stop, onClick = onCancelTimer)
            } else if (isFinished) {
                PrimaryButton(text = "Done", onClick = onCancelTimer)
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

/**
 * Rest countdown docked above the workout's bottom buttons: a large timer in
 * thumb reach with −15 / +15 / Skip. Tapping the time opens the presets.
 */
@Composable
fun RestBar(
    endsAtMillis: Long,
    exerciseName: String?,
    /** Shift the end of the rest by this many seconds (±15). */
    onAdjust: (Int) -> Unit,
    onSkip: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val remaining = rememberCountdown(endsAtMillis)
    val over = remaining == 0
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(onClickLabel = "Rest timer presets", onClick = onOpen),
        ) {
            Text(
                text = if (over) "Rest over" else "Rest" + (exerciseName?.let { " · $it" } ?: ""),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = formatRestTime(remaining),
                style = Numeric.stat,
                maxLines = 1,
                softWrap = false,
                color = if (over) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
        }
        RestBarButton("−15", "Rest 15 seconds less") { onAdjust(-15) }
        RestBarButton("+15", "Rest 15 seconds more") { onAdjust(15) }
        RestBarButton("Skip", "Skip rest", emphasized = true, onClick = onSkip)
    }
}

@Composable
private fun RestBarButton(
    label: String,
    description: String,
    emphasized: Boolean = false,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 56.dp)
            .semantics { contentDescription = description },
        contentPadding = PaddingValues(horizontal = 8.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (emphasized) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * Counts down from now until [endsAtMillis] (epoch). Returns the remaining
 * whole seconds, recomposing while the timer is running. When [endsAtMillis]
 * is null, returns 0.
 */
@Composable
fun rememberCountdown(endsAtMillis: Long?): Int {
    if (endsAtMillis == null) return 0
    var now by remember(endsAtMillis) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(endsAtMillis) {
        while (System.currentTimeMillis() < endsAtMillis) {
            now = System.currentTimeMillis()
            delay(200)
        }
        now = endsAtMillis
    }
    return ((endsAtMillis - now) / 1000L).coerceAtLeast(0L).toInt()
}

@Composable
private fun PresetChip(seconds: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    // Tonal capsule, the same family as SmallTonalButton but with tight
    // padding so five presets fit on one row.
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 40.dp),
        shape = CircleShape,
        contentPadding = PaddingValues(vertical = 10.dp, horizontal = 4.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Text(
            text = formatPreset(seconds),
            style = MaterialTheme.typography.labelMedium.tabular(),
            maxLines = 1,
            softWrap = false,
        )
    }
}

private fun formatPreset(seconds: Int): String = when {
    seconds < 60 -> "${seconds}s"
    seconds % 60 == 0 -> "${seconds / 60}m"
    else -> "${seconds / 60}m ${seconds % 60}s"
}

private fun formatRestTime(totalSeconds: Int): String {
    val mm = totalSeconds / 60
    val ss = totalSeconds % 60
    return "%d:%02d".format(mm, ss)
}
