import SwiftUI
import TaneCore

/// New-account guided camera introduction (1:1 parity with Android `Introduction.kt`):
/// critically damped zoom & pan moving across Nagi, sensor chips, Ritsu, and the owner's garden name sign.
public struct IntroductionView: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    let displayName: String
    let onFinish: () -> Void

    @State private var step = 0

    public init(displayName: String, onFinish: @escaping () -> Void) {
        self.displayName = displayName
        self.onFinish = onFinish
    }

    private var firstName: String {
        displayName.trimmingCharacters(in: .whitespacesAndNewlines).split(separator: " ").first.map(String.init) ?? ""
    }

    private var steps: [(title: String, body: String, cameraScale: CGFloat, cameraOffset: CGSize)] {
        let gardenTitle = firstName.isEmpty ? "Kebun Tane siap" : "Kebun \(firstName) siap"
        return [
            ("Kenalkan, Nagi", "Nagi menjaga potmu sehari-hari dan memberi tahu kapan tanah mulai butuh air.", 1.18, CGSize(width: 48, height: 14)),
            ("Membaca tiga hal nyata", "Sensor membaca kelembapan, suhu tanah, dan pH — bukan tebakan jadwal tetap.", 1.10, CGSize(width: 0, height: -18)),
            ("Ini Ritsu", "Ritsu mencatat pola minum air setiap pot dan mengenali ritme siramanmu.", 1.18, CGSize(width: -48, height: 14)),
            (gardenTitle, "Semua perubahan disimpan rapi di akunmu, dan bisa dipantau juga lewat Dynamic Island.", 1.0, .zero),
        ]
    }

    public var body: some View {
        GeometryReader { geo in
            let metrics = IslandMetrics(insets: geo.safeAreaInsets)
            let current = steps[min(step, steps.count - 1)]

            ZStack {
                WelcomeGardenView()

                VStack(spacing: 0) {
                    Spacer().frame(height: metrics.chromeTopInset + 10)

                    // Step dashes & skip button tucked safely under Dynamic Island.
                    HStack {
                        HStack(spacing: 6) {
                            ForEach(0..<steps.count, id: \.self) { i in
                                Capsule()
                                    .fill(i <= step ? palette.tint : palette.fill)
                                    .frame(width: i == step ? 24 : 8, height: 6)
                                    .animation(TaneMotion.element(reduced: reduceMotion), value: step)
                            }
                        }
                        Spacer()
                        Button("Lewati") {
                            TaneHaptics.tick()
                            onFinish()
                        }
                        .font(TaneType.subhead.weight(.medium))
                        .foregroundStyle(palette.secondary)
                    }
                    .padding(.horizontal, 22)

                    Spacer()

                    // Stage camera panning & zooming smoothly with zero overshoot.
                    VStack(spacing: 18) {
                        if step == 1 {
                            HStack(spacing: 8) {
                                sensorChip("Kelembapan", icon: "drop.fill", color: palette.water)
                                sensorChip("Suhu tanah", icon: "thermometer.medium", color: palette.dryInk)
                                sensorChip("pH tanah", icon: "leaf.fill", color: palette.tint)
                            }
                            .transition(.opacity)
                        }
                        if step == 3 {
                            Text(firstName.isEmpty ? "Kebun Tane" : "Kebun \(firstName)")
                                .font(TaneType.title2)
                                .foregroundStyle(palette.onSoft)
                                .padding(.horizontal, 18)
                                .padding(.vertical, 9)
                                .background(palette.soft, in: Capsule())
                                .transition(.opacity)
                        }
                        HStack(alignment: .bottom, spacing: 26) {
                            NagiView(face: step == 0 || step == 3 ? .happy : .focus, lookX: step == 2 ? 0.8 : 0.2, interactive: false, draggable: false)
                                .frame(width: 112)
                            RitsuView(face: step == 2 || step == 3 ? .happy : .neutral, lookX: step == 0 ? -0.8 : -0.2, interactive: false)
                                .frame(width: 82)
                        }
                    }
                    .scaleEffect(reduceMotion ? 1.0 : current.cameraScale)
                    .offset(reduceMotion ? .zero : current.cameraOffset)
                    .animation(TaneMotion.screen(reduced: reduceMotion), value: step)

                    Spacer()

                    // Speech bubble card + primary next button.
                    TaneCard(padding: 20) {
                        Text(current.title)
                            .font(TaneType.title2)
                            .foregroundStyle(palette.ink)
                        Text(current.body)
                            .font(TaneType.subhead)
                            .foregroundStyle(palette.secondary)

                        TanePrimaryButton(step + 1 < steps.count ? "Lanjut" : "Mulai merawat") {
                            if step + 1 < steps.count {
                                withAnimation(TaneMotion.screen(reduced: reduceMotion)) {
                                    step += 1
                                }
                            } else {
                                onFinish()
                            }
                        }
                    }
                    .padding(.horizontal, 18)
                    .padding(.bottom, max(metrics.safeBottom, 18) + 8)
                }
            }
        }
    }

    private func sensorChip(_ label: String, icon: String, color: Color) -> some View {
        HStack(spacing: 5) {
            Image(systemName: icon).font(.system(size: 12)).foregroundStyle(color)
            Text(label).font(TaneType.caption).foregroundStyle(palette.ink)
        }
        .padding(.horizontal, 11)
        .padding(.vertical, 7)
        .background(.ultraThinMaterial, in: Capsule())
    }
}
