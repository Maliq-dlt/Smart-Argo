import SwiftUI
import TaneCore

/// Opsi 1 ("Tunas & Tirai"): 1:1 parity with Android `AppLaunchLoading` —
/// canvas-matched frame 0, sprout & caping wake + deliberate capsule-eye blink, smooth upward glide revealing the
/// Fraunces `Tane` wordmark and determinate bar, then rounded-curtain lift with zero overshoot.
public struct AppLaunchCurtainView: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    let ready: Bool
    let onFinished: () -> Void

    @State private var startedAt = Date()
    @State private var wakeDone = false
    @State private var lifting = false
    @State private var liftProgress: CGFloat = 0

    public init(ready: Bool, onFinished: @escaping () -> Void) {
        self.ready = ready
        self.onFinished = onFinished
    }

    public var body: some View {
        GeometryReader { geo in
            TimelineView(.animation(minimumInterval: 1.0 / 60.0, paused: reduceMotion || lifting)) { timeline in
                let elapsed = reduceMotion ? 1.0 : max(0, timeline.date.timeIntervalSince(startedAt))
                let t = min(1.0, elapsed / 0.88)
                let wake = easeApple(min(1.0, t / 0.42))
                // One deliberate capsule-eye blink around t = 0.34...0.52.
                let blink: CGFloat = {
                    if t < 0.34 || t > 0.52 { return 0 }
                    let local = (t - 0.34) / 0.18
                    return CGFloat(sin(local * .pi))
                }()
                let glide = easeApple(max(0, min(1, (t - 0.44) / 0.34)))
                let barFill = easeApple(max(0, min(1, (t - 0.52) / 0.44)))

                ZStack {
                    palette.canvas

                    VStack(spacing: 14) {
                        Canvas { ctx, size in
                            var c = ctx
                            let scale = 0.88 + 0.12 * wake
                            c.translateBy(x: size.width / 2, y: size.height / 2)
                            c.scaleBy(x: scale, y: scale)
                            c.translateBy(x: -size.width / 2, y: -size.height / 2)
                            MascotGeometry.drawNagi(
                                in: &c,
                                size: size,
                                face: t > 0.54 ? .happy : .neutral,
                                lookX: 0,
                                lookY: 0,
                                blink: blink,
                                isDark: palette.isDark
                            )
                        }
                        .frame(width: 100, height: 92)
                        .offset(y: -CGFloat(glide) * 18)

                        Text("Tane")
                            .font(TaneType.largeTitle)
                            .foregroundStyle(palette.ink)
                            .opacity(glide)
                            .offset(y: CGFloat(1 - glide) * 14)

                        Capsule()
                            .fill(palette.fill)
                            .frame(width: 120, height: 4)
                            .overlay(alignment: .leading) {
                                Capsule()
                                    .fill(palette.tint)
                                    .frame(width: 120 * max(0.14, CGFloat(barFill)), height: 4)
                            }
                            .opacity(glide)
                    }
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: liftProgress * 36, style: .continuous))
            .offset(y: -liftProgress * (geo.size.height + 64))
            .ignoresSafeArea()
        }
        .task {
            startedAt = Date()
            if reduceMotion {
                wakeDone = true
                if ready { onFinished() }
                return
            }
            try? await Task.sleep(for: .milliseconds(900))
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
            withAnimation(.timingCurve(0.32, 0.72, 0.0, 1.0, duration: 0.48)) {
                liftProgress = 1
            }
            try? await Task.sleep(for: .milliseconds(490))
            onFinished()
        }
    }
}

/// Opsi 3 ("Kabut Pagi"): 1:1 parity with Android `LoginGardenCurtain` —
/// Phase 1 (280 ms): frosted morning fog sweeps upward cleanly.
/// Phase 2 (1750 ms): diagonal sunlight beam + 8 randomized Nagi & Ritsu mini-gameplays with vector cues (`?`, `!`, `♪`, `✦`),
///   blooming caping flower, true depth z-order hide, editorial Fraunces greeting, and 3 staggered live telemetry bars.
/// Phase 3 (460 ms): morning fog evaporates upward smoothly into Hari ini (zero bounce, zero blink).
public struct LoginGardenCurtainView: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    let playSet: MascotPlaySet
    let firstName: String
    let isDemo: Bool
    let onFinished: () -> Void

    @State private var riseProgress: CGFloat = 0
    @State private var playStart = Date()
    @State private var playing = false
    @State private var clearProgress: CGFloat = 0

    public init(playSet: MascotPlaySet, firstName: String = "", isDemo: Bool = false, onFinished: @escaping () -> Void) {
        self.playSet = playSet
        self.firstName = firstName
        self.isDemo = isDemo
        self.onFinished = onFinished
    }

    private var greetingTitle: String {
        let clean = firstName.trimmingCharacters(in: .whitespacesAndNewlines).split(separator: " ").first.map(String.init) ?? ""
        if isDemo { return "Menyiapkan pot\nlatihan…" }
        if !clean.isEmpty { return "Membuka kebun\n\(clean)…" }
        return "Membuka kebun\nTane…"
    }

    private var fogGradient: LinearGradient {
        if palette.isDark {
            return LinearGradient(
                colors: [Color(hex: 0x151A16, alpha: 0.92), Color(hex: 0x1C2820, alpha: 0.94), Color(hex: 0x111813, alpha: 0.96)],
                startPoint: .top,
                endPoint: .bottom
            )
        }
        return LinearGradient(
            colors: [Color(hex: 0xEEF2EA, alpha: 0.92), Color(hex: 0xD5E1CE, alpha: 0.93), Color(hex: 0x4B7455, alpha: 0.92)],
            startPoint: .top,
            endPoint: .bottom
        )
    }

    public var body: some View {
        GeometryReader { geo in
            TimelineView(.animation(minimumInterval: 1.0 / 60.0, paused: reduceMotion || !playing)) { timeline in
                let elapsed = playing ? max(0, timeline.date.timeIntervalSince(playStart)) : 0
                let t = min(1.0, elapsed / 1.75)

                let stageIn = easeApple(min(1.0, t / 0.14))
                let greetIn = easeApple(max(0, min(1, (t - 0.05) / 0.28)))
                let barsIn = easeApple(max(0, min(1, (t - 0.10) / 0.26)))
                let p1 = easeApple(max(0, min(1, (t - 0.14) / 0.60)))
                let p2 = easeApple(max(0, min(1, (t - 0.24) / 0.58)))
                let p3 = easeApple(max(0, min(1, (t - 0.34) / 0.54)))

                ZStack {
                    Rectangle()
                        .fill(.ultraThinMaterial)
                        .overlay(fogGradient)

                    // Diagonal morning sunlight beam gliding softly across the frosted fog.
                    Canvas { ctx, size in
                        let beamX = -size.width * 0.55 + (size.width * 2.0) * CGFloat(t)
                        var beamCtx = ctx
                        beamCtx.translateBy(x: size.width / 2, y: size.height / 2)
                        beamCtx.rotate(by: .degrees(20))
                        beamCtx.translateBy(x: -size.width / 2, y: -size.height / 2)
                        let rect = CGRect(x: beamX - size.width * 0.28, y: -size.height * 0.3, width: size.width * 0.56, height: size.height * 1.6)
                        beamCtx.fill(
                            Path(rect),
                            with: .linearGradient(
                                Gradient(colors: [.clear, Color.white.opacity(palette.isDark ? 0.08 : 0.24), .clear]),
                                startPoint: CGPoint(x: rect.minX, y: rect.midY),
                                endPoint: CGPoint(x: rect.maxX, y: rect.midY)
                            )
                        )
                    }
                    .allowsHitTesting(false)

                    VStack(spacing: 16) {
                        // 8-Set Randomized Mascot Mini-Gameplay Stage.
                        Canvas { context, size in
                            var ctx = context
                            drawPlayScene(ctx: &ctx, size: size, t: t)
                        }
                        .frame(maxWidth: 310)
                        .frame(height: 136)
                        .opacity(stageIn)
                        .offset(y: CGFloat(1 - stageIn) * 12)

                        // Editorial Fraunces greeting.
                        Text(greetingTitle)
                            .font(TaneType.title1)
                            .foregroundStyle(palette.isDark ? Color(hex: 0xF3F5EE) : palette.ink)
                            .multilineTextAlignment(.center)
                            .opacity(greetIn)
                            .offset(y: CGFloat(1 - greetIn) * 12)

                        // 3 staggered live telemetry progress bars matching Android.
                        VStack(spacing: 10) {
                            telemetryBar(label: "Kelembapan", progress: p1, fill: palette.water)
                            telemetryBar(label: "Suhu tanah", progress: p2, fill: palette.dryInk)
                            telemetryBar(label: "Sinar", progress: p3, fill: palette.sun)
                        }
                        .frame(width: 236)
                        .padding(.top, 8)
                        .opacity(barsIn)

                        Text(playSet.caption)
                            .font(TaneType.caption)
                            .foregroundStyle(palette.isDark ? Color(hex: 0xE4ECE2).opacity(0.75) : palette.ink.opacity(0.72))
                            .padding(.top, 2)
                            .opacity(barsIn)
                    }
                    .padding(.horizontal, 28)
                }
            }
            .scaleEffect(1 + 0.035 * clearProgress)
            .offset(y: (1 - riseProgress) * geo.size.height - clearProgress * 44)
            .opacity(Double(max(0, 1 - clearProgress)))
            .ignoresSafeArea()
        }
        .task {
            if reduceMotion {
                onFinished()
                return
            }
            // Phase 1 (280 ms): smooth upward sweep.
            withAnimation(.timingCurve(0.32, 0.72, 0.0, 1.0, duration: 0.28)) {
                riseProgress = 1
            }
            try? await Task.sleep(for: .milliseconds(280))
            // Phase 2 (1750 ms): randomized mini-gameplay.
            playStart = Date()
            playing = true
            try? await Task.sleep(for: .milliseconds(1750))
            // Phase 3 (460 ms): upward evaporation into Hari ini.
            withAnimation(.timingCurve(0.22, 1.0, 0.36, 1.0, duration: 0.46)) {
                clearProgress = 1
            }
            try? await Task.sleep(for: .milliseconds(470))
            onFinished()
        }
    }

    private func telemetryBar(label: String, progress: Double, fill: Color) -> some View {
        let trackBg = palette.isDark ? Color.white.opacity(0.14) : Color(hex: 0x18211B, alpha: 0.15)
        return VStack(alignment: .leading, spacing: 4) {
            HStack {
                Text(label)
                    .font(TaneType.caption)
                    .foregroundStyle(palette.isDark ? Color(hex: 0xE4ECE2) : palette.ink)
                Spacer()
                Text("\(Int((progress * 100).rounded()))%")
                    .font(TaneType.caption.monospacedDigit())
                    .foregroundStyle(palette.isDark ? Color(hex: 0xE4ECE2).opacity(0.75) : palette.ink.opacity(0.72))
            }
            GeometryReader { barGeo in
                ZStack(alignment: .leading) {
                    Capsule().fill(trackBg)
                    Capsule().fill(fill).frame(width: max(6, barGeo.size.width * CGFloat(progress)))
                }
            }
            .frame(height: 5)
        }
    }

    private func drawPlayScene(ctx: inout GraphicsContext, size: CGSize, t: Double) {
        let w = size.width
        let h = size.height
        let groundY = h * 0.88

        ctx.fill(
            Path(ellipseIn: CGRect(x: w * 0.10, y: groundY - 5, width: w * 0.80, height: 12)),
            with: .color(palette.tint.opacity(0.16))
        )

        let mascotSize = CGSize(width: 78, height: 72)
        let ritsuSize = CGSize(width: 60, height: 75)

        var nagiPos = CGPoint(x: w * 0.35, y: groundY - mascotSize.height * 0.92)
        var ritsuPos = CGPoint(x: w * 0.65, y: groundY - ritsuSize.height * 0.92)
        var nagiFace: MascotFace = .happy
        var ritsuFace: MascotFace = .happy
        var nagiLook: CGFloat = 0.6
        var ritsuLook: CGFloat = -0.6
        var blush: CGFloat = 0
        var ritsuBehindNagi = false
        var showBloomOnCaping: CGFloat = 0

        let wave = sin(t * .pi * 4)
        let hop = abs(sin(t * .pi * 3))

        switch playSet {
        case .tagChase:
            // Back-and-forth running chase with horizontal speed lines & dust puffs.
            let run = CGFloat(sin(t * .pi * 2.0 - 0.6)) * (w * 0.25)
            let dir: CGFloat = cos(t * .pi * 2.0 - 0.6) >= 0 ? 1 : -1
            nagiPos.x = w * 0.42 + run
            nagiPos.y -= CGFloat(abs(sin(t * .pi * 6.5))) * 13
            ritsuPos.x = w * 0.62 + run * 0.86
            ritsuPos.y -= CGFloat(abs(cos(t * .pi * 6.5))) * 15
            nagiFace = dir > 0 ? .surprised : .happy
            ritsuFace = .happy
            nagiLook = dir * 0.95
            ritsuLook = dir * 0.95
            for i in 0..<3 {
                let puffX = nagiPos.x - dir * CGFloat(24 + i * 11)
                let r = CGFloat(5.5 - Double(i) * 1.1)
                ctx.fill(Path(ellipseIn: CGRect(x: puffX - r, y: groundY - 7 - CGFloat(i * 2), width: r * 2, height: r * 1.4)),
                         with: .color(palette.secondary.opacity(0.26)))
                var streak = Path()
                let sy = nagiPos.y + 22 + CGFloat(i * 12)
                streak.move(to: CGPoint(x: puffX - dir * 14, y: sy))
                streak.addLine(to: CGPoint(x: puffX, y: sy))
                ctx.stroke(streak, with: .color(palette.ink.opacity(0.18)), style: StrokeStyle(lineWidth: 1.8, lineCap: .round))
            }

        case .dewdropCatch:
            nagiPos.x = w * 0.34 + CGFloat(sin(t * .pi * 2)) * 20
            nagiPos.y -= CGFloat(hop) * 15
            nagiFace = t > 0.52 ? .happy : .surprised
            ritsuFace = .focus
            let dropX = ritsuPos.x + (nagiPos.x - ritsuPos.x) * CGFloat(t)
            let dropY = groundY - 66 - CGFloat(abs(sin(t * .pi * 2))) * 46
            ctx.fill(Path(ellipseIn: CGRect(x: dropX - 5.5, y: dropY - 7, width: 11, height: 14)), with: .color(palette.water))
            if t > 0.5 {
                drawSparkle(in: &ctx, center: CGPoint(x: nagiPos.x + 2, y: nagiPos.y - 10), radius: 7, color: palette.sun)
            }

        case .capingPeekaboo:
            nagiFace = t < 0.36 ? .hidden : (t < 0.60 ? .peek : .happy)
            ritsuFace = t < 0.60 ? .focus : .surprised
            ritsuPos.y -= t > 0.60 ? CGFloat(abs(sin((t - 0.60) * .pi * 5))) * 15 : 0
            blush = t > 0.60 ? 0.85 : 0
            // Vector cue: "?" while Nagi hides, "!" when Nagi pops out!
            let cuePoint = CGPoint(x: ritsuPos.x + 18, y: ritsuPos.y - 8)
            if t < 0.58 {
                drawCueQuestion(in: &ctx, at: cuePoint, color: palette.water)
            } else {
                drawCueExclaim(in: &ctx, at: cuePoint, color: palette.sun)
            }

        case .sproutWatering:
            ritsuPos.x = w * 0.58 - CGFloat(sin(t * .pi)) * 16
            ritsuFace = t < 0.58 ? .focus : .happy
            nagiFace = t > 0.52 ? .happy : .neutral
            blush = t > 0.6 ? 0.7 : 0
            // Three arcing drops from Ritsu onto Nagi's caping sprout!
            for i in 0..<3 {
                let q = (t * 1.4 - Double(i) * 0.16)
                if q > 0 && q < 1 {
                    let dx = ritsuPos.x - 16 + (nagiPos.x - (ritsuPos.x - 16)) * CGFloat(q)
                    let dy = ritsuPos.y + 8 - CGFloat(sin(q * .pi)) * 34 + CGFloat(q) * 4
                    ctx.fill(Path(ellipseIn: CGRect(x: dx - 3.5, y: dy - 3.5, width: 7, height: 7)), with: .color(palette.water))
                }
            }
            showBloomOnCaping = CGFloat(max(0, min(1, (t - 0.45) / 0.35)))

        case .spinDance:
            // Figure-8 cross dance + floating music notes.
            let phase = t * .pi * 2
            nagiPos.x = w * 0.36 + CGFloat(sin(phase)) * 32
            ritsuPos.x = w * 0.64 - CGFloat(sin(phase)) * 32
            nagiPos.y -= CGFloat(abs(sin(phase * 2))) * 14
            ritsuPos.y -= CGFloat(abs(cos(phase * 2))) * 14
            blush = 0.75
            drawMusicNote(in: &ctx, at: CGPoint(x: w * 0.5, y: 24 - CGFloat(abs(wave)) * 8), color: palette.tint)

        case .hideAndSlide:
            // True depth z-order: Ritsu ducks behind Nagi then peeks left & right.
            ritsuBehindNagi = t < 0.68
            nagiPos.x = w * 0.48
            let peekOffset = CGFloat(sin(t * .pi * 2.5)) * 46
            ritsuPos.x = w * 0.48 + peekOffset
            ritsuPos.y = groundY - ritsuSize.height * (ritsuBehindNagi ? 0.86 : 0.92)
            nagiFace = t < 0.5 ? .focus : .happy
            ritsuFace = .peek
            nagiLook = peekOffset >= 0 ? 0.7 : -0.7

        case .leafCatch:
            nagiPos.x = w * 0.36 + CGFloat(sin(t * .pi * 2.2)) * 28
            ritsuPos.x = w * 0.66 - CGFloat(sin(t * .pi * 1.6)) * 18
            nagiPos.y -= CGFloat(hop) * 14
            let leafX = w * 0.50 + (nagiPos.x - w * 0.50) * CGFloat(t) + CGFloat(sin(t * .pi * 4)) * 12 * CGFloat(1 - t)
            let leafY = 14 + CGFloat(t) * (nagiPos.y - 8)
            ctx.fill(Path(ellipseIn: CGRect(x: leafX - 8, y: leafY - 4.5, width: 16, height: 9)), with: .color(palette.leaf2))
            nagiFace = t > 0.72 ? .happy : .focus

        case .synchronizedCheer:
            let jump = CGFloat(abs(sin(t * .pi * 3.5))) * 18
            nagiPos.y -= jump
            ritsuPos.y -= jump
            blush = 0.85
            for cx in [w * 0.28, w * 0.50, w * 0.72] {
                drawSparkle(in: &ctx, center: CGPoint(x: cx, y: 26 - jump * 0.35), radius: 6, color: palette.sun)
            }
        }

        func drawRitsuLayer(_ base: GraphicsContext) {
            var rCtx = base
            rCtx.translateBy(x: ritsuPos.x - ritsuSize.width / 2, y: ritsuPos.y)
            MascotGeometry.drawRitsu(in: &rCtx, size: ritsuSize, face: ritsuFace, lookX: ritsuLook, lookY: 0, blink: 0, isDark: palette.isDark, blush: blush)
        }
        func drawNagiLayer(_ base: GraphicsContext) {
            var nCtx = base
            nCtx.translateBy(x: nagiPos.x - mascotSize.width / 2, y: nagiPos.y)
            MascotGeometry.drawNagi(in: &nCtx, size: mascotSize, face: nagiFace, lookX: nagiLook, lookY: 0, blink: 0, isDark: palette.isDark, blush: blush)
            if showBloomOnCaping > 0.01 {
                let flowerCenter = CGPoint(x: nagiPos.x + 2, y: nagiPos.y + 4)
                let k = showBloomOnCaping
                for j in 0..<5 {
                    let a = CGFloat(j) * 2 * .pi / 5
                    let px = flowerCenter.x + cos(a) * 4.5 * k
                    let py = flowerCenter.y + sin(a) * 4.5 * k
                    base.fill(Path(ellipseIn: CGRect(x: px - 3 * k, y: py - 3 * k, width: 6 * k, height: 6 * k)), with: .color(palette.raised))
                }
                base.fill(Path(ellipseIn: CGRect(x: flowerCenter.x - 2.4 * k, y: flowerCenter.y - 2.4 * k, width: 4.8 * k, height: 4.8 * k)), with: .color(palette.sun))
            }
        }

        if ritsuBehindNagi {
            drawRitsuLayer(ctx)
            drawNagiLayer(ctx)
        } else {
            drawNagiLayer(ctx)
            drawRitsuLayer(ctx)
        }
    }

    private func drawSparkle(in ctx: inout GraphicsContext, center: CGPoint, radius: CGFloat, color: Color) {
        var star = Path()
        star.move(to: CGPoint(x: center.x, y: center.y - radius))
        star.addQuadCurve(to: CGPoint(x: center.x + radius, y: center.y), control: center)
        star.addQuadCurve(to: CGPoint(x: center.x, y: center.y + radius), control: center)
        star.addQuadCurve(to: CGPoint(x: center.x - radius, y: center.y), control: center)
        star.addQuadCurve(to: CGPoint(x: center.x, y: center.y - radius), control: center)
        star.closeSubpath()
        ctx.fill(star, with: .color(color))
    }

    private func drawCueQuestion(in ctx: inout GraphicsContext, at p: CGPoint, color: Color) {
        var q = Path()
        q.move(to: CGPoint(x: p.x - 4, y: p.y - 10))
        q.addCurve(to: CGPoint(x: p.x + 4, y: p.y - 9), control1: CGPoint(x: p.x - 4, y: p.y - 16), control2: CGPoint(x: p.x + 4, y: p.y - 16))
        q.addCurve(to: CGPoint(x: p.x, y: p.y - 2), control1: CGPoint(x: p.x + 4, y: p.y - 5), control2: CGPoint(x: p.x, y: p.y - 5))
        ctx.stroke(q, with: .color(color), style: StrokeStyle(lineWidth: 2.6, lineCap: .round))
        ctx.fill(Path(ellipseIn: CGRect(x: p.x - 1.6, y: p.y + 1.5, width: 3.2, height: 3.2)), with: .color(color))
    }

    private func drawCueExclaim(in ctx: inout GraphicsContext, at p: CGPoint, color: Color) {
        var line = Path()
        line.move(to: CGPoint(x: p.x, y: p.y - 15))
        line.addLine(to: CGPoint(x: p.x, y: p.y - 3))
        ctx.stroke(line, with: .color(color), style: StrokeStyle(lineWidth: 3, lineCap: .round))
        ctx.fill(Path(ellipseIn: CGRect(x: p.x - 1.8, y: p.y + 1.5, width: 3.6, height: 3.6)), with: .color(color))
    }

    private func drawMusicNote(in ctx: inout GraphicsContext, at p: CGPoint, color: Color) {
        ctx.fill(Path(ellipseIn: CGRect(x: p.x - 6, y: p.y + 2, width: 7, height: 5)), with: .color(color))
        var stem = Path()
        stem.move(to: CGPoint(x: p.x, y: p.y + 4))
        stem.addLine(to: CGPoint(x: p.x, y: p.y - 10))
        stem.addQuadCurve(to: CGPoint(x: p.x + 7, y: p.y - 6), control: CGPoint(x: p.x + 6, y: p.y - 11))
        ctx.stroke(stem, with: .color(color), style: StrokeStyle(lineWidth: 2.2, lineCap: .round))
    }
}

private func easeApple(_ t: Double) -> Double {
    let c = min(1, max(0, t))
    let inv = 1 - c
    return 1 - inv * inv * inv
}
