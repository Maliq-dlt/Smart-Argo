import SwiftUI
import TaneCore
#if canImport(ActivityKit)
import ActivityKit
#endif

/// Detects iPhone Dynamic Island (iPhone 14 Pro / 15 / 15 Pro / 16 / 16 Pro / 17+), Notch, and landscape cutouts
/// directly from live window safe-area geometry — zero hard-coded device model tables (HIG `layout.md`).
public struct IslandMetrics: Equatable, Sendable {
    public let safeTop: CGFloat
    public let safeBottom: CGFloat
    public let safeLeading: CGFloat
    public let safeTrailing: CGFloat

    /// True on iPhone 14 Pro, 15, 15 Pro, 16, 16 Pro, 17+ where top inset accommodates the Dynamic Island (>= 54 pt).
    public var hasDynamicIsland: Bool { safeTop >= 54 }
    /// True on Face ID notch iPhones (iPhone X–14, 44–53 pt top inset).
    public var hasNotch: Bool { safeTop >= 44 && safeTop < 54 }
    /// True when rotated to landscape on a Dynamic Island or Notch iPhone.
    public var hasLandscapeCutout: Bool { safeLeading >= 44 || safeTrailing >= 44 }

    /// Comfortable vertical inset below the Dynamic Island / status bar for floating top chrome.
    public var chromeTopInset: CGFloat {
        if hasDynamicIsland { return safeTop + 4 }
        if hasNotch { return safeTop + 2 }
        return max(safeTop, 16)
    }

    public init(insets: EdgeInsets) {
        self.safeTop = insets.top
        self.safeBottom = insets.bottom
        self.safeLeading = insets.leading
        self.safeTrailing = insets.trailing
    }
}

private struct ScrollOffsetKey: PreferenceKey {
    static let defaultValue: CGFloat = 0
    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) {
        value = nextValue()
    }
}

/// Dynamic Island–first scrollable screen shell:
/// - Background canvas extends full-bleed behind the Dynamic Island and home indicator.
/// - Large Fraunces title collapses smoothly into a frosted translucent chrome bar tucked cleanly beneath
///   the Dynamic Island with a soft scroll-edge fade (zero harsh 1px line, respecting `accessibilityReduceTransparency`).
/// - Supports pull-to-refresh and dynamic-type stacking automatically.
public struct IslandAwareScrollScaffold<Leading: View, Accessory: View, Content: View>: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    let title: String
    let subtitle: String?
    let compactStatusPill: (label: String, tint: Color)?
    let onRefresh: (() async -> Void)?
    @ViewBuilder let leading: () -> Leading
    @ViewBuilder let accessory: () -> Accessory
    @ViewBuilder let content: () -> Content

    @State private var scrollOffset: CGFloat = 0

    public init(
        title: String,
        subtitle: String? = nil,
        compactStatusPill: (label: String, tint: Color)? = nil,
        onRefresh: (() async -> Void)? = nil,
        @ViewBuilder leading: @escaping () -> Leading = { EmptyView() },
        @ViewBuilder accessory: @escaping () -> Accessory = { EmptyView() },
        @ViewBuilder content: @escaping () -> Content
    ) {
        self.title = title
        self.subtitle = subtitle
        self.compactStatusPill = compactStatusPill
        self.onRefresh = onRefresh
        self.leading = leading
        self.accessory = accessory
        self.content = content
    }

    private var collapseProgress: CGFloat {
        // Collapses smoothly across 16...56 pt of upward scroll.
        min(1, max(0, (-scrollOffset - 16) / 40))
    }

    public var body: some View {
        GeometryReader { geo in
            let metrics = IslandMetrics(insets: geo.safeAreaInsets)
            ZStack(alignment: .top) {
                palette.canvas.ignoresSafeArea()

                ScrollView(.vertical, showsIndicators: false) {
                    VStack(alignment: .leading, spacing: 18) {
                        // Sentinel measuring live scroll offset relative to coordinate space.
                        GeometryReader { proxy in
                            Color.clear
                                .preference(key: ScrollOffsetKey.self, value: proxy.frame(in: .named("taneScroll")).minY)
                        }
                        .frame(height: 0)

                        // Large Fraunces editorial header tucked comfortably below Dynamic Island / Notch.
                        HStack(alignment: .center, spacing: 12) {
                            leading()
                            VStack(alignment: .leading, spacing: 3) {
                                Text(title)
                                    .font(TaneType.largeTitle)
                                    .foregroundStyle(palette.ink)
                                    .tracking(-0.6)
                                    .lineLimit(2)
                                    .minimumScaleFactor(0.82)
                                if let subtitle, !subtitle.isEmpty {
                                    Text(subtitle)
                                        .font(TaneType.subhead)
                                        .foregroundStyle(palette.secondary)
                                }
                            }
                            Spacer(minLength: 8)
                            accessory()
                        }
                        .padding(.top, 10)
                        .opacity(1 - Double(collapseProgress) * 0.65)
                        .scaleEffect(reduceMotion ? 1.0 : (1.0 - collapseProgress * 0.03), anchor: .topLeading)

                        content()
                    }
                    .padding(.horizontal, 18)
                    .padding(.bottom, 112)
                }
                .coordinateSpace(name: "taneScroll")
                .onPreferenceChange(ScrollOffsetKey.self) { scrollOffset = $0 }
                .refreshable {
                    if let onRefresh {
                        TaneHaptics.tick()
                        await onRefresh()
                    }
                }

                // Fluid frosted inline bar always mounted so scrolling across the threshold never triggers a 1-frame material blink.
                VStack(spacing: 0) {
                    HStack(spacing: 10) {
                        Text(title)
                            .font(TaneType.headline)
                            .foregroundStyle(palette.ink)
                            .lineLimit(1)
                        Spacer(minLength: 6)
                        if let pill = compactStatusPill {
                            HStack(spacing: 5) {
                                Circle()
                                    .fill(pill.tint)
                                    .frame(width: 7, height: 7)
                                Text(pill.label)
                                    .font(TaneType.caption)
                                    .foregroundStyle(palette.ink)
                                    .lineLimit(1)
                            }
                            .padding(.horizontal, 10)
                            .padding(.vertical, 5)
                            .background(palette.soft.opacity(0.9), in: Capsule())
                        }
                        accessory()
                    }
                    .padding(.horizontal, 18)
                    .padding(.top, metrics.chromeTopInset)
                    .padding(.bottom, 10)
                    .background {
                        if reduceTransparency {
                            palette.canvas.ignoresSafeArea(edges: .top)
                        } else {
                            Rectangle()
                                .fill(.ultraThinMaterial)
                                .overlay(palette.bar.opacity(0.45))
                                .ignoresSafeArea(edges: .top)
                        }
                    }

                    // Soft scroll-edge mist instead of a hard 1px divider (HIG layout.md).
                    LinearGradient(
                        colors: [palette.canvas.opacity(0.55), palette.canvas.opacity(0)],
                        startPoint: .top,
                        endPoint: .bottom
                    )
                    .frame(height: 12)
                    .allowsHitTesting(false)
                }
                .opacity(Double(collapseProgress))
                .allowsHitTesting(collapseProgress > 0.2)
                .accessibilityHidden(collapseProgress <= 0.2)
            }
        }
    }
}

/// Grouped card container matching Android `Panel` / `Group` and iOS HIG inset grouped aesthetic.
public struct TaneCard<Content: View>: View {
    @Environment(\.tanePalette) private var palette
    let padding: CGFloat
    @ViewBuilder let content: () -> Content

    public init(padding: CGFloat = 18, @ViewBuilder content: @escaping () -> Content) {
        self.padding = padding
        self.content = content
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            content()
        }
        .padding(padding)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.cell, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 22, style: .continuous)
                .strokeBorder(palette.separator.opacity(0.55), lineWidth: 0.75)
        )
    }
}

public struct TaneSectionTitle: View {
    @Environment(\.tanePalette) private var palette
    let text: String
    public init(_ text: String) { self.text = text }

    public var body: some View {
        Text(text)
            .font(TaneType.title3)
            .foregroundStyle(palette.ink)
            .padding(.top, 6)
            .padding(.horizontal, 4)
            .accessibilityAddTraits(.isHeader)
    }
}

public struct TanePrimaryButton: View {
    @Environment(\.tanePalette) private var palette
    let title: String
    let systemImage: String?
    let disabled: Bool
    let action: () -> Void

    public init(_ title: String, systemImage: String? = nil, disabled: Bool = false, action: @escaping () -> Void) {
        self.title = title
        self.systemImage = systemImage
        self.disabled = disabled
        self.action = action
    }

    public var body: some View {
        Button {
            TaneHaptics.press()
            action()
        } label: {
            HStack(spacing: 8) {
                if let systemImage {
                    Image(systemName: systemImage)
                        .font(.system(size: 15, weight: .semibold))
                }
                Text(title)
                    .font(TaneType.headline)
            }
            .foregroundStyle(palette.onTint)
            .frame(maxWidth: .infinity)
            .frame(minHeight: 50)
            .padding(.horizontal, 18)
            .background(palette.tint.opacity(disabled ? 0.45 : 1), in: Capsule())
        }
        .buttonStyle(FluidPressButtonStyle())
        .disabled(disabled)
    }
}

public struct TaneSoftButton: View {
    @Environment(\.tanePalette) private var palette
    let title: String
    let systemImage: String?
    let action: () -> Void

    public init(_ title: String, systemImage: String? = nil, action: @escaping () -> Void) {
        self.title = title
        self.systemImage = systemImage
        self.action = action
    }

    public var body: some View {
        Button {
            TaneHaptics.tick()
            action()
        } label: {
            HStack(spacing: 7) {
                if let systemImage {
                    Image(systemName: systemImage)
                        .font(.system(size: 14, weight: .semibold))
                }
                Text(title)
                    .font(TaneType.headline)
            }
            .foregroundStyle(palette.onSoft)
            .frame(maxWidth: .infinity)
            .frame(minHeight: 46)
            .padding(.horizontal, 16)
            .background(palette.soft, in: Capsule())
        }
        .buttonStyle(FluidPressButtonStyle())
    }
}

/// Manages real iOS Dynamic Island & Lock Screen Live Activities (`ActivityKit`) when supported on iPhone 14 Pro+.
@MainActor
public final class TaneLiveActivityController: ObservableObject {
    @Published public private(set) var isActive: Bool = false
    @Published public private(set) var activePotID: String?

    public init() {
        if #available(iOS 16.2, *), let activity = Activity<TanePlantActivityAttributes>.activities.first {
            activePotID = activity.content.state.summary.unitID
            isActive = true
        }
    }

    public var isSupportedBySystem: Bool {
        #if canImport(ActivityKit)
        if #available(iOS 16.2, *) {
            return ActivityAuthorizationInfo().areActivitiesEnabled
        }
        #endif
        return false
    }

    public func startOrUpdate(summary: DynamicIslandSummary) async {
        #if canImport(ActivityKit)
        guard #available(iOS 16.2, *) else { return }
        guard ActivityAuthorizationInfo().areActivitiesEnabled else { return }

        let state = TanePlantActivityAttributes.ContentState(summary: summary)
        let content = ActivityContent(state: state, staleDate: Date().addingTimeInterval(75 * 60))

        if let existing = Activity<TanePlantActivityAttributes>.activities.first {
            await existing.update(content)
            activePotID = summary.unitID
            isActive = true
            return
        }

        let attrs = TanePlantActivityAttributes(potID: summary.unitID)
        do {
            _ = try Activity.request(attributes: attrs, content: content, pushType: nil)
            activePotID = summary.unitID
            isActive = true
            TaneHaptics.success()
        } catch {
            isActive = false
        }
        #endif
    }

    public func endAll() async {
        #if canImport(ActivityKit)
        guard #available(iOS 16.2, *) else { return }
        for activity in Activity<TanePlantActivityAttributes>.activities {
            await activity.end(nil, dismissalPolicy: .immediate)
        }
        #endif
        isActive = false
        activePotID = nil
    }
}
