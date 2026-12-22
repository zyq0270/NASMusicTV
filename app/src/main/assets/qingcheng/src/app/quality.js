(() => {
  'use strict';

  // Only the three capped presets participate in automatic adaptation.
  const profiles = {
    low: {
      name:'流畅', pixelRatio:.86, maxPixels:720000, samples:0,
      nearShadow:768, farShadow:1024, waterScale:.25, waterInterval:1/10,
      groundCover:.37, particles:.40, maxFps:30, bloom:false
    },
    medium: {
      name:'均衡', pixelRatio:1.2, maxPixels:1440000, samples:2,
      nearShadow:1536, farShadow:1536, waterScale:.48, waterInterval:1/30,
      groundCover:.70, particles:.72, maxFps:30, bloom:true
    },
    high: {
      name:'高画质', pixelRatio:1.55, maxPixels:3686400, samples:4,
      nearShadow:2048, farShadow:2048, waterScale:.65, waterInterval:1/30,
      groundCover:1, particles:1, maxFps:60, bloom:true
    }
  };
  const levels = Object.keys(profiles);
  profiles.ultra = {...profiles.high, name:'极高（不锁帧）', maxPixels:Infinity, waterInterval:0, maxFps:0};
  // Keep the developer's resolution slider and older saved choices local to that build.
  const storageKey = document.getElementById('settings') ? 'gorge-quality-v1' : 'qingcheng-quality-v1';

  function createFrameLimiter(defaultMaxFps = 60) {
    let interval = 1000 / (defaultMaxFps > 0 ? defaultMaxFps : 60);
    let nextFrame = 0;
    return (timestamp, maxFps = defaultMaxFps) => {
      if (maxFps <= 0) {
        nextFrame = 0;
        return true;
      }
      const next = 1000 / maxFps;
      if (next !== interval) {
        interval = next;
        nextFrame = 0;
      }
      // Keep the fractional remainder on high-refresh displays, but drop missed
      // frames after a stall. Allow for browser timestamp rounding at 60 Hz.
      if (timestamp + .25 < nextFrame) return false;
      if (timestamp - nextFrame >= interval) nextFrame = timestamp;
      nextFrame += interval;
      return true;
    };
  }

  function startingLevel() {
    if (TrailScreen.touch) return 'low';
    const cores = navigator.hardwareConcurrency;
    const memory = navigator.deviceMemory;
    if ((cores > 0 && cores <= 4) || (memory > 0 && memory <= 2)) return 'low';
    if (!TrailScreen.touch && cores >= 8 && (!memory || memory >= 8)) return 'high';
    return 'medium';
  }

  function read() {
    let saved;
    try { saved = JSON.parse(localStorage.getItem(storageKey)); } catch {}
    const mode = levels.includes(saved?.quality) ? saved.quality : 'auto';
    const scale = Number.isFinite(saved?.scale) ? Math.max(.55, Math.min(1.5, saved.scale)) : 1;
    return {mode, quality:mode === 'auto' ? startingLevel() : mode, scale};
  }

  function save({mode, scale}) {
    // Uncapped rendering requires an explicit choice on each page load.
    if (mode === 'ultra') return;
    try { localStorage.setItem(storageKey, JSON.stringify({quality:mode, scale})); } catch {}
  }

  function mount(prefs, applyQuality) {
    const field = document.createElement('label');
    field.id = 'trail-quality';
    field.innerHTML = '<span>画质</span><select id="quality" aria-label="画质"></select>';
    const select = field.querySelector('select');
    const automatic = new Option('自动适配', 'auto');
    select.add(automatic);
    for (const [level,profile] of Object.entries(profiles)) select.add(new Option(profile.name,level));
    select.value = prefs.mode;
    document.getElementById('trail-orientation').after(field);

    let elapsed = 0, movingTime = 0, frames = 0;
    let slowWindows = 0, fastWindows = 0, warmup = 0, upgradeDelay = 0;
    // Highest level that has not failed this session: once a probe drops back,
    // don't keep retrying that level and stuttering every cooldown.
    let ceiling = levels.length - 1;

    function reset() {
      elapsed = movingTime = frames = 0;
      slowWindows = fastWindows = 0;
      warmup = 1.5;
    }

    function setLevel(level) {
      const changed = level !== prefs.quality;
      prefs.quality = level;
      automatic.textContent = prefs.mode === 'auto' ? '自动 · ' + profiles[level].name : '自动适配';
      reset();
      if (changed) applyQuality();
    }

    function sample(dt, moving) {
      if (prefs.mode !== 'auto' || document.hidden || dt <= 0) return;
      // One stall (for instance, rebuilding a trail section) cannot decide a window.
      const seconds = Math.min(dt, .25);
      if (warmup > 0) {
        warmup -= seconds;
        return;
      }
      upgradeDelay = Math.max(0, upgradeDelay - seconds);
      elapsed += seconds;
      if (moving) movingTime += seconds;
      frames++;
      if (elapsed < 2) return;

      const fps = frames / elapsed;
      const index = levels.indexOf(prefs.quality);
      slowWindows = fps < 28 ? slowWindows + 1 : 0;
      // Capped profiles can't exceed maxFps: holding the cap (30 → ≥27, 60 → ≥55)
      // means the level has headroom and the next one can be probed.
      const cap = profiles[prefs.quality].maxFps > 0 ? profiles[prefs.quality].maxFps : 60;
      const smooth = cap >= 60 ? fps >= 55 : fps >= cap * .9;
      // Standing still lets the water and shadow passes reuse their cached images.
      const headroom = smooth && movingTime >= elapsed * .75 && !upgradeDelay;
      fastWindows = headroom ? fastWindows + 1 : 0;
      elapsed = movingTime = frames = 0;
      if (index > 0 && (fps < 18 || slowWindows >= 2)) {
        ceiling = Math.min(ceiling, index - 1);
        upgradeDelay = 30;
        setLevel(levels[index - 1]);
      } else if (index < Math.min(levels.length - 1, ceiling) && fastWindows >= 6) {
        setLevel(levels[index + 1]);
      }
    }

    select.onchange = () => {
      prefs.mode = select.value;
      upgradeDelay = 0;
      // 手动切档 = 重新开始：清掉旧的降档记忆，否则切回「自动适配」后再也不会探升。
      ceiling = levels.length - 1;
      setLevel(prefs.mode === 'auto' ? startingLevel() : prefs.mode);
      save(prefs);
    };
    document.addEventListener('visibilitychange', reset);
    window.addEventListener('pageshow', reset);
    setLevel(prefs.quality);
    return {reset, sample};
  }

  window.TrailQuality = {profiles, read, save, mount, createFrameLimiter};
})();
