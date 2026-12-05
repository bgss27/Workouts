import SwiftUI

/// Every feature in one place, grouped by what you're trying to do, with an
/// "Open" button that goes there. Content comes from `FeatureCatalog`.
struct GuideView: View {
    @EnvironmentObject private var proManager: ProManager
    @Environment(\.dismiss) private var dismiss
    @State private var showLogPast = false
    @State private var pushed: FeatureCatalog.Destination?

    var body: some View {
        List {
            ForEach(FeatureCatalog.sections) { section in
                Section(section.title) {
                    ForEach(section.entries) { entry in
                        row(entry)
                    }
                }
            }
        }
        .scrollContentBackground(.hidden)
        .background(Color.fitBackground)
        .navigationTitle("Feature guide")
        .navigationBarTitleDisplayMode(.inline)
        .sheet(isPresented: $showLogPast) { LogPastWorkoutView() }
        .navigationDestination(item: $pushed) { screen(for: $0) }
    }

    private func row(_ entry: FeatureCatalog.Entry) -> some View {
        HStack(alignment: .top, spacing: 12) {
            FeatureEntryText(entry: entry, locked: entry.isPro && !proManager.isPro)
            if let destination = entry.destination {
                openControl(destination, title: entry.title)
            }
        }
        .padding(.vertical, 4)
        .listRowBackground(Color.fitSurfaceLow)
    }

    /// Screens in this navigation stack are pushed; tabs and the workout go
    /// through the app's router.
    private func openControl(_ destination: FeatureCatalog.Destination, title: String) -> some View {
        Button {
            switch destination {
            case .routines, .progress, .insights, .weeklyVolume, .bodyMetrics, .history:
                pushed = destination
            case .logPast: showLogPast = true
            case .startWorkout: route(.start(routine: nil))
            case .home: route(.tab(0))
            case .calendar: route(.tab(2))
            case .exercises: route(.tab(3))
            }
        } label: {
            OpenPill()
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Open \(title)")
    }

    @ViewBuilder
    private func screen(for destination: FeatureCatalog.Destination) -> some View {
        switch destination {
        case .routines: RoutineListView()
        case .progress: ExerciseProgressView()
        case .insights: InsightsView()
        case .weeklyVolume: VolumeGuidanceView()
        case .bodyMetrics: BodyMetricsView()
        case .history: WorkoutHistoryView()
        default: EmptyView()
        }
    }

    private func route(_ action: DeepLinkRouter.Action) {
        dismiss()
        DeepLinkRouter.shared.pending = action
    }
}

private struct OpenPill: View {
    var body: some View {
        Text("Open")
            .font(.caption.weight(.semibold))
            .padding(.horizontal, 12)
            .padding(.vertical, 7)
            .background(Color.fitSurfaceHigh)
            .foregroundStyle(Color.fitPrimary)
            .clipShape(Capsule())
    }
}

/// Icon, title, badges and summary for one catalog entry. Shared by the
/// guide rows and the What's new card.
struct FeatureEntryText: View {
    let entry: FeatureCatalog.Entry
    var locked = false
    var showBadges = true

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            Image(systemName: entry.icon)
                .font(.body.weight(.semibold))
                .foregroundStyle(Color.fitPrimary)
                .frame(width: 28)
                .padding(.top, 1)
            VStack(alignment: .leading, spacing: 3) {
                // Badges sit beside a short title and drop below a long one.
                ViewThatFits(in: .horizontal) {
                    HStack(spacing: 6) { title.lineLimit(1); badges }
                    VStack(alignment: .leading, spacing: 3) {
                        title.fixedSize(horizontal: false, vertical: true)
                        HStack(spacing: 6) { badges }
                    }
                }
                Text(entry.summary)
                    .font(.caption)
                    .foregroundStyle(Color.fitOnSurfaceVariant)
                    .fixedSize(horizontal: false, vertical: true)
            }
            Spacer(minLength: 0)
        }
        .accessibilityElement(children: .combine)
    }

    private var title: some View {
        Text(entry.title).font(.subheadline.weight(.semibold))
    }

    @ViewBuilder
    private var badges: some View {
        if showBadges && entry.isNew { badge("NEW", tint: .fitPrimary) }
        if showBadges && entry.isPro {
            badge(locked ? "PRO 🔒" : "PRO", tint: .fitSecondary)
        }
    }

    private func badge(_ text: String, tint: Color) -> some View {
        Text(text)
            .font(.caption2.weight(.heavy))
            .padding(.horizontal, 5)
            .padding(.vertical, 1)
            .background(tint.opacity(0.2))
            .foregroundStyle(tint)
            .clipShape(RoundedRectangle(cornerRadius: 4))
    }
}

/// "What's new": the current release's highlights, shown once after an
/// update and on demand from Settings.
struct WhatsNewSheet: View {
    /// Called when the user asks for the full guide.
    let onSeeAll: () -> Void
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    Text("The latest additions to FitTrack")
                        .font(.subheadline)
                        .foregroundStyle(Color.fitOnSurfaceVariant)
                    ForEach(FeatureCatalog.highlights) { entry in
                        FeatureEntryText(entry: entry, showBadges: false)
                    }
                }
                .padding(Fit.gutter)
            }
            .fitScreenBackground()
            .navigationTitle("What's new")
            .navigationBarTitleDisplayMode(.inline)
            .safeAreaInset(edge: .bottom) {
                HStack(spacing: 10) {
                    Button("See all features") {
                        dismiss()
                        onSeeAll()
                    }
                    .buttonStyle(TonalButtonStyle())
                    Button("Got it") { dismiss() }
                        .buttonStyle(PrimaryButtonStyle())
                }
                .padding(.horizontal, Fit.gutter)
                .padding(.vertical, 10)
                .background(.bar)
            }
        }
        .onDisappear { WhatsNew.markSeen() }
    }
}

enum WhatsNew {
    static func markSeen() {
        UserDefaults.standard.set(FeatureCatalog.release, forKey: FeatureCatalog.seenReleaseKey)
    }

    /// Whether the card should appear on its own. New installs (no finished
    /// workouts) are marked as seen without showing it.
    static func shouldAutoShow(hasFinishedWorkouts: Bool) -> Bool {
        let seen = UserDefaults.standard.integer(forKey: FeatureCatalog.seenReleaseKey)
        guard seen < FeatureCatalog.release else { return false }
        if !hasFinishedWorkouts {
            markSeen()
            return false
        }
        return true
    }
}
