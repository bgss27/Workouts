package com.fittrack.app.ui.routines

import com.fittrack.app.ui.components.Tile
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.EventNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Timer
import com.fittrack.app.data.WorkoutPrefs
import com.fittrack.app.ui.components.RestPickerDialog
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fittrack.app.ui.theme.tabular
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fittrack.app.di.AppModule
import androidx.compose.foundation.background
import com.fittrack.app.ui.components.CardGap
import com.fittrack.app.ui.components.DetailHeader
import com.fittrack.app.ui.components.PrimaryButton
import com.fittrack.app.ui.components.ScreenGutter
import com.fittrack.app.ui.components.TagChip
import com.fittrack.app.ui.components.TonalButton
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoutineDetailScreen(
    appModule: AppModule,
    routineId: Long,
    onStartRoutine: () -> Unit,
    onEdit: () -> Unit,
    onBack: () -> Unit
) {
    val viewModel: RoutinesViewModel = viewModel(
        factory = RoutinesViewModel.Factory(
            appModule.routineSuggestionEngine,
            appModule.exerciseRepository,
            appModule.userPlanRepository,
            appModule.routineRepository,
        )
    )

    LaunchedEffect(routineId) {
        viewModel.loadRoutineDetail(routineId)
    }
    val context = LocalContext.current
    LaunchedEffect(Unit) { WorkoutPrefs.load(context) }
    val defaultRest by WorkoutPrefs.defaultRestSeconds.collectAsState()
    // Routine exercise whose rest length is being edited.
    var restPickerFor by remember { mutableStateOf<com.fittrack.app.data.entity.RoutineExercise?>(null) }

    val routineDetail by viewModel.routineDetail.collectAsState()
    val exerciseMap by viewModel.exerciseMap.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var menuOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.addedToast.collectLatest { message ->
            snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short)
        }
    }
    // "Saved to My routines" handed over by the routine editor.
    val notice by RoutineNotice.pending.collectAsState()
    LaunchedEffect(notice) {
        val message = notice ?: return@LaunchedEffect
        RoutineNotice.consume()
        scope.launch { snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short) }
    }

    Scaffold(
        topBar = {
            DetailHeader(
                title = routineDetail?.routine?.name ?: "Routine",
                onBack = onBack,
                actions = {
                    val routine = routineDetail?.routine
                    if (routine != null) {
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(
                                    Icons.Default.MoreVert,
                                    contentDescription = "Routine options",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                // Built-in routines are read-only: they can only be copied.
                                if (!routine.isPreBuilt) {
                                    DropdownMenuItem(
                                        text = { Text("Edit") },
                                        leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                        onClick = { menuOpen = false; onEdit() },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Duplicate") },
                                    leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                                    onClick = { menuOpen = false; viewModel.duplicate(routine.id) },
                                )
                                if (!routine.isPreBuilt) {
                                    DropdownMenuItem(
                                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error,
                                            )
                                        },
                                        onClick = { menuOpen = false; confirmDelete = true },
                                    )
                                }
                            }
                        }
                    }
                },
            )
        },
        // Docked bar: the one primary action, never over the list.
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .navigationBarsPadding()
                    .padding(horizontal = ScreenGutter, vertical = 12.dp),
            ) {
                PrimaryButton(
                    text = "Start Routine",
                    icon = Icons.Default.PlayArrow,
                    onClick = onStartRoutine,
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        routineDetail?.let { detail ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(horizontal = ScreenGutter, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(CardGap)
            ) {
                // Info card
                item {
                    Tile(containerColor = MaterialTheme.colorScheme.primaryContainer) {
                        Column {
                            Text(
                                text = detail.routine.name,
                                style = MaterialTheme.typography.headlineMedium
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = detail.routine.description,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (detail.routine.isPreBuilt) {
                                    TagChip(detail.routine.difficulty.replaceFirstChar { it.uppercase() })
                                }
                                TagChip("${detail.exercises.size} exercises")
                                if (detail.routine.daysPerWeek > 0) {
                                    TagChip("${detail.routine.daysPerWeek}x/week")
                                }
                            }
                            detail.routine.programName?.let { program ->
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Part of: $program",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                                )
                            }
                        }
                    }
                }

                // Add to My Plan button
                item {
                    val programName = detail.routine.programName
                    TonalButton(
                        text = if (programName != null) "Add $programName to My Plan" else "Add to My Plan",
                        icon = Icons.Default.EventNote,
                        onClick = {
                            if (programName != null) {
                                viewModel.addProgramToPlan(programName)
                            } else {
                                viewModel.addStandaloneRoutineToPlan(detail.routine.id, detail.routine.name)
                            }
                        },
                    )
                }

                // Exercise list
                item {
                    Text(
                        text = "Exercises",
                        style = MaterialTheme.typography.titleMedium
                    )
                }

                items(detail.exercises.sortedBy { it.orderIndex }) { routineExercise ->
                    val exercise = exerciseMap[routineExercise.exerciseId]
                    Tile {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = exercise?.name ?: "Exercise #${routineExercise.exerciseId}",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = exercise?.muscleGroup?.displayName ?: "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                                Text(
                                    text = "${routineExercise.suggestedSets} sets",
                                    style = MaterialTheme.typography.titleSmall.tabular(),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = when {
                                        exercise == null || exercise.trackingMode.usesReps -> "${routineExercise.suggestedReps} reps"
                                        exercise.trackingMode.usesDuration && !exercise.trackingMode.usesDistance -> "${routineExercise.suggestedReps} sec"
                                        else -> routineExercise.suggestedReps
                                    },
                                    style = MaterialTheme.typography.bodySmall.tabular()
                                )
                                AssistChip(
                                    onClick = { restPickerFor = routineExercise },
                                    leadingIcon = {
                                        Icon(Icons.Default.Timer, contentDescription = null, modifier = Modifier.size(14.dp))
                                    },
                                    label = {
                                        Text(
                                            "Rest " + WorkoutPrefs.formatRest(routineExercise.restSeconds ?: defaultRest) +
                                                if (routineExercise.restSeconds == null) "" else " ·",
                                            style = MaterialTheme.typography.labelSmall.tabular(),
                                        )
                                    },
                                    // A minimum, so the chip grows with the text size setting.
                                    modifier = Modifier.heightIn(min = 28.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete routine?") },
            text = { Text("It is also removed from My Plan. Your workout history is not affected.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    viewModel.deleteRoutine(routineId, onDeleted = onBack)
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            },
        )
    }

    restPickerFor?.let { re ->
        RestPickerDialog(
            current = re.restSeconds,
            defaultSeconds = defaultRest,
            onSelect = { viewModel.updateRestSeconds(re.id, it) },
            onDismiss = { restPickerFor = null },
        )
    }
}
