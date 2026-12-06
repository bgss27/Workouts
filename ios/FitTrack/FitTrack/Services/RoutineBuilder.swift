import Foundation
import SwiftData

/// Creating and changing the user's own routines. Built-in routines
/// (`isPreBuilt`) are never edited or deleted here; they can only be
/// duplicated into an editable copy. Mirrors Android's routine editing rules.
enum RoutineBuilder {

    /// One exercise line of a routine being built or edited.
    struct Item: Identifiable, Equatable {
        let id = UUID()
        var exercise: Exercise
        var sets: Int = 3
        /// Rep range ("8-12") for lifts, seconds for timed work.
        var target: String = "8-12"
        var restSeconds: Int? = nil

        static func == (a: Item, b: Item) -> Bool {
            a.id == b.id && a.exercise === b.exercise && a.sets == b.sets
                && a.target == b.target && a.restSeconds == b.restSeconds
        }
    }

    static let setRange = 1...10

    /// Default target for an exercise just added to a routine.
    static func defaultTarget(for exercise: Exercise) -> String {
        let mode = exercise.trackingMode
        if mode.usesReps { return "8-12" }
        if mode.usesDuration { return "30" }
        return ""
    }

    /// "Chest,Triceps": the muscle groups of `exercises`, in first-seen order.
    static func targetGroups(_ exercises: [Exercise]) -> String {
        var seen: [String] = []
        for exercise in exercises where !seen.contains(exercise.muscleGroup.rawValue) {
            seen.append(exercise.muscleGroup.rawValue)
        }
        return seen.joined(separator: ",")
    }

    /// `base` if no other routine has it, otherwise "base 2", "base 3"…
    /// Compared without case, as on Android.
    static func uniqueName(_ base: String, excluding routine: Routine? = nil, context: ModelContext) -> String {
        let all = (try? context.fetch(FetchDescriptor<Routine>())) ?? []
        let taken = Set(all.filter { $0 !== routine }.map {
            $0.name.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        })
        guard taken.contains(base.lowercased()) else { return base }
        var n = 2
        while taken.contains("\(base) \(n)".lowercased()) { n += 1 }
        return "\(base) \(n)"
    }

    /// "8" when every value is the same, "8-10" for a spread, "" for none.
    static func rangeText(_ values: [Int]) -> String {
        guard let low = values.min(), let high = values.max() else { return "" }
        return low == high ? "\(low)" : "\(low)-\(high)"
    }

    /// The editor's lines for an existing routine.
    static func items(of routine: Routine) -> [Item] {
        routine.exercises
            .sorted { $0.orderIndex < $1.orderIndex }
            .compactMap { line in
                line.exercise.map {
                    Item(exercise: $0, sets: line.suggestedSets, target: line.suggestedReps, restSeconds: line.restSeconds)
                }
            }
    }

    /// Lines for "Save as routine": each exercise of a finished workout, with
    /// as many sets as were logged (warm-ups aside) and the reps or seconds
    /// actually done as the target.
    static func items(from workout: Workout) -> [Item] {
        workout.exercises
            .sorted { $0.orderIndex < $1.orderIndex }
            .compactMap { entry -> Item? in
                guard let exercise = entry.exercise else { return nil }
                let working = entry.sets.filter { $0.setType.countsAsWorking }
                let mode = exercise.trackingMode
                let target: String
                if mode.usesReps {
                    target = rangeText(working.map(\.reps).filter { $0 > 0 })
                } else if mode.usesDuration {
                    target = rangeText(working.compactMap(\.durationSeconds).filter { $0 > 0 })
                } else {
                    target = ""
                }
                return Item(
                    exercise: exercise,
                    sets: min(max(working.count, setRange.lowerBound), setRange.upperBound),
                    target: target.isEmpty ? defaultTarget(for: exercise) : target
                )
            }
    }

    /// "Workout on 6 Dec".
    static func defaultName(for workout: Workout) -> String {
        "Workout on \(workout.startTime.formatted(.dateTime.day().month(.abbreviated)))"
    }

    /// Creates a user routine, or rewrites `routine` when one is given.
    /// Returns nil when the name is blank, there are no exercises, or
    /// `routine` is a built-in one.
    @discardableResult
    static func save(
        name: String,
        description: String,
        items: [Item],
        into routine: Routine? = nil,
        context: ModelContext
    ) -> Routine? {
        let typed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !typed.isEmpty, !items.isEmpty, routine?.isPreBuilt != true else { return nil }
        let name = uniqueName(typed, excluding: routine, context: context)
        let groups = targetGroups(items.map(\.exercise))
        let text = description.trimmingCharacters(in: .whitespacesAndNewlines)
        let summary = text.isEmpty ? groups.replacingOccurrences(of: ",", with: ", ") : text

        let target: Routine
        if let routine {
            target = routine
            target.name = name
            target.routineDescription = summary
            target.targetMuscleGroups = groups
            for line in target.exercises { context.delete(line) }
            target.exercises.removeAll()
        } else {
            target = Routine(name: name, description: summary, targetMuscleGroups: groups, isPreBuilt: false)
            context.insert(target)
        }
        for (index, item) in items.enumerated() {
            let line = RoutineExercise(
                exercise: item.exercise,
                orderIndex: index,
                suggestedSets: min(max(item.sets, setRange.lowerBound), setRange.upperBound),
                suggestedReps: item.target.trimmingCharacters(in: .whitespacesAndNewlines)
            )
            line.restSeconds = item.restSeconds
            line.routine = target
            target.exercises.append(line)
        }
        try? context.save()
        FitTrackShortcuts.updateAppShortcutParameters()
        return target
    }

    /// An editable, standalone copy of any routine, named "<name> copy".
    @discardableResult
    static func duplicate(_ routine: Routine, context: ModelContext) -> Routine? {
        save(
            name: "\(routine.name) copy",
            description: routine.routineDescription,
            items: items(of: routine),
            context: context
        )
    }

    /// Deletes a user routine and takes it out of My Plan. Built-in routines
    /// are left alone.
    static func delete(_ routine: Routine, context: ModelContext) {
        guard !routine.isPreBuilt else { return }
        let id = routine.persistentModelID
        if let plans = try? context.fetch(FetchDescriptor<UserPlan>()) {
            for plan in plans where plan.routine?.persistentModelID == id { context.delete(plan) }
        }
        context.delete(routine)
        try? context.save()
        FitTrackShortcuts.updateAppShortcutParameters()
    }
}
