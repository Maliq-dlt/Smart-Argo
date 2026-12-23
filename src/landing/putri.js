import * as T from 'three'

async function ambil(alamat) {
  const hasil = await fetch(alamat)
  if (!hasil.ok) throw Error(`${alamat} HTTP ${hasil.status}`)
  return hasil
}

function lingkungan(data) {
  const sumber = new Uint16Array(data), hasil = new Uint16Array(256 * 128 * 4)
  for (let j = 0; j < 128; j++) {
    const lintang = ((j + .5) / 128 - .5) * Math.PI
    for (let i = 0; i < 256; i++) {
      const bujur = ((i + .5) / 256 - .5) * 2 * Math.PI
      const x = Math.cos(lintang) * Math.cos(bujur), y = Math.sin(lintang)
      const z = Math.cos(lintang) * Math.sin(bujur)
      // Studio Blender, +Y menjauh dari kamera dan +Z ke atas.
      const u = Math.floor((.5 + Math.atan2(x, y) / (2 * Math.PI)) * 256) % 256
      const v = Math.floor((.5 - Math.asin(z) / Math.PI) * 128)
      for (let k = 0; k < 4; k++) hasil[(j * 256 + i) * 4 + k] = sumber[(v * 256 + u) * 4 + k]
    }
  }
  const peta = new T.DataTexture(hasil, 256, 128, T.RGBAFormat, T.HalfFloatType)
  peta.mapping = T.EquirectangularReflectionMapping
  peta.minFilter = peta.magFilter = T.LinearFilter
  peta.needsUpdate = true
  return peta
}

function halus(t) {
  t = Math.max(0, Math.min(1, t))
  return t * t * (3 - 2 * t)
}

export async function buatPutri(renderer, dasar) {
  const [data, biner, studio] = await Promise.all([
    ambil(new URL('putri.json', dasar)).then(r => r.json()),
    ambil(new URL('putri.bin', dasar)).then(r => r.arrayBuffer()),
    ambil(new URL('studio.bin', dasar)).then(r => r.arrayBuffer())
  ])
  function baca(nama) {
    const { mulai, jumlah, jenis } = data.isi[nama]
    const Larik = jenis === 'uint32' ? Uint32Array : Float32Array
    return new Larik(biner, mulai, jumlah)
  }

  const adegan = new T.Scene()
  const kamera = new T.PerspectiveCamera(data.kamera.fov_vertikal_derajat, 1, .1, 30)
  kamera.matrixAutoUpdate = false
  kamera.matrix.fromArray(data.kamera.matriks)
  kamera.updateMatrixWorld(true)
  adegan.environment = lingkungan(studio)

  const { tangkai, sirip, jumlah_daun: jumlah } = data, banyak = tangkai.length
  const penuh = T.MathUtils.degToRad(data.lipat_penuh_derajat)
  // Engsel 0..4 tangkai, lalu tiap jari daun. poros = titik engsel dan lengkung per satuan panjang.
  const sendi = Array.from({ length: banyak + sirip.length }, () => new T.Matrix4())
  const poros = [...tangkai, ...sirip].map(x => new T.Vector4(...x.pangkal, 0))
  const lapisSendi = [...tangkai, ...sirip.map(x => tangkai[x.tangkai])].map(x => x.belakang)
  const lapis = { value: 0 }
  const nomor = baca('daun_sirip'), urut = baca('daun_urut')
  const matriks = baca('daun_matriks')
  if (matriks.length !== 16 * jumlah || nomor.length !== jumlah || urut.length !== jumlah)
    throw Error('Jumlah penempatan anak daun tidak sesuai indeks')
  const lipat = new Float32Array(jumlah)
  const sentuhan = new Float32Array(jumlah)   // lipatan karena disentuh; lipat = gabungan dengan kuncup saat muncul
  const atribut = new T.InstancedBufferAttribute(lipat, 1).setUsage(T.DynamicDrawUsage)

  function bentuk(nama) {
    const geometri = new T.BufferGeometry()
    geometri.setAttribute('position', new T.BufferAttribute(baca(nama + '_titik'), 3))
    geometri.setAttribute('color', new T.BufferAttribute(baca(nama + '_warna'), 3))
    geometri.setIndex(new T.BufferAttribute(baca(nama + '_segitiga'), 1))
    geometri.computeVertexNormals()
    return geometri
  }

  const pewarna = 'const vec3 warnaTembus = vec3(1., .85, .35);'
  function bahan(daun) {
    const bahan = new T.MeshPhysicalMaterial({
      vertexColors: true, roughness: daun ? .48 : .55, side: daun ? T.DoubleSide : T.FrontSide
    })
    bahan.customProgramCacheKey = () => daun ? 'daun' : 'badan'
    bahan.onBeforeCompile = program => {
      Object.assign(program.uniforms, { sendi: { value: sendi }, poros: { value: poros }, lapisSendi: { value: lapisSendi }, lapis })
      program.vertexShader = `
        uniform mat4 sendi[${sendi.length}];
        uniform vec4 poros[${sendi.length}];
        uniform float lapisSendi[${sendi.length}], lapis;
        attribute float nomorSendi;
        ${daun ? 'attribute float lipat;' : ''}
        mat3 putarY(float a) { float c = cos(a), s = sin(a); return mat3(c, 0., -s, 0., 1., 0., s, 0., c); }
      ` + program.vertexShader
        .replace('#include <beginnormal_vertex>', `
          #include <beginnormal_vertex>
          int ke = int(nomorSendi + .5);
          vec4 q = poros[ke];
          ${daun ? `
            float sudut = lipat * ${penuh};
            float c = cos(sudut), s = sin(sudut);
            mat2 tekuk = mat2(c, s, -s, c);
            objectNormal.yz = tekuk * objectNormal.yz;
            vec3 lengan = instanceMatrix[3].xyz - q.xyz;
            float a = q.w * length(lengan);
            mat3 hadap = putarY(a * 1.9) * mat3(instanceMatrix);
            mat4 letakDaun = sendi[ke] * mat4(vec4(hadap[0], 0.), vec4(hadap[1], 0.), vec4(hadap[2], 0.), vec4(q.xyz + putarY(a) * lengan, 1.));
            #define instanceMatrix letakDaun
          ` : `
            vec3 lengan = position - q.xyz;
            float a = q.w * length(lengan);
            objectNormal = mat3(sendi[ke]) * putarY(a * 1.9) * objectNormal;`}`)
        .replace('#include <begin_vertex>', `
          #include <begin_vertex>
          ${daun ? 'transformed.yz = tekuk * transformed.yz;' : 'transformed = (sendi[ke] * vec4(q.xyz + putarY(a) * lengan, 1.)).xyz;'}`)
        .replace('#include <project_vertex>', `
          #include <project_vertex>
          if (abs(lapisSendi[ke] - lapis) > .5) gl_Position = vec4(2., 2., 2., 1.);   // sebagian daun digambar di belakang Tane, sebagian di depan`)
      program.fragmentShader = pewarna + '\n' + program.fragmentShader
        .replace('#include <opaque_fragment>', `
          ${daun ? `outgoingLight += .35 * RECIPROCAL_PI * getIBLIrradiance(-normal)
            * diffuseColor.rgb * warnaTembus;` : ''}
          outgoingLight *= mix(.10, 1.12, smoothstep(-1.25, .95, -vViewPosition.x + .25 * vViewPosition.y * -1.));   // cahaya satu arah dari kanan, sisi kiri tenggelam
          gl_FragColor = vec4(outgoingLight / (1. + max(outgoingLight.r, max(outgoingLight.g, outgoingLight.b))), 1.);
          ${daun ? '' : 'gl_FragColor *= smoothstep(-1.42, -.98, -vViewPosition.y);   // pangkal batang larut ke gelap, tidak terpotong'}`)
        .replace('#include <tonemapping_fragment>', '')
        .replace('#include <colorspace_fragment>', '')
    }
    return bahan
  }

  const badan = bentuk('badan'), daun = bentuk('daun')
  badan.setAttribute('nomorSendi', new T.BufferAttribute(baca('badan_sendi'), 1))
  daun.setAttribute('nomorSendi', new T.InstancedBufferAttribute(nomor.map(i => banyak + i), 1))
  daun.setAttribute('lipat', atribut)
  const rumpun = new T.InstancedMesh(daun, bahan(true), jumlah)
  rumpun.instanceMatrix.array.set(matriks)
  const rangka = new T.Mesh(badan, bahan(false))
  rangka.frustumCulled = rumpun.frustumCulled = false
  adegan.add(rangka, rumpun)

  daun.computeBoundingBox()
  const tengah = daun.boundingBox.getCenter(new T.Vector3())
  const titik = new T.Vector3(), lengan = new T.Vector3(), arahDaun = new T.Matrix4(), bantu = new T.Matrix4(), Y = new T.Vector3(0, 1, 0)
  function proyeksi(i) {   // sama dengan hitungan di shader
    const ke = banyak + nomor[i], q = poros[ke], sudut = lipat[i] * penuh, c = Math.cos(sudut), s = Math.sin(sudut)
    arahDaun.fromArray(matriks, i * 16)
    lengan.setFromMatrixPosition(arahDaun).sub(titik.set(q.x, q.y, q.z))
    const a = q.w * lengan.length()
    arahDaun.setPosition(0, 0, 0)
    titik.set(tengah.x, tengah.y * c - tengah.z * s, tengah.y * s + tengah.z * c).applyMatrix4(arahDaun).applyAxisAngle(Y, a * 1.9)
    lengan.applyAxisAngle(Y, a)
    titik.x += q.x + lengan.x; titik.y += q.y + lengan.y; titik.z += q.z + lengan.z
    return titik.applyMatrix4(sendi[ke]).project(kamera)
  }

  const ukuran = renderer.getSize(new T.Vector2())
  const fokus = kamera.projectionMatrix.elements[5]
  kamera.aspect = 0
  function bingkai(aspek) {
    renderer.getSize(ukuran)
    if (kamera.aspect === aspek) return
    kamera.aspect = aspek
    const tegak = aspek < .8, skala = tegak ? .64 : 1, m = kamera.projectionMatrix.elements
    m[0] = fokus * skala / aspek
    m[5] = fokus * skala
    m[9] = tegak ? -.05 : 0
    kamera.projectionMatrixInverse.copy(kamera.projectionMatrix).invert()
  }

  // Alur seperti tangan: naik masih menguncup, jari merentang dan daun membuka, lalu condong seolah mau menangkap Tane.
  const TUNDA = [0, .10, .16, .05, .20], pusatPutar = new T.Vector3()
  const engsel = (m, p, sumbu, sudut) => {
    m.makeRotationAxis(sumbu, sudut)
    pusatPutar.fromArray(p).applyMatrix4(m)
    return m.setPosition(p[0] - pusatPutar.x, p[1] - pusatPutar.y, p[2] - pusatPutar.z)
  }
  const sumbuJari = sirip.map(x => new T.Vector3().fromArray(x.sumbu))
  let waktu = 0
  function pose(q, lepas, dt, diam) {
    if (!diam) waktu += dt
    const hidup = diam ? 0 : 1
    for (let i = 0; i < banyak; i++) {
      const x = tangkai[i], w = q - TUNDA[i], naik = halus((w - .20) / .62) * (1 - halus((lepas - .22 - TUNDA[i] * .8) / .60)), raih = halus((w - 1.08) / .56) * (1 - halus(lepas / .42))
      engsel(sendi[i], x.pangkal, Y, x.dalam * (-.17 * (1 - raih) - .20 * (1 - naik) - sudutTangkai[i] + hidup * (.012 + .012 * raih) * Math.sin(waktu * .62 + i * 1.3)))
      sendi[i].elements[14] -= (1 - naik) * 2
    }
    for (let i = 0; i < sirip.length; i++) {
      const x = sirip[i], t = tangkai[x.tangkai], w = q - TUNDA[x.tangkai] - (i % 4) * .035
      const buka = halus((w - .56) / .56) * (1 - halus((lepas - .30) / .45)), raih = halus((w - 1.10) / .56) * (1 - halus(lepas / .42))
      engsel(bantu, x.pangkal, sumbuJari[i], -x.h * .93 * (1 - buka))
      sendi[banyak + i].multiplyMatrices(sendi[x.tangkai], bantu)
      poros[banyak + i].w = t.dalam * (-.30 * buka * (1 - raih) + .34 * raih + hidup * (.03 + .06 * raih) * Math.sin(waktu * .74 + x.tangkai * .8 + (i % 4) * .5)) / x.panjang
    }
  }

  function letak(i) {
    proyeksi(i)
    return [(1 + titik.x) * ukuran.x / 2, (1 - titik.y) * ukuran.y / 2]
  }

  const sudutTangkai = new Float32Array(tangkai.length)
  const turun = T.MathUtils.degToRad(8)
  const batas = T.MathUtils.degToRad(5.999) / penuh // Sisakan toleransi pembulatan Float32.
  const mulai = new Float64Array(jumlah).fill(Infinity), awal = new Float32Array(jumlah)
  for (const batang of tangkai) {
    batang.tertutup = batang.jumlah = batang.tujuan = batang.awal = batang.mulai = 0
  }
  for (const ruas of sirip) {
    ruas.anggota = []
    ruas.buka = -Infinity
    ruas.akhir = 0
    ruas.sisa = false
  }
  for (let i = 0; i < jumlah; i++) {
    const ruas = sirip[nomor[i]]
    ruas.anggota.push(i)
    ruas.akhir = Math.max(ruas.akhir, urut[i])
    tangkai[ruas.tangkai].jumlah++
  }

  let kini = 0, laluX = NaN, laluY = NaN, sambung = false
  function sentuh(x, y, dx, dy) {
    const panjang2 = dx * dx + dy * dy
    for (let i = 0; i < jumlah; i++) {
      proyeksi(i)
      let a = (1 + titik.x) * ukuran.x / 2 - x
      let b = (1 - titik.y) * ukuran.y / 2 - y
      const t = panjang2 ? T.MathUtils.clamp((a * dx + b * dy) / panjang2, 0, 1) : 0
      a -= dx * t
      b -= dy * t
      if (a * a + b * b >= 24 * 24) continue

      const ruas = sirip[nomor[i]]
      for (let n = 0; n < ruas.anggota.length; n++) {
        const j = ruas.anggota[n]
        const tiba = kini + Math.abs(urut[i] - urut[j]) * 28
        if (kini >= ruas.buka || tiba < mulai[j]) {
          awal[j] = sentuhan[j]
          mulai[j] = tiba
        }
      }
      ruas.buka = kini + 2200
    }
  }

  function perbarui(dt, k, aspek) {
    kini += dt * 1000
    bingkai(aspek)
    const x = k.jari.x, y = k.jari.y, langsung = k.diam
    const aktif = k.alur > .95 && k.lepas < .1 && (k.sentuh || k.ketuk)
    if (aktif && (k.ketuk || x !== laluX || y !== laluY)) {
      sentuh((1 + x) * ukuran.x / 2, (1 + y) * ukuran.y / 2,
        sambung ? (laluX - x) * ukuran.x / 2 : 0, sambung ? (laluY - y) * ukuran.y / 2 : 0)
    }
    sambung = aktif && k.sentuh
    laluX = k.sentuh ? x : NaN
    laluY = k.sentuh ? y : NaN

    let berubah = false
    for (let k = 0; k < tangkai.length; k++) tangkai[k].tertutup = 0
    for (let i = 0; i < jumlah; i++) {
      const ruas = sirip[nomor[i]]
      if (ruas.buka === -Infinity) continue
      const buka = ruas.buka + (ruas.akhir - urut[i]) * 28
      let nilai
      if (langsung) nilai = kini < ruas.buka ? 1 : 0
      else if (kini >= buka) nilai = 1 - halus((kini - buka) / 2600)
      else {
        const t = Math.max(0, Math.min(1, (kini - mulai[i]) / 420))
        nilai = 1 - (1 - awal[i]) * (1 - t) ** 3
      }
      const lama = sentuhan[i]
      sentuhan[i] = langsung ? nilai : T.MathUtils.clamp(nilai, lama - batas, lama + batas)
      tangkai[ruas.tangkai].tertutup += sentuhan[i]
      if (sentuhan[i] || kini < ruas.buka) ruas.sisa = true
    }
    for (let i = 0; i < sirip.length; i++) {
      const ruas = sirip[i]
      if (!ruas.sisa) ruas.buka = -Infinity
      ruas.sisa = false
    }
    for (let i = 0; i < jumlah; i++) {   // membuka dari pangkal ke ujung jari
      const ruas = sirip[nomor[i]], kuncup = 1 - halus((k.alur - TUNDA[ruas.tangkai] - .66 - .26 * (1 - urut[i] / ruas.akhir)) / .34)
      const nilai = Math.max(kuncup, sentuhan[i], halus((k.lepas - .14 - .12 * urut[i] / ruas.akhir) / .40))
      if (nilai !== lipat[i]) { lipat[i] = nilai; berubah = true }
    }
    if (berubah) atribut.needsUpdate = true
    for (let n = 0; n < banyak; n++) {
      const batang = tangkai[n]
      const tujuan = !langsung && batang.tertutup > batang.jumlah / 2 ? turun : 0
      if (tujuan !== batang.tujuan) {
        batang.awal = sudutTangkai[n]
        batang.tujuan = tujuan
        batang.mulai = kini
      }
      const t = langsung ? 1 : halus((kini - batang.mulai) / 900)
      sudutTangkai[n] = batang.awal * (1 - t) + tujuan * t   // tersentuh: tangkainya mundur menjauhi Tane
    }
    pose(k.alur, k.lepas, dt, langsung)
  }
  function gambar(bagian) {
    lapis.value = bagian
    renderer.render(adegan, kamera)
  }

  function buang() {
    for (const bagian of adegan.children) {
      bagian.geometry.dispose()
      bagian.material.dispose()
    }
    rumpun.dispose()
    adegan.environment.dispose()
    adegan.clear()
  }
  return { gambar, perbarui, letak, lipat, sudutTangkai, buang }
}
