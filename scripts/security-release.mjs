import { run } from 'node:test'
import { resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

// Run only the existing offline checks. Never use a hosted backend or the operator's private keys.
const root = fileURLToPath(new URL('..', import.meta.url))
const suites = [
  'npmLockPolicy', 'securityHardening', 'securityOperations', 'backendObservability', 'gatewayTraffic',
  'securityReport', 'aiExplanation', 'explanationAdmission', 'mfaRecovery', 'alertDispatchGuard',
  'issuerPq', 'hybridTls', 'database-backup', 'releaseReadiness',
]
const tests = suites.map(name => resolve(root, 'tests', name + '.test.ts'))
process.chdir(root)
process.exitCode = 1
const passed = new Set()
let total
for await (const { type, data } of run({ files: tests, concurrency: 2, execArgv: ['--experimental-strip-types'] })) {
  if (type !== 'test:summary') continue
  if (!data.file) { total = data; continue }
  const { counts, success, file } = data
  if (success && counts.passed > 0 && !counts.skipped && !counts.todo && !counts.cancelled) passed.add(resolve(file))
}

const incomplete = suites.filter((_, index) => !passed.has(tests[index]))
const ok = !!total?.success && !incomplete.length && total.counts.tests === total.counts.passed
console.log(JSON.stringify({
  event: 'security_release', ok, passed: total?.counts.passed ?? 0, failed: total?.counts.failed ?? 0,
  skipped: total?.counts.skipped ?? 0, incomplete,
  hybridTlsLoopback: passed.has(resolve(root, 'tests/hybridTls.test.ts')),
  offlineDualSignature: passed.has(resolve(root, 'tests/issuerPq.test.ts')),
}))
process.exitCode = ok ? 0 : 1
