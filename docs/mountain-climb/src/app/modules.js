(() => {
  const scripts=['vendor/three.min.js',
    'vendor/generic/first-person/first-person.js',
    // BEGIN LOCAL METRICS
    
    // END LOCAL METRICS
    'vendor/generic/post-processing/post-processing.js',
    'src/world/route/seed.js','src/world/route/itinerary.js','src/world/route/spline.js','src/world/terrain/profile.js','src/world/terrain/geometry.js','src/world/terrain/karst.js','src/world/terrain/ravine.js','src/world/terrain/canyon.js','src/world/materials/creek-gravel.js',
    'src/world/materials/rain-film.js','src/world/materials/rock-grain.js','src/world/materials/stone-and-soil.js','src/world/materials/projection.js','src/world/materials/wet-rock.js','src/world/materials/wet-paving.js','src/world/terrain/banks.js','src/world/terrain/ledges.js','src/world/structures/stone-arch.js','src/world/structures/rails.js','src/world/structures/deck-board.js','src/world/structures/footpath.js',
    'src/world/materials/wood-weathering.js','src/world/materials/rail-wood.js','src/world/materials/braided-rope.js','src/world/plants/grow-leaves.js','src/world/plants/leaf-atlas.js','src/world/plants/broadleaf.js','src/world/plants/understory-blade.js','src/world/plants/undergrowth.js','src/world/plants/shrub.js','src/world/plants/bamboo.js','src/world/plants/old-growth.js','src/world/plants/ecology.js',
    'src/world/water/puddles.js','src/world/water/cascade.js','src/world/water/spray.js','src/world/water/fall-bed.js','src/world/water/surface-optics.js','src/world/water/stream.js','src/world/terrain/window.js',
    'src/render/ranges.js','src/render/sky.js','src/render/trail-fog.js','src/render/daylight.js','src/render/distant-shadows.js','src/world/materials/settings.js','src/app/scene.js'];
  window.loadLocalScripts=async (paths,progress)=>{let count=0;
    await Promise.all(paths.map(src=>new Promise((resolve,reject)=>{const script=document.createElement('script');script.async=false;
      script.onload=()=>{progress?.(++count,paths.length);resolve();};script.onerror=()=>reject(Error('无法读取 '+src));script.src=src;document.head.append(script);})));
  };
  window.loadTrailModules=progress=>loadLocalScripts(scripts,progress);
})();
