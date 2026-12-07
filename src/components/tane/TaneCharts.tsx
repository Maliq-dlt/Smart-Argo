import { useEffect, useMemo, useRef, useState } from 'react'
import { CaretRight } from '@phosphor-icons/react'
import {
  SCALES,
  SENSOR_LABEL,
  bandOf,
  barsOver,
  formatDayTime,
  formatHHMM,
  formatLongDay,
  formatShortDay,
  formatValue,
  grouped,
  moistureWord,
  phWord,
  rhythmSummary,
  spanText,
  tapeFraction,
  temperatureWord,
  valueWithUnit,
  zoneOf,
  type CareMark,
  type DayRow,
  type DayTrace,
  type HistoryRange,
  type HistoryWindow,
  type Reference,
  type TaneReading,
  type TaneSensor,
  type Tone,
  type ZoneSplit,
} from '../../lib/taneDomain'
import type { Phase } from '../../lib/species'
import { useIsDarkTheme, useReducedMotion, useRollingNumber } from '../../lib/taneHooks'

function sensorColorHex(sensor: TaneSensor, dark: boolean): string {
  if (sensor === 'moisture') return dark ? '#8fb3c0' : '#2e6e84'
  if (sensor === 'temperature') return dark ? '#d6bc82' : '#b8860b'
  return dark ? '#8fa582' : '#4d7a3e'
}

function toneClass(tone: Tone): string {
  if (tone === 'dry') return 'tane-tone-dry'
  if (tone === 'wet') return 'tane-tone-wet'
  if (tone === 'ok') return 'tane-tone-ok'
  return 'tane-tone-muted'
}

/** Fraunces big moisture percentage + "lembap" (HomeScreen.kt RollingPercent). */
export function RollingPercent({ value }: { value: number | null }) {
  const shown = useRollingNumber(value, 720)
  const spoken = value !== null ? `${Math.round(value)} persen lembap` : 'Belum ada bacaan lembap'
  return (
    <div className="tane-rolling-pct" aria-label={spoken}>
      <span className="tane-rolling-num" aria-hidden="true">{shown === null ? '—' : `${Math.round(shown)}%`}</span>
      {value !== null && <span className="tane-rolling-unit" aria-hidden="true">lembap</span>}
    </div>
  )
}

/** Smooth rolling integer for Sinar balances (Wallet.kt RollingCount). */
export function RollingCount({ value, className = '' }: { value: number | null; className?: string }) {
  const shown = useRollingNumber(value, 860)
  return <span className={className}>{shown === null ? '—' : grouped(Math.round(shown))}</span>
}

/** Sliding pill segmented control (Kit.kt Segmented) — smooth tween, zero overshoot. */
export function TaneSegmented({
  options,
  index,
  onChange,
  label,
}: {
  options: readonly string[]
  index: number
  onChange: (idx: number) => void
  label?: string
}) {
  const pct = 100 / Math.max(1, options.length)
  return (
    <div className="tane-segmented" role="group" aria-label={label}>
      <span
        className="tane-seg-thumb"
        aria-hidden="true"
        style={{
          width: `calc(${pct}% - 4px)`,
          transform: `translate3d(calc(${index * 100}% + ${index * 2}px), 0, 0)`,
        }}
      />
      {options.map((opt, i) => (
        <button
          key={opt}
          type="button"
          className="tane-seg-btn"
          aria-pressed={i === index}
          onClick={() => onChange(i)}
        >
          {opt}
        </button>
      ))}
    </div>
  )
}

/** Focus card recent 24-bar spark strip (HomeScreen.kt DayBars). */
export function DayBars({ trace, tone }: { trace: DayTrace; tone: 'dry' | 'ok' | 'wet' | 'muted' }) {
  const still = useReducedMotion()
  const [grow, setGrow] = useState(still ? 1 : 0)
  useEffect(() => {
    if (still) { setGrow(1); return }
    const t0 = performance.now()
    let raf = 0
    const step = (now: number) => {
      const p = Math.min(1, (now - t0) / 600)
      setGrow(1 - Math.pow(1 - p, 3))
      if (p < 1) raf = requestAnimationFrame(step)
    }
    raf = requestAnimationFrame(step)
    return () => cancelAnimationFrame(raf)
  }, [still])

  const known = trace.values.filter((v): v is number => v !== null)
  const label = trace.fullDay ? '24 jam' : `Sejak ${formatHHMM(trace.from)}`
  const toneVar = tone === 'dry' ? 'var(--t-dry-ink)' : tone === 'wet' ? 'var(--t-wet-ink)' : tone === 'ok' ? 'var(--t-ok-ink)' : 'var(--t-secondary)'
  const n = trace.values.length
  return (
    <div
      style={{ display: 'flex', alignItems: 'flex-end', gap: '0.75rem', marginTop: '0.85rem' }}
      aria-label={known.length ? `Kelembapan ${label.toLowerCase()}: terendah ${Math.round(Math.min(...known))}%, tertinggi ${Math.round(Math.max(...known))}%` : label}
    >
      <div style={{ flex: 1, height: '2.1rem', display: 'flex', alignItems: 'flex-end', gap: '3px' }} aria-hidden="true">
        {trace.values.map((v, i) => {
          const f = Math.max(0, Math.min(1, (grow * (n + 4) - i) / 4))
          if (v === null) {
            return <span key={i} style={{ flex: 1, maxWidth: 9, height: 3, borderRadius: 99, background: 'var(--t-separator)' }} />
          }
          const hPct = Math.max(8, Math.min(100, v)) * f
          return (
            <span
              key={i}
              style={{
                flex: 1,
                maxWidth: 9,
                height: `${hPct}%`,
                borderRadius: 99,
                background: toneVar,
                opacity: i === n - 1 ? 1 : 0.38,
              }}
            />
          )
        })}
      </div>
      <span className="tane-footnote" style={{ whiteSpace: 'nowrap' }}>{label}</span>
    </div>
  )
}

/** Detail screen moisture bar card with hover/drag/keyboard scrub (PotChart.kt MoistureCard). */
export function MoistureBarCard({
  readings,
  window: win,
  range,
  onRange,
  reference,
  demo,
  onOpenFull,
}: {
  readings: TaneReading[]
  window: HistoryWindow | null
  range: HistoryRange
  onRange: (r: HistoryRange) => void
  reference: Reference | null
  demo: boolean
  onOpenFull?: () => void
}) {
  const still = useReducedMotion()
  const week = range === 'week'
  const bars = useMemo(() => (win ? barsOver(readings, 'moisture', win, week ? 28 : 24) : []), [readings, win, week])
  const latest = useMemo(() => {
    for (let i = bars.length - 1; i >= 0; i--) if (bars[i]) return i
    return -1
  }, [bars])
  const [picked, setPicked] = useState(latest)
  const [scrubbing, setScrubbing] = useState(false)
  const [grow, setGrow] = useState(still ? 1 : 0)

  useEffect(() => { setPicked(latest) }, [latest])
  useEffect(() => {
    if (still || !bars.length) { setGrow(1); return }
    setGrow(0)
    const t0 = performance.now()
    let raf = 0
    const step = (now: number) => {
      const p = Math.min(1, (now - t0) / 560)
      setGrow(1 - Math.pow(1 - p, 3))
      if (p < 1) raf = requestAnimationFrame(step)
    }
    raf = requestAnimationFrame(step)
    return () => cancelAnimationFrame(raf)
  }, [bars.length, range, still])

  const fmtTime = (ms: number) => (week ? `${formatShortDay(new Date(ms))} ${formatHHMM(ms)}` : formatHHMM(ms))
  const pickAt = (clientX: number, rect: DOMRect) => {
    if (!bars.length) return
    const idx = Math.max(0, Math.min(bars.length - 1, Math.floor(((clientX - rect.left) / Math.max(1, rect.width)) * bars.length)))
    let found = -1
    for (let i = idx; i >= 0; i--) if (bars[i]) { found = i; break }
    if (found < 0) for (let i = idx; i < bars.length; i++) if (bars[i]) { found = i; break }
    if (found >= 0) setPicked(found)
  }

  const activeBar = picked >= 0 ? bars[picked] : null
  const band = bandOf('moisture', reference)
  const firstBar = bars.find(Boolean) ?? null
  const lastBar = latest >= 0 ? bars[latest] : null

  return (
    <section className="tane-card" aria-label="Grafik kelembapan">
      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: '0.65rem' }}>
        {onOpenFull ? (
          <button
            type="button"
            onClick={onOpenFull}
            style={{ width: '100%', display: 'flex', alignItems: 'center', justifyContent: 'space-between', border: 0, background: 'none', padding: '0.2rem 0', color: 'var(--t-ink)', textAlign: 'left' }}
          >
            <span className="tane-headline">Kelembapan</span>
            <CaretRight size={16} weight="bold" style={{ color: 'var(--t-tertiary)' }} aria-hidden="true" />
          </button>
        ) : (
          <h3 className="tane-headline">Kelembapan</h3>
        )}
      </div>

      <TaneSegmented
        options={['24 jam', '7 hari']}
        index={week ? 1 : 0}
        onChange={i => onRange(i === 1 ? 'week' : 'day')}
        label="Rentang kelembapan"
      />

      <div style={{ display: 'flex', alignItems: 'baseline', justifyContent: 'space-between', gap: '0.75rem', marginTop: '0.9rem' }}>
        <span className="tane-title1" style={{ fontVariantNumeric: 'tabular-nums' }}>
          {activeBar ? `${Math.round(activeBar.value)}%` : '—'}
        </span>
        {activeBar && (
          <span className="tane-subhead">
            {picked === latest && !scrubbing ? `Terakhir ${fmtTime(activeBar.at)}` : fmtTime(activeBar.at)}
          </span>
        )}
      </div>

      {!bars.length ? (
        <p className="tane-subhead" style={{ marginTop: '0.65rem' }}>Belum ada bacaan kelembapan pada periode ini.</p>
      ) : (
        <>
          <div
            role="slider"
            tabIndex={0}
            aria-label="Telusuri kelembapan"
            aria-valuemin={0}
            aria-valuemax={Math.max(0, bars.length - 1)}
            aria-valuenow={Math.max(0, picked)}
            aria-valuetext={activeBar ? `${Math.round(activeBar.value)}%, ${fmtTime(activeBar.at)}` : 'Kosong'}
            style={{ position: 'relative', height: '6.25rem', marginTop: '0.7rem', display: 'flex', alignItems: 'flex-end', gap: '4px', touchAction: 'pan-y', cursor: 'crosshair', outlineOffset: 4 }}
            onPointerMove={e => { setScrubbing(true); pickAt(e.clientX, e.currentTarget.getBoundingClientRect()) }}
            onPointerDown={e => { setScrubbing(true); pickAt(e.clientX, e.currentTarget.getBoundingClientRect()) }}
            onPointerLeave={() => { setScrubbing(false); setPicked(latest) }}
            onKeyDown={e => {
              if (e.key === 'ArrowLeft') { e.preventDefault(); setScrubbing(true); setPicked(p => Math.max(0, p - 1)) }
              if (e.key === 'ArrowRight') { e.preventDefault(); setScrubbing(true); setPicked(p => Math.min(bars.length - 1, p + 1)) }
              if (e.key === 'Escape') { setScrubbing(false); setPicked(latest) }
            }}
          >
            {band && (
              <div
                aria-hidden="true"
                style={{
                  position: 'absolute',
                  left: 0,
                  right: 0,
                  bottom: `${band[0]}%`,
                  height: `${band[1] - band[0]}%`,
                  background: 'var(--t-band)',
                  borderRadius: 6,
                  pointerEvents: 'none',
                }}
              />
            )}
            {bars.map((b, i) => {
              const f = Math.max(0, Math.min(1, (grow * (bars.length + 6) - i) / 6))
              if (!b) {
                return (
                  <div key={i} style={{ flex: 1, height: '100%', display: 'flex', alignItems: 'flex-end', justifyContent: 'center', position: 'relative', zIndex: 1 }}>
                    <span style={{ width: 3, height: 3, borderRadius: '50%', background: 'var(--t-separator)' }} />
                  </div>
                )
              }
              return (
                <div key={i} style={{ flex: 1, height: '100%', display: 'flex', alignItems: 'flex-end', justifyContent: 'center', position: 'relative', zIndex: 1 }}>
                  <span
                    style={{
                      width: 'min(9px, 68%)',
                      minWidth: 3,
                      height: `${Math.max(8, Math.min(100, b.value)) * f}%`,
                      borderRadius: 99,
                      background: 'var(--t-tint)',
                      opacity: i === picked ? 1 : 0.4,
                      transition: 'opacity 140ms ease',
                    }}
                  />
                </div>
              )
            })}
          </div>
          {firstBar && lastBar && (
            <div style={{ display: 'flex', justifyContent: 'space-between', marginTop: '0.45rem' }} className="tane-caption">
              <span>{fmtTime(firstBar.at)}</span>
              <span>{!demo && !week ? 'Sekarang' : fmtTime(lastBar.at)}</span>
            </div>
          )}
        </>
      )}
    </section>
  )
}

/** Activity-style concentric ZoneRings (Charts.kt ZoneRings). */
export function ZoneRings({
  rings,
  selected,
  onSelect,
  size = 148,
}: {
  rings: { sensor: TaneSensor; share: number | null }[]
  selected: number
  onSelect: (index: number) => void
  size?: number
}) {
  const dark = useIsDarkTheme()
  const still = useReducedMotion()
  const [prog, setProg] = useState(still ? 1 : 0)

  useEffect(() => {
    if (still) { setProg(1); return }
    setProg(0)
    const t0 = performance.now()
    let raf = 0
    const step = (now: number) => {
      const p = Math.min(1, (now - t0) / 1000)
      setProg(1 - Math.pow(1 - p, 3.2))
      if (p < 1) raf = requestAnimationFrame(step)
    }
    raf = requestAnimationFrame(step)
    return () => cancelAnimationFrame(raf)
  }, [rings, still])

  const rMax = size / 2
  const stroke = rMax * 0.15
  const active = rings[selected]

  return (
    <div
      style={{ position: 'relative', width: size, height: size, flex: 'none', display: 'grid', placeItems: 'center' }}
      aria-label={rings.map(r => `${SENSOR_LABEL[r.sensor]} ${r.share !== null ? `${Math.round(r.share * 100)} persen waktu pas` : 'belum ada acuan'}`).join('. ')}
    >
      <svg width={size} height={size} viewBox={`0 0 ${size} ${size}`} style={{ transform: 'rotate(-90deg)' }}>
        {rings.map((ring, i) => {
          const radius = rMax - stroke / 2 - i * stroke * 1.24
          const circ = 2 * Math.PI * radius
          const color = sensorColorHex(ring.sensor, dark)
          const delay = Math.max(0, Math.min(1, (prog * 1.25) - i * 0.12))
          const sweep = ring.share !== null ? ring.share * delay : 0
          return (
            <g key={ring.sensor} style={{ cursor: 'pointer' }} onClick={() => onSelect(i)}>
              <circle cx={rMax} cy={rMax} r={radius} fill="none" stroke={color} strokeOpacity={0.16} strokeWidth={stroke} />
              {ring.share !== null && (
                <circle
                  cx={rMax}
                  cy={rMax}
                  r={radius}
                  fill="none"
                  stroke={color}
                  strokeOpacity={i === selected ? 1 : 0.38}
                  strokeWidth={stroke}
                  strokeLinecap="round"
                  strokeDasharray={`${circ * sweep} ${circ}`}
                  style={{ transition: 'stroke-opacity 240ms cubic-bezier(0.22, 1, 0.36, 1)' }}
                />
              )}
            </g>
          )
        })}
      </svg>
      <div style={{ position: 'absolute', textAlign: 'center', pointerEvents: 'none' }}>
        <div className="tane-title3" style={{ fontVariantNumeric: 'tabular-nums' }}>
          {active?.share !== null && active?.share !== undefined ? `${Math.round(active.share * 100)}%` : '—'}
        </div>
        <div className="tane-caption">pas</div>
      </div>
    </div>
  )
}

/** Interactive ZoneDonut (Charts.kt ZoneDonut). */
export function ZoneDonut({ sensor, split }: { sensor: TaneSensor; split: ZoneSplit }) {
  const dark = useIsDarkTheme()
  const slices = useMemo(() => {
    const dry = dark ? '#d6b07a' : '#8a5a12'
    const ok = dark ? '#c9a086' : '#5e4631'
    const wet = dark ? '#8fb3c0' : '#2e6e84'
    if (sensor === 'moisture') return [
      { label: 'Kering', millis: split.low, color: dry },
      { label: 'Pas', millis: split.ok, color: ok },
      { label: 'Basah', millis: split.high, color: wet },
    ]
    if (sensor === 'temperature') return [
      { label: 'Di bawah batas panas', millis: split.ok, color: ok },
      { label: 'Panas', millis: split.high, color: dry },
    ]
    return [
      { label: 'Asam', millis: split.low, color: dry },
      { label: 'Sesuai', millis: split.ok, color: ok },
      { label: 'Basa', millis: split.high, color: wet },
    ]
  }, [sensor, split, dark])

  const largest = useMemo(() => {
    let best = 0
    slices.forEach((s, i) => { if (s.millis > slices[best].millis) best = i })
    return best
  }, [slices])
  const [picked, setPicked] = useState(largest)
  useEffect(() => { setPicked(largest) }, [largest])

  const total = Math.max(1, slices.reduce((sum, s) => sum + s.millis, 0))
  const size = 132, r = size / 2 - 14, circ = 2 * Math.PI * r
  let offset = 0

  return (
    <div style={{ display: 'flex', alignItems: 'center', gap: '1.15rem', flexWrap: 'wrap' }}>
      <div style={{ position: 'relative', width: size, height: size, display: 'grid', placeItems: 'center', flex: 'none' }}>
        <svg width={size} height={size} viewBox={`0 0 ${size} ${size}`} style={{ transform: 'rotate(-90deg)' }}>
          {slices.map((s, i) => {
            const frac = s.millis / total
            const len = Math.max(0, circ * frac - (slices.filter(x => x.millis > 0).length > 1 ? 3 : 0))
            const dashOffset = -offset
            offset += circ * frac
            if (s.millis <= 0) return null
            return (
              <circle
                key={s.label}
                cx={size / 2}
                cy={size / 2}
                r={r}
                fill="none"
                stroke={s.color}
                strokeOpacity={i === picked ? 1 : 0.42}
                strokeWidth={i === picked ? 19 : 15}
                strokeDasharray={`${len} ${circ}`}
                strokeDashoffset={dashOffset}
                style={{ cursor: 'pointer', transition: 'stroke-width 220ms cubic-bezier(0.22, 1, 0.36, 1), stroke-opacity 220ms' }}
                onClick={() => setPicked(i)}
              />
            )
          })}
        </svg>
        <span className="tane-title3" style={{ position: 'absolute', fontVariantNumeric: 'tabular-nums' }}>
          {Math.round((100 * (slices[picked]?.millis ?? 0)) / total)}%
        </span>
      </div>
      <div style={{ flex: 1, minWidth: '11rem', display: 'grid', gap: '0.45rem' }}>
        {slices.map((s, i) => (
          <button
            key={s.label}
            type="button"
            onClick={() => setPicked(i)}
            style={{ display: 'flex', alignItems: 'center', gap: '0.55rem', border: 0, background: 'none', padding: '0.2rem 0', textAlign: 'left', color: i === picked ? 'var(--t-ink)' : 'var(--t-secondary)' }}
          >
            <span style={{ width: 10, height: 10, borderRadius: 3, background: s.color, opacity: i === picked ? 1 : 0.45, flex: 'none' }} />
            <span style={{ flex: 1, fontSize: '0.92rem' }}>{s.label}</span>
            <span style={{ fontSize: '0.9rem', fontVariantNumeric: 'tabular-nums' }}>{spanText(s.millis)}</span>
          </button>
        ))}
      </div>
    </div>
  )
}

/** 7 days x 24 hours Rhythm Heatmap (Charts.kt RhythmHeatmap + 21st.dev Activity Heatmap pattern). */
export function RhythmHeatmap({ rows, sensor, reference }: { rows: DayRow[]; sensor: TaneSensor; reference: Reference | null }) {
  const dark = useIsDarkTheme()
  const [picked, setPicked] = useState<[number, number] | null>(null)
  const summary = useMemo(() => rhythmSummary(rows, sensor), [rows, sensor])

  const cellColor = (v: number): string => {
    if (Number.isNaN(v)) return 'var(--t-fill)'
    if (!reference) {
      const f = tapeFraction(v, SCALES[sensor])
      return `color-mix(in srgb, var(--t-tint) ${Math.round(18 + f * 72)}%, var(--t-soft))`
    }
    const z = zoneOf(sensor, v, reference)
    const scale = SCALES[sensor]
    const band = bandOf(sensor, reference)!
    const t = tapeFraction(v, scale), lo = tapeFraction(band[0], scale), hi = tapeFraction(band[1], scale)
    const dryRgb = dark ? '214 176 122' : '138 90 18'
    const wetRgb = dark ? '143 179 192' : '46 110 132'
    const tintRgb = dark ? '180 196 164' : '47 90 60'
    const lowRgb = sensor === 'temperature' ? wetRgb : dryRgb
    const highRgb = sensor === 'temperature' ? dryRgb : wetRgb
    if (z === -1) {
      const a = 0.45 + 0.5 * Math.min(1, Math.max(0, (lo - t) / Math.max(0.01, lo)))
      return `rgb(${lowRgb} / ${a.toFixed(2)})`
    }
    if (z === 1) {
      const a = 0.45 + 0.5 * Math.min(1, Math.max(0, (t - hi) / Math.max(0.01, 1 - hi)))
      return `rgb(${highRgb} / ${a.toFixed(2)})`
    }
    const mid = 1 - Math.abs(((t - lo) / Math.max(0.01, hi - lo)) * 2 - 1)
    return `rgb(${tintRgb} / ${(0.22 + 0.42 * mid).toFixed(2)})`
  }

  const readout = picked
    ? (() => {
        const [d, h] = picked
        const v = rows[d]?.values[h]
        return `${formatLongDay(rows[d].date)}, ${String(h).padStart(2, '0')}.00 · ${Number.isNaN(v) ? 'tidak ada bacaan' : valueWithUnit(sensor, v)}`
      })()
    : summary

  return (
    <div onMouseLeave={() => setPicked(null)}>
      <p className="tane-subhead" style={{ color: picked ? 'var(--t-ink)' : 'var(--t-secondary)', marginBottom: '0.65rem' }}>
        {readout}
      </p>
      <div style={{ display: 'grid', gap: '3px' }}>
        {rows.map((row, d) => (
          <div key={row.dayKey} style={{ display: 'grid', gridTemplateColumns: '2.4rem minmax(0, 1fr)', alignItems: 'center', gap: '0.4rem' }}>
            <span className="tane-caption">{formatShortDay(row.date)}</span>
            <div style={{ display: 'grid', gridTemplateColumns: `repeat(${row.values.length}, minmax(0, 1fr))`, gap: '2px' }}>
              {row.values.map((v, h) => {
                const chosen = picked?.[0] === d && picked?.[1] === h
                return (
                  <button
                    key={h}
                    type="button"
                    aria-label={`${formatLongDay(row.date)} pukul ${String(h).padStart(2, '0')}.00: ${Number.isNaN(v) ? 'kosong' : valueWithUnit(sensor, v)}`}
                    onMouseEnter={() => setPicked([d, h])}
                    onClick={() => setPicked(prev => (prev?.[0] === d && prev?.[1] === h ? null : [d, h]))}
                    style={{
                      aspectRatio: '1',
                      border: chosen ? '1.5px solid var(--t-ink)' : '0',
                      borderRadius: 4,
                      padding: 0,
                      background: cellColor(v),
                      opacity: picked && !chosen ? 0.5 : 1,
                      transition: 'opacity 180ms cubic-bezier(0.22, 1, 0.36, 1)',
                    }}
                  />
                )
              })}
            </div>
          </div>
        ))}
        <div style={{ display: 'grid', gridTemplateColumns: '2.4rem minmax(0, 1fr)', gap: '0.4rem', marginTop: '0.2rem' }} className="tane-caption">
          <span />
          <div style={{ display: 'flex', justifyContent: 'space-between' }}>
            <span>00</span><span>06</span><span>12</span><span>18</span><span>23</span>
          </div>
        </div>
      </div>
    </div>
  )
}

/** 7-day 3D perspective ridgeline landscape (Charts.kt Landscape3D) — drag to orbit, click ridge to inspect. */
export function Landscape3D({ rows, sensor }: { rows: DayRow[]; sensor: TaneSensor }) {
  const canvasRef = useRef<HTMLCanvasElement>(null)
  const dark = useIsDarkTheme()
  const still = useReducedMotion()
  const [picked, setPicked] = useState<[number, number] | null>(null)
  const yawRef = useRef(-0.36)
  const velRef = useRef(0)
  const draggingRef = useRef(false)
  const lastXRef = useRef(0)
  const revealRef = useRef(still ? 1 : 0)
  const projRef = useRef<{ top: Float32Array; base: Float32Array; bins: number }>({ top: new Float32Array(0), base: new Float32Array(0), bins: 0 })

  const filled = useMemo(() => {
    const scale = SCALES[sensor]
    return rows.map(row => {
      const v = row.values
      const known: number[] = []
      v.forEach((val, idx) => { if (!Number.isNaN(val)) known.push(idx) })
      if (!known.length) return new Float32Array(v.length)
      return Float32Array.from(v, (_, i) => {
        let before = -1, after = -1
        for (const k of known) { if (k <= i) before = k; if (k >= i && after === -1) after = k }
        const val = before === -1 ? v[after] : after === -1 || after === before ? v[before] : v[before] + ((v[after] - v[before]) * (i - before)) / (after - before)
        return tapeFraction(val, scale)
      })
    })
  }, [rows, sensor])

  useEffect(() => {
    revealRef.current = still ? 1 : 0
    setPicked(null)
  }, [rows, sensor, still])

  useEffect(() => {
    const canvas = canvasRef.current
    if (!canvas) return
    const ctx = canvas.getContext('2d')
    if (!ctx) return
    const bins = rows[0]?.values.length ?? 0
    if (bins < 2) return
    const top = new Float32Array(rows.length * bins * 2)
    const base = new Float32Array(rows.length * bins * 2)
    projRef.current = { top, base, bins }

    const colorHex = sensorColorHex(sensor, dark)
    const cellBg = dark ? '#1a1b19' : '#fbfcf9'
    const fillFloor = dark ? 'rgba(236,238,236,0.08)' : 'rgba(24,33,27,0.06)'
    const labelColor = dark ? '#afb5ad' : '#55615a'
    const t0 = performance.now()
    let last = t0
    let raf = 0

    const draw = (now: number) => {
      const dt = Math.min(0.05, (now - last) / 1000)
      last = now
      if (!still && revealRef.current < 1) {
        const p = Math.min(1, (now - t0) / 1100)
        revealRef.current = 1 - Math.pow(1 - p, 3)
      }
      if (!draggingRef.current && Math.abs(velRef.current) > 0.002) {
        yawRef.current = Math.max(-0.8, Math.min(0.3, yawRef.current + velRef.current * dt))
        velRef.current *= Math.exp(-3.2 * dt)
      } else if (!draggingRef.current) {
        velRef.current = 0
      }

      const rect = canvas.getBoundingClientRect()
      const dpr = Math.min(window.devicePixelRatio || 1, 2)
      const w = Math.max(1, rect.width)
      const h = Math.max(1, rect.height)
      if (canvas.width !== Math.round(w * dpr) || canvas.height !== Math.round(h * dpr)) {
        canvas.width = Math.round(w * dpr)
        canvas.height = Math.round(h * dpr)
      }
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
      ctx.clearRect(0, 0, w, h)

      const rv = revealRef.current
      const a = yawRef.current - (1 - rv) * 0.42
      const pitch = 0.5
      const cy = Math.cos(a), sy = Math.sin(a), cp = Math.cos(pitch), sp = Math.sin(pitch)
      const depth = 0.92, camera = 3.4, scale = Math.min(w * 0.34, h * 0.55)
      const ox = w * 0.54, oy = h * 0.58
      const project = (x: number, y: number, z: number, out: Float32Array, idx: number) => {
        const x1 = x * cy + z * sy
        const z1 = -x * sy + z * cy
        const y2 = y * cp + z1 * sp
        const z2 = -y * sp + z1 * cp
        const s = camera / (camera + z2)
        out[idx] = ox + x1 * s * scale
        out[idx + 1] = oy - y2 * s * scale
      }

      // Floor
      const corners = [[-1, depth], [1, depth], [1, -depth], [-1, -depth]]
      const pt = new Float32Array(2)
      ctx.beginPath()
      corners.forEach(([x, z], idx) => {
        project(x, 0, z, pt, 0)
        if (idx === 0) ctx.moveTo(pt[0], pt[1])
        else ctx.lineTo(pt[0], pt[1])
      })
      ctx.closePath()
      ctx.fillStyle = fillFloor
      ctx.fill()

      const n = rows.length
      ctx.font = '500 11px "General Sans", system-ui, sans-serif'
      for (let d = 0; d < n; d++) {
        const z = depth * (1 - (2 * d) / Math.max(1, n - 1))
        const rise = Math.max(0, Math.min(1, (rv * 1.35 - d * 0.05) / 1.05))
        ctx.beginPath()
        for (let k = 0; k < bins; k++) {
          const x = -1 + (2 * k) / (bins - 1)
          const idx = (d * bins + k) * 2
          project(x, filled[d][k] * 0.82 * rise, z, top, idx)
          project(x, 0, z, base, idx)
          if (k === 0) {
            ctx.moveTo(base[idx], base[idx + 1])
            ctx.lineTo(top[idx], top[idx + 1])
          } else {
            ctx.lineTo(top[idx], top[idx + 1])
          }
        }
        const lastIdx = (d * bins + bins - 1) * 2
        ctx.lineTo(base[lastIdx], base[lastIdx + 1])
        ctx.closePath()
        ctx.fillStyle = cellBg
        ctx.fill()

        const chosen = picked?.[0] === d
        const near = 0.45 + (0.55 * d) / Math.max(1, n - 1)
        ctx.globalAlpha = chosen ? 0.32 : 0.1 + 0.1 * near
        ctx.fillStyle = colorHex
        ctx.fill()

        ctx.beginPath()
        for (let k = 0; k < bins; k++) {
          const idx = (d * bins + k) * 2
          if (k === 0) ctx.moveTo(top[idx], top[idx + 1])
          else ctx.lineTo(top[idx], top[idx + 1])
        }
        ctx.globalAlpha = chosen ? 1 : 0.35 + 0.5 * near
        ctx.strokeStyle = colorHex
        ctx.lineWidth = chosen ? 2.5 : 1.5
        ctx.lineJoin = 'round'
        ctx.lineCap = 'round'
        ctx.stroke()

        ctx.globalAlpha = rise
        ctx.fillStyle = labelColor
        const firstIdx = d * bins * 2
        const labelText = formatShortDay(rows[d].date)
        const tw = ctx.measureText(labelText).width
        ctx.fillText(labelText, Math.max(2, base[firstIdx] - tw - 8), base[firstIdx + 1] + 4)
        ctx.globalAlpha = 1
      }

      if (picked) {
        const [d, k] = picked
        const idx = (d * bins + k) * 2
        ctx.strokeStyle = colorHex
        ctx.globalAlpha = 0.5
        ctx.lineWidth = 1
        ctx.beginPath(); ctx.moveTo(top[idx], top[idx + 1]); ctx.lineTo(base[idx], base[idx + 1]); ctx.stroke()
        ctx.globalAlpha = 1
        ctx.fillStyle = cellBg
        ctx.beginPath(); ctx.arc(top[idx], top[idx + 1], 5, 0, Math.PI * 2); ctx.fill()
        ctx.strokeStyle = colorHex; ctx.lineWidth = 2.2
        ctx.beginPath(); ctx.arc(top[idx], top[idx + 1], 5, 0, Math.PI * 2); ctx.stroke()
      }

      if (revealRef.current < 1 || draggingRef.current || Math.abs(velRef.current) > 0.002) {
        raf = requestAnimationFrame(draw)
      }
    }

    raf = requestAnimationFrame(draw)
    const wake = () => { cancelAnimationFrame(raf); raf = requestAnimationFrame(draw) }
    canvas.addEventListener('pointermove', wake)
    canvas.addEventListener('pointerup', wake)
    return () => {
      cancelAnimationFrame(raf)
      canvas.removeEventListener('pointermove', wake)
      canvas.removeEventListener('pointerup', wake)
    }
  }, [rows, filled, sensor, dark, still, picked])

  const bins = rows[0]?.values.length ?? 0
  const readout = picked && bins > 0
    ? (() => {
        const [d, k] = picked
        const v = rows[d]?.values[k]
        const hh = String(Math.floor((k * 24) / bins)).padStart(2, '0')
        const mm = String(Math.floor((k * 1440) / bins) % 60).padStart(2, '0')
        return `${formatLongDay(rows[d].date)}, ${hh}.${mm} · ${Number.isNaN(v) ? 'tidak ada bacaan' : valueWithUnit(sensor, v)}`
      })()
    : 'Geser untuk memutar, klik satu hari'

  const hitTest = (x: number, y: number): [number, number] | null => {
    const { top, base, bins: b } = projRef.current
    if (!b) return null
    for (let d = rows.length - 1; d >= 0; d--) {
      let best = -1, bestDist = Number.POSITIVE_INFINITY
      for (let k = 0; k < b; k++) {
        const dist = Math.abs(top[(d * b + k) * 2] - x)
        if (dist < bestDist) { bestDist = dist; best = k }
      }
      const idx = (d * b + best) * 2
      if (best >= 0 && y >= top[idx + 1] - 14 && y <= base[idx + 1]) return [d, best]
    }
    return null
  }

  return (
    <div>
      <p className="tane-subhead" style={{ color: picked ? 'var(--t-ink)' : 'var(--t-secondary)', marginBottom: '0.25rem' }}>{readout}</p>
      <canvas
        ref={canvasRef}
        style={{ width: '100%', height: '14rem', touchAction: 'pan-y', cursor: 'grab' }}
        aria-label={`Lanskap tujuh hari ${SENSOR_LABEL[sensor].toLowerCase()}`}
        onPointerDown={e => {
          e.currentTarget.setPointerCapture(e.pointerId)
          draggingRef.current = true
          lastXRef.current = e.clientX
          velRef.current = 0
        }}
        onPointerMove={e => {
          if (!draggingRef.current) return
          const dx = e.clientX - lastXRef.current
          lastXRef.current = e.clientX
          const turn = 2.2 / Math.max(1, e.currentTarget.clientWidth)
          yawRef.current = Math.max(-0.8, Math.min(0.3, yawRef.current + dx * turn))
          velRef.current = dx * turn * 25
        }}
        onPointerUp={e => {
          const moved = Math.abs(velRef.current) > 0.35
          draggingRef.current = false
          if (!moved) {
            const rect = e.currentTarget.getBoundingClientRect()
            const hit = hitTest(e.clientX - rect.left, e.clientY - rect.top)
            setPicked(prev => (hit && prev && prev[0] === hit[0] && Math.abs(prev[1] - hit[1]) <= 2 ? null : hit))
          }
        }}
        onPointerCancel={() => { draggingRef.current = false }}
      />
    </div>
  )
}

/** Smooth cubic SVG SensorTrace with area gradient & hover/drag scrub (ActivityScreen.kt SensorTrace + ChartCard). */
export function SensorTraceCard({
  sensor,
  segments,
  window: win,
  latestValue,
  reference,
  week,
  demo,
  onOpen,
}: {
  sensor: TaneSensor
  segments: TaneReading[][]
  window: HistoryWindow
  latestValue: number | null
  reference: Reference | null
  week: boolean
  demo: boolean
  onOpen?: () => void
}) {
  const readings = useMemo(() => segments.flat(), [segments])
  const [picked, setPicked] = useState<TaneReading | null>(null)
  const val = picked?.value ?? latestValue
  const word = sensor === 'moisture'
    ? (val !== null ? moistureWord(val, reference) : null)
    : sensor === 'temperature'
      ? temperatureWord(val, reference)
      : phWord(val, reference)

  const span = Math.max(1, win.to - win.from)
  const scale = SCALES[sensor]
  const band = bandOf(sensor, reference)
  const W = 320, H = 76, PAD = 6
  const sx = (ms: number) => PAD + ((ms - win.from) / span) * (W - 2 * PAD)
  const sy = (v: number) => H - PAD - tapeFraction(v, scale) * (H - 2 * PAD)

  const pickNearest = (clientX: number, rect: DOMRect) => {
    if (!readings.length) return
    const frac = Math.max(0, Math.min(1, (clientX - rect.left - PAD) / Math.max(1, rect.width - 2 * PAD)))
    const target = win.from + frac * span
    let best = readings[0], bestDiff = Math.abs(best.at - target)
    for (const r of readings) {
      const diff = Math.abs(r.at - target)
      if (diff < bestDiff) { bestDiff = diff; best = r }
    }
    setPicked(best)
  }

  const axis = week
    ? ['7 hari lalu', '4 hari lalu', 'Hari ini']
    : [0, 1 / 3, 2 / 3, 1].map((f, i) => (i === 3 && !demo ? 'Sekarang' : formatHHMM(win.from + span * f)))

  return (
    <article
      className={`tane-card ${onOpen ? 'tane-card-interactive' : ''}`}
      onClick={onOpen}
      style={{ display: 'grid', gap: '0.6rem' }}
    >
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: '0.75rem' }}>
        <div>
          <div className="tane-headline" style={{ fontWeight: 500 }}>{SENSOR_LABEL[sensor]}</div>
          {picked ? (
            <div className="tane-subhead">{week ? formatDayTime(picked.at) : `Pukul ${formatHHMM(picked.at)}`}</div>
          ) : word ? (
            <div className={`tane-subhead ${toneClass(word.tone)}`} style={{ fontWeight: 500 }}>{word.text}</div>
          ) : (
            <div className="tane-subhead">—</div>
          )}
        </div>
        <div style={{ display: 'flex', alignItems: 'center', gap: '0.35rem' }}>
          <span className="tane-title3" style={{ fontVariantNumeric: 'tabular-nums' }}>
            {val !== null ? formatValue(sensor, val) : '—'}
          </span>
          {onOpen && <CaretRight size={14} weight="bold" style={{ color: 'var(--t-tertiary)' }} aria-hidden="true" />}
        </div>
      </div>

      {!segments.length ? (
        <p className="tane-footnote">Belum ada bacaan {SENSOR_LABEL[sensor].toLowerCase()} pada periode ini.</p>
      ) : (
        <div
          onMouseMove={e => pickNearest(e.clientX, e.currentTarget.getBoundingClientRect())}
          onMouseLeave={() => setPicked(null)}
          onClick={e => e.stopPropagation()}
          style={{ cursor: 'crosshair' }}
        >
          <svg viewBox={`0 0 ${W} ${H}`} style={{ width: '100%', height: '4.5rem', display: 'block', overflow: 'visible' }} aria-label={`Grafik ${SENSOR_LABEL[sensor]}`}>
            <defs>
              <linearGradient id={`trace-grad-${sensor}`} x1="0" y1="0" x2="0" y2="1">
                <stop offset="0%" stopColor="var(--t-tint)" stopOpacity="0.2" />
                <stop offset="100%" stopColor="var(--t-tint)" stopOpacity="0" />
              </linearGradient>
            </defs>
            {band && (
              <rect
                x={0}
                y={sy(band[1])}
                width={W}
                height={Math.max(1, sy(band[0]) - sy(band[1]))}
                rx={4}
                fill="var(--t-band)"
              />
            )}
            {segments.map((seg, si) => {
              if (seg.length === 1) {
                return <circle key={si} cx={sx(seg[0].at)} cy={sy(seg[0].value!)} r={2.5} fill="var(--t-tint)" />
              }
              let d = `M${sx(seg[0].at).toFixed(1)},${sy(seg[0].value!).toFixed(1)}`
              for (let i = 1; i < seg.length; i++) {
                const p0 = seg[i - 1], p1 = seg[i]
                const x0 = sx(p0.at), y0 = sy(p0.value!), x1 = sx(p1.at), y1 = sy(p1.value!)
                const mid = (x0 + x1) / 2
                d += ` C${mid.toFixed(1)},${y0.toFixed(1)} ${mid.toFixed(1)},${y1.toFixed(1)} ${x1.toFixed(1)},${y1.toFixed(1)}`
              }
              const area = `${d} L${sx(seg[seg.length - 1].at).toFixed(1)},${H} L${sx(seg[0].at).toFixed(1)},${H} Z`
              return (
                <g key={si}>
                  <path d={area} fill={`url(#trace-grad-${sensor})`} />
                  <path d={d} fill="none" stroke="var(--t-tint)" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" />
                </g>
              )
            })}
            {picked && picked.value !== null && (
              <g>
                <line x1={sx(picked.at)} y1={0} x2={sx(picked.at)} y2={H} stroke="var(--t-secondary)" strokeOpacity="0.4" strokeWidth="1" />
                <circle cx={sx(picked.at)} cy={sy(picked.value)} r={4} fill="var(--t-cell)" stroke="var(--t-tint)" strokeWidth="2" />
              </g>
            )}
          </svg>
          <div style={{ display: 'flex', justifyContent: 'space-between', marginTop: '0.25rem' }} className="tane-caption">
            {axis.map((label, i) => <span key={i}>{label}</span>)}
          </div>
        </div>
      )}
    </article>
  )
}

/** Growth day ruler with phase chapter strips (Gauges.kt DayRuler). */
export function DayRuler({
  day,
  today,
  maxDay,
  phases,
  onDay,
}: {
  day: number
  today: number
  maxDay: number
  phases: readonly Phase[]
  onDay: (d: number) => void
}) {
  const dragging = useRef(false)
  const segments = phases.map((ph, i) => ({
    name: ph.name,
    start: ph.start,
    end: i + 1 < phases.length ? phases[i + 1].start : maxDay + 1,
  }))
  const setFromPointer = (clientX: number, rect: DOMRect) => {
    const d = Math.round(((clientX - rect.left) / Math.max(1, rect.width)) * maxDay)
    onDay(Math.max(0, Math.min(maxDay, d)))
  }

  return (
    <div style={{ display: 'grid', gap: '0.4rem' }}>
      <div
        role="slider"
        tabIndex={0}
        aria-label="Umur tanaman untuk ilustrasi"
        aria-valuemin={0}
        aria-valuemax={maxDay}
        aria-valuenow={day}
        style={{ position: 'relative', height: '2.4rem', touchAction: 'pan-y', cursor: 'ew-resize' }}
        onPointerDown={e => {
          e.currentTarget.setPointerCapture(e.pointerId)
          dragging.current = true
          setFromPointer(e.clientX, e.currentTarget.getBoundingClientRect())
        }}
        onPointerMove={e => {
          if (dragging.current) setFromPointer(e.clientX, e.currentTarget.getBoundingClientRect())
        }}
        onPointerUp={() => { dragging.current = false }}
        onPointerCancel={() => { dragging.current = false }}
        onKeyDown={e => {
          if (e.key === 'ArrowLeft') { e.preventDefault(); onDay(Math.max(0, day - 1)) }
          if (e.key === 'ArrowRight') { e.preventDefault(); onDay(Math.min(maxDay, day + 1)) }
        }}
      >
        <svg viewBox="0 0 360 36" preserveAspectRatio="none" style={{ width: '100%', height: '100%', display: 'block' }} aria-hidden="true">
          {Array.from({ length: maxDay + 1 }, (_, d) => {
            if (maxDay > 95 && d % 2 !== 0 && d % 10 !== 0) return null
            const x = 3 + (d / maxDay) * 354
            const major = d % 10 === 0
            return <line key={d} x1={x} y1={major ? 8 : 14} x2={x} y2={22} stroke={major ? 'var(--t-secondary)' : 'var(--t-tertiary)'} strokeWidth="1" />
          })}
          {/* Today marker */}
          <line x1={3 + (today / maxDay) * 354} y1={4} x2={3 + (today / maxDay) * 354} y2={22} stroke="var(--t-tint)" strokeWidth="2.2" strokeLinecap="round" />
          {/* Phase chapter bars */}
          {segments.map(seg => {
            const x1 = 3 + (seg.start / maxDay) * 354
            const x2 = 3 + (Math.min(maxDay, seg.end) / maxDay) * 354
            const on = day >= seg.start && day < seg.end
            return <rect key={seg.name} x={x1} y={27} width={Math.max(2, x2 - x1 - 2)} height={4} rx={2} fill={on ? 'var(--t-tint)' : 'var(--t-fill)'} />
          })}
          {/* Active needle */}
          <line x1={3 + (day / maxDay) * 354} y1={0} x2={3 + (day / maxDay) * 354} y2={24} stroke="var(--t-ink)" strokeWidth="2.8" strokeLinecap="round" />
        </svg>
      </div>
      <div style={{ display: 'flex', justifyContent: 'space-between', gap: '0.5rem' }} className="tane-caption">
        {segments.filter(s => (s.end - s.start) / (maxDay + 1) > 0.14).map(s => (
          <span key={s.name}>{s.name}</span>
        ))}
      </div>
    </div>
  )
}

/** Daily care tick strip (Gauges.kt CareStrip). */
export function CareStrip({ marks }: { marks: CareMark[] }) {
  return (
    <div style={{ display: 'grid', gap: '0.55rem' }}>
      <div style={{ display: 'flex', alignItems: 'flex-end', justifyContent: 'space-between', gap: '3px', height: '1.75rem' }} aria-hidden="true">
        {marks.map((m, i) => (
          <span
            key={i}
            style={{
              width: 3,
              borderRadius: 99,
              height: m === 'water' ? 22 : m === 'check' ? 14 : 6,
              background: m === 'water' ? 'var(--t-water)' : m === 'check' ? 'var(--t-secondary)' : 'var(--t-tertiary)',
              opacity: m === 'none' ? 0.55 : 1,
            }}
          />
        ))}
      </div>
      <div style={{ display: 'flex', flexWrap: 'wrap', gap: '0.9rem' }} className="tane-footnote">
        <span style={{ display: 'inline-flex', alignItems: 'center', gap: '0.4rem' }}>
          <span style={{ width: 3, height: 10, borderRadius: 2, background: 'var(--t-water)' }} />Siram
        </span>
        <span style={{ display: 'inline-flex', alignItems: 'center', gap: '0.4rem' }}>
          <span style={{ width: 3, height: 10, borderRadius: 2, background: 'var(--t-secondary)' }} />Catatan lain
        </span>
        <span style={{ display: 'inline-flex', alignItems: 'center', gap: '0.4rem' }}>
          <span style={{ width: 3, height: 5, borderRadius: 2, background: 'var(--t-tertiary)' }} />Tidak ada catatan
        </span>
      </div>
    </div>
  )
}

/** Checkmark drawn smoothly once (320ms, zero repeat — DetailScreen.kt DrawnCheck). */
export function DrawnCheck({ color = 'currentColor' }: { color?: string }) {
  const still = useReducedMotion()
  const [done, setDone] = useState(still)
  useEffect(() => {
    if (still) { setDone(true); return }
    const id = requestAnimationFrame(() => setDone(true))
    return () => cancelAnimationFrame(id)
  }, [still])
  return (
    <svg width="22" height="22" viewBox="0 0 24 24" fill="none" aria-hidden="true">
      <path
        d="M5 12.5 L9.5 17 L19 7.5"
        stroke={color}
        strokeWidth="2.6"
        strokeLinecap="round"
        strokeLinejoin="round"
        strokeDasharray="24"
        strokeDashoffset={done ? 0 : 24}
        style={{ transition: still ? 'none' : 'stroke-dashoffset 320ms cubic-bezier(0.2, 0.8, 0.2, 1)' }}
      />
    </svg>
  )
}
