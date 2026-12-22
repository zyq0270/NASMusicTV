(() => {
  // Weather scales the rendered film only. The material editor keeps its saved values.
  const weather=Gorge.surfaceWeather={wetness:{value:1},puddles:1};
  // Each surface supplies its absorption colour and the fraction covered by a smooth film.
  // The slab texture doubles as the canopy mask, as it does on the stone treads.
  Gorge.rainFilm = function(material, canopyMap, kind, initialWetness, surface, reflectionGain = 1) {
    const uniforms = material.userData.surfaceUniforms ??= {};
    uniforms.wetness = {value: initialWetness};
    const compile = material.onBeforeCompile;
    const cacheKey = material.customProgramCacheKey();
    material.customProgramCacheKey = () => cacheKey + ':rain-' + kind;
    material.onBeforeCompile = function(shader, renderer) {
      compile.call(this, shader, renderer);
      shader.uniforms.wetness = {get value(){return uniforms.wetness.value*weather.wetness.value;}};
      shader.uniforms.rainCanopy = {value: canopyMap};
      shader.fragmentShader = shader.fragmentShader
        .replace('#include <common>', `#include <common>
          uniform float wetness;
          uniform sampler2D rainCanopy;`)
        .replace('#include <lights_physical_fragment>', `
          vec3 rainP = cameraPosition - vViewPosition * mat3(viewMatrix);
          float rainUp = (nonPerturbedNormal * mat3(viewMatrix)).y;
          float rainRoughnessFloor = 0.;
          ${surface}
          roughnessFactor = max(rainRoughnessFloor, roughnessFactor * mix(1., .28, film));
          normal = normalize(mix(normal, nonPerturbedNormal, .38 * film));
          #include <lights_physical_fragment>`)
        .replace('#include <opaque_fragment>', `
          vec3 rainEye = normalize(vViewPosition);
          vec3 rainRay = reflect(-rainEye, normal) * mat3(viewMatrix);
          vec2 gapUV = rainP.xz * .059 + rainRay.xz * (.18 / (max(.16, rainRay.y) + .27));
          float gap = smoothstep(.133, .221, texture2D(rainCanopy, gapUV).g + .020 * sin(19. * gapUV.y));
          float sky = smoothstep(-.32, .48, rainRay.y) * mix(.15, 1., gap);
          vec3 rainLight = mix(vec3(.045, .068, .044), vec3(.48, .57, .58), sky);
          float grazing = 1. - clamp(dot(rainEye, normal), 0., 1.);
          float fresnel = .043 + .58 * grazing * grazing * grazing;
          outgoingLight = mix(outgoingLight, rainLight, film * min(1., fresnel * ${reflectionGain.toFixed(2)}));
          #include <opaque_fragment>`);
    };
    return material;
  };
})();
