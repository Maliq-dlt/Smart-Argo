import Foundation
import TaneCore
import UserNotifications

/// Native iOS local care notification engine (1:1 parity with Android `CareNotifications.kt`):
/// notifies on `soil_dry`, `soil_hot` (>= 35°C), `battery_low`, and `device_silent` with 6-hour deduplication.
@MainActor
public final class CareNotificationsManager: ObservableObject {
    @Published public private(set) var authorized = false
    private let defaultsKey = "tane.notifications.sentMap"

    private var generation = UUID()

    public init() {}

    func clear() {
        generation = UUID()
        UNUserNotificationCenter.current().removeAllPendingNotificationRequests()
        UNUserNotificationCenter.current().removeAllDeliveredNotifications()
        UserDefaults.standard.removeObject(forKey: defaultsKey)
    }

    public func refreshAuthorizationStatus() async {
        let settings = await UNUserNotificationCenter.current().notificationSettings()
        authorized = settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional
    }

    public func requestPermission() async -> Bool {
        do {
            let granted = try await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge])
            authorized = granted
            return granted
        } catch {
            return false
        }
    }

    public func evaluateAndNotify(snapshot: DashboardSnapshot, now: Date = Date()) async {
        guard !snapshot.demo else { return }
        let current = generation
        guard let prefs = snapshot.alertPreferences else { return }
        await refreshAuthorizationStatus()
        guard current == generation, authorized else { return }

        var sent = (UserDefaults.standard.dictionary(forKey: defaultsKey) as? [String: Double]) ?? [:]
        let cooldown: TimeInterval = 6 * 3600

        func maybePost(id: String, title: String, body: String, unitID: String) async {
            guard generation == current else { return }
            if let last = sent[id], now.timeIntervalSince1970 - last < cooldown { return }
            let content = UNMutableNotificationContent()
            content.title = title
            content.body = body
            content.sound = .default
            content.userInfo = ["unit_id": unitID]
            let request = UNNotificationRequest(identifier: id, content: content, trigger: nil)
            do { try await UNUserNotificationCenter.current().add(request) } catch { return }
            guard current == generation else {
                UNUserNotificationCenter.current().removeDeliveredNotifications(withIdentifiers: [id])
                return
            }
            sent[id] = now.timeIntervalSince1970
        }

        // 1. Soil dry from live carePlants.
        if prefs.kinds.contains("soil_dry") {
            for plant in snapshot.carePlants where CareRules.effectiveCareState(plant, now: now) == "below" {
                let uid = plant.unitID ?? plant.slotID
                let pct = plant.moisture.map { String(format: " (%.0f%%)", $0) } ?? ""
                await maybePost(
                    id: "soil_dry:\(uid)",
                    title: "\(plant.name) perlu disiram",
                    body: "Kelembapan tanah berada di bawah pita perawatan\(pct).",
                    unitID: uid
                )
            }
        }

        // 2. Soil hot (>= 35°C) from fresh unit overviews.
        if prefs.kinds.contains("soil_hot") {
            for ov in snapshot.overviews {
                if let temp = ov.reading(for: .temperature),
                   temp.quality == "ok", let val = temp.value, val >= CareRules.soilHotThresholdC,
                   CareRules.isFresh(temp.at, now: now) {
                    let name = snapshot.units.first { $0.id == ov.id }?.name ?? "Pot Tane"
                    await maybePost(
                        id: "soil_hot:\(ov.id)",
                        title: "Suhu tanah \(name) terlalu panas",
                        body: String(format: "Tercatat %.1f °C. Beri naungan sementara agar akar tetap aman.", val),
                        unitID: ov.id
                    )
                }
            }
        }

        // 3. Device issues (`battery_low`, `silent` — note: Wi-Fi `gap` stays in-app, matching Android CareNotificationsTest!).
        for issue in snapshot.deviceIssues {
            let name = snapshot.units.first { $0.id == issue.unitID }?.name ?? "Perangkat pot"
            if issue.kind == "battery_low", prefs.kinds.contains("battery_low") {
                await maybePost(
                    id: "battery_low:\(issue.unitID)",
                    title: "Baterai \(name) lemah",
                    body: CareRules.deviceIssueLabel(issue),
                    unitID: issue.unitID
                )
            } else if issue.kind == "silent", prefs.kinds.contains("device_silent") {
                await maybePost(
                    id: "device_silent:\(issue.unitID)",
                    title: "\(name) belum mengirim data",
                    body: "Perangkat tidak melapor lebih dari 90 menit. Periksa daya atau Wi-Fi.",
                    unitID: issue.unitID
                )
            }
        }

        // Prune stale dedupe keys older than 48h.
        let pruned = sent.filter { now.timeIntervalSince1970 - $0.value < 48 * 3600 }
        guard current == generation else { return }
        UserDefaults.standard.set(pruned, forKey: defaultsKey)
    }
}
