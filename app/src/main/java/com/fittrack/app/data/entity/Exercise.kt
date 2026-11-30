package com.fittrack.app.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "exercises")
data class Exercise(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val muscleGroup: MuscleGroup,
    val secondaryMuscleGroup: MuscleGroup? = null,
    val isCustom: Boolean = false,
    /**
     * Equipment required. Defaults to BARBELL — the most common gym staple —
     * so old code paths and user-created exercises don't accidentally land in
     * the bodyweight bucket and dilute the "train at home" generator.
     */
    val equipment: Equipment = Equipment.BARBELL,
    /** Personal setup cue ("seat 4, grip at rings"); shown every session. */
    val notes: String? = null,
    /** Which fields a set records (weight × reps, a timed hold, a run…). */
    @ColumnInfo(defaultValue = "WEIGHT_REPS")
    val trackingMode: TrackingMode = TrackingMode.WEIGHT_REPS,
) {
    /**
     * Bodyweight movements logged as weight × reps: the weight field may stay
     * blank (stored as 0 kg), so it reads "BW" instead of the unit.
     */
    val usesBodyweightPlaceholder: Boolean
        get() = trackingMode == TrackingMode.WEIGHT_REPS &&
            (equipment == Equipment.BODYWEIGHT || equipment == Equipment.PULL_UP_BAR)
}
