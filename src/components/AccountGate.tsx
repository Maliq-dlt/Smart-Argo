import { productLink, serialFromSearch } from '../lib/productQr'
import { ArrowLeft } from '@phosphor-icons/react'
import { useEffect, useState } from 'react'
import AccountSignIn, { type GuardMood } from './AccountSignIn'
import BrandMark from './tane/BrandMark'
import { Nagi, Ritsu } from './tane/Mascots'
import { WelcomeGarden, WaterSprout } from './tane/WelcomeGarden'
import ThemeToggle from './ThemeToggle'
import { useAccount } from './accountContext'
import { behindCurtain } from '../lib/curtainSignal'

const back = () => {
  const serial = serialFromSearch(location.search)
  return location.hash === '#ekosistem' && serial ? productLink(serial, location.origin) : `${location.origin}${location.pathname}#statistik`
}

const plain: [RegExp, string][] = [
  [/invalid login credentials/i, 'Email atau kata sandi salah. Belum punya akun? Pilih Daftar.'],
  [/email not confirmed/i, 'Email belum dikonfirmasi. Masukkan kode yang kami kirim, atau pilih Kirim ulang kode.'],
  [/token has expired or is invalid|otp_expired/i, 'Kode salah atau sudah kedaluwarsa. Periksa kodenya, atau pilih Kirim ulang.'],
  [/already registered|already been registered/i, 'Email ini sudah terdaftar. Pilih Masuk.'],
  [/password should be at least|weak password/i, 'Kata sandi terlalu pendek: minimal 10 karakter.'],
  [/rate limit|too many/i, 'Terlalu banyak percobaan. Tunggu sebentar, lalu coba lagi.'],
  [/captcha/i, 'Verifikasi keamanan gagal atau kedaluwarsa. Selesaikan verifikasi lalu coba lagi.'],
  [/signups? not allowed/i, 'Pendaftaran sedang ditutup.'],
]
const friendly = (text: string) => plain.find(([pattern]) => pattern.test(text))?.[1] ?? text

/** Tane Welcome & Auth gate: live WelcomeGarden + Nagi & Ritsu on left, smooth Auth card anchored at top on right. */
export default function AccountGate({ onGuest }: { onGuest?: () => void }) {
  const account = useAccount()
  const client = account.client!
  const { notice, setNotice } = account
  const [pending, setPending] = useState(false)
  const [mfaStep, setMfaStep] = useState(account.mfaPending)
  const [codeEmail, setCodeEmail] = useState<string | null>(null)
  const [codeWait, setCodeWait] = useState(0)
  const [welcome, setWelcome] = useState(false)
  const [existing, setExisting] = useState<{ email: string } | null>(null)
  const [google, setGoogle] = useState<boolean | null>(client.googleKnown)
  const [lookDir, setLookDir] = useState<number | null>(null)
  const [sproutGrowth, setSproutGrowth] = useState(0.75)
  const [sproutDrops, setSproutDrops] = useState(0)

  useEffect(() => {
    let active = true
    client.googleEnabled().then(value => { if (active) setGoogle(value) }, () => { if (active) setGoogle(false) })
    return () => { active = false }
  }, [client])

  function waterHeroSprout() {
    if (matchMedia('(prefers-reduced-motion: reduce)').matches) { setSproutGrowth(1); return }
    const t0 = performance.now()
    const tick = (now: number) => {
      const p = (now - t0) / 800
      if (p < 1) {
        setSproutDrops(p)
        setSproutGrowth(Math.min(1, 0.55 + p * 0.45))
        requestAnimationFrame(tick)
      } else {
        setSproutDrops(0)
        setSproutGrowth(1)
      }
    }
    requestAnimationFrame(tick)
  }

  async function run(action: () => Promise<void>) {
    setPending(true); setNotice(null)
    try { await action() } catch (err) { setNotice({ error: true, text: friendly(err instanceof Error ? err.message : 'Permintaan gagal.') }) }
    finally { setPending(false) }
  }

  async function opened(text: string) {
    setNotice({ error: false, text })
    if (!matchMedia('(prefers-reduced-motion: reduce)').matches) setWelcome(true)
    try { await behindCurtain('Menyiapkan ruang tanam…', account.refresh) } catch (err) { setWelcome(false); throw err }
  }

  const mood: GuardMood = pending ? 'busy' : welcome ? 'welcome' : notice?.error ? 'error' : 'idle'

  return (
    <main id="main" tabIndex={-1} className="entry-gate tane-auth-shell" aria-label="Masuk ke Smart Agro" style={{ padding: 0, display: 'grid', gridTemplateRows: 'auto 1fr', alignItems: 'start', justifyItems: 'stretch' }}>
      <header className="entry-top" style={{ position: 'static', width: 'min(74rem, 100%)', margin: '0 auto', padding: '1rem 1.25rem 0.25rem' }}>
        <a className="entry-home" href="#"><ArrowLeft aria-hidden="true" /><BrandMark size={28} /><span>Tane</span></a>
        <ThemeToggle />
      </header>

      <div className="tane-auth-stage-grid">
        {/* Welcome Garden Hero (1:1 Android Welcome screen) */}
        <section className="tane-welcome-hero" aria-label="Selamat datang di Tane">
          <div className="tane-welcome-copy">
            <div className="tane-welcome-brand">
              <BrandMark size={36} playful />
              <span>Tane</span>
            </div>
            <h1 className="tane-large-title" style={{ margin: 0 }}>Tanaman sehat, tanpa menebak</h1>
            <p className="tane-subhead" style={{ margin: 0, maxWidth: '30ch' }}>
              Tane memberi tahu kapan pot perlu disiram. Nagi mengabari, Ritsu membaca kelembapan, suhu, dan pH tanah.
            </p>
          </div>

          <div className="tane-welcome-garden-wrap">
            <WelcomeGarden onNotice={side => {
              setLookDir(side)
              window.setTimeout(() => setLookDir(null), 1600)
            }} />
            <div className="tane-welcome-pair" style={{ paddingBottom: '1.1rem' }}>
              <Nagi width={132} face={mood === 'welcome' ? 'happy' : 'neutral'} look={lookDir} interactive />
              <Ritsu width={54} face={mood === 'welcome' ? 'happy' : 'neutral'} look={lookDir} interactive onTap={waterHeroSprout} label="Siram tunas bersama Ritsu" />
              <div style={{ marginBottom: '0.2rem' }}>
                <WaterSprout growth={sproutGrowth} drops={sproutDrops} perk={sproutDrops > 0 ? 0.8 : 0} width={34} height={58} />
              </div>
            </div>
          </div>
        </section>

        {/* Smooth top-anchored Auth Card */}
        <div className="entry-card" style={{ width: '100%', maxWidth: 'none', margin: 0 }}>
          <AccountSignIn
            mood={mood}
            google={google}
            mfaStep={mfaStep}
            codeEmail={codeEmail}
            codeWait={codeWait}
            notice={notice}
            existing={existing}
            onGoogle={() => void run(() => client.startGoogle(back()))}
            onGuest={onGuest}
            onPassword={(email, password, signup, name, captchaToken) => run(async () => {
              let result: Awaited<ReturnType<typeof client.authenticate>>
              try { result = await client.authenticate(email, password, signup, back(), name, captchaToken) } catch (err) {
                if (!signup && err instanceof Error && /email not confirmed/i.test(err.message)) { setCodeWait(0); setCodeEmail(email) }
                if (signup && (err as { code?: string }).code === 'email_exists') {
                  setExisting({ email })
                  setNotice({ error: false, text: `Email ini sudah terdaftar, jadi kami arahkan ke Masuk. Lupa kata sandinya? Pilih "Lupa kata sandi?".${google ? ' Dulu mendaftar lewat Google? Pilih "Lanjut dengan Google".' : ''}` })
                  return
                }
                throw err
              }
              if (result === 'mfa') { setMfaStep(true); return }
              if (result === 'confirm') { setCodeWait(60); setCodeEmail(email); setNotice({ error: false, text: 'Kode sudah dikirim ke email Anda.' }); return }
              await opened(signup ? 'Akun siap digunakan. Aktifkan 2FA di Akun sebelum menukar Sinar.' : 'Berhasil masuk.')
            })}
            onVerifyEmail={code => run(async () => {
              const result = await client.verifySignupCode(codeEmail!, code)
              if (result === 'mfa') { setCodeEmail(null); setMfaStep(true); return }
              await opened('Email terverifikasi. Selamat datang!')
            })}
            onResendEmail={captchaToken => run(async () => { await client.resendSignupCode(codeEmail!, captchaToken); setNotice({ error: false, text: 'Kode baru sudah dikirim ke email Anda.' }) })}
            onChangeEmail={() => { setCodeEmail(null); setNotice(null) }}
            onCode={code => run(async () => { await client.verifyMfa(code); await opened('Berhasil masuk.') })}
            onRecoveryCode={code => run(async () => { await client.recoverMfa(code); setMfaStep(false); await opened('Masuk dengan kode pemulihan. Autentikator lama dihapus; aktifkan lagi di Akun. Penukaran dan transfer ditahan 24 jam.') })}
            onForgot={(email, captchaToken) => run(async () => {
              if (!/^[^@\s]+@[^@\s]+$/.test(email)) throw new Error('Isi email akun Anda dulu, lalu pilih Lupa kata sandi.')
              await client.requestPasswordReset(email, back(), captchaToken)
              setNotice({ error: false, text: 'Jika email itu terdaftar, tautan untuk membuat kata sandi baru sudah dikirim. Buka di browser ini.' })
            })}
            onCancelCode={() => { setMfaStep(false); void client.logout().catch(() => undefined) }}
          />
        </div>
      </div>
    </main>
  )
}
