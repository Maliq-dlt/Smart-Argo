import type { ReactNode } from 'react'
import { motion } from 'framer-motion'
import { Plus, type Icon } from '@phosphor-icons/react'
import BrandMark from '../tane/BrandMark'

export interface NavTab { id: string; hash: string; label: string; icon: Icon }

/**
 * Liquid Glass navigation dock matching Android GlassTabBar (HomeScreen.kt):
 * - Floating glass pill with smooth zero-overshoot tween lens
 * - Optional circular glass '+' action button right beside the dock (Siapkan pot / Pasang perangkat)
 * - Keeps BrandMark link home on wide screens and collapses cleanly to bottom dock on mobile.
 */
export default function NavCapsule({
  tabs,
  active,
  onAdd,
  children,
}: {
  tabs: NavTab[]
  active: string
  onAdd?: () => void
  children?: ReactNode
}) {
  return (
    <nav className="nav-capsule" aria-label="Navigasi utama">
      <a className="nav-mark" href="#" aria-label="Tane · Beranda"><BrandMark size={28} /></a>
      <div className="nav-tabs">
        {tabs.map(({ id, hash, label, icon: Icon }) => (
          <a
            key={id}
            href={hash}
            className="nav-tab"
            aria-current={active === id ? 'page' : undefined}
            onClick={() => { if (active === id) window.scrollTo({ top: 0, behavior: 'instant' }) }}
          >
            {/* Smooth critically-damped tween lens: zero overshoot, zero bounce. */}
            {active === id && (
              <motion.span
                className="nav-lens"
                layoutId="nav-lens"
                transition={{ type: 'tween', duration: 0.24, ease: [0.22, 1, 0.36, 1] }}
                aria-hidden="true"
              />
            )}
            <Icon weight={active === id ? 'fill' : 'regular'} aria-hidden="true" />
            <span className="nav-label" data-text={label}>{label}</span>
          </a>
        ))}
      </div>
      {onAdd && (
        <button
          type="button"
          className="icon-button"
          onClick={onAdd}
          aria-label="Tambah pot atau perangkat"
          title="Tambah pot atau perangkat"
          style={{
            width: '2.3rem',
            height: '2.3rem',
            borderRadius: '999px',
            background: 'var(--t-tint)',
            color: 'var(--t-on-tint)',
            border: 0,
            flex: 'none',
          }}
        >
          <Plus size={16} weight="bold" aria-hidden="true" />
        </button>
      )}
      {children && <div className="nav-tools">{children}</div>}
    </nav>
  )
}
