import SwiftUI

/// Coordinates calm, living interactions on Welcome (1:1 parity with Android `WelcomeBeat`):
/// every 5–9 seconds Nagi & Ritsu either glance at each other or Ritsu waters the sprout beside him until it flowers.
@MainActor
public final class WelcomeBeatModel: ObservableObject {
    @Published public var nagiLook: CGFloat = 0.25
    @Published public var ritsuLook: CGFloat = -0.25
    @Published public var nagiFace: MascotFace = .neutral
    @Published public var ritsuFace: MascotFace = .neutral
    @Published public var dropProgress: CGFloat = 0
    @Published public var sproutGrowth: CGFloat = 0.35
    @Published public var sproutPerk: CGFloat = 0

    private var wateringTask: Task<Void, Never>?

    public init() {}

    public func runLoop(reduced: Bool) async {
        if reduced {
            sproutGrowth = 1.0
            return
        }
        try? await Task.sleep(for: .milliseconds(2200))
        while !Task.isCancelled {
            try? await Task.sleep(for: .milliseconds(Int.random(in: 5200...8800)))
            guard !Task.isCancelled else { break }
            if Bool.random() {
                await triggerWatering()
            } else {
                await triggerGlance()
            }
        }
    }

    public func lookTowardTap(normalizedX: CGFloat) {
        nagiLook = normalizedX < 0.45 ? -0.9 : 0.9
        Task {
            try? await Task.sleep(for: .milliseconds(1400))
            nagiLook = 0.25
        }
    }

    public func requestWatering() {
        wateringTask?.cancel()
        wateringTask = Task { await triggerWatering() }
    }

    private func triggerGlance() async {
        nagiLook = 0.9
        ritsuLook = -0.9
        nagiFace = .happy
        ritsuFace = .happy
        try? await Task.sleep(for: .milliseconds(1500))
        rest()
    }

    private func triggerWatering() async {
        ritsuLook = 1.0
        ritsuFace = .focus
        nagiLook = 0.9
        try? await Task.sleep(for: .milliseconds(320))

        // Animate 3 drops smoothly over 1.2s without overshoot.
        let steps = 24
        for step in 1...steps {
            guard !Task.isCancelled else { break }
            dropProgress = CGFloat(step) / CGFloat(steps)
            if step == 15 {
                withAnimation(.easeOut(duration: 0.75)) {
                    sproutGrowth = min(1.0, sproutGrowth + 0.24)
                }
                withAnimation(.easeOut(duration: 0.20)) { sproutPerk = 1 }
            } else if step == 20 {
                withAnimation(.easeOut(duration: 0.35)) { sproutPerk = 0 }
            }
            try? await Task.sleep(for: .milliseconds(50))
        }
        dropProgress = 0
        ritsuFace = .happy
        nagiFace = .happy
        try? await Task.sleep(for: .milliseconds(1100))
        rest()
    }

    private func rest() {
        nagiLook = 0.25
        ritsuLook = -0.25
        nagiFace = .neutral
        ritsuFace = .neutral
    }
}

/// The sprout beside Ritsu that grows and blooms a 5-petal flower when Ritsu waters it (parity with Android `WaterSprout`).
public struct WelcomeWaterSproutView: View {
    @Environment(\.tanePalette) private var palette
    @ObservedObject var beat: WelcomeBeatModel

    public init(beat: WelcomeBeatModel) {
        self.beat = beat
    }

    public var body: some View {
        Canvas { ctx, size in
            let g = beat.sproutGrowth
            let base = CGPoint(x: size.width * 0.55, y: size.height - 4)
            ctx.fill(Path(ellipseIn: CGRect(x: base.x - 11, y: base.y - 3, width: 22, height: 6)), with: .color(palette.soilWet.opacity(0.8)))

            let stemH = 12 + 16 * g
            let lean = -5 * beat.sproutPerk
            let top = CGPoint(x: base.x + lean, y: base.y - stemH)

            var stem = Path()
            stem.move(to: base)
            stem.addQuadCurve(to: top, control: CGPoint(x: base.x + lean * 0.4, y: base.y - stemH * 0.5))
            ctx.stroke(stem, with: .color(palette.leaf), style: StrokeStyle(lineWidth: 2.6, lineCap: .round))

            let leafW = 7 + 6 * g
            ctx.fill(Path(ellipseIn: CGRect(x: top.x - leafW, y: top.y - 4, width: leafW, height: leafW * 0.52)), with: .color(palette.leaf2))
            ctx.fill(Path(ellipseIn: CGRect(x: top.x, y: top.y - 5, width: leafW, height: leafW * 0.52)), with: .color(palette.leaf))

            // 5-petal white & sun flower blooms once growth passes 0.9.
            if g > 0.9 {
                let k = min(1, (g - 0.9) / 0.1)
                let bud = CGPoint(x: top.x, y: top.y - 4)
                for j in 0..<5 {
                    let a = CGFloat(j) * 2 * .pi / 5
                    let px = bud.x + cos(a) * 3.8 * k
                    let py = bud.y + sin(a) * 3.8 * k
                    ctx.fill(Path(ellipseIn: CGRect(x: px - 2.6 * k, y: py - 2.6 * k, width: 5.2 * k, height: 5.2 * k)), with: .color(palette.raised))
                }
                ctx.fill(Path(ellipseIn: CGRect(x: bud.x - 2 * k, y: bud.y - 2 * k, width: 4 * k, height: 4 * k)), with: .color(palette.sun))
            }

            // Three arcing drops leaving Ritsu's side onto the sprout.
            let d = beat.dropProgress
            if d > 0 && d < 1 {
                let from = CGPoint(x: -6, y: size.height - 46)
                let to = CGPoint(x: base.x - 2, y: top.y)
                for i in 0..<3 {
                    let q = (d - CGFloat(i) * 0.18) / 0.64
                    if q <= 0 || q >= 1 { continue }
                    let x = from.x + (to.x - from.x) * q
                    let y = from.y + (to.y - from.y) * q * q - 12 * sin(.pi * q)
                    let alpha = min(1, q * 6, (1 - q) * 6)
                    ctx.fill(Path(ellipseIn: CGRect(x: x - 2.8, y: y - 2.8, width: 5.6, height: 5.6)), with: .color(palette.water.opacity(Double(alpha))))
                }
            }
        }
        .frame(width: 44, height: 58)
        .accessibilityHidden(true)
    }
}

/// Full-bleed living Welcome Garden extending seamlessly behind the Dynamic Island & Notch on Frame 0 (zero blink).
/// Draws time-of-day sun/moon + stars, drifting clouds, 3 layered sage hills, and swaying sprouts (interactive tap!).
public struct WelcomeGardenView: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    let onGardenTap: ((CGFloat) -> Void)?
    @State private var tappedSide: CGFloat = 0

    public init(onGardenTap: ((CGFloat) -> Void)? = nil) {
        self.onGardenTap = onGardenTap
    }

    public var body: some View {
        GeometryReader { geo in
            TimelineView(.animation(minimumInterval: reduceMotion ? 60 : (1.0 / 60.0), paused: reduceMotion)) { timeline in
                Canvas { context, size in
                    var ctx = context
                    drawGarden(ctx: &ctx, size: size, now: timeline.date)
                }
            }
            .contentShape(Rectangle())
            .onTapGesture { location in
                let normX = location.x / max(geo.size.width, 1)
                TaneHaptics.tick()
                onGardenTap?(normX)
                guard !reduceMotion else { return }
                withAnimation(.easeOut(duration: 0.22)) { tappedSide = normX < 0.5 ? 1 : -1 }
                Task {
                    try? await Task.sleep(for: .milliseconds(240))
                    withAnimation(.easeOut(duration: 0.45)) { tappedSide = 0 }
                }
            }
        }
        .ignoresSafeArea()
        .accessibilityHidden(true)
    }

    private func drawGarden(ctx: inout GraphicsContext, size: CGSize, now: Date) {
        let w = max(size.width, 1)
        let h = max(size.height, 1)
        let t = reduceMotion ? 0 : now.timeIntervalSinceReferenceDate

        let hour = Calendar.current.component(.hour, from: now)
        let minute = Calendar.current.component(.minute, from: now)
        let fractionalHour = Double(hour) + Double(minute) / 60.0
        let isNight = hour < 6 || hour >= 18

        // Full-bleed atmospheric sky extending up behind Dynamic Island.
        let skyTop: Color
        let skyMid: Color
        if palette.isDark {
            skyTop = isNight ? Color(hex: 0x0E1412) : Color(hex: 0x16211B)
            skyMid = palette.canvas
        } else {
            skyTop = isNight ? Color(hex: 0xC9D5CF) : Color(hex: 0xDCE7D8)
            skyMid = palette.canvas
        }
        ctx.fill(
            Path(CGRect(origin: .zero, size: size)),
            with: .linearGradient(Gradient(colors: [skyTop, skyMid]), startPoint: .zero, endPoint: CGPoint(x: 0, y: h * 0.62))
        )

        // Sun or Moon positioned well clear of the Dynamic Island center pill.
        let celestialY = max(92, h * 0.18)
        let progress = isNight
            ? ((fractionalHour >= 18 ? fractionalHour - 18 : fractionalHour + 6) / 12.0)
            : ((fractionalHour - 6.0) / 12.0)
        let rawX = w * (0.14 + 0.72 * min(1, max(0, progress)))
        let centerBand = (w * 0.36)...(w * 0.64)
        let celestialX = centerBand.contains(rawX) ? (rawX < w * 0.5 ? w * 0.24 : w * 0.78) : rawX

        if isNight {
            let moonCenter = CGPoint(x: celestialX, y: celestialY)
            ctx.fill(Path(ellipseIn: CGRect(x: moonCenter.x - 18, y: moonCenter.y - 18, width: 36, height: 36)), with: .color(palette.sun.opacity(0.85)))
            ctx.fill(Path(ellipseIn: CGRect(x: moonCenter.x - 10, y: moonCenter.y - 22, width: 32, height: 32)), with: .color(skyTop))
            let stars: [(CGFloat, CGFloat, CGFloat)] = [
                (0.14, 0.14, 2.2), (0.84, 0.16, 2.5), (0.28, 0.24, 1.8), (0.72, 0.27, 2.0), (0.90, 0.25, 1.6),
            ]
            for (sx, sy, sr) in stars {
                let cx = w * sx
                let cy = max(68, h * sy)
                ctx.fill(Path(ellipseIn: CGRect(x: cx - sr, y: cy - sr, width: sr * 2, height: sr * 2)), with: .color(palette.ink.opacity(0.28)))
            }
        } else {
            let glowRect = CGRect(x: celestialX - 46, y: celestialY - 46, width: 92, height: 92)
            ctx.fill(
                Path(ellipseIn: glowRect),
                with: .radialGradient(
                    Gradient(colors: [palette.sun.opacity(0.26), palette.sun.opacity(0)]),
                    center: CGPoint(x: celestialX, y: celestialY),
                    startRadius: 8,
                    endRadius: 46
                )
            )
            ctx.fill(Path(ellipseIn: CGRect(x: celestialX - 18, y: celestialY - 18, width: 36, height: 36)), with: .color(palette.sun.opacity(0.88)))
        }

        // Two slow drifting clouds positioned safely below Dynamic Island.
        let cloudColor = palette.isDark ? Color.white.opacity(0.08) : Color.white.opacity(0.65)
        let c1x = CGFloat(((t / 92.0).truncatingRemainder(dividingBy: 1.0)) * Double(w + 180)) - 90
        let c2x = CGFloat((((t / 118.0) + 0.55).truncatingRemainder(dividingBy: 1.0)) * Double(w + 180)) - 90
        drawCloud(in: &ctx, center: CGPoint(x: c1x, y: max(118, h * 0.22)), scale: 1.0, color: cloudColor)
        drawCloud(in: &ctx, center: CGPoint(x: c2x, y: max(152, h * 0.30)), scale: 0.78, color: cloudColor.opacity(0.85))

        // Three layered hills matching Android `WelcomeGarden.kt` ridge() formula.
        let hills: [(base: CGFloat, amp: CGFloat, waves: CGFloat, phase: CGFloat, color: Color)] = [
            (132, 26, 1.1, 0.15, palette.soft.opacity(palette.isDark ? 0.45 : 0.75)),
            (88, 19, 0.85, 0.55, palette.tint.opacity(palette.isDark ? 0.24 : 0.22)),
            (42, 12, 1.3, 0.30, palette.tint.opacity(palette.isDark ? 0.36 : 0.34)),
        ]

        for (idx, hill) in hills.enumerated() {
            var path = Path()
            let steps = 40
            path.move(to: CGPoint(x: 0, y: h))
            for i in 0...steps {
                let fx = CGFloat(i) / CGFloat(steps)
                let x = fx * w
                let y = h - (hill.base + hill.amp * (0.5 + 0.5 * sin(2 * .pi * (fx * hill.waves + hill.phase))))
                path.addLine(to: CGPoint(x: x, y: y))
            }
            path.addLine(to: CGPoint(x: w, y: h))
            path.closeSubpath()
            ctx.fill(path, with: .color(hill.color))

            if idx == 1 || idx == 2 {
                let positions: [CGFloat] = idx == 1 ? [0.12, 0.84] : [0.06, 0.93]
                for fx in positions {
                    let x = fx * w
                    let y = h - (hill.base + hill.amp * (0.5 + 0.5 * sin(2 * .pi * (fx * hill.waves + hill.phase))))
                    let sway = CGFloat(sin(t * 1.4 + Double(fx * 9))) * 2.5 + tappedSide * 5.0
                    drawSprout(in: &ctx, base: CGPoint(x: x, y: y + 2), sway: sway, scale: idx == 2 ? 1.05 : 0.85)
                }
            }
        }
    }

    private func drawCloud(in ctx: inout GraphicsContext, center: CGPoint, scale: CGFloat, color: Color) {
        let w: CGFloat = 78 * scale
        let h: CGFloat = 24 * scale
        let base = CGRect(x: center.x - w / 2, y: center.y - h / 2, width: w, height: h)
        ctx.fill(Path(roundedRect: base, cornerRadius: h / 2), with: .color(color))
        ctx.fill(Path(ellipseIn: CGRect(x: center.x - 24 * scale, y: center.y - 20 * scale, width: 32 * scale, height: 28 * scale)), with: .color(color))
        ctx.fill(Path(ellipseIn: CGRect(x: center.x - 4 * scale, y: center.y - 17 * scale, width: 28 * scale, height: 24 * scale)), with: .color(color))
    }

    private func drawSprout(in ctx: inout GraphicsContext, base: CGPoint, sway: CGFloat, scale: CGFloat) {
        var stem = Path()
        stem.move(to: base)
        stem.addQuadCurve(to: CGPoint(x: base.x + sway, y: base.y - 16 * scale), control: CGPoint(x: base.x + sway * 0.4, y: base.y - 8 * scale))
        ctx.stroke(stem, with: .color(palette.leaf), style: StrokeStyle(lineWidth: 2.2 * scale, lineCap: .round))

        let tip = CGPoint(x: base.x + sway, y: base.y - 16 * scale)
        ctx.fill(Path(ellipseIn: CGRect(x: tip.x - 10 * scale, y: tip.y - 5 * scale, width: 10 * scale, height: 6 * scale)), with: .color(palette.leaf2))
        ctx.fill(Path(ellipseIn: CGRect(x: tip.x, y: tip.y - 6 * scale, width: 10 * scale, height: 6 * scale)), with: .color(palette.leaf))
    }
}
