// Adegan meja jendela. Latarnya dua lapis cahaya Blender (langit dan matahari), bayangan rantingnya digoyang di sini. Tanaman cabainya bentuk 3D sungguhan: empat keadaan dari layu ke segar,
// cahaya Blender dipanggang ke tiap helai. Daun bergoyang pelan dan menepi sedikit dari kursor, tanpa pegas.
import * as THREE from 'three';
import { buatBunga } from './bunga.js';
const KOL = 10, BAR = 6;
export async function buatJendela(r, aset, gambar, geoTane, skalaTane, agx, bahanTane) {
  const [info, buf] = await Promise.all([fetch(aset('jendela.json')).then((x) => x.json()), fetch(aset('tanaman.bin')).then((x) => x.arrayBuffer())]), SK = info.skala;
  const ambil = (n) => { const q = info.isi[n]; return new ({ u4: Uint32Array, u2: Uint16Array, i2: Int16Array })[q.jenis](buf, q.awal, q.n); }, titik = (n) => new THREE.BufferAttribute(ambil(n), 4, true);
  const adegan = new THREE.Scene(), kamera = new THREE.PerspectiveCamera(); kamera.matrixAutoUpdate = false; kamera.matrix.set(...info.cam.flat()); kamera.matrixWorld.copy(kamera.matrix); kamera.matrixWorldInverse.copy(kamera.matrix).invert(); kamera.matrixWorldAutoUpdate = false;
  // pot, tanah, dan Tane sudah ada di latar; di sini hanya penutup kedalaman supaya daun di belakangnya tidak tembus
  const mP = new THREE.MeshBasicMaterial({ colorWrite: false, side: THREE.DoubleSide }), tutup = (g, m) => { const o = new THREE.Mesh(g, mP); o.renderOrder = -1; o.frustumCulled = false; if (m) { o.matrixAutoUpdate = false; o.matrix.copy(m); } adegan.add(o); };
  tutup(new THREE.LatheGeometry([[.70, -1.78], [.735, -1.74], [.985, -.40], [1.085, -.39], [1.135, .09], [1.12, .125], [1.055, .125], [1.035, .09], [1, -.3]].map((q) => new THREE.Vector2(...q)), 96).rotateX(Math.PI / 2));
  tutup(new THREE.CircleGeometry(1.03, 64)); tutup(geoTane, new THREE.Matrix4().set(...info.dev.flat()).multiply(new THREE.Matrix4().makeScale(skalaTane, skalaTane, skalaTane)));
  const u = { skala: { value: SK }, segar: { value: 1 }, t: { value: 0 }, usik: { value: Array.from({ length: KOL * BAR }, () => new THREE.Vector2()) } };
  const muat = async (n) => { const x = await gambar(n); r.initTexture(x); return { value: x }; };
  const buat = async (n, ...peta) => {
    const g = new THREE.BufferGeometry(); g.setAttribute('position', titik(`${n}.p0`)); for (let i = 1; i < 4; i++) g.setAttribute(`k${i}`, titik(`${n}.p${i}`));
    g.setAttribute('uv', new THREE.BufferAttribute(ambil(`${n}.uv`), 2, true)); g.setIndex(new THREE.BufferAttribute(ambil(`${n}.t`), 1)); const dua = peta.length > 2;
    const [A0, A1, B0, B1] = await Promise.all(peta.map(muat));
    const m = new THREE.Mesh(g, new THREE.ShaderMaterial({ uniforms: { ...u, A0, A1, ...(dua ? { B0, B1 } : {}) }, side: THREE.DoubleSide, defines: dua ? { DAUN: 1 } : {},
      vertexShader: `attribute vec3 k1,k2,k3; uniform float skala, segar, t; uniform vec2 usik[${KOL * BAR}]; varying vec2 vU;
        void main(){ vU=uv; float x=segar*3.; vec4 w=vec4(-(x-1.)*(x-2.)*(x-3.)/6., x*(x-2.)*(x-3.)/2., -x*(x-1.)*(x-3.)/2., x*(x-1.)*(x-2.)/6.);
          vec3 p=(position*w.x+k1*w.y+k2*w.z+k3*w.w)*skala; float h=max(0.,p.z), g=h*h*.0045+length(p.xy)*.004;
          p.x+=g*(sin(t*.7+p.z*1.1)+.5*sin(t*1.15+p.y*2.6)); p.y+=g*.7*sin(t*.6+p.x*2.);
          #ifdef DAUN
          vec2 q=uv*vec2(${KOL}.,${BAR}.), s=floor(q); float v=clamp((q.y-s.y-.02)/.96,0.,1.); int i=int(s.x+s.y*${KOL}.); p.xz+=usik[i]*pow(v,1.4); p.z+=.018*v*v*sin(t*.95+float(i)*2.4);
          #endif
          gl_Position=projectionMatrix*viewMatrix*vec4(p,1.); }`,
      fragmentShader: `uniform sampler2D A0,A1,B0,B1; uniform float segar; varying vec2 vU; vec3 buka(vec3 y){ return (exp2(y*12.)-1.)/256.; }
        void main(){ vec3 c;
          #ifdef DAUN
          c=gl_FrontFacing?mix(buka(texture2D(A0,vU).rgb),buka(texture2D(A1,vU).rgb),segar):mix(buka(texture2D(B0,vU).rgb),buka(texture2D(B1,vU).rgb),segar); c*=mix(vec3(1.),vec3(.80,.97,.90),segar*step(c.r,c.g*1.35));      // keadaan segar sedikit lebih hijau
          #else
          c=mix(buka(texture2D(A0,vU).rgb),buka(texture2D(A1,vU).rgb),segar);
          #endif
          gl_FragColor=vec4(c/(1.+max(c.r,max(c.g,c.b))),1.); }` }));
    m.frustumCulled = false; adegan.add(m); return g;
  };
  const [gD] = await Promise.all([buat('daun', 'd-haus-atas.webp', 'd-cukup-atas.webp', 'd-haus-bawah.webp', 'd-cukup-bawah.webp'), buat('batang', 'b-haus.webp', 'b-cukup.webp')]), [amb, sun, tanda, kering, basah, ranting, letakB] = await Promise.all([...['mj-amb.webp', 'mj-sun.webp', 'mj-tanda.webp', 'mj-kering.webp', 'mj-basah.webp', 'mj-ranting.webp'].map((n) => gambar(n)), fetch(aset('mj-letak.bin')).then((x) => x.arrayBuffer())]);
  const letak = new THREE.DataTexture(new Uint16Array(letakB), 512, 288, THREE.RGFormat, THREE.HalfFloatType); letak.minFilter = letak.magFilter = THREE.LinearFilter; letak.needsUpdate = true; for (const x of [amb, sun, tanda, kering, basah, ranting, letak]) r.initTexture(x);
  const Tn = new THREE.WebGLRenderTarget(4, 4, { type: THREE.HalfFloatType, samples: 4 }), uM = { amb: { value: amb }, sun: { value: sun }, tanda: { value: tanda }, kering: { value: kering }, basah: { value: basah }, ranting: { value: ranting }, letak: { value: letak }, tn: { value: Tn.texture }, agx: { value: agx }, t: u.t,
    bidang: { value: new THREE.Vector4() }, lod: { value: 0 }, gelap: { value: new THREE.Vector4() }, belah: { value: 0 }, air: { value: 0 }, panas: { value: new THREE.Vector2() }, kaca: { value: new THREE.Vector2() }, suhu: { value: 27 }, hanya: { value: 0 }, ph: { value: new THREE.Vector2(5, 5) } };
  const layar = new THREE.Mesh(new THREE.PlaneGeometry(2, 2), new THREE.ShaderMaterial({ uniforms: uM, depthTest: false, depthWrite: false, transparent: true, blending: THREE.CustomBlending, blendSrc: THREE.OneFactor, blendDst: THREE.OneMinusSrcAlphaFactor, vertexShader: 'varying vec2 vU; void main(){ vU=uv; gl_Position=vec4(position.xy,0.,1.); }',
    fragmentShader: `precision highp sampler3D; varying vec2 vU; uniform sampler2D amb,sun,tanda,kering,basah,ranting,letak,tn; uniform sampler3D agx; uniform vec4 bidang, gelap; uniform float t,lod,belah,air,suhu,hanya; uniform vec2 ph,panas,kaca;
      vec3 buka(vec3 y){ return (exp2(y*12.)-1.)/256.; } vec3 film(vec3 c){ return texture(agx,clamp(log2(1.+256.*max(c,0.))/12.,0.,1.)*32./33.+.5/33.).rgb; }
      float acak(vec2 p){ return fract(sin(dot(p,vec2(12.9898,78.233)))*43758.5453); } float derau(vec2 p){ vec2 i=floor(p),f=fract(p); f=f*f*(3.-2.*f); return mix(mix(acak(i),acak(i+vec2(1.,0.)),f.x),mix(acak(i+vec2(0.,1.)),acak(i+1.),f.x),f.y); }
      vec3 dahan(vec2 L, vec2 akar, float th, float i){ vec2 d=L-akar; d+=.030*vec2(sin(t*1.3+L.y*2.1+i),cos(t*1.1+L.x*1.9)); float c=cos(th),s=sin(th); d=vec2(c*d.x+s*d.y,-s*d.x+c*d.y); vec2 q=(akar+d)/vec2(12.,9.)+.5; return texture2D(ranting,vec2(q.x,1.-q.y)).rgb; }
      vec3 pijar(float x){ x=clamp(x,0.,1.); vec3 a=vec3(.030,.018,.085),b=vec3(.25,.05,.42),c=vec3(.66,.13,.40),d=vec3(.95,.40,.16),e=vec3(1.,.78,.28),f=vec3(1.,.97,.80); return x<.2?mix(a,b,x/.2):x<.42?mix(b,c,(x-.2)/.22):x<.64?mix(c,d,(x-.42)/.22):x<.84?mix(d,e,(x-.64)/.2):mix(e,f,(x-.84)/.16); }
      float muka(float x){ float f=x*1.36-.18-vU.y-.022*sin(vU.x*5.+t*.5)-.012*sin(vU.x*13.-t*.7); return f; }
      void main(){ if(hanya>.5){ vec4 d=texture2D(tn,vU); vec3 e=d.rgb/max(d.a,1e-4); gl_FragColor=vec4(film(e/max(1.-max(e.r,max(e.g,e.b)),.004))*d.a,d.a); return; } float M1=muka(panas.x), M2=muka(panas.y), W=(panas.x<=0.?0.:panas.x>=1.?1.:smoothstep(-.012,.012,M1))*(panas.y<=0.?1.:panas.y>=1.?0.:1.-smoothstep(-.012,.012,M2));
        // panel kaca buram: di laptop dari kiri, di HP dari bawah. Tepinya membiaskan, permukaannya mengaburkan
        float tepiK=(gelap.z>.5?(kaca.x-vU.x)*bidang.x:kaca.x-vU.y), diK=smoothstep(-.0007,.0007,tepiK)*step(.0001,kaca.x), bias=pow(clamp(1.-tepiK/.040,0.,1.),2.2)*diK; vec2 vS=vU+(gelap.z>.5?vec2(bias*.030,0.):vec2(0.,bias*.045));
        vec2 c=(vS-.5)*vec2(bidang.x,1.)/bidang.y+bidang.zw, geserU=vec2(0.);
        // udara panas naik dari pot
        float hangat=clamp((suhu-29.)/12.,0.,1.), naik=smoothstep(-.10,.02,c.y)*exp(-pow((c.x-.03)/(.12+.16*max(0.,c.y+.05)),2.)); if(W>0.) geserU=vec2(derau(vec2(c.x*26.,c.y*15.-t*1.1))-.5,0.)*.010*hangat*naik*W;
        vec2 uw=(c+geserU)/vec2(1.77778,1.)+.5, q=vec2(clamp(uw.x,.001,.999),1.-clamp(uw.y,.001,.999)); float L=lod+W*1.2;
        vec3 A,S,M; vec4 dn=texture2D(tn,vS+geserU*bidang.y/vec2(bidang.x,1.));
        if(diK>.5){ float a0=acak(floor(gl_FragCoord.xy))*6.283, R=.052*(1.-.75*bias)/bidang.y, Lk=lod+4.*(1.-.6*bias); A=S=M=vec3(0.); dn=vec4(0.);     // delapan cuplikan berputar acak: butirnya jadi permukaan es
          for(int i=0;i<8;i++){ float r1=sqrt((float(i)+.5)/8.)*R, a1=a0+float(i)*2.39996; vec2 o=vec2(cos(a1),sin(a1))*r1, qo=clamp(q+o*vec2(.5625,-1.),.001,.999); A+=buka(textureLod(amb,qo,Lk).rgb); S+=buka(textureLod(sun,qo,Lk).rgb); M+=textureLod(tanda,qo,Lk-1.).rgb; dn+=texture2D(tn,vS+o*bidang.y/vec2(bidang.x,1.)); } A/=8.; S/=8.; M/=8.; dn/=8.; }
        else { A=buka(textureLod(amb,q,L).rgb); S=buka(textureLod(sun,q,L).rgb); M=textureLod(tanda,q,max(0.,lod-1.)).rgb; }
        vec2 lt=(texture2D(letak,q).rg-.5)*20.;
        float d0=dahan(lt,vec2(3.9,2.9),.040*sin(t*.55)+.018*sin(t*1.07+1.),0.).r, d1=dahan(lt,vec2(4.4,.6),.045*sin(t*.47+2.)+.016*sin(t*.93),1.).g, d2=dahan(lt,vec2(-4.2,3.2),.040*sin(t*.51+4.)+.018*sin(t*1.21),2.).b, sh=1.-max(d0,max(d1,d2));
        vec3 w=A+S*sh;
        // pot terbelah: air naik dari dasar, akar tetap terlihat
        if(belah>0.){ vec2 b=vec2((uw.x-.36)/.30,(uw.y-.02)/.50), p=c-vec2(.015,-.245); float R=belah*.36, l=length(p*vec2(1.,.92)), m=(1.-smoothstep(R-.004,R+.004,l))*smoothstep(0.,.03,min(b.x,1.-b.x))*smoothstep(0.,.03,min(b.y,1.-b.y));
          if(m>0.){ vec2 bq=vec2(b.x,1.-b.y); vec3 K=buka(textureLod(kering,bq,lod).rgb), B=buka(textureLod(basah,bq,lod).rgb); float tinggi=(c.y+.415)/.325, riak=(derau(c*vec2(20.,30.))-.5)*.10+.008*sin(c.x*50.+t*.9), basahT=smoothstep(-.055,.055,air*1.02-tinggi+riak);
            vec3 z=mix(K,B,basahT); float dl=smoothstep(.150,.140,abs(c.x-.015)+max(0.,-c.y-.12)*.17)*step(-.41,c.y)*step(c.y,-.085);
            for(int i=0;i<2;i++){ float s=i==0?34.:52.; vec2 g=c*s+vec2(0.,-t*(.16+.08*float(i))), id=floor(g), f=fract(g)-.5; float r1=acak(id+float(i)*7.), r2=acak(id+3.1); vec2 o=(vec2(r1,r2)-.5)*.55+vec2(.08*sin(t*.8+r1*20.),0.); float rr=.075+.085*r2, d=length((f-o)*vec2(1.,.86)), isi=(1.-smoothstep(rr-.03,rr+.01,d))*step(.60,acak(id+9.7))*basahT*dl; vec2 n=(f-o)/rr;
              z=mix(z,z*vec3(.62,.86,1.02)+vec3(.030,.075,.095),isi*.75); z+=vec3(.55,.75,.85)*exp(-dot(n-vec2(-.35,.40),n-vec2(-.35,.40))*14.)*isi*.8+vec3(.10,.17,.20)*smoothstep(.55,1.,length(n))*isi; }   // butir air naik pelan ke akar
            z*=(A+S*mix(1.,sh,.55))/max(A+S,1e-4); w=mix(w,z,m); w+=vec3(1.,.80,.52)*.35*exp(-pow((l-R)/.0035,2.))*(1.-smoothstep(.80,1.,belah)); } }
        vec3 e=dn.rgb/max(dn.a,1e-4), daun=e/max(1.-max(e.r,max(e.g,e.b)),.004), o=mix(film(w),film(daun),dn.a);
        // kamera termal: suhu tiap titik diperkirakan dari cahayanya, tanah dan pot mengikuti angka
        if(W>0.){ float lu=dot(A,vec3(.3,.5,.2)), sr=min(dot(S*sh,vec3(.3,.5,.2)),1.6), rupa=clamp(log2(1.+lu*9.)*.9,0.,2.6), T=17.6+rupa*2.5+sr*9.5, pot=M.r, px=abs(c.x-.015)/.215;
          float inti=(1.-.55*px*px)*smoothstep(-.44,-.10,c.y); T=mix(T,mix(24.,suhu+1.5,.60+.40*inti)+(rupa-1.3)*1.4+sr*1.6,pot); T=mix(T,23.+rupa*1.9+sr*4.,M.b);
          float lidah=derau(vec2(c.x*13.+1.4*sin(c.y*7.-t*.9),c.y*6.5-t*.75))*.65+derau(vec2(c.x*29.+sin(c.y*15.-t*1.3),c.y*15.-t*1.5))*.35; T+=naik*(1.-pot)*max(0.,suhu-27.)*1.05*smoothstep(.40,.80,lidah)*exp(-max(0.,c.y+.05)*3.2);
          T+=max(0.,suhu-27.)*.30*exp(-pow(length((c-vec2(.015,-.20))*vec2(1.,.86))/.27,4.))*(1.-pot); T=mix(T,17.6+log2(1.+dot(daun,vec3(.3,.5,.2))*9.)*3.6+naik*max(0.,suhu-30.)*.25,dn.a);
          vec3 z=pijar((T-15.)/30.)+(acak(gl_FragCoord.xy+fract(t)*37.)-.5)*.024; o=mix(o,z,W); o+=vec3(1.,.74,.42)*.55*(exp(-pow(M1/.012,2.))*step(.0001,panas.x)*step(panas.x,.9999)+exp(-pow(M2/.012,2.))*step(.0001,panas.y)*step(panas.y,.9999)); }
        if(diK>0.){ vec3 g=mix(vec3(dot(o,vec3(.3,.6,.1))),o,1.18)*.51+vec3(.040,.030,.022); g+=(acak(floor(gl_FragCoord.xy)+7.)-.5)*.022; float s1=gelap.z>.5?vU.y:vU.x; g+=vec3(1.,.95,.86)*(.42*exp(-pow((tepiK-.0014)/.0011,2.))*(.35+.65*pow(sin(s1*3.1416+.5),2.))+.10*bias); o=mix(o,g,diK); }
        else if(kaca.x>0.) o*=(1.-.20*exp(-max(0.,-tepiK)/.018))*(1.-(gelap.z>.5?.60:0.)*smoothstep(.26,.0,vU.y)*smoothstep(0.,.2,kaca.x));
        o*=1.-gelap.x*smoothstep(.78,1.,vU.y)*.42; float k=gelap.z>.5?smoothstep(.60,.06,vU.x):smoothstep(.62,.10,vU.y); o=mix(o,o*vec3(.30,.27,.25),gelap.y*k*(gelap.z>.5?.84:.97)); o=mix(o,vec3(.075,.045,.028),smoothstep(.02,-.02,uw.y)*(1.-diK));
        o+=(acak(gl_FragCoord.xy+fract(t)*61.)-.5)*.013*gelap.w; gl_FragColor=vec4(o,1.); }` }));
  layar.frustumCulled = false; const adeganM = new THREE.Scene(), kM = new THREE.Camera(); adeganM.add(layar);
  const bunga = await buatBunga(r, aset, gambar, { adegan, kamera, uM, t: u.t, geoTane, skalaTane, bahanTane });
  // titik tengah tiap daun, untuk tahu mana yang dekat kursor
  const pusat = Array.from({ length: KOL * BAR }, () => ({ p: new THREE.Vector3(), n: 0, a: new THREE.Vector2() })), P = gD.attributes.k3, U = gD.attributes.uv;
  for (let i = 0; i < P.count; i++) { const x = U.getX(i) * KOL, y = U.getY(i) * BAR; if (y - Math.floor(y) < .5) continue; const q = pusat[Math.floor(x) + Math.floor(y) * KOL]; q.p.x += P.getX(i); q.p.y += P.getY(i); q.p.z += P.getZ(i); q.n++; }
  for (const q of pusat) if (q.n) q.p.multiplyScalar(SK / q.n);
  const uji = new THREE.Vector3(), tuju = new THREE.Vector2(), tan = info.tv / 2 / info.jarak;
  // zoom 1: latar setinggi layar. gx, gy: titik latar (satuan tinggi) yang jadi pusat. jari: -1..1, y ke atas
  function bidik({ aspek, zoom, gx, gy }, t) {
    const e = kamera.projectionMatrix.makePerspective(-tan * aspek / zoom, tan * aspek / zoom, tan / zoom, -tan / zoom, 1, 60).elements; e[8] += gx * 2 * zoom / aspek; e[9] += gy * 2 * zoom; kamera.projectionMatrixInverse.copy(kamera.projectionMatrix).invert(); u.t.value = t; }
  function gambarkan(tujuan, kam, t, dt, jari, tinggi) {
    const { aspek, zoom, gx, gy } = kam; bidik(kam, t); bunga.perbarui(aspek, jari, dt); const f = 1 - Math.exp(-dt * 3.4);
    pusat.forEach((q, i) => { if (!q.n) return; tuju.set(0, 0);
      if (jari) { uji.copy(q.p).project(kamera); const dx = (uji.x - jari.x) * aspek / 2, dy = (uji.y - jari.y) / 2, d = Math.hypot(dx, dy) || 1e-4, s = .13 * Math.exp(-d * d / .0055); tuju.set(dx / d * s, dy / d * s * .7 - s * .45); }
      q.a.lerp(tuju, f); u.usik.value[i].lerp(q.a, f); });
    uM.bidang.value.set(aspek, zoom, gx, gy); uM.lod.value = Math.max(0, Math.log2(amb.image.height / (tinggi * zoom)));
    r.setRenderTarget(Tn); r.setClearColor(0, 0); r.clear(); r.render(adegan, kamera); r.setRenderTarget(tujuan); r.render(adeganM, kM);
  }
  // hanya kuntum yang beterbangan, ditumpuk di atas gambar yang sudah ada di layar
  function taburkan(kam, t) { bidik(kam, t); bunga.u.aspek.value = kam.aspek; const lain = adegan.children.filter((o) => o !== bunga.kuntum && o.visible); for (const o of lain) o.visible = false; r.setRenderTarget(Tn); r.setClearColor(0, 0); r.clear(); r.render(adegan, kamera); for (const o of lain) o.visible = true; uM.hanya.value = 1; r.setRenderTarget(null); r.render(adeganM, kM); uM.hanya.value = 0; }
  return { bunga, taburkan, segar: u.segar, usik: u.usik.value, u: uM, gambarkan, ukur: (w, h) => Tn.setSize(w, h) };
}
