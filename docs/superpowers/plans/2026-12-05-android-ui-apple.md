# Tane Android · riwayat desain dan implementasi 5 Desember

> Catatan fase F0–F6 ini merekam implementasi awal. Ikuti [panduan Android](../../../android/README.md) untuk build, navigasi dan verifikasi saat ini.

**Tujuan:** Mengganti lapisan UI Android (hasil Codex 3 Des) dengan tata letak bergaya aplikasi Apple, palet gelap olive, dua animasi khas, dan perpindahan tanpa kedip/pantulan.

**Arsitektur:** Kit sendiri (`Theme.kt`, `Kit.kt`, `Motion.kt`, `Delight.kt`) diperbaiki lebih dulu (F0) supaya semua layar memakai token warna dan gerak yang sama; layar ditulis ulang per fase di atas kit itu. Logika data di `AgroViewModel` tidak berubah, kecuali status UI baru (penghapusan intro lama).

**Teknologi:** Kotlin, Jetpack Compose (BOM 2026.04.01), Haze 1.6.10, `androidx.core:core-splashscreen`, Robolectric 4.16.1 untuk tes UI.

**Spesifikasi:** `docs/superpowers/specs/2026-12-05-android-ui-apple-design.md`

## Batasan global

- minSdk 26, targetSdk 36; JDK `C:\Users\malik\.jdks\temurin-25.0.3`; build lewat `android/build.ps1`.
- Semua warna lewat `Palette`; tidak ada `Color(0x…)` baru di berkas layar.
- Pegas `dampingRatio = 1f`; kekakuan 380 (elemen) dan 260 (layar). Pudar 200–240 ms, kurva emphasized decelerate. Skala ≥ 0,96, tidak pernah > 1.
- Lapisan lama tetap tampil (`ExitTransition.KeepUntilTransitionsFinished` atau tanpa alpha) sampai lapisan baru penuh.
- Teks: Bahasa Indonesia sehari-hari, tanpa kode internal (T-CASE0, LATIHAN-1) di layar utama; "42% lembap", bukan "Indeks lembap 55 dari 100".
- Kurangi gerak: semua perpindahan pudar silang 150 ms; kedua animasi khas dilewati.
- Wajib lolos di akhir: 412 dan 360 dp, terang dan gelap, teks 200%, API 30 dan 35.

## Fokus tinjauan

1. Login gagal (sandi salah) di sheet: maskot tetap di tempat, sheet tidak turun, pesan galat tampil; animasi khas 2 hanya jalan saat sesi siap.
2. Pengguna lama dengan sesi tersimpan: splash ditahan sampai sesi terbaca, tanda daun mendarat di Hari ini, bukan di Welcome.
3. Akun tanpa pot dan tanpa lokasi: Hari ini menampilkan kartu "Siapkan pot pertama", tidak ada kelompok kosong.
4. Teks 200% di 360 dp: angka besar, sapaan, dan tab bar tidak terpotong atau patah di tengah kata.
5. Rotasi/proses dibunuh saat animasi khas: tidak ada overlay tanda daun yang tertinggal.

---

### F0 — Fondasi

**Berkas:** ubah `Theme.kt`, `Motion.kt`, `Kit.kt` (`stack`), `Delight.kt` (`zoom`, hapus `LiquidGlassRevealOverlay` + AGSL), `MainActivity.kt`, `AgroViewModel.kt` (`introPlaying`, `replayIntro`, `finishIntro` dihapus), `AccountScreens.kt` (baris "Putar animasi masuk" dihapus); tes baru `PaletteTest.kt`.

**Antarmuka yang dihasilkan:**
- `internal val LightPalette: Palette`, `internal val DarkPalette: Palette`
- `internal fun contrast(a: Color, b: Color): Double` (rasio WCAG)
- `object Motion { fun <T> element(): SpringSpec<T>; fun <T> screen(): SpringSpec<T>; val Emphasized: Easing; fun <T> fade(ms: Int = 220): TweenSpec<T> }`
- `val LocalReducedMotion: ProvidableCompositionLocal<Boolean>`

- [x] Tes `PaletteTest`: untuk kedua palet, `contrast(ink, cell) >= 7.0`, `contrast(secondary, cell) >= 4.5`, `contrast(tint, cell) >= 4.5`, `contrast(onTint, tint) >= 4.5`; dan `DarkPalette.canvas == Color(0xFF111210)`, `DarkPalette.tint == Color(0xFFB4C4A4)`, `LightPalette.soft == Color(0xFFE3E8D8)`.
- [x] Jalankan, pastikan gagal (warna lama).
- [x] Ganti nilai `DarkPalette` sesuai tabel spesifikasi (canvas, cell, raised, separator, ink, secondary, tertiary, tint, onTint, soft, leaf, leaf2, water, warn, sun, okInk) dan turunkan token lain (bar, band, fill, pressed, onSoft, dryInk, wetInk, pot, soil) ke keluarga olive; `LightPalette.soft` → `#E3E8D8`.
- [x] `Motion` di `Motion.kt`; `Springs` lama menjadi alias ke `Motion`.
- [x] `stack()`: layar baru masuk dari kanan dengan `Motion.screen()`, layar lama bergeser 30% tanpa pudar.
- [x] `zoom()`: pegas layar; keluar ditahan sampai masuk penuh.
- [x] Hapus intro lama; `LocalReducedMotion` dipasang di `MainActivity` dari `reducedMotionEnabled(context)`; saat aktif semua `transitionSpec` jadi `fadeIn(tween(150)) togetherWith KeepUntilTransitionsFinished`.
- [x] `build.ps1` (`testDebugUnitTest`, `assembleDebug`) lulus; tangkapan emulator gelap memakai warna baru.

### F1 — Masuk aplikasi (animasi khas 1)

**Berkas:** `build.gradle.kts` (+`core-splashscreen`), `res/values*/styles.xml` (tema `Theme.SmartAgro.Starting`), `res/drawable/ic_splash_mark.xml`, `MainActivity.kt`, berkas baru `Entrance.kt`, `AuthScreens.kt` (`AuthWelcome`).

**Antarmuka:**
- `class LaunchHandoff { var from: Rect?; var to: Rect?; val done: Boolean }` di `Entrance.kt`, disediakan `LocalLaunchHandoff`.
- `Modifier.markTarget(): Modifier` — dipasang pada tanda daun di layar pertama (Welcome atau Hari ini), melaporkan batasnya ke `LaunchHandoff.to`.
- `@Composable fun LaunchMark()` — overlay tanda daun yang meluncur dari `from` ke `to` dengan `Motion.screen()`.
- `Modifier.reveal(order: Int): Modifier` — naik 8 dp + pudar, jeda `200 + 40*order` ms, hanya selama masuk aplikasi atau animasi khas 2 (`LocalEntrance`).

- [x] `installSplashScreen()` sebelum `super.onCreate`; `setKeepOnScreenCondition { model.restoringSession }` (maks 600 ms); `setOnExitAnimationListener` membaca batas `iconView`, mengisi `LaunchHandoff.from`, lalu `provider.remove()` setelah frame Compose pertama yang menggambar tanda.
- [x] Splash: latar `canvas` per tema, ikon `ic_splash_mark` (vektor yang sama dengan yang digambar Compose).
- [x] Welcome baru: tanda daun + judul serif dua baris "Rawat pot / dengan tenang", maskot pot di tengah, tombol "Lanjut dengan Google" (bila tersedia) dan "Masuk dengan email", tautan "Coba tanpa akun". Tanpa Google: "Masuk dengan email" + "Buat akun".
- [x] Tes Robolectric `AuthFlowTest`: Welcome menampilkan "Masuk dengan email" dan "Coba tanpa akun"; mengetuk "Coba tanpa akun" membuka Hari ini.
- [x] Rekam layar emulator saat cold start; periksa per frame: tidak ada frame latar kosong antara splash dan Welcome. (6 Des, API 35: 43 frame diperiksa, tidak ada yang datar.)

### F2 — Login (animasi khas 2)

**Berkas:** `AuthScreens.kt` (`AuthFlow`, `AuthForm`, `MfaPage`), `MainActivity.kt` (`contentKey` Login/Mfa sama), `HomeScreen.kt` (elemen bersama `hero-pot`).

- [x] `AuthFlow`: Welcome selalu di bawah; SignIn/SignUp/SignupCode/ResetEmail/ResetCode/Mfa tampil di dalam satu sheet yang naik 320 ms; judul Welcome memudar, maskot pindah ke atas sheet dan tetap bereaksi.
- [x] Tombol utama memuat di tempat ("Masuk…"), tanpa spinner.
- [x] Saat `screen` menjadi `Products`: sheet turun (`animateEnterExit`), maskot `sharedBounds("hero-pot")` → pot kartu fokus; sapaan dan daftar naik per blok (`reveal`); angka kartu fokus "—" lalu bergulir ke nilai.
- [x] Tes `AuthFlowTest`: sandi salah → sheet tetap, pesan tampil; masuk sukses → "Hari ini" tampil.

### F3 — Hari ini

**Berkas:** `HomeScreen.kt` (tulis ulang `PlantsHome`), `Kit.kt` (`GlassTabBar` + tombol +), `MainActivity.kt` (label tab), tes `TodayTest.kt`.

**Antarmuka:**
- `internal enum class Attention { NeedsWater, Stale, Learning, Fine }`
- `internal fun attentionOf(health: Health, care: String?, word: Word?): Attention`
- `internal fun pickFocus(items: List<T>, attention: (T) -> Attention, lastOpened: String?, id: (T) -> String): T?`
- `internal fun greeting(hour: Int): String` → pagi (4–10), siang (11–14), sore (15–17), malam.
- `internal fun statusWords(a: Attention, learningDay: Int?): String` → "Perlu air", "Belum ada kabar", "Belajar 3/7", "Cukup lembap".

- [x] Tes `TodayTest`: `pickFocus` memilih NeedsWater di atas Stale di atas Learning; semua Fine → `lastOpened`; `greeting(7)=="Selamat pagi"`, `greeting(12)=="Selamat siang"`, `greeting(16)=="Selamat sore"`, `greeting(21)=="Selamat malam"`.
- [x] Layar: tanggal + sapaan + avatar; kartu fokus (nama, angka serif besar "42%", satu kalimat, garis 24 jam bila ada riwayat, satu aksi); kelompok per lokasi ("Pot saya" untuk tanpa lokasi) berisi baris cincin kecil + status; kosong → "Siapkan pot pertama"; memuat → nilai tersimpan + "Diperbarui 5 menit lalu".
- [x] Tab bar: kapsul tiga tab "Hari ini · Aktivitas · Akun" + tombol bulat + (sheet: "Siapkan pot", "Pasang perangkat"); + disembunyikan di mode latihan.
- [x] Perbarui `AppFlowTest` dan `tools/shots.mjs` ke label baru.

### F4 — Detail pot

**Berkas:** `DetailScreen.kt`, `Gauges.kt` bila perlu.

- [x] Panggung tanaman, angka besar + kalimat status + satu aksi; "Sorotan" 2–3 kalimat biasa; kartu grafik dengan segmen 24 jam/7 hari; daftar Suhu, pH, Cahaya, Baterai (nilai rata kanan); riwayat 3 baris + "Lihat semua".
- [x] Tes yang ada (`pH tanah`, `Catat siram`, `Siram dicatat`) tetap lulus atau diperbarui ke teks baru.

### F5 — Layar lain

**Berkas:** `ActivityScreen.kt`, `AccountScreens.kt`, `ProfileScreens.kt`, `FeatureScreens.kt`, `ProductsScreen.kt`, `DeviceSetup.kt`, `GardenScreen.kt`.

- [x] Cari dan ganti hex langsung, label kecil di atas judul, istilah teknis di layar utama; Akun bergaya Pengaturan iOS (kepala profil + daftar berkelompok); DeviceSetup langkah satu per satu dengan centang.

### F6 — Pemolesan dan verifikasi

- [x] `build.ps1` lengkap (`testDebugUnitTest`, `lintDebug`, `assembleDebug`). (6 Des: 149 tes lulus, lint 0 galat/23 peringatan.)
- [x] `tools/shots.mjs` di API 35 dan API 30 (412/360 dp, terang/gelap, 200%); periksa tiap tangkapan. (6 Des: 64+64 tangkapan; teks 200% diperbaiki lewat `largeText()`.)
- [x] Rekaman dua animasi khas diperiksa per frame (tanpa frame kosong; tab bar kini memudar bersama layar pertama). **Belum terpenuhi:** `gfxinfo` ≤ 5% tidak tercapai di emulator laptop ini (Settings bawaan pun 95% di API 35, 24% di API 30; Tane GPU ±10–13 ms/frame, thread UI <2 ms; kaca Haze dan lapisan Tampilan sudah diuji A/B dan bukan penyebab). Ukur di HP fisik dengan `android/tools/framestats.sh`.
- [x] Kurangi gerak (`settings put global animator_duration_scale 0`): tidak ada animasi khas, perpindahan langsung.
- [x] Perbarui `android/README.md`, CLAUDE.md (satu baris Progres), HANDOFF.md, catatan Obsidian.
