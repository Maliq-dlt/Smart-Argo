import Foundation

/// Empty time intervals have no sample. A real zero still contributes to the mean.
public struct SensorBin: Equatable, Sendable {
    public private(set) var low: Double
    public private(set) var high: Double
    public private(set) var count = 1
    private var sum: Double
    public var mean: Double { sum / Double(count) }

    fileprivate init(_ value: Double) {
        low = value
        high = value
        sum = value
    }

    fileprivate static func add(_ value: Double, to bin: inout SensorBin?) {
        guard var result = bin else { bin = SensorBin(value); return }
        result.low = min(result.low, value)
        result.high = max(result.high, value)
        result.count += 1
        result.sum += value
        bin = result
    }
}

public struct ActivityRange: Sendable {
    public let start: Date
    public let end: Date
    public let width: TimeInterval
    public let bins: [SensorBin?]

    public init(readings: [SensorReading], sensor: SensorKind, days: Int, end: Date) {
        let duration = days == 1 ? 1 : days == 30 ? 30 : 7
        let count = duration == 1 ? 48 : duration == 7 ? 42 : 30
        let span = Double(duration) * 86400
        self.end = end
        start = end.addingTimeInterval(-span)
        width = span / Double(count)
        var result = [SensorBin?](repeating: nil, count: count)
        for sample in CareRules.chartSegments(readings: readings, sensor: sensor).joined() {
            guard let value = sample.value, sample.at >= start, sample.at < end else { continue }
            let index = Int(sample.at.timeIntervalSince(start) / width)
            SensorBin.add(value, to: &result[min(index, count - 1)])
        }
        bins = result
    }
}

public struct ActivityWeek: Sendable {
    public let days: [Date]
    public let cells: [SensorBin?]

    /// Daily statistics weight each reading once, even if the sensor reports at irregular intervals.
    public func summary(day: Int) -> (count: Int, mean: Double)? {
        guard days.indices.contains(day) else { return nil }
        let bins = cells[(day * 24)..<(day * 24 + 24)].compactMap { $0 }
        let count = bins.reduce(0) { $0 + $1.count }
        guard count > 0 else { return nil }
        let total = bins.reduce(0.0) { $0 + $1.mean * Double($1.count) }
        return (count, total / Double(count))
    }

    /// A typical hour weights each day equally, as on Android.
    public var hourlyMeans: [Double?] {
        (0..<24).map { hour in
            let values = days.indices.compactMap { cells[$0 * 24 + hour]?.mean }
            return values.isEmpty ? nil : values.reduce(0, +) / Double(values.count)
        }
    }

    /// Calendar dates rather than rolling 24-hour days. Folded DST hours share their local clock cell.
    public init(readings: [SensorReading], sensor: SensorKind, end: Date, calendar: Calendar = .current) {
        let finalDay = calendar.startOfDay(for: end.addingTimeInterval(-0.001))
        days = (-6...0).compactMap { calendar.date(byAdding: .day, value: $0, to: finalDay) }
        var result = [SensorBin?](repeating: nil, count: days.count * 24)
        for sample in CareRules.chartSegments(readings: readings, sensor: sensor).joined() {
            guard let value = sample.value, sample.at < end,
                  let day = days.firstIndex(of: calendar.startOfDay(for: sample.at)) else { continue }
            SensorBin.add(value, to: &result[day * 24 + calendar.component(.hour, from: sample.at)])
        }
        cells = result
    }
}

/// One projection for both drawing and selection. Each cell keeps its date and hour as the grid lifts.
public struct RhythmProjection: Sendable {
    public let size: CGSize
    public let lift: Double
    private let cosine: Double
    private let sine: Double
    private let radius: Double

    public init(size: CGSize, lift: Double, yaw: Double) {
        self.size = size
        self.lift = min(1, max(0, lift))
        cosine = cos(yaw)
        sine = sin(yaw)
        radius = min(size.width * 0.38, size.height * 0.54)
    }

    public func point(index: Int, x: Double, z: Double, level: Double) -> CGPoint {
        let hour = Double(index % 24) + x
        let day = Double(index / 24) + z
        let flatX = size.width * hour / 24
        let flatY = size.height * day / 7
        let across = hour / 12 - 1
        let depth = (3.5 - day) * 0.17
        let u = across * cosine + depth * sine
        let v = depth * cosine - across * sine
        let raisedX = size.width * 0.5 + u * radius
        let raisedY = size.height * 0.60 - (v * 0.48 + level * 0.46) * radius
        return CGPoint(x: flatX + (raisedX - flatX) * lift, y: flatY + (raisedY - flatY) * lift)
    }

    public func nearest(to point: CGPoint, heights: [Double]) -> Int? {
        guard CGRect(origin: .zero, size: size).contains(point) else { return nil }
        if lift == 0 {
            let index = Int(point.y * 7 / size.height) * 24 + Int(point.x * 24 / size.width)
            return heights.indices.contains(index) ? index : nil
        }
        var match: Int?
        var best = 20.0 * 20.0
        for i in heights.indices {
            let roof = self.point(index: i, x: 0.5, z: 0.5, level: heights[i])
            let dx = point.x - roof.x, dy = point.y - roof.y
            let distance = dx * dx + dy * dy
            if distance <= best { best = distance; match = i }
        }
        return match
    }
}
