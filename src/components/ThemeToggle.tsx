import { Moon, Sun } from '@phosphor-icons/react'
import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import { flushSync } from 'react-dom'
import { applyAppearance, readAppearance, resolvedTheme, subscribeAppearance } from '../lib/appearance'

export default function ThemeToggle() {
  const [theme, setTheme] = useState<'light' | 'dark'>(() => resolvedTheme(readAppearance()))
  const [changing, setChanging] = useState(false)
  const busy = useRef(false), button = useRef<HTMLButtonElement>(null)

  useLayoutEffect(() => { document.documentElement.dataset.theme = theme }, [theme])
  useEffect(() => subscribeAppearance(() => setTheme(resolvedTheme(readAppearance()))), [])

  async function changeTheme() {
    if (busy.current) return
    const next = theme === 'dark' ? 'light' : 'dark'
    const reduced = matchMedia('(prefers-reduced-motion: reduce)').matches
    const commit = () => {
      flushSync(() => setTheme(next))
      applyAppearance(next, false)
    }
    if (reduced || typeof document.startViewTransition !== 'function') {
      commit()
      return
    }
    document.documentElement.dataset.themeTransition = 'true'
    busy.current = true
    setChanging(true)
    const rect = button.current!.getBoundingClientRect()
    const x = rect.left + rect.width / 2, y = rect.top + rect.height / 2
    const radius = Math.hypot(Math.max(x, innerWidth - x), Math.max(y, innerHeight - y)) + 1
    try {
      const transition = document.startViewTransition(commit)
      await transition.ready
      await document.documentElement.animate(
        { clipPath: [`circle(0px at ${x}px ${y}px)`, `circle(${radius}px at ${x}px ${y}px)`] },
        { duration: 460, easing: 'cubic-bezier(0.22, 1, 0.36, 1)', pseudoElement: '::view-transition-new(root)' },
      ).finished
      await transition.finished
    } catch {
      commit()
    } finally {
      delete document.documentElement.dataset.themeTransition
      busy.current = false
      setChanging(false)
    }
  }

  return <button ref={button} className="icon-button theme-toggle" onClick={() => void changeTheme()}
    aria-disabled={changing} aria-busy={changing} aria-pressed={theme === 'dark'}
    aria-label={theme === 'dark' ? 'Gunakan tema terang' : 'Gunakan tema gelap'}
    title={`Tema ${theme === 'dark' ? 'gelap' : 'terang'} aktif`}>
    <span className="theme-symbol" data-theme-icon={theme} aria-hidden="true">{theme === 'dark' ? <Moon /> : <Sun />}</span>
  </button>
}
