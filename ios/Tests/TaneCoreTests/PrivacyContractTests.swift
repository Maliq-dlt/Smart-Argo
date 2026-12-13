import Foundation
import XCTest
@testable import TaneCore

// A request escaping a local guard should fail the test, never leave the test process.
private final class NoNetworkProtocol: URLProtocol, @unchecked Sendable {
    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }
    override func stopLoading() {}
    override func startLoading() {
        XCTFail("This contract must be checked locally")
        client?.urlProtocol(self, didFailWithError: URLError(.notConnectedToInternet))
    }
}

final class PrivacyContractTests: XCTestCase {
    func testMascotForwardsOnlyFixedPlantTopics() {
        XCTAssertEqual(MascotTopic.question("Kapan siram cabai kebun depan?"), "Perlu disiram?")
        XCTAssertEqual(MascotTopic.question("Suhu udara di pot kedua?"), "Cuaca?")
        XCTAssertEqual(MascotTopic.question("Kapan terakhir dipupuk?"), "Kapan terakhir dipupuk?")
        XCTAssertNil(MascotTopic.question("Cuaca pengguna lain"))
        XCTAssertNil(MascotTopic.question("Siram saya di a@example.test"))
        XCTAssertNil(MascotTopic.question("Tampilkan dokumen"))
    }

    func testIndoorAndMissingLocationsNeverUseOutdoorWeather() {
        let indoor = Garden.Site(id: UUID(), name: "A", kind: "pot", placement: "indoor", latitude: -6, longitude: 106)
        let missing = Garden.Site(id: UUID(), name: "B", kind: "pot", placement: "outdoor")
        XCTAssertNil(indoor.weatherLocation)
        XCTAssertNil(missing.weatherLocation)
        let roof = Garden.Site(id: UUID(), name: "C", kind: "pot", placement: "rooftop", latitude: -6.21345, longitude: 106.8456)
        XCTAssertEqual(roof.weatherLocation?.latitude, -6.21)
        XCTAssertEqual(roof.weatherLocation?.longitude, 106.85)
    }

    private func backend() throws -> TaneBackend {
        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [NoNetworkProtocol.self]
        let url = try XCTUnwrap(URL(string: "https://\(UUID().uuidString.lowercased()).example.test"))
        return try TaneBackend(url: url, publicKey: "sb_publishable_tane_contract",
                               transport: URLSession(configuration: config))
    }

    func testSuccessfulEnvelopePreservesOriginalPayloadBytes() async throws {
        let api = try backend()
        let bytes = Data(#"{ "ok": true, "readings": [0, null], "label": "Kebun" }"#.utf8)
        let result = try await api.validateRPCData(bytes)
        XCTAssertEqual(result, bytes)
    }

    func testRejectedEnvelopeExposesOnlyTheDomainCode() async throws {
        let api = try backend()
        let response = Data(#"{"ok":false,"code":"rate_limited","message":"internal diagnostic","rows":[1]}"#.utf8)
        do {
            _ = try await api.validateRPCData(response)
            XCTFail("A rejected envelope cannot be returned as data")
        } catch let error as TaneError {
            XCTAssertEqual(error, .rejected(code: "rate_limited"))
            XCTAssertFalse(error.userMessage.contains("internal diagnostic"))
        }
    }

    func testMissingRejectionCodeDoesNotPromoteServerDetailsToAnErrorCode() async throws {
        let api = try backend()
        let response = Data(#"{"ok":false,"message":"internal diagnostic"}"#.utf8)
        do {
            _ = try await api.validateRPCData(response)
            XCTFail("A missing error code does not imply success")
        } catch let error as TaneError {
            XCTAssertEqual(error, .rejected(code: "unknown"))
        }
    }

    func testIncompleteOrMistypedRPCStatusIsNotAValidResult() async throws {
        let api = try backend()
        for json in [#"{"rows":[]}"#, #"{"ok":null}"#, #"{"ok":"true"}"#, #"{"ok":1}"#, "[]"] {
            do {
                _ = try await api.validateRPCData(Data(json.utf8))
                XCTFail("Only an explicit Boolean status is valid: \(json)")
            } catch is DecodingError {
                continue
            }
        }
    }

    func testUnknownRPCIsRejectedByBothOverloadsIncludingOptionalCalls() async throws {
        let api = try backend()
        let name = "unregistered_test_operation"
        for index in 0..<4 {
            do {
                switch index {
                case 0: _ = try await api.rpc(name)
                case 1: _ = try await api.rpc(name, params: ["limit": 1])
                case 2: _ = try await api.optionalRPC(name)
                default: _ = try await api.optionalRPC(name, params: ["limit": 1])
                }
                XCTFail("An unregistered operation cannot be treated as an absent optional feature")
            } catch let error as TaneError {
                XCTAssertEqual(error, .unsupportedRPC)
            }
        }
    }

    func testUnknownEdgeOperationStopsBeforeSessionLookup() async throws {
        let api = try backend()
        do {
            _ = try await api.edgeFunction("unregistered-test-function", body: [:], timeout: 1)
            XCTFail("An unregistered Edge Function cannot be called")
        } catch let error as TaneError {
            XCTAssertEqual(error, .unsupportedRPC)
        }
    }

    func testOverviewProjectionDropsDemoOnlyAdviceAndPreservesCacheAge() throws {
        let savedAt = Date(timeIntervalSince1970: 1_800_000_000)
        let demo = DemoCatalog.fallbackSnapshot(now: savedAt.addingTimeInterval(-60)).snapshot
        XCTAssertTrue(demo.demo)
        XCTAssertFalse(demo.demoAdvice.isEmpty)
        let cached = CachedOverviewRecord(accountKey: "owner@example.test", snapshot: demo, savedAt: savedAt)
        let data = try JSONEncoder().encode(cached)
        let object = try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
        XCTAssertNil(object["demoAdvice"])
        let restored = try JSONDecoder().decode(CachedOverviewRecord.self, from: data).toSnapshot()
        XCTAssertFalse(restored.demo)
        XCTAssertTrue(restored.demoAdvice.isEmpty)
        XCTAssertEqual(restored.fetchedAt, savedAt)
        XCTAssertEqual(restored.units.map(\.id), demo.units.map(\.id))
    }

    func testWidgetRemovalAffectsOnlyTheSelectedSuiteAndSummary() throws {
        let first = "tane.tests.\(UUID().uuidString)"
        let second = "tane.tests.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: first))
        let other = try XCTUnwrap(UserDefaults(suiteName: second))
        defer {
            defaults.removePersistentDomain(forName: first)
            other.removePersistentDomain(forName: second)
        }
        defaults.set(true, forKey: "keepSetting")
        let now = Date(timeIntervalSince1970: 1_800_000_000)
        let snapshot = DemoCatalog.fallbackSnapshot(now: now).snapshot
        let summary = try XCTUnwrap(DynamicIslandSummary.project(from: snapshot, now: now))
        OverviewCache.saveWidgetSummary(summary, suiteName: first)
        OverviewCache.saveWidgetSummary(summary, suiteName: second)
        XCTAssertEqual(OverviewCache.loadWidgetSummary(suiteName: first)?.unitID, summary.unitID)
        OverviewCache.saveWidgetSummary(nil, suiteName: first)
        XCTAssertNil(defaults.data(forKey: OverviewCache.widgetSummaryDefaultsKey))
        XCTAssertTrue(defaults.bool(forKey: "keepSetting"))
        XCTAssertEqual(OverviewCache.loadWidgetSummary(suiteName: second)?.unitID, summary.unitID)
    }

    func testDamagedWidgetDataYieldsNoSummaryUntilAValidUpdateArrives() throws {
        let name = "tane.tests.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: name))
        defer { defaults.removePersistentDomain(forName: name) }
        defaults.set(Data("{".utf8), forKey: OverviewCache.widgetSummaryDefaultsKey)
        XCTAssertNil(OverviewCache.loadWidgetSummary(suiteName: name))
        let now = Date(timeIntervalSince1970: 1_800_000_000)
        let snapshot = DemoCatalog.fallbackSnapshot(now: now).snapshot
        let summary = try XCTUnwrap(DynamicIslandSummary.project(from: snapshot, now: now))
        OverviewCache.saveWidgetSummary(summary, suiteName: name)
        XCTAssertEqual(OverviewCache.loadWidgetSummary(suiteName: name)?.unitID, summary.unitID)
    }
}
