(() => {
  // Both shaders and the capture frustum use the same outer sampling radius.
  Gorge.waterSampleRange=49;
  Gorge.curtainMaterial=(T,u)=>new T.ShaderMaterial({
    side:T.DoubleSide,forceSinglePass:true,transparent:true,depthWrite:false,fog:true,
    uniforms:{
      ...T.UniformsUtils.clone(T.UniformsLib.fog),
      localTime:u.localTime,waterTint:u.waterTint,
      sceneColor:u.sceneColor,sceneDepth:u.sceneDepth,capturePV:u.capturePV,hasCapture:u.hasCapture
    },
    vertexShader:`
      #include <fog_pars_vertex>
      uniform float localTime;
      attribute vec3 color;
      attribute vec4 fallFrame;
      varying vec2 st;
      varying vec3 pos,flow,sheetNormal;
      varying float travel,turbulence,whitewater;
      void main(){
        st=uv; flow=color; travel=uv.y*fallFrame.z-localTime+fallFrame.w;
        float drop=4.905*fallFrame.z*fallFrame.z;
        turbulence=smoothstep(1.25,1.8,drop);
        whitewater=smoothstep(1.78,2.42,drop);
        float fold=sin(8.7*flow.x+travel*9.+1.8*sin(flow.x*3.1-travel*4.));
        vec3 offset=vec3(fallFrame.x,0.,fallFrame.y)*(.016+.019*(1.-flow.b))*fold*sin(3.14159*uv.y);
        pos=(modelMatrix*vec4(position+offset,1.)).xyz;
        sheetNormal=mat3(modelMatrix)*normal;
        vec4 mvPosition=viewMatrix*vec4(pos,1.);
        gl_Position=projectionMatrix*mvPosition;
        #include <fog_vertex>
      }`,
    fragmentShader:`
      #include <fog_pars_fragment>
      uniform sampler2D sceneColor,sceneDepth;
      uniform mat4 capturePV;
      uniform float hasCapture;
      uniform vec3 waterTint;
      varying vec2 st;
      varying vec3 pos,flow,sheetNormal;
      varying float travel,turbulence,whitewater;
      float h(vec2 p){return fract(sin(dot(p,vec2(43.13,271.39)))*4387.13);}
      float n(vec2 p){vec2 i=floor(p),f=fract(p);f=f*f*(3.-2.*f);
        return mix(mix(h(i),h(i+vec2(1,0)),f.x),mix(h(i+vec2(0,1)),h(i+1.),f.x),f.y);}
      void main(){
        float cable=n(vec2(flow.x*5.,travel*2.4));
        float footprint=fwidth(flow.x);
        float ridge=mix(n(vec2(flow.x*18.+.94*cable,travel*4.1)),.5,smoothstep(.55,1.6,18.*footprint));
        float fine=mix(n(vec2(flow.x*57.+2.0*cable,travel*9.8)),.5,smoothstep(.55,1.6,57.*footprint));
        float edgeDistance=min(st.x,1.-st.x);
        float aa=max(.003,fwidth(st.x));
        float edge=smoothstep(0.,aa*1.5+.009*st.y,edgeDistance);
        // Thin margins tear into moving fingers as the sheet accelerates.
        float thickness=(.20+.90*flow.b)/sqrt(1.+3.9*st.y*st.y);
        float holes=smoothstep(.30,.49,ridge+.28*fine+.50*thickness+.30*(1.-st.y));
        float alpha=edge*holes*flow.g;
        if(alpha<.025)discard;
        // Interpolate the curved sheet before applying the moving surface detail.
        vec3 N=normalize(sheetNormal);
        vec3 V=normalize(cameraPosition-pos);
        N=faceforward(N,-V,N);
        vec3 swirl=vec3(ridge-.5,(fine-.5)*.42,cable-.5);
        N=normalize(N+.20*(swirl-N*dot(N,swirl)));
        float facing=clamp(dot(N,V),0.,1.);
        float fresnel=.022+.83*pow(1.-facing,5.);
        vec3 reflected=mix(vec3(.058,.103,.080),vec3(.48,.62,.61),
                           smoothstep(.08,.90,reflect(-V,N).y));
        vec3 transmitted=vec3(.075,.145,.116);
        float detail=hasCapture*(1.-smoothstep(30.,${Gorge.waterSampleRange}.0,length(cameraPosition-pos)));
        if(detail>0.){
          vec4 p=capturePV*vec4(pos,1.);
          vec2 uv=p.xy/p.w*.5+.5;
          vec3 viewN=mat3(viewMatrix)*N;
          vec2 bend=(viewN.xy+vec2(ridge-.5,fine-.5)*.39)*(.012+.021*thickness)/max(1.,.55*p.w);
          vec2 sampleUV=clamp(uv+bend,.002,.998);
          if(texture2D(sceneDepth,sampleUV).r < p.z/p.w*.5+.5-.001)sampleUV=uv;
          transmitted=mix(transmitted,texture2D(sceneColor,sampleUV).rgb*mix(vec3(1.),vec3(.81,.96,.91),thickness),detail);
        }
        vec3 c=mix(transmitted,reflected,fresnel);
        float shear=smoothstep(.25,.94,st.y)*(1.-.48*flow.b);
        float aeration=smoothstep(.57,.92,.56*ridge+.44*fine)*shear;
        float froth=smoothstep(.34,.83,.44*cable+.36*ridge+.2*fine);
        aeration+=turbulence*(.14+.66*froth)*smoothstep(.07,.9,st.y)*(.48+.52*flow.b);
        // High falls carry entrained air over the next lip, including the
        // short horizontal part before each sheet begins to accelerate.
        aeration+=whitewater*(.27+.51*flow.b)*(.34+.48*ridge+.56*froth);
        c=mix(c,transmitted,.46*turbulence);
        float sparkle=smoothstep(.94,.994,dot(reflect(-V,N),normalize(vec3(-.48,.78,-.38))));
        c=mix(c,vec3(.67,.78,.74),min(.94,.74*aeration))+vec3(.23)*sparkle*(1.-.61*turbulence);
        alpha*=mix(.36,.81,detail)+.10*flow.b+.08*aeration;
        gl_FragColor=vec4(c*waterTint,min(.99,alpha));
        #include <tonemapping_fragment>
        #include <colorspace_fragment>
        #include <fog_fragment>
      }`
  });

  // q.z is signed metres upstream of the local contact line. Advect broken foam patches
  // downhill while ripples expand out of the narrower impact belt.
  Gorge.cascadeFoam=`
    float cascadeFoam(vec3 q,float lane,float t){
      if(q.z>.26||q.z< -3.8||lane<.012)return 0.;
      float drift=noise(vec2(q.x*2.1,q.y*1.1+t*.70));
      float distanceDown=max(0.,-q.z);
      vec2 eddy=vec2(q.x+.15*(drift-.5),q.y+t*.83);
      float breakup=noise(eddy*vec2(3.8,2.7)+2.4*drift);
      float bubbles=noise(eddy*vec2(15.,9.)+2.1*breakup);
      float impact=exp(-abs(q.z+.07)*6.2)*(.38+.42*breakup+.20*bubbles);
      float residual=exp(-distanceDown*(1.22+drift))*
        smoothstep(.39,.76,breakup+.12*bubbles)*smoothstep(.14,.76,distanceDown);
      float pockets=1.-smoothstep(.048,.10+min(.10,fwidth(bubbles)),abs(bubbles-.50));
      return lane*(1.-smoothstep(.06,.26,q.z))*(.76*impact+residual*(.16+.49*pockets));
    }`;
})();
