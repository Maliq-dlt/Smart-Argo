import { checkBeforeWatering, statusWords, type TanePot, type TaneSensor, type TaneCareEntry } from '../../lib/taneDomain.ts'

export function potStatus(pot: TanePot, waiting: boolean) {
  if (waiting) return { label: 'Siram dicatat', tone: 'recorded' } as const
  if (checkBeforeWatering(pot)) return { label: 'Perlu dicek', tone: 'check' } as const
  const label = statusWords(pot.attention, pot.wet, pot.moisture !== null || pot.demo || !!pot.unitId)
  const tone = pot.attention === 'stale' || pot.moisture === null ? 'stale' :
    pot.attention === 'needs_water' ? 'dry' : pot.wet ? 'wet' : pot.attention === 'fine' ? 'ok' : 'learn'
  return { label, tone } as const
}

export function sensorSummary(pot: TanePot, waiting: boolean) {
  const { label } = potStatus(pot, waiting)
  return pot.moisture === null ? label : label + ' · ' + Math.round(pot.moisture) + '%'
}

// Keep the acknowledgement through the undo window and until an actual newer
// measurement arrives. An old journal alone cannot establish an offline pot's state.
export function awaitingWaterReading(
  pots: readonly TanePot[],
  entries: readonly TaneCareEntry[],
  confirmed: Readonly<Record<string, number>>,
) {
  const latest = new Map(Object.entries(confirmed))
  for (const e of entries) {
    if (e.kind === 'watering') latest.set(e.unitId, Math.max(e.observedAt, latest.get(e.unitId) ?? 0))
  }
  return new Set(pots.filter(p => {
    const unit = p.unitId ?? p.id
    const recorded = latest.get(unit)
    if (recorded === undefined) return false
    if (p.measuredAt === null) return confirmed[unit] !== undefined
    return recorded >= p.measuredAt
  }).map(p => p.id))
}

export function readingLabel(sensor:TaneSensor, value:number) {
  const n=value.toLocaleString('id-ID',{maximumFractionDigits:1, minimumFractionDigits:sensor==='moisture'?0:1})
  return sensor==='moisture'? n+'%' : sensor==='ph'? 'pH '+n : n+' °C'
}
