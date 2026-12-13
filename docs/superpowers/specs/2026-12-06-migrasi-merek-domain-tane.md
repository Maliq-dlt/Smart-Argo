# Tane · merek dan rencana domain Cloudflare

Web, Android dan iOS menggunakan nama **Tane**. Panduan [produk](../../../PRODUCT.md), [tampilan](../../../design.md) dan [aplikasi](../../../README.md) menjelaskan keadaan saat ini. Domain demo dan live tetap mengikuti konfigurasi proyek. Perubahan nama pada dokumen tidak memindahkan layanan.

## 1. Kompatibilitas

Jaga pengenal berikut agar instalasi, penyimpanan lokal, perangkat dan otomasi tetap berfungsi.

| Kategori | Pengenal | Alasan tetap |
| --- | --- | --- |
| Android package & signing | `applicationId = "id.smartagro.app"`, paket Kotlin `id.smartagro.app`, `public/.well-known/assetlinks.json`, `Theme.SmartAgro`, `SmartAgro-Android` User-Agent | Pembaruan APK dari v0.1.0+ ke v0.1.1+ wajib memakai `applicationId` dan sertifikat rilis yang sama. |
| Penyimpanan lokal klien | Android SharedPreferences `smart-agro`, Keystore alias `smart-agro-session-v1`; Web localStorage `smart-agro.theme` | Mengganti kunci menghapus sesi atau pilihan tema pengguna lama. |
| Protokol & backend | Domain paket `smart-agro.telemetry.v2`, `smart-agro.energy.v1`, `smart-agro.reward-case.v1`; nama cron `smart-agro-care-dispatch`; header setup `X-Smart-Agro-Setup`; variabel CI `SMART_AGRO_MAINTENANCE_ENABLED`; proyek Compose `smart-agro-phase1`; proyek Supabase `smart-agro` (`ihgqormeicusyqfphuub`); kunci issuer `.tmp/cloud/issuer/smart-agro-2026.pem` | Kontrak lintas server, firmware, dan CI; menggantinya memerlukan migrasi terkoordinasi tanpa manfaat bagi pengguna akhir. |
| Firmware & RAB | SSID SoftAP `SmartAgro-xxxx`, folder `firmware/smart_agro`, berkas `docs/rab/RAB_IoT_Smart_Agro*.xlsx` | Dicocokkan langsung oleh `DeviceSetup.kt` dan skrip provisioning; ubah hanya saat versi firmware baru disahkan. |
| Repo & catatan historis | GitHub `Maliq-dlt/Smart-Argo`, `package.json` (`smart-agro-simulator`), `CHANGELOG.md`, `docs/sistem-kerja-tim.md`, `docs/audits/`, `docs/ACKNOWLEDGMENTS.md` (entri historis Okt–Nov) | Menjaga tautan commit/badge, riwayat proyek, dan atribusi tetap akurat. |

Sebelum rilis, periksa teks validasi QR, template email, subjek pengiriman dan konfigurasi cloud. [Panduan email](../../panduan-smtp.md) menjelaskan perbedaan konfigurasi lokal dan layanan. Catatan implementasi dan migrasi tidak membuktikan pengiriman email.

## 2. Rencana pindah domain Cloudflare (bertahap, belum dieksekusi)

Asumsi target: domain baru milik Maliq, misalnya `tane.id` atau `tane.dev` (contoh di bawah memakai `<domain>`, dengan situs demo di `https://<domain>` dan aplikasi live di `https://app.<domain>` — atau `demo.<domain>` & `<domain>` sesuai pilihan akhir).

Prinsip: **dual-origin lebih dulu** (domain lama dan baru sama-sama bekerja), verifikasi penuh di domain baru, baru pasang pengalihan 301 dan cabut origin lama di akhir. Jangan menghapus origin lama sebelum APK Android baru terpasang atau periode transisi selesai.

### Tahap 1 — Tindakan Maliq di Cloudflare & registrar

1. **Siapkan domain di Cloudflare DNS** (beli di Cloudflare Registrar atau arahkan nameserver ke Cloudflare).
2. **Pasang Custom Domain di dua proyek Cloudflare Pages:**
   - Proyek `smart-agro-demo` (build `npm run build:cloud`) → tambahkan custom domain demo (`<domain>` atau `demo.<domain>`).
   - Proyek `smart-agro-live` (build `npm run build:live`) → tambahkan custom domain live (`app.<domain>`).
   - Pastikan Cloudflare otomatis menerbitkan sertifikat SSL/TLS **Full (Strict)** untuk keduanya.
3. **Siapkan DNS email (jika memakai SMTP domain sendiri seperti Resend/Brevo/Postmark):**
   - Tambahkan record **SPF**, **DKIM**, dan **DMARC** sesuai penyedia agar email verifikasi dan peringatan tidak masuk spam (lihat `docs/panduan-smtp.md`).

### Tahap 2 — Daftarkan origin baru secara paralel (dual-origin)

Lakukan sebelum mengarahkan pengguna ke domain baru, tanpa menghapus `smart-agro-demo.pages.dev` dan `live.smart-agro-demo.pages.dev`:

| Tempat | Yang ditambahkan / diperbarui |
| --- | --- |
| **Supabase Auth** (`Authentication → URL Configuration` / Management API) | Tambahkan `https://<domain>/**` dan `https://app.<domain>/**` ke `GOTRUE_URI_ALLOW_LIST` (`uri_allow_list`). Pertahankan alamat `.pages.dev` lama selama masa transisi. |
| **Supabase Edge Functions secrets** | Perbarui `APP_ORIGIN` (dipisah koma; `supabase/functions/_shared/origin.ts` sudah mendukung banyak origin): masukkan kedua domain baru bersama dua domain `.pages.dev` lama. Deploy ulang fungsi yang membaca `APP_ORIGIN` (`product-claim`, `unit-explanation`, `weather-forecast`, `history-export`, `mfa-recovery`). |
| **Google Cloud Console (OAuth 2.0 Web Client)** | Callback Supabase tetap `https://ihgqormeicusyqfphuub.supabase.co/auth/v1/callback` (tidak berubah). Tambahkan origin baru di *Authorized JavaScript origins* bila Google Console memintanya. |
| **CSP web (`public/_headers`)** | Periksa setiap direktif bila ada domain CDN/API baru (`connect-src`, `img-src`, `media-src`). Saat ini `default-src 'self'` dan `https://*.supabase.co` sudah aman untuk custom domain selama backend tetap di Supabase. Jalankan `node tests/csp-browser.mjs`. |
| **Gateway lokal (`scripts/phase1-local.mjs`)** | Tetap izinkan origin lokal (`5173`, `4173`, `4178`); tambahkan origin preview baru hanya jika dipakai tes lokal. |
| **Android App Links** | Pastikan `https://app.<domain>/.well-known/assetlinks.json` aktif dengan `Content-Type: application/json` (aturan `public/_headers` sudah menanganinya). Di `android/app/src/main/AndroidManifest.xml`, tambahkan `<data android:scheme="https" android:host="app.<domain>" android:path="/" />` **berdampingan** dengan host lama. Di `MainActivity.kt` (`productLinkSerial`), izinkan host lama dan baru sampai masa transisi berakhir. |

### Tahap 3 — Cutover konfigurasi & uji asap

1. Ubah **Site URL** Supabase Auth ke `https://app.<domain>` (atau `<domain>` untuk demo sesuai jalur utama).
2. Perbarui secret `ALERT_APP_URL` di Supabase Edge Function `alert-dispatch` menjadi `https://app.<domain>` agar tautan `/#pengaturan-peringatan` di email memakai domain baru.
3. Perbarui `.github/workflows/deploy-pages.yml`: ubah `SMOKE_ORIGIN` ke `https://app.<domain>` dan URL environment ke domain baru; perbarui `tests/cloud-smoke.mjs` bila masih menunjuk `.pages.dev`.
4. Perbarui tautan web di Android (`MainActivity.kt` `WEB`, `AccountScreens.kt` privasi & hapus akun) untuk rilis APK berikutnya.
5. Jalankan verifikasi:
   - `npm run build:cloud && node tests/cloud-smoke.mjs` terhadap kedua domain baru.
   - `node tests/csp-browser.mjs` terhadap `dist/`.
   - Login Google + pendaftaran kode email 6 digit + reset sandi di domain baru.
   - Android App Links pada HP/emulator: `adb shell pm verify-app-links --re-verify id.smartagro.app` lalu `adb shell pm get-app-links id.smartagro.app` (pastikan status `verified`).

### Tahap 4 — Pengalihan & bersih-bersih (setelah ≥14 hari stabil)

1. Pasang Cloudflare **Redirect Rule (301)** dari `smart-agro-demo.pages.dev/*` → `https://<domain>/$1` dan `live.smart-agro-demo.pages.dev/*` → `https://app.<domain>/$1` (kecualikan `/.well-known/assetlinks.json` jika masih ada APK lama yang memakai host lama).
2. Setelah semua pengguna aktif berpindah ke APK terbaru dan tidak ada trafik langsung ke `.pages.dev`, cabut origin `.pages.dev` dari `APP_ORIGIN` dan `GOTRUE_URI_ALLOW_LIST`.

### Rollback

Selama Tahap 1–3, alamat `.pages.dev` tetap aktif paralel. Bila terjadi kegagalan OAuth, CORS, atau SSL pada domain baru, kembalikan `site_url`, `ALERT_APP_URL`, dan `SMOKE_ORIGIN` ke `.pages.dev` tanpa kehilangan data atau sesi.
