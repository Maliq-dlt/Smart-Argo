# Tane · Checkpoint Codex untuk Claude dan Gemini/Antigravity

13 Desember 2026 WIB · Tahap 29–31 · Cabang `codex/ios-foundation` · Titik awal `1b0dcd1`

Maliq sedang menguji bersama Claude. Baca perubahan pada disk sebelum melanjutkan. Jika Claude sudah mengganti suatu bagian, pertahankan versinya dan ambil pekerjaan lain. Checkpoint ini berdiri sendiri agar catatan bersama tetap utuh. Untuk status tahap 29–31 gunakan laporan ini setelah [audit tahap 28](2026-12-13-notch-island.md).

## Pratinjau yang dipilih

[Island interaktif](previews/notch-island.html) · [Video Island](previews/notch-island.mp4) · [Studi kontrol](previews/tane-components.html) · [Video cuaca](previews/weather.mp4) · [Video slider](previews/slider.mp4) · [Tipografi](previews/tipografi.webp)

[![Satu kabar di dalam kapsul Tane](previews/notch-island.webp)](previews/notch-island.mp4)

| Tahap | Hasil |
|---|---|
| 29 · Island | Satu kabar tampil di dalam kapsul. Nagi mendampingi tindakan dan Ritsu membawakan data sensor. Beberapa kabar memperlihatkan kartu terdepan dengan dua tepi bertingkat. Ketuk untuk membuka daftar. Penutupan kartu hanya mengubah pratinjau. |
| 29 · Gerak | Kapsul menguncup 4,5% secara horizontal, mengembang dan memunculkan riak dalam 648 ms. Kartu mulai masuk pada 150, 315 dan 480 ms. Wallpaper serta tanaman tidak ditransformasi oleh gestur Island. Kurangi Gerakan melewati animasi. |
| 30 · Kontrol | Pemilih pot dan panel cuaca muncul dari tombolnya. Pengaturan gerak memakai `drop: 0`, `throw: 8`, `crossDamping: 1` dan `openDelay: 0`. Slider memakai WebGL2 dan beralih ke kontrol bawaan jika renderer tidak tersedia. Studi ini menggunakan data contoh lokal. Integrasi kontrol baru ke layar native belum diuji. |
| 30 · Huruf | Judul Fraunces mempertahankan karakter Tane. Inter Medium 500 untuk angka tabular dan keterangan ringkas, Regular 400 untuk penjelasan di studi. Android memakai Inter Medium pada Island. Lisensi [Inter OFL](previews/OFL-Inter.txt) disertakan. |

Acuan [BeUI Dynamic Island](https://21st.dev/@starc007/components/be-ui-dynamic-island), [Toast](https://liquidglass.onemorethink.dev/docs/toast), [Dropdown Menu](https://liquidglass.onemorethink.dev/docs/dropdown-menu), [Popover](https://liquidglass.onemorethink.dev/docs/popover), [Slider](https://liquidglass.onemorethink.dev/docs/slider) dan [BoardUI Stat Cards](https://www.boardui.com/components/stat-cards). Bagikan tautan sebelum menerapkan konsep gerak baru.

## Tahap 31 · Perubahan aplikasi

- [Island Android](../android/app/src/main/java/id/smartagro/app/Island.kt) dan [pemilihan kabar](../android/app/src/main/java/id/smartagro/app/IslandNews.kt) mempertahankan sematan. Satu ringkasan per pot mencakup kebutuhan air, suhu panas, baterai lemah, data tertunda, tanah basah atau status biasa. Pada pot yang sama panas didahulukan. Lintas pot Android mendahulukan kebutuhan air, sedangkan iOS mempertahankan prioritas panas sesuai tes yang sudah ada.
- Perubahan nilai pada kondisi yang sama tidak memicu pembukaan ulang. Alarm baru dapat membuka kapsul selama lima detik dengan penyesuaian waktu aksesibilitas Android. Pot tambahan muncul di bawah kapsul, ringkas dengan jumlah tambahan bila lebih dari satu. Ketukan pertama pada tumpukan membuka daftar, ketukan pada kartu memilih pot. Perangkat yang mendukung memakai blur lokal dari backdrop aplikasi.
- [WorkManager](../android/app/src/main/java/id/smartagro/app/CareNotifications.kt) mengambil `my_unit_overview` untuk opsi `soil_hot` saat notifikasi aktif. Suhu tanah minimal 35 °C harus terukur oleh sensor yang sah, segar dan tersinkron. Jika permintaan tambahan gagal, riwayat episode panas tetap disimpan dan jalur tanah kering, baterai serta perangkat diam tetap tersedia. Pemeriksaan berkala sekitar satu jam memerlukan jaringan dan bisa ditunda Android.
- [MainActivity](../android/app/src/main/java/id/smartagro/app/MainActivity.kt) memeriksa tujuan ketukan terhadap daftar pot aktif akun setelah pemulihan sesi. Tautan tidak memakai katalog cache, akun latihan, login maupun MFA. Pengingat di luar aplikasi memakai saluran sistem dengan izin pengguna. Tidak ada overlay lintas aplikasi.
- [TaneCore](../ios/Sources/TaneCore/LiveActivityState.swift) dan [notifikasi iOS](../ios/App/Sources/CareNotificationsManager.swift) menggunakan pemeriksaan sampel yang sama untuk suhu. Pembacaan terbaru yang tidak sah tidak diganti dengan angka lama. Tegangan kedaluwarsa tidak ditampilkan. Notifikasi lokal iOS tetap bergantung pada pembaruan data aplikasi. ActivityKit masih memakai `pushType: nil`.

## Bukti dan batas pengujian

| Pemeriksaan | Hasil |
|---|---|
| `node tests/notch-island-preview-browser.mjs` | Lulus pada lebar 320, 360 dengan gerak dikurangi, 390, 768 dan 1360 px. Pengujian meliputi satu kabar, tumpukan, gestur, kontrol dan posisi panel. |
| `ffprobe` | Island 14 detik, 840 frame pada 1360 × 880. Cuaca 5,2 detik, 312 frame dan slider 5 detik, 300 frame pada 780 × 1688. Video dirender 60 fps di Chrome. |
| `npm test`, `npm run typecheck`, `npm run lint`, `npm run build` | 343 tes lulus. Typecheck dan build berhasil. ESLint mencatat peringatan Fast Refresh di ChartScrub. Vite mengingatkan tentang fon dan ukuran bundle. |
| Android Gradle 9.3.0 | `:app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleBenchmark --continue` berhasil. 217 tes lulus, tanpa tes yang dilewati. Lint debug mencatat 34 peringatan dan 0 galat. APK debug 18,72 MiB dan benchmark 3,24 MiB. Keduanya lolos pemeriksaan integritas ZIP. |
| Android API 35 | APK debug terpasang di emulator lokal. Mode latihan menampilkan sematan Cabai teras. Menggulir dan memilih Cabai sudut membuka detail yang cocok. Tur ini dilakukan sebelum revisi terakhir tumpukan ringkas. Interaksi revisi terakhir diuji dengan Compose/Robolectric. |
| Swift 6.1 di Docker Linux | `swiftc -frontend -parse` lulus untuk aplikasi, widget, TaneCore dan tes. `swift test -j 2` lulus 8 XCTest dalam paket Foundation terisolasi, termasuk 4 tes Island. Pengujian ini belum mencakup build Xcode, pengiriman iOS atau tampilan di iPhone. |
| Git | `git diff --check` lulus. Tidak ada commit, push atau deploy dari tahap ini. |

Log lokal berada di `.tmp/tane-defense-1212/android31.log`, `.tmp/tane-mobile/ios31.log` dan `.tmp/tane-notice/checked.log`. Gambar Compose untuk revisi tumpukan terakhir ada di `android/.tmp/screenshots/island/2-buka.png`.

## Pengecekan berikutnya

1. Codex menunggu arahan dan hasil uji bersama Claude. Saat dilanjutkan, uji dua pot nyata, notifikasi dalam kondisi aplikasi tertutup, perubahan izin, sesi berakhir dan perpindahan akun. Pastikan pemilihan pot tetap benar. Belum ada bukti pengiriman latar langsung dari server atau hasil uji fisik 60 fps.
2. Claude dapat memvalidasi dengan Xcode, iPhone, Dynamic Island, VoiceOver dan privasi layar kunci. Pastikan tidak ada dua jalur yang mengirim kabar sama.
3. Gemini/Antigravity dapat membandingkan tumpukan terakhir dengan pratinjau, termasuk ukuran font besar, mode terang dan gelap, gerak dikurangi, tombol kembali dan ketukan cepat. Ukur waktu frame di perangkat fisik melalui Perfetto atau Instruments. Target 16,67 ms pada 60 Hz dan 8,33 ms pada 120 Hz.

## Atribusi GitHub saat publikasi

Pisahkan perubahan nyata tiap agen menggunakan diff per berkas dan per bagian. Beberapa berkas sudah berisi kontribusi sebelumnya. Pertahankan penulis utama dan kredit yang sah dari Claude. Pada commit yang memuat perubahan Codex, beri satu baris kosong setelah isi pesan lalu gunakan format yang sudah dipakai pada `b266673`.

```text
Co-Authored-By: Codex <codex@openai.com>
```

Jika satu commit berisi pekerjaan kedua agen, pertahankan dua baris atribusi sesuai identitas yang memang digunakan. Periksa kembali trailer setelah squash dan pada commit akhir di cabang utama. [GitHub mengaitkan kredit dengan alamat yang terhubung ke akun](https://docs.github.com/en/pull-requests/committing-changes-to-your-project/creating-and-editing-commits/creating-a-commit-with-multiple-authors). [Daftar Contributors](https://docs.github.com/en/repositories/viewing-activity-and-data-for-your-repository/viewing-a-projects-contributors) memiliki syarat terpisah. Jangan menjanjikan kemunculan di daftar tersebut. Hindari commit kosong atau perubahan buatan demi statistik.
