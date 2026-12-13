import type { TaneCareEntry } from './taneDomain'

export const WEEKS = 53
export const DAY = 86_400_000

/** Waterings per day for the 53 weeks ending this week; column = week, row = weekday (Monday first). */
export function yearOfWatering(entries: TaneCareEntry[], now: number) {
  const today = new Date(now)
  today.setHours(0, 0, 0, 0)
  const start = new Date(today)
  start.setDate(start.getDate() - ((today.getDay() + 6) % 7) - (WEEKS - 1) * 7)
  const counts = new Array<number>(WEEKS * 7).fill(0)
  for (const e of entries) {
    if (e.kind !== 'watering') continue
    const d = new Date(e.observedAt)
    d.setHours(0, 0, 0, 0)
    const i = Math.round((d.getTime() - start.getTime()) / DAY)
    if (i >= 0 && i < counts.length) counts[i]++
  }
  const days = Math.round((today.getTime() - start.getTime()) / DAY) + 1
  return { start: start.getTime(), counts, days }
}

/**
 * A believable practice year for a practice pot (labelled "Contoh" in the UI): a watering every two to four days,
 * more often in the dry season (June–October in Indonesia). Seeded by the pot id so it never jumps between renders.
 */
export function exampleYear(potId: string, now: number): TaneCareEntry[] {
  let seed = [...potId].reduce((h, c) => (h * 31 + c.charCodeAt(0)) >>> 0, 7)
  const rand = () => ((seed = (seed * 1664525 + 1013904223) >>> 0) / 2 ** 32)
  const out: TaneCareEntry[] = []
  for (let at = now - (WEEKS * 7 - 3) * DAY; at < now; ) {
    const month = new Date(at).getMonth()
    const dry = month >= 5 && month <= 9
    out.push({ id: `contoh-${at}`, unitId: potId, kind: 'watering', observedAt: at, amountMl: 200, notes: '' })
    if (dry && rand() < 0.3) out.push({ id: `contoh-${at}-sore`, unitId: potId, kind: 'watering', observedAt: at + 8 * 3_600_000, amountMl: 150, notes: '' })
    at += (dry ? 1 + Math.floor(rand() * 2) : 2 + Math.floor(rand() * 3)) * DAY
  }
  return out
}
