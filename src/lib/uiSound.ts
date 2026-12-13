// A short, quiet synthesized glide for special UI motions (the web twin of Android's UISoundTone).
// Only called from a user gesture, so the AudioContext is allowed to start.
let audio: AudioContext | null = null

export function playGlide(fromHz: number, toHz: number, ms = 140, gain = 0.035) {
  try {
    audio ??= new AudioContext()
    const t = audio.currentTime, end = t + ms / 1000
    const osc = audio.createOscillator(), amp = audio.createGain()
    osc.type = 'sine'
    osc.frequency.setValueAtTime(fromHz, t)
    osc.frequency.exponentialRampToValueAtTime(toHz, end)
    amp.gain.setValueAtTime(0, t)
    amp.gain.linearRampToValueAtTime(gain, t + 0.015)
    amp.gain.exponentialRampToValueAtTime(0.0001, end)
    osc.connect(amp).connect(audio.destination)
    osc.start(t)
    osc.stop(end + 0.02)
  } catch {
    // No audio device or blocked: the motion still explains the change on its own.
  }
}
