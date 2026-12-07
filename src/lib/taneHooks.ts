import { useEffect, useRef, useState } from 'react'

export const NAGI_RATIO = 188 / 174
export const NAGI_PEEK = 0.78
export const RITSU_RATIO = 152 / 190

export type SkyKind = 'day' | 'cloud' | 'rain' | 'dawn' | 'dusk' | 'night' | 'moss'

export const SKY_SPEC: Record<SkyKind, { top: string; bottom: string; light: string }> = {
  day: { top: '#2f6fa8', bottom: '#4f86ba', light: '#fffbf0' },
  cloud: { top: '#55697c', bottom: '#74889a', light: '#e2e7ec' },
  rain: { top: '#3f5163', bottom: '#5e7083', light: '#cdd6df' },
  dawn: { top: '#b5694b', bottom: '#6f7fa6', light: '#ffe6d3' },
  dusk: { top: '#6e4a6e', bottom: '#b0603f', light: '#f4d9c6' },
  night: { top: '#0f1b2d', bottom: '#26405f', light: '#a3b3cb' },
  moss: { top: '#24472f', bottom: '#3f6b3c', light: '#ffffff' },
}

export function skyFor(hour: number, condition: string | null, outdoor: boolean): SkyKind {
  if (!outdoor || !condition) return 'moss'
  if (hour < 5 || hour >= 20) return 'night'
  if (condition === 'hujan' || condition === 'badai') return 'rain'
  if (condition === 'berawan' || condition === 'mendung') return 'cloud'
  if (hour < 7) return 'dawn'
  if (hour >= 17) return 'dusk'
  return 'day'
}

export function useIsDarkTheme(): boolean {
  const [dark, setDark] = useState(() => typeof document !== 'undefined' && document.documentElement.dataset.theme === 'dark')
  useEffect(() => {
    const sync = () => setDark(document.documentElement.dataset.theme === 'dark')
    sync()
    const obs = new MutationObserver(sync)
    obs.observe(document.documentElement, { attributes: true, attributeFilter: ['data-theme'] })
    return () => obs.disconnect()
  }, [])
  return dark
}

export function useReducedMotion(): boolean {
  const [reduced, setReduced] = useState(() => typeof matchMedia === 'function' && matchMedia('(prefers-reduced-motion: reduce)').matches)
  useEffect(() => {
    if (typeof matchMedia !== 'function') return
    const mq = matchMedia('(prefers-reduced-motion: reduce)')
    const onChange = () => setReduced(mq.matches)
    mq.addEventListener('change', onChange)
    return () => mq.removeEventListener('change', onChange)
  }, [])
  return reduced
}

/** Smooth count-up hook: decelerates cleanly into target, never overshoots. */
export function useRollingNumber(target: number | null, durationMs = 760): number | null {
  const still = useReducedMotion()
  const [shown, setShown] = useState<number | null>(() => (still ? target : target !== null ? 0 : null))
  const currentRef = useRef<number>(still && target !== null ? target : 0)

  useEffect(() => {
    if (target === null) { setShown(null); return }
    if (still) { currentRef.current = target; setShown(target); return }
    const from = currentRef.current
    const t0 = performance.now()
    let raf = 0
    const step = (now: number) => {
      const p = Math.min(1, (now - t0) / durationMs)
      const e = 1 - Math.pow(1 - p, 3.2)
      const val = from + (target - from) * e
      currentRef.current = val
      setShown(val)
      if (p < 1) raf = requestAnimationFrame(step)
    }
    raf = requestAnimationFrame(step)
    return () => cancelAnimationFrame(raf)
  }, [target, durationMs, still])

  return shown
}
