// Read only review dates and negotiated TLS group names. Never request actual credentials.
const areas = {
  credentials: ['database', 'backend', 'issuer', 'mail', 'ai'],
  checks: ['restore', 'ingress', 'auth', 'alerts'],
  tls: ['website', 'backend', 'provider'],
}
const optional = new Set(['credentials.ai', 'credentials.mail', 'tls.provider'])
const day = 86_400_000

function requireFields(value, keys) {
  if (!value || typeof value !== 'object' || Array.isArray(value) ||
      Object.keys(value).some(key => !keys.includes(key))) throw new TypeError('Unexpected evidence fields')
}

function utcDay(date) {
  if (typeof date !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(date)) throw new RangeError('Invalid date')
  const time = Date.parse(date + 'T00:00:00Z')
  if (!Number.isFinite(time) || new Date(time).toISOString().slice(0, 10) !== date) throw new RangeError('Invalid calendar date')
  return time
}

export function reviewOperations(record, environment, now = Date.now()) {
  requireFields(record, ['environment', ...Object.keys(areas)])
  if (!['staging', 'production'].includes(environment) || record.environment !== environment) {
    throw new TypeError('Wrong review environment')
  }
  const today = Math.floor(now / day) * day
  if (!Number.isFinite(today)) throw new RangeError('Invalid clock')
  const missing = [], due = [], soon = [], unused = [], classical = []
  for (const [area, names] of Object.entries(areas)) {
    const section = record[area] === undefined ? {} : record[area]
    requireFields(section, names)
    for (const name of names) {
      const label = area + '.' + name
      const item = section[name]
      if (item === undefined) { missing.push(label); continue }
      if (item === 'unused' && optional.has(label)) { unused.push(label); continue }
      requireFields(item, area === 'tls' ? ['checked', 'due', 'group'] : ['checked', 'due'])
      const checked = utcDay(item.checked)
      const deadline = utcDay(item.due)
      if (checked > today || deadline <= checked) throw new RangeError('Inconsistent review dates')
      if (deadline <= today) due.push(label)
      else if (deadline <= today + 7 * day) soon.push(label)
      if (area === 'tls') {
        if (item.group === 'X25519MLKEM768') continue
        if (['X25519', 'P-256', 'P-384'].includes(item.group)) classical.push(label)
        else throw new TypeError('Use a measured TLS group')
      }
    }
  }
  if (unused.includes('credentials.ai') !== unused.includes('tls.provider')) throw new TypeError('Inconsistent AI scope')
  const state = missing.length || due.length || soon.length || classical.length ? 'review' : 'current'
  return { environment, state, missing, due, soon, unused, classical }
}

if (import.meta.main) {
  try {
    if (process.argv.length !== 3) throw new TypeError()
    const parts = []
    let length = 0
    for await (const chunk of process.stdin) {
      length += chunk.length
      if (length > 16384) throw new RangeError()
      parts.push(chunk)
    }
    const record = JSON.parse(new TextDecoder('utf-8', { fatal: true }).decode(Buffer.concat(parts)))
    const report = reviewOperations(record, process.argv[2])
    console.log(JSON.stringify(report))
    if (report.state !== 'current') process.exitCode = 1
  } catch {
    console.error('Provide a matching metadata-only JSON review on stdin: security-readiness.mjs staging|production')
    process.exitCode = 2
  }
}
