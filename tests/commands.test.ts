import assert from 'node:assert/strict'
import test from 'node:test'
import { filterCommands, potCommands } from '../src/lib/commands.ts'

test('the palette finds pots by name or state, ignoring case and accents, and keeps pots before actions', () => {
  const pot = (id: string, name: string, attention: 'needs_water' | 'fine', moisture: number) => ({ id, name, attention, moisture }) as never
  const opened: string[] = []
  const commands = [...potCommands([pot('a', 'Cabai teras', 'fine', 55), pot('b', 'Bawang rak', 'needs_water', 12)], p => opened.push((p as { id: string }).id)),
    { id: 'water', group: 'Tindakan' as const, label: 'Catat siram', run: () => {} }]
  assert.deepEqual(filterCommands(commands, 'CAB').map(c => c.label), ['Cabai teras'])
  assert.deepEqual(filterCommands(commands, 'perlu air').map(c => c.label), ['Bawang rak'])
  assert.deepEqual(filterCommands(commands, 'cátat').map(c => c.id), ['water'])
  assert.equal(filterCommands(commands, '  ').length, 3)
  assert.equal(commands[1].hint, 'Perlu air · 12%')
  commands[1].run()
  assert.deepEqual(opened, ['b'])
})
