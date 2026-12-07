// E57「灯塔」—— 从原型 HTML 抽出 14 段着色器，生成 Kotlin 常量对象（可重复执行，勿手改产物）。
// 拼接函数在 glsl/LighthouseShaders.kt（手写），本脚本只产出 LighthouseGlsl 常量。
// 用法：node tools/lighthouse/gen_glsl.js
const fs = require('fs');
const path = require('path');

const ROOT = path.resolve(__dirname, '../..');
// 原型可能在 docs/（原始）或 docs/archive/（2026-12-04 归档）⇒ 按候选顺序找；都找不到就复用已抽取的 JSON
const HTML_CANDIDATES = [
  'docs/archive/海上灯塔 · 从黄昏到暴风雨夜.html',
  'logs_temp/pre_archive_2026-12-04/海上灯塔 · 从黄昏到暴风雨夜.html',
].map((p) => path.join(ROOT, p));

const RAW = path.join(__dirname, 'shader_raw.json');
const OUT = path.join(ROOT, 'app/src/main/java/com/nasmusic/tv/visualizer/lighthouse/glsl/LighthouseGlsl.kt');

const NAMES = ['ki', 'Vo', 'Ho', 'nh', 'ih', 'sh', 'Wo', 'rh', 'ah', 'oh', 'lh', 'ch', 'hh', 'uh'];

// [Kotlin 常量名, 说明, 类别]；类别：HDR = 只进片元的公共头，VS，FS，FS3D = 片元且用 sampler3D
const META = {
  ki: ['SKY_COMMON', '天空公共头（渐变 / 雾 / 光束剖面 / hg 相函数）', 'HDR'],
  Vo: ['CLOUD_LIB', '体积云库（cloudDensity / sunOpticalDepth / renderSky）', 'HDR'],
  Ho: ['FULLSCREEN_VS', '全屏三角形 VS', 'VS'],
  nh: ['SKY_FS', '透视天空 FS（uSkyRect 裁剪，画日盘）', 'FS'],
  ih: ['SKY_HEMI_FS', '半球天空 FS（反射贴图用，不画日盘）', 'FS'],
  sh: ['SKY_BLIT_FS', '天空贴回场景 FS', 'FS'],
  Wo: ['WAVE_LIB', '波相位扰动 waveWarp（SEA_VS / SEA_FS 共用）', 'HDR'],
  rh: ['SEA_VS', '8 波 Gerstner VS', 'VS'],
  ah: ['SEA_FS', '海面 FS（反射 / 菲涅尔 / SSS / 雨涟漪 / 白浪 / 泡沫）', 'FS3D'],
  oh: ['MESH_VS', '灯塔 / 礁石 / 悬崖 VS', 'VS'],
  lh: ['MESH_FS', '5 种 uKind 的网格 FS', 'FS3D'],
  ch: ['BRIGHT_FS', '亮部提取 FS', 'FS'],
  hh: ['BLUR_FS', '分离高斯 FS', 'FS'],
  uh: ['POST_FS', '合成 FS（光束 / 雨 / 灯晕 / bloom / ACES / 暗角 / 抖动）', 'FS'],
};

function extract() {
  const html = HTML_CANDIDATES.find((p) => fs.existsSync(p));
  if (!html) {
    if (fs.existsSync(RAW)) {
      console.log('原型 HTML 不可用，复用已抽取的 shader_raw.json');
      return JSON.parse(fs.readFileSync(RAW, 'utf8'));
    }
    throw new Error('原型 HTML 找不到：' + HTML_CANDIDATES.join(' | '));
  }
  console.log('原型：' + html);
  const s = fs.readFileSync(html, 'utf8');
  const out = {};
  for (const n of NAMES) {
    const key = 'var ' + n + '=`';
    const at = s.indexOf(key);
    if (at < 0) throw new Error('shader not found: ' + n);
    const start = at + key.length;
    const end = s.indexOf('`', start);
    out[n] = s.slice(start, end);
  }
  fs.writeFileSync(RAW, JSON.stringify(out));
  return out;
}

// ES 1.00 → ES 3.00 的机械改写（方案 §3.4 / §7.1 / §7.2）
function convert(name, src) {
  const kind = META[name][2];
  let s = src;
  if (kind === 'VS' || kind === 'HDR') {
    s = s.replace(/\bvarying /g, 'out ').replace(/\battribute /g, 'in ');
  }
  if (kind === 'FS' || kind === 'FS3D') {
    s = s
      .replace(/\bvarying /g, 'in ')
      .replace(/texture2D\(/g, 'texture(')
      .replace(/gl_FragColor/g, 'outColor');
  }
  // 原型由 three.js 注入的内置 attribute / uniform ⇒ ES3 必须显式声明
  if (name === 'Ho') s = 'in vec2 position;\nin vec2 uv;\n' + s;
  // SEA_VS：海面 VBO 只有 position + aSpacing 两个属性，没有 normal ⇒ ⛔ 不注入 normal；
  // projectionMatrix / viewMatrix 是 three.js 内建 uniform，raw GLES 必须显式声明。
  if (name === 'rh') {
    // 矩阵声明必须放在 aSpacing 之后，与已验证的提交件逐字节一致（对账门禁要求字节相等）。
    s = s.replace('in float aSpacing;',
      'in float aSpacing;\nuniform mat4 projectionMatrix;\nuniform mat4 viewMatrix;');
    s = 'in vec3 position;\n' + s;
  }
  if (name === 'oh') {
    s = 'in vec3 position;\nin vec3 normal;\nuniform mat4 uModel;\n' +
      'uniform mat4 projectionMatrix;\nuniform mat4 viewMatrix;\n' +
      s.replace(/modelMatrix/g, 'uModel');
  }
  // SEA_FS / MESH_FS 的 uNoise 由 LighthouseShaders 在拼接时统一前置注入
  // （seaFs():149 / meshFs():171）—— 段内若保留会重复声明 ⇒ GLSL 编译失败。
  // POST_FS(uh) 的 uNoise 是原型自带、拼接时不注入 ⇒ ⛔ 不动。
  if (name === 'ah') s = s.replace('uniform sampler3D uNoise;\n', '');
  if (name === 'lh') s = s.replace('uniform sampler3D uNoise;\n', '');
  // D8：原型注释与实现不符 —— 保留原文注释并追加实测说明（⛔ 不许按注释改代码）
  s = s.replace(
    '// omega, phase, Q, wavelength',
    '// omega, phase, Q, wavelength\n' +
      '// ⚠️ 原型注释有误（D8）：实际打包为 (.x=√(g·k), .y=Q, .z=0.9, .w=len)，\n' +
      '//    SEA_VS 读 .y 当相位、读 .z 当 Q。⛔ 以代码为准，不要按注释改。'
  );
  return s;
}

// Kotlin 原始字符串里 $ 会插值 ⇒ 转义成 ${'$'}
const DOLLAR = '$' + '{' + "'" + '$' + "'" + '}';

function emit(raw) {
  const lines = [];
  const push = (t) => lines.push(t);

  push('package com.nasmusic.tv.visualizer.lighthouse.glsl');
  push('');
  push('/**');
  push(' * E57「灯塔」14 段着色器常量 —— 从原型 `docs/archive/海上灯塔 · 从黄昏到暴风雨夜.html` 逐行抽取，');
  push(' * 并完成 ES 1.00 → ES 3.00 的机械改写（方案 §3.4 / §7.1 / §7.2）。');
  push(' *');
  push(' * ## 改写清单（原型实测 44 处 + 4 处注入）');
  push(' * - `gl_FragColor` → `outColor`（8 处；声明与 `#version` 由 [LighthouseShaders] 统一前置）');
  push(' * - `texture2D(` → `texture(`（14 处）');
  push(' * - `varying` → `in`（片元）/ `out`（顶点）（21 处）');
  push(' * - `attribute` → `in`（1 处）');
  push(' * - 原型由 three.js 自动注入的 `position` / `normal` / `uv` / `modelMatrix` ⇒ 段首显式声明，');
  push(' *   `modelMatrix` 换成 `uModel`（§7.1 #10）');
  push(' * - 原型由 three.js `defines` 注入的 `NW` / `STEPS` / `LSTEPS` / `BEAM_STEPS` / `BEAM_RANGE`');
  push(' *   ⇒ 由 [LighthouseShaders] 在拼接时前置（8 / 44·4 / 28·3 / 24·1400）');
  push(' *');
  push(' * ⛔ 一个系数都不许调（§7.2 #1）；注释与实现冲突以实现为准（§7.2 #4）。');
  push(' *');
  push(' * 生成脚本：`tools/lighthouse/gen_glsl.js`（勿手改本文件）。');
  push(' */');
  push('internal object LighthouseGlsl {');
  push('');

  for (const n of NAMES) {
    const name = META[n][0];
    const desc = META[n][1];
    const text = convert(n, raw[n]).replace(/\$/g, DOLLAR);
    const lineCount = raw[n].split('\n').length;
    push('    /** ' + n + ' · ' + name + ' —— ' + desc + '（原型 `' + n + '`：' +
      raw[n].length + ' 字符 / ' + lineCount + ' 行） */');
    push('    const val ' + name + ' = """' + text + '"""');
    push('');
  }

  push('}');
  push('');

  const text = lines.join('\n');
  fs.mkdirSync(path.dirname(OUT), { recursive: true });
  fs.writeFileSync(OUT, text);
  return text;
}

const raw = extract();
const text = emit(raw);
console.log('generated ' + OUT);
console.log('bytes=' + text.length + ' lines=' + text.split('\n').length);