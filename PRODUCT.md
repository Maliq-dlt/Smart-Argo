# Tane

**Amati. Pahami. Rawat.**

Tane membantu pemilik tanaman pot dan kebun kecil menentukan tindakan hari ini. Dari satu pot, pengguna bisa memeriksa kondisi tanah, menelusuri perubahan setelah perawatan, lalu memutuskan apakah perlu menyiram atau menunggu.

## Alur utama

| Layar | Yang bisa dilakukan |
| --- | --- |
| Hari ini | Lihat pot yang perlu diperiksa lebih dahulu, buka kelompok lokasi dan pilih tanaman. Tombol tambah terpisah dari tiga tab utama. |
| Detail tanaman | Periksa waktu bacaan, kelembapan, suhu tanah, pH dan dasar saran. Catat perawatan sesuai tindakan yang benar-benar dilakukan. |
| Aktivitas | Baca tren sensor dan jurnal, bandingkan periode dan simpan data. Ekspor tujuh hari di web memakai data layar. [Ekspor akun](docs/care-history-api.md) memakai sesi pemilik. |
| Akun | Kelola profil, tampilan, keamanan, peringatan dan perangkat. Dompet Sinar menampilkan saldo serta ringkasan energi. |

## Data dan batas produk

- **Latihan.** Pilih **Coba tanpa akun** di demo untuk mempelajari alur dengan data contoh. Saldo latihan tidak dapat ditukar. Build web live memerlukan akun.
- **Kebun terhubung.** Web, [Android](android/README.md) dan [iOS](ios/README.md) memakai kontrak Supabase. Dukungan setiap klien dan hasil uji perangkat dicatat terpisah. Riwayat tetap mengikuti penempatan alat dan siklus tanaman.
- **Sensor.** Satu [node ESP32](firmware/README.md) mengukur satu titik. Telemetri v2 bertanda tangan memisahkan nilai valid, gagal dan tidak diukur. Tampilkan usia bacaan dan celah data. [Uji bangku](firmware/UJI-BANGKU.md) diperlukan sebelum menilai akurasi alat.
- **Saran.** Aturan memakai profil tanaman atau pola pot sendiri. Tanpa acuan yang cukup, tunjukkan proses belajar. Penjelasan AI bersifat opsional. Pengguna yang melakukan perawatan.
- **Sinar.** [Kebijakan energi](docs/energy-rewards.md) mengatur kredit dari bukti meter, batas harian dan penukaran hadiah. Sinar tercatat sebagai poin internal. Konversi ke mata uang dan penerbitan token di blockchain masih berupa rencana.

## Bahasa dan interaksi

Nagi memandu tindakan. Ritsu membantu membaca data dan air. Ekspresi keduanya harus selaras dengan bacaan dan tetap disertai teks. Gunakan bahasa Indonesia yang tenang, waktu pengukuran yang jelas dan satu tindakan utama per konteks.

Landing memperkenalkan satu pot melalui cerita visual. Di dalam aplikasi, pertahankan posisi dan fokus saat berganti tab. Sediakan kontrol yang dapat digunakan dengan keyboard, teks yang terbaca pada layar kecil, tema terang dan gelap, serta **Tanpa animasi**. Semua informasi penting tetap tersedia saat gerak dikurangi.

Lihat [cara menjalankan dan menguji Tane](README.md) serta [kontrak perawatan](docs/sensor-care-api.md).
