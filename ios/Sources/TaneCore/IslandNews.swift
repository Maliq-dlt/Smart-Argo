import Foundation

/// What the in-app Notch Island says about each pot, one line per pot. The same rules as Android's IslandNews.kt and the
/// motion study docs/previews/notch-island.html: heat before water on one pot, a watering note is confirmed instead of
/// asked for again, voltage rounds down so a cell under 3,4 V never reads "3,4 V".
public enum IslandKind: Int, Comparable, Sendable {
    case water, hot, power, stale, wet, saved, status

    public static func < (lhs: IslandKind, rhs: IslandKind) -> Bool { lhs.rawValue < rhs.rawValue }
}

public struct IslandNews: Identifiable, Equatable, Sendable {
    public let unit: PlantUnit
    public let attention: Attention
    public let kind: IslandKind
    public let words: String
    public let value: String
    public let spoken: String

    public var id: String { "\(unit.id)#\(kind.rawValue)" }
    public var announce: Bool { kind != .status && kind != .saved }
    /// Nagi reminds (water, power, a note taken); Ritsu reads data (heat, wet, delay).
    public var nagi: Bool { kind == .water || kind == .power || kind == .saved }
    /// The open card speaks to the gardener; the folded list keeps the shorter state.
    public var headline: String { kind == .water ? "Waktunya siram" : words }
}

public enum IslandFeed {
    /// The pinned pot first, else the most urgent alert, else the focus pot; then every other alert by kind.
    public static func items(snapshot: DashboardSnapshot, journal: [String: [CareJournalEntry]] = [:],
                             pendingWatering: (unitID: String, at: Date)? = nil, pinnedUnitID: String? = nil,
                             selectedUnitID: String? = nil, now: Date = Date()) -> [IslandNews] {
        let all = snapshot.units.map { item(snapshot, $0, journal[$0.id] ?? [], pendingWatering, now) }
        let alerts = all.filter(\.announce).enumerated().sorted { ($0.element.kind, $0.offset) < ($1.element.kind, $1.offset) }.map(\.element)
        guard let first = all.first(where: { $0.unit.id == pinnedUnitID }) ?? alerts.first
                ?? CareRules.pickFocus(items: all, attention: \.attention, lastOpenedID: selectedUnitID, id: { $0.unit.id })
        else { return [] }
        return [first] + alerts.filter { $0.unit.id != first.unit.id }
    }

    /// Pots that already asked for water and were answered with a note: their water is not news again when the note
    /// is undone. Read from every pot, because `items` carries only the front pot and the alerts.
    public static func wateringHeld(snapshot: DashboardSnapshot, journal: [String: [CareJournalEntry]] = [:],
                                    pendingWatering: (unitID: String, at: Date)? = nil, now: Date = Date()) -> Set<String> {
        Set(snapshot.units.filter { unit in
            waitsForReading(overview: snapshot.overviews.first { $0.id == unit.id }, unitID: unit.id,
                            journal: journal[unit.id] ?? [], pending: pendingWatering, now: now)
        }.map { "\($0.id)#\(IslandKind.water.rawValue)" })
    }

    /// A watering note (still undoable, or saved in the last three hours) with no reading after it yet.
    public static func waitsForReading(overview: UnitOverview?, unitID: String, journal: [CareJournalEntry],
                                       pending: (unitID: String, at: Date)? = nil, now: Date = Date()) -> Bool {
        guard let noted = pending.flatMap({ $0.unitID == unitID ? $0.at : nil })
            ?? journal.filter({ $0.kind == "watering" }).map(\.observedAt).max().flatMap({ now.timeIntervalSince($0) < 3 * 3600 ? $0 : nil })
        else { return false }
        return !(overview?.at.map { $0 > noted } ?? false)
    }

    private static func item(_ snapshot: DashboardSnapshot, _ unit: PlantUnit, _ journal: [CareJournalEntry],
                             _ pending: (unitID: String, at: Date)?, _ now: Date) -> IslandNews {
        let ov = snapshot.overviews.first { $0.id == unit.id }
        let plant = snapshot.carePlants.first { $0.unitID == unit.id }
        let reference = CareRules.liveReference(species: SpeciesCatalog.ofCrop(unit.crop), plant: plant, demo: snapshot.demo)
        let moisture = ov?.currentReading(for: .moisture, now: now)?.value
        let word = CareRules.moistureWord(moisture, reference: reference)
        let careState = plant.map { CareRules.effectiveCareState($0, now: now) }
        let attention = CareRules.attentionOf(careState: careState, word: word, ready: moisture != nil)
        func news(_ kind: IslandKind, _ words: String, _ value: String = "–", _ reading: String = "") -> IslandNews {
            IslandNews(unit: unit, attention: attention, kind: kind, words: words, value: value,
                       spoken: [unit.name, words, reading].filter { !$0.isEmpty }.joined(separator: ", "))
        }

        guard let ov, !ov.alerts.contains("device_revoked") else {
            return news(.status, ov == nil ? "Belum ada kabar" : "Perangkat dicabut")
        }
        if !snapshot.demo, ov.isStale(now: now) {
            guard let last = ov.at else { return news(.status, "Belum ada kabar") }
            let minutes = Int(now.timeIntervalSince(last) / 60)
            if minutes < 0 { return news(.status, "Periksa waktu") }
            let (short, long) = minutes >= 1440 ? ("\(minutes / 1440) hari", "\(minutes / 1440) hari")
                : minutes >= 60 ? ("\(minutes / 60) jam", "\(minutes / 60) jam") : ("\(minutes) mnt", "\(minutes) menit")
            return news(.stale, "Data tertunda", short, "Terakhir \(long) lalu")
        }
        if let temp = ov.currentReading(for: .temperature, now: now)?.value, temp >= CareRules.soilHotThresholdC {
            let degrees = Int(temp.rounded())
            return news(.hot, "Tanah panas", "\(degrees)°", "\(degrees) derajat Celsius")
        }
        let percent = moisture.map { Int($0.rounded()) }
        if waitsForReading(overview: ov, unitID: unit.id, journal: journal, pending: pending, now: now) {
            return news(.saved, "Siram dicatat", "✓", "Menunggu bacaan berikutnya")
        }
        if let percent, attention == .needsWater {
            return news(.water, "Perlu air", "\(percent)%", "Kelembapan \(percent) persen")
        }
        if let cell = ov.battery, cell.volts.isFinite, cell.volts > 0, cell.volts < 3.4, CareRules.isFresh(cell.at, now: now) {
            let volts = voltLabel(cell.volts)
            return news(.power, "Baterai lemah", "\(volts) V", "\(volts) volt")
        }
        guard let percent else { return news(.status, "Belum ada kabar") }
        let wet = (careState == "above" || word?.tone == .wet) && attention == .fine
        return news(wet ? .wet : .status, wet ? "Tanah basah" : CareRules.statusWords(attention),
                    "\(percent)%", "Kelembapan \(percent) persen")
    }

    /// One decimal, rounded down, with a decimal comma: 3,39 V reads "3,3", never "3,4".
    public static func voltLabel(_ volts: Double) -> String {
        String(format: "%.1f", (volts * 10).rounded(.down) / 10).replacingOccurrences(of: ".", with: ",")
    }
}
