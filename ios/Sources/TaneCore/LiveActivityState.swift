import Foundation

// Both the Live Activity and local alerts must see the same validated sensor snapshot.
extension UnitOverview {
    public func currentReading(for sensor: SensorKind, now: Date) -> SensorReading? {
        guard !isStale(now: now), !alerts.contains("device_revoked"),
              let sample = readings.filter({ $0.sensor == sensor }).max(by: { $0.at < $1.at }),
              sample.synced, sample.quality == "ok", let value = sample.value,
              value.isFinite, sensor.validRange.contains(value),
              CareRules.isFresh(sample.at, now: now) else { return nil }
        return sample
    }
}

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

    /// A manual selection is a pin, not a suggestion for the priority algorithm.
    public static func pinned(_ id: String, in snapshot: DashboardSnapshot, now: Date = Date()) -> DynamicIslandSummary? {
        guard let unit = snapshot.units.first(where: { $0.id == id }) else { return nil }
        return project(from: snapshot, candidates: [unit], selectedUnitID: id, now: now)
    }

    public func display(stale: Bool) -> DynamicIslandSummary {
        guard stale else { return self }
        return DynamicIslandSummary(unitID: unitID, potName: potName, cropName: cropName,
                                    moisturePercent: nil, temperatureC: nil, statusShort: "Perlu diperbarui",
                                    statusSentence: "Buka Tane untuk memperbarui bacaan.", compactValue: "—",
                                    tone: .stale, updatedAt: updatedAt)
    }

    /// Projects the highest-priority pot from a `DashboardSnapshot` into a Dynamic Island summary.
    /// Priority: `soil_hot` (>= 35 °C) -> `needsWater` -> `battery_low` -> focus pot.
    public static func project(from snapshot: DashboardSnapshot, selectedUnitID: String? = nil, now: Date = Date()) -> DynamicIslandSummary? {
        project(from: snapshot, candidates: snapshot.units, selectedUnitID: selectedUnitID, now: now)
    }

    private static func project(from snapshot: DashboardSnapshot, candidates units: [PlantUnit], selectedUnitID: String?, now: Date) -> DynamicIslandSummary? {
        guard !units.isEmpty else { return nil }
        let overviewByID = Dictionary(snapshot.overviews.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
        let careByUnit = Dictionary(snapshot.carePlants.compactMap { p in p.unitID.map { ($0, p) } }, uniquingKeysWith: { first, _ in first })

        // 1. Check for critical soil heat (>= 35°C) on fresh readings first.
        for unit in units {
            if let ov = overviewByID[unit.id],
               let t = ov.currentReading(for: .temperature, now: now),
               let temp = t.value, temp >= CareRules.soilHotThresholdC {
                let m = ov.currentReading(for: .moisture, now: now)?.value.map { Int($0.rounded()) }
                return DynamicIslandSummary(
                    unitID: unit.id,
                    potName: unit.name,
                    cropName: unit.crop,
                    moisturePercent: m,
                    temperatureC: temp,
                    statusShort: "Tanah panas",
                    statusSentence: "Pindahkan ke tempat teduh.",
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

        let candidates: [Candidate] = units.map { unit in
            let ov = overviewByID[unit.id]
            let care = careByUnit[unit.id]
            let species = SpeciesCatalog.ofCrop(unit.crop)
            let ref = CareRules.liveReference(species: species, plant: care, demo: snapshot.demo)
            let mReading = ov?.currentReading(for: .moisture, now: now)
            let ready = mReading != nil
            let word = CareRules.moistureWord(ready ? mReading?.value : nil, reference: ref)
            let careState = care.map { CareRules.effectiveCareState($0, now: now) }
            let attention: Attention = ready ? CareRules.attentionOf(careState: careState, word: word, ready: ready) : .stale
            let wet = careState == "above" || word?.tone == .wet
            let batLow = ov?.alerts.contains("device_revoked") != true && (
                ov?.alerts.contains("battery_low") == true ||
                snapshot.deviceIssues.contains { $0.unitID == unit.id && $0.kind == "battery_low" })
            return Candidate(unit: unit, overview: ov, care: care, attention: attention, wet: wet, batteryLow: batLow)
        }

        let battery = candidates.first { $0.batteryLow }
        let priority = candidates.first { $0.attention == .needsWater } ?? battery
        guard let chosen = priority ?? CareRules.pickFocus(items: candidates, attention: \.attention, lastOpenedID: selectedUnitID, id: { $0.unit.id }) else {
            return nil
        }

        let sample = chosen.overview?.currentReading(for: .moisture, now: now)
        let moisture = sample?.value.map { Int($0.rounded()) }
        let temp = chosen.overview?.currentReading(for: .temperature, now: now)?.value
        let updated = sample?.at ?? chosen.overview?.at ?? snapshot.fetchedAt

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
            sentence = "Periksa panel surya."
            if let battery = chosen.overview?.battery, (2.5..<3.4).contains(battery.volts),
               CareRules.isFresh(battery.at, now: now) {
                compact = IslandFeed.voltLabel(battery.volts) + " V"
            } else {
                compact = "Lemah"
            }
        } else if chosen.attention == .stale {
            tone = .stale
            shortText = "Data tertunda"
            sentence = CareRules.statusSentence(.stale, wet: false, allFine: false, since: nil)
            compact = "—"
        } else if chosen.attention == .learning {
            tone = .ok
            shortText = "Belajar"
            sentence = CareRules.statusSentence(.learning, wet: false, allFine: false, since: nil)
            compact = moisture.map { "\($0)%" } ?? "—"
        } else if chosen.wet {
            tone = .wet
            shortText = "Tanah basah"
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
            moisturePercent: chosen.attention == .stale ? nil : moisture,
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
