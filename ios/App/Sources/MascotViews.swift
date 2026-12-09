import SwiftUI
import TaneCore

/// Exact facial states shared by Nagi and Ritsu (parity with Android `Mascots.kt`).
public enum MascotFace: Equatable, Sendable {
    case neutral, happy, sad, closed, surprised, focus, worried, hidden, peek

    public var spokenLabel: String {
        switch self {
        case .neutral: return "Tenang"
        case .happy: return "Senang"
        case .sad: return "Sedih"
        case .closed: return "Mata tertutup"
        case .surprised: return "Kaget"
        case .focus: return "Memperhatikan"
        case .worried: return "Khawatir"
        case .hidden: return "Menjaga sandi"
        case .peek: return "Mengintip"
        }
    }
}

private struct MascotInk {
    let face, eye, hatA, hatB, weave, brim, stem, leafA, leafB, drop, dropDeep, shine, shadow: Color

    static let light = MascotInk(
        face: Color(hex: 0x1B2A20), eye: Color(hex: 0xF3F5EE),
        hatA: Color(hex: 0x2F5A3C), hatB: Color(hex: 0x3C6A47),
        weave: Color(hex: 0x4B7A45, alpha: 0.75), brim: Color(hex: 0xC3DF95),
        stem: Color(hex: 0x4D7A3E), leafA: Color(hex: 0x6E9A52), leafB: Color(hex: 0xC3DF95),
        drop: Color(hex: 0x2E6E84), dropDeep: Color(hex: 0x245A6C), shine: Color(hex: 0x9CC3CF),
        shadow: Color(hex: 0x18211B, alpha: 0.12)
    )

    static let dark = MascotInk(
        face: Color(hex: 0x4A574E), eye: Color(hex: 0xF3F5EE),
        hatA: Color(hex: 0x7E9C78), hatB: Color(hex: 0x90AE89),
        weave: Color(hex: 0xB3CBA8, alpha: 0.75), brim: Color(hex: 0xE4F2C9),
        stem: Color(hex: 0x9DB78E), leafA: Color(hex: 0xA9C495), leafB: Color(hex: 0xE4F2C9),
        drop: Color(hex: 0x5A9BB2), dropDeep: Color(hex: 0x477F94), shine: Color(hex: 0xC6E2EA),
        shadow: Color(hex: 0x000000, alpha: 0.40)
    )
}

private struct MascotPose: Equatable, VectorArithmetic {
    var open: CGFloat = 1
    var w: CGFloat = 11
    var h: CGFloat = 19
    var dx: CGFloat = 0
    var dy: CGFloat = 0
    var brow: CGFloat = 0
    var arcEnd: CGFloat = 2
    var arcMid: CGFloat = 2
    var lift: CGFloat = 0
    var tilt: CGFloat = 0
    var stretch: CGFloat = 1
    var hat: CGFloat = 0

    static let zero = MascotPose(open: 0, w: 0, h: 0, dx: 0, dy: 0, brow: 0, arcEnd: 0, arcMid: 0, lift: 0, tilt: 0, stretch: 0, hat: 0)

    static func + (lhs: MascotPose, rhs: MascotPose) -> MascotPose {
        MascotPose(
            open: lhs.open + rhs.open, w: lhs.w + rhs.w, h: lhs.h + rhs.h,
            dx: lhs.dx + rhs.dx, dy: lhs.dy + rhs.dy, brow: lhs.brow + rhs.brow,
            arcEnd: lhs.arcEnd + rhs.arcEnd, arcMid: lhs.arcMid + rhs.arcMid,
            lift: lhs.lift + rhs.lift, tilt: lhs.tilt + rhs.tilt,
            stretch: lhs.stretch + rhs.stretch, hat: lhs.hat + rhs.hat
        )
    }

    static func - (lhs: MascotPose, rhs: MascotPose) -> MascotPose {
        MascotPose(
            open: lhs.open - rhs.open, w: lhs.w - rhs.w, h: lhs.h - rhs.h,
            dx: lhs.dx - rhs.dx, dy: lhs.dy - rhs.dy, brow: lhs.brow - rhs.brow,
            arcEnd: lhs.arcEnd - rhs.arcEnd, arcMid: lhs.arcMid - rhs.arcMid,
            lift: lhs.lift - rhs.lift, tilt: lhs.tilt - rhs.tilt,
            stretch: lhs.stretch - rhs.stretch, hat: lhs.hat - rhs.hat
        )
    }

    mutating func scale(by rhs: Double) {
        let s = CGFloat(rhs)
        open *= s; w *= s; h *= s; dx *= s; dy *= s; brow *= s
        arcEnd *= s; arcMid *= s; lift *= s; tilt *= s; stretch *= s; hat *= s
    }

    var magnitudeSquared: Double {
        let vals: [CGFloat] = [open, w, h, dx, dy, brow, arcEnd, arcMid, lift, tilt, stretch, hat]
        return vals.reduce(0.0) { $0 + Double($1 * $1) }
    }

    static func eyes(_ face: MascotFace) -> MascotPose {
        switch face {
        case .neutral: return MascotPose()
        case .happy: return MascotPose(open: 0, arcEnd: 4, arcMid: -9)
        case .sad: return MascotPose(h: 16, dy: 3, brow: -1)
        case .closed, .hidden: return MascotPose(open: 0, arcEnd: 0, arcMid: 7)
        case .surprised: return MascotPose(w: 14, h: 23)
        case .focus, .peek: return MascotPose(h: 12, dx: 4, dy: 2)
        case .worried: return MascotPose(h: 18, dy: 1, brow: 1)
        }
    }

    static func nagi(_ face: MascotFace) -> MascotPose {
        var p = eyes(face)
        switch face {
        case .happy: p.lift = -5; p.tilt = -7
        case .sad: p.lift = 3; p.tilt = 8; p.stretch = 0.96
        case .surprised: p.lift = -2; p.stretch = 1.05
        case .closed: p.tilt = 4
        case .worried: p.tilt = 5
        case .focus: p.tilt = 3
        case .peek: p.tilt = -5; p.hat = 6
        case .hidden: p.hat = 28
        case .neutral: break
        }
        return p
    }

    static func ritsu(_ face: MascotFace) -> MascotPose {
        var p = eyes(face)
        switch face {
        case .happy: p.lift = -6; p.stretch = 1.03
        case .sad: p.lift = 4; p.stretch = 0.93
        case .surprised: p.lift = -3; p.stretch = 1.07
        case .focus, .peek: p.tilt = 5
        case .worried: p.tilt = -4
        case .closed, .hidden: p.stretch = 0.97
        case .neutral: break
        }
        return p
    }
}

/// Exact brand-sheet geometry (`v2.html`, 240-unit grid) shared across Nagi, Ritsu, BrandMark, and PlayStage.
enum MascotGeometry {
    static func nagiFace() -> Path {
        var p = Path()
        p.move(to: CGPoint(x: 72, y: 132))
        p.addCurve(to: CGPoint(x: 120, y: 92), control1: CGPoint(x: 72, y: 104), control2: CGPoint(x: 94, y: 92))
        p.addCurve(to: CGPoint(x: 168, y: 132), control1: CGPoint(x: 146, y: 92), control2: CGPoint(x: 168, y: 104))
        p.addCurve(to: CGPoint(x: 120, y: 180), control1: CGPoint(x: 168, y: 162), control2: CGPoint(x: 148, y: 180))
        p.addCurve(to: CGPoint(x: 72, y: 132), control1: CGPoint(x: 92, y: 180), control2: CGPoint(x: 72, y: 162))
        p.closeSubpath()
        return p
    }

    static func hatLeft() -> Path {
        var p = Path()
        p.move(to: CGPoint(x: 34, y: 112))
        p.addQuadCurve(to: CGPoint(x: 206, y: 106), control: CGPoint(x: 120, y: 136))
        p.addLine(to: CGPoint(x: 120, y: 52))
        p.closeSubpath()
        return p
    }

    static func hatRight() -> Path {
        var p = Path()
        p.move(to: CGPoint(x: 120, y: 52))
        p.addLine(to: CGPoint(x: 206, y: 106))
        p.addQuadCurve(to: CGPoint(x: 120, y: 124), control: CGPoint(x: 164, y: 122))
        p.closeSubpath()
        return p
    }

    static func hatWeave() -> Path {
        var p = Path()
        p.move(to: CGPoint(x: 120, y: 52)); p.addLine(to: CGPoint(x: 82, y: 120))
        p.move(to: CGPoint(x: 120, y: 52)); p.addLine(to: CGPoint(x: 158, y: 121))
        p.move(to: CGPoint(x: 120, y: 52)); p.addLine(to: CGPoint(x: 101, y: 123))
        return p
    }

    static func hatBrim() -> Path {
        var p = Path()
        p.move(to: CGPoint(x: 40, y: 113))
        p.addQuadCurve(to: CGPoint(x: 200, y: 108), control: CGPoint(x: 120, y: 135))
        return p
    }

    static func sproutStem() -> Path {
        var p = Path()
        p.move(to: CGPoint(x: 120, y: 53))
        p.addCurve(to: CGPoint(x: 124, y: 36), control1: CGPoint(x: 120, y: 46), control2: CGPoint(x: 121, y: 41))
        return p
    }

    static func sproutLeft() -> Path {
        var p = Path()
        p.move(to: CGPoint(x: 123, y: 38))
        p.addCurve(to: CGPoint(x: 99, y: 38), control1: CGPoint(x: 113, y: 29), control2: CGPoint(x: 103, y: 31))
        p.addCurve(to: CGPoint(x: 123, y: 38), control1: CGPoint(x: 107, y: 43), control2: CGPoint(x: 116, y: 43))
        p.closeSubpath()
        return p
    }

    static func sproutRight() -> Path {
        var p = Path()
        p.move(to: CGPoint(x: 124, y: 36))
        p.addCurve(to: CGPoint(x: 147, y: 27), control1: CGPoint(x: 129, y: 25), control2: CGPoint(x: 140, y: 22))
        p.addCurve(to: CGPoint(x: 124, y: 36), control1: CGPoint(x: 143, y: 36), control2: CGPoint(x: 133, y: 40))
        p.closeSubpath()
        return p
    }

    static func ritsuDrop() -> Path {
        var p = Path()
        p.move(to: CGPoint(x: 124, y: 34))
        p.addCurve(to: CGPoint(x: 178, y: 138), control1: CGPoint(x: 138, y: 66), control2: CGPoint(x: 178, y: 96))
        p.addCurve(to: CGPoint(x: 120, y: 194), control1: CGPoint(x: 178, y: 172), control2: CGPoint(x: 152, y: 194))
        p.addCurve(to: CGPoint(x: 62, y: 138), control1: CGPoint(x: 88, y: 194), control2: CGPoint(x: 62, y: 172))
        p.addCurve(to: CGPoint(x: 124, y: 34), control1: CGPoint(x: 62, y: 100), control2: CGPoint(x: 100, y: 70))
        p.closeSubpath()
        return p
    }

    static func ritsuDeep() -> Path {
        var p = Path()
        p.move(to: CGPoint(x: 64, y: 150))
        p.addCurve(to: CGPoint(x: 120, y: 194), control1: CGPoint(x: 72, y: 178), control2: CGPoint(x: 98, y: 194))
        p.addCurve(to: CGPoint(x: 177, y: 148), control1: CGPoint(x: 150, y: 194), control2: CGPoint(x: 172, y: 176))
        p.addCurve(to: CGPoint(x: 64, y: 150), control1: CGPoint(x: 150, y: 166), control2: CGPoint(x: 92, y: 168))
        p.closeSubpath()
        return p
    }

    static func ritsuShine() -> Path {
        var p = Path()
        p.move(to: CGPoint(x: 86, y: 116))
        p.addCurve(to: CGPoint(x: 120, y: 67), control1: CGPoint(x: 93, y: 96), control2: CGPoint(x: 107, y: 81))
        return p
    }

    fileprivate static func drawEye(
        in ctx: inout GraphicsContext,
        cx: CGFloat,
        cy: CGFloat,
        pose: MascotPose,
        dx: CGFloat,
        dy: CGFloat,
        right: Bool,
        blink: CGFloat,
        ink: Color,
        faceColor: Color
    ) {
        let x = cx + dx
        let y = cy + dy
        let openH = pose.h + (2.5 - pose.h) * blink

        if pose.open > 0.01 {
            let h = 4.5 + (openH - 4.5) * pose.open
            let r = min(pose.w, h) / 2
            let rect = CGRect(x: x - pose.w / 2, y: y - h / 2, width: pose.w, height: h)
            ctx.fill(Path(roundedRect: rect, cornerRadius: r), with: .color(ink.opacity(min(1, pose.open * 2))))
        }
        if pose.open < 0.99 {
            var arc = Path()
            arc.move(to: CGPoint(x: x - 6, y: y + pose.arcEnd))
            arc.addQuadCurve(to: CGPoint(x: x + 6, y: y + pose.arcEnd), control: CGPoint(x: x, y: y + pose.arcMid))
            ctx.stroke(arc, with: .color(ink.opacity(min(1, (1 - pose.open) * 2))), style: StrokeStyle(lineWidth: 4.5, lineCap: .round))
        }
        if abs(pose.brow) > 0.01 {
            let out: CGFloat = right ? 1 : -1
            let side: CGFloat = pose.brow < 0 ? out : -out
            let drop: CGFloat = pose.brow < 0 ? 14 : 13
            let depth = abs(pose.brow)
            var lid = Path()
            lid.move(to: CGPoint(x: x + side * 9, y: cy - 12))
            lid.addLine(to: CGPoint(x: x - side * 4, y: cy - 12))
            lid.addLine(to: CGPoint(x: x + side * 9, y: cy - 12 + drop * depth))
            lid.closeSubpath()
            ctx.fill(lid, with: .color(faceColor))
        }
    }

    static func drawNagi(
        in ctx: inout GraphicsContext,
        size: CGSize,
        face: MascotFace,
        lookX: CGFloat,
        lookY: CGFloat,
        blink: CGFloat,
        isDark: Bool,
        blush: CGFloat = 0
    ) {
        drawNagiPose(in: &ctx, size: size, pose: MascotPose.nagi(face), lookX: lookX, lookY: lookY, blink: blink, isDark: isDark, blush: blush)
    }

    fileprivate static func drawNagiPose(
        in ctx: inout GraphicsContext,
        size: CGSize,
        pose: MascotPose,
        lookX: CGFloat,
        lookY: CGFloat,
        blink: CGFloat,
        isDark: Bool,
        blush: CGFloat = 0
    ) {
        let ink = isDark ? MascotInk.dark : MascotInk.light
        let s = size.width / 188.0
        var c = ctx
        c.scaleBy(x: s, y: s)
        c.translateBy(x: -26, y: -16)

        c.fill(Path(ellipseIn: CGRect(x: 84, y: 179, width: 72, height: 8)), with: .color(ink.shadow))

        var body = c
        body.translateBy(x: 0, y: pose.lift)
        body.translateBy(x: 120, y: 180)
        body.scaleBy(x: 1, y: pose.stretch)
        body.translateBy(x: -120, y: -180)

        body.fill(nagiFace(), with: .color(ink.face))
        if blush > 0.01 {
            let blushColor = Color(hex: 0xE68A7E, alpha: 0.45 * blush)
            body.fill(Path(ellipseIn: CGRect(x: 84, y: 144, width: 16, height: 9)), with: .color(blushColor))
            body.fill(Path(ellipseIn: CGRect(x: 140, y: 142, width: 16, height: 9)), with: .color(blushColor))
        }
        let dx = pose.dx + lookX * 5.0
        let dy = pose.dy + (lookY < 0 ? lookY * 3.2 : lookY * 4.2)
        drawEye(in: &body, cx: 104.5, cy: 135.5, pose: pose, dx: dx, dy: dy, right: false, blink: blink, ink: ink.eye, faceColor: ink.face)
        drawEye(in: &body, cx: 133.5, cy: 133.5, pose: pose, dx: dx, dy: dy, right: true, blink: blink, ink: ink.eye, faceColor: ink.face)

        var hat = body
        hat.translateBy(x: 0, y: pose.hat)
        hat.translateBy(x: 120, y: 118)
        hat.rotate(by: .degrees(Double(pose.tilt)))
        hat.translateBy(x: -120, y: -118)

        hat.fill(hatLeft(), with: .color(ink.hatA))
        hat.fill(hatRight(), with: .color(ink.hatB))
        hat.stroke(hatWeave(), with: .color(ink.weave), lineWidth: 1.6)
        hat.stroke(hatBrim(), with: .color(ink.brim), style: StrokeStyle(lineWidth: 3.0, lineCap: .round))
        hat.stroke(sproutStem(), with: .color(ink.stem), style: StrokeStyle(lineWidth: 3.2, lineCap: .round))
        hat.fill(sproutLeft(), with: .color(ink.leafA))
        hat.fill(sproutRight(), with: .color(ink.leafB))
    }

    static func drawRitsu(
        in ctx: inout GraphicsContext,
        size: CGSize,
        face: MascotFace,
        lookX: CGFloat,
        lookY: CGFloat,
        blink: CGFloat,
        isDark: Bool,
        blush: CGFloat = 0
    ) {
        drawRitsuPose(in: &ctx, size: size, pose: MascotPose.ritsu(face), lookX: lookX, lookY: lookY, blink: blink, isDark: isDark, blush: blush)
    }

    fileprivate static func drawRitsuPose(
        in ctx: inout GraphicsContext,
        size: CGSize,
        pose: MascotPose,
        lookX: CGFloat,
        lookY: CGFloat,
        blink: CGFloat,
        isDark: Bool,
        blush: CGFloat = 0
    ) {
        let ink = isDark ? MascotInk.dark : MascotInk.light
        let s = size.width / 152.0
        var c = ctx
        c.scaleBy(x: s, y: s)
        c.translateBy(x: -44, y: -14)

        c.fill(Path(ellipseIn: CGRect(x: 84, y: 192, width: 72, height: 8)), with: .color(ink.shadow))

        var body = c
        body.translateBy(x: 0, y: pose.lift)
        body.translateBy(x: 120, y: 194)
        body.rotate(by: .degrees(Double(pose.tilt)))
        body.scaleBy(x: 2 - pose.stretch, y: pose.stretch)
        body.translateBy(x: -120, y: -194)

        body.fill(ritsuDrop(), with: .color(ink.drop))
        body.fill(ritsuDeep(), with: .color(ink.dropDeep))
        let shineAlpha = 0.75 + 0.35 * min(0, pose.brow)
        body.stroke(ritsuShine(), with: .color(ink.shine.opacity(shineAlpha)), style: StrokeStyle(lineWidth: 5.0, lineCap: .round))
        body.fill(Path(ellipseIn: CGRect(x: 79.5, y: 129.5, width: 9, height: 9)), with: .color(ink.shine.opacity(0.6)))

        if blush > 0.01 {
            let blushColor = Color(hex: 0xF29E94, alpha: 0.45 * blush)
            body.fill(Path(ellipseIn: CGRect(x: 96, y: 145, width: 15, height: 8)), with: .color(blushColor))
            body.fill(Path(ellipseIn: CGRect(x: 147, y: 143, width: 15, height: 8)), with: .color(blushColor))
        }

        let dx = pose.dx + lookX * 5.0
        let dy = pose.dy + (lookY < 0 ? lookY * 3.2 : lookY * 4.2)
        drawEye(in: &body, cx: 117.5, cy: 136, pose: pose, dx: dx, dy: dy, right: false, blink: blink, ink: ink.eye, faceColor: ink.drop)
        drawEye(in: &body, cx: 142.5, cy: 134, pose: pose, dx: dx, dy: dy, right: true, blink: blink, ink: ink.eye, faceColor: ink.drop)
    }
}

/// Frame-interpolated Canvas wrapper so facial morphs, caping slides, eye tracking, and blinks ease at 60/120Hz with zero snap.
private nonisolated struct AnimatableMascotCanvas: View, Animatable {
    let isRitsu: Bool
    let isDark: Bool
    var pose: MascotPose
    var blink: CGFloat
    var lookX: CGFloat
    var lookY: CGFloat

    var animatableData: AnimatablePair<MascotPose, AnimatablePair<CGFloat, AnimatablePair<CGFloat, CGFloat>>> {
        get { AnimatablePair(pose, AnimatablePair(blink, AnimatablePair(lookX, lookY))) }
        set {
            pose = newValue.first
            blink = newValue.second.first
            lookX = newValue.second.second.first
            lookY = newValue.second.second.second
        }
    }

    var body: some View {
        Canvas { context, size in
            var ctx = context
            if isRitsu {
                MascotGeometry.drawRitsuPose(in: &ctx, size: size, pose: pose, lookX: lookX, lookY: lookY, blink: blink, isDark: isDark)
            } else {
                MascotGeometry.drawNagiPose(in: &ctx, size: size, pose: pose, lookX: lookX, lookY: lookY, blink: blink, isDark: isDark)
            }
        }
    }
}

/// Interactive Nagi mascot with organic blink, tap-to-cheer, double-tap ask, and rubber-band pull.
public struct NagiView: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    let face: MascotFace
    let lookX: CGFloat
    let lookY: CGFloat
    let interactive: Bool
    let draggable: Bool
    let onTap: (() -> Void)?
    let onDoubleTap: (() -> Void)?

    @State private var cheering = false
    @State private var dragOffset: CGSize = .zero
    @State private var blinkProgress: CGFloat = 0

    public init(
        face: MascotFace = .neutral,
        lookX: CGFloat = 0,
        lookY: CGFloat = 0,
        interactive: Bool = true,
        draggable: Bool = true,
        onTap: (() -> Void)? = nil,
        onDoubleTap: (() -> Void)? = nil
    ) {
        self.face = face
        self.lookX = lookX
        self.lookY = lookY
        self.interactive = interactive
        self.draggable = draggable
        self.onTap = onTap
        self.onDoubleTap = onDoubleTap
    }

    private var activeFace: MascotFace {
        (cheering || dragOffset != .zero) ? .happy : face
    }

    public var body: some View {
        AnimatableMascotCanvas(
            isRitsu: false,
            isDark: palette.isDark,
            pose: MascotPose.nagi(activeFace),
            blink: blinkProgress,
            lookX: lookX,
            lookY: lookY
        )
        .animation(reduceMotion ? nil : .easeInOut(duration: 0.28), value: activeFace)
        .animation(reduceMotion ? nil : .easeInOut(duration: 0.20), value: lookX)
        .animation(reduceMotion ? nil : .easeInOut(duration: 0.20), value: lookY)
        .aspectRatio(188.0 / 174.0, contentMode: .fit)
        .offset(dragOffset)
        .gesture(dragGesture, including: (interactive && draggable) ? .all : .subviews)
        .onTapGesture(count: 2) {
            guard interactive else { return }
            TaneHaptics.press()
            triggerCheer()
            onDoubleTap?()
        }
        .onTapGesture {
            guard interactive else { return }
            TaneHaptics.tick()
            triggerCheer()
            onTap?()
        }
        .task(id: reduceMotion) {
            guard !reduceMotion else { blinkProgress = 0; return }
            while !Task.isCancelled {
                try? await Task.sleep(for: .milliseconds(Int.random(in: 3200...6200)))
                guard !Task.isCancelled else { break }
                withAnimation(.easeIn(duration: 0.10)) { blinkProgress = 1 }
                try? await Task.sleep(for: .milliseconds(105))
                withAnimation(.easeOut(duration: 0.14)) { blinkProgress = 0 }
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Nagi")
        .accessibilityValue(activeFace.spokenLabel)
    }

    private var dragGesture: some Gesture {
        DragGesture(minimumDistance: 8)
            .onChanged { value in
                guard !reduceMotion else { return }
                let rx = TaneMotion.rubberband(overshoot: value.translation.width, dimension: 56)
                let ry = TaneMotion.rubberband(overshoot: value.translation.height, dimension: 56)
                dragOffset = CGSize(width: rx, height: ry)
            }
            .onEnded { _ in
                withAnimation(TaneMotion.element(reduced: reduceMotion)) {
                    dragOffset = .zero
                }
            }
    }

    private func triggerCheer() {
        cheering = true
        Task {
            try? await Task.sleep(for: .milliseconds(900))
            cheering = false
        }
    }
}

/// Interactive Ritsu water-drop mascot matching Android `Mascots.kt`.
public struct RitsuView: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    let face: MascotFace
    let lookX: CGFloat
    let lookY: CGFloat
    let interactive: Bool
    let onTap: (() -> Void)?
    let onDoubleTap: (() -> Void)?

    @State private var cheering = false
    @State private var dragOffset: CGSize = .zero
    @State private var blinkProgress: CGFloat = 0

    public init(
        face: MascotFace = .neutral,
        lookX: CGFloat = 0,
        lookY: CGFloat = 0,
        interactive: Bool = true,
        onTap: (() -> Void)? = nil,
        onDoubleTap: (() -> Void)? = nil
    ) {
        self.face = face
        self.lookX = lookX
        self.lookY = lookY
        self.interactive = interactive
        self.onTap = onTap
        self.onDoubleTap = onDoubleTap
    }

    private var activeFace: MascotFace {
        (cheering || dragOffset != .zero) ? .happy : face
    }

    public var body: some View {
        AnimatableMascotCanvas(
            isRitsu: true,
            isDark: palette.isDark,
            pose: MascotPose.ritsu(activeFace),
            blink: blinkProgress,
            lookX: lookX,
            lookY: lookY
        )
        .animation(reduceMotion ? nil : .easeInOut(duration: 0.28), value: activeFace)
        .animation(reduceMotion ? nil : .easeInOut(duration: 0.20), value: lookX)
        .animation(reduceMotion ? nil : .easeInOut(duration: 0.20), value: lookY)
        .aspectRatio(152.0 / 190.0, contentMode: .fit)
        .offset(dragOffset)
        .gesture(
            DragGesture(minimumDistance: 8)
                .onChanged { value in
                    guard interactive, !reduceMotion else { return }
                    dragOffset = CGSize(
                        width: TaneMotion.rubberband(overshoot: value.translation.width, dimension: 52),
                        height: TaneMotion.rubberband(overshoot: value.translation.height, dimension: 52)
                    )
                }
                .onEnded { _ in
                    withAnimation(TaneMotion.element(reduced: reduceMotion)) { dragOffset = .zero }
                }
        )
        .onTapGesture(count: 2) {
            guard interactive else { return }
            TaneHaptics.press()
            triggerCheer()
            onDoubleTap?()
        }
        .onTapGesture {
            guard interactive else { return }
            TaneHaptics.tick()
            triggerCheer()
            onTap?()
        }
        .task(id: reduceMotion) {
            guard !reduceMotion else { blinkProgress = 0; return }
            while !Task.isCancelled {
                try? await Task.sleep(for: .milliseconds(Int.random(in: 3500...6800)))
                guard !Task.isCancelled else { break }
                withAnimation(.easeIn(duration: 0.10)) { blinkProgress = 1 }
                try? await Task.sleep(for: .milliseconds(105))
                withAnimation(.easeOut(duration: 0.14)) { blinkProgress = 0 }
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Ritsu")
        .accessibilityValue(activeFace.spokenLabel)
    }

    private func triggerCheer() {
        cheering = true
        Task {
            try? await Task.sleep(for: .milliseconds(900))
            cheering = false
        }
    }
}

/// Compact Tane Caping BrandMark matching Android `BrandMark`.
public struct BrandMarkView: View {
    @Environment(\.tanePalette) private var palette
    public init() {}

    public var body: some View {
        NagiView(face: .neutral, interactive: false, draggable: false)
            .accessibilityLabel("Logo Tane")
    }
}

/// Draggable Floating Nagi perched cleanly above the tab bar and respecting Dynamic Island top safe area.
/// Uses Apple velocity projection (`TaneMotion.project`) to snap fluidly to the nearest horizontal edge.
public struct FloatingNagiPerch: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    let face: MascotFace
    let bubbleText: String?
    let onTap: () -> Void
    let onAsk: () -> Void

    @State private var dockedRight = true
    @State private var verticalOffset: CGFloat = 0
    @GestureState private var dragDelta: CGSize = .zero

    public init(face: MascotFace, bubbleText: String?, onTap: @escaping () -> Void, onAsk: @escaping () -> Void) {
        self.face = face
        self.bubbleText = bubbleText
        self.onTap = onTap
        self.onAsk = onAsk
    }

    public var body: some View {
        GeometryReader { geo in
            let metrics = IslandMetrics(insets: geo.safeAreaInsets)
            let maxUp = max(0, geo.size.height - metrics.chromeTopInset - 220)
            let clampedY = max(-maxUp, min(0, verticalOffset + dragDelta.height))

            HStack(alignment: .bottom, spacing: 8) {
                if dockedRight { Spacer(minLength: 0) }

                if dockedRight, let bubbleText {
                    bubble(bubbleText)
                }

                NagiView(face: face, lookX: dockedRight ? -0.35 : 0.35, interactive: true, draggable: false, onTap: onTap, onDoubleTap: onAsk)
                    .frame(width: 58)
                    .shadow(color: palette.shadow, radius: 10, y: 4)
                    .gesture(
                        DragGesture(minimumDistance: 6)
                            .updating($dragDelta) { value, state, _ in
                                state = value.translation
                            }
                            .onEnded { value in
                                let projectedX = value.predictedEndLocation.x
                                let nextRight = projectedX >= geo.size.width / 2
                                let projectedY = verticalOffset + value.predictedEndTranslation.height * 0.45
                                let nextY = max(-maxUp, min(0, projectedY))
                                TaneHaptics.tick()
                                withAnimation(TaneMotion.momentum(reduced: reduceMotion)) {
                                    dockedRight = nextRight
                                    verticalOffset = nextY
                                }
                            }
                    )

                if !dockedRight, let bubbleText {
                    bubble(bubbleText)
                }

                if !dockedRight { Spacer(minLength: 0) }
            }
            .padding(.horizontal, 14)
            .offset(x: dragDelta.width * 0.65, y: clampedY)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
            .padding(.bottom, 64)
        }
        .allowsHitTesting(true)
    }

    private func bubble(_ text: String) -> some View {
        Button {
            TaneHaptics.press()
            onAsk()
        } label: {
            Text(text)
                .font(TaneType.footnote)
                .foregroundStyle(palette.ink)
                .multilineTextAlignment(.leading)
                .lineLimit(3)
                .padding(.horizontal, 12)
                .padding(.vertical, 9)
                .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 16, style: .continuous)
                        .strokeBorder(palette.separator.opacity(0.6), lineWidth: 0.75)
                )
        }
        .buttonStyle(FluidPressButtonStyle())
        .frame(maxWidth: 215, alignment: dockedRight ? .trailing : .leading)
        .transition(.opacity.combined(with: .scale(scale: 0.92, anchor: dockedRight ? .bottomTrailing : .bottomLeading)))
    }
}
