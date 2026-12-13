# Panduan SMTP untuk email Tane

Supabase Auth mengirim kode verifikasi saat pengguna mendaftar. Template pemulihan menyediakan tautan dan kode enam angka saat pengguna meminta reset sandi. Pengiriman publik memerlukan SMTP yang dikonfigurasi pada proyek tujuan. Stack lokal `npm run backend:local` mengonfirmasi email secara otomatis sehingga tidak bisa membuktikan email telah sampai.

## Konfigurasi

1. Periksa pengaturan SMTP di Supabase Auth untuk lingkungan yang dituju. Gunakan host, port, alamat pengirim, nama tampilan **Tane** dan kredensial yang diberikan penyedia. Masukkan kredensial hanya lewat pengaturan layanan yang berwenang.
2. Bila memakai domain sendiri, verifikasi domain dan pasang SPF serta DKIM sesuai petunjuk penyedia. Untuk Gmail dengan verifikasi dua langkah gunakan sandi aplikasi yang dapat dicabut.
3. Periksa aturan konfirmasi email, batas kirim serta masa berlaku kode. Cocokkan URL situs, daftar redirect untuk reset sandi dan origin yang diizinkan dengan [alamat deployment](../README.md#deployment).
4. Bedakan konfigurasi pengirim dari isi email. Tinjau [template konfirmasi](../supabase/templates/confirmation.html), [template pemulihan](../supabase/templates/recovery.html) dan subjek di [skrip konfigurasi](../scripts/apply-auth-email.mjs). **Salinan lokal masih memuat merek lama.** Periksa subjek dan isi sebelum menerapkannya. Kondisi layanan cloud perlu diverifikasi terpisah.

## Tinjau template

- `node scripts/preview-email.mjs` membuat pratinjau lokal. Skrip ini memerlukan Chrome dan Playwright.
- `node scripts/apply-auth-email.mjs` membandingkan konfigurasi proyek tujuan dengan usulan lokal menggunakan akses manajemen. Tinjau dulu target dan perubahan yang ditampilkan.
- Pada rilis yang disetujui, `node scripts/apply-auth-email.mjs --apply` memperbarui template dan pengaturan OTP. Skrip menyimpan nilai lama di `.tmp/cloud/backups/`. Gunakan `--restore` dengan berkas cadangan yang sesuai untuk pemulihan.

## Uji pengiriman

1. Pilih **Daftar** di aplikasi yang terhubung ke proyek uji dan gunakan kotak masuk yang bisa diperiksa.
2. Masukkan enam angka dari pesan konfirmasi ke aplikasi. Konfigurasi yang diusulkan skrip memberi waktu 10 menit. Pastikan akun terverifikasi dan kode yang sudah dipakai tidak bisa dipakai ulang.
3. Uji **Lupa kata sandi** secara terpisah. Di web, buka tautan pemulihan dan periksa alamat tujuan. Di Android dan iOS, masukkan kode enam angka pada layar reset sandi. Pastikan sandi baru dapat dipakai masuk.
4. Jika email tidak masuk, cocokkan waktu permintaan dengan log Auth, hasil penerimaan SMTP, batas kirim dan folder spam. Bedakan respons layanan dari bukti email diterima pengguna.

Jangan menaruh sandi SMTP, token manajemen, tautan pemulihan atau kode verifikasi di Git, log atau tangkapan layar. Jaga cadangan konfigurasi saat membersihkan cache.
