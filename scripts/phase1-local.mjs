import { createChatExplainer } from '../src/lib/aiExplanation.ts'
import { startGateway } from './backend-gateway.mjs'
import { createHmac, randomBytes, generateKeyPairSync } from 'node:crypto'
import { mkdir, readFile, writeFile, access, readdir } from 'node:fs/promises'
import { spawnSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'

// Opt in only on this local process. Never copy the router key to Vite, Docker or disk.
let explainer
if (process.argv.includes('--luna')) {
  const key = process.env.CLIPROXYAPI_API_KEY?.trim()
  if (!key) throw new Error('CLIPROXYAPI_API_KEY belum tersedia di proses lokal.')
  explainer = createChatExplainer({ baseUrl: 'http://127.0.0.1:8317/v1', apiKey: key, model: 'gpt-5.6-luna' })
}
delete process.env.CLIPROXYAPI_API_KEY
process.chdir(fileURLToPath(new URL('..', import.meta.url)))
await mkdir('.tmp/phase1', { recursive: true })
let settings
try { settings = JSON.parse(await readFile('.tmp/phase1/settings.json', 'utf8')) }
catch (error) {
  if (error.code !== 'ENOENT') throw error
  const secret = randomBytes(48).toString('hex')
  const token = role => {
    const header = Buffer.from(JSON.stringify({ alg: 'HS256', typ: 'JWT' })).toString('base64url')
    const payload = Buffer.from(JSON.stringify({ role, iss: 'supabase', iat: Math.floor(Date.now()/1000), exp: Math.floor(Date.now()/1000) + 31536000 })).toString('base64url')
    const data = `${header}.${payload}`
    return `${data}.${createHmac('sha256', secret).update(data).digest('base64url')}`
  }
  settings = { password: randomBytes(32).toString('hex'), secret, anon: token('anon'), service: token('service_role') }
  await writeFile('.tmp/phase1/settings.json', JSON.stringify(settings))
}
await writeFile('.tmp/phase1/compose.env', `PHASE1_DB_PASSWORD=${settings.password}\nPHASE1_JWT_SECRET=${settings.secret}\n`)
process.env.PHASE1_DB_PASSWORD = settings.password
process.env.PHASE1_JWT_SECRET = settings.secret
const compose = ['compose', '-p', 'smart-agro-phase1', '-f', 'supabase/compose.phase1.yml']
function docker(args, input) {
  const result = spawnSync('docker', [...compose, ...args], { input, encoding: 'utf8', maxBuffer: 4*1024*1024 })
  if (result.status !== 0) throw new Error(`Docker failed: ${result.stderr || result.error?.message || 'unknown'}`)
  return result.stdout
}
async function ready(url) {
  for(let i=0;i<60;i++) {
    try { if ((await fetch(url, {signal:AbortSignal.timeout(2000)})).ok) return } catch { /* starting */ }
    await new Promise(resolve=>setTimeout(resolve,1000))
  }
  throw new Error(`Service did not become ready: ${url}`)
}
// Optional Google sign-in: GOOGLE_CLIENT_ID and GOOGLE_CLIENT_SECRET in this ignored file (see README).
try { process.loadEnvFile('.tmp/phase1/google.env'); process.env.GOOGLE_ENABLED = String(Boolean(process.env.GOOGLE_CLIENT_ID && process.env.GOOGLE_CLIENT_SECRET)) } catch (error) { if (error.code !== 'ENOENT') throw error }
console.log('Starting local PostgreSQL, Supabase Auth and PostgREST...')
docker(['up', '-d', '--wait', '--wait-timeout', '120'])
await ready('http://127.0.0.1:54324/health')
const psql = sql => docker(['exec','-T','db','psql','-X','-v','ON_ERROR_STOP=1','-U','postgres','-d','postgres','-At'], sql)
psql('CREATE TABLE IF NOT EXISTS public.smart_agro_migration(name text PRIMARY KEY);')
for (const name of (await readdir('supabase/migrations')).filter(name => /^\d+_.+\.sql$/.test(name)).sort()) {
  if (psql(`SELECT count(*) FROM public.smart_agro_migration WHERE name='${name}';`).trim() === '0') {
    const sql = await readFile(`supabase/migrations/${name}`, 'utf8')
    psql(`BEGIN;\n${sql}\nINSERT INTO public.smart_agro_migration VALUES ('${name}'); COMMIT;`)
  }
}
psql("ALTER TABLE public.smart_agro_migration ENABLE ROW LEVEL SECURITY; REVOKE ALL ON public.smart_agro_migration FROM PUBLIC,anon,authenticated; NOTIFY pgrst, 'reload schema';")
await ready('http://127.0.0.1:54325/')
const browserEnv = `VITE_SUPABASE_URL=http://127.0.0.1:54321\nVITE_SUPABASE_ANON_KEY=${settings.anon}\n`
await writeFile('.tmp/phase1/browser.env', browserEnv)
try { await access('.env.local') } catch { await writeFile('.env.local', browserEnv) }
// Optional AI explanations: AI_BASE_URL, AI_API_KEY and AI_MODEL in this ignored file (see README).
try { process.loadEnvFile('.tmp/phase1/ai.env') } catch (error) { if (error.code !== 'ENOENT') throw error }
// Local issuer key for product manifests (ID-04). The private half exists only in this ignored file, for local
// provisioning and tests; a real issuer keeps its private key offline and only the public key is configured.
let issuer
try { issuer = JSON.parse(await readFile('.tmp/phase1/issuer.json', 'utf8')) }
catch (error) {
  if (error.code !== 'ENOENT') throw error
  const { publicKey, privateKey } = generateKeyPairSync('ed25519')
  issuer = { key_id: 'local-issuer-1', public_key: Buffer.from(publicKey.export({ format: 'jwk' }).x, 'base64url').toString('base64'), private_key_pem: privateKey.export({ format: 'pem', type: 'pkcs8' }) }
  await writeFile('.tmp/phase1/issuer.json', JSON.stringify(issuer))
}
const server = startGateway({development:true, explainer, settings, appOrigin:'http://127.0.0.1:5173', extraOrigins:['http://127.0.0.1:4173','http://127.0.0.1:4178'], issuerKeys:{ [issuer.key_id]: issuer.public_key }})
process.on('SIGINT',()=>server.close(()=>process.exit(0)))
