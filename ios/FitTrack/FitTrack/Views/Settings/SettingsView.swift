import SwiftUI
import SwiftData
import UIKit
import UniformTypeIdentifiers

struct SettingsView: View {
    @Environment(\.modelContext) private var modelContext
    @EnvironmentObject var proManager: ProManager
    @EnvironmentObject var healthKit: HealthKitService
    @State private var shareItem: ShareItem?
    @State private var showImportPicker = false
    @State private var importPlan: WorkoutCsvImporter.Plan?
    @State private var importMessage: String?
    @State private var showGuide = false
    @State private var showUpgrade = false
    @State private var showWhatsNew = false
    @ObservedObject private var router = DeepLinkRouter.shared
    @AppStorage("profile_name") private var name = ""
    /// Age typed in before birthdate existed; shown only until a birthdate is set.
    @AppStorage("profile_age") private var legacyAge = ""
    /// Birthdate as seconds since 1970; 0 means not set.
    @AppStorage("profile_birthdate") private var birthDateTimestamp: Double = 0
    @AppStorage("profile_weight") private var weight = ""
    @AppStorage("profile_height") private var height = ""
    @AppStorage("profile_gender") private var gender = "Not specified"
    @AppStorage("profile_goal") private var fitnessGoal = "Build Muscle"
    @AppStorage("profile_experience") private var experienceLevel = "Intermediate"
    @AppStorage("profile_weightUnit") private var weightUnit = "kg"
    @AppStorage(ThemeMode.storageKey) private var themeModeRaw = ThemeMode.defaultMode.rawValue
    @AppStorage(RestTimerNotifier.defaultRestKey) private var defaultRestSeconds = 90
    @AppStorage(RestTimerNotifier.alertsEnabledKey) private var restAlertsEnabled = true
    @AppStorage(ProgressionAdvisor.prefKey) private var progressionTargets = true
    @AppStorage("keep_screen_awake") private var keepScreenAwake = true

    let genders = ["Male", "Female", "Not specified"]
    let goals = ["Build Muscle", "Lose Weight", "Gain Strength", "Improve Endurance", "General Fitness"]
    let levels = ["Beginner", "Intermediate", "Advanced"]

    private var birthDate: Binding<Date> {
        Binding(
            get: { Date(timeIntervalSince1970: birthDateTimestamp) },
            set: { birthDateTimestamp = Calendar.current.startOfDay(for: $0).timeIntervalSince1970 }
        )
    }

    /// Whole years as of today, derived from the birthdate; falls back to the legacy typed age.
    private var age: Int? {
        if birthDateTimestamp > 0 {
            let dob = Date(timeIntervalSince1970: birthDateTimestamp)
            return Calendar.current.dateComponents([.year], from: dob, to: Date()).year
        }
        return Int(legacyAge)
    }

    var body: some View {
        NavigationStack {
            Form {
                // Profile header
                Section {
                    HStack(spacing: 16) {
                        Image(systemName: "person.circle.fill")
                            .fitScaledFont(48)
                            .foregroundStyle(Color.fitPrimary)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(name.isEmpty ? "Set up your profile" : name)
                                .font(.title3.bold())
                            if let age {
                                Text("\(age) years old")
                                    .font(.fitSupporting)
                                    .foregroundColor(.fitOnSurfaceVariant)
                            }
                            Text(proManager.isPro ? "Pro Member" : "Free Plan")
                                .font(.fitSupporting)
                                .foregroundColor(proManager.isPro ? .accentColor : .fitOnSurfaceVariant)
                        }
                    }
                    .padding(.vertical, 4)
                }

                // Help
                Section("Help") {
                    Button { showGuide = true } label: {
                        Label("Feature guide", systemImage: "book.fill")
                            .foregroundStyle(Color.primary)
                    }
                    Button { showWhatsNew = true } label: {
                        Label("What's new", systemImage: "sparkles")
                            .foregroundStyle(Color.primary)
                    }
                }

                // Profile info
                Section("Profile") {
                    TextField("Name", text: $name)
                    if birthDateTimestamp > 0 {
                        DatePicker("Birthdate", selection: birthDate, in: ...Date(), displayedComponents: .date)
                        if let age {
                            LabeledContent("Age", value: "\(age) years")
                        }
                    } else {
                        Button {
                            let thirtyYearsAgo = Calendar.current.date(byAdding: .year, value: -30, to: Date()) ?? Date()
                            birthDate.wrappedValue = thirtyYearsAgo
                        } label: {
                            LabeledContent("Birthdate") {
                                Text(age.map { "Age \($0) entered · set birthdate" } ?? "Set to see your age")
                                    .foregroundStyle(Color.fitOnSurfaceVariant)
                            }
                        }
                        .tint(.primary)
                    }

                    HStack {
                        TextField("Weight", text: $weight)
                            .keyboardType(.decimalPad)
                        Text(weightUnit)
                            .foregroundColor(.fitOnSurfaceVariant)
                    }

                    HStack {
                        TextField("Height", text: $height)
                            .keyboardType(.numberPad)
                        Text("cm")
                            .foregroundColor(.fitOnSurfaceVariant)
                    }

                    Picker("Gender", selection: $gender) {
                        ForEach(genders, id: \.self) { Text($0) }
                    }

                    // Body metrics (Pro) — the weight field above is a one-off
                    // profile value; this is the dated history with trends.
                    NavigationLink { BodyMetricsView() } label: {
                        HStack(spacing: 12) {
                            Image(systemName: "scalemass.fill").foregroundStyle(Color.fitPrimary)
                            VStack(alignment: .leading, spacing: 2) {
                                Text("Body Metrics").font(.fitRowTitle)
                                Text("Weight, body fat, and measurements over time")
                                    .font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
                            }
                            Spacer()
                            if !proManager.isPro {
                                Image(systemName: "lock.fill").font(.fitSupporting).foregroundStyle(Color.fitTertiary)
                            }
                        }
                    }
                }

                // Appearance
                Section("Appearance") {
                    Picker("Theme", selection: $themeModeRaw) {
                        ForEach(ThemeMode.allCases) { Text($0.label).tag($0.rawValue) }
                    }
                    .pickerStyle(.segmented)
                    Text("Dark is the default. System follows your device setting.")
                        .font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
                }

                // Workout
                Section("Workout") {
                    Picker("Default rest", selection: $defaultRestSeconds) {
                        ForEach(RestTimerNotifier.restChoices, id: \.self) {
                            Text(RestTimerNotifier.label($0)).tag($0)
                        }
                    }
                    Toggle("Rest timer alerts", isOn: $restAlertsEnabled)
                    Text("Alerts notify you when rest ends while the phone is locked. Rest length can also be set per exercise in a routine or during a workout.")
                        .font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
                    Toggle("Keep screen awake during workouts", isOn: $keepScreenAwake)
                    Toggle("Progression targets", isOn: $progressionTargets)
                    Text("Suggests the next weight and reps for each exercise from your last sessions, with one tap to fill the sets.")
                        .font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
                }

                // Fitness preferences
                Section("Fitness Preferences") {
                    Picker("Fitness Goal", selection: $fitnessGoal) {
                        ForEach(goals, id: \.self) { Text($0) }
                    }

                    Picker("Experience Level", selection: $experienceLevel) {
                        ForEach(levels, id: \.self) { Text($0) }
                    }

                    Picker("Weight Unit", selection: $weightUnit) {
                        Text("kg").tag("kg")
                        Text("lbs").tag("lbs")
                    }
                    .pickerStyle(.segmented)
                }

                // Subscription
                Section("Subscription") {
                    NavigationLink(destination: UpgradeView()) {
                        HStack {
                            Image(systemName: "star.fill")
                                .foregroundColor(proManager.isPro ? .accentColor : .yellow)
                            VStack(alignment: .leading) {
                                Text(proManager.isPro ? "Pro Member" : "Upgrade to Pro")
                                    .font(.fitRowTitle)
                                Text(proManager.isPro ? "All features unlocked" : FeatureCatalog.proTagline)
                                    .font(.fitSupporting)
                                    .foregroundColor(.fitOnSurfaceVariant)
                            }
                        }
                    }
                }

                // Integrations
                if healthKit.isAvailable {
                    Section("Integrations") {
                        HealthKitRow(
                            isPro: proManager.isPro,
                            isAuthorized: healthKit.isAuthorized,
                            isEnabled: healthKit.isEnabled,
                            onAuthorize: { Task { await healthKit.requestAuthorization() } },
                            onToggle: { healthKit.setEnabled($0) },
                            onUpgrade: { showUpgrade = true }
                        )
                    }
                }

                // Data
                Section("Data") {
                    BackupRows()
                    HStack(spacing: 12) {
                        Image(systemName: "square.and.arrow.up")
                            .foregroundColor(.accentColor)
                        VStack(alignment: .leading) {
                            Text("Export workouts as CSV").font(.fitRowTitle)
                            Text(proManager.isPro
                                ? "Open in Numbers, Excel, or any spreadsheet app"
                                : "Pro · Open in Numbers, Excel, or any spreadsheet app")
                                .font(.fitSupporting)
                                .foregroundColor(.fitOnSurfaceVariant)
                        }
                        Spacer()
                        if proManager.isPro {
                            Button("Export") { exportCsv() }
                                .buttonStyle(CompactButtonStyle(level: .tonal, size: .small))
                        } else {
                            // A Button, not a NavigationLink: a link inside a
                            // Form row ignores its button style.
                            Button("Upgrade") { showUpgrade = true }
                                .buttonStyle(CompactButtonStyle(level: .tonal, size: .small))
                        }
                    }
                    HStack(spacing: 12) {
                        Image(systemName: "square.and.arrow.down")
                            .foregroundColor(.accentColor)
                        VStack(alignment: .leading) {
                            Text("Import workouts from CSV").font(.fitRowTitle)
                            Text("Bring your history from Strong, Hevy or a FitTrack export")
                                .font(.fitSupporting)
                                .foregroundColor(.fitOnSurfaceVariant)
                        }
                        Spacer()
                        Button("Import") { showImportPicker = true }
                            .buttonStyle(CompactButtonStyle(level: .tonal, size: .small))
                    }
                }

                // About
                Section("About") {
                    HStack {
                        Text("Version")
                        Spacer()
                        Text("1.0").foregroundColor(.fitOnSurfaceVariant)
                    }
                    HStack {
                        Text("Data Storage")
                        Spacer()
                        Text("On-device only").foregroundColor(.fitOnSurfaceVariant)
                    }
                    Text("Exercise images from free-exercise-db (github.com/yuhonas/free-exercise-db). Open source.")
                        .font(.fitMeta)
                        .foregroundColor(.fitOnSurfaceVariant)
                }
            }
            .scrollContentBackground(.hidden)
            .background(Color.fitBackground)
            .navigationTitle("Settings")
            .sheet(item: $shareItem) { item in
                ShareSheet(url: item.url)
            }
            .fileImporter(
                isPresented: $showImportPicker,
                allowedContentTypes: [.commaSeparatedText, .tabSeparatedText, .plainText]
            ) { result in
                if case .success(let url) = result { prepareImport(from: url) }
            }
            .navigationDestination(isPresented: $showGuide) { GuideView() }
            .navigationDestination(isPresented: $showUpgrade) { UpgradeView() }
            .sheet(isPresented: $showWhatsNew) {
                WhatsNewSheet { showGuide = true }
            }
            // "See all features" on the Home What's new card lands here.
            .onAppear { openGuideIfRequested() }
            .onChange(of: router.pending) { _, _ in openGuideIfRequested() }
            .sheet(item: $importPlan) { plan in
                CsvImportSheet(plan: plan) { importMessage = $0 }
            }
            .alert("Import", isPresented: Binding(get: { importMessage != nil }, set: { if !$0 { importMessage = nil } })) {
                Button("OK", role: .cancel) {}
            } message: {
                Text(importMessage ?? "")
            }
            .task { await healthKit.refresh() }
        }
    }

    private func openGuideIfRequested() {
        guard router.pending == .guide else { return }
        router.pending = nil
        showGuide = true
    }

    /// Read the picked file and show the import preview (or why it can't be read).
    private func prepareImport(from url: URL) {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        do {
            let data = try Data(contentsOf: url)
            let text = String(data: data, encoding: .utf8) ?? String(decoding: data, as: UTF8.self)
            let file = try WorkoutCsvImporter.parse(text: text)
            importPlan = WorkoutCsvImporter.plan(file, context: modelContext)
        } catch {
            importMessage = error.localizedDescription
        }
    }

    private func exportCsv() {
        let descriptor = FetchDescriptor<Workout>(
            predicate: #Predicate { $0.endTime != nil },
            sortBy: [SortDescriptor(\.startTime)]
        )
        let workouts = (try? modelContext.fetch(descriptor)) ?? []
        let csv = CsvExporter.generate(from: workouts)
        if let url = CsvExporter.writeToTempFile(csv) {
            shareItem = ShareItem(url: url)
        }
    }
}

// MARK: - Apple Health row

private struct HealthKitRow: View {
    let isPro: Bool
    let isAuthorized: Bool
    let isEnabled: Bool
    let onAuthorize: () -> Void
    let onToggle: (Bool) -> Void
    let onUpgrade: () -> Void

    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: "heart.fill")
                .foregroundColor(.red)
            VStack(alignment: .leading) {
                Text("Apple Health").font(.fitRowTitle)
                Text(subtitle).font(.fitSupporting).foregroundColor(.fitOnSurfaceVariant)
            }
            Spacer()
            cta
        }
    }

    private var subtitle: String {
        switch (isPro, isAuthorized, isEnabled) {
        case (false, _, _): return "Pro · Sync workouts to Apple Health"
        case (true, false, _): return "Grant access to write workouts"
        case (true, true, true): return "Connected — finished workouts will sync"
        case (true, true, false): return "Connected — sync is paused"
        }
    }

    @ViewBuilder
    private var cta: some View {
        if !isPro {
            Button("Upgrade", action: onUpgrade)
                .buttonStyle(CompactButtonStyle(level: .tonal, size: .small))
        } else if !isAuthorized {
            Button("Connect", action: onAuthorize)
                .buttonStyle(CompactButtonStyle(level: .tonal, size: .small))
        } else {
            Toggle("", isOn: Binding(get: { isEnabled }, set: onToggle))
                .labelsHidden()
        }
    }
}

// MARK: - CSV export helpers

private struct ShareItem: Identifiable {
    let id = UUID()
    let url: URL
}

private struct ShareSheet: UIViewControllerRepresentable {
    let url: URL

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: [url], applicationActivities: nil)
    }

    func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}
}

private enum CsvExporter {
    /// Header is shared with the Android exporter so a CSV opened on either
    /// platform has the same columns. The "Superset" column is always blank
    /// on iOS until supersets land here.
    private static let header =
        "Date,Duration (min),Exercise,Muscle Group,Superset,Set,Warmup,Weight (kg),Reps,RPE,Notes,Set Type,Duration (s),Distance (m)"

    static func generate(from workouts: [Workout]) -> String {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.dateFormat = "yyyy-MM-dd HH:mm"

        var rows: [String] = [header]
        for workout in workouts {
            guard let end = workout.endTime else { continue }
            let date = formatter.string(from: workout.startTime)
            let duration = String(Int(end.timeIntervalSince(workout.startTime) / 60))
            let notes = csvEscape(workout.notes ?? "")

            for we in workout.exercises.sorted(by: { $0.orderIndex < $1.orderIndex }) {
                guard let exercise = we.exercise else { continue }
                let exerciseName = csvEscape(exercise.name)
                let muscleGroup = exercise.muscleGroup.displayName
                let supersetCol = we.supersetGroup.map(String.init) ?? ""

                for set in we.sets.sorted(by: { $0.setNumber < $1.setNumber }) {
                    let row = [
                        date,
                        duration,
                        exerciseName,
                        muscleGroup,
                        supersetCol,
                        String(set.setNumber),
                        set.isWarmup ? "true" : "false",
                        formatWeight(set.weightKg),
                        String(set.reps),
                        set.rpe.map(String.init) ?? "",
                        notes,
                        set.setType.rawValue.uppercased(),
                        set.durationSeconds.map(String.init) ?? "",
                        set.distanceMeters.map { formatWeight($0) } ?? "",
                    ].joined(separator: ",")
                    rows.append(row)
                }
            }
        }
        return rows.joined(separator: "\n") + "\n"
    }

    static func writeToTempFile(_ csv: String) -> URL? {
        let fileName = "fittrack-workouts-\(Int(Date().timeIntervalSince1970)).csv"
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(fileName)
        do {
            try csv.write(to: url, atomically: true, encoding: .utf8)
            return url
        } catch {
            return nil
        }
    }

    private static func csvEscape(_ value: String) -> String {
        if value.isEmpty { return "" }
        let needsQuote = value.contains(",") || value.contains("\"")
            || value.contains("\n") || value.contains("\r")
        if !needsQuote { return value }
        return "\"\(value.replacingOccurrences(of: "\"", with: "\"\""))\""
    }

    private static func formatWeight(_ weight: Double) -> String {
        if weight == weight.rounded() {
            return "\(Int(weight))"
        }
        return String(format: "%.2f", weight)
            .replacingOccurrences(of: "0+$", with: "", options: .regularExpression)
            .replacingOccurrences(of: "\\.$", with: "", options: .regularExpression)
    }
}
