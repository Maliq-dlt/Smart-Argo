import { useEffect, useRef, useState } from 'react'
import type { Face } from '../../lib/taneDomain'
import { NAGI_PEEK, NAGI_RATIO, RITSU_RATIO, useIsDarkTheme, useReducedMotion } from '../../lib/taneHooks'

/* Exact SVG paths and colors from android/app/src/main/java/id/smartagro/app/Mascots.kt */
const NAGI_FACE = 'M72 132 C72 104 94 92 120 92 C146 92 168 104 168 132 C168 162 148 180 120 180 C92 180 72 162 72 132 Z'
const HAT_LEFT = 'M34 112 Q120 136 206 106 L120 52 Z'
const HAT_RIGHT = 'M120 52 L206 106 Q164 122 120 124 Z'
const HAT_WEAVE = 'M120 52 L82 120 M120 52 L158 121 M120 52 L101 123'
const HAT_BRIM = 'M40 113 Q120 135 200 108'
const SPROUT_STEM = 'M120 53 C120 46 121 41 124 36'
const SPROUT_LEFT = 'M123 38 C113 29 103 31 99 38 C107 43 116 43 123 38 Z'
const SPROUT_RIGHT = 'M124 36 C129 25 140 22 147 27 C143 36 133 40 124 36 Z'

const DROP = 'M124 34 C138 66 178 96 178 138 C178 172 152 194 120 194 C88 194 62 172 62 138 C62 100 100 70 124 34 Z'
const DROP_DEEP = 'M64 150 C72 178 98 194 120 194 C150 194 172 176 177 148 C150 166 92 168 64 150 Z'
const DROP_SHINE = 'M86 116 C93 96 107 81 120 67'

interface Pose {
  open: number
  w: number
  h: number
  dx: number
  dy: number
  brow: number
  arcEnd: number
  arcMid: number
  lift: number
  tilt: number
  stretch: number
  hat: number
}

interface MascotInk {
  face: string; eye: string; hatA: string; hatB: string; weave: string; brim: string; stem: string
  leafA: string; leafB: string; drop: string; dropDeep: string; shine: string; shadow: string
}

const LIGHT_INK: MascotInk = {
  face: '#1b2a20', eye: '#f3f5ee', hatA: '#2f5a3c', hatB: '#3c6a47', weave: 'rgba(75,122,69,0.75)',
  brim: '#c3df95', stem: '#4d7a3e', leafA: '#6e9a52', leafB: '#c3df95',
  drop: '#2e6e84', dropDeep: '#245a6c', shine: '#9cc3cf', shadow: 'rgba(24,33,27,0.12)',
}

const DARK_INK: MascotInk = {
  face: '#4a574e', eye: '#f3f5ee', hatA: '#7e9c78', hatB: '#90ae89', weave: 'rgba(179,203,168,0.75)',
  brim: '#e4f2c9', stem: '#9db78e', leafA: '#a9c495', leafB: '#e4f2c9',
  drop: '#5a9bb2', dropDeep: '#477f94', shine: '#c6e2ea', shadow: 'rgba(0,0,0,0.40)',
}

const lerp = (a: number, b: number, t: number) => a + (b - a) * t
const easeInOut = (t: number) => (t < 0.5 ? 2 * t * t : 1 - Math.pow(-2 * t + 2, 2) / 2)

function baseEyes(face: Face): Pose {
  const base: Pose = { open: 1, w: 11, h: 19, dx: 0, dy: 0, brow: 0, arcEnd: 2, arcMid: 2, lift: 0, tilt: 0, stretch: 1, hat: 0 }
  switch (face) {
    case 'happy': return { ...base, open: 0, arcEnd: 4, arcMid: -9 }
    case 'sad': return { ...base, h: 16, dy: 3, brow: -1 }
    case 'closed':
    case 'hidden': return { ...base, open: 0, arcEnd: 0, arcMid: 7 }
    case 'surprised': return { ...base, w: 14, h: 23 }
    case 'focus':
    case 'peek': return { ...base, h: 12, dx: 4, dy: 2 }
    case 'worried': return { ...base, h: 18, dy: 1, brow: 1 }
    default: return base
  }
}

function nagiPose(face: Face): Pose {
  const e = baseEyes(face)
  return {
    ...e,
    lift: face === 'happy' ? -5 : face === 'sad' ? 3 : face === 'surprised' ? -2 : 0,
    tilt: face === 'happy' ? -7 : face === 'sad' ? 8 : face === 'closed' ? 4 : face === 'worried' ? 5 : face === 'focus' ? 3 : face === 'peek' ? -5 : 0,
    stretch: face === 'surprised' ? 1.05 : face === 'sad' ? 0.96 : 1,
    hat: face === 'hidden' ? 28 : face === 'peek' ? 6 : 0,
  }
}

function ritsuPose(face: Face): Pose {
  const e = baseEyes(face)
  return {
    ...e,
    lift: face === 'happy' ? -6 : face === 'sad' ? 4 : face === 'surprised' ? -3 : 0,
    tilt: face === 'focus' || face === 'peek' ? 5 : face === 'worried' ? -4 : 0,
    stretch: face === 'happy' ? 1.03 : face === 'sad' ? 0.93 : face === 'surprised' ? 1.07 : face === 'closed' || face === 'hidden' ? 0.97 : 1,
  }
}

function lerpPose(a: Pose, b: Pose, t: number): Pose {
  return {
    open: lerp(a.open, b.open, t), w: lerp(a.w, b.w, t), h: lerp(a.h, b.h, t),
    dx: lerp(a.dx, b.dx, t), dy: lerp(a.dy, b.dy, t), brow: lerp(a.brow, b.brow, t),
    arcEnd: lerp(a.arcEnd, b.arcEnd, t), arcMid: lerp(a.arcMid, b.arcMid, t),
    lift: lerp(a.lift, b.lift, t), tilt: lerp(a.tilt, b.tilt, t),
    stretch: lerp(a.stretch, b.stretch, t), hat: lerp(a.hat, b.hat, t),
  }
}

function renderEye(cx: number, cy: number, p: Pose, dx: number, dy: number, right: boolean, eyeColor: string, faceColor: string) {
  const x = cx + dx
  const y = cy + dy
  const openH = lerp(4.5, p.h, p.open)
  const radius = Math.min(p.w, openH) / 2
  const side = (p.brow < 0 ? 1 : -1) * (right ? 1 : -1)
  const drop = p.brow < 0 ? 14 : 13
  const depth = Math.abs(p.brow)
  return (
    <g>
      {p.open > 0.01 && (
        <rect
          x={x - p.w / 2}
          y={y - openH / 2}
          width={p.w}
          height={openH}
          rx={radius}
          ry={radius}
          fill={eyeColor}
          opacity={Math.min(1, p.open * 2)}
        />
      )}
      {p.open < 0.99 && (
        <path
          d={`M${x - 6} ${y + p.arcEnd} Q${x} ${y + p.arcMid} ${x + 6} ${y + p.arcEnd}`}
          fill="none"
          stroke={eyeColor}
          strokeWidth="4.5"
          strokeLinecap="round"
          opacity={Math.min(1, (1 - p.open) * 2)}
        />
      )}
      {depth > 0.01 && (
        <path
          d={`M${x + side * 9} ${cy - 12} L${x - side * 4} ${cy - 12} L${x + side * 9} ${cy - 12 + drop * depth} Z`}
          fill={faceColor}
        />
      )}
    </g>
  )
}

interface MascotProps {
  width?: number
  className?: string
  face?: Face
  look?: number | null
  lookY?: number | null
  interactive?: boolean
  draggable?: boolean
  peeking?: boolean
  label?: string
  onTap?: () => void
  onDoubleTap?: () => void
}

function useMascotAnimation(targetPose: Pose, look: number | null, lookY: number | null, still: boolean) {
  const [pose, setPose] = useState<Pose>(targetPose)
  const [gaze, setGaze] = useState<{ x: number; y: number }>({ x: (look ?? 0) * 5, y: 0 })
  const [blink, setBlink] = useState(0)

  const fromPose = useRef(targetPose)
  const currentPose = useRef(targetPose)
  const toPose = useRef(targetPose)
  const startMs = useRef(0)

  useEffect(() => {
    if (still) {
      currentPose.current = targetPose
      toPose.current = targetPose
      setPose(targetPose)
      return
    }
    fromPose.current = currentPose.current
    toPose.current = targetPose
    startMs.current = performance.now()
    let raf = 0
    const step = (now: number) => {
      const t = Math.min(1, (now - startMs.current) / 320)
      const next = lerpPose(fromPose.current, toPose.current, easeInOut(t))
      currentPose.current = next
      setPose(next)
      if (t < 1) raf = requestAnimationFrame(step)
    }
    raf = requestAnimationFrame(step)
    return () => cancelAnimationFrame(raf)
  }, [targetPose, still])

  const targetGx = look === null ? null : look * 5
  const targetGy = lookY === null ? null : (lookY < 0 ? lookY * 3.2 : lookY * 4.2)
  const gazeRef = useRef(gaze)
  useEffect(() => {
    const endX = targetGx ?? currentPose.current.dx
    const endY = targetGy ?? currentPose.current.dy
    if (still) {
      gazeRef.current = { x: endX, y: endY }
      setGaze(gazeRef.current)
      return
    }
    const startX = gazeRef.current.x, startY = gazeRef.current.y
    const t0 = performance.now()
    let raf = 0
    const step = (now: number) => {
      const t = Math.min(1, (now - t0) / 220)
      const e = easeInOut(t)
      const next = { x: lerp(startX, endX, e), y: lerp(startY, endY, e) }
      gazeRef.current = next
      setGaze(next)
      if (t < 1) raf = requestAnimationFrame(step)
    }
    raf = requestAnimationFrame(step)
    return () => cancelAnimationFrame(raf)
  }, [targetGx, targetGy, still])

  // Natural eased blink (110ms close, 160ms open, every 3.5-6.5s; disabled on reduced motion)
  useEffect(() => {
    if (still) { setBlink(0); return }
    let live = true
    let timer = 0
    let raf = 0
    const runBlink = (count: number) => {
      const t0 = performance.now()
      const frame = (now: number) => {
        if (!live) return
        const dt = now - t0
        if (dt < 110) {
          setBlink(dt / 110)
          raf = requestAnimationFrame(frame)
        } else if (dt < 270) {
          setBlink(1 - (dt - 110) / 160)
          raf = requestAnimationFrame(frame)
        } else {
          setBlink(0)
          if (count > 1) timer = window.setTimeout(() => runBlink(count - 1), 90)
          else schedule()
        }
      }
      raf = requestAnimationFrame(frame)
    }
    const schedule = () => {
      timer = window.setTimeout(() => {
        if (!live) return
        runBlink(Math.random() < 0.2 ? 2 : 1)
      }, 3200 + Math.random() * 3300)
    }
    schedule()
    return () => { live = false; window.clearTimeout(timer); cancelAnimationFrame(raf) }
  }, [still])

  const finalPose = blink > 0 ? { ...pose, h: lerp(pose.h, 2.5, blink) } : pose
  return { pose: finalPose, dx: targetGx === null ? finalPose.dx : gaze.x, dy: targetGy === null ? finalPose.dy : gaze.y }
}

function useMascotInteraction(interactive: boolean, draggable: boolean, still: boolean, onTap?: () => void, onDoubleTap?: () => void) {
  const [cheer, setCheer] = useState(false)
  const [pull, setPull] = useState({ x: 0, y: 0 })
  const [held, setHeld] = useState(false)
  const dragOrigin = useRef<{ x: number; y: number } | null>(null)
  const dragged = useRef(false)
  const cheerTimer = useRef(0)
  const tapTimer = useRef(0)
  const tapCount = useRef(0)

  const triggerCheer = () => {
    setCheer(true)
    window.clearTimeout(cheerTimer.current)
    cheerTimer.current = window.setTimeout(() => setCheer(false), 900)
  }

  useEffect(() => () => {
    window.clearTimeout(cheerTimer.current)
    window.clearTimeout(tapTimer.current)
  }, [])

  const handlers = !interactive ? {} : {
    onClick: () => {
      if (dragged.current) { dragged.current = false; return }
      triggerCheer()
      if (!onDoubleTap) {
        onTap?.()
        return
      }
      tapCount.current += 1
      if (tapCount.current === 2) {
        window.clearTimeout(tapTimer.current)
        tapCount.current = 0
        onDoubleTap()
      } else {
        tapTimer.current = window.setTimeout(() => {
          tapCount.current = 0
          onTap?.()
        }, 240)
      }
    },
    onKeyDown: (e: React.KeyboardEvent) => {
      if (e.key === 'Enter' || e.key === ' ') {
        e.preventDefault()
        triggerCheer()
        onTap?.()
      }
    },
    onPointerDown: (e: React.PointerEvent<SVGSVGElement>) => {
      if (!draggable || still) return
      e.currentTarget.setPointerCapture(e.pointerId)
      dragOrigin.current = { x: e.clientX, y: e.clientY }
      dragged.current = false
    },
    onPointerMove: (e: React.PointerEvent<SVGSVGElement>) => {
      if (!dragOrigin.current || !draggable || still) return
      const dx = e.clientX - dragOrigin.current.x
      const dy = e.clientY - dragOrigin.current.y
      if (Math.hypot(dx, dy) > 5) { dragged.current = true; setHeld(true) }
      const limit = 44
      setPull({ x: (dx * limit) / (limit + Math.abs(dx)), y: (dy * limit) / (limit + Math.abs(dy)) })
    },
    onPointerUp: () => { dragOrigin.current = null; setHeld(false); setPull({ x: 0, y: 0 }) },
    onPointerCancel: () => { dragOrigin.current = null; setHeld(false); setPull({ x: 0, y: 0 }) },
  }

  return { cheer: cheer || held, pull, held, handlers }
}

/** Nagi: dark friendly face under a sprouting caping. */
export function Nagi({
  width = 84,
  className = '',
  face = 'neutral',
  look = null,
  lookY = null,
  interactive = false,
  draggable = true,
  peeking = false,
  label = 'Nagi',
  onTap,
  onDoubleTap,
}: MascotProps) {
  const dark = useIsDarkTheme()
  const still = useReducedMotion()
  const ink = dark ? DARK_INK : LIGHT_INK
  const { cheer, pull, held, handlers } = useMascotInteraction(interactive, draggable, still, onTap, onDoubleTap)
  const shownFace: Face = cheer ? 'happy' : face
  const target = nagiPose(shownFace)
  const { pose, dx, dy } = useMascotAnimation(target, look, lookY, still)
  const height = Math.round(width / NAGI_RATIO)
  const viewH = peeking ? 174 * NAGI_PEEK : 174

  return (
    <svg
      className={`tane-mascot ${className}`}
      style={{
        width,
        height: peeking ? Math.round(height * NAGI_PEEK) : height,
        overflow: 'visible',
        transform: pull.x || pull.y ? `translate3d(${pull.x}px, ${pull.y}px, 0)` : undefined,
        transition: held ? 'none' : 'transform 360ms cubic-bezier(0.05, 0.7, 0.1, 1)',
        cursor: interactive ? 'pointer' : undefined,
        userSelect: 'none',
        touchAction: draggable && interactive ? 'none' : undefined,
      }}
      viewBox={`26 16 188 ${viewH}`}
      role={interactive ? 'button' : 'img'}
      tabIndex={interactive ? 0 : undefined}
      aria-label={label}
      {...handlers}
    >
      {peeking && (
        <defs>
          <clipPath id="nagi-peek-clip">
            <rect x="-180" y="-180" width="600" height={16 + viewH + 180} />
          </clipPath>
        </defs>
      )}
      <g clipPath={peeking ? 'url(#nagi-peek-clip)' : undefined}>
        {!peeking && <ellipse cx="120" cy="183" rx="36" ry="4" fill={ink.shadow} />}
        <g transform={`translate(0 ${pose.lift}) translate(120 180) scale(1 ${pose.stretch}) translate(-120 -180)`}>
          <path d={NAGI_FACE} fill={ink.face} />
          {renderEye(104.5, 135.5, pose, dx, dy, false, ink.eye, ink.face)}
          {renderEye(133.5, 133.5, pose, dx, dy, true, ink.eye, ink.face)}
          <g transform={`translate(0 ${pose.hat}) rotate(${pose.tilt} 120 118)`}>
            <path d={HAT_LEFT} fill={ink.hatA} />
            <path d={HAT_RIGHT} fill={ink.hatB} />
            <path d={HAT_WEAVE} fill="none" stroke={ink.weave} strokeWidth="1.6" />
            <path d={HAT_BRIM} fill="none" stroke={ink.brim} strokeWidth="3" strokeLinecap="round" />
            <path d={SPROUT_STEM} fill="none" stroke={ink.stem} strokeWidth="3.2" strokeLinecap="round" />
            <path d={SPROUT_LEFT} fill={ink.leafA} />
            <path d={SPROUT_RIGHT} fill={ink.leafB} />
          </g>
        </g>
      </g>
    </svg>
  )
}

/** Ritsu: water drop with gentle eyes who reads sensor data and waters sprouts. */
export function Ritsu({
  width = 58,
  className = '',
  face = 'neutral',
  look = null,
  lookY = null,
  interactive = false,
  draggable = true,
  label = 'Ritsu',
  onTap,
  onDoubleTap,
}: MascotProps) {
  const dark = useIsDarkTheme()
  const still = useReducedMotion()
  const ink = dark ? DARK_INK : LIGHT_INK
  const { cheer, pull, held, handlers } = useMascotInteraction(interactive, draggable, still, onTap, onDoubleTap)
  const shownFace: Face = cheer ? 'happy' : face
  const target = ritsuPose(shownFace)
  const { pose, dx, dy } = useMascotAnimation(target, look, lookY, still)
  const height = Math.round(width / RITSU_RATIO)
  const shineOpacity = 0.75 + 0.35 * Math.min(0, pose.brow)

  return (
    <svg
      className={`tane-mascot ${className}`}
      style={{
        width,
        height,
        overflow: 'visible',
        transform: pull.x || pull.y ? `translate3d(${pull.x}px, ${pull.y}px, 0)` : undefined,
        transition: held ? 'none' : 'transform 360ms cubic-bezier(0.05, 0.7, 0.1, 1)',
        cursor: interactive ? 'pointer' : undefined,
        userSelect: 'none',
        touchAction: draggable && interactive ? 'none' : undefined,
      }}
      viewBox="44 14 152 190"
      role={interactive ? 'button' : 'img'}
      tabIndex={interactive ? 0 : undefined}
      aria-label={label}
      {...handlers}
    >
      <ellipse cx="120" cy="196" rx="36" ry="4" fill={ink.shadow} />
      <g transform={`translate(0 ${pose.lift}) rotate(${pose.tilt} 120 194) translate(120 194) scale(${2 - pose.stretch} ${pose.stretch}) translate(-120 -194)`}>
        <path d={DROP} fill={ink.drop} />
        <path d={DROP_DEEP} fill={ink.dropDeep} />
        <path d={DROP_SHINE} fill="none" stroke={ink.shine} strokeWidth="5" strokeLinecap="round" opacity={shineOpacity} />
        <circle cx="84" cy="134" r="4.5" fill={ink.shine} opacity="0.6" />
        {renderEye(117.5, 136, pose, dx, dy, false, ink.eye, ink.drop)}
        {renderEye(142.5, 134, pose, dx, dy, true, ink.eye, ink.drop)}
      </g>
    </svg>
  )
}
