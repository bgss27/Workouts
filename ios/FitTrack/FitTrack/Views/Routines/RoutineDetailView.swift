import SwiftUI
import SwiftData

struct RoutineDetailView: View {
    let routine: Routine
    @Environment(\.modelContext) private var modelContext
    @Environment(\.dismiss) private var dismiss
    @AppStorage(RestTimerNotifier.defaultRestKey) private var defaultRestSeconds = 90
    @State private var showEditor = false
    @State private var showDelete = false
    @State private var copied = false

    var body: some View {
        List {
            Section {
                Text(routine.routineDescription)
                HStack {
                    Label(routine.difficulty.capitalized, systemImage: "speedometer")
                    Spacer()
                    Label("\(routine.exercises.count) exercises", systemImage: "dumbbell.fill")
                }
                .font(.fitSupporting)
                if routine.daysPerWeek > 0 {
                    Label("\(routine.daysPerWeek)x/week", systemImage: "calendar")
                        .font(.fitSupporting)
                }
                if let program = routine.programName {
                    Label("Part of: \(program)", systemImage: "folder")
                        .font(.fitSupporting).foregroundColor(.fitOnSurfaceVariant)
                }
                if let folder = routine.folder {
                    Label("Folder: \(folder)", systemImage: "folder.fill")
                        .font(.fitSupporting).foregroundColor(.fitOnSurfaceVariant)
                }
            }

            Section {
                ForEach(routine.exercises.sorted { $0.orderIndex < $1.orderIndex }, id: \.self) { re in
                    VStack(alignment: .leading, spacing: 8) {
                        HStack {
                            VStack(alignment: .leading) {
                                Text(re.exercise?.name ?? "Unknown").font(.subheadline)
                                Text(re.exercise?.muscleGroup.displayName ?? "").font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
                            }
                            Spacer()
                            VStack(alignment: .trailing) {
                                Text("\(re.suggestedSets) sets").font(.subheadline).foregroundColor(.accentColor)
                                Text(targetLabel(re)).font(.fitSupporting)
                            }
                        }
                        HStack(spacing: 8) {
                            RestDurationPicker(seconds: restBinding(re), defaultSeconds: defaultRestSeconds > 0 ? defaultRestSeconds : 90)
                            if let note = re.exercise?.notes {
                                Label(note, systemImage: "note.text")
                                    .font(.fitSupporting)
                                    .foregroundStyle(Color.fitOnSurfaceVariant)
                                    .lineLimit(1)
                            }
                        }
                    }
                    .padding(.vertical, 2)
                }
            } header: {
                Text("Exercises")
            } footer: {
                Text("Rest applies after each set of that exercise. \"Default\" follows the length in Settings.")
            }
        }
        .scrollContentBackground(.hidden)
        .background(Color.fitBackground)
        .navigationTitle(routine.name)
        .toolbar {
            ToolbarItemGroup(placement: .topBarTrailing) {
                Menu {
                    if !routine.isPreBuilt {
                        Button { showEditor = true } label: { Label("Edit", systemImage: "pencil") }
                    }
                    Button {
                        copied = RoutineBuilder.duplicate(routine, context: modelContext) != nil
                    } label: { Label("Duplicate", systemImage: "plus.square.on.square") }
                    if !routine.isPreBuilt {
                        Button(role: .destructive) { showDelete = true } label: { Label("Delete", systemImage: "trash") }
                    }
                } label: {
                    Label("More", systemImage: "ellipsis.circle")
                }
                NavigationLink(destination: ActiveWorkoutView(routine: routine)) {
                    Label("Start", systemImage: "play.fill")
                }
            }
        }
        .sheet(isPresented: $showEditor) { RoutineEditorView(routine: routine) }
        .alert("Delete routine?", isPresented: $showDelete) {
            Button("Delete", role: .destructive) {
                dismiss()
                RoutineBuilder.delete(routine, context: modelContext)
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("It is also removed from My Plan. Your workout history is not affected.")
        }
        .alert("Saved to My routines", isPresented: $copied) {
            Button("OK", role: .cancel) {}
        } message: {
            Text("\"\(routine.name) copy\" can be edited from the Routines list.")
        }
    }

    /// "8-12 reps" for lifts, "30-60 sec" for holds, bare value for distance work.
    private func targetLabel(_ re: RoutineExercise) -> String {
        let mode = re.exercise?.trackingMode ?? .weightReps
        if mode.usesReps { return "\(re.suggestedReps) reps" }
        if mode.usesDuration { return "\(re.suggestedReps) sec" }
        return re.suggestedReps
    }

    /// Writes straight through to the routine so the next workout picks it up.
    private func restBinding(_ re: RoutineExercise) -> Binding<Int?> {
        Binding(
            get: { re.restSeconds },
            set: { newValue in
                re.restSeconds = newValue
                try? modelContext.save()
            }
        )
    }
}
