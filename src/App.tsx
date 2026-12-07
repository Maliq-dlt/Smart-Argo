import { lazy, Suspense, useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState, type CSSProperties } from 'react'
import { flushSync } from 'react-dom'
import { MotionConfig } from 'framer-motion'

import {
  ArrowCounterClockwise,
  ArrowUpRight,
  BookOpenText,
  Broadcast,
  CaretRight,
  ChartLine,
  Check,
  Clock,
  DownloadSimple,
  Drop,
  Flask,
  FolderSimple,
  GitDiff,
  Leaf,
  LinkSimple,
  Package,
  Pause,
  Plant,
  Play,
  Printer,
  Pulse,
  Question,
  ShieldCheck,
  SlidersHorizontal,
  Sun,
  TerminalWindow,
  Trash,
  UploadSimple,
  UserCircle,
  Warning,
  Waveform,
  X,
} from '@phosphor-icons/react'
import { addSample, evaluate, parseCase, phaseAt, type PotCase, type Profile } from './lib/agronomyEngine'
import scenarios from './lib/scenarios.json'
import ThemeToggle from './components/ThemeToggle'
import SegmentedControl from './components/ui/segmented-control'
import { Dialog, DialogContent, DialogTitle, DialogDescription } from './components/ui/dialog'
import { Popover, PopoverTrigger, PopoverContent, PopoverClose } from './components/ui/popover'
import { Sheet, SheetTrigger, SheetContent, SheetTitle, SheetDescription, SheetClose } from './components/ui/sheet'
import { SelectField } from './components/ui/select'
import PlantPotVisualizer, { type CareEffect } from './components/PlantPotVisualizer'
import type { SceneReadings } from './components/PlantScene'
import { readSimWeather } from './lib/weatherStore'
import SlotPicker from './components/garden/SlotPicker'
import SlotWizard, { type WizardInput } from './components/garden/SlotWizard'
import SwitchPlantDialog from './components/garden/SwitchPlantDialog'
import { features } from './lib/appMode'
import { activeCycle, addGarden, addPersonalPot, bindSession, demoGarden, emptyGarden, gardenFromServer, switchPlant, type GardenBook, type Outcome, type Slot } from './lib/garden'
import { addSiteOnServer, gardenErrorText, switchOnServer, type GardenRpc } from './lib/gardenServer'
import { createSlotSession, loadScenario, loadSpeciesScenario } from './lib/gardenSessions'
import { browserStorage, keepDeviceCopy, readGarden, saveGarden } from './lib/gardenStore'
import PlantMood from './components/PlantMood'
import SessionReport from './components/SessionReport'
import SensorControls from './components/SensorControls'
import TerminalSimulator from './components/TerminalSimulator'
import SessionComparison from './components/SessionPanel'
import { CURATED_IDS, curated, isCuratedId, plantTag, speciesByCode, speciesById, speciesOfCrop } from './lib/species'
import './components/dashboard/dashboard.css'
import './components/garden/garden.css'
import './components/tane/tane.css'
import { appendSession, createSession, exportSession as encodeSession, importSession as decodeSession, readBook, saveBook, sessionTime, STORAGE_KEY, type Session, type SessionBook, type LogEntry } from './lib/sessionStore'
import ProfileEditor from './components/ProfileEditor'
import ClockSettings from './components/ClockSettings'
import DevicePanel from './components/DevicePanel'
import ChainProofDialog from './components/ChainProofDialog'
import { settledMood } from './lib/mascot'
import DeleteAccount, { AFTER_SIGN_IN, DeletionPending } from './components/DeleteAccount'
import AccountProvider from './components/AccountProvider'
import { useAccount } from './components/accountContext'
import AccountGate from './components/AccountGate'
import { behindCurtain } from './lib/curtainSignal'
import PotSetup from './components/PotSetup'
import AccountMenu from './components/AccountMenu'
import { entryView } from './lib/siteRoute'
import { oauthReturn, productAccountConfigured, signInRequired } from './lib/productAccountClient'
import { deviceStatuses, type DeviceSnapshot } from './lib/telemetry'
import SimulationControls from './components/SimulationControls'
import SimulationOverview from './components/SimulationOverview'
import NavCapsule, { type NavTab } from './components/shell/NavCapsule'
import AlertPreferences from './components/AlertPreferences'
import { parseCarePlants, type OverviewPlant } from './lib/overview'
import { parseRewardWorkspace } from './lib/productRewardClient'
import { parseEnergyWorkspace } from './lib/productEnergyClient'
import { createJourney, simulationOf, advanceSimulation, plantSeed, waterSimulation, canUndoWater, undoWaterSimulation, recordFertilizer, feedingDue, shouldPause, simulationStopped, simulationStopReason, sampleIntervalMs, logEvent, type SimulationState } from './lib/simulation'
import { applyAppearance, readAppearance } from './lib/appearance'
import {
  attentionOf,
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
import BrandMark from './components/tane/BrandMark'
import FloatingNagi from './components/tane/FloatingNagi'
import AssistantSheet from './components/tane/AssistantSheet'

// Ecosystem lazy chunk (loaded once on idle so page switch never blinks "Memuat…").
const chunks: { ecosystem?: typeof import('./components/MiroEcosystemWorkspace').default } = {}
const loadEcosystem = () => (features.playground ? import('./components/MiroEcosystemWorkspace') : import('./components/LiveEcosystem')).then(m => { chunks.ecosystem = m.default; return m })
const LazyEcosystem = lazy(loadEcosystem)
const chunkMissing = (page: string) => page === 'ecosystem' && !chunks.ecosystem ? loadEcosystem : null
if (typeof window !== 'undefined') (window.requestIdleCallback ?? ((run: () => void) => setTimeout(run, 2000)))(() => { void loadEcosystem() })

const pages = [
  { id: 'statistics', hash: '#statistik', label: 'Hari ini', title: 'Hari ini', lead: '', icon: Leaf },
  { id: 'plant', hash: '#tanaman', label: 'Tanaman', title: 'Tanaman', lead: '', icon: Leaf, hidden: true },
  { id: 'activity', hash: '#aktivitas', label: 'Aktivitas', title: 'Aktivitas', lead: '', icon: Waveform },
  { id: 'wallet', hash: '#dompet', label: 'Dompet Sinar', title: 'Dompet Sinar', lead: '', icon: Sun, hidden: true },
  { id: 'intro', hash: '#perkenalan', label: 'Perkenalan', title: 'Perkenalan', lead: '', icon: Play, hidden: true },
  { id: 'simulation', hash: '#simulasi', label: 'Ruang tanam', title: 'Ruang tanam', lead: '', icon: Plant },
  { id: 'comparison', hash: '#bandingkan', label: 'Bandingkan sesi', title: 'Bandingkan sesi', lead: 'Dua riwayat, satu sudut pandang.', icon: GitDiff, hidden: true },
  { id: 'devices', hash: '#perangkat', label: 'Status perangkat', title: 'Status perangkat', lead: 'Periksa paket sensor dari berkas.', icon: Broadcast, hidden: true },
  { id: 'ecosystem', hash: '#ekosistem', label: 'Ekosistem', title: 'Ekosistem Produk', lead: 'Akun, aktivasi, energi, Sinar, dan kurasi profil.', icon: ShieldCheck, hidden: true },
  { id: 'terminal', hash: '#terminal', label: 'Terminal', title: 'Terminal', lead: 'Kejadian, data, dan alasan setiap keputusan.', icon: TerminalWindow, hidden: true },
  { id: 'profile', hash: '#profil', label: 'Akun', title: 'Akun', lead: '', icon: UserCircle },
  { id: 'alerts', hash: '#pengaturan-peringatan', label: 'Peringatan', title: 'Pengaturan peringatan', lead: 'Email peringatan perangkat dan tanaman Anda.', icon: Warning, hidden: true },
  { id: 'delete', hash: '#hapus-akun', label: 'Hapus akun', title: 'Hapus akun', lead: 'Akun nonaktif sekarang, data dihapus 14 hari kemudian.', icon: Trash, hidden: true },
] as const

const TAB_OF: Partial<Record<string, string>> = {
  plant: 'statistics',
  wallet: 'profile',
  comparison: 'simulation',
  terminal: 'simulation',
  devices: 'simulation',
  ecosystem: 'profile',
  delete: 'profile',
  alerts: 'profile',
}
const GUEST_KEY = 'smart-agro.guest'
const CARE_KEY = 'tane.web.care'

const pageFromHash = () => {
  const found = pages.find(p => p.hash === location.hash)?.id
  if (!found) return 'statistics'
  if (!features.playground && ['simulation', 'devices', 'terminal', 'comparison'].includes(found)) return 'statistics'
  return found
}
const one = (value: number) => value.toLocaleString('id-ID', { minimumFractionDigits: 1, maximumFractionDigits: 1 })

function restoreSessions() {
  const initial = createJourney(loadScenario(0).data)
  const fallback: SessionBook = { version: 1, activeId: initial.id, sessions: [initial] }
  try {
    const saved = readBook(window.localStorage)
    return { book: saved.book ?? fallback, raw: saved.raw, error: '', restored: saved.book !== null }
  } catch {
    return { book: fallback, raw: null, error: 'Simpanan lokal tidak dapat dibaca. Data lama tidak ditimpa; gunakan ekspor untuk mencadangkan eksplorasi ini.', restored: false }
  }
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
  const ref = sp.tier === 'kurasi' ? referenceFor(sp.speciesId) : null
  const word = moistureWord(p.moisture, ref)
  const att = attentionOf(p.status.tone === 'dry' ? 'needs_water' : p.status.tone === 'check' ? 'stale' : p.status.tone === 'learn' ? 'learning' : null, word, p.moisture !== null)
  return {
    id: p.id,
    name: p.name,
    crop: sp.name,
    speciesId: sp.speciesId,
    place: p.place,
    day: p.day,
    weather: 'cerah',
    outdoor: true,
    moisture: p.moisture,
    temperature: null,
    ph: null,
    measuredAt: Date.now(),
    batteryVolts: null,
    attention: att,
    wet: p.status.tone === 'wet' || word?.tone === 'wet',
    demo: false,
    scenarioTitle: null,
    advice: { action: p.status.word, reason: p.status.word },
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
  const moisture = last?.valid ? last.moisture : 56
  const temperature = last?.valid ? last.temp_c : 27.4
  const word = moistureWord(moisture, ref)
  const sm = linked ? simulationOf(linked) : null
  const day = sm ? (sm.mode === 'journey' ? Math.floor(sm.growthHours / 24) : linked!.day) : 1
  return {
    id: `slot-${slot.id}`,
    name: cycle.nickname,
    crop: sp?.name ?? 'Cabai',
    speciesId: sp?.speciesId ?? 1,
    place: siteName && siteName !== cycle.nickname ? siteName : null,
    day,
    weather: 'cerah',
    outdoor: true,
    moisture,
    temperature,
    ph: phVal ?? 6.4,
    measuredAt: Date.now(),
    batteryVolts: null,
    attention: attentionOf(null, word, true),
    wet: word?.tone === 'wet',
    demo: true,
    scenarioTitle: null,
    advice: evaluated ? { action: evaluated.action, reason: evaluated.reason } : null,
    unitId: `slot-${slot.id}`,
    slotId: slot.id,
    sessionId: linked?.id ?? null,
  }
}

const downloadJson = (value: unknown, filename: string) => {
  const url = URL.createObjectURL(new Blob([JSON.stringify(value, null, 2)], { type: 'application/json' }))
  const a = document.createElement('a'); a.href = url; a.download = filename; a.click()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}

function Simulator() {
  const MiroEcosystemWorkspace = chunks.ecosystem ?? LazyEcosystem
  const [boot] = useState(restoreSessions)
  const [book, setBook] = useState<SessionBook>(boot.book)
  const session = book.sessions.find(s => s.id === book.activeId)!
  const currentSession = useRef(session)
  useLayoutEffect(() => { currentSession.current = session }, [session])
  const { data, scenario, reading, day, speed, logs } = session
  const persistedRaw = useRef(boot.raw)
  const [saveState, setSaveState] = useState<{ book: SessionBook | null; error: string; time: number }>({ book: null, error: boot.error, time: 0 })
  const [playing, setPlaying] = useState(false), [running, setRunning] = useState(false)
  const [pauseNote, setPauseNote] = useState(boot.restored ? 'Sesi dipulihkan dalam keadaan dijeda. Tekan Lanjutkan waktu.' : '')
  const [page, setPage] = useState(pageFromHash)
  const [hash, setHash] = useState(() => location.hash)
  const account = useAccount()
  const [guest, setGuest] = useState(() => { try { return localStorage.getItem(GUEST_KEY) === '1' } catch { return false } })
  const [returning] = useState(() => oauthReturn(location.search) !== null || location.hash.includes('error='))

  /* Sync saved Otomatis / Terang / Gelap theme on boot & system preference change */
  useEffect(() => {
    applyAppearance(readAppearance(), false)
    if (typeof matchMedia !== 'function') return
    const mq = matchMedia('(prefers-color-scheme: dark)')
    const onSystem = () => { if (readAppearance() === 'auto') applyAppearance('auto', false) }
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
  const [careEffect, setCareEffect] = useState<CareEffect | null>(null)
  const [weather] = useState(readSimWeather)
  const gardenScope = account.signedIn && account.identity ? encodeURIComponent(account.identity.email.toLowerCase()) : 'guest'
  const [gardenState, setGardenState] = useState(() => ({ scope: gardenScope, book: readGarden(browserStorage(), gardenScope).book }))
  if (gardenState.scope !== gardenScope) setGardenState({ scope: gardenScope, book: readGarden(browserStorage(), gardenScope).book })
  const garden = gardenState.scope === gardenScope ? gardenState.book : emptyGarden()
  const plantedOn = useMemo(() => Object.fromEntries(garden.slots.map(s => [s.id, s.cycles.find(c => !c.endedOn)?.plantedOn])), [garden])
  const setGarden = (change: (old: GardenBook) => GardenBook) => setGardenState(old => { const next = change(old.book); saveGarden(browserStorage(), old.scope, next); return { scope: old.scope, book: next } })
  const server = account.signedIn && account.loaded && account.identity && !account.deletion ? account.client : null
  const realCare = account.signedIn || !features.playground
  const gardenRpc: GardenRpc | null = server && ((name, body) => server.rpc(name, body))

  /* ─── Tane 1:1 State (Practice 10 pots + Live overview + Care journal + Assistant) ─── */
  const [practicePots, setPracticePots] = useState<TanePot[]>(() => buildPracticePots())
  const [extraReadings, setExtraReadings] = useState<Record<string, TaneReading[]>>({})
  const [careEntries, setCareEntries] = useState<TaneCareEntry[]>(readStoredCare)
  const [selectedPotId, setSelectedPotId] = useState<string | null>(null)
  const [livePots, setLivePots] = useState<TanePot[] | null>(null)
  const [liveRefreshTick, setLiveRefreshTick] = useState(0)
  const [liveRefreshing, setLiveRefreshing] = useState(false)
  const [liveWallet, setLiveWallet] = useState<{ balance: RewardBalance | null; summary: EnergySummary | null }>({ balance: null, summary: null })
  const [askSheet, setAskSheet] = useState<{ open: boolean; speaker: Speaker; question?: string | null }>({ open: false, speaker: 'nagi', question: null })
  const [addSheetOpen, setAddSheetOpen] = useState(false)
  const [pendingWaterUndo, setPendingWaterUndo] = useState<{ potId: string; prevPot: TanePot; entryId: string; readingAt: number } | null>(null)
  const undoTimerRef = useRef<number | null>(null)

  useEffect(() => {
    try { localStorage.setItem(CARE_KEY, JSON.stringify(careEntries.slice(0, 200))) } catch { /* storage blocked */ }
  }, [careEntries])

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
  const slotOfSession = garden.slots.find(s => s.sessionId === session.id)
  const siteOfSession = slotOfSession && garden.sites.find(s => s.id === slotOfSession.siteId)
  const sessionOfSlot = useCallback((slot: Slot) => (slot.sessionId ? book.sessions.find(s => s.id === slot.sessionId) : undefined), [book.sessions])
  const plantLabel = (slot: Slot) => {
    const cycle = activeCycle(slot), sp = cycle && speciesByCode(cycle.speciesId)
    return !cycle ? 'Kosong' : sp ? `${cycle.nickname} · ${plantTag(sp, cycle.plantNo)}` : cycle.nickname
  }
  const describeSlot = (slot: Slot) => {
    const cycle = activeCycle(slot), linked = sessionOfSlot(slot)
    if (!cycle) return 'Kosong'
    const linkedSim = linked && simulationOf(linked)
    return `${plantLabel(slot)} · ${linked && linkedSim ? `Hari ke-${linkedSim.mode === 'journey' ? Math.floor(linkedSim.growthHours / 24) : linked.day}` : 'Belum dibuka'}`
  }

  /* Custom user slots (in guest mode) merged ahead of the 10 practice pots */
  const activePots = useMemo<TanePot[]>(() => {
    if (realCare && livePots !== null) return livePots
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

  const activePot = useMemo(
    () => activePots.find(p => p.id === selectedPotId) ?? pickFocusPot(activePots) ?? activePots[0] ?? null,
    [activePots, selectedPotId],
  )

  const historyOf = useCallback((pot: TanePot): TaneReading[] => {
    const base = pot.id.startsWith('case-') ? buildPracticeHistory(pot.id) : buildPracticeHistory('case-0')
    const extra = extraReadings[pot.id] ?? []
    return extra.length ? [...base, ...extra] : base
  }, [extraReadings])

  const handleLogCare = useCallback((pot: TanePot, kind: CareKind, amountMl: number | null, notes: string) => {
    const now = Date.now()
    const entry: TaneCareEntry = {
      id: `care-${now}-${Math.random().toString(36).slice(2, 6)}`,
      unitId: pot.unitId ?? pot.id,
      kind,
      observedAt: now,
      amountMl,
      notes,
    }
    setCareEntries(prev => [entry, ...prev])

    if (kind === 'watering') {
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
      if (pot.demo) {
        setPracticePots(prev => prev.map(p => (p.id === pot.id ? updatedPot : p)))
      } else {
        setLivePots(prev => (prev ? prev.map(p => (p.id === pot.id ? updatedPot : p)) : prev))
        if (server && pot.unitId) {
          void server.rpc('append_my_care_journal', {
            p_unit_id: pot.unitId,
            p_kind: 'watering',
            p_observed_at: new Date(now).toISOString(),
            p_amount_ml: amountMl ?? 250,
            p_notes: notes || null,
          }).catch(() => undefined)
        }
      }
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
  }, [server])

  const handleUndoWater = useCallback(() => {
    if (!pendingWaterUndo) return
    const { potId, prevPot, entryId, readingAt } = pendingWaterUndo
    if (undoTimerRef.current) clearTimeout(undoTimerRef.current)
    setPendingWaterUndo(null)
    setCareEntries(prev => prev.filter(e => e.id !== entryId))
    if (prevPot.demo) setPracticePots(prev => prev.map(p => (p.id === potId ? prevPot : p)))
    else setLivePots(prev => (prev ? prev.map(p => (p.id === potId ? prevPot : p)) : prev))
    setExtraReadings(prev => ({
      ...prev,
      [potId]: (prev[potId] ?? []).filter(r => r.at !== readingAt),
    }))
    setNotice('Catatan siraman dibatalkan.')
  }, [pendingWaterUndo])

  const handleRenamePot = useCallback((pot: TanePot, nextName: string) => {
    if (pot.demo) setPracticePots(prev => prev.map(p => (p.id === pot.id ? { ...p, name: nextName } : p)))
    else setLivePots(prev => (prev ? prev.map(p => (p.id === pot.id ? { ...p, name: nextName } : p)) : prev))
    setNotice(`Nama pot diubah menjadi ${nextName}.`)
  }, [])

  const handleSimulateNext = useCallback((pot: TanePot) => {
    const now = Date.now()
    const ref = referenceFor(pot.speciesId)
    const nextMoisture = Math.max(18, Math.round(((pot.moisture ?? 55) - 5.5) * 10) / 10)
    const nextTemp = Math.round((((pot.temperature ?? 27.5) + (Math.random() - 0.45) * 0.8) * 10)) / 10
    const word = moistureWord(nextMoisture, ref)
    const nextPot: TanePot = {
      ...pot,
      moisture: nextMoisture,
      temperature: nextTemp,
      measuredAt: now,
      attention: attentionOf(null, word, true),
      wet: word?.tone === 'wet',
      advice: word?.tone === 'dry'
        ? { action: 'Perlu disiram', reason: `Kelembapan turun ke ${Math.round(nextMoisture)}%, di bawah batas nyaman.` }
        : { action: 'Kondisi terpantau', reason: `Kelembapan ${Math.round(nextMoisture)}% dan suhu ${nextTemp.toFixed(1)} °C.` },
    }
    setPracticePots(prev => prev.map(p => (p.id === pot.id ? nextPot : p)))
    setExtraReadings(prev => ({
      ...prev,
      [pot.id]: [
        ...(prev[pot.id] ?? []),
        { sensor: 'moisture', quality: 'ok', value: nextMoisture, at: now, synced: true },
        { sensor: 'temperature', quality: 'ok', value: nextTemp, at: now, synced: true },
      ],
    }))
    setNotice(`Bacaan baru ${pot.name}: lembap ${Math.round(nextMoisture)}%.`)
  }, [])

  const sessionForCycle = (slot: Slot) => { const cycle = activeCycle(slot), sp = cycle && speciesByCode(cycle.speciesId); return cycle && sp ? createSlotSession(sp.id, slot.name, cycle.plantedOn, today()) : null }
  function launch(base: GardenBook, slots: Slot[]) {
    let bound = base
    const made: Session[] = []
    for (const slot of slots) { const fresh = sessionForCycle(slot); if (fresh) { made.push(fresh); bound = bindSession(bound, slot.id, fresh.id) } }
    setGarden(() => bound)
    if (!made.length) return
    setBook(old => made.reduce((all, fresh, i) => appendSession(all, fresh, i === 0), old))
    setCareEffect(null); setPlaying(false); setRunning(false); setPauseNote(''); setError('')
  }
  function openSlot(slotId: string) {
    const slot = garden.slots.find(s => s.id === slotId)
    if (!slot) return
    const linked = sessionOfSlot(slot)
    if (linked) { resume(linked.id); return }
    const fresh = sessionForCycle(slot)
    if (!fresh) { setNotice(`${slot.name} masih kosong. Pilih "Ganti tanaman" untuk menanam.`); return }
    openNew(fresh); setGarden(old => bindSession(old, slotId, fresh.id))
  }
  async function createFromWizard(input: WizardInput) {
    const { placement, location: loc, plantedOn: pOn } = input
    if (gardenRpc) {
      setGardenDialog(null); setNotice('Menyimpan ke akun…')
      const before = new Set(garden.slots.map(s => s.id))
      const zones = input.kind === 'pot' ? [{ name: input.name, plant: { ...input.plant, plantedOn: pOn } }] : input.zones.map(zone => ({ name: zone.name, plant: { speciesId: zone.speciesId, plantedOn: pOn } }))
      const failure = await addSiteOnServer(gardenRpc, { kind: input.kind, name: input.name, placement, location: loc, zones }).then(() => '', gardenErrorText)
      try {
        const next = await pullGarden(gardenRpc)
        launch(next, next.slots.filter(s => !before.has(s.id)))
        setLiveRefreshTick(n => n + 1)
      } catch (err) { setNotice(failure || gardenErrorText(err)); return }
      setNotice(failure || `${input.name} ditambahkan ke akun Anda.`)
      return
    }
    const next = input.kind === 'pot'
      ? addPersonalPot(garden, { name: input.name, placement, location: loc, plant: { speciesId: input.plant.speciesId, plantedOn: pOn, nickname: input.plant.nickname } })
      : addGarden(garden, { name: input.name, placement, location: loc, zones: input.zones.map(zone => ({ name: zone.name, plant: { speciesId: zone.speciesId, plantedOn: pOn } })) })
    const createdSlots = next.slots.filter(s => !garden.slots.some(old => old.id === s.id))
    launch(next, createdSlots)
    if (createdSlots[0]) setSelectedPotId(`slot-${createdSlots[0].id}`)
    setGardenDialog(null)
    setNotice(`${input.name} ditambahkan ke Hari ini.`)
  }
  async function switchSlotPlant(change: { speciesId: number; outcome: Outcome; nickname?: string }) {
    if (!slotOfSession) return
    if (gardenRpc) {
      const slotId = slotOfSession.id
      setGardenDialog(null)
      try {
        if ((await switchOnServer(gardenRpc, slotId, change, today())).unchanged === true) { setNotice('Tanaman itu sudah ditanam di sini hari ini.'); return }
        const next = await pullGarden(gardenRpc), slot = next.slots.find(s => s.id === slotId), cycle = slot && activeCycle(slot)
        if (!slot || !cycle) return
        launch(next, [slot])
        setLiveRefreshTick(n => n + 1)
        setNotice(`Siklus lama ${slot.name} ditutup. ${cycle.nickname} mulai dari hari 0.`)
      } catch (err) { setNotice(gardenErrorText(err)) }
      return
    }
    const stamp = today(), next = switchPlant(garden, slotOfSession.id, change.speciesId, stamp, change.outcome, change.nickname)
    setGardenDialog(null)
    if (next === garden) { setNotice('Tanaman itu sudah ditanam di sini hari ini.'); return }
    const slot = next.slots.find(s => s.id === slotOfSession.id)!, cycle = activeCycle(slot)!
    launch(next, [slot])
    setNotice(`Siklus lama ${slot.name} ditutup. ${cycle.nickname} mulai dari hari 0.`)
  }
  function loadDemo() {
    const demo = demoGarden(today())
    launch(demo, demo.slots)
    setNotice('Contoh dimuat: pot anggrek dan kebun dua zona.')
  }

  const careId = useRef(0)
  const showCareEffect = (kind: CareEffect['kind']) => setCareEffect({ kind, id: ++careId.current })
  useEffect(() => {
    if (!careEffect) return
    const timer = setTimeout(() => setCareEffect(null), 1800)
    return () => clearTimeout(timer)
  }, [careEffect])
  const previousPage = useRef<typeof page | null>(null)
  const sim = simulationOf(session), journey = sim.mode === 'journey'
  const developmentDay = journey ? Math.floor(sim.growthHours / 24) : session.day
  const [printSession, setPrintSession] = useState<Session | null>(null)
  useEffect(() => {
    const prepare = () => flushSync(() => {
      setPrintSession(currentSession.current); setRunning(false); setPlaying(false)
      setPauseNote('Waktu dijeda untuk ringkasan cetak.')
    })
    const finish = () => setPrintSession(null)
    window.addEventListener('beforeprint', prepare); window.addEventListener('afterprint', finish)
    return () => { window.removeEventListener('beforeprint', prepare); window.removeEventListener('afterprint', finish) }
  }, [])
  const [notice, setNotice] = useState('')
  const [error, setError] = useState(''), [profileVersion, setProfileVersion] = useState(0)
  const [modal, setModal] = useState<'profile' | 'guide' | 'proof' | null>(null)
  const [setupOpen, setSetupOpen] = useState(false)
  const pendingProfile = useRef(false), modalTrigger = useRef<HTMLElement | null>(null)
  const importFile = useRef<HTMLInputElement>(null)
  function openModal(name: NonNullable<typeof modal>, trigger = document.activeElement) {
    modalTrigger.current = trigger instanceof HTMLElement ? trigger : null
    setModal(name)
  }
  function restoreModalFocus(event: Event) {
    event.preventDefault()
    const target = modalTrigger.current?.isConnected && modalTrigger.current.getClientRects().length ? modalTrigger.current : document.getElementById('main')
    target?.focus({ preventScroll: true })
  }
  const result = evaluate(data), last = data.samples.at(-1)!
  const species = speciesOfCrop(data.profile.crop), maxDay = speciesById(species).maxDay
  const phase = phaseAt(day, species), phRow = [...data.samples].reverse().find(r => r.valid && r.ph !== null)
  const learning = speciesById(species).tier === 'belajar'
  const blocked = ['KALIBRASI_LOKAL', 'PULIHKAN_DATA', 'PERIKSA_SENSOR'].includes(result.decision)
  const calm = result.decision === 'AMATI'
  const previous = data.samples.length > 1 ? evaluate({ ...data, samples: data.samples.slice(0, -1), now_h: data.samples.at(-2)!.t_h, watering: data.watering && data.watering.t_h <= data.samples.at(-2)!.t_h ? data.watering : null }) : null
  const mood = settledMood(result.decision, previous?.decision ?? null)
  const playbackNote = running ? '' : simulationStopReason(session) || pauseNote
  function toggleRunning() { setPauseNote(running ? 'Dijeda oleh pengguna.' : ''); setRunning(!running) }

  /* Instant, blink-free page switches: keep ViewTransition ONLY for explicit shared-element morphs so tab switches
   * never freeze, bounce, or double-fade the sticky NavCapsule header. */
  useEffect(() => {
    const root = document.documentElement
    let current: ViewTransition | null = null, latest = 0
    const swap = () => { setPage(pageFromHash()); setHash(location.hash); setCareEffect(null) }
    const go = (kind: 'page' | 'morph') => {
      if (kind !== 'morph' || typeof document.startViewTransition !== 'function' || root.dataset.themeTransition !== undefined || root.dataset.themeFade !== undefined
        || matchMedia('(prefers-reduced-motion: reduce)').matches) { swap(); return }
      root.dataset.pageTransition = kind
      const transition = document.startViewTransition(() => flushSync(swap))
      current = transition
      transition.ready.catch(() => undefined)
      transition.finished.finally(() => { if (current === transition) { delete root.dataset.pageTransition; current = null } })
    }
    const navigate = () => {
      const ticket = ++latest, kind = root.dataset.morph === undefined ? 'page' : 'morph'
      delete root.dataset.morph
      const load = chunkMissing(pageFromHash())
      if (load) load().catch(() => undefined).finally(() => { if (ticket === latest) go(kind) })
      else go(kind)
    }
    window.addEventListener('hashchange', navigate)
    return () => { window.removeEventListener('hashchange', navigate); delete root.dataset.morph; delete root.dataset.pageTransition }
  }, [])

  useEffect(() => {
    document.title = `${currentPage.title} · Tane`
    return () => { document.title = 'Tane — Asisten Perawatan Tanaman' }
  }, [currentPage.title])

  useLayoutEffect(() => {
    if (previousPage.current === page) return
    previousPage.current = page
    document.getElementById('main')?.focus({ preventScroll: true })
    window.scrollTo({ top: 0, behavior: 'instant' })
  }, [page])

  useEffect(() => {
    const pause = () => { if (document.hidden) { setRunning(false); setPlaying(false); setPauseNote('Dijeda saat tab tidak aktif.') } }
    document.addEventListener('visibilitychange', pause)
    return () => document.removeEventListener('visibilitychange', pause)
  }, [])

  useEffect(() => {
    if (!running) return
    const timer = setInterval(() => {
      const prev = currentSession.current
      if (prev.id !== session.id) return
      try {
        let next = advanceSimulation(prev, 1)
        if (shouldPause(next, prev)) {
          const reason = simulationStopReason(next) || (feedingDue(next) && !feedingDue(prev) ? 'Jeda otomatis: pengingat jadwal pupuk tiba.' : `Jeda otomatis: ${evaluate(next.data).action}`)
          next = logEvent(next, reason, 'system'); setPauseNote(reason); setRunning(false)
        }
        setBook(old => ({ ...old, sessions: old.sessions.map(s => s === prev ? next : s) }))
      } catch (err) { setRunning(false); setError(err instanceof Error ? err.message : 'Simulasi gagal dilanjutkan.') }
    }, sampleIntervalMs(sim.rate))
    return () => clearInterval(timer)
  }, [running, session.id, sim.rate])

  const persist = useCallback(() => {
    if (boot.error) return
    try {
      persistedRaw.current = saveBook(window.localStorage, book, persistedRaw.current)
      setSaveState({ book, error: '', time: Date.now() })
    } catch (err) {
      const message = err instanceof Error && err.name !== 'QuotaExceededError' ? err.message : 'Penyimpanan penuh atau tidak tersedia.'
      setSaveState({ book: null, error: message, time: 0 })
    }
  }, [book, boot.error])
  useEffect(() => { persist() }, [persist])
  useEffect(() => {
    const hide = () => { if (document.visibilityState === 'hidden') persist() }
    window.addEventListener('pagehide', persist); document.addEventListener('visibilitychange', hide)
    return () => { window.removeEventListener('pagehide', persist); document.removeEventListener('visibilitychange', hide) }
  }, [persist])
  useEffect(() => {
    const changed = (e: StorageEvent) => {
      if ((e.key === STORAGE_KEY || e.key === null) && e.newValue !== persistedRaw.current)
        setSaveState({ book: null, error: 'Simpanan berubah di tab lain. Ekspor perubahan tab ini lalu muat ulang.', time: 0 })
    }
    window.addEventListener('storage', changed)
    return () => window.removeEventListener('storage', changed)
  }, [])
  useEffect(() => {
    if (!playing) return
    const timer = setInterval(() => setBook(old => ({ ...old, sessions: old.sessions.map(s => s.id === old.activeId ? { ...s, day: Math.min(maxDay, s.day + 1), updatedAt: Date.now() } : s) })), 650 / speed)
    return () => clearInterval(timer)
  }, [playing, speed, maxDay])
  useEffect(() => { if (day >= maxDay) setPlaying(false) }, [day, maxDay])
  useEffect(() => { if (notice) { const timer = setTimeout(() => setNotice(''), 5500); return () => clearTimeout(timer) } }, [notice])

  function edit(change: Partial<Session> | ((s: Session) => Session)) {
    setBook(old => ({ ...old, sessions: old.sessions.map(s => s.id === old.activeId ? { ...(typeof change === 'function' ? change(s) : { ...s, ...change }), updatedAt: Date.now() } : s) }))
  }
  const setDay = (value: number) => edit({ day: value })
  const setSpeed = (value: number) => edit({ speed: value })
  function commit(next: PotCase, message: string, kind: LogEntry['kind'] = 'action') {
    const checked = parseCase(next), output = evaluate(checked)
    edit(s => ({ ...s, data: checked, scenario: 'custom', freshPh: kind === 'data' ? false : s.freshPh,
      simulation: s.simulation && checked.now_h !== s.data.now_h ? { ...s.simulation, waterUndo: undefined } : s.simulation,
      logs: [...s.logs, { id: (s.logs.at(-1)?.id ?? 0) + 1, time: sessionTime(next.now_h), kind, message },
        { id: (s.logs.at(-1)?.id ?? 0) + 2, time: sessionTime(next.now_h), kind: 'rule' as const, message: output.decision }].slice(-500) }))
    setError('')
  }
  function openNew(next: Session) {
    setBook(old => appendSession(old, next)); setCareEffect(null); setPlaying(false); setRunning(false); setPauseNote(''); setError('')
  }
  function reset(index: number) {
    openNew(loadScenario(index))
    setNotice('Sesi baru dibuka. Riwayat sebelumnya tetap tersimpan untuk perbandingan.')
  }
  function resume(id: string) {
    const selected = book.sessions.find(s => s.id === id)
    if (!selected) return
    const stopped = simulationStopReason(selected)
    setBook(old => ({ ...old, activeId: id })); setCareEffect(null); setPlaying(false); setRunning(!stopped); setPauseNote(stopped); setError(''); setModal(null)
    setNotice(stopped || 'Sesi dilanjutkan.')
  }
  function changeMode(mode: SimulationState['mode']) {
    const prev = [...book.sessions].reverse().find(s => simulationOf(s).mode === mode)
    if (prev) resume(prev.id)
    else openNew(mode === 'journey' ? createJourney(loadSpeciesScenario(species).data) : loadSpeciesScenario(species))
    location.hash = 'simulasi'
  }
  function configureSimulation(change: Partial<SimulationState>) {
    if (change.source) { setRunning(false); setPauseNote('Sumber sampel diubah. Tekan Lanjutkan waktu.') }
    if (change.pauseOnCare !== undefined) setPauseNote('')
    edit(s => ({ ...s, simulation: { ...simulationOf(s), ...change, ...(change.source ? { waterUndo: undefined } : {}) } }))
  }
  function advance(steps: number) {
    try { const next = advanceSimulation(session, steps); edit(next); setPauseNote(shouldPause(next, session) ? simulationStopReason(next) || (feedingDue(next) && !feedingDue(session) ? 'Jeda otomatis: pengingat jadwal pupuk tiba.' : `Jeda otomatis: ${evaluate(next.data).action}`) : '') }
    catch (err) { setError(err instanceof Error ? err.message : 'Simulasi gagal dilanjutkan.') }
  }
  function snapshot() {
    const next = { ...structuredClone(session), id: crypto.randomUUID(), name: session.name.slice(0, 109) + ' · salinan', updatedAt: Date.now() }
    setBook(old => appendSession(old, next, false))
    return next.id
  }
  function fault(kind: 'stale' | 'invalid' | 'jump' | 'media') {
    try {
      if (kind === 'stale') commit({ ...data, now_h: data.now_h + 10 / 60 }, 'Waktu sesi maju 10 menit tanpa pembacaan.')
      if (kind === 'invalid') commit(addSample(data, { ...reading, ph: null, valid: false }, 1), 'Pembacaan gagal / CRC tidak valid.')
      if (kind === 'jump') commit(addSample(data, { ...reading, moisture: last.moisture > 50 ? 9 : 95, ph: null, valid: true }, 1), 'Lonjakan sintetis dalam 1 menit tanpa tindakan siram.')
      if (kind === 'media') { commit({ ...data, media_changed: true }, 'Media diganti; acuan lokal harus ditetapkan ulang.'); setNotice('Acuan dibatalkan.') }
    } catch (err) { setError(err instanceof Error ? err.message : 'Masukan gagal') }
  }
  function applyProfile(profile: Profile) {
    const mediaChanged = data.media_changed || profile.media !== data.profile.media
    const next = parseCase(mediaChanged ? { profile, now_h: 0, samples: [{ ...reading, t_h: 0, ph: null, valid: true }] } : { ...data, profile, media_changed: false })
    if (mediaChanged) openNew(journey ? createJourney(next) : createSession(next, `${profile.crop} · ${profile.media}`))
    else commit(next, 'Profil acuan diperbarui.')
    setModal(null); setNotice(mediaChanged ? 'Sesi media baru dibuka.' : 'Acuan lokal diterapkan.')
  }
  function exportSession() {
    downloadJson(encodeSession(session), `tane-sesi-${Date.now()}.json`)
    setNotice('Sesi diekspor.')
  }
  async function importSession(file?: File) {
    if (!file) return
    try {
      if (file.size > 2_000_000) throw new Error('File maksimum 2 MB.')
      const raw: unknown = JSON.parse((await file.text()).replace(/^\uFEFF/, ''))
      openNew(decodeSession(raw, file.name.replace(/\.json$/i, '') || 'Sesi impor'))
      setNotice('Sesi impor dibuka.')
    } catch (err) { setError(err instanceof Error ? err.message : 'File JSON tidak dapat dibaca') }
    if (importFile.current) importFile.current.value = ''
  }
  function importDevice(snap: DeviceSnapshot) {
    edit(s => {
      let next = logEvent({ ...s, deviceSnapshot: snap }, `Pratinjau berkas ${snap.packet.device_id} / ${snap.packet.sample_id}.`, 'system')
      for (const row of deviceStatuses(snap.packet, snap.importedAt)) {
        if (row.severity !== 'ok') next = logEvent(next, `Pratinjau perangkat — ${row.label}: ${row.message}`, row.severity === 'error' ? 'fault' : 'system')
      }
      return next
    })
  }
  function recordWater(volume: number) {
    edit(s => waterSimulation(s, volume))
    setRunning(false); showCareEffect('water')
    setPauseNote('Siraman menunggu sampel berikutnya.')
    setNotice('Siraman dicatat.')
  }
  const undoAvailable = canUndoWater(session)
  const waterStatus = undoAvailable && (
    <div className="pending-water">
      <div role="status"><Drop weight="duotone" aria-hidden="true" /><span><strong>Siraman {data.watering!.volume_ml.toLocaleString('id-ID')} mL tercatat</strong><small>{sim.source === 'manual' ? 'Tambahkan sampel untuk mengamati respons.' : running ? 'Menunggu sampel berikutnya.' : 'Lanjutkan waktu untuk memproses sampel berikutnya.'}</small></span></div>
      <button type="button" className="button" onClick={() => { edit(undoWaterSimulation); setCareEffect(null); setNotice('Siraman dibatalkan.'); setPauseNote('Siraman dibatalkan.') }}><ArrowCounterClockwise aria-hidden="true" />Batalkan siraman</button>
    </div>
  )
  const recommendation = (
    <section className={`care-recommendation ${calm ? 'calm' : blocked ? 'blocked' : ''}`} aria-labelledby="decision-heading">
      <div className="decision-eyebrow">{calm ? <ShieldCheck weight="duotone" aria-hidden="true" /> : <Warning weight="duotone" aria-hidden="true" />}<h2 id="decision-heading">{blocked ? 'Periksa sebelum merawat' : 'Catatan perawatan'}</h2></div>
      <h3>{journey && !sim.planted ? 'Bibit siap memulai perjalanan' : result.action}</h3><p>{journey && !sim.planted ? 'Tanam untuk memulai waktu, lalu amati perubahan media dan perkembangan tanaman.' : result.reason}</p>
      {result.evidence.eta_h !== null && <span className="care-eta"><Clock aria-hidden="true" />Menuju acuan air: {result.evidence.eta_h} jam</span>}
    </section>
  )
  const placement = siteOfSession?.placement ?? 'outdoor', outdoors = placement !== 'indoor', skyChoice = outdoors && features.simulatedWeather
  const sceneReadings: SceneReadings = {
    kelembapan: last.valid ? `${last.moisture.toLocaleString('id-ID')}/100` : 'Gagal',
    suhu: last.valid ? `${one(last.temp_c)} °C` : 'Gagal',
    ph: phRow?.ph != null ? one(phRow.ph) : '—',
    alert: { kelembapan: !last.valid || (!learning && last.moisture <= result.evidence.low), suhu: !last.valid || (!learning && last.temp_c >= data.profile.hot_c) },
  }
  const lead = currentPage.lead
  const openGuide = () => openModal('guide')
  const plantNow = () => { edit(plantSeed(session)); showCareEffect('plant'); setNotice('Bibit ditanam.'); setPauseNote(''); setRunning(true) }

  /* Entry gates (Loading / Welcome-Auth / DeletionPending / Introduction / PotSetup) */
  const view = entryView({ configured: productAccountConfigured, ready: account.ready, signedIn: account.signedIn, guest: guest && !signInRequired, hash, mfaPending: account.mfaPending, returning })
  if (view === 'loading') return <main className="site-initial-loading" role="status"><p>Memeriksa sesi akun…</p></main>
  if (view === 'gate') return <AccountGate onGuest={signInRequired ? undefined : () => void behindCurtain('Menyiapkan ruang tanam…', () => {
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

  if (account.signedIn && account.identity && !account.identity.pot && page !== 'alerts' && (features.playground || page !== 'ecosystem')) {
    return <PotSetup onSaved={pot => {
      const fresh = { ...createJourney(loadScenario(curated(pot.crop).scenario).data), name: pot.name }
      openNew(fresh)
      const plant = { speciesId: curated(pot.crop).speciesId, plantedOn: today() }
      if (gardenRpc) void addSiteOnServer(gardenRpc, { kind: 'pot', name: pot.name, placement: 'outdoor', zones: [{ name: pot.name, plant }] })
        .then(() => pullGarden(gardenRpc)).then(next => {
          const slot = next.slots.at(-1)
          if (slot) setGarden(old => old.slots.some(s => s.id === slot.id) ? bindSession(old, slot.id, fresh.id) : old)
          setLiveRefreshTick(n => n + 1)
        }).catch(err => setNotice(gardenErrorText(err)))
      else try {
        setGarden(old => { const added = addPersonalPot(old, { name: pot.name, placement: 'outdoor', plant: { speciesId: curated(pot.crop).speciesId, plantedOn: today() } }); return bindSession(added, added.slots[added.slots.length - 1].id, fresh.id) })
      } catch { /* optional */ }
      if (pot.device) location.hash = '#ekosistem'
      else if (!location.hash || location.hash === '#masuk') location.hash = '#statistik'
    }} />
  }

  const navTabs: NavTab[] = [
    { id: 'statistics', hash: '#statistik', label: 'Hari ini', icon: Leaf },
    { id: 'activity', hash: '#aktivitas', label: 'Aktivitas', icon: Waveform },
    ...(features.playground ? [{ id: 'simulation', hash: '#simulasi', label: 'Ruang tanam', icon: Plant }] : []),
    { id: 'profile', hash: '#profil', label: 'Akun', icon: UserCircle },
  ]

  const plantToolbar = (
    <header className="tane-header tane-sim-header">
      <div className="tane-header-left">
        <BrandMark size={36} playful />
        <div className="tane-header-text">
          <h1 className="tane-large-title" style={{ margin: 0 }}>{currentPage.title}</h1>
          <p className="tane-subhead" style={{ margin: 0 }}>
            {session.name} · {!journey ? 'Eksperimen sensor' : sim.planted ? `Perjalanan tanam · Hari ke-${day}` : 'Bibit siap ditanam'}
          </p>
        </div>
        <span className={`tane-capsule save-status ${saveState.error ? 'save-failed' : ''}`} role="status">
          <i aria-hidden="true" />
          {saveState.error ? 'Belum tersimpan' : saveState.book === book ? 'Tersimpan' : 'Menyimpan…'}
        </span>
      </div>

      <div className="tane-header-right tane-sim-tools">
        <SlotPicker book={{ ...garden, activeSlotId: slotOfSession?.id ?? null }} describe={describeSlot} canSwitch={!!slotOfSession} canLoadDemo={garden.sites.length === 0 && features.demoGarden && !server} onSelect={openSlot} onAdd={() => setGardenDialog('add')} onSwitch={() => setGardenDialog('switch')} onDemo={loadDemo}>
          <PlantMood mood={!sim.planted ? 'ready' : mood} />
          <span><strong>{session.name}</strong><small>{!journey ? 'Eksperimen' : sim.planted ? `HST ${day}` : 'Belum ditanam'}</small></span>
        </SlotPicker>
        <ClockSettings clock={session.clock} hour={data.now_h} onChange={clock => { setRunning(false); setPauseNote('Zona waktu diubah.'); edit({ clock }) }} />
        <Popover>
          <PopoverTrigger asChild><button type="button" className="tane-glass-btn tane-glass-icon" aria-label="Berkas" title="Berkas"><FolderSimple size={17} aria-hidden="true" /></button></PopoverTrigger>
          <PopoverContent className="session-actions-popover" align="end" aria-label="Menu sesi">
            <strong>{session.name}</strong>
            <PopoverClose asChild><button className="menu-item" onClick={() => importFile.current?.click()}><UploadSimple aria-hidden="true" />Impor</button></PopoverClose>
            <PopoverClose asChild><button className="menu-item" onClick={exportSession}><DownloadSimple aria-hidden="true" />Ekspor sesi</button></PopoverClose>
            <PopoverClose asChild><button className="menu-item" onClick={() => setModal('proof')}><LinkSimple aria-hidden="true" />Bukti blockchain</button></PopoverClose>
            <PopoverClose asChild><button className="menu-item" onClick={() => window.print()}><Printer aria-hidden="true" />Ringkasan cetak</button></PopoverClose>
          </PopoverContent>
        </Popover>
        <button type="button" className="tane-glass-btn tane-glass-icon" aria-label="Panduan" title="Panduan" onClick={openGuide}><Question size={17} aria-hidden="true" /></button>
      </div>
    </header>
  )

  const taneSelfTitled = ['statistics', 'plant', 'activity', 'wallet', 'profile', 'simulation'].includes(page)

  return (
    <>
      <a className="skip-link" href="#main" onClick={e => { e.preventDefault(); document.getElementById('main')?.focus() }}>Lewati ke konten</a>
      <div className="app-shell">
        <NavCapsule tabs={navTabs} active={TAB_OF[page] ?? page} onAdd={() => setAddSheetOpen(true)}>
          <ThemeToggle />
          <AccountMenu />
        </NavCapsule>

        <div className="app-content">
          <main key={page} id="main" tabIndex={-1} className={`app-main page-${page}`}>
            {!taneSelfTitled && <h1 className="page-heading">{currentPage.title}</h1>}
            {page === 'simulation' && plantToolbar}
            {lead && <p className="page-sub">{lead}</p>}

            <input ref={importFile} type="file" accept=".json,application/json" className="sr-only" aria-label="Impor kasus JSON" onChange={e => void importSession(e.target.files?.[0])} />
            {saveState.error && <div className="storage-error" role="alert"><p>{saveState.error}</p><div><button className="button" onClick={exportSession}>Ekspor sesi aktif</button>{!boot.error && <button className="button" onClick={persist}>Coba simpan lagi</button>}</div></div>}
            {error && <div className="error-banner" role="alert"><Warning weight="duotone" aria-hidden="true" /><span>{error}</span><button className="icon-button" onClick={() => setError('')} aria-label="Tutup kesalahan"><X aria-hidden="true" /></button></div>}

            {/* 1. Hari ini (#statistik) */}
            {page === 'statistics' && (
              <TodayScreen
                pots={activePots}
                historyOf={historyOf}
                displayName={account.identity?.name ?? ''}
                demo={!account.signedIn}
                signedIn={account.signedIn}
                playground={features.playground}
                refreshing={liveRefreshing}
                walletBalance={liveWallet.balance}
                walletSummary={liveWallet.summary}
                openSlots={openSlots}
                pendingWaterPotId={pendingWaterUndo?.potId ?? null}
                onRefresh={account.signedIn ? () => setLiveRefreshTick(n => n + 1) : undefined}
                onOpenPot={pot => { setSelectedPotId(pot.id); location.hash = '#tanaman' }}
                onQuickWater={pot => handleLogCare(pot, 'watering', 250, 'Siram cepat dari Hari ini')}
                onUndoWater={handleUndoWater}
                onOpenWallet={() => { location.hash = '#dompet' }}
                onAddPot={() => setGardenDialog('add')}
                onOpenSlot={slotId => { openSlot(slotId); location.hash = '#simulasi' }}
              />
            )}

            {/* 2. Detail Pot (#tanaman) */}
            {page === 'plant' && activePot && (
              <PlantDetailScreen
                pot={activePot}
                allPots={activePots}
                readings={historyOf(activePot)}
                careEntries={careEntries.filter(e => e.unitId === (activePot.unitId ?? activePot.id))}
                playground={features.playground}
                pendingUndoWater={pendingWaterUndo?.potId === activePot.id}
                onBack={() => { location.hash = '#statistik' }}
                onSelectPot={pot => setSelectedPotId(pot.id)}
                onRenamePot={handleRenamePot}
                onLogWater={(pot, ml, note) => handleLogCare(pot, 'watering', ml, note)}
                onUndoWater={handleUndoWater}
                onSimulateNext={activePot.demo ? handleSimulateNext : undefined}
                onAskMascot={question => setAskSheet({ open: true, speaker: 'nagi', question: question ?? null })}
                onOpenActivity={() => { location.hash = '#aktivitas' }}
              />
            )}

            {/* 3. Aktivitas (#aktivitas) */}
            {page === 'activity' && (
              <ActivityScreen
                pots={activePots}
                selectedPot={activePot}
                onSelectPot={pot => setSelectedPotId(pot.id)}
                historyOf={historyOf}
                careEntries={careEntries}
                onLogCare={handleLogCare}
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
                playground={features.playground}
                onOpenWallet={() => { location.hash = '#dompet' }}
                onOpenIntro={() => { location.hash = '#perkenalan' }}
                onOpenProof={() => setModal('proof')}
                onExitPractice={!account.signedIn ? () => {
                  try { localStorage.removeItem(GUEST_KEY) } catch { /* ignore */ }
                  setGuest(false)
                  location.hash = '#masuk'
                } : undefined}
              />
            )}

            {/* 6. Ruang tanam / Simulator (#simulasi) */}
            {page === 'simulation' && (
              <div className="studio">
                <div className="studio-bar">
                  <div className="mode-bar">
                    <SegmentedControl label="Mode simulator" value={sim.mode} onValueChange={value => changeMode(value as SimulationState['mode'])} options={[{ value: 'journey', label: <><Plant aria-hidden="true" />Perjalanan tanam</> }, { value: 'experiment', label: <><Flask aria-hidden="true" />Eksperimen</> }]} />
                  </div>
                  <Sheet open={setupOpen} onOpenChange={setSetupOpen}>
                    <SheetTrigger asChild><button id="plant-settings" className="button setup-trigger"><SlidersHorizontal aria-hidden="true" />Atur tanaman & skenario</button></SheetTrigger>
                    <SheetContent onCloseAutoFocus={event => {
                      if (pendingProfile.current) { event.preventDefault(); pendingProfile.current = false; openModal('profile', document.getElementById('plant-settings')) }
                    }}>
                      <header className="sheet-heading"><SheetTitle>Tanaman & skenario</SheetTitle><SheetDescription>Sesuaikan ruang tanam dengan eksplorasimu.</SheetDescription></header>
                      <section className="settings-section">
                        <label className="settings-field"><span>Tanaman</span><SelectField label="Profil tanaman" value={species} onValueChange={value => { const i = isCuratedId(value) ? curated(value).scenario : 0; if (journey) openNew(createJourney(loadScenario(i).data)); else reset(i) }} options={CURATED_IDS.map(id => ({ value: id, label: curated(id).name }))} /></label>
                        <p className="section-hint">{data.profile.media} · Pot 3–5 L</p>
                        {!journey && <label className="settings-field"><span>Skenario</span><SelectField label="Skenario simulasi" value={scenario} onValueChange={value => { if (value !== 'custom') reset(Number(value)) }} options={[...(scenario === 'custom' ? [{ value: 'custom', label: 'Eksplorasi manual' }] : []), ...scenarios.map((s, i) => ({ value: String(i), label: `${String(i + 1).padStart(2, '0')} · ${s.name}` }))]} /></label>}
                        <button className="settings-row" onClick={() => { setProfileVersion(v => v + 1); pendingProfile.current = true; setSetupOpen(false) }}><SlidersHorizontal aria-hidden="true" /><span>Acuan lokal</span><ArrowUpRight aria-hidden="true" /></button>
                      </section>
                      <section className="settings-section"><h3>Mulai lagi</h3><p className="section-hint">Sesi sebelumnya tetap tersimpan untuk perbandingan.</p><SheetClose asChild><button className="button" onClick={() => openNew(journey ? createJourney(loadSpeciesScenario(species).data) : loadSpeciesScenario(species))}><Plant aria-hidden="true" />{journey ? 'Pot baru' : 'Eksperimen baru'}</button></SheetClose></section>
                      <SheetClose asChild><button className="button primary sheet-done">Selesai</button></SheetClose>
                    </SheetContent>
                  </Sheet>
                </div>
                <div className="studio-grid">
                  <div className="visual-stack">
                    <SimulationOverview data={data} decision={result} />
                    <PlantPotVisualizer careEffect={careEffect} clock={session.clock} key={session.id} day={day} developmentDay={developmentDay} elapsed={data.now_h} planted={!journey || sim.planted} journey={journey} species={species} moisture={last.moisture} contact={result.decision !== 'PERIKSA_SENSOR'} readings={sceneReadings} weather={skyChoice ? weather : undefined} />
                    {!journey && (
                      <section className="panel timeline" aria-label="Ilustrasi fase tanaman">
                        <div className="timeline-label"><span>Ilustrasi fase</span><strong>Hari <b>{String(day).padStart(2, '0')}</b><small> / {maxDay} HST</small></strong></div>
                        <div className="timeline-controls">
                          <button className={`icon-button play-button ${playing ? 'playing' : ''}`} aria-label={playing ? 'Jeda timelapse' : 'Putar timelapse'} onClick={() => { if (day >= maxDay) setDay(0); setPlaying(!playing) }}>{playing ? <Pause weight="fill" aria-hidden="true" /> : <Play weight="fill" aria-hidden="true" />}</button>
                          <button className="icon-button" aria-label="Reset timelapse" onClick={() => { setDay(0); setPlaying(false) }}><ArrowCounterClockwise aria-hidden="true" /></button>
                        </div>
                        <div className="timeline-track">
                          <input aria-label="Hari setelah tanam" type="range" min="0" max={maxDay} step="1" value={day} style={{ '--fill': `${(day / maxDay) * 100}%` } as CSSProperties} onChange={e => { setDay(Number(e.target.value)); setPlaying(false) }} />
                          <div className="timeline-phases"><span>Awal tanam</span><span>Vegetatif</span><span>{species === 'bawang' ? 'Pembentukan umbi' : 'Berbunga'}</span><span>{species === 'bawang' ? 'Pematangan' : 'Berbuah'}</span></div>
                        </div>
                        <label className="speed-label"><span className="sr-only">Kecepatan timelapse</span><SelectField label="Kecepatan timelapse" value={speed} onValueChange={value => setSpeed(Number(value))} options={[1, 2, 5, 10].map(value => ({ value, label: `${value}×` }))} /></label>
                        <p className="timeline-explanation">Hari setelah tanam (HST) hanya mengubah gambar. Waktu sensor maju saat sampel ditambahkan.</p>
                      </section>
                    )}
                    {journey && <div className="journey-progress"><span>{sim.planted ? `HST ${day} / ${maxDay}` : 'Bibit siap ditanam'}</span><progress aria-label="Perjalanan tanam" max={maxDay} value={day} /><span>{phaseAt(developmentDay, species)}</span></div>}
                  </div>
                  <div className="control-stack">
                    <SimulationControls waterStatus={sim.source !== 'manual' ? waterStatus : null} waterPending={undoAvailable} pauseNote={playbackNote} recommendation={recommendation} session={session} running={running} onChange={configureSimulation} onRun={toggleRunning} onAdvance={advance} onPlant={plantNow} onWater={() => recordWater(150)} onFeed={() => edit(recordFertilizer(session))} />
                    {!journey && sim.source === 'manual' && (
                      <SensorControls waterStatus={waterStatus} waterPending={undoAvailable} clock={session.clock} key={session.id} reading={reading} setReading={value => edit({ reading: value })} now={data.now_h} freshPh={session.freshPh} setFreshPh={value => edit({ freshPh: value })} volume={session.volume} setVolume={value => edit({ volume: value })} canAdd={data.samples.length < 10000} onSample={freshPh => {
                        try { commit(addSample(data, { ...reading, ph: freshPh ? reading.ph : null, valid: true }), `Sampel baru: indeks ${reading.moisture}, ${reading.temp_c} °C; pH ${freshPh ? reading.ph : 'tidak diukur'}.`, 'data') }
                        catch (err) { setError(err instanceof Error ? err.message : 'Sampel gagal') }
                      }} onWater={recordWater} onFault={fault} />
                    )}
                  </div>
                </div>
                <a href="#tanaman" className="button statistics-link"><ChartLine aria-hidden="true" />Lihat rincian pot Tane<ArrowUpRight aria-hidden="true" /></a>
              </div>
            )}

            {/* 7. Preserved Tools & Compliance Routes */}
            {page === 'devices' && <DevicePanel key={session.id} clock={session.clock} snapshot={session.deviceSnapshot} onImport={importDevice} />}
            {page === 'ecosystem' && (
              <Suspense fallback={<div className="page-loading" aria-busy="true">Memuat…</div>}>
                <MiroEcosystemWorkspace activePotCase={data} onApplyProfileVersion={(profile, label) => { applyProfile(profile); setNotice(`Profil terkurasi ${label} diterapkan ke sesi simulator.`) }} />
              </Suspense>
            )}
            {page === 'delete' && <DeleteAccount />}
            {page === 'alerts' && <AlertPreferences key={gardenScope} />}
            {page === 'comparison' && <SessionComparison sessions={book.sessions} activeId={book.activeId} onSnapshot={snapshot} />}
            {page === 'terminal' && (
              <section className="terminal-page" aria-label="Terminal sesi">
                <div className="terminal-page-heading">
                  <div className="decision-code"><Pulse aria-hidden="true" /><span>Keputusan</span><code>{result.decision}</code></div>
                  <span className="tag" data-running={running || undefined}>{running ? 'Waktu berjalan' : 'Dijeda'}</span>
                  <button className="button" onClick={toggleRunning} disabled={simulationStopped(session)}>{running ? <Pause weight="fill" aria-hidden="true" /> : <Play weight="fill" aria-hidden="true" />}{running ? 'Jeda' : 'Lanjutkan waktu'}</button>
                </div>
                <TerminalSimulator clock={session.clock} data={data} decision={result} logs={logs} />
                <details className="panel disclosure evidence-detail"><summary><span>Bukti pendukung<small>Respons siram, status pH, dan fase</small></span><CaretRight aria-hidden="true" /></summary><div className="disclosure-body"><p>{result.evidence.watering_response}</p><p>{result.evidence.ph_status}</p><p>Fase ilustrasi: {phase}. Fase profil: {data.profile.phase}.</p></div></details>
              </section>
            )}

            <footer className="page-footer">
              <span><i aria-hidden="true" />{account.signedIn ? 'Data akun dan perangkat Tane' : 'Mode latihan Tane · data contoh lokal'}</span>
              <a href="/privasi.html">Kebijakan privasi</a>
            </footer>
          </main>
        </div>
      </div>

      {/* Floating Nagi + Tanya Nagi/Ritsu Chat Sheet */}
      {page !== 'delete' && (
        <FloatingNagi
          pot={activePot}
          onAsk={() => setAskSheet({ open: true, speaker: 'nagi', question: null })}
        />
      )}
      <AssistantSheet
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

      <div className={`toast ${notice ? 'visible' : ''}`} role="status">{notice && <><Check weight="bold" aria-hidden="true" />{notice}</>}</div>
      <ChainProofDialog open={modal === 'proof'} onOpenChange={open => { if (!open) setModal(null) }} record={() => ({ name: `tane-catatan-${new Date().toISOString().replace(/[:.]/g, '-')}.json`, text: JSON.stringify(encodeSession(session), null, 2) })} />
      <Dialog open={modal === 'profile'} onOpenChange={open => { if (!open) setModal(null) }}><DialogContent showCloseButton={false} onCloseAutoFocus={restoreModalFocus}><ProfileEditor key={profileVersion} profile={data.profile} onApply={applyProfile} onClose={() => setModal(null)} /></DialogContent></Dialog>
      <Dialog open={gardenDialog === 'add'} onOpenChange={open => { if (!open) setGardenDialog(null) }}><DialogContent showCloseButton={false}><SlotWizard today={today()} account={!!server} onCreate={createFromWizard} onClose={() => setGardenDialog(null)} /></DialogContent></Dialog>
      <Dialog open={gardenDialog === 'switch' && !!slotOfSession} onOpenChange={open => { if (!open) setGardenDialog(null) }}><DialogContent showCloseButton={false}>{slotOfSession && <SwitchPlantDialog slotName={slotOfSession.name} today={today()} onSwitch={switchSlotPlant} onClose={() => setGardenDialog(null)}
        current={(() => { const cycle = activeCycle(slotOfSession), sp = cycle && speciesByCode(cycle.speciesId); return cycle && sp ? { nickname: cycle.nickname, speciesName: sp.name, plantedOn: cycle.plantedOn } : null })()} />}</DialogContent></Dialog>
      <Dialog open={modal === 'guide'} onOpenChange={open => { if (!open) setModal(null) }}>
        <DialogContent className="guide-modal" showCloseButton={false} onCloseAutoFocus={restoreModalFocus}>
          <div className="dialog-heading"><span className="dialog-icon"><BookOpenText weight="duotone" aria-hidden="true" /></span><div><DialogTitle>Tentang Tane</DialogTitle><DialogDescription>Asisten perawatan tanaman dalam pot berbasis riwayat sensor.</DialogDescription></div><button className="icon-button" aria-label="Tutup panduan" onClick={() => setModal(null)}><X aria-hidden="true" /></button></div>
          <h3>Tiga parameter, acuan lokal</h3><p>Kelembapan adalah indeks 0–100 hasil acuan media, bukan kadar air volumetrik. Suhu memakai DS18B20. pH berasal dari sesi ukur baru; sampel tanpa pengukuran pH disimpan sebagai null.</p>
          <h3>Mode latihan dan Ruang tanam</h3><p>Hari ini menampilkan 10 pot latihan Tane lengkap dengan riwayat 7 hari. Gunakan Ruang tanam untuk menguji skenario, lonjakan sensor, atau mode perjalanan tanam secara bebas.</p>
        </DialogContent>
      </Dialog>
      {printSession && <SessionReport session={printSession} />}
    </>
  )
}

export default function App() {
  return <MotionConfig reducedMotion="user"><AccountProvider><Simulator /></AccountProvider></MotionConfig>
}
