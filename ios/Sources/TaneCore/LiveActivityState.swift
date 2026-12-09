import Foundation

/// Visual emphasis tone for Dynamic Island & Lock Screen Live Activity presentations.
public enum DynamicIslandTone: String, Codable, Equatable, Hashable, Sendable {
    case dry
    case hot
    case ok
    case wet
    case batteryLow
    case stale
}

/// Pure, platform-agnostic summary rendered in Dynamic Island (compact/minimal/expanded) and Lock Screen.
public struct DynamicIslandSummary: Codable, Equatable, Hashable, Sendable {
    public let unitID: String
    public let potName: String
    public let cropName: String
    public let moisturePercent: Int?
    public let temperatureC: Double?
    public let statusShort: String
    public let statusSentence: String
    public let compactValue: String
    public let tone: DynamicIslandTone
    public let updatedAt: Date

    public init(
        unitID: String,
        potName: String,
        cropName: String,
        moisturePercent: Int?,
        temperatureC: Double?,
        statusShort: String,
        statusSentence: String,
        compactValue: String,
        tone: DynamicIslandTone,
        updatedAt: Date
    ) {
        self.unitID = unitID
        self.potName = potName
        self.cropName = cropName
        self.moisturePercent = moisturePercent
        self.temperatureC = temperatureC
        self.statusShort = statusShort
        self.statusSentence = statusSentence
        self.compactValue = compactValue
        self.tone = tone
        self.updatedAt = updatedAt
    }

    /// Deep link opened when tapping the Dynamic Island or Lock Screen Live Activity.
    public var deepLinkURL: URL? {
        URL(string: "tane://pot/\(unitID)")
    }

    /// Projects the highest-priority pot from a `DashboardSnapshot` into a Dynamic Island summary.
    /// Priority: `soil_hot` (>= 35 °C) -> `needsWater` -> `battery_low` -> focus pot.
    public static func project(from snapshot: DashboardSnapshot, selectedUnitID: String? = nil, now: Date = Date()) -> DynamicIslandSummary? {
        guard !snapshot.units.isEmpty else { return nil }
        let overviewByID = Dictionary(snapshot.overviews.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
        let careByUnit = Dictionary(snapshot.carePlants.compactMap { p in p.unitID.map { ($0, p) } }, uniquingKeysWith: { first, _ in first })

        // 1. Check for critical soil heat (>= 35°C) on fresh readings first.
        for unit in snapshot.units {
            if let ov = overviewByID[unit.id],
               let t = ov.reading(for: .temperature),
               t.quality == "ok", let temp = t.value, temp >= CareRules.soilHotThresholdC,
               CareRules.isFresh(t.at, now: now) {
                let m = ov.reading(for: .moisture)?.value.map { Int($0.rounded()) }
                return DynamicIslandSummary(
                    unitID: unit.id,
                    potName: unit.name,
                    cropName: unit.crop,
                    moisturePercent: m,
                    temperatureC: temp,
                    statusShort: "Tanah panas",
                    statusSentence: String(format: "Suhu tanah %.1f °C. Beri naungan sementara.", temp),
                    compactValue: String(format: "%.0f°", temp),
                    tone: .hot,
                    updatedAt: t.at
                )
            }
        }

        // 2. Otherwise pick by CareRules focus priority (NeedsWater -> Stale -> Learning -> Fine/Selected).
        struct Candidate {
            let unit: PlantUnit
            let overview: UnitOverview?
            let care: CarePlant?
            let attention: Attention
            let wet: Bool
            let batteryLow: Bool
        }

        let candidates: [Candidate] = snapshot.units.map { unit in
            let ov = overviewByID[unit.id]
            let care = careByUnit[unit.id]
            let species = SpeciesCatalog.ofCrop(unit.crop)
            let ref = CareRules.liveReference(species: species, plant: care, demo: snapshot.demo)
            let mReading = ov?.reading(for: .moisture)
            let ready = mReading != nil && mReading?.quality == "ok" && mReading?.value != nil && (snapshot.demo || CareRules.isFresh(mReading!.at, now: now))
            let word = CareRules.moistureWord(ready ? mReading?.value : nil, reference: ref)
            let careState = care.map { CareRules.effectiveCareState($0, now: now) }
            let attention = CareRules.attentionOf(careState: careState, word: word, ready: ready)
            let wet = careState == "above" || word?.tone == .wet
            let batLow = (ov?.alerts.contains("battery_low") == true) ||
                snapshot.deviceIssues.contains { $0.unitID == unit.id && $0.kind == "battery_low" }
            return Candidate(unit: unit, overview: ov, care: care, attention: attention, wet: wet, batteryLow: batLow)
        }

        guard let chosen = CareRules.pickFocus(items: candidates, attention: \.attention, lastOpenedID: selectedUnitID, id: { $0.unit.id }) else {
            return nil
        }

        let moisture = chosen.overview?.reading(for: .moisture)?.value.map { Int($0.rounded()) }
        let temp = chosen.overview?.reading(for: .temperature)?.value
        let updated = chosen.overview?.at ?? snapshot.fetchedAt

        let tone: DynamicIslandTone
        let shortText: String
        let sentence: String
        let compact: String

        if chosen.attention == .needsWater {
            tone = .dry
            shortText = "Perlu air"
            sentence = CareRules.statusSentence(.needsWater, wet: false, allFine: false, since: nil)
            compact = moisture.map { "\($0)%" } ?? "Siram"
        } else if chosen.batteryLow {
            tone = .batteryLow
            shortText = "Baterai lemah"
            sentence = "Periksa panel surya dan baterai perangkat pot."
            compact = chosen.overview?.battery.map { String(format: "%.1fV", $0.volts) } ?? "Low"
        } else if chosen.attention == .stale {
            tone = .stale
            shortText = "Tanpa kabar"
            sentence = CareRules.statusSentence(.stale, wet: false, allFine: false, since: nil)
            compact = "—"
        } else if chosen.wet {
            tone = .wet
            shortText = "Cukup basah"
            sentence = CareRules.statusSentence(.fine, wet: true, allFine: false, since: nil)
            compact = moisture.map { "\($0)%" } ?? "Basah"
        } else {
            tone = .ok
            shortText = "Aman"
            sentence = CareRules.statusSentence(.fine, wet: false, allFine: candidates.allSatisfy { $0.attention == .fine }, since: nil)
            compact = moisture.map { "\($0)%" } ?? "OK"
        }

        return DynamicIslandSummary(
            unitID: chosen.unit.id,
            potName: chosen.unit.name,
            cropName: chosen.unit.crop,
            moisturePercent: moisture,
            temperatureC: temp,
            statusShort: shortText,
            statusSentence: sentence,
            compactValue: compact,
            tone: tone,
            updatedAt: updated
        )
    }
}

#if canImport(ActivityKit) && os(iOS)
import ActivityKit

@available(iOS 16.2, *)
public struct TanePlantActivityAttributes: ActivityAttributes, Sendable {
    public struct ContentState: Codable, Hashable, Sendable {
        public let summary: DynamicIslandSummary

        public init(summary: DynamicIslandSummary) {
            self.summary = summary
        }
    }

    public let potID: String

    public init(potID: String) {
        self.potID = potID
    }
}
#endif
