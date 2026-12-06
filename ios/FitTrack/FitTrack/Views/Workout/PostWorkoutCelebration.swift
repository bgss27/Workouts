import SwiftUI
import UIKit

/// Full-screen summary shown after every finished workout: duration, sets,
/// volume, any 1RM personal records, and a Share button that renders the
/// workout card. Mirrors the Android `PostWorkoutCelebration`.
struct PostWorkoutCelebration: View {
    let summary: WorkoutShareSummary
    let prs: [PRResult]
    let displayUnit: String  // "kg" or "lbs"
    /// Name to offer when saving this workout as a routine.
    var routineNameSuggestion = ""
    /// Saves the workout as a routine under the given name and reports
    /// whether it worked. nil when the workout came from a routine already.
    var onSaveAsRoutine: ((String) -> Bool)? = nil
    let onDismiss: () -> Void

    @State private var trophyScale: CGFloat = 0.6
    @State private var cardScale: CGFloat = 0.85
    /// 0 → 1 as the three stats count up.
    @State private var countProgress: Double = 0
    @State private var shareImage: UIImage?
    @State private var routineName = ""
    @State private var showNamePrompt = false
    @State private var savedAsRoutine = false

    private var hasPRs: Bool { !prs.isEmpty }

    var body: some View {
        ZStack {
            Color.black.opacity(0.55).ignoresSafeArea()

            VStack(spacing: 18) {
                Image(systemName: hasPRs ? "trophy.fill" : "checkmark.seal.fill")
                    .fitScaledFont(60)
                    .foregroundStyle(hasPRs ? Color.yellow : Color.fitPrimary)
                    .scaleEffect(trophyScale)

                Text(headline)
                    .font(.system(.title2, design: .rounded).bold())
                    .multilineTextAlignment(.center)

                StatRow {
                    SummaryStat(value: Double(summary.durationMinutes) * countProgress, label: "min") {
                        String(Int($0.rounded()))
                    }
                    SummaryStat(value: Double(summary.setCount) * countProgress, label: "sets") {
                        String(Int($0.rounded()))
                    }
                    SummaryStat(value: summary.volume * countProgress, label: summary.unit) {
                        WorkoutShareSummary.volumeText($0)
                    }
                }

                if summary.streakWeeks > 1 {
                    Label("\(summary.streakWeeks)-week streak", systemImage: "flame.fill")
                        .font(.fitSupportingStrong)
                        .foregroundStyle(Color.fitOnPrimary)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 6)
                        .background(Color.fitPrimary)
                        .clipShape(Capsule())
                }

                if hasPRs {
                    VStack(spacing: 8) {
                        ForEach(prs.prefix(3)) { pr in
                            PrRow(pr: pr, displayUnit: displayUnit)
                        }
                        if prs.count > 3 {
                            Text("+\(prs.count - 3) more")
                                .font(.fitSupporting)
                                .foregroundColor(.fitOnSurfaceVariant)
                        }
                    }
                }

                // Side by side while both labels fit on one line; stacked
                // at text sizes where they would not.
                ViewThatFits(in: .horizontal) {
                    HStack(spacing: 10) {
                        shareButton.fixedSize(horizontal: true, vertical: false)
                        continueButton
                    }
                    VStack(spacing: 8) {
                        continueButton
                        shareButton
                    }
                }
                .padding(.top, 4)

                if onSaveAsRoutine != nil {
                    if savedAsRoutine {
                        Label("Saved to My routines", systemImage: "checkmark.circle.fill")
                            .font(.fitSupportingStrong)
                            .foregroundStyle(Color.fitTrackSuccess)
                    } else {
                        Button {
                            routineName = routineNameSuggestion
                            showNamePrompt = true
                        } label: {
                            Label("Save as routine", systemImage: "list.bullet.rectangle")
                                .font(.fitSupportingStrong)
                        }
                        .tint(Color.fitPrimary)
                    }
                }
            }
            .padding(24)
            .frame(maxWidth: 360)
            .background(Color.fitSurface)
            .clipShape(RoundedRectangle(cornerRadius: Fit.tileRadius, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: Fit.tileRadius, style: .continuous)
                .stroke(Color.fitOutline, lineWidth: 1))
            .scaleEffect(cardScale)
            .padding()
        }
        .onAppear {
            FitHaptics.success()
            // The card settles, the seal bounces once, the stats count up.
            // With Reduce Motion all three are simply there.
            withAnimation(FitMotion.snappy) { cardScale = 1.0 }
            withAnimation(FitMotion.bouncy?.delay(0.1)) { trophyScale = 1.0 }
            withAnimation(FitMotion.count?.delay(0.15)) { countProgress = 1 }
        }
        .saveAsRoutinePrompt(isPresented: $showNamePrompt, name: $routineName) { name in
            withAnimation(FitMotion.fade) { savedAsRoutine = onSaveAsRoutine?(name) ?? false }
        }
        .sheet(isPresented: Binding(get: { shareImage != nil }, set: { if !$0 { shareImage = nil } })) {
            if let shareImage {
                ShareImageSheet(image: shareImage, text: shareText)
                    .presentationDetents([.medium, .large])
            }
        }
    }

    private var shareButton: some View {
        Button {
            shareImage = WorkoutShareRenderer.render(summary)
        } label: {
            Label("Share", systemImage: "square.and.arrow.up")
        }
        .buttonStyle(TonalButtonStyle())
    }

    private var continueButton: some View {
        Button(action: onDismiss) {
            Text("Continue")
        }
        .buttonStyle(PrimaryButtonStyle())
    }

    private var headline: String {
        if prs.count == 1 { return "New Personal Record!" }
        if prs.count > 1 { return "\(prs.count) New PRs!" }
        return "Workout complete"
    }

    private var shareText: String {
        "\(summary.durationMinutes) min · \(summary.setCount) sets · \(summary.volumeText) \(summary.unit) with FitTrack"
    }
}

private struct SummaryStat: View {
    let value: Double
    let label: String
    let format: (Double) -> String

    var body: some View {
        VStack(spacing: 2) {
            CountingText(value: value, format: format)
                .font(.fitStat)
                .monospacedDigit()
                .lineLimit(1)
                .minimumScaleFactor(0.6)
                .dynamicTypeSize(...DynamicTypeSize.accessibility2)
            Overline(text: label)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 12)
        .padding(.horizontal, 10)
        .background(Color.fitSurfaceHigh)
        .fitControlShape()
    }
}

private struct PrRow: View {
    let pr: PRResult
    let displayUnit: String

    var body: some View {
        HStack(spacing: 10) {
            Image(systemName: "arrow.up.right.circle.fill")
                .foregroundColor(.fitTrackSuccess)
            VStack(alignment: .leading, spacing: 2) {
                Text(pr.exerciseName)
                    .font(.fitRowTitle)
                Text("Previous: \(format(pr.previousBest1RM)) \(displayUnit)")
                    .font(.fitMeta)
                    .foregroundColor(.fitOnSurfaceVariant)
            }
            Spacer()
            VStack(alignment: .trailing, spacing: 2) {
                Text("\(format(pr.newBest1RM)) \(displayUnit)")
                    .font(.fitRowTitle)
                    .monospacedDigit()
                    .foregroundColor(.fitTrackSuccess)
                Text("+\(format(pr.delta))")
                    .font(.fitMeta)
                    .foregroundColor(.fitTrackSuccess)
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background(Color.fitTrackSuccess.opacity(0.12))
        .fitControlShape()
    }

    private func format(_ kg: Double) -> String {
        let isLbs = displayUnit == "lbs"
        let value = isLbs ? kg * 2.2046226218 : kg
        return String(format: "%.1f", value)
    }
}
