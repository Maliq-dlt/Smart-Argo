import SwiftUI
import TaneCore
#if canImport(ActivityKit)
import ActivityKit
#endif

/// Additional spacing inside the current safe rectangle, independent of device model.
public struct IslandMetrics: Equatable, Sendable {
    public let safeTop: CGFloat
    public let safeBottom: CGFloat
    public let safeLeading: CGFloat
    public let safeTrailing: CGFloat

    // GeometryReader already proposes the safe rect. Add breathing room, never
    // the status-bar height twice. Insets are layout data, not hardware IDs.
    public var chromeTopInset: CGFloat { safeTop >= 44 ? 8 : 12 }
    public var sidePadding: CGFloat { max(safeLeading, safeTrailing) > 0 ? 12 : 18 }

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
/// - Supports explicit refresh and dynamic-type stacking automatically.
public struct IslandAwareScrollScaffold<Leading: View, Accessory: View, Content: View>: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency
    @Environment(\.dynamicTypeSize) private var textSize
    @State private var refreshing = false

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

    private var actions: some View {
        HStack(spacing: 6) {
            accessory()
            if let onRefresh {
                Button {
                    guard !refreshing else { return }
                    refreshing = true
                    Task {
                        defer { refreshing = false }
                        await onRefresh()
                    }
                } label: {
                    // A glass bar button, as on Android's bar (section 21b) and iOS 26's own bars.
                    Image(systemName: "arrow.clockwise")
                        .frame(width: 44, height: 44)
                        .taneGlass(in: Circle(), opaque: reduceTransparency, solid: palette.soft, edge: palette.separator)
                }
                .buttonStyle(FluidPressButtonStyle())
                .disabled(refreshing)
                .accessibilityLabel(refreshing ? "Memperbarui" : "Perbarui")
            }
        }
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
                        let header = textSize.isAccessibilitySize ? AnyLayout(VStackLayout(alignment: .leading, spacing: 8)) : AnyLayout(HStackLayout(spacing: 12))
                        header {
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
                            if !textSize.isAccessibilitySize { Spacer(minLength: 4) }
                            actions
                        }
                        .padding(.top, 10)
                        .opacity(1 - Double(collapseProgress) * 0.65)
                        .accessibilityHidden(collapseProgress >= 0.5)
                        .allowsHitTesting(collapseProgress < 0.5)

                        content()
                    }
                    .padding(.horizontal, metrics.sidePadding)
                    .padding(.bottom, 42)
                }
                .coordinateSpace(name: "taneScroll")
                .onPreferenceChange(ScrollOffsetKey.self) { scrollOffset = $0 }

                // Fluid frosted inline bar always mounted so scrolling across the threshold never triggers a 1-frame material blink.
                VStack(spacing: 0) {
                    HStack(spacing: 10) {
                        Text(title)
                            .font(TaneType.headline)
                            .foregroundStyle(palette.ink)
                            .lineLimit(1)
                        Spacer(minLength: 6)
                        if let pill = compactStatusPill, !textSize.isAccessibilitySize {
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
                        actions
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
                .allowsHitTesting(collapseProgress >= 0.5)
                .accessibilityHidden(collapseProgress < 0.5)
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
        .buttonStyle(TaneLiquidPressStyle())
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
        .buttonStyle(TaneLiquidPressStyle())
    }
}

/// Manages real iOS Dynamic Island & Lock Screen Live Activities (`ActivityKit`) when supported on iPhone 14 Pro+.
@MainActor
public final class TaneLiveActivityController: ObservableObject {
    @Published public private(set) var activePotID: String?
    @Published public private(set) var changing = false
    @Published public private(set) var message: String?
    @Published public private(set) var isSupportedBySystem = false
    private var operation = UUID()
    public var isActive: Bool { activePotID != nil }

    public init() { reconcile() }

    public func reconcile() {
        if #available(iOS 16.2, *) {
            isSupportedBySystem = ActivityAuthorizationInfo().areActivitiesEnabled
            activePotID = Activity<TanePlantActivityAttributes>.activities.first?.content.state.summary.unitID
        }
    }

    // A refresh must not resurrect a Live Activity dismissed on the lock screen.
    func show(_ summary: DynamicIslandSummary, manual: Bool) async {
        guard #available(iOS 16.2, *), !changing else { return }
        reconcile()
        guard isSupportedBySystem else { return }
        guard manual || activePotID == summary.unitID else { return }
        let token = UUID()
        operation = token
        changing = true
        message = nil
        defer { if token == operation { changing = false } }
        let content = ActivityContent(state: TanePlantActivityAttributes.ContentState(summary: summary),
                                      staleDate: summary.updatedAt.addingTimeInterval(CareRules.readingFreshSeconds))
        if let existing = Activity<TanePlantActivityAttributes>.activities.first {
            if existing.attributes.potID == summary.unitID {
                await existing.update(content)
                if token == operation { reconcile() }
                return
            }
            guard manual else { return }
            await existing.end(nil, dismissalPolicy: .immediate)
        }
        guard manual, token == operation, !Task.isCancelled else { return }
        do {
            let attrs = TanePlantActivityAttributes(potID: summary.unitID)
            _ = try Activity.request(attributes: attrs, content: content, pushType: nil)
            activePotID = summary.unitID
            TaneHaptics.success()
        } catch {
            reconcile()
            message = "Pantauan gagal dimulai. Periksa izin Aktivitas Langsung di Pengaturan iOS."
        }
    }

    public func endAll() async {
        guard #available(iOS 16.2, *) else { return }
        operation = UUID()
        changing = true
        message = nil
        for activity in Activity<TanePlantActivityAttributes>.activities {
            await activity.end(nil, dismissalPolicy: .immediate)
        }
        activePotID = nil
        changing = false
    }
}

struct PlantMonitorControl: View {
    @ObservedObject var model: TaneAppModel
    let unitID: String?
    @Environment(\.tanePalette) private var palette

    var body: some View {
        let controller = model.liveActivity
        let id = unitID ?? controller.activePotID ?? model.islandSummary?.unitID
        let summary = id.flatMap { DynamicIslandSummary.pinned($0, in: model.snapshot) }
        let active = controller.isActive && controller.activePotID == id
        VStack(alignment: .leading, spacing: 6) {
            Label("Pantauan pot", systemImage: "leaf.circle").font(TaneType.headline)
            if let summary {
                Text("\(summary.potName) · \(summary.statusShort) · \(summary.compactValue)")
                    .font(TaneType.subhead)
            }
            Text(explanation).font(TaneType.footnote).foregroundStyle(palette.secondary)
            if let message = controller.message { Text(message).font(TaneType.footnote).foregroundStyle(palette.warn) }
            if active {
                Button("Hentikan pantauan") { Task { await controller.endAll() } }
                    .disabled(controller.changing)
            } else if let summary, controller.isSupportedBySystem {
                Button(controller.isActive ? "Pindah ke pot ini" : "Mulai pantauan") {
                    Task { await controller.show(summary, manual: true) }
                }.disabled(controller.changing)
            }
        }
    }

    private var explanation: String {
        guard #available(iOS 16.2, *) else { return "Pantauan memerlukan iOS 16.2 atau lebih baru." }
        if !model.liveActivity.isSupportedBySystem { return "Aktivitas Langsung tidak tersedia atau belum diizinkan di iOS." }
        if model.snapshot.units.isEmpty { return "Tambahkan pot untuk mulai memantau." }
        return "Lihat di layar kunci dan Dynamic Island jika tersedia. Bacaan diperbarui saat Tane menyegarkan data."
    }
}
