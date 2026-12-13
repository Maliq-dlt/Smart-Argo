import Foundation
import XCTest
@testable import TaneCore

/// Mirrors Android's IslandNewsTest: the in-app Notch Island must say the same thing on both phones.
final class IslandNewsTests: XCTestCase {
    private let now = Date(timeIntervalSince1970: 1_797_120_000)
    private let pot = PlantUnit(id: "a", productID: "p", name: "Cabai", crop: "Cabai")

    private func overview(_ id: String, heat: Double = 27, volts: Double = 3.9, moisture: Double = 52) -> UnitOverview {
        UnitOverview(id: id, at: now, alerts: [], readings: [
            SensorReading(sensor: .moisture, quality: "ok", value: moisture, at: now),
            SensorReading(sensor: .temperature, quality: "ok", value: heat, at: now),
        ], battery: BatteryReading(volts: volts, at: now))
    }

    func testHotAndPowerUseTheirOwnUnitsAndRespectPriorityAndPin() {
        let other = PlantUnit(id: "b", productID: "p", name: "Bawang", crop: "Bawang")
        let snapshot = DashboardSnapshot(units: [pot, other], overviews: [overview("a", volts: 3.25), overview("b", heat: 35)])
        let all = IslandFeed.items(snapshot: snapshot, now: now)
        XCTAssertEqual(all.map(\.kind), [.hot, .power])
        XCTAssertEqual(all.first?.value, "35°")
        XCTAssertEqual(all.last?.value, "3,2 V")
        XCTAssertEqual(IslandFeed.voltLabel(3.39), "3,3")
        XCTAssertEqual(IslandFeed.items(snapshot: snapshot, pinnedUnitID: "a", now: now).first?.unit.id, "a")
    }

    func testRevokedOrDelayedDataNeverShowsHeatWaterOrVoltage() {
        let revoked = UnitOverview(id: "a", at: now, alerts: ["device_revoked"], readings: overview("a", heat: 40).readings)
        XCTAssertEqual(IslandFeed.items(snapshot: DashboardSnapshot(units: [pot], overviews: [revoked]), now: now).first?.words, "Perangkat dicabut")
        let late = UnitOverview(id: "a", at: now.addingTimeInterval(-2 * 3600), alerts: [], readings: [])
        let stale = IslandFeed.items(snapshot: DashboardSnapshot(units: [pot], overviews: [late]), now: now).first
        XCTAssertEqual(stale?.kind, .stale)
        XCTAssertEqual(stale?.value, "2 jam")
    }

    func testAWateringNoteIsConfirmedUntilTheNextReading() {
        // Practice data carries a curated reference for cabai, so 8 % reads as dry.
        let snapshot = DashboardSnapshot(units: [pot], overviews: [overview("a", moisture: 8)], demo: true)
        let dry = IslandFeed.items(snapshot: snapshot, now: now).first
        XCTAssertEqual(dry?.kind, .water)
        XCTAssertEqual(dry?.headline, "Waktunya siram")
        XCTAssertEqual(dry?.nagi, true)
        let noted = IslandFeed.items(snapshot: snapshot, pendingWatering: ("a", now.addingTimeInterval(60)), now: now).first
        XCTAssertEqual(noted?.kind, .saved)
        XCTAssertEqual(noted?.value, "✓")
        XCTAssertEqual(noted?.announce, false)
        // A reading after the note ends the confirmation, so a still-dry pot asks again.
        let logged = CareJournalEntry(id: "n", kind: "watering", note: nil, observedAt: now.addingTimeInterval(-600), amountML: 250)
        XCTAssertEqual(IslandFeed.items(snapshot: snapshot, journal: ["a": [logged]], now: now).first?.kind, .water)
    }

    func testWateringPauseEndsAtThreeHoursAndIgnoresOtherCare() {
        let saved = CareJournalEntry(id: "n", kind: "watering", note: nil, observedAt: now, amountML: 120)
        let other = CareJournalEntry(id: "p", kind: "inspection", note: nil, observedAt: now, amountML: nil)
        let reading = overview("a", moisture: 31)
        XCTAssertFalse(IslandFeed.waitsForReading(overview: reading, unitID: "a", journal: [other],
                                                  pending: ("b", now), now: now))
        XCTAssertTrue(IslandFeed.waitsForReading(overview: reading, unitID: "a", journal: [saved],
                                                 now: now.addingTimeInterval(10799)))
        XCTAssertFalse(IslandFeed.waitsForReading(overview: reading, unitID: "a", journal: [saved],
                                                  now: now.addingTimeInterval(10800)))
    }

    func testAPotBehindTheFrontOneStillHoldsItsWaterWhileTheNoteWaits() {
        // The feed lists only the front pot and the alerts, so the held set is read from every pot.
        let hot = PlantUnit(id: "b", productID: "p", name: "Bawang", crop: "Bawang")
        let snapshot = DashboardSnapshot(units: [pot, hot], overviews: [overview("a", moisture: 8), overview("b", heat: 36)], demo: true)
        let pending: (unitID: String, at: Date) = ("a", now.addingTimeInterval(60))
        XCTAssertFalse(IslandFeed.items(snapshot: snapshot, pendingWatering: pending, now: now).contains { $0.unit.id == "a" })
        XCTAssertEqual(IslandFeed.wateringHeld(snapshot: snapshot, pendingWatering: pending, now: now), ["a#\(IslandKind.water.rawValue)"])
        XCTAssertEqual(IslandFeed.wateringHeld(snapshot: snapshot, now: now), [])
    }
}
