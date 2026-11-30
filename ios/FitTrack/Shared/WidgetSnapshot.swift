import Foundation

/// App Group shared by the app and its widget extension. Only a small JSON
/// snapshot lives here; the workout database stays in the app's own sandbox.
enum AppGroup {
    static let id = "group.com.srini.fittrack"
    static var defaults: UserDefaults? { UserDefaults(suiteName: id) }
}

/// What the home-screen and lock-screen widgets show. Written by the app
/// (`WidgetSnapshotWriter`), read by the extension.
struct WidgetSnapshot: Codable, Equatable {
    var streakWeeks: Int
    var workoutsThisWeek: Int
    /// First day of the user's plan, if they have one.
    var nextRoutineName: String?
    /// Router key for that routine ("program|name").
    var nextRoutineKey: String?
    var workoutInProgress: Bool
    var lastWorkout: Date?
    var updatedAt: Date

    static let key = "widget_snapshot"

    static let placeholder = WidgetSnapshot(
        streakWeeks: 3, workoutsThisWeek: 2, nextRoutineName: "Day 2: Back", nextRoutineKey: nil,
        workoutInProgress: false, lastWorkout: nil, updatedAt: Date()
    )

    static let empty = WidgetSnapshot(
        streakWeeks: 0, workoutsThisWeek: 0, nextRoutineName: nil, nextRoutineKey: nil,
        workoutInProgress: false, lastWorkout: nil, updatedAt: .distantPast
    )

    static func load() -> WidgetSnapshot? {
        guard let data = AppGroup.defaults?.data(forKey: key) else { return nil }
        return try? JSONDecoder().decode(WidgetSnapshot.self, from: data)
    }

    func save() {
        guard let data = try? JSONEncoder().encode(self) else { return }
        AppGroup.defaults?.set(data, forKey: Self.key)
    }

    /// "Resume" while a workout is open, otherwise "Start".
    var actionTitle: String { workoutInProgress ? "Resume" : "Start" }

    var actionSubtitle: String {
        if workoutInProgress { return "Workout in progress" }
        return nextRoutineName ?? "Quick workout"
    }

    /// Deep link the widget button opens; handled by the app's router.
    var actionURL: URL {
        if workoutInProgress { return URL(string: "fittrack://resume")! }
        if let key = nextRoutineKey,
           let encoded = key.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed.subtracting(CharacterSet(charactersIn: "&=+?"))),
           let url = URL(string: "fittrack://start?routine=\(encoded)") {
            return url
        }
        return URL(string: "fittrack://start")!
    }
}
