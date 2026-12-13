import { Moon, Sun } from '@phosphor-icons/react'
import { useEffect, useLayoutEffect, useState } from 'react'
import { applyAppearance, readAppearance, resolvedTheme, subscribeAppearance } from '../lib/appearance'

export default function ThemeToggle() {
  const [theme, setTheme] = useState<'light' | 'dark'>(() => resolvedTheme(readAppearance()))
  useLayoutEffect(() => { document.documentElement.dataset.theme = theme }, [theme])
  useEffect(() => subscribeAppearance(() => setTheme(resolvedTheme(readAppearance()))), [])

  function changeTheme() {
    const next = theme === 'dark' ? 'light' : 'dark'
    setTheme(next)
    applyAppearance(next)
  }

  return <button className="icon-button theme-toggle" onClick={changeTheme}
    aria-pressed={theme === 'dark'}
    aria-label={theme === 'dark' ? 'Gunakan tema terang' : 'Gunakan tema gelap'}
    title={`Tema ${theme === 'dark' ? 'gelap' : 'terang'} aktif`}>
    <span className="theme-symbol" data-theme-icon={theme} aria-hidden="true">{theme === 'dark' ? <Moon /> : <Sun />}</span>
  </button>
}
