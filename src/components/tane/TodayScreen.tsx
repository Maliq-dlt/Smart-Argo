import { useEffect, useMemo, useState } from 'react'
import { ArrowsClockwise, CaretRight, Drop, Flask, Leaf, Moon, Plus, ShieldCheck, Sun, SunHorizon, Thermometer, Waveform } from '@phosphor-icons/react'
import {
  dayTrace,
  drynessOf,
  formatIndonesianDay,
  formatValue,
  hello,
  potMoistureWord,
  phWord,
  pickFocusPot,
  referenceFor,
  relativeTimeLabel,
  sampleWallet,
  statusSentence,
  statusWords,
  temperatureWord,
  valueWithUnit,
  type EnergySummary,
  type RewardBalance,
  type TanePot,
  type TaneReading,
  type Tone,
} from '../../lib/taneDomain'
import { playGlide } from '../../lib/uiSound'
import { Dialog, DialogContent, DialogDescription, DialogTitle } from '../ui/dialog'
import BrandMark from './BrandMark'
import { SKY_SPEC, skyFor } from '../../lib/taneHooks'
import PlantRenderStage from './PlantRenderStage'
import { DayBars, Rolling, RollingPercent } from './TaneCharts'
import { PracticeCapsule, SinarCapsule, SinarMiniCard } from './SinarWalletScreen'

function toneClass(tone: Tone | undefined): string {
  if (tone === 'dry') return 'tane-tone-dry'
  if (tone === 'wet') return 'tane-tone-wet'
  if (tone === 'ok') return 'tane-tone-ok'
  return 'tane-tone-muted'
}

/** Crisp inline 16-bit pixel-art sprout badge (zero external assets). */
function PixelSprout({ size = 20 }: { size?: number }) {
  return (
    <svg width={size} height={size} viewBox="0 0 12 12" shapeRendering="crispEdges" aria-hidden="true">
      <rect x="5" y="7" width="2" height="4" fill="#4f8f34" />
      <rect x="4" y="10" width="4" height="1" fill="#6b4423" />
      <rect x="2" y="4" width="3" height="2" fill="#5fb03b" />
      <rect x="3" y="3" width="2" height="1" fill="#8fd65a" />
      <rect x="4" y="6" width="1" height="1" fill="#4f8f34" />
      <rect x="7" y="4" width="3" height="2" fill="#5fb03b" />
      <rect x="7" y="3" width="2" height="1" fill="#8fd65a" />
      <rect x="7" y="6" width="1" height="1" fill="#4f8f34" />
      <rect x="5" y="5" width="2" height="2" fill="#4f8f34" />
    </svg>
  )
}

/** Crisp inline 16-bit pixel-art watering can for dry/water actions. */
function PixelWateringCan({ size = 18 }: { size?: number }) {
  return (
    <svg width={size} height={size} viewBox="0 0 12 12" shapeRendering="crispEdges" aria-hidden="true">
      <rect x="4" y="4" width="5" height="5" fill="#4a90b8" />
      <rect x="4" y="4" width="5" height="1" fill="#8fd0f2" />
      <rect x="4" y="8" width="5" height="1" fill="#2c5e7a" />
      <rect x="9" y="5" width="2" height="1" fill="#4a90b8" />
      <rect x="9" y="7" width="2" height="1" fill="#2c5e7a" />
      <rect x="10" y="6" width="1" height="1" fill="#4a90b8" />
      <rect x="2" y="5" width="2" height="1" fill="#4a90b8" />
      <rect x="1" y="4" width="1" height="2" fill="#8fd0f2" />
      <rect x="5" y="2" width="3" height="1" fill="#d9a441" />
      <rect x="5" y="3" width="1" height="1" fill="#d9a441" />
      <rect x="7" y="3" width="1" height="1" fill="#d9a441" />
    </svg>
  )
}

/** Crisp inline 16-bit pixel-art wooden signpost icon for plot groups. */
function PixelSignpost({ size = 18 }: { size?: number }) {
  return (
    <svg width={size} height={size} viewBox="0 0 12 12" shapeRendering="crispEdges" aria-hidden="true">
      <rect x="5" y="7" width="2" height="4" fill="#6b3d1e" />
      <rect x="5" y="7" width="1" height="4" fill="#8c542b" />
      <rect x="1" y="2" width="9" height="5" fill="#b8783e" />
      <rect x="1" y="2" width="9" height="1" fill="#dca161" />
      <rect x="1" y="6" width="9" height="1" fill="#7c4720" />
      <rect x="10" y="3" width="1" height="3" fill="#b8783e" />
      <rect x="2" y="4" width="6" height="1" fill="#6b3d1e" />
    </svg>
  )
}

/** Time-of-day label & icon for the classic Stardew/Harvest Moon HUD clock box. */
function dayPeriodMeta(hour: number): { label: string; kind: 'morning' | 'day' | 'dusk' | 'night' } {
  if (hour >= 5 && hour < 10) return { label: 'Pagi', kind: 'morning' }
  if (hour >= 10 && hour < 16) return { label: 'Siang', kind: 'day' }
  if (hour >= 16 && hour < 19) return { label: 'Sore', kind: 'dusk' }
  return { label: 'Malam', kind: 'night' }
}

export interface TodayScreenProps {
  pots: TanePot[]
  historyOf: (pot: TanePot) => TaneReading[]
  displayName: string
  demo: boolean
  signedIn: boolean
  refreshing?: boolean
  walletBalance: RewardBalance | null
  walletSummary: EnergySummary | null
  openSlots?: { id: string; name: string; siteName: string }[]
  pendingWaterPotId?: string | null
  onRefresh?: () => void
  onOpenPot: (pot: TanePot) => void
  onQuickWater: (pot: TanePot) => void
  onUndoWater: () => void
  onOpenWallet: () => void
  onAddPot: () => void
  onOpenSlot?: (slotId: string) => void
  onOpenPracticeGuide?: () => void
}

/**
 * Halaman "Hari ini" bertema cozy farm RPG (Stardew Valley & Harvest Moon).
 * Menggunakan 100% data & fitur asli Tane tanpa fitur palsu.
 */
export default function TodayScreen({
  pots,
  historyOf,
  displayName,
  demo,
  signedIn,
  refreshing = false,
  walletBalance,
  walletSummary,
  openSlots = [],
  pendingWaterPotId = null,
  onRefresh,
  onOpenPot,
  onQuickWater,
  onUndoWater,
  onOpenWallet,
  onAddPot,
  onOpenSlot,
}: TodayScreenProps) {
  const [now, setNow] = useState(() => new Date())
  const [placeFilter, setPlaceFilter] = useState<string | null>(null)
  const [aboutPractice, setAboutPractice] = useState(false)

  useEffect(() => {
    const id = window.setInterval(() => setNow(new Date()), 60_000)
    return () => clearInterval(id)
  }, [])

  const places = useMemo(() => {
    const set = new Set<string>()
    for (const p of pots) if (p.place) set.add(p.place)
    return [...set]
  }, [pots])

  const visiblePots = useMemo(
    () => (placeFilter ? pots.filter(p => p.place === placeFilter) : pots),
    [pots, placeFilter],
  )

  const focus = useMemo(() => pickFocusPot(visiblePots), [visiblePots])
  const rest = useMemo(() => visiblePots.filter(p => p.id !== focus?.id), [visiblePots, focus])

  const focusRef = focus ? referenceFor(focus.speciesId) : null
  const unwired = signedIn && pots.length > 0 && pots.every(p => p.moisture === null && p.measuredAt === null)
  const focusReadings = useMemo(() => (focus ? historyOf(focus) : []), [focus, historyOf])
  const focusTrace = useMemo(
    () => (focus ? dayTrace(focusReadings) : null),
    [focus, focusReadings],
  )

  const summaryStats = useMemo(() => {
    const needWater = pots.filter(p => p.attention === 'needs_water').length
    const validMoist = pots.map(p => p.moisture).filter((v): v is number => v !== null)
    const avgMoist = validMoist.length ? Math.round(validMoist.reduce((a, b) => a + b, 0) / validMoist.length) : null
    const attentionList = pots.filter(p => p.attention === 'needs_water' || p.attention === 'stale').slice(0, 3)
    return { total: pots.length, needWater, avgMoist, attentionList }
  }, [pots])

  const fallbackSample = useMemo(() => sampleWallet(), [])
  const shownBalance = walletBalance ?? (demo ? fallbackSample.balance : null)
  const shownSummary = walletSummary ?? (demo ? fallbackSample.summary : null)
  const walletIsSample = demo

  const allFine = useMemo(() => pots.every(p => p.attention === 'fine' && !p.wet), [pots])
  const focusWord = focus ? potMoistureWord(focus, focusRef) : null
  const focusTempWord = focus ? temperatureWord(focus.temperature, focusRef) : null
  const focusPhWord = focus ? phWord(focus.ph, focusRef) : null
  const focusSentence = !focus ? '' : focus.moisture === null && focus.measuredAt === null ? 'Menunggu bacaan pertama dari sensor.' : statusSentence(focus.attention, focus.wet, allFine, focus.measuredAt ? relativeTimeLabel(focus.measuredAt, now.getTime()) : null)
  const focusMeasured = focus?.measuredAt ? (focus.demo ? 'Contoh bacaan terakhir' : `Diukur ${relativeTimeLabel(focus.measuredAt, now.getTime())}`) : focus?.moisture != null ? 'Waktu belum tersedia' : 'Belum ada bacaan'
  const showQuickWater = focus !== null && (focus.attention === 'needs_water' || pendingWaterPotId === focus.id)
  const undoingFocus = focus !== null && pendingWaterPotId === focus.id

  const period = dayPeriodMeta(now.getHours())
  const timeText = now.toLocaleTimeString('id-ID', { hour: '2-digit', minute: '2-digit' })
  const shortDate = now.toLocaleDateString('id-ID', { weekday: 'short', day: 'numeric', month: 'short' })
  const focusMoistPct = focus?.moisture !== null && focus?.moisture !== undefined ? Math.max(0, Math.min(100, Math.round(focus.moisture))) : 0

  const restByPlace = useMemo(() => {
    const groups = new Map<string, TanePot[]>()
    for (const p of rest) {
      const key = p.place || 'Pot saya'
      const arr = groups.get(key)
      if (arr) arr.push(p)
      else groups.set(key, [p])
    }
    return [...groups.entries()]
  }, [rest])

  const handleWaterClick = (pot: TanePot) => {
    playGlide(520, 780, 150, 0.03)
    onQuickWater(pot)
  }

  return (
    <div className="tane-screen tane-farm" aria-label="Hari ini">
      {/* Scenic pixel-art farm sky header (Stardew Valley & Harvest Moon vibes) */}
      <header className="tane-farm-hero tane-arrive">
        <img className="tane-farm-hero-bg is-day" src="./stardew-farm-banner.jpg" alt="" aria-hidden="true" />
        <img className="tane-farm-hero-bg is-night" src="./stardew-farm-banner-night.jpg" alt="" aria-hidden="true" />
        <div className="tane-farm-stars" aria-hidden="true" />
        <div className="tane-farm-hero-scrim" aria-hidden="true" />

        <div className="tane-farm-hero-left">
          <span className="tane-phone-only"><BrandMark size={36} playful /></span>
          <div className="tane-farm-sign">
            <span className="tane-farm-sign-icon"><PixelSprout size={22} /></span>
            <div>
              <h1 className="tane-farm-title">{hello(now.getHours(), displayName)}</h1>
              <p className="tane-farm-sub">{formatIndonesianDay(now)}</p>
            </div>
          </div>
          {demo && <PracticeCapsule onClick={() => setAboutPractice(true)} />}
        </div>

        {/* Classic Stardew Valley top-right Day / Time HUD Plaque */}
        <div className="tane-farm-hud-group">
          <div className="tane-farm-hud" aria-label={`${shortDate}, ${period.label} ${timeText}`}>
            <div className="tane-farm-hud-top">
              <span className="tane-farm-hud-day">{shortDate}</span>
            </div>
            <div className="tane-farm-hud-bottom">
              <span className="tane-farm-hud-period" data-period={period.kind} aria-hidden="true">
                {period.kind === 'night' ? <Moon size={15} weight="fill" /> : period.kind === 'morning' || period.kind === 'dusk' ? <SunHorizon size={15} weight="fill" /> : <Sun size={15} weight="fill" />}
              </span>
              <span className="tane-farm-hud-time">{timeText}</span>
              <span className="tane-farm-hud-sep" aria-hidden="true">·</span>
              <span className="tane-farm-hud-label">{period.label}</span>
            </div>
          </div>

          <div className="tane-farm-hud-actions">
            {signedIn && walletBalance?.active && (
              <SinarCapsule available={walletBalance.available} onClick={onOpenWallet} />
            )}
            {onRefresh && (
              <button
                type="button"
                className="tane-farm-icon-btn"
                onClick={onRefresh}
                disabled={refreshing}
                aria-label="Muat ulang data"
                title="Muat ulang"
              >
                <ArrowsClockwise size={17} weight="bold" aria-hidden="true" />
              </button>
            )}
          </div>
        </div>
      </header>

      {/* Notice for accounts without any readings yet */}
      {unwired && (
        <section className="tane-farm-panel tane-arrive tane-arrive-1 tane-unwired" aria-labelledby="tane-unwired-title">
          <h2 id="tane-unwired-title" className="tane-title3">Belum ada sensor yang mengirim data</h2>
          <p className="tane-subhead">
            Angka dan grafik akan terisi setelah perangkat di pot mengirim bacaan pertama. Sambil menunggu, Anda tetap bisa mencatat siraman.
          </p>
          <a className="tane-farm-btn is-primary" href="#ekosistem">Hubungkan perangkat</a>
        </section>
      )}

      {/* Place filter tabs styled like wooden inventory tabs */}
      {places.length > 1 && (
        <div className="tane-farm-tabs" role="group" aria-label="Filter lokasi kebun">
          <button
            type="button"
            className="tane-farm-tab"
            aria-pressed={placeFilter === null}
            onClick={() => setPlaceFilter(null)}
          >
            Semua ({pots.length})
          </button>
          {places.map(pl => (
            <button
              key={pl}
              type="button"
              className="tane-farm-tab"
              aria-pressed={placeFilter === pl}
              onClick={() => setPlaceFilter(pl)}
            >
              {pl}
            </button>
          ))}
        </div>
      )}

      {/* Empty state ("Siapkan pot pertama") */}
      {!focus ? (
        <section className="tane-farm-panel tane-arrive tane-arrive-1" style={{ maxWidth: '34rem' }}>
          <h2 className="tane-title2" style={{ margin: 0 }}>Siapkan pot pertama</h2>
          <p className="tane-subhead" style={{ margin: 0 }}>
            Tambahkan pot atau kebun Anda, lalu pasangkan perangkat sensor untuk mulai memantau kelembapan, suhu, dan pH tanah.
          </p>
          <div style={{ display: 'flex', gap: '0.65rem', flexWrap: 'wrap' }}>
            <button type="button" className="tane-farm-btn is-primary" onClick={onAddPot}>
              <Plus size={16} weight="bold" aria-hidden="true" />Tambah pot
            </button>
            <a className="tane-farm-btn" href="#ekosistem">Kelola perangkat</a>
          </div>
        </section>
      ) : (
        /* Main Farm Bento: Focus Plot Showcase (left) + Farm Ledger & Sinar (right) */
        <div className="tane-bento-hero">
          <article className="tane-farm-panel tane-farm-focus tane-arrive tane-arrive-1" aria-label={focus.name}>
            <div className="tane-farm-panel-head">
              <div style={{ minWidth: 0 }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: '0.45rem', flexWrap: 'wrap' }}>
                  <PixelSprout size={18} />
                  <h2 className="tane-farm-heading">{focus.name}</h2>
                  {focus.place && <span className="tane-farm-tag">{focus.place}</span>}
                </div>
                <span className="tane-footnote" style={{ display: 'block', marginTop: '0.12rem' }}>
                  {focus.crop}{focus.day !== null ? ` · Hari ke-${focus.day}` : ''}
                </span>
              </div>
              {focus.forecast && (
                <span className="tane-farm-weather">
                  {focus.weather} · {Math.round(focus.forecast.tempC)} °C
                </span>
              )}
            </div>

            <div className="tane-farm-focus-stage">
              <div className="tane-farm-focus-readout">
                <span className="tane-farm-label">Kelembapan tanah</span>
                <RollingPercent value={focus.moisture} />

                {/* Classic Stardew/Harvest Moon chunky wooden-framed water meter */}
                <div className="tane-farm-meter-wrap" aria-label={`Kelembapan ${focusMoistPct} persen`}>
                  <span className="tane-farm-meter-icon" aria-hidden="true">
                    <PixelWateringCan size={16} />
                  </span>
                  <div className="tane-farm-meter" role="progressbar" aria-valuenow={focusMoistPct} aria-valuemin={0} aria-valuemax={100}>
                    <i
                      data-state={focus.attention}
                      style={{ width: `${focus.moisture === null ? 0 : Math.max(4, focusMoistPct)}%` }}
                    />
                  </div>
                </div>

                <p className="tane-farm-sentence">{focusSentence}</p>
              </div>

              {/* Pixel-art garden clearing backdrop behind real interactive PlantRenderStage */}
              <div className="tane-farm-plot-frame">
                <img className="is-day" src="./stardew-plot-bg.jpg" alt="" aria-hidden="true" />
                <img className="is-night" src="./stardew-plot-bg-night.jpg" alt="" aria-hidden="true" />
                <div className="tane-farm-plot-pot">
                  <PlantRenderStage
                    speciesId={focus.speciesId}
                    lightTint={focus.forecast ? SKY_SPEC[skyFor(Number(focus.forecast.at.slice(11, 13)), focus.weather, focus.outdoor)].light : undefined}
                    day={focus.day}
                    moisture={focus.moisture}
                    dryness={drynessOf(focus, focusRef)}
                    brushable
                    label={`Ilustrasi ${focus.name}`}
                  />
                </div>
              </div>
            </div>

            {/* Inventory-slot style Temp & pH badges */}
            {(focus.temperature !== null || focus.ph !== null) && (
              <div className="tane-farm-slots">
                {focus.temperature !== null && (
                  <div className="tane-farm-slot">
                    <span className="tane-farm-slot-icon is-temp"><Thermometer size={16} weight="bold" aria-hidden="true" /></span>
                    <div>
                      <span className="tane-farm-slot-label">Suhu tanah</span>
                      <div className="tane-farm-slot-val">
                        <Rolling value={focus.temperature} exact format={n => valueWithUnit('temperature', n)} />
                        {focusTempWord && <span className={`tane-caption ${toneClass(focusTempWord.tone)}`}> · {focusTempWord.text}</span>}
                      </div>
                    </div>
                  </div>
                )}
                {focus.ph !== null && (
                  <div className="tane-farm-slot">
                    <span className="tane-farm-slot-icon is-ph"><Flask size={16} weight="bold" aria-hidden="true" /></span>
                    <div>
                      <span className="tane-farm-slot-label">Keasaman pH</span>
                      <div className="tane-farm-slot-val">
                        <span>pH <Rolling value={focus.ph} exact format={n => formatValue('ph', n)} /></span>
                        {focusPhWord && <span className={`tane-caption ${toneClass(focusPhWord.tone)}`}> · {focusPhWord.text}</span>}
                      </div>
                    </div>
                  </div>
                )}
              </div>
            )}

            {focusTrace && (
              <div className="tane-farm-chart-well">
                <DayBars
                  trace={focusTrace}
                  tone={focusWord ? (focusWord.tone === 'learn' ? 'muted' : focusWord.tone) : 'muted'}
                />
              </div>
            )}

            <div className="tane-focus-foot">
              <span className="tane-footnote">{focusMeasured}</span>
              <div style={{ display: 'flex', alignItems: 'center', gap: '0.55rem', flexWrap: 'wrap' }}>
                {showQuickWater && (
                  undoingFocus ? (
                    <button type="button" className="tane-farm-btn" onClick={onUndoWater}>
                      Urungkan
                    </button>
                  ) : (
                    <button type="button" className="tane-farm-btn is-water" onClick={() => handleWaterClick(focus)}>
                      <Drop size={15} weight="fill" aria-hidden="true" />
                      <span>Sudah disiram</span>
                    </button>
                  )
                )}
                <button type="button" className="tane-farm-btn is-primary" onClick={() => onOpenPot(focus)}>
                  <span>Rincian</span>
                  <CaretRight size={14} weight="bold" aria-hidden="true" />
                </button>
              </div>
            </div>
          </article>

          {/* Right Stack: Farm Ledger (Ringkasan Kebun) + Golden Sinar Card */}
          <div className="tane-bento-side">
            <section className="tane-farm-panel tane-arrive tane-arrive-2" aria-label="Ringkasan kebun">
              <div className="tane-farm-panel-head">
                <h2 className="tane-farm-heading">Buku Kebun</h2>
                <span className="tane-farm-tag" data-alert={summaryStats.needWater > 0 ? 'true' : undefined}>
                  {unwired ? 'Menunggu sensor' : summaryStats.needWater === 0 ? 'Semua tenang' : `${summaryStats.needWater} perlu air`}
                </span>
              </div>

              <div className="tane-farm-kpi-row">
                <div className="tane-farm-kpi-slot">
                  <span className="tane-farm-kpi-val"><Rolling value={summaryStats.total} /></span>
                  <span className="tane-farm-kpi-label">Total pot</span>
                </div>
                <div className="tane-farm-kpi-slot" data-alert={summaryStats.needWater > 0 ? 'true' : undefined}>
                  <span className="tane-farm-kpi-val">
                    <Rolling value={summaryStats.needWater} />
                  </span>
                  <span className="tane-farm-kpi-label">Perlu air</span>
                </div>
                <div className="tane-farm-kpi-slot">
                  <span className="tane-farm-kpi-val"><Rolling value={summaryStats.avgMoist} format={n => `${n}%`} /></span>
                  <span className="tane-farm-kpi-label">Rata-rata</span>
                </div>
              </div>

              {summaryStats.attentionList.length > 0 ? (
                <div style={{ display: 'grid', gap: '0.42rem' }}>
                  <span className="tane-farm-label">Prioritas siram</span>
                  {summaryStats.attentionList.map(pot => {
                    const stText = statusWords(pot.attention, pot.wet, pot.moisture !== null || pot.demo)
                    const stTone: Tone | undefined = pot.attention === 'needs_water' ? 'dry' : pot.wet ? 'wet' : pot.attention === 'learning' ? 'learn' : undefined
                    return (
                      <button
                        key={pot.id}
                        type="button"
                        onClick={() => onOpenPot(pot)}
                        className="tane-farm-quest"
                      >
                        <span className="tane-farm-quest-name">
                          <span className="tane-farm-quest-dot" data-state={pot.attention} aria-hidden="true">!</span>
                          <span>{pot.name}</span>
                        </span>
                        <span style={{ display: 'inline-flex', alignItems: 'center', gap: '0.45rem', flex: 'none' }}>
                          <span className={toneClass(stTone)} style={{ fontWeight: 700, fontSize: '0.78rem' }}>{stText}</span>
                          {pot.moisture !== null && <span className="tane-footnote" style={{ fontWeight: 700 }}>{Math.round(pot.moisture)}%</span>}
                        </span>
                      </button>
                    )
                  })}
                </div>
              ) : (
                <p className="tane-footnote" style={{ margin: 0 }}>
                  {unwired ? 'Ringkasan terisi setelah sensor mengirim bacaan.' : 'Belum ada pot yang kering. Buka Aktivitas untuk meninjau ritme kelembapan 7 hari.'}
                </p>
              )}
            </section>

            {shownBalance && shownSummary && (
              <div className="tane-farm-sinar-wrap">
                <SinarMiniCard balance={shownBalance} summary={shownSummary} sample={walletIsSample} onOpen={onOpenWallet} />
              </div>
            )}
          </div>
        </div>
      )}

      {/* Remaining Pots Grid grouped by place (Farm Crate / Plot Tiles) */}
      {restByPlace.map(([groupName, groupPots], gi) => (
        <section key={groupName} className={`tane-arrive tane-arrive-${Math.min(5, gi + 2)}`} aria-label={groupName}>
          <div className="tane-farm-section-sign">
            <PixelSignpost size={18} />
            <h2>{groupName}</h2>
            <span>{groupPots.length} pot</span>
          </div>
          <div className="tane-pot-grid">
            {groupPots.map(pot => {
              const ref = referenceFor(pot.speciesId)
              const stText = statusWords(pot.attention, pot.wet, pot.moisture !== null || pot.demo)
              const stTone: Tone | undefined = pot.attention === 'needs_water' ? 'dry' : pot.wet ? 'wet' : pot.attention === 'fine' ? 'ok' : pot.attention === 'learning' ? 'learn' : undefined
              const pct = pot.moisture !== null ? Math.max(4, Math.min(100, Math.round(pot.moisture))) : 0
              return (
                <button
                  key={pot.id}
                  type="button"
                  className="tane-farm-crate"
                  data-state={pot.attention}
                  onClick={() => onOpenPot(pot)}
                  aria-label={`${pot.name}, ${stText}${pot.moisture !== null ? `, ${Math.round(pot.moisture)} persen` : ''}`}
                >
                  <div className="tane-farm-crate-stage">
                    <div style={{ width: '7.2rem', height: '7.8rem' }}>
                      <PlantRenderStage
                        speciesId={pot.speciesId}
                        day={pot.day}
                        moisture={pot.moisture}
                        dryness={drynessOf(pot, ref)}
                        label=""
                      />
                    </div>
                  </div>
                  <div className="tane-farm-crate-meta">
                    <span className="tane-farm-crate-name">{pot.name}</span>
                    <div className="tane-farm-crate-bar" aria-hidden="true">
                      <i data-state={pot.attention} style={{ width: `${pct}%` }} />
                    </div>
                    <div className="tane-pot-tile-row">
                      <span className={toneClass(stTone)} style={{ fontWeight: 700, fontSize: '0.78rem' }}>{stText}</span>
                      <span className="tane-footnote" style={{ fontVariantNumeric: 'tabular-nums', fontWeight: 700 }}>
                        {pot.moisture !== null ? `${Math.round(pot.moisture)}%` : '—'}
                      </span>
                    </div>
                  </div>
                </button>
              )
            })}
          </div>
        </section>
      ))}

      {/* Empty garden zones ready to plant */}
      {openSlots.length > 0 && (
        <section className="tane-arrive tane-arrive-4" aria-label="Zona siap ditanami">
          <div className="tane-farm-section-sign">
            <PixelSprout size={17} />
            <h2>Zona siap ditanami</h2>
          </div>
          <div className="tane-farm-panel" style={{ padding: '0.4rem' }}>
            <div className="tane-group" style={{ background: 'transparent', border: 0, boxShadow: 'none' }}>
              {openSlots.map(slot => (
                <button
                  key={slot.id}
                  type="button"
                  className="tane-cell"
                  onClick={() => onOpenSlot?.(slot.id)}
                >
                  <span className="tane-glyph" style={{ background: '#4f8f34' }}><Leaf size={16} aria-hidden="true" /></span>
                  <span className="tane-cell-body">
                    <span className="tane-cell-title">{slot.name}</span>
                    <span className="tane-cell-sub">{slot.siteName} · Belum ditanam</span>
                  </span>
                  <CaretRight size={15} style={{ color: 'var(--t-tertiary)' }} aria-hidden="true" />
                </button>
              ))}
            </div>
          </div>
        </section>
      )}

      {/* Compact web-only quick navigation strip */}
      <section className="tane-arrive tane-arrive-5" aria-label="Pintasan web">
        <div className="tane-farm-links">
          <a className="tane-farm-link-card" href="#aktivitas">
            <span className="tane-farm-link-icon is-water"><Waveform size={18} weight="bold" aria-hidden="true" /></span>
            <span className="tane-cell-body">
              <span className="tane-cell-title">Aktivitas 7 hari</span>
              <span className="tane-cell-sub">Ritme harian, lanskap, dan jurnal</span>
            </span>
            <CaretRight size={15} aria-hidden="true" />
          </a>
          <a className="tane-farm-link-card" href="#ekosistem">
            <span className="tane-farm-link-icon is-gold"><ShieldCheck size={18} weight="bold" aria-hidden="true" /></span>
            <span className="tane-cell-body">
              <span className="tane-cell-title">Produk & ekosistem</span>
              <span className="tane-cell-sub">QR perangkat, transfer, dan bukti</span>
            </span>
            <CaretRight size={15} aria-hidden="true" />
          </a>
        </div>
      </section>

      {/* Practice info dialog */}
      <Dialog open={aboutPractice} onOpenChange={setAboutPractice}>
        <DialogContent style={{ maxWidth: '26rem', borderRadius: '1.25rem' }}>
          <DialogTitle className="tane-title3">Mode latihan</DialogTitle>
          <DialogDescription className="tane-subhead">
            Sepuluh pot ini menggunakan contoh data sensor agar Anda bisa mencoba Tane sebelum memasang perangkat sungguhan. Catatan siram dan perawatan hanya tersimpan di browser ini.
          </DialogDescription>
          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.5rem', marginTop: '0.75rem' }}>
            <button type="button" className="tane-farm-btn" onClick={() => setAboutPractice(false)}>Tutup</button>
            <a className="tane-farm-btn is-primary" href="#masuk" onClick={() => setAboutPractice(false)}>Masuk ke akun</a>
          </div>
        </DialogContent>
      </Dialog>
    </div>
  )
}
