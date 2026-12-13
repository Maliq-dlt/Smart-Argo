import { parseHistoryPage, parseJournalPage, type HistoryPage } from './deviceTelemetryClient.ts'
import type { ProductAccountClient } from './productAccountClient.ts'
import type { TaneCareEntry, TaneReading } from './taneDomain.ts'

type Client = Pick<ProductAccountClient, 'rpc'>

/** Follow the server snapshot, not a JS Date rounded to milliseconds. Stop when the unit changes. */
export async function readWeek(client: Client, unitId: string, signal: AbortSignal, now = Date.now()) {
  const range = { p_unit_id: unitId, p_limit: 120, p_from: new Date(now - 7 * 86400000).toISOString(), p_to: new Date(now).toISOString() }
  const seen = new Set<string>()
  const readings: TaneReading[] = []
  let page: HistoryPage | undefined
  do {
    signal.throwIfAborted()
    const next = page?.next
    const result = await client.rpc('read_my_measurement_history', {
      ...range, ...(next && { p_snapshot_as_of: page?.snapshot, p_cursor_at: next.measured_at, p_cursor_id: next.id }),
    })
    signal.throwIfAborted()
    if (result.unit_id !== unitId) throw new Error('Unit riwayat tidak sesuai.')
    const snapshot = page?.snapshot
    page = parseHistoryPage(result)
    if (snapshot && page.snapshot !== snapshot) throw new Error('Snapshot riwayat berubah.')
    if (page.next && seen.has(page.next.id)) throw new Error('Kursor riwayat berulang.')
    if (page.next) seen.add(page.next.id)
    for (const row of page.readings) {
      readings.push({
        sensor: row.sensor_id === 'soil_temperature' ? 'temperature' : row.sensor_id === 'soil_ph' ? 'ph' : 'moisture',
        quality: row.quality_status, value: row.value_nullable, at: Date.parse(row.measured_at), synced: row.clock_status === 'synced',
      })
    }
  } while (page.next)
  return readings.reverse()
}

export async function readJournal(client: Client, unitId: string): Promise<TaneCareEntry[]> {
  const result = await client.rpc('read_my_care_journal', { p_unit_id: unitId, p_limit: 100 })
  const page = parseJournalPage(result)
  if (Array.isArray(result.entries) && result.entries.some(row => row.unit_id !== unitId)) {
    throw new Error('Unit jurnal tidak sesuai.')
  }
  return page.entries.map(row => ({
    id: row.id, unitId, kind: row.kind, observedAt: Date.parse(row.observed_at), amountMl: row.amount_ml, notes: row.notes ?? '',
  }))
}
