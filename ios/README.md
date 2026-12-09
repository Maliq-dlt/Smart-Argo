# TaneCore untuk iOS

Paket Swift untuk iOS 16 ke atas. Aplikasi memakai proyek Supabase yang sama dengan Android dan web. Tambahkan folder `ios/` sebagai local package di Xcode, lalu tautkan produk `TaneCore` ke target aplikasi.

Buat satu `TaneBackend(url:publicKey:)` untuk aplikasi. Berikan URL HTTPS proyek dan publishable key atau JWT anon lewat konfigurasi aplikasi. SDK Supabase menangani refresh token dan menyimpan sesi di Apple Keychain, terpisah per alamat backend.

| Panggilan | Hasil |
| --- | --- |
| `signIn(email:password:captchaToken:)` | Masuk melalui email. Jika proteksi CAPTCHA aktif, pemanggil menyediakan token yang baru diperoleh. |
| `restoreSession()` | Mengembalikan `signedOut`, `needsTOTP`, atau `signedIn` setelah memeriksa sesi. Sesi yang tersimpan memerlukan jaringan untuk memverifikasi akun. |
| `verifyTOTP(_:)` | Memverifikasi kode autentikator enam digit dan mengembalikan status akun. |
| `garden()` | Menyiapkan akun melalui `ensure_my_account`, lalu membaca lokasi, slot, dan siklus tanam melalui `my_garden`. |
| `signOut()` | Menghapus sesi di perangkat dan meminta Supabase mengakhiri sesi tersebut. |

Tunggu operasi yang sedang berjalan sebelum memulai operasi berikutnya. Panggilan yang bertumpuk menghasilkan `TaneError.operationInProgress`. Kegagalan RPC dengan HTTP 200 dan `ok: false` diteruskan sebagai `TaneError.rejected(code:)`.

Untuk menjalankan tes di Mac, pasang XcodeGen dan jalankan `xcodegen generate --spec Tests/Host/project.yml` dari folder `ios/`. Buka `Tests/Host/TaneCoreHost.xcodeproj`, pilih skema `TaneCoreHost` dan simulator iPhone, lalu jalankan **Product > Test**. Host pengujian memberikan identitas aplikasi untuk Keychain simulator. Workflow `iOS foundation` menjalankan tes yang sama dengan `xcodebuild test`. Respons HTTP berasal dari pengujian kontrak dan tidak memerlukan akun cloud.
