# Tane untuk iOS (SwiftUI + TaneCore + Dynamic Island)

Aplikasi iOS native (iOS 16+) yang setara dengan aplikasi Android (`android/`) dan memakai proyek Supabase yang sama.

## Struktur
- `Sources/TaneCore/` — Paket Swift 6 (`TaneCore`) berisi:
  - `TaneBackend.swift`: autentikasi Supabase + MFA TOTP + penyimpanan Keychain terisolasi per origin, allowlist RPC, degradasi aman `PGRST202`/404, Edge Function `weather-forecast` & `unit-explanation`.
  - `Garden.swift`, `TelemetryModels.swift`, `PayloadParsers.swift`: model & parser ketat untuk kebun, produk, unit, telemetri, `care_band` live, isu perangkat (`battery_low`, `silent`, `gap`, `soil_hot`), Dompet Sinar & energi surya, jurnal perawatan, dan profil agronomi.
  - `CareRules.swift`: logika fokus pot, aturan pita kelembapan tanpa mengarang pH `own_pattern`, pemecah segmen grafik saat jeda > 1 jam, rotasi acak 8 mini-gameplay Nagi & Ritsu, dan penjawab lokal saat offline.
  - `DemoCatalog.swift`: mode latihan offline (`demo-scenarios.json` + kurva 7 hari).
  - `LiveActivityState.swift`: proyeksi status pot prioritas & atribut `ActivityKit` bersama untuk Dynamic Island.
- `App/` — Aplikasi SwiftUI native (`Tane`):
  - Tipografi **Fraunces Soft** + SF Pro Dynamic Type, palet **Sage dan lumut** (terang) & **Radix olive** (gelap), tema `Otomatis / Terang / Gelap`.
  - **Dynamic Island & Notch fluid layout** (`IslandLayout.swift`): latar langit/hero penuh di balik Dynamic Island, header Fraunces yang meluruh halus ke bar kaca translusen tepat di bawah pulau tanpa tabrakan, haptik native, pegas teredam kritis Apple, dan kontrol `ActivityKit`.
  - **Maskot hidup Nagi & Ritsu** (`MascotViews.swift`), **Welcome Garden** tanpa kedip Frame-0 (`WelcomeGardenView.swift`), transisi masuk **Tunas & Tirai** + **Kabut Pagi 8 mini-gameplay acak** (`LoadingChoreographyView.swift`), serta `FloatingNagiPerch` yang dapat diseret dengan proyeksi momentum.
  - Layar lengkap: `Welcome` / `SignIn` / `SignUp` / `MFA`, `Hari ini`, `Detail Pot` (grafik telusur jari + haptik), `Aktivitas` (Ritsu + kenaikan lembap + jurnal), dan `Akun` (Tampilan, Dynamic Island, Dompet Sinar, notifikasi, buat unit sensor).
- `Widgets/` — Ekstensi `TaneWidgets` (iOS 16.2+) untuk **Dynamic Island** (Compact, Minimal, Expanded dengan `ContainerRelativeShape` & `.keylineTint`) serta **Lock Screen / StandBy** dengan deep link `tane://pot/<id>`.

## Menjalankan di Mac / Xcode
1. Pasang [XcodeGen](https://github.com/yonaskolb/XcodeGen) (`brew install xcodegen`).
2. (Opsional untuk akun cloud nyata) Salin `Config/Local.example.xcconfig` ke `Config/Local.xcconfig` lalu isi `TANE_SUPABASE_URL` dan `TANE_SUPABASE_ANON_KEY`. Tanpa itu, mode **"Coba tanpa akun"** langsung berfungsi penuh secara offline.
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
