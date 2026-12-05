package com.fittrack.app.ui.workout

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fittrack.app.data.WeightUnits
import com.fittrack.app.ui.components.CardGap
import com.fittrack.app.ui.components.DetailHeader
import com.fittrack.app.ui.components.ExercisePickerSheet
import com.fittrack.app.ui.components.ScreenGutter
import com.fittrack.app.ui.components.Tile
import com.fittrack.app.ui.components.TonalButton
import com.fittrack.app.ui.components.fitTextFieldColors
import com.fittrack.app.data.entity.MuscleGroup
import com.fittrack.app.di.AppModule
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Form to log a workout that already happened. Mirrors the iOS
 * `LogPastWorkoutView`.
 *
 * Entry points: Calendar tab (top-bar `+` action) and individual empty-day
 * cards in the calendar's selected-day panel.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogPastWorkoutScreen(
    appModule: AppModule,
    initialDateMillis: Long?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
) {
    val viewModel: LogPastWorkoutViewModel = viewModel(
        factory = LogPastWorkoutViewModel.Factory(
            appModule.workoutRepository,
            appModule.exerciseRepository,
            initialDateMillis,
        )
    )

    val state by viewModel.ui.collectAsState()
    val canSave by viewModel.canSave.collectAsState()
    val context = LocalContext.current
    val unit = remember { WeightUnits.preferred(context) }

    var showDatePicker by remember { mutableStateOf(false) }
    var showStartTimePicker by remember { mutableStateOf(false) }
    var showEndTimePicker by remember { mutableStateOf(false) }
    var showExercisePicker by remember { mutableStateOf(false) }

    LaunchedEffect(state.saved) {
        if (state.saved) onSaved()
    }

    Scaffold(
        topBar = {
            DetailHeader(title = "Log Past Workout", onBack = onBack, actions = {
                    TextButton(
                        onClick = { viewModel.save(weightUnitIsLbs = unit == WeightUnits.LBS) },
                        enabled = canSave,
                    ) { Text("Save") }
                })
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = ScreenGutter, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(CardGap),
        ) {
            item {
                Text("When", style = MaterialTheme.typography.labelLarge)
            }
            item { WhenCard(
                date = state.date,
                startTime = state.startTime,
                endTime = state.endTime,
                onDate = { showDatePicker = true },
                onStart = { showStartTimePicker = true },
                onEnd = { showEndTimePicker = true },
            ) }
            item {
                Text("Exercises", style = MaterialTheme.typography.labelLarge)
            }
            if (state.entries.isEmpty()) {
                item {
                    Text(
                        text = "Add the exercises you did. Tap Add Exercise below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    )
                }
            }
            items(state.entries, key = { it.id }) { entry ->
                PastExerciseCard(
                    entry = entry,
                    weightUnit = unit,
                    onAddSet = { viewModel.addSet(entry.id) },
                    onRemoveSet = { setId -> viewModel.removeSet(entry.id, setId) },
                    onUpdateSet = { setId, transform -> viewModel.updateSet(entry.id, setId, transform) },
                    onRemoveExercise = { viewModel.removeExercise(entry.id) },
                )
            }
            item {
                TonalButton(
                    text = "Add Exercise",
                    icon = Icons.Default.Add,
                    onClick = { showExercisePicker = true },
                )
            }
            item {
                Text("Notes (optional)", style = MaterialTheme.typography.labelLarge)
            }
            item {
                TextField(
                    value = state.notes,
                    onValueChange = viewModel::setNotes,
                    placeholder = { Text("How did it go?") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 5,
                    shape = MaterialTheme.shapes.small,
                    colors = fitTextFieldColors(),
                )
            }
        }
    }

    // Pickers — Material3 already-built widgets.
    if (showDatePicker) {
        PastDatePickerSheet(
            initial = state.date,
            onDismiss = { showDatePicker = false },
            onConfirm = { date -> viewModel.setDate(date); showDatePicker = false },
        )
    }
    if (showStartTimePicker) {
        PastTimePickerSheet(
            initial = state.startTime,
            onDismiss = { showStartTimePicker = false },
            onConfirm = { time -> viewModel.setStartTime(time); showStartTimePicker = false },
        )
    }
    if (showEndTimePicker) {
        PastTimePickerSheet(
            initial = state.endTime,
            onDismiss = { showEndTimePicker = false },
            onConfirm = { time -> viewModel.setEndTime(time); showEndTimePicker = false },
        )
    }
    if (showExercisePicker) {
        val filtered = remember(state.availableExercises, state.pickerMuscleGroup, state.pickerQuery) {
            state.availableExercises.filter { ex ->
                val mg = state.pickerMuscleGroup == null || ex.muscleGroup == state.pickerMuscleGroup
                val q = state.pickerQuery.isBlank() || ex.name.contains(state.pickerQuery, ignoreCase = true)
                mg && q
            }
        }
        ExercisePickerSheet(
            exercises = filtered,
            onPick = { ex ->
                viewModel.addExercise(ex)
                showExercisePicker = false
            },
            onDismiss = { showExercisePicker = false },
            query = state.pickerQuery,
            onQueryChange = viewModel::setPickerQuery,
            selectedGroup = state.pickerMuscleGroup,
            onGroupChange = viewModel::setPickerMuscleGroup,
        )
    }

    state.saveError?.let { msg ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissError() },
            confirmButton = {
                TextButton(onClick = { viewModel.dismissError() }) { Text("OK") }
            },
            title = { Text("Couldn't save") },
            text = { Text(msg) },
        )
    }
}

@Composable
private fun WhenCard(
    date: LocalDate,
    startTime: LocalTime,
    endTime: LocalTime,
    onDate: () -> Unit,
    onStart: () -> Unit,
    onEnd: () -> Unit,
) {
    val dateFmt = remember { DateTimeFormatter.ofPattern("EEEE, MMM d, yyyy") }
    val timeFmt = remember { DateTimeFormatter.ofPattern("h:mm a") }
    val mins = run {
        val s = startTime.toSecondOfDay()
        val e = endTime.toSecondOfDay()
        val span = if (e >= s) e - s else (24 * 3600) - s + e
        span / 60
    }
    Tile {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ClickableRow("Date", date.format(dateFmt), onClick = onDate)
            HorizontalDivider()
            ClickableRow("Start", startTime.format(timeFmt), onClick = onStart)
            HorizontalDivider()
            ClickableRow("End", endTime.format(timeFmt), onClick = onEnd)
            Text(
                text = "Duration: ${mins}min",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            )
        }
    }
}

@Composable
private fun ClickableRow(label: String, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun PastExerciseCard(
    entry: PastExerciseEntry,
    weightUnit: String,
    onAddSet: () -> Unit,
    onRemoveSet: (String) -> Unit,
    onUpdateSet: (String, (PastSetEntry) -> PastSetEntry) -> Unit,
    onRemoveExercise: () -> Unit,
) {
    Tile {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(entry.exercise.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        entry.exercise.muscleGroup.displayName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    )
                }
                IconButton(onClick = onRemoveExercise) {
                    Icon(Icons.Default.Delete, contentDescription = "Remove exercise")
                }
            }
            entry.sets.forEachIndexed { index, set ->
                val workingNumber = entry.sets.subList(0, index + 1).count { !it.isWarmup }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (set.isWarmup) "W" else "$workingNumber",
                        modifier = Modifier.width(20.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (set.isWarmup) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
                    )
                    val mode = entry.exercise.trackingMode
                    if (mode.usesWeight) {
                        TextField(
                            value = set.weight,
                            onValueChange = { v -> onUpdateSet(set.id) { it.copy(weight = v) } },
                            placeholder = { Text(if (entry.exercise.usesBodyweightPlaceholder) "BW" else weightUnit) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            shape = MaterialTheme.shapes.small,
                            colors = fitTextFieldColors(),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (mode.usesReps) {
                        TextField(
                            value = set.reps,
                            onValueChange = { v -> onUpdateSet(set.id) { it.copy(reps = v) } },
                            placeholder = { Text("Reps") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = MaterialTheme.shapes.small,
                            colors = fitTextFieldColors(),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (mode.usesDuration) {
                        TextField(
                            value = set.duration,
                            onValueChange = { v -> onUpdateSet(set.id) { it.copy(duration = com.fittrack.app.data.DurationFormat.sanitize(v)) } },
                            placeholder = { Text("m:ss") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            shape = MaterialTheme.shapes.small,
                            colors = fitTextFieldColors(),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (mode.usesDistance) {
                        TextField(
                            value = set.distance,
                            onValueChange = { v -> onUpdateSet(set.id) { it.copy(distance = v.filter { c -> c.isDigit() || c == '.' }) } },
                            placeholder = { Text(com.fittrack.app.data.DistanceUnits.label(mode, weightUnit)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            shape = MaterialTheme.shapes.small,
                            colors = fitTextFieldColors(),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    TextButton(onClick = { onUpdateSet(set.id) { it.copy(isWarmup = !it.isWarmup) } }) {
                        Text(
                            "W",
                            color = if (set.isWarmup) MaterialTheme.colorScheme.tertiary
                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                        )
                    }
                    IconButton(onClick = { onRemoveSet(set.id) }) {
                        Icon(Icons.Default.Close, contentDescription = "Remove set")
                    }
                }
            }
            TextButton(onClick = onAddSet) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add set")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PastDatePickerSheet(
    initial: LocalDate,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate) -> Unit,
) {
    val zone = java.time.ZoneId.systemDefault()
    val initialMs = initial.atStartOfDay(zone).toInstant().toEpochMilli()
    val pickerState = rememberDatePickerState(
        initialSelectedDateMillis = initialMs,
        // Cap to today — no logging future workouts.
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                val today = LocalDate.now().atStartOfDay(zone).toInstant().toEpochMilli()
                return utcTimeMillis <= today
            }
        }
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                pickerState.selectedDateMillis?.let { ms ->
                    val date = java.time.Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
                    onConfirm(date)
                } ?: onDismiss()
            }) { Text("OK") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    ) {
        DatePicker(state = pickerState)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PastTimePickerSheet(
    initial: LocalTime,
    onDismiss: () -> Unit,
    onConfirm: (LocalTime) -> Unit,
) {
    val state = rememberTimePickerState(
        initialHour = initial.hour,
        initialMinute = initial.minute,
        is24Hour = false,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                onConfirm(LocalTime.of(state.hour, state.minute))
            }) { Text("OK") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        title = { Text("Pick a time") },
        text = { TimePicker(state = state) },
    )
}
