// Pot di meja pembuka: berdiri dulu, lalu rebah dan tanahnya tumpah. Benda 3D sungguhan, sikap akhirnya sama persis dengan pot di render
// (blender/hd.py, pot()), jadi setelah rebah ia diganti render itu tanpa kelihatan. Warnanya diukur dari render yang sama.
import * as THREE from 'three';

const V3 = THREE.Vector3, V2 = THREE.Vector2, M4 = THREE.Matrix4;
const BENTUK = [[0, -.42], [.26, -.42], [.285, -.40], [.375, .16], [.405, .163], [.421, .172], [.428, .188], [.436, .35], [.430, .368], [.415, .378], [.398, .376], [.386, .362], [.360, .10], [.25, -.36], [0, -.36]];
const ARAH = 34 * Math.PI / 180, REBAH = 96 * Math.PI / 180, AKHIR = new V3(1.586, .821, .43), AWAL = new V2(1.28, .50);
const jepit = (x) => Math.min(1, Math.max(0, x)), halus = (x, a = 0, b = 1) => { x = jepit((x - a) / (b - a)); return x * x * x * (x * (6 * x - 15) + 10); };

export function buatRebah({ surya, mata, tinggi }) {
  const u = { surya: { value: surya }, mata: { value: mata }, tinggi: { value: tinggi }, pose: { value: new M4() }, geser: { value: new M4() }, ada: { value: 1 }, lama: { value: 0 }, alas: { value: new V3() } };
  // tiap titik diletakkan di bidang lapisan render, supaya letaknya di layar sama dengan render-nya di semua ukuran layar
  const LETAK = `uniform vec3 surya, mata; uniform float tinggi, lama; uniform mat4 pose, geser;
    vec4 letak(vec3 p){ vec3 q=mata+(p-mata)*((mata.z-tinggi)/(mata.z-p.z)); vec4 c=projectionMatrix*viewMatrix*geser*vec4(q,1.); c.z=(1.-2.*clamp((p.z+.1)/1.4,0.,1.))*c.w; return c; }`;
  const bahan = (o) => new THREE.ShaderMaterial({ glslVersion: THREE.GLSL3, uniforms: u, transparent: true, premultipliedAlpha: true, side: THREE.DoubleSide, ...o });
  const g = new THREE.LatheGeometry(BENTUK.map(([x, z]) => new V2(Math.max(x, 1e-4), z)), 96); g.rotateX(Math.PI / 2);
  const grup = new THREE.Group(), pasang = (o, n) => { o.frustumCulled = false; o.renderOrder = n; grup.add(o); return o; };

  // gelap tipis di kaki pot, lalu bayangan matahari
  const kaki = pasang(new THREE.Mesh(new THREE.PlaneGeometry(2, 2), bahan({ depthTest: false, depthWrite: false, uniforms: u,
    vertexShader: `${LETAK} uniform vec3 alas; out vec2 v; void main(){ v=position.xy; gl_Position=letak(vec3(alas.xy+position.xy*.62,0.)); }`,
    fragmentShader: 'layout(location=0) out vec4 oA; layout(location=1) out vec4 oB; in vec2 v; uniform float ada; uniform vec3 alas; void main(){ float a=(1.-smoothstep(.34,1.,length(v)))*.62*ada*alas.z; oA=vec4(0.,0.,0.,a); oB=vec4(0.); }' })), 20);
  const bayang = pasang(new THREE.Mesh(g, bahan({ depthTest: false, depthWrite: false,
    vertexShader: `${LETAK} void main(){ vec3 p=(pose*vec4(position,1.)).xyz; p-=surya*(max(p.z,0.)/surya.z); p.z=0.; gl_Position=letak(p); }`,
    fragmentShader: 'layout(location=0) out vec4 oA; layout(location=1) out vec4 oB; uniform float ada; void main(){ oA=vec4(0.); oB=vec4(0.,0.,0.,.97*ada); }' })), 21);

  const pot = pasang(new THREE.Mesh(g, bahan({ depthTest: true, depthWrite: true,
    vertexShader: `${LETAK} out vec3 vL, vN, vS; out float vD; void main(){ vD=step(.68,uv.y); vL=position; vN=mat3(pose)*normal; vS=transpose(mat3(pose))*surya; gl_Position=letak((pose*vec4(position,1.)).xyz); }`,
    fragmentShader: `layout(location=0) out vec4 oA; layout(location=1) out vec4 oB; in vec3 vL, vN, vS; in float vD; uniform vec3 surya; uniform float ada;
      float acak(vec2 p){ p=fract(p*vec2(123.34,456.21)); p+=dot(p,p+45.32); return fract(p.x*p.y); }
      float derau(vec2 p){ vec2 i=floor(p), f=fract(p); f=f*f*(3.-2.*f); return mix(mix(acak(i),acak(i+vec2(1,0)),f.x),mix(acak(i+vec2(0,1)),acak(i+vec2(1,1)),f.x),f.y); }
      void main(){ vec3 n=normalize(vN); float dalam=vD;
        float a=atan(vL.y,vL.x), d=derau(vec2(a*9.,vL.z*16.))*.6+derau(vec2(a*34.,vL.z*60.))*.4, ndl=max(0.,dot(n,surya)), kena=1.;
        if(dalam>.5){ float s=(.372-vL.z)/max(vS.z,1e-3); kena=vS.z<=0.?0.:1.-smoothstep(.375,.402,length(vL.xy+vS.xy*s));  kena=mix(kena,1.,smoothstep(.345,.366,vL.z));   // bibir pot menaungi bagian dalamnya
        }
        vec3 sun=mix(vec3(.60,.108,.023),vec3(1.05,.190,.042),max(dalam,smoothstep(.10,.22,vL.z)))*ndl*kena*(.84+.32*d);
        vec3 amb=dalam>.5?vec3(.035,.011,.006)*(1.-.55*smoothstep(.35,-.3,vL.z)):vec3(.034,.011,.005)+vec3(.018,.005,.002)*n.x-vec3(.022,.005,.002)*n.y+vec3(.016,.005,.003)*n.z;
        oA=vec4(max(amb,vec3(.004,.0013,.0006))*(.9+.2*d),1.)*ada; oB=vec4(sun,1.)*ada; }` })), 22);

  // tanah di dalam pot, lalu gumpalan yang tumpah
  const tutup = new THREE.CircleGeometry(.372, 72, 0, Math.PI * 2), tanahU = { ...u, turun: { value: 0 } };
  const TANAH = `float acak(vec2 p){ p=fract(p*vec2(123.34,456.21)); p+=dot(p,p+45.32); return fract(p.x*p.y); }
      float derau(vec2 p){ vec2 i=floor(p), f=fract(p); f=f*f*(3.-2.*f); return mix(mix(acak(i),acak(i+vec2(1,0)),f.x),mix(acak(i+vec2(0,1)),acak(i+vec2(1,1)),f.x),f.y); }`;
  const isi = pasang(new THREE.Mesh(tutup, bahan({ uniforms: tanahU, depthTest: true, depthWrite: true,
    vertexShader: `${LETAK} uniform float turun; out vec3 vL, vS; void main(){ float z=.285-.60*turun; vL=vec3(position.xy*mix(1.,.70,turun),z); vS=transpose(mat3(pose))*surya; gl_Position=letak((pose*vec4(vL,1.)).xyz); }`,
    fragmentShader: `layout(location=0) out vec4 oA; layout(location=1) out vec4 oB; in vec3 vL, vS; uniform mat4 pose; uniform vec3 surya; uniform float ada; ${TANAH}
      float h(vec2 p){ return derau(p*22.)*.55+derau(p*55.+3.)*.3+derau(p*130.)*.15; }
      void main(){ vec2 e=vec2(.004,0.); float a=h(vL.xy); vec3 n=normalize(vec3(a-h(vL.xy+e),a-h(vL.xy+e.yx),.055)); float kena=vS.z<=0.?0.:1.-smoothstep(.36,.40,length(vL.xy+vS.xy*((.372-vL.z)/max(vS.z,1e-3)))), tepi=smoothstep(.375,.27,length(vL.xy));
        oA=vec4(vec3(.0070,.0044,.0032)*(.35+.65*tepi)*(.3+a),1.)*ada; oB=vec4(vec3(.095,.040,.0165)*max(0.,dot(normalize(mat3(pose)*n),surya))*kena*(.25+1.1*a),1.)*ada; }` })), 23);

  let bibit = 7; const acak = () => ((bibit = (bibit * 16807) % 2147483647) / 2147483647), N = 1500, D = [];
  const bola = new THREE.IcosahedronGeometry(1, 2), bp = bola.attributes.position; for (let i = 0; i < bp.count; i++) { const x = bp.getX(i), y = bp.getY(i), z = bp.getZ(i), s = 1 + .30 * Math.sin(x * 5.1 + y * 3.3) * Math.cos(z * 4.7 + x * 2.1); bp.setXYZ(i, x * s, y * s, z * s * .85); } bola.setAttribute('normal', new THREE.BufferAttribute(bp.array.slice(), 3));
  const gumpal = pasang(new THREE.InstancedMesh(bola, bahan({ depthTest: true, depthWrite: true,
    vertexShader: `${LETAK} out vec3 vN, vK; out float vG; void main(){ mat4 m=instanceMatrix; vK=position; vN=mat3(m)*normal; vG=fract(float(gl_InstanceID)*.618); gl_Position=letak((m*vec4(position,1.)).xyz); }`,
    fragmentShader: `layout(location=0) out vec4 oA; layout(location=1) out vec4 oB; in vec3 vN, vK; in float vG; uniform vec3 surya; uniform float ada; ${TANAH}
      void main(){ float b=derau(vK.xy*4.+vG*40.)+.6*derau(vK.yz*9.+vG*70.); vec3 n=normalize(normalize(vN)+(vec3(derau(vK.xy*6.+vG*9.),derau(vK.yz*6.+3.),derau(vK.zx*6.+7.))-.5)*1.3); oA=vec4(vec3(.0068,.0043,.0032)*(.45+.55*n.z)*(.5+.6*vG),1.)*ada; oB=vec4(vec3(.105,.043,.0175)*max(0.,dot(n,surya))*(.45+.55*vG)*(.35+.6*b),1.)*ada; }` }), N), 24);
  gumpal.instanceMatrix.setUsage(THREE.DynamicDrawUsage);
  // yang tertinggal di pot: sebaran yang sama dengan render-nya
  const sisa = () => { for (;;) { const r = Math.sqrt(acak()) * .335, a = acak() * 6.283, z = -.34 + .62 * acak(), x = r * Math.cos(a); if (.9945 * x - .1045 * z + .43 < .5 - .3 * acak()) return new V3(x, r * Math.sin(a), z); } };
  for (let i = 0; i < N; i++) {
    const r = Math.sqrt(acak()) * .335, a = acak() * 6.283, luar = i < N * .62, awal = new V3(r * Math.cos(a), r * Math.sin(a), .285 + .012 * acak());
    // urutan jatuh: tanah di sisi miring keluar lebih dulu
    const gs = Math.sqrt(-2 * Math.log(1 - acak() * .985)) * .42, b = acak() * 6.283, x = gs * Math.cos(b) * .44, y = gs * Math.sin(b) * .32, c = Math.cos(ARAH), s = Math.sin(ARAH);
    D.push({ awal, luar, uk: .006 + .027 * acak() ** 2.6, tuju: luar ? new V3(1.10 + x * c - y * s, .43 + x * s + y * c, .012 + .05 * acak() * Math.exp(-gs * gs * 3)) : sisa(), mulai: .40 + .34 * acak() + .10 * (awal.x + .335) / .67, lama: .26 + .14 * acak(), pu: new THREE.Euler(acak() * 6, acak() * 6, acak() * 6), q: new THREE.Quaternion(), sb: new V3(acak() - .5, acak() - .5, acak() - .5).normalize(), kel: 3 + 6 * acak() });
    D[i].q.setFromEuler(D[i].pu);
  }
  // saat memudar, sisi belakang tidak boleh tembus: kedalamannya digambar lebih dulu
  const dulu = [pot, isi, gumpal].map((o, i) => { const m = o.material.clone(); m.uniforms = o.material.uniforms; m.colorWrite = false; const d = o === gumpal ? new THREE.InstancedMesh(bola, m, N) : new THREE.Mesh(o.geometry, m); if (o === gumpal) d.instanceMatrix = o.instanceMatrix; d.visible = false; return pasang(d, 21.2 + i * .1); });
  const mz = new M4(), my = new M4(), p0 = new V3(), p1 = new V3(), sk = new V3(), q0 = new THREE.Quaternion(), mI = new M4();

  // s: 0 berdiri, 1 sudah rebah
  function sikap(s) {
    const f = halus(jepit(s) ** 1.35), a = REBAH * f, si = Math.sin(a), co = Math.cos(a), j = halus(f, .05, 1);
    const terendah = Math.min(...[[.26, -.42], [.285, -.40], [.436, .35]].map(([r, z]) => -r * Math.abs(si) + z * co));            // pot selalu bertumpu di meja
    p0.set(AWAL.x + (AKHIR.x - AWAL.x) * j, AWAL.y + (AKHIR.y - AWAL.y) * j, -terendah + (AKHIR.z - .4702) * j);
    u.pose.value.makeTranslation(p0).multiply(mz.makeRotationZ(ARAH)).multiply(my.makeRotationY(-a)); u.alas.value.set(p0.x, p0.y, 1 - .5 * f); tanahU.turun.value = halus(s, .46, .86);
    D.forEach((d, i) => {
      const w = jepit((s - d.mulai) / d.lama), e = d.luar ? w * (2 - w) * .35 + w * .65 : w * w * (3 - 2 * w);
      if (d.luar) {
        p0.copy(d.awal); p0.z -= .1 * tanahU.turun.value * (w <= 0 ? 1 : 0); p0.applyMatrix4(u.pose.value); if (w > 0) { d.dari ??= p0.clone(); p1.copy(d.dari).lerp(d.tuju, e); p1.z = d.dari.z * (1 - w * w) + d.tuju.z * w * w; p0.copy(p1); } else d.dari = null;
      } else { p0.copy(d.awal).lerp(p1.copy(d.tuju), e).applyMatrix4(u.pose.value); }
      q0.setFromAxisAngle(d.sb, w * d.kel).multiply(d.q); const r = d.uk * (d.luar ? 1 - halus(s, .94, 1.12) : 1); gumpal.setMatrixAt(i, mI.compose(p0, q0, sk.setScalar(Math.max(r, 1e-5))));
    }); gumpal.instanceMatrix.needsUpdate = true;
  }
  const R = { grup, u, s: 0, tunggu: 0, selesai: false, tumpah: 0, utuh: 0,
    // siap: pot sudah sampai di tempatnya; dorong: kursor menyentuh atau halaman digulir
    langkah(dt, siap, dorong, langsung) {
      if (R.selesai) return; if (langsung) { R.selesai = true; R.tumpah = R.utuh = 1; grup.visible = false; return; }
      if (siap) R.tunggu += dt; if (R.s > 0 || R.tunggu > 1.15 || (siap && dorong)) R.s += dt / 1.30;
      sikap(R.s); R.tumpah = halus(R.s, .55, 1.04); R.utuh = halus(R.s, 1.02, 1.20); const ada = 1 - halus(R.s, 1.20, 1.42); u.ada.value = ada; bayang.visible = kaki.visible = R.utuh < 1; for (const d of dulu) d.visible = ada < 1; grup.visible = ada > 0; if (ada <= 0) R.selesai = true;
    },
    buang() { for (const o of [kaki, bayang, pot, isi, gumpal, ...dulu]) { o.geometry.dispose(); o.material.dispose(); } grup.removeFromParent(); } };
  sikap(0); return R;
}
