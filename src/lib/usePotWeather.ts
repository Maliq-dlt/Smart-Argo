import { useEffect, useState } from 'react'
import type { GardenBook } from './garden'
import { weatherTarget } from './potAssistant'
import type { ProductAccountClient } from './productAccountClient'
import type { TanePot } from './taneDomain'
import type { WeatherSnapshot } from './weather'

const refreshMs = 15 * 60_000

/** Only the selected and focus pots need weather. Share one lookup if both use the same grid cell. */
export function usePotWeather(server: ProductAccountClient | null, book: GardenBook,
  selected: TanePot | null, focus: TanePot | null, refresh: number) {
  const grid = (pot: TanePot | null) => {
    if (!server || !pot || pot.demo) return ''
    const target = weatherTarget(book, pot.slotId)
    return target ? `${target.lat},${target.lon}` : ''
  }
  const a = grid(selected), b = grid(focus)
  const cells = [...new Set([a, b].filter(Boolean))].sort().join('|')
  const [data, setData] = useState<Record<string, WeatherSnapshot>>({})

  useEffect(() => {
    if (!server || !cells) return
    let closed = false
    let timer = 0
    async function load() {
      if (closed || !server) return
      const results: Record<string, WeatherSnapshot> = {}
      await Promise.all(cells.split('|').map(async key => {
        const [lat, lon] = key.split(',').map(Number)
        try { results[key] = await server.weather({ lat, lon }) }
        catch { /* Missing weather never changes soil measurements or advice. */ }
      }))
      if (closed) return
      setData(results)
      timer = window.setTimeout(load, refreshMs)
    }
    timer = window.setTimeout(load, 180)
    return () => { closed = true; clearTimeout(timer) }
  }, [server, cells, refresh])

  return (pot: TanePot) => {
    const key = pot.id === selected?.id ? a : pot.id === focus?.id ? b : ''
    if (!key) return pot
    const forecast = data[key]
    return { ...pot, outdoor: true, weather: forecast?.condition ?? null, forecast }
  }
}
