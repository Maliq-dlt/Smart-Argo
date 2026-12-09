import SwiftUI
import TaneCore

@main
public struct TaneApp: App {
    @StateObject private var model = TaneAppModel()
    @AppStorage("tane.appearance") private var appearanceRaw: String = TaneAppearance.auto.rawValue
    @Environment(\.scenePhase) private var scenePhase

    public init() {
        TaneType.registerBundledFonts()
    }

    private var appearance: TaneAppearance {
        TaneAppearance(rawValue: appearanceRaw) ?? .auto
    }

    public var body: some Scene {
        WindowGroup {
            TaneRootView(model: model, scenePhase: scenePhase)
                .preferredColorScheme(appearance.preferredColorScheme)
                .onOpenURL { url in
                    model.handleDeepLink(url)
                }
        }
    }
}

private struct TaneRootView: View {
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @ObservedObject var model: TaneAppModel
    let scenePhase: ScenePhase

    @State private var showAskFromPerch = false
    @State private var appearanceVeilColor: Color?
    @State private var appearanceVeilOpacity: Double = 0
    @State private var lastScheme: ColorScheme?

    private var palette: TanePalette {
        TanePalette.forScheme(colorScheme)
    }

    private var isSensitiveScreen: Bool {
        model.hasSensitiveSecretVisible
    }

    var body: some View {
        ZStack {
            Group {
                switch model.route {
                case .welcome:
                    WelcomeScreen(model: model)
                case .mfa:
                    MFAChallengeView(model: model)
                case .intro:
                    IntroductionView(displayName: model.displayName) {
                        model.finishIntroduction()
                    }
                case .deletionPending(let deletion):
                    DeletionPendingView(model: model, deletion: deletion)
                case .main:
                    mainTabShell
                }
            }
            .transition(.opacity)
            .animation(model.loginPlaySet != nil ? nil : .easeOut(duration: reduceMotion ? 0.14 : 0.24), value: model.route)

            // Opsi 3: Login -> Dashboard frosted morning fog curtain + 8 randomized Nagi & Ritsu mini-gameplays.
            if let playSet = model.loginPlaySet {
                LoginGardenCurtainView(playSet: playSet, firstName: model.displayName, isDemo: model.isDemo) {
                    model.loginPlaySet = nil
                }
                .zIndex(20)
            }

            // Opsi 1: App launch curtain ("Tunas & Tirai") lifting cleanly once session check completes.
            if model.showLaunchCurtain {
                AppLaunchCurtainView(ready: model.launchReady) {
                    model.showLaunchCurtain = false
                }
                .zIndex(30)
            }

            // Smooth Dark <-> Light crossfade veil so appearance toggles dissolve softly without a harsh 1-frame flash.
            if let veil = appearanceVeilColor {
                veil
                    .opacity(appearanceVeilOpacity)
                    .ignoresSafeArea()
                    .allowsHitTesting(false)
                    .zIndex(35)
            }

            // Privacy blur shield when app moves to switcher on sensitive MFA screens (matches Android FLAG_SECURE).
            if isSensitiveScreen && scenePhase != .active {
                Rectangle()
                    .fill(.ultraThinMaterial)
                    .ignoresSafeArea()
                    .zIndex(40)
            }
        }
        .environment(\.tanePalette, palette)
        .tint(palette.tint)
        .onAppear { lastScheme = colorScheme }
        .onChange(of: colorScheme) { newScheme in
            defer { lastScheme = newScheme }
            guard let prev = lastScheme, prev != newScheme, !reduceMotion else { return }
            appearanceVeilColor = TanePalette.forScheme(prev).canvas
            appearanceVeilOpacity = 0.85
            withAnimation(.timingCurve(0.22, 1.0, 0.36, 1.0, duration: 0.30)) {
                appearanceVeilOpacity = 0
            }
            Task {
                try? await Task.sleep(for: .milliseconds(310))
                appearanceVeilColor = nil
            }
        }
        .task {
            await model.bootstrap()
        }
        .sheet(isPresented: $showAskFromPerch) {
            if let unitID = model.selectedUnitID ?? model.snapshot.units.first?.id {
                AskMascotSheet(model: model, unitID: unitID, mascotName: "Nagi")
                    .environment(\.tanePalette, palette)
                    .presentationDetents([.medium, .large])
                    .presentationDragIndicator(.visible)
            }
        }
    }

    private var mainTabShell: some View {
        let showNagi = model.selectedTab != .account && !model.snapshot.units.isEmpty
        return ZStack {
            TabView(selection: $model.selectedTab) {
                HomeView(model: model)
                    .tabItem {
                        Label(TaneTab.today.title, systemImage: TaneTab.today.symbol)
                    }
                    .tag(TaneTab.today)

                ActivityView(model: model)
                    .tabItem {
                        Label(TaneTab.activity.title, systemImage: TaneTab.activity.symbol)
                    }
                    .tag(TaneTab.activity)

                AccountView(model: model)
                    .tabItem {
                        Label(TaneTab.account.title, systemImage: TaneTab.account.symbol)
                    }
                    .tag(TaneTab.account)
            }
            .onChange(of: model.selectedTab) { _ in
                TaneHaptics.tick()
            }

            // Kept mounted across tab switches so Nagi fades gently without popping or resetting perch position.
            FloatingNagiPerch(
                face: model.islandSummary?.tone == .dry || model.islandSummary?.tone == .hot ? .worried : .neutral,
                bubbleText: model.nagiBubble,
                onTap: { model.nagiSayQuickStatus() },
                onAsk: { showAskFromPerch = true }
            )
            .opacity(showNagi ? 1 : 0)
            .allowsHitTesting(showNagi)
            .animation(.easeOut(duration: 0.18), value: showNagi)
        }
    }
}
