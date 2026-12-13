# Tane · Operasi keamanan backend

13 Desember 2026 WIB · Codex · Cabang `codex/ios-foundation` · Revisi awal `1b0dcd1`

Tahap lanjutan ada di [pemantauan, pemulihan dan pemeriksaan rilis](2026-12-13-security-release.md). Angka pengujian di bawah berlaku untuk tahap awal laporan offline.

## Untuk agen berikutnya

Maliq menetapkan Codex pada keamanan backend dan utilitas. Claude menangani UI, Android dan iOS. Periksa perubahan di disk dan pertahankan pekerjaan agen lain. Tidak ada perubahan pada aplikasi klien, basis data, kebijakan akses, kuota, atau pengaturan produksi dalam tahap ini.

## Membaca kondisi layanan

[Utilitas laporan](../scripts/security-report.ts) membaca log JSONL dari masukan standar sampai aliran berakhir. Jalankan di root proyek dengan Node 24. Gunakan ekspor log terbatas yang sudah berada di ruang kerja. Tidak diperlukan koneksi jaringan, akses administrator atau kunci API. Jangan mengirim log mentah ke layanan AI.

Contoh PowerShell untuk arsip uji lokal 12 Desember yang tersedia di mesin pengembangan.

```powershell
Get-Content -LiteralPath '.tmp/tane-defense-1212/gateway.log' -Encoding UTF8 |
  node scripts/security-report.ts --minutes 30 --until 2026-12-12T14:02:00.000Z --check
$LASTEXITCODE
```

Tanpa `--until`, waktu akhir adalah saat utilitas dimulai. Jendela bawaan 15 menit, dapat dipilih 1–1.440 menit. Tanggal memakai UTC dengan tiga digit milidetik. Batas awal eksklusif dan batas akhir inklusif. Urutan baris bebas. Untuk operasi terjadwal, kirim satu potongan log yang selesai ditulis pada setiap eksekusi.

Setiap kelompok memakai pasangan `entryPoint` dan `operation`. Catatan gateway dan Edge dapat menjelaskan permintaan yang sama. Jangan menjumlahkan keduanya sebagai pengguna unik. ID permintaan tidak dipakai untuk deduplikasi. Data yang diterima hanya membuktikan aktivitas yang benar-benar dicatat, tanpa jaminan semua jalur produksi mengirim log.

| Sinyal | Kondisi awal dalam satu kelompok | Tindakan operator |
|---|---|---|
| `access_denied` | 401 dan 403 berjumlah minimal 10 dan mencapai 20% | Bandingkan dengan jadwal tes, kedaluwarsa sesi dan perubahan konfigurasi akses. |
| `rate_limited` | 429 minimal 5 dan mencapai 10% | Periksa beban normal, jaringan bersama, kuota penyedia dan perilaku coba ulang klien. |
| `server_errors` | 5xx minimal 3 dan mencapai 5% | Periksa kesehatan layanan dan perubahan rilis terkait. |
| `aborted` | Putus sebelum selesai minimal 5 dan mencapai 10% | Cocokkan dengan latensi dan kondisi jaringan. |

Ambang ini usulan awal Codex. Kalibrasi setelah ada data operasional yang representatif. Laporan tidak menjatuhkan sanksi, memblokir pengguna, mengirim pesan, atau menghentikan layanan. `p95Duration` menunjukkan batas atas kelompok waktu respons untuk 95% permintaan selesai, termasuk respons gagal. Permintaan yang dibatalkan tidak masuk perhitungan waktu. Jika semuanya dibatalkan, hasilnya `null`. Pembacaan lebih dari 60 detik dikelompokkan secara terpisah.

| Status | Kode dengan `--check` | Arti |
|---|---|---|
| `observed` | 0 | Ada data dan tidak ada ambang terlampaui. |
| `review` | 1 | Ada sinyal yang perlu diperiksa. |
| `incomplete` | 2 | Ada baris rusak, metadata di luar kontrak atau baris lebih dari 4.096 byte. Periksa juga sinyal dari baris yang diterima. |
| `no_data` | 2 | Tidak ada permintaan yang memenuhi syarat dalam jendela waktu. Periksa waktu dan sumber log. |

Tanpa `--check`, laporan yang berhasil dibuat menghasilkan kode 0. Kesalahan opsi atau pembacaan menghasilkan 2. Utilitas melewatkan baris kosong, event selain `http_request`, pembuka resmi server lokal, `OPTIONS`, `static` dan `health`. Nilai yang dihitung bersumber dari daftar operasi, status dan durasi yang dibatasi. Baris mentah, UUID, identitas, alamat, header dan isi pesan tidak masuk keluaran. [Pencatat bersama](../supabase/functions/_shared/observability.ts) juga memeriksa bentuk data saat berjalan dan membatasi kolom keluaran. Kegagalan logging tidak mengubah respons bisnis.

### Hasil lokal

Jendela 30 menit berakhir 12 Desember 2026 pukul 14.02 UTC. Ketiga arsip berasal dari pengujian pengembangan. Tidak ada baris ditolak atau di luar jendela.

| Arsip | Permintaan dihitung | Dilewati | Status |
|---|---:|---:|---|
| `gateway.log` | 2.885 | 2 | `review` |
| `luna-gateway.log` | 197 | 66 | `observed` |
| `luna2-gateway.log` | 103 | 19 | `observed` |

Pada arsip pertama, 11 dari 35 permintaan `product-claim` dan 47 dari 63 permintaan `rest` mendapat 401 atau 403. Rangkaian tes lokal mencakup penolakan akses yang disengaja. Angka agregat tidak dapat menentukan penyebab tiap penolakan. Tidak ada kesimpulan mengenai serangan atau trafik produksi.

## Pemeriksaan sebelum instalasi

```powershell
node scripts/verify-npm-lock.ts
```

[Pemeriksa metadata](../scripts/verify-npm-lock.ts) berjalan sebelum ketiga langkah `npm ci` pada [Checks](../.github/workflows/checks.yml) dan [Deploy Pages](../.github/workflows/deploy-pages.yml). Kode 1 menandakan kebijakan perlu ditinjau. Kode 2 menandakan berkas tidak bisa dibaca. Semua keluaran terbatas pada jumlah dan kategori.

- Repositori saat ini memakai lockfile v3. Sebanyak 328 arsip terpisah memiliki URL registry npm sesuai nama serta versi paket dan metadata integritas SHA-512. Enam paket dibundel oleh induk yang mendeklarasikannya.
- Instalasi saat ini mendeklarasikan hook pada `esbuild` dan `fsevents`. Perubahan nama paket yang membutuhkan hook atau penambahan hook instalasi di root memerlukan peninjauan. Daftar ini berbasis nama. Peninjauan pembaruan versi tetap diperlukan.
- Kebijakan berlaku pada proyek ini. Jika ada registry privat, alias, workspace atau format lockfile baru, tinjau kebutuhan tersebut dan sesuaikan tes bersama kebijakannya. Tidak ada pembatasan baru pada eksperimen `npm install` lokal.
- Pemeriksa hanya memvalidasi metadata. npm tetap memverifikasi isi unduhan. Kesesuaian metadata tidak membuktikan keamanan isi paket. Tidak ada perubahan dependensi atau pengiriman lockfile ke pihak lain.

## Verifikasi dan batas bukti

- [Tes laporan](../tests/securityReport.test.ts) dan [tes kebijakan paket](../tests/npmLockPolicy.test.ts) menambah 11 tes. Seluruh 56 tes terarah lulus. `npm test` menjalankan 354 tes dengan 0 gagal dan 0 dilewati, termasuk tes terarah tersebut.
- `npm run typecheck` dan ESLint pada lima berkas TypeScript lulus. Build TypeScript utilitas dan pencatat backend berhasil ke `.tmp/tane-secops-1213/build`. Kedua YAML terurai dan urutan pemeriksaan sebelum instalasi sesuai.
- Belum ada eksekusi GitHub Actions jarak jauh. Tidak ada deploy, pengujian ofensif, pemindaian layanan, perubahan Cloudflare atau Supabase, maupun pengujian beban produksi. Suite Docker dan aplikasi native tidak dijalankan ulang.
- Saat melanjutkan, cek di staging apakah log tersedia dari setiap sumber yang ingin diamati. Tinjau retensi dan akses operator, kalibrasi ambang dengan trafik sah, dan tentukan penanggung jawab notifikasi sebelum memasang pengiriman otomatis. Pembahasan lanjutan ada di [panduan penerapan](security-rollout.md).
