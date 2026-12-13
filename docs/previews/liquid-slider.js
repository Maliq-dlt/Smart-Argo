/*
Liquid Glass UI · RangeSlider and GlassCounter. Source https://liquidglass.onemorethink.dev/r/slider.json
Standalone DOM adaptation for the Tane preview, 2026-12-13. Native range instead of React/UI SDK.
Counter based on Jakub Antalik’s Spinning Counter at https://transitions.dev/detail.html?t=spinning-counter

MIT License

Copyright (c) 2026 Bilal Abdullah Gürşen

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
*/
"use strict";
(() => {
  // engine.ts
  function stepSpring(s, target, { omega, zeta }, dt) {
    const d = s.x - target;
    if (zeta > 0.9995) {
      const b = s.v + omega * d;
      const e = Math.exp(-omega * dt);
      s.x = target + (d + b * dt) * e;
      s.v = (s.v - omega * b * dt) * e;
    } else {
      const wd = omega * Math.sqrt(1 - zeta * zeta);
      const b = (s.v + zeta * omega * d) / wd;
      const e = Math.exp(-zeta * omega * dt);
      const cos = Math.cos(wd * dt);
      const sin = Math.sin(wd * dt);
      const x = (d * cos + b * sin) * e;
      s.x = target + x;
      s.v = e * wd * (b * cos - d * sin) - zeta * omega * x;
    }
    const scale2 = Math.max(1, Math.abs(target));
    const settled = Math.abs(s.x - target) < 5e-4 * scale2 && Math.abs(s.v) < 5e-3 * scale2;
    if (settled) {
      s.x = target;
      s.v = 0;
    }
    return !settled;
  }
  var LIGHT = {
    on: true,
    /** How white the glass is under the pointer at full light (0–1): on a light page, and on a dark one. */
    strength: 0.3,
    strengthDark: 0.16,
    /** How much of the full light a press brings. */
    press: 1,
    /** The light's radius: `size ×` the glass's longer side, between `sizeMin` and `sizeMax` px. */
    size: 0.9,
    sizeMin: 36,
    sizeMax: 180,
    /** A press comes up in about `rise` seconds, overshooting a little (`riseBounce`: 0 = none), and sinks back in `fade` seconds, without bounce. */
    rise: 0.24,
    riseBounce: 0.2,
    fade: 0.42
  };
  var HANDED_ON = /* @__PURE__ */ new WeakSet();

  // tokens.ts
  var glassTokens = {
    light: {
      surface: "#dedfe2",
      track: "#c6c5c9",
      accent: "#3291FF",
      accentDeep: "#02458f",
      frostCenter: "#f9fafc",
      frostEdge: "#e2e4e9",
      text: "#1d1d1f",
      textMuted: "#6e6e75",
      well: "rgba(0, 0, 0, 0.055)"
    },
    dark: {
      surface: "#17181c",
      track: "#34353b",
      accent: "#3291FF",
      accentDeep: "#02458f",
      frostCenter: "#2a2c31",
      frostEdge: "#1c1d21",
      text: "#f5f5f7",
      textMuted: "#8d8d95",
      well: "rgba(255, 255, 255, 0.06)"
    }
  };
  function hexToRgb(hex) {
    const h = hex.replace("#", "");
    const n = parseInt(h.length === 3 ? h.replace(/./g, "$&$&") : h.slice(0, 6), 16);
    return [(n >> 16 & 255) / 255, (n >> 8 & 255) / 255, (n & 255) / 255];
  }

  // runtime.ts
  var SHADER_DPR_REF = 2.27;
  function createUniforms() {
    return {
      size: [1, 1],
      unit: 1,
      devicePx: 1,
      blurShift: 0,
      center: [0, 0],
      half: [1, 1],
      radius: 1,
      bevel: 1,
      refract: 0,
      mag: 0,
      disp: 0,
      blurC: 0.35,
      blurE: 2.2,
      frost: 0,
      rim: 0.55,
      caustic: 0.08,
      inner: 0.1,
      topRefl: 0.3,
      shOp: 0.12,
      shSoft: 34,
      shOff: 22,
      stretch: [1, 1],
      shift: [0, 0],
      frostCenter: [0.98, 0.98, 0.99],
      frostEdge: [0.89, 0.89, 0.91],
      surface: [0.87, 0.87, 0.89],
      lensOn: 1,
      // Cursor light: direction from the lens to the pointer and its fade-in amount.
      lightDir: [0, -1],
      lightMix: 0,
      // Pointer light: its centre from the lens centre and its radius (design units), and how white.
      light: [0, 0, 1, 0],
      fgHide: 0
    };
  }
  var QUAD = new Float32Array([-1, 1, 0, 1, -1, -1, 0, 0, 1, 1, 1, 1, -1, -1, 0, 0, 1, -1, 1, 0, 1, 1, 1, 1]);
  var VERTEX = `#version 300 es
in vec2 aPos;
in vec2 aUv;
out vec2 vUv;
void main() {
  vUv = aUv;
  gl_Position = vec4(aPos, 0.0, 1.0);
}
`;
  var FRAGMENT = `#version 300 es
precision highp float;
precision highp int;
precision highp sampler2D;

layout( std140 ) uniform Lens {
  vec2 uSize;
  float uUnit;
  vec2 uCenter;
  vec2 uStretch;
  vec2 uHalf;
  float uRadius;
  float uBevel;
  float uRefract;
  vec2 uShift;
  float uMag;
  float uDisp;
  float uBlurC;
  float uBlurE;
  float uBlurShift;
  vec3 uSurface;
  float uTopRefl;
  vec3 uFrostCenter;
  vec3 uFrostEdge;
  float uFrost;
  float uInner;
  vec2 uLightDir;
  float uLightMix;
  float uDevicePx;
  float uRim;
  float uCaustic;
  vec4 uLight;
  float uLensOn;
  float uFgHide;
  float uShSoft;
  float uShOff;
  float uShOp;
};
uniform sampler2D uBack;
uniform sampler2D uFront;

in vec2 vUv;
out vec4 outColor;

vec2 px;
vec2 p;
vec2 st;
vec2 stBack;
vec4 baseTexel;
vec4 base;
vec2 local;
vec2 q;
float dist;
vec2 qH;
float h;
vec2 qHx;
vec2 qHy;
vec3 normal;
float depth;
float edge;
vec2 qDx;
vec2 qDy;
vec2 sdfSlope;
vec2 sdfDir;
vec2 refr;
vec2 origin;
vec2 magnified;
vec2 atG;
vec2 uvG;
float disp;
vec2 atR;
vec2 uvR;
vec2 stR;
float lod;
vec4 texelR;
vec2 uvGreen;
vec2 stG;
vec4 texelG;
vec2 atB;
vec2 uvB;
vec2 stB;
vec4 texelB;
vec3 glass;
float nx;
float up;
float left;
float right;
float down;
float lightCos;
float facing;
vec3 rimCol;
float away;
float lean;
float rimW;
float aa;
float mask;
vec2 stFg;
vec2 stFront;
vec4 fgTexel;
vec4 fg;
vec2 qNear;
vec2 qFar;
float keep;
vec4 col;

void main() {
  px = ( vec2( vUv.x, ( 1.0 - vUv.y ) ) * uSize );
  p = ( px / vec2( uUnit ) );
  st = vec2( vUv.x, vUv.y );
  stBack = st;
  baseTexel = texture( uBack, stBack );
  base = baseTexel;

  // The lens: this pixel from its centre, and how far outside its edge (negative inside)
  local = ( ( p - uCenter ) / uStretch );
  q = ( ( abs( local ) - uHalf ) + vec2( uRadius ) );
  dist = ( ( length( max( q, 0.0 ) ) + min( max( q.x, q.y ), 0.0 ) ) - uRadius );

  // Surface normal from the bevel height field (0 at the rim, 1 across the flat middle)
  qH = ( ( abs( local ) - uHalf ) + vec2( uRadius ) );
  h = sqrt( ( 1.0 - pow( ( 1.0 - pow( clamp( ( ( - ( ( length( max( qH, 0.0 ) ) + min( max( qH.x, qH.y ), 0.0 ) ) - uRadius ) ) / uBevel ), 0.0, 1.0 ), 0.7142857142857143 ) ), 2.0 ) ) );
  qHx = ( ( abs( ( local + vec2( 1.25, 0.0 ) ) ) - uHalf ) + vec2( uRadius ) );
  qHy = ( ( abs( ( local + vec2( 0.0, 1.25 ) ) ) - uHalf ) + vec2( uRadius ) );
  normal = normalize( vec3( ( - ( ( vec2( ( sqrt( ( 1.0 - pow( ( 1.0 - pow( clamp( ( ( - ( ( length( max( qHx, 0.0 ) ) + min( max( qHx.x, qHx.y ), 0.0 ) ) - uRadius ) ) / uBevel ), 0.0, 1.0 ), 0.7142857142857143 ) ), 2.0 ) ) ) - h ), ( sqrt( ( 1.0 - pow( ( 1.0 - pow( clamp( ( ( - ( ( length( max( qHy, 0.0 ) ) + min( max( qHy.x, qHy.y ), 0.0 ) ) - uRadius ) ) / uBevel ), 0.0, 1.0 ), 0.7142857142857143 ) ), 2.0 ) ) ) - h ) ) / vec2( 1.25 ) ) * vec2( 42.0 ) ) ), 1.0 ) );
  depth = clamp( ( 1.0 - h ), 0.0, 1.0 );
  edge = smoothstep( ( uBevel * 0.35 ), 0.0, ( - dist ) );
  qDx = ( ( abs( ( local + vec2( 1.25, 0.0 ) ) ) - uHalf ) + vec2( uRadius ) );
  qDy = ( ( abs( ( local + vec2( 0.0, 1.25 ) ) ) - uHalf ) + vec2( uRadius ) );
  // On the diagonal of a box's flat middle a step to either side leaves the distance as it was:
  // the slope is ( 0, 0 ), and normalize() of that is not a number, which some GPUs draw as a
  // stray pixel. There the glass is flat, so it faces nowhere. Every other pixel is as it was.
  sdfSlope = vec2( ( ( ( length( max( qDx, 0.0 ) ) + min( max( qDx.x, qDx.y ), 0.0 ) ) - uRadius ) - dist ), ( ( ( length( max( qDy, 0.0 ) ) + min( max( qDy.x, qDy.y ), 0.0 ) ) - uRadius ) - dist ) );
  sdfDir = ( dot( sdfSlope, sdfSlope ) > 0.0 ) ? normalize( sdfSlope ) : vec2( 0.0 );

  // Refraction with chromatic dispersion; the layers are read where nothing was drawn as the
  // surface the control sits on
  refr = ( - ( ( sdfDir * vec2( uRefract ) ) * vec2( pow( edge, 1.6 ) ) ) );
  origin = ( uCenter + uShift );
  magnified = ( local * vec2( ( 1.0 / ( ( uMag * h ) + 1.0 ) ) ) );
  atG = ( ( ( origin + magnified ) + refr ) * vec2( uUnit ) );
  uvG = clamp( vec2( ( atG.x / uSize.x ), ( 1.0 - ( atG.y / uSize.y ) ) ), vec2( 0.0005, 0.0005 ), vec2( 0.9995, 0.9995 ) );
  disp = ( uDisp * 0.35 );
  atR = ( ( ( origin + magnified ) + ( refr * vec2( ( disp + 1.0 ) ) ) ) * vec2( uUnit ) );
  uvR = clamp( vec2( ( atR.x / uSize.x ), ( 1.0 - ( atR.y / uSize.y ) ) ), vec2( 0.0005, 0.0005 ), vec2( 0.9995, 0.9995 ) );
  stR = uvR;
  lod = max( ( mix( uBlurC, uBlurE, pow( edge, 1.3 ) ) + uBlurShift ), 0.0 );
  texelR = textureLod( uBack, stR, lod );
  uvGreen = uvG;
  stG = uvGreen;
  texelG = textureLod( uBack, stG, lod );
  atB = ( ( ( origin + magnified ) + ( refr * vec2( ( 1.0 - disp ) ) ) ) * vec2( uUnit ) );
  uvB = clamp( vec2( ( atB.x / uSize.x ), ( 1.0 - ( atB.y / uSize.y ) ) ), vec2( 0.0005, 0.0005 ), vec2( 0.9995, 0.9995 ) );
  stB = uvB;
  texelB = textureLod( uBack, stB, lod );
  glass = vec3( ( texelR.xyz + ( vec3( ( 1.0 - texelR.w ) ) * uSurface ) ).x, ( texelG.xyz + ( vec3( ( 1.0 - texelG.w ) ) * uSurface ) ).y, ( texelB.xyz + ( vec3( ( 1.0 - texelB.w ) ) * uSurface ) ).z );

  // Top reflection
  nx = ( local.x / uHalf.x );
  glass = ( glass * pow( clamp( ( vec3( 1.0 ) - ( vec3( 1.0, 1.0, 0.72 ) * vec3( ( ( ( ( smoothstep( 0.75, -0.05, ( local.y / uHalf.y ) ) * ( ( nx * -0.12 ) + 1.0 ) ) * uTopRefl ) * 0.6 ) + 0.02 ) ) ) ), vec3( 0.0 ), vec3( 1.0 ) ), vec3( 0.45454545454545453 ) ) );

  // Frosted resting state
  glass = mix( glass, mix( uFrostCenter, uFrostEdge, pow( depth, 1.6 ) ), uFrost );

  // Inner shading
  up = clamp( ( - sdfDir.y ), 0.0, 1.0 );
  left = clamp( ( - sdfDir.x ), 0.0, 1.0 );
  right = clamp( sdfDir.x, 0.0, 1.0 );
  down = clamp( sdfDir.y, 0.0, 1.0 );
  glass = ( glass * vec3( pow( clamp( ( 1.0 - ( ( ( smoothstep( ( uBevel * -0.19 ), ( uBevel * -0.024 ), dist ) * ( ( ( up + ( left * 0.6 ) ) + ( right * 0.3 ) ) + ( down * 0.15 ) ) ) * uInner ) * 2.2 ) ), 0.0, 1.0 ), 0.45454545454545453 ) ) );
  glass = ( glass * vec3( pow( clamp( ( 1.0 - ( ( ( smoothstep( ( uBevel * -0.73 ), ( uBevel * -0.13 ), dist ) * left ) * uInner ) * 2.0 ) ), 0.0, 1.0 ), 0.45454545454545453 ) ) );
  glass = ( glass * vec3( pow( clamp( ( 1.0 - ( ( ( exp( ( - pow( abs( ( ( dist + ( uBevel * 0.45 ) ) / ( uBevel * 0.26 ) ) ), 2.0 ) ) ) * ( ( ( ( right * 0.9 ) + ( up * 0.5 ) ) + ( left * 0.4 ) ) + ( down * 0.3 ) ) ) * uInner ) * 1.5 ) ), 0.0, 1.0 ), 0.45454545454545453 ) ) );

  // Rim light + fresnel. With a pointer on the page the rim faces the cursor instead: a bright
  // lit side and a faint cool bounce on the far side, so the highlight drifts a little as the
  // cursor moves. Only lean the fixed studio lighting toward the cursor (0.4): a full swing
  // reads as fake.
  lightCos = dot( sdfDir, uLightDir );
  facing = clamp( lightCos, 0.0, 1.0 );
  rimCol = mix( vec3( 1.0, 1.0, 1.0 ), mix( vec3( 0.82, 0.9, 1.08 ), vec3( 1.2, 0.95, 0.78 ), smoothstep( 0.1, -0.5, nx ) ), ( down * 0.6 ) );
  away = clamp( ( - lightCos ), 0.0, 1.0 );
  lean = ( uLightMix * 0.4 );
  rimCol = mix( rimCol, vec3( 0.12, 0.6, 1.2 ), ( mix( left, away, lean ) * 0.85 ) );
  rimW = max( ( uDevicePx * 1.1 ), 1.0 );
  glass = ( glass + ( rimCol * vec3( ( ( ( smoothstep( ( rimW * 1.6 ), 0.0, abs( ( dist + ( rimW * 1.8 ) ) ) ) * mix( ( ( ( ( pow( right, 2.0 ) * exp( ( - pow( abs( ( local.y / 30.0 ) ), 2.0 ) ) ) ) * 0.9 ) + ( pow( down, 2.0 ) * 0.2 ) ) + ( pow( left, 2.0 ) * 0.55 ) ), ( ( pow( facing, 2.0 ) * 0.9 ) + ( pow( away, 2.0 ) * 0.55 ) ), lean ) ) * uRim ) + ( ( pow( clamp( ( 1.0 - normal.z ), 0.0, 1.0 ), 6.0 ) * mix( right, facing, lean ) ) * 0.02 ) ) ) ) );

  // Caustic
  glass = ( glass + ( vec3( 1.0, 0.92, 0.86 ) * vec3( ( ( smoothstep( 0.72, 0.98, depth ) * down ) * uCaustic ) ) ) );

  // Pointer light (LIGHT in engine.ts): white laid over the glass, strongest under the
  // pointer and falling off evenly to nothing at its radius.
  glass = mix( glass, vec3( 1.0, 1.0, 1.0 ), ( uLight.w * max( ( 1.0 - ( length( ( ( p - uCenter ) - uLight.xy ) ) / max( uLight.z, 0.001 ) ) ), 0.0 ) ) );

  // The edge of the lens, one pixel soft
  aa = max( fwidth( dist ), 0.0001 );
  mask = ( smoothstep( aa, ( - aa ), dist ) * uLensOn );

  // Foreground layer on top (optionally hidden inside the clear lens)
  stFg = vec2( vUv.x, vUv.y );
  stFront = stFg;
  fgTexel = texture( uFront, stFront );
  fg = ( fgTexel * vec4( ( 1.0 - ( ( mask * ( 1.0 - uFrost ) ) * uFgHide ) ) ) );

  // Glass drop shadow (tight + ambient), kept close to the glass and faded at the canvas border
  qNear = ( ( abs( ( local - vec2( 0.0, uShOff ) ) ) - uHalf ) + vec2( uRadius ) );
  qFar = ( ( abs( ( local - vec2( 0.0, ( uShOff * 1.6 ) ) ) ) - uHalf ) + vec2( uRadius ) );
  keep = pow( clamp( ( 1.0 - ( ( clamp( ( ( ( ( ( 1.0 - smoothstep( -6.0, uShSoft, ( ( length( max( qNear, 0.0 ) ) + min( max( qNear.x, qNear.y ), 0.0 ) ) - uRadius ) ) ) * uShOp ) + ( ( 1.0 - smoothstep( -10.0, ( uShSoft * 1.5 ), ( ( length( max( qFar, 0.0 ) ) + min( max( qFar.x, qFar.y ), 0.0 ) ) - uRadius ) ) ) * uShOp ) ) * ( ( smoothstep( -0.1, 0.9, ( local.y / uHalf.y ) ) * 0.92 ) + 0.08 ) ) * smoothstep( -4.0, 14.0, dist ) ), 0.0, 0.85 ) * smoothstep( 0.0, 14.0, min( min( px.x, px.y ), min( ( uSize.x - px.x ), ( uSize.y - px.y ) ) ) ) ) * uLensOn ) ), 0.0, 1.0 ), 0.45454545454545453 );

  // Outside the lens the backdrop under its shadow, inside it the glass, and the foreground over both
  col = ( fg + ( mix( vec4( ( base.xyz * vec3( keep ) ), ( base.w + ( ( 1.0 - base.w ) * ( 1.0 - keep ) ) ) ), vec4( clamp( glass, vec3( 0.0 ), vec3( 1.0 ) ), 1.0 ), mask ) * vec4( ( 1.0 - fg.w ) ) ) );
  outColor = max( vec4( col.xyz, col.w ), 0.0 );
}
`;
  var UNIFORMS = ["uSize", "uUnit", "uCenter", "uStretch", "uHalf", "uRadius", "uBevel", "uRefract", "uShift", "uMag", "uDisp", "uBlurC", "uBlurE", "uBlurShift", "uSurface", "uTopRefl", "uFrostCenter", "uFrostEdge", "uFrost", "uInner", "uLightDir", "uLightMix", "uDevicePx", "uRim", "uCaustic", "uLight", "uLensOn", "uFgHide", "uShSoft", "uShOff", "uShOp"];
  function makeLayer() {
    const canvas = document.createElement("canvas");
    canvas.width = 2;
    canvas.height = 2;
    return canvas;
  }
  function themeOf(el) {
    const scoped = el.closest("[data-theme]")?.getAttribute("data-theme");
    if (scoped) return scoped === "dark" ? "dark" : "light";
    return document.documentElement.classList.contains("dark") ? "dark" : "light";
  }
  function setVec3(u, hex) {
    const [r, g, b] = hexToRgb(hex);
    u[0] = r;
    u[1] = g;
    u[2] = b;
  }
  async function createRuntime() {
    const glCanvas = document.createElement("canvas");
    const context = glCanvas.getContext("webgl2", { alpha: true, premultipliedAlpha: true, antialias: false, depth: false, stencil: false });
    if (!context) throw new Error("WebGL2 is not available");
    const gl = context;
    let glW = 0;
    let glH = 0;
    let at;
    let block = new Float32Array(0);
    let alive = false;
    function setUp() {
      const compile = (type, src) => {
        const sh = gl.createShader(type);
        gl.shaderSource(sh, src);
        gl.compileShader(sh);
        return sh;
      };
      const vs = compile(gl.VERTEX_SHADER, VERTEX);
      const fs = compile(gl.FRAGMENT_SHADER, FRAGMENT);
      const program = gl.createProgram();
      gl.attachShader(program, vs);
      gl.attachShader(program, fs);
      gl.bindAttribLocation(program, 0, "aPos");
      gl.bindAttribLocation(program, 1, "aUv");
      gl.linkProgram(program);
      if (!gl.getProgramParameter(program, gl.LINK_STATUS)) {
        if (gl.isContextLost()) return false;
        for (const sh of [vs, fs]) if (!gl.getShaderParameter(sh, gl.COMPILE_STATUS)) console.warn("[liquid-glass] control shader failed to compile", gl.getShaderInfoLog(sh));
        throw new Error("The glass shader did not link");
      }
      gl.useProgram(program);
      gl.bindBuffer(gl.ARRAY_BUFFER, gl.createBuffer());
      gl.bufferData(gl.ARRAY_BUFFER, QUAD, gl.STATIC_DRAW);
      gl.enableVertexAttribArray(0);
      gl.vertexAttribPointer(0, 2, gl.FLOAT, false, 16, 0);
      gl.enableVertexAttribArray(1);
      gl.vertexAttribPointer(1, 2, gl.FLOAT, false, 16, 8);
      const lens = gl.getUniformBlockIndex(program, "Lens");
      gl.uniformBlockBinding(program, lens, 0);
      const offsets = gl.getActiveUniforms(program, gl.getUniformIndices(program, [...UNIFORMS]), gl.UNIFORM_OFFSET);
      at = Object.fromEntries(UNIFORMS.map((name, i) => [name, offsets[i] / 4]));
      block = new Float32Array(gl.getActiveUniformBlockParameter(program, lens, gl.UNIFORM_BLOCK_DATA_SIZE) / 4);
      gl.bindBufferBase(gl.UNIFORM_BUFFER, 0, gl.createBuffer());
      gl.bufferData(gl.UNIFORM_BUFFER, block.byteLength, gl.DYNAMIC_DRAW);
      gl.uniform1i(gl.getUniformLocation(program, "uBack"), 0);
      gl.uniform1i(gl.getUniformLocation(program, "uFront"), 1);
      gl.disable(gl.BLEND);
      gl.disable(gl.DEPTH_TEST);
      gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, true);
      gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, true);
      gl.pixelStorei(gl.UNPACK_COLORSPACE_CONVERSION_WEBGL, gl.NONE);
      return true;
    }
    alive = setUp();
    function upload(tex, unit2, layer, mipmapped) {
      gl.activeTexture(gl.TEXTURE0 + unit2);
      if (!tex) {
        tex = gl.createTexture();
        gl.bindTexture(gl.TEXTURE_2D, tex);
        gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
        gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
        gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
        gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, mipmapped ? gl.LINEAR_MIPMAP_LINEAR : gl.LINEAR);
      } else gl.bindTexture(gl.TEXTURE_2D, tex);
      gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA8, gl.RGBA, gl.UNSIGNED_BYTE, layer);
      if (mipmapped) gl.generateMipmap(gl.TEXTURE_2D);
      return tex;
    }
    const views = /* @__PURE__ */ new Set();
    const reducedMotion = window.matchMedia("(prefers-reduced-motion: reduce)");
    let raf = 0;
    const wake = () => {
      if (!raf) raf = requestAnimationFrame(tick);
    };
    glCanvas.addEventListener("webglcontextlost", (e) => {
      e.preventDefault();
      alive = false;
    });
    glCanvas.addEventListener("webglcontextrestored", () => {
      for (const v of views) {
        v.bgTex = v.fgTex = null;
        v.dirty = true;
      }
      glW = glCanvas.width;
      glH = glCanvas.height;
      alive = setUp();
      wake();
    });
    const io = new IntersectionObserver((entries) => {
      for (const entry of entries) {
        for (const v of views) {
          if (v.canvas === entry.target) {
            v.visible = entry.isIntersecting;
            if (v.visible) v.dirty = true;
          }
        }
      }
      wake();
    });
    const themeChanged = () => {
      views.forEach((v) => v.dirty = true);
      wake();
    };
    new MutationObserver(themeChanged).observe(document.documentElement, {
      attributes: true,
      attributeFilter: ["data-theme"],
      subtree: true
    });
    new MutationObserver(themeChanged).observe(document.documentElement, { attributes: true, attributeFilter: ["class"] });
    function resizeLayers(v, spec) {
      const dpr = Math.min(window.devicePixelRatio || 1, 2);
      const devW = Math.max(2, Math.round(spec.width * dpr));
      const devH = Math.max(2, Math.round(spec.height * dpr));
      if (devW === v.devW && devH === v.devH && dpr === v.dpr) return;
      v.devW = devW;
      v.devH = devH;
      v.dpr = dpr;
      v.canvas.width = devW;
      v.canvas.height = devH;
      for (const c of [v.bgCanvas, v.fgCanvas]) {
        c.width = devW;
        c.height = devH;
      }
    }
    const pointer = { x: 0, y: 0, active: false, moved: false, mix: 0 };
    window.addEventListener(
      "pointermove",
      (e) => {
        pointer.x = e.clientX;
        pointer.y = e.clientY;
        pointer.active = true;
        pointer.moved = true;
        wake();
      },
      { passive: true }
    );
    window.addEventListener(
      "scroll",
      () => {
        pointer.moved = true;
        wake();
      },
      { passive: true, capture: true }
    );
    document.documentElement.addEventListener("pointerleave", () => {
      pointer.active = false;
      pointer.moved = true;
      wake();
    });
    for (const type of ["pointerdown", "pointerup", "pointercancel", "pointerout"]) {
      window.addEventListener(type, wake, { passive: true, capture: true });
    }
    const beam = { x: 0, y: 0, over: null, id: -1 };
    window.addEventListener(
      "pointermove",
      (e) => {
        if (!LIGHT.on || e.pointerId !== beam.id) return;
        beam.x = e.clientX;
        beam.y = e.clientY;
        beam.over = e.target;
      },
      { passive: true, capture: true }
    );
    window.addEventListener(
      "pointerdown",
      (e) => {
        if (!LIGHT.on || e.button !== 0 || HANDED_ON.has(e)) return;
        beam.x = e.clientX;
        beam.y = e.clientY;
        beam.over = e.target;
        beam.id = e.pointerId;
      },
      { passive: true, capture: true }
    );
    const lift = (e) => {
      if (e.pointerId !== beam.id) return;
      beam.id = -1;
      for (const v of views) v.light.press = false;
    };
    window.addEventListener("pointerup", lift, { passive: true, capture: true });
    window.addEventListener("pointercancel", lift, { passive: true, capture: true });
    const key = (e) => {
      if (e.key !== " " && e.key !== "Enter") return;
      const down = e.type === "keydown";
      if (down && (!LIGHT.on || e.repeat)) return;
      const focused = document.activeElement;
      for (const v of views) {
        const host = v.canvas.parentElement;
        const held2 = down && !!focused && !!host && (host.contains(focused) || focused.contains(host));
        if (held2 && !v.light.key && !v.light.press) v.light.x = v.light.y = 0;
        v.light.key = held2;
      }
      wake();
    };
    window.addEventListener("keydown", key, true);
    window.addEventListener("keyup", key, true);
    window.addEventListener(
      "focusout",
      () => {
        for (const v of views) v.light.key = false;
        wake();
      },
      true
    );
    function pointerLight(v, spec, dt, still) {
      const l = v.light;
      const u = v.u.light;
      if (!LIGHT.on && l.glow.x === 0 && u[3] === 0) return { changed: false, moving: false };
      if (LIGHT.on && v.lensHx > 0 && beam.id !== -1 && !l.press) {
        const rect = v.canvas.getBoundingClientRect();
        const cx = rect.left + v.lensX * spec.unit;
        const cy = rect.top + v.lensY * spec.unit;
        const host = v.canvas.parentElement;
        const over = Math.abs(beam.x - cx) <= v.lensHx * spec.unit && Math.abs(beam.y - cy) <= v.lensHy * spec.unit && !!host && beam.over instanceof Node && host.contains(beam.over) && !host.matches(':disabled, [data-disabled], [aria-disabled="true"]');
        if (over) {
          l.press = true;
          l.x = beam.x - cx;
          l.y = beam.y - cy;
        }
      }
      const held2 = l.press || l.key;
      const target = LIGHT.on && held2 ? LIGHT.press : 0;
      let moving = false;
      if (still) {
        l.glow.x = target;
        l.glow.v = 0;
      } else {
        moving = stepSpring(l.glow, target, held2 ? { omega: 2 * Math.PI / Math.max(LIGHT.rise, 0.01), zeta: Math.min(1, Math.max(0.05, 1 - LIGHT.riseBounce)) } : { omega: 2 * Math.PI / Math.max(LIGHT.fade, 0.01), zeta: 1 }, dt);
      }
      const shine = Math.min(1, Math.max(0, l.glow.x));
      const strength = themeOf(v.canvas) === "dark" ? LIGHT.strengthDark : LIGHT.strength;
      const span = Math.min(Math.max(LIGHT.sizeMin, LIGHT.sizeMax), Math.max(LIGHT.sizeMin, LIGHT.size * 2 * Math.max(v.lensHx, v.lensHy) * spec.unit));
      const next = shine > 0 ? [l.x / spec.unit, l.y / spec.unit, span / spec.unit, shine * Math.min(1, Math.max(0, strength))] : [0, 0, 1, 0];
      const changed = next[0] !== u[0] || next[1] !== u[1] || next[2] !== u[2] || next[3] !== u[3];
      if (changed) for (let i = 0; i < 4; i++) u[i] = next[i];
      return { changed, moving };
    }
    function aimLight(v, spec) {
      const rect = v.canvas.getBoundingClientRect();
      const dx = pointer.x - (rect.left + v.lensX * spec.unit);
      const dy = pointer.y - (rect.top + v.lensY * spec.unit);
      const d = Math.hypot(dx, dy);
      const aim = d > 0.5 ? Math.round(Math.atan2(dy, dx) * (360 / Math.PI)) : v.aim;
      const mix = spec.cursorLight ? pointer.mix : 0;
      const same = mix === v.u.lightMix && (mix === 0 || aim === v.aim);
      if (aim !== v.aim) {
        v.aim = aim;
        v.u.lightDir[0] = Math.cos(aim * Math.PI / 360);
        v.u.lightDir[1] = Math.sin(aim * Math.PI / 360);
      }
      v.u.lightMix = mix;
      return !same;
    }
    function present(v) {
      if (!alive || !v.bgTex || !v.fgTex) return;
      if (glW < v.devW || glH < v.devH) {
        glW = glCanvas.width = Math.max(glW, v.devW);
        glH = glCanvas.height = Math.max(glH, v.devH);
      }
      gl.viewport(0, glH - v.devH, v.devW, v.devH);
      gl.activeTexture(gl.TEXTURE0);
      gl.bindTexture(gl.TEXTURE_2D, v.bgTex);
      gl.activeTexture(gl.TEXTURE1);
      gl.bindTexture(gl.TEXTURE_2D, v.fgTex);
      const u = v.u;
      block.set(u.size, at.uSize);
      block[at.uUnit] = u.unit;
      block[at.uDevicePx] = u.devicePx;
      block[at.uBlurShift] = u.blurShift;
      block.set(u.center, at.uCenter);
      block.set(u.half, at.uHalf);
      block[at.uRadius] = u.radius;
      block[at.uBevel] = u.bevel;
      block[at.uRefract] = u.refract;
      block[at.uMag] = u.mag;
      block[at.uDisp] = u.disp;
      block[at.uBlurC] = u.blurC;
      block[at.uBlurE] = u.blurE;
      block[at.uFrost] = u.frost;
      block[at.uRim] = u.rim;
      block[at.uCaustic] = u.caustic;
      block[at.uInner] = u.inner;
      block[at.uTopRefl] = u.topRefl;
      block[at.uShOp] = u.shOp;
      block[at.uShSoft] = u.shSoft;
      block[at.uShOff] = u.shOff;
      block.set(u.stretch, at.uStretch);
      block.set(u.shift, at.uShift);
      block.set(u.frostCenter, at.uFrostCenter);
      block.set(u.frostEdge, at.uFrostEdge);
      block.set(u.surface, at.uSurface);
      block[at.uLensOn] = u.lensOn;
      block.set(u.lightDir, at.uLightDir);
      block[at.uLightMix] = u.lightMix;
      block.set(u.light, at.uLight);
      block[at.uFgHide] = u.fgHide;
      gl.bufferSubData(gl.UNIFORM_BUFFER, 0, block);
      gl.drawArrays(gl.TRIANGLES, 0, 6);
      v.ctx.clearRect(0, 0, v.devW, v.devH);
      v.ctx.drawImage(glCanvas, 0, 0, v.devW, v.devH, 0, 0, v.devW, v.devH);
    }
    function render(v, refresh) {
      const t0 = performance.now();
      const spec = v.spec();
      resizeLayers(v, spec);
      const theme = themeOf(v.canvas);
      const tokens = glassTokens[theme];
      const bg = v.bgCanvas.getContext("2d");
      const fg = v.fgCanvas.getContext("2d");
      for (const ctx of [bg, fg]) {
        ctx.setTransform(1, 0, 0, 1, 0, 0);
        ctx.clearRect(0, 0, v.devW, v.devH);
        ctx.setTransform(v.dpr, 0, 0, v.dpr, 0, 0);
      }
      const lens = spec.draw(bg, fg, tokens, theme);
      if (alive) {
        v.bgTex = upload(v.bgTex, 0, v.bgCanvas, true);
        v.fgTex = upload(v.fgTex, 1, v.fgCanvas, false);
      }
      const u = v.u;
      u.size[0] = v.devW;
      u.size[1] = v.devH;
      u.unit = spec.unit * v.dpr;
      u.devicePx = 1 / (spec.unit * v.dpr);
      u.blurShift = Math.log2(Math.max(spec.unit * v.dpr / SHADER_DPR_REF, 1e-3));
      u.center[0] = lens.x;
      u.center[1] = lens.y;
      u.half[0] = Math.max(lens.hx, 0.5);
      u.half[1] = Math.max(lens.hy, 0.5);
      u.radius = Math.max(0, Math.min(lens.radius, Math.min(lens.hx, lens.hy) - 0.5));
      u.bevel = Math.max(lens.bevel, 1);
      u.refract = lens.refract;
      u.mag = lens.mag;
      u.disp = lens.disp;
      u.blurC = lens.blurCenter;
      u.blurE = lens.blurEdge;
      u.frost = lens.frost;
      u.rim = lens.rim;
      u.caustic = lens.caustic;
      u.inner = lens.inner;
      u.topRefl = lens.topRefl;
      u.shOp = lens.shadowOpacity;
      u.shSoft = lens.shadowSoftness;
      u.shOff = lens.shadowOffset;
      u.stretch[0] = lens.stretchX;
      u.stretch[1] = lens.stretchY;
      u.shift[0] = lens.shiftX;
      u.shift[1] = 0;
      setVec3(u.frostCenter, lens.frostCenter ?? tokens.frostCenter);
      setVec3(u.frostEdge, lens.frostEdge ?? tokens.frostEdge);
      if (refresh || !v.surface) v.surface = getComputedStyle(v.canvas).getPropertyValue("--glass-surface").trim() || tokens.surface;
      setVec3(u.surface, v.surface.startsWith("#") ? v.surface : tokens.surface);
      u.lensOn = lens.visible === false ? 0 : 1;
      u.fgHide = spec.fgUnderLens ?? 0;
      v.lensX = lens.x;
      v.lensY = lens.y;
      v.lensHx = lens.visible === false ? 0 : lens.hx * lens.stretchX;
      v.lensHy = lens.visible === false ? 0 : lens.hy * lens.stretchY;
      aimLight(v, spec);
      present(v);
      v.renders++;
      v.renderMs += performance.now() - t0;
    }
    let last = 0;
    function tick(now) {
      raf = 0;
      const dt = last ? Math.min((now - last) / 1e3, 1 / 30) : 1 / 60;
      last = now;
      const mixTarget = pointer.active ? 1 : 0;
      const mixBefore = pointer.mix;
      pointer.mix = reducedMotion.matches || document.documentElement.classList.contains("still") ? mixTarget : pointer.mix + (mixTarget - pointer.mix) * Math.min(1, dt * 6);
      if (Math.abs(pointer.mix - mixTarget) < 2e-3) pointer.mix = mixTarget;
      const relight = pointer.moved || pointer.mix !== mixBefore;
      pointer.moved = false;
      let running = pointer.mix !== mixTarget;
      for (const v of views) {
        const spec = v.spec();
        const moving = spec.step?.(dt, reducedMotion.matches || document.documentElement.classList.contains("still")) ?? false;
        if (moving) running = true;
        if (!v.visible) continue;
        const lit = pointerLight(v, spec, dt, reducedMotion.matches || document.documentElement.classList.contains("still"));
        if (lit.moving) running = true;
        if (moving || v.dirty || spec.alwaysRender) {
          const refresh = v.dirty;
          v.dirty = false;
          render(v, refresh);
          if (spec.alwaysRender) running = true;
        } else if (relight && v.devW > 0) {
          const spec2 = v.spec();
          if (spec2.cursorLight && aimLight(v, spec2) || lit.changed) present(v);
        } else if (lit.changed && v.devW > 0) {
          present(v);
        }
      }
      if (running) raf = requestAnimationFrame(tick);
      else last = 0;
    }
    wake();
    return {
      async createView(canvas, spec) {
        const view = {
          canvas,
          ctx: canvas.getContext("2d", { willReadFrequently: false }),
          spec,
          bgCanvas: makeLayer(),
          fgCanvas: makeLayer(),
          bgTex: null,
          fgTex: null,
          u: createUniforms(),
          devW: 0,
          devH: 0,
          dpr: 0,
          dirty: true,
          visible: true,
          surface: "",
          lensX: 0,
          lensY: 0,
          aim: 9999,
          lensHx: 0,
          lensHy: 0,
          light: { glow: { x: 0, v: 0 }, x: 0, y: 0, press: false, key: false },
          renders: 0,
          renderMs: 0
        };
        views.add(view);
        io.observe(canvas);
        resizeLayers(view, spec());
        wake();
        return {
          invalidate: () => {
            view.dirty = true;
            wake();
          },
          stats: () => ({ renders: view.renders, ms: view.renderMs }),
          dispose: () => {
            views.delete(view);
            io.unobserve(canvas);
            gl.deleteTexture(view.bgTex);
            gl.deleteTexture(view.fgTex);
          }
        };
      }
    };
  }
  var runtime = null;
  function getGlassRuntime() {
    runtime ??= createRuntime();
    return runtime;
  }

  // draw.ts
  function roundRect(ctx, x, y, w, h, r) {
    const rr = Math.max(0, Math.min(r, w / 2, h / 2));
    ctx.beginPath();
    ctx.roundRect(x, y, Math.max(w, 0), Math.max(h, 0), rr);
  }
  function drawTrack(ctx, o) {
    const { x, y, length, height, fillEnd } = o;
    roundRect(ctx, x, y - height / 2, length, height, height / 2);
    ctx.fillStyle = o.track;
    ctx.fill();
    const end = Math.max(x + height, fillEnd);
    if (fillEnd <= x || (o.fillOpacity ?? 1) <= 0) return;
    ctx.save();
    ctx.globalAlpha = o.fillOpacity ?? 1;
    roundRect(ctx, x, y - height / 2, end - x, height, height / 2);
    ctx.fillStyle = o.accent;
    ctx.fill();
    ctx.restore();
  }

  // physics.ts
  function stepSpring2(s, target, omega, zeta, dt) {
    const d = s.x - target;
    if (zeta > 0.9995) {
      const b = s.v + omega * d;
      const e = Math.exp(-omega * dt);
      s.x = target + (d + b * dt) * e;
      s.v = (s.v - omega * b * dt) * e;
    } else {
      const wd = omega * Math.sqrt(1 - zeta * zeta);
      const b = (s.v + zeta * omega * d) / wd;
      const e = Math.exp(-zeta * omega * dt);
      const cos = Math.cos(wd * dt);
      const sin = Math.sin(wd * dt);
      const x = (d * cos + b * sin) * e;
      s.x = target + x;
      s.v = e * wd * (b * cos - d * sin) - zeta * omega * x;
    }
    const settled = Math.abs(s.x - target) < 5e-4 * Math.max(1, Math.abs(target)) && Math.abs(s.v) < 5e-3;
    if (settled) {
      s.x = target;
      s.v = 0;
    }
    return !settled;
  }
  var PRESS = { omega: 16, zeta: 0.6 };
  var lerp = (a, b, t) => a + (b - a) * t;
  var saturate = (v) => Math.max(0, Math.min(1, v));
  var sliderOptics = {
    refraction: 37,
    restRefraction: 6,
    bevelWidth: 62,
    cornerRadius: 126,
    magnification: 0,
    dispersion: 0.12,
    blurCenter: 0.35,
    blurEdge: 2.2,
    frostBlur: 4,
    rimIntensity: 0.55,
    topReflection: 0.3,
    innerShading: 0.1,
    causticStrength: 0.08,
    shadowOpacity: 0.12,
    shadowSoftness: 34,
    shadowOffset: 22
  };
  function pressedLens(press, rest2, lens, frostAtRest, o = sliderOptics) {
    const p = Math.max(-0.12, Math.min(1.15, press));
    const pc = saturate(press);
    const hx = lerp(rest2.w / 2, lens.w / 2, p);
    const hy = lerp(rest2.h / 2, lens.h / 2, p);
    const frost = frostAtRest * (1 - pc);
    const clear = 1 - frost;
    return {
      hx,
      hy,
      radius: Math.min(lerp(rest2.h / 2, o.cornerRadius, pc), Math.min(hx, hy) - 1),
      bevel: Math.max(lerp(rest2.h * 0.42, o.bevelWidth, pc), 2),
      refract: lerp(o.restRefraction, o.refraction, pc) * lerp(0.06, 1, clear),
      mag: o.magnification * pc,
      disp: o.dispersion * clear,
      blurCenter: lerp(o.blurCenter, o.frostBlur, frost),
      blurEdge: lerp(o.blurEdge, o.frostBlur, frost),
      frost,
      rim: o.rimIntensity * lerp(0.04, 1, clear),
      caustic: o.causticStrength * clear,
      // A fully frosted (white) pill is flat: no inner shading bands or top dimming.
      inner: o.innerShading * clear,
      topRefl: o.topReflection * clear,
      // Only clear glass casts a shadow; a frosted pill sits flat.
      shadowOpacity: o.shadowOpacity * lerp(0.55, 1, pc) * clear,
      shadowSoftness: o.shadowSoftness * lerp(0.6, 1, pc),
      shadowOffset: o.shadowOffset * lerp(0.5, 1, pc)
    };
  }

  // reel.ts
  var REEL = {
    /** Milliseconds a drum takes for one number. */
    stepDur: 130,
    /** Milliseconds between one column starting and the next. */
    stagger: 90,
    ease: [0.35, -0.02, 0.43, 1],
    /** The neighbours of the digit in the middle: how small, how far (em), how dim. */
    sideScale: 0.7,
    sideOffset: 0.52,
    sideOpacity: 0.17,
    /** The digit in the middle while the drum turns: its size and its blur (em). */
    centerScale: 0.9,
    centerBlur: 0.042,
    /** The target pulling back before it lands: how long, how small, how far up (em). */
    anticDur: 100,
    anticScale: 0.94,
    anticLift: 0.125,
    /** The spring it lands on, and how far past its size it goes. */
    landDur: 740,
    landPeak: 1.03
  };
  var sideBlur = (em) => Math.max(0.067 * em, 0.171 * em - 2.1);
  var STEP = 50 * Math.PI / 180;
  var ENTER_MS = 120;
  var FADE_END = 1.8;
  var LAND_AT = 0.6;
  var ARRIVE_AT = 0.29;
  var CLEAR_MS = 200;
  var CSS = `
.t-reel{--reel-cell:1.2em;display:inline-flex;align-items:center;height:var(--reel-cell);font-variant-numeric:tabular-nums;white-space:pre}
.t-reel-col{position:relative;display:inline-block;height:var(--reel-cell);line-height:var(--reel-cell)}
.t-reel-sizer{visibility:hidden}
.t-reel-digit{position:absolute;inset:0;display:flex;align-items:center;justify-content:center;will-change:transform,filter,opacity}
.t-reel-sep{display:inline-block;height:var(--reel-cell);line-height:var(--reel-cell)}
@media (prefers-reduced-motion:reduce){.t-reel-digit{filter:none!important}}
`;
  function bezier([x1, y1, x2, y2]) {
    const at = (a, b, t) => 3 * a * t * (1 - t) * (1 - t) + 3 * b * t * t * (1 - t) + t * t * t;
    return (x) => {
      if (x <= 0) return 0;
      if (x >= 1) return 1;
      let lo = 0;
      let hi = 1;
      let t = x;
      for (let i = 0; i < 20; i++) {
        if (at(x1, x2, t) < x) lo = t;
        else hi = t;
        t = (lo + hi) / 2;
      }
      return at(y1, y2, t);
    };
  }
  var ease = bezier(REEL.ease);
  function smooth(x) {
    x = Math.max(0, Math.min(1, x));
    return x * x * (3 - 2 * x);
  }
  function wave(s) {
    return s >= 1 ? 0 : Math.exp(-3 * s) * Math.cos(3 * Math.PI * s) * (1 - s);
  }
  var WAVE_TROUGH = (() => {
    let low = 0;
    for (let i = 1; i < 400; i++) low = Math.min(low, wave(i / 400));
    return -low;
  })();
  var isDigit = (ch) => ch >= "0" && ch <= "9";
  function buildColumns(el, str) {
    el.replaceChildren();
    const cols = [];
    for (const ch of str) {
      if (!isDigit(ch)) {
        const sep = document.createElement("span");
        sep.className = "t-reel-sep";
        sep.textContent = ch;
        el.appendChild(sep);
        continue;
      }
      const col = document.createElement("span");
      col.className = "t-reel-col";
      const sizer = document.createElement("span");
      sizer.className = "t-reel-sizer";
      sizer.textContent = "0";
      col.appendChild(sizer);
      const cells = [];
      for (let d = 0; d < 10; d++) {
        const cell = document.createElement("span");
        cell.className = "t-reel-digit";
        cell.textContent = String(d);
        col.appendChild(cell);
        cells.push(cell);
      }
      el.appendChild(col);
      cols.push({ cells, digit: +ch, pos: +ch, from: +ch, total: 0, dir: 1, start: 0, carried: false, done: true });
    }
    return cols;
  }
  function rest(col, digit) {
    col.pos = digit;
    col.cells.forEach((cell, d) => {
      cell.style.transform = "none";
      cell.style.filter = "none";
      cell.style.zIndex = "";
      cell.style.opacity = d === digit ? "1" : "0";
    });
  }
  function look(dist, middle) {
    const angle = Math.min(dist * STEP, Math.PI / 2);
    const face = (Math.cos(angle) - Math.cos(STEP)) / (1 - Math.cos(STEP));
    return {
      angle,
      scale: REEL.sideScale + (middle - REEL.sideScale) * face,
      back: dist <= 1 ? 1 + (REEL.sideOpacity - 1) * dist : REEL.sideOpacity * (1 - (dist - 1) / (FADE_END - 1))
    };
  }
  function place(col, pos, spread, middle, o, land) {
    const radius = o.offset / Math.sin(STEP);
    col.cells.forEach((cell, d) => {
      let p = ((d - pos) % 10 + 10) % 10;
      if (p > 5) p -= 10;
      const dist = Math.abs(p);
      if (dist >= FADE_END) {
        cell.style.opacity = "0";
        return;
      }
      const l = look(dist, middle);
      let y = (p < 0 ? 1 : -1) * radius * Math.sin(l.angle);
      const blur = (o.centerBlur + (o.sideBlur - o.centerBlur) * Math.min(dist, 1)) * spread;
      const away = Math.max(0, Math.min(1, (dist - 0.3) / 0.5));
      let opacity = l.back * (1 - (1 - spread) * away);
      let scale2 = l.scale;
      let z = 100 - Math.round(dist * 10);
      if (land && d === col.digit) {
        y = y * land.arrive + land.lift;
        scale2 = land.scale;
        opacity = land.opacity;
        z = 200;
      }
      cell.style.transform = `translateY(${y.toFixed(2)}px) scale(${scale2.toFixed(4)})`;
      cell.style.filter = blur > 0.01 ? `blur(${blur.toFixed(2)}px)` : "none";
      cell.style.opacity = opacity.toFixed(3);
      cell.style.zIndex = String(z);
    });
  }
  function step(c, t, o) {
    if (c.done) return false;
    const local = t - c.start;
    if (local <= 0) return true;
    const share = c.total > 0 ? local / (c.total * REEL.stepDur) : 1;
    const left = c.total * (1 - (c.carried ? Math.min(1, share) : ease(share)));
    const pos = c.from + c.dir * (c.total - left);
    c.pos = pos;
    const enter = c.carried ? 1 : Math.min(1, local / ENTER_MS);
    if (c.landAt === void 0 && left < LAND_AT) c.landAt = t;
    const since = c.landAt === void 0 ? -1 : t - c.landAt;
    if (since >= REEL.anticDur + REEL.landDur) {
      rest(c, c.digit);
      c.done = true;
      return false;
    }
    const middle = 1 + (REEL.centerScale - 1) * enter;
    let spread = enter;
    let land = null;
    if (since >= 0) {
      if (!c.landFrom) c.landFrom = look(left, middle);
      const arrive = 1 - smooth(since / (REEL.anticDur + REEL.landDur * ARRIVE_AT));
      if (since < REEL.anticDur) {
        const a = smooth(since / REEL.anticDur);
        land = {
          scale: c.landFrom.scale + (REEL.anticScale - c.landFrom.scale) * a,
          lift: -o.anticLift * a,
          opacity: c.landFrom.back + (1 - c.landFrom.back) * a,
          arrive
        };
      } else {
        const sp = since - REEL.anticDur;
        const sn = sp / REEL.landDur;
        const w = wave(sn);
        land = {
          scale: sn < 1 / 6 ? 1 + (REEL.anticScale - 1) * w : 1 - (REEL.landPeak - 1) * w / WAVE_TROUGH,
          lift: -o.anticLift * w,
          opacity: 1,
          arrive
        };
        spread = 1 - Math.min(1, sp / CLEAR_MS);
      }
    }
    place(c, pos, spread, middle, o, land);
    return true;
  }
  function createCounter(el) {
    const style = document.createElement("style");
    style.textContent = CSS;
    document.head.append(style);
    const s = { text: "", value: 0, cols: null, raf: 0 };
    const follow = true;
    return function updateCounter(value, reduced) {
      const text = String(value);
      if (!reduced && s.cols && text === s.text) {
        s.value = value;
        return;
      }
      cancelAnimationFrame(s.raf);
      const before = s.cols;
      const cols = buildColumns(el, text);
      const dir = follow && value < s.value ? -1 : 1;
      const oldDigits = s.text.replace(/\D/g, "");
      s.cols = cols;
      s.text = text;
      s.value = value;
      if (!before || reduced) {
        cols.forEach((c) => rest(c, c.digit));
        return;
      }
      const em = parseFloat(getComputedStyle(el).fontSize) || 16;
      const o = { offset: REEL.sideOffset * em, sideBlur: sideBlur(em), centerBlur: REEL.centerBlur * em, anticLift: REEL.anticLift * em };
      const now = performance.now();
      cols.forEach((c, i) => {
        const fromEnd = cols.length - 1 - i;
        const was = before[before.length - 1 - fromEnd];
        c.carried = !!was && !was.done;
        if (was && c.carried && was.digit === c.digit && was.start <= now) {
          Object.assign(c, { from: was.from, total: was.total, dir: was.dir, start: was.start, carried: was.carried, landAt: was.landAt, landFrom: was.landFrom, done: false });
          step(c, now, o);
          return;
        }
        c.from = c.carried ? (was.pos % 10 + 10) % 10 : +(oldDigits[oldDigits.length - 1 - fromEnd] ?? 0);
        c.dir = dir;
        c.total = ((c.digit - c.from) * dir % 10 + 10) % 10;
        if (c.carried && c.total > 9.5) {
          c.dir = -dir;
          c.total = 10 - c.total;
        }
        c.start = c.carried ? now : now + i * REEL.stagger;
        c.done = !c.carried && c.from === c.digit;
        if (c.done) rest(c, c.digit);
        else if (c.carried) step(c, now + 0.01, o);
        else rest(c, c.from);
      });
      const tick = () => {
        const t = performance.now();
        let running = false;
        for (const c of cols) if (step(c, t, o)) running = true;
        if (running) s.raf = requestAnimationFrame(tick);
      };
      tick();
    };
  }

  // slider.ts
  var TRACK = 32;
  var REST = { w: 132, h: 68 };
  var held = { w: 245, h: 120 };
  var PRESS_LEAD = 22;
  var MARGIN = { x: 80, top: 80, bottom: 220 };
  var unit = 12 / TRACK;
  var restFrost = 1;
  var scale = 1;
  var optics = { ...sliderOptics, refraction: 37, dispersion: 0.12, rimIntensity: 0.55, magnification: 0 };
  var motionStretch = 3;
  var motionSmoothing = 30;
  var pressSpeed = PRESS.omega;
  var pressBounce = 1 - PRESS.zeta;
  var color = "#3291FF";
  async function mount() {
    const input = document.querySelector("#ml");
    const track = document.querySelector(".glass-track");
    const canvas = track.querySelector("canvas");
    const counter = createCounter(document.querySelector(".t-reel"));
    const min = Number(input.min), max = Number(input.max), step2 = Number(input.step);
    let current = input.valueAsNumber;
    let areaW = track.getBoundingClientRect().width, length = areaW / unit;
    let fraction = (current - min) / (max - min);
    const drag = { current: null };
    const sim = { current: { value: { x: fraction, v: 0 }, press: { x: 0, v: 0 }, stretch: 0, pressed: false } };
    const reduced = () => document.documentElement.classList.contains("still");
    const setCurrent = (value) => {
      if (value === input.valueAsNumber) return;
      input.valueAsNumber = value;
      input.dispatchEvent(new Event("input", { bubbles: true }));
    };
    const glassCenter = () => {
      const s = sim.current;
      const lens = pressedLens(s.press.x, REST, held, restFrost, optics);
      const pc = saturate(s.press.x);
      const inset = lens.hx * (1 - 0.44 * pc);
      return { lens, x: Math.min(length - inset, Math.max(inset, s.value.x * length - PRESS_LEAD * scale * pc)) };
    };
    const spec = () => {
      return {
        width: areaW + MARGIN.x * 2 * unit,
        height: (MARGIN.top + MARGIN.bottom) * unit,
        unit,
        cursorLight: true,
        step(dt, reduced2) {
          const s = sim.current;
          const pressTarget = s.pressed ? 1 : 0;
          if (reduced2) {
            s.value = { x: fraction, v: 0 };
            s.press = { x: pressTarget, v: 0 };
            s.stretch = 0;
            return false;
          }
          const moving = stepSpring2(s.value, fraction, Math.max(motionSmoothing, 0.01), 1, dt);
          const speed = s.value.v * length;
          const stretch = Math.max(-0.04, Math.min(0.04, speed * 3e-5 * motionStretch));
          s.stretch += (stretch - s.stretch) * Math.min(1, dt * 18);
          const zeta = Math.min(1, Math.max(0.05, 1 - pressBounce));
          const pressing = stepSpring2(s.press, pressTarget, Math.max(pressSpeed, 0.01), zeta, dt);
          return moving || pressing || Math.abs(s.stretch) > 1e-4;
        },
        draw(bg, _fg, tokens) {
          const s = sim.current;
          drawTrack(bg, {
            x: MARGIN.x * unit,
            y: MARGIN.top * unit,
            length: areaW,
            height: TRACK * unit,
            fillEnd: (MARGIN.x + s.value.x * length) * unit,
            track: tokens.track,
            accent: color ?? tokens.accent
          });
          const { lens, x } = glassCenter();
          return {
            ...lens,
            x: MARGIN.x + x,
            y: MARGIN.top,
            stretchX: 1 + Math.abs(s.stretch),
            stretchY: 1 - Math.abs(s.stretch) * 0.45,
            shiftX: s.stretch * -60,
            // The resting thumb is a white pill in both themes; it turns to glass only while held.
            frostCenter: "#ffffff",
            frostEdge: "#e9ebef"
          };
        }
      };
    };
    const runtime2 = await getGlassRuntime();
    const handle = await runtime2.createView(canvas, spec);
    function repaint() {
      current = input.valueAsNumber;
      fraction = saturate((current - min) / (max - min));
      counter(current, reduced());
      handle.invalidate();
    }
    const setFraction = (f) => {
      const raw = min + saturate(f) * (max - min);
      setCurrent(Math.min(max, Math.max(min, Math.round(raw / step2) * step2)));
    };
    const localX = (e) => e.clientX - e.currentTarget.getBoundingClientRect().left;
    const onPointerDown = (e) => {
      if (e.button !== 0 || drag.current) return;
      e.currentTarget.setPointerCapture(e.pointerId);
      sim.current.pressed = true;
      const x = localX(e);
      const { lens, x: gx } = glassCenter();
      let start = fraction;
      if (Math.abs(x / unit - gx) > lens.hx + 8) {
        start = x / areaW;
        setFraction(start);
      }
      drag.current = { id: e.pointerId, startX: x, startFraction: start, before: current, moved: false };
      e.preventDefault();
      repaint();
    };
    const onPointerMove = (e) => {
      const d = drag.current;
      if (!d || e.pointerId !== d.id) return;
      const dx = localX(e) - d.startX;
      if (Math.abs(dx) > 3) d.moved = true;
      setFraction(d.startFraction + dx / areaW);
    };
    const onPointerUp = (e) => {
      const d = drag.current;
      if (d && e.pointerId !== d.id) return;
      if (d && e.type === "pointercancel" && !d.moved) setCurrent(d.before);
      drag.current = null;
      sim.current.pressed = false;
      repaint();
    };
    const resize = () => {
      areaW = track.getBoundingClientRect().width;
      length = Math.max(areaW / unit, 1);
      repaint();
    };
    new ResizeObserver(resize).observe(track);
    new MutationObserver(repaint).observe(document.documentElement, { attributes: true, attributeFilter: ["class"] });
    input.addEventListener("volumechange", repaint);
    track.addEventListener("pointerdown", onPointerDown);
    track.addEventListener("pointermove", onPointerMove);
    track.addEventListener("pointerup", onPointerUp);
    track.addEventListener("pointercancel", onPointerUp);
    track.addEventListener("lostpointercapture", onPointerUp);
    track.closest(".volume").classList.add("rendered");
    resize();
  }
  mount().catch((error) => {
    console.warn("Glass slider unavailable", error.message);
    document.querySelector(".volume").classList.add("flat");
  });
})();
