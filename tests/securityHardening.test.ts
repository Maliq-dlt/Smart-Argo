import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import test from 'node:test'
import { isCanonicalBase64 } from '../supabase/functions/_shared/deviceSignature.ts'
import { createEnergyIngestHandler } from '../supabase/functions/energy-ingest/handler.ts'
import { createMfaRecoveryHandler } from '../supabase/functions/mfa-recovery/handler.ts'
import { createProductClaimHandler } from '../supabase/functions/product-claim/handler.ts'
import { createTelemetryIngestHandler } from '../supabase/functions/telemetry-ingest/handler.ts'
import { createUnitExplanationHandler } from '../supabase/functions/unit-explanation/handler.ts'

const ID = '11111111-1111-4111-8111-111111111111'
const ORIGIN = 'http://127.0.0.1:5173'
const read = (path: string) => readFileSync(new URL(`../${path}`, import.meta.url), 'utf8')

test('isCanonicalBase64 accepts canonical 64-byte signatures and rejects wrong-length or non-canonical encodings', () => {
  assert.equal(isCanonicalBase64(Buffer.alloc(64).toString('base64'), 64), true)
  assert.equal(isCanonicalBase64('x'.repeat(88), 64), false, '88 raw base64 chars without == decode to 66 bytes')
  assert.equal(isCanonicalBase64('!'.repeat(88), 64), false)
  assert.equal(isCanonicalBase64('A'.repeat(85) + 'B==', 64), false, 'non-zero trailing padding bits are non-canonical')
})

test('ingest and claim handlers reject non-canonical signatures before calling Auth or PostgreSQL', async () => {
  const original = globalThis.fetch
  let fetches = 0
  globalThis.fetch = (async () => { fetches++; throw new Error('Must not reach DB/Auth') }) as typeof fetch
  try {
    const cfg = { url: 'http://127.0.0.1:54321', serviceKey: 'test-key', appOrigin: ORIGIN }
    const badSig = 'x'.repeat(88)
    const telemetry = createTelemetryIngestHandler(cfg)
    const tRes = await telemetry(new Request('http://function.local/', {
      method: 'POST', headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ payload: '{}', signature: badSig }),
    }))
    assert.equal(tRes.status, 400)

    const energy = createEnergyIngestHandler(cfg)
    const eRes = await energy(new Request('http://function.local/', {
      method: 'POST', headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ payload: '{}', signature: badSig }),
    }))
    assert.equal(eRes.status, 400)

    const claim = createProductClaimHandler(cfg)
    const cRes = await claim(new Request('http://function.local/', {
      method: 'POST', headers: { 'content-type': 'application/json', authorization: 'Bearer a.b.c' },
      body: JSON.stringify({ nonce_id: ID, sealed_code: 'code', signature: badSig }),
    }))
    assert.equal(cRes.status, 400)

    const recovery = createMfaRecoveryHandler(cfg)
    const rRes = await recovery(new Request('http://function.local/', {
      method: 'POST', headers: { 'content-type': 'application/json', authorization: 'Bearer a.b.c' },
      body: JSON.stringify({ code: 'A'.repeat(600) }),
    }))
    assert.equal(rRes.status, 413)
    assert.equal(fetches, 0)
  } finally { globalThis.fetch = original }
})

test('unit-explanation rejects anonymous, mismatched, or malformed JWT claims with 401 and clamps aal', async () => {
  const original = globalThis.fetch
  let sawAal: unknown = null
  const cfg = { url: 'http://127.0.0.1:54321', serviceKey: 'test-key', appOrigin: ORIGIN }
  const handler = createUnitExplanationHandler(cfg)
  const makeReq = (token: string) => new Request('http://function.local/', {
    method: 'POST',
    headers: { 'content-type': 'application/json', authorization: `Bearer ${token}` },
    body: JSON.stringify({ unit_id: ID, device_id: ID, request_id: ID, question: 'Bagaimana pot?' }),
  })
  const jwt = (payload: object) => `a.${Buffer.from(JSON.stringify(payload)).toString('base64url')}.c`

  try {
    // Malformed JWT payload after Auth returns 200 -> 401 (never 503).
    globalThis.fetch = (async () => new Response(JSON.stringify({ id: ID }))) as typeof fetch
    assert.equal((await handler(makeReq('not-a-jwt'))).status, 401)
    // Anonymous session -> 401.
    globalThis.fetch = (async () => new Response(JSON.stringify({ id: ID, is_anonymous: true }))) as typeof fetch
    assert.equal((await handler(makeReq(jwt({ sub: ID, session_id: ID })))).status, 401)
    // Mismatched sub -> 401.
    globalThis.fetch = (async () => new Response(JSON.stringify({ id: ID }))) as typeof fetch
    assert.equal((await handler(makeReq(jwt({ sub: '22222222-2222-4222-8222-222222222222', session_id: ID })))).status, 401)
    // Missing/non-UUID session_id -> 401.
    assert.equal((await handler(makeReq(jwt({ sub: ID, session_id: 'not-a-uuid' })))).status, 401)
    // Arbitrary aal claim is clamped to aal1 before calling finish_unit_explanation.
    globalThis.fetch = (async (input, init) => {
      const url = String(input)
      if (url.endsWith('/auth/v1/user')) return new Response(JSON.stringify({ id: ID }))
      if (url.endsWith('/rpc/reserve_unit_explanation')) return new Response(JSON.stringify({ ok: true, attempt_id: ID, duplicate: false }))
      if (url.endsWith('/rpc/unit_explanation_context')) return new Response(JSON.stringify({
        ok: true, unit_id: ID, device_id: ID, ownership_id: ID, profile_version_id: ID, evaluated_at: new Date().toISOString(),
        device_status: 'active', registry_status: 'active', profile: null, packets: [],
      }))
      if (url.endsWith('/rpc/finish_unit_explanation')) {
        sawAal = JSON.parse(String(init?.body)).p_aal
        return new Response(JSON.stringify({ ok: true, snapshot: { id: ID } }))
      }
      throw new Error(`Unexpected URL: ${url}`)
    }) as typeof fetch
    const okRes = await handler(makeReq(jwt({ sub: ID, session_id: ID, aal: 'aal999' })))
    assert.equal(okRes.status, 200)
    assert.equal(sawAal, 'aal1')
  } finally { globalThis.fetch = original }
})

test('CSP connect-src is pinned to the hosted Supabase origin and CI actions use verified commit SHAs', () => {
  const headers = read('public/_headers')
  const envCloud = read('.env.cloud')
  const hostedUrl = envCloud.match(/^VITE_SUPABASE_URL=(https:\/\/[^\s]+)$/m)?.[1]
  assert.ok(hostedUrl, '.env.cloud defines VITE_SUPABASE_URL')
  assert.equal(headers.includes('*.supabase.co'), false, 'CSP must not allow arbitrary Supabase projects')
  assert.equal(headers.includes(hostedUrl), true, 'CSP connect-src includes the exact hosted Supabase origin')
  assert.equal(headers.includes('frame-src https://challenges.cloudflare.com'), true, 'CSP allows Turnstile iframe')
  assert.match(envCloud, /^VITE_TURNSTILE_SITE_KEY=[A-Za-z0-9_-]{8,128}$/m, '.env.cloud pins the public Turnstile sitekey')

  for (const wf of ['.github/workflows/checks.yml', '.github/workflows/deploy-pages.yml']) {
    const yaml = read(wf)
    const uses = [...yaml.matchAll(/uses:\s+([^\s#]+)/g)].map(m => m[1])
    assert.ok(uses.length > 0, `${wf} uses GitHub Actions`)
    for (const ref of uses) assert.match(ref, /@[0-9a-f]{40}$/, `${wf}: ${ref} must be pinned by 40-char commit SHA`)
    const checkouts = (yaml.match(/actions\/checkout@/g) ?? []).length
    const noPersist = (yaml.match(/persist-credentials:\s*false/g) ?? []).length
    assert.equal(noPersist, checkouts, `${wf}: every checkout sets persist-credentials: false`)
  }
})
