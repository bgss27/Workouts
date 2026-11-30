import Foundation

/// Short, glanceable how-to points for an exercise ("Bar on upper back",
/// "Sit back to parallel", …). Loaded once from the bundled
/// `exercise_cues.json`, which is keyed by free-exercise-db id, dataset name
/// and the app's own names for hand-written exercises. Mirrors Android's
/// `ExerciseCues`.
enum ExerciseCues {
    private static let cache: [String: [String]] = {
        guard let url = Bundle.main.url(forResource: "exercise_cues", withExtension: "json"),
              let data = try? Data(contentsOf: url),
              let map = try? JSONDecoder().decode([String: [String]].self, from: data)
        else { return [:] }
        return map
    }()

    /// Cue points for `exerciseName`. Falls back to the first sentences of the
    /// long instructions when the exercise has no cues (e.g. a custom one).
    static func points(for exerciseName: String) -> [String] {
        if let id = OpenExerciseDb.datasetId(for: exerciseName), let points = cache[id] { return points }
        if let points = cache[exerciseName] { return points }
        if let points = cache[exerciseName.replacingOccurrences(of: " ", with: "_")] { return points }
        guard let text = ExerciseDescriptions.text(for: exerciseName) else { return [] }
        return sentences(in: text, limit: 5)
    }

    private static func sentences(in text: String, limit: Int) -> [String] {
        var out: [String] = []
        text.enumerateSubstrings(in: text.startIndex..., options: .bySentences) { sentence, _, _, stop in
            guard var s = sentence?.trimmingCharacters(in: .whitespacesAndNewlines), !s.isEmpty else { return }
            if s.hasSuffix(".") { s.removeLast() }
            out.append(s)
            if out.count == limit { stop = true }
        }
        return out
    }
}
