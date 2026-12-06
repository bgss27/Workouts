import SwiftUI
import SwiftData

struct RoutineListView: View {
    @Environment(\.modelContext) private var modelContext
    @Query(sort: \Routine.name) private var routines: [Routine]
    @State private var selectedDays: Int? = nil
    @State private var toastMessage: String?
    /// Routine being moved via the folder sheet.
    @State private var folderTarget: Routine?
    @State private var renamingFolder: String?
    @State private var renameText = ""
    @State private var collapsedFolders: Set<String> = []
    @State private var showNewRoutine = false
    @State private var editing: Routine?
    @State private var deleting: Routine?

    var filteredRoutines: [Routine] {
        routines.filter { r in
            guard let days = selectedDays else { return true }
            return r.daysPerWeek == days
        }
    }

    var programRoutines: [(String, [Routine])] {
        let grouped = Dictionary(grouping: filteredRoutines.filter { $0.programName != nil }) { $0.programName! }
        return grouped.sorted { $0.key < $1.key }
    }

    /// Built-in single-day routines. The user's own are listed separately.
    var standaloneRoutines: [Routine] {
        filteredRoutines.filter { $0.programName == nil && $0.isPreBuilt }
    }

    /// Routines the user built, duplicated or saved from a workout.
    var myRoutines: [Routine] {
        routines.filter { !$0.isPreBuilt && $0.programName == nil }
    }

    /// Standalone routines with no folder, listed first.
    var unfiledRoutines: [Routine] { standaloneRoutines.filter { $0.folder == nil } }

    /// Standalone routines grouped by folder, alphabetical.
    var folders: [(String, [Routine])] {
        Dictionary(grouping: standaloneRoutines.filter { $0.folder != nil }) { $0.folder! }
            .sorted { $0.key < $1.key }
    }

    /// Every folder name in use, for the move sheet.
    var allFolderNames: [String] { Array(Set(routines.compactMap(\.folder))).sorted() }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 16) {
                    // Days filter
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            PillChip(label: "All", selected: selectedDays == nil) { selectedDays = nil }
                            PillChip(label: "3-Day", selected: selectedDays == 3) { selectedDays = selectedDays == 3 ? nil : 3 }
                            PillChip(label: "5-Day", selected: selectedDays == 5) { selectedDays = selectedDays == 5 ? nil : 5 }
                            PillChip(label: "Single Day", selected: selectedDays == 0) { selectedDays = selectedDays == 0 ? nil : 0 }
                        }
                        .padding(.horizontal, Fit.gutter)
                    }

                    // The user's own routines; hidden only by the program filters.
                    if selectedDays == nil || selectedDays == 0 {
                        myRoutinesSection
                    }

                    // Programs
                    ForEach(programRoutines, id: \.0) { programName, days in
                        let sorted = days.sorted { $0.dayOrder < $1.dayOrder }
                        let daysCount = sorted.first?.daysPerWeek ?? 0

                        VStack(spacing: 8) {
                            // Program header
                            HStack {
                                VStack(alignment: .leading) {
                                    Text(programName).font(.headline)
                                    Text("\(daysCount)x/week · \(sorted.first?.difficulty.capitalized ?? "")")
                                        .font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
                                }
                                Spacer()
                                Button("Add to Plan") { addProgramToPlan(programName, sorted) }
                                    .buttonStyle(CompactButtonStyle(level: .tonal, size: .small))
                            }
                            .padding()
                            .fitCard(tint: Color.accentColor)

                            // Days
                            ForEach(sorted, id: \.self) { routine in
                                NavigationLink(destination: RoutineDetailView(routine: routine)) {
                                    HStack {
                                        VStack(alignment: .leading) {
                                            Text(routine.name).font(.fitRowTitle)
                                            Text(routine.routineDescription).font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
                                        }
                                        Spacer()
                                        Text("\(routine.exercises.count) ex").font(.fitSupporting).foregroundColor(.accentColor)
                                    }
                                    .padding(.horizontal, Fit.cardPadding)
                                    .padding(.vertical, 12)
                                    .fitCard()
                                }
                                .buttonStyle(.plain)
                                .padding(.leading, 16)
                            }
                        }
                        .padding(.horizontal, Fit.gutter)
                    }

                    // Standalone: unfiled first, then one collapsible group per folder.
                    if !standaloneRoutines.isEmpty {
                        VStack(alignment: .leading, spacing: 8) {
                            Text("Single Day Routines").font(.fitSectionTitle).padding(.horizontal, Fit.gutter)

                            ForEach(unfiledRoutines, id: \.self) { routine in
                                standaloneRow(routine)
                                    .padding(.horizontal, Fit.gutter)
                            }

                            ForEach(folders, id: \.0) { name, items in
                                folderHeader(name, count: items.count)
                                    .padding(.horizontal, Fit.gutter)
                                if !collapsedFolders.contains(name) {
                                    ForEach(items, id: \.self) { routine in
                                        standaloneRow(routine)
                                            .padding(.leading, 32)
                                            .padding(.trailing)
                                    }
                                }
                            }
                        }
                    }
                }
                .padding(.bottom, 16)
            }
            .scrollContentBackground(.hidden)
            .background(Color.fitBackground)
            .navigationTitle("Routines")
            .sheet(isPresented: $showNewRoutine) {
                RoutineEditorView(routine: nil) { _ in toastMessage = "Saved to My routines" }
            }
            .sheet(item: $editing) { routine in
                RoutineEditorView(routine: routine)
            }
            .alert("Delete routine?", isPresented: Binding(
                get: { deleting != nil },
                set: { if !$0 { deleting = nil } }
            ), presenting: deleting) { routine in
                Button("Delete", role: .destructive) {
                    withAnimation(FitMotion.snappy) { RoutineBuilder.delete(routine, context: modelContext) }
                }
                Button("Cancel", role: .cancel) {}
            } message: { _ in
                Text("It is also removed from My Plan. Your workout history is not affected.")
            }
            .sheet(item: $folderTarget) { routine in
                RoutineFolderSheet(routine: routine, existingFolders: allFolderNames)
                    .presentationDetents([.medium, .large])
            }
            .alert("Rename folder", isPresented: Binding(
                get: { renamingFolder != nil },
                set: { if !$0 { renamingFolder = nil } }
            )) {
                TextField("Folder name", text: $renameText)
                Button("Rename") { renameFolder() }
                Button("Cancel", role: .cancel) { renamingFolder = nil }
            }
            .overlay(alignment: .bottom) {
                if let msg = toastMessage {
                    Text(msg).font(.fitSupportingStrong).padding(12)
                        .background(.ultraThinMaterial).clipShape(Capsule())
                        .padding(.bottom, 20)
                        .onAppear {
                            DispatchQueue.main.asyncAfter(deadline: .now() + 2) { toastMessage = nil }
                        }
                }
            }
        }
    }

    // MARK: - Rows

    private var myRoutinesSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text("My routines").font(.fitSectionTitle)
                Spacer()
                Button {
                    showNewRoutine = true
                } label: {
                    Label("New routine", systemImage: "plus")
                }
                .buttonStyle(CompactButtonStyle(level: .primary, size: .small))
            }
            if myRoutines.isEmpty {
                Text("Build your own, or save a finished workout as a routine.")
                    .font(.fitSupporting)
                    .foregroundStyle(Color.fitOnSurfaceVariant)
            } else {
                ForEach(myRoutines, id: \.self) { routine in
                    standaloneRow(routine)
                }
            }
        }
        .padding(.horizontal, Fit.gutter)
    }

    private func standaloneRow(_ routine: Routine) -> some View {
        NavigationLink(destination: RoutineDetailView(routine: routine)) {
            HStack {
                VStack(alignment: .leading) {
                    Text(routine.name).font(.fitRowTitle)
                    Text(routine.routineDescription).font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
                    Text("\(routine.exercises.count) exercises").font(.fitMeta).foregroundColor(.accentColor)
                }
                Spacer()
                Button {
                    addStandaloneRoutineToPlan(routine)
                } label: {
                    Image(systemName: "plus").foregroundColor(.accentColor)
                }
            }
            .padding()
            .fitCard()
        }
        .buttonStyle(.plain)
        .contextMenu {
            if !routine.isPreBuilt {
                Button { editing = routine } label: { Label("Edit", systemImage: "pencil") }
            }
            Button {
                if RoutineBuilder.duplicate(routine, context: modelContext) != nil {
                    toastMessage = "Saved to My routines"
                }
            } label: { Label("Duplicate", systemImage: "plus.square.on.square") }
            if !routine.isPreBuilt {
                Button(role: .destructive) { deleting = routine } label: { Label("Delete", systemImage: "trash") }
            }
            Button { folderTarget = routine } label: {
                Label("Move to folder…", systemImage: "folder")
            }
            if routine.folder != nil {
                Button {
                    routine.folder = nil
                    try? modelContext.save()
                } label: {
                    Label("Remove from folder", systemImage: "folder.badge.minus")
                }
            }
        }
    }

    private func folderHeader(_ name: String, count: Int) -> some View {
        HStack(spacing: 8) {
            Button {
                withAnimation(FitMotion.snappy) {
                    if collapsedFolders.contains(name) { collapsedFolders.remove(name) } else { collapsedFolders.insert(name) }
                }
            } label: {
                HStack(spacing: 8) {
                    Image(systemName: collapsedFolders.contains(name) ? "chevron.right" : "chevron.down")
                        .font(.caption2.weight(.bold))
                        .foregroundStyle(Color.fitOnSurfaceVariant)
                    Image(systemName: "folder.fill").foregroundStyle(Color.fitPrimary)
                    Text(name).font(.subheadline.weight(.semibold))
                    Text("\(count)").font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
                    Spacer()
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            Menu {
                Button {
                    renameText = name
                    renamingFolder = name
                } label: { Label("Rename folder", systemImage: "pencil") }
            } label: {
                Image(systemName: "ellipsis.circle").foregroundStyle(Color.fitOnSurfaceVariant)
            }
        }
        .padding(.vertical, 6)
    }

    // MARK: - Actions

    private func renameFolder() {
        guard let old = renamingFolder else { return }
        let new = renameText.trimmingCharacters(in: .whitespacesAndNewlines)
        renamingFolder = nil
        guard !new.isEmpty, new != old else { return }
        for routine in routines where routine.folder == old {
            routine.folder = new
        }
        try? modelContext.save()
    }

    private func addProgramToPlan(_ name: String, _ routines: [Routine]) {
        // Clear existing plan
        let descriptor = FetchDescriptor<UserPlan>()
        if let existing = try? modelContext.fetch(descriptor) {
            existing.forEach { modelContext.delete($0) }
        }
        for routine in routines {
            let plan = UserPlan(routine: routine, programName: name, dayOrder: routine.dayOrder)
            modelContext.insert(plan)
        }
        try? modelContext.save()
        toastMessage = "\(name) added to My Plan"
    }

    private func addStandaloneRoutineToPlan(_ routine: Routine) {
        let plan = UserPlan(routine: routine)
        modelContext.insert(plan)
        try? modelContext.save()
        toastMessage = "\(routine.name) added to My Plan"
    }
}
