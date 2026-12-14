import { prefersStill } from '../../../lib/motionPreference'

export const motionOk = () => !prefersStill()

/* Subtle mosaic behind the sensor copy, for fine pointers only. */
const TILES = 6 // mosaic tiles across one square
const STOPS: [number, number[]][] = [[0, [195, 223, 149]], [.45, [111, 150, 86]], [1, [47, 90, 60]]]
const IN = 70, SOLID = 160, DISSOLVE = 260, HOLD = 520, OUT = 520 // ms
/** `source` returns what the hero shows right now: the live 3D canvas, or its poster before that. */
export function pixelTrail(section: HTMLElement, canvas: HTMLCanvasElement, source: () => HTMLCanvasElement | HTMLImageElement | null) {
  if (prefersStill() || !matchMedia('(pointer: fine) and (min-width: 768px)').matches) return () => {}
  const ctx = canvas.getContext('2d')!
  const mosaic = document.createElement('canvas'), mctx = mosaic.getContext('2d')!
  const colorAt = (x: number) => {
    let i = 0
    while (i < STOPS.length - 2 && x > STOPS[i + 1][0]) i++
    const [p0, c0] = STOPS[i], [p1, c1] = STOPS[i + 1], t = (x - p0) / (p1 - p0)
    return `rgb(${c0.map((v, k) => Math.round(v + (c1[k] - v) * t)).join(' ')})`
  }
  const lit = new Map<number, number>()
  let cell = 1, cols = 1, dpr = 1, raf = 0, tint: CanvasGradient | null = null
  const size = () => {
    const r = section.getBoundingClientRect()
    dpr = Math.min(2, window.devicePixelRatio || 1)
    canvas.width = Math.round(r.width * dpr); canvas.height = Math.round(r.height * dpr)
    cell = r.width * .032; cols = Math.ceil(r.width / cell)
    mosaic.width = cols * TILES; mosaic.height = Math.ceil(r.height / cell) * TILES
    tint = mctx.createLinearGradient(0, 0, mosaic.width, 0)
    STOPS.forEach(([at]) => tint!.addColorStop(at, colorAt(at)))
    ctx.imageSmoothingEnabled = false // resizing a canvas resets its state
  }
  // The device as it is shown (object-fit: cover), shrunk to TILES per square, with more contrast,
  // then soft-lit by the gradient: the mosaic keeps the video's light and shade but leans lime on the left, moss on the right.
  // One small draw of the whole frame per animation frame; each square then copies its own tiles.
  const paintMosaic = () => {
    mctx.globalCompositeOperation = 'source-over'
    // The 3D layer is transparent around the device, so the sage stage goes down first; otherwise the tint below
    // shows raw (highlighter lime). The device is already saturated, so only a little contrast is added.
    mctx.fillStyle = '#a7b29c'; mctx.fillRect(0, 0, mosaic.width, mosaic.height)
    const media = source()
    const vw = media instanceof HTMLImageElement ? media.naturalWidth : media?.width ?? 0
    const vh = media instanceof HTMLImageElement ? media.naturalHeight : media?.height ?? 0
    if (media && vw && vh) {
      const sr = section.getBoundingClientRect(), vr = media.getBoundingClientRect(), k = TILES / cell
      const s = Math.max(vr.width / vw, vr.height / vh), w = vw * s, h = vh * s
      mctx.filter = 'contrast(1.06) saturate(0.75)'
      mctx.drawImage(media, (vr.left - sr.left + (vr.width - w) / 2) * k, (vr.top - sr.top + (vr.height - h) / 2) * k, w * k, h * k)
      mctx.filter = 'none'
    }
    mctx.globalCompositeOperation = 'soft-light'
    mctx.fillStyle = tint!
    mctx.fillRect(0, 0, mosaic.width, mosaic.height)
  }
  const frame = () => {
    // Timestamps come from performance.now(): a rAF timestamp can precede the pointer event that lit a square.
    const now = performance.now()
    ctx.clearRect(0, 0, canvas.width, canvas.height)
    if (!lit.size) { raf = 0; return }
    paintMosaic()
    const side = cell * dpr - dpr
    for (const [index, born] of lit) {
      const age = Math.max(0, now - born)
      if (age >= SOLID + DISSOLVE + HOLD + OUT) { lit.delete(index); continue }
      const col = index % cols, row = Math.floor(index / cols), x = col * cell * dpr, y = row * cell * dpr
      const fade = age < IN ? age / IN : Math.min(1, 1 - (age - SOLID - DISSOLVE - HOLD) / OUT)
      const solid = age < SOLID ? 1 : Math.max(0, 1 - (age - SOLID) / DISSOLVE)
      ctx.globalAlpha = fade * .32
      ctx.drawImage(mosaic, col * TILES, row * TILES, TILES, TILES, x, y, side, side)
      if (solid > 0) { ctx.globalAlpha = fade * solid * .1; ctx.fillStyle = colorAt(col / Math.max(1, cols - 1)); ctx.fillRect(x, y, side, side) }
    }
    ctx.globalAlpha = 1
    raf = requestAnimationFrame(frame)
  }
  const move = (e: PointerEvent) => {
    const r = section.getBoundingClientRect()
    if (r.top < 0) return
    const col = Math.floor((e.clientX - r.left) / cell), row = Math.floor((e.clientY - r.top) / cell)
    if (col < 0 || row < 0 || col >= cols || e.clientY > r.bottom) return
    const index = row * cols + col, now = performance.now(), born = lit.get(index)
    // Passing over a square that is still lit keeps it in its mosaic phase instead of restarting the flash.
    lit.set(index, born !== undefined && now - born < SOLID + DISSOLVE + HOLD ? Math.max(born, now - SOLID - DISSOLVE) : now)
    if (!raf) raf = requestAnimationFrame(frame)
  }
  size()
  const resize = new ResizeObserver(size)
  resize.observe(section)
  section.addEventListener('pointermove', move)
  return () => { section.removeEventListener('pointermove', move); resize.disconnect(); cancelAnimationFrame(raf) }
}
