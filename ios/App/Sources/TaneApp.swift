import SwiftUI
import UIKit
import TaneCore

@main
public struct TaneApp: App {
    @StateObject private var model = TaneAppModel()
    @AppStorage("tane.appearance") private var appearanceRaw: String = TaneAppearance.auto.rawValue
    @Environment(\.scenePhase) private var scenePhase

    public init() {
        TaneType.registerBundledFonts()
        // All in-app refresh actions are explicit; no pull-to-refresh recoil.
        UIScrollView.appearance().bounces = false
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
    @Environment(\.accessibilityReduceMotion) private var systemStill
    @AppStorage("tane.still") private var preferStill = false
    private var still: Bool { TaneMotion.still(system: systemStill, preference: preferStill) }
    @ObservedObject var model: TaneAppModel
    let scenePhase: ScenePhase

    private var palette: TanePalette {
        TanePalette.forScheme(colorScheme)
    }

    private var isSensitiveScreen: Bool {
        model.hasSensitiveSecretVisible
    }

    var body: some View {
        ZStack {
            palette.canvas.ignoresSafeArea()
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
                    TaneTabShell(model: model)
                }
            }
            .transition(.identity)
            .allowsHitTesting(!model.showLaunchCurtain && model.loginPlaySet == nil)
            .accessibilityHidden(model.showLaunchCurtain || model.loginPlaySet != nil)

            if let playSet = model.loginPlaySet {
                LoginGardenCurtainView(playSet: playSet, firstName: model.displayName, isDemo: model.isDemo) {
                    model.loginPlaySet = nil
                }
                .zIndex(20)
            }

            // Session restore stays covered until ready.
            if model.showLaunchCurtain {
                AppLaunchCurtainView(ready: model.launchReady) {
                    model.showLaunchCurtain = false
                }
                .zIndex(30)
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
        .environment(\.taneStill, still || scenePhase != .active)
        .transaction { transaction in
            if still { transaction.disablesAnimations = true; transaction.animation = nil }
        }
        .onChange(of: scenePhase) { phase in
            if phase == .active {
                model.liveActivity.reconcile()
                Task { await model.refreshOnReturn() }
            }
        }
        .task {
            await model.bootstrap()
        }
    }
}
