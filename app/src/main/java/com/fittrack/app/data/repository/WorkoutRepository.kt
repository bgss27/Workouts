package com.fittrack.app.data.repository

import com.fittrack.app.data.db.dao.ExerciseSetRow
import com.fittrack.app.data.db.dao.WorkoutDao
import com.fittrack.app.data.db.dao.WorkoutSetDao
import com.fittrack.app.data.entity.Workout
import com.fittrack.app.data.entity.WorkoutExercise
import com.fittrack.app.data.entity.SetType
import com.fittrack.app.data.entity.WorkoutSet
import com.fittrack.app.data.relation.WorkoutWithExercises
import kotlinx.coroutines.flow.Flow

class WorkoutRepository(
    private val workoutDao: WorkoutDao,
    private val workoutSetDao: WorkoutSetDao
) {
    fun getAllWorkouts(): Flow<List<WorkoutWithExercises>> = workoutDao.getAllWorkouts()

    fun getWorkoutsInRange(startTime: Long, endTime: Long): Flow<List<WorkoutWithExercises>> =
        workoutDao.getWorkoutsInRange(startTime, endTime)

    fun getLatestWorkout(): Flow<WorkoutWithExercises?> = workoutDao.getLatestWorkout()

    fun getWorkoutById(id: Long): Flow<WorkoutWithExercises?> = workoutDao.getWorkoutById(id)

    fun getCompletedWorkoutCount(): Flow<Int> = workoutDao.getCompletedWorkoutCount()

    fun getCompletedWorkoutCountSince(sinceMs: Long): Flow<Int> =
        workoutDao.getCompletedWorkoutCountSince(sinceMs)

    fun getTotalVolumeKg(): Flow<Double> = workoutDao.getTotalVolumeKg()

    suspend fun getActiveWorkout(): Workout? = workoutDao.getActiveWorkout()

    /** Start times (epoch ms) of every finished workout. */
    suspend fun getCompletedStartTimes(): List<Long> = workoutDao.getCompletedStartTimes()

    /**
     * Start a new workout. Any previously-orphaned in-progress workouts
     * (rows with endTime = null left by a force-quit / system-back exit) are
     * cleaned up first so they don't accumulate.
     */
    suspend fun startWorkout(): Long {
        workoutDao.deleteStaleActiveWorkouts()
        return workoutDao.insert(Workout())
    }

    suspend fun finishWorkout(workoutId: Long, notes: String? = null) {
        // Target by id directly. The previous implementation looked up the
        // "active" workout and silently no-op'd if a stale row had the same
        // endTime IS NULL state — that's the cause of the missing-count bug.
        workoutDao.finishWorkoutById(workoutId, System.currentTimeMillis(), notes)
    }

    /**
     * Insert a workout that was completed in the past (manually logged after
     * the fact, e.g. the user trained without opening the app). [startTime]
     * and [endTime] are explicit epoch millis. Returns the new workout id so
     * the caller can attach exercises + sets.
     */
    suspend fun insertPastWorkout(
        startTime: Long,
        endTime: Long,
        notes: String? = null,
    ): Long = workoutDao.insert(
        Workout(startTime = startTime, endTime = endTime, notes = notes)
    )

    suspend fun deleteWorkout(id: Long) = workoutDao.delete(id)

    suspend fun addExerciseToWorkout(workoutId: Long, exerciseId: Long, orderIndex: Int): Long =
        workoutSetDao.insertWorkoutExercise(
            WorkoutExercise(workoutId = workoutId, exerciseId = exerciseId, orderIndex = orderIndex)
        )

    suspend fun addSet(
        workoutExerciseId: Long,
        setNumber: Int,
        reps: Int,
        weightKg: Double,
        isWarmup: Boolean = false,
        rpe: Int? = null,
        setType: SetType = if (isWarmup) SetType.WARMUP else SetType.WORKING,
        durationSeconds: Int? = null,
        distanceMeters: Double? = null,
    ): Long =
        workoutSetDao.insertSet(
            WorkoutSet(
                workoutExerciseId = workoutExerciseId,
                setNumber = setNumber,
                reps = reps,
                weightKg = weightKg,
                isWarmup = setType == SetType.WARMUP,
                rpe = rpe,
                setType = setType,
                durationSeconds = durationSeconds,
                distanceMeters = distanceMeters,
            )
        )

    /** Last completed session's non-warm-up sets for an exercise, in order. */
    suspend fun getLastSessionSets(exerciseId: Long): List<WorkoutSet> =
        workoutSetDao.getLastSessionSets(exerciseId)

    suspend fun updateSet(set: WorkoutSet) = workoutSetDao.updateSet(set)

    suspend fun deleteSet(setId: Long) = workoutSetDao.deleteSet(setId)

    suspend fun removeExerciseFromWorkout(workoutExerciseId: Long) =
        workoutSetDao.deleteWorkoutExercise(workoutExerciseId)

    suspend fun updateSupersetGroup(workoutExerciseId: Long, groupId: Long?) =
        workoutSetDao.updateSupersetGroup(workoutExerciseId, groupId)

    fun getSetsForExerciseInRange(exerciseId: Long, startTime: Long, endTime: Long): Flow<List<WorkoutSet>> =
        workoutSetDao.getSetsForExerciseInRange(exerciseId, startTime, endTime)

    fun getAllSetsForExercise(exerciseId: Long): Flow<List<WorkoutSet>> =
        workoutSetDao.getAllSetsForExercise(exerciseId)

    /** Every working set of every completed workout, grouped by exercise id. */
    suspend fun getWorkingSetsByExercise(): Map<Long, List<ExerciseSetRow>> =
        workoutSetDao.getAllWorkingSetRows().groupBy { it.exerciseId }

    /** Non-warm-up sets of completed workouts since [sinceMs], every tracking mode. */
    suspend fun getNonWarmupSetRowsSince(sinceMs: Long): List<ExerciseSetRow> =
        workoutSetDao.getNonWarmupSetRowsSince(sinceMs)

    fun getSetRowsForExercise(exerciseId: Long): Flow<List<ExerciseSetRow>> =
        workoutSetDao.getSetRowsForExercise(exerciseId)

    fun getSetRowsForExerciseInRange(exerciseId: Long, startTime: Long, endTime: Long): Flow<List<ExerciseSetRow>> =
        workoutSetDao.getSetRowsForExerciseInRange(exerciseId, startTime, endTime)

    fun getPersonalBest(exerciseId: Long): Flow<WorkoutSet?> =
        workoutSetDao.getPersonalBest(exerciseId)

    fun getWorkoutExercises(workoutId: Long): Flow<List<WorkoutExercise>> =
        workoutSetDao.getWorkoutExercises(workoutId)

    fun getSetsForWorkoutExercise(workoutExerciseId: Long): Flow<List<WorkoutSet>> =
        workoutSetDao.getSetsForWorkoutExercise(workoutExerciseId)
}
