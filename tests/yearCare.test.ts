import assert from 'node:assert/strict'
import test from 'node:test'
import { DAY, WEEKS, yearOfWatering } from '../src/lib/yearCare.ts'

test('a year of watering counts waterings per local day and ignores other care and old entries', () => {
  const now = new Date(2026, 11, 13, 15).getTime() // Sunday
  const at = (daysAgo: number, h = 9) => new Date(2026, 11, 13 - daysAgo, h).getTime()
  const entry = (kind: 'watering' | 'note', observedAt: number) => ({ id: String(observedAt), unitId: 'p', kind, observedAt, amountMl: kind === 'watering' ? 200 : null, notes: '' })
  const year = yearOfWatering([entry('watering', at(0)), entry('watering', at(0, 20)), entry('note', at(0)), entry('watering', at(3)), entry('watering', at(400))], now)
  assert.equal(new Date(year.start).getDay(), 1) // columns start on Monday
  assert.equal(year.days, WEEKS * 7) // today is Sunday: the last column is full
  assert.equal(year.counts[year.days - 1], 2)
  assert.equal(year.counts[year.days - 4], 1)
  assert.equal(year.counts.reduce((a, b) => a + b, 0), 3)
  assert.ok(now - year.start < WEEKS * 7 * DAY)
})

test('the practice example year is stable, inside the year, and waters more in the dry season', async () => {
  const { exampleYear } = await import('../src/lib/yearCare.ts')
  const now = new Date(2026, 11, 13, 15).getTime()
  const a = exampleYear('case-0', now), b = exampleYear('case-0', now)
  assert.deepEqual(a, b)
  const year = yearOfWatering(a, now)
  assert.equal(year.counts.reduce((x, y) => x + y, 0), a.length)
  const inMonth = (m: number) => a.filter(e => new Date(e.observedAt).getMonth() === m).length
  assert.ok(inMonth(7) > inMonth(1))
})
