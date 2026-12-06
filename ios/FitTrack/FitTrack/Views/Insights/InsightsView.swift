import SwiftUI
import SwiftData

struct InsightsView: View {
    @Environment(\.modelContext) private var modelContext
    @EnvironmentObject var proManager: ProManager
    @State private var allInsights: [MuscleInsightData] = []
    @State private var selectedInsight: MuscleInsightData?
    @State private var isLoading = true
    @State private var volumeSummary = ""

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 12) {
                    if !isLoading && selectedInsight == nil {
                        volumeTile
                    }
                    if isLoading {
                        ProgressView("Running ML analysis...")
                            .padding(32)
                    } else if let insight = selectedInsight {
                        detailView(insight)
                        if !proManager.isPro {
                            paywallFooter
                        }
                    } else if !allInsights.isEmpty {
                        overviewList
                    } else {
                        emptyView
                    }
                }
                .padding(.horizontal, Fit.gutter)
                .padding(.vertical, 16)
            }
            .scrollContentBackground(.hidden)
            .background(Color.fitBackground)
            .navigationTitle(selectedInsight != nil ? selectedInsight!.muscleGroup.displayName : "Insights")
            .toolbar {
                if selectedInsight != nil {
                    ToolbarItem(placement: .navigationBarLeading) {
                        Button("Back") { selectedInsight = nil }
                    }
                }
            }
            .onAppear { loadInsights() }
        }
    }

    /// Entry point for the Weekly Volume screen.
    private var volumeTile: some View {
        NavigationLink { VolumeGuidanceView() } label: {
            HStack(spacing: 12) {
                IconBadge(systemName: "chart.bar.fill", tint: .fitSecondary, size: 40)
                VStack(alignment: .leading, spacing: 2) {
                    Text("Weekly volume").font(.fitRowTitle).foregroundStyle(Color.primary)
                    Text(volumeSummary).font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
                }
                Spacer()
                SmallChevron()
            }
            .padding()
            .fitCard()
        }
        .buttonStyle(.plain)
    }

    private var emptyView: some View {
        VStack(spacing: 12) {
            Image(systemName: "brain.head.profile").fitScaledFont(48).foregroundStyle(Color.fitOnSurfaceVariant.opacity(0.5))
            Text("No data for analysis").font(.headline)
            Text("Complete a few workouts first").font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
        }
        .padding(32)
    }

    private var overviewList: some View {
        let visibleInsights = proManager.isPro ? allInsights : Array(allInsights.prefix(1))
        let lockedInsights = proManager.isPro ? [] : Array(allInsights.dropFirst())

        return VStack(spacing: 8) {
            Text("Muscle Group Scores")
                .font(.headline)
                .frame(maxWidth: .infinity, alignment: .leading)

            ForEach(visibleInsights) { insight in
                overviewCard(insight)
            }

            if !lockedInsights.isEmpty {
                paywallTeaser(lockedNames: lockedInsights.map { $0.muscleGroup.displayName })
            }
        }
    }

    private func overviewCard(_ insight: MuscleInsightData) -> some View {
        Button { selectedInsight = insight } label: {
            HStack {
                VStack(alignment: .leading) {
                    Text(insight.muscleGroup.displayName).font(.fitRowTitle)
                    HStack(spacing: 12) {
                        Text(insight.strengthTrend.rawValue).font(.fitSupporting)
                            .foregroundColor(trendColor(insight.strengthTrend))
                        Text("\(String(format: "%.0f", insight.weeklyVolumeSets)) sets/wk")
                            .font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
                        if insight.isPlateaued {
                            Text("Plateaued").font(.fitSupporting).foregroundColor(.fitTrackWarning)
                        }
                    }
                    if !insight.recommendations.isEmpty {
                        Text("\(insight.recommendations.count) recommendations")
                            .font(.fitMeta).foregroundColor(.accentColor)
                    }
                }
                Spacer()
                VStack {
                    Text("\(Int(insight.overallScore))").font(.fitStat).monospacedDigit()
                        .foregroundColor(scoreColor(insight.overallScore))
                    Text("Score").font(.fitMeta).foregroundStyle(Color.fitOnSurfaceVariant)
                }
            }
            .padding()
            .fitCard()
        }
        .buttonStyle(.plain)
    }

    private func paywallTeaser(lockedNames: [String]) -> some View {
        let preview = lockedNames.prefix(4).joined(separator: ", ")
        let suffix = lockedNames.count > 4 ? ", and \(lockedNames.count - 4) more" : ""
        return VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 8) {
                Image(systemName: "lock.fill").foregroundColor(.accentColor)
                Text("\(lockedNames.count) more insights with Pro")
                    .font(.fitRowTitle)
            }
            Text("Unlock plateau detection, frequency analysis, and personalized recommendations for \(preview)\(suffix).")
                .font(.fitSupporting)
                .foregroundStyle(Color.fitOnSurfaceVariant)
            NavigationLink {
                UpgradeView()
            } label: {
                Label("Unlock with Pro", systemImage: "star.fill")
                    .font(.fitSupportingStrong)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 8)
                    .accentFill()
            }
        }
        .padding()
        .frame(maxWidth: .infinity, alignment: .leading)
        .fitCard(tint: Color.accentColor)
    }

    private var paywallFooter: some View {
        VStack(spacing: 8) {
            Text("Like this preview?").font(.fitRowTitle)
            Text("Unlock insights for every muscle group with Pro.")
                .font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
                .multilineTextAlignment(.center)
            NavigationLink {
                UpgradeView()
            } label: {
                Label("Upgrade to Pro", systemImage: "star.fill")
                    .font(.fitSupportingStrong)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 8)
                    .accentFill()
            }
        }
        .padding()
        .frame(maxWidth: .infinity)
        .fitCard(tint: Color.accentColor)
    }

    private func detailView(_ insight: MuscleInsightData) -> some View {
        VStack(spacing: 12) {
            // Score card
            HStack(spacing: 20) {
                scoreItem("Score", "\(Int(insight.overallScore))/100", scoreColor(insight.overallScore))
                scoreItem("Fatigue", "\(Int(insight.fatigueScore))%", fatigueColor(insight.fatigueScore))
                scoreItem("Balance", "\(Int(insight.balanceScore))/100", scoreColor(insight.balanceScore))
                scoreItem("Sets/Wk", String(format: "%.0f", insight.weeklyVolumeSets), .accentColor)
            }
            .padding()
            .fitCard()

            // Phase & Recovery
            HStack {
                Label(insight.trainingPhase.rawValue, systemImage: "figure.strengthtraining.traditional")
                Spacer()
                Label(insight.recoveryStatus.rawValue, systemImage: "heart.fill")
                    .foregroundColor(fatigueColor(insight.fatigueScore))
            }
            .font(.fitSupporting)
            .padding()
            .fitCard()

            if insight.isPlateaued {
                HStack {
                    Image(systemName: "exclamationmark.triangle.fill").foregroundColor(.fitTrackWarning)
                    Text("Plateau detected (\(insight.plateauDurationSessions) sessions)")
                        .font(.fitSupporting)
                }
                .padding()
                .fitCard(tint: Color.fitTrackWarning)
            }

            // Recommendations
            if !insight.recommendations.isEmpty {
                Text("ML Recommendations").font(.fitSectionTitle).frame(maxWidth: .infinity, alignment: .leading)
                ForEach(insight.recommendations) { rec in
                    HStack(alignment: .top, spacing: 12) {
                        Image(systemName: recIcon(rec.type))
                            .foregroundColor(recColor(rec.type))
                        VStack(alignment: .leading, spacing: 2) {
                            HStack {
                                Text(rec.title).font(.fitRowTitle)
                                Spacer()
                                Text("\(Int(rec.confidence * 100))%").font(.fitMeta).foregroundStyle(Color.fitOnSurfaceVariant)
                            }
                            Text(rec.description).font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
                        }
                    }
                    .padding()
                    .fitCard(tint: recColor(rec.type))
                }
            }

            // Exercise insights
            if !insight.exerciseInsights.isEmpty {
                Text("Per-Exercise Analysis").font(.fitSectionTitle).frame(maxWidth: .infinity, alignment: .leading)
                ForEach(insight.exerciseInsights) { ex in
                    VStack(alignment: .leading, spacing: 4) {
                        HStack {
                            Text(ex.exerciseName).font(.fitRowTitle)
                            Spacer()
                            Image(systemName: trendIcon(ex.strengthTrend))
                                .foregroundColor(trendColor(ex.strengthTrend))
                        }
                        HStack {
                            Text("1RM: \(String(format: "%.1f", ex.estimated1RM))kg").font(.fitSupporting)
                            Text("Best: \(String(format: "%.1f", ex.bestWeight))kg").font(.fitSupporting)
                        }
                        if ex.rSquared > 0.2 && ex.predicted1RMNext > ex.estimated1RM {
                            Text("Predicted: \(String(format: "%.1f", ex.predicted1RMNext))kg (\(Int(ex.rSquared * 100))%)")
                                .font(.fitMeta).foregroundColor(.fitTrackSuccess)
                        }
                        if ex.isPlateaued { Text("Plateaued").font(.fitMeta).foregroundColor(.fitTrackWarning) }
                        Text("\(ex.sessionCount) sessions").font(.fitMeta).foregroundStyle(Color.fitOnSurfaceVariant)
                    }
                    .padding()
                    .fitCard()
                }
            }
        }
    }

    private func scoreItem(_ label: String, _ value: String, _ color: Color) -> some View {
        VStack {
            Text(value).font(.system(.title3, design: .rounded).bold()).monospacedDigit().foregroundColor(color)
            Text(label).font(.fitMeta).foregroundStyle(Color.fitOnSurfaceVariant)
        }
        .frame(maxWidth: .infinity)
    }

    private func loadInsights() {
        let engine = MlAnalysisEngine(context: modelContext)
        allInsights = engine.analyzeAllMuscleGroups()
        volumeSummary = VolumeGuidanceSummary.text(in: modelContext)
        isLoading = false
    }

    private func trendColor(_ t: TrendDirection) -> Color {
        switch t {
        case .improving: return .fitTrackSuccess
        case .slightlyImproving: return .fitTrackSuccess.opacity(0.7)
        case .declining: return .fitTrackDanger
        case .slightlyDeclining: return .fitTrackDanger.opacity(0.7)
        default: return .fitTrackWarning
        }
    }

    private func trendIcon(_ t: TrendDirection) -> String {
        switch t {
        case .improving, .slightlyImproving: return "arrow.up.right"
        case .declining, .slightlyDeclining: return "arrow.down.right"
        default: return "arrow.right"
        }
    }

    private func scoreColor(_ s: Double) -> Color { s >= 70 ? .fitTrackSuccess : s >= 40 ? .fitTrackWarning : .fitTrackDanger }
    private func fatigueColor(_ f: Double) -> Color { f < 25 ? .fitTrackSuccess : f < 50 ? .fitTrackWarning : .fitTrackDanger }

    private func recIcon(_ t: RecommendationType) -> String {
        switch t {
        case .increaseWeight: return "arrow.up.right"
        case .increaseVolume: return "plus.circle"
        case .increaseFrequency: return "repeat"
        case .deload: return "arrow.down.right"
        case .changeExercise: return "arrow.triangle.2.circlepath"
        case .periodizationShift: return "arrow.2.squarepath"
        case .muscleBalance: return "scale.3d"
        case .recovery: return "bed.double.fill"
        }
    }

    private func recColor(_ t: RecommendationType) -> Color {
        switch t {
        case .increaseWeight: return .fitTrackSuccess
        case .increaseVolume, .increaseFrequency, .periodizationShift: return .blue
        case .deload, .muscleBalance: return .fitTrackWarning
        case .changeExercise: return .teal
        case .recovery: return .fitTrackDanger
        }
    }
}
