import { useSyncExternalStore } from 'react'

/** The laptop arrangement (left rail, wider pages) starts here; keep in step with `@media (min-width: 70rem)` in styles.css. */
export const LAPTOP_QUERY = '(min-width: 70rem)'

const query = typeof matchMedia === 'function' ? matchMedia(LAPTOP_QUERY) : null
const subscribe = (change: () => void) => { query?.addEventListener('change', change); return () => query?.removeEventListener('change', change) }

/** True on a laptop-wide window; follows resizing. */
export function useLaptop() {
  return useSyncExternalStore(subscribe, () => query?.matches ?? false, () => false)
}
