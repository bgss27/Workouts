package com.fittrack.app.ui.routines

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fittrack.app.data.entity.Exercise
import com.fittrack.app.data.entity.TrackingMode
import com.fittrack.app.data.repository.RoutineText
import com.fittrack.app.di.AppModule
import com.fittrack.app.ui.components.CardGap
import com.fittrack.app.ui.components.DetailHeader
import com.fittrack.app.ui.components.ExercisePickerSheet
import com.fittrack.app.ui.components.PrimaryButton
import com.fittrack.app.ui.components.ScreenGutter
import com.fittrack.app.ui.components.Tile
import com.fittrack.app.ui.components.TonalButton
import com.fittrack.app.ui.components.fitTextFieldColors
import com.fittrack.app.ui.theme.FitMotion
import com.fittrack.app.ui.theme.rememberFitHaptics
import com.fittrack.app.ui.theme.tabular

/**
 * Build or change one of the user's own routines: name, optional description
 * and an ordered exercise list with sets and a target per exercise.
 *
 * [onClose] leaves without saving; [onSaved] runs after a successful save.
 */
@Composable
fun RoutineEditorScreen(
    appModule: AppModule,
    routineId: Long?,
    onSaved: (Long) -> Unit,
    onClose: () -> Unit,
) {
    val viewModel: RoutineEditorViewModel = viewModel(
        factory = RoutineEditorViewModel.Factory(
            appModule.routineRepository,
            appModule.exerciseRepository,
            routineId,
        )
    )
    val state by viewModel.state.collectAsState()
    val haptics = rememberFitHaptics()

    var showPicker by remember { mutableStateOf(false) }
    var showDiscard by remember { mutableStateOf(false) }
    // Exercises ticked in the picker, in the order they were ticked.
    var picked by remember { mutableStateOf(listOf<Exercise>()) }

    fun attemptClose() {
        if (viewModel.hasChanges) showDiscard = true else onClose()
    }
    BackHandler { attemptClose() }

    Scaffold(
        topBar = {
            DetailHeader(
                title = if (viewModel.isNew) "New routine" else "Edit routine",
                onBack = { attemptClose() },
            )
        },
        // Docked bar: the one primary action, never over the list.
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = ScreenGutter, vertical = 12.dp),
            ) {
                PrimaryButton(
                    text = "Save",
                    enabled = state.canSave,
                    onClick = {
                        haptics.success()
                        viewModel.save(onSaved)
                    },
                )
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = ScreenGutter, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(CardGap),
        ) {
            item(key = "fields") {
                Column(verticalArrangement = Arrangement.spacedBy(CardGap)) {
                    TextField(
                        value = state.name,
                        onValueChange = { viewModel.setName(it.take(60)) },
                        label = { Text("Name") },
                        singleLine = true,
                        shape = MaterialTheme.shapes.small,
                        colors = fitTextFieldColors(),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextField(
                        value = state.description,
                        onValueChange = { viewModel.setDescription(it.take(200)) },
                        label = { Text("Description (optional)") },
                        shape = MaterialTheme.shapes.small,
                        colors = fitTextFieldColors(),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                        ),
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            item(key = "exercises-title") {
                Text(
                    text = "Exercises",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            if (state.loaded && state.rows.isEmpty()) {
                item(key = "exercises-empty") {
                    Text(
                        text = "A routine needs at least one exercise.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            itemsIndexed(state.rows, key = { _, row -> "row-${row.key}" }) { index, row ->
                EditorRowCard(
                    row = row,
                    isFirst = index == 0,
                    isLast = index == state.rows.lastIndex,
                    onMove = { delta ->
                        haptics.selection()
                        viewModel.moveRow(row.key, delta)
                    },
                    onRemove = { viewModel.removeRow(row.key) },
                    onSets = { delta ->
                        haptics.selection()
                        viewModel.changeSets(row.key, delta)
                    },
                    onTarget = { viewModel.setTarget(row.key, it) },
                    // Moved, added and removed rows slide to their place.
                    modifier = Modifier.animateItem(
                        fadeInSpec = FitMotion.fade(),
                        placementSpec = FitMotion.snappy(IntOffset.VisibilityThreshold),
                        fadeOutSpec = FitMotion.fade(),
                    ),
                )
            }

            item(key = "add") {
                TonalButton(
                    text = "Add exercise",
                    icon = Icons.Default.Add,
                    onClick = {
                        picked = emptyList()
                        viewModel.resetPicker()
                        showPicker = true
                    },
                )
            }
        }
    }

    if (showPicker) {
        val exercises by viewModel.pickerExercises.collectAsState()
        val query by viewModel.query.collectAsState()
        val group by viewModel.group.collectAsState()
        ExercisePickerSheet(
            exercises = exercises,
            onPick = { exercise ->
                haptics.selection()
                picked = if (picked.any { it.id == exercise.id }) picked.filter { it.id != exercise.id }
                else picked + exercise
            },
            onDismiss = { showPicker = false },
            title = "Add exercise",
            subtitle = "Tap every exercise you want, then add them together.",
            query = query,
            onQueryChange = viewModel::setQuery,
            selectedGroup = group,
            onGroupChange = viewModel::setGroup,
            selectedIds = picked.map { it.id }.toSet(),
            onConfirm = {
                viewModel.addExercises(picked)
                showPicker = false
            },
        )
    }

    if (showDiscard) {
        AlertDialog(
            onDismissRequest = { showDiscard = false },
            title = { Text("Discard changes?") },
            confirmButton = {
                TextButton(onClick = { showDiscard = false; onClose() }) {
                    Text("Discard", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscard = false }) { Text("Keep editing") }
            },
        )
    }
}

/** Word after the target field: what the number means for this exercise. */
private fun targetLabel(mode: TrackingMode): String = when {
    mode.usesReps -> "reps"
    mode.usesDistance -> "target"
    else -> "sec"
}

@Composable
private fun EditorRowCard(
    row: EditorRow,
    isFirst: Boolean,
    isLast: Boolean,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit,
    onSets: (Int) -> Unit,
    onTarget: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Tile(modifier = modifier, contentPadding = PaddingValues(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 12.dp)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(row.exercise.name, style = MaterialTheme.typography.titleSmall)
                    Text(
                        row.exercise.muscleGroup.displayName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { onMove(-1) }, enabled = !isFirst) {
                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Move ${row.exercise.name} up")
                }
                IconButton(onClick = { onMove(1) }, enabled = !isLast) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Move ${row.exercise.name} down")
                }
                IconButton(onClick = onRemove) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Remove ${row.exercise.name}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Sets stepper, 1 to 10.
                IconButton(onClick = { onSets(-1) }, enabled = row.sets > RoutineText.MIN_SETS) {
                    Icon(Icons.Default.Remove, contentDescription = "One set fewer", modifier = Modifier.size(20.dp))
                }
                Text(
                    text = if (row.sets == 1) "1 set" else "${row.sets} sets",
                    style = MaterialTheme.typography.titleSmall.tabular(),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(min = 56.dp),
                )
                IconButton(onClick = { onSets(1) }, enabled = row.sets < RoutineText.MAX_SETS) {
                    Icon(Icons.Default.Add, contentDescription = "One set more", modifier = Modifier.size(20.dp))
                }
                Spacer(modifier = Modifier.weight(1f))
                TextField(
                    value = row.target,
                    onValueChange = onTarget,
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    colors = fitTextFieldColors(),
                    textStyle = MaterialTheme.typography.titleSmall.tabular().copy(textAlign = TextAlign.Center),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.width(96.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = targetLabel(row.exercise.trackingMode),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
