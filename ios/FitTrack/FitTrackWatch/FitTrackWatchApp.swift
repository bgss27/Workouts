import SwiftUI

/// Apple Watch companion: a remote for the workout running on the iPhone.
/// It shows the current exercise and set, ticks sets, and counts down rest.
/// Nothing is stored on the watch.
@main
struct FitTrackWatchApp: App {
    @StateObject private var model = WatchModel()

    var body: some Scene {
        WindowGroup {
            WatchWorkoutView()
                .environmentObject(model)
        }
    }
}
