import SwiftUI

/// Full-bleed living Welcome Garden extending seamlessly behind the Dynamic Island & Notch on Frame 0 (zero blink).
/// Draws time-of-day sun/moon + stars, drifting clouds, 3 layered sage hills, and swaying sprouts.
public struct WelcomeGardenView: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    public init() {}

    public var body: some View {
        TimelineView(.animation(minimumInterval: reduceMotion ? 60 : (1.0 / 60.0), paused: reduceMotion)) { timeline in
            Canvas { ctx, size in
                drawGarden(ctx: &ctx, size: size, now: timeline.date)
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

        // Sun or Moon positioned organically well clear of the Dynamic Island center pill (offset left/right).
        let celestialY = max(92, h * 0.18)
        let progress = isNight
            ? ((fractionalHour >= 18 ? fractionalHour - 18 : fractionalHour + 6) / 12.0)
            : ((fractionalHour - 6.0) / 12.0)
        // Avoid sitting directly behind the center Dynamic Island pill by biasing into left/right sky thirds.
        let rawX = w * (0.14 + 0.72 * min(1, max(0, progress)))
        let centerBand = (w * 0.36)...(w * 0.64)
        let celestialX = centerBand.contains(rawX) ? (rawX < w * 0.5 ? w * 0.24 : w * 0.78) : rawX

        if isNight {
            // Crescent moon + subtle calm stars.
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
            // Warm sun halo + disc.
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

        // Two slow drifting clouds (90s cycle) positioned safely below Dynamic Island.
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

            // Swaying sprouts anchored on each ridge.
            if idx == 1 || idx == 2 {
                let positions: [CGFloat] = idx == 1 ? [0.12, 0.84] : [0.06, 0.93]
                for fx in positions {
                    let x = fx * w
                    let y = h - (hill.base + hill.amp * (0.5 + 0.5 * sin(2 * .pi * (fx * hill.waves + hill.phase))))
                    let sway = CGFloat(sin(t * 1.4 + Double(fx * 9))) * 2.5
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
