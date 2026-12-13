# Sistem kerja tim Tane

Panduan ini mempertahankan pembagian peran dan alur review yang disusun tim pada September 2026. Gunakan [panduan produk](../PRODUCT.md) untuk cakupan fitur dan [panduan implementasi](IMPLEMENTATION_PHASES.md) untuk menyiapkan lingkungan. Jadwal demo tiga minggu pada rencana awal sudah berlalu.

## 1 Cakupan produk dan bukti

| Bagian | Acuan kerja dan bukti yang diperlukan |
| --- | --- |
| Aplikasi | Hari ini, detail pot, Aktivitas dan Akun. Periksa kondisi latihan dan akun terhubung secara terpisah di web, [Android](../android/README.md) dan [iOS](../ios/README.md). |
| Perawatan | Cocokkan [bacaan, saran](sensor-care-api.md) dan [jurnal](care-history-api.md) dengan waktu pengukuran, pemilik, lokasi dan siklus tanaman. |
| IoT | Satu ESP32 per titik ukur, kelembapan, suhu tanah dan pH. Periksa [paket v2](telemetry-v2.md) serta [uji bangku](../firmware/UJI-BANGKU.md) sebelum menyimpulkan akurasi. |
| Penjelasan | Uji penjelasan aturan saat model eksternal tidak tersedia. Catat pengujian model nyata secara terpisah. |
| Energi | [Sinar](energy-rewards.md) mengikuti kebijakan dan bukti meter. Periksa saldo, reservasi dan penukaran. Jangan menjanjikan nilai uang atau transaksi blockchain yang belum dikonfirmasi. |

## 2 Pembagian peran

| Anggota | Tanggung jawab | Hasil yang dimiliki | Batas peran |
| --- | --- | --- | --- |
| Malik — Project Lead dan AI/blockchain | Prioritas, scope, biaya, kriteria demo; perilaku AI dan alur pencatatan blockchain. | Backlog berprioritas, prompt/evaluasi model, bukti transaksi, keputusan rilis. | Tidak memberi tugas frontend/backend di luar koordinasi Noval; tidak menyetujui kode sendiri. |
| Noval — Technical Lead dan integrasi | Memecah pekerjaan teknis, menyepakati kontrak, review PR, membantu hambatan, menjaga build. | Onboarding, pemeriksaan otomatis, integrasi lintas modul dan build demo. | Bukan pelaksana utama seluruh frontend/backend. Menangani sambungan modul dan masalah sulit. |
| Yola — Penghubung klien, penerimaan pengguna, persiapan IoT | Menggali kebutuhan, menyusun UAT, memeriksa hasil, menyiapkan spesifikasi sensor. | Catatan kebutuhan, hasil uji pengguna, BOM/datasheet dan rencana kalibrasi. | Tidak menjanjikan fitur/tanggal sebelum disetujui Malik. Tanpa perangkat, fokus kebutuhan serta pengujian. |
| Fransisco — Frontend Developer | Tampilan, interaksi AI/bukti, loading/error, responsivitas dan aksesibilitas. | Komponen terhubung ke data/API nyata dan bukti uji browser. | Memiliki UI; perubahan kontrak API/aturan dibahas dengan Teofilus dan Noval. |
| Teofilus — Backend Developer dan dokumentasi sistem | API demo, validasi, sambungan server ke model, metadata bukti, use case dan diagram. | Endpoint berjalan, tes API, kontrak dan diagram sesuai kode. | Memiliki backend; tidak dibebani seluruh dokumentasi tim atau firmware. |

Pemilik modul menulis catatan modulnya. Teofilus menyatukan diagram, bukan menulis semuanya. Setelah perangkat tersedia, Yola memiliki pekerjaan firmware/perangkat dengan pendampingan Noval.

Review: kode Malik ditinjau Noval; kode Noval ditinjau Malik; kode Fransisco dan Teofilus ditinjau Noval, dengan Malik sebagai cadangan sesuai kemampuan. Yola memeriksa penerimaan pengguna. Review tambahan hanya untuk perubahan batas modul atau risiko khusus.

## 3 Koordinasi dan persetujuan

Codex, Claude dan Antigravity menggunakan [laporan teknis 12 Desember 2026](2026-12-12-keamanan-asisten-cuaca.md) untuk mencocokkan status asisten, cuaca dan keamanan. Tambahkan hasil baru dengan tanggal, pelaksana, berkas, perintah, hasil dan batas pengujian. Pisahkan rencana, implementasi lokal dan bukti penerapan.

1. Yola mencatat kebutuhan klien di Trello: masalah pengguna, contoh penggunaan, kriteria penerimaan. Semua anggota boleh mengusulkan kartu.
2. Malik menetapkan prioritas dan batas hasil. Masukan baru tidak otomatis menjadi komitmen minggu berjalan.
3. Noval bersama pelaksana menentukan pendekatan, dependensi, satu pemilik dan satu reviewer. Pecah tugas menjadi maksimum 3 jam kerja fokus per kartu.
4. Pemilik mengambil kartu Ready, mengerjakan cabang Git, menjalankan pemeriksaan dan melampirkan PR/hasil.
5. Reviewer memeriksa kode, kriteria dan bukti. Perbaikan kembali ke pemilik; tidak ada review mandiri.
6. Yola menguji pekerjaan yang menyentuh alur pengguna. Pekerjaan teknis internal cukup dibuktikan kepada reviewer sesuai kriteria kartu.
7. Noval menggabungkan kode yang disetujui dan menyiapkan build. Pemilik memindahkan kartu ke Done setelah bukti lengkap. Malik menyetujui milestone/rilis; klien memberi penerimaan melalui Yola.

| Keputusan | Penentu akhir | Masukan |
| --- | --- | --- |
| Prioritas, scope, tanggal, biaya | Malik | Yola untuk klien; Noval untuk kapasitas teknis |
| Kontrak API, struktur kode, integrasi | Noval | Pemilik modul terkait |
| Lulus review kode | Reviewer selain penulis | Tes dan kriteria kartu |
| Lulus kriteria pengguna | Yola | Kebutuhan yang disepakati dan bukti UAT |
| Rilis/demo publik | Malik | Build Noval dan penerimaan Yola |

Umumkan slot review tiap minggu. Target jawaban paling lambat satu hari kerja setelah slot review yang disepakati, bukan kewajiban selalu online. Terhambat lebih dari 30 menit kerja aktif: tulis masalah, percobaan dan bantuan yang dibutuhkan. Noval menangani hambatan teknis; Malik menangani lingkup, akses dan biaya.

Jika estimasi meleset, pecah hasil atau tukar prioritas. AI dan blockchain tetap wajib; kurangi kosmetik, jumlah variasi atau hosting publik lebih dahulu.

## 4 Pengaturan Trello

Gunakan satu board Tane untuk produk, kode, dokumentasi dan IoT. Cantumkan tautan repositori, kriteria rilis dan keputusan yang berlaku di deskripsi board.

| List | Aturan |
| --- | --- |
| Inbox / Backlog | Ide dan pekerjaan nanti; belum dijanjikan. |
| Ready minggu ini | Kriteria, pemilik/reviewer, dependensi dan kapasitas sudah jelas; prioritas tertinggi di atas. |
| Doing | Maksimum satu kartu per orang dan tiga kartu aktif untuk tim. Anggota lain dapat review, uji atau menyelesaikan kebutuhan. |
| Review | Ada hasil/PR dan cara uji; maksimum dua kartu. Kosongkan antrean sebelum mengambil fitur baru. |
| Uji / Demo | Lolos review, menunggu uji pengguna/integrasi; maksimum dua kartu. |
| Done | Kriteria dan bukti lengkap; kode sudah digabungkan. |

Terhambat: kartu tetap pada status asal, tambah label `BLOCKED`, penyebab, pemilik penyelesaian dan waktu pemeriksaan berikutnya.

Label: `Frontend`, `Backend`, `AI`, `Blockchain`, `IoT`, `Dokumen`, `Bug`, `BLOCKED`. Gunakan teks selain warna. Prioritas pada judul: `P0` demo berhenti/secret bocor/data hilang; `P1` syarat wajib demo; `P2` tambahan. Format judul: `[W2-03][P1][AI] Penjelasan rekomendasi dari model`.

Satu member Trello menjadi pemilik; reviewer tertulis dalam deskripsi. Checklist, komentar, lampiran dan due date standar cukup; tidak perlu Power-Up atau custom field berbayar.

### Template kartu

```text
Judul: [W?-??][P1][Area] Hasil yang harus terlihat
Tujuan pengguna:
Pemilik:
Reviewer:
Penguji penerimaan:
Estimasi fokus: ... jam, maksimum 3 jam
Slot kerja / tenggat:
Dependensi: tautan kartu, atau tidak ada

Cakupan:
Kriteria penerimaan yang dapat diuji:
1.
2.
3.
Cara verifikasi:
Bukti: PR / berkas / tangkapan layar / log / transaksi
Batas atau risiko:

[ ] Input/dependensi siap
[ ] Kriteria terpenuhi
[ ] Kasus gagal relevan diuji
[ ] Review selain penulis selesai
[ ] Kontrak/dokumen sesuai perubahan
[ ] Bukti penerimaan terlampir

Jika terhambat: masalah / percobaan / bantuan siapa / kapan diperiksa
```

## 5 Tools minimum

| Kebutuhan | Pilihan | Cara pakai |
| --- | --- | --- |
| Tugas | Trello gratis | Sumber status dan prioritas; hindari backlog ganda. |
| Komunikasi | Satu grup WhatsApp; Google Meet | Keputusan penting diringkas pada kartu. Tidak perlu Slack/Discord sekaligus. |
| Desain | Figma Starter atau Penpot | Satu berkas perubahan UI; gunakan komponen aplikasi yang sudah ada. |
| Dokumentasi | Markdown di Git; Google Drive/Docs untuk klien | Satu dokumen acuan dan log keputusan. Versi lama diberi status arsip melalui indeks, tidak dihapus. |
| Diagram | Mermaid atau diagrams.net | Use case dan satu diagram alur data; semua pemilik memvalidasi bagiannya. |
| Kode | GitHub, VS Code; GitHub Desktop opsional | Cabang singkat, PR kecil, satu persetujuan sebelum merge. Kuota Actions/aturan cabang mengikuti paket repositori. |
| Pemeriksaan | Node test runner, ESLint, TypeScript, Vite | Ikuti [perintah pengujian](../README.md#testing) sesuai bagian yang berubah. |
| API | `curl.exe` atau Hoppscotch | Contoh request tanpa secret; Postman berbayar tidak diperlukan. |
| UI | Browser, DevTools, skrip Playwright yang sudah ada | Uji keyboard, ponsel, error dan pemulihan. Dokumentasikan instalasi Playwright agar tidak bergantung runtime satu orang. |
| AI | Satu API model | Pilih akses yang benar-benar tersedia, tetapkan batas biaya dan panggil lewat backend. |
| Bukti transaksi | Wallet uji bila perlu | Bedakan hasil tes lokal, transaksi jaringan uji dan bukti yang masih antre. |
| Demo | Browser, Android, iOS | Catat platform, versi build dan sumber data yang dipakai. |
| Backend | PostgreSQL dan Supabase | Gunakan Docker untuk integrasi lokal. Pisahkan data uji dari akun pengguna. |

## 6 Definisi siap dan selesai

**Ready:** hasil jelas, satu pemilik/reviewer, maksimum 3 jam fokus, dependensi siap, kriteria serta cara uji tertulis. Kartu “buat backend” atau “belajar blockchain” harus dipersempit menjadi hasil yang bisa diperiksa.

**Done:** hasil berjalan, kasus normal/gagal relevan diuji, review selain penulis selesai, kode digabungkan, kontrak/dokumen sesuai dan bukti terlampir. Done kartu berbeda dari persetujuan rilis.

| Area | Pemeriksaan minimum |
| --- | --- |
| Fondasi | Node test, lint, typecheck, build dan parity Python. |
| AI | Model nyata; data basi/pH null/profil belum sah; data berisi instruksi tidak mengubah tugas model; timeout/429; output salah ditolak; tidak ada dosis atau diagnosis. |
| Blockchain | Hash cocok; perubahan satu nilai tidak cocok; jaringan salah; wallet menolak; pending; receipt gagal/tidak ditemukan; verifikasi setelah refresh. |
| UI | Keyboard, layar kecil, label sumber, loading/error; respons AI lama tidak ditempel pada sesi baru. |
| API | Jenis/rentang/ukuran input, origin/metode yang diizinkan, timeout dan pembatasan permintaan; key tidak muncul dalam log/bundle. |
| Data | Snapshot tetap; sumber simulasi dipertahankan; gagal operasi tidak menghapus sesi/bukti lama. |

Sertakan lingkungan, perintah, versi atau commit, hasil dan batas pengujian pada kartu. Uji browser dengan ukuran layar ponsel tetap dicatat sebagai uji browser. Untuk sensor, gunakan hasil pengukuran dan alat pembanding. Simpan kredensial, kunci perangkat dan data pengguna di luar kartu dan repositori.
