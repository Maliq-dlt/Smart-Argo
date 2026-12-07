import { useEffect, useRef, useState } from 'react'
import { PLANT_RENDER_METRICS, renderFor, type PlantRenderSpec } from '../../lib/taneDomain'
import PlantScene from '../PlantScene'
import { sceneOf, speciesByCode } from '../../lib/species'
import { useReducedMotion } from '../../lib/taneHooks'

/* Exact critically damped Sway physics from android/app/src/main/java/id/smartagro/app/PlantStage.kt:
 * x(t) = (x0 + (v0 + ω x0) t) e^(-ω t) — never passes rest, zero bounce. */
const OMEGA = 9
const TAU = 0.09
const GUST_SECONDS = 2.8
const MAX_BEND = 0.05

interface SwayEngine {
  bend: number
  lag: number
  vel: number
  push: number
  gustSize: number
  gustAt: number
  gustPending: boolean
}

function stepSway(s: SwayEngine, dt: number, t: number): boolean {
  if (s.gustPending) { s.gustAt = t; s.gustPending = false }
  const u = s.gustAt < 0 ? -1 : (t - s.gustAt) / GUST_SECONDS
  const gust = u >= 0 && u <= 1 ? s.gustSize * Math.pow(Math.sin(Math.PI * u), 2) : 0
  if (u > 1) s.gustAt = -1
  const x0 = s.bend - (s.push + gust)
  const e = Math.exp(-OMEGA * dt)
  const x = (x0 + (s.vel + OMEGA * x0) * dt) * e
  s.vel = (s.vel - OMEGA * (s.vel + OMEGA * x0) * dt) * e
  s.bend = s.push + gust + x
  s.lag += (s.bend - s.lag) * (1 - Math.exp(-dt / TAU))
  return s.gustAt >= 0 || s.push !== 0 || Math.abs(s.bend) > 2e-5 || Math.abs(s.vel) > 2e-4 || Math.abs(s.lag - s.bend) > 2e-5
}

/**
 * 1:1 port of Android PlantStage.kt:
 * - Shows the 8 normalized 3D-illustration WebP renders (cabai & bawang, 4 stages each)
 * - Falls back to PlantScene for Anggrek / Peoni
 * - Pot stays fixed below RIM (71.95%) while plant above rim shears smoothly on brush/breeze and grows smoothly on stage change
 * - Zero overshoot / zero bounce, respects prefers-reduced-motion.
 */
export default function PlantRenderStage({
  speciesId,
  day,
  moisture,
  dryness = 0,
  breeze = false,
  brushable = false,
  lightTint,
  className = '',
  label,
}: {
  speciesId: number
  day: number | null
  moisture: number | null
  dryness?: number
  breeze?: boolean
  brushable?: boolean
  lightTint?: string
  className?: string
  label?: string
}) {
  const still = useReducedMotion()
  const render = renderFor(speciesId, day)
  const [prevRender, setPrevRender] = useState<PlantRenderSpec | null>(null)
  const [morph, setMorph] = useState(1)
  const shownRef = useRef<PlantRenderSpec | null>(render)
  const topLayerRef = useRef<HTMLDivElement>(null)
  const swayRef = useRef<SwayEngine>({ bend: 0, lag: 0, vel: 0, push: 0, gustSize: 0, gustAt: -1, gustPending: false })
  const rafRef = useRef(0)
  const dragStart = useRef<{ x: number; width: number } | null>(null)

  const wakeSway = () => {
    if (still || rafRef.current) return
    let last = performance.now()
    const tick = (now: number) => {
      const dt = Math.min(0.05, (now - last) / 1000)
      last = now
      const moving = stepSway(swayRef.current, dt, now / 1000)
      const k = (shownRef.current?.reach ?? PLANT_RENDER_METRICS.FULL_REACH) / PLANT_RENDER_METRICS.FULL_REACH
      const skewDeg = -(swayRef.current.bend * k * 145)
      if (topLayerRef.current) {
        const droopPx = Math.min(1, Math.max(0, dryness)) * 5 * k
        topLayerRef.current.style.transform = `skewX(${skewDeg.toFixed(3)}deg) translateY(${droopPx.toFixed(2)}px)`
      }
      if (moving) rafRef.current = requestAnimationFrame(tick)
      else rafRef.current = 0
    }
    rafRef.current = requestAnimationFrame(tick)
  }

  useEffect(() => () => { if (rafRef.current) cancelAnimationFrame(rafRef.current) }, [])

  // Gentle ambient breeze every 7-11s
  useEffect(() => {
    if (!breeze || still || !render) return
    let live = true
    let timer = window.setTimeout(function gust() {
      if (!live) return
      const dir = Math.random() < 0.5 ? 1 : -1
      swayRef.current.gustSize = dir * (0.006 + Math.random() * 0.005)
      swayRef.current.gustPending = true
      wakeSway()
      timer = window.setTimeout(gust, 7000 + Math.random() * 4000)
    }, 1800)
    return () => { live = false; window.clearTimeout(timer) }
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [breeze, still, render?.id])

  // Stage transition: grow above rim while pot stays stationary
  useEffect(() => {
    if (!render) return
    const old = shownRef.current
    if (old && old.id !== render.id) {
      shownRef.current = render
      if (still) { setPrevRender(null); setMorph(1); return }
      setPrevRender(old)
      setMorph(0)
      const t0 = performance.now()
      let raf = 0
      const step = (now: number) => {
        const p = Math.min(1, (now - t0) / 520)
        // Emphasized decelerate approximation
        const eased = 1 - Math.pow(1 - p, 3)
        setMorph(eased)
        if (p < 1) raf = requestAnimationFrame(step)
        else setPrevRender(null)
      }
      raf = requestAnimationFrame(step)
      return () => cancelAnimationFrame(raf)
    }
    shownRef.current = render
  }, [render, still])

  if (!render) {
    const sp = speciesByCode(speciesId)
    return (
      <div className={`tane-plant-fallback ${className}`} style={{ width: '100%', height: '100%', display: 'grid', placeItems: 'center' }}>
        <PlantScene
          species={sp ? sceneOf(sp.id) : 'anggrek'}
          day={day ?? 35}
          planted
          moisture={moisture ?? 55}
          contact={moisture !== null}
          hour={10}
          label={label ?? 'Ilustrasi pot'}
        />
      </div>
    )
  }

  const rimPct = `${(PLANT_RENDER_METRICS.RIM * 100).toFixed(2)}%`
  const growthRatio = prevRender ? Math.max(0.55, Math.min(1.45, prevRender.reach / render.reach)) : 1
  const currentScale = prevRender ? growthRatio + (1 - growthRatio) * morph : 1
  const prevScale = prevRender ? 1 + (1 / growthRatio - 1) * morph : 1
  const filter = lightTint && lightTint !== '#ffffff' ? `brightness(${lightTint === '#a3b3cb' ? 0.84 : lightTint === '#cdd6df' ? 0.92 : 0.98})` : undefined

  const renderLayer = (spec: PlantRenderSpec, opacity: number, scale: number, isTop: boolean) => (
    <div key={spec.id} style={{ position: 'absolute', inset: 0, opacity, pointerEvents: 'none' }}>
      {/* Upper canopy above pot rim — sways and scales around rim center */}
      <div
        ref={isTop ? topLayerRef : undefined}
        style={{
          position: 'absolute',
          inset: 0,
          clipPath: `inset(0 0 calc(100% - ${rimPct}) 0)`,
          transformOrigin: `50% ${rimPct}`,
          transform: scale !== 1 ? `scale(${scale.toFixed(3)})` : undefined,
        }}
      >
        <img
          src={spec.src}
          alt={isTop ? (label ?? `Tanaman tahap ${spec.phase}`) : ''}
          draggable={false}
          style={{ width: '100%', height: '100%', objectFit: 'contain', objectPosition: 'bottom center', filter, userSelect: 'none' }}
        />
      </div>
      {/* Lower pot below rim — stays rock steady */}
      <div style={{ position: 'absolute', inset: 0, clipPath: `inset(${rimPct} 0 0 0)` }}>
        <img
          src={spec.src}
          alt=""
          aria-hidden="true"
          draggable={false}
          style={{ width: '100%', height: '100%', objectFit: 'contain', objectPosition: 'bottom center', filter, userSelect: 'none' }}
        />
      </div>
    </div>
  )

  return (
    <div
      className={`tane-plant-stage ${className}`}
      style={{
        position: 'relative',
        width: '100%',
        height: '100%',
        touchAction: brushable ? 'pan-y' : undefined,
        cursor: brushable ? 'grab' : undefined,
      }}
      onPointerDown={e => {
        if (!brushable || still) return
        e.currentTarget.setPointerCapture(e.pointerId)
        dragStart.current = { x: e.clientX, width: Math.max(1, e.currentTarget.clientWidth) }
      }}
      onPointerMove={e => {
        if (!dragStart.current || !brushable || still) return
        const dx = e.clientX - dragStart.current.x
        swayRef.current.push = Math.max(-MAX_BEND, Math.min(MAX_BEND, (dx / dragStart.current.width) * 0.35))
        wakeSway()
      }}
      onPointerUp={e => {
        if (!dragStart.current) return
        const dx = Math.abs(e.clientX - dragStart.current.x)
        if (dx < 5 && brushable && !still) {
          const rect = e.currentTarget.getBoundingClientRect()
          swayRef.current.vel += 0.2 * (e.clientX < rect.left + rect.width / 2 ? 1 : -1)
        }
        swayRef.current.push = 0
        dragStart.current = null
        wakeSway()
      }}
      onPointerCancel={() => {
        swayRef.current.push = 0
        dragStart.current = null
        wakeSway()
      }}
    >
      {/* Soft contact shadow under pot base */}
      <div
        aria-hidden="true"
        style={{
          position: 'absolute',
          left: '26%',
          right: '26%',
          bottom: '1.5%',
          height: '6%',
          borderRadius: '50%',
          background: 'radial-gradient(ellipse, var(--t-shadow), transparent 72%)',
          pointerEvents: 'none',
        }}
      />
      {prevRender && renderLayer(prevRender, 1 - morph, prevScale, false)}
      {renderLayer(render, prevRender ? morph : 1, currentScale, true)}
    </div>
  )
}
