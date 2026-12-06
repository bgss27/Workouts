package com.fittrack.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.fittrack.app.data.repository.ExerciseImageRepository
import com.fittrack.app.data.repository.ExerciseCues
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.material.icons.filled.Notes
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.filled.Timer
import com.fittrack.app.data.DistanceUnits
import com.fittrack.app.data.DurationFormat
import com.fittrack.app.data.WorkoutPrefs
import com.fittrack.app.data.entity.SetType
import com.fittrack.app.data.entity.TrackingMode
import com.fittrack.app.domain.analysis.ProgressionAdvisor
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.Flag
import com.fittrack.app.ui.theme.FitMotion
import com.fittrack.app.ui.theme.FitTrackTheme
import com.fittrack.app.ui.theme.Numeric

data class SetData(
    val id: Long = 0,
    val reps: String = "",
    val weight: String = "",
    val setType: SetType = SetType.WORKING,
    /** RPE 6-10. Null = unrated. Warmup sets are conventionally not rated. */
    val rpe: Int? = null,
    /**
     * Whether the user has ticked this set as done. Only an explicit tap on
     * the check sets it; filling the fields never does.
     */
    val isCompleted: Boolean = false,
    /** Typed "1:30" / "90" for timed modes; empty otherwise. */
    val duration: String = "",
    /** Typed distance in the display unit for distance modes; empty otherwise. */
    val distance: String = "",
) {
    val isWarmup: Boolean get() = setType == SetType.WARMUP

    /** Parsed duration in seconds, or null when blank / malformed. */
    val durationSeconds: Int? get() = DurationFormat.parse(duration)

    /** True when the row is blank for every field [mode] uses. */
    fun isBlankFor(mode: TrackingMode): Boolean =
        (!mode.usesWeight || weight.isEmpty()) && (!mode.usesReps || reps.isEmpty()) &&
            (!mode.usesDuration || duration.isEmpty()) && (!mode.usesDistance || distance.isEmpty())

    /**
     * Whether the row holds a loggable set for [mode]: every field the mode
     * uses is > 0, except weight on weight × reps rows, which may be blank or
     * 0 for bodyweight work (blank is stored as 0 kg).
     */
    fun isValidFor(mode: TrackingMode): Boolean {
        val w = weight.toDoubleOrNull()
        val r = reps.toIntOrNull() ?: 0
        val d = durationSeconds ?: 0
        val dist = distance.toDoubleOrNull() ?: 0.0
        return when (mode) {
            TrackingMode.WEIGHT_REPS -> r > 0 && (weight.isBlank() || (w != null && w >= 0))
            TrackingMode.DURATION -> d > 0
            TrackingMode.WEIGHT_DURATION -> (w ?: 0.0) > 0 && d > 0
            TrackingMode.DISTANCE_DURATION -> dist > 0 && d > 0
            TrackingMode.WEIGHT_DISTANCE -> (w ?: 0.0) > 0 && dist > 0
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExerciseCard(
    exerciseName: String,
    muscleGroup: String,
    sets: List<SetData>,
    onAddSet: () -> Unit,
    onUpdateSet: (Int, SetData) -> Unit,
    onDeleteSet: (Int) -> Unit,
    onRemoveExercise: () -> Unit,
    modifier: Modifier = Modifier,
    weightUnit: String = "kg",
    inSuperset: Boolean = false,
    canToggleSuperset: Boolean = false,
    onSupersetToggle: () -> Unit = {},
    onSwap: (() -> Unit)? = null,
    /** The check on set [Int] was tapped; the owner validates and flips it. */
    onToggleSetComplete: (Int) -> Unit = {},
    /** "BW" on bodyweight movements, otherwise the unit. */
    weightPlaceholder: String = weightUnit,
    /** Explicit "done with this exercise" mark and its toggle. */
    isFinished: Boolean = false,
    onFinishToggle: (() -> Unit)? = null,
    // Expanded state is hoisted so the parent can implement an accordion —
    // only the "working" exercise stays open, the rest collapse. When the
    // parent passes null, the card falls back to its own self-managed
    // expanded state (default open).
    expanded: Boolean? = null,
    onExpandToggle: (() -> Unit)? = null,
    /** Effective rest for this exercise and whether it is the user's default. */
    restSeconds: Int? = null,
    restIsDefault: Boolean = true,
    onRestClick: (() -> Unit)? = null,
    /** Persistent per-exercise cue, e.g. "seat 4, grip at rings". */
    notes: String? = null,
    onNotesChange: ((String) -> Unit)? = null,
    /** "60 × 8" hints from the last session, by set index. */
    previousHints: List<String> = emptyList(),
    onFillPrevious: ((Int) -> Unit)? = null,
    /** Which fields each set records. */
    trackingMode: TrackingMode = TrackingMode.WEIGHT_REPS,
    /** Auto-progression target for today, when enabled and known. */
    progression: ProgressionAdvisor.Suggestion? = null,
    onApplyProgression: (() -> Unit)? = null,
) {
    var localExpanded by remember { mutableStateOf(true) }
    val isExpanded = expanded ?: localExpanded
    val toggle: () -> Unit = onExpandToggle ?: { localExpanded = !localExpanded }
    var showForm by remember(exerciseName) { mutableStateOf(false) }
    val hasForm = remember(exerciseName) {
        ExerciseImageRepository.getExerciseImages(exerciseName).isNotEmpty()
    }
    // Glanceable how-to points (see ExerciseCues). Closed by default so the
    // set rows are the first thing under the header.
    val cuesContext = LocalContext.current
    val cues = remember(exerciseName) { ExerciseCues.points(cuesContext, exerciseName) }
    var showHowTo by remember(exerciseName) { mutableStateOf(false) }
    var editingNote by remember(exerciseName) { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }

    val accent = if (inSuperset) FitTrackTheme.colors.info else MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Tile(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(0.dp),
    ) {
        // Header: icon badge, name + muscle group, trailing actions.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { toggle() }
                .padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Done exercises swap the dumbbell badge for a check and dim the title.
            IconBadge(
                icon = if (isFinished) Icons.Default.CheckCircle else Icons.Default.FitnessCenter,
                tint = if (isFinished) MaterialTheme.colorScheme.primary else accent,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = exerciseName,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isFinished) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = muscleGroup,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (isFinished) DonePill()
                    if (inSuperset) SupersetBadge()
                    if (trackingMode != TrackingMode.WEIGHT_REPS) TrackingModeGlyph(trackingMode)
                }
            }
            Icon(
                if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (isExpanded) "Collapse" else "Expand",
                tint = muted,
                modifier = Modifier.size(20.dp),
            )
            // One overflow menu instead of three adjacent icons, so a stray
            // tap can't remove an exercise.
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.MoreVert, contentDescription = "Exercise options", tint = muted)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (onSwap != null) {
                        DropdownMenuItem(
                            text = { Text("Swap exercise") },
                            leadingIcon = { Icon(Icons.Default.SwapHoriz, contentDescription = null) },
                            onClick = { menuOpen = false; onSwap() },
                        )
                    }
                    if (canToggleSuperset || inSuperset) {
                        DropdownMenuItem(
                            text = { Text(if (inSuperset) "Remove from superset" else "Superset with previous") },
                            leadingIcon = {
                                Icon(if (inSuperset) Icons.Default.LinkOff else Icons.Default.Link, contentDescription = null)
                            },
                            onClick = { menuOpen = false; onSupersetToggle() },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Remove exercise", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        },
                        onClick = { menuOpen = false; onRemoveExercise() },
                    )
                }
            }
        }

        AnimatedVisibility(visible = isExpanded) {
            Column {
                Column(modifier = Modifier.padding(horizontal = 10.dp)) {
                    // One chip row: rest length, the carry-over note, and the
                    // "How to" toggle.
                    val wrapChips = LocalDensity.current.fontScale >= 1.3f
                    val chips: @Composable RowScope.() -> Unit = {
                        if (onRestClick != null && restSeconds != null) {
                            AssistChip(
                                onClick = onRestClick,
                                leadingIcon = {
                                    Icon(Icons.Default.Timer, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = {
                                    Text(
                                        "Rest ${WorkoutPrefs.formatRest(restSeconds)}" + if (restIsDefault) "" else " ·",
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                    )
                                },
                            )
                        }
                        if (onNotesChange != null) {
                            AssistChip(
                                onClick = { editingNote = !editingNote },
                                leadingIcon = {
                                    Icon(Icons.Default.Notes, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = {
                                    Text(
                                        notes?.takeIf { it.isNotBlank() } ?: "Add note",
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                // In the one-line row the note shrinks to fit;
                                // when wrapping it keeps its width and moves down.
                                modifier = if (wrapChips) Modifier else Modifier.weight(1f, fill = false),
                            )
                        }
                        if (cues.isNotEmpty() || hasForm) {
                            FilterChip(
                                selected = showHowTo,
                                onClick = { showHowTo = !showHowTo },
                                leadingIcon = {
                                    Icon(Icons.Default.HelpOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = { Text("How to", style = MaterialTheme.typography.labelMedium, maxLines = 1) },
                            )
                        }
                    }
                    // At large text sizes the chips wrap onto a second line
                    // instead of squeezing the note down to "Add…".
                    if (wrapChips) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) { chips() }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            content = chips,
                        )
                    }
                    if (editingNote && onNotesChange != null) {
                        ExerciseNoteEditor(
                            notes = notes,
                            onSave = { onNotesChange(it); editingNote = false },
                            onCancel = { editingNote = false },
                        )
                    }
                    if (progression != null) {
                        ProgressionTargetChip(
                            suggestion = progression,
                            weightUnit = weightUnit,
                            onApply = onApplyProgression,
                        )
                    }

                    // How-to: short points first, form images on request.
                    // Only rendered when the user opens it.
                    AnimatedVisibility(visible = showHowTo) {
                        Column(modifier = Modifier.padding(top = 2.dp, bottom = 6.dp)) {
                            cues.forEach { point ->
                                Row(modifier = Modifier.padding(vertical = 2.dp)) {
                                    Text("•  ", style = MaterialTheme.typography.bodySmall, color = muted)
                                    Text(point, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                            if (hasForm) {
                                TextButton(
                                    onClick = { showForm = !showForm },
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                                ) {
                                    Icon(
                                        Icons.Default.Image,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        if (showForm) "Hide form" else "View form",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                                AnimatedVisibility(visible = showForm) {
                                    ExerciseImageGallery(
                                        exerciseName = exerciseName,
                                        modifier = Modifier.padding(bottom = 8.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Set table header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        SetHeaderLabel("SET", modifier = Modifier.width(48.dp))
                        if (trackingMode.usesWeight) SetHeaderLabel(weightUnit.uppercase(), modifier = Modifier.weight(1f))
                        if (trackingMode.usesReps) SetHeaderLabel("REPS", modifier = Modifier.weight(1f))
                        if (trackingMode.usesDuration) SetHeaderLabel("TIME", modifier = Modifier.weight(1f))
                        if (trackingMode.usesDistance) {
                            SetHeaderLabel(DistanceUnits.label(trackingMode, weightUnit).uppercase(), modifier = Modifier.weight(1f))
                        }
                        // Matches the row's trailing 48dp check target.
                        SetHeaderLabel("DONE", modifier = Modifier.width(48.dp))
                    }

                    // One focus handle per row's first field, so keyboard
                    // Next on a row's last field lands on the row below.
                    val rowFocus = remember(sets.size) { List(sets.size) { FocusRequester() } }
                    // Adding or removing a set grows or shrinks the list
                    // smoothly instead of popping.
                    Column(modifier = Modifier.animateContentSize(FitMotion.snappy(IntSize.VisibilityThreshold))) {
                        var workingSetNumber = 0
                        sets.forEachIndexed { index, set ->
                            if (!set.isWarmup) workingSetNumber++
                            SetInputRow(
                                setNumber = workingSetNumber,
                                reps = set.reps,
                                weight = set.weight,
                                setType = set.setType,
                                rpe = set.rpe,
                                isCompleted = set.isCompleted,
                                weightUnit = weightUnit,
                                trackingMode = trackingMode,
                                duration = set.duration,
                                distance = set.distance,
                                onDurationChange = { onUpdateSet(index, set.copy(duration = it)) },
                                onDistanceChange = { onUpdateSet(index, set.copy(distance = it)) },
                                onRepsChange = { onUpdateSet(index, set.copy(reps = it)) },
                                onWeightChange = { onUpdateSet(index, set.copy(weight = it)) },
                                onSetTypeChange = { type ->
                                    // Warm-ups carry no RPE rating.
                                    val warm = type == SetType.WARMUP
                                    onUpdateSet(index, set.copy(setType = type, rpe = if (warm) null else set.rpe))
                                },
                                previousHint = previousHints.getOrNull(index),
                                onFillPrevious = onFillPrevious?.let { fill -> { fill(index) } },
                                onRpeChange = { onUpdateSet(index, set.copy(rpe = it)) },
                                onCheckTap = { onToggleSetComplete(index) },
                                onDelete = { onDeleteSet(index) },
                                weightPlaceholder = weightPlaceholder,
                                isLastRow = index == sets.lastIndex,
                                firstFieldFocus = rowFocus[index],
                                nextRowFocus = rowFocus.getOrNull(index + 1),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                // Footer strip on a container-high fill that takes the tile's
                // bottom corners: "Add set" on the left, "Done" / "Reopen" on
                // the right (when the parent supports finishing).
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClick = onAddSet)
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Add set",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (onFinishToggle != null) {
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(24.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant)
                        )
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clickable(onClick = onFinishToggle)
                                .padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                if (isFinished) Icons.Default.Refresh else Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isFinished) "Reopen" else "Done",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Inline editor for the exercise note, opened from the note chip. Saved notes
 * persist on the exercise itself, so they show up again next session.
 */
@Composable
private fun ExerciseNoteEditor(notes: String?, onSave: (String) -> Unit, onCancel: () -> Unit) {
    var draft by remember(notes) { mutableStateOf(notes ?: "") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(modifier = Modifier.padding(bottom = 6.dp)) {
        TextField(
            value = draft,
            onValueChange = { draft = it },
            placeholder = { Text("Setup cue, e.g. seat 4, grip at rings") },
            singleLine = false,
            maxLines = 3,
            shape = MaterialTheme.shapes.small,
            colors = fitTextFieldColors(),
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onCancel) { Text("Cancel") }
            TextButton(onClick = { onSave(draft.trim()) }) { Text("Save") }
        }
    }
}

/** "Target 62.5 kg × 8 ↑" with the reason and an Apply action. */
@Composable
private fun ProgressionTargetChip(
    suggestion: ProgressionAdvisor.Suggestion,
    weightUnit: String,
    onApply: (() -> Unit)?,
) {
    val c = com.fittrack.app.ui.theme.FitTrackTheme.colors
    val tint = when (suggestion.kind) {
        ProgressionAdvisor.Kind.INCREASE_WEIGHT -> c.success
        ProgressionAdvisor.Kind.ADD_REPS -> MaterialTheme.colorScheme.primary
        ProgressionAdvisor.Kind.HOLD -> MaterialTheme.colorScheme.onSurfaceVariant
        ProgressionAdvisor.Kind.REDUCE_WEIGHT -> c.warning
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .clip(MaterialTheme.shapes.small)
            .background(tint.copy(alpha = 0.12f))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Default.Flag, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = suggestion.label(weightUnit),
                style = Numeric.detail,
                fontWeight = FontWeight.Bold,
                color = tint,
            )
            Text(
                text = suggestion.reason,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onApply != null) {
            TextButton(onClick = onApply, contentPadding = PaddingValues(horizontal = 8.dp)) {
                Text("Apply", style = MaterialTheme.typography.labelLarge, color = tint)
            }
        }
    }
}

/** Small glyph on the header for timed / distance exercises. */
@Composable
private fun TrackingModeGlyph(mode: TrackingMode) {
    val icon = if (mode.usesDistance) Icons.Default.DirectionsRun else Icons.Default.Timer
    Icon(
        icon,
        contentDescription = mode.displayName,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(14.dp),
    )
}

@Composable
private fun SetHeaderLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        maxLines = 1,
        modifier = modifier,
    )
}

/** Small pill marking an exercise as part of a superset. */
/** Small lime pill shown on a finished exercise's header. */
@Composable
private fun DonePill(modifier: Modifier = Modifier) {
    Text(
        text = "DONE",
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onPrimary,
        modifier = modifier
            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(50))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

@Composable
private fun SupersetBadge(modifier: Modifier = Modifier) {
    val fg = FitTrackTheme.colors.info
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(fg.copy(alpha = 0.16f))
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            Icons.Default.Link,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(12.dp),
        )
        Text(
            text = "Superset",
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
