# Keamanan backend bersama dan migrasi pascakuantum Tane

Web, Android dan iOS mengakses backend Supabase yang sama. Perlindungan harus tetap berlaku ketika pengguna membuka aplikasi lain, memperbarui sesi atau memakai versi lama. Model AI dapat mempercepat otomatisasi. Persetujuan suatu operasi tetap ditentukan oleh identitas, hak pengguna, kuota dan keadaan data di server.

## Yang bisa diuji di repositori

| Area | Perlindungan dan batas pembuktian |
| --- | --- |
| Panggilan internal | Edge Functions meminta Auth dan RPC tanpa mengikuti pengalihan HTTP. Gunakan URL tujuan akhir. Alamat yang mengandalkan pengalihan perlu disesuaikan sebelum rilis. |
| Penjelasan AI | Server memesan kuota sebelum inferensi. Pembacaan jawaban berhenti di atas 65.536 byte, termasuk pada respons bertahap. Permintaan tidak mengikuti pengalihan. Jika penjelasan gagal, pertahankan keputusan aturan dan label sumbernya. Batas respons tidak membatasi biaya yang sudah terjadi di penyedia. |
| Cuaca | Maksimum 200.000 byte pada aliran respons. Jika berlebih, pembacaan dibatalkan dan aplikasi menerima status cuaca tidak tersedia. Pemisahan sel cache dan izin akses diuji terpisah. |
| Aplikasi seluler | Pemeriksaan XML dan plist meninjau kebijakan sumber Android serta iOS, termasuk pengecualian HTTP lokal untuk penyiapan ESP32. Periksa kembali hasil penggabungan manifest APK dan Info.plist dalam build distribusi. |
| Manifes produk | Bukti tambahan ML-DSA-65 diverifikasi secara offline dengan tanda tangan Ed25519 v1 yang sudah ada. Jalur ini tidak mengubah basis data, QR, firmware, otorisasi, atau klien lama. |
| TLS | Uji loopback membatasi kedua pihak ke satu grup hibrida, memeriksa kegagalan bila grup tidak cocok, lalu menguji kompatibilitas klasik secara terpisah. Sertifikat uji sementara memakai ECDSA. Uji ini tidak mengukur koneksi ke layanan publik. |

Dari root proyek, gunakan Node 24 terbaru dengan dukungan ML-DSA, OpenSSL bawaan Node minimal 3.5, OpenSSL CLI untuk sertifikat uji, dan Python 3. Tes memakai data sementara dan tidak memerlukan kunci akun atau panggilan AI berbayar.

```powershell
node --experimental-strip-types --test tests/issuerPq.test.ts tests/hybridTls.test.ts
node --experimental-strip-types --test tests/aiExplanation.test.ts tests/explanationAdmission.test.ts tests/weatherForecast.test.ts tests/mfaRecovery.test.ts
python -B tests/mobile_transport_test.py -v
npm test
npm run typecheck
npm run lint
npm run build
```

Pastikan jumlah `skipped` nol pada tes PQ. Node lama dapat melewati tes yang memerlukan fitur lebih baru. Di Android jalankan `.\android\build.ps1`. Di macOS ikuti [pengujian iOS](../ios/README.md#pengujian). Untuk RLS, transaksi, konkurensi dan kuota sebenarnya, jalankan `npm run test:backend` hanya dengan [stack lokal terisolasi](../README.md#testing) yang siap direset. Suite itu membuat akun dan mengubah data uji.

## Batas trafik dan integrasi AI

Selain kuota per alamat, gateway membatasi pekerjaan serentak per proses. Lihat [pemantauan, tinjauan kredensial dan pemeriksaan rilis](2026-12-13-security-release.md) untuk nilai awal, peringatan otomatis lokal, jadwal opsional, dan batas bukti produksi.

Gateway Node memakai [pembatas trafik](../scripts/gateway-traffic.mjs) per alamat koneksi dan proses. Tiga kelompok terpisah menjaga agar batas operasi mahal tidak langsung memblokir pembacaan pot. Angka di bawah merupakan nilai awal untuk diukur kembali di lingkungan uji.

| Kelompok | Kapasitas awal | Pemulihan satu permintaan |
| --- | ---: | ---: |
| Masuk, daftar, pemulihan, verifikasi dan OTP | 10 | 6 detik |
| Penjelasan AI, ekspor riwayat dan pemulihan MFA | 6 | 10 detik |
| API lain | 180 | 250 milidetik |

Saat penuh, gateway mengembalikan HTTP 429 dan `Retry-After`. Memori dibatasi hingga 4.096 alamat dengan satu anggaran bersama untuk sisanya. Batas koneksi server dan jumlah permintaan per soket masing-masing 256. Profil pengembangan hanya memperbesar kapasitas awal pada gateway lokal yang terikat ke 127.0.0.1 dan secara eksplisit mengaktifkannya. Kuota transaksi database tetap berlaku. Mulai ulang proses menghapus anggaran dalam memori.

Pada jaringan kantor, NAT atau reverse proxy, banyak pengguna dapat berbagi satu alamat. Ukur penolakan sebelum menaikkan batas. Jangan mempercayai header alamat dari klien. Pada beberapa replika gunakan pembatas bersama di pintu masuk layanan. CDN/WAF dan perlindungan DDoS penyedia harus mencakup setiap tujuan publik, termasuk Auth, REST serta Edge Functions yang dihubungi langsung oleh aplikasi. Gateway Node hanya melindungi trafik yang melewatinya. Jangan menerapkan tantangan browser interaktif untuk unggahan perangkat atau seluruh aplikasi native.

[Asisten dan cuaca](2026-12-12-keamanan-asisten-cuaca.md) memakai topik tetap, pemeriksaan pemilik, kuota sebelum inferensi, keluaran terbatas dan pemisahan data cuaca dari permintaan model. Kata kunci membantu memilih topik. Batas data yang benar-benar dikirim, ketiadaan alat dan pemeriksaan izin di server melindungi data. Untuk lingkungan yang dikelola bersama gunakan kredensial khusus layanan, kebijakan retensi yang ditinjau, anggaran biaya dan sakelar penghentian. Router pribadi hanya untuk uji lokal.

Android rilis telah memakai R8, penghapusan sumber daya tak terpakai dan `isDebuggable = false`. Periksa artefak distribusi, simpan berkas pemetaan dan simbol debug secara privat, tinjau perubahan dependensi serta akses CI, dan tanda tangani rilis lewat jalur yang disetujui. Perlakukan aplikasi dan JavaScript publik sebagai kode yang dapat dibaca. Kunci penerbit, kunci layanan dan keputusan otorisasi tetap berada di sisi tepercaya. Jangan menambah pengunci perangkat yang menghambat pengguna sah tanpa bukti kebutuhan.

## Prioritas sebelum rilis

1. **Kontrol akses.** Di staging gunakan dua pemilik sintetis dengan pot berbeda dan akun operator terpisah. Konfirmasi bahwa pemilik hanya memperoleh data miliknya. Setelah transfer atau keluar, periksa data lokal, widget, notifikasi, ekspor dan riwayat. Jalankan ulang tes skema RLS setelah perubahan migrasi. Pastikan operasi operator dan pemulihan MFA tetap mengikuti aturan server.
2. **Bot dan konsumsi sumber daya.** Periksa kuota di server untuk autentikasi, klaim perangkat, penukaran Sinar, penjelasan AI dan ekspor. Untuk tindakan dengan ID permintaan yang sama, pastikan satu efek bisnis saat aplikasi mencoba lagi. Gunakan kuota kecil di staging dan penghitung penyedia uji. Ketika kuota habis, pastikan respons sesuai kontrak dan penghitung inferensi tidak bertambah. Tetapkan anggaran agregat serta peringatan biaya di penyedia.
3. **Perlindungan Auth.** Konfirmasi konfigurasi dashboard dan kunci publik tiap build. Dengan konfigurasi pengujian Turnstile, cek login, daftar, kirim ulang, lupa kata sandi, kode kedaluwarsa dan pembatalan di ketiga klien. Periksa juga Google, MFA dan pemulihan sesi. Uji versi tertua yang masih didukung sebelum mewajibkan CAPTCHA di proyek bersama. Aktifkan pemeriksaan kata sandi bocor bila tersedia. Pantau kegagalan per versi aplikasi tanpa menyimpan token, kode atau isi pertanyaan.
4. **Pemantauan dan pemulihan.** Ukur 401, 403, 429, 5xx, waktu respons dan biaya per operasi. Tinjau log dengan ID permintaan. Siapkan pengembalian konfigurasi yang diketahui berfungsi bila rilis menghambat pemilik sah. Aturan di domain web tidak mencakup koneksi langsung ke Supabase. Periksa masing-masing jalur. Uji pemulihan cadangan secara terpisah.

## Verifikasi tambahan untuk manifes v1

ML-DSA-65 memeriksa keaslian data yang ditandatangani. Tanda tangan tidak menyembunyikan isi data. Untuk pemakaian offline ini, kedua kunci publik harus disetujui lebih dulu oleh pengelola penerbit. Pisahkan direktori tepercaya dari berkas produk dan dari pihak yang mengirim bukti. Gunakan pasangan kunci ML-DSA khusus untuk manifes Tane. Skrip tidak membuat, memuat atau mengirim kunci privat ML-DSA.

- `unit.json` adalah keluaran lokal [penerbit v1](../scripts/issuer.mjs). Berkas ini dapat memuat kode aktivasi dan kunci privat perangkat. Jaga berkas tetap di mesin penerbit. Untuk pemeriksaan terpisah cukup salinan JSON yang berisi dua bidang publik `manifest` dan `signature`.
- `trusted/ed25519.json` berisi peta ID penerbit ke kunci publik Ed25519 dalam base64, sesuai format `ISSUER_PUBLIC_KEYS`. Gunakan daftar resmi, jangan mengambil kunci dari unit.
- `trusted/<issuer_key_id>.ml-dsa-65.der` berisi kunci publik ML-DSA-65 dalam format DER SubjectPublicKeyInfo. Cocokkan sidik jari lewat jalur tepercaya sebelum memasangnya. Hapus pin yang dicabut. Satu ID mengacu pada satu pasangan pin.
- Gunakan direktori keluaran baru dan kosong untuk tiap unit. Langkah `prepare` memverifikasi Ed25519 serta jenis kunci PQ dan hanya menulis byte manifes yang sudah ditandatangani. Jangan memformat ulang atau menambahkan baris baru.

Contoh dari mesin penerbit dengan variabel PowerShell berisi path yang sudah disiapkan.

```powershell
node scripts/issuer-pq.mjs prepare $unit $trusted $manifest
if ($LASTEXITCODE -ne 0) { throw "Persiapan manifes gagal" }
```

Bawa hanya berkas `$manifest` ke penanda tangan yang berwenang. Cocokkan seri, varian dan kunci perangkat dengan daftar produksi yang disetujui secara independen. Gunakan ML-DSA-65 murni atas byte asli, tanpa prehash dan tanpa konteks tambahan. Berikut contoh untuk OpenSSL 3.5+ pada penanda tangan offline dengan kunci terenkripsi yang telah tersedia. Jaga frasa sandi tetap di luar argumen perintah. Gunakan nama keluaran yang belum ada.

```powershell
if (Test-Path -LiteralPath $signature) { throw "Pilih keluaran tanda tangan baru" }
openssl pkeyutl -sign -rawin -inkey $signingKey -in $manifest -out $signature
if ($LASTEXITCODE -ne 0) { throw "Penandatanganan gagal" }
```

Kembalikan berkas tanda tangan biner ke pemeriksa. Verifikasi terhadap unit asli dan direktori kepercayaan yang terpisah.

```powershell
node scripts/issuer-pq.mjs verify $unit $trusted $signature
if ($LASTEXITCODE -ne 0) { throw "Kedua tanda tangan wajib valid" }
```

Keberhasilan membuktikan kedua tanda tangan cocok dengan teks manifes yang sama. Data di luar manifes, termasuk kode aktivasi dan waktu pencabutan produk, tidak tercakup. Tetap periksa status registrasi. Hilangnya berkas tanda tangan kedua harus menggagalkan proses yang sudah mewajibkan verifikasi ganda. Backend v1 belum mewajibkan berkas ini. Sebelum menjadikannya syarat server, versi kontrak baru perlu mengikat kebijakan ke grup produk di sisi server, disertai prosedur rotasi dan pencabutan kunci.

## Koneksi dan Rust

Utamakan TLS 1.3 hibrida `X25519MLKEM768` melalui penyedia TLS platform. Kelompok ini menggabungkan X25519 dan ML-KEM-768 untuk pembentukan kunci. Pastikan dukungan melalui telemetri TLS yang sah di lingkungan uji untuk setiap jalur, termasuk browser ke Pages, aplikasi ke Supabase, dan layanan ke penyedia lain. Catat grup yang benar-benar dinegosiasikan atau tandai belum terukur. Label TLS 1.3 saja belum membuktikan penggunaan ML-KEM.

Apple mengaktifkan dukungan di URLSession mulai iOS 26. Target minimum Tane iOS 16 dan Android 8 mencakup perangkat dengan kemampuan berbeda. Pertahankan pemeriksaan sertifikat dan nama host. Uji jaringan lambat, pergantian Wi-Fi, waktu sambung dan klien lama sebelum mengubah kebijakan. Jangan memasang proxy tambahan atau merancang protokol pertukaran kunci sendiri.

Rust dapat berguna bila kelak ada komponen native lintas platform yang perlu pustaka terpelihara, teruji dan belum tersedia pada platform. Saat ini tidak ada kebutuhan menambah JNI, Swift FFI atau WebAssembly untuk pemeriksaan offline dan TLS platform. Bahasa baru tidak menggantikan otorisasi, pengelolaan kunci, kuota atau tinjauan dependensi.

## Acuan

- [OWASP API Security Top 10](https://owasp.org/API-Security/editions/2023/en/0x11-t10/)
- [NIST FIPS 203, ML-KEM](https://csrc.nist.gov/pubs/fips/203/final) dan [FIPS 204, ML-DSA](https://csrc.nist.gov/pubs/fips/204/final)
- [Cloudflare, post-quantum cryptography](https://developers.cloudflare.com/ssl/post-quantum-cryptography/)
- [Apple, Get ahead with quantum-secure cryptography](https://developer.apple.com/videos/play/wwdc2025/314/)
- [OpenSSL, grup TLS](https://docs.openssl.org/3.5/man3/SSL_CTX_set1_curves/) dan [pkeyutl](https://docs.openssl.org/3.5/man1/openssl-pkeyutl/)
