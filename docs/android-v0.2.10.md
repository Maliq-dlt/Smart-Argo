# Tane Android v0.2.10

Island kembali selalu aktif di dalam aplikasi, dengan komponen Rincian, pemilih tanaman, panduan fase, dan menu Tambah yang jauh lebih halus serta tipografi seragam.

### Yang baru

- **Island selalu tampil di dalam aplikasi.** Kapsul Tane di sekitar kamera depan kembali aktif beserta riak kedatangan saat kabar baru masuk dan pengaturan penyelarasan di Akun › Tampilan. Notifikasi sistem tetap mengawal kabar di luar aplikasi.
- **Tombol siram bergaya *Action button*.** Mengetuk "Sudah disiram" menampilkan centang tergambar dan "Tersiram" selama 380 ms sebelum berubah menjadi "Urungkan", diikuti gelombang sapuan dan suara.
- **Setahun merawat dirombak.** Kisi 53 minggu yang kecil diganti 12 batang bulanan dengan kalender bulanan interaktif yang enak dibaca tanpa lensa ikan.
- **Geser untuk menghapus akun.** Konfirmasi hapus akun kini memakai kontrol geser hingga 85 % (dengan aksi khusus TalkBack) agar tidak terpicu tidak sengaja.
- **Tetes hapus & pil galat kolom isian.** Kolom pencarian dan nama tanaman mendapat tombol hapus berbentuk tetes; kolom email menampilkan pil galat yang memudar otomatis.
- **Penggaris kelembapan di Rincian.** Pita ukur 0–100 % menampilkan rentang Kering, Pas, dan Basah dengan penanda yang meluncur halus.
- **Pemilih spesies bergaya coverflow.** Kartu render tanaman bisa digeser dengan kartu samping yang mengintip, sementara daftar pencarian tetap tersedia.
- **Panduan fase berbentuk akordeon.** Tiap fase tampil sebagai pil yang tumbuh menjadi kartu berisi gambar tanaman di fase tersebut; fase berjalan terbuka otomatis.
- **Menu "+" Tambah *Throw*.** Kaca tombol `+` dilempar menjadi pil lalu mengembang ke menu tindakan, dengan isi yang fokus masuk secara halus.
- **Perbaikan tampilan & penyeragaman font.** Cincin pot terpilih di Aktivitas tidak lagi menembus tombol filter, ubin pot terbuka tanpa kedip, dan seluruh sisa font lama (Inter di Island serta `sans`/Roboto bawaan di tema dan widget) diseragamkan ke General Sans + Fraunces Soft.

### Pemasangan

Unduh **tane-v0.2.10.apk** untuk Android 8.0 atau lebih baru. Jika memakai v0.2.9 dari GitHub Releases, pasang langsung sebagai pembaruan tanpa menghapus aplikasi lama. Paket dan sertifikat rilisnya sama.

### Pengujian

Semua 291 tes Android lulus. Lint debug mencatat 47 peringatan (0 galat) dan lint rilis mencatat 44 peringatan (0 galat). Uji di emulator Android 15 mencakup mode latihan dan akun lokal Docker (menu `+` *Throw*, pemilih spesies coverflow + pencarian, panduan fase akordeon, *Slide to Confirm* hapus akun), mode terang dan gelap, serta lebar 360 dp dengan teks 200 %.

Belum diuji: Android 11 (API 30) dan HP fisik (suara, haptik, TalkBack, posisi kamera tengah).

![Tane Android](images/android.webp)
