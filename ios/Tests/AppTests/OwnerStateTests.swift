import XCTest
import TaneCore
@testable import Tane

@MainActor
final class OwnerStateTests: XCTestCase {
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
