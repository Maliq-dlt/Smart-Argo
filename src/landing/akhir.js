// Penutup: gelap dulu, tanah kering muncul, retak menjalar dari kanan ke kiri lalu terbelah, satu kata tersapu cahaya, ruangannya berubah krem dengan bayangan tanaman, dan benih cabai yang melayang di kaki halaman.
// Semua lapisan digambar di atas adegan Tane; nilainya diisi halaman.js lewat k.L.A.
import * as THREE from 'three';
const V2 = THREE.Vector2, V4 = THREE.Vector4;
// bayangan tanaman: pelepah (merah), ranting kanan (hijau), ranting kiri (biru). Satuan tinggi layar dari tengah; gambarnya mencakup x -1,1..1,1 dan y -0,7..0,7
function gambarDaun() {
  const c = document.createElement('canvas'), W = c.width = 1408, H = c.height = 896, k = c.getContext('2d'); k.fillStyle = '#000'; k.fillRect(0, 0, W, H); k.globalCompositeOperation = 'lighter'; k.setTransform(W / 2.2, 0, 0, -H / 1.4, W / 2, H / 2); let s = 5; const h = () => (s = (s * 16807) % 2147483647) / 2147483647;
  const daun = (x, y, a, L, w, lentur) => { k.save(); k.translate(x, y); k.rotate(a); k.beginPath(); k.moveTo(0, 0); k.bezierCurveTo(L * .25, w, L * .65, w * .8 + lentur * .5, L, lentur); k.bezierCurveTo(L * .60, -w * .7 + lentur * .4, L * .22, -w * .9, 0, 0); k.fill(); k.restore(); };
  const batang = (P, warna, tebal, isi) => { k.fillStyle = k.strokeStyle = warna; k.lineCap = 'round'; const B = (t) => { const q = 1 - t; return [q * q * P[0] + 2 * q * t * P[2] + t * t * P[4], q * q * P[1] + 2 * q * t * P[3] + t * t * P[5]]; }; for (let i = 0; i < 40; i++) { const [x, y] = B(i / 40), [X, Y] = B((i + 1) / 40); k.lineWidth = tebal * (1.1 - i / 40); k.beginPath(); k.moveTo(x, y); k.lineTo(X, Y); k.stroke(); } isi(B, (t) => { const [x, y] = B(t - .01), [X, Y] = B(t + .01); return Math.atan2(Y - y, X - x); }); };
  batang([1.02, .66, .52, .60, .20, .02], '#f00', .014, (B, A) => { for (let i = 0; i < 25; i++) { const t = .16 + .84 * i / 25; for (const m of [1, -1]) { const [x, y] = B(t), L = (.34 - .20 * Math.abs(t - .45) * 1.6) * (.88 + .24 * h()); daun(x, y, A(t) + m * (.98 - .48 * t + .12 * h()), L, .0125, -m * L * .20); } } });
  const ranting = (P, warna, n, besar) => batang(P, warna, .010, (B, A) => { for (let i = 0; i < n; i++) { const t = .14 + .86 * i / (n - 1), m = i % 2 ? 1 : -1, [x, y] = B(t), L = besar * (.80 + .45 * h()) * (1.1 - .35 * t), a = i === n - 1 ? A(.98) : A(t) + m * (.75 + .45 * h()); k.lineWidth = .005; k.beginPath(); k.moveTo(x, y); k.lineTo(x + Math.cos(a) * .035, y + Math.sin(a) * .035); k.stroke(); daun(x + Math.cos(a) * .03, y + Math.sin(a) * .03, a, L, L * .21, m * L * .10); } });
  ranting([1.02, -.34, .72, -.10, .40, -.20], '#0f0', 11, .20); ranting([-1.02, .52, -.62, .40, -.42, -.12], '#00f', 13, .23); return c;
}
export async function buatAkhir(r, gambar, { agx }) {
  const [atas, bawah, tanda] = await Promise.all(['retak-atas.webp', 'retak-bawah.webp', 'retak-tanda.webp'].map((n) => gambar(n))); for (const x of [atas, bawah, tanda]) r.initTexture(x);
  const u = { agx: { value: agx }, ranting: { value: Object.assign(new THREE.CanvasTexture(gambarDaun()), { colorSpace: THREE.NoColorSpace, minFilter: THREE.LinearMipmapLinearFilter }) }, atas: { value: atas }, bawah: { value: bawah }, tanda: { value: tanda }, kata: { value: null }, kotak: { value: new V4(0, 0, 1, 1) }, t: { value: 0 }, aspek: { value: 1.6 }, ada: { value: 0 }, krem: { value: 0 }, sapu: { value: 0 }, telan: { value: 0 }, bayang: { value: 0 }, atas_: { value: 0 }, gelap: { value: 0 }, tanah: { value: 0 }, terang: { value: 0 }, retak: { value: 0 }, kupas: { value: 0 }, lod: { value: 0 }, jari: { value: new V2() } };
  const layar = new THREE.Mesh(new THREE.PlaneGeometry(2, 2), new THREE.ShaderMaterial({ uniforms: u, depthTest: false, depthWrite: false, transparent: true, blending: THREE.CustomBlending, blendSrc: THREE.OneFactor, blendDst: THREE.OneMinusSrcAlphaFactor, vertexShader: 'varying vec2 vU; void main(){ vU=uv; gl_Position=vec4(position.xy,0.,1.); }',
    fragmentShader: `precision highp sampler3D; varying vec2 vU; uniform sampler3D agx; uniform sampler2D ranting, atas, bawah, tanda, kata; uniform vec4 kotak; uniform vec2 jari; uniform float t, aspek, ada, krem, sapu, telan, bayang, atas_, gelap, tanah, terang, retak, kupas, lod;
      vec3 film(vec3 c){ return texture(agx,clamp(log2(1.+256.*max(c,0.))/12.,0.,1.)*32./33.+.5/33.).rgb; } vec3 buka(vec3 y){ return (exp2(y*12.)-1.)/256.; }
      float acak(vec2 p){ return fract(sin(dot(p,vec2(12.9898,78.233)))*43758.5453); }
      vec3 dahan(vec2 L, vec2 akar, float th, float i, float l){ vec2 d=L-akar; d+=.007*vec2(sin(t*.9+L.y*11.+i),cos(t*.8+L.x*10.+i)); th*=.35+.9*length(d); float c=cos(th),s=sin(th); d=vec2(c*d.x+s*d.y,-s*d.x+c*d.y); vec2 q=(akar+d)/vec2(2.2,1.4)+.5; vec2 e=exp2(l)*.62/vec2(1408.,896.); return (textureLod(ranting,q+e*vec2(1.,.35),l).rgb+textureLod(ranting,q+e*vec2(-.35,1.),l).rgb+textureLod(ranting,q-e*vec2(1.,.35),l).rgb+textureLod(ranting,q-e*vec2(-.35,1.),l).rgb)*.25; }
      float derau(float x){ float i=floor(x), f=fract(x); f=f*f*(3.-2.*f); return mix(acak(vec2(i,3.)),acak(vec2(i+1.,3.)),f); }
      float debu(vec2 p, float n, float s){ vec2 q=p*n+vec2(t*.021*s,-t*.013*s)+s*7.; vec2 i=floor(q), f=fract(q)-.5; vec2 a=vec2(acak(i),acak(i+9.))-.5; float d=length(f-a*.6), b=acak(i+3.); return smoothstep(.055*(.5+b),.0,d)*step(.62,b)*(.55+.45*sin(t*(.5+b)+b*40.)); }
      float teduh(vec2 p, float l){ vec2 g=vec2(.80-aspek*.5,0.); float a=dahan(p+g,vec2(1.02,.66),.050*sin(t*.55)+.02*sin(t*1.07+1.),0.,l).r, b=dahan(p+g,vec2(1.02,-.34),.055*sin(t*.47+2.)+.02*sin(t*.93),1.,l*.8).g, c=dahan(p-g,vec2(-1.02,.52),.050*sin(t*.51+4.)+.02*sin(t*1.21),2.,l*.9).b; return max(a,max(b,c)); }
      void main(){ vec4 h=vec4(vec3(.012,.008,.006)*gelap,gelap); vec2 p=(vU-.5)*vec2(aspek,1.);
        if(ada>0.){ float r0=length(p-vec2(0.,-.05))/length(vec2(aspek*.5,.55)), kr=smoothstep(0.,1.,clamp(krem*1.7-r0*.7,0.,1.));
          vec3 malam=mix(vec3(.105,.050,.021),vec3(.046,.026,.016),smoothstep(-.1,.9,vU.y+.25*abs(p.x))), siang=mix(vec3(.955,.905,.800),vec3(.885,.800,.655),smoothstep(.1,1.1,length(p-vec2(-.35,.28))));
          float s1=0., s2=0.; float hidup=smoothstep(.05,.8,sapu)*(1.-kr); if(bayang>.001||hidup>.001){ s1=teduh(p,2.1); s2=teduh(p*.80+vec2(.10,.06),3.9); } float sh=1.-(1.-.62*s1)*(1.-.40*s2); siang*=mix(vec3(1.),vec3(.700,.615,.520),sh*bayang); malam+=hidup*(vec3(.150,.083,.036)*smoothstep(1.15,.05,length((p-vec2(aspek*.30,.30))*vec2(.72,1.)))*(1.-.92*sh)+vec3(.9,.62,.34)*(debu(p,7.,1.)*.30+debu(p,11.,1.7)*.20+debu(p,4.,.6)*.22)*smoothstep(1.1,.1,length(p-vec2(aspek*.20,.15)))); vec3 o=mix(malam,siang,kr);
          vec2 q=(vU-kotak.xy)/kotak.zw; float a=0., pendar=0.; if(q.x>-.2&&q.x<1.2&&q.y>-.6&&q.y<1.6){ vec2 qc=clamp(q,0.,1.); float di=step(abs(q.x-.5),.5)*step(abs(q.y-.5),.5); a=texture2D(kata,qc).a*di; pendar=(textureLod(kata,q,4.5).a*.5+textureLod(kata,q,6.).a*.8); }
          float garis=1.-q.x+.10*(q.y-.5), depan=sapu*1.5-.22, kena=smoothstep(depan+.02,depan-.20,garis), pita=exp(-pow((garis-depan+.05)/.085,2.))*smoothstep(0.,.06,sapu)*(1.-smoothstep(.90,1.,sapu));   // cahaya lewat dari kanan ke kiri, mengikuti tanah yang terbuka
          vec3 wk=mix(vec3(.150,.092,.055),vec3(1.,.925,.82),kena)+vec3(1.,.72,.38)*pita*.9; wk=mix(wk,vec3(.150,.090,.052)*mix(1.,.8,sh),kr);
          o=mix(o,wk,a); o+=(vec3(1.,.50,.17)*pendar*pita*.75+vec3(.55,.24,.07)*pendar*kena*.16)*(1.-kr)*(1.-a*.6);
          // bayangan tanaman menebal sampai menelan ruangannya
          float g=smoothstep(0.,.42,telan*1.75-.30-(1.-sh)*.62+.18*(vU.y-.5)); h=vec4(o,1.)*ada*(1.-g); h.rgb+=(acak(gl_FragCoord.xy+fract(t)*61.)-.5)*.010*h.a; }
        if(tanah>0.){ h.rgb*=smoothstep(0.,.30,kupas);
          // tiap belahan melengkung menjauh seperti dikupas dari ujung kanan
          float K=.90*min(1.,aspek/1.6), e=clamp(kupas*(1.+K)-(.5-p.x/aspek)*K,0.,1.), d=1.22*e*e, m=e<1.?2.44*e*K/aspek:0., n=1.+m*m, maju=vU.x-(1.05-retak*1.12), celah=smoothstep(0.,.16,maju)*(.0030+.0085*derau(vU.x*23.)+.0040*derau(vU.x*71.))*(1.+kupas*3.);
          vec2 kA=vec2(p.x+m*(p.y-d)/n,(p.y-d)/sqrt(n)), kB=vec2(p.x+m*(-p.y-d)/n,-(-p.y-d)/sqrt(n)); float gs=.0045*smoothstep(0.,.10,maju); vec2 pa=vec2(kA.x-gs,kA.y-celah+.158), pb=vec2(kB.x+gs,kB.y+celah-.158); vec2 ua=pa/vec2(1.77778,1.)/1.35+.5, ub=pb/vec2(1.77778,1.)/1.35+.5;
          vec2 ka=vec2(clamp(ua.x,.002,.998),1.-clamp(ua.y,0.,.996)), kb=vec2(clamp(ub.x,.002,.998),1.-clamp(ub.y,.004,1.)); float A=textureLod(tanda,ka,lod).r, B=textureLod(tanda,kb,lod).g, ma=smoothstep(.55,.92,A), mb=smoothstep(.55,.92,B), da=smoothstep(.05,.42,A)*(1.-ma), db=smoothstep(.05,.42,B)*(1.-mb);
          float rapat=mix(.015,1.5,smoothstep(0.,.30,e)); vec3 ca=buka(textureLod(atas,ka,lod).rgb), cb=buka(textureLod(bawah,kb,lod).rgb); vec4 z=vec4(0.); z=mix(z,vec4(ca*rapat,1.),da); z=mix(z,vec4(cb*rapat,1.),db); z=mix(z,vec4(ca,1.),ma); z=mix(z,vec4(cb,1.),mb);
          // muncul dari gelap: cahaya rendah merayap dari kiri atas; bagian yang menonjol tersentuh lebih dulu
          float L=dot(z.rgb,vec3(.3,.6,.1)), sinar=clamp(terang*2.1-length((p-vec2(-aspek*.34,.26))/vec2(aspek,1.))*1.15,0.,1.); sinar*=sinar*(3.-2.*sinar); float nyala=sinar*mix(smoothstep(.02,.22,L),1.,sinar);
          float sorot=1.+.35*smoothstep(.9,.0,length(p-vec2(jari.x*aspek*.5,jari.y*.5))); vec3 f=film(z.rgb/max(z.a,1e-3)*vec3(.86,.88,1.)*sorot*nyala)*z.a*(1.-.42*smoothstep(.45,1.05,length(p/vec2(max(aspek*.62,.62),1.))));
          f+=vec3(.42,.29,.17)*.16*exp(-abs(p.y)*17.)*smoothstep(-.05,.02,maju)*smoothstep(.30,.02,maju)*(1.-smoothstep(.96,1.,retak))*step(.001,retak)*(.6+.4*derau(p.x*40.+p.y*30.+t*.4));   // debu di ujung retakan
          h=vec4(f+h.rgb*(1.-z.a),z.a+h.a*(1.-z.a)); }
        if(atas_>0.){ float sempit=smoothstep(1.,.6,aspek), g=exp(-pow(length((vU-vec2(.5,1.12))*vec2(min(aspek,1.7)*.95+.45*sempit,1.05))/mix(.52,.36,sempit),2.))*(1.-.15*sempit); h.rgb+=vec3(.52,.235,.085)*g*atas_*(1.-h.a)*(.93+.07*sin(t*.37)); h.rgb+=(acak(gl_FragCoord.xy+fract(t)*61.)-.5)*.008*atas_*(1.-h.a); }   // lampu hangat dari atas
        gl_FragColor=h; }` }));
  layar.frustumCulled = false; const adegan = new THREE.Scene(), kam = new THREE.Camera(); adegan.add(layar);

  // ---------- kata besar
  const teks = { lebar: 1, tinggi: 1, L: 1, H: 1 };
  { const c = document.createElement('canvas'), k = c.getContext('2d'), F = 300, font = `600 ${F}px "Schibsted Grotesk", Geist, sans-serif`; k.font = font; k.letterSpacing = `${-.045 * F}px`; const L = Math.ceil(k.measureText('secukupnya').width) + 60; c.width = L; c.height = 420; k.font = font; k.letterSpacing = `${-.045 * F}px`; k.fillStyle = '#fff'; k.fillText('secukupnya', 30, 290); const x = new THREE.CanvasTexture(c); x.colorSpace = THREE.NoColorSpace; x.minFilter = THREE.LinearMipmapLinearFilter; x.anisotropy = 8; r.initTexture(x); u.kata.value = x; teks.L = L; teks.H = 420; }

  // ---------- benih cabai: gepeng, pinggirnya menebal, satu ujung sedikit meruncing
  const N = 150, g = new THREE.InstancedBufferGeometry(), ru = 30, rv = 14, P = [], I = [];
  for (let j = 0; j <= rv; j++) for (let i = 0; i <= ru; i++) { const a = i / ru * Math.PI * 2, b = j / rv * Math.PI, s = Math.sin(b), R = 1 - .20 * Math.max(0, Math.cos(a)) ** 6 + .10 * Math.exp(-((a - .35) ** 2) * 14), x = Math.cos(a) * s * R * 1.10, y = Math.sin(a) * s * R * .92, q = Math.min(1, Math.hypot(x, y)); P.push(x, y, Math.sign(Math.cos(b)) * Math.abs(Math.cos(b)) ** .7 * (.13 + .10 * q * q)); }
  for (let j = 0; j < rv; j++) for (let i = 0; i < ru; i++) { const a = j * (ru + 1) + i; I.push(a, a + ru + 1, a + 1, a + 1, a + ru + 1, a + ru + 2); }
  g.setAttribute('position', new THREE.Float32BufferAttribute(P, 3)); g.setIndex(I); g.computeVertexNormals(); g.instanceCount = N; const D = new Float32Array(N * 4), G = new Float32Array(N * 2), butir = []; let acak = 7; const h_ = () => (acak = (acak * 16807) % 2147483647) / 2147483647;
  for (let i = 0; i < N; i++) { D.set([h_(), h_(), h_(), h_()], i * 4); butir.push(new V2()); } const aG = new THREE.InstancedBufferAttribute(G, 2); aG.setUsage(THREE.DynamicDrawUsage); g.setAttribute('acak', new THREE.InstancedBufferAttribute(D, 4)); g.setAttribute('geser', aG);
  const uB = { t: u.t, aspek: u.aspek, agx: u.agx, naik: { value: 0 }, jari: { value: new V2(9, 9) }, kuat: { value: 0 } };
  const LETAK = (d, t, naik, a) => { const z = .35 + .95 * d[2] ** 1.6, x = ((d[0] + t * .0045 * z * (d[3] > .5 ? 1 : -.7)) % 1 + 1) % 1; return [(x - .5) * (a + .3), (((d[1] + t * .006 * z + naik * .35 * z) % 1 + 1) % 1 - .5) * 1.35, z]; };
  const benih = new THREE.Mesh(g, new THREE.ShaderMaterial({ uniforms: uB, transparent: true, blending: THREE.CustomBlending, blendSrc: THREE.OneFactor, blendDst: THREE.OneMinusSrcAlphaFactor, depthTest: false, depthWrite: false, side: THREE.FrontSide,
    vertexShader: `attribute vec4 acak; attribute vec2 geser; uniform float t, aspek, naik; varying vec3 vN, vQ; varying vec2 vP; varying float vZ, vA; mat3 rot(vec3 k, float a){ float c=cos(a), s=sin(a), o=1.-c; return mat3(o*k.x*k.x+c,o*k.x*k.y+s*k.z,o*k.x*k.z-s*k.y,o*k.x*k.y-s*k.z,o*k.y*k.y+c,o*k.y*k.z+s*k.x,o*k.x*k.z+s*k.y,o*k.y*k.z-s*k.x,o*k.z*k.z+c); }
      void main(){ float z=.35+.95*pow(acak.z,1.6); vec2 c=vec2((fract(acak.x+t*.0045*z*(acak.w>.5?1.:-.7))-.5)*(aspek+.3),(fract(acak.y+t*.006*z+naik*.35*z)-.5)*1.35)+geser; mat3 R=rot(normalize(acak.zxw-.5+1e-3),acak.w*40.+t*(.10+.20*acak.x)+length(geser)*7.); vec3 q=R*position*.030*z; vN=R*normal; vQ=position; vP=c+q.xy; vZ=z; vA=acak.w; gl_Position=vec4(vP*vec2(2./aspek,2.),0.,1.); }`,
    fragmentShader: `precision highp sampler3D; uniform sampler3D agx; uniform vec2 jari; uniform float kuat, naik; varying vec3 vN, vQ; varying vec2 vP; varying float vZ, vA;
      void main(){ vec3 n=normalize(vN); vec2 d=jari-vP; float dekat=kuat*exp(-dot(d,d)/.045); vec3 l=normalize(vec3(d,.22)); float A=max(0.,dot(n,normalize(vec3(-.6,.55,.5)))), B=max(0.,dot(n,l)); float q=length(vQ.xy); vec3 w=mix(vec3(.60,.36,.13),vec3(.86,.62,.30),smoothstep(.35,.95,q))*(.8+.4*vA);
        vec3 c=w*(.020+.20*A*A)+w*vec3(1.,.80,.52)*(B*1.5+.12)*dekat+vec3(1.,.85,.6)*pow(max(0.,dot(reflect(-l,n),vec3(0.,0.,1.))),24.)*dekat*.5; c=texture(agx,clamp(log2(1.+256.*c*mix(.45,1.15,smoothstep(.35,1.2,vZ)))/12.,0.,1.)*32./33.+.5/33.).rgb; float a=smoothstep(0.,.35,naik)*smoothstep(0.,.25,abs(n.z)); gl_FragColor=vec4(c,1.)*a; }` }));
  benih.frustumCulled = false; const adeganB = new THREE.Scene(); adeganB.add(benih); let ada = 0; const lama = new V2(9, 9);
  // S: keadaan dari halaman. jari: satuan tinggi layar dari tengah, atau null
  function gambarkan(S, t, dt, a, H, jari) {
    u.t.value = t; u.aspek.value = a; for (const n of ['ada', 'krem', 'sapu', 'telan', 'bayang', 'atas_', 'gelap', 'tanah', 'terang', 'retak', 'kupas']) u[n].value = S[n]; u.lod.value = Math.max(0, Math.log2(atas.image.height / (H * 1.35))); if (jari) u.jari.value.lerp(uji.set(jari.x * 2 / a, jari.y * 2), 1 - Math.exp(-dt * 4));
    const w = S.lebarK, h = w * a * teks.H / teks.L; u.kotak.value.set(.5 + S.kataX - w / 2, .5 + S.kataY - h * .46, w, h); r.setRenderTarget(null); if (S.ada > 0 || S.gelap > 0 || S.atas_ > 0) r.render(adegan, kam);
    if (S.benih > .001) {
      uB.naik.value = S.benih; ada += ((jari ? 1 : 0) - ada) * (1 - Math.exp(-dt * 5)); uB.kuat.value = Math.max(ada, 0); if (jari) uB.jari.value.lerp(jari, lama.x > 8 ? 1 : 1 - Math.exp(-dt * 9)); const f = 1 - Math.exp(-dt * 3.2);
      for (let i = 0; i < N; i++) { const [x, y, z] = LETAK(D.subarray(i * 4, i * 4 + 4), t, S.benih, a), q = butir[i]; let tx = 0, ty = 0; if (jari) { const dx = x - jari.x, dy = y - jari.y, d = Math.hypot(dx, dy) || 1e-3, s = .10 * Math.exp(-d * d / .020) * z; tx = dx / d * s; ty = dy / d * s; } q.x += (tx - q.x) * f; q.y += (ty - q.y) * f; G[i * 2] = q.x; G[i * 2 + 1] = q.y; }
      aG.needsUpdate = true; if (jari) lama.copy(jari); else lama.set(9, 9); r.render(adeganB, kam);
    }
  }
  const uji = new V2();
  return { gambarkan, u, async siapkan() { u.tanah.value = 1; await r.compileAsync(adegan, kam); await r.compileAsync(adeganB, kam); r.setRenderTarget(null); r.render(adegan, kam); r.render(adeganB, kam); u.tanah.value = 0; } };
}
