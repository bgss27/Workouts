package com.fittrack.app.data.importer

import androidx.room.withTransaction
import com.fittrack.app.data.db.FitTrackDatabase
import com.fittrack.app.data.entity.Equipment
import com.fittrack.app.data.entity.Exercise
import com.fittrack.app.data.entity.MuscleGroup
import com.fittrack.app.data.entity.SetType
import com.fittrack.app.data.entity.TrackingMode
import com.fittrack.app.data.entity.Workout
import com.fittrack.app.data.entity.WorkoutExercise
import com.fittrack.app.data.entity.WorkoutSet
import kotlinx.coroutines.flow.first
import java.util.Locale

/** What an import would do, shown to the user before anything is written. */
data class ImportPlan(
    val source: String,
    /** Workouts that will be written (duplicates already removed). */
    val workouts: List<ImportedWorkout>,
    val duplicateCount: Int,
    /** File exercise name → catalog row it maps to. */
    val matched: Map<String, Exercise>,
    /** File exercise name → custom exercise that will be created for it. */
    val toCreate: Map<String, Exercise>,
    val weightUnitAmbiguous: Boolean,
) {
    val workoutCount: Int get() = workouts.size
    val setCount: Int get() = workouts.sumOf { it.setCount }
    val firstStartMillis: Long? get() = workouts.minOfOrNull { it.startMillis }
    val lastStartMillis: Long? get() = workouts.maxOfOrNull { it.startMillis }
}

/**
 * Turns a parsed export into rows: matches exercise names to the catalog,
 * creates custom exercises for the rest, skips workouts already in history
 * and writes everything in one transaction.
 */
class WorkoutCsvImporter(private val database: FitTrackDatabase) {

    fun parse(text: String): ParsedCsv = WorkoutCsvParser.parse(text)

    suspend fun plan(parsed: ParsedCsv): ImportPlan {
        val catalog = database.exerciseDao().getAllExercises().first()
        val existingMinutes = database.workoutDao().getCompletedStartTimes().map { it / MINUTE }.toHashSet()

        val fresh = parsed.workouts.filter { it.startMillis / MINUTE !in existingMinutes }
        val matcher = ExerciseMatcher(catalog)
        val matched = LinkedHashMap<String, Exercise>()
        val toCreate = LinkedHashMap<String, Exercise>()
        for (workout in fresh) {
            for (exercise in workout.exercises) {
                if (exercise.name in matched) continue
                val hit = matcher.match(exercise.name)
                if (hit != null) {
                    matched[exercise.name] = hit
                    toCreate.remove(exercise.name)
                } else {
                    // Rows from every workout decide the tracking mode of a new exercise.
                    val rows = fresh.flatMap { w -> w.exercises.filter { it.name == exercise.name }.flatMap { it.sets } }
                    toCreate.getOrPut(exercise.name) { ExerciseMatcher.newCustom(exercise.name, rows) }
                }
            }
        }
        return ImportPlan(
            source = parsed.source,
            workouts = fresh,
            duplicateCount = parsed.workouts.size - fresh.size,
            matched = matched,
            toCreate = toCreate,
            weightUnitAmbiguous = ParsedCsv(parsed.source, fresh).weightUnitAmbiguous,
        )
    }

    /**
     * Write [plan]. [ambiguousUnit] is the units the file was exported in, used
     * for weights (kg / lbs) and distances (km / miles) the file doesn't label. Returns the number of workouts written. All-or-nothing.
     */
    suspend fun commit(plan: ImportPlan, ambiguousUnit: ImportWeightUnit): Int = database.withTransaction {
        val exerciseDao = database.exerciseDao()
        val workoutDao = database.workoutDao()
        val setDao = database.workoutSetDao()

        val ids = HashMap<String, Long>()
        plan.matched.forEach { (name, exercise) -> ids[name] = exercise.id }
        plan.toCreate.forEach { (name, exercise) -> ids[name] = exerciseDao.insert(exercise) }

        for (workout in plan.workouts) {
            val workoutId = workoutDao.insert(
                Workout(startTime = workout.startMillis, endTime = workout.endMillis, notes = workout.notes)
            )
            val supersetGroups = HashMap<String, Long>()
            workout.exercises.forEachIndexed { index, exercise ->
                val exerciseId = ids[exercise.name] ?: return@forEachIndexed
                val workoutExerciseId = setDao.insertWorkoutExercise(
                    WorkoutExercise(workoutId = workoutId, exerciseId = exerciseId, orderIndex = index)
                )
                exercise.superset?.let { key ->
                    // Group id is the first member's row id, as the live workout does it.
                    val group = supersetGroups.getOrPut(key) { workoutExerciseId }
                    setDao.updateSupersetGroup(workoutExerciseId, group)
                }
                var number = 0
                val rows = exercise.sets.map { set ->
                    val warmup = set.setType == SetType.WARMUP
                    if (!warmup) number++
                    WorkoutSet(
                        workoutExerciseId = workoutExerciseId,
                        setNumber = if (warmup) 0 else number,
                        reps = set.reps,
                        weightKg = set.weightKg(ambiguousUnit),
                        isWarmup = warmup,
                        rpe = set.rpe,
                        setType = set.setType,
                        durationSeconds = set.durationSeconds,
                        distanceMeters = set.distanceMeters(ambiguousUnit),
                    )
                }
                setDao.insertSets(rows)
            }
        }
        plan.workouts.size
    }

    private companion object {
        const val MINUTE = 60_000L
    }
}

/** Name matching between a file's exercise names and the catalog (spec §A). */
class ExerciseMatcher(catalog: List<Exercise>) {
    private val byLower = catalog.associateBy { it.name.lowercase(Locale.ROOT) }
    private val byNormal = HashMap<String, Exercise>().apply {
        // Built-in rows win over custom ones with the same normalised name.
        catalog.sortedBy { it.isCustom }.forEach { putIfAbsent(normalize(it.name), it) }
    }

    fun match(name: String): Exercise? {
        byLower[name.trim().lowercase(Locale.ROOT)]?.let { return it }
        byNormal[normalize(name)]?.let { return it }
        val parts = PARENS.matchEntire(name.trim()) ?: return null
        val base = parts.groupValues[1].trim()
        val qualifier = parts.groupValues[2].trim()
        return byNormal[normalize("$qualifier $base")] ?: byNormal[normalize(base)]
    }

    companion object {
        private val PARENS = Regex("""^(.*?)\s*\(([^)]*)\)\s*$""")

        fun normalize(name: String): String =
            name.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

        /** A custom exercise for a name the catalog doesn't have. */
        fun newCustom(name: String, rows: List<ImportedSet>): Exercise {
            val qualifier = PARENS.matchEntire(name.trim())?.groupValues?.get(2)?.lowercase(Locale.ROOT).orEmpty()
            val equipment = when {
                "barbell" in qualifier -> Equipment.BARBELL
                "dumbbell" in qualifier -> Equipment.DUMBBELL
                "kettlebell" in qualifier -> Equipment.KETTLEBELL
                "machine" in qualifier || "cable" in qualifier || "smith" in qualifier -> Equipment.MACHINE
                "band" in qualifier -> Equipment.BAND
                "bodyweight" in qualifier || "assisted" in qualifier -> Equipment.BODYWEIGHT
                else -> Equipment.OTHER
            }
            val mode = when {
                rows.any { it.reps > 0 } -> TrackingMode.WEIGHT_REPS
                rows.any { it.distance != null } -> TrackingMode.DISTANCE_DURATION
                rows.any { it.durationSeconds != null && it.weight > 0 } -> TrackingMode.WEIGHT_DURATION
                else -> TrackingMode.DURATION
            }
            return Exercise(
                name = name.trim(),
                muscleGroup = MuscleGroup.FULL_BODY,
                isCustom = true,
                equipment = equipment,
                trackingMode = mode,
            )
        }
    }
}
