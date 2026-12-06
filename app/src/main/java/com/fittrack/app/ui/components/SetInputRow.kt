package com.fittrack.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import com.fittrack.app.ui.theme.FitMotion
import com.fittrack.app.ui.theme.rememberFitHaptics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fittrack.app.data.DurationFormat
import com.fittrack.app.data.entity.SetType
import com.fittrack.app.data.entity.TrackingMode
import com.fittrack.app.ui.theme.Numeric
import com.fittrack.app.ui.theme.tabular

private val RPE_VALUES = listOf(6, 7, 8, 9, 10)

/** Minimum touch target for the controls hit many times a session. */
private val TouchTarget = 48.dp

/**
 * One set line: type badge, the fields the tracking mode uses, and the
 * completion check at the trailing edge.
 *
 * The row never completes itself. Typing, the "Prev" hint and the progression
 * chip only fill fields; a set is done when the user taps the check, and the
 * ViewModel decides whether that tap is allowed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetInputRow(
    setNumber: Int,
    reps: String,
    weight: String,
    setType: SetType,
    rpe: Int?,
    isCompleted: Boolean,
    onRepsChange: (String) -> Unit,
    onWeightChange: (String) -> Unit,
    onSetTypeChange: (SetType) -> Unit,
    onRpeChange: (Int?) -> Unit,
    /** The check was tapped; the owner validates and flips the state. */
    onCheckTap: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    weightUnit: String = "kg",
    /** "BW" on bodyweight movements, otherwise the unit. */
    weightPlaceholder: String = weightUnit,
    /** "60 × 8" from the last session for this set index. Stays visible. */
    previousHint: String? = null,
    onFillPrevious: (() -> Unit)? = null,
    /** Which fields this exercise records; drives the visible inputs. */
    trackingMode: TrackingMode = TrackingMode.WEIGHT_REPS,
    duration: String = "",
    distance: String = "",
    onDurationChange: (String) -> Unit = {},
    onDistanceChange: (String) -> Unit = {},
    /** Last row of the exercise: its final field shows Done instead of Next. */
    isLastRow: Boolean = false,
    /** Focus handle for this row's first field, so the row above can hand off to it. */
    firstFieldFocus: FocusRequester? = null,
    /** First field of the next row; keyboard Next on this row's last field goes there. */
    nextRowFocus: FocusRequester? = null,
) {
    val haptics = rememberFitHaptics()
    val isWarmup = setType == SetType.WARMUP
    val canComplete = SetData(
        reps = reps, weight = weight, setType = setType, duration = duration, distance = distance,
    ).isValidFor(trackingMode)

    val rowBg by animateColorAsState(
        targetValue = if (isCompleted)
            MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
        else Color.Transparent,
        animationSpec = FitMotion.snappy(),
        label = "setRowBg",
    )

    // Keyboard "Next" walks weight → reps → time → distance and on to the next
    // row; only the very last field of the exercise offers "Done". Focus is
    // moved explicitly so it never lands on the badge, check or RPE chips.
    val fields = remember(trackingMode) {
        buildList {
            if (trackingMode.usesWeight) add(Field.WEIGHT)
            if (trackingMode.usesReps) add(Field.REPS)
            if (trackingMode.usesDuration) add(Field.DURATION)
            if (trackingMode.usesDistance) add(Field.DISTANCE)
        }
    }
    val ownRequesters = remember(trackingMode) { fields.map { FocusRequester() } }
    val focusManager = LocalFocusManager.current
    fun requesterFor(field: Field): FocusRequester {
        val i = fields.indexOf(field)
        return if (i == 0 && firstFieldFocus != null) firstFieldFocus else ownRequesters[i]
    }
    fun imeFor(field: Field): ImeAction =
        if (isLastRow && field == fields.last()) ImeAction.Done else ImeAction.Next
    fun advanceFrom(field: Field) {
        val next = fields.getOrNull(fields.indexOf(field) + 1)
        when {
            next != null -> requesterFor(next).requestFocus()
            nextRowFocus != null -> nextRowFocus.requestFocus()
            else -> focusManager.clearFocus() // last field: put the keyboard away
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(rowBg)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            SetTypeBadge(
                setNumber = setNumber,
                setType = setType,
                isCompleted = isCompleted,
                onSelect = onSetTypeChange,
                onDelete = onDelete,
            )

            if (trackingMode.usesWeight) {
                CompactNumberField(
                    value = weight,
                    onValueChange = { onWeightChange(it.filter { c -> c.isDigit() || c == '.' }) },
                    placeholder = weightPlaceholder,
                    keyboardType = KeyboardType.Decimal,
                    imeAction = imeFor(Field.WEIGHT),
                    onImeAction = { advanceFrom(Field.WEIGHT) },
                    modifier = Modifier.weight(1f).focusRequester(requesterFor(Field.WEIGHT)),
                )
            }

            if (trackingMode.usesReps) {
                CompactNumberField(
                    value = reps,
                    onValueChange = { onRepsChange(it.filter { c -> c.isDigit() }) },
                    placeholder = "reps",
                    keyboardType = KeyboardType.Number,
                    imeAction = imeFor(Field.REPS),
                    onImeAction = { advanceFrom(Field.REPS) },
                    modifier = Modifier.weight(1f).focusRequester(requesterFor(Field.REPS)),
                )
            }

            if (trackingMode.usesDuration) {
                CompactNumberField(
                    value = duration,
                    onValueChange = { onDurationChange(DurationFormat.sanitize(it)) },
                    placeholder = "m:ss",
                    // Phone keypad has the colon; plain Number does not.
                    keyboardType = KeyboardType.Phone,
                    imeAction = imeFor(Field.DURATION),
                    onImeAction = { advanceFrom(Field.DURATION) },
                    modifier = Modifier.weight(1f).focusRequester(requesterFor(Field.DURATION)),
                )
            }

            if (trackingMode.usesDistance) {
                CompactNumberField(
                    value = distance,
                    onValueChange = { onDistanceChange(it.filter { c -> c.isDigit() || c == '.' }) },
                    placeholder = com.fittrack.app.data.DistanceUnits.label(trackingMode, weightUnit),
                    keyboardType = KeyboardType.Decimal,
                    imeAction = imeFor(Field.DISTANCE),
                    onImeAction = { advanceFrom(Field.DISTANCE) },
                    modifier = Modifier.weight(1f).focusRequester(requesterFor(Field.DISTANCE)),
                )
            }

            CompletionCheck(
                isCompleted = isCompleted,
                canComplete = canComplete,
                onClick = {
                    if (!isCompleted && !canComplete) {
                        // Nothing to log yet: a reject buzz, no state change.
                        haptics.rejected()
                    } else {
                        if (!isCompleted) haptics.setTicked()
                        onCheckTap()
                    }
                },
            )
        }

        // Last session's numbers. Always shown when there are any, so rows
        // don't jump as the fields fill; tapping (re)fills them.
        if (previousHint != null) {
            Text(
                text = "Prev $previousHint",
                style = Numeric.detail,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(start = TouchTarget + 4.dp)
                    .clip(CircleShape)
                    .then(
                        if (onFillPrevious != null) Modifier.clickable(
                            onClickLabel = "Use last session's numbers",
                            onClick = onFillPrevious,
                        ) else Modifier
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }

        // RPE row — hidden for warmup sets (rating warmups isn't conventional)
        if (!isWarmup) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = TouchTarget + 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "RPE",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp, end = 4.dp)
                )
                RPE_VALUES.forEach { value ->
                    RpeChip(
                        value = value,
                        selected = rpe == value,
                        onClick = {
                            haptics.selection()
                            onRpeChange(if (rpe == value) null else value)
                        }
                    )
                }
            }
        }
    }
}

private enum class Field { WEIGHT, REPS, DURATION, DISTANCE }

/**
 * Leading set indicator and set-type picker: a 28dp circle inside a 48dp
 * touch target, showing the set number (or W / D / F). Tapping opens a menu
 * to change the type or delete the set.
 */
@Composable
private fun SetTypeBadge(
    setNumber: Int,
    setType: SetType,
    isCompleted: Boolean,
    onSelect: (SetType) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val (bgTarget, fg) = when (setType) {
        SetType.WARMUP -> scheme.surfaceContainerHigh to scheme.onSurfaceVariant
        SetType.DROPSET -> scheme.tertiary.copy(alpha = 0.18f) to scheme.tertiary
        SetType.FAILURE -> scheme.primary.copy(alpha = 0.18f) to scheme.primary
        SetType.WORKING ->
            if (isCompleted) scheme.primary to scheme.onPrimary
            else scheme.surfaceContainerHigh to scheme.onSurface
    }
    val bg by animateColorAsState(
        targetValue = bgTarget,
        animationSpec = FitMotion.snappy(),
        label = "setNumberBg",
    )
    // The numeral changes ink with the fill, so it never sits dark on dark.
    val ink by animateColorAsState(
        targetValue = fg,
        animationSpec = FitMotion.snappy(),
        label = "setNumberInk",
    )
    val label = if (setType == SetType.WARMUP) "Warm-up set, change type or delete"
    else "Set $setNumber, ${setType.displayName}, change type or delete"
    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .size(TouchTarget)
                .clip(CircleShape)
                .clickable(role = Role.Button) { open = true }
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(bg),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = setType.badge ?: "$setNumber",
                    style = MaterialTheme.typography.labelMedium.tabular(),
                    fontWeight = FontWeight.Bold,
                    color = ink,
                )
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            SetType.entries.forEach { type ->
                DropdownMenuItem(
                    text = { Text(type.displayName) },
                    leadingIcon = {
                        Text(
                            text = type.badge ?: "#",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (type == setType) scheme.primary else scheme.onSurfaceVariant,
                        )
                    },
                    onClick = {
                        open = false
                        if (type != setType) onSelect(type)
                    },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("Delete set", color = scheme.error) },
                leadingIcon = {
                    Icon(Icons.Default.Delete, contentDescription = null, tint = scheme.error, modifier = Modifier.size(18.dp))
                },
                onClick = {
                    open = false
                    onDelete()
                },
            )
        }
    }
}

/**
 * Trailing completion check: a 28dp circle inside a 48dp touch target.
 * Outlined when incomplete (brighter once the row has loggable numbers),
 * primary fill with a tick when complete.
 */
@Composable
private fun CompletionCheck(
    isCompleted: Boolean,
    canComplete: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val outline = if (canComplete) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.5f)
    // Ticking springs the filled check in over the outline (from 0.6 scale,
    // with a little overshoot); un-ticking eases it back out. A row that is
    // already ticked when it appears does not animate.
    val transition = updateTransition(targetState = isCompleted, label = "setCheck")
    val fillScale by transition.animateFloat(
        transitionSpec = { if (targetState) FitMotion.bouncy() else FitMotion.snappy() },
        label = "setCheckScale",
    ) { done -> if (done) 1f else 0.6f }
    val fillAlpha by transition.animateFloat(
        transitionSpec = { FitMotion.fade() },
        label = "setCheckAlpha",
    ) { done -> if (done) 1f else 0f }
    Box(
        modifier = Modifier
            .size(TouchTarget)
            .clip(CircleShape)
            .clickable(role = Role.Checkbox, onClick = onClick)
            .semantics {
                contentDescription = if (isCompleted) "Set complete. Mark incomplete" else "Mark set complete"
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(modifier = Modifier.size(28.dp), contentAlignment = Alignment.Center) {
            // The outline stays until the fill fully covers it.
            if (fillAlpha < 1f) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .border(if (canComplete) 2.dp else 1.dp, outline, CircleShape)
                )
            }
            if (fillAlpha > 0f) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            scaleX = fillScale
                            scaleY = fillScale
                            alpha = fillAlpha
                        }
                        .clip(CircleShape)
                        .background(scheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = scheme.onPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

/**
 * Compact filled numeric input: at least 48dp tall, centered [Numeric.setRow]
 * numerals, no label. Built on
 * BasicTextField + the Material decoration box so we can shrink the content
 * padding below the 56dp default while keeping [fitTextFieldColors].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CompactNumberField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    keyboardType: KeyboardType,
    imeAction: ImeAction,
    onImeAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val colors = fitTextFieldColors()
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        // A minimum, so the field grows with the text size setting.
        modifier = modifier.heightIn(min = TouchTarget),
        singleLine = true,
        textStyle = Numeric.setRow.copy(
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
        ),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        keyboardActions = KeyboardActions(onNext = { onImeAction() }, onDone = { onImeAction() }),
        interactionSource = interactionSource,
    ) { innerTextField ->
        TextFieldDefaults.DecorationBox(
            value = value,
            innerTextField = innerTextField,
            enabled = true,
            singleLine = true,
            visualTransformation = VisualTransformation.None,
            interactionSource = interactionSource,
            placeholder = {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            shape = MaterialTheme.shapes.small,
            colors = colors,
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
        )
    }
}

/** 32dp-tall pill inside a 48dp-tall touch target. */
@Composable
private fun RpeChip(value: Int, selected: Boolean, onClick: () -> Unit) {
    val container = if (selected) MaterialTheme.colorScheme.primary
    else MaterialTheme.colorScheme.surfaceContainerHigh
    val content = if (selected) MaterialTheme.colorScheme.onPrimary
    else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier = Modifier
            .size(width = 44.dp, height = TouchTarget)
            .clip(CircleShape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = if (selected) "RPE $value, selected" else "RPE $value" },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(width = 38.dp, height = 32.dp)
                .clip(CircleShape)
                .background(container),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = value.toString(),
                style = MaterialTheme.typography.labelMedium.tabular(),
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                color = content,
            )
        }
    }
}
