# Tane · format JSON v1 untuk kompatibilitas

File [telemetry-example.json](../public/telemetry-example.json) berisi data contoh. [Validator v1](../src/lib/telemetry.ts) mempertahankan format lama untuk pengujian dan pembacaan data terdahulu. Tautan `#perangkat` kembali ke **Hari ini**. Untuk firmware baru, ikuti [telemetri v2](telemetry-v2.md).

## Bidang wajib

| Bidang | Makna |
| --- | --- |
| `schema_version` | Angka `1`. |
| `source` | `device` untuk berkas hasil perangkat, `example` untuk contoh. Keduanya tetap pratinjau berkas, bukan bukti koneksi hidup. |
| `device_id`, `sample_id` | Teks 1–120 karakter. Firmware perlu ID sampel unik termasuk identitas boot agar reset tidak menggandakan urutan. |
| `measured_at` | Timestamp ISO 8601 lengkap dengan `Z` atau offset UTC. Dinormalisasi ke UTC saat impor. Jam tanpa zona ditolak. |
| `sensors.moisture` | Indeks kelembapan kapasitif 0–100, bukan kapasitansi dalam farad atau kadar air volumetrik. |
| `sensors.soil_temperature` | Suhu tanah −20 sampai 60 °C sesuai rentang kontrak simulator. |
| `sensors.soil_ph` | pH 0–14. Tidak diukur berarti `null`; jangan menyalin nilai lama sebagai pengukuran baru. |
| `drip` | Status tetesan dengan bidang wajib di bawah. |

Setiap sensor mempunyai `status: "ok" | "error" | "not_measured"` dan `value`. Status `ok` wajib memiliki angka hingga dalam rentang. Status lain wajib `value: null`. Status `error` wajib `error` berupa teks 1–240 karakter. Status `ok` adalah laporan perangkat, bukan bukti kalibrasi; acuan lokal tetap harus divalidasi sebelum rekomendasi agronomi.

`drip` memiliki `installed` (boolean), `command` dan `feedback` (`on`, `off`, `unknown`), `flow_ml_min` (angka 0–100.000 atau `null`), serta `fault` (teks 1–240 karakter atau `null`). Jika tidak terpasang: command/feedback `unknown`, flow/fault `null`.

Perintah ON bukan bukti katup terbuka. Umpan balik aktuator dan sensor aliran harus terpisah. Tanpa sensor aliran, kirim `flow_ml_min: null`; aplikasi menyatakan aliran belum terverifikasi. Aliran nol saat ON atau aliran positif saat OFF memicu pemeriksaan, bukan diagnosis pasti. Firmware kelak perlu waktu tunggu, ambang aliran terkalibrasi, dan beberapa pembacaan sebelum melaporkan fault. Jangan mengarang umpan balik dari perintah.

## Diagnostik format lama

- Paket lebih tua dari 5 menit ditandai usang; lebih dari 5 menit di masa depan ditandai masalah jam. Pembanding adalah jam perangkat pengguna, belum server waktu otoritatif.
- Status sensor error ditampilkan per komponen; pH yang tidak diukur tetap terpisah dari error.
- Fault tetesan diteruskan sesuai laporan perangkat. Perintah berbeda dari umpan balik memicu pemeriksaan.

Format ini tidak mengirim perintah fisik dan tidak membuktikan identitas perangkat. Jangan memasukkan nilai contoh ke riwayat sensor atau saldo Sinar. Lihat [prosedur pengujian ESP32](../firmware/UJI-BANGKU.md).
