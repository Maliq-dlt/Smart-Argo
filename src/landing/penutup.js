// Waktu bagian penutup. z: 0..17 mengikuti gulir. Gambarnya di akhir.js dan dunia.js, tulisannya di index.html.
// 0 gelap, 0,6 tanah muncul, 1,15 retak menjalar, 1,75 terbelah, 2,3 kata menyala, 3,9 ruang jadi krem, 5,3 kartu, 7,6 ulasan tanaman, 11 deretan kartu produk, 14,3 nama, 16,1 kaki halaman
import { antara, jepit } from './dunia.js';
const PILIHAN = [
  ['Cabai', 'Suka matahari dan tanah yang tidak pernah benar-benar kering. Kalau telat disiram, daunnya langsung protes.', ['Haus di bawah 39%', 'Terlalu basah di atas 88%', 'Betah di pH 5,8 sampai 6,8']],
  ['Bawang merah', 'Umbinya gampang busuk kalau tanahnya becek. Lebih baik agak kering daripada kebanyakan air.', ['Haus di bawah 28%', 'Terlalu basah di atas 81%', 'Betah di pH 5,8 sampai 6,8']],
  ['Tanaman lain', 'Belum ada di daftar? Tane mengamati dulu kebiasaannya, tidak menebak.', ['Bacaannya tetap tampil', 'Ditulis "Mengamati"', 'Batasnya belum ditentukan']],
];
export function buatPenutup({ k, L, tulis, tulisan, tampil, tegakLayar, putaran }) {
  const $ = (s) => document.querySelector('#akhir ' + s), semua = (s) => [...document.querySelectorAll('#akhir ' + s)], no = (el) => tulisan.findIndex((o) => o.el === el), campur = (a, b, t) => a + (b - a) * t;
  const bagian = document.querySelector('#akhir'), kecil = $('.siram'), cukup = $('.cukup'), wadah = $('.kartu-kartu'), kartu = semua('.kartu'), roda = $('.roda ul'), kepala = $('.kepala'), daftar = $('.ulas'), ulasan = semua('.ulas li').map((el) => ({ el, kata: no(el.querySelector('blockquote')), nama: no(el.querySelector('p')), foto: el.querySelector('img') }));
  const deret = $('.deret'), rel = $('.rel'), foto = semua('.rel figure'), khayal = $('.khayal'), nama2 = $('.nama2'), pilih = $('.pilih'), jelas = $('.jelas'), sifat = $('.sifat'), kaki = document.querySelector('#kaki'), ajak = $('.ajak');
  for (const li of [...roda.children]) roda.append(li.cloneNode(true));
  const N = Object.fromEntries(Object.entries({ kecil, cukup, k1: kepala.children[0], k2: kepala.children[1], khayal, nama2, kaki1: kaki.children[0], kaki2: kaki.children[1] }).map(([n, el]) => [n, no(el)])), angka = $('.hijau b');
  const tombol = semua('.pilih button'); let ganti = 0;
  tombol.forEach((b, i) => b.addEventListener('click', () => { tombol.forEach((x) => { x.ariaPressed = String(x === b); }); clearTimeout(ganti); for (const e of [jelas, sifat]) e.classList.add('ganti'); ganti = setTimeout(() => { jelas.children[0].textContent = PILIHAN[i][0]; jelas.children[1].textContent = PILIHAN[i][1]; [...sifat.children].forEach((li, j) => { li.textContent = PILIHAN[i][2][j]; }); for (const e of [jelas, sifat]) e.classList.remove('ganti'); }, k.diam ? 0 : 190); }));
  // papan ketik: tautan di kaki halaman tetap bisa dicapai lewat Tab, jadi halaman ikut bergulir ke sana
  ajak.addEventListener('focus', () => { if (kaki.style.visibility === 'hidden') scrollTo(0, document.documentElement.scrollHeight); });
  const A = L.A = { atas_: 0, ada: 0, gelap: 0, tanah: 0, terang: 0, retak: 0, kupas: 0, krem: 0, sapu: 0, telan: 0, bayang: 0, benih: 0, kartu: null, kataX: 0, kataY: 0, lebarK: .9, tutup: false }, HENTI = [3.700, 6.600, 8.300, 9.050, 9.750, 10.450, 11.050, 12, 12.900, 13.800, 15.800, 17];
  // retak menjalar tersendat-sendat: diam sebentar, lalu "krek" beberapa jengkal. Tetap mengikuti gulir, jadi tidak berkedip
  const krek = (q) => { const n = 6, f = q * n, i = Math.min(n - 1, Math.floor(f)), u = f - i; return (i + jepit(u * 1.7) ** 3 * (4 - 3 * jepit(u * 1.7))) / n; };
  // foto diurai dulu, lalu semuanya digambar samar sebentar ketika pengunjung masih jauh di atas
  let hangat = 0; Promise.allSettled(semua('img').map((g) => g.decode())).then(() => { hangat = 1; });
  function atur(z, t) {
    if (hangat > 0 && z <= 0 && !document.body.classList.contains('memuat')) { bagian.classList.toggle('hangat', hangat < 6); hangat = hangat < 6 ? hangat + 1 : 0; } else if (z > 0 && bagian.classList.contains('hangat')) bagian.classList.remove('hangat');
    const d = k.diam, m = (a, b) => d ? +(z >= (a + b) / 2) : antara(z, a, b), l = (a, b) => d ? +(z >= (a + b) / 2) : jepit((z - a) / (b - a)), tegak = tegakLayar(), a = innerWidth / innerHeight, h = innerHeight; L.z = z;
    document.body.classList.toggle('siang', z > 4.300 && z < 7.760);
    if (z <= 0) { L.jatuh = null; A.tutup = false; A.kartu = null; for (const el of [kecil, cukup, wadah, kepala, daftar, deret, khayal, nama2, pilih, jelas, sifat, kaki]) tampil(el, false); return; }
    // gelap, tanah, retak, terbelah, kata menyala
    A.gelap = z < 7 ? m(.120, .600) : 0; A.tutup = z >= .620 && z <= 7.150; A.ada = z >= .620 && z < 8.150 ? 1 : 0; A.tanah = !d && z > .600 && z < 3.300 ? 1 : 0; A.terang = l(.640, 1.350); A.retak = krek(l(1.150, 1.800)); A.kupas = l(1.740, 3); A.sapu = l(2.250, 3.450);
    A.atas_ = m(7.500, 8.400) * (1 - .55 * m(14.900, 15.600)) * (1 - m(16, 16.700)); A.krem = l(3.900, 4.900); A.bayang = m(4.200, 5.100); A.telan = l(7.250, 8.050); const naik = m(5, 5.750), pergi = m(6.900, 7.550); A.kataY = campur(0, tegak ? .300 : .300, naik) + 1.120 * pergi; A.lebarK = tegak ? .92 : campur(Math.min(.93, 1.62 / a), Math.min(.62, 1.08 / a), naik);
    const adaK = z > 2.700 && z < 7.600; tampil(kecil, adaK); tampil(cukup, adaK); if (adaK) { const s = A.lebarK * innerWidth, T = h * (.5 - A.kataY); bagian.style.setProperty('--em', `${(s * .1995).toFixed(1)}px`); kecil.style.transform = `translate3d(${((innerWidth - s) / 2 + s * .024).toFixed(1)}px,${(T - s * .1080 - kecil.offsetHeight).toFixed(1)}px,0)`; cukup.style.transform = `translate3d(0,${(T + s * .1000).toFixed(1)}px,0)`; }
    tulis(N.kecil, l(3, 3.350), 0); tulis(N.cukup, l(3.150, 3.650), 0);
    tampil(wadah, z > 5.300 && z < 7.700); kartu.forEach((e, i) => { const q = d ? +(z >= 5.700) : 1 - (1 - jepit((z - 5.350 - i * .170) / .850)) ** 3; e.style.transform = `translate3d(0,${((1 - q) * 62 - pergi * (112 + i * 5)).toFixed(2)}svh,0) rotate(${((1 - q) * (i - 1) * 4).toFixed(2)}deg)`; });
    wadah.style.transform = tegak ? `translate3d(${(-m(6.100, 6.900) * Math.max(0, wadah.scrollWidth - innerWidth + 2 * wadah.offsetLeft)).toFixed(1)}px,0,0)` : '';
    if (z > 5.200 && z < 7.800) { roda.style.transform = `translate3d(0,${(-(((d ? 1 : t / 1000 * .32) % 5) / 10) * 100).toFixed(3)}%,0)`; const n = `${Math.round(39 * m(5.550, 6.250))}%`; if (angka.textContent !== n) angka.textContent = n; }
    // Tane: jatuh ke tengah, berputar selama ulasan lewat, tertutup kartu produk, muncul lagi di balik namanya, turun ke bawah nama, lalu jatuh keluar
    const g = putaran(), s1 = tegak ? Math.min(.110, .26 * a) : .165, s2 = tegak ? Math.min(.160, .34 * a) : .235, s3 = tegak ? Math.min(.092, .21 * a) : .135;
    if (z > 7.150) {
      Object.assign(L, { urai: 0, mundur: 0, dekat: 0, makro: 0, pucat: 0, balik: 0, kaca: 0, redup: 1, naik: 1, garis: 0, hurufA: 0 });
      const masuk = d ? 1 : 1 - (1 - jepit((z - 7.650) / 1.050)) ** 3, kembali = m(13.600, 14.350), turun = m(14.950, 15.650), keluar = d ? +(z > 16.500) : antara(z, 16.050, 16.950), hidup = d ? 0 : t / 1000;
      const yA = tegak ? campur(.250, .010, m(10.850, 11.600)) : .070, yB = tegak ? .110 : .060, yC = tegak ? .005 : -.175; let y = campur(campur(1.250, yA, masuk), yB, kembali); y = campur(y, yC, turun) - 1.500 * keluar + .010 * Math.sin(hidup * .7);
      L.jatuh = { x: d ? 0 : .012 * Math.sin(hidup * .5), y, s: campur(campur(s1, s2, kembali), s3, turun), rx: campur(campur(.30 + .16 * Math.sin(z * 1.9), .10, kembali), .20, turun) + .5 * (1 - masuk), ry: campur((z - 8) * 1.900, 0, kembali) - .420 * kembali + (1 - masuk) * 3 + .200 * Math.sin(hidup * .32) + g + keluar * 2, rz: campur(.42 - .30 * Math.sin(z * 1.2), .10, kembali) + keluar * .6 };
    } else L.jatuh = null;
    // ulasan: satu daftar yang ikut naik; yang sedang di tengah terang, sisanya meredup
    tampil(kepala, z > 7.900 && z < 9.300); const naikU = campur(0, -h * .75, m(8.350, 9.200)); kepala.style.transform = `translate3d(0,${naikU.toFixed(1)}px,0)`; kepala.style.opacity = (1 - m(8.380, 8.600)).toFixed(3); tulis(N.k1, l(8, 8.380), 0); tulis(N.k2, l(8.150, 8.480), 0);
    const adaU = z > 8.200 && z < 11.700; tampil(daftar, adaU); if (adaU) {
      const H = daftar.offsetHeight, y0 = campur(h * 1.020, h * .420 - H, (z - 8.300) / 3); daftar.style.transform = `translate3d(0,${y0.toFixed(1)}px,0)`;
      for (const u of ulasan) { const atas = y0 + u.el.offsetTop, tg = u.el.offsetHeight, tengah = (atas + tg / 2) / h, f = jepit(1.350 - Math.abs(tengah - (tegak ? .84 : .54)) * (tegak ? 2.100 : 2.500)); u.el.style.opacity = ((.16 + .84 * f * f * (3 - 2 * f)) * jepit((atas / h + (tegak ? -.300 : .030)) / (tegak ? .140 : .110))).toFixed(3); const q = d ? 1 : jepit((.98 - atas / h) / .30); tulis(u.kata, q, 0); tulis(u.nama, d ? 1 : jepit(q * 1.4 - .4), 0); u.foto.style.transform = `translate3d(0,${(-(tengah - .5) * 9).toFixed(2)}%,0) scale(1.16)`; } }
    // kartu produk: naik dari bawah, lalu berjalan ke samping. Tanah dan bendanya tetap, latar jauh, tulisan, dan serpihan bergeser dengan jarak yang berbeda
    const adaD = z > 11 && z < 14.750; tampil(deret, adaD); tampil(khayal, z > 11.500 && z < 14.300); tulis(N.khayal, l(11.600, 11.950), l(13.950, 14.250)); if (adaD) {
      const W = rel.offsetWidth, tepi = kepala.offsetLeft + (parseFloat(getComputedStyle(kepala).paddingLeft) || 24), X = campur(tepi, -W - 20, d ? jepit((z - 11.350) / 3.300) : jepit((z - 11.500) / 3.200)); rel.style.transform = `translate3d(${X.toFixed(1)}px,${(d ? 0 : (1 - m(11, 11.620)) * h * 1.02).toFixed(1)}px,0)`;
      const y0 = rel.offsetTop + (d ? 0 : (1 - m(11, 11.620)) * h * 1.02), bulat = innerWidth * .010 + 6; A.kartu = []; foto.forEach((el, i) => { const x = X + el.offsetLeft, w = el.offsetWidth; if (x < innerWidth + 4 && x + w > -4 && y0 < h) A.kartu.push({ i, x, y: y0, w, h: el.offsetHeight, bulat, q: d ? 0 : jepit((x + w / 2 - innerWidth / 2) / (innerWidth / 2 + w / 2), -1, 1) }); }); } else A.kartu = null;
    // nama: besar di depan Tane, lalu naik memberi tempat untuk sketsa, pilihan tanaman, dan penjelasannya
    const turun = m(14.950, 15.650), tutup = m(16, 16.350); L.sketsa = z > 14.300 ? m(14.900, 15.500) * (1 - m(16.100, 16.600)) : L.sketsa; tampil(nama2, z > 14.200 && z < 16.500); tulis(N.nama2, l(14.300, 14.800), l(16, 16.350)); nama2.style.transform = `translate3d(0,${(campur(50, tegak ? 20 : 25, turun)).toFixed(2)}svh,0) translateY(-50%) scale(${campur(1, tegak ? .86 : .66, turun).toFixed(4)})`;
    const gp = m(15.250, 15.700) * (1 - tutup); for (const [e, a_] of [[pilih, 0], [jelas, .10], [sifat, .18]]) { tampil(e, gp > .01); e.style.setProperty('--g', jepit((gp - a_) / (1 - a_)).toFixed(3)); }
    A.benih = m(16.050, 16.900); tampil(kaki, z > 16.300); kaki.style.setProperty('--g', m(16.350, 16.750).toFixed(3)); tulis(N.kaki1, l(16.400, 16.850)); tulis(N.kaki2, l(16.600, 16.900));
  }
  return { atur, henti: (z) => HENTI.reduce((p, q) => Math.abs(q - z) < Math.abs(p - z) ? q : p) };
}
