// Blocking, self-hosted (no inline scripts under the site's CSP). Resolve the app
// canvas before the HTML loader can paint in the opposite, landing-page palette.
;(() => {
  const root = document.documentElement
  let theme, still = false
  try {
    theme = localStorage.getItem('smart-agro.appearance') || localStorage.getItem('smart-agro.theme')
    still = localStorage.getItem('tane.still') === '1'
  } catch { /* Private browsing: follow the device. */ }
  const dark = theme === 'dark' || (theme !== 'light' && matchMedia('(prefers-color-scheme: dark)').matches)
  root.dataset.theme = dark ? 'dark' : 'light'
  root.dataset.still = String(still || matchMedia('(prefers-reduced-motion: reduce)').matches)
  if (location.hash || /[?&](code|error)=/.test(location.search)) root.dataset.direct = 'true'
})()
