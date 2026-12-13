import { useSyncExternalStore } from 'react'

const key = 'tane.still'
const system = typeof matchMedia === 'function' ? matchMedia('(prefers-reduced-motion: reduce)') : null
const listeners = new Set<() => void>()
let manual = false
try { manual = localStorage.getItem(key) === '1' } catch { /* session only */ }

function notify() {
  listeners.forEach(listener => listener())
}
function onStorage(event: StorageEvent) {
  if (event.key !== null && event.key !== key) return
  manual = event.newValue === '1'
  notify()
}
function subscribe(listener: () => void) {
  if (!listeners.size) {
    system?.addEventListener('change', notify)
    window.addEventListener('storage', onStorage)
  }
  listeners.add(listener)
  return () => {
    listeners.delete(listener)
    if (!listeners.size) {
      system?.removeEventListener('change', notify)
      window.removeEventListener('storage', onStorage)
    }
  }
}
export function setStill(value: boolean) {
  manual = value
  try { localStorage.setItem(key, value ? '1' : '0') } catch { /* session only */ }
  notify()
}
export const useSystemStill = () => useSyncExternalStore(subscribe, () => !!system?.matches)
export const prefersStill = () => manual || !!system?.matches
export const useReducedMotion = () => useSyncExternalStore(subscribe, prefersStill)
