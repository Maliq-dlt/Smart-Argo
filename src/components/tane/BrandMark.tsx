import { prefersStill } from '../../lib/motionPreference'
import { useRef, useState } from 'react'

import { MARK_STEM, MARK_FILL, MARK_FACE, MARK_EYES, MARK_BRIM } from './brandPaths'

/**
 * Tane Caping BrandMark (4 semantic colors per appearance: caping, face, eyes, brim).
 * With `playful`, tapping tilts gently and dragging pulls against smooth resistance then settles back without bounce.
 */
export default function BrandMark({
  className = '',
  width,
  size,
  playful = false,
  onTap,
}: {
  className?: string
  width?: number
  size?: number
  playful?: boolean
  onTap?: () => void
}) {
  const px = width ?? size ?? 36
  const [tilt, setTilt] = useState(0)
  const [pull, setPull] = useState({ x: 0, y: 0 })
  const dragStart = useRef<{ x: number; y: number } | null>(null)
  const moved = useRef(false)
  const timer = useRef<number | null>(null)

  const handleClick = () => {
    onTap?.()
    if (!playful || moved.current || prefersStill()) return
    setTilt(-16)
    if (timer.current) window.clearTimeout(timer.current)
    timer.current = window.setTimeout(() => setTilt(0), 220)
  }

  return (
    <svg
      className={`tane-mark ${className}`}
      style={{
        width: px,
        height: Math.round(px * (133.15 / 170.79)),
        transform: playful ? `translate3d(${pull.x}px, ${pull.y}px, 0) rotate(${tilt + pull.x * 0.35}deg)` : undefined,
        transition: dragStart.current ? 'none' : 'transform 340ms cubic-bezier(0.05, 0.7, 0.1, 1)',
        cursor: playful || onTap ? 'pointer' : undefined,
      }}
      viewBox="0 0 170.79 133.15"
      fill="none"
      aria-label="Tane"
      role={playful || onTap ? 'button' : 'img'}
      tabIndex={playful || onTap ? 0 : undefined}
      onClick={handleClick}
      onKeyDown={e => { if ((playful || onTap) && (e.key === 'Enter' || e.key === ' ')) { e.preventDefault(); handleClick() } }}
      onPointerDown={e => {
        if (!playful || prefersStill()) return
        e.currentTarget.setPointerCapture(e.pointerId)
        dragStart.current = { x: e.clientX, y: e.clientY }
        moved.current = false
      }}
      onPointerMove={e => {
        if (!dragStart.current) return
        const dx = e.clientX - dragStart.current.x
        const dy = e.clientY - dragStart.current.y
        if (Math.hypot(dx, dy) > 4) moved.current = true
        const limit = 26
        setPull({ x: limit * Math.tanh(dx / limit), y: limit * Math.tanh(dy / limit) })
      }}
      onPointerUp={() => {
        dragStart.current = null
        setPull({ x: 0, y: 0 })
      }}
      onPointerCancel={() => {
        dragStart.current = null
        setPull({ x: 0, y: 0 })
      }}
    >
      <path d={MARK_FACE} className="tane-mark-face" fill="var(--t-mark-face, #18211b)" />
      <path d={MARK_EYES} className="tane-mark-eyes" fill="var(--t-mark-eyes, #f3f5ee)" />
      <path d={MARK_FILL} className="tane-mark-hat" fill="var(--t-mark-hat, #2f5a3c)" />
      <path d={MARK_STEM} className="tane-mark-hat-stroke" stroke="var(--t-mark-hat, #2f5a3c)" strokeWidth="2.6" strokeLinecap="round" />
      <path d={MARK_BRIM} className="tane-mark-brim" stroke="var(--t-mark-brim, #c3df95)" strokeWidth="3" strokeLinecap="round" />
    </svg>
  )
}
