// Hortensia 3D di meja jendela: 484 kuntum dari Blender, cahayanya dipanggang ke tiap kelopak. Kuntum bergoyang pelan dan berpaling dari kursor.
// tabur 0..1: kuntum lepas dan terbang sampai menutup layar. buka 0..1: kuntum yang sama menyingkir dari tengah ke luar.
import * as THREE from 'three';
export async function buatBunga(r, aset, gambar, { adegan, uM, t, geoTane, skalaTane, bahanTane }) {
  const [info, buf] = await Promise.all([fetch(aset('bunga.json')).then((x) => x.json()), fetch(aset('bunga.bin')).then((x) => x.arrayBuffer())]);
  const ambil = (n) => { const q = info.isi[n]; return new ({ u4: Uint32Array, u2: Uint16Array, i2: Int16Array, i1: Int8Array })[q.jenis](buf, q.awal, q.n); }, sifat = (n, k) => new THREE.BufferAttribute(ambil(n), k, true);
  const muat = async (n) => { const x = await gambar(n); r.initTexture(x); return { value: x }; }, [A, S, dA, dS, tA, tS] = await Promise.all(['bunga-amb', 'bunga-sun', 'dbunga-amb', 'dbunga-sun', 'tbunga-amb', 'tbunga-sun'].map((n) => muat(`${n}.webp`)));
  const layar1 = new THREE.PerspectiveCamera().projectionMatrix.clone(), tan = 5.5 / 2 / 13.58; layar1.makePerspective(-tan * 1.77778, tan * 1.77778, tan, -tan, 1, 60);           // kamera latar apa adanya, untuk membaca letak bayangan ranting
  const u = { t, ph: uM.ph, letak: uM.letak, ranting: uM.ranting, layar1: { value: layar1 }, jari: { value: new THREE.Vector3() }, aspek: { value: 1.6 }, tabur: { value: 0 }, buka: { value: 0 }, angkat: { value: 0 } };
  const UMUM = `uniform float t; uniform sampler2D letak, ranting; uniform mat4 layar1;
    vec3 dahan(vec2 L, vec2 akar, float th, float i){ vec2 d=L-akar; d+=.030*vec2(sin(t*1.3+L.y*2.1+i),cos(t*1.1+L.x*1.9)); float c=cos(th),s=sin(th); d=vec2(c*d.x+s*d.y,-s*d.x+c*d.y); vec2 q=(akar+d)/vec2(12.,9.)+.5; return textureLod(ranting,vec2(q.x,1.-q.y),1.).rgb; }
    float teduh(vec3 p){ vec4 q=layar1*viewMatrix*vec4(p,1.); vec2 w=q.xy/q.w*.5+.5, lt=(textureLod(letak,vec2(w.x,1.-w.y),0.).rg-.5)*20.;
      return 1.-max(dahan(lt,vec2(3.9,2.9),.040*sin(t*.55)+.018*sin(t*1.07+1.),0.).r,max(dahan(lt,vec2(4.4,.6),.045*sin(t*.47+2.)+.016*sin(t*.93),1.).g,dahan(lt,vec2(-4.2,3.2),.040*sin(t*.51+4.)+.018*sin(t*1.21),2.).b)); }
    vec3 ayun(vec3 p){ float h=max(0.,p.z+.95); p.x+=h*h*.0075*(sin(t*.62+p.x*1.7)+.5*sin(t*1.05+p.y*2.2)); p.y+=h*h*.005*sin(t*.55+p.x*2.); return p; }`, BUKA = 'vec3 buka_(vec3 y){ return (exp2(y*12.)-1.)/256.; }';
  const g = new THREE.BufferGeometry(); g.setAttribute('titik', sifat('bunga.p', 4)); g.setAttribute('pusat', sifat('bunga.c', 4)); g.setAttribute('arah', sifat('bunga.n', 4)); g.setAttribute('uv', sifat('bunga.uv', 2)); g.setIndex(new THREE.BufferAttribute(ambil('bunga.t'), 1));
  const kuntum = new THREE.Mesh(g, new THREE.ShaderMaterial({ side: THREE.DoubleSide, uniforms: { ...u, A, S }, vertexShader: `attribute vec4 titik, pusat, arah; uniform vec3 jari; uniform float aspek, tabur, buka, angkat; uniform vec2 ph; varying vec2 vU; varying vec3 vK, vN; varying vec2 vT; varying vec2 vB; ${UMUM}
      float h1(float n){ return fract(sin(n*12.9898)*43758.5453); }
      vec3 putar(vec3 v, vec3 k, float a){ float c=cos(a), s=sin(a); return v*c+cross(k,v)*s+k*dot(k,v)*(1.-c); }
      void main(){ vU=uv; float i=floor(float(gl_VertexID)/100.), a1=h1(i+1.), a2=h1(i+37.), a3=h1(i+91.); vec3 C=pusat.xyz*${info.skalaP}., d=titik.xyz*${info.skala}, n=normalize(arah.xyz); vec3 Ca=ayun(C); vB=vec2(a1,mod(floor(float(gl_VertexID)/25.),4.));
        // warna menurut pH, menyebar dari Tane
        float j=length(C.xy-vec2(2.85,.33))/5.5, v=mix(ph.x,ph.y,smoothstep(.02,.24,j))+(a1-.5)*.9; vec3 ka=vec3(.78,.76,1.10), kb=vec3(2.05,.95,.92), kc=vec3(4.10,.98,.66); vK=v<6.1?mix(ka,kb,smoothstep(4.9,6.1,v)):mix(kb,kc,smoothstep(6.1,7.3,v));
        vec4 q=projectionMatrix*viewMatrix*vec4(Ca,1.); vec2 e=(q.xy/q.w-jari.xy)*vec2(aspek,1.)*.5; float f=jari.z*exp(-dot(e,e)/.0045);
        vec3 pn=normalize(cross(n,vec3(.3,.2,1.))); d=putar(d,pn,f*.42)*(1.+.08*f); Ca+=n*.030*f;
        vec3 P=(viewMatrix*vec4(Ca+d,1.)).xyz; vN=normalize(mat3(viewMatrix)*n); vT=vec2(0.,teduh(C));
        if(tabur>0.&&(a2<.72||buka>0.)){ float s=smoothstep(a3*.42,a3*.42+.58,tabur), z=mix(2.3,6.2,h1(i+13.)); vec3 k=normalize(vec3(a1-.5,a2-.5,.35)), nt=normalize(vec3((a3-.5)*1.1,(a1-.5)*1.1,1.)), nv=vN;
          vec2 r=vec2(fract(.5+i*.7548777),fract(.5+i*.5698403))*2.-1.; r*=1.06+.10*tabur; float jr=length(r*vec2(aspek,1.))/length(vec2(aspek,1.)), s2=smoothstep(jr*.34+a1*.10,jr*.34+a1*.10+.56,buka); r+=normalize(r+vec2(a1-.5,a3-.5)*.12)*s2*2.9;
          vec3 tuju=vec3((r.x+projectionMatrix[2][0])*z/projectionMatrix[0][0],(r.y+projectionMatrix[2][1])*z/projectionMatrix[1][1],-z); float besar=.180*(1.+.25*a1)*(1.+.7*s2)*z/projectionMatrix[1][1]/.10;
          vec3 sb=cross(nv,nt); float ls=length(sb), sd=acos(clamp(dot(nv,nt),-1.,1.)); sb=ls>1e-3?sb/ls:vec3(1.,0.,0.); vec3 dv=putar(putar(mat3(viewMatrix)*d,sb,sd*s),nt,(a1-.5)*(2.4*s+.9*tabur)+(a2-.5)*(1.6*s2+.10*sin(t*.6+i)*s)); vN=putar(nv,sb,sd*s);
          vec3 asal=(viewMatrix*vec4(Ca,1.)).xyz; asal=mix(asal,tuju,s); asal.y+=sin(s*3.1416)*.30*(a1-.2); P=asal+dv*mix(1.,besar,s*s); vT.x=s*(1.+z); vN=normalize(vN+normalize(dv+1e-5)*.55); }
        else if(buka>0.) P=vec3(0.,0.,9.);
        gl_Position=projectionMatrix*vec4(P,1.); }`,
    fragmentShader: `uniform sampler2D A,S; varying vec2 vU; varying vec3 vK, vN; varying vec2 vT; varying vec2 vB; uniform float angkat; ${BUKA}
      void main(){ vec3 c=(buka_(texture2D(A,vU).rgb)+buka_(texture2D(S,vU).rgb)*vT.y+vec3(.020,.019,.028)*smoothstep(0.,.5,angkat))*vK;
        if(vT.x>0.){ float z=max(0.,vT.x-1.), s=clamp(vT.x/3.3,0.,1.); vec2 l=fract(vU*44.); l=(l-.06)/.88; vec3 n=normalize(vN); float L=dot(n,normalize(vec3(.72,.50,.42)))*(gl_FrontFacing?1.:.8), urat=abs(fract((l.x-.5)*(4.6-l.y*1.8)+.5)-.5)*2., tepi=smoothstep(0.,.30,l.y);
          float pinggir=smoothstep(0.,.16,min(l.x,1.-l.x)), helai=.84+.10*vB.y, jauh=clamp((z-2.3)/3.9,0.,1.); vec3 kf=mix(vK,vK.zyx*vec3(1.6,.9,1.3),.10*vB.x)*(.72+.42*fract(vB.x*7.3))*helai;
          vec3 f=(vec3(.042,.042,.064)*(.45+.55*tepi)+vec3(.240,.205,.215)*(pow(max(0.,L),1.5)*1.05+max(0.,-L)*.10)*(.42+.58*tepi))*kf; f*=(.86+.14*smoothstep(0.,.35,urat))*(.72+.28*pinggir)*mix(1.10,.16,jauh); c=mix(c,f,smoothstep(.15,.85,s)); }
        gl_FragColor=vec4(c/(1.+max(c.r,max(c.g,c.b))),1.); }` }));
  const h = new THREE.BufferGeometry(); h.setAttribute('titik', sifat('daun.p', 4)); h.setAttribute('uv', sifat('daun.uv', 2)); h.setIndex(new THREE.BufferAttribute(ambil('daun.t'), 1));
  const daun = new THREE.Mesh(h, new THREE.ShaderMaterial({ side: THREE.DoubleSide, uniforms: { ...u, A: dA, S: dS }, vertexShader: `attribute vec4 titik; varying vec2 vU; varying float vT; varying vec3 vP; ${UMUM} void main(){ vU=uv; vec3 p=titik.xyz*${info.skalaP}.; vP=p; vT=teduh(p); gl_Position=projectionMatrix*viewMatrix*vec4(ayun(p),1.); }`,
    fragmentShader: `uniform sampler2D A,S; varying vec2 vU; varying float vT; varying vec3 vP; ${BUKA} void main(){ vec3 n=normalize(cross(dFdx(vP),dFdy(vP))), c=buka_(texture2D(A,vU).rgb)+buka_(texture2D(S,vU).rgb)*vT; c+=vec3(.016,.030,.008)*(.35+1.1*pow(abs(dot(n,normalize(vec3(.5,-.4,.75)))),2.))*exp(-dot(c,vec3(20.))); gl_FragColor=vec4(c/(1.+max(c.r,max(c.g,c.b))),1.); }` }));
  // Tane di pot ini benda sungguhan: tercabut lewat sela kelopak. Bagian yang tadinya di dalam tanah memakai warna bahannya sendiri
  const dev = new THREE.Matrix4().set(...info.tane.flat()).multiply(new THREE.Matrix4().makeScale(skalaTane, skalaTane, skalaTane)), [k0, k1, k2, k3] = info.kotak;
  const tane = new THREE.Mesh(geoTane, new THREE.ShaderMaterial({ side: THREE.DoubleSide, uniforms: { ...u, A: tA, S: tS, warna: { value: null }, dev: { value: dev } }, vertexShader: `varying vec2 vU, vW; varying vec3 vN, vR; varying float vT, vZ; uniform mat4 dev; uniform float angkat; ${UMUM}
      void main(){ vU=uv; vec4 p=dev*vec4(position,1.); vR=p.xyz; vT=teduh(p.xyz); vec4 q=layar1*viewMatrix*p; vW=(q.xy/q.w*.5+.5-vec2(${k0},${k1}))/vec2(${k2 - k0},${k3 - k1}); vN=normalize(mat3(viewMatrix)*mat3(dev)*normal); p.xyz+=normalize(dev[2].xyz)*angkat; vZ=p.z; gl_Position=projectionMatrix*viewMatrix*p; }`,
    fragmentShader: `uniform sampler2D A,S,warna; varying vec2 vU, vW; varying vec3 vN, vR; varying float vT, vZ; uniform float angkat; ${BUKA}
      void main(){ if(vZ<-.925) discard; vec2 w=vec2(vW.x,1.-vW.y); vec3 c=buka_(textureLod(A,w,0.).rgb)+buka_(textureLod(S,w,0.).rgb)*vT, n=normalize(vN); float L=max(0.,dot(n,normalize(vec3(.72,.50,.42)))); vec3 b=texture2D(warna,vU).rgb*(vec3(.10,.09,.085)+vec3(1.5,1.18,.86)*L)+vec3(.9,.72,.5)*pow(max(0.,dot(reflect(vec3(0.,0.,-1.),n),normalize(vec3(.72,.50,.42)))),18.)*.35;
        c=mix(b,c,smoothstep(-.86,-.74,vR.z)*(1.-smoothstep(.05,.55,angkat))); gl_FragColor=vec4(c/(1.+max(c.r,max(c.g,c.b))),1.); }` }));
  // pot dan tanahnya sudah ada di latar; di sini hanya menutup kedalaman
  const mP = new THREE.MeshBasicMaterial({ colorWrite: false, side: THREE.DoubleSide }), [HX, HY, ZM, s] = info.pot, letakP = new THREE.Matrix4().makeTranslation(HX, HY, ZM).multiply(new THREE.Matrix4().makeScale(s, s, s));
  const pot = new THREE.Mesh(new THREE.LatheGeometry([[.50, 0], [.55, .03], [.70, .60], [.73, .95], [.70, 1.02], [.665, 1.02], [.65, .95], [.66, .86], [.3, .895], [0, .90]].map((q) => new THREE.Vector2(...q)), 72).rotateX(Math.PI / 2), mP); pot.matrixAutoUpdate = false; pot.matrix.copy(letakP); pot.renderOrder = -1;
  for (const o of [kuntum, daun, tane, pot]) { o.frustumCulled = false; adegan.add(o); }
  let kuat = 0; const halus = new THREE.Vector2(9, 9);
  return { u, kuntum, benda: [daun, tane, pot],
    perbarui(aspek, jari, dt) { u.aspek.value = aspek; tane.material.uniforms.warna.value = bahanTane.map; const f = 1 - Math.exp(-dt * 5); if (jari) { if (kuat < .02) halus.copy(jari); halus.lerp(jari, f); } kuat += ((jari ? 1 : 0) - kuat) * f; u.jari.value.set(halus.x, halus.y, kuat); } };
}
