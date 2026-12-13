import SwiftUI
import TaneCore
import UIKit

/// Maps species + planting day to the exact bundled WebP phase render (1:1 parity with Android `PlantStage.kt`).
public enum PlantStageAsset {
    public static func resourceName(speciesID: Int, day: Int?) -> String? {
        let d = max(0, day ?? 20)
        switch speciesID {
        case 1: // Cabai
            if d == 0 { return "render_cabai_awal" }
            if d < 31 { return "render_cabai_vegetatif" }
            if d < 56 { return "render_cabai_berbunga" }
            return "render_cabai_berbuah"
        case 2: // Bawang merah
            if d == 0 { return "render_bawang_awal" }
            if d < 26 { return "render_bawang_vegetatif" }
            if d < 51 { return "render_bawang_umbi" }
            return "render_bawang_matang"
        default:
            return nil
        }
    }

    @MainActor private static let cache = NSCache<NSString, UIImage>()

    @MainActor public static func loadUIImage(named name: String) -> UIImage? {
        if let image = cache.object(forKey: name as NSString) { return image }
        let url = Bundle.main.url(forResource: name, withExtension: "webp")
            ?? Bundle.main.url(forResource: name, withExtension: "webp", subdirectory: "Plants")
        guard let url, let data = try? Data(contentsOf: url) else { return nil }
        guard let image = UIImage(data: data) else { return nil }
        cache.setObject(image, forKey: name as NSString)
        return image
    }
}

/// Interactive living plant hero stage extending smoothly behind the Dynamic Island:
/// renders the real phase `.webp` artwork (or vector botanical fallback for Anggrek/Peoni),
/// follows horizontal drags only. A stationary page does not schedule animation frames.
public struct PlantStageView: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.taneStill) private var reduceMotion

    let speciesID: Int
    let day: Int?
    let weather: WeatherSnapshot?
    let demoWeatherCondition: String?

    @State private var brushAngle: Double = 0

    public init(speciesID: Int, day: Int?, weather: WeatherSnapshot? = nil, demoWeatherCondition: String? = nil) {
        self.speciesID = speciesID
        self.day = day
        self.weather = weather
        self.demoWeatherCondition = demoWeatherCondition
    }

    private var stageImage: UIImage? {
        guard let name = PlantStageAsset.resourceName(speciesID: speciesID, day: day) else { return nil }
        return PlantStageAsset.loadUIImage(named: name)
    }

    public var body: some View {
        ZStack(alignment: .bottom) {
            // Subtle elliptical pot shadow anchored at base.
            Ellipse()
                .fill(palette.shadow.opacity(0.45))
                .frame(width: 118, height: 18)
                .offset(y: 4)

            Group {
                if let image = stageImage {
                    Image(uiImage: image).resizable().scaledToFit()
                } else {
                    VectorPlantFallback(speciesID: speciesID)
                }
            }
            .rotationEffect(.degrees(reduceMotion ? 0 : brushAngle), anchor: .bottom)
            .frame(height: 176)
            .contentShape(Rectangle())
            .simultaneousGesture(
                DragGesture(minimumDistance: 8)
                    .onChanged { value in
                        guard !reduceMotion, abs(value.translation.width) > abs(value.translation.height) else { return }
                        brushAngle = Double(max(-5, min(5, value.translation.width * 0.06)))
                    }
                    .onEnded { _ in
                        withAnimation(TaneMotion.element(reduced: reduceMotion)) { brushAngle = 0 }
                    }
            )
            .onChange(of: reduceMotion) { if $0 { brushAngle = 0 } }
        }
        .overlay(alignment: .topTrailing) {
            if let condition = weather?.condition ?? demoWeatherCondition {
                TaneSurfaceButton(trailing: true, height: weather == nil ? 140 : 186, opening: .unfold) {
                    WeatherPillView(condition: condition, tempC: weather?.temperatureC)
                        .frame(minHeight: 44)
                } content: { dismiss in
                    VStack(alignment: .leading, spacing: 8) {
                        Text(condition.capitalized).font(TaneType.title3)
                        if let weather {
                            Text(String(format: "%.1f °C", weather.temperatureC)).font(TaneType.headline)
                            if let rain = weather.rainProbability {
                                Text("Peluang hujan \(rain)%").font(TaneType.subhead)
                            }
                            Text("Open-Meteo · CC BY 4.0").font(TaneType.footnote)
                        } else {
                            Text("Cuaca latihan").font(TaneType.body)
                        }
                        Button("Tutup", action: dismiss).frame(minHeight: 44)
                    }
                    .padding(10).foregroundStyle(palette.ink)
                }
                .accessibilityLabel("Cuaca, \(condition)")
            }
        }
    }
}

/// Vector fallback botanical pot for species without pre-rendered WebP stages (Anggrek bulan, Peoni).
struct VectorPlantFallback: View {
    @Environment(\.tanePalette) private var palette
    let speciesID: Int

    var body: some View {
        Canvas { ctx, size in
            let cx = size.width / 2
            let baseY = size.height - 12

            // Terracotta pot trapezoid.
            var pot = Path()
            pot.move(to: CGPoint(x: cx - 34, y: baseY - 52))
            pot.addLine(to: CGPoint(x: cx + 34, y: baseY - 52))
            pot.addLine(to: CGPoint(x: cx + 25, y: baseY))
            pot.addLine(to: CGPoint(x: cx - 25, y: baseY))
            pot.closeSubpath()
            ctx.fill(pot, with: .color(palette.pot))
            ctx.fill(Path(roundedRect: CGRect(x: cx - 38, y: baseY - 62, width: 76, height: 12), cornerRadius: 5), with: .color(palette.potRim))

            // Graceful arched stem & leaves.
            var stem = Path()
            stem.move(to: CGPoint(x: cx, y: baseY - 62))
            stem.addQuadCurve(to: CGPoint(x: cx + 10, y: baseY - 128), control: CGPoint(x: cx - 12, y: baseY - 96))
            ctx.stroke(stem, with: .color(palette.leaf), style: StrokeStyle(lineWidth: 4, lineCap: .round))

            ctx.fill(Path(ellipseIn: CGRect(x: cx - 34, y: baseY - 94, width: 34, height: 16)), with: .color(palette.leaf))
            ctx.fill(Path(ellipseIn: CGRect(x: cx + 2, y: baseY - 88, width: 32, height: 15)), with: .color(palette.leaf2))

            // Orchid / Peony blossom petals.
            let flower = CGPoint(x: cx + 10, y: baseY - 130)
            let petalColor = speciesID == 3 ? palette.raised : palette.fruit.opacity(0.85)
            for j in 0..<5 {
                let a = CGFloat(j) * 2 * .pi / 5
                let px = flower.x + cos(a) * 11
                let py = flower.y + sin(a) * 11
                ctx.fill(Path(ellipseIn: CGRect(x: px - 8, y: py - 8, width: 16, height: 16)), with: .color(petalColor))
            }
            ctx.fill(Path(ellipseIn: CGRect(x: flower.x - 5, y: flower.y - 5, width: 10, height: 10)), with: .color(palette.sun))
        }
        .frame(width: 148, height: 176)
    }
}

/// Frosted weather badge overlaid cleanly on outdoor pot stages (parity with Android `WeatherPill`).
public struct WeatherPillView: View {
    @Environment(\.tanePalette) private var palette
    let condition: String
    let tempC: Double?

    public init(condition: String, tempC: Double?) {
        self.condition = condition
        self.tempC = tempC
    }

    private var iconName: String {
        let lower = condition.lowercased()
        if lower.contains("hujan") || lower.contains("rain") { return "cloud.rain.fill" }
        if lower.contains("mendung") || lower.contains("awan") || lower.contains("cloud") { return "cloud.sun.fill" }
        return "sun.max.fill"
    }

    public var body: some View {
        HStack(spacing: 5) {
            Image(systemName: iconName)
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(iconName.contains("rain") ? palette.water : palette.sun)
            Text(condition.capitalized)
                .font(TaneType.caption)
                .foregroundStyle(palette.ink)
            if let tempC {
                Text(String(format: "%.0f°", tempC))
                    .font(TaneType.caption.monospacedDigit())
                    .foregroundStyle(palette.secondary)
            }
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 6)
        .background(.ultraThinMaterial, in: Capsule())
        .overlay(Capsule().strokeBorder(palette.separator.opacity(0.5), lineWidth: 0.75))
    }
}
