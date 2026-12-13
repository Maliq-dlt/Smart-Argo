import { useMemo, useState } from 'react'
import { MagnifyingGlass } from '@phosphor-icons/react'
import { Dialog, DialogContent, DialogDescription, DialogTitle } from '../ui/dialog'
import { filterCommands, type Command } from '../../lib/commands'

export default function CommandPalette({ open, onOpenChange, commands }: { open: boolean; onOpenChange: (open: boolean) => void; commands: Command[] }) {
  const [query, setQuery] = useState('')
  const [active, setActive] = useState(0)
  const shown = useMemo(() => filterCommands(commands, query), [commands, query])
  const index = Math.min(active, Math.max(0, shown.length - 1))
  const run = (c: Command | undefined) => {
    if (!c) return
    onOpenChange(false)
    c.run()
  }
  return (
    <Dialog open={open} onOpenChange={next => { onOpenChange(next); if (!next) { setQuery(''); setActive(0) } }}>
      <DialogContent className="tane-palette" showCloseButton={false} aria-describedby="palette-help">
        <DialogTitle className="sr-only">Cari pot atau perintah</DialogTitle>
        <DialogDescription id="palette-help" className="sr-only">Ketik untuk menyaring, panah atas dan bawah untuk memilih, Enter untuk membuka.</DialogDescription>
        <label className="tane-palette-field">
          <MagnifyingGlass size={18} weight="bold" aria-hidden="true" />
          <input
            autoFocus
            role="combobox"
            aria-expanded="true"
            aria-controls="palette-list"
            aria-activedescendant={shown[index] ? `palette-${shown[index].id}` : undefined}
            placeholder="Cari pot, halaman, atau perintah"
            value={query}
            onChange={e => { setQuery(e.target.value); setActive(0) }}
            onKeyDown={e => {
              if (e.key === 'ArrowDown') { e.preventDefault(); setActive((index + 1) % Math.max(1, shown.length)) }
              else if (e.key === 'ArrowUp') { e.preventDefault(); setActive((index - 1 + shown.length) % Math.max(1, shown.length)) }
              else if (e.key === 'Enter') { e.preventDefault(); run(shown[index]) }
            }}
          />
          <kbd>Esc</kbd>
        </label>
        <ul id="palette-list" role="listbox" aria-label="Hasil" className="tane-palette-list">
          {shown.map((c, i) => (
            <li key={c.id} id={`palette-${c.id}`} role="option" aria-selected={i === index} data-group={i === 0 || shown[i - 1].group !== c.group ? c.group : undefined}
              onPointerMove={() => i !== index && setActive(i)} onClick={() => run(c)}>
              <span>{c.label}</span>
              {c.hint && <small>{c.hint}</small>}
              {c.keys && <kbd>{c.keys}</kbd>}
            </li>
          ))}
          {!shown.length && <li className="tane-palette-empty">Tidak ada yang cocok dengan “{query}”.</li>}
        </ul>
      </DialogContent>
    </Dialog>
  )
}
