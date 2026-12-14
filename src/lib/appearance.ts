import { flushSync } from 'react-dom'
/**
 * Appearance preference matching Android Appearance.kt:
 * 'auto' follows system prefers-color-scheme, 'light' and 'dark' pin the theme.
 * Syncs `localStorage['smart-agro.theme']` and `document.documentElement.dataset.theme`
 * so existing ThemeToggle, landing page, and tests stay 100% compatible.
 */
export type AppearanceChoice = 'auto' | 'light' | 'dark'

const APPEARANCE_KEY = 'smart-agro.appearance'
const THEME_KEY = 'smart-agro.theme'
const listeners = new Set<() => void>()

export function readAppearance(): AppearanceChoice {
  try {
    const a = localStorage.getItem(APPEARANCE_KEY)
    if (a === 'auto' || a === 'light' || a === 'dark') return a
    const t = localStorage.getItem(THEME_KEY)
    if (t === 'light' || t === 'dark') return t
  } catch { /* storage blocked */ }
  return 'auto'
}

export function resolvedTheme(choice: AppearanceChoice): 'light' | 'dark' {
  if (choice === 'light' || choice === 'dark') return choice
  return typeof matchMedia === 'function' && matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'
}

let fade: ViewTransition | undefined
let page: ViewTransition | undefined
let latest: () => void = () => {}

/**
 * A change of screen or pot dissolves the old frame into the new one (View Transitions, styled in styles.css), so no
 * frame is blank or half drawn. Reduced motion, still mode, a theme fade in progress and browsers without the API swap
 * at once.
 */
export function crossFade(update: () => void) {
  const root = document.documentElement
  const reduce = typeof matchMedia === 'function' && matchMedia('(prefers-reduced-motion: reduce)').matches
  if (!document.startViewTransition || reduce || root.dataset.still === 'true' || 'themeTransition' in root.dataset) {
    update()
    return
  }
  // Quick taps never wait for a snapshot: a change during a dissolve ends it and lands at once. A skipped dissolve
  // still runs its callback later, so the callback always applies the newest change, never an older one.
  latest = update
  if (page) { page.skipTransition(); update(); return }
  root.dataset.pageTransition = ''
  const next = document.startViewTransition(() => flushSync(() => latest()))
  page = next
  void next.ready.catch(() => {})
  void next.finished.finally(() => { page = undefined; delete root.dataset.pageTransition })
}

export function applyAppearance(choice: AppearanceChoice) {
  const root = document.documentElement
  const theme = resolvedTheme(choice)
  const paint = () => { root.dataset.theme = theme }
  if (!root.dataset.theme || root.dataset.still === 'true' || !document.startViewTransition) {
    paint()
  } else if (root.dataset.theme !== theme || fade) {
    fade?.skipTransition()
    root.dataset.themeTransition = ''
    const next = document.startViewTransition(paint)
    fade = next
    void next.ready.catch(() => {}) // Navigation or a second tap can skip the snapshot.
    void next.finished.then(() => {
      if (fade !== next) return
      fade = undefined
      delete root.dataset.themeTransition
    })
  }
  try {
    localStorage.setItem(APPEARANCE_KEY, choice)
    if (choice === 'auto') localStorage.removeItem(THEME_KEY)
    else localStorage.setItem(THEME_KEY, choice)
  } catch { /* The in-memory theme remains usable without storage. */ }
  listeners.forEach(fn => fn())
}

export function subscribeAppearance(fn: () => void): () => void {
  listeners.add(fn)
  return () => { listeners.delete(fn) }
}
