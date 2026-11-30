import Foundation
import SwiftData

/// Imports workout history from CSV: Strong and Hevy exports, FitTrack's own
/// export, and anything with similar columns. Header-driven, so column order
/// and extra columns don't matter. UI-free: `parse` → `plan` → `commit`.
/// Mirrors Android's `WorkoutCsvImporter`.
enum WorkoutCsvImporter {

    // MARK: - Parsed model

    struct ParsedSet {
        var type: SetType
        /// As written in the file; unit resolved at commit time.
        var weight: Double
        /// true = kg, false = lbs, nil = the file doesn't say.
        var weightIsKg: Bool?
        var reps: Int
        var seconds: Int?
        /// Already metres when `distanceNeedsUnit` is false; otherwise the
        /// file's own unit (km for kg users, miles for lbs users).
        var distance: Double?
        var distanceNeedsUnit: Bool
        var rpe: Int?
    }

    struct ParsedExercise {
        var name: String
        var supersetGroup: Int?
        var sets: [ParsedSet]
    }

    struct ParsedWorkout {
        var start: Date
        var end: Date
        var name: String?
        var notes: String?
        var exercises: [ParsedExercise]

        var setCount: Int { exercises.reduce(0) { $0 + $1.sets.count } }
    }

    struct ParsedFile {
        /// "Strong", "Hevy", "FitTrack" or "CSV".
        var source: String
        var workouts: [ParsedWorkout]
        /// Some weights have no unit in the file; the user must pick kg or lbs.
        var weightUnitAmbiguous: Bool
    }

    enum ImportError: LocalizedError {
        case notAWorkoutFile
        case empty

        var errorDescription: String? {
            switch self {
            case .notAWorkoutFile: return "This file doesn't look like a workout export."
            case .empty: return "No workouts with sets were found in this file."
            }
        }
    }

    /// What an import would do, for the preview sheet.
    struct Plan: Identifiable {
        let id = UUID()
        let file: ParsedFile
        /// Workouts not already in history.
        let toImport: [ParsedWorkout]
        let duplicates: Int
        /// File exercise name → catalog exercise.
        let matched: [String: Exercise]
        /// File exercise names that will become custom exercises.
        let newNames: [String]

        var setCount: Int { toImport.reduce(0) { $0 + $1.setCount } }
        var dateRange: ClosedRange<Date>? {
            guard let lo = toImport.map(\.start).min(), let hi = toImport.map(\.start).max() else { return nil }
            return lo...hi
        }
    }

    // MARK: - Parse

    static func parse(text raw: String) throws -> ParsedFile {
        var text = raw
        if text.hasPrefix("\u{FEFF}") { text.removeFirst() }
        let firstLine = text.split(whereSeparator: \.isNewline).first.map(String.init) ?? ""
        let delimiter = detectDelimiter(firstLine)
        let rows = parseRows(text, delimiter: delimiter)
        guard let headerRow = rows.first else { throw ImportError.notAWorkoutFile }

        let headers = headerRow.map { $0.trimmingCharacters(in: .whitespaces).lowercased() }
        func col(_ names: String...) -> Int? {
            for n in names { if let i = headers.firstIndex(of: n) { return i } }
            return nil
        }

        let isFitTrack = headers.contains("muscle group") && (headers.contains("set type") || headers.contains("warmup"))
        let source: String
        if headers.contains("exercise_title") { source = "Hevy" }
        else if headers.contains("workout name") && headers.contains("set order") { source = "Strong" }
        else if isFitTrack { source = "FitTrack" }
        else { source = "CSV" }

        guard let cStart = col("date", "start_time", "start time"),
              let cExercise = col("exercise name", "exercise_title", "exercise") else {
            throw ImportError.notAWorkoutFile
        }
        let cEnd = col("end_time", "end time")
        let cDurationMin = col("duration (min)")
        let cDuration = col("duration", "workout duration")
        let cName = col("workout name", "title")
        let cWorkoutNotes = isFitTrack ? col("notes") : col("workout notes", "description")
        let cSetOrder = col("set order", "set_index", "set")
        let cSetType = col("set_type", "set type")
        let cWarmup = col("warmup")
        let cReps = col("reps")
        let cRpe = col("rpe")
        let cSeconds = col("seconds", "duration_seconds", "duration (s)")
        let cSuperset = col("superset", "superset_id")
        let cWeightUnit = col("weight unit")
        let cDistanceUnit = col("distance unit")

        // Weight column and what its header says about the unit.
        var cWeight: Int?
        var headerWeightIsKg: Bool?
        if let i = col("weight_kg", "weight (kg)") { cWeight = i; headerWeightIsKg = true }
        else if let i = col("weight_lbs", "weight (lbs)", "weight_lb", "weight (lb)") { cWeight = i; headerWeightIsKg = false }
        else if let i = col("weight") { cWeight = i }

        // Distance column and its multiplier to metres (nil = unit unknown).
        var cDistance: Int?
        var headerDistanceFactor: Double?
        if let i = col("distance_km", "distance (km)") { cDistance = i; headerDistanceFactor = 1000 }
        else if let i = col("distance_miles", "distance (mi)", "distance (miles)") { cDistance = i; headerDistanceFactor = 1609.344 }
        else if let i = col("distance (m)", "distance_m", "distance_meters") { cDistance = i; headerDistanceFactor = 1 }
        else if let i = col("distance") { cDistance = i }

        func field(_ row: [String], _ index: Int?) -> String {
            guard let index, index < row.count else { return "" }
            return row[index].trimmingCharacters(in: .whitespaces)
        }

        var order: [String] = []
        var byKey: [String: ParsedWorkout] = [:]
        var ambiguous = false

        for row in rows.dropFirst() where row.contains(where: { !$0.isEmpty }) {
            guard let start = parseDate(field(row, cStart)) else { continue }
            let exerciseName = field(row, cExercise)
            guard !exerciseName.isEmpty else { continue }

            let reps = Int(Double(field(row, cReps)) ?? 0)
            let secondsValue = Int(Double(field(row, cSeconds)) ?? 0)
            let distanceValue = number(field(row, cDistance)) ?? 0
            guard reps > 0 || secondsValue > 0 || distanceValue > 0 else { continue }

            // Weight + unit.
            let weight = max(0, number(field(row, cWeight)) ?? 0)
            var weightIsKg = headerWeightIsKg
            if weightIsKg == nil {
                switch field(row, cWeightUnit).lowercased() {
                case "kg", "kgs": weightIsKg = true
                case "lb", "lbs": weightIsKg = false
                default: break
                }
            }
            if weightIsKg == nil && weight > 0 { ambiguous = true }

            // Distance + unit.
            var distance: Double? = nil
            var distanceNeedsUnit = false
            if distanceValue > 0 {
                var factor = headerDistanceFactor
                if factor == nil {
                    switch field(row, cDistanceUnit).lowercased() {
                    case "km": factor = 1000
                    case "mi", "mile", "miles": factor = 1609.344
                    case "m": factor = 1
                    case "yd", "yds": factor = 0.9144
                    default: break
                    }
                }
                if let factor {
                    distance = distanceValue * factor
                } else {
                    // Bare "Distance" (Strong): km for metric users, miles otherwise.
                    distance = distanceValue
                    distanceNeedsUnit = true
                    ambiguous = true
                }
            }

            // Set type.
            var type = SetType.working
            let typeText = field(row, cSetType).lowercased()
            let orderText = field(row, cSetOrder).lowercased()
            switch typeText.isEmpty ? orderText : typeText {
            case "warmup", "warm-up", "warm up", "w": type = .warmup
            case "dropset", "drop", "drop set", "d": type = .dropset
            case "failure", "f": type = .failure
            default: break
            }
            if ["true", "1", "yes"].contains(field(row, cWarmup).lowercased()) { type = .warmup }

            var rpe: Int? = nil
            if let r = number(field(row, cRpe)) {
                let rounded = Int(r.rounded())
                if (6...10).contains(rounded) { rpe = rounded }
            }

            let set = ParsedSet(
                type: type, weight: weight, weightIsKg: weightIsKg, reps: max(0, reps),
                seconds: secondsValue > 0 ? secondsValue : nil,
                distance: distance, distanceNeedsUnit: distanceNeedsUnit, rpe: rpe
            )

            let name = field(row, cName)
            let key = "\(Int(start.timeIntervalSince1970))|\(name)"
            if byKey[key] == nil {
                var end: Date? = parseDate(field(row, cEnd))
                if end == nil {
                    if let minutes = number(field(row, cDurationMin)) {
                        end = start.addingTimeInterval(minutes * 60)
                    } else if let seconds = parseDuration(field(row, cDuration)) {
                        end = start.addingTimeInterval(TimeInterval(seconds))
                    }
                }
                let notes = field(row, cWorkoutNotes)
                byKey[key] = ParsedWorkout(
                    start: start,
                    end: (end.map { $0 > start ? $0 : nil } ?? nil) ?? start.addingTimeInterval(3600),
                    name: name.isEmpty ? nil : name,
                    notes: notes.isEmpty ? nil : notes,
                    exercises: []
                )
                order.append(key)
            }
            var workout = byKey[key]!
            if let i = workout.exercises.firstIndex(where: { $0.name == exerciseName }) {
                workout.exercises[i].sets.append(set)
            } else {
                workout.exercises.append(ParsedExercise(
                    name: exerciseName, supersetGroup: Int(field(row, cSuperset)), sets: [set]
                ))
            }
            byKey[key] = workout
        }

        let workouts = order.compactMap { byKey[$0] }.filter { $0.setCount > 0 }.sorted { $0.start < $1.start }
        guard !workouts.isEmpty else { throw ImportError.empty }
        return ParsedFile(source: source, workouts: workouts, weightUnitAmbiguous: ambiguous)
    }

    // MARK: - Plan

    static func plan(_ file: ParsedFile, context: ModelContext) -> Plan {
        // Duplicates: an existing workout starting in the same minute.
        let existing = (try? context.fetch(FetchDescriptor<Workout>())) ?? []
        let taken = Set(existing.map { Int($0.startTime.timeIntervalSince1970 / 60) })
        let toImport = file.workouts.filter { !taken.contains(Int($0.start.timeIntervalSince1970 / 60)) }

        let catalog = (try? context.fetch(FetchDescriptor<Exercise>())) ?? []
        var byLower: [String: Exercise] = [:]
        var byNormalized: [String: Exercise] = [:]
        // Built-in rows win over custom ones with the same name.
        for ex in catalog.sorted(by: { !$0.isCustom && $1.isCustom }) {
            if byLower[ex.name.lowercased()] == nil { byLower[ex.name.lowercased()] = ex }
            if byNormalized[normalize(ex.name)] == nil { byNormalized[normalize(ex.name)] = ex }
        }
        func find(_ name: String) -> Exercise? {
            byLower[name.lowercased()] ?? byNormalized[normalize(name)]
        }

        var matched: [String: Exercise] = [:]
        var newNames: [String] = []
        for name in Set(toImport.flatMap { $0.exercises.map(\.name) }).sorted() {
            if let ex = find(name) {
                matched[name] = ex
            } else if let parts = splitEquipment(name),
                      let ex = find("\(parts.equipment) \(parts.base)") ?? find(parts.base) {
                matched[name] = ex
            } else {
                newNames.append(name)
            }
        }
        return Plan(file: file, toImport: toImport, duplicates: file.workouts.count - toImport.count,
                    matched: matched, newNames: newNames)
    }

    // MARK: - Commit

    /// Writes the plan. `assumeKg` resolves weights (and bare distances) whose
    /// unit the file doesn't state. Returns the number of workouts written.
    @discardableResult
    static func commit(_ plan: Plan, assumeKg: Bool, context: ModelContext) throws -> Int {
        var created: [String: Exercise] = [:]
        for name in plan.newNames {
            let rows = plan.toImport.flatMap { $0.exercises }.filter { $0.name == name }.flatMap(\.sets)
            let exercise = Exercise(
                name: name, muscleGroup: .fullBody, isCustom: true,
                equipment: equipment(fromName: name) ?? .barbell
            )
            exercise.trackingMode = inferMode(rows)
            context.insert(exercise)
            created[name] = exercise
        }

        for parsed in plan.toImport {
            var notes = parsed.notes
            if let name = parsed.name {
                notes = notes.map { "\(name) — \($0)" } ?? name
            }
            let workout = Workout(startTime: parsed.start, endTime: parsed.end, notes: notes)
            context.insert(workout)
            for (index, pe) in parsed.exercises.enumerated() {
                guard let exercise = plan.matched[pe.name] ?? created[pe.name] else { continue }
                let we = WorkoutExercise(exercise: exercise, orderIndex: index, supersetGroup: pe.supersetGroup)
                we.workout = workout
                workout.exercises.append(we)
                var number = 0
                for s in pe.sets {
                    if s.type != .warmup { number += 1 }
                    let isKg = s.weightIsKg ?? assumeKg
                    var meters = s.distance
                    if s.distanceNeedsUnit, let d = s.distance {
                        meters = d * (assumeKg ? 1000 : 1609.344)
                    }
                    let ws = WorkoutSet(
                        setNumber: s.type == .warmup ? 0 : number,
                        reps: s.reps,
                        weightKg: isKg ? s.weight : s.weight * 0.45359237,
                        setType: s.type,
                        rpe: s.type == .warmup ? nil : s.rpe,
                        durationSeconds: s.seconds,
                        distanceMeters: meters
                    )
                    ws.workoutExercise = we
                    we.sets.append(ws)
                }
            }
        }
        do {
            try context.save()
        } catch {
            context.rollback()
            throw error
        }
        return plan.toImport.count
    }

    // MARK: - Helpers

    static func normalize(_ name: String) -> String {
        String(name.lowercased().filter { $0.isLetter || $0.isNumber })
    }

    /// "Bench Press (Barbell)" → ("Bench Press", "Barbell").
    static func splitEquipment(_ name: String) -> (base: String, equipment: String)? {
        guard name.hasSuffix(")"), let open = name.lastIndex(of: "(") else { return nil }
        let base = name[..<open].trimmingCharacters(in: .whitespaces)
        let equipment = name[name.index(after: open)..<name.index(before: name.endIndex)].trimmingCharacters(in: .whitespaces)
        guard !base.isEmpty, !equipment.isEmpty else { return nil }
        return (base, equipment)
    }

    static func equipment(fromName name: String) -> Equipment? {
        guard let hint = splitEquipment(name)?.equipment.lowercased() else { return nil }
        if hint.contains("barbell") { return .barbell }
        if hint.contains("dumbbell") || hint.contains("kettlebell") { return .dumbbell }
        if hint.contains("machine") || hint.contains("cable") || hint.contains("smith") { return .machine }
        if hint.contains("band") { return .band }
        if hint.contains("bodyweight") || hint.contains("weighted") || hint.contains("assisted") { return .bodyweight }
        return nil
    }

    static func inferMode(_ sets: [ParsedSet]) -> TrackingMode {
        if sets.contains(where: { $0.reps > 0 }) { return .weightReps }
        if sets.contains(where: { ($0.distance ?? 0) > 0 }) {
            return sets.contains(where: { ($0.seconds ?? 0) > 0 }) ? .distanceDuration : .weightDistance
        }
        return sets.contains(where: { $0.weight > 0 }) ? .weightDuration : .duration
    }

    /// Accepts "12.5" and "12,5".
    static func number(_ text: String) -> Double? {
        guard !text.isEmpty else { return nil }
        return Double(text) ?? Double(text.replacingOccurrences(of: ",", with: "."))
    }

    private static let dateFormats = [
        "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "d MMM yyyy, HH:mm", "d MMM yyyy HH:mm",
        "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ssZ", "yyyy-MM-dd",
    ]

    static func parseDate(_ text: String) -> Date? {
        guard !text.isEmpty else { return nil }
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = .current
        for format in dateFormats {
            formatter.dateFormat = format
            if let date = formatter.date(from: text) { return date }
        }
        return ISO8601DateFormatter().date(from: text)
    }

    /// "1h 5m", "45m", "30s", "1h" or a bare number of seconds.
    static func parseDuration(_ text: String) -> Int? {
        let t = text.lowercased().trimmingCharacters(in: .whitespaces)
        guard !t.isEmpty else { return nil }
        if let plain = Double(t) { return plain > 0 ? Int(plain) : nil }
        var total = 0
        var digits = ""
        var matched = false
        for ch in t {
            if ch.isNumber {
                digits.append(ch)
            } else if let value = Int(digits) {
                switch ch {
                case "h": total += value * 3600; matched = true
                case "m": total += value * 60; matched = true
                case "s": total += value; matched = true
                default: break
                }
                if "hms".contains(ch) { digits = "" }
            }
        }
        return matched && total > 0 ? total : nil
    }

    static func detectDelimiter(_ headerLine: String) -> Character {
        var counts: [Character: Int] = [",": 0, ";": 0, "\t": 0]
        var inQuotes = false
        for ch in headerLine {
            if ch == "\"" { inQuotes.toggle() }
            else if !inQuotes, counts[ch] != nil { counts[ch]! += 1 }
        }
        return counts.max { a, b in a.value < b.value }.map { $0.value > 0 ? $0.key : "," } ?? ","
    }

    /// RFC-4180 style rows: quoted fields, doubled quotes, newlines in quotes.
    static func parseRows(_ text: String, delimiter: Character) -> [[String]] {
        var rows: [[String]] = []
        var row: [String] = []
        var field = ""
        var inQuotes = false
        var iterator = text.makeIterator()
        var pending: Character? = nil
        while let ch = pending ?? iterator.next() {
            pending = nil
            if inQuotes {
                if ch == "\"" {
                    if let next = iterator.next() {
                        if next == "\"" { field.append("\"") } else { inQuotes = false; pending = next }
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(ch)
                }
            } else if ch == "\"" {
                inQuotes = true
            } else if ch == delimiter {
                row.append(field); field = ""
            } else if ch == "\n" || ch == "\r" || ch == "\r\n" {
                row.append(field); field = ""
                if row.count > 1 || !(row.first ?? "").isEmpty { rows.append(row) }
                row = []
            } else {
                field.append(ch)
            }
        }
        row.append(field)
        if row.count > 1 || !(row.first ?? "").isEmpty { rows.append(row) }
        return rows
    }
}
