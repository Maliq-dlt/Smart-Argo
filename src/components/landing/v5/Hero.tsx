import { ArrowDown, ArrowRight } from '@phosphor-icons/react'
import { useLayoutEffect, useRef } from 'react'

import { motionOk, pixelTrail } from './effects'
import DeviceSlot from '../../device/DeviceSlot'
import { deviceCanvas } from '../../device/deviceStage'
import { drawLeaves } from '../../device/leafPattern'

/** The sensor stays still until the visitor drags it. */
export default function Hero({ onExplore }: { onExplore: () => void }) {
  const stage = useRef<HTMLElement>(null), trail = useRef<HTMLCanvasElement>(null), slot = useRef<HTMLDivElement>(null), shade = useRef<HTMLCanvasElement>(null)

  // A few branches of leaf shade, swaying like the foliage in the old Veo backdrop: about 30 fps, only while the hero
  // is on screen; one still frame under reduced motion. Low resolution is enough, the CSS blur softens it.
  useLayoutEffect(() => {
    const leaves = shade.current!, g = leaves.getContext('2d')!
    let raf = 0, last = 0, now = 0
    const paint = (time: number) => { g.clearRect(0, 0, leaves.width, leaves.height); drawLeaves(g, leaves.width, leaves.height, { seed: 23, branches: 3, leaves: 11, blur: false, time }) }
    // Same aspect as the hero, so a phone in portrait does not stretch the leaves into streaks.
    const fit = new ResizeObserver(([entry]) => {
      const { width, height } = entry.contentRect
      leaves.width = 640; leaves.height = Math.max(1, Math.round(640 * height / Math.max(1, width)))
      paint(now / 1000)
    })
    fit.observe(leaves)
    if (!motionOk()) return () => fit.disconnect()
    const tick = (time: number) => {
      raf = requestAnimationFrame(tick)
      if (time - last < 33) return
      last = now = time
      paint(time / 1000)
    }
    const watch = new IntersectionObserver(([entry]) => { cancelAnimationFrame(raf); if (entry.isIntersecting) raf = requestAnimationFrame(tick) })
    watch.observe(leaves)
    return () => { fit.disconnect(); watch.disconnect(); cancelAnimationFrame(raf) }
  }, [])

  useLayoutEffect(() => {
    const section = stage.current!, place = slot.current!
    const poster = place.querySelector<HTMLImageElement>('.device-poster')!
    const stopTrail = pixelTrail(section, trail.current!, () => deviceCanvas() ?? poster)
    // Tell the loading curtain once the device or its poster can be shown, whichever is first; never hold it past 2.5 s.
    let sent = false
    const ready = () => { if (!sent) { sent = true; window.dispatchEvent(new Event('smartagro:ready')) } }
    const timer = window.setTimeout(ready, 2500)
    place.addEventListener('device:ready', ready, { once: true })
    if (poster.complete && poster.naturalWidth) ready(); else poster.addEventListener('load', ready, { once: true })
    return () => { clearTimeout(timer); place.removeEventListener('device:ready', ready); poster.removeEventListener('load', ready); stopTrail() }
  }, [])

  return (
    <section ref={stage} className="v5-hero sa-hero" aria-labelledby="v5-hero-title">
      <canvas ref={shade} className="v5-leaf-shade" aria-hidden="true" />
      <div className="v5-hero-media">
        <DeviceSlot slotRef={slot} mode="studio" studio />
      </div>
      <canvas ref={trail} className="v5-trail" aria-hidden="true" />
      <p className="v5-hero-tag">Konsep sensor Tane</p>
      <div className="v5-hero-copy">
        <h1 id="v5-hero-title">Tahu kapan tanaman perlu air.</h1>
        <p>Tane membaca kelembapan di sekitar akar dan menjelaskan kapan perlu menyiram atau menunggu.</p>
        <div className="v5-hero-actions">
          <a className="sa-btn sa-btn-dark ag-simulator-link" href="#statistik">Buka Tane<ArrowRight aria-hidden="true" /></a>
          <button type="button" className="sa-btn sa-btn-ghost" onClick={onExplore}>Lihat ceritanya<ArrowDown aria-hidden="true" /></button>
        </div>
      </div>
    </section>
  )
}
