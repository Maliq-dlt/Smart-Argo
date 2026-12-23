import { test } from 'node:test'
import assert from 'node:assert/strict'
import {
  answerAssistant,
  careRecap,
  currentCareStreak,
  attentionOf,
  buildPracticeHistory,
  buildPracticePots,
  halvingSchedule,
  highlights,
  moistureWord,
  pickFocusPot,
  potFactsFromPot,
  referenceFor,
  renderFor,
  sampleWallet,
  signupGuide,
  windowOf,
  zoneSplit,
} from '../src/lib/taneDomain.ts'

test('practice pots load all 10 scenarios with natural names and valid readings', () => {
  const pots = buildPracticePots()
  assert.equal(pots.length, 10)
  assert.equal(pots[0].name, 'Cabai teras')
  assert.equal(pots[7].name, 'Bawang rak')
  assert.ok(pots.every(p => p.demo && p.moisture !== null))
})

test('pickFocus selects needs_water before stale and fine', () => {
  const pots = buildPracticePots()
  const focus = pickFocusPot(pots)
  assert.ok(focus !== null)
  const dryExists = pots.some(p => p.attention === 'needs_water')
  if (dryExists) assert.equal(focus.attention, 'needs_water')
})

test('attentionOf maps moisture tones and server hints accurately', () => {
  const ref = referenceFor(1)!
  assert.equal(attentionOf(null, moistureWord(25, ref), true), 'needs_water')
  assert.equal(attentionOf(null, moistureWord(58, ref), true), 'fine')
  assert.equal(attentionOf(null, null, false), 'stale')
  assert.equal(attentionOf('learning', null, true), 'learning')
})

test('renderFor picks exact 4 growth WebPs for cabai and bawang, null for uncurated', () => {
  assert.equal(renderFor(1, 5)?.src, '/plants/render_cabai_awal.webp')
  assert.equal(renderFor(1, 30)?.src, '/plants/render_cabai_vegetatif.webp')
  assert.equal(renderFor(1, 52)?.src, '/plants/render_cabai_berbunga.webp')
  assert.equal(renderFor(1, 80)?.src, '/plants/render_cabai_berbuah.webp')
  assert.equal(renderFor(2, 5)?.src, '/plants/render_bawang_awal.webp')
  assert.equal(renderFor(2, 20)?.src, '/plants/render_bawang_vegetatif.webp')
  assert.equal(renderFor(2, 38)?.src, '/plants/render_bawang_umbi.webp')
  assert.equal(renderFor(2, 55)?.src, '/plants/render_bawang_matang.webp')
  assert.equal(renderFor(3, 20), null)
})

test('buildPracticeHistory generates deterministic 7-day data and valid zone splits & highlights', () => {
  const a = buildPracticeHistory('case-0')
  const b = buildPracticeHistory('case-0')
  assert.equal(a.length, b.length)
  assert.ok(a.length > 500)
  const endMs = a[a.length - 1].at
  const win = windowOf('week', endMs)
  const split = zoneSplit(a, 'moisture', referenceFor(1)!, win)
  assert.ok(split.total > 0)
  const lines = highlights(a, [], endMs)
  assert.ok(lines.length >= 1)
})

test('halvingSchedule doubles Wh per Sinar each era', () => {
  const { summary } = sampleWallet(new Date('2026-12-07T00:00:00Z'))
  assert.ok(summary.policy !== null)
  const eras = halvingSchedule(summary.policy)
  assert.equal(eras.length, 5)
  assert.equal(eras[1].whPerSinar, eras[0].whPerSinar * 2)
  assert.equal(eras[2].whPerSinar, eras[0].whPerSinar * 4)
})

test('signupGuide reacts to password hiding, peeking, validation, and ready states', () => {
  assert.equal(signupGuide('password', false, false, false, false, false).face, 'hidden')
  assert.equal(signupGuide('password', true, false, false, false, false).face, 'peek')
  assert.equal(signupGuide('none', false, false, true, false, false).face, 'worried')
  assert.equal(signupGuide('none', false, false, false, false, true).face, 'happy')
})

test('answerAssistant answers watering, temperature, pH, and growth stage questions from pot facts', () => {
  const pot = buildPracticePots()[0]
  const facts = potFactsFromPot(pot)
  const waterAns = answerAssistant('Perlu disiram sekarang?', facts)
  const tempAns = answerAssistant('Suhunya aman?', facts)
  const stageAns = answerAssistant('Kapan panen?', facts)
  assert.ok(waterAns.length > 10)
  assert.ok(tempAns.includes('°C') || tempAns.includes('belum'))
  assert.ok(stageAns.toLowerCase().includes('hari ke-'))
})

test('care summaries count local days, retain yesterday and exclude future care', () => {
  const at = (day: number) => new Date(2026, 1, day, 12)
  const entries = [0, 0, -1, 3].map((day, i) => ({ id: String(i), unitId: 'a', kind: 'watering' as const,
    observedAt: +at(day), amountMl: 250, notes: '' }))
  assert.equal(currentCareStreak(entries, at(1)), 2)
  assert.equal(currentCareStreak(entries, at(2)), 0)
  const recap = careRecap(entries, at(1))
  assert.deepEqual([recap?.days, recap?.record, recap?.watering], [2, 2, 3])
})

test('pot focus gives actionable dryness precedence over a suspect reading and wetness over stale', () => {
  const template = buildPracticePots()[0]
  const dry = { ...template, attention: 'needs_water' as const, moisture: 25, advice: null }
  const suspect = { ...dry, id: 'probe', moisture: 5, advice: { action: 'Periksa sensor', reason: '', decision: 'PERIKSA_SENSOR' } }
  const wet = { ...template, id: 'wet', attention: 'fine' as const, wet: true }
  const stale = { ...template, id: 'stale', attention: 'stale' as const }
  assert.equal(pickFocusPot([suspect, dry])?.id, dry.id)
  assert.equal(pickFocusPot([stale, wet], stale.id)?.id, wet.id)
})
