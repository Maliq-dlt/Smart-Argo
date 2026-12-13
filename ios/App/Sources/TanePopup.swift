import SwiftUI
import TaneCore

// The shell resolves the actual button bounds above the scroll view. No global screen measurements.
private struct SurfaceRequest {
    let anchor: Anchor<CGRect>
    let trailing: Bool
    let height: CGFloat
    let opening: TaneOpening
    let selected: String?
    let dismiss: () -> Void
    let surface: AnyView
}

private struct SurfaceKey: PreferenceKey {
    static var defaultValue: SurfaceRequest? { nil }
    static func reduce(value: inout SurfaceRequest?, nextValue: () -> SurfaceRequest?) {
        value = nextValue() ?? value
    }
}

extension View {
    func taneSurfaceHost() -> some View {
        overlayPreferenceValue(SurfaceKey.self) { request in
            GlassSurface(request: request)
        }
    }
}

private struct ChoiceProgress: EnvironmentKey {
    static let defaultValue: CGFloat = 1
}

private extension EnvironmentValues {
    var choiceProgress: CGFloat {
        get { self[ChoiceProgress.self] }
        set { self[ChoiceProgress.self] = newValue }
    }
}

/// Join the control and the unfolding list just while the two surfaces separate.
private nonisolated struct SurfaceReveal: ViewModifier, Animatable {
    let fill: Color
    let kind: TaneOpening
    let trigger: CGSize
    let panel: CGSize
    let pivot: UnitPoint
    var progress: CGFloat

    var animatableData: CGFloat {
        get { progress }
        set { progress = newValue }
    }

    func body(content: Content) -> some View {
        let k = min(1, max(0, progress))
        let scale = kind.scale(trigger: trigger, panel: panel, progress: k)
        return content
            .environment(\.choiceProgress, kind == .stretch ? k : 1)
            .scaleEffect(x: scale.width, y: scale.height, anchor: pivot)
            .offset(y: (pivot.y == 0 ? -8 : 8) * (1 - k))
            .background {
                if kind == .stretch && k > 0 && k < 0.85 {
                    let x = panel.width * pivot.x
                    let y = pivot.y * panel.height
                    let gap: CGFloat = pivot.y == 0 ? -10 : 10
                    let width = min(42, trigger.width / 2, x, panel.width - x) * (1 - k / 0.85)
                    Path { path in
                        let waist = CGPoint(x: x, y: y + gap / 2)
                        path.move(to: CGPoint(x: x - width, y: y))
                        path.addQuadCurve(to: CGPoint(x: x - width, y: y + gap), control: waist)
                        path.addLine(to: CGPoint(x: x + width, y: y + gap))
                        path.addQuadCurve(to: CGPoint(x: x + width, y: y), control: waist)
                        path.closeSubpath()
                    }
                    .fill(fill)
                }
            }
            .opacity(min(1, Double(k) * 5))
    }
}

private struct GlassSurface: View {
    let request: SurfaceRequest?
    @Environment(\.tanePalette) private var palette
    @Environment(\.accessibilityReduceTransparency) private var opaque
    @Environment(\.dynamicTypeSize) private var type
    @Environment(\.taneStill) private var still

    var body: some View {
        GeometryReader { proxy in
            if let request {
                let button = proxy[request.anchor]
                let insets = proxy.safeAreaInsets
                let safe = CGRect(x: 12 + insets.leading, y: 12 + insets.top,
                                  width: max(1, proxy.size.width - 24 - insets.leading - insets.trailing),
                                  height: max(1, proxy.size.height - 24 - insets.top - insets.bottom))
                let frame = TaneMenuFrame(trigger: button, bounds: safe, trailing: request.trailing,
                                          height: type.isAccessibilitySize ? 390 : request.height,
                                          maxWidth: type.isAccessibilitySize || request.opening == .unfold ? 332 : 284)
                let pivot = UnitPoint(x: frame.pivotX, y: frame.above ? 1 : 0)
                let panel = CGSize(width: frame.rect.width, height: max(1, frame.rect.height - 8))
                let reveal = SurfaceReveal(fill: palette.raised, kind: request.opening, trigger: button.size, panel: panel, pivot: pivot, progress: 0)
                let shown = SurfaceReveal(fill: palette.raised, kind: request.opening, trigger: button.size, panel: panel, pivot: pivot, progress: 1)
                Color.clear.contentShape(Rectangle()).onTapGesture(perform: request.dismiss)
                    .accessibilityHidden(true)
                ScrollViewReader { reader in
                    ScrollView(showsIndicators: true) {
                        request.surface.frame(maxWidth: .infinity, alignment: .leading)
                    }
                    .onAppear {
                        if let selected = request.selected { reader.scrollTo(selected, anchor: .center) }
                    }
                }
                .padding(6)
                .frame(width: panel.width, height: panel.height)
                .taneGlass(in: RoundedRectangle(cornerRadius: 23, style: .continuous),
                           opaque: opaque, solid: palette.raised, edge: palette.barEdge)
                .shadow(color: palette.shadow, radius: 12, y: 5)
                .accessibilityElement(children: .contain)
                .accessibilityAddTraits(.isModal)
                .accessibilityAction(.escape, request.dismiss)
                .transition(still ? .identity : .modifier(active: reveal, identity: shown))
                .position(x: frame.rect.midX, y: frame.rect.midY + (frame.above ? -4 : 4))
            }
        }
    }
}

struct TaneSurfaceButton<Label: View, Content: View>: View {
    private let trailing: Bool
    private let height: CGFloat
    private let opening: TaneOpening
    private let selected: String?
    private let label: Label
    private let content: (@escaping () -> Void) -> Content
    @State private var open = false
    @Environment(\.taneStill) private var still

    init(trailing: Bool, height: CGFloat, opening: TaneOpening = .stretch, selected: String? = nil,
         @ViewBuilder label: () -> Label, @ViewBuilder content: @escaping (@escaping () -> Void) -> Content) {
        self.trailing = trailing
        self.height = height
        self.opening = opening
        self.selected = selected
        self.label = label()
        self.content = content
    }

    private func setOpen(_ value: Bool) {
        guard open != value else { return }
        if value { TaneSounds.play(.open) }
        let speed = value ? 11.0 : 26.0
        withAnimation(still ? nil : .interpolatingSpring(mass: 1, stiffness: speed * speed, damping: 2 * speed)) {
            open = value
        }
    }

    var body: some View {
        let dismiss = { setOpen(false) }
        let surface = open ? AnyView(content(dismiss)) : nil
        Button { setOpen(true) } label: { label.contentShape(Rectangle()) }
            .buttonStyle(TaneLiquidPressStyle())
            .anchorPreference(key: SurfaceKey.self, value: .bounds) { bounds in
                guard let surface else { return nil }
                return SurfaceRequest(anchor: bounds, trailing: trailing, height: height, opening: opening,
                                      selected: selected, dismiss: dismiss, surface: surface)
            }
            .onDisappear { open = false }
    }
}

struct TaneChoice: View {
    let title: String
    var detail: String? = nil
    var symbol: String? = nil
    var selected = false
    var order = 0
    let action: () -> Void
    @Environment(\.choiceProgress) private var progress
    @Environment(\.tanePalette) private var palette

    var body: some View {
        let k = SurfaceMotion.choiceReveal(order: order, progress: progress)
        Button {
            TaneHaptics.tick()
            action()
        } label: {
            HStack(spacing: 10) {
                if let symbol { Image(systemName: symbol).foregroundStyle(palette.tint) }
                VStack(alignment: .leading, spacing: 3) {
                    Text(title).font(selected ? TaneType.headline : TaneType.body)
                    if let detail { Text(detail).font(TaneType.footnote).foregroundStyle(palette.secondary) }
                }
                .multilineTextAlignment(.leading)
                Spacer(minLength: 2)
                if selected { Image(systemName: "checkmark").foregroundStyle(palette.tint) }
            }
            .foregroundStyle(selected ? palette.tint : palette.ink)
            .padding(.horizontal, 12)
            .padding(.vertical, 6)
            .frame(maxWidth: .infinity, minHeight: 50, alignment: .leading)
            .background(selected ? palette.soft : Color.clear, in: RoundedRectangle(cornerRadius: 17))
            .contentShape(Rectangle())
        }
        .buttonStyle(FluidPressButtonStyle())
        .opacity(Double(k))
        .offset(y: 5 * (1 - k))
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

/// Use the actual formatted reading as the accessible label throughout the transition.
struct TaneReading: View {
    let text: String
    @Environment(\.taneStill) private var still

    var body: some View {
        Text(text)
            .contentTransition(still || text == "—" ? .identity : .numericText())
            .animation(still || text == "—" ? nil : .easeOut(duration: 0.28), value: text)
            .accessibilityLabel(Text(text))
    }
}

nonisolated struct PotWater: View, Animatable {
    let moisture: Double
    let color: Color
    var time: Double
    var animatableData: Double {
        get { time }
        set { time = newValue }
    }

    var body: some View {
        Canvas { ctx, size in
            let hit = min(1, max(0, (time - 0.32) / 0.68))
            guard let level = SurfaceMotion.poolLevel(percent: moisture, impact: hit) else { return }
            let w = size.width, h = size.height, y = h * (1 - CGFloat(level))
            let a = min(3, y, h - y)
            var wave = Path()
            wave.move(to: CGPoint(x: 0, y: y))
            wave.addCurve(to: CGPoint(x: w, y: y), control1: CGPoint(x: w * 0.3, y: y + 2 * a),
                          control2: CGPoint(x: w * 0.7, y: y - 2 * a))
            ctx.stroke(wave, with: .color(color.opacity(0.6)), lineWidth: 1)
            wave.addLine(to: CGPoint(x: w, y: h))
            wave.addLine(to: CGPoint(x: 0, y: h))
            ctx.fill(wave, with: .linearGradient(Gradient(colors: [color.opacity(0.09), color.opacity(0.27)]),
                                                  startPoint: .zero, endPoint: CGPoint(x: 0, y: h)))
            if time < 0.32 {
                let f = CGFloat(time / 0.32)
                ctx.fill(Path(ellipseIn: CGRect(x: w * 0.25 - 3, y: y * f * f - 3, width: 6, height: 6)), with: .color(color))
            } else if hit < 1 {
                let r = w * CGFloat(0.04 + 0.32 * hit)
                ctx.stroke(Path(ellipseIn: CGRect(x: w * 0.25 - r, y: y - r * 0.24, width: r * 2, height: r * 0.48)),
                           with: .color(color.opacity(1 - hit)), lineWidth: 1)
            }
        }
        .clipShape(Circle()).accessibilityHidden(true)
    }
}
