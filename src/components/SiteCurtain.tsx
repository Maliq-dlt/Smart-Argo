import { forwardRef, useImperativeHandle, useLayoutEffect, useRef, useState } from 'react'
import { gsap } from 'gsap'
import { DrawSVGPlugin } from 'gsap/DrawSVGPlugin'
import { announceCurtain as announce, markRevealed } from '../lib/curtainSignal'
import './siteCurtain.css'

gsap.registerPlugin(DrawSVGPlugin)

/* Site curtain: the loading screen on first visit and between the landing and the simulator.
 * Large blocks in two rows (the landing's block motif) cover the screen, a sprout draws itself and stays still while
 * the page or the simulator chunk loads, then the blocks lift away along a staircase. */

export type CurtainHandle = {
  /** Cover the screen. Resolves once the blocks have closed (immediately if already covered). */
  cover: (label: string, cancellable?: boolean) => Promise<void>
  /** Lift the curtain. Resolves when the page is visible again (immediately if already open). */
  reveal: () => Promise<void>
  covered: () => boolean
}

const COLS = 6, ROWS = 2
const delay = (i: number, lift: boolean) => {
  const col = i % COLS, row = Math.floor(i / COLS)
  // Bottom row leads when closing; the top row leads when lifting.
  return col * .07 + (lift ? row * .1 : (ROWS - 1 - row) * .1)
}

const SiteCurtain = forwardRef<CurtainHandle, { boot: boolean; onCancel: () => void }>(function SiteCurtain({ boot, onCancel }, ref) {
  const root = useRef<HTMLDivElement>(null), bar = useRef<gsap.core.Tween | null>(null), offer = useRef<gsap.core.Tween | null>(null)
  const state = useRef<'covered' | 'open' | 'moving'>(boot ? 'covered' : 'open')
  const [label, setLabel] = useState('Membaca zona akar…')
  const [cancellable, setCancellable] = useState(false)

  const blocks = () => Array.from(root.current!.querySelectorAll<HTMLElement>('.curtain-blocks i'))
  const body = () => root.current!.querySelector<HTMLElement>('.curtain-body')!

  /** Draws the sprout. On boot the words are already on screen (the static loader in index.html shows them). */
  const drawSprout = (withWords: boolean) => {
    const host = root.current!
    bar.current?.kill()
    const tl = gsap.timeline()
    tl.fromTo(host.querySelectorAll('.curtain-line'), { drawSVG: '0%' }, { drawSVG: '100%', duration: withWords ? .6 : 1.1, stagger: .12, ease: 'power2.inOut' })
      .fromTo(host.querySelectorAll('.curtain-leaf'), { fillOpacity: 0 }, { fillOpacity: 1, duration: .5, stagger: .1 }, withWords ? .35 : .7)
    if (withWords) tl.fromTo(host.querySelectorAll('.curtain-word, .curtain-label'), { autoAlpha: 0, y: 10 }, { autoAlpha: 1, y: 0, duration: .6, stagger: .08, ease: 'expo.out' }, .15)
    // The bar fills toward 90 % while waiting and completes on reveal.
    bar.current = gsap.fromTo(host.querySelector('.curtain-bar i'), { scaleX: 0 }, { scaleX: .9, duration: 4, ease: 'power2.out' })
  }

  useLayoutEffect(() => {
    if (boot) { drawSprout(false); return }
    gsap.set(blocks(), { scaleY: 0 })
    gsap.set(body(), { autoAlpha: 0 })
    root.current!.dataset.state = 'open'
  }, [boot])

  useImperativeHandle(ref, () => ({
    covered: () => state.current === 'covered',
    cover: (text, canCancel = false) => new Promise<void>(resolve => {
      setLabel(text); setCancellable(false)
      if (state.current === 'covered') { resolve(); return }
      state.current = 'moving'
      announce('covered')
      const host = root.current!
      host.dataset.state = 'covering'
      gsap.killTweensOf(blocks())
      // The words wait until the blocks have closed, so they never sit over the page being left.
      gsap.set(body(), { autoAlpha: 0, y: 0 })
      const tl = gsap.timeline({ onComplete: () => { state.current = 'covered'; host.dataset.state = 'covered'; resolve() } })
      blocks().forEach((block, i) => tl.fromTo(block, { scaleY: 0, transformOrigin: '50% 100%' }, { scaleY: 1, duration: .55, ease: 'power3.inOut' }, delay(i, false)))
      gsap.delayedCall(.62, () => { if (state.current === 'open') return; gsap.set(body(), { autoAlpha: 1 }); drawSprout(true) })
      // Offer a way back only if loading takes a while; this never delays the cover itself.
      offer.current?.kill()
      if (canCancel) offer.current = gsap.delayedCall(1.4, () => setCancellable(true))
    }),
    reveal: () => new Promise<void>(resolve => {
      if (state.current === 'open') { markRevealed(); resolve(); return }
      state.current = 'moving'
      const host = root.current!
      offer.current?.kill()
      setCancellable(false)
      bar.current?.kill()
      const tl = gsap.timeline({ onComplete: () => { state.current = 'open'; host.dataset.state = 'open'; announce('open'); markRevealed(); resolve() } })
      tl.to(host.querySelector('.curtain-bar i'), { scaleX: 1, duration: .3, ease: 'power2.out' })
        .to(body(), { autoAlpha: 0, y: -18, duration: .45, ease: 'power2.in' }, .15)
      blocks().forEach((block, i) => tl.fromTo(block, { scaleY: 1, transformOrigin: '50% 0%' }, { scaleY: 0, duration: .7, ease: 'power3.inOut' }, .4 + delay(i, true)))
    }),
  }))

  return <div ref={root} className="curtain" data-state={boot ? 'covered' : 'open'}>
    <div className="curtain-blocks" aria-hidden="true">{Array.from({ length: COLS * ROWS }, (_, i) => <i key={i} />)}</div>
    <div className="curtain-body" role="status" aria-live="polite">
      <svg className="curtain-sprout" viewBox="0 0 171 134" aria-hidden="true">
        <path className="curtain-leaf" d="M39.4 110.6C40.5 89 61 73.2 87.3 73.2c26.3 0 46.8 15.8 47.9 37.4.3 8.1-1 15.9-3.4 22.6H42.8c-2.4-6.7-3.7-14.5-3.4-22.6Z" fill="#18211b" stroke="none" />
        <rect className="curtain-leaf" x="66.3" y="107.15" width="11" height="19" rx="5.5" fill="#f3f5ee" stroke="none" />
        <rect className="curtain-leaf" x="95.3" y="105.15" width="11" height="19" rx="5.5" fill="#f3f5ee" stroke="none" />
        <g className="curtain-crown">
          <path className="curtain-leaf" d="M1.3 105.2Q89.8 117 170.8 75.3L78.1 33.8Z" fill="#b4c4a4" stroke="none" />
          <path className="curtain-line" d="M7.4 105.3Q89.7 116 165.1 78.1" stroke="#e4f2c9" strokeWidth="3.2" />
          <path className="curtain-line" d="M78.25 34.78C77.28 27.85 77.57 22.76 79.85 17.39" stroke="#b4c4a4" strokeWidth="3" />
          <path className="curtain-line curtain-leaf" d="M79.14 19.51C67.98 11.99 58.36 15.36 55.37 22.85C63.99 26.69 72.9 25.44 79.14 19.51Z" fill="#b4c4a4" stroke="#e4f2c9" strokeWidth="1.6" />
          <path className="curtain-line curtain-leaf" d="M79.85 17.39C83.27 5.8 93.74 1.3 101.37 5.28C98.66 14.75 89.32 20.1 79.85 17.39Z" fill="#c3df95" stroke="#e4f2c9" strokeWidth="1.6" />
        </g>
      </svg>
      <p className="curtain-word">Tane</p>
      <p className="curtain-label">{label}</p>
      <span className="curtain-bar" aria-hidden="true"><i /></span>
      {cancellable && <button type="button" className="curtain-cancel" onClick={onCancel}>Batal</button>}
    </div>
  </div>
})

export default SiteCurtain
