package com.fittrack.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fittrack.app.data.backup.RestorePreview
import com.fittrack.app.ui.theme.FitTrackTheme
import com.fittrack.app.ui.theme.tabular
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Last step before a restore: what is in the picked backup, and a plain
 * warning that it replaces what is in the app now.
 */
@Composable
fun RestoreConfirmDialog(
    preview: RestorePreview,
    busy: Boolean,
    onRestore: () -> Unit,
    onDismiss: () -> Unit,
) {
    val format = remember { DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT) }
    val madeAt = preview.createdAtMillis
        ?.let { format.format(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())) }
    val counts = preview.counts
    val current = preview.currentWorkouts

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Restore backup") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    if (madeAt != null) "Backup from $madeAt" else "Backup",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                CountRow("Workouts", counts.workouts)
                CountRow("Routines", counts.routines)
                if (counts.customExercises > 0) CountRow("Custom exercises", counts.customExercises)
                if (counts.bodyMetrics > 0) CountRow("Body check-ins", counts.bodyMetrics)
                Spacer(Modifier.height(4.dp))
                Text(
                    "This replaces everything in the app now ($current ${if (current == 1) "workout" else "workouts"}).",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = FitTrackTheme.colors.warning,
                )
                Text(
                    "Progress photos are not included. FitTrack restarts to finish.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onRestore, enabled = !busy) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text("Restore", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } },
    )
}

@Composable
private fun CountRow(label: String, value: Int) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("$value", style = MaterialTheme.typography.bodyMedium.tabular())
    }
}

/** A title, one or two sentences and OK: refused backups and the result of a restore. */
@Composable
fun MessageDialog(title: String, message: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
    )
}
