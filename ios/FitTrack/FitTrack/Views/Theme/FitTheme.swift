import SwiftUI
import UIKit

// MARK: - Palette
//
// Dark-first athletic palette, mirroring the Android `Color.kt`: Volt lime
// primary, Sky secondary, Coral tertiary, near-black layered surfaces. Every
// color is dynamic so the light theme stays readable without a second set
// of view code.

private func dyn(_ dark: UInt32, _ light: UInt32) -> Color {
    Color(uiColor: UIColor { traits in
        let hex = traits.userInterfaceStyle == .dark ? dark : light
        return UIColor(
            red: CGFloat((hex >> 16) & 0xFF) / 255,
            green: CGFloat((hex >> 8) & 0xFF) / 255,
            blue: CGFloat(hex & 0xFF) / 255,
            alpha: 1
        )
    })
}

extension Color {
    /// Primary accent. Electric lime on dark, forest green on light.
    static let fitPrimary = dyn(0xC6FF4A, 0x1F7A1F)
    /// Text drawn on top of `fitPrimary`.
    static let fitOnPrimary = dyn(0x0B1A00, 0xFFFFFF)
    static let fitPrimaryContainer = dyn(0x2E3F0E, 0xD7FFB0)
    static let fitOnPrimaryContainer = dyn(0xD9FF8A, 0x0B2A00)

    static let fitSecondary = dyn(0x7FB3FF, 0x2F6FDB)
    static let fitSecondaryContainer = dyn(0x1C3458, 0xDCE8FF)
    static let fitTertiary = dyn(0xFF8A73, 0xD9452B)
    static let fitTertiaryContainer = dyn(0x5C1F10, 0xFFDAD3)

    static let fitBackground = dyn(0x0B0C10, 0xF4F5F8)
    static let fitOnBackground = dyn(0xF2F3F7, 0x15161C)
    /// Tiles / cards.
    static let fitSurfaceLow = dyn(0x15161C, 0xFFFFFF)
    /// Nav bar, sheets.
    static let fitSurface = dyn(0x1A1B22, 0xFFFFFF)
    /// Inputs, unselected pills.
    static let fitSurfaceHigh = dyn(0x21222B, 0xE2E4EB)
    static let fitOnSurfaceVariant = dyn(0xA2A6B5, 0x5B5F6E)
    /// Hairline tile border.
    static let fitOutline = dyn(0x262833, 0xDADCE3)
}

// MARK: - Theme mode

enum ThemeMode: String, CaseIterable, Identifiable {
    case system, dark, light
    var id: String { rawValue }

    var label: String {
        switch self {
        case .system: return "System"
        case .dark: return "Dark"
        case .light: return "Light"
        }
    }

    /// nil lets the system decide.
    var colorScheme: ColorScheme? {
        switch self {
        case .system: return nil
        case .dark: return .dark
        case .light: return .light
        }
    }

    static let storageKey = "theme_mode"
    /// The app is designed dark-first, so a fresh install opens dark.
    static let defaultMode: ThemeMode = .dark
}

// MARK: - Layout constants

/// The whole shape and spacing vocabulary. Four radii (card, control, badge,
/// capsule) and four gaps; nothing in `Views/` should use a literal radius.
enum Fit {
    /// Screen edge to content.
    static let gutter: CGFloat = 20
    /// Cards (`Tile`, `fitCard`).
    static let tileRadius: CGFloat = 20
    /// Fields, thumbnails and containers nested inside a card.
    static let controlRadius: CGFloat = 12
    /// Same as `controlRadius`; older name.
    static let smallRadius: CGFloat = controlRadius
    /// Small text badges (PRO, NEW, CUSTOM, Superset).
    static let badgeRadius: CGFloat = 6
    /// Between two cards.
    static let cardGap: CGFloat = 12
    /// Between two sections.
    static let sectionGap: CGFloat = 24
    /// Inside a card.
    static let cardPadding: CGFloat = 16
}

// MARK: - Type scale
//
// Every text in `Views/` uses a Dynamic Type style, so it follows the
// system text-size setting. Numbers are SF Rounded with fixed-width digits.
//
//   Section heading   fitSectionTitle   title3 semibold (20)
//   Row or card title fitRowTitle       body semibold (17)
//   Supporting text   fitSupporting     subheadline (15), secondary colour
//   Meta, units       fitMeta           footnote (13)
//   Overline, badges  fitOverline       caption semibold (12), tracked
//   Hero stat         fitHeroStat       largeTitle rounded bold (34)
//   Tile stat, timers fitStat           title rounded bold (28)
//   Set-row numerals  fitSetNumber      title3 rounded semibold (20)

extension Font {
    static let fitSectionTitle = Font.title3.weight(.semibold)
    static let fitRowTitle = Font.body.weight(.semibold)
    static let fitSupporting = Font.subheadline
    /// Supporting text that needs emphasis (inline labels, small buttons).
    static let fitSupportingStrong = Font.subheadline.weight(.semibold)
    static let fitMeta = Font.footnote
    static let fitOverline = Font.caption.weight(.semibold)

    /// The one key number of a screen or hero card.
    static let fitHeroStat = Font.system(.largeTitle, design: .rounded).bold()
    /// Stat rows and running timers.
    static let fitStat = Font.system(.title, design: .rounded).bold()
    /// Numbers typed into a set row.
    static let fitSetNumber = Font.system(.title3, design: .rounded).weight(.semibold)
    /// Last-session and target values beside a set row; one step smaller.
    static let fitSetHint = Font.system(.subheadline, design: .rounded).weight(.semibold)
}

/// A point size that grows with the text-size setting. For the few places a
/// text style is the wrong size: big countdowns and decorative glyphs.
private struct ScaledFontModifier: ViewModifier {
    @ScaledMetric private var size: CGFloat
    private let weight: Font.Weight
    private let design: Font.Design

    init(size: CGFloat, weight: Font.Weight, design: Font.Design, relativeTo style: Font.TextStyle) {
        _size = ScaledMetric(wrappedValue: size, relativeTo: style)
        self.weight = weight
        self.design = design
    }

    func body(content: Content) -> some View {
        content.font(.system(size: size, weight: weight, design: design))
    }
}

extension View {
    /// `size` points at the default text size, scaled with Dynamic Type.
    func fitScaledFont(
        _ size: CGFloat,
        weight: Font.Weight = .regular,
        design: Font.Design = .default,
        relativeTo style: Font.TextStyle = .largeTitle
    ) -> some View {
        modifier(ScaledFontModifier(size: size, weight: weight, design: design, relativeTo: style))
    }
}

// MARK: - Building blocks

/// Rounded surface with a hairline border — the basic card of the design.
struct Tile<Content: View>: View {
    var padding: CGFloat = 16
    @ViewBuilder var content: () -> Content

    var body: some View {
        content()
            .padding(padding)
            .frame(maxWidth: .infinity, alignment: .leading)
            .fitCard()
    }
}

extension View {
    /// The one card surface: low surface, card radius, hairline border. `Tile`
    /// is this plus padding; use the modifier where the content already has
    /// its own padding and width. With a `tint` the card is a 10% wash of
    /// that colour (status and call-out cards) and has no border.
    func fitCard(tint: Color? = nil) -> some View {
        let shape = RoundedRectangle(cornerRadius: Fit.tileRadius, style: .continuous)
        return self
            .background(tint.map { $0.opacity(0.10) } ?? Color.fitSurfaceLow)
            .clipShape(shape)
            .overlay(shape.stroke(tint == nil ? Color.fitOutline : Color.clear, lineWidth: 1))
    }

    /// Clip to the control radius (fields, thumbnails, inner containers).
    func fitControlShape() -> some View {
        clipShape(RoundedRectangle(cornerRadius: Fit.controlRadius, style: .continuous))
    }

    /// Clip to the badge radius (small text labels).
    func fitBadgeShape() -> some View {
        clipShape(RoundedRectangle(cornerRadius: Fit.badgeRadius, style: .continuous))
    }
}

/// Small uppercase section label.
struct Overline: View {
    let text: String
    var body: some View {
        Text(text.uppercased())
            .font(.fitOverline)
            .tracking(1.2)
            .foregroundStyle(Color.fitOnSurfaceVariant)
            // Capped so a label never outgrows the number above it.
            .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
    }
}

/// Circular tinted icon.
struct IconBadge: View {
    let systemName: String
    var tint: Color = .fitPrimary
    var size: CGFloat = 40
    /// Grows with the text size, but only so far: it sits beside text.
    @ScaledMetric(relativeTo: .body) private var scale: CGFloat = 1

    var body: some View {
        let side = size * min(scale, 1.35)
        Image(systemName: systemName)
            .font(.system(size: side * 0.45, weight: .semibold))
            .foregroundStyle(tint)
            .frame(width: side, height: side)
            .background(tint.opacity(0.16))
            .clipShape(Circle())
    }
}

/// Big number with a small label under it. `hero` is for the one key
/// number of a screen. At accessibility text sizes the label moves beside
/// the number so a stack of stats stays short.
struct StatValue: View {
    let value: String
    let label: String
    var tint: Color = .primary
    var hero = false

    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        if typeSize.isAccessibilitySize {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                number
                Overline(text: label)
            }
        } else {
            VStack(alignment: .leading, spacing: 2) {
                number
                Overline(text: label)
            }
        }
    }

    private var number: some View {
        Text(value)
            .font(hero ? .fitHeroStat : .fitStat)
            .monospacedDigit()
            .foregroundStyle(tint)
            .lineLimit(1)
            .minimumScaleFactor(0.6)
            // Past this the number would push the label off the card.
            .dynamicTypeSize(...DynamicTypeSize.accessibility2)
            .fitRollingDigits(value)
    }
}

/// A row of equal-width stats. Side by side normally; one under the other at
/// accessibility text sizes, where three columns no longer fit.
struct StatRow<Content: View>: View {
    @ViewBuilder var content: () -> Content
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        StatRowLayout(wraps: typeSize.isAccessibilitySize) { content() }
            .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// Equal columns, or (when `wraps`) each stat at its own width, moving to a
/// new line when the next one does not fit.
private struct StatRowLayout: Layout {
    var wraps: Bool
    var columnGap: CGFloat = 8
    var wrapGap: CGFloat = 24
    var lineGap: CGFloat = 6

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let ideal = subviews.reduce(CGFloat(0)) { $0 + $1.sizeThatFits(.unspecified).width }
            + columnGap * CGFloat(max(subviews.count - 1, 0))
        let width = proposal.width ?? ideal
        let height = frames(in: width, subviews: subviews).map(\.maxY).max() ?? 0
        return CGSize(width: width, height: height)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        for (subview, frame) in zip(subviews, frames(in: bounds.width, subviews: subviews)) {
            subview.place(
                at: CGPoint(x: bounds.minX + frame.minX, y: bounds.minY + frame.minY),
                proposal: ProposedViewSize(frame.size)
            )
        }
    }

    private func frames(in width: CGFloat, subviews: Subviews) -> [CGRect] {
        guard !subviews.isEmpty else { return [] }
        if !wraps {
            let count = CGFloat(subviews.count)
            let column = max(0, (width - columnGap * (count - 1)) / count)
            let height = subviews
                .map { $0.sizeThatFits(ProposedViewSize(width: column, height: nil)).height }
                .max() ?? 0
            return subviews.indices.map {
                CGRect(x: CGFloat($0) * (column + columnGap), y: 0, width: column, height: height)
            }
        }
        var x: CGFloat = 0, y: CGFloat = 0, lineHeight: CGFloat = 0
        var result: [CGRect] = []
        for subview in subviews {
            var size = subview.sizeThatFits(.unspecified)
            if size.width > width {
                size = subview.sizeThatFits(ProposedViewSize(width: width, height: nil))
                size.width = min(size.width, width)
            }
            if x > 0, x + size.width > width {
                x = 0
                y += lineHeight + lineGap
                lineHeight = 0
            }
            result.append(CGRect(origin: CGPoint(x: x, y: y), size: size))
            x += size.width + wrapGap
            lineHeight = max(lineHeight, size.height)
        }
        return result
    }
}

/// Selectable pill used for filters and inline actions. The one chip in the
/// app: a selected chip is an accent fill with `fitOnPrimary` ink, never white.
struct PillChip: View {
    let label: String
    var systemImage: String? = nil
    var selected: Bool = false
    let action: () -> Void

    var body: some View {
        Button {
            FitHaptics.selection()
            action()
        } label: {
            HStack(spacing: 6) {
                if let systemImage { Image(systemName: systemImage).font(.caption.weight(.semibold)) }
                Text(label).font(.subheadline.weight(.semibold))
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 8)
            .background(selected ? Color.fitPrimary : Color.fitSurfaceHigh)
            .foregroundStyle(selected ? Color.fitOnPrimary : Color.primary)
            .clipShape(Capsule())
            .animation(FitMotion.fade, value: selected)
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

/// Small accent label (inline "Start", "Unlock with Pro", badges). Accent
/// fill with the matching ink so it reads in both appearances. A capsule
/// unless a radius is given (badges pass `Fit.badgeRadius`).
struct AccentBadgeModifier: ViewModifier {
    var cornerRadius: CGFloat? = nil
    func body(content: Content) -> some View {
        content
            .background(Color.fitPrimary)
            .foregroundStyle(Color.fitOnPrimary)
            .clipShape(cornerRadius.map { AnyShape(RoundedRectangle(cornerRadius: $0, style: .continuous)) }
                       ?? AnyShape(Capsule()))
    }
}

extension View {
    /// Accent fill + `fitOnPrimary` ink. Apply after the label's padding.
    func accentFill(cornerRadius: CGFloat? = nil) -> some View {
        modifier(AccentBadgeModifier(cornerRadius: cornerRadius))
    }
}

// MARK: - Fields

/// The one text field outside system forms: filled, control radius, no
/// outline. Replaces `.roundedBorder`, which draws a system-grey box.
struct FitFieldStyle: TextFieldStyle {
    func _body(configuration: TextField<Self._Label>) -> some View {
        configuration
            .padding(.horizontal, 10)
            .padding(.vertical, 8)
            .background(Color.fitSurfaceHigh)
            .fitControlShape()
    }
}

// MARK: - Buttons
//
// One shape (capsule), three levels:
//   Primary  accent fill. One per screen or sheet.
//   Tonal    high-surface fill. Second actions and repeated per-row actions.
//   Text     plain accent-coloured text (a stock `Button`).
// `PrimaryButtonStyle` / `TonalButtonStyle` are full width; `CompactButtonStyle`
// hugs its label for rows and toolbars.

enum FitButtonLevel { case primary, tonal }

private extension FitButtonLevel {
    var fill: Color { self == .primary ? .fitPrimary : .fitSurfaceHigh }
    var ink: Color { self == .primary ? .fitOnPrimary : .primary }
}

/// Button that hugs its label. Replaces `.borderedProminent` and `.bordered`,
/// whose shapes and label colours do not match the theme.
struct CompactButtonStyle: ButtonStyle {
    enum Size { case small, regular }
    var level: FitButtonLevel = .primary
    var size: Size = .regular
    /// Stretch to the offered width, for a row of equal buttons.
    var fillsWidth = false

    func makeBody(configuration: Configuration) -> some View {
        CompactBody(configuration: configuration, level: level, size: size, fillsWidth: fillsWidth)
    }

    private struct CompactBody: View {
        let configuration: ButtonStyleConfiguration
        let level: FitButtonLevel
        let size: Size
        let fillsWidth: Bool
        @Environment(\.isEnabled) private var isEnabled

        var body: some View {
            configuration.label
                .font(size == .small ? .caption.weight(.bold) : .subheadline.weight(.semibold))
                .lineLimit(1)
                .padding(.horizontal, fillsWidth ? 4 : (size == .small ? 12 : 18))
                .padding(.vertical, size == .small ? 7 : 11)
                .frame(maxWidth: fillsWidth ? .infinity : nil)
                .background(level.fill.opacity(configuration.isPressed ? 0.75 : 1))
                .foregroundStyle(level.ink)
                .clipShape(Capsule())
                .contentShape(Capsule())
                .opacity(isEnabled ? 1 : 0.45)
        }
    }
}

/// Full-width button body shared by the primary and tonal styles.
private struct WideButtonBody: View {
    let configuration: ButtonStyleConfiguration
    let level: FitButtonLevel
    @Environment(\.isEnabled) private var isEnabled

    var body: some View {
        configuration.label
            .font(.headline)
            .multilineTextAlignment(.center)
            // Shrink a little before a long word has to break.
            .minimumScaleFactor(0.75)
            .padding(.horizontal, 20)
            .padding(.vertical, 14)
            .frame(maxWidth: .infinity, minHeight: 50)
            .background(level.fill.opacity(configuration.isPressed ? 0.75 : 1))
            .foregroundStyle(level.ink)
            .clipShape(Capsule())
            .contentShape(Capsule())
            .opacity(isEnabled ? 1 : 0.45)
    }
}

/// Full-width filled call to action. One per screen.
struct PrimaryButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        WideButtonBody(configuration: configuration, level: .primary)
    }
}

/// Full-width tonal (muted) action.
struct TonalButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        WideButtonBody(configuration: configuration, level: .tonal)
    }
}

/// Row with icon, title, subtitle and optional trailing view; used in
/// Settings-style lists inside a Tile.
struct ListRow<Trailing: View>: View {
    let title: String
    var subtitle: String? = nil
    var systemImage: String? = nil
    var tint: Color = .fitPrimary
    @ViewBuilder var trailing: () -> Trailing

    var body: some View {
        HStack(spacing: 14) {
            if let systemImage { IconBadge(systemName: systemImage, tint: tint, size: 36) }
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(.fitRowTitle).foregroundStyle(Color.primary)
                if let subtitle {
                    Text(subtitle).font(.fitSupporting).foregroundStyle(Color.fitOnSurfaceVariant)
                }
            }
            Spacer(minLength: 8)
            trailing()
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 12)
        .contentShape(Rectangle())
    }
}

extension ListRow where Trailing == EmptyView {
    init(title: String, subtitle: String? = nil, systemImage: String? = nil, tint: Color = .fitPrimary) {
        self.init(title: title, subtitle: subtitle, systemImage: systemImage, tint: tint) { EmptyView() }
    }
}

/// Thin separator aligned with ListRow content.
struct RowDivider: View {
    var body: some View {
        Rectangle().fill(Color.fitOutline).frame(height: 1).padding(.leading, 66)
    }
}

struct SmallChevron: View {
    var body: some View {
        Image(systemName: "chevron.right")
            .font(.caption.weight(.semibold))
            .foregroundStyle(Color.fitOnSurfaceVariant)
    }
}

// MARK: - Global chrome

extension View {
    /// Dark-first screen background behind scrolling content.
    func fitScreenBackground() -> some View {
        background(Color.fitBackground.ignoresSafeArea())
    }
}
