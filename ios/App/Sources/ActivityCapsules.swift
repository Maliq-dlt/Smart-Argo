import SwiftUI
import TaneCore

/// Use the same physical scale as the Android gauges. Clipping only affects geometry, never the readout.
struct ActivityInk {
    let sensor: SensorKind
    let reference: MoistureReference?
    let palette: TanePalette

    var band: ClosedRange<Double>? {
        guard let reference else { return nil }
        switch sensor {
        case .moisture: return reference.low...reference.wet
        case .temperature: return min(15, reference.hotC)...reference.hotC
        case .ph: return reference.ph
        }
    }

    func fraction(_ value: Double) -> Double {
        let range: ClosedRange<Double>
        switch sensor {
        case .moisture: range = 0...100
        case .temperature: range = 15...40
        case .ph: range = 4...9
        }
        return max(0, min(1, (value - range.lowerBound) / (range.upperBound - range.lowerBound)))
    }

    func color(_ value: Double) -> Color {
        guard let band else { return palette.tint }
        if sensor == .temperature { return value >= band.upperBound ? palette.dryInk : palette.tint }
        if value < band.lowerBound { return palette.dryInk }
        if value > band.upperBound || (sensor == .moisture && value == band.upperBound) { return palette.wetInk }
        return palette.tint
    }

    func label(_ value: Double) -> String {
        let number = value.formatted(.number.precision(.fractionLength(sensor == .moisture ? 0 : 1)))
        return sensor == .ph ? "pH \(number)" : "\(number)\(sensor.unit)"
    }
}

struct SensorCapsuleChart: View {
    let range: ActivityRange
    let sensor: SensorKind
    let reference: MoistureReference?
    let height: CGFloat
    @Environment(\.tanePalette) private var palette
    @State private var selected: Int?

    private var ink: ActivityInk { ActivityInk(sensor: sensor, reference: reference, palette: palette) }

    private func description(_ index: Int) -> String {
        let start = range.start.addingTimeInterval(Double(index) * range.width)
        let date = start.formatted(date: .abbreviated, time: range.width >= 86400 ? .omitted : .shortened)
        guard let bin = range.bins[index] else { return "\(date) · Tidak ada bacaan" }
        let values = bin.low == bin.high ? ink.label(bin.low) : "\(ink.label(bin.low)) – \(ink.label(bin.high))"
        return "\(date) · \(values)"
    }

    var body: some View {
        if let latest = range.bins.lastIndex(where: { $0 != nil }) {
            let index = selected ?? latest
            let style = ink
            VStack(alignment: .leading, spacing: 8) {
                Text(description(index)).font(TaneType.subhead.monospacedDigit())
                    .foregroundStyle(palette.ink).accessibilityHidden(true)
                GeometryReader { geo in
                    Canvas { ctx, size in
                        let step = size.width / CGFloat(range.bins.count)
                        let width = min(7, step * 0.62)
                        func y(_ v: Double) -> CGFloat {
                            5 + (size.height - 10) * (1 - style.fraction(v))
                        }
                        if let band = style.band {
                            let rect = CGRect(x: 0, y: y(band.upperBound), width: size.width,
                                              height: y(band.lowerBound) - y(band.upperBound))
                            ctx.fill(Path(roundedRect: rect, cornerRadius: 5), with: .color(palette.band))
                        }
                        for i in range.bins.indices {
                            let x = (CGFloat(i) + 0.5) * step
                            if selected == i {
                                let guide = CGRect(x: x, y: 0, width: 1, height: size.height)
                                ctx.fill(Path(guide), with: .color(palette.ink.opacity(0.45)))
                            }
                            guard let bin = range.bins[i] else { continue }
                            let rect = CGRect(x: x - width / 2, y: y(bin.high) - width / 2,
                                              width: width, height: y(bin.low) - y(bin.high) + width)
                            let alpha = selected == nil || selected == i ? 1.0 : 0.48
                            let path = Path(roundedRect: rect, cornerRadius: width / 2)
                            ctx.fill(path, with: .color(style.color(bin.mean).opacity(alpha)))
                            let tint = Gradient(colors: [palette.water.opacity(0.16 * alpha), .clear, palette.soilDry.opacity(0.18 * alpha)])
                            ctx.fill(path, with: .linearGradient(tint, startPoint: .zero, endPoint: CGPoint(x: 0, y: size.height)))
                        }
                    }
                    .contentShape(Rectangle())
                    .simultaneousGesture(DragGesture(minimumDistance: 8).onChanged { drag in
                        guard abs(drag.translation.width) > abs(drag.translation.height) else { return }
                        let slot = Int(drag.location.x / max(1, geo.size.width) * CGFloat(range.bins.count))
                        let next = min(range.bins.count - 1, max(0, slot))
                        if selected != next { selected = next; TaneHaptics.tick() }
                    }.onEnded { _ in selected = nil })
                }
                .frame(height: height)
                .accessibilityElement(children: .ignore)
                .accessibilityLabel("Rentang \(sensor.label)")
                .accessibilityValue(description(index))
                .accessibilityAdjustableAction { direction in
                    switch direction {
                    case .increment: selected = min(range.bins.count - 1, index + 1)
                    case .decrement: selected = max(0, index - 1)
                    @unknown default: break
                    }
                }
                let interval = range.width == 1800 ? "30 menit" : range.width == 14400 ? "4 jam" : "24 jam"
                Text("Rentang tiap \(interval) · Geser untuk membaca. Celah berarti tidak ada data.")
                    .font(TaneType.caption).foregroundStyle(palette.secondary)
            }
        } else {
            Text("Belum ada bacaan valid pada rentang ini.").font(TaneType.footnote).foregroundStyle(palette.secondary)
        }
    }
}
