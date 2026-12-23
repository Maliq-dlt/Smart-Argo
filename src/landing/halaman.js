import Lenis from 'lenis';
import { buatDunia, antara, jepit } from './dunia.js';
import { buatPenutup } from './penutup.js';

export async function jalankan() {

const $ = (s) => document.querySelector(s), akar = document.documentElement.style;
const tenang = matchMedia(document.documentElement.dataset.still === 'true' ? 'all' : '(prefers-reduced-motion: reduce)');
const nama = $('#nama').parentElement, pindai = $('#pindai'), lanjut = $('#lanjut');
// ---------- tulisan. huruf: muncul satu per satu dari kiri. turun: tersingkap dari atas ke bawah. naik: dari bawah ke atas.
const tulisan = [...document.querySelectorAll('[data-tulis]')].map((el) => {
  const jenis = el.dataset.tulis, abjad = [];
  if (jenis === 'huruf') {
    const isi = el.textContent, teks = isi.replaceAll('*', ''), baca = document.createElement('span'), rupa = document.createElement('span'); baca.className = 'baca'; baca.textContent = teks; rupa.ariaHidden = 'true'; el.replaceChildren(baca, rupa);
    for (const [i, kata] of isi.split(' ').entries()) { if (i) rupa.append(' '); const w = document.createElement('span'); w.className = kata[0] === '*' ? 'kata sorot' : 'kata'; for (const h of kata.replaceAll('*', '')) { const x = document.createElement('span'); x.textContent = h; w.append(x); abjad.push(x); } rupa.append(w); }
  }
  return { el, jenis, abjad, lama: '' };
});
document.fonts.ready.then(() => {                         // huruf yang dipecah kehilangan jarak pasangannya (T dan a); hitung lalu kembalikan
  const c = document.createElement('canvas').getContext('2d'), lebar = (x) => c.measureText(x).width;
  for (const o of tulisan) { c.font = `${getComputedStyle(o.el).fontWeight} 100px "Schibsted Grotesk", Geist, sans-serif`; for (const h of o.abjad) { const q = h.previousSibling?.textContent; if (q) h.style.marginLeft = `${((lebar(q + h.textContent) - lebar(q) - lebar(h.textContent)) / 100).toFixed(4)}em`; } }
});
function tulis(n, masuk, keluar = 0) {                    // 0..1 datang, 0..1 pergi; searah, jadi seperti disapu lewat
  const o = tulisan[n], kunci = `${masuk.toFixed(4)} ${keluar.toFixed(4)}`; if (o.lama === kunci) return; o.lama = kunci;
  if (o.jenis !== 'huruf') { o.el.style.setProperty('--a', masuk.toFixed(4)); o.el.style.setProperty('--b', keluar.toFixed(4)); return; }
  const N = o.abjad.length, L = .42;                      // L: panjang kemunculan satu huruf dibanding seluruh kalimat
  o.abjad.forEach((h, i) => {
    const d = i / Math.max(1, N - 1) * (1 - L), a = antara(masuk, d, d + L), b = antara(keluar, d, d + L), x = a * (1 - b);
    h.style.opacity = x.toFixed(3); h.style.filter = x > .995 || x < .005 ? 'none' : `blur(${((1 - x) * .13).toFixed(3)}em)`; h.style.transform = x > .995 ? 'none' : `translate3d(${((1 - a) * .22 - b * .16).toFixed(3)}em,0,0)`;
  });
}
history.scrollRestoration = 'manual'; scrollTo(0, 0);

function gagal(e) {
  console.error(e); document.body.classList.remove('memuat'); pindai.remove(); akar.setProperty('--nama', 1); nama.style.setProperty('--turun', '0px'); nama.style.setProperty('--kecil', .13); tulisan.forEach((_, i) => tulis(i, 1));
  const p = document.createElement('p'); p.className = 'gagal'; p.setAttribute('role', 'alert'); p.textContent = 'Gambar 3D tidak bisa dibuka di browser ini. Tane tetap bisa dicoba lewat tombol di atas.'; document.body.append(p);
}
let dunia;
try { dunia = await buatDunia($('#dunia'), { hemat: matchMedia('(pointer: coarse)').matches }); dunia.siap.catch(gagal); } catch (e) { gagal(e); throw e; }
const k = dunia.keadaan; k.kemajuan ??= 0;
let lenis = null;
const aturGerak = () => { k.diam = tenang.matches; if (k.diam) { lenis?.destroy(); lenis = null; } else { lenis ??= new Lenis({ lerp: .09 }); if (document.body.classList.contains('memuat')) lenis.stop(); } };
aturGerak(); tenang.addEventListener('change', aturGerak);

// ---------- kursor menggoyang; menyeret memutar Tane saat ia melayang
const jari = (e) => { k.jari.set(e.clientX / innerWidth * 2 - 1, e.clientY / innerHeight * 2 - 1); k.sentuh = true; if (e.pointerType === 'mouse') k.kursor.copy(k.jari); };
addEventListener('pointermove', jari, { passive: true });
addEventListener('pointerdown', (e) => { if (!e.target.closest('a,button')) { jari(e); k.ketuk = true; } }, { passive: true });      // ketukan di layar sentuh juga menggoyang
for (const n of ['pointerup', 'pointercancel']) addEventListener(n, (e) => { if (e.pointerType !== 'mouse') k.sentuh = false; });
document.documentElement.addEventListener('pointerleave', () => { k.kursor.set(0, 0); k.sentuh = false; });
let tarik = null, laju = 0, g = 0; let w = 0; const terkunci = () => (g >= 3.05 && g < 5.95) || (g > 7.2 && g < 8.95) || g > 9.95;
addEventListener('pointerdown', (e) => { if (e.pointerType !== 'mouse' || e.button || k.angkat < .8 || terkunci() || e.target.closest('a,button')) return; tarik = e.clientX; laju = 0; e.preventDefault(); document.body.style.cursor = 'grabbing'; });
addEventListener('pointermove', (e) => { if (tarik === null) return; laju = (e.clientX - tarik) / innerWidth * 7; k.tarik.x += laju; tarik = e.clientX; }, { passive: true });
for (const n of ['pointerup', 'pointercancel']) addEventListener(n, () => { tarik = null; document.body.style.cursor = ''; });
lanjut.addEventListener('click', () => { const y = $('#ringan').offsetTop + innerHeight * .55; lenis ? lenis.scrollTo(y, { duration: 1.800 }) : scrollTo(0, y); });

// ---------- kantong benih: bungkus, sobek, jungkir, tancap, tunas. u: 0..5
let u = 0; const kecil_ = $('#sobek .kecil'), PASANG = .950;   // kantong terbuka ditarik dari bawah, lalu mulutnya merapat
function sobekan(p) {
  k.kecilPx = parseFloat(getComputedStyle(kecil_).fontSize);
  const d = k.diam, akhir = u >= 3.5, m = (a, b) => d ? +akhir : antara(u, a, b), l = (a, b) => d ? +akhir : jepit((u - a) / (b - a));
  k.bungkus = d ? !akhir && u > 0 : u >= PASANG; k.turunK = d ? 0 : 1 - antara(u, PASANG, 1.880); k.mulut = d ? 0 : 1 - antara(u, 1.740, 2.180); k.robek = l(2.300, 3.050); k.lempar = l(2.820, 3.420); k.tumpah = l(2.520, 3.560);
  const ada = +(u > 0); k.geserT = d ? 2 - 2 * ada : 1.180 * (1 - antara(u, 1.300, 2.180)) + (u < 1.250 ? 1 : 0); k.nyalaT = m(2.880, 3.480);
  k.lambung = m(2.780, 3.330); k.jungkir = m(2.820, 3.900); k.tancap = m(3.420, 3.960); k.tumbuh = l(3.700, 4.700);
  k.titikT = d ? ada : antara(u, .280, .460); k.garisL = d ? ada : antara(u, .350, 1.900); k.garisB = d ? ada : antara(u, .950, 1.900); k.besarB = m(3.050, 3.900); k.terangB = 1 - .45 * m(3.300, 3.900);
  tulis(7, d ? +(u > 0) : p(5.450, 5.900)); const h = innerHeight, tegak = innerWidth / h < .9, naik = d ? 1 : antara(u, 1.450, 2.180);
  kecil_.style.transform = `translate3d(0,${(tegak ? Math.max(74, h * .5 - Math.max(.355, 2.1 * Math.min(.160, .80 * innerWidth / h / 2.7) + .035) * h - 40) : (1 - naik) * (h * .5 - 18) + naik * ((k.atasT ?? h * .4) - kecil_.offsetHeight - h * .105 * m(3.750, 4.600)) * (1 - k.susut) + (k.teksKecil ? k.teksKecil[0] - kecil_.offsetHeight - k.kecilPx * .75 : 0) * k.susut).toFixed(1)}px,0)`;
}

// ---------- foto di dalam bingkai. v: 0..8,8; foto ketujuh adalah meja 3D, lalu bingkainya melebar
const PANJANG = 8.8, tegakLayar = () => innerWidth / innerHeight < .9;
function pajangan() {
  const v = Math.max(0, g - 10), d = k.diam, m = (a, b) => d ? +(v > 0) : antara(v, a, b); let P = -1 + m(.250, .950);
  let L = d ? 0 : antara(v, .280, .600) * (1 - antara(v, .720, 1.020));                  // kaca menggembung selama foto bergeser, rata lagi saat berhenti
  for (let i = 0; i < 6; i++) { const a = 1.340 + i * .920; P += antara(v, a, a + .720); if (!d) L = Math.max(L, antara(v, a - .040, a + .300) * (1 - antara(v, a + .420, a + .760))); }
  k.lensa = L; k.lebar = d ? +(v > 7) : antara(v, 6.880, 8.000); k.cerita = d ? +(v > 7) : antara(v, 7.700, 8.300); kecil_.style.visibility = k.lebar > .30 || (tegakLayar() && k.lebar > .02) ? 'hidden' : '';
  const pamit = d ? +(w > 0) : jepit(w / .400); tulis(8, d ? +(v > 7) : jepit((v - 7.850) / .600), pamit); tulis(9, d ? +(v > 7) : jepit((v - 8.050) / .500), pamit);
  k.fotoP = P; k.cabut = d ? 0 : antara(v, 0, 1.180); k.tempel = m(1.180, 1.300); k.susut = m(.120, .950); k.deret = m(.450, 1.200); k.terang = Math.max(k.terang, k.cabut);
}

// ---------- tiga bacaan di meja. w: 0..7. Batas angkanya sama dengan aplikasi (referenceFor di src/lib/taneDomain.ts, cabai)
const koma = (n, d = 0) => n.toFixed(d).replace('.', ','), pangkat = (n) => { const e = Math.floor(-n + 1e-9), m = 10 ** (-n - e); return m > 9.949 ? ['1,0', e + 1] : [koma(m, 1), e]; };
const BACA = [
  { nama: 'Kelembapan tanah', min: 0, max: 100, dari: 24, ke: 74, langkah: 1, rupa: (n) => koma(n), satuan: ' persen', tanda: '%', kala: [['Basah', '100%', 100], ['Cukup', '39–88%', 63], ['Kering', '0%', 0]], kabar: (n) => n < 39 ? 'Haus. Waktunya menyiram.' : n <= 88 ? 'Cukup. Belum perlu disiram.' : 'Terlalu basah. Tunggu dulu.', rumus: (n) => [koma(n)] },
  { nama: 'Suhu tanah', min: 10, max: 45, dari: 25, ke: 41, langkah: 1, rupa: (n) => koma(n), satuan: ' derajat', tanda: '°C', kala: [['Panas', '45°C', 45], ['Nyaman', '18–34°C', 26], ['Dingin', '10°C', 10]], kabar: (n) => n > 34 ? 'Panas. Beri sedikit teduh.' : n < 18 ? 'Dingin. Tumbuhnya melambat.' : 'Nyaman untuk cabai.', rumus: (n) => [koma(5.670e-8 * (Math.round(n) + 273.15) ** 4)] },
  { nama: 'pH tanah', min: 4, max: 9, dari: 4.8, ke: 7.7, langkah: .1, rupa: (n) => koma(n, 1), satuan: '', tanda: '', kala: [['Basa', 'pH 9', 9], ['Netral', 'pH 7', 7], ['Asam', 'pH 4', 4]], kabar: (n) => n < 5.5 ? 'Asam. Bunganya biru.' : n < 6.6 ? 'Agak asam. Bunganya ungu.' : n < 7.3 ? 'Netral. Bunganya merah muda.' : 'Basa. Bunganya merah muda.', rumus: (n) => { const [m, e] = pangkat(Math.round(n * 10) / 10); return [m, `−${-e}`]; } },
].map((b, i) => { const el = document.querySelectorAll('#meja .bacaan')[i]; return { ...b, el, nilai: b.dari, tuju: b.dari, kata: el.querySelector('.kabar span'), hidup: [...el.querySelectorAll('.hidup, .hidup2')] }; });
const titik = $('#titik'), skala = $('#skala'), angkaT = titik.querySelector('b'), kala = [...skala.querySelectorAll('span')], pita = [...skala.querySelectorAll('.pita')]; let kini = -1, geser = false;
const setel = (n) => { const b = BACA[kini]; b.dipegang = true; b.tuju = jepit(n, b.min, b.max); }, dariJari = (e) => { const q = skala.getBoundingClientRect(), b = BACA[kini]; setel(b.max - jepit((e.clientY - q.top) / q.height) * (b.max - b.min)); };
titik.addEventListener('pointerdown', (e) => { geser = true; titik.setPointerCapture(e.pointerId); titik.classList.add('dipegang'); e.stopPropagation(); });
titik.addEventListener('pointermove', (e) => { if (geser) dariJari(e); });
for (const n of ['pointerup', 'pointercancel', 'lostpointercapture']) titik.addEventListener(n, () => { geser = false; titik.classList.remove('dipegang'); });
titik.addEventListener('keydown', (e) => { const b = BACA[kini], arah = { ArrowRight: 1, ArrowUp: 1, ArrowLeft: -1, ArrowDown: -1, PageUp: 10, PageDown: -10 }[e.key]; if (arah) setel(b.tuju + arah * b.langkah); else if (e.key === 'Home') setel(b.min); else if (e.key === 'End') setel(b.max); else return; e.preventDefault(); });
const DATANG = [.700, 2.750, 4.900], PERGI = [2.050, 4.050, 6.200];
function bacaan(dt) {
  const d = k.diam, q = k.meja, m = (a, b) => d ? +(w >= (a + b) / 2) : antara(w, a, b), tegak = tegakLayar();
  const A1 = m(.050, .950), A2 = m(2.100, 2.850), A3 = m(4.150, 4.950), campur = (x, y, t) => x + (y - x) * t;
  // kamera: mendekat ke pot cabai, mundur untuk kamera termal, lalu ke hortensia. Di laptop pusatnya digeser ke tengah sisa layar di kanan panel
  const KAM = tegak ? [[1, 0, 0], [1.100, .015, -.300], [1.020, .020, -.270], [1.300, .500, -.300]] : [[1, 0, 0], [1.460, .015, -.135], [1.300, .015, -.070], [1.700, .490, -.145]], a = innerWidth / innerHeight, kam = KAM[0].map((x, i) => campur(campur(campur(x, KAM[1][i], A1), KAM[2][i], A2), KAM[3][i], A3));
  const dasar = Math.max(1, a / 1.7778), batasX = Math.max(0, .8888 - a / 2 / (dasar * kam[0])), batasY = Math.max(0, .5 - .5 / (dasar * kam[0])); q.zoom = kam[0]; q.gx = jepit(kam[1] - (tegak ? 0 : .1575 * a / (dasar * kam[0]) * A1), -batasX, batasX); q.gy = tegak ? Math.max(kam[2], -batasY - (q.kaca ?? 0) / (dasar * kam[0])) : jepit(kam[2], -batasY, batasY);
  q.belah = m(.350, 1.050) * (1 - m(2.050, 2.550)); q.panas = [m(2.100, 2.850), m(4.100, 4.800)]; q.gelap = m(0, .400); const buka = m(.450, 1) * (1 - m(6.250, 6.750)), kartu = BACA[w < 2.300 ? 0 : w < 4.400 ? 1 : 2].el; q.tinggi = (q.tinggi ?? 0) + ((tegak ? kartu.offsetHeight / innerHeight : .315) - (q.tinggi ?? 0)) * (d || buka < .02 ? 1 : 1 - Math.exp(-dt * 6)); q.kaca = buka * q.tinggi;
  BACA.forEach((b, i) => {
    const mulai = DATANG[i], akhir = PERGI[i]; if (!b.dipegang) b.tuju = d ? (w >= mulai ? b.ke : b.dari) : b.dari + (b.ke - b.dari) * antara(w, mulai + .450, akhir - .250);
    b.nilai = d ? b.tuju : b.nilai + (b.tuju - b.nilai) * (1 - Math.exp(-dt * 10));
    const n = b.rupa(b.nilai) + b.tanda; if (b.lama !== n) { b.lama = n; b.rumus(b.nilai).forEach((x, j) => { b.hidup[j].textContent = x; }); }
    const kabar = b.kabar(+b.nilai.toFixed(b.langkah < 1 ? 1 : 0)); if (b.kabarLama !== kabar) { const awal = b.kabarLama === undefined; b.kabarLama = kabar; if (awal || d) b.kata.textContent = kabar; else { b.kata.style.opacity = 0; clearTimeout(b.tunggu); b.tunggu = setTimeout(() => { b.kata.textContent = b.kabarLama; b.kata.style.opacity = 1; }, 190); } }
    const p = (x, l) => d ? +(w >= mulai && w < akhir) : jepit((w - mulai - x) / l), keluar = d ? 0 : jepit((w - akhir) / .300);
    tulis(10 + i * 4, p(.050, .350), keluar); tulis(11 + i * 4, p(.150, .350), keluar); tulis(12 + i * 4, p(.200, .450), keluar); b.el.style.setProperty('--g', (antara(p(0, .400), 0, 1) * (1 - antara(keluar, 0, 1))).toFixed(3)); tulis(13 + i * 4, p(.300, .350), keluar); b.el.style.visibility = w > mulai - .05 && w < akhir + .32 ? 'visible' : 'hidden';
  });
  q.air = BACA[0].nilai / 100; q.suhu = BACA[1].nilai; q.ph = BACA[2].nilai; q.segar = campur(1, antara(BACA[0].nilai, 12, 46), m(.350, 1.050) * (1 - m(2.050, 2.550)));
  // skala di kanan: satu titik yang sama dipakai bergantian untuk tiga bacaan
  const i = w < 2.300 ? 0 : w < 4.400 ? 1 : 2, b = BACA[i], ada = d ? +(w >= DATANG[0] && w < 6.500) : antara(w, .600, .950) * (1 - antara(w, 6.150, 6.450)); if (i !== kini) { if (geser) return; kini = i; titik.ariaLabel = `${b.nama}, contoh bacaan`; titik.ariaValueMin = b.min; titik.ariaValueMax = b.max; pita.forEach((x, j) => x.classList.toggle('ada', j === i)); }
  skala.style.setProperty('--ada', ada.toFixed(3)); skala.style.visibility = ada > .01 ? 'visible' : 'hidden'; const pecah = (b.max - b.nilai) / (b.max - b.min); skala.pecah = d ? pecah : (skala.pecah ?? 0) + (pecah - (skala.pecah ?? 0)) * (geser ? 1 : 1 - Math.exp(-dt * 9)); titik.style.transform = `translate3d(0,${(skala.pecah * skala.offsetHeight).toFixed(1)}px,0)`;
  if (angkaT.textContent !== b.lama) angkaT.textContent = b.lama;
  kala.forEach((x, j) => { const [nama_, n, di] = b.kala[j], f = (b.max - di) / (b.max - b.min), isi = `${nama_}\n${n}`; if (x.textContent !== isi) { x.textContent = isi; x.style.top = `${f * 100}%`; } x.style.opacity = antara(Math.abs(f - skala.pecah) * skala.offsetHeight, 34, 62).toFixed(2); });
  const teks = `${b.rupa(b.tuju)}${b.satuan}. ${b.kabar(b.tuju)}`; if (titik.ariaValueText !== teks) { titik.ariaValueNow = +b.tuju.toFixed(1); titik.ariaValueText = teks; }
}

// ---------- lepas: Tane terbang ke meja pembuka, lingkaran air, nama, balik badan, lalu terurai. x: 0..17,3
const XL = 17.3, SELIP = .800, XP = XL + SELIP, C0 = 11.550, LX = .720, L = k.L; let x = 0, putar = 0, lajuP = 0, tarikP = null;
const airEl = $('#air'), jariAir = airEl.querySelector('.hidup'), polos = $('.polos'), bagian = [...document.querySelectorAll('.bagian')], semua = [$('.semua'), $('.semua-isi')], daftar = $('#nama-bagian');
const label = bagian.map((b, i) => { const li = document.createElement('li'), garis = document.createElement('i'), tb = document.createElement('button'); tb.type = 'button'; tb.textContent = b.querySelector('h3 .baca').textContent; li.append(garis, tb); daftar.append(li);
  const ke = () => { L.sorot = i; }, lepas = () => { if (L.sorot === i) L.sorot = -1; }; tb.addEventListener('pointerenter', ke); tb.addEventListener('focus', ke); tb.addEventListener('pointerleave', lepas); tb.addEventListener('blur', lepas);
  tb.addEventListener('click', () => { const q = $('#lepas'), y = q.offsetTop - innerHeight + (C0 + i * LX + SELIP) / XP * q.offsetHeight; L.sorot = -1; lenis ? lenis.scrollTo(y, { duration: 1.400 }) : scrollTo(0, y); }); return { li, garis, tb }; });
addEventListener('pointerdown', (e) => { if (e.pointerType !== 'mouse' || e.button || x < 10.900 || e.target.closest('a,button')) return; tarikP = e.clientX; lajuP = 0; e.preventDefault(); document.body.style.cursor = 'grabbing'; });
addEventListener('pointermove', (e) => { if (tarikP === null) return; lajuP = (e.clientX - tarikP) / innerWidth * 6; putar += lajuP; tarikP = e.clientX; }, { passive: true });
for (const n of ['pointerup', 'pointercancel']) addEventListener(n, () => { tarikP = null; });
Object.assign(L, { sorot: -1, pusatL: [0, 0], pusatX: 0, pusatY: 0, hurufP: 1, tenangL: 0 });
const tampil = (el, ada) => { const v = ada ? 'visible' : 'hidden'; if (el.style.visibility !== v) el.style.visibility = v; };
function lepasan(t, dt) {
  L.aktif = x > 0 && !!dunia.lepas; const m = (a, b) => antara(x, a, b), p = (a, l) => k.diam ? +(x >= a) : jepit((x - a) / l), tegak = tegakLayar(), a = innerWidth / innerHeight, campur = (p_, q, s) => p_ + (q - p_) * s;
  // panel air
  const buka = m(1.750, 2.300) * (1 - m(4.150, 4.600)), V = 250 * m(2.700, 4.050), rA = Math.cbrt(3 * V / (2 * Math.PI * .25)), pamit = p(4.050, .300), teksA = koma(rA, 1); if (jariAir.textContent !== teksA) jariAir.textContent = teksA;
  L.tinggiK ??= .4; if (tegak && buka > 0) L.tinggiK = airEl.offsetHeight / innerHeight; const lebarK = tegak ? L.tinggiK : .315; L.kaca = buka * lebarK; tampil(airEl, x > .300 && x < 4.400);
  tulis(22, p(2.050, .350), pamit); tulis(23, p(2.150, .350), pamit); tulis(24, p(2.200, .450), pamit); tulis(25, p(2.300, .350), pamit); airEl.style.setProperty('--g', (antara(p(2, .400), 0, 1) * (1 - antara(pamit, 0, 1))).toFixed(3));
  tampil(polos, x > 8.350 && x < 9.250); tulis(26, p(8.580, .340), p(9, .220));
  bagian.forEach((b, i) => { const c = C0 + i * LX, ada = x > c - .300 && x < c + .420, keluar = p(c + .200, .200); for (const e of b.children) tampil(e, ada); tulis(27 + i * 2, p(c - .280, .260), keluar); tulis(28 + i * 2, p(c - .220, .240), keluar); });
  const akhir = C0 + 6 * LX + .300; for (const e of semua) tampil(e, x > akhir && z < .4); tulis(41, p(akhir + .350, .500), jepit(z / .3)); tulis(42, p(akhir + .550, .350), jepit(z / .3));
  if (!L.aktif) { tampil(daftar, false); return; }
  // keadaan meja pembuka, apa pun yang terjadi di adegan sebelumnya
  k.pergi = k.alur = k.tepi = k.dekat = k.miring = k.putaran = 0; k.lepas = 1; k.angkat = 0; k.lampu = x < 4 ? .90 * (1 - m(1.280, 1.660)) : m(9.950, 11.050) * .90; k.terang = x < 4 ? .70 * (1 - m(1.280, 1.660)) : Math.max(.34 * m(8.700, 9.400), m(9.900, 11.100) * .75);
  // terbang: kamera menunduk dari meja jendela sampai tepat di atas meja pembuka
  L.pudar = Math.max(1 - m(.010, .120), m(2.950, 3.500) * (1 - m(6.150, 6.800))); L.tabur = jepit((x - .240) / .760); L.bukaB = jepit((x - 1) / .640); L.angkatB = 1.750 * m(.040, .800); L.tabir = x >= 1.640 ? 1 : 0; L.terbang = m(.960, 1.700); L.turun = +(x >= 1); L.condong = .300 * (1 - m(1, 1.700)); L.buram = 2.600 * (1 - m(1, 1.600));
  const masukB = m(.060, 1), z0 = k.meja.zoom, z1 = z0 * 1.900, zB = z0 * 1.900 ** masukB, fB = (1 / z0 - 1 / zB) / (1 / z0 - 1 / z1); L.kamB = [zB, campur(k.meja.gx, .470, fB), campur(k.meja.gy, tegak ? -.090 : -.050, fB)];
  const geser = m(1.750, 2.350) * (x < 4.400 ? 1 : 0); L.geserX = tegak ? 0 : .1575 * a * geser; L.geserY = tegak ? L.tinggiK * .36 * geser : 0;
  // berbalik: terangkat secukupnya, lalu rebah lagi menempel di meja; baru sesudah itu terbang
  L.balik = x < 4.400 ? 0 : Math.PI * (1 - m(7.180, 7.900)); L.naik = x < 4 ? 1 - m(.900, 1.650) : Math.max(.480 * Math.sin(Math.PI * jepit((x - 7.080) / .920)) ** 2, m(8.380, 9.000));
  L.redup = Math.max(m(2.750, 3.400) * (1 - m(6.100, 6.900)), m(8.360, 8.860));
  // lingkaran: garis badan Tane, membulat, membesar, terbelah menjadi lubang huruf a dan e
  L.lingkar = m(2.300, 2.950); L.garis = +(x > 2.300) * (1 - m(5.850, 6.200)); L.gagang = m(2.600, 3) * (1 - m(5.750, 6)); L.pandu = m(2.800, 3.300) * (1 - m(4.900, 5.200)); L.tenangL = m(4.400, 5.050); L.bulat = m(3, 3.700); const bebas = m(4.150, 4.850); L.pusatL[0] = tegak ? 0 : .1575 * a * (1 - bebas); L.pusatL[1] = tegak ? L.tinggiK / 2 * (1 - bebas) : 0;
  L.besarL = Math.min(campur(.130 + .100 * rA / 7.800, .310, bebas), .400 * a); L.pisah = m(5.050, 5.700); L.sketsa = m(2.950, 3.600) * (1 - m(5.700, 6.200)); L.hurufA = m(5.400, 5.900) * (1 - m(6.980, 7.060)); L.cetak = m(6.120, 6.960); L.cap = m(6.940, 7.020);
  // mendekat hitam putih, mundur sambil terurai, lalu berhenti di tiap bagian
  L.makro = m(8.850, 9.700) * (1 - m(9.900, 10.750)); L.pucat = m(8.750, 9.450) * (1 - m(10.050, 10.800)); L.mundur = m(9.900, 11); L.urai = x > 10.300 ? Math.max(.0001, m(10.300, 11.180)) : 0;
  let f = 0; for (let i = 1; i < 7; i++) f += m(C0 + i * LX - .400, C0 + i * LX - .060); L.fokus = f; L.pusatY = tegak ? 0 : .085; L.dekat = m(C0 - .450, C0 - .080) * (1 - m(akhir, akhir + .500));
  if (tarikP === null) { putar += lajuP; lajuP *= Math.exp(-dt * 3); const pulang = Math.round(putar / (2 * Math.PI)) * 2 * Math.PI; if (x < 10.500) putar = pulang; else putar += (pulang - putar) * (1 - Math.exp(-dt * .5)); }
  L.putarS = putar + (k.diam ? 0 : .16 * Math.sin(t / 1000 * .38) * L.urai);
  // nama ketujuh bagian saat semuanya terlihat
  const ada = (k.diam ? +(x > akhir) : m(akhir + .350, akhir + .800)) * (1 - antara(z, .02, .30)); tampil(daftar, ada > .01); if (ada > .01) label.forEach((o, i) => { const X = L.titik[i][0] * innerWidth, Y = L.titik[i][1] * innerHeight, s = i % 2 ? 1 : -1, j = innerHeight * (tegak ? .0 : [.170, .220, .150, .170, .160, .200, .130][i]), lb = o.lebar ??= o.tb.offsetWidth, J = tegak ? (s > 0 ? Math.min(innerWidth * .27, innerWidth - 10 - lb - X) : -Math.min(innerWidth * .27, X - 10 - lb)) : j * s, q = antara(ada, i * .070, i * .070 + .500);
    o.li.style.transform = `translate3d(${X.toFixed(1)}px,${Y.toFixed(1)}px,0)`; o.li.style.opacity = q.toFixed(3); const pj = Math.abs(J) - (tegak ? 0 : 20); o.garis.style.height = `${pj.toFixed(1)}px`; o.garis.style.transform = `rotate(${tegak ? (s > 0 ? -90 : 90) : s > 0 ? 0 : 180}deg) scaleY(${q.toFixed(3)})`; o.tb.style.left = `${tegak ? J : jepit(0, 70 - X, innerWidth - 70 - X)}px`; o.tb.style.top = `${tegak ? 0 : J}px`; if (tegak) o.tb.style.transform = `translate(${s > 0 ? '0' : '-100%'},-50%)`; else o.tb.style.transform = ''; });
}
const ZL = 17; let z = 0; const penutup = buatPenutup({ k, L, tulis, tulisan, tampil, tegakLayar, putaran: () => putar });
const HENTI = [3.850, 5.950, 7.150, 8.900, 9.850, ...Array.from({ length: 7 }, (_, i) => C0 + i * LX), XL];      // kurangi gerak: hanya adegan yang sudah utuh

// ---------- pembuka
const T = { pindai: 1.700, isi: 1.050, buka: 1.900, masuk: 2.600 };
const mulai = performance.now(); let lalu = mulai, muat = 0, penuh = 0, hitung = 0, jumlah = 0;
function lingkaran(x) {
  const a = x * 2 * Math.PI, n = Math.round(x * 100);
  $('#terisi').style.strokeDasharray = `${x * 100} 100`; $('#ujung').setAttribute('transform', `rotate(${x * 360})`);
  $('#sapuan').setAttribute('d', x > .9995 ? '' : `M0 0V-150A150 150 0 ${x > .5 ? 1 : 0} 1 ${(Math.sin(a) * 150).toFixed(2)} ${(-Math.cos(a) * 150).toFixed(2)}Z`);
  if ($('#angka').textContent !== String(n)) { $('#angka').textContent = n; pindai.setAttribute('aria-valuenow', n); }
}
function langkah(t) {
  const dt = Math.min(.05, (t - lalu) / 1000); const jeda = t - lalu; lalu = t; lenis?.raf(t);
  // lingkaran mengejar muatan sungguhan, paling cepat T.pindai detik
  if (!penuh) { muat = Math.min(k.kemajuan, muat + dt / T.pindai); if (k.diam && k.kemajuan >= 1) muat = 1; k.muat = muat; lingkaran(muat); if (muat >= 1) penuh = t; }
  const s = !penuh ? 0 : k.diam ? 99 : (t - penuh) / 1000;
  k.isian = antara(s, .05, T.isi); k.bukaan = antara(s, .35, .35 + T.buka); k.masuk = jepit((s - .95) / T.masuk);
  if (pindai.isConnected) {
    pindai.style.setProperty('--ada', (antara((t - mulai) / 1000, .05, .5) * (1 - antara(s, .35, 1.150))).toFixed(3)); pindai.style.setProperty('--lebar', (1 + antara(s, .2, 1.500) * .9).toFixed(3));
    if (k.tengah) { pindai.style.setProperty('--x', `${k.tengah[0].toFixed(2)}%`); pindai.style.setProperty('--y', `${k.tengah[1].toFixed(2)}%`); }
    if (s > 1.300) pindai.remove();
  }
  if (s > 1.100 && document.body.classList.contains('memuat')) { document.body.classList.remove('memuat'); lenis?.start(); }
  akar.setProperty('--nama', antara(s, 1.250, 2.150).toFixed(3));

  // ---------- gulir
  const h = innerHeight, a = $('#ringan').offsetTop, y = scrollY, putri = $('#putri'), baca = $('#sobek');
  const batas = putri.offsetTop - h, panjang = putri.offsetHeight;
  const batasB = baca.offsetTop - h, panjangB = baca.offsetHeight;
  const foto = $('#foto'), batasF = foto.offsetTop - h, panjangF = foto.offsetHeight;
  const mj = $('#meja'), batasM = mj.offsetTop - h; w = y >= batasM ? 7 * jepit((y - batasM) / Math.max(1, mj.offsetHeight)) : 0; if (k.diam && w) w = w < .5 ? 0 : w < 2.400 ? 1.500 : w < 4.500 ? 3.500 : 5.500;
  const lp = $('#lepas'), batasL = lp.offsetTop - h; x = y > batasL ? XP * jepit((y - batasL) / Math.max(1, lp.offsetHeight)) : 0; x = x < 1.650 + SELIP ? x * 1.650 / (1.650 + SELIP) : x - SELIP; if (k.diam && x) x = HENTI.reduce((p, q) => Math.abs(q - x) < Math.abs(p - x) ? q : p);
  if (k.diam && x) w = 7;
  if (y >= batasF) { g = 10 + PANJANG * jepit((y - batasF) / Math.max(1, panjangF)); if (k.diam && g > 10) { const n = Math.min(7, Math.floor((g - 10) / PANJANG * 8.4)); g = n > 6 ? 18.8 : 11.300 + n * .920; } }
  else if (y >= batasB) { g = 5 + 5 * jepit((y - batasB) / Math.max(1, panjangB)); if (k.diam) g = y < batasB + h / 2 ? 5 : y < batasB + panjangB * .6 ? 7.2 : 10; }
  else if (k.diam) {
    const awal = jepit(a - y, 0, h), akhir = jepit(y - batas, 0, h), tengah = h - awal - akhir;
    g = awal > tengah && awal >= akhir ? 0 : akhir > tengah ? 5 : 3;
  } else if (y >= batas) g = 3 + 2 * jepit((y - batas) / Math.max(1, panjang));
  else g = y < a ? y / a : 1 + (y - a) / Math.max(1, batas - a) * 2;
  if (terkunci() && tarik !== null) { tarik = null; laju = 0; document.body.style.cursor = ''; }
  k.pergi = antara(g, 3.03, 3.95); k.alur = g - 3; k.tepi = antara(g, 3.45, 4.35) * (1 - antara(g, 5.05, 5.60));
  u = Math.max(0, g - 5); k.lepas = k.diam ? +(g > 5) : jepit((g - 5) / .80); k.dekat = k.diam ? +(g > 5) : antara(u, .20, 1.100);
  const pusing = k.diam ? 0 : antara(u, .300, 1.950);
  k.angkat = antara(g, .06, 1.050); k.miring = antara(g, .35, 1.200) * (1 - antara(g, 2.250, 2.850));
  k.putaran = (-.55 * antara(g, .1, .9) + 6.28318 * antara(g, .75, 2.850) + .55 * antara(g, 2.100, 2.850)) - .42 * Math.sin(Math.PI * antara(g, 3.03, 4.30)) + 6.28318 * pusing;
  k.lampu = antara(g, .95, 2.900) - .30 * Math.sin(Math.PI * pusing); k.terang = antara(g, 2.150, 2.850) * (1 - .35 * antara(g, 3.05, 3.8)) * (1 - .70 * Math.sin(Math.PI * pusing));
  if (tarik === null) { k.tarik.x += laju; laju *= Math.exp(-dt * 3); k.tarik.x *= Math.exp(-dt * .55); }
  const naik = antara(g, .05, .75), kecil = (innerWidth < 820 ? 30 : 34) / parseFloat(getComputedStyle(nama).fontSize);
  nama.style.setProperty('--kecil', (1 + (kecil - 1) * naik).toFixed(4)); nama.style.setProperty('--turun', `${((1 - naik) * 5 * h / 100 + naik * 6).toFixed(1)}px`);
  const p = (a, b) => k.diam ? +(g >= b) : jepit((g - a) / (b - a));
  tulis(0, k.diam ? +(s > 0) : jepit((s - 1.200) / 1.250)); tulis(1, k.diam && g === 0 ? +(s > 0) : jepit((s - 1.500) / 1.700), p(.02, .34));
  tulis(2, p(.78, 1.300), k.diam ? +(g > 3) : p(2.720, 3)); tulis(3, p(.90, 1.420), k.diam ? +(g > 3) : p(2.780, 3));
  tulis(4, p(3.560, 4.120), k.diam ? +(g > 5) : p(5, 5.340)); tulis(5, p(3.980, 4.360), k.diam ? +(g > 5) : p(5, 5.260)); tulis(6, p(4.140, 4.520), k.diam ? +(g > 5) : p(5.040, 5.300));
  pajangan(); bacaan(dt); sobekan(p);
  akar.setProperty('--lanjut', (antara(s, 2.800, 3.600) * (1 - antara(g, .08, .30))).toFixed(3)); lanjut.style.visibility = g > .30 || s < 2.800 ? 'hidden' : '';
  const ak = $('#akhir'), batasA = ak.offsetTop - h; z = y > batasA && x ? ZL * jepit((y - batasA) / Math.max(1, ak.offsetHeight)) : 0; if (k.diam && z) z = penutup.henti(z); lepasan(t, dt); penutup.atur(L.aktif && dunia.akhir ? z : 0, t, dt); dunia.gambarkan(t);
  if (s > 4.500 && document.visibilityState === 'visible') { hitung++; jumlah += jeda; if (hitung === 90) { if (jumlah / 90 > 21) dunia.turunkan(); hitung = jumlah = 0; } }
  requestAnimationFrame(langkah);
}
addEventListener('resize', dunia.ukur); window.tane = { dunia, k };
requestAnimationFrame(langkah);
}
