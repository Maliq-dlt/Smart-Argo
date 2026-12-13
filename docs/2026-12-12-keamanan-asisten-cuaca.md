# Tane · keamanan, asisten dan cuaca

12 Desember 2026 WIB · Cabang `codex/ios-foundation` · Catatan Codex untuk Claude dan Antigravity

## Tujuan dan status

Pengguna meminta asisten perawatan dari data pot sendiri, cuaca pada ilustrasi tanaman, serta perlindungan backend yang tetap memberi ruang eksperimen. Pengguna memilih desain Tane dan mengizinkan CLIProxyAPI lokal untuk pengujian GPT Luna. Pekerjaan ini ada di ruang kerja lokal. Belum ada penerapan produksi atau perubahan kebijakan layanan cloud.

| Tahap | Hasil | Batas |
| --- | --- | --- |
| Rapikan proyek | Spesifikasi dan nama Tane diperbarui, 12 berkas rencana dan spesifikasi lama disisihkan, diagram terdahulu diganti [atlas 26 diagram](diagram/index.html). | Nama teknis paket, skema, tanda tangan, penyimpanan dan ID lama dipertahankan agar kompatibel. |
| Proteksi | Kuota trafik Node per kelompok, koneksi dibatasi, pembacaan respons AI dan cuaca dibatasi, kredensial panggilan internal tidak mengikuti pengalihan. | Periksa [cakupan gateway dan prioritas cloud](security-rollout.md) sebelum rilis. |
| Asisten | Web dan Android memakai jalur penjelasan pot yang juga dipakai iOS. Dukungan Luna bersifat opsional. | Pertanyaan dibatasi ke topik perawatan. Tidak ada percakapan lintas sesi, alat admin, penelusuran dokumen perusahaan atau akses basis data oleh model. |
| Cuaca | [Open-Meteo](cuaca.md) mengikuti lokasi slot yang aktif. Web menggabungkan pot fokus dan pot terpilih pada sel yang sama. | Memerlukan penempatan luar ruangan atau atap dan dua koordinat. Pot latihan tetap menggunakan contoh. |
| Pascakuantum | Verifikasi tambahan Ed25519 dan ML-DSA-65 untuk manifes offline, uji TLS hibrida lokal. | Tidak ada migrasi paksa pada aplikasi, firmware atau layanan publik. Rust belum diperlukan. |

## Batas data

1. Pengguna memilih satu pot. Web mereset percakapan saat pemilik, unit, pot, maskot atau status buka berubah. Android memisahkan status dan coroutine lembar chat per pemilik dan unit. iOS memeriksa pemilik kembali sebelum menerima jawaban.
2. Pertanyaan bebas dipetakan ke topik. Klien memilih satu perangkat aktif pada unit, mengutamakan penempatan yang jelas. Jika tidak ada perangkat yang cocok atau pilihannya ambigu, model tidak dipanggil. Pada Android dan iOS pertanyaan pemupukan dibaca dari jurnal milik sendiri.
3. Server memeriksa sesi, kuota dan hak pemilik. Identitas unit dan perangkat pada bukti harus cocok. Model hanya menerima topik dari daftar tetap, keputusan aturan, status perangkat dan maksimal enam bacaan. Teks asli, nama, ID, koordinat, token dan isi jurnal tidak masuk ke permintaan model. Server tetap menyimpan bukti serta pertanyaan yang dikirim klien untuk penjelasan pot. Klien lama dapat mengirim pertanyaan asli ke server. Jangan menuliskan informasi sensitif.
4. Jawaban AI diperiksa sebelum disimpan. Jika model gagal atau teks ditolak, hasil aturan tetap tersedia dengan label sumber sendiri. Penyaringan format tidak menjamin semua jawaban akurat. Keputusan perawatan tetap berasal dari mesin aturan. Tidak ada tindakan penyiraman otomatis dari teks AI.
5. Cuaca menggunakan fungsi terpisah. Lokasi dibulatkan dua desimal sebelum diteruskan ke Open-Meteo. Web memakai suhu udara dan waktu lokasi untuk langit, pencahayaan dan label. Lokasi baru tidak mewarisi jawaban permintaan lama. Tanah dinilai dari status kalibrasi `my_overview`, terpisah dari cuaca luar.

## Mengulang pengujian lokal

Gunakan Node 24 dan Docker Desktop. Jalankan hanya satu backend pada port 54321. Untuk profil AI, jalankan CLIProxyAPI di `127.0.0.1:8317` dan sediakan `CLIPROXYAPI_API_KEY` di lingkungan proses backend. Jangan menaruhnya di variabel Vite atau aplikasi seluler. Model `gpt-5.6-luna` merespons pada pengujian. Katalog router tidak menyertakan harga.

```powershell
npm run backend:luna
```

Di terminal kedua, setelah gateway siap, jalankan `npm run dev:local`. Perintah ini membaca konfigurasi browser milik stack lokal. Masuk dengan akun uji yang memiliki satu pot dan sensor aktif, buka detail, lalu pilih **Tanya Nagi**. Gunakan **Cuaca hari ini?** untuk lokasi luar ruangan. Untuk mematikan Luna, hentikan server dan jalankan `npm run backend:local` tanpa konfigurasi AI tambahan.

Tes berikut membuat akun dan telemetri sintetis di database lokal. Gunakan lingkungan pengujian terpisah. Pilih satu mode saja. Mode `1` memeriksa model Luna dan hasil keputusan tersimpan. Mode `browser` memerlukan Chrome, Playwright yang dapat diimpor atau `PLAYWRIGHT_MODULE`, serta web lokal di port 5173. Mode browser menghubungi Luna dan Open-Meteo. Keduanya dapat memakai kuota model.

```powershell
$env:TANE_TEST_LUNA = 'browser'
try { node --test tests/ai-explanation.integration.mjs }
finally { Remove-Item Env:TANE_TEST_LUNA -ErrorAction SilentlyContinue }
```

## Hasil verifikasi

| Pemeriksaan | Hasil 12 Desember 2026 |
| --- | --- |
| `npm run typecheck`, `npm run lint`, `npm test`, `npm run build` | TypeScript dan build berhasil. 343 tes lulus. ESLint tanpa error, satu peringatan Fast Refresh di ChartScrub. Vite memberi peringatan resolusi dua font dan ukuran bundle. |
| `npm run test:backend` | 224 tes lulus di Docker dengan PostgreSQL, Supabase Auth dan PostgREST. Proyek Compose sementara `tane-defense-1212` memakai database di memori. Nama container di salinan tes disesuaikan agar database kerja tetap terpisah. |
| AI dan cuaca | Uji protokol AI dijalankan ulang, 7 lulus. Uji opsi `1` membuktikan model Luna menjawab dan keputusan aturan bertahan. Uji opsi `browser` terakhir lulus dengan Chrome desktop, akun dan telemetri sintetis, lokasi contoh Jakarta, Open-Meteo dan Luna sungguhan. Pertanyaan cuaca dan pengguna lain tidak menambah panggilan model. |
| Android · Gradle 9.3.0 | `:app:testDebugUnitTest :app:assembleDebug :app:lintDebug` berhasil. 208 tes lulus, 0 dilewati. Lint 0 error, 33 peringatan. Pengujian unit dan Robolectric, belum diuji pada ponsel fisik. |
| iOS · Swift 6.1 Docker Linux | `swiftc -frontend -parse` pada App/Sources, TaneCore dan tes TaneCore berhasil. Dua XCTest baru lulus pada paket terisolasi berisi Garden, TelemetryModels, CareRules dan DemoCatalog. Build aplikasi, SDK Supabase Swift, simulator dan XCTest lengkap belum diverifikasi di Xcode. |
| `python -B tests/mobile_transport_test.py` | 3 pemeriksaan sumber kebijakan transport lulus. |
| `python -B docs/diagram/v2/check_diagrams.py` | 26 diagram, 20 use case, sumber, render, tautan dan atlas lolos. |
| `git diff --check` | Lulus. Perubahan kerja lain dipertahankan. |

**Bukti visual Chrome** · [Chat Nagi dan cuaca](images/tane-chat.webp) · [Langit dan kondisi pot](images/tane-weather.webp)

## Perbaikan selama verifikasi

- Akun yang membuat pot lewat mobile tidak perlu mengulangi penyiapan pot pertama di web bila ringkasan akun sudah berisi pot. Status kering mengikuti batas server. Input koordinat harus lengkap atau keduanya kosong.
- Vite mengabaikan direktori sementara agar profil Chrome yang terkunci tidak menghentikan server. Direktori pengujian lokal dikecualikan dari akses berkas lewat Vite.
- Android memakai warna atap setelah variabel warna tersedia, menggunakan latar cadangan ketika renderer tidak mendukung efek kaca, dan menghindari penggandaan Modifier pada bagian atas layar. Efek refraksi perangkat keras masih perlu dilihat pada perangkat.
- Pengujian Docker pertama kekurangan satu berkas pendukung. Salinan dilengkapi sebelum suite diulang. Perbaikan dilakukan tanpa mengubah database pengguna.

## Lingkungan setelah uji

Gateway, Vite, tiga container dan jaringan Docker khusus uji telah dihentikan. Database pengujian menggunakan `tmpfs` sehingga datanya tidak dipertahankan. Pemeriksaan otomatis memblokir penghapusan `.tmp/tane-defense-1212/` dan penghapusan terbatas pada berkas konfigurasi uji. Folder itu masih memuat cache, salinan proyek dan konfigurasi yang dibuat untuk stack sintetis. Git mengabaikannya. Jangan mengunggah atau memakai ulang material uji. Kunci CLIProxyAPI tidak ditulis ke folder tersebut.

## Serah terima

Catatan ini melaporkan hasil kerja Codex. Claude dan Antigravity belum memberikan hasil peninjauan terpisah. Jangan menimpa perubahan aplikasi yang belum dikomit.

| Pelaksana | Pemeriksaan berikutnya |
| --- | --- |
| Codex | Sebelum rilis, ukur batas per alamat pada jaringan bersama dan per akun, cek pemisahan kredensial model, kebijakan data penyedia dan biaya. Pertahankan tes lokal tanpa biaya sebagai jalur standar. |
| Claude | Jalankan build iOS dan XCTest lengkap di Mac, cocokkan Android dan iOS pada akun uji. Periksa ganti pot, keluar saat menunggu jawaban, lokasi dalam ruangan, aksesibilitas dan gerakan berkurang. |
| Antigravity | Tinjau bukti visual, label sumber, pencahayaan dan transisi. Periksa konsistensi [diagram](diagram/v2/README.md), dokumentasi dan kebijakan privasi sebelum penerbitan. |

Belum ada pengujian serangan, sertifikasi keamanan atau pengukuran ketahanan DDoS produksi. Kuota dan proteksi penyedia cloud perlu diverifikasi di lingkungan penerapan. Gunakan [panduan tim](sistem-kerja-tim.md) dan [panduan keamanan](security-rollout.md). Setiap pembaruan berikutnya perlu menyebut tanggal, pelaksana, berkas, perintah, hasil dan batas bukti.
