package com.fittrack.app.watch

import com.fittrack.app.watch.protocol.WatchCommand
import com.fittrack.app.watch.protocol.WatchState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchProtocolTest {
    @Test
    fun stateRoundTrips() {
        val state = WatchState(
            active = true,
            exerciseName = "Farmer's Walk = heavy & long\nline",
            setNumber = 2, setCount = 4,
            mode = "WEIGHT_DISTANCE",
            weightText = "40", distanceText = "30", unit = "kg", distanceUnit = "m",
            canComplete = true, restEndsAt = 1_796_000_123L,
            doneSets = 5, totalSets = 12, exerciseIndex = 1, exerciseCount = 6,
        )
        assertEquals(state, WatchState.decode(state.encode()))
        assertEquals(WatchState.INACTIVE, WatchState.decode(WatchState.INACTIVE.encode()))
        assertEquals(WatchState.INACTIVE, WatchState.decode(null))
        assertEquals(WatchState.INACTIVE, WatchState.decode("garbage".toByteArray()))
    }

    @Test
    fun valuesText() {
        assertEquals("80 kg × 8", WatchState(weightText = "80", repsText = "8").valuesText())
        assertEquals("BW × 10", WatchState(weightText = "", repsText = "10").valuesText())
        assertEquals("1:00", WatchState(mode = "DURATION", durationText = "1:00").valuesText())
        assertEquals("40 lbs × 1:00", WatchState(mode = "WEIGHT_DURATION", weightText = "40", unit = "lbs", durationText = "1:00").valuesText())
        assertEquals("5.2 km · 28:10", WatchState(mode = "DISTANCE_DURATION", distanceText = "5.2", distanceUnit = "km", durationText = "28:10").valuesText())
        assertEquals("40 kg × 30 m", WatchState(mode = "WEIGHT_DISTANCE", weightText = "40", distanceText = "30", distanceUnit = "m").valuesText())
    }

    @Test
    fun commandsRoundTrip() {
        val all = listOf(
            WatchCommand.CompleteSet, WatchCommand.SkipRest, WatchCommand.AdjustRest(15),
            WatchCommand.AdjustRest(-15), WatchCommand.NextExercise, WatchCommand.PreviousExercise,
        )
        for (command in all) assertEquals(command, WatchCommand.decode(command.encode()))
        assertNull(WatchCommand.decode("nope".toByteArray()))
        assertNull(WatchCommand.decode("adjustRest:abc".toByteArray()))
        assertNull(WatchCommand.decode(null))
    }
}
