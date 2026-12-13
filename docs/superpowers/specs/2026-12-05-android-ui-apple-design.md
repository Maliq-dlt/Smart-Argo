# Tane Android · rancangan antarmuka 5 Desember

> Catatan desain awal. Rujuk [aplikasi Android](../../../android/README.md) untuk fitur dan pemeriksaan saat ini.

Tanggal: 2026-12-05. Pemilik keputusan: Maliq. Riset: `design-previews/reference-android-2026-12-05/NOTES.md`.

## Maksud dan alasan

Maliq menilai UI Android sekarang (hasil Codex 3 Des) "terlalu default dan jelek": semua kartu sama berat, kalimat panjang dengan istilah teknis, kartu "folder" dari komponen desktop, welcome dengan empat tombol bertumpuk dan layar setengah kosong, mode gelap "terlalu hijau". Ia ingin aplikasi yang terasa seperti aplikasi Apple: tenang, jelas, interaktif, halus 60 fps. UI adalah prioritas utama. Android dikerjakan dulu; arah yang sama nanti diturunkan ke web.

## Tujuan

1. Tata letak dengan hierarki jelas: satu hal yang paling penting di tiap layar, sisanya daftar berkelompok yang tenang.
2. Dua animasi khas yang berbeda: (a) masuk aplikasi, (b) login → dashboard.
3. Perpindahan layar dan menu halus, tanpa kedip, tanpa pantulan, tanpa blur.
4. Palet gelap baru yang elegan dan lembut; tema konsisten di semua layar, terang maupun gelap.
5. Bahasa sederhana untuk semua umur; tanpa istilah teknis di layar utama.

## Bukan tujuan

- Mengubah backend, RPC, firmware, atau logika data (`AgroViewModel` hanya disentuh untuk status UI baru).
- Web (menyusul setelah Android).
- Fitur baru di luar yang sudah ada; ini rombak tampilan dan alur.

## Anti-tujuan (gagal walau "jalan")

- Ada kedip: alpha turun ke latar di tengah transisi, layar kosong sesaat, atau konten muncul-hilang.
- Ada pantulan: pegas dengan overshoot, skala "pop", karet.
- Ada blur bergerak, shimmer, denyut, atau animasi berulang tanpa henti.
- Terlihat seperti template agen: kartu seragam bertumpuk, gradien hijau, ikon dalam lingkaran berwarna di setiap baris.
- Satu layar memakai gaya berbeda dari layar lain ("jomplang").

## Batasan

- Kotlin + Jetpack Compose, Compose BOM 2026.04.01, Haze 1.6.10, minSdk 26, targetSdk 36.
- Kit sendiri yang sudah ada (`Theme.kt`, `Kit.kt`, `Delight.kt`) dipertahankan dan diperbaiki, bukan diganti Material.
- Font: Fraunces Soft untuk judul, General Sans untuk teks lain.
- Navigasi tetap satu `AnimatedContent` di atas `Screen` di dalam `SharedTransitionLayout` (`MainActivity.kt`).
- Diff Codex 3 Des yang belum dikomit (14 berkas) dipertahankan; lapisan UI-nya ditimpa per fase, logikanya tidak dibuang.
- Wajib lolos: 412 dan 360 dp, terang dan gelap, teks 200%, API 30 dan 35, kurangi gerak.

## Pendekatan

| Pendekatan | Untung | Rugi | Keputusan |
| --- | --- | --- | --- |
| A. Langsung di Compose, dicoba di emulator per fase | Hasil asli 60 fps, langsung bisa dirasakan di HP | Revisi butuh build | **Dipilih Maliq** ("biar lebih kelihatan") |
| B. Mock HTML dulu | Revisi cepat | Gerak dan rasa tidak sama dengan HP; dinilai "setengah-setengah" | Ditolak Maliq |
| C. Merapikan UI Codex di tempat | Diff kecil | Masalahnya di struktur tata letak, bukan di detail | Ditolak (keputusan Claude) |

## Palet

Terang: tetap sistem "Sage dan lumut" yang disetujui 2026-11-12. Satu penyesuaian (keputusan Claude): `soft` `#DDEBC6` → `#E3E8D8`, karena limau pucatnya membuat kartu sorotan terasa terlalu hijau dan tidak sekeluarga dengan mode gelap baru.

Gelap: diganti. Dasarnya skala Radix Colors **olive** (abu-abu dengan sedikit nuansa kuning-hijau, MIT), aksennya sage pudar. Pratinjau: `design-previews/reference-android-2026-12-05/palette-dark.png`.

| Token | Lama | Baru | Catatan |
| --- | --- | --- | --- |
| canvas | `#111713` | `#111210` | olive-1 |
| cell | `#1F2823` | `#1A1B19` | antara olive-2 dan olive-3 |
| raised | `#25302A` | `#222420` | |
| separator | `#E8EDE6` 16% | `#383A36` | olive-6 |
| ink | `#E8EDE6` | `#ECEEEC` | olive-12, kontras 14,8 di cell |
| secondary | `#A5AFA7` | `#AFB5AD` | olive-11, kontras 8,3 |
| tertiary | `#6F7A72` | `#7A8177` | kontras 4,3 (hanya teks besar/ikon) |
| tint | `#A6CF8F` | `#B4C4A4` | sage pudar, kontras 9,4 di cell |
| onTint | `#132016` | `#151913` | kontras 9,6 di atas tint |
| soft | `#2B3823` | `#2A2D27` | |
| leaf / leaf2 | `#7FAE63` / `#98C57C` | `#8FA582` / `#A9BC9C` | daun tetap hidup tetapi tidak menyala |
| water | `#8CC3D6` | `#8FB3C0` | |
| warn | `#E3876C` | `#D8907A` | |
| sun | `#E9C46A` | `#D6BC82` | |
| okInk | `#CDB49A` | `#C9A086` | tanah liat, pemanis non-hijau |

Aturan: semua warna lewat token `AgroPalette`; tidak ada hex langsung di layar. Tes unit memeriksa kontras pasangan utama (ink/cell ≥ 7, secondary/cell ≥ 4,5, tint/cell ≥ 4,5, onTint/tint ≥ 4,5) di kedua tema.

## Struktur dan tata letak

Tab bar: kapsul kaca berisi tiga tab **Hari ini · Aktivitas · Akun**, ditambah tombol bulat **+** terpisah di kanan (siapkan pot atau perangkat), pola iOS 26. Kaca hanya di bar (keputusan 2026-11-16).

**Welcome** (pola How We Feel): judul serif dua baris di atas, maskot pot di tengah, dua tombol di jangkauan jempol ("Lanjut dengan Google", "Masuk dengan email"), tautan kecil "Coba tanpa akun". Tanpa pil melayang, tanpa ilustrasi bukit.

**Login**: sheet yang naik dari bawah di atas welcome (bukan halaman baru). Segmen Masuk/Daftar, field berkelompok, satu tombol utama. Maskot tetap terlihat di atas sheet dan bereaksi (menutup mata saat sandi diisi; perilaku lama).

**Hari ini** (menggantikan beranda Tanaman):
```
Jumat, 5 Desember
Selamat pagi, Maliq            (avatar)
┌──────────────────────────────┐
│ Cabai teras            CB-1  │
│ 42%                          │  angka serif besar
│ Siram besok pagi             │  satu kalimat biasa
│ ▁▂▃▅▆▇▆▅   24 jam            │  batang tipis
│ [ Sudah disiram ]            │  satu aksi
└──────────────────────────────┘
Teras
  ◔ Bawang        Cukup lembap  ›
  ◔ Cabai 2       Perlu air     ›
Dapur
  ◔ Anggrek       Belajar 3/7   ›
```
- Kartu fokus = pot yang paling butuh perhatian (urutan: perlu air > bacaan lama > belajar > aman). Kalau semua aman, kartu menampilkan pot terakhir dibuka dengan kalimat "Semua aman hari ini".
- Pot lain dikelompokkan per lokasi (situs kebun), baris dengan cincin kecil, nama, status satu-dua kata, chevron.
- Kosong: kartu fokus menjadi "Siapkan pot pertama" dengan maskot dan satu tombol.
- Memuat: tampilkan nilai terakhir yang tersimpan beserta "Diperbarui 5 menit lalu"; tanpa skeleton berdenyut.
- Pencarian dan kartu folder dihapus dari beranda.

**Detail pot** (dibuka dengan zoom dari kartu atau baris, gaya iOS 18):
- Panggung tanaman (`PlantScene`) dengan langit lokasi, angka besar, kalimat status, satu aksi.
- "Sorotan": dua atau tiga kalimat biasa ("Tanah lebih cepat kering minggu ini").
- Grafik dalam kartu: segmen 24 jam / 7 hari, batang tipis, telusur dengan jari (perilaku lama dipertahankan).
- Daftar berkelompok: Suhu, pH, Cahaya, Baterai; nilai rata kanan.
- Riwayat pot: tiga baris terakhir dan "Lihat semua".

**Aktivitas, Akun, dan layar lain** (Security, Rewards, Proofs, ManageProducts, Profile, DeleteAccount, DeviceSetup): memakai kit yang sama; Akun bergaya Pengaturan iOS (kepala profil, daftar berkelompok). DeviceSetup memakai pola langkah satu per satu dengan centang.

Istilah: "Indeks lembap 55 dari 100" → "42% lembap"; kode internal (T-CASE0, LATIHAN-1) tidak tampil di layar utama.

## Gerak

Prinsip: gerak hanya untuk menunjukkan asal dan tujuan sesuatu. Satu sistem untuk semua layar.

- Pegas: `dampingRatio = 1f` (tanpa lewat batas) untuk posisi dan ukuran; kekakuan 380 (elemen) dan 260 (layar).
- Pudar: tween 200–240 ms, kurva emphasized decelerate. Tidak pernah ada momen dua lapisan sama-sama transparan: lapisan lama tetap tampil (`KeepUntilTransitionsFinished`) sampai lapisan baru penuh.
- Skala minimal 0,96 saat masuk; tidak pernah di atas 1,0.
- Teks muncul per blok (naik 8 dp + pudar, jeda 40 ms antarblok), bukan per huruf.
- Angka bergulir dari nilai sebelumnya ke nilai baru; grafik digambar kiri ke kanan sekali (600 ms) saat pertama tampil, lalu hanya berinterpolasi.
- Perpindahan:
  - Tab: pudar silang 200 ms tanpa celah; lensa tab bar meluncur dengan pegas.
  - Masuk lebih dalam (push): layar baru masuk dari kanan, layar lama bergeser 30% ke kiri, sesuai gestur back prediktif.
  - Kartu/baris → detail: zoom dari batas elemen bersama.
- Kurangi gerak (`ANIMATOR_DURATION_SCALE` 0 atau setelan aksesibilitas): semua perpindahan menjadi pudar silang 150 ms, kedua animasi khas dilewati (ikon langsung di tempatnya).
- Haptik: ketukan ringan untuk aksi utama, centang seleksi untuk segmen dan tab.

### Animasi khas 1: masuk aplikasi (±700 ms)

1. `androidx.core:core-splashscreen`: latar splash = `canvas` (terang/gelap), ikon = tanda Caping Tane. Splash ditahan sampai sesi lokal terbaca, maksimal 600 ms.
2. Saat splash keluar, Compose menggambar tanda daun yang sama tepat di posisi dan ukuran ikon splash, lalu splash dilepas di frame yang sama (tanpa kilatan).
3. Tanda daun mengecil dan meluncur dengan pegas ke tempatnya di layar pertama: di atas judul Welcome untuk pengguna baru, atau di samping sapaan "Hari ini" untuk pengguna lama.
4. Mulai 200 ms, konten layar pertama naik 8 dp dan memudar masuk per blok.
5. Intro Liquid Glass lama (`Delight.kt`, AGSL) dihapus dari alur masuk.

### Animasi khas 2: login → Hari ini (±800 ms)

1. Tombol utama di sheet menampilkan status memuat di tempat (label → "Masuk…", tanpa spinner berputar cepat).
2. Saat sesi siap: sheet turun keluar (320 ms), maskot pot di atasnya meluncur dan berubah ukuran menjadi pot di kartu fokus Hari ini (elemen bersama `hero-pot`).
3. Kartu fokus tumbuh di sekitar pot; angka bergulir dari "—" ke nilainya; sapaan "Selamat pagi, Maliq" naik per blok.
4. Daftar pot di bawahnya muncul per kelompok (jeda 40 ms).
5. Bila data belum datang, kartu tampil dengan nilai tersimpan atau "—" dan angka bergulir saat data masuk; transisi tidak menunggu jaringan.

## Kinerja dan verifikasi

- Animasi lewat `graphicsLayer`/lambda agar tidak memicu rekomposisi per frame; blur Haze hanya di bar.
- Ukuran: `adb shell dumpsys gfxinfo id.smartagro.app framestats` setelah tiap alur khas; target frame janky ≤ 5% di emulator API 35. Uji di HP fisik bila tersedia (emulator tidak mewakili).
- Tiap fase: `build.ps1` (`testDebugUnitTest`, `lintDebug`, `assembleDebug`), tangkapan `tools/shots.mjs` (412/360 dp, terang/gelap, teks 200%), rekaman layar emulator untuk dua animasi khas diperiksa per frame (tidak ada frame dengan latar kosong atau alpha turun).
- Tes unit: kontras palet, urutan kartu fokus, label status bahasa biasa, jalur kurangi gerak.

## Fase

| Fase | Isi | Hasil yang bisa dilihat |
| --- | --- | --- |
| F0 Fondasi | Palet gelap baru + `soft` terang, token gerak, primitif transisi tanpa celah, intro lama dilepas, tes kontras | Seluruh app memakai warna baru |
| F1 Masuk aplikasi | core-splashscreen, serah-terima tanda daun, Welcome baru | Animasi khas 1 |
| F2 Login | Sheet login, animasi khas 2 | Login → Hari ini |
| F3 Hari ini | Kartu fokus, daftar per lokasi, kosong/memuat, tab bar kapsul + tombol + | Beranda baru |
| F4 Detail pot | Zoom, sorotan, grafik, daftar sensor, riwayat | Detail baru |
| F5 Layar lain | Aktivitas, Akun, Security, Rewards, Proofs, ManageProducts, Profile, DeleteAccount, DeviceSetup diselaraskan | Tidak ada layar "jomplang" |
| F6 Pemolesan | 200%, 360 dp, API 30/35, kurangi gerak, framestats, APK, dokumen | Siap ditinjau penuh |

Setiap fase diakhiri laporan singkat dan APK debug untuk dicoba Maliq. Commit hanya bila diminta.

## Diputuskan Claude saat pemeriksaan dokumen

- Pot tanpa lokasi (situs) masuk satu kelompok "Pot saya".
- Tombol **+** membuka sheet kecil dengan dua pilihan: "Siapkan pot" (wizard yang ada) dan "Pasang perangkat" (`DeviceSetup`).
- Langkah 2FA tampil sebagai halaman kedua di dalam sheet login; animasi khas 2 berjalan setelah kode diterima. Masuk dengan Google kembali ke welcome lalu menjalankan animasi khas 2 dari maskot welcome.
- Tes Robolectric yang memakai susunan lama (`AppFlowTest`, `AuthFlowTest`) diperbarui di fase yang mengubah layarnya.

## Diserahkan ke pembangun

- Nilai kekakuan pegas dan durasi persis dalam rentang di atas, disetel sambil melihat rekaman.
- Ikon tanda daun untuk splash (vektor dari tanda yang ada; adaptive icon tetap).
- Teks sapaan per waktu (pagi/siang/sore/malam) dan kalimat status, mengikuti istilah yang sudah ada di `Models.kt`.
- Nama komponen dan pembagian berkas, mengikuti pola kit yang ada.
