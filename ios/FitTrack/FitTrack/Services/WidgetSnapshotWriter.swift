import Foundation
import SwiftData
import WidgetKit

/// Builds the widget snapshot from the workout database and hands it to the
/// widget extension through the App Group. Called on launch, when the app
/// goes to the background, and after a workout is finished, discarded or
/// imported. Mirrors Android's widget refresh hooks.
@MainActor
enum WidgetSnapshotWriter {
    static func refresh(context: ModelContext) {
        let completed = (try? context.fetch(FetchDescriptor<Workout>(predicate: #Predicate { $0.endTime != nil }))) ?? []
        let starts = completed.map(\.startTime)
        let streak = StreakCalculator.compute(completedStartTimes: starts)

        let plans = ((try? context.fetch(FetchDescriptor<UserPlan>())) ?? []).sorted { $0.dayOrder < $1.dayOrder }
        let next = plans.first?.routine

        var inProgress = false
        if let draft = WorkoutDraftStore.load() {
            inProgress = WorkoutDraftStore.resolveWorkout(draft, in: context) != nil
        }

        let snapshot = WidgetSnapshot(
            streakWeeks: streak.currentWeeks,
            workoutsThisWeek: streak.workoutsThisWeek,
            nextRoutineName: next?.name,
            nextRoutineKey: next.map { DeepLinkRouter.key(for: $0) },
            workoutInProgress: inProgress,
            lastWorkout: starts.max(),
            updatedAt: Date()
        )
        var comparable = snapshot
        var previous = WidgetSnapshot.load()
        comparable.updatedAt = .distantPast
        previous?.updatedAt = .distantPast
        guard comparable != previous else { return }
        snapshot.save()
        WidgetCenter.shared.reloadAllTimelines()
    }
}
