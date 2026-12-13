import test from 'node:test'
import assert from 'node:assert/strict'
import { assistantTopic, potTopics } from '../src/lib/assistantTopic.ts'
import { askSensor, weatherTarget, weatherReply } from '../src/lib/potAssistant.ts'
import { liveCondition, potMoistureWord } from '../src/lib/taneDomain.ts'
import type { GardenBook } from '../src/lib/garden.ts'

const garden = {
  slots: [{ id: 'a', siteId: 'roof' }, { id: 'b', siteId: 'room' }],
  sites: [
    { id: 'room', placement: 'indoor', location: { lat: -5, lon: 105 } },
    { id: 'roof', placement: 'rooftop', location: { lat: -6.21345, lon: 106.8456 } },
  ],
} as GardenBook

test('weather follows exact slot, excludes indoor and unassigned places and rounds before leaving the browser', () => {
  assert.deepEqual(weatherTarget(garden, 'a'), { lat: -6.21, lon: 106.85 })
  for (const id of [null, 'b', 'other']) assert.equal(weatherTarget(garden, id), null)
  assert.match(weatherReply(null), /belum tersedia/)
  assert.match(weatherReply({ condition: 'badai', tempC: 29, rainMm: 2, at: '2026-12-12T19:00' }), /badai.*29.*2 mm.*19:00/i)
})

test('all canonical topics survive a round trip through the server classifier', () => {
  for (const [topic, text] of Object.entries(potTopics)) assert.equal(assistantTopic(text), topic)
})

const device = { unit_id: 'a', device_id: 'sensor1', device_status: 'active', placed: true }
const other = { ...device, device_id: 'sensor2' }
function client(units: unknown[], wrong = false) {
  const sent: string[][] = []
  return {
    sent,
    rpc: async () => ({ units }),
    explain: async (unit: string, sensor: string, request: string, q: string) => {
      sent.push([unit, sensor, q])
      return { ok: true, snapshot: { unit_id: unit, device_id: wrong ? 'other' : sensor, request_id: request,
        decision_payload: { source_mode: 'ai_explained', ai_status: 'ok', ai: { answer: 'Cek media pot.' } } } }
    },
  }
}
test('owner chat chooses only one active device and sends only the preset question', async () => {
  const api = client([{ ...other, unit_id: 'b' }, { ...other, placed: false }, device])
  assert.match(await askSensor(api, 'a', 'water') ?? '', /AI.*Cek media/)
  assert.deepEqual(api.sent, [['a', 'sensor1', potTopics.water]])
})
test('ambiguous sensors, expired sheet and a mismatched response never produce a chat message from another pot', async () => {
  for (const units of [[device, other], [{ ...device, device_status: 'revoked' }], [{ ...device, unit_id: 'b' }]]) {
    const api = client(units)
    assert.equal(await askSensor(api, 'a', 'water'), null)
    assert.deepEqual(api.sent, [])
  }
  const late = client([device])
  assert.equal(await askSensor(late, 'a', 'health', () => false), null)
  assert.deepEqual(late.sent, [])
  assert.equal(await askSensor(client([device], true), 'a', 'water'), null)
})

test('calibrated pot status stays consistent across the focus card, detail and mascot', () => {
  const pot = { moisture: 25, demo: false, wet: false, slotId: 'slot' }
  for (const [tone, expected] of [['dry', 'dry'], ['ok', 'ok'], ['learn', 'learn'], ['check', undefined]] as const) {
    const attention = liveCondition(tone)
    assert.equal(potMoistureWord({ ...pot, attention }, null)?.tone, expected)
  }
})
