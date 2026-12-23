// Kantong benih yang membungkus Tane lalu sobek, benih yang tumpah, tunas di atas huruf, dan tulisan besar "tumbuh, dong".
// Semua gerak dihitung dari angka gulir, jadi maju-mundur selalu sama.
import * as THREE from 'three';
import { LENGKUNG } from './kaca.js';

const LEBAR = 2.7, TINGGI = 4.2, TENGAH = -.72;                       // ukuran kantong; satuannya sama dengan bentuk Tane (badan selebar 1)
const acakan = (b) => () => (b = b * 16807 % 2147483647) / 2147483647;
const jepit = (x, a = 0, b = 1) => Math.min(b, Math.max(a, x));
const PADAT = 'gl_FragColor.rgb/=1.+max(gl_FragColor.r,max(gl_FragColor.g,gl_FragColor.b));';   // dimampatkan seperti Tane, dibuka lagi di gabungan akhir

const BENTUK = /* glsl */`attribute vec4 sobekan; uniform float robek, lempar, mulut; varying float vTepi, vBuka, vMuka; varying vec2 vM;
  mat2 putar(float a){ float c=cos(a), s=sin(a); return mat2(c,s,-s,c); }
  vec3 bentuk(vec2 m){
    float xt=sobekan.x, sg=sobekan.y, f=sobekan.z, v=.5-m.y/${TINGGI.toFixed(2)};
    float o=smoothstep(0.,1.,clamp((robek*1.60-v)/.60,0.,1.)), d=sg*(m.x-xt), l=${(LEBAR / 2).toFixed(2)}-sg*xt;
    float isi=pow(max(0.,1.-pow(min(1.,abs(m.x)/${(LEBAR / 2).toFixed(2)}),2.6)),.7)*pow(max(0.,1.-pow(min(1.,abs(m.y)/${(TINGGI / 2).toFixed(2)}),7.)),.6*(m.y>0.?1.-mulut:1.));                                          // mulut terbuka: sisi atasnya belum direkat
    float z=.50*isi*(1.-.8*o), c=o*l*.80, R=mix(.70,.30,o)*(1.+.35*v), naik=0.;                 // tepi robek menggulung keluar seperti kertas
    if(d<c){ float th=(c-d)/R; naik=R*(1.-cos(th)); d=c-R*sin(th); }
    vec3 p=vec3(xt+sg*d,m.y,f*(z+naik)+.05*o*sin(m.y*2.7+sg*1.3)*(1.+lempar*2.));
    float bibir=mulut*smoothstep(.2,1.,m.y/2.1); p.x*=1.-.08*bibir; p.y-=.16*bibir*step(0.,f)*(1.-pow(abs(m.x)/1.35,2.));      // bibir depan sedikit lebih rendah, jadi lubangnya terbaca
    float a=.13*robek*robek+.50*smoothstep(.62,1.,robek); p.xy=putar(-sg*a)*(p.xy+vec2(0.,2.1))-vec2(0.,2.1);
    float q=lempar; vec3 w=vec3(sg*(.9+a*1.2),-a*.2,0.); p-=w; p.yz=putar(1.5*q)*p.yz; p.xz=putar(sg*1.1*q)*p.xz; p.xy=putar(-sg*1.35*q)*p.xy;
    return p+w+vec3(sg*8.2*pow(q,1.35),1.7*sin(q*2.3)-1.9*q*q,1.0*q);
  }`;

export async function buatSobek(renderer, gambar, { envMap }) {
  const [warna, arah] = await Promise.all([gambar('kantong.webp', true), gambar('kantong-arah.webp', false)]);
  const isi = new THREE.Group(), u = { robek: { value: 0 }, lempar: { value: 0 }, mulut: { value: 0 }, pijar: { value: 0 }, t: { value: 0 }, tumpah: { value: 0 }, tumbuh: { value: 0 }, mK: { value: new THREE.Matrix4() }, susutV: { value: new THREE.Vector3(0, 0, 1) }, kotakF: { value: new THREE.Vector4(0, 0, 0, 0) }, lensaF: { value: new THREE.Vector2(0, -1) }, uS: { value: 1 }, lampuA: { value: new THREE.Vector3(0, .4, 1) } };
  isi.matrixAutoUpdate = false;

  // ---------- kertas: depan dan belakang, masing-masing dua belahan yang tepinya sudah bergerigi
  function helai(f) {
    const NX = 30, NY = 120, a = acakan(f > 0 ? 71 : 29), p = [], n = [], uv = [], s = [], ix = [], garis = []; let x = 0, arah_ = 1;
    for (let j = 0; j <= NY; j++) { if (a() < .16) arah_ *= -1; x = x * .985 + arah_ * a() * .020; garis.push(.05 + x + (a() - .5) * .034 + .06 * Math.sin(j / NY * 5.2 + f)); }
    for (const sg of [-1, 1]) {
      const awal = p.length / 3;
      for (let j = 0; j <= NY; j++) for (let i = 0; i <= NX; i++) {
        const v = j / NY, xt = garis[j], k = (i / NX) ** 1.12, X = xt + k * (sg * LEBAR / 2 - xt); let Y = TINGGI * (.5 - v); if (i % 2 && (!j || j === NY)) Y += j ? .034 : -.034;   // ujung kantong dipotong bergerigi
        p.push(X, Y, 0); n.push(0, 0, f); uv.push(X / LEBAR + .5, .5 - Y / TINGGI); s.push(xt, sg, f, v);
        if (i < NX && j < NY) { const q = awal + j * (NX + 1) + i, r = q + 1, b = q + NX + 1, c = b + 1; sg * f > 0 ? ix.push(q, b, r, r, b, c) : ix.push(q, r, b, r, c, b); }
      }
    }
    const g = new THREE.BufferGeometry(); g.setAttribute('position', new THREE.Float32BufferAttribute(p, 3)); g.setAttribute('normal', new THREE.Float32BufferAttribute(n, 3)); g.setAttribute('uv', new THREE.Float32BufferAttribute(uv, 2)); g.setAttribute('sobekan', new THREE.Float32BufferAttribute(s, 4)); g.setIndex(ix); return g;
  }
  const tekuk = (m, tambahan) => { m.onBeforeCompile = (h) => {
    Object.assign(h.uniforms, u);
    h.vertexShader = h.vertexShader.replace('#include <common>', `#include <common>\n${BENTUK}`)
      .replace('#include <beginnormal_vertex>', 'vec3 pB=bentuk(position.xy); vec3 objectNormal=normalize(cross(bentuk(position.xy+vec2(.012,0.))-pB,bentuk(position.xy+vec2(0.,.012))-pB))*sobekan.z; vTepi=sobekan.y*(position.x-sobekan.x); vBuka=smoothstep(0.,1.,clamp((robek*1.60-sobekan.w)/.60,0.,1.)); vMuka=sobekan.z; vM=position.xy;')
      .replace('#include <begin_vertex>', 'vec3 transformed=pB;');
    h.fragmentShader = h.fragmentShader.replace('#include <common>', '#include <common>\nvarying float vTepi, vBuka, vMuka; varying vec2 vM; uniform float pijar; float acakK(vec2 p){ p=fract(p*vec2(123.34,456.21)); p+=dot(p,p+45.32); return fract(p.x*p.y); } float derauK(vec2 p){ vec2 i=floor(p), f=fract(p); f=f*f*(3.-2.*f); return mix(mix(acakK(i),acakK(i+vec2(1,0)),f.x),mix(acakK(i+vec2(0,1)),acakK(i+vec2(1,1)),f.x),f.y); }');
    tambahan(h);
  }; return m; };
  const kertas = tekuk(new THREE.MeshPhysicalMaterial({ map: warna, normalMap: arah, normalScale: new THREE.Vector2(1.1, 1.1), roughness: .78, sheen: .25, sheenRoughness: .7, side: THREE.DoubleSide, envMap, alphaToCoverage: true }), (h) => {
    h.fragmentShader = h.fragmentShader.replace('#include <map_fragment>', `vec4 cap=texture2D(map,vMapUv); float serat=derauK(vM*vec2(70.,24.))*.6+derauK(vM*vec2(24.,90.))*.4; vec3 polos=vec3(.42,.225,.098)*(.88+.24*serat);
        diffuseColor.rgb=gl_FrontFacing&&vMuka>0.?cap.rgb:polos; diffuseColor.a=vMuka>0.?cap.a:1.; if(diffuseColor.a<.04) discard;
        diffuseColor.rgb*=1.-(gl_FrontFacing?0.:.62*(1.-vBuka));                                                    // bagian dalam kantong yang masih tertutup lebih gelap
        float koyak=smoothstep(.034,.020,vTepi-.026*derauK(vM*38.))*vBuka; diffuseColor.rgb=mix(diffuseColor.rgb,vec3(.70,.55,.40)*(.8+.4*serat),koyak);   // serat pucat di tepi robekan`)
      .replace('#include <aomap_fragment>', '#include <aomap_fragment>\nreflectedLight.indirectDiffuse+=material.diffuseColor*(vec3(.020,.012,.008)+pijar*vec3(1.1,.72,.42)*(.35+.65*max(0.,-normal.z*.4-normal.y*.6+.3)));')
      .replace('#include <opaque_fragment>', `gl_FragColor=vec4(outgoingLight,diffuseColor.a); ${PADAT}`);
  });
  const plastik = tekuk(new THREE.MeshPhysicalMaterial({ map: warna, normalMap: arah, normalScale: new THREE.Vector2(1, 1), color: 0x000000, roughness: .13, side: THREE.DoubleSide, envMap, transparent: true, depthWrite: false, blending: THREE.CustomBlending, blendSrc: THREE.OneFactor, blendDst: THREE.OneMinusSrcAlphaFactor }), (h) => {
    h.fragmentShader = h.fragmentShader.replace('#include <map_fragment>', 'float bening=1.-texture2D(map,vMapUv).a; if(bening<.02) discard; diffuseColor=vec4(0.,0.,0.,1.);')
      .replace('#include <opaque_fragment>', `vec3 kilap=outgoingLight*1.15+pijar*vec3(.10,.07,.04); float tb=clamp(.045+max(kilap.r,max(kilap.g,kilap.b))*.55+.35*smoothstep(.03,.0,vTepi)*vBuka,0.,.92)*bening; gl_FragColor=vec4(kilap,1.); ${PADAT} gl_FragColor=vec4(gl_FragColor.rgb*bening,tb);`);
  });
  const depan = helai(1), belakang = helai(-1), kantong = [new THREE.Mesh(belakang, kertas), new THREE.Mesh(depan, kertas), new THREE.Mesh(depan, plastik)];
  kantong.forEach((m, i) => { m.frustumCulled = false; m.matrixAutoUpdate = false; m.renderOrder = i; isi.add(m); });

  // ---------- benih cabai: pipih, sebagian terbang ke huruf, sisanya jatuh
  const N = 150, TUNAS = 46, bola = new THREE.SphereGeometry(1, 16, 12), gB = new THREE.InstancedBufferGeometry(); gB.index = bola.index; gB.setAttribute('position', bola.attributes.position); gB.instanceCount = N;
  const asalB = new Float32Array(N * 3), acakB = new Float32Array(N * 4), tujuB = new Float32Array(N * 4); { const a = acakan(5); for (let i = 0; i < N; i++) { const x = (a() + a() - 1) * 1.05; asalB.set([x, -1.62 + a() * (1.06 - .42 * Math.abs(x)), (a() - .5) * .55], i * 3); acakB.set([a(), a(), a(), a()], i * 4); } }
  gB.setAttribute('asalB', new THREE.InstancedBufferAttribute(asalB, 3)); gB.setAttribute('acakB', new THREE.InstancedBufferAttribute(acakB, 4)); gB.setAttribute('tujuB', new THREE.InstancedBufferAttribute(tujuB, 4));
  const benih = new THREE.Mesh(gB, new THREE.ShaderMaterial({ uniforms: u,
    vertexShader: `attribute vec3 asalB; attribute vec4 acakB, tujuB; uniform float tumpah, tumbuh, uS; uniform mat4 mK; varying vec3 vN, vL; varying float vA;
      vec3 pusing(vec3 v, vec3 k, float a){ float c=cos(a); return v*c+cross(k,v)*sin(a)+k*dot(k,v)*(1.-c); }
      void main(){ vec3 q=position*vec3(1.,.84+.10*position.x,.26); q.y-=.20*exp(-q.x*q.x*5.)*step(0.,position.y); float w=clamp(tumpah*1.75-acakB.x*.75,0.,1.), h=smoothstep(0.,1.,w); vec3 s=(mK*vec4(asalB,1.)).xyz, p;
        if(tujuB.w>.5) p=mix(s,tujuB.xyz,h)+vec3(0.,(1.2+1.3*acakB.y)*uS*3.4*h*(1.-h),.5*uS*h*(1.-h)); else p=s+uS*vec3((acakB.y-.5)*8.*w,2.6*acakB.z*w-10.*w*w,1.6*acakB.w*w);
        vec3 k=normalize(acakB.yzw-.5+.01); float a=acakB.x*6.28+w*(5.+acakB.z*5.), r=.080*(.80+.40*acakB.w)*uS*(tujuB.w>.5?1.-smoothstep(.10,.55,tumbuh*1.7-tujuB.w+1.):1.);
        vN=normalize(pusing(normalize(position*vec3(1.,1.19,3.8)),k,a)); vL=position; vA=acakB.z; gl_Position=projectionMatrix*vec4(p+pusing(q,k,a)*r,1.); }`,
    fragmentShader: `uniform vec3 lampuA; uniform float pijar; varying vec3 vN, vL; varying float vA; void main(){ vec3 n=normalize(vN)*(gl_FrontFacing?1.:-1.); float d=max(0.,dot(n,normalize(lampuA))), b=max(0.,-n.y*.8+.2); float cincin=smoothstep(.70,.95,length(vL.xy));
      vec3 w=mix(vec3(.88,.52,.19),vec3(.98,.70,.32),vA)*(1.-.30*cincin); vec3 c=w*(.055+1.25*d*(.35+.65*d)+pijar*vec3(1.2,.9,.6)*b)+pow(max(0.,dot(reflect(vec3(0.,0.,-1.),n),normalize(lampuA))),18.)*.25; gl_FragColor=vec4(c,1.); ${PADAT} }` }));
  benih.frustumCulled = false; isi.add(benih);

  // ---------- tunas: batang muda dan dua pasang daun, membuka mengikuti angka tumbuh
  const gS = new THREE.InstancedBufferGeometry(); { const p = [], ix = [];
    const petak = (bagian, A, B) => { const o = p.length / 3; for (let i = 0; i <= A; i++) for (let j = 0; j <= B; j++) { p.push(i / A, j / B, bagian); if (i < A && j < B) { const a = o + i * (B + 1) + j; ix.push(a, a + B + 1, a + 1, a + 1, a + B + 1, a + B + 2); } } };
    petak(0, 14, 8); for (let i = 1; i <= 4; i++) petak(i, 12, 8); gS.setAttribute('position', new THREE.Float32BufferAttribute(p, 3)); gS.setIndex(ix); }
  const tempat = new Float32Array(TUNAS * 3), sifat = new Float32Array(TUNAS * 4); gS.setAttribute('tempat', new THREE.InstancedBufferAttribute(tempat, 3)); gS.setAttribute('sifat', new THREE.InstancedBufferAttribute(sifat, 4)); gS.instanceCount = TUNAS;
  const usik = new Float32Array(TUNAS), usikA = new Float32Array(TUNAS); gS.setAttribute('usik', new THREE.InstancedBufferAttribute(usik, 1));
  const tunas = new THREE.Mesh(gS, new THREE.ShaderMaterial({ uniforms: u, side: THREE.DoubleSide,
    vertexShader: `attribute vec3 tempat; attribute vec4 sifat; attribute float usik; uniform float tumbuh, t, uS; uniform vec3 susutV; varying vec3 vN, vP; varying vec2 vQ; varying float vB, vR;
      float G; float lunak(float a, float b){ return smoothstep(a,b,G); }
      vec3 batang(float s){ float h=lunak(0.,.62), b=lunak(.18,.78); return vec3(sifat.w*.07*s*s+.09*(1.-b)*sin(s*2.6)*h,s*h,.02*s*s*sin(sifat.y)); }     // muncul membungkuk, lalu menegakkan diri
      vec3 titik(vec2 q, float bg){
        if(bg<.5){ float a=q.y*6.28318, r=.036*(1.-.38*q.x)*lunak(0.,.25)*smoothstep(-.02,.10,q.x); return batang(q.x)+vec3(cos(a),0.,sin(a))*r; }
        float sejati=step(2.5,bg), sisi=mod(bg,2.)*2.-1., buka=mix(lunak(.34,.86),lunak(.58,1.),sejati), L=mix(.40,.50,sejati)*mix(.25,1.,buka), a=q.x, b=q.y*2.-1.;
        float az=sifat.y+(sisi>0.?0.:3.14159)+sejati*1.45+usik*.14*sin(sifat.y*7.), lebar=mix(.36,.42,sejati)*pow(sin(3.14159*pow(a,mix(.82,.70,sejati))),mix(.72,.95,sejati))*(1.-.15*sejati*a);
        float phi=mix(.10,mix(1.22,.92,sejati),buka)+buka*(.045*sin(t*.85+sifat.y*4.+bg*1.9)+usik*(.24+.14*sin(sifat.y*5.+bg*2.3))), tekuk_=mix(.1,.75,buka); float naik=phi+tekuk_*a*.5; vec2 jalan=vec2(sin(naik),cos(naik))*a*L;
        vec3 maju=vec3(cos(az),0.,sin(az)), samping=vec3(-sin(az),0.,cos(az)), atas=vec3(-cos(phi)*cos(az),sin(phi),-cos(phi)*sin(az)); float lipat=mix(.95,.20,buka);
        vec3 v=maju*(jalan.x+.012)+vec3(0.,jalan.y,0.)+samping*b*lebar*L*cos(lipat)+atas*(abs(b)*lebar*L*sin(lipat)+.012*sejati*sin(a*24.)*abs(b));
        float c=cos(.62*buka), s=sin(.62*buka); v.yz=vec2(v.y*c-v.z*s,v.y*s+v.z*c); return batang(1.)+vec3(0.,sejati*.10*buka,0.)+v; }                        // mahkota menengok ke penonton supaya bentuk daunnya terbaca
      void main(){ G=clamp(tumbuh*1.75-sifat.z*.75,0.,1.); float bg=position.z; vec2 q=position.xy, e=vec2(.02,0.); vec3 p=titik(q,bg), da=titik(q+e.xy,bg)-titik(q-e.xy,bg), db=titik(q+e.yx,bg)-titik(q-e.yx,bg); vec3 n=cross(da,db); vN=length(n)<1e-9?vec3(0.,0.,1.):normalize(n); if(bg<.5) vN=normalize(vec3(cos(q.y*6.28318),.0,sin(q.y*6.28318)));
        float S=sifat.x*uS, y=max(0.,p.y); p.x+=y*y*.010*sin(t*.6+sifat.y*3.);                   // batang tegak; yang bergerak hanya daunnya
        vP=p; vQ=vec2(q.x,q.y*2.-1.); vB=bg; vR=sifat.y; gl_Position=projectionMatrix*vec4(tempat+p*S,1.); gl_Position.xy=gl_Position.xy*susutV.z+susutV.xy*gl_Position.w; if(G<=0.) gl_Position=vec4(2.,2.,2.,1.); }`,
    fragmentShader: `uniform vec3 lampuA; uniform vec4 kotakF; uniform vec2 lensaF; uniform float pijar; varying vec3 vN, vP; varying vec2 vQ; varying float vB, vR; ${LENGKUNG}
      void main(){ vec2 nf=(gl_FragCoord.xy*2.-kotakF.xy-kotakF.zw)/(kotakF.zw-kotakF.xy); if(kotakF.z>0.&&max(abs(nf.x),abs(nf.y))<1.&&lengkung(nf,lensaF.x).x*.5+.5+lensaF.y>=0.) discard;      // tunas berada di belakang foto
        vec3 n=normalize(vN); if(n.z<0.) n=-n; vec3 L=normalize(lampuA); float bawah=exp(-max(0.,vP.y)*1.15); vec3 c;
        if(vB<.5){ vec3 w=mix(vec3(.50,.40,.20),vec3(.22,.36,.08),smoothstep(0.,.5,vP.y)); c=w*(.05+.55*max(0.,dot(n,L)))+w*pijar*vec3(1.35,1.05,.70)*bawah*(.55+.45*abs(n.x)); c=mix(c,vec3(2.6,2.1,1.5)*pijar,smoothstep(.16,.0,vP.y)*.8); }
        else { float a=vQ.x, b=abs(vQ.y), tulang=exp(-pow(b/.055,2.)), urat=smoothstep(.72,1.,cos((a*13.-b*4.2)*3.14159))*smoothstep(1.,.35,b)*step(2.5,vB); vec3 w=mix(vec3(.10,.24,.045),vec3(.19,.36,.07),step(vB,2.5)*.8+.2*fract(vR*3.7)); w=mix(w,vec3(.38,.50,.16),clamp(tulang*.65+urat*.35,0.,1.));
          float tembus=max(0.,dot(-n,L))*.35+pijar*bawah*(.80+.5*(1.-b)); c=w*(.045+.80*max(0.,dot(n,L)))+w*vec3(1.5,1.35,.45)*tembus*.95+vec3(1.,.92,.75)*pow(max(0.,dot(reflect(vec3(0.,0.,-1.),n),L)),22.)*.16; }
        gl_FragColor=vec4(c,1.); ${PADAT} }` }));
  tunas.frustumCulled = false; isi.add(tunas);

  // ---------- tulisan besar: digambar sekali per ukuran layar, dengan dua lapis pendar
  const teks = { gambar: null, pendar: null, kotak: new THREE.Vector4(0, 0, 1, 1), atas: .6, em: .3, titik: [] };
  function tata(w, h, mutu) {
    const tegak = w / h < .9, baris = tegak ? ['tumbuh,', 'dong'] : ['tumbuh, dong'], tepi = jepit(w * .032, 20, 64), jarak = -.055, k = new OffscreenCanvas(8, 8).getContext('2d'), huruf = '600 100px "Schibsted Grotesk", Geist, sans-serif'; k.font = huruf;
    const l = (x) => k.measureText(x).width / 100, susun = (s) => { let x = 0; const o = []; [...s].forEach((c, i) => { if (i) x += l(s[i - 1] + c) - l(c) + jarak; o.push([c, x]); }); return { o, lebar: x + l(s.at(-1)) }; };
    const b = baris.map(susun), em = (w - 2 * tepi) / Math.max(...b.map((x) => x.lebar)), pad = em * .95, L = w + pad * 2, T = em * (.98 + (b.length - 1) * .84) + pad * 2, s = Math.min(mutu, 4096 / L), c = new OffscreenCanvas(Math.round(L * s), Math.round(T * s)), q = c.getContext('2d', { willReadFrequently: true });
    q.scale(s, s); q.fillStyle = '#fff'; q.font = huruf.replace('100px', `${em}px`); q.textBaseline = 'alphabetic';
    b.forEach((x, i) => { const x0 = pad + (tegak ? (w - x.lebar * em) / 2 : tepi), y = pad + em * (.76 + i * .84); for (const [a, dx] of x.o) q.fillText(a, x0 + dx * em, y); });
    teks.gambar?.dispose(); teks.pendar?.dispose(); teks.gambar = new THREE.CanvasTexture(c); teks.gambar.minFilter = THREE.LinearMipmapLinearFilter; teks.gambar.anisotropy = 4; teks.gambar.colorSpace = THREE.NoColorSpace;
    const W = 512, H = Math.round(512 * T / L), kc = new OffscreenCanvas(W, H).getContext('2d', { willReadFrequently: true }); kc.imageSmoothingQuality = 'high'; kc.drawImage(c, 0, 0, W, H); const d = kc.getImageData(0, 0, W, H).data, dasar = new Float32Array(W * H).map((_, i) => d[i * 4 + 3] / 255);
    const kabur = (a, r) => { for (let n = 0; n < 3; n++) for (const [P, Q, dp, dq] of [[H, W, W, 1], [W, H, 1, W]]) { const o = new Float32Array(a.length); for (let i = 0; i < P; i++) { let j = 0; for (let m = -r; m <= r; m++) j += a[i * dp + jepit(m, 0, Q - 1) * dq]; for (let m = 0; m < Q; m++) { o[i * dp + m * dq] = j / (2 * r + 1); j += a[i * dp + Math.min(Q - 1, m + r + 1) * dq] - a[i * dp + Math.max(0, m - r) * dq]; } } a = o; } return a; };
    const e = em / L * W, d1 = kabur(dasar, Math.max(1, Math.round(e * .035))), d2 = kabur(dasar, Math.max(2, Math.round(e * .17))), o = new Uint16Array(W * H * 4); for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) { const i = y * W + x, j = ((H - 1 - y) * W + x) * 4; o[j] = THREE.DataUtils.toHalfFloat(d1[i]); o[j + 1] = THREE.DataUtils.toHalfFloat(d2[i]); }
    teks.pendar = new THREE.DataTexture(o, W, H, THREE.RGBAFormat, THREE.HalfFloatType); teks.pendar.minFilter = teks.pendar.magFilter = THREE.LinearFilter; teks.pendar.needsUpdate = true;
    const y0 = h * .555 - T / 2; teks.kotak.set(-pad / w, 1 - (y0 + T) / h, L / w, T / h); teks.em = em / h;
    // permukaan huruf yang menghadap ke atas: tempat benih mendarat
    const px = q.getImageData(0, 0, c.width, c.height).data, isi_ = (x, y) => px[(Math.round(y * s) * c.width + Math.round(x * s)) * 4 + 3] > 127, calon = []; let atasT = T;
    for (let x = pad; x < pad + w; x += 3) for (let y = pad * .8, lalu = false; y < T - pad; y += 1.5) { const ini = isi_(x, y); if (ini && !lalu) { const r = em * .02; if (isi_(x - r, y + r * 1.1) && isi_(x + r, y + r * 1.1) && ![.30, .42, .55].some((q) => isi_(x, y - em * q))) calon.push([(x - pad) / w, (y0 + y) / h]); if (Math.abs(x - pad - w / 2) < em * .16) atasT = Math.min(atasT, y); } lalu = ini; }
    teks.atas = 1 - (y0 + atasT) / h; teks.titik = calon; teks.kiri = y0 + Math.min(...calon.filter((c) => tegak || c[0] < .3).map((c) => c[1] * h - y0)) - em * .055;
    renderer.initTexture(teks.gambar); renderer.initTexture(teks.pendar);
  }
  let lama = '';
  function tanami(aspek, setengah, z, U) {                              // letak tunas di dunia Tane; dihitung ulang hanya bila ukuran layar berubah
    const kunci = `${aspek.toFixed(4)} ${z.toFixed(4)} ${teks.kiri} ${U.toFixed(4)}`; if (kunci === lama || !teks.titik.length) return; lama = kunci;
    const a = acakan(37), pilih = [], bebas = (aspek < .9 ? .36 : .86) * U / aspek, T = [...teks.titik]; for (let i = T.length - 1; i > 0; i--) { const j = Math.floor(a() * (i + 1)); [T[i], T[j]] = [T[j], T[i]]; }
    for (const jauh of [.42, .20, .09]) for (const q of T) { if (pilih.length >= (aspek < .7 ? 26 : TUNAS)) break; if (Math.abs(q[0] - .5) < bebas) continue; if (pilih.every((r) => Math.hypot((r[0] - q[0]) * aspek, r[1] - q[1]) > jauh * teks.em * (.6 + a()))) pilih.push(q); }
    const puncakT = Math.min(...T.map((q) => q[1]));                     // tunas di titik huruf i dan pucuk d dipendekkan, supaya tidak menyentuh kalimat di atasnya
    for (let i = 0; i < TUNAS; i++) { const q = pilih[i], ada = q ? 1 : 0, [x, y] = q ?? [2, 2], X = (x - .5) * 2 * setengah * aspek, Y = (.5 - y) * 2 * setengah, jauh = Math.min(1, Math.abs(x - .5) * 2); tempat.set([X, Y - .006 * setengah, z], i * 3); sifat.set([(.30 + .48 * a() ** 1.4) * jepit(teks.em / .30, .40, 1.1) * (aspek >= .9 && y < puncakT + .12 * teks.em ? .5 : 1) / U * .160, a() * 6.28, jauh, (a() - .5) * 1.4], i * 4); tujuB.set([X, Y + .012 * setengah, z, ada ? 1 + jauh * .75 : 0], i * 4); }
    for (const [g, n] of [[gS, 'tempat'], [gS, 'sifat'], [gB, 'tujuB']]) g.attributes[n].needsUpdate = true;
  }
  function usap(dt, jari, S) {                                          // daun di dekat kursor turun pelan lalu kembali; dua kali diperhalus, jadi tidak pernah memantul
    const q = 1 - Math.exp(-dt * 3.4); let gerak = false;
    for (let i = 0; i < TUNAS; i++) { const dx = jari ? (tempat[i * 3] - jari.x) / S : 9, dy = jari ? (tempat[i * 3 + 1] + sifat[i * 4] * S - jari.y) / S : 9; usikA[i] += (Math.exp(-(dx * dx + dy * dy) / .55) - usikA[i]) * q; const d = (usikA[i] - usik[i]) * q; usik[i] += d; gerak ||= Math.abs(d) > 1e-5; }
    if (gerak) gS.attributes.usik.needsUpdate = true;
  }
  return { isi, u, teks, tata, tanami, usap, bahan: [kertas, plastik], lembar: kantong, benih, tunas, KE_TANE: new THREE.Matrix4().set(1, 0, 0, 0, 0, 0, -1, 0, 0, 1, 0, TENGAH, 0, 0, 0, 1), TINGGI, LEBAR, TENGAH };
}
