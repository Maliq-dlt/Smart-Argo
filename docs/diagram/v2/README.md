# Diagram sistem Tane

[Buka atlas offline](../index.html) · [Spesifikasi](SPESIFIKASI.md) · [Cara memeriksa paket](VERIFIKASI.md)

Edisi 12 Desember 2026. Pilih **Sumber** untuk mengedit Mermaid atau PlantUML, **SVG** untuk memperbesar tanpa kehilangan ketajaman, atau **PNG** untuk presentasi. Nomor diagram dipertahankan agar rujukan dari dokumen lain mudah dilacak.

## Aplikasi

| No. | Diagram | Berkas | Acuan |
| --- | --- | --- | --- |
| 00 | Dari pot ke tindakan | [Sumber](00-alur-produk.mmd) · [SVG](svg/00-alur-produk.svg) · [PNG](png/00-alur-produk.png) | [App.tsx](../../../src/App.tsx) |
| 14 | Latihan dan kebun terhubung | [Sumber](14-latihan-dan-akun.mmd) · [SVG](svg/14-latihan-dan-akun.svg) · [PNG](png/14-latihan-dan-akun.png) | [siteRoute.ts](../../../src/lib/siteRoute.ts) |
| 01 | Perawatan tanaman | [Sumber](01-use-case-pemilik.puml) · [SVG](svg/01-use-case-pemilik.svg) · [PNG](png/01-use-case-pemilik.png) | [SPESIFIKASI.md](../../../docs/diagram/v2/SPESIFIKASI.md) |
| 20 | Jurnal perawatan | [Sumber](20-jurnal.mmd) · [SVG](svg/20-jurnal.svg) · [PNG](png/20-jurnal.png) | [care-history-api.md](../../../docs/care-history-api.md) |
| 21 | Peringatan dan privasi akun | [Sumber](21-peringatan.mmd) · [SVG](svg/21-peringatan.svg) · [PNG](png/21-peringatan.png) | [index.ts](../../../supabase/functions/alert-dispatch/index.ts) |

## Kepemilikan produk

| No. | Diagram | Berkas | Acuan |
| --- | --- | --- | --- |
| 02 | Identitas produk | [Sumber](02-use-case-produk.puml) · [SVG](svg/02-use-case-produk.svg) · [PNG](png/02-use-case-produk.png) | [SPESIFIKASI.md](../../../docs/diagram/v2/SPESIFIKASI.md) |
| 05 | Klaim pertama | [Sumber](05-aktivasi-qr.mmd) · [SVG](svg/05-aktivasi-qr.svg) · [PNG](png/05-aktivasi-qr.png) | [index.ts](../../../supabase/functions/product-claim/index.ts) |
| 25 | Perpindahan kepemilikan | [Sumber](25-transfer-produk.mmd) · [SVG](svg/25-transfer-produk.svg) · [PNG](png/25-transfer-produk.png) | [20261113010000_ownership_transfer.sql](../../../supabase/migrations/20261113010000_ownership_transfer.sql) |
| 15 | Dua jalur bukti | [Sumber](15-bukti-dan-outbox.mmd) · [SVG](svg/15-bukti-dan-outbox.svg) · [PNG](png/15-bukti-dan-outbox.png) | [chainProof.ts](../../../src/lib/chainProof.ts) |

## Sensor, perawatan dan kurasi

| No. | Diagram | Berkas | Acuan |
| --- | --- | --- | --- |
| 18 | Dari ESP32 ke riwayat | [Sumber](18-telemetri.mmd) · [SVG](svg/18-telemetri.svg) · [PNG](png/18-telemetri.png) | [telemetry-v2.md](../../../docs/telemetry-v2.md) |
| 19 | Kapan pot perlu disiram | [Sumber](19-keputusan-perawatan.mmd) · [SVG](svg/19-keputusan-perawatan.svg) · [PNG](png/19-keputusan-perawatan.png) | [sensor-care-api.md](../../../docs/sensor-care-api.md) |
| 06 | Asal penjelasan | [Sumber](06-data-ai-maskot.mmd) · [SVG](svg/06-data-ai-maskot.svg) · [PNG](png/06-data-ai-maskot.png) | [index.ts](../../../supabase/functions/unit-explanation/index.ts) |
| 04 | Kurasi profil | [Sumber](04-use-case-komunitas.puml) · [SVG](svg/04-use-case-komunitas.svg) · [PNG](png/04-use-case-komunitas.png) | [SPESIFIKASI.md](../../../docs/diagram/v2/SPESIFIKASI.md) |
| 09 | Dari usulan ke profil | [Sumber](09-kontribusi-pengetahuan.mmd) · [SVG](svg/09-kontribusi-pengetahuan.svg) · [PNG](png/09-kontribusi-pengetahuan.png) | [profile-curation.md](../../../docs/profile-curation.md) |

## Energi dan Sinar

| No. | Diagram | Berkas | Acuan |
| --- | --- | --- | --- |
| 07 | Dua titik ukur energi | [Sumber](07-energi-surya-baterai.mmd) · [SVG](svg/07-energi-surya-baterai.svg) · [PNG](png/07-energi-surya-baterai.png) | [README.md](../../../firmware/README.md) |
| 08 | Dari meter ke Sinar | [Sumber](08-kredit-sinar.mmd) · [SVG](svg/08-kredit-sinar.svg) · [PNG](png/08-kredit-sinar.png) | [20261206020000_energy_daily_allowance.sql](../../../supabase/migrations/20261206020000_energy_daily_allowance.sql) |
| 03 | Program Sinar | [Sumber](03-use-case-reward.puml) · [SVG](svg/03-use-case-reward.svg) · [PNG](png/03-use-case-reward.png) | [SPESIFIKASI.md](../../../docs/diagram/v2/SPESIFIKASI.md) |
| 22 | Penukaran hadiah | [Sumber](22-penukaran.mmd) · [SVG](svg/22-penukaran.svg) · [PNG](png/22-penukaran.png) | [energy-rewards.md](../../../docs/energy-rewards.md) |

## Data dan layanan

| No. | Diagram | Berkas | Acuan |
| --- | --- | --- | --- |
| 10 | Arsitektur layanan | [Sumber](10-arsitektur.mmd) · [SVG](svg/10-arsitektur.svg) · [PNG](png/10-arsitektur.png) | [backend-gateway.mjs](../../../scripts/backend-gateway.mjs) |
| 11 | Akun, produk dan hak akses | [Sumber](11-data-operasional.mmd) · [SVG](svg/11-data-operasional.svg) · [PNG](png/11-data-operasional.png) | [migrations](../../../supabase/migrations/) |
| 16 | Lokasi dan siklus tanam | [Sumber](16-data-kebun.mmd) · [SVG](svg/16-data-kebun.svg) · [PNG](png/16-data-kebun.png) | [migrations](../../../supabase/migrations/) |
| 17 | Penempatan alat dan bacaan | [Sumber](17-data-sensor.mmd) · [SVG](svg/17-data-sensor.svg) · [PNG](png/17-data-sensor.png) | [migrations](../../../supabase/migrations/) |
| 13 | Asal profil tanaman | [Sumber](13-data-pengetahuan.mmd) · [SVG](svg/13-data-pengetahuan.svg) · [PNG](png/13-data-pengetahuan.png) | [migrations](../../../supabase/migrations/) |
| 12 | Energi, kredit dan penukaran | [Sumber](12-data-reward.mmd) · [SVG](svg/12-data-reward.svg) · [PNG](png/12-data-reward.png) | [migrations](../../../supabase/migrations/) |
| 23 | Model pot pada web | [Sumber](23-model-pot.mmd) · [SVG](svg/23-model-pot.svg) · [PNG](png/23-model-pot.png) | [taneDomain.ts](../../../src/lib/taneDomain.ts) |
| 24 | Model Dompet Sinar | [Sumber](24-model-sinar.mmd) · [SVG](svg/24-model-sinar.svg) · [PNG](png/24-model-sinar.png) | [taneDomain.ts](../../../src/lib/taneDomain.ts) |

## Membaca diagram

- **Perawatan.** Lihat diagram 18 untuk paket ESP32 dan 19 untuk keputusan siram. Tampilan kondisi pot mengikuti usia bacaan, ketersediaan profil dan riwayat tindakan. Latihan memakai data contoh.
- **Energi.** Jalur fisik pada diagram 07 mengikuti [panduan firmware](../../../firmware/README.md). Dua meter opsional mengukur panen dan beban. Akurasi masih perlu [uji bangku](../../../firmware/UJI-BANGKU.md). Poin Sinar mengikuti [kebijakan server](../../energy-rewards.md).
- **Data.** Lima ERD menampilkan tabel dan kolom terpilih. Lingkaran berarti opsional, garis tunggal berarti satu dan kaki bercabang berarti banyak. PK menunjukkan kunci primer dan FK menunjukkan kunci asing. Hubungan antardiagram dilacak lewat nama tabel dan kolom. [Migrasi SQL](../../../supabase/migrations/) menjadi acuan lengkap.
- **Model web.** Diagram 23 dan 24 memuat bagian yang dipakai tampilan dari [taneDomain.ts](../../../src/lib/taneDomain.ts). Tanda tanya menandai nilai yang bisa kosong.
- **Batas bukti.** Diagram 15 membedakan verifikasi berkas sesi lama, komitmen kepemilikan dan pencatatan poin internal. Dukungan kode tidak menjamin layanan eksternal telah diaktifkan.
