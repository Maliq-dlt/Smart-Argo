import { useCurtain } from '../lib/curtain'

/** A page that is still waiting for its data: nothing of its own to see, the site's loading screen stays up until it goes. */
export default function Loading() {
  useCurtain()
  return <main id="main" className="site-initial-loading" aria-busy="true" />
}
