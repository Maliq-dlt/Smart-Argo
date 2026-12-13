import { useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react'
import type { TaneCareEntry } from '../../lib/taneDomain'
import { useIsDarkTheme, useReducedMotion } from '../../lib/taneHooks'
import { playGlide } from '../../lib/uiSound'
import { DAY, WEEKS, exampleYear, yearOfWatering } from '../../lib/yearCare'
import { TaneSegmented } from './TaneCharts'

const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'Mei', 'Jun', 'Jul', 'Agu', 'Sep', 'Okt', 'Nov', 'Des']

// Flat = calendar seen from above; raised = the same grid tipped into an oblique view with each day a column.
const FLAT = { ex: [1, 0], ey: [0, 1] }
const RAISED = { ex: [0.94, 0.16], ey: [-0.62, 0.3] }
const ease = (t: number) => (t < 0.5 ? 4 * t * t * t : 1 - (-2 * t + 2) ** 3 / 2) // in-out: the grid travels while staying in view

/** `examplePotId`: a practice pot with no watering yet shows a labelled example year instead of an empty grid. */
export default function YearCare({ entries, examplePotId }: { entries: TaneCareEntry[]; examplePotId?: string }) {
  const canvasRef = useRef<HTMLCanvasElement>(null)
  const dark = useIsDarkTheme()
  const still = useReducedMotion()
  const [raised, setRaised] = useState(false)
  const [hover, setHover] = useState<number | null>(null)
  const tRef = useRef(0)
  const drawRef = useRef<() => void>(() => {})
  const [now] = useState(() => Date.now())
  const example = !!examplePotId && !entries.some(e => e.kind === 'watering')
  const year = useMemo(() => yearOfWatering(example ? exampleYear(examplePotId!, now) : entries, now), [entries, example, examplePotId, now])
  const max = Math.max(1, ...year.counts)
  const total = year.counts.reduce((a, b) => a + b, 0)
  const busiest = useMemo(() => {
    const perMonth = new Array<number>(12).fill(0)
    year.counts.forEach((c, i) => { perMonth[new Date(year.start + i * DAY).getMonth()] += c })
    const m = perMonth.indexOf(Math.max(...perMonth))
    return perMonth[m] > 0 ? MONTHS[m] : null
  }, [year])

  // Layout for a given t: scale and origin so the whole grid (plus its tallest column) fits the canvas.
  const layout = (t: number, w: number, h: number) => {
    const ex = [FLAT.ex[0] + (RAISED.ex[0] - FLAT.ex[0]) * t, FLAT.ex[1] + (RAISED.ex[1] - FLAT.ex[1]) * t]
    const ey = [FLAT.ey[0] + (RAISED.ey[0] - FLAT.ey[0]) * t, FLAT.ey[1] + (RAISED.ey[1] - FLAT.ey[1]) * t]
    const lift = 2.6 * t // tallest column, in cells
    const xs = [0, WEEKS * ex[0], 7 * ey[0], WEEKS * ex[0] + 7 * ey[0]]
    const ys = [0, WEEKS * ex[1], 7 * ey[1], WEEKS * ex[1] + 7 * ey[1]]
    const top = (1 - t) * 1.4 // month labels above the flat grid
    const minX = Math.min(...xs), maxX = Math.max(...xs), minY = Math.min(...ys) - lift - top, maxY = Math.max(...ys)
    const s = Math.min(w / (maxX - minX), h / (maxY - minY))
    const ox = (w - (maxX - minX) * s) / 2 - minX * s, oy = (h - (maxY - minY) * s) / 2 - minY * s
    return { ex, ey, s, ox, oy }
  }

  useLayoutEffect(() => {
    const canvas = canvasRef.current
    const ctx = canvas?.getContext('2d')
    if (!canvas || !ctx) return
    drawRef.current = () => {
      const rect = canvas.getBoundingClientRect()
      const dpr = Math.min(window.devicePixelRatio || 1, 2)
      const w = Math.max(1, rect.width), h = Math.max(1, rect.height)
      if (canvas.width !== Math.round(w * dpr) || canvas.height !== Math.round(h * dpr)) {
        canvas.width = Math.round(w * dpr)
        canvas.height = Math.round(h * dpr)
      }
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
      ctx.clearRect(0, 0, w, h)
      const css = getComputedStyle(canvas)
      const water = css.getPropertyValue('--t-water').trim()
      const empty = css.getPropertyValue('--t-fill').trim()
      const ink = css.getPropertyValue('--t-ink').trim()
      const label = css.getPropertyValue('--t-secondary').trim()
      const t = ease(tRef.current)
      const { ex, ey, s, ox, oy } = layout(t, w, h)
      const at = (u: number, v: number, up: number): [number, number] => [ox + (u * ex[0] + v * ey[0]) * s, oy + (u * ex[1] + v * ey[1] - up) * s]
      const face = (pts: [number, number][], fill: string, alpha: number) => {
        ctx.globalAlpha = alpha
        ctx.fillStyle = fill
        ctx.beginPath()
        pts.forEach(([x, y], i) => (i ? ctx.lineTo(x, y) : ctx.moveTo(x, y)))
        ctx.closePath()
        ctx.fill()
      }
      const g = 0.14 // gap between days
      for (let u = 0; u < WEEKS; u++) for (let v = 0; v < 7; v++) {
        const i = u * 7 + v
        if (i >= year.days) continue
        const c = year.counts[i]
        const up = c ? (c / max) * 2.6 * t : 0
        const a0 = u + g, a1 = u + 1 - g, b0 = v + g, b1 = v + 1 - g
        const tone = c ? 0.35 + 0.65 * (c / max) : 1
        if (up > 0.01) {
          // The two sides that face the viewer, shaded so the column reads as solid.
          face([at(a1, b0, up), at(a1, b1, up), at(a1, b1, 0), at(a1, b0, 0)], water, tone)
          face([at(a1, b0, up), at(a1, b1, up), at(a1, b1, 0), at(a1, b0, 0)], ink, 0.22)
          face([at(a0, b1, up), at(a1, b1, up), at(a1, b1, 0), at(a0, b1, 0)], water, tone)
          face([at(a0, b1, up), at(a1, b1, up), at(a1, b1, 0), at(a0, b1, 0)], ink, 0.36)
        }
        face([at(a0, b0, up), at(a1, b0, up), at(a1, b1, up), at(a0, b1, up)], c ? water : empty, c ? tone : 1)
        if (hover === i) {
          ctx.globalAlpha = 1
          ctx.strokeStyle = ink
          ctx.lineWidth = 1.5
          ctx.stroke()
        }
      }
      // Month initials fade out as the calendar tips over.
      if (t < 0.98) {
        ctx.globalAlpha = 1 - t
        ctx.fillStyle = label
        ctx.font = `500 ${Math.max(9, Math.min(12, s * 0.9))}px "General Sans", system-ui, sans-serif`
        let last = -1
        for (let u = 0; u < WEEKS; u++) {
          const m = new Date(year.start + u * 7 * DAY).getMonth()
          if (m !== last && u < WEEKS - 2) { const [x, y] = at(u, 0, 0); ctx.fillText(MONTHS[m], x, y - 0.4 * s) }
          last = m
        }
      }
      ctx.globalAlpha = 1
    }
    drawRef.current()
    const ro = new ResizeObserver(() => drawRef.current())
    ro.observe(canvas)
    return () => ro.disconnect()
  })

  useEffect(() => {
    const target = raised ? 1 : 0
    if (still) { tRef.current = target; drawRef.current(); return }
    const from = tRef.current, began = performance.now(), ms = 400 * Math.abs(target - from)
    if (!ms) return
    let raf = requestAnimationFrame(function step(now) {
      const p = Math.min(1, (now - began) / ms)
      tRef.current = from + (target - from) * p
      drawRef.current()
      if (p < 1) raf = requestAnimationFrame(step)
    })
    return () => cancelAnimationFrame(raf)
  }, [raised, still])

  useEffect(() => { drawRef.current() }, [dark])

  const pick = (e: React.PointerEvent<HTMLCanvasElement>) => {
    const rect = e.currentTarget.getBoundingClientRect()
    const { ex, ey, s, ox, oy } = layout(ease(tRef.current), rect.width, rect.height)
    // Invert the base plane (column height ignored: close enough to point at a day).
    const x = (e.clientX - rect.left - ox) / s, y = (e.clientY - rect.top - oy) / s
    const det = ex[0] * ey[1] - ey[0] * ex[1]
    const u = Math.floor((x * ey[1] - y * ey[0]) / det), v = Math.floor((y * ex[0] - x * ex[1]) / det)
    const i = u * 7 + v
    setHover(u >= 0 && u < WEEKS && v >= 0 && v < 7 && i < year.days ? i : null)
  }

  const hovered = hover !== null ? new Date(year.start + hover * DAY) : null
  return (
    <section className="tane-card tane-year" aria-label="Setahun merawat">
      <div className="tane-year-head">
        <h2 className="tane-headline" style={{ margin: 0 }}>Setahun merawat</h2>
        <TaneSegmented
          options={['Datar', 'Timbul']}
          index={raised ? 1 : 0}
          label="Bentuk kalender"
          onChange={i => {
            if ((i === 1) === raised) return
            setRaised(i === 1)
            playGlide(i === 1 ? 392 : 523, i === 1 ? 523 : 392) // rises with the columns, settles when flattened
          }}
        />
      </div>
      <canvas
        ref={canvasRef}
        className="tane-year-canvas"
        role="img"
        aria-label={`Kalender siram setahun: ${total} kali menyiram${busiest ? `, paling sering di bulan ${busiest}` : ''}.`}
        onPointerMove={pick}
        onPointerLeave={() => setHover(null)}
      />
      <p className="tane-footnote" aria-live="polite" style={{ margin: 0 }}>
        {hovered
          ? `${hovered.toLocaleDateString('id-ID', { weekday: 'long', day: 'numeric', month: 'long' })} · ${year.counts[hover!] ? `${year.counts[hover!]} kali siram` : 'tidak menyiram'}`
          : example ? `Contoh setahun latihan · ${total} kali siram. Siram yang Anda catat akan menggantikannya.`
          : total ? `${total} kali menyiram dalam setahun${busiest ? ` · paling sering di bulan ${busiest}` : ''}` : 'Belum ada catatan siram tahun ini. Setiap siram yang dicatat akan mengisi satu kotak.'}
      </p>
    </section>
  )
}
