(() => {
  const labels = {
    color: '色调', roughness: '粗糙度', metalness: '金属度', wetness: '湿润度',
    normal: '法线强度', bumpScale: '高度强度', grainContrast: '矿物颗粒对比', mossAmount: '苔藓覆盖',
    heightStrength: '凹处深浅', puddleStrength: '积水强度'
  };
  const maximum = {roughness: 1, metalness: 1, wetness: 1, normal: 3, bumpScale: 3, grainContrast: 2, mossAmount: 2, heightStrength: 3, puddleStrength: 1};

  function editable(material) {
    const tint = material.color || material.uniforms?.waterTint?.value;
    if (!material.name || !tint?.isColor) return;
    const uniforms = material.userData.surfaceUniforms;
    const defaults = {color: '#' + tint.getHexString()};
    if (material.isMeshStandardMaterial) {
      defaults.roughness = material.roughness;
      defaults.metalness = material.metalness;
    }
    if (material.normalMap) defaults.normal = material.normalScale.x;
    if (material.bumpMap) defaults.bumpScale = material.bumpScale;
    if (uniforms) {
      for (const [key, uniform] of Object.entries(uniforms)) {
        defaults[key] = uniform.value;
      }
    }
    const storageKey = 'qingcheng.material.v1:' + location.pathname + ':' + (material.userData.settingsKey||material.name);
    const keys = Object.keys(defaults), values = {...defaults};
    function set(key, value) {
      if (!Object.hasOwn(defaults, key)) return;
      if (key === 'color') {
        if (typeof value !== 'string' || !/^#[0-9a-f]{6}$/i.test(value)) return;
        values.color = value.toLowerCase();
        tint.set(values.color);
        return;
      }
      if (!Number.isFinite(value)) return;
      values[key] = Math.max(0, Math.min(maximum[key], value));
      if (key === 'normal') material.normalScale.setScalar(values.normal);
      else if (uniforms?.[key]) uniforms[key].value = values[key];
      else material[key] = values[key];
    }
    let saved = {...values};
    function reload() {
      try {
        const stored = JSON.parse(localStorage.getItem(storageKey));
        for (const key of keys) {
          const value = stored?.[key] ?? defaults[key];
          if (value !== values[key]) set(key, value);
        }
        saved = {...values};
      } catch { /* Browser storage may be unavailable when opening local files. */ }
    }
    reload();
    return {
      name: material.name, storageKey, values, set, reload,
      fields: keys.map(key => ({key, label: labels[key], max: maximum[key]})),
      get dirty() { return keys.some(key => saved[key] !== values[key]); },
      reset() { for (const key of keys) set(key, defaults[key]); },
      save() {
        localStorage.setItem(storageKey, JSON.stringify(values));
        saved = {...values};
      }
    };
  }

  Gorge.createMaterialSettings = function(scene, baseMaterials) {
    const materials = new Set(baseMaterials);
    scene.traverse(object => {
      if (object.isMesh) materials.add(object.material);
    });
    const entries = new Map();
    for (const material of materials) {
      const entry = editable(material);
      if (entry) entries.set(material, entry);
    }
    return {
      get(material) { return entries.get(material); },
      refresh(key) {
        for (const entry of entries.values()) {
          if (!key || entry.storageKey === key) entry.reload();
        }
      }
    };
  };
})();
