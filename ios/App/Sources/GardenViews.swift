import SwiftUI
import TaneCore

/// Full Garden Cycle, Harvest/Switch Plant, Live Weather & Community Knowledge view (parity with Android `GardenScreen.kt`).
public struct GardenPlantView: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.dismiss) private var dismiss
    @ObservedObject var model: TaneAppModel
    let cycle: Garden.Cycle

    @State private var weather: WeatherSnapshot?
    @State private var community: CommunityKnowledge?
    @State private var loadingExtra = false
    @State private var showSwitchSheet = false
    @State private var sharingEnabled = false

    public init(model: TaneAppModel, cycle: Garden.Cycle) {
        self.model = model
        self.cycle = cycle
    }

    private var slot: Garden.Slot? {
        model.snapshot.garden?.slots.first { $0.id == cycle.slotID }
    }

    private var site: Garden.Site? {
        guard let sid = slot?.siteID else { return nil }
        return model.snapshot.garden?.sites.first { $0.id == sid }
    }

    private var historyCycles: [Garden.Cycle] {
        (model.snapshot.garden?.cycles ?? []).filter { $0.slotID == cycle.slotID && $0.id != cycle.id }
    }

    public var body: some View {
        let day = cycle.daysSincePlanted()
        let phase = SpeciesCatalog.currentPhase(speciesID: cycle.speciesID, day: day)

        IslandAwareScrollScaffold(
            title: cycle.nickname,
            subtitle: "\(cycle.cropName) · \(cycle.tag) · Hari \(day)"
        ) {
            // Live plant stage with touch sway & outdoor weather pill.
            TaneCard(padding: 16) {
                HStack {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(phase)
                            .font(TaneType.headline)
                            .foregroundStyle(palette.tint)
                        Text("Ditanam \(cycle.plantedOn)")
                            .font(TaneType.footnote)
                            .foregroundStyle(palette.secondary)
                        if let site {
                            Text("\(site.name) · \(site.placement == "outdoor" ? "Luar ruangan" : "Dalam ruangan")")
                                .font(TaneType.caption)
                                .foregroundStyle(palette.tertiary)
                        }
                    }
                    Spacer()
                }
                PlantStageView(speciesID: cycle.speciesID, day: day, weather: weather)
                    .frame(maxWidth: .infinity)
            }

            // Live weather card for outdoor sites with coordinates.
            if let site, site.latitude != nil, site.longitude != nil {
                TaneSectionTitle("Cuaca lokasi kebun")
                TaneCard {
                    if let weather {
                        HStack {
                            VStack(alignment: .leading, spacing: 3) {
                                Text(weather.condition.capitalized)
                                    .font(TaneType.headline)
                                    .foregroundStyle(palette.ink)
                                if let rain = weather.rainProbability {
                                    Text("Peluang hujan \(rain)%")
                                        .font(TaneType.footnote)
                                        .foregroundStyle(palette.water)
                                }
                            }
                            Spacer()
                            Text(String(format: "%.1f °C", weather.temperatureC))
                                .font(TaneType.title1.monospacedDigit())
                                .foregroundStyle(palette.ink)
                        }
                    } else if loadingExtra {
                        ProgressView("Memuat prakiraan cuaca…")
                    } else {
                        Text("Prakiraan cuaca belum tersedia untuk koordinat ini.")
                            .font(TaneType.footnote)
                            .foregroundStyle(palette.secondary)
                    }
                }
            }

            // Harvest / Replace cycle action.
            if cycle.endedOn == nil {
                TanePrimaryButton("Panen atau ganti tanaman", systemImage: "arrow.triangle.2.circlepath") {
                    showSwitchSheet = true
                }
            }

            // Community sharing & aggregated knowledge.
            TaneSectionTitle("Komunitas & pola tanam")
            TaneCard {
                Toggle("Bagikan hasil siklus selesai dari zona ini", isOn: $sharingEnabled)
                    .font(TaneType.subhead)
                    .tint(palette.tint)
                    .onChange(of: sharingEnabled) { on in
                        guard let sid = slot?.id else { return }
                        Task { await model.setSlotSharing(slotID: sid.uuidString.lowercased(), share: on) }
                    }

                Divider().overlay(palette.separator)

                if let community {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("Ringkasan komunitas (\(community.sampleCount) siklus berhasil)")
                            .font(TaneType.subhead.weight(.semibold))
                            .foregroundStyle(palette.ink)
                        if let interval = community.medianIntervalDays {
                            Text(String(format: "Median jarak siram: %.1f hari", interval))
                                .font(TaneType.footnote)
                                .foregroundStyle(palette.secondary)
                        }
                        if let lo = community.moistureLow, let hi = community.moistureHigh {
                            Text("Pita lembap komunitas: \(Int(lo))–\(Int(hi))%")
                                .font(TaneType.footnote)
                                .foregroundStyle(palette.secondary)
                        }
                    }
                } else {
                    Text("Belum cukup data siklus selesai dari komunitas untuk spesies ini.")
                        .font(TaneType.footnote)
                        .foregroundStyle(palette.secondary)
                }
            }

            if !historyCycles.isEmpty {
                TaneSectionTitle("Riwayat siklus di zona ini")
                TaneCard(padding: 14) {
                    ForEach(historyCycles) { old in
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text("\(old.nickname) (\(old.cropName))")
                                    .font(TaneType.subhead.weight(.semibold))
                                    .foregroundStyle(palette.ink)
                                Text("\(old.plantedOn) – \(old.endedOn ?? "Aktif")")
                                    .font(TaneType.caption)
                                    .foregroundStyle(palette.secondary)
                            }
                            Spacer()
                            if let outcome = old.outcome {
                                Text(outcome.capitalized)
                                    .font(TaneType.caption)
                                    .foregroundStyle(palette.tint)
                            }
                        }
                    }
                }
            }
        }
        .navigationBarTitleDisplayMode(.inline)
        .onAppear {
            sharingEnabled = slot?.share ?? false
        }
        .task {
            loadingExtra = true
            defer { loadingExtra = false }
            if let lat = site?.latitude, let lon = site?.longitude {
                weather = await model.loadWeather(latitude: lat, longitude: lon)
            }
            community = await model.loadCommunityKnowledge(speciesID: cycle.speciesID)
        }
        .sheet(isPresented: $showSwitchSheet) {
            SwitchPlantSheet(model: model, slotID: cycle.slotID.uuidString.lowercased()) {
                dismiss()
            }
            .presentationDetents([.medium, .large])
            .presentationDragIndicator(.visible)
        }
    }
}

private struct SwitchPlantSheet: View {
    @Environment(\.dismiss) private var dismiss
    @ObservedObject var model: TaneAppModel
    let slotID: String
    let onDone: () -> Void

    @State private var outcome = "berhasil"
    @State private var newSpeciesID = 1
    @State private var nickname = ""

    var body: some View {
        NavigationStack {
            Form {
                Section("Hasil tanaman sebelumnya") {
                    Picker("Status akhir", selection: $outcome) {
                        Text("Berhasil dipanen").tag("berhasil")
                        Text("Gagal tumbuh").tag("gagal")
                        Text("Dihentikan").tag("dihentikan")
                    }
                }
                Section("Tanaman baru di zona ini") {
                    Picker("Spesies", selection: $newSpeciesID) {
                        ForEach(SpeciesCatalog.plantable) { spec in
                            Text(spec.name).tag(spec.speciesID)
                        }
                    }
                    TextField("Nama panggilan (mis. Cabai gelombang 2)", text: $nickname)
                }
            }
            .navigationTitle("Panen / Ganti tanaman")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Batal") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Simpan") {
                        Task {
                            let ok = await model.switchPlant(
                                slotID: slotID,
                                outcome: outcome,
                                newSpeciesID: newSpeciesID,
                                nickname: nickname.isEmpty ? (SpeciesCatalog.byCode(newSpeciesID)?.name ?? "Tanaman") : nickname
                            )
                            if ok { dismiss(); onDone() }
                        }
                    }
                    .disabled(model.busy)
                }
            }
        }
    }
}

/// Add a new garden site (`add_my_site`).
public struct AddSiteSheet: View {
    @Environment(\.dismiss) private var dismiss
    @ObservedObject var model: TaneAppModel

    @State private var name = ""
    @State private var kind = "pot"
    @State private var placement = "outdoor"

    public init(model: TaneAppModel) { self.model = model }

    public var body: some View {
        NavigationStack {
            Form {
                Section("Lokasi baru") {
                    TextField("Nama lokasi (mis. Balkon atas)", text: $name)
                    Picker("Jenis wadah", selection: $kind) {
                        Text("Pot").tag("pot")
                        Text("Rak tanam").tag("rak")
                        Text("Bedeng / kebun").tag("bedeng")
                    }
                    Picker("Penempatan", selection: $placement) {
                        Text("Luar ruangan").tag("outdoor")
                        Text("Dalam ruangan").tag("indoor")
                    }
                }
            }
            .navigationTitle("Tambah lokasi kebun")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Batal") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Simpan") {
                        Task {
                            let ok = await model.addSite(name: name, kind: kind, placement: placement)
                            if ok { dismiss() }
                        }
                    }
                    .disabled(name.trimmingCharacters(in: .whitespaces).isEmpty || model.busy)
                }
            }
        }
    }
}

/// Plant into an open garden slot (`plant_in_my_slot`).
public struct PlantInSlotSheet: View {
    @Environment(\.dismiss) private var dismiss
    @ObservedObject var model: TaneAppModel
    let slot: Garden.Slot

    @State private var speciesID = 1
    @State private var nickname = ""

    public init(model: TaneAppModel, slot: Garden.Slot) {
        self.model = model
        self.slot = slot
    }

    public var body: some View {
        NavigationStack {
            Form {
                Section("Zona \(slot.name)") {
                    Picker("Spesies", selection: $speciesID) {
                        ForEach(SpeciesCatalog.plantable) { spec in
                            Text(spec.name).tag(spec.speciesID)
                        }
                    }
                    TextField("Nama panggilan pot", text: $nickname)
                }
            }
            .navigationTitle("Mulai tanam")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Batal") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Tanam") {
                        Task {
                            let name = nickname.trimmingCharacters(in: .whitespaces).isEmpty
                                ? (SpeciesCatalog.byCode(speciesID)?.name ?? "Tanaman")
                                : nickname
                            let ok = await model.plantInSlot(slotID: slot.id.uuidString.lowercased(), speciesID: speciesID, nickname: name)
                            if ok { dismiss() }
                        }
                    }
                    .disabled(model.busy)
                }
            }
        }
    }
}

/// Quick-action chooser matching Android's tab-bar `+` sheet.
public struct QuickAddSheet: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.dismiss) private var dismiss

    let onAddSite: () -> Void
    let onDeviceSetup: () -> Void
    let onManageProducts: () -> Void

    public init(onAddSite: @escaping () -> Void, onDeviceSetup: @escaping () -> Void, onManageProducts: @escaping () -> Void) {
        self.onAddSite = onAddSite
        self.onDeviceSetup = onDeviceSetup
        self.onManageProducts = onManageProducts
    }

    public var body: some View {
        NavigationStack {
            VStack(spacing: 12) {
                quickRow(title: "Tambah lokasi kebun", subtitle: "Buat area teras, balkon, atau rak baru", icon: "plus.square.on.square") {
                    dismiss(); onAddSite()
                }
                quickRow(title: "Siapkan alat sensor ESP32", subtitle: "Kalibrasi ADC lembap, pH, dan sambungkan Wi-Fi", icon: "sensor.tag.radiowaves.forward.fill") {
                    dismiss(); onDeviceSetup()
                }
                quickRow(title: "Klaim produk, QR & kelola unit", subtitle: "Scan QR, transfer kepemilikan, atau tambah unit", icon: "qrcode.viewfinder") {
                    dismiss(); onManageProducts()
                }
                Spacer()
            }
            .padding(20)
            .background(palette.canvas.ignoresSafeArea())
            .navigationTitle("Tambah ke kebun")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Tutup") { dismiss() } }
            }
        }
    }

    private func quickRow(title: String, subtitle: String, icon: String, action: @escaping () -> Void) -> some View {
        Button {
            TaneHaptics.press()
            action()
        } label: {
            TaneCard(padding: 15) {
                HStack(spacing: 12) {
                    Image(systemName: icon)
                        .font(.system(size: 20))
                        .foregroundStyle(palette.tint)
                        .frame(width: 34)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(title).font(TaneType.headline).foregroundStyle(palette.ink)
                        Text(subtitle).font(TaneType.caption).foregroundStyle(palette.secondary)
                    }
                    Spacer()
                    Image(systemName: "chevron.right").foregroundStyle(palette.tertiary)
                }
            }
        }
        .buttonStyle(FluidPressButtonStyle())
    }
}
