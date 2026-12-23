import { Component, useEffect, useLayoutEffect, useState, type ReactNode } from 'react'
import { useReducedMotion } from './lib/motionPreference'
import { flushSync } from 'react-dom'
import Loading from './components/Loading'
import { cover, reveal } from './lib/curtain'
import { canonicalHash, isSimulatorHash } from './lib/siteRoute'

type SimulatorModule = typeof import('./App')
let cachedSimulator: SimulatorModule | null = null

const bootStart = performance.now()
const wait = (ms: number) => new Promise<void>(resolve => setTimeout(resolve, ms))

/** Reveal as soon as the fonts are ready, also when the visitor prefers reduced motion. */
const bootReady = () => Promise.race([document.fonts?.ready, wait(Math.max(0, 5000 - (performance.now() - bootStart)))])

class SimulatorBoundary extends Component<{ children: ReactNode; loadFailed: boolean }, { failed: boolean }> {
  state = { failed: false }
  static getDerivedStateFromError() { return { failed: true } }
  render() {
    if (this.state.failed || this.props.loadFailed) return <main className="site-loading" role="alert" tabIndex={-1}>
      <h1>Tane belum dapat dibuka.</h1>
      <p>Muat ulang untuk mencoba lagi. Simpanan sesi tetap berada di browser.</p>
      <button className="button" onClick={() => location.reload()}>Muat ulang</button>
      <a href="#">Kembali ke beranda</a>
    </main>
    return this.props.children
  }
}

export default function Site() {
  const still = useReducedMotion()
  useLayoutEffect(() => { document.documentElement.dataset.still = String(still) }, [still])
  const [route, setRoute] = useState(() => ({ module: cachedSimulator, failed: false }))

  useEffect(() => {
    let cancelled = false, shown = false
    const navigate = async () => {
      const hash = canonicalHash(location.hash)
      if (hash !== location.hash) history.replaceState(history.state, '', hash)
      // The landing is a page of its own (src/landing/mulai.ts): cover the app, then start it clean.
      if (!isSimulatorHash(hash)) { await cover(); if (!cancelled && !isSimulatorHash(location.hash)) location.reload(); return }
      let module = cachedSimulator
      if (!module) module = await import('./App').then(m => (cachedSimulator = m), () => null)
      if (cancelled) return
      if (!shown) {
        shown = !!module
        flushSync(() => setRoute({ module, failed: !module }))
        window.scrollTo({ top: 0, behavior: 'instant' })
        ;(document.getElementById('main') ?? document.querySelector<HTMLElement>('.site-loading'))?.focus({ preventScroll: true })
      }
      await bootReady()
      if (!cancelled) await reveal()
    }
    window.addEventListener('hashchange', navigate)
    void navigate()
    return () => { cancelled = true; window.removeEventListener('hashchange', navigate) }
  }, [])

  const Simulator = route.module?.default
  return <div className="site-page"><SimulatorBoundary loadFailed={route.failed}>{Simulator ? <Simulator /> : <Loading />}</SimulatorBoundary></div>
}
