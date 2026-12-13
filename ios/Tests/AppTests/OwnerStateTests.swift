import XCTest
import TaneCore
@testable import Tane

@MainActor
final class OwnerStateTests: XCTestCase {
    func testMotionPreferenceAndFastSelection() async throws {
        XCTAssertTrue(TaneMotion.still(system: true, preference: false))
        XCTAssertTrue(TaneMotion.still(system: false, preference: true))
        XCTAssertFalse(TaneMotion.still(system: false, preference: false))
        XCTAssertNil(TaneMotion.element(reduced: true))
        let model = TaneAppModel()
        model.enterDemoMode()
        let pot = try XCTUnwrap(model.snapshot.units.last)
        model.selectedUnitID = pot.id
        for _ in 0..<30 {
            for tab in TaneTab.allCases { model.selectedTab = tab }
        }
        await model.loadUnitDetails(unitID: "other")
        XCTAssertEqual(model.selectedUnitID, pot.id)
        model.handleDeepLink(try XCTUnwrap(URL(string: "tane://pot/not-owned")))
        XCTAssertNil(model.deepLinkPotID)
        model.handleDeepLink(try XCTUnwrap(URL(string: "tane://pot/\(pot.id)")))
        XCTAssertEqual(model.selectedTab, .today)
        XCTAssertEqual(model.deepLinkPotID, pot.id)
        let invalid = await model.appendCareNote(unitID: pot.id, kind: "watering", note: "", amountML: 0)
        XCTAssertFalse(invalid)
        XCTAssertNil(model.journalByUnit[pot.id])
        await model.signOut()
    }

    func testWeeksAreDisjointAndCSVExcludesBadSamples() async {
        let now = Date()
        func sample(_ days: Double, _ valid: Bool = true) -> SensorReading {
            SensorReading(sensor: .moisture, quality: "ok", value: 43, at: now.addingTimeInterval(-86400 * days), synced: valid)
        }
        let outOfRange = SensorReading(sensor: .ph, quality: "ok", value: 15, at: sample(1).at)
        let report = WeekReport(readings: [sample(0), sample(2, false), sample(7), sample(14), sample(15), outOfRange], now: now)
        XCTAssertEqual(report.current.map(\.at), [sample(7).at])
        XCTAssertEqual(report.previous.map(\.at), [sample(14).at])
        XCTAssertNil(WeekReport.average([]))
        let csv = String(decoding: report.csv, as: UTF8.self)
        XCTAssertEqual(csv.components(separatedBy: "\r\n").count, 3)
        XCTAssertTrue(csv.contains("\(TaneDates.isoString(sample(7).at)),moisture,43.0,%"))
    }

    func testLearningRequiresMeasuredWaterings() async {
        let start = Date(timeIntervalSince1970: 1700000000)
        func sample(_ hour: Double, _ value: Double) -> SensorReading {
            SensorReading(sensor: .moisture, quality: "ok", value: value, at: start.addingTimeInterval(hour * 3600))
        }
        let samples = [sample(0, 30), sample(1, 40), sample(2, 45), sample(168, 28), sample(169, 38)]
        let journal = [0, 1, 2].map { i in
            CareJournalEntry(id: "c\(i)", kind: "inspection", note: "[sehat]", observedAt: start.addingTimeInterval(Double(i)))
        } + [0, 168, 200].map { hour in
            CareJournalEntry(id: "w\(hour)", kind: "watering", note: nil, observedAt: start.addingTimeInterval(Double(hour) * 3600))
        }
        let result = ObservationSummary(readings: samples, journal: journal)
        XCTAssertTrue(result.ready)
        XCTAssertEqual(result.waterings, 2)
        XCTAssertEqual(result.rise, 12.5)
        XCTAssertFalse(ObservationSummary(readings: Array(samples.dropLast()), journal: journal).ready)
    }

    func testDemoUndoAndLogoutClearAccountData() async throws {
        let model = TaneAppModel()
        model.enterDemoMode()
        let unit = try XCTUnwrap(model.snapshot.units.first)
        let url = try XCTUnwrap(Bundle.main.url(forResource: "demo-scenarios", withExtension: "json"))
        let fixture = try DemoCatalog.load(from: Data(contentsOf: url))
        XCTAssertEqual(model.snapshot.units, fixture.snapshot.units)
        let before = model.snapshot.overviews
        model.recordWateringWithUndo(unitID: unit.id, amountML: 125)
        model.undoPendingWatering()
        XCTAssertNil(model.pendingUndoUnitID)
        XCTAssertNil(model.journalByUnit[unit.id])
        XCTAssertEqual(model.snapshot.overviews, before)
        let saved = await model.appendCareNote(unitID: unit.id, kind: "watering", note: "Teras", amountML: 125)
        XCTAssertTrue(saved)
        model.generatedRecoveryCodes = ["fixture"]
        model.outlookByUnit[unit.id] = WateringOutlook(state: "learning", from: nil, to: nil, bandSource: nil)
        await model.signOut()
        XCTAssertEqual(model.route, .welcome)
        XCTAssertTrue(model.journalByUnit.isEmpty)
        XCTAssertTrue(model.outlookByUnit.isEmpty)
        XCTAssertNil(model.generatedRecoveryCodes)
        XCTAssertNil(OverviewCache.loadWidgetSummary())
    }
}
