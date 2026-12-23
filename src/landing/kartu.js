// Deretan kartu produk. Tiap kartu berlapis: latar dengan peta kedalaman, tulisan besar, Tane, lalu serpihan. Saat kartu lewat, tiap lapis bergeser dengan jarak
// yang berbeda dan motif di badan Tane ikut berputar, jadi terasa seperti jendela ke ruang sungguhan. Letak kartu mengikuti <figure> di index.html.
import * as THREE from 'three';
const V2 = THREE.Vector2, V4 = THREE.Vector4;
export async function buatKartu(r, gambar) {
  const info = await (await fetch('./beranda/foto/kartu.json')).json(), diam = document.createElement('canvas').getContext('2d'), kartu = [];
  const kosong = new THREE.DataTexture(new Uint8Array(4), 1, 1); kosong.needsUpdate = true;
  // tulisan besar di belakang Tane; satu baris selebar kartu, atau dua baris di layar tegak
  function tulisan(teks, tegak) {
    const baris = teks.split(' '), c = document.createElement('canvas'), k = c.getContext('2d'), F = tegak ? 190 : 250, font = `600 ${F}px "Schibsted Grotesk", Geist, sans-serif`; diam.font = font; diam.letterSpacing = `${-.045 * F}px`;
    // layar lebar: dua kata mengapit Tane supaya tidak ada huruf yang tertutup saat kartu di tengah
    const W = Math.max(...baris.map((b) => diam.measureText(b).width)), sela = W * .330; c.width = Math.ceil(tegak ? W : W * 2 + sela * 2) + 24; c.height = Math.ceil(F * ((tegak ? baris.length : 1) * .92 + .34)); k.font = font; k.letterSpacing = `${-.045 * F}px`; k.fillStyle = '#fff';
    if (tegak) { k.textAlign = 'center'; baris.forEach((b, i) => k.fillText(b, c.width / 2 - .02 * F, F * (.86 + i * .92))); } else { k.textAlign = 'right'; k.fillText(baris[0], c.width / 2 - sela, F * .86); k.textAlign = 'left'; k.fillText(baris[1], c.width / 2 + sela, F * .86); }
    const x = new THREE.CanvasTexture(c); x.flipY = false; x.colorSpace = THREE.NoColorSpace; x.minFilter = THREE.LinearMipmapLinearFilter; x.anisotropy = 4; r.initTexture(x); return { x, aspek: c.width / c.height };
  }
  const figur = [...document.querySelectorAll('.rel figure')];
  for (const el of figur) {
    const n = el.dataset.kartu, [latar, dalam, benda, serpih] = await Promise.all([`k-${n}.webp`, `k-${n}-dalam.png`, `k-${n}-benda.webp`, n === 'tanam' ? 'k-tanam-serpih.webp' : null].map((f) => f && gambar('../foto/' + f))); dalam.generateMipmaps = false; dalam.minFilter = THREE.LinearFilter;
    for (const x of [latar, dalam, benda, serpih]) if (x) r.initTexture(x);
    kartu.push({ latar, dalam, benda, serpih: serpih || kosong, adaS: serpih ? 1 : 0, hujan: n === 'rajut' ? 1 : 0, tinta: n === 'raksasa' ? [.075, .20, .135] : [1, .945, .866], ...info[n], teks: el.dataset.besar ? { lebar: tulisan(el.dataset.besar, false), tegak: tulisan(el.dataset.besar, true) } : null, y: +(el.dataset.y || .3) });
  }
  const u = { kotak: { value: new V4() }, latar: { value: null }, dalam: { value: null }, benda: { value: null }, serpih: { value: null }, kata: { value: null }, tubuh: { value: new V4() }, letakK: { value: new V4() }, isi: { value: new V2(1, 1) }, tanah: { value: .9 }, q: { value: 0 }, dekat: { value: 0 }, tinta: { value: new THREE.Vector3() }, adaS: { value: 0 }, adaK: { value: 0 }, hujan: { value: 0 }, t: { value: 0 }, sudut: { value: new V4() } };
  const layar = new THREE.Mesh(new THREE.PlaneGeometry(1, 1), new THREE.ShaderMaterial({ uniforms: u, depthTest: false, depthWrite: false, transparent: true, blending: THREE.CustomBlending, blendSrc: THREE.OneFactor, blendDst: THREE.OneMinusSrcAlphaFactor,
    vertexShader: 'uniform vec4 kotak; varying vec2 v; void main(){ v=vec2(uv.x,1.-uv.y); gl_Position=vec4(kotak.xy+position.xy*kotak.zw,0.,1.); }',
    fragmentShader: `varying vec2 v; uniform sampler2D latar, dalam, benda, serpih, kata; uniform vec4 tubuh, letakK, sudut; uniform vec3 tinta; uniform vec2 isi; uniform float tanah, q, dekat, adaS, adaK, hujan, t;
      float acak(float x){ return fract(sin(x*91.17)*4375.85); }
      void main(){ vec2 pusat=vec2(.5,tanah); vec2 c=(v-.5)*isi+.5; vec2 a=(c-pusat)/1.115+pusat;      // sedikit diperbesar dari titik tancap, supaya tepinya cukup saat bergeser
        float G=.050; float d=texture2D(dalam,a).r*2.-1.; d=texture2D(dalam,a-vec2(q*G*d*.5,0.)).r*2.-1.; d=texture2D(dalam,a-vec2(q*G*d,0.)).r*2.-1.; vec2 al=a-vec2(q*G*d,0.); vec3 o=texture2D(latar,al).rgb;
        if(hujan>0.){ float n=v.x*46.+q*3., i=floor(n), s=.6+.8*acak(i); float y=fract(v.y*1.3-t*.22*s+acak(i+3.)); float g=smoothstep(.0,.5,.5-abs(fract(n)-.5))*smoothstep(.80,.99,y)*(1.-smoothstep(.99,1.,y)); o+=vec3(.20,.23,.25)*g*step(.45,acak(i+7.))*smoothstep(-.6,-.95,d); }
        if(adaK>0.){ vec2 k=(v-letakK.xy)/letakK.zw+.5; k.x-=q*.150; vec2 e=step(abs(k-.5),vec2(.5)); float m=texture2D(kata,clamp(k,0.,1.)).a*e.x*e.y; o=mix(o,tinta,m); }
        // Tane berdiri tetap di titik tancapnya; permukaannya berputar seperti tabung, siluetnya tidak berubah
        vec2 b=a; float n=(b.x-tubuh.x)/tubuh.y, badan=smoothstep(tubuh.z-.012,tubuh.z+.035,b.y)*(1.-smoothstep(tubuh.w-.03,tubuh.w+.005,b.y)); b.x-=q*.44*max(0.,1.-n*n)*tubuh.y*badan; float as=texture2D(benda,a).a; vec3 w=texture2D(benda,b).rgb; w*=1.-q*n*.16*badan; o=mix(o,w,as);
        if(adaS>0.){ float S=.80+.42*dekat; vec2 s=(a-pusat)/S+pusat; s.x+=q*.075; s.y-=.035*(1.-dekat); vec4 z=texture2D(serpih,clamp(s,0.,1.)); o=mix(o,z.rgb,z.a); }
        vec2 p=(v-.5)*sudut.xy, h=abs(p)-sudut.xy*.5+sudut.z; float R=length(max(h,0.))-sudut.z, A=clamp(.5-R,0.,1.); gl_FragColor=vec4(o*A,A); }` }));
  layar.frustumCulled = false; const adegan = new THREE.Scene(), kam = new THREE.Camera(); adegan.add(layar); let geser = 0;
  function pasang(o, lebar, tinggi, tegak) {
    u.latar.value = o.latar; u.dalam.value = o.dalam; u.benda.value = o.benda; u.serpih.value = o.serpih; u.adaS.value = o.adaS; u.tinta.value.set(...o.tinta); u.hujan.value = o.hujan; u.tanah.value = o.tanah; u.tubuh.value.set(...o.tubuh); const a = lebar / tinggi; if (a < o.aspek) u.isi.value.set(a / o.aspek, 1); else u.isi.value.set(1, o.aspek / a);
    u.adaK.value = o.teks ? 1 : 0; u.kata.value = kosong; if (o.teks) { const T = tegak ? o.teks.tegak : o.teks.lebar, w = tegak ? .84 : Math.min(.96, .40 * T.aspek / a); u.kata.value = T.x; u.letakK.value.set(.5, tegak ? .63 : o.y, w, w * a / T.aspek); if (tegak) u.tinta.value.set(1, .945, .866); }
  }
  // daftar: { i, x, y, w, h, q } dalam piksel layar; jari: -1..1 atau null
  function gambarkan(daftar, t, dt, jari) {
    geser += ((jari ?? 0) - geser) * (1 - Math.exp(-dt * 4)); u.t.value = t; const W = innerWidth, H = innerHeight, D = r.getPixelRatio(); r.setRenderTarget(null);
    for (const { i, x, y, w, h, q, bulat } of daftar) { pasang(kartu[i], w, h, w < h * .8 && kartu[i].aspek > 1); u.kotak.value.set((x + w / 2) / W * 2 - 1, 1 - (y + h / 2) / H * 2, w / W * 2, h / H * 2); u.q.value = Math.max(-1.1, Math.min(1.1, q + geser * .22)); u.dekat.value = 1 - Math.abs(q); u.sudut.value.set(w * D, h * D, bulat * D, 0); r.render(adegan, kam); }
  }
  return { gambarkan, async siapkan() { await r.compileAsync(adegan, kam); r.setRenderTarget(null); kartu.forEach((o) => { pasang(o, 300, 200, false); u.kotak.value.set(0, 0, .01, .01); r.render(adegan, kam); }); } };
}
