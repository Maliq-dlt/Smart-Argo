import { Nagi } from './tane/Mascots'
import type { Face } from '../lib/taneDomain'
import { MOOD_LABEL as moods } from '../lib/mascot'

const faces: Record<keyof typeof moods, { face: Face; look: number | null; lookY: number | null }> = {
  ready: { face: 'happy', look: 0, lookY: 0 },
  calm: { face: 'neutral', look: 0.3, lookY: 0 },
  care: { face: 'worried', look: 0, lookY: 0.4 },
  alert: { face: 'sad', look: 0, lookY: -0.3 },
  unknown: { face: 'focus', look: 0.6, lookY: -0.4 },
}

/** Tane's Nagi mascot worn as the pot pill avatar. Its face follows the settled rule status, never a measured health diagnosis. */
export default function PlantMood({ mood }: { mood: keyof typeof moods }) {
  const label = `Mood tanaman: ${moods[mood]}. Ekspresi mengikuti status aturan, bukan diagnosis kesehatan tanaman.`
  const { face, look, lookY } = faces[mood]
  return <figure className="plant-mood" data-mood={mood} title={label}>
    <Nagi width={32} face={face} look={look} lookY={lookY} interactive={false} draggable={false} label={label} />
    <figcaption className="sr-only">{label}</figcaption>
  </figure>
}
