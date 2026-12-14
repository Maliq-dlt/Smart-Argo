# Tane Android v0.2.8

Pada HP dengan satu lubang kamera di tengah atas, kapsul kabar kini mengikuti posisi kamera saat layar tegak. Jika kamera berada di sudut, poni layar lebar, atau posisi kamera tidak terbaca, kapsul tetap muncul di bawah bilah status.

### Menyesuaikan posisi

1. Buka **Akun → Tampilan** dan aktifkan **Kabar di sekitar kamera**.
2. Pada layar yang mendukungnya, **Sejajarkan dengan kamera** aktif secara bawaan. Ketuk **Naik** atau **Turun** hingga posisi pas. Tane menyimpan pilihan di HP, hingga enam langkah ke tiap arah.
3. Ketuk **Atur ulang** untuk kembali ke posisi otomatis. Untuk membuka kabar, ketuk garis di bawah kamera.

Kapsul tampil di dalam Tane. Pengaturan ini tidak mengubah bilah status aplikasi lain.

### Pemasangan

Unduh **tane-v0.2.8.apk** untuk Android 8.0 atau lebih baru. Jika memakai v0.2.7 dari GitHub Releases, pasang langsung sebagai pembaruan tanpa menghapus aplikasi lama.

### Pengujian

Pembaruan dari APK GitHub v0.2.7 ke v0.2.8 berhasil di emulator Android 15. Keduanya memakai paket dan sertifikat rilis yang sama. Pada layar 1080 × 2400 dengan simulasi lubang kamera di tengah, pusat kapsul yang sebelumnya 70 piksel di bawah pusat kamera kini sejajar. Ketukan pada garis di bawah kamera membuka kabar. Posisi di HP fisik belum diuji.

Seluruh 246 tes Android lulus. Lint debug dan release masing-masing mencatat 36 peringatan tanpa galat.

![Tane Android](images/android.webp)
