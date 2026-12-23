const STEP_ML = 25
export const MAX_WATER_ML = 100_000

/** A logarithmic track keeps small pots selectable alongside garden-sized volumes. */
export default function WaterVolumeRuler({ ml, onChange }: { ml: number; onChange: (ml: string) => void }) {
  const stops = MAX_WATER_ML / STEP_ML
  const selected = Math.max(STEP_ML, Math.min(MAX_WATER_ML, ml || STEP_ML))
  return <input type="range" min={0} max={1000}
    value={Math.round(1000 * Math.log(selected / STEP_ML) / Math.log(stops))}
    aria-label="Atur volume siram" aria-valuetext={`${selected.toLocaleString('id-ID')} mL`}
    onChange={event => onChange(String(STEP_ML * Math.round(stops ** (Number(event.target.value) / 1000))))} />
}
