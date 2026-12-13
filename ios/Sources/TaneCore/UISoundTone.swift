import Foundation

/// Short interface sounds made in code, the same glides as Android's UiSounds (Sounds.kt): a sine gliding between two
/// notes, 4 ms fade-in, decaying to exactly zero, under 120 ms and at most 16 % of full scale. No audio file, no licence.
public enum UISoundCue: CaseIterable, Sendable {
    case open, close, press, rise, settle
    /// Notch Island: glass cards coming up, the pile spreading into its list and folding back, a card swiped away.
    case arrive, spread, fold, dismiss
    /// The crest running out through the page under the island: a low drop of water (a fifth up).
    case ripple
    /// A watering note saved, as its ring leaves the button: water poured, a low glide up a major sixth.
    case watered

    public var glide: (from: Double, to: Double, ms: Int) {
        switch self {
        case .open: return (587.33, 880.0, 110)
        case .close: return (880.0, 587.33, 100)
        case .press: return (1318.5, 1318.5, 28)
        case .rise: return (392.0, 659.25, 118)
        case .settle: return (659.25, 392.0, 110)
        case .arrive: return (698.46, 932.33, 96)
        case .spread: return (523.25, 783.99, 104)
        case .fold: return (783.99, 523.25, 92)
        case .dismiss: return (1174.66, 880.0, 64)
        case .ripple: return (329.63, 493.88, 118)
        case .watered: return (293.66, 493.88, 116)
        }
    }
}

public enum UISoundTone {
    public static let rate = 44_100.0

    public static func samples(_ cue: UISoundCue) -> [Float] {
        let (from, to, ms) = cue.glide
        let n = Int(rate) * ms / 1000
        var phase = 0.0
        return (0..<n).map { i in
            let t = Double(i) / Double(n)
            phase += 2 * .pi * (from + (to - from) * (1 - (1 - t) * (1 - t))) / rate
            let envelope = min(Double(i) / (rate * 0.004), 1) * exp(-4.5 * t) * (1 - t)
            return Float(sin(phase) * envelope * 0.16)
        }
    }
}
