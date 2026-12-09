import Foundation
import Supabase

/// Full owner workflow parity on `TaneBackend` (password reset, profile/avatar/deletion, 2FA/recovery codes,
/// garden switching/community, product claim/transfer/recovery, unit archive/history, rewards/appeals, chain proofs).
public extension TaneBackend {

    // MARK: - Password Reset & Step-Up Re-Auth

    func requestPasswordReset(email: String, captchaToken: String? = nil) async throws {
        try await begin()
        defer { finish() }
        let clean = email.trimmingCharacters(in: .whitespacesAndNewlines)
        guard clean.contains("@"), clean.utf8.count <= 320 else { throw TaneError.invalidCredentials }
        try await client.auth.resetPasswordForEmail(clean, captchaToken: captchaToken)
    }

    func verifyResetOTPAndSetPassword(email: String, code: String, newPassword: String) async throws {
        try await begin()
        defer { finish() }
        let clean = email.trimmingCharacters(in: .whitespacesAndNewlines)
        guard clean.contains("@"), code.utf8.count == 6, code.utf8.allSatisfy({ (48...57).contains($0) }) else {
            throw TaneError.invalidCode
        }
        guard (8...256).contains(newPassword.count) else { throw TaneError.invalidCredentials }
        _ = try await client.auth.verifyOTP(email: clean, token: code, type: .recovery)
        do {
            _ = try await client.auth.update(user: UserAttributes(password: newPassword))
        } catch {
            try? await client.auth.signOut(scope: .local)
            throw error
        }
        do { try await client.auth.signOut(scope: .local) }
        catch { guard client.auth.currentSession == nil else { throw error } }
        cachedProfile = nil
        ensuredUserID = nil
    }

    /// Re-verifies current owner password (used for step-up transfer & account deletion when MFA is off).
    func reauthenticateCurrentOwner(password: String, captchaToken: String? = nil) async throws {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        guard let email = cachedProfile?.email, !email.isEmpty else { throw TaneError.invalidSession }
        guard !password.isEmpty, password.count <= 256 else { throw TaneError.invalidCredentials }
        let session = try await client.auth.signIn(email: email, password: password, captchaToken: captchaToken)
        guard session.user.id == cachedProfile?.userID else { throw TaneError.invalidSession }
    }

    // MARK: - Profile Avatar & Account Deletion

    func myAvatar() async throws -> Data? {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        guard let data = try await optionalRPC("my_avatar"),
              let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let b64 = obj["avatar_base64"] as? String ?? (obj["avatar"] as? [String: Any])?["data"] as? String,
              !b64.isEmpty
        else { return nil }
        return Data(base64Encoded: b64)
    }

    func setAvatar(jpegData: Data) async throws {
        try await begin()
        defer { finish() }
        guard jpegData.count <= 262_144 else { throw TaneError.rejected(code: "avatar_too_large") }
        _ = try await requireSignedIn()
        struct Params: Encodable, Sendable { let p_mime: String; let p_data: String }
        _ = try await rpc("set_my_avatar", params: Params(p_mime: "image/jpeg", p_data: jpegData.base64EncodedString()))
    }

    func clearAvatar() async throws {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        _ = try await rpc("clear_my_avatar")
    }

    func myAccountDeletion() async throws -> AccountDeletion? {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        guard let data = try await optionalRPC("my_account_deletion") else { return nil }
        return try PayloadParsers.parseAccountDeletion(data)
    }

    func requestAccountDeletion() async throws -> AccountDeletion? {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        let data = try await rpc("request_account_deletion")
        return try PayloadParsers.parseAccountDeletion(data)
    }

    func cancelAccountDeletion() async throws {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        _ = try await rpc("cancel_account_deletion")
    }

    // MARK: - Security, TOTP Enrollment & Recovery Codes

    func securityWorkspace() async throws -> AccountSecurity {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        let data = try await rpc("security_workspace")
        return try PayloadParsers.parseAccountSecurity(data)
    }

    func verifyCurrentTOTP(_ code: String) async throws {
        try await begin()
        defer { finish() }
        guard code.utf8.count == 6, code.utf8.allSatisfy({ (48...57).contains($0) }) else { throw TaneError.invalidCode }
        let user = try await client.auth.user()
        guard let factor = user.factors?.first(where: { $0.status == .verified && $0.factorType == "totp" }) else {
            throw TaneError.verificationRequired
        }
        try await client.auth.mfa.challengeAndVerify(params: .init(factorId: factor.id, code: code))
    }

    func enrollTOTP(friendlyName: String = "Tane iPhone") async throws -> TotpEnrollment {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        let session = try await client.auth.session
        var request = URLRequest(url: baseURL.appendingPathComponent("auth/v1/factors"))
        request.httpMethod = "POST"
        request.timeoutInterval = 20
        request.setValue(publicKey, forHTTPHeaderField: "apikey")
        request.setValue("Bearer \(session.accessToken)", forHTTPHeaderField: "Authorization")
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.httpBody = try JSONSerialization.data(withJSONObject: [
            "factor_type": "totp",
            "issuer": "Tane",
            "friendly_name": friendlyName,
        ])
        let (data, response) = try await transport.data(for: request)
        guard let http = response as? HTTPURLResponse, (200...299).contains(http.statusCode),
              let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let id = obj["id"] as? String,
              let totp = obj["totp"] as? [String: Any],
              let secret = totp["secret"] as? String,
              let uri = totp["uri"] as? String
        else { throw TaneError.invalidResponse }
        return TotpEnrollment(id: id, secret: secret, uri: uri)
    }

    func verifyTOTPEnrollment(factorID: String, code: String) async throws {
        try await begin()
        defer { finish() }
        guard code.utf8.count == 6, code.utf8.allSatisfy({ (48...57).contains($0) }) else { throw TaneError.invalidCode }
        _ = try await requireSignedIn()
        try await client.auth.mfa.challengeAndVerify(params: .init(factorId: factorID, code: code))
    }

    func createRecoveryCodes() async throws -> [String] {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        let data = try await rpc("create_my_recovery_codes")
        guard let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let codes = obj["codes"] as? [String]
        else { throw TaneError.invalidResponse }
        return codes
    }

    func recoveryCodesStatus() async throws -> RecoveryCodeStatus? {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        guard let data = try await optionalRPC("my_recovery_codes_status") else { return nil }
        return try PayloadParsers.parseRecoveryCodeStatus(data)
    }

    // MARK: - Garden Switching & Community Sharing

    func switchPlant(
        slotID: String,
        outcome: String,
        newSpeciesID: Int,
        newNickname: String,
        onDateSQL: String
    ) async throws {
        try await begin()
        defer { finish() }
        guard ["berhasil", "gagal", "dihentikan"].contains(outcome) else { throw TaneError.rejected(code: "invalid_outcome") }
        _ = try await requireSignedIn()
        struct Params: Encodable, Sendable {
            let p_request_id: String
            let p_slot_id: String
            let p_outcome: String
            let p_species_id: Int
            let p_on: String
            let p_nickname: String
        }
        _ = try await rpc("switch_my_plant", params: Params(
            p_request_id: UUID().uuidString.lowercased(),
            p_slot_id: slotID,
            p_outcome: outcome,
            p_species_id: newSpeciesID,
            p_on: onDateSQL,
            p_nickname: newNickname.trimmingCharacters(in: .whitespacesAndNewlines)
        ))
    }

    func setSlotSharing(slotID: String, share: Bool) async throws {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        struct Params: Encodable, Sendable { let p_slot_id: String; let p_share: Bool }
        _ = try await rpc("set_slot_sharing", params: Params(p_slot_id: slotID, p_share: share))
    }

    func shareCycle(cycleID: String, wateringIntervalDays: Double, moistureLow: Double, moistureHigh: Double) async throws {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        struct Params: Encodable, Sendable {
            let p_request_id: String
            let p_cycle_id: String
            let p_watering_interval_days: Double
            let p_moisture_low: Double
            let p_moisture_high: Double
        }
        _ = try await rpc("share_my_cycle", params: Params(
            p_request_id: UUID().uuidString.lowercased(),
            p_cycle_id: cycleID,
            p_watering_interval_days: wateringIntervalDays,
            p_moisture_low: moistureLow,
            p_moisture_high: moistureHigh
        ))
    }

    func unshareCycle(cycleID: String) async throws {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        struct Params: Encodable, Sendable { let p_cycle_id: String }
        _ = try await rpc("unshare_my_cycle", params: Params(p_cycle_id: cycleID))
    }

    func communityKnowledge(speciesID: Int) async throws -> CommunityKnowledge? {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        struct Params: Encodable, Sendable { let p_species_id: Int }
        guard let data = try await optionalRPC("community_knowledge", params: Params(p_species_id: speciesID)) else { return nil }
        return try PayloadParsers.parseCommunityKnowledge(data, speciesID: speciesID)
    }

    // MARK: - Owned Units Lifecycle, Product Claim, Transfer & Recovery

    func ownedUnitsWorkspace() async throws -> OwnedUnitsWorkspace {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        return try PayloadParsers.parseOwnedUnitsWorkspace(await rpc("my_units"))
    }

    func archiveUnit(unitID: String) async throws {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        struct Params: Encodable, Sendable { let p_unit_id: String }
        _ = try await rpc("archive_my_unit", params: Params(p_unit_id: unitID))
    }

    func restoreUnit(unitID: String) async throws {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        struct Params: Encodable, Sendable { let p_unit_id: String }
        _ = try await rpc("restore_my_unit", params: Params(p_unit_id: unitID))
    }

    func unitHistory(unitID: String) async throws -> [UnitLifecycleEvent] {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        struct Params: Encodable, Sendable { let p_unit_id: String }
        let data = try await rpc("my_unit_history", params: Params(p_unit_id: unitID))
        guard let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let rows = obj["events"] as? [[String: Any]]
        else { return [] }
        return rows.compactMap { row in
            guard let action = row["action"] as? String,
                  let atStr = row["created_at"] as? String,
                  let at = TaneDates.parseISO(atStr)
            else { return nil }
            return UnitLifecycleEvent(action: action, createdAt: at)
        }
    }

    func productPublicStatus(serial: String) async throws -> ProductPublicStatus {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        struct Params: Encodable, Sendable { let p_serial: String }
        let data = try await rpc("product_public_status", params: Params(p_serial: serial.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()))
        return try PayloadParsers.parseProductPublicStatus(data)
    }

    func issueActivationNonce(serial: String) async throws -> ActivationChallenge {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        struct Params: Encodable, Sendable { let p_serial: String }
        let data = try await rpc("issue_activation_nonce", params: Params(p_serial: serial.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()))
        guard let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let nonceID = obj["nonce_id"] as? String,
              let challenge = obj["challenge"] as? String,
              let expStr = obj["expires_at"] as? String,
              let exp = TaneDates.parseISO(expStr)
        else { throw TaneError.invalidResponse }
        return ActivationChallenge(nonceID: nonceID, challenge: challenge, expiresAt: exp)
    }

    func claimProduct(nonceID: String, sealedCode: String, signature: String) async throws -> OwnershipReceipt {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        let body: [String: Any] = [
            "nonce_id": nonceID,
            "sealed_code": sealedCode.trimmingCharacters(in: .whitespacesAndNewlines),
            "signature": signature.trimmingCharacters(in: .whitespacesAndNewlines),
        ]
        let data = try await edgeFunction("product-claim", body: body, timeout: 25)
        guard let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let productID = obj["product_id"] as? String
        else { throw TaneError.invalidResponse }
        return OwnershipReceipt(productID: productID, ownershipID: obj["ownership_id"] as? String, idempotent: (obj["idempotent"] as? Bool) == true)
    }

    func createTransferOffer(productID: String) async throws -> TransferOffer {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        struct Params: Encodable, Sendable { let p_product_id: String }
        let data = try await rpc("create_transfer_offer", params: Params(p_product_id: productID))
        guard let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let transferID = obj["transfer_id"] as? String,
              let code = obj["code"] as? String,
              let expStr = obj["expires_at"] as? String,
              let exp = TaneDates.parseISO(expStr)
        else { throw TaneError.invalidResponse }
        return TransferOffer(transferID: transferID, code: code, expiresAt: exp)
    }

    func cancelTransferOffer(productID: String) async throws {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        struct Params: Encodable, Sendable { let p_product_id: String }
        _ = try await rpc("cancel_transfer_offer", params: Params(p_product_id: productID))
    }

    func acceptTransfer(serial: String, code: String) async throws -> OwnershipReceipt {
        try await begin()
        defer { finish() }
        let cleanCode = code.uppercased().replacingOccurrences(of: " ", with: "").replacingOccurrences(of: "-", with: "")
        guard cleanCode.count == 32 else { throw TaneError.rejected(code: "invalid_transfer_code") }
        _ = try await requireSignedIn()
        struct Params: Encodable, Sendable { let p_serial: String; let p_code: String }
        let data = try await rpc("accept_transfer", params: Params(p_serial: serial.trimmingCharacters(in: .whitespacesAndNewlines).uppercased(), p_code: cleanCode))
        guard let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let productID = obj["product_id"] as? String
        else { throw TaneError.invalidResponse }
        return OwnershipReceipt(productID: productID, ownershipID: obj["ownership_id"] as? String, idempotent: (obj["idempotent"] as? Bool) == true)
    }

    func openOwnershipRecovery(serial: String, statement: String, evidence: [RecoveryEvidence]) async throws {
        try await begin()
        defer { finish() }
        let cleanStmt = statement.trimmingCharacters(in: .whitespacesAndNewlines)
        guard cleanStmt.count >= 20, cleanStmt.count <= 2000 else { throw TaneError.rejected(code: "statement_too_short") }
        guard !evidence.isEmpty else { throw TaneError.rejected(code: "evidence_required") }
        _ = try await requireSignedIn()
        struct EvidenceParam: Encodable, Sendable { let kind: String; let reference: String; let sha256: String? }
        struct Params: Encodable, Sendable {
            let p_request_id: String
            let p_serial: String
            let p_statement: String
            let p_evidence: [EvidenceParam]
        }
        _ = try await rpc("open_ownership_recovery", params: Params(
            p_request_id: UUID().uuidString.lowercased(),
            p_serial: serial.trimmingCharacters(in: .whitespacesAndNewlines).uppercased(),
            p_statement: cleanStmt,
            p_evidence: evidence.map { EvidenceParam(kind: $0.kind, reference: $0.reference, sha256: $0.sha256) }
        ))
    }

    func ownershipRecoveries() async throws -> [OwnershipRecovery] {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        guard let data = try await optionalRPC("my_ownership_recoveries"),
              let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let rows = obj["cases"] as? [[String: Any]]
        else { return [] }
        return rows.compactMap { row in
            guard let id = row["id"] as? String,
                  let serial = (row["serial_public"] as? String) ?? (row["serial"] as? String),
                  let stmt = row["statement"] as? String,
                  let status = row["status"] as? String,
                  let atStr = row["created_at"] as? String,
                  let at = TaneDates.parseISO(atStr)
            else { return nil }
            return OwnershipRecovery(id: id, serial: serial, statement: stmt, status: status, createdAt: at)
        }
    }

    func withdrawOwnershipRecovery(caseID: String) async throws {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        struct Params: Encodable, Sendable { let p_case_id: String }
        _ = try await rpc("withdraw_ownership_recovery", params: Params(p_case_id: caseID))
    }

    // MARK: - Rewards, Appeals & Chain Proofs

    func rewardsWorkspace() async throws -> RewardWorkspace {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        return try PayloadParsers.parseRewardsWorkspace(await rpc("reward_workspace"))
    }

    func reserveReward(itemID: String, otp: String? = nil) async throws {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        struct Params: Encodable, Sendable { let p_item_id: String; let p_request_id: String }
        let params = Params(p_item_id: itemID, p_request_id: UUID().uuidString.lowercased())
        do {
            _ = try await rpc("reserve_my_reward", params: params)
        } catch TaneError.rejected(let code) where code == "step_up_required" || code == "reauth_required" {
            guard let otp, otp.utf8.count == 6, otp.utf8.allSatisfy({ (48...57).contains($0) }) else {
                throw TaneError.rejected(code: code)
            }
            let session = try await client.auth.session
            let user = try await client.auth.user(jwt: session.accessToken)
            guard let totp = (user.factors ?? []).first(where: { $0.status == .verified && $0.factorType == "totp" }) else {
                throw TaneError.rejected(code: "mfa_required")
            }
            try await client.auth.mfa.challengeAndVerify(params: .init(factorId: totp.id, code: otp))
            _ = try await rpc("reserve_my_reward", params: params)
        }
    }

    func cancelRedemption(redemptionID: String) async throws {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        struct Params: Encodable, Sendable { let p_id: String }
        _ = try await rpc("cancel_my_redemption", params: Params(p_id: redemptionID))
    }

    func openRewardAppeal(kind: String, statement: String, subjectID: String, requestID: UUID) async throws {
        try await begin()
        defer { finish() }
        let clean = statement.trimmingCharacters(in: .whitespacesAndNewlines)
        guard clean.count >= 10 else { throw TaneError.rejected(code: "statement_too_short") }
        _ = try await requireSignedIn()
        guard let subjectID = UUID(uuidString: subjectID), ["energy_missing", "redemption_issue"].contains(kind) else {
            throw TaneError.rejected(code: "invalid_subject")
        }
        let params: [String: AnyJSON] = [
            "p_request_id": .string(requestID.uuidString), "p_statement": .string(clean),
            "p_energy_window_id": kind == "energy_missing" ? .string(subjectID.uuidString) : .null,
            "p_redemption_id": kind == "redemption_issue" ? .string(subjectID.uuidString) : .null
        ]
        _ = try await rpc("open_reward_appeal", params: params)
    }

    func rewardCases() async throws -> [RewardCase] {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        guard let data = try await optionalRPC("my_reward_cases"),
              let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let rows = obj["cases"] as? [[String: Any]]
        else { return [] }
        return rows.compactMap { row in
            guard let id = row["id"] as? String,
                  let kind = row["kind"] as? String,
                  let status = row["status"] as? String,
                  let stmt = row["statement"] as? String,
                  let atStr = row["created_at"] as? String,
                  let at = TaneDates.parseISO(atStr)
            else { return nil }
            return RewardCase(id: id, kind: kind, status: status, statement: stmt, createdAt: at)
        }
    }

    func chainProofs() async throws -> [ChainProof] {
        try await begin()
        defer { finish() }
        _ = try await requireSignedIn()
        guard let data = try await optionalRPC("my_chain_proofs") else { return [] }
        return try PayloadParsers.parseChainProofs(data)
    }
}
