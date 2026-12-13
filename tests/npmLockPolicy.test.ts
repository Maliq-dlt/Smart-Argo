import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import test from 'node:test'
import { verifyNpmLock } from '../scripts/verify-npm-lock.ts'

const read = (file: string) => readFileSync(file, 'utf8')
const manifest = JSON.parse(read('package.json'))
const lock = JSON.parse(read('package-lock.json'))

function checkEntry(patch: Record<string, unknown>) {
  const version = '1.0.0'
  const item = {
    version, resolved: 'https://registry.npmjs.org/example/-/example-1.0.0.tgz',
    integrity: 'sha512-' + Buffer.alloc(64).toString('base64'), ...patch,
  }
  return verifyNpmLock({}, { lockfileVersion: 3, packages: { '': {}, 'node_modules/example': item } })
}

test('the repository lock matches its supply policy and checks run before npm ci', () => {
  const result = verifyNpmLock(manifest, lock)
  assert.deepEqual(result.issues, [])
  assert.equal(result.archives + result.bundled, Object.keys(lock.packages).length - 1)
  for (const file of ['checks.yml', 'deploy-pages.yml']) {
    const lines = read('.github/workflows/' + file).split(/\r?\n/)
    const installs = lines.flatMap((line, i) => line.includes('run: npm ci') ? [i] : [])
    assert.ok(installs.length)
    for (const i of installs) assert.equal(lines[i - 1].trim(), '- run: node scripts/verify-npm-lock.ts')
  }
})

test('registry, archive identity and integrity must agree, without printing untrusted metadata', () => {
  assert.deepEqual(checkEntry({}).issues, [])
  for (const patch of [
    { resolved: 'https://mirror.example.invalid/private-value.tgz' },
    { resolved: 'https://registry.npmjs.org/example/-/example-1.0.0.tgz?private-value' },
    { version: '2.0.0' }, { integrity: 'sha512-invalid' }, { integrity: null }, { link: true },
  ]) {
    const report = checkEntry(patch)
    assert.ok(report.issues.length > 0)
    assert.doesNotMatch(JSON.stringify(report), /private-value/)
  }
})

test('only a declared bundle member can inherit integrity from the parent archive', () => {
  const sample = structuredClone(lock)
  const member = Object.keys(sample.packages).find(key => sample.packages[key].inBundle)
  assert.ok(member)
  const parent = member.slice(0, member.lastIndexOf('/node_modules/'))
  sample.packages[parent].bundleDependencies = []
  assert.ok(verifyNpmLock(manifest, sample).issues.includes('bundle'))
  assert.ok(checkEntry({ inBundle: true, resolved: undefined, integrity: undefined }).issues.includes('bundle'))
})

test('additional package and project lifecycle hooks require review before installation', () => {
  assert.ok(checkEntry({ hasInstallScript: true }).issues.includes('install_script'))
  assert.ok(verifyNpmLock({ scripts: { prepare: 'private-value' } }, lock).issues.includes('root_hook'))
  assert.ok(verifyNpmLock({}, { lockfileVersion: 2 }).issues.includes('format'))
  assert.ok(verifyNpmLock({}, { lockfileVersion: 3, packages: { '': {} } }).issues.includes('format'))
})
