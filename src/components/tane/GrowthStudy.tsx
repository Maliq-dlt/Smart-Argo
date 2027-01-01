import { Plant } from '@phosphor-icons/react'
import { speciesByCode } from '../../lib/species'
import { phaseNameFor, type TanePot } from '../../lib/taneDomain'

/** Side elevations of the two crops with a curated phase calendar. */
function StageDrawing({stage, bulb}:{stage:number; bulb:boolean}) {
  const h = [10,19,27,32][stage]
  return <svg viewBox="0 0 56 52" fill="none" stroke="currentColor" strokeLinecap="round" strokeLinejoin="round" strokeWidth="1.35" aria-hidden="true">
    <path d="M5 42h46m-38 3h7m15 0h7M24 45l-3 4m6-5-1 6m5-6 3 5" opacity=".6"/>
    {stage===0 ? <>
      <path d="M28 42V31q-11 0-13-9 12 0 13 9m0 3q3-12 13-11-2 10-13 11" fill="currentColor" fillOpacity=".2"/>
      <path d="m28 31-8-6m8 9 8-8"/>
    </> : bulb ? <>
      {[-2,-1,0,1,2].map(i=><path key={i} d={`M28 40Q${28+i*3} 23 ${28+8*i} ${40-h+Math.abs(i)*4} Q${30+5*i} 16 32 40Z`} fill="currentColor" fillOpacity=".13"/>)}
      {stage>1 && <path d="M27 28c0 4-7 5-7 9s4 5 8 5 9-2 9-6-7-4-7-8m-2 5q-5 5-1 9" fill="var(--surface)"/>}
    </> : <>
      <path d={`M28 42q2-8 0-${h}`}/>
      {Array.from({length:stage+2},(_,i)=><g key={i} transform={`translate(28 ${38-i*6}) scale(${i%2?-1:1} 1)`}>
        <path d="m0 0 6-6q6-6 14-2-5 8-14 2m0 0 9-1M6-6q-2-8 4-10 3 6-4 10" fill="currentColor" fillOpacity=".15"/>
      </g>)}
      {stage===2 && [[13,23],[40,16],[39,34]].map(([x,y])=><g key={x} transform={`translate(${x} ${y})`}>
        <path d="M0-1C-6-9-5-1-2 0Q-9 4-1 3Q0 10 2 3Q10 5 3 0Q7-8 0-1Z" fill="var(--surface)"/>
        <circle r="1.3" fill="currentColor"/>
      </g>)}
      {stage===3 && [[13,19],[40,26],[34,11]].map(([x,y])=><path key={x} transform={`translate(${x} ${y})`} d="M0 0q-4 2-2 7l5 7Q6-1 0 0Z" fill="currentColor"/>)}
    </>}
  </svg>
}

export default function GrowthStudy({pot}:{pot:TanePot}) {
  const species=speciesByCode(pot.speciesId)
  const day=pot.day
  const phases=species?.phases ?? []
  const current=day===null ? -1 : phases.findIndex(p=>p.name===phaseNameFor(pot.speciesId,day))
  return <section className="studio-instrument growth">
    <h2><Plant/>Fase tumbuh <small>{day===null?'Umur belum tercatat':'Hari ke-'+day}</small></h2>
    {current>=0 && phases.length>1 ? <>
      <ol aria-label="Acuan fase berdasarkan umur tanaman">
        {phases.map((p,i)=><li key={p.start} aria-current={current===i?'step':undefined} data-past={i<current} title={p.name+', mulai hari ke-'+p.start}>
          <StageDrawing stage={i} bulb={species?.id==='bawang'}/>
          <span>{p.name.replace('Awal tanam','Tanam').replace('Pembentukan umbi','Berumbi').replace('Pematangan umbi','Matang')}</span>
        </li>)}
      </ol>
      <div className="phase-key"><span>Perkiraan dari umur tanam</span><strong>{phases[current].name}</strong></div>
    </> : <p>{species?.name ?? pot.crop} · Belum ada acuan fase untuk pot ini.</p>}
    {pot.forecast && <p>{pot.weather} · {Math.round(pot.forecast.tempC)} °C di luar</p>}
  </section>
}
