import { Buffer } from 'node:buffer'
import { parseArgs } from 'node:util'
import { countResponse, isHttpObservation, reportable, trafficCounts, trafficSignals } from '../supabase/functions/_shared/observability.ts'

// Only JSONL produced by Tane's own HTTP logger. Do not echo parser errors, arguments or input.
const fields = new Set(['event', 'timestamp', 'entryPoint', 'operation', 'requestId', 'method', 'status', 'outcome', 'durationMs', 'level'])
const latencyBounds = [50, 100, 250, 500, 1000, 2500, 5000, 10000, 30000, 60000]

function utcMillis(value: unknown): number {
  if (typeof value !== 'string' || value.length !== 24) return NaN
  const parsed = Date.parse(value)
  return Number.isFinite(parsed) && new Date(parsed).toISOString() === value ? parsed : NaN
}

// A newline-free stream must not accumulate in memory. Drop the remainder of an oversized line.
async function* boundedLines(source: AsyncIterable<Uint8Array>) {
  const pending = Buffer.alloc(4096)
  const decoder = new TextDecoder('utf-8', { fatal: true })
  let used = 0
  function line() {
    if (used > pending.length) return null
    try { return decoder.decode(pending.subarray(0, used)).trim() }
    catch { return null }
  }
  for await (const chunk of source) {
    let start = 0
    while (start < chunk.length) {
      const newline = chunk.indexOf(10, start)
      const end = newline < 0 ? chunk.length : newline
      if (used <= pending.length) {
        if (used + end - start <= pending.length) pending.set(chunk.subarray(start, end), used)
        used += end - start
      }
      if (newline < 0) break
      yield line()
      used = 0
      start = end + 1
    }
  }
  if (used) yield line()
}

function counters(entryPoint: 'edge' | 'gateway', operation: string) {
  return {
    entryPoint, operation, ...trafficCounts(),
    latency: new Array<number>(latencyBounds.length + 1).fill(0),
  }
}

function summarize({ latency, ...group }: ReturnType<typeof counters>) {
  const { requests, aborted } = group
  const signals = trafficSignals(group)
  const rank = Math.ceil((requests - aborted) * 0.95)
  let cumulative = 0
  const bucket = rank ? latency.findIndex(n => {
    cumulative += n
    return cumulative >= rank
  }) : -1
  const p95Duration = bucket < 0 ? null : bucket === latencyBounds.length ? '>60000ms' : '<=' + latencyBounds[bucket] + 'ms'
  return { ...group, p95Duration, signals }
}

/** Per boundary and operation, over (from, until]. Input may arrive out of order. */
export async function summarizeTraffic(source: AsyncIterable<Uint8Array>, until: number, minutes: number) {
  if (!Number.isSafeInteger(until) || !Number.isInteger(minutes) || minutes < 1 || minutes > 1440) {
    throw new RangeError('Invalid reporting window')
  }
  const from = until - minutes * 60_000
  const counts = new Map<string, ReturnType<typeof counters>>()
  let rejected = 0, ignored = 0, outsideWindow = 0

  for await (const line of boundedLines(source)) {
    if (line === '') continue
    // phase1-local writes this one plain-text banner before the JSONL stream.
    if (line === 'Starting local PostgreSQL, Supabase Auth and PostgREST...') { ignored++; continue }
    if (line === null) { rejected++; continue }
    let row: unknown
    try { row = JSON.parse(line) } catch { rejected++; continue }
    if (!row || typeof row !== 'object' || !('event' in row)) { rejected++; continue }
    if (row.event !== 'http_request') { ignored++; continue }
    if (!isHttpObservation(row) || !('timestamp' in row) || Object.keys(row).some(k => !fields.has(k))) {
      rejected++
      continue
    }
    const timestamp = utcMillis(row.timestamp)
    if (!Number.isFinite(timestamp)) { rejected++; continue }
    if (timestamp <= from || timestamp > until) { outsideWindow++; continue }
    const { entryPoint, operation, status, durationMs } = row
    if (!reportable(row)) { ignored++; continue }

    const key = entryPoint + ':' + operation
    const group = counts.get(key) ?? counters(entryPoint, operation)
    counts.set(key, group)
    countResponse(group, status)
    if (status === null) continue
    const bucket = latencyBounds.findIndex(limit => durationMs <= limit)
    group.latency[bucket < 0 ? latencyBounds.length : bucket]++
  }

  const groups = [...counts.keys()].sort().map(key => summarize(counts.get(key)!))
  const state = rejected ? 'incomplete' : !groups.length ? 'no_data' :
    groups.some(group => group.signals.length) ? 'review' : 'observed'
  return { from: new Date(from).toISOString(), until: new Date(until).toISOString(), state, rejected, ignored, outsideWindow, groups }
}

if (import.meta.main) {
  try {
    const { values } = parseArgs({ options: {
      minutes: { type: 'string', default: '15' }, until: { type: 'string' }, check: { type: 'boolean' },
    } })
    if (!/^[1-9]\d{0,3}$/.test(values.minutes)) throw new RangeError()
    const end = values.until === undefined ? Date.now() : utcMillis(values.until)
    const report = await summarizeTraffic(process.stdin, end, Number(values.minutes))
    console.log(JSON.stringify(report))
    if (values.check) process.exitCode = report.state === 'observed' ? 0 : report.state === 'review' ? 1 : 2
  } catch {
    console.error('Cannot read report. Pipe Tane JSONL to security-report.ts [--minutes 1..1440] [--until YYYY-MM-DDTHH:mm:ss.sssZ] [--check]')
    process.exitCode = 2
  }
}
