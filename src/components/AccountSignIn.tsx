import { prefersStill } from '../lib/motionPreference'
import { Eye, EyeSlash, GoogleLogo } from '@phosphor-icons/react'
import { useEffect, useId, useLayoutEffect, useRef, useState, type KeyboardEvent, type ReactNode, type SyntheticEvent } from 'react'
import EmailCodeStep from './EmailCodeStep'
import TurnstileWidget from './TurnstileWidget'
import { Nagi } from './tane/Mascots'
import { turnstileSiteKey } from '../lib/productAccountClient'
import { signupGuide, type Face, type SignupField } from '../lib/taneDomain'
import { DISPLAY_NAME_MAX, checkSignup } from '../lib/signupForm'

export type GuardMood = 'idle' | 'busy' | 'error' | 'welcome'
type Mode = 'signin' | 'signup'
/** GoTrue's own minimum for new passwords (supabase/config.toml and the hosted Auth settings). */
const NEW_PASSWORD_MIN = 10

let ruler: CanvasRenderingContext2D | null = null
/** Where the caret sits across the input, -1 (left edge) to 1 (right edge), so Nagi reads along. */
function caretAt(input: HTMLInputElement) {
  ruler ??= document.createElement('canvas').getContext('2d')
  if (!ruler) return 0
  const style = getComputedStyle(input)
  ruler.font = `${style.fontWeight} ${style.fontSize} ${style.fontFamily}`
  const text = input.value.slice(0, input.selectionEnd ?? input.value.length)
  const x = parseFloat(style.paddingLeft) + ruler.measureText(text).width - input.scrollLeft
  return Math.max(-1, Math.min(1, (x / Math.max(1, input.clientWidth)) * 2 - 1))
}

/** Smooth grid-row collapse so switching Masuk <-> Daftar never snaps or jumps. */
function Collapse({ open, tight, children }: { open: boolean; tight?: boolean; children: ReactNode }) {
  return <div className="collapse" data-open={open || undefined} data-tight={tight || undefined}><div>{children}</div></div>
}

/** Eases the card to its new height when the view changes (form, email code, second factor). */
function useHeightMorph(view: string) {
  const box = useRef<HTMLDivElement>(null), seen = useRef(0), was = useRef(view), run = useRef<Animation | null>(null)
  useEffect(() => {
    const el = box.current!
    seen.current = el.offsetHeight
    const watch = new ResizeObserver(() => { seen.current = el.offsetHeight })
    watch.observe(el)
    return () => watch.disconnect()
  }, [])
  useLayoutEffect(() => {
    if (was.current === view) return
    was.current = view
    const el = box.current!, from = seen.current
    run.current?.cancel()
    const to = el.offsetHeight
    if (from === to || prefersStill()) return
    run.current = el.animate([{ height: `${from}px` }, { height: `${to}px` }], { duration: 380, easing: 'cubic-bezier(0.22, 1, 0.36, 1)' })
  }, [view])
  return box
}

interface Props {
  mood: GuardMood
  google: boolean | null
  mfaStep: boolean
  codeEmail: string | null
  codeWait: number
  notice: { error: boolean; text: string } | null
  existing: { email: string } | null
  onVerifyEmail: (code: string) => Promise<void>
  onResendEmail: (captchaToken?: string) => Promise<void>
  onChangeEmail: () => void
  onGoogle: () => void
  onPassword: (email: string, password: string, signup: boolean, name?: string, captchaToken?: string) => Promise<void>
  onCode: (code: string) => Promise<void>
  onCancelCode: () => void
  onRecoveryCode?: (code: string) => Promise<void>
  onForgot?: (email: string, captchaToken?: string) => Promise<void>
  onGuest?: () => void
}

/**
 * Tane 1:1 Auth form guided by Nagi (AuthScreens.kt):
 * - Nagi peeks above the form, tracks caret on name/email, covers eyes on password (Hidden),
 *   and peeks playfully when the eye toggle shows the password (Peek).
 * - Keeps all accessibility labels, smooth Collapse/useHeightMorph, and 10-box password meter.
 */
export default function AccountSignIn({
  mood, google, mfaStep, codeEmail, codeWait, notice, existing,
  onVerifyEmail, onResendEmail, onChangeEmail, onGoogle, onPassword,
  onCode, onCancelCode, onRecoveryCode, onForgot, onGuest,
}: Props) {
  const [mode, setMode] = useState<Mode>('signin')
  const [recovering, setRecovering] = useState(false)
  const [name, setName] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [confirm, setConfirm] = useState('')
  const [showPass, setShowPass] = useState(false)
  const [otp, setOtp] = useState('')
  const [captchaToken, setCaptchaToken] = useState<string | null>(null)
  const [captchaReset, setCaptchaReset] = useState(0)
  const [field, setField] = useState<SignupField>('none')
  const [caret, setCaret] = useState(0)
  const tabs = useRef<Record<Mode, HTMLButtonElement | null>>({ signin: null, signup: null })
  const secret = useRef<HTMLInputElement>(null)
  const id = useId(), hint = `${id}-hint`

  const [sad, setSad] = useState(mood === 'error')
  const [lastMood, setLastMood] = useState(mood)
  if (mood !== lastMood) { setLastMood(mood); setSad(mood === 'error') }
  const shown: GuardMood = mood === 'error' && !sad ? 'idle' : mood

  const [lastNotice, setLastNotice] = useState(notice)
  if (notice && notice !== lastNotice) setLastNotice(notice)

  const [lastExisting, setLastExisting] = useState(existing)
  if (existing !== lastExisting) {
    setLastExisting(existing)
    if (existing) { setMode('signin'); setEmail(existing.email); setPassword(''); setConfirm(''); setSad(false) }
  }
  useEffect(() => { if (existing) secret.current?.focus() }, [existing])

  const focus = (value: SignupField) => ({ onFocus: () => setField(value), onBlur: () => setField('none') })
  const follow = (event: SyntheticEvent<HTMLInputElement>) => setCaret(caretAt(event.currentTarget))
  const signup = mode === 'signup'
  const short = signup && password.length < NEW_PASSWORD_MIN
  const mismatch = signup && confirm.length > 0 && confirm !== password
  const needsCaptcha = Boolean(turnstileSiteKey) && !captchaToken
  const blocked = short || mismatch || needsCaptcha
  const passState = signup && password ? (short ? 'bad' : 'ok') : undefined
  const confirmState = signup && confirm ? (mismatch ? 'bad' : 'ok') : undefined
  const busy = mood === 'busy'
  const view = codeEmail ? 'code' : mfaStep ? 'mfa' : 'form'
  const card = useHeightMorph(view)

  const readyToSignup = signup && name.trim().length > 0 && email.includes('@') && password.length >= NEW_PASSWORD_MIN && confirm === password
  const guide = signupGuide(field, showPass, shown === 'error', short && password.length > 0, mismatch, readyToSignup)

  let nagiFace: Face = guide.face
  let nagiLine = guide.line
  if (shown === 'busy') { nagiFace = 'focus'; nagiLine = 'Sebentar, aku periksa dulu…' }
  else if (shown === 'welcome') { nagiFace = 'happy'; nagiLine = 'Asyik, selamat datang di Tane!' }
  else if (codeEmail) { nagiFace = shown === 'error' ? 'worried' : 'focus'; nagiLine = shown === 'error' ? 'Kodenya belum cocok. Coba cek lagi, ya.' : 'Hampir selesai! Masukkan kode 6 angka dari email Anda.' }
  else if (mfaStep) { nagiFace = shown === 'error' ? 'worried' : 'hidden'; nagiLine = 'Masukkan kode autentikator supaya akun tetap aman.' }
  else if (!signup && field === 'none' && shown !== 'error') {
    nagiFace = 'neutral'
    nagiLine = 'Halo, aku Nagi. Masuk untuk melihat semua pot dan Sinar Anda.'
  }

  const nagiLook = shown === 'busy' ? 0.5 : (field === 'name' || field === 'email') ? caret * 0.85 : null
  const nagiLookY = (field === 'name' || field === 'email') ? 0.65 : null

  const pick = (next: Mode) => { setMode(next); setSad(false); tabs.current[next]?.focus() }
  const arrows = (event: KeyboardEvent) => { if (event.key === 'ArrowLeft' || event.key === 'ArrowRight') { event.preventDefault(); pick(signup ? 'signin' : 'signup') } }
  const flow = signup || Boolean(codeEmail)
  const steps: [string, boolean][] = [[flow ? 'Daftar' : 'Masuk', true], ['Verifikasi', flow], ['Siapkan pot', true], ['Amankan akun dengan 2FA', true]]

  return (
    <div className="signin" ref={card} style={{ gridTemplateColumns: 'minmax(0, 1fr)', gap: '0.9rem' }}>
      {/* Nagi peeking guide banner (exact Android AuthScreens.kt feel) */}
      <div className="tane-nagi-bubble" style={{ alignItems: 'center', padding: '0.75rem 1rem' }}>
        <div style={{ flex: 'none' }}>
          <Nagi width={74} face={nagiFace} look={nagiLook} lookY={nagiLookY} interactive draggable={false} />
        </div>
        <p className="tane-subhead" aria-hidden="true" style={{ color: 'var(--t-ink)', margin: 0 }}>{nagiLine}</p>
      </div>

      <div className="signin-body">
        <Collapse open={Boolean(notice)}>
          {lastNotice && <p className="entry-notice" role={notice ? (notice.error ? 'alert' : 'status') : undefined}>{lastNotice.text}</p>}
        </Collapse>
        <h3 key={view} className="tane-title2" style={{ margin: '0 0 0.25rem' }}>
          {codeEmail ? 'Masukkan kode dari email' : mfaStep ? 'Satu langkah lagi' : signup ? 'Buat akun Tane' : 'Masuk ke Tane'}
        </h3>

        {codeEmail ? (
          <EmailCodeStep email={codeEmail} busy={busy} waitSeconds={codeWait} onVerify={onVerifyEmail} onResend={onResendEmail} onBack={onChangeEmail} />
        ) : mfaStep ? (
          <form onSubmit={event => { event.preventDefault(); void (recovering && onRecoveryCode ? onRecoveryCode(otp) : onCode(otp)).finally(() => setOtp('')) }}>
            <fieldset className="signin-fields" disabled={busy}>
              <legend className="sr-only">Verifikasi dua langkah</legend>
              {recovering ? (
                <>
                  <p>Masukkan salah satu kode pemulihan. Kode hanya berlaku sekali.</p>
                  <label className="miro-field">
                    <span>Kode pemulihan</span>
                    <input autoComplete="off" autoCapitalize="characters" required pattern="[0-9A-Fa-f]{4}[\s-]?[0-9A-Fa-f]{4}[\s-]?[0-9A-Fa-f]{4}" maxLength={16} value={otp} {...focus('password')} onChange={e => { setOtp(e.target.value); setSad(false) }} />
                  </label>
                </>
              ) : (
                <>
                  <p>Masukkan kode 6 angka dari aplikasi autentikator Anda.</p>
                  <label className="miro-field">
                    <span>Kode autentikator</span>
                    <input inputMode="numeric" autoComplete="one-time-code" required pattern="\d{6}" maxLength={6} value={otp} {...focus('password')} onChange={e => { setOtp(e.target.value.replace(/\D/g, '')); setSad(false) }} />
                  </label>
                </>
              )}
              <div className="miro-actions-row">
                <button className="button primary" type="submit">Verifikasi</button>
                <button className="button" type="button" onClick={() => { setOtp(''); setRecovering(false); onCancelCode() }}>Batal</button>
              </div>
              {onRecoveryCode && (
                <small className="signin-switch">
                  <button type="button" className="link-button" onClick={() => { setOtp(''); setRecovering(r => !r) }}>
                    {recovering ? 'Pakai kode autentikator' : 'Autentikator hilang? Pakai kode pemulihan'}
                  </button>
                </small>
              )}
            </fieldset>
          </form>
        ) : (
          <>
            <p className="signin-lede">Satu akun untuk pot, data sensor, dan Sinar Anda.</p>
            <div className="signin-quick">
              <Collapse open={google === true}>
                <button className="button primary signin-google" type="button" disabled={busy} onClick={onGoogle}>
                  <GoogleLogo weight="bold" aria-hidden="true" />Lanjut dengan Google
                </button>
              </Collapse>
              {onGuest && (
                <button className="button signin-guest" type="button" disabled={busy} onClick={onGuest}>
                  Coba tanpa akun
                </button>
              )}
            </div>
            {(google || onGuest) && (
              <small className="signin-note">
                {google ? 'Akun Google dibuat otomatis saat pertama masuk. ' : ''}
                {onGuest ? 'Mode latihan menyimpan data contoh di browser ini.' : ''}
              </small>
            )}
            <div className="signin-or"><span>{google || onGuest ? 'atau pakai email' : 'Pakai email'}</span></div>
            <div className="signin-mode" role="tablist" aria-label="Masuk atau daftar" data-mode={mode}>
              <button ref={el => { tabs.current.signin = el }} type="button" role="tab" id={`${id}-signin`} aria-selected={!signup} aria-controls={`${id}-form`} tabIndex={signup ? -1 : 0} onClick={() => pick('signin')} onKeyDown={arrows}>Masuk</button>
              <button ref={el => { tabs.current.signup = el }} type="button" role="tab" id={`${id}-signup`} aria-selected={signup} aria-controls={`${id}-form`} tabIndex={signup ? 0 : -1} onClick={() => pick('signup')} onKeyDown={arrows}>Daftar</button>
            </div>
            <form
              id={`${id}-form`}
              role="tabpanel"
              aria-labelledby={`${id}-${mode}`}
              onSubmit={event => {
                event.preventDefault()
                const check = signup ? checkSignup({ name, password, confirm }) : null
                if (blocked || (check && !check.ok)) return
                const token = captchaToken ?? undefined
                void onPassword(email.trim(), password, signup, check?.ok ? check.name : undefined, token).finally(() => {
                  setPassword(''); setConfirm('')
                  if (turnstileSiteKey) setCaptchaReset(n => n + 1)
                })
              }}
            >
              <fieldset className="signin-fields" disabled={busy}>
                <legend className="sr-only">{signup ? 'Daftar akun baru' : 'Masuk dengan email'}</legend>
                <Collapse open={signup}>
                  <label className="miro-field">
                    <span>Nama</span>
                    <input
                      required={signup}
                      autoComplete="name"
                      maxLength={DISPLAY_NAME_MAX}
                      pattern=".*[^ ].*"
                      value={name}
                      {...focus('name')}
                      onChange={e => { setName(e.target.value); setSad(false); follow(e) }}
                      onSelect={follow}
                      onKeyUp={follow}
                      onClick={follow}
                    />
                  </label>
                </Collapse>
                <label className="miro-field">
                  <span>Email</span>
                  <input
                    type="email"
                    required
                    autoComplete="email"
                    value={email}
                    {...focus('email')}
                    onChange={e => { setEmail(e.target.value); setSad(false); follow(e) }}
                    onSelect={follow}
                    onKeyUp={follow}
                    onClick={follow}
                  />
                </label>
                <label className="miro-field" data-state={passState}>
                  <span>Kata sandi</span>
                  <div style={{ position: 'relative', display: 'flex', alignItems: 'center' }}>
                    <input
                      ref={secret}
                      type={showPass ? 'text' : 'password'}
                      required
                      minLength={signup ? NEW_PASSWORD_MIN : 1}
                      maxLength={256}
                      autoComplete={signup ? 'new-password' : 'current-password'}
                      aria-describedby={signup ? hint : undefined}
                      value={password}
                      {...focus('password')}
                      onChange={e => { setPassword(e.target.value); setSad(false) }}
                      style={{ width: '100%', paddingRight: '2.6rem' }}
                    />
                    <button
                      type="button"
                      className="icon-button"
                      aria-label={showPass ? 'Sembunyikan kata sandi' : 'Tampilkan kata sandi'}
                      onMouseDown={e => e.preventDefault()}
                      onClick={() => setShowPass(v => !v)}
                      style={{ position: 'absolute', right: '0.25rem', width: '2.1rem', height: '2.1rem', border: 0, background: 'transparent' }}
                    >
                      {showPass ? <EyeSlash size={18} aria-hidden="true" /> : <Eye size={18} aria-hidden="true" />}
                    </button>
                  </div>
                  <Collapse open={signup}>
                    <span className="pw-meter" aria-hidden="true" data-state={passState}>
                      {Array.from({ length: NEW_PASSWORD_MIN }, (_, i) => <i key={i} data-on={i < password.length || undefined} />)}
                    </span>
                  </Collapse>
                </label>
                <Collapse open={signup}>
                  <label className="miro-field" data-state={confirmState}>
                    <span>Konfirmasi kata sandi</span>
                    <input
                      type={showPass ? 'text' : 'password'}
                      required={signup}
                      maxLength={256}
                      autoComplete="new-password"
                      aria-describedby={hint}
                      value={confirm}
                      {...focus('confirm')}
                      onChange={e => { setConfirm(e.target.value); setSad(false) }}
                    />
                  </label>
                </Collapse>
                <Collapse open={signup} tight>
                  <small id={hint} className="signin-hint" data-ok={!blocked || undefined} data-bad={(short && password.length > 0) || mismatch || undefined}>
                    {short ? `Minimal ${NEW_PASSWORD_MIN} karakter${password ? ` · kurang ${NEW_PASSWORD_MIN - password.length}` : ''}.` : mismatch ? 'Konfirmasi kata sandi belum sama.' : 'Panjang kata sandi sudah cukup.'} Kami kirim kode 6 angka ke email Anda.
                  </small>
                </Collapse>
                {turnstileSiteKey && (
                  <TurnstileWidget siteKey={turnstileSiteKey} action={signup ? 'signup' : 'signin'} resetKey={captchaReset} onToken={setCaptchaToken} />
                )}
                <button className="button primary signin-submit" type="submit" aria-disabled={blocked || undefined} aria-busy={busy || undefined} data-busy={busy || undefined}>
                  {busy ? (signup ? 'Membuat akun…' : 'Memeriksa…') : signup ? 'Buat akun' : 'Masuk'}
                </button>
                {!signup && onForgot && (
                  <button type="button" className="link-button signin-forgot" disabled={needsCaptcha} onClick={() => {
                    const token = captchaToken ?? undefined
                    void onForgot(email.trim(), token).finally(() => { if (turnstileSiteKey) setCaptchaReset(n => n + 1) })
                  }}>
                    Lupa kata sandi?
                  </button>
                )}
                <small className="signin-switch">
                  {signup ? 'Sudah punya akun? ' : 'Belum punya akun? '}
                  <button type="button" className="link-button" onClick={() => pick(signup ? 'signin' : 'signup')}>
                    {signup ? 'Masuk' : 'Daftar sekarang'}
                  </button>
                </small>
              </fieldset>
            </form>
          </>
        )}

        <ol className="signin-steps" aria-label="Langkah memulai">
          {steps.map(([label, on], i) => (
            <li key={i} data-off={on ? undefined : true} aria-current={i === (codeEmail ? 1 : 0) ? 'step' : undefined}>{label}</li>
          ))}
        </ol>
      </div>
    </div>
  )
}
