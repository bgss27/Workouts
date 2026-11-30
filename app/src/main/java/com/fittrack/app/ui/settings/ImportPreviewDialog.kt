package com.fittrack.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fittrack.app.data.importer.ImportPlan
import com.fittrack.app.data.importer.ImportWeightUnit
import com.fittrack.app.ui.components.PillChip
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Shows what a CSV import would write before anything is saved: counts, date
 * range, how many exercise names matched the catalog, which ones will be
 * created, how many workouts are already in history, and — when the file
 * doesn't label its units — whether it was exported in kg or lbs.
 */
@Composable
fun ImportPreviewDialog(
    plan: ImportPlan,
    defaultUnit: ImportWeightUnit,
    busy: Boolean,
    onDismiss: () -> Unit,
    onImport: (ImportWeightUnit) -> Unit,
) {
    var unit by remember { mutableStateOf(defaultUnit) }
    val dateFormat = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
    fun date(millis: Long?): String =
        millis?.let { dateFormat.format(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())) }.orEmpty()
    fun plural(n: Int, noun: String) = "$n $noun${if (n == 1) "" else "s"}"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import from ${plan.source}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (plan.workoutCount == 0) {
                    Text(
                        if (plan.duplicateCount > 0)
                            "All ${plural(plan.duplicateCount, "workout")} in this file are already in your history. Nothing to import."
                        else "No workouts to import.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    Text(
                        "${plural(plan.workoutCount, "workout")} · ${plural(plan.setCount, "set")}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "${date(plan.firstStartMillis)} – ${date(plan.lastStartMillis)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "${plural(plan.matched.size, "exercise")} matched · " +
                            "${plural(plan.toCreate.size, "new exercise")} will be created",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (plan.toCreate.isNotEmpty()) {
                        val names = plan.toCreate.keys.take(4).joinToString(", ")
                        val more = plan.toCreate.size - 4
                        Text(
                            "New: $names${if (more > 0) " and $more more" else ""}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (plan.duplicateCount > 0) {
                        Text(
                            "${plural(plan.duplicateCount, "workout")} already in your history will be skipped",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (plan.weightUnitAmbiguous) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "This file doesn't say its units. It was exported in:",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PillChip(
                                label = "kg / km",
                                selected = unit == ImportWeightUnit.KG,
                                onClick = { unit = ImportWeightUnit.KG },
                            )
                            PillChip(
                                label = "lbs / miles",
                                selected = unit == ImportWeightUnit.LBS,
                                onClick = { unit = ImportWeightUnit.LBS },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (plan.workoutCount > 0) {
                TextButton(onClick = { onImport(unit) }, enabled = !busy) {
                    if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Import")
                }
            } else {
                TextButton(onClick = onDismiss) { Text("OK") }
            }
        },
        dismissButton = {
            if (plan.workoutCount > 0) TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") }
        },
    )
}
