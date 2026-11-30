package com.fittrack.app.data.importer

import com.fittrack.app.data.entity.Equipment
import com.fittrack.app.data.entity.Exercise
import com.fittrack.app.data.entity.MuscleGroup
import com.fittrack.app.data.entity.SetType
import com.fittrack.app.data.entity.TrackingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class WorkoutCsvParserTest {
    private val zone = ZoneId.of("America/New_York")

    private val strong = """
        Date,Workout Name,Duration,Exercise Name,Set Order,Weight,Reps,Distance,Seconds,Notes,Workout Notes,RPE
        2024-03-04 18:05:11,"Push Day",1h 2m,"Bench Press (Barbell)",1,60,10,0,0,"","felt good",
        2024-03-04 18:05:11,"Push Day",1h 2m,"Bench Press (Barbell)",2,60,9,0,0,"","felt good",8.5
        2024-03-04 18:05:11,"Push Day",1h 2m,"Zottman Curl (Dumbbell)",1,12.5,12,0,0,"","felt good",
        2024-03-06 07:00:00,"Core",20m,"Plank",1,0,0,0,60,"","",
    """.trimIndent()

    private val hevy = """
        "title","start_time","end_time","description","exercise_title","superset_id","exercise_notes","set_index","set_type","weight_kg","reps","distance_km","duration_seconds","rpe"
        "Legs","28 Feb 2024, 18:30","28 Feb 2024, 19:20","","Squat (Barbell)",,"",0,"warmup",40,10,,,
        "Legs","28 Feb 2024, 18:30","28 Feb 2024, 19:20","","Squat (Barbell)",,"",1,"normal",100,5,,,9
        "Legs","28 Feb 2024, 18:30","28 Feb 2024, 19:20","","Running",,"",0,"normal",,,5.2,1690,
    """.trimIndent()

    private fun millis(y: Int, mo: Int, d: Int, h: Int, mi: Int, s: Int = 0) =
        LocalDateTime.of(y, mo, d, h, mi, s).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun strongFixture() {
        val parsed = WorkoutCsvParser.parse(strong, zone)
        assertEquals("Strong", parsed.source)
        assertEquals(2, parsed.workouts.size)
        assertEquals(4, parsed.workouts.sumOf { it.setCount })
        assertTrue(parsed.weightUnitAmbiguous)

        val push = parsed.workouts[0]
        assertEquals(millis(2024, 3, 4, 18, 5, 11), push.startMillis)
        assertEquals(push.startMillis + 62 * 60_000L, push.endMillis)
        assertEquals("felt good", push.notes)
        assertEquals(listOf("Bench Press (Barbell)", "Zottman Curl (Dumbbell)"), push.exercises.map { it.name })
        val bench = push.exercises[0].sets
        assertEquals(listOf(10, 9), bench.map { it.reps })
        assertNull(bench[0].rpe)
        assertEquals(9, bench[1].rpe) // 8.5 rounds to 9
        assertEquals(60.0, bench[0].weightKg(ImportWeightUnit.KG), 1e-9)
        assertEquals(27.2155422, bench[0].weightKg(ImportWeightUnit.LBS), 1e-6)

        val plank = parsed.workouts[1].exercises.single().sets.single()
        assertEquals(60, plank.durationSeconds)
        assertEquals(0, plank.reps)
        assertNull(plank.distance)
        assertEquals(parsed.workouts[1].startMillis + 20 * 60_000L, parsed.workouts[1].endMillis)
    }

    @Test
    fun hevyFixture() {
        val parsed = WorkoutCsvParser.parse(hevy, zone)
        assertEquals("Hevy", parsed.source)
        assertEquals(1, parsed.workouts.size)
        assertFalse(parsed.weightUnitAmbiguous)
        val legs = parsed.workouts.single()
        assertEquals(millis(2024, 2, 28, 18, 30), legs.startMillis)
        assertEquals(millis(2024, 2, 28, 19, 20), legs.endMillis)
        assertEquals(3, legs.setCount)
        val squat = legs.exercises[0].sets
        assertEquals(listOf(SetType.WARMUP, SetType.WORKING), squat.map { it.setType })
        assertEquals(100.0, squat[1].weightKg(ImportWeightUnit.LBS), 1e-9) // header says kg; choice ignored
        assertEquals(9, squat[1].rpe)
        val run = legs.exercises[1].sets.single()
        assertEquals(5200.0, run.distanceMeters(ImportWeightUnit.LBS)!!, 1e-6)
        assertEquals(1690, run.durationSeconds)
    }

    @Test
    fun bareDistanceFollowsTheUnitChoice() {
        val csv = """
            Date,Workout Name,Duration,Exercise Name,Set Order,Weight,Reps,Distance,Seconds,Notes,Workout Notes,RPE
            2024-03-07 07:00:00,"Run",30m,"Running",1,0,0,3.1,1500,"","",
        """.trimIndent()
        val parsed = WorkoutCsvParser.parse(csv, zone)
        assertTrue(parsed.weightUnitAmbiguous)
        val set = parsed.workouts.single().exercises.single().sets.single()
        assertEquals(3100.0, set.distanceMeters(ImportWeightUnit.KG)!!, 1e-6)
        assertEquals(3.1 * 1609.344, set.distanceMeters(ImportWeightUnit.LBS)!!, 1e-6)
    }

    @Test
    fun fitTrackExportAndOddities() {
        val csv = "﻿Date,Duration (min),Exercise,Muscle Group,Superset,Set,Warmup,Weight (kg),Reps,RPE,Notes,Set Type,Duration (s),Distance (m)\r\n" +
            "2026-11-07 17:02,45,Barbell Row,Back,,0,true,40,10,,\"heavy, slow\",WARMUP,,\r\n" +
            "2026-11-07 17:02,45,Barbell Row,Back,,1,false,60,8,8,\"heavy, slow\",DROPSET,,\r\n" +
            "2026-11-07 17:02,45,Farmer's Walk,Forearms,,1,false,40,0,,\"heavy, slow\",WORKING,,30\r\n"
        val parsed = WorkoutCsvParser.parse(csv, zone)
        assertEquals("FitTrack", parsed.source)
        assertFalse(parsed.weightUnitAmbiguous)
        val w = parsed.workouts.single()
        assertEquals("heavy, slow", w.notes)
        assertEquals(w.startMillis + 45 * 60_000L, w.endMillis)
        assertEquals(listOf(SetType.WARMUP, SetType.DROPSET), w.exercises[0].sets.map { it.setType })
        assertEquals(30.0, w.exercises[1].sets.single().distanceMeters(ImportWeightUnit.KG)!!, 1e-9)
    }

    @Test
    fun semicolonDelimiterAndUnitColumn() {
        val csv = "Date;Workout Name;Exercise Name;Set Order;Weight;Weight Unit;Reps;RPE;Distance;Distance Unit;Seconds;Notes;Workout Notes;Workout Duration\n" +
            "2020-01-02 10:00:00;Legs;Squat (Barbell);1;225;lbs;5;;;;;;;3600\n"
        val parsed = WorkoutCsvParser.parse(csv, zone)
        assertFalse(parsed.weightUnitAmbiguous)
        val set = parsed.workouts.single().exercises.single().sets.single()
        assertEquals(225 * 0.45359237, set.weightKg(ImportWeightUnit.KG), 1e-6)
        assertEquals(parsed.workouts.single().startMillis + 3_600_000L, parsed.workouts.single().endMillis)
    }

    @Test
    fun rejectsNonWorkoutFiles() {
        assertThrows(CsvImportException::class.java) { WorkoutCsvParser.parse("name,email\nA,b@c.d\n", zone) }
        assertThrows(CsvImportException::class.java) { WorkoutCsvParser.parse("", zone) }
    }

    @Test
    fun exerciseMatching() {
        val catalog = listOf(
            Exercise(id = 1, name = "Barbell Bench Press", muscleGroup = MuscleGroup.CHEST),
            Exercise(id = 2, name = "Barbell Squat", muscleGroup = MuscleGroup.LEGS),
            Exercise(id = 3, name = "Lat Pulldown", muscleGroup = MuscleGroup.BACK),
            Exercise(id = 4, name = "Pull-Up", muscleGroup = MuscleGroup.BACK),
        )
        val matcher = ExerciseMatcher(catalog)
        assertEquals(1L, matcher.match("Bench Press (Barbell)")?.id)
        assertEquals(2L, matcher.match("squat (barbell)")?.id)
        assertEquals(3L, matcher.match("Lat Pulldown (Cable)")?.id)
        assertEquals(4L, matcher.match("Pull Up")?.id)
        assertNull(matcher.match("Zottman Curl (Dumbbell)"))

        val parsed = WorkoutCsvParser.parse(strong, zone)
        val zottman = ExerciseMatcher.newCustom("Zottman Curl (Dumbbell)", parsed.workouts[0].exercises[1].sets)
        assertTrue(zottman.isCustom)
        assertEquals(Equipment.DUMBBELL, zottman.equipment)
        assertEquals(TrackingMode.WEIGHT_REPS, zottman.trackingMode)
        val hold = ExerciseMatcher.newCustom("Copenhagen Hold", parsed.workouts[1].exercises[0].sets)
        assertEquals(TrackingMode.DURATION, hold.trackingMode)
        assertNotNull(hold)
    }
}
