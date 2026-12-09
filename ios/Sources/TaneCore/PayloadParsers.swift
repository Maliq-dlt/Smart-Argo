import CoreFoundation
import Foundation

/// Pure, strict JSON payload parsers matching Android `Models.kt`, `CareModels.kt`, and `OwnerBackend.kt`.
public enum PayloadParsers: Sendable {
    private static func rootObject(_ data: Data) throws -> [String: Any] {
        guard let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            throw TaneError.invalidResponse
        }
        return obj
    }

    private static func requireOK(_ obj: [String: Any]) throws {
        guard (obj["ok"] as? Bool) == true else {
            let code = (obj["code"] as? String) ?? "unknown"
            throw TaneError.rejected(code: code)
        }
    }

    private static func nonEmptyString(_ obj: [String: Any], _ key: String, max: Int = 240) throws -> String {
        guard let raw = obj[key] as? String else { throw TaneError.invalidResponse }
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, raw.count <= max else { throw TaneError.invalidResponse }
        return raw
    }

    private static func optionalString(_ obj: [String: Any], _ key: String, max: Int = 240) -> String? {
        guard let raw = obj[key] as? String, !raw.isEmpty, raw.count <= max else { return nil }
        return raw
    }

    private static func doubleVal(_ raw: Any?) -> Double? {
        guard let n = raw as? NSNumber, CFGetTypeID(n) != CFBooleanGetTypeID(), n.doubleValue.isFinite else { return nil }
        return n.doubleValue
    }

    private static func intVal(_ raw: Any?) -> Int? {
        guard let d = doubleVal(raw), d == floor(d) else { return nil }
        return Int(exactly: d)
    }

    private static func dateVal(_ obj: [String: Any], _ key: String) -> Date? {
        guard let raw = obj[key] as? String else { return nil }
        return TaneDates.parseISO(raw)
    }

    public static func parseProducts(_ data: Data) throws -> [Product] {
        let obj = try rootObject(data)
        try requireOK(obj)
        guard let rows = obj["products"] as? [[String: Any]] else { throw TaneError.invalidResponse }
        return try rows.map { row in
            let id = try nonEmptyString(row, "product_id", max: 64)
            let serial = try nonEmptyString(row, "serial_public", max: 120)
            let variant = try nonEmptyString(row, "variant", max: 64)
            return Product(id: id, serial: serial, variant: variant, ownershipStart: dateVal(row, "start_at"))
        }
    }

    public static func parseUnits(_ data: Data) throws -> [PlantUnit] {
        let obj = try rootObject(data)
        try requireOK(obj)
        guard let rows = obj["units"] as? [[String: Any]] else { throw TaneError.invalidResponse }
        var out: [PlantUnit] = []
        for row in rows {
            if let archived = row["archived_at"], !(archived is NSNull) { continue }
            let id = try nonEmptyString(row, "unit_id", max: 64)
            let productID = try nonEmptyString(row, "product_id", max: 64)
            let name = try nonEmptyString(row, "location_label", max: 120)
            let crop = try nonEmptyString(row, "species_variety", max: 160)
            let profileVersionID = optionalString(row, "profile_version_id", max: 64)
            let profileVersion = intVal(row["profile_version"])
            out.append(PlantUnit(
                id: id,
                productID: productID,
                name: name,
                crop: crop,
                profileVersionID: profileVersionID,
                profileVersion: profileVersion
            ))
        }
        return out
    }

    private static func parseReading(_ row: [String: Any]) -> SensorReading? {
        guard let sensorRaw = row["sensor_id"] as? String,
              let sensor = SensorKind(rawValue: sensorRaw),
              let quality = row["quality_status"] as? String,
              let measuredAt = dateVal(row, "measured_at")
        else { return nil }

        let rawVal = doubleVal(row["value_nullable"])
        let value: Double?
        if quality == "ok" {
            guard let rawVal, sensor.validRange.contains(rawVal) else { return nil }
            value = rawVal
        } else {
            value = nil
        }
        let clock = (row["clock_status"] as? String) ?? "synced"
        let id = optionalString(row, "id", max: 64) ?? "\(sensorRaw)-\(measuredAt.timeIntervalSince1970)"
        let err = quality == "error" ? optionalString(row, "error_message", max: 240) : nil
        return SensorReading(
            id: id,
            sensor: sensor,
            quality: quality,
            value: value,
            at: measuredAt,
            synced: clock == "synced",
            receivedAt: dateVal(row, "received_at"),
            error: err
        )
    }

    public static func parseUnitOverviews(_ data: Data) throws -> [UnitOverview] {
        let obj = try rootObject(data)
        try requireOK(obj)
        guard let rows = obj["units"] as? [[String: Any]] else { throw TaneError.invalidResponse }
        return try rows.map { row in
            let id = try nonEmptyString(row, "unit_id", max: 64)
            let alerts = (row["alerts"] as? [String]) ?? []
            let sensorsRaw = (row["sensors"] as? [[String: Any]]) ?? []
            let readings = sensorsRaw.compactMap(parseReading)
            let assessment = (row["assessment"] as? [String: Any])?["state"] as? String
            var battery: BatteryReading?
            if let b = row["battery"] as? [String: Any],
               let volts = doubleVal(b["voltage"]), (2.5...4.5).contains(volts),
               let batAt = dateVal(b, "measured_at") {
                battery = BatteryReading(volts: volts, at: batAt)
            }
            return UnitOverview(
                id: id,
                at: dateVal(row, "last_packet_at"),
                alerts: alerts,
                readings: readings,
                assessmentState: assessment,
                battery: battery
            )
        }
    }

    public static func parseHistory(_ data: Data) throws -> [SensorReading] {
        let obj = try rootObject(data)
        try requireOK(obj)
        guard let rows = obj["readings"] as? [[String: Any]] else { throw TaneError.invalidResponse }
        return rows.compactMap { row in
            let source = row["source"] as? String
            guard let clock = row["clock_status"] as? String else { return nil }
            guard source == "device", ["synced", "unsynced"].contains(clock) else { return nil }
            return parseReading(row)
        }
    }

    public static func parseCareOverview(_ data: Data) throws -> (plants: [CarePlant], issues: [DeviceIssue]) {
        let obj = try rootObject(data)
        try requireOK(obj)
        let allowedStates: Set<String> = ["below", "ok", "above", "learning", "no_device", "no_reading"]
        let allowedSources: Set<String> = ["own_pattern", "profile"]

        let rawPlants = (obj["plants"] as? [[String: Any]]) ?? []
        let plants: [CarePlant] = try rawPlants.map { row in
            let slotID = try nonEmptyString(row, "slot_id", max: 64)
            let name = try nonEmptyString(row, "name", max: 120)
            let state = try nonEmptyString(row, "state", max: 40)
            guard allowedStates.contains(state) else { throw TaneError.invalidResponse }
            let source = optionalString(row, "band_source", max: 40)
            if let source, !allowedSources.contains(source) { throw TaneError.invalidResponse }

            var bandLow: Double?
            var bandHigh: Double?
            if let arr = row["band"] as? [Any], arr.count == 2,
               let lo = doubleVal(arr[0]), let hi = doubleVal(arr[1]),
               (0.0...100.0).contains(lo), (0.0...100.0).contains(hi), lo < hi {
                bandLow = lo
                bandHigh = hi
            }
            return CarePlant(
                slotID: slotID,
                unitID: optionalString(row, "unit_id", max: 64),
                name: name,
                state: state,
                bandSource: source,
                moisture: doubleVal(row["moisture"]),
                measuredAt: dateVal(row, "measured_at"),
                bandLow: bandLow,
                bandHigh: bandHigh
            )
        }

        let rawIssues = ((obj["devices"] as? [String: Any])?["issues"] as? [[String: Any]]) ?? []
        let issues: [DeviceIssue] = rawIssues.compactMap { row in
            guard let kind = optionalString(row, "kind", max: 40),
                  let unitID = optionalString(row, "unit_id", max: 64),
                  let deviceID = optionalString(row, "device_id", max: 64)
            else { return nil }
            let detail = row["detail"] as? [String: Any]
            return DeviceIssue(
                unitID: unitID,
                deviceID: deviceID,
                kind: kind,
                since: dateVal(row, "since"),
                volts: doubleVal(detail?["volts"]),
                gapCount: intVal(detail?["count"])
            )
        }

        return (plants, issues)
    }

    public static func parseRewardBalance(_ data: Data) throws -> RewardBalance {
        let obj = try rootObject(data)
        try requireOK(obj)
        guard let bal = obj["balance"] as? [String: Any],
              let confirmed = intVal(bal["confirmed_points"]),
              let reserved = intVal(bal["reserved_points"]),
              let available = intVal(bal["available_points"]),
              confirmed >= 0, reserved >= 0, reserved <= confirmed, confirmed - reserved == available
        else { throw TaneError.invalidResponse }
        let active = (obj["policy"] as? [String: Any]) != nil
        return RewardBalance(confirmed: confirmed, reserved: reserved, available: available, active: active)
    }

    public static func parseEnergySummary(_ data: Data) throws -> EnergySummary {
        let obj = try rootObject(data)
        try requireOK(obj)
        guard let rawDays = obj["days"] as? [[String: Any]] else { throw TaneError.invalidResponse }
        let days: [EnergyDay] = try rawDays.map { row in
            EnergyDay(
                day: try nonEmptyString(row, "day", max: 16),
                windows: intVal(row["windows"]) ?? 0,
                solarWh: max(0, doubleVal(row["solar_wh"]) ?? 0),
                loadWh: max(0, doubleVal(row["load_wh"]) ?? 0),
                creditedPoints: intVal(row["credited_points"]) ?? 0
            )
        }
        var policy: EnergyPolicy?
        if let p = obj["policy"] as? [String: Any],
           let version = optionalString(p, "version", max: 120),
           let baseWh = doubleVal(p["wh_per_point"]), baseWh > 0,
           let effectiveWh = doubleVal(p["effective_wh_per_point"]), effectiveWh > 0 {
            policy = EnergyPolicy(
                version: version,
                baseWh: baseWh,
                era: intVal(p["era"]) ?? 0,
                effectiveWh: effectiveWh,
                remainderWh: max(0, doubleVal(p["remainder_wh"]) ?? 0),
                dailyCap: max(1, intVal(p["daily_cap"]) ?? 1),
                halvingDays: intVal(p["halving_days"]),
                nextHalvingAt: dateVal(p, "next_halving_at")
            )
        }
        return EnergySummary(days: days, policy: policy)
    }

    public static func parseAlertPreferences(_ data: Data) throws -> AlertPreferences {
        let obj = try rootObject(data)
        try requireOK(obj)
        guard let enabled = obj["email_enabled"] as? Bool,
              let kinds = obj["kinds"] as? [String]
        else { throw TaneError.invalidResponse }
        return AlertPreferences(emailEnabled: enabled, kinds: Set(kinds))
    }

    public static func parseWateringOutlook(_ data: Data) throws -> WateringOutlook {
        let obj = try rootObject(data)
        try requireOK(obj)
        guard let out = obj["outlook"] as? [String: Any] else { throw TaneError.invalidResponse }
        return WateringOutlook(
            state: try nonEmptyString(out, "state", max: 40),
            from: dateVal(out, "from"),
            to: dateVal(out, "to"),
            bandSource: optionalString(out, "band_source", max: 40)
        )
    }

    public static func parseWateringRises(_ data: Data) throws -> [WateringRise] {
        let obj = try rootObject(data)
        try requireOK(obj)
        let rows = (obj["rises"] as? [[String: Any]]) ?? []
        return rows.compactMap { row in
            guard let from = dateVal(row, "from"),
                  let to = dateVal(row, "to"),
                  let delta = doubleVal(row["delta"]), delta >= 5
            else { return nil }
            return WateringRise(from: from, to: to, delta: delta)
        }
    }

    public static func parseUnitHealth(_ data: Data) throws -> UnitHealth {
        let obj = try rootObject(data)
        try requireOK(obj)
        let batteryRows = (obj["battery"] as? [[String: Any]]) ?? []
        let latestVolts = batteryRows
            .compactMap { row -> (Date, Double)? in
                guard let at = dateVal(row, "at"), let v = doubleVal(row["volts"]) else { return nil }
                return (at, v)
            }
            .max(by: { $0.0 < $1.0 })?.1
        let cal = obj["calibration"] as? [String: Any]
        return UnitHealth(
            deviceID: optionalString(obj, "device_id", max: 64),
            volts: latestVolts,
            daysLeft: doubleVal(obj["battery_days_left"]),
            gaps: ((obj["upload_gaps"] as? [Any]) ?? []).count,
            moistureCalibratedAt: cal.flatMap { dateVal($0, "moisture_at") },
            phCalibratedAt: cal.flatMap { dateVal($0, "ph_at") }
        )
    }

    public static func parsePublishedProfiles(_ data: Data) throws -> [PublishedUnitProfile] {
        let obj = try rootObject(data)
        try requireOK(obj)
        let rows = (obj["profiles"] as? [[String: Any]]) ?? []
        return try rows.map { row in
            PublishedUnitProfile(
                id: try nonEmptyString(row, "id", max: 64),
                species: try nonEmptyString(row, "species_variety", max: 160),
                version: max(1, intVal(row["version"]) ?? 1),
                evidence: try nonEmptyString(row, "evidence_level", max: 240)
            )
        }
    }

    public static func parsePublishedProfileDetails(_ data: Data) throws -> PublishedProfileDetails {
        let obj = try rootObject(data)
        try requireOK(obj)
        guard let p = obj["profile"] as? [String: Any] else { throw TaneError.invalidResponse }
        let params = p["parameters_and_scope"] as? [String: Any]
        func medianOf(_ raw: Any?) -> Double? {
            guard let arr = raw as? [Any] else { return nil }
            let vals = arr.compactMap(doubleVal).sorted()
            guard !vals.isEmpty else { return nil }
            let mid = vals.count / 2
            return vals.count % 2 == 1 ? vals[mid] : (vals[mid - 1] + vals[mid]) / 2.0
        }
        var phLow: Double?
        var phHigh: Double?
        if let arr = params?["ph_range"] as? [Any], arr.count == 2 {
            phLow = doubleVal(arr[0])
            phHigh = doubleVal(arr[1])
        }
        return PublishedProfileDetails(
            id: try nonEmptyString(p, "id", max: 64),
            species: try nonEmptyString(p, "species_variety", max: 160),
            contextScope: try nonEmptyString(p, "context_scope", max: 1000),
            version: max(1, intVal(p["version"]) ?? 1),
            evidenceLevel: try nonEmptyString(p, "evidence_level", max: 240),
            sourceMethodLicense: try nonEmptyString(p, "source_method_license", max: 1000),
            evidenceRef: try nonEmptyString(p, "evidence_ref", max: 1000),
            provenanceStatus: try nonEmptyString(p, "provenance_status", max: 40),
            reviewReason: optionalString(p, "review_reason", max: 1000),
            publishedAt: dateVal(p, "published_at") ?? Date(),
            media: params.flatMap { optionalString($0, "media", max: 120) },
            phase: params.flatMap { optionalString($0, "phase", max: 120) },
            validated: (params?["validated"] as? Bool) == true,
            phValidated: (params?["ph_validated"] as? Bool) == true,
            moistureLow: medianOf(params?["needs_water"]),
            moistureHigh: medianOf(params?["drained"]),
            hotC: doubleVal(params?["hot_c"]),
            phLow: phLow,
            phHigh: phHigh
        )
    }

    public static func parseCareJournal(_ data: Data) throws -> [CareJournalEntry] {
        let obj = try rootObject(data)
        try requireOK(obj)
        guard let rows = obj["entries"] as? [[String: Any]] else { throw TaneError.invalidResponse }
        return try rows.map(parseJournalEntry)
    }

    static func parseJournalReceipt(_ data: Data, unitID: String) throws -> CareJournalEntry {
        let obj = try rootObject(data)
        guard let row = obj["entry"] as? [String: Any], row["unit_id"] as? String == unitID.lowercased() else { throw TaneError.invalidResponse }
        return try parseJournalEntry(row)
    }

    private static func parseJournalEntry(_ row: [String: Any]) throws -> CareJournalEntry {
        guard let at = dateVal(row, "observed_at") else { throw TaneError.invalidResponse }
        return CareJournalEntry(id: try nonEmptyString(row, "id"), kind: try nonEmptyString(row, "kind"),
                                note: optionalString(row, "notes", max: 2000), observedAt: at, amountML: doubleVal(row["amount_ml"]))
    }

    public static func parseWeather(_ data: Data) throws -> WeatherSnapshot {
        let obj = try rootObject(data)
        try requireOK(obj)
        guard let w = obj["weather"] as? [String: Any],
              let cond = optionalString(w, "condition", max: 80),
              let temp = doubleVal(w["tempC"]), (-100...70).contains(temp)
        else { throw TaneError.invalidResponse }
        return WeatherSnapshot(
            condition: cond,
            temperatureC: temp,
            rainProbability: intVal(w["rain_probability"]) ?? intVal(w["precipitation_probability"])
        )
    }

    public static func parseExplanation(_ data: Data, unitID: String, deviceID: String? = nil) throws -> MascotReply {
        let obj = try rootObject(data)
        try requireOK(obj)
        guard let snap = obj["snapshot"] as? [String: Any],
              let evidence = snap["evidence_ref"] as? [String: Any], evidence["unit_id"] as? String == unitID,
              deviceID == nil || evidence["device_id"] as? String == deviceID,
              let decision = snap["decision_payload"] as? [String: Any] else { throw TaneError.invalidResponse }
        let source = try nonEmptyString(decision, "source_mode")
        let ai = source == "ai_explained" ? decision["ai"] as? [String: Any] : nil
        let text = try optionalString(ai ?? [:], "answer", max: 1000)
            ?? optionalString(ai ?? [:], "explanation", max: 2000)
            ?? nonEmptyString(decision, "explanation", max: 8000)
        return MascotReply(unitID: unitID, text: text, source: source)
    }
}
