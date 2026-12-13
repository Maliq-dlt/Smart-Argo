import test from 'node:test'
import { readFileSync } from 'node:fs'
import assert from 'node:assert/strict'
import { spawnSync } from 'node:child_process'
// @ts-expect-error: the offline operations command is plain Node ESM
import { reviewOperations } from '../scripts/security-readiness.mjs'

const now = Date.parse('2026-12-13T08:00:00.000Z')
const day = 86_400_000
const current = { checked: '2026-12-12', due: '2027-01-12' }
function evidence() {
  return {
    environment: 'staging',
    credentials: { database: current, backend: current, issuer: current, mail: current, ai: 'unused' },
    checks: { restore: current, ingress: current, auth: current, alerts: current },
    tls: { website: { ...current, group: 'X25519MLKEM768' }, backend: { ...current, group: 'X25519MLKEM768' },
      provider: 'unused' },
  }
}

test('operational evidence stays scoped to one environment and unused integrations are explicit', () => {
  const proof = evidence()
  const result = reviewOperations(proof, 'staging', now)
  assert.equal(result.state, 'current')
  assert.deepEqual(result.unused, ['credentials.ai', 'tls.provider'])
  assert.throws(() => reviewOperations(proof, 'production', now))
  assert.throws(() => reviewOperations({ ...proof, checks: { ...proof.checks, restore: 'unused' } }, 'staging', now))
  assert.throws(() => reviewOperations({ ...proof, credentials: { ...proof.credentials, ai: current } }, 'staging', now))
})

test('missing records and expired reviews never count as current, TLS fallback is reported separately', () => {
  const proof = evidence()
  const report = reviewOperations({ ...proof, checks: { ...proof.checks, auth: undefined },
    credentials: { ...proof.credentials, issuer: { ...current, due: '2026-12-13' } },
    tls: { ...proof.tls, backend: { ...current, group: 'X25519' } } }, 'staging', now)
  assert.equal(report.state, 'review')
  assert.deepEqual(report.missing, ['checks.auth'])
  assert.deepEqual(report.due, ['credentials.issuer'])
  assert.deepEqual(report.classical, ['tls.backend'])
  const close = reviewOperations(proof, 'staging', now + 23 * day)
  assert.ok(close.soon.includes('credentials.database'))
  assert.equal(close.state, 'review')
})

test('only actual calendar dates and known metadata are accepted', () => {
  for (const checked of ['2026-02-30', '2026-12-14', 'invalid']) {
    const proof = evidence()
    proof.checks.auth = { ...current, checked }
    assert.throws(() => reviewOperations(proof, 'staging', now))
  }
  const proof = evidence()
  assert.throws(() => reviewOperations({ ...proof, credentials: { ...proof.credentials, unexpected: 'private-value' } }, 'staging', now))
  assert.throws(() => reviewOperations({ ...proof, extra: 'private-value' }, 'staging', now))
  assert.throws(() => reviewOperations({ ...proof, tls: { ...proof.tls, website: { ...current, group: 'TLS1.3' } } }, 'staging', now))
})

test('the readiness CLI does not echo supplied text or assume an empty production report is valid', () => {
  function run(input: string) {
    return spawnSync(process.execPath, ['scripts/security-readiness.mjs', 'production'], { input, encoding: 'utf8', timeout: 10000 })
  }
  for (const bad of ['private-value', 'private-value'.repeat(3000), '{"environment":"staging"}']) {
    const result = run(bad)
    assert.equal(result.status, 2)
    assert.doesNotMatch(result.stdout + result.stderr, /private-value/)
  }
  const missing = run('{"environment":"production"}')
  assert.equal(missing.status, 1)
  assert.equal(JSON.parse(missing.stdout).missing.length, 12)
})

test('publication, Docker build and recovery each include the appropriate checks in order', () => {
  const assertOrder = (file: string, ...steps: string[]) => {
    const contents = readFileSync(file, 'utf8')
    let last = -1
    for (const step of steps) {
      const current = contents.indexOf(step)
      assert.ok(current > last, file + ' must run ' + step + ' in order')
      last = current
    }
  }
  assertOrder('.github/workflows/deploy-pages.yml', 'npm ci', 'node scripts/security-release.mjs', 'npm run build:cloud')
  assertOrder('.github/workflows/checks.yml', 'database-backup.mjs backup', 'database-backup.mjs verify',
    'database-backup.mjs restore', 'database-backup.mjs compare')
  assertOrder('Dockerfile', 'COPY scripts/verify-npm-lock.ts', 'RUN node scripts/verify-npm-lock.ts', 'npm ci',
    'COPY scripts/security-report.ts', 'RUN npm run build')
})

test('scheduled reviews are opt-in and receive dates as data only', () => {
  const workflow = readFileSync('.github/workflows/security-review.yml', 'utf8')
  assert.match(workflow, /vars\.TANE_SECURITY_REVIEW_ENABLED == 'true'/)
  assert.match(workflow, /contents: read/)
  assert.match(workflow, /persist-credentials: false/)
  assert.doesNotMatch(workflow, /secrets\.|npm ci/)
  const script = workflow.split('run: |')[1]
  assert.ok(script.includes('node scripts/security-readiness.mjs production'))
  assert.ok(!script.includes('${{'))
  for (const ref of workflow.matchAll(/uses:\s+(\S+)/g)) assert.match(ref[1], /@[0-9a-f]{40}$/)
})
