import SwiftUI
import SwiftData

/// The app's single SwiftData container. Static so App Intents (Siri,
/// Shortcuts), which run inside the app process, read the same store.
enum FitStore {
    /// Bumped whenever a model gains or loses an attribute. Written into
    /// backup files so an older app refuses a newer backup, and part of the
    /// stamp that triggers the pre-migration snapshot.
    static let schemaVersion = 3

    private static let schema = Schema([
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

    /// The store stays in the app's own Application Support folder. Without
    /// `groupContainer: .none` SwiftData would move to the App Group
    /// container as soon as the app is signed with one, and open an empty
    /// store there.
    private static let configuration = ModelConfiguration(
        schema: schema,
        isStoredInMemoryOnly: false,
        groupContainer: .none,
        cloudKitDatabase: .none
    )

    /// Where the SQLite file lives; backups read it and restores replace it.
    static var storeURL: URL { configuration.url }

    static let container: ModelContainer = {
        // A backup the user chose to restore replaces the store first.
        let restored = BackupFile.applyPendingRestore(storeURL: storeURL)
        // Copy the store aside before a schema change touches it; see StoreBackup.
        StoreBackup.backupIfSchemaChanged(modelNames: [
            "Exercise", "Workout", "WorkoutExercise", "WorkoutSet",
            "Routine", "RoutineExercise", "UserPlan", "BodyMetric", "ProgressPhoto",
            // Changes with `schemaVersion` so the backup fires even though
            // the model list is unchanged.
            "schema:v\(schemaVersion)",
        ], storeURL: storeURL)
        do {
            return try ModelContainer(for: schema, configurations: [configuration])
        } catch {
            // The restored store would not open: go back to what was there.
            if restored {
                BackupFile.rollBack(storeURL: storeURL)
                if let previous = try? ModelContainer(for: schema, configurations: [configuration]) {
                    return previous
                }
            }
            fatalError("Could not create ModelContainer: \(error)")
        }
    }()
}

@main
struct FitTrackApp: App {
    @StateObject private var proManager = ProManager()
    @StateObject private var healthKit = HealthKitService()
    @StateObject private var restoreFlow = RestoreFlow.shared
    @AppStorage(ThemeMode.storageKey) private var themeModeRaw = ThemeMode.defaultMode.rawValue
    @Environment(\.scenePhase) private var scenePhase

    init() {
        RestTimerNotifier.shared.install()
        WatchLink.shared.activate()
        // Lets Siri offer the user's routine names ("Start Day 1: Chest").
        FitTrackShortcuts.updateAppShortcutParameters()
    }

    var body: some Scene {
        WindowGroup {
            Group {
                if restoreFlow.isStaged {
                    // A restore is queued; nothing may touch the store now.
                    RestoreReadyView()
                } else {
                    ContentView()
                        .environmentObject(proManager)
                        .environmentObject(healthKit)
                        // Widgets and other fittrack:// links.
                        .onOpenURL { DeepLinkRouter.shared.handle($0) }
                }
            }
            .preferredColorScheme((ThemeMode(rawValue: themeModeRaw) ?? ThemeMode.defaultMode).colorScheme)
            .tint(Color.fitPrimary)
        }
        .modelContainer(FitStore.container)
        .onChange(of: scenePhase) { _, phase in
            // Keep the home-screen widget in step with the database.
            if (phase == .active || phase == .background) && !restoreFlow.isStaged {
                WidgetSnapshotWriter.refresh(context: FitStore.container.mainContext)
            }
        }
    }
}
