(() => {
  'use strict';
  const nearStart=8,nearEnd=16,farStart=24,farEnd=32;
  const nearMid=(nearStart+nearEnd)/2,farMid=(farStart+farEnd)/2;
  const {near:nearStep,far:farStep}=Gorge.shadowSteps;
  const shadowGuard='#if defined( USE_SHADOWMAP ) && defined( SHADOWMAP_TYPE_PCF ) && NUM_DIR_LIGHT_SHADOWS > 0';
  function addDistantSampling(T, uniforms) {
    const directChunk=T.ShaderChunk.lights_fragment_begin.replace(
      /getShadow\( directionalShadowMap\[ i \],[^\n]*vDirectionalShadowCoord\[ i \] \)/,
      'gorgeSunVisibility( directionalShadowMap[ i ], directionalLightShadow, vDirectionalShadowCoord[ i ] )'
    );
    const vertexUniforms=`
      ${shadowGuard}
        uniform mat4 gorgeDistantMatrix;
        uniform vec4 gorgeGates[4];
        uniform vec2 gorgeBlendHalfWidth;
        uniform vec3 gorgeLightRight,gorgeLightUp;
        varying vec4 gorgeDistantCoord;
        varying vec2 gorgeShadowWeight;

        float gorgePastGate(vec2 xz,vec4 gate) {
          return dot(xz-gate.xy,gate.zw);
        }
        vec2 gorgeShadowBlend(vec3 pos) {
          // Signed distances to cross-sections moving along the trail, in both directions.
          float nearDist=max(gorgePastGate(pos.xz,gorgeGates[0]),gorgePastGate(pos.xz,gorgeGates[1]));
          float farDist=max(gorgePastGate(pos.xz,gorgeGates[2]),gorgePastGate(pos.xz,gorgeGates[3]));
          vec2 weight=1.-smoothstep(-gorgeBlendHalfWidth,gorgeBlendHalfWidth,vec2(nearDist,farDist));
          // Keep the blend inside both cached maps even before their next refresh.
          // The grid centres are offset two metres down in light space.
          vec3 delta=pos-cameraPosition;
          float extent=max(abs(dot(delta,gorgeLightRight)),abs(dot(delta,gorgeLightUp)+2.));
          return weight*(1.-smoothstep(vec2(15.,47.),vec2(18.,53.),vec2(extent)));
        }
      #endif`;
    const fragmentSampling=`
      ${shadowGuard}
        varying vec4 gorgeDistantCoord;
        varying vec2 gorgeShadowWeight;
        uniform sampler2DShadow gorgeDistantDepth;
        uniform vec2 gorgeDistantTexel;

        float gorgeShadowEdge(vec3 p) {
          return min(min(p.x,1.-p.x),min(p.y,1.-p.y));
        }

        float gorgeFarVisibility() {
          vec3 p=gorgeDistantCoord.xyz/gorgeDistantCoord.w;
          float fade=gorgeShadowWeight.y;
          if (fade<=0. || gorgeShadowEdge(p)<=0. || p.z<=0. || p.z>=1.) return 1.;
          float depth=p.z-.00039;
          vec2 soft=gorgeDistantTexel*1.4;
          float visible=.25*(
            texture(gorgeDistantDepth,vec3(p.xy+soft*vec2(-.8,-.4),depth))+
            texture(gorgeDistantDepth,vec3(p.xy+soft*vec2(.4,-.8),depth))+
            texture(gorgeDistantDepth,vec3(p.xy+soft*vec2(.8,.4),depth))+
            texture(gorgeDistantDepth,vec3(p.xy+soft*vec2(-.4,.8),depth))
          );
          return mix(1.,visible,fade);
        }

        float gorgeSunVisibility(sampler2DShadow nearMap, DirectionalLightShadow nearLight, vec4 coord) {
          vec3 p=coord.xyz/coord.w;
          float weight=gorgeShadowWeight.x;
          if (gorgeShadowEdge(p)<=0. || p.z<=0. || p.z>=1.) weight=0.;
          if (weight<=0.) return gorgeFarVisibility();
          float nearVisibility=getShadow(nearMap,nearLight.shadowMapSize,nearLight.shadowIntensity,
            nearLight.shadowBias,nearLight.shadowRadius,coord);
          if (weight>=1.) return nearVisibility;
          return mix(gorgeFarVisibility(),nearVisibility,weight);
        }
      #endif`;

    return material => {
      const compile=material.onBeforeCompile, cacheKey=material.customProgramCacheKey();
      material.onBeforeCompile=function(shader, renderer) {
        compile.call(this,shader,renderer);
        Object.assign(shader.uniforms,uniforms);
        shader.vertexShader=shader.vertexShader
          .replace('#include <common>','#include <common>\n'+vertexUniforms)
          .replace('#include <shadowmap_vertex>',`#include <shadowmap_vertex>
            ${shadowGuard}
              gorgeDistantCoord=gorgeDistantMatrix*(worldPosition+vec4(shadowWorldNormal*.065,0.));
              gorgeShadowWeight=gorgeShadowBlend(worldPosition.xyz);
            #endif`);
        shader.fragmentShader=shader.fragmentShader
          .replace('#include <shadowmap_pars_fragment>','#include <shadowmap_pars_fragment>\n'+fragmentSampling)
          .replace('#include <lights_fragment_begin>',directChunk);
      };
      material.customProgramCacheKey=()=>cacheKey+':distant-shadows';
      material.needsUpdate=true;
    };
  }

  Gorge.createDistantShadows=function(T,renderer,scene,world) {
    const range=120, half=range/2, layer=1;
    const camera=new T.OrthographicCamera(-half,half,half,-half,2,200);
    camera.layers.set(layer);
    const grid=Gorge.createShadowGrid(T);
    const center=new T.Vector3();
    const depth=new T.DepthTexture(1024,1024,T.UnsignedIntType);
    depth.minFilter=depth.magFilter=T.LinearFilter;
    depth.compareFunction=T.LessEqualCompare;
    const target=new T.WebGLRenderTarget(1024,1024,{depthTexture:depth});
    const matrix=new T.Matrix4();
    const toTexture=new T.Matrix4().set(.5,0,0,.5, 0,.5,0,.5, 0,0,.5,.5, 0,0,0,1);
    const texel=new T.Vector2(1/1024,1/1024);
    const gates=Array.from({length:4},()=>new T.Vector4());
    function placeGate(index,s,sign){
      const p=world.route.sample(s);
      gates[index].set(p.x,p.z,sign*Math.sin(p.yaw),-sign*Math.cos(p.yaw));
    }
    const patch=addDistantSampling(T,{
      gorgeBlendHalfWidth:{value:new T.Vector2(nearEnd-nearMid,farEnd-farMid)},
      gorgeGates:{value:gates},gorgeLightRight:{value:grid.right},gorgeLightUp:{value:grid.up},
      gorgeDistantDepth:{value:depth},gorgeDistantMatrix:{value:matrix},gorgeDistantTexel:{value:texel}
    });
    const patched=new WeakSet(), depthMaterials=new Map();
    const solidDepth=new T.MeshDepthMaterial({side:T.DoubleSide});
    let casters=[], dirty=true;

    function collectMeshes() {
      casters=[];
      scene.traverse(object=>{
        if (!object.isMesh) return;
        const material=object.material;
        if (object.receiveShadow && (material.isMeshStandardMaterial || material.isMeshLambertMaterial) && !patched.has(material)) {
          patch(material);
          patched.add(material);
        }
        const data=object.userData;
        // A tree outside the near map can still cast into the wide map.
        if (!object.castShadow && !data.shadowSpan) return;
        // Fine foliage and small stones still cast into the near map on layer 0.
        if (data.groundCover || data.kind==='bamboo' ||
            (data.kind?.startsWith('rock') && !data.largeRock)) return;
        let depthMaterial=solidDepth;
        if (material.alphaTest>0) {
          if (!depthMaterials.has(material)) depthMaterials.set(material,new T.MeshDepthMaterial({
            map:material.map,alphaMap:material.alphaMap,alphaTest:material.alphaTest,side:material.side
          }));
          depthMaterial=depthMaterials.get(material);
        }
        casters.push({object,depthMaterial,geometry:object.geometry,material});
      });
    }

    const lastPosition=new T.Vector3();
    let lastStation=0,gateStation,batches=0;
    function overlaps(span,s,radius){
      return span.max>=s-radius && span.min<=s+radius;
    }
    function update(position, streamed, force) {
      const s=world.station;
      // Follow the viewer each frame, independently of the two depth-map updates.
      if(s!==gateStation){
        placeGate(0,s+nearMid,1);
        placeGate(1,s-nearMid,-1);
        placeGate(2,s+farMid,1);
        placeGate(3,s-farMid,-1);
        gateStation=s;
      }
      if (dirty || streamed) collectMeshes();
      if(renderer.shadowMap.needsUpdate){
        for(const {object} of casters){
          const span=object.userData.shadowSpan;
          if(span)object.castShadow=overlaps(span,s,nearEnd+nearStep);
        }
      }
      if (!dirty && !streamed && !force && Math.abs(s-lastStation)<farStep &&
          position.distanceToSquared(lastPosition)<farStep*farStep) return false;
      lastStation=s;
      lastPosition.copy(position);
      grid.place(center,position,range/target.width);
      camera.position.copy(center).addScaledVector(grid.direction,108);
      camera.lookAt(center);
      camera.updateMatrixWorld();

      const previousTarget=renderer.getRenderTarget(), shadows=renderer.shadowMap.enabled;
      batches=0;
      for(const caster of casters) {
        const {object,depthMaterial}=caster;
        const span=object.userData.shadowSpan;
        if(span && !overlaps(span,s,farEnd+farStep)){
          object.layers.disable(layer);
          continue;
        }
        object.layers.enable(layer);
        batches++;
        caster.geometry=object.geometry;
        if(object.userData.shadowGeometry)object.geometry=object.userData.shadowGeometry;
        object.material=depthMaterial;
      }
      try {
        renderer.shadowMap.enabled=false;
        renderer.setRenderTarget(target);
        renderer.render(scene,camera);
      } finally {
        renderer.setRenderTarget(previousTarget);
        renderer.shadowMap.enabled=shadows;
        for(const {object,material,geometry} of casters) {
          if(!object.layers.isEnabled(layer))continue;
          object.material=material;
          object.geometry=geometry;
        }
      }
      matrix.copy(toTexture).multiply(camera.projectionMatrix).multiply(camera.matrixWorldInverse);
      dirty=false;
      return true;
    }

    function setQuality(quality) {
      const size=TrailQuality.profiles[quality].farShadow;
      if (target.width===size) return;
      target.setSize(size,size);
      texel.setScalar(1/size);
      dirty=true;
    }
    function dispose(){
      casters.length=0;
      target.dispose();
      solidDepth.dispose();
      for(const material of depthMaterials.values())material.dispose();
      depthMaterials.clear();
    }
    return {update,setQuality,dispose,range,get resolution(){return target.width;},get casterBatches(){return batches;}};
  };
})();
