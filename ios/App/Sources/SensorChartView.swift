import SwiftUI
import TaneCore

/// Interactive finger-scrubbable telemetry chart matching Android `Charts.kt` & `PotChart.kt`.
/// Breaks lines at invalid readings, untrusted clocks, and >1 hour gaps; never draws missing pH as zero.
public struct SensorChartView: View {
    @Environment(\.tanePalette) private var palette

    let readings: [SensorReading]
    let sensor: SensorKind
    let reference: MoistureReference?

    @State private var scrubbedReading: SensorReading?

    public init(readings: [SensorReading], sensor: SensorKind, reference: MoistureReference? = nil) {
        self.readings = readings
        self.sensor = sensor
        self.reference = reference
    }

    private var segments: [[SensorReading]] {
        CareRules.chartSegments(readings: readings, sensor: sensor)
    }

    private var allPoints: [SensorReading] {
        segments.flatMap { $0 }
    }

    private var bandRange: ClosedRange<Double>? {
        guard let ref = reference else { return nil }
        switch sensor {
        case .moisture: return ref.low...ref.wet
        case .temperature: return 18.0...ref.hotC
        case .ph: return ref.ph
        }
    }

    private var lineColor: Color {
        switch sensor {
        case .moisture: return palette.water
        case .temperature: return palette.dryInk
        case .ph: return palette.tint
        }
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                if let active = scrubbedReading ?? allPoints.last, let val = active.value {
                    HStack(alignment: .firstTextBaseline, spacing: 4) {
                        Text(String(format: sensor == .ph ? "%.2f" : "%.1f", val))
                            .font(TaneType.title2.monospacedDigit())
                            .foregroundStyle(palette.ink)
                        Text(sensor.unit)
                            .font(TaneType.subhead)
                            .foregroundStyle(palette.secondary)
                    }
                    Spacer()
                    Text(active.at.formatted(date: .abbreviated, time: .shortened))
                        .font(TaneType.footnote)
                        .foregroundStyle(palette.secondary)
                } else {
                    Text("Belum ada titik bacaan \(sensor.label.lowercased())")
                        .font(TaneType.subhead)
                        .foregroundStyle(palette.secondary)
                }
            }

            if allPoints.count >= 2 {
                GeometryReader { geo in
                    let minT = allPoints.first!.at.timeIntervalSince1970
                    let maxT = max(minT + 60, allPoints.last!.at.timeIntervalSince1970)
                    let rawVals = allPoints.compactMap(\.value)
                    let bandMin = bandRange?.lowerBound
                    let bandMax = bandRange?.upperBound
                    let loVal = min(rawVals.min() ?? 0, bandMin ?? .infinity)
                    let hiVal = max(rawVals.max() ?? 100, bandMax ?? -.infinity)
                    let pad = max(2.0, (hiVal - loVal) * 0.14)
                    let yMin = max(sensor.validRange.lowerBound, loVal - pad)
                    let yMax = min(sensor.validRange.upperBound, hiVal + pad)
                    let ySpan = max(1.0, yMax - yMin)

                    func point(for reading: SensorReading) -> CGPoint {
                        let x = CGFloat((reading.at.timeIntervalSince1970 - minT) / (maxT - minT)) * geo.size.width
                        let y = geo.size.height - CGFloat(((reading.value ?? yMin) - yMin) / ySpan) * geo.size.height
                        return CGPoint(x: x, y: y)
                    }

                    Canvas { ctx, size in
                        // Reference safe band shading (only when known/curated or live care_band).
                        if let band = bandRange {
                            let topY = size.height - CGFloat((band.upperBound - yMin) / ySpan) * size.height
                            let botY = size.height - CGFloat((band.lowerBound - yMin) / ySpan) * size.height
                            let rect = CGRect(x: 0, y: max(0, topY), width: size.width, height: max(0, botY - topY))
                            ctx.fill(Path(rect), with: .color(palette.band))
                        }

                        // Subtle horizontal guide lines.
                        for frac in [0.25, 0.5, 0.75] {
                            let gy = size.height * CGFloat(frac)
                            var guide = Path()
                            guide.move(to: CGPoint(x: 0, y: gy))
                            guide.addLine(to: CGPoint(x: size.width, y: gy))
                            ctx.stroke(guide, with: .color(palette.separator.opacity(0.35)), style: StrokeStyle(lineWidth: 0.5, dash: [4, 4]))
                        }

                        // Discontinuous telemetry segments.
                        for seg in segments where !seg.isEmpty {
                            if seg.count == 1 {
                                let p = point(for: seg[0])
                                ctx.fill(Path(ellipseIn: CGRect(x: p.x - 3, y: p.y - 3, width: 6, height: 6)), with: .color(lineColor))
                                continue
                            }
                            var path = Path()
                            for (i, item) in seg.enumerated() {
                                let pt = point(for: item)
                                if i == 0 { path.move(to: pt) } else { path.addLine(to: pt) }
                            }
                            ctx.stroke(path, with: .color(lineColor), style: StrokeStyle(lineWidth: 2.5, lineCap: .round, lineJoin: .round))
                        }

                        // Active scrub reticle.
                        if let scrubbed = scrubbedReading {
                            let pt = point(for: scrubbed)
                            var vLine = Path()
                            vLine.move(to: CGPoint(x: pt.x, y: 0))
                            vLine.addLine(to: CGPoint(x: pt.x, y: size.height))
                            ctx.stroke(vLine, with: .color(palette.ink.opacity(0.3)), lineWidth: 1)
                            ctx.fill(Path(ellipseIn: CGRect(x: pt.x - 5.5, y: pt.y - 5.5, width: 11, height: 11)), with: .color(palette.cell))
                            ctx.stroke(Path(ellipseIn: CGRect(x: pt.x - 5.5, y: pt.y - 5.5, width: 11, height: 11)), with: .color(lineColor), lineWidth: 2.5)
                        }
                    }
                    .contentShape(Rectangle())
                    .gesture(
                        DragGesture(minimumDistance: 0)
                            .onChanged { value in
                                let fraction = min(1, max(0, Double(value.location.x / max(geo.size.width, 1))))
                                let targetTime = minT + fraction * (maxT - minT)
                                if let nearest = allPoints.min(by: { abs($0.at.timeIntervalSince1970 - targetTime) < abs($1.at.timeIntervalSince1970 - targetTime) }) {
                                    if scrubbedReading?.id != nearest.id {
                                        TaneHaptics.tick()
                                        scrubbedReading = nearest
                                    }
                                }
                            }
                            .onEnded { _ in
                                scrubbedReading = nil
                            }
                    )
                }
                .frame(height: 156)

                HStack {
                    Text(allPoints.first!.at.formatted(date: .abbreviated, time: .omitted))
                    Spacer()
                    Text("Geser jari untuk menelusuri titik")
                    Spacer()
                    Text(allPoints.last!.at.formatted(date: .abbreviated, time: .omitted))
                }
                .font(TaneType.caption)
                .foregroundStyle(palette.tertiary)
            } else {
                Text("Grafik muncul setelah minimal dua bacaan valid.")
                    .font(TaneType.footnote)
                    .foregroundStyle(palette.secondary)
                    .frame(maxWidth: .infinity, minHeight: 88, alignment: .center)
            }
        }
    }
}

/// Compact 24-bar sparkline displayed inside the Focus Pot card on Hari ini.
public struct FocusSparklineBars: View {
    @Environment(\.tanePalette) private var palette
    let trace: DayTrace
    let tint: Color

    public init(trace: DayTrace, tint: Color) {
        self.trace = trace
        self.tint = tint
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .bottom, spacing: 3) {
                ForEach(Array(trace.values.enumerated()), id: \.offset) { _, val in
                    let h = val.map { max(4, min(32, CGFloat($0 / 100.0) * 32)) } ?? 4
                    Capsule()
                        .fill(val == nil ? palette.fill : tint.opacity(0.75))
                        .frame(maxWidth: .infinity)
                        .frame(height: h)
                }
            }
            .frame(height: 34, alignment: .bottom)

            Text(trace.fullDay ? "Tren 24 jam terakhir" : "Tren bacaan terbaru")
                .font(TaneType.caption)
                .foregroundStyle(palette.tertiary)
        }
    }
}
