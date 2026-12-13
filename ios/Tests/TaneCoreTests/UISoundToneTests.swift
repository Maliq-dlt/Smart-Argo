import XCTest
@testable import TaneCore

/// Mirrors Android's interfaceSoundsAreShortQuietAndEndInSilence.
final class UISoundToneTests: XCTestCase {
    func testInterfaceSoundsAreShortQuietAndEndInSilence() {
        for cue in UISoundCue.allCases {
            let pcm = UISoundTone.samples(cue)
            XCTAssertLessThanOrEqual(pcm.count, 44_100 * 120 / 1000, "\(cue) under 120 ms")
            XCTAssertEqual(pcm.first, 0, "\(cue) starts silent")
            XCTAssertLessThan(abs(pcm.last ?? 1), 0.0013, "\(cue) ends silent")
            XCTAssertLessThanOrEqual(pcm.map(abs).max() ?? 1, 0.16, "\(cue) stays quiet")
        }
    }
}
