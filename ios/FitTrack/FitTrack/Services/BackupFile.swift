import Foundation
import SQLite3
import SwiftData

/// Backup to, and restore from, one file the user keeps. iOS sibling of
/// Android's backup: the same JSON envelope, with this platform's database
/// inside. Nothing here talks to a server.
///
/// Restoring never swaps the store under a running app. A validated backup
/// is *staged* in `Application Support/PendingRestore/`; the next cold
/// launch applies it before SwiftData opens the store (`applyPendingRestore`),
/// keeping a copy of what was there so a bad restore can be rolled back.
enum BackupFile {
    static let format = "fittrack-backup"
    static let formatVersion = 1
    static let platform = "ios"
    static let fileExtension = "fittrackbackup"

    // MARK: - Envelope

    /// A user preference carried in the backup.
    enum Setting: Codable, Equatable {
        case bool(Bool), number(Double), string(String)

        init(from decoder: Decoder) throws {
            let box = try decoder.singleValueContainer()
            if let value = try? box.decode(Bool.self) { self = .bool(value) }
            else if let value = try? box.decode(Double.self) { self = .number(value) }
            else { self = .string(try box.decode(String.self)) }
        }

        func encode(to encoder: Encoder) throws {
            var box = encoder.singleValueContainer()
            switch self {
            case .bool(let value): try box.encode(value)
            case .number(let value): try box.encode(value)
            case .string(let value): try box.encode(value)
            }
        }
    }

    struct Counts: Codable, Equatable {
        var workouts = 0
        var routines = 0
        var customExercises = 0
        var bodyMetrics = 0
    }

    /// Everything in the file except the database, so a wrong file can be
    /// described without decoding megabytes of base64 into memory twice.
    struct Header: Codable, Equatable {
        var format: String
        var formatVersion: Int
        var platform: String
        var appVersion: String?
        var schemaVersion: Int
        var createdAt: Date
        var counts: Counts
    }

    private struct Envelope: Codable {
        var format: String
        var formatVersion: Int
        var platform: String
        var appVersion: String?
        var schemaVersion: Int
        var createdAt: Date
        var counts: Counts
        var settings: [String: Setting]
        var database: Data
    }

    enum Failure: LocalizedError, Equatable {
        case notABackup
        case otherPlatform(String)
        case newerFormat
        case newerSchema
        case damaged
        case cannotRead
        case cannotWrite

        var errorDescription: String? {
            switch self {
            case .notABackup:
                return "This is not a FitTrack backup file."
            case .otherPlatform(let name):
                return "This backup was made on \(name) and can only be restored there. To move workouts between phones, use CSV export and import."
            case .newerFormat, .newerSchema:
                return "This backup was made by a newer version of FitTrack. Update the app, then restore it."
            case .damaged:
                return "This backup file is damaged and cannot be restored."
            case .cannotRead:
                return "The file could not be read."
            case .cannotWrite:
                return "The backup could not be saved. Check that the phone has free space."
            }
        }
    }

    /// User preferences that travel with a backup. Deliberately not here:
    /// Pro status, the Apple Health switch, schema stamps, one-time
    /// migration flags and the in-progress workout draft.
    static let settingKeys = [
        "profile_name", "profile_age", "profile_birthdate", "profile_weight", "profile_height",
        "profile_gender", "profile_goal", "profile_experience", "profile_weightUnit",
        "theme_mode", "rest_default_seconds", "rest_alerts_enabled",
        "progression_targets_enabled", "keep_screen_awake", "homeEquipment",
    ]

    private static var coder: (JSONEncoder, JSONDecoder) {
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .iso8601
        encoder.outputFormatting = [.sortedKeys]
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .iso8601
        return (encoder, decoder)
    }

    // MARK: - Back up

    /// Writes a backup of the whole store to a temporary file and returns it,
    /// ready for the share sheet.
    static func makeBackup(context: ModelContext, storeURL: URL, schemaVersion: Int, now: Date = Date()) throws -> URL {
        try? context.save()
        let fm = FileManager.default
        let copy = fm.temporaryDirectory.appendingPathComponent("backup-\(UUID().uuidString).sqlite")
        defer {
            for suffix in ["", "-wal", "-shm"] {
                try? fm.removeItem(at: URL(fileURLWithPath: copy.path + suffix))
            }
        }
        guard copyDatabase(from: storeURL, to: copy), let database = try? Data(contentsOf: copy) else {
            throw Failure.cannotWrite
        }

        let info = Bundle.main.infoDictionary
        let version = [info?["CFBundleShortVersionString"] as? String,
                       (info?["CFBundleVersion"] as? String).map { "(\($0))" }]
            .compactMap { $0 }.joined(separator: " ")
        let envelope = Envelope(
            format: format,
            formatVersion: formatVersion,
            platform: platform,
            appVersion: version.isEmpty ? nil : version,
            schemaVersion: schemaVersion,
            createdAt: now,
            counts: counts(in: context),
            settings: currentSettings(),
            database: database
        )
        let day = now.formatted(.iso8601.year().month().day())
        let url = fm.temporaryDirectory.appendingPathComponent("FitTrack-backup-\(day).\(fileExtension)")
        do {
            try coder.0.encode(envelope).write(to: url, options: .atomic)
        } catch {
            throw Failure.cannotWrite
        }
        return url
    }

    static func counts(in context: ModelContext) -> Counts {
        Counts(
            workouts: (try? context.fetchCount(FetchDescriptor<Workout>(predicate: #Predicate { $0.endTime != nil }))) ?? 0,
            routines: (try? context.fetchCount(FetchDescriptor<Routine>())) ?? 0,
            customExercises: (try? context.fetchCount(FetchDescriptor<Exercise>(predicate: #Predicate { $0.isCustom }))) ?? 0,
            bodyMetrics: (try? context.fetchCount(FetchDescriptor<BodyMetric>())) ?? 0
        )
    }

    private static func currentSettings(_ defaults: UserDefaults = .standard) -> [String: Setting] {
        var out: [String: Setting] = [:]
        for key in settingKeys {
            switch defaults.object(forKey: key) {
            case let value as String: out[key] = .string(value)
            // Booleans come back as NSNumber too; keep them booleans.
            case let value as NSNumber where CFGetTypeID(value) == CFBooleanGetTypeID(): out[key] = .bool(value.boolValue)
            case let value as NSNumber: out[key] = .number(value.doubleValue)
            default: break
            }
        }
        return out
    }

    // MARK: - Read and validate

    /// A backup that passed every check and is waiting for the user's yes.
    struct Prepared: Identifiable {
        let id = UUID()
        let header: Header
        fileprivate let settings: [String: Setting]
        /// The decoded database, in the staging folder.
        fileprivate let database: URL
    }

    /// Checks the header alone. Split out so the rules can be unit-tested.
    static func check(_ header: Header, appSchemaVersion: Int) throws {
        guard header.format == format else { throw Failure.notABackup }
        guard header.platform == platform else {
            throw Failure.otherPlatform(header.platform == "android" ? "an Android phone" : "another kind of device")
        }
        guard header.formatVersion <= formatVersion else { throw Failure.newerFormat }
        guard header.schemaVersion <= appSchemaVersion else { throw Failure.newerSchema }
        guard header.formatVersion >= 1, header.schemaVersion >= 1 else { throw Failure.damaged }
    }

    /// Reads `data` as a backup and validates it without changing anything
    /// the app uses.
    static func prepare(data: Data, appSchemaVersion: Int) throws -> Prepared {
        let decoder = coder.1
        guard let header = try? decoder.decode(Header.self, from: data) else {
            // JSON that is ours but broken, versus something else entirely.
            if let any = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
               any["format"] as? String == format {
                throw Failure.damaged
            }
            throw Failure.notABackup
        }
        try check(header, appSchemaVersion: appSchemaVersion)
        guard let envelope = try? decoder.decode(Envelope.self, from: data) else { throw Failure.damaged }

        let fm = FileManager.default
        try? fm.createDirectory(at: pendingDirectory, withIntermediateDirectories: true)
        let candidate = pendingDirectory.appendingPathComponent("candidate.sqlite")
        try? fm.removeItem(at: candidate)
        guard envelope.database.starts(with: Array("SQLite format 3".utf8)),
              (try? envelope.database.write(to: candidate, options: .atomic)) != nil else {
            throw Failure.damaged
        }
        guard isUsableStore(candidate) else {
            try? fm.removeItem(at: candidate)
            throw Failure.damaged
        }
        return Prepared(header: header, settings: envelope.settings, database: candidate)
    }

    /// The user said no: drop the decoded copy.
    static func discard(_ prepared: Prepared) {
        try? FileManager.default.removeItem(at: prepared.database)
    }

    // MARK: - Stage

    private static var support: URL {
        FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
    }

    private static var pendingDirectory: URL {
        support.appendingPathComponent("PendingRestore", isDirectory: true)
    }

    private static var stagedStore: URL { pendingDirectory.appendingPathComponent("store.sqlite") }
    private static var stagedInfo: URL { pendingDirectory.appendingPathComponent("restore.json") }

    private struct StagedInfo: Codable {
        var settings: [String: Setting]
        var workouts: Int
    }

    /// True when a restore is waiting for the next launch.
    static var hasPendingRestore: Bool {
        FileManager.default.fileExists(atPath: stagedStore.path)
    }

    /// Queues `prepared` to replace the store at the next launch.
    static func stage(_ prepared: Prepared) throws {
        let fm = FileManager.default
        do {
            try coder.0.encode(StagedInfo(settings: prepared.settings, workouts: prepared.header.counts.workouts))
                .write(to: stagedInfo, options: .atomic)
            try? fm.removeItem(at: stagedStore)
            try fm.moveItem(at: prepared.database, to: stagedStore)
        } catch {
            try? fm.removeItem(at: pendingDirectory)
            throw Failure.cannotWrite
        }
    }

    // MARK: - Apply at launch

    private static let resultKey = "fittrack_restore_result"
    private static let rollbackKey = "fittrack_restore_rollback_tag"

    /// Outcome of a restore, reported once on the first screen.
    enum Outcome: Equatable {
        case restored(workouts: Int)
        case failed
    }

    /// Call before SwiftData opens the store. If a restore is staged, the
    /// current store is copied to the backups folder and the staged one takes
    /// its place. Returns true when the store was swapped, so the caller can
    /// roll back if it then fails to open.
    @discardableResult
    static func applyPendingRestore(storeURL: URL, defaults: UserDefaults = .standard) -> Bool {
        let fm = FileManager.default
        guard hasPendingRestore else {
            // A cancelled or half-written staging attempt.
            try? fm.removeItem(at: pendingDirectory)
            return false
        }
        defer { try? fm.removeItem(at: pendingDirectory) }
        let info = (try? Data(contentsOf: stagedInfo)).flatMap { try? coder.1.decode(StagedInfo.self, from: $0) }

        let hadStore = fm.fileExists(atPath: storeURL.path)
        let tag = hadStore ? StoreBackup.snapshot(storeURL: storeURL) : nil
        if hadStore && tag == nil {
            // No safety copy, no restore.
            defaults.set("failed", forKey: resultKey)
            return false
        }

        removeStore(at: storeURL)
        do {
            try fm.createDirectory(at: storeURL.deletingLastPathComponent(), withIntermediateDirectories: true)
            try fm.moveItem(at: stagedStore, to: storeURL)
        } catch {
            if let tag { StoreBackup.restoreSnapshot(tag: tag, to: storeURL) }
            defaults.set("failed", forKey: resultKey)
            return false
        }

        // Skipped altogether if the settings could not be read.
        if let settings = info?.settings {
            settingsBeforeRestore = currentSettings(defaults)
            apply(settings, to: defaults)
        }
        // The draft points at rows of the store that was just replaced.
        WorkoutDraftStore.clear()
        defaults.set("ok:\(info?.workouts ?? 0)", forKey: resultKey)
        defaults.set(tag, forKey: rollbackKey)
        return true
    }

    /// The settings as they were before this launch's restore, for a rollback.
    private static var settingsBeforeRestore: [String: Setting]?

    /// Every whitelisted setting ends up exactly as in `settings`: set when it
    /// is there, back to its default when it is not.
    private static func apply(_ settings: [String: Setting], to defaults: UserDefaults) {
        for key in settingKeys {
            switch settings[key] {
            case .bool(let flag): defaults.set(flag, forKey: key)
            case .number(let number): defaults.set(number, forKey: key)
            case .string(let text): defaults.set(text, forKey: key)
            case nil: defaults.removeObject(forKey: key)
            }
        }
    }

    /// The restored store would not open: put the previous one back.
    static func rollBack(storeURL: URL, defaults: UserDefaults = .standard) {
        removeStore(at: storeURL)
        if let tag = defaults.string(forKey: rollbackKey) {
            StoreBackup.restoreSnapshot(tag: tag, to: storeURL)
        }
        // "Your data was left as it was" covers the settings too.
        if let previous = settingsBeforeRestore { apply(previous, to: defaults) }
        settingsBeforeRestore = nil
        defaults.set("failed", forKey: resultKey)
        defaults.removeObject(forKey: rollbackKey)
    }

    /// The result of the restore applied at this launch, once.
    static func takeOutcome(defaults: UserDefaults = .standard) -> Outcome? {
        guard let raw = defaults.string(forKey: resultKey) else { return nil }
        defaults.removeObject(forKey: resultKey)
        defaults.removeObject(forKey: rollbackKey)
        if raw.hasPrefix("ok:") { return .restored(workouts: Int(raw.dropFirst(3)) ?? 0) }
        return .failed
    }

    /// Photos are not part of a backup, so a restore can bring back rows
    /// whose image is not on this phone. Remove those rows.
    static func removePhotosWithoutFiles(context: ModelContext) {
        guard let photos = try? context.fetch(FetchDescriptor<ProgressPhoto>()) else { return }
        let fm = FileManager.default
        for photo in photos where !fm.fileExists(atPath: ProgressPhotoStore.url(for: photo.fileName).path) {
            context.delete(photo)
        }
        try? context.save()
    }

    private static func removeStore(at storeURL: URL) {
        for suffix in ["", "-wal", "-shm"] {
            try? FileManager.default.removeItem(at: URL(fileURLWithPath: storeURL.path + suffix))
        }
    }

    // MARK: - SQLite

    /// One consistent, self-contained copy of a live database (the
    /// write-ahead log folded in), using SQLite's online backup.
    private static func copyDatabase(from source: URL, to destination: URL) -> Bool {
        var src: OpaquePointer?
        var dst: OpaquePointer?
        defer {
            sqlite3_close(src)
            sqlite3_close(dst)
        }
        guard sqlite3_open_v2(source.path, &src, SQLITE_OPEN_READONLY, nil) == SQLITE_OK,
              sqlite3_open_v2(destination.path, &dst, SQLITE_OPEN_READWRITE | SQLITE_OPEN_CREATE, nil) == SQLITE_OK,
              let backup = sqlite3_backup_init(dst, "main", src, "main") else { return false }
        let step = sqlite3_backup_step(backup, -1)
        let finish = sqlite3_backup_finish(backup)
        guard step == SQLITE_DONE, finish == SQLITE_OK else { return false }
        // Leave a plain single file: no -wal beside the copy.
        sqlite3_exec(dst, "PRAGMA journal_mode=DELETE", nil, nil, nil)
        return true
    }

    /// A SwiftData store of this app: the core tables are there and SQLite
    /// finds the file sound.
    private static func isUsableStore(_ url: URL) -> Bool {
        var db: OpaquePointer?
        defer { sqlite3_close(db) }
        guard sqlite3_open_v2(url.path, &db, SQLITE_OPEN_READONLY, nil) == SQLITE_OK else { return false }
        let tables = Set(column(db, "SELECT name FROM sqlite_master WHERE type='table'"))
        guard tables.isSuperset(of: ["ZWORKOUT", "ZEXERCISE", "ZROUTINE", "Z_METADATA"]) else { return false }
        return column(db, "PRAGMA quick_check") == ["ok"]
    }

    private static func column(_ db: OpaquePointer?, _ sql: String) -> [String] {
        var statement: OpaquePointer?
        defer { sqlite3_finalize(statement) }
        guard sqlite3_prepare_v2(db, sql, -1, &statement, nil) == SQLITE_OK else { return [] }
        var out: [String] = []
        while sqlite3_step(statement) == SQLITE_ROW {
            if let text = sqlite3_column_text(statement, 0) { out.append(String(cString: text)) }
        }
        return out
    }
}
