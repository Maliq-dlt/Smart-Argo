# Tane · Pemantauan, pemulihan, dan pemeriksaan rilis

13 Desember 2026 WIB · Codex · Cabang `codex/ios-foundation` · Acuan awal `1b0dcd1`

## Checkpoint untuk tim

Maliq mengarahkan Codex ke keamanan backend dan utilitas. Claude menangani UI dan aplikasi mobile. Pertahankan perubahan yang sudah ada di direktori kerja. Cakupan tahap ini meliputi gateway Node, pencatatan Edge, pemeriksaan rilis, dan pemulihan lokal. Tidak ada perubahan pada halaman web, Android, iOS, kredensial aktif, konfigurasi penyedia atau database pengguna.

### Peringatan operasional

[Pencatat HTTP](../supabase/functions/_shared/observability.ts) menghasilkan `security_alert` pada aliran log yang sama dengan `http_request`. Sinyal dihitung per proses atau instans Edge, titik masuk, dan operasi. Satu sinyal yang sama dapat terbit lagi setelah 15 menit. Sinyal lain tetap dapat terbit selama jeda tersebut. Penghitung hanya memuat menit berjalan dan 14 menit sebelumnya. Memulai ulang proses mengosongkan penghitung.

- `access_denied` menghitung respons 401 dan 403, `rate_limited` menghitung 429, `server_errors` menghitung 5xx, dan `aborted` menghitung permintaan terputus.
- [Laporan offline](2026-12-13-security-ops.md) memakai fungsi penghitungan dan ambang yang sama. Laporan menghitung ulang peristiwa HTTP pada rentang waktu tepat yang diminta. Ia melewati baris peringatan agar kejadian tidak terhitung dua kali. Hasil peringatan langsung pada saat kejadian dapat berbeda dari ringkasan di akhir periode.
- Hanya label tetap, hitungan, dan waktu yang keluar pada peringatan. Kegagalan pencatatan tidak mengubah respons bisnis. Tidak ada pesan yang langsung diteruskan ke pihak luar.
- Untuk pengoperasian banyak replika, agregasikan log pada sistem pemantauan yang disetujui. Tinjau akses, retensi, biaya, dan penerima sebelum mengaktifkan pengiriman eksternal. Periksa konfigurasi akses, trafik, jam pengujian dan kesehatan layanan sebelum menafsirkan suatu sinyal.

### Kapasitas gateway

[Pembatas pekerjaan](../scripts/gateway-traffic.mjs) melengkapi kuota per alamat pada [gateway Node](../scripts/backend-gateway.mjs). Batas berlaku lintas koneksi dalam satu proses. Nilai awal dipilih untuk pengujian, belum dikalibrasi dari beban produksi.

| Jenis pekerjaan | Batas serentak |
|---|---:|
| Autentikasi dalam kelompok pembatasan masuk | 24 |
| Penjelasan AI, ekspor dan pemulihan MFA | 8 |
| API lain | 96 |
| Pemeriksaan kesehatan | 4 |

Kuota alamat mengembalikan 429. Bila kapasitas pekerjaan habis, gateway mengembalikan 503 dengan `capacity_busy` dan `Retry-After: 1` tanpa memasukkan permintaan ke antrean. Jalur lain memiliki jatah tersendiri. Slot dikembalikan saat handler selesai atau gagal. Klien sebaiknya menunggu sebelum mencoba lagi dan mempertahankan ID permintaan yang sama untuk operasi yang mendukungnya.

Batas ini berlaku pada pekerjaan gateway hingga penyerahan respons ke Node. Aset statis dan preflight berada di luar perhitungan. Koneksi langsung ke layanan penyedia memiliki kontrol terpisah. Verifikasi cakupan CDN, Auth, REST dan Edge di lingkungan yang tepat. Tidak ada klaim daya tahan DDoS.

## Pemeriksaan rilis

Jalankan dengan Node 24 mutakhir dan CLI OpenSSL pada salinan tepercaya yang memiliki dependensi proyek.

```powershell
node scripts/verify-npm-lock.ts
node scripts/security-release.mjs
```

[Pengujian rilis](../scripts/security-release.mjs) memakai suite yang sudah ada dan mengembalikan kode 1 bila suite gagal, tidak lengkap, dibatalkan, dilewati atau memiliki tes tertunda. Hanya jumlah serta nama suite bermasalah yang dilaporkan. Untuk diagnosis lokal jalankan berkas tes terkait lewat `node --experimental-strip-types --test tests/<nama>.test.ts`.

- [Deploy Pages](../.github/workflows/deploy-pages.yml) memanggil pengujian ini sebelum build publikasi. [Checks](../.github/workflows/checks.yml) menjalankan seluruh tes aplikasi dan memeriksa pemulihan database sementara. [Dockerfile](../Dockerfile) menyalin utilitas yang dibutuhkan oleh pemeriksaan TypeScript dan menjalankan pemeriksaan metadata paket sebelum instalasi.
- `hybridTlsLoopback` berarti tes TLS 1.3 lokal dengan grup hibrida dan tes kompatibilitas lulus. `offlineDualSignature` berarti tes verifikasi Ed25519 dan ML-DSA-65 lokal lulus. Keduanya tidak membuktikan grup TLS yang dinegosiasikan oleh layanan publik, perangkat, atau penyedia AI.

## Peninjauan kredensial dan bukti produksi

[Utilitas peninjauan](../scripts/security-readiness.mjs) membaca JSON dari masukan standar hingga 16 KiB. Gunakan hanya metadata. Jangan memberikan nilai kunci, token, lokasi brankas, identitas pengguna atau hasil ekspor konfigurasi layanan. Untuk memperoleh daftar bukti yang belum disediakan, jalankan perintah berikut.

```powershell
'{"environment":"production"}' | node scripts/security-readiness.mjs production
```

Untuk meninjau catatan setempat, gunakan `Get-Content -Raw -Encoding UTF8 -LiteralPath .tmp/review.json | node scripts/security-readiness.mjs staging`. Nilai `environment` harus sama dengan argumen, yaitu `staging` atau `production`. Setiap entri memakai dua tanggal UTC `checked` dan `due` dengan format `YYYY-MM-DD`. Tanggal pertama menunjukkan pemeriksaan yang benar-benar dilakukan dan tanggal kedua menunjukkan tenggat pemeriksaan ulang yang ditetapkan penanggung jawab.

| Bagian | Nama entri | Bukti untuk dicatat |
|---|---|---|
| `credentials` | `database`, `backend`, `issuer`, `mail`, `ai` | Penanggung jawab sudah meninjau akses, validitas, pemisahan lingkungan dan status rotasi. |
| `checks` | `restore`, `ingress`, `auth`, `alerts` | Pemulihan sudah dilatih, perlindungan tiap layanan ditinjau, konfigurasi autentikasi ditinjau, jalur peringatan sudah diterima operator. Catat tiap kontrol terpisah. |
| `tls` | `website`, `backend`, `provider` | Tambahkan properti `group` dari telemetri negosiasi TLS resmi. Nilai yang dikenali adalah `X25519MLKEM768`, `X25519`, `P-256` dan `P-384`. Bila belum diukur, hilangkan entri tersebut. |

Untuk integrasi nonaktif, hanya `credentials.mail`, `credentials.ai` dan `tls.provider` yang boleh bernilai string `unused`. Dua entri AI harus konsisten. Kode 0 berarti semua catatan yang diberikan sesuai kebijakan tanggal dan cakupan. Kode 1 menandai bukti kurang, kedaluwarsa, akan jatuh tempo dalam tujuh hari, atau penggunaan grup klasik yang perlu ditinjau. Kode 2 menandai masukan tidak valid. Data ini merupakan pernyataan operator. Alat tidak masuk ke dashboard dan tidak mengganti kunci.

[Workflow peninjauan](../.github/workflows/security-review.yml) bisa dipicu manual. Jadwal pilihan pukul 08.23 WIB tiap hari berjalan setelah workflow tersedia di cabang utama dan variabel repositori `TANE_SECURITY_REVIEW_ENABLED` bernilai `true`. Gunakan `TANE_SECURITY_REVIEW_METADATA` khusus JSON metadata produksi di atas. Variabel biasa dapat muncul di log GitHub Actions. Batasi akses. Hasil yang memerlukan peninjauan menandai job gagal. Pengiriman notifikasi bergantung pada pengaturan GitHub. Jadwal belum diaktifkan oleh Codex.

### Prosedur rotasi dan pemulihan

1. Tentukan penanggung jawab dan lingkungan. Inventarisasi layanan yang memakai kunci di pengelola rahasia resmi. Catat alasan, waktu dan ruang lingkup insiden tanpa menyalin nilai rahasia.
2. Jika ada dugaan kebocoran, gunakan mekanisme pencabutan penyedia dan batasi akses terdampak segera. Bila perlu, hentikan integrasi opsional sementara. Jangan mengembalikan kunci yang dicurigai bocor.
3. Untuk rotasi terencana, siapkan versi baru di penyedia. Gunakan masa transisi sesuai kemampuan layanan. Uji di staging dengan data sintetis dan distribusikan hanya ke layanan yang memerlukan akses. Untuk penerbit perangkat ikuti prosedur pin kunci publik di [panduan migrasi](security-rollout.md).
4. Periksa operasi sah dan pantau perubahan 401, 403, 429 dan 5xx. Setelah migrasi terkonfirmasi, cabut versi terdahulu melalui penyedia. Jika ada masalah, kembalikan konfigurasi aplikasi ke versi yang diketahui berfungsi dengan kunci yang masih aman. Catat bukti pemeriksaan dan tenggat baru setelah verifikasi.
5. Jika data perlu dipulihkan, gunakan cadangan yang asalnya dapat dipercaya. Simpan sumber asli, pulihkan ke database baru, lalu lakukan perbandingan dan pemeriksaan akses sebelum mengalihkan layanan. Pemulihan produksi membutuhkan prosedur penyedia dan penanggung jawab yang berwenang.

### Latihan pemulihan lokal

Ikuti [panduan backup](backend-operations.md). Hentikan penulis pada sumber uji sebelum mengambil cadangan hingga perbandingan selesai. Gunakan nama database tujuan baru. Setelah `restore`, jalankan `node scripts/database-backup.mjs compare --target nama_tujuan`. Opsi `--database` dan `--container` mengikuti perintah backup.

Perbandingan memakai transaksi baca-saja pada masing-masing database. Untuk setiap tabel biasa atau partisi di `auth` dan `public`, pemeriksa menghitung sidik jari SHA-256 atas nilai baris dalam bentuk JSONB. Urutan baris diabaikan dan pengulangan baris tetap dihitung. Hanya jumlah tabel, baris dan hasil kecocokan ditampilkan. Dua transaksi tidak berbagi snapshot. Perubahan sumber selama pengujian dapat menimbulkan selisih. Struktur kolom kosong, indeks, sequence, hak akses, layanan pihak ketiga dan kesesuaian kunci memerlukan verifikasi lain.

## Hasil verifikasi lokal

| Tahap | Hasil pada 13 Desember 2026 |
|---|---|
| Regresi TypeScript dan JavaScript | `npm test` lulus 366 dari 366, tanpa tes dilewati. |
| Pengujian sebelum rilis | `node scripts/security-release.mjs` lulus 69 dari 69, termasuk TLS hibrida loopback dan tanda tangan ganda offline. Ini bagian dari 366 tes. |
| Pemeriksaan kode | `npm run typecheck` dan ESLint pada 13 berkas program serta tes keamanan lulus. |
| Build terisolasi | `docker build` berhasil setelah penyalinan utilitas build diperbaiki. Modul gateway dapat dimuat di container baca-saja tanpa jaringan. Vite masih memberi peringatan resolusi dua fon dan ukuran bundle. Aset serta UI tidak diubah. |
| Integrasi Docker | `npm run test:backend` pada ulang penuh lulus 224 dari 224, tanpa tes dilewati. PostgreSQL, Auth, PostgREST dan gateway memakai salinan di `.tmp/tane-secops-1213/stack` dengan nama proyek, port lokal dan penyimpanan sementara tersendiri. Tidak ada kredensial produksi yang dibutuhkan. |
| Performa | Uji pertama mencatat dua kegagalan dari satu kondisi dan induk tesnya. P95 ringkasan 30 pot mencapai 307,9 ms saat ada pekerjaan build. Uji sensor tersendiri lulus 17 dari 17, p95 218,0 ms. Pengulangan semua tes backend menghasilkan p95 147,2 ms. Batas tetap 300 ms. Perbedaan ini belum membuktikan penyebab tunggal dan masih perlu dipantau saat mesin sibuk. |
| Pemulihan | `backup`, `verify`, `restore` dan `compare` berhasil pada database uji. Hasil cocok untuk 82 tabel dan 38.808 baris. Dalam kontrol terpisah, urutan berbeda tetap cocok dan perubahan satu nilai dengan jumlah baris sama ditolak. |
| Peringatan | Analisis `gateway.log` menghitung 6.016 permintaan, 0 baris ditolak, 5 baris dilewati termasuk tiga peringatan otomatis `access_denied`. Status `review` dan kode 1 sesuai rangkaian tes yang sengaja memeriksa batas akses. Tidak ada kesimpulan mengenai serangan. |
| Kesiapan | Pemeriksaan tanpa catatan produksi mengembalikan `review` dengan 12 entri belum diisi. Hasil ini memvalidasi perilaku saat bukti tidak disediakan. Tidak ada kesimpulan tentang konfigurasi aktual layanan publik. |

Log lokal terbatas di `.tmp/tane-secops-1213/` mencakup `release-ops-final.log`, `all-ops-final.log`, `backend.log`, `perf-alone.log`, `backend-rerun.log`, `compare.log` dan `docker-final.log`. Jangan unggah arsip, log atau konfigurasi sementara. Server dan tiga layanan Docker milik tes telah dihentikan. Arsip uji dan manifest di `.tmp/backups/` tetap diabaikan Git.

## Serah terima

- Codex menjaga pemisahan keamanan dari UI. Sebelum publikasi, periksa kembali sumber pada disk dan pertahankan kredit kontribusi aktual masing-masing agen.
- Setelah ada bukti penyedia, catat tanggal peninjauan yang nyata dan grup TLS yang benar-benar dinegosiasikan per jalur. Periksa penerimaan peringatan oleh operator dan latihan pemulihan terkelola sebelum menyatakan produksi siap.
- Tidak ada perubahan konfigurasi cloud, pengiriman peringatan eksternal, rotasi kunci aktif, pengujian serangan, pengujian aplikasi native, commit, push atau deploy. GitHub Actions belum dijalankan dari layanan GitHub.
