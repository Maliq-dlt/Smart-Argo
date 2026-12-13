import XCTest
import Foundation
@testable import TaneCore

final class ActivityChartsTests: XCTestCase {
    private let end = Date(timeIntervalSince1970: 1_800_000_000)
    private func reading(_ ago: Double, _ value: Double?, synced: Bool = true) -> SensorReading {
        SensorReading(sensor: .moisture, quality: "ok", value: value, at: end.addingTimeInterval(-ago), synced: synced)
    }

    func testCapsulesUseFixedWindowsAndPreserveMissingAndZero() {
        let data = [reading(86401, 20), reading(86400, 0), reading(86000, 12), reading(84600, 44),
                    reading(3600, 77, synced: false), reading(3200, nil), reading(2500, 101), reading(1, 73), reading(-1, 91)]
        let slots = ActivityRange(readings: data, sensor: .moisture, days: 1, end: end)
        XCTAssertEqual(slots.bins.count, 48)
        XCTAssertEqual(slots.bins[0]?.low, 0)
        XCTAssertEqual(slots.bins[0]?.high, 12)
        XCTAssertEqual(slots.bins[0]?.mean, 6)
        XCTAssertEqual(slots.bins[1]?.mean, 44)
        XCTAssertNil(slots.bins[46])
        XCTAssertEqual(slots.bins[47]?.mean, 73)
        XCTAssertEqual(ActivityRange(readings: data, sensor: .moisture, days: 7, end: end).bins.count, 42)
        XCTAssertEqual(ActivityRange(readings: data, sensor: .moisture, days: 30, end: end).bins.count, 30)
    }

    func testSevenLocalDatesAggregateOnlyMatchingTrustedHours() throws {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = try XCTUnwrap(TimeZone(identifier: "Asia/Jakarta"))
        let localEnd = calendar.startOfDay(for: end).addingTimeInterval(15 * 3600)
        let base = localEnd.addingTimeInterval(-3600)
        let data = [0.0, 40].map { SensorReading(sensor: .moisture, quality: "ok", value: $0, at: base) }
        let week = ActivityWeek(readings: data + [
            SensorReading(sensor: .ph, quality: "ok", value: 5, at: base),
            SensorReading(sensor: .moisture, quality: "ok", value: 80, at: localEnd.addingTimeInterval(3600)),
            SensorReading(sensor: .moisture, quality: "ok", value: 80, at: base.addingTimeInterval(-7 * 86400))
        ], sensor: .moisture, end: localEnd, calendar: calendar)
        XCTAssertEqual(week.days.count, 7)
        XCTAssertEqual(week.cells.count, 168)
        XCTAssertEqual(week.cells[6 * 24 + 14]?.mean, 20)
        XCTAssertEqual(week.cells.compactMap { $0 }.count, 1)
        XCTAssertEqual(week.days[6], calendar.startOfDay(for: localEnd))
    }

    func testDailySummaryWeightsSamplesAndKeepsEmptyDaysSeparateAtMidnight() {
        let midnight = Calendar.current.startOfDay(for: end)
        let data = [reading(0, 90), reading(1, 0), reading(2, 30), reading(3601, 60)].map {
            SensorReading(sensor: .moisture, quality: "ok", value: $0.value, at: midnight.addingTimeInterval($0.at.timeIntervalSince(end)))
        }
        let week = ActivityWeek(readings: data, sensor: .moisture, end: midnight)
        XCTAssertNil(week.summary(day: 5))
        XCTAssertEqual(week.summary(day: 6)?.count, 3)
        XCTAssertEqual(week.summary(day: 6)?.mean, 30)
        XCTAssertEqual(week.hourlyMeans[23], 15)
        XCTAssertEqual(week.hourlyMeans[22], 60)
        XCTAssertNil(week.hourlyMeans[0])
    }

    func testFlatAndRaisedCellsAgreeWithTouchProjectionAtBothRotationLimits() {
        for pose in [0.0, 1.0] {
            for yaw in [-0.9, 0.5] {
                let scene = RhythmProjection(size: CGSize(width: 288, height: 198), lift: pose, yaw: yaw)
                for index in [0, 23, 84, 144, 167] {
                    let p = scene.point(index: index, x: 0.5, z: 0.5, level: 0.5)
                    XCTAssertTrue(CGRect(origin: .zero, size: scene.size).contains(p))
                    XCTAssertEqual(scene.nearest(to: p, heights: Array(repeating: 0.5, count: 168)), index)
                }
                XCTAssertNil(scene.nearest(to: CGPoint(x: -50, y: -50), heights: Array(repeating: 0.5, count: 168)))
            }
        }
    }
}
