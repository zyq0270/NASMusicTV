(() => {
  const {buffer,vertex,quad,finish,noise,clamp,smooth,mix}=Gorge;
  function* banks(T,route,profile,sec,seed,mat){
    const b=buffer(),gravel=[],ds=profile.step, half=profile.strip, ns=route.length/ds, cols=profile.cells+1;
    for(let j=0;j<=ns;j++){
      if(j && j%6===0)yield;
      const s=sec.i*route.length+j*ds,p=route.sample(s);
      for(let k=0;k<cols;k++){
        const d=-half+k*ds,q=route.at(p,d),h=profile.heightAt(p,d);
        const pocket=noise(q.x*.8,s*.76,seed+3);
        const wet=mix(.44+.32*pocket,clamp(1-(h-p.wetY)*.95),p.channel);
        const light=(.64+.29*noise(q.x*.32,s*.36,seed)+pocket*.15)*(1-.61*p.cavern*(1-smooth(6,11,Math.abs(d))));
        vertex(b,[q.x,h,q.z],[d*.49,s*.49+h*.43],[light*(1-.18*wet),light*(1-.08*wet),light*(1-.23*wet)]);
        gravel.push(p.channel*(1-smooth(-.65,.38,Math.abs(d-p.creek)-p.waterWidth))*
          (1-smooth(-.10+.23*p.shoal,.28+.13*p.shoal,h-p.wetY)));
        if(k&&j){const e=j*cols+k;quad(b,e-cols-1,e-cols,e,e-1);}
      }
    }
    const geometry=finish(T,b),m=new T.Mesh(geometry,mat);
    geometry.setAttribute('gravelCover',new T.Float32BufferAttribute(gravel,1));
    m.receiveShadow=true;m.castShadow=true;m.name='沟岸与溪床';
    m.userData.category='地形';m.userData.owned=true;return m;
  }
  function bankMaterial(T,m,detail){
    const base=m.soil.clone();base.name='溪岸土岩';
    const gravel=Gorge.creekGravel(T);
    base.userData.surfaceUniforms={mossAmount:{value:1}};
    Gorge.materialTextureLayers.set(base,[['岩层颜色',detail.map],['岩层高度',detail.heightMap],['苔藓颜色',m.moss.map]]);
    base.onBeforeCompile=shader=>{
      shader.uniforms.rockMap={value:detail.map};shader.uniforms.mossMap={value:m.moss.map};
      shader.uniforms.rockSurface={value:detail.surface};
      Object.assign(shader.uniforms,base.userData.surfaceUniforms);
      shader.uniforms.gravelMap={value:gravel};
      shader.vertexShader=shader.vertexShader.replace('#include <common>','#include <common>\nvarying vec3 landP,landN; attribute float gravelCover; varying float bedCover;')
      .replace('#include <begin_vertex>','#include <begin_vertex>\nlandP=position;landN=normal;bedCover=gravelCover;');
      shader.fragmentShader=shader.fragmentShader.replace('#include <common>',`#include <common>
        varying vec3 landP,landN;
        varying float bedCover;
        uniform sampler2D rockMap,mossMap,gravelMap;
        ${Gorge.projectionWeights}
        ${Gorge.rockSampling}`)
      .replace('#include <map_fragment>',`
      vec3 p=landP,n=normalize(landN),w=gorgeProjectionWeights(p,n);
      vec3 pRock=p*.67,rockRelief;
      vec4 aux=sampleRockSurface(pRock,w,n,normalScale,rockRelief);
      float hollow=1.-smoothstep(.24,.54,aux.b);
      vec3 rock=rockColor(rockMap,pRock,w)*vec3(.97,1.015,1.07)*1.05*(1.-.12*hollow);
      float variation=rockColor(rockMap,pRock*.25,w).g;
      float rockMix=smoothstep(.075,.37,1.-n.y+.42*(variation-.135));
      vec3 litMoss=rockColor(mossMap,pRock*.57,w);
      float moss=mossCover(p,n,variation+.12*(rock.g-.14),litMoss.g);
      vec3 substrate=mix(texture2D(map,vMapUv).rgb,rock,rockMix);
      vec3 bankColor=mix(substrate,litMoss*1.08,.92*moss);
      float gravelWeight=bedCover*smoothstep(.35,.79,n.y);
      vec2 gravelUV=vec2(.85*p.x+.27*p.z,-.27*p.x+.85*p.z)+.24*variation;
      vec4 stoneChip=texture2D(gravelMap,gravelUV);
      diffuseColor.rgb=diffuse*mix(bankColor,stoneChip.rgb*(.81+1.5*variation),gravelWeight);`)
      .replace('#include <normal_fragment_maps>',`vec3 landBase=normal;
        #include <normal_fragment_maps>
        normal=normalize(mix(normal,landBase+rockRelief,rockMix));
        normal=normalize(mix(normal,landBase,.73*moss));
        vec3 bedDx=dFdx(-vViewPosition),bedDy=dFdy(-vViewPosition);
        vec3 bedTx=cross(bedDy,landBase),bedTy=cross(landBase,bedDx);
        float bedDet=dot(bedDx,bedTx);
        vec3 bedGrad=(bedTx*dFdx(stoneChip.a)+bedTy*dFdy(stoneChip.a))*.016;
        vec3 gravelN=normalize(landBase-sign(bedDet)*bedGrad/max(abs(bedDet),.000001));
        normal=normalize(mix(normal,gravelN,gravelWeight));`);
    };
    return Gorge.rainFilm(base,m.slab.map,'bank',.93,`
      vec2 channelUV=vec2(dot(p.xz,vec2(.47,.36)),p.y*.075);
      float runoff=1.-smoothstep(.085,.21,texture2D(rockMap,channelUV).g);
      float exposed=rockMix*(1.-gravelWeight);
      float soaked=wetness*mix(.53+.18*runoff+.17*hollow,.52+.30*runoff+.18*hollow,exposed);
      diffuseColor.rgb*=mix(vec3(1.),vec3(.44,.50,.55),soaked);
      roughnessFactor=mix(roughnessFactor,roughness*aux.a,exposed);
      rainRoughnessFloor=rockRoughnessFloor(normal,moss)*wetness;
      float film=wetMoss(moss,wetness,runoff,soaked*mix(.58,1.,exposed));
      film=mix(film,.28*wetness,gravelWeight);`);
  }
  Object.assign(Gorge,{banks,bankMaterial});
})();
