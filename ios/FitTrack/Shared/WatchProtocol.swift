import Foundation

/// What the watch shows: a mirror of the phone's active workout. The phone
/// is the source of truth; the watch never stores workouts. Field meanings
/// match Android's Wear `WatchState`.
struct WatchState: Codable, Equatable {
    /// A workout screen is open on the phone.
    var active = false
    var exerciseName = ""
    /// 1-based position of the next unticked set in the current exercise, and its row count.
    var setNumber = 0
    var setCount = 0
    /// `TrackingMode` raw value.
    var mode = "WEIGHT_REPS"
    /// As shown on the phone; "" for bodyweight.
    var weightText = ""
    var repsText = ""
    var durationText = ""
    var distanceText = ""
    var unit = "kg"
    /// The next set is valid as filled, or fillable from last session.
    var canComplete = false
    /// Epoch seconds, 0 when not resting.
    var restEndsAt: Double = 0
    /// Whole workout, non-warm-up.
    var doneSets = 0
    var totalSets = 0
    var exerciseIndex = 0
    var exerciseCount = 0

    static let stateKey = "state"

    var payload: [String: Any] {
        guard let data = try? JSONEncoder().encode(self) else { return [:] }
        return [Self.stateKey: data]
    }

    init() {}

    init?(payload: [String: Any]) {
        guard let data = payload[Self.stateKey] as? Data,
              let state = try? JSONDecoder().decode(WatchState.self, from: data) else { return nil }
        self = state
    }

    /// "80 kg × 8", "BW × 10", "1:00", "40 kg × 30 m", "5.2 km · 28:10".
    var valuesLine: String {
        let weight = weightText.isEmpty ? "BW" : "\(weightText) \(unit)"
        switch mode {
        case "DURATION": return durationText.isEmpty ? "–" : durationText
        case "WEIGHT_DURATION": return "\(weight) × \(durationText.isEmpty ? "–" : durationText)"
        case "DISTANCE_DURATION": return "\(distanceText.isEmpty ? "–" : distanceText) · \(durationText.isEmpty ? "–" : durationText)"
        case "WEIGHT_DISTANCE": return "\(weight) × \(distanceText.isEmpty ? "–" : distanceText)"
        default: return "\(weight) × \(repsText.isEmpty ? "–" : repsText)"
        }
    }
}

/// What the watch can ask the phone to do.
enum WatchCommand: Equatable {
    case completeSet
    case skipRest
    case adjustRest(Int)
    case nextExercise
    case previousExercise

    static let commandKey = "command"

    var payload: [String: Any] {
        switch self {
        case .completeSet: return [Self.commandKey: "completeSet"]
        case .skipRest: return [Self.commandKey: "skipRest"]
        case .adjustRest(let delta): return [Self.commandKey: "adjustRest", "delta": delta]
        case .nextExercise: return [Self.commandKey: "nextExercise"]
        case .previousExercise: return [Self.commandKey: "previousExercise"]
        }
    }

    init?(payload: [String: Any]) {
        switch payload[Self.commandKey] as? String {
        case "completeSet": self = .completeSet
        case "skipRest": self = .skipRest
        case "adjustRest": self = .adjustRest(payload["delta"] as? Int ?? 15)
        case "nextExercise": self = .nextExercise
        case "previousExercise": self = .previousExercise
        default: return nil
        }
    }
}
