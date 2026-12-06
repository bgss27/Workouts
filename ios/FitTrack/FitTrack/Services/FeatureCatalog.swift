import Foundation

/// One list of what FitTrack does. It drives the Feature guide, the
/// "What's new" card and the Pro list on the Upgrade screen, so the three
/// can't drift apart. Text is shared with Android's `FeatureCatalog`.
enum FeatureCatalog {

    enum Destination: Hashable {
        case startWorkout, routines, home, exercises, calendar, logPast
        case progress, insights, weeklyVolume, bodyMetrics, history
    }

    struct Entry: Identifiable {
        let id: String
        let title: String
        let summary: String
        let icon: String
        var isPro = false
        /// Added in the current release; shows a NEW badge.
        var isNew = false
        var destination: Destination? = nil
    }

    struct Section: Identifiable {
        let title: String
        let entries: [Entry]
        var id: String { title }
    }

    struct ProFeature: Identifiable {
        let title: String
        let detail: String
        let icon: String
        var id: String { title }
    }

    static let sections: [Section] = [
        Section(title: "During a workout", entries: [
            Entry(id: "log_sets", title: "Tick sets as you go",
                  summary: "Enter the weight and reps, then tap the check on the right. Only ticked sets are saved.",
                  icon: "checkmark.circle.fill", isNew: true, destination: .startWorkout),
            Entry(id: "rest_bar", title: "Rest timer in thumb reach",
                  summary: "After each set a rest bar appears with −15, +15 and Skip. It alerts you even when the phone is locked.",
                  icon: "timer", isNew: true, destination: .startWorkout),
            Entry(id: "prev_target", title: "Last time and next target",
                  summary: "\"Prev\" shows last session's set; tap it to fill the row. \"Target\" suggests the next weight and reps, and Apply fills the sets.",
                  icon: "arrow.up.right.circle.fill", isNew: true, destination: .startWorkout),
            Entry(id: "how_to", title: "How-to in a few points",
                  summary: "Tap \"How to\" on an exercise for short form cues and pictures.",
                  icon: "list.bullet", isNew: true, destination: .startWorkout),
            Entry(id: "set_types", title: "Warm-up, drop and failure sets",
                  summary: "Tap the set number to change the set type or delete the set.",
                  icon: "number.square.fill", destination: .startWorkout),
            Entry(id: "exercise_menu", title: "Swap, superset, remove",
                  summary: "The ⋯ menu on an exercise swaps it, links it as a superset or removes it. Removals can be undone.",
                  icon: "ellipsis.circle.fill", isNew: true),
            Entry(id: "notes_rest", title: "Notes and rest per exercise",
                  summary: "Add a setup note that comes back every session, and choose a rest length for each exercise.",
                  icon: "note.text"),
            Entry(id: "plate_calc", title: "Plate calculator",
                  summary: "The calculator button at the top of a workout works out the plates per side.",
                  icon: "function"),
            Entry(id: "timed", title: "Timed and distance exercises",
                  summary: "Planks, carries and cardio log time or distance instead of reps. Change how any exercise is tracked from the Exercises tab.",
                  icon: "stopwatch.fill", isNew: true, destination: .exercises),
            Entry(id: "keep_awake", title: "Screen stays on",
                  summary: "The screen stays awake during a workout. You can turn this off in Settings under Workout.",
                  icon: "sun.max.fill", isNew: true),
        ]),
        Section(title: "Planning", entries: [
            Entry(id: "programs", title: "Programs and My Plan",
                  summary: "Pick a 3-day or 5-day program, or add single routines to your plan.",
                  icon: "list.clipboard.fill", destination: .routines),
            Entry(id: "own_routines", title: "Your own routines",
                  summary: "Build a routine from scratch, or save a finished workout as one. Open Routines and tap New routine.",
                  icon: "list.bullet.rectangle.fill", isNew: true, destination: .routines),
            Entry(id: "folders", title: "Routine folders",
                  summary: "Long-press a routine to move it into a folder.",
                  icon: "folder.fill", destination: .routines),
            Entry(id: "home_workout", title: "Home workout",
                  summary: "Build a quick session from the equipment you have, from the Home tab.",
                  icon: "figure.mind.and.body", destination: .home),
            Entry(id: "custom_ex", title: "Your own exercises",
                  summary: "Add exercises the library doesn't have. The free plan includes 7.",
                  icon: "plus.circle.fill", destination: .exercises),
            Entry(id: "log_past", title: "Log a past workout",
                  summary: "Record a session you did without the app.",
                  icon: "square.and.pencil", destination: .logPast),
        ]),
        Section(title: "Tracking progress", entries: [
            Entry(id: "progress", title: "Progress charts",
                  summary: "Estimated one-rep max and volume over time for every exercise you've logged.",
                  icon: "chart.xyaxis.line", destination: .progress),
            Entry(id: "insights", title: "Insights",
                  summary: "Scores, plateau detection and recommendations for each muscle group.",
                  icon: "brain.head.profile", isPro: true, destination: .insights),
            Entry(id: "volume", title: "Weekly volume and deloads",
                  summary: "Hard sets per muscle against a target range, and a prompt when a lighter week is due.",
                  icon: "chart.bar.fill", isNew: true, destination: .weeklyVolume),
            Entry(id: "calendar", title: "Calendar and streak",
                  summary: "See which days you trained and keep a weekly streak going.",
                  icon: "calendar", destination: .calendar),
            Entry(id: "body", title: "Body metrics and photos",
                  summary: "Track weight, measurements and progress photos. Photos never leave your phone.",
                  icon: "scalemass.fill", isPro: true, isNew: true, destination: .bodyMetrics),
            Entry(id: "history", title: "Workout history",
                  summary: "Every finished workout. The free plan shows the last 30 days.",
                  icon: "clock.arrow.circlepath", destination: .history),
        ]),
        Section(title: "Your data and devices", entries: [
            Entry(id: "backup", title: "Back up and restore",
                  summary: "Save everything to one file you keep, and bring it back after a new phone or a reinstall: Settings, Data.",
                  icon: "externaldrive.fill", isNew: true),
            Entry(id: "import", title: "Import from Strong or Hevy",
                  summary: "Bring your history in from a CSV export: Settings, Data, Import workouts.",
                  icon: "square.and.arrow.down", isNew: true),
            Entry(id: "export", title: "Export to CSV",
                  summary: "Save your whole history as a spreadsheet file.",
                  icon: "square.and.arrow.up", isPro: true),
            Entry(id: "health", title: "Health sync",
                  summary: "Write finished workouts to Apple Health.",
                  icon: "heart.fill", isPro: true),
            Entry(id: "widget", title: "Home-screen widget",
                  summary: "Your streak, this week's count and a Start button. Long-press the Home Screen, tap +, and search for FitTrack.",
                  icon: "square.grid.2x2.fill", isNew: true),
            Entry(id: "shortcuts", title: "Shortcuts",
                  summary: "Say \"Start a workout in FitTrack\" to Siri, or add it in the Shortcuts app.",
                  icon: "mic.fill", isNew: true),
            Entry(id: "watch", title: "Watch companion",
                  summary: "Tick sets and see the rest countdown on your Apple Watch.",
                  icon: "applewatch", isNew: true),
            Entry(id: "privacy", title: "Private by design",
                  summary: "Everything stays on this device. No account, no cloud.",
                  icon: "lock.fill"),
        ]),
    ]

    static func entry(_ id: String) -> Entry? {
        sections.lazy.flatMap(\.entries).first { $0.id == id }
    }

    // MARK: - What's new

    /// Bump when `highlightIDs` changes; users see the card once per release.
    static let release = 2
    static let seenReleaseKey = "whats_new_seen_release"
    static let highlightIDs = ["own_routines", "backup", "log_sets", "rest_bar", "how_to", "prev_target", "timed", "volume", "import", "widget"]
    static var highlights: [Entry] { highlightIDs.compactMap(entry) }

    // MARK: - Pro

    /// Exactly what Pro unlocks today. Only add a row when its gate exists.
    static let proFeatures: [ProFeature] = [
        ProFeature(title: "Insights for every muscle group",
                   detail: "Scores, plateau detection and recommendations. The free plan shows one muscle group.",
                   icon: "brain.head.profile"),
        ProFeature(title: "Full history",
                   detail: "Workouts and progress charts beyond the last 30 days.",
                   icon: "chart.xyaxis.line"),
        ProFeature(title: "Body metrics and progress photos",
                   detail: "Weight, body fat, measurements and photos over time.",
                   icon: "scalemass.fill"),
        ProFeature(title: "Unlimited custom exercises",
                   detail: "The free plan includes 7.",
                   icon: "plus.circle.fill"),
        ProFeature(title: "Data export",
                   detail: "Export your workout history to CSV.",
                   icon: "square.and.arrow.up"),
        ProFeature(title: "Health sync",
                   detail: "Write finished workouts to Apple Health.",
                   icon: "heart.fill"),
    ]

    static let proTagline = "Insights, full history, body tracking and more"
}
