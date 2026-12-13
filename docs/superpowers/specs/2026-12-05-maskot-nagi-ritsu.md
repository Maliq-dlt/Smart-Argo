# Tane · Nagi dan Ritsu

Nagi memandu tindakan, Ritsu menjelaskan data dan air. Keduanya hadir di [web](../../../src/components/tane/Mascots.tsx), [Android](../../../android/app/src/main/java/id/smartagro/app/Mascots.kt) dan [iOS](../../../ios/App/Sources/MascotViews.swift). Interaksi rinci berikut mendokumentasikan rancangan 5 Desember. Periksa dukungan tiap platform pada implementasinya.

## Identitas visual
- Nama produk **Tane** (種, "benih").
- Ikon aplikasi **Caping**.
- Nagi disetujui. Ritsu dibuat penuh air: tetesan dengan dua mata, tanpa jendela wajah.
- Sumber gambar: `design-previews/brand-2026-12-05/` (`index.html`, `v2.html`); ikon dan tanda dihasilkan `android/tools/brand_icon.py`.

Prinsip: makro dulu, mikro belakangan. Bagian 1–4 adalah fondasi. Bagian 5–7 adalah fitur mikro yang dikerjakan setelah fondasi stabil.

## 1. Peran

| | Nagi 凪 (tenang) | Ritsu 律 (irama) |
| --- | --- | --- |
| Wujud | Wajah gelap bercaping, tunas di pucuk | Tetes air, dua mata |
| Tugasnya | Tindakan: kapan siram, sudah disiram, pot sehat | Data: ritme tanah, grafik, cuaca, hujan |
| Rumahnya | Hari ini, pengingat, notifikasi, ikon aplikasi | Aktivitas, grafik, prakiraan |

Aturan:
- Satu layar, satu maskot yang "bicara".
- Keduanya muncul bersama hanya di momen besar (bagian 3), supaya tetap terasa istimewa.
- Banyak aplikasi besar memakai satu maskot, tetapi dua maskot berhasil kalau perannya tidak tumpang tindih. Contohnya karakter Duolingo atau LINE Friends.

## 2. Layar masuk

- **Welcome (berdua).** Ini satu-satunya layar perkenalan.
  - Nagi berdiri di depan.
  - Ritsu turun sebagai tetesan dari atas sekali saat layar tampil, lalu duduk di samping Nagi.
- **Sheet masuk/daftar (hanya Nagi).** Nagi ikut naik di tepi sheet, seperti sekarang. Ritsu tetap di Welcome dan memudar di belakang.
  - Saat mengetik sandi, Nagi menarik capingnya menutupi mata. Ini ekspresi "mata tertutup" yang alami.
  - Saat sandi ditampilkan, Nagi mengangkat tepi caping untuk mengintip.
  - Saat gagal masuk, Nagi tampak khawatir. Saat berhasil, Nagi menjadi pot di kartu fokus (animasi khas 2).

## 3. Momen berdua

1. **Perkenalan** di Welcome.
2. **Pot pertama tersambung.** Ritsu "masuk" ke tanah pot, dan Nagi menyambut.
3. **"Hujan akan datang, tidak perlu siram."** Ritsu membawa kabar, lalu Nagi menyimpan gemborannya.
4. **Tonggak:** 7 hari sehat berturut-turut, ulang tahun pot, dan panen.

## 4. Ekspresi dan pose dasar

- **Ekspresi:** netral, senang, sedih, mata tertutup, kaget, memperhatikan (mata melirik), khawatir, mengedip.
- **Pose:** tidur, meregang, berteduh, mengecil.
- **Cara menggambar:** semuanya digambar dengan kode (Compose Canvas). Bentuk dasarnya sama dengan lembar merek, lalu mata, caping, dan badannya diatur dengan parameter.
  - Keuntungannya: 60 fps, ukuran APK kecil, otomatis mengikuti mode gelap, dan antarekspresi bisa berpindah halus.
  - Frame PNG dari ChatGPT tidak diperlukan. Frame PNG berat, tidak bisa berganti warna di mode gelap, dan patah-patah saat diselingi.

## 5. Siklus (mikro)

Data diambil dari cuaca nyata (Fase 8) dan bacaan pot. Musim hanya dipakai sebagai cadangan bila prakiraan tidak tersedia: hujan Nov–Mar, kemarau Apr–Okt.

| Keadaan | Yang memimpin di Hari ini | Pose |
| --- | --- | --- |
| Hujan atau prakiraan hujan hari ini | Ritsu | Nagi berteduh di bawah capingnya |
| Panas terik (≥ batas panas acuan) | Nagi | Caping jadi peneduh. Ritsu sedikit mengecil, lalu pulih sore hari |
| Malam | Keduanya | Tidur (mata tertutup). Ketukan membangunkan perlahan |
| Pertama kali dibuka hari itu, pagi | Nagi | Meregang sekali |
| Pot kering | Nagi | Khawatir |
| Pot terlalu basah | Ritsu | Kikuk ("kebanyakan") |

## 6. Sentuhan (mikro)

Maskot bisa disentuh seperti peliharaan digital:
- **Ketuk:** bereaksi senang, terangkat sedikit tanpa memantul.
- **Ketuk dua kali:** Nagi memutar capingnya, Ritsu beriak.
- **Tekan lama lalu seret:** maskot terangkat dan mengikuti jari dengan tahanan yang makin besar. Matanya mengikuti jari.
- **Lepas:** maskot meluncur pulang dengan pegas teredam kritis. Tidak pernah melewati titik diam, jadi tidak ada pantulan.
- **Tanpa gerak diam yang berulang terus.** Maskot hanya bergerak sebagai respons atau sekali saat layar tampil. Ini mengikuti aturan tanpa kedip dan pantulan, dan juga hemat baterai.
- **Mode kurangi gerak:** reaksi diganti perubahan ekspresi saja, tanpa perpindahan.

## 7. Obrolan (mikro, rencana)

Ketuk maskot untuk membuka sheet "Tanya Nagi" (di Hari ini) atau "Tanya Ritsu" (di Aktivitas). Sheet berisi pertanyaan cepat:
- "Perlu disiram?"
- "Kemarin bagaimana?"
- "Besok hujan?"
- "Bagaimana perkembangannya?"

Pengerjaan dibagi dua tahap:
- **Tahap 1, tanpa AI.** Jawaban disusun dari data yang sudah ada: acuan dan `evaluate`, riwayat 24 jam dan 7 hari, catatan siram, dan prakiraan cuaca. Hasilnya cepat, tidak mengarang, dan tidak menambah biaya.
- **Tahap 2, opsional.** Pertanyaan bebas dijawab model bahasa lewat fungsi backend.
  - Model hanya boleh memakai data pot itu.
  - Biayanya dibatasi.
  - Tahap ini butuh izin untuk perubahan cloud dan kunci API.

## Urutan kerja

1. Nama, ikon, dan tanda merek (selesai 2026-12-05).
2. Memindahkan Nagi dan Ritsu ke Compose dengan ekspresi dan pose dasar (bagian 4), menggantikan maskot lama.
3. Welcome berdua dan login dengan Nagi (bagian 2).
4. Siklus cuaca (bagian 5).
5. Sentuhan lanjutan (bagian 6).
6. Obrolan tahap 1 (bagian 7).
