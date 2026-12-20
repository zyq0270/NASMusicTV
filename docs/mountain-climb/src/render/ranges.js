(() => {
  // Four periodic skyline profiles packed into a single strip. Their angular position
  // stays fixed when the walker turns around or the terrain window advances.
  Gorge.mountRanges=(T,mat,seed)=>{
    const size=4096,pixels=new Uint8Array(size*4);
    for(let layer=0;layer<4;layer++)for(let i=0;i<size;i++){
      let h=.5;
      for(let k=0;k<10;k++){
        const n=(6+layer)*2**k,x=i*n/size,j=Math.floor(x);
        const sample=a=>Gorge.hash(a%n,k,seed+layer*7451);
        const v=Gorge.mix(sample(j),sample(j+1),Gorge.smooth(0,1,x-j));
        h+=(v-.5)*.70*.56**k;
      }
      pixels[4*i+layer]=255*Gorge.clamp(h);
    }
    const tex=new T.DataTexture(pixels,size,1,T.RGBAFormat);
    tex.wrapS=T.RepeatWrapping;tex.magFilter=tex.minFilter=T.LinearFilter;tex.needsUpdate=true;
    mat.uniforms.ranges={value:tex};
    const data=new Uint8Array(256*256);
    // An eighth-turn is the slowest horizontal frequency used by the mist.
    for(let i=0;i<data.length;i++)data[i]=Gorge.hash(i%32,i>>8,seed)*255;
    const grain=new T.DataTexture(data,256,256,T.RedFormat);
    grain.wrapS=grain.wrapT=T.RepeatWrapping;
    grain.generateMipmaps=true;grain.minFilter=T.LinearMipmapLinearFilter;grain.magFilter=T.LinearFilter;
    grain.needsUpdate=true;
    mat.uniforms.valleyGrain={value:grain};
    mat.uniforms.vista={value:0};
    mat.addEventListener('dispose',()=>{tex.dispose();grain.dispose();});
    return mat.uniforms.vista;
  };
  Gorge.rangesFragment=`
      uniform float vista;
      uniform sampler2D ranges,valleyGrain;
      float mistField(vec2 uv){
        return texture2D(valleyGrain,uv).r*.52+texture2D(valleyGrain,uv*2.).r*.28
          +texture2D(valleyGrain,uv*5.).r*.14+texture2D(valleyGrain,uv*11.).r*.06;
      }
      vec3 valley(float u,float y,vec3 sky){
        vec4 h=texture2D(ranges,vec2(u,.5))*vec4(.37,.38,.43,.43)+vec4(.072,-.071,-.217,-.37);
        float width=max(.0014,fwidth(y)*.85);
        float cloud=mistField(vec2(u*.125,y*.14));
        float wisps=mistField(vec2(u*.25,.32*y+.048*cloud));
        vec3 view=mix(horizonTint*(1.03+.37*cloud),sky,smoothstep(.17,.67,y));
        vec3 air=horizonTint*vec3(.96,1.,1.03);
        for(int i=0;i<4;i++){
          float k=float(i),elevation=y+.135*k;
          vec2 slope=vec2(u+(i%2==0?.084:-.06)*y,.13*y)+vec2(k*.33,k*.18);
          float folds=mistField(slope*.5+vec2(.008*wisps,.0));
          float trees=texture2D(valleyGrain,vec2(u*4.,.62*y)+vec2(.12*k,.1*folds)).r;
          float light=.48+.93*folds+.28*(trees-.5);
          vec3 forest=mix(vec3(.079,.143,.145),vec3(.023,.075,.05),k/3.)*light;
          float drift=.17*(cloud-.5)+.065*(wisps-.5)+.052*sin(18.85*u+k*3.);
          float fog=1.-smoothstep(.025,.271,elevation+drift+.075*(folds-.5));
          float mist=mix(.57-.135*k,.97-.052*k,fog);
          vec3 hill=mix(forest,air,clamp(mist+.14*(wisps-.5),.0,.98));
          float line=h[i]+(.005+.003*k)*(trees-.5);
          view=mix(view,hill,1.-smoothstep(line-width,line+width,y));
        }
        return view;
      }`;
})();
