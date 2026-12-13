import { Buffer } from 'node:buffer'
import { readFileSync } from 'node:fs'

// Runs before npm ci. npm itself verifies the downloaded bytes against these SRI digests.
const reviewedInstallScripts = new Set(['esbuild', 'fsevents'])
const rootHooks = ['preinstall', 'install', 'postinstall', 'prepublish', 'preprepare', 'prepare', 'postprepare']

type Issue = 'format' | 'root_hook' | 'install_script' | 'archive' | 'integrity' | 'bundle'
function record(value: unknown): value is Record<string, unknown> {
  return !!value && typeof value === 'object' && !Array.isArray(value)
}

function isSha512(value: unknown) {
  if (typeof value !== 'string' || !/^sha512-[A-Za-z0-9+/]{86}==$/.test(value)) return false
  const hash = value.slice(7)
  return Buffer.from(hash, 'base64').toString('base64') === hash
}

function matchesArchive(name: string, pkg: Record<string, unknown>) {
  if (!/^(?:@[a-z0-9._-]+\/)?[a-z0-9_-][a-z0-9._-]*$/i.test(name) ||
      typeof pkg.version !== 'string' || !/^[0-9][0-9A-Za-z.+_-]*$/.test(pkg.version)) return false
  const basename = name.slice(name.lastIndexOf('/') + 1)
  return pkg.resolved === `https://registry.npmjs.org/${name}/-/${basename}-${pkg.version}.tgz`
}

export function verifyNpmLock(manifest: unknown, lock: unknown) {
  const issues = new Set<Issue>()
  let archives = 0, bundled = 0, installScripts = 0
  const result = () => ({ archives, bundled, installScripts, issues: [...issues].sort() })
  if (!record(manifest) || !record(lock) || lock.lockfileVersion !== 3 ||
      !record(lock.packages) || !record(lock.packages['']) || Object.keys(lock.packages).length < 2) {
    issues.add('format')
    return result()
  }
  const scripts = manifest.scripts
  if (scripts !== undefined && !record(scripts)) issues.add('format')
  if (record(scripts) && rootHooks.some(key => Object.hasOwn(scripts, key))) issues.add('root_hook')

  for (const [path, pkg] of Object.entries(lock.packages)) {
    if (!path) continue
    if (!record(pkg) || !path.startsWith('node_modules/') || pkg.link) {
      issues.add('format')
      continue
    }
    const name = path.slice(path.lastIndexOf('node_modules/') + 'node_modules/'.length)
    if (pkg.hasInstallScript) {
      installScripts++
      if (!reviewedInstallScripts.has(name)) issues.add('install_script')
    }
    if (pkg.inBundle === true) {
      // The parent tarball covers bundled packages. A standalone archive needs its own digest.
      bundled++
      const split = path.lastIndexOf('/node_modules/')
      const parent = split < 0 ? null : lock.packages[path.slice(0, split)]
      if (!record(parent) || parent.inBundle || !Array.isArray(parent.bundleDependencies) ||
          !parent.bundleDependencies.includes(name) || 'resolved' in pkg || 'integrity' in pkg) issues.add('bundle')
      continue
    }
    archives++
    if (!matchesArchive(name, pkg)) issues.add('archive')
    if (!isSha512(pkg.integrity)) issues.add('integrity')
  }
  return result()
}

if (import.meta.main) {
  try {
    const load = (name: string) => JSON.parse(readFileSync(new URL('../' + name, import.meta.url), 'utf8'))
    const report = verifyNpmLock(load('package.json'), load('package-lock.json'))
    console.log(JSON.stringify(report))
    if (report.issues.length) process.exitCode = 1
  } catch {
    console.error('Cannot read the project manifest or npm lockfile.')
    process.exitCode = 2
  }
}
