(() => {
  // A periodic height field gives continuous, filterable slopes without parallel wave trains.
  Gorge.rippleSlopes=function(T){
    const size=128,mask=size-1,random=Gorge.random(79,1607);
    const height=Float32Array.from({length:size*size},()=>random()-.5);
    const temp=new Float32Array(height.length);
    const at=(x,y)=>(y&mask)*size+(x&mask);
    for(let pass=0;pass<3;pass++){
      for(let y=0;y<size;y++)for(let x=0;x<size;x++){
        temp[at(x,y)]=(height[at(x-1,y)]+2*height[at(x,y)]+height[at(x+1,y)])*.25;
      }
      for(let y=0;y<size;y++)for(let x=0;x<size;x++){
        height[at(x,y)]=(temp[at(x,y-1)]+2*temp[at(x,y)]+temp[at(x,y+1)])*.25;
      }
    }
    const data=new Uint8Array(height.length*2);
    const pack=v=>Math.round(255*Gorge.clamp(.5+2.5*v));
    for(let y=0;y<size;y++)for(let x=0;x<size;x++){
      const i=2*at(x,y);
      data[i]=pack(height[at(x+1,y)]-height[at(x-1,y)]);
      data[i+1]=pack(height[at(x,y+1)]-height[at(x,y-1)]);
    }
    const texture=new T.DataTexture(data,size,size,T.RGFormat);
    texture.wrapS=texture.wrapT=T.RepeatWrapping;
    texture.magFilter=T.LinearFilter;texture.minFilter=T.LinearMipmapLinearFilter;
    texture.generateMipmaps=true;texture.needsUpdate=true;
    return texture;
  };

  // flowCoord.xy are metres across the channel and metres along the uphill route.
  Gorge.streamSurfaceFragment=`
    #include <fog_pars_fragment>
    varying vec3 P,F,flowCoord;
    varying float reachType,shelter;
    uniform sampler2D sceneColor,sceneDepth,rippleSlopes;
    uniform mat4 capturePV;
    uniform vec2 nearFar;
    uniform vec3 eye,captureEye,waterTint;
    uniform float localTime,hasCapture;

    float hash(vec2 p){
      vec3 q=fract(vec3(p.xyx)*.1031);
      q+=dot(q,q.yzx+33.33);
      return fract((q.x+q.y)*q.z);
    }
    float noise(vec2 p){
      vec2 i=floor(p),f=fract(p);
      f=f*f*(3.-2.*f);
      return mix(mix(hash(i),hash(i+vec2(1,0)),f.x),
                 mix(hash(i+vec2(0,1)),hash(i+1.),f.x),f.y);
    }
    vec2 ripple(vec2 uv){
      return texture2D(rippleSlopes,uv).rg*2.-1.;
    }
    vec3 waterNormal(vec2 p,float time){
      vec2 dx=dFdx(p),dy=dFdy(p);
      vec3 px=dFdx(P),py=dFdy(P);
      vec3 base=normalize(cross(px,py));
      if(base.y<0.)base=-base;
      // Advect three differently oriented scales downhill. Bend the short ripples
      // with the broad current, with extra turbulence around each waterfall's toe.
      float eddy=noise(p*vec2(.72,.43)+vec2(0.,time*.13))-.5;
      float churn=F.y*(1.-smoothstep(.1,2.5,abs(flowCoord.z)));
      vec2 q=p+vec2(.34,.23)*eddy;
      mat2 turn=mat2(.8,.6,-.6,.8);
      vec2 swell=ripple((q+vec2(.027,.42)*time)*vec2(.063,.102));
      vec2 mid=ripple(turn*((q+vec2(-.038,.57)*time)*vec2(.13,.19))+.021*swell)*turn;
      vec2 fine=turn*ripple(((p+vec2(.06,.74)*time)*.31)*turn+.028*mid);
      vec2 slope=swell*vec2(.070,.139)+mid*vec2(.081,.105)+fine*(.047+.055*churn);
      slope*=.87+.43*eddy+.23*churn;
      slope*=1.-.72*max(0.,reachType)-.23*max(0.,-reachType);
      // Convert the channel-space gradient to the tangent plane of this reach.
      vec3 tx=cross(py,base),ty=cross(base,px);
      float det=dot(px,tx);
      if(abs(det)<1.e-11)return base;
      return normalize(base-(tx*dot(slope,dx)+ty*dot(slope,dy))/det);
    }
    float viewDepth(vec2 uv){
      float z=texture2D(sceneDepth,uv).r;
      return nearFar.x*nearFar.y/(nearFar.y-z*(nearFar.y-nearFar.x));
    }
    bool projectCapture(vec3 position,out vec2 uv,out float z){
      vec4 q=capturePV*vec4(position,1.);
      z=q.w;
      if(z<=nearFar.x || z>=nearFar.y)return false;
      uv=q.xy/z*.5+.5;
      return all(greaterThan(uv,vec2(.003)))&&all(lessThan(uv,vec2(.997)));
    }
    vec3 submergedBed(vec3 N,vec3 V,vec2 uv,float surfaceZ,vec3 fallback,inout float depth){
      float bottomZ=viewDepth(uv);
      if(bottomZ<surfaceZ-.012 || bottomZ>nearFar.y*.998)return fallback;
      // Reconstruct depths from the camera that produced the cached depth map.
      vec3 toCapture=captureEye-P;
      float viewCos=surfaceZ/max(.01,length(toCapture));
      depth=clamp((bottomZ-surfaceZ)*max(.025,normalize(toCapture).y)/max(.1,viewCos),0.,depth);
      vec3 under=texture2D(sceneColor,uv).rgb;
      vec3 ray=refract(-V,N,1./1.333);
      vec3 target=P+ray*min(3.,depth/max(.15,-ray.y));
      vec2 q;float z;
      if(projectCapture(target,q,z)){
        float sampleZ=viewDepth(q);
        vec3 hit=captureEye+(target-captureEye)*(sampleZ/z);
        float submersion=P.y-hit.y;
        if(sampleZ<nearFar.y*.998 && submersion>0. && submersion<depth+.42){
          // Dark boulders breaking the surface must stay in front of the refracted bed.
          float weight=smoothstep(0.,.065,submersion);
          under=mix(under,texture2D(sceneColor,q).rgb,weight);
        }
      }
      return under;
    }
    vec3 reflectedBanks(vec3 ray,vec3 fallback){
      float stepLength=.22;
      float previous=.05;
      for(int j=0;j<18;j++){
        vec3 point=P+ray*stepLength+vec3(0.,.025,0.);
        vec2 q;float z;
        if(!projectCapture(point,q,z))break;
        float gap=z-viewDepth(q);
        if(gap>=0.){
          if(gap>.14+.14*stepLength)break;
          float lo=previous,hi=stepLength;
          for(int k=0;k<3;k++){
            float mid=(lo+hi)*.5;
            vec2 sampleUV;float sampleZ;
            if(!projectCapture(P+ray*mid+vec3(0.,.025,0.),sampleUV,sampleZ))break;
            if(sampleZ>=viewDepth(sampleUV)){q=sampleUV;hi=mid;}
            else lo=mid;
          }
          float border=min(min(q.x,q.y),min(1.-q.x,1.-q.y));
          return mix(fallback,texture2D(sceneColor,q).rgb,smoothstep(.012,.12,border));
        }
        previous=stepLength;
        stepLength=stepLength*1.24+.085;
      }
      return fallback;
    }
    ${Gorge.cascadeFoam}
    void main(){
      vec2 p=flowCoord.xy;
      vec3 N=waterNormal(p,localTime),V=normalize(eye-P),R=reflect(-V,N);
      vec3 sky=mix(vec3(.040,.071,.050),vec3(.42,.55,.59),smoothstep(.13,.83,R.y));
      float edge=clamp(dot(N,V),0.,1.);
      float fres=.0204+.90*pow(1.-edge,5.);
      float depth=max(0.,F.x);
      float stone=noise(P.xz*3.)*.72+noise(P.xz*15.8)*.28;
      vec3 bed=mix(vec3(.067,.080,.058),vec3(.28,.25,.17),smoothstep(.22,.79,stone));
      vec2 uv;float surfaceZ;
      float detail=1.-smoothstep(24.,${Gorge.waterSampleRange}.0,length(eye-P));
      if(hasCapture>.5&&detail>0.&&projectCapture(P,uv,surfaceZ)){
        float capturedDepth=depth;
        vec3 capturedBed=submergedBed(N,V,uv,surfaceZ,bed,capturedDepth);
        bed=mix(bed,capturedBed,detail);
        depth=mix(depth,capturedDepth,detail);
        if(fres>.04)sky=mix(sky,reflectedBanks(R,sky),detail*smoothstep(.04,.11,fres));
      }
      // Optical path through the water column, including oblique viewing angles.
      float path=depth/max(.36,sqrt(1.-.5625*(1.-edge*edge)));
      vec3 transmission=exp(-vec3(1.19,.48,.46)*path);
      float deepPool=max(0.,reachType)*smoothstep(.32,2.55,depth);
      vec3 scatter=mix(vec3(.033,.118,.105),vec3(.009,.050,.047),deepPool);
      vec3 water=bed*transmission+scatter*(1.-transmission);
      water+=max(0.,-reachType)*vec3(.006,.026,.023)*smoothstep(.02,.24,depth);
      vec3 col=mix(water,sky,fres);
      vec3 sun=normalize(vec3(.54,.95,-.30));
      float sparkle=pow(max(0.,dot(N,normalize(V+sun))),310.);
      col+=vec3(.93,.85,.67)*sparkle*(.15+.22*fres);
      float foam=cascadeFoam(flowCoord,F.y,localTime);
      float shoal=smoothstep(.008,.050,depth)*(1.-smoothstep(.055,.16,depth));
      float rim=noise(vec2(p.x*6.5,p.y*3.+localTime*1.4));
      foam+=.19*(1.-.78*abs(reachType))*shoal*smoothstep(.63,.84,rim)*smoothstep(.44,.78,noise(p*.85));
      col=mix(col,vec3(.65,.75,.72),clamp(foam,0.,.92));
      col*=mix(vec3(1.),vec3(.31,.45,.48),shelter);
      gl_FragColor=vec4(col*waterTint,1.);
      #include <tonemapping_fragment>
      #include <colorspace_fragment>
      #include <fog_fragment>
    }`;
})();
