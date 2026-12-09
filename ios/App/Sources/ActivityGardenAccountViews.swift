import SwiftUI
import TaneCore

/// "Aktivitas" tab with Ritsu summary card, multi-pot scrubbable charts, unlogged watering rises, and care journal.
public struct ActivityView: View {
    @Environment(\.tanePalette) private var palette
    @ObservedObject var model: TaneAppModel

    @State private var activeUnitID: String?
    @State private var selectedSensor: SensorKind = .moisture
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
            onRefresh: { await model.refreshDashboard() }
        ) {
            if model.snapshot.units.count > 1 {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(model.snapshot.units) { u in
                            let selected = u.id == currentUnit?.id
                            Button {
                                TaneHaptics.tick()
                                activeUnitID = u.id
                                Task { await model.loadUnitDetails(unitID: u.id) }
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
                let readings = model.histories[unit.id] ?? []
                let rises = model.risesByUnit[unit.id] ?? []
                let entries = model.journalByUnit[unit.id] ?? []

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

                // Multi-sensor trend chart.
                TaneCard {
                    Picker("Sensor", selection: $selectedSensor) {
                        ForEach(SensorKind.allCases, id: \.self) { kind in
                            Text(kind.label).tag(kind)
                        }
                    }
                    .pickerStyle(.segmented)
                    SensorChartView(readings: readings, sensor: selectedSensor, reference: ref)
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
                                Button("Catat siram") {
                                    Task {
                                        await model.appendCareNote(unitID: unit.id, kind: "watering", note: "Terkonfirmasi dari kenaikan sensor")
                                        await model.dismissRise(unitID: unit.id, rise: rise)
                                    }
                                }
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
        .sheet(isPresented: $showAskRitsu) {
            if let uid = currentUnit?.id {
                AskMascotSheet(model: model, unitID: uid, mascotName: "Ritsu")
                    .presentationDetents([.medium, .large])
                    .presentationDragIndicator(.visible)
            }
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
        IslandAwareScrollScaffold(
            title: "Akun",
            subtitle: model.emailLabel,
            onRefresh: { await model.refreshDashboard() }
        ) {
            // Identity & appearance card.
            TaneCard {
                HStack(spacing: 14) {
                    BrandMarkView()
                        .frame(width: 48, height: 44)
                        .padding(6)
                        .background(palette.soft, in: Circle())
                    VStack(alignment: .leading, spacing: 3) {
                        Text(model.displayName.isEmpty ? (model.isDemo ? "Pengguna Latihan" : "Pemilik Tane") : model.displayName)
                            .font(TaneType.headline)
                            .foregroundStyle(palette.ink)
                        Text(model.emailLabel)
                            .font(TaneType.footnote)
                            .foregroundStyle(palette.secondary)
                    }
                    Spacer()
                    if !model.isDemo {
                        Button("Ubah") {
                            nameDraft = model.displayName
                            editingName = true
                        }
                        .font(TaneType.footnote.weight(.semibold))
                        .foregroundStyle(palette.tint)
                    }
                }
            }

            // Appearance selector (Otomatis / Terang / Gelap).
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
            }

            // Dompet Sinar energy & token card.
            if let balance = model.snapshot.rewardBalance, balance.active {
                TaneSectionTitle("Dompet Sinar")
                TaneCard {
                    HStack(alignment: .firstTextBaseline) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Saldo tersedia")
                                .font(TaneType.caption)
                                .foregroundStyle(palette.secondary)
                            HStack(alignment: .firstTextBaseline, spacing: 5) {
                                Text("\(balance.available)")
                                    .font(TaneType.title1.monospacedDigit())
                                    .foregroundStyle(palette.ink)
                                Text("Sinar")
                                    .font(TaneType.subhead)
                                    .foregroundStyle(palette.sun)
                            }
                        }
                        Spacer()
                        VStack(alignment: .trailing, spacing: 2) {
                            Text("Terkonfirmasi: \(balance.confirmed)")
                            Text("Dipesan: \(balance.reserved)")
                        }
                        .font(TaneType.caption.monospacedDigit())
                        .foregroundStyle(palette.secondary)
                    }

                    if let energy = model.snapshot.energySummary, !energy.days.isEmpty {
                        let maxWh = max(1, energy.days.map { max($0.solarWh, $0.loadWh) }.max() ?? 1)
                        HStack(alignment: .bottom, spacing: 6) {
                            ForEach(energy.days) { day in
                                VStack(spacing: 4) {
                                    HStack(alignment: .bottom, spacing: 2) {
                                        Capsule()
                                            .fill(palette.sun)
                                            .frame(width: 8, height: max(4, CGFloat(day.solarWh / maxWh) * 44))
                                        Capsule()
                                            .fill(palette.secondary.opacity(0.4))
                                            .frame(width: 8, height: max(4, CGFloat(day.loadWh / maxWh) * 44))
                                    }
                                    Text(String(day.day.suffix(2)))
                                        .font(TaneType.caption)
                                        .foregroundStyle(palette.tertiary)
                                }
                                .frame(maxWidth: .infinity)
                            }
                        }
                        .frame(height: 64, alignment: .bottom)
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

            // Products & sensor unit creation.
            if !model.snapshot.products.isEmpty {
                TaneSectionTitle("Produk & unit sensor")
                TaneCard {
                    ForEach(model.snapshot.products) { product in
                        let count = model.snapshot.units.filter { $0.productID == product.id }.count
                        let canAdd = (product.variant == "single_pot" && count == 0) || (product.variant == "garden" && count < 32)
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(product.serial)
                                    .font(TaneType.subhead.weight(.semibold))
                                    .foregroundStyle(palette.ink)
                                Text("\(product.label) · \(count) unit aktif")
                                    .font(TaneType.caption)
                                    .foregroundStyle(palette.secondary)
                            }
                            Spacer()
                            if canAdd {
                                Button("Tambah unit") {
                                    createUnitFor = product
                                }
                                .font(TaneType.caption.weight(.semibold))
                                .foregroundStyle(palette.tint)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 6)
                                .background(palette.soft, in: Capsule())
                            }
                        }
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
        .alert("Ubah nama tampilan", isPresented: $editingName) {
            TextField("Nama panggilan", text: $nameDraft)
            Button("Batal", role: .cancel) {}
            Button("Simpan") {
                Task { await model.updateDisplayName(nameDraft) }
            }
        }
        .sheet(item: $createUnitFor) { product in
            CreateUnitSheet(model: model, product: product)
                .presentationDetents([.medium, .large])
                .presentationDragIndicator(.visible)
        }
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
