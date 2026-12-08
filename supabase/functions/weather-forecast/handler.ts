import { canonicalRequestId } from '../_shared/observability.ts'
import { appOrigins, originFor } from '../_shared/origin.ts'
import { fromOpenMeteo, type WeatherSnapshot } from '../../../src/lib/weather.ts'

/* Weather for a place, from Open-Meteo, through the server so the browser never talks to the provider and the place is
 * rounded first. Only a signed-in person within their rate limit may ask, and rounded 1 km grid cells are cached briefly
 * in memory to protect the shared quota; see docs/cuaca.md and SECURITY.md. */

const MAX_BODY = 512
const MAX_ANSWER = 200_000
const TIMEOUT_MS = 5000
const DEFAULT_CACHE_TTL_MS = 10 * 60 * 1000
const MAX_CACHE_ENTRIES = 256
/** About a kilometre: enough for a forecast, too coarse to point at a house. */
const round2 = (x: number) => Math.round(x * 100) / 100

async function readBoundedText(request: Request, limit: number): Promise<string | null> {
  const reader = request.body?.getReader()
  if (!reader) return ''
  const parts: Uint8Array[] = []
  let size = 0
  while (true) {
    const part = await reader.read()
    if (part.done) break
    size += part.value.length
    if (size > limit) { await reader.cancel(); return null }
    parts.push(part.value)
  }
  const buffer = new Uint8Array(size)
  let offset = 0
  for (const part of parts) { buffer.set(part, offset); offset += part.length }
  return new TextDecoder().decode(buffer)
}

function place(text: string | null): { lat: number; lon: number } | null {
  if (text === null || text.length > MAX_BODY) return null
  let body: unknown
  try { body = JSON.parse(text) } catch { return null }
  if (typeof body !== 'object' || body === null || Array.isArray(body)) return null
  const { lat, lon } = body as Record<string, unknown>
  if (typeof lat !== 'number' || typeof lon !== 'number' || !Number.isFinite(lat) || !Number.isFinite(lon)) return null
  return Math.abs(lat) <= 90 && Math.abs(lon) <= 180 ? { lat, lon } : null
}

export type WeatherAdmission = 'ok' | 'unauthorized' | 'rate_limited'

/** Whether a bearer is a live session, asked of Auth. 401/403 mean no; any other failure throws, because the browser signs
 * out on a 401 and an Auth outage must not do that. */
export const signedInVia = (supabaseUrl: string, apiKey: string, ask: typeof fetch = fetch) => async (authorization: string): Promise<boolean> => {
  const answer = await ask(`${new URL(supabaseUrl).origin}/auth/v1/user`, { headers: { Authorization: authorization, apikey: apiKey }, signal: AbortSignal.timeout(TIMEOUT_MS), redirect: 'error' })
  if (answer.ok) return true
  if (answer.status === 401 || answer.status === 403) return false
  throw new Error('auth status')
}

/** Checks a live session and durable per-account weather rate limit via PostgreSQL RPC using only the anon key. */
export const admitVia = (supabaseUrl: string, apiKey: string, ask: typeof fetch = fetch) => async (authorization: string, requestId?: string): Promise<WeatherAdmission> => {
  const headers: Record<string, string> = { Authorization: authorization, apikey: apiKey, 'Content-Type': 'application/json' }
  if (requestId) headers['x-request-id'] = requestId
  const answer = await ask(`${new URL(supabaseUrl).origin}/rest/v1/rpc/admit_weather_forecast`, { method: 'POST', headers, body: '{}', signal: AbortSignal.timeout(TIMEOUT_MS), redirect: 'error' })
  if (answer.status === 401 || answer.status === 403) return 'unauthorized'
  if (!answer.ok) throw new Error('admission status')
  const data = await answer.json().catch(() => null) as Record<string, unknown> | null
  if (!data || typeof data !== 'object' || Array.isArray(data) || typeof data.ok !== 'boolean') throw new Error('invalid admission')
  if (data.ok) return 'ok'
  if (data.code === 'unauthorized') return 'unauthorized'
  if (data.code === 'rate_limited') return 'rate_limited'
  throw new Error('admission failure')
}

export function createWeatherForecastHandler(config: {
  appOrigin: string
  signedIn?: (authorization: string) => Promise<boolean>
  admit?: (authorization: string, requestId: string) => Promise<WeatherAdmission>
  fetch?: typeof fetch
  cacheTtlMs?: number
  now?: () => number
}) {
  const origins = appOrigins(config.appOrigin)
  const ask = config.fetch ?? ((input: URL | RequestInfo, init?: RequestInit) => fetch(input, init))
  const cacheTtlMs = config.cacheTtlMs ?? DEFAULT_CACHE_TTL_MS
  const now = config.now ?? Date.now
  const admit = config.admit ?? (async (authorization: string) => (config.signedIn && await config.signedIn(authorization) ? 'ok' : 'unauthorized'))
  // ponytail: in-memory cache per rounded 1 km grid cell reduces duplicate Open-Meteo hits inside warm isolates.
  const cache = new Map<string, { expiresAt: number; weather: WeatherSnapshot }>()

  return async (request: Request): Promise<Response> => {
    const origin = originFor(origins, request)
    const requestId = canonicalRequestId(request.headers.get('x-request-id'))
    const headers = { 'Content-Type': 'application/json', 'Cache-Control': 'private, max-age=300', Vary: 'Origin',
      'Access-Control-Allow-Origin': origin, 'Access-Control-Allow-Headers': 'authorization, apikey, content-type, x-request-id',
      'Access-Control-Allow-Methods': 'POST, OPTIONS', 'Access-Control-Expose-Headers': 'retry-after, x-request-id', 'x-request-id': requestId }
    const reply = (status: number, code: string, message: string, extra: Record<string, string> = {}) =>
      new Response(JSON.stringify({ ok: false, code, message }), { status, headers: { ...headers, ...extra } })
    if (request.headers.get('origin') && request.headers.get('origin') !== origin) return reply(403, 'origin_denied', 'Origin not allowed.')
    if (request.method === 'OPTIONS') return new Response(null, { status: 204, headers })
    if (request.method !== 'POST') return reply(405, 'method_not_allowed', 'POST required.')
    const authorization = request.headers.get('authorization') ?? ''
    if (authorization.length > 8192 || !/^Bearer [A-Za-z0-9_.-]+$/.test(authorization)) return reply(401, 'unauthorized', 'Authentication required.')
    if (request.headers.get('content-type')?.split(';')[0] !== 'application/json') return reply(415, 'invalid_content_type', 'JSON required.')
    const where = place(await readBoundedText(request, MAX_BODY))
    if (!where) return reply(400, 'invalid_request', 'lat and lon must be numbers in range.')
    try {
      const verdict = await admit(authorization, requestId)
      if (verdict === 'unauthorized') return reply(401, 'unauthorized', 'Session invalid or expired.')
      if (verdict === 'rate_limited') return reply(429, 'rate_limited', 'Weather request limit reached. Try again later.', { 'Retry-After': '60' })
    } catch { return reply(503, 'weather_unavailable', 'Weather is not available right now.') }
    const lat = round2(where.lat), lon = round2(where.lon)
    const cellKey = `${lat},${lon}`
    const ts = now()
    if (cacheTtlMs > 0) {
      const hit = cache.get(cellKey)
      if (hit && hit.expiresAt > ts) return new Response(JSON.stringify({ ok: true, weather: hit.weather }), { status: 200, headers })
      if (hit) cache.delete(cellKey)
    }
    const url = new URL('https://api.open-meteo.com/v1/forecast')
    url.searchParams.set('latitude', String(lat))
    url.searchParams.set('longitude', String(lon))
    url.searchParams.set('current', 'temperature_2m,relative_humidity_2m,precipitation,weather_code,cloud_cover,wind_speed_10m')
    url.searchParams.set('hourly', 'temperature_2m,precipitation,weather_code')
    url.searchParams.set('forecast_days', '2')
    url.searchParams.set('timezone', 'auto')
    url.searchParams.set('wind_speed_unit', 'ms')
    try {
      // Only the place goes out: no token, no cookie, no caller headers. A redirect is an error, not something to follow.
      const answer = await ask(url, { headers: { Accept: 'application/json' }, signal: AbortSignal.timeout(TIMEOUT_MS), redirect: 'error' })
      if (!answer.ok) throw new Error('provider status')
      const text = await answer.text()
      if (text.length > MAX_ANSWER) throw new Error('provider answer too large')
      const weather = fromOpenMeteo(JSON.parse(text))
      if (cacheTtlMs > 0) {
        if (cache.size >= MAX_CACHE_ENTRIES) { const oldest = cache.keys().next().value; if (oldest !== undefined) cache.delete(oldest) }
        cache.set(cellKey, { expiresAt: ts + cacheTtlMs, weather })
      }
      return new Response(JSON.stringify({ ok: true, weather }), { status: 200, headers })
    } catch {
      // The detail (a status, an address, a stack) stays on the server.
      return reply(502, 'weather_unavailable', 'Weather is not available right now.')
    }
  }
}
