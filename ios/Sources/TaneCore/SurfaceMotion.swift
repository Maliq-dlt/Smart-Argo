import Foundation

/// The in-app capsule lives inside the safe area. A camera cutout never reduces its touch target.
public struct TaneIslandFrame: Equatable, Sendable {
    public static let targetHeight: CGFloat = 44
    public static let foldedHeight: CGFloat = 28
    public static let cardWidth: CGFloat = 360
    public let width: CGFloat
    public let height: CGFloat
    public let verticalInset: CGFloat

    public init(availableWidth: CGFloat, progress: CGFloat) {
        let t = min(1, max(0, progress))
        let folded = min(108, max(0, availableWidth))
        let expanded = max(folded, min(Self.cardWidth, availableWidth - 28))
        width = folded + (expanded - folded) * t
        height = Self.foldedHeight + (72 - Self.foldedHeight) * t
        verticalInset = (Self.targetHeight - Self.foldedHeight) / 2 * (1 - t)
    }
}

/// Geometry in the host's local coordinates. A menu stays on the trigger side with enough space.
public struct TaneMenuFrame: Equatable, Sendable {
    public let rect: CGRect
    public let above: Bool
    public let pivotX: CGFloat

    public init(trigger: CGRect, bounds: CGRect, trailing: Bool, height: CGFloat, maxWidth: CGFloat = 284) {
        let down = bounds.maxY - trigger.maxY
        let up = trigger.minY - bounds.minY
        let placeAbove = down < min(224, height) && up > down
        let h = min(height, max(0, placeAbove ? up : down))
        let w = min(maxWidth, bounds.width)
        let x = min(max(bounds.minX, trailing ? trigger.maxX - w : trigger.minX), bounds.maxX - w)
        let y = placeAbove ? trigger.minY - h : trigger.maxY
        above = placeAbove
        rect = CGRect(x: x, y: y, width: w, height: h)
        pivotX = min(1, max(0, (trigger.midX - x) / max(w, 1)))
    }
}

/// Start from the control's footprint. The weather panel widens before unfolding.
public enum TaneOpening: Sendable {
    case stretch, grow, unfold

    public func scale(trigger: CGSize, panel: CGSize, progress: CGFloat) -> CGSize {
        let t = min(1, max(0, progress))
        let startWidth = min(1, max(0.16, trigger.width / max(1, panel.width)))
        let startHeight = self == .grow ? min(1, max(0.055, trigger.height / max(1, panel.height))) : 0.055
        let horizontal = self == .unfold ? t * (2 - t) : t
        return CGSize(width: startWidth + (1 - startWidth) * horizontal,
                      height: startHeight + (1 - startHeight) * t)
    }
}

public enum SurfaceMotion {
    public static func poolLevel(percent: Double?, impact: Double) -> Double? {
        guard let value = percent, (0...100).contains(value) else { return nil }
        let rise = impact > 0 && impact < 1 ? sin(.pi * impact) * 0.09 : 0
        return min(1, value / 100 + rise)
    }

    public static func choiceReveal(order: Int, progress: CGFloat) -> CGFloat {
        let delay = CGFloat(max(0, min(5, order))) * 0.07
        return max(0, min(1, (progress - 0.25 - delay) / 0.4))
    }

    public static func cellReveal(index: Int, elapsed: Double) -> Double {
        let diagonal = index / 24 + index % 24
        return min(1, max(0, (elapsed - Double(diagonal) * 0.032) / 0.256))
    }
}
