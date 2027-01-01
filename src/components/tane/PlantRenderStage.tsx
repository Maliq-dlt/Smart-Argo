import { useRef, useState } from 'react'
import { PLANT_RENDER_METRICS, renderFor, type PlantRenderSpec } from '../../lib/taneDomain'
import PlantScene from '../PlantScene'
import { sceneOf, speciesByCode } from '../../lib/species'
import { useReducedMotion } from '../../lib/taneHooks'

export default function PlantRenderStage({
  speciesId,
  day,
  moisture,
  dryness = 0,
  brushable = false,
  lightTint,
  className = '',
  label,
}: {
  speciesId: number
  day: number | null
  moisture: number | null
  dryness?: number
  brushable?: boolean
  lightTint?: string
  className?: string
  label?: string
}) {
  const still = useReducedMotion()
  const render = renderFor(speciesId, day)
  const [bend, setBend] = useState(0)
  const dragStart = useRef<{ x: number; width: number } | null>(null)

  if (!render) {
    const sp = speciesByCode(speciesId)
    return (
      <div className={`tane-plant-fallback ${className}`} style={{ width: '100%', height: '100%', display: 'grid', placeItems: 'center' }}>
        <PlantScene
          species={sp ? sceneOf(sp.id) : 'anggrek'}
          day={day ?? 35}
          planted
          moisture={moisture ?? 55}
          contact={moisture !== null}
          hour={10}
          label={label ?? 'Ilustrasi pot'}
        />
      </div>
    )
  }

  const stageSrc = render.src.replace(/render_[^/]+$/, 'studio/' + render.id + '.webp')
  const rimPct = `${(PLANT_RENDER_METRICS.RIM * 100).toFixed(2)}%`
  const filter = lightTint && lightTint !== '#ffffff' ? `brightness(${lightTint === '#a3b3cb' ? 0.84 : lightTint === '#cdd6df' ? 0.92 : 0.98})` : undefined

  const renderLayer = (spec: PlantRenderSpec) => (
    <div style={{ position: 'absolute', inset: 0, pointerEvents: 'none' }}>
      {/* Direct touch only; the pot below the rim stays fixed. */}
      <div
        style={{
          position: 'absolute',
          inset: 0,
          clipPath: `inset(0 0 calc(100% - ${rimPct}) 0)`,
          transformOrigin: `50% ${rimPct}`,
          transform: `skewX(${still ? 0 : bend}deg) translateY(${Math.max(0, Math.min(1, dryness)) * 5}px)`,
          transition: !still && !bend ? 'transform 160ms ease-out' : 'none',
        }}
      >
        <img
          src={stageSrc}
            alt={label ?? `Tanaman tahap ${spec.phase}`}
          draggable={false}
          style={{ width: '100%', height: '100%', objectFit: 'contain', objectPosition: 'bottom center', filter, userSelect: 'none' }}
        />
      </div>
      {/* Lower pot below rim — stays rock steady */}
      <div style={{ position: 'absolute', inset: 0, clipPath: `inset(${rimPct} 0 0 0)` }}>
        <img
          src={stageSrc}
          alt=""
          aria-hidden="true"
          draggable={false}
          style={{ width: '100%', height: '100%', objectFit: 'contain', objectPosition: 'bottom center', filter, userSelect: 'none' }}
        />
      </div>
    </div>
  )

  return (
    <div
      className={`tane-plant-stage ${className}`}
      style={{
        position: 'relative',
        width: '100%',
        height: '100%',
        touchAction: brushable ? 'pan-y' : undefined,
        cursor: brushable ? 'grab' : undefined,
      }}
      onPointerDown={e => {
        if (!brushable || still) return
        e.currentTarget.setPointerCapture(e.pointerId)
        dragStart.current = { x: e.clientX, width: Math.max(1, e.currentTarget.clientWidth) }
      }}
      onPointerMove={e => {
        if (!dragStart.current || still) return
        const distance = (e.clientX - dragStart.current.x) / dragStart.current.width
        setBend(Math.max(-3, Math.min(3, distance * 10)))
      }}
      onLostPointerCapture={() => { dragStart.current = null; setBend(0) }}
    >
      {/* Soft contact shadow under pot base */}
      <div
        aria-hidden="true"
        style={{
          position: 'absolute',
          left: '26%',
          right: '26%',
          bottom: '1.5%',
          height: '6%',
          borderRadius: '50%',
          background: 'radial-gradient(ellipse, var(--t-shadow), transparent 72%)',
          pointerEvents: 'none',
        }}
      />
      {renderLayer(render)}
    </div>
  )
}
