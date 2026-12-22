(() => {
  TrailVendor.registerPostEffect({
    group:'远景雾',key:'valleyFog',label:'山谷雾气',
    controls:[
      ['fogDensity','雾气浓度',0,2,.05,.9,'×'],
      ['fogStart','起雾距离',0,45,1,8,'m']
    ]
  });
  TrailVendor.registerPostEffect({
    group:'远景雾',key:'edgeFog',label:'加载边界渐隐',
    controls:[
      ['fogWidth','雾幕宽度',0,32,1,14,'m'],
      ['fogDither','抖动渐隐宽度',0,12,1,7,'m']
    ],
    hint:'雾幕宽度设为 0 时只保留边界遮挡。抖动宽度也可单独设为 0。'
  });

  const varying = '\n#ifdef USE_FOG\nvarying vec3 trailDistances;\n#endif\n';
  const vertexPars = `
    #ifdef USE_FOG
      uniform vec4 trailFront, trailRear;
      // Approximate the curved cross-section in route.at, including the flatter outer banks.
      float trailGap(vec2 p, vec4 edge){
        vec2 delta = p - edge.xy;
        float bend = 1. - smoothstep(9., 32., abs(delta.x) / edge.w);
        float lateral = delta.x / mix(1., edge.w, bend);
        return delta.y - lateral * edge.z * bend;
      }
    #endif`;
  const vertexFog = `
    #include <fog_vertex>
    #ifdef USE_FOG
      vec2 trailXZ = cameraPosition.xz + (mvPosition.xyz * mat3(viewMatrix)).xz;
      trailDistances = vec3(trailGap(trailXZ, trailFront), -trailGap(trailXZ, trailRear), length(mvPosition.xyz));
    #endif`;
  const fade = `
    #if defined(USE_FOG) && defined(FOG_EXP2)
      {
        float rangeToEye = trailDistances.z;
        float gap = min(min(trailDistances.x, trailDistances.y), trailRange - rangeToEye);
        float depth = mix(vFogDepth, rangeToEye, smoothstep(18., 40., rangeToEye));
        float density = fogDensity * trailFog.x * max(0., depth - trailFog.y);
        float edgeVisibility = trailFog.z > 0. ? smoothstep(9., 9. + trailFog.z, gap) : step(9., gap);
        float visibility = exp(-density * density) * edgeVisibility;
        gl_FragColor.rgb = mix(fogColor, gl_FragColor.rgb, visibility);

        // Dissolve only the last faint silhouettes. Keep the screen pattern fixed across frames.
        if(trailFog.w > 0. && gap < 7. + trailFog.w){
          float threshold = fract(52.9829189 * fract(dot(floor(gl_FragCoord.xy), vec2(.06711056, .00583715))));
          if(smoothstep(7., 7. + trailFog.w, gap) <= threshold) discard;
        }
      }
    #else
      #include <fog_fragment>
    #endif`;

  Gorge.createTrailFog = function(T,route,margin){
    const front = new T.Vector4(), rear = new T.Vector4();
    const params = new T.Vector4(0,0,5,0);
    const ahead = route.ahead * route.length - margin, behind = route.behind * route.length - margin;
    const patched = new WeakSet();
    function patch(mesh){
      const material = mesh.material;
      if(!material?.fog || patched.has(material))return;
      patched.add(material);
      const compile = material.onBeforeCompile, key = material.customProgramCacheKey();
      material.onBeforeCompile = function(shader,renderer){
        compile.call(this,shader,renderer);
        shader.uniforms.trailFront = {value:front};
        shader.uniforms.trailRear = {value:rear};
        shader.uniforms.trailRange = {value:Math.max(ahead,behind)};
        shader.uniforms.trailFog = {value:params};
        shader.vertexShader = shader.vertexShader
          .replace('#include <fog_pars_vertex>','#include <fog_pars_vertex>'+varying+vertexPars)
          .replace('#include <fog_vertex>',vertexFog);
        shader.fragmentShader = shader.fragmentShader
          .replace('#include <fog_pars_fragment>','#include <fog_pars_fragment>'+varying+'uniform float trailRange;\nuniform vec4 trailFog;\n')
          .replace('#include <fog_fragment>',fade);
      };
      material.customProgramCacheKey = () => key+':trail-fog';
    }
    function place(target,s){
      const p = route.sample(s);
      target.set(p.x,p.z,Math.sin(p.yaw),Math.cos(p.yaw));
    }
    return {
      patch,
      configure({enabled,fogDensity,fogStart,fogWidth,fogDither}){
        const valley = enabled.master && enabled.valleyFog;
        const edge = enabled.master && enabled.edgeFog;
        // Keep the outermost strip opaque even with post-processing disabled.
        params.set(valley ? fogDensity : 0, fogStart, edge ? fogWidth : 0, edge ? fogDither : 0);
      },
      update(s){
        // Track the nearest possible streaming boundaries continuously, even between swaps.
        place(front,s + ahead);
        place(rear,s - behind);
      }
    };
  };
})();
