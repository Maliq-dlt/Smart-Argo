# Tane Android v0.2.14

Rincian kini memperlihatkan isi pot, dan harinya bisa digeser untuk melihat keadaan tanah pada jam sebelumnya.

### Baru

- **Pot yang bisa digeser waktunya.** Di Rincian, tanah di dalam pot terlihat. Geser penanda jam sampai 24 jam ke belakang: air, langit, angka, dan kalimatnya ikut berubah. Cuaca lampau tidak ditebak.
- **Bunga di Aktivitas berbicara dalam jam.** Misalnya "Tanah pas sekitar 9 dari 24 jam". Ketuk satu kelopak untuk melihat jamnya.
- **Pot yang sama di Hari ini dan Rincian.** Kartu utama memakai pot terpotong yang sama.

### Perbaikan

- Pot utama di Hari ini adalah yang paling perlu disiram, dan pot yang butuh perhatian tampil lebih dulu di daftar.
- Pot yang bacaannya meragukan ditulis "Perlu dicek". Aplikasi tidak lagi menyuruh menyiram pot itu. Pot yang terlalu basah tidak lagi dianggap aman.
- "Cukup lembap" berwarna hijau, bukan cokelat. Tombol "Sudah disiram" lebih jelas dan tulisannya tidak bertumpuk saat berganti.
- Nama pot di Aktivitas tidak lagi terpotong. Nagi lebih cepat mundur supaya tulisan tidak tertutup.
- Tombol "Catat siram" utuh di HP dengan tiga tombol navigasi.
- Di mode latihan, jam bacaan mengikuti jam HP, dan jumlah hari merawat tidak lagi turun setelah mencatat siram.

Grafik 24 jam dan 7 hari sekarang dibuka lewat baris Kelembapan di bagian Kondisi.

### Pemasangan

Unduh **tane-v0.2.14.apk** untuk Android 8.0 atau lebih baru. Jika memakai v0.2.13 dari GitHub Releases, pasang langsung sebagai pembaruan tanpa menghapus aplikasi lama. Paket dan sertifikat rilisnya sama.

### Pengujian

Semua 313 tes Android lulus, lint 0 galat. Tampilan Rincian diperiksa di emulator Android 11 dan 15, layar 360 dan 412 dp, mode terang dan gelap, serta teks 200% tanpa animasi.

Belum diuji: rasa geser, kelancaran, dan getaran di HP fisik.
