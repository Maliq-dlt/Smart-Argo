import Foundation
import SwiftUI
import WidgetKit
import Combine
import TaneCore

public enum TaneTab: String, CaseIterable, Identifiable, Sendable {
    case today
    case activity
    case account

    public var id: String { rawValue }

    public var title: String {
        switch self {
        case .today: return "Hari ini"
        case .activity: return "Aktivitas"
        case .account: return "Akun"
        }
    }

    public var symbol: String {
        switch self {
        case .today: return "leaf"
        case .activity: return "chart.xyaxis.line"
        case .account: return "person.crop.circle"
        }
    }
}

public enum RootRoute: Equatable, Sendable {
    case welcome
    case mfa(factorID: String)
    case intro
    case deletionPending(AccountDeletion)
    case main
}

@MainActor
public final class TaneAppModel: ObservableObject {
    @Published public var route: RootRoute = .welcome
    @Published public var selectedTab: TaneTab = .today
    @Published public var selectedUnitID: String?
    @Published public var deepLinkPotID: String?

    @Published public var launchReady = false
    @Published public var showLaunchCurtain = true
    @Published public var loginPlaySet: MascotPlaySet?

    @Published public var profile: AccountProfile?
    @Published public var snapshot = DashboardSnapshot()
    @Published public var histories: [String: [SensorReading]] = [:]
    @Published public var journalByUnit: [String: [CareJournalEntry]] = [:]
    @Published public var outlookByUnit: [String: WateringOutlook] = [:]
    @Published public var risesByUnit: [String: [WateringRise]] = [:]
    @Published public var healthByUnit: [String: UnitHealth] = [:]
    @Published public var availableProfiles: [PublishedUnitProfile] = []
    @Published public var cachedAt: Date?

    // Group B & C workflow states
    @Published public var avatarData: Data?
    @Published public var accountSecurity: AccountSecurity?
    @Published public var totpEnrollment: TotpEnrollment?
    @Published public var generatedRecoveryCodes: [String]?
    @Published public var recoveryCodeStatus: RecoveryCodeStatus?
    @Published public var ownedUnitsWorkspace: OwnedUnitsWorkspace?
    @Published public var activeTransferOffer: TransferOffer?
    @Published public var activeTransferProductID: String?
    @Published public var transferReauthProductID: String?
    @Published public var activationChallenge: ActivationChallenge?
    @Published public var rewardWorkspace: RewardWorkspace?
    @Published public var chainProofs: [ChainProof] = []

    @Published public var busy = false
    @Published public var errorMessage: String?
    @Published public var noticeMessage: String?
    @Published public var nagiBubble: String?
    @Published public var pendingUndoUnitID: String?

    public let liveActivity = TaneLiveActivityController()
    public let notifications = CareNotificationsManager()
    public let backendConfigured: Bool
    public let turnstileSiteKey: String?
    internal let backend: TaneBackend?
    private var pendingJournal: [String: (kind: String, note: String, amount: Double?, observed: Date?, id: UUID, at: Date)] = [:]
    private var pendingCreation: [String: (profile: String, label: String, id: UUID)] = [:]
    @Published private(set) var journalNext: [String: JournalCursor] = [:]
    @Published private(set) var pagingJournal = Set<String>()
    private var detailLoads: [String: Task<Void, Never>] = [:]
    private var detailLoadedAt: [String: Date] = [:]
    private var journalSaving = Set<String>()
    private var bubbleTask: Task<Void, Never>?
    private var undoTask: Task<Void, Never>?

    private var observations = Set<AnyCancellable>()

    public init() {
        let info = Bundle.main.infoDictionary ?? [:]
        let rawURL = (info["TANE_SUPABASE_URL"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let rawKey = (info["TANE_SUPABASE_ANON_KEY"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let rawTurnstile = (info["TANE_TURNSTILE_SITE_KEY"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        self.turnstileSiteKey = rawTurnstile.isEmpty ? nil : rawTurnstile
        if let url = URL(string: rawURL), let api = try? TaneBackend(url: url, publicKey: rawKey) {
            self.backend = api
            self.backendConfigured = true
        } else {
            self.backend = nil
            self.backendConfigured = false
        }
        liveActivity.objectWillChange.merge(with: notifications.objectWillChange)
            .sink { [weak self] _ in self?.objectWillChange.send() }
            .store(in: &observations)
    }

    public var hasSensitiveSecretVisible: Bool {
        if case .mfa = route { return true }
        return totpEnrollment != nil ||
            !(generatedRecoveryCodes ?? []).isEmpty ||
            activeTransferOffer != nil ||
            transferReauthProductID != nil ||
            activationChallenge != nil
    }

    public var isDemo: Bool { snapshot.demo }

    public var displayName: String {
        if isDemo { return "" }
        return profile?.displayName ?? ""
    }

    public var emailLabel: String {
        if isDemo { return "Mode latihan tanpa akun" }
        return profile?.email ?? ""
    }

    public var islandSummary: DynamicIslandSummary? {
        DynamicIslandSummary.project(from: snapshot, selectedUnitID: selectedUnitID)
    }

    /// The in-app Notch Island's lines, as on Android: the pot shown in the Live Activity is the pin.
    public func islandNews(now: Date = Date()) -> [IslandNews] {
        IslandFeed.items(snapshot: snapshot, journal: journalByUnit,
                         pendingWatering: pendingUndoUnitID.map { ($0, now) },
                         pinnedUnitID: liveActivity.activePotID, selectedUnitID: selectedUnitID, now: now)
    }

    public func islandHeld(now: Date = Date()) -> Set<String> {
        IslandFeed.wateringHeld(snapshot: snapshot, journal: journalByUnit,
                                pendingWatering: pendingUndoUnitID.map { ($0, now) }, now: now)
    }

    public func openPotFromIsland(_ id: String) {
        TaneMotion.instant {
            selectedTab = .today
            selectedUnitID = id
            deepLinkPotID = id
        }
    }

    // MARK: - Lifecycle

    public func bootstrap() async {
        defer { launchReady = true }
        guard let backend else { return }
        do {
            let state = try await backend.restoreSession()
            await applyAccountState(state, triggerCurtain: false)
        } catch {
            route = .welcome
        }
    }

    /// Sample journal used only by the practice-mode recap and streak.
    var summaryJournal: [String: [CareJournalEntry]] {
        guard isDemo else { return journalByUnit }
        let calendar = Calendar.current
        let now = Date()
        guard journalByUnit.values.joined().allSatisfy({ calendar.isDate($0.observedAt, inSameDayAs: now) }) else { return journalByUnit }
        var result = journalByUnit
        for unit in snapshot.units {
            var seed = unit.id.utf8.reduce(UInt32(7)) { ($0 &* 31) &+ UInt32($1) }
            func random() -> Double {
                seed = seed &* 1664525 &+ 1013904223
                return Double(seed) / 4294967296
            }
            var at = now.addingTimeInterval(-361 * 86400)
            while at < now {
                let dry = (6...10).contains(calendar.component(.month, from: at))
                func entry(_ stamp: Date, amount: Double) -> CareJournalEntry {
                    CareJournalEntry(id: "contoh-\(unit.id)-\(Int(stamp.timeIntervalSince1970))", kind: "watering", note: nil, observedAt: stamp, amountML: amount)
                }
                result[unit.id, default: []].append(entry(at, amount: 200))
                if dry && random() < 0.3 {
                    let afternoon = at.addingTimeInterval(8 * 3600)
                    if afternoon <= now { result[unit.id, default: []].append(entry(afternoon, amount: 150)) }
                }
                at = at.addingTimeInterval(Double(dry ? 1 + Int(random() * 2) : 2 + Int(random() * 3)) * 86400)
            }
        }
        return result
    }

    public func enterDemoMode() {
        let loaded: (snapshot: DashboardSnapshot, histories: [String: [SensorReading]])
        if let url = Bundle.main.url(forResource: "demo-scenarios", withExtension: "json")
            ?? Bundle.main.url(forResource: "demo-scenarios", withExtension: "json", subdirectory: "Data"),
           let data = try? Data(contentsOf: url),
           let parsed = try? DemoCatalog.load(from: data) {
            loaded = parsed
        } else {
            loaded = DemoCatalog.fallbackSnapshot()
        }
        snapshot = loaded.snapshot
        OverviewCache.saveWidgetSummary(islandSummary)
        WidgetCenter.shared.reloadTimelines(ofKind: "TaneCareHomeWidget")
        histories = loaded.histories
        selectedUnitID = snapshot.units.first?.id
        errorMessage = nil
        noticeMessage = nil
        loginPlaySet = MascotPlayRotation.shared.next()
        route = .main
        selectedTab = .today
        TaneHaptics.success()
    }

    public func signIn(email: String, password: String, captchaToken: String? = nil) async {
        guard let backend else {
            errorMessage = "Backend Supabase belum dikonfigurasi pada build ini. Gunakan \"Coba tanpa akun\" atau isi Config/Local.xcconfig."
            TaneHaptics.warning()
            return
        }
        busy = true
        errorMessage = nil
        defer { busy = false }
        do {
            let state = try await backend.signIn(email: email, password: password, captchaToken: captchaToken)
            await applyAccountState(state, triggerCurtain: true)
        } catch let err as TaneError {
            errorMessage = err.userMessage
            TaneHaptics.error()
        } catch {
            errorMessage = "Gagal masuk: \(error.localizedDescription)"
            TaneHaptics.error()
        }
    }

    public func signUp(email: String, password: String, name: String, captchaToken: String? = nil) async -> Bool {
        guard let backend else {
            errorMessage = "Backend Supabase belum dikonfigurasi pada build ini."
            return false
        }
        busy = true
        errorMessage = nil
        defer { busy = false }
        do {
            let state = try await backend.signUp(email: email, password: password, displayName: name, captchaToken: captchaToken)
            if state != .signedOut {
                await applyAccountState(state, triggerCurtain: true)
                return false
            }
            noticeMessage = "Kode verifikasi 6 angka dikirim ke \(email)."
            return true
        } catch let err as TaneError {
            errorMessage = err.userMessage
            TaneHaptics.error()
            return false
        } catch {
            errorMessage = "Gagal mendaftar: \(error.localizedDescription)"
            TaneHaptics.error()
            return false
        }
    }

    public func verifySignupOTP(email: String, code: String) async {
        guard let backend else { return }
        busy = true
        errorMessage = nil
        defer { busy = false }
        do {
            let state = try await backend.verifySignupOTP(email: email, code: code)
            await applyAccountState(state, triggerCurtain: true)
        } catch let err as TaneError {
            errorMessage = err.userMessage
            TaneHaptics.error()
        } catch {
            errorMessage = "Verifikasi gagal: \(error.localizedDescription)"
            TaneHaptics.error()
        }
    }

    public func verifyTOTP(code: String) async {
        guard let backend else { return }
        busy = true
        errorMessage = nil
        defer { busy = false }
        do {
            let state = try await backend.verifyTOTP(code)
            await applyAccountState(state, triggerCurtain: true)
        } catch let err as TaneError {
            errorMessage = err.userMessage
            TaneHaptics.error()
        } catch {
            errorMessage = "Kode 2FA tidak valid."
            TaneHaptics.error()
        }
    }

    public func signOut() async {
        var revoked = true
        if !isDemo, let backend {
            do { revoked = try await backend.signOut() }
            catch { errorMessage = (error as? TaneError)?.userMessage ?? "Gagal keluar dari akun. Coba lagi."; return }
        }
        await clearOwnerState(revoked: revoked)
        TaneHaptics.tick()
    }

    private func clearOwnerState(revoked: Bool) async {
        await liveActivity.endAll()
        bubbleTask?.cancel()
        undoTask?.cancel()
        pendingUndoUnitID = nil
        OverviewCache.clear()
        WidgetCenter.shared.reloadTimelines(ofKind: "TaneCareHomeWidget")
        notifications.clear()
        outlookByUnit = [:]
        risesByUnit = [:]
        healthByUnit = [:]
        availableProfiles = []
        recoveryCodeStatus = nil
        selectedTab = .today
        noticeMessage = revoked ? nil : "Anda sudah keluar dari iPhone ini. Tane sedang tidak tersambung, jadi akun di tempat lain akan keluar sendiri nanti."
        errorMessage = nil
        loginPlaySet = nil
        pendingJournal.removeAll()
        pendingCreation.removeAll()
        profile = nil
        snapshot = DashboardSnapshot()
        histories = [:]
        for job in detailLoads.values { job.cancel() }
        detailLoads.removeAll()
        detailLoadedAt.removeAll()
        journalNext.removeAll()
        pagingJournal.removeAll()
        journalByUnit = [:]
        avatarData = nil
        accountSecurity = nil
        totpEnrollment = nil
        generatedRecoveryCodes = nil
        ownedUnitsWorkspace = nil
        activeTransferOffer = nil
        activeTransferProductID = nil
        transferReauthProductID = nil
        activationChallenge = nil
        rewardWorkspace = nil
        chainProofs = []
        cachedAt = nil
        selectedUnitID = nil
        deepLinkPotID = nil
        nagiBubble = nil
        route = .welcome
    }

    internal func applyAccountState(_ state: AccountState, triggerCurtain: Bool) async {
        switch state {
        case .signedOut:
            await clearOwnerState(revoked: true)
        case .needsTOTP(let factorID):
            await liveActivity.endAll()
            route = .mfa(factorID: factorID)
        case .signedIn:
            if let backend {
                profile = await backend.currentProfile()
                if let deletion = try? await backend.myAccountDeletion() {
                    await liveActivity.endAll()
                    route = .deletionPending(deletion)
                    return
                }
                if let ownerKey = profile?.userID.uuidString,
                   let cached = OverviewCache.load(for: ownerKey) {
                    snapshot = cached.toSnapshot()
                    cachedAt = cached.savedAt
                }
            }
            if profile?.isNew == true && triggerCurtain {
                route = .intro
            } else {
                if triggerCurtain {
                    loginPlaySet = MascotPlayRotation.shared.next()
                }
                route = .main
            }
            await refreshDashboard()
            if let backend {
                avatarData = try? await backend.myAvatar()
            }
        }
    }

    public func finishIntroduction() {
        loginPlaySet = MascotPlayRotation.shared.next()
        route = .main
    }

    // MARK: - Data Loading

    private var lastReturnRefresh = Date()
    /// Web, Android and this iPhone share one account: re-read the server when Tane returns, at most every 30 s.
    public func refreshOnReturn() async {
        guard !isDemo, !busy, profile != nil, Date().timeIntervalSince(lastReturnRefresh) >= 30 else { return }
        lastReturnRefresh = Date()
        await refreshDashboard()
    }

    public func refreshDashboard() async {
        if isDemo {
            OverviewCache.saveWidgetSummary(islandSummary)
            WidgetCenter.shared.reloadTimelines(ofKind: "TaneCareHomeWidget")
            await syncLiveActivityIfNeeded()
            return
        }
        guard let backend, let owner = profile?.userID else { return }
        busy = true
        defer { busy = false }
        do {
            let fresh = try await backend.loadDashboardSnapshot()
            guard profile?.userID == owner, !isDemo else { return }
            snapshot = fresh
            cachedAt = nil
            if !fresh.units.contains(where: { $0.id == selectedUnitID }) {
                selectedUnitID = fresh.units.first?.id
            }
            errorMessage = nil
            if let ownerKey = profile?.userID.uuidString {
                OverviewCache.save(CachedOverviewRecord(accountKey: ownerKey, snapshot: fresh))
            }
            OverviewCache.saveWidgetSummary(islandSummary)
            WidgetCenter.shared.reloadTimelines(ofKind: "TaneCareHomeWidget")
            await syncLiveActivityIfNeeded()
            await notifications.evaluateAndNotify(snapshot: fresh)
        } catch let err as TaneError {
            guard owner == profile?.userID else { return }
            if err == .sessionExpired || err == .signInRequired || err == .rejected(code: "unauthorized") {
                await signOut()
            }
            errorMessage = err.userMessage
        } catch {
            guard owner == profile?.userID else { return }
            if cachedAt == nil, let ownerKey = profile?.userID.uuidString, let cached = OverviewCache.load(for: ownerKey) {
                snapshot = cached.toSnapshot()
                cachedAt = cached.savedAt
            }
            errorMessage = "Gagal memuat data kebun."
        }
    }

    public func loadUnitDetails(unitID: String, force: Bool = false) async {
        guard !Task.isCancelled, !isDemo, let backend, let owner = profile?.userID else { return }
        if let pending = detailLoads[unitID] { await pending.value; return }
        if !force, let loaded = detailLoadedAt[unitID], Date().timeIntervalSince(loaded) < 60 { return }
        // Share the request between Detail and Aktivitas, without changing the selected pot.
        let job = Task { await self.fetchDetails(backend, unitID: unitID, owner: owner) }
        detailLoads[unitID] = job
        await job.value
        if !job.isCancelled { detailLoads[unitID] = nil }
    }

    func loadOlderJournal(_ unitID: String) async {
        guard let backend, let owner = profile?.userID, let cursor = journalNext[unitID],
              pagingJournal.insert(unitID).inserted else { return }
        defer { pagingJournal.remove(unitID) }
        do {
            let page = try await backend.carePage(unitID: unitID, before: cursor)
            guard profile?.userID == owner, journalNext[unitID] == cursor else { return }
            let known = Set((journalByUnit[unitID] ?? []).map(\.id))
            journalByUnit[unitID, default: []].append(contentsOf: page.entries.filter { !known.contains($0.id) })
            journalNext[unitID] = page.next
        } catch {
            if profile?.userID == owner { errorMessage = "Catatan lama belum termuat. Coba lagi." }
        }
    }

    private func fetchDetails(_ backend: TaneBackend, unitID: String, owner: UUID) async {
        do {
            let history = try await backend.unitMeasurements(unitID: unitID)
            guard profile?.userID == owner, !Task.isCancelled else { return }
            histories[unitID] = history
            let initialIDs = Set((journalByUnit[unitID] ?? []).map(\.id))
            let page = try await backend.carePage(unitID: unitID)
            guard profile?.userID == owner, !Task.isCancelled else { return }
            // A write can finish after the server captured this page. Keep it exactly once.
            let received = Set(page.entries.map(\.id))
            let added = (journalByUnit[unitID] ?? []).filter { !initialIDs.contains($0.id) && !received.contains($0.id) }
            journalByUnit[unitID] = (added + page.entries).sorted { $0.observedAt > $1.observedAt }
            journalNext[unitID] = page.next
            let outlook = try await backend.wateringOutlook(unitID: unitID)
            let rises = try await backend.unloggedRises(unitID: unitID)
            let health = try await backend.unitHealth(unitID: unitID)
            guard profile?.userID == owner, !Task.isCancelled else { return }
            outlookByUnit[unitID] = outlook
            risesByUnit[unitID] = rises
            healthByUnit[unitID] = health
            detailLoadedAt[unitID] = Date()
        } catch {
            guard profile?.userID == owner, !Task.isCancelled else { return }
            errorMessage = (error as? TaneError)?.userMessage ?? "Sebagian data pot gagal dimuat."
        }
    }

    // MARK: - Care Actions

    public func recordWateringWithUndo(unitID: String, amountML: Double) {
        guard pendingUndoUnitID == nil else { errorMessage = "Selesaikan atau urungkan catatan siram sebelumnya."; return }
        let observed = Date()
        pendingUndoUnitID = unitID
        TaneHaptics.success()

        undoTask = Task {
            try? await Task.sleep(for: .seconds(5))
            guard !Task.isCancelled else { return }
            pendingUndoUnitID = nil
            guard await appendCareNote(unitID: unitID, kind: "watering", note: "", amountML: amountML, observedAt: observed) else { return }
            if isDemo {
                // Bump demo moisture slightly for immediate fluid feedback.
                var updatedOverviews = snapshot.overviews
                if let idx = updatedOverviews.firstIndex(where: { $0.id == unitID }) {
                    let current = updatedOverviews[idx]
                    let newReadings = current.readings.map { r -> SensorReading in
                        guard r.sensor == .moisture, let v = r.value else { return r }
                        return SensorReading(id: r.id, sensor: .moisture, quality: "ok", value: min(72, v + 22), at: Date())
                    }
                    updatedOverviews[idx] = UnitOverview(id: current.id, at: Date(), alerts: current.alerts, readings: newReadings, assessmentState: "tenang_senang", battery: current.battery)
                    snapshot = DashboardSnapshot(
                        garden: snapshot.garden, products: snapshot.products, units: snapshot.units,
                        overviews: updatedOverviews, carePlants: snapshot.carePlants, deviceIssues: snapshot.deviceIssues,
                        rewardBalance: snapshot.rewardBalance, energySummary: snapshot.energySummary,
                        alertPreferences: snapshot.alertPreferences, demo: true,
                        demoAdvice: snapshot.demoAdvice.filter { $0.key != unitID },
                        demoDecisions: snapshot.demoDecisions, demoScenarios: snapshot.demoScenarios, fetchedAt: Date()
                    )
                }
                await syncLiveActivityIfNeeded()
            } else {
                await refreshDashboard()
            }
        }
    }

    public func undoPendingWatering() {
        undoTask?.cancel()
        undoTask = nil
        pendingUndoUnitID = nil
        TaneHaptics.tick()
    }

    @discardableResult
    public func appendCareNote(unitID: String, kind: String, note: String, amountML: Double? = nil, observedAt: Date? = nil) async -> Bool {
        guard journalSaving.insert(unitID).inserted else { return false }
        defer { journalSaving.remove(unitID) }
        let clean = note.trimmingCharacters(in: .whitespacesAndNewlines)
        let wireKind = kind == "pruning" ? "note" : (kind == "observation" ? "inspection" : kind)
        let notes = kind == "pruning" ? (clean.isEmpty ? "Pangkas" : "Pangkas: " + clean) : clean
        guard kind != "watering" || (amountML.map { $0 > 0 && $0 <= 100000 } == true) else {
            errorMessage = "Masukkan jumlah air dalam mL (maksimal 100.000)."
            return false
        }
        if isDemo {
            journalByUnit[unitID, default: []].insert(CareJournalEntry(id: UUID().uuidString, kind: kind,
                note: clean.isEmpty ? nil : clean, observedAt: observedAt ?? Date(), amountML: amountML), at: 0)
            TaneHaptics.success()
            return true
        }
        guard let backend, let owner = profile?.userID else { return false }
        let previous = pendingJournal[unitID]
        if previous?.kind != wireKind || previous?.note != notes || previous?.amount != amountML || previous?.observed != observedAt {
            pendingJournal[unitID] = (wireKind, notes, amountML, observedAt, UUID(), observedAt ?? Date())
        }
        guard let request = pendingJournal[unitID] else { return false }
        do {
            let entry = try await backend.appendCareJournal(unitID: unitID, kind: wireKind, note: notes,
                amountML: amountML, requestID: request.id, observedAt: request.at)
            guard profile?.userID == owner else { return false }
            pendingJournal[unitID] = nil
            journalByUnit[unitID]?.removeAll { $0.id == entry.id }
            journalByUnit[unitID, default: []].insert(entry, at: 0)
            errorMessage = nil
            TaneHaptics.success()
            return true
        } catch {
            guard profile?.userID == owner else { return false }
            errorMessage = (error as? TaneError)?.userMessage ?? "Catatan gagal disimpan."
            return false
        }
    }

    public func dismissRise(unitID: String, rise: WateringRise) async {
        if !isDemo, let backend {
            do { try await backend.dismissRise(unitID: unitID, from: rise.from, to: rise.to) }
            catch { errorMessage = "Gagal mengabaikan kenaikan kelembapan."; return }
        }
        risesByUnit[unitID]?.removeAll { $0.id == rise.id }
        TaneHaptics.tick()
    }

    public func askMascot(unitID: String, question: String) async -> MascotReply {
        let unit = snapshot.units.first { $0.id == unitID }
        let overview = snapshot.overviews.first { $0.id == unitID }
        let care = snapshot.carePlants.first { $0.unitID == unitID }
        let species = unit.map { SpeciesCatalog.ofCrop($0.crop) }
        let ref = CareRules.liveReference(species: species, plant: care, demo: isDemo)

        func local(_ text: String) -> MascotReply {
            MascotReply(unitID: unitID, text: text, source: "local")
        }
        guard let topic = MascotTopic.question(question) else {
            return local("Aku hanya membahas sensor, cuaca dan perawatan pot ini.")
        }
        if topic == "Cuaca?" {
            if isDemo { return local("Cuaca latihan mengikuti contoh di tampilan pot.") }
            guard let garden = snapshot.garden,
                  let slot = garden.slots.first(where: { $0.unitID?.uuidString.lowercased() == unitID.lowercased() }),
                  let location = garden.sites.first(where: { $0.id == slot.siteID })?.weatherLocation,
                  let weather = await loadWeather(latitude: location.latitude, longitude: location.longitude)
            else { return local("Cuaca luar belum tersedia untuk pot ini.") }
            return MascotReply(unitID: unitID, text: "\(weather.condition.capitalized), suhu udara \(weather.temperatureC) °C.", source: "weather")
        }
        if !isDemo {
            guard let backend, unit != nil else { return local("Pilih satu pot aktif dulu.") }
            do {
                return try await backend.askMascot(unitID: unitID, question: topic)
            } catch {
                return local("Penjelasan belum tersedia. Periksa sensor dan sambungan pot ini.")
            }
        }
        return CareRules.localMascotAnswer(
            question: question,
            unitName: unit?.name ?? "Pot ini",
            overview: overview,
            reference: ref,
            demoAdvice: snapshot.demoAdvice[unitID]
        )
    }

    public func loadPublishedProfiles() async {
        if isDemo {
            availableProfiles = [
                PublishedUnitProfile(id: "demo-cabai", species: "Cabai (Capsicum annuum)", version: 2, evidence: "kurasi"),
                PublishedUnitProfile(id: "demo-bawang", species: "Bawang merah", version: 1, evidence: "kurasi"),
            ]
            return
        }
        guard let backend else { return }
        if let list = try? await backend.publishedUnitProfiles() {
            availableProfiles = list
        }
    }

    public func createSensorUnit(productID: String, profileID: String, label: String) async -> Bool {
        if isDemo {
            let newID = "case-\(snapshot.units.count)"
            let species = availableProfiles.first { $0.id == profileID }?.species ?? "Cabai"
            let newUnit = PlantUnit(id: newID, productID: productID, name: label, crop: species)
            snapshot = DashboardSnapshot(
                garden: snapshot.garden, products: snapshot.products, units: snapshot.units + [newUnit],
                overviews: snapshot.overviews, carePlants: snapshot.carePlants, deviceIssues: snapshot.deviceIssues,
                rewardBalance: snapshot.rewardBalance, energySummary: snapshot.energySummary,
                alertPreferences: snapshot.alertPreferences, demo: true, demoAdvice: snapshot.demoAdvice,
                demoDecisions: snapshot.demoDecisions, demoScenarios: snapshot.demoScenarios, fetchedAt: Date()
            )
            TaneHaptics.success()
            return true
        }
        guard let backend else { return false }
        busy = true
        defer { busy = false }
        do {
            let prior = pendingCreation[productID]
            let id = prior?.label == label && prior?.profile == profileID ? (prior?.id ?? UUID()) : UUID()
            pendingCreation[productID] = (profileID, label, id)
            _ = try await backend.createSensorUnit(productID: productID, profileVersionID: profileID, label: label, requestID: id)
            pendingCreation[productID] = nil
            await refreshDashboard()
            TaneHaptics.success()
            return true
        } catch let err as TaneError {
            errorMessage = err.userMessage
            TaneHaptics.error()
            return false
        } catch {
            errorMessage = "Gagal membuat unit sensor."
            return false
        }
    }

    public func updateDisplayName(_ name: String) async {
        guard !isDemo, let backend else { return }
        do {
            let clean = try await backend.updateDisplayName(name)
            if let p = profile {
                profile = AccountProfile(userID: p.userID, email: p.email, displayName: clean, isNew: p.isNew)
            }
            noticeMessage = "Nama tampilan diperbarui."
            TaneHaptics.success()
        } catch let err as TaneError {
            errorMessage = err.userMessage
        } catch {
            errorMessage = "Gagal mengubah nama."
        }
    }

    public func updateAlertPreferences(emailEnabled: Bool, kinds: Set<String>) async {
        var next = AlertPreferences(emailEnabled: emailEnabled, kinds: kinds)
        if !isDemo, let backend {
            do { next = try await backend.setAlertPreferences(emailEnabled: emailEnabled, kinds: kinds) }
            catch { errorMessage = "Preferensi peringatan gagal disimpan."; return }
        }
        snapshot = DashboardSnapshot(
            garden: snapshot.garden, products: snapshot.products, units: snapshot.units,
            overviews: snapshot.overviews, carePlants: snapshot.carePlants, deviceIssues: snapshot.deviceIssues,
            rewardBalance: snapshot.rewardBalance, energySummary: snapshot.energySummary,
            alertPreferences: next, demo: snapshot.demo, demoAdvice: snapshot.demoAdvice,
            demoDecisions: snapshot.demoDecisions, demoScenarios: snapshot.demoScenarios, fetchedAt: snapshot.fetchedAt
        )
        TaneHaptics.tick()
    }

    // MARK: - Dynamic Island Live Activity & Deep Link

    public func syncLiveActivityIfNeeded() async {
        guard let id = liveActivity.activePotID else { return }
        guard let summary = DynamicIslandSummary.pinned(id, in: snapshot) else {
            await liveActivity.endAll()
            return
        }
        await liveActivity.show(summary, manual: false)
    }

    public func handleDeepLink(_ url: URL) {
        guard url.scheme == "tane", url.host == "pot" else { return }
        let potID = url.path.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        guard !potID.isEmpty, potID.count <= 64, !potID.contains("/"),
              url.query == nil, url.fragment == nil,
              snapshot.units.isEmpty || snapshot.units.contains(where: { $0.id == potID }) else { return }
        TaneMotion.instant {
            selectedTab = .today
            selectedUnitID = potID
            deepLinkPotID = potID
        }
    }

    var mascotUnitID: String? {
        selectedTab == .activity ? (selectedUnitID ?? snapshot.units.first?.id) : islandSummary?.unitID
    }

    public func nagiSayQuickStatus() {
        bubbleTask?.cancel()
        guard let id = mascotUnitID, let summary = DynamicIslandSummary.pinned(id, in: snapshot) else {
            nagiBubble = "Halo! Tambahkan pot pertamamu agar Nagi bisa membantu memantau."
            return
        }
        nagiBubble = "\(summary.potName): \(summary.statusSentence)"
        bubbleTask = Task {
            try? await Task.sleep(for: .seconds(5))
            if !Task.isCancelled { nagiBubble = nil }
        }
    }
}
