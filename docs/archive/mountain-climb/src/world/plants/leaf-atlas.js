(() => {
  let atlases;
  Gorge.prepareLeafAtlas = function(seed) {
    if (!atlases) atlases = Gorge.growLeaves(seed);
    return atlases;
  };
  Gorge.leafUV=(tile,t,v,bank=null)=>{
    const u=(tile%2+.021+.958*v)*.5;
    return [bank===null?u:(bank+u)*.5,(1-Math.floor(tile/2)+.021+.958*t)*.5];
  };
  Gorge.plantStem=(b,...args)=>{
    const start=b.uv.length;
    Gorge.tube(b,...args);
    for(let i=start;i<b.uv.length;i+=2){b.uv[i]=2.5/1024;b.uv[i+1]=1-2.5/512;}
  };

  Gorge.leafMaterial=function(T,image,name,roughness,live){
    const map=new T.Texture(image);
    map.colorSpace=T.SRGBColorSpace;map.anisotropy=8;map.needsUpdate=true;
    const normalMap=new T.DataTexture(image.leafNormals,image.width,image.height);
    normalMap.flipY=true;normalMap.generateMipmaps=true;normalMap.anisotropy=4;
    normalMap.minFilter=T.LinearMipmapLinearFilter;normalMap.magFilter=T.LinearFilter;normalMap.needsUpdate=true;
    const mat=new T.MeshStandardMaterial({name,map,normalMap,color:0xffffff,roughness,
      alphaTest:.27,alphaToCoverage:true,side:T.DoubleSide,vertexColors:true});
    mat.normalScale.setScalar(live?.72:.88);
    mat.onBeforeCompile=shader=>{
      // Limit direct sun glints on both sides of a leaf without flattening transmitted light.
      shader.fragmentShader=shader.fragmentShader.replace('#include <lights_fragment_end>',`
        #include <lights_fragment_end>
        vec3 leafHighlight=reflectedLight.directSpecular;
        float peak=max(leafHighlight.r,max(leafHighlight.g,leafHighlight.b));
        reflectedLight.directSpecular*=.72/(1.+6.*peak);`);
      if(live){
        shader.fragmentShader=shader.fragmentShader.replace('#include <opaque_fragment>',`
          #if NUM_DIR_LIGHTS > 0
            float backScatter=pow(max(0.,dot(-normalize(vViewPosition),directionalLights[0].direction)),2.);
            float leafBack=smoothstep(.05,.7,-dot(normal,directionalLights[0].direction));
            outgoingLight+=reflectedLight.indirectDiffuse*backScatter*leafBack*.46;
          #endif
          #include <opaque_fragment>`);
      }
    };
    return mat;
  };
})();
