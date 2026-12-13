import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import test from 'node:test'
import { admitVia, createWeatherForecastHandler, signedInVia } from '../supabase/functions/weather-forecast/handler.ts'

// No test in this file reaches the network: the real fetch is replaced by one that fails the test, and every provider answer is injected.
const realFetch = globalThis.fetch
globalThis.fetch = (() => { throw new Error('A test must not use the network') }) as typeof fetch
test.after(() => { globalThis.fetch = realFetch })

const fixture = readFileSync(new URL('./fixtures/open-meteo-forecast.json', import.meta.url), 'utf8')
const origin = 'https://app.example', live = 'https://live.example'
const asked: { url: string; init?: RequestInit }[] = []
const provider = (answer: () => Response | Promise<Response>) => (async (input: URL | RequestInfo, init?: RequestInit) => { asked.push({ url: String(input), init }); return answer() }) as typeof fetch
let session: () => Promise<boolean> = async () => true
const call = (fetch: typeof globalThis.fetch, body: unknown = { lat: -6.2041, lon: 106.8456 }, headers: Record<string, string> = {}, method = 'POST') => {
  asked.length = 0
  return createWeatherForecastHandler({ appOrigin: `${origin}, ${live}`, signedIn: () => session(), fetch })(new Request('http://function.local/', { method, headers: { authorization: 'Bearer caller.token.value', 'content-type': 'application/json', origin, ...headers }, body: method === 'POST' ? (typeof body === 'string' ? body : JSON.stringify(body)) : undefined }))
}
const ok = provider(() => new Response(fixture))

test('a good request returns the snapshot, asks the provider once, and sends it only a place rounded to about a kilometre', async () => {
  const response = await call(ok)
  assert.equal(response.status, 200)
  const body = await response.json() as { ok: boolean; weather: { condition: string; tempC: number; forecast: unknown[] } }
  assert.equal(body.ok, true)
  assert.equal(body.weather.condition, 'mendung')
  assert.equal(body.weather.tempC, 29.4)
  assert.equal(body.weather.forecast.length, 6)
  assert.equal(asked.length, 1)
  const url = new URL(asked[0].url)
  assert.equal(url.hostname, 'api.open-meteo.com')
  assert.equal(url.searchParams.get('latitude'), '-6.2')
  assert.equal(url.searchParams.get('longitude'), '106.85')
  assert.deepEqual([...url.searchParams.keys()].sort(), ['current', 'forecast_days', 'hourly', 'latitude', 'longitude', 'timezone', 'wind_speed_unit'])
  const sent = new Headers(asked[0].init?.headers)
  assert.equal(sent.get('authorization'), null, 'The caller\'s token never goes to the weather provider')
  assert.equal(sent.get('cookie'), null)
})

test('the place must be two finite numbers in range, and a bad request never reaches the provider', async () => {
  for (const body of [{}, { lat: '1', lon: 2 }, { lat: 1 }, { lat: 91, lon: 0 }, { lat: -90.1, lon: 0 }, { lat: 0, lon: 181 }, { lat: Number.NaN, lon: 0 }, { lat: null, lon: 0 }, [1, 2], 'not json', '{"lat":1,"lon":', null]) {
    const response = await call(provider(() => { throw new Error('the provider must not be asked') }), body)
    assert.equal(response.status, 400, JSON.stringify(body))
    assert.equal(((await response.json()) as { code: string }).code, 'invalid_request')
    assert.equal(asked.length, 0)
  }
  const edge = await call(ok, { lat: 90, lon: -180 })
  assert.equal(edge.status, 200, 'the limits themselves are valid')
  const wrongType = await call(ok, { lat: 1, lon: 1 }, { 'content-type': 'text/plain' })
  assert.equal(wrongType.status, 415)
  const big = await call(ok, { lat: 1, lon: 1, padding: 'x'.repeat(2000) })
  assert.equal(big.status, 400, 'a body larger than a place needs is refused')
  const noToken = await call(ok, { lat: 1, lon: 1 }, { authorization: 'nope' })
  assert.equal(noToken.status, 401)
})

test('CORS is locked to the app origin, and only POST answers', async () => {
  const preflight = await call(ok, undefined, { 'access-control-request-method': 'POST' }, 'OPTIONS')
  assert.equal(preflight.status, 204)
  assert.equal(preflight.headers.get('access-control-allow-origin'), origin)
  const other = await call(ok, { lat: 1, lon: 1 }, { origin: 'https://evil.example' })
  assert.equal(other.status, 403)
  assert.equal(other.headers.get('access-control-allow-origin'), origin, 'never reflects the caller\'s origin')
  assert.equal(((await other.json()) as { code: string }).code, 'origin_denied')
  assert.equal((await call(ok, undefined, {}, 'GET')).status, 405)
  assert.equal(asked.length, 0)
  const second = await call(ok, undefined, { origin: live, 'access-control-request-method': 'POST' }, 'OPTIONS')
  assert.equal(second.status, 204, 'the live app is a second allowed origin')
  assert.equal(second.headers.get('access-control-allow-origin'), live)
})

test('only a live session reaches the provider; Auth trouble is not reported as a bad session', async () => {
  try {
    session = async () => false
    const stranger = await call(provider(() => { throw new Error('the provider must not be asked') }))
    assert.equal(stranger.status, 401, 'a well-formed but unknown bearer is refused')
    assert.equal(((await stranger.json()) as { code: string }).code, 'unauthorized')
    session = async () => { throw new Error('auth down') }
    const down = await call(provider(() => { throw new Error('the provider must not be asked') }))
    assert.equal(down.status, 503, 'the client signs out on 401, so an Auth outage must not look like one')
    assert.equal(asked.length, 0)
  } finally { session = async () => true }
})

test('signedInVia asks Auth for the user with the caller\'s bearer and reads only 200 and 401/403 as answers', async () => {
  const seen: { url: string; headers: Headers }[] = []
  const auth = (status: number) => (async (input: URL | RequestInfo, init?: RequestInit) => { seen.push({ url: String(input), headers: new Headers(init?.headers) }); return new Response('{}', { status }) }) as typeof fetch
  assert.equal(await signedInVia('https://ref.supabase.co/', 'anon-key', auth(200))('Bearer user.token'), true)
  assert.equal(seen[0].url, 'https://ref.supabase.co/auth/v1/user')
  assert.equal(seen[0].headers.get('authorization'), 'Bearer user.token')
  assert.equal(seen[0].headers.get('apikey'), 'anon-key')
  assert.equal(await signedInVia('https://ref.supabase.co', 'k', auth(401))('Bearer x'), false)
  assert.equal(await signedInVia('https://ref.supabase.co', 'k', auth(403))('Bearer x'), false)
  await assert.rejects(signedInVia('https://ref.supabase.co', 'k', auth(500))('Bearer x'))
})

test('any trouble at the provider becomes weather_unavailable and leaks nothing of it', async () => {
  const failures: (() => Response | Promise<Response>)[] = [
    () => new Response('upstream exploded at 10.0.0.7', { status: 500 }),
    () => new Response('{"reason":"limit"}', { status: 429 }),
    () => { throw new Error('connect ECONNREFUSED 10.0.0.7:443') },
    () => new Response('<html>not json</html>'),
    () => new Response('{"current":{"temperature_2m":"warm"}}'),
    () => new Response('null'),
  ]
  for (const failure of failures) {
    const response = await call(provider(failure))
    assert.equal(response.status, 502)
    const text = await response.text()
    assert.equal((JSON.parse(text) as { code: string }).code, 'weather_unavailable')
    assert.ok(!/10\.0\.0\.7|exploded|ECONNREFUSED|limit/.test(text), `no provider detail in: ${text}`)
  }
})

test('the provider call has a time limit and follows no redirect', async () => {
  await call(ok)
  assert.ok(asked[0].init?.signal, 'a time limit is set')
  assert.equal(asked[0].init?.redirect, 'error')
})

test('rate-limited callers receive 429 before reaching the provider, and rounded cells reuse the warm cache', async () => {
  asked.length = 0
  let clock = 1_000_000
  let calls = 0
  const handler = createWeatherForecastHandler({
    appOrigin: `${origin}, ${live}`,
    admit: async () => (++calls <= 3 ? 'ok' : 'rate_limited'),
    fetch: ok,
    cacheTtlMs: 60_000,
    now: () => clock,
  })
  const req = (body: object) => new Request('http://function.local/', {
    method: 'POST',
    headers: { authorization: 'Bearer caller.token.value', 'content-type': 'application/json', origin },
    body: JSON.stringify(body),
  })

  assert.equal((await handler(req({ lat: -6.2041, lon: 106.8456 }))).status, 200)
  assert.equal(asked.length, 1)
  // Another coordinate in the same ~1 km rounded grid (-6.2, 106.85) hits cache without calling Open-Meteo again.
  assert.equal((await handler(req({ lat: -6.2011, lon: 106.8489 }))).status, 200)
  assert.equal(asked.length, 1)
  // After TTL expires, the provider is queried again.
  clock += 61_000
  assert.equal((await handler(req({ lat: -6.2041, lon: 106.8456 }))).status, 200)
  assert.equal(asked.length, 2)
  // Fourth call hits the rate limit and never reaches the provider or cache.
  const limited = await handler(req({ lat: -6.2041, lon: 106.8456 }))
  assert.equal(limited.status, 429)
  assert.equal(limited.headers.get('retry-after'), '60')
  assert.equal(((await limited.json()) as { code: string }).code, 'rate_limited')
  assert.equal(asked.length, 2)
})

test('admitVia maps RPC verdicts and preserves 503 on upstream outages', async () => {
  const seen: { url: string; headers: Headers }[] = []
  const rpc = (status: number, body: string) => (async (input: URL | RequestInfo, init?: RequestInit) => {
    seen.push({ url: String(input), headers: new Headers(init?.headers) })
    return new Response(body, { status })
  }) as typeof fetch
  assert.equal(await admitVia('https://ref.supabase.co/', 'anon-key', rpc(200, '{"ok":true}'))('Bearer u.t', 'req-1'), 'ok')
  assert.equal(seen[0].url, 'https://ref.supabase.co/rest/v1/rpc/admit_weather_forecast')
  assert.equal(seen[0].headers.get('apikey'), 'anon-key')
  assert.equal(seen[0].headers.get('x-request-id'), 'req-1')
  assert.equal(await admitVia('https://ref.supabase.co', 'k', rpc(200, '{"ok":false,"code":"rate_limited"}'))('Bearer x'), 'rate_limited')
  assert.equal(await admitVia('https://ref.supabase.co', 'k', rpc(200, '{"ok":false,"code":"unauthorized"}'))('Bearer x'), 'unauthorized')
  assert.equal(await admitVia('https://ref.supabase.co', 'k', rpc(401, '{}'))('Bearer x'), 'unauthorized')
  await assert.rejects(admitVia('https://ref.supabase.co', 'k', rpc(500, '{}'))('Bearer x'))
})

function forecastRequest(site: string, requestId: string = crypto.randomUUID()) {
  return new Request('https://function.example.test/', {
    method: 'POST',
    headers: { authorization: 'Bearer caller.token.value', 'content-type': 'application/json', origin: site, 'x-request-id': requestId },
    body: JSON.stringify({ lat: -6.2041, lon: 106.8456 }),
  })
}

test('a cached forecast keeps the new caller’s origin and request ID separate from the first response', async () => {
  asked.length = 0
  const handler = createWeatherForecastHandler({
    appOrigin: `${origin}, ${live}`, admit: async () => 'ok', fetch: ok, cacheTtlMs: 60_000,
  })
  const first = await handler(forecastRequest(origin))
  const nextId = crypto.randomUUID()
  const second = await handler(forecastRequest(live, nextId))
  assert.equal(first.status, 200)
  assert.equal(second.status, 200)
  assert.equal(asked.length, 1)
  assert.equal(second.headers.get('access-control-allow-origin'), live)
  assert.equal(second.headers.get('x-request-id'), nextId)
  assert.equal(second.headers.get('vary'), 'Origin')
  assert.match(second.headers.get('cache-control') ?? '', /private/)
  assert.deepEqual(await second.json(), await first.json())
})

test('an expired session or a failed admission check returns no cached weather', async () => {
  asked.length = 0
  let state = 'ready'
  const handler = createWeatherForecastHandler({
    appOrigin: origin, fetch: ok, cacheTtlMs: 60_000,
    admit: async () => {
      if (state === 'offline') throw new Error('private upstream detail')
      return state === 'ready' ? 'ok' : 'unauthorized'
    },
  })
  assert.equal((await handler(forecastRequest(origin))).status, 200)
  for (const [mode, status] of [['expired', 401], ['offline', 503]] as const) {
    state = mode
    const denied = await handler(forecastRequest(origin))
    assert.equal(denied.status, status)
    const payload = await denied.json()
    assert.equal(payload.ok, false)
    assert.ok(!('weather' in payload))
    assert.doesNotMatch(JSON.stringify(payload), /private upstream detail/)
  }
  assert.equal(asked.length, 1)
})

test('a failed provider refresh at expiry neither returns stale readings nor caches the outage', async () => {
  asked.length = 0
  let now = 1_000_000
  const handler = createWeatherForecastHandler({
    appOrigin: origin, admit: async () => 'ok', now: () => now, cacheTtlMs: 1000,
    fetch: provider(() => asked.length === 2 ? new Response(null, { status: 503 }) : new Response(fixture)),
  })
  assert.equal((await handler(forecastRequest(origin))).status, 200)
  now += 1000
  const failed = await handler(forecastRequest(origin))
  assert.equal(failed.status, 502)
  assert.equal((await failed.json()).code, 'weather_unavailable')
  assert.equal((await handler(forecastRequest(origin))).status, 200)
  assert.equal(asked.length, 3)
})

test('forecast stops reading an oversized stream and cancels it before receiving the rest', async () => {
  let cancelled = false, reads = 0
  const answer = new ReadableStream<Uint8Array>({
    pull(controller) {
      if (++reads <= 2) controller.enqueue(new Uint8Array(100_001))
      else controller.close()
    },
    cancel() { cancelled = true },
  }, { highWaterMark: 0 })
  const response = await call(provider(() => new Response(answer)))
  assert.equal(response.status, 502)
  assert.equal(cancelled, true)
  assert.equal(reads, 2)
})
