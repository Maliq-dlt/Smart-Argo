import Foundation

/// Persists the last owner telemetry overview locally so offline launches display cached pot data
/// with an honest "Offline · Terakhir diperbarui ..." timestamp, and feeds the Home Screen Widget.
public struct CachedOverviewRecord: Codable, Equatable, Sendable {
    public let accountKey: String
    public let products: [Product]
    public let units: [PlantUnit]
    public let overviews: [UnitOverview]
    public let carePlants: [CarePlant]
    public let deviceIssues: [DeviceIssue]
    public let rewardBalance: RewardBalance?
    public let energySummary: EnergySummary?
    public let alertPreferences: AlertPreferences?
    public let savedAt: Date

    public init(accountKey: String, snapshot: DashboardSnapshot, savedAt: Date = Date()) {
        self.accountKey = accountKey
        self.products = snapshot.products
        self.units = snapshot.units
        self.overviews = snapshot.overviews
        self.carePlants = snapshot.carePlants
        self.deviceIssues = snapshot.deviceIssues
        self.rewardBalance = snapshot.rewardBalance
        self.energySummary = snapshot.energySummary
        self.alertPreferences = snapshot.alertPreferences
        self.savedAt = savedAt
    }

    public func toSnapshot() -> DashboardSnapshot {
        DashboardSnapshot(
            garden: nil,
            products: products,
            units: units,
            overviews: overviews,
            carePlants: carePlants,
            deviceIssues: deviceIssues,
            rewardBalance: rewardBalance,
            energySummary: energySummary,
            alertPreferences: alertPreferences,
            demo: false,
            fetchedAt: savedAt
        )
    }
}

public enum OverviewCache: Sendable {
    public static let widgetSuite = "group.id.smartagro.tane"
    public static let widgetSummaryDefaultsKey = "tane.widget.latestSummary"

    private static func defaultURL() -> URL? {
        guard let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first else {
            return nil
        }
        let folder = dir.appendingPathComponent("Tane", isDirectory: true)
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        return folder.appendingPathComponent("overview-cache.json")
    }

    public static func save(_ record: CachedOverviewRecord, to url: URL? = nil) {
        guard let target = url ?? defaultURL() else { return }
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .iso8601
        guard let data = try? encoder.encode(record) else { return }
        try? data.write(to: target, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
    }

    public static func load(for accountKey: String, from url: URL? = nil) -> CachedOverviewRecord? {
        guard let target = url ?? defaultURL(),
              let data = try? Data(contentsOf: target)
        else { return nil }
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .iso8601
        guard let record = try? decoder.decode(CachedOverviewRecord.self, from: data),
              record.accountKey.lowercased() == accountKey.lowercased()
        else { return nil }
        return record
    }

    public static func clear(at url: URL? = nil) {
        guard let target = url ?? defaultURL() else { return }
        try? FileManager.default.removeItem(at: target)
        saveWidgetSummary(nil)
        UserDefaults.standard.removeObject(forKey: widgetSummaryDefaultsKey)
    }

    public static func saveWidgetSummary(_ summary: DynamicIslandSummary?, suiteName: String? = widgetSuite) {
        let defaults = suiteName.flatMap { UserDefaults(suiteName: $0) } ?? UserDefaults.standard
        guard let summary else {
            defaults.removeObject(forKey: widgetSummaryDefaultsKey)
            return
        }
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .iso8601
        if let data = try? encoder.encode(summary) {
            defaults.set(data, forKey: widgetSummaryDefaultsKey)
        }
    }

    public static func loadWidgetSummary(suiteName: String? = widgetSuite) -> DynamicIslandSummary? {
        let defaults = suiteName.flatMap { UserDefaults(suiteName: $0) } ?? UserDefaults.standard
        guard let data = defaults.data(forKey: widgetSummaryDefaultsKey) else { return nil }
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .iso8601
        return try? decoder.decode(DynamicIslandSummary.self, from: data)
    }
}
