import Foundation
import TaneCore

/// Extended ViewModel actions for Group A/B/C workflows (password reset, profile/avatar/deletion,
/// security/2FA/recovery codes, garden/weather/community, products/units/transfer/recovery, rewards/proofs).
@MainActor
public extension TaneAppModel {

    // MARK: - Password Reset

    func requestPasswordReset(email: String, captchaToken: String? = nil) async -> Bool {
        guard let backend else { errorMessage = "Backend belum dikonfigurasi."; return false }
        busy = true; errorMessage = nil; defer { busy = false }
        do {
            try await backend.requestPasswordReset(email: email, captchaToken: captchaToken)
            noticeMessage = "Kode reset 6 angka dikirim ke \(email)."
            TaneHaptics.success()
            return true
        } catch let err as TaneError {
            errorMessage = err.userMessage
            TaneHaptics.error()
            return false
        } catch {
            errorMessage = "Gagal mengirim kode reset."
            return false
        }
    }

    func completePasswordReset(email: String, code: String, newPassword: String) async -> Bool {
        guard let backend else { return false }
        busy = true; errorMessage = nil; defer { busy = false }
        do {
            try await backend.verifyResetOTPAndSetPassword(email: email, code: code, newPassword: newPassword)
            noticeMessage = "Kata sandi berhasil diubah. Silakan masuk dengan sandi baru."
            TaneHaptics.success()
            return true
        } catch let err as TaneError {
            errorMessage = err.userMessage
            TaneHaptics.error()
            return false
        } catch {
            errorMessage = "Gagal mengganti kata sandi."
            return false
        }
    }

    // MARK: - Profile Avatar & Deletion

    func uploadAvatar(_ jpeg: Data) async {
        if isDemo { avatarData = jpeg; return }
        guard let backend else { return }
        do {
            try await backend.setAvatar(jpegData: jpeg)
            avatarData = jpeg
            TaneHaptics.success()
        } catch let err as TaneError {
            errorMessage = err.userMessage
        } catch {
            errorMessage = "Gagal mengunggah foto profil."
        }
    }

    func clearAvatar() async {
        if !isDemo, let backend {
            do { try await backend.clearAvatar() } catch { errorMessage = "Gagal menghapus foto profil."; return }
        }
        avatarData = nil
        TaneHaptics.tick()
    }

    func requestAccountDeletion(password: String, totpCode: String?, captchaToken: String? = nil) async -> Bool {
        guard !isDemo, let backend else { return false }
        busy = true; errorMessage = nil; defer { busy = false }
        do {
            if let totpCode { try await backend.verifyCurrentTOTP(totpCode) }
            else { try await backend.reauthenticateCurrentOwner(password: password, captchaToken: captchaToken) }
            if let deletion = try await backend.requestAccountDeletion() {
                await signOut()
                noticeMessage = "Penghapusan dijadwalkan. Masuk kembali untuk memeriksa atau membatalkannya."
                if route != .welcome { route = .deletionPending(deletion) }
            } else {
                await signOut()
            }
            TaneHaptics.warning()
            return true
        } catch let err as TaneError {
            errorMessage = err.userMessage
            return false
        } catch {
            errorMessage = "Gagal menjadwalkan penghapusan akun."
            return false
        }
    }

    func cancelAccountDeletion() async {
        guard let backend else { return }
        busy = true; errorMessage = nil; defer { busy = false }
        do {
            try await backend.cancelAccountDeletion()
            route = .main
            await refreshDashboard()
            TaneHaptics.success()
        } catch let err as TaneError {
            errorMessage = err.userMessage
        } catch {
            errorMessage = "Gagal membatalkan penghapusan akun."
        }
    }

    // MARK: - Security & 2FA

    func loadSecurityWorkspace() async {
        guard !isDemo, let backend else { return }
        accountSecurity = try? await backend.securityWorkspace()
        recoveryCodeStatus = try? await backend.recoveryCodesStatus()
    }

    func startTOTPEnrollment() async {
        guard !isDemo, let backend else { return }
        busy = true; errorMessage = nil; defer { busy = false }
        do {
            totpEnrollment = try await backend.enrollTOTP()
            TaneHaptics.tick()
        } catch let err as TaneError {
            errorMessage = err.userMessage
        } catch {
            errorMessage = "Gagal memulai pendaftaran 2FA."
        }
    }

    func confirmTOTPEnrollment(code: String) async {
        guard let enroll = totpEnrollment, let backend else { return }
        busy = true; errorMessage = nil; defer { busy = false }
        do {
            try await backend.verifyTOTPEnrollment(factorID: enroll.id, code: code)
            totpEnrollment = nil
            await loadSecurityWorkspace()
            TaneHaptics.success()
        } catch let err as TaneError {
            errorMessage = err.userMessage
            TaneHaptics.error()
        } catch {
            errorMessage = "Kode 2FA tidak cocok."
            TaneHaptics.error()
        }
    }

    func generateRecoveryCodes() async {
        guard !isDemo, let backend else { return }
        busy = true; errorMessage = nil; defer { busy = false }
        do {
            generatedRecoveryCodes = try await backend.createRecoveryCodes()
            recoveryCodeStatus = try? await backend.recoveryCodesStatus()
            TaneHaptics.success()
        } catch let err as TaneError {
            errorMessage = err.userMessage
        } catch {
            errorMessage = "Gagal membuat kode pemulihan."
        }
    }

    // MARK: - Garden, Weather & Community

    func loadWeather(latitude: Double, longitude: Double) async -> WeatherSnapshot? {
        guard !isDemo, let backend else { return nil }
        return try? await backend.weatherForecast(latitude: latitude, longitude: longitude)
    }

    func loadCommunityKnowledge(speciesID: Int) async -> CommunityKnowledge? {
        guard !isDemo, let backend else { return nil }
        return try? await backend.communityKnowledge(speciesID: speciesID)
    }

    func addSite(name: String, kind: String, placement: String) async -> Bool {
        guard !isDemo, let backend else {
            noticeMessage = "Mode latihan: lokasi kebun hanya disimpan di akun nyata."
            return true
        }
        busy = true; errorMessage = nil; defer { busy = false }
        do {
            try await backend.addSite(name: name, kind: kind == "pot" ? "pot" : "garden", placement: placement, zones: kind == "pot" ? [] : [name])
            await refreshDashboard()
            TaneHaptics.success()
            return true
        } catch let err as TaneError {
            errorMessage = err.userMessage
            return false
        } catch {
            errorMessage = "Gagal menambah lokasi kebun."
            return false
        }
    }

    func plantInSlot(slotID: String, speciesID: Int, nickname: String) async -> Bool {
        guard !isDemo, let backend else { return true }
        busy = true; errorMessage = nil; defer { busy = false }
        do {
            try await backend.plantInSlot(slotID: slotID, speciesID: speciesID, nickname: nickname)
            await refreshDashboard()
            TaneHaptics.success()
            return true
        } catch let err as TaneError {
            errorMessage = err.userMessage
            return false
        } catch {
            errorMessage = "Gagal menanam di zona ini."
            return false
        }
    }

    func switchPlant(slotID: String, outcome: String, newSpeciesID: Int, nickname: String) async -> Bool {
        guard !isDemo, let backend else { return true }
        busy = true; errorMessage = nil; defer { busy = false }
        let comps = Calendar.current.dateComponents([.year, .month, .day], from: Date())
        let sqlDate = String(format: "%04d-%02d-%02d", comps.year ?? 2026, comps.month ?? 12, comps.day ?? 9)
        do {
            try await backend.switchPlant(slotID: slotID, outcome: outcome, newSpeciesID: newSpeciesID, newNickname: nickname, onDateSQL: sqlDate)
            await refreshDashboard()
            TaneHaptics.success()
            return true
        } catch let err as TaneError {
            errorMessage = err.userMessage
            return false
        } catch {
            errorMessage = "Gagal mengganti siklus tanaman."
            return false
        }
    }

    func setSlotSharing(slotID: String, share: Bool) async {
        guard !isDemo, let backend else { return }
        do { try await backend.setSlotSharing(slotID: slotID, share: share) } catch { errorMessage = "Gagal mengubah pengaturan berbagi."; return }
        await refreshDashboard()
    }

    // MARK: - Products, Units, Profiles, Transfer & Recovery

    func loadOwnedUnitsWorkspace() async {
        guard !isDemo, let backend else { return }
        ownedUnitsWorkspace = try? await backend.ownedUnitsWorkspace()
    }

    func renameUnit(unitID: String, label: String) async {
        guard !isDemo, let backend else { return }
        do {
            try await backend.renameUnit(unitID: unitID, label: label)
            await loadOwnedUnitsWorkspace()
            await refreshDashboard()
            TaneHaptics.success()
        } catch let err as TaneError { errorMessage = err.userMessage } catch { errorMessage = "Permintaan gagal. Coba lagi." }
    }

    func archiveUnit(unitID: String) async {
        guard !isDemo, let backend else { return }
        do {
            try await backend.archiveUnit(unitID: unitID)
            await loadOwnedUnitsWorkspace()
            await refreshDashboard()
            TaneHaptics.tick()
        } catch let err as TaneError { errorMessage = err.userMessage } catch { errorMessage = "Permintaan gagal. Coba lagi." }
    }

    func restoreUnit(unitID: String) async {
        guard !isDemo, let backend else { return }
        do {
            try await backend.restoreUnit(unitID: unitID)
            await loadOwnedUnitsWorkspace()
            await refreshDashboard()
            TaneHaptics.success()
        } catch let err as TaneError { errorMessage = err.userMessage } catch { errorMessage = "Permintaan gagal. Coba lagi." }
    }

    func placeDevice(deviceID: String, unitID: String?) async {
        guard !isDemo, let backend else { return }
        do {
            try await backend.placeDevice(deviceID: deviceID, unitID: unitID)
            await loadOwnedUnitsWorkspace()
            await refreshDashboard()
            TaneHaptics.success()
        } catch let err as TaneError { errorMessage = err.userMessage } catch { errorMessage = "Permintaan gagal. Coba lagi." }
    }

    func loadPublishedProfileDetails(versionID: String) async -> PublishedProfileDetails? {
        guard !isDemo, let backend else { return nil }
        return try? await backend.publishedProfileDetails(versionID: versionID)
    }

    func assignUnitProfile(unitID: String, profileVersionID: String) async -> Bool {
        guard !isDemo, let backend else { return true }
        busy = true; errorMessage = nil; defer { busy = false }
        do {
            try await backend.assignUnitProfile(unitID: unitID, profileVersionID: profileVersionID)
            await loadOwnedUnitsWorkspace()
            await refreshDashboard()
            TaneHaptics.success()
            return true
        } catch let err as TaneError {
            errorMessage = err.userMessage
            return false
        } catch {
            errorMessage = "Gagal menerapkan profil agronomi."
            return false
        }
    }

    func lookupProductPublicStatus(serial: String) async -> ProductPublicStatus? {
        guard !isDemo, let backend else { return nil }
        return try? await backend.productPublicStatus(serial: serial)
    }

    func requestActivationChallenge(serial: String) async {
        guard !isDemo, let backend else { return }
        busy = true; errorMessage = nil; defer { busy = false }
        do {
            activationChallenge = try await backend.issueActivationNonce(serial: serial)
            TaneHaptics.tick()
        } catch let err as TaneError {
            errorMessage = err.userMessage
        } catch {
            errorMessage = "Gagal membuat challenge aktivasi."
        }
    }

    func claimProduct(nonceID: String, sealedCode: String, signature: String) async {
        guard !isDemo, let backend else { return }
        busy = true; errorMessage = nil; defer { busy = false }
        do {
            _ = try await backend.claimProduct(nonceID: nonceID, sealedCode: sealedCode, signature: signature)
            activationChallenge = nil
            noticeMessage = "Produk berhasil diklaim ke akun Anda."
            await refreshDashboard()
            await loadOwnedUnitsWorkspace()
            TaneHaptics.success()
        } catch let err as TaneError {
            errorMessage = err.userMessage
            TaneHaptics.error()
        } catch {
            errorMessage = "Klaim produk gagal."
        }
    }

    func startProductTransfer(productID: String) async {
        guard !isDemo, let backend else { return }
        busy = true; errorMessage = nil; defer { busy = false }
        do {
            let offer = try await backend.createTransferOffer(productID: productID)
            activeTransferOffer = offer
            activeTransferProductID = productID
            TaneHaptics.success()
        } catch TaneError.rejected(let code) where code == "reauth_required" || code == "step_up_required" {
            if accountSecurity == nil {
                accountSecurity = try? await backend.securityWorkspace()
            }
            transferReauthProductID = productID
        } catch let err as TaneError {
            errorMessage = err.userMessage
        } catch {
            errorMessage = "Gagal membuat transfer kepemilikan."
        }
    }

    func reverifyAndCreateTransfer(productID: String, password: String?, totpCode: String?, captchaToken: String? = nil) async -> Bool {
        guard !isDemo, let backend else { return false }
        busy = true; errorMessage = nil; defer { busy = false }
        do {
            if let code = totpCode {
                try await backend.verifyCurrentTOTP(code)
            } else if let pass = password {
                try await backend.reauthenticateCurrentOwner(password: pass, captchaToken: captchaToken)
            } else { throw TaneError.invalidCredentials }
            let offer = try await backend.createTransferOffer(productID: productID)
            activeTransferOffer = offer
            activeTransferProductID = productID
            transferReauthProductID = nil
            TaneHaptics.success()
            return true
        } catch let err as TaneError {
            errorMessage = err.userMessage
            TaneHaptics.error()
            return false
        } catch {
            errorMessage = "Verifikasi ulang gagal."
            return false
        }
    }

    func cancelProductTransfer(productID: String) async {
        guard !isDemo, let backend else { return }
        do { try await backend.cancelTransferOffer(productID: productID) } catch { errorMessage = "Gagal membatalkan transfer."; return }
        activeTransferOffer = nil
        activeTransferProductID = nil
        TaneHaptics.tick()
    }

    func acceptProductTransfer(serial: String, code: String) async {
        guard !isDemo, let backend else { return }
        busy = true; errorMessage = nil; defer { busy = false }
        do {
            _ = try await backend.acceptTransfer(serial: serial, code: code)
            noticeMessage = "Transfer kepemilikan diterima."
            await refreshDashboard()
            await loadOwnedUnitsWorkspace()
            TaneHaptics.success()
        } catch let err as TaneError {
            errorMessage = err.userMessage
            TaneHaptics.error()
        } catch {
            errorMessage = "Kode transfer tidak valid."
        }
    }

    func submitOwnershipRecovery(serial: String, statement: String, evidence: [RecoveryEvidence]) async -> Bool {
        guard !isDemo, let backend else { return false }
        busy = true; errorMessage = nil; defer { busy = false }
        do {
            try await backend.openOwnershipRecovery(serial: serial, statement: statement, evidence: evidence)
            noticeMessage = "Permohonan pemulihan kepemilikan dikirim."
            TaneHaptics.success()
            return true
        } catch let err as TaneError {
            errorMessage = err.userMessage
            return false
        } catch {
            errorMessage = "Gagal mengirim pemulihan kepemilikan."
            return false
        }
    }

    // MARK: - Rewards, Appeals & Chain Proofs

    func loadRewardsWorkspace() async {
        guard !isDemo, let backend else { return }
        rewardWorkspace = try? await backend.rewardsWorkspace()
    }

    func reserveReward(itemID: String, otp: String?) async -> Bool {
        guard !isDemo, let backend else { return true }
        busy = true; errorMessage = nil; defer { busy = false }
        do {
            try await backend.reserveReward(itemID: itemID, otp: otp)
            await loadRewardsWorkspace()
            await refreshDashboard()
            TaneHaptics.success()
            return true
        } catch let err as TaneError {
            errorMessage = err.userMessage
            TaneHaptics.error()
            return false
        } catch {
            errorMessage = "Penukaran reward gagal."
            return false
        }
    }

    func cancelRedemption(id: String) async {
        guard !isDemo, let backend else { return }
        do { try await backend.cancelRedemption(redemptionID: id) } catch { errorMessage = "Gagal membatalkan penukaran."; return }
        await loadRewardsWorkspace()
        await refreshDashboard()
        TaneHaptics.tick()
    }

    func submitRewardAppeal(kind: String, statement: String, subjectID: String, requestID: UUID) async -> Bool {
        guard !isDemo, let backend, !busy else { return false }
        busy = true
        defer { busy = false }
        do {
            try await backend.openRewardAppeal(kind: kind, statement: statement, subjectID: subjectID, requestID: requestID)
            noticeMessage = "Banding Sinar berhasil dikirim."
            return true
        } catch {
            errorMessage = (error as? TaneError)?.userMessage ?? "Gagal mengirim banding."
            return false
        }
    }

    func loadChainProofs() async {
        guard !isDemo, let backend else { return }
        chainProofs = (try? await backend.chainProofs()) ?? []
    }
}
