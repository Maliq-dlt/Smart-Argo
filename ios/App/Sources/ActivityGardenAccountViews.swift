import SwiftUI
import TaneCore
import UIKit

/// "Aktivitas" tab with Ritsu summary card, multi-pot scrubbable charts, unlogged watering rises, and care journal.
public struct ActivityView: View {
    @Environment(\.tanePalette) private var palette
    @ObservedObject var model: TaneAppModel

    @State private var activeUnitID: String?
    @State private var selectedSensor: SensorKind = .moisture
    @State private var rangeDays: Int = 7
    @State private var rangeReadings: [SensorReading] = []
    @State private var loadedRange: String?
    private var rangeKey: String { "\(currentUnit?.id ?? "")-\(rangeDays)" }
    @State private var showAskRitsu = false

    public init(model: TaneAppModel) {
        self.model = model
    }

    private var currentUnit: PlantUnit? {
        if let activeUnitID, let found = model.snapshot.units.first(where: { $0.id == activeUnitID }) {
            return found
        }
        if let sel = model.selectedUnitID, let found = model.snapshot.units.first(where: { $0.id == sel }) {
            return found
        }
        return model.snapshot.units.first
    }

    public var body: some View {
        IslandAwareScrollScaffold(
            title: "Aktivitas",
            subtitle: currentUnit?.name ?? "Ringkasan & tren kebun",
            onRefresh: { await model.refreshDashboard(); await loadRange() }
        ) {
            if let error = model.errorMessage { Text(error).font(TaneType.footnote).foregroundStyle(palette.warn) }
            if model.snapshot.units.count > 1 {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(model.snapshot.units) { u in
                            let selected = u.id == currentUnit?.id
                            Button {
                                TaneHaptics.tick()
                                activeUnitID = u.id
                            } label: {
                                Text(u.name)
                                    .font(TaneType.footnote.weight(.semibold))
                                    .foregroundStyle(selected ? palette.onTint : palette.ink)
                                    .padding(.horizontal, 14)
                                    .padding(.vertical, 8)
                                    .background(selected ? palette.tint : palette.cell, in: Capsule())
                            }
                            .buttonStyle(FluidPressButtonStyle())
                        }
                    }
                }
            }

            if let unit = currentUnit {
                let care = model.snapshot.carePlants.first { $0.unitID == unit.id }
                let species = SpeciesCatalog.ofCrop(unit.crop)
                let ref = CareRules.liveReference(species: species, plant: care, demo: model.isDemo)
                let cutoff = Date().addingTimeInterval(-Double(rangeDays) * 86400)
                let allReadings = !model.isDemo && loadedRange == rangeKey ? rangeReadings : model.histories[unit.id] ?? []
                let readings = allReadings.filter { $0.at >= cutoff }
                let rises = model.risesByUnit[unit.id] ?? []
                let entries = (model.journalByUnit[unit.id] ?? []).filter { $0.observedAt >= cutoff }
                let notes = HighlightsEngine.highlights(readings: readings, journal: entries, reference: ref)
                let split = HighlightsEngine.zoneSplit(readings: readings, reference: ref)

                // Ritsu insight card.
                TaneCard {
                    HStack(spacing: 14) {
                        RitsuView(face: .happy, lookX: 0.4, interactive: true, onTap: { showAskRitsu = true }, onDoubleTap: { showAskRitsu = true })
                            .frame(width: 56)
                        VStack(alignment: .leading, spacing: 4) {
                            Text("Ritsu memantau \(unit.name)")
                                .font(TaneType.headline)
                                .foregroundStyle(palette.ink)
                            Text(model.snapshot.demoAdvice[unit.id]?.reason ?? "Ketuk Ritsu untuk bertanya soal kelembapan, suhu, atau riwayat pupuk.")
                                .font(TaneType.footnote)
                                .foregroundStyle(palette.secondary)
                                .lineLimit(3)
                        }
                    }
                    TaneSoftButton("Tanya Ritsu", systemImage: "drop.circle") {
                        showAskRitsu = true
                    }
                }

                // Multi-sensor trend chart with range selector (`7 hari` / `30 hari`).
                TaneCard {
                    HStack {
                        Picker("Sensor", selection: $selectedSensor) {
                            ForEach(SensorKind.allCases, id: \.self) { kind in
                                Text(kind.label).tag(kind)
                            }
                        }
                        .pickerStyle(.segmented)
                    }
                    Picker("Rentang", selection: $rangeDays) {
                        Text("7 hari").tag(7)
                        Text("30 hari").tag(30)
                    }
                    .pickerStyle(.segmented)
                    .onChange(of: rangeDays) { _ in TaneHaptics.tick() }
                    SensorChartView(readings: readings, sensor: selectedSensor, reference: ref)
                }

                // Sorotan & Distribusi Zona (1:1 parity with Android `Highlights.kt` + `ActivityScreen.kt`).
                if !notes.isEmpty || split != nil {
                    TaneSectionTitle("Sorotan")
                    TaneCard {
                        if let split {
                            VStack(alignment: .leading, spacing: 6) {
                                Text("Distribusi zona kelembapan (\(split.totalSamples) bacaan)")
                                    .font(TaneType.caption.weight(.semibold))
                                    .foregroundStyle(palette.secondary)
                                GeometryReader { g in
                                    HStack(spacing: 2) {
                                        if split.dryPercent > 0 {
                                            Capsule().fill(palette.dryInk).frame(width: max(4, g.size.width * split.dryPercent))
                                        }
                                        if split.okPercent > 0 {
                                            Capsule().fill(palette.tint).frame(width: max(4, g.size.width * split.okPercent))
                                        }
                                        if split.wetPercent > 0 {
                                            Capsule().fill(palette.water).frame(width: max(4, g.size.width * split.wetPercent))
                                        }
                                    }
                                }
                                .frame(height: 8)
                                HStack(spacing: 12) {
                                    Text("Kering \(Int((split.dryPercent * 100).rounded()))%").foregroundStyle(palette.dryInk)
                                    Text("Aman \(Int((split.okPercent * 100).rounded()))%").foregroundStyle(palette.tint)
                                    Text("Basah \(Int((split.wetPercent * 100).rounded()))%").foregroundStyle(palette.water)
                                }
                                .font(TaneType.caption)
                            }
                        }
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

                // Care journal timeline.
                TaneSectionTitle("Jurnal perawatan")
                if entries.isEmpty {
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
            } else {
                TaneCard {
                    Text("Belum ada pot untuk dianalisis.")
                        .font(TaneType.subhead)
                        .foregroundStyle(palette.secondary)
                }
            }
        }
        .task(id: rangeKey) { await loadRange() }
        .task(id: currentUnit?.id) {
            if let id = currentUnit?.id { await model.loadUnitDetails(unitID: id) }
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
        let key = rangeKey
        do {
            let readings = try await backend.measurementHistory(unitID: id, days: rangeDays)
            guard !Task.isCancelled, key == rangeKey else { return }
            rangeReadings = readings
            loadedRange = key
        } catch {
            if !Task.isCancelled { model.errorMessage = "Riwayat lengkap gagal dimuat. Menampilkan bacaan yang tersedia." }
        }
    }

}

/// "Akun" screen styled after iOS Settings: Appearance, Dynamic Island Live Activity, Care Alerts,
/// Dompet Sinar energy summary, Products/Units, and Sign Out.
public struct AccountView: View {
    @Environment(\.tanePalette) private var palette
    @ObservedObject var model: TaneAppModel
    @AppStorage("tane.appearance") private var appearanceRaw: String = TaneAppearance.auto.rawValue

    @State private var editingName = false
    @State private var nameDraft = ""
    @State private var createUnitFor: Product?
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

                // Workspace hubs: Produk & Unit, Dompet Sinar, Keamanan & 2FA, Setup Alat ESP32.
                TaneSectionTitle("Ekosistem & perangkat")
                TaneCard(padding: 14) {
                    NavigationLink {
                        ProductsManageView(model: model)
                    } label: {
                        accountNavRow(title: "Produk, unit & transfer", subtitle: "QR klaim, profil agronomi, arsip & pemulihan", icon: "qrcode")
                    }
                    .buttonStyle(.plain)

                    Divider().overlay(palette.separator)

                    NavigationLink {
                        RewardsWalletView(model: model)
                    } label: {
                        let avail = model.snapshot.rewardBalance?.available ?? 0
                        accountNavRow(title: "Dompet Sinar & bukti", subtitle: "\(avail) Sinar · halving, katalog & Merkle proof", icon: "sun.max.fill")
                    }
                    .buttonStyle(.plain)

                    Divider().overlay(palette.separator)

                    NavigationLink {
                        SecurityView(model: model)
                    } label: {
                        accountNavRow(title: "Keamanan & 2FA", subtitle: "Autentikator TOTP, kode pemulihan & log", icon: "lock.shield.fill")
                    }
                    .buttonStyle(.plain)

                    Divider().overlay(palette.separator)

                    Button {
                        TaneHaptics.press()
                        showDeviceSetup = true
                    } label: {
                        accountNavRow(title: "Siapkan alat ESP32", subtitle: "Kalibrasi ADC lembap, pH 4,01/6,86 & Wi-Fi", icon: "sensor.tag.radiowaves.forward.fill")
                    }
                    .buttonStyle(.plain)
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
                                Text(mode.label).tag(mode)
                            }
                        }
                        .pickerStyle(.segmented)
                    }

                    Divider().overlay(palette.separator)

                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Dynamic Island Live Activity")
                                .font(TaneType.subhead.weight(.semibold))
                                .foregroundStyle(palette.ink)
                            Text("Pantau kelembapan & peringatan panas langsung di Dynamic Island dan Lock Screen.")
                                .font(TaneType.caption)
                                .foregroundStyle(palette.secondary)
                        }
                        Spacer()
                        Toggle("", isOn: Binding(
                            get: { model.liveActivity.isActive },
                            set: { _ in Task { await model.toggleLiveActivity() } }
                        ))
                        .labelsHidden()
                        .tint(palette.tint)
                    }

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
                if let prefs = model.snapshot.alertPreferences {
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
            .sheet(item: $createUnitFor) { product in
                CreateUnitSheet(model: model, product: product)
                    .presentationDetents([.medium, .large])
                    .presentationDragIndicator(.visible)
            }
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
        guard !q.isEmpty else { return }
        TaneHaptics.press()
        loading = true
        Task {
            let answer = await model.askMascot(unitID: unitID, question: q)
            reply = answer
            loading = false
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
                            Text(spec.curated ? "Tier kurasi · acuan tersedia" : "Tier belajar · pola dibangun dari riwayat pot Anda")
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
