# Tane · Notch Island dan bahasa gerak

**13 Desember 2026 · Codex · Tahap 28 · Analisis dan pratinjau**

Pengguna memilih BeUI Dynamic Island untuk kapsul dan Liquid Glass Toast dari Onemorethink sebagai acuan utama komposisi dan animasi. Aplikasi Android, iOS, web dan backend belum diubah pada tahap ini.

[Video 13 detik](previews/notch-island.mp4) · [Coba di browser lokal](previews/notch-island.html) · [Tampilan tumpukan](previews/notch-island.webp)

[![Studi gerak Tane dengan daftar kabar tiga pot](previews/notch-island.webp)](previews/notch-island.mp4)

Untuk mencoba interaksi, buka berkas HTML dari salinan repositori. Pilih kondisi, ketuk tumpukan, geser satu kartu atau gunakan tombol tutup. **Ringkas** mempertahankan kabar dan **Bersihkan** menutup kartu. Data kebun tidak berubah. **Mengapa?** membuka alasan perawatan. Mode **Kurangi gerak** menghentikan pemutaran dan mengikuti preferensi sistem.

## Apa yang perlu dilihat

| Waktu video | Hal yang diperiksa |
|---|---|
| 0–2 dtk | Kapsul tetap mengelilingi kamera. Satu kartu keluar tepat di bawahnya, disertai riak singkat. |
| 2–5 dtk | Kartu belakang terlihat 10 px. Ketukan membuka nama pot, status dan satu nilai per baris. Ringkas mengembalikan susunan tanpa memindahkan kamera. |
| 5–9 dtk | Warna matahari dan angka berganti saat tanah panas. Penjelasan baru muncul setelah diminta. |
| 9–13 dtk | Data terlambat menampilkan usia bacaan. Setelah mencatat siram, tanda centang hanya mengonfirmasi catatan. Kelembapan baru menunggu sensor. |

Video merupakan render terkontrol 780 frame pada 60 fps di Chrome. Ini studi interaksi menggunakan HTML, CSS dan JavaScript lokal. Tidak ada SDK baru, panggilan layanan, notifikasi perangkat atau simulasi hasil sensor sungguhan. Ilustrasi cabai, identitas dan fon berasal dari proyek. Efek kaca memakai lapisan tembus cahaya dan blur. Pembiasan WebGL2 penuh tidak diterapkan.

## Keputusan desain

**Pertahankan satu titik perhatian.** Kapsul memuat ikon dan satu nilai yang menjelaskan keadaan terkini. Kartu menambahkan nama pot dan tindakan. Pertahankan sematan pengguna saat peringatan pot lain masuk. Sorotan pada kartu baru boleh sementara, lalu kapsul tetap kembali ke pot sematan.

| Kondisi | Ringkas | Ketika dibuka | Di luar aplikasi |
|---|---|---|---|
| Tanah di bawah acuan, data segar | Tetes · 31% | Cabai balkon · Perlu air | Kirim satu peringatan setelah verifikasi acuan dan catatan siram terakhir. |
| Tanah panas | Matahari · 36° | Tanah panas · Beri naungan | Ikuti preferensi suhu tanah. Bedakan suhu sensor dari ramalan cuaca. |
| Terlalu basah | Gelombang · 86% | Tunda penyiraman | Tampilkan di aplikasi dahulu agar tidak memenuhi pusat notifikasi. |
| Tegangan rendah | Baterai · 3,3 V | Periksa panel surya | Beri tahu bila alat melaporkan baterai lemah. |
| Kiriman terhenti | Sinyal · 2 jam | Periksa daya dan Wi-Fi | Tampilkan umur bacaan. Hentikan rekomendasi berbasis angka lama. |
| Siram tercatat | Daun · ✓ | Menunggu bacaan berikutnya | Cukup konfirmasi di layar tempat pengguna mencatat. |

Angka di tabel adalah contoh visual. Pengambilan keputusan tetap memakai status server, usia dan mutu data, ambang tanaman serta izin pemilik. Notifikasi pribadi memakai ringkasan netral di layar terkunci bila pratinjau disembunyikan. Jangan ungkap alamat, identitas akun atau isi percakapan AI.

**Urutan yang disarankan untuk aplikasi.** Singkirkan pengukuran kedaluwarsa sebelum mengambil keputusan. Tampilkan panas atau kering yang terverifikasi, kemudian masalah alat, kemudian status biasa. Jika air baru dicatat tetapi respons sensor kecil, utamakan pemeriksaan aliran dan probe sebelum menyarankan air tambahan. Penutupan kartu hanya memengaruhi presentasi. Antrean contoh dibatasi tiga kartu, satu per nama contoh. Produk harus memakai identitas akun, backend, pot, perangkat dan kejadian, menggabungkan tampilan per pot tanpa kehilangan kejadian berbeda. Hapus data tampilan dan batalkan notifikasi lama saat sesi berubah.

## Yang sudah tersedia di perangkat

| Permukaan | Bukti pada kode saat ini | Pekerjaan berikut |
|---|---|---|
| Android di dalam Tane | [Island.kt](../android/app/src/main/java/id/smartagro/app/Island.kt) dan [IslandNews.kt](../android/app/src/main/java/id/smartagro/app/IslandNews.kt) menampilkan nilai sesuai jenis kabar dan mengikuti sematan. Kabar baru dapat membuka ringkasan selama lima detik atau lebih sesuai pengaturan aksesibilitas. | [29l](#29l-ketukan-notch-island-android) memisahkan kapsul dari bilah status. Uji juga pada HP fisik dengan posisi kamera berbeda. |
| Android di latar | [CareNotifications.kt](../android/app/src/main/java/id/smartagro/app/CareNotifications.kt) memakai WorkManager dengan interval satu jam dan syarat jaringan. Sudah ada tanah kering, baterai lemah dan perangkat diam. Ketukan membuka MainActivity. | Prioritaskan panas dan tautan ke pot yang benar. Preferensi `soil_hot` ada, tetapi pekerja hanya mengambil `my_overview` yang tidak memuat suhu. Gunakan bacaan sah dari `my_unit_overview` atau perluas kontrak server secara teruji. Waktu WorkManager dapat tertunda. |
| iOS | [LiveActivityState.swift](../ios/Sources/TaneCore/LiveActivityState.swift) sudah memproyeksikan panas, kering, basah, baterai lemah dan data lama. [CareNotificationsManager.swift](../ios/App/Sources/CareNotificationsManager.swift) mengevaluasi snapshot dengan jeda enam jam per kunci. [IslandLayout.swift](../ios/App/Sources/IslandLayout.swift) memulai ActivityKit dengan `pushType: nil`. | Periksa di iPhone. Pembaruan saat aplikasi tidur perlu jalur server dan APNs yang sah. Pemberitahuan biasa dan pembaruan Live Activity memiliki jalur serta token masing-masing. |
| Web | Aplikasi memakai tiga tab dan detail pot. | Terapkan pola informasi ringkas yang sama. Pertahankan notifikasi browser sebagai pilihan terpisah. |

### Saat Tane tidak terbuka

- **Android.** [Live Updates](https://developer.android.com/develop/ui/views/notifications/live-update) ditujukan untuk sesi yang sedang berlangsung, dimulai pengguna, dan peka waktu. Pengingat siram biasa masuk saluran notifikasi sistem. Kandidat yang layak dievaluasi adalah sesi pemantauan setelah siram yang sengaja dimulai pengguna dan memiliki waktu selesai. Sistem menentukan penempatan dan promosi. Hindari izin overlay lintas aplikasi.
- **iPhone.** [ActivityKit](https://developer.apple.com/documentation/activitykit/displaying-live-data-with-live-activities) membatasi waktu aktif hingga delapan jam. Live Activity tidak mengambil data jaringan sendiri. [Pedoman Apple](https://developer.apple.com/design/human-interface-guidelines/live-activities) membatasi animasi pembaruan hingga dua detik dan meniadakan animasi pada layar Always-On saat cahaya diredupkan. Untuk pengingat tanpa sesi aktif, gunakan notifikasi biasa dengan izin.
- **Jika perlu pemberitahuan lebih cepat.** Pertimbangkan push FCM atau APNs terautentikasi dari server setelah keputusan privasi, ketersediaan layanan dan kredensial disetujui. Ikat instalasi ke akun aktif, deduplikasi per kejadian, cabut registrasi saat keluar, dan validasi ulang akses pot ketika tautan dibuka. Jangan menjanjikan waktu kirim yang mutlak.

## Audit teks

Beranda Android cukup ringkas pada ukuran normal. Detail dan panel prioritas web paling perlu disunting. Pada tangkapan web, “3 perlu perhatian” dan “3 Perlu air” mengulang hitungan untuk skenario yang sama. Pada Detail, “Siram hari ini” bisa muncul di atas anjuran memeriksa aliran sebelum menambah air. Konflik tindakan ini lebih penting daripada jumlah kata.

| Lokasi | Usulan utama | Detail yang tetap tersedia |
|---|---|---|
| Hari ini | “Siram hari ini” dengan tombol “Catat siram” | Angka, waktu, nama pot dan acuan pada rincian. |
| Detail saat respons rendah | “Cek aliran air dulu” | “Kelembapan belum banyak berubah setelah disiram. Periksa posisi sensor.” |
| Aktivitas | “Paling kering sekitar 03.00” | Sensor terpilih tetap di judul. Petunjuk geser dapat hilang setelah interaksi pertama. |
| Sematan | “Tampilkan di Notch Island” | Tampilkan nama pot yang akan tergantikan hanya ketika ada sematan lain. |
| Asisten | Satu saran dan “Mengapa?” | Bukti, sumber AI atau aturan, kesegaran dan keterbatasan data. |
| Latihan | Satu penanda “Latihan” per layar | Pertahankan pengingat dekat tindakan jika pengguna bisa keliru menganggapnya sebagai hasil nyata. |

Contoh kalimat ini belum dimasukkan ke produk. Pertahankan pesan keselamatan, status data lama, label aksesibilitas, izin dan konfirmasi tindakan penting.

## Referensi yang dipilih

### Acuan interaksi dan komposisi

1. [Liquid Glass Toast](https://liquidglass.onemorethink.dev/docs/toast). Amati masuknya kartu terbaru, tepi tumpukan 10 px, perluasan daftar, sapuan dan penghapusan. Pratinjau mengambil pola ini. Riak dibatasi di dekat kamera agar latar tidak ikut bergoyang.
2. [BeUI Dynamic Island](https://21st.dev/@starc007/components/be-ui-dynamic-island). Amati posisi ikon kiri dan perubahan nilai ringkas. Kapsul tetap hitam untuk menyamarkan kamera. Satu ikon per kondisi, tanpa teks berjalan.
3. [Glass Popover](https://liquidglass.onemorethink.dev/docs/popover), [Tabs](https://liquidglass.onemorethink.dev/docs/tabs), [Switch](https://liquidglass.onemorethink.dev/docs/switch), [Action Button](https://liquidglass.onemorethink.dev/docs/action-button) dan [Accordion](https://liquidglass.onemorethink.dev/docs/accordion). Pertahankan asal gerak, lensa pilihan dan pengungkapan bertahap. Kaca dibatasi pada kontrol dan kabar. Hindari [Sweep](https://liquidglass.onemorethink.dev/docs/sweep) seluruh layar untuk pengingat rutin.

### Delapan sumber yang diminta

| Sumber | Bagian yang berguna | Pilihan untuk Tane |
|---|---|---|
| [AffectUI](https://affectui.com/) | Agent Inbox dan Agent Recap | Ringkasan Nagi atau Ritsu yang pendek dengan rincian opsional. Jangan memindahkan percakapan ke layar kunci. |
| [EvilCharts](https://evilcharts.com/) | Grafik dan sorotan interaktif | Bandingkan fokus satu jam di Aktivitas web. Tetap gunakan jalur gambar native di aplikasi. |
| [Bencho](https://bencho.dev/) | Dynamic island, Flight island, Toast stack | Pelajari umpan balik ketika ditekan dan cara mengelompokkan kabar. |
| [Transitions](https://transitions.dev/) | Pustaka gerak | Bandingkan tempo masuk dan keluar. Uji perubahan arah saat jari berpindah cepat. |
| [Kobra](https://kobra.systems/components/toast) | Toast bertumpuk dengan aksi | Sediakan tombol alternatif untuk orang yang tidak dapat menggeser. |
| [BoardUI](https://boardui.com/) | Dasbor dan kartu metrik | Kurangi hitungan ganda pada Ringkasan kebun web. |
| [Arc UI](https://uiarc.dev/components/button) | Tombol dan kontrol kecil | Umpan balik satu ketukan pada kontrol opsional, tanpa gerak terus-menerus. |
| [BeUI](https://beui.dev/) | [Animated Toast Stack](https://beui.dev/components/motion/animated-toast-stack.md) dan Dynamic Island di 21st.dev | Acuan bentuk ringkas dan perubahan isi. Gunakan gerak lembut yang bisa dihentikan. |

**Contoh produk Apple Design Awards.** [Flighty](https://www.apple.com/newsroom/2023/06/apple-announces-winners-of-the-2023-apple-design-awards/) memberi contoh prioritas informasi yang berubah selama perjalanan dan pemakaian Live Activities. [(Not Boring) Habits](https://www.apple.com/newsroom/2022/06/apple-announces-winners-of-the-2022-apple-design-awards/) dan [Andy Works](https://notboring.software/) mengaitkan interaksi fisik dan suara dengan tindakan. Di pratinjau Tane, ikon daun menandai catatan berhasil dan matahari berubah saat panas. [Pedoman gerak Apple](https://developer.apple.com/design/human-interface-guidelines/motion) menjadi acuan aksesibilitas.

### Popularitas dan batas bukti

Pengamatan 13 Desember lewat katalog 21st.dev, metadata publik dan Browser MCP. Angka dapat berubah. Pada 21st.dev, jumlah simpan dan pemasangan berbeda. Angka suka terpisah untuk komponen berikut tidak terlihat. Pemilihan memakai jumlah simpan dan kecocokan.

| 21st.dev | Simpan yang terlihat | Pertimbangan |
|---|---:|---|
| [Scrollable Card Stack](https://21st.dev/@educalvolpz/components/scrollable-card-stack) | sekitar 310 | Referensi urutan kartu. Tumpukan kecil lebih sesuai untuk Notch Island. |
| [BeUI Dynamic Island](https://21st.dev/@starc007/components/be-ui-dynamic-island) | 113 | Kapsul paling relevan. |
| [Morphing Island Navbar](https://21st.dev/@abushaidislam7/components/morphing-island-navbar) | 98 | Perubahan bentuk saat memilih. |
| [Dynamic Island · SmoothUI](https://21st.dev/@educalvolpz/components/dynamic-island) | 50 | Pembanding gerak dan mode gerak berkurang. |

Dribbble menampilkan 36 karya per pencarian Popular yang dibaca. Berikut angka suka tertinggi dari sampel masing-masing topik.

| Karya | Suka | Fokus |
|---|---:|---|
| [Expandable Notification Toast · Virgil Pana](https://dribbble.com/shots/25882999-Expandable-Notification-Toast-with-timer-for-Saas-App-Dashboard) | 739 | Kartu konfirmasi singkat dan masa tampil. |
| [Plant Care Mobile App · Asib Iquebal](https://dribbble.com/shots/26344910-Plant-Care-Mobile-App) | 337 | Hierarki tanaman, status dan tindakan. |
| [Dynamic Island Animation · Afshin, Piqo Studio](https://dribbble.com/shots/19388507-Dynamic-Island-Animation-with-Figma-Prototype) | 332 | Kontinuitas antara kapsul dan isi yang terbuka. |

## Checkpoint untuk Codex, Claude dan Gemini/Antigravity

1. **Tahap 28, pratinjau.** Gunakan [HTML](previews/notch-island.html) atau [video](previews/notch-island.mp4) untuk meninjau gerak sebelum penerapan native. Preferensi yang sudah dikonfirmasi adalah BeUI untuk kapsul serta Onemorethink Toast untuk gerak dan komposisi. Angka durasi, ikon dan salinan teks pada pratinjau masih usulan. Jangan menganggap demonstrasi notifikasi sebagai fitur yang telah dirilis.
2. **Codex, tahap Android berikutnya.** Buat model kabar yang memvalidasi sensor, masa berlaku dan pemilik. Uji perubahan keadaan, deduplikasi, akun berganti, sematan dihapus, izin ditolak, luring dan buka pot dari notifikasi. Utamakan `soil_hot` dan tautan pot. Pisahkan notifikasi latar dari renderer Compose.
3. **Claude, tahap iOS berikutnya.** Periksa kesetaraan jenis dan satuan, pembaruan saat aplikasi tidak aktif, penghentian sesi, VoiceOver dan privasi layar terkunci. Uji iPhone dengan dan tanpa Dynamic Island melalui Xcode. Gunakan tata letak ActivityKit yang diizinkan sistem.
4. **Gemini/Antigravity, tahap visual berikutnya.** Rekam setiap transisi pada perangkat nyata. Uji cahaya terang/gelap, 320–412 dp, teks 200%, Kurangi Gerakan, pergantian tab cepat, Nagi dekat bilah bawah, masuknya tiga kabar sekaligus dan penutupan saat data berubah. Periksa tumpang tindih, label tertukar, kedipan, sentakan, pantulan dan fokus pembaca layar.
5. **Gerbang performa.** Target native minimal 60 fps pada perangkat yang mendukung. Anggaran 16,67 ms per frame pada 60 Hz dan 8,33 ms pada 120 Hz. Bandingkan sebelum dan sesudah pada perangkat yang sama, build rilis atau benchmark, melalui FrameTimeline/Perfetto Android dan Instruments Animation Hitches iOS. Catat perangkat, suhu, versi OS, persentil 95/99 waktu frame dan jumlah frame terlambat. Kurangi blur bergerak dahulu bila berat. Jika gerak dikurangi, ganti keadaan langsung, pertahankan semua informasi dan kontrol.

## 29l Ketukan Notch Island Android

**13 Desember 2026 · Codex.** Di Android 15, pusat kapsul v0.2.5 pada layar 720 × 1600 dengan kerapatan 320 dpi berada 42 px dari tepi atas. Android menangani ketukan sampai 48 px. Mengetuk pusat kapsul tidak membuka kabar, sedangkan bagian bawah bisa ditekan. Pada simulasi poni tinggi, lebar kapsul ikut membesar menjadi 220 dp dan pusatnya juga berada di wilayah sistem.

- Gunakan batas atas terbesar dari bilah status, potongan layar dan area sentuh sistem. Lebar kamera tidak menentukan lebar kapsul. Lebar tetap 108 dp untuk semua nilai agar ujung kiri dan kanan tidak berpindah saat kabar berganti. Tinggi visualnya 26 dp. Seluruh sasaran ketuk setinggi 48 dp berada di area aplikasi.
- Sisakan tempat di antara tombol navigasi. Judul yang muncul ketika menggulir berada di bawah kapsul. Satu kabar membuka kartu langsung di dalam kapsul. Jika ada beberapa kabar, ketuk kartu depan untuk membuka daftar. Judul Kabar dan kedua tombol daftar memakai latar kaca yang sama dengan kartu.
- [IslandTest](../android/app/src/test/java/id/smartagro/app/IslandTest.kt) mengirim inset status 40 dp dan area sistem 48 dp. Tes memeriksa ukuran, posisi, aksi aksesibilitas, sentuhan kiri, kanan dan tengah, daftar, satu kabar dan pembukaan pot. Untuk mengulang di emulator, gunakan mode latihan dan ketuk tepat di tengah ikon atau angka. Bandingkan tanpa simulasi poni dan dengan opsi potongan layar tinggi di pengaturan pengembang.

![Perbandingan tangkapan Android 15 dengan simulasi poni tinggi, v0.2.5 dan build lokal v0.2.6](images/island-android-29l.webp)

**Uji Android.** Build lokal dari tag `android-v0.2.5`, versi 0.2.6 (10). Perintah Gradle `testDebugUnitTest assembleRelease lintRelease lintDebug --continue --offline --no-daemon --max-workers=3` lulus dengan 239/239 tes dalam 38 suite tanpa tes dilewati. Kedua laporan lint berisi 0 galat, 23 peringatan dan 1 saran, sama dengan v0.2.5. Di emulator API 30, ketukan kiri membuka tumpukan, kartu depan membuka daftar dan ketukan kanan menutupnya. Di emulator API 35, ketukan ikon kiri, tengah dan angka kanan membuka kabar. Dengan simulasi poni tinggi, pusat tetap bisa ditekan, daftar terbuka dan ketukan di kanan menutupnya. Ikon juga merespons pada skala teks 200%. Saat boot bersamaan dengan lint, emulator sempat menampilkan peringatan System UI. Pengukuran ini untuk fungsi ketukan, tanpa klaim 60 fps atau hasil HP fisik.

**iPhone.** Kapsul di dalam Tane sekarang memakai ruang 108 × 28 pt dengan sasaran sentuh 108 × 44 pt. [TaneTabShell](../ios/App/Sources/TaneTabShell.swift) menyisihkan ruang sebelum tombol navigasi hanya ketika Island aktif dan ada pot. [NotchIsland](../ios/App/Sources/NotchIsland.swift) mengikuti area aman SwiftUI tanpa menebak ukuran kamera dari tipe iPhone. Dynamic Island sistem dan Live Activity tetap mengikuti tata letak Apple.

**Uji Swift.** Di Docker Linux, Swift 6.1 memeriksa sintaks 60 berkas. 34 XCTest paket logika terbatas lulus, termasuk [geometri kapsul](../ios/Tests/TaneCoreTests/SurfaceMotionTests.swift) pada lebar 320, 375, 393, 430 dan 768 pt. Jalankan ulang Xcode untuk perubahan ini. Periksa area ketuk di kedua ujung, tombol kembali, rotasi dan VoiceOver pada iPhone berponi serta iPhone dengan Dynamic Island. Hasil Xcode pada v0.2.5 mendahului perubahan ini.

**Ukuran paket.** APK publik v0.2.5 berukuran 3.449.531 byte. Sekitar 2,20 MB berasal dari `classes.dex` dan 0,84 MB dari `res/` di dalam APK. APK lokal v0.2.6 berukuran 3.449.527 byte. `apksigner verify --print-certs` memverifikasi tanda tangan dan sertifikat sesuai APK publik v0.2.5. SHA-256 berkas baru adalah `99c4a8f84bc1549967b9408f77243915b64f0eb173f7d974a3a3c9b01a2fe28d`. R8 dan penyusutan sumber daya aktif pada build rilis. Tidak ada dependensi baru untuk perbaikan ini. Ukur waktu respons dan kelancaran di perangkat sebelum menambah aset atau mesin animasi.

**Serah terima.** Kode kerja bersama tetap di `codex/ios-foundation`. APK berasal dari salinan terpisah tag `android-v0.2.5` di `.tmp/island-026/tree` dengan perubahan khusus Android 29l dan kenaikan versi. Untuk melanjutkan dari tag tersebut, tersedia `android-v0.2.5-to-0.2.6.patch` dan `ios-notch-29l.patch` di `.tmp/island-026/`. Keduanya lulus `git apply --cached --check --whitespace=error` pada indeks sementara dari tag. Jangan terapkan ulang di salinan kerja bersama yang sudah berisi edit 29l. Bukti lokal meliputi `medium.log`, `swift/test.log`, `tall-rest.png`, `tall-list.png`, `text-open.png` dan `tane-v0.2.6.apk`. Versi publik tetap v0.2.5.

## 29m Island mengikuti kamera Android

**13 Desember 2026 · Claude.** Kapsul tertutup sekarang **120 × 30 dp** (sebelumnya 108 × 26), jarak 4 dp di bawah area sistem; sasaran ketuk tetap 120 × 48 dp dan lebarnya tetap untuk semua kabar. Android memberi letak kamera yang tepat di setiap HP lewat `DisplayCutout`, jadi tidak ada ukuran per model. Bila kamera berupa lubang kecil (≤ 64 dp) di tepi atas dan ≤ 12 dp dari tengah, cincin hitam memeluk lubang itu dan leher ramping melebar menyatu ke kapsul, seperti tetesan air (`centerCamera`, `rememberCutoutHoles` di `Island.kt`). Kamera di pojok, poni lebar atau tanpa potongan tidak digambari apa-apa. Hiasan ini hanya gambar: sentuhan di sekitar kamera tetap milik sistem, jadi kapsul yang bisa ditekan tetap di bawahnya. Ikut memudar bersama island; tanpa gerak baru, sehingga tanpa suara baru.

![Kamera tengah: tertutup, tumpukan terbuka, gelap](images/island-android-29m.png)

**Uji.** `IslandTest.theCapsuleHangsOnlyFromASmallMiddleCamera` (tengah, pojok, poni lebar, kosong) dan ukuran 120 dp. Emulator API 35 dengan potongan "hole" bawaan (pojok kiri): kapsul tanpa leher, sesuai aturan. Emulator tidak punya simulasi lubang tengah, jadi gambar di atas memakai lubang tengah 60 px palsu di build pratinjau sementara (sudah dihapus). Belum diuji di HP fisik berkamera tengah.

**Dicabut 14 Desember 2026 · Claude.** Cincin dan leher kamera dihapus. Di HP Maliq (kamera lubang tengah, tangkapan WhatsApp 14 Des) `DisplayCutout.boundingRects` melaporkan kotak ±40 dp, jauh lebih besar dari lensa ±10 dp, sehingga cincin tampil sebagai bulatan hitam besar yang menindih bilah status dan tangkai kaku ke kapsul. Ukuran potongan dari pabrikan tidak bisa dipercaya untuk hiasan sepresisi ini, jadi kapsul kembali berdiri sendiri 4 dp di bawah area sistem (ukuran 120 × 30 dp dan sasaran ketuk 48 dp tetap).

## Penyelarasan kamera tengah

**14 Desember 2026 · Codex · build lokal sesudah v0.2.7**

Pada layar tegak dengan satu lubang kamera di tengah, Tane memakai titik tengah jalur potongan dari Android. Jika jalur tak tersedia, Tane memakai pusat kotak potongan. Kapsul berukuran 104 × 24 dp. Kamera sudut, poni lebar, orientasi mendatar dan perangkat tanpa informasi potongan tetap memakai kapsul di bawah bilah status. Tampilan ini hanya aktif di dalam Tane.

Di **Akun → Tampilan**, aktifkan **Kabar di sekitar kamera** dan **Sejajarkan dengan kamera**. Naik dan Turun menggeser posisi 1 dp per ketuk hingga 6 dp dari posisi otomatis, dengan batas tepi atas layar. Pengaturan disimpan di HP. Atur ulang mengembalikan posisi otomatis. Ketuk garis di bawah kamera untuk membuka kabar. Sasaran sentuh setinggi 48 dp berada di bawah bilah status karena Android menangani ketukan pada bilah itu.

`IslandTest` di Robolectric API 34 memeriksa titik tengah gambar pada 18 dp untuk area cadangan setinggi 40 dp, posisi sasaran ketuk dan kontrol penyelarasan di Akun. Periksa posisi lensa, ruang ikon jaringan dan akses ketuk di HP fisik sebelum menerbitkan pembaruan.

## Verifikasi dan bukti

| Pemeriksaan 13 Desember | Hasil |
|---|---|
| [README utama](../README.md#screenshots) dan [Android](../android/README.md) | Gambar halaman awal, Hari ini, Detail terang dan gelap serta Aktivitas diambil ulang dari Chrome lokal pada 1440 × 940 dengan data latihan. Kolase Android memakai tangkapan asli tur API 35 tanggal 12 Desember untuk Hari ini, Aktivitas dan Detail gelap. Tidak mengganti bukti historis AI dan cuaca atau mengklaim gambar iPhone. |
| `node tests/notch-island-preview-browser.mjs` | Lulus pada lebar 320, 360, 390, 768 dan 1360 px menggunakan Chrome headless dan instalasi Playwright proyek melalui `PLAYWRIGHT_MODULE`. Memeriksa navigasi, sapuan, tutup, enam nilai, penggabungan per pot contoh, Escape, gerak berkurang dan tidak ada permintaan HTTP saat interaksi lokal. |
| `node tests/tane-motion-browser.mjs` | Lima konfigurasi lulus terhadap Vite preview di 127.0.0.1. Masing-masing mencocokkan 36 perubahan tampilan. Chrome headless tidak mewakili performa native. |
| `npm test`, `npm run typecheck`, `npm run lint`, `npm run build` | 343 tes lulus. Typecheck dan build berhasil. ESLint mencatat satu peringatan Fast Refresh di ChartScrub. Vite memperingatkan resolusi dua fon dan ukuran sebagian bundle. |
| `ffprobe` dan peninjauan cuplikan | MP4 H.264, 1360 × 880, 13 detik, 780 frame. Enam cuplikan diperiksa untuk komposisi dan keterbacaan. |
| Batas | Belum ada pengujian notifikasi latar baru atau pengukuran native. Android, Swift, Docker dan keamanan tahap sebelumnya dilaporkan terpisah di [laporan mobile](2026-12-12-mobile-tane.md) serta [laporan layanan](2026-12-12-keamanan-asisten-cuaca.md). Tidak ada push atau deploy. |

Setiap agen berikutnya perlu mencatat tanggal, perubahan, lingkup uji, hasil yang benar-benar dijalankan dan pekerjaan yang belum selesai di [HANDOFF](../HANDOFF.md) serta [rencana aktif](superpowers/plans/2026-12-06-android-premium-maskot-grafik-tanaman.md).

## 34b · Ukuran dari lensa kamera (14 Desember, Claude)

Riset kode aplikasi island open-source (islandroid, flota, louicastro/Android-dynamic-island, Imluckyluke/dynamic-island, abijithmr/dynamic-island, SmartIsland):

- Semuanya membaca `DisplayCutout` (`boundingRectTop`/`boundingRects`) untuk pusat dan ukuran; tidak ada daftar ukuran per merek HP. islandroid: tinggi lipat `max(34 dp, lubang + 14 dp)`, berpusat di lubang. Imluckyluke: kotak lubang + 12 dp lebar, + 10 dp tinggi. Hampir semuanya tetap memberi geser/ukuran manual sebagai koreksi.
- Mereka bisa diketuk di atas status bar karena berjalan sebagai jendela `TYPE_ACCESSIBILITY_OVERLAY`/`TYPE_APPLICATION_OVERLAY` (izin Aksesibilitas atau "tampil di atas aplikasi lain"). Di dalam aplikasi biasa, sentuhan di status bar milik sistem; Tane tidak meminta izin itu.

Tane sekarang: lensa dari `cutoutPath` (bentuk lubang asli, Android 12+) bila ≤ 24 dp; kotak cadangan vendor (sering 40 dp) hanya dipakai pusatnya. Kapsul `max(lensa × 3,2; 34 dp)` tinggi, 3,6 × tinggi lebarnya (min 124 dp), berpusat di lensa. Akun › Tampilan: Naik/Turun dan Kecilkan/Besarkan (±3 × 2 dp) sebagai koreksi. Sentuhan: kapsul plus 48 dp di bawah status bar. Gerak sambutan (tarik, riak, suara riak) hanya sekali per kabar masuk; ketuk, ganti kartu, dan hapus kartu tidak memicunya dan tidak lagi bergetar.
