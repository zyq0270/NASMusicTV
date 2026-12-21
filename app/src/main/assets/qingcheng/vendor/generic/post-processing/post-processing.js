(() => {
'use strict';
/*! SDR shaders
MIT License

Copyright (c) 2026 Leon Lin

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

const fields = [];
function field(group, key, label, min, max, step, initial, unit = '') {
  fields.push({group, key, label, min, max, step, initial, unit, kind:Array.isArray(initial) ? 'rgb' : 'number'});
}
field('曝光与光影','exposure','曝光倍数',.125,8,.005,1.65,'×');
field('曝光与光影','autoExposure','转身时的曝光适应',0,1,.01,.3);
field('曝光与光影','ext','窗外亮度',0,2,.01,.76,'×');
field('曝光与光影','ao','接触阴影',0,1,.01,.7);
field('曝光与光影','aoRadius','接触阴影半径',.02,1,.01,.35,'m');
field('色彩','sat','饱和度',0,2,.01,1.04);
field('色彩','contrast','对比度',.5,2,.01,1.02);
field('色彩','vib','绿叶鲜艳度',0,2,.01,.3);
field('色彩','wb','白平衡',.25,2,.005,[1,.995,1.01]);
field('色彩','shadowTint','阴影色调',.25,2,.005,[.985,1,1.025]);
field('色彩','midTint','中间调色调',.25,2,.005,[1,1,1]);
field('色彩','highTint','高光色调',.25,2,.005,[1,1,1]);
field('辉光与胶片','bloom','辉光强度',0,.8,.005,.08);
field('辉光与胶片','bloomThresh','辉光阈值',0,4,.01,.59);
field('辉光与胶片','vignette','暗角',0,1,.01,.17);
field('辉光与胶片','grain','胶片颗粒',0,.12,.001,.012);
field('辉光与胶片','fade','画面淡入',0,1,.01,1);
field('镜头','aperture','景深光圈半径',0,.06,.001,0,'m');
field('镜头','focus','对焦距离',.15,30,.05,.15,'m');
field('镜头','shutter','运动模糊',0,1,.01,.1);

const effects = [];
function effect(key, label, neutral, members = [key], parent, group, hint) {
  const first = fields.find(field => field.key === members[0]);
  effects.push({key, label, neutral, fields:members, parent, group:group ?? first.group, hint});
}
effect('exposure','曝光',1);
effect('autoExposure','曝光适应',0,['autoExposure'],'exposure');
effect('ext','窗外亮度',1);
effect('ao','接触阴影',0,['ao','aoRadius']);
effect('sat','饱和度',1);
effect('contrast','对比度',1);
effect('vib','绿叶鲜艳度',0);
for (const key of ['wb','shadowTint','midTint','highTint']) {
  effect(key,fields.find(field => field.key === key).label,[1,1,1]);
}
effect('toneMapping','胶片曲线',null,[],null,'色彩');
effect('bloom','辉光',0,['bloom','bloomThresh']);
effect('vignette','暗角',0);
effect('grain','胶片颗粒',0);
effect('fade','画面淡入',1);
effect('dof','景深',0,['aperture','focus']);
effect('shutter','运动模糊',0);
effect('hdr','HDR 浮点缓冲',null,[],null,'渲染缓冲');
effect('msaa','离屏抗锯齿 (MSAA)',null,[],null,'渲染缓冲');

// Scene effects can share the panel, validation and saved settings without a screen pass.
function registerPostEffect({group, key, label, controls, hint}) {
  for (const control of controls) field(group, ...control);
  effect(key, label, 0, controls.map(control => control[0]), null, group, hint);
}

function settingsFrom(raw = {}) {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) throw Error('配置格式错误');
  const toneCurve=raw.toneCurve??'uchimura';
  if (!['agx','uchimura'].includes(toneCurve)) throw Error('无效的胶片曲线');
  const settings = {toneCurve};
  for (const {key, initial, kind, min, max} of fields) {
    const value = Object.prototype.hasOwnProperty.call(raw, key) ? raw[key] : initial;
    const valid = n => Number.isFinite(n) && n >= min && n <= max;
    if (kind === 'rgb' ? !Array.isArray(value) || value.length !== 3 || !value.every(valid) : !valid(value)) {
      throw Error('配置数值超出范围：' + key);
    }
    settings[key] = kind === 'rgb' ? value.slice() : value;
  }
  const flags = raw.enabled ?? {};
  if (typeof flags !== 'object' || Array.isArray(flags)) throw Error('无效的后期开关');
  const enabled = {master:true};
  for (const item of effects) {
    // Older files use zero intensity to disable effects that have a strength control.
    enabled[item.key] = item.neutral !== 0 || settings[item.fields[0]] !== 0;
  }
  for (const [key,value] of Object.entries(flags)) {
    if (!Object.hasOwn(enabled,key) || typeof value !== 'boolean') throw Error('无效的后期开关：' + key);
    enabled[key] = value;
  }
  settings.enabled = enabled;
  return settings;
}



function effective(settings) {
  const result = {...settings, toneMapping:settings.enabled.toneMapping};
  for (const item of effects) {
    const on = settings.enabled[item.key] && (!item.parent || settings.enabled[item.parent]);
    if (!on && item.fields.length) result[item.fields[0]] = item.neutral;
  }
  return result;
}

let panelCount = 0;

function mountPanel(mount, {settings, hasExposureMeter, exteriorLabel, labelledBy, onChange, onToggle, onDisableAll, onSave, saveHint, saveLabel}) {
  const document = mount.ownerDocument;
  const prefix = 'generic-post-' + ++panelCount;
  const panel = document.createElement('section');
  panel.className = 'generic-post';
  panel.setAttribute('aria-labelledby', labelledBy ?? prefix + '-title');
  panel.innerHTML = `
    <div class="gp-post-heading">
      <h2 id="${prefix}-title">画面后期</h2>
      <button type="button" class="gp-post-disable-all" aria-controls="${prefix}-fields">关闭各项</button>
      <label class="gp-post-switch"><input type="checkbox" class="gp-post-master" aria-controls="${prefix}-fields">总开关</label>
    </div>
    <div id="${prefix}-fields" class="gp-post-fields"></div>
    <div class="gp-post-footer">
      <div class="gp-post-feedback">
        <div class="gp-post-save-hint" hidden></div>
        <div class="gp-post-status" role="status"></div>
      </div>
      <button type="button" class="gp-post-save"></button>
    </div>`;
  const container = panel.querySelector('#' + prefix + '-fields');
  const title = panel.querySelector('#' + prefix + '-title');
  const status = panel.querySelector('.gp-post-status');
  const saveButton = panel.querySelector('.gp-post-save');
  const master = panel.querySelector('.gp-post-master');
  const disableAll = panel.querySelector('.gp-post-disable-all');
  const hint = panel.querySelector('.gp-post-save-hint');
  title.hidden = Boolean(labelledBy);
  saveButton.hidden = !onSave;
  saveButton.textContent = saveLabel;
  hint.textContent = saveHint || '';
  hint.hidden = !saveHint;
  const groups = new Map();
  const fieldsByKey = new Map(fields.map(field => [field.key, field.key === 'ext' ? {...field, label:exteriorLabel} : field]));
  const switches = [];
  const updateValues = [];
  let revision = 0;

  function markEdited() {
    revision++;
    status.textContent = '有未保存的调整';
  }

  function control(field, channel, heading, captionOverride) {
    const isColor = channel !== undefined;
    const row = document.createElement('div');
    row.className = 'gp-post-control';
    const range = document.createElement('input');
    const number = document.createElement('input');
    range.type = 'range';
    number.type = 'number';
    const value = () => isColor ? settings[field.key][channel] : settings[field.key];
    for (const input of [range, number]) {
      input.min = field.min;
      input.max = field.max;
      input.step = field.step;
      input.value = value();
    }
    updateValues.push(() => { range.value = number.value = value(); });
    const label = document.createElement('label');
    range.id = prefix + '-' + field.key + (isColor ? '-' + channel : '');
    label.htmlFor = range.id;
    const caption = isColor ? ['红', '绿', '蓝'][channel] : captionOverride || field.label;
    label.textContent = field.unit ? caption + ' (' + field.unit + ')' : caption;
    const fullName = isColor ? field.label + ' · ' + caption : field.label;
    range.setAttribute('aria-label', fullName);
    number.setAttribute('aria-label', fullName + ' 数值');

    function update(next) {
      if (range.disabled || next === value()) return;
      if (isColor) {
        const rgb = settings[field.key].slice();
        rgb[channel] = next;
        onChange(field.key, rgb);
      } else {
        onChange(field.key, next);
      }
      markEdited();
    }
    range.addEventListener('input', () => {
      number.value = range.value;
      update(range.valueAsNumber);
    });
    number.addEventListener('input', () => {
      if (!number.validity.valid || !Number.isFinite(number.valueAsNumber)) return;
      range.value = number.value;
      update(number.valueAsNumber);
    });
    number.addEventListener('blur', () => {
      // A range input clamps and snaps pasted values to this field's allowed steps.
      if (Number.isFinite(number.valueAsNumber)) {
        range.value = number.value;
        update(range.valueAsNumber);
      }
      number.value = range.value = value();
    });
    row.append(heading || label, range, number);
    return row;
  }

  function syncSwitches() {
    const enabled = settings.enabled;
    master.checked = enabled.master;
    disableAll.disabled = !enabled.master;
    for (const {effect, toggle, inputs, block} of switches) {
      const available = enabled.master && (!effect.parent || enabled[effect.parent]);
      toggle.checked = enabled[effect.key];
      toggle.disabled = !available;
      const active = available && toggle.checked;
      block.classList.toggle('gp-post-inactive', !active);
      for (const input of inputs) input.disabled = !active;
    }
  }
  function toggleChanged(key, checked) {
    onToggle(key, checked);
    syncSwitches();
    markEdited();
  }
  master.onchange = () => toggleChanged('master', master.checked);
  disableAll.onclick = () => {
    onDisableAll();
    syncSwitches();
    markEdited();
  };

  for (const effect of effects) {
    if (effect.key === 'autoExposure' && !hasExposureMeter) continue;
    let group = groups.get(effect.group);
    if (!group) {
      group = document.createElement('details');
      group.className = 'gp-post-group';
      group.open = groups.size === 0;
      const summary = document.createElement('summary');
      summary.textContent = effect.group;
      group.append(summary);
      groups.set(effect.group, group);
    }
    const block = document.createElement('div');
    block.className = 'gp-post-effect';
    const toggle = document.createElement('input');
    toggle.type = 'checkbox';
    const label = effect.key === 'ext' ? exteriorLabel : effect.label;
    toggle.setAttribute('aria-label', label);
    toggle.onchange = () => toggleChanged(effect.key, toggle.checked);
    const heading = document.createElement('label');
    heading.className = 'gp-post-switch';
    heading.append(toggle, label);
    const single = effect.fields.length === 1;
    if (!single) block.append(heading);
    if (effect.key==='toneMapping') {
      const select=document.createElement('select');
      select.setAttribute('aria-label','胶片曲线类型');
      for (const [label, value] of [['AgX', 'agx'], ['Uchimura', 'uchimura']]) {
        const option = document.createElement('option');
        option.textContent = label;
        option.value = value;
        select.append(option);
      }
      select.value=settings.toneCurve;
      updateValues.push(() => { select.value = settings.toneCurve; });
      select.onchange=()=>{onChange('toneCurve',select.value);markEdited();};
      block.append(select);
    }
    for (const key of effect.fields) {
      const field = fieldsByKey.get(key);
      if (field.kind === 'rgb') {
        const color = document.createElement('fieldset');
        color.className = 'gp-post-color';
        const legend = document.createElement('legend');
        legend.append(single ? heading : field.label);
        color.append(legend, control(field, 0), control(field, 1), control(field, 2));
        block.append(color);
      } else {
        if (single && field.unit) heading.append(' (' + field.unit + ')');
        const caption = !single && field.label === effect.label ? '强度' : undefined;
        block.append(control(field, undefined, single ? heading : null, caption));
      }
    }
    if (effect.hint || effect.key === 'hdr') {
      const hint = document.createElement('small');
      hint.className = 'gp-post-buffer-hint';
      hint.textContent = effect.hint || '关闭 HDR 会限制辉光和调色可用的高亮范围。';
      block.append(hint);
    }
    switches.push({effect, toggle, block, inputs:block.querySelectorAll('input[type="range"], input[type="number"], select')});
    group.append(block);
  }
  container.replaceChildren(...groups.values());
  syncSwitches();
  if (onSave) saveButton.onclick = async () => {
    const savedRevision = revision;
    saveButton.disabled = true;
    status.textContent = '正在保存…';
    try {
      const message = await onSave();
      status.textContent = revision === savedRevision ? message : message + '。还有未保存的调整';
    } catch (error) {
      status.textContent = error.message || '保存失败';
    } finally {
      saveButton.disabled = false;
    }
  };
  mount.append(panel);
  return {element:panel, markEdited, sync(next, heading) {
    settings = next;
    if (heading !== undefined) title.textContent = heading;
    for (const update of updateValues) update();
    syncSwitches();
  }};
}

/* Depth-based lens effects in scene-linear light. */
const LENS_FS = `
  varying vec2 vUv;
  uniform sampler2D colorMap, depthMap;
  uniform mat4 inverseViewProjection, previousViewProjection;
  uniform vec2 resolution;
  uniform float nearPlane, farPlane, focus, aperturePixels, shutter;
  float distanceAt(float d) {
    return nearPlane * farPlane / (farPlane - d * (farPlane - nearPlane));
  }
  void main() {
    float d = texture2D(depthMap, vUv).x;
    float z = distanceAt(d);
    float radius = min(20.0, aperturePixels * abs(1.0 / z - 1.0 / focus));
    vec2 travel = vec2(0.0);
    if (shutter > 0.0) {
      vec4 world = inverseViewProjection * vec4(vUv * 2.0 - 1.0, d * 2.0 - 1.0, 1.0);
      vec4 oldClip = previousViewProjection * world;
      if (oldClip.w > 0.0001) {
        travel = (vUv - (0.5 + 0.5 * oldClip.xy / oldClip.w)) * shutter;
        travel *= min(1.0, 28.0 / max(length(travel * resolution), 0.001));
      }
    }
    vec3 color = texture2D(colorMap, vUv).rgb;
    if (radius < 0.45 && length(travel * resolution) < 0.45) {
      gl_FragColor = vec4(color, 1.0); return;
    }
    float weight = 1.0;
    vec2 halfPixel = 0.5 / resolution;
    for (int i = 0; i < 18; ++i) {
      float t = (float(i) + 0.5) / 18.0;
      float angle = float(i) * 2.399963;
      vec2 disk = vec2(cos(angle), sin(angle)) * sqrt(t) * radius / resolution;
      vec2 uv = clamp(vUv + disk + travel * fract(t * 7.0), halfPixel, 1.0 - halfPixel);
      float other = distanceAt(textureLod(depthMap, uv, 0.0).x);
      // Keep sharp foreground silhouettes from bleeding into the defocused background.
      float nearer = 1.0 - smoothstep(0.02 * z, 0.10 * z, z - other);
      float otherBlur = aperturePixels * abs(1.0 / other - 1.0 / focus);
      float accept = mix(nearer, 1.0, smoothstep(0.5, 4.0, otherBlur));
      color += textureLod(colorMap, uv, 0.0).rgb * accept;
      weight += accept;
    }
    gl_FragColor = vec4(color / weight, 1.0);
  }`;

function createLens(T, renderer) {
  const current = new T.Matrix4(), previous = new T.Matrix4();
  let ready = false, target, geometry, material, quad, screenCamera;
  function allocate(type) {
    target = new T.WebGLRenderTarget(1, 1, {type, depthBuffer:false, minFilter:T.LinearFilter, magFilter:T.LinearFilter});
    geometry = new T.PlaneGeometry(2, 2);
    const uniforms = {
      colorMap:{value:null}, depthMap:{value:null}, inverseViewProjection:{value:new T.Matrix4()},
      previousViewProjection:{value:previous}, resolution:{value:new T.Vector2()},
      nearPlane:{value:0}, farPlane:{value:0}, focus:{value:0}, aperturePixels:{value:0}, shutter:{value:0},
    };
    material = new T.ShaderMaterial({uniforms, fragmentShader:LENS_FS, depthWrite:false, depthTest:false,
      toneMapped:false, blending:T.NoBlending, vertexShader:`
        varying vec2 vUv;
        void main(){vUv = uv; gl_Position = vec4(position.xy, 0.0, 1.0);}
      `});
    quad = new T.Mesh(geometry, material);
    quad.frustumCulled = false;
    screenCamera = new T.Camera();
  }
  function apply(color, depth, camera, width, height, settings, dt, focusDistance) {
    current.multiplyMatrices(camera.projectionMatrix, camera.matrixWorldInverse);
    const moved = ready && dt > 0 && dt < .3 && !current.equals(previous);
    const shutter = moved ? settings.shutter * Math.min(1, 1 / (60 * dt)) : 0;
    let result = color;
    if (settings.aperture > 0 || shutter > 0) {
      if (!target) allocate(color.type);
      target.setSize(width, height);
      const u = material.uniforms;
      u.colorMap.value = color;
      u.depthMap.value = depth;
      u.inverseViewProjection.value.multiplyMatrices(camera.matrixWorld, camera.projectionMatrixInverse);
      u.resolution.value.set(width, height);
      u.nearPlane.value = camera.near;
      u.farPlane.value = camera.far;
      u.focus.value = focusDistance ?? settings.focus;
      u.aperturePixels.value = .5 * height * camera.projectionMatrix.elements[5] * settings.aperture;
      u.shutter.value = shutter;
      renderer.setRenderTarget(target);
      renderer.render(quad, screenCamera);
      result = target.texture;
    }
    previous.copy(current);
    ready = true;
    return result;
  }
  function dispose() { target?.dispose(); geometry?.dispose(); material?.dispose(); }
  return {apply, dispose, reset() { ready = false; }};
}

const VS = 'varying vec2 vUv; void main(){ vUv = uv; gl_Position = vec4(position.xy, 0.0, 1.0); }';

const AO_FS = /* glsl */`
precision highp float;
varying vec2 vUv;
uniform sampler2D tDepth; uniform mat4 uProj; uniform mat4 uProjInv; uniform vec2 uRes; uniform float uRadius;  uniform float uFar;
vec3 viewPos(vec2 uv){ float d = texture2D(tDepth, uv).x; vec4 c = uProjInv * vec4(uv * 2.0 - 1.0, d * 2.0 - 1.0, 1.0); return c.xyz / c.w; }
float ign(vec2 p){ return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715)))); }
void main(){
  float d0 = texture2D(tDepth, vUv).x;
  if (d0 >= 0.99999) { gl_FragColor = vec4(1.0); return; }
  vec3 P = viewPos(vUv);
  vec2 px = 1.0 / uRes;
  vec3 dxa = viewPos(vUv + vec2(px.x, 0.0)) - P, dxb = P - viewPos(vUv - vec2(px.x, 0.0));
  vec3 dya = viewPos(vUv + vec2(0.0, px.y)) - P, dyb = P - viewPos(vUv - vec2(0.0, px.y));
  vec3 dx = abs(dxa.z) < abs(dxb.z) ? dxa : dxb, dy = abs(dya.z) < abs(dyb.z) ? dya : dyb;
  vec3 crossNormal = cross(dx, dy);
  float normalLength = length(crossNormal);
  if (normalLength < 1e-10) { gl_FragColor = vec4(1.0, sqrt(clamp(-P.z / uFar, 0.0, 1.0)), 0.0, 1.0); return; }
  vec3 N = crossNormal / normalLength;
  float n1 = ign(gl_FragCoord.xy), n2 = ign(gl_FragCoord.yx * 1.37 + 31.7);
  vec3 rv = normalize(vec3(cos(n1 * 6.2831853), sin(n1 * 6.2831853), 0.0));
  vec3 tangent = rv - N * dot(rv, N);
  if (dot(tangent, tangent) < 1e-6) tangent = cross(N, vec3(0.0, 0.0, 1.0));
  vec3 T = normalize(tangent), B = cross(N, T);
  float occ = 0.0, wsum = 0.0;
  const int NS = 14;
  for (int i = 0; i < NS; i++) {
    float fi = (float(i) + n2) / float(NS);
    float a = float(i) * 2.399963 + n1 * 6.2831853;
    float cz = sqrt(1.0 - fi * 0.92), sr = sqrt(1.0 - cz * cz);
    vec3 dir = T * (cos(a) * sr) + B * (sin(a) * sr) + N * cz;
    float rad = uRadius * mix(0.12, 1.0, fract(fi * 7.31 + n1) * fract(fi * 7.31 + n1));
    vec3 S = P + dir * rad + N * 0.004;
    vec4 c = uProj * vec4(S, 1.0);
    if (c.w <= 1e-5) continue;
    vec2 suv = c.xy / c.w * 0.5 + 0.5;
    if (suv.x < 0.0 || suv.x > 1.0 || suv.y < 0.0 || suv.y > 1.0) continue;
    float sz = viewPos(suv).z;
    float diff = sz - S.z;                       // >0: geometry in front of the sample
    float range = smoothstep(0.0, 1.0, uRadius / max(1e-4, abs(P.z - sz)));
    occ += step(0.0025, diff) * range * cz; wsum += cz;
  }
  float ao = 1.0 - occ / max(wsum, 1e-4);
  gl_FragColor = vec4(ao, sqrt(clamp(-P.z / uFar, 0.0, 1.0)), 0.0, 1.0);
}`;

const AOBLUR_FS = /* glsl */`
precision highp float;
varying vec2 vUv; uniform sampler2D tAO; uniform vec2 uDir; uniform float uFar;
void main(){
  vec4 c = texture2D(tAO, vUv); float z = c.y * c.y * uFar; float s = c.x, w = 1.0;
  for (int i = -3; i <= 3; i++) { if (i == 0) continue;
    vec4 t = texture2D(tAO, vUv + uDir * float(i) * 1.3);
    float k = exp(-abs(t.y * t.y * uFar - z) / (0.02 * z + 0.002)) * (1.0 - abs(float(i)) * 0.18);
    s += t.x * k; w += k; }
  gl_FragColor = vec4(s / w, c.y, 0.0, 1.0);
}`;

const OUTSIDE_FS = /* glsl */`
uniform sampler2D tDepth;
uniform vec2 uOutsideX;
uniform bool uUseOutsideX;
uniform vec4 uOutsidePlane;
uniform mat4 uInvPV;
float exteriorMask(vec2 uv) {
  float d = texture2D(tDepth, uv).x;
  vec4 world = uInvPV * vec4(uv * 2.0 - 1.0, d * 2.0 - 1.0, 1.0);
  vec3 position = world.xyz/world.w;
  bool beyondWindow = dot(vec4(position, 1.0), uOutsidePlane) > 0.0;
  return (d >= 0.99999 || beyondWindow ||
    (uUseOutsideX && (position.x < uOutsideX.x || position.x > uOutsideX.y))) ? 1.0 : 0.0;
}`;

const COMP_FS = `
varying vec2 vUv;
uniform sampler2D tColor, tAO;
uniform float uAO, uExt;
${OUTSIDE_FS}
void main() {
  vec3 color = texture2D(tColor, vUv).rgb;
  float outside = exteriorMask(vUv);
  float light = dot(color, vec3(0.2126, 0.7152, 0.0722));
  float weight = uAO * (1.0 - smoothstep(0.6, 2.5, light)) * (1.0 - 0.5 * outside);
  float ambient = 1.0;
  if (uAO > 0.0) ambient = mix(1.0, texture2D(tAO, vUv).r, weight);
  gl_FragColor = vec4(clamp(color, 0.0, 60.0) * ambient * mix(1.0, uExt, outside), 1.0);
}`;

const DOWN_FS = /* glsl */`
precision highp float;
varying vec2 vUv; uniform sampler2D tSrc; uniform vec2 uTexel; uniform float uThresh;
void main(){
  vec3 a = texture2D(tSrc, vUv).rgb * 4.0;
  a += texture2D(tSrc, vUv + uTexel * vec2(-1.0, -1.0)).rgb + texture2D(tSrc, vUv + uTexel * vec2(1.0, -1.0)).rgb
     + texture2D(tSrc, vUv + uTexel * vec2(-1.0, 1.0)).rgb + texture2D(tSrc, vUv + uTexel * vec2(1.0, 1.0)).rgb;
  a /= 8.0;
  if (uThresh > 0.0) { float l = max(a.r, max(a.g, a.b)); a *= smoothstep(uThresh * 0.5, uThresh * 2.0, l); }
  gl_FragColor = vec4(a, 1.0);
}`;
const UP_FS = /* glsl */`
precision highp float;
varying vec2 vUv; uniform sampler2D tSrc; uniform vec2 uTexel;
void main(){
  vec3 s = texture2D(tSrc, vUv + uTexel * vec2(-1.0, 0.0)).rgb + texture2D(tSrc, vUv + uTexel * vec2(1.0, 0.0)).rgb
         + texture2D(tSrc, vUv + uTexel * vec2(0.0, -1.0)).rgb + texture2D(tSrc, vUv + uTexel * vec2(0.0, 1.0)).rgb;
  s = s * 2.0 + texture2D(tSrc, vUv + uTexel * vec2(-1.0, -1.0)).rgb + texture2D(tSrc, vUv + uTexel * vec2(1.0, -1.0)).rgb
    + texture2D(tSrc, vUv + uTexel * vec2(-1.0, 1.0)).rgb + texture2D(tSrc, vUv + uTexel * vec2(1.0, 1.0)).rgb;
  gl_FragColor = vec4(s / 12.0, 1.0);
}`;

const FINAL_FS = /* glsl */`
precision highp float;
varying vec2 vUv;
uniform sampler2D tColor; uniform sampler2D tBloom;
uniform float uExposure, uBloom, uVignette, uGrain, uSeed, uSat, uContrast, uFade, uVib;
uniform bool uToneMapping, uAgX;
uniform float uExt;
uniform bool uLdr;
${OUTSIDE_FS}
#include <tonemapping_pars_fragment>
uniform vec3 uShadowTint, uMidTint, uHighTint, uWB;
uniform vec2 uRes;
float luma(vec3 c){ return dot(c, vec3(0.2126, 0.7152, 0.0722)); }
// Uchimura filmic curve; P = peak output. Same toe/linear section for SDR and HDR so the two grades match.
float uchi(float x, float P){
  const float a = 1.0, m = 0.22, l = 0.4, c = 1.33, b = 0.0;
  float l0 = ((P - m) * l) / a, S0 = m + l0, S1 = m + a * l0, C2 = (a * P) / (P - S1), CP = -C2 / P;
  float w0 = 1.0 - smoothstep(0.0, m, x), w2 = step(m + l0, x), w1 = 1.0 - w0 - w2;
  float T = m * pow(x / m, c) + b, Lc = m + a * (x - m), Sc = P - (P - S1) * exp(CP * (x - S0));
  return T * w0 + Lc * w1 + Sc * w2;
}
vec3 tonemap(vec3 c, float P){
  float l = max(luma(c), 1e-5), lt = uchi(l, P);
  vec3 byLum = c * (lt / l);
  vec3 byCh = vec3(uchi(c.r, P), uchi(c.g, P), uchi(c.b, P));
  vec3 o = mix(byLum, byCh, 0.55);
  // roll saturated highlights towards white instead of clipping to a primary
  float over = smoothstep(0.75 * P, 1.05 * P, max(o.r, max(o.g, o.b)));
  return mix(o, vec3(min(luma(o), P)), over * 0.6);
}
vec3 srgb(vec3 c){ return mix(c * 12.92, 1.055 * pow(max(c, 0.0), vec3(1.0 / 2.4)) - 0.055, step(0.0031308, c)); }
float hash(vec2 p){ vec3 p3 = fract(vec3(p.xyx) * .1031); p3 += dot(p3, p3.yzx + 33.33); return fract((p3.x + p3.y) * p3.z); }
void main(){
  vec3 c = texture2D(tColor, vUv).rgb;
  if (uExt != 1.0) {
    c = clamp(c, 0.0, 60.0) * mix(1.0, uExt, exteriorMask(vUv));
    // Match the normalized 8-bit composite target when HDR is unavailable.
    if (uLdr) c = floor(clamp(c, 0.0, 1.0) * 255.0 + 0.5) / 255.0;
  }
  if (uBloom > 0.0) c += texture2D(tBloom, vUv).rgb * uBloom;
  c *= uExposure * uWB;
  // vignette (in light, before the curve)
  if (uVignette > 0.0) {
    vec2 q = vUv - 0.5; q.x *= uRes.x / uRes.y * 0.82;
    c *= mix(1.0, (1.0 - smoothstep(0.25, 1.05, length(q))), uVignette);
  }
  // look: tint by tonal range, saturation, contrast around mid grey
  float l = luma(c);
  float sh = 1.0 - smoothstep(0.0, 0.25, l), hi = smoothstep(0.35, 1.6, l);
  c *= mix(mix(uMidTint, uShadowTint, sh), uHighTint, hi);
  if (uSat != 1.0 || uVib != 0.0) {
    l = luma(c);
    float gm = clamp((c.g - max(c.r, c.b)) / max(l, 1e-4), 0.0, 1.0);
    c = mix(vec3(l), c, uSat * (1.0 + uVib * gm));
    c.r += gm * uVib * 0.10 * l;
  }
  c = max(c, 0.0);
  if (uContrast != 1.0) c = pow(c / 0.18, vec3(uContrast)) * 0.18;
  c *= uFade;
  if (uToneMapping) c = uAgX ? AgXToneMapping(c) : tonemap(c, 1.0);
  c = srgb(clamp(c, 0.0, 1.0));
  if (uGrain > 0.0) {
    float g = hash(gl_FragCoord.xy + uSeed * 91.7) - 0.5;
    c += g * uGrain * (1.0 - 0.6 * luma(c));
  }
  gl_FragColor = vec4(c, 1.0);
}`;

function createPipeline(T, renderer, scene, camera, settings, outsideX, outsidePlane, getSampleLimit, renderScene) {
  const gl = renderer.getContext();
  const hdr = settings.enabled?.hdr !== false &&
    (renderer.extensions.has('EXT_color_buffer_float') || renderer.extensions.has('EXT_color_buffer_half_float'));
  const colorType = hdr ? T.HalfFloatType : T.UnsignedByteType;
  const colorSamples = gl.getInternalformatParameter(gl.RENDERBUFFER, hdr ? gl.RGBA16F : gl.RGBA8, gl.SAMPLES);
  const depthSamples = gl.getInternalformatParameter(gl.RENDERBUFFER, gl.DEPTH_COMPONENT24, gl.SAMPLES);
  const supportedSamples = Array.from(colorSamples).filter(n => n <= 4 && depthSamples.includes(n));
  const oldToneMapping = renderer.toneMapping;
  renderer.toneMapping = T.NoToneMapping;
  const geometry = new T.BufferGeometry();
  geometry.setAttribute('position', new T.Float32BufferAttribute([-1,-1,0, 3,-1,0, -1,3,0], 3));
  geometry.setAttribute('uv', new T.Float32BufferAttribute([0,0, 2,0, 0,2], 2));
  const quad = new T.Mesh(geometry, null);
  quad.frustumCulled = false;
  const screenCamera = new T.Camera();
  const materials = [];

  function pass(fragmentShader, values, options) {
    const uniforms = Object.fromEntries(Object.entries(values).map(([name,value]) => [name, {value}]));
    const material = new T.ShaderMaterial({
      uniforms, vertexShader: VS, fragmentShader, depthTest: false, depthWrite: false,
      toneMapped: false, blending: T.NoBlending, ...options,
    });
    materials.push(material);
    return {uniforms, draw(target) {
      quad.material = material;
      renderer.setRenderTarget(target);
      renderer.render(quad, screenCamera);
    }};
  }
  const ao = pass(AO_FS, {tDepth:null, uProj:camera.projectionMatrix, uProjInv:camera.projectionMatrixInverse,
    uRes:new T.Vector2(), uRadius:0, uFar:camera.far});
  const blur = pass(AOBLUR_FS, {tAO:null, uDir:new T.Vector2(), uFar:camera.far});
  const exterior = {tDepth:null, uExt:1, uUseOutsideX:outsideX != null,
    uOutsideX:new T.Vector2(...(outsideX ?? [])), uOutsidePlane:new T.Vector4(...(outsidePlane ?? [0,0,0,0])),
    uInvPV:new T.Matrix4()};
  const comp = pass(COMP_FS, {...exterior, tColor:null, tAO:null, uAO:0});
  const down = pass(DOWN_FS, {tSrc:null, uTexel:new T.Vector2(), uThresh:0});
  const up = pass(UP_FS, {tSrc:null, uTexel:new T.Vector2()}, {blending:T.CustomBlending,
    blendEquation:T.AddEquation, blendSrc:T.OneFactor, blendDst:T.OneFactor});
  const grade = pass(FINAL_FS, {...exterior, uLdr:!hdr, tColor:null, tBloom:null, uExposure:1, uBloom:0, uVignette:0, uGrain:0,
    uSeed:0, uSat:1, uContrast:1, uFade:1, uVib:0, uShadowTint:new T.Vector3(), uMidTint:new T.Vector3(),
    uHighTint:new T.Vector3(), uWB:new T.Vector3(), uRes:new T.Vector2(), uToneMapping:true,
    uAgX:false,toneMappingExposure:1});
  const lens = createLens(T, renderer);
  const size = new T.Vector2();
  const targetOptions = {type:colorType, minFilter:T.LinearFilter, magFilter:T.LinearFilter, depthBuffer:false};
  const main = new T.WebGLRenderTarget(1, 1, {...targetOptions, depthBuffer:true});
  main.depthTexture = new T.DepthTexture(1, 1, T.UnsignedIntType);
  const ambient = new T.WebGLRenderTarget(1, 1, targetOptions);
  const blurred = new T.WebGLRenderTarget(1, 1, targetOptions);
  const combined = new T.WebGLRenderTarget(1, 1, targetOptions);
  const pyramid = Array.from({length:6}, () => new T.WebGLRenderTarget(1, 1, targetOptions));
  let width = 0, height = 0, seed = 0, presented = false;
  let previousSampleLimit;

  function resize() {
    renderer.getDrawingBufferSize(size);
    const sampleLimit = settings.enabled?.msaa === false ? 0 : getSampleLimit();
    if (size.x === width && size.y === height && sampleLimit === previousSampleLimit) return;
    if (sampleLimit !== previousSampleLimit) {
      const samples = Math.max(0, ...supportedSamples.filter(n => n <= sampleLimit));
      if (samples !== main.samples) {
        main.dispose();
        main.samples = samples;
      }
      previousSampleLimit = sampleLimit;
    }
    width = size.x;
    height = size.y;
    presented = false;
    main.setSize(width, height);
    // Some drivers report MSAA for each attachment separately but reject the combination.
    if (main.samples) {
      renderer.setRenderTarget(main);
      if (gl.checkFramebufferStatus(gl.FRAMEBUFFER) !== gl.FRAMEBUFFER_COMPLETE) {
        renderer.setRenderTarget(null);
        main.dispose();
        main.samples = 0;
      }
      renderer.setRenderTarget(null);
    }
    combined.setSize(width, height);
    let w = width, h = height;
    for (const level of pyramid) {
      w = Math.max(1, Math.ceil(w / 2));
      h = Math.max(1, Math.ceil(h / 2));
      level.setSize(w, h);
    }
    ambient.setSize(pyramid[0].width, pyramid[0].height);
    blurred.setSize(ambient.width, ambient.height);
    ao.uniforms.uRes.value.set(ambient.width, ambient.height);
    grade.uniforms.uRes.value.set(width, height);
  }
  function composite() {
    if (settings.ao === 0 && settings.ext === 1) return main.texture;
    if (settings.ao > 0) {
      ao.uniforms.tDepth.value = main.depthTexture;
      ao.uniforms.uFar.value = camera.far;
      ao.uniforms.uRadius.value = settings.aoRadius;
      ao.draw(ambient);
      blur.uniforms.uFar.value = camera.far;
      blur.uniforms.tAO.value = ambient.texture;
      blur.uniforms.uDir.value.set(1 / ambient.width, 0);
      blur.draw(blurred);
      blur.uniforms.tAO.value = blurred.texture;
      blur.uniforms.uDir.value.set(0, 1 / ambient.height);
      blur.draw(ambient);
    }
    const u = comp.uniforms;
    u.tColor.value = main.texture;
    u.tDepth.value = main.depthTexture;
    u.tAO.value = settings.ao > 0 ? ambient.texture : null;
    u.uExt.value = settings.ext;
    u.uAO.value = settings.ao;
    u.uInvPV.value.multiplyMatrices(camera.matrixWorld, camera.projectionMatrixInverse);
    comp.draw(combined);
    return combined.texture;
  }
  function bloom(source) {
    let input = source;
    let w = width, h = height;
    for (const level of pyramid) {
      down.uniforms.tSrc.value = input;
      down.uniforms.uTexel.value.set(1 / w, 1 / h);
      down.uniforms.uThresh.value = level === pyramid[0] ? settings.bloomThresh : 0;
      down.draw(level);
      input = level.texture;
      w = level.width;
      h = level.height;
    }
    const autoClear = renderer.autoClear;
    renderer.autoClear = false;
    try {
      for (let i = pyramid.length - 1; i > 0; i--) {
        const level = pyramid[i];
        up.uniforms.tSrc.value = level.texture;
        up.uniforms.uTexel.value.set(1 / level.width, 1 / level.height);
        up.draw(pyramid[i-1]);
      }
    } finally { renderer.autoClear = autoClear; }
    return pyramid[0].texture;
  }
  function present() {
    seed = (seed + .37) % 17;
    grade.uniforms.uSeed.value = seed;
    grade.draw(null);
  }
  function prepareScene() {
    const target = renderer.getRenderTarget();
    const face = renderer.getActiveCubeFace(), level = renderer.getActiveMipmapLevel();
    try {
      resize();
      renderer.setRenderTarget(main);
      return renderer.compileAsync(scene, camera);
    } finally {
      renderer.setRenderTarget(target, face, level);
    }
  }
  function render(effectiveExposure = settings.exposure, elapsedSeconds = 0, focusDistance) {
    resize();
    renderer.setRenderTarget(main);
    const stats = renderScene();
    const useLens = settings.aperture > 0 || settings.shutter > 0;
    // When nothing needs the composited image, apply exterior exposure in the final pass.
    const gradeExterior = settings.ext !== 1 && settings.ao === 0 && settings.bloom === 0 && !useLens;
    let source = gradeExterior ? main.texture : composite();
    if (useLens) {
      source = lens.apply(source, main.depthTexture, camera, width, height, settings, elapsedSeconds, focusDistance);
    } else {
      lens.reset();
    }
    const u = grade.uniforms;
    u.uExt.value = gradeExterior ? settings.ext : 1;
    u.tDepth.value = gradeExterior ? main.depthTexture : null;
    if (gradeExterior) u.uInvPV.value.multiplyMatrices(camera.matrixWorld, camera.projectionMatrixInverse);
    u.tColor.value = source;
    u.tBloom.value = settings.bloom > 0 ? bloom(source) : null;
    u.uExposure.value = effectiveExposure;
    u.uToneMapping.value = settings.toneMapping !== false;
    u.uAgX.value = settings.toneCurve==='agx';
    u.uBloom.value = settings.bloom;
    u.uVignette.value = settings.vignette;
    u.uGrain.value = settings.grain;
    u.uSat.value = settings.sat;
    u.uContrast.value = settings.contrast;
    u.uFade.value = settings.fade;
    u.uVib.value = settings.vib;
    u.uShadowTint.value.fromArray(settings.shadowTint);
    u.uMidTint.value.fromArray(settings.midTint);
    u.uHighTint.value.fromArray(settings.highTint);
    u.uWB.value.fromArray(settings.wb);
    present();
    presented = true;
    return stats;
  }
  function suspend(directToneMapping = oldToneMapping) {
    presented = false;
    lens.reset();
    renderer.setRenderTarget(null);
    renderer.toneMapping = directToneMapping;
  }
  function resume() {
    presented = false;
    lens.reset();
    renderer.toneMapping = T.NoToneMapping;
  }
  function dispose() {
    suspend();
    for (const target of [main, combined, ambient, blurred, ...pyramid]) target.dispose();
    for (const material of materials) material.dispose();
    geometry.dispose();
    lens.dispose();
  }
  return {render, resize, prepareScene, suspend, resume, dispose, resetLens: lens.reset,
    renderGrain() { if (presented && settings.grain > 0) present(); }};
}

async function loadSettings(defaults, configUrl, storageKey, initialSettings) {
  if (initialSettings !== undefined) {
    try {
      return {settings:settingsFrom({toneCurve:'agx', ...defaults, ...initialSettings}), warning:''};
    } catch (error) {
      console.warn('无法读取传入的后期设置。', error);
      return {settings:settingsFrom({toneCurve:'agx', ...defaults}), warning:'已使用默认后期参数。'};
    }
  }
  if (storageKey !== null) {
    try {
      const cached = globalThis.localStorage.getItem(storageKey);
      if (cached) return {settings:settingsFrom(JSON.parse(cached)), warning:''};
    } catch (error) {
      console.warn('无法读取此浏览器保存的后期参数。', error);
    }
  }
  if (configUrl != null) {
    try {
      const response = await fetch(configUrl, {cache:'no-cache'});
      if (!response.ok) throw Error('HTTP ' + response.status);
      return {settings:settingsFrom(await response.json()), warning:''};
    } catch (error) {
      const warning = '已使用默认后期参数。';
      console.warn(warning, error);
      return {settings:settingsFrom({toneCurve:'agx', ...defaults}), warning};
    }
  }
  return {settings:settingsFrom({toneCurve:'agx', ...defaults}), warning:''};
}

function cameraPitchExposure(camera, strength) {
  // Camera world-forward Y equals the negated Z axis of its world matrix.
  camera.updateWorldMatrix(true, false);
  const m = camera.matrixWorld.elements;
  const y = -m[9] / Math.hypot(m[8], m[9], m[10]);
  const t = Math.max(0, Math.min(1, (y + .65) / (0.35 + 0.65)));
  return 1 + .35 * strength * (1 - t * t * (3 - 2 * t));
}

async function createPostProcessing({
  THREE: T = globalThis.THREE, renderer, scene, camera, mount,
  getSampleLimit = () => 4,
  configUrl, defaults, storageKey = 'generic-post/' + globalThis.location?.pathname,
  initialSettings, saveSettings, saveLabel = '保存画面设置',
  portraitEnabled, initialPortraitSettings, startInPortrait = false,
  outsideX, outsidePlane, measureExposure, onChange, directToneMapping = renderer?.toneMapping,
  beginSceneRender, endSceneRender, panelLabelledBy, saveHint = '',
}) {
  if (!T || !renderer || !scene || !camera) throw Error('请传入 THREE、renderer、scene 和 camera。');
  if (saveSettings != null && typeof saveSettings !== 'function') throw Error('saveSettings 需要传入函数。');
  if (measureExposure != null && typeof measureExposure !== 'function') throw Error('measureExposure 需要传入函数。');
  if (outsideX != null && (!Array.isArray(outsideX) || outsideX.length !== 2 ||
      !outsideX.every(Number.isFinite) || outsideX[0] > outsideX[1])) {
    throw Error('outsideX 需要从小到大的两个有限世界坐标。');
  }
  if (outsidePlane != null && (!Array.isArray(outsidePlane) || outsidePlane.length !== 4 ||
      !outsidePlane.every(Number.isFinite) || !Math.hypot(...outsidePlane.slice(0,3)))) {
    throw Error('outsidePlane 需要非零平面法线和世界坐标偏移。');
  }
  const {settings:landscapeSettings, warning} = await loadSettings(defaults, configUrl, storageKey, initialSettings);
  let portraitSettings;
  if (portraitEnabled) {
    const enabled = {master:true, ...Object.fromEntries(effects.map(({key}) => [key, portraitEnabled.includes(key)]))};
    try {
      portraitSettings = settingsFrom({
        ...landscapeSettings, ...initialPortraitSettings,
        enabled: {...enabled, ...initialPortraitSettings?.enabled},
      });
    } catch (error) {
      console.warn('无法读取竖屏后期设置，已使用轻量默认值。', error);
      portraitSettings = settingsFrom({...landscapeSettings, enabled});
    }
  }
  let settings = startInPortrait && portraitSettings ? portraitSettings : landscapeSettings;
  const grade = effective(settings);
  const originalToneMapping = renderer.toneMapping;
  let pipeline, panel, exposureFactor, disposed = false;

  function activate(rebuild) {
    if (rebuild && pipeline) {
      pipeline.dispose();
      pipeline = null;
    }
    if (settings.enabled.master) {
      if (pipeline) {
        pipeline.resume();
        pipeline.resize();
      } else {
        pipeline = createPipeline(T, renderer, scene, camera, grade, outsideX, outsidePlane, getSampleLimit, renderScene);
      }
    } else if (pipeline) {
      pipeline.suspend(directToneMapping);
    } else {
      renderer.toneMapping = directToneMapping;
    }
    exposureFactor = undefined;
  }
  function refresh(key, rebuild = false) {
    Object.assign(grade, effective(settings));
    if (rebuild || key === 'master') activate(rebuild);
    onChange?.(key);
  }
  function setPortrait(active) {
    if (!portraitSettings) return;
    const next = active ? portraitSettings : landscapeSettings;
    if (settings === next) return;
    const hdrChanged = settings.enabled.hdr !== next.enabled.hdr;
    settings = next;
    Object.assign(grade, effective(settings));
    activate(hdrChanged);
    panel?.sync(settings, active ? '画面后期 · 竖屏' : '画面后期');
  }
  function setSettings(next) {
    const replacement = settingsFrom(next);
    const hdrChanged = settings.enabled.hdr !== replacement.enabled.hdr;
    Object.assign(settings, replacement);
    Object.assign(grade, effective(settings));
    activate(hdrChanged);
    panel?.sync(settings);
    onChange?.();
  }
  function save() {
    const snapshot = settingsFrom(landscapeSettings);
    if (saveSettings) return saveSettings(snapshot, portraitSettings && settingsFrom(portraitSettings));
    try {
      globalThis.localStorage.setItem(storageKey, JSON.stringify(snapshot));
    } catch {
      throw Error('浏览器未能保存设置，请检查站点存储权限。');
    }
    return '已保存到此浏览器。';
  }
  function updateExposure(deltaSeconds = 0) {
    if (!settings.enabled.master || !measureExposure || grade.autoExposure <= 0) {
      const changed = exposureFactor !== undefined && exposureFactor !== 1;
      exposureFactor = 1;
      return changed;
    }
    let target = measureExposure(camera, grade.autoExposure);
    if (!Number.isFinite(target) || target <= 0) target = 1;
    const previous = exposureFactor;
    exposureFactor = previous === undefined || Math.abs(previous - target) < .001 ? target :
      T.MathUtils.lerp(previous, target, 1 - Math.exp(-Math.min(.05, Math.max(0, deltaSeconds)) * 1.6));
    return previous !== exposureFactor;
  }
  function render(elapsedSeconds = 0, focusDistance) {
    if (settings.enabled.master) return pipeline.render(grade.exposure * (exposureFactor ?? 1), elapsedSeconds, focusDistance);
    renderer.setRenderTarget(null);
    return renderScene();
  }
  function renderScene() {
    beginSceneRender?.();
    try {
      renderer.render(scene, camera);
    } finally {
      endSceneRender?.();
    }
    const {calls, triangles} = renderer.info.render;
    return {calls, triangles};
  }
  function dispose() {
    if (disposed) return;
    disposed = true;
    pipeline?.dispose();
    renderer.toneMapping = originalToneMapping;
    panel?.element.remove();
  }

  try {
    activate(false);
    if (mount) {
      panel = mountPanel(mount, {settings, hasExposureMeter:measureExposure != null,
        exteriorLabel:outsideX == null && outsidePlane == null ? '天空亮度' : '窗外亮度',
        labelledBy:panelLabelledBy, saveHint:[warning, saveHint].filter(Boolean).join(' '),
        saveLabel, onSave:storageKey === null && !saveSettings ? null : save,
        onChange(key, value) { settings[key] = value; refresh(key); },
        onToggle(key, checked) {
          settings.enabled[key] = checked;
          refresh(key, key === 'hdr' || key === 'msaa');
        },
        onDisableAll() {
          for (const {key} of effects) settings.enabled[key] = false;
          settings.enabled.master = true;
          refresh('master', true);
        }
      });
      if (settings === portraitSettings) panel.sync(settings, '画面后期 · 竖屏');
    }
  } catch (error) {
    dispose();
    throw error;
  }
  return {
    render, updateExposure, dispose, setPortrait, setSettings,
    getSettings: () => settingsFrom(settings),
    markSettingsEdited() { panel?.markEdited(); },
    resize() { if (settings.enabled.master) pipeline.resize(); },
    async prepareScene() {
      exposureFactor = undefined;
      pipeline?.resetLens();
      if (settings.enabled.master) await pipeline.prepareScene();
      else await renderer.compileAsync(scene, camera);
    },
    renderGrain() { if (settings.enabled.master) pipeline.renderGrain(); }
  };
}

Object.assign(window.TrailVendor ||= {}, {cameraPitchExposure, createPostProcessing, registerPostEffect, normalizePostSettings: settingsFrom});
})();
