import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import { Drop, CaretLeft, CaretRight, ArrowCounterClockwise, ArrowClockwise, Minus, Plus, Play, Pause } from '@phosphor-icons/react'
import { type TanePot } from '../../lib/taneDomain'
import PlantRenderStage from './PlantRenderStage'

type Model = ReturnType<typeof import('./plantModel').mountPlant>

export default function PlantViewer({pot, position, waiting, historical, dryness, lightTint, onCycle}: {
  onCycle?: (step:number)=>void
  pot:TanePot
  historical?:string
  position:number
  waiting:boolean
  dryness:number
  lightTint?:string
}) {
  const canvas = useRef<HTMLCanvasElement>(null)
  const still = useRef<HTMLDivElement>(null)
  const ripple = useRef<HTMLSpanElement>(null)
  const previous = useRef({id:pot.id, position, waiting})
  const model = useRef<Model | null>(null)
  const {speciesId,day}=pot
  const supported=speciesId===1 || speciesId===2
  const [mounted,setMounted]=useState(false)
  const [presented,setPresented]=useState(false)
  const ready=supported && presented
  const [view,setView]=useState({angle:0,zoom:1})
  const [spinning,setSpinning]=useState(false)
  useEffect(()=>{
    if(!spinning || !ready)return
    let id=0,previous=performance.now()
    const observer = new IntersectionObserver(([entry]) => {
      if (!entry.isIntersecting) setSpinning(false)
    })
    if (canvas.current) observer.observe(canvas.current)
    const tick=(now:number)=>{
      if(document.documentElement.dataset.still==='true' || matchMedia('(prefers-reduced-motion: reduce)').matches){
        setSpinning(false)
        return
      }
      const step=Math.min(60,now-previous)*.00055
      previous=now
      setView(v=>({...v,angle:v.angle+step}))
      id=requestAnimationFrame(tick)
    }
    id=requestAnimationFrame(tick)
    return ()=>{observer.disconnect();cancelAnimationFrame(id)}
  },[spinning,ready])
  const drag=useRef<{x:number;angle:number}|null>(null)
  useEffect(()=>{
    const node=canvas.current
    if(!node || !supported)return
    let live=true
    const lost=()=>{
      if(!live)return
      setPresented(false)
      setMounted(false)
      setSpinning(false)
    }
    import('./plantModel').then(({mountPlant})=>{
      if(!live)return
      model.current=mountPlant(node,()=>setPresented(true),lost)
      setMounted(true)
    }).catch(lost)
    return ()=>{
      live=false
      model.current?.dispose()
      model.current=null
    }
  },[supported])
  useLayoutEffect(()=>{
    if(!supported){
      setMounted(false)
      setPresented(false)
      setSpinning(false)
      return
    }
    if(!mounted || !model.current)return
    try {
      model.current.update(speciesId,day ?? 35,dryness)
    } catch {
      setMounted(false)
      setPresented(false)
      setSpinning(false)
    }
  },[supported,mounted,speciesId,day,dryness])
  useLayoutEffect(()=>{
    if(mounted)model.current?.view(view.angle,view.zoom)
  },[view,mounted])
  // Start after the new frame has been copied. Never fade or remount the canvas.
  useLayoutEffect(()=>{
    const last=previous.current
    previous.current={id:pot.id,position,waiting}
    if(document.documentElement.dataset.still==='true' || matchMedia('(prefers-reduced-motion: reduce)').matches)return
    let motion: Animation | undefined
    if(last.id!==pot.id){
      const side=position<last.position ? -1 : 1
      const target=still.current ?? canvas.current
      motion=target?.animate([
        {transform:`translate3d(${side*14}%, -3%, 0) scale(.9)`},
        {transform:'translate3d(0, 0, 0) scale(1)'}
      ],{duration:400,easing:'cubic-bezier(.23,.69,.27,1)'})
    }else if(!last.waiting && waiting){
      motion=ripple.current?.animate([
        {transform:'scale(.38)',opacity:0},
        {transform:'scale(.72)',opacity:1,offset:.32},
        {transform:'scale(1.2)',opacity:0}
      ],{duration:400,easing:'ease-out'})
    }
    return ()=>motion?.cancel()
  },[pot.id,position,waiting])
  const turn=(angle:number)=>{setSpinning(false);setView(v=>({...v,angle:v.angle+angle}))}
  const zoom=(step:number)=>setView(v=>({...v,zoom:Math.max(.75,Math.min(1.24,v.zoom+step))}))
  return <section className="botanical" aria-label={'Simulasi '+pot.name}>
    <div className="display-base">
      <span ref={ripple} className="water-ripple" aria-hidden="true"/>
      {ready && <svg className="bearing" viewBox="-110 -110 220 220" aria-hidden="true" preserveAspectRatio="none">
        <g transform={'rotate('+(-view.angle*180/Math.PI)+')'}>
          <circle r="101" fill="none" stroke="currentColor" strokeWidth=".55"/>
          {Array.from({length:72},(_,i)=><path key={i} d={i%6===0?'M0 97V106':'M0 101V105'} stroke="currentColor" strokeWidth={i%6===0?1:.55} transform={'rotate('+i*5+')'}/>)}
          <path d="M-4 109L0 96 4 109Z" fill="var(--soil)"/>
        </g>
      </svg>}
    </div>
    <canvas className="botanical-model" title="Geser untuk memutar" ref={canvas} style={{visibility:ready?'visible':'hidden'}} aria-label={'Ilustrasi 3D '+pot.name}
      onPointerDown={e=>{
        setSpinning(false)
        e.currentTarget.setPointerCapture(e.pointerId)
        drag.current={x:e.clientX,angle:view.angle}
      }}
      onPointerMove={e=>{
        const start=drag.current
        if(!start)return
        setView({...view,angle:start.angle+(e.clientX-start.x)*.016})
      }}
      onLostPointerCapture={()=>{drag.current=null}} />
    {!ready && <div className="botanical-still" ref={still}>
      <PlantRenderStage speciesId={speciesId} day={day} moisture={pot.moisture} brushable
        dryness={dryness} lightTint={lightTint} label={'Ilustrasi '+pot.name}/>
    </div>}
    {onCycle && <>
      <button type="button" className="cycle previous" aria-label="Pot sebelumnya" onClick={()=>onCycle(-1)}><CaretLeft /></button>
      <button type="button" className="cycle next" aria-label="Pot berikutnya" onClick={()=>onCycle(1)}><CaretRight /></button>
    </>}
    <div className="model-reading">
      <span><Drop weight="fill"/>Kelembapan</span>
      <strong className="moisture-value">{historical ?? (pot.moisture===null?'—':Math.round(pot.moisture)+'%')}</strong>{historical && <small>Riwayat</small>}
    </div>
    <div className="model-label">{ready?'Simulasi 3D':'Ilustrasi'}</div>
    {ready && <output className="model-angle" aria-live="off" aria-label="Sudut putar">{(Math.round(view.angle*180/Math.PI)%360+360)%360}°</output>}
    {ready && <div className="model-tools">
      <button type="button" className="auto-orbit" aria-pressed={spinning} onClick={()=>setSpinning(!spinning)}>{spinning?<Pause weight="fill"/>:<Play weight="fill"/>}{spinning?'Jeda':'Putar otomatis'}</button>
      <button type="button" aria-label="Putar kiri" onClick={()=>turn(-.6)}><ArrowCounterClockwise/></button>
      <button type="button" aria-label="Putar kanan" onClick={()=>turn(.6)}><ArrowClockwise/></button>
      <button type="button" aria-label="Perkecil" disabled={view.zoom<=.75} onClick={()=>zoom(-.125)}><Minus/></button>
      <button type="button" aria-label="Atur ulang tampilan" onClick={()=>{setSpinning(false);setView({angle:0,zoom:1})}}>{Math.round(view.zoom*100)}%</button>
      <button type="button" aria-label="Perbesar" disabled={view.zoom>=1.24} onClick={()=>zoom(.125)}><Plus/></button>
    </div>}
  </section>
}
