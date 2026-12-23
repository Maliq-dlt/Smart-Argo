/* The site's one loading screen. Its markup and looks are in index.html (`#boot`), outside React: it is there at the
 * first paint and never remounts, so the sprout grows once while the session check, the pots and the page change behind it. */
import { useLayoutEffect } from 'react'

const GROW = 1400, COVER = 320, OPEN = 580 // ms; keep in step with the .curtain styles in index.html
const box = () => document.getElementById('boot')
const wait = (ms: number) => new Promise<void>(done => setTimeout(done, ms))
// Without animation (the device's setting or the one on Akun) nothing grows or fades, so nothing is waited for either.
const still = () => document.documentElement.dataset.still === 'true'
// Two frames for the new page to paint; the timer keeps a hidden tab (no frames) from leaving the screen covered.
const painted = () => new Promise<void>(done => { const timer = setTimeout(done, 120); requestAnimationFrame(() => requestAnimationFrame(() => { clearTimeout(timer); done() })) })

// The browser paints a page only once it can be seen, and a dashboard takes a while: let it do that behind an all but solid
// screen, until frames come steadily again (8 in a row, at most 1.5 s), so the dissolve itself never stands still.
const ready = async (el: HTMLElement) => {
  el.dataset.state = 'primed'
  const limit = performance.now() + 1500
  for (let steady = 0, last = performance.now(); steady < 8 && last < limit;) {
    const now = await new Promise<number>(done => requestAnimationFrame(() => done(performance.now())))
    steady = now - last < 40 ? steady + 1 : 0
    last = now
  }
}

let since: number | null = null // when the current sprout started; the first one starts when its picture arrives
const growing = () => still() ? 0 : GROW - (performance.now() - (since ?? Number(document.documentElement.dataset.sprout ?? 0)))
let holds = 0, turn = 0, swapping = false
let covering: Promise<void> = Promise.resolve()
const waiting: (() => void)[] = []

/** Resolves when the page starts to show, so entrance animations are not spent behind the loading screen. */
export const whenRevealed = () => new Promise<void>(resolve => { if (/^(cover|primed)/.test(box()?.dataset.state ?? '')) waiting.push(resolve); else resolve() })

// Lets the landing pause smooth scrolling while the screen is covered.
const announce = (detail: 'covered' | 'open') => window.dispatchEvent(new CustomEvent('smartagro:curtain', { detail }))

/** Fades the loading screen in. Resolves once nothing of the old page can be seen. */
export function cover() {
  const el = box(), state = el?.dataset.state
  turn++
  if (!el || state === 'covered' || state === 'primed' || state === 'covering') return covering
  if (state === 'open') since = performance.now() // shown again from nothing, so the sprout starts over
  el.dataset.state = 'covering'
  announce('covered')
  return covering = wait(still() ? 0 : COVER).then(() => { el.dataset.state = 'covered' })
}

/** Dissolves it into the page, once the sprout has grown and nothing holds it any more. */
export async function reveal() {
  const id = ++turn, el = box(), stale = () => id !== turn || holds > 0 || swapping
  await covering
  await painted()
  await wait(growing())
  if (!el || stale() || el.dataset.state === 'open') return
  if (el.dataset.state !== 'opening') { // a page chosen while it dissolves lets it dissolve on
    if (!still()) await ready(el)
    if (stale()) { if (el.dataset.state === 'primed') el.dataset.state = 'covered'; return }
    el.dataset.state = 'opening'
    waiting.splice(0).forEach(fn => fn())
  }
  await wait(still() ? 0 : OPEN)
  if (stale()) return
  el.dataset.state = 'open'
  announce('open')
}

/** Runs `swap` (a change of page, such as entering the app) behind the loading screen. A second call meanwhile is ignored. */
export async function behindCurtain(swap: () => void | Promise<void>) {
  if (swapping) return
  swapping = true
  // Building a heavy page stalls the browser for a moment, so it waits until the sprout has grown and is nearly at rest.
  try { await cover(); await wait(growing()); await swap() } finally { swapping = false; void reveal() }
}

/** Keeps the loading screen up for as long as the calling component is mounted. */
export function useCurtain() {
  useLayoutEffect(() => {
    holds++
    void cover()
    return () => { holds--; void reveal() }
  }, [])
}
