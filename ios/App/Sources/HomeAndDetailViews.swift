import SwiftUI
import TaneCore

private struct FocusPlant: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.taneStill) private var still
    let speciesID: Int
    let day: Int?
    let moisture: Double?
    let pending: Bool
    @State private var drop = 1.0

    var body: some View {
        ZStack {
            if let moisture {
                PotWater(moisture: moisture, color: palette.water, time: drop)
            }
            if let name = PlantStageAsset.resourceName(speciesID: speciesID, day: day),
               let plant = PlantStageAsset.loadUIImage(named: name) {
                Image(uiImage: plant).resizable().scaledToFit()
            } else {
                VectorPlantFallback(speciesID: speciesID).scaleEffect(0.56)
            }
        }
        .frame(width: 100, height: 100)
        .accessibilityHidden(true)
        .onChange(of: pending) { saved in
            TaneMotion.instant { drop = saved && !still ? 0 : 1 }
        }
        .onChange(of: still) { if $0 { TaneMotion.instant { drop = 1 } } }
        .task(id: drop == 0) {
            guard drop == 0, pending, !still else { return }
            withAnimation(.linear(duration: 1.16)) { drop = 1 }
        }
    }
}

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
        let siteID: UUID?
        let speciesID: Int

        let checkAdvice: String?
        let awaitingReading: Bool

        var carePriority: (Int, Double) {
            switch attention {
            case .needsWater: return (checkAdvice == nil ? 0 : 1, (moisture ?? 100) - (reference?.low ?? 0))
            case .fine: return (wet ? 2 : 5, 0)
            case .stale: return (3, 0)
            case .learning: return (4, 0)
            }
        }

        var statusWords: String { awaitingReading ? "Siram dicatat" : checkAdvice != nil ? "Perlu dicek" : CareRules.statusWords(attention, wet: wet) }
    }

    private var pots: [PotItem] {
        let now = Date()
        let demo = model.isDemo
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
            let ref = CareRules.liveReference(species: species, plant: care, demo: demo)
            func currentValue(_ sensor: SensorKind) -> Double? {
                guard let reading = ov?.reading(for: sensor), reading.synced, reading.quality == "ok",
                      let value = reading.value, sensor.validRange.contains(value),
                      demo || CareRules.isFresh(reading.at, now: now) else { return nil }
                return value
            }
            let moisture = currentValue(.moisture)
            let ready = moisture != nil
            let word = CareRules.moistureWord(moisture, reference: ref)
            let careState = care.map { CareRules.effectiveCareState($0, now: now) }
            let attention = CareRules.attentionOf(careState: careState, word: word, ready: ready)
            let wet = careState == "above" || word?.tone == .wet
            let day = cycle?.daysSincePlanted() ?? (demo ? DemoCatalog.practiceDay(unitID: unit.id) : nil)
            let siteName = slot.flatMap { sitesByID[$0.siteID] }

            return PotItem(
                id: unit.id,
                unit: unit,
                overview: ov,
                care: care,
                reference: ref,
                attention: attention,
                wet: wet,
                moisture: moisture,
                temperature: currentValue(.temperature),
                day: day,
                siteName: siteName,
                siteID: slot?.siteID,
                speciesID: species.speciesID,
                checkAdvice: attention == .needsWater && ["PERIKSA_SIRAMAN", "PERIKSA_SENSOR", "PERIKSA_DRAINASE", "PULIHKAN_DATA"].contains(model.snapshot.demoDecisions[unit.id] ?? "")
                    ? model.snapshot.demoAdvice[unit.id]?.action : nil,
                awaitingReading: attention == .needsWater && IslandFeed.waitsForReading(
                    overview: ov, unitID: unit.id, journal: model.journalByUnit[unit.id] ?? [],
                    pending: model.pendingUndoUnitID.map { ($0, now) }, now: now)
            )
        }
    }

    private var unlinkedCycles: [Garden.Cycle] {
        guard let garden = model.snapshot.garden else { return [] }
        let units = Set(model.snapshot.units.map { $0.id.lowercased() })
        let linked = Set(garden.slots.compactMap { slot -> UUID? in
            guard let id = slot.unitID, units.contains(id.uuidString.lowercased()) else { return nil }
            return slot.id
        })
        return garden.activeCycles.filter { !linked.contains($0.slotID) }
    }

    private struct PotGroup: Identifiable {
        let id: UUID?
        let title: String
        let items: [PotItem]
    }

    private func groups(excluding focus: PotItem?) -> [PotGroup] {
        let rest = pots.filter { $0.id != focus?.id }.sorted { $0.carePriority < $1.carePriority }
        let sites = model.snapshot.garden?.sites ?? []
        var groups = sites.map { site in
            PotGroup(id: site.id, title: site.name, items: rest.filter { $0.siteID == site.id })
        }
        let mine = rest.filter { pot in !sites.contains { $0.id == pot.siteID } }
        groups.append(PotGroup(id: nil, title: "Pot saya", items: mine))
        return groups.filter { !$0.items.isEmpty }
    }

    private var currentCareStreak: Int {
        let calendar = Calendar.current
        let days = Set(model.summaryJournal.values.flatMap { $0 }.map { calendar.startOfDay(for: $0.observedAt) })
        var cursor = calendar.startOfDay(for: Date())
        if !days.contains(cursor) {
            guard let yesterday = calendar.date(byAdding: .day, value: -1, to: cursor) else { return 0 }
            cursor = yesterday
        }
        var count = 0
        while days.contains(cursor) {
            count += 1
            guard let previous = calendar.date(byAdding: .day, value: -1, to: cursor) else { break }
            cursor = previous
        }
        return count
    }

    private var focusPot: PotItem? {
        if let first = pots.min(by: { $0.carePriority < $1.carePriority }), first.wet || first.attention != .fine {
            return first
        }
        return CareRules.pickFocus(items: pots, attention: \.attention, lastOpenedID: model.selectedUnitID, id: \.id)
    }

    private var bareProducts: [Product] {
        let usedProducts = Set(model.snapshot.units.map(\.productID))
        return model.snapshot.products.filter { !usedProducts.contains($0.id) }
    }

    private func toneColor(for pot: PotItem) -> Color {
        // "Siram dicatat" is a confirmation, not a dry warning.
        if pot.awaitingReading { return palette.okInk }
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
                                RewardsWalletView(model: model).navigationBarHidden(false)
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

                if let message = model.noticeMessage, !model.isDemo {
                    Text(message).font(TaneType.footnote).foregroundStyle(palette.secondary)
                }

                let streak = currentCareStreak
                if streak > 0 {
                    Label("\(streak) hari merawat berturut-turut", systemImage: "leaf")
                        .font(TaneType.footnote)
                }
                // Focus Pot hero card.
                if let focus {
                    focusCard(focus, allFine: pots.allSatisfy { $0.attention == .fine && !$0.wet })
                } else if model.busy {
                    TaneCard { Text("Memuat kondisi kebun…").foregroundStyle(palette.ink) }
                } else if unlinkedCycles.isEmpty {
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

                ForEach(groups(excluding: focus)) { group in
                    TaneSectionTitle(group.title)
                    let columns = dynamicTypeSize.isAccessibilitySize ? 1 : 2
                    LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 12), count: columns), spacing: 12) {
                        ForEach(group.items) { pot in potTile(pot) }
                    }
                }
                if !unlinkedCycles.isEmpty {
                    TaneSectionTitle("Tanaman tanpa sensor")
                    ForEach(unlinkedCycles) { cycle in
                        NavigationLink {
                            GardenPlantView(model: model, cycle: cycle).navigationBarHidden(false)
                        } label: {
                            TaneCard(padding: 15) {
                                Text(cycle.nickname.isEmpty ? cycle.cropName : cycle.nickname)
                                    .font(TaneType.headline).foregroundStyle(palette.ink)
                                Text("\(cycle.tag) · Hari \(cycle.daysSincePlanted()) · Lihat siklus")
                                    .font(TaneType.footnote).foregroundStyle(palette.secondary)
                            }
                        }.buttonStyle(FluidPressButtonStyle())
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
            .navigationBarHidden(true)
            .navigationDestination(for: String.self) { unitID in
                PotDetailView(model: model, unitID: unitID).navigationBarHidden(false)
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

    private func focusCard(_ pot: PotItem, allFine: Bool) -> some View {
        let tone = toneColor(for: pot)
        let history = model.histories[pot.id] ?? []
        let trace = CareRules.dayTrace(readings: history)
        let pendingUndo = model.pendingUndoUnitID == pot.id
        let sentence = pot.awaitingReading ? "Tunggu bacaan berikutnya."
            : pot.checkAdvice ?? CareRules.statusSentence(pot.attention, wet: pot.wet, allFine: allFine, since: pot.overview?.at?.formatted(date: .omitted, time: .shortened))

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

                    let metrics = dynamicTypeSize >= .xxxLarge
                        ? AnyLayout(VStackLayout(alignment: .leading, spacing: 8))
                        : AnyLayout(HStackLayout(spacing: 8))
                    metrics {
                        HStack(alignment: .firstTextBaseline, spacing: 2) {
                            TaneReading(text: pot.moisture.map { String(format: "%.0f", $0) } ?? "—")
                                .font(TaneType.figure)
                                .foregroundStyle(palette.ink)
                            if pot.moisture != nil {
                                Text("%")
                                    .font(TaneType.title3)
                                    .foregroundStyle(palette.secondary)
                            }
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
                        FocusPlant(speciesID: pot.speciesID, day: pot.day, moisture: pot.moisture, pending: pendingUndo)
                            .id(pot.id)
                        Image(systemName: "chevron.right")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(palette.tertiary)
                    }

                    Text(model.isDemo ? "Data latihan" : pot.overview?.at.map {
                        "Diukur \($0.formatted(date: .abbreviated, time: .shortened))"
                    } ?? "Menunggu kabar pertama")
                    .font(TaneType.caption).foregroundStyle(palette.secondary)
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
                } else if pot.attention == .needsWater && pot.checkAdvice == nil && !pot.awaitingReading {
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
    @Environment(\.dynamicTypeSize) private var textSize

    @State private var selectedSensor: SensorKind = .moisture
    @State private var showAskSheet = false
    @State private var showNoteSheet = false
    @State private var showProfileSheet = false
    @State private var weather: WeatherSnapshot?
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
                                    .padding(.top, metrics.chromeTopInset)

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
                                detailSummary
                                TaneSectionTitle("Kondisi")
                                let layout = textSize >= .xxxLarge || geo.size.width < 390
                                    ? AnyLayout(VStackLayout(spacing: 10)) : AnyLayout(HStackLayout(spacing: 10))
                                layout {
                                    ForEach(SensorKind.allCases, id: \.self) { kind in
                                        Button { selectedSensor = kind } label: {
                                            sensorStatCard(kind, reading: overview?.reading(for: kind))
                                        }.buttonStyle(FluidPressButtonStyle())
                                        .accessibilityHint("Tampilkan di grafik")
                                    }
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

                                SoilHistoryControl(readings: history, demo: model.isDemo)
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

                                    PlantMonitorControl(model: model, unitID: unitID)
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
        .onAppear { model.selectedUnitID = unitID }
        .task(id: unitID) {
            await model.loadUnitDetails(unitID: unitID)
            guard !Task.isCancelled else { return }
        }
        .task(id: linkedSite) {
            weather = nil
            guard let location = linkedSite?.weatherLocation else { return }
            let result = await model.loadWeather(latitude: location.latitude, longitude: location.longitude)
            guard !Task.isCancelled else { return }
            weather = result
        }
        .sheet(isPresented: $showAskSheet) {
            AskMascotSheet(model: model, unitID: unitID, mascotName: "Nagi")
                .presentationDetents([.medium, .large])
                .presentationDragIndicator(.visible)
        }
        .sheet(isPresented: $showNoteSheet) {
            CareEntrySheet(model: model, unitID: unitID)
        }
        .sheet(isPresented: $showProfileSheet) {
            if let unit {
                ProfileAssignSheet(model: model, unit: unit)
                    .presentationDetents([.large])
                    .presentationDragIndicator(.visible)
            }
        }
    }

    @ViewBuilder private var detailSummary: some View {
        let entries = model.journalByUnit[unitID] ?? []
        if let species = SpeciesCatalog.byCode(speciesID), !species.curated {
            LearningPanel(model: model, unitID: unitID, species: species.name)
        }
        let highlights = HighlightsEngine.highlights(readings: history, journal: entries, reference: reference)
        if !highlights.isEmpty {
            TaneSectionTitle("Sorotan")
            TaneCard {
                ForEach(highlights, id: \.self) { line in
                    Text(line).font(TaneType.subhead).foregroundStyle(palette.ink)
                }
            }
        }
        if let rise = model.risesByUnit[unitID]?.first {
            TaneCard {
                Text("Ada kenaikan kelembapan pada \(rise.to.formatted(date: .abbreviated, time: .shortened)). Anda menyiram?")
                HStack(spacing: 18) {
                    WateringButton(model: model, unitID: unitID, rise: rise)
                    Button("Abaikan") { Task { await model.dismissRise(unitID: unitID, rise: rise) } }
                }
            }
        }
        if let health = model.healthByUnit[unitID] {
            TaneSectionTitle("Perangkat")
            TaneCard {
                LabeledContent("Perkiraan daya", value: health.daysLeft.map { String(format: "%.1f hari", $0) } ?? "Belum cukup data")
                LabeledContent("Jeda kiriman", value: "\(health.gaps) dalam 7 hari")
                LabeledContent("Kalibrasi kelembapan", value: health.moistureCalibratedAt?.formatted(date: .abbreviated, time: .omitted) ?? "Belum dikalibrasi")
                LabeledContent("Kalibrasi pH", value: health.phCalibratedAt?.formatted(date: .abbreviated, time: .omitted) ?? "Belum dikalibrasi")
            }.font(TaneType.subhead)
        }
        if let message = model.errorMessage { Text(message).foregroundStyle(palette.warn) }
    }

    private func sensorStatCard(_ sensor: SensorKind, reading: SensorReading?) -> some View {
        let valueText: String
        if let reading, let v = reading.value, reading.quality == "ok", reading.synced,
           sensor.validRange.contains(v), model.isDemo || CareRules.isFresh(reading.at) {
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
                TaneReading(text: valueText)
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

/// Only the pending note can be undone. Do not replay the pulse when reading an older journal entry.
private nonisolated struct WateringReceipt: View, Animatable {
    var progress: Double
    let palette: TanePalette
    let undo: @MainActor () -> Void

    var animatableData: Double {
        get { progress }
        set { progress = newValue }
    }

    var body: some View {
        let title = "Siram dicatat"
        VStack(alignment: .leading, spacing: 0) {
            Label {
                ViewThatFits(in: .horizontal) {
                    HStack(spacing: 0) {
                        ForEach(Array(title.enumerated()), id: \.offset) { index, character in
                            Text(String(character))
                                .opacity(min(1, max(0, (progress - Double(index) * 0.045) * 4)))
                        }
                    }.fixedSize(horizontal: true, vertical: false)
                    Text(title)
                }
                .font(TaneType.headline)
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(Text(title))
            } icon: {
                Image(systemName: "checkmark.circle.fill").foregroundStyle(palette.tint)
            }
            Button("Urungkan", action: undo).frame(minHeight: 44)
                .accessibilityLabel("Urungkan siram")
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.soft, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        .scaleEffect(CGFloat(1 + 0.02 * sin(.pi * progress)))
    }
}

struct WateringButton: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.taneStill) private var still
    @State private var receipt = 1.0
    @ObservedObject var model: TaneAppModel
    let unitID: String
    var rise: WateringRise? = nil
    @State private var showingAmount = false
    @State private var volume: Double?

    var body: some View {
        Group {
            if model.pendingUndoUnitID == unitID && rise == nil {
                WateringReceipt(progress: still ? 1 : receipt, palette: palette) { model.undoPendingWatering() }
            } else if rise != nil {
                Button("Catat siram") { showingAmount = true }
            } else if IslandFeed.waitsForReading(overview: model.snapshot.overviews.first { $0.id == unitID },
                                                   unitID: unitID, journal: model.journalByUnit[unitID] ?? []) {
                Text("Siram dicatat. Tunggu bacaan berikutnya.")
                    .font(TaneType.subhead)
            } else {
                TanePrimaryButton("Sudah disiram", systemImage: "drop.fill") { showingAmount = true }
            }
        }
        .onChange(of: model.pendingUndoUnitID) { pending in
            guard pending == unitID, rise == nil, !still else {
                TaneMotion.instant { receipt = 1 }
                return
            }
            TaneMotion.instant { receipt = 0 }
        }
        .task(id: receipt == 0) {
            guard receipt == 0 else { return }
            withAnimation(still ? nil : .linear(duration: 0.6)) { receipt = 1 }
        }
        .sheet(isPresented: $showingAmount) {
            NavigationStack {
                Form {
                    Section("Jumlah air (mL)") {
                        WaterVolumeRuler(amount: $volume)
                        TextField("Jumlah air (mL)", value: $volume, format: .number).keyboardType(.decimalPad)
                    }
                }
                .navigationTitle("Catat siram")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("Batal") { showingAmount = false }
                    }
                    ToolbarItem(placement: .confirmationAction) {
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
                            showingAmount = false
                        }.disabled(volume.map { $0 > 0 && $0 <= 100000 } != true)
                    }
                }
            }
            .presentationDetents([.medium, .large])
        }
    }
}

private struct SoilHistoryControl: View {
    let readings: [SensorReading]
    let demo: Bool
    @State private var stepsBack = 0.0

    var body: some View {
        let end = demo ? readings.map(\.at).max() ?? Date() : Date()
        let points = readings.filter { $0.sensor == .moisture && $0.synced && $0.quality == "ok" && ($0.value.map { SensorKind.moisture.validRange.contains($0) } ?? false)
            && $0.at <= end && $0.at >= end.addingTimeInterval(-86400) }.sorted { $0.at < $1.at }
        if points.count > 1 {
            let last = points.count - 1
            let index = max(0, last - Int(stepsBack))
            let point = points[index]
            TaneCard {
                VStack(alignment: .leading) {
                    Text("Telusuri kelembapan 24 jam").font(.headline)
                    Text(point.at.formatted(date: .abbreviated, time: .shortened) + " · " + String(format: "%.0f%%", point.value ?? 0))
                    Slider(value: Binding(get: { Double(index) }, set: { stepsBack = Double(last) - $0 }), in: 0...Double(last), step: 1)
                        .accessibilityLabel("Waktu bacaan kelembapan")
                        .accessibilityValue(point.at.formatted(date: .abbreviated, time: .shortened))
                }
            }
        }
    }
}
