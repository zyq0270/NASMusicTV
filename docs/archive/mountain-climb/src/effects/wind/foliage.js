(() => {
  'use strict';
  // Compose with the wet-leaf, fog and shadow hooks. Do not move the cached
  // shadow casters or force shadow-map updates for tiny changes in leaf tilt.
  TrailNature.wind=function(){
    const patched=new WeakSet(),clock={value:0},strength={value:0};
    function attach(mesh){
      if(!mesh.isInstancedMesh||! /^(crown|fern|shrub|herb|bamboo|grove)/.test(mesh.userData.kind))return;
      const mat=mesh.material;
      if(patched.has(mat))return;
      patched.add(mat);
      const compile=mat.onBeforeCompile,key=mat.customProgramCacheKey();
      mat.onBeforeCompile=function(shader,renderer){
        compile.call(this,shader,renderer);
        shader.uniforms.trailWindTime=clock;
        shader.uniforms.trailWindPower=strength;
        shader.vertexShader=`uniform float trailWindTime,trailWindPower;
          `+shader.vertexShader.replace('#include <begin_vertex>',`
          #include <begin_vertex>
          #ifdef USE_INSTANCING
            vec3 origin=instanceMatrix[3].xyz;
            vec3 gap=origin-cameraPosition;
            float influence=trailWindPower*(1.-smoothstep(400.,1225.,dot(gap,gap)));
            if(influence>0.){
            vec3 rooted=mat3(instanceMatrix)*position;
            float h=max(0.,rooted.y);
            float phase=dot(origin.xz,vec2(.43,-.19));
            float gust=.62+.21*sin(trailWindTime*.64-phase)+.17*sin(.95*trailWindTime+phase*.57);
            float branch=dot(rooted,vec3(.94,.63,.47));
            float flex=.024*min(h,7.)*smoothstep(.02,.62,h);
            float glint=.012*smoothstep(.05,.42,h)*sin(branch*2.8-trailWindTime*3.7+phase);
            vec3 drift=vec3(.91,.0,-.41)*(flex*gust*(.55+.65*sin(1.42*trailWindTime-phase+branch*.24))+glint);
            drift.y=.34*glint;
            // Express the world wind in each rotated, nonuniformly scaled instance.
            mat3 basis=mat3(instanceMatrix);
            transformed+=influence*(drift*basis)/max(vec3(.0001),
              vec3(dot(basis[0],basis[0]),dot(basis[1],basis[1]),dot(basis[2],basis[2])));
            }
          #endif`);
      };
      mat.customProgramCacheKey=()=>key+':trail-wind-1';
      mat.needsUpdate=true;
    }
    return {attach,update(time,power){clock.value=time;strength.value=power;}};
  };
})();
