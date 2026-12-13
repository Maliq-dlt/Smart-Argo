/** Only the demo build offers guest practice. The retired scenario editor is not a build option. */
export type AppMode = 'demo' | 'live'
export interface Features {
  /** "Coba tanpa akun" at the gate. */
  guest: boolean
}

export const parseAppMode = (raw: unknown): AppMode => raw === 'live' ? 'live' : 'demo'
export const featuresOf = (mode: AppMode): Features => mode === 'live'
  ? { guest: false }
  : { guest: true }

const env = (import.meta as ImportMeta & { env?: Record<string, string | undefined> }).env
export const appMode: AppMode = parseAppMode(env?.VITE_APP_MODE)
export const features: Features = featuresOf(appMode)
