import SwiftUI
import TaneCore

/// Primary "Hari ini" screen matching Android `HomeScreen.kt` with Dynamic Island–aware collapsing header,
/// Live Activity quick control, responsive 2-column grid (stacking on accessibility text sizes), and bare-product setup.
public struct HomeView: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    @ObservedObject var model: TaneAppModel

    @State private var path: [String] = []
    @State private var creatingUnitProduct: Product?
    @State private var plantingSlot: Garden.Slot?
    @State private var askingUnitID: String?
    @State private var showQuickAdd = false
    @State private var showAddSite = false
    @State private var showDeviceSetup = false
    @State private var showProducts = false

    public init(model: TaneAppModel) {
        self.model = model
    }

    private var dateSubtitle: String {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "id_ID")
        formatter.dateFormat = "EEEE, d MMMM"
        return formatter.string(from: Date())
    }

    private var greetingTitle: String {
        let hour = Calendar.current.component(.hour, from: Date())
        return CareRules.hello(hour: hour, name: model.displayName)
    }

    private struct PotItem: Identifiable {
        let id: String
        let unit: PlantUnit
        let overview: UnitOverview?
        let care: CarePlant?
        let reference: MoistureReference?
        let attention: Attention
        let wet: Bool
        let moisture: Double?
        let temperature: Double?
        let day: Int?
        let siteName: String?

        var statusWords: String { CareRules.statusWords(attention, wet: wet) }
    }

    private var pots: [PotItem] {
        let now = Date()
        let overviewByID = Dictionary(model.snapshot.overviews.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
        let careByUnit = Dictionary(model.snapshot.carePlants.compactMap { p in p.unitID.map { ($0, p) } }, uniquingKeysWith: { a, _ in a })
        let sitesByID = Dictionary((model.snapshot.garden?.sites ?? []).map { ($0.id, $0.name) }, uniquingKeysWith: { first, _ in first })
        let slotsByUnit = Dictionary((model.snapshot.garden?.slots ?? []).compactMap { s in s.unitID.map { ($0.uuidString.lowercased(), s) } }, uniquingKeysWith: { a, _ in a })
        let cyclesBySlot = Dictionary((model.snapshot.garden?.activeCycles ?? []).map { ($0.slotID, $0) }, uniquingKeysWith: { a, _ in a })

        return model.snapshot.units.map { unit in
            let ov = overviewByID[unit.id]
            let care = careByUnit[unit.id]
            let slot = slotsByUnit[unit.id.lowercased()]
            let cycle = slot.flatMap { cyclesBySlot[$0.id] }
            let species = cycle.flatMap { SpeciesCatalog.byCode($0.speciesID) } ?? SpeciesCatalog.ofCrop(unit.crop)
            let ref = CareRules.liveReference(species: species, plant: care, demo: model.isDemo)
            let mRead = ov?.reading(for: .moisture)
            let ready = mRead != nil && mRead?.quality == "ok" && mRead?.value != nil && (model.isDemo || CareRules.isFresh(mRead!.at, now: now))
            let word = CareRules.moistureWord(ready ? mRead?.value : nil, reference: ref)
            let careState = care.map { CareRules.effectiveCareState($0, now: now) }
            let attention = CareRules.attentionOf(careState: careState, word: word, ready: ready)
            let wet = careState == "above" || word?.tone == .wet
            let day = cycle?.daysSincePlanted() ?? (model.isDemo ? DemoCatalog.practiceDay(unitID: unit.id) : nil)
            let siteName = slot.flatMap { sitesByID[$0.siteID] }

            return PotItem(
                id: unit.id,
                unit: unit,
                overview: ov,
                care: care,
                reference: ref,
                attention: attention,
                wet: wet,
                moisture: ready ? mRead?.value : nil,
                temperature: ov?.reading(for: .temperature)?.value,
                day: day,
                siteName: siteName
            )
        }
    }

    private var focusPot: PotItem? {
        CareRules.pickFocus(items: pots, attention: \.attention, lastOpenedID: model.selectedUnitID, id: \.id)
    }

    private var bareProducts: [Product] {
        let usedProducts = Set(model.snapshot.units.map(\.productID))
        return model.snapshot.products.filter { !usedProducts.contains($0.id) }
    }

    private func toneColor(for pot: PotItem) -> Color {
        switch pot.attention {
        case .needsWater: return palette.dryInk
        case .fine: return pot.wet ? palette.wetInk : palette.okInk
        case .stale, .learning: return palette.secondary
        }
    }

    public var body: some View {
        NavigationStack(path: $path) {
            let focus = focusPot
            let compactPill: (label: String, tint: Color)? = focus.map { (label: $0.statusWords, tint: toneColor(for: $0)) }

            IslandAwareScrollScaffold(
                title: greetingTitle,
                subtitle: dateSubtitle,
                compactStatusPill: compactPill,
                onRefresh: { await model.refreshDashboard() },
                leading: {
                    BrandMarkView()
                        .frame(width: 36, height: 34)
                },
                accessory: {
                    HStack(spacing: 8) {
                        if model.isDemo {
                            Text("Latihan")
                                .font(TaneType.caption)
                                .foregroundStyle(palette.onSoft)
                                .padding(.horizontal, 11)
                                .padding(.vertical, 6)
                                .background(palette.soft, in: Capsule())
                        } else if let bal = model.snapshot.rewardBalance, bal.active {
                            NavigationLink {
                                RewardsWalletView(model: model)
                            } label: {
                                HStack(spacing: 4) {
                                    Image(systemName: "sun.max.fill")
                                        .font(.system(size: 11))
                                        .foregroundStyle(palette.sun)
                                    Text("\(bal.available)")
                                        .font(TaneType.caption.monospacedDigit())
                                        .foregroundStyle(palette.ink)
                                }
                                .padding(.horizontal, 10)
                                .padding(.vertical, 6)
                                .background(palette.cell, in: Capsule())
                                .overlay(Capsule().strokeBorder(palette.separator.opacity(0.6), lineWidth: 0.75))
                            }
                            .buttonStyle(.plain)
                        }

                        Button {
                            TaneHaptics.press()
                            showQuickAdd = true
                        } label: {
                            Image(systemName: "plus")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(palette.onTint)
                                .frame(width: 30, height: 30)
                                .background(palette.tint, in: Circle())
                        }
                        .buttonStyle(FluidPressButtonStyle())
                        .accessibilityLabel("Tambah ke kebun")
                    }
                }
            ) {
                if let cached = model.cachedAt {
                    Text("Offline · Terakhir diperbarui \(cached.formatted(date: .abbreviated, time: .shortened))")
                        .font(TaneType.caption)
                        .foregroundStyle(palette.secondary)
                        .padding(.horizontal, 4)
                }

                if let err = model.errorMessage {
                    TaneCard(padding: 14) {
                        HStack(spacing: 10) {
                            Image(systemName: "exclamationmark.triangle.fill")
                                .foregroundStyle(palette.warn)
                            Text(err)
                                .font(TaneType.footnote)
                                .foregroundStyle(palette.ink)
                        }
                    }
                }

                // Dynamic Island Live Activity quick control banner when pots exist.
                if let summary = model.islandSummary {
                    islandControlBar(summary: summary)
                }

                // Focus Pot hero card.
                if let focus {
                    focusCard(focus, allFine: pots.allSatisfy { $0.attention == .fine })
                } else if !model.busy {
                    TaneCard {
                        Text("Belum ada pot aktif")
                            .font(TaneType.headline)
                            .foregroundStyle(palette.ink)
                        Text("Tambahkan unit sensor dari produk Anda atau buka tab Akun untuk mengatur kebun.")
                            .font(TaneType.subhead)
                            .foregroundStyle(palette.secondary)
                    }
                }

                // Device issues & energy deficit alerts.
                let energyDeficits = model.snapshot.overviews.filter { $0.alerts.contains("energy_deficit") }
                if !model.snapshot.deviceIssues.isEmpty || !energyDeficits.isEmpty {
                    TaneSectionTitle("Perhatian perangkat")
                    TaneCard(padding: 14) {
                        ForEach(model.snapshot.deviceIssues) { issue in
                            HStack(spacing: 10) {
                                Image(systemName: "exclamationmark.circle.fill")
                                    .foregroundStyle(palette.warn)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(model.snapshot.units.first { $0.id == issue.unitID }?.name ?? "Perangkat")
                                        .font(TaneType.subhead.weight(.semibold))
                                        .foregroundStyle(palette.ink)
                                    Text(CareRules.deviceIssueLabel(issue))
                                        .font(TaneType.footnote)
                                        .foregroundStyle(palette.secondary)
                                }
                            }
                        }
                        ForEach(energyDeficits) { ov in
                            HStack(spacing: 10) {
                                Image(systemName: "bolt.slash.fill")
                                    .foregroundStyle(palette.dryInk)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(model.snapshot.units.first { $0.id == ov.id }?.name ?? "Pot")
                                        .font(TaneType.subhead.weight(.semibold))
                                        .foregroundStyle(palette.ink)
                                    Text("Beban melebihi panen energi surya 24 jam terakhir.")
                                        .font(TaneType.footnote)
                                        .foregroundStyle(palette.secondary)
                                }
                            }
                        }
                    }
                }

                // Remaining pots grouped cleanly; switches from 2-column grid to vertical list on accessibility Dynamic Type.
                let rest = pots.filter { $0.id != focus?.id }
                if !rest.isEmpty {
                    TaneSectionTitle("Pot lainnya")
                    if dynamicTypeSize.isAccessibilitySize {
                        VStack(spacing: 10) {
                            ForEach(rest) { pot in
                                potTile(pot)
                            }
                        }
                    } else {
                        LazyVGrid(columns: [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)], spacing: 12) {
                            ForEach(rest) { pot in
                                potTile(pot)
                            }
                        }
                    }
                }

                // Open garden slots ready to plant (`Zona siap ditanami`).
                if let openSlots = model.snapshot.garden?.openSlots, !openSlots.isEmpty {
                    TaneSectionTitle("Zona siap ditanami")
                    ForEach(openSlots) { slot in
                        let siteName = model.snapshot.garden?.sites.first { $0.id == slot.siteID }?.name ?? "Kebun"
                        Button {
                            TaneHaptics.press()
                            plantingSlot = slot
                        } label: {
                            TaneCard(padding: 15) {
                                HStack {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(slot.name).font(TaneType.headline).foregroundStyle(palette.ink)
                                        Text("\(siteName) · Ketuk untuk mulai tanam").font(TaneType.footnote).foregroundStyle(palette.secondary)
                                    }
                                    Spacer()
                                    Image(systemName: "plus.circle.fill").font(.system(size: 22)).foregroundStyle(palette.tint)
                                }
                            }
                        }
                        .buttonStyle(FluidPressButtonStyle())
                    }
                }

                // Bare products without a sensor unit -> opens CreateUnitSheet directly (never a blank detail screen!).
                if !bareProducts.isEmpty {
                    TaneSectionTitle("Produk tanpa tanaman")
                    ForEach(bareProducts) { product in
                        Button {
                            TaneHaptics.press()
                            creatingUnitProduct = product
                        } label: {
                            TaneCard(padding: 15) {
                                HStack {
                                    VStack(alignment: .leading, spacing: 3) {
                                        Text(product.serial)
                                            .font(TaneType.headline)
                                            .foregroundStyle(palette.ink)
                                        Text("\(product.label) · Ketuk untuk buat unit sensor")
                                            .font(TaneType.footnote)
                                            .foregroundStyle(palette.secondary)
                                    }
                                    Spacer()
                                    Image(systemName: "plus.circle.fill")
                                        .font(.system(size: 22))
                                        .foregroundStyle(palette.tint)
                                }
                            }
                        }
                        .buttonStyle(FluidPressButtonStyle())
                    }
                }
            }
            .navigationDestination(for: String.self) { unitID in
                PotDetailView(model: model, unitID: unitID)
            }
        }
        .onAppear { openLinkedPot() }
        .onChange(of: model.deepLinkPotID) { _ in openLinkedPot() }
        .onChange(of: model.snapshot.units) { _ in openLinkedPot() }
        .sheet(item: $creatingUnitProduct) { product in
            CreateUnitSheet(model: model, product: product)
                .presentationDetents([.medium, .large])
                .presentationDragIndicator(.visible)
        }
        .sheet(item: $plantingSlot) { slot in
            PlantInSlotSheet(model: model, slot: slot)
                .presentationDetents([.medium])
                .presentationDragIndicator(.visible)
        }
        .sheet(isPresented: $showQuickAdd) {
            QuickAddSheet(
                onAddSite: { showAddSite = true },
                onDeviceSetup: { showDeviceSetup = true },
                onManageProducts: { showProducts = true }
            )
            .presentationDetents([.medium])
            .presentationDragIndicator(.visible)
        }
        .sheet(isPresented: $showAddSite) {
            AddSiteSheet(model: model)
                .presentationDetents([.medium])
                .presentationDragIndicator(.visible)
        }
        .sheet(isPresented: $showDeviceSetup) {
            DeviceSetupSheet()
                .presentationDetents([.large])
                .presentationDragIndicator(.visible)
        }
        .sheet(isPresented: $showProducts) {
            NavigationStack {
                ProductsManageView(model: model)
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) { Button("Tutup") { showProducts = false } }
                    }
            }
        }
        .sheet(isPresented: Binding(get: { askingUnitID != nil }, set: { if !$0 { askingUnitID = nil } })) {
            if let uid = askingUnitID {
                AskMascotSheet(model: model, unitID: uid, mascotName: "Nagi")
                    .presentationDetents([.medium, .large])
                    .presentationDragIndicator(.visible)
            }
        }
    }

    private func openLinkedPot() {
        guard let id = model.deepLinkPotID, model.snapshot.units.contains(where: { $0.id == id }) else { return }
        path = [id]
        model.deepLinkPotID = nil
    }

    private func islandControlBar(summary: DynamicIslandSummary) -> some View {
        Button {
            Task { await model.toggleLiveActivity() }
        } label: {
            HStack(spacing: 10) {
                Image(systemName: model.liveActivity.isActive ? "sparkle" : "capsule.portrait.tophalf.filled")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(model.liveActivity.isActive ? palette.onTint : palette.tint)
                    .frame(width: 30, height: 30)
                    .background(model.liveActivity.isActive ? palette.tint : palette.soft, in: Circle())

                VStack(alignment: .leading, spacing: 2) {
                    Text(model.liveActivity.isActive ? "Dynamic Island aktif" : "Pantau di Dynamic Island")
                        .font(TaneType.subhead.weight(.semibold))
                        .foregroundStyle(palette.ink)
                    Text("\(summary.potName) · \(summary.compactValue) · \(summary.statusShort)")
                        .font(TaneType.caption)
                        .foregroundStyle(palette.secondary)
                        .lineLimit(1)
                }

                Spacer()

                Text(model.liveActivity.isActive ? "Matikan" : "Aktifkan")
                    .font(TaneType.caption.weight(.semibold))
                    .foregroundStyle(palette.tint)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 5)
                    .background(palette.soft, in: Capsule())
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 11)
            .background(palette.cell, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).strokeBorder(palette.separator.opacity(0.55), lineWidth: 0.75))
        }
        .buttonStyle(FluidPressButtonStyle())
    }

    private func focusCard(_ pot: PotItem, allFine: Bool) -> some View {
        let tone = toneColor(for: pot)
        let history = model.histories[pot.id] ?? []
        let trace = CareRules.dayTrace(readings: history)
        let pendingUndo = model.pendingUndoUnitID == pot.id
        let sentence = CareRules.statusSentence(pot.attention, wet: pot.wet, allFine: allFine, since: pot.overview?.at?.formatted(date: .omitted, time: .shortened))

        return TaneCard(padding: 20) {
            Button {
                TaneHaptics.tick()
                path.append(pot.id)
            } label: {
                VStack(alignment: .leading, spacing: 14) {
                    HStack(alignment: .top) {
                        VStack(alignment: .leading, spacing: 3) {
                            Text(pot.unit.name)
                                .font(TaneType.title2)
                                .foregroundStyle(palette.ink)
                            HStack(spacing: 6) {
                                Text(pot.unit.crop)
                                if let day = pot.day { Text("· Hari \(day)") }
                                if let site = pot.siteName { Text("· \(site)") }
                            }
                            .font(TaneType.footnote)
                            .foregroundStyle(palette.secondary)
                        }
                        Spacer()
                        Text(pot.statusWords)
                            .font(TaneType.caption.weight(.semibold))
                            .foregroundStyle(tone)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 5)
                            .background(tone.opacity(0.14), in: Capsule())
                    }

                    HStack(alignment: .firstTextBaseline, spacing: 14) {
                        HStack(alignment: .firstTextBaseline, spacing: 2) {
                            Text(pot.moisture.map { String(format: "%.0f", $0) } ?? "—")
                                .font(TaneType.figure)
                                .foregroundStyle(palette.ink)
                            Text("%")
                                .font(TaneType.title3)
                                .foregroundStyle(palette.secondary)
                        }
                        if let temp = pot.temperature {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(String(format: "%.1f °C", temp))
                                    .font(TaneType.headline.monospacedDigit())
                                    .foregroundStyle(temp >= CareRules.soilHotThresholdC ? palette.warn : palette.ink)
                                Text("Suhu tanah")
                                    .font(TaneType.caption)
                                    .foregroundStyle(palette.tertiary)
                            }
                        }
                        Spacer()
                        Image(systemName: "chevron.right")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(palette.tertiary)
                    }

                    Text(sentence)
                        .font(TaneType.subhead)
                        .foregroundStyle(palette.secondary)

                    if let trace {
                        FocusSparklineBars(trace: trace, tint: tone)
                    }
                }
            }
            .buttonStyle(.plain)

            HStack(spacing: 10) {
                if pendingUndo {
                    TaneSoftButton("Urungkan siram", systemImage: "arrow.uturn.backward") {
                        model.undoPendingWatering()
                    }
                } else if pot.attention == .needsWater {
                    WateringButton(model: model, unitID: pot.id)
                } else {
                    TaneSoftButton("Tanya Nagi", systemImage: "bubble.left.and.bubble.right") {
                        askingUnitID = pot.id
                    }
                }
            }
        }
    }

    private func potTile(_ pot: PotItem) -> some View {
        let tone = toneColor(for: pot)
        return Button {
            TaneHaptics.tick()
            path.append(pot.id)
        } label: {
            TaneCard(padding: 15) {
                HStack {
                    Text(pot.moisture.map { String(format: "%.0f%%", $0) } ?? "—")
                        .font(TaneType.title2.monospacedDigit())
                        .foregroundStyle(palette.ink)
                    Spacer()
                    Circle()
                        .fill(tone)
                        .frame(width: 8, height: 8)
                }
                Text(pot.unit.name)
                    .font(TaneType.headline)
                    .foregroundStyle(palette.ink)
                    .lineLimit(1)
                Text(pot.statusWords)
                    .font(TaneType.caption)
                    .foregroundStyle(tone)
                    .lineLimit(1)
            }
        }
        .buttonStyle(FluidPressButtonStyle())
    }
}

/// Full-bleed Pot Detail view whose atmospheric header extends cleanly behind the Dynamic Island.
public struct PotDetailView: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.dismiss) private var dismiss
    @ObservedObject var model: TaneAppModel
    let unitID: String

    @State private var selectedSensor: SensorKind = .moisture
    @State private var showAskSheet = false
    @State private var showNoteSheet = false
    @State private var showProfileSheet = false
    @State private var weather: WeatherSnapshot?
    @State private var noteText = ""
    @State private var noteKind = "watering"
    @State private var waterML: Double?

    public init(model: TaneAppModel, unitID: String) {
        self.model = model
        self.unitID = unitID
    }

    private var unit: PlantUnit? { model.snapshot.units.first { $0.id == unitID } }
    private var overview: UnitOverview? { model.snapshot.overviews.first { $0.id == unitID } }
    private var carePlant: CarePlant? { model.snapshot.carePlants.first { $0.unitID == unitID } }
    private var history: [SensorReading] { model.histories[unitID] ?? [] }

    private var linkedCycle: Garden.Cycle? {
        guard let slot = model.snapshot.garden?.slots.first(where: { $0.unitID?.uuidString.lowercased() == unitID.lowercased() }) else {
            return nil
        }
        return model.snapshot.garden?.activeCycles.first { $0.slotID == slot.id }
    }

    private var linkedSite: Garden.Site? {
        guard let slot = model.snapshot.garden?.slots.first(where: { $0.unitID?.uuidString.lowercased() == unitID.lowercased() }) else {
            return nil
        }
        return model.snapshot.garden?.sites.first { $0.id == slot.siteID }
    }

    private var speciesID: Int {
        linkedCycle?.speciesID ?? SpeciesCatalog.ofCrop(unit?.crop ?? "").speciesID
    }

    private var plantingDay: Int? {
        linkedCycle?.daysSincePlanted() ?? (model.isDemo ? DemoCatalog.practiceDay(unitID: unitID) : nil)
    }

    private var reference: MoistureReference? {
        let species = linkedCycle.flatMap { SpeciesCatalog.byCode($0.speciesID) } ?? unit.map { SpeciesCatalog.ofCrop($0.crop) }
        return CareRules.liveReference(species: species, plant: carePlant, demo: model.isDemo)
    }

    public var body: some View {
        Group {
            if let unit {
                GeometryReader { geo in
                    let metrics = IslandMetrics(insets: geo.safeAreaInsets)
                    ScrollView(.vertical, showsIndicators: false) {
                        VStack(alignment: .leading, spacing: 18) {
                            // Atmospheric hero + real WebP PlantStageView extending smoothly behind Dynamic Island.
                            ZStack(alignment: .bottomLeading) {
                                LinearGradient(
                                    colors: [
                                        palette.tint.opacity(palette.isDark ? 0.34 : 0.24),
                                        palette.canvas,
                                    ],
                                    startPoint: .top,
                                    endPoint: .bottom
                                )

                                VStack(spacing: 12) {
                                    PlantStageView(
                                        speciesID: speciesID,
                                        day: plantingDay,
                                        weather: weather,
                                        demoWeatherCondition: model.isDemo ? DemoCatalog.practiceWeather(unitID: unitID) : nil
                                    )
                                    .padding(.top, metrics.chromeTopInset + 34)

                                    HStack(alignment: .bottom) {
                                        VStack(alignment: .leading, spacing: 5) {
                                            Text("\(unit.crop)\(plantingDay.map { " · Hari \($0)" } ?? "")")
                                                .font(TaneType.caption.weight(.semibold))
                                                .foregroundStyle(palette.tint)
                                                .padding(.horizontal, 10)
                                                .padding(.vertical, 4)
                                                .background(palette.soft, in: Capsule())
                                            Text(unit.name)
                                                .font(TaneType.largeTitle)
                                                .foregroundStyle(palette.ink)
                                            if let ref = reference {
                                                Text("Pita perawatan: \(Int(ref.low))–\(Int(ref.wet))% · \(CareRules.bandSourceLabel(carePlant?.bandSource ?? (model.isDemo ? "profile" : nil)))")
                                                    .font(TaneType.footnote)
                                                    .foregroundStyle(palette.secondary)
                                            }
                                        }
                                        Spacer()
                                        NagiView(face: .happy, lookX: -0.4, interactive: true, onDoubleTap: { showAskSheet = true })
                                            .frame(width: 68)
                                    }
                                    .padding(.horizontal, 20)
                                    .padding(.bottom, 14)
                                }
                            }

                            VStack(alignment: .leading, spacing: 16) {
                                // Live sensor metric grid.
                                HStack(spacing: 10) {
                                    sensorStatCard(.moisture, reading: overview?.reading(for: .moisture))
                                    sensorStatCard(.temperature, reading: overview?.reading(for: .temperature))
                                    sensorStatCard(.ph, reading: overview?.reading(for: .ph))
                                }

                                // Probe error hints if any sensor failed.
                                ForEach(overview?.readings.filter { $0.quality == "error" } ?? []) { errReading in
                                    if let hint = CareRules.probeErrorHint(errReading.error) {
                                        TaneCard(padding: 14) {
                                            HStack(spacing: 10) {
                                                Image(systemName: "wrench.and.screwdriver.fill")
                                                    .foregroundStyle(palette.warn)
                                                Text(hint)
                                                    .font(TaneType.footnote)
                                                    .foregroundStyle(palette.ink)
                                            }
                                        }
                                    }
                                }

                                // Interactive scrubbable chart.
                                TaneCard {
                                    Picker("Sensor", selection: $selectedSensor) {
                                        ForEach(SensorKind.allCases, id: \.self) { kind in
                                            Text(kind.label).tag(kind)
                                        }
                                    }
                                    .pickerStyle(.segmented)
                                    .onChange(of: selectedSensor) { _ in TaneHaptics.tick() }

                                    SensorChartView(readings: history, sensor: selectedSensor, reference: reference)
                                }

                                // Actions.
                                HStack(spacing: 10) {
                                    WateringButton(model: model, unitID: unitID)
                                    TaneSoftButton("Tanya Nagi", systemImage: "bubble.left.and.bubble.right") {
                                        showAskSheet = true
                                    }
                                }

                                TaneCard(padding: 14) {
                                    Button {
                                        showNoteSheet = true
                                    } label: {
                                        actionRow(title: "Catat perawatan & pupuk", subtitle: "Simpan ke jurnal 31 hari pot ini", icon: "note.text.badge.plus")
                                    }
                                    .buttonStyle(.plain)

                                    if let cycle = linkedCycle {
                                        Divider().overlay(palette.separator)

                                        NavigationLink {
                                            GardenPlantView(model: model, cycle: cycle)
                                        } label: {
                                            actionRow(title: "Siklus, panen & komunitas", subtitle: "\(cycle.tag) · Hari \(cycle.daysSincePlanted())", icon: "leaf.arrow.triangle.circlepath")
                                        }
                                        .buttonStyle(.plain)
                                    }

                                    Divider().overlay(palette.separator)

                                    Button {
                                        showProfileSheet = true
                                    } label: {
                                        actionRow(title: "Profil agronomi", subtitle: unit.crop, icon: "doc.text.magnifyingglass")
                                    }
                                    .buttonStyle(.plain)

                                    Divider().overlay(palette.separator)

                                    Button {
                                        Task {
                                            if let summary = DynamicIslandSummary.project(from: model.snapshot, selectedUnitID: unitID) {
                                                await model.liveActivity.startOrUpdate(summary: summary)
                                            }
                                        }
                                    } label: {
                                        actionRow(
                                            title: "Pantau di Dynamic Island",
                                            subtitle: model.liveActivity.activePotID == unitID ? "Aktif memantau pot ini" : "Tampilkan status live di Dynamic Island & Lock Screen",
                                            icon: "capsule.portrait.tophalf.filled"
                                        )
                                    }
                                    .buttonStyle(.plain)
                                }

                                // Battery & health summary.
                                if let bat = overview?.battery {
                                    TaneCard(padding: 14) {
                                        HStack {
                                            Label(String(format: "Baterai %.2f V", bat.volts), systemImage: bat.volts < 3.4 ? "battery.25" : "battery.75")
                                                .font(TaneType.subhead.weight(.medium))
                                                .foregroundStyle(bat.volts < 3.4 ? palette.warn : palette.ink)
                                            Spacer()
                                            Text(bat.at.formatted(date: .omitted, time: .shortened))
                                                .font(TaneType.caption)
                                                .foregroundStyle(palette.secondary)
                                        }
                                    }
                                }
                            }
                            .padding(.horizontal, 18)
                            .padding(.bottom, 100)
                        }
                    }
                    .ignoresSafeArea(edges: .top)
                    .background(palette.canvas.ignoresSafeArea())
                }
            } else {
                VStack(spacing: 14) {
                    Text("Unit tidak ditemukan")
                        .font(TaneType.title2)
                        .foregroundStyle(palette.ink)
                    TaneSoftButton("Kembali") { dismiss() }
                        .frame(maxWidth: 180)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(palette.canvas.ignoresSafeArea())
            }
        }
        .navigationBarTitleDisplayMode(.inline)
        .task {
            await model.loadUnitDetails(unitID: unitID)
            if let lat = linkedSite?.latitude, let lon = linkedSite?.longitude {
                weather = await model.loadWeather(latitude: lat, longitude: lon)
            }
        }
        .sheet(isPresented: $showAskSheet) {
            AskMascotSheet(model: model, unitID: unitID, mascotName: "Nagi")
                .presentationDetents([.medium, .large])
                .presentationDragIndicator(.visible)
        }
        .sheet(isPresented: $showNoteSheet) {
            NavigationStack {
                Form {
                    Picker("Jenis kegiatan", selection: $noteKind) {
                        Text("Siram").tag("watering")
                        Text("Pupuk").tag("fertilizing")
                        Text("Pangkas").tag("pruning")
                        Text("Pengamatan").tag("observation")
                    }
                    if noteKind == "watering" {
                        TextField("Jumlah air (mL)", value: $waterML, format: .number).keyboardType(.decimalPad)
                    }
                    if let message = model.errorMessage { Text(message) }
                    TextField("Catatan singkat (opsional)", text: $noteText, axis: .vertical)
                        .lineLimit(3...6)
                }
                .navigationTitle("Catat perawatan")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) { Button("Batal") { showNoteSheet = false } }
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Simpan") {
                            Task {
                                guard await model.appendCareNote(unitID: unitID, kind: noteKind, note: noteText, amountML: noteKind == "watering" ? waterML : nil) else { return }
                                waterML = nil
                                noteText = ""
                                showNoteSheet = false
                            }
                        }
                    }
                }
            }
            .presentationDetents([.medium])
            .presentationDragIndicator(.visible)
        }
        .sheet(isPresented: $showProfileSheet) {
            if let unit {
                ProfileAssignSheet(model: model, unit: unit)
                    .presentationDetents([.large])
                    .presentationDragIndicator(.visible)
            }
        }
    }

    private func sensorStatCard(_ sensor: SensorKind, reading: SensorReading?) -> some View {
        let valueText: String
        if let v = reading?.value, reading?.quality == "ok" {
            valueText = String(format: sensor == .ph ? "%.1f" : "%.0f", v)
        } else {
            valueText = "—"
        }
        return VStack(alignment: .leading, spacing: 4) {
            Text(sensor.label)
                .font(TaneType.caption)
                .foregroundStyle(palette.secondary)
                .lineLimit(1)
            HStack(alignment: .firstTextBaseline, spacing: 2) {
                Text(valueText)
                    .font(TaneType.title2.monospacedDigit())
                    .foregroundStyle(palette.ink)
                Text(sensor.unit)
                    .font(TaneType.caption)
                    .foregroundStyle(palette.tertiary)
            }
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.cell, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(palette.separator.opacity(0.5), lineWidth: 0.75))
    }

    private func actionRow(title: String, subtitle: String, icon: String) -> some View {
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
            Image(systemName: "chevron.right")
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(palette.tertiary)
        }
        .padding(.vertical, 4)
    }
}

struct WateringButton: View {
    @ObservedObject var model: TaneAppModel
    let unitID: String
    var rise: WateringRise? = nil
    @State private var showingAmount = false
    @State private var volume: Double?

    var body: some View {
        Group {
            if model.pendingUndoUnitID == unitID && rise == nil {
                TaneSoftButton("Urungkan siram", systemImage: "arrow.uturn.backward") { model.undoPendingWatering() }
            } else if rise != nil {
                Button("Catat siram") { showingAmount = true }
            } else {
                TanePrimaryButton("Sudah disiram", systemImage: "drop.fill") { showingAmount = true }
            }
        }
        .alert("Jumlah air yang diberikan", isPresented: $showingAmount) {
            TextField("Jumlah air (mL)", value: $volume, format: .number).keyboardType(.decimalPad)
            Button("Batal", role: .cancel) {}
            Button("Catat") {
                guard let ml = volume else { return }
                if let rise {
                    Task {
                        if await model.appendCareNote(unitID: unitID, kind: "watering", note: "Terkonfirmasi dari kenaikan sensor",
                                                      amountML: ml, observedAt: rise.to) {
                            model.risesByUnit[unitID]?.removeAll { $0.id == rise.id }
                        }
                    }
                } else { model.recordWateringWithUndo(unitID: unitID, amountML: ml) }
                volume = nil
            }.disabled(volume.map { $0 > 0 && $0 <= 100000 } != true)
        }
    }
}
