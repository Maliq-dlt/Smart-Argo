import { useEffect, useRef } from 'react'

interface TurnstileApi {
  render(container: HTMLElement, options: {
    sitekey: string
    action?: string
    theme?: 'light' | 'dark' | 'auto'
    callback?: (token: string) => void
    'expired-callback'?: () => void
    'error-callback'?: () => void
  }): string
  reset(widgetId?: string): void
  remove(widgetId?: string): void
}

declare global {
  interface Window {
    turnstile?: TurnstileApi
  }
}

const SCRIPT_SRC = 'https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit'
let loader: Promise<TurnstileApi> | null = null

function loadTurnstile(): Promise<TurnstileApi> {
  if (window.turnstile) return Promise.resolve(window.turnstile)
  loader ??= new Promise<TurnstileApi>((resolve, reject) => {
    const existing = document.querySelector<HTMLScriptElement>(`script[src="${SCRIPT_SRC}"]`)
    const finish = () => (window.turnstile ? resolve(window.turnstile) : reject(new Error('Turnstile unavailable')))
    if (existing) {
      existing.addEventListener('load', finish, { once: true })
      existing.addEventListener('error', () => { loader = null; reject(new Error('Turnstile load failed')) }, { once: true })
      return
    }
    const script = document.createElement('script')
    script.src = SCRIPT_SRC
    script.async = true
    script.defer = true
    script.onload = finish
    script.onerror = () => { loader = null; reject(new Error('Turnstile load failed')) }
    document.head.appendChild(script)
  })
  return loader
}

interface Props {
  siteKey: string
  action: 'signin' | 'signup' | 'reset'
  resetKey: number
  onToken: (token: string | null) => void
}

/** Explicit Cloudflare Turnstile widget (single-use tokens reset after every submit via resetKey). */
export default function TurnstileWidget({ siteKey, action, resetKey, onToken }: Props) {
  const host = useRef<HTMLDivElement>(null)
  const widgetId = useRef<string | null>(null)
  const onTokenRef = useRef(onToken)
  onTokenRef.current = onToken

  useEffect(() => {
    if (!siteKey || !host.current) return
    let active = true
    onTokenRef.current(null)
    void loadTurnstile().then(api => {
      if (!active || !host.current) return
      widgetId.current = api.render(host.current, {
        sitekey: siteKey,
        action,
        theme: 'auto',
        callback: token => onTokenRef.current(token),
        'expired-callback': () => onTokenRef.current(null),
        'error-callback': () => onTokenRef.current(null),
      })
    }).catch(() => { if (active) onTokenRef.current(null) })
    return () => {
      active = false
      if (widgetId.current && window.turnstile) {
        try { window.turnstile.remove(widgetId.current) } catch { /* widget already detached */ }
      }
      widgetId.current = null
    }
  }, [siteKey, action])

  useEffect(() => {
    if (resetKey === 0 || !widgetId.current || !window.turnstile) return
    onTokenRef.current(null)
    try { window.turnstile.reset(widgetId.current) } catch { /* ignore if unmounted */ }
  }, [resetKey])

  if (!siteKey) return null
  return <div ref={host} className="cf-turnstile-slot" style={{ minHeight: 65, display: 'flex', justifyContent: 'center' }} />
}
