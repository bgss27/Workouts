import SwiftUI
import SwiftData

/// The app's single SwiftData container. Static so App Intents (Siri,
/// Shortcuts), which run inside the app process, read the same store.
enum FitStore {
    static let container: ModelContainer = {
        let schema = Schema([
            Exercise.self,
            Workout.self,
            WorkoutExercise.self,
            WorkoutSet.self,
            Routine.self,
            RoutineExercise.self,
            UserPlan.self,
            BodyMetric.self,
            ProgressPhoto.self
        ])
        // Copy the store aside before a schema change touches it; see StoreBackup.
        StoreBackup.backupIfSchemaChanged(modelNames: [
            "Exercise", "Workout", "WorkoutExercise", "WorkoutSet",
            "Routine", "RoutineExercise", "UserPlan", "BodyMetric", "ProgressPhoto",
            // Bumped whenever attributes are added so the backup fires even
            // though the model list is unchanged.
            "schema:v3",
        ])
        let config = ModelConfiguration(schema: schema, isStoredInMemoryOnly: false)
        do {
            return try ModelContainer(for: schema, configurations: [config])
        } catch {
            fatalError("Could not create ModelContainer: \(error)")
        }
    }()
}

@main
struct FitTrackApp: App {
    @StateObject private var proManager = ProManager()
    @StateObject private var healthKit = HealthKitService()
    @AppStorage(ThemeMode.storageKey) private var themeModeRaw = ThemeMode.defaultMode.rawValue
    @Environment(\.scenePhase) private var scenePhase

    init() {
        FitAppearance.apply()
        RestTimerNotifier.shared.install()
        WatchLink.shared.activate()
        // Lets Siri offer the user's routine names ("Start Day 1: Chest").
        FitTrackShortcuts.updateAppShortcutParameters()
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
                .environmentObject(proManager)
                .environmentObject(healthKit)
                .preferredColorScheme((ThemeMode(rawValue: themeModeRaw) ?? ThemeMode.defaultMode).colorScheme)
                .tint(Color.fitPrimary)
                // Widgets and other fittrack:// links.
                .onOpenURL { DeepLinkRouter.shared.handle($0) }
        }
        .modelContainer(FitStore.container)
        .onChange(of: scenePhase) { _, phase in
            // Keep the home-screen widget in step with the database.
            if phase == .active || phase == .background {
                WidgetSnapshotWriter.refresh(context: FitStore.container.mainContext)
            }
        }
    }
}
