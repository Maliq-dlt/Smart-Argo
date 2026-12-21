# Tane Android v0.2.11

Tipografi **Full Geist** ala aplikasi Apple Swiss dan **100 % Native Event-Driven OS Island** — nol kapsul palsu, nol dobel, nol ganggu di latar belakang.

### Yang baru

- **Tipografi Full Geist (Android & Web).** Seluruh judul, teks antarmuka, widget layar utama, dan angka metrik/Dompet Sinar (`tabular-nums`) beralih ke Vercel **Geist** (SIL OFL 1.1) sehingga angka besar seperti kelembapan, suhu, pH, dan saldo tampil tajam tanpa goyang saat bergulir.
- **100 % Native Event-Driven OS Island.** Kapsul tempelan di dalam aplikasi (`ShellIsland`) dihapus total agar tidak lagi menumpuk di belakang HyperIsland OS atau macet saat diketuk.
  - **Diam total saat tenang:** tidak ada notifikasi permanen yang menempel di bilah atas saat kebun aman, dan tidak pernah bertabrakan dengan Hotspot atau YouTube Music.
  - **Kartu native kaya ala pemutar musik:** saat kejadian baru tiba (di luar maupun di dalam aplikasi), OS memunculkan Island resmi dengan gambar render pot 3D, bar kelembapan 3 zona warna (`Notification.ProgressStyle` Android 16), tombol **"Sudah disiram"** & **"Tutup"**, lalu menutup otomatis (`setTimeoutAfter`).
  - **Lintas merek Android:** satu standar resmi Android 16 Live Updates + extra HyperOS, mendukung Xiaomi HyperIsland, Samsung Now Bar, OPPO Live Alerts, vivo Origin Island, dan Pixel (dengan fallback notifikasi modern pada Android 8–15).
- **Uji kabar island.** Tombol baru di Akun › Tampilan untuk menguji tampilan Island asli OS secara langsung selama 10 detik.
- **Perbaikan stabilitas perkenalan.** Memperbaiki pembulatan float 1-ULP pada batas kamera perkenalan (`Introduction.kt`) yang dapat memicu galat `coerceIn` pada tinggi panggung tertentu.

### Pemasangan

Unduh **tane-v0.2.11.apk** untuk Android 8.0 atau lebih baru. Jika memakai v0.2.10 dari GitHub Releases, pasang langsung sebagai pembaruan tanpa menghapus aplikasi lama. Paket dan sertifikat rilisnya sama.

### Pengujian

Semua 291 tes Android lulus dan 372 tes web + lint + typecheck + build lulus. Lint debug mencatat 45 peringatan (0 galat) dan lint rilis mencatat 42 peringatan (0 galat). Uji di emulator Android 15 memverifikasi tipografi Full Geist (terang dan gelap), ketiadaan kapsul palsu di dalam aplikasi, serta pengiriman notifikasi native dari tombol "Uji kabar island".

Belum diuji: Android 11 (API 30) dan HP fisik lintas merek (Xiaomi HyperOS 3, Samsung One UI 8, OPPO ColorOS 16, vivo OriginOS 6).

![Tane Android](images/android.webp)
