import { useEffect, useMemo, useState } from 'react'
import { ArrowLeft, ArrowsClockwise, Info, Sun } from '@phosphor-icons/react'
import {
  SINAR,
  formatLongDay,
  formatShortDay,
  grouped,
  halvingSchedule,
  nextSinarShare,
  sampleWallet,
  wh,
  type EnergyPolicy,
  type EnergySummary,
  type RewardBalance,
} from '../../lib/taneDomain'
import { parseRewardWorkspace, type RewardWorkspace } from '../../lib/productRewardClient'
import { parseEnergyWorkspace, type EnergyWorkspace } from '../../lib/productEnergyClient'
import type { ProductAccountClient } from '../../lib/productAccountClient'
import { RollingCount, TaneSegmented } from './TaneCharts'
import ProductRewards from '../ProductRewards'
import ProductEnergy from '../ProductEnergy'
import ProductRewardCases from '../ProductRewardCases'

/** Quiet header capsule opening Dompet Sinar (Wallet.kt SinarCapsule). */
export function SinarCapsule({ available, onClick }: { available: number; onClick: () => void }) {
  return (
    <button
      type="button"
      className="tane-capsule tane-capsule-sun"
      onClick={onClick}
      aria-label={`${grouped(available)} ${SINAR.NAME}. Buka dompet`}
    >
      <Sun size={16} weight="bold" aria-hidden="true" />
      <span>{grouped(available)}</span>
    </button>
  )
}

/** Practice badge beside the title (Gauges.kt PracticeCapsule). */
export function PracticeCapsule({ onClick }: { onClick: () => void }) {
  return (
    <button type="button" className="tane-capsule" onClick={onClick} aria-label="Tentang mode latihan">
      <Info size={16} aria-hidden="true" />
      <span>Latihan</span>
    </button>
  )
}

/** Desktop-web companion Bento card for Hari ini — shows Sinar balance + solar progress + 7d spark bars. */
export function SinarMiniCard({
  balance,
  summary,
  sample,
  onOpen,
}: {
  balance: RewardBalance
  summary: EnergySummary
  sample: boolean
  onOpen: () => void
}) {
  const today = summary.days[summary.days.length - 1]
  const top = Math.max(1, ...summary.days.map(d => d.solarWh))
  const share = summary.policy ? nextSinarShare(summary.policy) : 0
  return (
    <section
      className="tane-card tane-card-interactive tane-arrive tane-arrive-2"
      role="button"
      tabIndex={0}
      onClick={onOpen}
      onKeyDown={e => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); onOpen() } }}
      aria-label={`Dompet ${SINAR.NAME}: ${grouped(balance.available)} ${SINAR.NAME}`}
      style={{ display: 'flex', flexDirection: 'column', justifyContent: 'space-between', gap: '0.75rem' }}
    >
      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '0.5rem' }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
          <Sun size={18} weight="fill" style={{ color: 'var(--t-sun)' }} aria-hidden="true" />
          <span className="tane-headline">Dompet {SINAR.NAME}</span>
        </div>
        {sample && <span className="tane-capsule" style={{ minHeight: '1.55rem', padding: '0.15rem 0.6rem', fontSize: '0.72rem' }}>Contoh</span>}
      </div>

      <div style={{ display: 'flex', alignItems: 'flex-end', justifyContent: 'space-between', gap: '1rem' }}>
        <div>
          <div style={{ display: 'flex', alignItems: 'baseline', gap: '0.45rem' }}>
            <RollingCount value={balance.available} className="tane-title1" />
            <span className="tane-subhead">{SINAR.NAME}</span>
          </div>
          {today && (
            <div className="tane-footnote" style={{ marginTop: '0.15rem' }}>
              {today.windows === 0 ? 'Panel belum terbaca hari ini' : `Hari ini ${wh(today.solarWh)} · +${grouped(today.creditedPoints)} ${SINAR.NAME}`}
            </div>
          )}
        </div>
        <div style={{ display: 'flex', alignItems: 'flex-end', gap: '4px', height: '2.4rem', minWidth: '5.5rem' }} aria-hidden="true">
          {summary.days.map((d, i) => (
            <span
              key={i}
              style={{
                flex: 1,
                borderRadius: 4,
                height: `${Math.max(12, (d.solarWh / top) * 100)}%`,
                background: 'var(--t-sun)',
                opacity: i === summary.days.length - 1 ? 1 : 0.34,
              }}
            />
          ))}
        </div>
      </div>

      {summary.policy && (
        <div>
          <div className="tane-sun-bar">
            <span style={{ width: `${Math.round(share * 100)}%` }} />
          </div>
          <p className="tane-footnote" style={{ marginTop: '0.35rem' }}>
            {wh(summary.policy.effectiveWh - summary.policy.remainderWh)} lagi menuju 1 {SINAR.NAME} berikutnya
          </p>
        </div>
      )}
    </section>
  )
}

/** 7-day solar panel bar chart (Wallet.kt EnergyWeek). */
function EnergyWeekChart({ summary }: { summary: EnergySummary }) {
  const days = summary.days
  const [selected, setSelected] = useState(Math.max(0, days.length - 1))
  if (!days.length) return null
  const top = Math.max(1, ...days.map(d => d.solarWh))
  const active = days[Math.min(selected, days.length - 1)]

  return (
    <section className="tane-card tane-arrive tane-arrive-2">
      <h3 className="tane-headline">Energi panel</h3>
      <p className="tane-subhead" style={{ marginTop: '0.15rem' }}>
        {formatLongDay(active.date).replace(/^\w/, c => c.toUpperCase())} ·{' '}
        {active.windows === 0 ? 'belum ada bacaan' : `${wh(active.solarWh)} · +${grouped(active.creditedPoints)} ${SINAR.NAME}`}
      </p>
      <div
        style={{ display: 'grid', gridTemplateColumns: `repeat(${days.length}, minmax(0, 1fr))`, gap: '0.5rem', alignItems: 'end', height: '8.5rem', marginTop: '1rem' }}
      >
        {days.map((d, i) => {
          const pct = Math.max(4, (d.solarWh / top) * 100)
          return (
            <button
              key={i}
              type="button"
              onMouseEnter={() => setSelected(i)}
              onClick={() => setSelected(i)}
              aria-label={`${formatLongDay(d.date)}: ${wh(d.solarWh)}, +${grouped(d.creditedPoints)} ${SINAR.NAME}`}
              style={{
                height: '100%',
                border: 0,
                background: 'none',
                padding: 0,
                display: 'flex',
                flexDirection: 'column',
                justifyContent: 'flex-end',
                alignItems: 'center',
                gap: '0.4rem',
              }}
            >
              <span
                style={{
                  width: 'min(2.25rem, 72%)',
                  height: `${pct}%`,
                  borderRadius: 7,
                  background: 'var(--t-sun)',
                  opacity: i === selected ? 1 : 0.34,
                  transition: 'opacity 180ms cubic-bezier(0.22, 1, 0.36, 1)',
                }}
              />
              <span className="tane-caption" style={{ color: i === selected ? 'var(--t-ink)' : 'var(--t-tertiary)' }}>
                {formatShortDay(d.date)}
              </span>
            </button>
          )
        })}
      </div>
      {summary.policy && (
        <p className="tane-footnote" style={{ marginTop: '0.75rem' }}>
          Paling banyak {grouped(summary.policy.dailyCap)} {SINAR.NAME} sehari.
        </p>
      )}
    </section>
  )
}

/** Interactive falling-step halving emission schedule (Wallet.kt HalvingSteps). */
function HalvingStepsChart({ policy }: { policy: EnergyPolicy }) {
  const eras = useMemo(() => halvingSchedule(policy), [policy])
  const nowIdx = Math.max(0, eras.findIndex(e => e.index === policy.era))
  const [selected, setSelected] = useState(nowIdx)
  const era = eras[Math.min(selected, eras.length - 1)]
  const formatDate = (ms: number) => new Date(ms).toLocaleDateString('id-ID', { day: 'numeric', month: 'short', year: 'numeric' })
  const whenText = selected === nowIdx ? 'sekarang' : era.startsAt === null ? 'sejak awal' : `mulai ${formatDate(era.startsAt)}`
  const nextText = policy.nextHalvingAt ? `Halving berikutnya ${formatDate(policy.nextHalvingAt)}.` : 'Belum ada jadwal halving.'

  const W = 320, H = 112, PAD = 10
  const slot = W / Math.max(1, eras.length)
  const yOf = (i: number) => PAD + (H - PAD * 2) * (1 - eras[0].whPerSinar / eras[i].whPerSinar)

  return (
    <section className="tane-card tane-arrive tane-arrive-3">
      <h3 className="tane-headline">Halving</h3>
      <p className="tane-subhead" style={{ marginTop: '0.15rem' }}>
        Era {era.index + 1} · 1 {SINAR.NAME} = {wh(era.whPerSinar)} · {whenText}
      </p>
      {eras.length > 1 && (
        <div
          style={{ marginTop: '0.9rem', cursor: 'pointer' }}
          onMouseMove={e => {
            const rect = e.currentTarget.getBoundingClientRect()
            const idx = Math.max(0, Math.min(eras.length - 1, Math.floor(((e.clientX - rect.left) / Math.max(1, rect.width)) * eras.length)))
            setSelected(idx)
          }}
          onClick={e => {
            const rect = e.currentTarget.getBoundingClientRect()
            const idx = Math.max(0, Math.min(eras.length - 1, Math.floor(((e.clientX - rect.left) / Math.max(1, rect.width)) * eras.length)))
            setSelected(idx)
          }}
        >
          <svg viewBox={`0 0 ${W} ${H}`} style={{ width: '100%', height: '7rem', display: 'block' }} aria-label={`Jadwal halving era ${policy.era + 1}`}>
            {eras.map((item, i) => {
              const x0 = i * slot, x1 = (i + 1) * slot
              const yPrev = i === 0 ? yOf(0) : yOf(i - 1)
              const yCurr = yOf(i)
              const color = i === nowIdx ? 'var(--t-sun)' : i < nowIdx ? 'var(--t-tertiary)' : 'var(--t-sun)'
              return (
                <path
                  key={item.index}
                  d={`M${x0},${yPrev} L${x0},${yCurr} L${x1},${yCurr}`}
                  fill="none"
                  stroke={color}
                  strokeOpacity={i > nowIdx ? 0.45 : 1}
                  strokeWidth="3"
                  strokeLinecap="round"
                  strokeDasharray={i > nowIdx ? '8 7' : undefined}
                />
              )
            })}
            <circle
              cx={selected * slot + slot / 2}
              cy={yOf(selected)}
              r={6}
              fill={selected === nowIdx ? 'var(--t-sun)' : 'var(--t-ink)'}
            />
          </svg>
        </div>
      )}
      <p className="tane-footnote" style={{ marginTop: '0.5rem' }}>{nextText}</p>
    </section>
  )
}

/** Honest roadmap card (Wallet.kt OnChainPlan). */
function OnChainPlanCard() {
  const steps = [
    { label: 'Sekarang', text: `Tukar ${SINAR.NAME} dengan hadiah di Tane. Belum bernilai uang.`, live: true },
    { label: 'Berikutnya', text: `${SINAR.NAME} menjadi token ERC-20 di Ethereum (${SINAR.SYMBOL}), tersimpan di dompet Anda sendiri.`, live: false },
    { label: 'Nanti', text: `Tukar ${SINAR.NAME} ke USDT dengan harga pasar.`, live: false },
  ]
  return (
    <section className="tane-card tane-arrive tane-arrive-4">
      <h3 className="tane-headline">Rencana {SINAR.NAME}</h3>
      <div style={{ display: 'grid', gap: '0.85rem', marginTop: '0.85rem' }}>
        {steps.map(s => (
          <div key={s.label} style={{ display: 'flex', gap: '0.75rem', alignItems: 'flex-start' }}>
            <span style={{ width: 10, height: 10, borderRadius: '50%', marginTop: 5, flex: 'none', background: s.live ? 'var(--t-sun)' : 'var(--t-fill)' }} />
            <div>
              <div style={{ fontWeight: 600, fontSize: '0.92rem', color: s.live ? 'var(--t-ink)' : 'var(--t-secondary)' }}>{s.label}</div>
              <div className="tane-footnote">{s.text}</div>
            </div>
          </div>
        ))}
      </div>
    </section>
  )
}

function summaryFromWorkspaces(reward: RewardWorkspace | null, energy: EnergyWorkspace | null): EnergySummary | null {
  if (!reward && !energy) return null
  const today = new Date()
  today.setHours(0, 0, 0, 0)
  const days = Array.from({ length: 7 }, (_, i) => {
    const date = new Date(today.getTime() - (6 - i) * 86_400_000)
    const key = date.toISOString().slice(0, 10)
    const rows = (energy?.windows ?? []).filter(w => w.start_at.slice(0, 10) === key)
    return {
      date,
      windows: rows.length,
      solarWh: rows.reduce((s, r) => s + r.solar_harvest_wh, 0),
      loadWh: rows.reduce((s, r) => s + r.load_wh, 0),
      creditedPoints: rows.reduce((s, r) => s + r.credited_points, 0),
    }
  })
  const pol = reward?.policy
  const policy: EnergyPolicy | null = pol ? {
    version: pol.version,
    whPerSinar: pol.wh_per_point,
    era: pol.effective_wh_per_point && pol.effective_wh_per_point > pol.wh_per_point
      ? Math.round(Math.log2(pol.effective_wh_per_point / pol.wh_per_point))
      : 0,
    effectiveWh: pol.effective_wh_per_point ?? pol.wh_per_point,
    remainderWh: 0,
    dailyCap: pol.daily_point_cap,
    halvingDays: pol.halving_days ?? null,
    nextHalvingAt: pol.next_halving_at ? Date.parse(pol.next_halving_at) : null,
  } : null
  return { days, policy }
}

/** Complete Dompet Sinar screen (#dompet) — 1:1 port of Android RewardsScreen + Wallet.kt. */
export default function SinarWalletScreen({
  client,
  signedIn,
  onBack,
}: {
  client: ProductAccountClient | null
  signedIn: boolean
  onBack: () => void
}) {
  const [section, setSection] = useState(0)
  const [rewardData, setRewardData] = useState<RewardWorkspace | null>(null)
  const [energyData, setEnergyData] = useState<EnergyWorkspace | null>(null)
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')
  const [rev, setRev] = useState(0)

  const demo = !signedIn || !client
  const sample = useMemo(() => sampleWallet(new Date()), [])

  useEffect(() => {
    if (demo || !client) return
    let live = true
    setLoading(true); setError('')
    Promise.allSettled([
      client.rpc('reward_workspace').then(parseRewardWorkspace),
      client.rpc('energy_workspace').then(parseEnergyWorkspace),
    ]).then(([r, e]) => {
      if (!live) return
      if (r.status === 'fulfilled') setRewardData(r.value)
      if (e.status === 'fulfilled') setEnergyData(e.value)
      if (r.status === 'rejected' && e.status === 'rejected') setError('Data dompet belum dapat dimuat.')
    }).finally(() => { if (live) setLoading(false) })
    return () => { live = false }
  }, [client, demo, rev])

  const liveBalance: RewardBalance | null = rewardData ? {
    confirmed: rewardData.balance.confirmed_points,
    reserved: rewardData.balance.reserved_points,
    available: rewardData.balance.available_points,
    active: rewardData.policy !== null,
  } : null
  const liveSummary = useMemo(() => summaryFromWorkspaces(rewardData, energyData), [rewardData, energyData])

  const heroBalance = demo ? sample.balance : liveBalance
  const heroSummary = demo ? sample.summary : liveSummary
  const today = heroSummary?.days[heroSummary.days.length - 1]

  return (
    <div className="tane-screen">
      <header className="tane-header">
        <div className="tane-header-left">
          <button type="button" className="tane-btn tane-btn-plain" onClick={onBack} style={{ paddingLeft: 0 }}>
            <ArrowLeft size={18} aria-hidden="true" />Kembali
          </button>
          <h1 className="tane-large-title">Dompet {SINAR.NAME}</h1>
        </div>
        {!demo && (
          <button type="button" className="tane-btn tane-btn-tinted" disabled={loading} onClick={() => setRev(v => v + 1)}>
            <ArrowsClockwise size={17} aria-hidden="true" />{loading ? 'Memuat…' : 'Segarkan'}
          </button>
        )}
      </header>

      {error && <div className="error-banner" role="alert"><span>{error}</span></div>}

      {/* Wallet Hero */}
      <section className="tane-card tane-arrive">
        <div style={{ display: 'flex', alignItems: 'baseline', justifyContent: 'space-between', gap: '0.75rem', flexWrap: 'wrap' }}>
          <div style={{ display: 'flex', alignItems: 'baseline', gap: '0.6rem' }}>
            <RollingCount value={heroBalance?.available ?? null} className="tane-rolling-num" />
            <span className="tane-title3" style={{ color: 'var(--t-secondary)' }}>{SINAR.NAME}</span>
          </div>
          {demo && <span className="tane-capsule">Contoh</span>}
        </div>
        {heroBalance && !heroBalance.active && (
          <p className="tane-footnote" style={{ marginTop: '0.35rem' }}>Program belum aktif di akun ini.</p>
        )}
        {heroBalance && heroBalance.reserved > 0 && (
          <p className="tane-footnote" style={{ marginTop: '0.35rem' }}>
            {grouped(heroBalance.reserved)} ditahan untuk penukaran
          </p>
        )}
        {today && (
          <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem', marginTop: '1rem' }}>
            <Sun size={18} style={{ color: 'var(--t-sun)' }} aria-hidden="true" />
            <span className="tane-subhead" style={{ color: 'var(--t-ink)' }}>
              {today.windows === 0
                ? 'Panel belum terbaca hari ini'
                : `Panel hari ini ${wh(today.solarWh)} · +${grouped(today.creditedPoints)} ${SINAR.NAME}`}
            </span>
          </div>
        )}
        {heroSummary?.policy && (
          <>
            <div className="tane-sun-bar">
              <span style={{ width: `${Math.round(nextSinarShare(heroSummary.policy) * 100)}%` }} />
            </div>
            <p className="tane-footnote" style={{ marginTop: '0.4rem' }}>
              {wh(heroSummary.policy.effectiveWh - heroSummary.policy.remainderWh)} lagi menuju 1 {SINAR.NAME} berikutnya
            </p>
          </>
        )}
      </section>

      {demo ? (
        <>
          <div className="tane-wallet-grid">
            <EnergyWeekChart summary={sample.summary} />
            {sample.summary.policy && <HalvingStepsChart policy={sample.summary.policy} />}
          </div>
          <OnChainPlanCard />
          <p className="tane-footnote" style={{ padding: '0 0.25rem' }}>
            Contoh tampilan. Masuk ke akun agar panel Anda sendiri menghasilkan {SINAR.NAME}; latihan tidak menghasilkan {SINAR.NAME}.
          </p>
        </>
      ) : (
        <>
          <div style={{ maxWidth: '28rem' }}>
            <TaneSegmented options={['Tukar', 'Energi', 'Banding']} index={section} onChange={setSection} label="Bagian dompet Sinar" />
          </div>
          {section === 0 && (
            <div style={{ display: 'grid', gap: '1rem' }}>
              <ProductRewards client={client!} onSessionExpired={() => { location.hash = '#masuk' }} />
              <OnChainPlanCard />
            </div>
          )}
          {section === 1 && (
            <div style={{ display: 'grid', gap: '1rem' }}>
              <div className="tane-wallet-grid">
                {heroSummary && <EnergyWeekChart summary={heroSummary} />}
                {heroSummary?.policy && <HalvingStepsChart policy={heroSummary.policy} />}
              </div>
              <ProductEnergy client={client!} onSessionExpired={() => { location.hash = '#masuk' }} />
            </div>
          )}
          {section === 2 && <ProductRewardCases client={client!} onSessionExpired={() => { location.hash = '#masuk' }} />}
        </>
      )}
    </div>
  )
}
