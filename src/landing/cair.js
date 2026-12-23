// Air yang disentuh: cairan kecil (kecepatan 160x90, warna 400x225) yang didorong kursor, dan sketsa kebun yang berputar pelan di dalamnya.
// Sketsanya samar, nyaris tak terlihat; sesekali satu atau dua gambar acak terang sedikit lalu redup lagi. Garis yang terkena aliran terseret, lalu menyala kuning, hijau, sampai biru.
import * as THREE from 'three';
const V2 = THREE.Vector2, H = THREE.HalfFloatType, TAU = Math.PI * 2;
const TITIK = 'varying vec2 vU; void main(){ vU=uv; gl_Position=vec4(position.xy,0.,1.); }';

export function buatCair(r) {
  const sasaran = (w, h) => new THREE.WebGLRenderTarget(w, h, { type: H, format: THREE.RGBAFormat, depthBuffer: false, minFilter: THREE.LinearFilter, magFilter: THREE.LinearFilter });
  const LV = 160, TV = 90, ganda = (w, h) => { const q = { a: sasaran(w, h), b: sasaran(w, h), tukar() { [q.a, q.b] = [q.b, q.a]; } }; return q; };
  const vel = ganda(LV, TV), tek = ganda(LV, TV), div = sasaran(LV, TV), warna = ganda(400, 225);
  const u = { v: { value: null }, x: { value: null }, d: { value: null }, sel: { value: new V2(1 / LV, 1 / TV) }, dt: { value: 0 }, redam: { value: 1 }, dari: { value: new V2() }, ke: { value: new V2() }, isi: { value: new THREE.Vector4() }, aspek: { value: 1.6 }, jari2: { value: .002 } };
  const buat = (badan) => new THREE.ShaderMaterial({ uniforms: u, depthTest: false, depthWrite: false, blending: THREE.NoBlending, vertexShader: TITIK, fragmentShader: `varying vec2 vU; uniform sampler2D v, x, d; uniform vec2 sel, dari, ke; uniform vec4 isi; uniform float dt, redam, aspek, jari2; void main(){ ${badan} }` });
  const M = {
    alir: buat('vec2 q=vU-dt*texture2D(v,vU).xy*vec2(1./aspek,1.); gl_FragColor=texture2D(x,q)*redam;'),
    cipta: buat('vec2 k=vec2(aspek,1.), p=(vU-dari)*k, b=(ke-dari)*k; float h=clamp(dot(p,b)/max(dot(b,b),1e-7),0.,1.); vec2 e=p-b*h; gl_FragColor=texture2D(x,vU)+isi*exp(-dot(e,e)/jari2);'),
    pusar: buat(`float l=texture2D(v,vU-vec2(sel.x,0.)).y, k=texture2D(v,vU+vec2(sel.x,0.)).y, b=texture2D(v,vU-vec2(0.,sel.y)).x, a=texture2D(v,vU+vec2(0.,sel.y)).x; gl_FragColor=vec4(k-l-a+b,0.,0.,1.);`),
    putar: buat(`float l=texture2D(d,vU-vec2(sel.x,0.)).x, k=texture2D(d,vU+vec2(sel.x,0.)).x, b=texture2D(d,vU-vec2(0.,sel.y)).x, a=texture2D(d,vU+vec2(0.,sel.y)).x, c=texture2D(d,vU).x; vec2 g=vec2(abs(a)-abs(b),abs(l)-abs(k)); g/=length(g)+1e-3; gl_FragColor=vec4(texture2D(v,vU).xy+g*c*9.*dt*vec2(1.,1.),0.,1.);`),
    sebar: buat(`float l=texture2D(v,vU-vec2(sel.x,0.)).x, k=texture2D(v,vU+vec2(sel.x,0.)).x, b=texture2D(v,vU-vec2(0.,sel.y)).y, a=texture2D(v,vU+vec2(0.,sel.y)).y; vec2 c=texture2D(v,vU).xy; if(vU.x<sel.x) l=-c.x; if(vU.x>1.-sel.x) k=-c.x; if(vU.y<sel.y) b=-c.y; if(vU.y>1.-sel.y) a=-c.y; gl_FragColor=vec4(.5*(k-l+a-b),0.,0.,1.);`),
    tekan: buat(`gl_FragColor=vec4((texture2D(x,vU-vec2(sel.x,0.)).x+texture2D(x,vU+vec2(sel.x,0.)).x+texture2D(x,vU-vec2(0.,sel.y)).x+texture2D(x,vU+vec2(0.,sel.y)).x-texture2D(d,vU).x)*.25,0.,0.,1.);`),
    lepas: buat(`vec2 g=vec2(texture2D(x,vU+vec2(sel.x,0.)).x-texture2D(x,vU-vec2(sel.x,0.)).x,texture2D(x,vU+vec2(0.,sel.y)).x-texture2D(x,vU-vec2(0.,sel.y)).x); gl_FragColor=vec4(texture2D(v,vU).xy-.5*g,0.,1.);`),
  };
  const kotak = new THREE.Mesh(new THREE.PlaneGeometry(2, 2)), adegan = new THREE.Scene(), kam = new THREE.Camera(); kotak.frustumCulled = false; adegan.add(kotak);
  const gambar = (m, t) => { kotak.material = m; r.setRenderTarget(t); r.render(adegan, kam); };
  const lalu = new V2(-1, -1); let diam = 9;
  // x, y: 0..1 dari kiri bawah. kuat 0: tidak ada kursor
  function langkah(dt, aspek, x, y, kuat) {
    dt = Math.min(dt, .033); u.dt.value = dt; u.aspek.value = aspek;
    const gerak = lalu.x < 0 || kuat <= 0 ? 0 : Math.hypot((x - lalu.x) * aspek, y - lalu.y); diam = gerak > 1e-5 ? 0 : diam + dt; if (diam > 6) { lalu.set(kuat > 0 ? x : -1, y); return; }     // sudah tenang: tidak perlu dihitung
    u.v.value = vel.a.texture; u.x.value = vel.a.texture; u.redam.value = Math.exp(-dt * 1.5); gambar(M.alir, vel.b); vel.tukar();
    if (gerak > 1e-5) {
      const L = Math.min(1, .16 / gerak), k = Math.min(60, 1 / Math.max(dt, .008)); u.dari.value.copy(lalu); u.ke.value.set(x, y); u.jari2.value = .0016; u.x.value = vel.a.texture; u.isi.value.set((x - lalu.x) * aspek * k * .34 * L, (y - lalu.y) * k * .34 * L, 0, 0).multiplyScalar(kuat); gambar(M.cipta, vel.b); vel.tukar();
      u.jari2.value = .0011; u.x.value = warna.a.texture; u.isi.value.set(Math.min(.55, gerak * 12) * kuat, 0, 0, 0); gambar(M.cipta, warna.b); warna.tukar();
    }
    u.v.value = vel.a.texture; gambar(M.pusar, div); u.d.value = div.texture; gambar(M.putar, vel.b); vel.tukar();
    u.v.value = vel.a.texture; gambar(M.sebar, div); u.d.value = div.texture;
    for (let i = 0; i < 12; i++) { u.x.value = tek.a.texture; gambar(M.tekan, tek.b); tek.tukar(); }
    u.x.value = tek.a.texture; u.v.value = vel.a.texture; gambar(M.lepas, vel.b); vel.tukar();
    u.v.value = vel.a.texture; u.x.value = warna.a.texture; u.redam.value = Math.exp(-dt * 1.15); gambar(M.alir, warna.b); warna.tukar();
    r.setRenderTarget(null); lalu.set(kuat > 0 ? x : -1, y);
  }

  // ---------- sketsa: tiap benda dipotong dari satu gambar (1400 x 788), punya tempat, putaran, dan giliran menyala sendiri
  //            x0    y0   x1    y1  | tinggi (satuan tinggi layar) dan di HP. Semuanya beredar bersama mengelilingi pusat adegan, gambarnya sendiri tetap tegak
  const BENDA = [[10, 8, 404, 604, .50, .30], [742, 72, 1116, 290, .24, .13], [398, 276, 628, 532, .28, .17], [408, 0, 770, 336, .33, .20], [594, 498, 1002, 780, .30, .17], [1058, 158, 1400, 562, .40, .23], [982, 566, 1388, 776, .24, .12], [630, 322, 1022, 490, .19, .10], [24, 530, 602, 780, .25, .12]];
  const uG = { sketsa: { value: null }, petak: { value: new THREE.Vector4() }, letak: { value: new THREE.Vector4() }, sudut: { value: 0 }, aspek: { value: 1 }, isi: { value: 0 }, terang: { value: 0 }, gores: { value: 1 } };
  const benda = new THREE.Mesh(new THREE.PlaneGeometry(1, 1), new THREE.ShaderMaterial({ uniforms: uG, depthTest: false, depthWrite: false, transparent: true, blending: THREE.CustomBlending, blendSrc: THREE.OneFactor, blendDst: THREE.OneFactor, blendEquation: THREE.MaxEquation,
    vertexShader: 'varying vec2 vU; uniform vec4 petak, letak; uniform float sudut, aspek; void main(){ vU=uv; vec2 p=position.xy*letak.zw; float c=cos(sudut), s=sin(sudut); p=vec2(c*p.x-s*p.y,s*p.x+c*p.y)+letak.xy; gl_Position=vec4(p*vec2(2./aspek,2.),0.,1.); }',
    // gores: garisnya muncul seperti digoreskan miring, bukan memudar rata
    fragmentShader: `varying vec2 vU; uniform sampler2D sketsa; uniform vec4 petak; uniform float isi, terang, gores; float acak(vec2 p){ return fract(sin(dot(p,vec2(12.9898,78.233)))*43758.5453); }
      float derau(vec2 p){ vec2 i=floor(p),f=fract(p); f=f*f*(3.-2.*f); return mix(mix(acak(i),acak(i+vec2(1.,0.)),f.x),mix(acak(i+vec2(0.,1.)),acak(i+1.),f.x),f.y); }
      void main(){ vec2 q=vec2(mix(petak.x,petak.z,vU.x),mix(petak.w,petak.y,vU.y)); float g=texture2D(sketsa,q).r; vec2 e=min(vU,1.-vU); g*=smoothstep(0.,.03,min(e.x,e.y));
        float a=vU.x*.55+(1.-vU.y)*.45+(derau(vec2(vU.x*5.+vU.y*9.,(vU.x-vU.y)*46.))-.5)*.42; gl_FragColor=vec4(g*(isi+terang*smoothstep(-.10,.10,gores*1.5-.25-a)),g,0.,1.); }` }));
  const garis = new THREE.WebGLRenderTarget(4, 4, { depthBuffer: false, format: THREE.RGFormat, generateMipmaps: true, minFilter: THREE.LinearMipmapLinearFilter }), adeganG = new THREE.Scene(); benda.frustumCulled = false; adeganG.add(benda);
  let edar = .6, lajuE = 0; const putar = BENDA.map(() => ({ mulai: -99, lama: 1, puncak: 0 })); let berikut = 0, terakhir = -1;
  const naik = (x) => { x = Math.min(1, Math.max(0, x)); return x * x * (3 - 2 * x); };
  // giliran terang diundi: gambar mana, seberapa terang, berapa lama, dan jeda ke giliran berikutnya
  function undi(t) {
    if (t < berikut && berikut - t < 6) return; const bebas = putar.map((_, i) => i).filter((i) => i !== terakhir && t - putar[i].mulai > putar[i].lama + 1.5); berikut = t + .7 + Math.random() * 2.1; if (!bebas.length) return;
    terakhir = bebas[Math.floor(Math.random() * bebas.length)]; Object.assign(putar[terakhir], { mulai: t, lama: 2.6 + Math.random() * 2.2, puncak: .26 + Math.random() * .34 });
  }
  // tengah, luas: daerah yang dipakai (dari tengah layar). tetap: semua benda terlihat (kurangi gerak)
  function sketsa(t, dt, aspek, w, h, { gx = 0, gy = 0, tetap = false, jari = null, laju = null, dorong = 0 } = {}) {
    if (garis.width !== w || garis.height !== h) garis.setSize(w, h);
    r.setRenderTarget(garis); r.setClearColor(0, 0); r.clear(); uG.aspek.value = aspek; const tegak = aspek < .9; if (!tetap) undi(t);
    // satu putaran penuh kira-kira 80 detik; sapuan kursor yang melingkar ikut mempercepat atau membalikkannya
    if (jari && laju) { const dx = jari.x - gx, dy = jari.y - gy; lajuE += (dx * laju.y - dy * laju.x) / (dx * dx + dy * dy + .06) * dt * .9; } lajuE = Math.max(-.5, Math.min(.5, lajuE * Math.exp(-dt * .8))); if (!tetap) edar += (.080 + lajuE + dorong) * dt;
    const rx = tegak ? aspek * .37 : Math.min(.70, aspek * .5 - .16), ry = tegak ? .36 : .33;
    BENDA.forEach(([x0, y0, x1, y1, T, Th], i) => {
      const o = putar[i], tg = tegak ? Th : T, lb = tg * (x1 - x0) / (y1 - y0), th = edar + i * TAU / BENDA.length, R = i % 2 ? 1.08 : .90, cx = gx + Math.cos(th) * rx * R, cy = gy + Math.sin(th) * ry * R;
      const f = (t - o.mulai) / o.lama, hidup = !tetap && f > 0 && f < 1;
      uG.petak.value.set(x0 / 1400, y0 / 788, x1 / 1400, y1 / 788); uG.letak.value.set(cx, cy, lb, tg); uG.sudut.value = .06 * Math.sin(th + i); uG.gores.value = naik(f / .30); uG.terang.value = hidup ? o.puncak * (1 - naik((f - .42) / .58)) : 0; uG.isi.value = tetap ? .22 : .045; r.render(adeganG, kam);
    });
    r.setRenderTarget(null);
  }
  // potongan shader: warna sketsa di titik vU, untuk dipakai lapisan lain
  const GLSL = /* glsl */`uniform sampler2D cGaris, cAlir, cWarna;
    vec3 cairan(vec2 p, float aspek){ vec2 a=texture2D(cAlir,p).xy; float n=clamp(texture2D(cWarna,p).x,0.,1.6), kc=length(a); vec2 g=a*vec2(1./aspek,1.)*.085, q=p-g, s=normalize(a+1e-5)*vec2(1./aspek,1.)*min(.0065,kc*.012);
      vec2 R=texture2D(cGaris,q-s).rg, G=texture2D(cGaris,q).rg, B=texture2D(cGaris,q+s).rg, pendar=texture2D(cGaris,q,3.2).rg*.55+texture2D(cGaris,q,5.).rg*.75; float h=clamp(n*1.25,0.,1.);
      vec3 panas=mix(mix(vec3(1.5,.62,.10),vec3(.62,1.35,.22),smoothstep(.10,.38,h)),vec3(.12,.72,1.65),smoothstep(.42,.86,h));                       // kuning, hijau, biru
      vec3 garis_=vec3(R.x,G.x,B.x)*vec3(.62,.150,.034)*.80+vec3(R.y,G.y,B.y)*panas*smoothstep(.02,.45,h)*1.25;
      return garis_+vec3(.42,.105,.020)*pendar.x*.15+panas*pendar.y*smoothstep(.04,.7,h)*.60; }`;
  const uCair = { cGaris: { value: garis.texture }, cAlir: { value: vel.a.texture }, cWarna: { value: warna.a.texture } };
  return { langkah(...a) { langkah(...a); uCair.cAlir.value = vel.a.texture; uCair.cWarna.value = warna.a.texture; }, sketsa, GLSL, uCair, set gambar(x) { uG.sketsa.value = x; }, TAU };
}
