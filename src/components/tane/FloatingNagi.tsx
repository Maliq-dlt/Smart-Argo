import { useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react'
import { createPortal } from 'react-dom'
import { ChatCircleDots, X } from '@phosphor-icons/react'
import { mascotLines, moodFace, potFactsFromPot, type TanePot } from '../../lib/taneDomain'
import { Nagi } from './Mascots'
import { useReducedMotion } from '../../lib/taneHooks'

const NAGI_SIZE = 44
const MARGIN = 18

/**
 * 1:1 port of android/app/src/main/java/id/smartagro/app/FloatingNagi.kt:
 * - A reserved spot in navigation keeps the assistant clear of readings and settings.
 * - Draggable anywhere in the viewport with gentle velocity lean & critically damped settle
 * - Single click opens calm SpeechBubble with "Tanya Nagi" button; double click opens AskSheet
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
  const [bubbleLine, setBubbleLine] = useState<string | null>(null)

  const lineIdxRef = useRef(0)
  const dragInfoRef = useRef<{ startX: number; startY: number; origX: number; origY: number; moved: boolean; lastX: number } | null>(null)
  const lastTapRef = useRef(0)
  const bubbleTimerRef = useRef<number | null>(null)

  const home = useRef<HTMLSpanElement>(null)
  useLayoutEffect(() => {
    const dock = () => {
      const { x, y } = home.current!.getBoundingClientRect()
      setPos({ x, y })
    }
    dock()
    const resize = new ResizeObserver(dock)
    resize.observe(home.current!.closest('nav')!)
    window.addEventListener('resize', dock)
    return () => { resize.disconnect(); window.removeEventListener('resize', dock) }
  }, [])

  const facts = useMemo(() => (pot ? potFactsFromPot(pot) : null), [pot])
  const lines = useMemo(() => mascotLines('nagi', facts), [facts])
  const face = useMemo(() => (facts ? moodFace(facts) : 'neutral'), [facts])

  useEffect(() => () => {
    if (bubbleTimerRef.current) clearTimeout(bubbleTimerRef.current)
  }, [])

  const openSpeech = () => {
    const line = lines[lineIdxRef.current % lines.length]
    lineIdxRef.current += 1
    setBubbleLine(line)
    if (bubbleTimerRef.current) clearTimeout(bubbleTimerRef.current)
    bubbleTimerRef.current = window.setTimeout(() => setBubbleLine(null), 7000)
  }

  const bubbleWidth = 276
  const bubbleLeft = Math.max(12, Math.min(window.innerWidth - bubbleWidth - 12, (pos?.x ?? 0) + NAGI_SIZE / 2 - bubbleWidth / 2))

  return <>
    <span ref={home} style={{ width: NAGI_SIZE, height: NAGI_SIZE }} aria-hidden="true" />
    <button type="button" className="nav-ask" aria-label="Tanya Nagi tentang kebun" onClick={() => { setBubbleLine(null); onAsk() }}>Tanya Nagi</button>
    {pos && createPortal(<div className="tane-floating-layer" aria-live="polite">
      {bubbleLine && (
        <div
          className="tane-speech-popup"
          role="dialog"
          aria-label="Kabar dari Nagi"
          style={{ left: bubbleLeft, width: bubbleWidth,
            ...(pos.y < 210 ? { top: pos.y + NAGI_SIZE + 10 } : { bottom: window.innerHeight - pos.y + 10 }) }}
        >
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: '0.5rem' }}>
            <p style={{ margin: 0 }}>{bubbleLine}</p>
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
          setPos({ x: nx, y: ny })
          if (!still) setTilt(Math.max(-4, Math.min(4, stepX * 0.25)))
        }}
        onPointerUp={() => {
          const d = dragInfoRef.current
          dragInfoRef.current = null
          setDragging(false)
          setTilt(0)
          if (!d) return
          if (d.moved) {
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
          interactive={false}
          draggable={false}
        />
      </div>
    </div>, document.body)}
  </>
}
