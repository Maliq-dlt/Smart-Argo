# Verifikasi diagram Tane

Edisi 12 Desember 2026, berdasarkan berkas lokal pada cabang `codex/ios-foundation`. Acuan Git awal `1b0dcd1` dan perubahan lokal pada web serta aplikasi mobile ikut diperiksa.

## Pemeriksaan paket

Jalankan dari root repositori dengan Python 3.

```powershell
python -B docs/diagram/v2/check_diagrams.py
```

Pemeriksa memakai pustaka standar Python. Pemeriksaan mencakup inventaris sumber, SHA-256 sumber dan hasil render, ukuran PNG, struktur SVG, kecocokan atlas offline, 20 kode use case, hubungan aktor, batas elips dan tautan dokumen.

| Jenis | Jumlah | Verifikasi |
| --- | --- | --- |
| Alur dan arsitektur | 15 | Mermaid 11.12.2, label keputusan dan arah aliran |
| Use case | 4 | PlantUML 1.2025.4, aktor dan asosiasi untuk APP, ID, RW dan KB |
| ERD | 5 | Mermaid, relasi dan kolom dibandingkan dengan migrasi SQL |
| Model TypeScript | 2 | Mermaid, nama tipe serta bidang dibandingkan dengan `src/lib/taneDomain.ts` |

Pemeriksaan terpisah pada edisi ini mencocokkan 87 nama kolom dan 22 relasi kunci asing di ERD dengan migrasi SQL, serta 31 nama bidang dengan antarmuka TypeScript. Jalankan pemeriksaan skema kembali jika model berubah.

## Cakupan dan revisi

Alur utama sekarang mengikuti Hari ini, Aktivitas dan Akun. Editor skenario, terminal dan impor sesi lama telah dikeluarkan dari navigasi aktif. Latihan dan akun terhubung dibahas dalam diagram 14. Bukti sesi lama dipisahkan dari antrean komitmen dan saldo Sinar pada diagram 15.

Rancangan daya, kredit dan penukaran dipisah agar perhitungan energi tidak disamakan dengan pemberian hadiah. Model data memisahkan identitas produk, kebun, telemetri, kurasi dan transaksi. Diagram lama yang mendokumentasikan simulator, serta ekspor board Oktober, digantikan oleh paket ini.

## Format dan pemeliharaan

Sunting sumber `.mmd` atau `.puml`, lalu render ulang SVG dan PNG yang bersesuaian. PNG dibuat pada skala 2× dari SVG di Chrome. Pertahankan nomor dan nama sumber untuk tautan yang sudah dipakai. Sinkronkan gambar pada [atlas HTML](../index.html) dan nilai SHA-256 di [manifest](render-manifest.json), kemudian jalankan pemeriksaan di atas.

Pratinjau HTML menyertakan Fraunces dan General Sans agar dapat dibuka tanpa jaringan. Pemeriksa paket mencocokkan data font yang disematkan dengan tiga berkas WOFF2 di [public/fonts](../../../public/fonts/). Pemeriksa umum diagram-design menolak CSS yang memakai URL data, termasuk ketiga font lokal ini.

Dalam pemeriksaan Chrome, seluruh 26 gambar dimuat tanpa permintaan jaringan pada halaman atlas. Navigasi dan lebar halaman diperiksa pada 320, 390, 768, 1024 dan 1440 piksel. Pemeriksaan tampilan di browser desktop dan emulasi lebar ponsel tidak membuktikan fungsi perangkat fisik, keadaan cloud maupun pembaruan board Miro.
