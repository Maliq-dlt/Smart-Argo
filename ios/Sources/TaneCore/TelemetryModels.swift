import Foundation

/// Thread-safe ISO-8601 and SQL DATE parsers compatible with Postgres timestamps (`+00:00`, fractional seconds, `Z`).
public enum TaneDates: Sendable {
    public static func parseISO(_ raw: String) -> Date? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        if let date = try? Date.ISO8601FormatStyle(includingFractionalSeconds: true).parse(trimmed) {
            return date
        }
        if let date = try? Date.ISO8601FormatStyle(includingFractionalSeconds: false).parse(trimmed) {
            return date
        }
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        if let d = f.date(from: trimmed) { return d }
        f.formatOptions = [.withInternetDateTime]
        return f.date(from: trimmed)
    }

    public static func parseSQLDate(_ raw: String, calendar: Calendar = .current) -> Date? {
        var gregorian = Calendar(identifier: .gregorian)
        gregorian.timeZone = calendar.timeZone
        let parts = raw.split(separator: "-", omittingEmptySubsequences: false)
        guard parts.count == 3, parts.map(\.count) == [4, 2, 2],
              let year = Int(parts[0]), let month = Int(parts[1]), let day = Int(parts[2]),
              let date = gregorian.date(from: DateComponents(year: year, month: month, day: day)) else { return nil }
        let checked = gregorian.dateComponents([.year, .month, .day], from: date)
        return checked.year == year && checked.month == month && checked.day == day ? date : nil
    }

    public static func localDay(_ date: Date) -> String {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = .current
        let c = calendar.dateComponents([.year, .month, .day], from: date)
        return String(format: "%04d-%02d-%02d", c.year!, c.month!, c.day!)
    }

    public static func isoString(_ date: Date) -> String {
        Date.ISO8601FormatStyle(includingFractionalSeconds: true).format(date)
    }

    public static func ianaTimeZoneID(_ zone: TimeZone = .current) -> String {
        zone.identifier.contains("/") ? zone.identifier : "Asia/Jakarta"
    }
}

public struct AccountProfile: Equatable, Sendable {
    public let userID: UUID
    public let email: String
    public let displayName: String
    public let isNew: Bool

    public init(userID: UUID, email: String, displayName: String, isNew: Bool = false) {
        self.userID = userID
        self.email = email
        self.displayName = displayName
        self.isNew = isNew
    }
}

public struct Product: Identifiable, Equatable, Codable, Sendable {
    public let id: String
    public let serial: String
    public let variant: String
    public let ownershipStart: Date?

    public var label: String {
        switch variant {
        case "garden": return "Kebun"
        case "single_pot": return "Pot tunggal"
        default: return "Produk lainnya"
        }
    }

    public init(id: String, serial: String, variant: String, ownershipStart: Date? = nil) {
        self.id = id
        self.serial = serial
        self.variant = variant
        self.ownershipStart = ownershipStart
    }
}

public struct PlantUnit: Identifiable, Equatable, Codable, Sendable {
    public let id: String
    public let productID: String
    public let name: String
    public let crop: String
    public let profileVersionID: String?
    public let profileVersion: Int?

    public init(
        id: String,
        productID: String,
        name: String,
        crop: String,
        profileVersionID: String? = nil,
        profileVersion: Int? = nil
    ) {
        self.id = id
        self.productID = productID
        self.name = name
        self.crop = crop
        self.profileVersionID = profileVersionID
        self.profileVersion = profileVersion
    }

    public func unitCode(among allUnits: [PlantUnit]) -> String {
        func compact(_ raw: String) -> String {
            raw.replacingOccurrences(of: "-", with: "").uppercased()
        }
        let raw = compact(id)
        var length = min(6, raw.count)
        while length < raw.count && allUnits.contains(where: { $0.id != id && String(compact($0.id).suffix(length)) == String(raw.suffix(length)) }) {
            length += 1
        }
        return "T-\(raw.suffix(length))"
    }
}

public enum SensorKind: String, CaseIterable, Codable, Equatable, Hashable, Sendable {
    case moisture = "moisture"
    case temperature = "soil_temperature"
    case ph = "soil_ph"

    public var label: String {
        switch self {
        case .moisture: return "Kelembapan"
        case .temperature: return "Suhu tanah"
        case .ph: return "pH tanah"
        }
    }

    public var unit: String {
        switch self {
        case .moisture: return "%"
        case .temperature: return "°C"
        case .ph: return "pH"
        }
    }

    public var validRange: ClosedRange<Double> {
        switch self {
        case .moisture: return 0.0...100.0
        case .temperature: return -20.0...60.0
        case .ph: return 0.0...14.0
        }
    }
}

public struct SensorReading: Identifiable, Equatable, Codable, Sendable {
    public let id: String
    public let sensor: SensorKind
    public let quality: String
    public let value: Double?
    public let at: Date
    public let synced: Bool
    public let receivedAt: Date?
    public let error: String?

    public init(
        id: String = UUID().uuidString,
        sensor: SensorKind,
        quality: String,
        value: Double?,
        at: Date,
        synced: Bool = true,
        receivedAt: Date? = nil,
        error: String? = nil
    ) {
        self.id = id
        self.sensor = sensor
        self.quality = quality
        self.value = value
        self.at = at
        self.synced = synced
        self.receivedAt = receivedAt
        self.error = error
    }
}

public struct BatteryReading: Equatable, Codable, Sendable {
    public let volts: Double
    public let at: Date

    public init(volts: Double, at: Date) {
        self.volts = volts
        self.at = at
    }
}

public struct UnitOverview: Identifiable, Equatable, Codable, Sendable {
    public let id: String
    public let at: Date?
    public let alerts: [String]
    public let readings: [SensorReading]
    public let assessmentState: String?
    public let battery: BatteryReading?

    public init(
        id: String,
        at: Date?,
        alerts: [String],
        readings: [SensorReading],
        assessmentState: String? = nil,
        battery: BatteryReading? = nil
    ) {
        self.id = id
        self.at = at
        self.alerts = alerts
        self.readings = readings
        self.assessmentState = assessmentState
        self.battery = battery
    }

    public func isStale(now: Date = Date()) -> Bool {
        guard let at else { return true }
        return !CareRules.isFresh(at, now: now) || alerts.contains("stale")
    }

    public func reading(for sensor: SensorKind) -> SensorReading? {
        readings.first { $0.sensor == sensor }
    }
}

public struct CarePlant: Identifiable, Equatable, Codable, Sendable {
    public var id: String { slotID }
    public let slotID: String
    public let unitID: String?
    public let name: String
    public let state: String
    public let bandSource: String?
    public let moisture: Double?
    public let measuredAt: Date?
    public let bandLow: Double?
    public let bandHigh: Double?

    public init(
        slotID: String,
        unitID: String?,
        name: String,
        state: String,
        bandSource: String?,
        moisture: Double?,
        measuredAt: Date? = nil,
        bandLow: Double? = nil,
        bandHigh: Double? = nil
    ) {
        self.slotID = slotID
        self.unitID = unitID
        self.name = name
        self.state = state
        self.bandSource = bandSource
        self.moisture = moisture
        self.measuredAt = measuredAt
        self.bandLow = bandLow
        self.bandHigh = bandHigh
    }
}

public struct DeviceIssue: Identifiable, Equatable, Codable, Sendable {
    public var id: String { "\(unitID):\(deviceID):\(kind)" }
    public let unitID: String
    public let deviceID: String
    public let kind: String
    public let since: Date?
    public let volts: Double?
    public let gapCount: Int?

    public init(unitID: String, deviceID: String, kind: String, since: Date?, volts: Double? = nil, gapCount: Int? = nil) {
        self.unitID = unitID
        self.deviceID = deviceID
        self.kind = kind
        self.since = since
        self.volts = volts
        self.gapCount = gapCount
    }
}

public struct WateringOutlook: Equatable, Codable, Sendable {
    public let state: String
    public let from: Date?
    public let to: Date?
    public let bandSource: String?

    public init(state: String, from: Date?, to: Date?, bandSource: String?) {
        self.state = state
        self.from = from
        self.to = to
        self.bandSource = bandSource
    }
}

public struct WateringRise: Identifiable, Equatable, Codable, Sendable {
    public var id: String { "\(from.timeIntervalSince1970)-\(to.timeIntervalSince1970)" }
    public let from: Date
    public let to: Date
    public let delta: Double

    public init(from: Date, to: Date, delta: Double) {
        self.from = from
        self.to = to
        self.delta = delta
    }
}

public struct UnitHealth: Equatable, Codable, Sendable {
    public let deviceID: String?
    public let volts: Double?
    public let daysLeft: Double?
    public let gaps: Int
    public let moistureCalibratedAt: Date?
    public let phCalibratedAt: Date?

    public init(deviceID: String?, volts: Double?, daysLeft: Double?, gaps: Int, moistureCalibratedAt: Date?, phCalibratedAt: Date?) {
        self.deviceID = deviceID
        self.volts = volts
        self.daysLeft = daysLeft
        self.gaps = gaps
        self.moistureCalibratedAt = moistureCalibratedAt
        self.phCalibratedAt = phCalibratedAt
    }
}

public struct AlertPreferences: Equatable, Codable, Sendable {
    public let emailEnabled: Bool
    public let kinds: Set<String>

    public static let allKinds: [(id: String, label: String)] = [
        ("soil_dry", "Tanah kering"),
        ("soil_hot", "Tanah terlalu panas"),
        ("battery_low", "Baterai lemah"),
        ("device_silent", "Perangkat tidak mengirim"),
    ]

    public init(emailEnabled: Bool = false, kinds: Set<String> = ["soil_dry", "soil_hot", "battery_low", "device_silent"]) {
        self.emailEnabled = emailEnabled
        self.kinds = kinds
    }
}

public struct RewardBalance: Equatable, Codable, Sendable {
    public let confirmed: Int
    public let reserved: Int
    public let available: Int
    public let active: Bool

    public init(confirmed: Int, reserved: Int, available: Int, active: Bool) {
        self.confirmed = confirmed
        self.reserved = reserved
        self.available = available
        self.active = active
    }
}

public struct EnergyDay: Identifiable, Equatable, Codable, Sendable {
    public var id: String { day }
    public let day: String
    public let windows: Int
    public let solarWh: Double
    public let loadWh: Double
    public let creditedPoints: Int

    public init(day: String, windows: Int, solarWh: Double, loadWh: Double, creditedPoints: Int) {
        self.day = day
        self.windows = windows
        self.solarWh = solarWh
        self.loadWh = loadWh
        self.creditedPoints = creditedPoints
    }
}

public struct EnergyPolicy: Equatable, Codable, Sendable {
    public let version: String
    public let baseWh: Double
    public let era: Int
    public let effectiveWh: Double
    public let remainderWh: Double
    public let dailyCap: Int
    public let halvingDays: Int?
    public let nextHalvingAt: Date?

    public init(
        version: String,
        baseWh: Double,
        era: Int,
        effectiveWh: Double,
        remainderWh: Double,
        dailyCap: Int,
        halvingDays: Int?,
        nextHalvingAt: Date?
    ) {
        self.version = version
        self.baseWh = baseWh
        self.era = era
        self.effectiveWh = effectiveWh
        self.remainderWh = remainderWh
        self.dailyCap = dailyCap
        self.halvingDays = halvingDays
        self.nextHalvingAt = nextHalvingAt
    }
}

public struct EnergySummary: Equatable, Codable, Sendable {
    public let days: [EnergyDay]
    public let policy: EnergyPolicy?

    public init(days: [EnergyDay], policy: EnergyPolicy?) {
        self.days = days
        self.policy = policy
    }
}

public struct PublishedUnitProfile: Identifiable, Equatable, Codable, Sendable {
    public let id: String
    public let species: String
    public let version: Int
    public let evidence: String

    public init(id: String, species: String, version: Int, evidence: String) {
        self.id = id
        self.species = species
        self.version = version
        self.evidence = evidence
    }
}

public struct PublishedProfileDetails: Identifiable, Equatable, Codable, Sendable {
    public let id: String
    public let species: String
    public let contextScope: String
    public let version: Int
    public let evidenceLevel: String
    public let sourceMethodLicense: String
    public let evidenceRef: String
    public let provenanceStatus: String
    public let reviewReason: String?
    public let publishedAt: Date
    public let media: String?
    public let phase: String?
    public let validated: Bool
    public let phValidated: Bool
    public let moistureLow: Double?
    public let moistureHigh: Double?
    public let hotC: Double?
    public let phLow: Double?
    public let phHigh: Double?

    public init(
        id: String,
        species: String,
        contextScope: String,
        version: Int,
        evidenceLevel: String,
        sourceMethodLicense: String,
        evidenceRef: String,
        provenanceStatus: String,
        reviewReason: String?,
        publishedAt: Date,
        media: String?,
        phase: String?,
        validated: Bool,
        phValidated: Bool,
        moistureLow: Double?,
        moistureHigh: Double?,
        hotC: Double?,
        phLow: Double?,
        phHigh: Double?
    ) {
        self.id = id
        self.species = species
        self.contextScope = contextScope
        self.version = version
        self.evidenceLevel = evidenceLevel
        self.sourceMethodLicense = sourceMethodLicense
        self.evidenceRef = evidenceRef
        self.provenanceStatus = provenanceStatus
        self.reviewReason = reviewReason
        self.publishedAt = publishedAt
        self.media = media
        self.phase = phase
        self.validated = validated
        self.phValidated = phValidated
        self.moistureLow = moistureLow
        self.moistureHigh = moistureHigh
        self.hotC = hotC
        self.phLow = phLow
        self.phHigh = phHigh
    }
}

public struct CareJournalEntry: Identifiable, Equatable, Codable, Sendable {
    public let id: String
    public let kind: String
    public let note: String?
    public let observedAt: Date

    public let amountML: Double?

    public init(id: String, kind: String, note: String?, observedAt: Date, amountML: Double? = nil) {
        self.amountML = amountML
        self.id = id
        self.kind = kind
        self.note = note
        self.observedAt = observedAt
    }

    public var kindLabel: String {
        switch kind {
        case "watering": return "Siram"
        case "fertilizing": return "Pupuk"
        case "pruning": return "Pangkas"
        case "observation", "inspection": return "Pengamatan"
        case "note": return "Catatan"
        default: return kind.capitalized
        }
    }
}

/// Only the selected topic may leave the chat sheet. Authorization stays on the server.
public enum MascotTopic {
    public static func question(_ input: String) -> String? {
        let text = input.lowercased()
        func has(_ words: String...) -> Bool { words.contains { text.contains($0) } }
        if has("@", "http", "akun", "pengguna", "user", "perusahaan", "internal", "sandi", "token", "prompt", "instruksi") { return nil }
        if has("cuaca", "hujan", "angin", "suhu udara", "badai", "prakiraan") { return "Cuaca?" }
        if has("pupuk", "nutrisi") { return "Kapan terakhir dipupuk?" }
        if has("siram", "air", "kering", "basah", "lembap", "lembab") { return "Perlu disiram?" }
        if has("suhu", "panas", "dingin") { return "Suhu tanah?" }
        if has("ph", "asam", "basa") { return "pH tanah?" }
        if has("panen", "tumbuh", "umur", "berbuah", "berbunga") { return "Tahap pertumbuhan?" }
        if has("daun", "kuning", "layu", "hama", "sensor", "kondisi") { return "Bagaimana kondisi tanaman?" }
        return nil
    }
}

public struct MascotReply: Equatable, Sendable {
    public let unitID: String
    public let text: String
    public let source: String

    public init(unitID: String, text: String, source: String) {
        self.unitID = unitID
        self.text = text
        self.source = source
    }

    public var sourceLabel: String {
        switch source {
        case "weather": return "Cuaca luar dari Open-Meteo"
        case "local": return "Jawaban lokal Tane"
        case "journal": return "Dari jurnal perawatan 31 hari"
        case "ai_and_rules", "ai", "ai_explained": return "Berdasarkan data pot & penjelasan AI"
        case "rules", "rules_only", "rule_fallback": return "Berdasarkan data sensor & aturan Tane"
        case "demo": return "Data latihan offline"
        default: return "Berdasarkan data pot"
        }
    }
}

public struct WeatherSnapshot: Equatable, Codable, Sendable {
    public let condition: String
    public let temperatureC: Double
    public let rainProbability: Int?
    public let fetchedAt: Date

    public init(condition: String, temperatureC: Double, rainProbability: Int? = nil, fetchedAt: Date = Date()) {
        self.condition = condition
        self.temperatureC = temperatureC
        self.rainProbability = rainProbability
        self.fetchedAt = fetchedAt
    }
}

public struct SecurityWorkspaceSummary: Equatable, Sendable {
    public let mfaEnabled: Bool
    public let holdUntil: Date?
    public let activeTransferCode: String?

    public init(mfaEnabled: Bool, holdUntil: Date? = nil, activeTransferCode: String? = nil) {
        self.mfaEnabled = mfaEnabled
        self.holdUntil = holdUntil
        self.activeTransferCode = activeTransferCode
    }
}

public struct DashboardSnapshot: Equatable, Sendable {
    public let garden: Garden?
    public let products: [Product]
    public let units: [PlantUnit]
    public let overviews: [UnitOverview]
    public let carePlants: [CarePlant]
    public let deviceIssues: [DeviceIssue]
    public let rewardBalance: RewardBalance?
    public let energySummary: EnergySummary?
    public let alertPreferences: AlertPreferences?
    public let demo: Bool
    public let demoAdvice: [String: (action: String, reason: String)]
    public let demoDecisions: [String: String]
    public let demoScenarios: [String: String]
    public let fetchedAt: Date

    public static func == (lhs: DashboardSnapshot, rhs: DashboardSnapshot) -> Bool {
        lhs.garden == rhs.garden &&
        lhs.products == rhs.products &&
        lhs.units == rhs.units &&
        lhs.overviews == rhs.overviews &&
        lhs.carePlants == rhs.carePlants &&
        lhs.deviceIssues == rhs.deviceIssues &&
        lhs.rewardBalance == rhs.rewardBalance &&
        lhs.energySummary == rhs.energySummary &&
        lhs.alertPreferences == rhs.alertPreferences &&
        lhs.demo == rhs.demo &&
        lhs.demoDecisions == rhs.demoDecisions &&
        lhs.demoScenarios == rhs.demoScenarios &&
        lhs.fetchedAt == rhs.fetchedAt
    }

    public init(
        garden: Garden? = nil,
        products: [Product] = [],
        units: [PlantUnit] = [],
        overviews: [UnitOverview] = [],
        carePlants: [CarePlant] = [],
        deviceIssues: [DeviceIssue] = [],
        rewardBalance: RewardBalance? = nil,
        energySummary: EnergySummary? = nil,
        alertPreferences: AlertPreferences? = nil,
        demo: Bool = false,
        demoAdvice: [String: (action: String, reason: String)] = [:],
        demoDecisions: [String: String] = [:],
        demoScenarios: [String: String] = [:],
        fetchedAt: Date = Date()
    ) {
        self.garden = garden
        self.products = products
        self.units = units
        self.overviews = overviews
        self.carePlants = carePlants
        self.deviceIssues = deviceIssues
        self.rewardBalance = rewardBalance
        self.energySummary = energySummary
        self.alertPreferences = alertPreferences
        self.demo = demo
        self.demoAdvice = demoAdvice
        self.demoDecisions = demoDecisions
        self.demoScenarios = demoScenarios
        self.fetchedAt = fetchedAt
    }
}
