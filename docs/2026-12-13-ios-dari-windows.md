# Menjalankan proyek iOS dari Windows · WSM dan xtool

13 Desember 2026 · bagian 29i · Claude. Belum ada yang dipasang; dokumen ini hanya analisis.

## Keadaan sekarang

- `ios/` dibangun XcodeGen (`project.yml`): aplikasi iOS 16, ekstensi `TaneWidgets` (widget dan Live Activity), tes unit dan `Assets.xcassets`.
- Logika `TaneCore` sudah diuji di Linux lewat Docker `swift:6.1-jammy`, dan berkas SwiftUI baru diperiksa sintaksisnya. Kompilasi SwiftUI, Simulator, VoiceOver dan Live Activity butuh Xcode. Itu dijalankan CI macOS (`.github/workflows/ios.yml`), yang baru bisa jalan setelah push diizinkan.
- Mesin ini memakai AMD Ryzen AI 9 HX 370 (12 inti, 24 utas), RAM 31 GB, hypervisor aktif, ruang kosong C: 171 GB dan D: 221 GB. WSL2 hanya berisi `docker-desktop`; belum ada distro Ubuntu.

## WSM (mxhm11cr/WSM · Apache-2.0 · v0.2.7)

- **Isinya:** mesin virtual macOS (QEMU, OpenCore, Windows Hypervisor Platform). Aplikasi Mac tampil sebagai jendela Windows, termasuk Xcode, iOS Simulator dan penerusan USB.
- **Kebutuhan:** Simulator butuh RAM 16 GB di PC, 8 GB untuk macOS dan 6 vCPU atau lebih. Mesin ini cukup. Pemasangan awal 40–60 menit dan memakan sekitar 20 GB. macOS diunduh dari Apple.
- **Manfaat untuk Tane:** paling dekat dengan "melihat langsung". Proyek bisa dibangun dengan `xcodegen` dan `xcodebuild` apa adanya, lalu di Simulator kita bisa
  - memeriksa tampilan, gerak, VoiceOver dan Live Activity,
  - merekam dengan `simctl` untuk `motion_audit.py`,
  - menuntaskan 25d, 26b dan F5.
- **Risiko:**
  - Dukungan AMD baru diuji pengembangnya di Intel (catatan README), jadi Ryzen di mesin ini belum terjamin.
  - Grafik Metal lewat GPU virtual bergantung pada driver.
  - **Lisensi macOS hanya mengizinkan macOS dijalankan di perangkat Apple.** Menjalankannya di PC biasa melanggar syarat itu. Keputusan ada di Maliq.

## xtool (xtool-org/xtool · MIT · v1.24.0, 2.0 beta)

- **Isinya:** pengganti Xcode lintas platform. Paket SwiftPM dibangun menjadi aplikasi iOS di Linux atau WSL, ditandatangani dengan Apple ID, lalu dipasang ke **iPhone fisik** lewat USB (usbmuxd + usbipd).
- **Tanpa Simulator:** Simulator hanya ada di macOS. Hot reload 2.0 pun hanya untuk macOS.
- **Kebutuhan:**
  - distro WSL Ubuntu,
  - Swift 6.4, usbmuxd dan usbipd,
  - `Xcode.xip` 27.1 dari akun Apple (unduhan berlogin; syarat lisensi Xcode juga membatasi SDK ke komputer Apple),
  - Apple ID untuk penandatanganan.
- **Cocok dengan proyek kita?** Sebagian.
  - Versi 1.x memakai tata letak SwiftPM + `xtool.yml`, sehingga `ios/` harus disusun ulang.
  - Versi 2.0 beta bisa membangun `xcodeproj`, tetapi di Linux katalog aset belum didukung, jadi `Assets.xcassets` (ikon) tidak ikut.
  - Ekstensi widget didukung (panduan Appex). Live Activity tetap perlu diuji di iPhone.

## Rekomendasi

1. **Jalur utama tetap CI macOS.** Begitu push diizinkan, `ios.yml` membangun dan menguji di Xcode asli tanpa masalah lisensi. Hasilnya log dan tangkapan, bukan tampilan langsung.
2. **Bila Maliq punya iPhone:** coba xtool 2.0 beta di WSL Ubuntu pada cabang percobaan, untuk melihat aplikasi berjalan di HP sungguhan. Ikon dari katalog aset belum ikut.
3. **WSM hanya bila Maliq menerima risiko lisensi** dan mau mencoba dukungan AMD yang belum teruji. Jika berhasil, ini satu-satunya cara memakai Simulator dari mesin ini.

Keputusan Maliq diperlukan: ada iPhone atau tidak, izin push untuk CI, dan apakah WSM boleh dicoba.
