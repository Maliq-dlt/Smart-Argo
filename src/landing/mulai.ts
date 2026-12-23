// The landing page: plain DOM and Three.js, without React. main.tsx opens either this or the app, never both.
import isi from './isi.html?raw'
import './halaman.css'
import { signInRequired } from '../lib/productAccountClient'
import { isSimulatorHash } from '../lib/siteRoute'

document.title = 'Tane · Tahu kapan tanaman Anda haus'
document.querySelector('meta[name=theme-color]')?.setAttribute('content', '#3a261a')
document.getElementById('boot')?.remove()
document.body.className = 'memuat'
document.getElementById('root')!.outerHTML = isi
if (signInRequired) document.querySelectorAll('a[href="#statistik"]').forEach(a => { a.textContent = 'Buka Tane' })
// The app has its own styles and React, so it starts on a clean page.
window.addEventListener('hashchange', () => { if (isSimulatorHash(location.hash)) location.reload() })

const huruf = document.createElement('link')
huruf.rel = 'stylesheet'
huruf.href = 'https://fonts.googleapis.com/css2?family=Schibsted+Grotesk:wght@500..700&display=block'
document.head.append(huruf)
void import('./halaman.js').then(m => m.jalankan())
