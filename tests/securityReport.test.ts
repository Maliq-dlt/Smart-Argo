import assert from 'node:assert/strict'
import { spawnSync } from 'node:child_process'
import test from 'node:test'
import { logHttpRequest } from '../supabase/functions/_shared/observability.ts'
import { summarizeTraffic } from '../scripts/security-report.ts'

const until = Date.parse('2026-12-13T01:00:00.000Z')
const end = new Date(until).toISOString()
const id = '44444444-4444-4444-8444-444444444444'
const request = {
  entryPoint: 'gateway', operation: 'auth', requestId: id, method: 'POST',
  status: 200, outcome: 'completed', durationMs: 42,
} as const

function record(fields: Record<string, unknown> = {}) {
  return JSON.stringify({ ...request, event: 'http_request', timestamp: end, level: 'info', ...fields })
}
async function* chunks(text: string, size = 64) {
  const data = Buffer.from(text)
  for (let i = 0; i < data.length; i += size) yield data.subarray(i, i + size)
}
function report(lines: string[]) {
  return summarizeTraffic(chunks(lines.join('\n')), until, 15)
}

test('the shared logger accepts only fixed labels, even at the untyped gateway boundary', async () => {
  const logs: string[] = []
  const write = (fields: Record<string, unknown>) => logHttpRequest({ ...request, ...fields }, line => logs.push(line))
  for (const field of ['operation', 'entryPoint', 'outcome', 'status', 'durationMs']) write({ [field]: 'private-value' })
  write({ method: 'private-value', requestId: 'private-value', email: 'private-value' })
  assert.equal(logs.length, 1)
  assert.doesNotMatch(logs[0], /private-value|email/)
  const event = JSON.parse(logs[0])
  assert.equal(event.method, 'OTHER')
  assert.match(event.requestId, /^[0-9a-f-]{36}$/)
  const result = await summarizeTraffic(chunks(logs[0]), Date.parse(event.timestamp), 15)
  assert.equal(result.groups[0].requests, 1)
})

test('independent gateway and edge counters never merge clients or emit request identifiers', async () => {
  const edge = { entryPoint: 'edge', operation: 'unit-explanation' }
  const result = await report([
    ...Array.from({ length: 5 }, () => record({ ...edge, status: 429 })),
    record({ ...edge, entryPoint: 'gateway', status: 403 }),
    record({ ...edge, entryPoint: 'gateway', status: 401 }),
    record({ ...edge, entryPoint: 'gateway', status: null, outcome: 'aborted' }),
    record({ ...edge, entryPoint: 'gateway', status: 503, outcome: 'error' }),
  ])
  assert.equal(result.groups.length, 2)
  const fn = result.groups.find(g => g.entryPoint === 'edge')!
  const api = result.groups.find(g => g.entryPoint === 'gateway')!
  assert.equal(fn.requests, 5)
  assert.equal(fn.rateLimited, 5)
  assert.deepEqual(fn.signals, ['rate_limited'])
  assert.equal(api.requests, 4)
  assert.deepEqual([api.unauthorized, api.forbidden, api.serverErrors, api.aborted], [1, 1, 1, 1])
  assert.deepEqual(api.signals, [])
  assert.ok(!JSON.stringify(result).includes(id))
})

test('time window is open on the left, closed on the right and independent of input ordering', async () => {
  const at = (offset: number) => record({ timestamp: new Date(until + offset).toISOString() })
  const result = await report([at(1), at(0), at(-900_000), at(-899_999), record({ method: 'OPTIONS' }),
    record({ operation: 'static' }), record({ operation: 'health' }), '{"event":"gateway_ready"}'])
  assert.equal(result.groups[0].requests, 2)
  assert.equal(result.outsideWindow, 2)
  assert.equal(result.ignored, 4)
  assert.equal(result.state, 'observed')
})

test('a malformed or oversized line cannot pollute the report or consume the next record', async () => {
  const lines = [
    record({ operation: 'private-value' }), record({ entryPoint: 'private-value' }),
    record({ status: null }), record({ outcome: 'aborted' }), record({ timestamp: 'yesterday' }),
    record({ durationMs: -1 }), record({ status: 600 }), record({ method: 'private-value' }),
    'private-value', 'null', record({ email: 'private-value' }), 'x'.repeat(100_000),
    record({ status: 401 }),
  ]
  const result = await summarizeTraffic(chunks(lines.join('\r\n'), 13), until, 15)
  assert.equal(result.rejected, lines.length - 1)
  assert.equal(result.groups[0].unauthorized, 1)
  assert.equal(result.state, 'incomplete')
  assert.doesNotMatch(JSON.stringify(result), /private-value|email|xxxx/)
})

test('signals require both volume and proportion within one operation', async () => {
  const many = (status: number, count: number) => Array.from({ length: count }, () => record({ status }))
  const high = await report([...many(401, 5), ...many(403, 5), ...many(502, 3)])
  assert.deepEqual(high.groups[0].signals, ['access_denied', 'server_errors'])
  assert.equal(high.state, 'review')
  const low = await report([...many(200, 100), ...many(401, 10), ...many(502, 3)])
  assert.deepEqual(low.groups[0].signals, [])
})

test('the local startup banner is ignored and p95 is a bounded estimate of completed durations', async () => {
  const banner = 'Starting local PostgreSQL, Supabase Auth and PostgREST...'
  const lines = [banner, ...Array.from({ length: 19 }, () => record({ durationMs: 251 })),
    record({ durationMs: 60_001 }), record({ status: null, outcome: 'aborted', durationMs: 99_000 })]
  const result = await report(lines)
  assert.equal(result.ignored, 1)
  assert.equal(result.rejected, 0)
  assert.equal(result.groups[0].p95Duration, '<=500ms')
  assert.equal((await report([record({ durationMs: 60_001 })])).groups[0].p95Duration, '>60000ms')
  assert.equal((await report([record({ status: null, outcome: 'aborted' })])).groups[0].p95Duration, null)
  assert.equal((await report([banner + ' unexpected', record()])).state, 'incomplete')
})

test('CLI has explicit non-blocking and check modes and never prints untrusted input', () => {
  const run = (input: string, ...args: string[]) => spawnSync(process.execPath, [
    '--experimental-strip-types', 'scripts/security-report.ts', '--until', end, ...args,
  ], { input, encoding: 'utf8', timeout: 10000 })
  const traffic = (record({ status: 503 }) + '\n').repeat(3)
  assert.equal(run(traffic).status, 0)
  assert.equal(run(traffic, '--check').status, 1)
  assert.equal(run(record(), '--check').status, 0)
  const empty = run('', '--check')
  assert.equal(empty.status, 2)
  assert.equal(JSON.parse(empty.stdout).state, 'no_data')
  const bad = run('private-value', '--check')
  assert.equal(bad.status, 2)
  assert.doesNotMatch(bad.stdout + bad.stderr, /private-value/)
  const invalid = run('', '--minutes', 'private-value')
  assert.equal(invalid.status, 2)
  assert.doesNotMatch(invalid.stdout + invalid.stderr, /private-value/)
})
