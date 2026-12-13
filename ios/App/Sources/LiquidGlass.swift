import SwiftUI

/// Liquid Glass where the system draws it (iOS 26), the frosted material before it, and a solid surface when the person
/// asks for less transparency. Glass is for controls floating over content (the dock, its + button); content itself
/// stays on solid cells (HIG: glass belongs to the navigation layer, never glass on glass).
extension View {
    @ViewBuilder
    func taneGlass<S: InsettableShape>(in shape: S, opaque: Bool, solid: Color, edge: Color) -> some View {
        if opaque {
            background(solid, in: shape).overlay(shape.strokeBorder(edge, lineWidth: 0.75))
        } else if #available(iOS 26, *) {
            // Interactive: the system lights and flexes the glass under a finger, its own physics.
            glassEffect(.regular.interactive(), in: shape)
        } else {
            background(.regularMaterial, in: shape).overlay(shape.strokeBorder(edge, lineWidth: 0.75))
        }
    }
}

/// Capsule buttons swell a little and catch light under a finger, after Liquid Glass UI's GlassButton (MIT, Bilal
/// Abdullah Gürşen), on a soft spring that passes its size by about 1.5 % once (Maliq 12 Des: slow springs are fine, a
/// fast bounce is not). Cards keep FluidPressButtonStyle, which never scales content. Toggles and segmented pickers
/// stay system controls: iOS 26 already turns their knob and thumb into glass while they move.
public struct TaneLiquidPressStyle: ButtonStyle {
    @Environment(\.taneStill) private var still
    public init() {}

    public func makeBody(configuration: Configuration) -> some View {
        let pressed = configuration.isPressed && !still
        configuration.label
            .overlay {
                Capsule()
                    .fill(LinearGradient(colors: [.white.opacity(pressed ? 0.16 : 0), .clear], startPoint: .top, endPoint: .bottom))
                    .allowsHitTesting(false)
            }
            .scaleEffect(pressed ? 1.03 : 1)
            .opacity(still && configuration.isPressed ? 0.94 : 1)
            .animation(still ? .easeOut(duration: 0.12) : .spring(response: 0.42, dampingFraction: 0.8), value: configuration.isPressed)
    }
}

/// Glass shapes that sit together render in one pass and blend as they near each other (iOS 26); a plain group before.
struct TaneGlassGroup<Content: View>: View {
    var spacing: CGFloat
    @ViewBuilder var content: () -> Content

    var body: some View {
        if #available(iOS 26, *) {
            GlassEffectContainer(spacing: spacing) { content() }
        } else {
            content()
        }
    }
}
