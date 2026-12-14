import assert from 'node:assert/strict'
import test from 'node:test'
// @ts-expect-error: gateway runs as plain Node ESM
import { createTrafficGuard, peerKey } from '../scripts/gateway-traffic.mjs'

test('sign-in bursts are bounded, cool down automatically and leave other users and reads available', () => {
  let clock = 0
  const allow = createTrafficGuard({ now: () => clock })
  const login = (peer = 'local-a') => allow(peer, 'POST', '/auth/v1/token')
  for (let i = 0; i < 10; i++) assert.equal(login(), 0)
  assert.equal(login(), 6)
  assert.equal(login('local-b'), 0)
  assert.equal(allow('local-a', 'GET', '/auth/v1/user'), 0)
  assert.equal(allow('local-a', 'POST', '/auth/v1/logout'), 0)
  clock += 5000
  assert.equal(login(), 1)
  clock += 1000
  assert.equal(login(), 0)
  assert.equal(login(), 6)
})

test('memory saturation uses a bounded shared bucket without evicting an existing cooldown', () => {
  const allow = createTrafficGuard({ now: () => 0, maxPeers: 1 })
  for (let i = 0; i < 10; i++) assert.equal(allow('first', 'POST', '/auth/v1/recover'), 0)
  for (let i = 0; i < 10; i++) assert.equal(allow('extra-' + i, 'POST', '/auth/v1/signup'), 0)
  assert.ok(allow('one-more', 'POST', '/auth/v1/otp') > 0)
  assert.ok(allow('first', 'POST', '/auth/v1/verify') > 0)
})

test('quota for expensive exports is separate from live plant reads and interactive authentication', () => {
  const allow = createTrafficGuard({ now: () => 0 })
  for (let i = 0; i < 6; i++) assert.equal(allow('local', 'POST', '/functions/v1/history-export'), 0)
  assert.ok(allow('local', 'POST', '/functions/v1/history-export') > 0)
  assert.equal(allow('local', 'POST', '/rest/v1/rpc/my_overview'), 0)
  assert.equal(allow('local', 'POST', '/auth/v1/token'), 0)
})

test('only the explicit development profile gets the larger local test budget', () => {
  const local = createTrafficGuard({ development: true, now: () => 0 })
  for (let i = 0; i < 50; i++) assert.equal(local('local', 'POST', '/auth/v1/signup'), 0)
})

test('one IPv6 /64 is one peer, IPv4 and mapped IPv4 stay per address', () => {
  assert.equal(peerKey('2001:db8:1:2:aaaa::1'), '2001:db8:1:2::/64')
  assert.equal(peerKey('2001:db8:1:2:ffff:ffff:ffff:ffff'), '2001:db8:1:2::/64')
  assert.equal(peerKey('2001:0db8::1'), '2001:db8:0:0::/64')
  assert.equal(peerKey('::ffff:203.0.113.9'), '203.0.113.9')
  assert.equal(peerKey('203.0.113.9'), '203.0.113.9')
  const clock = 0
  const allow = createTrafficGuard({ now: () => clock })
  for (let i = 0; i < 10; i++) assert.equal(allow(`2001:db8:1:2::${i + 1}`, 'POST', '/auth/v1/token'), 0)
  assert.ok(allow('2001:db8:1:2::99', 'POST', '/auth/v1/token') > 0)
  assert.equal(allow('2001:db8:1:3::1', 'POST', '/auth/v1/token'), 0)
})
