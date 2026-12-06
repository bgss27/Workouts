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
import kotlinx.coroutines.flow.collectLatest

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoutineDetailScreen(
    appModule: AppModule,
    routineId: Long,
    onStartRoutine: () -> Unit,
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

    LaunchedEffect(Unit) {
        viewModel.addedToast.collectLatest { message ->
            snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short)
        }
    }

    Scaffold(
        topBar = {
            DetailHeader(title = routineDetail?.routine?.name ?: "Routine", onBack = onBack)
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
                                TagChip(detail.routine.difficulty.replaceFirstChar { it.uppercase() })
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

    restPickerFor?.let { re ->
        RestPickerDialog(
            current = re.restSeconds,
            defaultSeconds = defaultRest,
            onSelect = { viewModel.updateRestSeconds(re.id, it) },
            onDismiss = { restPickerFor = null },
        )
    }
}
