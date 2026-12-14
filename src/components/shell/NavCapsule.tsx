import type { CSSProperties, ReactNode } from 'react'
import { MagnifyingGlass, Plus, type Icon } from '@phosphor-icons/react'
import BrandMark from '../tane/BrandMark'
import { Rolling } from '../tane/TaneCharts'
import type { TanePot } from '../../lib/taneDomain'

export interface NavTab { id: string; hash: string; label: string; icon: Icon }

const POT_STATE: Record<TanePot['attention'], string> = { needs_water: 'Perlu air', stale: 'Data tertunda', learning: 'Masih belajar', fine: 'Aman' }

/**
 * Liquid Glass navigation, one element for every width:
 * - phones and tablets: the floating glass pill of Android GlassTabBar (HomeScreen.kt), lens sliding between tabs;
 * - laptops (CSS, ≥ 70rem): the same glass becomes a left rail, the lens slides down, and the pots are listed under the
 *   pages with their state, the way the Android island and Hari ini list them (same words, same order).
 */
export default function NavCapsule({
  tabs,
  active,
  onAdd,
  pots,
  openPotId,
  onOpenPot,
  onSearch,
  children,
}: {
  tabs: NavTab[]
  active: string
  onAdd?: () => void
  pots?: TanePot[]
  openPotId?: string | null
  onOpenPot?: (pot: TanePot) => void
  /** Laptop rail only: opens the Ctrl+K palette. */
  onSearch?: () => void
  children?: ReactNode
}) {
  const index = Math.max(0, tabs.findIndex(tab => tab.id === active))
  return (
    <nav className="nav-capsule" aria-label="Navigasi utama" style={{ '--tab-count': tabs.length, '--tab-index': index } as CSSProperties}>
      <a className="nav-mark" href="#" aria-label="Tane · Beranda"><BrandMark size={28} /><span className="nav-brand" aria-hidden="true">Tane</span></a>
      {onSearch && (
        <button type="button" className="nav-search" onClick={onSearch} aria-keyshortcuts="Control+K">
          <MagnifyingGlass size={16} weight="bold" aria-hidden="true" /><span>Cari</span><kbd aria-hidden="true">Ctrl K</kbd>
        </button>
      )}
      <div className="nav-tabs">
        <span className="nav-lens" aria-hidden="true" />
        {tabs.map(({ id, hash, label, icon: Icon }) => (
          <a
            key={id}
            href={hash}
            className="nav-tab"
            aria-current={active === id ? 'page' : undefined}
          >
            <Icon weight={active === id ? 'fill' : 'regular'} aria-hidden="true" />
            <span className="nav-label" data-text={label}>{label}</span>
          </a>
        ))}
      </div>
      {onAdd && (
        <button type="button" className="nav-add" onClick={onAdd} aria-label="Tambah pot atau perangkat" title="Tambah pot atau perangkat">
          <Plus size={16} weight="bold" aria-hidden="true" />
          <span className="nav-add-label" aria-hidden="true">Tambah pot</span>
        </button>
      )}
      {pots && pots.length > 0 && onOpenPot && (
        <section className="nav-pots" aria-label="Pot saya">
          <h2>Pot saya</h2>
          <ul>
            {pots.map(pot => (
              <li key={pot.id}>
                <button type="button" className="nav-pot" data-state={pot.attention} aria-current={openPotId === pot.id ? 'true' : undefined}
                  onClick={() => onOpenPot(pot)} aria-label={`${pot.name}, ${POT_STATE[pot.attention]}${pot.moisture != null ? `, ${Math.round(pot.moisture)} persen lembap` : ''}`}>
                  <i aria-hidden="true" />
                  <span>{pot.name}</span>
                  <b aria-hidden="true"><Rolling value={pot.moisture ?? null} format={n => `${n}%`} empty="–" /></b>
                </button>
              </li>
            ))}
          </ul>
        </section>
      )}
      {children && <div className="nav-tools">{children}</div>}
    </nav>
  )
}
