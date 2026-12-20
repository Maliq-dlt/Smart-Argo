# Tane Android v0.2.9

Tane kini terasa lebih hidup dan lebih tenang.

### Yang baru

- **Tahan kartu pot untuk mengintip.** Kartunya tertarik sedikit, lalu pratinjau pot dan pilihan Sudah disiram, Sematkan dan Buka pot tumbuh dari kartu itu. Geser jari ke pilihan lalu lepaskan.
- **Satu garis untuk tiga grafik.** Menelusuri grafik Kelembapan di Aktivitas ikut menggerakkan garis di grafik Suhu dan pH, di jam yang sama.
- **Saran yang terlihat sedang disusun.** Lembar "Kenapa?" menampilkan langkah-langkahnya satu per satu.
- **Sambutan untuk alat pertama.** Saat alat pertama mengirim bacaan, ada tanda centang, satu gelombang hijau dan suara pendek. Ini hanya terjadi sekali.
- **Tanpa lingkaran berputar.** Cuaca dan kebun komunitas menampilkan bentuk isinya, lalu datanya muncul perlahan.
- **Baterai bertenaga matahari** ditampilkan sebagai sisa hari, misalnya "± 12 hari lagi".
- **Grafik yang bergerak.** Grafik berubah bentuk saat rentang waktu diganti. Grafik Rincian juga punya langit, bunga kondisi dan koin Sinar.
- **Siram dengan memiringkan pot.** Tarik ke bawah untuk menutup Rincian, dan geser ke samping untuk pindah antarpot.
- Grafik sensor berbentuk tanah, panas dan lakmus. Kebun setahun bisa dibuka, dan siraman bisa dicatat langsung di potnya. Matahari berganti menjadi bulan, dan Nagi bersembunyi di balik tab bar.
- **Privasi layar kunci.** Kabar pot di layar kunci kini hanya tertulis "Tane · Kabar pot". Nama pot baru terlihat setelah HP dibuka.

### Pemasangan

Unduh **tane-v0.2.9.apk** untuk Android 8.0 atau lebih baru. Jika memakai v0.2.8 dari GitHub Releases, pasang langsung sebagai pembaruan tanpa menghapus aplikasi lama. Paket dan sertifikat rilisnya sama.

### Pengujian

Semua 281 tes Android lulus. Lint debug mencatat 44 peringatan, lint rilis 33 peringatan, keduanya tanpa galat. Uji di emulator Android 15 mencakup mode terang dan gelap, lebar 360 dp dengan teks 200 %, serta gerak dikurangi. Audit gerak pada fitur intip dan sambutan alat pertama tidak menemukan pantulan atau kedipan.

Belum diuji: Android 11, HP fisik, serta langkah saran dan baterai dengan akun dan alat asli.

![Tane Android](images/android.webp)
