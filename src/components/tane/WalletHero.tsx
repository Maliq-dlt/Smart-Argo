import { useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react'
import { ArrowsLeftRight, ClockCounterClockwise, Lightning, ShieldCheck, Sun, type Icon } from '@phosphor-icons/react'
import { SINAR, grouped, nextSinarShare, wh, type EnergySummary, type RewardBalance } from '../../lib/taneDomain'
import { useReducedMotion } from '../../lib/taneHooks'
import { playGlide } from '../../lib/uiSound'
import { balanceHistory, resample, SAMPLES, type LedgerEntry } from '../../lib/walletHistory'
import { TaneSegmented } from './TaneCharts'

/** The wallet's round buttons, numbered as the wallet's sections (Android WalletAction). */
const WALLET_ACTIONS: { label: string; icon: Icon; section: number }[] = [
  { label: 'Tukar', icon: ArrowsLeftRight, section: 0 },
  { label: 'Riwayat', icon: ClockCounterClockwise, section: 3 },
  { label: 'Energi', icon: Lightning, section: 1 },
  { label: 'Banding', icon: ShieldCheck, section: 2 },
]

const TRAVEL_MS = 650, STAGGER_MS = 90
const inOut = (t: number) => (t < 0.5 ? 4 * t * t * t : 1 - (-2 * t + 2) ** 3 / 2)
/** The balance last seen on this device, so the light only flies for Sinar that came in since (Maliq 14 Des: not on
 *  every visit). ponytail: one value per kind of wallet, not per account; key it by account if several share a browser. */
const seenKey = (sample: boolean) => `tane.sinar.seen.${sample ? 'practice' : 'account'}`
function lastSeen(sample: boolean): number | null {
  try { const v = localStorage.getItem(seenKey(sample)); return v === null || !Number.isFinite(Number(v)) ? null : Number(v) } catch { return null }
}
function markSeen(sample: boolean, value: number) { try { localStorage.setItem(seenKey(sample), String(value)) } catch { /* private mode */ } }

const dayLabel = (ms: number) => new Date(ms).toLocaleDateString('id-ID', { weekday: 'short', day: 'numeric', month: 'short' })

/**
 * Top of the wallet, laid out like Android WalletHero (section 30): token, the balance large with its change over the
 * chosen range, the balance line (7 or 30 days, the pointer reads any day), what is held, today's panel and the way to
 * the next Sinar, then the round buttons. Practice shows today's Sinar arriving as points of light from the panel line.
 */
export default function WalletHero({ balance, summary, sample, ledger, section, onSection, withAppeal = true }: {
  balance: RewardBalance | null
  summary: EnergySummary | null
  sample: boolean
  ledger: LedgerEntry[]
  section?: number
  onSection?: (section: number) => void
  /** Banding needs an account; practice leaves it out. */
  withAppeal?: boolean
}) {
  const still = useReducedMotion()
  const target = balance?.available ?? null
  const today = summary?.days[summary.days.length - 1]
  // First visit in practice: today's Sinar arrive once. Afterwards only a balance that grew since the last visit moves.
  const [shown, setShown] = useState<number | null>(() => {
    if (target === null || still) return target
    const seen = lastSeen(sample)
    if (seen !== null) return Math.min(seen, target)
    return sample ? target - (today?.creditedPoints ?? 0) : target
  })
  useEffect(() => { if (shown !== null && shown === target) markSeen(sample, shown) }, [shown, target, sample])
  const heroRef = useRef<HTMLDivElement>(null), fromRef = useRef<HTMLSpanElement>(null), toRef = useRef<HTMLSpanElement>(null)

  // The light: a few points from today's panel along a soft arc into the balance's last digit, which steps up as they land.
  useEffect(() => {
    if (target === null) return
    const from = shown ?? target
    if (target <= from || still) { setShown(target); return }
    const hero = heroRef.current, a = fromRef.current, b = toRef.current
    if (!hero || !a || !b) { setShown(target); return }
    const drops = Math.min(5, target - from)
    const timers: number[] = [], dots: HTMLSpanElement[] = []
    timers.push(window.setTimeout(() => {
      const box = hero.getBoundingClientRect(), ra = a.getBoundingClientRect(), rb = b.getBoundingClientRect()
      const ax = ra.left + ra.width / 2 - box.left, ay = ra.top + ra.height / 2 - box.top
      const bx = rb.right - 10 - box.left, by = rb.top + rb.height / 2 - box.top
      for (let i = 0; i < drops; i++) {
        const dot = document.createElement('span')
        dot.className = 'tane-sinar-drop'
        hero.append(dot)
        dots.push(dot)
        const cx = bx + 18 * (i - (drops - 1) / 2), cy = ay
        const frames = Array.from({ length: 13 }, (_, f) => {
          const local = f / 12, u = inOut(local)
          const x = ax * (1 - u) ** 2 + cx * 2 * u * (1 - u) + bx * u * u
          const y = ay * (1 - u) ** 2 + cy * 2 * u * (1 - u) + by * u * u
          return { transform: `translate(${x}px, ${y}px)`, opacity: Math.min(local / 0.15, (1 - local) / 0.2, 1) }
        })
        const flight = dot.animate(frames, { duration: TRAVEL_MS, delay: i * STAGGER_MS, easing: 'linear', fill: 'both' })
        // The balance steps up when the first point lands (not on a timer, which runs ahead if the page is busy).
        if (i === 0) flight.finished.then(() => { setShown(target); playGlide(660, 990, 180, 0.03) }, () => {})
        if (i === drops - 1) flight.finished.then(() => dots.forEach(d => d.remove()), () => {})
      }
    }, 350)) // the screen arrives first
    return () => { timers.forEach(clearTimeout); dots.forEach(d => { d.getAnimations().forEach(a => a.cancel()); d.remove() }) }
    // eslint-disable-next-line react-hooks/exhaustive-deps -- runs when the balance changes; `shown` is where it starts
  }, [target, still])

  const [range, setRange] = useState(sample?1:0)
  const days = range === 0 ? 7 : 30
  const series = useMemo(() => target === null ? null : balanceHistory(target, ledger, Date.now(), days), [target, ledger, days])
  const change = series ? series[series.length - 1].balance - series[0].balance : 0

  return (
    <div ref={heroRef} className="tane-card tane-wallet-hero tane-arrive">
      <div className="leather-case">
        <div className="clay-card">
      <div className="tane-wallet-token">
        <span className="tane-wallet-coin"><Sun size={20} weight="fill" aria-hidden="true" /></span>
        <div>
          <div className="tane-headline">{SINAR.NAME}</div>
          <div className="tane-footnote">{SINAR.SYMBOL} · dari panel surya</div>
        </div>
        {sample && <span className="tane-capsule">Contoh</span>}
      </div>
      <div className="tane-wallet-balance">
        <span ref={toRef} key={shown ?? 'none'} className="tane-wallet-amount" aria-label={`${grouped(target ?? 0)} ${SINAR.NAME} tersedia${sample ? ', contoh' : ''}`}>
          {shown === null ? '—' : grouped(shown)}
        </span>
        <span className="tane-title3" style={{ color: 'var(--t-secondary)' }}>{SINAR.NAME}</span>
      </div>
        </div>
        <div className="wallet-pocket" aria-hidden="true"><i/><i/><span><Sun weight="fill" size={25}/></span></div>
      </div>
      {series && (
        <p className="tane-subhead" style={{ margin: 0, fontWeight: 600, color: change > 0 ? 'var(--t-tint)' : 'var(--t-secondary)' }}>
          {change > 0 ? `+${grouped(change)} ${SINAR.NAME} dalam ${days} hari` : change < 0 ? `−${grouped(-change)} ${SINAR.NAME} dalam ${days} hari` : `Tetap dalam ${days} hari`}
        </p>
      )}
      {balance && !balance.active && <p className="tane-footnote" style={{ margin: 0 }}>Program belum aktif di akun ini.</p>}
      {balance && balance.active && balance.reserved > 0 && <p className="tane-footnote" style={{ margin: 0 }}>{grouped(balance.reserved)} ditahan untuk penukaran</p>}
      {series && (
        <>
          <BalanceChart series={series} still={still} ledger={ledger}/>
          <TaneSegmented options={['7 hari', '30 hari']} index={range} onChange={setRange} label="Rentang saldo" />
        </>
      )}
      {today && (
        <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem', marginTop: '0.25rem' }}>
          <span ref={fromRef} style={{ display: 'inline-flex' }}><Sun size={18} style={{ color: 'var(--t-sun)' }} aria-hidden="true" /></span>
          <span className="tane-subhead" style={{ color: 'var(--t-ink)' }}>
            {today.windows === 0 ? 'Panel belum terbaca hari ini' : `Panel hari ini ${wh(today.solarWh)} · +${grouped(today.creditedPoints)} ${SINAR.NAME}`}
          </span>
        </div>
      )}
      {summary?.policy && (
        <div>
          <div className="tane-sun-bar"><span style={{ width: `${Math.round(nextSinarShare(summary.policy) * 100)}%` }} /></div>
          <p className="tane-footnote" style={{ margin: '0.4rem 0 0' }}>{wh(summary.policy.effectiveWh - summary.policy.remainderWh)} lagi menuju 1 {SINAR.NAME} berikutnya</p>
        </div>
      )}
      {onSection && (
        <div className="tane-wallet-actions" role="tablist" aria-label="Bagian dompet">
          {WALLET_ACTIONS.filter(a => withAppeal || a.section !== 2).map(({ label, icon: ActionIcon, section: s }) => (
            <button key={label} type="button" role="tab" aria-selected={section === s} onClick={() => onSection(s)}>
              <span><ActionIcon size={22} aria-hidden="true" /></span>{label}
            </button>
          ))}
        </div>
      )}
    </div>
  )
}

/** Balance line: morphs between ranges (both squeezed into the same samples), the pointer reads any day. */
function BalanceChart({ series, still, ledger }: { ledger:LedgerEntry[]; series: { day: number; balance: number }[]; still: boolean }) {
  const W = 320, H = 96, PAD = 6
  const target = useMemo(() => resample(series.map(d => d.balance)), [series])
  const [shape, setShape] = useState(target)
  const shapeRef = useRef(target)
  const [read, setRead] = useState<number | null>(null)
  useLayoutEffect(() => {
    const from = shapeRef.current
    if (still) { shapeRef.current = target; setShape(target); return }
    const began = performance.now()
    let raf = requestAnimationFrame(function step(now) {
      const p = inOut(Math.min(1, (now - began) / 400))
      const next = from.map((v, k) => v + (target[k] - v) * p)
      shapeRef.current = next
      setShape(next)
      if (p < 1) raf = requestAnimationFrame(step)
    })
    return () => cancelAnimationFrame(raf)
  }, [target, still])
  const x = (k: number) => PAD + (k / (SAMPLES - 1)) * (W - PAD * 2)
  const y = (v: number) => PAD + (1 - v) * (H - PAD * 2)
  const line = shape.map((v, k) => `${k ? 'L' : 'M'}${x(k).toFixed(1)},${y(v).toFixed(1)}`).join('')
  const pick = read === null ? series.length - 1 : Math.min(read,series.length-1)
  const debits=ledger.filter(e=>e.points<0 && e.at>=series[0].day)
  const sk = Math.round((pick / Math.max(1, series.length - 1)) * (SAMPLES - 1))
  return (
    <div className="tane-balance-chart">
      <p className="tane-footnote" aria-live="polite" style={{ margin: 0 }}>
        {dayLabel(series[pick].day)} · <b style={{ color: 'var(--t-ink)' }}>{grouped(series[pick].balance)} {SINAR.NAME}</b>
      </p>
      <div className="tane-balance-plot">
      <svg viewBox={`0 0 ${W} ${H}`} preserveAspectRatio="none" role="img" aria-label={`Saldo ${SINAR.NAME} ${series.length} hari terakhir`}
        onPointerMove={e => {
          const r = e.currentTarget.getBoundingClientRect()
          const share = Math.min(1, Math.max(0, (e.clientX - r.left - (PAD / W) * r.width) / (r.width * (1 - (2 * PAD) / W))))
          setRead(Math.round(share * (series.length - 1)))
        }}
        onPointerLeave={() => setRead(null)}>
        <path d={`${line}L${x(SAMPLES - 1)},${H}L${x(0)},${H}Z`} className="tane-balance-area" />
        <path d={line} className="tane-balance-line" vectorEffect="non-scaling-stroke" />
        <line x1={x(sk)} x2={x(sk)} y1={0} y2={H} className="tane-balance-rule" vectorEffect="non-scaling-stroke" />
      </svg>
      {debits.map(entry=>{
        const index=series.findIndex(d=>new Date(d.day).toDateString()===new Date(entry.at).toDateString())
        if(index<0)return null
        const k=Math.round(index/(series.length-1)*(SAMPLES-1))
        return <span className="debit-pin" key={entry.id} style={{left:x(k)/W*100+'%',top:y(shape[k])/H*100+'%'}}/>
      })}
      <span className="tane-balance-dot" style={{ left: `${(x(sk) / W) * 100}%`, top: `${(y(shape[sk]) / H) * 100}%` }} aria-hidden="true" />
      </div>
      {debits.map(e=><div className="debit-note" key={e.id}><b>−{grouped(-e.points)} Sinar</b> · {e.note || 'Keluar'} · {dayLabel(e.at)}</div>)}
    </div>
  )
}
