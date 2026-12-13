import SwiftUI
import TaneCore

/// Interactive finger-scrubbable telemetry chart matching Android `Charts.kt` & `PotChart.kt`.
/// Breaks lines at invalid readings, untrusted clocks, and >1 hour gaps; never draws missing pH as zero.
public struct SensorChartView: View {
    @Environment(\.tanePalette) private var palette

    private let segments: [[SensorReading]]
    private let height: CGFloat
    let sensor: SensorKind
    let reference: MoistureReference?

    @State private var scrubbedReading: SensorReading?

    public init(readings: [SensorReading], sensor: SensorKind, reference: MoistureReference? = nil, height: CGFloat = 156) {
        self.segments = CareRules.chartSegments(readings: readings, sensor: sensor)
        self.height = height
        self.sensor = sensor
        self.reference = reference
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
        let allPoints = segments.flatMap { $0 }
        let cursor = scrubbedReading.flatMap { point in allPoints.first { $0.id == point.id && $0.sensor == sensor } }
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                if let active = cursor ?? allPoints.last, let val = active.value {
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

                    let point: (SensorReading) -> CGPoint = { reading in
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
                                let p = point(seg[0])
                                ctx.fill(Path(ellipseIn: CGRect(x: p.x - 3, y: p.y - 3, width: 6, height: 6)), with: .color(lineColor))
                                continue
                            }
                            var path = Path()
                            for (i, item) in seg.enumerated() {
                                let pt = point(item)
                                if i == 0 { path.move(to: pt) } else { path.addLine(to: pt) }
                            }
                            ctx.stroke(path, with: .color(lineColor), style: StrokeStyle(lineWidth: 2.5, lineCap: .round, lineJoin: .round))
                        }

                        // Active scrub reticle.
                        if let scrubbed = cursor {
                            let pt = point(scrubbed)
                            var vLine = Path()
                            vLine.move(to: CGPoint(x: pt.x, y: 0))
                            vLine.addLine(to: CGPoint(x: pt.x, y: size.height))
                            ctx.stroke(vLine, with: .color(palette.ink.opacity(0.3)), lineWidth: 1)
                            ctx.fill(Path(ellipseIn: CGRect(x: pt.x - 5.5, y: pt.y - 5.5, width: 11, height: 11)), with: .color(palette.cell))
                            ctx.stroke(Path(ellipseIn: CGRect(x: pt.x - 5.5, y: pt.y - 5.5, width: 11, height: 11)), with: .color(lineColor), lineWidth: 2.5)
                        }
                    }
                    .contentShape(Rectangle())
                    .simultaneousGesture(
                        DragGesture(minimumDistance: 10)
                            .onChanged { value in
                                guard abs(value.translation.width) > abs(value.translation.height) else { return }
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
                .frame(height: height)
                .accessibilityElement(children: .ignore)
                .accessibilityLabel("Grafik \(sensor.label)")
                .accessibilityValue(spokenValue(cursor ?? allPoints.last))
                .accessibilityAdjustableAction { direction in
                    let index = allPoints.firstIndex { $0.id == cursor?.id } ?? (allPoints.count - 1)
                    switch direction {
                    case .increment: scrubbedReading = allPoints[min(index + 1, allPoints.count - 1)]
                    case .decrement: scrubbedReading = allPoints[max(0, index - 1)]
                    @unknown default: break
                    }
                }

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
                    .frame(maxWidth: .infinity, minHeight: height, alignment: .center)
            }
        }
    }

    private func spokenValue(_ row: SensorReading?) -> String {
        guard let row, let value = row.value else { return "Belum ada bacaan" }
        return "\(value.formatted()) \(sensor.unit), \(row.at.formatted(date: .abbreviated, time: .shortened))"
    }
}

struct SensorHistoryCard: View {
    let readings: [SensorReading]
    let sensor: SensorKind
    let reference: MoistureReference?
    let days: Int
    let end: Date
    @State private var expanded = false
    @Environment(\.tanePalette) private var palette

    var body: some View {
        TaneCard {
            HStack {
                Text(sensor.label).font(TaneType.headline)
                Spacer()
                Button { expanded = true } label: {
                    Image(systemName: "arrow.up.left.and.arrow.down.right").frame(width: 44, height: 44)
                }.accessibilityLabel("Perbesar grafik \(sensor.label)")
            }
            SensorCapsuleChart(range: ActivityRange(readings: readings, sensor: sensor, days: days, end: end),
                               sensor: sensor, reference: reference, height: 120)
        }
        .sheet(isPresented: $expanded) {
            NavigationStack {
                ScrollView {
                    VStack(alignment: .leading, spacing: 16) {
                        SensorCapsuleChart(range: ActivityRange(readings: readings, sensor: sensor, days: days, end: end),
                                           sensor: sensor, reference: reference, height: 240)
                        let zone = ZoneDuration(readings: readings, sensor: sensor, reference: reference)
                        Text(days == 1 ? "Waktu 24 jam" : "Waktu \(days) hari").font(TaneType.headline)
                        Text(zone.caption).font(TaneType.subhead)
                        if zone.total > 0 {
                            if sensor != .temperature {
                                LabeledContent(sensor == .moisture ? "Kering" : "Di bawah acuan", value: duration(zone.low))
                            }
                            LabeledContent(sensor == .temperature ? "Di bawah batas panas" : "Pas", value: duration(zone.ok))
                            LabeledContent(sensor == .temperature ? "Panas" : (sensor == .moisture ? "Basah" : "Di atas acuan"), value: duration(zone.high))
                            Text("Jeda lebih dari satu jam dan bacaan tidak valid tidak ikut dihitung.")
                                .font(TaneType.footnote).foregroundStyle(palette.secondary)
                        }
                    }.padding(18)
                }
                .background(palette.canvas)
                .navigationTitle(sensor.label)
                .navigationBarTitleDisplayMode(.inline)
                .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Tutup") { expanded = false } } }
            }
        }
    }

    private func duration(_ seconds: TimeInterval) -> String {
        let minutes = Int(seconds / 60)
        return minutes < 60 ? "\(minutes) menit" : "\(minutes / 60) jam \(minutes % 60) menit"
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
