package com.fittrack.app.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.fittrack.app.data.entity.Routine
import com.fittrack.app.data.entity.RoutineExercise
import com.fittrack.app.data.relation.RoutineWithExercises
import kotlinx.coroutines.flow.Flow

@Dao
interface RoutineDao {
    @Transaction
    @Query("SELECT * FROM routines ORDER BY name ASC")
    fun getAllRoutines(): Flow<List<RoutineWithExercises>>

    @Query("SELECT COUNT(*) FROM routines")
    suspend fun getCount(): Int

    /** Names of every routine, built-in and the user's own. */
    @Query("SELECT name FROM routines")
    suspend fun getAllNames(): List<String>

    /**
     * Names of the built-in routines only. The seed uses this to skip what it
     * already inserted, so a user routine (or a copy) that happens to share a
     * built-in name can never stand in for, or block, the built-in one.
     */
    @Query("SELECT name FROM routines WHERE isPreBuilt = 1")
    suspend fun getPreBuiltNames(): List<String>

    @Transaction
    @Query("SELECT * FROM routines WHERE id = :id")
    suspend fun getRoutineOnce(id: Long): RoutineWithExercises?

    @Transaction
    @Query("SELECT * FROM routines WHERE isPreBuilt = 1 ORDER BY name ASC")
    fun getPreBuiltRoutines(): Flow<List<RoutineWithExercises>>

    @Transaction
    @Query("SELECT * FROM routines WHERE targetMuscleGroups LIKE '%' || :group || '%' ORDER BY name ASC")
    fun getRoutinesForMuscleGroup(group: String): Flow<List<RoutineWithExercises>>

    @Transaction
    @Query("SELECT * FROM routines WHERE id = :id")
    fun getRoutineById(id: Long): Flow<RoutineWithExercises?>

    @Transaction
    @Query("SELECT * FROM routines WHERE daysPerWeek = :days ORDER BY programName ASC, dayOrder ASC")
    fun getRoutinesByDaysPerWeek(days: Int): Flow<List<RoutineWithExercises>>

    @Transaction
    @Query("SELECT * FROM routines WHERE programName = :programName ORDER BY dayOrder ASC")
    fun getRoutinesByProgram(programName: String): Flow<List<RoutineWithExercises>>

    @Query("SELECT DISTINCT programName FROM routines WHERE programName IS NOT NULL ORDER BY programName ASC")
    fun getAllProgramNames(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRoutine(routine: Routine): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRoutineExercises(exercises: List<RoutineExercise>)

    /** Rename / re-describe one of the user's own routines. Built-in rows are never matched. */
    @Query(
        "UPDATE routines SET name = :name, description = :description, targetMuscleGroups = :targetMuscleGroups " +
            "WHERE id = :routineId AND isPreBuilt = 0"
    )
    suspend fun updateUserRoutine(routineId: Long, name: String, description: String, targetMuscleGroups: String): Int

    @Query("DELETE FROM routine_exercises WHERE routineId = :routineId")
    suspend fun deleteExercisesOf(routineId: Long)

    /** Insert a user routine with its exercises in one go; returns the new id. */
    @Transaction
    suspend fun insertUserRoutine(routine: Routine, exercises: List<RoutineExercise>): Long {
        val id = insertRoutine(routine.copy(id = 0, isPreBuilt = false))
        insertRoutineExercises(exercises.map { it.copy(id = 0, routineId = id) })
        return id
    }

    /**
     * Replace the name, description and exercise list of a user routine.
     * Returns false (and changes nothing) when [routineId] is a built-in row.
     */
    @Transaction
    suspend fun replaceUserRoutine(
        routineId: Long,
        name: String,
        description: String,
        targetMuscleGroups: String,
        exercises: List<RoutineExercise>,
    ): Boolean {
        if (updateUserRoutine(routineId, name, description, targetMuscleGroups) == 0) return false
        deleteExercisesOf(routineId)
        insertRoutineExercises(exercises.map { it.copy(id = 0, routineId = routineId) })
        return true
    }

    /** Only the user's own routines can be deleted; plan entries and exercises cascade. */
    @Query("DELETE FROM routines WHERE id = :routineId AND isPreBuilt = 0")
    suspend fun deleteUserRoutine(routineId: Long): Int

    @Query("UPDATE routines SET folder = :folder WHERE id = :routineId")
    suspend fun updateFolder(routineId: Long, folder: String?)

    @Query("UPDATE routines SET folder = :newName WHERE folder = :oldName")
    suspend fun renameFolder(oldName: String, newName: String)

    @Query("UPDATE routine_exercises SET restSeconds = :restSeconds WHERE id = :routineExerciseId")
    suspend fun updateRestSeconds(routineExerciseId: Long, restSeconds: Int?)
}
