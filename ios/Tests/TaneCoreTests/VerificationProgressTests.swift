import XCTest
@testable import TaneCore

final class VerificationProgressTests: XCTestCase {
    func testWaitingStopsDuringInteractionAndResumesAfterwards() {
        var check = VerificationProgress()
        check.showInteraction(true, from: 0)
        check.timeout(from: 0)
        XCTAssertEqual(check.phase, .interactive)
        check.showInteraction(false, from: 0)
        check.timeout(from: 0)
        XCTAssertEqual(check.phase, .retry)
        XCTAssertTrue(check.finish(from: 0))
        XCTAssertFalse(check.finish(from: 0))
        check.fail(from: 0)
        XCTAssertEqual(check.phase, .finished)
    }

    func testRetryIsAvailableAfterAnInteractiveErrorAndRetiresPreviousCallbacks() {
        var check = VerificationProgress()
        check.showInteraction(true, from: 0)
        check.fail(from: 0)
        check.showInteraction(false, from: 0)
        XCTAssertEqual(check.phase, .retry)
        check.retry()
        check.retry()
        XCTAssertEqual(check.attempt, 1)
        check.showInteraction(true, from: 0)
        check.timeout(from: 0)
        check.fail(from: 0)
        XCTAssertFalse(check.finish(from: 0))
        XCTAssertEqual(check.phase, .waiting)
        XCTAssertTrue(check.finish(from: 1))
    }
}
