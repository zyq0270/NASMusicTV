// src/platform/host.js —— 没有宿主时整段不生效
(() => {
  'use strict';
  const q = window.Qingcheng = { version: 1 };
  let audio = null, weather = null, walker = null, ready = false;
  let frames = 0, fps = 0, fpsAt = 0;              // 自带计数器：页面既有的 FPS 读数只在勾选时才更新

  q.attach = (refs) => {
    if (!refs) return;
    audio = refs.audio || null;
    weather = refs.weather || null;
    walker = refs.walker || null;
  };

  q.setAudio = (p) => {
    if (!p || p.seq <= (audio?.seq ?? -1)) return;      // 丢乱序
    audio?.push(p);
  };
  q.setWeather = (k) => { weather?.set(k); };
  q.setTour = (on) => { if (on) walker?.startTour(); else walker?.stopTour?.(); };
  q.frame = (now) => {                             // 由 walk.js 的 render() 每帧调用
    ready = true;                                  // 第一帧即"已出画"
    frames++;
    if (!fpsAt) { fpsAt = now; return; }
    if (now - fpsAt < 500) return;
    fps = frames * 1000 / (now - fpsAt); frames = 0; fpsAt = now;
  };
  q.fps = () => (fpsAt ? fps : 0);                 // 0 = 还没跑够 500 ms，宿主退回旧口径
  q.envLabel = () => weather?.label?.() ?? '';
  q.ready = () => ready;
})();
