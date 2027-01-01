import { potStatus, readingLabel } from './potStatus'
import { checkBeforeWatering } from '../../lib/taneDomain'
import WaterVolumeRuler, { MAX_WATER_ML } from './WaterVolumeRuler'
import { useEffect, useMemo, useState } from 'react'
import {
  ArrowLeft,
  BatteryFull,
  BatteryMedium,
  BatteryWarning,
  Drop,
  Flask,
  Info,
  PencilSimple,
  Pulse,
  Sparkle,
  Thermometer,
  X,
} from '@phosphor-icons/react'
import {
  CARE_KIND_LABEL,
  SENSOR_LABEL,
  careMarks,
  drynessOf,
  formatDayTime,
  formatValue,
  highlights,
  phWord,
  plottedReadings,
  potFactsFromPot,
  referenceFor,
  relativeTimeLabel,
  stageTip,
  statusSentence,
  temperatureWord,
  valueWithUnit,
  windowOf,
  zoneSplit,
  type HistoryRange,
  type TaneCareEntry,
  type TanePot,
  type TaneReading,
  type TaneSensor,
} from '../../lib/taneDomain'
import { speciesByCode } from '../../lib/species'
import { SKY_SPEC, skyFor } from '../../lib/taneHooks'
import { Dialog, DialogContent, DialogDescription, DialogTitle } from '../ui/dialog'
import PlantViewer from './PlantViewer'
import SensorTimeline from './SensorTimeline'
import { WeatherPill } from './SkyBackdrop'
import { CareStrip, DayRuler, DrawnCheck, Rolling, SensorTraceCard, TaneSegmented, ZoneDonut } from './TaneCharts'
import { PracticeCapsule } from './SinarWalletScreen'

const WATER_PRESETS = [
  { label: '100 mL', ml: 100 },
  { label: '250 mL', ml: 250 },
  { label: '500 mL', ml: 500 },
  { label: '1 L', ml: 1000 },
] as const

export interface PlantDetailScreenProps {
  pot: TanePot
  allPots: TanePot[]
  readings: TaneReading[]
  careEntries: TaneCareEntry[]
  awaitingReading: boolean
  pendingUndoWater: boolean
  onBack: () => void
  onSelectPot: (pot: TanePot) => void
  onRenamePot: (pot: TanePot, nextName: string) => void
  onLogWater: (pot: TanePot, amountMl: number, note: string) => Promise<string>
  onUndoWater: () => void
  onSwitchPlant?: () => void
  onAskMascot: (question?: string) => void
  onOpenActivity: () => void
  /** Keyboard W / palette asked to log watering: open the sheet once, then tell the shell. */
  openWater?: boolean
  onWaterOpened?: () => void
}

/**
 * 1:1 port of android/app/src/main/java/id/smartagro/app/DetailScreen.kt
 * with calm Apple-Weather sticky stage on left (desktop) and analytics/controls on right.
 */
export default function PlantDetailScreen({
  pot,
  allPots,
  readings,
  careEntries,
  awaitingReading,
  pendingUndoWater,
  onBack,
  onSelectPot,
  onRenamePot,
  onLogWater,
  onUndoWater,
  onSwitchPlant,
  onAskMascot,
  onOpenActivity,
  openWater,
  onWaterOpened,
}: PlantDetailScreenProps) {
  const [range, setRange] = useState<HistoryRange>('day')
  const [preview, setPreview] = useState<{id:string;day:number|null}|null>(null)
  const scrubDay=preview?.id===pot.id?preview.day:null
  const setScrubDay=(day:number|null)=>setPreview({id:pot.id,day})
  const [waterOpen, setWaterOpen] = useState(false)
  useEffect(() => { if (openWater) { setWaterOpen(true); onWaterOpened?.() } }, [openWater, onWaterOpened])
  const [waterPresetIdx, setWaterPresetIdx] = useState(1)
  const [customMl, setCustomMl] = useState('')
  const [waterNote, setWaterNote] = useState('')
  const [justWatered, setJustWatered] = useState(false)
  const [whyOpen, setWhyOpen] = useState(false)
  const [renameOpen, setRenameOpen] = useState(false)
  const [renameDraft, setRenameDraft] = useState(pot.name)
  const [chartSensor, setChartSensor] = useState<TaneSensor | null>(null)
  const [diagOpen, setDiagOpen] = useState(false)
  const [aboutPractice, setAboutPractice] = useState(false)

  const sp = useMemo(() => speciesByCode(pot.speciesId), [pot.speciesId])
  const ref = useMemo(() => referenceFor(pot.speciesId), [pot.speciesId])
  const isLearning = sp?.tier === 'belajar' || ref === null
  const maxDay = sp?.maxDay ?? 90
  const todayDay = Math.max(0, Math.min(maxDay, pot.day ?? 35))
  const shownDay = scrubDay ?? todayDay

  const localHour = pot.forecast?.at.match(/T([01]\d|2[0-3]):/)?.[1]
  const nowHour = localHour ? Number(localHour) : new Date().getHours()
  const sky = skyFor(nowHour, pot.weather, pot.outdoor)
  const skyLight = SKY_SPEC[sky].light

  const endMs = useMemo(() => {
    const latest = readings.reduce((max, r) => Math.max(max, r.at), 0)
    return pot.demo && latest > 0 ? latest : Math.max(Date.now(), latest)
  }, [readings, pot.demo])
  const win = useMemo(() => windowOf(range, endMs), [range, endMs])

  const [sample, setSample] = useState<{pot:string;time:number|null;range:HistoryRange} | null>(null)
  const time = sample?.pot===pot.id && sample.range===range ? sample.time : null
  const historical = time===null ? undefined : readings.find(r=>r.at===time && r.sensor==='moisture' && r.at>=win.from && r.at<win.to)
  const insightLines = useMemo(() => highlights(readings, careEntries, endMs), [readings, careEntries, endMs])
  const marks = useMemo(() => careMarks(careEntries, 21, endMs), [careEntries, endMs])

  const tempWord = temperatureWord(pot.temperature, ref)
  const phW = phWord(pot.ph, ref)
  const sentence = awaitingReading ? 'Siram dicatat. Tunggu bacaan berikutnya.' : checkBeforeWatering(pot) ? pot.advice!.action : statusSentence(pot.attention, pot.wet, false, pot.measuredAt ? relativeTimeLabel(pot.measuredAt) : null)
  const tip = stageTip(potFactsFromPot({ ...pot, day: shownDay }))
  const needsAction = !awaitingReading && (pot.attention === 'needs_water' || pot.wet)

  const batteryLabel = pot.batteryVolts === null
    ? 'Tidak terbaca'
    : `${pot.batteryVolts.toFixed(2).replace('.', ',')} V`
  const BatteryIcon = pot.batteryVolts === null ? BatteryMedium : pot.batteryVolts < 3.5 ? BatteryWarning : BatteryFull

  const validCount = useMemo(() => readings.filter(r => r.quality === 'ok').length, [readings])
  const errorCount = useMemo(() => readings.filter(r => r.quality === 'error').length, [readings])

  const [waterError, setWaterError] = useState('')
  const [saving, setSaving] = useState(false)
  const submitWater = async () => {
    const parsed = Number(customMl)
    if (customMl && (!Number.isFinite(parsed) || parsed <= 0 || parsed > MAX_WATER_ML)) {
      setWaterError('Isi volume air lebih dari 0 hingga 100.000 mL.'); return
    }
    setSaving(true)
    const error = await onLogWater(pot, customMl ? parsed : WATER_PRESETS[waterPresetIdx].ml, waterNote.trim())
    setSaving(false)
    setWaterError(error)
    if (error) return
    setSample(null)
    setWaterOpen(false)
    setCustomMl('')
    setWaterNote('')
    setJustWatered(true)
    window.setTimeout(() => setJustWatered(false), 3800)
  }

  const activeChartSegs = useMemo(
    () => (chartSensor ? plottedReadings(readings, chartSensor, win) : []),
    [chartSensor, readings, win],
  )
  const activeChartSplit = useMemo(
    () => (chartSensor && ref ? zoneSplit(readings, chartSensor, ref, win) : null),
    [chartSensor, readings, win, ref],
  )

  return (
    <div className="tane-screen book detail-book" aria-label={`Rincian ${pot.name}`}>
      {/* Quick pot switcher when multiple pots exist */}
      {allPots.length > 1 && (
        <div className="tane-phone-only" style={{ display: 'flex', gap: '0.45rem', overflowX: 'auto', paddingBottom: '0.2rem' }} role="navigation" aria-label="Pindah pot">
          {allPots.map(p => (
            <button
              key={p.id}
              type="button"
              className="tane-capsule"
              aria-current={p.id === pot.id ? 'page' : undefined}
              onClick={() => { setScrubDay(null); onSelectPot(p) }}
              style={p.id === pot.id ? { background: 'var(--t-tint)', color: 'var(--t-on-tint)', flex: 'none' } : { flex: 'none' }}
            >
              {p.name}
            </button>
          ))}
        </div>
      )}

      <header className="detail-heading">
              <button type="button" className="tane-btn tane-btn-tinted tane-phone-only" onClick={onBack}>
                <ArrowLeft size={16} weight="bold" aria-hidden="true" />
                <span>Hari ini</span>
              </button>
              {pot.demo && <button
                type="button"
                className="tane-btn tane-btn-tinted tane-glass-icon"
                aria-label="Ubah nama pot"
                title="Ubah nama pot"
                onClick={() => { setRenameDraft(pot.name); setRenameOpen(true) }}
              >
                <PencilSimple size={16} weight="bold" aria-hidden="true" />
              </button>}

            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '0.5rem', flexWrap: 'wrap' }}>
              <div>
                <h1 className="tane-large-title" style={{ margin: 0 }}>{pot.name}</h1>
                <p className="tane-subhead" style={{ margin: '0.15rem 0 0' }}>
                  {pot.crop} · Hari ke-{shownDay}{pot.place ? ` · ${pot.place}` : ''}
                </p>
              </div>
              {pot.demo && <PracticeCapsule onClick={() => setAboutPractice(true)} />}
            </div>


        {pot.outdoor && pot.weather && <WeatherPill condition={pot.weather} tempC={pot.forecast?.tempC} at={pot.forecast?.at} night={sky === 'night'} />}
      </header>
      <div className="detail-desk">
        <div className="plant-desk">
          <PlantViewer pot={{...pot,day:shownDay}} waiting={awaitingReading} position={allPots.findIndex(p=>p.id===pot.id)}
            historical={historical?.value!=null?readingLabel('moisture',historical.value):undefined}
            dryness={drynessOf(pot,ref)} lightTint={skyLight}/>
            <ul className="side-sensors" aria-label="Bacaan sensor">
              <li data-at="nw" className="tane-arrive tane-arrive-1">
                <button type="button" onClick={() => setChartSensor('temperature')}>
                  <Thermometer size={16} weight="bold" aria-hidden="true" />
                  <span><small>Suhu tanah</small><b><Rolling value={pot.temperature} exact format={n => valueWithUnit('temperature', n)} /></b><em>{tempWord?.text ?? 'Belum terbaca'}</em></span>
                </button>
              </li>
              <li data-at="sw" className="tane-arrive tane-arrive-2">
                <button type="button" onClick={() => setChartSensor('ph')}>
                  <Flask size={16} weight="bold" aria-hidden="true" />
                  <span><small>pH tanah</small><b><Rolling value={pot.ph} exact format={n => formatValue('ph', n)} /></b><em>{phW?.text ?? 'Belum diukur'}</em></span>
                </button>
              </li>
              <li data-at="ne" className="tane-arrive tane-arrive-2">
                <div>
                  <BatteryIcon size={16} weight="bold" aria-hidden="true" />
                  <span><small>Baterai</small><b>{batteryLabel}</b><em>{pot.demo ? 'Perangkat latihan' : 'Daya unit sensor'}</em></span>
                </div>
              </li>
              <li data-at="se" className="tane-arrive tane-arrive-3">
                <button type="button" onClick={() => setDiagOpen(true)}>
                  <Pulse size={16} weight="bold" aria-hidden="true" />
                  <span><small>Sensor</small><b>{validCount} sampel</b><em>{errorCount > 0 ? `${errorCount} gangguan` : validCount?'Semua valid':'Belum ada data'}</em></span>
                </button>
              </li>
            </ul>


            <p className="tane-footnote" style={{ margin: 0 }}>
              {pot.measuredAt ? (pot.demo ? 'Contoh bacaan sensor' : `Diukur ${relativeTimeLabel(pot.measuredAt)}`) : pot.moisture !== null ? 'Waktu belum tersedia' : 'Belum ada bacaan sensor'}
              {tip ? ` · ${tip}` : ''}
            </p>

        </div>
        <div className="book-stack">
          {/* ActionCard (or Learning Card for uncurated species) */}
          {isLearning ? (
            <section className="tane-action-card tane-arrive tane-arrive-2" aria-label="Mode belajar">
              <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
                <Sparkle size={18} weight="fill" style={{ color: 'var(--t-tint)' }} aria-hidden="true" />
                <span className="tane-headline">Mode belajar</span>
              </div>
              <p className="tane-subhead" style={{ margin: 0 }}>
                {pot.crop} belum memiliki rentang acuan terkurasi. Tane mencatat bacaan kelembapan, suhu, dan perawatan Anda untuk mempelajari kebiasaan pot ini.
              </p>
              <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap', marginTop: '0.25rem' }}>
                <button type="button" className="tane-btn tane-btn-tinted" onClick={() => setWaterOpen(true)}>
                  <Drop size={16} weight="fill" aria-hidden="true" />Catat siram
                </button>
                <button type="button" className="tane-btn tane-btn-plain" onClick={() => onAskMascot(`Bagaimana kondisi ${pot.name}?`)}>
                  Minta saran Nagi
                </button>
              </div>
            </section>
          ) : (
            <section className="tane-action-card tane-arrive tane-arrive-2" data-active={needsAction ? 'true' : undefined} aria-label="Tindakan perawatan">
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '0.5rem' }}>
                <span className="tane-headline" style={{ color: 'inherit' }}>
                  {potStatus(pot, awaitingReading).label}
                </span>
                {justWatered && <DrawnCheck color="currentColor" />}
              </div>
              <p className="tane-action-reason" style={{ margin: 0, fontSize: '0.94rem', lineHeight: 1.45 }}>
                {awaitingReading ? 'Tunggu bacaan berikutnya.' : pot.advice?.reason ?? sentence}
              </p>

              <div style={{ display: 'flex', alignItems: 'center', gap: '0.6rem', flexWrap: 'wrap', marginTop: '0.35rem' }}>
                {pendingUndoWater ? (
                  <button type="button" className="tane-btn tane-action-cta tane-btn-tinted" onClick={onUndoWater}>
                    Urungkan siram
                  </button>
                ) : (
                  <button
                    type="button"
                    className={`tane-btn tane-action-cta ${needsAction ? '' : 'tane-btn-primary'}`}
                    onClick={() => setWaterOpen(true)}
                  >
                    <Drop size={16} weight="fill" aria-hidden="true" />
                    <span>Catat siram</span>
                  </button>
                )}
                <button type="button" className="tane-btn tane-btn-plain tane-action-link" onClick={() => setWhyOpen(true)}>
                  Kenapa?
                </button>
                <button type="button" className="tane-btn tane-btn-plain tane-action-link" onClick={() => onAskMascot(`Kapan ${pot.name} perlu disiram?`)}>
                  Tanya Nagi
                </button>
              </div>

            </section>
          )}

          <section className="tane-card book-stack" aria-label="Grafik kelembapan">
            <div className="book-line"><h2 className="tane-headline">Kelembapan</h2>
            <TaneSegmented label="Rentang kelembapan" options={['24 jam','7 hari']} index={range==='day'?0:1} onChange={i=>{setRange(i?'week':'day');setSample(null)}}/></div>
            <SensorTimeline sensor="moisture" pot={pot} readings={readings} win={win} care={careEntries}
              selected={historical?.at??null} onSelect={time=>setSample({pot:pot.id,time,range})} expand={()=>setChartSensor('moisture')}/>
          </section>
        </div>
      </div>
      <div className="book-columns">
        <div className="book-stack">
          {onSwitchPlant && <button type="button" className="tane-btn tane-btn-tinted" onClick={onSwitchPlant}>Ganti tanaman</button>}
          {/* Sorotan (Highlights.kt) */}
          {insightLines.length > 0 && (
            <section className="tane-arrive tane-arrive-2" aria-label="Sorotan">
              <div className="tane-section-head">
                <h2 className="tane-title3" style={{ margin: 0 }}>Sorotan</h2>
              </div>
              <div className="tane-card" style={{ display: 'grid', gap: '0.5rem' }}>
                {insightLines.map((line, i) => (
                  <p key={i} className="tane-subhead" style={{ margin: 0, color: 'var(--t-ink)' }}>{line}</p>
                ))}
              </div>
            </section>
          )}


        </div><div className="book-stack">
          {/* Riwayat (CareStrip + latest 3 entries) */}
          <section className="tane-arrive tane-arrive-4" aria-label="Riwayat perawatan">
            <div className="tane-section-head">
              <h2 className="tane-title3" style={{ margin: 0 }}>Riwayat</h2>
              <button type="button" className="tane-btn tane-btn-plain" onClick={onOpenActivity} style={{ minHeight: '2rem', fontSize: '0.875rem' }}>
                Lihat semua
              </button>
            </div>
            <div className="tane-card" style={{ display: 'grid', gap: '0.9rem' }}>
              <CareStrip marks={marks} />
              {careEntries.length === 0 ? (
                <p className="tane-footnote" style={{ margin: 0 }}>Belum ada catatan siram atau perawatan untuk pot ini.</p>
              ) : (
                <div style={{ display: 'grid', gap: '0.5rem', borderTop: '1px solid var(--t-separator)', paddingTop: '0.75rem' }}>
                  {careEntries.slice(0, 3).map(entry => (
                    <div key={entry.id} style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '0.75rem' }}>
                      <div>
                        <div style={{ fontWeight: 500, fontSize: '0.92rem' }}>
                          {CARE_KIND_LABEL[entry.kind]}{entry.amountMl ? ` · ${entry.amountMl} mL` : ''}
                        </div>
                        {entry.notes && <div className="tane-footnote">{entry.notes}</div>}
                      </div>
                      <span className="tane-caption" style={{ whiteSpace: 'nowrap' }}>{formatDayTime(entry.observedAt)}</span>
                    </div>
                  ))}
                </div>
              )}
            </div>
          </section>

          {/* Umur (DayRuler scrubbing PlantRenderStage live) */}
          <section className="tane-arrive tane-arrive-5" aria-label="Umur dan fase tumbuh">
            <div className="tane-section-head">
              <h2 className="tane-title3" style={{ margin: 0 }}>Umur · Hari ke-{shownDay}</h2>
              {scrubDay !== null && scrubDay !== todayDay && (
                <button type="button" className="tane-btn tane-btn-plain" onClick={() => setScrubDay(null)} style={{ minHeight: '2rem', fontSize: '0.875rem' }}>
                  Hari ini
                </button>
              )}
            </div>
            <div className="tane-card" style={{ display: 'grid', gap: '0.6rem' }}>
              <DayRuler
                day={shownDay}
                today={todayDay}
                maxDay={maxDay}
                phases={sp?.phases ?? [{ start: 0, name: 'Awal tanam' }, { start: 30, name: 'Vegetatif' }, { start: 60, name: 'Berbunga' }]}
                onDay={setScrubDay}
              />
              <p className="tane-footnote" style={{ margin: 0 }}>
                Geser penggaris untuk melihat tahap tumbuh {pot.crop}. Hanya mengubah ilustrasi, bukan ambang sensor.
              </p>
            </div>
          </section>
        </div>
      </div>

      {/* WaterSheet Dialog */}
      <Dialog open={waterOpen} onOpenChange={setWaterOpen}>
        <DialogContent style={{ maxWidth: '27rem', borderRadius: '1.5rem' }}>
          <DialogTitle className="tane-title3">Catat siram · {pot.name}</DialogTitle>
          {waterError && <p role="alert">{waterError}</p>}
          <DialogDescription className="tane-footnote">
            Pilih perkiraan volume air yang disiramkan agar Ritsu mencatat respons kelembapan tanah.
          </DialogDescription>
          <div style={{ display: 'grid', gap: '0.85rem', marginTop: '0.65rem' }}>
            <TaneSegmented
              label="Volume air"
              options={WATER_PRESETS.map(p => p.label)}
              index={waterPresetIdx}
              onChange={i => { setWaterPresetIdx(i); setCustomMl('') }}
            />
            <WaterVolumeRuler ml={Number(customMl || WATER_PRESETS[waterPresetIdx].ml)} onChange={setCustomMl} />
            <label className="miro-field">
              <span>Atau isi manual (mL)</span>
              <input
                type="number"
                min={0}
                step="any"
                max={MAX_WATER_ML}
                placeholder={`Default ${WATER_PRESETS[waterPresetIdx].ml} mL`}
                value={customMl}
                onChange={e => setCustomMl(e.target.value)}
              />
            </label>
            <label className="miro-field">
              <span>Catatan singkat (opsional)</span>
              <input
                type="text"
                maxLength={120}
                placeholder="Contoh: Disiram pagi sebelum matahari terik"
                value={waterNote}
                onChange={e => setWaterNote(e.target.value)}
              />
            </label>
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.5rem' }}>
              <button type="button" className="tane-btn tane-btn-plain" onClick={() => setWaterOpen(false)}>Batal</button>
              <button type="button" className="tane-btn tane-btn-primary" disabled={saving} onClick={submitWater}>
                <Drop size={16} weight="fill" aria-hidden="true" />Simpan siram
              </button>
            </div>
          </div>
        </DialogContent>
      </Dialog>

      {/* Why / Advice Explanation Dialog */}
      <Dialog open={whyOpen} onOpenChange={setWhyOpen}>
        <DialogContent style={{ maxWidth: '27rem', borderRadius: '1.5rem' }}>
          <DialogTitle className="tane-title3">Kenapa saran ini muncul?</DialogTitle>
          <DialogDescription className="tane-subhead">
            {awaitingReading ? sentence : pot.advice?.reason ?? sentence}
          </DialogDescription>
          {ref && (
            <div className="tane-card" style={{ marginTop: '0.6rem', background: 'var(--t-canvas)', display: 'grid', gap: '0.35rem', padding: '0.9rem 1rem' }}>
              <div className="tane-footnote">Acuan {pot.crop}:</div>
              <div className="tane-footnote">• Kelembapan nyaman: <strong>{ref.low}%–{ref.wet}%</strong></div>
              <div className="tane-footnote">• Batas panas tanah: <strong>{ref.hotC} °C</strong></div>
              <div className="tane-footnote">• Rentang pH sesuai: <strong>{ref.ph[0].toFixed(1).replace('.',',')}–{ref.ph[1].toFixed(1).replace('.',',')}</strong></div>
            </div>
          )}
          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.5rem', marginTop: '0.75rem' }}>
            <button type="button" className="tane-btn tane-btn-plain" onClick={() => setWhyOpen(false)}>Tutup</button>
            <button type="button" className="tane-btn tane-btn-primary" onClick={() => { setWhyOpen(false); onAskMascot(`Jelaskan kondisi ${pot.name} sekarang`) }}>
              Tanya Nagi
            </button>
          </div>
        </DialogContent>
      </Dialog>

      {/* Rename Pot Dialog */}
      <Dialog open={renameOpen} onOpenChange={setRenameOpen}>
        <DialogContent style={{ maxWidth: '25rem', borderRadius: '1.5rem' }}>
          <DialogTitle className="tane-title3">Ubah nama pot</DialogTitle>
          <DialogDescription className="tane-footnote">Beri nama yang mudah Anda kenali di Hari ini.</DialogDescription>
          <form
            style={{ display: 'grid', gap: '0.8rem', marginTop: '0.6rem' }}
            onSubmit={e => {
              e.preventDefault()
              const trimmed = renameDraft.trim()
              if (trimmed) { onRenamePot(pot, trimmed); setRenameOpen(false) }
            }}
          >
            <label className="miro-field">
              <span>Nama pot</span>
              <input type="text" required maxLength={48} value={renameDraft} onChange={e => setRenameDraft(e.target.value)} />
            </label>
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.5rem' }}>
              <button type="button" className="tane-btn tane-btn-plain" onClick={() => setRenameOpen(false)}>Batal</button>
              <button type="submit" className="tane-btn tane-btn-primary">Simpan</button>
            </div>
          </form>
        </DialogContent>
      </Dialog>

      {/* Full Sensor Chart + ZoneDonut Sheet */}
      <Dialog open={chartSensor !== null} onOpenChange={open => { if (!open) setChartSensor(null) }}>
        <DialogContent showCloseButton={false} style={{ maxWidth: '34rem', borderRadius: '1.5rem' }}>
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '0.5rem' }}>
            <div>
              <DialogTitle className="tane-title3">{chartSensor ? SENSOR_LABEL[chartSensor] : ''}</DialogTitle>
              <DialogDescription className="tane-footnote">{pot.name} · {range === 'day' ? '24 jam terakhir' : '7 hari terakhir'}</DialogDescription>
            </div>
            <button type="button" className="icon-button" aria-label="Tutup grafik" onClick={() => setChartSensor(null)}>
              <X size={18} aria-hidden="true" />
            </button>
          </div>
          {chartSensor && (
            <div style={{ display: 'grid', gap: '1rem', marginTop: '0.6rem' }}>
              <TaneSegmented
                label="Rentang grafik"
                options={['24 jam', '7 hari']}
                index={range === 'day' ? 0 : 1}
                onChange={i => setRange(i === 0 ? 'day' : 'week')}
              />
              <SensorTraceCard
                sensor={chartSensor}
                segments={activeChartSegs}
                window={win}
                latestValue={chartSensor === 'moisture' ? pot.moisture : chartSensor === 'temperature' ? pot.temperature : pot.ph}
                reference={ref}
                week={range === 'week'}
                demo={pot.demo}
              />
              {activeChartSplit && activeChartSplit.total > 0 && (
                <div className="tane-card" style={{ padding: '1rem' }}>
                  <div className="tane-headline" style={{ marginBottom: '0.6rem' }}>Waktu di tiap zona</div>
                  <ZoneDonut sensor={chartSensor} split={activeChartSplit} />
                </div>
              )}
            </div>
          )}
        </DialogContent>
      </Dialog>

      {/* Sensor Diagnostics Dialog */}
      <Dialog open={diagOpen} onOpenChange={setDiagOpen}>
        <DialogContent style={{ maxWidth: '27rem', borderRadius: '1.5rem' }}>
          <DialogTitle className="tane-title3">Diagnostik sensor</DialogTitle>
          <DialogDescription className="tane-footnote">Ringkasan kualitas sampel yang diterima dari {pot.name}.</DialogDescription>
          <div className="tane-group" style={{ marginTop: '0.65rem' }}>
            <div className="tane-cell"><span className="tane-cell-body"><span className="tane-cell-title">Total bacaan valid</span></span><span className="tane-cell-value">{validCount}</span></div>
            <div className="tane-cell"><span className="tane-cell-body"><span className="tane-cell-title">Gangguan / tidak valid</span></span><span className="tane-cell-value">{errorCount}</span></div>
            <div className="tane-cell"><span className="tane-cell-body"><span className="tane-cell-title">Status kelembapan</span></span><span className="tane-cell-value">{potStatus(pot, awaitingReading).label}</span></div>
            <div className="tane-cell"><span className="tane-cell-body"><span className="tane-cell-title">Baterai</span></span><span className="tane-cell-value">{batteryLabel}</span></div>
          </div>
          <div style={{ display: 'flex', justifyContent: 'flex-end', marginTop: '0.75rem' }}>
            <button type="button" className="tane-btn tane-btn-primary" onClick={() => setDiagOpen(false)}>Selesai</button>
          </div>
        </DialogContent>
      </Dialog>

      {/* Practice Dialog */}
      <Dialog open={aboutPractice} onOpenChange={setAboutPractice}>
        <DialogContent style={{ maxWidth: '25rem', borderRadius: '1.5rem' }}>
          <DialogTitle className="tane-title3" style={{ display: 'flex', alignItems: 'center', gap: '0.45rem' }}>
            <Info size={18} aria-hidden="true" />Mode latihan
          </DialogTitle>
          <DialogDescription className="tane-subhead">
            Data untuk {pot.name} adalah contoh 7 hari untuk latihan. Masuk dan pasangkan sensor fisik untuk memantau tanaman asli Anda.
          </DialogDescription>
          <div style={{ display: 'flex', justifyContent: 'flex-end', marginTop: '0.75rem' }}>
            <button type="button" className="tane-btn tane-btn-primary" onClick={() => setAboutPractice(false)}>Mengerti</button>
          </div>
        </DialogContent>
      </Dialog>
    </div>
  )
}
