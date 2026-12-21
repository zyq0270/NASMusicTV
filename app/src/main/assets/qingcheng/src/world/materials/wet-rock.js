(() => {
  // Use identical projection axes and packed height/roughness data on boulders and banks.
  Gorge.rockSampling = `
    uniform sampler2D rockSurface;
    uniform float mossAmount;
    vec3 rockColor(sampler2D tex,vec3 p,vec3 w){
      return texture2D(tex,p.yz).rgb*w.x+texture2D(tex,p.zx).rgb*w.y+texture2D(tex,p.xy).rgb*w.z;
    }
    vec2 rockSlope(vec2 packedXY){
      vec2 v=packedXY*2.-1.;
      return v/max(.25,sqrt(max(0.,1.-dot(v,v))));
    }
    vec4 sampleRockSurface(vec3 p,vec3 w,vec3 n,vec2 scale,out vec3 relief){
      vec4 sx=texture2D(rockSurface,p.yz),sy=texture2D(rockSurface,p.zx),sz=texture2D(rockSurface,p.xy);
      vec2 dx=rockSlope(sx.rg)*scale,dy=rockSlope(sy.rg)*scale,dz=rockSlope(sz.rg)*scale;
      vec3 slope=vec3(0.,dx)*w.x+vec3(dy.y,0.,dy.x)*w.y+vec3(dz,0.)*w.z;
      relief=mat3(viewMatrix)*(slope-n*dot(n,slope));
      return sx*w.x+sy*w.y+sz*w.z;
    }
    float mossCover(vec3 p, vec3 n, float patchValue, float tone){
      float ledge=smoothstep(.07,.65,n.y+.19*cos(p.x*2.4+p.z*.9));
      float patchiness=smoothstep(.077,.196,patchValue+.38*(tone-.127));
      return clamp(ledge*patchiness*mossAmount,0.,1.);
    }
    float rockRoughnessFloor(vec3 n, float moss){
      // Broaden highlights where a pixel covers several different surface orientations.
      vec3 dx=dFdx(n),dy=dFdy(n);
      float variance=min(.13,.22*(dot(dx,dx)+dot(dy,dy)));
      return sqrt(.11+.115*moss+variance);
    }
    float wetMoss(float cover, float moisture, float runoff, float film){
      return mix(film,moisture*(.40+.20*runoff),cover);
    }`;
  Gorge.wetRock=(m,detail,canyon=false)=>{
    const rock=m.rock.clone();
    rock.map=detail.map;
    const style={mossAmount:{value:1},heightStrength:{value:1},grainContrast:{value:1}};
    rock.userData.surfaceUniforms=style;
    Gorge.materialTextureLayers.set(rock,[['高度',detail.heightMap],['苔藓颜色',m.moss.map]]);
    const vary='varying vec3 sampleP,rockNormal;';
    rock.onBeforeCompile=s=>{
      s.uniforms.mossTex={value:m.moss.map};
      s.uniforms.rockSurface={value:detail.surface};
      Object.assign(s.uniforms,style);
      s.vertexShader=s.vertexShader.replace('#include <common>','#include <common>\n'+vary)
        .replace('#include <begin_vertex>',`#include <begin_vertex>
          mat4 basis=modelMatrix;
          #ifdef USE_INSTANCING
            basis=modelMatrix*instanceMatrix;
          #endif
          sampleP=(basis*vec4(position,1.)).xyz;
          rockNormal=normalize(transpose(inverse(mat3(basis)))*normal);`);
      s.fragmentShader=s.fragmentShader.replace('#include <common>',`#include <common>
        ${vary}
        ${Gorge.projectionWeights}
        ${Gorge.rockSampling}
        uniform sampler2D mossTex;
        uniform float heightStrength,grainContrast;
        vec3 coarseGrain(sampler2D albedo,vec2 uv){
          vec2 px=uv*vec2(textureSize(albedo,0));
          float footprint=max(length(dFdx(px)),length(dFdy(px)));
          return textureLod(albedo,uv,log2(max(8.,footprint))).rgb;
        }`)
        .replace('#include <map_fragment>',`
          vec3 nRock=normalize(rockNormal);
          vec3 w=gorgeProjectionWeights(sampleP,nRock);
          vec3 pRock=sampleP*.67;
          ${canyon?`// Break the mineral repeat across tall uninterrupted faces.
          pRock+=.24*sin(sampleP.zxy*.84+sampleP.yzx*.49)+.11*sin(sampleP.yzx*1.46);`:''}
          vec3 stratum=rockColor(map,pRock,w);
          ${canyon?'stratum=mix(stratum,rockColor(map,pRock*.53+vec3(.37,.53,.17),w),.35);':''}
          if(grainContrast!=1.){
            vec3 coarse=coarseGrain(map,pRock.yz)*w.x+coarseGrain(map,pRock.zx)*w.y+coarseGrain(map,pRock.xy)*w.z;
            stratum=max(vec3(0.),coarse+(stratum-coarse)*grainContrast);
          }
          vec3 rockRelief;
          vec4 aux=sampleRockSurface(pRock,w,nRock,normalScale,rockRelief);
          float speck=rockColor(map,pRock*.25,w).g;
          vec3 mossColor=rockColor(mossTex,pRock*.57,w);
          float moss=mossCover(sampleP,nRock,speck,mossColor.g);
          float cavity=1.-.12*heightStrength*(1.-smoothstep(.24,.54,aux.b));
          vec3 mineral=stratum*vec3(.97,1.015,1.07)*1.05*cavity;
          diffuseColor.rgb=diffuse*mix(mineral,mossColor*1.08,.92*moss);`)
        .replace('#include <roughnessmap_fragment>','float roughnessFactor=roughness*aux.a;')
        .replace('#include <normal_fragment_maps>','normal=normalize(normal+rockRelief*(1.-.73*moss));');
    };
    return Gorge.rainFilm(rock,m.slab.map,canyon?'canyon':'stone',.88,`
      // Runoff follows the walls. Water collects in surface pits; moss absorbs it diffusely.
      vec2 channelUV = vec2(dot(sampleP.xz, vec2(.47, .36)), sampleP.y * .075);
      float runoff = 1. - smoothstep(.085, .21, texture2D(map, channelUV).g);
      float hollow = 1. - smoothstep(.27, .57, aux.b);
      float pool = smoothstep(.18, .84, nRock.y);
      float soaked = wetness * (.43 + .32 * mix(runoff, 1., pool) + .25 * hollow);
      diffuseColor.rgb *= mix(vec3(1.), vec3(.45, .51, .55), soaked);
      rainRoughnessFloor = rockRoughnessFloor(normal,moss)*wetness;
      float film = wetMoss(moss,wetness,runoff,soaked);
      ${canyon?`rainRoughnessFloor=max(.42,rainRoughnessFloor);
      film*=.43+.57*smoothstep(-.88,.08,rainUp);`:''}`,canyon?.63:1);
  };
})();
