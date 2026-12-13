import Foundation
import XCTest
@testable import TaneCore

final class IslandReadingTests: XCTestCase {
    private let now = Date(timeIntervalSince1970: 1_797_120_000)
    private let pot = PlantUnit(id: "pot", productID: "p1", name: "Cabai", crop: "Cabai")

    func testLatestPacketMustBeCurrentAndTrustedBeforeSuggestingCare() throws {
        let hot = SensorReading(sensor: .temperature, quality: "ok", value: 35, at: now)
        let dry = SensorReading(sensor: .moisture, quality: "ok", value: 20, at: now)
        let care = CarePlant(slotID: "s1", unitID: pot.id, name: pot.name, state: "below",
                             bandSource: "profile", moisture: 20, measuredAt: now)
        for flags in [["device_revoked", "battery_low"], ["stale"]] {
            let overview = UnitOverview(id: pot.id, at: now, alerts: flags, readings: [hot, dry])
            XCTAssertNil(overview.currentReading(for: .temperature, now: now))
            let snapshot = DashboardSnapshot(units: [pot], overviews: [overview], carePlants: [care])
            let summary = try XCTUnwrap(DynamicIslandSummary.project(from: snapshot, now: now))
            XCTAssertEqual(summary.tone, .stale)
            XCTAssertNil(summary.moisturePercent)
            XCTAssertNil(summary.temperatureC)
        }
        let old = UnitOverview(id: pot.id, at: now.addingTimeInterval(-5000), alerts: [], readings: [hot])
        XCTAssertNil(old.currentReading(for: .temperature, now: now))
        let bad = SensorReading(sensor: .temperature, quality: "ok", value: 39, at: now.addingTimeInterval(1), synced: false)
        let packet = UnitOverview(id: pot.id, at: now, alerts: [], readings: [hot, bad])
        XCTAssertNil(packet.currentReading(for: .temperature, now: now))
        let fresh = UnitOverview(id: pot.id, at: now, alerts: [], readings: [hot])
        XCTAssertEqual(fresh.currentReading(for: .temperature, now: now)?.value, 35)
    }

    func testBatteryAlertDoesNotShowStaleVoltage() throws {
        func summary(_ battery: BatteryReading) throws -> DynamicIslandSummary {
            let overview = UnitOverview(id: pot.id, at: now, alerts: ["battery_low"], readings: [], battery: battery)
            return try XCTUnwrap(DynamicIslandSummary.pinned(pot.id,
                in: DashboardSnapshot(units: [pot], overviews: [overview]), now: now))
        }
        XCTAssertEqual(try summary(BatteryReading(volts: 3.2, at: now.addingTimeInterval(-5000))).compactValue, "Lemah")
        XCTAssertEqual(try summary(BatteryReading(volts: 3.25, at: now)).compactValue, "3,2 V")
        XCTAssertEqual(try summary(BatteryReading(volts: 3.39, at: now)).compactValue, "3,3 V")
    }
}
