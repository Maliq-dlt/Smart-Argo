import { parseOverview, type UnitOverview } from './lib/deviceTelemetryClient'
import { gardenJournal } from './components/tane/week'
import { exampleYear } from './lib/yearCare'
import { lazy, Suspense, startTransition, useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react'
import { MotionConfig } from 'framer-motion'
import { CaretRight, Leaf, Package, Plant, Sun, Waveform, UserCircle } from '@phosphor-icons/react'
import { Dialog, DialogContent, DialogTitle, DialogDescription } from './components/ui/dialog'
import { evaluate } from './lib/agronomyEngine'
import { readBook, type Session } from './lib/sessionStore'
import { readWeek, readJournal } from './lib/taneHistory'
import { activeCycle, addGarden, addPersonalPot, daysBetween, emptyGarden, gardenFromServer, switchPlant, type GardenBook, type Outcome, type Slot } from './lib/garden'
import { addSiteOnServer, gardenErrorText, switchOnServer, type GardenRpc } from './lib/gardenServer'
import { curated, speciesByCode, speciesById } from './lib/species'
import { useReducedMotion } from './lib/taneHooks'
import SlotWizard, { type WizardInput } from './components/garden/SlotWizard'
import SwitchPlantDialog from './components/garden/SwitchPlantDialog'
import { features } from './lib/appMode'
import { browserStorage, keepDeviceCopy, readGarden, saveGarden } from './lib/gardenStore'
import './components/dashboard/dashboard.css'
import './components/garden/garden.css'
import './components/tane/tane.css'
import './components/tane/studio.css'
import './components/tane/book.css'
import DeleteAccount, { AFTER_SIGN_IN, DeletionPending } from './components/DeleteAccount'
import AccountProvider from './components/AccountProvider'
import { useAccount } from './components/accountContext'
import AccountGate from './components/AccountGate'
import { behindCurtain } from './lib/curtain'
import Loading from './components/Loading'
import PotSetup from './components/PotSetup'
import { entryView } from './lib/siteRoute'
import { oauthReturn, productAccountConfigured, signInRequired } from './lib/productAccountClient'
import NavCapsule, { type NavTab } from './components/shell/NavCapsule'
import AlertPreferences from './components/AlertPreferences'
import { parseCarePlants, type OverviewPlant } from './lib/overview'
import { parseRewardWorkspace } from './lib/productRewardClient'
import { parseEnergyWorkspace } from './lib/productEnergyClient'
import { applyAppearance, crossFade, readAppearance } from './lib/appearance'
import { playGlide } from './lib/uiSound'
import {
  attentionOf,
  liveCondition,
  buildPracticeHistory,
  buildPracticePots,
  moistureWord,
  pickFocusPot,
  referenceFor,
  type CareKind,
  type EnergySummary,
  type RewardBalance,
  type Speaker,
  type TaneCareEntry,
  type TanePot,
  type TaneReading,
} from './lib/taneDomain'
import TodayScreen from './components/tane/TodayScreen'
import PlantDetailScreen from './components/tane/PlantDetailScreen'
import ActivityScreen from './components/tane/ActivityScreen'
import SinarWalletScreen from './components/tane/SinarWalletScreen'
import AccountSettingsScreen from './components/tane/AccountSettingsScreen'
import Introduction from './components/tane/Introduction'
import FloatingNagi from './components/tane/FloatingNagi'
import { usePotWeather } from './lib/usePotWeather'
import { useLaptop } from './lib/useLaptop'
import CommandPalette from './components/shell/CommandPalette'
import { awaitingWaterReading, sensorSummary } from './components/tane/potStatus'
import { potCommands, type Command } from './lib/commands'
import AssistantSheet from './components/tane/AssistantSheet'

const LiveEcosystem = lazy(() => import('./components/LiveEcosystem'))
const PracticeEcosystem = lazy(() => import('./components/MiroEcosystemWorkspace'))

const pages = [
  { id: 'statistics', hash: '#statistik', label: 'Hari ini', title: 'Hari ini', lead: '' },
  { id: 'plant', hash: '#tanaman', label: 'Tanaman', title: 'Tanaman', lead: '', hidden: true },
  { id: 'activity', hash: '#aktivitas', label: 'Aktivitas', title: 'Aktivitas', lead: '' },
  { id: 'wallet', hash: '#dompet', label: 'Dompet Sinar', title: 'Dompet Sinar', lead: '', hidden: true },
  { id: 'intro', hash: '#perkenalan', label: 'Perkenalan', title: 'Perkenalan', lead: '', hidden: true },
  { id: 'ecosystem', hash: '#ekosistem', label: 'Ekosistem', title: 'Ekosistem Produk', lead: 'Akun, aktivasi, energi, Sinar, dan kurasi profil.', hidden: true },
  { id: 'profile', hash: '#profil', label: 'Akun', title: 'Akun', lead: '' },
  { id: 'alerts', hash: '#pengaturan-peringatan', label: 'Peringatan', title: 'Pengaturan peringatan', lead: 'Email peringatan perangkat dan tanaman Anda.', hidden: true },
  { id: 'delete', hash: '#hapus-akun', label: 'Hapus akun', title: 'Hapus akun', lead: 'Akun nonaktif sekarang, data dihapus 14 hari kemudian.', hidden: true },
] as const

const TAB_OF: Partial<Record<string, string>> = {
  plant: 'statistics',
  wallet: 'profile',
  ecosystem: 'profile',
  delete: 'profile',
  alerts: 'profile',
}
const GUEST_KEY = 'smart-agro.guest'
const CARE_KEY = 'tane.web.care'

const pageFromHash = () => {
  const found = pages.find(p => p.hash === location.hash)?.id
  if (!found) return 'statistics'
  return found
}

// Old, locally linked pots remain readable. Never start or rewrite a simulator session.
function readLinkedSessions() {
  try { return readBook(window.localStorage).book?.sessions ?? [] } catch { return [] }
}

function readStoredCare(): TaneCareEntry[] {
  try {
    const raw = localStorage.getItem(CARE_KEY)
    if (!raw) return []
    const parsed = JSON.parse(raw)
    if (Array.isArray(parsed)) return parsed.slice(0, 200)
  } catch { /* ignore */ }
  return []
}

function liveOverviewToTanePot(p: OverviewPlant): TanePot {
  const sp = speciesById(p.species)
  const att = liveCondition(p.status.tone)
  return {
    id: p.id,
    name: p.name,
    crop: sp.name,
    speciesId: sp.speciesId,
    place: p.place,
    day: p.day,
    weather: null,
    outdoor: false,
    moisture: p.moisture,
    temperature: null,
    ph: null,
    measuredAt: null,
    batteryVolts: null,
    attention: att,
    wet: p.status.tone === 'wet',
    demo: false,
    scenarioTitle: null,
    advice: { action: p.status.word, reason: att === 'needs_water'
      ? 'Kelembapan di bawah rentang pot ini. Periksa media sebelum menyiram.'
      : p.status.tone === 'wet' ? 'Kelembapan melebihi rentang pot ini. Tunda penyiraman.' : p.status.word },
    unitId: p.unitId ?? null,
    slotId: p.slotId,
    sessionId: p.sessionId,
    bandSource: p.bandSource ?? null,
  }
}

function gardenSlotToTanePot(slot: Slot, siteName: string | null, linked: Session | undefined): TanePot | null {
  const cycle = activeCycle(slot)
  if (!cycle) return null
  const sp = speciesByCode(cycle.speciesId)
  const ref = sp && sp.tier === 'kurasi' ? referenceFor(sp.speciesId) : null
  const evaluated = linked ? evaluate(linked.data) : null
  const last = linked?.data.samples.at(-1)
  const phVal = linked ? [...linked.data.samples].reverse().find(s => s.valid && s.ph !== null)?.ph ?? null : null
  const moisture = last?.valid ? last.moisture : null
  const temperature = last?.valid ? last.temp_c : null
  const word = moistureWord(moisture, ref)
  const day = Math.max(0, daysBetween(cycle.plantedOn, new Date().toLocaleDateString('en-CA')))
  return {
    id: `slot-${slot.id}`,
    name: cycle.nickname,
    crop: sp?.name ?? 'Cabai',
    speciesId: sp?.speciesId ?? 1,
    place: siteName && siteName !== cycle.nickname ? siteName : null,
    day,
    weather: null,
    outdoor: true,
    moisture,
    temperature,
    ph: phVal,
    measuredAt: null,
    batteryVolts: null,
    attention: attentionOf(null, word, moisture !== null),
    wet: word?.tone === 'wet',
    demo: true,
    scenarioTitle: null,
    advice: evaluated ? { action: evaluated.action, reason: evaluated.reason, decision: evaluated.decision } : null,
    unitId: `slot-${slot.id}`,
    slotId: slot.id,
    sessionId: linked?.id ?? null,
  }
}

function TaneWorkspace() {
  const [sessions] = useState(readLinkedSessions)
  const [notice, setNotice] = useState('')
  const [switchSlotId, setSwitchSlotId] = useState<string | null>(null)
  const [page, setPage] = useState(pageFromHash)
  // The tab lights up on the tap itself; the page under it may still be dissolving (crossFade).
  const [navPage, setNavPage] = useState(page)
  useEffect(() => setNavPage(page), [page])
  const laptop = useLaptop()
  const [hash, setHash] = useState(() => location.hash)
  const account = useAccount()
  const [guest, setGuest] = useState(() => { try { return localStorage.getItem(GUEST_KEY) === '1' } catch { return false } })
  const [returning] = useState(() => oauthReturn(location.search) !== null || location.hash.includes('error='))

  /* Sync saved Otomatis / Terang / Gelap theme on boot & system preference change */
  useEffect(() => {
    applyAppearance(readAppearance())
    if (typeof matchMedia !== 'function') return
    const mq = matchMedia('(prefers-color-scheme: dark)')
    const onSystem = () => { if (readAppearance() === 'auto') applyAppearance('auto') }
    mq.addEventListener('change', onSystem)
    return () => mq.removeEventListener('change', onSystem)
  }, [])

  useEffect(() => {
    if (hash === '#pengaturan-peringatan') {
      try { if (account.signedIn) sessionStorage.removeItem(AFTER_SIGN_IN); else sessionStorage.setItem(AFTER_SIGN_IN, hash) } catch { /* storage unavailable */ }
    }
    if (!account.signedIn || hash !== '#masuk') return
    let next = '#statistik'
    try { next = sessionStorage.getItem(AFTER_SIGN_IN) ?? next; sessionStorage.removeItem(AFTER_SIGN_IN) } catch { /* storage blocked */ }
    location.replace(next)
  }, [account.signedIn, hash])

  const currentPage = pages.find(p => p.id === page) ?? pages[0]
  const gardenScope = account.signedIn && account.identity ? encodeURIComponent(account.identity.email.toLowerCase()) : 'guest'
  const [gardenState, setGardenState] = useState(() => ({ scope: gardenScope, book: readGarden(browserStorage(), gardenScope).book }))
  if (gardenState.scope !== gardenScope) setGardenState({ scope: gardenScope, book: readGarden(browserStorage(), gardenScope).book })
  const garden = gardenState.scope === gardenScope ? gardenState.book : emptyGarden()
  const plantedOn = useMemo(() => Object.fromEntries(garden.slots.map(s => [s.id, s.cycles.find(c => !c.endedOn)?.plantedOn])), [garden])
  const setGarden = (change: (old: GardenBook) => GardenBook) => setGardenState(old => { const next = change(old.book); saveGarden(browserStorage(), old.scope, next); return { scope: old.scope, book: next } })
  const server = account.signedIn && account.loaded && account.identity && !account.deletion ? account.client : null
  const realCare = account.signedIn || !features.guest
  const gardenRpc: GardenRpc | null = server && ((name, body) => server.rpc(name, body))

  /* ─── Tane 1:1 State (Practice 10 pots + Live overview + Care journal + Assistant) ─── */
  const [practicePots, setPracticePots] = useState<TanePot[]>(() => buildPracticePots())
  const [extraReadings, setExtraReadings] = useState<Record<string, TaneReading[]>>({})
  const [practiceCare, setCareEntries] = useState<TaneCareEntry[]>(() => realCare ? [] : readStoredCare())
  const [selectedPotId, setSelectedPotId] = useState<string | null>(null)
  const [gardenReady, setGardenReady] = useState(false)
  const [livePots, setLivePots] = useState<TanePot[] | null>(null)
  const [liveRefreshTick, setLiveRefreshTick] = useState(0)
  const [liveRefreshing, setLiveRefreshing] = useState(false)
  const [liveWallet, setLiveWallet] = useState<{ balance: RewardBalance | null; summary: EnergySummary | null }>({ balance: null, summary: null })
  const [askSheet, setAskSheet] = useState<{ open: boolean; speaker: Speaker; question?: string | null }>({ open: false, speaker: 'nagi', question: null })
  const [addSheetOpen, setAddSheetOpen] = useState(false)
  const [paletteOpen, setPaletteOpen] = useState(false)
  const [waterRequest, setWaterRequest] = useState(false)
  const clearWaterRequest = useCallback(() => setWaterRequest(false), [])
  const shortcutRef = useRef<(e: KeyboardEvent) => void>(() => {})
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => shortcutRef.current(e)
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [])
  const [pendingWaterUndo, setPendingWaterUndo] = useState<{ potId: string; prevPot: TanePot; entryId: string; readingAt: number } | null>(null)
  const undoTimerRef = useRef<number | null>(null)

  useEffect(() => {
    if (realCare) return
    try { localStorage.setItem(CARE_KEY, JSON.stringify(practiceCare.slice(0, 200))) } catch { /* storage blocked */ }
  }, [practiceCare, realCare])

  useEffect(() => () => { if (undoTimerRef.current) clearTimeout(undoTimerRef.current) }, [])

  /* Fetch live overview + Sinar balance/energy when signed in */
  useEffect(() => {
    if (!server) { setLivePots(null); setLiveWallet({ balance: null, summary: null }); return }
    let live = true
    setLiveRefreshing(true)
    Promise.allSettled([
      server.rpc('my_overview').then(val => parseCarePlants(val, plantedOn).map(liveOverviewToTanePot)),
      server.rpc('reward_workspace').then(parseRewardWorkspace),
      server.rpc('energy_workspace').then(parseEnergyWorkspace),
    ]).then(([ov, rw, en]) => {
      if (!live) return
      if (ov.status === 'fulfilled') setLivePots(ov.value)
      else {
        setLivePots(previous => previous ?? [])
        setNotice('Data pot belum dapat dimuat. Coba segarkan Hari ini.')
      }
      const reward = rw.status === 'fulfilled' ? rw.value : null
      const energy = en.status === 'fulfilled' ? en.value : null
      const balance: RewardBalance | null = reward ? {
        confirmed: reward.balance.confirmed_points,
        reserved: reward.balance.reserved_points,
        available: reward.balance.available_points,
        active: true,
      } : null
      const todayDate = new Date(); todayDate.setHours(0, 0, 0, 0)
      const summary: EnergySummary | null = (reward || energy) ? {
        days: Array.from({ length: 7 }, (_, i) => {
          const d = new Date(todayDate.getTime() - (6 - i) * 86_400_000)
          const key = d.toISOString().slice(0, 10)
          const rows = (energy?.windows ?? []).filter(w => w.start_at.slice(0, 10) === key)
          return {
            date: d,
            windows: rows.length,
            solarWh: rows.reduce((s, r) => s + r.solar_harvest_wh, 0),
            loadWh: rows.reduce((s, r) => s + r.load_wh, 0),
            creditedPoints: rows.reduce((s, r) => s + r.credited_points, 0),
          }
        }),
        policy: reward?.policy ? {
          version: reward.policy.version,
          whPerSinar: reward.policy.wh_per_point,
          era: reward.policy.effective_wh_per_point && reward.policy.effective_wh_per_point > reward.policy.wh_per_point
            ? Math.round(Math.log2(reward.policy.effective_wh_per_point / reward.policy.wh_per_point)) : 0,
          effectiveWh: reward.policy.effective_wh_per_point ?? reward.policy.wh_per_point,
          remainderWh: 0,
          dailyCap: reward.policy.daily_point_cap,
          halvingDays: reward.policy.halving_days ?? null,
          nextHalvingAt: reward.policy.next_halving_at ? Date.parse(reward.policy.next_halving_at) : null,
        } : null,
      } : null
      setLiveWallet({ balance, summary })
    }).finally(() => { if (live) setLiveRefreshing(false) })
    return () => { live = false }
  }, [server, plantedOn, liveRefreshTick])

  useEffect(() => {
    if (!server) return
    let live = true
    server.rpc('my_garden').then(answer => {
      if (!live) return
      gardenFromServer(answer, emptyGarden())
      setGardenReady(true)
      const cached = readGarden(browserStorage(), gardenScope).book
      if (cached.sites.some(site => /^s\d+$/.test(site.id)) && keepDeviceCopy(browserStorage(), gardenScope, cached))
        setNotice('Pot lama yang hanya ada di perangkat ini belum dipindahkan ke akun. Salinannya disimpan; yang tampil sekarang kebun akun Anda.')
      setGardenState(old => {
        if (old.scope !== gardenScope) return old
        const nextBook = gardenFromServer(answer, old.book)
        saveGarden(browserStorage(), old.scope, nextBook)
        return { scope: old.scope, book: nextBook }
      })
    }).catch(() => { if (live) setNotice('Kebun akun belum bisa dimuat. Yang tampil adalah salinan terakhir di perangkat ini.') })
    return () => { live = false }
  }, [server, gardenScope])

  async function pullGarden(rpc: GardenRpc) {
    const answer = await rpc('my_garden'), next = gardenFromServer(answer, garden)
    setGarden(old => gardenFromServer(answer, old))
    return next
  }

  const [gardenDialog, setGardenDialog] = useState<'add' | 'switch' | null>(null)
  const today = () => new Date().toLocaleDateString('en-CA')
  const selectedSlot = garden.slots.find(slot => slot.id === switchSlotId)
  const sessionOfSlot = useCallback((slot: Slot) => sessions.find(s => s.id === slot.sessionId), [sessions])

  /* Custom user slots (in guest mode) merged ahead of the 10 practice pots */
  const basePots = useMemo<TanePot[]>(() => {
    if (realCare) return livePots ?? []
    const customSlots = garden.slots
      .map(slot => gardenSlotToTanePot(slot, garden.sites.find(s => s.id === slot.siteId)?.name ?? null, sessionOfSlot(slot)))
      .filter((p): p is TanePot => p !== null)
    return [...customSlots, ...practicePots]
  }, [realCare, livePots, garden.slots, garden.sites, sessionOfSlot, practicePots])

  const openSlots = useMemo(() => {
    return garden.slots
      .filter(s => !activeCycle(s))
      .map(s => ({ id: s.id, name: s.name, siteName: garden.sites.find(x => x.id === s.siteId)?.name ?? 'Kebun' }))
  }, [garden.slots, garden.sites])

  const historyLoads = useRef(new Map<string, { at: number; tick: number }>())
  const [deviceReadings, setDeviceReadings] = useState<Record<string, TaneReading[]>>({})
  const [devices,setDevices]=useState<UnitOverview[]>([])
  const [deviceError,setDeviceError]=useState(false)
  useEffect(()=>{
    if(!server || (page!=='profile' && page!=='plant'))return
    let live=true
    server.rpc('my_unit_overview').then(parseOverview).then(rows=>{
      if(live){setDevices(rows);setDeviceError(false)}
    }).catch(()=>{if(live)setDeviceError(true)})
    return ()=>{live=false}
  },[server,page,liveRefreshTick])
  const [journal, setJournal] = useState<TaneCareEntry[]>([])
  const [journalTick, setJournalTick] = useState(0)
  const [compareUnit, setCompareUnit] = useState<string | null>(null)
  const saving = useRef(false)
  const retry = useRef<{ key: string; requestId: string; observedAt: string } | null>(null)
  const [confirmedWater, setConfirmedWater] = useState<Record<string, number>>({})
  const careEntries = realCare ? journal : practiceCare
  const shownJournal = useMemo(() => {
    const units = basePots.map(p => p.unitId ?? p.id)
    if (realCare) return gardenJournal(journal, units)
    const now = Date.now()
    const today = new Date(now).toDateString()
    const examples = practiceCare.some(e => new Date(e.observedAt).toDateString() !== today)
      ? [] : basePots.filter(p => p.demo && p.id.startsWith('case-')).flatMap(p => exampleYear(p.id, now))
    return gardenJournal(practiceCare, units, examples)
  }, [realCare, journal, practiceCare, basePots])
  const measuredPots = useMemo(() => basePots.map(pot => {
    const device=devices.find(d=>d.unit_id===pot.unitId)
    if(device?.battery)pot={...pot,batteryVolts:device.battery.voltage}
    const rows = !pot.demo && pot.unitId ? deviceReadings[pot.unitId] : null
    if (!rows) return pot
    const valid = rows.filter(r => r.synced && r.quality === 'ok').reverse()
    const latest = valid.find(r => r.sensor === 'moisture')
    return { ...pot, temperature: valid.find(r => r.sensor === 'temperature')?.value ?? null,
      ph: valid.find(r => r.sensor === 'ph')?.value ?? null,
      measuredAt: latest && latest.value === pot.moisture ? latest.at : null }
  }), [basePots, deviceReadings, devices])

  const focus = pickFocusPot(measuredPots)
  const selected = measuredPots.find(p => p.id === selectedPotId) ?? focus ?? measuredPots[0] ?? null
  const withWeather = usePotWeather(gardenReady ? server : null, garden, selected, focus, liveRefreshTick)
  const activePots = measuredPots.map(withWeather)
  const waitingIds = useMemo(
    () => awaitingWaterReading(measuredPots, careEntries, confirmedWater),
    [careEntries, confirmedWater, measuredPots],
  )
  const activePot = activePots.find(p => p.id === selected?.id) ?? null

  const unit = realCare ? activePot?.unitId : null
  const otherUnits = page==='activity' && realCare
    ? JSON.stringify([...new Set(basePots.flatMap(p=>p.unitId && p.unitId!==unit?[p.unitId]:[]))]) : '[]'
  const [journalCoverage,setJournalCoverage]=useState<string[]>([])
  useEffect(()=>{
    if(!server || otherUnits==='[]')return
    let live=true
    const ids:string[]=JSON.parse(otherUnits)
    // Limit parallel journal requests on larger gardens.
    async function collect(){
      while(live && ids.length){
        const id=ids.shift()!
        try{
          const entries=await readJournal(server!,id)
          if(!live)return
          setJournal(prev=>[...prev.filter(e=>e.unitId!==id),...entries])
          setJournalCoverage(prev=>prev.includes(id)?prev:[...prev,id])
        }catch{if(live)setJournalCoverage(prev=>prev.filter(v=>v!==id))}
      }
    }
    void Promise.all([collect(),collect()])
    return ()=>{live=false}
  },[server,otherUnits,liveRefreshTick])
  const focusUnit = realCare ? pickFocusPot(basePots)?.unitId : null
  useEffect(() => {
    if (!server || !unit) return
    let live = true
    readJournal(server, unit).then(entries => {
      if (!live) return
      setJournalCoverage(prev=>prev.includes(unit)?prev:[...prev,unit])
      setJournal(prev => [...prev.filter(e => e.unitId !== unit), ...entries])
    }).catch(() => {
      if (!live) return
      setJournalCoverage(prev => prev.filter(id => id !== unit))
      setNotice('Jurnal belum dapat dimuat. Coba segarkan Hari ini.')
    })
    return () => { live = false }
  }, [server, unit, liveRefreshTick, journalTick])

  useEffect(() => {
    if (!server) return
    const controller = new AbortController()
    const { signal } = controller
    const timer = window.setTimeout(() => {
      for (const id of new Set([unit, focusUnit, compareUnit])) {
        if (!id) continue
        const last = historyLoads.current.get(id)
        if (last?.tick === liveRefreshTick && Date.now() - last.at < 60000) continue
        readWeek(server, id, signal).then(rows => {
          if (signal.aborted) return
          historyLoads.current.set(id, { at: Date.now(), tick: liveRefreshTick })
          setDeviceReadings(prev => ({ ...prev, [id]: rows }))
        }).catch(() => { if (!signal.aborted) setNotice('Riwayat sensor belum dapat dimuat. Coba segarkan Hari ini.') })
      }
    }, 150)
    return () => { clearTimeout(timer); controller.abort() }
  }, [server, unit, focusUnit, compareUnit, liveRefreshTick])

  const historyOf = useCallback((pot: TanePot): TaneReading[] => {
    if (!pot.demo) return deviceReadings[pot.unitId ?? ''] ?? []
    const base = pot.id.startsWith('case-') ? buildPracticeHistory(pot.id) : []
    const extra = extraReadings[pot.id] ?? []
    return extra.length ? [...base, ...extra] : base
  }, [extraReadings, deviceReadings])

  const handleLogCare = useCallback(async (pot: TanePot, kind: CareKind, amountMl: number | null, notes: string) => {
    const now = Date.now()
    if (realCare || !pot.demo) {
      if (!server || !pot.unitId || pot.demo) return 'Pasangkan unit sensor ke pot ini terlebih dahulu.'
      if (saving.current) return 'Catatan sebelumnya sedang disimpan.'
      const key = JSON.stringify([pot.unitId, kind, amountMl, notes.trim()])
      saving.current = true
      try {
        const attempt = retry.current?.key === key ? retry.current : { key, requestId: crypto.randomUUID(), observedAt: new Date(now).toISOString() }
        retry.current = attempt
        await server.rpc('append_my_care_journal', {
          p_unit_id: pot.unitId, p_request_id: attempt.requestId, p_kind: kind,
          p_observed_at: attempt.observedAt, p_amount_ml: kind === 'watering' ? amountMl : null, p_notes: notes.trim(),
        })
        if (kind === 'watering') {
          const unitId = pot.unitId
          setConfirmedWater(prev => ({ ...prev, [unitId]: Date.parse(attempt.observedAt) }))
        }
        retry.current = null
        setJournalTick(n => n + 1)
        setNotice(`Catatan perawatan tersimpan untuk ${pot.name}.`)
        return ''
      } catch { return 'Penyimpanan belum terkonfirmasi. Periksa koneksi lalu coba lagi.' }
      finally { saving.current = false }
    }
    const entry: TaneCareEntry = {
      id: `care-${now}-${Math.random().toString(36).slice(2, 6)}`,
      unitId: pot.unitId ?? pot.id,
      kind,
      observedAt: now,
      amountMl,
      notes,
    }
    setCareEntries(prev => [entry, ...prev])

    if (kind === 'watering' && pot.id.startsWith('case-')) {
      const prevPot = pot
      const ref = referenceFor(pot.speciesId)
      const nextMoisture = Math.min(90, Math.round((pot.moisture ?? 42) + Math.max(14, Math.min(28, (amountMl ?? 250) / 14))))
      const word = moistureWord(nextMoisture, ref)
      const updatedPot: TanePot = {
        ...pot,
        moisture: nextMoisture,
        measuredAt: now,
        attention: attentionOf(null, word, true),
        wet: word?.tone === 'wet',
        advice: { action: 'Kondisi terpantau', reason: `Siraman ${amountMl ?? 250} mL tercatat. Kelembapan media kembali nyaman.` },
      }
      setPracticePots(prev => prev.map(p => (p.id === pot.id ? updatedPot : p)))
      setExtraReadings(prev => ({
        ...prev,
        [pot.id]: [...(prev[pot.id] ?? []), { sensor: 'moisture', quality: 'ok', value: nextMoisture, at: now, synced: true }],
      }))
      if (undoTimerRef.current) clearTimeout(undoTimerRef.current)
      setPendingWaterUndo({ potId: pot.id, prevPot, entryId: entry.id, readingAt: now })
      undoTimerRef.current = window.setTimeout(() => setPendingWaterUndo(null), 5000)
      setNotice(`Siraman ${amountMl ?? 250} mL dicatat untuk ${pot.name}.`)
    } else {
      setNotice(`Catatan perawatan tersimpan untuk ${pot.name}.`)
    }
    return ''
  }, [server, realCare])

  const handleUndoWater = useCallback(() => {
    if (realCare || !pendingWaterUndo) return
    const { potId, prevPot, entryId, readingAt } = pendingWaterUndo
    if (undoTimerRef.current) clearTimeout(undoTimerRef.current)
    setPendingWaterUndo(null)
    setCareEntries(prev => prev.filter(e => e.id !== entryId))
    setPracticePots(prev => prev.map(p => (p.id === potId ? prevPot : p)))
    setExtraReadings(prev => ({
      ...prev,
      [potId]: (prev[potId] ?? []).filter(r => r.at !== readingAt),
    }))
    setNotice('Catatan siraman dibatalkan.')
  }, [pendingWaterUndo, realCare])

  function handleRenamePot(pot: TanePot, nextName: string) {
    if (!pot.demo || realCare) return
    if (pot.slotId) {
      setGarden(old => ({ ...old, slots: old.slots.map(slot => slot.id !== pot.slotId ? slot : {
        ...slot, cycles: slot.cycles.map(c => c.endedOn ? c : { ...c, nickname: nextName }),
      }) }))
    } else setPracticePots(prev => prev.map(p => p.id === pot.id ? { ...p, name: nextName } : p))
    setNotice(`Nama pot diubah menjadi ${nextName}.`)
  }

  async function createFromWizard(input: WizardInput) {
    const { placement, location: loc, plantedOn: pOn } = input
    if (gardenRpc) {
      setGardenDialog(null); setNotice('Menyimpan ke akun…')
      const zones = input.kind === 'pot' ? [{ name: input.name, plant: { ...input.plant, plantedOn: pOn } }] : input.zones.map(zone => ({ name: zone.name, plant: { speciesId: zone.speciesId, plantedOn: pOn } }))
      const failure = await addSiteOnServer(gardenRpc, { kind: input.kind, name: input.name, placement, location: loc, zones }).then(() => '', gardenErrorText)
      try {
        await pullGarden(gardenRpc)
        setLiveRefreshTick(n => n + 1)
      } catch (err) { setNotice(failure || gardenErrorText(err)); return }
      setNotice(failure || `${input.name} ditambahkan ke akun Anda.`)
      return
    }
    if (realCare) { setNotice('Tunggu sampai akun siap.'); return }
    const next = input.kind === 'pot'
      ? addPersonalPot(garden, { name: input.name, placement, location: loc, plant: { speciesId: input.plant.speciesId, plantedOn: pOn, nickname: input.plant.nickname } })
      : addGarden(garden, { name: input.name, placement, location: loc, zones: input.zones.map(zone => ({ name: zone.name, plant: { speciesId: zone.speciesId, plantedOn: pOn } })) })
    const createdSlots = next.slots.filter(s => !garden.slots.some(old => old.id === s.id))
    setGarden(() => next)
    if (createdSlots[0]) setSelectedPotId(`slot-${createdSlots[0].id}`)
    setGardenDialog(null)
    setNotice(`${input.name} ditambahkan ke Hari ini.`)
  }
  async function switchSlotPlant(change: { speciesId: number; outcome: Outcome; nickname?: string }) {
    if (!selectedSlot) return
    const { id, name } = selectedSlot
    try {
      if (gardenRpc) {
        if (activeCycle(selectedSlot)) {
          const answer = await switchOnServer(gardenRpc, id, change, today())
          if (answer.unchanged === true) { setNotice('Tanaman ini sudah ditanam hari ini.'); return }
        } else {
          await gardenRpc('plant_in_my_slot', {
            p_request_id: crypto.randomUUID(), p_slot_id: id, p_species_id: change.speciesId,
            p_planted_on: today(), p_nickname: change.nickname ?? null,
          })
        }
        await pullGarden(gardenRpc)
        setLiveRefreshTick(n => n + 1)
      } else if (!realCare) {
        const next = switchPlant(garden, id, change.speciesId, today(), change.outcome, change.nickname)
        if (next === garden) { setNotice('Tanaman ini sudah ditanam hari ini.'); return }
        setGarden(() => ({ ...next, slots: next.slots.map(slot => slot.id === id ? { ...slot, sessionId: null } : slot) }))
        setSelectedPotId(`slot-${id}`)
      } else { setNotice('Tunggu sampai akun siap.'); return }
      setGardenDialog(null)
      setNotice(`Tanaman di ${name} sudah diperbarui.`)
    } catch (err) { setNotice(gardenErrorText(err)) }
  }

  const previousPage = useRef<typeof page | null>(null)
  const tabScroll = useRef(new Map<string, number>())

  useEffect(() => {
    const restore = history.scrollRestoration
    history.scrollRestoration = 'manual'
    const navigate = () => {
      const next = pageFromHash()
      const from = previousPage.current
      if (from && from !== next && !TAB_OF[from]) tabScroll.current.set(from, window.scrollY)
      const nextHash = location.hash
      // Keep the current screen visible while a lazy product module loads.
      const swap = () => { setPage(next); setHash(nextHash) }
      if (next === 'ecosystem') startTransition(swap)
      else if (next !== from) { setNavPage(next); crossFade(swap) }
      else swap()
    }
    window.addEventListener('hashchange', navigate)
    return () => {
      history.scrollRestoration = restore
      window.removeEventListener('hashchange', navigate)
    }
  }, [])

  useEffect(() => {
    document.title = `${currentPage.title} · Tane`
    return () => { document.title = 'Tane — Asisten Perawatan Tanaman' }
  }, [currentPage.title])

  useLayoutEffect(() => {
    if (previousPage.current === page) return
    previousPage.current = page
    document.getElementById('main')?.focus({ preventScroll: true })
    window.scrollTo({ top: tabScroll.current.get(page) ?? 0, behavior: 'instant' })
  }, [page])

  useEffect(() => { if (notice) { const timer = setTimeout(() => setNotice(''), 5500); return () => clearTimeout(timer) } }, [notice])
  // The toast keeps its last words while it dissolves (an empty box fading out would blink), and arrives with a soft rise.
  const [toastText, setToastText] = useState('')
  if (notice && notice !== toastText) setToastText(notice)
  useEffect(() => { if (notice) playGlide(587, 784, 160, 0.022) }, [notice])

  const { signedIn, notice: accountNotice, setNotice: clearAccountNotice } = account
  useEffect(() => {
    if (!signedIn || !accountNotice) return
    setNotice(accountNotice.text)
    clearAccountNotice(null)
  }, [signedIn, accountNotice, clearAccountNotice])

  const lead = currentPage.lead

  /* Entry gates (Loading / Welcome-Auth / DeletionPending / Introduction / PotSetup) */
  const view = entryView({ configured: productAccountConfigured, ready: account.ready, signedIn: account.signedIn, guest: guest && !signInRequired, hash, mfaPending: account.mfaPending, returning })
  if (view === 'loading') return <Loading />
  if (view === 'gate') return <AccountGate onGuest={signInRequired ? undefined : () => void behindCurtain(() => {
    try { localStorage.setItem(GUEST_KEY, '1') } catch { /* storage blocked */ }
    setGuest(true)
    if (!location.hash || location.hash === '#masuk') location.hash = '#statistik'
  })} />
  if (account.signedIn && account.deletion) return <DeletionPending />

  if (page === 'intro') {
    return (
      <Introduction
        initialName={account.identity?.name ?? ''}
        onFinish={savedName => {
          if (savedName && account.signedIn && account.client && savedName !== account.identity?.name) {
            void account.client.updateDisplayName(savedName).then(() => account.refresh()).catch(() => undefined)
          }
          location.hash = '#statistik'
        }}
      />
    )
  }

  // A pot created on mobile already exists in my_overview even without the web setup preference.
  if (account.signedIn && account.identity && !account.identity.pot && !livePots?.length && page !== 'alerts' && page !== 'ecosystem') {
    if (server && livePots === null) return <Loading />
    return <PotSetup onSaved={pot => {
      const plant = { speciesId: curated(pot.crop).speciesId, plantedOn: today() }
      if (gardenRpc) void addSiteOnServer(gardenRpc, { kind: 'pot', name: pot.name, placement: 'outdoor', zones: [{ name: pot.name, plant }] })
          .then(() => pullGarden(gardenRpc)).then(() => setLiveRefreshTick(n => n + 1))
          .catch(err => setNotice(gardenErrorText(err)))
      if (pot.device) location.hash = '#ekosistem'
      else if (!location.hash || location.hash === '#masuk') location.hash = '#statistik'
    }} />
  }

  // On the pot page the hash stays the same, so the pot itself dissolves into the next one.
  const openPot = (pot: TanePot) => {
    if (page === 'plant') { crossFade(() => setSelectedPotId(pot.id)); return }
    setSelectedPotId(pot.id)
    location.hash = '#tanaman'
  }
  const selectPot = (pot: TanePot) => crossFade(() => setSelectedPotId(pot.id))
  // W: log watering for the open pot, or for the pot that needs water most when no pot is open.
  const waterShortcut = () => {
    const pot = page === 'plant' && activePot ? activePot : activePots.find(p => p.attention === 'needs_water' && !waitingIds.has(p.id)) ?? activePot ?? activePots[0]
    if (!pot) return
    openPot(pot)
    setWaterRequest(true)
  }
  const stepPot = (by: number) => {
    if (!activePots.length) return
    const at = activePots.findIndex(p => p.id === activePot?.id)
    openPot(activePots[(at + by + activePots.length) % activePots.length])
  }
  const commands: Command[] = [
    ...potCommands(activePots, openPot).map((command, i) => ({
      ...command, hint: sensorSummary(activePots[i], waitingIds.has(activePots[i].id)),
    })),
    { id: 'go-today', group: 'Halaman', label: 'Hari ini', keys: '1', run: () => { location.hash = '#statistik' } },
    { id: 'go-activity', group: 'Halaman', label: 'Aktivitas', keys: '2', run: () => { location.hash = '#aktivitas' } },
    { id: 'go-wallet', group: 'Halaman', label: 'Dompet Sinar', keys: '3', run: () => { location.hash = '#dompet' } },
    { id: 'go-account', group: 'Halaman', label: 'Akun', keys: '4', run: () => { location.hash = '#profil' } },
    { id: 'water', group: 'Tindakan', label: 'Catat siram', hint: page === 'plant' && activePot ? activePot.name : 'pot yang paling perlu air', keys: 'W', run: waterShortcut },
    { id: 'next-pot', group: 'Tindakan', label: 'Pot berikutnya', keys: 'J', run: () => stepPot(1) },
    { id: 'prev-pot', group: 'Tindakan', label: 'Pot sebelumnya', keys: 'K', run: () => stepPot(-1) },
    { id: 'add-pot', group: 'Tindakan', label: 'Tambah pot', run: () => setAddSheetOpen(true) },
  ]
  shortcutRef.current = (e: KeyboardEvent) => {
    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') { e.preventDefault(); setPaletteOpen(o => !o); return }
    const target = e.target as HTMLElement | null
    if (e.ctrlKey || e.metaKey || e.altKey || e.repeat || target?.closest('input, textarea, select, [contenteditable="true"], [role="dialog"]')) return
    const go = ['#statistik', '#aktivitas', '#dompet', '#profil'][Number(e.key) - 1]
    if (go) location.hash = go
    else if (e.key === 'j' || e.key === 'J') stepPot(1)
    else if (e.key === 'k' || e.key === 'K') stepPot(-1)
    else if (e.key === 'w' || e.key === 'W') waterShortcut()
  }

  const navTabs: NavTab[] = [
    { id: 'statistics', hash: '#statistik', label: 'Hari ini', icon: Leaf },
    { id: 'activity', hash: '#aktivitas', label: 'Aktivitas', icon: Waveform },
    // Laptop only: Android reaches the wallet from the Sinar capsule on Hari ini; the wide rail has room to list it.
    ...(laptop ? [{ id: 'wallet', hash: '#dompet', label: 'Dompet', icon: Sun }] : []),
    { id: 'profile', hash: '#profil', label: 'Akun', icon: UserCircle },
  ]

  const taneSelfTitled = ['statistics', 'plant', 'activity', 'wallet', 'profile'].includes(page)

  return (
    <>
      <a className="skip-link" href="#main" onClick={e => { e.preventDefault(); document.getElementById('main')?.focus() }}>Lewati ke konten</a>
      <div className="app-shell">
        <NavCapsule tabs={navTabs} active={laptop && navPage === 'wallet' ? 'wallet' : TAB_OF[navPage] ?? navPage} onAdd={() => setAddSheetOpen(true)}
          pots={page === 'statistics' ? [] : activePots} waitingIds={waitingIds} openPotId={page === 'plant' ? activePot?.id ?? null : null}
          onOpenPot={openPot} onSearch={() => setPaletteOpen(true)}>
          {page !== 'delete' && <FloatingNagi pot={activePot} onAsk={() => setAskSheet({ open: true, speaker: 'nagi', question: null })} />}
        </NavCapsule>
        <CommandPalette open={paletteOpen} onOpenChange={setPaletteOpen} commands={commands} />

        <div className="app-content">
          <main id="main" tabIndex={-1} className={`app-main page-${page}`}>
            <Suspense fallback={<div className="page-loading" aria-busy="true">Memuat…</div>}>
              {!taneSelfTitled && <h1 className="page-heading">{currentPage.title}</h1>}
              {lead && <p className="page-sub">{lead}</p>}

              {/* 1. Hari ini (#statistik) */}
              {page === 'statistics' && (
                <TodayScreen
                  selected={selectedPotId}
                  setSelected={setSelectedPotId}
                  waitingIds={waitingIds}
                  careEntries={careEntries}
                  pots={activePots}
                  historyOf={historyOf}
                  displayName={account.identity?.name ?? ''}
                  demo={!account.signedIn}
                  signedIn={account.signedIn}
                  refreshing={liveRefreshing}
                  walletBalance={liveWallet.balance}
                  walletSummary={liveWallet.summary}
                  openSlots={openSlots}
                  pendingWaterPotId={pendingWaterUndo?.potId ?? null}
                  onRefresh={account.signedIn ? () => setLiveRefreshTick(n => n + 1) : undefined}
                  onOpenPot={openPot}
                  onQuickWater={pot => void handleLogCare(pot, 'watering', 250, 'Siram cepat dari Hari ini').then(error => { if (error) setNotice(error) })}
                  onUndoWater={handleUndoWater}
                  onOpenWallet={() => { location.hash = '#dompet' }}
                  onAddPot={() => setGardenDialog('add')}
                  onOpenSlot={slotId => { setSwitchSlotId(slotId); setGardenDialog('switch') }}
                />
              )}

              {/* 2. Detail Pot (#tanaman) */}
              {page === 'plant' && activePot && (
                <PlantDetailScreen
                  awaitingReading={waitingIds.has(activePot.id)}
                  pot={activePot}
                  allPots={activePots}
                  readings={historyOf(activePot)}
                  careEntries={careEntries.filter(e => e.unitId === (activePot.unitId ?? activePot.id))}
                  pendingUndoWater={pendingWaterUndo?.potId === activePot.id}
                  onBack={() => { location.hash = '#statistik' }}
                  onSelectPot={selectPot}
                  onRenamePot={handleRenamePot}
                  onLogWater={(pot, ml, note) => handleLogCare(pot, 'watering', ml, note)}
                  onUndoWater={handleUndoWater}
                  onSwitchPlant={activePot.slotId ? () => { setSwitchSlotId(activePot.slotId); setGardenDialog('switch') } : undefined}
                  onAskMascot={question => setAskSheet({ open: true, speaker: 'nagi', question: question ?? null })}
                  onOpenActivity={() => { location.hash = '#aktivitas' }}
                  openWater={waterRequest}
                  onWaterOpened={clearWaterRequest}
                />
              )}
              {page === 'plant' && !activePot && (
                <section className="tane-screen"><h1 className="tane-large-title">Tanaman</h1>
                  <p>{liveRefreshing ? 'Memuat pot…' : 'Belum ada pot yang bisa dibuka.'}</p>
                  <a href="#statistik">Kembali ke Hari ini</a>
                </section>
              )}

              {/* 3. Aktivitas (#aktivitas) */}
              {page === 'activity' && (
                <ActivityScreen
                  pots={activePots}
                  selectedPot={activePot}
                  onSelectPot={selectPot}
                  historyOf={historyOf}
                  careEntries={careEntries}
                  onLogCare={handleLogCare}
                  waitingIds={waitingIds}
                  partialRecap={realCare && basePots.some(p=>p.unitId && !journalCoverage.includes(p.unitId))}
                  recapEntries={shownJournal.entries}
                  recapIsExample={shownJournal.isExample}
                  onCompareUnit={setCompareUnit}
                  onAskRitsu={() => setAskSheet({ open: true, speaker: 'ritsu', question: null })}
                />
              )}

              {/* 4. Dompet Sinar (#dompet) */}
              {page === 'wallet' && (
                <SinarWalletScreen
                  client={server}
                  signedIn={account.signedIn}
                  onBack={() => { location.hash = '#statistik' }}
                />
              )}

              {/* 5. Akun (#profil) */}
              {page === 'profile' && (
                <AccountSettingsScreen
                  pots={activePots} devices={devices} deviceError={deviceError}
                  onOpenIntro={() => { location.hash = '#perkenalan' }}
                  onExitPractice={!account.signedIn ? () => {
                    try { localStorage.removeItem(GUEST_KEY) } catch { /* ignore */ }
                    setGuest(false)
                    location.hash = '#masuk'
                  } : undefined}
                />
              )}

              {page === 'ecosystem' && (realCare ? <LiveEcosystem /> : <PracticeEcosystem />)}
              {page === 'delete' && <DeleteAccount />}
              {page === 'alerts' && <AlertPreferences key={gardenScope} />}
            </Suspense>
            <footer className="page-footer">
              <span><i aria-hidden="true" />{account.signedIn ? 'Data akun dan perangkat Tane' : 'Mode latihan Tane · data contoh lokal'}</span>
              <a href="/privasi.html">Kebijakan privasi</a>
            </footer>
          </main>
        </div>
      </div>

      <AssistantSheet
        key={JSON.stringify([activePot?.id, activePot?.unitId, askSheet.speaker, askSheet.open])}
        server={server}
        open={askSheet.open}
        onOpenChange={open => setAskSheet(s => ({ ...s, open }))}
        speaker={askSheet.speaker}
        pot={activePot}
        initialQuestion={askSheet.question}
      />

      {/* '+' Tambah Sheet (matching Android GlassTabBar + button) */}
      <Dialog open={addSheetOpen} onOpenChange={setAddSheetOpen}>
        <DialogContent style={{ maxWidth: '25rem', borderRadius: '1.5rem' }}>
          <DialogTitle className="tane-title3">Tambah</DialogTitle>
          <DialogDescription className="tane-footnote">Pilih apa yang ingin Anda tambahkan ke kebun Tane.</DialogDescription>
          <div className="tane-group" style={{ marginTop: '0.65rem' }}>
            <button type="button" className="tane-cell" onClick={() => { setAddSheetOpen(false); setGardenDialog('add') }}>
              <span className="tane-glyph" style={{ background: 'var(--t-tint)' }}><Plant size={17} weight="bold" aria-hidden="true" /></span>
              <span className="tane-cell-body">
                <span className="tane-cell-title">Siapkan pot</span>
                <span className="tane-cell-sub">Tambah pot tunggal atau kebun multi-zona</span>
              </span>
              <CaretRight size={15} style={{ color: 'var(--t-tertiary)' }} aria-hidden="true" />
            </button>
            <button type="button" className="tane-cell" onClick={() => { setAddSheetOpen(false); location.hash = '#ekosistem' }}>
              <span className="tane-glyph" style={{ background: 'var(--t-sun)' }}><Package size={17} weight="bold" aria-hidden="true" /></span>
              <span className="tane-cell-body">
                <span className="tane-cell-title">Pasang perangkat</span>
                <span className="tane-cell-sub">Aktivasi QR sensor dan kelola produk</span>
              </span>
              <CaretRight size={15} style={{ color: 'var(--t-tertiary)' }} aria-hidden="true" />
            </button>
          </div>
        </DialogContent>
      </Dialog>

      <div className={`toast ${notice ? 'visible' : ''}`} role="status" aria-hidden={notice ? undefined : true}>{toastText}</div>
      <Dialog open={gardenDialog === 'add'} onOpenChange={open => { if (!open) setGardenDialog(null) }}><DialogContent showCloseButton={false}><SlotWizard today={today()} account={!!server} onCreate={createFromWizard} onClose={() => setGardenDialog(null)} /></DialogContent></Dialog>
      <Dialog open={gardenDialog === 'switch' && !!selectedSlot} onOpenChange={open => { if (!open) setGardenDialog(null) }}><DialogContent showCloseButton={false}>{selectedSlot && <SwitchPlantDialog slotName={selectedSlot.name} today={today()} onSwitch={switchSlotPlant} onClose={() => setGardenDialog(null)}
        current={(() => { const cycle = activeCycle(selectedSlot), sp = cycle && speciesByCode(cycle.speciesId); return cycle && sp ? { nickname: cycle.nickname, speciesName: sp.name, plantedOn: cycle.plantedOn } : null })()} />}</DialogContent></Dialog>
    </>
  )
}

// Scope caches, drafts and pending requests to a single signed-in owner.
function OwnerWorkspace() {
  const { signedIn, identity } = useAccount()
  return <TaneWorkspace key={signedIn ? `account:${identity?.email}` : 'guest'} />
}

export default function App() {
  const still = useReducedMotion()
  return <MotionConfig reducedMotion={still ? 'always' : 'user'}><AccountProvider><OwnerWorkspace /></AccountProvider></MotionConfig>
}
