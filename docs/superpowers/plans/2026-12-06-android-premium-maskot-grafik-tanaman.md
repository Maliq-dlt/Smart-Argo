# Android Tane: maskot interaktif, grafik premium, gerak menu, Hari ini, tanaman

Ditulis 2026-12-06. Target: setara aplikasi Apple premium, halus di HP kelas menengah, tanpa kedip dan pantulan.

**Cara kerja dokumen ini (permintaan Maliq 6 Des 10.31).** Setiap permintaan baru dicatat dulu di *Log permintaan*, lalu dimasukkan ke bagian berikutnya yang belum dikerjakan. Pekerjaan jalan **berurutan menurut nomor bagian**, bukan mengikuti pesan terakhir. Satu bagian dianggap selesai bila kodenya jadi, tesnya lulus, dan tampilannya sudah dilihat di emulator. `HANDOFF.md` selalu menyebut bagian yang sedang dikerjakan.

Status rencana sebelumnya: `2026-12-05-android-ui-apple.md` F0–F6 **selesai semua** (6 Des 03.30).

## Status singkat

| Bagian | Isi | Status |
| --- | --- | --- |
| 1–6 | Render tanaman, data latihan 7 hari, kit grafik, gerak pindah tab, maskot bicara, Hari ini | Selesai (6 Des pagi) |
| 7 | Umpan balik 07.30: Nagi melayang, heatmap lepas, cuaca di Detail, render tumbuh | Selesai (tur lengkap di bagian 13) |
| 8 | Nagi di tab bar lebih besar dan lebih hidup | Selesai (mata diperbesar 12% lagi, dicek di build bagian 9) |
| 9 | Tanaman bergaya ilustrasi 3D bersih, bukan foto, tetap tumbuh | Selesai (rekaman tumbuh diulang di 13) |
| 10 | Halaman awal (login) tidak kosong, maskot tidak diam | Selesai |
| 11 | Perkenalan Nagi saat membuat akun | Selesai (6 Des 13.20): 170 tes, lint 0 galat, tur emulator API 35 |
| 12 | 12a revisi perkenalan (interaksi + kamera halus, 15.05); 12b animasi masuk aplikasi dan masuk Hari ini dipimpin maskot | 12a dan 12b selesai (6 Des ±16.25: 179 tes, lint 0 galat, render terang/gelap; rekaman emulator menunggu izin) |
| 13 | Verifikasi lengkap, catatan Obsidian, baris Progres CLAUDE.md | **Sebagian besar selesai 6 Des ±19.50** (189 tes unit, lint 0 galat, `assembleDebug` + `assembleBenchmark`, web + SQL PGlite + catatan selesai; tur emulator API 35/30 menunggu izin menyalakan emulator) |
| 14 | Token energi surya: UI dompet token, catatan backend untuk Codex, dokumentasi | **Selesai 6 Des ±17.10** (tur emulator menunggu izin; baris "Dompet Sinar (Contoh)" di Akun demo + pemisah ribuan lengkap 6 Des ±19.50) |
| 15 | Pemeriksaan bug mayor dan minor seluruh proyek | **Selesai 6 Des ±19.50** (2 temuan tercatat + 4 bug tambahan diperbaiki; Android 189/189, web 281/281, PGlite 49 migrasi lulus) |
| 16 | Terapkan merek Tane di README, dokumen, dan berkas (bukan pengenal teknis); rencana pindah domain Cloudflare | **Selesai 6 Des ±19.50** (dokumen bacaan manusia diperbarui ke Tane, pengenal teknis dipertahankan, UI web dibiarkan sesuai aturan; inventaris + rencana domain di `docs/superpowers/specs/2026-12-06-migrasi-merek-domain-tane.md`) |
| 17 | Ringankan model Three.js pada landing Tane | Perubahan geometri dan shader tersedia di kode lokal. Lihat [catatan pengukuran](../specs/2026-12-06-threejs-ringan.md). |
| 18 | Nagi berkeliling sendiri: pulang ke tab bar bila lama ditinggal, melihat pot di Hari ini, melihat grafik di Aktivitas | **Selesai 6 Des ±19.50** (menoleh ke tab bar sebelum berjalan pulang, jam 45 dtk diulang saat diketuk/bicara, `LocalNagiInterest` melihat pot terdekat di Hari ini & grafik di Aktivitas, kurangi gerak = hanya pandangan berubah) |
| 19 | Video iklan baru dengan maskot Nagi & Ritsu (versi 28 Nov masih maskot lama, perlu rombak besar) | **Berjalan 7 Des**: analisis referensi + lagu + konsep di `design-previews/ad-video-2026-12-07/ANALISIS.md`; 19a mata oval Nagi di Android; produksi menunggu persetujuan konsep |
| 20 | Skill universal UI halus (gaya Apple, tanpa memantul/berkedip) untuk Claude Code, Codex, Antigravity + kurasi 32 situs referensi + Liquid Glass lintas platform | Skill `calm-fluid-ui` terpasang & diuji (12 Des); sisa catatan |
| 21 | Mobile: Liquid Glass penuh + island | **Selesai 13 Des**. Sisa di tabel "21–22 · Belum dikerjakan" |
| 22 | Lanjutkan pekerjaan Codex + perbaiki bug | **Selesai 13 Des**. Sisa di tabel "21–22 · Belum dikerjakan" |
| 23 | Login mode gelap bernuansa malam sungguhan, bukan gerhana | **Selesai 12 Des**: tur emulator gelap/terang lulus |
| 24 | Audit sinkronisasi lintas perangkat (web, Android, iOS masuk bersamaan; siram, klaim energi) + kelengkapan fitur & paritas 1:1 Android–iOS + saran tambahan mobile | Dicatat 12 Des ±19.50 |
| 25 | Statistik mobile | Android diuji di emulator. SwiftUI terpasang di sumber dan logika grafik diuji di Linux. Build Xcode tersisa. |
| 26 | Sematkan pot ke indikator kamera | Android selesai. iOS perlu uji Live Activity. |
| 27 | Perbandingan fitur dan penilaian per layar | [Hasil dan prioritas](../../2026-12-12-mobile-tane.md) |
| 28 | Notch Island, teks dan gambar terkini | [Analisis, video dan studi gerak](../../2026-12-13-notch-island.md) selesai. Implementasi native masih terpisah. |
| 29 | Liquid Glass jadi kiblat: skill, Notch Island Android = demo, teks demo → Android, audit teks, bug, simulasi pengguna awam | **Berjalan 13 Des (Claude)** |

Di luar lingkup sesi ini: video iklan (Maliq akan konsultasi terpisah setelah semua bagian pasti).

## Log permintaan

| Waktu (6 Des) | Permintaan Maliq | Masuk bagian |
| --- | --- | --- |
| 05.11–05.27 | Maskot interaktif (ketuk = gelembung, ketuk dua kali = obrolan, AI menyusul), statistik bukan garis polos, gerak saat pindah menu, Hari ini tidak "default", tanaman render cabai & bawang | 1–6 |
| ±07.30 | Nagi jangan di kartu tanaman: melayang, sebagian di atas tab bar, bisa digeser bebas, animasi interaktif | 7 |
| ±07.30 | Heatmap macet setelah satu sel diketuk | 7 |
| ±07.30 | Detail pot ikut cuaca dari API (mendung = berawan, dst.) | 7 |
| ±07.30 | Gambar tidak terlalu realistis, seperti Dribbble 8742747; kecil saat muda, besar saat dewasa | 7, dilanjutkan di 9 |
| 10.27 | Nagi di dashboard sedikit lebih besar, jangan seperti "menempel doang", bisa diajak berinteraksi | 8 |
| 10.27, 10.28 | Animasi masuk aplikasi dan masuk dashboard interaktif, jangan hanya pudar lalu geser; libatkan maskot | 12 |
| 10.27 | Saat membuat akun ada perkenalan dengan maskot yang memandu ("nama ini untuk …"), pakai banyak ekspresi | 11 |
| 10.27 | Halaman login terlalu kosong, dua maskot diam saja; tambah sesuatu, misalnya latar | 10 |
| 10.30 | Tanaman masih seperti foto, permintaan gaya belum terpenuhi | 9 |
| 10.31 | Catat setiap permintaan di daftar terstruktur, kerjakan berurutan per fase | aturan dokumen ini |
| 10.57 | Mata Nagi miring turun ke arah caping sehingga terlihat marah: buat bulat dan jelas, lebih playful | 8 |
| 10.57 | Animasi kedip mata Nagi | 8 |
| 10.57 | Nagi bisa jalan-jalan (atau berada/melakukan sesuatu), tidak diam di satu titik | 8 |
| 10.57 | Animasi saat buka aplikasi sampai layar login belum ada | 12 |
| 11.41 | Mata yang bagus tanpa sudut sama sekali (bulat atau lonjong, asal tidak terlihat marah) | 8 |
| 11.41 | Kerja hibrida dengan Codex: Codex hanya menambah backend yang belum ada, tidak menimpa UI/backend Claude; bila Codex menimpa keputusan backend Claude, timpa kembali | aturan kerja |
| 12.04 | Nagi yang dipindah lalu lama didiamkan kembali ke tab bar atau bergerak sendiri; di Hari ini ia melihat tanaman-tanaman, di Aktivitas ia melihat grafik. Tambahan opsional: kerjakan bila tidak merepotkan pengguna | 18 |
| 12.04 | Codex sedang bekerja dan akan melapor di `HANDOFF.md` atau dokumen superpowers setelah selesai; tambahan Claude tidak boleh diganti Codex, bila kategori Codex salah timpa saja | aturan kerja |
| 11.31 | Fokus ke UI aplikasi mobile; dashboard website jangan disentuh dulu | aturan sesi |
| 11.31 | Three.js di dashboard web berat (laptop pun kadang lag): buat ringan tanpa mengorbankan kualitas/detail; cari teknik dari open source / paper | 17 |
| 11.31 | Rapikan berkas dan README agar menggunakan Tane; hosting Cloudflare (smartagro.dev) nanti diganti bertahap, yang penting penggantian nama dulu | 16 |
| 11.27 | Mata Nagi jadikan bulat penuh: dari dekat masih ada sudut di pojok sehingga tetap terlihat marah | 8 |
| 11.20 | Token energi: energi panel surya (dibaca ESP32) dicetak jadi token seperti airdrop, ada halving berkala, bisa ditukar merchandise/produk; rencana ERC-20 di Ethereum dengan harga dan tukar USDT (prototipe: tanpa nilai). Butuh UI yang tidak mengganggu info utama dan tidak meramaikan tab bar; nama/singkatan token yang bagus | 14 |
| 11.20 | Backend yang kurang dicatat untuk Codex (UI tidak diubah oleh Codex); pengerjaan ditulis | 14 |
| 11.20 | Setelah itu cek bug mayor dan minor di seluruh proyek | 15 |
| 10.41 | Akun Google yang baru pertama kali masuk dianggap daftar: ikut perkenalan dan pemandu Nagi yang sama; Nagi bergerak dengan motion graphic (zoom masuk/keluar), lebih interaktif | 11 |
| 15.05 | Perkenalan maskot: tambah interaksi lain yang bagus; perpindahan antarkarakter (kamera) belum halus | 12 (12a, dikerjakan lebih dulu di bagian ini) |
| 16.22 | Kuota hampir habis: yang tidak penting jangan dilanjutkan. Prioritas 14 (tuntas), lalu sub-bagian penting 18 dan 17 (sisanya bisa ke Codex/Antigravity). 13, 15, 16 ditunda. Bagian berikutnya: buat video iklan baru dengan maskot baru (boros token, butuh rombakan) | 13–19 |
| 7 Des 05.23 | Video iklan baru ±1 menit dengan Nagi & Ritsu: analisis dulu 7 referensi motion graphic di `Downloads\Assets` (Grok Bot/Allo, fomo, Noah, Tables, Claude), gabungan 2D + 3D (atau 2D elegan berwarna, rapi seperti After Effects profesional); pilih lagu dari 4 kandidat (saran Maliq: "bye" Ariana Grande remix, bagus sejak awal sampai ±1 menit); efek suara pakai alat yang dipasang setelah video lama (`openverse-sfx`) | 19 |
| 7 Des 05.23 | Mata maskot diganti agak oval (bulat terlihat jelek; acuan Grok Bot / OpenAI dots) | 19a |
| 7 Des 05.39 | Fokus ke 4 video baru di `Assets` (Grok Bot + fomo): efek kuat (lingkaran/halo bergerak, grafik & koin bergerak), maskot di pusat ala Grok Bot + fitur ala fomo; rasa R&B slowed "gagah, keren, agak gelap"; tiap dentuman ada kejadian; sehalus mungkin | 19 |
| 7 Des 05.40 | HTML dasar maskot untuk melihat mata oval; video preview **9:16** | 19a, 19 |
| 7 Des 05.45 | 3D diturunkan: fokus **2D murni** seperti fomo & Grok Bot, tapi cahaya/kedalaman terasa realistis (kesan 3D dari lighting) | 19 |
| 7 Des 06.02 | Analisis **frame per frame** FOMO 1, FOMO 2, Grok Bot: grafik, efek, motion graphic (sebelumnya baru lembar kontak ±1 fps) | 19 |
| 7 Des 06.15 | Resolusi kembali **16:9**; langsung eksekusi; efek suara dari generator yang sudah terpasang (pilih yang terbaik), **tiap gerakan baru ada SFX**, beda-beda kecuali dalam satu adegan | 19 |
| 7 Des 06.56 | Efek suara tidak harus sama dengan video sebelumnya: cari yang lebih bagus/cocok untuk video ini (gratis, lokal; bukan Higgsfield); jangan berulang, beda tiap bagian kecuali dalam bagian yang sama | 19 |
| 7 Des 09.57 | Kritik versi 07.15: tidak halus dari awal sampai akhir, **terlalu banyak diam** (seperti PPT); referensi Grok Bot/FOMO selalu bergerak (zoom, elemen bertambah). Fitur kurang: masukkan **semua fitur unggulan** Tane (blockchain, dll.), bukan cuma koin. Maskot: masuk jatuh lembut "fluffy" ala Grok Bot, lompatan halus, garis penunjuk ke maskot, gestur & mata hidup saat tenang; logo terbang ala FOMO. Jadikan aturan global | 19b |
| 7 Des 10.01 | Referensi hanya sumber ide, bukan untuk disamakan (logo terbang tidak wajib bila tak cocok). Analisis ulang frame per frame (mata, badan, elemen bertambah, arah gerak) lalu **brainstorming ide sendiri** yang playful dan cocok dengan produk | 19b |
| 7 Des 10.04 | Selalu ingat: **setiap gerakan baru/khusus ada efek suara** yang membantu | 19b |
| 7 Des 10.43 | Panel "Kenapa siram hari ini?" ada **teks terpotong**; bagian itu **tanpa permainan zoom**, terasa statis. Tambah zoom yang halus, interaktif, enak dilihat | 19b |
| 7 Des 10.46 | SFX sekitar 30 dtk & 40 dtk kurang cocok/terlalu besar (pop-up HP terlalu panjang & keras); hujan wajib bersuara; suara panel surya diperbagus; beberapa gerakan belum bersuara. HP lebih baik masuk dengan **zoom**. Intro sudah bagus. Bibit di "Belajar dari potmu sendiri" **jangan goyang**. Mainkan zoom dan komponen | 19b |
| 7 Des 11.12 | Animasi **perpindahan Ritsu ke tanah** jelek, perbaiki (11.14: ralat, Ritsu bukan Nagi) | 19b |
| 7 Des 11.16 | Zoom masih **naik-turun** (masuk lalu kembali lebar tiap ketukan). Mau: elemen **langsung besar**, kamera fokus penuh ke sana sampai latar hampir hilang (seperti Grok Bot saat masuk HP). Fokus pindah ke aktor tiap ketukan: Ritsu masuk HP → zoom ke HP; hujan → zoom ke Nagi. Detik **40 sampai akhir** terasa seperti PPT Canva: aset di tengah, Nagi & Ritsu cuma berdiri di samping, tanpa zoom. Campur zoom sangat kuat dan kamera yang **mengikuti alur/perpindahan**; boleh adegan baru. Berlaku untuk **semua video** | 19b |
| 7 Des 11.25 | Gerak dan perpindahan kamera harus **halus, tidak terlalu cepat** (cegah mabuk gerak). Motion blur hanya di bagian kamera yang tepat, karena blur juga bisa memicu mabuk gerak | 19b |
| 7 Des 11.39 | Zoom terlalu banyak sampai **tulisan terpotong**; elemen tidak terbingkai mengikuti zoom. Beberapa elemen sudah bergerak cepat tapi kamera kurang ikut bergerak | 19b |
| 7 Des 11.41 | Bukan cuma zoom + gerak kamera: **elemennya juga harus ditata ulang** untuk tiap bidikan, kalau tidak banyak yang tabrakan/konflik dan tidak seirama | 19b |
| 12 Des | Cek 32 situs referensi (affectui, evilcharts, bencho, transitions.dev, kobra, boardui, uiarc, beui, awesmos, orbui, originkit, horizonx, Liquid Glass onemorethink, designbookmark, slidshift, shotreel, neaticons, djectstudio, shotbase, cosmos, fontshare, realtimecolors, unicorn.studio, rive, shadergradient, uiverse, land-book, footer.design, typescale, iconoir, darkmodedesign, lottiefiles) dengan browser; ambil yang berguna untuk proyek ini & global; buat **skill universal bernama** (Claude Code, Codex, Antigravity) untuk UI/motion halus gaya Apple tanpa memantul/berkedip; nilai Liquid Glass untuk Android, Apple, web; situs berbayar dipelajari dari video pratinjaunya | 20 |
| 12 Des | Dynamic Island iOS perlu dikonfigurasi dan diterapkan juga ke Android, **Liquid Glass penuh**, gerak benar-benar halus gaya Apple; ambil komponen/elemen dari Liquid Glass UI dan referensi lain (skill 21st.dev boleh); cari pakai **browser MCP di Helium** (bukan Chrome headless), di 21st.dev ambil yang top today/top week; **prioritaskan aplikasi mobile**, web dirombak setelahnya; kerja **hibrida** karena Codex sedang mengerjakan kode di repo ini (jangan dibatalkan) | 21 |
| 12 Des | Aplikasi harus benar-benar seperti situs Apple. Emulator boleh dipakai (sudah pakai GPU). Pekerjaan Codex yang belum selesai karena tokennya habis, penyelesaian yang salah, dan bug lain dikerjakan Claude | 21e (emulator), 22 |
| 12 Des | Cari emulator iOS untuk Windows (GitHub atau situs resmi open source), karena Android Studio sudah ada | 22e |
| 12 Des | Perbaiki error di VS Code (banyak yang "missing"); kalau tidak memengaruhi build atau bug lain, boleh dilewati | 22c |
| 12 Des 18.33 | "Lanjutkan pekerjaan Claude sebelumnya secara terstruktur dan rapi" | 22 (sisa), lalu 21 |
| 12 Des 18.35 | Ambil banyak komponen dari https://liquidglass.onemorethink.dev/docs untuk app iOS dan Android | 21a (sumber riset diberikan langsung), 21b, 21d |
| 12 Des 18.45 | Senative mungkin, 60 FPS, fluid, ringan, modern. Pegas **boleh**; yang tidak disukai hanya pantulan yang terlalu cepat. Pegas yang halus tidak apa-apa | 21g, aturan gerak |
| 12 Des ±19.05 | Cloudflare di aplikasi nge-bug dan tidak benar-benar bekerja: perbaiki | 22f |
| 12 Des ±19.50 | Turnstile: jika memang perlu, sembunyikan bila bisa (kalau tidak, tampil juga boleh) | 22f (sudah tersembunyi) |
| 12 Des ±19.50 | Kerjakan sisa yang belum selesai; adakah yang perlu ditambah untuk mobile (dari referensi lama)? | 22, 24 |
| 12 Des ±19.50 | Grafik garis statistik jenuh/terlalu bawaan, gelombang 3D kurang: perbarui, cari referensi; fokus mobile dulu dan data statistik lain | 25 |
| 12 Des ±19.50 | Fitur sudah lengkap? Android–iOS sinkron 1:1? Web+Android+iOS masuk bersamaan bertabrakan? Siram/klaim energi di satu perangkat tersinkron ke semua? | 24 |
| 12 Des ±19.50 | Unduh emulator iOS (open source/GitHub) | 22e |
| 12 Des ±20.45 | Riset referensi: 21st.dev paling banyak disimpan/disukai, Dribbble paling banyak dilihat/disukai; lihat top today/week lewat browser MCP | 25a (aturan tetap) |
| 12 Des ±20.50 | Peringkat mingguan 21st.dev ada di bagian Newest; top today/week hanya referensi samping, cari menurut topik dulu | 25a (aturan tetap) |
| 12 Des ±21.40 | Tanaman lain bisa disematkan (pin) | 26 |
| 12 Des ±21.40 | Setelah semua selesai: analisis menyeluruh aplikasi, apakah fitur umum pengguna sudah lengkap dan bagaimana tampilannya (terasa "cuma gini doang", tanpa pembanding) | 27 |
| 12 Des ±19.35 | Tanya: apakah aplikasi perlu Cloudflare? Jarang terlihat di aplikasi lain | 22f (dijawab: server mewajibkan token; widget dibuat tak terlihat kecuali diperlukan) |
| 12 Des ±19.05 | Login mode gelap terlihat seperti gerhana (jelek): buat benar-benar malam dengan nuansa berbeda | 23 |
| 12 Des | Codex melanjutkan pekerjaan mobile Claude setelah regresi backend. Saring referensi Apple dan Liquid Glass sesuai desain Tane. Perbarui catatan per tahap untuk Codex, Claude dan Antigravity. | 22d, 25–27 |
| 13 Des | Analisis Notch Island di dalam dan di luar Tane, kejelasan teks, animasi khas Tane, pilihan dari Liquid Glass UI Onemorethink, 21st.dev dan Dribbble. Perbarui gambar web dan Android. | 28 |
| 13 Des | Tunjukkan tautan gerak sebelum penerapan. BeUI untuk kapsul, Onemorethink Toast untuk gerak dan komposisi. Native minimal 60 fps, tanpa kedip dan pantulan berlebihan. Jaga karakter Tane dan tulis checkpoint lintas agen. | 28d |
| 13 Des ±07.00 | Implementasi Notch Island Codex kurang maksimal (gerak dan lainnya): samakan dengan demo `notch-island.html`. Banyak elemen terlalu bawaan; Liquid Glass UI Onemorethink jadi acuan gerak, bukan cuma tampilan. Ukuran aplikasi masih kecil, jadi boleh eksplor lebih banyak. | 29b |
| 13 Des ±07.00 | Teks di HTML demo sudah diubah, Android belum: samakan. Nilai apakah teks terlalu banyak atau sudah cukup. | 29c, 29d |
| 13 Des ±07.00 | Cari bug mayor dan minor di seluruh proyek lalu perbaiki. | 29e |
| 13 Des ±07.00 | Simulasikan pengguna awam: masuk aplikasi, buat akun langkah demi langkah, UI, UX, kelengkapan fitur. | 29f |
| 13 Des ±07.10 | Referensi tambahan (affectui, evilcharts, bencho, transitions.dev, kobra.systems, boardui, uiarc, beui) + 21st.dev + Dribbble; kiblat tetap Liquid Glass. Ubah skill `calm-fluid-ui` agar mengikuti Liquid Glass. Pakai browser MCP bila web lambat. | 29a |
| 13 Des ±07.20 | Implementasi 1:1 Android dan iOS: yang sudah ada di Android harus sama di iOS. | 29h |
| 13 Des ±07.50 | Analisis WSM (mxhm11cr/WSM) dan xtool (xtool-org/xtool) untuk melihat/menjalankan proyek Swift langsung dari mesin ini. | 29i |
| 13 Des ±08.30 | Tidak punya iPhone: coba WSM (macOS + Xcode + Simulator). Bila terlalu berat atau gerak tidak enak dilihat, copot lagi. GPU bila bisa, CPU bila tidak. | 29j |
| 13 Des ±08.15 | Kerja hibrida: Codex mengerjakan keamanan dan backend saja; Claude mobile/UI. Kesalahan dari perubahan siapa pun ditangani saat cek bug mayor/minor. | 29e (aturan) |
| 13 Des ±09.30 | WSM ditunda ke paling akhir. Dahulukan UI dan uji sebagai pengguna awam: masuk aplikasi, layar muat, perkenalan; sudah bagus atau belum? Bisakah komponen Liquid Glass UI (dan referensi lain) dipakai di aplikasi? Kiblat tetap Liquid Glass (gerak dan UI). Jangan terlalu bawaan/membosankan seperti buatan AI; harus playful, enak dilihat semua kalangan, modern. | 29f, 29k (urutan: 29f → 29k → 29g → 29h → 29j) |
| 13 Des ±09.10 | Web nanti dulu; fokus di aplikasi (Android, iOS ikut 1:1). | 29f, 29k |
| 13 Des · Codex | Maliq meminta Codex meneruskan giliran Claude yang terputus. Mulai dari pemeriksaan masuk di 29f, lanjutkan tur dan pengujian mobile. Pisahkan kontribusi dan sisa langkah di [checkpoint Codex](../../2026-12-13-29f-codex.md). | 29f → 29k → 29g → 29h |
| 13 Des ±10.30 | Lanjutkan pekerjaan yang belum selesai. Tinjau ulang hasil Codex: benar atau tidak, bug mayor/minor, terstruktur atau tidak. UI masih terlalu bawaan; apakah Codex memakai skill calm atau menambah komponen? | 29f (tinjauan di checkpoint), 29k |
| 13 Des ±10.50 | Kerjakan keempat usulan 29k. Hapus unduhan 9,7 GB (salin yang masih dipakai). Cari referensi komponen di luar Liquid Glass UI yang mekanismenya bisa diambil, bukan cuma tampilan. Ambil animasi sesudah "Deploying" dari Action button untuk momen sekali jadi (tidak terus-menerus). Island diambil dari Toast tapi geraknya belum sama: tarikan ke bawah, naik lagi, riak air di samping. Interaksikan situsnya dan analisis geraknya. | 29k1–29k7 |
| 13 Des ±11.30 | Bagian 21 dan 22: yang selesai atau tak terpakai diceklis atau dihapus; yang belum dikerjakan disusun ulang agar terbaca, karena sering terlewat. | 21, 22 (tabel "21–22 · Belum dikerjakan") |
| 13 Des ±11.50 | Referensi 29k8 sebagian besar disetujui. Tema tiap referensi berbeda (Evil Charts condong ke keuangan), jadi ambil mekanismenya saja lalu padukan dengan tema Tane; Claude memilih kombinasi dan penempatannya agar Tane punya ciri sendiri. Gerak harus benar-benar halus. Bila gerak referensi kurang halus atau tidak jelas, pakai web Liquid Glass UI sebagai acuan. | 29k8, 29k3–29k7 |
| 13 Des · Codex | Maliq meminta kelanjutan fase Claude setelah batas sesi. Percakapan Claude 9999a116 dan berkas pukul 12.03 menunjuk 29k4. Pertahankan 29f dan 29k1–3. Catat hasil, sisa uji dan pemilik per fase. | 29k4–7, 29k9 |
| 13 Des · Codex | Kecilkan Notch Island Android dan perbaiki ketukan di sekitar kamera. Periksa apakah APK sekitar 3 MB perlu tambahan. iOS belum diperiksa pengguna. | 29l · Island Android |
| 13 Des · Penyesuaian Maliq | Kapsul memanjang secukupnya agar kedua sisi mudah ditekan meski kamera di tengah. Perhatikan juga perbedaan area kamera iPhone. | 29l |
| 13 Des · Claude (analisis) | Cek apakah 108 dp terlalu kecil; bisakah island membaca posisi/ukuran kamera otomatis (beda tiap HP Android); perlukah APK ±3,4 MB ditambah. | 29m · Island ikut kamera |
| 13 Des · Maliq | Saran Claude: tambahan motion/UI/fitur berguna; Dompet Sinar dirombak bergaya dompet kripto (lebih tersusun); lalu dashboard web dari UI Android (disempurnakan, bukan 1:1). Tanya kenapa APK hanya ±3 MB. | 30 · Dompet Sinar, 31 · Dashboard web |
| 13 Des · Maliq | Dashboard web untuk laptop/Windows, bukan salinan Android; cari referensi non-generik yang kuat, interaktif, halus; gerak berkiblat Liquid Glass UI web; kirim rekaman Android. | 31 · Dashboard web |
| 13 Des · Maliq | Rombak dashboard web, tapi satu keluarga dengan Android: tema sama, berbeda seperlunya agar tidak jenuh, fitur setara supaya tidak ada platform yang ditinggal. | 31 (prinsip + tabel paritas) |
| 13 Des · Maliq (kritik) | Riak/tarikan island hanya saat kabar baru masuk, bukan setiap ketuk. Mode latihan perlu pemicu kabar yang masuk akal untuk demo (bukan tombol "kirim notifikasi"). | 29n · Riak hanya saat kabar masuk |
| 13 Des · Maliq (sore) | Selesaikan implementasi terakhir (31g), cek kehalusan web (tanpa kedip/pantulan berlebih yang memicu mabuk gerak), cari bug mayor/minor web dan aplikasi, lalu push semua perubahan ke GitHub. Hasil: tes landing usang diperbaiki (tirai kini dilepas setelah terangkat; tema memudar, jadi warna dibaca setelah pudar selesai). `motion/` (video 133 MB, melebihi batas GitHub 100 MB) tidak ikut dikomit. | 31g → 31f → 32 (cek bug) → push |
| 14 Des siang · Maliq | Landing yang diubah Codex (c95d921) jelek: kembalikan seperti sebelumnya (dashboard Codex tetap). Island Android: ukur kamera, kapsul terlalu tipis/kecil dan sulit ditekan; ketuk biasa dan menghapus kabar tanpa reaksi, reaksi hanya saat kabar masuk; cari teknik/referensi. | 34a landing, 34b island |
| 14 Des siang · Maliq | Dashboard web: klik "Cabai/cabang 1" langsung pindah ke pot (ubah), data kosong di website, Dompet selalu "bertambah" tiap dibuka; rombak agar enak dilihat pengguna lain (calm-fluid-ui). | 34c dashboard |
| 14 Des malam · Maliq | Data kosong terjadi di web Smart Agro (situs utama, bukan live): begitu diklik langsung kosong, tak ada data sama sekali. Lanjutkan pekerjaan yang belum selesai. | 34c data kosong, 35b sisa, 35e, 35f |
| 14 Des sore · Maliq (untuk rencana) | Web belum satu keluarga dengan Android: font, gerak beberapa elemen. Angka yang berubah (mis. setelah disiram) berkedip/melompat; harus bergulir perlahan sampai nilainya sama. Pindah tanaman dan menu → pot masih berkedip. Pemilih tanaman di Aktivitas masih kotak bawaan yang kaku. Rombak UI: mirip aplikasi, tidak 1:1, beda secukupnya agar tidak jenuh dan tidak asing. | 35 · Paritas rasa web ↔ Android |
| 14 Des · Maliq | Analisis bug mayor/minor web, iOS, Android lalu perbaiki; cek semua file env; push ke GitHub + rilis; commit kerja Codex dengan co-author Codex agar kontribusinya bertambah | 33 (selesai 14 Des: merge rilis v0.2.5, perbaikan gateway/lint/merge, env lengkap, rilis Android v0.2.6) |
| 21 Des · Maliq | Cari referensi di skill calm-fluid-ui agar aplikasi mobile terasa seperti aplikasi Apple premium; tunjukkan elemen yang masih kurang premium beserta alasannya; ambil yang unik tapi masuk tema. | 39 · Usulan dari skill calm-fluid-ui |
| 21 Des · Maliq | Lanjut ke Codex, cek, gabung ke main, rilis baru (model astra 6.3 high). | 39 (selesai, rilis v0.2.9) |
| 21 Des · Maliq (HP fisik v0.2.9) | Island tidak selalu aktif di dalam aplikasi (di luar ada); efek riak notifikasi hilang; tidak ada animasi sukses setelah siram seperti Liquid Glass *Action button*; tab bar masih tembus pandang; animasi ketuk pot terlalu cepat sampai terasa berkedip; cari elemen/animasi dari changelog Liquid Glass dan minta konfirmasi. | 40 |
| 21 Des · Maliq | Ralat: yang tembus pandang lingkaran di tanaman atas, tab bar sudah bagus. Cari referensi di docs Liquid Glass; rombak "Setahun merawat" (terlalu kecil, animasi terlalu memaksa). | 40d, 40f, 40g |
| 21 Des · Maliq | Cari komponen yang belum premium; ambil referensi dari 21st.dev, liquidglassdesign.com dan docs Liquid Glass (prompt dan pratinjaunya sama, jadi aman dijadikan acuan); setelah cocok kirim ke Codex lalu Claude cek. | 41 |

## Keputusan pengguna

- Maskot: ketuk sekali = gelembung kata berisi ringkasan data pot; ketuk dua kali = obrolan; seret tetap ada.
- Obrolan memakai AI sungguhan nanti (pilihan B). Sekarang **UI saja**; kunci API dan fungsi backend menyusul.
- Statistik tidak lagi garis polos. Jenis grafik dipilih Claude dari referensi; semuanya bisa disentuh untuk membuka angka.
- Semua bergerak saat pindah menu, termasuk grafik yang digambar ulang.
- Hari ini dirombak, tidak "default".
- Tanaman: hanya **cabai dan bawang**. Arah seni berganti dua kali: "render realistis" (05.27) → "tidak terlalu realistis, seperti 8742747" (07.30) → "masih seperti foto" (10.30). Yang berlaku: bagian 9.
- Nagi melayang di atas tab bar, bukan di kartu tanaman. Ritsu tetap di kartu ringkasan Aktivitas.
- Cuaca di Detail tanpa klik: langit panggung, cahaya tanaman, dan kapsul cuaca.
- Gerak: halus, teredam kritis, tanpa pantulan, kedip, atau blur.
- **Ralat 12 Des 18.45:** pegas boleh dan boleh sedikit melewati titik akhir, asal **pelan dan halus**. Yang dilarang: pantulan cepat (pegas kaku dengan redaman rendah, seperti ζ 0,34–0,6 di Liquid Glass UI). Pegas "cair" Tane: ζ ≈ 0,8 dan kekakuan rendah (lewat ≤ 2 %, tenang ±0,5 dtk).
- Referensi dicari sendiri: 21st.dev (saves terbanyak), Dribbble (dilihat/disimpan terbanyak), Awwwards.

## Referensi yang dipakai

| Sumber | Yang diambil |
| --- | --- |
| Dribbble 20464065 "Radial Chart" (521 rb dilihat) | Cincin konsentris ala Activity + label tersentuh |
| Dribbble 15805763 (105 rb) dan 26344910 (60 rb) | Tanaman sebagai pusat layar; "AI Chat" di samping nama tanaman |
| Dribbble 8742747 (101 rb) | Arah seni tanaman: satu tanaman, bentuk sederhana, daun sedikit dan besar, permukaan halus, warna tegas, cahaya studio, latar polos |
| Dribbble 10161375 (video) | Poros di pangkal pot, tajuk tertinggal sesaat (gerak sekunder); pantulannya TIDAK diambil |
| 21st Activity Heatmap Calendar (138 ambil/30 hr), Heat Calendar | Heatmap jam × hari, sentuh sel |
| 21st Ridgeline, 3D contribution skyline | Lanskap 3D tujuh kurva harian, putar dengan jari |
| 21st Donut Chart (159 instal), Donut swap center | Donat dengan angka tengah yang berganti saat potongan disentuh |
| 21st Agent Chat (90 instal), Suggestions (216 instal) | Gelembung pesan + chip pertanyaan cepat |
| 20 Des | Naikkan UI Android dengan `calm-fluid-ui` dan referensi 60fps.design. Kerja hibrida hemat kuota: Claude menyeleksi, menulis brief dan menguji; Codex (`gpt-6.3-astra`, high) mengerjakan dalam satu sesi; Gemini mencari. Cek hasil Antigravity. Buat aturan hibrida global. | 36 |
| 20 Des malam | Referensi pertama terasa terlalu default. Claude mencari lebih luas dan melihat geraknya sendiri, tidak harus setema, asal terasa aplikasi premium Apple. Lima ide disetujui. | 37 |
| 21 Des | Aplikasi mobile dulu (web diabaikan): jadikan terasa aplikasi premium Apple yang dipakai banyak orang karena UI-nya enak. Tutup celah boleh. Claude cari referensi dulu, tunjukkan rinciannya, lalu Codex (`gpt-6.3-astra`, high) mengerjakan. | 43 |
| 22 Des | Iklan baru (bukan pratinjau fitur) bergaya motion graphic cepat-playful dengan "Popular" (The Weeknd) suntingan 47 dtk; Claude mengerjakan sendiri, GPT Image 2.6 (ninerouter) untuk aset, tanpa aset/tangkapan layar aplikasi asli; referensi di Downloads hanya acuan tempo. | 19c |
| 22 Des (2) | v3 jelek seperti PPT, lebih buruk dari preview. Rombak total dari nol: tanpa GPT Image, cek semua video motion graphic di Downloads, konsep baru (jangan pakai konsep v3). | 19d |
| 22 Des (3) | Iklan promosi gaya motion graphic untuk Tane tanpa memakai aset sebelumnya. | 19e |
| 22 Des (4) | Nilai skill Atlas Stripe Motion, bandingkan dengan skill motion lain, dan pasang logika v5 ke Codex. Hasil: skill `one-take-film`. | 19e |
| 22 Des (5) | Cari video motion graphic buatan Claude/Astra di X, jadikan referensi untuk Claude dan Codex, mulai dibuat. Hasil: 14 gerakan siap pakai di `one-take-film` dan film contoh `motion/gerakan/`. | 19e |
| 22 Des (6) | Jadikan animasi segar sebuah skill yang bukan templat untuk Antigravity, Codex, dan Claude Desktop; cari skill/alat per bidang; seleksi MCP, skill, dan alat yang tidak berguna atau tumpang tindih di semua aplikasi. | 19e |
| 22 Des (7) | Skill tampilan premium, backend aman terhadap serangan AI, skripsi/makalah acuan UI/ITB, dan pasang alat yang direkomendasikan bila berguna. Hasil: `premium-app`, `secure-backend`, `skripsi-dan-makalah`, `duckdb`. | 19e |
| 22 Des (8) | Tampilan premium harus menggabungkan hal yang tampak tidak cocok tetapi masuk akal, prompt referensi diolah ulang, tanpa kedip, 60 fps, dan tidak terpaku Liquid Glass. Contoh harus bisa dicoba. | 19e |
| 22 Des (9) | Contoh HTML yang menggabungkan Liquid Glass dan gaya premium, dengan referensi aplikasi premium dari X, memakai satu skill saja. Hasil: `design-previews/premium-app/nanti.html`. | 19e |
| 22 Des (10) | Perbaiki skill dan aturan yang tumpang tindih di Claude, Codex, Antigravity; cara memadukan UI elegan yang padat dengan sedikit Liquid Glass. Hasil: aturan satu pemimpin per tugas, `kaca-secukupnya.md`, `design-previews/premium-app/temu.html`. | 19e |
| 22 Des (11) | Nilai aplikasi Android (tanpa web) dengan `premium-app` dan usulkan perbaikannya. Hasil: penilaian di `HANDOFF.md`, menunggu pilihan. | 19e |
| 22 Des (12) | "Ya, kerjakan": betulkan empat masalah hasil penilaian, lalu buat ide 1 (pot yang bisa digeser waktunya) langsung di Compose. Hasil: bagian 44 di `HANDOFF.md`, menunggu pendapat Maliq. | 44 |
| 22 Des (13) | "ok kerjakan": tiga perbaikan UI utama dan poles kecil di Android, lalu APK uji. Koreksi: gambar tanaman jangan terpotong di atas dan harus seimbang. Hasil: bagian 45 di `HANDOFF.md`. | 45 |
| 22 Des (14) | Push dan rilis Android; nilai landing dibanding Awwwards (±6,5/10, narasi putus di tengah); buat rancangannya. Hasil: v0.2.14 dan `docs/superpowers/specs/2026-12-22-landing-satu-hari.md`. | 46 |
| 22 Des (15) | Landing 2D ditolak: ingin 3D setara Awwwards dengan arahan kamera dan permainan seperti why.zero.university; dikerjakan hibrida dengan ChatGPT `gpt-6.3-astra` (high/xhigh), Claude memeriksa. Hasil: rancangan `2026-12-22-landing-selam.md`, gambar kunci, dua brief; menunggu persetujuan. | 46 |
| 22 Des (16) | Landing: tidak harus realistis tapi berkarakter; landing jadi tempat bermain yang mengenalkan produk. Purwarupa mainan bulat dikritik: atas kosong, bawah mirip jaringan tubuh, permainan cuma menahan tombol; lingkungan harus terasa seperti dunia lain. Prompt lanjutan ke Astra wajib di sesi yang sama. Hasil: skenario "Dunia seluas satu pot", gambar kunci baru, brief diperbarui; menunggu persetujuan. | 46 |
| 22 Des (17) | Landing: tambah referensi pemenang (gulir sampai bawah), kamera, lingkungan dan cahaya harus sinematik dan mendukung produk; permainan cukup dua, asal tidak pasaran. Hasil: revisi 2 spesifikasi dan empat bidikan kamera baru; menunggu persetujuan sebelum lanjutan ke Astra. | 46 |
| 22 Des (18) | Landing: jalankan revisi 2; tampilan 3D harus sama dengan render Blender, bergerak, dan bereaksi saat disentuh; Claude ikut memoles 3D-nya; penalaran Astra boleh dinaikkan. Setelah landing selesai, diskusi video. | 46 |
| 22 Des (19) | Landing: gulir lebih panjang (30–45 detik), suara efek yang mewah dari rekaman (bukan sintesis), 3D lebih detail (serangga, efek), kamera lebih dimainkan, referensi dari situs produk pemenang Awwwards (bukan portofolio). Maliq belum bisa memainkan permainannya dan melihatnya diam: cari sebabnya, kirim video. | 46 |
| 22 Des (20) | Landing: lanjutkan babak 3-7, buat lebih tajam (HD). Lingkungan sudah bagus; tanaman dan cabai terlalu seperti plastik, buat alami. Referensi dipakai untuk menambah dan merevisi yang sudah ada. | 46 |
| 22 Des (21) | Landing: ukuran Tane harus sama di semua babak (awal kecil, akhir besar); penutup kosong, HP kosong, dan suasananya beda dari babak lain; penutup menggabungkan 2D dan 3D dengan kamera yang dimainkan; layar muat baru yang menyambung ke adegan pertama; terapkan acuan situs produk. | 46 |
| 22 Des (22) | Landing: penutup 2D ditolak ("jelek, ngerusak"), jangan pakai 2D. Ganti dengan 3D yang terasa seperti dunia game (bukan dimainkan): lapisan-lapisan dunia terlihat, masuk terowongan, masuk ke akar dan ke dalam tumbuhan untuk melihat yang terjadi di sana; awalnya menunjukkan produk dulu. Acuan suka: jam (The Watch) dan lampu di hutan (ATMOS). Konsep dibuat di Blender, pengerjaannya dilempar ke ChatGPT; Claude hanya memperbaiki yang belum bagus atau belum valid. | 46 |
| 22 Des (23) | Landing: cerita panjang yang benar-benar **masuk**, bukan zoom. Pembuka yang sekarang bagus. Setelah itu lapisan dunia, masuk batang, akar, lingkungan Tane, masuk lewat sensor seperti portal/terowongan, sampai ESP32 dan bagian lain, lihat prosesnya. | 46 |
| 22 Des (24) | Landing: alur disetujui. Isi produk dirinci penuh (sensor kelembapan, suhu, pH, lalu apa yang dikerjakan ESP32); tumbuhan hanya jalurnya. Bagian HP dan blockchain di akhir bila tidak kepanjangan. Kamera sangat halus, tidak bikin mabuk gerak. Langsung kirim ke ChatGPT. | 46 |
| 22 Des (25) | Bersihkan berkas dan repo GitHub yang tidak terpakai; README profil yang profesional sekaligus playful. **Selesai.** | di luar Tane |
| 22 Des (26) | Landing: render Blender buatan Claude lebih bagus daripada bentuk buatan ChatGPT, jadi tampilan dibuat Claude. Tulisan jangan diam di kiri atau kanan terus; berpindah mengikuti kamera dan permainan. | 46 |
| 22 Des (27) | Landing: rombak habis bagian buatan GPT (terowongan, batang, isi ESP32 jelek; konsepnya tidak dipahami). Claude mengerjakan sendiri, ChatGPT dihentikan. Cerita baru satu dunia: pot dibelah (`blender/alur.py`). | 46 |
| 22 Des (28) | **Setelah landing selesai:** ganti semua layar pemuatan aplikasi web (halaman masuk, masuk demo, ke dashboard) jadi elegan dan premium. Yang sekarang dianggap jelek. | 47 |
| 23 Des (29) | Landing: draf kamera "Satu pot, terbelah" ditolak (seperti video, bukan landing page). Rombak konsep dari awal supaya setara Awwwards; pilih konsep dulu. | Tiga usulan diajukan, menunggu pilihan |

## Bagian

### 1–6. Selesai (6 Des pagi)

1. **Tanaman render.** Gambar GPT Image lewat 9router, WebP beralfa di `res/drawable-nodpi`. `PlantStage` melenturkan gambar lewat AGSL (API 33+) atau geser miring (API < 33). Kurangi gerak: diam.
2. **Data latihan 7 hari.** Generator deterministik di `Demo.kt`, tetap berlabel "Data latihan".
3. **Kit grafik (`Charts.kt`).** Cincin zona, donat "waktu di zona", heatmap jam × hari, lanskap 3D, garis berarea dengan telusur. Canvas saja, tanpa library baru.
4. **Gerak pindah tab.** Kartu tab masuk berurutan (pudar + naik 14 dp, 45 ms antar kartu); grafik digambar ulang setiap tab dibuka.
5. **Maskot bicara.** Gelembung kata, lembar "Tanya Nagi/Ritsu" (gelembung pesan, chip cepat, kolom ketik). `LocalAssistant` sekarang, `RemoteAssistant` nanti.
6. **Hari ini.** Kartu panggung + ubin pot dua kolom (daftar biasa saat teks sangat besar).

### 7. Umpan balik 07.30

- [x] `FloatingNagi.kt`: Nagi bertengger di tepi atas kapsul tab bar (terpotong di garis `NAGI_PEEK` seperti ikon), bisa diseret ke mana saja, condong mengikuti gerak, terangkat 1,08, wajah senang; dilepas dekat bar → bertengger lagi; salam pertama sekali. Dihapus dari kartu tanaman.
- [x] Urutan gambar: lapisan pudar di bawah Nagi, kapsul tab bar di atasnya (kaki di balik kaca).
- [x] Heatmap: ketuk sel yang sama/di luar grid melepas, lepas sendiri 3 dtk setelah jari diangkat. Lanskap 3D: lepas saat ketuk titik sama atau 4 dtk.
- [x] Cuaca di Detail: langit panggung, cahaya tanaman (`Sky.light`), kapsul `WeatherPill`; pot latihan punya langit dan umur berbeda.
- [x] Render bergaya 8 tahap + animasi tumbuh antartahap (bagian atas bibir pot diskalakan, pot diam). **Gaya ditolak 10.30, dilanjutkan di bagian 9.**
- [x] Tes unit 161 lulus, `assembleDebug` hijau (AGSL `span` diganti; shader yang ditolak kompiler jatuh ke geser miring).
- [x] Tangkapan API 35 (`android/.tmp/tane/p2/35b-*`): salam, ubin, gelembung, Nagi diseret, kembali ke bar, Tanya Nagi, cuaca Detail, rekaman tumbuh.
- [x] Tangkapan heatmap lepas (`p2/35h-*`): pilih → ketuk lagi lepas → pilih → lepas sendiri setelah 3,8 dtk.

### 8. Nagi di tab bar lebih besar dan lebih hidup

- [x] Lebar 62 → 78 dp; duduk di tepi bar dengan seluruh wajah terlihat (tepi menutupi kaki saja), batas seret ikut.
- [x] Hidup saat diam: napas 3,6 dtk dibaca di lapisan (tanpa recomposition), lirikan tiap 6–10 dtk; diam total saat kurangi gerak.
- [x] Bereaksi pada aplikasi: wajah dari `moodFace` (kering/panas = cemas, tanpa kabar = sedih, mulai kering = memperhatikan), senang saat siram dicatat, terayun maks. 5 dp mengikuti scroll lalu tenang.
- [x] Tes unit `nagisFaceAgreesWithWhatHeSays`.
- [x] Mata bulat dan jelas: diturunkan dan dibuat hampir bulat sehingga tepi caping tidak lagi memotong ujung atasnya miring (penyebab kesan marah). Berlaku di semua tempat Nagi digambar kode; ikon/tanda merek (`brand_icon.py`) tidak diubah.
- [x] Tanpa sudut sama sekali (11.41): mata digambar elips sejati (bukan kapsul bersisi lurus), kedip menipis jadi lensa melengkung, Mengintip menurunkan caping hanya sampai di atas mata (8, bukan 13) sehingga caping tidak pernah memotong mata kecuali Sembunyi.
- [x] Mata bulat penuh (11.27): lingkaran sempurna di semua wajah, tanpa potongan alis miring (wajah Sedih/Khawatir dulu memotong ujung mata sehingga bersudut), kedua mata sejajar; sedih/khawatir dibawa caping, ukuran mata, dan arah pandang.
- [x] Kedip (Nagi dan Ritsu): menutup 110 ms, membuka 160 ms, tiap 3–6,5 dtk, 20% kedip ganda; tidak saat kurangi gerak.
- [x] Jalan-jalan: tiap 12–22 dtk berjalan di tepi tab bar ke tempat duduk lain (52 dp/dtk, langkah kosinus 16 dp, condong 4° dan melihat ke arah jalan); berhenti saat disentuh/diseret/kurangi gerak. Rekaman `p2/35w-n5-jalan.mp4`.

### 9. Tanaman bergaya ilustrasi 3D bersih (bukan foto)

- [x] Arah seni dari 8742747: bentuk disederhanakan, daun lebih sedikit dan lebih besar, permukaan halus tanpa tekstur foto, warna tegas, cahaya studio lembut. Pot sage Tane yang sama di semua tahap.
- [x] Uji dua gambar (cabai berbuah, bawang umbi) berdampingan dengan render lama: jelas ilustrasi, bukan foto; lanjut ke 8 tahap hanya bila jelas tidak terlihat seperti foto.
- [x] Normalisasi pot (bibir .7195, pot x .3519–.6481, dasar .9746: sama dengan set lama) dan perbarui `PlantRender.top`; aset 1.040 → 660 KB; tumbuh antartahap tetap berjalan.
- [x] Kredit di `docs/ACKNOWLEDGMENTS.md`. Tangkapan `android/.tmp/tane/p2/35p-*`.

### 10. Halaman awal (login) tidak kosong

- [x] Panggung hidup di belakang Nagi dan Ritsu (`WelcomeGarden.kt`): tiga bukit lembut dengan tunas yang bergoyang (5 dtk/ayun), dua awan lewat ±90 dtk, matahari/bulan dan bintang diam di posisi jam sebenarnya; semua dari palet, nilai bergerak hanya dibaca di fase gambar. Kebun menjangkau ruang kosong di atas barisan maskot, jadi Nagi tidak mengecil pada teks besar.
- [x] Nagi dan Ritsu tidak diam (`WelcomeBeat`): tiap 5–9 dtk saling melirik atau Ritsu menyiram tunas di sampingnya (3 tetes melengkung, tunas tegak dan tumbuh, berbunga setelah beberapa siraman); ketuk Ritsu = menyiram, ketuk bukit = tunas terdekat merunduk + Nagi menoleh. Kurangi gerak: diam, tunas sudah berbunga.
- [x] Teks dan tombol tetap mudah dibaca: kebun hanya di ruang antara teks dan panel; dicek terang, gelap, teks 200% (`android/.tmp/tane/w10/b-*`). Tes `ritsuWatersTheWelcomeSproutOnRequest`.

### 11. Perkenalan Nagi saat membuat akun

- [x] Saat beralih ke "Daftar", judul lembar menjadi gelembung kata Nagi (`SpeechBubble`, ekor ke arahnya) dan kalimatnya mengikuti isian: sapaan, Nama ("aku pakai untuk menyapa"), Email ("untuk masuk dan memulihkan akun"), Kata sandi (caping turun), sandi ditampilkan (mengintip), Konfirmasi.
- [x] Wajah dan kalimat dari satu fungsi `signupGuide()` sehingga selalu cocok: Hidden/Peek untuk sandi, Worried untuk galat server, sandi pendek, atau konfirmasi belum sama (dihitung setelah panjangnya sama, jadi tidak cemberut tiap huruf), Happy saat siap, Focus saat mengetik nama/email. Surprised tidak dipakai: tidak ada momen yang pas tanpa terasa mengagetkan.
- [x] Halaman kode email dipandu Nagi (gelembung "Aku kirim kode…", wajah ikut digit, cemas saat kode ditolak, senang saat 6 angka). Lembar ikon "Selamat datang" (`WelcomeSheet`) dihapus dan diganti perkenalan (`Introduction.kt`, `Screen.Intro`).
- [x] Akun baru = daftar email (setelah kode, atau langsung bila tanpa konfirmasi) atau `Session.isNew` (selisih `created_at` dan `last_sign_in_at` dari server < 2 menit, kebal jam HP salah). Perkenalan tertunda disimpan per akun (`intro-for`), jadi aplikasi yang ditutup di tengah melanjutkannya; akun lama langsung ke Hari ini. Nama diambil dari akun (Google atau isian Daftar) dan disimpan hanya bila diubah.
- [x] Perkenalan 5 langkah (Halo Nagi → Ritsu → nama → siram → Siap): kamera pegas teredam kritis membuka dengan dorongan pelan ke Nagi, antarlangkah mundur lalu maju ke yang bicara (pegas pertama dipotong 260 ms sehingga dua gerak menjadi satu lengkung), bukit tertinggal 1/5 setiap geseran (paralaks horizontal saja, kaki tetap menapak), ekor gelembung mengikuti pembicara. Kurangi gerak: tampilan lebar tetap, kata hanya memudar. Tepi panggung memudar ke kanvas.
- [x] Pembaca layar: satu wilayah `liveRegion` sopan per halaman (kalimat Nagi di Daftar, kata tiap langkah perkenalan); garis langkah dibaca "Langkah 2 dari 5".
- [x] Tes: `IntroductionTest` (akun baru vs lama, wajah = kata, sapaan nama depan, kamera tidak memperlihatkan tepi dunia dan pembicara selalu terlihat di 4 ukuran panggung; tes ini menangkap bidikan siram yang melempar Nagi ke luar layar), `AuthFlowTest` (kalimat Daftar, wajah kode, perkenalan dari ujung ke ujung, Lewati). 170 tes lulus, lint 0 galat, `assembleDebug` hijau.
- [x] Tur emulator API 35 (`android/.tmp/tane/s11.mjs <out> s11 [form|intro|extra|all]`, sel "Putar perkenalan (Debug)" di Akun, juga di mode tamu, karena debug tersambung ke produksi): Daftar (sapaan → Nama → caping turun saat sandi), lima langkah perkenalan + "Siap, Petani!", rekaman perpindahan kamera tanpa frame kosong, gelap, teks 200% (label Nama menumpuk), kurangi gerak (tampilan lebar diam, hanya kata dan ekor yang pindah), 360 dp. Hasil di `android/.tmp/tane/s11/` (lembar `sheet-intro.png`, `sheet-gelap-200.png`, `sheet-extra.png`). Belum: API 30 (dicek bersama di bagian 13).

### 12. Animasi masuk aplikasi dan masuk Hari ini

**12a. Revisi perkenalan (permintaan 15.05), dikerjakan lebih dulu.** Penyebab kamera tersendat: tinggi gelembung berubah tiap langkah sehingga panggung ikut berubah ukuran; efek kamera dikunci ke ukuran panggung, jadi ia diulang setiap frame selama perubahan itu (pegas dibatalkan, kecepatan hilang). Ditambah dua pegas yang disambung (mundur dipotong 260 ms lalu maju) yang tidak meneruskan kecepatan.

- [x] Kamera satu lintasan: zoom-geser optimal van Wijk & Nuij (2003, yang juga dipakai `d3.interpolateZoom`, ρ = √2): mundur, geser, maju sebagai satu lengkung, digerakkan satu nilai 0→1 (kurva `GLIDE`, 600–1.200 ms menurut panjang lintasan). Bidikan dihitung ulang tiap frame dari panggung saat itu, jadi keyboard atau kolom nama tidak lagi memulai ulang animasi.
- [x] Bidikan diam dimasukkan ke batas dunia (`held`): sebelumnya ujung gerak 6–23% di luar batas sehingga penjepit tepi aktif/lepas di tengah gerak (patahan). Sisa patahan < 1 dp/frame. Penjepit softplus dicoba dan terukur lebih buruk (1,41 vs 0,95 dp/frame), jadi dibuang.
- [x] Tinggi gelembung tetap di semua langkah (dipesan setinggi kata terpanjang), jadi panggung tidak melompat antarlangkah.
- [x] Geser panggung ke kiri/kanan untuk pindah langkah: kamera mengikuti jari di lintasan yang sama, dilepas → selesai (>30% atau dilempar) atau kembali dengan mulus. Langkah Nama tanpa nama: tertahan lembut (maks. 8%).
- [x] Mata Nagi dan Ritsu mengikuti jari di mana pun di panggung (dibulatkan per 1/4 agar jarang recomposition).
- [x] Langkah Ritsu: Ritsu "membaca" pot (kapsul Lembap, Suhu, pH naik dari tanah, melengkung di atas kepalanya, tenggelam di belakangnya), lalu menoleh ke Nagi yang tersenyum; ketuk Ritsu untuk membaca lagi.
- [x] Langkah Nama: papan nama tertancap di kebun di kiri Nagi, menulis nama panggilan (kata pertama) saat diketik, Nagi meliriknya; tetap ada sampai "Siap".
- [x] Tes: `theCameraTakesOneSmoothPathBetweenSteps` (ujung tepat, tak pernah zoom keluar dunia, perubahan kecepatan ≤ 2,5 dp/frame pada 60 fps di 4 ukuran panggung, maju dan mundur), bidikan diam tidak tersentuh penjepit, papan nama ada di bidikan Nama; `aSwipeOnTheStageMovesBetweenStepsButNotPastAnEmptyName`; render Robolectric 7a–10 terang/gelap.
- [ ] Tur emulator + rekaman perpindahan (emulator dimatikan sistem karena memori rendah; menunggu izin Maliq untuk menyalakan lagi). Dicek bersama bagian 13.

**12b. Animasi masuk aplikasi.**

Rancangan (6 Des sore): satu Nagi berpindah antar layar. Tiap layar melaporkan "tempat duduk" Nagi (`nagiSeat`: `login` panggung Welcome, `intro` panggung perkenalan, `perch` tenggeran di tab bar, `brand` tanda merek Hari ini). Saat layar berganti, `NagiFlight` (di `Entrance.kt`) menerbangkan satu Nagi di atas semua lapisan dengan lengkung (`flightFrame`, 0,62–0,98 s, kurva `GLIDE`), mengikuti tempat tujuan yang masih bergerak. Pendaratan dua tahap: tempat duduk muncul di bawahnya, lalu ia memudar, jadi tidak ada dua Nagi setengah transparan bertumpuk. Tanda merek splash adalah potongan caping Nagi yang sama (`markOnNagi`, dihasilkan dari `brand_icon.py`), sehingga mendarat di Nagi = menjadi Nagi. Kartu Hari ini (`arrive` → `wake`) menunggu sampai Nagi melewati posisinya.

- [x] Buka aplikasi: tanda merek dari splash berubah menjadi Nagi (caping yang sama), lalu Nagi memimpin isi layar masuk.
- [x] Buka aplikasi saat belum masuk: dari splash ke layar login (Welcome) dengan animasi dipimpin Nagi dan Ritsu, bukan hanya blok naik.
- [x] Masuk Hari ini (setelah login atau buka aplikasi): Nagi berjalan/melayang dari panggung awal ke tab bar, kartu muncul mengikuti lintasannya, angka dan grafik naik dari nol; bukan pudar + geser biasa.
- [x] Masuk ke perkenalan: Nagi dari layar sebelumnya berpindah ke panggung perkenalan sebagai satu tokoh (shared element). Sekarang dari Welcome dua Nagi bersilang pudar di posisi berbeda (render 12a, 200–1.200 ms), dan dari Daftar layar langsung berganti tanpa transisi.
- [x] Interaktif: ketukan selama animasi tidak hilang; jari bisa menyela.
- [x] Kurangi gerak: tanpa terbang, langsung di tempat.
- Hasil 12b (6 Des ±16.25): `NagiFlight`/`nagiSeat`/`NagiFlier`/`wake` di `Entrance.kt`; splash (atau pengganti splash setelah 1,5 dtk) mendarat di Nagi Welcome; login/perkenalan → tenggeran tab bar atau tanda merek Hari ini; kartu bangun saat Nagi lewat (`sweep`), angka naik dari nol; sentuhan mempercepat (`hurry`) tanpa menelan ketukan; kurangi gerak tanpa terbang (`ReducedMotionTest`). 179 tes lulus, lint 0 galat, `assembleDebug` hijau. Render `android/.tmp/screenshots/a4a/` (`sheet-12b-buka`, `sheet-12b-tenggeran`, `sheet-12b-diam`, `*-11a/11b`). Belum: rekaman emulator.

### 13. Verifikasi dan catatan

- [x] `testDebugUnitTest` (189/189), `lintDebug` (0 galat, 30 peringatan lama), `assembleDebug`, `assembleBenchmark` (R8 + `lintVitalBenchmark` hijau, 6 Des ±19.47).
- [ ] Tur emulator API 35 dan 30: 412/360 dp, terang/gelap, teks 200%, kurangi gerak; rekaman animasi masuk, login, daftar, Nagi, tanaman tumbuh (menunggu izin Maliq menyalakan emulator).
- [x] HANDOFF, Obsidian, baris Progres CLAUDE.md (6 Des ±19.50).

### 14. Token energi surya

Yang sudah ada (6 Des): layar "Hadiah & energi" di Akun (`RewardsScreen`, segmen Hadiah/Energi/Banding), saldo poin terkonfirmasi/direservasi, katalog + reservasi OTP, bukti energi (`energy_workspace`), banding, kebijakan Wh per token + halving (`20261125000000_energy_token_schedule.sql`), fungsi `energy-ingest`. Web: `src/lib/wallet.ts`, `src/lib/chainProof.ts`. Kekurangan: tersembunyi di daftar Akun, tampil sebagai daftar teknis, istilah campur (poin/token, "bukan token kripto").

- [x] Nama dan singkatan token (usulan dicatat di Keputusan pengguna; satu konstanta agar mudah diganti).
- [x] Pintu masuk yang tenang: kapsul kecil saldo di judul Hari ini (bukan tab baru), plus baris di Akun; tab bar tetap 4.
- [x] Layar dompet: saldo besar bergulir, energi hari ini dari panel (Wh) → token, progres menuju token berikutnya, jadwal halving (kurva emisi yang bisa disentuh), riwayat cetak per hari, katalog tukar; peta jalan on-chain (ERC-20 Ethereum, USDT) sebagai rencana yang jelas belum aktif.
- [x] Mode tamu/demo menampilkan contoh yang jujur (ditandai contoh, tanpa angka karangan dari server).
- [x] Catatan backend untuk Codex: `docs/superpowers/specs/2026-12-06-token-energi-backend-untuk-codex.md` (kontrak data yang dipakai UI, endpoint yang kurang; Codex tidak mengubah UI).
- [x] Tes unit untuk perhitungan halving/emisi yang dipakai grafik (`WalletTest`, termasuk render terang/gelap); tur emulator belum (butuh izin menyalakan emulator).
- Hasil 6 Des ±17.10: token **Sinar** (`SINAR`, konstanta `Sinar` di `Wallet.kt`), kapsul saldo di judul Hari ini (hanya bila sesi aktif), baris "Dompet Sinar" di Akun, layar dompet (saldo bergulir, panel hari ini → Sinar, progres ke Sinar berikutnya, grafik 7 hari yang bisa disentuh, tangga halving, rencana on-chain), contoh bertanda "Contoh" di mode latihan. Render: `android/.tmp/screenshots/a4a/sheet-14-dompet.png`. Permintaan backend untuk Codex ditambahkan di dokumen spesifikasi di atas.

### 15. Pemeriksaan bug mayor dan minor

- [x] Tinjau seluruh proyek (Android, web, backend) untuk bug mayor/minor; perbaiki yang aman, catat sisanya dengan tingkat keparahan.
- [x] Pemeriksaan wajib web (`lint`, `typecheck`, `test` 281/281, `build`, `git diff --check`, Python self-test 10 skenario, PGlite 49 migrasi + `tests/android-owner-backend.sql`) dan Android (`testDebugUnitTest` 189/189, `lintDebug` 0 galat, `assembleDebug`, `assembleBenchmark`) setelah perbaikan.
- Temuan yang diperbaiki (6 Des ±19.47):
  - [x] **Mayor (audit DetailScreen.kt):** cabang `else PlantScene(...)` sebelumnya tersangkut ke `if (condition != null && outdoor) WeatherPill(...)` bukan `if (render != null)`, sehingga tanaman non-cabai/bawang di luar ruang tidak merender pot dan tanaman cabai/bawang di dalam ruang menumpuk `PlantStage` + `PlantScene`. Dipisahkan dengan benar.
  - [x] **Minor (tercatat):** pot latihan di `Demo.kt` kini memakai nama pot alami (`practicePotName`: "Cabai teras", "Cabai balkon", "Bawang rak", "Cabai halaman", dst.) terpisah dari judul skenario (`AppState.demoScenarios`, tetap tampil di Diagnostik sensor & catatan kartu saran), jadi Nagi tidak lagi menyebut deskripsi skenario.
  - [x] **Minor (tercatat):** `RollingPercent` di `HomeScreen.kt` memakai `FlowRow` dengan `maxLines = 1, softWrap = false`, sehingga kata "lembap" turun utuh ke baris baru pada lebar 390 dp dan tidak pernah terpotong "lemb/ap" (diverifikasi tes layout + screenshot Robolectric `02-products.png`).
  - [x] **Minor (audit Codex RewardsScreen):** tab Energi & Banding di `FeatureScreens.kt` kini membaca `state.energySection.status` dan `state.casesSection.status` (`Idle`/`Loading`/`Ready`/`Failed`) agar kegagalan muat tidak macet di "Memuat…" atau mengaku kosong, plus tombol coba ulang dan pemisah ribuan seragam (`grouped`) di semua jumlah Sinar (`FeatureScreens.kt` & `Wallet.kt`).
  - [x] **Minor (audit AccountScreens.kt):** baris "Dompet Sinar · Contoh" ditambahkan di Akun mode latihan (sebelumnya cabang `if (state.demo) "Contoh"` mati di blok `!state.demo` sehingga layar contoh Dompet Sinar tidak bisa dibuka tamu).
  - [x] **Minor (audit UX/Motion/Whitespace):** `DrawnCheck` di `DetailScreen.kt` menghormati `LocalReducedMotion`; salam pertama Nagi (`Assistant.kt`) dibatalkan bila pengguna sudah menyeret Nagi sebelum 1,4 dtk; spasi akhir di `firmware/smart_agro/DeviceConfig.example.h:17` dihapus (`git diff --check` bersih).
- Temuan tersisa (dicatat, tidak diubah karena aturan beku web / perlu keputusan):
  - Minor: 1 warning ESLint lama `react-refresh/only-export-components` di `src/components/ChartScrub.tsx:8` (dashboard web dibekukan).
  - Minor: 30 peringatan `lintDebug` Android lama (pembaruan versi dependency/KTX).
  - Konfirmasi backend Sinar (pertanyaan #1 Claude ke Codex): `my_energy_summary` (`20261206000000_owner_energy_summary.sql:49`) sudah memakai `reward_energy_carry` per akun (`account_id = owner_id`). Sisa permintaan backend opsional untuk Codex (riwayat bulanan >31 hari, statistik emisi, rencana on-chain) tetap tercatat di `docs/superpowers/specs/2026-12-06-token-energi-backend-untuk-codex.md`.

### 16. Ganti merek ke Tane

- [x] Inventaris merek lama, pengenal teknis dan sisa pekerjaan web ditulis di `docs/superpowers/specs/2026-12-06-migrasi-merek-domain-tane.md`.
- [x] Ganti teks yang dibaca orang ke **Tane** di `README.md`, `PRODUCT.md`, `SECURITY.md`, `CONTRIBUTING.md`, `android/README.md`, `firmware/README.md`, `firmware/UJI-BANGKU.md`, `docs/sensor-care-api.md`, `docs/panduan-smtp.md`, `docs/play-data-safety.md`. Pengenal teknis (`id.smartagro.app`, `smart-agro.theme`, repo GitHub, proyek Supabase, SSID `SmartAgro-xxxx`, protokol) dipertahankan; kode UI dashboard/landing web tidak disentuh dulu dan dicatat sebagai sisa.
- [x] Rencana pindah domain Cloudflare bertahap (dual-origin → cutover → redirect 301 & rollback: CSP `public/_headers`, `APP_ORIGIN`, `ALERT_APP_URL`, `GOTRUE_URI_ALLOW_LIST`, OAuth Google, App Links `assetlinks.json`/`AndroidManifest.xml`, SMTP SPF/DKIM/DMARC) ditulis di `docs/superpowers/specs/2026-12-06-migrasi-merek-domain-tane.md` (tidak dieksekusi).

### 17. Model Three.js pada landing Tane

- [ ] Verifikasi pada HP sasaran dengan mencatat frame time, draw call, jumlah segitiga, ukuran tekstur, shader yang dikompilasi saat jalan, render saat tab tidak terlihat.
- [x] Riset teknik (sumber terbuka/paper): render sesuai permintaan (frameloop on-demand), resolusi adaptif (DPR dinamis), instancing/merge geometri, LOD, KTX2/Basis + Draco/Meshopt, baking cahaya/AO, bayangan statis, prakompilasi shader, pause di luar layar.
- [x] Model di `deviceModel.ts` memakai geometri badan yang lebih ringan, `buildSeamRibbon` dan `uFrost`. Catatan awal serta batas verifikasi ada di `docs/superpowers/specs/2026-12-06-threejs-ringan.md`.

### 18. Nagi berkeliling sendiri (permintaan 12.04, tambahan)

Penilaian: bagus asal Nagi tidak pernah menutupi isi dan tidak mengagetkan. Jadi ia hanya **melihat** isi dari tab bar dan hanya **pulang** sendiri; ia tidak berjalan ke tengah layar atas kemauannya sendiri.

- [x] Ditinggal di luar tab bar lebih dari ±45 dtk tanpa disentuh: Nagi menoleh ke bawah arah tab bar dulu (`NAGI_HOME_LOOK_MS` 450 ms, `lookY` di `Mascots.kt`) lalu berjalan pulang dengan langkah lembut (`tween`, tanpa pantulan). Diseret, diketuk, atau sedang bicara/obrolan = jam diulang (`FloatingNagi.kt`, `Assistant.kt`).
- [x] Layar memberi tahu Nagi titik yang menarik (`LocalNagiInterest` + `Modifier.nagiInterest`: pot fokus & ubin pot di `HomeScreen.kt`, grafik di `ActivityScreen.kt`); saat jalan-jalan di tab bar ia berhenti di samping bawah titik terdekat dan memandanginya ke atas-samping (`interestStopFor`, mata bulat tetap bersih di bawah tepi caping).
- [x] Tidak ada titik menarik = perilaku sebelumnya (jalan acak di tab bar dan melirik).
- [x] Kurangi gerak: tidak pulang sendiri dan tidak berjalan; hanya pandangan mata yang berpindah ke target terdekat tanpa animasi (`gazeMs = 0`).
- [x] Tes: jam virtual 45 dtk pulang sendiri, ketuk ulangi jam, pemilihan target terdekat + arah pandang, dan tetap diam pada kurangi gerak (`NagiHomeTest`, `ReducedMotionTest`); tanpa pengumuman pembaca layar tambahan.

### 19. Video iklan baru Nagi & Ritsu (permintaan 7 Des 05.23)

- [x] Analisis 7 referensi motion graphic + 4 lagu (tempo, frasa, napas) + usulan konsep dan papan cerita: `design-previews/ad-video-2026-12-07/ANALISIS.md`; style frame `lookdev/styleframes.png`.
- [x] 19a: mata Nagi oval tegak 5:7 di `Mascots.kt` (Ritsu sudah oval).
- [x] Arah dari Maliq: lagu "bye" 0–65 dtk, **9:16**, 2D murni dengan cahaya realistis (tanpa 3D), Grok Bot + FOMO, R&B agak gelap, kejadian di tiap dentuman.
- [x] Analisis **frame per frame** FOMO 1, FOMO 2, Grok Bot (`ANALISIS.md` §5, `refs/frame/`): kurva gerak terukur, pola transisi, halo pita terisi, cakrawala cahaya; `film/SPEC.md` disesuaikan.
- [ ] Produksi HyperFrames 16:9 (`film/`): latar + efek + pembantu sudah; sisa cast (maskot dari path `Mascots.kt`), 7 adegan, UI asli dibangun ulang, render cabai/bawang; efek suara `openverse-sfx`; `npm run check`, snapshot momen kunci, preview Studio.
  - Hasil 7 Des ±07.15: 7 adegan + `cast` + latar jadi (16:9), `check` 0 galat; 85 cue efek suara dari 52 suara Mixkit **baru** (bukan suara video 28 Nov), palet per adegan, nada naik untuk deret (titik, chip, batang, pot); kredit `film/CREDITS.md`; pratinjau Studio http://localhost:3002. Menunggu tinjauan Maliq sebelum render.
- [x] **19c (22 Des):** iklan v3 `motion/tane-iklan-v3/` (HyperFrames 1920×1080, 47,5 dtk, 99,4 BPM): hook → sensor → fitur (siram, grafik, setahun, beruntun, Sinar) → teman (cuaca, kebun, HP+laptop) → logo. 8 aset GPT Image 2.6 dikunci latarnya (`tools/key.py`), 150 cue efek suara Freesound baru (`tools/sfx_mix.py`, kredit `sfx/credits.txt`). Menunggu tinjauan Maliq.
- [ ] **19d (22 Des):** iklan v4 `motion/tane-iklan-v4/`: semua grafik vektor + tipografi kinetik (tanpa gambar), analisis 21 video di `ANALISIS.md`. Uji 20 dtk pertama dulu.
- [ ] **19e (22 Des):** iklan v5 `motion/tane-iklan-v5/` "Perjalanan satu tetes", 35 dtk, semua gambar dan suara dari kode. Render selesai, menunggu tinjauan Maliq.
- [ ] (Opsional) Ikon `brand_icon.py` ikut bermata oval.
- [x] **19b (kritik 09.57):** rombak gerak dan isi.
  - [x] Aturan global "tidak ada yang diam" di `~/.claude/CLAUDE.md` (beku ≤ 9 frame; referensi beku 0–3%, terlama 2–17 frame).
  - [x] Lapisan hidup di semua adegan: kamera terus bergerak, maskot idle (napas, lirik, kedip lembut, gestur), elemen sekunder bertambah.
  - [x] Semua fitur unggulan Tane masuk (daftar di `film/SPEC.md`).
  - [x] Maskot masuk "fluffy" ala Grok Bot, lompatan berbusur, garis penunjuk; logo terbang ala FOMO.
  - [x] Teks terpotong di panel "Kenapa?" diperbaiki; kamera fokus (zoom/geser halus ke titik penting) di seluruh film, terutama bagian app (kritik 10.43). `T.FOCUS` di `assets/lib/tane.js` (smootherstep, tanpa pantul); HP kini masuk dengan zoom; kartu cuaca juga tak terpotong; teks/bibit bagian belajar tidak goyang; tata letak Sinar (blok, koin, kado) tidak menabrak teks.
  - [x] SFX ditata ulang (kritik 10.46): pop-up HP pendek & lembut, matahari tidak menggelegar, hujan, panel surya, dan tiap gerakan baru bersuara. Cue kenalin–akhir diselaraskan ulang ke gerak versi 09.57 (139 cue, 85 sumber Mixkit, tiap sumber hanya di satu adegan).
  - [x] Perpindahan Ritsu ke tanah (masuk dan menyelam, adegan baca) diperhalus (kritik 11.12/11.14 & 12.31): `gsap.set('#ground', { y: 560 })` hilangkan kedip detik 18, tanah naik menangkap lompatan `18,92s`, masuk pas snare `19,95s` lewat `#dive-ring` (tanpa mata ganda) + `#pop-ring` `24,42s`, SFX diselaraskan.
  - [x] Kamera dirombak (kritik 11.16): fokus terpusat pada aktor tiap ketukan dengan zoom sesuai konteks, pindah langsung antar-fokus tanpa kembali lebar, kamera mengikuti lompatan/perpindahan, detik 40–65 diberi gerak kamera dan peran maskot.
  - [x] Tata letak + kamera dirancang bersama (kritik 11.39/11.41) + polish Grok/FOMO (kursor pil `#cur`, `squint()`, benih cahaya transisi, 144 cue Mixkit) + 4 perbaikan pasca-tonton 12.54 (detik 1 gelombang titik kontinu, detik 30 mask garis `#why-path`, detik 48 koin matahari asli Tane `PhosphorPaths.Sun` bebas shadow kotak, detik 59 tempo penutup rapat): `cam-check` puncak 1.922 px/dtk (diam 0 frame), `hyperframes check` 0 error & 0 warning (Runtime/Layout/Motion/Contrast 31/31/Craft/Audio).
  - [x] Render final MP4 (`film/renders/tane-19b.mp4`, `1920×1080` H.264 30fps + AAC 48kHz stereo, `65,000s`, `309,90 MB`) setelah 5 perbaikan visual 13.35 (loading SVG subpixel, wave judul GPU ribbon, produk asli Tane di tanah dtk 27, baterai dtk 41 mulai kosong, panel monokristalin Tane dtk 40) + ukur frame beku: `thr<0,05` **0,21%** (`4/1949`, terlama **2 frame**), `thr<0,15` **1,28%** (`25/1949`, terlama **2 frame**; target ≤ 9 frame, < 3%).

### 20. Skill universal UI halus + kurasi referensi (permintaan 12 Des)

- [x] Jelajahi 32 situs dengan browser (tangkapan + teks), nilai guna untuk Tane & global, catat lisensi (gratis/berbayar/sumber terbuka).
- [x] Riset Liquid Glass: SwiftUI iOS 26 (`glassEffect`), Android Compose, web (CSS/SVG); jalan mundur untuk iOS 16+, API Android lama, Safari/Firefox.
- [x] Pelajari gerak dari video pratinjau situs berbayar (konsep saja, tanpa menyalin kode/aset).
- [x] Tulis skill universal (nama, SKILL.md + referensi per platform), pasang di `~/.claude/skills`, `~/.codex/skills`, `~/.agents/skills`, `~/.gemini/antigravity/skills` dari satu folder kanonik.
- [x] Uji skill: validasi format lulus, 6/6 tes `motion_audit.py`, review Tane (web tween tanpa pantul, Android & iOS 0 pegas memantul, reset reduced-motion benar). Penerapan lanjut di bagian 21.

Hasil: skill `calm-fluid-ui` di `C:\Users\malik\Documents\Codex\2026-10-19\in\work\claude-skills\skills\calm-fluid-ui\` (junction di `~/.claude/skills`, `~/.agents/skills` untuk Codex, `~/.gemini/antigravity/skills`).

### 21. Mobile: Liquid Glass penuh + island (12 Des)

Selesai. Rincian ada di Git dan [laporan mobile 12 Des](../../2026-12-12-mobile-tane.md). Sisa yang belum dikerjakan ada di tabel di bawah bagian 22.

- [x] 21a. Riset 21st.dev dan Liquid Glass UI. Hasilnya jadi skill `calm-fluid-ui` (20, 29a) dan analisis gerak (29k1).
- [x] 21b. Kaca berlensa Android (Kyant Backdrop 1.0.6) di tab bar dan tombol `+`. Bar atas, sheet dan kaca yang terlihat saat diam pindah ke 29k7.
- [x] 21c. Island Android di lubang kamera, dengan sakelar Akun › Tampilan › "Kabar di sekitar kamera". Ditulis ulang di 28 dan 29b.
- [x] 21d. Kaca iOS (`LiquidGlass.swift`, dock tab). Kompilasi Xcode pindah ke 29h.
- [x] 21e. Verifikasi Android: unit, lint, build, tangkapan Robolectric. Rekaman `motion_audit.py` pindah ke 29g.
- [x] 21g. Kontrol Liquid Glass native: sakelar, segmen, tab bar, tombol mengembang, tetes hapus di kolom isian (`ClearDroplet`), tombol mengambang Detail berlensa.

### 22. Lanjutkan pekerjaan Codex + perbaiki bug (12 Des)

Selesai. Sisa ada di tabel di bawah.

- [x] 22a. Inventaris perubahan Codex (sesi `01a268b9`, berhenti 14.07 WIB).
- [x] 22b. Pemeriksaan wajib web dan Android.
- [x] 22c. Perbaikan: galat VS Code akibat TypeScript 6 (`baseUrl` dihapus, `src/assets.d.ts`) dan island yang tak bisa diketuk di area status bar.
- [x] 22d. Tur emulator API 35 terang dan gelap, teks 200 %, gerak dikurangi. [Bukti](../../2026-12-12-mobile-tane.md).
- [x] 22e. Emulator iOS di Windows. Digantikan 29i (analisis) dan 29j (WSM).
- [x] 22f. Turnstile Android: cookie pihak ketiga, aturan navigasi, mode `interaction-only`, coba lagi setelah 20 dtk (29f).

### 21–22 · Belum dikerjakan

Bagian ini sering terlewat. Setiap baris adalah satu pekerjaan. Kerjakan saat kolom "Mulai bila" terpenuhi, lalu hapus barisnya.

| Pekerjaan | Kenapa belum | Mulai bila | Lanjut di |
| --- | --- | --- | --- |
| Turnstile iOS: mode `interaction-only` seperti Android. Lembar iOS masih menampilkan widget. | Belum ada Xcode untuk mencoba. | Ada build Xcode (CI macOS atau WSM). | 29h |
| Live Update Android 16, padanan Live Activity iOS. | Kebijakan Google hanya mengizinkannya untuk aktivitas yang dimulai pengguna dan sedang berjalan. | Maliq memutuskan dipakai atau tidak. | Menunggu keputusan |
| Tulis ulang tes browser lama untuk navigasi Hari ini/Aktivitas/Akun: `nav`, `ui`, `route-transition`, `plant-scene`, `dashboard`, `live-mode`, `overview`, `garden-sync`. | Tes masih menguji Ruang tanam yang sudah dihapus. | Web dibuka lagi. | Setelah 29 |
| Turunkan Liquid Glass dan island ke web. | Maliq 13 Des 09.10: web ditunda, fokus aplikasi. | Web dibuka lagi. | Setelah 29 |

### 23. Login mode gelap: malam sungguhan (permintaan 12 Des ±19.05)

- [x] Ganti kesan gerhana di Welcome/login mode gelap dengan suasana malam (langit, cahaya, warna berbeda), tetap halus dan ringan; terang tidak berubah.
  - Penyebab gerhana: bulan digambar sebagai cakram lalu *ditutup* cakram warna kanvas, sehingga cakram gelap menutupi pendarnya (Android) atau tidak cocok dengan gradien langit (iOS); siang hari di mode gelap malah menampilkan matahari di langit gelap.
  - `WelcomeGarden.kt`: mode gelap selalu malam; langit biru malam dari token (`canvas` + `water`), bulan sabit sungguhan (Path selisih, di-cache), cahaya bulan, 18 bintang (sepertiga "bernapas" 15 dtk, tanpa kedip), 5 kunang-kunang hangat melayang pelan (putaran 30 dtk), awan dan bukit bersinar bulan. Tanpa alokasi baru per frame. Kurangi gerak: semuanya diam. Gerak latar ini tidak diberi suara (ambien, bukan aksi).
  - iOS `WelcomeGardenView.swift`: mode gelap selalu malam, langit biru malam, sabit dipotong dengan `clip(.inverse)`, cahaya bulan, bintang tambahan (statis, seperti sebelumnya). Belum dikompilasi.

### 24. Audit sinkronisasi lintas perangkat + kelengkapan fitur (permintaan 12 Des ±19.50)

Didahulukan dari 25 karena menyangkut kebenaran data (aturan: bug dulu, baru UI).

- [x] 24a. Sesi bersamaan: aman. Tiap perangkat punya sesi Supabase sendiri (token refresh sendiri); keluar di web (`productAccountClient.ts`), Android (`AgroApi`/`AccountWorkflows`) dan iOS (`TaneBackend.signOut(scope: .local)`) memakai `scope=local`, jadi hanya perangkat itu yang keluar. "Keluarkan perangkat lain" (`scope=others`) ada di web dan Android.
- [x] 24b. Siram/catat: tersimpan di server lewat permintaan idempoten (`withIdempotentRequest`/`request_id`, draf luring dengan urungkan 5 dtk), jadi kirim ulang tidak menggandakan. **Celah ditemukan & ditambal 12 Des:** perangkat lain baru melihatnya setelah tombol Segarkan, karena tidak ada realtime dan tidak ada muat ulang saat aplikasi dibuka lagi. Sekarang Android (`MainActivity.onStart` → `refreshOnReturn`, tes `returningToTaneRereadsTheSharedAccountAtMostEveryHalfMinute`) dan iOS (`scenePhase == .active` → `refreshOnReturn`) membaca ulang server saat kembali, paling sering tiap 30 dtk. Web (area Codex) belum: perlu `visibilitychange` yang sama. Realtime (langsung tanpa membuka ulang) ditandai `ponytail:`.
- [x] 24c. Sinar: poin tidak diklaim dari HP, melainkan dikreditkan server dari jendela energi terverifikasi; indeks unik `reward_event_one_window` dan `uq_ledger_reward_event` menjamin satu jendela = satu kredit. Penukaran (`reserve_my_reward`) mengunci baris akun `FOR UPDATE`, memakai kunci idempoten `request_id`, dan memeriksa saldo, sehingga dua perangkat yang menukar bersamaan tidak bisa memakai saldo yang sama dua kali. Saldo ikut tersinkron lewat muat ulang saat kembali (24b).
- [ ] 24d. Paritas Android–iOS: fitur inti sudah ada di kedua kode (Hari ini, Detail, Aktivitas, Akun, 2FA, transfer, pemulihan, Sinar + halving, Turnstile, hapus akun, Nagi & Ritsu), tetapi iOS **belum pernah dikompilasi**. Celah nyata: iOS tanpa masuk dengan Google (Android punya; bila ditambah, App Store mewajibkan Sign in with Apple juga = keputusan Maliq), ekspor CSV dan QR lebih sedikit di iOS, island Android (Live Update Android 16) menunggu keputusan. Sisa: tinjauan fitur terhadap target Miro.

### 25. Statistik mobile dirombak (permintaan 12 Des ±19.50)

- Inventaris Android 12 Des: grafik garis telusur `PotChart.kt` (Detail), gelombang 3D `Landscape3D` (`Charts.kt`), juga `ZoneRings`, `ZoneDonut`, `RhythmHeatmap`, `DayBars` (`HomeScreen.kt`), `MoistureRing`.
- [x] 25a. Riset (browser MCP, 12 Des): kategori Chart 21st.dev urut *Most bookmarked*: #1 Contribution Skyline (grid ↔ kota 3D), lalu Glassy Dashboard, Peak Chart, Donut; Newest minggu 7–13 Des: grafik berperingkat rendah (#16 bar arsir, #34 heatmap). Dribbble "mobile app chart statistics" (Popular): teratas kartu riwayat heatmap + area (71 suka/12,1 rb lihat), batang bertumpuk, garis. Pola Apple Health (kapsul rentang min–maks) dari referensi lama. Pilihan:
  - Gelombang 3D + heatmap → satu kartu **Ritme tujuh hari** `RhythmCity`: datar (heatmap) ↔ timbul (kota balok 7×24, tinggi = rata-rata jam itu), konsep dari Contribution Skyline, bukan menyalin kode.
  - Grafik garis `SensorTrace` (kartu Aktivitas + lembar grafik) → **kapsul rentang** per slot (setengah jam / 4 jam), hijau di dalam acuan, tinta kering/basah di luar; celah = alat tidak mengirim.
- [x] 25b. Android. Grafik kapsul dan Ritme tujuh hari di emulator API 35. Sakelar Datar/Timbul, putar, ketuk setelah berputar, label sumbu adaptif, pembacaan per jam dan teks 200%. [Hasil dan gambar](../../2026-12-12-mobile-tane.md).
- [x] 25c. iOS. Kartu kapsul, ritme Canvas, pemilih hari dan proyeksi sentuhan di sumber. Empat XCTest logika di Swift Linux lulus.
- [ ] 25d. Jalankan build Xcode, XCTest lengkap, VoiceOver dan uji visual iPhone untuk menutup paritas grafik.

### 26. Sematkan tanaman lain (permintaan 12 Des ±21.40)

- Island Android otomatis memakai pot paling butuh perhatian sampai pemilik memilih sematan. iOS memakai “Pantauan pot” untuk memilih pot Aktivitas Langsung/Dynamic Island lewat `PlantMonitorControl`.
- Ruling: "dipin" = memilih pot mana pun untuk island, paritas dengan iOS; satu sematan (island hanya muat satu), "Otomatis" tetap bawaan, sematan lepas sendiri bila pot dihapus.
- [x] 26a. Android. Sakelar Detail memakai ToggleCell dengan suara dan haptik sistem Tane. Satu sematan per akun dan backend di perangkat. Ganti, lepas dan buka ulang diuji di emulator. Efek fisik perlu HP.
- [ ] 26b. iOS: sudah ada (cek setelah kompilasi CI).

### 27. Analisis menyeluruh fitur & tampilan (permintaan 12 Des ±21.40)

- [x] [Perbandingan, tinjauan layar dan prioritas](../../2026-12-12-mobile-tane.md) mencakup Planta, Netatmo dan PictureThis. Bukti mencakup emulator Android serta pemeriksaan sumber. Uji perangkat iOS tetap terbuka di 25d dan 26b.

### 28. Notch Island dan dokumentasi (13 Desember)

- [x] 28a. Audit notifikasi dan kepadatan teks. Bedakan batas sistem Android, iOS, sesi pantauan dan notifikasi biasa.
- [x] 28b. Saring referensi, prioritaskan Liquid Glass UI Onemorethink dan buat studi interaksi yang bisa dicoba terpisah.
- [x] 28c. Perbarui gambar README dan dokumentasi mobile serta web dengan tampilan aplikasi yang berjalan.
- [x] 28d. [Video](../../previews/notch-island.mp4), [HTML interaktif](../../previews/notch-island.html), dan [checkpoint lintas agen](../../2026-12-13-notch-island.md). Kapsul BeUI, komposisi dan gerak Onemorethink Toast sesuai arahan Maliq.
- [ ] Sesudah tinjauan, terapkan di aplikasi secara bertahap dan ukur target 60 fps di perangkat nyata. Bedakan notifikasi sistem, Live Activity dan kabar dalam Tane. → dilanjutkan di 29b.

### 29. Liquid Glass sebagai kiblat + pemeriksaan menyeluruh (13 Desember, Claude)

Urutan kerja tetap: riset dan skill dulu (tidak bentrok dengan Codex yang sedang di Android), lalu Android, lalu audit.

- [x] 29a. Skill `calm-fluid-ui` diubah: Liquid Glass UI Onemorethink jadi kiblat gerak (satu kata kerja per komponen: press, travel, stretch, arrive, part, rise …), referensi tambahan dari 8 situs Maliq + 21st.dev + Dribbble dicatat di `references/sources.md`. Pegas Tane tetap pelan (ζ ≈ 0,8); pegas ζ 0,6 hanya untuk kedatangan kabar seperti demo yang sudah disetujui.
- [x] 29b. Notch Island Android = demo: satu kabar → kapsul hitam melebar berisi maskot; banyak kabar → kapsul tetap kecil, kartu kaca bertumpuk (tepi 10 px, skala −5 %) masuk berurutan dengan pegas Toast; kapsul "menarik" (tekan .955/.93 → 1,012) + riak keluar; maskot bereaksi; ketuk tumpukan → daftar "Kabar" dengan Ringkas/Bersihkan; geser kartu ke samping untuk menutup (teks memudar, kaca membesar sedikit, ±1/7 dtk); suara tiap gerak baru.
- [x] 29c. Teks demo → Android (kapsul, kartu, label aksesibilitas).
- [x] 29d. Audit jumlah kata dan istilah teknis di layar utama Android (Hari ini, Detail, Aktivitas, Akun, daftar).
- [ ] 29e. Bug mayor dan minor: Android, web, backend; perbaiki dan uji.
  - Diperbaiki: island membuka tumpukan sendiri setelah Urungkan siram (`wateringHeld()` membaca semua pot; Android + iOS + tes).
  - Island tanpa tirai: ketukan selesai di luar island menutupnya lewat pengamat di akar shell (`MainActivity` → `ShellIsland(taps)`), tidak lagi dengan lapisan saudara. iOS sudah sama (`TapGesture` di shell). Tes `aTouchBesideTheOpenIslandFoldsItAndStillReachesTheScreen` (penyebab gagal sebelumnya: baris tes berada di balik tab bar).
- [ ] 29f. Simulasi pengguna awam: pintu masuk, daftar akun, perkenalan, tambah pot, siram, statistik, akun. Catat temuan dan perbaiki yang kecil.
  - Codex (08.58–10.12): pemeriksaan keamanan bisa dicoba lagi setelah 20 dtk (Android + iOS), catatan siram latihan bertahan antarpot, Hari ini/Detail/Island menunggu bacaan berikutnya. Android 223/223.
  - Claude (±10.30): tinjauan lulus, warna baris "Siram dicatat" diperbaiki, checkpoint ditulis ulang karena sesi Codex terputus. [Rincian](../../2026-12-13-29f-codex.md).
  - Sisa: daftar akun langkah demi langkah dengan akun uji, tambah pot, statistik.
- [x] 29i. Analisis WSM dan xtool: apakah bisa membangun, memasang dan melihat aplikasi iOS dari Windows tanpa Mac; rekomendasi untuk folder `ios/`. Hasil: [docs/2026-12-13-ios-dari-windows.md](../../2026-12-13-ios-dari-windows.md); menunggu keputusan Maliq (iPhone, izin push CI, WSM).
- [ ] 29k. Komponen Liquid Glass UI + referensi untuk Tane: petakan komponen yang bisa dipakai (web langsung bila cocok; Android/iOS ditiru perilaku geraknya), tunjukkan tautan gerak ke Maliq sebelum penerapan, lalu terapkan bertahap mulai dari temuan 29f. Keempat usulan disetujui Maliq 13 Des ±10.50.
  - [x] 29k1. Analisis interaktif situs (Action button dan Toast): sumber `glass-gather.ts`, `glass-sweep.ts`, `glass-wave-model.ts` + 573 frame rekaman. Hasil di [analisis gerak](../../2026-12-13-liquid-glass-gerak.md).
  - [x] 29k2 (13 Des). Island tiba seperti Toast: layar di bawah island ikut tertarik ke arah island dan kabur melingkar (360 ms), lepas (220 ms), lalu satu riak menjalar di layar (1,1 dtk) dengan garis warna tipis. Android 13+ shader AGSL; versi lama memakai cincin garis yang sekarang. **Hasil:** `PageRipple.kt` (AGSL, port `glass-gather.ts`) di lapisan isi shell (tab bar kaca ikut), suara `Ripple` 118 ms; iOS `PageRipple.swift` + `.metal` (iOS 17+, build CI cabang rilis lulus). Rekaman API 35 terang/gelap: 0 kedip, 0 kilat; pembanding gfxinfo pindah tab sama lambatnya (median 48 ms), jadi kelancaran diukur di HP fisik.
  - [x] 29k3. Momen sekali jadi sesudah "Deploying" (sweep): saat siram dicatat, layar condong ke tombol selama menyimpan, tombol mengembang sekali, label masuk huruf demi huruf, lalu satu gelombang cincin hijau keluar dari tombol. Satu momen per aplikasi, tidak berulang. **Selesai 13 Des (Android):** `PageRipple.sweep` dari titik ketukan terakhir (Hari ini "Sudah disiram" dan Detail Simpan), suara `Watered`, kartu Detail mengembang 2 % dan "Siram dicatat" masuk per huruf; kartu hijau → putih memudar dan menyusut halus. Shader dipanaskan saat layar tenang, waktu maju per bingkai (maks 34 ms) agar macet menjeda, bukan melompat. Rekaman terang, gelap, Detail: `motion_audit` calm, 0 kedip, 0 pantulan; kurangi gerak tanpa sapuan. Emulator hanya ±10–15 fps saat efek ini, jadi kelancaran wajib diukur di HP fisik. iOS: sapuan di `TaneTabShell` dan kartu konfirmasi Detail dari 29k9 sudah masuk build CI. Uji visual masih terbuka.
  - [x] 29k4. Aktivitas: pemilih pot dan filter sensor memakai select "stretch", bukan `DropdownMenu` Material. **Android · Codex 13 Des.** Pemilih dan filter mengikuti tombol, bisa digulir dan ditutup sebelum gerak selesai.
  - [x] 29k5. Kartu fokus Hari ini: air di belakang tanaman setinggi kelembapan; "Sudah disiram" → tetes jatuh, air naik pelan, satu riak, suara baru. **Android · Codex 13 Des.** Satu tetes dan riak mengikuti status siram, memakai suara Watered dari 29k3.
  - [x] 29k6. Menu tombol "+" tumbuh dari tombol ("grow"), panel cuaca membuka dari pemicunya ("unfold"). **Android · Codex 13 Des.** Menu tambah di luar latihan dan panel cuaca memakai titik asal dan gerak berbeda.
  - [x] 29k7. Kaca terlihat saat diam: tab bar, segmented, switch, pemilih tema dengan "tick" di bawah tudung kaca. **Android · Codex 13 Des.** Termasuk angka kelembapan dan Sinar, gradasi kapsul dan ritme 32 ms per diagonal.
  - [x] 29k8. Referensi di luar Liquid Glass UI yang mekanismenya bisa diambil; tautan ditunjukkan ke Maliq sebelum diterapkan. **Disetujui 13 Des ±11.50**: penempatan dan ciri Tane (gerak = air atau tumbuh) di `docs/2026-12-13-liquid-glass-gerak.md` › Referensi; dikerjakan di 29k3–29k7.
  - [ ] 29k9. iOS 1:1 untuk 29k2–29k7; uji, rekaman `motion_audit.py`. **Codex 13 Des** — pemilih, tambah, cuaca, air, konfirmasi siram, angka dan grafik ditulis. Parse Swift dan 33 XCTest logika Linux lulus. [Xcode CI](https://github.com/Maliq-dlt/Smart-Argo/actions/runs/49078377036) lulus pada `cc6aa5f` untuk aplikasi, widget dan 54 XCTest simulator. Sumber iOS sama di [rilis v0.2.5](../../2026-12-13-29k-codex.md#rilis-mobile). Uji visual SwiftUI, widget, efek Metal, VoiceOver dan rekaman iOS masih terbuka.
- [x] 29l Android · Codex 13 Des. [Kapsul 108 × 26 dp dan area ketuk 108 × 48 dp](../../2026-12-13-notch-island.md#29l-ketukan-notch-island-android) di bawah area sistem. Ikon, angka dan pusat dapat ditekan di API 35. APK lokal 0.2.6, 239/239 tes, 0 galat lint.
- [ ] 29l iOS · Codex 13 Des. Kapsul internal 108 × 28 pt dan sasaran 108 × 44 pt di area aman SwiftUI. 34 XCTest logika Linux lulus. Claude atau AI berikutnya memeriksa build Xcode, visual dan interaksi kedua sisi pada iPhone.
- [x] 29m Android · Claude 13 Des. [Kapsul 120 × 30 dp dan leher ke kamera tengah](../../2026-12-13-notch-island.md#29m-island-mengikuti-kamera-android) dari `DisplayCutout`. Sisa: HP fisik berkamera tengah, iOS tidak perlu (Dynamic Island sistem).
- [x] 29n Android · Claude 13 Des. Riak, tarikan kapsul dan suara riak hanya saat kabar masuk sendiri; ketukan membuka dengan halus saja. Pemicu demo: mode latihan menerima bacaan baru tiap 10 dtk (= ½ jam kebun); hanya pot yang memang mengering di skenarionya (Cabai teras, Bawang rak, Kering terkonfirmasi) terus mengering, sehingga Cabai teras minta air ±20–30 dtk setelah masuk latihan dan island menerima kabar. Pot berhenti mengering di 20 %; setelah disiram, mengering lagi (`practiceDrying`, `startPracticeReadings`). Emulator API 35: kabar masuk ±17 dtk setelah latihan dibuka dengan riak ([gambar](../../images/island-29n-arrive.jpg)); ketukan membuka tanpa riak ([gambar](../../images/island-29n-tap.jpg)). iOS belum disamakan.
- [x] 30 Dompet Sinar Android · Claude 13 Des. Gaya dompet kripto: token, saldo bergulir, perubahan 7/30 hari, grafik saldo (bisa digeser, berubah bentuk halus saat rentang diganti), baris panel hari ini, tombol bulat Tukar/Riwayat/Energi/Banding (menggantikan tab), riwayat per tanggal, bilah era halving. Saat Sinar masuk, titik cahaya mengalir dari panel ke saldo + suara `Shine`. Mode latihan tidak lagi diblokir dari tangkapan layar (akun asli tetap). [Gambar](../../images/wallet-30-hero.png). Sisa: iOS, web, uji HP fisik.
- [ ] 29j. (Ditunda ke akhir, Maliq 13 Des 09.30) Coba WSM di laptop ini: pasang, siapkan macOS + Xcode, bangun `ios/` dan buka Simulator. Ukur beban dan kelancaran; bila tak layak, copot bersih.
- [ ] 29h. Paritas 1:1 Android → iOS: Notch Island (kapsul, tumpukan, daftar, geser, teks) dan perubahan 29b–29f ditiru di SwiftUI. Uji logika di Linux dan build Xcode CI macOS lulus di cabang rilis. Bandingkan tampilan serta interaksi dengan Android.
- [ ] 29g. Verifikasi (unit, lint, build, tur emulator terang/gelap, teks 200 %, kurangi gerak, rekaman `motion_audit.py`), HANDOFF, Obsidian. **Codex 13 Des** — [hasil Android dan bukti lokal](../../2026-12-13-29k-codex.md). 230/230 lulus, lint 0 galat, build debug dan benchmark, tur API 30/35 serta audit menu dan siram. Masih perlu ukur HP fisik karena emulator tersendat.

## Aturan kehalusan (matematikanya)

- Anggaran per frame: 16,7 ms di 60 Hz, 8,3 ms di 120 Hz. Thread UI dan GPU harus selesai di bawahnya.
- Nilai animasi dibaca di fase gambar (lambda `drawBehind`/`graphicsLayer`), jadi tidak ada recomposition per frame.
- Tidak ada alokasi di dalam lambda gambar: Path, Paint, dan shader dibuat sekali dan dipakai ulang; hanya uniform yang berubah.
- Gambar tanaman di-decode sekali sesuai ukuran tampil. Saat diam, lapisan lama dipakai ulang, sehingga scroll hanya menggeser lapisan.
- Pegas teredam kritis (damping 1): `x(t) = (x0 + (v0 + ω x0) t) e^(−ω t)` tidak pernah melewati titik diam, jadi tidak memantul.
- Gerak sekunder: daun mengikuti batang dengan filter orde satu, `y += (x − y)·(1 − e^(−dt/τ))`, τ ≈ 90 ms.

## Verifikasi (berlaku untuk semua bagian)

- Tes unit: pembagian waktu per zona, binning heatmap, generator minggu latihan, jawaban `LocalAssistant`, ketuk satu/dua kali, pemetaan tahap → gambar.
- `testDebugUnitTest`, `lintDebug`, `assembleDebug`, `assembleBenchmark`.
- Tur emulator API 35 dan 30: 412/360 dp, terang/gelap, teks 200%, kurangi gerak.
- `framestats.sh` di emulator sebagai pembanding relatif; angka pasti menunggu HP fisik.

## 31 · Dashboard web (laptop)

Keadaan 13 Des: web masih tata letak ponsel yang dilebarkan ([gambar](../../images/web-31-sebelum.png)): kapsul tab di atas, kartu bertumpuk, deret chip pot, ruang kiri-kanan kosong, tanpa papan ketik.

Referensi terpilih (konsep saja, bukan teks/warna/aset):
- Dribbble · AgroControl (Phenomenon, 723 suka, 198 rb tayang): peta lahan dengan pin → **31a Denah kebun**.
- Dribbble · Aerix IoT (Halo Lab, 323 suka, 59 rb tayang): perangkat jadi pusat, bacaan mengelilingi → **31b Panggung pot**.
- 21st.dev · Contribution Skyline (paling banyak disimpan di "dashboard"): kalender rawat yang berubah jadi isometrik → **31c Setahun merawat**.
- 21st.dev · Kokonut Action Search Bar (teratas di "command palette") → **31d Ctrl+K**.
- 21st.dev · Peak Chart (Louis Studios): garis tergambar, titik mendarat di bacaan terbaru, angka bergulir → **31e grafik sensor**.
- Gerak: Liquid Glass UI web (grow dari pemicu, tutup = buka terbalik, keluar larut 140 ms).

Prinsip (Maliq 13 Des): satu keluarga. Sama: token warna, Fraunces/General Sans, Nagi & Ritsu, render tanaman, kata-kata, kata kerja gerak dan suara. Beda: susunan untuk layar lebar, papan ketik, hover. Fitur setara di dua platform.

| Fitur | Android | Web laptop |
| --- | --- | --- |
| Hari ini | kartu fokus + daftar pot bergulir | Panggung pot di tengah + daftar pot di rel kiri |
| Denah kebun (data tempat → zona → slot yang sudah ada) | tampilan ringkas di Kebun (menyusul, 31g) | halaman utama kedua, klik pot → panel rincian |
| Rincian pot | layar penuh | panel kanan yang tumbuh dari pot |
| Aktivitas | Ritme 7 hari, grafik telusur | sama + kalender siram setahun (Android menyusul sebagai versi datar, 31g) |
| Dompet Sinar | bagian 30 | sama, grafik dan riwayat berdampingan |
| Kabar | Notch Island | kapsul kabar di atas isi, perilaku sama (riak hanya saat kabar masuk) |
| Cari & pintasan | — (sentuh) | Ctrl+K, J/K, W — hanya jalan pintas ke tindakan yang ada di Android |

Sub-bagian:
- [x] 31g (Claude 13 Des) Android "Setahun merawat" di Aktivitas (`YearCare.kt`, hitungan & contoh latihan sama dengan `src/lib/yearCare.ts`, datar saja; kolom tiba kiri→kanan 600 ms, ketuk kotak = tanggal + jumlah siram). [Terang/gelap emulator](../../images/android-31g-setahun.png). Android 235/235, lint 0 galat. Denah ringkas Android belum (web juga belum punya Denah kebun) → tetap gap.
- [x] 31f (Claude 13 Des) verifikasi web: 15 rekaman Chrome (1440, 1280 gelap, 768, 390, 320, kurangi gerak) diaudit `motion_audit.py`: 0 pantulan, 0 kedip, kilatan ≤ 1/dtk, semua "calm"; sisa: beberapa bingkai berulang tunggal saat halaman pertama dimuat (perekaman tanpa GPU).
- [x] 32 Cek akhir (Maliq 13 Des sore): kehalusan gerak web direkam + motion_audit, sapuan bug mayor/minor web & Android, lalu push semua perubahan ke GitHub.
- [x] 31a (bagian rel, Claude 13 Des) Mulai 70rem kapsul kaca menjadi rel kiri: Tane, Hari ini/Aktivitas/Dompet/Akun (lensa turun), Tambah pot, daftar "Pot saya" dengan titik status + % (klik → rincian, pot terbuka tersorot). Duplikat di laptop disembunyikan (`tane-phone-only`). Di bawah 70rem tetap 3 tab. [Terang](../../images/web-31a-rel-terang.png) · [gelap](../../images/web-31a-rel-gelap.png). Web 366/366, lint 0 galat, build OK, `tane-motion-browser` lulus (360–1280). Panel rincian di kanan menyusul bersama 31b.
- [ ] 31a Rangka laptop: rel kiri (Kebun, Aktivitas, Dompet, Akun + daftar pot dengan titik status), isi tengah, panel periksa kanan yang tumbuh dari pot yang diklik.
- [x] 31b (Claude 13 Des) Panggung pot laptop: panggung langit lebih besar, tanaman di tengah, bacaan Suhu/pH/Baterai/Sensor melayang di kiri-kanan sebagai chip kaca bergaris ke tanaman (klik → grafik/diagnostik, sama dengan daftar Kondisi yang di laptop disembunyikan). Kolom kanan = pemeriksa (Sorotan, Kelembapan, Riwayat, Umur). Tombol "Hari ini" pindah ke rel. [Terang 1440](../../images/web-31b-panggung-terang.png) · [gelap 1280](../../images/web-31b-panggung-gelap.png). Web 366/366, lint 0 galat, build OK, nav browser lulus. Paritas Android: tidak perlu (Android sudah punya daftar Kondisi dengan isi sama).
- [ ] 31b-lanjut Panggung pot: render tanaman di tengah, kelembapan/suhu/pH/baterai mengelilingi; tindakan utama di bawah.
- [x] 31c (Claude 13 Des) Aktivitas › "Setahun merawat": kalender siram 53 minggu (`YearCare.tsx`, hitung di `lib/yearCare.ts`), Datar ↔ Timbul berubah bentuk 400 ms ease-in-out di kanvas (tanpa kedip; kurangi gerak = langsung), suara glide naik/turun (`lib/uiSound.ts`, suara UI web pertama). Arahkan kursor = tanggal + jumlah siram. Pot latihan tanpa catatan siram menampilkan "Contoh setahun latihan" (musim kemarau lebih sering), diganti catatan asli. [Datar](../../images/web-31c-setahun-datar.png) · [timbul](../../images/web-31c-setahun-timbul.png). Web 368/368, lint 0 galat, build OK, nav browser lulus. Belum: seret untuk memutar (ponytail, tambah bila diminta), rekaman motion_audit (ffmpeg Playwright belum terpasang).
- [x] 31d (Claude 13 Des) Ctrl+K (⌘K) membuka palet kaca (`CommandPalette.tsx`, saring di `lib/commands.ts`, tanpa peduli huruf besar/aksen): pot dengan keadaannya, halaman 1–4, tindakan Catat siram/Pot berikutnya/sebelumnya/Tambah pot. Pintasan satu tombol di semua lebar (mati saat mengetik atau dialog terbuka): J/K pot berikut/sebelum, W catat siram (pot terbuka, atau yang paling perlu air), 1–4 halaman. Rel laptop punya tombol "Cari Ctrl K". [Palet](../../images/web-31d-palet.png). Web 369/369, build OK, `tane-motion-browser` lulus dengan langkah palet/J/K/W/2 di 5 konfigurasi. Paritas Android: tidak berlaku (papan ketik), padanannya pencarian & island.
- [x] 31e (Claude 13 Des) Dompet web = Android 30 (`WalletHero.tsx`, `lib/walletHistory.ts` sama dengan `balanceHistory`/`sampleLedger`/`resample`): token, saldo besar + perubahan 7/30 hari, grafik saldo bisa dibaca kursor dan berubah bentuk 400 ms saat rentang diganti, panel hari ini, tombol bulat Tukar/Riwayat/Energi/Banding (Banding hanya akun), riwayat per tanggal. Latihan: titik cahaya terbang dari panel ke saldo, saldo naik saat titik pertama mendarat + suara glide. Laptop: hero kiri (lengket), bagian kanan. Grafik sensor Aktivitas tiba gaya puncak (garis tergambar 700 ms, area menyusul, titik mendarat di bacaan terbaru; diam = langsung). [Terang](../../images/web-31e-dompet-terang.png) · [30 hari + Energi](../../images/web-31e-dompet-energi.png) · [gelap/HP](../../images/web-31e-dompet-gelap-hp.png). Web 371/371, build OK, nav browser lulus, 0 galat halaman. Belum: rekaman motion_audit (ffmpeg Playwright), iOS.
- [ ] 31f Verifikasi 1440/1280/1024 (+768/390 tetap tata letak ponsel), terang/gelap, kurangi gerak, rekaman `motion_audit`.

## 34 · Landing kembali, island pas kamera, dashboard web tenang (14 Des siang)

- [x] 34a Landing dikembalikan ke versi sebelum c95d921 (berkas landing, tirai, perangkat 3D, footer, tes landing). Perubahan dashboard/tema dari commit itu tetap.
- [ ] 34b Island Android: ukuran dari lensa kamera (`cutoutPath`), kapsul lebih tebal, pengaturan ukuran di Akun › Tampilan; gerak sambutan hanya saat kabar masuk (bukan saat ketuk, ganti kartu, atau hapus); tanpa getar saat ketuk/hapus.
- [x] 34c Dashboard web: kartu fokus hanya dibuka lewat "Rincian"; Dompet hanya menerbangkan Sinar baru sejak kunjungan terakhir. "Data kosong" (14 Des malam): terjadi saat masuk dengan akun; cloud punya 0 perangkat/unit/bacaan, jadi datanya memang belum ada. Hari ini kini menjelaskan "Belum ada sensor yang mengirim data" + Hubungkan perangkat, dan tidak lagi berkata "Semua aman" untuk pot tanpa bacaan. Data nyata menunggu unit demo `SA-POT-DEMO-0001`/ESP32.

## 35 · Paritas rasa web ↔ Android, tanpa kedip (rencana, 14 Des sore)

Prinsip tetap "satu keluarga" (bagian 31): rasa sama, susunan boleh beda, tidak 1:1. Kedip dilarang di mana pun (Maliq 14 Des): setiap bingkai harus campuran keadaan lama dan baru. Kiblat gerak: Liquid Glass UI + skill `calm-fluid-ui`.

Urutan kerja (satu sub-bagian selesai = kode + tes + rekaman `motion_audit` 0 kedip di 1440/390, terang/gelap, kurangi gerak):

- [x] 35a (sebagian) Penyebab utama: layar dan pot diganti potongan keras (tanpa transisi), menu pilihan muncul tanpa gerak, komponen "Rolling" tidak bergulir. Audit, tanpa menyunting: rekam Hari ini → pot, pot → pot (J/K, rel, kartu), Siram → angka berubah, Aktivitas ganti tanaman, ganti tab. Catat tiap kedip/lompatan `berkas:baris — penyebab` (kandidat: remount karena `key`, `AnimatePresence mode="wait"`, kelas `tane-arrive` diputar ulang, gambar tanaman dimuat ulang).
- [x] 35b (14 Des) `useRolling`/`Rolling` di `TaneCharts.tsx`: kelembapan besar, Sinar, KPI ringkasan, % di rel, suhu dan pH (Hari ini + Rincian pot). Angka bergulir: semua angka yang berubah (kelembapan, KPI ringkasan, Sinar, % di rel, nilai grafik) memakai satu komponen gulir (sama dengan `RollingPercent`/Android `rollingNumber`): 400 ms ease-in-out, digit naik/turun 4 px + pudar, tanpa blur, tanpa pantulan; kurangi gerak = pudar 150 ms.
- [x] 35c (14 Des) `crossFade` (`lib/appearance.ts`, View Transitions): ganti halaman dan ganti pot memudar 240 ms + naik 8 px, rel tetap; ketukan beruntun langsung diterapkan; tab menyala saat diketuk. Belum: render tanaman tetap dimuat ulang. Pindah tanaman dan menu → pot tanpa kedip: konten lama dan baru bersilang (ease-out 220–300 ms, geser ≤ 8 px), render tanaman tidak dibongkar-pasang (pertahankan kanvas, ganti spesies dengan pudar silang), panel rincian tumbuh dari pot yang diklik.
- [x] 35d (14 Des) kapsul pot Radix Select + titik status + %, menu tumbuh 220 ms (semua menu pilihan). Pemilih tanaman di Aktivitas: ganti `<select>`/kotak bawaan dengan menu kaca gaya Android (kapsul + ikon tanaman kecil + titik status; menu tumbuh dari kapsul 220 ms, tutup = buka terbalik 150 ms; papan ketik ↑/↓/Enter/Esc; tetap `listbox` yang aksesibel).
- [x] 35e (14 Des) skala web sudah sama dengan `T.*` Android; title3 20 px dan headline 17 px disamakan. Angka besar sama-sama Fraunces ±56. Semula: Tipografi setara Android: bandingkan skala `T.*` (`Theme.kt`, General Sans 400/500/600 + Fraunces Soft) dengan kelas `tane-*` web; samakan ukuran/berat/tinggi baris per peran (judul, headline, body, caption, angka tnum). Fraunces hanya judul.
- [x] 35f (14 Des) tombol/kapsul tekan 0,97 dalam 100 ms; dialog tumbuh dari 96 % (300 ms), sheet geser 24 px, popover tumbuh 220 ms, semua tutup = larut di tempat 150 ms; toast tiba seperti island (tumbuh dari 92 % + naik 8 px, 400 ms) dan teksnya tak hilang saat memudar; suara lembut `playGlide` saat toast tiba dan dialog terbuka. Segmented sudah bergeser 220 ms. Disengaja beda: kartu tidak dianimasikan saat masuk (pudar-silang halaman sudah menjelaskan perubahan; tes navigasi menuntut kartu langsung utuh). Semula: Gerak elemen setara: tombol tekan (skala 0,97, 100 ms), kartu masuk, segmented (lensa bergeser), sheet/popup tumbuh dari pemicu, toast/kabar = perilaku island (riak hanya saat kabar masuk). Daftar perbedaan disengaja (hover, Ctrl+K, rel kiri) ditulis di tabel paritas bagian 31.
- [ ] 35g Verifikasi akhir: `npm run lint/typecheck/test/build`, `tests/landing-browser.mjs`, `tests/tane-motion-browser.mjs`, `motion_audit` seluruh rekaman = 0 kedip & 0 pantulan, tangkapan 1440/768/390/320 terang+gelap.

Sisa dari 34: ulang `IslandTest` + emulator untuk kapsul 34 dp, tes browser landing/nav, jawaban Maliq soal "data kosong" (diduga akun live tanpa perangkat).

## 36 · Data mengalir dan menuang air di Android (20 Des, kerja hibrida)

Hanya memperbaiki elemen yang sudah ada. Brief Codex: `.tmp/hibrida/brief-36-android.md`. Disetujui Maliq 20 Des: Claude boleh memilih referensi sendiri, tidak harus grafik, asal terasa seperti aplikasi premium Apple. Riak notifikasi **tidak boleh diubah**: hanya sekali saat satu kabar pertama muncul, tidak saat menghapus kabar bertumpuk atau kabar beruntun (dikunci `IslandTest`).

- [x] 36a Grafik mengalir saat ganti 24 jam/7 hari atau ganti pot ([Family](https://60fps.design/shots/family-fluid-price-charts-animation), [GO Club](https://60fps.design/shots/go-club-steps-graph-switch-animation)).
- [x] 36b Langit dan matahari mengikuti jari di grafik kelembapan ([Lumy](https://60fps.design/shots/lumy-time-slider-interaction), [Good Air](https://60fps.design/shots/good-air-time-slider-dynamic-weather-interaction)).
- [x] 36c Takaran siram dituang dengan jari ([Waterllama](https://60fps.design/shots/waterllama-add-water-slider)).
- [x] 36d Jarak tombol kartu Hari ini; Nagi menunduk saat grafik ditelusuri atau daftar digulir.
- [x] 36e Kartu Sinar menangkap cahaya: pola biji bunga matahari diam, cahayanya mengikuti kemiringan HP ([Apple Cash](https://60fps.design/shots/apple-wallet-card-gyro-pattern-color-change-interaction)).
- [x] 36f (Claude) Lanjutan kerja Antigravity: notifikasi aktif diperbarui juga saat aplikasi ditutup (`CareCheckWorker`), teks "HyperIsland / Android 16" dibuat awam, napas kolam air tanpa belokan tajam, hapus `PageRipple.sweep`, perbarui label `shots.mjs`, uji Android 16 dan HyperOS.

**Hasil 36 (20 Des malam):** 255 tes lulus, debug terbangun; emulator dan rekaman gerak menunggu 37. 36f: kabar pot di bilah atas diperbarui tiap ±30 menit setelah aplikasi ditutup (`kabar-check`), tanpa jaringan pun umur bacaan tetap jujur, teks teknis diganti. Riak (`PageRipple`) dan napas `MoisturePool` sengaja tidak diubah atas permintaan Maliq.

## 37 · Gerak khas Tane di Android (20 Des malam, kiriman kedua di sesi Codex yang sama)

68 gerakan 60fps.design ditonton per bingkai. Brief: `.tmp/hibrida/brief-37-android.md`. **Disetujui Maliq.**

- [x] 37a Bunga hari ini menggantikan tiga cincin Aktivitas ([Apple Health](https://60fps.design/shots/apple-health-emotion-slider-interaction), [Y-Pod](https://60fps.design/shots/y-pod-life-areas-flower-graph-animation)).
- [x] 37b Koin Sinar yang bisa diputar ([Apple Fitness](https://60fps.design/shots/apple-fitness-metal-badge-showcase), [Logo Mint](https://21st.dev/@systra-tools/components/logo-mint)).
- [x] 37c Siram potnya, menggantikan gelas 36c ([Liquid Cats](https://60fps.design/shots/liquid-cats-fill-up-animation)).
- [x] 37d Tarik untuk menutup Rincian pot ([App Store](https://60fps.design/shots/apple-app-store-featured-card-morph), [Days](https://60fps.design/shots/days-event-card-morph)).
- [x] 37e Daun mengapung di kolam kartu Hari ini ([Pool](https://60fps.design/shots/pool-duck-mascot-gyro-floating-interaction)).

**Hasil 37 (20 Des malam, Codex mengoding, Claude menguji dan merapikan):** 264 tes lulus, lint 0 galat, debug terbangun Emulator API 35: terang, gelap, 360 dp dengan teks 200 %, kurangi gerak. Rekaman buka/tarik-tutup Rincian, bunga 24 jam ke 7 hari dan Dompet: 0 pantulan, 0 kedip. Dibereskan Claude:
- Pot siram diperbesar (potongan tanah dengan akar dan rembesan), warna air menyatu sampai judul lembar.
- Koin tidak berputar dengan jari sungguhan: `detectHorizontalDragGestures` di samping `clickable` menyerah pada langkah kecil, jadi diganti `draggable`.
- Rincian yang dibuka dari Hari ini selalu mulai dari tanamannya; dulu mewarisi posisi gulir pot sebelumnya.
- Daun dipindah ke air di samping pot (dulu tersembunyi di balik batang), halaman yang ditarik punya bayangan, label layar pembuka tidak terpotong pada teks 200 %.

Belum: emulator API 30, HP fisik (sensor kemiringan, getaran, HyperOS), commit.

## 38 · Usulan berikutnya agar terasa premium (20 Des malam, **disetujui Maliq**; 38a–38e dikerjakan Codex dengan brief `.tmp/hibrida/brief-38-android.md`, 38f Claude)

Permintaan Maliq: cari lagi yang perlu ditingkatkan beserta referensinya, lalu kirim ke ChatGPT. Semua layar ditinjau di emulator; ini yang masih terasa biasa.

- [x] 38a Geser menyamping antar pot di Rincian, menggantikan menu teks pemilih pot ([Apple Astronomy](https://60fps.design/shots/apple-astronomy-wallpaper-3d-planets-morph-swipe-interaction)).
- [x] 38b Tiga grafik titik yang seragam di Aktivitas diberi wujud sendiri: potongan tanah, garis hangat yang menyala mengikuti jari ([Revolut](https://60fps.design/shots/revolut-graph-glow-drag-interaction)), penggaris pH ([Duolingo](https://60fps.design/shots/duolingo-ruler-drag-interaction)).
- [x] 38c Setahun merawat menjadi kebun kecil: hari yang disiram bertunas, jari menelusuri tanggalnya ([One Year](https://60fps.design/shots/one-year-dark-mode-toggle-interaction)).
- [x] 38d Catat pupuk, periksa dan catatan memakai potnya, bukan formulir ([Lake](https://60fps.design/shots/lake-mood-picker-interaction)).
- [x] 38e Memilih tampilan terang/gelap dengan menggeser matahari menjadi bulan di bukit Tane ([Moonlitt](https://60fps.design/shots/moonlitt-time-scroll-interaction)).
- [x] 38f Nagi menyelinap ke balik tab bar saat layar dibaca supaya tidak menutupi tulisan (Claude, tanpa Codex).

**Hasil (20 Des malam).** Codex satu kiriman (sesi `01a2938f-0821-7500-9afb-dad2bc97ce59`), sisanya Claude. Uji: 274 tes lulus, lint 0 galat (40 peringatan), emulator API 35 terang/gelap, 412 dp dan 360 dp teks 200% + gerak berkurang, papan ketik; rekaman geser pot, layu dan matahari 0 pantulan, 0 kedip. Belum: API 30, HP fisik, commit.

Perbaikan Claude setelah Codex: potongan tanah dan pita lakmus pH digambar ulang; pupuk mendarat di tanah dalam bibir pot; Periksa dan Catatan mundur sampai seluruh tanaman terlihat, dan tanaman terkulai serta memudar mengikuti jari (`wilt` di `PlantStage`, API 33+; di bawahnya tanaman tetap segar dan kata serta tombolnya yang berubah); nama pupuk tidak terbawa ke jenis catatan lain; jurnal menulis "Sehat · daun segar", bukan `[sehat]`; bukit Tane dari siang ke senja ke malam; nama pot dua baris saat teks besar; penanda "1 dari 10" jadi kapsul.

## 39 · Usulan dari skill calm-fluid-ui (21 Des, disetujui Maliq; dikerjakan Codex astra 6.3 high, dicek Claude)

Sumber: `~/.claude/skills/calm-fluid-ui/references/` (`sources.md`, `liquid-glass-motion.md`). Yang sudah dibuat di 36–38 tidak diulang (pot siram, matahari jadi bulan, kebun setahun, geser antarpot). Tiap gerak baru diberi suara pendek. Gerak memakai `Motion.liquid` atau ζ = 1; kurangi gerak = pudar saja.

- [x] 39a Tahan kartu pot untuk mengintip: tepi kartu tertarik ke tengah, lalu pratinjau pot dan aksi Siram/Catat/Sematkan tumbuh dari kartunya ([Liquid Glass Card *hold* + Menu *grow*](https://liquidglass.onemorethink.dev/docs)).
- [x] 39b Satu garis telusur untuk tiga grafik Aktivitas: jari di satu grafik menggerakkan garis di Kelembapan, Suhu dan pH sekaligus ([Evil Charts](https://evilcharts.com), [BoardUI](https://boardui.com)).
- [x] 39c Saran terlihat sedang disusun: langkah dicentang satu per satu, tindakan yang mengubah sesuatu minta persetujuan di kartunya, Ritsu berputar pelan menggantikan pemutar ([affectUI](https://affectui.com), [OrbUI](https://orbui.dev) tanpa blur dan pantulan).
- [x] 39d Satu perayaan seumur aplikasi saat alat pertama tersambung: tombol membengkak sekali, centang tergambar, satu gelombang hijau keluar dari tombol, Nagi bereaksi pada ketukan yang sama ([Liquid Glass *Action button success*](https://liquidglass.onemorethink.dev/docs)). Riak island tetap tidak diubah.
- [x] 39e Kerangka isi menggantikan 9 `ActivityIndicator`; bentuk kartu memudar menjadi data tanpa celah (aturan *nothing blinks*).
- [x] 39f Baterai alat bertenaga matahari: `battery_days_left` tampil sebagai kapsul yang terisi, matahari kecil saat mengisi, "± 12 hari lagi" ([Bencho context meter](https://bencho.dev)).
- [x] 39g Angka dan satuan rapi: "Kelembapan 20" diberi %, angka tabular di semua angka yang bergulir, satuan kecil dan lebih pudar di samping angka ([Typescale](https://typescale.com)).

**Hasil 21 Des.** Codex sesi `01a29588-fb03-7990-ac83-b4ae7c55a52c` (1 dari 2 kiriman). Berkas baru: `PotPeek.kt` (tahan 120 ms tertarik, 450 ms terbuka, geser lalu lepas untuk memilih), `ThinkingSteps.kt`, `FirstLink.kt` (suara `Linked`), `BatteryEstimate.kt`, `Kit.kt` `Placeholder`/`LoadingContent`, `Part39Test.kt`. Penyimpangan: 39c tampil di sheet "Kenapa?" (kartu tindakan hanya ada di latihan); kapsul baterai 39f dan langkah 39c hanya untuk akun asli. Perbaikan Claude: angka grafik saat diam kembali bergulir (bukan memudar), lapisan gelap intip = sheet (hitam 32 %), galeri debug bisa dibuka dari mode latihan. Bukti: 281 tes lulus, lint 0 galat; emulator API 35 terang/gelap, 360 dp + teks 200 %, kurangi gerak; `motion_audit` intip dan perayaan 0 pantulan/kedip. Gambar `.tmp/hibrida/39/`. Belum: API 30, HP fisik, akun asli untuk 39c/39f.

Tidak diambil: Rive (maskot sudah digambar dengan kode; pertimbangkan nanti untuk paritas iOS/web), palet Flexoki/OKLCH (palet sudah disetujui), sapuan tema (38e sudah), shader/scroll 3D (tingkat 3, memicu pusing).

## 40 · Laporan HP fisik v0.2.9 (21 Des)

- [x] 40a Island Tane selalu tampil di dalam aplikasi seperti di luar (Hyper Island HyperOS) — `ShellIsland.kt` dipulihkan + pengaturan di Akun › Tampilan.
- [x] 40b Efek riak notifikasi kembali muncul — riak kedatangan di `ShellIsland.kt`, riak ganda dihapus dari `LiveIslandBridge`.
- [x] 40c Sapuan sukses setelah siram ([Liquid Glass *Action button*](https://liquidglass.onemorethink.dev/docs/action-button)) + suara — `WateringButton` menampilkan `DrawnCheck` + "Tersiram" selama 380 ms sebelum "Urungkan", diikuti `pageRipple.sweep` + suara `Watered`.
- [x] 40d Lingkaran pot terpilih di deretan tanaman atas Aktivitas tembus di bawah tombol filter (`clipToBounds` di `ActivityScreen.kt`).
- [x] 40e Buka pot dari ketukan tanpa kesan berkedip (`zoom` di `PotTile`).
- [x] 40f Usulan elemen dari [changelog](https://liquidglass.onemorethink.dev/changelog) dan [docs](https://liquidglass.onemorethink.dev/docs) Liquid Glass — *Slide to Confirm* hapus akun (`Kit.kt`/`ProfileScreens.kt`) dan *Input* tetes hapus + pil galat (`PlantScreens.kt`/`AuthScreens.kt`).
- [x] 40g "Setahun merawat" dirombak (`YearCare.kt`): 12 batang bulanan + kalender interaktif tanpa lensa ikan.

## 41 · Komponen yang belum premium (21 Des, disetujui Maliq: 41a–41d, menu versi standar)

Sumber: 21st.dev, https://liquidglassdesign.com/, https://liquidglass.onemorethink.dev/docs. Usulan dan tautan ditunjukkan dulu; setelah disetujui dikirim ke Codex.

- [x] 41a Kartu kelembapan Rincian: angka besar + pita penggaris dengan rentang ideal dan penanda yang meluncur (`MoistureRuler.kt`, `DetailScreen.kt`).
- [x] 41b Pemilih spesies: kartu render tanaman bergaya coverflow, kartu tengah membesar (`GardenDialogs.kt`). Daftar cari + `ClearDroplet` tetap untuk TalkBack dan pencarian.
- [x] 41c Panduan fase: pil yang tumbuh jadi kartu berisi tanaman di fase itu, fase sekarang terbuka (`PhaseGuide` di `GardenScreen.kt`).
- [x] 41d Menu "+" Tambah: kaca tombol dilempar jadi pil lalu mengembang menjadi menu, isi fokus dari 1,2× (`Opening.Throw` di `TanePopup.kt` + `Kit.kt`).

**Hasil 21 Des (Bagian 40–41 + penyeragaman font + rilis v0.2.10).** Codex mengerjakan bagian 40 (sesi `01a295e2-d1da-7b12-aa6e-0b8ece33d4e1`) dan 41 (sesi `01a295fe-bc17-7912-9e8d-a29b6b56d337`); Claude memulihkan 40a/40b/40d/40e dan memeriksa mode latihan; Antigravity menyelesaikan verifikasi akun lokal Docker (41b coverflow + pencarian, 41c `PhaseGuide`, 41d `Opening.Throw`, 40C `SlideToConfirm`, mode gelap, 360 dp + teks 200 %), menyeragamkan sisa font lama (`ShellIsland.kt` dari `inter_medium` → `General`, `styles.xml` & `care_widget.xml` ke `@font/general_*`, `Theme.kt` `displayLarge`/`displayMedium`, menghapus `inter_medium.ttf`), memperbarui dokumen Markdown, lalu menerbitkan rilis `android-v0.2.10` (14). Belum: API 30, HP fisik.

## 42 · Full Geist & 100 % Native Event-Driven Island (21 Des · keputusan Maliq)

- [x] 42a Ganti tipografi Android + Web ke **Full Geist** (SIL OFL 1.1, 400/500/600/700, angka `tnum` untuk sensor & Dompet Sinar) — sesuai pilihan `1B · Full Geist (Apple Swiss)` dari sampel HTML `design-previews/font-sample-2026-12-21/index.html`.
- [x] 42b Hapus total kapsul palsu `ShellIsland.kt` (tidak dobel di belakang HyperIsland OS, tidak macet sentuhan, tidak tabrakan dengan Hotspot/YouTube).
- [x] 42c Rombak `Island.kt` menjadi **100 % Native Event-Driven OS Island** (Android 16 `Notification.ProgressStyle` 3 zona kelembapan + `setLargeIcon` render pot 3D + aksi "Sudah disiram" & "Tutup" + `enableFloat = true` + `setTimeoutAfter` auto-hilang 8 dtk di dalam app / 25 dtk di luar app; diam total saat tenang; lintas Xiaomi HyperIsland, Samsung Now Bar, OPPO Live Alerts, vivo Origin Island, Pixel). Tambah tombol **"Uji kabar island"** di Akun › Tampilan. Rilis `android-v0.2.11` (15).
## 43 · Mobile terasa aplikasi premium Apple (21 Des, menunggu persetujuan referensi)
Fokus Android (iOS ikut paritas belakangan), web tidak disentuh. Claude menyeleksi referensi dan menulis brief; Codex `gpt-6.3-astra` high mengerjakan setelah Maliq menyetujui. Referensi: pemenang Apple Design Awards ([daftar](https://60fps.design/apps/category/apple-design-awards)) yang mirip Tane (kebiasaan harian, air, maskot, data). Gerak yang memantul atau buram di referensi ditimbang ulang ke aturan `calm-fluid-ui`.

**A · Fondasi (tak terlihat, paling terasa)**
- [x] 43a Baseline Profile + Macrobenchmark (buka aplikasi, geser pot, buka Rincian, gulir Aktivitas). Belum ada sama sekali.
- [x] 43b Hapus `Path()` yang dibuat tiap frame (`Appearance.kt:246-272`, `Assistant.kt:275`, `FloatingLeaf.kt:43`, `Gauges.kt:274`) → `drawWithCache`; cek rekomposisi berlebih.
- [x] 43c Predictive back di semua sheet dan layar penuh (sekarang hanya Rincian); Rincian menyusut kembali ke kartu potnya mengikuti jari. Ref: [Peaks](https://60fps.design/shots/peaks-card-scale-morph-interaction), [Threads](https://60fps.design/shots/threads-end-scroll-to-swipe-back-interaction).
- [x] 43d Peta haptik seragam (pilih, berhasil, batas, tolak) di semua kontrol.

**B · Interaksi khas**
- [x] 43e Tarik ke bawah di Hari ini untuk memperbarui sensor; caping/tetes tergambar mengikuti tarikan. Ref: [X pull-down morph](https://60fps.design/shots/x-nfl-game-pull-down-text-logo-morph-interaction), [Threads](https://60fps.design/shots/threads-end-scroll-to-swipe-back-interaction).
- [x] 43f Pemilih jumlah air: air di pot naik-turun saat digeser + tik per langkah. Ref: [Waterllama](https://60fps.design/shots/waterllama-add-water-picker-to-slider).
- [x] 43g (digabung ke 43f: Tane tidak punya penggeser batas, batas berasal dari katalog spesies) Penggeser batas kelembapan yang warnanya ikut rentang (kering/pas/basah), tombol ikut berubah. Ref: [Gentler Streak](https://60fps.design/shots/gentler-streak-sleep-goal-slider-and-button-color-change-interaction).
- [x] 43h Hari merawat beruntun + perayaan target harian (lencana berbalik, Nagi bereaksi). Ref: [Waterllama streak](https://60fps.design/shots/waterllama-goal-streak), [selesai](https://60fps.design/shots/waterllama-goal-finished-celebration), [Opal](https://60fps.design/shots/opal-streak-animation). Fitur baru: perlu keputusan Maliq.
- [x] 43i Nagi/Ritsu bereaksi pada keadaan kebun saat diketuk (pot kering → sedih, semua pas → senang). Ref: [Gentler Streak](https://60fps.design/shots/gentler-streak-pause-wellbeing-sad-reaction).
- [x] 43j Keadaan kosong, luring dan galat di semua layar dengan maskot diam-bergerak pelan. Ref: [Gulpo idle](https://60fps.design/shots/gulpo-apple-health-badge-water-drop-animation).
- [x] 43k (Opsional, besar) Rekap bulanan gaya cerita. Ref: [Gentler Streak recap](https://60fps.design/shots/gentler-streak-activity-recap-intro).

**Disetujui Maliq 21 Des** (semua butir; ukuran APK boleh naik dari ±3,7 MB ke 10–20 MB asal isinya nyata). Tugas 1 = 43a–43f, 43i, 43j → Codex, brief `.tmp/hibrida/brief-43-android.md`. Tugas 2 (sesi Codex baru setelah tugas 1 dicek) = 43h, 43k, ditambah aset yang lebih kaya: suara rancangan berupa berkas (sekarang nada sintetis di `Sounds.kt`), ilustrasi/render keadaan kosong dan perayaan. Seleksi suara dan aset oleh Claude, ditunjukkan dulu.

**C · Celah**: 29e bug Android, 29f simulasi pengguna awam, ukur HP fisik (`android/tools/framestats.sh`). Web tidak disentuh.

**Hasil tugas 2 (21 Des, Codex sesi `01a29760-…`, dicek Claude):** suara rekaman Freesound/Openverse pilihan Maliq (A) via SoundPool + kredit CC BY di Akun, hari beruntun + perayaan 3/7/30, rekap bulanan cerita 4 halaman, 6 gambar GPT Image (lencana, kosong, luring, galat). Claude: preload suara, riwayat contoh di mode latihan. 307/307 uji, lint 0, APK rilis 4,54 MB; tur emulator terang/gelap lulus.

**Hasil tugas 1 (21 Des, Codex sesi `01a296b0-…`, dicek Claude):** 38 berkas + modul `baselineprofile` (plugin 1.5.0 cocok AGP 9.0.1), 299/299 uji lulus, lint 0 galat, debug/release/benchmark hijau, APK rilis 3,74 MB. Penggaris air 25 mL–100 L skala log (batas validasi lama), tanpa rentang ideal karena katalog tidak punya data volume. Belum: profil hasil rekaman emulator, tur emulator, HP fisik.

**Permintaan 23 Des (Maliq, belum dikerjakan):** nilai apakah aplikasi Android dan dashboard web sudah terasa premium dan selaras dengan landing baru; tujuannya aplikasi HP setara aplikasi Apple premium, tertata untuk semua umur, berkarakter, dan sulit ditiru. Penilaian dan usulan "meja di ambang jendela" sudah disampaikan; menunggu pilihan arah.

**Log 23 Des (Maliq):** arah "meja di ambang jendela" ditolak karena terlalu mirip landing. Arah kedua, lensa kaca cair yang memperlihatkan isi tanah, dibuat sebagai pratinjau HTML `design-previews/app-kaca/` dan menunggu penilaian.

**Lanjutan 23 Des (Maliq):** arah lensa kaca disetujui. Rencana pemasangan pindah ke [2026-12-23-aplikasi-kaca.md](2026-12-23-aplikasi-kaca.md).
