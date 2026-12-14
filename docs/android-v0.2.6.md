# Tane Android v0.2.6

Tane Android v0.2.6 membawa Dompet Sinar baru, kalender siram setahun dan kabar di sekitar kamera yang lebih mudah diketuk.

- **Dompet Sinar** tampil seperti dompet kripto: saldo besar, grafik 7 dan 30 hari, serta tombol bulat Tukar, Riwayat, Energi dan Banding. Saat Sinar baru masuk, titik cahaya mengalir ke saldo.
- **Kalender siram setahun** di Detail menunjukkan hari-hari pot disiram.
- **Kabar di sekitar kamera** memakai kapsul selebar tetap yang bisa diketuk di bagian mana pun. Beberapa kabar menumpuk dan terbuka menjadi daftar. Pada HP berkamera lubang di tengah, kapsul tersambung halus ke kamera.
- Mode latihan memberi bacaan baru tiap 10 detik, jadi pot contoh bisa meminta air sendiri.

### Perbaikan

- Urungkan siram tidak lagi membuka tumpukan kabar dengan sendirinya. Ketukan di luar kabar menutupnya.
- Verifikasi Turnstile bisa dicoba lagi setelah 20 detik.
- Tangkapan layar Dompet hanya dikunci untuk akun asli, bukan mode latihan.
- Penggabungan dengan v0.2.5 menjaga alur pemilik, verifikasi ulang, sumber jawaban Nagi dan Ritsu, serta nilai suhu tanah pada pemberitahuan.

### Pemasangan

Unduh **tane-v0.2.6.apk** untuk Android 8.0 atau lebih baru. Jika sudah memakai v0.2.5 dari GitHub Releases, pasang langsung sebagai pembaruan. Paket ini memakai identitas aplikasi dan sertifikat rilis yang sama.

### Pengujian

244 tes Android lulus tanpa tes dilewati. Lint debug dan release tidak melaporkan galat. Fitur di atas diuji per bagian di emulator Android 15 sebelum digabung. Build rilis ini belum diuji ulang di emulator maupun HP fisik. Target 60 fps dan kamera lubang tengah masih perlu dicek di HP fisik.

Rilis ini hanya menyertakan aplikasi Android. Pengembangan dibantu Claude dan OpenAI Codex.

![Tane Android](images/android.webp)
