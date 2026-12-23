import Foundation

/// Exact parity with Android `Demo.kt` ("Mode latihan tanpa akun") using bundled `demo-scenarios.json`.
public enum DemoCatalog: Sendable {
    private static let epoch = TaneDates.parseISO("2026-11-15T00:00:00Z") ?? Date(timeIntervalSince1970: 1_763_164_800)

    private static let practiceNames = [
        "Cabai teras", "Cabai jendela", "Cabai sudut", "Cabai balkon", "Cabai rak atas",
        "Cabai pagar", "Cabai beranda", "Bawang rak", "Cabai halaman", "Cabai genteng",
    ]

    private static let practiceDays = [38, 62, 20, 47, 9, 66, 30, 41, 52, 14]
    private static let practiceSkies = ["berawan", "cerah", "hujan", "cerah", "mendung", "berawan", "cerah", "hujan", "berawan", "cerah"]

    public static func practicePotName(index: Int, crop: String) -> String {
        practiceNames.indices.contains(index) ? practiceNames[index] : "\(crop) \(index == .max ? index : index + 1)"
    }

    public static func practiceDay(unitID: String) -> Int {
        let index = Int(unitID.replacingOccurrences(of: "case-", with: "")) ?? 0
        return practiceDays[abs(index % practiceDays.count)]
    }

    public static func practiceWeather(unitID: String) -> String {
        let index = Int(unitID.replacingOccurrences(of: "case-", with: "")) ?? 0
        return practiceSkies[abs(index % practiceSkies.count)]
    }

    private struct ScenarioFile: Decodable {
        let name: String
        let profile: Profile
        let samples: [Sample]
        let result: ResultPayload

        struct Profile: Decodable { let crop: String }
        struct Sample: Decodable {
            let tH: Double
            let moisture: Double?
            let tempC: Double?
            let ph: Double?
            let valid: Bool

            enum CodingKeys: String, CodingKey {
                case tH = "t_h"
                case moisture
                case tempC = "temp_c"
                case ph
                case valid
            }
        }
        struct ResultPayload: Decodable {
            let decision: String?
            let action: String
            let reason: String
        }
    }

    /// Loads demo snapshot from raw JSON data (works on both iOS app bundle and macOS/iOS tests).
    public static func load(from data: Data, now: Date = Date()) throws -> (snapshot: DashboardSnapshot, histories: [String: [SensorReading]]) {
        let scenarios = try JSONDecoder().decode([ScenarioFile].self, from: data)
        var uniqueCrops: [String] = []
        for s in scenarios where !uniqueCrops.contains(s.profile.crop) {
            uniqueCrops.append(s.profile.crop)
        }

        let products: [Product] = uniqueCrops.enumerated().map { idx, _ in
            Product(id: "demo-\(idx)", serial: "LATIHAN-\(idx + 1)", variant: "single_pot")
        }

        var units: [PlantUnit] = []
        var overviews: [UnitOverview] = []
        var decisions: [String: String] = [:]
        var advice: [String: (action: String, reason: String)] = [:]
        var titles: [String: String] = [:]
        var histories: [String: [SensorReading]] = [:]

        // Shift scenario timestamps relative to `now` so demo pots read fresh and natural on any date.
        let latestRaw = scenarios.flatMap(\.samples).map(\.tH).max() ?? 0
        let baseShift = now.addingTimeInterval(-12 * 60).timeIntervalSince(epoch.addingTimeInterval(latestRaw * 3600))

        for (index, item) in scenarios.enumerated() {
            let unitID = "case-\(index)"
            let cropIdx = uniqueCrops.firstIndex(of: item.profile.crop) ?? 0
            units.append(PlantUnit(
                id: unitID,
                productID: products[cropIdx].id,
                name: practicePotName(index: index, crop: item.profile.crop),
                crop: item.profile.crop
            ))

            let scenarioReadings: [SensorReading] = item.samples.flatMap { sample -> [SensorReading] in
                let at = epoch.addingTimeInterval(sample.tH * 3600 + baseShift)
                let entries: [(SensorKind, Double?)] = [
                    (.moisture, sample.moisture),
                    (.temperature, sample.tempC),
                    (.ph, sample.ph),
                ]
                return entries.map { kind, val in
                    let quality = !sample.valid ? "error" : (val == nil ? "not_measured" : "ok")
                    return SensorReading(
                        id: "\(unitID)-\(kind.rawValue)-\(sample.tH)",
                        sensor: kind,
                        quality: quality,
                        value: sample.valid ? val : nil,
                        at: at,
                        synced: true
                    )
                }
            }

            let latest = Array(scenarioReadings.suffix(3))
            overviews.append(UnitOverview(
                id: unitID,
                at: latest.first?.at,
                alerts: [],
                readings: latest,
                assessmentState: nil,
                battery: BatteryReading(volts: 3.92 - Double(index % 4) * 0.08, at: latest.first?.at ?? now)
            ))
            decisions[unitID] = item.result.decision
            advice[unitID] = (item.result.action, item.result.reason)
            titles[unitID] = item.name

            let week = practiceWeek(from: scenarioReadings, seed: index)
            histories[unitID] = (week + scenarioReadings).sorted { $0.at > $1.at }
        }

        // Seed realistic demo energy days so Dompet Sinar works in practice mode too.
        let calendar = Calendar(identifier: .gregorian)
        let energyDays: [EnergyDay] = (0..<7).reversed().map { offset in
            let dayDate = calendar.date(byAdding: .day, value: -offset, to: now) ?? now
            let comps = calendar.dateComponents([.year, .month, .day], from: dayDate)
            let dayStr = String(format: "%04d-%02d-%02d", comps.year ?? 2026, comps.month ?? 12, comps.day ?? 9)
            let solar = 18.4 + Double((7 - offset) % 3) * 3.1
            let load = 11.2 + Double(offset % 2) * 1.4
            return EnergyDay(day: dayStr, windows: 24, solarWh: solar, loadWh: load, creditedPoints: Int((solar - load) * 2))
        }

        let snapshot = DashboardSnapshot(
            garden: nil,
            products: products,
            units: units,
            overviews: overviews,
            carePlants: [],
            deviceIssues: [],
            rewardBalance: RewardBalance(confirmed: 148, reserved: 20, available: 128, active: true),
            energySummary: EnergySummary(
                days: energyDays,
                policy: EnergyPolicy(
                    version: "latihan-v1",
                    baseWh: 10.0,
                    era: 0,
                    effectiveWh: 10.0,
                    remainderWh: 4.2,
                    dailyCap: 30,
                    halvingDays: 180,
                    nextHalvingAt: now.addingTimeInterval(48 * 86400)
                )
            ),
            alertPreferences: AlertPreferences(),
            demo: true,
            demoAdvice: advice,
            demoDecisions: decisions,
            demoScenarios: titles,
            fetchedAt: now
        )
        return (snapshot, histories)
    }

    /// Deterministic fallback snapshot if bundle resource is missing in a preview or minimal test host.
    public static func fallbackSnapshot(now: Date = Date()) -> (snapshot: DashboardSnapshot, histories: [String: [SensorReading]]) {
        let prod = Product(id: "demo-0", serial: "LATIHAN-1", variant: "single_pot")
        let units = [
            PlantUnit(id: "case-0", productID: prod.id, name: "Cabai balkon", crop: "Cabai"),
            PlantUnit(id: "case-1", productID: prod.id, name: "Cabai teras", crop: "Cabai"),
            PlantUnit(id: "case-2", productID: prod.id, name: "Bawang rak", crop: "Bawang merah"),
        ]
        let t = now.addingTimeInterval(-10 * 60)
        let overviews = [
            UnitOverview(id: "case-0", at: t, alerts: [], readings: [
                SensorReading(sensor: .moisture, quality: "ok", value: 34, at: t),
                SensorReading(sensor: .temperature, quality: "ok", value: 29.4, at: t),
                SensorReading(sensor: .ph, quality: "ok", value: 6.3, at: t),
            ], battery: BatteryReading(volts: 3.88, at: t)),
            UnitOverview(id: "case-1", at: t, alerts: [], readings: [
                SensorReading(sensor: .moisture, quality: "ok", value: 58, at: t),
                SensorReading(sensor: .temperature, quality: "ok", value: 27.1, at: t),
                SensorReading(sensor: .ph, quality: "ok", value: 6.4, at: t),
            ], battery: BatteryReading(volts: 3.96, at: t)),
            UnitOverview(id: "case-2", at: t, alerts: [], readings: [
                SensorReading(sensor: .moisture, quality: "ok", value: 64, at: t),
                SensorReading(sensor: .temperature, quality: "ok", value: 26.2, at: t),
                SensorReading(sensor: .ph, quality: "ok", value: 6.1, at: t),
            ], battery: BatteryReading(volts: 3.81, at: t)),
        ]
        var histories: [String: [SensorReading]] = [:]
        for (idx, ov) in overviews.enumerated() {
            histories[ov.id] = (practiceWeek(from: ov.readings, seed: idx) + ov.readings).sorted { $0.at > $1.at }
        }
        let snapshot = DashboardSnapshot(
            products: [prod],
            units: units,
            overviews: overviews,
            rewardBalance: RewardBalance(confirmed: 120, reserved: 0, available: 120, active: true),
            alertPreferences: AlertPreferences(),
            demo: true,
            demoAdvice: [
                "case-0": ("Siram hari ini", "Kelembapan mulai menyentuh batas kering cabai di 34%."),
                "case-1": ("Aman", "Kelembapan cabai berada nyaman di tengah pita perawatan."),
                "case-2": ("Aman", "Bawang merah cukup lembap dan suhu tanah sejuk."),
            ],
            demoScenarios: ["case-0": "Cabai kering ringan", "case-1": "Cabai stabil", "case-2": "Bawang sehat"],
            fetchedAt: now
        )
        return (snapshot, histories)
    }

    /// Seeded 7-day synthetic history curve running smoothly into the scenario's earliest sample.
    /// ponytail: synthetic shape for practice charts, labeled as practice data wherever displayed.
    public static func practiceWeek(from scenario: [SensorReading], seed: Int) -> [SensorReading] {
        guard let first = scenario.map(\.at).min() else { return [] }
        func startValue(_ sensor: SensorKind, fallback: Double) -> Double {
            scenario.first { $0.sensor == sensor && $0.at == first }?.value ?? fallback
        }

        var state = UInt64(bitPattern: Int64(seed * 7919 + 17))
        func nextUnit() -> Double {
            state = state &* 6364136223846793005 &+ 1442695040888963407
            return Double((state >> 33) & 0x7FFF_FFFF) / Double(0x7FFF_FFFF)
        }

        var moisture = startValue(.moisture, fallback: 55.0)
        let temperature = startValue(.temperature, fallback: 27.0)
        let ph = startValue(.ph, fallback: 6.4)
        let step: TimeInterval = 30 * 60
        let cutoff = first.addingTimeInterval(-7 * 86400)
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "Asia/Jakarta") ?? .current

        var out: [SensorReading] = []
        out.reserveCapacity(3 * 7 * 48)
        var at = first.addingTimeInterval(-step)
        while at >= cutoff {
            let comps = calendar.dateComponents([.hour, .minute], from: at)
            let hour = Double(comps.hour ?? 12) + Double(comps.minute ?? 0) / 60.0
            let sun = max(0.0, sin((hour - 6.0) / 12.0 * .pi))
            moisture += (0.12 + 0.95 * sun) * (0.85 + 0.3 * nextUnit())
            if moisture > 86.0 { moisture = 34.0 + 8.0 * nextUnit() }

            let hoursBefore = first.timeIntervalSince(at) / 3600.0
            let daily = 26.0 + 4.5 * sin((hour - 8.0) / 24.0 * 2.0 * .pi) + (nextUnit() - 0.5) * 0.6
            let tempVal = hoursBefore < 2.0 ? temperature + (daily - temperature) * (hoursBefore / 2.0) : daily
            let phVal = ph + (nextUnit() - 0.5) * 0.08

            out.append(SensorReading(id: "wk-m-\(at.timeIntervalSince1970)", sensor: .moisture, quality: "ok", value: (moisture * 10).rounded() / 10, at: at))
            out.append(SensorReading(id: "wk-t-\(at.timeIntervalSince1970)", sensor: .temperature, quality: "ok", value: (tempVal * 10).rounded() / 10, at: at))
            out.append(SensorReading(id: "wk-p-\(at.timeIntervalSince1970)", sensor: .ph, quality: "ok", value: (phVal * 100).rounded() / 100, at: at))
            at = at.addingTimeInterval(-step)
        }
        return out
    }
}
