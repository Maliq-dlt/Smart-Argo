import SwiftUI
import TaneCore

/// Keep each visited stack and its scroll position. Selection swaps two opaque
/// surfaces in one transaction; only the small indicator moves, never the page.
struct TaneTabShell: View {
    @ObservedObject var model: TaneAppModel
    @Environment(\.tanePalette) private var palette
    @Environment(\.taneStill) private var still
    @Environment(\.accessibilityReduceTransparency) private var opaque
    @Environment(\.dynamicTypeSize) private var textSize
    @AppStorage("tane.island") private var islandOn = true
    @State private var islandTaps = 0
    @StateObject private var ripple = PageRipple()
    @State private var screen = CGSize(width: 390, height: 844)
    @State private var lastTap = CGPoint.zero
    @State private var visited: Set<TaneTab> = [.today]
    @State private var showAsk = false
    @State private var adding = false
    @State private var destination: AddDestination = .site
    private enum AddDestination { case site, setup, products }

    var body: some View {
        let showIsland = islandOn && !model.snapshot.units.isEmpty
        let showNagi = model.selectedTab != .account && !model.snapshot.units.isEmpty
        ZStack {
            panel(.today) { HomeView(model: model) }
            panel(.activity) { ActivityView(model: model) }
            panel(.account) { AccountView(model: model) }
            FloatingNagiPerch(
                face: model.islandSummary?.tone == .dry || model.islandSummary?.tone == .hot ? .worried : .neutral,
                bubbleText: model.nagiBubble,
                onTap: { model.nagiSayQuickStatus() },
                onAsk: { showAsk = true }
            )
            .opacity(showNagi ? 1 : 0)
            .allowsHitTesting(showNagi)
            .accessibilityHidden(!showNagi)
        }
        // Reserve the tap row inside the safe area, clear of the camera and each stack's navigation buttons.
        .padding(.top, showIsland ? TaneIslandFrame.targetHeight : 0)
        // The island's ripple runs through the screens under it (iOS 17+), never through the island itself.
        .pageRipple(ripple)
        .background(GeometryReader { proxy in Color.clear.onAppear { screen = proxy.size }.onChange(of: proxy.size) { screen = $0 } })
        // A tap on the screen folds the island's list or closes it, and still does what it was meant to do. Where it
        // landed is where a watering note's ring sets out from.
        .simultaneousGesture(SpatialTapGesture().onEnded { tap in islandTaps += 1; lastTap = tap.location })
        // A watering note saved sends one ring across the screen from the button that saved it, heard as it leaves.
        .onChange(of: model.pendingUndoUnitID) { unit in
            guard unit != nil else { return }
            let sweeps = !still && ripple.supported
            if sweeps { ripple.sweep(at: lastTap, size: screen, color: palette.tint) }
            Task {
                if sweeps { try? await Task.sleep(nanoseconds: UInt64(PageRipple.lean * 1_000_000_000)) }
                TaneSounds.play(.watered)
            }
        }
        .overlay(alignment: .top) {
            if showIsland {
                GeometryReader { proxy in
                    TimelineView(.everyMinute) { context in
                        NotchIsland(items: model.islandNews(now: context.date), held: model.islandHeld(now: context.date),
                                    width: proxy.size.width, outsideTaps: islandTaps, ripple: ripple, onOpen: model.openPotFromIsland)
                    }
                }
                .transition(.opacity)
            }
        }
        .animation(still ? nil : .easeOut(duration: 0.24), value: islandOn)
        .safeAreaInset(edge: .bottom, spacing: 0) { dock }
        .taneSurfaceHost()
        .onChange(of: model.selectedTab) { tab in
            visited.insert(tab)
            model.nagiBubble = nil
        }
        .sheet(isPresented: $showAsk) {
            if let id = model.mascotUnitID {
                AskMascotSheet(model: model, unitID: id, mascotName: "Nagi")
            }
        }
        .sheet(isPresented: $adding) {
            // Replace the contents inside a single presentation, not dismiss + present.
            switch destination {
            case .site: AddSiteSheet(model: model)
            case .setup: DeviceSetupSheet()
            case .products:
                NavigationStack {
                    ProductsManageView(model: model)
                        .toolbar {
                            ToolbarItem(placement: .cancellationAction) { Button("Tutup") { adding = false } }
                        }
                }
            }
        }
    }

    @ViewBuilder private func panel<Content: View>(_ tab: TaneTab, @ViewBuilder content: () -> Content) -> some View {
        let active = model.selectedTab == tab
        if active || visited.contains(tab) {
            content()
                // Leave the resting mascot its own strip when Dynamic Type uses accessibility sizes.
                .padding(.bottom, textSize.isAccessibilitySize && tab != .account && !model.snapshot.units.isEmpty ? 68 : 0)
                .environment(\.taneStill, still || !active)
                .opacity(active ? 1 : 0)
                .allowsHitTesting(active)
                .accessibilityHidden(!active)
                .animation(nil, value: active)
                .transition(.identity)
        }
    }

    private var dock: some View {
        TaneGlassGroup(spacing: 10) {
        HStack(spacing: 10) {
            HStack(spacing: 0) {
                ForEach(TaneTab.allCases) { tab in
                    let selected = model.selectedTab == tab
                    Button {
                        guard !selected else { return }
                        TaneHaptics.tick()
                        model.selectedTab = tab
                    } label: {
                        VStack(spacing: 3) {
                            Image(systemName: tab.symbol).font(.system(size: 20, weight: .medium))
                            if !textSize.isAccessibilitySize {
                                Text(tab.title).font(TaneType.caption).lineLimit(1).minimumScaleFactor(0.78)
                            }
                        }
                        .foregroundStyle(selected ? palette.onSoft : palette.secondary)
                        .frame(maxWidth: .infinity, minHeight: 50)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(FluidPressButtonStyle())
                    .accessibilityLabel(tab.title)
                    .accessibilityAddTraits(selected ? .isSelected : [])
                    .accessibilityIdentifier("tab.\(tab.rawValue)")
                }
            }
            .background {
                GeometryReader { frame in
                    let width = frame.size.width / CGFloat(TaneTab.allCases.count)
                    let index = TaneTab.allCases.firstIndex(of: model.selectedTab) ?? 0
                    Capsule().fill(palette.soft)
                        .overlay(Capsule().strokeBorder(palette.barEdge, lineWidth: 0.8))
                        .frame(width: width)
                        .offset(x: CGFloat(index) * width)
                        .animation(TaneMotion.element(reduced: still), value: index)
                }
            }
            .padding(4)
            .taneGlass(in: Capsule(), opaque: opaque, solid: palette.cell, edge: palette.barEdge)
            if !model.isDemo {
                TaneSurfaceButton(trailing: true, height: 170, opening: .grow) {
                    Image(systemName: "plus").font(.title2.weight(.medium))
                        .foregroundStyle(palette.tint).frame(width: 54, height: 54)
                        .taneGlass(in: Circle(), opaque: opaque, solid: palette.cell, edge: palette.barEdge)
                } content: { dismiss in
                    VStack(spacing: 0) {
                        TaneChoice(title: "Siapkan pot", symbol: "leaf") {
                            dismiss()
                            destination = .site
                            adding = true
                        }
                        TaneChoice(title: "Siapkan alat sensor", symbol: "sensor.tag.radiowaves.forward.fill") {
                            dismiss()
                            destination = .setup
                            adding = true
                        }
                        TaneChoice(title: "Pasang perangkat", symbol: "qrcode.viewfinder") {
                            dismiss()
                            destination = .products
                            adding = true
                        }
                    }
                }
                .disabled(model.busy)
                .accessibilityLabel("Tambah ke kebun")
            }
        }
        }
        .frame(maxWidth: 440)
        .padding(.horizontal, 16).padding(.vertical, 8)
        .shadow(color: palette.shadow, radius: 12, y: 4)
    }
}
