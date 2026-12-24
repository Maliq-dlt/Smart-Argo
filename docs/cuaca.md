# Cuaca di Tane

Cuaca memberi konteks untuk tanaman di luar ruangan. Gunakan bacaan sensor pot untuk menilai kondisi tanah. Suhu udara dan suhu tanah adalah dua pengukuran berbeda.

## Sumber data dan tampilan

- Layanan `weather-forecast` menyediakan data Open-Meteo untuk lokasi luar ruangan dengan koordinat. Saat menampilkan hasilnya, cantumkan sumber dan waktu data.
- Web memuat cuaca untuk pot terpilih dan pot utama setelah kebun akun tersedia. [Pemetaan lokasi](../src/lib/potAssistant.ts) mengikuti slot dan lokasi pot. [Pemuat cuaca](../src/lib/usePotWeather.ts) menggabungkan sel yang sama, memperbarui setiap 15 menit, dan mengabaikan hasil lama ketika lokasi berganti.
- [Detail tanaman](../src/components/tane/PlantDetailScreen.tsx) memakai jam setempat dari Open-Meteo untuk warna langit dan cahaya tanaman. Hujan dan badai tetap terlihat pada malam hari. Suhu udara, sumber dan jam muncul di label cuaca. Aplikasi menghormati preferensi gerakan berkurang. Pertanyaan cuaca tidak memerlukan model AI.
- Android menampilkan cuaca sebagai langit di belakang pot, lengkap dengan arah angin (`windFrom`) dan jamnya; lihat [README Android](../android/README.md#cuaca-di-hari-ini). iOS memakai `Garden.Site.weatherLocation` pada panggung dan permintaan cuaca. Untuk data nyata, pilih lokasi luar ruangan atau atap dan isi kedua koordinat. Ketika lokasi tidak tersedia, aplikasi tidak menebak cuaca dari nama tempat.
- Model di [weather.ts](../src/lib/weather.ts) membedakan contoh dari respons penyedia. Data latihan tetap terpisah dari pengukuran perangkat.

- **Fungsi `weather-forecast`** (`supabase/functions/weather-forecast/`) berjalan di Supabase dan di gateway lokal. Ia hanya melayani sesi yang masih hidup (diperiksa ke Auth); token yang dikenal tetapi tidak sah dijawab 401, Auth yang tidak terjangkau dijawab 503 supaya browser tidak mengeluarkan pengguna. `npm test` tidak pernah memanggil jaringan; gateway lokal memanggil Open-Meteo sungguhan.
- **Model dan adapter**: `src/lib/weather.ts` memuat `WeatherSnapshot`, `simulatedWeather`, `fromOpenMeteo`, `parseSnapshot` (memeriksa jawaban fungsi di browser), `simKind` (badai tampil sebagai hujan, langit cerah yang panas sebagai terik) dan `weatherNote`.
- Fixture `tests/fixtures/open-meteo-forecast.json` **ditulis tangan** mengikuti bentuk respons yang terdokumentasi, bukan rekaman nyata.

## Penyedia dan syaratnya

Syarat berikut diperiksa dari halaman resmi masing-masing pada 2026-11-15. Periksa lagi sebelum mengaktifkan, karena syarat bisa berubah.

| Penyedia | Kuota gratis | Syarat penting | Cocok untuk |
| --- | --- | --- | --- |
| Open-Meteo | 10.000 permintaan per hari | Gratis hanya untuk **penggunaan non-komersial**; untuk komersial perlu paket berbayar. Tanpa kunci API. | Adapter pertama, demo, dan portofolio |
| BMKG (data prakiraan terbuka) | 60 permintaan per menit per IP | Per kelurahan; atribusi ke BMKG wajib; **izin tertulis** bila dipakai untuk komersial atau diintegrasikan ke produk pihak ketiga | Target produk di Indonesia |
| WeatherAPI.com | 100.000 permintaan per bulan | Paket gratis menyebut boleh untuk aplikasi komersial; prakiraan 3 hari | Cadangan bila Open-Meteo tidak boleh dipakai |
| MET Norway (Locationforecast) | Tanpa kunci, dengan batas wajar | Wajib mengirim `User-Agent` yang mengenali aplikasi dan kontaknya | Pilihan lain bila perlu |

Urutan: **Open-Meteo dulu** (adapter sudah ada), **BMKG** sebagai target setelah izin tertulis didapat, **WeatherAPI.com** sebagai cadangan.

## Privasi

- Koordinat yang dikirim ke penyedia dibulatkan ke dua desimal (sekitar 1 km), dikirim lewat fungsi server (bukan dari browser), dan tidak disimpan bersama identitas akun.
- Pot dalam ruangan tidak memanggil cuaca sama sekali.
- Mode latihan Android memanggil Open-Meteo langsung dari HP untuk satu pot, selalu dengan titik tengah kota Bandung. Lokasi dan data pengguna tidak dikirim.
- Cuaca tidak ikut ke data komunitas (Fase 7).

## Menambah penyedia

Tulis adapter murni `fromXxx(json): WeatherSnapshot` di `src/lib/weather.ts` (kode kondisi penyedia ke lima `Condition`, nilai tak dikenal jatuh ke `berawan`, respons yang tidak terbaca melempar galat), tambahkan fixture dan tesnya, lalu pakai di fungsi server. Fungsi tidak boleh memanggil jaringan dari tesnya.
