package com.fittrack.app.data.importer

import com.fittrack.app.data.entity.SetType
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Unit a weight in the file is expressed in. */
enum class ImportWeightUnit { KG, LBS }

/** One set row from the file, not yet tied to a catalog exercise. */
data class ImportedSet(
    val setType: SetType,
    /** As written in the file; converted with [weightUnit] (or the user's choice when null). */
    val weight: Double,
    /** Null when the file doesn't say, i.e. the preview has to ask. */
    val weightUnit: ImportWeightUnit?,
    val reps: Int,
    val durationSeconds: Int?,
    /** As written in the file. */
    val distance: Double?,
    /**
     * Metres per file unit, or null when the file doesn't say (Strong's bare
     * "Distance" column). Then it follows the weight unit the set resolves to:
     * kilometres with kg, miles with lbs.
     */
    val distanceToMeters: Double?,
    val rpe: Int?,
) {
    /** True when a unit has to come from the user's kg / lbs choice. */
    val unitAmbiguous: Boolean
        get() = weightUnit == null && (weight > 0 || (distance != null && distanceToMeters == null))

    fun weightKg(ambiguousUnit: ImportWeightUnit): Double =
        if ((weightUnit ?: ambiguousUnit) == ImportWeightUnit.LBS) weight * 0.45359237 else weight

    fun distanceMeters(ambiguousUnit: ImportWeightUnit): Double? {
        val value = distance ?: return null
        val factor = distanceToMeters
            ?: if ((weightUnit ?: ambiguousUnit) == ImportWeightUnit.LBS) 1609.344 else 1000.0
        return value * factor
    }
}

data class ImportedExercise(
    val name: String,
    val superset: String?,
    val sets: List<ImportedSet>,
)

data class ImportedWorkout(
    val startMillis: Long,
    val endMillis: Long,
    val name: String?,
    val notes: String?,
    val exercises: List<ImportedExercise>,
) {
    val setCount: Int get() = exercises.sumOf { it.sets.size }
}

data class ParsedCsv(
    /** "Strong", "Hevy", "FitTrack" or "CSV". */
    val source: String,
    val workouts: List<ImportedWorkout>,
) {
    /** True when at least one set has a weight or distance whose unit the file doesn't state. */
    val weightUnitAmbiguous: Boolean
        get() = workouts.any { w -> w.exercises.any { e -> e.sets.any { it.unitAmbiguous } } }
}

class CsvImportException(message: String) : Exception(message)

/**
 * Header-driven reader for workout exports (Strong, Hevy, FitTrack's own, or
 * anything with the same kind of columns). UI-free and Android-free so it can
 * run in a plain JVM test.
 */
object WorkoutCsvParser {
    private const val NOT_A_WORKOUT_FILE = "This file doesn't look like a workout export"

    private val START = setOf("date", "start_time", "start time")
    private val END = setOf("end_time", "end time")
    private val WORKOUT_DURATION = setOf("duration", "workout duration", "duration (min)")
    private val WORKOUT_NAME = setOf("workout name", "title")
    private val WORKOUT_NOTES = setOf("workout notes", "description")
    private val EXERCISE = setOf("exercise name", "exercise_title", "exercise")
    private val SET_ORDER = setOf("set order", "set_index", "set")
    private val SET_TYPE = setOf("set_type", "set type")
    private val WARMUP = setOf("warmup")
    private val WEIGHT = setOf("weight", "weight_kg", "weight (kg)", "weight_lbs", "weight (lbs)")
    private val WEIGHT_UNIT = setOf("weight unit")
    private val REPS = setOf("reps")
    private val RPE = setOf("rpe")
    private val DISTANCE = setOf("distance", "distance_km", "distance_miles", "distance (m)")
    private val DISTANCE_UNIT = setOf("distance unit")
    private val SECONDS = setOf("seconds", "duration_seconds", "duration (s)")
    private val SUPERSET = setOf("superset", "superset_id")

    private val DATE_TIME_FORMATS = listOf(
        "yyyy-MM-dd HH:mm:ss",
        "yyyy-MM-dd HH:mm",
        "d MMM yyyy, HH:mm",
    ).map { DateTimeFormatter.ofPattern(it, Locale.ENGLISH) }

    fun parse(text: String, zone: ZoneId = ZoneId.systemDefault()): ParsedCsv {
        val rows = CsvTable.parse(text)
        if (rows.size < 2) throw CsvImportException(NOT_A_WORKOUT_FILE)
        val header = rows.first().map { it.trim().trim('"').lowercase(Locale.ROOT) }
        fun col(names: Set<String>): Int = header.indexOfFirst { it in names }

        val startCol = col(START)
        val exerciseCol = col(EXERCISE)
        if (startCol < 0 || exerciseCol < 0) throw CsvImportException(NOT_A_WORKOUT_FILE)

        val source = when {
            "exercise_title" in header -> "Hevy"
            "workout name" in header && "set order" in header -> "Strong"
            "muscle group" in header && ("set type" in header || "warmup" in header) -> "FitTrack"
            else -> "CSV"
        }
        val isFitTrack = source == "FitTrack"

        val endCol = col(END)
        val durationCol = col(WORKOUT_DURATION)
        val nameCol = col(WORKOUT_NAME)
        val notesCol = col(WORKOUT_NOTES).takeIf { it >= 0 } ?: if (isFitTrack) header.indexOf("notes") else -1
        val setOrderCol = col(SET_ORDER)
        val setTypeCol = col(SET_TYPE)
        val warmupCol = col(WARMUP)
        val weightCol = col(WEIGHT)
        val weightUnitCol = col(WEIGHT_UNIT)
        val repsCol = col(REPS)
        val rpeCol = col(RPE)
        val distanceCol = col(DISTANCE)
        val distanceUnitCol = col(DISTANCE_UNIT)
        val secondsCol = col(SECONDS)
        val supersetCol = col(SUPERSET)

        val weightHeader = header.getOrNull(weightCol).orEmpty()
        val headerWeightUnit = when {
            "kg" in weightHeader -> ImportWeightUnit.KG
            "lbs" in weightHeader -> ImportWeightUnit.LBS
            else -> null
        }
        val distanceHeader = header.getOrNull(distanceCol).orEmpty()
        // A bare "distance" header (Strong) states no unit: null = follows kg / lbs.
        val headerDistanceFactor: Double? = when {
            distanceHeader.endsWith("_km") -> 1000.0
            distanceHeader.endsWith("_miles") -> 1609.344
            distanceHeader.endsWith("(m)") -> 1.0
            else -> null
        }
        val durationHeader = header.getOrNull(durationCol).orEmpty()
        val durationInMinutes = isFitTrack || "min" in durationHeader

        // Workouts keyed by (start, name) in first-appearance order.
        class ExerciseAcc(val name: String, val superset: String?) { val sets = ArrayList<ImportedSet>() }
        class WorkoutAcc(val start: Long, val name: String?) {
            var end: Long? = null
            var notes: String? = null
            val exercises = LinkedHashMap<String, ExerciseAcc>()
        }
        val workouts = LinkedHashMap<Pair<Long, String?>, WorkoutAcc>()

        for (row in rows.drop(1)) {
            fun cell(i: Int): String = if (i in row.indices) row[i].trim() else ""
            val exerciseName = cell(exerciseCol)
            val start = parseDateTime(cell(startCol), zone)
            if (exerciseName.isEmpty() || start == null) continue

            val reps = cell(repsCol).toDoubleOrNull()?.roundToInt()?.coerceAtLeast(0) ?: 0
            val seconds = cell(secondsCol).toDoubleOrNull()?.roundToInt()?.takeIf { it > 0 }
            val distance = cell(distanceCol).toDoubleOrNull()?.takeIf { it > 0 }
            val distanceFactor: Double? = when (cell(distanceUnitCol).lowercase(Locale.ROOT)) {
                "km" -> 1000.0
                "mi", "mile", "miles" -> 1609.344
                "yd", "yard", "yards" -> 0.9144
                "m" -> 1.0
                else -> headerDistanceFactor
            }
            // Rest-timer and note rows carry no work.
            if (reps <= 0 && seconds == null && distance == null) continue

            val workoutName = cell(nameCol).ifEmpty { null }
            val workout = workouts.getOrPut(start to workoutName) { WorkoutAcc(start, workoutName) }
            if (workout.end == null) {
                workout.end = parseDateTime(cell(endCol), zone)
                    ?: parseDuration(cell(durationCol), durationInMinutes)?.let { start + it * 1000L }
            }
            if (workout.notes == null) workout.notes = cell(notesCol).ifEmpty { null }

            val weight = cell(weightCol).toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
            val weightUnit = when (cell(weightUnitCol).lowercase(Locale.ROOT)) {
                "kg", "kgs" -> ImportWeightUnit.KG
                "lb", "lbs" -> ImportWeightUnit.LBS
                else -> headerWeightUnit
            }
            val setType = parseSetType(cell(setTypeCol), cell(warmupCol), cell(setOrderCol))
            val rpe = cell(rpeCol).toDoubleOrNull()?.roundToInt()?.takeIf { it in 6..10 }

            val superset = cell(supersetCol).ifEmpty { null }
            workout.exercises.getOrPut(exerciseName) { ExerciseAcc(exerciseName, superset) }.sets.add(
                ImportedSet(
                    setType = setType,
                    weight = weight,
                    weightUnit = weightUnit,
                    reps = reps,
                    durationSeconds = seconds,
                    distance = distance,
                    distanceToMeters = distanceFactor,
                    rpe = rpe,
                )
            )
        }

        val result = workouts.values.map { w ->
            ImportedWorkout(
                startMillis = w.start,
                endMillis = (w.end ?: (w.start + 3_600_000L)).coerceAtLeast(w.start + 60_000L),
                name = w.name,
                notes = w.notes,
                exercises = w.exercises.values.map { ImportedExercise(it.name, it.superset, it.sets) },
            )
        }.sortedBy { it.startMillis }
        if (result.isEmpty()) throw CsvImportException("No workouts with sets were found in this file")
        return ParsedCsv(source, result)
    }

    internal fun parseDateTime(raw: String, zone: ZoneId): Long? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        for (format in DATE_TIME_FORMATS) {
            runCatching { LocalDateTime.parse(text, format) }.getOrNull()?.let {
                return it.atZone(zone).toInstant().toEpochMilli()
            }
        }
        runCatching { OffsetDateTime.parse(text) }.getOrNull()?.let { return it.toInstant().toEpochMilli() }
        runCatching { Instant.parse(text) }.getOrNull()?.let { return it.toEpochMilli() }
        runCatching { LocalDateTime.parse(text) }.getOrNull()?.let { return it.atZone(zone).toInstant().toEpochMilli() }
        runCatching { LocalDate.parse(text) }.getOrNull()?.let {
            return it.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        }
        return null
    }

    /** Seconds. "1h 5m", "45m", "30s", or a plain number (minutes when [plainIsMinutes]). */
    internal fun parseDuration(raw: String, plainIsMinutes: Boolean): Long? {
        val text = raw.trim().lowercase(Locale.ROOT)
        if (text.isEmpty()) return null
        text.toDoubleOrNull()?.let { n ->
            val seconds = if (plainIsMinutes) n * 60 else n
            return seconds.toLong().takeIf { it > 0 }
        }
        var total = 0L
        var matched = false
        Regex("""(\d+(?:\.\d+)?)\s*(h|m|s)""").findAll(text).forEach { m ->
            val n = m.groupValues[1].toDouble()
            total += when (m.groupValues[2]) {
                "h" -> (n * 3600).toLong()
                "m" -> (n * 60).toLong()
                else -> n.toLong()
            }
            matched = true
        }
        return total.takeIf { matched && it > 0 }
    }

    private fun parseSetType(typeCell: String, warmupCell: String, setOrderCell: String): SetType {
        when (typeCell.lowercase(Locale.ROOT).replace("_", "").replace(" ", "")) {
            "warmup", "warm-up" -> return SetType.WARMUP
            "dropset", "drop" -> return SetType.DROPSET
            "failure" -> return SetType.FAILURE
            "normal", "working" -> return SetType.WORKING
        }
        if (warmupCell.equals("true", ignoreCase = true) || warmupCell == "1") return SetType.WARMUP
        return when (setOrderCell.uppercase(Locale.ROOT)) {
            "W" -> SetType.WARMUP
            "D" -> SetType.DROPSET
            "F" -> SetType.FAILURE
            else -> SetType.WORKING
        }
    }
}
