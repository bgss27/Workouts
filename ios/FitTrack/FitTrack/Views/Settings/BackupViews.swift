import SwiftUI
import SwiftData
import UIKit
import UniformTypeIdentifiers

// MARK: - Restore state

/// Set once a restore has been staged: the app then shows only
/// `RestoreReadyView` until it is closed, because the store on disk is about
/// to be replaced.
@MainActor
final class RestoreFlow: ObservableObject {
    static let shared = RestoreFlow()
    @Published var isStaged = false
}

/// The whole screen after a restore is staged.
struct RestoreReadyView: View {
    var body: some View {
        VStack(spacing: 16) {
            Image(systemName: "arrow.down.doc.fill")
                .fitScaledFont(56)
                .foregroundStyle(Color.fitPrimary)
            Text("Restore ready").font(.fitSectionTitle)
            Text("FitTrack needs to close. Open it again to finish.")
                .font(.fitSupporting)
                .foregroundStyle(Color.fitOnSurfaceVariant)
                .multilineTextAlignment(.center)
            Button("Close FitTrack") {
                // Go to the Home screen first so the close reads as intended.
                UIControl().sendAction(#selector(URLSessionTask.suspend), to: UIApplication.shared, for: nil)
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.6) { exit(0) }
            }
            .buttonStyle(PrimaryButtonStyle())
            .padding(.top, 8)
        }
        .padding(32)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Color.fitBackground)
    }
}

// MARK: - Settings rows

/// The two rows at the top of Settings → Data: back up to a file, restore
/// from a file. Free for everyone.
struct BackupRows: View {
    @Environment(\.modelContext) private var modelContext
    @State private var shareURL: BackupShare?
    @State private var showPicker = false
    @State private var pickedURL: URL?
    @State private var pickerGone = false
    @State private var prepared: BackupFile.Prepared?
    @State private var message: BackupMessage?
    @State private var workoutInProgress = WorkoutDraftStore.hasDraft

    // Each presentation hangs off exactly one row: attached to a container
    // they would be applied to both rows and none would show.
    var body: some View {
        row(
            icon: "arrow.up.doc",
            title: "Back up to a file",
            detail: "Everything in the app, saved as one file you keep. Progress photos are not included.",
            action: "Back up",
            run: backUp
        )
        .onAppear { workoutInProgress = WorkoutDraftStore.hasDraft }
        .sheet(item: $shareURL) { share in
            BackupShareSheet(url: share.url) { saved in
                try? FileManager.default.removeItem(at: share.url)
                if saved { message = BackupMessage(title: "Backup saved", text: "Keep the file somewhere safe, such as Files or iCloud Drive.") }
            }
        }
        .alert(item: $message) { message in
            Alert(title: Text(message.title), message: Text(message.text), dismissButton: .default(Text("OK")))
        }

        row(
            icon: "arrow.down.doc",
            title: "Restore from a file",
            detail: "Replaces what is in the app with a backup.",
            action: "Restore",
            run: {
                pickedURL = nil
                pickerGone = false
                showPicker = true
            }
        )
        // A document picker of its own, not `.fileImporter`: the Settings
        // form already has one for CSV, and a second one inside it never
        // opens. The file is read only once the picker has both reported it
        // and fully gone (the two arrive in either order), so the
        // confirmation sheet has room to appear.
        .sheet(isPresented: $showPicker, onDismiss: {
            pickerGone = true
            readPickedFile()
        }) {
            BackupFilePicker { url in
                pickedURL = url
                showPicker = false
                readPickedFile()
            }
            .ignoresSafeArea()
        }
        .sheet(item: $prepared) { backup in
            RestoreConfirmSheet(
                backup: backup,
                currentWorkouts: BackupFile.counts(in: modelContext).workouts,
                onRestore: { restore(backup) },
                onCancel: {
                    BackupFile.discard(backup)
                    prepared = nil
                }
            )
            .interactiveDismissDisabled()
        }
    }

    private func row(icon: String, title: String, detail: String, action: String, run: @escaping () -> Void) -> some View {
        HStack(spacing: 12) {
            Image(systemName: icon).foregroundColor(.accentColor)
            VStack(alignment: .leading) {
                Text(title).font(.fitRowTitle)
                Text(workoutInProgress ? "Finish or discard your workout first" : detail)
                    .font(.fitSupporting)
                    .foregroundColor(.fitOnSurfaceVariant)
            }
            Spacer()
            Button(action, action: run)
                .buttonStyle(CompactButtonStyle(level: .tonal, size: .small))
                .disabled(workoutInProgress)
        }
    }

    private func backUp() {
        do {
            let url = try BackupFile.makeBackup(
                context: modelContext,
                storeURL: FitStore.storeURL,
                schemaVersion: FitStore.schemaVersion
            )
            shareURL = BackupShare(url: url)
        } catch {
            message = BackupMessage(title: "Backup", text: error.localizedDescription)
        }
    }

    private func readPickedFile() {
        guard pickerGone, let url = pickedURL else { return }
        pickedURL = nil
        read(url)
    }

    private func read(_ url: URL) {
        let scoped = url.startAccessingSecurityScopedResource()
        defer {
            if scoped { url.stopAccessingSecurityScopedResource() }
            // The picker handed over a private copy; it is not needed again.
            try? FileManager.default.removeItem(at: url)
        }
        guard let data = try? Data(contentsOf: url) else {
            message = BackupMessage(title: "Restore", text: BackupFile.Failure.cannotRead.localizedDescription)
            return
        }
        do {
            prepared = try BackupFile.prepare(data: data, appSchemaVersion: FitStore.schemaVersion)
        } catch {
            message = BackupMessage(title: "Restore", text: error.localizedDescription)
        }
    }

    private func restore(_ backup: BackupFile.Prepared) {
        prepared = nil
        do {
            try BackupFile.stage(backup)
            RestoreFlow.shared.isStaged = true
        } catch {
            message = BackupMessage(title: "Restore", text: error.localizedDescription)
        }
    }
}

private struct BackupShare: Identifiable {
    let id = UUID()
    let url: URL
}

private struct BackupMessage: Identifiable {
    let id = UUID()
    let title: String
    let text: String
}

/// Share sheet that reports whether the user actually saved or sent the file.
private struct BackupShareSheet: UIViewControllerRepresentable {
    let url: URL
    let onFinish: (Bool) -> Void

    func makeUIViewController(context: Context) -> UIActivityViewController {
        let controller = UIActivityViewController(activityItems: [url], applicationActivities: nil)
        controller.completionWithItemsHandler = { _, completed, _, _ in onFinish(completed) }
        return controller
    }

    func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}
}

/// The system file browser, handing back a private copy of the picked file.
private struct BackupFilePicker: UIViewControllerRepresentable {
    let onPick: (URL) -> Void

    func makeCoordinator() -> Coordinator { Coordinator(onPick: onPick) }

    func makeUIViewController(context: Context) -> UIDocumentPickerViewController {
        // Any file may be picked; it is judged by its contents.
        let picker = UIDocumentPickerViewController(forOpeningContentTypes: [.item], asCopy: true)
        picker.delegate = context.coordinator
        picker.allowsMultipleSelection = false
        return picker
    }

    func updateUIViewController(_ controller: UIDocumentPickerViewController, context: Context) {}

    final class Coordinator: NSObject, UIDocumentPickerDelegate {
        let onPick: (URL) -> Void
        init(onPick: @escaping (URL) -> Void) { self.onPick = onPick }

        func documentPicker(_ controller: UIDocumentPickerViewController, didPickDocumentsAt urls: [URL]) {
            if let url = urls.first { onPick(url) }
        }
    }
}

// MARK: - Confirmation

/// What is in the picked backup, and the warning that it replaces what is
/// in the app now.
private struct RestoreConfirmSheet: View {
    let backup: BackupFile.Prepared
    let currentWorkouts: Int
    let onRestore: () -> Void
    let onCancel: () -> Void

    var body: some View {
        let counts = backup.header.counts
        NavigationStack {
            Form {
                Section {
                    LabeledContent("Backup from", value: backup.header.createdAt.formatted(date: .abbreviated, time: .shortened))
                    LabeledContent("Workouts", value: "\(counts.workouts)")
                    LabeledContent("Routines", value: "\(counts.routines)")
                    if counts.customExercises > 0 {
                        LabeledContent("Custom exercises", value: "\(counts.customExercises)")
                    }
                    if counts.bodyMetrics > 0 {
                        LabeledContent("Body check-ins", value: "\(counts.bodyMetrics)")
                    }
                }
                Section {
                    Label {
                        Text("This replaces everything in the app now (\(ActiveWorkoutView.plural(currentWorkouts, "workout"))).")
                    } icon: {
                        Image(systemName: "exclamationmark.triangle.fill")
                    }
                    .font(.subheadline)
                    .foregroundStyle(Color.fitTrackWarning)
                } footer: {
                    Text("Progress photos are not part of a backup. FitTrack closes to finish the restore.")
                }
                Section {
                    Button(role: .destructive, action: onRestore) {
                        Text("Restore").frame(maxWidth: .infinity)
                    }
                }
            }
            .scrollContentBackground(.hidden)
            .background(Color.fitBackground)
            .navigationTitle("Restore backup")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel", action: onCancel) }
            }
        }
    }
}
