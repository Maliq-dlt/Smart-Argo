# Tane · pemeriksaan perangkat dan aplikasi

Daftar ini melanjutkan audit 23 November 2026. Riwayat implementasi tersedia di Git. Catat setiap kegagalan uji bangku pada bagian perangkat dengan nomor uji, versi firmware, kondisi, hasil aktual dan hasil pengujian ulang.

## Perangkat

- [ ] Jalankan [uji bangku ESP32](../../../firmware/UJI-BANGKU.md). Pastikan satu titik pengukuran, pasangan kalibrasi, ketepatan waktu, unggahan tertunda dan perpindahan alat tercatat pada unit yang benar.
- [ ] Periksa suplai modul pH dan konsumsi baterai pada rangkaian nyata. Jadwal pH harian saja tidak membuktikan penghematan daya.
- [ ] Bandingkan dua meter INA228 dengan alat pembanding sebelum memakai [bukti energi](../../energy-rewards.md) untuk Sinar.
- [ ] Minta kurator memverifikasi rentang tiap spesies dan konteks pengukuran sebelum menerbitkan [profil](../../profile-curation.md).

## Aplikasi dan layanan

- [ ] Periksa pemindaian QR, aktivasi dan kalibrasi dengan HP dan alat fisik. Verifikasi App Links menggunakan sertifikat rilis sesuai [panduan Android](../../../android/README.md).
- [ ] Periksa tampilan widget dan notifikasi saat data usang, izin ditolak, perangkat terputus dan pemilik keluar.
- [ ] Uji tema, ukuran teks, pengurangan gerak, pemilihan pot, jurnal dan kebun terhubung pada platform sasaran. Ikuti [panduan iOS](../../../ios/README.md) untuk layar terkunci dan Live Activity.
- [ ] Pastikan satu penjadwal aktif, email sampai ke kotak masuk dan proses penghapusan akun berjalan sesuai [kontrak perawatan](../../sensor-care-api.md). Cocokkan [Data safety](../../play-data-safety.md) dengan APK yang diajukan.

Tandai hasil per versi dan lingkungan. Kotak kosong berarti bukti untuk lingkungan yang diperiksa masih perlu dilampirkan.
