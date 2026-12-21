(() => {
  Gorge.sprayMaterial=(T,time)=>new T.ShaderMaterial({
    uniforms:{localTime:time},transparent:true,depthWrite:false,
    vertexShader:`
      uniform float localTime;
      attribute vec4 launch;
      attribute vec3 droplet;
      varying float opacity,haze;
      void main(){
        float age=fract(localTime/launch.w+droplet.x);
        haze=droplet.z;
        vec3 offset=vec3(launch.x*age,4.*launch.y*age*(1.-age),launch.z*age);
        vec4 view=modelViewMatrix*vec4(position+offset,1.);
        gl_Position=projectionMatrix*view;
        float distanceToEye=max(.65,-view.z);
        gl_PointSize=clamp(droplet.y/distanceToEye,1.,mix(4.,23.,haze));
        float life=smoothstep(0.,.11,age)*(1.-smoothstep(.50,1.,age));
        opacity=life*(1.-smoothstep(14.,36.,distanceToEye))*mix(.54,.095,haze);
      }`,
    fragmentShader:`
      varying float opacity,haze;
      void main(){
        vec2 p=gl_PointCoord-.5;
        float r=length(p*mix(vec2(2.18,1.72),vec2(1.95,2.07),haze));
        float a=opacity*(1.-smoothstep(mix(.27,0.,haze),1.,r));
        if(a<.007)discard;
        gl_FragColor=vec4(.70,.80,.77,a);
        #include <tonemapping_fragment>
        #include <colorspace_fragment>
      }`
  });

  Gorge.spray=(T,impact,material)=>{
    const positions=[],launch=[],droplets=[],r=Gorge.random(impact.length,417);
    for(const {p,dx,dz,flow,plunge=0} of impact){
      const count=Math.ceil(2+3*flow);
      for(let i=0;i<count;i++){
        const haze=(i===0||plunge&&i===1)&&flow>.59;
        const mist=haze?plunge:0;
        const side=(r()-.5)*(.38+.23*mist),down=.035+(.27+.32*mist)*r();
        const apex=(haze ? .027 : .035)+flow*(haze ? .10+.32*mist : .26)*r()**1.65;
        const lifetime=haze ? .49+.24*r() : 2*Math.sqrt(2*apex/9.81);
        positions.push(p[0]+(r()-.5)*.05,p[1],p[2]+(r()-.5)*.05);
        launch.push(dx*down-dz*side,apex,dz*down+dx*side,lifetime);
        droplets.push(r(),haze?97+53*r()+mist*58:9+11*r(),haze?1:0);
      }
    }
    const g=new T.BufferGeometry();
    g.setAttribute('position',new T.Float32BufferAttribute(positions,3));
    g.setAttribute('launch',new T.Float32BufferAttribute(launch,4));
    g.setAttribute('droplet',new T.Float32BufferAttribute(droplets,3));
    g.computeBoundingSphere();g.boundingSphere.radius+=impact.some(p=>p.plunge)?1.65:.53;
    const spray=new T.Points(g,material);
    spray.renderOrder=2;
    return spray;
  };
})();
