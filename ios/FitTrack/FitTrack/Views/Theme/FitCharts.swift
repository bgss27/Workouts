import SwiftUI
import Charts

// MARK: - Charts
//
// The two charts of the app: a trend line (est. 1RM, body metrics) and a bar
// chart (session volume). Both scrub: drag across the plot to read one point,
// with a haptic tick per point. Two charts given the same `selection` binding
// highlight the same session together.

/// One dated value. `points` passed to a chart are oldest first.
struct TrendPoint: Identifiable, Equatable {
    let date: Date
    let value: Double
    var id: Date { date }
}

/// Small "+5 kg" pill beside a chart's headline number.
struct ChangeChip: View {
    enum Tone { case good, bad, neutral }

    let text: String
    var systemImage: String? = nil
    var tone: Tone = .neutral

    private var ink: Color {
        switch tone {
        case .good: return .fitTrackSuccess
        case .bad: return .fitTertiary
        case .neutral: return .fitOnSurfaceVariant
        }
    }

    var body: some View {
        HStack(spacing: 4) {
            if let systemImage { Image(systemName: systemImage).font(.caption.weight(.bold)) }
            Text(text).font(.fitSetHint).monospacedDigit().lineLimit(1)
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 4)
        .foregroundStyle(ink)
        .background(tone == .neutral ? Color.fitSurfaceHigh : ink.opacity(0.15))
        .clipShape(Capsule())
    }
}

/// Value and date of the scrubbed point.
private struct ChartCallout: View {
    let value: String
    let date: Date

    var body: some View {
        VStack(spacing: 0) {
            Text(value).font(.fitSupportingStrong).monospacedDigit()
            Text(date.formatted(.dateTime.month(.abbreviated).day()))
                .font(.fitMeta)
                .foregroundStyle(Color.fitOnSurfaceVariant)
        }
        .lineLimit(1)
        .padding(.horizontal, 8)
        .padding(.vertical, 4)
        .background(Color.fitSurfaceHigh)
        .clipShape(RoundedRectangle(cornerRadius: Fit.controlRadius, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: Fit.controlRadius, style: .continuous)
            .stroke(Color.fitOutline, lineWidth: 1))
    }
}

private let chartAxisFont = Font.footnote.monospacedDigit()
private let chartDateFormat = Date.FormatStyle.dateTime.month(.abbreviated).day()

/// Line over a soft gradient, the latest point ringed, and (for strength
/// series) a dashed rule at the best value. Needs two or more points; the
/// caller shows a "log one more" line otherwise.
struct TrendChart: View {
    let points: [TrendPoint]
    var tint: Color = .fitPrimary
    /// Dashed "PR" rule at the highest value.
    var showsRecord = false
    var height: CGFloat = 180
    /// Index into `points` of the scrubbed point.
    @Binding var selection: Int?
    /// Callout text for a value, unit included.
    let valueText: (Double) -> String

    @State private var rawDate: Date?

    /// Padded to the data, never down to zero, with headroom for the callout.
    private var domain: ClosedRange<Double> {
        let values = points.map(\.value)
        guard let low = values.min(), let high = values.max() else { return 0...1 }
        let span = high - low > 0 ? high - low : max(1, abs(high) * 0.1)
        return (low - span * 0.2)...(high + span * 0.45)
    }

    /// First and last date, plus the point nearest the middle of the range
    /// when it sits clear of both ends.
    private var dateTicks: [Date] {
        guard let first = points.first?.date, let last = points.last?.date else { return [] }
        var ticks = [first]
        let range = last.timeIntervalSince(first)
        if points.count >= 5, range > 0, let middle = nearestIndex(to: first.addingTimeInterval(range / 2)) {
            let position = points[middle].date.timeIntervalSince(first) / range
            if (0.3...0.7).contains(position) { ticks.append(points[middle].date) }
        }
        if last > first { ticks.append(last) }
        return ticks
    }

    private var selected: TrendPoint? {
        guard let selection, points.indices.contains(selection) else { return nil }
        return points[selection]
    }

    var body: some View {
        let floor = domain.lowerBound
        Chart {
            ForEach(points) { point in
                AreaMark(
                    x: .value("Date", point.date),
                    yStart: .value("Base", floor),
                    yEnd: .value("Value", point.value)
                )
                .interpolationMethod(.monotone)
                .foregroundStyle(LinearGradient(
                    colors: [tint.opacity(0.3), tint.opacity(0)],
                    startPoint: .top, endPoint: .bottom
                ))
                LineMark(x: .value("Date", point.date), y: .value("Value", point.value))
                    .interpolationMethod(.monotone)
                    .lineStyle(StrokeStyle(lineWidth: 2.5, lineCap: .round, lineJoin: .round))
                    .foregroundStyle(tint)
            }

            if showsRecord, let record = points.map(\.value).max() {
                RuleMark(y: .value("Record", record))
                    .lineStyle(StrokeStyle(lineWidth: 1, dash: [4, 4]))
                    .foregroundStyle(Color.fitOnSurfaceVariant)
                    .annotation(position: .top, alignment: .leading, spacing: 2) {
                        Text("PR")
                            .font(.fitOverline)
                            .foregroundStyle(Color.fitOnSurfaceVariant)
                    }
            }

            if let last = points.last, selected == nil {
                PointMark(x: .value("Date", last.date), y: .value("Value", last.value))
                    .symbol { ringedDot }
            }

            if let selected {
                RuleMark(x: .value("Date", selected.date))
                    .lineStyle(StrokeStyle(lineWidth: 1))
                    .foregroundStyle(Color.fitOnSurfaceVariant)
                    .annotation(
                        position: .top, spacing: 0,
                        overflowResolution: .init(x: .fit(to: .chart), y: .fit(to: .chart))
                    ) {
                        ChartCallout(value: valueText(selected.value), date: selected.date)
                    }
                PointMark(x: .value("Date", selected.date), y: .value("Value", selected.value))
                    .symbol { ringedDot }
            }
        }
        .chartYScale(domain: domain)
        .chartXScale(range: .plotDimension(padding: 10))
        .chartYAxis {
            AxisMarks(values: .automatic(desiredCount: 4)) { _ in
                AxisGridLine(stroke: StrokeStyle(lineWidth: 1)).foregroundStyle(Color.fitOutline)
                AxisValueLabel().font(chartAxisFont).foregroundStyle(Color.fitOnSurfaceVariant)
            }
        }
        .chartXAxis {
            AxisMarks(values: dateTicks) { value in
                // End labels hug their edge so they are not cut off.
                AxisValueLabel(anchor: value.index == 0 ? .topLeading
                               : (value.index == value.count - 1 ? .topTrailing : .top)) {
                    if let date = value.as(Date.self) {
                        Text(date.formatted(chartDateFormat))
                            .font(chartAxisFont)
                            .foregroundStyle(Color.fitOnSurfaceVariant)
                    }
                }
            }
        }
        .chartXSelection(value: $rawDate)
        .onChange(of: rawDate) { _, date in
            let index = date.flatMap(nearestIndex(to:))
            guard index != selection else { return }
            selection = index
            if index != nil { FitHaptics.selection() }
        }
        .animation(FitMotion.snappy, value: points)
        .frame(height: height)
        .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
    }

    private var ringedDot: some View {
        Circle()
            .fill(tint)
            .frame(width: 9, height: 9)
            .overlay(Circle().stroke(tint.opacity(0.35), lineWidth: 4).frame(width: 15, height: 15))
    }

    private func nearestIndex(to date: Date) -> Int? {
        points.indices.min {
            abs(points[$0].date.timeIntervalSince(date)) < abs(points[$1].date.timeIntervalSince(date))
        }
    }
}

/// One bar per session, evenly spaced. The scrubbed bar (or the latest) is
/// full accent; the rest are dimmed.
struct VolumeBarChart: View {
    let points: [TrendPoint]
    var tint: Color = .fitPrimary
    var height: CGFloat = 140
    @Binding var selection: Int?
    let valueText: (Double) -> String

    @State private var rawKey: String?

    private var highlighted: Int { selection ?? points.count - 1 }

    private var tickKeys: [String] {
        guard !points.isEmpty else { return [] }
        var ticks = [0]
        if points.count >= 5 { ticks.append(points.count / 2) }
        if points.count > 1 { ticks.append(points.count - 1) }
        return ticks.map(String.init)
    }

    var body: some View {
        let top = (points.map(\.value).max() ?? 1) * 1.4
        Chart {
            ForEach(Array(points.enumerated()), id: \.offset) { index, point in
                BarMark(
                    x: .value("Session", String(index)),
                    y: .value("Volume", point.value),
                    width: points.count <= 6 ? .fixed(32) : .ratio(0.62)
                )
                .clipShape(UnevenRoundedRectangle(topLeadingRadius: 5, topTrailingRadius: 5, style: .continuous))
                .foregroundStyle(tint.opacity(index == highlighted ? 1 : 0.35))
                .annotation(
                    position: .top, spacing: 4,
                    overflowResolution: .init(x: .fit(to: .chart), y: .fit(to: .chart))
                ) {
                    if index == selection {
                        ChartCallout(value: valueText(point.value), date: point.date)
                    }
                }
            }
        }
        .chartYScale(domain: 0...max(top, 1))
        .chartYAxis {
            AxisMarks(values: .automatic(desiredCount: 3)) { _ in
                AxisGridLine(stroke: StrokeStyle(lineWidth: 1)).foregroundStyle(Color.fitOutline)
                AxisValueLabel(format: Decimal.FormatStyle.number.notation(.compactName))
                    .font(chartAxisFont)
                    .foregroundStyle(Color.fitOnSurfaceVariant)
            }
        }
        .chartXAxis {
            AxisMarks(values: tickKeys) { value in
                AxisValueLabel {
                    if let key = value.as(String.self), let index = Int(key), points.indices.contains(index) {
                        Text(points[index].date.formatted(chartDateFormat))
                            .font(chartAxisFont)
                            .foregroundStyle(Color.fitOnSurfaceVariant)
                    }
                }
            }
        }
        .chartXSelection(value: $rawKey)
        .onChange(of: rawKey) { _, key in
            let index = key.flatMap(Int.init)
            guard index != selection else { return }
            selection = index
            if index != nil { FitHaptics.selection() }
        }
        .animation(FitMotion.snappy, value: points)
        .animation(FitMotion.fade, value: selection)
        .frame(height: height)
        .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
    }
}
