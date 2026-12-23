// Meja kenari, benda-benda yang bergeser masuk, dan Tane sungguhan.
// Setiap benda adalah render Blender beserta bayangannya, dalam dua lapis cahaya (langit dan matahari), jadi bayangan daun tetap hidup.
import * as THREE from 'three';
import { LENGKUNG } from './kaca.js';
import { buatRebah } from './rebah.js';

const V3 = THREE.Vector3, M4 = THREE.Matrix4, Q = THREE.Quaternion, V2 = THREE.Vector2;
const aset = (n) => new URL(`./beranda/aset/${n}`, document.baseURI);
export const jepit = (x, a = 0, b = 1) => Math.min(b, Math.max(a, x));
export const antara = (x, a, b) => { x = jepit((x - a) / (b - a)); return x * x * (3 - 2 * x); };
const lembut = (x) => 1 - (1 - jepit(x)) ** 4;                      // masuk cepat, berhenti sangat pelan, tanpa pantulan

const BUKA = /* glsl */`vec3 buka(vec3 y){ return (exp2(y*12.)-1.)/256.; }`;
const RIMBUN = /* glsl */`uniform sampler2D gobo; uniform vec3 surya; uniform vec4 goyang;
vec2 ayun(vec2 q, vec2 pangkal, float s){ q-=pangkal; s*=.35+.4*length(q); float c=cos(s), d=sin(s); q=mat2(c,d,-d,c)*q+pangkal; return vec2(q.x/8.+.5,.5-q.y/6.); }
float rimbun(vec3 p){ vec2 q=p.xy-surya.xy/surya.z*p.z+goyang.zw; return mix(.20,1.,texture2D(gobo,ayun(q,vec2(-2.6,.8),goyang.x)).r*texture2D(gobo,ayun(q,vec2(-1.15,1.45),goyang.y)).g); }`;
const DERAU = /* glsl */`
float acak(vec2 p){ p=fract(p*vec2(123.34,456.21)); p+=dot(p,p+45.32); return fract(p.x*p.y); }
float derau(vec2 p){ vec2 i=floor(p), f=fract(p); f=f*f*(3.-2.*f); return mix(mix(acak(i),acak(i+vec2(1,0)),f.x),mix(acak(i+vec2(0,1)),acak(i+vec2(1,1)),f.x),f.y); }`;

const ambil = async (n) => { const r = await fetch(aset(n)); if (!r.ok) throw new Error(`${n}: ${r.status}`); return r; };
async function bitmap(n) { return createImageBitmap(await (await ambil(n)).blob(), { colorSpaceConversion: 'none', premultiplyAlpha: 'none' }); }
async function gambar(n, srgb) {
  const t = new THREE.Texture(await bitmap(n));
  t.flipY = false; t.colorSpace = srgb ? THREE.SRGBColorSpace : THREE.NoColorSpace; t.minFilter = THREE.LinearMipmapLinearFilter; t.anisotropy = 8; t.needsUpdate = true;
  return t;
}
async function tabelWarna() {
  const b = await bitmap('agx.png'), k = new OffscreenCanvas(b.width, b.height).getContext('2d'); k.drawImage(b, 0, 0);
  const t = new THREE.Data3DTexture(new Uint8Array(k.getImageData(0, 0, b.width, b.height).data.buffer), 33, 33, 33);
  t.minFilter = t.magFilter = THREE.LinearFilter; t.unpackAlignment = 1; t.needsUpdate = true; return t;
}
const matriks = (r) => new M4().set(...r.flat());

// arah datang, jarak, putaran awal, urutan, dan tinggi (untuk gerak semu saat meja digoyang)
const MASUK = {
  daun: [[-.35, -1], 1.3, -.9, .0, .05], daunkecil: [[-.10, -1], 1.2, 1.1, .05, .05], tali: [[-.10, 1], 1.5, .7, .06, .06], benih: [[-1, -.45], 1.9, .35, .12, .04, -.06, -.30],
  papan: [[1, -.35], 1.8, -.4, .20, .03], cabai: [[.35, -1], 1.3, .8, .26, .05], pot: [[1, .55], 2.1, -.3, .30, .30],
};

// geseran khusus layar tegak supaya judul bebas dan benda tetap kelihatan
const TEGAK = { tali: [.52, .20], cabai: [-.26, .02], daunkecil: [-.10, -.02], pot: [-.42, .10] };
// benda yang boleh tersenggol kursor: [kepekaan, putaran terbesar (rad), geseran terbesar]. Meja, sudut pandang, dan Tane diam.
const LENTUR = { daun: [1.4, .060, .040], daunkecil: [1.6, .070, .042], tali: [.7, .022, .022], benih: [.8, .022, .028], papan: [1, .032, .032], cabai: [1.1, .045, .034], pot: [.6, .016, .018] };

// foto: [berkas, titik tengah mendatar yang dijaga di layar tegak]. Lapisan ke-7 adalah foto pertama tanpa Tane
const FL = 832, FT = 1056, FOTO = [['konde', .60], ['pegang', .44], ['saku', .54], ['tas', .50], ['pangku', .50], ['tancap', .50], ['meja', .50]];
const KONDE = /*KONDE*/{ x: 0.7309, y: 0.2524, satuan: 0.1112, miring: 0.4352, masukX: 0.6732, masukY: 0.3564 };
async function muatFoto() {
  const n = 8, d = new Uint8Array(FL * FT * 4 * n), q = new OffscreenCanvas(FL, FT).getContext('2d', { willReadFrequently: true });
  const b = await Promise.all([...FOTO.slice(0, 6).map((f) => f[0]), 'kosong', 'meja'].map(async (x) => createImageBitmap(await (await fetch(new URL(`./beranda/foto/${x}.webp`, document.baseURI))).blob())));
  for (let i = 0; i < n; i++) { q.drawImage(b[i], 0, 0, FL, FT); b[i].close(); d.set(q.getImageData(0, 0, FL, FT).data, i * FL * FT * 4); await new Promise((s) => setTimeout(s)); }
  const t = new THREE.DataArrayTexture(d, FL, FT, n); t.minFilter = THREE.LinearMipmapLinearFilter; t.magFilter = THREE.LinearFilter; t.generateMipmaps = true; t.needsUpdate = true; return t;
}

export async function buatDunia(kanvas, { hemat = false } = {}) {
  const r = new THREE.WebGLRenderer({ canvas: kanvas, antialias: false, powerPreference: 'high-performance' });
  r.toneMapping = THREE.NoToneMapping; r.autoClear = false;
  const [info, isi, lut] = await Promise.all([ambil('dunia.json').then((x) => x.json()), ambil('alat.bin').then((x) => x.arrayBuffer()), tabelWarna()]);
  const kosong = new THREE.DataTexture(new Uint8Array([0, 0, 0, 0]), 1, 1); kosong.needsUpdate = true;

  // ---------- kamera kunci: sama persis dengan kamera Blender
  const camM = matriks(info.cam), keKamera = camM.clone().invert(), dev = matriks(info.dev);
  const tinggiP = info.tv / info.jarak / 2 * info.lebih, lebarP = tinggiP * 16 / 9;                 // setengah gambar, pada jarak satu
  const petakGambar = new M4().set(.5 / lebarP, 0, -.5, 0, 0, -.5 / tinggiP, -.5, 0, 0, 0, -1, 0, 0, 0, -1, 0);
  const kamera = new THREE.PerspectiveCamera(20, 1, .3, 60), kameraT = new THREE.PerspectiveCamera(), asal = new V3().setFromMatrixPosition(camM);
  const diMeja = (a, b, h) => { const d = new V3((a * 2 - 1) * lebarP, (1 - b * 2) * tinggiP, -1).transformDirection(camM); return asal.clone().addScaledVector(d, (h - asal.z) / d.z); };
  const PUSAT = new V3(...info.tane), JANGKAR = PUSAT.clone().applyMatrix4(keKamera);

  const u = { t: { value: 0 }, gobo: { value: kosong }, surya: { value: new V3(...info.matahari) }, goyang: { value: new THREE.Vector4() }, buram: { value: 0 } };

  // ---------- meja dan benda: dua sasaran sekaligus (langit, matahari)
  const adeganMeja = new THREE.Scene(), benda = {};
  function lembar(nama, petak, h) {
    const [a0, b0, a1, b1] = petak, s = [[a0, b0], [a1, b0], [a1, b1], [a0, b1]].map(([a, b]) => diMeja(a, b, h));
    const c = s.reduce((x, p) => x.add(p), new V3()).multiplyScalar(.25), g = new THREE.BufferGeometry();
    g.setAttribute('position', new THREE.Float32BufferAttribute(s.flatMap((p) => [p.x - c.x, p.y - c.y, p.z - c.z]), 3)); g.setAttribute('uv', new THREE.Float32BufferAttribute([0, 0, 1, 0, 1, 1, 0, 1], 2)); g.setIndex([0, 2, 1, 0, 3, 2]);
    const un = { ...u, amb: { value: kosong }, sun: { value: kosong }, tampak: { value: 1 }, kabur: { value: 0 }, pusat: { value: PUSAT }, singkap: { value: new V2(1, 1) }, asalP: { value: c }, mata: { value: asal } };
    const m = new THREE.Mesh(g, new THREE.ShaderMaterial({ glslVersion: THREE.GLSL3, uniforms: un, transparent: true, premultipliedAlpha: true, depthTest: false, depthWrite: false, side: THREE.DoubleSide,
      vertexShader: 'out vec2 vU; out vec3 vP, vR; uniform vec3 asalP; void main(){ vU=uv; vR=position+asalP; vP=(modelMatrix*vec4(position,1.)).xyz; gl_Position=projectionMatrix*viewMatrix*vec4(vP,1.); }',
      // kedalaman bidang: makin jauh dari Tane makin lembut, dan seluruhnya lembut saat pembuka
      fragmentShader: `layout(location=0) out vec4 oA; layout(location=1) out vec4 oB; in vec2 vU; in vec3 vP, vR; uniform sampler2D amb, sun; uniform float tampak, kabur, buram; uniform vec2 singkap; uniform vec3 mata; ${BUKA} ${DERAU}
        vec4 baca(sampler2D s, float l){ vec4 x=texture(s,vU); x.rgb=buka(x.rgb); if(l>=.35){ x=vec4(0.); float w=0.;
          vec2 p=exp2(l)*.75/vec2(textureSize(s,0)); for(int j=-1;j<=1;j++) for(int i=-1;i<=1;i++){ float k=(i==0?2.:1.)*(j==0?2.:1.); vec4 q=textureLod(s,vU+vec2(i,j)*p,max(0.,l-.6)); x+=vec4(buka(q.rgb),q.a)*k; w+=k; } x/=w; } return x; }
        void main(){ float l=kabur+buram+smoothstep(1.05,2.4,length(vP.xy)) *1.5; oA=baca(amb,l)*tampak; oB=baca(sun,l)*tampak;
          if(singkap.y<1.){ vec2 q=(mata+(vR-mata)*(mata.z/(mata.z-vR.z))).xy-vec2(1.60,.80), arah=vec2(-.829,-.559); float a=max(singkap.y,smoothstep(.36,.42,dot(q,arah))*smoothstep(0.,.10,singkap.x*1.35-length(q-arah*.36)-.16*derau(q*26.))); oA*=a; oB*=a; } }` }));
    m.frustumCulled = false; m.renderOrder = adeganMeja.children.length; m.userData = { c, un, petak, h, poros: c.clone(), topeng: null }; adeganMeja.add(m); return (benda[nama] = m);
  }
  { const g = new THREE.PlaneGeometry(16, 16), un = { ...u, amb: { value: kosong }, sun: { value: kosong }, petakA: { value: petakGambar.clone().multiply(keKamera) } }, o = new THREE.Mesh(g, new THREE.ShaderMaterial({ glslVersion: THREE.GLSL3, uniforms: un, depthTest: false, depthWrite: false,
      vertexShader: 'out vec3 vP; void main(){ vP=(modelMatrix*vec4(position,1.)).xyz; gl_Position=projectionMatrix*viewMatrix*vec4(vP,1.); }',
      fragmentShader: `layout(location=0) out vec4 oA; layout(location=1) out vec4 oB; in vec3 vP; uniform sampler2D amb, sun; uniform mat4 petakA; uniform float buram; ${BUKA}
        void main(){ vec4 a=petakA*vec4(vP,1.); vec2 q=1.-abs(mod(a.xy/a.w,2.)-1.); float l=1.5+buram+length(vP.xy)*.7; oA=vec4(buka(textureLod(amb,q,l).rgb),1.); oB=vec4(buka(textureLod(sun,q,l).rgb),1.); }` })); o.frustumCulled = false; o.visible = false; adeganMeja.add(o); benda.luas = o; o.userData.un = un; }
  lembar('alas', [0, 0, 1, 1], 0);
  lembar('bayang', info.petak.bayang, 0);
  for (const n of Object.keys(MASUK)) lembar(n, info.petak[n], MASUK[n][4]);

  const rebah = buatRebah({ surya: u.surya.value, mata: asal, tinggi: MASUK.pot[4] }); rebah.grup.children.forEach((o) => { o.renderOrder = benda.pot.renderOrder + (o.renderOrder - 19) * .1; }); adeganMeja.add(rebah.grup);   // pot yang berdiri lalu rebah

  // ---------- Tane
  const g = new THREE.BufferGeometry(), iris = (n, T) => new T(isi, ...info.isi[n]);
  g.setAttribute('position', new THREE.BufferAttribute(iris('p', Int16Array), 4, true)); g.setAttribute('normal', new THREE.BufferAttribute(iris('n', Int8Array), 4, true));
  g.setAttribute('uv', new THREE.BufferAttribute(iris('uv', Uint16Array), 2, true)); g.setAttribute('jenis', new THREE.BufferAttribute(iris('m', Uint8Array), 1)); g.setIndex(new THREE.BufferAttribute(iris('t', Uint32Array), 1));
  const mT = new THREE.MeshPhysicalMaterial({ color: 0xffffff, map: kosong, normalMap: kosong, aoMap: kosong, normalMapType: THREE.ObjectSpaceNormalMap, clearcoat: 1, clearcoatRoughness: .05, side: THREE.DoubleSide });
  const uT = { ...u, skala: { value: info.skala }, petak: { value: petakGambar.clone().multiply(keKamera).multiply(dev) }, dev: { value: dev }, tAmb: { value: kosong }, tSun: { value: kosong }, meja: { value: 1 }, isian: { value: 0 }, garis: { value: 1 }, sapu: { value: 0 }, tengah: { value: new V2() }, led: { value: 1 }, terang: { value: 0 }, pijar: { value: 0 }, cap: { value: 0 }, capT: { value: kosong }, capK: { value: new THREE.Vector4(0, .10, .5, .2) }, makro: { value: 0 } };
  mT.onBeforeCompile = (h) => {
    Object.assign(h.uniforms, uT);
    h.vertexShader = h.vertexShader.replace('#include <common>', '#include <common>\nattribute float jenis; varying float vJ; varying vec3 vO, vW; varying vec4 vA; uniform float skala; uniform mat4 petak, dev;')
      .replace('#include <begin_vertex>', 'vec3 transformed=position*skala; vJ=jenis; vO=transformed; vA=petak*vec4(transformed,1.); vW=(dev*vec4(transformed,1.)).xyz;');
    h.fragmentShader = h.fragmentShader.replace('#include <common>', `#include <common>
      varying float vJ; varying vec3 vO, vW; varying vec4 vA; uniform sampler2D tAmb, tSun; uniform float meja, isian, garis, sapu, led, terang, pijar, cap, makro; uniform sampler2D capT; uniform vec4 capK; uniform vec2 tengah; ${BUKA} ${RIMBUN} ${DERAU}
      float acak1(float n){ return fract(sin(n*12.9898)*43758.5453); }
      float pilih(float a, float b, float c, float d, float e, float f, float g_){ float j=floor(vJ+.5); return j<.5?a:j<1.5?b:j<2.5?c:j<3.5?d:j<4.5?e:j<5.5?f:g_; }`)
      .replace('#include <roughnessmap_fragment>', `float bubut=0.; if(floor(vJ+.5)==2.){ float s=vO.z*520., l=fwidth(s); bubut=(acak1(floor(s))-.5)*(1.-smoothstep(.35,1.1,l))+(acak1(floor(vO.z*90.))-.5)*.35; }   // bekas bubut pada besi, hilang sendiri bila terlalu jauh
      float roughnessFactor=pilih(.47,.60,.17+.13*(bubut+.5),.6,.30,.4,.6);`)
      .replace('#include <normal_fragment_maps>', '#include <normal_fragment_maps>\nif(makro>.001&&vJ<1.5){ vec2 q=vO.xz; float e=.0035, a=derau(q*210.)+.5*derau(q*520.), b=derau((q+vec2(e,0.))*210.)+.5*derau((q+vec2(e,0.))*520.), c=derau((q+vec2(0.,e))*210.)+.5*derau((q+vec2(0.,e))*520.); normal=normalize(normal+normalMatrix*vec3(a-b,0.,a-c)*.34*makro); }\nif(bubut!=0.) normal=normalize(normal+normalize(normalMatrix*vec3(0.,0.,1.))*bubut*.10);')
      .replace('#include <aomap_fragment>', '#include <aomap_fragment>\nreflectedLight.indirectDiffuse=reflectedLight.indirectDiffuse*.40+material.diffuseColor*(vec3(.017,.0105,.0068)*(.75+.25*normal.y)+vec3(.105,.085,.064)*terang*(.80+.20*normal.z)+vec3(1.,.66,.36)*pijar*pow(max(0.,.35-normal.y*.65),1.5))+material.specularColor*vec3(1.,.7,.42)*pijar*.9*max(0.,-normal.y+.25)*step(1.5,vJ);')   // badan plastik tidak ikut silau, besi tetap memantulkan lampu penuh
      .replace('#include <metalnessmap_fragment>', 'float metalnessFactor=pilih(0.,0.,1.,0.,.25,0.,0.);')
      .replace('#include <emissivemap_fragment>', 'vec3 warnaLed=vec3(.205,1.,.392); totalEmissiveRadiance=floor(vJ+.5)==5.?warnaLed*(vO.z<-.5?led*.05:led):vec3(0.);')
      .replace('#include <lights_physical_fragment>', '#include <lights_physical_fragment>\nmaterial.clearcoat=pilih(.10,0.,0.,0.,1.,.3,0.);')
      .replace('#include <opaque_fragment>', `
        vec3 jadi=outgoingLight;
        if(meja>.001){ vec2 a=vA.xy/vA.w; jadi=mix(jadi,buka(texture2D(tAmb,a).rgb)+buka(texture2D(tSun,a).rgb)*rimbun(vW),meja); }
        if(cap>.001&&vO.y>0.){ vec2 q=vec2(capK.x-vO.x,vO.z-capK.y)/capK.zw+.5; if(q.x>0.&&q.x<1.&&q.y>0.&&q.y<1.) jadi=mix(jadi,jadi*vec3(.050,.066,.052),texture2D(capT,q).a*cap); }
        if(garis>.001){                                   // rangka: hanya sisi yang sudah dilewati sapuan
          vec2 d=gl_FragCoord.xy-tengah; float sudut=fract(atan(d.x,d.y)/6.28318+1.); float lewat=smoothstep(0.,.012,sapu-sudut);
          float tepi=1.-abs(dot(normalize(vNormal),normalize(vViewPosition))), k=max(smoothstep(.70,.86,tepi),smoothstep(.02,.10,fwidth(vJ)));
          vec2 q=vec2(vO.z*9.,atan(vO.x,-vO.y)*3.8197); vec2 kisi=abs(fract(q+.5)-.5)/max(fwidth(q),1e-4); if(vJ<1.5) k=max(k,(1.-smoothstep(.6,1.5,min(kisi.x,kisi.y)))*.42);   // garis rangka badan
          vec3 kawat=vec3(.95,.74,.50)*k*lewat, isi_=vec3(.085,.050,.028)*lewat; float ujung=exp(-pow((sapu-sudut)*26.,2.))*step(sapu,.999);
          jadi=mix(kawat+isi_+vec3(.9,.5,.2)*ujung*k,jadi,isian); }
        gl_FragColor=vec4(jadi,mix(1.,max(.0,isian),garis)); if(garis<.5) gl_FragColor.rgb/=1.+max(jadi.r,max(jadi.g,jadi.b));`);
  };
  const adeganTane = new THREE.Scene(), tane = new THREE.Mesh(g, mT); tane.frustumCulled = false; tane.matrixAutoUpdate = false; adeganTane.add(tane);
  {
    const W = 1024, H = 512, o = new Uint16Array(W * H * 4), R = Math.PI / 180, F = THREE.DataUtils.toHalfFloat;
    // [arah mendatar (0 = dari penonton), tinggi, setengah lebar, setengah tinggi, kelembutan tepi, kekuatan, warna]
    const LAMPU = [[0, 22, 15, 36, 2, 30, [1, .82, .62]], [0, 22, 1.2, 38, .7, -27, [1, .82, .62]], [62, 4, 2.4, 54, 1.2, 8, [1, .60, .30]]];   // satu lampu saja; yang kedua hanya garis tepi tipis supaya sisi gelap tetap terbaca bentuknya
    for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) {
      const v = ((y + .5) / H - .5) * 180, h = ((x + .5) / W - .5) * 360 - 90, i = (y * W + x) * 4; let r_ = .012, g_ = .0085, b_ = .0065; if (v < -35) { r_ += .030; g_ += .016; b_ += .008; }   // pantulan lantai cokelat
      for (const [a, t, w, q, s, k_, c] of LAMPU) {
        const da = Math.abs((((-h - a) % 360) + 540) % 360 - 180) * Math.max(.2, Math.cos(v * R)), dt = Math.abs(v - t), e = antara(w + s - da, 0, 2 * s) * antara(q + s - dt, 0, 2 * s) * k_ * (.72 + .28 * (1 - dt / q)); if (e) { r_ += e * c[0]; g_ += e * c[1]; b_ += e * c[2]; }
      }
      o[i] = F(Math.max(0, r_)); o[i + 1] = F(Math.max(0, g_)); o[i + 2] = F(Math.max(0, b_)); o[i + 3] = F(1);
    }
    const e = new THREE.DataTexture(o, W, H, THREE.RGBAFormat, THREE.HalfFloatType); e.mapping = THREE.EquirectangularReflectionMapping; e.minFilter = e.magFilter = THREE.LinearFilter; e.needsUpdate = true;
    const p = new THREE.PMREMGenerator(r); mT.envMap = p.fromEquirectangular(e).texture; p.dispose(); e.dispose();
  }

  // ---------- gabungan akhir
  const opsi = { type: THREE.HalfFloatType, samples: 4 };
  const Tm = new THREE.WebGLRenderTarget(4, 4, { ...opsi, count: 2, depthBuffer: false, samples: 0 }), Tt = new THREE.WebGLRenderTarget(4, 4, opsi), Tj = new THREE.WebGLRenderTarget(4, 4, { depthBuffer: false }), Tk = new THREE.WebGLRenderTarget(4, 4, { ...opsi, count: 2, depthBuffer: false, samples: 0 });
  let Tp = null; const sasaranPot = () => new THREE.WebGLRenderTarget(Tm.width, Tm.height, { ...opsi, count: 2, depthBuffer: true });   // bertepi halus dan berkedalaman, hanya selama pot bergerak
  const uF = { ...u, mA: { value: Tm.textures[0] }, mB: { value: Tm.textures[1] }, tn: { value: Tt.texture }, garis: uT.garis, agx: { value: lut }, sinar: { value: new M4() }, mata: { value: new V3() }, lampu: { value: new V2() }, pusat: { value: PUSAT },
    bukaan: { value: 0 }, padam: { value: 0 }, aspek: { value: 1 }, kursor: { value: new V2() }, awal: { value: 1 }, nyala: { value: new THREE.Vector4(0, 0, 1, 1) }, tepi: { value: new V2(0, 1) },
    cincin: { value: new THREE.Vector4(.5, .5, .36, 0) }, bingkai: { value: new THREE.Vector4(.38, .38, 0, 1) }, noktah: { value: new THREE.Vector4(0, 0, 0, 0) },
    teks: { value: kosong }, pendar: { value: kosong }, kotakT: { value: new THREE.Vector4(0, 0, 1, 1) }, tulis: { value: new THREE.Vector4(2, 0, 0, .5) },
    foto: { value: null }, lensa: { value: 0 }, resolusiY: { value: 1000 }, tj: { value: Tj.texture }, jend: { value: new THREE.Vector4(1, 0, 0, 0) }, pita: { value: new THREE.Vector4(-1, 0, 0, 0) }, fotoG: { value: new THREE.Vector4(0, 0, 1, 0) }, fokus: { value: FOTO.map((f) => f[1]) }, susut: { value: new THREE.Vector4(0, 0, 1, 1) }, potong: { value: new THREE.Vector4(0, 1, -9, 0) }, alih: { value: new THREE.Vector4() }, pudarT: { value: 0 }, pucat: { value: 0 } };   // tulis: geseran, nyala, tertanam, tengah huruf
  const layar = new THREE.Mesh(new THREE.PlaneGeometry(2, 2), new THREE.ShaderMaterial({ uniforms: uF, depthTest: false, depthWrite: false,
    vertexShader: 'varying vec2 vU; void main(){ vU=uv; gl_Position=vec4(position.xy,0.,1.); }',
    fragmentShader: `precision highp sampler3D; varying vec2 vU; uniform sampler2D mA, mB, tn; uniform sampler3D agx; uniform mat4 sinar; uniform vec3 mata, pusat; uniform vec2 lampu, kursor; uniform float t, bukaan, padam, aspek, awal, garis; uniform vec2 tepi; uniform vec4 nyala, cincin, bingkai, noktah, kotakT, tulis; uniform sampler2D teks, pendar; precision highp sampler2DArray; uniform sampler2DArray foto; uniform vec4 pita, fotoG, susut, potong; uniform vec4 alih; uniform float fokus[7], lensa, resolusiY, pudarT, pucat; uniform sampler2D tj; uniform vec4 jend;
      vec3 film(vec3 c);
      vec3 ambil(float i, vec2 q, float lod){ return textureLod(foto,vec3(q.x,1.-q.y,i),lod).rgb; }
      // foto besar bergeser di dalam bingkai; deretan kecil di kiri dan kanan menyambung dengannya. Mengembalikan warna dan 1 bila ada foto
      ${LENGKUNG}
      vec4 bidik(vec2 n, vec2 f, float P, float at){ float q=n.x*.5+.5+P, i=floor(q), l=fract(q)+.30*(i-P); if(i<0.||i>6.) return vec4(0.);
        if(i>5.5&&jend.z>.5){ vec2 c=vec2((n.x*.5+.7*(P-6.))*2.*f.x,n.y*f.y); return vec4(texture2D(tj,c/vec2(jend.x,1.)+.5).rgb,1.); }
        float af=f.x/f.y; vec2 z=vec2(min(1.,af/at),min(1.,at/af)), uv=vec2(clamp(fokus[int(i)],z.x*.5,1.-z.x*.5)+(l-.5)*z.x,.5+n.y*.5*z.y); uv=(uv-.5)/fotoG.z+.5+fotoG.xy;
        vec3 w=ambil(i>5.5?7.:i,uv,pita.z); if(i<.5) w=mix(ambil(6.,uv,pita.z),w,fotoG.w); return vec4(w,1.); }
      vec4 pajang(vec2 pc, vec2 f){ float P=pita.x, at=${(FL / FT).toFixed(5)}; vec4 w=vec4(0.);
        if(abs(pc.x)<f.x&&abs(pc.y)<f.y){ vec2 n=pc/f; float K=lensa;
          if(K<.001) w=bidik(n,f,P,at); else { vec2 nl=lengkung(n,K); vec4 h=bidik(nl,f,P,at), a=bidik(lengkung(n,K*1.020),f,P,at), b=bidik(lengkung(n,K*.980),f,P,at); w=vec4(a.r,h.g,b.b,h.a);      // tepi kaca memecah warna sedikit
          float tepiK=smoothstep(.72,1.,max(abs(n.x),abs(n.y))), kilau=pow(max(0.,dot(normalize(vec3(n*.9,1.)),normalize(vec3(-.46,.52,1.)))),70.);
          w.rgb=w.rgb*(1.-.34*K*tepiK*tepiK)+vec3(1.,.95,.86)*.085*K*kilau;
          float qs=nl.x*.5+.5+P, ds=.9/(f.x*resolusiY), sela=abs(qs-floor(qs+.5)); w.rgb*=smoothstep(.0,1.,sela/ds*.5); w*=h.a; } }
        else if(aspek>=.9&&pita.y>0.&&abs(pc.y)<.14&&abs(pc.x)>bingkai.x){ const float T=.28, L=T*.7879, S=.016, J=L+S; float kanan=step(0.,pc.x);
          float x0=mix(pc.x+bingkai.x+S+L,pc.x-bingkai.x-S-(1.-pita.y)*aspek,kanan), q=x0/J+P+kanan*2.-1., i=floor(q), l=fract(q)*J/L;
          if(l<=1.&&i>=kanan&&i<=6.){ vec2 kj=(pc-kursor*vec2(aspek,1.)*.5); w=vec4(ambil(i>5.5?7.:i,vec2(l,pc.y/T+.5),pita.w)*(.46+.42*exp(-dot(kj,kj)*22.)),1.); } }
        return w; }
      ${DERAU} ${RIMBUN}
      vec3 film(vec3 c){ return texture(agx,clamp(log2(1.+256.*max(c,0.))/12.,0.,1.)*32./33.+.5/33.).rgb; }
      float garisP(float d, float px){ return 1.-smoothstep(max(px*.7,.0008)-px*.6,max(px*.7,.0008)+px*.6,abs(d)); }
      float putus(float s, float n){ float f=abs(fract(s*n)-.5), w=fwidth(s*n); return 1.-smoothstep(.27-w,.27+w,f); }
      void main(){ vec4 s=sinar*vec4(vU*2.-1.,1.,1.); vec3 d=normalize(s.xyz/s.w-mata); vec3 p=mata-d*(mata.z/d.z); float j=length(p.xy-pusat.xy);
        vec3 a=texture2D(mA,vU).rgb, b=texture2D(mB,vU).rgb; vec2 l=p.xy-lampu; float dekat=exp(-dot(l,l)*.55);
        vec3 meja=a*(1.+dekat*vec3(1.1,.72,.40))+b*rimbun(p)*(.90+.22*dekat);
        // latar cokelat dengan bara dari kiri bawah, mengikuti kursor
        vec2 q=(vU-nyala.xy-kursor*vec2(.04,.03))*vec2(aspek*.62,1.); float r_=length(q)/nyala.w;
        vec3 ruang=mix(mix(vec3(.034,.0175,.0098),vec3(.150,.055,.018),nyala.z),mix(vec3(.034,.0175,.0098),vec3(.0125,.0092,.0068),smoothstep(.45,1.15,r_)),smoothstep(0.,.62,r_));
        vec3 dasar=vec3(.062,.034,.019)*(1.-.25*length(vU-.5));                                          // warna pembuka: cokelat rata
        ruang=mix(ruang,dasar,awal);
        float buka_=smoothstep(-.30,.30,bukaan*4.2-j+(derau(p.xy*2.4)-.5)*.35-.15);
        float gelap=smoothstep(0.,1.,clamp(padam*3.2-(1.-smoothstep(0.,2.6,j))*1.7,0.,1.));
        vec3 c=mix(ruang,mix(meja,ruang,gelap),buka_);
        vec2 ks=vec2(aspek,1.)*.5, qs=abs((vU-.5)*vec2(aspek,1.))-ks+.07*min(aspek,1.); float sisi=(.07*min(aspek,1.)-length(max(qs,0.))-min(max(qs.x,qs.y),0.))/min(aspek,1.);
        float sd=atan(vU.y-.5,(vU.x-.5)*aspek), al=.5+.5*sin(sd*2.-t*.62+1.3*sin(sd+t*.27)), be=.5+.5*sin(sd*3.+t*.41+2.1+.9*sin(sd*2.-t*.33));   // hijau mengalir mengelilingi layar, sudutnya membulat
        vec3 hj=mix(mix(vec3(.02,.24,.10),vec3(.20,.50,.06),al),vec3(.75,.42,.05),be*be*be*.55);
        float nyala_=(.35+1.15*al)*(.75+.45*be), tumbuh=smoothstep(-.35,.0,tepi.x*1.45-vU.y-.10*sin(vU.x*7.+t*.5));                       // naik dari bawah, tempat daunnya muncul
        c+=mix(vec3(1.,.26,.035)*(.5+.7*al),hj*nyala_,tepi.y)*(exp(-max(sisi,0.)*mix(24.,8.,al))*.056+exp(-max(sisi,0.)*75.)*.14)*tumbuh*min(tepi.x*2.,1.);
        // tulisan besar di belakang Tane; nyalanya merambat dari tengah ke tepi
        vec2 tq=((vU-susut.xy)/susut.z-vec2(tulis.x,0.)-kotakT.xy)/kotakT.zw; float dalam_=step(0.,tq.x)*step(tq.x,1.)*step(0.,tq.y)*step(tq.y,1.), huruf=dalam_*texture2D(teks,tq).a; vec2 pd=dalam_*texture2D(pendar,tq).rg;
        float rambat=smoothstep(0.,1.,clamp(tulis.y*1.9-abs(vU.x-.5)*1.8,0.,1.)); vec2 kj=(vU*2.-1.-kursor)*vec2(aspek,1.); float dekatK=exp(-dot(kj,kj)*4.5), terangT=rambat*(.86+.05*sin(t*.8+vU.x*5.)+.42*dekatK)*susut.w;
        c+=terangT*(vec3(1.,.62,.30)*pd.x*.34+vec3(1.,.50,.19)*pow(pd.y,1.15)*.62);
        vec4 x=texture2D(tn,vU); vec3 o; float tutupT=tulis.z*max(huruf,smoothstep(tulis.w+.02,tulis.w-.05,vU.y)); x*=1.-tutupT*step(abs((vU.x-.5)*aspek),.045); vec2 pc=(vU-.5)*vec2(aspek,1.), fb=bingkai.xy-.012; vec4 pj=pita.x>-1.?pajang(pc,fb):vec4(0.); if(potong.w>0.&&all(lessThan(abs(pc),bingkai.xy))) x*=smoothstep(-.0012,.0012,dot(pc,potong.xy)-potong.z)*(2.-potong.w);   // batang yang tertanam: di belakang huruf, hilang ke dalam cahaya
        vec4 jd=vec4(0.); if(alih.w>.5){ const float V=.2; float a0=atan((vU.y-.5)*2.*V), a1=a0-alih.x; vec2 q=vec2(.5+(vU.x-.5)*cos(a0)/cos(a1),.5+tan(a1)/V*.5); jd=texture2D(tj,vec2(clamp(q.x,.001,.999),clamp(q.y,.001,.999))); x*=1.-(1.-jd.a)*alih.y; jd.a=mix(1.,mix(smoothstep(0.,.05,q.y),smoothstep(0.,.20,q.y),smoothstep(0.,.12,alih.x)),smoothstep(0.,.01,alih.x)); }
        x*=1.-pudarT;
        if(garis>.5) o=film(x.rgb+c*(1.-x.a));
        else { vec3 w=x.rgb/max(x.a,1e-4), lt=mix(mix(film(c),vec3(1.,.933,.847),huruf),vec3(1.,.985,.94),huruf*rambat); lt=mix(lt,pj.rgb,pj.a); lt=mix(lt,jd.rgb,jd.a); huruf*=1.-pj.a; terangT*=1.-pj.a; o=mix(lt,film(w/max(1.-max(w.r,max(w.g,w.b)),.004)),x.a); }   // tepi dicampur setelah warna jadi, supaya pantulan terang di besi tidak bergerigi
        o+=terangT*vec3(1.,.70,.42)*(pd.x*.045+pd.y*.05)*x.a;                                                 // pendar ikut membasahi tepi benda di depannya
        if(pucat>.001) o=mix(o,vec3(1.03,1.,.965)*smoothstep(.02,.94,dot(o,vec3(.34,.52,.14))),pucat);
        // lingkaran dan bingkai putus-putus; titiknya berjalan bersama putaran Tane, lalu diam di sudut bingkai
        if(cincin.w>.001||bingkai.z>.001){ vec2 cp=(vU-cincin.xy)*vec2(aspek,1.); float px=fwidth(cp.y), cr=length(cp), ca=fract((atan(cp.x,cp.y)-.7854)/6.2831853+2.);
          float g_=garisP(cr-cincin.z,px)*putus(ca,108.)*step(ca,cincin.w)*.50*max(0.,bingkai.w*2.2-1.2); vec2 bk=bingkai.xy, ab=abs(cp);
          float sa=(cp.x+bk.x)/(2.*bk.x), sk=(cp.y+bk.y)/(2.*bk.y), dx=step(ab.x,bk.x+.0005), dy=step(ab.y,bk.y+.0005), z_=bingkai.z;
          g_=max(g_,.92*max(max(garisP(cp.y-bk.y,px)*dx*step(sa,z_),garisP(cp.y+bk.y,px)*dx*step(1.-sa,z_))*putus(cp.x,72.),max(garisP(cp.x-bk.x,px)*dy*step(1.-sk,z_),garisP(cp.x+bk.x,px)*dy*step(sk,z_))*putus(cp.y,72.)));
          vec2 tk=vec2(max(0.,abs(ab.x-(bk.x-.022))-.007),cp.y), tl=vec2(cp.x,max(0.,abs(ab.y-(bk.y-.022))-.007)); g_=max(g_,(1.-smoothstep(.0011-px*.5,.0011+px*.6,min(length(tk),length(tl))))*smoothstep(.6,1.,z_));
          o=mix(o,vec3(1.,.933,.847),g_*bingkai.w*(1.-x.a)*(1.-huruf)); }
        float dn=length((vU-noktah.xy)*vec2(aspek,1.)); o=mix(o,vec3(1.,.933,.847),(1.-smoothstep(noktah.z-.0012,noktah.z+.0008,dn))*step(.0001,noktah.z)); o+=exp(-dn*dn/(noktah.z*noktah.z*7.+1e-7))*.12*step(.0001,noktah.z);
        o+=(acak(gl_FragCoord.xy+fract(t)*61.)-.5)*.013; gl_FragColor=vec4(o,1.); }` }));
  layar.frustumCulled = false; const adeganAkhir = new THREE.Scene(); adeganAkhir.add(layar); const kameraAkhir = new THREE.Camera();

  // ---------- senggolan: kursor menggeser benda sedikit, lalu benda kembali perlahan. Tanpa pegas, jadi tidak pernah berayun bolak-balik
  const ayunan = Object.fromEntries(Object.keys(LENTUR).map((n) => [n, { a: 0, x: 0, y: 0, ta: 0, tx: 0, ty: 0 }]));
  const layarAwal = petakGambar.clone().multiply(keKamera), titikLalu = new V3(), titik = new V3(), arahK = new V3(), uji = new V3(); let adaLalu = false;
  const batas = (x, b) => b * Math.tanh(x / b);
  function topengi(nama, gbr) {                                     // bagian padat benda (tanpa bayangannya) untuk uji sentuh, dan titik porosnya
    const L = 72, k2 = new OffscreenCanvas(L, L).getContext('2d', { willReadFrequently: true }); k2.drawImage(gbr, 0, 0, L, L); const d = k2.getImageData(0, 0, L, L).data, t = new Uint8Array(L * L); let sx = 0, sy = 0, n = 0;
    for (let i = 0; i < L * L; i++) if (d[i * 4 + 3] > 225) { t[i] = 1; sx += i % L; sy += (i / L) | 0; n++; }
    const o = benda[nama].userData, [a0, b0, a1, b1] = o.petak; o.topeng = t; if (n) o.poros = diMeja(a0 + (sx / n + .5) / L * (a1 - a0), b0 + (sy / n + .5) / L * (b1 - b0), o.h);
  }
  function kena(nama, p) {
    const o = benda[nama], u_ = o.userData; if (!u_.topeng || !o.visible) return false;
    const dx = p.x - o.userData.pusat.x, dy = p.y - o.userData.pusat.y, c = Math.cos(-o.rotation.z), d = Math.sin(-o.rotation.z);   // kembalikan ke letak asal di gambar
    uji.set(u_.poros.x + dx * c - dy * d, u_.poros.y + dx * d + dy * c, u_.h).applyMatrix4(layarAwal); const [a0, b0, a1, b1] = u_.petak, a = Math.floor((uji.x - a0) / (a1 - a0) * 72), b = Math.floor((uji.y - b0) / (b1 - b0) * 72);
    return a >= 0 && b >= 0 && a < 72 && b < 72 && u_.topeng[b * 72 + a] === 1;
  }
  function ayunkan(dt, meja) {
    const ada = (k.sentuh || k.ketuk) && meja > .5 && !k.diam;
    if (ada) {
      arahK.set(k.jari.x, -k.jari.y, .5).unproject(kamera); const mata = uji.setFromMatrixPosition(kamera.matrixWorld); arahK.sub(mata); titik.copy(mata).addScaledVector(arahK, (.06 - mata.z) / arahK.z);
      const jarak = adaLalu ? Math.min(1, .22 / Math.max(1e-5, titik.distanceTo(titikLalu))) : 0, dx = (titik.x - titikLalu.x) * jarak, dy = (titik.y - titikLalu.y) * jarak;
      if (dx || dy || k.ketuk) {
        for (const n of Object.keys(LENTUR)) if (kena(n, titik)) {
          const s = ayunan[n], [dorong] = LENTUR[n], q = benda[n].userData.pusat, rx = titik.x - q.x, ry = titik.y - q.y, r2 = rx * rx + ry * ry + .05;
          s.ta += (rx * dy - ry * dx) / r2 * dorong * .09; s.tx += dx * dorong * .16; s.ty += dy * dorong * .16;
          if (k.ketuk) { s.ta += (rx > 0 ? -1 : 1) * dorong * .025; const h = Math.hypot(rx, ry) || 1; s.tx -= rx / h * dorong * .024; s.ty -= ry / h * dorong * .024; }
        }
      }
      titikLalu.copy(titik);
    }
    adaLalu = ada; k.ketuk = false;
    const ikut = 1 - Math.exp(-dt * 11), pulang = Math.exp(-dt / 1.1);
    for (const s of Object.values(ayunan)) for (const [x, u_] of [['a', 'ta'], ['x', 'tx'], ['y', 'ty']]) { s[u_] *= pulang; s[x] += (s[u_] - s[x]) * ikut; }
  }

  // ---------- keadaan
  const k = { angkat: 0, putaran: 0, miring: 0, lampu: 0, terang: 0, pergi: 0, alur: 0, lepas: 0, dekat: 0, garisL: 0, garisB: 0, terangB: 1, besarB: 0, bungkus: false, robek: 0, lempar: 0, tumpah: 0, tumbuh: 0, mulut: 0, turunK: 0, cabut: 0, tempel: 0, susut: 0, deret: 0, fotoP: -1, lensa: 0, lebar: 0, cerita: 0, meja: { zoom: 1, gx: 0, gy: 0, belah: 0, air: .3, panas: [0, 0], kaca: 0, suhu: 27, ph: 5, gelap: 0, segar: 1 }, kecilPx: 24, geserT: 2, nyalaT: 0, L: { aktif: false, titik: Array.from({ length: 7 }, () => [0, 0]) }, lambung: 0, jungkir: 0, tancap: 0, titikT: 0, tepi: 0, segar: 1, muat: 0, hidup: 0, isian: 0, bukaan: 0, masuk: 0, kursor: new V2(), tarik: new V2(), jari: new V2(), sentuh: false, ketuk: false, diam: false };
  const lihat = new V2(), tarik = new V2(), e = new THREE.Euler(), m = new M4(), posisi = new V3(), qA = new Q(), qB = new Q(), sk = new V3(), q1 = new Q(), depan = new Q().setFromEuler(new THREE.Euler(-Math.PI / 2, 0, 0));
  const pusatT = new M4().makeTranslation(0, 0, .55); keKamera.clone().multiply(dev).decompose(posisi, q1, sk); const UK = sk.x;
  g.computeBoundingSphere();
  let putri = null, sobek = null, jendela = null, lepas = null, akhir = null, kartu = null, tekuk = false; const jariA = new V2(); const letakJari = new V2(); const mK = new M4(), geserK = new M4(), titikK = new V3();
  const petak0 = uT.petak.value.clone(), proyeksi = new M4(), pandangL = new M4(), qR = new Q(), qS = new Q(), qT = new Q(), vA = new V3(), vB = new V3(), vC = new V3();
  let halusTane = 1, lalu = 0, mutu = Math.min(devicePixelRatio || 1, hemat ? 1.25 : 2), besar = 1;
  function ukur() {
    const w = kanvas.clientWidth, h = kanvas.clientHeight; r.setPixelRatio(mutu); r.setSize(w, h, false); Tm.setSize(Math.round(w * mutu), Math.round(h * mutu)); Tp?.setSize(Tm.width, Tm.height); const rapat = hemat ? mutu : Math.max(mutu, Math.min(2, mutu * 2 * halusTane)); Tt.setSize(Math.round(w * rapat), Math.round(h * rapat)); Tj.setSize(Tt.width, Tt.height); jendela?.ukur(Tt.width, Tt.height); Tk.setSize(Math.max(8, Math.round(w / 7)), Math.max(8, Math.round(h / 7)));
    const a = w / h; kamera.aspect = a; uF.aspek.value = a; besar = jepit(1.95 / a, .72, 1) * (a < .8 ? 1.14 : 1);       // layar lebar: dekat; layar tegak: sedikit mundur
    if (sobek) tataTeks(); if (lepas) lepas.tata(w, h, mutu);
    kamera.fov = 2 * Math.atan(info.tv / 2 / info.jarak * besar) * 180 / Math.PI; kamera.updateProjectionMatrix(); kameraT.projectionMatrix.copy(kamera.projectionMatrix); kameraT.projectionMatrixInverse.copy(kamera.projectionMatrixInverse); proyeksi.copy(kamera.projectionMatrix); tekuk = false;
  }
  function tataTeks() { const T = sobek.teks; sobek.tata(kanvas.clientWidth, kanvas.clientHeight, Math.min(2, mutu)); uF.teks.value = T.gambar; uF.pendar.value = T.pendar; uF.kotakT.value.copy(T.kotak); uF.tulis.value.w = T.atas - T.em * .30; k.atasT = T.kiri; }
  // ---------- adegan foto: tulisan mengecil ke tepi, foto masuk ke bingkai, dan Tane tercabut lalu menancap di sanggul foto pertama
  const P0 = new V3(), P1 = new V3(), P2 = new V3(), P3 = new V3(), geserF = new V2();
  function pajangkan(t, h, a, U, fx, fy, dt) {
    const T = sobek.teks, w = kanvas.clientWidth, H = kanvas.clientHeight, tegak = a < .9, q = k.susut, V = sobek.u;
    const s = 1 + ((tegak ? Math.min(.42, .048 / T.em) : k.kecilPx * 1.25 / (T.em * H)) - 1) * q, tepi = jepit(w * .032, 20, 64) / w, yc = T.atas - T.em * (tegak ? .75 : .30);
    const ox = (tegak ? .5 : tepi) * (1 - s), oy = (yc + ((tegak ? .072 : .715) - yc) * q) - s * yc; uF.susut.value.set(ox, oy, s, 1 - .62 * q); V.susutV.value.set(2 * ox + s - 1, 2 * oy + s - 1, s);
    k.teksKecil = [(1 - .715) * H - k.kecilPx * .62, k.kecilPx];
    geserF.lerp(lihat, 1 - Math.exp(-dt * 3)); const Z = 1.045 + (k.diam ? 0 : .010 * Math.sin(t * .32)), gx = geserF.x * .010, gy = -geserF.y * .010;
    uF.pita.value.set(uF.foto.value ? k.fotoP : -1, k.deret, Math.max(0, Math.log2(FT * Math.max(1, fy / fx * FL / FT) / (2 * fy * H * mutu))), Math.max(0, Math.log2(FT / (.28 * H * mutu)))); uF.fotoG.value.set(gx, gy, Z, Math.min(1, k.tempel * 2));
    const px = Tt.width / a, tx = Tt.width / 2, ty = Tt.height / 2; uF.lensa.value = k.lensa; uF.resolusiY.value = H * mutu; V.lensaF.value.set(k.lensa, k.fotoP); V.kotakF.value.set(tx - fx * px, ty - fy * px, k.fotoP > -1 && uF.foto.value ? tx + fx * px : -1, ty + fy * px);
    tane.visible = k.tempel < 1; uF.potong.value.w = 0; if (k.cabut <= 0 || !uF.foto.value) return;
    // letak Tane di foto, dihitung balik lewat potongan dan perbesaran yang sama dengan di shader
    const at = FL / FT, af = fx / fy, zx = Math.min(1, af / at), zy = Math.min(1, at / af), pusat = jepit(FOTO[0][1], zx / 2, 1 - zx / 2);
    const di = (u_, v_) => [(((u_ - .5 - gx) * Z + .5 - pusat) / zx) * 2 * fx, (((.5 - v_ - gy) * Z) / zy) * 2 * fy];
    const [X, Y] = di(KONDE.x, KONDE.y), [mx, my] = di(KONDE.masukX, KONDE.masukY), S = KONDE.satuan * Z / zy * 2 * fy * 2 * h, m_ = KONDE.miring, nx = Math.sin(m_), ny = Math.cos(m_), c = k.cabut, o = 1 - c;
    P0.copy(posisi); P1.set(posisi.x, posisi.y + (tegak ? .22 - .9 * Math.max(0, a - .5) : .62) * h, posisi.z); P3.set(X * 2 * h, Y * 2 * h, posisi.z); P2.set(P3.x + nx * S * (tegak ? 1.3 : 2.2), P3.y + ny * S * (tegak ? (a > .6 ? .7 : 1.3) : 2.2), posisi.z);
    posisi.set(0, 0, 0).addScaledVector(P0, o * o * o).addScaledVector(P1, 3 * o * o * c).addScaledVector(P2, 3 * o * c * c).addScaledVector(P3, c * c * c);
    qA.slerp(qB.setFromEuler(e.set(0, 0, -m_)).multiply(depan), antara(c, .08, .74)); sk.setScalar(sk.x + (S - sk.x) * antara(c, .10, .80));
    if (c > .55) uF.potong.value.set(nx, ny, mx * nx + my * ny, 1 + Math.max(0, k.tempel * 2 - 1));      // di bawah garis ini batangnya sudah masuk ke dalam rambut
  }
  // ---------- adegan lepas. lirik: kamera miring dan bergeser; tuntun: letak Tane; susulkan: urutan menggambar
  function luruskan() { for (const c of [kamera, kameraT]) { c.projectionMatrix.copy(proyeksi); c.projectionMatrixInverse.copy(proyeksi).invert(); } tekuk = false; }
  function lirik(X) {
    const a = kamera.aspect; for (const c of [kamera, kameraT]) { const e_ = c.projectionMatrix.copy(proyeksi).elements; e_[8] = -2 * X.geserX / a; e_[9] = -2 * X.geserY; c.projectionMatrixInverse.copy(c.projectionMatrix).invert(); } tekuk = true;
    return pandangL.makeTranslation(JANGKAR.x, JANGKAR.y, JANGKAR.z).multiply(mK.makeRotationX(-X.condong)).multiply(geserK.makeTranslation(-JANGKAR.x, -JANGKAR.y, -JANGKAR.z)).multiply(keKamera);
  }
  function tuntun(X, t, dt) {
    const E = proyeksi.elements, a = kamera.aspect; uT.pijar.value = 0;
    if (X.terbang < 1) {                                             // keluar dari balik kelopak, melayang turun sambil rebah ke meja pembuka
      const c = X.terbang, q = antara(c, 0, 1), o = 1 - q; vA.copy(posisi); posisi.x += (0 - vA.x) * o; posisi.y += (.03 - vA.y) * o + .10 * Math.sin(Math.PI * q); posisi.z += 1.25 * o * o; qS.setFromEuler(e.set(-.95 * o, .42 * o, .34 * o)); qA.premultiply(qS); sk.multiplyScalar(1 + .10 * o);
    }
    if (X.makro > 0 || X.urai > 0) {                                 // mendekat ke badannya, lalu mundur sambil terurai
      const H = 2 * -posisi.z / E[5], tegak = a < .9, I = lepas.info, G = lepas.u.geserB.value, mk = X.makro, ur = X.urai, lebarU = 6.95;
      for (let b = 0; b < 7; b++) G[b] = X.GESER[b] * ur;
      const S0 = sk.x, luas = tegak ? Math.min(.60 / lebarU, .30 * a) : Math.min(.91 * a / lebarU, .34); let S = S0 + (H * luas - S0) * X.mundur;   // satu satuan Tane dalam tinggi layar saat semua terlihat
      const f = X.fokus, i0 = Math.floor(f), i1 = Math.min(6, i0 + 1), fr = f - i0, campur = (x, y, q) => x + (y - x) * q, zb = (b) => I.pusat[b][2] + G[b] + (b === 6 ? .52 : 0), rb = (b) => tegak ? Math.min(.62 * a, [.44, .38, .44, .40, .50, .46, .36][b]) : [.56, .50, .66, .62, .78, .62, .50][b];
      const zF = campur(zb(i0), zb(i1), fr), sF = H * campur(rb(i0), rb(i1), fr); S = campur(S, sF, X.dekat); S = campur(S, H * (tegak ? 1.9 * a + .55 : 2.35), mk);
      const zA = campur(campur(-.55, (X.GESER[0] + .70 + X.GESER[6] - 2.395) / 2, X.mundur), zF, X.dekat);
      // arah: mendatar di laptop (panel di kiri), tegak di HP; selalu sedikit serong supaya permukaannya terbaca
      qT.setFromEuler(e.set(-Math.PI / 2, 0, 0)); qS.setFromEuler(e.set(0, 0, X.putarS)); qT.multiply(qS); qS.setFromEuler(e.set(0, 0, tegak ? -.10 : campur(Math.PI / 2 - .20, Math.PI / 2 - .06, X.dekat))); qT.premultiply(qS); qS.setFromEuler(e.set(tegak ? .34 : .26, tegak ? .50 : campur(.50, .34, X.dekat), 0)); qT.premultiply(qS); qA.slerp(qT, X.mundur);
      sk.setScalar(S); vA.set(mk * -.16, -.40 * mk, zA + .55 - (zA + .55 - .86) * mk).multiplyScalar(S).applyQuaternion(qA); posisi.set(0, 0, posisi.z).sub(vA); vB.set(X.pusatX * H, X.pusatY * H, 0).multiplyScalar(Math.max(X.dekat, 0)); posisi.add(vB); if (tegak) posisi.y += .080 * H * X.mundur * (1 - X.dekat); else posisi.x += .115 * H * X.mundur * (1 - X.dekat); posisi.y += Math.sin(t * .6) * .006 * ur;
      // cahaya tiap bagian: yang dibicarakan terang, sisanya meredup
      for (let b = 0; b < 7; b++) { const w = Math.max(0, 1 - Math.abs(f - b)), d = 1 - X.dekat * (1 - (w * w * (3 - 2 * w))) * (tegak ? .95 : .80); const B = lepas.u.terangB.value; B[b] += ((X.sorot >= 0 && X.dekat < .5 ? (X.sorot === b ? 1.15 : .32) : d) - B[b]) * (k.diam ? 1 : 1 - Math.exp(-dt * 9)); lepas.u.majuB.value[b] = X.dekat * w * .10; lepas.u.putarB.value[b] = b === 0 ? 1.02 * w * X.dekat * (tegak ? .8 : 1) + .34 * ur : 0; }
    }
  }
  // sketsa di dalam air: didorong kursor; tanpa kursor (HP) ada aliran kecil yang berjalan sendiri
  const jariC = new V2(9, 9), lajuC = new V2(), lamaC = new V2(); let adaC = false;
  function mainkan(t, dt, pilihan) {
    const a = kamera.aspect, sendiri = !(k.sentuh && !k.diam); if (sendiri) jariC.set(Math.sin(t * .43 + .6) * .30 * a + pilihan.gx, Math.sin(t * .61) * .24 + pilihan.gy); else jariC.set(k.jari.x * a / 2, -k.jari.y / 2);
    if (!adaC || sendiri !== k.sendiriC) lamaC.copy(jariC); adaC = true; k.sendiriC = sendiri; lajuC.copy(jariC).sub(lamaC).multiplyScalar(1 / Math.max(dt, .008)); if (lajuC.length() > 3) lajuC.setLength(3); lamaC.copy(jariC);
    if (!k.diam) lepas.cair.langkah(dt, a, jariC.x / a + .5, jariC.y + .5, sendiri ? .75 : 1);
    lepas.cair.sketsa(k.diam ? 0 : t, dt, a, Tm.width, Tm.height, { ...pilihan, tetap: k.diam, jari: k.diam ? null : jariC, laju: lajuC });
  }
  function susulkan(X, t, dt) {
    const a = kamera.aspect, H = kanvas.clientHeight * mutu, U = lepas.uL, UH = lepas.uH, V = lepas.u, terurai = X.urai > 0;
    const punggung = X.balik > 1.57; uT.petak.value.copy(petak0); if (punggung) uT.petak.value.multiply(geserK.makeRotationZ(Math.PI));
    uF.pita.value.x = -1; uF.potong.value.w = uF.lensa.value = uF.jend.value.z = 0; uT.cap.value = X.cap; uT.capT.value = lepas.huruf.gambar; uT.makro.value = X.makro; tane.visible = !terurai; lepas.mesh.visible = terurai;
    uT.tAmb.value = punggung ? lepas.balik[0] : lepas.muka[0]; uT.tSun.value = punggung ? lepas.balik[1] : lepas.muka[1]; const Lh = lepas.huruf; uT.capK.value.set(0, .10 + .52 / Lh.lebar * Lh.geserY, .52, .52 * Lh.tinggi / Lh.lebar);
    if (terurai) { lepas.mesh.matrix.copy(tane.matrix); lepas.mesh.matrixWorld.copy(tane.matrix); lepas.bahan.envMapRotation.copy(mT.envMapRotation); lepas.bahan.envMapIntensity = mT.envMapIntensity * 1.12; }
    const adaBunga = X.tabir < 1 && jendela, B = adaBunga && jendela.bunga.u, kam = adaBunga && { aspek: a, zoom: Math.max(1, a / 1.7778) * X.kamB[0], gx: X.kamB[1], gy: X.kamB[2] };
    if (adaBunga) { B.tabur.value = X.tabur; B.buka.value = X.bukaB; B.angkat.value = X.angkatB; }
    if (adaBunga && X.tabur < 1) {                                   // Tane tercabut, kamera masuk ke bunga, kelopaknya lepas sampai menutup layar
      const q = k.meja, M = jendela.u; M.gelap.value.set(1, 0, +(a >= .9), 1); M.belah.value = 0; M.panas.value.set(1, 1); M.kaca.value.x = 0; M.ph.value.set(q.ph, q.ph); jendela.segar.value = 1;
      jendela.gambarkan(null, kam, k.diam ? 0 : t, k.diam ? 1 : dt, k.sentuh && !k.diam && X.tabur <= 0 ? letakJari.set(k.jari.x, -k.jari.y) : null, H); return;
    }
    if (X.kaca > .0005 && X.redup < .999) { const b = u.buram.value; u.buram.value = b + 1.5; r.setRenderTarget(Tk); r.setClearColor(0, 0); r.clear(); r.render(adeganMeja, kamera); u.buram.value = b; }
    if (terurai) for (let b = 0; b < 7; b++) { vA.set(0, 0, 0).copy(V.pusatB.value[b]); vA.z += V.geserB.value[b]; vA.applyMatrix4(lepas.mesh.matrix).applyMatrix4(kameraT.projectionMatrix); X.titik[b][0] = (vA.x * .5 + .5); X.titik[b][1] = (.5 - vA.y * .5); }
    r.setRenderTarget(Tt); r.setClearColor(0, 0); r.clear(); r.render(adeganTane, kameraT); r.setRenderTarget(null); r.render(adeganAkhir, kameraAkhir); if (adaBunga) jendela.taburkan(kam, k.diam ? 0 : t);
    // lingkaran, sketsa, dan huruf
    if (X.sketsa < .001) adaC = false; if (X.kaca < .0005 && X.garis < .001 && X.sketsa < .001 && X.hurufA < .001) return;
    U.aspek.value = a; U.kaca.value = X.kaca; U.tegak.value = +(a < .9); U.padam.value = X.redup; U.ruang.value = X.sketsa;
    const OZ = .07;
    // garis badan Tane di layar: titik tengah, kemiringan, dan setengah ukurannya
    const S = (v) => v.applyMatrix4(tane.matrix).applyMatrix4(kameraT.projectionMatrix); S(vA.set(0, -.2, OZ)); S(vB.set(0, -.2, OZ + .5)); S(vC.set(.5, -.2, OZ)); const cx = vA.x * a / 2, cy = vA.y / 2, ux = (vB.x - vA.x) * a, uy = (vB.y - vA.y), rx = (vC.x - vA.x) * a, ry = vC.y - vA.y, th = Math.atan2(-ux, uy);
    const bl = X.bulat, w1 = Math.hypot(rx, ry) * .5 * 1.06, h1 = Math.hypot(ux, uy) * .72 * 1.055, R = X.besarL, c = (x, y, q) => x + (y - x) * q;
    // selalu dikoreksi: sebentar agak persegi, sebentar bulat sempurna, sampai akhirnya jadi huruf
    const n = t / 1.7, f_ = n - Math.floor(n), koreksi = k.diam ? 0 : (([.0, 1, .25, .8, .1, .6][Math.floor(n) % 6]) + (([.0, 1, .25, .8, .1, .6][(Math.floor(n) + 1) % 6]) - ([.0, 1, .25, .8, .1, .6][Math.floor(n) % 6])) * antara(f_, .1, .62)) * bl * (1 - X.tenangL);
    lepas.garisi({ C: [c(cx, X.pusatL[0], bl), c(cy, X.pusatL[1], bl), c(w1, R, bl), c(h1, R, bl)], dl: [c(.80, .78 + .03 * koreksi, bl), c(.86, .78 + .03 * koreksi, bl)], m: c(4.6, 2 + 1.7 * koreksi, bl), th: th * (1 - bl), P: X.pisah, garis: X.garis, gagang: X.gagang * X.garis, pandu: X.pandu * X.garis, lingkar: X.garis > .001 ? X.lingkar : 0, H, batas: X.kaca > .0005 ? (a < .9 ? [-9, X.kaca - .5] : [(X.kaca - .5) * a, -9]) : [-9, -9] });
    if (X.sketsa > .001) mainkan(t, dt, { gx: X.kaca / 2 * (a < .9 ? 0 : a), gy: a < .9 ? X.kaca / 2 : 0 });
    // huruf besar mengecil sampai tepat menjadi cetakan di punggung Tane
    const s = X.cetak, d = .52 / Lh.lebar; S(vA.set(0, .385, .10)); S(vB.set(-.1, .385, .10)); const kx = (vB.x - vA.x) * a / 2, ky = (vB.y - vA.y) / 2, sk2 = Math.hypot(kx, ky) / .1 * d, th2 = Math.atan2(ky, kx), sz = Math.exp(Math.log(sk2) * s), pt = antara(s, 0, 1), an = th2 * pt, px = vA.x * a / 2 * pt, py = vA.y / 2 * pt, co = Math.cos(an) / sz, si = Math.sin(an) / sz;
    UH.hurufM.value.set(co / Lh.lebar, si / Lh.lebar, .5 - (co * px + si * py) / Lh.lebar, -si / Lh.tinggi, co / Lh.tinggi, .5 + (-Lh.geserY + (si * px - co * py)) / Lh.tinggi, 0, 0, 1);
    const g_ = antara(s, .55, .95); UH.hurufW.value.set(c(1, .135, g_), c(.933, .125, g_), c(.847, .085, g_), X.hurufA * c(1, .88 / Math.max(.01, X.hurufP), g_)); lepas.gambarkan();
  }
  function gambarkan(waktu) {
    const dt = Math.min(.05, (waktu - lalu) / 1000 || .016); lalu = waktu; const t = k.diam ? 0 : waktu / 1000; u.t.value = t;
    if (k.diam) lihat.set(0, 0); else lihat.lerp(k.kursor, 1 - Math.exp(-dt * 4)); tarik.lerp(k.tarik, 1 - Math.exp(-dt * 7));

    const X = lepas && k.L.aktif ? k.L : null, pandang = X ? lirik(X) : keKamera; if (!X && tekuk) luruskan(); kamera.matrixAutoUpdate = false; kamera.matrixWorldInverse.copy(pandang); kamera.matrixWorld.copy(pandang).invert(); kamera.matrix.copy(kamera.matrixWorld); kamera.matrixWorldAutoUpdate = false;
    if (putri && k.alur > 0 && k.lepas < 1) {
      putri.perbarui(dt, k, kamera.aspect);    // ayunkan menghabiskan ketukan setelah ini
      let tertutup = 0;
      for (let i = 0; i < putri.lipat.length; i++) tertutup += putri.lipat[i];
      k.segar += (1 - tertutup / putri.lipat.length - k.segar) * (1 - Math.exp(-dt / .6));
    }
    ayunkan(dt, 1 - k.angkat); const hembus = .7 + .3 * Math.sin(t * .17);        // angin sore: pelan, berjalan sendiri, tidak mengikuti kursor
    u.goyang.value.set((.026 * Math.sin(t * .42) + .008 * Math.sin(t * .90 + 1)) * hembus, (.032 * Math.sin(t * .48 + 2) + .010 * Math.sin(t * 1.02)) * hembus, 0, 0); u.buram.value = (1 - k.bukaan) * 3.2;
    const naik = k.angkat, naikT = X ? X.naik : naik; benda.luas.visible = !!X && (X.condong > .002 || X.geserX > 0 || X.geserY > 0); if (X) u.buram.value = X.buram;
    for (const n of Object.keys(MASUK)) {
      const [[ax, ay], jauh, putar, tunda, , gx = 0, gy = 0] = kamera.aspect < .8 && TEGAK[n] ? [...MASUK[n].slice(0, 5), ...TEGAK[n]] : MASUK[n], o = benda[n], x = lembut((k.masuk - tunda) / .66), sisa = 1 - x, L = Math.hypot(ax, ay), keluar = antara(naik, 0, 1) * .55;
      const s = ayunan[n], [, mA, mG] = LENTUR[n], U = o.userData, sudut = putar * sisa + batas(s.a, mA), c = Math.cos(sudut), d = Math.sin(sudut), px = U.c.x - U.poros.x, py = U.c.y - U.poros.y;
      U.pusat ??= new V3(); U.pusat.set(U.poros.x + gx + ax / L * (sisa * jauh + keluar) + batas(s.x, mG), U.poros.y + gy + ay / L * (sisa * jauh + keluar) + batas(s.y, mG), U.h);
      o.position.set(U.pusat.x + px * c - py * d, U.pusat.y + px * d + py * c, U.c.z); o.rotation.z = sudut; o.visible = x > .001; o.userData.un.kabur.value = sisa * 1.6;
    }
    if (!rebah.selesai) {
      const o = benda.pot, dekat = k.sentuh && Math.hypot(k.jari.x - .62, k.jari.y + .5) < .36; rebah.langkah(dt, k.masuk > .93, dekat || naik > .002, k.diam || !!X || naik > .9); o.userData.un.singkap.value.set(rebah.tumpah, rebah.utuh);
      rebah.u.geser.value.makeTranslation(o.position).multiply(mK.makeRotationZ(o.rotation.z)).multiply(geserK.makeTranslation(-o.userData.c.x, -o.userData.c.y, -o.userData.c.z)); rebah.grup.visible = o.visible && !rebah.selesai; if (rebah.selesai) o.userData.un.singkap.value.set(1, 1);
    }
    const by = benda.bayang; by.position.set(by.userData.c.x + naikT * 1.5, by.userData.c.y - naikT * .85, 0); by.scale.setScalar(1 + naikT * .35); by.userData.un.tampak.value = (1 - antara(naikT, .02, .75)) * k.isian; by.userData.un.kabur.value = naikT * 5; benda.alas.position.copy(benda.alas.userData.c);
    // Tane
    const bebas = antara(naikT, .1, 1); e.set(.16 * k.miring, 0, .44 * k.miring); qA.setFromEuler(e); e.set(0, k.putaran, 0); qA.multiply(qB.setFromEuler(e)).multiply(depan); qR.copy(q1); if (X) { mK.copy(pandang).multiply(dev).decompose(vA, qR, vB); qR.multiply(qS.setFromEuler(e.set(0, 0, X.balik))); } qA.copy(qR.slerp(qA, antara(naikT, 0, 1)));
    e.set(tarik.y + lihat.y * .08, tarik.x + lihat.x * .16 + Math.sin(t * .45) * .018, 0); qB.setFromEuler(e); qB.slerp(new Q(), 1 - bebas); qA.premultiply(qB);
    posisi.copy(JANGKAR); posisi.z += naikT * .34 + Math.sin(naikT * Math.PI) * .25; posisi.y += bebas * Math.sin(t * .6) * .005; posisi.x -= JANGKAR.x * bebas; sk.setScalar(UK * (kamera.aspect < .8 ? 1 - .22 * bebas : 1));
    if (k.pergi > 0) {
      // Tane tetap di tengah. Ia mengecil memberi ruang, lalu melayang di atas jari-jari daun.
      const h = -posisi.z / kameraT.projectionMatrix.elements[5], tegak = kamera.aspect < .8;
      const a = kamera.aspect, U = Math.min(.160, .80 * a / 2.7), T = sobek?.teks, S = U * 2 * h, campur = (x, y, q) => x + (y - x) * q;   // U: satu satuan Tane dalam tinggi layar
      posisi.y += ((tegak ? .06 : .0) * h - posisi.y) * k.pergi; posisi.y += (.34 * U * h - posisi.y) * k.dekat; sk.setScalar(campur(sk.x * (1 - .40 * k.pergi), S, k.dekat));
      if (sobek) {
        const ada = k.bungkus && k.lempar < 1, V = sobek.u; mK.compose(posisi, qA, sk).multiply(pusatT).multiply(sobek.KE_TANE).multiply(geserK.makeTranslation(0, -k.turunK * (.5 / U + 2.45), 0));   // kantong ditarik dari bawah layar
        for (const o of sobek.lembar) { o.visible = ada; o.matrix.copy(mK); o.matrixWorld.copy(mK); o.matrixWorldAutoUpdate = false; }
        sobek.benih.visible = k.bungkus && k.tumbuh < 1; sobek.tunas.visible = k.tumbuh > 0; sobek.tanami(a, h, posisi.z, U); V.mK.value.copy(mK); V.uS.value = S; V.t.value = t;
        for (const n of ['robek', 'lempar', 'tumpah', 'tumbuh', 'mulut']) V[n].value = k[n];
        if (k.tumbuh > 0) sobek.usap(dt, k.sentuh && !k.diam && k.susut < .05 ? titikK.set(k.jari.x * h * a, -k.jari.y * h, posisi.z) : null, S);
        // terlempar ke atas sambil berjungkir sekali, lalu menancap di tulisan
        const puncak = ((tegak ? .76 : .83) - .5) * 2 * h, akhir = (T.atas + (.17 + .13) * U - .5) * 2 * h; posisi.y = campur(campur(posisi.y, puncak, k.lambung), akhir, k.tancap); qA.premultiply(qB.setFromEuler(e.set(0, 0, -2 * Math.PI * k.jungkir)));
        uF.tulis.value.x = k.geserT; uF.tulis.value.y = k.nyalaT; uF.tulis.value.z = k.jungkir > .45 ? 1 - antara(k.cabut, .06, .26) : 0; uT.pijar.value = k.nyalaT * (.10 + .16 * k.tancap); V.pijar.value = k.nyalaT * .55;
      }
      const lb = Math.min(.375, .455 * a), tb = Math.max(lb, 2.1 * U + .035), bx = campur(campur(lb, Math.min(.34, .455 * a), k.besarB), a / 2 + .05, k.lebar), by_ = campur(campur(tb, a < .9 ? .355 : .43, k.besarB), .55, k.lebar), rb = Math.min(lb, tb) - .034;
      uF.cincin.value.set(.5, .5, rb, k.garisL); uF.bingkai.value.set(bx, by_, k.garisB, k.terangB);
      const s0 = Math.PI / 4 + 2 * Math.PI * k.garisL, pj = antara(k.garisB, 0, 1), sela = Math.min(.036, (lb - 1.35 * U) / 2); uF.noktah.value.set(.5 + campur(Math.sin(s0) * rb, bx - sela, pj) / a, .5 + campur(Math.cos(s0) * rb, by_ - sela, pj), .0085 * k.titikT, 0);
      qA.premultiply(qB.setFromEuler(e.set(.05 * Math.sin(t * .7) * k.pergi, 0, .13 * Math.sin(Math.PI * k.pergi) + .035 * Math.sin(t * .55) * k.pergi)));
      if (sobek) pajangkan(t, h, a, U, bx - .012, by_ - .012, dt);
    }
    if (X) { tuntun(X, t, dt); if (X.jatuh) { const J = X.jatuh, H = 2 * -JANGKAR.z / proyeksi.elements[5]; posisi.set(J.x * H, J.y * H, JANGKAR.z); sk.setScalar(J.s * H); qA.setFromEuler(e.set(J.rx + lihat.y * .10, J.ry + lihat.x * .22, J.rz)).multiply(depan); } } m.compose(posisi, qA, sk).multiply(pusatT);
    tane.matrix.copy(m); tane.matrixWorld.copy(tane.matrix); tane.matrixWorldAutoUpdate = false;
    // lampu mengitari Tane dari satu sisi, lewat belakang, ke sisi lain. Tidak pernah lurus dari depan, jadi selalu ada sisi gelap. Nyala ruangan ikut berpindah
    const arahL = -1.55 - 3.25 * k.lampu - .62 * k.terang + lihat.x * .18, belakang = .5 - .5 * Math.cos(arahL); mT.envMapRotation.set(-lihat.y * .12, arahL, 0); mT.envMapIntensity = 1 + .25 * belakang * belakang;
    const te = uT.terang.value = k.terang, ke = (a, b) => a + (b - a) * te;                            // penutup: lampu sampai di depan, semua sisi terbaca
    uF.nyala.value.set(ke(.5 + .60 * Math.sin(arahL), .5), ke(.02 + .46 * belakang ** 3, .52), ke(.22 + .78 * belakang, .62), ke(.80 + .20 * Math.abs(Math.sin(arahL)), 1.15));
    uT.meja.value = 1 - antara(naikT, .06, .55); uT.isian.value = k.isian; uT.garis.value = k.isian < 1 ? 1 : 0; uT.sapu.value = k.muat; uT.led.value = 1.3 + 1.4 * Math.max(0, Math.sin(t * 1.9)) ** 8;
    const c = posisi.copy(JANGKAR).applyMatrix4(kamera.projectionMatrix); uT.tengah.value.set((c.x * .5 + .5) * Tt.width, (c.y * .5 + .5) * Tt.height); k.tengah = [(c.x * .5 + .5) * 100, (.5 - c.y * .5) * 100];
    if (sobek) { sobek.isi.visible = k.dekat > 0; if (k.dekat <= 0) uT.pijar.value = 0; for (const b of sobek.bahan) { b.envMapRotation.copy(mT.envMapRotation); b.envMapIntensity = mT.envMapIntensity; } sobek.u.lampuA.value.set(Math.sin(arahL), .45, Math.cos(arahL)); }
    if (k.pergi <= 0) { uF.cincin.value.w = uF.bingkai.value.z = uF.noktah.value.z = 0; uF.tulis.value.set(99, 0, 0, uF.tulis.value.w); }
    uF.sinar.value.copy(kamera.matrixWorld).multiply(kamera.projectionMatrixInverse); uF.mata.value.setFromMatrixPosition(kamera.matrixWorld); uF.lampu.value.set(PUSAT.x, PUSAT.y); uF.kursor.value.set(lihat.x, -lihat.y);
    uF.tepi.value.set(k.tepi, antara(k.segar, .45, 1)); uF.bukaan.value = k.bukaan; uF.padam.value = X ? X.redup : antara(naik, .05, .95); uF.pudarT.value = X ? X.pudar : 0; uF.pucat.value = X ? X.pucat : 0; uF.alih.value.w = 0; if (X) uF.nyala.value.set(.02, -.02, .55, 1.15); uF.awal.value = 1 - antara(k.bukaan, .5, 1);
    if (k.bukaan > .001 && (X ? X.redup < .999 && X.turun > 0 : naik < .999)) { { const T = rebah.selesai ? Tm : (Tp ??= sasaranPot()); r.setRenderTarget(T); r.setClearColor(0, 0); r.clear(); r.render(adeganMeja, kamera); uF.mA.value = T.textures[0]; uF.mB.value = T.textures[1]; if (rebah.selesai && Tp) { Tp.dispose(); Tp = null; rebah.buang(); } } }
    if (X) { lepas.uL.tt.value = Tt.texture; lepas.uL.tutupT.value = X.jatuh ? 1 : 0; if (!X.A?.tutup) susulkan(X, t, dt); if (akhir && X.z > 0) akhir.gambarkan(X.A, k.diam ? 3 : t, k.diam ? 1 : dt, kamera.aspect, kanvas.clientHeight * mutu, k.sentuh && !k.diam ? jariA.set(k.jari.x * kamera.aspect / 2, -k.jari.y / 2) : null); if (kartu && X.A?.kartu) kartu.gambarkan(X.A.kartu, k.diam ? 3 : t, k.diam ? 1 : dt, k.sentuh && !k.diam ? k.jari.x : 0); return; }
    if (lepas) { lepas.mesh.visible = false; uT.cap.value = uT.makro.value = 0; uT.tAmb.value = lepas.muka[0]; uT.tSun.value = lepas.muka[1]; uT.petak.value.copy(petak0); if (k.pergi <= 0) tane.visible = true; }
    const adaMeja = jendela && k.fotoP > 5, penuhM = adaMeja && k.lebar >= 1; uF.jend.value.z = +!!adaMeja;
    if (adaMeja) {                                                  // meja digambar utuh dulu; selama bingkainya kecil ia dibaca lewat kaca, setelah penuh langsung ke layar
      const a = kamera.aspect, q = k.meja, luas = penuhM ? 1 : Math.max(1, uF.bingkai.value.x * (1 + 1.4 * (6 - k.fotoP)) / (a / 2) * 1.02), M = jendela.u;
      uF.jend.value.x = a * luas; jendela.bunga.u.tabur.value = jendela.bunga.u.buka.value = jendela.bunga.u.angkat.value = 0; M.gelap.value.set(k.lebar, k.cerita * (1 - q.gelap), +(a >= .9), +penuhM); M.belah.value = q.belah; M.air.value = q.air; M.panas.value.set(...q.panas); M.kaca.value.x = q.kaca; M.suhu.value = q.suhu; jendela.segar.value = q.segar;
      const w = M.ph.value; w.x = k.diam ? q.ph : w.x + (q.ph - w.x) * (1 - Math.exp(-dt * 7)); w.y = k.diam ? q.ph : w.y + (q.ph - w.y) * (1 - Math.exp(-dt * 1.8));
      jendela.gambarkan(penuhM ? null : Tj, { aspek: a * luas, zoom: Math.max(1, a / 1.7778) * (1.16 - .16 * k.lebar) * q.zoom, gx: .008 * (1 - k.lebar) + q.gx, gy: q.gy }, k.diam ? 0 : t, k.diam ? 1 : dt, k.sentuh && !k.diam && k.lebar > .6 ? letakJari.set(k.jari.x, -k.jari.y) : null, kanvas.clientHeight * mutu);
      if (penuhM) return;
    }
    const berdaun = putri && k.alur > .15 && k.lepas < 1;
    r.setRenderTarget(Tt); r.setClearColor(0, 0); r.clear(); if (berdaun) { putri.gambar(1); r.clearDepth(); }
    r.render(adeganTane, kameraT); if (berdaun) { r.clearDepth(); putri.gambar(0); }
    r.setRenderTarget(null); r.render(adeganAkhir, kameraAkhir);
  }

  // ---------- muatan yang berat; kemajuan yang ditampilkan adalah kemajuan sungguhan
  const antre = [...['alas', 'bayang', ...Object.keys(MASUK)].flatMap((n) => ['amb', 'sun'].map((l) => [`${n}-${l}.webp`, benda[n].userData.un[l], n === 'alas' ? 4 : 1])), ['tane-amb.webp', uT.tAmb, 1], ['tane-sun.webp', uT.tSun, 1], ['gobo.webp', u.gobo, 1], ['warna.webp', null, 3], ['arah.webp', null, 3], ['sela.webp', null, 1]];
  const total = antre.reduce((a, q) => a + q[2], 0); let sudah = 0;
  const siap = Promise.all(antre.map(async ([n, tuju, b]) => { const x = await gambar(n, n === 'warna.webp'), kel = n.match(/^(\w+)-amb/)?.[1]; if (MASUK[kel]) topengi(kel, x.image); if (tuju) tuju.value = x; else if (n === 'warna.webp') mT.map = x; else if (n === 'sela.webp') mT.aoMap = x; else mT.normalMap = x; r.initTexture(x); sudah += b; k.kemajuan = sudah / total; }));
  siap.then(async () => {
    try {
      const { buatPutri } = await import('./putri.js');
      const [{ buatSobek }, p] = [await import('./sobek.js'), await buatPutri(r, aset(''))]; const [x, f] = await Promise.all([buatSobek(r, gambar, { envMap: mT.envMap }), muatFoto()]); r.initTexture(f); f.image.data = null; uF.foto.value = f; await document.fonts.load('600 100px "Schibsted Grotesk"').catch(() => {});
      for (const b of x.bahan) { r.initTexture(b.map); r.initTexture(b.normalMap); } adeganTane.add(x.isi); sobek = x; tataTeks(); r.setRenderTarget(Tt); r.compile(adeganTane, kameraT); r.render(adeganTane, kameraT); p.gambar(1); p.gambar(0); r.setRenderTarget(null); putri = p; muatMeja();   // dipanaskan dulu supaya kemunculan pertama tidak tersendat
    } catch (e) { console.warn('Putri malu gagal dimuat', e); }
  }, () => {});   // kegagalan pembuka ditangani halaman
  // meja jendela menyusul setelah semua adegan sebelumnya siap; sampai itu fotonya memakai gambar diam
  async function muatMeja() {
    try {
      const { buatJendela } = await import('./jendela.js'), j = await buatJendela(r, aset, gambar, g, info.skala, uF.agx.value, mT); j.ukur(Tt.width, Tt.height);
      j.gambarkan(Tj, { aspek: 1, zoom: 1, gx: 0, gy: 0 }, 0, 0, null, 800); r.setRenderTarget(null); jendela = j; muatLepas();
    } catch (e) { console.warn('Meja jendela gagal dimuat', e); }
  }
  // adegan terakhir menyusul paling akhir
  async function muatLepas() {
    try {
      const { buatCair } = await import('./cair.js'), { buatLepas, GESER } = await import('./lepas.js'), [x, bA, bS] = await Promise.all([buatLepas(r, aset, gambar, { agx: lut, envMap: mT.envMap, uT, tk: Tk, cair: buatCair(r) }), ...['balik-amb.webp', 'balik-sun.webp'].map((n) => gambar(n))]);
      for (const q of [bA, bS]) r.initTexture(q); x.balik = [bA, bS]; x.muka = [uT.tAmb.value, uT.tSun.value]; k.L.GESER = GESER; benda.luas.userData.un.amb.value = benda.alas.userData.un.amb.value; benda.luas.userData.un.sun.value = benda.alas.userData.un.sun.value;
      x.tata(kanvas.clientWidth, kanvas.clientHeight, mutu); adeganTane.add(x.mesh); x.mesh.visible = true; r.setRenderTarget(Tt); r.compile(adeganTane, kameraT); r.render(adeganTane, kameraT); x.mesh.visible = false; r.setRenderTarget(Tk); r.render(adeganMeja, kamera); benda.luas.visible = true; r.render(adeganMeja, kamera); benda.luas.visible = false; r.setRenderTarget(null); await x.siapkan(); lepas = x;
      const { buatAkhir } = await import('./akhir.js'), y = await buatAkhir(r, gambar, { agx: lut }); await y.siapkan(); const { buatKartu } = await import('./kartu.js'), z = await buatKartu(r, gambar); await z.siapkan(); kartu = z; akhir = y;
    } catch (e) { console.warn('Adegan penutup gagal dimuat', e); }
  }
  ukur();
  const letak = () => Object.fromEntries(Object.keys(LENTUR).map((n) => { const v = benda[n].userData.pusat.clone().project(kamera); return [n, [(v.x + 1) / 2 * innerWidth, (1 - v.y) / 2 * innerHeight]]; }));   // dipakai uji
  return { keadaan: k, ayunan, rebah, letak, gambarkan, ukur, siap, renderer: r, get putri() { return putri; }, get jendela() { return jendela; }, get lepas() { return lepas; }, get akhir() { return akhir; }, turunkan() { if (halusTane > .5) { halusTane = .5; ukur(); return true; } if (mutu <= 1) return false; mutu = Math.max(1, mutu - .25); ukur(); return true; }, get mutu() { return mutu; } };
}
