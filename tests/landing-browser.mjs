// Landing page (src/landing/) on the built site, under the CSP of public/_headers: npm run build && node tests/landing-browser.mjs
import assert from 'node:assert/strict'
import { createServer } from 'node:http'
import { readFile } from 'node:fs/promises'
import { extname, join, normalize } from 'node:path'
import { pathToFileURL } from 'node:url'

const pw = process.env.PLAYWRIGHT_MODULE
const { chromium } = await import(pw ? pathToFileURL(join(pw, 'index.mjs')).href : 'playwright')
const csp = (await readFile('public/_headers', 'utf8')).match(/Content-Security-Policy: (.+)/)[1].replace('; upgrade-insecure-requests', '')
const types = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.json': 'application/json', '.webp': 'image/webp', '.png': 'image/png', '.svg': 'image/svg+xml', '.woff2': 'font/woff2' }
const server = createServer(async (req, res) => {
  const path = normalize(decodeURIComponent(new URL(req.url, 'http://x').pathname)).replace(/^[\\/]+/, '') || 'index.html'
  try { const body = await readFile(join('dist', path)); res.writeHead(200, { 'Content-Type': types[extname(path)] ?? 'application/octet-stream', 'Content-Security-Policy': csp }); res.end(body) } catch { res.writeHead(404); res.end() }
}).listen(4178, '127.0.0.1')
const url = 'http://127.0.0.1:4178/'
const browser = await chromium.launch({ channel: 'chrome', args: ['--use-angle=d3d11', '--enable-gpu', '--ignore-gpu-blocklist'] })
const ready = page => page.waitForFunction(() => window.tane?.dunia.akhir && window.tane.k.masuk >= 1, null, { timeout: 25000 })
const report = []
try {
  for (const [width, height, reducedMotion] of [[1440, 810, 'no-preference'], [390, 844, 'no-preference'], [1440, 810, 'reduce']]) {
    const page = await browser.newPage({ viewport: { width, height }, reducedMotion }), problems = []
    page.on('pageerror', e => problems.push(String(e)))
    page.on('console', m => { if (m.type() === 'error') problems.push(m.text().slice(0, 300)) })
    page.on('response', r => { if (r.status() >= 400) problems.push(`${r.status()} ${r.url()}`) })
    await page.goto(url, { waitUntil: 'commit' }); await ready(page).catch(() => assert.fail(`The landing did not start: ${problems.join('\n')}`))
    assert.equal(await page.locator('#boot').count(), 0, 'The app loading screen never covers the landing')
    await page.waitForFunction(() => window.tane.dunia.rebah.selesai, null, { timeout: 8000 }) // the pot has stood, then tipped over
    const size = await page.evaluate(() => [document.documentElement.scrollWidth - innerWidth, document.documentElement.scrollHeight])
    assert.ok(size[0] <= 0, `No sideways scroll at ${width}`)
    for (let i = 1; i <= 10; i++) { await page.evaluate(y => scrollTo({ top: y, behavior: 'instant' }), size[1] * i / 10); await page.waitForTimeout(200) }
    assert.ok(await page.getByRole('heading', { name: 'Mulai dari satu pot.' }).isVisible(), 'The page ends on its call to action')
    assert.deepEqual(problems, [])
    await page.locator('#kaki a[href="#statistik"]').click()
    await page.waitForFunction(() => document.querySelector('.app-shell, .entry-gate') && !window.tane, null, { timeout: 30000 })
    await page.evaluate(() => { location.hash = '' }); await ready(page) // and back
    report.push({ width, reducedMotion }); await page.close()
  }
  console.log(JSON.stringify({ ok: true, report }))
} finally { await browser.close(); server.close() }
