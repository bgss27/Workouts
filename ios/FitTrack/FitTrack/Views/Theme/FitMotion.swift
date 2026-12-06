import SwiftUI
import UIKit

// MARK: - Motion
//
// The whole motion vocabulary. Every animation in `Views/` uses one of these,
// and each is `nil` (instant) while the system Reduce Motion setting is on.
//
//   snappy   controls, rows, bars sliding in    spring, no bounce, ~0.25 s
//   bouncy   set tick, celebration seal         spring with visible overshoot
//   fade     tints and small state changes      ~0.15 s
//   count    numbers counting up                ~0.6 s ease-out
//   steady   a progress line following a clock  linear, one clock step

enum FitMotion {
    static var isReduced: Bool { UIAccessibility.isReduceMotionEnabled }

    static var snappy: Animation? { isReduced ? nil : .spring(response: 0.28, dampingFraction: 1) }
    static var bouncy: Animation? { isReduced ? nil : .spring(response: 0.42, dampingFraction: 0.55) }
    static var fade: Animation? { isReduced ? nil : .easeOut(duration: 0.15) }
    static var count: Animation? { isReduced ? nil : .easeOut(duration: 0.6) }

    /// For a line that tracks a timer redrawn every `step` seconds, so it
    /// glides instead of stepping. With Reduce Motion it steps.
    static func steady(_ step: TimeInterval) -> Animation? {
        isReduced ? nil : .linear(duration: step)
    }
}

extension View {
    /// Digits roll when `value` changes instead of the whole string
    /// cross-fading. `countsDown` flips the roll direction for countdowns.
    func fitRollingDigits<V: Equatable>(_ value: V, countsDown: Bool = false) -> some View {
        self
            .contentTransition(.numericText(countsDown: countsDown))
            .animation(FitMotion.snappy, value: value)
    }
}

/// A number that counts from its previous value to `value` when animated
/// (`withAnimation(FitMotion.count) { … }`).
struct CountingText: View, Animatable {
    var value: Double
    let format: (Double) -> String

    var animatableData: Double {
        get { value }
        set { value = newValue }
    }

    var body: some View {
        Text(format(value))
    }
}

// MARK: - Haptics
//
// Call sites say what happened; this decides how it feels.

enum FitHaptics {
    /// A set was ticked.
    static func setDone() {
        UIImpactFeedbackGenerator(style: .medium).impactOccurred()
    }

    /// A tick was refused because the row is not filled in.
    static func refused() {
        UINotificationFeedbackGenerator().notificationOccurred(.warning)
    }

    /// Rest finished, or the workout was saved.
    static func success() {
        UINotificationFeedbackGenerator().notificationOccurred(.success)
    }

    /// A choice changed: a chip, an RPE value, ±15 s, a chart point.
    static func selection() {
        UISelectionFeedbackGenerator().selectionChanged()
    }

    /// A small confirmation: the last seconds of rest, undo, mark finished.
    static func tick() {
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
    }
}
