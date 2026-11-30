import AppIntents
import SwiftData

/// A routine the user can name in Siri / Shortcuts ("Start Day 1: Chest").
struct RoutineEntity: AppEntity {
    static var typeDisplayRepresentation: TypeDisplayRepresentation = "Routine"
    static var defaultQuery = RoutineQuery()

    /// Router key: "program|name".
    var id: String
    var name: String
    var program: String?

    var displayRepresentation: DisplayRepresentation {
        if let program { return DisplayRepresentation(title: "\(name)", subtitle: "\(program)") }
        return DisplayRepresentation(title: "\(name)")
    }
}

struct RoutineQuery: EntityQuery {
    @MainActor
    private func all() -> [RoutineEntity] {
        let context = FitStore.container.mainContext
        let plans = ((try? context.fetch(FetchDescriptor<UserPlan>())) ?? []).sorted { $0.dayOrder < $1.dayOrder }
        let routines = (try? context.fetch(FetchDescriptor<Routine>(sortBy: [SortDescriptor(\.name)]))) ?? []
        // The user's plan days first, then everything else.
        var seen = Set<String>()
        var out: [RoutineEntity] = []
        for routine in plans.compactMap(\.routine) + routines {
            let key = DeepLinkRouter.key(for: routine)
            if seen.insert(key).inserted {
                out.append(RoutineEntity(id: key, name: routine.name, program: routine.programName))
            }
        }
        return out
    }

    @MainActor
    func entities(for identifiers: [String]) async throws -> [RoutineEntity] {
        let wanted = Set(identifiers)
        return all().filter { wanted.contains($0.id) }
    }

    @MainActor
    func suggestedEntities() async throws -> [RoutineEntity] {
        Array(all().prefix(20))
    }
}

/// "Start a workout in FitTrack" / "Start Day 1: Chest in FitTrack".
struct StartWorkoutIntent: AppIntent {
    static var title: LocalizedStringResource = "Start Workout"
    static var description = IntentDescription("Opens FitTrack on a new workout, optionally from one of your routines. Resumes a workout that is already in progress.")
    static var openAppWhenRun = true

    @Parameter(title: "Routine")
    var routine: RoutineEntity?

    @MainActor
    func perform() async throws -> some IntentResult {
        DeepLinkRouter.shared.pending = .start(routine: routine?.id)
        return .result()
    }
}

/// "Log a workout in FitTrack": opens the past-workout logger.
struct LogWorkoutIntent: AppIntent {
    static var title: LocalizedStringResource = "Log Past Workout"
    static var description = IntentDescription("Opens FitTrack to record a workout you already did.")
    static var openAppWhenRun = true

    @MainActor
    func perform() async throws -> some IntentResult {
        DeepLinkRouter.shared.pending = .log
        return .result()
    }
}

struct FitTrackShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(
            intent: StartWorkoutIntent(),
            phrases: [
                "Start a workout in \(.applicationName)",
                "Start \(\.$routine) in \(.applicationName)",
                "Begin a workout with \(.applicationName)",
            ],
            shortTitle: "Start workout",
            systemImageName: "dumbbell.fill"
        )
        AppShortcut(
            intent: LogWorkoutIntent(),
            phrases: ["Log a workout in \(.applicationName)"],
            shortTitle: "Log past workout",
            systemImageName: "square.and.pencil"
        )
    }
}
