# Rencana: aplikasi Tane bergaya lensa kaca

23 Desember 2026. Arah tampilan disetujui Maliq dari pratinjau `design-previews/app-kaca/`. Rencana ini menunggu persetujuan sebelum kode Android diubah.

## 1. Keputusan pokok

1. **Lensa memperlihatkan isi tanah.** Itu ciri khas Tane dan alasan kacanya ada.
2. **Backend tetap.** Tabel, fungsi, akun, dan data lama tidak diubah. Hanya ada satu tambahan kecil: baris jenis tanaman baru.
3. **Tanaman baru selalu punya gambar** sejak detik pertama, apa pun jenisnya.
4. **Layar statistik 3D terpisah tidak dibuat.** Potnya sendiri yang menjadi statistik 3D.
5. **Kaca hanya untuk yang mengambang.** Isi, angka, dan daftar tetap padat.

## 2. Menambah tanaman baru

### Yang dilihat pengguna

1. Ketuk tambah. Muncul pot berisi tanah, belum ada tanamannya.
2. Ketik nama: "cabai", "monstera", apa saja.
3. **Jenisnya dikenal** (cabai, bawang merah, anggrek, peoni, hortensia): tanaman itu tumbuh di pot.
   **Belum dikenal**: pilih bentuk yang paling mirip dengan menggeser. Tanaman di pot berganti selama digeser.
4. Pilih warna pot. Warna layar ikut berubah.
5. Isi tanggal tanam (bawaannya hari ini), lalu simpan. Pot itu bergeser masuk ke Hari ini.

Enam bentuk: perdu (tomat, mawar), daun lebar (monstera, aglonema), daun tegak (lidah mertua), menjuntai (sirih gading), berdaging (kaktus, sukulen), berbunga (hortensia).

Keterangan yang jujur di layar: "Gambar ini contoh bentuk, bukan foto tanaman Anda."

### Cara kerja di belakang

| Kebutuhan | Sudah ada | Tambahan |
| --- | --- | --- |
| Simpan jenis, nama, tanggal | `plant_in_my_slot`, `switch_my_plant` | Tidak ada |
| Nama bebas seperti "Monstera Ibu" | Kolom nama panggilan, sampai 60 huruf | Tidak ada |
| Jenis selain empat yang ada | Tabel `plant_species` memuat nomor 1 sampai 2146 | Hortensia (5) dan enam bentuk (101–106), tingkat `belajar` |
| Rentang air tiap pot | `care_band` belajar dari riwayat pot itu sendiri | Tidak ada |
| Warna pot | Belum ada | Disimpan di HP dulu; tidak ikut ke HP lain atau web |

### Kapan Tane berani memberi saran siram

Aturan backend sekarang: data sensor minimal 7 hari, 3 kali pemeriksaan, 2 siraman yang terukur sebelum dan sesudahnya, dan pernah dicatat sehat. Selama syarat belum lengkap, layar menampilkan "Tane masih mengenal tanaman ini" beserta yang masih kurang. Tidak ada angka saran yang dikarang.

### Yang perlu dijaga

- `src/lib/garden.ts` menolak nomor jenis yang tidak dikenal. Web harus diperbarui **sebelum** baris baru masuk ke cloud. Android lama tetap terbuka, hanya nama jenisnya yang kurang tepat.
- Bentuk umum tidak ikut berbagi pengetahuan komunitas. Kaktus dan sukulen lain tidak boleh tercampur dalam satu angka.
- Tes katalog di web, Android, dan iOS mengunci empat jenis. Semuanya diperbarui bersamaan.

Foto tanaman pengguna yang diubah menjadi gambar 3D tidak masuk tahap ini. Hasilnya belum tentu rapi, dan foto perlu tempat simpan serta aturan privasi sendiri.

## 3. Statistik

Benda yang sama dipakai di tiga rentang waktu:

| Rentang | Tampilan | Data |
| --- | --- | --- |
| Hari | Lensa besar, geser jam, tanahnya mengering dan basah | Riwayat 24 jam, sudah ada |
| Bulan | Kalender: **setiap hari adalah irisan kecil tanah** pada hari itu. Ketuk satu hari untuk membukanya di lensa | Batas ambil riwayat 31 hari, cukup |
| Tahun | *Setahun merawat* yang sudah ada, disesuaikan gayanya | Sudah ada |

Suhu, pH, dan baterai cukup sebagai angka. Ketuk angkanya untuk melihat garis 24 jam. Adegan 3D gaya permainan tetap boleh hidup di landing dan mode latihan, bukan di aplikasi harian.

## 4. Bahan tampilan

| Bahan | Dipakai untuk |
| --- | --- |
| Kaca bening | Lensa, bilah bawah, tombol kembali, pegangan jam |
| Padat dan gelap | Tombol utama. Satu per layar |
| Langsung di latar | Judul, angka besar, kalimat, daftar. Tanpa kartu |
| Lembar padat | Formulir, pilihan, konfirmasi |
| Benda nyata | Pot, tanah, tetes air, benih |

**Latar satu warna, cahayanya yang bermain.** Setiap pot punya satu warna. Cahaya di belakang pot bergeser dan meredup mengikuti jam: pagi rendah dan hangat, siang tinggi dan terang, malam redup. Lampu pada gambar pot sudah menyatu, jadi arah cahaya latar hanya bergeser sedikit supaya tetap cocok.

## 5. Referensi yang dipilih

Hanya mekanismenya yang diambil.

| Referensi | Yang diambil |
| --- | --- |
| [Moonlitt](https://apps.apple.com/us/app/moonlitt-moon-phase-tracker/id6444718902), pemenang [Apple Design Award 2026](https://www.apple.com/newsroom/2026/06/apple-reveals-winners-of-the-2026-apple-design-awards/) | Kalender berisi bendanya sendiri; satu warna untuk seluruh layar |
| [Tide Guide](https://apps.apple.com/us/app/tide-guide-charts-tables/id1406371071), pemenang bidang visual tahun yang sama | Warna mengikuti waktu; angka besar dengan bentuk memenuhi layar |
| [Pedoman bahan Apple](https://developer.apple.com/design/human-interface-guidelines/materials.md) | Kaca untuk navigasi dan kontrol, bukan untuk isi |
| [Liquid Glass UI: Tabs](https://liquidglass.onemorethink.dev/docs/tabs), [Slider](https://liquidglass.onemorethink.dev/docs/slider), [Select](https://liquidglass.onemorethink.dev/docs/select) | Pilihan berpindah sebagai lensa; pegangan jernih saat dipegang; daftar keluar dari tombolnya |
| [ScreenBench](https://screenbench.dev/studio/#motion): Waveform Lens dan Lens Scrubber | Garis jam membesar di bawah pegangan |
| [Jam Jar Weather](https://visualexplorer.app/p/a-weather-app-that-actually-rains-7b5e8f) di Visual Explorer | Judul berupa kalimat hasil: "Enam hari cukup air dari tujuh" |

Komponen ScreenBench berbayar, jadi hanya idenya yang dipakai. Pencarian di X belum menemukan karya yang lebih cocok daripada dua pemenang di atas.

## 6. Tahap kerja

Setiap tahap berhenti di pemeriksaan sebelum lanjut.

| Tahap | Isi | Pengerja |
| --- | --- | --- |
| 1 | Pratinjau HTML dilengkapi: tambah tanaman, kalender tanah, cahaya mengikuti jam. Maliq mencoba | Claude |
| 2 | Katalog jenis di web, Android, iOS; migrasi baris baru; status belajar; data kalender; tes | ChatGPT |
| 3 | Lensa asli di Android, diukur kelancarannya sebelum layar lain dikerjakan | Claude |
| 4 | Gambar: 5 bentuk baru, anggrek, dan tahap tumbuh cabai serta bawang | Claude (Blender) |
| 5 | Hari ini, Rincian, tambah tanaman, Aktivitas | ChatGPT menyambungkan data, Claude lensa, gerak, dan polesan |
| 6 | Masuk, Siapkan alat, Akun, Dompet, Keamanan, Asisten memakai bahan yang sama | ChatGPT, lalu dipoles Claude |
| 7 | Uji penuh, HP fisik, lalu dashboard web dan iOS menyusul | Claude dan Maliq |

Tahap 2 dan 3 bisa berjalan bersamaan karena berkasnya berbeda. Tahap 4 menunggu render film Caping selesai supaya kartu grafis tidak berebut.

### Batas teknis tahap 3

- Lensa memakai shader Android (`RuntimeShader`), tersedia mulai Android 13. Aplikasi mendukung Android 8 ke atas, jadi versi lama mendapat jendela bening tanpa pembiasan. Fungsinya sama.
- Syarat lanjut: 95% bingkai di bawah 16,7 ms pada HP fisik Maliq saat menggeser pot dan jam. Kalau gagal, shader disederhanakan dulu.
- Tidak menggambar apa pun saat diam. Kurangi gerak dan teks 200% tetap didukung.
- Satu tampilan pot memakai sekitar 370 KB. Lima belas tampilan menambah sekitar 5,5 MB pada APK yang sekarang 3,7 MB.

## 7. Pengawasan ChatGPT

- Dua paket pekerjaan (tahap 2, lalu tahap 5–6), masing-masing paling banyak satu lanjutan di sesi yang sama.
- Setiap brief menyebut berkas yang boleh diubah. Berkas lain, terutama migrasi lama, lensa, dan token warna, tidak boleh disentuh.
- Tanpa commit, push, atau perubahan cloud.
- Hasil diterima setelah Claude membaca seluruh perubahan, menjalankan tes sendiri, dan melihat layar di emulator (412 dan 360 dp, terang, gelap, teks 200%). Laporan ChatGPT saja tidak cukup.

## 8. Fitur yang tidak boleh hilang

Masuk dan 2FA, perkenalan, pasang alat dan QR, kebun dan zona, ganti tanaman, catatan rawat dan Urungkan, kabar pulau (island), Dompet Sinar, bukti data, rekap bulanan, hari merawat beruntun, asisten, cuaca, mode latihan, keadaan luring dan galat, suara, haptik, serta Nagi dan Ritsu.

## 8a. Audit fitur (Maliq 23 Des: boleh menambah dan menghapus, asal logis)

Ukurannya satu: apakah membantu orang memutuskan atau melakukan sesuatu untuk tanamannya.

**Ditambah**

| Fitur | Alasan | Backend |
| --- | --- | --- |
| Catat siram untuk pot tanpa sensor | Sekarang mustahil: `care_journal.unit_id` wajib diisi, padahal aplikasinya menyuruh mencatat | Tabel dan fungsi baru |
| "Biasanya tiap 3 hari, berikutnya Jumat" untuk pot tanpa sensor | Dihitung dari catatan sendiri, minimal 3 siraman | Tidak |
| Perkiraan siram berikutnya tampil di Hari ini | Sudah dihitung server, tetapi tersembunyi di Rincian | Sudah ada |
| "Hujan sore ini, tunggu dulu" untuk pot di luar ruangan | Prakiraan hujan per jam sudah diterima, belum dipakai untuk saran | Sudah ada |
| Titip siram: bagikan daftar siram singkat saat bepergian | Teks biasa lewat menu bagikan HP | Tidak |

**Digabung**

- Baterai, Diagnostik sensor, Perangkat, Jeda kiriman, Kalibrasi, Profil agronomi → satu lembar **Alat** di Rincian.
- Pil cuaca dan bagian Cuaca di Rincian → pil saja, isinya di lembar pil.
- Simpan CSV dan Bagikan CSV → satu baris **Unduh data**.
- Sematkan pot ini → menu di pojok Rincian, bukan bagian tersendiri.

**Dihapus**

- Penggaris umur (`DayRuler`): hanya mengganti gambar, bacaan tidak berubah. Hari dan fase cukup satu baris.
- Bunga kondisi (`DayFlower`) dan kota tiga dimensi (`RhythmCity`): cantik, tetapi datanya sama dengan kalender tanah yang lebih mudah dibaca.
- "Kelola pot di website": tautannya ke halaman lama yang sudah dialihkan.

Yang dihapus baru dibuang setelah penggantinya jadi dan diuji.

## 9. Perlu izin tersendiri

- Memasukkan baris jenis baru ke Supabase cloud.
- Commit, push, dan rilis.

## Log permintaan

- 23 Des: Maliq menyetujui arah lensa kaca; meminta konsep tanaman baru, backend dipertahankan, penilaian perlunya statistik 3D, kombinasi kaca dengan bahan lain, latar satu warna yang cahayanya dimainkan, referensi tambahan, dan rencana sebelum pemasangan. ChatGPT boleh membantu dengan pengawasan ketat, dipoles Claude.
- 23 Des (Maliq): "Kalau mau nambahin ataupun menghapus silakan, yang penting logis. Gimmick yang berguna." Hasilnya di bagian 8a.
- 23 Des (malam), Maliq: ikon dan beberapa elemen masih hijau, sesuaikan dengan tema baru (hitam polos atau warna lain). Pindah dari Hari ini ke Aktivitas terasa seperti pindah aplikasi. Aktivitas dan Akun dirombak habis, termasuk paletnya. Keputusan Claude: satu palet tinta cokelat hampir hitam untuk seluruh aplikasi; hijau hanya di daun dan Nagi; latar Aktivitas dan Akun mengikuti warna pot yang terakhir dilihat.
- 23 Des (malam), Maliq: ikon aplikasi ikut diganti, jangan dominan hijau, kesannya elegan dan premium; cari referensi dulu. Paletnya cari yang premium; ikon yang sebelumnya kurang disukai. Arah warna yang disebut: putih dipadu oranye atau cokelat. Keputusan Claude: tunjukkan referensi dan beberapa calon ikon, dipasang setelah Maliq memilih.
- 23 Des (malam), Maliq: pilih sendiri ikon yang paling premium. Keputusan Claude: calon A, dipoles jadi satu pahatan porselen berglasir (`ikon.py` → `porselen`).
- 23 Des (malam), Maliq: latar oranye penuh bagus di Hari ini, tetapi di Aktivitas menyatu dengan isi dan kaca. Keputusan Claude: bagian atas sama di semua tab; Hari ini mendalam ke warna pot, Aktivitas, Akun, dan halaman baca mereda ke putih hangat (`Ground.reading`).
- 23 Des (malam), Maliq: grafik garis di Aktivitas terlalu bawaan, rombak. Keputusan Claude: tiap ukuran punya bentuknya sendiri. Kelembapan = lempeng tanah asli yang basah setinggi bacaan, ditelusuri dengan lensa kaca bulat (`SoilSlab`, gambar dari `blender/lempeng.py`); suhu = manik yang menggantung dari batas panas (`HeatBeads`); pH = kertas lakmus yang meninggi sesuai lamanya (`PhRule`). Acuan mekanisme: https://21st.dev/@baozhouqi/components/magnifier-lens dan https://21st.dev/@ruixen.ui/components/chapter-scrubber.
- 23 Des (malam), Maliq: minta penilaian jujur seluruh layar, lalu menyetujui perombakannya ("se-premium dan se-elegan mungkin, sesuai tema") dan mengizinkan memakai ChatGPT. Isi: (1) empat kesalahan: saran siram muncul lagi sesudah menyiram, catatan Rincian kosong, Nagi menutupi tombol, riak membengkokkan judul; (2) rombak pembuka dan Masuk (`WelcomePot.kt`), Rekap (`RecapStory.kt`: tanah, pot, untaian manik, liter air), Dompet (tumpukan koin; ChatGPT, `.tmp/hibrida/dompet-koin.md`), lembar catat siram (`SheetPot`), Setahun merawat (dua belas potong tanah, satu kalender saja di aplikasi); (3) tambah perkiraan "Siram lagi sekitar …" (`SoilDay.dryAt`) dan enam bentuk tanaman (`blender/bentuk.py`).
- 24 Des, Maliq: halaman masuk harus lebih elegan dan premium (pot porselen, bayangannya bisa diputar jari); minta penilaian ulang tiap layar; Nagi 3D tetap hijau (gaya bambu).
- 24 Des, Maliq: padukan UI padat yang elegan dengan liquid glass, jangan semuanya kaca. Bilah bawah jangan buram; kaca bening dengan distorsi dan pantulan seperti aplikasi Apple. Acuan yang disetujui: Lumen, pemutar iOS, tombol membelah, jam alarm kaca (tautan di memori proyek).
- 24 Des, Maliq: pemilih Catatan/Grafik terlalu biasa. Hasil: `GlassTitles`, dua judul dengan satu lensa di atasnya.
- 24 Des, Maliq: animasi klik Siram meniru cahaya dan gerak [Action Button](https://liquidglass.onemorethink.dev/docs/action-button). Hasil: tombol menyala dari tengah, membelah jadi centang dan Urungkan, gelombang cahaya air menyapu layar.
- 24 Des, Maliq: ambil komponen lain dari [Liquid Glass UI](https://liquidglass.onemorethink.dev/docs) bila selaras. Dipilih: Tabs, Tab Bar (pil digeser jari, cahaya di bawah sentuhan), Popover (kapsul Latihan). Tidak dipakai: Card, Badge, Input kaca (isi harus padat).
- 24 Des, Maliq: rak pot di Akun mengulang Aktivitas, ganti. Hasil: `ToolSummary`, satu kalimat tentang alat bersama Nagi; hanya alat yang perlu dilihat yang disebut.
- 24 Des, Maliq: bayangan di halaman masuk seharusnya sesuai jam. Hasil: `sunNow()`; diputar jari lalu kembali ke jam sekarang.
- 24 Des, Maliq: rombak pemuatan dari halaman masuk ke dashboard. Hasil: tanpa layar terpisah; bayangan tunas berputar selama kebun disiapkan, lalu tunas tertanam di pot (`GardenOpening`). Benih 48 langkah tidak dipakai lagi di Android.
- 24 Des, Maliq: pemilih Terang/Gelap: matahari di kiri, bulan di kanan. Hasil: satu benda langit menyeberang, terbenam di balik bukit lalu terbit sebagai bulan.
- 24 Des, Maliq: deretan hari di Aktivitas jangan mulai dari Jumat. Hasil: Senin sampai Minggu, hari yang belum tiba berupa titik, minggu lalu dengan geser atau panah (`WaterWeeks`).
- 24 Des, Maliq: grafik cukup atau perlu ditambah? Keputusan Claude: tetap tiga; Kelembapan diberi tetes di titik air masuk (`wateringMoments`) dan perkiraan siram berikutnya.
- 24 Des, Maliq: Nagi hanya terlihat di Hari ini. Hasil: pucuk daunnya juga mengintip di Aktivitas, ia muncul utuh saat kunjungan pertama dan saat ada siraman; di Akun ia berdiri di samping jumlah alat, jadi tidak ada dua Nagi.
- 24 Des, Maliq: cek dulu semua permintaan sudah jadi, lalu rombak Aktivitas dan Akun yang masih terasa bawaan (Hari ini sudah premium). Usulan Claude, menunggu persetujuan: Catatan = kendi kaca berisi air seminggu; Grafik = satu irisan tanah selebar layar, tiga ukuran bergantian; Akun = label tanam bertuliskan nama, isinya diringkas. Belum ada dari daftar 8a: saran tunggu hujan di Hari ini, Titip siram.
- 24 Des, Maliq: panel Latihan belum sama dengan kaca lain dan terlihat menempel di grafik. Hasil: kapsulnya sendiri yang membesar, tepi kaca berbias, isi padat (`PracticeGlass.kt`); permukaan `TanePopup` kini padat.
- 24 Des, Maliq: Catatan, Grafik, Akun: bagikan referensi dulu, dianalisis Maliq, baru dibangun. Fitur yang belum ada dinilai dulu; cek fitur server yang belum punya tampilan.
- 24 Des, Maliq: uji Android minimal 12 (API 30 tidak perlu). Uji HP, web, dan iOS nanti; web dan iOS kemungkinan dilanjutkan temannya.
- 24 Des, Maliq: arah kendi, irisan tanah, label porselen disetujui; mulai dari yang termudah, kerjakan semua terstruktur, meniru atau mengubah referensi agar cocok. Urutan: Grafik, saran hujan di Hari ini, Catatan, Akun, profil komunitas, peoni dan perkenalan. Titip siram ditunda (belum ada servernya).
- 24 Des, hasil: keenam bagian sudah dibuat. Acuan: [Timeline Scrubber](https://21st.dev/@sajad/components/timeline-scrubber) untuk Grafik, [Drift](https://dribbble.com/shots/27800557-Drift-Hydration-Tracker-Water-Reminder-App-UI-UX-Design) dan [AquaPal](https://dribbble.com/shots/26185338-AquaPal-Liquid-Glass-Hydration-UI-App) untuk kendi, [Card Tilt Depth](https://21st.dev/@1haim/components/card-tilt-depth) untuk label. Yang diambil hanya mekanismenya. Berbagi cara merawat hanya muncul untuk akun berperan `contributor`; peninjauan dan penyiapan alat tetap di web.
- 24 Des, Maliq: enam cacat tampilan dibereskan (teks tembus jam, skala kendi, teks di tanah terang, label bilah bawah, notifikasi terpotong, kebun latihan terlalu banyak cabai).
- 24 Des, Maliq: tambah gerak mikro sebanyak yang masuk akal (air, fluida, daun), ukuran aplikasi tidak masalah; saat pindah menu isi membangun ulang (angka dari 0, grafik dari awal) tanpa bikin mual. Hasil: permukaan air (`JugFluid.kt`, `WaterJug.kt`), daun bergoyang (`PotLens.kt`), angka dan grafik membangun (`Delight.kt`).
- 24 Des, Maliq: air kendi harus seperti keran dari tepi atas HP, bukan tetes kecil. Hasil: `JugFluid.Stream`; air mengikuti jam sebenarnya sehingga tidak jadi gerak lambat di HP yang tersendat.
- 24 Des, Maliq: membangun ulang hanya saat pindah menu, tidak saat digulir keluar lalu kembali, berlaku untuk semuanya. Hasil: `Visit` dan `rememberFirst` di `Motion.kt`; Catatan dan Grafik dihitung sebagai dua menu.
- 24 Des, Maliq: ganti efek suara, kebanyakan jelek. Hasil: tiga belas suara dari rekaman Freesound (kayu, keramik, air, kalimba), peracik `.tmp/suara/racik.py`, kredit di `docs/ACKNOWLEDGMENTS.md`. Belum didengar Claude; menunggu telinga Maliq.
- 24 Des, Maliq: efek tombol Siram harus sama dengan Action Button. Hasil (`DropButton.kt`): tetes air terpisah, melebur saat ditekan, menyala dan mengembang, tulisan per huruf "Disiram" dengan centang, lalu "Urungkan"; tetap menyatu sampai ada bacaan baru.
- 24 Des, Maliq: Hari ini menunjukkan cuaca lagi: hujan dengan percikan di layar dan pantulan, berbeda tiap tanaman (mendung, angin, badai, hujan, gerimis, petir), mengikuti pagi, siang, sore, malam. Hanya satu tanaman memakai Open-Meteo, lainnya contoh. Hasil: `Air.kt`.
- 24 Des, Maliq: terlalu ramai (padat hanya bila hujan deras), butiran jangan bulat dan harus acak, arahnya mengikuti arah angin, contoh hujan pada malam hari. Hasil: butiran tak beraturan yang berkumpul, `windFrom`, jam contoh per pot (`practiceMinute`).
- 24 Des, Maliq: perbarui berkas MD dan README, hapus berkas yang tidak dipakai. Hasil: landing lama, layar simulator, asetnya, empat paket, dan fungsi Android yang tidak dipanggil dihapus; folder lokal di luar Git menunggu persetujuan.
- 24 Des, Maliq: semua efek di semua menu harus ringan dan mulus seperti patokan Apple, tanpa mengurangi kualitas; cari penghematan matematisnya. Sasaran: lancar di HP RAM 8 GB ke atas. Hasil: awan digambar seperenam ukuran lalu dibesarkan, titik kering di kaca dilewati, noise tanah hanya di pita batas air, lensa disimpan saat diam, warna air kendi dari tabel, napas Nagi 30 kali per detik.
- 24 Des, tinjauan dari sesi video (menurut sesi itu disetujui Maliq untuk dikerjakan): (1) lembar tetes laju rendah, (2) simpan lapisan pot, (3) potong gambar dry/wet, (4) hemat baterai/HP panas, (5) lensa selalu kering, (6) satu pemeran utama per cuaca, (7) alasan tetap menyiram saat hujan, (8) hujan sampai ke tanah tanpa mengarang angka, (9) tetes tombol Siram, (10) kabar siram menutupi nama pot, (11) Nagi menutupi ujung grafik, (12) daftar Akun: usulkan dulu.
- 24 Des, Maliq: tombol Siram dan tombol tetes terasa mengulang, mungkin cukup satu; efek siram masih terlalu lemah dibanding acuan: biru lebih tua (biru lapis), cahaya yang keluar dan gradasi di sisi layar kurang.
- 24 Des, Maliq (rekaman 113005): redupnya sudah bagus, tetapi hilangnya kaku; buat mulus. Birunya kurang lebih seperti di rekaman, efeknya masih kurang. Analisis per bingkai.
- 24 Des, Maliq bertanya apakah halaman AI Liquid Glass UI bisa diambil penuh. Jawaban: komponennya hanya untuk web React, tetapi kodenya MIT. Gelombang di rekaman adalah Distortion Waves (Jakub Antalik, MIT); rumusnya dipindahkan ke AGSL (`Flood` di `PageRipple.kt`). Kunci hilangnya yang mulus: warna tepi dilepas dari tombol ke arah sudut jauh, bukan diredupkan serentak.
- 24 Des, Maliq: komponen aplikasi yang mengacu ke Liquid Glass UI harus memakai kode aslinya langsung (rumus, waktu, pegas), dengan efek dan kualitas yang sama, bukan tiruan dari penglihatan.
- 24 Des, Maliq: keseluruhan memakai komponen asli dengan animasi yang sama, termasuk animasi interaktif lainnya. Hasil: sakelar, pilihan tab, dua judul, bilah bawah, tekan dan tarik tombol, geser konfirmasi, menu +, dan panel Latihan memakai rumus serta pegas dari kode asli (`LiquidKit.kt`). Pengecualian: sentakan cepat tidak menghapus akun.
- 24 Des, Maliq: deretan tetes di Aktivitas butuh penanda hari supaya jelas hari apa dan mana hari ini.
- 24 Des, Maliq: kerjakan semua sisa permintaan. Gambar pot basah/kering boleh dihemat asal kualitas tidak turun; ukuran aplikasi masih kecil jadi kualitas boleh ditambah, performa tetap dijaga. Akun (profil, pengaturan, dompet, daftar menu) masih terasa bawaan: buat premium. Gimmick sudah cukup; tambahan hanya bila berguna.

- 24 Des, Maliq: dompet memakai konsep kartu dari aplikasi keuangan atau kripto; alat di Akun jangan berupa pot lagi karena mengulang Hari ini dan Aktivitas (teguran kedua, pertama kali di log rak pot); cari acuan dulu, elegan, premium, fluid, interaktif. Usulan: kartu porselen di saku kulit yang bisa ditarik (`kartu.py`), dan alat Tane yang membuka lapisannya (`alat.py`). Disetujui Maliq 24 Des.
  - Hasil: `SinarCard.kt` (kartu bisa dibalik, `SinarPocket` di Akun), `ToolStage.kt` (alat terbuka jadi tujuh bagian, digeser ke samping atau diketuk). Rak pot, tumpukan koin, dan koin putar dihapus. Render ulang: `alat.sh`, lalu `kemas_alat.py`.
- 24 Des, Maliq: perbarui README sekalian, fotonya belum diganti dengan tampilan terbaru.
- 24 Des, Maliq: dompet terlalu kecil dan biasanya ada di atas; alat besar di halaman Akun terlihat maksa. Hasil: Akun hanya punya satu benda besar, kartu di saku paling atas dengan nama pemilik; papan nama hanya di Profil; alat satu baris, dan terbuka jadi tujuh bagian di lembar alat yang dipilih.