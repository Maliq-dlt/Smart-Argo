import { useEffect, useState } from 'react'
import {
  Bell,
  Broadcast,
  CaretRight,
  Check,
  GitDiff,
  Info,
  LinkSimple,
  Package,
  Plant,
  Play,
  ShieldCheck,
  SignOut,
  Sun,
  TerminalWindow,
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
import { SINAR } from '../../lib/taneDomain'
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
import { Nagi } from './Mascots'

const APPEARANCE_OPTIONS: { id: AppearanceChoice; label: string }[] = [
  { id: 'auto', label: 'Otomatis' },
  { id: 'light', label: 'Terang' },
  { id: 'dark', label: 'Gelap' },
]

/** Mini phone preview matching Android Appearance.kt (3 cards: Otomatis split, Terang, Gelap). */
function ThemePreview({ choice, active }: { choice: AppearanceChoice; active: boolean }) {
  return (
    <svg
      width="68"
      height="92"
      viewBox="0 0 68 92"
      aria-hidden="true"
      style={{
        borderRadius: 12,
        border: active ? '2px solid var(--t-tint)' : '1px solid var(--t-separator)',
        boxShadow: active ? '0 2px 10px var(--t-shadow)' : 'none',
        transition: 'border-color 220ms cubic-bezier(0.22, 1, 0.36, 1)',
      }}
    >
      <defs>
        <clipPath id={`clip-half-${choice}`}>
          <rect x="34" y="0" width="34" height="92" />
        </clipPath>
      </defs>
      {/* Base light or dark screen */}
      <rect width="68" height="92" rx="10" fill={choice === 'dark' ? '#111210' : '#ecefe7'} />
      <rect x="8" y="12" width="24" height="5" rx="2.5" fill={choice === 'dark' ? '#eceeec' : '#18211b'} opacity="0.8" />
      <rect x="8" y="24" width="52" height="32" rx="7" fill={choice === 'dark' ? '#1a1b19' : '#fbfcf9'} stroke={choice === 'dark' ? '#383a36' : 'rgba(24,33,27,0.12)'} />
      <rect x="14" y="32" width="22" height="8" rx="4" fill={choice === 'dark' ? '#b4c4a4' : '#2f5a3c'} />
      <rect x="14" y="44" width="36" height="4" rx="2" fill={choice === 'dark' ? '#7a8177' : '#8a948c'} />
      <rect x="8" y="62" width="24" height="22" rx="6" fill={choice === 'dark' ? '#1a1b19' : '#fbfcf9'} />
      <rect x="36" y="62" width="24" height="22" rx="6" fill={choice === 'dark' ? '#1a1b19' : '#fbfcf9'} />

      {/* Right dark half for Otomatis */}
      {choice === 'auto' && (
        <g clipPath={`url(#clip-half-${choice})`}>
          <rect width="68" height="92" rx="10" fill="#111210" />
          <rect x="8" y="12" width="24" height="5" rx="2.5" fill="#eceeec" opacity="0.8" />
          <rect x="8" y="24" width="52" height="32" rx="7" fill="#1a1b19" stroke="#383a36" />
          <rect x="14" y="32" width="22" height="8" rx="4" fill="#b4c4a4" />
          <rect x="14" y="44" width="36" height="4" rx="2" fill="#7a8177" />
          <rect x="8" y="62" width="24" height="22" rx="6" fill="#1a1b19" />
          <rect x="36" y="62" width="24" height="22" rx="6" fill="#1a1b19" />
        </g>
      )}
    </svg>
  )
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
            onClick={() => { setChoice(opt.id); applyAppearance(opt.id, true) }}
          >
            <ThemePreview choice={opt.id} active={active} />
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
  playground: boolean
  onOpenWallet: () => void
  onOpenIntro: () => void
  onOpenProof: () => void
  onExitPractice?: () => void
}

/**
 * 1:1 port of android/app/src/main/java/id/smartagro/app/AccountScreens.kt + Appearance.kt
 * (iOS Settings inset-grouped list, 2-column layout on desktop, full Profile/Security/Operator modals).
 */
export default function AccountSettingsScreen({
  playground,
  onOpenWallet,
  onOpenIntro,
  onOpenProof,
  onExitPractice,
}: AccountSettingsScreenProps) {
  const account = useAccount()
  const [panel, setPanel] = useState<'profile' | 'security' | 'products' | 'operator' | 'signout' | null>(null)
  const signedIn = account.signedIn && Boolean(account.identity)
  const identity = account.identity
  const client = account.client

  return (
    <div className="tane-screen" aria-label="Akun">
      <header className="tane-header tane-arrive">
        <div className="tane-header-text">
          <h1 className="tane-large-title" style={{ margin: 0 }}>Akun</h1>
          <p className="tane-subhead" style={{ margin: 0 }}>
            {signedIn ? 'Profil, keamanan, tampilan, dan perangkat Anda.' : 'Mode latihan · masuk untuk menyimpan pot dan Sinar.'}
          </p>
        </div>
      </header>

      <div className="tane-account-grid">
        {/* Left Column: Identity + Products/Sinar + Alerts */}
        <div style={{ display: 'grid', gap: '1.15rem' }}>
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

          {/* Products & Sinar */}
          <section className="tane-arrive tane-arrive-2" aria-label="Produk dan hadiah">
            <div className="tane-section-head">
              <h2 className="tane-footnote" style={{ margin: 0, fontWeight: 600, textTransform: 'uppercase', letterSpacing: '0.04em' }}>
                Produk & hadiah
              </h2>
            </div>
            <div className="tane-group">
              <button type="button" className="tane-cell" onClick={onOpenWallet}>
                <span className="tane-glyph" style={{ background: 'var(--t-sun)' }}><Sun size={17} weight="fill" aria-hidden="true" /></span>
                <span className="tane-cell-body">
                  <span className="tane-cell-title">Dompet {SINAR.NAME}</span>
                  <span className="tane-cell-sub">{signedIn ? 'Energi surya, halving, dan penukaran' : 'Lihat contoh cara kerja energi surya'}</span>
                </span>
                {!signedIn && <span className="tane-cell-value">Contoh</span>}
                <CaretRight size={15} style={{ color: 'var(--t-tertiary)' }} aria-hidden="true" />
              </button>

              <a className="tane-cell" href="#ekosistem">
                <span className="tane-glyph" style={{ background: 'var(--t-tint)' }}><Package size={17} weight="bold" aria-hidden="true" /></span>
                <span className="tane-cell-body">
                  <span className="tane-cell-title">Produk, QR & transfer</span>
                  <span className="tane-cell-sub">{signedIn ? `${account.products.length} produk terdaftar` : 'Aktivasi perangkat dan kepemilikan'}</span>
                </span>
                <CaretRight size={15} style={{ color: 'var(--t-tertiary)' }} aria-hidden="true" />
              </a>

              <button type="button" className="tane-cell" onClick={onOpenProof}>
                <span className="tane-glyph" style={{ background: 'var(--t-water)' }}><LinkSimple size={17} weight="bold" aria-hidden="true" /></span>
                <span className="tane-cell-body">
                  <span className="tane-cell-title">Bukti kepemilikan</span>
                  <span className="tane-cell-sub">Rekam jejak hash dan catatan sesi</span>
                </span>
                <CaretRight size={15} style={{ color: 'var(--t-tertiary)' }} aria-hidden="true" />
              </button>
            </div>
          </section>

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
        </div>

        {/* Right Column: Tampilan + Web Tools + About + Exit/Delete */}
        <div style={{ display: 'grid', gap: '1.15rem' }}>
          {/* Tampilan (AppearancePicker) */}
          <section className="tane-arrive tane-arrive-2" aria-label="Tampilan">
            <div className="tane-section-head">
              <h2 className="tane-footnote" style={{ margin: 0, fontWeight: 600, textTransform: 'uppercase', letterSpacing: '0.04em' }}>
                Tampilan
              </h2>
            </div>
            <div className="tane-group">
              <AppearancePicker />
            </div>
            <p className="tane-group-footer">Otomatis mengikuti pengaturan terang atau gelap perangkat Anda.</p>
          </section>

          {/* Web Simulator Tools (when playground enabled) */}
          {playground && (
            <section className="tane-arrive tane-arrive-3" aria-label="Alat simulasi web">
              <div className="tane-section-head">
                <h2 className="tane-footnote" style={{ margin: 0, fontWeight: 600, textTransform: 'uppercase', letterSpacing: '0.04em' }}>
                  Alat simulasi web
                </h2>
              </div>
              <div className="tane-group">
                <a className="tane-cell" href="#simulasi">
                  <span className="tane-glyph" style={{ background: 'var(--t-tint)' }}><Plant size={16} aria-hidden="true" /></span>
                  <span className="tane-cell-body"><span className="tane-cell-title">Ruang tanam</span><span className="tane-cell-sub">Mode perjalanan tanam & eksperimen</span></span>
                  <CaretRight size={15} style={{ color: 'var(--t-tertiary)' }} aria-hidden="true" />
                </a>
                <a className="tane-cell" href="#bandingkan">
                  <span className="tane-glyph" style={{ background: 'var(--t-water)' }}><GitDiff size={16} aria-hidden="true" /></span>
                  <span className="tane-cell-body"><span className="tane-cell-title">Bandingkan sesi</span><span className="tane-cell-sub">Dua riwayat simulasi berdampingan</span></span>
                  <CaretRight size={15} style={{ color: 'var(--t-tertiary)' }} aria-hidden="true" />
                </a>
                <a className="tane-cell" href="#terminal">
                  <span className="tane-glyph" style={{ background: 'var(--t-secondary)' }}><TerminalWindow size={16} aria-hidden="true" /></span>
                  <span className="tane-cell-body"><span className="tane-cell-title">Terminal</span><span className="tane-cell-sub">Kejadian dan alasan setiap keputusan</span></span>
                  <CaretRight size={15} style={{ color: 'var(--t-tertiary)' }} aria-hidden="true" />
                </a>
                <a className="tane-cell" href="#perangkat">
                  <span className="tane-glyph" style={{ background: 'var(--t-sun)' }}><Broadcast size={16} aria-hidden="true" /></span>
                  <span className="tane-cell-body"><span className="tane-cell-title">Status perangkat</span><span className="tane-cell-sub">Periksa paket sensor dari berkas JSON</span></span>
                  <CaretRight size={15} style={{ color: 'var(--t-tertiary)' }} aria-hidden="true" />
                </a>
              </div>
            </section>
          )}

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
              <a className="tane-cell" href="/privasi.html">
                <span className="tane-glyph" style={{ background: 'var(--t-secondary)' }}><Info size={16} aria-hidden="true" /></span>
                <span className="tane-cell-body"><span className="tane-cell-title">Kebijakan privasi</span></span>
                <CaretRight size={15} style={{ color: 'var(--t-tertiary)' }} aria-hidden="true" />
              </a>
              <div className="tane-cell">
                <span className="tane-cell-body"><span className="tane-cell-title">Versi</span></span>
                <span className="tane-cell-value">Tane Web · 0.1.1</span>
              </div>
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
