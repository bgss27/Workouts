import SwiftUI
import SwiftData

/// Build a new routine or change one of the user's own: name, description,
/// and an ordered list of exercises with sets and a target each. Built-in
/// routines never come here; they are duplicated first.
struct RoutineEditorView: View {
    /// nil for a new routine.
    let routine: Routine?
    var onSaved: (Routine) -> Void = { _ in }

    @Environment(\.modelContext) private var modelContext
    @Environment(\.dismiss) private var dismiss

    @State private var name: String
    @State private var details: String
    @State private var items: [RoutineBuilder.Item]
    @State private var showPicker = false
    @State private var showDiscard = false

    private let startName: String
    private let startDetails: String
    private let startItems: [RoutineBuilder.Item]

    init(routine: Routine?, onSaved: @escaping (Routine) -> Void = { _ in }) {
        self.routine = routine
        self.onSaved = onSaved
        let lines = routine.map(RoutineBuilder.items(of:)) ?? []
        startName = routine?.name ?? ""
        startDetails = routine?.routineDescription ?? ""
        startItems = lines
        _name = State(initialValue: startName)
        _details = State(initialValue: startDetails)
        _items = State(initialValue: lines)
    }

    private var isDirty: Bool { name != startName || details != startDetails || items != startItems }

    private var canSave: Bool {
        !name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && !items.isEmpty
    }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    TextField("Name", text: $name)
                        .textInputAutocapitalization(.words)
                    TextField("Description (optional)", text: $details, axis: .vertical)
                        .lineLimit(1...3)
                }

                Section {
                    ForEach($items) { $item in
                        ItemRow(item: $item)
                    }
                    .onMove { items.move(fromOffsets: $0, toOffset: $1) }
                    .onDelete { items.remove(atOffsets: $0) }

                    Button {
                        showPicker = true
                    } label: {
                        Label("Add exercise", systemImage: "plus.circle.fill")
                    }
                } header: {
                    Text("Exercises")
                } footer: {
                    if items.isEmpty {
                        Text("Add at least one exercise to save the routine.")
                    } else {
                        Text("Drag the handles to reorder.")
                    }
                }
            }
            // Always in edit mode: the drag handles and delete buttons are the
            // point of this screen.
            .environment(\.editMode, .constant(.active))
            .scrollContentBackground(.hidden)
            .background(Color.fitBackground)
            .navigationTitle(routine == nil ? "New routine" : "Edit routine")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") {
                        if isDirty { showDiscard = true } else { dismiss() }
                    }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save", action: save).disabled(!canSave)
                }
            }
            .confirmationDialog("Discard changes?", isPresented: $showDiscard, titleVisibility: .visible) {
                Button("Discard", role: .destructive) { dismiss() }
                Button("Keep editing", role: .cancel) {}
            }
            .sheet(isPresented: $showPicker) {
                ExerciseMultiPicker(alreadyAdded: Set(items.map { $0.exercise.persistentModelID })) { picked in
                    withAnimation(FitMotion.snappy) {
                        items.append(contentsOf: picked.map {
                            RoutineBuilder.Item(exercise: $0, target: RoutineBuilder.defaultTarget(for: $0))
                        })
                    }
                }
            }
        }
        .interactiveDismissDisabled(isDirty)
    }

    private func save() {
        guard let saved = RoutineBuilder.save(
            name: name, description: details, items: items, into: routine, context: modelContext
        ) else { return }
        FitHaptics.success()
        onSaved(saved)
        dismiss()
    }
}

/// One exercise of the routine: name, sets stepper and target field.
private struct ItemRow: View {
    @Binding var item: RoutineBuilder.Item

    private var unit: String {
        let mode = item.exercise.trackingMode
        if mode.usesReps { return "reps" }
        if mode.usesDuration { return "sec" }
        return ""
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            VStack(alignment: .leading, spacing: 2) {
                Text(item.exercise.name).font(.fitRowTitle)
                Text(item.exercise.muscleGroup.displayName)
                    .font(.fitSupporting)
                    .foregroundStyle(Color.fitOnSurfaceVariant)
            }
            HStack(spacing: 12) {
                Stepper(value: $item.sets, in: RoutineBuilder.setRange) {
                    Text(ActiveWorkoutView.plural(item.sets, "set"))
                        .font(.fitSupportingStrong)
                        .monospacedDigit()
                }
                .fixedSize()
                Spacer(minLength: 0)
                if !unit.isEmpty {
                    TextField("8-12", text: $item.target)
                        .keyboardType(.numbersAndPunctuation)
                        .multilineTextAlignment(.trailing)
                        .font(.fitSupportingStrong)
                        .frame(maxWidth: 72)
                        .accessibilityLabel("Target \(unit)")
                    Text(unit).font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
                }
            }
        }
        .padding(.vertical, 4)
    }
}

/// Searchable exercise library where several exercises can be ticked before
/// returning.
struct ExerciseMultiPicker: View {
    /// Exercises already in the routine, shown as "Added".
    let alreadyAdded: Set<PersistentIdentifier>
    let onAdd: ([Exercise]) -> Void

    @Environment(\.dismiss) private var dismiss
    @Query(sort: \Exercise.name) private var exercises: [Exercise]
    @State private var search = ""
    @State private var group: MuscleGroup?
    /// In the order they were ticked, which becomes their order in the routine.
    @State private var picked: [Exercise] = []

    private var filtered: [Exercise] {
        exercises.filter { exercise in
            (group == nil || exercise.muscleGroup == group)
                && (search.isEmpty || exercise.name.localizedCaseInsensitiveContains(search))
        }
    }

    var body: some View {
        NavigationStack {
            List {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        PillChip(label: "All", selected: group == nil) { group = nil }
                        ForEach(MuscleGroup.allCases) { option in
                            PillChip(label: option.displayName, selected: group == option) {
                                group = group == option ? nil : option
                            }
                        }
                    }
                    .padding(.horizontal, Fit.gutter)
                }
                .listRowInsets(EdgeInsets())
                .listRowBackground(Color.clear)

                ForEach(filtered, id: \.persistentModelID) { exercise in
                    let isPicked = picked.contains { $0 === exercise }
                    Button {
                        FitHaptics.selection()
                        if isPicked { picked.removeAll { $0 === exercise } } else { picked.append(exercise) }
                    } label: {
                        HStack(spacing: 12) {
                            VStack(alignment: .leading) {
                                Text(exercise.name).foregroundStyle(Color.primary)
                                Text(alreadyAdded.contains(exercise.persistentModelID)
                                     ? "\(exercise.muscleGroup.displayName) · Added"
                                     : exercise.muscleGroup.displayName)
                                    .font(.fitSupporting)
                                    .foregroundStyle(Color.fitOnSurfaceVariant)
                            }
                            Spacer()
                            Image(systemName: isPicked ? "checkmark.circle.fill" : "circle")
                                .foregroundStyle(isPicked ? Color.fitPrimary : Color.fitOnSurfaceVariant)
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(isPicked ? .isSelected : [])
                }
            }
            .listStyle(.plain)
            .searchable(text: $search, prompt: "Search exercises")
            .scrollContentBackground(.hidden)
            .background(Color.fitBackground)
            .navigationTitle("Add exercises")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(picked.isEmpty ? "Add" : "Add (\(picked.count))") {
                        onAdd(picked)
                        dismiss()
                    }
                    .disabled(picked.isEmpty)
                }
            }
        }
    }
}

// MARK: - Save a workout as a routine

extension View {
    /// The name prompt for "Save as routine". `onSave` receives the name typed.
    func saveAsRoutinePrompt(isPresented: Binding<Bool>, name: Binding<String>, onSave: @escaping (String) -> Void) -> some View {
        alert("Save as routine", isPresented: isPresented) {
            TextField("Name", text: name)
                .textInputAutocapitalization(.words)
            Button("Save") { onSave(name.wrappedValue) }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("It will appear under My routines.")
        }
    }
}
