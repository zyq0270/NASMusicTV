package com.nasmusic.tv.visualizer.lighthouse.glsl

/**
 * E57「灯塔」14 段着色器常量 —— 从原型 `docs/archive/海上灯塔 · 从黄昏到暴风雨夜.html` 逐行抽取，
 * 并完成 ES 1.00 → ES 3.00 的机械改写（方案 §3.4 / §7.1 / §7.2）。
 *
 * ## 改写清单（原型实测 44 处 + 4 处注入）
 * - `gl_FragColor` → `outColor`（8 处；声明与 `#version` 由 [LighthouseShaders] 统一前置）
 * - `texture2D(` → `texture(`（14 处）
 * - `varying` → `in`（片元）/ `out`（顶点）（21 处）
 * - `attribute` → `in`（1 处）
 * - 原型由 three.js 自动注入的 `position` / `normal` / `uv` / `modelMatrix` ⇒ 段首显式声明，
 *   `modelMatrix` 换成 `uModel`（§7.1 #10）
 * - 原型由 three.js `defines` 注入的 `NW` / `STEPS` / `LSTEPS` / `BEAM_STEPS` / `BEAM_RANGE`
 *   ⇒ 由 [LighthouseShaders] 在拼接时前置（8 / 44·4 / 28·3 / 24·1400）
 *
 * ⛔ 一个系数都不许调（§7.2 #1）；注释与实现冲突以实现为准（§7.2 #4）。
 *
 * 生成脚本：`tools/lighthouse/gen_glsl.js`（勿手改本文件）。
 */
internal object LighthouseGlsl {

    /** ki · SKY_COMMON —— 天空公共头（渐变 / 雾 / 光束剖面 / hg 相函数）（原型 `ki`：3249 字符 / 97 行） */
    const val SKY_COMMON = """precision highp sampler3D;

#define PI 3.14159265359
#define SKY_AZ 1.75
#define SKY_EL 1.40

uniform float uTime;
uniform vec3 uCamPos;
uniform vec3 uCamFwd;
uniform vec3 uCamRight;
uniform vec3 uCamUp;
uniform vec2 uTanHalf;
uniform float uPixelAngle;
uniform float uAspect;

uniform vec3 uSunDir;
uniform vec3 uSunLight;
uniform vec3 uSunGlow;
uniform vec3 uSunDisk;
uniform vec3 uSkyZenith;
uniform vec3 uSkyHorizon;
uniform vec3 uSkyHorizonSun;
uniform vec3 uSkyMid;
uniform vec3 uSkyMidSun;
uniform vec3 uAmbSky;
uniform float uFogDensity;

uniform float uFlash;
uniform vec3 uFlashDir;
uniform vec3 uFlashColor;
uniform float uCloudGlow;
uniform vec3 uFlashPos;

uniform vec3 uLampPos;
uniform vec3 uBeamDir;
uniform vec3 uLampColor;
uniform float uLampPower;
uniform float uBeamOuter;
uniform float uBeamK;
uniform float uBeamR0;

uniform float uRain;
uniform float uWind;
uniform float uMist;

float saturate(float x) { return clamp(x, 0.0, 1.0); }
float remap(float x, float a, float b, float c, float d) { return c + (x - a) / (b - a) * (d - c); }
float hash11(float p) { p = fract(p * 0.1031); p *= p + 33.33; p *= p + p; return fract(p); }
float hash21(vec2 p) { vec3 p3 = fract(vec3(p.xyx) * 0.1031); p3 += dot(p3, p3.yzx + 33.33); return fract((p3.x + p3.y) * p3.z); }
vec2 hash22(vec2 p) { vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973)); p3 += dot(p3, p3.yzx + 33.33); return fract((p3.xx + p3.yz) * p3.zy); }
float ign(vec2 p) { return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715)))); }
float hg(float c, float g) { float g2 = g * g; return (1.0 - g2) / pow(max(1.0 + g2 - 2.0 * g * c, 1e-4), 1.5); }

vec3 viewRay(vec2 uv) {
  vec2 ndc = uv * 2.0 - 1.0;
  return normalize(uCamFwd + ndc.x * uTanHalf.x * uCamRight + ndc.y * uTanHalf.y * uCamUp);
}

// Analytic sky (no clouds): horizon colour varies with azimuth, glow around the sun.
vec3 skyGradient(vec3 rd) {
  float y = max(rd.y, 0.0);
  vec2 sh = normalize(uSunDir.xz);
  vec2 rh = normalize(rd.xz + vec2(1e-5, 0.0));
  float az = saturate(dot(rh, sh));
  vec3 hor = mix(uSkyHorizon, uSkyHorizonSun, az * az * az);
  vec3 mid = mix(uSkyMid, uSkyMidSun, az * az);
  vec3 col = mix(hor, mid, smoothstep(0.0, 0.16, y));
  col = mix(col, uSkyZenith, smoothstep(0.06, 0.40, y));
  float sd = saturate(dot(rd, uSunDir));
  col += uSunGlow * (0.10 * pow(sd, 8.0) + 0.45 * pow(sd, 60.0) + 2.0 * pow(sd, 600.0));
  return col;
}

// Colour the atmosphere fades to at the horizon in a given direction.
vec3 horizonColor(vec3 rd) {
  return skyGradient(normalize(vec3(rd.x, 0.0, rd.z)));
}

float fogAmount(float dist) { return 1.0 - exp(-dist * uFogDensity); }

// Angular profile of the beam: a narrow Gaussian core with a faint wide skirt.
float beamProfile(float ca) {
  float x = 1.0 - ca;
  return exp(-x / 0.00075) + 0.035 * max(exp(-x / 0.006) - 0.343, 0.0);
}

// Irradiance factor of the rotating lighthouse beam at point P (without colour).
float beamIrradiance(vec3 P, out vec3 Ldir) {
  vec3 v = P - uLampPos;
  float r = length(v);
  Ldir = -v / max(r, 1e-3);
  float ca = dot(v, uBeamDir) / max(r, 1e-3);
  float spot = beamProfile(ca);
  float att = 1.0 / (1.0 + (r * r) / (uBeamR0 * uBeamR0));
  return uLampPower * att * (spot + 0.008);
}
"""

    /** Vo · CLOUD_LIB —— 体积云库（cloudDensity / sunOpticalDepth / renderSky）（原型 `Vo`：4463 字符 / 119 行） */
    const val CLOUD_LIB = """uniform sampler3D uNoise;
uniform float uCloudBase;
uniform float uCloudTop;
uniform float uCoverage;
uniform float uCovVar;
uniform float uCloudSigma;
uniform vec3 uCloudOffset;
uniform vec3 uWeatherOffset;
uniform vec3 uDetailOffset;
uniform vec3 uCloudAmbTop;
uniform vec3 uCloudAmbBot;
uniform vec3 uCloudSun;
uniform float uCloudHaze;
uniform float uMaxDist;
uniform float uGlowR;
uniform float uFlashR;
uniform float uSunRad;

float gCov;
float gShade;
float gW;

float cloudDensity(vec3 p, bool detail) {
  float hf0 = (p.y - uCloudBase) / (uCloudTop - uCloudBase);
  if (hf0 <= -0.2 || hf0 >= 1.2) return 0.0;
  vec3 q = p * (1.0 / 3000.0) + uCloudOffset;
  vec4 n = texture(uNoise, q);
  float w = texture(uNoise, vec3(p.xz * (1.0 / 14000.0) + uWeatherOffset.xy, 0.31)).a;
  gW = w;
  // the weather map also lifts and lowers the cloud base, so it is never a flat sheet
  float hf = hf0 - (w - 0.5) * 0.30;
  if (hf <= 0.0 || hf >= 1.0) return 0.0;
  float cov = saturate(uCoverage + (w - 0.5) * uCovVar);
  gCov = cov;
  gShade = n.a;
  float hg = smoothstep(0.0, 0.14, hf) * (1.0 - 0.85 * smoothstep(0.22, 1.0, hf));
  float d = saturate(remap(n.r * hg, 1.0 - cov, 1.0, 0.0, 1.0));
  if (d <= 0.0) return 0.0;
  if (detail) {
    vec4 h = texture(uNoise, q * 5.3 + uDetailOffset);
    float e = h.g * 0.55 + h.b * 0.30 + h.a * 0.15;
    d = saturate(remap(d, e * 0.34, 1.0, 0.0, 1.0));
  }
  return d;
}

float sunOpticalDepth(vec3 p, float jit) {
  float od = 0.0;
  float s = 55.0;
  for (int i = 0; i < LSTEPS; i++) {
    p += uSunDir * (s * (float(i) + 0.35 + 0.65 * jit));
    od += cloudDensity(p, false) * s;
    s *= 1.85;
  }
  return od;
}

vec3 renderSky(vec3 rd, float jitter, float sunDiskOn) {
  vec3 sky = skyGradient(rd) + uFlashColor * (uFlash * 0.03);
  if (sunDiskOn > 0.5) {
    float sd = dot(rd, uSunDir);
    sky += uSunDisk * smoothstep(cos(uSunRad), cos(uSunRad * 0.82), sd);
  }
  if (rd.y < 0.0008) return sky;
  vec3 ro = uCamPos;
  float t0 = (uCloudBase - ro.y) / rd.y;
  float t1 = min((uCloudTop - ro.y) / rd.y, uMaxDist);
  if (t0 >= uMaxDist) return sky;
  float dt = (t1 - t0) / float(STEPS);
  float T = 1.0;
  vec3 scat = vec3(0.0);
  float tAcc = 0.0;
  float wAcc = 0.0;
  // The whole deck around the strike scatters some light toward the eye. This term depends
  // only on the view direction, so it has no silhouette edge of its own.
  float halo = exp(-(1.0 - dot(rd, normalize(uFlashPos - ro))) / 0.014);
  float cosT = dot(rd, uSunDir);
  float phase = min(0.55 + 0.14 * hg(cosT, 0.72) + 0.25 * hg(cosT, -0.2), 3.0);
  for (int i = 0; i < STEPS; i++) {
    float t = t0 + (float(i) + jitter) * dt;
    vec3 p = ro + rd * t;
    float d = cloudDensity(p, true);
    if (d > 0.002) {
      float covHere = gCov;
      float shade = gShade;
      float wHere = gW;
      float tau = sunOpticalDepth(p, jitter) * uCloudSigma;
      float sunT = exp(-tau) + 0.45 * exp(-tau * 0.22);
      float hf = saturate((p.y - uCloudBase) / (uCloudTop - uCloudBase));
      // thick cloud bellies are darker than thin ones
      float belly = max(smoothstep(0.35, 0.95, covHere), smoothstep(0.35, 0.65, shade)) * (1.0 - hf);
      vec3 L = uCloudSun * (sunT * phase) + mix(uCloudAmbBot, uCloudAmbTop, hf) * (1.0 - 0.5 * belly) * (1.0 - 0.3 * d);
      // Lightning: first a glow inside the cloud, then the main flash. The light spreads
      // sideways through the deck much further than it does vertically - a point light just
      // above a flat cloud base would otherwise draw a hard, dead-straight edge where the
      // base plane cuts the lit volume.
      vec3 dv = (p - uFlashPos) * vec3(0.40, 0.60, 0.40);
      float d2 = dot(dv, dv);
      float glow = uCloudGlow * exp(-d2 / (uGlowR * uGlowR));
      float fl = uFlash * 3.2 / (1.0 + d2 / (uFlashR * uFlashR));
      // the deck is not an even slab, so the light leaks out in patches
      float leak = 0.45 + 1.1 * wHere;
      L += uFlashColor * (glow * 2.4 + fl * 0.8 * leak + uFlash * (0.04 + 0.30 * halo));
      float stepT = exp(-d * uCloudSigma * dt);
      float w = T * (1.0 - stepT);
      scat += w * L;
      tAcc += w * t;
      wAcc += w;
      T *= stepT;
      if (T < 0.01) { T = 0.0; break; }
    }
  }
  float tm = tAcc / max(wAcc, 1e-5);
  float haze = exp(-tm * uCloudHaze) * (1.0 - smoothstep(uMaxDist * 0.2, uMaxDist, tm));
  vec3 hazecol = horizonColor(rd);
  scat = mix(hazecol * (1.0 - T), scat, haze);
  return sky * T + scat;
}
"""

    /** Ho · FULLSCREEN_VS —— 全屏三角形 VS（原型 `Ho`：91 字符 / 6 行） */
    const val FULLSCREEN_VS = """in vec2 position;
in vec2 uv;
out vec2 vUv;
void main() {
  vUv = uv;
  gl_Position = vec4(position.xy, 0.0, 1.0);
}
"""

    /** nh · SKY_FS —— 透视天空 FS（uSkyRect 裁剪，画日盘）（原型 `nh`：308 字符 / 8 行） */
    const val SKY_FS = """in vec2 vUv;
uniform vec2 uSkyRect;
void main() {
  vec2 ndc = vec2(vUv.x * 2.0 - 1.0, mix(uSkyRect.x, uSkyRect.y, vUv.y));
  vec3 rd = normalize(uCamFwd + ndc.x * uTanHalf.x * uCamRight + ndc.y * uTanHalf.y * uCamUp);
  outColor = vec4(renderSky(rd, 0.2 + 0.6 * ign(gl_FragCoord.xy), 1.0), 1.0);
}
"""

    /** ih · SKY_HEMI_FS —— 半球天空 FS（反射贴图用，不画日盘）（原型 `ih`：262 字符 / 8 行） */
    const val SKY_HEMI_FS = """in vec2 vUv;
void main() {
  float az = (vUv.x - 0.5) * 2.0 * SKY_AZ;
  float el = vUv.y * vUv.y * SKY_EL;
  vec3 rd = vec3(sin(az) * cos(el), sin(el), -cos(az) * cos(el));
  outColor = vec4(renderSky(rd, 0.2 + 0.6 * ign(gl_FragCoord.xy), 0.0), 1.0);
}
"""

    /** sh · SKY_BLIT_FS —— 天空贴回场景 FS（原型 `sh`：244 字符 / 9 行） */
    const val SKY_BLIT_FS = """in vec2 vUv;
uniform sampler2D tSky;
uniform vec2 uSkyRect;
void main() {
  float ndcY = vUv.y * 2.0 - 1.0;
  vec2 suv = vec2(vUv.x, (ndcY - uSkyRect.x) / (uSkyRect.y - uSkyRect.x));
  outColor = vec4(texture(tSky, suv).rgb, 1.0);
}
"""

    /** Wo · WAVE_LIB —— 波相位扰动 waveWarp（SEA_VS / SEA_FS 共用）（原型 `Wo`：762 字符 / 15 行） */
    const val WAVE_LIB = """uniform vec4 uWaveA[NW]; // dir.x, dir.z, k, amplitude
uniform vec4 uWaveB[NW]; // omega, phase, Q, wavelength
// ⚠️ 原型注释有误（D8）：实际打包为 (.x=√(g·k), .y=Q, .z=0.9, .w=len)，
//    SEA_VS 读 .y 当相位、读 .z 当 Q。⛔ 以代码为准，不要按注释改。
uniform vec4 uWaveC[NW]; // group scale, group phase
uniform vec4 uDetail[ND]; // dir.x, dir.z, k, slope amplitude

// Slow, large-scale phase warp shared by all waves. It bends the crests so the sum of a
// handful of sines does not fall into a regular lattice.
float waveWarp(vec2 x, out vec2 grad) {
  float a = 0.019 * x.x + 0.011 * x.y + 0.21 * uTime;
  float b = -0.013 * x.x + 0.027 * x.y - 0.16 * uTime + 1.7;
  float c = 0.037 * x.x - 0.031 * x.y + 0.33 * uTime + 4.1;
  grad = 3.2 * cos(a) * vec2(0.019, 0.011) + 2.3 * cos(b) * vec2(-0.013, 0.027) + 1.4 * cos(c) * vec2(0.037, -0.031);
  return 3.2 * sin(a) + 2.3 * sin(b) + 1.4 * sin(c);
}
"""

    /** rh · SEA_VS —— 8 波 Gerstner VS（原型 `rh`：1364 字符 / 40 行） */
    const val SEA_VS = """in vec3 position;
in float aSpacing;
uniform mat4 projectionMatrix;
uniform mat4 viewMatrix;
out vec3 vWorld;
out vec2 vOrig;
out vec3 vNormal;
out float vSpacing;
out float vHeight;

void main() {
  vec2 x0 = position.xz;
  vec3 P = vec3(x0.x, 0.0, x0.y);
  vec3 dPdx = vec3(1.0, 0.0, 0.0);
  vec3 dPdz = vec3(0.0, 0.0, 1.0);
  vec2 gw;
  float w = waveWarp(x0, gw);
  // 8 Gerstner waves with different directions and wavelengths; the normal comes from the
  // exact tangents of the summed displacement. Short waves fade out where the mesh is coarse.
  for (int i = 0; i < NW; i++) {
    vec2 D = uWaveA[i].xy;
    float k = uWaveA[i].z;
    float th = k * (dot(D, x0) + w) - uWaveB[i].x * uTime + uWaveB[i].y;
    float env = 0.7 + 0.3 * sin(uWaveC[i].x * th + uWaveC[i].y);
    float A = uWaveA[i].w * uWaveAmp * env * (1.0 - smoothstep(0.18, 0.5, aSpacing / uWaveB[i].w));
    float s = sin(th);
    float c = cos(th);
    float Q = uWaveB[i].z;
    float kA = k * A * (1.0 + dot(D, gw));
    P.x += Q * A * D.x * c;
    P.z += Q * A * D.y * c;
    P.y += A * s;
    dPdx += vec3(-Q * kA * D.x * D.x * s, kA * D.x * c, -Q * kA * D.x * D.y * s);
    dPdz += vec3(-Q * kA * D.x * D.y * s, kA * D.y * c, -Q * kA * D.y * D.y * s);
  }
  vNormal = normalize(cross(dPdz, dPdx));
  vWorld = P;
  vOrig = x0;
  vSpacing = aSpacing;
  vHeight = P.y;
  gl_Position = projectionMatrix * viewMatrix * vec4(P, 1.0);
}
"""

    /** ah · SEA_FS —— 海面 FS（反射 / 菲涅尔 / SSS / 雨涟漪 / 白浪 / 泡沫）（原型 `ah`：9080 字符 / 221 行） */
    const val SEA_FS = """uniform float uWaveCrest;
uniform float uDetailAmp;
uniform float uWhitecap;
uniform sampler2D tSkyRefl;
uniform vec4 uRock[4];
uniform vec2 uFoamDrift;
uniform float uSunSpec;
uniform float uLampSpec;
uniform vec3 uWaterDeep;
uniform vec3 uWaterScatter;
uniform vec3 uSSSColor;

in vec3 vWorld;
in vec2 vOrig;
in vec3 vNormal;
in float vSpacing;
in float vHeight;

vec2 skyReflUv(vec3 R) {
  float az = atan(R.x, -R.z);
  float el = asin(clamp(R.y, 0.0, 1.0));
  return vec2(az / (2.0 * SKY_AZ) + 0.5, sqrt(el / SKY_EL));
}

// Expanding rings from rain drops hitting the water.
vec2 rippleSlope(vec2 p, float t) {
  vec2 acc = vec2(0.0);
  for (int k = 0; k < 2; k++) {
    float sc = (k == 0) ? 1.7 : 3.1;
    vec2 q = p * sc + float(k) * 17.3;
    vec2 id = floor(q);
    vec2 f = q - id;
    for (int j = -1; j <= 1; j++) {
      for (int i = -1; i <= 1; i++) {
        vec2 o = vec2(float(i), float(j));
        vec2 cid = id + o;
        vec2 h = hash22(cid);
        float ph = t * (0.9 + 0.5 * h.x) + h.y * 13.0;
        float cyc = floor(ph);
        float life = ph - cyc;
        vec2 c = o + 0.15 + 0.7 * hash22(cid + cyc * 7.31);
        vec2 d = f - c;
        float r = length(d);
        float x = (r - life * 0.72) * 15.0;
        float ring = sin(x) * exp(-x * x * 0.11) * (1.0 - life) * (1.0 - life);
        acc += (d / max(r, 1e-3)) * ring;
      }
    }
  }
  return acc;
}

// Foam where the sea meets the reef and the satellite rocks.
float reefFoam(vec2 p, float foamTex) {
  float f = 0.0;
  for (int i = 0; i < 4; i++) {
    vec2 d = p - uRock[i].xy;
    float r = length(d);
    float R = uRock[i].z;
    if (i == 0) {
      float a = atan(d.y, d.x);
      R += 5.0 * sin(2.0 * a + 0.5) + 3.0 * sin(3.0 * a + 1.7) + 2.0 * sin(5.0 * a);
    }
    float sd = r - R;
    if (sd < -5.0) continue;
    float surge = 0.5 + 0.5 * sin(uTime * 0.85 + r * 0.21 + float(i) * 2.1);
    float band = mix(2.0, 4.0 + 5.0 * uWhitecap, surge);
    float m = (1.0 - smoothstep(0.0, band, sd)) * smoothstep(-5.0, -0.5, sd);
    f = max(f, m * (0.4 + 0.9 * foamTex));
  }
  return f;
}

void main() {
  vec3 toCam = uCamPos - vWorld;
  float dist = length(toCam);
  vec3 V = toCam / dist;
  // pixel footprint on the water (metres) used to fade waves that cannot be resolved
  float fp = max(dist * dist * uPixelAngle / max(uCamPos.y - vWorld.y, 2.0), dist * uPixelAngle);

  // base slope from the vertex-shader Gerstner normal, plus the part of each wave the mesh
  // could not carry but this pixel can still resolve
  vec2 slope = vNormal.xz / max(vNormal.y, 0.08);
  float lostVar = 0.0;
  float jxx = 1.0;
  float jzz = 1.0;
  float jxz = 0.0;
  vec2 gw;
  float w = waveWarp(vOrig, gw);
  for (int i = 0; i < NW; i++) {
    vec2 D = uWaveA[i].xy;
    float k = uWaveA[i].z;
    float lam = uWaveB[i].w;
    float fm = 1.0 - smoothstep(0.18, 0.5, vSpacing / lam);
    float fpx = 1.0 - smoothstep(0.35, 1.0, fp / lam);
    float th = k * (dot(D, vOrig) + w) - uWaveB[i].x * uTime + uWaveB[i].y;
    float env = 0.7 + 0.3 * sin(uWaveC[i].x * th + uWaveC[i].y);
    float s = sin(th);
    float c = cos(th);
    float kA = k * uWaveA[i].w * uWaveAmp * env * (1.0 + dot(D, gw));
    slope -= (fpx - fm) * kA * c * D;
    lostVar += (1.0 - fpx) * kA * kA * 0.5;
    float q = uWaveB[i].z * fpx * kA * s;
    jxx -= q * D.x * D.x;
    jzz -= q * D.y * D.y;
    jxz -= q * D.x * D.y;
  }
  // short ripples for glitter
  for (int i = 0; i < ND; i++) {
    vec2 D = uDetail[i].xy;
    float k = uDetail[i].z;
    float kA = uDetail[i].w * uDetailAmp;
    float lam = 6.2831853 / k;
    float fpx = 1.0 - smoothstep(0.35, 1.0, fp / lam);
    float th = k * (dot(D, vOrig) + w * 2.5) - sqrt(9.81 * k) * uTime + float(i) * 1.7;
    slope -= fpx * kA * cos(th) * D;
    lostVar += (1.0 - fpx) * kA * kA * 0.5;
  }
  // irregular wind ripples from the noise volume (gradient of a slice)
  {
    float f1 = 1.0 - smoothstep(0.35, 1.0, fp / 2.2);
    float f2 = 1.0 - smoothstep(0.35, 1.0, fp / 0.7);
    vec3 q1 = vec3(vOrig * (1.0 / 9.0) + uFoamDrift * 0.6, uTime * 0.11);
    vec3 q2 = vec3(vOrig * (1.0 / 2.7) - uFoamDrift * 1.3, 0.5 + uTime * 0.17);
    float e = 0.02;
    float n0 = texture(uNoise, q1).a;
    vec2 g1 = vec2(texture(uNoise, q1 + vec3(e, 0.0, 0.0)).a, texture(uNoise, q1 + vec3(0.0, e, 0.0)).a) - n0;
    n0 = texture(uNoise, q2).a;
    vec2 g2 = vec2(texture(uNoise, q2 + vec3(e, 0.0, 0.0)).a, texture(uNoise, q2 + vec3(0.0, e, 0.0)).a) - n0;
    slope += (g1 * (f1 * 2.6) + g2 * (f2 * 2.2)) * uDetailAmp;
  }
  // rain ripples close to the camera
  float nearFade = 1.0 - smoothstep(50.0, 150.0, dist);
  if (uRain > 0.01 && nearFade > 0.0) {
    slope += rippleSlope(vOrig, uTime) * (0.32 * uRain * nearFade);
  }

  vec3 N = normalize(vec3(-slope.x, 1.0, -slope.y));
  float NdV = max(dot(N, V), 0.0);
  float rough = sqrt(lostVar);

  // Fresnel: grazing angles mirror the sky, steep angles show the water itself
  float F = 0.02 + 0.98 * pow(1.0 - NdV, 5.0);
  F *= 1.0 - 0.42 * smoothstep(0.35, 1.0, 1.0 - NdV); // a rough sea never becomes a perfect mirror
  F *= 1.0 - 0.3 * saturate(rough * 4.0);

  vec3 R = reflect(-V, N);
  R.y = abs(R.y);
  R = normalize(R + vec3(0.0, 0.02 + rough * 0.35, 0.0));
  vec3 refl = texture(tSkyRefl, skyReflUv(R)).rgb;

  // light reaching the water
  vec3 beamL;
  float beamE = beamIrradiance(vWorld, beamL) * uBeamK;
  vec3 flashE = uFlashColor * uFlash * (0.25 + 0.75 * max(dot(N, uFlashDir), 0.0));
  vec3 sunD = uSunLight * (0.35 + 0.65 * max(dot(N, uSunDir), 0.0));
  vec3 skyFill = uAmbSky * (1.0 + 0.8 * max(dot(N, vec3(0.29, 0.77, -0.57)), 0.0));
  vec3 light = skyFill + sunD * 0.4 + uLampColor * beamE * 0.35 + flashE * 0.22;
  vec3 body = (uWaterDeep + uWaterScatter * 0.75) * light;

  // subsurface scattering: light coming through thin crests towards the viewer
  float crest = smoothstep(0.3, 1.0, vHeight / uWaveCrest);
  float backSun = pow(saturate(dot(V, -normalize(uSunDir + N * 0.45))), 4.0);
  float backBeam = pow(saturate(dot(V, -normalize(beamL + N * 0.45))), 3.0);
  float backFlash = pow(saturate(dot(V, -normalize(uFlashDir + N * 0.45))), 2.0);
  vec3 sss = uSSSColor * crest * (uSunLight * backSun * 0.4 + uLampColor * beamE * backBeam * 0.30
             + uFlashColor * uFlash * backFlash * 0.2 + uAmbSky * 0.06);

  vec3 col = mix(body + sss, refl, F);

  // specular glitter (sun, lighthouse lamp, lightning), widened by unresolved slopes
  float a2 = 0.0009 + 2.0 * lostVar + 0.004 * uRain;
  float specTerm = 1.0 / (4.0 * max(NdV, 0.1));
  vec3 H = normalize(uSunDir + V);
  float d2h = max(dot(N, H), 0.0);
  d2h *= d2h;
  float D = exp(-(1.0 - d2h) / (a2 * d2h)) / (PI * a2 * d2h * d2h);
  float Fs = 0.02 + 0.98 * pow(1.0 - max(dot(V, H), 0.0), 5.0);
  col += uSunDisk * (uSunSpec * min(D * Fs * specTerm, 40.0));

  vec3 Hl = normalize(beamL + V);
  float d2l = max(dot(N, Hl), 0.0);
  d2l *= d2l;
  float Dl = exp(-(1.0 - d2l) / (a2 * d2l)) / (PI * a2 * d2l * d2l);
  float Fl = 0.02 + 0.98 * pow(1.0 - max(dot(V, Hl), 0.0), 5.0);
  col += uLampColor * (uLampSpec * beamE * min(Dl * Fl * specTerm, 60.0));

  vec3 Hf = normalize(uFlashDir + V);
  float d2f = max(dot(N, Hf), 0.0);
  d2f *= d2f;
  float Df = exp(-(1.0 - d2f) / (a2 * d2f)) / (PI * a2 * d2f * d2f);
  col += uFlashColor * (uFlash * 0.012 * min(Df * specTerm, 12.0));

  // foam: crests (Jacobian of the Gerstner displacement), reef, distant whitecaps
  float pinch = 1.0 - (jxx * jzz - jxz * jxz);
  float foamThresh = mix(0.40, 0.10, uWhitecap);
  float crestFoam = smoothstep(foamThresh, foamThresh + 0.24, pinch);
  vec4 fn0 = texture(uNoise, vec3(vOrig * 0.03 + uFoamDrift * 0.35, 0.7 + uTime * 0.01));
  vec4 fn1 = texture(uNoise, vec3(vOrig * 0.085 + uFoamDrift, uTime * 0.015));
  vec4 fn2 = texture(uNoise, vec3(vOrig * 0.31 - uFoamDrift * 1.7, 0.37 + uTime * 0.02));
  float foamTex = fn0.r * 0.45 + fn1.g * 0.35 + fn2.b * 0.20;
  float foam = crestFoam * smoothstep(0.25, 0.75, foamTex + crestFoam * 0.6 - 0.25);
  float trail = smoothstep(foamThresh - 0.10, foamThresh + 0.12, pinch) * smoothstep(0.50, 0.85, fn0.r) * 0.45 * uWhitecap;
  foam = max(foam, trail * (0.4 + 0.6 * foamTex));
  float farMix = smoothstep(6.0, 25.0, fp);
  // distant whitecaps are thinner than a pixel: an unfiltered, stretched speckle reads as short dashes
  float speck = textureLod(uNoise, vec3(vOrig.x / 300.0 + uFoamDrift.x, vOrig.y / 10.0 + uFoamDrift.y, 0.61), 0.0).g;
  float farCluster = smoothstep(0.30, 0.70, texture(uNoise, vec3(vOrig * 0.0016 + uFoamDrift * 0.05, 0.13)).r);
  float farFoam = uWhitecap * 0.20 * smoothstep(0.56, 0.66, speck) * farCluster;
  foam = mix(foam, farFoam, farMix);
  foam = max(foam, reefFoam(vOrig, foamTex));

  vec3 foamLight = uAmbSky * 4.5 + uSunLight * (0.3 + 0.7 * max(dot(N, uSunDir), 0.0)) * 0.8
                 + uLampColor * beamE * 0.5 + flashE * 0.45;
  col = mix(col, vec3(0.9, 0.94, 0.95) * foamLight, saturate(foam));

  col = mix(col, horizonColor(-V), fogAmount(dist));
  outColor = vec4(col, 1.0);
}
"""

    /** oh · MESH_VS —— 灯塔 / 礁石 / 悬崖 VS（原型 `oh`：228 字符 / 9 行） */
    const val MESH_VS = """in vec3 position;
in vec3 normal;
uniform mat4 uModel;
uniform mat4 projectionMatrix;
uniform mat4 viewMatrix;
out vec3 vWorld;
out vec3 vNormal;
void main() {
  vec4 wp = uModel * vec4(position, 1.0);
  vWorld = wp.xyz;
  vNormal = normalize(mat3(uModel) * normal);
  gl_Position = projectionMatrix * viewMatrix * wp;
}
"""

    /** lh · MESH_FS —— 5 种 uKind 的网格 FS（原型 `lh`：3417 字符 / 84 行） */
    const val MESH_FS = """uniform float uKind;
uniform float uWaveAmp;
in vec3 vWorld;
in vec3 vNormal;

void main() {
  vec3 N = normalize(vNormal);
  vec3 toCam = uCamPos - vWorld;
  float dist = length(toCam);
  vec3 V = toCam / dist;
  vec3 albedo;
  vec3 emissive = vec3(0.0);
  float gloss = 0.0;
  float foamLine = 0.0;

  if (uKind < 0.5) {
    // reef rock
    vec4 n1 = texture(uNoise, vWorld * 0.045);
    vec4 n2 = texture(uNoise, vWorld * 0.23 + 0.37);
    albedo = mix(vec3(0.035, 0.034, 0.036), vec3(0.15, 0.135, 0.12), saturate(n1.r * 0.65 + n2.g * 0.45 - 0.1));
    N = normalize(N + (vec3(n2.r, n2.a, n2.b) - 0.5) * 0.9);
    float h = vWorld.y;
    albedo = mix(albedo, vec3(0.20, 0.19, 0.17), (1.0 - smoothstep(0.4, 2.4, h)) * 0.45 * n1.g);
    gloss = 0.25 + 0.5 * uRain;
    float surge = 0.5 + 0.5 * sin(uTime * 0.85 + vWorld.x * 0.21 + vWorld.z * 0.17);
    foamLine = (1.0 - smoothstep(0.2, 1.3 + 3.0 * surge * uWaveAmp, h)) * smoothstep(0.35, 0.75, n2.b + 0.35 * surge);
  } else if (uKind < 1.5) {
    // white painted tower
    vec4 n1 = texture(uNoise, vec3(vWorld.x * 0.35, vWorld.y * 0.06, vWorld.z * 0.35));
    albedo = vec3(0.80, 0.80, 0.78) * (0.82 + 0.25 * n1.a);
    gloss = 0.15 + 0.4 * uRain;
  } else if (uKind < 2.5) {
    // dark metal
    albedo = vec3(0.035, 0.037, 0.042);
    gloss = 0.6;
  } else if (uKind < 3.5) {
    // lantern glass
    albedo = vec3(0.05, 0.06, 0.07);
    emissive = uLampColor * (uLampPower * 7.0);
    gloss = 0.8;
  } else {
    // cliff top in the foreground
    vec4 n1 = texture(uNoise, vWorld * 0.09);
    vec4 n2 = texture(uNoise, vWorld * 0.55 + 0.21);
    vec4 n3 = texture(uNoise, vWorld * 2.7);
    float grass = smoothstep(0.42, 0.62, n1.a * 0.6 + n2.r * 0.5 + N.y * 0.15);
    vec3 rock = mix(vec3(0.05, 0.047, 0.045), vec3(0.13, 0.12, 0.11), n2.g * 0.6 + n3.b * 0.4);
    vec3 grs = mix(vec3(0.045, 0.06, 0.022), vec3(0.12, 0.115, 0.045), n3.g);
    albedo = mix(rock, grs, grass);
    N = normalize(N + (vec3(n2.r, n3.a, n2.b) - 0.5) * 0.8 + (vec3(n3.r, n3.g, n3.b) - 0.5) * 0.5);
    gloss = 0.1 + 0.35 * uRain;
  }

  vec3 beamL;
  float beamE = beamIrradiance(vWorld, beamL) * uBeamK;
  vec3 toLamp = uLampPos - vWorld;
  float dl2 = dot(toLamp, toLamp);
  vec3 spill = uLampColor * (uLampPower * 55.0 / (1.0 + dl2) * max(dot(N, normalize(toLamp)), 0.0));
  vec3 lit = uSunLight * max(dot(N, uSunDir), 0.0)
           + uAmbSky * ((0.6 + 0.4 * N.y) * 1.25)
           + uFlashColor * uFlash * (0.15 + 0.5 * max(dot(N, uFlashDir), 0.0))
           + uLampColor * (beamE * max(dot(N, beamL), 0.0) * 0.8)
           + spill;
  vec3 col = albedo * lit + emissive;

  if (gloss > 0.0) {
    float F = 0.04 + 0.96 * pow(1.0 - max(dot(N, V), 0.0), 5.0);
    col += uAmbSky * (F * gloss * 1.2);
    vec3 H = normalize(uSunDir + V);
    col += uSunLight * (pow(max(dot(N, H), 0.0), 60.0) * gloss * 1.5);
    vec3 Hf = normalize(uFlashDir + V);
    col += uFlashColor * (uFlash * pow(max(dot(N, Hf), 0.0), 40.0) * gloss * 1.2);
    vec3 Hl = normalize(beamL + V);
    col += uLampColor * (beamE * pow(max(dot(N, Hl), 0.0), 40.0) * gloss * 2.0);
  }
  if (foamLine > 0.0) {
    vec3 fl = vec3(0.9, 0.94, 0.95) * (uAmbSky * 4.5 + uSunLight * 0.6 + uFlashColor * uFlash * 0.45 + uLampColor * beamE * 0.5);
    col = mix(col, fl, foamLine);
  }
  col = mix(col, horizonColor(-V), fogAmount(dist));
  outColor = vec4(col, 1.0);
}
"""

    /** ch · BRIGHT_FS —— 亮部提取 FS（原型 `ch`：503 字符 / 16 行） */
    const val BRIGHT_FS = """in vec2 vUv;
uniform sampler2D tScene;
uniform vec2 uTexel;
void main() {
  vec3 c = vec3(0.0);
  c += texture(tScene, vUv + uTexel * vec2(-1.0, -1.0)).rgb;
  c += texture(tScene, vUv + uTexel * vec2(1.0, -1.0)).rgb;
  c += texture(tScene, vUv + uTexel * vec2(-1.0, 1.0)).rgb;
  c += texture(tScene, vUv + uTexel * vec2(1.0, 1.0)).rgb;
  c *= 0.25;
  c = min(c, vec3(40.0));
  float l = dot(c, vec3(0.2126, 0.7152, 0.0722));
  c *= smoothstep(1.0, 2.4, l);
  outColor = vec4(c, 1.0);
}
"""

    /** hh · BLUR_FS —— 分离高斯 FS（原型 `hh`：440 字符 / 12 行） */
    const val BLUR_FS = """in vec2 vUv;
uniform sampler2D tSrc;
uniform vec2 uDir;
void main() {
  vec3 c = texture(tSrc, vUv).rgb * 0.2270270270;
  c += texture(tSrc, vUv + uDir * 1.3846153846).rgb * 0.3162162162;
  c += texture(tSrc, vUv - uDir * 1.3846153846).rgb * 0.3162162162;
  c += texture(tSrc, vUv + uDir * 3.2307692308).rgb * 0.0702702703;
  c += texture(tSrc, vUv - uDir * 3.2307692308).rgb * 0.0702702703;
  outColor = vec4(c, 1.0);
}
"""

    /** uh · POST_FS —— 合成 FS（光束 / 雨 / 灯晕 / bloom / ACES / 暗角 / 抖动）（原型 `uh`：5139 字符 / 155 行） */
    const val POST_FS = """uniform sampler2D tScene;
uniform sampler2D tDepth;
uniform sampler2D tBloom;
uniform sampler3D uNoise;
uniform vec2 uResolution;
uniform float uNear;
uniform float uFar;
uniform vec2 uLampUv;
uniform vec3 uMistOffset;
uniform float uBloom;
uniform float uExposure;
uniform float uRainSlant;
uniform float uBeamFacing;

in vec2 vUv;

float sceneDist(vec2 uv, vec3 rd) {
  float z = texture(tDepth, uv).r;
  float ndc = z * 2.0 - 1.0;
  float vz = 2.0 * uNear * uFar / (uFar + uNear - ndc * (uFar - uNear));
  return vz / max(dot(rd, uCamFwd), 1e-3);
}

// Volumetric light cone of the lighthouse, integrated along the view ray.
vec3 beamInScatter(vec3 ro, vec3 rd, float tMax) {
  vec3 co = ro - uLampPos;
  float c2 = uBeamOuter * uBeamOuter;
  float dv = dot(rd, uBeamDir);
  float cv = dot(co, uBeamDir);
  float a = dv * dv - c2;
  if (abs(a) < 1e-5) a = 1e-5;
  float b = 2.0 * (dv * cv - dot(rd, co) * c2);
  float c = cv * cv - dot(co, co) * c2;
  float disc = b * b - 4.0 * a * c;
  if (disc <= 0.0) return vec3(0.0);
  float sq = sqrt(disc);
  float ta = (-b - sq) / (2.0 * a);
  float tb = (-b + sq) / (2.0 * a);
  float t0;
  float t1;
  if (a > 0.0) {
    // the view direction lies inside the cone's angular range: the ray stays inside one nappe
    if (dv > 0.0) {
      t0 = max(tb, -cv / dv);
      t1 = 1e9;
    } else {
      if (c < 0.0) return vec3(0.0);
      t0 = -1e9;
      t1 = min(ta, -cv / dv);
    }
  } else {
    t0 = min(ta, tb);
    t1 = max(ta, tb);
    if (abs(dv) > 1e-4) {
      float tApex = -cv / dv;
      if (dv > 0.0) t0 = max(t0, tApex); else t1 = min(t1, tApex);
    } else if (cv < 0.0) {
      return vec3(0.0);
    }
  }
  float rc = dot(co, rd);
  float sd = rc * rc - (dot(co, co) - BEAM_RANGE * BEAM_RANGE);
  if (sd > 0.0) {
    float ss = sqrt(sd);
    t0 = max(t0, -rc - ss);
    t1 = min(t1, -rc + ss);
  }
  t0 = max(t0, 0.0);
  t1 = min(t1, tMax);
  if (t1 <= t0) return vec3(0.0);
  float dt = (t1 - t0) / float(BEAM_STEPS);
  float jit = ign(gl_FragCoord.xy + 17.0);
  float acc = 0.0;
  for (int i = 0; i < BEAM_STEPS; i++) {
    float t = t0 + (float(i) + jit) * dt;
    vec3 p = ro + rd * t;
    vec3 v = p - uLampPos;
    float r = length(v);
    float ca = dot(v, uBeamDir) / max(r, 1e-3);
    float prof = beamProfile(ca);
    float att = (1.0 / (1.0 + (r * r) / (uBeamR0 * uBeamR0))) * (1.0 - smoothstep(0.55 * BEAM_RANGE, BEAM_RANGE, r)) * smoothstep(0.0, 30.0, p.y);
    float mist = 0.5 + texture(uNoise, p * 0.0035 + uMistOffset).r;
    acc += prof * att * mist;
  }
  acc *= dt;
  float cosT = dot(uBeamDir, -rd);
  float phase = 0.06 + 0.04 * hg(cosT, 0.6);
  float x = uLampPower * uMist * acc * phase * uBeamK * 0.0075;
  x = x / (1.0 + x / 0.7);
  return uLampColor * x;
}

float rainLayer(vec2 uv, float t, float scale, float speed, float len, float width, float density, float seed) {
  vec2 p = vec2(uv.x * uAspect, uv.y);
  p.x += p.y * uRainSlant;
  p *= scale;
  float col = floor(p.x);
  float fx = p.x - col;
  float cr = hash11(col * 0.731 + seed);
  float y = p.y / len + t * speed * (0.8 + 0.4 * cr) + cr * 61.0;
  float row = floor(y);
  float fy = y - row;
  float r = hash21(vec2(col, row) + seed * 3.7);
  if (r > density) return 0.0;
  float cx = 0.5 + (hash21(vec2(row, col) * 1.37 + seed) - 0.5) * 0.5;
  float w = width * (0.7 + 0.6 * r / max(density, 1e-3));
  float across = 1.0 - smoothstep(0.0, w, abs(fx - cx));
  float along = smoothstep(0.0, 0.06, fy) * (1.0 - smoothstep(0.35, 1.0, fy));
  return across * along;
}

vec3 rain(vec2 uv) {
  if (uRain < 0.01) return vec3(0.0);
  float a = 0.0;
  a += rainLayer(uv, uTime, 110.0, 21.0, 1.8, 0.16, 0.60 * uRain, 1.0) * 0.30;
  a += rainLayer(uv, uTime, 60.0, 16.0, 2.0, 0.075, 0.55 * uRain, 7.0) * 0.50;
  a += rainLayer(uv, uTime, 27.0, 12.0, 2.0, 0.035, 0.42 * uRain, 13.0) * 0.75;
  vec3 light = uAmbSky * 1.9 + uFlashColor * uFlash * 0.3 + uLampColor * (uLampPower * uBeamFacing * 0.3);
  return light * (a * uRain);
}

vec3 lampGlow(vec2 uv) {
  vec2 d = (uv - uLampUv) * vec2(uAspect, 1.0);
  float r2 = dot(d, d);
  float I = uLampPower * (0.10 + 1.2 * uBeamFacing);
  float core = exp(-r2 * 9000.0);
  float halo = 0.012 / (r2 + 0.0008);
  return uLampColor * (I * (core * 3.0 + halo * 0.12));
}

vec3 aces(vec3 x) {
  return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
}

void main() {
  vec3 rd = viewRay(vUv);
  vec3 col = texture(tScene, vUv).rgb;
  if (uLampPower > 0.001) {
    col += beamInScatter(uCamPos, rd, sceneDist(vUv, rd));
    col += lampGlow(vUv);
  }
  col += rain(vUv);
  col += texture(tBloom, vUv).rgb * uBloom;
  col *= uExposure;
  // filmic curve, blended with a luminance-preserving version so bright colours keep their hue
  vec3 tmA = aces(col);
  float l = max(dot(col, vec3(0.2126, 0.7152, 0.0722)), 1e-4);
  vec3 tmB = col * (aces(vec3(l)).r / l);
  col = pow(clamp(mix(tmA, tmB, 0.45), 0.0, 1.0), vec3(1.0 / 2.2));
  vec2 q = vUv - 0.5;
  col *= 1.0 - 0.28 * pow(saturate(length(q) * 1.35), 2.6);
  col += (hash21(gl_FragCoord.xy + fract(uTime) * 61.0) - 0.5) * (1.6 / 255.0);
  outColor = vec4(col, 1.0);
}
"""

}
