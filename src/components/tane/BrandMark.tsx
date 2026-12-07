import { useRef, useState } from 'react'

/** Exact geometry from android/tools/brand_icon.py (BrandMark.kt): Nagi peeking under his caping. */
const MARK_FILL = 'M1.30,105.18Q89.80,116.97 170.79,75.30L78.11,33.79ZM79.14,19.51C67.98,11.99 58.36,15.36 55.37,22.85C63.99,26.69 72.90,25.44 79.14,19.51ZM79.85,17.39C83.27,5.80 93.74,1.30 101.37,5.28C98.66,14.75 89.32,20.10 79.85,17.39Z'
const MARK_STEM = 'M78.25,34.78C77.28,27.85 77.57,22.76 79.85,17.39'
const MARK_FACE = 'M39.36,110.57L39.55,108.09L39.86,105.69L40.29,103.39L40.84,101.18L41.50,99.06L42.27,97.03L43.14,95.09L44.12,93.23L45.19,91.46L46.37,89.78L47.63,88.19L48.98,86.68L50.42,85.25L51.95,83.91L53.55,82.65L55.23,81.47L56.98,80.37L58.80,79.36L60.68,78.42L62.63,77.57L64.64,76.79L66.71,76.09L68.83,75.46L71.00,74.91L73.21,74.44L75.47,74.04L77.77,73.72L80.11,73.47L82.47,73.29L84.87,73.18L87.30,73.15L89.72,73.18L92.12,73.29L94.49,73.47L96.83,73.72L99.12,74.04L101.38,74.44L103.60,74.91L105.77,75.46L107.89,76.09L109.95,76.79L111.96,77.57L113.91,78.42L115.80,79.36L117.62,80.37L119.37,81.47L121.05,82.65L122.65,83.91L124.17,85.25L125.61,86.68L126.97,88.19L128.23,89.78L129.40,91.46L130.48,93.23L131.45,95.09L132.33,97.03L133.10,99.06L133.76,101.18L134.30,103.39L134.73,105.69L135.04,108.09L135.23,110.57L135.30,113.15L135.24,115.93L135.07,118.63L134.78,121.27L134.38,123.82L133.88,126.31L133.27,128.72L132.55,131.05L131.79,133.15L42.80,133.15L42.04,131.05L41.33,128.72L40.72,126.31L40.21,123.82L39.82,121.27L39.53,118.63L39.36,115.93L39.30,113.15Z'
const MARK_EYES = 'M71.80,107.15h0.00a5.50,5.50 0 0 1 5.50,5.50v8.00a5.50,5.50 0 0 1 -5.50,5.50h-0.00a5.50,5.50 0 0 1 -5.50,-5.50v-8.00a5.50,5.50 0 0 1 5.50,-5.50ZM100.80,105.15h0.00a5.50,5.50 0 0 1 5.50,5.50v8.00a5.50,5.50 0 0 1 -5.50,5.50h-0.00a5.50,5.50 0 0 1 -5.50,-5.50v-8.00a5.50,5.50 0 0 1 5.50,-5.50Z'
const MARK_BRIM = 'M7.38,105.33Q89.66,115.98 165.13,78.11'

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
    if (!playful || moved.current || matchMedia('(prefers-reduced-motion: reduce)').matches) return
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
        if (!playful || matchMedia('(prefers-reduced-motion: reduce)').matches) return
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
