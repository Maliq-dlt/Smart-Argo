import type { TaneCareEntry } from '../../lib/taneDomain.ts'
import type { LedgerEntry } from '../../lib/walletHistory.ts'

export function gardenJournal(entries: TaneCareEntry[], units: string[], examples: TaneCareEntry[] = []) {
  const active = new Set(units)
  const sample = examples.filter(e => active.has(e.unitId))
  return { entries: [...sample, ...entries.filter(e => active.has(e.unitId))], isExample: sample.length > 0 }
}

// Buckets follow the local calendar, even when the meter sends UTC timestamps.
export function localEnergyWeek<T extends {start_at:string}>(windows: T[], today: Date) {
  return Array.from({length:7}, (_, i) => {
    const date = new Date(today.getFullYear(), today.getMonth(), today.getDate() - 6 + i)
    const next = new Date(date)
    next.setDate(date.getDate()+1)
    const rows = windows.filter(w => {
      const at = Date.parse(w.start_at)
      return at >= +date && at < +next
    })
    return {date,rows}
  })
}

function monday(at:number){
  const d=new Date(at)
  d.setHours(0,0,0,0)
  d.setDate(d.getDate()-(d.getDay()+6)%7)
  return d
}
export function wateringWeek(entries:TaneCareEntry[],at:number){
  const start=monday(at)
  return Array.from({length:7},(_,i)=>{
    const date=new Date(start)
    date.setDate(date.getDate()+i)
    const rows=entries.filter(e=>e.kind==='watering' && new Date(e.observedAt).toDateString()===date.toDateString())
    return {date, count:rows.length, ml:rows.reduce((sum,e)=>sum+(e.amountMl??0),0), unknown:rows.some(e=>e.amountMl===null)}
  })
}

export function groupLedger(entries:LedgerEntry[]){
  const rows:{at:number;items:LedgerEntry[];weekly:boolean}[]=[]
  const byWeek=new Map<number,LedgerEntry[]>()
  for(const entry of [...entries].sort((a,b)=>b.at-a.at)){
    if(entry.points<=0 || !/energi panel|panel surya|solar|energy/i.test(entry.note??'')){
      rows.push({at:entry.at,items:[entry],weekly:false})
      continue
    }
    const key=monday(entry.at).getTime()
    let items=byWeek.get(key)
    if(!items){
      items=[]
      byWeek.set(key,items)
      rows.push({at:key,items,weekly:true})
    }
    items.push(entry)
  }
  return rows
}
