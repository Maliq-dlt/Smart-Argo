// Adegan 10 dan 11: lingkaran sketsa di ruang gelap, huruf nama, dan Tane yang terurai per lapisan.
// Bentuk dan petanya dari blender/isi.py; sketsa kebunnya digambar cair.js.
import * as THREE from 'three';
const V4 = THREE.Vector4;
export const GESER = [2.55, 1.95, 1.05, .20, -.42, -.74, -1.16];        // letak tiap bagian saat terurai, sepanjang sumbu Tane
//            badan alas besi karet panel lampu tinta papan emas kaleng cip baterai tembaga klem dalam krem  kabel...       silikon
const KASAR = [.47, .60, .22, .60, .30, .40, .60, .38, .30, .34, .50, .36, .34, .45, .85, .50, .50, .50, .50, .55], LOGAM = [0, 0, 1, 0, .25, 0, 0, 0, 1, .9, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0];

export async function buatLepas(r, aset, gambar, { agx, envMap, uT, tk, cair }) {
  const [info, buf, warna, arah, sela, sketsa] = await Promise.all([fetch(aset('lepas.json')).then((x) => x.json()), fetch(aset('isi.bin')).then((x) => x.arrayBuffer()), gambar('isi-warna.webp', true), gambar('isi-arah.webp'), gambar('isi-sela.webp'), gambar('sketsa.webp')]);
  const ambil = (n, T) => new T(buf, ...info.isi[n]), g = new THREE.BufferGeometry(), p = ambil('p', Int16Array), n = ambil('n', Int8Array), N = p.length / 4, bagian = new Uint8Array(N), jenis = new Uint8Array(N);
  for (let i = 0; i < N; i++) { bagian[i] = p[i * 4 + 3]; jenis[i] = n[i * 4 + 3]; }
  g.setAttribute('position', new THREE.BufferAttribute(p, 4, true)); g.setAttribute('normal', new THREE.BufferAttribute(n, 4, true)); g.setAttribute('uv', new THREE.BufferAttribute(ambil('uv', Uint16Array), 2, true));
  g.setAttribute('bagian', new THREE.BufferAttribute(bagian, 1)); g.setAttribute('jenis', new THREE.BufferAttribute(jenis, 1)); g.setIndex(new THREE.BufferAttribute(ambil('t', Uint32Array), 1));
  const u = { skala: { value: info.skala }, pusatB: { value: info.pusat.map((q) => new THREE.Vector3(...q)) }, geserB: { value: new Float32Array(7) }, putarB: { value: new Float32Array(7) }, majuB: { value: new Float32Array(7) }, terangB: { value: new Float32Array(7).fill(1) }, kasarK: { value: KASAR }, logamK: { value: LOGAM }, terang: uT.terang, led: uT.led };
  const bahan = new THREE.MeshPhysicalMaterial({ color: 0xffffff, map: warna, normalMap: arah, aoMap: sela, normalMapType: THREE.ObjectSpaceNormalMap, clearcoat: 1, clearcoatRoughness: .06, side: THREE.DoubleSide, envMap });
  bahan.onBeforeCompile = (h) => {
    Object.assign(h.uniforms, u);
    h.vertexShader = h.vertexShader.replace('#include <common>', `#include <common>
      attribute float bagian, jenis; flat varying int vB, vK; uniform float skala, geserB[7], putarB[7], majuB[7]; uniform vec3 pusatB[7];`)
      .replace('#include <begin_vertex>', `vB=int(bagian+.5); vK=int(jenis+.5); vec3 transformed=position*skala; { vec3 pc=pusatB[vB], q=transformed-pc; float a=putarB[vB], c=cos(a), s=sin(a); q.yz=vec2(c*q.y-s*q.z,s*q.y+c*q.z); transformed=q+pc; transformed.z+=geserB[vB]; transformed.y-=majuB[vB]; }`);
    h.fragmentShader = h.fragmentShader.replace('#include <common>', '#include <common>\nflat varying int vB, vK; uniform float kasarK[20], logamK[20], terangB[7], putarB[7], terang, led;')
      .replace('#include <roughnessmap_fragment>', 'float roughnessFactor=kasarK[vK];').replace('#include <metalnessmap_fragment>', 'float metalnessFactor=logamK[vK];')
      .replace('#include <normal_fragment_maps>', THREE.ShaderChunk.normal_fragment_maps.replace('normal = normalize( normalMatrix * normal );', '{ float a=putarB[vB], c=cos(a), s=sin(a); normal.yz=vec2(c*normal.y-s*normal.z,s*normal.y+c*normal.z); } normal = normalize( normalMatrix * normal );'))
      .replace('#include <aomap_fragment>', '#include <aomap_fragment>\nreflectedLight.indirectDiffuse=reflectedLight.indirectDiffuse*.40+material.diffuseColor*(vec3(.017,.0105,.0068)*(.75+.25*normal.y)+vec3(.105,.085,.064)*terang*(.80+.20*normal.z))*mix(1.,ambientOcclusion,.75);')
      .replace('#include <emissivemap_fragment>', 'totalEmissiveRadiance=vK==5?vec3(.205,1.,.392)*(vB==6?led*.05:led):vec3(0.);')
      .replace('#include <lights_physical_fragment>', '#include <lights_physical_fragment>\nmaterial.clearcoat=vK==4?1.:vK==7?.35:vK==11?.45:vK==0?.10:0.;')
      .replace('#include <opaque_fragment>', 'vec3 jadi=outgoingLight*terangB[vB]; gl_FragColor=vec4(jadi/(1.+max(jadi.r,max(jadi.g,jadi.b))),1.);');
  };
  const mesh = new THREE.Mesh(g, bahan); mesh.frustumCulled = false; mesh.matrixAutoUpdate = false; mesh.matrixWorldAutoUpdate = false; mesh.visible = false;
  for (const x of [warna, arah, sela, sketsa]) r.initTexture(x);

  // ---------- lapisan di atas gambar: panel kaca dan sketsa, lalu garis lingkaran, lalu huruf
  cair.gambar = sketsa;
  const uL = { agx: { value: agx }, tka: { value: tk.textures[0] }, tkb: { value: tk.textures[1] }, ...cair.uCair, aspek: { value: 1 }, ruang: { value: 0 }, padam: { value: 0 }, kaca: { value: 0 }, tegak: { value: 0 }, tt: { value: null }, tutupT: { value: 0 } };
  const TITIK = 'varying vec2 vU; void main(){ vU=uv; gl_Position=vec4(position.xy,0.,1.); }', campur_ = { depthTest: false, depthWrite: false, transparent: true, blending: THREE.CustomBlending, blendSrc: THREE.OneFactor, blendDst: THREE.OneMinusSrcAlphaFactor, blendEquation: THREE.AddEquation };
  const layar = new THREE.Mesh(new THREE.PlaneGeometry(2, 2), new THREE.ShaderMaterial({ uniforms: uL, ...campur_, vertexShader: TITIK,
    fragmentShader: `precision highp sampler3D; varying vec2 vU; uniform sampler3D agx; uniform sampler2D tka, tkb; uniform sampler2D tt; uniform float aspek, ruang, padam, kaca, tegak, tutupT; ${cair.GLSL}
      vec3 film(vec3 c){ return texture(agx,clamp(log2(1.+256.*max(c,0.))/12.,0.,1.)*32./33.+.5/33.).rgb; }
      float acak(vec2 p){ return fract(sin(dot(p,vec2(12.9898,78.233)))*43758.5453); }
      void main(){ vec4 hasil=vec4(0.); float tepiK=tegak<.5?(kaca-vU.x)*aspek:kaca-vU.y;       // panel kaca buram di kiri (HP: dari bawah), sama dengan tiga bacaan sebelumnya
        if(kaca>.0001&&tepiK>-.0007){ float bias=pow(clamp(1.-tepiK/.040,0.,1.),2.2); vec2 v0=vU+(tegak<.5?vec2(bias*.030,0.):vec2(0.,bias*.045)); float a0=acak(floor(gl_FragCoord.xy))*6.283; vec3 A=vec3(0.);
          for(int i=0;i<8;i++){ float r1=sqrt((float(i)+.5)/8.)*.06*(1.-.7*bias), a1=a0+float(i)*2.39996; vec2 v1=v0+vec2(cos(a1)/aspek,sin(a1))*r1; A+=texture2D(tka,v1).rgb+texture2D(tkb,v1).rgb*.62; } A/=8.;
          vec2 b0=v0-vec2(.0,.02); vec3 glp=mix(vec3(.082,.034,.012),vec3(.013,.011,.008),smoothstep(.05,1.05,length(b0*vec2(1.5,1.))))+vec3(.030,.024,.012)*smoothstep(.55,1.,vU.y); vec3 o=film(mix(A,glp,padam)); o=mix(vec3(dot(o,vec3(.3,.6,.1))),o,1.18)*mix(.56,.95,padam)+vec3(.040,.030,.022); o+=(acak(floor(gl_FragCoord.xy)+7.)-.5)*.022;
          o+=vec3(1.,.95,.86)*(.42*exp(-pow((tepiK-.0014)/.0011,2.))*(.35+.65*pow(sin((tegak<.5?vU.y:vU.x)*3.1416+.5),2.))+.10*bias); float a=smoothstep(-.0007,.0007,tepiK); hasil=vec4(o*a,a); }
        if(ruang>.001) hasil.rgb+=cairan(vU,aspek)*ruang*(1.-hasil.a)*(1.-tutupT*texture2D(tt,vU).a);
        gl_FragColor=hasil; }` }));
  layar.frustumCulled = false; const adegan = new THREE.Scene(), kam = new THREE.Camera(); adegan.add(layar);

  // ---------- garis: tiap ruas satu kotak tipis. Lingkarannya berubah menjadi garis luar huruf "a" dan "e" yang sebenarnya, jadi ukurannya selalu pas
  const RUAS = 200, MAKS = RUAS * 4 + 170, gG = new THREE.InstancedBufferGeometry(); gG.setAttribute('position', new THREE.Float32BufferAttribute([0, -1, 0, 1, -1, 0, 1, 1, 0, 0, 1, 0], 3)); gG.setIndex([0, 1, 2, 0, 2, 3]);
  const dA = new Float32Array(MAKS * 4), dB = new Float32Array(MAKS * 4), dC = new Float32Array(MAKS * 4), aA = new THREE.InstancedBufferAttribute(dA, 4), aB = new THREE.InstancedBufferAttribute(dB, 4), aC = new THREE.InstancedBufferAttribute(dC, 4);
  for (const x of [aA, aB, aC]) x.setUsage(THREE.DynamicDrawUsage); gG.setAttribute('ujung', aA); gG.setAttribute('rupa', aB); gG.setAttribute('warna', aC); gG.instanceCount = 0;
  const uG = { aspek: uL.aspek, px: { value: .001 }, batas: { value: new V4(-9, -9, 0, 0) } };
  const garis = new THREE.Mesh(gG, new THREE.ShaderMaterial({ uniforms: uG, ...campur_, side: THREE.DoubleSide,
    // rupa: tebal, jenis (0 putus-putus, 1 utuh, 2 kotak, 3 titik), panjang jejak awal dan akhir
    vertexShader: `attribute vec4 ujung, rupa, warna; uniform float aspek, px; varying vec4 vC; varying vec3 vQ; varying vec2 vP; flat varying float vJ; varying float vT;
      void main(){ vec2 a=ujung.xy, b=ujung.zw, d=b-a; float l=length(d), w=rupa.x+px*1.2; vec2 t=l>1e-6?d/l:vec2(1.,0.), n=vec2(-t.y,t.x), p; vJ=rupa.y; vT=rupa.x; vC=warna;
        if(rupa.y>1.5){ p=a+vec2(position.x*2.-1.,position.y)*w; vQ=vec3((position.x*2.-1.)*w,position.y*w,0.); } else { p=mix(a,b,position.x)+n*position.y*w; vQ=vec3(mix(rupa.z,rupa.w,position.x),position.y*w,0.); }
        vP=p; gl_Position=vec4(p*vec2(2./aspek,2.),0.,1.); }`,
    fragmentShader: `varying vec4 vC; varying vec3 vQ; varying vec2 vP; flat varying float vJ; varying float vT; uniform float px; uniform vec4 batas;
      void main(){ float d=vJ>2.5?length(vQ.xy):vJ>1.5?max(abs(vQ.x),abs(vQ.y)):abs(vQ.y), a=1.-smoothstep(vT-px*.6,vT+px*.6,d);
        if(vJ<.5){ float f=abs(fract(vQ.x)-.5), w=fwidth(vQ.x); a*=1.-smoothstep(.28-w,.28+w,f); } if(vP.x<batas.x||vP.y<batas.y) a=0.; gl_FragColor=vec4(vC.rgb,1.)*vC.a*a; }` }));
  garis.frustumCulled = false; garis.renderOrder = 1; adegan.add(garis);
  const uH = { aspek: uL.aspek, teks: { value: null }, hurufM: { value: new THREE.Matrix3() }, hurufW: { value: new V4(1, .93, .85, 0) } };
  const hurufL = new THREE.Mesh(new THREE.PlaneGeometry(2, 2), new THREE.ShaderMaterial({ uniforms: uH, ...campur_, vertexShader: TITIK,
    fragmentShader: 'varying vec2 vU; uniform sampler2D teks; uniform float aspek; uniform mat3 hurufM; uniform vec4 hurufW; void main(){ vec2 q=(hurufM*vec3((vU-.5)*vec2(aspek,1.),1.)).xy; float a=q.x>0.&&q.x<1.&&q.y>0.&&q.y<1.?texture2D(teks,q).a*hurufW.a:0.; gl_FragColor=vec4(hurufW.rgb,1.)*a; }' }));
  hurufL.frustumCulled = false; hurufL.renderOrder = 2; adegan.add(hurufL);

  // ---------- huruf nama, dan garis luar "a" dan "e" yang dirunut dari bentuk hurufnya
  const huruf = { gambar: null, lebar: 1, tinggi: 1, geserY: 0, garis: [] };
  function runut(b, L, H) {                                          // garis tepi bentuk (marching squares), dari yang terpanjang
    const isi = (x, y) => x >= 0 && y >= 0 && x < L && y < H ? b[(y * L + x) * 4 + 3] / 255 : 0, dari = new Map(), T_ = .5, kunci = (q) => q.id;
    for (let y = 0; y < H; y++) for (let x = 0; x < L; x++) {
      const v = [isi(x, y), isi(x + 1, y), isi(x + 1, y + 1), isi(x, y + 1)], k_ = v.map((q) => q > T_), P = [[x, y], [x + 1, y], [x + 1, y + 1], [x, y + 1]]; if (k_.every((q) => q === k_[0])) continue;
      const sisi = [`h${x},${y}`, `v${x + 1},${y}`, `h${x},${y + 1}`, `v${x},${y}`], pot = []; for (let i = 0; i < 4; i++) { const j = (i + 1) % 4; if (k_[i] !== k_[j]) { const f = (T_ - v[i]) / (v[j] - v[i]); pot.push({ p: [P[i][0] + (P[j][0] - P[i][0]) * f, P[i][1] + (P[j][1] - P[i][1]) * f], masuk: k_[j], id: sisi[i] }); } }
      const a = pot.find((q) => q.masuk), z = pot.find((q) => !q.masuk); if (pot.length === 2) dari.set(kunci(a), [a.p, kunci(z)]); else for (let i = 0; i < 4; i += 2) { const m = pot[i].masuk ? pot[i] : pot[i + 1], n_ = pot[i].masuk ? pot[i + 1] : pot[i]; dari.set(kunci(m), [m.p, kunci(n_)]); }
    }
    const semua = []; while (dari.size) { const [k0] = dari.keys(); let k1 = k0; const J = []; while (dari.has(k1)) { const [p, q] = dari.get(k1); dari.delete(k1); J.push(p); k1 = q; } if (J.length > 60) semua.push(J); }
    return semua.sort((p, q) => q.length - p.length);
  }
  function ratakan(J, di) {                                          // dihaluskan sedikit, dibagi rata menurut panjang, mulai dari titik teratas, searah jarum jam
    const n = J.length, S = J.map((_, i) => { let x = 0, y = 0, w = 0; for (let d = -3; d <= 3; d++) { const q = J[(i + d + n) % n], b = 4 - Math.abs(d); x += q[0] * b; y += q[1] * b; w += b; } return di(x / w, y / w); });
    let luas = 0; for (let i = 0; i < n; i++) { const p = S[i], q = S[(i + 1) % n]; luas += p[0] * q[1] - q[0] * p[1]; } if (luas > 0) S.reverse(); let a = 0; S.forEach((p, i) => { if (p[1] > S[a][1]) a = i; }); const U = [...S.slice(a), ...S.slice(0, a)], P = [0]; for (let i = 0; i < n; i++) { const p = U[i], q = U[(i + 1) % n]; P.push(P[i] + Math.hypot(q[0] - p[0], q[1] - p[1])); }
    const hasil = []; let j = 0; for (let i = 0; i < RUAS; i++) { const s = i / RUAS * P[n]; while (P[j + 1] < s) j++; const f = (s - P[j]) / (P[j + 1] - P[j]), p = U[j], q = U[(j + 1) % n]; hasil.push([p[0] + (q[0] - p[0]) * f, p[1] + (q[1] - p[1]) * f]); }
    return hasil;
  }
  function tata(w, h) {
    const a = w / h, c = document.createElement('canvas'), k = c.getContext('2d', { willReadFrequently: true }), F = 520, H = 640, dasar = 470, font = `600 ${F}px "Schibsted Grotesk", Geist, sans-serif`; k.font = font; k.letterSpacing = `${-.035 * F}px`; const L = Math.ceil(k.measureText('Tane').width + .035 * F) + 40; c.width = L; c.height = H; k.font = font; k.letterSpacing = `${-.035 * F}px`; k.fillStyle = '#fff'; k.fillText('Tane', 20, dasar);
    huruf.gambar?.dispose(); const x = new THREE.CanvasTexture(c); x.colorSpace = THREE.NoColorSpace; x.minFilter = THREE.LinearMipmapLinearFilter; x.anisotropy = 8; huruf.gambar = x; r.initTexture(x); uH.teks.value = x;
    if (!huruf.mentah || huruf.font !== document.fonts.check(font)) {
      huruf.font = document.fonts.check(font); const J = runut(k.getImageData(0, 0, L, H).data, L, H), jarak = -.035 * F, kiri = (awal) => 20 + k.measureText(awal).width; huruf.mentah = [['T', 'Ta'], ['Tan', 'Tane']].map(([awal, akhir]) => { const x0 = kiri(awal) + jarak * .5, x1 = kiri(akhir) - jarak * .5; return J.filter((g_) => { const x = g_.reduce((n, q) => n + q[0], 0) / g_.length; return x > x0 && x < x1; }).slice(0, 2); });   // dirunut dari gambar yang sama dengan yang tampil
    }
    const S = Math.min(.90 * a / (L - 40), .88 / H), ys = huruf.mentah[0][0].map((p) => p[1]), yT = (Math.min(...ys) + Math.max(...ys)) / 2, di = (x_, y_) => [(x_ + .5 - L / 2) * S, (yT - y_) * S]; huruf.lebar = L * S; huruf.tinggi = H * S; huruf.geserY = (yT + .5 - H / 2) * S;       // huruf dipusatkan pada tinggi huruf kecil
    huruf.garis = huruf.mentah.flatMap((g_) => g_.map((J) => ratakan(J, di)));                                                                   // a luar, a dalam, e luar, e dalam
  }
  // C: tengah dan ukuran lingkaran, dl: ukuran lingkaran dalam, m: pangkat (2 bulat, lebih besar makin persegi), th: miring, P: 0 lingkaran, 1 huruf
  const jejak = Array.from({ length: RUAS }, () => [0, 0]);
  function garisi({ C, dl, m, th, P, garis: G, gagang, pandu, lingkar, H, batas }) {
    let n = 0; const px = 1 / H, KREM = [1, .933, .847], JINGGA = [1, .545, .235], tambah = (x0, y0, x1, y1, w, j, s0, s1, w_, a) => { if (n >= MAKS || a < .004) return; dA.set([x0, y0, x1, y1], n * 4); dB.set([w, j, s0, s1], n * 4); dC.set([...w_, a], n * 4); n++; };
    const cs = Math.cos(th), sn = Math.sin(th);
    for (let i = 0; i < (P > .0005 ? 4 : 2); i++) {
      const dalam = i % 2, rx = C[2] * (dalam ? dl[0] : 1), ry = C[3] * (dalam ? dl[1] : 1), g_ = huruf.garis[i]; let pj = 0;
      for (let j = 0; j < RUAS; j++) { const a = j / RUAS * Math.PI * 2, X = Math.sin(a), Y = Math.cos(a), k_ = m === 2 ? 1 : (Math.abs(X) ** m + Math.abs(Y) ** m) ** (-1 / m), x = X * k_ * rx, y = Y * k_ * ry; let u_ = cs * x - sn * y + C[0], v = sn * x + cs * y + C[1]; if (P > 0 && g_) { u_ += (g_[j][0] - u_) * P; v += (g_[j][1] - v) * P; } jejak[j][0] = u_; jejak[j][1] = v; if (j) pj += Math.hypot(u_ - jejak[j - 1][0], v - jejak[j - 1][1]); }
      const bagi = Math.round(pj / .0185) / RUAS, w = Math.max(px * .75, .00105); for (let j = 0; j < RUAS * lingkar; j++) { const p = jejak[j], q = jejak[(j + 1) % RUAS]; tambah(p[0], p[1], q[0], q[1], w, 0, j * bagi, (j + 1) * bagi, KREM, G * .92); }
      if (gagang > .004) {                                           // gagang pada empat titik terluar
        let at = 0, ba = 0, ki = 0, ka = 0; for (let j = 1; j < RUAS; j++) { const p = jejak[j]; if (p[1] > jejak[at][1]) at = j; if (p[1] < jejak[ba][1]) ba = j; if (p[0] < jejak[ki][0]) ki = j; if (p[0] > jejak[ka][0]) ka = j; }
        const tg = .5523 + .37 * Math.min(1, Math.max(0, (m - 2) / 3)), lx = (jejak[ka][0] - jejak[ki][0]) / 2 * tg * (1 - .45 * P), ly = (jejak[at][1] - jejak[ba][1]) / 2 * tg * (1 - .45 * P), kc = dalam ? .0034 : .0044;
        for (const [j, dx, dy] of [[at, lx, 0], [ba, lx, 0], [ki, 0, ly], [ka, 0, ly]]) { const [x, y] = jejak[j]; tambah(x - dx, y - dy, x + dx, y + dy, px * .8, 1, 0, 1, JINGGA, .85 * gagang); tambah(x, y, x, y, kc * 1.25, 2, 0, 0, JINGGA, gagang); tambah(x - dx, y - dy, x - dx, y - dy, kc, 3, 0, 0, JINGGA, gagang); tambah(x + dx, y + dy, x + dx, y + dy, kc, 3, 0, 0, JINGGA, gagang);
          if (pandu > .004 && i < 2) { const v = dx ? 1 : 0, B = .56; for (let q = -B; q < B; q += .14) { const a_ = pandu * .30 * Math.exp(-((q + .07) ** 2) * 6); if (v) tambah(x + q, y, x + q + .14, y, px * .5, 0, q * 62, (q + .14) * 62, KREM, a_); else tambah(x, y + q, x, y + q + .14, px * .5, 0, q * 62, (q + .14) * 62, KREM, a_); } } }
      }
    }
    gG.instanceCount = n; uG.px.value = px; uG.batas.value.set(batas[0], batas[1], 0, 0); for (const x of [aA, aB, aC]) { x.clearUpdateRanges(); x.addUpdateRange(0, n * 4); x.needsUpdate = true; }
  }
  return { info, u, uL, uH, mesh, bahan, huruf, tata, garisi, cair, gambarkan() { r.setRenderTarget(null); layar.visible = uL.kaca.value > .0001 || uL.ruang.value > .001; garis.visible = gG.instanceCount > 0; hurufL.visible = uH.hurufW.value.w > .001; r.render(adegan, kam); },
    async siapkan() { cair.langkah(.016, 1.6, .5, .5, 1); cair.langkah(.016, 1.6, .52, .5, 1); cair.sketsa(0, 0, 1.6, 64, 40); gG.instanceCount = 1; dC[3] = 0; layar.visible = garis.visible = hurufL.visible = true; r.setRenderTarget(null); await r.compileAsync(adegan, kam); r.setRenderTarget(null); r.render(adegan, kam); } };   // semua nilainya nol, jadi tidak terlihat
}
