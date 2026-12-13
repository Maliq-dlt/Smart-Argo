import assert from 'node:assert/strict'
import test from 'node:test'
import { canonicalHash, isSimulatorHash } from '../src/lib/siteRoute.ts'

test('Landing dan anchor cerita terpisah dari halaman simulator dan ekosistem', () => {
  for (const hash of ['', '#', '#cerita', '#landing-main', '#tidak-dikenal']) assert.equal(isSimulatorHash(hash), false, hash)
  for (const hash of ['#statistik', '#simulasi', '#bandingkan', '#perangkat', '#terminal', '#ekosistem', '#profil', '#hapus-akun', '#pengaturan-peringatan']) assert.equal(isSimulatorHash(hash), true, hash)
})

test('Tautan alat simulasi lama kembali ke Hari ini tanpa mengubah rute akun', () => {
  for (const hash of ['#simulasi', '#bandingkan', '#perangkat', '#terminal']) {
    assert.equal(canonicalHash(hash), '#statistik')
  }
  for (const hash of ['', '#masuk', '#profil', '#pengaturan-peringatan', '#ekosistem', '#aktivitas', '#error=access_denied']) {
    assert.equal(canonicalHash(hash), hash)
  }
})
