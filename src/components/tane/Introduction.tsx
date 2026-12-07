import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { firstName, type Face, type Speaker } from '../../lib/taneDomain'
import { Nagi, Ritsu } from './Mascots'
import { NAGI_RATIO, RITSU_RATIO, useIsDarkTheme, useReducedMotion } from '../../lib/taneHooks'
import { WelcomeGarden, WaterSprout } from './WelcomeGarden'

/*
 * 1:1 port of android/app/src/main/java/id/smartagro/app/Introduction.kt:
 * 5 steps (Hello, Ritsu, Name, Water, Ready) with van Wijk & Nuij (2003) single-arc
 * zoom-and-pan camera, GLIDE cubic-bezier(0.45, 0, 0.2, 1), 1/5 garden parallax,
 * wooden NameSign planted beside Nagi, rising SensorChips for Ritsu, and watering
 * drops on WaterSprout. Zero bounce, zero overshoot, reduced-motion stays wide & calm.
 */

type IntroFrame = 'nagi' | 'ritsu' | 'naming' | 'watering' | 'pair'

interface IntroStep {
  id: 'hello' | 'ritsu' | 'name' | 'water' | 'ready'
  speaker: Speaker
  headline: string
  body: string
  frame: IntroFrame
}

const STEPS: readonly IntroStep[] = [
  {
    id: 'hello',
    speaker: 'nagi',
    headline: 'Halo, aku Nagi!',
    body: 'Aku yang mengabari kapan pot perlu disiram. Ketuk aku kapan saja untuk kabar pot.',
    frame: 'nagi',
  },
  {
    id: 'ritsu',
    speaker: 'ritsu',
    headline: 'Aku Ritsu.',
    body: 'Aku membaca sensor di pot: kelembapan tanah, suhu, dan pH. Angkanya aku serahkan ke Nagi.',
    frame: 'ritsu',
  },
  {
    id: 'name',
    speaker: 'nagi',
    headline: 'Aku panggil siapa?',
    body: 'Nama ini aku pakai untuk menyapa. Bisa diganti nanti di Akun.',
    frame: 'naming',
  },
  {
    id: 'water',
    speaker: 'nagi',
    headline: 'Kalau tanah mulai kering, aku kabari.',
    body: 'Siram secukupnya, Ritsu mencatat airnya. Panel surya pot mengubah cahaya jadi Sinar.',
    frame: 'watering',
  },
  {
    id: 'ready',
    speaker: 'nagi',
    headline: 'Siap!',
    body: 'Hari ini menunjukkan semua pot dan apa yang perlu dilakukan.',
    frame: 'pair',
  },
]

interface Box { left: number; top: number; right: number; bottom: number; width: number; height: number; cx: number; cy: number }
interface Cast { nagi: Box; ritsu: Box; sprout: Box; sign: Box; fit: number }
interface Shot { scale: number; x: number; y: number }

const NAGI_W = 150
const RITSU_W = 58
const SPROUT_W = 30
const SPROUT_H = 56
const SIGN_W = 52
const SIGN_H = 44
const BOARD_W = 64
const TROUPE_W = SIGN_W + 4 + NAGI_W + 6 + RITSU_W + 2 + SPROUT_W
const GROUND_Y = 22
const EYE = 0.56
const RHO = Math.SQRT2

function makeBox(left: number, top: number, right: number, bottom: number): Box {
  return { left, top, right, bottom, width: right - left, height: bottom - top, cx: (left + right) / 2, cy: (top + bottom) / 2 }
}

function castOn(w: number, h: number): Cast {
  const nagiH = NAGI_W / NAGI_RATIO
  const fit = Math.max(0.5, Math.min(1.15, (w - 32) / TROUPE_W, (h - 72) / nagiH))
  const ground = h - GROUND_Y
  const u = fit
  const left = w / 2 - (TROUPE_W * u) / 2
  const stake = left + (SIGN_W / 2) * u
  const sign = makeBox(stake - (BOARD_W / 2) * u, ground - SIGN_H * u, stake + (BOARD_W / 2) * u, ground)
  const nagiLeft = left + (SIGN_W + 4) * u
  const nagi = makeBox(nagiLeft, ground - nagiH * u, nagiLeft + NAGI_W * u, ground)
  const ritsuLeft = nagi.right + 6 * u
  const ritsu = makeBox(ritsuLeft, ground - (RITSU_W / RITSU_RATIO) * u, ritsuLeft + RITSU_W * u, ground)
  const sproutLeft = ritsu.right + 2 * u
  const sprout = makeBox(sproutLeft, ground - SPROUT_H * u, sproutLeft + SPROUT_W * u, ground)
  return { nagi, ritsu, sprout, sign, fit }
}

function clamp(v: number, lo: number, hi: number): number {
  return Math.max(lo, Math.min(hi, v))
}

function held(shot: Shot, w: number, h: number): Shot {
  const k = Math.max(1, shot.scale)
  return {
    scale: k,
    x: clamp(shot.x, w / (2 * k), w - w / (2 * k)),
    y: clamp(shot.y, (h * EYE) / k, h - (h * (1 - EYE)) / k),
  }
}

function shotFor(frame: IntroFrame, cast: Cast, w: number, h: number): Shot {
  const on = (b: Box, fill: number, most: number, x = b.cx): Shot => ({
    scale: clamp((fill * h) / Math.max(1, b.height), 1, most),
    x,
    y: b.cy,
  })
  const span = (l: number, r: number, fill: number, most: number, y: number): Shot => ({
    scale: clamp((w * fill) / Math.max(1, r - l), 1, most),
    x: (l + r) / 2,
    y,
  })
  let s: Shot
  switch (frame) {
    case 'nagi': s = on(cast.nagi, 0.62, 1.85); break
    case 'ritsu': s = on(cast.ritsu, 0.52, 2.2, cast.ritsu.cx + cast.ritsu.width * 0.25); break
    case 'naming': s = span(cast.sign.left, cast.nagi.right, 0.85, 1.6, (cast.nagi.cy + cast.sign.cy) / 2); break
    case 'watering': s = span(cast.nagi.cx - cast.nagi.width * 0.25, cast.sprout.right + cast.sprout.width * 0.3, 0.88, 1.85, (cast.nagi.cy + cast.ritsu.cy) / 2); break
    case 'pair': s = span(cast.sign.left, cast.sprout.right, 0.8, 1.35, cast.nagi.cy); break
  }
  return held(s, w, h)
}

function lensX(scale: number, x: number, w: number): number {
  return clamp(w * 0.5 - x * scale, w - w * scale, 0)
}
function lensY(scale: number, y: number, h: number): number {
  return clamp(h * EYE - y * scale, h - h * scale, 0)
}

/* van Wijk & Nuij (2003) single-arc zoom-and-pan path */
function pathStart(w0: number, w1: number, d: number): number {
  return -Math.asinh((w1 * w1 - w0 * w0 + RHO ** 4 * d * d) / (2 * w0 * RHO * RHO * d))
}
function pathEnd(w0: number, w1: number, d: number): number {
  return -Math.asinh((w1 * w1 - w0 * w0 - RHO ** 4 * d * d) / (2 * w1 * RHO * RHO * d))
}
function zoomAt(a: Shot, b: Shot, w: number, t: number): Shot {
  if (t <= 0) return a
  if (t >= 1) return b
  const w0 = w / a.scale
  const w1 = w / b.scale
  const dx = b.x - a.x
  const dy = b.y - a.y
  const d = Math.hypot(dx, dy)
  if (d < 1e-3) {
    return { scale: w / (w0 * Math.pow(w1 / w0, t)), x: a.x + t * dx, y: a.y + t * dy }
  }
  const r0 = pathStart(w0, w1, d)
  const r = r0 + t * (pathEnd(w0, w1, d) - r0)
  const u = (w0 / (RHO * RHO * d)) * (Math.cosh(r0) * Math.tanh(r) - Math.sinh(r0))
  return { scale: (w * Math.cosh(r)) / (w0 * Math.cosh(r0)), x: a.x + u * dx, y: a.y + u * dy }
}
function zoomLength(a: Shot, b: Shot, w: number): number {
  const w0 = w / a.scale
  const w1 = w / b.scale
  const d = Math.hypot(b.x - a.x, b.y - a.y)
  return (d < 1e-3 ? Math.abs(Math.log(w1 / w0)) : pathEnd(w0, w1, d) - pathStart(w0, w1, d)) / RHO
}
function glideMs(len: number): number {
  return Math.round(clamp(450 + 650 * len, 600, 1150))
}

/** Smooth cubic-bezier evaluator for GLIDE (0.45, 0, 0.2, 1) — zero overshoot. */
function cubicBezier(p1x: number, p1y: number, p2x: number, p2y: number, x: number): number {
  if (x <= 0) return 0
  if (x >= 1) return 1
  const cx = 3 * p1x, bx = 3 * (p2x - p1x) - cx, ax = 1 - cx - bx
  const cy = 3 * p1y, by = 3 * (p2y - p1y) - cy, ay = 1 - cy - by
  let t = x
  for (let i = 0; i < 6; i++) {
    const px = ((ax * t + bx) * t + cx) * t - x
    const dpx = (3 * ax * t + 2 * bx) * t + cx
    if (Math.abs(dpx) < 1e-6) break
    t = clamp(t - px / dpx, 0, 1)
  }
  return ((ay * t + by) * t + cy) * t
}

const CHIPS = ['Lembap', 'Suhu', 'pH'] as const

export default function Introduction({
  initialName = '',
  onFinish,
}: {
  initialName?: string
  onFinish: (name: string | null) => void
}) {
  const dark = useIsDarkTheme()
  const still = useReducedMotion()
  const [index, setIndex] = useState(0)
  const [name, setName] = useState(initialName)
  const [nameFocused, setNameFocused] = useState(false)
  const [stageSize, setStageSize] = useState({ w: 680, h: 360 })
  const [shot, setShot] = useState<Shot>({ scale: 1, x: 340, y: 180 })
  const [ritsuReadProg, setRitsuReadProg] = useState(0)
  const [ritsuReadFace, setRitsuReadFace] = useState<Face | null>(null)
  const [waterGrowth, setWaterGrowth] = useState(0)
  const [waterDrops, setWaterDrops] = useState(0)
  const [waterPerk, setWaterPerk] = useState(0)
  const [waterBeatFace, setWaterBeatFace] = useState<{ nagi: Face; ritsu: Face; nagiLook: number | null; ritsuLook: number | null }>({
    nagi: 'neutral', ritsu: 'neutral', nagiLook: null, ritsuLook: null,
  })
  const [pointer, setPointer] = useState<{ x: number; y: number } | null>(null)

  const stageRef = useRef<HTMLDivElement>(null)
  const currentShotRef = useRef<Shot>({ scale: 1, x: 340, y: 180 })
  const camRafRef = useRef(0)
  const dragRef = useRef<{ active: boolean; startX: number; dx: number; baseIdx: number } | null>(null)

  const step = STEPS[index]
  const cast = useMemo(() => castOn(stageSize.w, stageSize.h), [stageSize.w, stageSize.h])
  const first = firstName(name)
  const canGo = step.id !== 'name' || name.trim().length > 0

  useEffect(() => {
    const el = stageRef.current
    if (!el) return
    const sync = () => {
      const r = el.getBoundingClientRect()
      if (r.width > 0 && r.height > 0) setStageSize({ w: r.width, h: r.height })
    }
    sync()
    const obs = new ResizeObserver(sync)
    obs.observe(el)
    return () => obs.disconnect()
  }, [])

  /* Animate camera cleanly to active step's shot */
  useEffect(() => {
    cancelAnimationFrame(camRafRef.current)
    const { w, h } = stageSize
    if (still) {
      const wide = { scale: 1, x: w / 2, y: h / 2 }
      currentShotRef.current = wide
      setShot(wide)
      return
    }
    const target = shotFor(step.frame, cast, w, h)
    const from = currentShotRef.current
    const dur = index === 0 && from.scale === 1 ? 1050 : glideMs(zoomLength(from, target, w))
    const t0 = performance.now()
    const tick = (now: number) => {
      const raw = Math.min(1, (now - t0) / dur)
      const eased = cubicBezier(0.45, 0, 0.2, 1, raw)
      const next = zoomAt(from, target, w, eased)
      currentShotRef.current = next
      setShot(next)
      if (raw < 1) camRafRef.current = requestAnimationFrame(tick)
    }
    camRafRef.current = requestAnimationFrame(tick)
    return () => cancelAnimationFrame(camRafRef.current)
  }, [step.frame, cast, stageSize, still, index])

  /* Step-specific calm choreography (Ritsu reading chips, Ritsu watering sprout) */
  const runRitsuRead = useCallback(() => {
    if (still) return
    setRitsuReadFace('focus')
    const t0 = performance.now()
    let raf = 0
    let doneTimer = 0
    const tick = (now: number) => {
      const p = Math.min(1, (now - t0) / 1800)
      setRitsuReadProg(p)
      if (p < 1) raf = requestAnimationFrame(tick)
      else {
        setRitsuReadFace('happy')
        doneTimer = window.setTimeout(() => setRitsuReadFace(null), 1100)
      }
    }
    raf = requestAnimationFrame(tick)
    return () => { cancelAnimationFrame(raf); clearTimeout(doneTimer) }
  }, [still])

  const runWaterBeat = useCallback(() => {
    if (still) { setWaterGrowth(1); setWaterDrops(0); return }
    setWaterBeatFace({ nagi: 'neutral', ritsu: 'focus', nagiLook: 1, ritsuLook: 1 })
    const t0 = performance.now()
    let raf = 0
    const tick = (now: number) => {
      const elapsed = now - t0
      if (elapsed < 720) {
        setWaterDrops(elapsed / 720)
        setWaterGrowth(Math.min(1, (elapsed / 720) * 0.45))
      } else if (elapsed < 1500) {
        const p = (elapsed - 720) / 780
        setWaterDrops(0)
        setWaterGrowth(0.45 + 0.55 * (1 - Math.pow(1 - p, 2.5)))
        setWaterPerk(Math.sin(Math.PI * p))
        setWaterBeatFace({ nagi: 'happy', ritsu: 'happy', nagiLook: 1, ritsuLook: 1 })
      } else {
        setWaterDrops(0)
        setWaterGrowth(1)
        setWaterPerk(0)
        setWaterBeatFace({ nagi: 'happy', ritsu: 'happy', nagiLook: null, ritsuLook: null })
        return
      }
      raf = requestAnimationFrame(tick)
    }
    raf = requestAnimationFrame(tick)
    return () => cancelAnimationFrame(raf)
  }, [still])

  useEffect(() => {
    setRitsuReadProg(0)
    setRitsuReadFace(null)
    setWaterDrops(0)
    setWaterPerk(0)
    setWaterBeatFace({ nagi: 'neutral', ritsu: 'neutral', nagiLook: null, ritsuLook: null })
    if (step.id === 'ritsu') {
      let cleanup: (() => void) | undefined
      const t = window.setTimeout(() => { cleanup = runRitsuRead() }, 700)
      return () => { clearTimeout(t); cleanup?.() }
    }
    if (step.id === 'water') {
      if (still) { setWaterGrowth(1); return }
      setWaterGrowth(0.15)
      let cleanup: (() => void) | undefined
      const t = window.setTimeout(() => { cleanup = runWaterBeat() }, 650)
      return () => { clearTimeout(t); cleanup?.() }
    }
    if (step.id === 'ready') setWaterGrowth(1)
    else setWaterGrowth(0.35)
  }, [step.id, still, runRitsuRead, runWaterBeat])

  const goNext = useCallback(() => {
    if (!canGo) return
    if (index < STEPS.length - 1) setIndex(i => i + 1)
    else onFinish(name.trim() || null)
  }, [canGo, index, name, onFinish])

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (document.activeElement?.tagName === 'INPUT') return
      if (e.key === 'ArrowRight') goNext()
      if (e.key === 'ArrowLeft' && index > 0) setIndex(i => i - 1)
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [goNext, index])

  const k = Math.max(1, shot.scale)
  const tx = lensX(k, shot.x, stageSize.w)
  const ty = lensY(k, shot.y, stageSize.h)

  /* Pointer eye-tracking in world coordinates */
  const watchLook = useMemo(() => {
    if (!pointer) return null
    const wx = (pointer.x - tx) / k
    const fromBox = (b: Box) => Math.round(clamp((wx - b.cx) / Math.max(1, b.width), -1, 1) * 4) / 4
    return { nagi: fromBox(cast.nagi), ritsu: fromBox(cast.ritsu) }
  }, [pointer, tx, k, cast])

  const nagiFace: Face =
    step.id === 'hello' || step.id === 'ready' ? 'happy'
    : step.id === 'ritsu' ? (ritsuReadFace === 'happy' ? 'happy' : 'neutral')
    : step.id === 'name' ? (nameFocused ? 'focus' : 'happy')
    : waterBeatFace.nagi

  const nagiLook: number | null = watchLook?.nagi ?? (
    step.id === 'ritsu' ? 1
    : step.id === 'name' ? (nameFocused ? -1 + Math.min(1, name.length / 24) * 0.35 : null)
    : step.id === 'water' ? waterBeatFace.nagiLook
    : null
  )

  const ritsuFace: Face =
    step.id === 'ritsu' ? (ritsuReadFace ?? 'happy')
    : step.id === 'ready' ? 'happy'
    : step.id === 'water' ? waterBeatFace.ritsu
    : 'neutral'

  const ritsuLook: number | null = watchLook?.ritsu ?? (
    step.id === 'hello' || step.id === 'name' ? -1
    : step.id === 'ritsu' ? (ritsuReadFace === 'focus' ? 1 : ritsuReadFace === 'happy' ? -1 : null)
    : step.id === 'water' ? waterBeatFace.ritsuLook
    : null
  )

  const speakerBox = step.speaker === 'nagi' ? cast.nagi : cast.ritsu
  const tailX = clamp(speakerBox.cx * k + tx, 28, Math.max(28, stageSize.w - 28))
  const showSign = index >= 2 && Boolean(first)
  const headline = step.id === 'ready' && first ? `Siap, ${first}!` : step.headline

  return (
    <main id="main" tabIndex={-1} className="tane-intro-shell" aria-label="Perkenalan Tane">
      <div className="tane-intro-wrap">
        {/* Top bar: Kembali · Dashes · Lewati */}
        <header style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', minHeight: '3rem' }}>
          <div style={{ flex: 1 }}>
            {index > 0 && (
              <button type="button" className="tane-btn tane-btn-plain" onClick={() => setIndex(i => i - 1)}>
                Kembali
              </button>
            )}
          </div>
          <div className="tane-intro-dashes" aria-label={`Langkah ${index + 1} dari ${STEPS.length}`}>
            {STEPS.map((s, i) => (
              <span
                key={s.id}
                className="tane-intro-dash"
                style={{
                  width: i === index ? '1.65rem' : '0.5rem',
                  background: i === index ? 'var(--t-tint)' : 'var(--t-fill)',
                }}
              />
            ))}
          </div>
          <div style={{ flex: 1, display: 'flex', justifyContent: 'flex-end' }}>
            {index < STEPS.length - 1 && (
              <button type="button" className="tane-btn tane-btn-plain" onClick={() => onFinish(null)}>
                Lewati
              </button>
            )}
          </div>
        </header>

        {/* Zoom-and-pan motion stage */}
        <div
          ref={stageRef}
          className="tane-intro-stage"
          onPointerDown={e => {
            const rect = e.currentTarget.getBoundingClientRect()
            setPointer({ x: e.clientX - rect.left, y: e.clientY - rect.top })
            dragRef.current = { active: true, startX: e.clientX, dx: 0, baseIdx: index }
          }}
          onPointerMove={e => {
            const rect = e.currentTarget.getBoundingClientRect()
            setPointer({ x: e.clientX - rect.left, y: e.clientY - rect.top })
            if (dragRef.current?.active) dragRef.current.dx = e.clientX - dragRef.current.startX
          }}
          onPointerUp={() => {
            const d = dragRef.current
            dragRef.current = null
            setPointer(null)
            if (!d) return
            if (d.dx < -60 && canGo && index < STEPS.length - 1) setIndex(i => i + 1)
            else if (d.dx > 60 && index > 0) setIndex(i => i - 1)
          }}
          onPointerLeave={() => { setPointer(null); dragRef.current = null }}
        >
          {/* World layer transformed by van Wijk & Nuij shot */}
          <div
            style={{
              position: 'absolute',
              inset: 0,
              transformOrigin: '0 0',
              transform: `translate3d(${tx}px, ${ty}px, 0) scale(${k})`,
              willChange: 'transform',
            }}
          >
            <WelcomeGarden parallaxX={(-0.2 * tx) / k} />

            {/* Wooden garden name sign planted left of Nagi */}
            <div
              aria-hidden="true"
              style={{
                position: 'absolute',
                left: cast.sign.left,
                top: cast.sign.top,
                width: cast.sign.width,
                height: cast.sign.height,
                display: 'flex',
                flexDirection: 'column',
                alignItems: 'center',
                justifyContent: 'flex-end',
                opacity: showSign ? 1 : 0,
                transform: showSign ? 'translate3d(0, 0, 0) scale(1)' : 'translate3d(0, 14px, 0) scale(0.92)',
                transition: still ? 'none' : 'opacity 360ms cubic-bezier(0.05, 0.7, 0.1, 1), transform 420ms cubic-bezier(0.05, 0.7, 0.1, 1)',
                pointerEvents: 'none',
              }}
            >
              <div
                style={{
                  minWidth: cast.sign.width * 0.9,
                  maxWidth: cast.sign.width * 1.35,
                  padding: '3px 7px',
                  borderRadius: 6,
                  background: dark ? '#8a6b52' : '#c4866a',
                  border: `1.5px solid ${dark ? '#6d523d' : '#a86c52'}`,
                  color: '#fff',
                  fontWeight: 600,
                  fontSize: Math.max(10, Math.round(11 * cast.fit)),
                  lineHeight: 1.2,
                  textAlign: 'center',
                  whiteSpace: 'nowrap',
                  overflow: 'hidden',
                  textOverflow: 'ellipsis',
                  boxShadow: '0 2px 6px rgba(0,0,0,0.16)',
                }}
              >
                {first ?? ''}
              </div>
              <div style={{ width: 5, height: Math.max(12, 16 * cast.fit), background: dark ? '#6d523d' : '#8a5a3a', borderRadius: '0 0 3px 3px' }} />
            </div>

            {/* Nagi */}
            <div style={{ position: 'absolute', left: cast.nagi.left, top: cast.nagi.top }}>
              <Nagi width={cast.nagi.width} face={nagiFace} look={nagiLook} interactive draggable={false} />
            </div>

            {/* Floating sensor chips rising during Ritsu's reading step */}
            {ritsuReadProg > 0 && ritsuReadProg < 1 && CHIPS.map((label, i) => {
              const p = clamp((ritsuReadProg - i * 0.16) / 0.56, 0, 1)
              if (p <= 0 || p >= 1) return null
              const op = Math.min(1, p * 4, (1 - p) * 4)
              const x = cast.ritsu.cx + (i - 1) * 28 * cast.fit - p * 34 * cast.fit
              const y = cast.ritsu.bottom - 14 - p * 68 * cast.fit
              return (
                <span
                  key={label}
                  aria-hidden="true"
                  style={{
                    position: 'absolute',
                    left: x,
                    top: y,
                    zIndex: 5,
                    transform: 'translate(-50%, -50%)',
                    opacity: op,
                    padding: '2px 8px',
                    borderRadius: 999,
                    background: 'var(--t-raised)',
                    border: '1px solid var(--t-separator)',
                    color: 'var(--t-tint)',
                    fontSize: '0.72rem',
                    fontWeight: 600,
                    pointerEvents: 'none',
                    whiteSpace: 'nowrap',
                  }}
                >
                  {label}
                </span>
              )
            })}

            {/* Ritsu */}
            <div style={{ position: 'absolute', left: cast.ritsu.left, top: cast.ritsu.top }}>
              <Ritsu
                width={cast.ritsu.width}
                face={ritsuFace}
                look={ritsuLook}
                interactive
                draggable={false}
                onTap={() => {
                  if (step.id === 'ritsu') runRitsuRead()
                  if (step.id === 'water') runWaterBeat()
                }}
                label={step.id === 'water' ? 'Siram tunas lagi' : step.id === 'ritsu' ? 'Baca sensor lagi' : 'Ritsu'}
              />
            </div>

            {/* WaterSprout beside Ritsu */}
            <div style={{ position: 'absolute', left: cast.sprout.left, top: cast.sprout.top, pointerEvents: 'none' }}>
              <WaterSprout
                growth={waterGrowth}
                drops={waterDrops}
                perk={waterPerk}
                width={Math.round(cast.sprout.width)}
                height={Math.round(cast.sprout.height)}
              />
            </div>
          </div>

          {/* Soft canvas fade top/bottom so zoomed edges melt into page */}
          <div aria-hidden="true" style={{ position: 'absolute', inset: '0 0 auto 0', height: 34, background: 'linear-gradient(to bottom, var(--t-canvas), transparent)', pointerEvents: 'none' }} />
          <div aria-hidden="true" style={{ position: 'absolute', inset: 'auto 0 0 0', height: 34, background: 'linear-gradient(to top, var(--t-canvas), transparent)', pointerEvents: 'none' }} />
        </div>

        {/* Speech bubble with tail pointing at active speaker */}
        <section className="tane-nagi-bubble-tail" aria-live="polite" style={{ minHeight: '7.5rem', display: 'grid', alignContent: 'center', gap: '0.4rem' }}>
          <span
            aria-hidden="true"
            style={{
              position: 'absolute',
              top: -8,
              left: tailX,
              width: 16,
              height: 16,
              background: 'var(--t-raised)',
              borderTop: '1px solid var(--t-separator)',
              borderLeft: '1px solid var(--t-separator)',
              transform: 'translateX(-50%) rotate(45deg)',
              transition: still ? 'none' : 'left 320ms cubic-bezier(0.05, 0.7, 0.1, 1)',
            }}
          />
          <h1 className="tane-title1" key={step.id}>{headline}</h1>
          <p className="tane-subhead" style={{ color: 'var(--t-secondary)' }}>{step.body}</p>
        </section>

        {/* Name field opens cleanly on Step 3 */}
        {step.id === 'name' && (
          <label className="miro-field" style={{ display: 'grid', gap: '0.35rem' }}>
            <span className="tane-footnote" style={{ fontWeight: 600 }}>Nama panggilan</span>
            <input
              type="text"
              autoComplete="name"
              maxLength={40}
              placeholder="Contoh: Maliq"
              value={name}
              onFocus={() => setNameFocused(true)}
              onBlur={() => setNameFocused(false)}
              onChange={e => setName(e.target.value)}
              onKeyDown={e => { if (e.key === 'Enter' && canGo) goNext() }}
              style={{
                borderRadius: '1rem',
                padding: '0.8rem 1rem',
                background: 'var(--t-raised)',
                border: '1px solid var(--t-separator)',
                color: 'var(--t-ink)',
                fontSize: '1rem',
              }}
            />
          </label>
        )}

        {/* Primary CTA */}
        <button
          type="button"
          className="tane-btn tane-btn-primary tane-btn-full"
          disabled={!canGo}
          onClick={goNext}
          style={{ minHeight: '3.25rem' }}
        >
          {index < STEPS.length - 1 ? 'Lanjut' : 'Mulai'}
        </button>
      </div>
    </main>
  )
}
