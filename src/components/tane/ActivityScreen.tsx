import { potStatus, sensorSummary } from './potStatus'
import SensorTimeline from './SensorTimeline'
import { wateringWeek } from './week'
import WaterVolumeRuler, { MAX_WATER_ML } from './WaterVolumeRuler'
import { careRecap } from '../../lib/taneDomain'
import { useEffect, useMemo, useState } from 'react'
import {
  CaretRight,
  DownloadSimple,
  Drop,
  Eye,
  GitDiff,
  Leaf,
  NotePencil,
  Plus,
  X,
} from '@phosphor-icons/react'
import {
  CARE_KIND_LABEL,
  SENSOR_LABEL,
  dayRows,
  formatHHMM,
  formatLongDay,
  plottedReadings,
  referenceFor,
  spanText,
  valueWithUnit,
  windowOf,
  zoneSplit,
  type CareKind,
  type HistoryRange,
  type TaneCareEntry,
  type TanePot,
  type TaneReading,
  type TaneSensor,
} from '../../lib/taneDomain'
import { useIsDarkTheme } from '../../lib/taneHooks'
import { Dialog, DialogContent, DialogDescription, DialogTitle } from '../ui/dialog'
import { Select, SelectContent, SelectGroup, SelectItem, SelectTrigger, SelectValue } from '../ui/select'
import { Ritsu } from './Mascots'
import YearCare from './YearCare'
import { Landscape3D, RhythmHeatmap, SensorTraceCard, TaneSegmented, ZoneDonut, ZoneRings } from './TaneCharts'

const SENSORS: readonly TaneSensor[] = ['moisture', 'temperature', 'ph']
const CARE_KINDS: readonly CareKind[] = ['watering', 'fertilizing', 'inspection', 'note']

function dayHeader(ms: number, refMs: number): string {
  const d = new Date(ms), now = new Date(refMs)
  const key = (x: Date) => `${x.getFullYear()}-${x.getMonth()}-${x.getDate()}`
  const yest = new Date(refMs - 86_400_000)
  if (key(d) === key(now)) return 'Hari ini'
  if (key(d) === key(yest)) return 'Kemarin'
  return formatLongDay(d)
}

function CareGlyph({ kind }: { kind: CareKind }) {
  const bg = kind === 'watering' ? 'var(--t-water)' : kind === 'fertilizing' ? 'var(--t-tint)' : kind === 'inspection' ? 'var(--t-sun)' : 'var(--t-secondary)'
  const Icon = kind === 'watering' ? Drop : kind === 'fertilizing' ? Leaf : kind === 'inspection' ? Eye : NotePencil
  return (
    <span className="tane-glyph" style={{ background: bg, borderRadius: '50%' }}>
      <Icon size={16} weight="bold" aria-hidden="true" />
    </span>
  )
}

export interface ActivityScreenProps {
  pots: TanePot[]
  selectedPot: TanePot | null
  onSelectPot: (pot: TanePot) => void
  historyOf: (pot: TanePot) => TaneReading[]
  waitingIds:ReadonlySet<string>
  partialRecap:boolean
  recapEntries: TaneCareEntry[]
  recapIsExample: boolean
  careEntries: TaneCareEntry[]
  onLogCare: (pot: TanePot, kind: CareKind, amountMl: number | null, notes: string) => Promise<string>
  onCompareUnit: (unit: string | null) => void
  onAskRitsu: () => void
}

export default function ActivityScreen({
  pots,
  selectedPot,
  onSelectPot,
  historyOf,
  waitingIds,
  partialRecap,
  recapEntries,
  recapIsExample,
  careEntries,
  onLogCare,
  onCompareUnit,
  onAskRitsu,
}: ActivityScreenProps) {
  const [page,setPage]=useState(0)
  const [sample,setSample]=useState<{pot:string; time:number|null}|null>(null)
  const dark = useIsDarkTheme()
  const pot = selectedPot ?? pots[0] ?? null
  const [range, setRange] = useState<HistoryRange>('week')
  const [selectedSensorIdx, setSelectedSensorIdx] = useState(0)
  const [ritsuLine, setRitsuLine] = useState<string | null>(null)
  const [careOpen, setCareOpen] = useState(false)
  const [careKindIdx, setCareKindIdx] = useState(0)
  const [careMl, setCareMl] = useState('250')
  const [careNote, setCareNote] = useState('')
  const [chartSensor, setChartSensor] = useState<TaneSensor | null>(null)
  const [compareOpen, setCompareOpen] = useState(false)
  const [comparePotId, setComparePotId] = useState<string>('')

  const readings = useMemo(() => (pot ? historyOf(pot) : []), [pot, historyOf])
  const ref = useMemo(() => (pot ? referenceFor(pot.speciesId) : null), [pot])

  const endMs = useMemo(() => {
    const latest = readings.reduce((max, r) => Math.max(max, r.at), 0)
    return pot?.demo && latest > 0 ? latest : Math.max(Date.now(), latest)
  }, [readings, pot?.demo])
  const win = useMemo(() => windowOf(range, endMs), [range, endMs])

  const activeSensor = SENSORS[selectedSensorIdx]

  const ringItems = useMemo(() => {
    return SENSORS.map(sensor => {
      const sp = ref ? zoneSplit(readings, sensor, ref, win) : { low: 0, ok: 0, high: 0, total: 0 }
      return {
        sensor,
        share: ref && sp.total > 0 ? sp.ok / sp.total : null,
        split: sp,
        okSpan: sp.total > 0 ? spanText(sp.ok) : 'Belum ada',
      }
    })
  }, [readings, win, ref])

  const heatmapRows = useMemo(
    () => (range === 'week' ? dayRows(readings, activeSensor, win, 24) : []),
    [range, readings, activeSensor, win],
  )
  const landscapeRows = useMemo(
    () => (range === 'week' ? dayRows(readings, activeSensor, win, 48) : []),
    [range, readings, activeSensor, win],
  )

  const potCare = useMemo(
    () => (pot ? careEntries.filter(e => e.unitId === (pot.unitId ?? pot.id)) : []),
    [careEntries, pot],
  )
  const week=wateringWeek(potCare,Date.now())
  const total=week.reduce((n,d)=>n+d.ml,0)
  const volume=(n:number)=>n>=1000?(n/1000).toLocaleString('id-ID')+' L':n.toLocaleString('id-ID')+' mL'
  const recap = careRecap(recapEntries)
  const groupedCare = useMemo(() => {
    const map = new Map<string, TaneCareEntry[]>()
    for (const e of potCare) {
      const label = dayHeader(e.observedAt, Date.now())
      const list = map.get(label)
      if (list) list.push(e)
      else map.set(label, [e])
    }
    return [...map.entries()]
  }, [potCare])

  const sensorDotColor = (s: TaneSensor) =>
    s === 'moisture' ? (dark ? '#8fb3c0' : '#2e6e84')
    : s === 'temperature' ? (dark ? '#d6bc82' : '#b8860b')
    : (dark ? '#8fa582' : '#4d7a3e')

  const exportCsv = () => {
    if (!pot) return
    const weekWin = windowOf('week', endMs)
    const rows = readings.filter(r => r.at >= weekWin.from && r.at <= weekWin.to)
    const lines = ['timestamp_iso,sensor,quality,value']
    for (const r of rows) {
      lines.push(`${new Date(r.at).toISOString()},${r.sensor},${r.quality},${r.value ?? ''}`)
    }
    const blob = new Blob([lines.join('\r\n') + '\r\n'], { type: 'text/csv;charset=utf-8' })
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = `tane-${pot.name.toLowerCase().replace(/[^a-z0-9]+/g, '-')}-7hari.csv`
    a.click()
    window.setTimeout(() => URL.revokeObjectURL(url), 1000)
  }

  const comparePot = pots.find(p => p.id !== pot?.id && p.id === comparePotId) ?? pots.find(p => p.id !== pot?.id) ?? null
  const comparison = (page===1 || compareOpen) && !comparePot?.demo ? comparePot?.unitId : null
  useEffect(() => {
    if (!comparison) return
    onCompareUnit(comparison)
    return () => onCompareUnit(null)
  }, [comparison, onCompareUnit])
  const compareReadings = useMemo(() => (comparePot ? historyOf(comparePot) : []), [comparePot, historyOf])
  const compareStats = useMemo(() => {
    if (!pot || !comparePot) return null
    const weekWin = windowOf('week', endMs)
    const avgOf = (list: TaneReading[], s: TaneSensor) => {
      const vals = plottedReadings(list, s, weekWin).flat().map(r => r.value).filter((v): v is number => v !== null)
      return vals.length ? vals.reduce((a, b) => a + b, 0) / vals.length : null
    }
    return SENSORS.map(s => ({ sensor: s, a: avgOf(readings, s), b: avgOf(compareReadings, s) }))
  }, [pot, comparePot, readings, compareReadings, endMs])

  const [saving, setSaving] = useState(false)
  const [careError, setCareError] = useState('')
  const submitCare = async () => {
    if (!pot) return
    const kind = CARE_KINDS[careKindIdx]
    const ml = kind === 'watering' ? Number(careMl) : null
    if (ml !== null && (!Number.isFinite(ml) || ml <= 0 || ml > MAX_WATER_ML)) {
      setCareError('Isi volume air lebih dari 0 hingga 100.000 mL.'); return
    }
    setSaving(true)
    const error = await onLogCare(pot, kind, ml, careNote.trim())
    setSaving(false)
    setCareError(error)
    if (error) return
    setSample(null)
    setCareOpen(false)
    setCareNote('')
  }

  const handleRitsuTap = () => {
    const active = ringItems[selectedSensorIdx]
    if (active.share !== null) {
      setRitsuLine(`${SENSOR_LABEL[active.sensor]} berada di zona pas sekitar ${Math.round(active.share * 100)}% waktu (${active.okSpan}). Ketuk dua kali untuk bertanya padaku!`)
    } else {
      setRitsuLine('Aku mencatat semua pembacaan sensor pot ini. Ketuk dua kali untuk mengobrol denganku.')
    }
    window.setTimeout(() => setRitsuLine(null), 5500)
  }

  return (
    <div className="tane-screen book activity-book" aria-label="Aktivitas">
      <header className="tane-header tane-arrive">
        <div className="tane-header-text">
          <h1 className="tane-large-title" style={{ margin: 0 }}>Aktivitas</h1>
          <p className="tane-subhead" style={{ margin: 0 }}>
            {pot ? `${pot.name} · ${page===0?'Jurnal perawatan':range === 'day' ? '24 jam terakhir' : '7 hari terakhir'}` : 'Pilih pot untuk melihat riwayat'}
          </p>
        </div>

        <div className="tane-header-right">
          {pots.length > 1 && pot && (
            // The pot capsule (Android's pot chip): a status dot and the name; the menu grows out of it.
            <Select value={pot.id} onValueChange={id => { const found = pots.find(p => p.id === id); if (found) { setSample(null); onSelectPot(found) } }}>
              <SelectTrigger aria-label="Pilih pot" className="tane-pot-picker" data-attention={potStatus(pot,waitingIds.has(pot.id)).tone}>
                <i aria-hidden="true" /><SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectGroup>
                  {pots.map(p => (
                    <SelectItem key={p.id} value={p.id} data-attention={p.attention}>
                      {p.name} · {sensorSummary(p,waitingIds.has(p.id))}
                    </SelectItem>
                  ))}
                </SelectGroup>
              </SelectContent>
            </Select>
          )}
          {pot && (
            <button type="button" className="tane-btn tane-btn-primary" onClick={() => setCareOpen(true)} style={{ minHeight: '2.35rem', padding: '0 0.95rem' }}>
              <Plus size={16} weight="bold" aria-hidden="true" />
              <span>Catat perawatan</span>
            </button>
          )}
        </div>
      </header>

      {!pot ? (
        <section className="tane-card" style={{ display: 'flex', alignItems: 'center', gap: '1rem' }}>
          <Ritsu width={56} face="neutral" />
          <div>
            <h2 className="tane-title3" style={{ margin: 0 }}>Belum ada pot</h2>
            <p className="tane-subhead" style={{ margin: '0.2rem 0 0' }}>Tambahkan pot di Hari ini agar Ritsu bisa mencatat sensor dan jurnal perawatan.</p>
          </div>
        </section>
      ) : (
        <>
          <div className="book-line section-switch">
            <TaneSegmented label="Isi aktivitas" options={['Catatan','Grafik']} index={page} onChange={setPage}/>
            {page===1 && <TaneSegmented label="Rentang waktu aktivitas" options={['24 jam','7 hari']} index={range==='day'?0:1}
              onChange={i=>{setRange(i?'week':'day');setSample(null)}}/>}
          </div>
          {page===0 ? <div key="notes" className="book-columns book-enter">
            <div className="book-stack">
              <section className="tane-card week-water">
                <div className="book-line"><h2 className="tane-headline">Air minggu ini</h2><span>{pot.name}</span></div>
                <strong>{total===0 && week.some(d=>d.unknown)?'—':volume(total)}</strong>
                <span> · {week.reduce((n,d)=>n+d.count,0)} kali siram</span>
                {week.some(d=>d.unknown)&&<p>Sebagian catatan tanpa volume.</p>}
                <div className="day-stems">{week.map(d=><div key={d.date.getDay()}>
                  <small>{d.count?d.unknown && !d.ml?'Dicatat':volume(d.ml):'–'}</small>
                  <i style={{height:Math.max(3,74*d.ml/Math.max(1,...week.map(v=>v.ml)))}} data-water={!!d.count}/>
                  <b>{d.date.toLocaleDateString('id-ID',{weekday:'short'})}</b>
                  <small>{d.date.getDate()}</small>
                </div>)}</div>
              </section>
          {/* Care Journal grouped by day */}
          <section className="tane-arrive tane-arrive-4" aria-label="Jurnal perawatan">
            <div className="tane-section-head">
              <h2 className="tane-title3" style={{ margin: 0 }}>Riwayat · {pot.name}</h2>
              <button type="button" className="tane-btn tane-btn-plain" onClick={() => setCareOpen(true)} style={{ minHeight: '2rem', fontSize: '0.875rem' }}>
                + Tambah catatan
              </button>
            </div>

            {groupedCare.length === 0 ? (
              <div className="tane-card" style={{ display: 'flex', alignItems: 'center', gap: '1rem' }}>
                <Ritsu width={52} face="neutral" interactive onTap={onAskRitsu} />
                <div>
                  <div className="tane-headline">Belum ada catatan untuk {pot.name}</div>
                  <p className="tane-footnote" style={{ margin: '0.2rem 0 0' }}>
                    Catat siram, pupuk, atau pemeriksaan daun supaya riwayat {pot.name} lengkap.
                  </p>
                </div>
              </div>
            ) : (
              <div style={{ display: 'grid', gap: '0.85rem' }}>
                {groupedCare.map(([dayLabel, entries]) => (
                  <div key={dayLabel}>
                    <div className="tane-footnote" style={{ padding: '0 0.4rem 0.35rem', fontWeight: 600 }}>{dayLabel}</div>
                    <div className="tane-group">
                      {entries.map(entry => (
                        <div key={entry.id} className="tane-cell">
                          <CareGlyph kind={entry.kind} />
                          <span className="tane-cell-body">
                            <span className="tane-cell-title">
                              {CARE_KIND_LABEL[entry.kind]}{entry.amountMl ? ` · ${entry.amountMl} mL` : ''}
                            </span>
                            {entry.notes && <span className="tane-cell-sub">{entry.notes}</span>}
                          </span>
                          <span className="tane-cell-value">{formatHHMM(entry.observedAt)}</span>
                        </div>
                      ))}
                    </div>
                  </div>
                ))}
              </div>
            )}
          </section>


            </div>
            <aside className="book-stack">
          {recap && <section className="tane-card" aria-label="Rekap perawatan">
            <h2 className="tane-headline">{partialRecap?'Sebagian kebun':'Seluruh kebun'} · {recap.month}</h2>
            {!recapIsExample && <p className="tane-footnote">Hingga 100 catatan terakhir per alat.</p>}{recapIsExample && <p className="tane-footnote">Contoh latihan gabungan dari seluruh pot.</p>}
            <dl className="tane-recap-facts">{[
              ['Hari merawat', recap.days], ['Penyiraman', recap.watering], ['Rentetan terpanjang', `${recap.record} hari`],
              ['Paling sering dirawat', pots.find(p => (p.unitId ?? p.id) === recap.top)?.name ?? 'Pot dari jurnal'],
            ].map(([label, value]) => <div key={label}><dt>{label}</dt><dd>{value}</dd></div>)}</dl>
          </section>}
          {/* 31c: a year of watering, flat or raised (web; Android gets the flat one in 31g). */}
          <div className="tane-arrive tane-arrive-2"><YearCare entries={potCare} examplePotId={pot?.demo ? pot.id : undefined} /></div>


            </aside>
          </div> : <div className="book-stack book-enter" key="graph">
            <div className="book-columns">
              <section className="tane-card book-stack">
                <div className="book-line"><h2 className="tane-title3">{pot.name}</h2>
                  <TaneSegmented label="Pilih sensor" options={['Lembap','Suhu','pH']} index={selectedSensorIdx}
                    onChange={i=>{setSelectedSensorIdx(i);setSample(null)}}/>
                </div>
                <SensorTimeline key={activeSensor} pot={pot} readings={readings} win={win} sensor={activeSensor} care={potCare}
                  selected={sample?.pot===pot.id?sample.time:null} onSelect={time=>setSample({pot:pot.id,time})} expand={()=>setChartSensor(activeSensor)}/>
              </section>
              <aside className="book-stack">
                {comparePot && <section className="tane-card book-stack compare-reader">
                  <h2 className="tane-title3">Perbandingan pot</h2>
            <label className="miro-field">
              <span>Pot pembanding</span>
              <select
                value={comparePot?.id ?? ''}
                onChange={e => setComparePotId(e.target.value)}
                style={{ minHeight: '2.5rem', borderRadius: '0.75rem', padding: '0 0.75rem', border: '1px solid var(--t-separator)', background: 'var(--t-cell)', color: 'var(--t-ink)' }}
              >
                {pots.filter(p => p.id !== pot?.id).map(p => <option key={p.id} value={p.id}>{p.name}</option>)}
              </select>
            </label>

                  <small>Rata-rata 7 hari</small>
                  <div className="compare-pair"><b>Sensor</b><b>{pot.name}</b><b>{comparePot.name}</b></div>
                  {compareStats?.map(row=><div key={row.sensor} className="compare-pair" data-active={row.sensor===activeSensor}>
                    <span>{SENSOR_LABEL[row.sensor]}</span>
                    {[row.a,row.b].map((v,i)=><strong key={i}>{v===null?'—':valueWithUnit(row.sensor,v)}</strong>)}
                  </div>)}
                </section>}
          {/* Data tools: Compare 7d + Export CSV */}
          <section className="tane-arrive tane-arrive-5" aria-label="Data dan ekspor">
            <div className="tane-section-head">
              <h2 className="tane-title3" style={{ margin: 0 }}>Data</h2>
            </div>
            <div className="tane-group">
              {pots.length > 1 && (
                <button type="button" className="tane-cell" onClick={() => setCompareOpen(true)}>
                  <span className="tane-glyph" style={{ background: 'var(--t-tint)' }}><GitDiff size={16} weight="bold" aria-hidden="true" /></span>
                  <span className="tane-cell-body">
                    <span className="tane-cell-title">Bandingkan 7 hari</span>
                    <span className="tane-cell-sub">Rata-rata sensor berdampingan dengan pot lain</span>
                  </span>
                  <CaretRight size={15} style={{ color: 'var(--t-tertiary)' }} aria-hidden="true" />
                </button>
              )}
              <button type="button" className="tane-cell" onClick={exportCsv}>
                <span className="tane-glyph" style={{ background: 'var(--t-water)' }}><DownloadSimple size={16} weight="bold" aria-hidden="true" /></span>
                <span className="tane-cell-body">
                  <span className="tane-cell-title">Simpan CSV 7 hari</span>
                  <span className="tane-cell-sub">Unduh tabel kelembapan, suhu, dan pH untuk {pot.name}</span>
                </span>
                <CaretRight size={15} style={{ color: 'var(--t-tertiary)' }} aria-hidden="true" />
              </button>
            </div>
          </section>

              </aside>
            </div>
            <details className="tane-card book-more"><summary>Rincian zona sensor {range==='week'?'dan ritme harian':''}</summary>
          {/* Summary Card: ZoneRings + clickable legend + interactive Ritsu */}
          <section className="tane-card tane-arrive tane-arrive-1" aria-label="Ringkasan zona sensor">
            <div className="tane-summary-flex">
              <ZoneRings
                rings={ringItems.map(r => ({ sensor: r.sensor, share: r.share }))}
                selected={selectedSensorIdx}
                onSelect={setSelectedSensorIdx}
              />

              <div className="tane-ring-legend">
                {ringItems.map((r, i) => (
                  <button
                    key={r.sensor}
                    type="button"
                    className="tane-ring-row"
                    aria-pressed={i === selectedSensorIdx}
                    onClick={() => setSelectedSensorIdx(i)}
                  >
                    <span className="tane-ring-dot" style={{ background: sensorDotColor(r.sensor) }} />
                    <span style={{ flex: 1, fontWeight: i === selectedSensorIdx ? 600 : 500 }}>{SENSOR_LABEL[r.sensor]}</span>
                    <span className="tane-footnote" style={{ fontVariantNumeric: 'tabular-nums' }}>
                      {r.share !== null ? `${Math.round(r.share * 100)}% · ${r.okSpan}` : 'Belum ada acuan'}
                    </span>
                  </button>
                ))}
              </div>

              <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: '0.35rem' }}>
                <Ritsu
                  width={62}
                  face={ritsuLine ? 'happy' : 'focus'}
                  look={-0.6}
                  interactive
                  onTap={handleRitsuTap}
                  onDoubleTap={onAskRitsu}
                  label="Ritsu pembaca sensor. Ketuk dua kali untuk bertanya."
                />
                <button type="button" className="tane-btn tane-btn-plain" onClick={onAskRitsu} style={{ minHeight: '1.8rem', fontSize: '0.78rem', padding: '0 0.5rem' }}>
                  Tanya Ritsu
                </button>
              </div>
            </div>

            {ritsuLine && (
              <p className="tane-footnote" role="status" style={{ margin: '0.75rem 0 0', paddingTop: '0.65rem', borderTop: '1px solid var(--t-separator)', color: 'var(--t-ink)' }}>
                <strong>Ritsu:</strong> {ritsuLine}
              </p>
            )}
          </section>


          {/* 7-Day Visual Bento Row: RhythmHeatmap + Landscape3D */}
          {range === 'week' && (
            <div className="tane-charts-grid-2 tane-arrive tane-arrive-2">
              <section className="tane-card" aria-label="Ritme harian">
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '0.65rem' }}>
                  <h2 className="tane-headline" style={{ margin: 0 }}>Ritme harian</h2>
                  <span className="tane-caption">{SENSOR_LABEL[activeSensor]}</span>
                </div>
                <RhythmHeatmap rows={heatmapRows} sensor={activeSensor} reference={ref} />
              </section>

              <section className="tane-card" aria-label="Lanskap tujuh hari">
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '0.65rem' }}>
                  <h2 className="tane-headline" style={{ margin: 0 }}>Tujuh hari</h2>
                  <span className="tane-caption">{SENSOR_LABEL[activeSensor]}</span>
                </div>
                <Landscape3D rows={landscapeRows} sensor={activeSensor} />
              </section>
            </div>
          )}


            </details>
          </div>}
        </>
      )}

      {/* CareJournalSheet Dialog */}
      <Dialog open={careOpen} onOpenChange={setCareOpen}>
        <DialogContent style={{ maxWidth: '27rem', borderRadius: '1.5rem' }}>
          <DialogTitle className="tane-title3">Catat perawatan · {pot?.name}</DialogTitle>
          {careError && <p role="alert">{careError}</p>}
          <DialogDescription className="tane-footnote">Tersimpan langsung di jurnal aktivitas pot ini.</DialogDescription>
          <div style={{ display: 'grid', gap: '0.85rem', marginTop: '0.65rem' }}>
            <TaneSegmented
              label="Jenis perawatan"
              options={CARE_KINDS.map(k => CARE_KIND_LABEL[k])}
              index={careKindIdx}
              onChange={setCareKindIdx}
            />
            {CARE_KINDS[careKindIdx] === 'watering' && (
              <>
              <WaterVolumeRuler ml={Number(careMl)} onChange={setCareMl} />
              <label className="miro-field">
                <span>Volume air (mL)</span>
                <input type="number" min={0} step="any" max={MAX_WATER_ML} value={careMl} onChange={e => setCareMl(e.target.value)} />
              </label>
              </>
            )}
            <label className="miro-field">
              <span>Catatan</span>
              <input
                type="text"
                maxLength={140}
                placeholder="Contoh: Daun segar, pucuk baru muncul"
                value={careNote}
                onChange={e => setCareNote(e.target.value)}
              />
            </label>
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.5rem' }}>
              <button type="button" className="tane-btn tane-btn-plain" onClick={() => setCareOpen(false)}>Batal</button>
              <button type="button" className="tane-btn tane-btn-primary" disabled={saving} onClick={submitCare}>Simpan catatan</button>
            </div>
          </div>
        </DialogContent>
      </Dialog>

      {/* Full Sensor Chart Dialog */}
      <Dialog open={chartSensor !== null} onOpenChange={open => { if (!open) setChartSensor(null) }}>
        <DialogContent showCloseButton={false} style={{ maxWidth: '34rem', borderRadius: '1.5rem' }}>
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
            <div>
              <DialogTitle className="tane-title3">{chartSensor ? SENSOR_LABEL[chartSensor] : ''}</DialogTitle>
              <DialogDescription className="tane-footnote">{pot?.name} · {range === 'day' ? '24 jam' : '7 hari'}</DialogDescription>
            </div>
            <button type="button" className="icon-button" aria-label="Tutup grafik" onClick={() => setChartSensor(null)}>
              <X size={18} aria-hidden="true" />
            </button>
          </div>
          {chartSensor && pot && (
            <div style={{ display: 'grid', gap: '1rem', marginTop: '0.6rem' }}>
              <SensorTraceCard
                sensor={chartSensor}
                segments={plottedReadings(readings, chartSensor, win)}
                window={win}
                latestValue={chartSensor === 'moisture' ? pot.moisture : chartSensor === 'temperature' ? pot.temperature : pot.ph}
                reference={ref}
                week={range === 'week'}
                demo={pot.demo}
              />
              {(() => {
                const sp = ref ? zoneSplit(readings, chartSensor, ref, win) : null
                return sp && sp.total > 0 ? (
                  <div className="tane-card" style={{ padding: '1rem' }}>
                    <div className="tane-headline" style={{ marginBottom: '0.6rem' }}>Sebaran zona</div>
                    <ZoneDonut sensor={chartSensor} split={sp} />
                  </div>
                ) : null
              })()}
            </div>
          )}
        </DialogContent>
      </Dialog>

      {/* Compare 7 Days Dialog */}
      <Dialog open={compareOpen} onOpenChange={setCompareOpen}>
        <DialogContent style={{ maxWidth: '30rem', borderRadius: '1.5rem' }}>
          <DialogTitle className="tane-title3">Bandingkan 7 hari</DialogTitle>
          <DialogDescription className="tane-footnote">Perbandingan rata-rata 7 hari {pot?.name} dengan pot lain.</DialogDescription>
          <div style={{ display: 'grid', gap: '0.85rem', marginTop: '0.65rem' }}>
            <label className="miro-field">
              <span>Pot pembanding</span>
              <select
                value={comparePot?.id ?? ''}
                onChange={e => setComparePotId(e.target.value)}
                style={{ minHeight: '2.5rem', borderRadius: '0.75rem', padding: '0 0.75rem', border: '1px solid var(--t-separator)', background: 'var(--t-cell)', color: 'var(--t-ink)' }}
              >
                {pots.filter(p => p.id !== pot?.id).map(p => <option key={p.id} value={p.id}>{p.name}</option>)}
              </select>
            </label>
            {compareStats && pot && comparePot && (
              <div className="tane-group">
                {compareStats.map(row => (
                  <div key={row.sensor} className="tane-cell">
                    <span className="tane-cell-body">
                      <span className="tane-cell-title">{SENSOR_LABEL[row.sensor]}</span>
                      <span className="tane-cell-sub">{pot.name} vs {comparePot.name}</span>
                    </span>
                    <span className="tane-cell-value">
                      {row.a !== null ? valueWithUnit(row.sensor, row.a) : '—'} · {row.b !== null ? valueWithUnit(row.sensor, row.b) : '—'}
                    </span>
                  </div>
                ))}
              </div>
            )}
            <div style={{ display: 'flex', justifyContent: 'flex-end' }}>
              <button type="button" className="tane-btn tane-btn-primary" onClick={() => setCompareOpen(false)}>Tutup</button>
            </div>
          </div>
        </DialogContent>
      </Dialog>
    </div>
  )
}
