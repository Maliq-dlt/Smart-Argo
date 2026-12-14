// Run against the demo build served by `npm run preview -- --port 4174`.
// Uses the same external Playwright installation as nav-browser.mjs.
import assert from 'node:assert/strict'
import { createRequire } from 'node:module'
import { asGuest } from './entry-helpers.mjs'

const { chromium } = createRequire(import.meta.url)(process.env.PLAYWRIGHT_MODULE || 'playwright')
const base = process.env.TEST_URL || 'http://127.0.0.1:4174/'
const browser = asGuest(await chromium.launch({ headless: true, channel: 'chrome' }))
try {
  for (const [width, theme, mode] of [[360, 'light', 'normal'], [412, 'dark', 'system'], [412, 'dark', 'normal'], [390, 'light', 'manual'], [1280, 'light', 'manual']]) {
    const mobile = width < 600
    const context = await browser.newContext({ viewport: { width, height: mobile ? 800 : 900 }, isMobile: mobile, hasTouch: mobile,
      colorScheme: theme, reducedMotion: mode === 'system' ? 'reduce' : 'no-preference' })
    await context.addInitScript(() => {
      const raf = window.requestAnimationFrame.bind(window)
      window.requestedFrames = 0
      window.requestAnimationFrame = fn => { window.requestedFrames++; return raf(fn) }
      new MutationObserver((_, observer) => {
        const boot = document.querySelector('#boot')
        if (!boot) return
        window.bootColor = getComputedStyle(boot).backgroundColor
        observer.disconnect()
      }).observe(document, { childList: true, subtree: true })
    })
    const page = await context.newPage()
    page.setDefaultTimeout(15000)
    const navigation = { waitUntil: 'domcontentloaded', timeout: 30000 }
    const errors = []
    page.on('pageerror', e => errors.push(e.message))
    page.on('console', e => { if (e.type() === 'error') errors.push(e.text().slice(0, 180)) })
    await page.goto(`${base}#simulasi`, navigation)
    await page.waitForSelector('main.page-statistics h1')
    assert.equal(new URL(page.url()).hash, '#statistik')
    assert.equal(await page.evaluate(() => window.bootColor), theme === 'dark' ? 'rgb(17, 18, 16)' : 'rgb(236, 239, 231)')
    const fontsLoaded = await page.evaluate(async () => {
      await document.fonts.ready
      return [...document.fonts].filter(f => f.status === 'loaded').map(f => f.family)
    })
    assert.ok(fontsLoaded.some(f => f.includes('General Sans')), fontsLoaded.join(', '))
    assert.ok(fontsLoaded.some(f => f.includes('Fraunces')), fontsLoaded.join(', '))
    const profile = page.locator('.nav-tab[href="#profil"]')
    if (mobile) await profile.tap()
    else await profile.click()
    const toggle = page.getByRole('switch', { name: /Tanpa animasi/ })
    await toggle.waitFor()
    if (mode === 'manual') {
      await toggle.check()
      await page.reload(navigation)
      await toggle.waitFor()
    }
    assert.equal(await toggle.isChecked(), mode !== 'normal')
    assert.equal(await toggle.isDisabled(), mode === 'system')
    assert.equal(await page.locator('html').getAttribute('data-theme'), theme)
    assert.equal(await page.getByText(/Ruang tanam|Alat simulasi web/i).count(), 0)
    // Laptop (≥ 70rem): the glass becomes a left rail with Dompet as a page and the pots listed under the pages.
    const laptop = width >= 1120
    assert.equal(await page.locator('.nav-tab').count(), laptop ? 4 : 3)
    assert.equal(await page.getByRole('region', { name: 'Pot saya' }).filter({ has: page.locator('.nav-pot') }).isVisible(), laptop)
    const results = await page.evaluate(async () => {
      const main = document.querySelector('main#main'), lens = document.querySelector('.nav-lens')
      const nav = [...document.querySelectorAll('.nav-tab')]
      const bad = new Set(), views = new Set()
      let frames = 0, running = true
      const frame = () => {
        if (!running) return
        frames++
        views.add(main.className)
        const heading = main.querySelector('h1')
        if (!main.isConnected || !heading || !heading.getBoundingClientRect().height || !main.offsetHeight) bad.add('blank')
        if (!lens?.isConnected || document.querySelectorAll('.nav-lens').length !== 1) bad.add('new lens')
        if (document.documentElement.scrollWidth > innerWidth + 1) bad.add('overflow ' + main.className)
        for (const item of [main, ...main.querySelectorAll('.tane-screen, .tane-arrive')]) {
          const c = getComputedStyle(item)
          if (c.opacity !== '1' || c.visibility !== 'visible' || c.transform !== 'none' || c.animationName !== 'none') bad.add('entry ' + item.className)
        }
        if (document.documentElement.dataset.still === 'true' && lens.getAnimations().length) bad.add('moving lens')
        requestAnimationFrame(frame)
      }
      frame()
      let matched = 0
      for (let i = 0; i < 36; i++) {
        const target = nav[i % 3]
        target.click()
        await new Promise(resolve => setTimeout(resolve, [80, 115, 150][i % 3]))
        if (target.getAttribute('aria-current') === 'page') matched++
      }
      running = false
      return { frames, matched, views: [...views], bad: [...bad] }
    })
    assert.deepEqual(results.bad, [])
    assert.equal(results.matched, 36)
    assert.equal(results.views.length, laptop ? 4 : 3) // laptop starts on Akun, which is the 4th tab, outside the three it cycles
    assert.ok(results.frames >= 36)
    for (const hash of ['#terminal', '#bandingkan', '#perangkat']) {
      await page.evaluate(h => { location.hash = h }, hash)
      await page.waitForFunction(() => location.hash === '#statistik' && document.querySelector('main.page-statistics'))
    }
    const y = await page.evaluate(() => { scrollTo(0, 250); return scrollY })
    assert.ok(y > 0)
    await page.locator('.nav-tab[href="#aktivitas"]').click()
    await page.waitForSelector('main.page-activity')
    await page.locator('.nav-tab[href="#statistik"]').click()
    await page.waitForSelector('main.page-statistics')
    assert.equal(await page.evaluate(() => scrollY), y, 'Tab remembers its reading position')
    await page.locator('.tane-floating-nagi').click()
    await page.getByRole('button', { name: 'Tutup pesan Nagi' }).click()
    await page.getByRole('button', { name: 'Rincian', exact: true }).first().click()
    await page.waitForSelector('main.page-plant')
    assert.equal(await page.getByText(/Simulasikan bacaan|Ruang tanam/).count(), 0)
    await page.locator('.nav-tab[href="#aktivitas"]').click()
    await page.waitForSelector('main.page-activity .tane-mascot')
    // No lasting animation loop once the chart and mascots have settled.
    const countIdleFrames = () => page.evaluate(async () => {
      const pause = ms => new Promise(resolve => setTimeout(resolve, ms))
      await pause(750)
      const before = window.requestedFrames
      await pause(300)
      return window.requestedFrames - before
    })
    const idleFrames = await countIdleFrames()
    assert.ok(idleFrames < 3, `Unexpected idle frame requests: ${idleFrames}`)
    await page.getByRole('button', { name: 'Catat perawatan' }).click()
    await page.getByRole('button', { name: 'Simpan catatan' }).click()
    await page.waitForFunction(() => JSON.parse(localStorage.getItem('tane.web.care') || '[]').length === 1)
    await page.getByRole('button', { name: 'Tambah pot atau perangkat' }).click()
    await page.getByRole('button', { name: /Siapkan pot/ }).waitFor()
    await page.keyboard.press('Escape')
    // 31d · Ctrl+K palette and single-key shortcuts (work at every width; the rail shows a Cari button on laptops).
    await page.keyboard.press('Control+k')
    await page.getByRole('combobox').fill('cabai bal')
    await page.keyboard.press('Enter')
    await page.waitForFunction(() => location.hash === '#tanaman' && document.querySelector('main.page-plant h1')?.textContent === 'Cabai balkon')
    await page.evaluate(() => document.activeElement?.blur()) // keys go to the page, not the palette input that just closed
    await page.keyboard.press('j')
    await page.waitForFunction(() => document.querySelector('main.page-plant h1')?.textContent !== 'Cabai balkon')
    await page.keyboard.press('k')
    await page.waitForFunction(() => document.querySelector('main.page-plant h1')?.textContent === 'Cabai balkon')
    await page.keyboard.press('w')
    await page.getByRole('dialog').waitFor()
    await page.keyboard.press('Escape')
    await page.getByRole('dialog').waitFor({ state: 'detached' })
    await page.keyboard.press('2')
    await page.waitForSelector('main.page-activity')
    assert.equal(await page.locator('.nav-search').isVisible(), laptop)
    await page.locator('.nav-tab[href="#profil"]').click()
    await page.getByRole('radio', { name: 'Gelap' }).click()
    assert.equal(await page.locator('html').getAttribute('data-theme'), 'dark')
    if (mode === 'normal') {
      await toggle.check()
      await page.emulateMedia({ reducedMotion: 'reduce' })
      await page.waitForFunction(() => document.querySelector('[role=switch]')?.disabled)
      await page.emulateMedia({ reducedMotion: 'no-preference' })
      assert.ok(await toggle.isChecked())
      await toggle.uncheck()
      assert.equal(await page.locator('.curtain').count(), 0)
    }
    if (width === 360 || width === 390) {
      for (let cycle = 0; cycle < 2; cycle++) {
        await page.evaluate(() => { location.hash = '#landing-main' })
        await page.waitForSelector('#landing-main')
        await page.locator('.sa-nav-cta').tap()
        await page.waitForSelector('main.page-statistics h1')
        await page.locator('.nav-tab[href="#aktivitas"]').tap()
        await page.waitForSelector('main.page-activity .tane-mascot')
        // Let the landing animation ticker reach its built-in sleep threshold.
        await page.waitForTimeout(2400)
        const afterReturn = await countIdleFrames()
        assert.ok(afterReturn < 3, `Landing loop leaked: ${afterReturn}`)
      }
    }
    assert.deepEqual(errors, [])
    console.log(JSON.stringify({ width, theme, mode, ...results, idleFrames, fonts: [...new Set(fontsLoaded)], errors }))
    await context.close()
  }
} finally { await browser.close() }
