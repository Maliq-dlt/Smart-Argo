# Tane · paritas Android → iOS → web

12 Desember 2026 · `codex/ios-foundation` · acuan awal `1b0dcd1`. Checkpoint adalah status kerja, bukan bukti uji perangkat. Baca dari atas; lanjutkan dari baris yang belum diverifikasi. Jangan menimpa perubahan awal workflow iOS atau dokumen superpowers lokal.

| Fase | Acuan dan kriteria | Status |
|---|---|---|
| F0 | Inventaris `android/.../app/{MainActivity,Kit,HomeScreen,ActivityScreen,DetailScreen,AccountScreens}.kt` vs SwiftUI. | Terpeta: tiga tab, tambah terpisah, pot per lokasi, catat dari Aktivitas, rentang 24 jam, sorotan detail, kontrol Island. |
| F1 | Navigasi tetap, fokus/scroll tersimpan, gerak terbatas tanpa spring, mode diam, layar masuk dan safe area. | Kode lokal: TaneTabShell, tombol refresh, lapisan tetap, tanpa tirai bergerak dan tanpa spring. Perlu Xcode. |
| F2 | Hari ini, Detail, Aktivitas, Akun dan alur tambahan. | Kode lokal: kelompok lokasi, siklus lepas, panel kesehatan, jurnal bersama, grafik, kapsul min–maks, ritme mingguan Datar/Timbul, perbandingan/CSV, pagination jurnal, mode belajar dan pengaturan gerak. Perlu Xcode. |
| F3 | Live Activity manual dan tautan pot. | Kode lokal: ActivityKit manual, pot tersemat dan stale, layar kunci dan deep link. Android menyimpan satu sematan lokal per akun dan backend. Xcode belum tersedia. |
| F4 | Web seluler dengan tiga tab, latihan, kebun terhubung dan akun. | Kode lokal di `src/App.tsx`. Rute lama kembali ke Hari ini melalui `canonicalHash`. Uji perangkat masih terpisah. |
| F5 | Uji regresi dan bukti per platform. | [Mobile 12 Des](2026-12-12-mobile-tane.md) · 211 tes Android, emulator API 35, 4 XCTest grafik Linux. [Tahap layanan](2026-12-12-keamanan-asisten-cuaca.md) · 224 tes Docker. Web 343 tes, lint, typecheck dan build lokal berhasil. Lima konfigurasi Chrome headless diuji pada tahap awal. HP fisik dan build iOS tersisa. |

## Gerbang penerimaan perangkat

- Uji iPhone tanpa pulau, dengan Dynamic Island, lanskap, tema terang/gelap, teks aksesibilitas, Kurangi Gerakan sistem serta mode diam aplikasi. Ulangi 30 pergantian Hari ini → Aktivitas → Akun dalam interval 80–150 ms, juga saat riwayat sedang dimuat. Pastikan tidak ada frame kosong, overshoot, kontrol tertutup, permintaan ganda, atau fokus VoiceOver pada tab tersembunyi.
- Coba masuk/daftar, MFA, perkenalan, latihan, detail, geser grafik, jurnal, urungkan, pengelolaan produk, alat, dompet dan keluar. Bandingkan rekaman Android dan iOS, bukan hanya teks kode. Izin Live Activity ditolak/aktif, pilih pot lain, buka dari layar kunci, hentikan dan keluar.
- Web: periksa hash lama, tautan langsung, tema, navigasi cepat dan `prefers-reduced-motion`. Bedakan Chromium emulasi dari Chrome Android fisik.
