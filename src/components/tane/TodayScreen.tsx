import { potStatus, sensorSummary } from './potStatus'
import GrowthStudy from './GrowthStudy'
import { speciesByCode } from '../../lib/species'
import './studio.css'
import PlantViewer from './PlantViewer'
import { SoilReadout, MoisturePlot } from './SoilReadout'
import { useEffect, useMemo, useRef, useState } from 'react'
import { ArrowsClockwise, CaretRight, Drop, PottedPlant, Sun, Leaf, Plus, ShieldCheck, Waveform } from '@phosphor-icons/react'
import {
  drynessOf,
  formatIndonesianDay,
  hello,
  comparePotCare,
  checkBeforeWatering,
  currentCareStreak,
  type TaneCareEntry,
  pickFocusPot,
  referenceFor,
  relativeTimeLabel,
  sampleWallet,
  statusSentence,
  type EnergySummary,
  type RewardBalance,
  type TanePot,
  type TaneReading,
} from '../../lib/taneDomain'
import { Dialog, DialogContent, DialogDescription, DialogTitle } from '../ui/dialog'
import BrandMark from './BrandMark'
import { SKY_SPEC, skyFor } from '../../lib/taneHooks'
import PlantRenderStage from './PlantRenderStage'
import { Rolling } from './TaneCharts'
import { PracticeCapsule, SinarCapsule } from './SinarWalletScreen'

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
  selected: string | null
  setSelected: (id: string | null) => void
  waitingIds: ReadonlySet<string>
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
  selected,
  setSelected,
  waitingIds,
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
  const [showAllCare,setShowAllCare] = useState(false)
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

  const automatic = useMemo(() => {
    const candidates = visiblePots.filter(p => !waitingIds.has(p.id))
    return pickFocusPot(candidates.length ? candidates : visiblePots)
  }, [visiblePots, waitingIds])
  const focus = visiblePots.find(p=>p.id===selected) ?? automatic
  const tray = useRef<HTMLDivElement>(null)
  useEffect(()=>{
    const row = tray.current
    if (!row) return
    const reveal = () => {
      const item = row.querySelector<HTMLButtonElement>('[aria-pressed=true]')
      if (item) row.scrollLeft = item.offsetLeft - (row.clientWidth-item.offsetWidth)/2
    }
    const observer = new ResizeObserver(reveal)
    observer.observe(row)
    reveal()
    return ()=>observer.disconnect()
  },[focus?.id,visiblePots])
  const cycle = (step:number) => {
    const i = visiblePots.findIndex(p=>p===focus)
    const next = visiblePots[(i+step+visiblePots.length)%visiblePots.length]
    setSelected(next===automatic ? null : next.id)
  }
  const species = focus ? speciesByCode(focus.speciesId) : undefined
  const focusRef = focus ? referenceFor(focus.speciesId) : null
  const unwired = signedIn && pots.length > 0 && pots.every(p => p.moisture === null && p.measuredAt === null)
  const focusReadings = useMemo(() => (focus ? historyOf(focus) : []), [focus, historyOf])
  const summaryStats = useMemo(() => {
    const needWater = pots.filter(p => !waitingIds.has(p.id) && p.attention === 'needs_water' && !checkBeforeWatering(p)).length
    const validMoist = pots.map(p => p.moisture).filter((v): v is number => v !== null)
    const avgMoist = validMoist.length ? Math.round(validMoist.reduce((a, b) => a + b, 0) / validMoist.length) : null
    const attentionList = pots.filter(p => !waitingIds.has(p.id) && (p.attention === 'needs_water' || p.attention === 'stale' || p.wet)).sort(comparePotCare)
    return { total: pots.length, needWater, avgMoist, attentionList }
  }, [pots, waitingIds])

  const fallbackSample = useMemo(() => sampleWallet(), [])
  const shownBalance = walletBalance ?? (demo ? fallbackSample.balance : null)
  const shownSummary = walletSummary ?? (demo ? fallbackSample.summary : null)
  const walletIsSample = demo

  const streak = currentCareStreak(careEntries, now)
  const waiting = !!focus && waitingIds.has(focus.id)
  const focusWord = focus ? potStatus(focus, waiting) : null
  const focusSentence = !focus ? '' :
    waiting ? 'Tunggu bacaan berikutnya.' :
    checkBeforeWatering(focus) ? focus.advice!.action :
    focus.moisture === null && focus.measuredAt === null ? 'Menunggu bacaan pertama dari sensor.' :
    focus.attention === 'fine' ? (focus.wet ? 'Tunda siram dulu.' : 'Belum perlu disiram.') :
    statusSentence(focus.attention, focus.wet, false, focus.measuredAt ? relativeTimeLabel(focus.measuredAt, now.getTime()) : null)
  const focusMeasured = focus?.attention === 'stale' ? 'Data belum diperbarui' : focus?.measuredAt ? (focus.demo ? 'Contoh bacaan terakhir' : `Diukur ${relativeTimeLabel(focus.measuredAt, now.getTime())}`) : focus?.moisture != null ? 'Waktu belum tersedia' : 'Belum ada bacaan'
  const showQuickWater = focus !== null && ((!waiting && focus.attention === 'needs_water' && !checkBeforeWatering(focus)) || pendingWaterPotId === focus.id)
  const undoingFocus = focus !== null && pendingWaterPotId === focus.id

  const sessionHeader = (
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
  )

  return (
    <div className="tane-screen studio" aria-label="Hari ini">
      {!focus && sessionHeader}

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
            onClick={()=>{setSelected(null);setPlaceFilter(null)}}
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
              onClick={()=>{setSelected(null);setPlaceFilter(pl)}}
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
        <div className="workbench" data-soil={focusWord?.tone} data-check={focusWord?.tone==='check'}>
          <div className="studio-instruments left-bank">
            <GrowthStudy pot={focus}/>
            <SoilReadout pot={focus}/>
            {shownBalance && shownSummary && <button type="button" className="studio-instrument mini-wallet" onClick={onOpenWallet}>
              <Sun size={20} weight="fill"/><span>Dompet Sinar{walletIsSample && <small>Contoh</small>}</span>
              <strong>{shownBalance.available.toLocaleString('id-ID')} Sinar</strong><CaretRight/>
            </button>}
          </div>
          <div className="stage-column">
            {sessionHeader}
            <div className="specimen-name" aria-live="polite">
              <h2>{focus.name}</h2>
              <div><em>{species?.latin || focus.crop}</em>{focus.place && <span>{focus.place}</span>}</div>
            </div>
            <PlantViewer pot={focus} position={visiblePots.indexOf(focus)} waiting={waiting} dryness={drynessOf(focus,focusRef)}
              onCycle={visiblePots.length>1 ? cycle : undefined}
              lightTint={focus.forecast ? SKY_SPEC[skyFor(Number(focus.forecast.at.slice(11,13)),focus.weather,focus.outdoor)].light : undefined}/>
            <section className="studio-instrument collection">
              <h2><PottedPlant/>Koleksi pot
                {focus!==automatic && <button type="button" onClick={()=>setSelected(null)}>Kembali ke fokus</button>}
                <small>{focus===automatic?'Pot fokus':'Pot pilihan'} {visiblePots.indexOf(focus)+1} / {visiblePots.length}</small>
              </h2>
              <div className="specimens" ref={tray}>
                {visiblePots.map(p=><button type="button" key={p.id} data-status={potStatus(p,waitingIds.has(p.id)).tone} title={p.name+' · '+sensorSummary(p,waitingIds.has(p.id))} aria-label={p.name+', '+sensorSummary(p,waitingIds.has(p.id))}
                  aria-pressed={focus===p} onClick={()=>setSelected(p===automatic?null:p.id)}>
                  <div><PlantRenderStage speciesId={p.speciesId} day={p.day} moisture={p.moisture} label=""/></div>
                  <span><i aria-hidden="true"/>{focus.id===p.id ? 'Dipilih' : p.moisture===null?'—':Math.round(p.moisture)+'%'}</span>
                </button>)}
              </div>
            </section>
          </div>
          <div className="studio-instruments right-bank">
            <article className="studio-instrument tending" aria-label={focus.name}>
              <h2><Drop/>Perawatan</h2>
              <div className="advice" aria-live="polite">
                <div><b>{focusWord?.label}</b><p>{focusSentence}</p></div>
              </div>
              <MoisturePlot key={focus.id} readings={focusReadings} pot={focus}/>
            <div className="tane-focus-foot">
              <span className="tane-footnote">{focusMeasured}</span>
              <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
                {showQuickWater && (
                  undoingFocus ? (
                    <button type="button" className="tane-btn tane-btn-tinted" onClick={onUndoWater}>
                      Urungkan
                    </button>
                  ) : (
                    <button type="button" className="tane-btn tane-btn-primary" onClick={() => { setSelected(focus.id); onQuickWater(focus) }}>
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
            <section className="tane-card tane-arrive tane-arrive-2" aria-label="Ringkasan kebun" style={{ display: 'grid', gap: '0.85rem' }}>
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '0.5rem' }}>
                <span className="tane-headline">Ringkasan kebun</span>
                <span className="tane-footnote">{unwired ? 'Menunggu sensor' : summaryStats.attentionList.length === 0 ? 'Tanpa peringatan' : summaryStats.attentionList.length + ' perlu perhatian'}</span>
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
                  <span className="tane-kpi-label">Siap disiram</span>
                </div>
                <div className="tane-kpi-cell">
                  <span className="tane-kpi-val"><Rolling value={summaryStats.avgMoist} format={n => `${n}%`} /></span>
                  <span className="tane-kpi-label">Rata-rata lembap</span>
                </div>
              </div>

              {summaryStats.attentionList.length > 0 ? (
                <div style={{ display: 'grid', gap: '0.35rem' }}>
                  <div className="queue-title">
                    <span className="tane-caption">Prioritas perawatan</span>
                    {summaryStats.attentionList.length>3 && <button type="button" aria-expanded={showAllCare}
                      onClick={()=>setShowAllCare(v=>!v)}>{showAllCare?'Ringkas':'Lihat semua ('+summaryStats.attentionList.length+')'}</button>}
                  </div>
                  {summaryStats.attentionList.slice(0,showAllCare?undefined:3).map(pot => {
                    const status = potStatus(pot,waitingIds.has(pot.id))
                    return (
                      <button
                        key={pot.id}
                        type="button"
                        onClick={() => onOpenPot(pot)}
                        className="tane-priority"
                      >
                        <span className="priority-plant" aria-hidden="true"><PlantRenderStage speciesId={pot.speciesId} day={pot.day} moisture={pot.moisture} label=""/></span>
                        <span style={{ fontWeight: 500, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{pot.name}</span>
                        <span style={{ display: 'inline-flex', alignItems: 'center', gap: '0.45rem', flex: 'none' }}>
                          <span className="priority-status" data-tone={status.tone}>{status.label}</span>
                        </span>
                      </button>
                    )
                  })}
                </div>
              ) : (
                <p className="tane-footnote" style={{ margin: 0 }}>
                  {unwired ? 'Ringkasan terisi setelah sensor mengirim bacaan.' : waitingIds.size ? 'Siram dicatat. Menunggu bacaan berikutnya.' : 'Belum ada pot yang perlu perhatian.'}
                </p>
              )}
            </section>

          </div>
        </div>
      )}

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
