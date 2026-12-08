// Backend security hardening integration checks against the isolated local stack:
// - Durable weather_request rate limit (12 / 5 min) + active session & aal2 enforcement
// - Pre-DB canonical base64 signature rejection on telemetry-ingest & energy-ingest
// - Unified fresh_second_factor() rejecting future TOTP timestamps on value_action_gate & create_transfer_offer
// - Private weather_request table denied to browser roles
import test from 'node:test'
import assert from 'node:assert/strict'
import { createHmac, randomBytes, randomUUID } from 'node:crypto'
import { readFile } from 'node:fs/promises'
import { execFileSync } from 'node:child_process'
import { enableTotp } from './totp.mjs'

const base = 'http://127.0.0.1:54321'
const config = JSON.parse(await readFile('.tmp/phase1/settings.json', 'utf8'))
const q = v => "'" + String(v).replaceAll("'", "''") + "'"
const sql = input => execFileSync('docker', ['exec', '-i', 'smart-agro-phase1-db-1', 'psql', '-X', '-q', '-At', '-v', 'ON_ERROR_STOP=1', '-U', 'postgres'], { input, encoding: 'utf8', stdio: ['pipe', 'pipe', 'pipe'] }).trim()

async function api(path, token, body, method = 'POST') {
  const r = await fetch(base + path, {
    method,
    headers: { apikey: config.anon, 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
    signal: AbortSignal.timeout(15000),
  })
  return { status: r.status, headers: r.headers, data: await r.json().catch(() => null) }
}
const rpc = (name, token, body = {}) => api('/rest/v1/rpc/' + name, token, body)
const run = randomUUID().slice(0, 8), password = randomBytes(20).toString('base64url')

async function account(label) {
  const email = `sec-${run}-${label}@example.test`
  const r = await api('/auth/v1/signup', null, { email, password })
  assert.equal(r.status, 200)
  const a = await rpc('ensure_my_account', r.data.access_token)
  assert.equal(a.data.ok, true)
  return { email, token: r.data.access_token, user: r.data.user.id, accountId: a.data.account.id }
}

function forge(token, patch) {
  const [head, body] = token.split('.')
  const data = head + '.' + Buffer.from(JSON.stringify({ ...JSON.parse(Buffer.from(body, 'base64url')), ...patch })).toString('base64url')
  return data + '.' + createHmac('sha256', config.secret).update(data).digest('base64url')
}

await test('Security hardening: weather rate limits, pre-DB signature checks, and unified step-up gates', async t => {
  const alice = await account('alice')
  const bob = await account('bob')

  await t.test('weather_request table is private and admit_weather_forecast enforces 12 / 5-minute durable limit', async () => {
    assert.equal((await api('/rest/v1/weather_request?select=id', alice.token, undefined, 'GET')).status, 403)
    assert.ok([401, 403].includes((await rpc('admit_weather_forecast', null)).status))
    // Concurrent burst of 15 attempts must admit exactly 12 (serialized by advisory lock) and rate-limit 3.
    const burst = await Promise.all(Array.from({ length: 15 }, () => rpc('admit_weather_forecast', alice.token)))
    assert.equal(burst.filter(r => r.status === 200 && r.data?.ok === true).length, 12)
    assert.equal(burst.filter(r => r.status === 200 && r.data?.code === 'rate_limited').length, 3)
    // Edge function surfaces 429 rate_limited + Retry-After before touching Open-Meteo (zero network call).
    const blocked = await api('/functions/v1/weather-forecast', alice.token, { lat: -6.9, lon: 107.6 })
    assert.equal(blocked.status, 429)
    assert.equal(blocked.data?.code, 'rate_limited')
    assert.equal(blocked.headers.get('retry-after'), '60')
    // Another user keeps their own independent quota.
    assert.equal((await rpc('admit_weather_forecast', bob.token)).data?.ok, true)
  })

  await t.test('admit_weather_forecast blocks aal1 sessions once 2FA is enabled', async () => {
    await enableTotp(base, config.anon, bob.token)
    const aal1 = (await api('/auth/v1/token?grant_type=password', null, { email: bob.email, password })).data.access_token
    const denied = await api('/functions/v1/weather-forecast', aal1, { lat: -6.9, lon: 107.6 })
    assert.equal(denied.status, 401)
    assert.equal(denied.data?.code, 'unauthorized')
  })

  await t.test('ingest endpoints reject non-canonical base64 signatures with 400', async () => {
    const tRes = await api('/functions/v1/telemetry-ingest', null, { payload: '{}', signature: 'x'.repeat(88) })
    assert.equal(tRes.status, 400)
    const eRes = await api('/functions/v1/energy-ingest', null, { payload: '{}', signature: 'x'.repeat(88) })
    assert.equal(eRes.status, 400)
  })

  await t.test('unified step-up gate rejects future TOTP timestamps and malformed amr on transfers and redemptions', async () => {
    const carol = await account('carol')
    carol.token = (await enableTotp(base, config.anon, carol.token)).token
    // Clear the 24-hour hold from enabling MFA so we test the step-up freshness gate directly.
    sql(`DELETE FROM public.security_event WHERE user_id=${q(carol.user)} AND kind='mfa_enabled'`)
    // Backdate the session so the 10-minute recent-sign-in branch does not mask the TOTP freshness check.
    const claims = JSON.parse(Buffer.from(carol.token.split('.')[1], 'base64url'))
    sql(`UPDATE auth.sessions SET created_at = clock_timestamp() - interval '20 minutes' WHERE id = ${q(claims.session_id)}`)
    const prodId = randomUUID()
    sql(`INSERT INTO public.product(id,serial_public,variant,issuer_signature) VALUES(${q(prodId)},${q('SEC-' + run)},'single_pot','test'); INSERT INTO public.ownership(product_id,account_id) VALUES(${q(prodId)},${q(carol.accountId)});`)

    const future = forge(carol.token, { amr: [{ method: 'totp', timestamp: Math.floor(Date.now() / 1000) + 600 }] })
    const malformed = forge(carol.token, { amr: 'not-an-array' })
    const badTs = forge(carol.token, { amr: [{ method: 'totp', timestamp: 'invalid' }] })

    for (const forged of [future, malformed, badTs]) {
      const tr = await rpc('create_transfer_offer', forged, { p_product_id: prodId })
      assert.equal(tr.status, 200)
      assert.equal(tr.data?.code, 'reauth_required', `transfer must reject forged amr: ${JSON.stringify(tr.data)}`)

      const rw = await rpc('reserve_my_reward', forged, { p_item_id: randomUUID(), p_request_id: randomUUID() })
      assert.equal(rw.status, 200)
      assert.equal(rw.data?.code, 'step_up_required', `reward must reject forged amr: ${JSON.stringify(rw.data)}`)
    }

    // Genuine fresh TOTP token succeeds on transfer offer.
    const ok = await rpc('create_transfer_offer', carol.token, { p_product_id: prodId })
    assert.equal(ok.status, 200)
    assert.equal(ok.data?.ok, true)
  })
})
