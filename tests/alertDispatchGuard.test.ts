import assert from 'node:assert/strict'
import { randomUUID } from 'node:crypto'
import test, { type TestContext } from 'node:test'
import nodemailer from 'nodemailer'
import { createAlertDispatchHandler } from '../supabase/functions/alert-dispatch/handler.ts'

const episode = randomUUID()
const database = 'https://database.example.test'
const jobs = {
  purge_due_account_deletions: { ok: true, purged: 0 },
  evaluate_alerts: [{ id: episode }],
  claim_alert_delivery: true,
  begin_alert_delivery: {
    email: 'owner@example.test', kind: 'soil_dry', unit_name: 'Private garden',
    opened_at: '2026-12-12T05:00:00Z',
  },
  finish_alert_delivery: true,
}

type Mail = { to: string; text: string }
type Rpc = { name: string; body: Record<string, unknown>; redirect?: RequestRedirect }

// Run the actual worker with both I/O boundaries replaced. No SMTP server, scheduler or database.
function worker(t: TestContext, settings: Record<string, string> = {}) {
  const env: Record<string, string> = {
    ALERT_DISPATCH_SECRET: randomUUID(), SMTP_HOST: 'mail.example.test', SMTP_MODE: 'starttls',
    SMTP_FROM: 'care@example.test', ...settings,
  }
  const serviceKey = randomUUID()
  const results = new Map<string, unknown>(Object.entries(jobs))
  const calls: Rpc[] = []
  const letters: Mail[] = []
  const transports: Record<string, unknown>[] = []
  t.mock.method(globalThis, 'fetch', async (url: string, init: RequestInit) => {
    const name = url.slice((database + '/rest/v1/rpc/').length)
    calls.push({ name, body: JSON.parse(String(init.body)), redirect: init.redirect })
    const result = results.get(name)
    if (result instanceof Error) throw result
    if (result instanceof Response) return result
    return Response.json(result)
  })
  t.mock.method(nodemailer, 'createTransport', (options: Record<string, unknown>) => {
    transports.push(options)
    return { sendMail: async (message: Mail) => { letters.push(message) } }
  })
  const dispatch = createAlertDispatchHandler({ url: database, serviceKey, env: name => env[name] })
  async function run() {
    const response = await dispatch(new Request('https://worker.example.test/', {
      method: 'POST', headers: { Authorization: `Bearer ${env.ALERT_DISPATCH_SECRET}` },
    }))
    assert.equal(response.headers.get('cache-control'), 'no-store')
    const text = await response.text()
    for (const privateValue of [env.ALERT_DISPATCH_SECRET, serviceKey, jobs.begin_alert_delivery.email,
      jobs.begin_alert_delivery.unit_name, episode, 'internal diagnostic']) {
      assert.ok(!text.includes(privateValue), 'worker result must not contain private values')
    }
    return { status: response.status, body: JSON.parse(text) }
  }
  return { run, calls, results, letters, transports }
}

test('dispatch stops before evaluating recipients when purge reports an incomplete operation', async t => {
  const { run, results, calls, transports } = worker(t)
  results.set('purge_due_account_deletions', { ok: false, message: 'internal diagnostic' })
  assert.deepEqual(await run(), { status: 503, body: { ok: false, code: 'maintenance_unavailable' } })
  assert.deepEqual(calls.map(c => c.name), ['purge_due_account_deletions'])
  assert.equal(transports.length, 0)
})

test('a private database error during evaluation is not included in the maintenance response', async t => {
  const { run, results, calls, transports } = worker(t)
  results.set('evaluate_alerts', new Response('internal diagnostic', { status: 503 }))
  assert.deepEqual(await run(), { status: 503, body: { ok: false, code: 'maintenance_unavailable' } })
  assert.equal(calls.at(-1)?.name, 'evaluate_alerts')
  assert.equal(transports.length, 0)
})

test('a revoked delivery between claim and begin is released unsent with the original claim', async t => {
  const { run, results, calls, letters } = worker(t)
  results.set('begin_alert_delivery', null)
  const { status, body } = await run()
  assert.equal(status, 200)
  assert.equal(body.sent, 0)
  assert.equal(letters.length, 0)
  const claim = calls[2].body
  assert.equal(claim.p_episode_id, episode)
  assert.ok(claim.p_token)
  assert.deepEqual(calls.slice(2).map(({ name, body }) => [name, body]), [
    ['claim_alert_delivery', claim], ['begin_alert_delivery', claim],
    ['finish_alert_delivery', { ...claim, p_sent: false }],
  ])
})

test('SMTP acceptance without a database acknowledgment never reports success or releases for retry', async t => {
  const { run, results, calls, letters } = worker(t)
  results.set('finish_alert_delivery', false)
  assert.deepEqual(await run(), { status: 503, body: { ok: false, code: 'maintenance_unavailable' } })
  assert.equal(letters.length, 1)
  assert.deepEqual(calls.filter(c => c.name === 'finish_alert_delivery').map(c => c.body),
    [{ ...calls[2].body, p_sent: true }])
})

test('the worker requires TLS, disables mail resource loading and shares only the settings origin', async t => {
  const { run, transports, letters, calls } = worker(t, {
    ALERT_APP_URL: 'https://app.example.test/owner/private?screen=account#garden',
  })
  assert.equal((await run()).status, 200)
  assert.ok(calls.every(c => c.redirect === 'error'))
  assert.equal(transports.length, 1)
  const options = transports[0]
  assert.equal(options.requireTLS, true)
  assert.equal(options.ignoreTLS, false)
  assert.equal(options.disableFileAccess, true)
  assert.equal(options.disableUrlAccess, true)
  assert.equal(letters.length, 1)
  assert.equal(letters[0].to, jobs.begin_alert_delivery.email)
  assert.equal(letters[0].text.split('\n').at(-1), 'https://app.example.test/#pengaturan-peringatan')
  assert.doesNotMatch(letters[0].text, /private\?|screen=account|#garden/)
})

test('an insecure public settings origin is omitted without suppressing the owner alert', async t => {
  const { run, letters } = worker(t, { ALERT_APP_URL: 'http://app.example.test/' })
  assert.equal((await run()).body.sent, 1)
  assert.doesNotMatch(letters[0].text, /app\.example\.test|pengaturan-peringatan/)
})

for (const [label, settings] of [
  ['local mode on an external host', { SMTP_MODE: 'local' }],
  ['incomplete mail credentials', { SMTP_USER: 'mailbox' }],
] as const) {
  test(`dispatch refuses ${label} before reading recipient details`, async t => {
    const { run, transports, calls } = worker(t, settings)
    const { status, body } = await run()
    assert.equal(status, 503)
    assert.equal(body.failed, 1)
    assert.equal(transports.length, 0)
    assert.deepEqual(calls.slice(2).map(c => c.name), ['claim_alert_delivery', 'finish_alert_delivery'])
    assert.equal(calls.at(-1)?.body.p_sent, false)
  })
}

test('an expired run budget leaves untouched jobs deferred without starting delivery', async t => {
  const { run, results, calls, letters } = worker(t)
  results.set('evaluate_alerts', [{ id: episode }, { id: randomUUID() }])
  let clock = 0
  t.mock.method(Date, 'now', () => { clock += 41_000; return clock })
  const { status, body } = await run()
  assert.equal(status, 200)
  assert.equal(body.deferred, 2)
  assert.deepEqual(calls.map(c => c.name), ['purge_due_account_deletions', 'evaluate_alerts'])
  assert.equal(letters.length, 0)
})
