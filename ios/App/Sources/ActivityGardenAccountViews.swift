import SwiftUI
import TaneCore
import UIKit

/// "Aktivitas" tab with Ritsu summary card, multi-pot scrubbable charts, unlogged watering rises, and care journal.
public struct ActivityView: View {
    @Environment(\.tanePalette) private var palette
    @ObservedObject var model: TaneAppModel

    @State private var showNoteSheet = false
    @State private var showAllSensors = true
    @State private var rangeLoading = false
    @State private var rangeError: String?
    @State private var rangeRequest = UUID()
    @State private var selectedSensor: SensorKind = .moisture
    @State private var rangeDays: Int = 7
    @State private var rangeReadings: [SensorReading] = []
    @State private var loadedRange: String?
    @State private var rangeLoadedAt: Date?
    @State private var rangeSnapshot: Date?
    private var rangeKey: String { "\(currentUnit?.id ?? "")-\(rangeDays)" }
    private var rangeTaskID: String? {
        guard model.selectedTab == .activity, !model.isDemo else { return nil }
        return "\(rangeKey)-\(model.snapshot.fetchedAt.timeIntervalSinceReferenceDate)"
    }
    @State private var showAskRitsu = false

    public init(model: TaneAppModel) {
        self.model = model
    }

    private var currentUnit: PlantUnit? {
        if let sel = model.selectedUnitID, let found = model.snapshot.units.first(where: { $0.id == sel }) {
            return found
        }
        return model.snapshot.units.first
    }

    public var body: some View {
        IslandAwareScrollScaffold(
            title: "Aktivitas",
            subtitle: currentUnit == nil ? "Ringkasan & tren kebun" : nil,
            onRefresh: {
                // A successful refresh changes rangeTaskID; that single task reloads the chart.
                let previous = model.snapshot.fetchedAt
                await model.refreshDashboard()
                if let id = currentUnit?.id { await model.loadUnitDetails(unitID: id, force: true) }
                if previous == model.snapshot.fetchedAt && model.selectedTab == .activity { await loadRange() }
            },
            accessory: {
                if currentUnit != nil {
                    Button { showNoteSheet = true } label: {
                        Image(systemName: "plus").frame(width: 44, height: 44)
                            .background(palette.soft, in: Circle())
                    }
                    .buttonStyle(FluidPressButtonStyle()).accessibilityLabel("Catat perawatan")
                }
            }
        ) {
            if let error = model.errorMessage { Text(error).font(TaneType.footnote).foregroundStyle(palette.warn) }
            if let unit = currentUnit {
                HStack(spacing: 10) {
                    if model.snapshot.units.count > 1 {
                        TaneSurfaceButton(trailing: false, height: min(366, 20 + CGFloat(model.snapshot.units.count) * 56), selected: unit.id) {
                            HStack(spacing: 6) {
                                Text(unit.name).font(TaneType.headline)
                                Image(systemName: "chevron.down").font(.caption)
                            }
                            .foregroundStyle(palette.tint).padding(.horizontal, 12).frame(minHeight: 48)
                            .background(palette.soft, in: Capsule())
                        } content: { dismiss in
                            let pots = model.snapshot.units
                            let start = max(0, (pots.firstIndex { $0.id == unit.id } ?? 0) - 1)
                            VStack(spacing: 0) {
                                ForEach(Array(pots.enumerated()), id: \.element.id) { index, pot in
                                    TaneChoice(title: pot.name,
                                               detail: pot.name.lowercased().hasPrefix(pot.crop.lowercased()) ? nil : pot.crop,
                                               selected: pot.id == unit.id, order: index - start) {
                                        dismiss()
                                        if pot.id != unit.id { model.selectedUnitID = pot.id }
                                    }
                                    .id(pot.id)
                                }
                            }
                        }
                        .accessibilityLabel("Pilih tanaman, \(unit.name)")
                    } else {
                        Text(unit.name).font(TaneType.headline)
                    }
                    Spacer(minLength: 0)
                    TaneSurfaceButton(trailing: true, height: 220) {
                        Image(systemName: "slider.horizontal.3")
                            .foregroundStyle(palette.tint).frame(width: 48, height: 48)
                            .background(palette.fill, in: Circle())
                            .overlay(alignment: .topTrailing) {
                                if !showAllSensors { Circle().fill(palette.tint).frame(width: 8, height: 8) }
                            }
                    } content: { dismiss in
                        VStack(spacing: 0) {
                            TaneChoice(title: "Semua sensor", selected: showAllSensors) {
                                dismiss()
                                showAllSensors = true
                            }
                            ForEach(Array(SensorKind.allCases.enumerated()), id: \.element) { index, kind in
                                TaneChoice(title: kind.label, selected: !showAllSensors && kind == selectedSensor, order: index + 1) {
                                    dismiss()
                                    selectedSensor = kind
                                    showAllSensors = false
                                }
                            }
                        }
                    }
                    .accessibilityLabel("Filter sensor")
                    .accessibilityValue(showAllSensors ? "Semua sensor" : selectedSensor.label)
                }
                let care = model.snapshot.carePlants.first { $0.unitID == unit.id }
                let slot = model.snapshot.garden?.slots.first { $0.unitID?.uuidString.lowercased() == unit.id.lowercased() }
                let cycle = slot.flatMap { slot in model.snapshot.garden?.activeCycles.first { $0.slotID == slot.id } }
                let species = cycle.flatMap { SpeciesCatalog.byCode($0.speciesID) } ?? SpeciesCatalog.ofCrop(unit.crop)
                let ref = CareRules.liveReference(species: species, plant: care, demo: model.isDemo)
                let rangeEnd = !model.isDemo && loadedRange == rangeKey ? (rangeLoadedAt ?? Date()) : Date()
                let cutoff = rangeEnd.addingTimeInterval(-Double(rangeDays) * 86400)
                let allReadings = !model.isDemo && loadedRange == rangeKey ? rangeReadings : model.histories[unit.id] ?? []
                let readings = allReadings.filter { $0.at >= cutoff }
                let rises = model.risesByUnit[unit.id] ?? []
                let entries = (model.journalByUnit[unit.id] ?? []).sorted { $0.observedAt > $1.observedAt }
                let notes = HighlightsEngine.highlights(readings: readings, journal: entries.filter { $0.observedAt >= cutoff }, reference: ref)

                if let recap = JournalRecap(model.summaryJournal, now: Date()) {
                    TaneCard {
                        VStack(alignment: .leading, spacing: 8) {
                            Text("Rekap " + recap.month.formatted(.dateTime.month(.wide).year().locale(Locale(identifier: "id_ID"))))
                                .font(.headline)
                            LabeledContent("Hari merawat", value: String(recap.days))
                            LabeledContent("Penyiraman", value: String(recap.watering))
                            LabeledContent("Rentetan terpanjang", value: "\(recap.record) hari")
                            LabeledContent("Paling sering dirawat", value: model.snapshot.units.first { $0.id == recap.top }?.name ?? "Pot dari jurnal")
                        }
                    }
                }
                TaneCard {
                    Picker("Rentang", selection: $rangeDays) {
                        Text("24 jam").tag(1)
                        Text("7 hari").tag(7)
                        if !model.isDemo { Text("30 hari").tag(30) }
                    }
                    .pickerStyle(.segmented)
                    .onChange(of: rangeDays) { _ in TaneHaptics.tick() }
                    if let rangeError {
                        Text(rangeError).font(TaneType.footnote).foregroundStyle(palette.warn)
                        Button("Coba lagi") { Task { await loadRange() } }.disabled(rangeLoading)
                    } else if rangeLoading {
                        Text("Memperbarui riwayat…").font(TaneType.footnote).foregroundStyle(palette.secondary)
                    }
                }
                SensorSummary(readings: readings, reference: ref,
                              overview: model.snapshot.overviews.first { $0.id == unit.id },
                              demo: model.isDemo, days: rangeDays, selection: $selectedSensor) {
                    showAskRitsu = true
                }
                if rangeDays == 7 {
                    WeeklyRhythm(readings: readings, sensor: selectedSensor, reference: ref, end: rangeEnd)
                        .id(unit.id + selectedSensor.rawValue)
                }
                ForEach(showAllSensors ? SensorKind.allCases : [selectedSensor], id: \.self) { kind in
                    SensorHistoryCard(readings: readings, sensor: kind, reference: ref, days: rangeDays, end: rangeEnd)
                        .id(rangeKey + kind.rawValue)
                }

                if !notes.isEmpty {
                    TaneSectionTitle("Sorotan")
                    TaneCard {
                        ForEach(notes, id: \.self) { line in
                            HStack(alignment: .top, spacing: 8) {
                                Circle().fill(palette.tint).frame(width: 6, height: 6).padding(.top, 7)
                                Text(line).font(TaneType.subhead).foregroundStyle(palette.ink)
                            }
                        }
                    }
                }

                // Unlogged moisture rises detected by telemetry.
                if !rises.isEmpty {
                    TaneSectionTitle("Kenaikan lembap belum dicatat")
                    ForEach(rises) { rise in
                        TaneCard(padding: 14) {
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(String(format: "+%.0f%% kelembapan", rise.delta))
                                        .font(TaneType.headline)
                                        .foregroundStyle(palette.water)
                                    Text(rise.to.formatted(date: .abbreviated, time: .shortened))
                                        .font(TaneType.caption)
                                        .foregroundStyle(palette.secondary)
                                }
                                Spacer()
                                WateringButton(model: model, unitID: unit.id, rise: rise)
                                .font(TaneType.caption.weight(.semibold))
                                .foregroundStyle(palette.onTint)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 7)
                                .background(palette.tint, in: Capsule())

                                Button("Abaikan") {
                                    Task { await model.dismissRise(unitID: unit.id, rise: rise) }
                                }
                                .font(TaneType.caption)
                                .foregroundStyle(palette.secondary)
                            }
                        }
                    }
                }

                if !model.isDemo {
                    WeekReportView(model: model, unitID: unit.id).id(unit.id)
                }
                // Care journal timeline.
                TaneSectionTitle("Jurnal perawatan")
                if !model.isDemo && model.journalByUnit[unit.id] == nil {
                    Button("Muat catatan perawatan") { Task { await model.loadUnitDetails(unitID: unit.id) } }
                } else if entries.isEmpty {
                    TaneCard(padding: 15) {
                        Text("Belum ada catatan perawatan untuk \(unit.name).")
                            .font(TaneType.subhead)
                            .foregroundStyle(palette.secondary)
                    }
                } else {
                    TaneCard(padding: 14) {
                        ForEach(entries) { entry in
                            HStack(alignment: .top, spacing: 10) {
                                Circle().fill(palette.tint).frame(width: 8, height: 8).padding(.top, 6)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(entry.kindLabel)
                                        .font(TaneType.subhead.weight(.semibold))
                                        .foregroundStyle(palette.ink)
                                    if let amount = entry.amountML {
                                        Text("\(amount.formatted()) mL").font(TaneType.footnote)
                                    }
                                    if let note = entry.note {
                                        Text(note).font(TaneType.footnote).foregroundStyle(palette.secondary)
                                    }
                                }
                                Spacer()
                                Text(entry.observedAt.formatted(date: .abbreviated, time: .shortened))
                                    .font(TaneType.caption)
                                    .foregroundStyle(palette.tertiary)
                            }
                        }
                    }
                }
                OlderJournalButton(model: model, unitID: unit.id)
            } else {
                TaneCard {
                    Text("Belum ada pot untuk dianalisis.")
                        .font(TaneType.subhead)
                        .foregroundStyle(palette.secondary)
                }
            }
        }
        .sheet(isPresented: $showNoteSheet) {
            if let id = currentUnit?.id { CareEntrySheet(model: model, unitID: id) }
        }
        .onChange(of: rangeKey) { _ in
            rangeError = nil
            rangeLoading = false
            rangeRequest = UUID()
        }
        .task(id: rangeTaskID) {
            guard model.selectedTab == .activity, let id = currentUnit?.id, !model.isDemo else { return }
            // Do not queue backend work for a tab the user is only passing through.
            do { try await Task.sleep(for: .milliseconds(160)) } catch { return }
            await model.loadUnitDetails(unitID: id)
            guard !Task.isCancelled, currentUnit?.id == id else { return }
            if loadedRange == rangeKey, rangeSnapshot == model.snapshot.fetchedAt,
               let rangeLoadedAt, Date().timeIntervalSince(rangeLoadedAt) < 60 { return }
            await loadRange()
        }
        .sheet(isPresented: $showAskRitsu) {
            if let uid = currentUnit?.id {
                AskMascotSheet(model: model, unitID: uid, mascotName: "Ritsu")
                    .presentationDetents([.medium, .large])
                    .presentationDragIndicator(.visible)
            }
        }
    }
    private func loadRange() async {
        guard !model.isDemo, let backend = model.backend, let id = currentUnit?.id else { return }
        let request = UUID()
        let key = rangeKey
        let snapshot = model.snapshot.fetchedAt
        let owner = model.profile?.userID
        rangeRequest = request
        rangeLoading = true
        rangeError = nil
        defer { if request == rangeRequest { rangeLoading = false } }
        do {
            let readings = try await backend.measurementHistory(unitID: id, days: rangeDays)
            guard !Task.isCancelled, key == rangeKey, request == rangeRequest, owner == model.profile?.userID else { return }
            rangeReadings = readings
            loadedRange = key
            rangeSnapshot = snapshot
            rangeLoadedAt = Date()
        } catch {
            if !Task.isCancelled, key == rangeKey, owner == model.profile?.userID, request == rangeRequest { rangeError = "Riwayat lengkap belum termuat. Hanya bacaan yang tersedia yang ditampilkan." }
        }
    }

}

/// "Akun" screen styled after iOS Settings: Appearance, Dynamic Island Live Activity, Care Alerts,
/// Dompet Sinar energy summary, Products/Units, and Sign Out.
public struct AccountView: View {
    @Environment(\.tanePalette) private var palette
    @ObservedObject var model: TaneAppModel
    @AppStorage("tane.appearance") private var appearanceRaw: String = TaneAppearance.auto.rawValue

    @AppStorage("tane.still") private var preferStill = false
    @AppStorage("tane.island") private var islandOn = true
    @Environment(\.accessibilityReduceMotion) private var systemStill
    @State private var showDeviceSetup = false

    public init(model: TaneAppModel) {
        self.model = model
    }

    private var appearanceBinding: Binding<TaneAppearance> {
        Binding(
            get: { TaneAppearance(rawValue: appearanceRaw) ?? .auto },
            set: {
                TaneHaptics.tick()
                appearanceRaw = $0.rawValue
            }
        )
    }

    public var body: some View {
        NavigationStack {
            IslandAwareScrollScaffold(
                title: "Akun",
                subtitle: model.emailLabel,
                onRefresh: { await model.refreshDashboard() }
            ) {
                if model.isDemo {
                    TaneCard {
                        Label("Mode latihan", systemImage: "leaf").font(TaneType.title3)
                        Text("Anda memakai data latihan. Keluar dari latihan untuk masuk dan menghubungkan pot sendiri.")
                            .font(TaneType.subhead).foregroundStyle(palette.secondary)
                    }
                } else {
                    // Profile card -> opens full ProfileView (avatar upload, name, account deletion).
                    NavigationLink {
                        ProfileView(model: model)
                    } label: {
                        TaneCard {
                            HStack(spacing: 14) {
                                if let data = model.avatarData, let uiImage = UIImage(data: data) {
                                    Image(uiImage: uiImage)
                                        .resizable()
                                        .scaledToFill()
                                        .frame(width: 56, height: 56)
                                        .clipShape(Circle())
                                } else {
                                    BrandMarkView()
                                        .frame(width: 48, height: 44)
                                        .padding(6)
                                        .background(palette.soft, in: Circle())
                                }
                                VStack(alignment: .leading, spacing: 3) {
                                    Text(model.displayName.isEmpty ? (model.isDemo ? "Pengguna Latihan" : "Pemilik Tane") : model.displayName)
                                        .font(TaneType.headline)
                                        .foregroundStyle(palette.ink)
                                    Text(model.emailLabel)
                                        .font(TaneType.footnote)
                                        .foregroundStyle(palette.secondary)
                                }
                                Spacer()
                                Image(systemName: "chevron.right").foregroundStyle(palette.tertiary)
                            }
                        }
                    }
                    .buttonStyle(.plain)

                    // Workspace hubs: Produk & Unit, Dompet Sinar, Keamanan, Setup Alat ESP32.
                    TaneSectionTitle("Produk & hadiah")
                    TaneCard(padding: 14) {
                        NavigationLink {
                            ProductsManageView(model: model)
                        } label: {
                            accountNavRow(title: "Produk & perangkat", subtitle: "Klaim kode QR, kelola pot, atau pindahkan kepemilikan", icon: "qrcode")
                        }
                        .buttonStyle(.plain)

                        Divider().overlay(palette.separator)

                        NavigationLink {
                            RewardsWalletView(model: model)
                        } label: {
                            let avail = model.snapshot.rewardBalance?.available ?? 0
                            accountNavRow(title: "Dompet Sinar & bukti", subtitle: "\(avail) Sinar · Hadiah dan bukti kepemilikan", icon: "sun.max.fill")
                        }
                        .buttonStyle(.plain)

                        Divider().overlay(palette.separator)

                        NavigationLink {
                            SecurityView(model: model)
                        } label: {
                            accountNavRow(title: "Keamanan", subtitle: "Verifikasi dua langkah dan riwayat masuk", icon: "lock.shield.fill")
                        }
                        .buttonStyle(.plain)

                        Divider().overlay(palette.separator)

                        Button {
                            TaneHaptics.press()
                            showDeviceSetup = true
                        } label: {
                            accountNavRow(title: "Siapkan alat", subtitle: "Sambungkan Wi-Fi dan kalibrasi sensor", icon: "sensor.tag.radiowaves.forward.fill")
                        }
                        .buttonStyle(.plain)
                    }
                }

                // Appearance selector (Otomatis / Terang / Gelap).
                if let error = model.errorMessage { Text(error).font(TaneType.footnote).foregroundStyle(palette.warn) }
                TaneSectionTitle("Tampilan & iPhone")
                TaneCard {
                    VStack(alignment: .leading, spacing: 10) {
                        Text("Tema aplikasi")
                            .font(TaneType.subhead.weight(.semibold))
                            .foregroundStyle(palette.ink)
                        Picker("Tema", selection: appearanceBinding) {
                            ForEach(TaneAppearance.allCases) { mode in
                                Label(mode.label, systemImage: mode == appearanceBinding.wrappedValue ? "checkmark.circle.fill" : "circle")
                                    .tag(mode)
                            }
                        }
                        .pickerStyle(.segmented)
                    }

                    Divider().overlay(palette.separator)

                    Toggle("Tanpa animasi", isOn: Binding(
                        get: { preferStill || systemStill },
                        set: { preferStill = $0 }
                    ))
                    .disabled(systemStill)
                        .font(TaneType.subhead.weight(.semibold))
                    Text(systemStill ? "Kurangi Gerakan aktif di iOS. Gerakan tetap dimatikan." : "Hentikan gerakan maskot, tanaman, dan indikator menu.")
                        .font(TaneType.footnote).foregroundStyle(palette.secondary)
                    Divider().overlay(palette.separator)
                    Toggle("Kabar di sekitar kamera", isOn: $islandOn)
                        .font(TaneType.subhead.weight(.semibold))
                    Text("Pot yang paling butuh perhatian tampil di sekitar kamera depan. Ketuk untuk melihat ringkasannya.")
                        .font(TaneType.footnote).foregroundStyle(palette.secondary)
                    Divider().overlay(palette.separator)
                    PlantMonitorControl(model: model, unitID: nil)

                    Divider().overlay(palette.separator)

                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Notifikasi perawatan iPhone")
                                .font(TaneType.subhead.weight(.semibold))
                                .foregroundStyle(palette.ink)
                            Text(model.notifications.authorized ? "Aktif untuk tanah kering, panas ≥ 35 °C, baterai & senyap." : "Izinkan notifikasi lokal saat pot butuh perhatian.")
                                .font(TaneType.caption)
                                .foregroundStyle(palette.secondary)
                        }
                        Spacer()
                        if !model.notifications.authorized {
                            Button("Izinkan") {
                                Task { _ = await model.notifications.requestPermission() }
                            }
                            .font(TaneType.caption.weight(.semibold))
                            .foregroundStyle(palette.tint)
                            .padding(.horizontal, 10).padding(.vertical, 6)
                            .background(palette.soft, in: Capsule())
                        } else {
                            Image(systemName: "checkmark.circle.fill").foregroundStyle(palette.tint)
                        }
                    }
                }

                // Care alert preferences.
                if !model.isDemo, let prefs = model.snapshot.alertPreferences {
                    TaneSectionTitle("Peringatan perawatan")
                    TaneCard {
                        Toggle("Kirim ringkasan lewat email", isOn: Binding(
                            get: { prefs.emailEnabled },
                            set: { val in Task { await model.updateAlertPreferences(emailEnabled: val, kinds: prefs.kinds) } }
                        ))
                        .font(TaneType.subhead)
                        .tint(palette.tint)

                        Divider().overlay(palette.separator)

                        ForEach(AlertPreferences.allKinds, id: \.id) { item in
                            Toggle(item.label, isOn: Binding(
                                get: { prefs.kinds.contains(item.id) },
                                set: { on in
                                    var next = prefs.kinds
                                    if on { next.insert(item.id) } else { next.remove(item.id) }
                                    Task { await model.updateAlertPreferences(emailEnabled: prefs.emailEnabled, kinds: next) }
                                }
                            ))
                            .font(TaneType.subhead)
                            .tint(palette.tint)
                        }
                    }
                }

                TaneSectionTitle("Tentang Tane")
                TaneCard {
                    LabeledContent("Versi aplikasi", value: Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "—")
                }
                // Sign out button.
                Button {
                    Task { await model.signOut() }
                } label: {
                    Text(model.isDemo ? "Keluar dari mode latihan" : "Keluar dari akun")
                        .font(TaneType.headline)
                        .foregroundStyle(palette.warn)
                        .frame(maxWidth: .infinity)
                        .frame(minHeight: 50)
                        .background(palette.cell, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).strokeBorder(palette.warn.opacity(0.35), lineWidth: 0.75))
                }
                .buttonStyle(FluidPressButtonStyle())
            }
            .task { await model.notifications.refreshAuthorizationStatus() }
            .sheet(isPresented: $showDeviceSetup) {
                DeviceSetupSheet()
                    .presentationDetents([.large])
                    .presentationDragIndicator(.visible)
            }
        }
    }

    private func accountNavRow(title: String, subtitle: String, icon: String) -> some View {
        HStack(spacing: 12) {
            Image(systemName: icon)
                .font(.system(size: 17))
                .foregroundStyle(palette.tint)
                .frame(width: 28)
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(TaneType.subhead.weight(.semibold)).foregroundStyle(palette.ink)
                Text(subtitle).font(TaneType.caption).foregroundStyle(palette.secondary)
            }
            Spacer()
            Image(systemName: "chevron.right").font(.system(size: 13, weight: .semibold)).foregroundStyle(palette.tertiary)
        }
        .padding(.vertical, 4)
    }
}

/// Interactive server-backed "Tanya Nagi / Ritsu" sheet with honest source labels & offline fallback.
public struct AskMascotSheet: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.dismiss) private var dismiss
    @ObservedObject var model: TaneAppModel
    let unitID: String
    let mascotName: String

    @State private var question = ""
    @State private var reply: MascotReply?
    @State private var loading = false

    private let quickQuestions = [
        "Perlu disiram sekarang?",
        "Bagaimana suhu tanahnya?",
        "Kapan terakhir dipupuk?",
        "Cuaca hari ini?",
    ]

    public init(model: TaneAppModel, unitID: String, mascotName: String) {
        self.model = model
        self.unitID = unitID
        self.mascotName = mascotName
    }

    public var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    HStack(spacing: 12) {
                        if mascotName == "Ritsu" {
                            RitsuView(face: loading ? .focus : .happy, interactive: false).frame(width: 56)
                        } else {
                            NagiView(face: loading ? .focus : .happy, interactive: false, draggable: false).frame(width: 62)
                        }
                        VStack(alignment: .leading, spacing: 3) {
                            Text("Tanya \(mascotName)")
                                .font(TaneType.title3)
                                .foregroundStyle(palette.ink)
                            Text("Jawaban membaca data pot & jurnal perawatan, bukan menggantikan pemeriksaan fisik.")
                                .font(TaneType.caption)
                                .foregroundStyle(palette.secondary)
                        }
                    }

                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(quickQuestions, id: \.self) { prompt in
                                Button(prompt) {
                                    question = prompt
                                    submit()
                                }
                                .font(TaneType.footnote)
                                .foregroundStyle(palette.onSoft)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 8)
                                .background(palette.soft, in: Capsule())
                            }
                        }
                    }

                    HStack(spacing: 8) {
                        TextField("Tulis pertanyaan tentang pot ini…", text: $question)
                            .padding(12)
                            .background(palette.raised, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                        Button {
                            submit()
                        } label: {
                            Image(systemName: "arrow.up.circle.fill")
                                .font(.system(size: 32))
                                .foregroundStyle(question.trimmingCharacters(in: .whitespaces).isEmpty || loading ? palette.tertiary : palette.tint)
                        }
                        .disabled(question.trimmingCharacters(in: .whitespaces).isEmpty || loading)
                    }

                    if loading {
                        HStack(spacing: 10) {
                            ProgressView()
                            Text("\(mascotName) sedang memeriksa bacaan pot…")
                                .font(TaneType.footnote)
                                .foregroundStyle(palette.secondary)
                        }
                        .padding(.top, 4)
                    } else if let reply {
                        TaneCard {
                            Text(reply.text)
                                .font(TaneType.body)
                                .foregroundStyle(palette.ink)
                            Text(reply.sourceLabel)
                                .font(TaneType.caption)
                                .foregroundStyle(palette.tint)
                        }
                    }
                }
                .padding(20)
            }
            .background(palette.canvas.ignoresSafeArea())
            .navigationTitle("Tanya \(mascotName)")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Tutup") { dismiss() } }
            }
        }
    }

    private func submit() {
        let q = question.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty, !loading else { return }
        let owner = model.profile?.userID
        TaneHaptics.press()
        loading = true
        reply = nil
        Task {
            defer { loading = false }
            let answer = await model.askMascot(unitID: unitID, question: q)
            guard !Task.isCancelled, model.profile?.userID == owner, model.isDemo || answer.unitID == unitID else { return }
            reply = answer
            TaneHaptics.tick()
        }
    }
}

/// Reusable sensor unit creation sheet (matches Android `CreateUnitSheet`).
public struct CreateUnitSheet: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.dismiss) private var dismiss
    @ObservedObject var model: TaneAppModel
    let product: Product

    @State private var label = ""
    @State private var selectedProfileID = ""

    public init(model: TaneAppModel, product: Product) {
        self.model = model
        self.product = product
    }

    public var body: some View {
        NavigationStack {
            Form {
                Section("Produk") {
                    LabeledContent("Nomor seri", value: product.serial)
                    LabeledContent("Varian", value: product.label)
                }
                Section("Nama & profil pot") {
                    TextField("Nama pot (mis. Cabai teras)", text: $label)
                    if model.availableProfiles.isEmpty {
                        ProgressView("Memuat profil agronomi…")
                    } else {
                        Picker("Profil tanaman", selection: $selectedProfileID) {
                            ForEach(model.availableProfiles) { profile in
                                Text("\(profile.species) · v\(profile.version)").tag(profile.id)
                            }
                        }
                    }
                }
            }
            .navigationTitle("Buat unit sensor")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Batal") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Simpan") {
                        Task {
                            let ok = await model.createSensorUnit(productID: product.id, profileID: selectedProfileID, label: label)
                            if ok { dismiss() }
                        }
                    }
                    .disabled(label.trimmingCharacters(in: .whitespaces).isEmpty || selectedProfileID.isEmpty || model.busy)
                }
            }
            .task {
                await model.loadPublishedProfiles()
                if selectedProfileID.isEmpty {
                    selectedProfileID = model.availableProfiles.first?.id ?? ""
                }
            }
        }
    }
}

/// Inspects a unit's agronomy profile and curated species phase schedule.
public struct ProfileInspectSheet: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.dismiss) private var dismiss
    @ObservedObject var model: TaneAppModel
    let unit: PlantUnit?

    public init(model: TaneAppModel, unit: PlantUnit?) {
        self.model = model
        self.unit = unit
    }

    public var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    if let unit {
                        let spec = SpeciesCatalog.ofCrop(unit.crop)
                        TaneCard {
                            Text(spec.name)
                                .font(TaneType.title2)
                                .foregroundStyle(palette.ink)
                            if !spec.latin.isEmpty {
                                Text(spec.latin)
                                    .font(TaneType.footnote.italic())
                                    .foregroundStyle(palette.secondary)
                            }
                            Text(spec.curated ? "Acuan dari Tane tersedia" : "Tane belajar dari riwayat pot Anda")
                                .font(TaneType.caption)
                                .foregroundStyle(palette.tint)
                        }

                        TaneSectionTitle("Tahapan tumbuh")
                        TaneCard {
                            ForEach(spec.phases, id: \.name) { phase in
                                HStack {
                                    Text(phase.name).font(TaneType.subhead.weight(.medium)).foregroundStyle(palette.ink)
                                    Spacer()
                                    Text("Mulai hari \(phase.start)").font(TaneType.caption).foregroundStyle(palette.secondary)
                                }
                            }
                        }
                    }
                }
                .padding(20)
            }
            .background(palette.canvas.ignoresSafeArea())
            .navigationTitle("Profil agronomi")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button("Selesai") { dismiss() } }
            }
        }
    }
}

private struct JournalRecap {
    let month: Date
    let days: Int
    let watering: Int
    let record: Int
    let top: String

    init?(_ journal: [String: [CareJournalEntry]], now: Date, calendar: Calendar = .current) {
        let today = calendar.startOfDay(for: now)
        guard let current = calendar.dateInterval(of: .month, for: today),
              let previous = calendar.date(byAdding: .month, value: -1, to: current.start) else { return nil }
        let notes = journal.flatMap { unit, entries in entries.map { (unit, $0) } }
            .filter { calendar.startOfDay(for: $0.1.observedAt) <= today }
        let usePrevious = calendar.component(.day, from: today) <= 7 && notes.contains {
            $0.1.observedAt >= previous && $0.1.observedAt < current.start
        }
        let start = usePrevious ? previous : current.start
        let selected = notes.filter { $0.1.observedAt >= start && $0.1.observedAt < (usePrevious ? current.start : current.end) }
        let counts = Dictionary(grouping: selected, by: { $0.0 }).mapValues { $0.count }
        guard let most = counts.keys.sorted(by: { (counts[$0] ?? 0) == (counts[$1] ?? 0) ? $0 < $1 : (counts[$0] ?? 0) > (counts[$1] ?? 0) }).first else { return nil }
        let dates = Set(selected.map { calendar.startOfDay(for: $0.1.observedAt) }).sorted()
        var last: Date?
        var run = 0, best = 0
        for date in dates {
            run = last.flatMap { calendar.date(byAdding: .day, value: 1, to: $0) } == date ? run + 1 : 1
            best = max(best, run)
            last = date
        }
        month = start
        days = dates.count
        watering = selected.filter { $0.1.kind == "watering" }.count
        record = best
        top = most
    }
}
