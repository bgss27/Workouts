package com.fittrack.app.domain

import com.fittrack.app.data.DistanceUnits
import com.fittrack.app.data.repository.ExerciseRepository
import com.fittrack.app.data.repository.RoutineItem
import com.fittrack.app.data.repository.RoutineRepository
import com.fittrack.app.data.repository.RoutineText
import com.fittrack.app.data.repository.WorkoutRepository
import kotlinx.coroutines.flow.first
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Turns a logged workout into one of the user's own routines ("Save as
 * routine"), and lists its exercises for "Repeat".
 */
class RoutineFromWorkout(
    private val workoutRepository: WorkoutRepository,
    private val exerciseRepository: ExerciseRepository,
    private val routineRepository: RoutineRepository,
) {
    /** "Workout on 6 Dec": the name offered in the Save as routine dialog. */
    suspend fun defaultName(workoutId: Long): String {
        val start = workoutRepository.getWorkoutById(workoutId).first()?.workout?.startTime
            ?: System.currentTimeMillis()
        return "Workout on " + SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(start))
    }

    /** Exercise ids of the workout in the order they were done. */
    suspend fun exerciseIds(workoutId: Long): List<Long> =
        workoutRepository.getWorkoutById(workoutId).first()
            ?.exercises?.sortedBy { it.orderIndex }?.map { it.exerciseId }
            .orEmpty()

    /**
     * Save the workout's exercises as a user routine. Each exercise keeps its
     * order; sets = working sets logged (at least 1); the target is what was
     * logged ("8", "8-10", seconds for timed work, the distance for carries
     * and cardio). Returns the new routine id, or null if nothing could be saved.
     */
    suspend fun save(workoutId: Long, name: String, weightUnit: String): Long? {
        val workout = workoutRepository.getWorkoutById(workoutId).first() ?: return null
        val items = workout.exercises.sortedBy { it.orderIndex }.mapNotNull { we ->
            val exercise = exerciseRepository.getById(we.exerciseId) ?: return@mapNotNull null
            val working = workoutRepository.getSetsForWorkoutExercise(we.id).first().filter { !it.isWarmup }
            val mode = exercise.trackingMode
            val target = when {
                mode.usesReps -> RoutineText.repsTarget(working.map { it.reps })
                mode.usesDistance -> working.firstNotNullOfOrNull { it.distanceMeters?.takeIf { m -> m > 0 } }
                    ?.let { DistanceUnits.format(it, DistanceUnits.label(mode, weightUnit)) }
                    ?: RoutineText.repsTarget(working.mapNotNull { it.durationSeconds })
                else -> RoutineText.repsTarget(working.mapNotNull { it.durationSeconds })
            }
            RoutineItem(
                exerciseId = exercise.id,
                muscleGroup = exercise.muscleGroup,
                sets = working.size.coerceIn(RoutineText.MIN_SETS, RoutineText.MAX_SETS),
                target = target,
            )
        }
        return routineRepository.saveUserRoutine(null, name, "", items)
    }
}
