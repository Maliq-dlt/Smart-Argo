const operations = [
  'alert-dispatch', 'weather-forecast', 'history-export', 'product-claim', 'product-provision', 'mfa-recovery',
  'telemetry-ingest', 'energy-ingest', 'unit-explanation', 'auth', 'rpc', 'rest', 'health', 'static', 'not_found',
] as const
type Operation = typeof operations[number]
type LogSink = (line: string) => void

type HttpObservation = {
  entryPoint: 'edge' | 'gateway'
  operation: Operation
  method: string
  status: number | null
  durationMs: number
  outcome: 'completed' | 'aborted' | 'error'
}

const methods = new Set(['GET', 'HEAD', 'POST', 'PUT', 'PATCH', 'DELETE', 'OPTIONS', 'OTHER'])

// The JS gateway and offline reports cross a runtime boundary. Never use free text as a dimension.
export function isHttpObservation(value: unknown): value is HttpObservation {
  if (!value || typeof value !== 'object' || Array.isArray(value)) return false
  const { entryPoint, operation, method, status, outcome, durationMs } = value as Partial<HttpObservation>
  if ((entryPoint !== 'edge' && entryPoint !== 'gateway') || !operation || !operations.includes(operation) ||
      !method || !methods.has(method) || typeof durationMs !== 'number' || !Number.isFinite(durationMs) || durationMs < 0) return false
  if (outcome === 'aborted') return status === null
  return (outcome === 'completed' || outcome === 'error') &&
    typeof status === 'number' && Number.isInteger(status) && status >= 100 && status < 600
}

export function canonicalRequestId(value: unknown): string {
  return typeof value === 'string' && value.length === 36 && /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(value) ? value.toLowerCase() : crypto.randomUUID()
}

const minuteMs = 60_000
const windowMinutes = 15

export function trafficCounts() {
  return { requests: 0, unauthorized: 0, forbidden: 0, rateLimited: 0, serverErrors: 0, aborted: 0 }
}
type Counts = ReturnType<typeof trafficCounts>

export function reportable({ method, operation }: HttpObservation) {
  return operation !== 'health' && operation !== 'static' && method !== 'OPTIONS'
}

export function countResponse(group: Counts, status: number | null) {
  group.requests++
  if (status === null) group.aborted++
  else if (status === 401) group.unauthorized++
  else if (status === 403) group.forbidden++
  else if (status === 429) group.rateLimited++
  else if (status >= 500) group.serverErrors++
}

export function trafficSignals({ requests, unauthorized, forbidden, rateLimited, serverErrors, aborted }: Counts) {
  const signals: string[] = []
  if (unauthorized + forbidden >= Math.max(10, requests * 0.20)) signals.push('access_denied')
  if (rateLimited >= Math.max(5, requests * 0.10)) signals.push('rate_limited')
  if (serverErrors >= Math.max(3, requests * 0.05)) signals.push('server_errors')
  if (aborted >= Math.max(5, requests * 0.10)) signals.push('aborted')
  return signals
}

// Each process/isolate owns at most 15 minute buckets per predefined operation and entry point.
// Monotonic time keeps cooldowns independent of wall-clock corrections. No timers or network I/O.
export function createSecurityMonitor(now = () => performance.now()) {
  const groups = new Map<string, { minutes: Map<number, Counts>; totals: Counts; notified: Map<string, number> }>()
  return (row: HttpObservation, sink: LogSink) => {
    if (!reportable(row)) return
    const time = now()
    const minute = Math.floor(time / minuteMs)
    const { entryPoint, operation } = row
    const key = entryPoint + ':' + operation
    let group = groups.get(key)
    if (!group) {
      group = { minutes: new Map(), totals: trafficCounts(), notified: new Map() }
      groups.set(key, group)
    }
    const { minutes, totals, notified } = group
    let current = minutes.get(minute)
    if (!current) {
      for (const [start, expired] of minutes) {
        if (start > minute - windowMinutes) break
        for (const field of Object.keys(expired) as (keyof Counts)[]) totals[field] -= expired[field]
        minutes.delete(start)
      }
      current = trafficCounts()
      minutes.set(minute, current)
    }
    countResponse(current, row.status)
    countResponse(totals, row.status)
    for (const signal of trafficSignals(totals)) {
      if (time < (notified.get(signal) ?? -Infinity) + windowMinutes * minuteMs) continue
      sink(JSON.stringify({ event: 'security_alert', timestamp: new Date().toISOString(), level: 'warn',
        entryPoint, operation, signal, windowMinutes, ...totals }))
      notified.set(signal, time)
    }
  }
}

const monitor = createSecurityMonitor()

export function logHttpRequest(event: HttpObservation & { requestId: string }, sink: LogSink = console.log, track = monitor): void {
  try {
    const { entryPoint, operation, status, durationMs, outcome } = event
    const method = methods.has(event.method) ? event.method : 'OTHER'
    const observation = { entryPoint, operation, status, durationMs, outcome, method }
    if (!isHttpObservation(observation)) return
    sink(JSON.stringify({ event: 'http_request', timestamp: new Date().toISOString(), entryPoint, operation,
      requestId: canonicalRequestId(event.requestId), status, outcome, method, durationMs: Math.round(durationMs),
      level: outcome === 'error' || (status !== null && status >= 500) ? 'error' : outcome === 'aborted' || (status !== null && status >= 400) ? 'warn' : 'info',
    }))
    track(observation, sink)
  } catch { /* Logging failure must not change the business response. */ }
}

// ponytail: JSON stdout supports current Edge/Node runtimes; add a metrics/tracing sink when operating multiple services with measured SLOs.
export function observeHandler(operation: Operation, handler: (request: Request) => Promise<Response>, sink: LogSink = console.log): (request: Request) => Promise<Response> {
  return async request => {
    const started = performance.now(), requestId = canonicalRequestId(request.headers.get('x-request-id'))
    const headers = new Headers(request.headers)
    headers.set('x-request-id', requestId)
    let response: Response, outcome: 'completed' | 'aborted' | 'error' = 'completed'
    try { response = await handler(new Request(request, { headers })) }
    catch {
      outcome = 'error'
      response = new Response(JSON.stringify({ ok: false, code: 'internal_error', message: 'Service temporarily unavailable.' }), { status: 500, headers: { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' } })
    }
    if (request.signal.aborted) outcome = 'aborted'
    const responseHeaders = new Headers(response.headers)
    responseHeaders.set('x-request-id', requestId)
    responseHeaders.append('Access-Control-Expose-Headers', 'x-request-id')
    logHttpRequest({ entryPoint: 'edge', operation, requestId, method: request.method, status: outcome === 'aborted' ? null : response.status, durationMs: performance.now() - started, outcome }, sink)
    return new Response(response.body, { status: response.status, statusText: response.statusText, headers: responseHeaders })
  }
}
