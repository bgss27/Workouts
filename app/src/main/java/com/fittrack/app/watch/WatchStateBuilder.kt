package com.fittrack.app.watch

import com.fittrack.app.data.DistanceUnits
import com.fittrack.app.data.DurationFormat
import com.fittrack.app.data.WeightUnits
import com.fittrack.app.ui.components.SetData
import com.fittrack.app.ui.workout.ActiveWorkoutUiState
import com.fittrack.app.ui.workout.WorkoutExerciseUiState
import com.fittrack.app.watch.protocol.WatchState

/** Builds what the watch shows from the phone's workout state. */
object WatchStateBuilder {
    /** The card the watch acts on: the expanded one, else the first unfinished. */
    fun currentIndex(state: ActiveWorkoutUiState, expandedIndex: Int?): Int? {
        if (state.exercises.isEmpty()) return null
        expandedIndex?.takeIf { it in state.exercises.indices }?.let { return it }
        return state.exercises.indexOfFirst { !it.isFinished }.takeIf { it >= 0 } ?: 0
    }

    /** Index of the first unticked row, or null when every row is ticked. */
    fun nextSetIndex(exercise: WorkoutExerciseUiState): Int? =
        exercise.sets.indexOfFirst { !it.isCompleted }.takeIf { it >= 0 }

    /**
     * The row as it would be logged if the watch completed it now: the typed
     * values, or last session's matching set when the row is still blank.
     */
    fun effectiveSet(exercise: WorkoutExerciseUiState, setIndex: Int, weightUnit: String): SetData {
        val set = exercise.sets[setIndex]
        val mode = exercise.trackingMode
        if (!set.isBlankFor(mode)) return set
        val prev = exercise.previousSets.getOrNull(setIndex) ?: return set
        val distUnit = DistanceUnits.label(mode, weightUnit)
        return set.copy(
            weight = if (mode.usesWeight && prev.weightKg > 0) WeightUnits.formatNumber(prev.weightKg, weightUnit) else set.weight,
            reps = if (mode.usesReps) prev.reps.toString() else set.reps,
            duration = if (mode.usesDuration) prev.durationSeconds?.let { DurationFormat.format(it) } ?: set.duration else set.duration,
            distance = if (mode.usesDistance) prev.distanceMeters?.let {
                DistanceUnits.formatNumber(DistanceUnits.fromMeters(it, distUnit))
            } ?: set.distance else set.distance,
        )
    }

    fun build(state: ActiveWorkoutUiState, expandedIndex: Int?, restEndsAtMillis: Long?): WatchState {
        val index = currentIndex(state, expandedIndex)
        val nonWarmup = state.exercises.flatMap { e -> e.sets.filter { !it.isWarmup } }
        val base = WatchState(
            active = true,
            unit = state.weightUnit,
            restEndsAt = restEndsAtMillis?.takeIf { it > System.currentTimeMillis() }?.let { it / 1000 } ?: 0L,
            doneSets = nonWarmup.count { it.isCompleted },
            totalSets = nonWarmup.size,
            exerciseCount = state.exercises.size,
        )
        if (index == null) return base
        val exercise = state.exercises[index]
        val mode = exercise.trackingMode
        val next = nextSetIndex(exercise)
        val shown = effectiveSet(exercise, next ?: exercise.sets.lastIndex, state.weightUnit)
        return base.copy(
            exerciseName = exercise.exercise.name,
            exerciseIndex = index,
            setNumber = (next ?: exercise.sets.lastIndex) + 1,
            setCount = exercise.sets.size,
            mode = mode.name,
            weightText = if (mode.usesWeight) shown.weight.trim() else "",
            repsText = shown.reps,
            durationText = shown.durationSeconds?.let { DurationFormat.format(it) } ?: shown.duration,
            distanceText = shown.distance,
            distanceUnit = if (mode.usesDistance) DistanceUnits.label(mode, state.weightUnit) else "",
            canComplete = next != null && shown.isValidFor(mode),
            allSetsTicked = next == null,
        )
    }
}
