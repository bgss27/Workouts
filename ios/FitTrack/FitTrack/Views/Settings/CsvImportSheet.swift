import SwiftUI
import SwiftData

/// Preview of a CSV import: what was found, what will be created or skipped,
/// and the kg / lbs choice when the file doesn't say. Mirrors Android's
/// import preview sheet.
struct CsvImportSheet: View {
    let plan: WorkoutCsvImporter.Plan
    let onDone: (String) -> Void

    @Environment(\.modelContext) private var modelContext
    @Environment(\.dismiss) private var dismiss
    @AppStorage("profile_weightUnit") private var appUnit = "kg"
    @State private var fileUnit = "kg"
    @State private var error: String?

    private var rangeText: String {
        guard let range = plan.dateRange else { return "" }
        let f = Date.FormatStyle(date: .abbreviated, time: .omitted)
        let lo = range.lowerBound.formatted(f), hi = range.upperBound.formatted(f)
        return lo == hi ? lo : "\(lo) – \(hi)"
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    LabeledContent("Source", value: plan.file.source)
                    LabeledContent("Workouts", value: "\(plan.toImport.count)")
                    LabeledContent("Sets", value: "\(plan.setCount)")
                    if !rangeText.isEmpty { LabeledContent("Dates", value: rangeText) }
                }
                Section("Exercises") {
                    LabeledContent("Matched to the library", value: "\(plan.matched.count)")
                    LabeledContent("New, added as custom", value: "\(plan.newNames.count)")
                    if !plan.newNames.isEmpty {
                        Text(plan.newNames.prefix(6).joined(separator: ", ")
                             + (plan.newNames.count > 6 ? " and \(plan.newNames.count - 6) more" : ""))
                            .font(.fitSupporting)
                            .foregroundStyle(Color.fitOnSurfaceVariant)
                    }
                }
                if plan.duplicates > 0 {
                    Section {
                        Label("\(ActiveWorkoutView.plural(plan.duplicates, "workout")) already in your history will be skipped",
                              systemImage: "checkmark.circle")
                            .font(.subheadline)
                    }
                }
                if plan.file.weightUnitAmbiguous && !plan.toImport.isEmpty {
                    Section {
                        Picker("Units in this file", selection: $fileUnit) {
                            Text("kg / km").tag("kg")
                            Text("lbs / miles").tag("lbs")
                        }
                        .pickerStyle(.segmented)
                    } footer: {
                        Text("The file doesn't say which units it uses. Pick the ones the other app was set to.")
                    }
                }
                if let error {
                    Section { Text(error).foregroundStyle(Color.fitTertiary) }
                }
            }
            .scrollContentBackground(.hidden)
            .background(Color.fitBackground)
            .navigationTitle("Import workouts")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Import") { runImport() }
                        .disabled(plan.toImport.isEmpty)
                }
            }
            .onAppear { fileUnit = appUnit }
        }
    }

    private func runImport() {
        do {
            let count = try WorkoutCsvImporter.commit(plan, assumeKg: fileUnit == "kg", context: modelContext)
            WidgetSnapshotWriter.refresh(context: modelContext)
            onDone("Imported \(ActiveWorkoutView.plural(count, "workout"))")
            dismiss()
        } catch {
            self.error = "Nothing was imported: \(error.localizedDescription)"
        }
    }
}
