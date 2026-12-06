package com.fittrack.app.ui.workout

import com.fittrack.app.ui.components.Tile
import com.fittrack.app.ui.components.CardGap
import com.fittrack.app.ui.components.ScreenGutter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fittrack.app.ui.theme.tabular
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fittrack.app.data.WeightUnits
import com.fittrack.app.data.SetFormat
import com.fittrack.app.data.entity.TrackingMode
import com.fittrack.app.ui.components.DetailHeader
import com.fittrack.app.ui.components.SaveAsRoutineDialog
import androidx.compose.material.icons.filled.Share
import com.fittrack.app.data.relation.WorkoutWithExercises
import com.fittrack.app.share.ShareSummary
import com.fittrack.app.share.WorkoutShareCard
import com.fittrack.app.data.entity.WorkoutExercise
import com.fittrack.app.data.entity.WorkoutSet
import com.fittrack.app.di.AppModule
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Replay
import com.fittrack.app.data.WorkoutDraftStore
import com.fittrack.app.ui.routines.RoutineNotice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutDetailScreen(
    appModule: AppModule,
    workoutId: Long,
    onRepeat: (List<Long>) -> Unit,
    onBack: () -> Unit
) {
    val viewModel: WorkoutDetailViewModel = viewModel(
        factory = WorkoutDetailViewModel.Factory(appModule.workoutRepository, appModule.exerciseRepository, workoutId)
    )

    val workout by viewModel.workout.collectAsState()
    val exerciseDetails by viewModel.exerciseDetails.collectAsState()
    val dateFormat = SimpleDateFormat("EEEE, MMM d, yyyy 'at' HH:mm", Locale.getDefault())
    val context = LocalContext.current
    val unit = remember { WeightUnits.preferred(context) }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var menuOpen by remember { mutableStateOf(false) }
    // Name being typed in the "Save as routine" dialog; null = dialog closed.
    var routineName by remember { mutableStateOf<String?>(null) }
    // "Repeat workout" is not offered while another workout is open.
    var workoutInProgress by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        workoutInProgress = withContext(Dispatchers.IO) {
            val draft = WorkoutDraftStore(context.applicationContext).load()
            val active = appModule.workoutRepository.getActiveWorkout()
            draft != null && active != null && active.id == draft.workoutId
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            DetailHeader(
                title = "Workout Detail",
                onBack = onBack,
                actions = {
                    val w = workout
                    if (w?.workout?.endTime != null) {
                        IconButton(onClick = {
                            WorkoutShareCard.share(context, buildShareSummary(w, exerciseDetails, unit))
                        }) {
                            Icon(
                                Icons.Default.Share,
                                contentDescription = "Share workout",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(
                                    Icons.Default.MoreVert,
                                    contentDescription = "Workout options",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text("Save as routine") },
                                    leadingIcon = { Icon(Icons.Default.BookmarkAdd, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        scope.launch {
                                            routineName = appModule.routineFromWorkout.defaultName(workoutId)
                                        }
                                    },
                                )
                                if (!workoutInProgress) {
                                    DropdownMenuItem(
                                        text = { Text("Repeat workout") },
                                        leadingIcon = { Icon(Icons.Default.Replay, contentDescription = null) },
                                        onClick = {
                                            menuOpen = false
                                            scope.launch {
                                                val ids = appModule.routineFromWorkout.exerciseIds(workoutId)
                                                if (ids.isNotEmpty()) onRepeat(ids)
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                },
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = ScreenGutter, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(CardGap)
        ) {
            workout?.let { w ->
                item {
                    Tile {
                        Column {
                            Text(
                                text = dateFormat.format(Date(w.workout.startTime)),
                                style = MaterialTheme.typography.titleMedium
                            )
                            w.workout.endTime?.let { endTime ->
                                val duration = (endTime - w.workout.startTime) / 60000
                                Text(
                                    text = "Duration: ${duration} minutes",
                                    style = MaterialTheme.typography.bodyMedium.tabular(),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            w.workout.notes?.let { notes ->
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = notes,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }

            items(exerciseDetails) { detail ->
                Tile {
                    Column {
                        Text(
                            text = detail.exerciseName,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = detail.muscleGroup,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        val mode = detail.trackingMode
                        // Header. Numbers sit in right-aligned columns with
                        // tabular digits so they line up down the table.
                        val headerStyle = MaterialTheme.typography.labelSmall
                        val headerColor = MaterialTheme.colorScheme.onSurfaceVariant
                        val cellStyle = MaterialTheme.typography.bodySmall.tabular()
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text("Set", style = headerStyle, color = headerColor, modifier = Modifier.weight(1f))
                            if (mode == TrackingMode.WEIGHT_REPS) {
                                Text("Weight ($unit)", style = headerStyle, color = headerColor, textAlign = TextAlign.End, modifier = Modifier.weight(1.4f))
                                Text("Reps", style = headerStyle, color = headerColor, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                            } else {
                                Text(mode.displayName, style = headerStyle, color = headerColor, textAlign = TextAlign.End, modifier = Modifier.weight(2.4f))
                            }
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                        detail.sets.forEachIndexed { index, set ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp),
                            ) {
                                Text(
                                    text = set.setType.badge ?: "${set.setNumber}",
                                    style = cellStyle,
                                    modifier = Modifier.weight(1f),
                                    color = if (set.isWarmup) MaterialTheme.colorScheme.tertiary
                                    else MaterialTheme.colorScheme.onSurface
                                )
                                if (mode == TrackingMode.WEIGHT_REPS) {
                                    Text(
                                        // Bodyweight sets are stored at 0 kg.
                                        text = if (set.weightKg <= 0.0) "BW" else WeightUnits.format(set.weightKg, unit),
                                        style = cellStyle,
                                        textAlign = TextAlign.End,
                                        modifier = Modifier.weight(1.4f)
                                    )
                                    Text(
                                        text = "${set.reps}",
                                        style = cellStyle,
                                        textAlign = TextAlign.End,
                                        modifier = Modifier.weight(1f)
                                    )
                                } else {
                                    Text(
                                        text = SetFormat.describe(mode, set.weightKg, set.reps, set.durationSeconds, set.distanceMeters, unit),
                                        style = cellStyle,
                                        textAlign = TextAlign.End,
                                        modifier = Modifier.weight(2.4f)
                                    )
                                }
                            }
                        }

                        // Volume summary — convert the kg-based total once.
                        val workingSets = if (mode == TrackingMode.WEIGHT_REPS) detail.sets.filter { !it.isWarmup } else emptyList()
                        if (workingSets.isNotEmpty()) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            val totalVolumeKg = workingSets.sumOf { it.weightKg * it.reps }
                            Text(
                                text = "Total volume: ${WeightUnits.format(totalVolumeKg, unit)}",
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = MaterialTheme.colorScheme.primary,
                                textAlign = TextAlign.End,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }

    routineName?.let { defaultName ->
        SaveAsRoutineDialog(
            defaultName = defaultName,
            onSave = { name ->
                routineName = null
                scope.launch {
                    val saved = appModule.routineFromWorkout.save(workoutId, name, unit)
                    snackbarHostState.showSnackbar(
                        if (saved != null) RoutineNotice.SAVED else "This workout has no exercises to save.",
                        duration = SnackbarDuration.Short,
                    )
                }
            },
            onDismiss = { routineName = null },
        )
    }
}

/** Share-card data for a past workout (no PR or streak context here). */
private fun buildShareSummary(
    w: WorkoutWithExercises,
    details: List<ExerciseDetail>,
    unit: String,
): ShareSummary {
    val end = w.workout.endTime ?: w.workout.startTime
    val working = details.flatMap { d -> d.sets.filter { !it.isWarmup } }
    val volumeKg = working.sumOf { it.weightKg * it.reps }
    val volume = WeightUnits.fromKg(volumeKg, unit)
    val volumeText = when {
        volume >= 10_000 -> "%.0fk".format(volume / 1000)
        volume >= 1_000 -> "%.1fk".format(volume / 1000)
        else -> "%.0f".format(volume)
    } + " " + unit
    return ShareSummary(
        headline = "Workout complete",
        dateText = SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date(w.workout.startTime)),
        durationMinutes = ((end - w.workout.startTime) / 60_000L).coerceAtLeast(1),
        exerciseCount = details.size,
        setCount = working.size,
        volumeText = volumeText,
        exerciseLines = details.map { d ->
            val n = d.sets.count { !it.isWarmup }
            "${d.exerciseName} · $n ${if (n == 1) "set" else "sets"}"
        },
        prLines = emptyList(),
        streakWeeks = 0,
    )
}
