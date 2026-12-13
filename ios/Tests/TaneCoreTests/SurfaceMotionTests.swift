import XCTest
@testable import TaneCore

final class SurfaceMotionTests: XCTestCase {
    func testIslandKeepsBothEndsTouchableInsideTheSafeArea() {
        for width: CGFloat in [320, 375, 393, 430, 768] {
            let folded = TaneIslandFrame(availableWidth: width, progress: 0)
            XCTAssertEqual(folded.width, 108)
            XCTAssertEqual(folded.height, 28)
            XCTAssertGreaterThanOrEqual(folded.width / 2, 44)
            XCTAssertEqual(folded.verticalInset * 2 + folded.height, 44)
            for step in 0...20 {
                let frame = TaneIslandFrame(availableWidth: width, progress: CGFloat(step) / 20)
                XCTAssertGreaterThanOrEqual(frame.height + 2 * frame.verticalInset, 44)
                XCTAssertLessThanOrEqual(frame.width, min(width - 28, 360))
            }
        }
    }

    func testMenuFollowsTriggerWithoutCrossingSafeEdges() {
        let bounds = CGRect(x: 12, y: 48, width: 296, height: 530)
        for y in [90, 340, 520] {
            let button = CGRect(x: 250, y: CGFloat(y), width: 48, height: 48)
            let menu = TaneMenuFrame(trigger: button, bounds: bounds, trailing: false, height: 366)
            XCTAssertTrue(bounds.contains(menu.rect))
            XCTAssertEqual(menu.above ? menu.rect.maxY : menu.rect.minY, menu.above ? button.minY : button.maxY)
            XCTAssertEqual(menu.rect.minX + menu.pivotX * menu.rect.width, button.midX, accuracy: 0.01)
        }
    }

    func testThreeOpeningsStayBoundedEvenWhenReversing() {
        let trigger = CGSize(width: 50, height: 50)
        let panel = CGSize(width: 250, height: 200)
        for kind in [TaneOpening.stretch, .grow, .unfold] {
            let samples = (-1...101).map { kind.scale(trigger: trigger, panel: panel, progress: CGFloat($0) / 100) }
            XCTAssertEqual(samples.first?.width, 0.2)
            XCTAssertEqual(samples.first?.height, kind == .grow ? 0.25 : 0.055)
            XCTAssertEqual(samples.last, CGSize(width: 1, height: 1))
            XCTAssertTrue(zip(samples, samples.dropFirst()).allSatisfy {
                $0.width <= $1.width && $0.height <= $1.height
            })
        }
        let weather = TaneOpening.unfold.scale(trigger: trigger, panel: panel, progress: 0.5)
        XCTAssertGreaterThan(weather.width, weather.height)
    }

    func testStaggerDoesNotHideTheLastPlantInALongList() {
        XCTAssertEqual(SurfaceMotion.choiceReveal(order: 0, progress: 0.25), 0)
        XCTAssertGreaterThan(SurfaceMotion.choiceReveal(order: 0, progress: 0.45),
                             SurfaceMotion.choiceReveal(order: 2, progress: 0.45))
        XCTAssertEqual(SurfaceMotion.choiceReveal(order: 31, progress: 1), 1, accuracy: 0.0001)
    }

    func testWaterReturnsToMeasuredValueAndMissingReadingsStayMissing() {
        XCTAssertNil(SurfaceMotion.poolLevel(percent: nil, impact: 0.5))
        XCTAssertNil(SurfaceMotion.poolLevel(percent: .nan, impact: 1))
        XCTAssertEqual(SurfaceMotion.poolLevel(percent: 31, impact: 0), 0.31)
        XCTAssertEqual(SurfaceMotion.poolLevel(percent: 98, impact: 0.5), 1)
        XCTAssertEqual(SurfaceMotion.poolLevel(percent: 31, impact: 1), 0.31)
    }

    func testRhythmEntersAlongDiagonals() {
        XCTAssertEqual(SurfaceMotion.cellReveal(index: 24, elapsed: 0.032), 0)
        XCTAssertEqual(SurfaceMotion.cellReveal(index: 1, elapsed: 0.16), 0.5, accuracy: 0.001)
        XCTAssertEqual(SurfaceMotion.cellReveal(index: 167, elapsed: 1.248), 1)
    }
}
