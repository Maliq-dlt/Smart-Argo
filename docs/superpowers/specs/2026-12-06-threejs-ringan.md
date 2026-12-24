# Tane · model perangkat 3D pada landing

> Landing yang dibahas di sini dihapus pada 24 Desember 2026. Landing yang berlaku ada di `src/landing/`.

## Implementasi yang tersedia

deviceModel.ts membuat badan perangkat dengan `SphereGeometry(1, 88, 64)`. Sambungan memakai geometri pita tersendiri melalui `buildSeamRibbon`. Shader memakai `uFrost` untuk mengubah tampilan permukaan tanpa mengganti material. deviceStage.ts mengelola render dan pelepasan sumber daya.

Angka dan alternatif di bawah berasal dari analisis 6 Desember 2026 sebelum perubahan geometri. Gunakan kode saat ini saat membandingkan performa dan catat perangkat, resolusi serta kondisi pengukuran.

## Kondisi awal 6 Desember

Three.js hanya dipakai di model perangkat 3D landing (`src/components/device/deviceModel.ts`, 540 baris, 38 `Mesh`). Panggungnya diatur `deviceStage.ts`. Simulator dan dashboard tidak memakai WebGL.

Yang sudah baik dan jangan diubah:
- Three dimuat sebagai chunk dinamis (`import('./deviceModel')`).
- Satu renderer dipakai bergantian oleh semua slot.
- `IntersectionObserver` menghentikan `requestAnimationFrame` bila tidak ada slot di layar.
- `prefers-reduced-motion` dihormati.
- DPR dibatasi 1,5 di layar < 768 px dan 2 di layar lain.
- `dispose()` lengkap.

Sumber beban yang terlihat di kode:

| # | Temuan | Baris | Dugaan biaya |
| --- | --- | --- | --- |
| 1 | Badan `SphereGeometry(1, 192, 144)` (±55 rb segitiga) dipakai **dua kali**: badan dan garis sambungan (`seam`, geometri sama, diklip) | 94, 116 | Vertex ×2, plus varian shader dengan clipping plane |
| 2 | `shadowMap.type = VSMShadowMap`, dua lampu memberi bayangan (`sun`, `key`), digambar ulang tiap frame | 54–55, 315, 320 | Dua render tambahan per frame + blur VSM |
| 3 | `preserveDrawingBuffer: true` | 51 | Di sebagian GPU mobile buffer harus disalin tiap frame |
| 4 | `antialias: true` pada DPR 2 | 51–52 | MSAA 4× di resolusi penuh |
| 5 | `MeshPhysicalMaterial` dengan sheen dan thickness (badan, panel, baja) | 108, 131, 164 | Shader fragmen paling mahal di Three |
| 6 | Puluhan mesh kecil: akar (`TubeGeometry` per akar), manik, partikel, cincin denyut | 260–300 | Banyak draw call kecil |
| 7 | Tekstur kanvas papan sirkuit dan daun dibuat saat jalan | 87, 135–192 | Waktu muat awal, bukan per frame |

## Langkah ukur (wajib sebelum mengubah)

1. Chrome DevTools Performance, 10 detik di setiap mode slot, CPU 4× lebih lambat: catat waktu frame rata-rata dan p95 serta jank.
2. `renderer.info` (render.calls, render.triangles, programs.length) dicetak sekali per mode.
3. Spector.js satu frame: jumlah draw call dan pass bayangan.
4. Uji di HP Android menengah (Chrome remote debugging), bukan hanya laptop.

## Teknik, urut dampak per usaha

1. **Bayangan statis.** Model berputar pelan dan lampu diam, jadi bayangan tanah bisa di-*bake* ke tekstur (atau `shadowMap.autoUpdate = false` lalu `needsUpdate = true` hanya saat mode berganti). Ganti VSM dengan `PCFSoftShadowMap` di satu lampu saja. Dugaan: −2 pass per frame.
2. **Satu geometri badan yang lebih hemat.** Turunkan badan ke ±96×72 segmen (permukaan halus tetap halus berkat normal map atau `computeVertexNormals`). Sambungan cukup berupa `TorusGeometry` tipis di garis `SEAM`, bukan badan kedua yang diklip. Dugaan: −75% segitiga dan satu program shader berkurang.
3. **Render sesuai permintaan.** Saat tidak ada animasi (mode diam, tanpa denyut atau putaran), jangan gambar tiap frame. Gambar ulang hanya saat ukuran, tema, atau mode berganti (pola frameloop *on-demand*).
4. **Hapus `preserveDrawingBuffer`** kecuali benar-benar dipakai untuk tangkapan. Kalau dipakai untuk poster, ambil sekali dengan `renderer.render` + `toDataURL` sebelum frame berikutnya.
5. **Resolusi adaptif.** Ukur waktu frame bergerak (rata-rata 30 frame). Bila > 20 ms, turunkan DPR bertahap (2 → 1,5 → 1,25), naikkan lagi bila longgar. Antialias bisa dimatikan pada DPR ≥ 2 (piksel sudah rapat).
6. **Gabung mesh kecil.** Akar: satu `BufferGeometry` hasil `mergeGeometries`. Manik dan partikel: `InstancedMesh` (satu draw call per jenis).
7. **Material.** `MeshPhysicalMaterial` hanya untuk badan. Baja dan panel cukup `MeshStandardMaterial` dengan `envMapIntensity` yang sama, karena perbedaannya tidak terlihat di ukuran slot.
8. **Prakompilasi shader** dengan `renderer.compileAsync(scene, camera)` saat chunk dimuat, supaya frame pertama setiap mode tidak tersendat.
9. **Tekstur.** Bila ada tekstur bitmap nanti: KTX2/Basis lewat `KTX2Loader`. Geometri dari berkas: Draco atau Meshopt. Sekarang tidak ada aset berkas, jadi tidak perlu.

## Kriteria selesai

- Waktu frame p95 ≤ 16,7 ms di HP menengah dan draw call turun minimal 40%. Tangkapan poster sebelum/sesudah dibandingkan berdampingan di 1440/768/390 px, terang dan gelap, tanpa beda yang terlihat.
- `node tests/landing-browser.mjs` tetap lulus. Kurangi gerak tetap tanpa animasi.

## Verifikasi lanjutan

Ukur waktu frame, jumlah panggilan gambar dan penggunaan memori pada perangkat sasaran. Periksa juga keadaan tab tersembunyi serta mode tanpa animasi. Uji pergantian tab aplikasi tidak mengukur performa model 3D pada landing.
