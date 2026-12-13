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

export function applyAppearance(choice: AppearanceChoice) {
  document.documentElement.dataset.theme = resolvedTheme(choice)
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
