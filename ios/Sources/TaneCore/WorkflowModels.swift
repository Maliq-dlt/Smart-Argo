import Foundation

// MARK: - Profile, Deletion & Security Models

public struct AccountDeletion: Equatable, Codable, Sendable {
    public let requestedAt: Date
    public let purgeAfter: Date
    public let released: [String]
    public let restorable: [String]

    public init(requestedAt: Date, purgeAfter: Date, released: [String], restorable: [String]) {
        self.requestedAt = requestedAt
        self.purgeAfter = purgeAfter
        self.released = released
        self.restorable = restorable
    }
}

public struct TotpEnrollment: Equatable, Sendable {
    public let id: String
    public let secret: String
    public let uri: String

    public init(id: String, secret: String, uri: String) {
        self.id = id
        self.secret = secret
        self.uri = uri
    }
}

public struct SecurityEvent: Identifiable, Equatable, Codable, Sendable {
    public var id: String { "\(kind)-\(createdAt.timeIntervalSince1970)-\(detail ?? "")" }
    public let kind: String
    public let detail: String?
    public let createdAt: Date

    public init(kind: String, detail: String?, createdAt: Date) {
        self.kind = kind
        self.detail = detail
        self.createdAt = createdAt
    }
}

public struct AccountSecurity: Equatable, Codable, Sendable {
    public let mfaEnabled: Bool
    public let holdUntil: Date?
    public let events: [SecurityEvent]

    public init(mfaEnabled: Bool, holdUntil: Date?, events: [SecurityEvent]) {
        self.mfaEnabled = mfaEnabled
        self.holdUntil = holdUntil
        self.events = events
    }
}

public struct RecoveryCodeStatus: Equatable, Codable, Sendable {
    public let total: Int
    public let remaining: Int
    public let createdAt: Date?

    public init(total: Int, remaining: Int, createdAt: Date?) {
        self.total = total
        self.remaining = remaining
        self.createdAt = createdAt
    }
}

// MARK: - Products, Units, Ownership & QR Models

public struct OwnedDevice: Identifiable, Equatable, Codable, Sendable {
    public let id: String
    public let productID: String
    public let unitID: String?
    public let status: String
    public let placedAt: Date?

    public init(id: String, productID: String, unitID: String?, status: String, placedAt: Date?) {
        self.id = id
        self.productID = productID
        self.unitID = unitID
        self.status = status
        self.placedAt = placedAt
    }
}

public struct OwnedUnitsWorkspace: Equatable, Codable, Sendable {
    public let active: [PlantUnit]
    public let archived: [PlantUnit]
    public let devices: [OwnedDevice]

    public init(active: [PlantUnit], archived: [PlantUnit], devices: [OwnedDevice]) {
        self.active = active
        self.archived = archived
        self.devices = devices
    }
}

public struct UnitLifecycleEvent: Identifiable, Equatable, Codable, Sendable {
    public var id: String { "\(action)-\(createdAt.timeIntervalSince1970)" }
    public let action: String
    public let createdAt: Date

    public init(action: String, createdAt: Date) {
        self.action = action
        self.createdAt = createdAt
    }
}

public struct ProductPublicStatus: Equatable, Codable, Sendable {
    public let serial: String
    public let variant: String
    public let registryStatus: String
    public let claimed: Bool
    public let issuerVerified: Bool

    public init(serial: String, variant: String, registryStatus: String, claimed: Bool, issuerVerified: Bool) {
        self.serial = serial
        self.variant = variant
        self.registryStatus = registryStatus
        self.claimed = claimed
        self.issuerVerified = issuerVerified
    }
}

public struct ProductScan: Equatable, Sendable {
    public let serial: String
    public let hasExtraParameters: Bool

    public init(serial: String, hasExtraParameters: Bool) {
        self.serial = serial
        self.hasExtraParameters = hasExtraParameters
    }

    /// Extracts only the public serial from a raw serial or product QR URL (matches Android `parseProductScan`).
    public static func parse(_ raw: String) throws -> ProductScan {
        let text = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty, text.count <= 2048 else { throw TaneError.rejected(code: "invalid_qr") }
        let serialPattern = #"^[A-Za-z0-9][A-Za-z0-9._-]{0,119}$"#
        if text.range(of: serialPattern, options: .regularExpression) != nil {
            return ProductScan(serial: text.uppercased(), hasExtraParameters: false)
        }
        guard let comps = URLComponents(string: text),
              let scheme = comps.scheme?.lowercased(), ["https", "http"].contains(scheme),
              let host = comps.host, !host.isEmpty,
              comps.user == nil, comps.password == nil,
              let items = comps.queryItems
        else { throw TaneError.rejected(code: "invalid_qr") }

        let serialItems = items.filter { $0.name == "serial" }
        guard serialItems.count == 1,
              let rawSerial = serialItems[0].value?.trimmingCharacters(in: .whitespacesAndNewlines),
              rawSerial.range(of: serialPattern, options: .regularExpression) != nil
        else { throw TaneError.rejected(code: "invalid_qr") }

        return ProductScan(serial: rawSerial.uppercased(), hasExtraParameters: items.contains { $0.name != "serial" })
    }
}

public struct ActivationChallenge: Equatable, Sendable {
    public let nonceID: String
    public let challenge: String
    public let expiresAt: Date

    public init(nonceID: String, challenge: String, expiresAt: Date) {
        self.nonceID = nonceID
        self.challenge = challenge
        self.expiresAt = expiresAt
    }
}

public struct TransferOffer: Equatable, Sendable {
    public let transferID: String
    public let code: String
    public let expiresAt: Date

    public init(transferID: String, code: String, expiresAt: Date) {
        self.transferID = transferID
        self.code = code
        self.expiresAt = expiresAt
    }
}

public struct OwnershipReceipt: Equatable, Sendable {
    public let productID: String
    public let ownershipID: String?
    public let idempotent: Bool

    public init(productID: String, ownershipID: String?, idempotent: Bool) {
        self.productID = productID
        self.ownershipID = ownershipID
        self.idempotent = idempotent
    }
}

public struct RecoveryEvidence: Equatable, Codable, Sendable {
    public let kind: String
    public let reference: String
    public let sha256: String?

    public static let allowedKinds: [(id: String, label: String)] = [
        ("receipt", "Struk / nota beli"),
        ("activation_card", "Kartu aktivasi"),
        ("serial_label", "Foto label nomor seri"),
        ("photo", "Foto kemasan atau faktur"),
        ("other", "Bukti pendukung lain"),
    ]

    public init(kind: String, reference: String, sha256: String? = nil) {
        self.kind = kind
        self.reference = reference
        self.sha256 = sha256
    }
}

public struct OwnershipRecovery: Identifiable, Equatable, Codable, Sendable {
    public let id: String
    public let serial: String
    public let statement: String
    public let status: String
    public let createdAt: Date

    public init(id: String, serial: String, statement: String, status: String, createdAt: Date) {
        self.id = id
        self.serial = serial
        self.statement = statement
        self.status = status
        self.createdAt = createdAt
    }
}

// MARK: - Rewards, Appeals, Chain Proofs & Community Knowledge

public struct RewardItem: Identifiable, Equatable, Codable, Sendable {
    public let id: String
    public let title: String
    public let cost: Int
    public let stock: Int
    public let reserved: Int
    public let availability: String

    public func canReserve(with balance: RewardBalance) -> Bool {
        availability == "available" && stock > reserved && balance.available >= cost
    }

    public init(id: String, title: String, cost: Int, stock: Int, reserved: Int, availability: String) {
        self.id = id
        self.title = title
        self.cost = cost
        self.stock = stock
        self.reserved = reserved
        self.availability = availability
    }
}

public struct Redemption: Identifiable, Equatable, Codable, Sendable {
    public let id: String
    public let title: String
    public let points: Int
    public let status: String
    public let at: Date
    public let reference: String?
    public let reason: String?

    public init(id: String, title: String, points: Int, status: String, at: Date, reference: String?, reason: String?) {
        self.id = id
        self.title = title
        self.points = points
        self.status = status
        self.at = at
        self.reference = reference
        self.reason = reason
    }
}

public struct LedgerEntry: Identifiable, Equatable, Codable, Sendable {
    public let id: String
    public let points: Int
    public let note: String
    public let at: Date

    public init(id: String, points: Int, note: String, at: Date) {
        self.id = id
        self.points = points
        self.note = note
        self.at = at
    }
}

public struct RewardWorkspace: Equatable, Codable, Sendable {
    public let balance: RewardBalance
    public let policySummary: String?
    public let catalog: [RewardItem]
    public let redemptions: [Redemption]
    public let ledger: [LedgerEntry]

    public init(balance: RewardBalance, policySummary: String?, catalog: [RewardItem], redemptions: [Redemption], ledger: [LedgerEntry]) {
        self.balance = balance
        self.policySummary = policySummary
        self.catalog = catalog
        self.redemptions = redemptions
        self.ledger = ledger
    }
}

public struct RewardCase: Identifiable, Equatable, Codable, Sendable {
    public let id: String
    public let kind: String
    public let status: String
    public let statement: String
    public let createdAt: Date

    public init(id: String, kind: String, status: String, statement: String, createdAt: Date) {
        self.id = id
        self.kind = kind
        self.status = status
        self.statement = statement
        self.createdAt = createdAt
    }
}

public struct ChainProof: Identifiable, Equatable, Codable, Sendable {
    public let id: String
    public let batchKind: String
    public let rootHash: String
    public let status: String
    public let createdAt: Date

    public init(id: String, batchKind: String, rootHash: String, status: String, createdAt: Date) {
        self.id = id
        self.batchKind = batchKind
        self.rootHash = rootHash
        self.status = status
        self.createdAt = createdAt
    }
}

public struct CommunityKnowledge: Equatable, Codable, Sendable {
    public let speciesID: Int
    public let sampleCount: Int
    public let medianIntervalDays: Double?
    public let moistureLow: Double?
    public let moistureHigh: Double?
    public let zone: String?

    public init(speciesID: Int, sampleCount: Int, medianIntervalDays: Double?, moistureLow: Double?, moistureHigh: Double?, zone: String?) {
        self.speciesID = speciesID
        self.sampleCount = sampleCount
        self.medianIntervalDays = medianIntervalDays
        self.moistureLow = moistureLow
        self.moistureHigh = moistureHigh
        self.zone = zone
    }
}

// MARK: - Activity Highlights & Zone Split (Parity with Android Highlights.kt)

public struct MoistureZoneSplit: Equatable, Sendable {
    public let dryPercent: Double
    public let okPercent: Double
    public let wetPercent: Double
    public let totalSamples: Int

    public init(dryPercent: Double, okPercent: Double, wetPercent: Double, totalSamples: Int) {
        self.dryPercent = dryPercent
        self.okPercent = okPercent
        self.wetPercent = wetPercent
        self.totalSamples = totalSamples
    }
}

public enum HighlightsEngine: Sendable {
    public static func zoneSplit(readings: [SensorReading], reference: MoistureReference?) -> MoistureZoneSplit? {
        guard let ref = reference else { return nil }
        let valid = readings.compactMap { r -> Double? in
            guard r.sensor == .moisture, r.quality == "ok", r.synced else { return nil }
            return r.value
        }
        guard valid.count >= 4 else { return nil }
        var dry = 0, ok = 0, wet = 0
        for v in valid {
            if v <= ref.low { dry += 1 }
            else if v >= ref.wet { wet += 1 }
            else { ok += 1 }
        }
        let n = Double(valid.count)
        return MoistureZoneSplit(
            dryPercent: Double(dry) / n,
            okPercent: Double(ok) / n,
            wetPercent: Double(wet) / n,
            totalSamples: valid.count
        )
    }

    public static func highlights(readings: [SensorReading], journal: [CareJournalEntry], reference: MoistureReference?) -> [String] {
        var out: [String] = []
        let moist = readings.compactMap { ($0.sensor == .moisture && $0.quality == "ok" && $0.synced) ? $0.value : nil }
        if let lo = moist.min(), let hi = moist.max(), moist.count >= 4 {
            out.append(String(format: "Kelembapan bergerak antara %.0f%% hingga %.0f%% (%d bacaan valid).", lo, hi, moist.count))
        }
        if let split = zoneSplit(readings: readings, reference: reference) {
            let pctOk = Int((split.okPercent * 100).rounded())
            out.append("\(pctOk)% waktu pot berada nyaman di dalam pita perawatan.")
        }
        let temps = readings.compactMap { ($0.sensor == .temperature && $0.quality == "ok" && $0.synced) ? $0.value : nil }
        if let maxT = temps.max(), maxT >= CareRules.soilHotThresholdC {
            out.append(String(format: "Suhu tanah sempat mencapai %.1f °C (di atas 35 °C).", maxT))
        }
        let waterings = journal.filter { $0.kind == "watering" }.count
        if waterings > 0 {
            out.append("\(waterings) kali siram tercatat di jurnal pot ini.")
        }
        return out
    }
}

// MARK: - ESP32 SoftAP Setup & Live ADC Calibration (Parity with Android DeviceSetup.kt)

public struct SoftAPCalibrationReading: Equatable, Sendable {
    public let moistureSaved: Bool
    public let moistureMv: Int?
    public let phMv: Int?
    public let moistureAt: String?
    public let phAt: String?

    public init(moistureSaved: Bool, moistureMv: Int?, phMv: Int?, moistureAt: String?, phAt: String?) {
        self.moistureSaved = moistureSaved
        self.moistureMv = moistureMv
        self.phMv = phMv
        self.moistureAt = moistureAt
        self.phAt = phAt
    }

    public static func parse(_ data: Data) -> SoftAPCalibrationReading? {
        guard let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              (obj["ok"] as? Bool) == true
        else { return nil }
        func mv(_ key: String) -> Int? {
            guard let n = obj[key] as? NSNumber else { return nil }
            let val = n.intValue
            return (0...5000).contains(val) ? val : nil
        }
        return SoftAPCalibrationReading(
            moistureSaved: (obj["moisture_saved"] as? Bool) == true,
            moistureMv: mv("moisture_mv"),
            phMv: mv("ph_mv"),
            moistureAt: (obj["moisture_at"] as? String)?.isEmpty == false ? obj["moisture_at"] as? String : nil,
            phAt: (obj["ph_at"] as? String)?.isEmpty == false ? obj["ph_at"] as? String : nil
        )
    }
}

public enum SoftAPRules: Sendable {
    public static func wifiFormError(ssid: String, password: String) -> String? {
        let ssidBytes = ssid.utf8.count
        guard (1...32).contains(ssidBytes) else { return "Nama Wi-Fi harus 1–32 byte UTF-8." }
        let passBytes = password.utf8.count
        if !password.isEmpty, !(8...63).contains(passBytes) {
            return "Sandi Wi-Fi harus kosong atau 8–63 byte UTF-8."
        }
        return nil
    }

    public static func calibrationWindow(_ samples: [Int], latest: Int?) -> [Int] {
        guard let latest else { return samples }
        return Array((samples + [latest]).suffix(4))
    }

    public static func isVoltageStable(_ samples: [Int], maxSpreadMv: Int = 15) -> Bool {
        guard samples.count >= 3, let lo = samples.min(), let hi = samples.max() else { return false }
        return (hi - lo) <= maxSpreadMv
    }

    public static func friendlySetupError(statusCode: Int, responseData: Data) -> String {
        if let obj = try? JSONSerialization.jsonObject(with: responseData) as? [String: Any],
           let code = obj["code"] as? String {
            switch code {
            case "adc_out_of_range":
                return "Tegangan sensor di luar rentang (100–2999 mV). Periksa sambungan sensor."
            case "invalid_span":
                return "Selisih dua titik kalibrasi terlalu kecil atau terbalik. Ulangi dari titik pertama."
            default:
                break
            }
        }
        return "Alat menolak permintaan (\(statusCode)). Periksa sensor dan ulangi."
    }
}

// MARK: - Additional Strict Payload Parsers

public extension PayloadParsers {
    static func parseAccountDeletion(_ data: Data) throws -> AccountDeletion? {
        guard let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            throw TaneError.invalidResponse
        }
        guard (obj["ok"] as? Bool) == true else { throw TaneError.rejected(code: (obj["code"] as? String) ?? "unknown") }
        guard let req = obj["deletion"] as? [String: Any] ?? (obj["requested_at"] != nil ? obj : nil),
              req["pending"] as? Bool == true,
              let reqStr = req["requested_at"] as? String,
              let purgeStr = req["purge_after"] as? String,
              let requestedAt = TaneDates.parseISO(reqStr),
              let purgeAfter = TaneDates.parseISO(purgeStr)
        else { return nil }
        return AccountDeletion(
            requestedAt: requestedAt,
            purgeAfter: purgeAfter,
            released: (req["released"] as? [String]) ?? [],
            restorable: (req["restorable"] as? [String]) ?? []
        )
    }

    static func parseAccountSecurity(_ data: Data) throws -> AccountSecurity {
        guard let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              (obj["ok"] as? Bool) == true
        else { throw TaneError.invalidResponse }
        let mfa = (obj["mfa_enabled"] as? Bool) == true
        let hold = (obj["hold_until"] as? String).flatMap(TaneDates.parseISO)
        let rawEvents = (obj["events"] as? [[String: Any]]) ?? []
        let events: [SecurityEvent] = rawEvents.compactMap { row in
            guard let kind = row["kind"] as? String,
                  let atStr = row["created_at"] as? String,
                  let at = TaneDates.parseISO(atStr)
            else { return nil }
            return SecurityEvent(kind: kind, detail: row["detail"] as? String, createdAt: at)
        }
        return AccountSecurity(mfaEnabled: mfa, holdUntil: hold, events: events)
    }

    static func parseRecoveryCodeStatus(_ data: Data) throws -> RecoveryCodeStatus {
        guard let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              (obj["ok"] as? Bool) == true
        else { throw TaneError.invalidResponse }
        return RecoveryCodeStatus(
            total: (obj["total"] as? Int) ?? 0,
            remaining: (obj["remaining"] as? Int) ?? 0,
            createdAt: (obj["created_at"] as? String).flatMap(TaneDates.parseISO)
        )
    }

    static func parseOwnedUnitsWorkspace(_ data: Data) throws -> OwnedUnitsWorkspace {
        guard let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              (obj["ok"] as? Bool) == true,
              let rows = obj["units"] as? [[String: Any]]
        else { throw TaneError.invalidResponse }

        var active: [PlantUnit] = []
        var archived: [PlantUnit] = []
        for row in rows {
            guard let id = row["unit_id"] as? String,
                  let productID = row["product_id"] as? String,
                  let name = row["location_label"] as? String,
                  let crop = row["species_variety"] as? String
            else { continue }
            let unit = PlantUnit(
                id: id,
                productID: productID,
                name: name,
                crop: crop,
                profileVersionID: row["profile_version_id"] as? String,
                profileVersion: row["profile_version"] as? Int
            )
            if let arch = row["archived_at"], !(arch is NSNull) {
                archived.append(unit)
            } else {
                active.append(unit)
            }
        }
        let devRows = (obj["devices"] as? [[String: Any]]) ?? []
        let devices: [OwnedDevice] = devRows.compactMap { row in
            guard let id = row["device_id"] as? String,
                  let prodID = row["product_id"] as? String,
                  let status = row["status"] as? String
            else { return nil }
            return OwnedDevice(
                id: id,
                productID: prodID,
                unitID: row["unit_id"] as? String,
                status: status,
                placedAt: (row["placed_at"] as? String).flatMap(TaneDates.parseISO)
            )
        }
        return OwnedUnitsWorkspace(active: active, archived: archived, devices: devices)
    }

    static func parseProductPublicStatus(_ data: Data) throws -> ProductPublicStatus {
        guard let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            throw TaneError.invalidResponse
        }
        guard (obj["ok"] as? Bool) == true else {
            throw TaneError.rejected(code: (obj["code"] as? String) ?? "not_registered")
        }
        guard let serial = obj["serial_public"] as? String,
              let variant = obj["variant"] as? String,
              let reg = obj["registry_status"] as? String,
              let claimed = obj["claimed"] as? Bool
        else { throw TaneError.invalidResponse }
        return ProductPublicStatus(
            serial: serial,
            variant: variant,
            registryStatus: reg,
            claimed: claimed,
            issuerVerified: (obj["issuer_verified"] as? Bool) == true
        )
    }

    static func parseRewardsWorkspace(_ data: Data) throws -> RewardWorkspace {
        let balance = try parseRewardBalance(data)
        guard let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            throw TaneError.invalidResponse
        }
        var policySummary: String?
        if let p = obj["policy"] as? [String: Any],
           let ver = p["version"] as? String,
           let cap = p["daily_point_cap"] as? Int {
            let rate = (p["effective_wh_per_point"] as? Double) ?? (p["wh_per_point"] as? Double) ?? 10
            policySummary = "\(ver) · \(String(format: "%.1f", rate)) Wh/token · Batas \(cap) token/hari"
        }
        let catalog: [RewardItem] = ((obj["catalog"] as? [[String: Any]]) ?? []).compactMap { row in
            guard let id = row["id"] as? String,
                  let title = row["title"] as? String,
                  let cost = row["point_cost"] as? Int,
                  let stock = row["stock_total"] as? Int,
                  let reserved = row["stock_reserved"] as? Int,
                  let avail = row["availability"] as? String
            else { return nil }
            return RewardItem(id: id, title: title, cost: cost, stock: stock, reserved: reserved, availability: avail)
        }
        let redemptions: [Redemption] = ((obj["redemptions"] as? [[String: Any]]) ?? []).compactMap { row in
            guard let id = row["id"] as? String,
                  let title = row["title"] as? String,
                  let pts = row["reserved_points"] as? Int,
                  let status = row["status"] as? String,
                  let atStr = (row["created_at"] as? String) ?? (row["requested_at"] as? String),
                  let at = TaneDates.parseISO(atStr)
            else { return nil }
            return Redemption(id: id, title: title, points: pts, status: status, at: at, reference: row["fulfillment_reference"] as? String, reason: row["compensation_reason"] as? String)
        }
        let ledger: [LedgerEntry] = ((obj["ledger"] as? [[String: Any]]) ?? []).compactMap { row in
            guard let id = row["id"] as? String,
                  let pts = row["signed_points"] as? Int,
                  let atStr = row["created_at"] as? String,
                  let at = TaneDates.parseISO(atStr)
            else { return nil }
            return LedgerEntry(id: id, points: pts, note: (row["note"] as? String) ?? (row["kind"] as? String) ?? "", at: at)
        }
        return RewardWorkspace(balance: balance, policySummary: policySummary, catalog: catalog, redemptions: redemptions, ledger: ledger)
    }

    static func parseChainProofs(_ data: Data) throws -> [ChainProof] {
        guard let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              (obj["ok"] as? Bool) == true
        else { throw TaneError.invalidResponse }
        let rows = (obj["proofs"] as? [[String: Any]]) ?? []
        return rows.compactMap { row in
            guard let id = row["event_key"] as? String,
                  let root = row["artifact_sha256"] as? String,
                  let kind = row["kind"] as? String, let status = row["status"] as? String,
                  let atStr = row["created_at"] as? String,
                  let at = TaneDates.parseISO(atStr)
            else { return nil }
            return ChainProof(
                id: id,
                batchKind: kind,
                rootHash: root,
                status: status,
                createdAt: at
            )
        }
    }

    static func parseCommunityKnowledge(_ data: Data, speciesID: Int) throws -> CommunityKnowledge? {
        guard let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              (obj["ok"] as? Bool) == true
        else { throw TaneError.invalidResponse }
        guard let zones = obj["zones"] as? [[String: Any]], obj["species_id"] as? Int == speciesID else { throw TaneError.invalidResponse }
        guard let zone = zones.max(by: { ($0["cycles"] as? Int ?? 0) < ($1["cycles"] as? Int ?? 0) }),
              let count = zone["cycles"] as? Int, count > 0 else { return nil }
        let moisture = zone["moisture"] as? [String: Any]
        return CommunityKnowledge(speciesID: speciesID, sampleCount: count,
            medianIntervalDays: (zone["watering_interval_days"] as? [String: Any])?["median"] as? Double,
            moistureLow: moisture?["low"] as? Double, moistureHigh: moisture?["high"] as? Double, zone: zone["zone"] as? String)
    }
}
