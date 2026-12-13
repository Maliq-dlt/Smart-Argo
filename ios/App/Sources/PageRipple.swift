import SwiftUI

/// The page answers what happens on it, as Liquid Glass UI's pages do. Two waves, each played once, never on a loop:
///
/// - `play`, the island arriving (glass-gather.ts, MIT): for 0.36 s the screen around the point is drawn in towards it
///   and softens in a ring, then it lets go in 0.22 s while one crest runs out for 1.1 s.
/// - `sweep`, a watering note saved (glass-sweep.ts, `from: 'center'`): the page leans towards the button and snaps
///   back in 0.7 s while one ring crosses the whole screen in 3.4 s with a band of colour, a bright line, specks of light
///   in its wake and a glow left on the screen's edges.
///
/// iOS 17+ (a Metal layer effect, PageRipple.metal); before that the island keeps its own plain ring and the sweep is
/// heard, not seen. Android runs the same numbers (PageRipple.kt).
@MainActor final class PageRipple: ObservableObject {
    struct Wave {
        let lean, release, run, hold: Double
        let crest, trough, wake: Float
        /// Nil: the arrival's ring width, from its reach.
        let width: Double?
        let band: Float
        var total: Double { lean + max(run, release) }
    }

    static let arrive = Wave(lean: 0.36, release: 0.22, run: 1.1, hold: 1, crest: 22, trough: 8, wake: 14, width: nil, band: 0)
    /// glass-sweep.ts: hold 1.35, snap 700 ms, lens 20.4 × 90, blur 10.8, band strength 0.6, travel 3.43 s.
    static let sweep = Wave(lean: 0.36, release: 0.7, run: 3.43, hold: 1.35, crest: 20.4, trough: 8, wake: 10.8, width: 45, band: 0.6)
    static let lean = 0.36
    private static let ramp = 0.14

    @Published private(set) var start: Date?
    private var wave = arrive
    private var point = CGPoint.zero
    private var size = CGSize(width: 420, height: 420)
    private var tint = SIMD3<Float>(0, 0, 0)

    var supported: Bool { if #available(iOS 17, *) { true } else { false } }

    /// The island arriving at `point` on a screen `width` wide. It never cuts a sweep short.
    // ponytail: the arrival measures its field by the screen's width (a phone held upright); pass the size for iPad landscape.
    func play(at point: CGPoint, width: CGFloat) {
        if let start, wave.band > 0, Date().timeIntervalSince(start) < wave.total { return }
        run(Self.arrive, at: point, size: CGSize(width: width, height: width), color: .clear)
    }

    /// A watering note saved by the button at `point` on a screen of `size`; `color` fills the band, specks and glow.
    func sweep(at point: CGPoint, size: CGSize, color: Color) {
        run(Self.sweep, at: point, size: size, color: color)
    }

    private func run(_ kind: Wave, at point: CGPoint, size: CGSize, color: Color) {
        guard supported else { return }
        wave = kind
        self.point = point
        self.size = size
        let rgb = UIColor(color).cgColor.converted(to: CGColorSpace(name: CGColorSpace.sRGB)!, intent: .defaultIntent, options: nil)?.components ?? [0, 0, 0]
        tint = SIMD3(Float(rgb[0]), Float(rgb.count > 2 ? rgb[1] : rgb[0]), Float(rgb.count > 2 ? rgb[2] : rgb[0]))
        let begun = Date()
        start = begun
        Task { [weak self] in
            try? await Task.sleep(nanoseconds: UInt64(kind.total * 1_000_000_000))
            if self?.start == begun { self?.start = nil }
        }
    }

    /// The shader's arguments at `date`, or nil when the page is flat. Lengths in points, the kit's CSS px.
    // ponytail: time follows the clock, so a first frame held up while Metal builds the pipeline lets the wave jump
    // ahead (Android steps time per frame and warms the shader for this). If it shows on a device, warm it with
    // Shader.compile(as:) (iOS 18) or step the time per frame.
    @available(iOS 17, *)
    fileprivate func shader(at date: Date) -> Shader? {
        guard let start else { return nil }
        let t = date.timeIntervalSince(start)
        let w = wave
        guard t >= 0, t < w.total else { return nil }
        let span = Double(min(420, min(size.width, size.height)))
        let width: Double = w.width ?? 1.15 * span * 0.5 / sqrt(28)
        let corners = [CGPoint.zero, CGPoint(x: size.width, y: 0), CGPoint(x: 0, y: size.height), CGPoint(x: size.width, y: size.height)]
        let far = corners.map { Double(hypot($0.x - point.x, $0.y - point.y)) }.max()! + 3 * width
        let reach: Double = w.width == nil ? 1.15 * span : far / 0.6
        let p = t / w.lean
        let gather = w.hold * (t < w.lean ? p * p * (3 - 2 * p) * p : pow(max(0, 1 - (t - w.lean) / w.release), 2))
        let k = min(max((t - w.lean) / w.run, 0), 1)
        let ring = t < w.lean ? 0 : pow(1 - k, 1.2) * min(1, (t - w.lean) / Self.ramp)
        let front: Double = w.width == nil ? reach * (0.08 + 0.92 * (1 - pow(1 - k, 2.4))) : 12 + (far - 12) * Self.travel(k)
        let after = w.width == nil ? 0 : 1.0
        let glow = after * Self.smooth(0.08, 0.3, k) * pow(1 - k, 1.5)
        let specks = after * Self.smooth(0.02, 0.15, k) * pow(1 - k, 1.2)
        return ShaderLibrary.pageRipple(
            .float2(point), .float2(size), .float(span), .float(reach), .float(min(1, span / 600)), .float(gather),
            .float(front), .float(width), .float(ring), .float3(w.crest, w.trough, w.wake),
            .float4(tint.x, tint.y, tint.z, w.band * 0.4), .float2(glow, specks))
    }

    private static func smooth(_ a: Double, _ b: Double, _ x: Double) -> Double {
        let s = min(max((x - a) / (b - a), 0), 1)
        return s * s * (3 - 2 * s)
    }

    /// cubic-bezier(.22, 1, .36, 1) at `x`, solved for its time by a few Newton steps.
    private static func travel(_ x: Double) -> Double {
        let (x1, y1, x2, y2) = (0.22, 1.0, 0.36, 1.0)
        func bez(_ s: Double, _ a: Double, _ b: Double) -> Double { 3 * (1 - s) * (1 - s) * s * a + 3 * (1 - s) * s * s * b + s * s * s }
        var s = x
        for _ in 0..<8 {
            let dx = 3 * (1 - s) * (1 - s) * x1 + 6 * (1 - s) * s * (x2 - x1) + 3 * s * s * (1 - x2)
            if abs(dx) < 1e-6 { break }
            s = min(max(s - (bez(s, x1, x2) - x) / dx, 0), 1)
        }
        return bez(s, y1, y2)
    }
}

private struct PageRippleEffect: ViewModifier {
    @ObservedObject var ripple: PageRipple

    func body(content: Content) -> some View {
        if #available(iOS 17, *) {
            TimelineView(.animation(paused: ripple.start == nil)) { context in
                let shader = ripple.shader(at: context.date)
                content.layerEffect(shader ?? ShaderLibrary.pageRipple(.float2(0, 0), .float2(1, 1), .float(1), .float(1), .float(0),
                                                                      .float(0), .float(0), .float(1), .float(0), .float3(0, 0, 0),
                                                                      .float4(0, 0, 0, 0), .float2(0, 0)),
                                    maxSampleOffset: CGSize(width: 48, height: 48), isEnabled: shader != nil)
            }
        } else {
            content
        }
    }
}

extension View {
    /// The screens' layer, for the island's ripple and the watering sweep to run through.
    func pageRipple(_ ripple: PageRipple) -> some View { modifier(PageRippleEffect(ripple: ripple)) }
}
