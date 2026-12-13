/// Presentation state only. A retry creates a new widget. A delayed callback from a retired
/// widget must not finish a later attempt or submit the same form twice.
public struct VerificationProgress: Equatable, Sendable {
    public enum Phase: Sendable { case waiting, interactive, retry, finished }
    public private(set) var phase: Phase = .waiting
    public private(set) var attempt = 0

    public init() {}

    public mutating func showInteraction(_ visible: Bool, from source: Int) {
        guard source == attempt, phase != .finished else { return }
        if visible { phase = .interactive }
        else if phase == .interactive { phase = .waiting }
    }

    public mutating func timeout(from source: Int) {
        if phase == .waiting { fail(from: source) }
    }

    public mutating func fail(from source: Int) {
        if source == attempt && phase != .finished { phase = .retry }
    }

    public mutating func retry() {
        guard phase == .retry else { return }
        attempt += 1
        phase = .waiting
    }

    /// Only the widget's successful completion calls this, including late automatic recovery.
    public mutating func finish(from source: Int) -> Bool {
        guard source == attempt, phase != .finished else { return false }
        phase = .finished
        return true
    }
}
