import SwiftUI
import SwiftData
import Charts

struct HomeView: View {
    @Environment(\.modelContext) private var modelContext
    @Environment(\.dynamicTypeSize) private var typeSize
    /// Width of a plan-day card; grows with the text size.
    @ScaledMetric(relativeTo: .body) private var planCardWidth: CGFloat = 176
    /// Icon box of a quick-action tile, so the four stay the same height.
    @ScaledMetric(relativeTo: .body) private var quickIconBox: CGFloat = 24
    @EnvironmentObject private var healthKit: HealthKitService
    @EnvironmentObject var proManager: ProManager
    @Query(sort: \Workout.startTime, order: .reverse) private var workouts: [Workout]
    @Query private var userPlans: [UserPlan]

    // Home Workout sheet state. `pendingHomeExercises` is set when the sheet
    // generates a workout; the navigationDestination flip then pushes the
    // active workout. We can't push directly from inside the sheet callback
    // because the sheet is still presented at that point.
    @State private var showHomeWorkoutSheet = false
    @State private var pendingHomeExercises: [Exercise] = []
    @State private var navigateToGeneratedWorkout = false

    // Improvement Tips state. Refreshed off-main via `.task`. The plan-swap
    // flow lives here: tapping an actionable suggestion populates `swapState`,
    // step 1 sets `chosenRoutineId`, step 2 commits the swap.
    @State private var suggestions: [Suggestion] = []
    @State private var swapState: PlanSwapState?
    @State private var swapToast: String?

    /// A workout the app was killed in the middle of; offered for resume at
    /// the top of Home until it's finished or discarded.
    @State private var resumeDraft: WorkoutDraft?
    @State private var navigateToResume = false

    /// Deep links from widgets, Siri and Shortcuts land here.
    @ObservedObject private var router = DeepLinkRouter.shared
    @State private var linkedRoutine: Routine?
    @State private var navigateToLinkedWorkout = false
    @State private var showLogPastFromLink = false
    @State private var showWhatsNew = false
    @State private var checkedWhatsNew = false

    /// Suggested muscle group when opening the sheet — primary muscle of the
    /// first plan day's routine, or chest as the catch-all default.
    private var suggestedHomeMuscleGroup: MuscleGroup? {
        guard let routine = userPlans.sorted(by: { $0.dayOrder < $1.dayOrder }).first?.routine else {
            return nil
        }
        let groups = routine.exercises.compactMap { $0.exercise?.muscleGroup }
        guard !groups.isEmpty else { return nil }
        let counts = Dictionary(grouping: groups, by: { $0 }).mapValues(\.count)
        return counts.max(by: { $0.value < $1.value })?.key
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 16) {
                    if let draft = resumeDraft {
                        resumeTile(draft)
                    }

                    // My Plan preview
                    if !userPlans.isEmpty {
                        myPlanSection
                    } else {
                        setupPlanCard
                    }

                    // Pro upgrade banner
                    if !proManager.isPro {
                        NavigationLink(destination: UpgradeView()) {
                            HStack {
                                Image(systemName: "star.fill")
                                    .foregroundColor(.yellow)
                                VStack(alignment: .leading) {
                                    Text("Upgrade to Pro").font(.fitRowTitle)
                                    Text(FeatureCatalog.proTagline).font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
                                }
                                Spacer()
                                SmallChevron()
                            }
                            .padding()
                            .fitCard()
                        }
                        .buttonStyle(.plain)
                    }

                    // Stats
                    statsCard

                    // Steps (Apple Health)
                    if healthKit.isAvailable {
                        StepsCard(
                            summary: healthKit.stepsSummary,
                            promptNeeded: healthKit.stepsPromptNeeded,
                            onConnect: { Task { await healthKit.requestStepsAuthorization() } }
                        )
                    }

                    // Quick actions
                    quickActions

                    // Train at home — secondary CTA, distinct from the Quick
                    // Workout entry. Uses a person/yoga icon to avoid the
                    // "house = go home" overload.
                    Button {
                        showHomeWorkoutSheet = true
                    } label: {
                        HStack {
                            Image(systemName: "figure.mind.and.body")
                            VStack(alignment: .leading) {
                                Text("Home Workout").font(.fitRowTitle)
                                Text("No-equipment session for today's muscle group")
                                    .font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
                            }
                            Spacer()
                            SmallChevron()
                        }
                        .padding()
                        .fitCard()
                    }
                    .buttonStyle(.plain)

                    // Improvement Tips
                    improvementTipsSection

                    // Recent workouts
                    recentWorkoutsSection
                }
                .padding(.horizontal, Fit.gutter)
                .padding(.vertical, 16)
            }
            .fitScreenBackground()
            .navigationTitle("FitTrack")
            .task { await healthKit.refreshSteps() }
            .onAppear {
                refreshResumeDraft()
                consumeDeepLink()
                // Once per launch: tell returning users what changed.
                if !checkedWhatsNew {
                    checkedWhatsNew = true
                    let finished = workouts.contains { $0.endTime != nil }
                    if WhatsNew.shouldAutoShow(hasFinishedWorkouts: finished) { showWhatsNew = true }
                }
            }
            .onChange(of: router.pending) { _, _ in consumeDeepLink() }
            .navigationDestination(isPresented: $navigateToResume) {
                ActiveWorkoutView(routine: nil, resumeDraft: resumeDraft)
            }
            .navigationDestination(isPresented: $navigateToLinkedWorkout) {
                ActiveWorkoutView(routine: linkedRoutine)
            }
            .sheet(isPresented: $showLogPastFromLink) { LogPastWorkoutView() }
            .sheet(isPresented: $showWhatsNew) {
                WhatsNewSheet { DeepLinkRouter.shared.pending = .guide }
            }
            .sheet(isPresented: $showHomeWorkoutSheet) {
                HomeWorkoutSheet(defaultGroup: suggestedHomeMuscleGroup) { exercises in
                    pendingHomeExercises = exercises
                    navigateToGeneratedWorkout = true
                }
            }
            .navigationDestination(isPresented: $navigateToGeneratedWorkout) {
                ActiveWorkoutView(routine: nil, initialExercises: pendingHomeExercises)
            }
            // Plan-swap two-step. Drives off `swapState`:
            //   * present == nil          → no sheet
            //   * chosenRoutineId == nil  → step 1 (pick routine)
            //   * chosenRoutineId set     → step 2 (pick day)
            .sheet(isPresented: Binding(
                get: { swapState != nil && swapState?.chosenRoutineId == nil },
                set: { if !$0 { swapState = nil } }
            )) {
                if let state = swapState {
                    PickRoutineSheet(
                        state: state,
                        onPick: { id in pickRoutineForSwap(id) },
                        onDismiss: { swapState = nil }
                    )
                }
            }
            .sheet(isPresented: Binding(
                get: { swapState?.chosenRoutineId != nil },
                set: { if !$0 { swapState = nil } }
            )) {
                if let state = swapState {
                    PickDaySheet(
                        state: state,
                        onPick: { id in commitSwap(planId: id) },
                        onDismiss: { swapState = nil }
                    )
                }
            }
            .task(id: workouts.count) {
                await refreshSuggestions()
            }
            .alert(swapToast ?? "", isPresented: Binding(
                get: { swapToast != nil },
                set: { if !$0 { swapToast = nil } }
            )) {
                Button("OK", role: .cancel) {}
            }
        }
    }

    // MARK: - Resume

    /// Act on a pending widget / shortcut request. A workout already in
    /// progress always wins, so a stray "start" can't orphan logged sets.
    private func consumeDeepLink() {
        guard let action = router.pending else { return }
        // Tabs and the guide are handled by ContentView / Settings.
        switch action {
        case .tab, .guide: return
        default: break
        }
        router.pending = nil
        refreshResumeDraft()
        switch action {
        case .tab, .guide:
            break
        case .log:
            showLogPastFromLink = true
        case .repeatWorkout:
            let exercises = router.repeatExercises
            router.repeatExercises = []
            // One workout at a time: an open one wins.
            if router.workoutOnScreen {
                break
            } else if resumeDraft != nil {
                navigateToResume = true
            } else if !exercises.isEmpty {
                pendingHomeExercises = exercises
                navigateToGeneratedWorkout = true
            }
        case .resume:
            if resumeDraft != nil && !router.workoutOnScreen { navigateToResume = true }
        case .start(let routineKey):
            if router.workoutOnScreen {
                // Already in a workout: nothing to open.
            } else if resumeDraft != nil {
                navigateToResume = true
            } else {
                let routines = (try? modelContext.fetch(FetchDescriptor<Routine>())) ?? []
                linkedRoutine = routineKey.flatMap { key in routines.first { DeepLinkRouter.key(for: $0) == key } }
                navigateToLinkedWorkout = true
            }
        }
    }

    private func refreshResumeDraft() {
        guard let draft = WorkoutDraftStore.load(),
              WorkoutDraftStore.resolveWorkout(draft, in: modelContext) != nil else {
            resumeDraft = nil
            return
        }
        resumeDraft = draft
    }

    private func resumeTile(_ draft: WorkoutDraft) -> some View {
        let logged = draft.exercises.reduce(0) { $0 + $1.sets.filter { $0.isCompleted && !$0.isWarmup }.count }
        // At larger text sizes the button moves under the text, which would
        // otherwise be squeezed into a narrow column.
        let stacked = typeSize >= .xLarge
        let resume = Button("Resume") { navigateToResume = true }
            .buttonStyle(CompactButtonStyle())
        return Tile {
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 14) {
                    IconBadge(systemName: "play.fill", tint: .fitTertiary, size: 44)
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Workout in progress").font(.fitRowTitle)
                        Text("\(draft.exercises.count) exercises · \(logged) sets logged · started \(draft.startedAt.formatted(date: .omitted, time: .shortened))")
                            .font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
                    }
                    Spacer(minLength: 0)
                    if !stacked { resume }
                }
                if stacked { resume }
            }
        }
    }

    // MARK: - Improvement Tips

    private var improvementTipsSection: some View {
        Group {
            if !suggestions.isEmpty {
                VStack(alignment: .leading, spacing: 8) {
                    Text("Improvement Tips")
                        .font(.fitSectionTitle)
                    ForEach(suggestions.prefix(3)) { s in
                        SuggestionCard(
                            suggestion: s,
                            onTap: s.isActionable ? { applySuggestion(s) } : nil
                        )
                    }
                }
            }
        }
    }

    @MainActor
    private func refreshSuggestions() async {
        suggestions = ProgressAnalyzer.generateSuggestions(context: modelContext)
    }

    private func applySuggestion(_ suggestion: Suggestion) {
        guard suggestion.kind == .increaseFrequency else { return }
        let (state, error) = PlanSwapPlanner.prepareSwap(
            suggestion: suggestion,
            context: modelContext
        )
        if let state {
            swapState = state
        } else {
            swapToast = error ?? "Couldn't prepare a swap."
        }
    }

    private func pickRoutineForSwap(_ routineId: PersistentIdentifier) {
        guard let current = swapState else { return }
        let (days, recommended) = PlanSwapPlanner.computeDayOptions(
            for: current.suggestion,
            context: modelContext
        )
        var updated = current
        updated.chosenRoutineId = routineId
        updated.dayOptions = days
        updated.recommendedDayPlanId = recommended
        swapState = updated
    }

    private func commitSwap(planId: PersistentIdentifier) {
        guard let state = swapState,
              let routineId = state.chosenRoutineId,
              let day = state.dayOptions.first(where: { $0.id == planId }),
              let chosen = state.routineOptions.first(where: { $0.id == routineId })
        else {
            swapToast = "That option is no longer available."
            swapState = nil
            return
        }
        let oldName = day.routineName
        day.plan.routine = chosen.routine
        try? modelContext.save()
        swapToast = "Day \(day.dayOrder): '\(oldName)' → '\(chosen.routine.name)'"
        swapState = nil
        Task { await refreshSuggestions() }
    }

    private var myPlanSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text("My Plan").font(.fitSectionTitle)
                if let prog = userPlans.first?.programName {
                    Text(prog).font(.fitSupporting).foregroundColor(.accentColor)
                }
                Spacer()
                NavigationLink("View All") { MyPlanView() }
                    .font(.fitSupporting)
            }

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 12) {
                    ForEach(userPlans.sorted { $0.dayOrder < $1.dayOrder }, id: \.self) { plan in
                        NavigationLink(destination: ActiveWorkoutView(routine: plan.routine)) {
                            VStack(alignment: .leading, spacing: 4) {
                                Text(plan.programName != nil ? "Day \(plan.dayOrder)" : "Workout")
                                    .font(.fitSupporting).foregroundColor(.accentColor)
                                Text(plan.routine?.name ?? "Workout")
                                    .font(.fitRowTitle)
                                    .lineLimit(1)
                                    .minimumScaleFactor(0.85)
                                Text("\(plan.routine?.exercises.count ?? 0) exercises")
                                    .font(.fitMeta).foregroundStyle(Color.fitOnSurfaceVariant)
                                Label("Start", systemImage: "play.fill")
                                    .font(.fitSupportingStrong)
                                    .padding(.horizontal, 12).padding(.vertical, 6)
                                    .accentFill()
                            }
                            .padding()
                            .frame(width: planCardWidth, alignment: .leading)
                            .fitCard()
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
    }

    private var setupPlanCard: some View {
        NavigationLink(destination: RoutineListView()) {
            HStack {
                Image(systemName: "calendar")
                VStack(alignment: .leading) {
                    Text("Set up your workout plan").font(.fitRowTitle)
                    Text("Choose a 3-day or 5-day program").font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
                }
                Spacer()
                SmallChevron()
            }
            .padding()
            .fitCard()
        }
        .buttonStyle(.plain)
    }

    private var statsCard: some View {
        let completed = workouts.filter(\.isCompleted)
        // Monday-anchored start of this week, matching the Android calc.
        let now = Date()
        let cal = Calendar.current
        let weekday = cal.component(.weekday, from: now)
        let daysSinceMonday = (weekday + 5) % 7
        let startOfWeek = cal.date(byAdding: .day, value: -daysSinceMonday,
                                   to: cal.startOfDay(for: now)) ?? now
        let thisWeek = completed.filter { $0.startTime >= startOfWeek }.count
        // Total volume: sum(weightKg * reps) across working (non-warmup) sets.
        let totalVolumeKg = completed.reduce(0.0) { acc, w in
            acc + w.exercises.reduce(0.0) { eAcc, e in
                eAcc + e.sets.filter { !$0.isWarmup }.reduce(0.0) { sAcc, s in
                    sAcc + s.weightKg * Double(s.reps)
                }
            }
        }
        let isLbs = UserDefaults.standard.string(forKey: "profile_weightUnit") == "lbs"
        let totalVolume = isLbs ? totalVolumeKg * 2.2046226218 : totalVolumeKg
        let unit = isLbs ? "lbs" : "kg"

        let streak = StreakCalculator.compute(completedStartTimes: completed.map(\.startTime))

        return Tile {
            VStack(alignment: .leading, spacing: 14) {
                let streakPill = HStack(spacing: 5) {
                    Image(systemName: "flame.fill").font(.caption.weight(.bold))
                        // One bounce when the streak changes; never with
                        // Reduce Motion (the value then stays constant).
                        .symbolEffect(.bounce, value: FitMotion.isReduced ? 0 : streak.currentWeeks)
                    Text(streak.currentWeeks > 0 ? "\(streak.currentWeeks)-week streak" : "Start a streak")
                        .font(.caption.weight(.semibold))
                        .monospacedDigit()
                        .lineLimit(1)
                }
                .fixedSize()
                .padding(.horizontal, 10).padding(.vertical, 5)
                .background(streak.currentWeeks > 0 ? Color.fitPrimary : Color.fitSurfaceHigh)
                .foregroundStyle(streak.currentWeeks > 0 ? Color.fitOnPrimary : Color.fitOnSurfaceVariant)
                .clipShape(Capsule())
                // The pill drops under the label when both no longer fit.
                ViewThatFits(in: .horizontal) {
                    HStack {
                        Overline(text: "Your progress").fixedSize()
                        Spacer(minLength: 8)
                        streakPill
                    }
                    VStack(alignment: .leading, spacing: 8) {
                        Overline(text: "Your progress")
                        streakPill
                    }
                }
                StatRow {
                    StatValue(value: "\(completed.count)", label: "Total", tint: .fitPrimary)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    StatValue(value: "\(thisWeek)", label: "This week")
                        .frame(maxWidth: .infinity, alignment: .leading)
                    StatValue(value: formatVolume(totalVolume), label: "Volume (\(unit))")
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
            }
        }
    }

    /// Compact volume formatting that matches the Android `formatVolume` helper.
    /// Numbers can hit the millions for power users; collapse to "12.3k" /
    /// "1.2M" so the row never wraps.
    private func formatVolume(_ value: Double) -> String {
        switch value {
        case 1_000_000...: return String(format: "%.1fM", value / 1_000_000)
        case 10_000...: return String(format: "%.0fk", value / 1000)
        case 1_000...: return String(format: "%.1fk", value / 1000)
        default: return String(format: "%.0f", value)
        }
    }

    /// Four shortcuts in a row; two by two once the text is too large for
    /// four labels to fit on one line.
    private var quickActions: some View {
        let columns = Array(
            repeating: GridItem(.flexible(), spacing: 12),
            count: typeSize >= .xxLarge ? 2 : 4
        )
        return LazyVGrid(columns: columns, spacing: 12) {
            NavigationLink(destination: ActiveWorkoutView(routine: nil)) {
                quickActionCard(icon: "dumbbell.fill", label: "Workout")
            }
            NavigationLink(destination: RoutineListView()) {
                quickActionCard(icon: "list.bullet", label: "Routines")
            }
            NavigationLink(destination: ExerciseProgressView()) {
                quickActionCard(icon: "chart.xyaxis.line", label: "Progress")
            }
            NavigationLink(destination: InsightsView()) {
                quickActionCard(icon: "brain.head.profile", label: "Insights")
            }
        }
        .buttonStyle(.plain)
    }

    private func quickActionCard(icon: String, label: String) -> some View {
        VStack(spacing: 4) {
            // Same icon box in every tile so the four are the same height.
            Image(systemName: icon).font(.body).frame(height: quickIconBox)
            Text(label).font(.fitMeta).lineLimit(1).minimumScaleFactor(0.85)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 12)
        .fitCard()
    }

    private var recentWorkoutsSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text("Recent Workouts").font(.fitSectionTitle)
                Spacer()
                NavigationLink("See all") { WorkoutHistoryView() }
                    .font(.fitSupporting)
            }
            if workouts.filter(\.isCompleted).isEmpty {
                Text("No workouts yet. Start your first one!")
                    .font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
                    .frame(maxWidth: .infinity).padding(.vertical, 32)
            } else {
                ForEach(workouts.filter(\.isCompleted).prefix(5), id: \.self) { workout in
                    HStack {
                        VStack(alignment: .leading) {
                            Text(workout.startTime, style: .date).font(.fitRowTitle)
                            Text("\(workout.exercises.count) exercises")
                                .font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
                        }
                        Spacer()
                        if let mins = workout.durationMinutes {
                            Text("\(mins) min").font(.fitSupporting).foregroundColor(.accentColor)
                        }
                    }
                    .padding()
                    .fitCard()
                }
            }
        }
    }
}

// MARK: - Steps card (Apple Health)

/// Daily step count. Before the user has answered the HealthKit prompt it
/// shows a one-tap Connect; afterwards today's total, the 7-day average and
/// a small bar strip of the last week. Mirrors the Android `StepsTile`.
private struct StepsCard: View {
    let summary: StepsSummary?
    let promptNeeded: Bool
    let onConnect: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 12) {
                Image(systemName: "figure.walk")
                    .font(.title3)
                    .foregroundColor(.blue)
                    .frame(width: 40, height: 40)
                    .background(Color.blue.opacity(0.15))
                    .fitControlShape()
                VStack(alignment: .leading, spacing: 2) {
                    Text("Steps").font(.fitRowTitle)
                    Text(subtitle)
                        .font(.fitSupporting)
                        .foregroundColor(.fitOnSurfaceVariant)
                }
                Spacer()
                if promptNeeded {
                    Button("Connect", action: onConnect)
                        .buttonStyle(CompactButtonStyle(level: .tonal, size: .small))
                }
            }
            if !promptNeeded, let summary {
                HStack(alignment: .bottom) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(summary.today.formatted())
                            .font(.fitStat)
                            .monospacedDigit()
                            .lineLimit(1)
                            .minimumScaleFactor(0.6)
                        Overline(text: "Today")
                    }
                    Spacer()
                    weekBars(summary.daily)
                }
            }
        }
        .padding()
        .fitCard()
    }

    private var subtitle: String {
        if promptNeeded { return "Connect Apple Health to see your daily steps" }
        guard let summary else { return "Reading from Apple Health…" }
        return "7-day average \(summary.weeklyAverage.formatted())"
    }

    /// Last seven days as thin bars; today is the rightmost, in the accent.
    private func weekBars(_ daily: [Int]) -> some View {
        let maxValue = max(daily.max() ?? 0, 1)
        return HStack(alignment: .bottom, spacing: 4) {
            ForEach(Array(daily.enumerated()), id: \.offset) { index, value in
                let fraction = max(CGFloat(value) / CGFloat(maxValue), 0.08)
                RoundedRectangle(cornerRadius: 3, style: .continuous)
                    .fill(index == daily.count - 1 ? Color.accentColor : Color.fitOnSurfaceVariant.opacity(0.3))
                    .frame(width: 10, height: 40 * fraction)
            }
        }
        .frame(height: 40, alignment: .bottom)
    }
}

// MARK: - 3-stat helper

private struct HomeStat: View {
    let value: String
    let label: String

    var body: some View {
        VStack(spacing: 2) {
            Text(value)
                .font(.title2.bold())
                .lineLimit(1)
                .minimumScaleFactor(0.7)
            Text(label)
                .font(.fitMeta)
                .foregroundColor(.fitOnSurfaceVariant)
                .multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity)
    }
}

// MARK: - Workout History

struct WorkoutHistoryView: View {
    @EnvironmentObject private var proManager: ProManager
    @Environment(\.modelContext) private var modelContext
    @State private var savingAsRoutine: Workout?
    @State private var routineName = ""
    @State private var showNamePrompt = false
    @State private var savedNotice = false
    @Query(filter: #Predicate<Workout> { $0.endTime != nil },
           sort: \Workout.startTime, order: .reverse)
    private var completedWorkouts: [Workout]

    private var historyCutoff: Date {
        Calendar.current.date(byAdding: .day, value: -ProManager.FreeTier.historyDays, to: Date()) ?? .distantPast
    }

    var body: some View {
        let visible = proManager.isPro
            ? completedWorkouts
            : completedWorkouts.filter { $0.startTime >= historyCutoff }
        let hidden = completedWorkouts.count - visible.count
        let isClamped = !proManager.isPro && hidden > 0

        Group {
            if completedWorkouts.isEmpty {
                emptyState
            } else {
                List {
                    ForEach(visible, id: \.persistentModelID) { workout in
                        WorkoutHistoryRow(
                            workout: workout,
                            // One workout at a time.
                            // Handed to Home, which owns the workout
                            // screen: pushing it from this screen's own
                            // destination sent SwiftUI into an update loop.
                            onRepeat: WorkoutDraftStore.hasDraft ? nil : {
                                DeepLinkRouter.shared.repeatWorkout(
                                    with: workout.exercises
                                        .sorted { $0.orderIndex < $1.orderIndex }
                                        .compactMap(\.exercise)
                                )
                            },
                            onSaveAsRoutine: {
                                savingAsRoutine = workout
                                routineName = RoutineBuilder.defaultName(for: workout)
                                showNamePrompt = true
                            }
                        )
                    }
                    if isClamped {
                        FullHistoryUpgradeCta(
                            hiddenCount: hidden,
                            unit: hidden == 1 ? "older workout" : "older workouts"
                        )
                        .listRowInsets(EdgeInsets(top: 8, leading: 16, bottom: 8, trailing: 16))
                    }
                }
                .listStyle(.plain)
            }
        }
        .navigationTitle("Workout History")
        .navigationBarTitleDisplayMode(.inline)
        .saveAsRoutinePrompt(isPresented: $showNamePrompt, name: $routineName) { name in
            guard let workout = savingAsRoutine else { return }
            savedNotice = RoutineBuilder.save(
                name: name, description: "", items: RoutineBuilder.items(from: workout), context: modelContext
            ) != nil
        }
        .alert("Saved to My routines", isPresented: $savedNotice) {
            Button("OK", role: .cancel) {}
        }
    }

    private var emptyState: some View {
        VStack(spacing: 12) {
            Image(systemName: "dumbbell.fill").fitScaledFont(48).foregroundStyle(Color.fitOnSurfaceVariant.opacity(0.5))
            Text("No workout history").font(.headline)
            Text("Complete your first workout to see it here.")
                .font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
        }
        .padding(32)
    }
}

private struct WorkoutHistoryRow: View {
    let workout: Workout
    /// nil while another workout is in progress.
    var onRepeat: (() -> Void)? = nil
    var onSaveAsRoutine: (() -> Void)? = nil

    private var dateText: String {
        let f = DateFormatter()
        f.dateStyle = .full
        f.timeStyle = .none
        return f.string(from: workout.startTime)
    }

    private var timeText: String {
        let f = DateFormatter()
        f.dateStyle = .none
        f.timeStyle = .short
        return f.string(from: workout.startTime)
    }

    private var summary: String {
        let names = workout.exercises
            .sorted(by: { $0.orderIndex < $1.orderIndex })
            .compactMap { $0.exercise?.name }
        if names.isEmpty { return "\(workout.exercises.count) exercise(s)" }
        return names.joined(separator: ", ")
    }

    var body: some View {
        HStack(alignment: .top, spacing: 8) {
            VStack(alignment: .leading, spacing: 4) {
                Text(dateText).font(.fitRowTitle)
                Text(summary)
                    .font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
                    .lineLimit(2)
                HStack(spacing: 12) {
                    Text(timeText).font(.fitMeta).foregroundStyle(Color.fitOnSurfaceVariant)
                    if let mins = workout.durationMinutes {
                        Text("\(mins) min").font(.fitMeta).foregroundColor(.accentColor)
                    }
                }
            }
            Spacer(minLength: 0)
            if !workout.exercises.isEmpty, onRepeat != nil || onSaveAsRoutine != nil {
                Menu {
                    if let onRepeat {
                        Button(action: onRepeat) { Label("Repeat workout", systemImage: "arrow.clockwise") }
                    }
                    if let onSaveAsRoutine {
                        Button(action: onSaveAsRoutine) { Label("Save as routine", systemImage: "list.bullet.rectangle") }
                    }
                } label: {
                    Image(systemName: "ellipsis")
                        .font(.body.weight(.semibold))
                        .foregroundStyle(Color.fitOnSurfaceVariant)
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
                .accessibilityLabel("Workout actions")
            }
        }
        .padding(.vertical, 4)
    }
}

// MARK: - Per-exercise progress (1RM + volume charts)

struct ExerciseProgressView: View {
    @EnvironmentObject private var proManager: ProManager
    @AppStorage("profile_weightUnit") private var unit = "kg"
    @Query(sort: \Exercise.name) private var exercises: [Exercise]
    @Query(filter: #Predicate<Workout> { $0.endTime != nil })
    private var completedWorkouts: [Workout]

    @State private var selectedMuscleGroup: MuscleGroup?
    @State private var selectedExercise: Exercise?
    /// Per-exercise sparkline data, recomputed when the underlying workout
    /// set changes. Cached so the LazyVStack doesn't recompute on every
    /// SwiftUI render pass — for a large catalog this matters.
    @State private var sparklineData: [PersistentIdentifier: [ProgressDataPoint]] = [:]
    /// Exercises that appear in at least one completed workout. The list is
    /// limited to these — a 700-row catalog of untouched exercises buries the
    /// ones the user actually trains.
    @State private var historyIDs: Set<PersistentIdentifier> = []
    @State private var historyLoaded = false

    private var isLbs: Bool { unit == "lbs" }
    private func toDisplay(_ kg: Double) -> Double {
        isLbs ? kg * 2.2046226218 : kg
    }

    private var historyCutoff: Date {
        Calendar.current.date(byAdding: .day, value: -ProManager.FreeTier.historyDays, to: Date()) ?? .distantPast
    }

    private var filteredExercises: [Exercise] {
        let withHistory = exercises.filter { historyIDs.contains($0.persistentModelID) }
        guard let group = selectedMuscleGroup else { return withHistory }
        return withHistory.filter { $0.muscleGroup == group }
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                muscleGroupChips

                if let exercise = selectedExercise {
                    chartCard(for: exercise)
                }

                Text(selectedExercise == nil ? "Select an exercise to view progress" : "Exercises")
                    .font(.fitRowTitle)
                    .padding(.horizontal, Fit.gutter)

                if historyLoaded && filteredExercises.isEmpty {
                    Text(selectedMuscleGroup == nil
                         ? "Complete a workout to see your exercises here."
                         : "No logged exercises for this muscle group yet.")
                        .font(.fitSupporting)
                        .foregroundStyle(Color.fitOnSurfaceVariant)
                        .padding(.horizontal, Fit.gutter)
                }

                LazyVStack(spacing: 8) {
                    ForEach(filteredExercises, id: \.persistentModelID) { exercise in
                        Button { selectedExercise = exercise } label: {
                            HStack {
                                VStack(alignment: .leading) {
                                    Text(exercise.name).font(.subheadline)
                                    Text(exercise.muscleGroup.displayName)
                                        .font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
                                }
                                Spacer()
                                if let points = sparklineData[exercise.persistentModelID] {
                                    ExerciseSparkline(points: points, convert: toDisplay)
                                }
                                if selectedExercise?.persistentModelID == exercise.persistentModelID {
                                    Image(systemName: "checkmark")
                                        .foregroundColor(.accentColor)
                                }
                            }
                            .padding()
                            .fitCard(tint: selectedExercise?.persistentModelID == exercise.persistentModelID
                                     ? Color.accentColor : nil)
                        }
                        .buttonStyle(.plain)
                        .padding(.horizontal, Fit.gutter)
                    }
                }
            }
            .padding(.vertical)
        }
        .fitScreenBackground()
        .navigationTitle("Progress")
        .navigationBarTitleDisplayMode(.inline)
        // Precompute sparkline data when the workout set changes. Runs off
        // the main render path so the LazyVStack doesn't recompute it per row
        // per re-render. Triggered by workout count change (covers new
        // workouts) and by entering the view fresh.
        .task(id: completedWorkouts.count) {
            await rebuildSparklineData()
        }
    }

    private func rebuildSparklineData() async {
        var map: [PersistentIdentifier: [ProgressDataPoint]] = [:]
        var seen: Set<PersistentIdentifier> = []
        for exercise in exercises {
            let pts = ProgressMath.dataPoints(for: exercise, across: completedWorkouts)
            if !pts.isEmpty { seen.insert(exercise.persistentModelID) }
            if pts.count >= 2 {
                map[exercise.persistentModelID] = Array(pts.suffix(8))
            }
        }
        sparklineData = map
        historyIDs = seen
        historyLoaded = true
    }

    private var muscleGroupChips: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                PillChip(label: "All", selected: selectedMuscleGroup == nil) {
                    selectedMuscleGroup = nil
                    selectedExercise = nil
                }
                ForEach(MuscleGroup.allCases) { group in
                    PillChip(label: group.displayName, selected: selectedMuscleGroup == group) {
                        selectedMuscleGroup = (selectedMuscleGroup == group) ? nil : group
                        selectedExercise = nil
                    }
                }
            }
            .padding(.horizontal, Fit.gutter)
        }
    }

    private func chartCard(for exercise: Exercise) -> some View {
        let allPoints = ProgressMath.dataPoints(for: exercise, across: completedWorkouts)
        let visible = proManager.isPro ? allPoints : allPoints.filter { $0.date >= historyCutoff }
        let hidden = proManager.isPro ? 0 : allPoints.count - visible.count
        return ExerciseChartCard(
            name: exercise.name,
            strength: visible.map { TrendPoint(date: $0.date, value: toDisplay($0.estimated1RM)) },
            volume: visible.map { TrendPoint(date: $0.date, value: toDisplay($0.totalVolume)) },
            unit: unit,
            hiddenCount: hidden
        )
        // A fresh card per exercise, so a scrubbed point never carries over.
        .id(exercise.persistentModelID)
    }
}

/// Est. 1RM trend and session volume for one exercise. Scrubbing either
/// chart highlights the same session in both.
private struct ExerciseChartCard: View {
    let name: String
    /// Oldest first; one point per session.
    let strength: [TrendPoint]
    let volume: [TrendPoint]
    let unit: String
    /// Sessions the free tier is not showing.
    let hiddenCount: Int

    @State private var selection: Int?

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(name).font(.fitRowTitle)

            if let latest = strength.last, let first = strength.first {
                HStack(alignment: .firstTextBaseline) {
                    StatValue(value: Self.number(latest.value), label: "Est. 1RM · \(unit)", tint: .fitPrimary, hero: true)
                    Spacer()
                    if strength.count > 1 { changeChip(latest.value - first.value) }
                }
                if strength.count > 1 {
                    TrendChart(points: strength, showsRecord: true, selection: $selection) {
                        "\(Self.number($0)) \(unit)"
                    }
                    Overline(text: "Total volume · \(unit)")
                    VolumeBarChart(points: volume, selection: $selection) {
                        "\(Self.number($0)) \(unit)"
                    }
                } else {
                    Text("Log one more session to see a trend.")
                        .font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
                }
            } else {
                Text("No data yet — complete a workout with this exercise to see your progress.")
                    .font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
            }

            if hiddenCount > 0 {
                FullHistoryUpgradeCta(hiddenCount: hiddenCount, unit: "data points")
            }
        }
        .padding(Fit.cardPadding)
        .frame(maxWidth: .infinity, alignment: .leading)
        .fitCard()
        .padding(.horizontal, Fit.gutter)
    }

    /// Change since the first session shown. A drop is stated, not alarmed.
    @ViewBuilder
    private func changeChip(_ delta: Double) -> some View {
        let amount = "\(Self.number(abs(delta))) \(unit)"
        if abs(delta) < 0.05 {
            ChangeChip(text: "No change")
        } else if delta > 0 {
            ChangeChip(text: "+\(amount)", systemImage: "arrow.up.right", tone: .good)
        } else {
            ChangeChip(text: "−\(amount)", systemImage: "arrow.down.right")
        }
    }

    /// "102.5", "100", "4,250".
    private static func number(_ value: Double) -> String {
        if abs(value) >= 1000 { return value.formatted(.number.precision(.fractionLength(0))) }
        return value.formatted(.number.precision(.fractionLength(0...1)))
    }
}

// MARK: - Shared upgrade CTA

private struct FullHistoryUpgradeCta: View {
    let hiddenCount: Int
    let unit: String

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("Showing the last \(ProManager.FreeTier.historyDays) days")
                .font(.fitRowTitle)
            Text("\(hiddenCount) \(unit) hidden. Unlock full history with Pro.")
                .font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
            NavigationLink {
                UpgradeView()
            } label: {
                Label("Unlock with Pro", systemImage: "star.fill")
                    .font(.fitSupportingStrong)
                    .padding(.horizontal, 12).padding(.vertical, 6)
                    .accentFill()
            }
        }
        .padding()
        .frame(maxWidth: .infinity, alignment: .leading)
        .fitCard(tint: Color.accentColor)
    }
}

// MARK: - Per-exercise progression math

/// Pure value type representing a single workout's contribution to an
/// Tiny inline 1RM trend chart used in the exercise picker rows. No labels,
/// no axes — just a thin line so the user can pick the "one that's improving"
/// at a glance. Mirrors Android's `Sparkline` composable.
private struct ExerciseSparkline: View {
    let points: [ProgressDataPoint]
    let convert: (Double) -> Double

    var body: some View {
        Chart(points, id: \.date) { point in
            LineMark(x: .value("x", point.date), y: .value("y", convert(point.estimated1RM)))
                .foregroundStyle(Color.accentColor)
                .interpolationMethod(.monotone)
        }
        .chartXAxis(.hidden)
        .chartYAxis(.hidden)
        .chartPlotStyle { plot in
            plot.background(Color.clear)
        }
        .frame(width: 56, height: 24)
        .padding(.trailing, 6)
    }
}

/// exercise's progress timeline. Mirrors Android's `ProgressDataPoint`.
private struct ProgressDataPoint {
    let date: Date
    let estimated1RM: Double
    let totalVolume: Double
}

private enum ProgressMath {
    /// Walk every completed workout, find sets matching this exercise, and
    /// emit one data point per workout (best-1RM + total volume of working
    /// sets). Sorted ascending by date.
    static func dataPoints(for exercise: Exercise, across workouts: [Workout]) -> [ProgressDataPoint] {
        let target = exercise.persistentModelID
        var points: [ProgressDataPoint] = []
        // Timed / distance exercises have no 1RM or tonnage curve.
        guard exercise.trackingMode == .weightReps else { return points }
        for workout in workouts {
            guard workout.endTime != nil else { continue }
            let matchingExercises = workout.exercises.filter {
                $0.exercise?.persistentModelID == target
            }
            let workingSets = matchingExercises.flatMap { $0.sets }.filter { !$0.isWarmup }
            if workingSets.isEmpty { continue }

            let best1RM = workingSets.map { estimateOneRepMax(weight: $0.weightKg, reps: $0.reps) }.max() ?? 0
            let volume = workingSets.reduce(0.0) { $0 + $1.weightKg * Double($1.reps) }
            points.append(ProgressDataPoint(
                date: workout.startTime,
                estimated1RM: best1RM,
                totalVolume: volume
            ))
        }
        return points.sorted { $0.date < $1.date }
    }

    /// Epley one-rep-max estimate. Matches Android's `estimateOneRepMax` so
    /// numbers line up across platforms.
    private static func estimateOneRepMax(weight: Double, reps: Int) -> Double {
        if reps <= 0 || weight <= 0 { return 0 }
        if reps == 1 { return weight }
        return weight * (1 + Double(reps) / 30.0)
    }
}
