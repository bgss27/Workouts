package com.fittrack.app.widget

import android.content.Context
import com.fittrack.app.FitTrackApp
import com.fittrack.app.data.WorkoutDraftStore
import com.fittrack.app.domain.analysis.StreakCalculator
import kotlinx.coroutines.flow.first

/** Everything the home-screen widget shows, read fresh from the database. */
data class WidgetSnapshot(
    val streakWeeks: Int,
    val workoutsThisWeek: Int,
    /** First plan day by order, if the user has a plan. */
    val nextRoutineId: Long?,
    val nextRoutineName: String?,
    val workoutInProgress: Boolean,
    val lastWorkoutMillis: Long?,
) {
    companion object {
        val EMPTY = WidgetSnapshot(0, 0, null, null, false, null)

        suspend fun load(context: Context): WidgetSnapshot {
            val module = (context.applicationContext as FitTrackApp).appModule
            val starts = module.workoutRepository.getCompletedStartTimes()
            val streak = StreakCalculator.compute(starts)
            val nextPlan = module.userPlanRepository.getAllPlans().first().minByOrNull { it.dayOrder }
            val nextRoutine = nextPlan?.let { module.routineRepository.getRoutineById(it.routineId).first()?.routine }
            val draft = WorkoutDraftStore(context).load()
            val inProgress = draft != null && module.workoutRepository.getActiveWorkout()?.id == draft.workoutId
            return WidgetSnapshot(
                streakWeeks = streak.currentWeeks,
                workoutsThisWeek = streak.workoutsThisWeek,
                nextRoutineId = nextRoutine?.id,
                nextRoutineName = nextRoutine?.name,
                workoutInProgress = inProgress,
                lastWorkoutMillis = starts.maxOrNull(),
            )
        }
    }
}
