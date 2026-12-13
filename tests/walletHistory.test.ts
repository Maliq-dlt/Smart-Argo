import assert from 'node:assert/strict'
import test from 'node:test'
import { balanceHistory, resample, sampleLedger, SAMPLES } from '../src/lib/walletHistory.ts'

test('balance history walks back from today through the ledger, like Android balanceHistory', () => {
  const today = new Date(2026, 11, 13, 15).getTime()
  const at = (daysAgo: number) => new Date(2026, 11, 13 - daysAgo, 12).getTime()
  const ledger = [{ id: 'a', points: 3, note: '', at: at(0) }, { id: 'b', points: -40, note: '', at: at(2) }, { id: 'c', points: 5, note: '', at: at(2) }]
  const h = balanceHistory(100, ledger, today, 4)
  assert.deepEqual(h.map(d => d.balance), [132, 97, 97, 100])
  assert.equal(new Date(h[3].day).getDate(), 13)
  assert.equal(new Date(h[0].day).getDate(), 10)
})

test('the practice month ends with this week and one exchange, and resample keeps the shape in 0..1', () => {
  const today = new Date(2026, 11, 13, 15).getTime()
  const ledger = sampleLedger(today, [1, 2, 0, 0, 2, 3, 2])
  assert.equal(ledger.filter(e => e.points < 0).length, 1)
  assert.equal(ledger[0].points, 2) // newest first: today's credit
  const month = balanceHistory(128, ledger, today, 30).map(d => d.balance)
  const r = resample(month)
  assert.equal(r.length, SAMPLES)
  assert.equal(Math.max(...r), 1)
  assert.ok(Math.min(...r) >= 0 && Math.min(...r) < 0.05) // samples fall between days, so the lowest day may sit just off a sample
  assert.equal(month[29], 128) // ends at today's balance; the exchange 12 days ago is a visible dip
  assert.deepEqual(resample([5, 5]), new Array(SAMPLES).fill(0.5))
})
