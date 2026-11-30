package com.fittrack.app.watch.protocol

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Wire format between the phone app and the Wear OS companion. Pure Kotlin
 * with no Android imports: this directory is compiled into BOTH the `:app`
 * and the `:wear` module (see wear/build.gradle.kts), so the two sides can
 * never drift apart.
 *
 * The watch is a remote for the phone's active workout. State flows phone →
 * watch as one latest-wins data item; commands flow watch → phone as messages.
 */
object WatchPaths {
    /** DataItem holding the encoded [WatchState]. */
    const val STATE = "/fittrack/workout_state"

    /** Message path for an encoded [WatchCommand]. */
    const val COMMAND = "/fittrack/command"
}

data class WatchState(
    /** A workout screen is open on the phone. */
    val active: Boolean = false,
    val exerciseName: String = "",
    /** 1-based position of the next unticked set in the current exercise, and its row count. */
    val setNumber: Int = 0,
    val setCount: Int = 0,
    /** TrackingMode name: WEIGHT_REPS, DURATION, WEIGHT_DURATION, DISTANCE_DURATION, WEIGHT_DISTANCE. */
    val mode: String = "WEIGHT_REPS",
    /** As shown on the phone; "" for bodyweight. */
    val weightText: String = "",
    val repsText: String = "",
    val durationText: String = "",
    val distanceText: String = "",
    val unit: String = "kg",
    /** Distance unit label for the mode ("km", "mi", "m", "yd"). */
    val distanceUnit: String = "",
    /** The next set can be ticked as filled (or filled from last session). */
    val canComplete: Boolean = false,
    /** Every row of the current exercise is already ticked. */
    val allSetsTicked: Boolean = false,
    /** Epoch seconds the rest ends, 0 when not resting. */
    val restEndsAt: Long = 0,
    /** Whole workout, non-warm-up sets. */
    val doneSets: Int = 0,
    val totalSets: Int = 0,
    val exerciseIndex: Int = 0,
    val exerciseCount: Int = 0,
) {
    /** "80 kg × 8", "BW × 10", "1:00", "40 kg × 1:00", "5.2 km · 28:10", "40 kg × 30 m". */
    fun valuesText(): String {
        val weight = if (weightText.isBlank()) "BW" else "$weightText $unit"
        val distance = "$distanceText $distanceUnit".trim()
        return when (mode) {
            "DURATION" -> durationText
            "WEIGHT_DURATION" -> "$weight × $durationText"
            "DISTANCE_DURATION" -> "$distance · $durationText"
            "WEIGHT_DISTANCE" -> "$weight × $distance"
            else -> "$weight × $repsText"
        }
    }

    fun encode(): ByteArray = listOf(
        "v" to "1",
        "active" to active.toString(),
        "exerciseName" to exerciseName,
        "setNumber" to setNumber.toString(),
        "setCount" to setCount.toString(),
        "mode" to mode,
        "weightText" to weightText,
        "repsText" to repsText,
        "durationText" to durationText,
        "distanceText" to distanceText,
        "unit" to unit,
        "distanceUnit" to distanceUnit,
        "canComplete" to canComplete.toString(),
        "allSetsTicked" to allSetsTicked.toString(),
        "restEndsAt" to restEndsAt.toString(),
        "doneSets" to doneSets.toString(),
        "totalSets" to totalSets.toString(),
        "exerciseIndex" to exerciseIndex.toString(),
        "exerciseCount" to exerciseCount.toString(),
    ).joinToString("\n") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }.toByteArray(Charsets.UTF_8)

    companion object {
        val INACTIVE = WatchState()

        /** Tolerant: unknown keys are ignored, missing ones keep their defaults. */
        fun decode(bytes: ByteArray?): WatchState {
            if (bytes == null || bytes.isEmpty()) return INACTIVE
            val map = HashMap<String, String>()
            for (line in String(bytes, Charsets.UTF_8).split('\n')) {
                val i = line.indexOf('=')
                if (i <= 0) continue
                map[line.substring(0, i)] = runCatching { URLDecoder.decode(line.substring(i + 1), "UTF-8") }.getOrDefault("")
            }
            fun s(k: String) = map[k].orEmpty()
            fun i(k: String) = map[k]?.toIntOrNull() ?: 0
            fun b(k: String) = map[k] == "true"
            return WatchState(
                active = b("active"),
                exerciseName = s("exerciseName"),
                setNumber = i("setNumber"),
                setCount = i("setCount"),
                mode = s("mode").ifEmpty { "WEIGHT_REPS" },
                weightText = s("weightText"),
                repsText = s("repsText"),
                durationText = s("durationText"),
                distanceText = s("distanceText"),
                unit = s("unit").ifEmpty { "kg" },
                distanceUnit = s("distanceUnit"),
                canComplete = b("canComplete"),
                allSetsTicked = b("allSetsTicked"),
                restEndsAt = map["restEndsAt"]?.toLongOrNull() ?: 0L,
                doneSets = i("doneSets"),
                totalSets = i("totalSets"),
                exerciseIndex = i("exerciseIndex"),
                exerciseCount = i("exerciseCount"),
            )
        }
    }
}

/** What the watch can ask the phone to do. */
sealed class WatchCommand {
    /** Tick the next set of the current exercise, exactly like tapping its check on the phone. */
    data object CompleteSet : WatchCommand()
    data object SkipRest : WatchCommand()
    data class AdjustRest(val deltaSeconds: Int) : WatchCommand()
    data object NextExercise : WatchCommand()
    data object PreviousExercise : WatchCommand()

    fun encode(): ByteArray = when (this) {
        CompleteSet -> "completeSet"
        SkipRest -> "skipRest"
        is AdjustRest -> "adjustRest:$deltaSeconds"
        NextExercise -> "nextExercise"
        PreviousExercise -> "previousExercise"
    }.toByteArray(Charsets.UTF_8)

    companion object {
        fun decode(bytes: ByteArray?): WatchCommand? {
            val text = bytes?.let { String(it, Charsets.UTF_8) } ?: return null
            return when {
                text == "completeSet" -> CompleteSet
                text == "skipRest" -> SkipRest
                text == "nextExercise" -> NextExercise
                text == "previousExercise" -> PreviousExercise
                text.startsWith("adjustRest:") -> text.substringAfter(':').toIntOrNull()?.let { AdjustRest(it) }
                else -> null
            }
        }
    }
}
