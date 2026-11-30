import SwiftUI
import WidgetKit

// FitTrack's home-screen and lock-screen widgets. They only read the small
// snapshot the app writes into the App Group; they never open the workout
// database and never touch the network.

struct SnapshotEntry: TimelineEntry {
    let date: Date
    let snapshot: WidgetSnapshot
}

struct SnapshotProvider: TimelineProvider {
    func placeholder(in context: Context) -> SnapshotEntry {
        SnapshotEntry(date: Date(), snapshot: .placeholder)
    }

    func getSnapshot(in context: Context, completion: @escaping (SnapshotEntry) -> Void) {
        completion(SnapshotEntry(date: Date(), snapshot: context.isPreview ? .placeholder : (WidgetSnapshot.load() ?? .empty)))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<SnapshotEntry>) -> Void) {
        // The app reloads timelines whenever the data changes; the hourly
        // refresh only covers week rollovers while the app stays closed.
        let entry = SnapshotEntry(date: Date(), snapshot: WidgetSnapshot.load() ?? .empty)
        completion(Timeline(entries: [entry], policy: .after(Date().addingTimeInterval(3600))))
    }
}

private let brand = Color(red: 0.776, green: 1.0, blue: 0.29)

struct StreakBlock: View {
    let snapshot: WidgetSnapshot

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(alignment: .firstTextBaseline, spacing: 4) {
                Image(systemName: "flame.fill").foregroundStyle(brand)
                Text("\(snapshot.streakWeeks)")
                    .font(.system(size: 38, weight: .bold, design: .rounded))
                    .minimumScaleFactor(0.6)
            }
            Text(snapshot.streakWeeks == 1 ? "week streak" : "week streak")
                .font(.caption2.weight(.semibold))
                .foregroundStyle(.secondary)
            Spacer(minLength: 4)
            Text("\(snapshot.workoutsThisWeek) this week")
                .font(.caption.weight(.semibold))
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

struct FitTrackWidgetView: View {
    @Environment(\.widgetFamily) private var family
    let snapshot: WidgetSnapshot

    var body: some View {
        switch family {
        case .accessoryCircular:
            ZStack {
                AccessoryWidgetBackground()
                VStack(spacing: 0) {
                    Image(systemName: "flame.fill").font(.caption2)
                    Text("\(snapshot.streakWeeks)").font(.title3.weight(.bold))
                }
            }
            .widgetURL(snapshot.actionURL)
        case .accessoryRectangular:
            VStack(alignment: .leading, spacing: 1) {
                Label("\(snapshot.streakWeeks)-week streak", systemImage: "flame.fill")
                    .font(.headline)
                Text("\(snapshot.workoutsThisWeek) this week")
                Text(snapshot.workoutInProgress ? "Workout in progress" : (snapshot.nextRoutineName ?? "Tap to start"))
                    .foregroundStyle(.secondary)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .widgetURL(snapshot.actionURL)
        case .systemMedium:
            HStack(spacing: 12) {
                StreakBlock(snapshot: snapshot)
                VStack(alignment: .leading, spacing: 6) {
                    Text(snapshot.workoutInProgress ? "IN PROGRESS" : "NEXT")
                        .font(.caption2.weight(.bold))
                        .foregroundStyle(.secondary)
                    Text(snapshot.actionSubtitle)
                        .font(.subheadline.weight(.semibold))
                        .lineLimit(2)
                    Spacer(minLength: 0)
                    Link(destination: snapshot.actionURL) {
                        Label(snapshot.actionTitle, systemImage: snapshot.workoutInProgress ? "play.fill" : "dumbbell.fill")
                            .font(.subheadline.weight(.bold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 8)
                            .background(brand)
                            .foregroundStyle(.black)
                            .clipShape(Capsule())
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
        default:
            StreakBlock(snapshot: snapshot)
                .widgetURL(snapshot.actionURL)
        }
    }
}

struct FitTrackWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "FitTrackWidget", provider: SnapshotProvider()) { entry in
            FitTrackWidgetView(snapshot: entry.snapshot)
                .containerBackground(.fill.tertiary, for: .widget)
        }
        .configurationDisplayName("FitTrack")
        .description("Your streak, this week's workouts and a quick start.")
        .supportedFamilies([.systemSmall, .systemMedium, .accessoryCircular, .accessoryRectangular])
    }
}

@main
struct FitTrackWidgetsBundle: WidgetBundle {
    var body: some Widget {
        FitTrackWidget()
    }
}
