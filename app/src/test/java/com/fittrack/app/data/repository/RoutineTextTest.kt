package com.fittrack.app.data.repository

import com.fittrack.app.data.entity.MuscleGroup
import org.junit.Assert.assertEquals
import org.junit.Test

class RoutineTextTest {

    @Test
    fun equalRepsGiveOneNumber() {
        assertEquals("8", RoutineText.repsTarget(listOf(8, 8, 8)))
        assertEquals("12", RoutineText.repsTarget(listOf(12)))
    }

    @Test
    fun differentRepsGiveARangeLowToHigh() {
        assertEquals("8-10", RoutineText.repsTarget(listOf(10, 9, 8)))
        assertEquals("6-12", RoutineText.repsTarget(listOf(12, 6)))
    }

    @Test
    fun nothingLoggedFallsBackToTheDefault() {
        assertEquals("8-12", RoutineText.repsTarget(emptyList()))
        assertEquals("8-12", RoutineText.repsTarget(listOf(0, 0)))
    }

    @Test
    fun zeroRepSetsAreIgnoredInTheRange() {
        assertEquals("8", RoutineText.repsTarget(listOf(8, 0, 8)))
        assertEquals("5-8", RoutineText.repsTarget(listOf(0, 5, 8)))
    }

    @Test
    fun secondsUseTheSameWording() {
        assertEquals("45", RoutineText.repsTarget(listOf(45, 45)))
        assertEquals("30-60", RoutineText.repsTarget(listOf(60, 45, 30)))
    }

    @Test
    fun aNewTimedExerciseStartsWithSecondsNotARepRange() {
        assertEquals("8-12", RoutineText.defaultTarget(usesReps = true))
        assertEquals("30", RoutineText.defaultTarget(usesReps = false))
    }

    @Test
    fun aFreeNameIsKeptAndTrimmed() {
        assertEquals("Leg day", RoutineText.uniqueName("  Leg day ", listOf("Push Day", "Pull Day")))
    }

    @Test
    fun aTakenNameGetsTheNextFreeNumber() {
        assertEquals("Push Day 2", RoutineText.uniqueName("Push Day", listOf("Push Day")))
        // Compared without case; the name keeps the spelling the user typed.
        assertEquals("push day 3", RoutineText.uniqueName("push day", listOf("Push Day", "PUSH DAY 2")))
    }

    @Test
    fun aCopyOfACopyStaysUnique() {
        val taken = listOf("Push Day", "Push Day copy")
        assertEquals("Push Day copy 2", RoutineText.uniqueName("Push Day copy", taken))
    }

    @Test
    fun muscleGroupsAreListedOnceInFirstSeenOrder() {
        val groups = listOf(MuscleGroup.CHEST, MuscleGroup.TRICEPS, MuscleGroup.CHEST)
        assertEquals("CHEST,TRICEPS", RoutineText.targetGroups(groups))
        assertEquals("Chest, Triceps", RoutineText.defaultDescription(groups))
        assertEquals("", RoutineText.targetGroups(emptyList()))
    }
}
