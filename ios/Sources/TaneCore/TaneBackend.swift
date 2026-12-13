import Foundation
import Supabase

// Keep cursor timestamps verbatim: rounding subsecond precision skips entries at page boundaries.
public struct JournalCursor: Equatable, Sendable {
    let snapshot: String
    let observedAt: String
    let id: UUID
}

public enum AccountState: Equatable, Sendable {
    case signedOut
    case needsTOTP(factorID: String)
    case signedIn(userID: UUID)
}

public enum TaneError: Error, Equatable, Sendable {
    case invalidConfiguration, invalidCredentials, invalidCode, unsupportedFactor, invalidSession
    case signInRequired, verificationRequired, operationInProgress, sessionStorageUnavailable
    case sessionExpired, invalidResponse, unsupportedRPC, networkUnavailable
    case rejected(code: String)

    public var userMessage: String {
        switch self {
        case .invalidConfiguration: return "Konfigurasi backend belum valid."
        case .invalidCredentials: return "Periksa kembali email dan kata sandi."
        case .invalidCode: return "Kode verifikasi harus 6 angka."
        case .unsupportedFactor: return "Metode verifikasi 2 langkah akun ini belum didukung."
        case .invalidSession, .sessionExpired: return "Sesi berakhir. Silakan masuk kembali."
        case .signInRequired: return "Masuk terlebih dahulu untuk membuka data akun."
        case .verificationRequired: return "Selesaikan verifikasi 2 langkah terlebih dahulu."
        case .operationInProgress: return "Operasi sebelumnya masih berjalan."
        case .sessionStorageUnavailable: return "Penyimpanan sesi Keychain tidak tersedia."
        case .invalidResponse: return "Respons server tidak valid. Coba muat ulang."
        case .unsupportedRPC: return "Fitur ini belum tersedia di server."
        case .networkUnavailable: return "Koneksi sedang tidak tersedia."
        case .rejected(let code): return Self.friendlyCodeMessage(code)
        }
    }

    public static func friendlyCodeMessage(_ code: String) -> String {
        switch code {
        case "unauthorized", "invalid_session": return "Sesi berakhir. Silakan masuk kembali."
        case "reauth_required", "step_up_required": return "Verifikasi ulang identitas diperlukan untuk melanjutkan."
        case "unit_limit": return "Batas maksimal 32 unit aktif pada produk kebun ini sudah tercapai."
        case "profile_unavailable": return "Profil agronomi tidak lagi tersedia."
        case "calibration_mismatch": return "Kalibrasi sensor tidak cocok. Ulangi kalibrasi di perangkat."
        case "rate_limited": return "Terlalu banyak permintaan. Coba lagi sebentar lagi."
        default: return "Permintaan ditolak server (\(code))."
        }
    }
}

/// Keep one instance per app. The actor rejects overlapping auth mutations and serializes RPC access
/// so a response cannot arrive under a different account after a concurrent sign-out or sign-in.
public actor TaneBackend {
    internal static let allowedRPCs: Set<String> = [
        "ensure_my_account",
        "my_account_deletion",
        "request_account_deletion",
        "cancel_account_deletion",
        "my_avatar",
        "set_my_avatar",
        "clear_my_avatar",
        "my_products",
        "my_units",
        "my_unit_overview",
        "unit_measurements",
        "read_my_measurement_history",
        "rename_my_unit",
        "archive_my_unit",
        "restore_my_unit",
        "place_my_device",
        "my_unit_history",
        "product_public_status",
        "reward_workspace",
        "reserve_my_reward",
        "cancel_my_redemption",
        "my_chain_proofs",
        "my_garden",
        "my_device_units",
        "unit_explanations",
        "add_my_site",
        "plant_in_my_slot",
        "switch_my_plant",
        "append_my_care_journal",
        "read_my_care_journal",
        "read_my_measurement_history",
        "compare_my_measurement_history",
        "security_workspace",
        "create_my_recovery_codes",
        "my_recovery_codes_status",
        "issue_activation_nonce",
        "create_transfer_offer",
        "cancel_transfer_offer",
        "accept_transfer",
        "open_ownership_recovery",
        "withdraw_ownership_recovery",
        "my_ownership_recoveries",
        "open_reward_appeal",
        "my_reward_cases",
        "energy_workspace",
        "set_slot_sharing",
        "share_my_cycle",
        "unshare_my_cycle",
        "community_knowledge",
        "my_overview",
        "my_alert_preferences",
        "set_my_alert_preferences",
        "my_watering_outlook",
        "my_unlogged_rises",
        "dismiss_my_rise",
        "my_unit_health",
        "set_my_slot_unit",
        "my_energy_summary",
        "published_profile_versions",
        "published_profile_details",
        "assign_unit_profile",
        "create_my_unit_once",
    ]

    internal let client: SupabaseClient
    internal let baseURL: URL
    internal let publicKey: String
    internal let transport: URLSession
    internal var busy = false
    internal var ensuredUserID: UUID?
    internal var cachedProfile: AccountProfile?

    public init(url: URL, publicKey: String) throws {
        try self.init(url: url, publicKey: publicKey, transport: URLSession(configuration: .ephemeral))
    }

    internal init(url: URL, publicKey: String, transport: URLSession) throws {
        guard url.scheme == "https", let host = url.host, !host.isEmpty,
              url.user == nil, url.password == nil, url.query == nil, url.fragment == nil,
              url.path.isEmpty || url.path == "/", Self.isPublicKey(publicKey)
        else { throw TaneError.invalidConfiguration }

        self.baseURL = url
        self.publicKey = publicKey
        self.transport = transport
        let storage = KeychainLocalStorage(service: "Tane.auth.\(host.lowercased()):\(url.port ?? 443)")
        client = SupabaseClient(supabaseURL: url, supabaseKey: publicKey, options: .init(
            auth: .init(storage: storage, emitLocalSessionAsInitialSession: true),
            global: .init(session: transport)
        ))
    }

    private static func isPublicKey(_ key: String) -> Bool {
        guard (10...8192).contains(key.utf8.count), key.utf8.allSatisfy({ (33...126).contains($0) }) else { return false }
        if key.hasPrefix("sb_publishable_") { return key.count > "sb_publishable_".count }
        let parts = key.split(separator: ".", omittingEmptySubsequences: false)
        guard parts.count == 3, parts.allSatisfy({ !$0.isEmpty }) else { return false }
        var payload = parts[1].replacingOccurrences(of: "-", with: "+").replacingOccurrences(of: "_", with: "/")
        payload += String(repeating: "=", count: (4 - payload.count % 4) % 4)
        guard let data = Data(base64Encoded: payload),
              let claims = try? JSONDecoder().decode(KeyClaims.self, from: data)
        else { return false }
        return claims.role == "anon"
    }

    private struct KeyClaims: Decodable { let role: String }

    public func currentProfile() -> AccountProfile? {
        cachedProfile
    }

    // MARK: - Auth

    public func signIn(email: String, password: String, captchaToken: String? = nil) async throws -> AccountState {
        try await begin()
        defer { finish() }
        let email = email.trimmingCharacters(in: .whitespacesAndNewlines)
        guard email.contains("@"), email.utf8.count <= 320, !password.isEmpty, password.count <= 256 else {
            throw TaneError.invalidCredentials
        }
        let session = try await client.auth.signIn(email: email, password: password, captchaToken: captchaToken)
        guard client.auth.currentSession?.user.id == session.user.id else { throw TaneError.sessionStorageUnavailable }
        ensuredUserID = nil
        return try await verifiedState()
    }

    public func signUp(email: String, password: String, displayName: String? = nil, captchaToken: String? = nil) async throws -> AccountState {
        try await begin()
        defer { finish() }
        let cleanEmail = email.trimmingCharacters(in: .whitespacesAndNewlines)
        guard cleanEmail.contains("@"), cleanEmail.utf8.count <= 320, password.count >= 8, password.count <= 256 else {
            throw TaneError.invalidCredentials
        }
        var meta: [String: AnyJSON]?
        if let name = displayName?.trimmingCharacters(in: .whitespacesAndNewlines), !name.isEmpty {
            meta = ["display_name": .string(String(name.prefix(40)))]
        }
        let result = try await client.auth.signUp(
            email: cleanEmail,
            password: password,
            data: meta,
            captchaToken: captchaToken
        )
        ensuredUserID = nil
        if result.session != nil {
            return try await verifiedState()
        }
        return .signedOut
    }

    public func verifySignupOTP(email: String, code: String) async throws -> AccountState {
        try await begin()
        defer { finish() }
        let cleanEmail = email.trimmingCharacters(in: .whitespacesAndNewlines)
        guard cleanEmail.contains("@"), code.utf8.count == 6, code.utf8.allSatisfy({ (48...57).contains($0) }) else {
            throw TaneError.invalidCode
        }
        _ = try await client.auth.verifyOTP(email: cleanEmail, token: code, type: .signup)
        ensuredUserID = nil
        return try await verifiedState()
    }

    public func restoreSession() async throws -> AccountState {
        try await begin()
        defer { finish() }
        return try await verifiedState()
    }

    public func verifyTOTP(_ code: String) async throws -> AccountState {
        try await begin()
        defer { finish() }
        guard code.utf8.count == 6, code.utf8.allSatisfy({ (48...57).contains($0) }) else { throw TaneError.invalidCode }
        guard case let .needsTOTP(factorID) = try await verifiedState() else { throw TaneError.verificationRequired }
        try await client.auth.mfa.challengeAndVerify(params: .init(factorId: factorID, code: code))
        return try await verifiedState()
    }

    public func updateDisplayName(_ raw: String) async throws -> String {
        try await begin()
        defer { finish() }
        let clean = raw.trimmingCharacters(in: .whitespacesAndNewlines)
            .split(whereSeparator: \.isWhitespace)
            .joined(separator: " ")
        guard (1...40).contains(clean.count) else { throw TaneError.rejected(code: "invalid_display_name") }
        _ = try await requireSignedIn()
        let updated = try await client.auth.update(user: UserAttributes(data: ["display_name": .string(clean)]))
        if let current = cachedProfile {
            cachedProfile = AccountProfile(userID: updated.id, email: current.email, displayName: clean, isNew: current.isNew)
        }
        return clean
    }

    /// False when Keychain is clear but the server did not confirm session revocation.
    @discardableResult
    public func signOut() async throws -> Bool {
        try await begin()
        defer { finish() }
        var revoked = true
        if client.auth.currentSession != nil {
            do { try await client.auth.signOut(scope: .local) }
            catch {
                guard client.auth.currentSession == nil else { throw error }
                revoked = false
            }
        }
        guard client.auth.currentSession == nil else { throw TaneError.sessionStorageUnavailable }
        ensuredUserID = nil
        cachedProfile = nil
        return revoked
    }

    // MARK: - Garden & Dashboard

    public func garden() async throws -> Garden {
        try await begin()
        defer { finish() }
        let userID = try await requireSignedIn()
        try await ensureAccountOnce(for: userID)
        return try JSONDecoder().decode(Garden.self, from: await rpc("my_garden"))
    }

    /// Loads the full owner dashboard snapshot matching Android's startup & pull-to-refresh flow.
    /// Optional newer RPCs degrade cleanly on HTTP 404 / `PGRST202` without failing the whole screen.
    public func loadDashboardSnapshot(energyDays: Int = 7) async throws -> DashboardSnapshot {
        try await begin()
        defer { finish() }
        let userID = try await requireSignedIn()
        try await ensureAccountOnce(for: userID)

        let gardenData = try await rpc("my_garden")
        let garden = try JSONDecoder().decode(Garden.self, from: gardenData)

        let productsData = try await rpc("my_products")
        let products = try PayloadParsers.parseProducts(productsData)

        let unitsData = try await rpc("my_units")
        let units = try PayloadParsers.parseUnits(unitsData)

        let unitOverviewsData = try await rpc("my_unit_overview")
        let overviews = try PayloadParsers.parseUnitOverviews(unitOverviewsData)

        var carePlants: [CarePlant] = []
        var deviceIssues: [DeviceIssue] = []
        if let careData = try await optionalRPC("my_overview") {
            let parsed = try PayloadParsers.parseCareOverview(careData)
            carePlants = parsed.plants
            deviceIssues = parsed.issues
        }

        let rewardBalance: RewardBalance?
        if let rewardData = try await optionalRPC("reward_workspace") {
            rewardBalance = try? PayloadParsers.parseRewardBalance(rewardData)
        } else {
            rewardBalance = nil
        }

        struct EnergyParams: Encodable, Sendable { let p_days: Int }
        let energySummary: EnergySummary?
        if let energyData = try await optionalRPC("my_energy_summary", params: EnergyParams(p_days: max(1, min(31, energyDays)))) {
            energySummary = try? PayloadParsers.parseEnergySummary(energyData)
        } else {
            energySummary = nil
        }

        let alertPrefs: AlertPreferences?
        if let alertData = try await optionalRPC("my_alert_preferences") {
            alertPrefs = try? PayloadParsers.parseAlertPreferences(alertData)
        } else {
            alertPrefs = nil
        }

        return DashboardSnapshot(
            garden: garden,
            products: products,
            units: units,
            overviews: overviews,
            carePlants: carePlants,
            deviceIssues: deviceIssues,
            rewardBalance: rewardBalance,
            energySummary: energySummary,
            alertPreferences: alertPrefs,
            demo: false,
            fetchedAt: Date()
        )
    }

    // MARK: - Unit Telemetry, Care & Agronomy

    public func unitMeasurements(unitID: String, limit: Int = 120) async throws -> [SensorReading] {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        struct Params: Encodable, Sendable { let p_unit_id: String }
        let data = try await rpc("unit_measurements", params: Params(p_unit_id: unitID))
        return Array(try PayloadParsers.parseHistory(data).prefix(max(1, min(120, limit))))
    }

    public func measurementHistory(unitID: String, days: Int, until: Date = Date()) async throws -> [SensorReading] {
        try await begin()
        defer { finish() }
        guard (1...31).contains(days) else { throw TaneError.rejected(code: "invalid_range") }
        _ = try await requireSignedIn()
        var params = ["p_unit_id": AnyJSON.string(unitID),
                      "p_from": .string(TaneDates.isoString(until.addingTimeInterval(-86400 * Double(days)))),
                      "p_to": .string(TaneDates.isoString(until)), "p_limit": .integer(500)]
        struct Page: Decodable {
            struct Cursor: Decodable { let measured_at: String; let id: UUID }
            let unit_id: String
            let snapshot_as_of: String
            let next_cursor: Cursor?
        }
        var readings: [SensorReading] = []
        var seen = Set<UUID>()
        repeat {
            try Task.checkCancellation()
            let data = try await rpc("read_my_measurement_history", params: params)
            let page = try JSONDecoder().decode(Page.self, from: data)
            guard page.unit_id == unitID,
                  params["p_snapshot_as_of"] == nil || params["p_snapshot_as_of"] == .string(page.snapshot_as_of)
            else { throw TaneError.invalidResponse }
            readings += try PayloadParsers.parseHistory(data)
            guard let cursor = page.next_cursor else { return readings }
            guard seen.insert(cursor.id).inserted else { throw TaneError.invalidResponse }
            params["p_snapshot_as_of"] = .string(page.snapshot_as_of)
            params["p_cursor_at"] = .string(cursor.measured_at)
            params["p_cursor_id"] = .string(cursor.id.uuidString)
        } while true
    }

    public func unitHealth(unitID: String) async throws -> UnitHealth? {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        struct Params: Encodable, Sendable { let p_unit_id: String }
        guard let data = try await optionalRPC("my_unit_health", params: Params(p_unit_id: unitID)) else { return nil }
        return try PayloadParsers.parseUnitHealth(data)
    }

    public func wateringOutlook(unitID: String) async throws -> WateringOutlook? {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        struct Params: Encodable, Sendable { let p_unit_id: String; let p_timezone: String }
        guard let data = try await optionalRPC("my_watering_outlook", params: Params(p_unit_id: unitID, p_timezone: TaneDates.ianaTimeZoneID())) else {
            return nil
        }
        return try PayloadParsers.parseWateringOutlook(data)
    }

    public func unloggedRises(unitID: String) async throws -> [WateringRise] {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        struct Params: Encodable, Sendable { let p_unit_id: String }
        guard let data = try await optionalRPC("my_unlogged_rises", params: Params(p_unit_id: unitID)) else { return [] }
        return try PayloadParsers.parseWateringRises(data)
    }

    public func dismissRise(unitID: String, from: Date, to: Date) async throws {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        struct Params: Encodable, Sendable { let p_unit_id: String; let p_at: String }
        _ = try await rpc("dismiss_my_rise", params: Params(p_unit_id: unitID, p_at: TaneDates.isoString(to)))
    }

    public func appendCareJournal(unitID: String, kind: String, note: String? = nil, amountML: Double? = nil,
                                  requestID: UUID = UUID(), observedAt: Date = Date()) async throws -> CareJournalEntry {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        struct Params: Encodable, Sendable {
            let p_request_id: String
            let p_unit_id: String
            let p_kind: String
            let p_notes: String
            let p_amount_ml: Double?
            let p_observed_at: String
        }
        let cleanNote = note?.trimmingCharacters(in: .whitespacesAndNewlines)
        let data = try await rpc("append_my_care_journal", params: Params(
            p_request_id: requestID.uuidString,
            p_unit_id: unitID,
            p_kind: kind,
            p_notes: cleanNote ?? "", p_amount_ml: amountML,
            p_observed_at: TaneDates.isoString(observedAt)
        ))
        return try PayloadParsers.parseJournalReceipt(data, unitID: unitID)
    }

    public func readCareJournal(unitID: String, limit: Int = 50) async throws -> [CareJournalEntry] {
        let page = try await carePage(unitID: unitID, limit: limit)
        return page.entries
    }

    public func carePage(unitID: String, before: JournalCursor? = nil, limit: Int = 50) async throws -> (entries: [CareJournalEntry], next: JournalCursor?) {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        struct Params: Encodable, Sendable {
            let p_unit_id: String, p_limit: Int
            let p_snapshot_as_of: String?, p_before_observed_at: String?, p_before_id: UUID?
        }
        struct Page: Decodable {
            struct Cursor: Decodable { let observed_at: String; let id: UUID }
            let snapshot_as_of: String
            let next_cursor: Cursor?
        }
        let params = Params(p_unit_id: unitID, p_limit: max(1, min(100, limit)), p_snapshot_as_of: before?.snapshot,
                            p_before_observed_at: before?.observedAt, p_before_id: before?.id)
        let data = try await rpc("read_my_care_journal", params: params)
        let page = try JSONDecoder().decode(Page.self, from: data)
        guard before == nil || page.snapshot_as_of == before?.snapshot else { throw TaneError.invalidResponse }
        let next = page.next_cursor.map { JournalCursor(snapshot: page.snapshot_as_of, observedAt: $0.observed_at, id: $0.id) }
        guard next == nil || next != before else { throw TaneError.invalidResponse }
        return (try PayloadParsers.parseCareJournal(data), next)
    }

    public func setAlertPreferences(emailEnabled: Bool, kinds: Set<String>) async throws -> AlertPreferences {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        struct Params: Encodable, Sendable { let p_email_enabled: Bool; let p_kinds: [String] }
        let data = try await rpc("set_my_alert_preferences", params: Params(p_email_enabled: emailEnabled, p_kinds: Array(kinds).sorted()))
        return try PayloadParsers.parseAlertPreferences(data)
    }

    // MARK: - Garden Sites, Units & Agronomy Profiles

    public func addSite(name: String, kind: String, placement: String, latitude: Double? = nil, longitude: Double? = nil, zones: [String] = [], requestID: UUID = UUID()) async throws {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        let params: [String: AnyJSON] = [
            "p_request_id": .string(requestID.uuidString), "p_kind": .string(kind),
            "p_name": .string(name.trimmingCharacters(in: .whitespacesAndNewlines)),
            "p_placement": .string(placement), "p_zones": .array(zones.map { .string($0) }),
            "p_latitude": latitude.map { .double($0) } ?? .null,
            "p_longitude": longitude.map { .double($0) } ?? .null
        ]
        _ = try await rpc("add_my_site", params: params)
    }

    public func plantInSlot(slotID: String, speciesID: Int, nickname: String, plantedOn: Date = Date(), requestID: UUID = UUID()) async throws {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        struct Params: Encodable, Sendable { let p_request_id: UUID; let p_planted_on: String; let p_slot_id: String; let p_species_id: Int; let p_nickname: String }
        _ = try await rpc("plant_in_my_slot", params: Params(
            p_request_id: requestID, p_planted_on: TaneDates.localDay(plantedOn),
            p_slot_id: slotID,
            p_species_id: speciesID,
            p_nickname: nickname.trimmingCharacters(in: .whitespacesAndNewlines)
        ))
    }

    public func publishedUnitProfiles() async throws -> [PublishedUnitProfile] {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        return try PayloadParsers.parsePublishedProfiles(await rpc("published_profile_versions"))
    }

    public func publishedProfileDetails(versionID: String) async throws -> PublishedProfileDetails {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        struct Params: Encodable, Sendable { let p_version_id: String }
        return try PayloadParsers.parsePublishedProfileDetails(await rpc("published_profile_details", params: Params(p_version_id: versionID)))
    }

    public func assignUnitProfile(unitID: String, profileVersionID: String) async throws {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        struct Params: Encodable, Sendable { let p_unit_id: String; let p_profile_version_id: String }
        _ = try await rpc("assign_unit_profile", params: Params(p_unit_id: unitID, p_profile_version_id: profileVersionID))
    }

    public func createSensorUnit(productID: String, profileVersionID: String, label: String, requestID: UUID = UUID()) async throws -> String {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        let clean = label.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty, clean.count <= 120 else { throw TaneError.rejected(code: "invalid_label") }
        struct Params: Encodable, Sendable {
            let p_request_id: String; let p_product_id: String; let p_profile_version_id: String; let p_label: String
        }
        let data = try await rpc("create_my_unit_once", params: Params(
            p_request_id: requestID.uuidString,
            p_product_id: productID,
            p_profile_version_id: profileVersionID,
            p_label: clean
        ))
        guard let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let unitID = obj["unit_id"] as? String
        else { throw TaneError.invalidResponse }
        return unitID
    }

    public func renameUnit(unitID: String, label: String) async throws {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        struct Params: Encodable, Sendable { let p_unit_id: String; let p_label: String }
        _ = try await rpc("rename_my_unit", params: Params(p_unit_id: unitID, p_label: label.trimmingCharacters(in: .whitespacesAndNewlines)))
    }

    public func placeDevice(deviceID: String, unitID: String?) async throws {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        struct Params: Encodable, Sendable {
            let p_device_id: String
            let p_unit_id: String?
            func encode(to encoder: Encoder) throws {
                var container = encoder.container(keyedBy: CodingKeys.self)
                try container.encode(p_device_id, forKey: .p_device_id)
                // Always encode explicit JSON null when detaching a device from a unit.
                if let unitID = p_unit_id {
                    try container.encode(unitID, forKey: .p_unit_id)
                } else {
                    try container.encodeNil(forKey: .p_unit_id)
                }
            }
            enum CodingKeys: String, CodingKey { case p_device_id, p_unit_id }
        }
        _ = try await rpc("place_my_device", params: Params(p_device_id: deviceID, p_unit_id: unitID))
    }

    // MARK: - Edge Functions (Weather & Mascot Explanation)

    public func weatherForecast(latitude: Double, longitude: Double) async throws -> WeatherSnapshot {
        try await begin()
        defer { finish() }
        guard latitude.isFinite, longitude.isFinite, (-90.0...90.0).contains(latitude), (-180.0...180.0).contains(longitude) else {
            throw TaneError.rejected(code: "invalid_coordinates")
        }
        _ = try await requireSignedIn()
        let body: [String: Any] = ["lat": latitude, "lon": longitude]
        let data = try await edgeFunction("weather-forecast", body: body, timeout: 20)
        return try PayloadParsers.parseWeather(data)
    }

    public func askMascot(unitID: String, question: String) async throws -> MascotReply {
        try await begin()
        defer { finish() }
        let clean = question.trimmingCharacters(in: .whitespacesAndNewlines)
        guard (1...500).contains(clean.count) else { throw TaneError.rejected(code: "invalid_question") }
        _ = try await requireSignedIn()

        guard let topic = MascotTopic.question(clean), topic != "Cuaca?" else {
            throw TaneError.rejected(code: "invalid_question")
        }
        let lower = topic.lowercased()
        if lower.contains("pupuk") || lower.contains("pemupukan") || lower.contains("fertili") {
            struct JournalParams: Encodable, Sendable { let p_unit_id: String; let p_limit: Int }
            let data = try await rpc("read_my_care_journal", params: JournalParams(p_unit_id: unitID, p_limit: 100))
            let entries = try PayloadParsers.parseCareJournal(data)
            if let lastFert = entries.first(where: { $0.kind == "fertilizing" }) {
                let formatted = lastFert.observedAt.formatted(date: .abbreviated, time: .shortened)
                return MascotReply(unitID: unitID, text: "Pemupukan terakhir dalam jurnal tercatat pada \(formatted).", source: "journal")
            }
            return MascotReply(unitID: unitID, text: "Belum ada pemupukan di catatan jurnal yang dimuat.", source: "journal")
        }

        let devicesData = try await rpc("my_device_units")
        guard let root = try JSONSerialization.jsonObject(with: devicesData) as? [String: Any],
              let rows = root["units"] as? [[String: Any]]
        else { throw TaneError.invalidResponse }

        let active = rows.filter { ($0["unit_id"] as? String) == unitID && ($0["device_status"] as? String) == "active" }
        let placed = active.filter { ($0["placed"] as? Bool) == true }
        let picked = placed.isEmpty ? active : placed
        guard picked.count == 1, let deviceID = picked.first?["device_id"] as? String else {
            throw TaneError.rejected(code: "device_required")
        }

        let body: [String: Any] = [
            "unit_id": unitID,
            "device_id": deviceID,
            "request_id": UUID().uuidString.lowercased(),
            "question": topic,
        ]
        let responseData = try await edgeFunction("unit-explanation", body: body, timeout: 45)
        return try PayloadParsers.parseExplanation(responseData, unitID: unitID, deviceID: deviceID)
    }

    // MARK: - Internal Helpers

    private var waiters: [CheckedContinuation<Void, Never>] = []

    internal func begin() async throws {
        let owner = client.auth.currentSession?.user.id
        if busy {
            await withCheckedContinuation { waiters.append($0) }
        } else {
            busy = true
        }
        guard !Task.isCancelled, owner == client.auth.currentSession?.user.id else {
            finish()
            throw CancellationError()
        }
    }

    internal func finish() {
        if waiters.isEmpty { busy = false } else { waiters.removeFirst().resume() }
    }

    internal func requireSignedIn() async throws -> UUID {
        switch try await verifiedState() {
        case .signedOut: throw TaneError.signInRequired
        case .needsTOTP: throw TaneError.verificationRequired
        case .signedIn(let userID): return userID
        }
    }

    internal func ensureAccountOnce(for userID: UUID) async throws {
        guard ensuredUserID != userID else { return }
        _ = try await rpc("ensure_my_account")
        ensuredUserID = userID
    }

    internal func verifiedState() async throws -> AccountState {
        let session: Session
        do { session = try await client.auth.session }
        catch AuthError.sessionMissing {
            cachedProfile = nil
            ensuredUserID = nil
            return .signedOut
        }

        let user = try await client.auth.user(jwt: session.accessToken)
        guard user.id == session.user.id else { throw TaneError.invalidSession }
        let level = try await client.auth.mfa.getAuthenticatorAssuranceLevel().currentLevel
        guard level == "aal1" || level == "aal2" else { throw TaneError.invalidSession }

        let displayName = Self.extractDisplayName(from: user.userMetadata)
        let isNew: Bool
        if let lastSignIn = user.lastSignInAt {
            isNew = abs(lastSignIn.timeIntervalSince(user.createdAt)) < 120
        } else {
            isNew = false
        }
        cachedProfile = AccountProfile(
            userID: user.id,
            email: user.email ?? "",
            displayName: displayName,
            isNew: isNew
        )

        let factors = (user.factors ?? []).filter { $0.status == .verified }
        if level == "aal1", !factors.isEmpty {
            guard let totp = factors.first(where: { $0.factorType == "totp" }) else { throw TaneError.unsupportedFactor }
            return .needsTOTP(factorID: totp.id)
        }
        return .signedIn(userID: user.id)
    }

    private static func extractDisplayName(from metadata: [String: AnyJSON]) -> String {
        for key in ["display_name", "full_name", "name"] {
            if let value = metadata[key], case .string(let text) = value {
                let clean = text.trimmingCharacters(in: .whitespacesAndNewlines)
                if !clean.isEmpty, clean.count <= 120 { return clean }
            }
        }
        return ""
    }

    internal func rpc(_ name: String) async throws -> Data {
        guard Self.allowedRPCs.contains(name) else { throw TaneError.unsupportedRPC }
        let response = try await client.rpc(name).execute()
        return try validateRPCData(response.data)
    }

    internal func rpc<P: Encodable & Sendable>(_ name: String, params: P) async throws -> Data {
        guard Self.allowedRPCs.contains(name) else { throw TaneError.unsupportedRPC }
        let response = try await client.rpc(name, params: params).execute()
        return try validateRPCData(response.data)
    }

    internal func optionalRPC(_ name: String) async throws -> Data? {
        do {
            return try await rpc(name)
        } catch let error as PostgrestError where error.code == "PGRST202" || error.code == "404" {
            return nil
        }
    }

    internal func optionalRPC<P: Encodable & Sendable>(_ name: String, params: P) async throws -> Data? {
        do {
            return try await rpc(name, params: params)
        } catch let error as PostgrestError where error.code == "PGRST202" || error.code == "404" {
            return nil
        }
    }

    internal func validateRPCData(_ data: Data) throws -> Data {
        struct Status: Decodable { let ok: Bool; let code: String? }
        let status = try JSONDecoder().decode(Status.self, from: data)
        guard status.ok else {
            throw TaneError.rejected(code: status.code ?? "unknown")
        }
        return data
    }

    internal func edgeFunction(_ name: String, body: [String: Any], timeout: TimeInterval) async throws -> Data {
        guard ["weather-forecast", "unit-explanation", "product-claim"].contains(name) else { throw TaneError.unsupportedRPC }
        let session = try await client.auth.session
        var request = URLRequest(url: baseURL.appendingPathComponent("functions/v1/\(name)"))
        request.httpMethod = "POST"
        request.timeoutInterval = timeout
        request.setValue(publicKey, forHTTPHeaderField: "apikey")
        request.setValue("Bearer \(session.accessToken)", forHTTPHeaderField: "Authorization")
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.httpBody = try JSONSerialization.data(withJSONObject: body)

        let (data, response) = try await transport.data(for: request)
        guard let http = response as? HTTPURLResponse else { throw TaneError.invalidResponse }
        guard data.count <= 1_048_576 else { throw TaneError.invalidResponse }
        if http.statusCode == 401 { throw TaneError.sessionExpired }
        guard (200...299).contains(http.statusCode) else {
            if let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
               let code = obj["code"] as? String {
                throw TaneError.rejected(code: code)
            }
            throw TaneError.rejected(code: "http_\(http.statusCode)")
        }
        return try validateRPCData(data)
    }
}
