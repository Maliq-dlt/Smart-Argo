import SwiftUI
import TaneCore

/// Android Charts.kt: a reading holds only up to the next trusted point in the same stroke.
struct ZoneDuration {
    let sensor: SensorKind
    let hasReference: Bool
    private(set) var low: TimeInterval = 0
    private(set) var ok: TimeInterval = 0
    private(set) var high: TimeInterval = 0
    var total: TimeInterval { low + ok + high }
    var share: Double? { total > 0 ? ok / total : nil }

    init(readings: [SensorReading], sensor: SensorKind, reference: MoistureReference?) {
        self.sensor = sensor
        hasReference = reference != nil && (sensor != .ph || reference?.ph != nil)
        guard hasReference, let reference else { return }
        for segment in CareRules.chartSegments(readings: readings, sensor: sensor) {
            for (a, b) in zip(segment, segment.dropFirst()) {
                guard let value = a.value else { continue }
                let seconds = b.at.timeIntervalSince(a.at)
                switch sensor {
                case .moisture:
                    if value < reference.low { low += seconds }
                    else if value >= reference.wet { high += seconds }
                    else { ok += seconds }
                case .temperature:
                    if value >= reference.hotC { high += seconds } else { ok += seconds }
                case .ph:
                    guard let ph = reference.ph else { continue }
                    if value < ph.lowerBound { low += seconds }
                    else if value > ph.upperBound { high += seconds }
                    else { ok += seconds }
                }
            }
        }
    }

    var caption: String {
        guard hasReference else { return "Belum ada acuan" }
        guard let share else { return "Belum cukup bacaan" }
        return "\(Int((share * 100).rounded()))% waktu pas"
    }
}

struct SensorSummary: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.dynamicTypeSize) private var textSize
    let readings: [SensorReading]
    let reference: MoistureReference?
    let overview: UnitOverview?
    let demo: Bool
    let days: Int
    @Binding var selection: SensorKind
    let ask: () -> Void

    var body: some View {
        let zones = SensorKind.allCases.map { ZoneDuration(readings: readings, sensor: $0, reference: reference) }
        TaneCard(padding: 14) {
            HStack {
                Text(days == 1 ? "Kondisi 24 jam" : "Kondisi \(days) hari").font(TaneType.headline)
                Spacer()
                Button(action: ask) {
                    RitsuView(face: .happy, lookX: 0.4, interactive: false)
                        .frame(width: 44).allowsHitTesting(false)
                }.buttonStyle(FluidPressButtonStyle()).accessibilityLabel("Tanya Ritsu")
            }
            let layout = textSize.isAccessibilitySize ? AnyLayout(VStackLayout(spacing: 12)) : AnyLayout(HStackLayout(spacing: 12))
            layout {
                rings(zones).frame(width: textSize.isAccessibilitySize ? 152 : 108)
                VStack(spacing: 3) {
                    ForEach(zones, id: \.sensor) { zone in
                        Button { select(zone.sensor) } label: {
                            HStack(spacing: 7) {
                                Circle().fill(color(zone.sensor)).frame(width: 8, height: 8)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(zone.sensor.label).font(TaneType.subhead.weight(.medium))
                                    Text(zone.caption).font(TaneType.caption).foregroundStyle(palette.secondary)
                                }.fixedSize(horizontal: false, vertical: true)
                                Spacer(minLength: 0)
                                Text(current(zone.sensor)).font(TaneType.footnote.monospacedDigit())
                            }
                            .padding(6).frame(maxWidth: .infinity, minHeight: 44)
                            .background(selection == zone.sensor ? palette.fill : Color.clear, in: RoundedRectangle(cornerRadius: 12))
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(FluidPressButtonStyle())
                        .accessibilityAddTraits(selection == zone.sensor ? .isSelected : [])
                    }
                }
            }
        }
    }

    private func rings(_ zones: [ZoneDuration]) -> some View {
        GeometryReader { geo in
            let radius = geo.size.width / 2
            let step = radius / 4
            ZStack {
                ForEach(zones.indices, id: \.self) { i in
                    let zone = zones[i]
                    let width = step * (selection == zone.sensor ? 0.82 : 0.62)
                    ZStack {
                        Circle().stroke(palette.fill, lineWidth: width)
                        if let share = zone.share, share > 0 {
                            Circle().trim(from: 0, to: CGFloat(share))
                                .stroke(color(zone.sensor), style: StrokeStyle(lineWidth: width, lineCap: .round))
                                .rotationEffect(.degrees(-90))
                        }
                    }.padding((CGFloat(i) + 0.5) * step)
                }
            }
            .contentShape(Circle())
            .gesture(SpatialTapGesture().onEnded { value in
                let distance = hypot(value.location.x - radius, value.location.y - radius)
                guard step > 0, distance <= radius else { return }
                let index = Int((radius - distance) / step)
                if zones.indices.contains(index) { select(zones[index].sensor) }
            })
        }.aspectRatio(1, contentMode: .fit).accessibilityHidden(true)
    }

    private func select(_ sensor: SensorKind) {
        guard selection != sensor else { return }
        TaneHaptics.tick()
        selection = sensor
    }

    private func current(_ sensor: SensorKind) -> String {
        guard let row = overview?.reading(for: sensor), row.synced, row.quality == "ok",
              let value = row.value, sensor.validRange.contains(value), demo || CareRules.isFresh(row.at) else { return "—" }
        return String(format: sensor == .ph ? "%.2f" : "%.1f", value) + (sensor == .ph ? "" : sensor.unit)
    }

    private func color(_ sensor: SensorKind) -> Color {
        switch sensor {
        case .moisture: return palette.water
        case .temperature: return palette.sun
        case .ph: return palette.leaf
        }
    }
}
