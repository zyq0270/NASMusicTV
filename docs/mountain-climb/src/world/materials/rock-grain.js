(() => {
  const {hash, smooth} = Gorge;

  // Wrap the feature points so grain boundaries and fractures join across repeated tiles.
  function grainField(count, seed) {
    const cells = count * count;
    const ox = new Float32Array(cells), oy = new Float32Array(cells), tone = new Float32Array(cells);
    for (let i = 0; i < cells; i++) {
      ox[i] = .14 + .72 * hash(i, 0, seed);
      oy[i] = .14 + .72 * hash(i, 1, seed);
      tone[i] = hash(i, 2, seed);
    }
    const sample = {edge: 0, tone: 0};
    return (u, v) => {
      const x = (u - Math.floor(u)) * count, y = (v - Math.floor(v)) * count;
      const ix = Math.floor(x), iy = Math.floor(y);
      let first = Infinity, second = Infinity, closest = 0;
      for (let j = -1; j <= 1; j++) {
        const row = ((iy + j + count) % count) * count;
        for (let i = -1; i <= 1; i++) {
          const k = row + (ix + i + count) % count;
          const dx = ix + i + ox[k] - x, dy = iy + j + oy[k] - y;
          const distance = dx * dx + dy * dy;
          if (distance < first) {
            second = first; first = distance; closest = k;
          } else if (distance < second) second = distance;
        }
      }
      sample.edge = Math.sqrt(second) - Math.sqrt(first);
      sample.tone = tone[closest];
      return sample;
    };
  }

  Gorge.createRockGrain = function(seed) {
    const crystals = grainField(129, seed + 108), joints = grainField(13, seed + 201);
    const surface = {relief: 0, roughness: 0};
    return (rgb, u, v, cloud, mid, fine, grit) => {
      const joint = joints(u + .085 * cloud + .008 * fine, v + .045 * mid);
      const crack = (1 - smooth(.003, .027, joint.edge)) * smooth(.32, .61, mid + .13 * (fine - .5));
      const phase = 4*u + 7*v + 1.8*cloud + .37*mid + .052*fine;
      const veinDistance = Math.abs(phase - Math.round(phase));
      const quartz = (1 - smooth(.007, .031, veinDistance)) * smooth(.31, .58, cloud + .16*fine);
      const veinMargin = (1 - smooth(.025, .087, veinDistance)) * (1 - quartz);
      const iron = veinMargin * smooth(.45, .72, mid + .19*(grit - .5));
      const grain = crystals(u + v + .014*mid, 2*v - u + .009*fine);
      const face = smooth(.02, .24, grain.edge);
      const mica = smooth(.71, .94, grain.tone) * face;
      const feldspar = (1 - smooth(.07, .29, grain.tone)) * face;
      const facet = (grain.tone - .5) * (13 + 18*mid);
      const mineral = facet + 32*feldspar - 36*mica + quartz*(38 + 18*grit) - 52*crack;
      rgb[0] += mineral + 9*feldspar - 3*mica + 17*iron;
      rgb[1] += mineral + 2*feldspar - 3*iron;
      rgb[2] += mineral + 6*quartz + 3*mica - 16*iron;
      surface.relief = .055*feldspar - .021*mica + .085*quartz - .21*crack;
      surface.roughness = -.16*mica - .10*quartz + .13*crack;
      return surface;
    };
  };
})();
