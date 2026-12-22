(() => {
  const treadWear=`
    if(timberTread.x>=0.){
      float crossTrail=abs(2.*timberTread.x-1.);
      float polish=(1.-smoothstep(.22,.81,crossTrail))*smoothstep(.52,.88,texelRoughness.g);
      float toJoint=min(timberTread.y,1.-timberTread.y);
      float joint=(1.-smoothstep(.012,.15,toJoint))*(.25+.75*crossTrail);
      float luminance=dot(diffuseColor.rgb,vec3(.2126,.7152,.0722));
      diffuseColor.rgb=mix(diffuseColor.rgb,vec3(luminance*1.16,luminance*1.12,luminance*1.04),.52*polish);
      diffuseColor.rgb*=1.-.23*joint;
      roughnessFactor*=1.-.18*polish-.13*joint;
      woodFilm=clamp(woodFilm+.28*joint+.12*polish,0.,1.);
    }`;

  function weatheredWood(material,deck,canopyMap){
    const vary='varying vec3 timberPosition; varying float timberUp;';
    material.onBeforeCompile=shader=>{
      shader.vertexShader=shader.vertexShader
        .replace('#include <common>','#include <common>\n'+vary+(deck?'\nattribute vec2 treadUv; varying vec2 timberTread;':''))
        .replace('#include <begin_vertex>',`#include <begin_vertex>
          timberPosition=(modelMatrix*vec4(position,1.)).xyz;
          timberUp=normalize(mat3(modelMatrix)*normal).y;
          ${deck?'timberTread=treadUv;':''}`);
      shader.fragmentShader=shader.fragmentShader
        .replace('#include <common>',`#include <common>
          ${vary} ${deck?'varying vec2 timberTread;':''}
          float woodHash(vec2 p){vec3 q=fract(p.xyx*vec3(.1031,.11369,.13787));q+=dot(q,q.yzx+19.19);return fract((q.x+q.y)*q.z);}
          float woodNoise(vec2 p){
            vec2 f=fract(p);f=f*f*(3.-2.*f);vec2 i=floor(p);
            return mix(mix(woodHash(i),woodHash(i+vec2(1.,0.)),f.x),
                       mix(woodHash(i+vec2(0.,1.)),woodHash(i+1.),f.x),f.y);
          }`)
        .replace('#include <roughnessmap_fragment>',`#include <roughnessmap_fragment>
          float woodFilm=0.;
          #if defined( USE_ROUGHNESSMAP ) && defined( USE_BUMPMAP )
            float exposure=smoothstep(-.88,.74,timberUp);
            float grooves=1.-smoothstep(.24,.68,texture2D(bumpMap,vBumpMapUv).r);
            float pores=max(1.-smoothstep(.55,.90,texelRoughness.g),.85*grooves);
            float wetPattern=woodNoise(timberPosition.xz*1.48+vec2(.31,.17)*timberPosition.y);
            float streaks=woodNoise(vMapUv*vec2(39.,2.7));
            float patches=smoothstep(.22,.73,wetPattern+.28*(streaks-.5)+.20*(pores-.5));
            woodFilm=(.44+.56*exposure)*(.68+.24*patches+.08*pores);
            ${deck?treadWear:''}
            diffuseColor.rgb*=1.-.08*grooves;
          #endif`)
        .replace('#include <normal_fragment_maps>',`#include <normal_fragment_maps>
          // Three.js selects one of the two maps by default. Apply height relief over the grain normals.
          #if defined( USE_NORMALMAP ) && defined( USE_BUMPMAP )
            normal=perturbNormalArb(-vViewPosition,normal,dHdxy_fwd(),faceDirection);
          #endif`);
    };
    material.customProgramCacheKey=()=>deck?'rain-tread':'rain-rail';
    return Gorge.rainFilm(material,canopyMap,'wood',1,`
      float film = wetness * woodFilm;
      diffuseColor.rgb *= mix(vec3(1.), vec3(.43, .39, .35), film);
      roughnessFactor *= 1. - .24 * film;
      normal = normalize(mix(normal, nonPerturbedNormal, .32 * film));`, 1.52);
  }

  // Side grain and end grain occupy the left and right halves of the atlas, respectively.
  Gorge.bridgeWoodMaterials = function(T,canopyMap) {
    const size=512, pixels=Gorge.weatheredWoodPixels(size);
    function texture(data,srgb){
      const map=new T.DataTexture(data,size*2,size);
      if(srgb)map.colorSpace=T.SRGBColorSpace;
      map.wrapT=T.RepeatWrapping;map.anisotropy=8;
      map.generateMipmaps=true;map.minFilter=T.LinearMipmapLinearFilter;map.magFilter=T.LinearFilter;
      map.needsUpdate=true;
      return map;
    }
    const rail=new T.MeshStandardMaterial({
      name:'栈道圆木',vertexColors:true,roughness:1,
      map:texture(pixels.color,true),normalMap:texture(pixels.normal,false),roughnessMap:texture(pixels.roughness,false),
      bumpMap:texture(pixels.height,false),bumpScale:.85
    });
    const timber=rail.clone();
    return {rail:weatheredWood(rail,false,canopyMap),timber:weatheredWood(timber,true,canopyMap)};
  };
})();
