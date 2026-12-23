import { isSimulatorHash } from './lib/siteRoute'

// Back from Google without a route (Auth fell back to its site URL): open the dashboard; the account provider finishes sign-in.
if (!location.hash && /[?&](code|error)=/.test(location.search)) history.replaceState(null, '', `${location.pathname}${location.search}#statistik`)

// Landing and app never share a page: each brings only its own scripts and styles.
void (isSimulatorHash(location.hash) ? import('./aplikasi') : import('./landing/mulai'))
