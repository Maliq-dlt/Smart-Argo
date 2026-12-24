# Tane Android

Aplikasi native Kotlin dan Jetpack Compose untuk Android 8.0 (API 26) ke atas. Tane memakai akun dan backend yang sama dengan [web](../README.md) dan [iOS](../ios/README.md). Pilih **Coba tanpa akun** untuk mempelajari aplikasi dengan data latihan.

![Enam layar latihan di emulator Android API 35: Hari ini saat gerimis, Catatan, Grafik, Akun dengan alat terbuka, Dompet Sinar, dan malam hujan](../docs/images/android.webp)

Di **Detail**, pilih **Sematkan pot ini** untuk memprioritaskan pot saat kabar island muncul. Kabar island memakai notifikasi native OS (Android 16 Live Updates / HyperOS HyperIsland / Samsung Now Bar / OPPO Live Alerts / vivo Origin Island) yang muncul otomatis hanya saat ada kejadian baru lalu menutup sendiri. Rilis terakhir: [v0.2.15](../docs/android-v0.2.15.md). Tampilan lensa kaca dan cuaca di bawah ini belum dirilis.

## Navigasi dan data

| Layar | Fungsi |
| --- | --- |
| Hari ini | Satu pot per layar, geser untuk pindah. Lensa di depan pot menunjukkan basahnya tanah, langit di belakangnya menunjukkan cuaca dan jam di tempat pot. Tombol tambah berada di luar tiga tab. |
| Detail pot | Bacaan kelembapan, suhu tanah, pH, kesegaran data, acuan perawatan dan pencatatan siram. Gunakan takaran yang dikonfirmasi pengguna. |
| Aktivitas | Catatan perawatan dan Grafik kelembapan, suhu tanah serta pH per jam. Celah pengukuran perlu dibedakan dari nilai nol. |
| Akun | Alat yang bisa dibuka menjadi tujuh bagian (ketuk atau geser ke samping), kartu Dompet Sinar, profil, tampilan, keamanan, produk dan kepemilikan, notifikasi, peringatan email serta penghapusan akun. |

Nagi memandu tindakan, Ritsu membantu membaca data. Pengaturan **Kabar di sekitar kamera** mengendalikan ringkasan pot di bagian atas aplikasi. Widget layar utama dan notifikasi berkala memakai mekanisme Android terpisah. Uji tampilan di sekitar kamera pada perangkat yang dituju.

[Dompet Sinar](../docs/energy-rewards.md) menampilkan saldo di sebuah kartu (ketuk atau geser untuk membaliknya) dan ringkasan energi. Saldo latihan terpisah dari saldo akun. Saat perangkat luring, periksa umur bacaan yang tersimpan sebelum mengambil keputusan. Data yang belum diterima tetap ditandai tidak tersedia.

## Cuaca di Hari ini

- Pot akun memakai cuaca dari server untuk lokasi luar ruangan yang punya koordinat. Tanpa koordinat atau di dalam ruangan, tidak ada cuaca yang ditampilkan.
- Di mode latihan hanya **Cabai halaman** yang memakai cuaca sungguhan (Open-Meteo, titik tengah kota Bandung). Pot lain memakai contoh cuaca dan jam supaya semua keadaan bisa dilihat, misalnya hujan pada malam hari.
- Arah angin menentukan miring hujan serta arah awan, daun, dan goyang tanaman. Butiran air di kaca berbeda di setiap pot dan setiap kali dibuka.
- Butiran air dan lensa butuh Android 13. Di versi lebih lama hujan dan awan tetap tampil tanpa pembiasan. Dengan animasi HP dimatikan, langit diam.
- Kode: `Air.kt` (langit, hujan, butiran), `PotLens.kt` (pot dan lensa), `Weather.kt` (data), `Demo.kt` (cuaca latihan). Tes: `AirTest.kt`.

## Menyiapkan build

1. Buka folder `android/` di Android Studio yang mendukung AGP 9.0.1. Gunakan JDK 21 dan SDK Android 36. Wrapper proyek memakai Gradle 9.3.0.
2. Gunakan [local.properties.example](local.properties.example) sebagai acuan `android/local.properties`. Atur `sdk.dir`, `SUPABASE_URL` (HTTPS) dan `SUPABASE_ANON_KEY` publik. Tambahkan `TURNSTILE_SITE_KEY` publik saat CAPTCHA diaktifkan. Build membaca nilai ini saat kompilasi. Simpan semua kredensial server di backend.
3. Untuk Google, setel `GOOGLE_WEB_CLIENT_ID` ke ID klien Web. Daftarkan klien Android untuk paket `id.smartagro.app` dengan SHA-1 sertifikat build yang dipakai. Uji di perangkat dengan Google Play Services.
4. Pilih emulator atau HP lalu tekan **Run**. Untuk menjalankan seluruh pemeriksaan debug dari root repositori di PowerShell, pastikan `JAVA_HOME` menunjuk JDK dan jalankan

```powershell
.\android\build.ps1
```

[build.ps1](build.ps1) menjalankan `testDebugUnitTest`, `lintDebug` dan `assembleDebug`. Cache Gradle dan data alat Android berada di `android/.cache/`. File sementara berada di `android/.tmp/`.

| Hasil | Lokasi dari folder Android |
| --- | --- |
| APK debug | `app/build/outputs/apk/debug/app-debug.apk` |
| Laporan pengujian | `.tmp/reports/testDebugUnitTest/index.html` dan `app/build/test-results/testDebugUnitTest/` |
| Lint debug | `app/build/reports/lint-results-debug.html` |

### Emulator dengan backend lokal

Jalankan `npm run backend:local` dari root. Pastikan `.env.local` mengarah ke lingkungan lokal. Di terminal PowerShell lain dari root, arahkan build debug ke host emulator untuk satu kali build.

```powershell
$anon = ((Get-Content -LiteralPath .env.local | Where-Object { $_ -like 'VITE_SUPABASE_ANON_KEY=*' }) -split '=',2)[1]
.\android\build.ps1 -Tasks @('assembleDebug','-PSUPABASE_URL=http://10.0.2.2:54321',"-PSUPABASE_ANON_KEY=$anon")
```

## Perangkat, kalibrasi dan tautan

**Akun > Produk & kepemilikan > Siapkan Wi-Fi & kalibrasi** memakai koneksi Wi-Fi lokal terpisah pada Android 10+. Isi nama jaringan `SmartAgro-xxxx` dan sandi label; setujui dialog Android. Rekam titik kering, rekam titik basah sampai firmware mengonfirmasi `saved=true`, kemudian simpan Wi-Fi rumah 2,4 GHz. `/save` memulai ulang ESP32 sehingga kalibrasi harus dilakukan lebih dahulu. Android 8-9 memakai petunjuk sambung manual dan portal browser. Kalibrasi pH mengikuti prosedur buffer khusus lewat portal sesuai manual probe, bukan wizard kelembapan.

Hanya request setup yang memakai `Network.openConnection` pada jaringan ESP32; proses aplikasi tidak dipindahkan ke jaringan tanpa internet. HTTP rilis dibatasi ke `192.168.4.1`; debug juga mengizinkan backend emulator `10.0.2.2`. Izin perangkat sekitar diminta saat pengguna menyambung pada Android 13+, izin lokasi pada Android 10-12. Sandi hanya di memori layar, tidak disimpan aplikasi. Konfirmasi Wi-Fi tersimpan belum membuktikan koneksi router atau pengiriman cloud; cek bacaan setelah HP kembali ke internet. Koneksi/pasangan sensor nyata masih memerlukan uji ESP32.

Tautan `https://live.smart-agro-demo.pages.dev/?serial=...#ekosistem` membawa nomor seri publik melalui login dan MFA. Kode aktivasi tetap terpisah. Untuk memeriksa asosiasi domain, bandingkan sertifikat distribusi dengan [assetlinks.json](../public/.well-known/assetlinks.json) lalu jalankan pada perangkat yang memasang APK rilis.

```powershell
adb shell pm verify-app-links --re-verify id.smartagro.app
adb shell pm get-app-links id.smartagro.app
```

Lihat [prosedur firmware](../firmware/README.md), [uji bangku](../firmware/UJI-BANGKU.md) dan [API perawatan](../docs/sensor-care-api.md). Catat hasil uji terpisah untuk jaringan setup, koneksi internet, kalibrasi dan penerimaan paket.

## Keamanan dan distribusi

Sesi lokal dilindungi Android Keystore. `MainActivity.kt` mengaktifkan `FLAG_SECURE` saat menampilkan informasi sensitif, termasuk MFA, kode pemulihan, tantangan aktivasi dan transfer. Uji autentikasi, notifikasi, tautan aplikasi dan alur kembali dari latar belakang dengan konfigurasi rilis.

Identitas paket `id.smartagro.app` dipertahankan agar instalasi lama bisa diperbarui. Periksa `versionName` dan `versionCode` di [app/build.gradle.kts](app/build.gradle.kts) untuk build lokal. Lihat [GitHub Releases](https://github.com/Maliq-dlt/Smart-Argo/releases) untuk APK yang dipublikasikan. Aplikasi membuka halaman rilis stabil `android-vX.Y.Z` yang lebih baru. Pengguna menentukan kapan memasangnya.

Gunakan pasangan penandatanganan rilis yang cocok di `android/.private/` dan simpan cadangan terenkripsi `release.p12` serta `release.properties`. [prepare-release.ps1](prepare-release.ps1) hanya diperlukan untuk menyiapkan identitas baru. Kehilangan kunci distribusi langsung menghalangi pembaruan aplikasi yang sudah terpasang.

```powershell
.\android\build.ps1 -Tasks @('testDebugUnitTest','lintDebug','assembleRelease','lintRelease')
```

APK rilis berada di `android/app/build/outputs/apk/release/app-release.apk`. Periksa dengan `apksigner verify --verbose --print-certs`, cocokkan identitas sertifikat, simpan mapping R8 dari `app/build/outputs/mapping/release/` dan uji pembaruan dari versi sebelumnya. Sertifikat debug berbeda. Lindungi data pengguna sebelum mengganti instalasi.

## Pemeriksaan sebelum rilis

- Uji layar kecil, tema terang dan gelap, teks 200%, pengurangan gerak, navigasi cepat dan buka kembali dari latar belakang.
- Bedakan uji latihan dari akun tersambung. Periksa pembatasan akses pot, sinkronisasi jurnal, data kedaluwarsa dan kegagalan jaringan.
- Periksa [Data safety](../docs/play-data-safety.md) terhadap APK yang akan diajukan. Hasil unit test dan build lokal belum membuktikan alur pada HP fisik.
