// Web twin of Android Wallet.kt balanceHistory / sampleLedger / resample (section 30), so the wallet reads the same.
const DAY = 86_400_000

export interface LedgerEntry { id: string; points: number; note: string; at: number }

const dayStart = (ms: number) => { const d = new Date(ms); d.setHours(0, 0, 0, 0); return d.getTime() }

/**
 * End-of-day available balance for the [days] days up to today, walked back from [now] through the signed ledger.
 * ponytail: holds for reservations are not in the ledger, so a past day shows what was spendable after today's holds.
 */
export function balanceHistory(now: number, ledger: LedgerEntry[], today: number, days: number): { day: number; balance: number }[] {
  const byDay = new Map<number, number>()
  for (const e of ledger) byDay.set(dayStart(e.at), (byDay.get(dayStart(e.at)) ?? 0) + e.points)
  let b = now
  const out: { day: number; balance: number }[] = []
  for (let k = 0; k < days; k++) {
    const d = dayStart(dayStart(today) - k * DAY + DAY / 2) // DST-safe step back one calendar day
    out.push({ day: d, balance: Math.max(0, b) })
    b -= byDay.get(d) ?? 0
  }
  return out.reverse()
}

/** The practice wallet's month: the example week's credits, earlier days on a fixed pattern, and one exchange. */
export function sampleLedger(today: number, weekCredits: number[]): LedgerEntry[] {
  const credits = [2, 1, 3, 2, 0, 2, 3, 1, 2, 2, 0, 1, 3, 2, 2, 1, 0, 2, 3, 2, 1, 2, 2, ...weekCredits]
  const noon = (daysAgo: number) => dayStart(dayStart(today) - daysAgo * DAY + DAY / 2) + 12 * 3_600_000
  const earned = credits.flatMap((c, i) => c ? [{ id: `contoh-${i}`, points: c, note: 'Energi panel', at: noon(credits.length - 1 - i) }] : [])
  return [...earned, { id: 'contoh-tukar', points: -40, note: 'Tukar Bibit cabai', at: noon(12) - 9.5 * 3_600_000 }].sort((a, b) => b.at - a.at)
}

export const SAMPLES = 48

/** A series squeezed into [SAMPLES] points between 0 (its lowest) and 1 (its highest), so two ranges can morph. */
export function resample(values: number[]): number[] {
  const lo = Math.min(...values), hi = Math.max(...values)
  return Array.from({ length: SAMPLES }, (_, k) => {
    const x = (k / (SAMPLES - 1)) * (values.length - 1)
    const i = Math.min(Math.max(0, Math.floor(x)), Math.max(0, values.length - 2))
    const v = values.length === 1 ? values[0] : values[i] + (values[i + 1] - values[i]) * (x - i)
    return hi === lo ? 0.5 : (v - lo) / (hi - lo)
  })
}
