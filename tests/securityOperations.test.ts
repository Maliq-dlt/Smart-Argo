import assert from 'node:assert/strict'
import { once } from 'node:events'
import { createServer, type Server } from 'node:http'
import test from 'node:test'
import { createSecurityMonitor, logHttpRequest } from '../supabase/functions/_shared/observability.ts'
// @ts-expect-error: gateway runs as plain Node ESM
import { createWorkLimiter } from '../scripts/gateway-traffic.mjs'
// @ts-expect-error: gateway runs as plain Node ESM
import { startGateway } from '../scripts/backend-gateway.mjs'

test('a sustained signal emits one local alert per operation and cooldown with no request data', () => {
  let clock = 0
  const monitor = createSecurityMonitor(() => clock)
  const lines: string[] = []
  const send = (status: number, operation: 'auth' | 'rpc' | 'health' = 'auth', method = 'POST') =>
    logHttpRequest({ entryPoint: 'gateway', operation, method, requestId: 'not-a-request-id',
      outcome: 'completed', durationMs: 1, status }, line => lines.push(line), monitor)
  for (let n = 0; n < 20; n++) { send(401, 'health'); send(403, 'auth', 'OPTIONS') }
  const alerts = () => lines.map(s => JSON.parse(s)).filter(event => event.event === 'security_alert')
  assert.equal(alerts().length, 0)
  for (let n = 0; n < 21; n++) send(401)
  assert.equal(alerts().length, 1)
  assert.equal(alerts()[0].signal, 'access_denied')
  assert.equal(alerts()[0].requests, 10)
  assert.doesNotMatch(JSON.stringify(alerts()), /requestId|not-a-request-id|durationMs|method/)
  for (let n = 0; n < 3; n++) send(503)
  for (let n = 0; n < 5; n++) send(429, 'rpc')
  assert.deepEqual(alerts().map(a => a.signal), ['access_denied', 'server_errors', 'rate_limited'])
  clock += 15 * 60_000
  send(401)
  assert.equal(alerts().length, 3, 'events that have aged out do not retrigger an alert')
  for (let n = 0; n < 9; n++) send(403)
  assert.equal(alerts().length, 4)
})

test('the alert window spans minute boundaries and keeps independent Edge and gateway counts', () => {
  let clock = 59_999
  const monitor = createSecurityMonitor(() => clock)
  const output: string[] = []
  const send = (entryPoint: 'gateway' | 'edge') => logHttpRequest({ entryPoint,
    operation: 'history-export', method: 'POST', requestId: crypto.randomUUID(), outcome: 'aborted',
    status: null, durationMs: 12 }, line => output.push(line), monitor)
  for (let i = 0; i < 4; i++) send('edge')
  clock++
  send('gateway')
  assert.equal(output.length, 5)
  send('edge')
  const last = JSON.parse(output.at(-1)!)
  assert.deepEqual([last.event, last.signal, last.entryPoint, last.requests], ['security_alert', 'aborted', 'edge', 5])
})

test('work slots are shared per lane and returned exactly once', () => {
  const acquire = createWorkLimiter({ authentication: 1, expensive: 1, api: 1, health: 1 })
  const exportJob = acquire('POST', '/functions/v1/history-export')
  assert.equal(acquire('POST', '/functions/v1/unit-explanation'), null)
  assert.ok(acquire('GET', '/rest/v1/pots'))
  assert.ok(acquire('POST', '/auth/v1/token'))
  assert.ok(acquire('GET', '/health'))
  exportJob()
  const next = acquire('POST', '/functions/v1/mfa-recovery')
  assert.ok(next)
  exportJob()
  assert.equal(acquire('POST', '/functions/v1/history-export'), null)
  next()
  assert.ok(acquire('POST', '/functions/v1/history-export'))
})

function local(server: Server) {
  const addr = server.address()
  assert.ok(addr && typeof addr !== 'string')
  return 'http://127.0.0.1:' + addr.port
}
function close(server: Server) {
  return new Promise<void>(resolve => { server.close(() => resolve()); server.closeAllConnections() })
}

test('gateway returns a temporary capacity response and resumes after the active job finishes', { timeout: 8000 }, async () => {
  let started!: () => void, finish!: () => void
  const pending = new Promise<void>(resolve => { started = resolve })
  const hold = new Promise<void>(resolve => { finish = resolve })
  let calls = 0
  const upstream = createServer(async (_req, res) => {
    if (++calls === 1) { started(); await hold }
    res.end('ok')
  })
  upstream.listen(0, '127.0.0.1')
  await once(upstream, 'listening')
  const gateway = startGateway({ port: 0, appOrigin: 'http://localhost', settings: {}, log: () => {},
    restUrl: local(upstream), workLimits: { api: 1 } })
  try {
    await once(gateway, 'listening')
    const url = local(gateway) + '/rest/v1/'
    const running = fetch(url)
    await pending
    const busy = await fetch(url)
    assert.equal(busy.status, 503)
    assert.equal(busy.headers.get('retry-after'), '1')
    assert.equal((await busy.json()).code, 'capacity_busy')
    assert.equal(calls, 1)
    finish()
    assert.equal(await (await running).text(), 'ok')
    assert.equal(await (await fetch(url)).text(), 'ok')
    assert.equal(calls, 2)
  } finally { finish(); await close(gateway); await close(upstream) }
})

test('gateway automatically emits a single bounded alert and recovers its lane after upstream failure', { timeout: 8000 }, async () => {
  const lines: string[] = []
  let available = false
  const upstream = createServer((_req, res) => {
    if (!available) { res.destroy(); return }
    res.end('restored')
  })
  upstream.listen(0, '127.0.0.1')
  await once(upstream, 'listening')
  const gateway = startGateway({ port: 0, appOrigin: 'http://localhost', settings: {}, log: (line: string) => lines.push(line),
    restUrl: local(upstream), workLimits: { api: 1 } })
  try {
    await once(gateway, 'listening')
    const url = local(gateway) + '/rest/v1/sample'
    for (let i = 0; i < 4; i++) {
      const reply = await fetch(url)
      assert.equal(reply.status, 503)
      assert.equal(reply.headers.has('retry-after'), false, 'the previous upstream call released its slot')
      await reply.text()
    }
    available = true
    assert.equal(await (await fetch(url)).text(), 'restored')
    const alerts = lines.map(line => JSON.parse(line)).filter(row => row.event === 'security_alert')
    assert.equal(alerts.length, 1)
    assert.deepEqual([alerts[0].signal, alerts[0].operation, alerts[0].serverErrors], ['server_errors', 'rest', 3])
    assert.doesNotMatch(JSON.stringify(alerts), /sample|requestId|localhost/)
  } finally { await close(gateway); await close(upstream) }
})
