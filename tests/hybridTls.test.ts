import assert from 'node:assert/strict'
import { spawnSync } from 'node:child_process'
import { existsSync } from 'node:fs'
import { join } from 'node:path'
import test from 'node:test'
import { connect, createServer } from 'node:tls'

// Exercises the local TLS provider only. No DNS lookup, app endpoint, real certificate or credential.
const hybrid = 'X25519MLKEM768'
const gitOpenSSL = join(process.env.ProgramFiles ?? 'C:\\Program Files', 'Git', 'usr', 'bin', 'openssl.exe')
const openssl = process.platform === 'win32' && existsSync(gitOpenSSL) ? gitOpenSSL : 'openssl'
const [major, minor] = process.versions.openssl.split('.').map(Number)
const skip = major < 3 || (major === 3 && minor < 5) ? 'Node needs OpenSSL 3.5+ for hybrid TLS' : false

function temporaryCertificate() {
  const result = spawnSync(openssl, [
    'req', '-x509', '-newkey', 'ec', '-pkeyopt', 'ec_paramgen_curve:P-256', '-nodes',
    '-subj', '/CN=localhost', '-addext', 'subjectAltName=DNS:localhost', '-days', '1',
    '-keyout', '-', '-out', '-',
  ], { encoding: 'utf8', timeout: 10000 })
  if (result.error && 'code' in result.error && result.error.code === 'ENOENT') return null
  assert.ifError(result.error)
  assert.equal(result.status, 0, 'OpenSSL could not create the disposable local certificate')
  const key = result.stdout.match(/-----BEGIN PRIVATE KEY-----[\s\S]+?-----END PRIVATE KEY-----/)?.[0]
  const cert = result.stdout.match(/-----BEGIN CERTIFICATE-----[\s\S]+?-----END CERTIFICATE-----/)?.[0]
  assert.ok(key && cert, 'missing key or certificate')
  return { key, cert }
}

async function handshake(credentials: { key: string; cert: string }, serverGroups: string, clientGroup: string) {
  const server = createServer({
    ...credentials, ecdhCurve: serverGroups, minVersion: 'TLSv1.3', maxVersion: 'TLSv1.3',
  }, socket => socket.end())
  await new Promise<void>((resolve, reject) => {
    server.once('error', reject)
    server.listen(0, '127.0.0.1', resolve)
  })
  try {
    const address = server.address()
    assert.ok(address && typeof address === 'object')
    const port = address.port
    return await new Promise<string | null>((resolve, reject) => {
      const socket = connect({
        host: '127.0.0.1', port, servername: 'localhost', ca: credentials.cert, rejectUnauthorized: true,
        minVersion: 'TLSv1.3', maxVersion: 'TLSv1.3', ecdhCurve: clientGroup,
      })
      socket.setTimeout(5000, () => socket.destroy(new Error('local TLS timeout')))
      socket.once('error', reject)
      socket.once('secureConnect', () => {
        resolve(socket.getProtocol())
        socket.end()
      })
    })
  } finally {
    await new Promise<void>(resolve => server.close(() => resolve()))
  }
}

test('TLS 1.3 loopback negotiates a hybrid-only group and keeps classical fallback a separate choice', { skip }, async t => {
  const credentials = temporaryCertificate()
  if (!credentials) {
    t.skip('OpenSSL CLI not installed to create a disposable test certificate')
    return
  }
  // With exactly one group on both ends, TLS cannot silently choose a classical alternative.
  assert.equal(await handshake(credentials, hybrid, hybrid), 'TLSv1.3')
  await assert.rejects(handshake(credentials, hybrid, 'X25519'), /handshake failure|no suitable key share/i)
  assert.equal(await handshake(credentials, hybrid + ':X25519', 'X25519'), 'TLSv1.3')
})
