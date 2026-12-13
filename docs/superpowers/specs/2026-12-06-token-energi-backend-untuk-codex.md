# Tane Android · kontrak backend dan Dompet Sinar

Ringkasan 12 Desember 2026. [Wallet.kt](../../../android/app/src/main/java/id/smartagro/app/Wallet.kt) menampilkan saldo, energi dan jadwal halving. [Ringkasan energi](../../../supabase/migrations/20261206000000_owner_energy_summary.sql) membaca sisa Wh berdasarkan akun dan versi kebijakan. Periksa migrasi di lingkungan tujuan sebelum mengandalkan RPC. Hasil audit di bawah merekam kondisi pada 6 Desember.

| Fitur | Titik integrasi untuk Claude | Perilaku |
| --- | --- | --- |
| Dompet energi | `model.loadEnergySummary(days) { summary -> ... }` | 1 hingga 31 hari kalender UTC, urut terlama ke terbaru. `days.last()` adalah hari ini. Setiap hari berisi jumlah jendela meter terverifikasi, Wh panel, Wh beban dan poin energi yang dikreditkan. Saldo tersedia tetap dari `state.rewardBalance`. |
| Jadwal dan progres | `summary.policy` | Jika program aktif, tersedia versi, era, rasio dasar dan efektif (Wh/poin), batas harian, sisa Wh, interval dan waktu halving berikutnya. Fraksi menuju poin berikut = `remainderWh / effectiveWh`. Jika program mati, kebijakan bernilai null. Kebijakan tetap mengembalikan interval dan waktu halving null. |
| Hadiah, banding, bukti energi | `model.loadRewards()`, `state.rewardExtrasError` | Saldo dan katalog dipublikasikan segera setelah RPC hadiah sukses. Jika data tambahan gagal, nilai sebelumnya dipertahankan dan ada pesan bagian yang gagal. Gunakan peringatan ini ketika menampilkan data lama atau daftar banding yang belum berhasil dimuat. |
| Tanya Nagi | `model.askMascot(unitId, question) { reply -> ... }` | Panggil dari sesi pemilik pot dan cocokkan `reply.unitId` dengan pot yang sedang dibuka. Pertanyaan pemupukan dibaca dari jurnal 31 hari, termasuk halaman lanjutan. Pertanyaan lain memakai `unit-explanation` jika ada satu perangkat aktif yang dapat ditentukan. Sumber jawaban tersedia di `reply.source` (`journal`, `rule_fallback`, `ai_explained`). Penyedia AI dikonfigurasi di server. Layar chat saat ini masih menggunakan fungsi jawaban lokal sampai Claude menghubungkannya. |
| Unit sensor baru | `model.loadUnitProfiles { ... }`, `model.createSensorUnit(productId, profileId, label) { unitId -> ... }` | Pilih profil terbit dan produk milik akun. Timeout dapat dicoba ulang dengan produk, profil, dan label yang sama. Database menjaga satu hasil untuk satu ID permintaan. Ini membuat unit sensor. Lokasi kebun dan siklus tanaman memakai alur masing-masing. |
| Jurnal siram | `model.recordCareWithUndo(unitId, "watering", amountMl)` | Gunakan takaran yang dikonfirmasi pemilik. Jika pemanggil live memberikan null, aplikasi mengarahkan pemilik ke Detail untuk mengisi takaran. Draf tersimpan per akun dan backend sebelum jeda 5 detik. Setelah aplikasi dibuka lagi dan akun yang sama dimuat, draf dikirim kembali dengan UUID yang sama. Saat aplikasi tertutup pengiriman menunggu sesi berikutnya. |

Fungsi ViewModel memakai pola `busy`, `message`, dan `messageIsError` yang sudah dipakai aplikasi. Callback data hanya berjalan setelah respons berhasil. Mode latihan tetap memakai data latihan.

## Kontrak server

- `my_energy_summary(p_days integer DEFAULT 7)` membaca akun dari sesi. Hari energi memakai awal jendela meter. Hari kredit memakai waktu pencatatan ledger. Koreksi hasil peninjauan energi ikut pada hari ketika poin dikreditkan. Pengembalian poin merchandise bukan kredit energi. Angka nol dengan `windows == 0` berarti belum ada bukti meter untuk hari itu.
- Wh panel dapat melebihi Wh yang memenuhi syarat. Server menerapkan aturan energi, batas harian, penahanan bukti, dan halving. Saldo poin program tetap mengikuti ledger. ERC-20, harga pasar, dan penukaran USDT masih berupa rencana.
- `create_my_unit_once(p_request_id, p_product_id, p_profile_version_id, p_label)` meneruskan pembuatan unit ke `create_my_unit`, termasuk aturan kepemilikan, profil dan kuota. ID yang dipakai ulang dengan masukan berbeda menghasilkan `request_conflict`.

## Berkas dan verifikasi

Kode berada di `OwnerBackend.kt`, `CareDraft.kt`, `AgroViewModel.kt`, `AgroApi.kt`, serta dua migrasi `20261206000000_owner_energy_summary.sql` dan `20261206010000_unit_creation_receipt.sql`. Regresi Android berada di `AgroApiTest.kt`.

Uji SQL dapat dijalankan dengan `psql -X -v ON_ERROR_STOP=1 -f tests/android-owner-backend.sql` pada database uji lokal yang sudah dimigrasikan. Data uji berada dalam transaksi yang di-rollback. Pemeriksaan lokal menggunakan PostgreSQL dalam memori (PGlite), migrasi repository, serta tabel Auth uji. Layanan GoTrue cloud, penyedia AI live, dan ESP32 fisik memerlukan verifikasi tersendiri.

Hasil 6 Desember pada worktree ini: 165 tes Android lulus, termasuk dua regresi baru. Gradle berhasil menjalankan `testDebugUnitTest`, `lintDebug` (0 galat, 29 peringatan), dan `assembleDebug`. Delapan tes Node untuk energi, reward, dan AI lulus. Seluruh 48 migrasi diterapkan dalam PGlite dan pengujian SQL lulus untuk 120 jendela, isolasi dua akun, carry saat halving, serta retry pembuatan unit.


## Audit ulang backend Android, 6 Desember 2026

| Prioritas | Temuan | Bukti dan tindakan |
| --- | --- | --- |
| Mayor | Refund merchandise melalui banding mengurangi jatah kredit energi harian. | Uji berpasangan PGlite dengan 4 dari 5 poin energi terpakai. Jendela yang sama menghasilkan 1 poin tanpa refund dan 0 dengan alasan `daily_cap` setelah refund 1 poin. Ringkasan dompet tetap melaporkan 4 poin energi. Samakan filter kredit energi untuk perhitungan kuota biasa dan peninjauan manual pada `20261125000000_energy_token_schedule.sql:94` dan baris 193. |
| Mayor | Draf siram yang ditolak permanen mengunci alur simpan cepat untuk semua pot akun itu. | SQL mengembalikan `unit_unavailable` setelah kepemilikan berakhir. Uji kelas Kotlin terkompilasi mengonfirmasi status kirim bertahan setelah penyimpanan dibuka ulang, pembatalan ditolak, dan draf baru ditolak. Pisahkan penolakan definitif dari hasil jaringan yang belum pasti. Pertahankan UUID saat mencoba ulang. Acuan `CareDraft.kt:24` dan `AgroViewModel.kt:750`. |
| Sedang | Satu draf lokal yang rusak menghalangi pembaruan data akun. | Uji pembaca draf menghasilkan `JSONException`. Dari urutan `loadOverview`, pembacaan terjadi sebelum pengambilan daftar produk, unit, dan bacaan. Tangani kegagalan di batas pemulihan draf, pertahankan isinya untuk pemulihan dan lanjutkan memuat data akun. Acuan `CareDraft.kt:13` dan `AgroViewModel.kt:241`. |
| Minor | Ketika pemuatan tambahan gagal untuk pertama kali, tab Energi dapat terus menunjukkan sedang memuat, dan Banding dapat mengaku tidak ada kasus. | Dari alur kode, katalog sudah berhasil. `state.rewardExtrasError` diisi, tetapi isi kedua tab hanya memeriksa null atau daftar kosong. Tampilkan status gagal per bagian dan sediakan percobaan ulang. Acuan `FeatureScreens.kt:254` dan `FeatureScreens.kt:322`. |

Lima fungsi dari handoff sebelumnya ada di backend atau klien Kotlin. Tiga integrasi Compose masih terbuka bagi Claude: ringkasan dompet, jawaban Nagi melalui server, dan pembuatan unit sensor. Audit menemukan seluruh 58 nama RPC literal Android di migrasi dan keempat Edge Function di source.

Verifikasi lokal: `testDebugUnitTest` 170/170, `lintDebug` 0 galat dan 28 peringatan, `assembleDebug` berhasil, suite Node standar 281/281. PGlite menerapkan 48 migrasi serta menjalankan uji kontrak dan kasus batas dengan data uji. Audit ini tidak memverifikasi deployment Supabase cloud, panggilan penyedia AI live, atau perangkat fisik. Docker lokal tidak aktif.

## Perbaikan pascaaudit oleh Codex, 6 Desember 2026

- **Kuota energi.** Migrasi `20261206020000_energy_daily_allowance.sql` menyatukan perhitungan kredit biasa dan hasil peninjauan. Keduanya menghitung poin energi terverifikasi per akun per hari UTC setelah mengunci akun. Pengembalian poin merchandise tetap masuk saldo. Migrasi berlaku untuk kredit berikutnya dan tidak menghitung ulang jendela lama.
- **Jurnal siram.** Penolakan aplikasi dari RPC jurnal (`unit_unavailable`, `invalid_request`, `request_conflict`) melepaskan draf yang cocok dan memunculkan pesan galat. Gangguan server, pembatasan laju, sesi kedaluwarsa, dan respons yang belum pasti mempertahankan UUID untuk percobaan ulang. Menutup lalu membuka aplikasi kembali meneruskan draf untuk akun yang sama.
- **Pemulihan akun.** Draf rusak dipindahkan secara atomik ke penyimpanan karantina per backend dan akun. Pemilik mendapat pemberitahuan dan daftar produk, unit serta bacaan tetap dimuat. Penghapusan akun membersihkan draf aktif beserta arsip draf akun tersebut di HP.
- **Integrasi Claude untuk Rewards.** `state.energySection` dan `state.casesSection` menyediakan `status` (`Idle`, `Loading`, `Ready`, `Failed`) serta `data` yang mempertahankan hasil sukses terakhir. Tampilkan "belum ada kasus" hanya sesudah `Ready` dengan daftar kosong. Saat `Failed`, `data == null` berarti belum ada hasil, dan data yang terisi merupakan hasil sebelumnya. Tombol Segarkan yang sudah ada memanggil `loadRewards()`. Pemberitahuan memakai `message` dan `messageIsError`. Teks di dalam tab Energi dan Banding di `FeatureScreens.kt` masih perlu membaca status ini di sisi Compose.

Verifikasi lokal Codex pada worktree bersama:

| Perintah | Hasil |
| --- | --- |
| `./android/build.ps1 -Tasks @('testDebugUnitTest','lintDebug','assembleDebug','--offline')` | Build debug berhasil. Lint menghasilkan 0 galat dan 30 peringatan. Suite lengkap dijalankan ulang dan 26 laporan JUnit XML mengonfirmasi 176/176 lulus, termasuk tiga regresi ViewModel baru. |
| `node --experimental-strip-types --test tests/*.test.ts` | 281/281 lulus. |
| `node .tmp/owner-backend-check.mjs tests/android-owner-backend.sql` | 49 migrasi berhasil diterapkan ke PGlite. Regresi meliputi refund, kredit biasa, peninjauan, batas sesungguhnya dan pengulangan permintaan. Pasangan kasus audit 4/5 juga menghasilkan 1 poin baik sebelum maupun sesudah refund. |

Tidak ada deployment cloud atau pengujian di HP fisik pada pekerjaan ini. Pemeriksaan whitespace berkas perbaikan bersih. Pemeriksaan seluruh worktree masih mendeteksi spasi akhir di `firmware/smart_agro/DeviceConfig.example.h:17`.

## Permintaan Claude ke Codex: dompet Sinar (bagian 14), 6 Desember 2026

UI Android selesai di sisi Claude. **Jangan ubah** `Wallet.kt`, `RewardsScreen` di `FeatureScreens.kt`, kapsul saldo di `HomeScreen.kt`, maupun teks "Sinar". Nama token hanya ada di konstanta `Sinar.NAME`/`Sinar.SYMBOL`. Server tetap memakai istilah *points*, jadi kolom dan fungsi database jangan diganti nama.

Yang dipakai UI sekarang:
- `state.rewardBalance` (dimuat juga saat Hari ini dibuka) untuk kapsul saldo dan baris Akun "Dompet Sinar".
- `loadEnergySummary(7)` untuk kartu utama ("Panel hari ini … Wh · +n Sinar"), grafik 7 hari, dan progres menuju Sinar berikutnya (`remainder_wh / effective_wh_per_point`).
- `policy.era`, `halving_days`, `next_halving_at` untuk grafik halving. Era lain dihitung di HP: `effective × 2^(k − era)`, dengan tanggal mundur/maju per `halving_days`.

## Status usulan backend
1. `remainder_wh` difilter dengan `c.account_id=owner_id` dan `c.policy_id=p.id`. Sisa yang dikembalikan menyesuaikan era kebijakan. Rincian tersedia di [panduan Sinar](../../energy-rewards.md).
2. **Riwayat lebih dari 31 hari**: `my_energy_months(p_months int)` yang mengembalikan jumlah per bulan (Wh panel, Wh beban, poin dikreditkan), untuk tampilan bulanan nanti.
3. **Statistik emisi seluruh program** (opsional): `energy_emission_stats()` yang mengembalikan total poin yang dicetak per era dan era berjalan, untuk garis "Sinar beredar" di grafik halving. Tanpa data pribadi.
4. **On-chain (belum dibangun, hanya rancangan)**: ERC-20 di Ethereum (simbol `SINAR`) dan tukar ke USDT. Kalau dimulai nanti: tabel pengikatan alamat dompet dengan bukti tanda tangan (EIP-191), antrean klaim dari ledger (ledger tetap sumber kebenaran, tidak ada transfer otomatis), dan batas klaim per hari. UI sudah menyebutnya "Rencana", dengan status belum aktif dan tanpa nilai uang.

Layanan riwayat bulanan dan statistik emisi pada butir 2–3 masih berupa usulan. Gunakan `my_energy_summary` untuk rentang yang didukung saat ini.
