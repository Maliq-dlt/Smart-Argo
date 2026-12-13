import type { TanePot } from './taneDomain'

export interface Command { id: string; group: 'Pot' | 'Halaman' | 'Tindakan'; label: string; hint?: string; keys?: string; run: () => void }

const ATTENTION: Record<TanePot['attention'], string> = { needs_water: 'Perlu air', stale: 'Data tertunda', learning: 'Masih belajar', fine: 'Aman' }
const fold = (s: string) => s.normalize('NFD').replace(/\p{Diacritic}/gu, '').toLowerCase()

/** Pots first so "cab" reaches Cabai teras in one Enter; pages and actions after. */
export function potCommands(pots: TanePot[], open: (pot: TanePot) => void): Command[] {
  return pots.map(pot => ({
    id: `pot-${pot.id}`, group: 'Pot', label: pot.name,
    hint: `${ATTENTION[pot.attention]}${pot.moisture !== null ? ` · ${Math.round(pot.moisture)}%` : ''}`,
    run: () => open(pot),
  }))
}

export function filterCommands(commands: Command[], query: string) {
  const words = fold(query).split(/\s+/).filter(Boolean)
  return words.length ? commands.filter(c => words.every(w => fold(`${c.label} ${c.hint ?? ''} ${c.group}`).includes(w))) : commands
}
