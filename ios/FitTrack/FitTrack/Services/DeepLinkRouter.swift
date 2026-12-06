import Foundation
import SwiftData

/// One place that turns "open the app and do X" into navigation, whether it
/// came from a `fittrack://` link (widgets), an App Intent (Siri, Shortcuts)
/// or the watch. Home consumes `pending`.
@MainActor
final class DeepLinkRouter: ObservableObject {
    static let shared = DeepLinkRouter()

    enum Action: Equatable {
        /// New workout, optionally from a routine key ("program|name").
        case start(routine: String?)
        case resume
        case log
        /// Switch to a bottom tab (0 Home, 1 My Plan, 2 Calendar, 3 Exercises, 4 Settings).
        case tab(Int)
        /// Open the feature guide (from the What's new card).
        case guide
        /// Start a new workout with `repeatExercises` (Repeat on a past workout).
        case repeatWorkout
    }

    @Published var pending: Action?

    /// What `.repeatWorkout` starts with, in order. Kept beside the action
    /// because model objects are not Equatable payloads.
    var repeatExercises: [Exercise] = []

    /// Home owns the workout screen, so a repeat started anywhere is handed
    /// to it like a deep link.
    func repeatWorkout(with exercises: [Exercise]) {
        guard !exercises.isEmpty else { return }
        repeatExercises = exercises
        pending = .repeatWorkout
    }

    /// True while the active workout screen is showing, so a second "start"
    /// or "resume" doesn't stack another copy of it.
    var workoutOnScreen = false

    /// fittrack://start, fittrack://start?routine=<key>, fittrack://resume, fittrack://log
    func handle(_ url: URL) {
        guard url.scheme == "fittrack" else { return }
        let components = URLComponents(url: url, resolvingAgainstBaseURL: false)
        switch url.host {
        case "start":
            let routine = components?.queryItems?.first { $0.name == "routine" }?.value
            pending = .start(routine: routine?.isEmpty == false ? routine : nil)
        case "resume": pending = .resume
        case "log": pending = .log
        default: break
        }
    }

    /// Stable key for a routine in links and intents.
    static func key(for routine: Routine) -> String { "\(routine.programName ?? "")|\(routine.name)" }
}
