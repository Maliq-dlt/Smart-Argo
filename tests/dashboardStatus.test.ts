import test from 'node:test'
import assert from 'node:assert/strict'
import { buildPracticePots, type TaneCareEntry } from '../src/lib/taneDomain.ts'
import { awaitingWaterReading, potStatus, sensorSummary } from '../src/components/tane/potStatus.ts'

const pots = buildPracticePots()
const dry = pots.find(p => p.moisture === 30)!
const wet = pots.find(p => p.moisture === 95)!
const water: TaneCareEntry = { id:'w', kind:'watering', unitId:dry.unitId!, observedAt:dry.measuredAt! + 1000, amountMl:250, notes:'' }

test('dashboard, list and Ctrl+K expose the same water status', () => {
  assert.equal(sensorSummary(wet, false), 'Terlalu basah · 95%')
  assert.equal(potStatus(dry, false).label, 'Perlu air')
  assert.equal(potStatus(pots.find(p => p.moisture === 9)!, false).label, 'Perlu dicek')
  for (const p of pots) assert.ok(sensorSummary(p,false).startsWith(potStatus(p,false).label))
})

test('water is acknowledged for the right pot until a strictly newer reading or undo', () => {
  const pending = awaitingWaterReading(pots, [water], {})
  assert.deepEqual([...pending], [dry.id])
  assert.equal(potStatus(dry,pending.has(dry.id)).label, 'Siram dicatat')
  assert.equal(awaitingWaterReading([{ ...dry, measuredAt:water.observedAt }], [water], {}).size, 1)
  assert.equal(awaitingWaterReading([{ ...dry, measuredAt:water.observedAt+1 }], [water], {}).size, 0)
  assert.equal(awaitingWaterReading(pots, [], {}).size, 0)
  assert.equal(awaitingWaterReading(pots, [{...water,kind:'note'}], {}).size, 0)
})

test('old journal entries alone never mask a missing sensor timestamp', () => {
  const offline = { ...dry, demo:false, measuredAt:null, attention:'stale' as const }
  assert.equal(awaitingWaterReading([offline],[water],{}).size, 0)
  assert.equal(awaitingWaterReading([offline],[],{[water.unitId]:water.observedAt}).size, 1)
})
