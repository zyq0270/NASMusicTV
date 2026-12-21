(() => {
  Gorge.sky=(T,scene,seed)=>{
    const mat=new T.ShaderMaterial({side:T.BackSide,depthWrite:false,uniforms:{
      seed:{value:seed%97},horizonTint:{value:scene.fog.color},trailCloud:{value:0}
    },
      vertexShader:`varying vec3 dir;void main(){dir=position;vec4 p=projectionMatrix*vec4(mat3(viewMatrix)*position,1.);gl_Position=p.xyww;}`,
      fragmentShader:`varying vec3 dir;uniform float seed,trailCloud;uniform vec3 horizonTint;
        ${Gorge.rangesFragment}
        void main(){vec3 d=normalize(dir);float a=atan(d.x,d.z);
        float ridge=.16+.063*sin(a*5.+seed)+.076*sin(a*3.)+.020*cos(a*14.);
        float veil=smoothstep(ridge-.015,ridge+.004,d.y);
        vec3 sky=mix(vec3(.68,.75,.72),vec3(.30,.49,.65),smoothstep(.05,1.,d.y));
        sky=mix(sky,horizonTint*1.18+vec3(.07),max(0.,trailCloud));
        vec3 blue=mix(vec3(.63,.80,.90),vec3(.095,.36,.72),smoothstep(.10,.92,d.y));
        sky=mix(sky,blue,max(0.,-trailCloud));
        vec3 hill=mix(vec3(.090,.153,.122),vec3(.265,.348,.289),max(0.,d.y)*2.);
        hill=mix(hill,horizonTint,.81*max(0.,trailCloud));
        float horizon=smoothstep(.12,.38,d.y);
        gl_FragColor=vec4(mix(horizonTint,mix(hill,sky,veil),horizon),1.);
        if(vista>0.)gl_FragColor.rgb=mix(gl_FragColor.rgb,valley(a*.159154943+.5,d.y,sky),vista);
        #include <tonemapping_fragment>
        #include <colorspace_fragment>
        }`});
    const mesh=new T.Mesh(new T.SphereGeometry(1,32,16),mat);mesh.name='林间远山天幕';mesh.userData.omit=true;mesh.renderOrder=-1000;mesh.frustumCulled=false;scene.add(mesh);
    return Gorge.mountRanges(T,mat,seed);
  };
})();
