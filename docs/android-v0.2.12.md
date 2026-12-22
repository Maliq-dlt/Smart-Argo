# Tane Android v0.2.12

Tane terasa lebih seperti aplikasi premium: lebih cepat dibuka, bisa ditarik dan diusap kembali di mana saja, bersuara rekaman asli, dan merayakan kebiasaan merawat tanaman.

### Yang baru

- **Hari merawat berturut-turut.** Kapsul kecil di Hari ini menghitung berapa hari berturut-turut kamu merawat tanaman. Saat pertama kali mencapai 3, 7 dan 30 hari, lencana tunas, daun atau bunga berbalik pelan, Nagi ikut senang, dan ada suara serta getar perayaan.
- **Rekap bulanan.** Kartu "Rekap {bulan}" di Aktivitas membuka cerita empat halaman: jumlah hari merawat dan siram, pot yang paling sering dirawat, rekor hari beruntun, dan kalimat penyemangat. Ketuk kiri atau kanan untuk pindah halaman, tahan untuk jeda, geser turun untuk menutup.
- **Suara rekaman asli.** Nada buatan diganti 11 rekaman pendek dari Freesound (CC0 dan CC BY) untuk ketuk, tik penggaris, buka, tutup, tarik, siram, riak, berhasil, senang, khawatir dan perayaan. Kreditnya ada di Akun › Tentang Tane.
- **Penggaris air.** Takaran siram dipilih dengan menggeser penggaris (25 mL sampai 100 L) di Aktivitas dan di Rincian pot, atau diketik langsung.
- **Tarik untuk memperbarui** di Hari ini, dan **geser kembali** yang mengikuti jari di semua lembar dan layar.
- **Getar yang seragam:** hanya saat memilih, berhasil, ditolak, atau mencapai batas.
- **Nagi dan Ritsu bereaksi** pada keadaan kebun saat diketuk: sedih bila ada pot kering, senang bila semua pas.
- **Keadaan kosong, luring dan galat yang ramah** di semua layar, dengan gambar baru bergaya render tanaman dan satu tombol aksi.
- **Lebih cepat dibuka.** Baseline Profile hasil rekaman (23.718 aturan) ikut terpasang di APK.
- Mode latihan memakai riwayat contoh, jadi tamu juga bisa melihat hari beruntun dan rekap.

### Pemasangan

Unduh **tane-v0.2.12.apk** untuk Android 8.0 atau lebih baru. Jika memakai v0.2.11 dari GitHub Releases, pasang langsung sebagai pembaruan tanpa menghapus aplikasi lama. Paket dan sertifikat rilisnya sama.

### Pengujian

Semua 307 tes Android lulus. Lint debug mencatat 47 peringatan (0 galat) dan lint rilis 43 peringatan (0 galat). Di emulator Android 15 (412 dan 360 dp, terang dan gelap, teks 200 %) diperiksa: penggaris air, geser kembali, tarik untuk memperbarui, perayaan 3 hari, rekap bulanan, dan kapsul hari beruntun. Rekaman gerak lolos pemeriksaan tanpa pantulan, kedip atau kilatan.

Belum diuji: bunyi suara, getar dan kelancaran di HP fisik, Android 11 (API 30), serta TalkBack langsung.

![Tane Android](images/android.webp)
