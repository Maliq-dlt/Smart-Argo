import Foundation
import XCTest
@testable import TaneCore

final class TaneCoreExpansionTests: XCTestCase {
    func testNewPlantsAreReadableButOnlyDrawnSpeciesCanBePlanted() throws {
        XCTAssertEqual(SpeciesCatalog.plantable.map(\.speciesID), [1, 2, 3])
        XCTAssertEqual(SpeciesCatalog.ofCrop("Bunga bokor").speciesID, 5)
        for id in [5, 101, 102, 103, 104, 105, 106] {
            let species = try XCTUnwrap(SpeciesCatalog.byCode(id))
            let cycle = Garden.Cycle(id: UUID(), slotID: UUID(), speciesID: id, plantNumber: 1,
                                     code: id * 1_000_000 + 1, nickname: "Milik ibu", plantedOn: "2026-12-01")
            XCTAssertEqual(cycle.cropName, species.name)
            XCTAssertEqual(cycle.tag, "\(species.tag)-1")
            XCTAssertFalse(species.curated)
            XCTAssertNil(species.scene)
            XCTAssertEqual(species.generic, id >= 101)
            XCTAssertFalse(SpeciesCatalog.ofCrop(species.name).generic)
        }
    }

    func testLiveReferenceRespectsCareBandAndNeverFabricatesOwnPatternPH() {
        let cabai = SpeciesCatalog.byCode(1)
        let ownPatternPlant = CarePlant(
            slotID: "slot-1",
            unitID: "unit-1",
            name: "Cabai balkon",
            state: "ok",
            bandSource: "own_pattern",
            moisture: 52,
            measuredAt: Date(),
            bandLow: 36,
            bandHigh: 68
        )
        let ref = CareRules.liveReference(species: cabai, plant: ownPatternPlant, demo: false)
        XCTAssertEqual(ref?.low, 36)
        XCTAssertEqual(ref?.wet, 68)
        XCTAssertNil(ref?.ph, "own_pattern must not fabricate an unverified pH band")

        let profilePlant = CarePlant(
            slotID: "slot-2",
            unitID: "unit-2",
            name: "Cabai teras",
            state: "ok",
            bandSource: "profile",
            moisture: 55,
            measuredAt: Date(),
            bandLow: 42,
            bandHigh: 78
        )
        let profileRef = CareRules.liveReference(species: cabai, plant: profilePlant, demo: false)
        XCTAssertEqual(profileRef?.ph, 5.8...6.8)
    }

    func testChartSegmentsBreakOnGapsInvalidAndUnsyncedReadings() {
        let base = Date(timeIntervalSince1970: 1_760_000_000)
        let readings: [SensorReading] = [
            SensorReading(id: "1", sensor: .moisture, quality: "ok", value: 60, at: base),
            SensorReading(id: "2", sensor: .moisture, quality: "ok", value: 58, at: base.addingTimeInterval(1800)),
            SensorReading(id: "3", sensor: .moisture, quality: "error", value: nil, at: base.addingTimeInterval(3600)),
            SensorReading(id: "4", sensor: .moisture, quality: "ok", value: 55, at: base.addingTimeInterval(5400)),
            SensorReading(id: "5", sensor: .moisture, quality: "ok", value: 52, at: base.addingTimeInterval(5400 + 4000)),
            SensorReading(id: "6", sensor: .moisture, quality: "ok", value: 50, at: base.addingTimeInterval(5400 + 5000), synced: false),
        ]
        let segments = CareRules.chartSegments(readings: readings, sensor: .moisture)
        XCTAssertEqual(segments.count, 3)
        XCTAssertEqual(segments[0].map(\.id), ["1", "2"])
        XCTAssertEqual(segments[1].map(\.id), ["4"])
        XCTAssertEqual(segments[2].map(\.id), ["5"])
    }

    func testMascotPlayRotationCoversAllEightSetsWithoutConsecutiveRepeats() {
        let rotation = MascotPlayRotation()
        var previous: MascotPlaySet?
        var firstBag: Set<MascotPlaySet> = []
        for idx in 0..<24 {
            let picked = rotation.next()
            if idx < 8 { firstBag.insert(picked) }
            XCTAssertNotEqual(picked, previous, "Mascot play set repeated back-to-back")
            previous = picked
        }
        XCTAssertEqual(firstBag.count, MascotPlaySet.allCases.count)
    }

    func testPayloadParsersDecodeLiveCareBandAndDeviceIssues() throws {
        let json = """
        {
          "ok": true,
          "plants": [
            {
              "slot_id": "00000000-0000-4000-8000-000000000010",
              "unit_id": "00000000-0000-4000-8000-000000000011",
              "name": "Cabai balkon",
              "state": "below",
              "band_source": "own_pattern",
              "moisture": 31.5,
              "measured_at": "2026-12-09T07:00:00+00:00",
              "band": [35, 70]
            }
          ],
          "devices": {
            "total": 1,
            "issues": [
              {
                "unit_id": "00000000-0000-4000-8000-000000000011",
                "device_id": "00000000-0000-4000-8000-000000000012",
                "kind": "battery_low",
                "since": "2026-12-09T06:50:00Z",
                "detail": { "volts": 3.31 }
              },
              {
                "unit_id": "00000000-0000-4000-8000-000000000011",
                "device_id": "00000000-0000-4000-8000-000000000012",
                "kind": "gap",
                "since": "2026-12-08T12:00:00Z",
                "detail": { "count": 4 }
              }
            ]
          }
        }
        """
        let parsed = try PayloadParsers.parseCareOverview(Data(json.utf8))
        XCTAssertEqual(parsed.plants.count, 1)
        XCTAssertEqual(parsed.plants[0].bandLow, 35)
        XCTAssertEqual(parsed.plants[0].bandHigh, 70)
        XCTAssertEqual(parsed.issues.count, 2)
        XCTAssertEqual(parsed.issues[0].volts, 3.31)
        XCTAssertEqual(parsed.issues[1].gapCount, 4)
        XCTAssertTrue(CareRules.deviceIssueLabel(parsed.issues[1]).contains("4x"))
    }

    func testDynamicIslandSummaryPrioritizesSoilHotOverDryAndCalm() {
        let now = Date()
        let units = [
            PlantUnit(id: "u-dry", productID: "p1", name: "Cabai kering", crop: "Cabai"),
            PlantUnit(id: "u-hot", productID: "p1", name: "Cabai terik", crop: "Cabai"),
        ]
        let overviews = [
            UnitOverview(id: "u-dry", at: now, alerts: [], readings: [
                SensorReading(sensor: .moisture, quality: "ok", value: 28, at: now),
                SensorReading(sensor: .temperature, quality: "ok", value: 27, at: now),
            ]),
            UnitOverview(id: "u-hot", at: now, alerts: [], readings: [
                SensorReading(sensor: .moisture, quality: "ok", value: 56, at: now),
                SensorReading(sensor: .temperature, quality: "ok", value: 37.4, at: now),
            ]),
        ]
        let snapshot = DashboardSnapshot(units: units, overviews: overviews, demo: true, fetchedAt: now)
        let summary = DynamicIslandSummary.project(from: snapshot, now: now)
        XCTAssertEqual(summary?.unitID, "u-hot")
        XCTAssertEqual(summary?.tone, .hot)
        XCTAssertEqual(summary?.deepLinkURL?.absoluteString, "tane://pot/u-hot")
    }

    func testPinDoesNotFollowPriorityOrShowInvalidReadings() throws {
        let now = Date()
        let pot = PlantUnit(id: "pinned", productID: "p1", name: "Cabai", crop: "Cabai")
        let urgent = PlantUnit(id: "urgent", productID: "p2", name: "Bawang", crop: "Bawang")
        let snapshot = DashboardSnapshot(units: [pot, urgent], overviews: [
            UnitOverview(id: pot.id, at: now, alerts: [], readings: [
                SensorReading(sensor: .temperature, quality: "ok", value: 38, at: now, synced: false),
                SensorReading(sensor: .moisture, quality: "ok", value: 50, at: now)
            ]),
            UnitOverview(id: urgent.id, at: now, alerts: [], readings: [
                SensorReading(sensor: .temperature, quality: "ok", value: 37, at: now),
                SensorReading(sensor: .moisture, quality: "ok", value: 72, at: now.addingTimeInterval(-5000))
            ])
        ], demo: true, fetchedAt: now)
        let auto = try XCTUnwrap(DynamicIslandSummary.project(from: snapshot, selectedUnitID: pot.id, now: now))
        XCTAssertEqual(auto.unitID, urgent.id)
        XCTAssertNil(auto.moisturePercent)
        let pin = try XCTUnwrap(DynamicIslandSummary.pinned(pot.id, in: snapshot, now: now))
        XCTAssertEqual(pin.unitID, pot.id)
        XCTAssertEqual(pin.moisturePercent, 50)
        XCTAssertNil(pin.temperatureC)
        XCTAssertNil(DynamicIslandSummary.pinned("missing", in: snapshot, now: now))
        let stale = pin.display(stale: true)
        XCTAssertEqual(stale.deepLinkURL, pin.deepLinkURL)
        XCTAssertEqual(stale.tone, .stale)
        XCTAssertEqual(stale.compactValue, "—")
        XCTAssertNil(stale.moisturePercent)
    }

    func testDemoFallbackProvidesHistoryAndFreshSummary() {
        let now = Date()
        let demo = DemoCatalog.fallbackSnapshot(now: now)
        XCTAssertTrue(demo.snapshot.demo)
        XCTAssertEqual(demo.snapshot.units.count, 3)
        XCTAssertFalse((demo.histories["case-0"] ?? []).isEmpty)
        let island = DynamicIslandSummary.project(from: demo.snapshot, now: now)
        XCTAssertEqual(island?.unitID, "case-0")
        XCTAssertEqual(island?.tone, .dry)
    }

    func testWeatherExplanationAndCancelledDeletionContracts() throws {
        let weather = Data(#"{"ok":true,"weather":{"condition":"hujan","tempC":24.5}}"#.utf8)
        XCTAssertEqual(try PayloadParsers.parseWeather(weather).temperatureC, 24.5)
        let decision = Data(#"{"ok":true,"snapshot":{"evidence_ref":{"unit_id":"u","device_id":"d"},"decision_payload":{"source_mode":"ai_explained","ai":{"answer":"Cek tanah."},"explanation":"Aturan."}}}"#.utf8)
        XCTAssertEqual(try PayloadParsers.parseExplanation(decision, unitID: "u", deviceID: "d").text, "Cek tanah.")
        XCTAssertThrowsError(try PayloadParsers.parseExplanation(decision, unitID: "other", deviceID: "d"))
        let cancelled = Data(#"{"ok":true,"deletion":{"pending":false,"requested_at":"2026-01-01T00:00:00Z","purge_after":"2026-01-31T00:00:00Z"}}"#.utf8)
        XCTAssertNil(try PayloadParsers.parseAccountDeletion(cancelled))
    }

    func testNumericBoundsAndRewardHistory() throws {
        for invalid in ["true", "1e100"] {
            let body = Data("{\"ok\":true,\"balance\":{\"confirmed_points\":\(invalid),\"reserved_points\":0,\"available_points\":1}}".utf8)
            XCTAssertThrowsError(try PayloadParsers.parseRewardBalance(body))
        }
        let data = Data(#"{"ok":true,"balance":{"confirmed_points":40,"reserved_points":10,"available_points":30},"redemptions":[{"id":"r","title":"Pot","reserved_points":10,"status":"reserved","created_at":"2026-01-01T00:00:00Z"}],"ledger":[{"id":"l","signed_points":-3,"note":"koreksi","created_at":"2026-01-01T00:00:00Z"}]}"#.utf8)
        let wallet = try PayloadParsers.parseRewardsWorkspace(data)
        XCTAssertEqual(wallet.redemptions.first?.points, 10)
        XCTAssertEqual(wallet.ledger.first?.points, -3)
    }

    func testProductScanParsesSerialAndRejectsMalformedQR() throws {
        let direct = try ProductScan.parse("sa-pot-0001")
        XCTAssertEqual(direct.serial, "SA-POT-0001")
        XCTAssertFalse(direct.hasExtraParameters)

        let url = try ProductScan.parse("https://live.smart-agro-demo.pages.dev/?serial=SA-POT-99&ref=box")
        XCTAssertEqual(url.serial, "SA-POT-99")
        XCTAssertTrue(url.hasExtraParameters)

        XCTAssertThrowsError(try ProductScan.parse("https://live.smart-agro-demo.pages.dev/?foo=bar"))
        XCTAssertThrowsError(try ProductScan.parse("javascript:alert(1)"))
    }

    func testSoftAPCalibrationStabilityAndWifiValidation() {
        XCTAssertNil(SoftAPRules.wifiFormError(ssid: "KebunRumah", password: "password123"))
        XCTAssertNil(SoftAPRules.wifiFormError(ssid: "OpenNet", password: ""))
        XCTAssertNotNil(SoftAPRules.wifiFormError(ssid: "", password: "password123"))
        XCTAssertNotNil(SoftAPRules.wifiFormError(ssid: "KebunRumah", password: "short"))

        XCTAssertFalse(SoftAPRules.isVoltageStable([1800, 1805]))
        XCTAssertTrue(SoftAPRules.isVoltageStable([1800, 1805, 1812]))
        XCTAssertFalse(SoftAPRules.isVoltageStable([1800, 1825, 1810]))

        let calJSON = #"{"ok":true,"moisture_saved":false,"moisture_mv":2410,"ph_mv":1520,"moisture_at":null,"ph_at":null}"#
        let parsed = SoftAPCalibrationReading.parse(Data(calJSON.utf8))
        XCTAssertEqual(parsed?.moistureMv, 2410)
        XCTAssertEqual(parsed?.phMv, 1520)

        let errMsg = SoftAPRules.friendlySetupError(statusCode: 422, responseData: Data(#"{"code":"adc_out_of_range"}"#.utf8))
        XCTAssertTrue(errMsg.contains("100–2999 mV"))
    }

    func testHighlightsEngineZoneSplitAndSummaryLines() {
        let base = Date()
        let ref = MoistureReference(low: 40, wet: 75, hotC: 35, ph: nil)
        let readings: [SensorReading] = [
            SensorReading(sensor: .moisture, quality: "ok", value: 30, at: base),
            SensorReading(sensor: .moisture, quality: "ok", value: 55, at: base.addingTimeInterval(600)),
            SensorReading(sensor: .moisture, quality: "ok", value: 60, at: base.addingTimeInterval(1200)),
            SensorReading(sensor: .moisture, quality: "ok", value: 80, at: base.addingTimeInterval(1800)),
            SensorReading(sensor: .temperature, quality: "ok", value: 36.5, at: base.addingTimeInterval(1800)),
        ]
        let split = HighlightsEngine.zoneSplit(readings: readings, reference: ref)
        XCTAssertEqual(split?.totalSamples, 4)
        XCTAssertEqual(split?.dryPercent ?? -1, 0.25, accuracy: 0.001)
        XCTAssertEqual(split?.okPercent ?? -1, 0.50, accuracy: 0.001)
        XCTAssertEqual(split?.wetPercent ?? -1, 0.25, accuracy: 0.001)

        let journal = [CareJournalEntry(id: "j1", kind: "watering", note: nil, observedAt: base)]
        let notes = HighlightsEngine.highlights(readings: readings, journal: journal, reference: ref)
        XCTAssertTrue(notes.contains { $0.contains("35 °C") })
        XCTAssertTrue(notes.contains { $0.contains("1 kali siram") })
    }

    func testOverviewCacheRoundTripIsolatesAccounts() throws {
        let tempURL = FileManager.default.temporaryDirectory.appendingPathComponent("tane-cache-\(UUID().uuidString).json")
        defer { try? FileManager.default.removeItem(at: tempURL) }
        let snap = DashboardSnapshot(
            products: [Product(id: "p1", serial: "SA-1", variant: "single_pot")],
            units: [PlantUnit(id: "u1", productID: "p1", name: "Cabai teras", crop: "Cabai")]
        )
        OverviewCache.save(CachedOverviewRecord(accountKey: "owner@example.test", snapshot: snap), to: tempURL)

        let loaded = OverviewCache.load(for: "owner@example.test", from: tempURL)
        XCTAssertEqual(loaded?.units.first?.name, "Cabai teras")
        XCTAssertNil(OverviewCache.load(for: "other@example.test", from: tempURL))
    }

    func testOwnedUnitsWorkspaceSeparatesActiveAndArchived() throws {
        let json = """
        {
          "ok": true,
          "units": [
            {"unit_id": "u1", "product_id": "p1", "location_label": "Cabai aktif", "species_variety": "Cabai", "archived_at": null},
            {"unit_id": "u2", "product_id": "p1", "location_label": "Cabai lama", "species_variety": "Cabai", "archived_at": "2026-12-01T00:00:00Z"}
          ],
          "devices": [
            {"device_id": "d1", "product_id": "p1", "unit_id": "u1", "status": "active", "placed_at": "2026-12-01T00:00:00Z"}
          ]
        }
        """
        let ws = try PayloadParsers.parseOwnedUnitsWorkspace(Data(json.utf8))
        XCTAssertEqual(ws.active.map(\.id), ["u1"])
        XCTAssertEqual(ws.archived.map(\.id), ["u2"])
        XCTAssertEqual(ws.devices.first?.unitID, "u1")
    }
}
