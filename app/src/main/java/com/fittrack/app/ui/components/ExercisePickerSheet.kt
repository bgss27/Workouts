package com.fittrack.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.fittrack.app.data.entity.Exercise
import com.fittrack.app.data.entity.MuscleGroup
import com.fittrack.app.data.repository.ExerciseImageRepository

/**
 * The one exercise picker: a full-height bottom sheet with search, the muscle
 * group pills and a thumbnail list. Used to add an exercise to a live
 * workout, to a past workout, and to swap an exercise.
 *
 * The caller owns the filtering: [exercises] is the list to show for the
 * current [query] and [selectedGroup]. Pass a null [onQueryChange] or
 * [onGroupChange] to hide that control (the swap list is already narrowed to
 * one muscle group). [onCreateCustom] adds a "Create custom exercise" row.
 *
 * Picking several: pass [selectedIds] (the caller toggles an id in [onPick])
 * and [onConfirm]; rows then show a tick and a "Add N exercises" button is
 * docked at the bottom.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExercisePickerSheet(
    exercises: List<Exercise>,
    onPick: (Exercise) -> Unit,
    onDismiss: () -> Unit,
    title: String = "Add Exercise",
    subtitle: String? = null,
    query: String = "",
    onQueryChange: ((String) -> Unit)? = null,
    selectedGroup: MuscleGroup? = null,
    onGroupChange: ((MuscleGroup?) -> Unit)? = null,
    onCreateCustom: (() -> Unit)? = null,
    emptyText: String = "No exercises match.",
    rowActionLabel: String? = "Add",
    selectedIds: Set<Long>? = null,
    onConfirm: (() -> Unit)? = null,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        // Full height, but the handle stays clear of the status bar.
        modifier = Modifier.statusBarsPadding(),
    ) {
        Column(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
            Column(modifier = Modifier.padding(horizontal = ScreenGutter)) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                if (subtitle != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (onQueryChange != null) {
                    Spacer(Modifier.height(12.dp))
                    TextField(
                        value = query,
                        onValueChange = onQueryChange,
                        placeholder = { Text("Search exercises") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.small,
                        colors = fitTextFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            if (onGroupChange != null) {
                Spacer(Modifier.height(8.dp))
                MuscleGroupChipRow(selectedGroup = selectedGroup, onGroupSelected = onGroupChange)
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                if (onCreateCustom != null) {
                    item(key = "create-custom") {
                        PickerRow(
                            title = "Create custom exercise",
                            subtitle = null,
                            thumbUrl = null,
                            placeholderIcon = Icons.Default.AddCircle,
                            accent = true,
                            trailingLabel = null,
                            onClick = onCreateCustom,
                        )
                    }
                }
                if (exercises.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            emptyText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = ScreenGutter, vertical = 16.dp),
                        )
                    }
                }
                items(exercises, key = { it.id }) { exercise ->
                    val thumbUrl = remember(exercise.name) {
                        ExerciseImageRepository.getExerciseImages(exercise.name).firstOrNull()
                    }
                    PickerRow(
                        title = exercise.name,
                        subtitle = buildString {
                            append(exercise.muscleGroup.displayName)
                            exercise.secondaryMuscleGroup?.let { append(" / ${it.displayName}") }
                        },
                        thumbUrl = thumbUrl,
                        placeholderIcon = Icons.Default.FitnessCenter,
                        accent = false,
                        trailingLabel = rowActionLabel,
                        selected = selectedIds?.contains(exercise.id),
                        onClick = { onPick(exercise) },
                    )
                }
                item(key = "bottom-space") { Spacer(Modifier.height(24.dp)) }
            }
            if (selectedIds != null && onConfirm != null) {
                val count = selectedIds.size
                PrimaryButton(
                    text = when (count) {
                        0 -> "Add exercises"
                        1 -> "Add 1 exercise"
                        else -> "Add $count exercises"
                    },
                    onClick = onConfirm,
                    enabled = count > 0,
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(horizontal = ScreenGutter, vertical = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun PickerRow(
    title: String,
    subtitle: String?,
    thumbUrl: String?,
    placeholderIcon: ImageVector,
    accent: Boolean,
    trailingLabel: String?,
    onClick: () -> Unit,
    /** Non-null in pick-several mode: whether this row is ticked. */
    selected: Boolean? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = ScreenGutter, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            if (thumbUrl != null) {
                AsyncImage(
                    model = thumbUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(44.dp),
                )
            } else {
                Icon(
                    placeholderIcon,
                    contentDescription = null,
                    tint = if (accent) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (selected == true) {
            Icon(
                Icons.Default.CheckCircle,
                contentDescription = "Selected",
                tint = MaterialTheme.colorScheme.primary,
            )
        } else if (trailingLabel != null) {
            Icon(
                Icons.Default.Add,
                contentDescription = trailingLabel,
                tint = if (selected == null) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
