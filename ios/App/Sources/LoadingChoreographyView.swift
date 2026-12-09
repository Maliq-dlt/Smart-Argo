import SwiftUI
import TaneCore

/// Opsi 1 ("Tunas & Tirai"): zero-blink app launch curtain with waking Caping, Fraunces wordmark, and rounded lift.
public struct AppLaunchCurtainView: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    let ready: Bool
    let onFinished: () -> Void

    @State private var liftProgress: CGFloat = 0
    @State private var wakeProgress: CGFloat = 0
    @State private var wakeDone = false
    @State private var lifting = false

    public init(ready: Bool, onFinished: @escaping () -> Void) {
        self.ready = ready
        self.onFinished = onFinished
    }

    public var body: some View {
        GeometryReader { geo in
            ZStack {
                palette.canvas
                VStack(spacing: 14) {
                    NagiView(face: wakeProgress > 0.55 ? .happy : .neutral, interactive: false, draggable: false)
                        .frame(width: 96)
                        .scaleEffect(0.92 + 0.08 * wakeProgress)
                    Text("Tane")
                        .font(TaneType.largeTitle)
                        .foregroundStyle(palette.ink)
                        .opacity(Double(wakeProgress))
                        .offset(y: (1 - wakeProgress) * 8)
                    Capsule()
                        .fill(palette.fill)
                        .frame(width: 112, height: 4)
                        .overlay(alignment: .leading) {
                            Capsule()
                                .fill(palette.tint)
                                .frame(width: 112 * max(0.18, wakeProgress), height: 4)
                        }
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: liftProgress * 36, style: .continuous))
            .offset(y: -liftProgress * (geo.size.height + 64))
            .ignoresSafeArea()
        }
        .task {
            if reduceMotion {
                wakeProgress = 1
                wakeDone = true
                if ready { onFinished() }
                return
            }
            withAnimation(.timingCurve(0.22, 1.0, 0.36, 1.0, duration: 0.52)) {
                wakeProgress = 1
            }
            try? await Task.sleep(for: .milliseconds(580))
            wakeDone = true
            tryLiftIfReady()
        }
        .onChange(of: ready) { _ in
            tryLiftIfReady()
        }
    }

    private func tryLiftIfReady() {
        guard wakeDone, ready, !lifting else { return }
        lifting = true
        if reduceMotion {
            onFinished()
            return
        }
        Task {
            withAnimation(.timingCurve(0.32, 0.72, 0.0, 1.0, duration: 0.46)) {
                liftProgress = 1
            }
            try? await Task.sleep(for: .milliseconds(470))
            onFinished()
        }
    }
}

/// Opsi 3 ("Kabut Pagi"): Login -> Dashboard loading curtain featuring all 8 randomized Nagi & Ritsu mini-gameplays
/// (`TagChase`, `DewdropCatch`, `CapingPeekaboo`, `SproutWatering`, `SpinDance`, `HideAndSlide`, `LeafCatch`, `SynchronizedCheer`)
/// rendered smoothly at 60/120fps on a single Canvas, extending cleanly behind the Dynamic Island.
public struct LoginGardenCurtainView: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    let playSet: MascotPlaySet
    let onFinished: () -> Void

    @State private var startedAt = Date()
    @State private var fadingOut = false

    public init(playSet: MascotPlaySet, onFinished: @escaping () -> Void) {
        self.playSet = playSet
        self.onFinished = onFinished
    }

    public var body: some View {
        ZStack {
            Rectangle()
                .fill(.ultraThinMaterial)
                .overlay(palette.canvas.opacity(0.76))
                .ignoresSafeArea()

            VStack(spacing: 22) {
                TimelineView(.animation(minimumInterval: 1.0 / 60.0, paused: reduceMotion)) { timeline in
                    let elapsed = max(0, timeline.date.timeIntervalSince(startedAt))
                    let t = min(1.0, elapsed / 1.75)
                    Canvas { ctx, size in
                        drawPlayScene(ctx: &ctx, size: size, t: t)
                    }
                    .frame(height: 184)
                }

                VStack(spacing: 8) {
                    Text(playSet.caption)
                        .font(TaneType.headline)
                        .foregroundStyle(palette.ink)
                        .multilineTextAlignment(.center)

                    HStack(spacing: 12) {
                        telemetryPill("Kelembapan", color: palette.water)
                        telemetryPill("Suhu tanah", color: palette.dryInk)
                        telemetryPill("Sinar", color: palette.sun)
                    }
                }
            }
            .padding(.horizontal, 28)
        }
        .opacity(fadingOut ? 0 : 1)
        .offset(y: fadingOut ? -28 : 0)
        .task {
            if reduceMotion {
                onFinished()
                return
            }
            startedAt = Date()
            try? await Task.sleep(for: .milliseconds(1750))
            withAnimation(.timingCurve(0.22, 1.0, 0.36, 1.0, duration: 0.36)) {
                fadingOut = true
            }
            try? await Task.sleep(for: .milliseconds(370))
            onFinished()
        }
    }

    private func telemetryPill(_ label: String, color: Color) -> some View {
        HStack(spacing: 5) {
            Circle().fill(color).frame(width: 6, height: 6)
            Text(label).font(TaneType.caption).foregroundStyle(palette.secondary)
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 5)
        .background(palette.cell.opacity(0.85), in: Capsule())
    }

    private func drawPlayScene(ctx: inout GraphicsContext, size: CGSize, t: Double) {
        let w = size.width
        let h = size.height
        let groundY = h * 0.84

        // Soft meadow floor strip.
        ctx.fill(
            Path(ellipseIn: CGRect(x: w * 0.12, y: groundY - 6, width: w * 0.76, height: 14)),
            with: .color(palette.tint.opacity(0.14))
        )

        let mascotSize = CGSize(width: 82, height: 76)
        let ritsuSize = CGSize(width: 64, height: 80)

        var nagiPos = CGPoint(x: w * 0.34, y: groundY - mascotSize.height * 0.92)
        var ritsuPos = CGPoint(x: w * 0.66, y: groundY - ritsuSize.height * 0.92)
        var nagiFace: MascotFace = .happy
        var ritsuFace: MascotFace = .happy
        var nagiLook: CGFloat = 0.6
        var ritsuLook: CGFloat = -0.6
        var blush: CGFloat = 0

        let wave = sin(t * .pi * 4)
        let hop = abs(sin(t * .pi * 3))

        switch playSet {
        case .tagChase:
            // Running & chasing across stage with dust puffs!
            let run = CGFloat(sin(t * .pi * 1.8 - 0.5)) * (w * 0.24)
            nagiPos.x = w * 0.42 + run
            nagiPos.y -= CGFloat(abs(sin(t * .pi * 6))) * 14
            ritsuPos.x = w * 0.62 + run * 0.88
            ritsuPos.y -= CGFloat(abs(cos(t * .pi * 6))) * 16
            nagiFace = t > 0.6 ? .happy : .surprised
            ritsuFace = .happy
            nagiLook = run >= 0 ? 0.9 : -0.9
            ritsuLook = nagiLook
            // Speed dust puffs behind feet.
            for i in 0..<3 {
                let puffX = nagiPos.x - (run >= 0 ? 18 : -92) - CGFloat(i * 11)
                let puffR = CGFloat(6 - i)
                ctx.fill(Path(ellipseIn: CGRect(x: puffX, y: groundY - 8 - CGFloat(i * 3), width: puffR * 2, height: puffR * 1.5)),
                         with: .color(palette.secondary.opacity(0.24)))
            }

        case .dewdropCatch:
            nagiPos.x = w * 0.36 + CGFloat(sin(t * .pi * 2)) * 22
            nagiPos.y -= CGFloat(hop) * 18
            nagiFace = t > 0.55 ? .happy : .surprised
            ritsuFace = .focus
            // Glowing dewdrop arc between Ritsu and Nagi.
            let dropX = ritsuPos.x + (nagiPos.x - ritsuPos.x) * CGFloat(t)
            let dropY = groundY - 70 - CGFloat(sin(t * .pi)) * 54
            ctx.fill(Path(ellipseIn: CGRect(x: dropX, y: dropY, width: 12, height: 15)), with: .color(palette.water))

        case .capingPeekaboo:
            nagiFace = t < 0.35 ? .hidden : (t < 0.62 ? .peek : .happy)
            ritsuFace = t < 0.62 ? .focus : .surprised
            ritsuPos.y -= t > 0.62 ? CGFloat(abs(sin((t - 0.62) * .pi * 6))) * 16 : 0
            blush = t > 0.62 ? 0.85 : 0

        case .sproutWatering:
            ritsuPos.x = w * 0.58 - CGFloat(sin(t * .pi)) * 18
            ritsuFace = t < 0.6 ? .focus : .happy
            nagiFace = t > 0.5 ? .happy : .neutral
            // Sprout growing in center.
            let stemH = CGFloat(14 + 28 * min(1, t * 1.25))
            let midX = w * 0.5
            var stem = Path()
            stem.move(to: CGPoint(x: midX, y: groundY))
            stem.addLine(to: CGPoint(x: midX, y: groundY - stemH))
            ctx.stroke(stem, with: .color(palette.leaf), style: StrokeStyle(lineWidth: 3.5, lineCap: .round))
            ctx.fill(Path(ellipseIn: CGRect(x: midX - 14, y: groundY - stemH - 6, width: 14, height: 8)), with: .color(palette.leaf2))
            ctx.fill(Path(ellipseIn: CGRect(x: midX, y: groundY - stemH - 8, width: 14, height: 8)), with: .color(palette.leaf))

        case .spinDance:
            nagiPos.x = w * 0.34 + CGFloat(wave) * 16
            ritsuPos.x = w * 0.66 - CGFloat(wave) * 16
            nagiPos.y -= CGFloat(abs(wave)) * 16
            ritsuPos.y -= CGFloat(abs(cos(t * .pi * 4))) * 16
            blush = 0.7

        case .hideAndSlide:
            let slide = CGFloat(min(1, t * 1.4))
            nagiPos.x = w * 0.14 + slide * (w * 0.22)
            ritsuPos.x = w * 0.86 - slide * (w * 0.22)
            nagiFace = t < 0.4 ? .peek : .happy
            ritsuFace = .happy

        case .leafCatch:
            nagiPos.x = w * 0.38 + CGFloat(sin(t * .pi * 2.5)) * 28
            nagiPos.y -= CGFloat(hop) * 16
            let leafX = w * 0.50 + CGFloat(sin(t * .pi * 3)) * 26
            let leafY = 20 + CGFloat(t) * (groundY - 64)
            ctx.fill(Path(ellipseIn: CGRect(x: leafX, y: leafY, width: 16, height: 9)), with: .color(palette.leaf2))
            nagiFace = t > 0.7 ? .happy : .focus

        case .synchronizedCheer:
            let bounce = CGFloat(abs(sin(t * .pi * 3.5))) * 22
            nagiPos.y -= bounce
            ritsuPos.y -= bounce
            blush = 0.8
            // Sparkle cues above both mascots.
            for cx in [w * 0.34, w * 0.50, w * 0.66] {
                let sy = 36 - bounce * 0.5
                ctx.fill(Path(ellipseIn: CGRect(x: cx - 3, y: sy - 3, width: 6, height: 6)), with: .color(palette.sun.opacity(0.85)))
            }
        }

        // Draw Nagi.
        var nCtx = ctx
        nCtx.translateBy(x: nagiPos.x - mascotSize.width / 2, y: nagiPos.y)
        MascotGeometry.drawNagi(in: &nCtx, size: mascotSize, face: nagiFace, lookX: nagiLook, lookY: 0, blink: 0, isDark: palette.isDark, blush: blush)

        // Draw Ritsu.
        var rCtx = ctx
        rCtx.translateBy(x: ritsuPos.x - ritsuSize.width / 2, y: ritsuPos.y)
        MascotGeometry.drawRitsu(in: &rCtx, size: ritsuSize, face: ritsuFace, lookX: ritsuLook, lookY: 0, blink: 0, isDark: palette.isDark, blush: blush)
    }
}
