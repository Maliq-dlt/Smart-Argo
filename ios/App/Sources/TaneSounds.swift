import AVFoundation
import TaneCore

/// Plays the code-made interface glides (TaneCore.UISoundTone). The ambient session mixes with other audio and keeps
/// quiet when the ring/silent switch is on silent, as Android keeps quiet outside the normal ringer mode.
@MainActor
enum TaneSounds {
    private static let engine = AVAudioEngine()
    private static let player = AVAudioPlayerNode()
    private static let format = AVAudioFormat(standardFormatWithSampleRate: UISoundTone.rate, channels: 1)
    private static var buffers: [UISoundCue: AVAudioPCMBuffer] = [:]
    private static var wired = false

    static func play(_ cue: UISoundCue) {
        guard let format else { return }
        do {
            if !wired {
                try AVAudioSession.sharedInstance().setCategory(.ambient, options: [.mixWithOthers])
                engine.attach(player)
                engine.connect(player, to: engine.mainMixerNode, format: format)
                wired = true
            }
            if !engine.isRunning { try engine.start() }
            guard let buffer = buffers[cue] ?? makeBuffer(cue, format) else { return }
            buffers[cue] = buffer
            player.stop()
            player.scheduleBuffer(buffer)
            player.play()
        } catch {
            // ponytail: a sound that cannot play is skipped; motion and haptics still confirm the gesture.
        }
    }

    private static func makeBuffer(_ cue: UISoundCue, _ format: AVAudioFormat) -> AVAudioPCMBuffer? {
        let samples = UISoundTone.samples(cue)
        guard let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: AVAudioFrameCount(samples.count)),
              let channel = buffer.floatChannelData?[0] else { return nil }
        buffer.frameLength = AVAudioFrameCount(samples.count)
        samples.withUnsafeBufferPointer { channel.update(from: $0.baseAddress!, count: samples.count) }
        return buffer
    }
}
