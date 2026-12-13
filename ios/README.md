# Tane untuk iOS (SwiftUI + TaneCore + Dynamic Island)

Aplikasi native iOS 16.0+ dengan tiga tab utama yang memakai proyek Supabase yang sama dengan [Android](../android/README.md). Widget dan Live Activity memerlukan iOS 16.2+. Kesetaraan alur dan tampilan perlu diuji pada perangkat.

## Struktur
- `Sources/TaneCore/` — Paket Swift 6 (`TaneCore`) berisi:
  - `TaneBackend.swift`: autentikasi Supabase + MFA TOTP + penyimpanan Keychain terisolasi per origin, allowlist RPC, degradasi aman `PGRST202`/404, Edge Function `weather-forecast` & `unit-explanation`.
  - `Garden.swift`, `TelemetryModels.swift`, `PayloadParsers.swift`: model & parser ketat untuk kebun, produk, unit, telemetri, `care_band` live, isu perangkat (`battery_low`, `silent`, `gap`, `soil_hot`), Dompet Sinar & energi surya, jurnal perawatan, dan profil agronomi.
  - `CareRules.swift`: logika fokus pot, aturan pita kelembapan tanpa mengarang pH `own_pattern`, pemecah segmen grafik saat jeda > 1 jam, rotasi acak 8 mini-gameplay Nagi & Ritsu, dan penjawab lokal saat offline.
  - `DemoCatalog.swift`: mode latihan offline (`demo-scenarios.json` + kurva 7 hari).
  - `LiveActivityState.swift`: proyeksi status pot prioritas & atribut `ActivityKit` bersama untuk Dynamic Island.
- `App/` — Aplikasi SwiftUI native (`Tane`):
  - Tipografi **Fraunces Soft** + SF Pro Dynamic Type, palet **Sage dan lumut** (terang) & **Radix olive** (gelap), tema `Otomatis / Terang / Gelap`.
  - `TaneTabShell` mempertahankan layar yang pernah dibuka. Pergantian tab tanpa fade halaman; indikator 160 ms tanpa pegas. **Akun → Tampilan & iPhone → Tanpa animasi** melengkapi Kurangi Gerakan iOS. Maskot dapat diseret tanpa lontaran. Refresh melalui tombol, bukan tarik.
  - `IslandLayout` mengikuti safe area. **Pantauan pot** dari Akun atau Detail menggunakan ActivityKit (iOS 16.2+). Pembaruan mengikuti refresh aplikasi, bukan push sensor kontinu. Pot terpilih dipertahankan sampai dihentikan, hilang, atau keluar. Perangkat tanpa pulau dapat menggunakan layar kunci jika diizinkan.
  - `Hari ini`: pot per lokasi, siklus dan produk. `Detail`: sensor, mode belajar, perangkat dan perawatan. `Aktivitas`: Ritsu, grafik kapsul, ritme mingguan Datar/Timbul, jurnal dengan halaman lama dalam 31 hari, perbandingan dua minggu dan CSV pada akun terhubung. `Akun`: tampilan, notifikasi, keamanan, produk dan dompet.
- `Widgets/` — Ekstensi `TaneWidgets` (iOS 16.2+) untuk **Dynamic Island** (Compact, Minimal, Expanded dengan `ContainerRelativeShape` & `.keylineTint`) serta **Lock Screen / StandBy** dengan deep link `tane://pot/<id>`.

## Menjalankan di Mac / Xcode
1. Pasang [XcodeGen](https://github.com/yonaskolb/XcodeGen) (`brew install xcodegen`).
2. (Opsional untuk akun cloud nyata) Salin `Config/Local.example.xcconfig` ke `Config/Local.xcconfig` lalu isi `TANE_SUPABASE_URL` serta `TANE_SUPABASE_ANON_KEY` publik. Tambahkan `TANE_TURNSTILE_SITE_KEY` jika CAPTCHA diaktifkan. Tanpa kredensial cloud, gunakan **Coba tanpa akun** untuk latihan luring.
3. Dari folder `ios/`:
   ```bash
   xcodegen generate --spec project.yml
   open Tane.xcodeproj
   ```
4. Pilih skema **Tane** dan simulator iPhone 15 Pro / 16 Pro (untuk melihat Dynamic Island & Live Activity), lalu tekan **Run (⌘R)**.

## Pengujian
Workflow GitHub Actions `.github/workflows/ios.yml` (`macos-26`) membangun target aplikasi `Tane` + `TaneWidgets` dan menjalankan seluruh tes kontrak & Keychain di simulator iPhone:
```bash
xcodegen generate --spec Tests/Host/project.yml
xcodebuild -project Tests/Host/TaneCoreHost.xcodeproj -scheme TaneCoreHost \
  -destination "platform=iOS Simulator,name=iPhone 16 Pro" test
```
