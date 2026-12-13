# Gerak Liquid Glass UI: Action button dan Toast (13 Desember 2026)

Bagian 29k1. Sumber: kode MIT di github.com/bilalgursen/liquid-glass (`glass-action-button.tsx`, `glass-gather.ts`, `glass-sweep.ts`, `glass-wave-model.ts`, `glass-wave-renderer.ts`) dan rekaman Chrome di situs dokumentasi (407 frame Action button, 168 frame Toast, 900 × 700). Yang diambil hanya mekanisme dan angkanya. Teks, warna dan aset demo tidak dipakai.

## Toast: yang membuat "tarikan lalu riak air"

Yang bergerak sebagian besar adalah **halaman di bawah** toast. Toast sendiri tumbuh 0,8 → 1 di tempatnya.

| Waktu | Yang terjadi | Angka di sumber (`GATHER`) |
| --- | --- | --- |
| 0–360 ms | Halaman di sekitar titik toast tertarik ke arah titik itu. Lingkaran di sekelilingnya kabur, sedangkan titiknya tetap tajam. | `in` 360 ms, `pull` 0,16, `falloff` 0,45 × `span`, `haze` 16 px, `span` 420 px |
| ±50 % | Toast muncul (pudar 200 ms, skala 0,8 → 1, pegas ζ 0,6 ±650 ms). | lihat `liquid-glass-motion.md` di skill |
| 360–580 ms | Halaman dilepas: tarikan hilang dengan kurva (1 − t/220)². | `release` 220 ms |
| 360–1460 ms | Satu puncak riak menjalar keluar dari titik. Puncak mendorong halaman 22 px, lembah 2,6 lebar di belakangnya menarik balik 8 px. Di belakang puncak ada kabur 14 px dan garis warna tipis (merah dan biru dipisah 2 px). | `run` 1100 ms, `crest` 22, `trough` 8, `wake` 14, `split` 2, `tight` 28, `reach` 1,15 × `span` |

Kurva: tarikan masuk `ease(p) × p`, puncak berjalan `1 − (1 − k)^2.4`, pudar `(1 − k)^1.2`. Tanpa WebGL2 atau dengan gerak dikurangi, tidak ada efek halaman.

Yang terlihat di rekaman: frame 971–1050 ms toast samar dan kecil, teks halaman di bawahnya bergeser dan kabur. Frame 1257–1439 ms garis hijau dan merah muda tipis melintas di teks "different places", yaitu puncak riak yang lewat.

**Selisih dengan island Tane sekarang:** island hanya meremas kapsul (0,955 × 0,93) dan menggambar satu cincin garis putih di luarnya. Layar di bawahnya diam. Perbaikan 29k2: shader AGSL (Android 13+) di lapisan layar yang menjalankan rumus yang sama; Android 8–12 tetap memakai cincin garis.

## Action button: animasi sesudah "Deploying"

Nama mekanismenya `sweep`. Kata dokumennya: satu per aplikasi, untuk satu aksi yang mengubah seluruh layar.

| Waktu (rekaman) | Yang terjadi |
| --- | --- |
| 0 ms | Tombol ditekan. Tetes panah meleleh masuk ke badan tombol dan tetap menyatu. |
| sampai ≥1,5 dtk | Label "Deploying" masuk huruf demi huruf (0,25 dtk per huruf, jeda 0,01 dtk, dari kabur 10 px). Halaman condong pelan ke arah tombol selama pekerjaan berjalan (`gather` 1500 ms, `hold` 1,35). |
| saat berhasil | Kaca tombol mengembang sekali (`pulse`), label "Deployed" masuk huruf demi huruf, centang menggambar diri dalam 0,54 dtk. Halaman didorong lebih jauh (`strike` 1,8, `snap` 700 ms). |
| +0–3,4 dtk | Gelombang cincin keluar dari tombol (`from: 'center'`). Depannya berupa lensa yang menggembungkan halaman (amplitudo 20,4, lebar 90), kabur bertahap (10,8 px; 54 di depan, 144 di belakang), pita warna (depan 78, ekor 180, kekuatan 0,6) dan garis terang 1,5 px. Kurva depan `cubic-bezier(.22, 1, .36, 1)`, tempuh 3,43 dtk. |
| sesudah depan lewat | Tepi layar menyisakan cahaya warna (lebar 14, kekuatan 0,6) yang memudar 2,5 dtk. Ada 89 titik cahaya kecil di jejaknya (umur 3,9 dtk). |
| ±5 dtk | Tombol kembali ke warna aslinya, "Deployed ✓" tetap. |

Palet bawaan untuk tipe `center` adalah **hijau** (`PALETTES.green`), cocok untuk Tane. Demo memakai biru lewat `colors`.

**Penerapan di Tane (29k3):** momen sekali jadi saat siram dicatat. Layar condong ke tombol selama menyimpan, tombol mengembang sekali, label masuk huruf demi huruf, lalu satu gelombang cincin hijau keluar dari tombol dan cahaya tepi memudar. Tidak berulang: siram berikutnya di pot yang sama memakai umpan balik biasa sampai bacaan baru masuk. Gerak dikurangi: hanya label dan centang.

## Referensi di luar Liquid Glass UI (29k8, disetujui Maliq 13 Des ±11.50)

Yang diambil hanya mekanismenya. Tampilan, warna, dan bidang asal (misalnya Evil Charts yang condong ke keuangan) tidak dipakai. Semuanya dipadukan dengan tema Tane. Ciri Tane: **setiap gerak adalah air atau tumbuh** (meresap, mengisi, beriak, bertunas). Kata kerja dasarnya tetap dari Liquid Glass UI. Bila gerak referensi kurang halus atau tidak jelas, acuannya web Liquid Glass UI.

| Tempat di Tane | Acuan dasar (Liquid Glass UI) | Dipadukan dengan | Ciri Tane | Bagian |
| --- | --- | --- | --- | --- |
| Island tiba | Toast `arrive` + `gather` | [Morphing Island Navbar](https://21st.dev/@abushaidislam7/components/morphing-island-navbar), [beUI](https://beui.dev) (kapsul berubah mengikuti isi) | halaman beriak seperti air ditetesi | 29k2 ✓ |
| Siram dicatat | Action button `sweep` | [Success Check](https://21st.dev/@connor_b10a638f/components/honest-success-check) (centang menggambar diri), [Particle Button](https://21st.dev/@kokonutd/components/particle-button) (titik cahaya) | cincin air hijau menyapu layar, titik embun di jejaknya | 29k3 ✓ |
| Pemilih pot di Aktivitas | Select `stretch` | [Smooth Dropdown](https://21st.dev/@0xUrvish/components/smooth-dropdown), [Select](https://21st.dev/@micka_design/components/select) (daftar tumbuh dari tombol, sorotan berpindah) | daftar memanjang seperti tetes yang jatuh | 29k4 |
| Kartu fokus Hari ini | Toast `arrive` (riak) | [Liquid Glass Checkout](https://21st.dev/@gughigug/components/liquid-glass-checkout) (permukaan air di kartu) | tinggi air = kelembapan pot; "Sudah disiram" menaikkan air dengan satu tetes | 29k5 |
| Menu "+" dan cuaca | Menu `grow`, Popover `unfold` | — | tumbuh dari tombolnya seperti tunas | 29k6 |
| Angka kelembapan, saldo Sinar | — | [transitions.dev](https://transitions.dev) (angka di drum, tanpa kabur) | angka naik seperti air mengisi | 29k7 |
| Grafik Aktivitas | — | [Evil Charts](https://evilcharts.com) (batang masuk bergradasi, sorotan saat disentuh) | batang sebagai kolom air: gradasi tanah ke air, bukan grafik saham | 29k7 |
| Ritme tujuh hari | — | [Bencho](https://bencho.dev) heat map (sel menyala berurutan) | sel terisi seperti air meresap, 30–40 ms per sel | 29k7 |
| Luna (asisten) | — | [affectUI](https://affectui.com) (keadaan berpikir) | cahaya bernapas pelan, bukan pemintal | sesudah 29k |
| Suara baru | — | [Bencho](https://bencho.dev) (suara dibuat dengan kode, MIT) | nada air: meluncur naik saat mengisi, turun saat surut | tiap bagian |

Tidak dipakai: [Multi-State Action Button](https://21st.dev/@themeocean/components/multi-state-action-button-with-micro-animations). Catatan siram Tane langsung tersimpan tanpa keadaan memuat, jadi efeknya terlalu umum untuk Tane.

## Penerapan 13 Desember · Codex

Android 29k4–7 sudah diterapkan. Pemilih mengikuti [Select](https://liquidglass.onemorethink.dev/docs/select), tombol tambah mengikuti [Dropdown Menu](https://liquidglass.onemorethink.dev/docs/dropdown-menu), dan cuaca mengikuti [Popover](https://liquidglass.onemorethink.dev/docs/popover). Animasi air memakai satu suara dari 29k3. [Checkpoint 29k](2026-12-13-29k-codex.md) memuat pengukuran, bukti, adaptasi iOS dan sisa verifikasi.

## Lisensi

Liquid Glass UI: MIT (Onemorethink). Distortion Waves: MIT (Jakub Antalik, libraries.dev/waves). GlimmScope: MIT (Noman Ijaz, glimm.dev). Kode Tane ditulis ulang native; atribusi masuk `docs/ACKNOWLEDGMENTS.md` saat 29k2/29k3 diterapkan.
