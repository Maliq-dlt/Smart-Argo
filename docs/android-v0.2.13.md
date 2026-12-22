# Tane Android v0.2.13

Perbaikan setelah v0.2.12: scroll Hari ini kembali mulus dan suara antarmuka benar-benar terdengar.

### Perbaikan

- **Scroll Hari ini tidak lagi tersendat.** Sejak tarik-untuk-memperbarui ditambahkan, setiap geseran berhenti sekitar 0,3 detik sebelum daftar meluncur. Sekarang daftar langsung meluncur begitu jari dilepas.
- **Suara antarmuka terdengar.** Suara kini mengikuti volume media HP, bukan "suara sistem" yang di banyak HP ikut pengaturan suara sentuh dan nyaris tak terdengar.
- **Diam saat HP sedang tenang.** Tidak ada suara ketika HP dalam mode senyap, getar, atau Jangan Ganggu.
- **Sakelar Suara** baru di Akun › Tampilan untuk mematikan suara aplikasi.

### Pemasangan

Unduh **tane-v0.2.13.apk** untuk Android 8.0 atau lebih baru. Jika memakai v0.2.12 dari GitHub Releases, pasang langsung sebagai pembaruan tanpa menghapus aplikasi lama. Paket dan sertifikat rilisnya sama.

### Pengujian

Semua 309 tes Android lulus, lint 0 galat. Tes baru memastikan penarik yang diam tidak menahan luncuran daftar, dan suara diam saat senyap, getar, atau Jangan Ganggu. Di emulator Android 15, sistem audio mencatat suara aplikasi diputar lewat jalur media.

Belum diuji: rasa scroll dan bunyi suara di HP fisik.

![Tane Android](images/android.webp)
