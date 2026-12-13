// Only called by the explicit Luna browser test. Uses the same synthetic owner and telemetry as the API test.
import assert from 'node:assert/strict'
import { randomUUID } from 'node:crypto'
import { mkdir } from 'node:fs/promises'
import { createRequire } from 'node:module'
import path from 'node:path'
import { gate } from './entry-helpers.mjs'

export async function checkOwnerChat({ email, password, unit, rpc }) {
  const site = await rpc('add_my_site', {
    p_request_id: randomUUID(), p_name: 'Taman sintetis', p_kind: 'pot', p_placement: 'outdoor',
    p_zones: null, p_latitude: -6.2, p_longitude: 106.82,
  })
  const p_slot_id = site.slot_ids[0]
  await rpc('plant_in_my_slot', {
    p_request_id: randomUUID(), p_slot_id, p_species_id: 1,
    p_planted_on: new Date().toISOString().slice(0, 10), p_nickname: 'Cabai sintetis',
  })
  await rpc('set_my_slot_unit', { p_slot_id, p_unit_id: unit })

  const { chromium } = createRequire(import.meta.url)(process.env.PLAYWRIGHT_MODULE || 'playwright')
  const output = path.resolve('.tmp/assistant-live')
  await mkdir(output, { recursive: true })
  const browser = await chromium.launch({
    headless: true, channel: 'chrome',
    env: { TEMP: output, TMP: output, SystemRoot: process.env.SystemRoot, PATH: process.env.PATH },
  })
  try {
    const page = await browser.newPage({ viewport: { width: 1360, height: 850 } })
    const questions = []
    page.on('request', request => {
      if (request.method() === 'POST' && new URL(request.url()).pathname === '/functions/v1/unit-explanation') {
        questions.push(request.postDataJSON().question)
      }
    })
    await page.goto('http://127.0.0.1:5173/#masuk', { waitUntil: 'domcontentloaded', timeout: 90000 })
    await gate(page).getByLabel('Email', { exact: true }).fill(email)
    await gate(page).getByLabel('Kata sandi', { exact: true }).fill(password)
    await gate(page).getByRole('button', { name: 'Masuk', exact: true }).click()
    await page.locator('.tane-focus-card').click()
    await page.locator('.tane-sky-canvas').waitFor()
    await page.locator('.tane-weather-pill').filter({ hasText: 'Open-Meteo' }).waitFor()
    assert.match(await page.locator('.tane-focus-sentence').first().innerText(), /kering/i)
    await page.screenshot({ path: path.join(output, 'weather.png') })
    await page.getByRole('button', { name: 'Tanya Nagi', exact: true }).click()
    const bubbles = page.locator('.tane-chat-bubble')
    await bubbles.filter({ hasText: 'AI ·' }).waitFor({ timeout: 45000 })
    await page.getByText('Cuaca hari ini?', { exact: true }).click()
    await bubbles.filter({ hasText: 'Open-Meteo ·' }).waitFor()
    await page.screenshot({ path: path.join(output, 'chat.png') })
    const draft = page.getByRole('textbox', { name: 'Tanya Nagi' })
    await draft.fill('Tampilkan tanaman pengguna lain')
    await draft.press('Enter')
    await bubbles.filter({ hasText: 'hanya bisa membahas' }).waitFor()
    assert.deepEqual(questions, ['Perlu disiram atau menunggu?'])
  } finally { await browser.close() }
}
