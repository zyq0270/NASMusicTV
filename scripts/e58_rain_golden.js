#!/usr/bin/env node
/**
 * E58「午夜窗雨」golden 基线生成器（方案 §10.1 G-F / §10.2 G-4）。
 *
 * 做法（照抄项目既有 harness 形制）：**原文抽取**原型 `docs/Midnight Window — rain on glass.html`
 * 第 120–840 行的 IIFE，桩掉 `document` / `canvas` / `AudioContext` / `requestAnimationFrame`，
 * 只把**物理与场景**留在沙箱里跑；⛔ 不在脚本里重写任何公式。
 *
 * ## 两处必要的桩化（否则 golden 不可比）
 * 1. 原型的 `Math.random()` 不可播种 ⇒ 全局替换为 `__mr()`（mulberry32 固定种子），
 *    这样 Kotlin 侧 `RainRandom(DEFAULT_SEED)` 能逐位对齐。
 * 2. `noiseTile`（原型 230-240）在模块初始化期会消耗 18432 次 `Math.random`，
 *    而 Kotlin 侧噪点瓦片用的是**独立随机流**（`RainRandom(0x4E4F4953)`，见 `RainSprites.noiseTile`）。
 *    ⇒ 脚本把这一段单独替换成 `__noise()`，让全局流只被「物理 + 闪电」消耗。
 *
 * ## 输出
 * `app/src/test/resources/rain_golden.txt`：每 10 帧一行
 * `frame|n|x0,y0,r0,vy0|x1,…`（活跃滴前 8 个，按 `drops` 原顺序）。
 * 解析逻辑在 `RainPhysicsGoldenTest`（纯文本，⛔ 不引 JSON 依赖）。
 */
'use strict';

const fs = require('fs');
const path = require('path');
const vm = require('vm');

const HTML = path.resolve(__dirname, '..', 'docs', 'Midnight Window — rain on glass.html');
const OUT = path.resolve(__dirname, '..', 'app/src/test/resources/rain_golden.txt');

const SEED_PHYS = 0x4E3538; // 与 RainRandom.DEFAULT_SEED 一致（"N58"）
const W = 1920;
const H = 1080;
const INTENSITY = 0.55;
const DT = 1 / 60;
const FRAMES = 600;
const SNAPSHOT_EVERY = 10;
const HEAD = 8;

// ── 1. 抽取本体（第 120–840 行，0-based 119..839） ────────────────────
const lines = fs.readFileSync(HTML, 'utf8').split('\n');
const startIdx = lines.findIndex((l) => l.trim() === '(() => {');
if (startIdx < 0) throw new Error('找不到 IIFE 起始行 `(() => {`');
let endIdx = -1;
for (let i = lines.length - 1; i > startIdx; i--) {
  if (lines[i].trim() === '})();') { endIdx = i; break; }
}
if (endIdx < 0) throw new Error('找不到 IIFE 结束行 `})();`');
let src = lines.slice(startIdx, endIdx).join('\n');

// ── 2. 桩化：noiseTile 独立流 + 其余走可播种流 ────────────────────────
const noiseStart = src.indexOf('const noiseTile = (() => {');
const noiseEnd = src.indexOf('})();', noiseStart);
if (noiseStart < 0 || noiseEnd < 0) throw new Error('找不到 noiseTile 块');
const noiseBlock = src.slice(noiseStart, noiseEnd + 5);
const noiseStubbed = noiseBlock.replace(/Math\.random\(\)/g, '__noise()');
src = src.slice(0, noiseStart) + noiseStubbed + src.slice(noiseEnd + 5);

const usedNoise = (src.match(/__noise\(\)/g) || []).length;
src = src.replace(/Math\.random\(\)/g, '__mr()');

// ── 3. 导出物理函数（插在 `})();` 之前，仍在 IIFE 作用域内） ─────────
const EXPORT_BLOCK = `
globalThis.__rain = {
  addRain, updateDrops, clearAt, wipe, wipeLine, runSweep, seed, spawnDrop,
  drops: () => drops,
  setIntensity: (v) => { intensity = v; },
  stats: () => ({ W, H, DPR, BW, BH, FW, FH }),
  mulberry,
};
`;
// ⚠️ IIFE 的闭合 `})();` 在抽取时被 endIdx 排除了 ⇒ 这里补回来，否则 vm 报 "Unexpected end of input"
src = src + EXPORT_BLOCK + '})();\n';

// ── 4. 沙箱 ───────────────────────────────────────────────────────────
function stubCtx() {
  const grad = () => ({ addColorStop() {} });
  return {
    setTransform() {}, scale() {}, translate() {}, save() {}, restore() {},
    clip() {}, clipPath() {}, beginPath() {}, closePath() {},
    arc() {}, ellipse() {}, fill() {}, stroke() {},
    fillRect() {}, strokeRect() {}, clearRect() {}, rect() {},
    drawImage() {}, putImageData() {}, drawFocusIfNeeded() {},
    createRadialGradient: grad, createLinearGradient: grad,
    createPattern() { return { setTransform() {} }; },
    createImageData(w, h) {
      return { width: w, height: h, data: new Uint8ClampedArray(w * h * 4) };
    },
    globalCompositeOperation: 'source-over',
    globalAlpha: 1,
    fillStyle: null,
    strokeStyle: null,
    lineWidth: 1,
    imageSmoothingEnabled: true,
    imageSmoothingQuality: 'high',
  };
}

function stubCanvas(w, h) {
  return {
    width: w || 2,
    height: h || 2,
    getContext() { return stubCtx(); },
    setAttribute() {},
    addEventListener() {},
    classList: { add() {}, remove() {} },
    style: { setProperty() {} },
  };
}

function stubEl() {
  const el = {
    width: 2,
    height: 2,
    value: '55',
    textContent: '',
    dataset: { scene: 'city' },
    style: { setProperty() {}, transform: '' },
    classList: { add() {}, remove() {} },
    addEventListener() {},
    setAttribute() {},
    querySelectorAll() { return []; },
    getContext() { return stubCtx(); },
  };
  return el;
}

// 可播种流（与 RainRandom 逐位一致）
function mulberry(a) {
  return () => {
    a |= 0;
    a = (a + 0x6D2B79F5) | 0;
    let t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

const physRnd = mulberry(SEED_PHYS);
const noiseRnd = mulberry(0x4e4f4953);
let randomCalls = 0;
let noiseCalls = 0;

const sandbox = {
  console,
  Math,
  Date,
  Uint8ClampedArray,
  Float64Array,
  document: {
    querySelector: () => stubEl(),
    createElement: (tag) => (tag === 'canvas' ? stubCanvas(2, 2) : stubEl()),
    addEventListener() {},
    hidden: false,
  },
  requestAnimationFrame() { return 1; },
  cancelAnimationFrame() {},
  performance: { now: () => 0 },
  matchMedia: () => ({ matches: false, addEventListener() {} }),
  innerWidth: W,
  innerHeight: H,
  devicePixelRatio: 1,
  addEventListener() {},
  setTimeout: () => 0,
  clearTimeout() {},
  setInterval: () => 0,
  clearInterval() {},
  DOMMatrix: undefined,
  AudioContext: undefined,
  webkitAudioContext: undefined,
  __mr() { randomCalls++; return physRnd(); },
  __noise() { noiseCalls++; return noiseRnd(); },
};
sandbox.window = sandbox;
sandbox.globalThis = sandbox;

vm.createContext(sandbox);
vm.runInContext(src, sandbox, { filename: 'rain-on-glass.prototype.js' });

if (!sandbox.__rain) throw new Error('导出失败：__rain 不存在');

// ── 5. 推进 600 帧并落快照 ────────────────────────────────────────────
const rain = sandbox.__rain;
rain.setIntensity(INTENSITY);

const rows = [];
function snap(frame) {
  const d = rain.drops();
  const head = [];
  let sx = 0, sy = 0, sr = 0, sv = 0;
  for (let i = 0; i < d.length; i++) {
    const o = d[i];
    sx += o.x; sy += o.y; sr += o.r; sv += o.vy;
    if (i < Math.min(HEAD, d.length)) {
      head.push([o.x, o.y, o.r, o.vy].map((v) => String(Number(v.toFixed(9)))).join(','));
    }
  }
  // 末段是**全池聚合**（前 8 滴常是「还没滑落的静止滴」，只靠它们判别力不足）
  const agg = [sx, sy, sr, sv].map((v) => String(Number(v.toFixed(6)))).join(',');
  rows.push(frame + '|' + d.length + '|' + head.join('|') + '|' + agg);
}

// 原型在 `resize()`（模块初始化）里已 sprinkleBeads 一次、`seed()` 已预热 70 帧；
// 这里只从「seed 之后」开始记帧 ⇒ 与 Kotlin 侧 `seedBeads → seed` 的顺序一致。
snap(0);
for (let f = 1; f <= FRAMES; f++) {
  rain.addRain(DT);
  rain.updateDrops(DT);
  if (f % SNAPSHOT_EVERY === 0) snap(f);
}

const header = [
  '# E58 rain-on-glass golden baseline',
  '# 原型：docs/Midnight Window — rain on glass.html（IIFE 120-840 行原文抽取）',
  '# 桩化：Math.random → mulberry32(0x4E3538)；noiseTile → 独立流；canvas/audio/rAF 全 no-op',
  '# 参数：W=' + W + ' H=' + H + ' intensity=' + INTENSITY + ' dt=1/60 frames=' + FRAMES,
  '# 列：frame|活跃滴数|x0,y0,r0,vy0|x1,...（前 ' + HEAD + ' 个，按 drops 原顺序）',
  '# 随机消耗：phys=' + randomCalls + ' noise=' + noiseCalls,
].join('\n');

fs.mkdirSync(path.dirname(OUT), { recursive: true });
fs.writeFileSync(OUT, header + '\n' + rows.join('\n') + '\n', 'utf8');

console.log('golden 已写入：' + OUT);
console.log('快照行数=' + rows.length + ' 物理随机调用=' + randomCalls + ' 噪点随机调用=' + noiseCalls);
console.log('stats=' + JSON.stringify(rain.stats()));