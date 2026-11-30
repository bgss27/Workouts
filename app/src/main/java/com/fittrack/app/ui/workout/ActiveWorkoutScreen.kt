package com.fittrack.app.ui.workout

import android.media.AudioManager
import android.media.ToneGenerator
import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.fittrack.app.data.WorkoutPrefs
import com.fittrack.app.notifications.RestTimerNotifier
import com.fittrack.app.ui.components.RestPickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.withResumed
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.fittrack.app.data.WeightUnits
import com.fittrack.app.data.repository.ExerciseImageRepository
import com.fittrack.app.domain.analysis.WarmupCatalog
import com.fittrack.app.domain.analysis.WarmupSection
import com.fittrack.app.di.AppModule
import com.fittrack.app.billing.FreeLimits
import com.fittrack.app.billing.ProManager
import com.fittrack.app.ui.components.CustomExerciseSheet
import com.fittrack.app.share.WorkoutShareCard
import com.fittrack.app.data.WorkoutDraftStore
import com.fittrack.app.ui.components.DetailHeader
import com.fittrack.app.ui.components.EmptyState
import com.fittrack.app.ui.components.ExerciseCard
import com.fittrack.app.ui.components.MuscleGroupChipRow
import com.fittrack.app.ui.components.PlateCalculatorSheet
import com.fittrack.app.ui.components.PrimaryButton
import com.fittrack.app.watch.WatchCommands
import com.fittrack.app.watch.WatchStateBuilder
import com.fittrack.app.watch.WearLink
import com.fittrack.app.watch.protocol.WatchCommand
import com.fittrack.app.watch.protocol.WatchState
import com.fittrack.app.ui.components.RestBar
import com.fittrack.app.ui.components.RestTimerSheet
import com.fittrack.app.ui.components.ScreenGutter
import com.fittrack.app.ui.components.Tile
import com.fittrack.app.ui.components.TonalButton
import com.fittrack.app.ui.components.fitTextFieldColors
import kotlinx.coroutines.delay

/** Default rest length auto-started when a working set is logged. */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActiveWorkoutScreen(
    appModule: AppModule,
    proManager: ProManager,
    onUpgrade: () -> Unit,
    routineId: Long?,
    initialExerciseIds: List<Long> = emptyList(),
    onWorkoutComplete: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    // Snapshot the user's preferred weight unit at workout start so flipping
    // the Settings toggle mid-session doesn't reinterpret already-entered
    // numbers.
    val initialWeightUnit = remember { WeightUnits.preferred(context) }
    val viewModel: ActiveWorkoutViewModel = viewModel(
        factory = ActiveWorkoutViewModel.Factory(
            appModule.workoutRepository,
            appModule.exerciseRepository,
            appModule.routineSuggestionEngine,
            appModule.healthConnectService,
            appModule.progressAnalyzer,
            routineId,
            initialExerciseIds,
            initialWeightUnit,
            WorkoutDraftStore(LocalContext.current.applicationContext),
        )
    )

    val uiState by viewModel.uiState.collectAsState()
    val availableExercises by viewModel.availableExercises.collectAsState()
    val selectedMuscleGroup by viewModel.selectedMuscleGroup.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val guidance = viewModel.timeGuidance

    var showExercisePicker by remember { mutableStateOf(false) }
    var showCreateExercise by remember { mutableStateOf(false) }
    val customExerciseCount by viewModel.customExerciseCount.collectAsState()
    val isProUser by proManager.isPro.collectAsState()
    var showDiscardDialog by remember { mutableStateOf(false) }
    var showFinishDialog by remember { mutableStateOf(false) }
    // Index of an exercise with ticked sets awaiting a "Remove?" confirmation.
    var confirmRemoveIndex by remember { mutableStateOf<Int?>(null) }

    // Undo bar for removed exercises and sets: shown for five seconds.
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var undoJob by remember { mutableStateOf<Job?>(null) }
    fun offerUndo(message: String) {
        undoJob?.cancel()
        undoJob = scope.launch {
            val timeout = launch {
                delay(5_000)
                snackbarHostState.currentSnackbarData?.dismiss()
            }
            val result = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = "Undo",
                duration = SnackbarDuration.Indefinite,
            )
            timeout.cancel()
            if (result == SnackbarResult.ActionPerformed) viewModel.undoLastRemoval()
        }
    }
    var showTipsExpanded by remember { mutableStateOf(false) }
    // Per-workout dismissal of the warmup banner. Resets when the user starts
    // a new workout — rememberSaveable so screen rotation / process death
    // don't bring it back uninvited.
    var warmupDismissed by rememberSaveable { mutableStateOf(false) }
    // When non-null, the swap-exercise dialog is open for the exercise at
    // this index. Resets on workout end (state lives in the screen, not the VM).
    var swapForIndex by remember { mutableStateOf<Int?>(null) }

    // Rest timer + plate calc state. Timer state lives here (not in the sheet)
    // so it keeps counting and the top-bar chip stays visible after dismiss.
    var restTimerEndsAtMillis by rememberSaveable { mutableStateOf<Long?>(null) }
    var restExerciseName by rememberSaveable { mutableStateOf<String?>(null) }
    var showRestTimerSheet by remember { mutableStateOf(false) }
    // Per-exercise rest picker: index of the exercise being edited.
    var restPickerFor by remember { mutableStateOf<Int?>(null) }

    // Rest preferences and the background alert that mirrors the timer.
    LaunchedEffect(Unit) { WorkoutPrefs.load(context) }
    val defaultRest by WorkoutPrefs.defaultRestSeconds.collectAsState()
    val restAlerts by WorkoutPrefs.restAlertsEnabled.collectAsState()
    val progressionTargets by WorkoutPrefs.progressionTargets.collectAsState()
    val keepScreenAwake by WorkoutPrefs.keepScreenAwake.collectAsState()

    // Hold the screen on for the length of the workout so each set doesn't
    // start with an unlock. Always released when the screen is left.
    val view = LocalView.current
    DisposableEffect(view, keepScreenAwake) {
        view.keepScreenOn = keepScreenAwake
        onDispose { view.keepScreenOn = false }
    }
    var notifPermissionTick by remember { mutableIntStateOf(0) }
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { notifPermissionTick++ }
    fun ensureNotificationPermission() {
        if (restAlerts && android.os.Build.VERSION.SDK_INT >= 33 && !RestTimerNotifier.hasPermission(context)) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LaunchedEffect(restTimerEndsAtMillis, restAlerts, notifPermissionTick) {
        val end = restTimerEndsAtMillis
        if (end == null || !restAlerts || end <= System.currentTimeMillis()) {
            RestTimerNotifier.cancel(context)
        } else {
            RestTimerNotifier.schedule(context, end, restExerciseName)
        }
    }
    DisposableEffect(Unit) {
        onDispose { RestTimerNotifier.cancel(context) }
    }
    var showPlateCalcSheet by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current

    // Accordion: one exercise expanded at a time, driven by the user's taps.
    // It never auto-advances on set completion — every exercise starts with
    // one set row, so advancing on "all sets complete" collapsed the card the
    // moment the first set was typed and the user couldn't add set two.
    var expandedIndex by rememberSaveable { mutableStateOf<Int?>(0) }
    LaunchedEffect(uiState.exercises.size) {
        // Default 0 means the first exercise opens as soon as one exists —
        // including after a draft restore, where the list starts empty and
        // fills a moment later. Only a removal needs correcting.
        val cur = expandedIndex ?: return@LaunchedEffect
        if (uiState.exercises.isNotEmpty() && cur !in uiState.exercises.indices) {
            expandedIndex = uiState.exercises.lastIndex
        }
    }

    // Wear OS companion: mirror the current exercise, next set and rest to the
    // watch and act on what it sends back. All of it is a no-op without a
    // paired watch running the companion app.
    LaunchedEffect(uiState.exercises, uiState.weightUnit, expandedIndex, restTimerEndsAtMillis) {
        WearLink.publish(context, WatchStateBuilder.build(uiState, expandedIndex, restTimerEndsAtMillis))
    }
    DisposableEffect(Unit) {
        onDispose { WearLink.publish(context, WatchState.INACTIVE) }
    }
    val watchUiState by rememberUpdatedState(uiState)
    val watchExpandedIndex by rememberUpdatedState(expandedIndex)
    val watchDefaultRest by rememberUpdatedState(defaultRest)
    LaunchedEffect(Unit) {
        WatchCommands.flow.collect { command ->
            val index = WatchStateBuilder.currentIndex(watchUiState, watchExpandedIndex)
            when (command) {
                WatchCommand.CompleteSet -> if (index != null) {
                    val exercise = watchUiState.exercises[index]
                    // Same effect as tapping the check: tick, then start the rest.
                    if (viewModel.completeNextSetFromWatch(index) == CheckResult.COMPLETED) {
                        restExerciseName = exercise.exercise.name
                        restTimerEndsAtMillis =
                            System.currentTimeMillis() + (exercise.restSeconds ?: watchDefaultRest) * 1000L
                    }
                }
                WatchCommand.SkipRest -> restTimerEndsAtMillis = null
                is WatchCommand.AdjustRest -> restTimerEndsAtMillis?.let { endsAt ->
                    val remaining = endsAt - System.currentTimeMillis()
                    restTimerEndsAtMillis =
                        if (command.deltaSeconds < 0 && remaining <= -command.deltaSeconds * 1000L) null
                        else endsAt + command.deltaSeconds * 1000L
                }
                WatchCommand.NextExercise -> if (index != null) {
                    expandedIndex = (index + 1).coerceAtMost(watchUiState.exercises.lastIndex)
                }
                WatchCommand.PreviousExercise -> if (index != null) {
                    expandedIndex = (index - 1).coerceAtLeast(0)
                }
            }
        }
    }

    // Buzz + beep once when the timer hits 0. ToneGenerator on STREAM_MUSIC
    // routes through whatever output is currently active — so the beep plays
    // through connected Bluetooth/wired earbuds instead of the phone speaker
    // when they're in use. Brief tone (200ms) so it cues without disrupting
    // any music the user is listening to.
    LaunchedEffect(restTimerEndsAtMillis) {
        val end = restTimerEndsAtMillis ?: return@LaunchedEffect
        val delayMs = end - System.currentTimeMillis()
        if (delayMs > 0) delay(delayMs)
        // The alarm backstop only matters if the process died mid-rest; we
        // are alive, so disarm it and alert from here at the exact second.
        RestTimerNotifier.cancelAlarm(context)
        val inForeground = lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
        if (!inForeground && restAlerts && RestTimerNotifier.hasPermission(context)) {
            RestTimerNotifier.showRestOver(context, restExerciseName)
            // Leave the alert up until the user is back in the app; clearing
            // the timer removes it.
            lifecycleOwner.lifecycle.withResumed { }
            restTimerEndsAtMillis = null
            return@LaunchedEffect
        }
        RestTimerNotifier.cancel(context)
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        runCatching {
            val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 90)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 250)
            // Release after the tone finishes so we don't leak the audio
            // resource. The tone itself plays asynchronously.
            delay(300)
            tone.release()
        }
        // Rest is over: let the bar show 0:00 briefly, then put it away.
        delay(3_000)
        restTimerEndsAtMillis = null
    }

    // Finish flow: every saved workout gets the wrap-up dialog (stats, PRs,
    // share). A dropped empty session has no summary and just navigates back.
    val finishState by viewModel.finishState.collectAsState()
    val done = finishState as? FinishState.Done
    val shareContext = LocalContext.current
    LaunchedEffect(done) {
        if (done != null && done.summary == null) {
            onWorkoutComplete()
        }
    }
    if (done?.summary != null) {
        PostWorkoutCelebration(
            prs = done.prs,
            summary = done.summary,
            displayUnit = uiState.weightUnit,
            onShare = { WorkoutShareCard.share(shareContext, done.summary) },
            onDismiss = onWorkoutComplete,
        )
    }

    // Intercept system back so the user can't accidentally orphan a workout
    // by gesture/hardware back. Same dialog as tapping the top-bar back arrow.
    BackHandler { showDiscardDialog = true }

    // Derived counters for the status strip. Computed from existing state —
    // no new tracking is introduced here.
    val totalSets = uiState.exercises.sumOf { ex -> ex.sets.count { !it.isWarmup } }
    val completedSets = uiState.exercises.sumOf { ex -> ex.sets.count { !it.isWarmup && it.isCompleted } }
    val totalVolume = uiState.exercises.sumOf { ex ->
        if (ex.trackingMode != com.fittrack.app.data.entity.TrackingMode.WEIGHT_REPS) 0.0
        else ex.sets.filter { !it.isWarmup && it.isCompleted }.sumOf { s ->
            (s.weight.toDoubleOrNull() ?: 0.0) * (s.reps.toIntOrNull() ?: 0)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                DetailHeader(
                    title = "Workout",
                    onBack = { showDiscardDialog = true },
                    actions = {
                        // The countdown itself lives in the rest bar by the
                        // thumb; this is just the way into the presets.
                        IconButton(onClick = { showRestTimerSheet = true }) {
                            Icon(
                                Icons.Default.Timer,
                                contentDescription = "Rest timer",
                                tint = if (restTimerEndsAtMillis != null) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { showPlateCalcSheet = true }) {
                            Icon(
                                Icons.Default.Calculate,
                                contentDescription = "Plate calculator",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                )
                // Slim status strip: live dot + state label, then derived counters.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ScreenGutter, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                    Text(
                        text = formatElapsed(uiState.elapsedSeconds),
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                    )
                    Text(
                        text = "elapsed",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = buildString {
                            val doneExercises = uiState.exercises.count { it.isFinished }
                            if (uiState.exercises.isNotEmpty()) {
                                append("$doneExercises/${uiState.exercises.size} done  ·  ")
                            }
                            append("$completedSets/$totalSets sets")
                            if (totalVolume > 0.0) {
                                append("  ·  ")
                                append("${totalVolume.toInt()} ${uiState.weightUnit}")
                            }
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .navigationBarsPadding()
                    .padding(horizontal = ScreenGutter, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // While resting, the countdown and its controls sit right
                // above the action buttons, in thumb reach.
                restTimerEndsAtMillis?.let { endsAt ->
                    RestBar(
                        endsAtMillis = endsAt,
                        exerciseName = restExerciseName,
                        onAdjust = { deltaSeconds ->
                            val remaining = endsAt - System.currentTimeMillis()
                            // Trimming past zero just ends the rest, quietly.
                            restTimerEndsAtMillis =
                                if (deltaSeconds < 0 && remaining <= -deltaSeconds * 1000L) null
                                else endsAt + deltaSeconds * 1000L
                        },
                        onSkip = { restTimerEndsAtMillis = null },
                        onOpen = { showRestTimerSheet = true },
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TonalButton(
                        text = "Add exercise",
                        icon = Icons.Default.Add,
                        onClick = { showExercisePicker = true },
                        modifier = Modifier.weight(1f),
                    )
                    PrimaryButton(
                        text = "Finish",
                        enabled = finishState == FinishState.NotFinished,
                        onClick = { showFinishDialog = true },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    ) { padding ->
        if (uiState.exercises.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                EmptyState(
                    icon = Icons.Default.FitnessCenter,
                    title = "No exercises yet",
                    subtitle = "Use Add Exercise below to get started",
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(horizontal = ScreenGutter, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Time-of-day guidance banner (with warmup recommendations).
                // Hidden entirely once the user dismisses it for this workout.
                if (!warmupDismissed) item {
                    val bannerColor = when (guidance.timeOfDay) {
                        com.fittrack.app.domain.analysis.TimeOfDay.MORNING -> MaterialTheme.colorScheme.tertiaryContainer
                        com.fittrack.app.domain.analysis.TimeOfDay.AFTERNOON -> MaterialTheme.colorScheme.secondaryContainer
                        com.fittrack.app.domain.analysis.TimeOfDay.EVENING -> MaterialTheme.colorScheme.primaryContainer
                    }
                    val bannerIcon = when (guidance.timeOfDay) {
                        com.fittrack.app.domain.analysis.TimeOfDay.MORNING -> Icons.Default.WbSunny
                        com.fittrack.app.domain.analysis.TimeOfDay.AFTERNOON -> Icons.Default.WbCloudy
                        com.fittrack.app.domain.analysis.TimeOfDay.EVENING -> Icons.Default.NightsStay
                    }
                    Tile(
                        containerColor = bannerColor,
                        onClick = { showTipsExpanded = !showTipsExpanded },
                        contentPadding = PaddingValues(12.dp),
                    ) {
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(bannerIcon, contentDescription = null, modifier = Modifier.size(20.dp))
                                Text(guidance.tip, style = MaterialTheme.typography.labelMedium)
                                Spacer(modifier = Modifier.weight(1f))
                                Icon(
                                    if (showTipsExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                IconButton(
                                    onClick = { warmupDismissed = true },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Skip warmup",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            if (showTipsExpanded) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = guidance.warmupAdvice.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                                )

                                // Concrete warmup exercises for this workout's muscles
                                val warmupSections = remember(uiState.exercises) {
                                    val groups = uiState.exercises
                                        .map { it.exercise.muscleGroup }
                                        .distinct()
                                    WarmupCatalog.forMuscleGroups(groups)
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                warmupSections.forEach { section ->
                                    WarmupSectionView(section)
                                }

                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Other tips",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                )
                                guidance.detailedTips.forEach { tip ->
                                    Row(modifier = Modifier.padding(vertical = 2.dp)) {
                                        Text("  •  ", style = MaterialTheme.typography.bodySmall)
                                        Text(tip, style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                                    }
                                }
                                if (guidance.intensityModifier < 1.0) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Suggested intensity: ${(guidance.intensityModifier * 100).toInt()}% of your usual weight",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }

                                Spacer(modifier = Modifier.height(8.dp))
                                TextButton(
                                    onClick = { warmupDismissed = true },
                                    modifier = Modifier.align(Alignment.End)
                                ) {
                                    Text("Skip warmup")
                                }
                            }
                        }
                    }
                }

                itemsIndexed(uiState.exercises) { index, exerciseState ->
                    ExerciseCard(
                        exerciseName = exerciseState.exercise.name,
                        muscleGroup = exerciseState.exercise.muscleGroup.displayName,
                        sets = exerciseState.sets,
                        weightUnit = uiState.weightUnit,
                        inSuperset = exerciseState.supersetGroup != null,
                        canToggleSuperset = index > 0,
                        onSupersetToggle = { viewModel.toggleSuperset(index) },
                        onSwap = { swapForIndex = index },
                        onAddSet = { viewModel.addSet(index) },
                        onUpdateSet = { setIndex, setData -> viewModel.updateSet(index, setIndex, setData) },
                        onDeleteSet = { setIndex ->
                            if (viewModel.deleteSet(index, setIndex)) offerUndo("Set removed")
                        },
                        onRemoveExercise = {
                            // Ticked sets are real work: ask first. Either
                            // way the removal can be undone.
                            if (exerciseState.sets.any { it.isCompleted }) {
                                confirmRemoveIndex = index
                            } else {
                                viewModel.removeExercise(index)
                                offerUndo("${exerciseState.exercise.name} removed")
                            }
                        },
                        weightPlaceholder = if (exerciseState.exercise.usesBodyweightPlaceholder) "BW" else uiState.weightUnit,
                        isFinished = exerciseState.isFinished,
                        onFinishToggle = {
                            val wasFinished = exerciseState.isFinished
                            viewModel.toggleExerciseFinished(index)
                            // Marking done collapses it and opens the next
                            // unfinished exercise, if there is one.
                            if (!wasFinished) {
                                val next = uiState.exercises.indices
                                    .firstOrNull { it != index && !uiState.exercises[it].isFinished && it > index }
                                    ?: uiState.exercises.indices.firstOrNull { it != index && !uiState.exercises[it].isFinished }
                                expandedIndex = next
                            }
                        },
                        expanded = (index == expandedIndex),
                        onExpandToggle = {
                            expandedIndex = if (expandedIndex == index) null else index
                        },
                        onToggleSetComplete = { setIndex ->
                            // A ticked working set restarts the rest timer to
                            // this exercise's rest length (or the default).
                            // Moving on through a superset mid-rest is the
                            // signal the previous rest is over.
                            if (viewModel.toggleSetCompleted(index, setIndex) == CheckResult.COMPLETED) {
                                val rest = exerciseState.restSeconds ?: defaultRest
                                restExerciseName = exerciseState.exercise.name
                                ensureNotificationPermission()
                                restTimerEndsAtMillis = System.currentTimeMillis() + rest * 1000L
                            }
                        },
                        restSeconds = exerciseState.restSeconds ?: defaultRest,
                        restIsDefault = exerciseState.restSeconds == null,
                        onRestClick = { restPickerFor = index },
                        notes = exerciseState.exercise.notes,
                        onNotesChange = { viewModel.updateExerciseNotes(index, it) },
                        previousHints = exerciseState.previousSets.map { prev ->
                            prev.hint(exerciseState.trackingMode, uiState.weightUnit)
                        },
                        onFillPrevious = { setIndex -> viewModel.fillPreviousSet(index, setIndex) },
                        trackingMode = exerciseState.trackingMode,
                        progression = if (progressionTargets) exerciseState.progression else null,
                        onApplyProgression = { viewModel.applyProgression(index) },
                    )
                }
                item { Spacer(modifier = Modifier.height(24.dp)) }
            }
        }
    }

    // Swap Exercise Dialog — appears when user taps the swap icon on a card.
    swapForIndex?.let { idx ->
        if (idx in uiState.exercises.indices) {
            val target = uiState.exercises[idx].exercise
            val candidates by viewModel.getSwapCandidates(idx).collectAsState(initial = emptyList())
            AlertDialog(
                onDismissRequest = { swapForIndex = null },
                title = { Text("Swap ${target.name}") },
                text = {
                    Column {
                        Text(
                            "Pick a different ${target.muscleGroup.displayName.lowercase()} " +
                                "exercise not already in this workout.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        if (candidates.isEmpty()) {
                            Text(
                                "No alternatives available — this workout already includes every " +
                                    "${target.muscleGroup.displayName.lowercase()} exercise we have.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        } else {
                            LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                                items(candidates.size) { i ->
                                    val candidate = candidates[i]
                                    val thumb = remember(candidate.name) {
                                        ExerciseImageRepository.getExerciseImages(candidate.name).firstOrNull()
                                    }
                                    ListItem(
                                        headlineContent = { Text(candidate.name) },
                                        supportingContent = {
                                            Text(
                                                buildString {
                                                    append(candidate.muscleGroup.displayName)
                                                    candidate.secondaryMuscleGroup?.let {
                                                        append(" / ${it.displayName}")
                                                    }
                                                }
                                            )
                                        },
                                        leadingContent = {
                                            if (thumb != null) {
                                                AsyncImage(
                                                    model = thumb,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(40.dp),
                                                )
                                            } else {
                                                Icon(
                                                    Icons.Default.FitnessCenter,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                                                    modifier = Modifier.size(40.dp),
                                                )
                                            }
                                        },
                                        modifier = Modifier.clickable {
                                            viewModel.swapExercise(idx, candidate)
                                            swapForIndex = null
                                        },
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { swapForIndex = null }) { Text("Cancel") }
                },
            )
        }
    }

    // Exercise Picker Dialog
    if (showExercisePicker) {
        AlertDialog(
            onDismissRequest = { showExercisePicker = false },
            title = { Text("Add Exercise") },
            text = {
                Column {
                    TextField(
                        value = searchQuery,
                        onValueChange = { viewModel.searchExercises(it) },
                        placeholder = { Text("Search exercises") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = MaterialTheme.shapes.small,
                        colors = fitTextFieldColors(),
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) }
                    )

                    MuscleGroupChipRow(
                        selectedGroup = selectedMuscleGroup,
                        onGroupSelected = { viewModel.filterByMuscleGroup(it) }
                    )

                    LazyColumn(modifier = Modifier.heightIn(max = 300.dp)) {
                        item {
                            ListItem(
                                headlineContent = {
                                    Text("Create custom exercise", color = MaterialTheme.colorScheme.primary)
                                },
                                leadingContent = {
                                    Icon(
                                        Icons.Default.AddCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(40.dp)
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showExercisePicker = false
                                        showCreateExercise = true
                                    },
                            )
                        }
                        items(availableExercises.size) { index ->
                            val exercise = availableExercises[index]
                            val thumbUrl = remember(exercise.name) {
                                ExerciseImageRepository.getExerciseImages(exercise.name).firstOrNull()
                            }
                            ListItem(
                                headlineContent = { Text(exercise.name) },
                                supportingContent = {
                                    Text(
                                        buildString {
                                            append(exercise.muscleGroup.displayName)
                                            exercise.secondaryMuscleGroup?.let {
                                                append(" / ${it.displayName}")
                                            }
                                        }
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.addExercise(exercise)
                                        showExercisePicker = false
                                    },
                                leadingContent = {
                                    if (thumbUrl != null) {
                                        AsyncImage(
                                            model = thumbUrl,
                                            contentDescription = null,
                                            modifier = Modifier.size(40.dp)
                                        )
                                    } else {
                                        Icon(
                                            Icons.Default.FitnessCenter,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                                            modifier = Modifier.size(40.dp)
                                        )
                                    }
                                },
                                trailingContent = {
                                    Icon(
                                        Icons.Default.Add,
                                        contentDescription = "Add",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showExercisePicker = false }) {
                    Text("Close")
                }
            }
        )
    }

    if (showCreateExercise) {
        CustomExerciseSheet(
            initial = null,
            limitReached = !isProUser && customExerciseCount >= FreeLimits.CUSTOM_EXERCISES,
            onSave = { viewModel.createAndAddExercise(it); showCreateExercise = false },
            onDismiss = { showCreateExercise = false },
            onUpgrade = { showCreateExercise = false; onUpgrade() },
        )
    }

    // Discard Dialog
    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text("Discard Workout?") },
            text = { Text("All progress will be lost.") },
            confirmButton = {
                TextButton(onClick = {
                    showDiscardDialog = false
                    restTimerEndsAtMillis = null
                    RestTimerNotifier.cancel(context)
                    viewModel.discardWorkout()
                    onBack()
                }) {
                    Text("Discard", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) {
                    Text("Keep Going")
                }
            }
        )
    }

    // Per-exercise rest picker
    restPickerFor?.let { idx ->
        val current = uiState.exercises.getOrNull(idx)?.restSeconds
        RestPickerDialog(
            current = current,
            defaultSeconds = defaultRest,
            onSelect = { viewModel.setRestSeconds(idx, it) },
            onDismiss = { restPickerFor = null },
        )
    }

    // Rest Timer Sheet
    if (showRestTimerSheet) {
        RestTimerSheet(
            endsAtMillis = restTimerEndsAtMillis,
            onStartTimer = { restTimerEndsAtMillis = it },
            onCancelTimer = { restTimerEndsAtMillis = null },
            onDismiss = { showRestTimerSheet = false }
        )
    }

    // Plate Calculator Sheet
    if (showPlateCalcSheet) {
        PlateCalculatorSheet(
            onDismiss = { showPlateCalcSheet = false },
            defaultUnit = if (uiState.weightUnit == WeightUnits.LBS)
                com.fittrack.app.ui.components.PlateUnit.LB
            else com.fittrack.app.ui.components.PlateUnit.KG,
        )
    }

    // Remove-exercise confirmation (only when it has ticked sets)
    confirmRemoveIndex?.let { idx ->
        val target = uiState.exercises.getOrNull(idx)
        if (target == null) {
            confirmRemoveIndex = null
        } else {
            val logged = target.sets.count { it.isCompleted }
            AlertDialog(
                onDismissRequest = { confirmRemoveIndex = null },
                title = { Text("Remove ${target.exercise.name}?") },
                text = { Text("Its ${plural(logged, "logged set")} will be removed.") },
                confirmButton = {
                    TextButton(onClick = {
                        confirmRemoveIndex = null
                        viewModel.removeExercise(idx)
                        offerUndo("${target.exercise.name} removed")
                    }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmRemoveIndex = null }) { Text("Cancel") }
                },
            )
        }
    }

    // Finish Dialog. Four cases, by what could be saved; none of them drops
    // the workout without the user choosing to.
    if (showFinishDialog) {
        val counts = remember(uiState.exercises) { viewModel.finishCounts(uiState) }
        fun finish(includeUnticked: Boolean) {
            showFinishDialog = false
            restTimerEndsAtMillis = null
            RestTimerNotifier.cancel(context)
            viewModel.finishWorkout(includeUnticked)
        }
        val dismiss = { showFinishDialog = false }
        when {
            counts.ticked == 0 && counts.unticked == 0 -> AlertDialog(
                onDismissRequest = dismiss,
                title = { Text("Nothing to save") },
                text = { Text("No sets have numbers yet.") },
                confirmButton = {
                    TextButton(onClick = {
                        showFinishDialog = false
                        restTimerEndsAtMillis = null
                        RestTimerNotifier.cancel(context)
                        viewModel.discardWorkout()
                        onBack()
                    }) { Text("Discard workout", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = { TextButton(onClick = dismiss) { Text("Keep going") } },
            )
            counts.unticked == 0 -> AlertDialog(
                onDismissRequest = dismiss,
                title = { Text("Finish workout?") },
                text = {
                    Text("Save ${plural(counts.ticked, "set")} across ${plural(counts.exercisesTicked, "exercise")}?")
                },
                confirmButton = { TextButton(onClick = { finish(includeUnticked = false) }) { Text("Save") } },
                dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
            )
            counts.ticked > 0 -> AlertDialog(
                onDismissRequest = dismiss,
                title = { Text("Finish workout?") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "${plural(counts.ticked, "set")} ${if (counts.ticked == 1) "is" else "are"} ticked. " +
                                "${counts.unticked} more ${if (counts.unticked == 1) "has" else "have"} numbers but " +
                                "${if (counts.unticked == 1) "isn't" else "aren't"} ticked."
                        )
                        // Three choices stack so the labels never truncate.
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = { finish(includeUnticked = false) }, modifier = Modifier.fillMaxWidth()) {
                            Text("Save ticked only")
                        }
                        TextButton(onClick = { finish(includeUnticked = true) }, modifier = Modifier.fillMaxWidth()) {
                            Text("Save all ${counts.ticked + counts.unticked}")
                        }
                        TextButton(onClick = dismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
                    }
                },
                confirmButton = {},
            )
            else -> AlertDialog(
                onDismissRequest = dismiss,
                title = { Text("Finish workout?") },
                text = {
                    Text(
                        "No sets are ticked, but ${counts.unticked} ${if (counts.unticked == 1) "has" else "have"} numbers."
                    )
                },
                confirmButton = {
                    TextButton(onClick = { finish(includeUnticked = true) }) { Text("Save all ${counts.unticked}") }
                },
                dismissButton = { TextButton(onClick = dismiss) { Text("Keep going") } },
            )
        }
    }
}

/** "1 set", "3 sets". */
private fun plural(n: Int, noun: String): String = if (n == 1) "1 $noun" else "$n ${noun}s"

@Composable
private fun WarmupSectionView(section: WarmupSection) {
    Spacer(modifier = Modifier.height(6.dp))
    Text(
        text = section.title,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
    )
    Spacer(modifier = Modifier.height(2.dp))
    section.exercises.forEach { exercise ->
        Row(modifier = Modifier.padding(vertical = 1.dp)) {
            Text(
                text = "  •  ",
                style = MaterialTheme.typography.bodySmall,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = exercise.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                )
                Text(
                    text = exercise.prescription +
                        (exercise.note?.let { " · $it" } ?: ""),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                )
            }
        }
    }
}

/** h:mm:ss once past an hour, otherwise mm:ss. */
private fun formatElapsed(totalSeconds: Long): String {
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
