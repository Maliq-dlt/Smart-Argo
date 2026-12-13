import Foundation

/// How much a pot needs its owner now, most urgent first (matches Android `Today.kt`).
public enum Attention: Int, Comparable, Equatable, Sendable {
    case needsWater = 0
    case stale = 1
    case learning = 2
    case fine = 3

    public static func < (lhs: Attention, rhs: Attention) -> Bool {
        lhs.rawValue < rhs.rawValue
    }
}

public enum MoistureTone: Equatable, Sendable {
    case dry, ok, wet, learn
}

public struct MoistureWord: Equatable, Sendable {
    public let label: String
    public let tone: MoistureTone

    public init(label: String, tone: MoistureTone) {
        self.label = label
        self.tone = tone
    }
}

public struct MoistureReference: Equatable, Sendable {
    public let low: Double
    public let wet: Double
    public let hotC: Double
    public let ph: ClosedRange<Double>?

    public init(low: Double, wet: Double, hotC: Double, ph: ClosedRange<Double>?) {
        self.low = low
        self.wet = wet
        self.hotC = hotC
        self.ph = ph
    }
}

public struct DayTrace: Equatable, Sendable {
    public let values: [Double?]
    public let from: Date
    public let fullDay: Bool

    public init(values: [Double?], from: Date, fullDay: Bool) {
        self.values = values
        self.from = from
        self.fullDay = fullDay
    }
}

/// 8 playful randomized Nagi & Ritsu mini-gameplay sets for Login -> Dashboard choreography (parity with Android).
public enum MascotPlaySet: String, CaseIterable, Equatable, Hashable, Sendable {
    case tagChase
    case dewdropCatch
    case capingPeekaboo
    case sproutWatering
    case spinDance
    case hideAndSlide
    case leafCatch
    case synchronizedCheer

    public var caption: String {
        switch self {
        case .tagChase: return "Nagi & Ritsu kejar-kejaran di kebun…"
        case .dewdropCatch: return "Ritsu menebar embun pagi…"
        case .capingPeekaboo: return "Nagi mengintip dari balik caping…"
        case .sproutWatering: return "Menyiapkan tunas hari ini…"
        case .spinDance: return "Menari menyambut pagi…"
        case .hideAndSlide: return "Membuka tirai kebunmu…"
        case .leafCatch: return "Menangkap daun segar…"
        case .synchronizedCheer: return "Kebun siap dilihat!"
        }
    }
}

/// Thread-safe Fisher-Yates shuffled bag that guarantees non-sequential variety without back-to-back repeats.
public final class MascotPlayRotation: @unchecked Sendable {
    public static let shared = MascotPlayRotation()

    private let lock = NSLock()
    private var bag: [MascotPlaySet] = []
    private var lastPicked: MascotPlaySet?

    public init() {}

    public func next() -> MascotPlaySet {
        var generator = SystemRandomNumberGenerator()
        return next(using: &generator)
    }

    public func next<G: RandomNumberGenerator>(using generator: inout G) -> MascotPlaySet {
        lock.lock()
        defer { lock.unlock() }
        if bag.isEmpty {
            var fresh = MascotPlaySet.allCases
            fresh.shuffle(using: &generator)
            if let last = lastPicked, fresh.first == last, fresh.count > 1 {
                fresh.swapAt(0, fresh.count - 1)
            }
            bag = fresh
        }
        let picked = bag.removeFirst()
        lastPicked = picked
        return picked
    }
}

public enum CareRules: Sendable {
    /// `my_unit_overview` allows 75 minutes for a device reporting every 30 minutes.
    public static let readingFreshSeconds: TimeInterval = 75 * 60
    public static let soilHotThresholdC: Double = 35.0

    public static func isFresh(_ at: Date, now: Date = Date(), maxAgeSeconds: TimeInterval = readingFreshSeconds) -> Bool {
        let delta = now.timeIntervalSince(at)
        return delta <= maxAgeSeconds && delta >= -300
    }

    public static func curatedReference(speciesID: Int) -> MoistureReference? {
        switch speciesID {
        case 1: return MoistureReference(low: 42, wet: 78, hotC: 35, ph: 5.8...6.8) // Cabai
        case 2: return MoistureReference(low: 45, wet: 75, hotC: 34, ph: 5.6...6.5) // Bawang merah
        default: return nil
        }
    }

    /// Never fabricates unverified pH bands for `own_pattern` pots (strict Android parity).
    public static func liveReference(species: SpeciesSpec?, plant: CarePlant?, demo: Bool) -> MoistureReference? {
        let curated = (species?.curated == true) ? curatedReference(speciesID: species?.speciesID ?? 0) : nil
        if demo { return curated }
        if let lo = plant?.bandLow, let hi = plant?.bandHigh, lo < hi {
            return MoistureReference(
                low: lo,
                wet: hi,
                hotC: curated?.hotC ?? soilHotThresholdC,
                ph: (plant?.bandSource == "profile" ? curated?.ph : nil)
            )
        }
        return nil
    }

    public static func moistureWord(_ moisture: Double?, reference: MoistureReference?) -> MoistureWord? {
        guard let moisture else { return nil }
        guard let reference else { return MoistureWord(label: "Mempelajari pola", tone: .learn) }
        if moisture <= reference.low { return MoistureWord(label: "Perlu air", tone: .dry) }
        if moisture >= reference.wet { return MoistureWord(label: "Terlalu basah", tone: .wet) }
        return MoistureWord(label: "Cukup lembap", tone: .ok)
    }

    public static func effectiveCareState(_ plant: CarePlant, now: Date = Date()) -> String {
        if ["below", "ok", "above"].contains(plant.state) {
            guard let measured = plant.measuredAt, isFresh(measured, now: now) else { return "no_reading" }
        }
        return plant.state
    }

    public static func attentionOf(careState: String?, word: MoistureWord?, ready: Bool) -> Attention {
        if careState == "below" || (careState == nil && ready && word?.tone == .dry) {
            return .needsWater
        }
        if careState == "no_reading" || careState == "no_device" || !ready {
            return .stale
        }
        if careState == "learning" || word?.tone == .learn {
            return .learning
        }
        return .fine
    }

    public static func pickFocus<T>(
        items: [T],
        attention: (T) -> Attention,
        lastOpenedID: String?,
        id: (T) -> String
    ) -> T? {
        guard let urgent = items.min(by: { attention($0) < attention($1) }) else { return nil }
        if attention(urgent) != .fine { return urgent }
        return items.first(where: { id($0) == lastOpenedID }) ?? urgent
    }

    public static func greeting(hour: Int) -> String {
        switch hour {
        case 4...10: return "Selamat pagi"
        case 11...14: return "Selamat siang"
        case 15...17: return "Selamat sore"
        default: return "Selamat malam"
        }
    }

    public static func hello(hour: Int, name: String) -> String {
        let first = name.trimmingCharacters(in: .whitespacesAndNewlines).split(separator: " ").first.map(String.init) ?? ""
        return first.isEmpty ? greeting(hour: hour) : "\(greeting(hour: hour)), \(first)"
    }

    public static func statusWords(_ attention: Attention, wet: Bool = false) -> String {
        switch attention {
        case .needsWater: return "Perlu air"
        case .stale: return "Belum ada kabar"
        case .learning: return "Belajar"
        case .fine: return wet ? "Terlalu basah" : "Cukup lembap"
        }
    }

    public static func statusSentence(_ attention: Attention, wet: Bool, allFine: Bool, since: String?) -> String {
        switch attention {
        case .needsWater: return "Tanah mulai kering. Siram hari ini."
        case .stale:
            if let since { return "Belum ada kabar sejak \(since)." }
            return "Menunggu kabar pertama dari pot."
        case .learning: return "Pot ini masih dikenali. Catat setiap siraman."
        case .fine:
            if wet { return "Tanah masih basah. Tunda siram dulu." }
            if allFine { return "Semua aman hari ini." }
            return "Tanah cukup lembap."
        }
    }

    public static func bandSourceLabel(_ source: String?) -> String {
        switch source {
        case "own_pattern": return "Berdasarkan pola pot Anda"
        case "profile": return "Acuan dari Tane untuk tanaman ini"
        default: return "Pita perawatan belum tersedia"
        }
    }

    public static func careStateLabel(_ state: String) -> String {
        switch state {
        case "below": return "Perlu disiram"
        case "ok": return "Dalam pita pot"
        case "above": return "Di atas pita pot"
        case "learning": return "Sedang mempelajari pola pot"
        case "no_device": return "Belum terhubung ke perangkat"
        default: return "Menunggu bacaan sensor"
        }
    }

    public static func deviceIssueLabel(_ issue: DeviceIssue) -> String {
        switch issue.kind {
        case "battery_low":
            if let v = issue.volts {
                return String(format: "Baterai lemah (%.2f V)", v)
            }
            return "Baterai lemah"
        case "silent": return "Perangkat tidak mengirim > 90 menit"
        case "gap":
            if let count = issue.gapCount, count > 0 {
                return "Wi-Fi terputus \(count)x dalam 7 hari"
            }
            return "Jeda pengiriman Wi-Fi berulang"
        case "soil_hot": return "Suhu tanah terlalu panas (≥ 35 °C)"
        case "energy_deficit": return "Beban melebihi panen energi surya"
        default: return "Perhatian perangkat"
        }
    }

    public static func probeErrorHint(_ error: String?) -> String? {
        guard let error, !error.isEmpty else { return nil }
        if error.hasPrefix("Expected one DS18B20") {
            return "Sensor suhu tidak terdeteksi atau lebih dari satu. Periksa kabel DS18B20 dan resistor 4,7 kΩ."
        }
        if error.contains("DS18B20") {
            return "Sensor suhu terputus atau di luar −20 sampai 60 °C. Periksa sambungannya."
        }
        if error.hasPrefix("Moisture ADC") {
            return "Sinyal sensor lembap tidak wajar. Periksa kabel sensor (HW-390), lalu atur ulang titik kering dan basah."
        }
        if error.hasPrefix("pH ADC") {
            return "Sinyal pH tidak wajar. Periksa sambungan modul pH (DMS), lalu atur ulang dengan cairan acuan 4,01 dan 6,86."
        }
        return "Pesan perangkat: \(error)"
    }

    /// Break lines at invalid readings, untrusted clocks, and gaps > 1 hour; missing pH is never plotted as zero.
    public static func chartSegments(readings: [SensorReading], sensor: SensorKind) -> [[SensorReading]] {
        let sorted = readings.filter { $0.sensor == sensor }.sorted { $0.at < $1.at }
        var segments: [[SensorReading]] = []
        var current: [SensorReading] = []

        for reading in sorted {
            guard let value = reading.value, sensor.validRange.contains(value), reading.quality == "ok", reading.synced else {
                if !current.isEmpty {
                    segments.append(current)
                    current = []
                }
                continue
            }
            if let previous = current.last, reading.at.timeIntervalSince(previous.at) > 3600 {
                segments.append(current)
                current = [reading]
            } else {
                current.append(reading)
            }
        }
        if !current.isEmpty { segments.append(current) }
        return segments
    }

    /// Up to 24 recent hourly bars for Focus Card sparkline (nil under 4 readings).
    public static func dayTrace(readings: [SensorReading]) -> DayTrace? {
        let trusted = chartSegments(readings: readings, sensor: .moisture).flatMap { $0 }
        guard let newest = trusted.last?.at else { return nil }
        let startCutoff = newest.addingTimeInterval(-24 * 3600)
        let recent = trusted.filter { $0.at >= startCutoff }
        guard recent.count >= 4, let oldest = recent.first?.at else { return nil }

        let bucketCount = min(24, recent.count)
        let span = max(1, newest.timeIntervalSince(oldest))
        var buckets: [[Double]] = Array(repeating: [], count: bucketCount)
        for sample in recent {
            guard let v = sample.value else { continue }
            let fraction = sample.at.timeIntervalSince(oldest) / span
            let idx = min(bucketCount - 1, max(0, Int(floor(fraction * Double(bucketCount)))))
            buckets[idx].append(v)
        }
        let values: [Double?] = buckets.map { list in
            list.isEmpty ? nil : list.reduce(0, +) / Double(list.count)
        }
        return DayTrace(values: values, from: oldest, fullDay: newest.timeIntervalSince(oldest) >= 20 * 3600)
    }

    /// Offline/demo answer engine when live `unit-explanation` is unavailable.
    public static func localMascotAnswer(
        question: String,
        unitName: String,
        overview: UnitOverview?,
        reference: MoistureReference?,
        demoAdvice: (action: String, reason: String)?
    ) -> MascotReply {
        let q = question.lowercased()
        let moisture = overview?.reading(for: .moisture)?.value
        let temp = overview?.reading(for: .temperature)?.value
        let ph = overview?.reading(for: .ph)?.value

        if q.contains("pupuk") || q.contains("fertili") {
            return MascotReply(unitID: overview?.id ?? "", text: "Belum ada catatan pemupukan untuk \(unitName). Catat di jurnal agar Nagi bisa mengingatnya.", source: "demo")
        }
        if q.contains("suhu") || q.contains("panas") {
            if let temp {
                let note = temp >= soilHotThresholdC ? "Suhu tanah cukup panas, pertimbangkan naungan." : "Suhu tanah masih aman."
                return MascotReply(unitID: overview?.id ?? "", text: String(format: "Suhu %@ sekarang %.1f °C. %@", unitName, temp, note), source: "demo")
            }
        }
        if q.contains("ph") {
            if let ph {
                return MascotReply(unitID: overview?.id ?? "", text: String(format: "pH tanah %@ tercatat %.1f.", unitName, ph), source: "demo")
            }
            return MascotReply(unitID: overview?.id ?? "", text: "Sensor pH membaca sekali sehari; belum ada bacaan pH aktif pada \(unitName).", source: "demo")
        }
        if let demoAdvice {
            return MascotReply(unitID: overview?.id ?? "", text: "\(demoAdvice.action): \(demoAdvice.reason)", source: "demo")
        }
        if let moisture {
            let word = moistureWord(moisture, reference: reference)?.label ?? "terpantau"
            return MascotReply(unitID: overview?.id ?? "", text: String(format: "Kelembapan %@ di %.0f%% (%@).", unitName, moisture, word.lowercased()), source: "demo")
        }
        return MascotReply(unitID: overview?.id ?? "", text: "\(unitName) sedang menunggu bacaan sensor pertama.", source: "demo")
    }
}
