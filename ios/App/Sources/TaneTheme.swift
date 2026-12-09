import CoreText
import SwiftUI
import UIKit

/// Appearance mode persisted across launches (`Otomatis`, `Terang`, `Gelap`).
public enum TaneAppearance: String, CaseIterable, Identifiable, Sendable {
    case auto = "auto"
    case light = "light"
    case dark = "dark"

    public var id: String { rawValue }

    public var label: String {
        switch self {
        case .auto: return "Otomatis"
        case .light: return "Terang"
        case .dark: return "Gelap"
        }
    }

    public var preferredColorScheme: ColorScheme? {
        switch self {
        case .auto: return nil
        case .light: return .light
        case .dark: return .dark
        }
    }
}

/// Exact semantic palette matching Android `Theme.kt` ("Sage dan lumut" light + Radix olive dark).
public struct TanePalette: Equatable, Sendable {
    public let isDark: Bool
    public let canvas: Color
    public let cell: Color
    public let raised: Color
    public let ink: Color
    public let secondary: Color
    public let tertiary: Color
    public let separator: Color
    public let fill: Color
    public let pressed: Color
    public let tint: Color
    public let onTint: Color
    public let soft: Color
    public let onSoft: Color
    public let warn: Color
    public let water: Color
    public let sun: Color
    public let bar: Color
    public let barEdge: Color
    public let shadow: Color
    public let dryInk: Color
    public let okInk: Color
    public let wetInk: Color
    public let band: Color
    public let pot: Color
    public let potRim: Color
    public let soilDry: Color
    public let soilWet: Color
    public let leaf: Color
    public let leaf2: Color
    public let fruit: Color

    public static let light = TanePalette(
        isDark: false,
        canvas: Color(hex: 0xECEFE7),
        cell: Color(hex: 0xFBFCF9),
        raised: Color(hex: 0xFFFFFF),
        ink: Color(hex: 0x18211B),
        secondary: Color(hex: 0x55615A),
        tertiary: Color(hex: 0x8A948C),
        separator: Color(hex: 0x18211B, alpha: 0.14),
        fill: Color(hex: 0x18211B, alpha: 0.08),
        pressed: Color(hex: 0x18211B, alpha: 0.06),
        tint: Color(hex: 0x2F5A3C),
        onTint: Color(hex: 0xF6F7F2),
        soft: Color(hex: 0xE3E8D8),
        onSoft: Color(hex: 0x1C2F12),
        warn: Color(hex: 0xB84A33),
        water: Color(hex: 0x2E6E84),
        sun: Color(hex: 0xB8860B),
        bar: Color(hex: 0xFBFCF9, alpha: 0.72),
        barEdge: Color(hex: 0xFFFFFF, alpha: 0.40),
        shadow: Color(hex: 0x18211B, alpha: 0.12),
        dryInk: Color(hex: 0x8A5A12),
        okInk: Color(hex: 0x5E4631),
        wetInk: Color(hex: 0x2E6E84),
        band: Color(hex: 0x2F5A3C, alpha: 0.13),
        pot: Color(hex: 0xC4866A),
        potRim: Color(hex: 0xA86C52),
        soilDry: Color(hex: 0xDBC69E),
        soilWet: Color(hex: 0x4E3B2C),
        leaf: Color(hex: 0x4D7A3E),
        leaf2: Color(hex: 0x6E9A52),
        fruit: Color(hex: 0xC2412F)
    )

    public static let dark = TanePalette(
        isDark: true,
        canvas: Color(hex: 0x111210),
        cell: Color(hex: 0x1A1B19),
        raised: Color(hex: 0x222420),
        ink: Color(hex: 0xECEEEC),
        secondary: Color(hex: 0xAFB5AD),
        tertiary: Color(hex: 0x7A8177),
        separator: Color(hex: 0x383A36),
        fill: Color(hex: 0xECEEEC, alpha: 0.12),
        pressed: Color(hex: 0xECEEEC, alpha: 0.08),
        tint: Color(hex: 0xB4C4A4),
        onTint: Color(hex: 0x151913),
        soft: Color(hex: 0x2A2D27),
        onSoft: Color(hex: 0xDDE3D4),
        warn: Color(hex: 0xD8907A),
        water: Color(hex: 0x8FB3C0),
        sun: Color(hex: 0xD6BC82),
        bar: Color(hex: 0x1A1B19, alpha: 0.72),
        barEdge: Color(hex: 0xFFFFFF, alpha: 0.10),
        shadow: Color(hex: 0x000000, alpha: 0.45),
        dryInk: Color(hex: 0xD6B07A),
        okInk: Color(hex: 0xC9A086),
        wetInk: Color(hex: 0x8FB3C0),
        band: Color(hex: 0xB4C4A4, alpha: 0.14),
        pot: Color(hex: 0x94695A),
        potRim: Color(hex: 0x775448),
        soilDry: Color(hex: 0xA0907A),
        soilWet: Color(hex: 0x382D25),
        leaf: Color(hex: 0x8FA582),
        leaf2: Color(hex: 0xA9BC9C),
        fruit: Color(hex: 0xD27462)
    )

    public static func forScheme(_ scheme: ColorScheme) -> TanePalette {
        scheme == .dark ? .dark : .light
    }
}

private struct TanePaletteKey: EnvironmentKey {
    static let defaultValue: TanePalette = .light
}

public extension EnvironmentValues {
    var tanePalette: TanePalette {
        get { self[TanePaletteKey.self] }
        set { self[TanePaletteKey.self] = newValue }
    }
}

public extension Color {
    init(hex: UInt32, alpha: Double = 1.0) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(.sRGB, red: r, green: g, blue: b, opacity: alpha)
    }
}

/// Brand typography: Fraunces Soft for editorial display titles, Apple SF Pro (system) for crisp Dynamic Type UI.
public enum TaneType {
    private static let frauncesName = "FrauncesSuperSoft-Regular"

    /// Registers bundled Fraunces font if not yet registered by Info.plist (e.g. SwiftUI previews or tests).
    public static func registerBundledFonts() {
        guard let url = Bundle.main.url(forResource: "fraunces_soft", withExtension: "ttf")
            ?? Bundle.main.url(forResource: "fraunces_soft", withExtension: "ttf", subdirectory: "Fonts")
        else { return }
        CTFontManagerRegisterFontsForURL(url as CFURL, .process, nil)
    }

    public static var largeTitle: Font { .custom(frauncesName, size: 34, relativeTo: .largeTitle) }
    public static var title1: Font { .custom(frauncesName, size: 28, relativeTo: .title) }
    public static var title2: Font { .system(.title2, design: .default).weight(.semibold) }
    public static var title3: Font { .system(.title3, design: .default).weight(.semibold) }
    public static var headline: Font { .system(.headline, design: .default) }
    public static var body: Font { .system(.body, design: .default) }
    public static var callout: Font { .system(.callout, design: .default) }
    public static var subhead: Font { .system(.subheadline, design: .default) }
    public static var footnote: Font { .system(.footnote, design: .default) }
    public static var caption: Font { .system(.caption, design: .default).weight(.medium) }
    public static var figure: Font { .system(size: 46, weight: .medium, design: .default).monospacedDigit() }
    public static var mono: Font { .system(.footnote, design: .monospaced) }
}

/// Critically damped fluid springs (Apple WWDC Designing Fluid Interfaces).
public enum TaneMotion {
    /// Default interactive UI spring — zero overshoot, immediate response.
    public static func element(reduced: Bool = false) -> Animation {
        reduced ? .easeOut(duration: 0.16) : .spring(response: 0.34, dampingFraction: 1.0)
    }

    /// Larger screen/card transitions.
    public static func screen(reduced: Bool = false) -> Animation {
        reduced ? .easeOut(duration: 0.20) : .spring(response: 0.42, dampingFraction: 1.0)
    }

    /// Momentum-driven drag/flick release — still critically damped (`dampingFraction: 1.0`) so nothing ever overshoots or bounces.
    public static func momentum(reduced: Bool = false) -> Animation {
        reduced ? .easeOut(duration: 0.18) : .spring(response: 0.38, dampingFraction: 1.0)
    }

    /// Apple's exponential-decay projection for flick landing points.
    public static func project(velocity: CGFloat, decelerationRate: CGFloat = 0.994) -> CGFloat {
        (velocity / 1000.0) * decelerationRate / (1.0 - decelerationRate)
    }

    /// Progressive rubber-band resistance past a soft boundary.
    public static func rubberband(overshoot: CGFloat, dimension: CGFloat, constant: CGFloat = 0.55) -> CGFloat {
        guard dimension > 0 else { return 0 }
        return (overshoot * dimension * constant) / (dimension + constant * abs(overshoot))
    }
}

/// Multimodal haptic engine aligned with iOS HIG (`playing-haptics.md`).
@MainActor
public enum TaneHaptics {
    public static func tick() {
        let gen = UISelectionFeedbackGenerator()
        gen.prepare()
        gen.selectionChanged()
    }

    public static func press() {
        let gen = UIImpactFeedbackGenerator(style: .light)
        gen.prepare()
        gen.impactOccurred()
    }

    public static func impact() {
        let gen = UIImpactFeedbackGenerator(style: .medium)
        gen.prepare()
        gen.impactOccurred()
    }

    public static func success() {
        let gen = UINotificationFeedbackGenerator()
        gen.prepare()
        gen.notificationOccurred(.success)
    }

    public static func warning() {
        let gen = UINotificationFeedbackGenerator()
        gen.prepare()
        gen.notificationOccurred(.warning)
    }

    public static func error() {
        let gen = UINotificationFeedbackGenerator()
        gen.prepare()
        gen.notificationOccurred(.error)
    }
}

/// Immediate press-down micro-scale feedback (`apple-fluid-design` §1: respond on pointer-down, not release).
public struct FluidPressButtonStyle: ButtonStyle {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    public init() {}

    public func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed && !reduceMotion ? 0.975 : 1.0)
            .opacity(configuration.isPressed ? 0.88 : 1.0)
            .animation(.easeOut(duration: 0.11), value: configuration.isPressed)
    }
}
