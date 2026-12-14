import { ArrowCounterClockwise, Drop } from '@phosphor-icons/react'
import { useLayoutEffect, useRef, useState } from 'react'
import type { AnimationItem } from 'lottie-web'

import { useReducedMotion } from '../../../lib/motionPreference'
import { GROW_STAGES, GROW_START_FRAME } from './growStages'

/* Each click plays one stretch of the growth clip (a vector Lottie, sharp at any zoom), as the "Add more water"
 * button on the Farm Minerals promo does. Stage ends sit where the plant visibly changes. */
const stages = GROW_STAGES
const frameAt = (step: number) => (step === 0 ? GROW_START_FRAME : stages[step - 1].frame)

export default function Grow() {
  const art = useRef<HTMLDivElement>(null), clip = useRef<AnimationItem | null>(null)
  const still = useReducedMotion()
  const [step, setStep] = useState(0), [busy, setBusy] = useState(false)
  // The clip may finish loading after a click, so it reads the step from here, not from a stale render.
  const stepNow = useRef(0)
  const goTo = (next: number) => { stepNow.current = next; setStep(next) }
  const done = step === stages.length

  useLayoutEffect(() => {
    const host = art.current!
    let item: AnimationItem | null = null, gone = false
    // The player and the clip load only as the section comes near.
    const near = new IntersectionObserver(([entry]) => {
      if (!entry.isIntersecting) return
      near.disconnect()
      import('lottie-web/build/player/lottie_light').then(({ default: lottie }) => {
        if (gone) return
        item = lottie.loadAnimation({ container: host, renderer: 'svg', autoplay: false, loop: false, path: './landing/lottie/grow.json', rendererSettings: { preserveAspectRatio: 'xMidYMax meet' } })
        item.setSpeed(0.6)
        item.addEventListener('complete', () => setBusy(false))
        item.addEventListener('DOMLoaded', () => item?.goToAndStop(frameAt(stepNow.current), true))
        clip.current = item
      })
    }, { rootMargin: '50% 0px' })
    near.observe(host)
    return () => { gone = true; near.disconnect(); item?.destroy(); clip.current = null }
  }, [])

  useLayoutEffect(() => {
    if (still && busy) {
      clip.current?.resetSegments(true)
      clip.current?.goToAndStop(frameAt(step), true)
      setBusy(false)
    }
  }, [still, busy, step])

  const water = () => {
    if (busy || done) return
    const next = step + 1, item = clip.current
    goTo(next)
    if (!item?.isLoaded || still) { item?.goToAndStop(frameAt(next), true); return }
    setBusy(true)
    item.playSegments([frameAt(step), frameAt(next)], true)
  }

  const reset = () => {
    clip.current?.resetSegments(true)
    clip.current?.goToAndStop(GROW_START_FRAME, true)
    goTo(0)
  }

  return <section id="rawat" className="v5-grow v5-tone-sage" tabIndex={-1} aria-labelledby="v5-grow-title">
    <div ref={art} className="v5-grow-art" role="img" aria-label={`Ilustrasi tanaman di pot terakota, tahap ${done ? 'berbunga' : step === 0 ? 'tunas' : stages[step - 1].label}`} />
    <div className="v5-grow-copy">
      <h2 id="v5-grow-title">{done && !busy ? 'Begitulah hasilnya saat airnya pas.' : 'Rawat, lalu lihat hasilnya.'}</h2>
      <p>Klik untuk memajukan waktu.</p>
    </div>
    <div className="v5-grow-ctrl">
      <div className="v5-drops" aria-hidden="true">{stages.map((s, i) => <i key={s.label} className={i < step ? 'is-full' : ''} />)}</div>
      <p className="v5-grow-stage" aria-live="polite">{step === 0 ? 'Tunas' : stages[step - 1].label}</p>
      {done && !busy
        ? <button type="button" className="sa-btn sa-btn-ghost" onClick={reset}><ArrowCounterClockwise aria-hidden="true" />Ulangi</button>
        : <button type="button" className="sa-btn sa-btn-dark" onClick={water} aria-disabled={busy}><Drop aria-hidden="true" />Siram sesuai saran</button>}
      <small>Ilustrasi pertumbuhan, bukan data sensor.</small>
    </div>
  </section>
}
