import { useEffect, useMemo, useState } from 'react'
import { ArrowsClockwise, CaretRight, Drop, Flask, Leaf, Plus, ShieldCheck, Thermometer, Waveform } from '@phosphor-icons/react'
import {
  dayTrace,
  drynessOf,
  formatIndonesianDay,
  formatValue,
  hello,
  potMoistureWord,
  phWord,
  comparePotCare,
  checkBeforeWatering,
  currentCareStreak,
  type TaneCareEntry,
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

export interface TodayScreenProps {
  careEntries: TaneCareEntry[]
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
 * 1:1 port of android/app/src/main/java/id/smartagro/app/HomeScreen.kt ("Hari ini")
 * + calm web-only desktop Bento enrichment (Ringkasan Kebun KPI card + SinarMiniCard beside FocusCard).
 */
export default function TodayScreen({
  pots,
  careEntries,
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
  const rest = useMemo(() => visiblePots.filter(p => p.id !== focus?.id).sort(comparePotCare), [visiblePots, focus])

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

  const streak = currentCareStreak(careEntries, now)
  const allFine = useMemo(() => pots.every(p => p.attention === 'fine' && !p.wet), [pots])
  const focusWord = focus ? potMoistureWord(focus, focusRef) : null
  const focusTempWord = focus ? temperatureWord(focus.temperature, focusRef) : null
  const focusPhWord = focus ? phWord(focus.ph, focusRef) : null
  const focusSentence = !focus ? '' : checkBeforeWatering(focus) ? focus.advice!.action : focus.moisture === null && focus.measuredAt === null ? 'Menunggu bacaan pertama dari sensor.' : statusSentence(focus.attention, focus.wet, allFine, focus.measuredAt ? relativeTimeLabel(focus.measuredAt, now.getTime()) : null)
  const focusMeasured = focus?.measuredAt ? (focus.demo ? 'Contoh bacaan terakhir' : `Diukur ${relativeTimeLabel(focus.measuredAt, now.getTime())}`) : focus?.moisture != null ? 'Waktu belum tersedia' : 'Belum ada bacaan'
  const showQuickWater = focus !== null && ((focus.attention === 'needs_water' && !checkBeforeWatering(focus)) || pendingWaterPotId === focus.id)
  const undoingFocus = focus !== null && pendingWaterPotId === focus.id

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

  return (
    <div className="tane-screen" aria-label="Hari ini">
      {/* Header matching Android HomeScreen.kt */}
      <header className="tane-header tane-arrive">
        <div className="tane-header-left">
          <span className="tane-phone-only"><BrandMark size={36} playful /></span>
          <div className="tane-header-text">
            <h1 className="tane-large-title" style={{ margin: 0 }}>{hello(now.getHours(), displayName)}</h1>
            <p className="tane-subhead" style={{ margin: 0 }}>{formatIndonesianDay(now)}</p>
          </div>
          {demo && <PracticeCapsule onClick={() => setAboutPractice(true)} />}
        </div>

        <div className="tane-header-right">
          {streak > 0 && <span className="tane-footnote">{streak} hari merawat berturut-turut</span>}
          {signedIn && walletBalance?.active && (
            <SinarCapsule available={walletBalance.available} onClick={onOpenWallet} />
          )}
          {onRefresh && (
            <button
              type="button"
              className="tane-glass-btn tane-glass-icon"
              onClick={onRefresh}
              disabled={refreshing}
              aria-label="Muat ulang data"
              title="Muat ulang"
            >
              <ArrowsClockwise size={17} weight="bold" aria-hidden="true" />
            </button>
          )}
        </div>
      </header>

      {/* An account whose pots have never sent a reading would otherwise look broken (every figure "—"); say why. */}
      {unwired && (
        <section className="tane-card tane-arrive tane-arrive-1 tane-unwired" aria-labelledby="tane-unwired-title">
          <h2 id="tane-unwired-title" className="tane-title3">Belum ada sensor yang mengirim data</h2>
          <p className="tane-subhead">
            Angka dan grafik akan terisi setelah perangkat di pot mengirim bacaan pertama. Sambil menunggu, Anda tetap bisa mencatat siraman.
          </p>
          <a className="tane-btn tane-btn-primary" href="#ekosistem">Hubungkan perangkat</a>
        </section>
      )}

      {/* Place filter chips when user has multiple sites */}
      {places.length > 1 && (
        <div style={{ display: 'flex', flexWrap: 'wrap', gap: '0.45rem' }} role="group" aria-label="Filter lokasi kebun">
          <button
            type="button"
            className="tane-capsule"
            aria-pressed={placeFilter === null}
            onClick={() => setPlaceFilter(null)}
            style={placeFilter === null ? { background: 'var(--t-tint)', color: 'var(--t-on-tint)' } : undefined}
          >
            Semua ({pots.length})
          </button>
          {places.map(pl => (
            <button
              key={pl}
              type="button"
              className="tane-capsule"
              aria-pressed={placeFilter === pl}
              onClick={() => setPlaceFilter(pl)}
              style={placeFilter === pl ? { background: 'var(--t-tint)', color: 'var(--t-on-tint)' } : undefined}
            >
              {pl}
            </button>
          ))}
        </div>
      )}

      {/* Empty state ("Siapkan pot pertama") */}
      {!focus ? (
        <section className="tane-card tane-arrive tane-arrive-1" style={{ display: 'grid', gap: '0.85rem', maxWidth: '34rem' }}>
          <h2 className="tane-title2" style={{ margin: 0 }}>Siapkan pot pertama</h2>
          <p className="tane-subhead" style={{ margin: 0 }}>
            Tambahkan pot atau kebun Anda, lalu pasangkan perangkat sensor untuk mulai memantau kelembapan, suhu, dan pH tanah.
          </p>
          <div style={{ display: 'flex', gap: '0.65rem', flexWrap: 'wrap' }}>
            <button type="button" className="tane-btn tane-btn-primary" onClick={onAddPot}>
              <Plus size={17} weight="bold" aria-hidden="true" />Tambah pot
            </button>
            <a className="tane-btn tane-btn-tinted" href="#ekosistem">Kelola perangkat</a>
          </div>
        </section>
      ) : (
        /* Desktop Bento Hero: FocusCard (left 1.42fr) + Web-Only Ringkasan & Sinar (right 1fr) */
        <div className="tane-bento-hero">
          {/* 1:1 FocusCard from HomeScreen.kt */}
          {/* Reading the card never moves the page; only "Rincian" opens the pot (Maliq 14 Des). */}
          <article className="tane-focus-card tane-arrive tane-arrive-1" aria-label={focus.name}>
            <div className="tane-focus-top">
              <div className="tane-focus-left">
                <div style={{ display: 'flex', alignItems: 'center', gap: '0.45rem', flexWrap: 'wrap' }}>
                  <span className="tane-title2">{focus.name}</span>
                  {focus.place && <span className="tane-footnote">· {focus.place}</span>}
                </div>
                <span className="tane-footnote">
                  {focus.crop}{focus.day !== null ? ` · Hari ke-${focus.day}` : ''}
                </span>
                <RollingPercent value={focus.moisture} />
                {focus.forecast && <span className="tane-footnote">{focus.weather} · {Math.round(focus.forecast.tempC)} °C di luar</span>}
              </div>

              <div className="tane-focus-plant">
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

            <p className="tane-focus-sentence">{focusSentence}</p>

            {(focus.temperature !== null || focus.ph !== null) && (
              <div className="tane-focus-chips">
                {focus.temperature !== null && (
                  <span className="tane-chip">
                    <Thermometer size={15} weight="bold" aria-hidden="true" />
                    <span><Rolling value={focus.temperature} exact format={n => valueWithUnit('temperature', n)} /></span>
                    {focusTempWord && <span className={`tane-caption ${toneClass(focusTempWord.tone)}`}>· {focusTempWord.text}</span>}
                  </span>
                )}
                {focus.ph !== null && (
                  <span className="tane-chip">
                    <Flask size={15} weight="bold" aria-hidden="true" />
                    <span>pH <Rolling value={focus.ph} exact format={n => formatValue('ph', n)} /></span>
                    {focusPhWord && <span className={`tane-caption ${toneClass(focusPhWord.tone)}`}>· {focusPhWord.text}</span>}
                  </span>
                )}
              </div>
            )}

            {focusTrace && (
              <DayBars
                trace={focusTrace}
                tone={focusWord ? (focusWord.tone === 'learn' ? 'muted' : focusWord.tone) : 'muted'}
              />
            )}

            <div className="tane-focus-foot">
              <span className="tane-footnote">{focusMeasured}</span>
              <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
                {showQuickWater && (
                  undoingFocus ? (
                    <button type="button" className="tane-btn tane-btn-tinted" onClick={onUndoWater}>
                      Urungkan
                    </button>
                  ) : (
                    <button type="button" className="tane-btn tane-btn-primary" onClick={() => onQuickWater(focus)}>
                      <Drop size={16} weight="fill" aria-hidden="true" />
                      <span>Sudah disiram</span>
                    </button>
                  )
                )}
                <button type="button" className="tane-btn tane-btn-plain" onClick={() => onOpenPot(focus)}>
                  <span>Rincian</span>
                  <CaretRight size={15} weight="bold" aria-hidden="true" />
                </button>
              </div>
            </div>
          </article>

          {/* Web-Only Desktop Bento Side Stack (Ringkasan Kebun + SinarMiniCard) */}
          <div className="tane-bento-side">
            <section className="tane-card tane-arrive tane-arrive-2" aria-label="Ringkasan kebun" style={{ display: 'grid', gap: '0.85rem' }}>
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '0.5rem' }}>
                <span className="tane-headline">Ringkasan kebun</span>
                <span className="tane-footnote">{unwired ? 'Menunggu sensor' : summaryStats.needWater === 0 ? 'Semua tenang' : `${summaryStats.needWater} perlu perhatian`}</span>
              </div>
              <div className="tane-kpi-strip">
                <div className="tane-kpi-cell">
                  <span className="tane-kpi-val"><Rolling value={summaryStats.total} /></span>
                  <span className="tane-kpi-label">Total pot</span>
                </div>
                <div className="tane-kpi-cell">
                  <span className="tane-kpi-val" style={{ color: summaryStats.needWater > 0 ? 'var(--t-dry-ink)' : 'var(--t-tint)' }}>
                    <Rolling value={summaryStats.needWater} />
                  </span>
                  <span className="tane-kpi-label">Perlu air</span>
                </div>
                <div className="tane-kpi-cell">
                  <span className="tane-kpi-val"><Rolling value={summaryStats.avgMoist} format={n => `${n}%`} /></span>
                  <span className="tane-kpi-label">Rata-rata lembap</span>
                </div>
              </div>

              {summaryStats.attentionList.length > 0 ? (
                <div style={{ display: 'grid', gap: '0.35rem' }}>
                  <span className="tane-caption">Prioritas sekarang</span>
                  {summaryStats.attentionList.map(pot => {
                    const stText = checkBeforeWatering(pot) ? 'Perlu dicek' : statusWords(pot.attention, pot.wet, pot.moisture !== null || pot.demo)
                    const stTone: Tone | undefined = pot.attention === 'needs_water' ? 'dry' : pot.wet ? 'wet' : pot.attention === 'learning' ? 'learn' : undefined
                    return (
                      <button
                        key={pot.id}
                        type="button"
                        onClick={() => onOpenPot(pot)}
                        className="tane-priority"
                      >
                        <span style={{ fontWeight: 500, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{pot.name}</span>
                        <span style={{ display: 'inline-flex', alignItems: 'center', gap: '0.45rem', flex: 'none' }}>
                          <span className={toneClass(stTone)} style={{ fontWeight: 600 }}>{stText}</span>
                          {pot.moisture !== null && <span className="tane-footnote">{Math.round(pot.moisture)}%</span>}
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

            {shownBalance && shownSummary && <SinarMiniCard balance={shownBalance} summary={shownSummary} sample={walletIsSample} onOpen={onOpenWallet} />}
          </div>
        </div>
      )}

      {/* Remaining Pots Grid grouped by place (1:1 HomeScreen.kt PotTile) */}
      {restByPlace.map(([groupName, groupPots], gi) => (
        <section key={groupName} className={`tane-arrive tane-arrive-${Math.min(5, gi + 2)}`} aria-label={groupName}>
          <div className="tane-section-head">
            <h2 className="tane-title3" style={{ margin: 0 }}>{groupName}</h2>
            <span className="tane-footnote">{groupPots.length} pot</span>
          </div>
          <div className="tane-pot-grid">
            {groupPots.map(pot => {
              const ref = referenceFor(pot.speciesId)
              const stText = checkBeforeWatering(pot) ? 'Perlu dicek' : statusWords(pot.attention, pot.wet, pot.moisture !== null || pot.demo)
              const stTone: Tone | undefined = pot.attention === 'needs_water' ? 'dry' : pot.wet ? 'wet' : pot.attention === 'fine' ? 'ok' : pot.attention === 'learning' ? 'learn' : undefined
              return (
                <button
                  key={pot.id}
                  type="button"
                  className="tane-pot-tile"
                  onClick={() => onOpenPot(pot)}
                  aria-label={`${pot.name}, ${stText}${pot.moisture !== null ? `, ${Math.round(pot.moisture)} persen` : ''}`}
                >
                  <div className="tane-pot-tile-stage">
                    <div style={{ width: '7.4rem', height: '8.2rem' }}>
                      <PlantRenderStage
                        speciesId={pot.speciesId}
                        day={pot.day}
                        moisture={pot.moisture}
                        dryness={drynessOf(pot, ref)}
                        label=""
                      />
                    </div>
                  </div>
                  <div className="tane-pot-tile-meta">
                    <span className="tane-pot-tile-name">{pot.name}</span>
                    <div className="tane-pot-tile-row">
                      <span className={toneClass(stTone)} style={{ fontWeight: 500 }}>{stText}</span>
                      <span className="tane-footnote" style={{ fontVariantNumeric: 'tabular-nums' }}>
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
          <div className="tane-section-head">
            <h2 className="tane-title3" style={{ margin: 0 }}>Zona siap ditanami</h2>
          </div>
          <div className="tane-group">
            {openSlots.map(slot => (
              <button
                key={slot.id}
                type="button"
                className="tane-cell"
                onClick={() => onOpenSlot?.(slot.id)}
              >
                <span className="tane-glyph" style={{ background: 'var(--t-tint)' }}><Leaf size={16} aria-hidden="true" /></span>
                <span className="tane-cell-body">
                  <span className="tane-cell-title">{slot.name}</span>
                  <span className="tane-cell-sub">{slot.siteName} · Belum ditanam</span>
                </span>
                <CaretRight size={15} style={{ color: 'var(--t-tertiary)' }} aria-hidden="true" />
              </button>
            ))}
          </div>
        </section>
      )}

      {/* Compact web-only quick navigation strip */}
      <section className="tane-arrive tane-arrive-5" aria-label="Pintasan web">
        <div className="tane-group" style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(14rem, 1fr))' }}>
          <a className="tane-cell" href="#aktivitas" style={{ borderTop: 0 }}>
            <span className="tane-glyph" style={{ background: 'var(--t-water)' }}><Waveform size={16} aria-hidden="true" /></span>
            <span className="tane-cell-body">
              <span className="tane-cell-title">Aktivitas 7 hari</span>
              <span className="tane-cell-sub">Ritme harian, lanskap, dan jurnal</span>
            </span>
            <CaretRight size={15} style={{ color: 'var(--t-tertiary)' }} aria-hidden="true" />
          </a>
          <a className="tane-cell" href="#ekosistem" style={{ borderTop: 0 }}>
            <span className="tane-glyph" style={{ background: 'var(--t-sun)' }}><ShieldCheck size={16} aria-hidden="true" /></span>
            <span className="tane-cell-body">
              <span className="tane-cell-title">Produk & ekosistem</span>
              <span className="tane-cell-sub">QR perangkat, transfer, dan bukti</span>
            </span>
            <CaretRight size={15} style={{ color: 'var(--t-tertiary)' }} aria-hidden="true" />
          </a>
        </div>
      </section>

      {/* Practice info dialog (Gauges.kt PracticeDialog) */}
      <Dialog open={aboutPractice} onOpenChange={setAboutPractice}>
        <DialogContent style={{ maxWidth: '26rem', borderRadius: '1.5rem' }}>
          <DialogTitle className="tane-title3">Mode latihan</DialogTitle>
          <DialogDescription className="tane-subhead">
            Sepuluh pot ini menggunakan contoh data sensor agar Anda bisa mencoba Tane sebelum memasang perangkat sungguhan. Catatan siram dan perawatan hanya tersimpan di browser ini.
          </DialogDescription>
          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.5rem', marginTop: '0.75rem' }}>
            <button type="button" className="tane-btn tane-btn-plain" onClick={() => setAboutPractice(false)}>Tutup</button>
            <a className="tane-btn tane-btn-primary" href="#masuk" onClick={() => setAboutPractice(false)}>Masuk ke akun</a>
          </div>
        </DialogContent>
      </Dialog>
    </div>
  )
}
