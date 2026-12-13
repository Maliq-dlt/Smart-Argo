import assert from 'node:assert/strict'
import test, { type TestContext } from 'node:test'
import { ProductAccountClient, type ProductSession } from '../src/lib/productAccountClient.ts'

function session(name: string, seconds = 3600): ProductSession {
  return {
    access_token: 'local-access-' + name,
    refresh_token: 'local-refresh-' + name,
    expires_at: Math.floor(Date.now() / 1000) + seconds,
  }
}

// Suspend a real client operation at its I/O boundary without timers or actual network traffic.
function pendingResponse() {
  let resolve!: (response: Response) => void
  const promise = new Promise<Response>(done => { resolve = done })
  return { promise, resolve }
}

function tab(t: TestContext, replies: Array<Response | Promise<Response>> = []) {
  const original = Object.getOwnPropertyDescriptor(globalThis, 'sessionStorage')
  const saved = new Map<string, string>()
  const storage = {
    getItem: (key: string) => saved.get(key) ?? null,
    setItem: (key: string, value: string) => { saved.set(key, value) },
    removeItem: (key: string) => { saved.delete(key) },
  }
  Object.defineProperty(globalThis, 'sessionStorage', { configurable: true, value: storage })
  t.after(() => {
    if (original) Object.defineProperty(globalThis, 'sessionStorage', original)
    else Reflect.deleteProperty(globalThis, 'sessionStorage')
  })
  const calls: { path: string; token: string | null }[] = []
  t.mock.method(globalThis, 'fetch', async (url: string, init: RequestInit) => {
    const target = new URL(url, 'https://tab.example.test')
    calls.push({ path: target.pathname + target.search, token: new Headers(init.headers).get('Authorization') })
    const reply = replies.shift()
    assert.ok(reply, 'unexpected client request')
    return reply
  })
  const client = new ProductAccountClient()
  const key = 'smart-agro.account:' // Node test runner has no configured backend.
  function select(value: ProductSession) {
    client.session = value
    saved.set(key, JSON.stringify(value))
  }
  return { client, select, calls, saved, storage, key }
}

test('parallel refreshes share one request and persist only the rotated session fields', async t => {
  const rotated = session('rotated')
  const { client, select, calls, saved, key } = tab(t, [
    Response.json({ ...rotated, user: { email: 'private@example.test' }, extra: 'not-session-data' }),
  ])
  select(session('before', 10))
  await Promise.all([client.refreshIfNeeded(), client.refreshIfNeeded(), client.refreshIfNeeded()])
  assert.deepEqual(calls, [{ path: '/auth/v1/token?grant_type=refresh_token', token: null }])
  assert.deepEqual(client.session, rotated)
  assert.deepEqual(JSON.parse(saved.get(key)!), rotated)
})

test('a late refresh cannot restore a logged-out tab even if remote sign-out was unavailable', async t => {
  const pending = pendingResponse()
  const { client, select, calls, saved } = tab(t, [pending.promise, new Response(null, { status: 503 })])
  const before = session('before', 5)
  select(before)
  const refreshing = client.refreshIfNeeded()
  const logout = client.logout()
  assert.equal(client.session, null)
  assert.equal(saved.size, 0)
  await assert.rejects(logout)
  assert.deepEqual(calls[1], { path: '/auth/v1/logout?scope=local', token: 'Bearer ' + before.access_token })
  pending.resolve(Response.json(session('late')))
  await refreshing
  assert.equal(client.session, null)
  assert.equal(saved.size, 0)
})

test('failure of an old refresh cannot clear the next account or block its own refresh', async t => {
  const pending = pendingResponse()
  const latest = session('next-rotated')
  const { client, select, saved, key, calls } = tab(t, [pending.promise, Response.json(latest)])
  select(session('before', 10))
  const refreshing = client.refreshIfNeeded()
  const next = session('next', 20)
  select(next)
  pending.resolve(new Response(null, { status: 503 }))
  await assert.rejects(refreshing)
  assert.deepEqual(client.session, next)
  assert.deepEqual(JSON.parse(saved.get(key)!), next)
  await client.refreshIfNeeded()
  assert.equal(calls.length, 2)
  assert.deepEqual(client.session, latest)
})

for (const operation of ['rpc', 'export'] as const) {
  test(`a delayed ${operation} 401 belongs to the requesting session only`, async t => {
    const pending = pendingResponse()
    const { client, select, saved, key, calls } = tab(t, [pending.promise])
    const before = session('before')
    select(before)
    const request = operation === 'rpc'
      ? client.rpc('my_overview')
      : client.exportHistory('unit-a', '2026-12-01', '2026-12-02')
    await Promise.resolve() // allow the client's refreshIfNeeded() continuation to issue fetch
    assert.equal(calls[0].token, 'Bearer ' + before.access_token)
    const next = session('next')
    select(next)
    pending.resolve(Response.json({ ok: false, code: 'invalid_session' }, { status: 401 }))
    await assert.rejects(request)
    assert.deepEqual(client.session, next)
    assert.deepEqual(JSON.parse(saved.get(key)!), next)
    assert.equal(calls.length, 1)
  })
}

test('restore discards corrupt, oversized or implausibly long-lived records before any network request', async t => {
  const { client, saved, key, calls } = tab(t)
  const future = session('future', 8 * 86400)
  saved.set('unrelated', 'keep')
  for (const raw of ['{', JSON.stringify({ ...session('big'), data: 'x'.repeat(20000) }), JSON.stringify(future)]) {
    saved.set(key, raw)
    await assert.rejects(client.restore(), /Sesi berakhir/)
    assert.equal(client.session, null)
    assert.ok(!saved.has(key))
    assert.equal(saved.get('unrelated'), 'keep')
  }
  assert.equal(calls.length, 0)
})

test('a storage write failure during rotation leaves neither the previous nor the new session active', async t => {
  const { client, select, storage, saved } = tab(t, [Response.json(session('new'))])
  select(session('old', 5))
  storage.setItem = () => { throw new Error('storage unavailable') }
  await assert.rejects(client.refreshIfNeeded(), /Pembaruan sesi gagal/)
  assert.equal(client.session, null)
  assert.equal(saved.size, 0)
})

test('a successful non-CSV response is never presented as a history download', async t => {
  const { client, select } = tab(t, [Response.json({ ok: true })])
  const account = session('owner')
  select(account)
  await assert.rejects(client.exportHistory('unit-a', '2026-12-01', '2026-12-02'), /Berkas histori/)
  assert.deepEqual(client.session, account)
})

test('when the browser blocks both writing and removal, rotation still clears the in-memory session', async t => {
  const { client, select, storage, calls } = tab(t, [Response.json(session('rotated'))])
  select(session('before', 5))
  let removals = 0
  storage.setItem = () => { throw new Error('storage unavailable') }
  storage.removeItem = () => { removals++; throw new Error('storage unavailable') }
  await assert.rejects(client.refreshIfNeeded(), /Pembaruan sesi gagal/)
  assert.equal(removals, 1)
  assert.equal(client.session, null)
  await assert.rejects(client.rpc('my_overview'), /Silakan masuk/)
  assert.equal(calls.length, 1)
})
