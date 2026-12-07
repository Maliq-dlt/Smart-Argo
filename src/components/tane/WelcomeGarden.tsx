import { useEffect, useRef } from 'react'
import { useIsDarkTheme, useReducedMotion } from '../../lib/taneHooks'

/* Exact living garden behind Nagi & Ritsu from android/app/src/main/java/id/smartagro/app/WelcomeGarden.kt */

const SPROUTS = [
  { layer: 0, x: 0.30, size: 0.7 },
  { layer: 0, x: 0.74, size: 0.75 },
  { layer: 1, x: 0.09, size: 1.0 },
  { layer: 1, x: 0.24, size: 0.85 },
  { layer: 1, x: 0.86, size: 1.0 },
  { layer: 2, x: 0.04, size: 1.15 },
  { layer: 2, x: 0.95, size: 1.1 },
]

const HILLS: [number, number, number, number][] = [
  [92, 30, 1.1, 0.15],
  [60, 20, 0.8, 0.55],
  [24, 12, 1.3, 0.3],
]

function ridge(layer: number, x: number, w: number, h: number): number {
  const [base, amp, waves, phase] = HILLS[layer]
  return h - (base + amp * (0.5 + 0.5 * Math.sin(2 * Math.PI * ((x / w) * waves + phase))))
}

function mixHex(a: string, b: string, t: number): string {
  const parse = (hex: string) => [parseInt(hex.slice(1, 3), 16), parseInt(hex.slice(3, 5), 16), parseInt(hex.slice(5, 7), 16)]
  const ca = parse(a), cb = parse(b)
  const r = Math.round(ca[0] + (cb[0] - ca[0]) * t)
  const g = Math.round(ca[1] + (cb[1] - ca[1]) * t)
  const bl = Math.round(ca[2] + (cb[2] - ca[2]) * t)
  return `rgb(${r} ${g} ${bl})`
}

function drawSprout(
  ctx: CanvasRenderingContext2D,
  bx: number,
  by: number,
  scale: number,
  grown: number,
  angleDeg: number,
  stem: string,
  leafA: string,
  leafB: string,
  flower?: string,
  heart?: string,
) {
  ctx.save()
  ctx.translate(bx, by)
  ctx.rotate((angleDeg * Math.PI) / 180)
  const topY = -(8 + 12 * grown) * scale
  ctx.strokeStyle = stem
  ctx.lineWidth = 2.2 * scale
  ctx.lineCap = 'round'
  ctx.beginPath()
  ctx.moveTo(0, 0)
  ctx.lineTo(0, topY)
  ctx.stroke()

  const len = (5 + 5 * grown) * scale
  ctx.save()
  ctx.translate(0, topY)
  ctx.rotate((-32 * Math.PI) / 180)
  ctx.fillStyle = leafA
  ctx.beginPath()
  ctx.ellipse(len / 2, 0, len / 2, len * 0.22, 0, 0, Math.PI * 2)
  ctx.fill()
  ctx.restore()

  ctx.save()
  ctx.translate(0, topY)
  ctx.rotate((212 * Math.PI) / 180)
  ctx.fillStyle = leafB
  ctx.beginPath()
  ctx.ellipse(len / 2, 0, len / 2, len * 0.22, 0, 0, Math.PI * 2)
  ctx.fill()
  ctx.restore()

  if (flower && heart && grown > 0.9) {
    const k = Math.min(1, (grown - 0.9) / 0.1)
    const budY = topY - 2.5 * scale
    ctx.fillStyle = flower
    for (let j = 0; j < 5; j++) {
      const a = (2 * Math.PI * j) / 5
      ctx.beginPath()
      ctx.arc(Math.cos(a) * 2.6 * scale * k, budY + Math.sin(a) * 2.6 * scale * k, 2.4 * scale * k, 0, Math.PI * 2)
      ctx.fill()
    }
    ctx.fillStyle = heart
    ctx.beginPath()
    ctx.arc(0, budY, 1.6 * scale * k, 0, Math.PI * 2)
    ctx.fill()
  }
  ctx.restore()
}

export function WelcomeGarden({
  className = '',
  parallaxX = 0,
  onNotice,
}: {
  className?: string
  parallaxX?: number
  onNotice?: (dir: -1 | 1) => void
}) {
  const canvasRef = useRef<HTMLCanvasElement>(null)
  const dark = useIsDarkTheme()
  const still = useReducedMotion()
  const kicks = useRef(SPROUTS.map(() => ({ value: 0, vel: 0 })))
  const parallaxRef = useRef(parallaxX)
  parallaxRef.current = parallaxX

  useEffect(() => {
    const canvas = canvasRef.current
    if (!canvas) return
    const ctx = canvas.getContext('2d')
    if (!ctx) return

    const hour = new Date().getHours() + new Date().getMinutes() / 60
    const colors = dark
      ? { canvas: '#111210', soft: '#2a2d27', raised: '#222420', ink: '#eceeec', tertiary: '#7a8177', sun: '#d6bc82', warn: '#d8907a', leaf: '#8fa582', leaf2: '#a9bc9c' }
      : { canvas: '#ecefe7', soft: '#e3e8d8', raised: '#ffffff', ink: '#18211b', tertiary: '#8a948c', sun: '#b8860b', warn: '#b84a33', leaf: '#4d7a3e', leaf2: '#6e9a52' }

    const startTime = performance.now()
    let lastTime = startTime
    let raf = 0

    const draw = (now: number) => {
      const rect = canvas.getBoundingClientRect()
      const dpr = Math.min(window.devicePixelRatio || 1, 2)
      const w = Math.max(1, rect.width)
      const h = Math.max(1, rect.height)
      if (canvas.width !== Math.round(w * dpr) || canvas.height !== Math.round(h * dpr)) {
        canvas.width = Math.round(w * dpr)
        canvas.height = Math.round(h * dpr)
      }
      const dt = Math.min(0.05, (now - lastTime) / 1000)
      lastTime = now
      // Critically damped decay for tapped sprout kicks (omega = 6)
      for (const k of kicks.current) {
        if (Math.abs(k.value) > 0.001 || Math.abs(k.vel) > 0.001) {
          const e = Math.exp(-6 * dt)
          const x = (k.value + (k.vel + 6 * k.value) * dt) * e
          k.vel = (k.vel - 6 * (k.vel + 6 * k.value) * dt) * e
          k.value = x
        } else {
          k.value = 0; k.vel = 0
        }
      }

      const t = still ? 0 : ((now - startTime) % 90_000) / 90_000
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
      ctx.clearRect(0, 0, w, h)

      const sky = Math.max(80, h - 110)
      const bgGrad = ctx.createLinearGradient(0, 0, 0, h)
      bgGrad.addColorStop(0, dark ? 'rgba(26,27,25,0)' : 'rgba(251,252,249,0)')
      bgGrad.addColorStop(1, dark ? 'rgba(42,45,39,0.45)' : 'rgba(227,232,216,0.58)')
      ctx.fillStyle = bgGrad
      ctx.fillRect(0, 0, w, h)

      // Sun or moon + static stars
      const day = hour >= 6 && hour <= 18
      const f = day ? (hour - 6) / 12 : ((hour + 6) % 24) / 12
      const arc = Math.sin(Math.PI * f)
      const cx = w * (0.12 + 0.76 * f)
      const cy = sky - (sky - 28) * arc
      if (day) {
        const low = Math.max(0, Math.min(1, 1 - arc / 0.4))
        const sunBase = mixHex(colors.sun, colors.raised, dark ? 0.2 : 0.55)
        const sunColor = low > 0 ? mixHex(colors.sun, colors.warn, 0.25 * low) : sunBase
        const glow = ctx.createRadialGradient(cx, cy, 4, cx, cy, 54)
        glow.addColorStop(0, dark ? 'rgba(214,188,130,0.34)' : 'rgba(220,180,90,0.34)')
        glow.addColorStop(1, 'rgba(214,188,130,0)')
        ctx.fillStyle = glow
        ctx.beginPath()
        ctx.arc(cx, cy, 54, 0, Math.PI * 2)
        ctx.fill()
        ctx.fillStyle = sunColor
        ctx.beginPath()
        ctx.arc(cx, cy, 13, 0, Math.PI * 2)
        ctx.fill()
      } else {
        const moonColor = dark ? mixHex(colors.ink, colors.canvas, 0.1) : mixHex(colors.tertiary, colors.canvas, 0.25)
        ctx.fillStyle = moonColor
        ctx.globalAlpha = 0.5
        for (let i = 0; i < 9; i++) {
          const sx = (((i * 37 + 11) % 100) / 100) * w
          const sy = 14 + (((i * 53 + 7) % 100) / 100) * Math.max(1, sky - 40)
          ctx.beginPath()
          ctx.arc(sx, sy, i % 3 === 0 ? 1.6 : 1.1, 0, Math.PI * 2)
          ctx.fill()
        }
        ctx.globalAlpha = 0.16
        ctx.beginPath()
        ctx.arc(cx, cy, 26, 0, Math.PI * 2)
        ctx.fill()
        ctx.globalAlpha = 1
        ctx.beginPath()
        ctx.arc(cx, cy, 11, 0, Math.PI * 2)
        ctx.fill()
        ctx.fillStyle = colors.canvas
        ctx.beginPath()
        ctx.arc(cx + 5.3, cy - 3.1, 9.9, 0, Math.PI * 2)
        ctx.fill()
      }

      // Two calm clouds
      ctx.fillStyle = dark ? 'rgba(34,36,32,0.55)' : 'rgba(255,255,255,0.88)'
      const clouds: [number, number, number, number][] = [
        [0.06, 0.22, 1.0, 1.4],
        [0.6, 0.42, 0.72, 2.8],
      ]
      for (const [x0, y, s, laps] of clouds) {
        const cw = Math.min(180, w * 0.3) * s
        const x = (((x0 + t * laps) % 1.4) - 0.2) * w
        const ccy = 16 + Math.max(1, sky - 16) * y
        ctx.beginPath()
        ctx.arc(x + cw * 0.2, ccy, cw * 0.2, 0, Math.PI * 2)
        ctx.arc(x + cw * 0.45, ccy - cw * 0.09, cw * 0.27, 0, Math.PI * 2)
        ctx.arc(x + cw * 0.72, ccy + cw * 0.02, cw * 0.18, 0, Math.PI * 2)
        ctx.roundRect(x + cw * 0.02, ccy, cw * 0.9, cw * 0.2, cw * 0.1)
        ctx.fill()
      }

      // Three hills back to front + sprouts
      const hillColors = [
        mixHex(colors.canvas, colors.leaf2, dark ? 0.16 : 0.22),
        mixHex(colors.canvas, colors.leaf2, dark ? 0.24 : 0.34),
        mixHex(colors.canvas, colors.leaf, dark ? 0.3 : 0.42),
      ]
      ctx.save()
      ctx.translate(parallaxRef.current, 0)
      for (let layer = 0; layer < 3; layer++) {
        ctx.fillStyle = hillColors[layer]
        ctx.beginPath()
        ctx.moveTo(-60, h)
        for (let k = -4; k <= 52; k++) {
          const x = (w * k) / 48
          ctx.lineTo(x, ridge(layer, x, w, h))
        }
        ctx.lineTo(w + 60, h)
        ctx.closePath()
        ctx.fill()

        SPROUTS.forEach((sp, i) => {
          if (sp.layer !== layer) return
          const sx = sp.x * w
          const angle = Math.sin(2 * Math.PI * (t * 18 + i * 0.137)) * 3 + kicks.current[i].value * 16
          const fade = (2 - layer) * 0.22
          const stem = mixHex(colors.leaf, colors.canvas, fade * 0.7)
          const lA = mixHex(colors.leaf2, colors.canvas, fade * 0.7)
          const lB = mixHex(colors.leaf, colors.canvas, fade * 0.8)
          drawSprout(ctx, sx, ridge(layer, sx, w, h) + 2, sp.size, 1, angle, stem, lA, lB)
        })
      }
      ctx.restore()

      if (!still) raf = requestAnimationFrame(draw)
    }

    raf = requestAnimationFrame(draw)
    return () => cancelAnimationFrame(raf)
  }, [dark, still])

  const handleTap = (e: React.MouseEvent<HTMLCanvasElement>) => {
    const rect = e.currentTarget.getBoundingClientRect()
    const x = e.clientX - rect.left
    const y = e.clientY - rect.top
    let best = 0, bestDist = Number.POSITIVE_INFINITY
    SPROUTS.forEach((sp, i) => {
      const sx = sp.x * rect.width
      const sy = ridge(sp.layer, sx, rect.width, rect.height)
      const dist = Math.abs(sx - x) + Math.abs(sy - y)
      if (dist < bestDist) { bestDist = dist; best = i }
    })
    const side = x < SPROUTS[best].x * rect.width ? 1 : -1
    if (!still) {
      kicks.current[best].value = side
      kicks.current[best].vel = 0
    }
    onNotice?.(x < rect.width / 2 - 40 ? -1 : 1)
  }

  return (
    <canvas
      ref={canvasRef}
      className={`tane-welcome-garden ${className}`}
      style={{ position: 'absolute', inset: 0, width: '100%', height: '100%', cursor: 'pointer' }}
      onClick={handleTap}
      aria-hidden="true"
    />
  )
}

/** Sprout beside Ritsu that grows and flowers as Ritsu waters it with 3 curved drops. */
export function WaterSprout({
  growth,
  drops,
  perk,
  width = 34,
  height = 60,
}: {
  growth: number
  drops: number
  perk: number
  width?: number
  height?: number
}) {
  const ref = useRef<HTMLCanvasElement>(null)
  const dark = useIsDarkTheme()

  useEffect(() => {
    const canvas = ref.current
    if (!canvas) return
    const ctx = canvas.getContext('2d')
    if (!ctx) return
    const dpr = Math.min(window.devicePixelRatio || 1, 2)
    canvas.width = Math.round(width * dpr)
    canvas.height = Math.round(height * dpr)
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
    ctx.clearRect(0, 0, width, height)

    const soil = dark ? 'rgba(56,45,37,0.85)' : 'rgba(78,59,44,0.8)'
    const leaf = dark ? '#8fa582' : '#4d7a3e'
    const leaf2 = dark ? '#a9bc9c' : '#6e9a52'
    const flower = dark ? '#eceeec' : '#ffffff'
    const sun = dark ? '#d6bc82' : '#b8860b'
    const water = dark ? '#8fb3c0' : '#2e6e84'

    const bx = width * 0.5
    const by = height - 4
    ctx.fillStyle = soil
    ctx.beginPath()
    ctx.ellipse(bx, by, 10, 3, 0, 0, Math.PI * 2)
    ctx.fill()

    drawSprout(ctx, bx, by, 1.15, growth, -6 * perk, leaf, leaf2, leaf, flower, sun)

    if (drops > 0 && drops < 1) {
      const fx = -6, fy = height - 46
      const tx = bx - 2, ty = by - (10 + 12 * growth)
      for (let i = 0; i < 3; i++) {
        const q = Math.max(0, Math.min(1, (drops - i * 0.18) / 0.64))
        if (q <= 0 || q >= 1) continue
        const x = fx + (tx - fx) * q
        const y = fy + (ty - fy) * q * q - 10 * Math.sin(Math.PI * q)
        ctx.fillStyle = water
        ctx.globalAlpha = Math.min(1, q * 6, (1 - q) * 6)
        ctx.beginPath()
        ctx.arc(x, y, 2.6, 0, Math.PI * 2)
        ctx.fill()
      }
      ctx.globalAlpha = 1
    }
  }, [growth, drops, perk, width, height, dark])

  return <canvas ref={ref} style={{ width, height, overflow: 'visible', flex: 'none' }} aria-hidden="true" />
}
