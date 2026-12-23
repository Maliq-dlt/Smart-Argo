/**
 * Tane domain logic — 1:1 port of the Android app's pure functions (Today.kt, Gauges.kt, Highlights.kt,
 * Charts.kt, Wallet.kt, Assistant.kt, AuthScreens.kt, Demo.kt). Pure TypeScript so both browser UI and
 * node unit tests run the exact same rules with zero invented numbers.
 */
import scenarios from './scenarios.json' with { type: 'json' }
import { evaluate, parseCase } from './agronomyEngine.ts'
import { speciesByCode, speciesOfCrop, speciesById } from './species.ts'

export type TaneSensor = 'moisture' | 'temperature' | 'ph'
export type Tone = 'dry' | 'ok' | 'wet' | 'learn'
export type Attention = 'needs_water' | 'stale' | 'learning' | 'fine'
export type Face = 'neutral' | 'happy' | 'sad' | 'closed' | 'surprised' | 'focus' | 'worried' | 'hidden' | 'peek'
export type Speaker = 'nagi' | 'ritsu'
export type HistoryRange = 'day' | 'week'
export type CareKind = 'watering' | 'fertilizing' | 'inspection' | 'note'
export type CareMark = 'water' | 'check' | 'none'

export interface Word { text: string; tone: Tone }
export interface Reference { low: number; wet: number; hotC: number; ph: [number, number] }
export interface Scale { min: number; max: number; step: number; major: number; labels: number[]; compactStep: number }

export interface TaneReading {
  sensor: TaneSensor
  quality: 'ok' | 'error' | 'not_measured'
  value: number | null
  at: number // epoch ms
  synced?: boolean
}

export interface TaneCareEntry {
  id: string
  unitId: string
  kind: CareKind
  observedAt: number // epoch ms
  amountMl: number | null
  notes: string
}

export interface TanePot {
  id: string
  name: string
  crop: string
  speciesId: number
  place: string | null
  day: number | null
  weather: string | null
  forecast?: import('./weather.ts').WeatherSnapshot
  outdoor: boolean
  moisture: number | null
  temperature: number | null
  ph: number | null
  measuredAt: number | null
  batteryVolts: number | null
  attention: Attention
  wet: boolean
  demo: boolean
  scenarioTitle: string | null
  advice: { action: string; reason: string; decision?: string } | null
  unitId: string | null
  slotId: string | null
  sessionId: string | null
  bandSource?: string | null
}

export interface HistoryWindow { from: number; to: number }
export interface BarPoint { value: number; at: number }
export interface DayTrace { values: (number | null)[]; from: number; fullDay: boolean }
export interface ZoneSplit { low: number; ok: number; high: number; total: number }
export interface DayRow { dayKey: string; date: Date; values: number[] } // NaN for empty

export interface EnergyPolicy {
  version: string
  whPerSinar: number
  era: number
  effectiveWh: number
  remainderWh: number
  dailyCap: number
  halvingDays: number | null
  nextHalvingAt: number | null
}
export interface EnergyDay {
  date: Date
  windows: number
  solarWh: number
  loadWh: number
  creditedPoints: number
}
export interface RewardBalance {
  confirmed: number
  reserved: number
  available: number
  active: boolean
}
export interface EnergySummary {
  days: EnergyDay[]
  policy: EnergyPolicy | null
}
export interface Era {
  index: number
  whPerSinar: number
  startsAt: number | null
}

export const SINAR = { NAME: 'Sinar', SYMBOL: 'SINAR' } as const

export const SENSOR_LABEL: Record<TaneSensor, string> = {
  moisture: 'Kelembapan',
  temperature: 'Suhu tanah',
  ph: 'pH tanah',
}

export const CARE_KIND_LABEL: Record<CareKind, string> = {
  watering: 'Siram',
  fertilizing: 'Pupuk',
  inspection: 'Periksa',
  note: 'Catatan',
}

export const CONDITION_LABEL: Record<string, string> = {
  cerah: 'Cerah',
  berawan: 'Berawan',
  mendung: 'Mendung',
  hujan: 'Hujan',
  badai: 'Badai',
  terik: 'Terik',
}

export function conditionLabel(c: string): string {
  return CONDITION_LABEL[c] ?? c.replace(/^\w/, ch => ch.toUpperCase())
}

// ─── References, words & scales (Gauges.kt) ──────────────────────────────────

export function referenceFor(speciesId: number): Reference | null {
  if (speciesId === 1) return { low: 39, wet: 88, hotC: 34, ph: [5.8, 6.8] }
  if (speciesId === 2) return { low: 28, wet: 81, hotC: 34, ph: [5.8, 6.8] }
  return null
}

// A live pot's calibrated band is evaluated by my_overview, independently of the demo crop ranges.
export function liveCondition(tone: import('./overview.ts').Tone): Attention {
  if (tone === 'dry') return 'needs_water'
  if (tone === 'learn') return 'learning'
  if (tone === 'ok' || tone === 'wet') return 'fine'
  return 'stale'
}

export function potMoistureWord(pot: Pick<TanePot, 'moisture' | 'demo' | 'attention' | 'wet' | 'slotId'>, ref: Reference | null): Word | null {
  if (pot.demo || !pot.slotId) return moistureWord(pot.moisture, ref)
  if (pot.moisture === null || pot.attention === 'stale') return null
  if (pot.attention === 'learning') return { text: 'Mengamati', tone: 'learn' }
  if (pot.attention === 'needs_water') return { text: 'Kering', tone: 'dry' }
  return pot.wet ? { text: 'Basah', tone: 'wet' } : { text: 'Cukup', tone: 'ok' }
}

export function moistureWord(value: number | null, ref: Reference | null): Word | null {
  if (!ref) return { text: 'Mengamati', tone: 'learn' }
  if (value === null) return null
  if (value < ref.low) return { text: 'Kering', tone: 'dry' }
  if (value < ref.low + 10) return { text: 'Mulai kering', tone: 'dry' }
  if (value >= ref.wet) return { text: 'Basah', tone: 'wet' }
  return { text: 'Cukup', tone: 'ok' }
}

export function temperatureWord(value: number | null, ref: Reference | null): Word | null {
  if (value === null || !ref) return null
  return value >= ref.hotC ? { text: 'Panas', tone: 'dry' } : { text: 'Di bawah batas panas', tone: 'ok' }
}

export function phWord(value: number | null, ref: Reference | null): Word | null {
  if (value === null || !ref) return null
  if (value < ref.ph[0]) return { text: 'Asam', tone: 'dry' }
  if (value > ref.ph[1]) return { text: 'Basa', tone: 'wet' }
  return { text: 'Sesuai', tone: 'ok' }
}

export const SCALES: Record<TaneSensor, Scale> = {
  moisture: { min: 0, max: 100, step: 2, major: 10, labels: [20, 40, 60, 80], compactStep: 5 },
  temperature: { min: 15, max: 40, step: 1, major: 5, labels: [20, 25, 30, 35], compactStep: 2.5 },
  ph: { min: 4, max: 9, step: 0.1, major: 0.5, labels: [5, 6, 7, 8], compactStep: 0.5 },
}

export function bandOf(sensor: TaneSensor, ref: Reference | null): [number, number] | null {
  if (!ref) return null
  if (sensor === 'moisture') return [ref.low, ref.wet]
  if (sensor === 'temperature') return [SCALES.temperature.min, ref.hotC]
  return ref.ph
}

export function tapeFraction(value: number, scale: Scale): number {
  return Math.max(0, Math.min(1, (value - scale.min) / (scale.max - scale.min)))
}

export function formatValue(sensor: TaneSensor, value: number): string {
  if (sensor === 'moisture') return String(Math.round(value))
  return value.toLocaleString('id-ID', { minimumFractionDigits: 1, maximumFractionDigits: 1 })
}

export function valueWithUnit(sensor: TaneSensor, value: number): string {
  if (sensor === 'moisture') return `${formatValue(sensor, value)}%`
  if (sensor === 'temperature') return `${formatValue(sensor, value)} °C`
  return `pH ${formatValue(sensor, value)}`
}

export function grouped(value: number): string {
  return Math.round(value).toLocaleString('id-ID')
}

export function wh(value: number): string {
  if (value >= 1000) return `${(value / 1000).toLocaleString('id-ID', { minimumFractionDigits: 1, maximumFractionDigits: 1 })} kWh`
  return `${Math.round(value)} Wh`
}

// ─── Today & attention (Today.kt) ────────────────────────────────────────────

const ATTENTION_ORDER: Record<Attention, number> = { needs_water: 0, stale: 1, learning: 2, fine: 3 }

export function attentionOf(care: string | null, word: Word | null, ready: boolean): Attention {
  if (care === 'below' || (care === null && ready && word?.tone === 'dry')) return 'needs_water'
  if (care === 'no_reading' || care === 'no_device' || !ready) return 'stale'
  if (care === 'learning' || word?.tone === 'learn') return 'learning'
  return 'fine'
}

export function pickFocus<T>(items: T[], getAttention: (item: T) => Attention, lastOpenedId: string | null, getId: (item: T) => string): T | null {
  if (!items.length) return null
  let urgent = items[0]
  for (const item of items) {
    if (ATTENTION_ORDER[getAttention(item)] < ATTENTION_ORDER[getAttention(urgent)]) urgent = item
  }
  if (getAttention(urgent) !== 'fine') return urgent
  return items.find(i => getId(i) === lastOpenedId) ?? urgent
}

export function checkBeforeWatering(pot: TanePot) {
  return pot.attention === 'needs_water' && ['PERIKSA_SIRAMAN', 'PERIKSA_SENSOR', 'PERIKSA_DRAINASE', 'PULIHKAN_DATA'].includes(pot.advice?.decision ?? '')
}

export function comparePotCare(a: TanePot, b: TanePot): number {
  const rank = (pot: TanePot) => pot.attention === 'needs_water' ? Number(checkBeforeWatering(pot)) : pot.wet && pot.attention === 'fine' ? 2 : ATTENTION_ORDER[pot.attention] + 2
  const margin = (pot: TanePot) => (pot.moisture ?? 100) - (referenceFor(pot.speciesId)?.low ?? 0)
  return rank(a) - rank(b) || (a.attention === 'needs_water' && b.attention === 'needs_water' ? margin(a) - margin(b) : 0)
}

export function pickFocusPot(pots: TanePot[], lastOpenedId: string | null = null): TanePot | null {
  const first = [...pots].sort(comparePotCare)[0]
  if (!first || first.wet || first.attention !== 'fine') return first ?? null
  return pots.find(p => p.id === lastOpenedId) ?? first
}

export function windowOf(range: HistoryRange, endMs = Date.now()): HistoryWindow {
  return { from: endMs - (range === 'week' ? 7 : 1) * 86_400_000, to: endMs + 1 }
}

export function drynessOf(pot: TanePot, ref: Reference | null): number {
  if (!ref || pot.moisture === null) return 0
  return Math.max(0, Math.min(1, (ref.low + 6 - pot.moisture) / Math.max(1, ref.low)))
}

export function greeting(hour: number): string {
  if (hour >= 4 && hour <= 10) return 'Selamat pagi'
  if (hour >= 11 && hour <= 14) return 'Selamat siang'
  if (hour >= 15 && hour <= 17) return 'Selamat sore'
  return 'Selamat malam'
}

export function firstName(name: string): string | null {
  const first = name.trim().split(/\s+/)[0]
  return first ? first : null
}

export function hello(hour: number, name: string): string {
  const f = firstName(name)
  return f ? `${greeting(hour)}, ${f}` : greeting(hour)
}

export function formatIndonesianDay(date: Date): string {
  const str = date.toLocaleDateString('id-ID', { weekday: 'long', day: 'numeric', month: 'long' })
  return str.charAt(0).toUpperCase() + str.slice(1)
}

export function formatHHMM(epochMs: number): string {
  const d = new Date(epochMs)
  return `${String(d.getHours()).padStart(2, '0')}.${String(d.getMinutes()).padStart(2, '0')}`
}

export function formatDayTime(epochMs: number): string {
  const d = new Date(epochMs)
  const dm = d.toLocaleDateString('id-ID', { day: 'numeric', month: 'short' })
  return `${dm}, ${formatHHMM(epochMs)}`
}

export function formatShortDay(date: Date): string {
  return date.toLocaleDateString('id-ID', { weekday: 'short' }).replace(/\.$/, '')
}

export function formatLongDay(date: Date): string {
  return date.toLocaleDateString('id-ID', { weekday: 'long' })
}

export function statusWords(attention: Attention, wet = false, hasSensor = true): string {
  if (!hasSensor) return 'Tanpa sensor'
  switch (attention) {
    case 'needs_water': return 'Perlu air'
    case 'stale': return 'Belum ada kabar'
    case 'learning': return 'Belajar'
    case 'fine': return wet ? 'Terlalu basah' : 'Cukup lembap'
  }
}

export function statusSentence(attention: Attention, wet: boolean, allFine: boolean, since: string | null): string {
  if (attention === 'needs_water') return 'Tanah mulai kering. Siram hari ini.'
  if (attention === 'stale') return since ? `Belum ada kabar sejak ${since}.` : 'Menunggu kabar pertama dari pot.'
  if (attention === 'learning') return 'Pot ini masih dikenali. Catat setiap siraman.'
  if (wet) return 'Tanah masih basah. Tunda siram dulu.'
  if (allFine) return 'Semua aman hari ini.'
  return 'Tanah cukup lembap.'
}

export function agoText(atMs: number | null, nowMs = Date.now()): string {
  if (atMs === null) return 'Belum ada bacaan'
  const mins = Math.max(0, Math.floor((nowMs - atMs) / 60_000))
  if (mins < 1) return 'Baru saja'
  if (mins < 60) return `${mins} menit lalu`
  if (mins < 24 * 60) return `${Math.floor(mins / 60)} jam lalu`
  return formatDayTime(atMs)
}

export const relativeTimeLabel = agoText

// ─── Plant Renders (PlantStage.kt) ───────────────────────────────────────────

export interface PlantRenderSpec {
  id: string
  src: string
  top: number
  phase: string
  reach: number
}

export const PLANT_RENDER_METRICS = {
  WIDTH: 1080,
  HEIGHT: 1180,
  POT_LEFT: 0.3519,
  POT_RIGHT: 0.6481,
  POT_BASE: 0.9746,
  RIM: 0.7195,
  FULL_REACH: 0.7195 - 0.0381,
} as const

const BASE_URL = (import.meta as ImportMeta & { env?: { BASE_URL?: string } }).env?.BASE_URL ?? '/'

const RENDERS: Record<string, PlantRenderSpec> = {
  CabaiAwal: { id: 'CabaiAwal', src: `${BASE_URL}plants/render_cabai_awal.webp`, top: 0.4992, phase: 'awal tumbuh', reach: 0.7195 - 0.4992 },
  CabaiVegetatif: { id: 'CabaiVegetatif', src: `${BASE_URL}plants/render_cabai_vegetatif.webp`, top: 0.2161, phase: 'vegetatif', reach: 0.7195 - 0.2161 },
  CabaiBerbunga: { id: 'CabaiBerbunga', src: `${BASE_URL}plants/render_cabai_berbunga.webp`, top: 0.1610, phase: 'berbunga', reach: 0.7195 - 0.1610 },
  CabaiBerbuah: { id: 'CabaiBerbuah', src: `${BASE_URL}plants/render_cabai_berbuah.webp`, top: 0.1085, phase: 'berbuah', reach: 0.7195 - 0.1085 },
  BawangAwal: { id: 'BawangAwal', src: `${BASE_URL}plants/render_bawang_awal.webp`, top: 0.4983, phase: 'awal tumbuh', reach: 0.7195 - 0.4983 },
  BawangVegetatif: { id: 'BawangVegetatif', src: `${BASE_URL}plants/render_bawang_vegetatif.webp`, top: 0.1729, phase: 'vegetatif', reach: 0.7195 - 0.1729 },
  BawangUmbi: { id: 'BawangUmbi', src: `${BASE_URL}plants/render_bawang_umbi.webp`, top: 0.2331, phase: 'pembentukan umbi', reach: 0.7195 - 0.2331 },
  BawangMatang: { id: 'BawangMatang', src: `${BASE_URL}plants/render_bawang_matang.webp`, top: 0.3754, phase: 'pematangan umbi', reach: 0.7195 - 0.3754 },
}

export function phaseNameFor(speciesId: number, day: number): string {
  const sp = speciesByCode(speciesId)
  if (!sp) return 'Mengamati'
  let current = sp.phases[0]?.name ?? 'Mengamati'
  for (const ph of sp.phases) {
    if (day >= ph.start) current = ph.name
  }
  return current
}

export function renderFor(speciesId: number, day: number | null): PlantRenderSpec | null {
  const d = day ?? 35
  const ph = phaseNameFor(speciesId, d)
  if (speciesId === 1) {
    if (ph === 'Berbuah') return RENDERS.CabaiBerbuah
    if (ph === 'Berbunga') return RENDERS.CabaiBerbunga
    return d < 14 ? RENDERS.CabaiAwal : RENDERS.CabaiVegetatif
  }
  if (speciesId === 2) {
    if (ph === 'Pematangan umbi') return RENDERS.BawangMatang
    if (ph === 'Pembentukan umbi') return RENDERS.BawangUmbi
    return d < 10 ? RENDERS.BawangAwal : RENDERS.BawangVegetatif
  }
  return null
}

// ─── Chart math (Charts.kt, Highlights.kt, Today.kt) ─────────────────────────

const GAP_MS = 90 * 60_000 // 90 minutes splits strokes

export function chartSegments(readings: TaneReading[], sensor: TaneSensor): TaneReading[][] {
  const rows = readings
    .filter(r => r.sensor === sensor && r.quality === 'ok' && r.value !== null && r.synced !== false)
    .sort((a, b) => a.at - b.at)
  if (!rows.length) return []
  const segments: TaneReading[][] = [[rows[0]]]
  for (let i = 1; i < rows.length; i++) {
    const prev = rows[i - 1], curr = rows[i]
    if (curr.at - prev.at > GAP_MS) segments.push([curr])
    else segments[segments.length - 1].push(curr)
  }
  return segments
}

export function plottedReadings(readings: TaneReading[], sensor: TaneSensor, window: HistoryWindow | null): TaneReading[][] {
  if (!window) return []
  return chartSegments(readings.filter(r => r.at >= window.from && r.at < window.to), sensor)
}

export function zoneOf(sensor: TaneSensor, value: number, ref: Reference): -1 | 0 | 1 {
  if (sensor === 'moisture') return value < ref.low ? -1 : value >= ref.wet ? 1 : 0
  if (sensor === 'temperature') return value >= ref.hotC ? 1 : 0
  return value < ref.ph[0] ? -1 : value > ref.ph[1] ? 1 : 0
}

export function zoneSplit(readings: TaneReading[], sensor: TaneSensor, ref: Reference, window: HistoryWindow): ZoneSplit {
  let low = 0, ok = 0, high = 0
  for (const segment of plottedReadings(readings, sensor, window)) {
    for (let i = 0; i < segment.length - 1; i++) {
      const a = segment[i], b = segment[i + 1]
      const ms = Math.max(0, b.at - a.at)
      const z = zoneOf(sensor, a.value!, ref)
      if (z === -1) low += ms
      else if (z === 1) high += ms
      else ok += ms
    }
  }
  return { low, ok, high, total: low + ok + high }
}

export function spanText(millis: number): string {
  const mins = Math.floor(millis / 60_000)
  const h = Math.floor(mins / 60), m = mins % 60
  if (h === 0) return `${m} menit`
  if (h >= 48 || m === 0) return `${h} jam`
  return `${h} jam ${m} menit`
}

export function barsOver(readings: TaneReading[], sensor: TaneSensor, window: HistoryWindow, count: number): (BarPoint | null)[] {
  const trusted = plottedReadings(readings, sensor, window).flat()
  if (!trusted.length) return []
  if (trusted.length <= count) return trusted.map(r => ({ value: r.value!, at: r.at }))
  const span = Math.max(1, window.to - window.from)
  const buckets: TaneReading[][] = Array.from({ length: count }, () => [])
  for (const r of trusted) {
    const idx = Math.max(0, Math.min(count - 1, Math.floor(((r.at - window.from) * count) / span)))
    buckets[idx].push(r)
  }
  return buckets.map(rows => {
    if (!rows.length) return null
    const avg = rows.reduce((sum, r) => sum + r.value!, 0) / rows.length
    return { value: avg, at: rows[rows.length - 1].at }
  })
}

export function dayTrace(readings: TaneReading[]): DayTrace | null {
  const trusted = chartSegments(readings, 'moisture').flat()
  if (!trusted.length) return null
  const to = trusted[trusted.length - 1].at
  const win: HistoryWindow = { from: to - 24 * 3600_000, to: to + 1 }
  const inWin = trusted.filter(r => r.at >= win.from)
  if (!inWin.length) return null
  const from = inWin[0].at
  const bars = barsOver(trusted, 'moisture', win, 24)
  if (bars.filter(Boolean).length < 4) return null
  return { values: bars.map(b => b?.value ?? null), from, fullDay: to - from >= 20 * 3600_000 }
}

export function dayRows(readings: TaneReading[], sensor: TaneSensor, window: HistoryWindow, bins: number): DayRow[] {
  const lastDate = new Date(window.to - 1)
  lastDate.setHours(0, 0, 0, 0)
  const firstMs = lastDate.getTime() - 6 * 86_400_000
  const sums = Array.from({ length: 7 }, () => new Float64Array(bins))
  const counts = Array.from({ length: 7 }, () => new Int32Array(bins))
  for (const segment of plottedReadings(readings, sensor, window)) {
    for (const r of segment) {
      const dt = new Date(r.at)
      const dayStart = new Date(dt.getFullYear(), dt.getMonth(), dt.getDate()).getTime()
      const d = Math.round((dayStart - firstMs) / 86_400_000)
      if (d >= 0 && d < 7) {
        const b = Math.max(0, Math.min(bins - 1, Math.floor(((dt.getHours() * 60 + dt.getMinutes()) * bins) / 1440)))
        sums[d][b] += r.value!
        counts[d][b]++
      }
    }
  }
  return Array.from({ length: 7 }, (_, d) => {
    const date = new Date(firstMs + d * 86_400_000)
    const values = Array.from({ length: bins }, (_, b) => (counts[d][b] === 0 ? Number.NaN : sums[d][b] / counts[d][b]))
    return { dayKey: date.toISOString().slice(0, 10), date, values }
  })
}

export function rhythmSummary(rows: DayRow[], sensor: TaneSensor): string {
  const bins = rows[0]?.values.length ?? 0
  if (!bins) return ''
  const known: { index: number; mean: number }[] = []
  for (let h = 0; h < bins; h++) {
    const vals = rows.map(r => r.values[h]).filter(v => !Number.isNaN(v))
    if (vals.length) known.push({ index: h, mean: vals.reduce((a, b) => a + b, 0) / vals.length })
  }
  if (!known.length) return 'Belum ada bacaan pada tujuh hari ini.'
  if (sensor === 'moisture') {
    const min = known.reduce((a, b) => (b.mean < a.mean ? b : a))
    const hour = Math.floor((min.index * 24) / bins)
    return `Tanah paling kering sekitar pukul ${String(hour).padStart(2, '0')}.00`
  }
  if (sensor === 'temperature') {
    const max = known.reduce((a, b) => (b.mean > a.mean ? b : a))
    const hour = Math.floor((max.index * 24) / bins)
    return `Tanah paling hangat sekitar pukul ${String(hour).padStart(2, '0')}.00`
  }
  const avg = known.reduce((s, k) => s + k.mean, 0) / known.length
  return `pH rata-rata ${formatValue('ph', avg)}`
}

// ─── Sorotan (Highlights.kt) ─────────────────────────────────────────────────

function dayDiff(fromMs: number, toMs: number): number {
  const a = new Date(fromMs), b = new Date(toMs)
  const da = Date.UTC(a.getFullYear(), a.getMonth(), a.getDate())
  const db = Date.UTC(b.getFullYear(), b.getMonth(), b.getDate())
  return Math.round((db - da) / 86_400_000)
}

function whenSaid(atMs: number, nowMs: number): string {
  const days = dayDiff(atMs, nowMs)
  const hour = `pukul ${formatHHMM(atMs)}`
  if (days <= 0) return hour
  if (days === 1) return `kemarin ${hour}`
  const dm = new Date(atMs).toLocaleDateString('id-ID', { day: 'numeric', month: 'short' })
  return `${dm} ${hour}`
}

function dayAgoText(atMs: number, nowMs: number): string {
  const days = dayDiff(atMs, nowMs)
  if (days <= 0) return `hari ini pukul ${formatHHMM(atMs)}`
  if (days === 1) return `kemarin pukul ${formatHHMM(atMs)}`
  return `${days} hari lalu`
}

export function highlights(readings: TaneReading[], journal: TaneCareEntry[], nowMs: number): string[] {
  const lastDay = (sensor: TaneSensor) => {
    const trusted = chartSegments(readings, sensor).flat()
    if (!trusted.length) return []
    const to = trusted[trusted.length - 1].at
    return trusted.filter(r => to - r.at <= 24 * 3600_000)
  }
  const out: string[] = []
  const moisture = lastDay('moisture')
  if (moisture.length >= 4 && moisture[moisture.length - 1].at - moisture[0].at >= 3600_000) {
    const change = Math.round(moisture[moisture.length - 1].value! - moisture[0].value!)
    const since = moisture[moisture.length - 1].at - moisture[0].at >= 20 * 3600_000
      ? 'dalam 24 jam terakhir'
      : `sejak ${whenSaid(moisture[0].at, nowMs)}`
    if (change <= -3) out.push(`Kelembapan turun ${-change}% ${since}.`)
    else if (change >= 3) out.push(`Kelembapan naik ${change}% ${since}.`)
    else out.push(`Kelembapan stabil ${since}.`)
  }
  const trustedMoisture = chartSegments(readings, 'moisture').flat()
  const lastWater = journal.filter(j => j.kind === 'watering').sort((a, b) => b.observedAt - a.observedAt)[0]
  if (lastWater) {
    const at = lastWater.observedAt
    const before = [...trustedMoisture].reverse().find(r => r.at <= at && at - r.at <= 3 * 3600_000)?.value ?? null
    const afterVals = trustedMoisture.filter(r => r.at > at && r.at - at <= 3 * 3600_000).map(r => r.value!)
    const after = afterVals.length ? Math.max(...afterVals) : null
    const rise = before !== null && after !== null ? Math.round(after - before) : null
    if (rise !== null && rise >= 2) out.push(`Siraman ${dayAgoText(at, nowMs)} menaikkan kelembapan ${rise}%.`)
    else out.push(`Terakhir disiram ${dayAgoText(at, nowMs)}${lastWater.amountMl ? `, ${Math.round(lastWater.amountMl)} mL` : ''}.`)
  }
  const temps = lastDay('temperature')
  if (temps.length >= 4) {
    const minT = Math.min(...temps.map(r => r.value!))
    const maxRow = temps.reduce((a, b) => (b.value! > a.value! ? b : a))
    if (maxRow.value! - minT >= 1.0) {
      out.push(`Tanah paling hangat ${formatValue('temperature', maxRow.value!)} °C ${whenSaid(maxRow.at, nowMs)}.`)
    }
  }
  return out
}

export function careMarks(entries: TaneCareEntry[], days = 30, nowMs = Date.now()): CareMark[] {
  const byDay = new Map<string, Set<CareKind>>()
  for (const e of entries) {
    const d = new Date(e.observedAt)
    const key = `${d.getFullYear()}-${d.getMonth()}-${d.getDate()}`
    if (!byDay.has(key)) byDay.set(key, new Set())
    byDay.get(key)!.add(e.kind)
  }
  const end = new Date(nowMs)
  end.setHours(0, 0, 0, 0)
  const out: CareMark[] = []
  for (let i = days - 1; i >= 0; i--) {
    const d = new Date(end.getTime() - i * 86_400_000)
    const key = `${d.getFullYear()}-${d.getMonth()}-${d.getDate()}`
    const kinds = byDay.get(key)
    if (!kinds || !kinds.size) out.push('none')
    else if (kinds.has('watering')) out.push('water')
    else out.push('check')
  }
  return out
}

// ─── Dompet Sinar (Wallet.kt) ────────────────────────────────────────────────

export function halvingSchedule(policy: EnergyPolicy, ahead = 3): Era[] {
  const days = policy.halvingDays
  const next = policy.nextHalvingAt
  const last = days === null || next === null ? policy.era : policy.era + ahead
  const eras: Era[] = []
  for (let k = 0; k <= last; k++) {
    const startsAt = days === null || next === null || k === 0
      ? null
      : next + (k - policy.era - 1) * days * 86_400_000
    eras.push({ index: k, whPerSinar: policy.effectiveWh * Math.pow(2, k - policy.era), startsAt })
  }
  return eras
}

export function nextSinarShare(policy: EnergyPolicy): number {
  return Math.max(0, Math.min(1, policy.remainderWh / Math.max(1, policy.effectiveWh)))
}

export function sampleWallet(today = new Date()): { balance: RewardBalance; summary: EnergySummary } {
  const base = new Date(today.getFullYear(), today.getMonth(), today.getDate())
  const policy: EnergyPolicy = {
    version: 'contoh',
    whPerSinar: 50,
    era: 1,
    effectiveWh: 100,
    remainderWh: 64,
    dailyCap: 10,
    halvingDays: 180,
    nextHalvingAt: base.getTime() + 64 * 86_400_000,
  }
  const harvests = [186, 242, 94, 0, 268, 301, 214]
  const days: EnergyDay[] = harvests.map((solarWh, i) => ({
    date: new Date(base.getTime() - (6 - i) * 86_400_000),
    windows: solarWh > 0 ? 96 : 0,
    solarWh,
    loadWh: solarWh * 0.4,
    creditedPoints: Math.floor(solarWh / policy.effectiveWh),
  }))
  return {
    balance: { confirmed: 128, reserved: 0, available: 128, active: true },
    summary: { days, policy },
  }
}

// ─── Assistant Nagi & Ritsu (Assistant.kt) ───────────────────────────────────

export interface PotFacts {
  name: string
  species: string
  speciesId: number
  day: number | null
  phase: string | null
  moisture: number | null
  word: Word | null
  temperature: number | null
  hot: boolean
  ph: number | null
  phWord: Word | null
  okShare: number | null
  range: string | null
}

export function potFactsFromPot(pot: TanePot, okShare: number | null = null, range: string | null = '24 jam'): PotFacts {
  const sp = speciesByCode(pot.speciesId) ?? speciesById(speciesOfCrop(pot.crop))
  const ref = sp.tier === 'kurasi' ? referenceFor(sp.speciesId) : null
  const phase = pot.day !== null ? phaseNameFor(sp.speciesId, pot.day) : null
  return {
    name: pot.name,
    species: sp.name,
    speciesId: sp.speciesId,
    day: pot.day,
    phase,
    moisture: pot.moisture,
    word: potMoistureWord(pot, ref),
    temperature: pot.temperature,
    hot: ref !== null && pot.temperature !== null && pot.temperature >= ref.hotC,
    ph: pot.ph,
    phWord: phWord(pot.ph, ref),
    okShare,
    range,
  }
}

const pct = (v: number) => `${Math.round(v)}%`

export function summaryLine(f: PotFacts): string {
  const hasReading = f.moisture !== null || f.temperature !== null || f.ph !== null
  if (!hasReading) return `Aku belum dapat kabar dari ${f.name}. Periksa daya dan Wi-Fi alatnya, ya.`
  if (f.moisture === null) return `Sensor lembap ${f.name} belum siap. Suhu dan pH tetap kupantau.`
  if (!f.word) return `Bacaan ${f.name} perlu diperiksa sebelum menilai kelembapan.`
  if (f.word?.text === 'Kering') return `Tanah ${f.name} kering, ${pct(f.moisture)}. Siram hari ini, ya.`
  if (f.word?.tone === 'dry') return `Tanah ${f.name} mulai kering, ${pct(f.moisture)}. Siram nanti sore.`
  if (f.word?.tone === 'wet') return `Tanah ${f.name} masih basah, ${pct(f.moisture)}. Tunda siram dulu.`
  if (f.word?.tone === 'ok') return `${f.name} aman. Tanah ${pct(f.moisture)} lembap${f.phase ? `, pas untuk tahap ${f.phase.toLowerCase()}` : ''}.`
  return `Tanah ${f.name} ${pct(f.moisture)} lembap. Aku masih mempelajari pola pot ini.`
}

export function moodFace(f: PotFacts | null): Face {
  if (!f || (f.moisture === null && f.temperature === null && f.ph === null)) return 'sad'
  if (f.word?.text === 'Kering' || f.hot) return 'worried'
  if (f.word?.tone === 'dry') return 'focus'
  return 'neutral'
}

export function stageTip(f: PotFacts): string | null {
  const key = `${f.speciesId}:${f.phase ?? ''}`
  switch (key) {
    case '1:Awal tanam':
    case '1:Vegetatif': return 'Cabai muda suka tanah lembap merata dan matahari pagi.'
    case '1:Berbunga': return 'Saat berbunga, jaga tanah tetap lembap. Kering lalu basah mendadak bisa membuat bunga cabai rontok.'
    case '1:Berbuah': return 'Petik cabai yang sudah merah supaya buah baru terus tumbuh. Siram dengan teratur.'
    case '2:Awal tanam':
    case '2:Vegetatif': return 'Bawang merah suka tanah lembap tapi tidak becek. Pastikan air bisa keluar dari dasar pot.'
    case '2:Pembentukan umbi': return 'Umbi sedang membesar. Siram teratur dan jangan sampai air tergenang.'
    case '2:Pematangan umbi': return 'Daun yang menguning menjelang panen itu wajar. Kurangi siram supaya umbi tidak busuk.'
    default: return null
  }
}

export function mascotLines(who: Speaker, f: PotFacts | null): string[] {
  if (!f) return ['Pilih satu pot dulu, nanti aku ceritakan keadaannya.']
  const ask = 'Klik aku dua kali kalau mau bertanya.'
  if (who === 'nagi') return [summaryLine(f), stageTip(f), ask].filter((x): x is string => Boolean(x))
  const parts = [
    f.temperature !== null ? `Suhu tanah ${valueWithUnit('temperature', f.temperature)}` : null,
    f.ph !== null ? `pH ${formatValue('ph', f.ph)}` : null,
  ].filter((x): x is string => Boolean(x))
  return [
    f.okShare !== null
      ? `Selama ${f.range ?? '24 jam'} terakhir, tanah ${f.name} ${Math.round(f.okShare * 100)}% waktu ada di rentang pas.`
      : summaryLine(f),
    parts.length ? `${parts.join(', ')}.` : null,
    ask,
  ].filter((x): x is string => Boolean(x))
}

function phaseAnswer(f: PotFacts): string {
  const sp = speciesByCode(f.speciesId)
  if (f.day === null) return `Tanggal tanam ${f.name} belum tercatat, jadi aku belum tahu tahapnya.`
  const next = sp?.phases.find(ph => ph.start > f.day!)
  const now = `${f.name} hari ke-${f.day}${f.phase ? `, tahap ${f.phase.toLowerCase()}` : ''}.`
  if (f.speciesId === 2 && f.phase === 'Pematangan umbi') return `${now} Panen bawang merah biasanya saat sebagian besar daun sudah menguning dan rebah.`
  if (next) return `${now} Tahap ${next.name.toLowerCase()} biasanya mulai sekitar hari ke-${next.start}, kira-kira ${next.start - f.day} hari lagi.`
  return now
}

export const ASSISTANT_SUGGESTIONS = ['Perlu siram?', 'Kapan panen?', 'Suhu aman?', 'Kenapa daun layu?', 'pH tanahnya?', 'Cuaca hari ini?'] as const

/** Local responses for practice and offline care. */
export function answerAssistant(question: string, f: PotFacts | null): string {
  if (!f) return mascotLines('nagi', null)[0]
  const q = question.toLowerCase()
  const has = (...words: string[]) => words.some(w => q.includes(w))
  if (has('pupuk')) return `Pemupukan belum tercatat untuk ${f.name}. Catat di Aktivitas setiap kali memupuk, supaya aku bisa mengingatnya.`
  if (has('siram', 'air', 'kering', 'basah', 'lembap')) return summaryLine(f)
  if (has('suhu', 'panas', 'dingin', 'hangat')) {
    if (f.temperature === null) return `Sensor suhu ${f.name} belum mengirim bacaan.`
    if (f.hot) return `Tanah sedang panas, ${valueWithUnit('temperature', f.temperature)}. Pindahkan pot ke tempat teduh di siang hari.`
    return `Suhu tanah ${valueWithUnit('temperature', f.temperature)}, masih di bawah batas panas.`
  }
  if (has('ph', 'asam', 'basa')) {
    if (f.ph === null) return `Sensor pH ${f.name} belum mengirim bacaan.`
    if (!f.phWord) return `pH tanah ${formatValue('ph', f.ph)}. Spesies ini belum punya rentang acuan.`
    return `pH tanah ${formatValue('ph', f.ph)}, ${f.phWord.text.toLowerCase()}.`
  }
  if (has('panen', 'kapan', 'berbuah', 'berbunga', 'umbi', 'tahap', 'hari ke', 'umur')) return phaseAnswer(f)
  if (has('layu', 'kuning', 'daun', 'sakit', 'kenapa', 'hama')) {
    const bits = [
      f.moisture !== null ? `tanah ${pct(f.moisture)}` : null,
      f.temperature !== null ? `suhu ${valueWithUnit('temperature', f.temperature)}` : null,
    ].filter(Boolean)
    return `Daun layu biasanya tanda tanah terlalu kering atau terlalu panas. ${bits.length ? `Sekarang ${bits.join(' dan ')}. ` : ''}Kalau tanah cukup lembap tapi daun tetap layu, periksa akar dan hama, lalu catat di Aktivitas.`
  }
  if (has('halo', 'hai', 'pagi', 'siang', 'sore', 'malam')) return `Halo! ${summaryLine(f)}`
  return `${summaryLine(f)} Aku bisa bantu soal siram, suhu, pH, dan tahap tumbuh.`
}

// ─── Signup guide (AuthScreens.kt) ───────────────────────────────────────────

export type SignupField = 'none' | 'name' | 'email' | 'password' | 'confirm'

export function signupGuide(
  field: SignupField,
  shown: boolean,
  error: boolean,
  short: boolean,
  mismatch: boolean,
  ready: boolean,
): { face: Face; line: string } {
  if (field === 'password' || field === 'confirm') {
    if (shown) return { face: 'peek', line: 'Aku tidak melihat, kok. Sembunyikan lagi kalau sudah.' }
    if (field === 'confirm') return { face: 'hidden', line: 'Ketik sekali lagi, supaya tidak ada yang salah ketik.' }
    return { face: 'hidden', line: 'Aku tutup mata dulu. Pakai minimal 10 karakter, ya.' }
  }
  if (error) return { face: 'worried', line: 'Ada yang belum beres. Lihat pesan di bawah, ya.' }
  if (short) return { face: 'worried', line: 'Sandinya masih kurang panjang. Minimal 10 karakter.' }
  if (mismatch) return { face: 'worried', line: 'Konfirmasi belum sama dengan sandi. Coba cek lagi.' }
  if (ready) return { face: 'happy', line: 'Sudah lengkap! Tinggal tekan Buat akun.' }
  if (field === 'name') return { face: 'focus', line: 'Nama ini aku pakai untuk menyapa. Nama panggilan juga boleh.' }
  if (field === 'email') return { face: 'focus', line: 'Email dipakai untuk masuk, dan untuk memulihkan akun kalau lupa sandi.' }
  return { face: 'neutral', line: 'Halo, aku Nagi. Aku temani mengisi ini, satu per satu.' }
}

// ─── Practice pots & 7-day synthetic history (Demo.kt) ───────────────────────

const PRACTICE_NAMES = [
  'Cabai teras', 'Cabai jendela', 'Cabai sudut', 'Cabai balkon', 'Cabai rak atas',
  'Cabai pagar', 'Cabai beranda', 'Bawang rak', 'Cabai halaman', 'Cabai genteng',
] as const

const PRACTICE_DAYS = [38, 62, 20, 47, 9, 66, 30, 41, 52, 14] as const
const PRACTICE_SKIES = ['berawan', 'cerah', 'hujan', 'cerah', 'mendung', 'berawan', 'cerah', 'hujan', 'berawan', 'cerah'] as const

const DEMO_EPOCH_MS = Date.now() - 12 * 60_000 - Math.max(...scenarios.flatMap(s => s.samples.map(r => r.t_h))) * 3_600_000

/** Seeded LCG + Box-Muller so every practice pot renders the same deterministic 7-day week across reloads. */
function makeRng(seed: number) {
  let s = (seed * 7919 + 17) >>> 0
  const next = () => {
    s = (Math.imul(1664525, s) + 1013904223) >>> 0
    return s / 0x100000000
  }
  const gaussian = () => {
    const u = Math.max(1e-7, next()), v = next()
    return Math.sqrt(-2 * Math.log(u)) * Math.cos(2 * Math.PI * v)
  }
  return { next, gaussian }
}

export function buildPracticePots(): TanePot[] {
  return scenarios.map((item, i) => {
    const potCase = parseCase(item)
    const evaluated = evaluate(potCase)
    const species = speciesById(speciesOfCrop(potCase.profile.crop))
    const ref = species.tier === 'kurasi' ? referenceFor(species.speciesId) : null
    const latestValid = [...potCase.samples].reverse().find(s => s.valid) ?? potCase.samples[potCase.samples.length - 1]
    const latestPh = [...potCase.samples].reverse().find(s => s.valid && s.ph !== null)?.ph ?? null
    const moisture = latestValid?.valid ? latestValid.moisture : null
    const temperature = latestValid?.valid ? latestValid.temp_c : null
    const word = moistureWord(moisture, ref)
    const attention = attentionOf(null, word, moisture !== null)
    const measuredAt = DEMO_EPOCH_MS + Math.round((latestValid?.t_h ?? potCase.now_h) * 3600_000)
    return {
      id: `case-${i}`,
      name: PRACTICE_NAMES[i] ?? `${potCase.profile.crop} ${i + 1}`,
      crop: potCase.profile.crop,
      speciesId: species.speciesId,
      place: null,
      day: PRACTICE_DAYS[i % PRACTICE_DAYS.length],
      weather: PRACTICE_SKIES[i % PRACTICE_SKIES.length],
      outdoor: true,
      moisture,
      temperature,
      ph: latestPh,
      measuredAt,
      batteryVolts: null,
      attention,
      wet: word?.tone === 'wet',
      demo: true,
      scenarioTitle: item.name,
      advice: { action: evaluated.action, reason: evaluated.reason, decision: evaluated.decision },
      unitId: `case-${i}`,
      slotId: null,
      sessionId: null,
    }
  })
}

const historyCache = new Map<string, TaneReading[]>()

/** Seven practice days before the scenario's first sample + the scenario's own readings (exact Demo.kt logic). */
export function buildPracticeHistory(unitId: string): TaneReading[] {
  const cached = historyCache.get(unitId)
  if (cached) return cached
  const index = Math.max(0, Math.min(scenarios.length - 1, Number(unitId.replace('case-', '')) || 0))
  const item = scenarios[index]
  const caseReadings: TaneReading[] = []
  for (const sample of item.samples) {
    const at = DEMO_EPOCH_MS + Math.round(sample.t_h * 3600_000)
    const valid = sample.valid
    const pairs: [TaneSensor, number | null][] = [
      ['moisture', sample.moisture],
      ['temperature', sample.temp_c],
      ['ph', sample.ph],
    ]
    for (const [sensor, val] of pairs) {
      caseReadings.push({
        sensor,
        quality: !valid ? 'error' : val === null ? 'not_measured' : 'ok',
        value: valid ? val : null,
        at,
        synced: true,
      })
    }
  }
  const firstAt = caseReadings.reduce((min, r) => Math.min(min, r.at), Number.POSITIVE_INFINITY)
  const startOf = (sensor: TaneSensor, fallback: number) =>
    caseReadings.find(r => r.sensor === sensor && r.at === firstAt && r.value !== null)?.value ?? fallback
  const rng = makeRng(index)
  let moisture = startOf('moisture', 55)
  const baseTemp = startOf('temperature', 27)
  const basePh = startOf('ph', 6.4)
  const stepMs = 30 * 60_000
  const weekReadings: TaneReading[] = []
  for (let at = firstAt - stepMs; at >= firstAt - 7 * 86_400_000; at -= stepMs) {
    const wibHour = ((at / 3600_000) + 7) % 24
    const sun = Math.max(0, Math.sin(((wibHour - 6) / 12) * Math.PI))
    moisture += (0.12 + 0.95 * sun) * (0.85 + 0.3 * rng.next())
    if (moisture > 86) moisture = 34 + 8 * rng.next()
    const hoursBefore = (firstAt - at) / 3600_000
    const daily = 26 + 4.5 * Math.sin(((wibHour - 8) / 24) * 2 * Math.PI) + rng.gaussian() * 0.3
    const temp = hoursBefore < 2 ? baseTemp + ((daily - baseTemp) * hoursBefore) / 2 : daily
    weekReadings.push(
      { sensor: 'moisture', quality: 'ok', value: Math.round(moisture * 10) / 10, at, synced: true },
      { sensor: 'temperature', quality: 'ok', value: Math.round(temp * 10) / 10, at, synced: true },
      { sensor: 'ph', quality: 'ok', value: Math.round((basePh + rng.gaussian() * 0.04) * 100) / 100, at, synced: true },
    )
  }
  const full = [...weekReadings, ...caseReadings].sort((a, b) => a.at - b.at)
  historyCache.set(unitId, full)
  return full
}

function calendarDay(d: Date) {
  return Date.UTC(d.getFullYear(), d.getMonth(), d.getDate()) / 86_400_000
}

export function currentCareStreak(entries: TaneCareEntry[], now = new Date()) {
  const days = new Set(entries.map(entry => calendarDay(new Date(entry.observedAt))))
  let cursor = calendarDay(now)
  if (!days.has(cursor)) cursor--
  let length = 0
  while (days.has(cursor--)) length++
  return length
}

/** Journal dates use the garden owner's local calendar, including across daylight-saving changes. */
export function careRecap(entries: TaneCareEntry[], now = new Date()) {
  const today = calendarDay(now)
  const eligible = entries.filter(e => calendarDay(new Date(e.observedAt)) <= today)
  const monthStart = new Date(now.getFullYear(), now.getMonth(), 1)
  const previous = new Date(now.getFullYear(), now.getMonth() - 1, 1)
  const usePrevious = now.getDate() <= 7 && eligible.some(e => e.observedAt >= +previous && e.observedAt < +monthStart)
  const start = usePrevious ? previous : monthStart
  const notes = eligible.filter(e => e.observedAt >= +start && (!usePrevious || e.observedAt < +monthStart))
  if (!notes.length) return null
  const days = [...new Set(notes.map(e => calendarDay(new Date(e.observedAt))))].sort((a, b) => a - b)
  let run = 0, record = 0
  days.forEach((value, i) => { run = value === days[i - 1] + 1 ? run + 1 : 1; record = Math.max(record, run) })
  const counts = new Map<string, number>()
  notes.forEach(e => counts.set(e.unitId, (counts.get(e.unitId) ?? 0) + 1))
  const top = [...counts].sort(([a, x], [b, y]) => y - x || a.localeCompare(b))[0][0]
  return { month: start.toLocaleDateString('id-ID', { month: 'long', year: 'numeric' }), days: days.length,
    watering: notes.filter(e => e.kind === 'watering').length, record, top }
}
