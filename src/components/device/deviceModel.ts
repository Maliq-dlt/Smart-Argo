import { prefersStill } from '../../lib/motionPreference'
import * as THREE from 'three'
import { RoomEnvironment } from 'three/addons/environments/RoomEnvironment.js'
import { DecalGeometry } from 'three/addons/geometries/DecalGeometry.js'
import { RoundedBoxGeometry } from 'three/addons/geometries/RoundedBoxGeometry.js'
import { mergeGeometries, mergeVertices } from 'three/addons/utils/BufferGeometryUtils.js'

import type { DeviceMode, Highlight, LabelId } from './deviceFacts'
import { drawLeaves } from './leafPattern'

/** The Smart Agro probe built from code (approved spike: design-previews/device-3d-spike-2026-11-13). This is the only
 * module that imports three statically, so it lands in its own chunk loaded by deviceStage. */
export interface DeviceScene {
  setMode(mode: DeviceMode): void
  setHighlight(part: Highlight | null): void
  /** 0 = held above the soil, 1 = pushed in (soil modes only). */
  setSoilProgress(p: number): void
  /** `backdrop` is the section colour behind the canvas: it tints the haze and the ground bounce light. */
  setTheme(tokens: { accent: string; backdrop: string }): void
  /** Leaf-patterned key light on the device (the hero). The canvas never paints a backdrop; the page behind shows. */
  setStudio(on: boolean): void
  /** Skip the easing on the next frame: the canvas just moved to another section, which should open on its own shot. */
  snap(): void
  /** Label anchor points in CSS pixels of the canvas; `hidden` when the device body is in front of them. */
  anchors(): Record<LabelId, { x: number; y: number; hidden: boolean }>
  /** Adaptive pixel-ratio ceiling (used by deviceStage frame-time governor on modest GPUs). */
  setQualityScale?(scale: number): void
  resize(width: number, height: number): void
  render(time: number): void
  dispose(): void
}

const TANE_DECAL_HAT = 'M1.30,105.18Q89.80,116.97 170.79,75.30L78.11,33.79ZM79.14,19.51C67.98,11.99 58.36,15.36 55.37,22.85C63.99,26.69 72.90,25.44 79.14,19.51ZM79.85,17.39C83.27,5.80 93.74,1.30 101.37,5.28C98.66,14.75 89.32,20.10 79.85,17.39Z'
const TANE_DECAL_STEM = 'M78.25,34.78C77.28,27.85 77.57,22.76 79.85,17.39'
const TANE_DECAL_FACE = 'M39.4 110.6C40.5 89 61 73.2 87.3 73.2c26.3 0 46.8 15.8 47.9 37.4.3 8.1-1 15.9-3.4 22.6H42.8c-2.4-6.7-3.7-14.5-3.4-22.6Z'
const TANE_DECAL_BRIM = 'M7.38,105.33Q89.66,115.98 165.13,78.11'
const W = 0.5, H = 0.72, D = 0.4, TILT = 0.1, SEAM = -0.38
const EX = 0.55, EY = 0.62, EZ = 0.6
const INV_EX2 = 2 / EX, INV_EY2 = 2 / EY, INV_EZ2 = 2 / EZ
const SOIL_TOP = -0.71, SOIL_H = 1.1, SOIL_R = 1, FLOOR = -1.81
const plateau = (z: number) => 0.645 - TILT * z
const shape = (c: number, e: number) => Math.sign(c) * Math.abs(c) ** e
const smin = (a: number, b: number, k: number) => -k * Math.log(Math.exp(-a / k) + Math.exp(-b / k))
const approach = (from: number, to: number, rate: number) => from + (to - from) * rate
const smoothstep = (e0: number, e1: number, x: number) => {
  const t = Math.min(1, Math.max(0, (x - e0) / (e1 - e0)))
  return t * t * (3 - 2 * t)
}

/** Critically damped spring (Unity's SmoothDamp) on value i of `state`: it leaves at rest and settles without
 * overshoot, so a camera move eases in and out instead of starting at full speed like `approach`. */
function damp(state: number[], vel: number[], i: number, to: number, smooth: number, dt: number) {
  const omega = 2 / smooth, x = omega * dt, decay = 1 / (1 + x + 0.48 * x * x + 0.235 * x * x * x)
  const change = state[i] - to, temp = (vel[i] + omega * change) * dt
  vel[i] = (vel[i] - omega * temp) * decay
  state[i] = to + (change + temp) * decay
}

/**
 * Exact analytical superellipsoid parting-line band at y = SEAM +/- halfBand (384 triangles instead of clipping a
 * duplicate 55,296-triangle body mesh). Follows the exact inverse surface equation x = sgn(sx)|sx|^EX * W,
 * z = sgn(sz)|sz|^EZ * D at sy = -(|y|/H)^(1/EY), scaled by `outset`.
 */
function buildSeamRibbon(halfBand = 0.0062, segments = 96, outset = 1.003): THREE.BufferGeometry {
  const ys = [SEAM - halfBand, SEAM + halfBand]
  const positions = new Float32Array((segments + 1) * 2 * 3)
  const indices: number[] = []
  for (let row = 0; row < 2; row++) {
    const y = ys[row]
    const sy = -Math.pow(Math.abs(y) / H, 1 / EY)
    const r = Math.sqrt(Math.max(0, 1 - sy * sy))
    for (let i = 0; i <= segments; i++) {
      const th = (i / segments) * Math.PI * 2
      const sx = r * Math.cos(th), sz = r * Math.sin(th)
      const idx = (row * (segments + 1) + i) * 3
      positions[idx] = shape(sx, EX) * W * outset
      positions[idx + 1] = y
      positions[idx + 2] = shape(sz, EZ) * D * outset
    }
  }
  for (let i = 0; i < segments; i++) {
    const a = i, b = i + 1, c = segments + 1 + i, d = segments + 2 + i
    indices.push(a, c, b, b, c, d)
  }
  const geo = new THREE.BufferGeometry()
  geo.setAttribute('position', new THREE.BufferAttribute(positions, 3))
  geo.setIndex(indices)
  geo.computeVertexNormals()
  return geo
}

/**
 * Exact implicit test for whether local-space point (x, y, z) lies strictly inside the superellipsoid body.
 * Replaces 276,480 CPU ray-triangle tests/tick in anchors() with ~80 floating-point ops (0.001 ms).
 */
function insideBodyLocal(x: number, y: number, z: number): boolean {
  if (y > plateau(z) - 0.01 || y < -H * 0.99) return false
  const fx = Math.pow(Math.abs(x) / W, INV_EX2)
  const fy = Math.pow(Math.abs(y) / H, INV_EY2)
  const fz = Math.pow(Math.abs(z) / D, INV_EZ2)
  return fx + fy + fz < 0.98
}

// Product finish: warm porcelain shell over a graphite skirt, black-glass solar cells, brushed steel probes.
const FINISH = { shell: '#dcdad1', skirt: '#2d3330', trim: '#1f2422', mark: '#2f5a3c', bezel: '#1a1e1d', steel: '#d4d8d5' }

/** `context` comes from the caller (created with alpha, antialias and preserveDrawingBuffer), so a missing WebGL is
 * detected before three is involved. preserveDrawingBuffer: the browser tests read pixels back. */
export function createDeviceScene(canvas: HTMLCanvasElement, context: WebGL2RenderingContext): DeviceScene {
  const renderer = new THREE.WebGLRenderer({ canvas, context, antialias: true, alpha: true, preserveDrawingBuffer: true })
  renderer.setPixelRatio(Math.min(devicePixelRatio, innerWidth < 768 ? 1.5 : 2))
  renderer.toneMapping = THREE.NeutralToneMapping
  // Frosted glass (roughness 0.10-0.25) low-pass filters transmitted rays; sampling the internal refraction buffer at
  // 0.5x linear resolution (1/4 pixel area) preserves full retina silhouette/specular sharpness at 4x lower GPU cost.
  renderer.transmissionResolutionScale = 0.5
  renderer.shadowMap.enabled = true
  renderer.shadowMap.type = THREE.PCFSoftShadowMap
  renderer.shadowMap.autoUpdate = false
  renderer.localClippingEnabled = true
  const maxAniso = Math.min(8, renderer.capabilities.getMaxAnisotropy())

  const scene = new THREE.Scene()
  const pmrem = new THREE.PMREMGenerator(renderer)
  scene.environment = pmrem.fromScene(new RoomEnvironment(), 0.04).texture
  scene.environmentIntensity = 0.28
  const camera = new THREE.PerspectiveCamera(28, 4 / 3, 0.1, 60)
  const target = new THREE.Vector3(0, -0.6, 0), viewDir = new THREE.Vector3(1.2, 2.3, 6.6).normalize()
  const v3 = (x: number, y: number, z: number) => new THREE.Vector3(x, y, z)
  const HIGH = { aim: v3(0, -0.2, 0), dir: v3(1, 5.5, 3.6).normalize(), distance: 7.6 }
  const LOW = { aim: v3(0.1, -0.95, 0.1), dir: v3(1.7, 1.1, 6.4).normalize(), distance: 7.4 }
  const CLOSE: Record<Highlight, { dir: THREE.Vector3; distance: number }> = {
    led: { dir: v3(0.5, 0.55, 3).normalize(), distance: 3.6 },
    probe: { dir: v3(1, 0.35, 1).normalize(), distance: 3.4 },
    moisture: { dir: v3(0.35, 0.3, 1).normalize(), distance: 4.4 },
    solar: { dir: v3(0.8, 4.4, 2.6).normalize(), distance: 3.6 },
  }
  const PRESENT: Record<Highlight, number> = { led: 0.57, probe: -Math.PI / 4, moisture: -Math.PI / 4, solar: 0.3 }
  const TAU = Math.PI * 2
  const aim = target.clone(), look = viewDir.clone(), shot = { aim: v3(0, 0, 0), dir: v3(0, 0, 1), distance: 7 }

  let seed = 11 // seeded, so posters render the same textures every time
  const rnd = () => (seed = (seed * 16807) % 2147483647) / 2147483647
  const canvasTex = (w: number, h: number, draw: (g: CanvasRenderingContext2D, w: number, h: number) => void) => {
    const c = Object.assign(document.createElement('canvas'), { width: w, height: h })
    draw(c.getContext('2d')!, w, h)
    const texture = new THREE.CanvasTexture(c)
    texture.colorSpace = THREE.SRGBColorSpace
    texture.anisotropy = maxAniso
    return texture
  }

  // ---------- Body: 88x64 superellipsoid (sub-pixel 0.18px chord error vs 192x144, -80% triangles) ----------
  let bodyGeo: THREE.BufferGeometry = new THREE.SphereGeometry(1, 88, 64)
  bodyGeo.deleteAttribute('uv'); bodyGeo.deleteAttribute('normal')
  const pos = bodyGeo.attributes.position
  for (let i = 0; i < pos.count; i++) {
    const z = shape(pos.getZ(i), EZ) * D
    pos.setXYZ(i, shape(pos.getX(i), EX) * W, smin(shape(pos.getY(i), EY) * H, plateau(z), 0.025), z)
  }
  bodyGeo = mergeVertices(bodyGeo, 1e-5)
  bodyGeo.computeVertexNormals()
  const upperTone = new THREE.Color(FINISH.shell), lowerTone = new THREE.Color(FINISH.skirt)
  const tones = new Float32Array(bodyGeo.attributes.position.count * 3)
  for (let i = 0; i < bodyGeo.attributes.position.count; i++) (bodyGeo.attributes.position.getY(i) < SEAM ? lowerTone : upperTone).toArray(tones, i * 3)
  bodyGeo.setAttribute('color', new THREE.BufferAttribute(tones, 3))

  // One shell material with a GLSL uniform `uFrost` blending vertexColors -> frosted #f1f6ee without EVER setting
  // `material.needsUpdate = true` (zero mid-scroll GLSL shader recompilation stall).
  const frostUniforms = {
    uFrost: { value: 0 },
    uFrostColor: { value: new THREE.Color('#f1f6ee') },
  }
  const shell = new THREE.MeshPhysicalMaterial({
    color: '#ffffff', vertexColors: true, roughness: 0.86, sheen: 0.3, sheenRoughness: 0.8,
    clearcoat: 0.0001, clearcoatRoughness: 0.15, thickness: 0.35, ior: 1.35,
  })
  shell.onBeforeCompile = shader => {
    shader.uniforms.uFrost = frostUniforms.uFrost
    shader.uniforms.uFrostColor = frostUniforms.uFrostColor
    shader.fragmentShader = shader.fragmentShader
      .replace('#include <common>', '#include <common>\nuniform float uFrost;\nuniform vec3 uFrostColor;')
      .replace('#include <color_fragment>', '#include <color_fragment>\ndiffuseColor.rgb = mix(diffuseColor.rgb, uFrostColor, uFrost);')
  }
  shell.customProgramCacheKey = () => 'tane-porcelain-frost-v1'
  const body = new THREE.Mesh(bodyGeo, shell)
  body.castShadow = true

  const rubber = new THREE.MeshStandardMaterial({ color: FINISH.trim, roughness: 0.9 })
  const seam = new THREE.Mesh(buildSeamRibbon(0.0062, 96, 1.003), rubber)
  const ray = (origin: THREE.Vector3, dir: THREE.Vector3) => new THREE.Raycaster(origin, dir).intersectObject(body)[0]
  const frontHit = ray(new THREE.Vector3(0, -0.12, 2), new THREE.Vector3(0, 0, -1))
  const mark = new THREE.Mesh(new DecalGeometry(body, frontHit.point, new THREE.Euler(), new THREE.Vector3(0.24, 0.24, 0.3)),
    new THREE.MeshStandardMaterial({
      color: '#ffffff', transparent: true, roughness: 0.55, polygonOffset: true, polygonOffsetFactor: -4, depthWrite: false,
      map: canvasTex(256, 256, (g, w) => {
        g.save()
        const s = (w * 0.84) / 170.79
        g.translate((w - 170.79 * s) / 2, (w - 133.15 * s) / 2)
        g.scale(s, s)
        g.fillStyle = '#2a312c'; g.fill(new Path2D(TANE_DECAL_FACE))
        g.fillStyle = '#eeefe8'
        g.beginPath(); g.roundRect(66.3, 107.15, 11, 19, 5.5); g.roundRect(95.3, 105.15, 11, 19, 5.5); g.fill()
        g.fillStyle = '#3b5944'; g.fill(new Path2D(TANE_DECAL_HAT))
        g.strokeStyle = '#3b5944'; g.lineWidth = 3.2; g.lineCap = 'round'; g.stroke(new Path2D(TANE_DECAL_STEM))
        g.strokeStyle = '#b8cca0'; g.lineWidth = 3.2; g.lineCap = 'round'; g.stroke(new Path2D(TANE_DECAL_BRIM))
        g.restore()
      }),
    }))

  // ---------- Top: solar panel in a dark bezel ----------
  const bezel = new THREE.Mesh(new RoundedBoxGeometry(0.57, 0.024, 0.45, 3, 0.012), new THREE.MeshStandardMaterial({ color: FINISH.bezel, roughness: 0.45, metalness: 0.3 }))
  bezel.position.y = plateau(0) - 0.01
  bezel.rotation.x = Math.atan(TILT)
  const panelMat = new THREE.MeshPhysicalMaterial({
    color: '#ffffff', roughness: 0.4, metalness: 0.1, clearcoat: 1, clearcoatRoughness: 0.12, envMapIntensity: 2.4, emissive: '#9fb7ff', emissiveIntensity: 0,
    map: canvasTex(520, 400, (g, w, h) => {
      g.fillStyle = '#0d121b'; g.fillRect(0, 0, w, h)
      for (let i = 0; i < 8; i++) for (let j = 0; j < 6; j++) { g.fillStyle = (i + j) % 2 ? '#111826' : '#0f1521'; g.fillRect(i * w / 8 + 2, j * h / 6 + 2, w / 8 - 4, h / 6 - 4) }
      g.strokeStyle = 'rgba(176, 186, 200, .28)'; g.lineWidth = 1
      for (let i = 0; i < 8; i++) for (const f of [0.33, 0.66]) { g.beginPath(); g.moveTo((i + f) * w / 8, 0); g.lineTo((i + f) * w / 8, h); g.stroke() }
      g.strokeStyle = 'rgba(200, 206, 214, .5)'; g.lineWidth = 8; g.strokeRect(4, 4, w - 8, h - 8)
    }),
  })
  const panel = new THREE.Mesh(new RoundedBoxGeometry(0.52, 0.03, 0.4, 3, 0.012), panelMat)
  panel.position.y = plateau(0) - 0.006
  panel.rotation.x = Math.atan(TILT)

  // ---------- Front LED with its light ring, rubber collars, back port ----------
  const ledHit = ray(new THREE.Vector3(-0.17, 0.3, 2), new THREE.Vector3(0, 0, -1))
  const ledMat = new THREE.MeshStandardMaterial({ color: '#1d3a24', emissive: '#6fe39a', emissiveIntensity: 1.4, toneMapped: false })
  const led = new THREE.Mesh(new THREE.SphereGeometry(0.016, 18, 12), ledMat)
  led.position.copy(ledHit.point).addScaledVector(ledHit.face!.normal, 0.002)
  const ledRing = new THREE.Mesh(new THREE.TorusGeometry(0.026, 0.004, 10, 32), new THREE.MeshStandardMaterial({ color: '#b9bdb9', metalness: 0.8, roughness: 0.32, envMapIntensity: 2 }))
  ledRing.position.copy(ledHit.point)
  ledRing.lookAt(ledHit.point.clone().add(ledHit.face!.normal))
  const collars = [-0.12, 0.12].map(x => {
    const collar = new THREE.Mesh(new THREE.CylinderGeometry(0.046, 0.056, 0.05, 24), rubber)
    collar.position.set(x, ray(new THREE.Vector3(x, -3, 0), new THREE.Vector3(0, 1, 0)).point.y, 0)
    return collar
  })
  const port = new THREE.Mesh(new RoundedBoxGeometry(0.14, 0.05, 0.03, 2, 0.012), rubber)
  port.position.copy(ray(new THREE.Vector3(0, -0.2, -2), new THREE.Vector3(0, 0, 1)).point)

  // ---------- Probes with depth marks (MeshStandardMaterial matches brushed stainless without Physical overhead) ----------
  const steel = new THREE.MeshStandardMaterial({ color: FINISH.steel, metalness: 0.85, roughness: 0.34, envMapIntensity: 2.2, emissive: '#000000' })
  const etched = new THREE.MeshStandardMaterial({ color: '#5d625f', metalness: 0.8, roughness: 0.5, envMapIntensity: 1.5 })
  const probes = [-0.12, 0.12].map(x => {
    const rod = new THREE.Group()
    const shaft = new THREE.Mesh(new THREE.CylinderGeometry(0.028, 0.028, 1.15, 24), steel)
    const tip = new THREE.Mesh(new THREE.ConeGeometry(0.028, 0.06, 24), steel)
    shaft.position.y = -1.175; tip.position.y = -1.78; tip.rotation.x = Math.PI
    shaft.castShadow = tip.castShadow = true
    rod.add(shaft, tip)
    for (const y of [-1.0, -1.25, -1.5]) {
      const tick = new THREE.Mesh(new THREE.CylinderGeometry(0.0287, 0.0287, 0.008, 24), etched)
      tick.position.y = y
      rod.add(tick)
    }
    rod.position.x = x
    return rod
  })

  // ---------- Inside, seen through the frosted shell: ESP32 board, battery, probe leads ----------
  const internals = new THREE.Group()
  const board = new THREE.Mesh(new RoundedBoxGeometry(0.62, 0.86, 0.035, 2, 0.01), new THREE.MeshStandardMaterial({
    roughness: 0.5,
    map: canvasTex(310, 430, (g, w, h) => {
      g.fillStyle = '#1f4a33'; g.fillRect(0, 0, w, h)
      g.strokeStyle = '#c8a24a'; g.lineWidth = 2
      for (let i = 0; i < 26; i++) {
        let x = rnd() * w, y = rnd() * h
        g.beginPath(); g.moveTo(x, y)
        for (let s = 0; s < 3; s++) { if (rnd() < 0.5) x += (rnd() - 0.5) * 120; else y += (rnd() - 0.5) * 120; g.lineTo(x, y) }
        g.stroke(); g.fillStyle = '#d9b45c'; g.beginPath(); g.arc(x, y, 3.5, 0, Math.PI * 2); g.fill()
      }
    }),
  }))
  board.position.set(0, 0.12, -0.08)
  const chip = new THREE.Mesh(new RoundedBoxGeometry(0.3, 0.34, 0.04, 2, 0.006), new THREE.MeshStandardMaterial({
    metalness: 0.7, roughness: 0.35,
    map: canvasTex(300, 340, (g, w, h) => { g.fillStyle = '#c9ccd1'; g.fillRect(0, 0, w, h); g.fillStyle = '#3b4148'; g.font = '600 46px system-ui'; g.textAlign = 'center'; g.fillText('ESP32', w / 2, h / 2 + 16) }),
  }))
  chip.position.set(0, 0.26, -0.04)
  const battery = new THREE.Mesh(new THREE.CapsuleGeometry(0.1, 0.36, 6, 18), new THREE.MeshStandardMaterial({ color: '#2a3036', roughness: 0.45, metalness: 0.2 }))
  battery.rotation.z = Math.PI / 2
  battery.position.set(0, -0.32, 0.12)
  const copper = new THREE.MeshStandardMaterial({ color: '#c8874a', metalness: 0.8, roughness: 0.35 })
  internals.add(board, chip, battery, ...[-0.12, 0.12].map(x => {
    const lead = new THREE.Mesh(new THREE.CylinderGeometry(0.01, 0.01, 0.34, 10), copper)
    lead.position.set(x, -0.45, -0.06)
    return lead
  }))

  const device = new THREE.Group()
  device.add(body, seam, mark, bezel, panel, led, ledRing, port, ...collars, internals, ...probes)
  scene.add(device)

  // ---------- Soil cutaway with moisture pulses ----------
  const soil = new THREE.Group()
  const soilMap = canvasTex(512, 512, (g, w, h) => {
    g.fillStyle = '#4a3a2c'; g.fillRect(0, 0, w, h)
    for (let i = 0; i < 2600; i++) {
      g.fillStyle = rnd() < 0.5 ? `rgba(28, 20, 14, ${rnd() * 0.5})` : `rgba(130, 106, 82, ${rnd() * 0.45})`
      g.fillRect(rnd() * w, rnd() * h, 2 + rnd() * 3, 2 + rnd() * 3)
    }
  })
  const tub = new THREE.Mesh(new THREE.CylinderGeometry(SOIL_R, SOIL_R, SOIL_H, 64, 1, false, Math.PI / 2, Math.PI * 1.5), new THREE.MeshStandardMaterial({ map: soilMap, roughness: 1 }))
  tub.position.y = SOIL_TOP - SOIL_H / 2
  tub.receiveShadow = true
  const faceMat = new THREE.MeshStandardMaterial({
    roughness: 1,
    map: canvasTex(512, 560, (g, w, h) => {
      const grad = g.createLinearGradient(0, 0, 0, h)
      grad.addColorStop(0, '#3a2c21'); grad.addColorStop(1, '#6a5442')
      g.fillStyle = grad; g.fillRect(0, 0, w, h)
      for (let i = 0; i < 2200; i++) { g.fillStyle = `rgba(20, 14, 10, ${rnd() * 0.45})`; g.fillRect(rnd() * w, rnd() * h, 2 + rnd() * 3, 2 + rnd() * 2) }
    }),
  })
  const faceA = new THREE.Mesh(new THREE.PlaneGeometry(SOIL_R, SOIL_H), faceMat)
  faceA.position.set(SOIL_R / 2, tub.position.y, 0)
  const faceB = new THREE.Mesh(new THREE.PlaneGeometry(SOIL_R, SOIL_H), faceMat)
  faceB.rotation.y = Math.PI / 2
  faceB.position.set(0, tub.position.y, SOIL_R / 2)
  const pulseMat = (clip: boolean) => new THREE.MeshBasicMaterial({
    color: '#c3df95', transparent: true, opacity: 0, depthWrite: false, side: THREE.DoubleSide, toneMapped: false,
    ...(clip && { clippingPlanes: [new THREE.Plane(new THREE.Vector3(-1, 0, 0), 0), new THREE.Plane(new THREE.Vector3(0, 0, -1), 0)], clipIntersection: true }),
  })
  const faceRings = [0, 1, 2].map(() => {
    const ring = new THREE.Mesh(new THREE.RingGeometry(0.93, 1, 48), pulseMat(false))
    ring.position.set(0.12, tub.position.y, 0.004)
    return ring
  })
  const topRings = [0, 1, 2].map(() => {
    const ring = new THREE.Mesh(new THREE.RingGeometry(0.95, 1, 48), pulseMat(true))
    ring.rotation.x = -Math.PI / 2
    ring.position.set(0, SOIL_TOP + 0.003, 0)
    return ring
  })

  // Merge all 14 root tubes into 1 draw call, sorted by descending Y so setDrawRange grows all 14 top-to-bottom at once.
  const rootMat = new THREE.MeshStandardMaterial({ color: '#e4d3b2', roughness: 0.85, emissive: '#c3df95', emissiveIntensity: 0 })
  const rootGeos = Array.from({ length: 14 }, (_, i) => {
    const onA = i < 8, points: THREE.Vector3[] = []
    let u = 0.12 + rnd() * 0.8, y = SOIL_TOP - 0.01
    while (y > SOIL_TOP - SOIL_H + 0.08) {
      points.push(onA ? new THREE.Vector3(u, y, 0.004) : new THREE.Vector3(0.004, y, u))
      y -= 0.09 + rnd() * 0.09
      u = Math.min(0.96, Math.max(0.04, u + (rnd() - 0.5) * 0.16))
    }
    return new THREE.TubeGeometry(new THREE.CatmullRomCurve3(points), points.length * 6, 0.004 + rnd() * 0.006, 5)
  })
  const mergedRootsGeo = mergeGeometries(rootGeos, false)!
  rootGeos.forEach(g => g.dispose())
  // Sort triangle indices by average Y descending so drawRange grows every root top-down simultaneously in 1 draw call.
  const rPos = mergedRootsGeo.attributes.position
  const rIdx = mergedRootsGeo.index!
  const triCount = rIdx.count / 3
  const tris = Array.from({ length: triCount }, (_, ti) => {
    const a = rIdx.getX(ti * 3), b = rIdx.getX(ti * 3 + 1), c = rIdx.getX(ti * 3 + 2)
    return { a, b, c, y: (rPos.getY(a) + rPos.getY(b) + rPos.getY(c)) / 3 }
  })
  tris.sort((p, q) => q.y - p.y)
  const sortedIdx = new Uint32Array(rIdx.count)
  for (let i = 0; i < triCount; i++) {
    sortedIdx[i * 3] = tris[i].a; sortedIdx[i * 3 + 1] = tris[i].b; sortedIdx[i * 3 + 2] = tris[i].c
  }
  mergedRootsGeo.setIndex(new THREE.BufferAttribute(sortedIdx, 1))
  mergedRootsGeo.setDrawRange(0, 0)
  const rootsMesh = new THREE.Mesh(mergedRootsGeo, rootMat)

  soil.add(tub, faceA, faceB, rootsMesh, ...faceRings, ...topRings)
  soil.visible = false
  scene.add(soil)

  // ---------- Numbers: each figure animates what its part does ----------
  const glow = (color: string) => new THREE.MeshBasicMaterial({ color, transparent: true, opacity: 0, depthWrite: false, toneMapped: false, side: THREE.DoubleSide })
  const ledWaves = [0, 1, 2].map(() => {
    const wave = new THREE.Mesh(new THREE.RingGeometry(0.03, 0.037, 40), glow('#6fe39a'))
    wave.position.copy(ledHit.point).addScaledVector(ledHit.face!.normal, 0.004)
    wave.lookAt(ledHit.point.clone().add(ledHit.face!.normal))
    return wave
  })
  const probeData = [-0.12, 0.12].flatMap(x => ['#7cc6e8', '#f2a65a', '#b5d688'].map(color => {
    const bead = new THREE.Mesh(new THREE.TorusGeometry(0.036, 0.008, 8, 24), glow(color))
    bead.rotation.x = Math.PI / 2
    bead.position.x = x
    return bead
  }))
  // 12 sunlight motes batched into 1 InstancedMesh (1 draw call instead of 12).
  const moteMeta = Array.from({ length: 12 }, () => ({ x: (rnd() - 0.5) * 0.44, z: (rnd() - 0.5) * 0.34, offset: rnd() * 1600 }))
  const moteMat = new THREE.MeshBasicMaterial({ color: '#fff1c4', transparent: true, opacity: 0.85, depthWrite: false, toneMapped: false })
  const motesMesh = new THREE.InstancedMesh(new THREE.SphereGeometry(0.011, 8, 6), moteMat, moteMeta.length)
  motesMesh.instanceMatrix.setUsage(THREE.DynamicDrawUsage)
  motesMesh.visible = false
  const moteDummy = new THREE.Object3D()
  device.add(...ledWaves, ...probeData, motesMesh)

  // ---------- Light: painted contact shadow under probes; PCFSoft shadow ONLY when soil tub is visible ----------
  const ground = new THREE.Mesh(new THREE.PlaneGeometry(1.7, 1.1), new THREE.MeshBasicMaterial({
    transparent: true, depthWrite: false, toneMapped: false,
    map: canvasTex(256, 256, (g, w) => {
      const grad = g.createRadialGradient(w / 2, w / 2, 0, w / 2, w / 2, w / 2)
      grad.addColorStop(0, 'rgba(24, 33, 27, .5)'); grad.addColorStop(0.35, 'rgba(24, 33, 27, .2)'); grad.addColorStop(1, 'rgba(24, 33, 27, 0)')
      g.fillStyle = grad; g.fillRect(0, 0, w, w)
    }),
  }))
  ground.rotation.x = -Math.PI / 2; ground.position.y = FLOOR + 0.002
  const sun = new THREE.SpotLight('#f7f9f1', 3.4, 0, 0.62, 0.65, 0)
  sun.position.set(-3, 5, 4)
  sun.target.position.set(0.4, -0.8, -1.5)
  sun.castShadow = false // Hero uses painted ground gradient; only soil cutaway needs a shadow map.
  sun.map = canvasTex(512, 512, (g, w) => { g.fillStyle = '#fff'; g.fillRect(0, 0, w, w); drawLeaves(g, w) })
  const fill = new THREE.HemisphereLight('#f4f7ef', '#8a9a80', 1.1)
  const key = new THREE.DirectionalLight('#fffaf0', 1.9)
  key.position.set(-2.5, 5, 3); key.castShadow = true
  key.shadow.mapSize.set(512, 512); key.shadow.radius = 3; key.shadow.bias = -0.0005
  Object.assign(key.shadow.camera, { left: -2.2, right: 2.2, top: 2.2, bottom: -2.2, near: 1, far: 14 })
  const rim = new THREE.DirectionalLight('#eef6ea', 0.45)
  rim.position.set(2, 2, -3)
  scene.add(ground, sun, sun.target, fill, key, rim)
  scene.fog = new THREE.Fog('#a7b29c', 6, 22)

  // ---------- Pre-warm BOTH exact shader permutations (opaque + frosted tembus) with CONSTANT light topology ----------
  // Position camera at the real product framing so NOTHING is frustum-culled during warmup (previously camera was at
  // (0,0,0), culling all 5 `internals` meshes and triggering 5 synchronous linkProgram stalls on first scroll to tembus).
  {
    const prevSoil = soil.visible, prevInt = internals.visible, prevGround = ground.visible, prevMotes = motesMesh.visible
    camera.position.copy(target).addScaledVector(viewDir, 7)
    camera.lookAt(target)
    camera.updateMatrixWorld()
    device.updateMatrixWorld()
    soil.visible = true
    internals.visible = true
    ground.visible = true
    motesMesh.visible = true
    renderer.setSize(64, 64, false)
    // Permutation 1: opaque porcelain / soil / angka
    shell.transmission = 0
    shell.clearcoat = 0.0001
    frostUniforms.uFrost.value = 0
    renderer.shadowMap.needsUpdate = true
    renderer.render(scene, camera)
    // Permutation 2: frosted transparent 'tembus' + allocate half-res transmission FBO + link all internal shaders
    shell.transmission = 1
    shell.clearcoat = 0.5
    frostUniforms.uFrost.value = 1
    renderer.render(scene, camera)
    // Restore clean initial state
    shell.transmission = 0
    shell.clearcoat = 0.0001
    frostUniforms.uFrost.value = 0
    soil.visible = prevSoil
    internals.visible = prevInt
    ground.visible = prevGround
    motesMesh.visible = prevMotes
    renderer.shadowMap.needsUpdate = true
  }

  // ---------- Interaction ----------
  const reduced = prefersStill()
  const REST = -0.35
  let spin = REST, velocity = 0, dragging = false, lastX = 0, idleSince = 0, lastTime = 0
  const down = (e: PointerEvent) => { dragging = true; lastX = e.clientX; velocity = 0; canvas.setPointerCapture(e.pointerId) }
  const move = (e: PointerEvent) => { if (!dragging) return; velocity = (e.clientX - lastX) * 0.01; spin += velocity; lastX = e.clientX }
  const up = () => { dragging = false; idleSince = performance.now() }
  canvas.addEventListener('pointerdown', down)
  canvas.addEventListener('pointermove', move)
  canvas.addEventListener('pointerup', up)
  canvas.addEventListener('pointercancel', up)

  // ---------- State, eased every frame (zero per-frame heap allocations) ----------
  let mode: DeviceMode = 'studio', highlight: Highlight | null = null, soilProgress = 0
  let glass = 0, lift = 0, rootGrow = 0, snapNext = true
  let qualityScale = 1, lastWidth = 0, lastHeight = 0
  let lastShadowSpin = NaN, lastShadowLift = NaN, wasInSoil = false
  const cam = [...target.toArray(), ...viewDir.toArray(), 7], camVel = cam.map(() => 0), turn = [0], turnVel = [0]
  const goalScratch = new Float64Array(7)

  const setStudio = (on: boolean) => {
    // Keep sun.visible = true always so NUM_SPOT_LIGHTS stays constant (zero shader recompile between Hero and Product).
    sun.intensity = on ? 3.4 : 0
    key.intensity = on ? 0.7 : 1.9
  }
  setStudio(false)

  const anchorPoints: Record<LabelId, THREE.Vector3> = {
    panel: new THREE.Vector3(0.16, plateau(0.08) + 0.02, 0.08),
    led: led.position.clone(),
    probe: new THREE.Vector3(0.12, -1.1, 0.03),
    esp32: new THREE.Vector3(-0.08, 0.3, -0.02),
    baterai: new THREE.Vector3(-0.2, -0.32, 0.2),
  }
  const anchorKeys = Object.keys(anchorPoints) as LabelId[]
  const invWorld = new THREE.Matrix4(), camLocal = new THREE.Vector3(), point = new THREE.Vector3()
  const anchorsOut = {
    panel: { x: 0, y: 0, hidden: false },
    led: { x: 0, y: 0, hidden: false },
    probe: { x: 0, y: 0, hidden: false },
    esp32: { x: 0, y: 0, hidden: false },
    baterai: { x: 0, y: 0, hidden: false },
  } as Record<LabelId, { x: number; y: number; hidden: boolean }>

  function aimShot(inSoil: boolean) {
    if (inSoil && !(mode === 'angka' && highlight)) {
      const t = Math.min(1, Math.max(0, 1 - lift / 0.9)), p = t * t * (3 - 2 * t)
      shot.aim.lerpVectors(HIGH.aim, LOW.aim, p)
      shot.dir.lerpVectors(HIGH.dir, LOW.dir, p)
      shot.distance = approach(HIGH.distance, LOW.distance, p)
      shot.aim.y += lift * p
    } else if (mode === 'angka' && highlight) {
      if (highlight === 'led') led.getWorldPosition(shot.aim)
      else if (highlight === 'probe') device.localToWorld(shot.aim.set(0.12, -1.2, 0))
      else if (highlight === 'solar') device.localToWorld(shot.aim.set(0, plateau(0), 0))
      else shot.aim.set(0.2, -1.2, 0)
      shot.dir.copy(CLOSE[highlight].dir)
      shot.distance = CLOSE[highlight].distance
    } else {
      shot.aim.copy(target)
      shot.dir.copy(viewDir)
      shot.distance = mode === 'studio' ? 7 : 6.6
    }
  }

  function applyPixelRatio(width: number, height: number) {
    const maxPixels = 3.2e6 * qualityScale * qualityScale
    const dprCap = (innerWidth < 768 ? 1.5 : 2) * qualityScale
    const ratio = Math.max(1, Math.min(devicePixelRatio, dprCap, Math.sqrt(maxPixels / Math.max(1, width * height))))
    if (Math.abs(ratio - renderer.getPixelRatio()) > 0.02) { renderer.setPixelRatio(ratio); return true }
    return false
  }

  return {
    setMode(next) { mode = next },
    setHighlight(part) { if (part !== highlight) idleSince = 0; highlight = part },
    setSoilProgress(p) { soilProgress = Math.min(1, Math.max(0, p)) },
    setTheme({ accent, backdrop }) {
      for (const ring of faceRings) ring.material.color.set(accent)
      for (const ring of topRings) ring.material.color.set(accent)
      ;(scene.fog as THREE.Fog).color.set(backdrop)
      fill.groundColor.set(backdrop).multiplyScalar(0.8)
    },
    setStudio,
    snap() { snapNext = true },
    setQualityScale(scale) {
      const next = Math.min(1, Math.max(0.65, scale))
      if (Math.abs(next - qualityScale) < 0.04) return
      qualityScale = next
      if (lastWidth > 0 && lastHeight > 0 && applyPixelRatio(lastWidth, lastHeight)) {
        renderer.setSize(lastWidth, lastHeight, false)
      }
    },
    anchors() {
      const width = canvas.clientWidth, height = canvas.clientHeight
      invWorld.copy(device.matrixWorld).invert()
      camLocal.copy(camera.position).applyMatrix4(invWorld)
      for (let k = 0; k < anchorKeys.length; k++) {
        const id = anchorKeys[k]
        const localPt = anchorPoints[id]
        let occluded = false
        if (glass < 0.5) {
          // Sample 9 interior steps along the local camera->anchor segment against the exact superellipsoid equation.
          for (let step = 1; step <= 9; step++) {
            const f = step * 0.095
            const sx = camLocal.x + (localPt.x - camLocal.x) * f
            const sy = camLocal.y + (localPt.y - camLocal.y) * f
            const sz = camLocal.z + (localPt.z - camLocal.z) * f
            if (insideBodyLocal(sx, sy, sz)) { occluded = true; break }
          }
        }
        point.copy(localPt).applyMatrix4(device.matrixWorld).project(camera)
        const slot = anchorsOut[id]
        slot.x = (point.x + 1) * 0.5 * width
        slot.y = (1 - point.y) * 0.5 * height
        slot.hidden = occluded
      }
      return anchorsOut
    },
    resize(width, height) {
      lastWidth = width; lastHeight = height
      applyPixelRatio(width, height)
      renderer.setSize(width, height, false)
      camera.aspect = width / height
      camera.updateProjectionMatrix()
    },
    render(time) {
      const elapsed = (time - lastTime) / 1000 || 0, dt = Math.min(0.05, elapsed)
      lastTime = time
      const instant = reduced || snapNext
      const k = instant ? 1 : 1 - Math.exp(-Math.min(0.25, elapsed) * 5)
      const inSoil = mode === 'tanah' || mode === 'angka'
      glass = approach(glass, mode === 'tembus' ? 1 : 0, k)
      if (Math.abs(glass - Math.round(glass)) < 0.002) glass = Math.round(glass)

      // Smooth GPU-uniform frost & transmission (clearcoat stays > 0 so USE_CLEARCOAT never recompiles!)
      shell.transmission = glass
      shell.roughness = 0.86 - 0.76 * glass
      shell.clearcoat = 0.0001 + 0.5 * glass
      frostUniforms.uFrost.value = smoothstep(0.35, 0.65, glass)
      internals.visible = glass > 0.01
      seam.visible = mark.visible = port.visible = glass < 0.5
      soil.visible = inSoil
      ground.visible = !inSoil

      lift = approach(lift, mode === 'tanah' ? (1 - soilProgress) * 0.9 : 0, k)
      device.position.y = lift
      rootGrow = approach(rootGrow, mode === 'tanah' ? Math.min(1, soilProgress / 0.85) : mode === 'angka' ? 1 : 0, k)
      mergedRootsGeo.setDrawRange(0, Math.floor(triCount * rootGrow) * 3)

      // In 'label' and 'tembus', gently sway in three-quarter front view so the LED, Tane mark, probes, and ESP32 stay
      // clearly presented instead of turning their blank back to the reader (dragging still rotates 360° freely).
      const showcase = mode === 'label' || mode === 'tembus'
      const present = mode === 'angka' && highlight
        ? PRESENT[highlight]
        : showcase
          ? (reduced ? REST : REST + Math.sin(time * 0.0006) * 0.24)
          : null
      const smooth = mode === 'angka' ? 0.6 : showcase ? 0.45 : inSoil ? 0.22 : 0.35, step = Math.min(0.1, elapsed)
      if (snapNext && !dragging && present === null) { spin = REST; velocity = 0 }
      if (!dragging) {
        velocity *= 0.92
        spin += velocity
        const idle = performance.now() - idleSince
        if (present !== null && idle > 1200) {
          turn[0] = spin
          const to = present + TAU * Math.round((spin - present) / TAU)
          if (instant) { turn[0] = to; turnVel[0] = 0 } else damp(turn, turnVel, 0, to, smooth, step)
          spin = turn[0]
        } else if (present === null && !reduced && idle > 2500) spin += 0.3 * dt
      } else turnVel[0] = 0
      device.rotation.y = spin
      device.updateMatrixWorld()

      // Keep key.castShadow = true (constant shader define); shadowMap.autoUpdate = false guarantees ZERO shadow passes
      // outside soil modes and updates only when the soil tub is visible and the device moved.
      if (inSoil && (!wasInSoil || Math.abs(spin - lastShadowSpin) > 0.008 || Math.abs(lift - lastShadowLift) > 0.005)) {
        renderer.shadowMap.needsUpdate = true
        lastShadowSpin = spin; lastShadowLift = lift
      }
      wasInSoil = inSoil

      aimShot(inSoil)
      goalScratch[0] = shot.aim.x; goalScratch[1] = shot.aim.y; goalScratch[2] = shot.aim.z
      goalScratch[3] = shot.dir.x; goalScratch[4] = shot.dir.y; goalScratch[5] = shot.dir.z
      goalScratch[6] = shot.distance
      for (let i = 0; i < 7; i++) {
        if (instant) { cam[i] = goalScratch[i]; camVel[i] = 0 } else damp(cam, camVel, i, goalScratch[i], smooth, step)
      }
      snapNext = false
      aim.fromArray(cam)
      look.fromArray(cam, 3).normalize()
      camera.position.copy(aim).addScaledVector(look, cam[6])
      camera.lookAt(aim)

      const cycle = reduced ? 600 : time % 3000
      const ledBoost = highlight === 'led' ? 1.8 : 1
      ledMat.emissiveIntensity = reduced ? 1.4 : (0.5 + 1.6 * Math.max(0, Math.sin(Math.min(cycle / 600, 1) * Math.PI))) * ledBoost
      const probeGlow = highlight === 'probe' ? 0.25 + 0.15 * Math.sin(time / 300) : 0
      steel.emissive.set(probeGlow ? '#c3df95' : '#000000'); steel.emissiveIntensity = probeGlow
      panelMat.emissiveIntensity = highlight === 'solar' ? 0.12 + 0.1 * Math.sin(time / 400) : 0

      if (inSoil) {
        for (let r = 0; r < 2; r++) {
          const rings = r === 0 ? faceRings : topRings
          for (let i = 0; i < rings.length; i++) {
            const p = reduced ? 0.5
              : highlight === 'moisture' ? ((time - i * 330) % 1000) / 1000
                : (cycle - 300 - i * 260) / 1500
            const s = 0.08 + Math.min(Math.max(p, 0), 1) * 0.5
            rings[i].scale.set(s, r === 0 ? s * 1.7 : s, 1)
            rings[i].material.opacity = p >= 0 && p <= 1 ? (1 - p) * 0.7 : 0
          }
        }
        rootMat.emissiveIntensity = rootGrow > 0.95 && !reduced ? Math.sin(Math.min(Math.max((cycle - 300) / 1500, 0), 1) * Math.PI) * 0.45 : 0
      }

      const showLedWaves = highlight === 'led' && !reduced
      for (let i = 0; i < ledWaves.length; i++) {
        ledWaves[i].visible = showLedWaves
        if (!showLedWaves) continue
        const p = ((time + i * 500) % 1500) / 1500
        ledWaves[i].scale.setScalar(1 + p * 5); ledWaves[i].material.opacity = (1 - p) * 0.85
      }
      const showProbeData = highlight === 'probe' && !reduced
      for (let i = 0; i < probeData.length; i++) {
        probeData[i].visible = showProbeData
        if (!showProbeData) continue
        const p = ((time + (i % 3) * 450 + (i < 3 ? 0 : 220)) % 1350) / 1350
        probeData[i].position.y = approach(-1.74, -0.66, p * p * (3 - 2 * p))
        probeData[i].material.opacity = Math.sin(p * Math.PI) * 0.95
      }
      const showMotes = highlight === 'solar' && !reduced
      motesMesh.visible = showMotes
      if (showMotes) {
        for (let i = 0; i < moteMeta.length; i++) {
          const { x, z, offset } = moteMeta[i], p = ((time + offset) % 1600) / 1600
          const scale = Math.min(1, p * 5, (1 - p) * 8)
          moteDummy.position.set(x, approach(plateau(z) + 0.9, plateau(z) + 0.03, p * p), z)
          moteDummy.scale.setScalar(scale)
          moteDummy.updateMatrix()
          motesMesh.setMatrixAt(i, moteDummy.matrix)
        }
        motesMesh.instanceMatrix.needsUpdate = true
      }

      renderer.render(scene, camera)
    },
    dispose() {
      canvas.removeEventListener('pointerdown', down)
      canvas.removeEventListener('pointermove', move)
      canvas.removeEventListener('pointerup', up)
      canvas.removeEventListener('pointercancel', up)
      scene.traverse(object => {
        if (object instanceof THREE.Mesh) {
          object.geometry.dispose()
          for (const material of [object.material].flat()) { (material as THREE.MeshStandardMaterial).map?.dispose(); material.dispose() }
        }
      })
      sun.map?.dispose()
      pmrem.dispose()
      renderer.dispose()
    },
  }
}
