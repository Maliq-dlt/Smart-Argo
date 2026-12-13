# Tane · Aktivitas dan sematan pot

12 Desember 2026 · Codex · Cabang `codex/ios-foundation` · Acuan awal `1b0dcd1`

Maliq meminta Codex melanjutkan pekerjaan mobile Claude setelah verifikasi backend. Acuan kerja adalah [rencana bagian 22 dan 25–27](superpowers/plans/2026-12-06-android-premium-maskot-grafik-tanaman.md) dan [paritas F0–F5](2026-12-12-paritas-tane.md). Rencana Android lama menandai F0–F6 selesai. Istilah “F0F” saya tafsirkan sebagai urutan fase tersebut.

## Cara mencoba di Android

1. Pilih **Coba tanpa akun**. Di **Hari ini**, buka Cabai teras lalu aktifkan **Sematkan pot ini** di bawah saran perawatan.
2. Kembali ke **Hari ini**. Cabai balkon tetap menjadi prioritas karena kelembapannya 31%. Indikator kamera mengikuti Cabai teras dengan kelembapan 55%. Ketuk indikator untuk membuka kartu, lalu ketuk lagi untuk membuka pot.
3. Sematkan pot lain untuk mengganti pilihan. Matikan sakelar pada pot yang disematkan untuk kembali ke prioritas otomatis. Jika indikator dinonaktifkan, buka **Akun → Tampilan**.
4. Buka **Aktivitas → 7 hari**. Ketuk balok untuk membaca hari dan jam. Geser mendatar untuk memutar. Pilih **Datar** untuk menelusuri jam tanpa perspektif. Sentuh grafik kapsul untuk membuka rincian sensor.

## Pilihan desain dan implementasi

| Bagian | Keputusan dan alasan |
|---|---|
| Kaca dan gerak | Pertahankan kontrol kaca, warna, tipografi dan maskot Tane. Bidang data tetap padat agar teks dan warna indikator tidak berubah mengikuti latar. Gerak dipakai untuk melacak perpindahan sel yang sama. Pengurangan gerak mematikan transisi timbul dan luncuran. |
| Aktivitas Android | Melanjutkan `Charts.kt` dan `ActivityScreen.kt` milik Claude. Cincin dan legenda ditumpuk jika kolom terlalu sempit. Pergantian Datar/Timbul selama 700 ms, petak per jam, putar mendatar dan ketuk terpisah. Nama hari ada di tampilan datar. Tampilan timbul memberi petunjuk urutan tetap dan pembacaan per jam. |
| Teks besar | `Gauges.kt` mengukur label menurut ukuran teks sistem. Kedua ujung diprioritaskan. Label tengah ditampilkan jika muat. Angka di pusat cincin dibatasi ukurannya, nilai penuh mengikuti skala teks di legenda. Area ringkasan mempertahankan tinggi saat jam dipilih. |
| Sematan Android | `DetailScreen.kt`, `AgroViewModel.kt`, `IslandPinStore.kt`, `Island.kt`. Satu sematan di perangkat per akun dan alamat backend, ruang latihan terpisah. Hanya daftar pot aktif yang berhasil dimuat yang dapat membatalkan sematan usang. Menghapus akun juga membersihkan sematan. Urutan pot, sensor, pengiriman peringatan dan kendali penyiraman tetap terpisah. |
| Aktivitas iOS | `ActivityGardenAccountViews.swift`, `ActivityCapsules.swift`, `SensorChartView.swift` dan `WeeklyActivity.swift` memakai `ActivityCharts.swift` di TaneCore. Kartu mingguan menyatukan dua grafik lama. Pemilih hari mempertahankan rata-rata dan jumlah bacaan. Canvas menggambar 168 sel memakai proyeksi yang sama untuk sentuhan. Tersedia aksi VoiceOver dan mode gerak terbatas. Grafik garis di Detail tetap tersedia. |
| Perhitungan | Kapsul memperlihatkan nilai terendah dan tertinggi setiap 30 menit untuk 24 jam, atau tiap 4 jam untuk 7 hari. iOS juga mendukung 30 hari dengan interval 24 jam. Ritme memakai tujuh tanggal lokal. Bacaan nol tetap terhitung. Jeda data tidak ditafsirkan sebagai kondisi kering. |
| Pantauan iOS | Kontrol `PlantMonitorControl` sudah tersedia untuk Live Activity mulai iOS 16.2. Pengguna memilih **Mulai pantauan**, **Pindah ke pot ini** atau **Hentikan pantauan**. Alur ini masih perlu diuji di perangkat. |

## Tinjauan layar dan prioritas

Penilaian visual berasal dari emulator Android API 35 dalam mode latihan. Untuk alur yang membutuhkan akun, dasar penilaian adalah kode dan hasil [pengujian layanan sebelumnya](2026-12-12-keamanan-asisten-cuaca.md). Prioritas berikut merupakan rekomendasi.

| Layar | Temuan dan tindakan berikutnya |
|---|---|
| Masuk dan perkenalan | Ajakan utama dan tombol latihan masih terjangkau pada 360 dp dengan teks 200%. **P1** periksa keyboard, tantangan masuk dan pemulihan pada kedua OS menggunakan akun uji. |
| Hari ini | Satu pot prioritas, alasan dan tindakan langsung memudahkan keputusan. Sematan terpisah menjaga peringatan pot lain tetap terlihat. **P1** uji penamaan dua pot yang serupa dan indikasi kesegaran data saat koneksi kembali. |
| Detail | Saran dan tombol catat muncul sebelum sematan. **P1** uji perbedaan bacaan sensor dan cuaca luar di akun yang mempunyai pot dalam dan luar ruangan. |
| Aktivitas dan jurnal | Tampilan datar lebih mudah untuk mencari jam. Timbul berguna untuk melihat pola. **P0** cocokkan pilihan hari dan satuan di iOS. **P1** uji VoiceOver, TalkBack dan jurnal saat data kosong atau terputus. |
| Akun dan pantauan | Tema dan preferensi memiliki tempat tersendiri. **P0** cek izin Live Activity ditolak, pergantian pot, layar kunci dan keluar akun di iPhone. **P1** cek penerimaan notifikasi lintas perangkat. |
| Maskot dan asisten | Nagi dapat menutupi bagian kartu yang dekat bilah bawah. **P1** utamakan area sentuh dan keterbacaan ketika pengguna menelusuri angka. Uji jawaban pada perangkat dengan akun uji terpisah. |
| Alat dan Dompet Sinar | **P1** verifikasi alur penyambungan, pemulihan dan konsistensi saldo pada dua perangkat nyata. Tur latihan tidak membuktikan transaksi perangkat nyata. |

### Referensi yang disaring

- [Planta](https://getplanta.com/) menonjolkan jadwal perawatan tiap tanaman, panduan dan pengingat. Untuk Tane, dahulukan alasan peringatan dan waktu pengukuran berikutnya. Android sudah memiliki pemeriksaan berkala, sedangkan iOS mengevaluasi snapshot. Hindari menambah pengingat ganda.
- [Netatmo](https://www.netatmo.com/en-eu/smart-weather-station) memisahkan sensor dalam dan luar serta menyediakan notifikasi perubahan. Tane perlu mempertahankan pembedaan sensor tanah dan cuaca lokasi, termasuk saat lokasi belum diketahui.
- [PictureThis](https://www.picturethisai.com/) mengutamakan identifikasi foto. **P2** pertimbangkan hanya bila kebutuhan pengguna terbukti. Prioritas sekarang adalah ketepatan bacaan, privasi dan keterbacaan.
- [Riset visual Claude bagian 25a](superpowers/plans/2026-12-06-android-premium-maskot-grafik-tanaman.md) mencatat pola grafik Apple Health dan Contribution Skyline dari 21st.dev. Tane memakai interval dan ambang perawatan sendiri. Tidak ada kode komponen web atau dependensi visual baru yang disalin.

## Verifikasi dan bukti

| Pemeriksaan | Hasil |
|---|---|
| Gradle 9.3.0 dari `android` dengan `:app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | APK debug berhasil. 211 tes di 34 kelas lulus tanpa dilewati. Lint 0 galat, 33 peringatan. `IslandTest` mencakup sematan, pemisahan akun dan pemulihan pilihan otomatis. `ChartsTest` menambah kasus label sempit. |
| Emulator API 35 khusus pengujian | Instalasi APK diperiksa lewat SHA-256. Mode latihan, 360 dp terang termasuk teks 200% dan skala animator 0, 412 dp gelap. Beranda, sematan dan buka ulang, pindah pot, lepas, Aktivitas, Akun, putar grafik dan baca sel. |
| Swift 6.1 di Docker Linux | `swiftc -frontend -parse` untuk sumber aplikasi, TaneCore dan tes TaneCore. `swift test` menjalankan 4 XCTest di paket terisolasi berisi Garden, TelemetryModels, CareRules, DemoCatalog dan ActivityCharts. Cakupan meliputi rentang, jam lokal, tengah malam, rata-rata berbobot dan koordinat sentuhan. |
| Web | `npm run typecheck`, `npm run lint`, `npm run test` dan `npm run build` berhasil. 343 tes lulus. Satu peringatan Fast Refresh di ChartScrub, peringatan Vite tentang dua font dan ukuran berkas hasil build. |
| Backend dan diagram | [Verifikasi tahap sebelumnya](2026-12-12-keamanan-asisten-cuaca.md) mencatat 224 tes Docker dan 26 diagram. Tidak ada perubahan kontrak backend pada tahap mobile. |

Sepuluh putaran Akun → Hari ini → Aktivitas menghasilkan 30 ketukan dalam 6,65 detik melalui ADB. Proses tetap sama dan Aktivitas kembali ke posisi gulir sebelumnya. Jeda skrip 100 ms ditambah waktu pemanggilan ADB. Pemeriksaan ini tidak mengukur setiap frame atau menjamin tidak ada kedipan.

`git diff --check` dan pemeriksaan tautan laporan lulus. Git memberi peringatan konversi LF ke CRLF pada beberapa berkas kerja Windows.

### Tangkapan emulator

| Grafik timbul · terang | Datar · teks 200% | Setelah diputar · gelap |
|---|---|---|
| ![Ritme tujuh hari pada layar terang](images/tane-ritme.webp) | ![Jam yang dipilih saat teks diperbesar](images/tane-ritme-besar.webp) | ![Pilihan balok setelah diputar](images/tane-ritme-gelap.webp) |

[Sematan pot](images/tane-sematan.webp) · [Beranda setelah aplikasi dibuka ulang](images/tane-sematan-beranda.webp) · [Grafik kapsul dengan teks besar](images/tane-kapsul-besar.webp)

### Berkas sementara

Emulator khusus `tane35` sudah dihentikan. Tinjauan persetujuan otomatis menolak perintah PowerShell untuk menghapus `.tmp/tane-mobile/avd` (ukuran berkas logis sekitar 4,1 GiB) dan sebelumnya menolak pembersihan `.tmp/tane-defense-1212`. Keduanya tetap lokal. Jangan masukkan konfigurasi pengujian atau cache ke Git.

### Batas bukti dan alih tugas

- **Codex** menyelesaikan perubahan lokal. Tidak ada commit, push atau deploy. Hasil lokal tidak mengukur ketahanan produksi. Android belum diuji dengan akun nyata untuk fitur sematan, dan kehalusan 60/120 Hz, suara serta getaran perlu dinilai pada ponsel fisik.
- **Claude** dapat melanjutkan dari [F5](2026-12-12-paritas-tane.md). Jalankan kompilasi SwiftUI dan seluruh XCTest di Xcode, lalu periksa perangkat dengan dan tanpa Dynamic Island. Uji pergantian cepat antartab, kalender lokal, VoiceOver dan pengurangan gerak. Pemeriksaan sintaks Swift di Linux belum memeriksa tipe SwiftUI atau target ActivityKit.
- **Antigravity** dapat membandingkan tangkapan tema terang dan gelap dengan iPhone, terutama kontras grafik, jarak label, Nagi di dekat tab dan pembesaran teks. Catat perangkat, versi OS, ukuran huruf dan hasil pada laporan berikutnya.
