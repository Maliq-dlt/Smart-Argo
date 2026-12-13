import ActivityKit
import SwiftUI
import TaneCore
import WidgetKit

@main
@available(iOS 16.2, *)
struct TaneWidgetsBundle: WidgetBundle {
    var body: some Widget {
        TaneCareHomeWidget()
        TanePlantLiveActivity()
    }
}

// MARK: - Home Screen Widget (Parity with Android `CareWidget.kt`)

private struct CareWidgetEntry: TimelineEntry {
    let date: Date
    let summary: DynamicIslandSummary?
}

private struct CareWidgetProvider: TimelineProvider {
    func placeholder(in context: Context) -> CareWidgetEntry {
        CareWidgetEntry(
            date: Date(),
            summary: DynamicIslandSummary(
                unitID: "placeholder",
                potName: "Cabai balkon",
                cropName: "Cabai",
                moisturePercent: 56,
                temperatureC: 27.5,
                statusShort: "Aman",
                statusSentence: "Semua aman hari ini.",
                compactValue: "56%",
                tone: .ok,
                updatedAt: Date()
            )
        )
    }

    func getSnapshot(in context: Context, completion: @escaping (CareWidgetEntry) -> Void) {
        let entry = currentEntry(at: Date())
        completion(context.isPreview && entry.summary == nil ? placeholder(in: context) : entry)
    }

    private func currentEntry(at date: Date) -> CareWidgetEntry {
        let summary = OverviewCache.loadWidgetSummary().map {
            $0.display(stale: !CareRules.isFresh($0.updatedAt, now: date))
        }
        return CareWidgetEntry(date: date, summary: summary)
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<CareWidgetEntry>) -> Void) {
        let entry = currentEntry(at: Date())
        var entries = [entry]
        if let summary = entry.summary, summary.tone != .stale {
            let expires = summary.updatedAt.addingTimeInterval(CareRules.readingFreshSeconds)
            if expires > entry.date {
                entries.append(CareWidgetEntry(date: expires, summary: summary.display(stale: true)))
            }
        }
        completion(Timeline(entries: entries, policy: entries.count > 1 ? .atEnd : .never))
    }
}

@available(iOS 16.2, *)
struct TaneCareHomeWidget: Widget {
    let kind = "TaneCareHomeWidget"

    var body: some WidgetConfiguration {
        StaticConfiguration(kind: kind, provider: CareWidgetProvider()) { entry in
            if #available(iOS 17.0, *) {
                CareHomeWidgetView(summary: entry.summary)
                    .containerBackground(for: .widget) { Color(.systemBackground) }
                    .widgetURL(entry.summary?.deepLinkURL)
            } else {
                CareHomeWidgetView(summary: entry.summary).widgetURL(entry.summary?.deepLinkURL)
            }
        }
        .configurationDisplayName("Kondisi Kebun Tane")
        .description("Pantau kelembapan dan pot paling butuh perhatian langsung dari Layar Utama.")
        .supportedFamilies([.systemSmall, .systemMedium])
    }
}

private struct CareHomeWidgetView: View {
    @Environment(\.colorScheme) private var scheme
    let summary: DynamicIslandSummary?

    private var bg: Color { scheme == .dark ? Color(red: 0.10, green: 0.11, blue: 0.10) : Color(red: 0.96, green: 0.97, blue: 0.95) }
    private var ink: Color { scheme == .dark ? Color(red: 0.93, green: 0.93, blue: 0.93) : Color(red: 0.09, green: 0.13, blue: 0.11) }
    private var secondary: Color { scheme == .dark ? Color(red: 0.69, green: 0.71, blue: 0.68) : Color(red: 0.33, green: 0.38, blue: 0.35) }
    private var tint: Color { scheme == .dark ? Color(red: 0.71, green: 0.77, blue: 0.64) : Color(red: 0.18, green: 0.35, blue: 0.24) }

    var body: some View {
        ZStack(alignment: .topLeading) {
            bg.ignoresSafeArea()
            if let summary {
                VStack(alignment: .leading, spacing: 6) {
                    HStack {
                        Text("Tane")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(tint)
                        Spacer()
                        Text(summary.statusShort)
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundStyle(tint)
                    }
                    Spacer(minLength: 2)
                    Text(summary.compactValue)
                        .font(.system(size: 32, weight: .semibold).monospacedDigit())
                        .foregroundStyle(ink)
                    Text(summary.potName)
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(ink)
                        .lineLimit(1)
                    Text(summary.statusSentence)
                        .font(.system(size: 11))
                        .foregroundStyle(secondary)
                        .lineLimit(2)
                }
                .padding(14)
            } else {
                VStack(alignment: .leading, spacing: 6) {
                    Text("Tane").font(.system(size: 13, weight: .semibold)).foregroundStyle(tint)
                    Spacer()
                    Text("Buka Tane untuk sinkronkan kebunmu.")
                        .font(.system(size: 12))
                        .foregroundStyle(secondary)
                }
                .padding(14)
            }
        }
    }
}

// MARK: - Dynamic Island & Lock Screen Live Activity

/// Native Dynamic Island & Lock Screen Live Activity for iPhone 14 Pro / 15 / 15 Pro / 16 / 16 Pro / 17+.
/// Follows Apple HIG (`live-activities.md`):
/// - Compact leading & trailing snug to the TrueDepth pill, unified accent tint, concise text fitting limited width.
/// - Minimal badge fits cleanly inside a 28pt circular pill.
/// - Expanded region wraps closely around the TrueDepth camera; `.keylineTint` and numbers that roll when they change.
/// - Lock Screen & StandBy respect 14pt margins and deep-link directly to `tane://pot/<id>`.
@available(iOS 16.2, *)
struct TanePlantLiveActivity: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: TanePlantActivityAttributes.self) { context in
            LockScreenPlantView(summary: context.state.summary.display(stale: context.isStale))
                .activityBackgroundTint(lockScreenBackground(for: context.isStale ? .stale : context.state.summary.tone))
                .activitySystemActionForegroundColor(Color(red: 0.93, green: 0.94, blue: 0.91))
                .widgetURL(context.state.summary.deepLinkURL)
        } dynamicIsland: { context in
            let summary = context.state.summary.display(stale: context.isStale)
            let accent = islandAccent(for: summary.tone)

            return DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    HStack(spacing: 6) {
                        Image(systemName: symbol(for: summary.tone))
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundStyle(accent)
                        VStack(alignment: .leading, spacing: 1) {
                            Text(summary.potName)
                                .font(.system(size: 14, weight: .semibold))
                                .lineLimit(1)
                            Text(summary.cropName)
                                .font(.system(size: 11))
                                .foregroundStyle(.secondary)
                                .lineLimit(1)
                        }
                    }
                    .padding(.leading, 4)
                }

                DynamicIslandExpandedRegion(.trailing) {
                    VStack(alignment: .trailing, spacing: 1) {
                        Text(summary.compactValue)
                            .font(.system(size: 20, weight: .semibold).monospacedDigit())
                            .foregroundStyle(accent)
                            .contentTransition(.numericText())
                        Text(summary.statusShort)
                            .font(.system(size: 11, weight: .medium))
                            .foregroundStyle(.secondary)
                    }
                    .padding(.trailing, 4)
                }

                DynamicIslandExpandedRegion(.bottom) {
                    VStack(alignment: .leading, spacing: 8) {
                        Text(summary.statusSentence)
                            .font(.system(size: 13))
                            .foregroundStyle(.primary)
                            .lineLimit(2)

                        if let pct = summary.moisturePercent {
                            HStack(spacing: 8) {
                                GeometryReader { geo in
                                    ZStack(alignment: .leading) {
                                        Capsule()
                                            .fill(Color.white.opacity(0.16))
                                        Capsule()
                                            .fill(accent)
                                            .frame(width: geo.size.width * CGFloat(min(100, max(6, pct))) / 100.0)
                                    }
                                }
                                .frame(height: 8)

                                Text("Tane")
                                    .font(.system(size: 11, weight: .semibold))
                                    .foregroundStyle(.secondary)
                            }
                        }
                    }
                    .padding(.horizontal, 6)
                    .padding(.top, 4)
                }
            } compactLeading: {
                Image(systemName: symbol(for: summary.tone))
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(accent)
            } compactTrailing: {
                Text(summary.compactValue)
                    .font(.system(size: 13, weight: .semibold).monospacedDigit())
                    .foregroundStyle(accent)
                    .contentTransition(.numericText())
                    .lineLimit(1)
                    .minimumScaleFactor(0.75)
            } minimal: {
                Image(systemName: symbol(for: summary.tone))
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(accent)
            }
            .keylineTint(accent)
            .widgetURL(summary.deepLinkURL)
        }
    }

    private func symbol(for tone: DynamicIslandTone) -> String {
        switch tone {
        case .dry: return "drop.triangle.fill"
        case .hot: return "thermometer.sun.fill"
        case .wet: return "drop.fill"
        case .batteryLow: return "battery.25"
        case .stale: return "wifi.exclamationmark"
        case .ok: return "leaf.fill"
        }
    }

    private func islandAccent(for tone: DynamicIslandTone) -> Color {
        switch tone {
        case .dry: return Color(red: 0.84, green: 0.69, blue: 0.48)
        case .hot: return Color(red: 0.85, green: 0.56, blue: 0.48)
        case .wet: return Color(red: 0.56, green: 0.70, blue: 0.75)
        case .batteryLow: return Color(red: 0.84, green: 0.74, blue: 0.51)
        case .stale: return Color(red: 0.69, green: 0.71, blue: 0.68)
        case .ok: return Color(red: 0.71, green: 0.77, blue: 0.64)
        }
    }

    private func lockScreenBackground(for tone: DynamicIslandTone) -> Color {
        switch tone {
        case .hot: return Color(red: 0.20, green: 0.13, blue: 0.11).opacity(0.92)
        default: return Color(red: 0.11, green: 0.14, blue: 0.12).opacity(0.92)
        }
    }
}

@available(iOS 16.2, *)
private struct LockScreenPlantView: View {
    let summary: DynamicIslandSummary

    var body: some View {
        HStack(spacing: 14) {
            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 6) {
                    Text(summary.potName)
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(.white)
                    Text("· \(summary.statusShort)")
                        .font(.system(size: 13, weight: .medium))
                        .foregroundStyle(Color(red: 0.76, green: 0.87, blue: 0.58))
                }
                Text(summary.statusSentence)
                    .font(.system(size: 13))
                    .foregroundStyle(.white.opacity(0.82))
                    .lineLimit(2)
            }
            Spacer(minLength: 8)
            Text(summary.compactValue)
                .font(.system(size: 28, weight: .semibold).monospacedDigit())
                .foregroundStyle(.white)
        }
        .padding(14)
    }
}
