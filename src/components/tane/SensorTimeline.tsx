import { useId, type CSSProperties } from 'react'
import { Drop, ArrowsOutSimple } from '@phosphor-icons/react'
import { plottedReadings, referenceFor, zoneOf, type TaneReading, type TaneCareEntry, type TaneSensor, type TanePot, type HistoryWindow } from '../../lib/taneDomain'

import { readingLabel } from './potStatus'

export default function SensorTimeline({sensor, readings, win, pot, care, selected, onSelect, expand}:{
  sensor:TaneSensor
  readings:TaneReading[]
  win:HistoryWindow
  pot:TanePot
  care:TaneCareEntry[]
  selected:number|null
  onSelect:(time:number|null)=>void
  expand:()=>void
}){
  const id=useId()
  const segments=plottedReadings(readings,sensor,win)
  const points=segments.flat()
  const ref=referenceFor(pot.speciesId)
  const week=win.to-win.from>86_400_001
  const format=(t:number)=>new Date(t).toLocaleString('id-ID',{day:'numeric',month:'short',hour:'2-digit',minute:'2-digit'})
  const last=points.at(-1)
  const marks=care.filter(e=>e.kind==='watering'&&e.observedAt>=win.from&&e.observedAt<win.to)
  const bounds=ref ? sensor==='moisture' ? [ref.low,ref.wet] : sensor==='ph' ? ref.ph : [ref.hotC] : []
  const limits=bounds.map(v=>readingLabel(sensor,v))
  const zone=ref && last ? zoneOf(sensor,last.value!,ref) : null
  const summary=zone===null?'Belum ada acuan':zone===0?'Dalam rentang':zone<0?'Di bawah acuan':'Di atas acuan'
  const low=Math.min(...points.map(p=>p.value!),...bounds)
  const high=Math.max(...points.map(p=>p.value!),...bounds)
  const pad=Math.max(sensor==='moisture'?4:.35,(high-low)*.12)
  const x=(t:number)=>(t-win.from)/(win.to-win.from)*1000
  const y=(v:number)=>240*(high+pad-v)/(high-low+pad*2)
  const current=points.find(p=>p.at===selected)??last
  const label=current?readingLabel(sensor,current===last && sensor==='moisture'? Math.round(current.value!):current.value!):'—'
  const at=current?.at??win.to-1
  function seek(t:number) {
    const point=points.reduce((a,b)=>Math.abs(b.at-t)<Math.abs(a.at-t)?b:a)
    onSelect(point===last?null:point.at)
  }
  return <div className="history-chart" data-sensor={sensor}>
    <div className="book-line">
      <div><strong>{label}</strong>
      <small>{current?format(at):'Belum ada bacaan valid'}</small></div>
      <button type="button" className="tane-btn tane-btn-tinted" onClick={expand}><ArrowsOutSimple/>Perbesar grafik</button>
    </div>
    {last && current && <>
      <div className="history-stage">
        <svg viewBox="0 0 1000 240" preserveAspectRatio="none" aria-hidden="true">
          <defs><linearGradient id={id} x1="0" y1="0" x2="0" y2="1"><stop stopColor="currentColor" stopOpacity=".28"/><stop offset="1" stopColor="currentColor" stopOpacity=".02"/></linearGradient></defs>
          {[0,60,120,180,240].map(v=><path key={v} d={'M0 '+v+'h1000'} stroke="var(--line)" strokeDasharray="4 6"/>)}
          {bounds.map(v=><path key={v} d={'M0 '+y(v)+'h1000'} stroke="var(--t-warn)" strokeDasharray="8 5" vectorEffect="non-scaling-stroke"/>)}
          {segments.map(seg=>{
            const line=seg.map((r,i)=>(i?'L':'M')+x(r.at)+' '+y(r.value!)).join(' ')
            return seg.length===1?<circle key={seg[0].at} cx={x(seg[0].at)} cy={y(seg[0].value!)} r="4" fill="currentColor"/>:
              <g key={seg[0].at}><path d={line+' V240 H'+x(seg[0].at)+'Z'} fill={'url(#'+id+')'}/>
              <path d={line} stroke="currentColor" strokeWidth="2.3" fill="none" vectorEffect="non-scaling-stroke"/></g>
          })}
          <path d={'M'+x(at)+' 0v240'} stroke="var(--ink)" vectorEffect="non-scaling-stroke"/>
        </svg>
        {marks.map(m=><span className="water-mark" key={m.id} style={{left:x(m.observedAt)/10+'%'}}><Drop weight="fill"/></span>)}
        <i style={{left:x(at)/10+'%',top:y(current.value!)/2.4+'%'}}/>
        <span className="scrub-rail" aria-hidden="true" style={{'--read':x(at)/10+'%'} as CSSProperties}/>
        <input aria-label={sensor==='moisture'?'Waktu bacaan kelembapan':'Waktu bacaan sensor'} type="range" min={win.from} max={win.to-1} step={1} value={at}
          aria-valuetext={format(at)+' · '+label}
          onChange={e=>seek(+e.target.value)} onKeyDown={e=>{
            if(e.key==='End' || e.key==='Home'){e.preventDefault();onSelect(e.key==='Home' && points.length>1?points[0].at:null);return}
            if(['ArrowRight','ArrowUp','ArrowLeft','ArrowDown'].includes(e.key)){
              e.preventDefault()
              const i=points.indexOf(current)+(['ArrowLeft','ArrowDown'].includes(e.key)?-1:1)
              onSelect(i>=points.length-1?null:points[Math.max(0,i)].at)
            }
          }}/>
      </div>
      <div className="book-line time-axis"><span>{format(win.from)}</span><span>{format(win.to-1)}</span></div>
      <div className="book-line"><span>Telusuri {week?'7 hari':'24 jam'}</span><button type="button" className="back-now" disabled={at===last.at} onClick={()=>onSelect(null)}>Terbaru</button></div>
      <p className="zone-note">Terakhir · {summary}{limits.length?' ('+(limits.length===1?'di bawah ':'')+limits.join(' – ')+')':''}</p>
    </>}
    {marks.length>0 && <details><summary><Drop weight="fill"/> {marks.length} penyiraman</summary>
      {marks.map(m=><div className="book-line" key={m.id}>{format(m.observedAt)}<b>{m.amountMl!=null?m.amountMl+' mL':'Dicatat'}</b></div>)}</details>}
  </div>
}
