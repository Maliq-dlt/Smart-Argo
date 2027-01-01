import { useId, useMemo, useState } from 'react'
import { Rolling } from './TaneCharts'
import { Flask, Thermometer, ChartLine, Ruler } from '@phosphor-icons/react'
import { SCALES, valueWithUnit, formatValue, bandOf, tapeFraction, formatHHMM, type TaneReading, chartSegments, type TanePot, referenceFor, temperatureWord, phWord } from '../../lib/taneDomain'

export function SoilReadout({pot}:{pot:TanePot}) {
  const ref = referenceFor(pot.speciesId)
  const words = { temperature:temperatureWord(pot.temperature,ref), ph:phWord(pot.ph,ref) }
  return <section className="studio-instrument soil">
    <h2><Ruler/>Profil tanah <small>Bacaan & acuan</small></h2>
    <svg viewBox="0 0 268 122" className="cutaway" aria-hidden="true" fill="none" stroke="currentColor">
      <g strokeWidth=".65" opacity=".55">
        <path strokeDasharray="3 3" d="M133 0v120M29 30h211M30 102h208"/>
        <path d="M60 30v72m-4-72h8m-8 72h8M83 111h100m-100-4v8m100-8v8"/>
        <path d="M93 48H37L24 35H6M161 63h45l16-16h40M142 83h80l12 12h28"/>
      </g>
      <path strokeDasharray="1 3" opacity=".45" d="M88 54h91M91 62h88M92 70h86M93 78h84M94 86h82M95 94h79"/>
      <path fill="var(--soil)" fillOpacity=".25" d="M80 40q53 14 106 0l-11 56q-42 12-84 0z"/>
      <path strokeWidth="1.6" d="M76 30a57 9 0 1 0 114 0a57 9 0 1 0-114 0M76 30v9q57 18 114 0v-9M81 41l10 55q42 12 84 0l10-55M94 97v4q39 11 78 0v-4"/>
      <g stroke="var(--soil)" strokeLinecap="round" strokeLinejoin="round">
        <path strokeWidth="1.5" d="M132 34q3-12-3-21q-16 0-19-10q18-2 19 10l-10-6M133 22q4-14 22-15q-5 15-22 15l12-9"/>
        <path d="M132 33q-1 13 7 24t-6 35M133 42l-17 17-6 23m8-25-14 2-6 10m14 6 9 10m11-32-5 10 4 11m8-17 14 8 9 22m-17-25 12-10 10-1m-10 23 12-6m-36 14-10 10"/>
      </g>
      <path strokeWidth="2" d="M169 45V18h6v26l-3 33z"/>
      {[ [93,48],[161,63],[142,83] ].map(([x,y])=><circle key={x} cx={x} cy={y} r="2.4" fill="var(--soil)"/>)}
      <g stroke="none" fill="currentColor" fontFamily="Geist" fontSize="9">
        <text x="6" y="31">H₂O</text><text x="246" y="43">°C</text><text x="247" y="91">pH</text>
      </g>
    </svg>
    {(['temperature','ph'] as const).map((sensor,i)=>{
      const Icon=[Thermometer,Flask][i]
      const value=pot[sensor], scale=SCALES[sensor], word=words[sensor]
      const range=bandOf(sensor,ref)
      return <div className="meter" key={sensor} data-tone={word?.tone}>
        <div><Icon/>{['Suhu','pH'][i]}<span>{word?.text}</span><strong>
          <Rolling value={value} exact format={n=>sensor==='ph'?formatValue(sensor,n):valueWithUnit(sensor,n)}/>
        </strong></div>
        <div className="ruler">
          <div aria-hidden="true">
            {range && <i style={{left:tapeFraction(range[0],scale)*100+'%',right:100-tapeFraction(range[1],scale)*100+'%'}}/>}
            {value!==null && <b style={{left:tapeFraction(value,scale)*100+'%'}}/>}
          </div>
          <small>{range ? sensor==='temperature' ? '≤ '+range[1]+' °C' : range.map(n=>n.toLocaleString('id-ID')).join('–') : '—'}</small>
        </div>
      </div>
    })}
  </section>
}

const hour = 3_600_000

export function MoisturePlot({readings, pot}:{readings:TaneReading[]; pot:TanePot}) {
  const id = useId()
  const [hours, setHours] = useState(24)
  const [pick, setPick] = useState<number | null>(null)
  const segments = useMemo(() => chartSegments(readings,'moisture'), [readings])
  const end = segments.at(-1)?.at(-1)?.at ?? 0
  const start = end - hours * hour
  const lines = useMemo(() => segments.map(group => group.filter(r=>r.at>=start)).filter(group=>group.length), [segments,start])
  const points = useMemo(()=>lines.flat(),[lines])
  const ref = pot.demo || !pot.slotId ? referenceFor(pot.speciesId) : null
  const x = (at:number) => 5+250*(at-start)/(hours*hour)
  const y = (v:number) => 89-.82*v
  const values=points.map(r=>r.value!)
  const active=pick===null ? null : points[pick]
  const time=(ms:number)=>new Date(ms).toLocaleDateString('id-ID',{day:'numeric',month:'short'})
  const pointLabel=(v:typeof active)=>v ? Math.round(v.value!)+'% • '+(time(v.at)+' ')+formatHHMM(v.at) : ''
  const range = useMemo(()=>{
    if (!points.length) return ''
    let min=Infinity, max=-Infinity
    for (const p of points) {min=Math.min(min,p.value!);max=Math.max(max,p.value!)}
    return Math.round(min)+'–'+Math.round(max)+'%'
  },[points])
  return <section className="plot">
    <h2><ChartLine/>Riwayat kelembapan
      <span className="periods" role="group" aria-label="Rentang kelembapan">
        {[24,168].map(n=><button type="button" key={n} aria-pressed={n===hours} onClick={()=>{setPick(null);setHours(n)}}>{n===24?'24 jam':'7 hari'}</button>)}
      </span>
    </h2>
    {points.length>=4 ? <>
      <div className="plot-range"><strong>{active ? Math.round(active.value!)+'%' : ref ? ref.low+'–'+ref.wet+'%' : range}</strong>
        <small>{active ? (time(active.at)+' ')+formatHHMM(active.at) : ref ? 'Rentang acuan' : 'min. – maks.'}</small></div>
      <div className="plot-area" onPointerLeave={e=>{if(e.pointerType==='mouse' && !e.currentTarget.matches(':focus-within'))setPick(null)}}>
        <svg viewBox="0 0 260 96" preserveAspectRatio="none" aria-label={'Rentang kelembapan '+range} role="img">
          <defs>
          {ref && <linearGradient id={id+'-zones'} gradientUnits="userSpaceOnUse" x1="0" y1="89" x2="0" y2="7">
            <stop stopColor="var(--t-dry-ink)" offset={Math.max(0,ref.low-2)/100}/>
            <stop stopColor="var(--t-ok-ink)" offset={(ref.low+2)/100}/>
            <stop stopColor="var(--t-ok-ink)" offset={(ref.wet-2)/100}/>
            <stop stopColor="var(--t-wet-ink)" offset={Math.min(100,ref.wet+2)/100}/>
          </linearGradient>}
          <linearGradient id={id} gradientUnits="userSpaceOnUse" x1="0" y1="0" x2="0" y2="96">
            <stop stopColor="var(--soil)" stopOpacity=".42"/><stop offset="1" stopColor="var(--soil)" stopOpacity=".02"/>
          </linearGradient></defs>
          {[7,48,89].map(v=><path key={v} d={'M5 '+v+'H255'} stroke="var(--line-strong)" strokeDasharray="2 4"/>)}
          {ref && <path d={'M5 '+y(ref.low)+'H255'} stroke="var(--t-dry-ink)" strokeDasharray="5 4"/>}
          {ref && values.some(v=>v>=ref.wet) && <path d={'M5 '+y(ref.wet)+'H255'} stroke="var(--t-wet-ink)" strokeDasharray="5 4"/>}
          {lines.map(group=>{
            const path=group.map((r,i)=>(i?'L':'M')+x(r.at)+' '+y(r.value!)).join(' ')
            return <g key={group[0].at}>
              <path d={path+'V90H'+x(group[0].at)+'Z'} fill={'url(#'+id+')'}/>
              <path d={path} fill="none" stroke={ref ? "url(#"+id+"-zones)" : "var(--soil)"} strokeWidth="2" strokeLinejoin="round"/>
              {group.length===1 && <circle cx={x(group[0].at)} cy={y(group[0].value!)} r="2" fill="var(--soil)"/>}
            </g>
          })}
          {active && <path d={'M'+x(active.at)+' 0V92'} stroke="var(--muted)"/>}
          <circle cx={x(active?.at ?? end)} cy={y(active?.value ?? values[values.length-1])} r="4" stroke="var(--surface)" strokeWidth="1.6" fill="var(--ink)"/>
        </svg>
        <input type="range" min={0} max={points.length-1} value={active ? pick! : points.length-1}
          aria-label="Baca titik kelembapan" aria-valuetext={pointLabel(active ?? points[points.length-1])}
          onChange={e=>setPick(Number(e.currentTarget.value))} onBlur={()=>setPick(null)}
          onFocus={()=>setPick(p=>p ?? points.length-1)}
          onPointerMove={e=>{
            if (e.pointerType!=='mouse' || e.buttons) return
            const rect=e.currentTarget.getBoundingClientRect()
            const t=start+((e.clientX-rect.left)/rect.width*260-5)/250*(end-start)
            setPick(points.reduce((a,r,i)=>Math.abs(r.at-t)<Math.abs(points[a].at-t)?i:a,0))
          }}/>
      </div>
      <div className="plot-axis"><span>{time(start)}</span><span>{time(end)}</span></div>
    </> : <p>Belum cukup bacaan untuk menampilkan grafik.</p>}
  </section>
}
