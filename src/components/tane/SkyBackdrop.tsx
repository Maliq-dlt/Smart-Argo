import { useEffect, useRef } from 'react'
import { Cloud, CloudLightning, CloudRain, CloudSun, Moon, Sun } from '@phosphor-icons/react'
import { conditionLabel } from '../../lib/taneDomain'
import { SKY_SPEC, useReducedMotion, type SkyKind } from '../../lib/taneHooks'

export function SkyBackdrop({ sky, condition }: { sky: SkyKind; condition: string | null }) {
  const ref = useRef<HTMLCanvasElement>(null)
  const still = useReducedMotion()
  const raining = sky === 'rain' || condition === 'hujan' || condition === 'badai'
  const cloudy = raining || sky === 'cloud' || condition === 'berawan' || condition === 'mendung'

  useEffect(() => {
    const canvas = ref.current
    if (!canvas) return
    const ctx = canvas.getContext('2d')
    if (!ctx) return
    const spec = SKY_SPEC[sky]
    const t0 = performance.now()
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
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
      const grad = ctx.createLinearGradient(0, 0, 0, h)
      grad.addColorStop(0, spec.top)
      grad.addColorStop(1, spec.bottom)
      ctx.fillStyle = grad
      ctx.fillRect(0, 0, w, h)

      const minDim = Math.min(w, h)
      if (sky === 'night' && !raining) {
        for (let i = 0; i < 26; i++) {
          const sx = (((i * 73 + 17) % 100) / 100) * w
          const sy = (((i * 41 + 9) % 60) / 100) * h
          ctx.fillStyle = `rgba(255,255,255,${i % 3 === 0 ? 0.7 : 0.45})`
          ctx.beginPath()
          ctx.arc(sx, sy, i % 5 === 0 ? 1.8 : 1.1, 0, Math.PI * 2)
          ctx.fill()
        }
        const mx = w * 0.8, my = h * 0.22, mr = minDim * 0.07
        ctx.fillStyle = 'rgba(243,239,217,0.22)'
        ctx.beginPath(); ctx.arc(mx, my, mr * 2.6, 0, Math.PI * 2); ctx.fill()
        ctx.fillStyle = '#f3efd9'
        ctx.beginPath(); ctx.arc(mx, my, mr, 0, Math.PI * 2); ctx.fill()
      } else if (sky === 'day' || sky === 'dawn' || sky === 'dusk') {
        const sx = w * 0.82, sy = h * 0.2
        const color = sky === 'day' ? '#fff4c2' : '#ffd2a6'
        const g = ctx.createRadialGradient(sx, sy, 2, sx, sy, minDim * 0.44)
        g.addColorStop(0, sky === 'day' ? 'rgba(255,244,194,0.5)' : 'rgba(255,210,166,0.5)')
        g.addColorStop(1, 'rgba(255,244,194,0)')
        ctx.fillStyle = g
        ctx.beginPath(); ctx.arc(sx, sy, minDim * 0.44, 0, Math.PI * 2); ctx.fill()
        ctx.fillStyle = color
        ctx.beginPath(); ctx.arc(sx, sy, minDim * 0.075, 0, Math.PI * 2); ctx.fill()
      } else if (sky === 'moss') {
        const gx = w * 0.72, gy = h * 0.28
        const g = ctx.createRadialGradient(gx, gy, 2, gx, gy, minDim * 0.7)
        g.addColorStop(0, 'rgba(195,223,149,0.22)')
        g.addColorStop(1, 'rgba(195,223,149,0)')
        ctx.fillStyle = g
        ctx.beginPath(); ctx.arc(gx, gy, minDim * 0.7, 0, Math.PI * 2); ctx.fill()
      }

      if (cloudy) {
        const drift = still ? 0 : ((now - t0) % 120_000) / 120_000
        const alpha = raining ? 0.3 : 0.42
        const list: [number, number, number][] = [[0.15, 0.2, 1], [0.62, 0.1, 0.8], [0.9, 0.34, 0.65]]
        ctx.fillStyle = `rgba(255,255,255,${alpha})`
        list.forEach(([x0, y, scale], i) => {
          const cw = Math.min(260, w * 0.42) * scale
          const x = (((x0 + drift * (1 + i * 0.35)) % 1.4) - 0.2) * w
          const cy = h * y + cw * 0.2
          ctx.beginPath()
          ctx.arc(x, cy, cw * 0.22, 0, Math.PI * 2)
          ctx.arc(x + cw * 0.25, cy - cw * 0.1, cw * 0.3, 0, Math.PI * 2)
          ctx.arc(x + cw * 0.52, cy, cw * 0.2, 0, Math.PI * 2)
          ctx.roundRect(x - cw * 0.02, cy - cw * 0.02, cw * 0.56, cw * 0.22, cw * 0.11)
          ctx.fill()
        })
      }

      if (raining) {
        ctx.strokeStyle = 'rgba(255,255,255,0.22)'
        ctx.lineWidth = 1.2
        ctx.lineCap = 'round'
        for (let i = 0; i < 28; i++) {
          const rx = (((i * 37 + 11) % 100) / 100) * w
          const ry = (((i * 53) % 100) / 100) * h
          ctx.beginPath(); ctx.moveTo(rx, ry); ctx.lineTo(rx - 3, ry + 12); ctx.stroke()
        }
      }

      if (cloudy && !still) raf = requestAnimationFrame(draw)
    }

    raf = requestAnimationFrame(draw)
    return () => cancelAnimationFrame(raf)
  }, [sky, cloudy, raining, still])

  return <canvas ref={ref} className="tane-sky-canvas" aria-hidden="true" />
}

export function WeatherPill({ condition, tempC, night, at }: { condition: string; at?: string; tempC?: number | null; night?: boolean }) {
  const Icon = night && condition === 'cerah'
    ? Moon
    : condition === 'cerah' || condition === 'terik'
      ? Sun
      : condition === 'berawan'
        ? CloudSun
        : condition === 'mendung'
          ? Cloud
          : condition === 'hujan'
            ? CloudRain
            : CloudLightning
  const text = [conditionLabel(condition), tempC != null ? `${Math.round(tempC)}°` : null, at && `Open-Meteo ${at.slice(11, 16)}`].filter(Boolean).join(' · ')
  return (
    <span className="tane-weather-pill" aria-label={`Cuaca: ${text}`}>
      <Icon size={17} aria-hidden="true" />
      <span>{text}</span>
    </span>
  )
}
