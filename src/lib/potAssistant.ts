import { potTopics } from './assistantTopic.ts'
import type { GardenBook } from './garden.ts'
import type { ProductAccountClient } from './productAccountClient.ts'
import type { WeatherSnapshot } from './weather.ts'

type SensorTopic = Exclude<keyof typeof potTopics, 'weather'>
type AssistantClient = Pick<ProductAccountClient, 'rpc' | 'explain'>
function record(x: unknown): x is Record<string, unknown> {
  return x !== null && typeof x === 'object' && !Array.isArray(x)
}

/** A name, site order or another pot's coordinates are never substitutes for the selected slot. */
export function weatherTarget(book: GardenBook, slotId: string | null) {
  const slot = book.slots.find(s => s.id === slotId)
  const site = slot && book.sites.find(s => s.id === slot.siteId)
  if (!site?.location || !['outdoor', 'rooftop'].includes(site.placement)) return null
  const { lat, lon } = site.location
  if (!Number.isFinite(lat) || !Number.isFinite(lon) || Math.abs(lat) > 90 || Math.abs(lon) > 180) return null
  return { lat: Math.round(lat * 100) / 100, lon: Math.round(lon * 100) / 100 }
}

export function weatherReply(w?: Pick<WeatherSnapshot, 'condition' | 'tempC' | 'rainMm' | 'at'> | null) {
  if (!w) return 'Cuaca luar belum tersedia untuk pot ini. Periksa lokasi dan penempatan pot.'
  const time = w.at.slice(11, 16)
  return `Open-Meteo · ${w.condition}, suhu udara ${w.tempC} °C, hujan ${w.rainMm} mm${time ? ' pada ' + time + ' waktu setempat' : ''}.`
}

/** Re-resolve placement for every question. Server authorizes again before inference and at commit. */
export async function askSensor(api: AssistantClient, unit: string, topic: SensorTopic, current = () => true) {
  const { units } = await api.rpc('my_device_units')
  if (!Array.isArray(units) || !current()) return null
  const active = units.filter(record).filter(d => d.unit_id === unit && d.device_status === 'active')
  const placed = active.filter(d => d.placed === true)
  const devices = placed.length ? placed : active
  const sensor = devices[0]?.device_id
  if (devices.length !== 1 || typeof sensor !== 'string' || !sensor) return null
  const request = crypto.randomUUID()
  const response = await api.explain(unit, sensor, request, potTopics[topic])
  const snap = response.snapshot
  if (!current() || response.ok !== true || !record(snap) || snap.unit_id !== unit ||
      snap.device_id !== sensor || snap.request_id !== request) return null
  const result = snap.decision_payload
  if (!record(result)) return null
  if (result.source_mode === 'ai_explained' && result.ai_status === 'ok' && record(result.ai)) {
    const answer = result.ai.answer || result.ai.explanation
    if (typeof answer === 'string' && answer.trim()) return `AI · ${answer.trim()}`
  }
  if (result.source_mode === 'rule_fallback' && typeof result.action === 'string' && typeof result.reason === 'string') {
    return `Aturan sensor · ${result.action}. ${result.reason}`
  }
  return null
}
