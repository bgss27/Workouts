package com.fittrack.app.data.repository

import com.fittrack.app.data.db.dao.RoutineDao
import com.fittrack.app.data.entity.Routine
import com.fittrack.app.data.entity.RoutineExercise
import com.fittrack.app.data.relation.RoutineWithExercises
import kotlinx.coroutines.flow.Flow

class RoutineRepository(private val routineDao: RoutineDao) {
    fun getAllRoutines(): Flow<List<RoutineWithExercises>> = routineDao.getAllRoutines()

    fun getPreBuiltRoutines(): Flow<List<RoutineWithExercises>> = routineDao.getPreBuiltRoutines()

    fun getRoutinesForMuscleGroup(group: String): Flow<List<RoutineWithExercises>> =
        routineDao.getRoutinesForMuscleGroup(group)

    fun getRoutineById(id: Long): Flow<RoutineWithExercises?> = routineDao.getRoutineById(id)

    fun getRoutinesByDaysPerWeek(days: Int): Flow<List<RoutineWithExercises>> =
        routineDao.getRoutinesByDaysPerWeek(days)

    fun getRoutinesByProgram(programName: String): Flow<List<RoutineWithExercises>> =
        routineDao.getRoutinesByProgram(programName)

    fun getAllProgramNames(): Flow<List<String>> = routineDao.getAllProgramNames()

    suspend fun getRoutineOnce(id: Long): RoutineWithExercises? = routineDao.getRoutineOnce(id)

    /**
     * Create ([routineId] null) or replace one of the user's own routines.
     * The name is made unique among all routines; muscle groups and the
     * default description come from [items]. Returns the routine id, or null
     * when the input is not saveable or [routineId] is a built-in routine.
     */
    suspend fun saveUserRoutine(
        routineId: Long?,
        name: String,
        description: String,
        items: List<RoutineItem>,
    ): Long? {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || items.isEmpty()) return null
        val existing = routineId?.let { routineDao.getRoutineOnce(it) }
        if (routineId != null && (existing == null || existing.routine.isPreBuilt)) return null
        val taken = routineDao.getAllNames().toMutableList()
        existing?.let { taken.remove(it.routine.name) }
        val finalName = RoutineText.uniqueName(trimmed, taken)
        val groups = items.map { it.muscleGroup }
        val finalDescription = description.trim().ifEmpty { RoutineText.defaultDescription(groups) }
        val rows = items.mapIndexed { index, item ->
            RoutineExercise(
                routineId = routineId ?: 0,
                exerciseId = item.exerciseId,
                orderIndex = index,
                suggestedSets = item.sets.coerceIn(RoutineText.MIN_SETS, RoutineText.MAX_SETS),
                suggestedReps = item.target.trim().ifEmpty { RoutineText.DEFAULT_TARGET },
                restSeconds = item.restSeconds,
            )
        }
        return if (routineId == null) {
            routineDao.insertUserRoutine(
                Routine(
                    name = finalName,
                    description = finalDescription,
                    targetMuscleGroups = RoutineText.targetGroups(groups),
                    isPreBuilt = false,
                ),
                rows,
            )
        } else {
            val ok = routineDao.replaceUserRoutine(
                routineId, finalName, finalDescription, RoutineText.targetGroups(groups), rows,
            )
            if (ok) routineId else null
        }
    }

    /**
     * Copy any routine into an editable, standalone user routine named
     * "<name> copy" (no program, no plan slot, no folder). Returns the new id.
     */
    suspend fun duplicate(routineId: Long): Long? {
        val source = routineDao.getRoutineOnce(routineId) ?: return null
        val name = RoutineText.uniqueName("${source.routine.name} copy", routineDao.getAllNames())
        return routineDao.insertUserRoutine(
            source.routine.copy(
                id = 0,
                name = name,
                isPreBuilt = false,
                daysPerWeek = 0,
                programName = null,
                dayOrder = 0,
                folder = null,
            ),
            source.exercises.sortedBy { it.orderIndex },
        )
    }

    /** Delete one of the user's own routines. Its My Plan entries go with it. */
    suspend fun deleteUserRoutine(routineId: Long): Boolean =
        routineDao.deleteUserRoutine(routineId) > 0

    suspend fun moveToFolder(routineId: Long, folder: String?) =
        routineDao.updateFolder(routineId, folder?.trim()?.takeIf { it.isNotEmpty() })

    suspend fun renameFolder(oldName: String, newName: String) =
        routineDao.renameFolder(oldName, newName.trim())

    suspend fun updateRestSeconds(routineExerciseId: Long, restSeconds: Int?) =
        routineDao.updateRestSeconds(routineExerciseId, restSeconds)
}
