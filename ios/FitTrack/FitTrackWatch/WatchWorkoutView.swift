import SwiftUI
import WatchKit

struct WatchWorkoutView: View {
    @EnvironmentObject private var model: WatchModel
    /// Rest end we've already buzzed for, so the haptic fires once.
    @State private var buzzedFor: Double = 0

    private var state: WatchState { model.state }

    var body: some View {
        TimelineView(.periodic(from: .now, by: 0.5)) { timeline in
            let remaining = state.restEndsAt - timeline.date.timeIntervalSince1970
            Group {
                if !state.active {
                    idle
                } else if remaining > 0 {
                    resting(Int(remaining.rounded(.up)))
                } else {
                    logging
                }
            }
            .onChange(of: remaining <= 0) { _, over in
                // Wrist tap when the rest runs out while the app is on screen.
                if over, state.restEndsAt > 0, buzzedFor != state.restEndsAt {
                    buzzedFor = state.restEndsAt
                    WKInterfaceDevice.current().play(.notification)
                }
            }
        }
    }

    private var idle: some View {
        VStack(spacing: 8) {
            Image(systemName: "dumbbell.fill").font(.title2).foregroundStyle(.green)
            Text("FitTrack").font(.headline)
            Text("Start a workout on your phone")
                .font(.footnote)
                .multilineTextAlignment(.center)
                .foregroundStyle(.secondary)
        }
        .padding()
    }

    private var logging: some View {
        VStack(spacing: 6) {
            HStack {
                Button { model.send(.previousExercise) } label: { Image(systemName: "chevron.left") }
                    .buttonStyle(.plain)
                    .disabled(state.exerciseIndex <= 0)
                    .accessibilityLabel("Previous exercise")
                Spacer()
                Text("\(state.doneSets)/\(state.totalSets) sets")
                    .font(.caption2).foregroundStyle(.secondary)
                Spacer()
                Button { model.send(.nextExercise) } label: { Image(systemName: "chevron.right") }
                    .buttonStyle(.plain)
                    .disabled(state.exerciseIndex >= state.exerciseCount - 1)
                    .accessibilityLabel("Next exercise")
            }
            Text(state.exerciseName)
                .font(.headline)
                .lineLimit(2)
                .multilineTextAlignment(.center)
                .minimumScaleFactor(0.8)
            if state.setNumber > 0 {
                Text("Set \(state.setNumber) of \(state.setCount)")
                    .font(.caption).foregroundStyle(.secondary)
                Text(state.valuesLine)
                    .font(.title3.weight(.semibold))
                    .monospacedDigit()
                    .minimumScaleFactor(0.7)
                    .lineLimit(1)
            } else {
                Text("All sets ticked").font(.caption).foregroundStyle(.secondary)
            }
            Button {
                WKInterfaceDevice.current().play(.click)
                model.send(.completeSet)
            } label: {
                Text(state.canComplete ? "Done" : "Enter on phone")
                    .font(.headline)
                    .frame(maxWidth: .infinity)
            }
            .tint(.green)
            .disabled(!state.canComplete)
            if model.phoneUnreachable {
                Text("Phone not reachable").font(.caption2).foregroundStyle(.orange)
            }
        }
        .padding(.horizontal, 6)
    }

    private func resting(_ seconds: Int) -> some View {
        VStack(spacing: 6) {
            Text("Rest").font(.caption).foregroundStyle(.secondary)
            Text(String(format: "%d:%02d", seconds / 60, seconds % 60))
                .font(.system(size: 44, weight: .bold, design: .rounded))
                .monospacedDigit()
            Text(state.exerciseName).font(.caption2).lineLimit(1).foregroundStyle(.secondary)
            HStack {
                Button("+15") { model.send(.adjustRest(15)) }
                Button("Skip") { model.send(.skipRest) }
                    .tint(.green)
            }
            .font(.headline)
        }
        .padding(.horizontal, 6)
    }
}
