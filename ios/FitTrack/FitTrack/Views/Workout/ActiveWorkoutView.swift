import SwiftUI
import SwiftData
import UIKit
import AudioToolbox
import AVFoundation

struct ActiveWorkoutView: View {
    @Environment(\.modelContext) private var modelContext
    @Environment(\.dismiss) private var dismiss
    @EnvironmentObject private var healthKit: HealthKitService
    @AppStorage("profile_weightUnit") private var storedWeightUnit = "kg"
    @Query(sort: \Exercise.name) private var allExercises: [Exercise]

    /// Snapshotted at workout start — if the user flips the Settings unit
    /// mid-session, the in-flight workout keeps using the original unit so
    /// already-entered numbers aren't reinterpreted.
    @State private var weightUnit: String = "kg"

    let routine: Routine?
    /// Hand-picked exercises to seed the workout with — used by the "Home
    /// Workout" generator, which builds an ad-hoc session without persisting
    /// a routine. Ignored when `routine` is set; otherwise loaded in order.
    let initialExercises: [Exercise]
    /// A draft saved by a previous process that was killed mid-workout.
    /// When set, the view re-attaches to that open `Workout` row instead of
    /// starting a new one.
    let resumeDraft: WorkoutDraft?

    init(routine: Routine?, initialExercises: [Exercise] = [], resumeDraft: WorkoutDraft? = nil) {
        self.routine = routine
        self.initialExercises = initialExercises
        self.resumeDraft = resumeDraft
    }

    @State private var workout: Workout?
    @State private var exerciseEntries: [ExerciseEntry] = []
    /// Set once the workout is saved — drives the summary / celebration overlay.
    @State private var finishedSummary: WorkoutShareSummary?
    @State private var celebrationPRs: [PRResult] = []
    @State private var showExercisePicker = false
    @State private var showFinishAlert = false
    @State private var showDiscardAlert = false
    @State private var searchText = ""
    @State private var selectedGroup: MuscleGroup?

    struct ExerciseEntry: Identifiable, Equatable {
        let id = UUID()
        var exercise: Exercise
        var sets: [SetEntry]
        /// Non-nil when this exercise is part of a superset; shared with peers.
        var supersetGroup: Int? = nil
        /// User tapped Done on this exercise. Purely a progress marker so the
        /// list shows what's left; sets stay editable after Reopen.
        var isFinished: Bool = false
        /// Rest after each set; nil = the global default from Settings.
        var restSeconds: Int? = nil
        /// Last session's working sets, for the "Prev 60 × 8" ghost hints.
        var previousSets: [PreviousSet] = []
        /// Routine rep prescription ("8-12") used by the progression advisor.
        var targetReps: String? = nil
        /// Next-session target from the progression advisor; nil when there is
        /// no history or the exercise isn't weight × reps.
        var progression: ProgressionSuggestion? = nil

        var mode: TrackingMode { exercise.trackingMode }
        var workingSets: [SetEntry] { sets.filter { $0.setType.countsAsWorking } }
        var completedWorkingSets: Int { workingSets.filter(\.isCompleted).count }
    }

    struct SetEntry: Identifiable, Equatable {
        let id = UUID()
        var weight: String = ""
        var reps: String = ""
        /// Typed as "m:ss" or seconds; only used by timed modes.
        var duration: String = ""
        /// Typed in the display distance unit; only used by distance modes.
        var distance: String = ""
        var setType: SetType = .working
        var isWarmup: Bool { setType == .warmup }
        /// RPE 6-10. nil = unrated. Warmup sets are conventionally not rated.
        var rpe: Int? = nil
        /// Whether the user has marked this set as done. Auto-toggles on when
        /// weight + reps are both valid for a non-warmup set, but the user can
        /// tap the leading button to manually toggle it back off and edit.
        var isCompleted: Bool = false

        /// Every field the mode uses is still blank (ghost hint shows).
        func isBlank(for mode: TrackingMode) -> Bool {
            (!mode.usesWeight || weight.isEmpty) && (!mode.usesReps || reps.isEmpty)
                && (!mode.usesDuration || duration.isEmpty) && (!mode.usesDistance || distance.isEmpty)
        }

        /// Saveable: every field the mode uses parses to a positive value.
        /// For weight × reps a blank weight means bodyweight (stored as 0).
        func isValid(for mode: TrackingMode) -> Bool {
            switch mode {
            case .weightReps:
                let weightOK = weight.trimmingCharacters(in: .whitespaces).isEmpty || (Double(weight) ?? -1) >= 0
                return (Int(reps) ?? 0) > 0 && weightOK
            default:
                if mode.usesWeight && (Double(weight) ?? 0) <= 0 { return false }
                if mode.usesDuration && (DurationFormat.parse(duration) ?? 0) <= 0 { return false }
                if mode.usesDistance && (Double(distance) ?? 0) <= 0 { return false }
                return true
            }
        }

        /// A new row for "Add set": same numbers as the row above, not ticked.
        static func copying(_ last: SetEntry?) -> SetEntry {
            guard let last else { return SetEntry() }
            return SetEntry(weight: last.weight, reps: last.reps, duration: last.duration, distance: last.distance)
        }
    }

    /// One text field of one set row, for keyboard focus and the Next button.
    struct FieldID: Hashable {
        enum Field: Hashable { case weight, reps, duration, distance }
        let set: UUID
        let field: Field
    }

    /// The fields a mode shows, in tab order.
    static func fields(for mode: TrackingMode) -> [FieldID.Field] {
        var out: [FieldID.Field] = []
        if mode.usesWeight { out.append(.weight) }
        if mode.usesReps { out.append(.reps) }
        if mode.usesDuration { out.append(.duration) }
        if mode.usesDistance { out.append(.distance) }
        return out
    }

    /// Something the Undo bar can put back.
    private enum UndoAction {
        case exercise(ExerciseEntry, index: Int)
        case set(SetEntry, exerciseID: UUID, index: Int)

        var message: String {
            switch self {
            case .exercise(let entry, _): return "\(entry.exercise.name) removed"
            case .set: return "Set removed"
            }
        }
    }

    private let guidance = TimeOfDayAdvisor.getGuidance()
    @State private var showTips = false
    /// Per-workout dismissal of the warmup banner. Resets between workouts.
    @State private var warmupDismissed = false

    @State private var restTimerEndsAt: Date?
    /// When the running rest began, for the rest bar's progress line.
    @State private var restStartedAt: Date?
    @State private var showRestTimer = false
    @State private var showPlateCalc = false

    /// Global default rest from Settings; a per-exercise value wins.
    @AppStorage(RestTimerNotifier.defaultRestKey) private var defaultRestSeconds = 90
    /// Settings → Workout → Progression targets.
    @AppStorage(ProgressionAdvisor.prefKey) private var progressionTargets = true
    /// Exercise the running rest timer belongs to, for the lock-screen alert.
    @State private var restExerciseName: String?
    /// When non-nil, the note sheet is open for this exercise entry.
    @State private var noteTarget: NoteTarget?
    private struct NoteTarget: Identifiable { let id: UUID }

    private var effectiveDefaultRest: Int { defaultRestSeconds > 0 ? defaultRestSeconds : 90 }

    /// Any completed working set restarts the rest timer to this exercise's
    /// rest length (or the global default). If the user is moving through a
    /// superset / new exercise mid-rest, that's the signal their previous
    /// rest is over (parity with Android).
    private func autoStartRestTimer(for entry: ExerciseEntry) {
        restExerciseName = entry.exercise.name
        let seconds = entry.restSeconds ?? effectiveDefaultRest
        restStartedAt = Date()
        restTimerEndsAt = Date().addingTimeInterval(TimeInterval(seconds))
    }
    /// Exercises whose "How to" section (cue points + form images) is open.
    @State private var howToExpanded: Set<UUID> = []
    /// When non-nil, the swap sheet is open for this exercise entry.
    @State private var swapTarget: SwapTarget?
    /// Last removal, restorable from the Undo bar for a few seconds.
    @State private var undoAction: UndoAction?
    @State private var undoToken = UUID()
    /// Exercise awaiting a "Remove?" confirmation (it has ticked sets).
    @State private var removeTarget: RemoveTarget?
    private struct RemoveTarget: Identifiable { let id: UUID; let name: String; let tickedSets: Int }
    /// Settings → Workout → Keep screen awake during workouts.
    @AppStorage("keep_screen_awake") private var keepScreenAwake = true
    @FocusState private var focusedField: FieldID?

    /// Accordion: only one exercise's set inputs are visible at a time. It
    /// only ever moves on an explicit tap (header, Done, or adding an
    /// exercise) — never because a set got filled in, which used to yank the
    /// card closed under the user's thumb after the first set.
    @State private var expandedExerciseID: UUID?

    private struct SwapTarget: Identifiable { let id: UUID }

    private var finishedCount: Int { exerciseEntries.filter(\.isFinished).count }
    private var loggedSetCount: Int { exerciseEntries.reduce(0) { $0 + $1.completedWorkingSets } }

    var body: some View {
        NavigationStack {
            watchSync(alerts(sheets(chrome(
                workoutList.safeAreaInset(edge: .bottom) { bottomBar }
            ))))
        }
    }

    // The screen is assembled in stages (list, bottom bar, chrome, sheets,
    // alerts) so the type-checker never sees one giant modifier chain.

    private var workoutList: some View {
        List {
            // Elapsed time / progress strip.
            if let workout {
                Section {
                    StatusStrip(
                        startTime: workout.startTime,
                        finished: finishedCount,
                        total: exerciseEntries.count,
                        sets: loggedSetCount
                    )
                    .listRowInsets(EdgeInsets())
                    .listRowBackground(Color.clear)
                }
            }

            // Time-of-day guidance banner (with warmup recommendations).
            // Hidden entirely once the user dismisses it for this workout.
            if !warmupDismissed {
            Section {
                DisclosureGroup(isExpanded: $showTips) {
                    Text(guidance.warmupAdvice.description)
                        .font(.fitSupporting)
                        .foregroundColor(.fitOnSurfaceVariant)
                        .padding(.bottom, 4)

                    let muscleGroups = exerciseEntries.map { $0.exercise.muscleGroup }
                    ForEach(WarmupCatalog.forMuscleGroups(muscleGroups)) { section in
                        WarmupSectionView(section: section)
                            .padding(.top, 4)
                    }

                    Text("Other tips")
                        .font(.fitSupportingStrong)
                        .foregroundColor(.fitOnSurfaceVariant)
                        .padding(.top, 8)
                    ForEach(guidance.detailedTips, id: \.self) { tip in
                        HStack(alignment: .top, spacing: 6) {
                            Text("•").font(.fitSupporting)
                            Text(tip).font(.fitSupporting).foregroundColor(.fitOnSurfaceVariant)
                        }
                    }

                    if guidance.intensityModifier < 1.0 {
                        Text("Suggested intensity: \(Int(guidance.intensityModifier * 100))% of usual weight")
                            .font(.fitSupportingStrong)
                            .foregroundColor(.accentColor)
                            .padding(.top, 4)
                    }

                    Button("Skip warmup") { warmupDismissed = true }
                        .font(.fitSupporting)
                        .padding(.top, 8)
                        .frame(maxWidth: .infinity, alignment: .trailing)
                } label: {
                    HStack(spacing: 8) {
                        Image(systemName: guidance.timeOfDay.icon)
                            .foregroundColor(.accentColor)
                        Text(guidance.tip)
                            .font(.fitSupportingStrong)
                        Spacer(minLength: 0)
                        Button {
                            warmupDismissed = true
                        } label: {
                            Image(systemName: "xmark.circle.fill")
                                .font(.fitSupporting)
                                .foregroundColor(.fitOnSurfaceVariant)
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            .listRowBackground(Color.fitSurfaceLow)
            }

            ForEach($exerciseEntries) { $entry in
                Section {
                    // Accordion: only the active exercise shows its body.
                    // Order: chips, target, (how-to when opened), sets, footer —
                    // so the set rows are on screen without scrolling.
                    if expandedExerciseID == entry.id {
                        exerciseControls($entry)
                        if howToExpanded.contains(entry.id) {
                            HowToSection(exerciseName: entry.exercise.name)
                        }
                        setRows($entry)
                        cardFooter($entry)
                    }
                } header: {
                    exerciseHeader(entry)
                }
                .listRowBackground(Color.fitSurfaceLow)
            }

            // Breathing room above the bottom action bar.
            Section { Color.clear.frame(height: 56).listRowBackground(Color.clear) }
        }
        .listStyle(.insetGrouped)
        .scrollContentBackground(.hidden)
        .background(Color.fitBackground)
        .scrollDismissesKeyboard(.interactively)
    }

    private var bottomBar: some View {
        VStack(spacing: 8) {
            if let undoAction {
                UndoBar(message: undoAction.message) { performUndo() }
                    .transition(.move(edge: .bottom).combined(with: .opacity))
            }
            if let endsAt = restTimerEndsAt {
                RestBar(
                    endsAt: endsAt,
                    startedAt: restStartedAt,
                    exerciseName: restExerciseName,
                    onAdjust: { FitHaptics.selection(); adjustRest(by: $0) },
                    onSkip: { restTimerEndsAt = nil },
                    onOpen: { showRestTimer = true }
                )
                .transition(.move(edge: .bottom).combined(with: .opacity))
            }
            // Side by side while both labels fit on one line; stacked once
            // the text size is too large for that.
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 10) {
                    addExerciseButton.fixedSize(horizontal: true, vertical: false)
                    finishButton
                }
                VStack(spacing: 8) {
                    finishButton
                    addExerciseButton
                }
            }
        }
        .padding(.horizontal, Fit.gutter)
        .padding(.vertical, 10)
        .background(.bar)
        .animation(FitMotion.snappy, value: undoToken)
        .animation(FitMotion.snappy, value: restTimerEndsAt == nil)
    }

    private var addExerciseButton: some View {
        Button { showExercisePicker = true } label: {
            Label("Add exercise", systemImage: "plus")
        }
        .buttonStyle(TonalButtonStyle())
    }

    private var finishButton: some View {
        Button { showFinishAlert = true } label: {
            Label("Finish", systemImage: "flag.checkered")
        }
        .buttonStyle(PrimaryButtonStyle())
    }

    private func chrome<V: View>(_ content: V) -> some View {
        content
            .navigationTitle(routine?.name ?? "Workout")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Discard") { showDiscardAlert = true }
                }
                ToolbarItem(placement: .navigationBarTrailing) {
                    // The countdown itself lives in the docked rest bar.
                    Button { showRestTimer = true } label: {
                        Image(systemName: restTimerEndsAt == nil ? "timer" : "timer.circle.fill")
                    }
                    .accessibilityLabel("Rest timer")
                }
                ToolbarItemGroup(placement: .keyboard) {
                    Spacer()
                    Button("Next") { advanceFocus() }
                    Button("Done") { focusedField = nil }
                        .fontWeight(.semibold)
                }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button { showPlateCalc = true } label: {
                        Image(systemName: "function")
                    }
                    .accessibilityLabel("Plate calculator")
                }
            }
            .onAppear {
                startWorkout()
                UIApplication.shared.isIdleTimerDisabled = keepScreenAwake
            }
            .onDisappear { UIApplication.shared.isIdleTimerDisabled = false }
            // Mirror every change to the draft store so a background kill
            // between sets loses nothing.
            .onChange(of: exerciseEntries) { _, _ in persistDraft() }
            // Fire a beep + success haptic the moment the rest timer hits 0,
            // independent of whether the sheet is open. `task(id:)` cancels
            // and restarts when the user picks a new preset or completes
            // another set (which restarts the timer).
            .task(id: restTimerEndsAt) {
                guard let endsAt = restTimerEndsAt else { return }
                // A light tick at 3, 2 and 1 seconds left, then the alert.
                for secondsLeft in [3.0, 2.0, 1.0, 0.0] {
                    let delay = endsAt.timeIntervalSinceNow - secondsLeft
                    // Already past this mark (short rest, or back from the
                    // background): skip the tick, never the alert.
                    if delay < -0.5 && secondsLeft > 0 { continue }
                    if delay > 0 {
                        do { try await Task.sleep(for: .seconds(delay)) }
                        catch { return }
                    }
                    guard !Task.isCancelled else { return }
                    if secondsLeft > 0, UIApplication.shared.applicationState == .active {
                        FitHaptics.tick()
                    }
                }
                playRestTimerEndAlert()
                // Leave "0:00" up briefly, then retire the rest bar.
                try? await Task.sleep(for: .seconds(3))
                if !Task.isCancelled, restTimerEndsAt == endsAt { restTimerEndsAt = nil }
            }
    }

    private func sheets<V: View>(_ content: V) -> some View {
        content
            .sheet(isPresented: $showExercisePicker) { exercisePickerSheet }
            .sheet(isPresented: $showRestTimer) {
                RestTimerSheet(endsAt: $restTimerEndsAt)
                    .presentationDetents([.medium])
            }
            .sheet(isPresented: $showPlateCalc) {
                PlateCalculatorSheet(defaultUnit: weightUnit == "lbs" ? .lb : .kg)
                    .presentationDetents([.medium, .large])
            }
            .sheet(item: $swapTarget) { target in
                if let idx = exerciseEntries.firstIndex(where: { $0.id == target.id }) {
                    SwapExerciseSheet(
                        target: exerciseEntries[idx].exercise,
                        excludedIds: Set(exerciseEntries.map { $0.exercise.persistentModelID }),
                        allExercises: allExercises,
                        onPick: { picked in
                            swapExercise(at: idx, with: picked)
                            swapTarget = nil
                        }
                    )
                }
            }
            .sheet(item: $noteTarget) { target in
                if let entry = exerciseEntries.first(where: { $0.id == target.id }) {
                    ExerciseNoteSheet(exerciseName: entry.exercise.name, text: entry.exercise.notes ?? "") { note in
                        entry.exercise.notes = note
                        try? modelContext.save()
                    }
                }
            }
            // Mirror the in-app timer to a local notification so the alert
            // reaches a locked phone; nil cancels it.
            .onChange(of: restTimerEndsAt) { old, endsAt in
                // A timer started from the presets sheet, or from nothing, is
                // a new rest; ±15 on the bar keeps the original start.
                if endsAt == nil {
                    restStartedAt = nil
                } else if old == nil || showRestTimer || restStartedAt == nil {
                    restStartedAt = Date()
                }
                if let endsAt {
                    RestTimerNotifier.shared.schedule(endsAt: endsAt, exerciseName: restExerciseName)
                } else {
                    RestTimerNotifier.shared.cancel()
                }
            }
    }

    private func alerts<V: View>(_ content: V) -> some View {
        content
            .alert(finishCounts.total == 0 ? "Nothing to save" : "Finish workout?", isPresented: $showFinishAlert) {
                finishButtons
            } message: {
                Text(finishMessage)
            }
            .alert(
                "Remove \(removeTarget?.name ?? "exercise")?",
                isPresented: Binding(get: { removeTarget != nil }, set: { if !$0 { removeTarget = nil } }),
                presenting: removeTarget
            ) { target in
                Button("Remove", role: .destructive) { removeExercise(target.id) }
                Button("Cancel", role: .cancel) {}
            } message: { target in
                Text("Its \(Self.plural(target.tickedSets, "logged set")) will be removed.")
            }
            .alert("Discard Workout?", isPresented: $showDiscardAlert) {
                Button("Discard", role: .destructive) { discardWorkout() }
                Button("Keep Going", role: .cancel) {}
            }
            .fullScreenCover(item: $finishedSummary) { summary in
                PostWorkoutCelebration(
                    summary: summary,
                    prs: celebrationPRs,
                    displayUnit: weightUnit,
                    routineNameSuggestion: workout.map(RoutineBuilder.defaultName(for:)) ?? "",
                    // Only for sessions that did not come from a routine.
                    onSaveAsRoutine: routine == nil ? { name in
                        guard let workout else { return false }
                        return RoutineBuilder.save(
                            name: name, description: "", items: RoutineBuilder.items(from: workout), context: modelContext
                        ) != nil
                    } : nil,
                    onDismiss: {
                        finishedSummary = nil
                        dismiss()
                    }
                )
                .presentationBackground(.clear)
            }
    }

    private var exercisePickerSheet: some View {
        NavigationStack {
            List {
                let filtered = allExercises.filter { ex in
                    let matchesGroup = selectedGroup == nil || ex.muscleGroup == selectedGroup
                    let matchesSearch = searchText.isEmpty || ex.name.localizedCaseInsensitiveContains(searchText)
                    return matchesGroup && matchesSearch
                }
                ForEach(filtered, id: \.self) { exercise in
                    Button {
                        let newEntry = makeEntry(exercise: exercise, sets: [SetEntry()])
                        withAnimation(FitMotion.snappy) {
                            exerciseEntries.append(newEntry)
                            // Auto-open the just-added exercise so the user can
                            // start logging immediately.
                            expandedExerciseID = newEntry.id
                        }
                        showExercisePicker = false
                    } label: {
                        HStack(spacing: 12) {
                            ExercisePickerThumbnail(exerciseName: exercise.name)
                            VStack(alignment: .leading) {
                                Text(exercise.name)
                                Text(exercise.muscleGroup.displayName).font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
                            }
                            Spacer()
                            Image(systemName: "plus.circle")
                                .foregroundColor(.accentColor)
                        }
                    }
                }
            }
            .searchable(text: $searchText, prompt: "Search exercises")
            .navigationTitle("Add Exercise")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Close") { showExercisePicker = false }
                }
            }
        }
    }

    // MARK: - Exercise controls

    /// Rest-length chip and the carry-over note for one exercise, shown at the
    /// top of its expanded card. Kept out of `body` so the type-checker
    /// doesn't have to swallow the whole List in one expression.
    private func exerciseControls(_ entry: Binding<ExerciseEntry>) -> some View {
        let notes = entry.wrappedValue.exercise.notes
        return VStack(alignment: .leading, spacing: 8) {
            // Scrolls sideways at large text sizes instead of wrapping or
            // truncating the chips.
            ScrollView(.horizontal, showsIndicators: false) {
              HStack(spacing: 10) {
                RestDurationPicker(seconds: entry.restSeconds, defaultSeconds: effectiveDefaultRest)
                Button { noteTarget = NoteTarget(id: entry.wrappedValue.id) } label: {
                    HStack(spacing: 5) {
                        Image(systemName: "note.text").font(.caption2.weight(.semibold))
                        Text(notes ?? "Add note")
                            .font(.caption.weight(notes == nil ? .regular : .semibold))
                            .lineLimit(1)
                            .frame(maxWidth: 220, alignment: .leading)
                            .fixedSize(horizontal: notes == nil, vertical: false)
                    }
                    .foregroundStyle(notes == nil ? Color.fitOnSurfaceVariant : Color.primary)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 5)
                    .background(Color.fitSurfaceHigh)
                    .clipShape(Capsule())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Exercise note")
                howToChip(entry.wrappedValue.id)
              }
            }
            if progressionTargets, let target = entry.wrappedValue.progression {
                ProgressionChip(target: target, weightUnit: weightUnit) {
                    applyTarget(target, to: entry)
                }
            }
        }
        .listRowInsets(EdgeInsets(top: 8, leading: 16, bottom: 4, trailing: 16))
    }

    /// Fill every blank, non-warm-up set with the advisor's weight and reps.
    private func applyTarget(_ target: ProgressionSuggestion, to entry: Binding<ExerciseEntry>) {
        var sets = entry.wrappedValue.sets
        var filled = 0
        for i in sets.indices where !sets[i].isWarmup && sets[i].weight.isEmpty && sets[i].reps.isEmpty {
            if target.weightKg > 0 {
                sets[i].weight = SetFormat.weightText(target.weightKg, unit: weightUnit)
            }
            sets[i].reps = String(target.reps)
            filled += 1
        }
        if filled > 0 {
            entry.wrappedValue.sets = sets
            FitHaptics.tick()
        }
    }

    /// Build an entry with its ghost values and progression target.
    private func makeEntry(
        exercise: Exercise,
        sets: [SetEntry],
        supersetGroup: Int? = nil,
        isFinished: Bool = false,
        restSeconds: Int? = nil,
        targetReps: String? = nil
    ) -> ExerciseEntry {
        var entry = ExerciseEntry(
            exercise: exercise,
            sets: sets,
            supersetGroup: supersetGroup,
            isFinished: isFinished,
            restSeconds: restSeconds,
            previousSets: LastSessionLookup.previousSets(for: exercise, in: modelContext),
            targetReps: targetReps
        )
        if exercise.trackingMode == .weightReps {
            let history = LastSessionLookup.recentSessions(for: exercise, in: modelContext).map { session in
                SessionSets(sets: session.map {
                    SessionSets.Set(weightKg: $0.weightKg, reps: $0.reps, rpe: $0.rpe, setType: $0.setType)
                })
            }
            entry.progression = ProgressionAdvisor.suggest(
                history: history,
                repTarget: ProgressionAdvisor.repTarget(from: targetReps),
                muscleGroup: exercise.muscleGroup,
                equipment: exercise.equipment,
                weightUnit: weightUnit
            )
        }
        return entry
    }

    /// "How to" toggle chip: opens the cue points and form images.
    private func howToChip(_ id: UUID) -> some View {
        let open = howToExpanded.contains(id)
        return Button {
            if open { howToExpanded.remove(id) } else { howToExpanded.insert(id) }
        } label: {
            HStack(spacing: 4) {
                Image(systemName: open ? "chevron.up" : "list.bullet").font(.caption2.weight(.semibold))
                Text("How to").font(.caption.weight(.semibold)).lineLimit(1).fixedSize()
            }
            .foregroundStyle(open ? Color.fitOnPrimary : Color.primary)
            .padding(.horizontal, 10)
            .padding(.vertical, 5)
            .background(open ? Color.fitPrimary : Color.fitSurfaceHigh)
            .clipShape(Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(open ? "Hide how-to" : "Show how-to")
    }

    // MARK: - Card pieces

    @ViewBuilder
    private func setRows(_ entry: Binding<ExerciseEntry>) -> some View {
        let value = entry.wrappedValue
        let bodyweight = value.mode == .weightReps
            && (value.exercise.equipment == .bodyweight || value.exercise.equipment == .pullUpBar)
        ForEach(entry.sets) { $set in
            SetRowView(
                set: $set,
                index: value.sets.firstIndex(where: { $0.id == set.id }) ?? 0,
                mode: value.mode,
                weightPlaceholder: bodyweight ? "BW" : weightUnit,
                previousSets: value.previousSets,
                weightUnit: weightUnit,
                focus: $focusedField,
                onCompleted: { autoStartRestTimer(for: value) },
                onDelete: { deleteSet(set.id, in: value.id) }
            )
        }
        .onDelete { indices in
            if let first = indices.first, value.sets.indices.contains(first) {
                deleteSet(value.sets[first].id, in: value.id)
            }
        }
    }

    /// Add set on the left, Done / Reopen on the right.
    private func cardFooter(_ entry: Binding<ExerciseEntry>) -> some View {
        let finished = entry.wrappedValue.isFinished
        let id = entry.wrappedValue.id
        return HStack {
            Button {
                withAnimation(FitMotion.snappy) {
                    entry.wrappedValue.sets.append(.copying(entry.wrappedValue.sets.last))
                }
            } label: {
                Label("Add set", systemImage: "plus")
                    .font(.subheadline.weight(.semibold))
                    .frame(minHeight: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .foregroundStyle(Color.fitPrimary)
            Spacer()
            Button {
                toggleFinished(id)
            } label: {
                Label(finished ? "Reopen" : "Done",
                      systemImage: finished ? "arrow.counterclockwise" : "checkmark.circle.fill")
                    .font(.subheadline.weight(.semibold))
                    .padding(.horizontal, 14)
                    .padding(.vertical, 9)
                    .background(finished ? Color.fitSurfaceHigh : Color.fitPrimary)
                    .foregroundStyle(finished ? Color.primary : Color.fitOnPrimary)
                    .clipShape(Capsule())
            }
            .buttonStyle(.plain)
        }
    }

    /// Title (tap to expand/collapse) plus one overflow menu for the rarely
    /// used and destructive actions, so nothing dangerous sits next to the title.
    private func exerciseHeader(_ entry: ExerciseEntry) -> some View {
        let expanded = expandedExerciseID == entry.id
        return HStack(spacing: 4) {
            Button {
                expandedExerciseID = expanded ? nil : entry.id
            } label: {
                HStack(spacing: 10) {
                    Image(systemName: entry.isFinished ? "checkmark.circle.fill" : "dumbbell.fill")
                        .font(.subheadline)
                        .foregroundStyle(entry.isFinished ? Color.fitPrimary : Color.fitOnSurfaceVariant)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(entry.exercise.name)
                            .font(.fitRowTitle)
                            .foregroundStyle(entry.isFinished ? Color.fitOnSurfaceVariant : Color.primary)
                        HStack(spacing: 6) {
                            Text(entry.exercise.muscleGroup.displayName)
                                .font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
                            if let symbol = entry.mode.symbol {
                                Image(systemName: symbol)
                                    .font(.fitMeta)
                                    .foregroundStyle(Color.fitOnSurfaceVariant)
                                    .accessibilityLabel(entry.mode.displayName)
                            }
                            if !entry.workingSets.isEmpty {
                                Text("\(entry.completedWorkingSets)/\(entry.workingSets.count) sets")
                                    .font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
                            }
                            if entry.supersetGroup != nil { SupersetBadge() }
                            if entry.isFinished { DonePill() }
                        }
                    }
                    Spacer(minLength: 4)
                    Image(systemName: expanded ? "chevron.down" : "chevron.right")
                        .font(.fitMeta)
                        .foregroundColor(.fitOnSurfaceVariant)
                }
                .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            Menu {
                Button { swapTarget = SwapTarget(id: entry.id) } label: {
                    Label("Swap exercise", systemImage: "arrow.left.arrow.right")
                }
                if shouldShowSupersetButton(for: entry) {
                    Button { toggleSuperset(for: entry.id) } label: {
                        Label(entry.supersetGroup != nil ? "Remove from superset" : "Superset with previous",
                              systemImage: "link")
                    }
                }
                Divider()
                Button(role: .destructive) { requestRemoveExercise(entry) } label: {
                    Label("Remove exercise", systemImage: "trash")
                }
            } label: {
                Image(systemName: "ellipsis")
                    .font(.body.weight(.semibold))
                    .foregroundStyle(Color.fitOnSurfaceVariant)
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .accessibilityLabel("More actions for \(entry.exercise.name)")
        }
        .textCase(nil)
    }

    // MARK: - Remove / undo

    /// Exercises with ticked sets ask first; either way Undo is offered after.
    private func requestRemoveExercise(_ entry: ExerciseEntry) {
        let ticked = entry.sets.filter(\.isCompleted).count
        if ticked > 0 {
            removeTarget = RemoveTarget(id: entry.id, name: entry.exercise.name, tickedSets: ticked)
        } else {
            removeExercise(entry.id)
        }
    }

    private func removeExercise(_ id: UUID) {
        guard let index = exerciseEntries.firstIndex(where: { $0.id == id }) else { return }
        let removed = withAnimation(FitMotion.snappy) { exerciseEntries.remove(at: index) }
        offerUndo(.exercise(removed, index: index))
    }

    private func deleteSet(_ setID: UUID, in exerciseID: UUID) {
        guard let e = exerciseEntries.firstIndex(where: { $0.id == exerciseID }),
              let i = exerciseEntries[e].sets.firstIndex(where: { $0.id == setID }) else { return }
        let removed = withAnimation(FitMotion.snappy) { exerciseEntries[e].sets.remove(at: i) }
        offerUndo(.set(removed, exerciseID: exerciseID, index: i))
    }

    private func offerUndo(_ action: UndoAction) {
        let token = UUID()
        undoAction = action
        undoToken = token
        Task { @MainActor in
            try? await Task.sleep(for: .seconds(5))
            if undoToken == token { undoAction = nil; undoToken = UUID() }
        }
    }

    private func performUndo() {
        guard let action = undoAction else { return }
        withAnimation(FitMotion.snappy) {
            switch action {
            case .exercise(let entry, let index):
                exerciseEntries.insert(entry, at: min(index, exerciseEntries.count))
                expandedExerciseID = entry.id
            case .set(let set, let exerciseID, let index):
                if let e = exerciseEntries.firstIndex(where: { $0.id == exerciseID }) {
                    exerciseEntries[e].sets.insert(set, at: min(index, exerciseEntries[e].sets.count))
                }
            }
        }
        undoAction = nil
        undoToken = UUID()
        FitHaptics.tick()
    }

    // MARK: - Watch companion

    /// Mirror the workout to the watch and act on what it sends back. Also
    /// refreshes the home-screen widget when the workout screen closes.
    private func watchSync<V: View>(_ content: V) -> some View {
        content
            .onAppear {
                DeepLinkRouter.shared.workoutOnScreen = true
                WatchLink.shared.push(watchState)
            }
            .onChange(of: watchState) { _, state in WatchLink.shared.push(state) }
            .onReceive(WatchLink.shared.commands) { handleWatch($0) }
            .onDisappear {
                DeepLinkRouter.shared.workoutOnScreen = false
                WatchLink.shared.push(WatchState())
                WidgetSnapshotWriter.refresh(context: modelContext)
            }
    }

    /// The exercise the watch is looking at: the open card, else the first
    /// one not marked done.
    private var currentExerciseIndex: Int? {
        if let id = expandedExerciseID, let i = exerciseEntries.firstIndex(where: { $0.id == id }) { return i }
        return exerciseEntries.firstIndex(where: { !$0.isFinished }) ?? (exerciseEntries.isEmpty ? nil : 0)
    }

    /// A blank row filled from last session's matching set, as tapping "Prev" would.
    private func prefilled(_ set: SetEntry, at index: Int, in entry: ExerciseEntry) -> SetEntry {
        guard set.isBlank(for: entry.mode), index < entry.previousSets.count else { return set }
        let prev = entry.previousSets[index]
        var out = set
        if entry.mode.usesWeight {
            out.weight = prev.weightKg > 0 ? LastSessionLookup.weightText(prev.weightKg, unit: weightUnit) : ""
        }
        if entry.mode.usesReps { out.reps = String(prev.reps) }
        if entry.mode.usesDuration, let d = prev.durationSeconds { out.duration = DurationFormat.format(d) }
        if entry.mode.usesDistance, let m = prev.distanceMeters {
            out.distance = DistanceUnits.valueText(m, unit: DistanceUnits.unit(for: entry.mode, weightUnit: weightUnit))
        }
        return out
    }

    private var watchState: WatchState {
        var state = WatchState()
        state.active = workout != nil && finishedSummary == nil
        state.unit = weightUnit
        state.restEndsAt = restTimerEndsAt?.timeIntervalSince1970 ?? 0
        state.exerciseCount = exerciseEntries.count
        state.totalSets = exerciseEntries.reduce(0) { $0 + $1.workingSets.count }
        state.doneSets = loggedSetCount
        guard let i = currentExerciseIndex else { return state }
        let entry = exerciseEntries[i]
        state.exerciseIndex = i
        state.exerciseName = entry.exercise.name
        state.mode = entry.mode.rawValue
        state.setCount = entry.sets.count
        if let n = entry.sets.firstIndex(where: { !$0.isCompleted }) {
            let set = prefilled(entry.sets[n], at: n, in: entry)
            state.setNumber = n + 1
            state.weightText = set.weight
            state.repsText = set.reps
            state.durationText = set.duration
            if !set.distance.isEmpty {
                state.distanceText = "\(set.distance) \(DistanceUnits.unit(for: entry.mode, weightUnit: weightUnit).rawValue)"
            }
            state.canComplete = set.isValid(for: entry.mode)
        }
        return state
    }

    /// A command from the watch. Completing a set behaves exactly like
    /// tapping its check on the phone.
    private func handleWatch(_ command: WatchCommand) {
        switch command {
        case .skipRest:
            restTimerEndsAt = nil
        case .adjustRest(let delta):
            adjustRest(by: delta)
        case .nextExercise, .previousExercise:
            guard let i = currentExerciseIndex else { return }
            let j = i + (command == .nextExercise ? 1 : -1)
            guard exerciseEntries.indices.contains(j) else { return }
            withAnimation(FitMotion.snappy) { expandedExerciseID = exerciseEntries[j].id }
        case .completeSet:
            guard let i = currentExerciseIndex,
                  let n = exerciseEntries[i].sets.firstIndex(where: { !$0.isCompleted }) else { return }
            let entry = exerciseEntries[i]
            var set = prefilled(entry.sets[n], at: n, in: entry)
            guard set.isValid(for: entry.mode) else { return }
            set.isCompleted = true
            exerciseEntries[i].sets[n] = set
            expandedExerciseID = entry.id
            FitHaptics.setDone()
            if !set.isWarmup { autoStartRestTimer(for: entry) }
        }
    }

    // MARK: - Rest bar / keyboard

    /// ±15 s from the rest bar. Dropping below zero just ends the rest quietly.
    private func adjustRest(by seconds: Int) {
        guard let endsAt = restTimerEndsAt else { return }
        let next = endsAt.addingTimeInterval(TimeInterval(seconds))
        restTimerEndsAt = next.timeIntervalSinceNow > 0 ? next : nil
    }

    /// Keyboard "Next": weight → reps → … → first field of the next set row.
    private func advanceFocus() {
        guard let current = focusedField,
              let entry = exerciseEntries.first(where: { $0.sets.contains { $0.id == current.set } }) else {
            focusedField = nil
            return
        }
        let order = entry.sets.flatMap { set in
            Self.fields(for: entry.mode).map { FieldID(set: set.id, field: $0) }
        }
        if let i = order.firstIndex(of: current), i + 1 < order.count {
            focusedField = order[i + 1]
        } else {
            focusedField = nil
        }
    }

    // MARK: - Finish

    /// Rows that can be saved, split by whether the user ticked them.
    private var finishCounts: (ticked: Int, unticked: Int, exercises: Int, total: Int) {
        var ticked = 0, unticked = 0, exercises = 0
        for entry in exerciseEntries {
            let valid = entry.sets.filter { $0.isValid(for: entry.mode) }
            let t = valid.filter(\.isCompleted).count
            ticked += t
            unticked += valid.count - t
            if t > 0 { exercises += 1 }
        }
        return (ticked, unticked, exercises, ticked + unticked)
    }

    private var finishMessage: String {
        let c = finishCounts
        if c.total == 0 { return "No sets have numbers yet." }
        if c.unticked == 0 {
            return "Save \(Self.plural(c.ticked, "set")) across \(Self.plural(c.exercises, "exercise"))?"
        }
        if c.ticked == 0 {
            return "No sets are ticked, but \(c.unticked) \(c.unticked == 1 ? "has" : "have") numbers."
        }
        return "\(Self.plural(c.ticked, "set")) \(c.ticked == 1 ? "is" : "are") ticked. \(c.unticked) more \(c.unticked == 1 ? "has" : "have") numbers but \(c.unticked == 1 ? "isn't" : "aren't") ticked."
    }

    @ViewBuilder
    private var finishButtons: some View {
        let c = finishCounts
        if c.total == 0 {
            Button("Discard workout", role: .destructive) { discardWorkout() }
            Button("Keep going", role: .cancel) {}
        } else if c.unticked == 0 {
            Button("Save") { finishWorkout(includeUnticked: false) }
            Button("Cancel", role: .cancel) {}
        } else if c.ticked == 0 {
            Button("Save all \(c.unticked)") { finishWorkout(includeUnticked: true) }
            Button("Keep going", role: .cancel) {}
        } else {
            Button("Save ticked only") { finishWorkout(includeUnticked: false) }
            Button("Save all \(c.total)") { finishWorkout(includeUnticked: true) }
            Button("Cancel", role: .cancel) {}
        }
    }

    static func plural(_ n: Int, _ noun: String) -> String { "\(n) \(noun)\(n == 1 ? "" : "s")" }

    // MARK: - Lifecycle

    private func startWorkout() {
        guard workout == nil else { return }

        // Re-attach to a draft left by a killed process.
        if let draft = resumeDraft,
           let existing = WorkoutDraftStore.resolveWorkout(draft, in: modelContext) {
            workout = existing
            weightUnit = draft.weightUnit
            var restored: [ExerciseEntry] = []
            for de in draft.exercises {
                let resolved = (modelContext.model(for: de.exerciseID) as? Exercise)
                    ?? allExercises.first { $0.name == de.exerciseName }
                guard let exercise = resolved else { continue }
                restored.append(makeEntry(
                    exercise: exercise,
                    sets: de.sets.map {
                        SetEntry(weight: $0.weight, reps: $0.reps, duration: $0.duration ?? "", distance: $0.distance ?? "",
                                 setType: $0.resolvedType, rpe: $0.rpe, isCompleted: $0.isCompleted)
                    },
                    supersetGroup: de.supersetGroup,
                    isFinished: de.isFinished,
                    restSeconds: de.restSeconds,
                    targetReps: de.targetReps
                ))
            }
            exerciseEntries = restored
            expandedExerciseID = restored.first(where: { !$0.isFinished })?.id ?? restored.first?.id
            return
        }

        // Starting fresh supersedes any older draft and its empty open row.
        WorkoutDraftStore.clear()
        let openDescriptor = FetchDescriptor<Workout>(predicate: #Predicate { $0.endTime == nil })
        for stale in (try? modelContext.fetch(openDescriptor)) ?? [] where stale.exercises.isEmpty {
            modelContext.delete(stale)
        }

        let w = Workout()
        modelContext.insert(w)
        // Save now so the row gets a permanent identifier the draft can point at.
        try? modelContext.save()
        workout = w
        weightUnit = storedWeightUnit

        if let routine {
            for re in routine.exercises.sorted(by: { $0.orderIndex < $1.orderIndex }) {
                guard let ex = re.exercise else { continue }
                // Pre-fill the routine's prescribed number of sets so the user
                // isn't tapping Add set between every one.
                let rows = max(1, min(re.suggestedSets, 8))
                exerciseEntries.append(makeEntry(
                    exercise: ex,
                    sets: (0..<rows).map { _ in SetEntry() },
                    restSeconds: re.restSeconds,
                    targetReps: re.suggestedReps
                ))
            }
        } else if !initialExercises.isEmpty {
            // Ad-hoc workout pre-loaded by the Home Workout generator.
            for ex in initialExercises {
                exerciseEntries.append(makeEntry(exercise: ex, sets: [SetEntry()]))
            }
        }
        // Open the first exercise's accordion by default.
        expandedExerciseID = exerciseEntries.first?.id
        persistDraft()
    }

    private func persistDraft() {
        guard let workout, workout.endTime == nil else { return }
        let draft = WorkoutDraft(
            workoutID: workout.persistentModelID,
            startedAt: workout.startTime,
            weightUnit: weightUnit,
            exercises: exerciseEntries.map { e in
                WorkoutDraft.Exercise(
                    exerciseID: e.exercise.persistentModelID,
                    exerciseName: e.exercise.name,
                    supersetGroup: e.supersetGroup,
                    isFinished: e.isFinished,
                    sets: e.sets.map {
                        WorkoutDraft.Set(
                            weight: $0.weight, reps: $0.reps, isWarmup: $0.isWarmup,
                            rpe: $0.rpe, isCompleted: $0.isCompleted, setType: $0.setType.rawValue,
                            duration: $0.duration, distance: $0.distance
                        )
                    },
                    restSeconds: e.restSeconds,
                    targetReps: e.targetReps
                )
            }
        )
        WorkoutDraftStore.save(draft)
    }

    /// Done / Reopen for one exercise. Marking done collapses it and opens
    /// the next unfinished exercise, if any — an explicit user action, unlike
    /// the old auto-advance.
    private func toggleFinished(_ id: UUID) {
        guard let idx = exerciseEntries.firstIndex(where: { $0.id == id }) else { return }
        exerciseEntries[idx].isFinished.toggle()
        FitHaptics.tick()
        if exerciseEntries[idx].isFinished {
            let after = exerciseEntries[(idx + 1)...].first(where: { !$0.isFinished })
                ?? exerciseEntries[..<idx].first(where: { !$0.isFinished })
            withAnimation(FitMotion.snappy) { expandedExerciseID = after?.id }
        }
    }

    private func finishWorkout(includeUnticked: Bool) {
        guard let workout else { return }
        let startDate = workout.startTime
        let isLbs = weightUnit == "lbs"
        var savedSets = 0
        var volumeKg = 0.0
        var names: [String] = []
        for (i, entry) in exerciseEntries.enumerated() {
            let mode = entry.mode
            // Ticked rows always save; filled-but-unticked rows only when asked.
            let validSets = entry.sets.filter { $0.isValid(for: mode) && ($0.isCompleted || includeUnticked) }
            guard !validSets.isEmpty else { continue }
            let we = WorkoutExercise(
                exercise: entry.exercise,
                orderIndex: i,
                supersetGroup: entry.supersetGroup
            )
            we.workout = workout
            workout.exercises.append(we)
            names.append(entry.exercise.name)
            let distanceUnit = DistanceUnits.unit(for: mode, weightUnit: weightUnit)
            var setNum = 0
            for set in validSets {
                if !set.isWarmup { setNum += 1 }
                let reps = mode.usesReps ? (Int(set.reps) ?? 0) : 0
                // Storage is always kg; convert if user typed in lbs.
                let typedWeight = mode.usesWeight ? (Double(set.weight) ?? 0) : 0
                let weightKg = isLbs ? typedWeight * 0.45359237 : typedWeight
                let ws = WorkoutSet(
                    setNumber: set.isWarmup ? 0 : setNum,
                    reps: reps,
                    weightKg: weightKg,
                    setType: set.setType,
                    rpe: set.isWarmup ? nil : set.rpe,
                    durationSeconds: mode.usesDuration ? DurationFormat.parse(set.duration) : nil,
                    distanceMeters: mode.usesDistance ? Double(set.distance).map { DistanceUnits.toMeters($0, unit: distanceUnit) } : nil
                )
                ws.workoutExercise = we
                we.sets.append(ws)
                savedSets += 1
                if !set.isWarmup && mode == .weightReps { volumeKg += weightKg * Double(reps) }
            }
        }

        // Nothing logged: don't leave an empty workout in the history.
        RestTimerNotifier.shared.cancel()
        if savedSets == 0 {
            modelContext.delete(workout)
            try? modelContext.save()
            WorkoutDraftStore.clear()
            dismiss()
            return
        }

        let endDate = Date()
        workout.endTime = endDate
        try? modelContext.save()
        WorkoutDraftStore.clear()

        // Mirror to Apple Health. Service no-ops cleanly if disabled / not authorized.
        Task { await healthKit.writeWorkout(startDate: startDate, endDate: endDate) }

        let prs = PRDetector.detectPRs(workout: workout, context: modelContext)
        celebrationPRs = prs

        let completedDescriptor = FetchDescriptor<Workout>(predicate: #Predicate { $0.endTime != nil })
        let completedStarts = ((try? modelContext.fetch(completedDescriptor)) ?? []).map(\.startTime)
        let streak = StreakCalculator.compute(completedStartTimes: completedStarts)

        finishedSummary = WorkoutShareSummary(
            date: startDate,
            durationMinutes: max(1, Int(endDate.timeIntervalSince(startDate) / 60)),
            exerciseCount: names.count,
            setCount: savedSets,
            volume: isLbs ? volumeKg * 2.2046226218 : volumeKg,
            unit: weightUnit,
            prCount: prs.count,
            streakWeeks: streak.currentWeeks,
            exerciseNames: names
        )
    }

    // MARK: - Superset helpers

    private func shouldShowSupersetButton(for entry: ExerciseEntry) -> Bool {
        if entry.supersetGroup != nil { return true }
        guard let index = exerciseEntries.firstIndex(where: { $0.id == entry.id }) else { return false }
        return index > 0
    }

    /// Replace the exercise at [index] with [newExercise]. Preserves superset
    /// membership; resets sets (different movement = different working weight).
    private func swapExercise(at index: Int, with newExercise: Exercise) {
        guard exerciseEntries.indices.contains(index) else { return }
        let old = exerciseEntries[index]
        exerciseEntries[index] = makeEntry(
            exercise: newExercise,
            sets: [SetEntry()],
            supersetGroup: old.supersetGroup,
            restSeconds: old.restSeconds,
            targetReps: old.targetReps
        )
        howToExpanded.removeAll() // collapse the how-to of the old exercise
    }

    /// Toggle superset membership for the exercise with [entryId]:
    ///
    /// - Already in a group → ungroup. If exactly one peer remains, ungroup
    ///   the peer too (no orphan single-element groups).
    /// - Not grouped → join the previous exercise's group, or start a new
    ///   one with the previous exercise as the first member.
    private func toggleSuperset(for entryId: UUID) {
        guard let index = exerciseEntries.firstIndex(where: { $0.id == entryId }) else { return }
        let original = exerciseEntries[index].supersetGroup

        if let group = original {
            exerciseEntries[index].supersetGroup = nil
            let peerIndices = exerciseEntries.indices
                .filter { exerciseEntries[$0].supersetGroup == group }
            if peerIndices.count == 1 {
                exerciseEntries[peerIndices[0]].supersetGroup = nil
            }
        } else {
            guard index > 0 else { return }
            let groupId: Int
            if let prevGroup = exerciseEntries[index - 1].supersetGroup {
                groupId = prevGroup
            } else {
                let maxExisting = exerciseEntries.compactMap { $0.supersetGroup }.max() ?? 0
                groupId = maxExisting + 1
                exerciseEntries[index - 1].supersetGroup = groupId
            }
            exerciseEntries[index].supersetGroup = groupId
        }
    }

    private func discardWorkout() {
        RestTimerNotifier.shared.cancel()
        if let workout { modelContext.delete(workout) }
        try? modelContext.save()
        WorkoutDraftStore.clear()
        dismiss()
    }
}

// MARK: - Set row

/// One set line: completion button, type badge, weight/reps fields, last
/// session's ghost values and the RPE row. Owns the auto-complete and
/// warm-up bookkeeping so `ActiveWorkoutView.body` stays type-checkable.
private struct SetRowView: View {
    @Binding var set: ActiveWorkoutView.SetEntry
    let index: Int
    let mode: TrackingMode
    /// "BW" for bodyweight exercises, otherwise the weight unit.
    let weightPlaceholder: String
    let previousSets: [PreviousSet]
    let weightUnit: String
    var focus: FocusState<ActiveWorkoutView.FieldID?>.Binding
    /// Fired when a non-warm-up set is ticked; the parent starts the rest timer.
    let onCompleted: () -> Void
    let onDelete: () -> Void

    /// A row can be ticked once every field its mode needs is filled in.
    /// Nothing ticks by itself: filling a row is not the same as doing it.
    private var isValid: Bool { self.set.isValid(for: mode) }

    private var previous: PreviousSet? {
        index < previousSets.count ? previousSets[index] : nil
    }

    private var distanceUnit: DistanceUnits.Unit { DistanceUnits.unit(for: mode, weightUnit: weightUnit) }

    private func fieldID(_ field: ActiveWorkoutView.FieldID.Field) -> ActiveWorkoutView.FieldID {
        ActiveWorkoutView.FieldID(set: self.set.id, field: field)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(spacing: 6) {
                SetTypeBadge(number: index + 1, setType: $set.setType, onDelete: onDelete)
                if mode.usesWeight {
                    SetField(placeholder: weightPlaceholder, text: $set.weight, keyboard: .decimalPad)
                        .focused(focus, equals: fieldID(.weight))
                }
                if mode.usesReps {
                    SetField(placeholder: "Reps", text: $set.reps, keyboard: .numberPad)
                        .focused(focus, equals: fieldID(.reps))
                }
                if mode.usesDuration {
                    SetField(placeholder: "m:ss", text: $set.duration, keyboard: .numbersAndPunctuation)
                        .focused(focus, equals: fieldID(.duration))
                }
                if mode.usesDistance {
                    SetField(placeholder: distanceUnit.rawValue, text: $set.distance, keyboard: .decimalPad)
                        .focused(focus, equals: fieldID(.distance))
                }
                SetCompleteButton(isCompleted: self.set.isCompleted, canBeComplete: isValid) { toggleComplete() }
            }
            // Last session's matching set. Stays put once the row is filled so
            // rows don't jump; tapping it (re)fills the fields. It never ticks.
            if let prev = previous {
                let hint = LastSessionLookup.hint(prev, mode: mode, unit: weightUnit)
                Button { fill(from: prev) } label: {
                    Text(hint)
                        .font(.fitSetHint)
                        .monospacedDigit()
                        .foregroundStyle(Color.fitOnSurfaceVariant)
                        .frame(minHeight: 28)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .padding(.leading, 50)
                .accessibilityLabel("Use last session's \(hint)")
            }
            if !self.set.isWarmup {
                RpeRow(rpe: $set.rpe)
            }
        }
        .padding(.vertical, 2)
        .padding(.horizontal, 2)
        .background(self.set.isCompleted ? Color.fitTrackSuccess.opacity(0.15) : Color.clear)
        .fitControlShape()
        .animation(FitMotion.fade, value: self.set.isCompleted)
        .onChange(of: self.set.setType) { _, type in
            // Warm-ups carry no RPE.
            if type == .warmup { self.set.rpe = nil }
        }
        .onChange(of: isValid) { _, valid in
            // Clearing a field un-ticks the row; nothing ever ticks itself.
            if !valid && self.set.isCompleted { self.set.isCompleted = false }
        }
    }

    private func toggleComplete() {
        guard isValid else {
            FitHaptics.refused()
            return
        }
        self.set.isCompleted.toggle()
        if self.set.isCompleted {
            FitHaptics.setDone()
            if !self.set.isWarmup { onCompleted() }
        }
    }

    private func fill(from prev: PreviousSet) {
        if mode.usesWeight {
            // A bodyweight set last time stays blank ("BW") rather than "0".
            self.set.weight = prev.weightKg > 0 ? LastSessionLookup.weightText(prev.weightKg, unit: weightUnit) : ""
        }
        if mode.usesReps { self.set.reps = String(prev.reps) }
        if mode.usesDuration, let d = prev.durationSeconds { self.set.duration = DurationFormat.format(d) }
        if mode.usesDistance, let m = prev.distanceMeters {
            self.set.distance = DistanceUnits.valueText(m, unit: distanceUnit)
        }
    }
}

// MARK: - How to

/// Short cue points plus the form images, shown only when the user opens
/// "How to" on an exercise card.
private struct HowToSection: View {
    let exerciseName: String

    var body: some View {
        let points = ExerciseCues.points(for: exerciseName)
        VStack(alignment: .leading, spacing: 6) {
            ForEach(Array(points.enumerated()), id: \.offset) { _, point in
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text("•").font(.subheadline.weight(.bold)).foregroundStyle(Color.fitPrimary)
                    Text(point).font(.subheadline)
                }
            }
            if points.isEmpty {
                Text("No how-to for this exercise yet.")
                    .font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
            }
            if !ExerciseImageService.getImageURLs(for: exerciseName).isEmpty {
                ExerciseImageGalleryView(exerciseName: exerciseName)
                    .padding(.top, 4)
            }
        }
        .listRowInsets(EdgeInsets(top: 8, leading: 16, bottom: 8, trailing: 16))
    }
}

// MARK: - Rest bar / undo bar

/// Docked above the bottom buttons while resting: big countdown in thumb
/// reach with −15 / +15 / Skip. Tapping the time opens the presets sheet.
private struct RestBar: View {
    let endsAt: Date
    /// When this rest began; nil hides the progress line.
    let startedAt: Date?
    let exerciseName: String?
    let onAdjust: (Int) -> Void
    let onSkip: () -> Void
    let onOpen: () -> Void

    /// Clock step of the countdown and its progress line.
    private static let step: TimeInterval = 0.5
    /// The countdown and line turn amber for the last seconds.
    private static let warningSeconds = 10

    var body: some View {
        TimelineView(.periodic(from: .now, by: Self.step)) { ctx in
            let remaining = max(0, endsAt.timeIntervalSince(ctx.date))
            // Whole seconds shown; the same value drives the colour change.
            let seconds = Int(remaining)
            let over = seconds == 0
            let warning = !over && seconds <= Self.warningSeconds
            content(time: formatRemaining(from: ctx.date, until: endsAt), warning: warning, over: over)
                .overlay(alignment: .top) {
                    if let startedAt {
                        let total = max(1, endsAt.timeIntervalSince(startedAt))
                        RestProgressLine(fraction: min(1, remaining / total), warning: warning)
                            .animation(FitMotion.steady(Self.step), value: remaining)
                    }
                }
                .fitCard()
        }
    }

    private func content(time: String, warning: Bool, over: Bool) -> some View {
        HStack(spacing: 10) {
            Button(action: onOpen) {
                VStack(alignment: .leading, spacing: 0) {
                    Text(over ? "Rest over" : (exerciseName.map { "Rest · \($0)" } ?? "Rest"))
                        .font(.fitOverline)
                        .foregroundStyle(Color.fitOnSurfaceVariant)
                        .lineLimit(1)
                    Text(time)
                        .font(.fitStat)
                        .monospacedDigit()
                        .lineLimit(1)
                        .minimumScaleFactor(0.7)
                        .foregroundStyle(over ? Color.fitPrimary : (warning ? Color.fitTrackWarning : Color.primary))
                        .fitRollingDigits(time, countsDown: true)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Rest timer, open presets")
            restButton("−15") { onAdjust(-15) }
                .accessibilityLabel("15 seconds less rest")
            restButton("+15") { onAdjust(15) }
                .accessibilityLabel("15 seconds more rest")
            Button(action: onSkip) {
                Text("Skip")
                    .font(.subheadline.weight(.semibold))
                    .frame(minWidth: 56, minHeight: 44)
                    .background(Color.fitPrimary)
                    .foregroundStyle(Color.fitOnPrimary)
                    .clipShape(Capsule())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Skip rest")
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 8)
    }

    private func restButton(_ title: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.subheadline.weight(.semibold))
                .monospacedDigit()
                .frame(minWidth: 48, minHeight: 44)
                .background(Color.fitSurfaceHigh)
                .foregroundStyle(Color.primary)
                .clipShape(Capsule())
        }
        .buttonStyle(.plain)
    }
}

/// Thin line along the top edge of the rest bar: how much rest is left.
private struct RestProgressLine: View {
    /// 1 at the start of the rest, 0 when it is over.
    let fraction: Double
    let warning: Bool

    var body: some View {
        GeometryReader { geo in
            Capsule()
                .fill(warning ? Color.fitTrackWarning : Color.fitPrimary)
                .frame(width: max(0, geo.size.width * fraction))
        }
        .frame(height: 3)
        // Inset so the line clears the card's rounded corners.
        .padding(.horizontal, Fit.tileRadius)
        .accessibilityHidden(true)
    }
}

/// "Bench Press removed · Undo", shown for a few seconds after a removal.
private struct UndoBar: View {
    let message: String
    let onUndo: () -> Void

    var body: some View {
        HStack {
            Text(message).font(.subheadline).lineLimit(1)
            Spacer()
            Button("Undo", action: onUndo)
                .font(.subheadline.weight(.bold))
                .foregroundStyle(Color.fitPrimary)
                .frame(minWidth: 56, minHeight: 44)
        }
        .padding(.horizontal, 14)
        .background(Color.fitSurfaceHigh)
        .fitControlShape()
    }
}

// MARK: - Status strip

/// Live elapsed time plus progress counters, pinned to the top of the list.
private struct StatusStrip: View {
    let startTime: Date
    let finished: Int
    let total: Int
    let sets: Int

    var body: some View {
        StatRow {
            TimelineView(.periodic(from: .now, by: 1)) { ctx in
                StatValue(value: formatElapsed(ctx.date.timeIntervalSince(startTime)), label: "Elapsed", tint: .fitPrimary)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            StatValue(value: "\(finished)/\(total)", label: "Done")
                .frame(maxWidth: .infinity, alignment: .leading)
            StatValue(value: "\(sets)", label: "Sets")
                .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(16)
        .fitCard()
    }

    private func formatElapsed(_ interval: TimeInterval) -> String {
        let total = max(0, Int(interval))
        let h = total / 3600, m = (total % 3600) / 60, s = total % 60
        return h > 0 ? String(format: "%d:%02d:%02d", h, m, s) : String(format: "%d:%02d", m, s)
    }
}

/// Compact numeric field used on set rows.
private struct SetField: View {
    let placeholder: String
    @Binding var text: String
    let keyboard: UIKeyboardType

    var body: some View {
        TextField(placeholder, text: $text)
            .keyboardType(keyboard)
            .multilineTextAlignment(.center)
            .font(.fitSetNumber)
            .monospacedDigit()
            .minimumScaleFactor(0.7)
            .padding(.vertical, 6)
            .padding(.horizontal, 4)
            .frame(minHeight: 44)
            .background(Color.fitSurfaceHigh)
            .fitControlShape()
    }
}

private struct DonePill: View {
    var body: some View {
        Text("DONE")
            .font(.caption2.weight(.heavy))
            .tracking(1)
            .padding(.horizontal, 6)
            .padding(.vertical, 2)
            .background(Color.fitPrimary)
            .foregroundStyle(Color.fitOnPrimary)
            .fitBadgeShape()
    }
}
// MARK: - Swap exercise sheet

private struct SwapExerciseSheet: View {
    let target: Exercise
    let excludedIds: Set<PersistentIdentifier>
    let allExercises: [Exercise]
    let onPick: (Exercise) -> Void

    @Environment(\.dismiss) private var dismiss

    private var candidates: [Exercise] {
        allExercises.filter {
            $0.muscleGroup == target.muscleGroup &&
                !excludedIds.contains($0.persistentModelID)
        }
    }

    var body: some View {
        NavigationStack {
            Group {
                if candidates.isEmpty {
                    VStack(spacing: 12) {
                        Image(systemName: "checkmark.circle")
                            .fitScaledFont(40)
                            .foregroundColor(.fitOnSurfaceVariant)
                        Text("No alternatives available")
                            .font(.headline)
                        Text("This workout already includes every \(target.muscleGroup.displayName.lowercased()) exercise we have.")
                            .font(.fitSupporting)
                            .foregroundColor(.fitOnSurfaceVariant)
                            .multilineTextAlignment(.center)
                            .padding(.horizontal)
                    }
                    .padding(32)
                } else {
                    List {
                        Section {
                            ForEach(candidates, id: \.persistentModelID) { exercise in
                                Button { onPick(exercise) } label: {
                                    HStack(spacing: 12) {
                                        ExercisePickerThumbnail(exerciseName: exercise.name)
                                        VStack(alignment: .leading) {
                                            Text(exercise.name)
                                            Text(exercise.muscleGroup.displayName)
                                                .font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
                                        }
                                        Spacer()
                                        Image(systemName: "arrow.left.arrow.right")
                                            .foregroundColor(.accentColor)
                                    }
                                }
                                .buttonStyle(.plain)
                            }
                        } header: {
                            Text("Other \(target.muscleGroup.displayName.lowercased()) exercises")
                        } footer: {
                            Text("Sets you've logged for \(target.name) will reset — the new exercise needs fresh weight numbers.")
                                .font(.fitMeta)
                        }
                    }
                }
            }
            .navigationTitle("Swap \(target.name)")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
            }
        }
    }
}

// MARK: - Warmup section view

private struct WarmupSectionView: View {
    let section: WarmupSection

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(section.title)
                .font(.fitSupportingStrong)
                .foregroundColor(.accentColor)
                .padding(.bottom, 2)

            ForEach(section.exercises) { exercise in
                HStack(alignment: .top, spacing: 6) {
                    Text("•").font(.fitSupporting)
                    VStack(alignment: .leading, spacing: 0) {
                        Text(exercise.name)
                            .font(.fitSupporting)
                            .foregroundColor(.primary)
                        let detail = exercise.note.map { "\(exercise.prescription) · \($0)" }
                            ?? exercise.prescription
                        Text(detail)
                            .font(.fitMeta)
                            .foregroundColor(.fitOnSurfaceVariant)
                    }
                }
            }
        }
    }
}

// MARK: - RPE row + superset badge

/// Trailing completion check on each set row: a 28 pt circle inside a
/// 44 pt target. Tapping an incomplete row that isn't filled in does nothing
/// (the row view gives a warning haptic). Mirrors Android's `SetCompleteButton`.
private struct SetCompleteButton: View {
    let isCompleted: Bool
    let canBeComplete: Bool
    let onTap: () -> Void

    var body: some View {
        Button(action: onTap) {
            ZStack {
                Circle()
                    .stroke(strokeColor, lineWidth: 2)
                    .frame(width: 28, height: 28)
                if isCompleted {
                    // The tick springs in; un-ticking just fades.
                    ZStack {
                        Circle().fill(Color.fitTrackSuccess).frame(width: 28, height: 28)
                        Image(systemName: "checkmark")
                            .font(.footnote.bold())
                            .foregroundStyle(Color.fitOnPrimary)
                    }
                    .transition(.asymmetric(
                        insertion: .scale(scale: 0.6).combined(with: .opacity),
                        removal: .opacity
                    ))
                }
            }
            .frame(width: 44, height: 44)
            .contentShape(Rectangle())
            .animation(isCompleted ? FitMotion.bouncy : FitMotion.fade, value: isCompleted)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(isCompleted ? "Mark set incomplete" : "Mark set complete")
        .accessibilityHint(canBeComplete || isCompleted ? "" : "Fill in the set first")
    }

    private var strokeColor: Color {
        if isCompleted { return .fitTrackSuccess }
        if canBeComplete { return .fitTrackSuccess.opacity(0.8) }
        return .gray.opacity(0.45)
    }
}

private struct RpeRow: View {
    @Binding var rpe: Int?
    private static let values = [6, 7, 8, 9, 10]

    var body: some View {
        HStack(spacing: 4) {
            Text("RPE")
                .font(.fitMeta)
                .foregroundColor(.fitOnSurfaceVariant)
                .padding(.trailing, 4)
            ForEach(Self.values, id: \.self) { value in
                Button {
                    rpe = (rpe == value ? nil : value)
                    FitHaptics.selection()
                } label: {
                    Text("\(value)")
                        .font(.footnote.bold())
                        .frame(width: 40, height: 32)
                        .background(rpe == value ? Color.fitPrimary : Color.fitSurfaceHigh)
                        .foregroundStyle(rpe == value ? Color.fitOnPrimary : Color.primary)
                        .clipShape(Capsule())
                        .animation(FitMotion.fade, value: rpe)
                }
                .buttonStyle(.plain)
            }
            Spacer()
        }
        .padding(.leading, 50)
        .accessibilityElement(children: .contain)
    }
}

private struct SupersetBadge: View {
    var body: some View {
        HStack(spacing: 3) {
            Image(systemName: "link").font(.fitMeta)
            Text("Superset").font(.caption2.bold())
        }
        .padding(.horizontal, 6)
        .padding(.vertical, 2)
        .accentFill(cornerRadius: Fit.badgeRadius)
    }
}

// MARK: - Exercise picker thumbnail

private struct ExercisePickerThumbnail: View {
    let exerciseName: String

    var body: some View {
        let url = ExerciseImageService.getImageURLs(for: exerciseName).first
        Group {
            if let url {
                AsyncImage(url: url) { phase in
                    switch phase {
                    case .empty:
                        Color(.tertiarySystemBackground)
                    case .success(let image):
                        image.resizable().aspectRatio(contentMode: .fill)
                    case .failure:
                        placeholder
                    @unknown default:
                        placeholder
                    }
                }
            } else {
                placeholder
            }
        }
        .frame(width: 40, height: 40)
        .fitControlShape()
    }

    private var placeholder: some View {
        Image(systemName: "dumbbell.fill")
            .foregroundColor(.fitOnSurfaceVariant.opacity(0.5))
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(Color(.tertiarySystemBackground))
    }
}

// MARK: - Rest Timer

/// Format the time remaining until [endsAt] as "m:ss". Returns "0:00" once the
/// timer has elapsed.
private func formatRemaining(from now: Date, until endsAt: Date) -> String {
    let remaining = max(0, Int(endsAt.timeIntervalSince(now)))
    return "\(remaining / 60):\(String(format: "%02d", remaining % 60))"
}

/// Tracks whether we've configured the audio session for playback routing.
/// Set once per process; further calls are cheap no-ops.
private var restTimerAudioSessionConfigured = false

/// Plays a short alert when the rest timer hits 0. Success haptic + system
/// "Tink" sound (ID 1057). Audio session is configured to `.playback` with
/// `.mixWithOthers` so the beep plays alongside music and routes through
/// whichever output is active — Bluetooth earbuds, AirPods, wired headphones.
/// This mirrors Android's `ToneGenerator(STREAM_MUSIC, …)` behavior.
private func playRestTimerEndAlert() {
    FitHaptics.success()
    if !restTimerAudioSessionConfigured {
        do {
            try AVAudioSession.sharedInstance().setCategory(
                .playback,
                mode: .default,
                options: [.mixWithOthers]
            )
            try AVAudioSession.sharedInstance().setActive(true, options: [])
            restTimerAudioSessionConfigured = true
        } catch {
            // If the session can't be configured we still fall through to
            // play the sound — it'll just route through the default session.
        }
    }
    AudioServicesPlaySystemSound(1057)
}

private struct RestTimerSheet: View {
    @Binding var endsAt: Date?
    @Environment(\.dismiss) private var dismiss

    private let presets: [(label: String, seconds: Int)] = [
        ("60s", 60), ("90s", 90), ("2m", 120), ("3m", 180), ("5m", 300),
    ]

    var body: some View {
        VStack(spacing: 16) {
            Text("Rest Timer")
                .font(.headline)
                .padding(.top, 8)

            TimelineView(.periodic(from: .now, by: 0.2)) { ctx in
                let remaining = endsAt.map { max(0, Int($0.timeIntervalSince(ctx.date))) } ?? 0
                let finished = endsAt != nil && remaining == 0
                Text("\(remaining / 60):\(String(format: "%02d", remaining % 60))")
                    .fitScaledFont(56, weight: .bold, design: .rounded)
                    .monospacedDigit()
                    .lineLimit(1)
                    .minimumScaleFactor(0.5)
                    .foregroundColor(finished ? .accentColor : .primary)
                    .fitRollingDigits(remaining, countsDown: true)
            }
            // Haptic + beep on completion fires from the parent .task(id:)
            // so it works even when this sheet is closed.

            Text("Quick start").font(.fitSupporting).foregroundColor(.fitOnSurfaceVariant)

            HStack(spacing: 8) {
                ForEach(presets, id: \.seconds) { preset in
                    Button(preset.label) {
                        FitHaptics.selection()
                        endsAt = Date().addingTimeInterval(TimeInterval(preset.seconds))
                    }
                    .buttonStyle(CompactButtonStyle(level: .tonal, fillsWidth: true))
                }
            }
            .padding(.horizontal)

            if endsAt != nil {
                Button {
                    endsAt = nil
                    dismiss()
                } label: {
                    Label("Cancel timer", systemImage: "stop.fill")
                }
                .buttonStyle(TonalButtonStyle())
                .padding(.horizontal)
            }

            Spacer()
        }
        .padding()
    }
}

// MARK: - Plate Calculator

private enum PlateUnit: String, CaseIterable, Identifiable {
    case kg, lb
    var id: String { rawValue }
    var label: String { rawValue.uppercased() }

    var defaultBar: Double {
        switch self {
        case .kg: return 20
        case .lb: return 45
        }
    }

    var inventory: [Double] {
        switch self {
        case .kg: return [25, 20, 15, 10, 5, 2.5, 1.25]
        case .lb: return [45, 35, 25, 10, 5, 2.5]
        }
    }
}

private struct PlateBreakdown {
    let platesPerSide: [Double]
    let achievedTotal: Double
    let isExact: Bool
}

private func calculatePlates(targetTotal: Double, bar: Double, inventory: [Double]) -> PlateBreakdown {
    let perSide = (targetTotal - bar) / 2
    if perSide <= 0 {
        return PlateBreakdown(platesPerSide: [], achievedTotal: bar, isExact: abs(targetTotal - bar) < 1e-6)
    }
    var plates: [Double] = []
    var remaining = perSide
    for plate in inventory.sorted(by: >) {
        while remaining + 1e-9 >= plate {
            plates.append(plate)
            remaining -= plate
        }
    }
    let achievedTotal = bar + 2 * plates.reduce(0, +)
    return PlateBreakdown(
        platesPerSide: plates,
        achievedTotal: achievedTotal,
        isExact: abs(targetTotal - achievedTotal) < 1e-6
    )
}

private func formatPlate(_ value: Double) -> String {
    if abs(value - value.rounded()) < 1e-6 { return "\(Int(value))" }
    return String(format: "%.2f", value).replacingOccurrences(of: "0+$", with: "", options: .regularExpression)
        .replacingOccurrences(of: "\\.$", with: "", options: .regularExpression)
}

private struct PlateCalculatorSheet: View {
    init(defaultUnit: PlateUnit = .kg) {
        _unit = State(initialValue: defaultUnit)
    }

    @State private var unit: PlateUnit
    @State private var targetText: String = ""
    @State private var barText: String = ""
    @Environment(\.dismiss) private var dismiss

    private var bar: Double { Double(barText) ?? unit.defaultBar }
    private var target: Double? { Double(targetText) }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Picker("Unit", selection: $unit) {
                        ForEach(PlateUnit.allCases) { Text($0.label).tag($0) }
                    }
                    .pickerStyle(.segmented)
                    .onChange(of: unit) { _, _ in barText = "" }
                }
                Section {
                    HStack {
                        Text("Target")
                        Spacer()
                        TextField("0", text: $targetText)
                            .keyboardType(.decimalPad)
                            .multilineTextAlignment(.trailing)
                            .frame(maxWidth: 100)
                        Text(unit.label).foregroundColor(.fitOnSurfaceVariant)
                    }
                    HStack {
                        Text("Bar")
                        Spacer()
                        TextField(formatPlate(unit.defaultBar), text: $barText)
                            .keyboardType(.decimalPad)
                            .multilineTextAlignment(.trailing)
                            .frame(maxWidth: 100)
                        Text(unit.label).foregroundColor(.fitOnSurfaceVariant)
                    }
                }
                Section("Plates per side") {
                    if let target = target {
                        if target < bar {
                            Label("Target is less than the bar weight (\(formatPlate(bar)) \(unit.label))",
                                  systemImage: "exclamationmark.circle")
                                .foregroundColor(.red)
                                .font(.fitSupporting)
                        } else {
                            let breakdown = calculatePlates(targetTotal: target, bar: bar, inventory: unit.inventory)
                            if breakdown.platesPerSide.isEmpty {
                                Text("Just the bar — no plates needed.")
                                    .font(.subheadline)
                            } else {
                                let grouped = Dictionary(grouping: breakdown.platesPerSide, by: { $0 })
                                    .sorted { $0.key > $1.key }
                                ForEach(grouped, id: \.key) { plate, copies in
                                    HStack {
                                        Text("\(copies.count) ×")
                                            .foregroundColor(.fitOnSurfaceVariant)
                                        Text("\(formatPlate(plate)) \(unit.label)")
                                            .font(.body.bold())
                                    }
                                }
                            }

                            HStack(spacing: 6) {
                                Image(systemName: breakdown.isExact ? "checkmark.circle.fill" : "info.circle.fill")
                                    .foregroundColor(breakdown.isExact ? .accentColor : .orange)
                                Text(breakdown.isExact
                                    ? "Total \(formatPlate(breakdown.achievedTotal)) \(unit.label)"
                                    : "Closest available: \(formatPlate(breakdown.achievedTotal)) \(unit.label)")
                                    .font(.fitSupporting)
                                    .foregroundColor(breakdown.isExact ? .accentColor : .orange)
                            }
                        }
                    } else {
                        Text("Enter a target weight to see the plate breakdown.")
                            .font(.fitSupporting)
                            .foregroundColor(.fitOnSurfaceVariant)
                    }
                }
            }
            .navigationTitle("Plate Calculator")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
    }
}
