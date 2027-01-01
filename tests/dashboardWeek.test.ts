import test from 'node:test'
import assert from 'node:assert/strict'
import { gardenJournal, groupLedger, localEnergyWeek, wateringWeek } from '../src/components/tane/week.ts'
import { sampleLedger } from '../src/lib/walletHistory.ts'

test('weekly watering uses local Monday and keeps unknown quantities distinct from zero',()=>{
  const monday=new Date(2026,11,28)
  const row={id:'1',kind:'watering' as const,unitId:'a',observedAt:+monday,amountMl:250,notes:''}
  const days=wateringWeek([row,{...row,observedAt:+monday-1},{...row,kind:'note'},{...row,amountMl:null}],+new Date(2027,0,3))
  assert.equal(days[0].ml,250)
  assert.equal(days[0].count,2)
  assert.equal(days[0].unknown,true)
  assert.equal(days[6].count,0)
})
test('the dated practice exchange remains separate and no credits disappear',()=>{
  const ledger=sampleLedger(+new Date(2027,0,2),[1,2,1,3,1,0,1])
  const rows=groupLedger(ledger)
  assert.deepEqual(rows.filter(r=>!r.weekly).map(r=>r.items[0]),ledger.filter(e=>e.points===-40))
  assert.equal(rows.flatMap(r=>r.items).length,ledger.length)
  assert.ok(rows.filter(r=>r.weekly).every(r=>new Date(r.at).getDay()===1 && r.items.every(e=>e.points>0)))
})
test('other positive adjustments are not panel credits',()=>{
  const row={id:'a',at:Date.now(),points:4,note:'Koreksi'}
  assert.equal(groupLedger([row])[0].weekly,false)
})

test('a filtered account journal is still real and excludes units outside the garden',()=>{
  const row={id:'1',kind:'watering' as const,unitId:'a',observedAt:0,amountMl:250,notes:''}
  const removed={...row,id:'2',unitId:'removed'}
  assert.deepEqual(gardenJournal([removed,row],['a']),{entries:[row],isExample:false})
  assert.equal(gardenJournal([],['a'],[row]).isExample,true)
  assert.equal(gardenJournal([],['a'],[removed]).isExample,false)
})

test('UTC energy windows follow local midnight across a new year',()=>{
  const start=new Date(2027,0,1)
  const windows=[-1,0,1].map(offset=>({start_at:new Date(+start+offset*900000).toISOString()}))
  const days=localEnergyWeek(windows,start)
  assert.deepEqual(days[5].rows,windows.slice(0,1))
  assert.deepEqual(days[6].rows,windows.slice(1))
  assert.equal(days.flatMap(d=>d.rows).length,3)
})
