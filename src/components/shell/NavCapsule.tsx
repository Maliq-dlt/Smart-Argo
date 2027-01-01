import type { CSSProperties, ReactNode } from 'react'
import { CaretDown, MagnifyingGlass, Plus, type Icon } from '@phosphor-icons/react'
import BrandMark from '../tane/BrandMark'
import { Rolling } from '../tane/TaneCharts'
import type { TanePot } from '../../lib/taneDomain'

export interface NavTab { id: string; hash: string; label: string; icon: Icon }

import { potStatus } from '../tane/potStatus'

export default function NavCapsule({
  tabs,
  active,
  onAdd,
  pots,
  waitingIds,
  openPotId,
  onOpenPot,
  onSearch,
  children,
}: {
  tabs: NavTab[]
  active: string
  onAdd?: () => void
  pots?: TanePot[]
  waitingIds: ReadonlySet<string>
  openPotId?: string | null
  onOpenPot?: (pot: TanePot) => void
  /** Laptop rail only: opens the Ctrl+K palette. */
  onSearch?: () => void
  children?: ReactNode
}) {
  const index = Math.max(0, tabs.findIndex(tab => tab.id === active))
  return (
    <nav className="nav-capsule" aria-label="Navigasi utama" style={{ '--tab-count': tabs.length, '--tab-index': index } as CSSProperties}>
      <a className="nav-mark" href="#" aria-label="Tane · Beranda"><BrandMark size={34} /><span className="nav-brand" aria-hidden="true">Tane</span></a>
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
          <details onBlur={e=>{if(!e.currentTarget.contains(e.relatedTarget))e.currentTarget.open=false}}
            onKeyDown={e=>{if(e.key==='Escape'){
              e.currentTarget.open=false
              e.currentTarget.querySelector('summary')?.focus()
            }}}>
            <summary>Pot saya <CaretDown size={14}/></summary>
          <ul>
            {pots.map(pot => {
              const status = potStatus(pot, waitingIds.has(pot.id))
              return (
              <li key={pot.id}>
                <button type="button" className="nav-pot" data-state={status.tone} aria-current={openPotId === pot.id ? 'true' : undefined}
                  onClick={e=>{
                    const menu=e.currentTarget.closest('details')
                    if(menu)menu.open=false
                    onOpenPot(pot)
                  }} aria-label={`${pot.name}, ${status.label}${pot.moisture != null ? `, ${Math.round(pot.moisture)} persen lembap` : ''}`}>
                  <i aria-hidden="true" />
                  <span>{pot.name}<small>{status.label}</small></span>
                  <b aria-hidden="true"><Rolling value={pot.moisture ?? null} format={n => `${n}%`} empty="–" /></b>
                </button>
              </li>
            )})}
          </ul>
          </details>
        </section>
      )}
      {children && <div className="nav-tools">{children}</div>}
    </nav>
  )
}
