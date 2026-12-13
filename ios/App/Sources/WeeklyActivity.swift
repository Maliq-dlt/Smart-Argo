import SwiftUI
import TaneCore
import UniformTypeIdentifiers
import CoreTransferable

/// One grid for the two views. The user can always choose a date without manipulating the chart.
struct WeeklyRhythm: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.taneStill) private var still
    @State private var raised = true
    @State private var elapsed = 0.0
    @State private var yaw = -0.42
    @State private var picked: Int?
    @State private var focusDay: Int?
    @GestureState private var turning = 0.0

    let week: ActivityWeek
    let sensor: SensorKind
    let reference: MoistureReference?

    init(readings: [SensorReading], sensor: SensorKind, reference: MoistureReference?, end: Date) {
        self.sensor = sensor
        self.reference = reference
        week = ActivityWeek(readings: readings, sensor: sensor, end: end)
    }

    private var ink: ActivityInk { ActivityInk(sensor: sensor, reference: reference, palette: palette) }

    private func bounded(_ value: Double) -> Double { min(0.5, max(-0.9, value)) }

    private var readout: String {
        if let picked, week.cells.indices.contains(picked) {
            let date = week.days[picked / 24].formatted(.dateTime.weekday(.wide))
            let value = week.cells[picked].map { ink.label($0.mean) } ?? "Tidak ada bacaan"
            return "\(date), \(String(format: "%02d.00", picked % 24)) · \(value)"
        }
        if let focusDay {
            guard let day = week.summary(day: focusDay) else { return "Tidak ada bacaan pada hari ini." }
            return "\(day.count) bacaan · rata-rata \(ink.label(day.mean))"
        }
        return summary
    }

    private var summary: String {
        let means = week.hourlyMeans.compactMap { $0 }
        guard let low = means.min(), let high = means.max() else { return "Belum ada bacaan selama tujuh hari ini." }
        if sensor == .ph { return "Rata-rata \(ink.label(means.reduce(0, +) / Double(means.count)))" }
        let hour = week.hourlyMeans.firstIndex(of: sensor == .temperature ? high : low) ?? 0
        let condition = sensor == .temperature ? "hangat" : "kering"
        return "Tanah paling \(condition) sekitar pukul \(String(format: "%02d.00", hour))"
    }

    private func choose(_ index: Int?) {
        if picked != index { TaneHaptics.tick() }
        picked = index
        focusDay = index.map { $0 / 24 }
    }

    var body: some View {
        TaneCard {
            Text("Ritme tujuh hari · \(sensor.label)").font(TaneType.headline)
            if let latest = week.cells.lastIndex(where: { $0 != nil }) {
                Picker("Tampilan ritme", selection: $raised) {
                    Text("Datar").tag(false)
                    Text("Timbul").tag(true)
                }
                .pickerStyle(.segmented)
                .onChange(of: raised) { _ in TaneHaptics.tick() }
                ZStack(alignment: .leading) {
                    Text(summary).hidden().accessibilityHidden(true)
                    Text(readout)
                }
                .font(TaneType.subhead.monospacedDigit())
                .fixedSize(horizontal: false, vertical: true)
                chart(latest: latest)
                    .onAppear {
                        if still { elapsed = 1.248 }
                        else { withAnimation(.linear(duration: 1.248)) { elapsed = 1.248 } }
                    }
                    .onChange(of: still) { if $0 { TaneMotion.instant { elapsed = 1.248 } } }
                if !raised {
                    HStack(spacing: 0) {
                        ForEach([0, 6, 12, 18], id: \.self) { hour in
                            Text(String(format: "%02d", hour))
                                .frame(maxWidth: .infinity, alignment: .leading)
                        }
                    }.padding(.leading, 36).font(.caption2).foregroundStyle(palette.secondary)
                        .accessibilityHidden(true)
                }
                HStack {
                    Text("Rata-rata harian")
                    Spacer()
                    Picker("Hari", selection: Binding<Int?>(get: { focusDay }, set: { day in
                        picked = nil
                        focusDay = day
                    })) {
                        Text("Semua hari").tag(nil as Int?)
                        ForEach(week.days.indices, id: \.self) { index in
                            Text(week.days[index].formatted(date: .abbreviated, time: .omitted)).tag(Optional(index))
                        }
                    }
                    .labelsHidden()
                }
                Text(raised ? "Hari terbaru di depan. Geser untuk memutar, ketuk untuk membaca."
                            : "Geser untuk membaca per jam. Petak pucat tanpa warna berarti tidak ada bacaan.")
                    .foregroundStyle(palette.secondary)
            } else {
                Text(readout).foregroundStyle(palette.secondary)
            }
        }.font(TaneType.footnote)
    }

    private func chart(latest: Int) -> some View {
        let style = ink
        let levels = week.cells.map { $0.map { max(0.06, style.fraction($0.mean)) } ?? 0 }
        let colors = week.cells.map { bin in
            bin.map { style.color($0.mean).opacity(0.35 + style.fraction($0.mean) * 0.65) } ?? palette.fill
        }
        let selected = picked ?? focusDay.map { $0 * 24 } ?? latest
        return GeometryReader { proxy in
            let scene = RhythmProjection(size: proxy.size, lift: raised ? 1 : 0, yaw: bounded(yaw + turning))
            RhythmSurface(lift: scene.lift, yaw: bounded(yaw + turning), elapsed: still ? 1.248 : elapsed, heights: levels, colors: colors,
                          picked: picked, focusDay: focusDay, palette: palette)
                .animation(still ? nil : .easeInOut(duration: 0.7), value: raised)
                .contentShape(Rectangle())
                .simultaneousGesture(SpatialTapGesture().onEnded { tap in
                    let index = scene.nearest(to: tap.location, heights: levels)
                    choose(index == picked ? nil : index)
                })
                .simultaneousGesture(DragGesture(minimumDistance: 10)
                    .updating($turning) { drag, turn, _ in
                        guard raised, abs(drag.translation.width) > abs(drag.translation.height) else { return }
                        turn = Double(drag.translation.width / max(1, proxy.size.width)) * 2
                    }
                    .onChanged { drag in
                        guard !raised, abs(drag.translation.width) > abs(drag.translation.height) else { return }
                        if let i = scene.nearest(to: drag.location, heights: levels), i != picked { choose(i) }
                    }
                    .onEnded { drag in
                        guard raised, abs(drag.translation.width) > abs(drag.translation.height) else { return }
                        let width = max(1, proxy.size.width)
                        let delta = drag.translation.width
                        yaw = bounded(yaw + Double(delta / width) * 2)
                        if !still {
                            let coast = Double((drag.predictedEndTranslation.width - delta) / width)
                            withAnimation(.easeOut(duration: 0.28)) { yaw = bounded(yaw + min(0.2, max(-0.2, coast))) }
                        }
                    })
        }
        .frame(height: 202)
        .overlay(alignment: .leading) {
            VStack(spacing: 0) {
                ForEach(week.days, id: \.self) { day in
                    Text(day.formatted(.dateTime.weekday(.abbreviated)))
                        .font(.caption2).lineLimit(1).minimumScaleFactor(0.7)
                        .frame(width: 34, alignment: .leading).frame(maxHeight: .infinity)
                }
            }
            .offset(x: -36).opacity(raised ? 0 : 1).allowsHitTesting(false)
        }
        .padding(.leading, raised ? 0 : 36)
        .animation(still ? nil : .easeInOut(duration: 0.7), value: raised)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Ritme tujuh hari \(sensor.label)")
        .accessibilityValue(readout)
        .accessibilityAdjustableAction { direction in
            switch direction {
            case .increment: choose(min(week.cells.count - 1, selected + 1))
            case .decrement: choose(max(0, selected - 1))
            @unknown default: break
            }
        }
    }
}

/// Draw the far cells first. Each roof and its two visible sides share the exact touch projection.
private nonisolated struct RhythmSurface: View, Animatable {
    var lift: Double
    var yaw: Double
    var elapsed: Double
    let heights: [Double]
    let colors: [Color]
    let picked: Int?
    let focusDay: Int?
    let palette: TanePalette

    var animatableData: AnimatablePair<AnimatablePair<Double, Double>, Double> {
        get { AnimatablePair(AnimatablePair(lift, yaw), elapsed) }
        set {
            lift = newValue.first.first
            yaw = newValue.first.second
            elapsed = newValue.second
        }
    }

    var body: some View {
        Canvas { ctx, size in
            let scene = RhythmProjection(size: size, lift: lift, yaw: yaw)
            for row in 0..<(heights.count / 24) {
                for step in 0..<24 {
                    let index = row * 24 + (yaw > 0 ? step : 23 - step)
                    draw(index, in: &ctx, scene: scene)
                }
            }
        }
    }

    private func draw(_ index: Int, in ctx: inout GraphicsContext, scene: RhythmProjection) {
        let active = picked.map { $0 == index } ?? (focusDay == index / 24)
        let f = SurfaceMotion.cellReveal(index: index, elapsed: elapsed)
        guard f > 0 else { return }
        let level = heights[index] * f
        let color = colors[index].opacity(f)
        func point(_ x: Double, _ z: Double, _ y: Double) -> CGPoint {
            scene.point(index: index, x: x, z: z, level: y)
        }
        func quad(_ a: CGPoint, _ b: CGPoint, _ c: CGPoint, _ d: CGPoint) -> Path {
            var path = Path()
            path.move(to: a)
            path.addLine(to: b)
            path.addLine(to: c)
            path.addLine(to: d)
            path.closeSubpath()
            return path
        }
        func paint(_ path: Path, shade: Double) {
            ctx.fill(path, with: .color(palette.cell))
            ctx.fill(path, with: .color(color))
            if shade > 0 { ctx.fill(path, with: .color(.black.opacity(shade))) }
            if focusDay != nil && !active { ctx.fill(path, with: .color(palette.cell.opacity(0.5))) }
        }
        let backLeft = point(0.08, 0.10, level)
        let backRight = point(0.92, 0.10, level)
        let frontLeft = point(0.08, 0.90, level)
        let frontRight = point(0.92, 0.90, level)
        if lift > 0, level > 0 {
            let x = yaw > 0 ? 0.92 : 0.08
            paint(quad(point(x, 0.1, level), point(x, 0.9, level),
                       point(x, 0.9, 0), point(x, 0.1, 0)), shade: 0.26)
            paint(quad(frontLeft, frontRight, point(0.92, 0.90, 0), point(0.08, 0.90, 0)), shade: 0.14)
        }
        let roof = quad(backLeft, backRight, frontRight, frontLeft)
        paint(roof, shade: 0)
        if active { ctx.stroke(roof, with: .color(palette.ink), lineWidth: 1.4) }
    }
}

struct WeekReport {
    let now: Date
    let current: [SensorReading]
    let previous: [SensorReading]

    init(readings: [SensorReading], now: Date) {
        self.now = now
        let boundary = now.addingTimeInterval(-7 * 86400)
        let start = boundary.addingTimeInterval(-7 * 86400)
        let usable = readings.filter { sample in
            guard sample.synced, sample.quality == "ok", let value = sample.value else { return false }
            return value.isFinite && sample.sensor.validRange.contains(value)
        }
        current = usable.filter { $0.at >= boundary && $0.at < now }
        previous = usable.filter { $0.at >= start && $0.at < boundary }
    }

    static func average(_ samples: [SensorReading]) -> Double? {
        let values = samples.compactMap(\.value)
        return values.isEmpty ? nil : values.reduce(0, +) / Double(values.count)
    }

    static func format(_ value: Double?) -> String {
        value.map { String(format: "%.1f", $0) } ?? "—"
    }

    var csv: Data {
        var text = "waktu_utc,sensor,nilai,satuan\r\n"
        for sample in current.sorted(by: { $0.at < $1.at }) {
            guard let value = sample.value else { continue }
            text += "\(TaneDates.isoString(sample.at)),\(sample.sensor.rawValue),\(value),\(sample.sensor.unit)\r\n"
        }
        return Data(text.utf8)
    }
}

private struct SensorCSV: Transferable {
    let data: Data
    static var transferRepresentation: some TransferRepresentation {
        DataRepresentation(exportedContentType: .commaSeparatedText) { file in file.data }
            .suggestedFileName("Tane-7-hari.csv")
    }
}

struct WeekReportView: View {
    @ObservedObject var model: TaneAppModel
    let unitID: String
    @State private var report: WeekReport?
    @State private var loading = false
    @State private var failed = false
    @Environment(\.tanePalette) private var palette

    var body: some View {
        TaneCard {
            Text("Minggu ini dan minggu lalu").font(TaneType.headline)
            if let report {
                ForEach(SensorKind.allCases, id: \.self) { sensor in
                    let thisWeek = WeekReport.average(report.current.filter { $0.sensor == sensor })
                    let lastWeek = WeekReport.average(report.previous.filter { $0.sensor == sensor })
                    LabeledContent(sensor.label, value: "\(WeekReport.format(thisWeek)) / \(WeekReport.format(lastWeek)) \(sensor.unit)")
                }
                Text("Rata-rata bacaan valid · \(report.now.formatted(date: .abbreviated, time: .shortened))")
                    .foregroundStyle(palette.secondary)
                if !report.current.isEmpty {
                    ShareLink(item: SensorCSV(data: report.csv), preview: SharePreview("Bacaan valid 7 hari")) {
                        Label("Simpan atau bagikan CSV 7 hari", systemImage: "square.and.arrow.up")
                    }
                }
            }
            if failed { Text("Riwayat dua minggu belum bisa dimuat.").foregroundStyle(palette.warn) }
            Button(loading ? "Memuat…" : "Bandingkan 7 hari") {
                guard let backend = model.backend, let owner = model.profile?.userID else { return }
                loading = true
                failed = false
                Task {
                    defer { loading = false }
                    let now = Date()
                    do {
                        let rows = try await backend.measurementHistory(unitID: unitID, days: 14, until: now)
                        guard model.profile?.userID == owner else { return }
                        report = WeekReport(readings: rows, now: now)
                    } catch { failed = true }
                }
            }.disabled(loading)
        }.font(TaneType.subhead)
    }
}
