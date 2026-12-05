// E57「灯塔」P0 基线：从原型 HTML 直接跑出 golden（_0 / zi / Jo / ye），供 JVM 单测对拍。
// 用法：node tools/lighthouse/gen_golden.js
// 产物：tools/lighthouse/golden.json
const fs = require('fs');
const path = require('path');

const ROOT = path.resolve(__dirname, '../..');
const HTML_CANDIDATES = [
  'docs/海上灯塔 · 从黄昏到暴风雨夜.html',
  'docs/archive/海上灯塔 · 从黄昏到暴风雨夜.html',
  'logs_temp/pre_archive_2026-12-04/海上灯塔 · 从黄昏到暴风雨夜.html',
].map((p) => path.join(ROOT, p));
const OUT = path.join(__dirname, 'golden.json');

const html = HTML_CANDIDATES.find((p) => fs.existsSync(p));
if (!html) throw new Error('原型 HTML 找不到：' + HTML_CANDIDATES.join(' | '));
const s = fs.readFileSync(html, 'utf8');
console.log('原型：' + html);

// 取一个以 `function NAME(` 起头的函数体（括号平衡）
function fn(name) {
  const sceneStart = s.indexOf('function zi(');
  const at = s.indexOf('function ' + name + '(', sceneStart >= 0 ? sceneStart : 0);
  if (at < 0) throw new Error('function not found: ' + name);
  let i = s.indexOf('{', at);
  let depth = 0;
  for (let j = i; j < s.length; j++) {
    const c = s[j];
    if (c === '{') depth++;
    else if (c === '}') {
      depth--;
      if (depth === 0) return s.slice(at, j + 1);
    }
  }
  throw new Error('unbalanced: ' + name);
}

// Sh 参数表 + ai(smoothstep) + Jo
const shAt = s.indexOf('Sh={');
if (shAt < 0) throw new Error('Sh not found');
let braceAt = s.indexOf('{', shAt);
let depth = 0;
let shEnd = -1;
for (let j = braceAt; j < s.length; j++) {
  const c = s[j];
  if (c === '{') depth++;
  else if (c === '}') {
    depth--;
    if (depth === 0) {
      shEnd = j + 1;
      break;
    }
  }
}
const shSrc = s.slice(braceAt, shEnd);
const aiAt = s.indexOf('ai=', shEnd);
const aiEnd = s.indexOf(';', aiAt);
const aiSrc = s.slice(aiAt, aiEnd); // ai=i=>(...)

const src = `
  var Sh = ${shSrc};
  ${aiSrc};
  ${fn('Jo')}
  ${fn('_0')}
  ${fn('zi')}
  ${fn('ye')}
  var F = { tanX: 0.64706, tanY: 0.36397 };
`;

// 注意：Sh 的键顺序即原型顺序，输出时保留
const sandbox = {};
const run = new Function('out', src + `
  out.Sh = Sh;
  out.ai = ai;
  out.Jo = Jo;
  out.flash = _0;
  out.zi = zi;
  out.ye = ye;
`);
run(sandbox);

// ── 采样 ────────────────────────────────────────────────────────────────
const keys = Object.keys(sandbox.Sh);
const jo = {};
for (let t = 0; t <= 30.0001; t += 0.5) {
  const p = sandbox.Jo(+t.toFixed(3));
  const flat = {};
  for (const k of keys) flat[k] = Array.isArray(p[k]) ? p[k].map((v) => +v.toFixed(9)) : +p[k].toFixed(9);
  jo[+t.toFixed(1)] = flat;
}

const flash = [];
for (let i = 0; i <= 1.0001; i += 0.01) {
  const r = sandbox.flash(i);
  flash.push([+i.toFixed(2), +r.glow.toFixed(9), +r.flash.toFixed(9)]);
}

const prng7919 = [];
{
  const r = sandbox.zi(7919);
  for (let i = 0; i < 16; i++) prng7919.push(+r().toFixed(12));
}

const strikes = {};
for (let c = 0; c < 4; c++) {
  strikes[c] = sandbox.ye(c).map((v) => (typeof v === 'number' ? +v.toFixed(9) : v));
}

const golden = {
  source: 'docs/archive/海上灯塔 · 从黄昏到暴风雨夜.html',
  tanX: 0.64706,
  paramKeys: keys,
  jo,
  flash,
  prng7919,
  strikes,
  lightningSeed: 7919,
  cycleSeedStride: 104729,
  noiseSeed: 20240917,
};

fs.writeFileSync(OUT, JSON.stringify(golden, null, 1));
console.log('saved ' + OUT + ' bytes=' + fs.statSync(OUT).size);
console.log('params=' + keys.length + ' joPts=' + Object.keys(jo).length + ' flashPts=' + flash.length);
console.log('strikes0=' + JSON.stringify(strikes[0]));
console.log('prng7919[0..3]=' + prng7919.slice(0, 4).join(', '));