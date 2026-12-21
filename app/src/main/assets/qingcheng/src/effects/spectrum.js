// src/effects/spectrum.js —— 宿主不推数据时退化为恒速
(() => {
  'use strict';
  const N = window.TrailNature = window.TrailNature || {};
  let instance = null;
  N.spectrum = function () {
    if (instance) return instance;
    let e = 0.5, bass = 0.5, mid = 0.5, treble = 0.5, at = 0, seq = -1, last = performance.now();
    const clamp01 = v => Math.max(0, Math.min(1, v));
    const mixGain = (v, lo, hi) => v <= 0.5
      ? lo + (1 - lo) * (v / 0.5)
      : 1 + (hi - 1) * ((v - 0.5) / 0.5);
    const g = { rain: 1, rainSpeed: 1, ring: 1, wind: 1 };

    function push(p) {
      if (!p || !Number.isFinite(p.energy)) return;
      seq = p.seq;
      e += (clamp01(p.energy) - e) * 0.25;             // 宿主已是 EMA(0.35)；这里按 0.1 s 包间隔再走一阶
      if (Number.isFinite(p.bass)) bass += (clamp01(p.bass) - bass) * 0.25;
      if (Number.isFinite(p.mid)) mid += (clamp01(p.mid) - mid) * 0.25;
      if (Number.isFinite(p.treble)) treble += (clamp01(p.treble) - treble) * 0.25;
      at = performance.now();
    }
    function compute() {
      g.rain = Math.max(0.75, Math.min(1.25, mixGain(treble, 0.75, 1.25)));
      g.rainSpeed = Math.max(0.9, Math.min(1.3, mixGain(e, 0.9, 1.3)));
      g.ring = Math.max(0.7, Math.min(1.4, mixGain(bass, 0.7, 1.4)));
      g.wind = Math.max(0.7, Math.min(1.3, mixGain(mid, 0.7, 1.3)));
    }
    function update() {
      const now = performance.now(), dt = Math.min(0.1, (now - last) / 1000);
      last = now;
      if (now - at > 800) {                             // 失联 → 回基线 0.5（增益 1.0）
        const k = 1 - Math.exp(-dt / 1.2);
        e += (0.5 - e) * k; bass += (0.5 - bass) * k;
        mid += (0.5 - mid) * k; treble += (0.5 - treble) * k;
      }
      compute();
      return g;
    }
    function gains() {
      compute();
      return g;
    }
    compute();
    instance = { push, update, gains, get seq() { return seq; } };
    return instance;
  };
})();
