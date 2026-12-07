import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { ChatCircleDots, X } from '@phosphor-icons/react'
import { mascotLines, moodFace, potFactsFromPot, type TanePot } from '../../lib/taneDomain'
import { Nagi } from './Mascots'
import { useReducedMotion } from '../../lib/taneHooks'

const NAGI_SIZE = 74
const MARGIN = 18
const IDLE_RETURN_MS = 45_000

/**
 * 1:1 port of android/app/src/main/java/id/smartagro/app/FloatingNagi.kt:
 * - Perched calmly at the bottom-right edge (clear of the glass dock)
 * - Draggable anywhere in the viewport with gentle velocity lean & critically damped settle
 * - Returns home smoothly after 45s idle (glancing down 450ms before gliding home)
 * - Single click opens calm typewriter SpeechBubble with "Tanya Nagi" button; double click opens AskSheet
 * - Zero bounce, zero blinking, respects prefers-reduced-motion.
 */
export default function FloatingNagi({
  pot,
  onAsk,
}: {
  pot: TanePot | null
  onAsk: () => void
}) {
  const still = useReducedMotion()
  const [pos, setPos] = useState<{ x: number; y: number } | null>(null)
  const [dragging, setDragging] = useState(false)
  const [tilt, setTilt] = useState(0)
  const [glance, setGlance] = useState<{ x: number | null; y: number | null }>({ x: null, y: null })
  const [bubbleLine, setBubbleLine] = useState<string | null>(null)
  const [typedLen, setTypedLen] = useState(0)

  const lineIdxRef = useRef(0)
  const dragInfoRef = useRef<{ startX: number; startY: number; origX: number; origY: number; moved: boolean; lastX: number } | null>(null)
  const lastTapRef = useRef(0)
  const idleTimerRef = useRef<number | null>(null)
  const bubbleTimerRef = useRef<number | null>(null)
  const returnRafRef = useRef(0)
  const posRef = useRef<{ x: number; y: number } | null>(null)

  const homeOf = useCallback(() => {
    const w = typeof window !== 'undefined' ? window.innerWidth : 1200
    const h = typeof window !== 'undefined' ? window.innerHeight : 800
    const bottomPad = w < 860 ? 96 : 26
    return { x: Math.max(MARGIN, w - NAGI_SIZE - 22), y: Math.max(MARGIN, h - NAGI_SIZE - bottomPad) }
  }, [])

  useEffect(() => {
    const init = homeOf()
    posRef.current = init
    setPos(init)
    const onResize = () => {
      const next = homeOf()
      posRef.current = next
      setPos(next)
    }
    window.addEventListener('resize', onResize)
    return () => window.removeEventListener('resize', onResize)
  }, [homeOf])

  /* Calm gaze glance every ~9s without moving the hit-box (zero bouncing/bobbing) */
  useEffect(() => {
    if (still) return
    const timer = window.setInterval(() => {
      if (dragInfoRef.current) return
      const dir = Math.random() < 0.5 ? -0.5 : 0.5
      setGlance({ x: dir, y: 0 })
      window.setTimeout(() => setGlance({ x: null, y: null }), 1400)
    }, 9500)
    return () => clearInterval(timer)
  }, [still])

  /* Smooth typewriter reveal inside SpeechBubble */
  useEffect(() => {
    if (!bubbleLine) { setTypedLen(0); return }
    if (still) { setTypedLen(bubbleLine.length); return }
    setTypedLen(0)
    const t0 = performance.now()
    let raf = 0
    const tick = (now: number) => {
      const n = Math.min(bubbleLine.length, Math.floor((now - t0) / 22))
      setTypedLen(n)
      if (n < bubbleLine.length) raf = requestAnimationFrame(tick)
    }
    raf = requestAnimationFrame(tick)
    return () => cancelAnimationFrame(raf)
  }, [bubbleLine, still])

  const facts = useMemo(() => (pot ? potFactsFromPot(pot) : null), [pot])
  const lines = useMemo(() => mascotLines('nagi', facts), [facts])
  const face = useMemo(() => (facts ? moodFace(facts) : 'neutral'), [facts])

  const scheduleReturnHome = useCallback(() => {
    if (idleTimerRef.current) clearTimeout(idleTimerRef.current)
    idleTimerRef.current = window.setTimeout(() => {
      const start = posRef.current
      const home = homeOf()
      if (!start || (Math.abs(start.x - home.x) < 4 && Math.abs(start.y - home.y) < 4)) return
      if (still) { posRef.current = home; setPos(home); return }
      setGlance({ x: 0, y: 0.7 })
      window.setTimeout(() => {
        setGlance({ x: null, y: null })
        const t0 = performance.now()
        const dur = 920
        const step = (now: number) => {
          const p = Math.min(1, (now - t0) / dur)
          const e = 1 - Math.pow(1 - p, 3)
          const cur = { x: start.x + (home.x - start.x) * e, y: start.y + (home.y - start.y) * e }
          posRef.current = cur
          setPos(cur)
          if (p < 1) returnRafRef.current = requestAnimationFrame(step)
        }
        returnRafRef.current = requestAnimationFrame(step)
      }, 450)
    }, IDLE_RETURN_MS)
  }, [homeOf, still])

  useEffect(() => () => {
    if (idleTimerRef.current) clearTimeout(idleTimerRef.current)
    if (bubbleTimerRef.current) clearTimeout(bubbleTimerRef.current)
    cancelAnimationFrame(returnRafRef.current)
  }, [])

  const openSpeech = () => {
    const line = lines[lineIdxRef.current % lines.length]
    lineIdxRef.current += 1
    setBubbleLine(line)
    if (bubbleTimerRef.current) clearTimeout(bubbleTimerRef.current)
    bubbleTimerRef.current = window.setTimeout(() => setBubbleLine(null), 7000)
  }

  if (!pos) return null

  const vw = typeof window !== 'undefined' ? window.innerWidth : 1200
  const bubbleWidth = 276
  const bubbleLeft = Math.max(12, Math.min(vw - bubbleWidth - 12, pos.x - bubbleWidth + NAGI_SIZE + 8))
  const bubbleBottom = (typeof window !== 'undefined' ? window.innerHeight : 800) - pos.y + 10

  return (
    <div className="tane-floating-layer" aria-live="polite">
      {bubbleLine && (
        <div
          className="tane-speech-popup"
          role="dialog"
          aria-label="Kabar dari Nagi"
          style={{ left: bubbleLeft, bottom: Math.max(88, bubbleBottom), width: bubbleWidth }}
        >
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: '0.5rem' }}>
            <p style={{ margin: 0 }}>{bubbleLine.slice(0, typedLen)}</p>
            <button
              type="button"
              className="icon-button"
              aria-label="Tutup pesan Nagi"
              onClick={() => setBubbleLine(null)}
              style={{ width: 24, height: 24, border: 0, background: 'transparent', flex: 'none' }}
            >
              <X size={14} aria-hidden="true" />
            </button>
          </div>
          <div className="tane-speech-actions">
            <span className="tane-caption">Nagi</span>
            <button
              type="button"
              className="tane-btn tane-btn-tinted"
              onClick={() => { setBubbleLine(null); onAsk() }}
              style={{ minHeight: '1.9rem', padding: '0 0.7rem', fontSize: '0.8rem' }}
            >
              <ChatCircleDots size={14} weight="bold" aria-hidden="true" />
              <span>Tanya Nagi</span>
            </button>
          </div>
        </div>
      )}

      <div
        className="tane-floating-nagi"
        role="button"
        tabIndex={0}
        aria-label="Nagi, asisten pot. Ketuk untuk kabar pot, ketuk dua kali untuk Tanya Nagi."
        style={{
          left: pos.x,
          top: pos.y,
          transform: tilt ? `rotate(${tilt}deg)` : undefined,
          transition: dragging || still ? 'none' : 'transform 340ms cubic-bezier(0.05, 0.7, 0.1, 1)',
        }}
        onKeyDown={e => {
          if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); onAsk() }
        }}
        onPointerDown={e => {
          cancelAnimationFrame(returnRafRef.current)
          if (idleTimerRef.current) clearTimeout(idleTimerRef.current)
          e.currentTarget.setPointerCapture(e.pointerId)
          setDragging(true)
          dragInfoRef.current = { startX: e.clientX, startY: e.clientY, origX: pos.x, origY: pos.y, moved: false, lastX: e.clientX }
        }}
        onPointerMove={e => {
          const d = dragInfoRef.current
          if (!d) return
          const dx = e.clientX - d.startX
          const dy = e.clientY - d.startY
          if (Math.hypot(dx, dy) > 6) d.moved = true
          if (!d.moved) return
          const stepX = e.clientX - d.lastX
          d.lastX = e.clientX
          const nx = Math.max(MARGIN, Math.min(window.innerWidth - NAGI_SIZE - MARGIN, d.origX + dx))
          const ny = Math.max(MARGIN, Math.min(window.innerHeight - NAGI_SIZE - MARGIN, d.origY + dy))
          posRef.current = { x: nx, y: ny }
          setPos({ x: nx, y: ny })
          if (!still) setTilt(Math.max(-10, Math.min(10, stepX * 0.6)))
        }}
        onPointerUp={() => {
          const d = dragInfoRef.current
          dragInfoRef.current = null
          setDragging(false)
          setTilt(0)
          if (!d) return
          if (d.moved) {
            scheduleReturnHome()
            return
          }
          const now = Date.now()
          if (now - lastTapRef.current < 320) {
            lastTapRef.current = 0
            setBubbleLine(null)
            onAsk()
          } else {
            lastTapRef.current = now
            openSpeech()
          }
        }}
        onPointerCancel={() => { dragInfoRef.current = null; setDragging(false); setTilt(0) }}
      >
        <Nagi
          width={NAGI_SIZE}
          face={bubbleLine ? 'happy' : face}
          look={glance.x}
          lookY={glance.y}
          interactive={false}
          draggable={false}
        />
      </div>
    </div>
  )
}
