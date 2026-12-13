// Process-local budgets for the Node gateway. Supabase Auth, RLS and database quotas remain independent.
// Peer is the actual socket address. Never turn an untrusted forwarding header into a fresh identity.
const budgets = {
  authentication: [10, 6000],
  expensive: [6, 10000],
  api: [180, 250],
}

function category(method, path) {
  if (method === 'POST' && /^\/auth\/v1\/(?:token|signup|recover|resend|otp|verify|magiclink|factors\/[^/]+\/verify)\/?$/.test(path)) return 'authentication'
  if (method === 'POST' && /^\/functions\/v1\/(?:unit-explanation|history-export|mfa-recovery)\/?$/.test(path)) return 'expensive'
  return 'api'
}

// One IPv6 holder usually owns a whole /64, so count it as one peer; otherwise it could fill the table alone.
export function peerKey(address = '') {
  const ip = address.replace(/^::ffff:(?=\d+\.)/i, '')
  if (!ip.includes(':')) return ip
  const [head, tail = ''] = ip.toLowerCase().split('::')
  const left = head ? head.split(':') : []
  const right = tail ? tail.split(':') : []
  const full = ip.includes('::') ? [...left, ...Array(8 - left.length - right.length).fill('0'), ...right] : left
  return `${full.slice(0, 4).map(part => part.replace(/^0+(?=.)/, '')).join(':')}::/64`
}

export function createTrafficGuard({ development = false, now = () => performance.now(), maxPeers = 4096 } = {}) {
  const peers = new Map()
  const overflow = new Map()
  let nextSweep = 0
  return (address, method, path) => {
    const peer = peerKey(address)
    const time = now()
    if (time >= nextSweep) {
      for (const [id, state] of peers) if (time - state.last >= 120000) peers.delete(id)
      nextSweep = time + 30000
    }
    let state = peers.get(peer)
    if (!state && peers.size < maxPeers) {
      state = { buckets: new Map(), last: time }
      peers.set(peer, state)
    }
    if (state) state.last = time
    const buckets = state?.buckets ?? overflow
    const kind = category(method, path)
    const [burst, interval] = budgets[kind]
    const capacity = development ? burst * 100 : burst
    const bucket = buckets.get(kind) ?? { tokens: capacity, at: time }
    bucket.tokens = Math.min(capacity, bucket.tokens + (time - bucket.at) / interval)
    bucket.at = time
    buckets.set(kind, bucket)
    if (bucket.tokens < 1) return Math.max(1, Math.ceil((1 - bucket.tokens) * interval / 1000))
    bucket.tokens--
    return 0
  }
}

// Share capacity across peers. Separate work lanes keep care reads and health checks available.
export function createWorkLimiter(overrides = {}) {
  const limits = { authentication: 24, expensive: 8, api: 96, health: 4, ...overrides }
  const active = { authentication: 0, expensive: 0, api: 0, health: 0 }
  for (const lane of Object.keys(active)) {
    if (!Number.isSafeInteger(limits[lane]) || limits[lane] < 1) throw new RangeError('Invalid work limit')
  }
  return (method, path) => {
    const lane = path === '/health' ? 'health' : category(method, path)
    if (active[lane] >= limits[lane]) return null
    active[lane]++
    let released = false
    return () => {
      if (!released) { active[lane]--; released = true }
    }
  }
}
