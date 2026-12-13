import { setStill, useReducedMotion, useSystemStill } from '../../lib/motionPreference'

export function MotionPreference() {
  const still = useReducedMotion()
  const system = useSystemStill()
  return (
    <label className="tane-cell">
      <span className="tane-cell-body">
        <span className="tane-cell-title">Tanpa animasi</span>
        <span className="tane-cell-sub">{system ? 'Aktif mengikuti pengaturan perangkat.' : 'Ganti menu dan lihat grafik tanpa gerakan.'}</span>
      </span>
      <input type="checkbox" role="switch" checked={still} disabled={system} onChange={e => setStill(e.target.checked)}
        style={{ width: '1.25rem', height: '1.25rem', accentColor: 'var(--t-tint)' }} />
    </label>
  )
}
