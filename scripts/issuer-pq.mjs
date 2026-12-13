/** Offline verification. The ML-DSA private key stays with the external signer. See docs/security-rollout.md. */
import { createPublicKey, verify } from 'node:crypto'
import { closeSync, fstatSync, openSync, readSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { pathToFileURL } from 'node:url'
import { verifyDeviceSignature } from '../supabase/functions/_shared/deviceSignature.ts'
import { SCHEMA } from './issuer.mjs'

const SIGNATURE_BYTES = 3309 // FIPS 204, ML-DSA-65

function issuerId(unit) {
  if (typeof unit?.manifest !== 'string' || unit.manifest.length > 8192) throw new Error('Invalid manifest')
  const data = JSON.parse(unit.manifest)
  const id = data?.issuer_key_id
  if (data?.schema !== SCHEMA || typeof id !== 'string' || !/^[a-z0-9][a-z0-9-]{2,63}$/.test(id)) {
    throw new Error('Unexpected schema or issuer')
  }
  return id
}

async function checkedManifest(unit, pins, der) {
  const id = issuerId(unit)
  if (!Object.hasOwn(pins, id) || typeof pins[id] !== 'string' || typeof unit.signature !== 'string' ||
      !await verifyDeviceSignature(pins[id], unit.signature, unit.manifest)) {
    throw new Error('Untrusted classical signature')
  }
  const key = createPublicKey({ key: der, type: 'spki', format: 'der' })
  if (key.asymmetricKeyType !== 'ml-dsa-65' || !key.export({ type: 'spki', format: 'der' }).equals(der)) {
    throw new Error('Invalid ML-DSA-65 pin')
  }
  // Preserve the exact bytes signed by the issuer. Never serialize the enclosing unit record.
  return { bytes: Buffer.from(unit.manifest, 'utf8'), key }
}

export async function verifyPair(unit, pins, der, signature) {
  if (!Buffer.isBuffer(signature) || signature.length !== SIGNATURE_BYTES) return false
  try {
    const { bytes, key } = await checkedManifest(unit, pins, der)
    return verify(null, bytes, key, signature)
  } catch {
    return false
  }
}

function readFile(path, limit) {
  const fd = openSync(path, 'r')
  try {
    const stat = fstatSync(fd)
    if (!stat.isFile() || stat.size < 1 || stat.size > limit) throw new Error('Invalid file or size')
    const buffer = Buffer.alloc(stat.size)
    let offset = 0
    while (offset < buffer.length) {
      const n = readSync(fd, buffer, offset, buffer.length - offset, null)
      if (!n) throw new Error('Incomplete file')
      offset += n
    }
    if (fstatSync(fd).size !== offset) throw new Error('File changed while reading')
    return buffer
  } finally { closeSync(fd) }
}

async function main([command, input, trustDir, file, ...extra]) {
  if (!['prepare', 'verify'].includes(command) || !input || !trustDir || !file || extra.length) {
    console.error('Usage: node scripts/issuer-pq.mjs prepare|verify <unit.json> <trusted-dir> <manifest.bin|signature.bin>')
    process.exitCode = 1
    return
  }
  const parse = path => JSON.parse(new TextDecoder('utf-8', { fatal: true }).decode(readFile(path, 65536)))
  const unit = parse(input)
  const pins = parse(join(trustDir, 'ed25519.json'))
  const id = issuerId(unit)
  if (!Object.hasOwn(pins, id)) throw new Error('Unknown issuer')
  const der = readFile(join(trustDir, id + '.ml-dsa-65.der'), 4096)
  if (command === 'prepare') {
    const { bytes } = await checkedManifest(unit, pins, der)
    writeFileSync(file, bytes, { mode: 0o600, flag: 'wx' })
    console.log('Ed25519 verified. Manifest ready for separate ML-DSA-65 signing.')
    return
  }
  if (!await verifyPair(unit, pins, der, readFile(file, SIGNATURE_BYTES))) throw new Error('Verification failed')
  console.log('Verified Ed25519 and ML-DSA-65 for the same v1 manifest.')
}

if (import.meta.url === pathToFileURL(process.argv[1] ?? '').href) {
  main(process.argv.slice(2)).catch(() => {
    // File or parse errors may contain private provisioning material.
    console.error('Issuer check failed. Check the manifest, independent pins, signature, file paths and Node 24.6+ support.')
    process.exitCode = 1
  })
}
