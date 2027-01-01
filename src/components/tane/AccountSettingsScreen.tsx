import { useEffect, useState } from 'react'
import {
  Bell,
  CaretRight,
  Check,
  Info,
  Package,
  Play,
  ShieldCheck,
  SignOut,
  Monitor,
  Cpu,
  UserCircle,
  Trash,
  Wrench,
  X,
} from '@phosphor-icons/react'
import {
  applyAppearance,
  readAppearance,
  subscribeAppearance,
  type AppearanceChoice,
} from '../../lib/appearance'
import type { TanePot } from '../../lib/taneDomain'
import type { UnitOverview } from '../../lib/deviceTelemetryClient'
import { initialsOf } from '../../lib/avatar'
import { useAccount } from '../accountContext'
import AvatarEditor from '../AvatarEditor'
import DisplayNameEditor from '../DisplayNameEditor'
import ProductSecurity from '../ProductSecurity'
import ProductRecoveryCodes from '../ProductRecoveryCodes'
import ProductAccount from '../ProductAccount'
import ProductRecovery from '../ProductRecovery'
import OperatorWorkspace from '../OperatorWorkspace'
import { Dialog, DialogContent, DialogDescription, DialogTitle } from '../ui/dialog'
import { MotionPreference } from './MotionPreference'
import { version } from '../../../package.json'
import { Nagi } from './Mascots'

const APPEARANCE_OPTIONS: { id: AppearanceChoice; label: string }[] = [
  { id: 'auto', label: 'Otomatis' },
  { id: 'light', label: 'Terang' },
  { id: 'dark', label: 'Gelap' },
]

function ThemePreview({ choice }: { choice: AppearanceChoice }) {
  return <span className="mini-desk" aria-hidden="true" data-mode={choice}>
    <span/><i/><img src="./plants/studio/CabaiBerbunga.webp" alt=""/><i/>
  </span>
}

function Devices({pots,devices,deviceError}:Pick<AccountSettingsScreenProps,'pots'|'devices'|'deviceError'>){
  const rows=devices.map(d=>({
    id:d.unit_id, name:pots.find(p=>p.unitId===d.unit_id)?.name??d.location_label,
    serial:d.serial_public, at:d.last_packet_at?Date.parse(d.last_packet_at):null,
    power:d.energy.battery_soc_pct!=null?d.energy.battery_soc_pct.toLocaleString('id-ID')+'%':d.battery?d.battery.voltage.toLocaleString('id-ID')+' V':null
  }))
  for(const p of pots){
    if(!p.unitId || rows.some(row=>row.id===p.unitId) || (p.demo && !p.id.startsWith('case-')))continue
    rows.push({id:p.unitId,name:p.name,serial:p.demo?'Latihan':'',at:p.demo?p.measuredAt:null,power:p.batteryVolts!=null?p.batteryVolts.toLocaleString('id-ID')+' V':null})
  }
  return <section className="tane-card device-board">
    <div className="device-intro">
      <svg viewBox="0 0 142 188" width="125" aria-hidden="true">
        <defs><linearGradient id="porcelain"><stop stopColor="#bbac8e"/><stop offset=".3" stopColor="#fff7da"/><stop offset="1" stopColor="#d5c1a3"/></linearGradient></defs>
        <g transform="rotate(16 70 90)">
          <path d="M52 95V170 M87 95V170" stroke="#927049" strokeWidth="6" strokeLinecap="round"/>
          <path d="M51 95V170 M86 95V170" stroke="#f2debd" strokeWidth="2"/>
          <rect x="34" y="12" width="72" height="101" rx="17" fill="#423123"/>
          <rect x="34" y="12" width="72" height="86" rx="17" fill="url(#porcelain)"/>
          <path d="M45 17H95" stroke="#423123" strokeWidth="6" strokeLinecap="round"/>
          <circle cx="70" cy="50" r="3" fill="#2c6f8a"/><path d="M60 81L70 74L80 81L74 82V87H66V82Z" fill="#513426"/>
        </g>
      </svg>
      <h2>Alat Tane</h2><p>{pots.some(p=>p.demo)?'Data latihan. Tidak ada baterai fisik yang terhubung.':'Kabar terakhir dari unit sensor terhubung.'}</p>
    </div>
    <div className="device-list">
      {deviceError&&<p role="alert">Data alat belum dapat diperbarui.</p>}
      {!rows.length&&<p>Belum ada alat terhubung.</p>}
      {rows.map(row=><div key={row.id}><span><b>{row.name}</b><small>{row.serial}</small></span>
        <span><small>Baterai</small>{row.power??'Belum terbaca'}</span>
        <span><small>Kabar terakhir</small>{row.at?new Date(row.at).toLocaleString('id-ID',{day:'numeric',month:'short',year:'numeric',hour:'2-digit',minute:'2-digit'}):'Belum ada'}</span>
      </div>)}
    </div>
  </section>
}

export function AppearancePicker() {
  const [choice, setChoice] = useState<AppearanceChoice>(readAppearance)
  useEffect(() => subscribeAppearance(() => setChoice(readAppearance())), [])

  return (
    <div className="tane-appearance-grid" role="radiogroup" aria-label="Pilih tampilan Tane">
      {APPEARANCE_OPTIONS.map(opt => {
        const active = choice === opt.id
        return (
          <button
            key={opt.id}
            type="button"
            role="radio"
            aria-checked={active}
            className="tane-appearance-opt"
            onClick={() => { setChoice(opt.id); applyAppearance(opt.id) }}
          >
            <ThemePreview choice={opt.id} />
            <span style={{ fontSize: '0.88rem', fontWeight: active ? 600 : 500 }}>{opt.label}</span>
            <span className="tane-appearance-radio" aria-hidden="true">
              {active && <Check size={12} weight="bold" />}
            </span>
          </button>
        )
      })}
    </div>
  )
}

export interface AccountSettingsScreenProps {
  pots:TanePot[]
  devices:UnitOverview[]
  deviceError:boolean
  onOpenIntro: () => void
  onExitPractice?: () => void
}

export default function AccountSettingsScreen({
  pots, devices, deviceError,
  onOpenIntro,
  onExitPractice,
}: AccountSettingsScreenProps) {
  const account = useAccount()
  const [panel, setPanel] = useState<'profile' | 'security' | 'products' | 'operator' | 'signout' | null>(null)
  const signedIn = account.signedIn && Boolean(account.identity)
  const identity = account.identity
  const client = account.client
  const [category,choose]=useState('Tampilan')
  const menu=[{name:'Profil',icon:UserCircle},{name:'Tampilan',icon:Monitor},{name:'Alat',icon:Cpu},
    ...(signedIn?[{name:'Keamanan',icon:ShieldCheck}]:[]),{name:'Tentang',icon:Info}]

  return (
    <div className="tane-screen book" aria-label="Akun">
      <header className="tane-header tane-arrive">
        <div className="tane-header-text">
          <h1 className="tane-large-title" style={{ margin: 0 }}>Akun</h1>
          <p className="tane-subhead" style={{ margin: 0 }}>
            {signedIn ? 'Profil, keamanan, tampilan, dan perangkat Anda.' : 'Mode latihan · masuk untuk menyimpan pot dan Sinar.'}
          </p>
        </div>
      </header>

      <div className="preferences">
        <nav aria-label="Kategori akun">{menu.map(({name,icon:Icon})=>
          <button key={name} type="button" aria-pressed={category===name} onClick={()=>choose(name)}><Icon size={20}/>{name}</button>)}</nav>
        <div key={category} className="book-stack book-enter">
          {category==='Profil'&&<>
          {/* Identity Card */}
          <section className="tane-arrive tane-arrive-1" aria-label="Identitas akun">
            <div className="tane-group">
              {signedIn && identity ? (
                <button type="button" className="tane-cell" onClick={() => setPanel('profile')} style={{ padding: '0.95rem 1rem' }}>
                  {account.avatar ? (
                    <img
                      src={account.avatar}
                      alt={`Foto ${identity.name}`}
                      referrerPolicy="no-referrer"
                      style={{ width: 52, height: 52, borderRadius: '50%', objectFit: 'cover', flex: 'none' }}
                    />
                  ) : (
                    <span
                      style={{
                        width: 52, height: 52, borderRadius: '50%', flex: 'none',
                        background: 'var(--t-soft)', color: 'var(--t-on-soft)',
                        display: 'grid', placeItems: 'center', fontWeight: 600, fontSize: '1.1rem',
                      }}
                    >
                      {initialsOf(identity.name)}
                    </span>
                  )}
                  <span className="tane-cell-body">
                    <span className="tane-title3" style={{ fontSize: '1.06rem' }}>{identity.name}</span>
                    <span className="tane-cell-sub">{identity.email}</span>
                  </span>
                  <CaretRight size={16} style={{ color: 'var(--t-tertiary)' }} aria-hidden="true" />
                </button>
              ) : (
                <a className="tane-cell" href="#masuk" style={{ padding: '0.95rem 1rem' }}>
                  <span
                    style={{
                      width: 52, height: 52, borderRadius: '50%', flex: 'none',
                      background: 'var(--t-soft)', display: 'grid', placeItems: 'center', overflow: 'hidden',
                    }}
                  >
                    <Nagi width={42} face="happy" />
                  </span>
                  <span className="tane-cell-body">
                    <span className="tane-title3" style={{ fontSize: '1.06rem' }}>Masuk ke Tane</span>
                    <span className="tane-cell-sub">Simpan pot, data sensor, dan Sinar di akun Anda</span>
                  </span>
                  <CaretRight size={16} style={{ color: 'var(--t-tertiary)' }} aria-hidden="true" />
                </a>
              )}
            </div>
          </section>


          {/* Sign out / Delete / Exit Practice */}
          <section className="tane-arrive tane-arrive-5" aria-label="Tindakan akun">
            <div className="tane-group">
              {signedIn ? (
                <>
                  <a className="tane-cell tane-cell-destructive" href="#hapus-akun">
                    <Trash size={18} aria-hidden="true" />
                    <span className="tane-cell-body"><span className="tane-cell-title">Hapus akun</span></span>
                    <CaretRight size={15} style={{ color: 'var(--t-tertiary)' }} aria-hidden="true" />
                  </a>
                  <button type="button" className="tane-cell tane-cell-destructive" onClick={() => setPanel('signout')}>
                    <SignOut size={18} aria-hidden="true" />
                    <span className="tane-cell-body"><span className="tane-cell-title">Keluar dari akun</span></span>
                  </button>
                </>
              ) : onExitPractice ? (
                <button type="button" className="tane-cell tane-cell-destructive" onClick={onExitPractice}>
                  <SignOut size={18} aria-hidden="true" />
                  <span className="tane-cell-body">
                    <span className="tane-cell-title">Akhiri latihan</span>
                    <span className="tane-cell-sub">Kembali ke halaman masuk Tane</span>
                  </span>
                </button>
              ) : null}
            </div>
          </section>

          </>}
          {category==='Alat'&&<>
            <Devices pots={pots} devices={devices} deviceError={deviceError}/>
            <div className="tane-group">              <a className="tane-cell" href="#ekosistem">
                <span className="tane-glyph" style={{ background: 'var(--t-tint)' }}><Package size={17} weight="bold" aria-hidden="true" /></span>
                <span className="tane-cell-body">
                  <span className="tane-cell-title">Produk, QR & transfer</span>
                  <span className="tane-cell-sub">{signedIn ? `${account.products.length} produk terdaftar` : 'Aktivasi perangkat dan kepemilikan'}</span>
                </span>
                <CaretRight size={15} style={{ color: 'var(--t-tertiary)' }} aria-hidden="true" />
              </a>
</div>
          </>}
          {category==='Keamanan'&&<>
          {/* Signed-in Security, Alerts & Operator */}
          {signedIn && client && (
            <section className="tane-arrive tane-arrive-3" aria-label="Keamanan dan peringatan">
              <div className="tane-section-head">
                <h2 className="tane-footnote" style={{ margin: 0, fontWeight: 600, textTransform: 'uppercase', letterSpacing: '0.04em' }}>
                  Keamanan & peringatan
                </h2>
              </div>
              <div className="tane-group">
                <a className="tane-cell" href="#pengaturan-peringatan">
                  <span className="tane-glyph" style={{ background: 'var(--t-warn)' }}><Bell size={17} weight="bold" aria-hidden="true" /></span>
                  <span className="tane-cell-body">
                    <span className="tane-cell-title">Peringatan</span>
                    <span className="tane-cell-sub">Email saat tanaman kering atau sensor hening</span>
                  </span>
                  <CaretRight size={15} style={{ color: 'var(--t-tertiary)' }} aria-hidden="true" />
                </a>

                <button type="button" className="tane-cell" onClick={() => setPanel('security')}>
                  <span className="tane-glyph" style={{ background: 'var(--t-tint)' }}><ShieldCheck size={17} weight="bold" aria-hidden="true" /></span>
                  <span className="tane-cell-body">
                    <span className="tane-cell-title">Keamanan & 2FA</span>
                    <span className="tane-cell-sub">Autentikator, kode pemulihan, dan sesi aktif</span>
                  </span>
                  <CaretRight size={15} style={{ color: 'var(--t-tertiary)' }} aria-hidden="true" />
                </button>

                <button type="button" className="tane-cell" onClick={() => setPanel('products')}>
                  <span className="tane-glyph" style={{ background: 'var(--t-water)' }}><Package size={17} weight="bold" aria-hidden="true" /></span>
                  <span className="tane-cell-body">
                    <span className="tane-cell-title">Pemulihan produk</span>
                    <span className="tane-cell-sub">Kelola klaim kepemilikan perangkat</span>
                  </span>
                  <CaretRight size={15} style={{ color: 'var(--t-tertiary)' }} aria-hidden="true" />
                </button>

                {account.roles.includes('operator') && (
                  <button type="button" className="tane-cell" onClick={() => setPanel('operator')}>
                    <span className="tane-glyph" style={{ background: 'var(--t-secondary)' }}><Wrench size={17} weight="bold" aria-hidden="true" /></span>
                    <span className="tane-cell-body">
                      <span className="tane-cell-title">Operator</span>
                      <span className="tane-cell-sub">Antrean kasus poin, pemulihan, dan registri</span>
                    </span>
                    <CaretRight size={15} style={{ color: 'var(--t-tertiary)' }} aria-hidden="true" />
                  </button>
                )}
              </div>
            </section>
          )}

          </>}
          {category==='Tampilan'&&<>
          {/* Tampilan (AppearancePicker) */}
          <section className="tane-arrive tane-arrive-2" aria-label="Tampilan">
            <div className="tane-section-head">
              <h2 className="tane-footnote" style={{ margin: 0, fontWeight: 600, textTransform: 'uppercase', letterSpacing: '0.04em' }}>
                Tampilan
              </h2>
            </div>
            <div className="tane-group">
              <AppearancePicker />
              <MotionPreference />
            </div>
            <p className="tane-group-footer">Otomatis mengikuti pengaturan terang atau gelap perangkat Anda.</p>
          </section>


          </>}
          {category==='Tentang'&&<>
          {/* Tentang Tane + Replay Introduction */}
          <section className="tane-arrive tane-arrive-4" aria-label="Tentang Tane">
            <div className="tane-section-head">
              <h2 className="tane-footnote" style={{ margin: 0, fontWeight: 600, textTransform: 'uppercase', letterSpacing: '0.04em' }}>
                Tentang Tane
              </h2>
            </div>
            <div className="tane-group">
              <button type="button" className="tane-cell" onClick={onOpenIntro}>
                <span className="tane-glyph" style={{ background: 'var(--t-tint)' }}><Play size={15} weight="fill" aria-hidden="true" /></span>
                <span className="tane-cell-body">
                  <span className="tane-cell-title">Putar perkenalan</span>
                  <span className="tane-cell-sub">Sapa lagi Nagi dan Ritsu di kebun Tane</span>
                </span>
                <CaretRight size={15} style={{ color: 'var(--t-tertiary)' }} aria-hidden="true" />
              </button>
              <a className="tane-cell" href="#">
                <span className="tane-cell-body"><span className="tane-cell-title">Beranda Tane</span></span>
                <CaretRight size={15} aria-hidden="true" />
              </a>
              <a className="tane-cell" href="/privasi.html">
                <span className="tane-glyph" style={{ background: 'var(--t-secondary)' }}><Info size={16} aria-hidden="true" /></span>
                <span className="tane-cell-body"><span className="tane-cell-title">Kebijakan privasi</span></span>
                <CaretRight size={15} style={{ color: 'var(--t-tertiary)' }} aria-hidden="true" />
              </a>
              <div className="tane-cell">
                <span className="tane-cell-body"><span className="tane-cell-title">Versi</span></span>
                <span className="tane-cell-value">Tane Web · {version}</span>
              </div>
            </div>
          </section>


          </>}
        </div>
      </div>
      {/* Modal: Edit Profile (AvatarEditor + DisplayNameEditor) */}
      <Dialog open={panel === 'profile'} onOpenChange={open => { if (!open) setPanel(null) }}>
        <DialogContent showCloseButton={false} style={{ maxWidth: '30rem', borderRadius: '1.5rem' }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
            <DialogTitle className="tane-title3">Profil Anda</DialogTitle>
            <button type="button" className="icon-button" aria-label="Tutup" onClick={() => setPanel(null)}><X size={18} aria-hidden="true" /></button>
          </div>
          <DialogDescription className="tane-footnote">Foto dan nama panggilan yang dipakai Nagi untuk menyapa Anda.</DialogDescription>
          {signedIn && identity && client && (
            <div style={{ display: 'grid', gap: '1.1rem', marginTop: '0.75rem' }}>
              <AvatarEditor />
              <div>
                <div className="tane-footnote" style={{ marginBottom: '0.35rem', fontWeight: 600 }}>Nama tampilan</div>
                <DisplayNameEditor name={identity.name} onSave={async next => { await client.updateDisplayName(next); await account.refresh() }} />
              </div>
              <div className="tane-footnote">Email: <strong>{identity.email}</strong></div>
            </div>
          )}
        </DialogContent>
      </Dialog>

      {/* Modal: Security & 2FA */}
      <Dialog open={panel === 'security'} onOpenChange={open => { if (!open) setPanel(null) }}>
        <DialogContent showCloseButton={false} style={{ maxWidth: '38rem', maxHeight: '85dvh', overflowY: 'auto', borderRadius: '1.5rem' }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
            <DialogTitle className="tane-title3">Keamanan & 2FA</DialogTitle>
            <button type="button" className="icon-button" aria-label="Tutup" onClick={() => setPanel(null)}><X size={18} aria-hidden="true" /></button>
          </div>
          <DialogDescription className="tane-footnote">Kelola verifikasi dua langkah, kode pemulihan, dan sesi perangkat.</DialogDescription>
          {signedIn && client && (
            <div style={{ display: 'grid', gap: '1.25rem', marginTop: '0.75rem' }}>
              <ProductSecurity client={client} onChanged={() => void account.refresh()} />
              <ProductRecoveryCodes client={client} />
            </div>
          )}
        </DialogContent>
      </Dialog>

      {/* Modal: Products & Recovery */}
      <Dialog open={panel === 'products'} onOpenChange={open => { if (!open) setPanel(null) }}>
        <DialogContent showCloseButton={false} style={{ maxWidth: '38rem', maxHeight: '85dvh', overflowY: 'auto', borderRadius: '1.5rem' }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
            <DialogTitle className="tane-title3">Produk & pemulihan</DialogTitle>
            <button type="button" className="icon-button" aria-label="Tutup" onClick={() => setPanel(null)}><X size={18} aria-hidden="true" /></button>
          </div>
          <DialogDescription className="tane-footnote">Daftar produk terdaftar dan permintaan pemulihan kepemilikan.</DialogDescription>
          {signedIn && client && (
            <div style={{ display: 'grid', gap: '1.1rem', marginTop: '0.75rem' }}>
              <ProductAccount />
              <ProductRecovery client={client} />
            </div>
          )}
        </DialogContent>
      </Dialog>

      {/* Modal: Operator Workspace */}
      <Dialog open={panel === 'operator'} onOpenChange={open => { if (!open) setPanel(null) }}>
        <DialogContent showCloseButton={false} style={{ maxWidth: '46rem', maxHeight: '85dvh', overflowY: 'auto', borderRadius: '1.5rem' }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
            <DialogTitle className="tane-title3">Ruang operator</DialogTitle>
            <button type="button" className="icon-button" aria-label="Tutup" onClick={() => setPanel(null)}><X size={18} aria-hidden="true" /></button>
          </div>
          <DialogDescription className="tane-footnote">Antrean peninjauan operator Tane (memerlukan 2FA aktif).</DialogDescription>
          {signedIn && client && account.roles.includes('operator') && (
            <div style={{ marginTop: '0.65rem' }}>
              <OperatorWorkspace client={client} />
            </div>
          )}
        </DialogContent>
      </Dialog>

      {/* Modal: Confirm Sign Out */}
      <Dialog open={panel === 'signout'} onOpenChange={open => { if (!open) setPanel(null) }}>
        <DialogContent style={{ maxWidth: '24rem', borderRadius: '1.5rem' }}>
          <DialogTitle className="tane-title3">Keluar dari akun?</DialogTitle>
          <DialogDescription className="tane-subhead">
            Pot dan data sensor tetap tersimpan aman di akun Anda. Anda bisa masuk lagi kapan saja.
          </DialogDescription>
          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.5rem', marginTop: '0.85rem' }}>
            <button type="button" className="tane-btn tane-btn-plain" onClick={() => setPanel(null)}>Batal</button>
            <button
              type="button"
              className="tane-btn tane-btn-warn"
              onClick={() => { setPanel(null); void account.signOut(); location.hash = '#masuk' }}
            >
              Keluar
            </button>
          </div>
        </DialogContent>
      </Dialog>
    </div>
  )
}
