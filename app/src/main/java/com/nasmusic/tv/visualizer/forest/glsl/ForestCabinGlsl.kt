package com.nasmusic.tv.visualizer.forest.glsl

/**
 * E59「林溪木屋」的 GLSL ES 3.00 着色器源码（方案 §八）。
 *
 * 11 个 program：P1 sky / P2 ground / P3 wood / P4 foliage / P5 water / P6 foam /
 * P7 glow / P8 smoke / P9 pollen / P10 shadow / P11 vignette（暗角）。
 *
 * ## 改写口径（ES1 → ES3，§8.2）
 * - `attribute` → `in`、`varying` → `in/out`、`texture2D` → `texture`、`gl_FragColor` → `out vec4 outColor`
 * - `cameraPosition` → `uniform vec3 uCamPos`、`projectionMatrix * viewMatrix` → `uViewProj`
 * - 所有 `pow(x, y)` 的底数一律 `max(x, 0.0)`（PowerVR 上负底数产 NaN）
 * - 所有 `normalize` 经 [safeNormalize][SANE_NORMAL] 保护
 * - 天空 / 灯晕只做 sRGB 编码，⛔ 不做 ACES（原型 `toneMapped:false`）
 */
internal object ForestCabinGlsl {

    private const val VERSION = "#version 300 es"
    private const val PRECISION = "precision highp float;\nprecision highp int;\nprecision highp sampler2D;"
    private const val OUT_COLOR = "out vec4 outColor;"

    private fun vs(defines: String, body: String): String = buildString {
        append(VERSION).append('\n')
        append(PRECISION).append('\n')
        if (defines.isNotEmpty()) append(defines.trim()).append('\n')
        append(body.trim()).append('\n')
    }

    private fun fs(defines: String, body: String): String = buildString {
        append(VERSION).append('\n')
        append(PRECISION).append('\n')
        append(OUT_COLOR).append('\n')
        if (defines.isNotEmpty()) append(defines.trim()).append('\n')
        append(body.trim()).append('\n')
    }

    /** 公共数学库（颜色管线 + 噪声 + 安全归一化）。 */
    const val COLOR_LIB = """
const float PI = 3.14159265359;
float saturate(float x) { return clamp(x, 0.0, 1.0); }
vec3 saturate3(vec3 x) { return clamp(x, 0.0, 1.0); }
vec3 srgb(vec3 c) { return pow(max(c, vec3(0.0)), vec3(1.0 / 2.2)); }
vec4 srgbTex(sampler2D tex, vec2 uv) {
  vec4 t = texture(tex, uv);
  return vec4(pow(max(t.rgb, vec3(0.0)), vec3(2.2)), t.a);
}
vec4 srgbLod(sampler2D tex, vec2 uv, float lod) {
  vec4 t = textureLod(tex, uv, lod);
  return vec4(pow(max(t.rgb, vec3(0.0)), vec3(2.2)), t.a);
}

vec3 aces(vec3 x) {
  vec3 a = x * (2.51 * x + 0.03);
  vec3 b = x * (2.43 * x + 0.59) + 0.14;
  return clamp(a / max(b, vec3(1e-4)), 0.0, 1.0);
}
vec3 safeNormalize(vec3 v, vec3 fallback) {
  float l = length(v);
  return l > 1e-6 ? v / l : fallback;
}
float hash21(vec2 p) {
  p = fract(p * vec2(123.34, 456.21));
  p += dot(p, p + 45.32);
  return fract(p.x * p.y);
}
float hash11(vec2 p) {
  p = fract(p * vec2(127.1, 311.7));
  p += dot(p, p + 31.7);
  return fract(p.x * p.y);
}
float vnoise(vec2 p) {
  vec2 i = floor(p);
  vec2 f = fract(p);
  f = f * f * (3.0 - 2.0 * f);
  float a = hash21(i);
  float b = hash21(i + vec2(1.0, 0.0));
  float c = hash21(i + vec2(0.0, 1.0));
  float d = hash21(i + vec2(1.0, 1.0));
  return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}
float skyNoise(vec2 p) {
  vec2 i = floor(p);
  vec2 f = fract(p);
  f = f * f * (3.0 - 2.0 * f);
  float a = hash11(i);
  float b = hash11(i + vec2(1.0, 0.0));
  float c = hash11(i + vec2(0.0, 1.0));
  float d = hash11(i + vec2(1.0, 1.0));
  return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}
"""

    // ── P1 sky ─────────────────────────────────────────────────────────────

    fun skyVs(): String = vs(
        "",
        """
in vec3 aPos;
out vec3 vDir;
uniform mat4 uViewProj;
void main() {
  vDir = aPos / max(length(aPos), 1e-6);
  gl_Position = uViewProj * vec4(aPos, 1.0);
}
""",
    )

    fun skyFs(octaves: Int): String = fs(
        "#define FBM_OCT $octaves",
        """
$COLOR_LIB
uniform vec3 uTop;
uniform vec3 uMid;
uniform vec3 uHorizon;
uniform vec3 uRose;
uniform vec3 uLowMid;
uniform vec3 uLowDeep;
uniform vec3 uSunColor;
uniform vec3 uSunDir;
uniform vec3 uBlushColor;
uniform vec3 uBlushDir;
in vec3 vDir;
float fbm(vec2 p) {
  float v = 0.0;
  float a = 0.5;
  for (int i = 0; i < FBM_OCT; i++) {
    v += a * skyNoise(p);
    p = p * 2.03 + vec2(17.3, 9.1);
    a *= 0.5;
  }
  return v;
}
void main() {
  vec3 d = safeNormalize(vDir, vec3(0.0, 1.0, 0.0));
  float h = d.y;
  vec3 col = mix(uHorizon, uMid, smoothstep(-0.035, 0.3, h));
  col = mix(col, uTop, smoothstep(0.14, 0.82, h));
  vec3 low = mix(uLowDeep, uLowMid, smoothstep(-0.78, -0.3, h));
  low = mix(low, uRose, smoothstep(-0.33, -0.055, h));
  col = mix(col, low, 1.0 - smoothstep(-0.06, 0.035, h));
  vec3 sd = safeNormalize(uSunDir, vec3(0.0, 1.0, 0.0));
  float s = max(dot(d, sd), 0.0);
  col += uSunColor * (pow(s, 240.0) * 0.78 + pow(s, 22.0) * 0.2 + pow(s, 5.0) * 0.07);
  vec2 cp = d.xz / (abs(d.y) + 0.38);
  float n = fbm(cp * 1.16 + vec2(1.7, 3.1));
  float n2 = fbm(cp * 2.35 + vec2(4.2, 1.3));
  float band = smoothstep(-0.02, 0.18, h) * (1.0 - smoothstep(0.34, 0.74, h));
  float cloud = smoothstep(0.5, 0.74, n) * (0.58 + 0.42 * n2) * band;
  col = mix(col, vec3(1.0, 0.955, 0.895), cloud * 0.34);
  float opp = pow(max(dot(d, safeNormalize(vec3(-sd.x, 0.2, -sd.z), vec3(0.0, 1.0, 0.0))), 0.0), 3.0);
  col += vec3(0.035, 0.015, 0.045) * opp * (1.0 - smoothstep(0.0, 0.55, h));
  float blush = max(dot(d, safeNormalize(uBlushDir, vec3(0.0, 1.0, 0.0))), 0.0);
  col += uBlushColor * (pow(blush, 7.0) * 0.06 + pow(blush, 30.0) * 0.075);
  outColor = vec4(srgb(col), 1.0);
}
""",
    )

    // ── P10 shadow（深度 only）─────────────────────────────────────────────

    fun shadowVs(): String = vs(
        "",
        """
in vec3 aPos;
uniform mat4 uLightViewProj;
uniform mat4 uModel;
void main() {
  gl_Position = uLightViewProj * uModel * vec4(aPos, 1.0);
}
""",
    )

    fun shadowFs(): String = fs(
        "",
        """
void main() {
}
""",
    )

    // ── P2 ground ──────────────────────────────────────────────────────────

    fun groundVs(): String = vs(
        "",
        """
in vec3 aPos;
in vec3 aNormal;
in vec2 aUv;
in vec3 aColor;
uniform mat4 uViewProj;
uniform mat4 uModel;
uniform mat4 uLightViewProj;
out vec3 vWorld;
out vec3 vNormal;
out vec2 vUv;
out vec3 vColor;
out vec4 vShadowCoord;
void main() {
  vec4 world = uModel * vec4(aPos, 1.0);
  vWorld = world.xyz;
  vNormal = mat3(uModel) * aNormal;
  vUv = aUv;
  vColor = aColor;
  vShadowCoord = uLightViewProj * world;
  gl_Position = uViewProj * world;
}
""",
    )

    fun groundFs(): String = fs(
        "",
        """
$COLOR_LIB
in vec3 vWorld;
in vec3 vNormal;
in vec2 vUv;
in vec3 vColor;
in vec4 vShadowCoord;
uniform vec3 uCamPos;
uniform vec3 uSunDir;
uniform vec3 uSunColor;
uniform vec3 uHemiSky;
uniform vec3 uHemiGround;
uniform vec3 uFill1Color;
uniform vec3 uFill2Color;
uniform vec3 uFill1Pos;
uniform vec3 uFill2Pos;
uniform vec3 uFogColor;
uniform float uFogDensity;
uniform float uExposure;
uniform float uShadowTexel;
uniform float uEnvMipMax;
uniform sampler2D uShadowTex;
uniform sampler2D uEnv;
uniform sampler2D uTex;
uniform vec3 uPointPos[5];
uniform vec3 uPointColor[5];
uniform float uPointIntensity[5];
vec3 envColor(vec3 dir, float rough) {
  vec2 uv = vec2(atan(dir.z, dir.x) / (2.0 * PI) + 0.5, acos(clamp(dir.y, -1.0, 1.0)) / PI);
  return srgbLod(uEnv, uv, clamp(rough * uEnvMipMax, 0.0, uEnvMipMax)).rgb;
}
float shadowFactor(vec4 sc, vec3 n) {
  vec3 p = sc.xyz / max(sc.w, 1e-4) * 0.5 + 0.5;
  if (p.x < 0.0 || p.x > 1.0 || p.y < 0.0 || p.y > 1.0 || p.z > 1.0) return 1.0;
  float bias = max(0.00035, 0.0025 * (1.0 - dot(n, uSunDir)));
  float sum = 0.0;
  for (int y = -1; y <= 1; y++) {
    for (int x = -1; x <= 1; x++) {
      float d = texture(uShadowTex, p.xy + vec2(float(x), float(y)) * uShadowTexel).r;
      sum += (p.z - bias > d) ? 0.0 : 1.0;
    }
  }
  return sum / 9.0;
}
void main() {
  vec3 n = safeNormalize(vNormal, vec3(0.0, 1.0, 0.0));
  vec3 base = vColor * srgbTex(uTex, vUv).rgb;
  vec3 L = safeNormalize(uSunDir, vec3(0.0, 1.0, 0.0));
  float ndl = max(dot(n, L), 0.0);
  float sh = shadowFactor(vShadowCoord, n);
  vec3 lit = base * uSunColor * ndl * sh * 1.45;
  float hemiK = n.y * 0.5 + 0.5;
  lit += base * mix(uHemiGround, uHemiSky, hemiK) * 0.82;
  vec3 d1 = safeNormalize(uFill1Pos - vWorld, vec3(0.0, 1.0, 0.0));
  vec3 d2 = safeNormalize(uFill2Pos - vWorld, vec3(0.0, 1.0, 0.0));
  lit += base * uFill1Color * max(dot(n, d1), 0.0) * 0.38;
  lit += base * uFill2Color * max(dot(n, d2), 0.0) * 0.20;
  for (int i = 0; i < 5; i++) {
    vec3 v = uPointPos[i] - vWorld;
    float d2p = max(dot(v, v), 0.04);
    vec3 pl = v * inversesqrt(d2p);
    float att = uPointIntensity[i] / (1.0 + d2p);
    lit += base * uPointColor[i] * max(dot(n, pl), 0.0) * att;
  }
  vec3 V = safeNormalize(uCamPos - vWorld, vec3(0.0, 0.0, 1.0));
  vec3 R = reflect(-V, n);
  lit += base * envColor(R, 0.85) * 0.18;
  float dist = length(uCamPos - vWorld);
  float fog = 1.0 - exp(-pow(max(dist * uFogDensity, 0.0), 2.0));
  lit = mix(lit, uFogColor, fog);
  outColor = vec4(srgb(aces(lit * uExposure)), 1.0);
}
""",
    )

    // ── P3 wood（木作 / 石作 / 黄铜 / 窗光自发光并入本 program）────────────

    fun woodVs(): String = groundVs()

    fun woodFs(): String = fs(
        "",
        """
$COLOR_LIB
in vec3 vWorld;
in vec3 vNormal;
in vec2 vUv;
in vec3 vColor;
in vec4 vShadowCoord;
uniform vec3 uCamPos;
uniform vec3 uSunDir;
uniform vec3 uSunColor;
uniform vec3 uHemiSky;
uniform vec3 uHemiGround;
uniform vec3 uFill1Color;
uniform vec3 uFill2Color;
uniform vec3 uFill1Pos;
uniform vec3 uFill2Pos;
uniform vec3 uFogColor;
uniform float uFogDensity;
uniform float uExposure;
uniform float uShadowTexel;
uniform float uEnvMipMax;
uniform sampler2D uShadowTex;
uniform sampler2D uEnv;
uniform sampler2D uTex;
uniform vec3 uPointPos[5];
uniform vec3 uPointColor[5];
uniform float uPointIntensity[5];
uniform vec4 uTint;
uniform float uSpecStrength;
uniform float uShininess;
uniform float uClearcoat;
uniform float uEmissive;
vec3 envColor(vec3 dir, float rough) {
  vec2 uv = vec2(atan(dir.z, dir.x) / (2.0 * PI) + 0.5, acos(clamp(dir.y, -1.0, 1.0)) / PI);
  return srgbLod(uEnv, uv, clamp(rough * uEnvMipMax, 0.0, uEnvMipMax)).rgb;
}
float shadowFactor(vec4 sc, vec3 n) {
  vec3 p = sc.xyz / max(sc.w, 1e-4) * 0.5 + 0.5;
  if (p.x < 0.0 || p.x > 1.0 || p.y < 0.0 || p.y > 1.0 || p.z > 1.0) return 1.0;
  float bias = max(0.00035, 0.0025 * (1.0 - dot(n, uSunDir)));
  float sum = 0.0;
  for (int y = -1; y <= 1; y++) {
    for (int x = -1; x <= 1; x++) {
      float d = texture(uShadowTex, p.xy + vec2(float(x), float(y)) * uShadowTexel).r;
      sum += (p.z - bias > d) ? 0.0 : 1.0;
    }
  }
  return sum / 9.0;
}
void main() {
  vec3 n = safeNormalize(vNormal, vec3(0.0, 1.0, 0.0));
  vec4 texel = srgbTex(uTex, vUv);
  vec3 base = vColor * texel.rgb * uTint.rgb;
  vec3 L = safeNormalize(uSunDir, vec3(0.0, 1.0, 0.0));
  float ndl = max(dot(n, L), 0.0);
  float sh = shadowFactor(vShadowCoord, n);
  vec3 lit = base * uSunColor * ndl * sh * 1.45;
  float hemiK = n.y * 0.5 + 0.5;
  lit += base * mix(uHemiGround, uHemiSky, hemiK) * 0.82;
  vec3 d1 = safeNormalize(uFill1Pos - vWorld, vec3(0.0, 1.0, 0.0));
  vec3 d2 = safeNormalize(uFill2Pos - vWorld, vec3(0.0, 1.0, 0.0));
  lit += base * uFill1Color * max(dot(n, d1), 0.0) * 0.38;
  lit += base * uFill2Color * max(dot(n, d2), 0.0) * 0.20;
  for (int i = 0; i < 5; i++) {
    vec3 v = uPointPos[i] - vWorld;
    float d2p = max(dot(v, v), 0.04);
    vec3 pl = v * inversesqrt(d2p);
    float att = uPointIntensity[i] / (1.0 + d2p);
    lit += base * uPointColor[i] * max(dot(n, pl), 0.0) * att;
  }
  vec3 V = safeNormalize(uCamPos - vWorld, vec3(0.0, 0.0, 1.0));
  vec3 H = safeNormalize(V + L, vec3(0.0, 0.0, 1.0));
  float spec = pow(max(dot(n, H), 0.0), max(uShininess, 1.0)) * uSpecStrength;
  float coat = pow(max(dot(n, H), 0.0), 180.0) * uClearcoat;
  vec3 R = reflect(-V, n);
  lit += (uSunColor * spec + uHemiSky * coat) * sh;
  lit += base * envColor(R, 0.55) * 0.35;
  lit += base * uEmissive * texel.rgb;
  float dist = length(uCamPos - vWorld);
  float fog = 1.0 - exp(-pow(max(dist * uFogDensity, 0.0), 2.0));
  lit = mix(lit, uFogColor, fog);
  outColor = vec4(srgb(aces(lit * uExposure)), 1.0);
}
""",
    )

    // ── P4 foliage（草 / 叶卡；风摆在顶点着色器）───────────────────────────

    fun foliageVs(): String = vs(
        "",
        """
in vec3 aPos;
in vec3 aNormal;
in vec2 aUv;
in vec3 aColor;
in float aSway;
uniform mat4 uViewProj;
uniform mat4 uModel;
uniform float uTime;
uniform float uWindAmp;
out vec3 vWorld;
out vec3 vNormal;
out vec2 vUv;
out vec3 vColor;
void main() {
  vec4 world = uModel * vec4(aPos, 1.0);
  float w = sin(uTime * 1.7 + world.x * 0.8 + world.z * 0.6) * 0.06 * aSway * uWindAmp;
  world.x += w;
  world.z += w * 0.4;
  vWorld = world.xyz;
  vNormal = mat3(uModel) * aNormal;
  vUv = aUv;
  vColor = aColor;
  gl_Position = uViewProj * world;
}
""",
    )

    fun foliageFs(): String = fs(
        "",
        """
$COLOR_LIB
in vec3 vWorld;
in vec3 vNormal;
in vec2 vUv;
in vec3 vColor;
uniform sampler2D uTex;
uniform vec4 uTint;
uniform float uAlphaTest;
uniform vec3 uCamPos;
uniform vec3 uSunDir;
uniform vec3 uSunColor;
uniform vec3 uHemiSky;
uniform vec3 uHemiGround;
uniform vec3 uFogColor;
uniform float uFogDensity;
uniform float uExposure;
void main() {
  vec4 texel = srgbTex(uTex, vUv);
  if (texel.a < uAlphaTest) discard;
  vec3 n = safeNormalize(vNormal, vec3(0.0, 1.0, 0.0));
  if (!gl_FrontFacing) n = -n;
  vec3 base = vColor * texel.rgb * uTint.rgb;
  vec3 L = safeNormalize(uSunDir, vec3(0.0, 1.0, 0.0));
  float ndl = max(dot(n, L), 0.0) * 0.65 + 0.35;
  vec3 lit = base * uSunColor * ndl * 1.35;
  float hemiK = n.y * 0.5 + 0.5;
  lit += base * mix(uHemiGround, uHemiSky, hemiK) * 0.75;
  float dist = length(uCamPos - vWorld);
  float fog = 1.0 - exp(-pow(max(dist * uFogDensity, 0.0), 2.0));
  lit = mix(lit, uFogColor, fog);
  outColor = vec4(srgb(aces(lit * uExposure)), 1.0);
}
""",
    )

    // ── P5 water ───────────────────────────────────────────────────────────

    fun waterVs(): String = vs(
        "",
        """
in vec3 aPos;
in vec2 aUv;
in float aDepth;
in float aEdge;
uniform mat4 uViewProj;
uniform float uTime;
uniform float uWave;
out vec2 vUv;
out vec3 vWorld;
out float vDepth;
out float vEdge;
void main() {
  vec3 p = aPos;
  float w = sin(p.x * 3.4 + p.z * 2.8 + uTime * 2.0) * 0.016
          + sin(p.x * 6.1 - p.z * 4.4 - uTime * 2.6) * 0.009;
  p.y += w * uWave;
  vWorld = p;
  vUv = aUv;
  vDepth = aDepth;
  vEdge = aEdge;
  gl_Position = uViewProj * vec4(p, 1.0);
}
""",
    )

    fun waterFs(octaves: Int): String = fs(
        "#define FBM_OCT $octaves",
        """
$COLOR_LIB
uniform float uTime;
uniform float uMode;
uniform float uOpacity;
uniform vec3 uDeep;
uniform vec3 uShallow;
uniform vec3 uFoam;
uniform vec3 uSkyLow;
uniform vec3 uSkyHigh;
uniform vec3 uSunDir;
uniform vec3 uCamPos;
uniform sampler2D uBars;
uniform float uBarWidth;
uniform float uBarsGain;
uniform float uSpecK;
uniform float uSpecExp;
uniform vec3 uFogColor;
uniform float uFogDensity;
in vec2 vUv;
in vec3 vWorld;
in float vDepth;
in float vEdge;
float fbm(vec2 p) {
  float v = 0.0;
  float a = 0.5;
  mat2 m = mat2(1.6, 1.2, -1.2, 1.6);
  for (int i = 0; i < FBM_OCT; i++) {
    v += a * vnoise(p);
    p = m * p;
    a *= 0.5;
  }
  return v;
}
void main() {
  float t = uTime;
  vec2 w = vWorld.xz;
  float cx1 = cos(w.x * 3.4 + w.y * 2.8 + t * 2.0);
  float cx2 = cos(w.x * 6.1 - w.y * 4.4 - t * 2.6);
  vec3 N = safeNormalize(vec3(
    -(0.016 * 3.4 * cx1 + 0.009 * 6.1 * cx2),
    1.0,
    -(0.016 * 2.8 * cx1 - 0.009 * 4.4 * cx2)), vec3(0.0, 1.0, 0.0));
  vec3 V = safeNormalize(uCamPos - vWorld, vec3(0.0, 0.0, 1.0));
  float fres = pow(max(1.0 - clamp(dot(N, V), 0.0, 1.0), 0.0), 3.0);
  float foam = 0.0;
  if (uMode < 0.5) {
    vec2 flow = vec2((vUv.x - 0.5) * 4.8, vUv.y * 0.82);
    float bend = sin(flow.y * 1.35 + t * 0.55) * 0.24;
    float n1 = fbm(vec2(flow.x * 1.25 + bend, flow.y * 1.65 - t * 0.62));
    float n2 = vnoise(vec2(flow.x * 3.3 - bend * 0.8, flow.y * 3.8 - t * 0.95));
    float streak = smoothstep(0.56, 0.8, n1) * (0.42 + 0.58 * n2);
    float glint = smoothstep(0.69, 0.83, n2) * smoothstep(0.38, 0.66, n1);
    float shoreWave = sin(flow.y * 3.4 - t * 1.9 + vUv.x * 9.0) * 0.5 + 0.5;
    float shore = smoothstep(0.67, 0.97, vEdge) * (0.32 + 0.5 * shoreWave) * (0.55 + 0.45 * n1);
    foam = streak * (1.08 - smoothstep(0.05, 0.92, vDepth) * 0.76) * 0.58 + shore * 0.9 + glint * 0.24;
    float bu = clamp(vUv.x, 0.0, 0.9999);
    float band = texture(uBars, vec2(bu, 0.5)).r;
    float drift = fract(vUv.y * 0.9 - t * 0.11);
    float cell = abs(fract(bu / max(uBarWidth, 1e-4)) - 0.5);
    float stripe = 1.0 - smoothstep(0.12, 0.5, cell);
    float shoreMask = smoothstep(0.05, 0.55, vEdge) * (1.0 - smoothstep(0.82, 1.0, vEdge) * 0.6);
    foam += uBarsGain * band * stripe * (0.35 + 0.65 * drift) * shoreMask;
  } else {
    float n = fbm(w * 0.72 + vec2(t * 0.045, -t * 0.03));
    float rip = fbm(vec2(w.x * 2.1 + sin(w.y * 1.5 + t * 0.3) * 0.24, w.y * 2.0 - t * 0.16));
    float ring = sin(length(w - vec2(-2.9, 4.95)) * 8.5 - t * 1.25) * 0.5 + 0.5;
    float soft = smoothstep(0.6, 0.84, rip) * 0.28;
    float shoreWave = 0.5 + 0.5 * sin(vEdge * 42.0 + t * 1.35 + n * 4.0);
    float shore = smoothstep(0.72, 0.99, vEdge) * (0.35 + 0.55 * shoreWave) * (0.55 + 0.45 * n);
    foam = soft + shore * 0.8 + pow(max(ring, 0.0), 8.0) * 0.04;
  }
  float depthK = smoothstep(0.04, 0.92, vDepth);
  vec3 body = mix(uShallow, uDeep, depthK);
  vec3 refl = reflect(-V, N);
  vec3 sky = mix(uSkyLow, uSkyHigh, clamp(refl.y * 0.75 + 0.3, 0.0, 1.0));
  vec3 col = mix(body, sky, clamp(fres * 0.52 + 0.055, 0.0, 1.0));
  vec3 L = safeNormalize(uSunDir, vec3(0.0, 1.0, 0.0));
  vec3 H = safeNormalize(V + L, vec3(0.0, 0.0, 1.0));
  float spec = pow(max(dot(N, H), 0.0), max(uSpecExp, 1.0)) * 1.25 * uSpecK
             + pow(max(dot(N, H), 0.0), 28.0) * 0.14;
  col += vec3(1.0, 0.86, 0.66) * spec;
  col = mix(col, uFoam, clamp(foam, 0.0, 0.92));
  float edgeFade = 1.0 - smoothstep(0.82, 1.0, vEdge) * 0.94;
  float alpha = uOpacity * edgeFade + foam * 0.11 + fres * 0.06;
  alpha = clamp(alpha, 0.0, 0.97);
  float dist = length(uCamPos - vWorld);
  float fog = 1.0 - exp(-pow(max(dist * uFogDensity, 0.0), 2.0));
  col = mix(col, uFogColor, fog);
  outColor = vec4(srgb(aces(col * 0.96)), alpha);
}
""",
    )

    // ── P6 foam（泡沫贴片 / 涟漪环）─────────────────────────────────────────

    fun foamVs(): String = vs(
        "",
        """
in vec2 aPos;
in vec2 aUv;
uniform mat4 uViewProj;
uniform mat4 uModel;
out vec2 vUv;
void main() {
  vUv = aUv;
  gl_Position = uViewProj * uModel * vec4(aPos, 0.0, 1.0);
}
""",
    )

    fun foamFs(): String = fs(
        "",
        """
uniform sampler2D uTex;
uniform vec4 uColor;
in vec2 vUv;
void main() {
  vec4 t = srgbTex(uTex, vUv);
  outColor = vec4(uColor.rgb, uColor.a * t.a);
}
""",
    )

    // ── P7 glow（灯晕加法精灵；toneMapped:false ⇒ 只做 sRGB）────────────────

    fun glowVs(): String = vs(
        "",
        """
in vec2 aPos;
in vec2 aUv;
uniform mat4 uViewProj;
uniform vec3 uCamRight;
uniform vec3 uCamUp;
uniform vec3 uCenter;
uniform float uSize;
out vec2 vUv;
void main() {
  vUv = aUv;
  vec3 p = uCenter + (uCamRight * aPos.x + uCamUp * aPos.y) * uSize;
  gl_Position = uViewProj * vec4(p, 1.0);
}
""",
    )

    fun glowFs(): String = fs(
        "",
        """
$COLOR_LIB
uniform sampler2D uTex;
uniform vec4 uColor;
in vec2 vUv;
void main() {
  vec4 t = srgbTex(uTex, vUv);
  outColor = vec4(srgb(t.rgb * uColor.rgb), t.a * uColor.a);
}
""",
    )

    // ── P8 smoke（18 个炊烟精灵）────────────────────────────────────────────

    fun smokeVs(): String = vs(
        "",
        """
in vec2 aPos;
in vec2 aUv;
uniform mat4 uViewProj;
uniform vec3 uCamRight;
uniform vec3 uCamUp;
uniform vec3 uCenter;
uniform float uSize;
uniform float uRot;
out vec2 vUv;
void main() {
  vUv = aUv;
  float c = cos(uRot);
  float s = sin(uRot);
  vec2 r = vec2(aPos.x * c - aPos.y * s, aPos.x * s + aPos.y * c);
  vec3 p = uCenter + (uCamRight * r.x + uCamUp * r.y) * uSize;
  gl_Position = uViewProj * vec4(p, 1.0);
}
""",
    )

    fun smokeFs(): String = fs(
        "",
        """
$COLOR_LIB
uniform sampler2D uTex;
uniform vec4 uColor;
uniform float uTime;
uniform float uOpacityScale;
in vec2 vUv;
void main() {
  vec4 t = srgbTex(uTex, vUv);
  float wob = 0.9 + 0.1 * sin(uTime + vUv.x * 3.0);
  vec3 col = srgb(aces(t.rgb * uColor.rgb * 0.96));
  outColor = vec4(col, t.a * uColor.a * uOpacityScale * wob);
}
""",
    )

    // ── P9 pollen（150 点；加法混合）────────────────────────────────────────

    fun pollenVs(): String = vs(
        "",
        """
in vec3 aPos;
in float aPhase;
in float aSize;
in float aSpeed;
in vec3 aColor;
uniform mat4 uViewProj;
uniform mat4 uView;
uniform vec3 uCamPos;
uniform float uTime;
uniform float uPixelScale;
uniform float uSizeScale;
out float vTwinkle;
out vec3 vTint;
void main() {
  float t = uTime * aSpeed + aPhase;
  vec3 p = aPos;
  p.x += sin(t * 0.33 + aPhase * 4.1) * 0.62 + sin(t * 0.11 + aPhase) * 0.35;
  p.y += sin(t * 0.47 + aPhase * 1.7) * 0.34 + sin(t * 0.21 + aPhase) * 0.18;
  p.z += cos(t * 0.29 + aPhase * 2.3) * 0.56;
  vec4 mv = uView * vec4(p, 1.0);
  float tw = 0.55 + 0.45 * sin(uTime * 1.8 + aPhase * 9.0);
  vTwinkle = tw;
  vTint = aColor;
  gl_PointSize = aSize * uSizeScale * uPixelScale * (0.78 + 0.3 * tw) * 28.0 / max(8.0, -mv.z);
  gl_Position = uViewProj * vec4(p, 1.0);
}
""",
    )

    fun pollenFs(): String = fs(
        "",
        """
$COLOR_LIB
uniform float uExposure;
in float vTwinkle;
in vec3 vTint;
void main() {
  vec2 q = gl_PointCoord - 0.5;
  float d = length(q) * 2.0;
  float a = pow(max(0.0, 1.0 - d), 2.6);
  a += pow(max(0.0, 1.0 - d * 2.8), 4.0) * 0.55;
  vec3 c = vTint * (0.85 + 0.55 * vTwinkle);
  outColor = vec4(srgb(aces(c * uExposure)), a * (0.45 + 0.55 * vTwinkle));
}
""",
    )

    // ── P11 vignette（上下暗角，叠加层可读性 + 展陈感）───────────────────────

    fun vignetteVs(): String = vs(
        "",
        """
in vec2 aPos;
in vec2 aUv;
out vec2 vUv;
void main() {
  vUv = aUv;
  gl_Position = vec4(aPos, 0.0, 1.0);
}
""",
    )

    fun vignetteFs(): String = fs(
        "",
        """
uniform float uStrength;
in vec2 vUv;
void main() {
  float top = smoothstep(0.88, 1.0, vUv.y) * 0.28;
  float bottom = (1.0 - smoothstep(0.0, 0.10, vUv.y)) * 0.34;
  outColor = vec4(0.0, 0.0, 0.0, (top + bottom) * uStrength);
}
""",
    )

    /** 全部 program 的最终源码清单（供 ShaderDumpTest 导出）。 */
    fun programs(skyFbm: Int = 4, waterFbm: Int = 4): List<Pair<String, Pair<String, String>>> = listOf(
        "sky" to (skyVs() to skyFs(skyFbm)),
        "ground" to (groundVs() to groundFs()),
        "wood" to (woodVs() to woodFs()),
        "foliage" to (foliageVs() to foliageFs()),
        "water" to (waterVs() to waterFs(waterFbm)),
        "foam" to (foamVs() to foamFs()),
        "glow" to (glowVs() to glowFs()),
        "smoke" to (smokeVs() to smokeFs()),
        "pollen" to (pollenVs() to pollenFs()),
        "shadow" to (shadowVs() to shadowFs()),
        "vignette" to (vignetteVs() to vignetteFs()),
    )
}
