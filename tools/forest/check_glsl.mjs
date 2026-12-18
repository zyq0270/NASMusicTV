#!/usr/bin/env node
/**
 * E59「林溪木屋」离线 GLSL 校验器 —— 用真实的 GLSL ES 3.00 编译器把导出清单里的每个 program 编一遍
 * （清单 11 个 program：sky/ground/wood/foliage/water/foam/glow/smoke/pollen/shadow/vignette；以 manifest.json 为准）。
 *
 * ## 为什么必须有这一步
 *
 * Kotlin 编译**查不出 GLSL 错误**。第一次上真机是「整屏黑底白块」，根因就是拼接器漏了声明
 * （`uWaveAmp` / `uTime` / `uNoise` 未声明、mesh FS 没拼 `SKY_COMMON`、post 多拼 `CLOUD_LIB`
 * 造成 `uNoise` 重复声明）⇒ 多个 program 链接失败 ⇒ 屏幕上什么都没有。
 *
 * ## 用法（仓库根）
 *
 *   ./gradlew.bat testDebugUnitTest --tests "*ForestCabinShaderDumpTest"
 *   node tools/lighthouse/check_glsl.mjs
 *
 * 第一步把 **最终** 源码（含拼接前缀）导出到 `app/build/forest-shaders/`，
 * 第二步用 Edge/Chrome 的 WebGL2（ANGLE，与移动端驱动同类严格）逐 program 编译 + 链接。
 * 退出码 0 = 清单里的 program 全部通过。
 *
 * ⛔ 这里**不比对渲染结果**，只保证「能在真机上编译」。像素级比对见开发方案 §10.2 的真机项。
 */
import fs from 'node:fs';
import path from 'node:path';
import { spawn } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));

const ROOT = path.resolve(__dirname, '../..');
const SHADER_DIR = path.join(ROOT, 'app', 'build', 'forest-shaders');
const WORK_DIR = path.join(ROOT, 'logs_temp', 'forest_glsl_check');

const BROWSERS = [
  'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe',
  'C:\\Program Files\\Microsoft\\Edge\\Application\\msedge.exe',
  'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe',
  'C:\\Program Files (x86)\\Google\\Chrome\\Application\\chrome.exe',
];

function fail(msg) {
  console.error('✗ ' + msg);
  process.exit(1);
}

const manifestPath = path.join(SHADER_DIR, 'manifest.json');
if (!fs.existsSync(manifestPath)) {
  fail('找不到 ' + manifestPath + '\n  先跑：./gradlew.bat testDebugUnitTest --tests "*ForestCabinShaderDumpTest"');
}

const manifest = JSON.parse(fs.readFileSync(manifestPath, 'utf8'));
const programs = manifest.programs.map((p) => ({
  name: p.name,
  vs: fs.readFileSync(path.join(SHADER_DIR, p.vs), 'utf8'),
  fs: fs.readFileSync(path.join(SHADER_DIR, p.fs), 'utf8'),
}));

const browser = BROWSERS.find((b) => fs.existsSync(b));
if (!browser) fail('找不到 Edge / Chrome，无法创建 WebGL2 上下文');
if (!fs.existsSync(WORK_DIR)) fs.mkdirSync(WORK_DIR, { recursive: true });

const html = `<!doctype html>
<meta charset="utf-8"><title>glsl-check</title>
<body><pre id="out"></pre></body>
<script>
const PROGRAMS = ${JSON.stringify(programs).replace(/<\//g, '<\\/')};
const out = (s) => { document.getElementById('out').textContent += s + "\\n"; };
out('###OUT###');
const canvas = document.createElement('canvas');
canvas.width = 32; canvas.height = 32;
const gl = canvas.getContext('webgl2', { antialias: false });
if (!gl) { out('NO_WEBGL2'); }
else {
  const compile = (type, src, label) => {
    const sh = gl.createShader(type);
    gl.shaderSource(sh, src);
    gl.compileShader(sh);
    if (!gl.getShaderParameter(sh, gl.COMPILE_STATUS)) {
      const log = (gl.getShaderInfoLog(sh) || '').trim();
      out('SHADER_FAIL ' + label);
      log.split('\\n').forEach((l) => out('    ' + l));
      return null;
    }
    return sh;
  };
  for (const p of PROGRAMS) {
    const vs = compile(gl.VERTEX_SHADER, p.vs, p.name + '.vert');
    const fsh = compile(gl.FRAGMENT_SHADER, p.fs, p.name + '.frag');
    if (!vs || !fsh) { out('RESULT ' + p.name + ' FAIL'); continue; }
    const prog = gl.createProgram();
    gl.attachShader(prog, vs);
    gl.attachShader(prog, fsh);
    gl.linkProgram(prog);
    if (!gl.getProgramParameter(prog, gl.LINK_STATUS)) {
      out('LINK_FAIL ' + p.name);
      (gl.getProgramInfoLog(prog) || '').trim().split('\\n').forEach((l) => out('    ' + l));
      out('RESULT ' + p.name + ' FAIL');
    } else {
      out('RESULT ' + p.name + ' OK');
    }
  }
}
out('###END###');
</script>`;

const pagePath = path.join(WORK_DIR, 'check.html');
fs.writeFileSync(pagePath, html, 'utf8');

const args = [
  '--headless=new',
  '--disable-gpu',
  '--enable-unsafe-swiftshader',
  '--use-angle=swiftshader',
  '--no-sandbox',
  '--allow-file-access-from-files',
  '--virtual-time-budget=8000',
  '--user-data-dir=' + path.join(WORK_DIR, 'profile'),
  '--dump-dom',
  'file:///' + pagePath.replace(/\\/g, '/'),
];

const child = spawn(browser, args, { stdio: ['ignore', 'pipe', 'pipe'] });
let stdout = '';
let stderr = '';
child.stdout.on('data', (d) => (stdout += d.toString()));
child.stderr.on('data', (d) => (stderr += d.toString()));
child.on('close', () => {
  const start = stdout.indexOf('###OUT###');
  const end = stdout.indexOf('###END###');
  if (start < 0 || end < 0) {
    console.error('✗ 浏览器没产出结果（WebGL2 可能不可用）');
    console.error(stdout.slice(0, 1200));
    console.error(stderr.slice(0, 1200));
    process.exit(2);
  }
  const body = stdout.slice(start + '###OUT###'.length, end);
  process.stdout.write(body.trimEnd() + '\n');
  const lines = body
    .split('\n')
    .map((l) => l.trim())
    .filter((l) => l.startsWith('RESULT '));
  const bad = lines.filter((l) => !l.endsWith(' OK'));
  // 缺结果 = 失败。浏览器一条 RESULT 都没产出（例如 NO_WEBGL2）时，旧逻辑会打印「0 / N」却报全部通过并退出 0。
  const okNames = new Set(
    lines.filter((l) => l.endsWith(' OK')).map((l) => l.split(' ')[1]),
  );
  const missing = programs.filter((p) => !okNames.has(p.name));
  console.log('');
  console.log('总计 ' + lines.length + ' / ' + programs.length + ' 个 program');
  if (bad.length > 0 || missing.length > 0) {
    if (bad.length > 0) {
      console.error('✗ ' + bad.length + ' 个 program 失败：' + bad.map((l) => l.split(' ')[1]).join(', '));
    }
    if (missing.length > 0) {
      console.error(
        '✗ ' + missing.length + ' 个 program 没有通过（缺结果或名字对不上）：' +
          missing.map((p) => p.name).join(', '),
      );
    }
    process.exit(1);
  }
  console.log('✓ 全部通过（GLSL ES 3.00 编译 + 链接）');
});
