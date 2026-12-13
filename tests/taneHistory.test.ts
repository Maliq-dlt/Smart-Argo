import assert from 'node:assert/strict'
import test from 'node:test'
import { readJournal, readWeek } from '../src/lib/taneHistory.ts'

const unit = 'd3772365-e0cd-48f5-a212-c5a55b964e2b'
const id = '54ca17a7-ca2d-4596-8214-4c7bd0eb26c0'
const snapshot = '2026-12-12T08:00:00.232323+00:00'
const at = '2026-12-11T07:30:00.733443+00:00'
const row = { id, unit_id: unit, sensor_id: 'soil_temperature', quality_status: 'ok', value_nullable: 29,
  error_message: null, measured_at: at, received_at: snapshot, clock_status: 'synced', source: 'device', boot_id: unit, sequence: 1 }
const first = { unit_id: unit, snapshot_as_of: snapshot, readings: [row], next_cursor: { measured_at: at, id } }
const signal = new AbortController().signal

test('Riwayat Tane mempertahankan waktu mikrodetik dan rentang, lalu mengurutkan bacaan dari yang terlama', async () => {
  const older = '2026-12-10T01:30:00.511511+00:00'
  const calls: unknown[] = []
  const result = await readWeek({ rpc: async (name, body) => {
    assert.equal(name, 'read_my_measurement_history')
    calls.push(body)
    return calls.length === 1 ? first : { ...first, next_cursor: null, readings: [
      { ...row, id: unit, measured_at: older, sensor_id: 'soil_ph', quality_status: 'not_measured', value_nullable: null, clock_status: 'unsynced' },
    ] }
  } }, unit, signal, Date.parse(snapshot))
  const range = { p_unit_id: unit, p_limit: 120, p_from: '2026-12-05T08:00:00.232Z', p_to: '2026-12-12T08:00:00.232Z' }
  assert.deepEqual(calls, [range, { ...range, p_snapshot_as_of: snapshot, p_cursor_at: at, p_cursor_id: id }])
  assert.deepEqual(result, [
    { sensor: 'ph', at: Date.parse(older), quality: 'not_measured', synced: false, value: null },
    { sensor: 'temperature', at: Date.parse(at), quality: 'ok', synced: true, value: 29 },
  ])
})

test('Riwayat Tane menolak unit berbeda, snapshot berubah, dan kursor yang berulang', async () => {
  await assert.rejects(readWeek({ rpc: async () => ({ ...first, unit_id: id }) }, unit, signal), /Unit riwayat/)
  let n = 0
  await assert.rejects(readWeek({ rpc: async () => n++ === 0 ? first : { ...first, snapshot_as_of: at, next_cursor: null } }, unit, signal), /Snapshot/)
  await assert.rejects(readWeek({ rpc: async () => first }, unit, signal), /Kursor/)
})

test('Pindah pot membatalkan hasil tertunda tanpa mengambil halaman berikutnya', async () => {
  const controller = new AbortController()
  let calls = 0
  await assert.rejects(readWeek({ rpc: async () => { calls++; controller.abort(); return first } }, unit, controller.signal), { name: 'AbortError' })
  assert.equal(calls, 1)
})

test('Jurnal memetakan catatan tanpa mengubah unit dan menolak entri pot lain', async () => {
  const entry = { unit_id: unit, id, observed_at: at, amount_ml: 125, kind: 'watering', notes: null }
  const journal = { snapshot_as_of: snapshot, entries: [entry], next_cursor: null }
  assert.deepEqual(await readJournal({ rpc: async (name, body) => {
    assert.equal(name, 'read_my_care_journal')
    assert.deepEqual(body, { p_unit_id: unit, p_limit: 100 })
    return journal
  } }, unit), [{ unitId: unit, id, observedAt: Date.parse(at), amountMl: 125, kind: 'watering', notes: '' }])
  await assert.rejects(readJournal({ rpc: async () => journal }, id), /Unit jurnal/)
})
