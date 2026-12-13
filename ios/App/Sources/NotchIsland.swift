import SwiftUI
import TaneCore

/*
 * Notch Island, 1:1 with Android's Island.kt and the motion study docs/previews/notch-island.html (BeUI capsule,
 * Liquid Glass Toast composition). One news: the black capsule around the Dynamic Island widens into a card with Nagi or
 * Ritsu. Several: the capsule stays small and glass cards come up under it, the newest in front and two rims behind;
 * pressing the pile opens a list under "Kabar" with Ringkas and Bersihkan, and each card is swiped (or ✕-ed) away.
 * Closing a card only hides it here. Logic and words live in TaneCore.IslandFeed, shared with the tests.
 */

/// The study's ease, cubic-bezier(.2,.72,.16,1): quick out, long soft landing.
private var islandEase: Animation { .timingCurve(0.2, 0.72, 0.16, 1, duration: 0.34) }
/// Liquid Glass Toast's arrival spring: stiffness 256, damping 19.2 (ζ 0.6, ≈ 650 ms). Cards grow from 0.8, so the size
/// passes its mark by under 2 % — a landing, not a bounce. response = 2π / √256.
private var arrival: Animation { .spring(response: 0.3927, dampingFraction: 0.6) }
private let arrivalSeconds = 0.648

private func bezier(_ x1: Double, _ y1: Double, _ x2: Double, _ y2: Double) -> @Sendable (Double) -> Double {
    { x in
        var t = x
        for _ in 0..<8 {
            let dx = 3 * x1 * (1 - t) * (1 - t) + 6 * (x2 - x1) * t * (1 - t) + 3 * (1 - x2) * t * t
            guard abs(dx) > 1e-6 else { break }
            let err = 3 * x1 * t * (1 - t) * (1 - t) + 3 * x2 * t * t * (1 - t) + t * t * t - x
            t = min(max(t - err / dx, 0), 1)
        }
        return 3 * y1 * t * (1 - t) * (1 - t) + 3 * y2 * t * t * (1 - t) + t * t * t
    }
}

private let easeInOut = bezier(0.42, 0, 0.58, 1)
private let linear: @Sendable (Double) -> Double = { $0 }

/// One keyframe of the study's Web Animations: at `at` the value is (x, y); `ease` runs from here to the next.
private struct Key: Sendable {
    let at: Double, x: Double, y: Double, ease: @Sendable (Double) -> Double
    init(_ at: Double, _ x: Double, _ y: Double? = nil, _ ease: @escaping @Sendable (Double) -> Double = linear) {
        self.at = at; self.x = x; self.y = y ?? x; self.ease = ease
    }
}

private func sample(_ keys: [Key], _ t: Double, vertical: Bool = false) -> Double {
    let i = min(max((keys.lastIndex { $0.at <= t }) ?? 0, 0), keys.count - 2)
    let a = keys[i], b = keys[i + 1]
    let f = a.ease(min(max((t - a.at) / (b.at - a.at), 0), 1))
    return vertical ? a.y + (b.y - a.y) * f : a.x + (b.x - a.x) * f
}

/// The capsule draws in (squeezed), lets go a little past its size, and settles.
private let gather = [Key(0, 1, 1, easeInOut), Key(0.16, 0.955, 0.93, bezier(0.19, 0.7, 0.19, 1)),
                      Key(0.63, 1.012, 1.016, easeInOut), Key(1, 1, 1)]
/// One crest runs outwards from the rim as the capsule lets go, leaving the screen flat.
private let waveScale = [Key(0, 1), Key(0.16, 1), Key(0.46, 1.012, 1.045), Key(0.67, 1.035, 1.095), Key(1, 1.061, 1.145)]
private let waveAlpha = [Key(0, 0), Key(0.16, 0.35), Key(0.46, 0.85), Key(0.67, 0.6), Key(1, 0)]
/// Nagi tips his caping, Ritsu squashes, half way through the same gesture.
private let react = [Key(0, 0, nil, easeInOut), Key(0.53, 1, nil, easeInOut), Key(1, 0)]

enum IslandStyle {
    static func symbol(_ kind: IslandKind) -> String {
        switch kind {
        case .hot: return "sun.max"
        case .wet: return "water.waves"
        case .power: return "battery.25"
        case .stale: return "wifi.exclamationmark"
        case .saved: return "leaf"
        default: return "drop"
        }
    }

    /// Ink on the black capsule.
    static func dark(_ news: IslandNews) -> Color {
        let p = TanePalette.dark
        switch news.kind {
        case .water, .power: return p.dryInk
        case .hot: return p.sun
        case .wet: return p.wetInk
        case .stale: return p.secondary
        case .saved: return p.tint
        case .status: return news.attention == .fine ? p.tint : p.secondary
        }
    }

    /// Ink on light glass: green for water and notes, warm for heat and power, blue for wet and delay.
    static func card(_ kind: IslandKind, _ p: TanePalette) -> Color {
        switch kind {
        case .hot, .power: return p.dryInk
        case .wet, .stale: return p.wetInk
        default: return p.tint
        }
    }
}

struct NotchIsland: View {
    let items: [IslandNews]
    /// Pots whose water was answered with a note (`IslandFeed.wateringHeld`).
    var held: Set<String> = []
    let safeTop: CGFloat
    let width: CGFloat
    /// Counts taps that landed on the screen under the island; each one folds the list or closes the island.
    let outsideTaps: Int
    /// The page under the island, which takes the gather and the ripple where it can (PageRipple).
    var ripple: PageRipple?
    let onOpen: (String) -> Void

    @Environment(\.taneStill) private var still
    @State private var open = false
    @State private var listing = false
    @State private var automatic = false
    @State private var dismissed: Set<String> = []
    @State private var seen: Set<String>?
    @State private var grow: CGFloat = 0
    @State private var gestureStart = Date.distantPast
    @State private var waving = false
    @State private var touched = 0

    private var cards: [IslandNews] { items.filter { !dismissed.contains($0.id) } }
    private var single: Bool { cards.count <= 1 }
    private var active: Set<String> { Set(items.filter(\.announce).map(\.id)) }
    /// Water on a pot whose watering note was just undone or still waits for its reading is not a new alert.
    private var known: Set<String> {
        active.union(held)
    }

    var body: some View {
        if let news = cards.first ?? items.first {
            ZStack(alignment: .top) {
                TimelineView(.animation(minimumInterval: nil, paused: !waving)) { context in
                    capsule(news, t: min(max(context.date.timeIntervalSince(gestureStart) / arrivalSeconds, 0), 1))
                }
                if open && !single {
                    IslandPile(cards: cards, listing: listing,
                               onFront: { listing = true; touched += 1; TaneHaptics.press(); TaneSounds.play(.spread) },
                               onLess: { listing = false; touched += 1; TaneSounds.play(.fold) },
                               onClear: { dismissed.formUnion(cards.map(\.id)); close() },
                               onSelect: select, onTouch: { touched += 1 },
                               onDismiss: { item in dismissed.insert(item.id); touched += 1; TaneHaptics.tick(); TaneSounds.play(.dismiss) })
                        .padding(.horizontal, 12)
                        .padding(.top, geometry(news).top + geometry(news).h0 + 6)
                        .transition(.opacity.animation(still ? .easeOut(duration: 0.15) : .easeOut(duration: 0.2)))
                        .onAppear { if !still { TaneSounds.play(.arrive) } }
                }
            }
            .frame(width: width, alignment: .top)
            .dynamicTypeSize(...DynamicTypeSize.xxLarge)
            .onAppear { if seen == nil { seen = known } }
            .onChange(of: active) { _ in announce() }
            .onChange(of: items.map(\.id)) { ids in dismissed.formIntersection(ids) }
            .onChange(of: open) { now in TaneSounds.play(now ? .open : .close) }
            .onChange(of: open && single) { _ in resize() }
            .onChange(of: "\(open)|\(news.id)|\(single)") { _ in replay() }
            .onChange(of: outsideTaps) { _ in
                guard open else { return }
                if listing { listing = false; touched += 1 } else { close() }
            }
            .task(id: "\(open)|\(listing)|\(touched)") {
                // Folds by itself after five seconds, never while the list is open, never while VoiceOver reads it,
                // and every touch restarts the clock.
                guard open, !listing, !UIAccessibility.isVoiceOverRunning else { return }
                try? await Task.sleep(nanoseconds: 5_000_000_000)
                if !Task.isCancelled { close() }
            }
            .task(id: gestureStart) {
                guard gestureStart != .distantPast else { return }
                waving = true
                try? await Task.sleep(nanoseconds: 700_000_000)
                waving = false
            }
            .accessibilityAction(.escape) { if listing { listing = false } else { close() } }
        }
    }

    private struct Geometry { let top, h0, w0, h1, clearance: CGFloat }

    /// The capsule wraps the Dynamic Island (126 × 37 pt, 11 pt from the top) and shows a glyph and a value on its
    /// wings. Without one it sits in the middle of the status bar, and its upper edge clears the clock as it widens.
    private func geometry(_ news: IslandNews) -> Geometry {
        let island = safeTop >= 51
        let base: CGFloat = island ? 37 : 30
        let top: CGFloat = island ? 11 : max((safeTop - base) / 2, 6)
        let long = news.value.count > 4
        let w0 = max(island ? 126 + (long ? 104 : 84) : (long ? 150 : 124), base * 3)
        let clearance = island ? 0 : min(max(safeTop - top, 0), base)
        return Geometry(top: top, h0: base, w0: w0, h1: base + 72 - clearance, clearance: clearance)
    }

    private func capsule(_ news: IslandNews, t: Double) -> some View {
        let g = geometry(news)
        let w = g.w0 + (width - 28 - g.w0) * grow
        let h = g.h0 + (g.h1 - g.h0) * grow
        let radius = min(g.h0 / 2 + (33 - g.h0 / 2) * grow, h / 2)
        let shape = RoundedRectangle(cornerRadius: radius, style: .continuous)
        // The plain ring stands in for the page's own ripple where the page cannot take one (before iOS 17).
        let crest = ripple?.supported == true ? 0 : sample(waveAlpha, t)
        let reveal = min(max((grow - 0.32) / 0.68, 0), 1)
        return ZStack(alignment: .top) {
            shape.fill(.black)
            HStack {
                Image(systemName: IslandStyle.symbol(news.kind)).font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(IslandStyle.dark(news))
                Spacer(minLength: 0)
                Text(news.value).font(.system(size: news.value.count > 4 ? 11 : 13, weight: .medium).monospacedDigit())
                    .foregroundStyle(.white).lineLimit(1)
            }
            .padding(.horizontal, 12).frame(height: g.h0)
            .opacity(max(0, 1 - grow * 1.65)).scaleEffect(1 - 0.33 * grow)
            if single && grow > 0 {
                SoloRow(news: news, react: sample(react, t))
                    .padding(.top, g.h0 - g.clearance - 2).padding(.leading, 14).padding(.trailing, 18).padding(.bottom, 10)
                    .opacity(reveal).offset(y: -7 * (1 - reveal)).scaleEffect(0.95 + 0.05 * reveal)
            }
        }
        .frame(width: w, height: h)
        .clipShape(shape)
        .scaleEffect(x: sample(gather, t), y: sample(gather, t, vertical: true), anchor: UnitPoint(x: 0.5, y: g.h0 / 2 / max(h, 1)))
        // The clear rim and the crest sit outside the squeezed layer, so only the capsule itself draws in.
        .background {
            ZStack {
                shape.strokeBorder(.white.opacity(0.5), lineWidth: 1)
                if crest > 0 {
                    let white = Color.white.opacity(0.93 * crest)
                    RoundedRectangle(cornerRadius: radius + 4, style: .continuous)
                        .stroke(LinearGradient(stops: [.init(color: white, location: 0), .init(color: white.opacity(0.4), location: 0.23),
                                                       .init(color: .clear, location: 0.42), .init(color: .clear, location: 0.58),
                                                       .init(color: white.opacity(0.4), location: 0.77), .init(color: white, location: 1)],
                                               startPoint: .leading, endPoint: .trailing), lineWidth: 1.4)
                        .padding(-4)
                        .scaleEffect(x: sample(waveScale, t), y: sample(waveScale, t, vertical: true))
                }
            }
        }
        // Folded, an unseen 24 pt strip under the capsule takes the tap too.
        .padding(.bottom, 24 * (1 - grow))
        .contentShape(Rectangle())
        .onTapGesture { tap(news) }
        .padding(.top, g.top + g.clearance * grow)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(cards.count > 1 ? "\(cards.count) kabar, \(news.spoken)" : "\(news.nagi ? "Nagi" : "Ritsu"), \(news.spoken)")
        .accessibilityAddTraits(.isButton)
        .accessibilityHint(!open ? "Lihat kabar" : single ? "Buka pot" : "Tutup kabar")
    }

    private func tap(_ news: IslandNews) {
        TaneHaptics.tick()
        if !open { open = true } else if single { select(news.unit.id) } else { close() }
    }

    private func select(_ id: String) { close(); onOpen(id) }

    private func close() { automatic = false; listing = false; open = false }

    private func announce() {
        if !open, !active.subtracting(seen ?? known).isEmpty { open = true; automatic = true }
        seen = known
        if automatic && active.isEmpty { close() }
    }

    private func resize() {
        let target: CGFloat = open && single ? 1 : 0
        if still { grow = target; return }
        withAnimation(target == 1 ? islandEase.delay(grow == 0 ? 0.104 : 0) : .timingCurve(0.2, 0.72, 0.16, 1, duration: 0.295)) {
            grow = target
        }
    }

    /// One gesture per arrival: gather, let go, ripple. Replays when the front news or the mode changes while open.
    private func replay() {
        guard open, !still else { return }
        gestureStart = Date()
        if let news = cards.first ?? items.first {
            let g = geometry(news)
            ripple?.play(at: CGPoint(x: width / 2, y: g.top + g.h0 / 2), width: width)
        }
        Task {
            try? await Task.sleep(nanoseconds: UInt64(PageRipple.lean * 1_000_000_000))
            TaneSounds.play(.ripple)
        }
    }
}

/// The open capsule's card: the speaker, the pot and what to do, and the value in the news's ink.
private struct SoloRow: View {
    let news: IslandNews
    let react: Double

    var body: some View {
        let ink = IslandStyle.dark(news)
        HStack(spacing: 10) {
            Group {
                if news.nagi {
                    NagiView(face: news.kind == .saved ? .happy : .focus, interactive: false, draggable: false).frame(width: 50, height: 50)
                        .rotationEffect(.degrees(-6 * react), anchor: UnitPoint(x: 0.5, y: 0.9))
                } else {
                    RitsuView(face: news.announce ? .worried : .neutral, interactive: false).frame(width: 38, height: 46)
                        .scaleEffect(x: 1 - 0.05 * react, y: 1 + 0.04 * react, anchor: UnitPoint(x: 0.5, y: 0.9))
                }
            }
            .frame(width: 54, height: 54)
            // Static ink in a moving capsule: the mascot only reacts with the capsule's own gesture, never on its own clock.
            .environment(\.tanePalette, .dark).environment(\.taneStill, true)
            VStack(alignment: .leading, spacing: 1) {
                Text(news.unit.name).font(.subheadline.weight(.medium)).foregroundStyle(.white).lineLimit(1)
                Text(news.headline).font(.footnote.weight(.medium)).foregroundStyle(ink).lineLimit(1)
            }
            Spacer(minLength: 0)
            Text(news.value).font(.system(size: news.value.count <= 4 ? 22 : 17, weight: .medium).monospacedDigit())
                .foregroundStyle(ink).lineLimit(1)
        }
    }
}

/// The glass pile under the capsule: newest in front, the next two 5 % smaller each and showing a 10 pt rim.
private struct IslandPile: View {
    let cards: [IslandNews]
    let listing: Bool
    let onFront: () -> Void
    let onLess: () -> Void
    let onClear: () -> Void
    let onSelect: (String) -> Void
    let onTouch: () -> Void
    let onDismiss: (IslandNews) -> Void

    @Environment(\.tanePalette) private var palette
    @Environment(\.taneStill) private var still
    @Environment(\.accessibilityReduceTransparency) private var opaque

    var body: some View {
        let n = cards.count
        let folded = 72 + 10 * CGFloat(min(2, n - 1))
        let opened = 54 + 82 * CGFloat(n - 1) + 72
        ScrollView(.vertical, showsIndicators: false) {
            ZStack(alignment: .top) {
                if listing {
                    // The header only frosts what is behind it, with no tint, line or card.
                    HStack(spacing: 4) {
                        Text("Kabar").font(TaneType.headline).foregroundStyle(palette.ink).accessibilityAddTraits(.isHeader)
                        Spacer(minLength: 0)
                        pill("Ringkas", onLess)
                        pill("Bersihkan", onClear)
                    }
                    .padding(.leading, 8).frame(height: 44)
                    .transition(.opacity.combined(with: .offset(y: -8)))
                }
                ForEach(Array(cards.enumerated()), id: \.element.id) { order, item in
                    IslandPileCard(item: item, order: order, listing: listing,
                                   onTap: { listing ? onSelect(item.unit.id) : onFront() },
                                   onTouch: onTouch, onDismiss: { onDismiss(item) })
                        .zIndex(Double(n - order))
                }
            }
            .frame(height: listing ? opened : folded, alignment: .top)
            .padding(.top, 8)
        }
        .scrollDisabled(!listing)
        .frame(height: min(listing ? opened : folded, 420) + 8)
        .animation(still ? nil : .timingCurve(0.2, 0.72, 0.16, 1, duration: 0.35), value: listing)
    }

    private func pill(_ text: String, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(text).font(.footnote.weight(.medium)).foregroundStyle(palette.ink)
                .padding(.horizontal, 13).padding(.vertical, 9)
                .taneGlass(in: Capsule(), opaque: opaque, solid: palette.cell, edge: .white.opacity(palette.isDark ? 0.22 : 0.85))
                .frame(minHeight: 44)
        }
        .buttonStyle(TaneLiquidPressStyle())
    }
}

private struct IslandPileCard: View {
    let item: IslandNews
    let order: Int
    let listing: Bool
    let onTap: () -> Void
    let onTouch: () -> Void
    let onDismiss: () -> Void

    @Environment(\.tanePalette) private var palette
    @Environment(\.taneStill) private var still
    @Environment(\.accessibilityReduceTransparency) private var opaque
    @State private var entered = false
    @State private var drag: CGFloat = 0
    @State private var exit: CGFloat = 0
    @State private var leaving: CGFloat = 0
    @State private var cardWidth: CGFloat = 340

    var body: some View {
        let front = order == 0
        let reachable = front || listing
        let depth = CGFloat(min(order, 2))
        let stackY = 10 * depth, stackS = 1 - 0.05 * depth
        let y = listing ? 54 + 82 * CGFloat(order) : (entered ? stackY : (front ? -8 : -5))
        let s = (listing ? 1 : (entered ? stackS : (front ? 0.8 : stackS))) * (1 + 0.03 * exit)
        let shape = RoundedRectangle(cornerRadius: 22, style: .continuous)
        let ink = IslandStyle.card(item.kind, palette)
        HStack(spacing: 10) {
            Image(systemName: IslandStyle.symbol(item.kind)).font(.system(size: 20)).foregroundStyle(ink).frame(width: 25)
            VStack(alignment: .leading, spacing: 1) {
                Text(item.unit.name).font(.subheadline.weight(.medium)).foregroundStyle(palette.ink).lineLimit(1)
                Text(item.words).font(.footnote.weight(.medium)).foregroundStyle(palette.secondary).lineLimit(1)
            }
            Spacer(minLength: 0)
            Text(item.value).font(.footnote.weight(.medium).monospacedDigit()).foregroundStyle(ink).lineLimit(1)
                .padding(.horizontal, 13).padding(.vertical, 6).background(ink.opacity(0.1), in: Capsule())
            if listing {
                Button { leave(1) } label: {
                    Text("×").font(.title3).foregroundStyle(palette.secondary).frame(width: 44, height: 48)
                }
                .buttonStyle(.plain)
                .transition(.opacity)
            }
        }
        .padding(.leading, 15).padding(.trailing, listing ? 6 : 15)
        .frame(maxWidth: .infinity).frame(height: 72)
        // Folded behind the front card only the lower rim shows; its words stay hidden.
        .opacity(reachable ? 1 : 0)
        .taneGlass(in: shape, opaque: opaque, solid: palette.cell, edge: .white.opacity(palette.isDark ? 0.25 : 0.87))
        .mask(alignment: .bottom) { Rectangle().frame(height: reachable ? 72 : 17) }
        .background { GeometryReader { g in Color.clear.onAppear { cardWidth = g.size.width } } }
        .scaleEffect(s, anchor: .bottom)
        .offset(x: still ? 0 : drag + leaving * 1.14 * cardWidth * exit, y: y)
        .opacity((entered ? 1 : 0) * (1 - exit) * (order > 2 && !listing ? 0 : 1))
        .blur(radius: still ? 0 : 10 * exit)
        .animation(still ? nil : .timingCurve(0.2, 0.72, 0.16, 1, duration: 0.35).delay(listing ? 0.055 * Double(order) : 0), value: listing)
        .contentShape(shape)
        .onTapGesture { if reachable { onTouch(); onTap() } }
        .simultaneousGesture(DragGesture(minimumDistance: 12)
            .onChanged { value in
                guard reachable, leaving == 0, abs(value.translation.width) > abs(value.translation.height) else { return }
                onTouch()
                drag = value.translation.width
            }
            .onEnded { _ in
                guard reachable, leaving == 0 else { return }
                if abs(drag) > cardWidth * 0.26 { leave(drag < 0 ? -1 : 1) }
                else { withAnimation(.timingCurve(0.2, 0.72, 0.16, 1, duration: 0.21)) { drag = 0 } }
            })
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(item.spoken)
        .accessibilityAddTraits(.isButton)
        .accessibilityHint(listing ? "Buka pot" : "Tampilkan semua kabar")
        .accessibilityAction(named: "Tutup kabar") { leave(1) }
        .accessibilityHidden(!reachable)
        .onAppear {
            // Each card comes up once, one after another (150 ms + 165 ms per place), on the arrival spring.
            if still { withAnimation(.easeOut(duration: 0.15)) { entered = true } }
            else { withAnimation(arrival.delay(0.15 + 0.165 * Double(min(order, 2)))) { entered = true } }
        }
    }

    /// Past a quarter of its width the card dissolves where it stands: text blurs, glass fades as it grows a little.
    private func leave(_ direction: CGFloat) {
        guard leaving == 0 else { return }
        leaving = direction
        if still { onDismiss(); return }
        withAnimation(.easeOut(duration: 0.15)) { exit = 1 }
        Task { @MainActor in try? await Task.sleep(nanoseconds: 150_000_000); onDismiss() }
    }
}
