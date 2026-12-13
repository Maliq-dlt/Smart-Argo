// Run from the repository root with the same Playwright installation as tane-motion-browser.mjs.
import assert from 'node:assert/strict'
import { createRequire } from 'node:module'

const { chromium } = createRequire(import.meta.url)(process.env.PLAYWRIGHT_MODULE || 'playwright')
const url = new URL('../docs/previews/notch-island.html', import.meta.url).href
const browser = await chromium.launch({ channel: 'chrome', headless: true })

try {
  for (const [width, height, reduced] of [[320, 690, false], [360, 740, true], [390, 844, false], [768, 940, false], [1360, 880, false]]) {
    const page = await browser.newPage({ viewport: { width, height }, reducedMotion: reduced ? 'reduce' : 'no-preference' })
    const errors = []
    page.on('pageerror', err => errors.push(err.message))
    page.on('request', req => {
      if (req.url().startsWith('http')) errors.push('Unexpected network request')
    })
    const ui = selector => page.locator(selector)
    await page.goto(url)
    await page.evaluate(() => document.fonts.ready)
    assert.ok(await page.evaluate(() => document.body.scrollWidth <= innerWidth && document.querySelector('.pot').naturalWidth > 0))
    const settle = () => page.evaluate(() => Promise.allSettled(document.getAnimations().map(a => a.finished)))
    const capsule = ui('.island')
    const closed = await capsule.boundingBox()
    const cards = ui('.kabar')
    assert.equal(await cards.count(), 0)
    const arrival = await page.evaluate(() => {
      document.querySelector('.island').click()
      return document.getAnimations().filter(a => a.id === 'gesture').map(a => ({
        target: a.effect.target.classList[0],
        start: a.startTime,
        duration: a.effect.getTiming().duration,
      }))
    })
    const rim = arrival.find(a => a.target === 'wave')
    const surface = arrival.find(a => a.target === 'fluid')
    if (reduced) assert.equal(arrival.length, 0)
    else {
      assert.ok(rim && surface)
      assert.equal(rim.start, surface.start)
      assert.equal(rim.duration, surface.duration)
    }
    await settle()
    const opened = await capsule.boundingBox()
    assert.ok(opened.width > closed.width && opened.height > closed.height)
    assert.equal(opened.y, closed.y)
    assert.equal(opened.x + opened.width / 2, closed.x + closed.width / 2)
    assert.equal(await ui('.stack').isVisible(), false)
    assert.equal(await ui('.island .mascot .nagi').isVisible(), true)
    assert.equal(await ui('.island .mascot .ritsu').isVisible(), false)
    assert.equal(await capsule.getAttribute('aria-controls'), 'solo')
    await capsule.click()
    await settle()
    assert.deepEqual(await capsule.boundingBox(), closed)
    await ui('.many').click()
    const delays = await page.evaluate(() => [...document.querySelectorAll('.kabar')].map(card =>
      card.getAnimations().find(a => a.id === 'incoming')?.effect.getTiming().delay ?? 0))
    assert.deepEqual(delays, reduced ? [0, 0, 0] : [150, 315, 480])
    await settle()
    assert.ok(await ui('.mode').evaluate(el => !el.querySelector('canvas')))
    await ui('.front .content').click()
    await ui('.stack.list').waitFor({ state: 'attached' })
    await settle()
    assert.equal(await cards.count(), 3)
    assert.equal(await ui('.front').evaluate(el => getComputedStyle(el).backgroundColor), 'rgba(255, 255, 255, 0.6)')
    const box = await cards.nth(1).boundingBox()
    await page.mouse.move(box.x + 55, box.y + 25)
    await page.mouse.down()
    await page.mouse.move(box.x + 190, box.y + 25, { steps: 9 })
    await page.mouse.up()
    await page.waitForFunction(() => document.querySelectorAll('.kabar').length === 2)
    await ui('.remove').first().click()
    await settle()
    assert.equal(await ui('.stack').isVisible(), false)
    assert.match(await capsule.getAttribute('aria-label'), /Bawang rak.*3,3 V/)
    assert.equal(await ui('.solo b').innerText(), 'Bawang rak')
    assert.equal(await ui('.reading').innerText(), '3,3 V')
    await capsule.click()
    await capsule.click()
    assert.match(await capsule.getAttribute('aria-label'), /Bawang rak/)
    await ui('.many').click()
    await ui('.front .content').click()
    await ui('.clear').click()
    await page.waitForFunction(() => !document.querySelector('.kabar'))
    for (const [i, value] of ['31%', '36°', '86%', '3,3 V', '2 jam', '✓'].entries()) {
      await ui('.options button').nth(i).click()
      assert.equal(await ui('.reading').innerText(), value)
      assert.equal(await cards.count(), 0, 'single notice must stay inside the capsule')
      assert.equal(await ui('.solo .value').innerText(), value)
      assert.equal(await ui('.mascot').getAttribute('data-name'), ['Nagi', 'Ritsu', 'Ritsu', 'Nagi', 'Ritsu', 'Nagi'][i])
      await settle()
      assert.ok(await ui('.solo').evaluate(el => el.scrollWidth <= el.clientWidth + 1))
      assert.equal(await ui('.stack').isVisible(), false)
      if (reduced) assert.equal(await page.evaluate(() => document.getAnimations().length), 0)
    }
    await ui('.action').click()
    assert.equal(await ui('.action').getAttribute('aria-expanded'), 'true')
    await page.keyboard.press('Escape')
    assert.equal(await ui('.island').getAttribute('aria-expanded'), 'false')
    assert.equal(await ui('.action').getAttribute('aria-expanded'), 'false')
    if (!reduced) await ui('.switch').click()
    assert.equal(await ui('.play').isDisabled(), true)
    // Continue into the second local study using the same viewport and motion policy.
    await ui('footer > a').click()
    await page.waitForURL('**/tane-components.html')
    await page.evaluate(() => document.fonts.ready)
    assert.ok(await page.evaluate(() => document.body.scrollWidth <= innerWidth && [...document.images].every(img => img.naturalWidth > 0)))
    const links = new Set()
    const sources = async () => {
      for (const url of await ui('.sources a').evaluateAll(nodes => nodes.map(a => a.hostname))) links.add(url)
    }
    await sources()
    await ui('.picker').click()
    await ui('#pots').waitFor({ state: 'visible' })
    const panel = await ui('#pots').boundingBox()
    const trigger = await ui('.picker').boundingBox()
    assert.ok(Math.abs(panel.y - trigger.y) < 1, 'open downward from the button, never above')
    await page.keyboard.press('Escape')
    await ui('#pots').waitFor({ state: 'hidden', timeout: 3500 })
    assert.equal(await ui('.picker').getAttribute('aria-expanded'), 'false')
    await ui('.picker').press('ArrowDown')
    await page.keyboard.press('End')
    assert.equal(await page.evaluate(() => document.activeElement.innerText), 'Bawang rak')
    await page.keyboard.press('Escape')
    await ui('#pots').waitFor({ state: 'hidden', timeout: 3500 })
    await ui('.weather').click()
    const forecast = ui('#forecast')
    await forecast.waitFor({ state: 'visible' })
    const weather = await ui('.weather').boundingBox()
    const pop = await forecast.boundingBox()
    assert.ok(Math.abs(weather.y - pop.y) < 1 && Math.abs(weather.x + weather.width - pop.x - pop.width) < 1)
    await page.keyboard.press('ArrowRight')
    assert.match(await page.evaluate(() => document.activeElement.getAttribute('aria-label')), /12.00, 30/)
    await page.keyboard.press('End')
    await page.keyboard.press('Enter')
    await forecast.waitFor({ state: 'hidden', timeout: 4000 })
    assert.ok(await ui('.phone').evaluate(el => !el.scrollTop && !el.scrollLeft))
    assert.ok(await page.evaluate(() => document.fonts.check('500 32px Inter')))
    assert.deepEqual(await ui('.number').evaluate(el => {
      const s = getComputedStyle(el)
      return [s.fontFamily.split(',')[0], s.fontWeight, s.fontVariantNumeric]
    }), ['Inter', '500', 'tabular-nums'])
    assert.match(await ui('.weather').getAttribute('aria-label'), /15.00, 28/)
    assert.equal(await ui('.scene.later').count(), 1)
    await ui('.summary').click()
    await sources()
    const scrub = ui('.plot input')
    await scrub.press('Home')
    assert.equal(await ui('.chart h2').innerText(), '62% · 21.00')
    await scrub.press('ArrowRight')
    assert.equal(await ui('.chart h2').innerText(), '61% · 22.00')
    await scrub.press('End')
    assert.equal(await ui('.chart h2').innerText(), '31% · 09.00')
    await ui('.nav button').last().click()
    await sources()
    assert.equal(links.size, 8)
    assert.ok(links.has('liquidglass.onemorethink.dev'))
    await ui('.volume.rendered').waitFor({ state: 'attached', timeout: 6000 })
    await settle()
    const track = await ui('.glass-track').boundingBox()
    assert.equal(track.height, 33.5, 'Liquid Glass medium control')
    const canvas = ui('.glass-track canvas')
    // Measure the white pill from the actual renderer. While held, the glass reveals the track.
    const waitForPill = async white => page.waitForFunction(expectWhite => {
      const el = document.querySelector('.glass-track canvas')
      const row = el.getContext('2d').getImageData(0, 30, el.width, 1).data
      let count = 0
      for (let i = 0; i < row.length; i += 4) {
        if (row[i] > 240 && row[i + 1] > 240 && row[i + 2] > 240 && row[i + 3] > 230) count++
      }
      return expectWhite ? count >= 45 && count <= 51 : count < 10
    }, white, { timeout: 4000 })
    assert.ok(await canvas.isVisible())
    await waitForPill(true)
    await page.mouse.move(track.x + track.width * 0.23, track.y + 16)
    await page.mouse.down()
    await waitForPill(false)
    await page.mouse.move(track.x + track.width * 0.68, track.y + 16, { steps: 8 })
    await page.mouse.up()
    await waitForPill(true)
    assert.equal(await ui('#ml').inputValue(), '700')
    await page.mouse.click(track.x + track.width / 3, track.y + 16)
    assert.equal(await ui('#ml').inputValue(), '350')
    for (const [key, expected] of [['Home', '25 ml'], ['End', '1000 ml'], ['ArrowLeft', '975 ml']]) {
      await ui('#ml').press(key)
      assert.equal(await ui('output').textContent(), expected)
      assert.ok(await ui('.digits').evaluate(el => {
        const output = el.getBoundingClientRect()
        const slider = document.querySelector('#ml').getBoundingClientRect()
        return output.left >= slider.left - 1 && output.right <= slider.right + 1 && output.bottom < slider.top
      }))
    }
    await ui('.save').click()
    assert.ok(await ui('.save').isDisabled())
    await ui('.picker').click()
    await ui('.menu button').last().click()
    assert.equal(await ui('output').textContent(), '125 ml')
    assert.equal(await ui('.save').isDisabled(), false)
    await ui('.nav button').first().click()
    assert.equal(await ui('.today h2').innerText(), 'Tanah cukup lembap')
    await ui('.picker').click()
    await ui('.menu button').first().click()
    assert.match(await ui('.today .hint').innerText(), /975 ml/)
    assert.equal(await ui('.number').innerText(), '31%', 'logging water must not change sensor readings')
    if (!reduced) await ui('.switch').click()
    await page.evaluate(() => {
      const tabs = document.querySelectorAll('.nav button')
      for (let i = 0; i < 15; i++) tabs[i % 3].click()
    })
    assert.equal(await page.evaluate(() => document.getAnimations().length), 0)
    assert.equal(await ui('.view:not([inert])').count(), 1)
    assert.ok(await ui('.water.active').isVisible())
    await ui('footer a').click()
    await page.waitForURL('**/notch-island.html')
    if (width === 320) {
      await page.addInitScript(() => {
        const getContext = HTMLCanvasElement.prototype.getContext
        HTMLCanvasElement.prototype.getContext = function (type, ...args) {
          return type === 'webgl2' ? null : getContext.call(this, type, ...args)
        }
      })
      await ui('footer > a').click()
      await ui('.nav button').last().click()
      await ui('.volume.flat').waitFor({ state: 'visible', timeout: 6000 })
      await ui('#ml').press('End')
      assert.equal(await ui('output').innerText(), '1000 ml')
    }
    assert.deepEqual(errors, [])
    await page.close()
    console.log('Island and care previews passed', width, height, reduced ? 'reduced' : 'standard')
  }
} finally {
  await browser.close()
}
