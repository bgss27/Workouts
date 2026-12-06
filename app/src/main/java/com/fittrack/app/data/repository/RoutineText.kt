package com.fittrack.app.data.repository

import com.fittrack.app.data.entity.MuscleGroup

/** One exercise of a routine being created or edited. */
data class RoutineItem(
    val exerciseId: Long,
    val muscleGroup: MuscleGroup,
    val sets: Int = RoutineText.DEFAULT_SETS,
    val target: String = RoutineText.DEFAULT_TARGET,
    val restSeconds: Int? = null,
)

/** Wording and naming rules for the user's own routines. Pure, no Android. */
object RoutineText {
    const val MIN_SETS = 1
    const val MAX_SETS = 10
    const val DEFAULT_SETS = 3
    const val DEFAULT_TARGET = "8-12"
    /** Seconds offered for a timed exercise, where a rep range makes no sense. */
    const val DEFAULT_TIMED_TARGET = "30"

    /** Starting target for an exercise just added to a routine. */
    fun defaultTarget(usesReps: Boolean): String =
        if (usesReps) DEFAULT_TARGET else DEFAULT_TIMED_TARGET

    /**
     * Rep (or seconds) target from what was actually logged: "8" when every
     * set matched, "8-10" for a range, and the default when nothing usable
     * was logged.
     */
    fun repsTarget(logged: List<Int>): String {
        val values = logged.filter { it > 0 }
        if (values.isEmpty()) return DEFAULT_TARGET
        val low = values.min()
        val high = values.max()
        return if (low == high) "$low" else "$low-$high"
    }

    /** [base] if free, otherwise "base 2", "base 3"… Compared without case. */
    fun uniqueName(base: String, taken: Collection<String>): String {
        val used = taken.map { it.trim().lowercase() }.toHashSet()
        val clean = base.trim()
        if (clean.lowercase() !in used) return clean
        var n = 2
        while ("$clean $n".lowercase() in used) n++
        return "$clean $n"
    }

    /** Stored form: distinct enum names in first-seen order, e.g. "CHEST,TRICEPS". */
    fun targetGroups(groups: List<MuscleGroup>): String =
        groups.distinct().joinToString(",") { it.name }

    /** Shown under the routine name when the user wrote no description: "Chest, Triceps". */
    fun defaultDescription(groups: List<MuscleGroup>): String =
        groups.distinct().joinToString(", ") { it.displayName }
}
