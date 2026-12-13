import SwiftUI
import TaneCore

struct OlderJournalButton: View {
    @ObservedObject var model: TaneAppModel
    let unitID: String

    var body: some View {
        if model.journalNext[unitID] != nil {
            Button("Muat catatan lebih lama") { Task { await model.loadOlderJournal(unitID) } }
                .disabled(model.pagingJournal.contains(unitID))
        }
    }
}

/// Matches Android ObservationEngine. An inspection describes this pot, not an agronomy band.
struct ObservationSummary {
    static let states = ["sehat", "biasa", "bermasalah"]
    let days: Int
    let checks: Int
    let waterings: Int
    let lastCheck: String?
    let healthy: String?
    let rise: Double?
    let drying: Double?
    var ready: Bool { days >= 7 && checks >= 3 && waterings >= 2 }

    init(readings: [SensorReading], journal: [CareJournalEntry], calendar: Calendar = .current) {
        let samples = readings.compactMap { row -> (at: Date, value: Double)? in
            guard row.sensor == .moisture, row.synced, row.quality == "ok", let v = row.value,
                  (0...100).contains(v) else { return nil }
            return (row.at, v)
        }.sorted { $0.at < $1.at }
        if let first = samples.first, let last = samples.last {
            days = Int(last.at.timeIntervalSince(first.at) / 86400)
        } else { days = 0 }
        let inspections = journal.compactMap { entry -> (date: Date, state: String)? in
            guard entry.kind == "inspection" || entry.kind == "observation",
                  let note = entry.note?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased(),
                  let state = Self.states.first(where: {
                      note == $0 || note.hasPrefix("[\($0)]") || note.hasPrefix($0 + " ") || note.hasPrefix($0 + ":")
                  }) else { return nil }
            return (entry.observedAt, state)
        }
        checks = inspections.count
        lastCheck = inspections.max { $0.date < $1.date }?.state
        let good = samples.filter { sample in
            inspections.contains { $0.state == "sehat" && (0...21600).contains(sample.at.timeIntervalSince($0.date)) }
        }.map { $0.value }
        if good.count >= 3, let low = good.min(), let high = good.max() {
            healthy = "Saat dinilai sehat, kelembapan berkisar \(Int(floor(low)))–\(Int(ceil(high)))%."
        } else { healthy = nil }
        var responses: [Double] = []
        for entry in journal where entry.kind == "watering" {
            let time = entry.observedAt
            guard let before = samples.last(where: { (0...7200).contains(time.timeIntervalSince($0.at)) }),
                  let after = samples.filter({ $0.at > time && $0.at.timeIntervalSince(time) <= 10800 }).map({ $0.value }).max() else { continue }
            responses.append(after - before.value)
        }
        waterings = responses.count
        let increases = responses.filter { $0 > 0 }
        rise = increases.isEmpty ? nil : increases.reduce(0, +) / Double(increases.count)
        func daytime(_ date: Date) -> Bool {
            let time = calendar.dateComponents([.hour, .minute, .second], from: date)
            let seconds = (time.hour ?? 0) * 3600 + (time.minute ?? 0) * 60 + (time.second ?? 0)
            return (28800...57600).contains(seconds)
        }
        var rates: [Double] = []
        for (a, b) in zip(samples, samples.dropFirst()) {
            let hours = b.at.timeIntervalSince(a.at) / 3600
            if hours > 0 && hours <= 1.5 && a.value >= b.value && daytime(a.at) && daytime(b.at) {
                rates.append((a.value - b.value) / hours)
            }
        }
        let total = rates.reduce(0, +)
        drying = rates.count >= 2 && total > 0 ? total / Double(rates.count) : nil
    }
}

struct LearningPanel: View {
    @ObservedObject var model: TaneAppModel
    let unitID: String
    let species: String
    @Environment(\.tanePalette) private var palette
    @Environment(\.dynamicTypeSize) private var typeSize
    @State private var saving = false
    @State private var readings: [SensorReading]?
    @State private var failed = false

    var body: some View {
        TaneCard {
            Text("Mode belajar · \(species)").font(TaneType.headline)
            if !model.isDemo && model.journalNext[unitID] != nil {
                Text("Lengkapi riwayat perawatan sebelum menghitung pola pot.")
                OlderJournalButton(model: model, unitID: unitID)
            } else if !model.isDemo && (model.journalByUnit[unitID] == nil || readings == nil) {
                if failed || model.errorMessage != nil {
                    Button("Muat riwayat perawatan") { Task { await load() } }
                } else { Text("Memuat riwayat pot…") }
            } else {
                let info = ObservationSummary(readings: readings ?? model.histories[unitID] ?? [], journal: model.journalByUnit[unitID] ?? [])
                if info.ready {
                    Text("Pola pot Anda, bukan standar tanaman.").foregroundStyle(palette.tint)
                    if let healthy = info.healthy { Text(healthy) }
                    if let rise = info.rise { Text(String(format: "Kenaikan setelah siram rata-rata %.1f%%.", rise)) }
                    if let drying = info.drying { Text(String(format: "Penurunan siang hari %.2f%% per jam.", drying)) }
                } else {
                    Text("Belum cukup data untuk menyarankan waktu siram. Nilai kondisi tanaman dan catat setiap siraman.")
                }
                progress("Hari diamati", info.days, 7)
                progress("Pengecekan", info.checks, 3)
                progress("Siraman terukur", info.waterings, 2)
                let layout = typeSize.isAccessibilitySize ? AnyLayout(VStackLayout()) : AnyLayout(HStackLayout())
                layout {
                    ForEach(ObservationSummary.states, id: \.self) { state in
                        Button(state.capitalized) {
                            saving = true
                            Task {
                                _ = await model.appendCareNote(unitID: unitID, kind: "inspection", note: state)
                                saving = false
                            }
                        }
                        .buttonStyle(.bordered).disabled(saving)
                    }
                }
                if let last = info.lastCheck { Text("Terakhir: \(last)").foregroundStyle(palette.secondary) }
            }
        }
        .font(TaneType.subhead)
        .task(id: unitID) { await load() }
    }

    private func load() async {
        guard !model.isDemo, let backend = model.backend, let owner = model.profile?.userID else { return }
        failed = false
        await model.loadUnitDetails(unitID: unitID)
        guard !Task.isCancelled, owner == model.profile?.userID else { return }
        do {
            let rows = try await backend.measurementHistory(unitID: unitID, days: 31)
            if !Task.isCancelled && owner == model.profile?.userID { readings = rows }
        } catch { if !Task.isCancelled { failed = true } }
    }

    private func progress(_ label: String, _ count: Int, _ goal: Int) -> some View {
        ProgressView(value: Double(min(count, goal)), total: Double(goal)) {
            Text(label)
        } currentValueLabel: { Text("\(count)/\(goal)") }
    }
}
