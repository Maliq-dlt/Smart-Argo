import assert from 'node:assert/strict'
import { generateKeyPairSync, randomUUID, sign, type KeyPairKeyObjectResult } from 'node:crypto'
import { spawnSync } from 'node:child_process'
import { mkdirSync, mkdtempSync, readFileSync, readdirSync, rmdirSync, unlinkSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import test, { type TestContext } from 'node:test'
// @ts-expect-error: the issuer CLI is a plain .mjs module
import { publicKeyB64, signManifest } from '../scripts/issuer.mjs'
// @ts-expect-error: the offline verifier is a plain .mjs module
import { verifyPair } from '../scripts/issuer-pq.mjs'
import { verifyDeviceSignature } from '../supabase/functions/_shared/deviceSignature.ts'

const [major, minor] = process.versions.node.split('.').map(Number)
const skip = major < 24 || (major === 24 && minor < 6) ? 'ML-DSA requires Node 24.6+ (CI uses Node 24)' : false
// Keep compatibility with the Node 22 declaration files used by the app.
const generate = generateKeyPairSync as typeof generateKeyPairSync & ((type: 'ml-dsa-65') => KeyPairKeyObjectResult)

function fixture() {
  const pq = generate('ml-dsa-65')
  const issuer = generate('ed25519')
  const keyId = 'tane-test' as const
  const unit = signManifest({ privateKey: issuer.privateKey, keyId, serial: 'TANE-TEST-01',
    devicePublicKeys: [publicKeyB64(generate('ed25519').publicKey)] })
  const pins = { [keyId]: publicKeyB64(issuer.publicKey) }
  const der = pq.publicKey.export({ type: 'spki', format: 'der' })
  const signature = sign(null, Buffer.from(unit.manifest), pq.privateKey)
  return { unit, pins, der, signature, keyId, issuer, pq }
}

test('offline issuer verification requires both signatures and leaves the deployed v1 signature usable', { skip }, async () => {
  const { unit, pins, der, signature, keyId } = fixture()
  const original = JSON.stringify(unit)
  assert.equal(await verifyPair(unit, pins, der, signature), true)
  assert.equal(JSON.stringify(unit), original)
  assert.equal(await verifyDeviceSignature(pins[keyId], unit.signature, unit.manifest), true)
  for (const missing of [undefined, Buffer.alloc(0), signature.subarray(1), Buffer.concat([signature, Buffer.of(0)])]) {
    assert.equal(await verifyPair(unit, pins, der, missing), false)
  }
  assert.equal(await verifyPair({ manifest: unit.manifest }, pins, der, signature), false)
})

test('offline issuer verification rejects a replaced artifact even if one signer re-signed it', { skip }, async () => {
  const { unit, pins, der, signature, issuer, pq } = fixture()
  const manifest = unit.manifest.replace('TANE-TEST-01', 'TANE-TEST-02')
  const bytes = Buffer.from(manifest)
  const ed = sign(null, bytes, issuer.privateKey).toString('base64')
  const next = sign(null, bytes, pq.privateKey)
  assert.equal(await verifyPair({ manifest, signature: ed }, pins, der, signature), false)
  assert.equal(await verifyPair({ manifest, signature: unit.signature }, pins, der, next), false)
  assert.equal(await verifyPair({ manifest, signature: ed }, pins, der, next), true)
})

test('a product cannot supply its own pins or substitute a second classical key', { skip }, async () => {
  const { unit, pins, der, signature, issuer } = fixture()
  const other = fixture()
  const decorated = { ...unit, pins, publicKey: der.toString('base64') }
  assert.equal(await verifyPair(decorated, {}, der, signature), false)
  assert.equal(await verifyPair(decorated, other.pins, der, signature), false)
  assert.equal(await verifyPair(decorated, pins, other.der, signature), false)
  const classical = issuer.publicKey.export({ type: 'spki', format: 'der' })
  assert.equal(await verifyPair(unit, pins, classical, Buffer.from(unit.signature, 'base64')), false)
  assert.equal(await verifyPair(unit, pins, der.subarray(1), signature), false)
})

function scratch(t: TestContext) {
  mkdirSync('.tmp', { recursive: true })
  const dir = mkdtempSync('.tmp/issuer-pq-')
  t.after(() => {
    for (const name of readdirSync(dir)) unlinkSync(join(dir, name))
    rmdirSync(dir)
  })
  return dir
}

test('issuer CLI writes exact public manifest bytes once, verifies a detached file and never prints unit secrets', { skip }, t => {
  const { unit, pins, der, signature, keyId } = fixture()
  const dir = scratch(t)
  const input = join(dir, 'unit.json'), raw = join(dir, 'manifest.bin'), sig = join(dir, 'signature.bin')
  const canary = randomUUID()
  writeFileSync(input, JSON.stringify({ ...unit, activation_code: canary, devices: [{ private_key_pem: canary }] }))
  writeFileSync(join(dir, 'ed25519.json'), JSON.stringify(pins))
  writeFileSync(join(dir, keyId + '.ml-dsa-65.der'), der)
  const run = (command: string, file: string) => {
    const result = spawnSync(process.execPath, ['scripts/issuer-pq.mjs', command, input, dir, file],
      { encoding: 'utf8', timeout: 10000 })
    assert.ifError(result.error)
    assert.ok(!result.stdout.includes(canary) && !result.stderr.includes(canary))
    return result.status
  }
  assert.equal(run('prepare', raw), 0)
  assert.deepEqual(readFileSync(raw), Buffer.from(unit.manifest))
  assert.equal(run('prepare', raw), 1)
  assert.equal(run('verify', sig), 1)
  writeFileSync(sig, signature)
  assert.equal(run('verify', sig), 0)
  signature[0] ^= 1
  writeFileSync(sig, signature)
  assert.equal(run('verify', sig), 1)
})
