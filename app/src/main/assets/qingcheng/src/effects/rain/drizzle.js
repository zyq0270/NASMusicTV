(() => {
  'use strict';
  // Wrap a small volume around the eye in world space. Only the volume edges
  // move with the camera, so a turn never drags the rain along with the view.
  TrailNature.drizzle=function(ctx,root){
    const {T,settings,weather}=ctx;
    const geometry=new T.InstancedBufferGeometry();
    geometry.setAttribute('position',new T.Float32BufferAttribute([-1,-1,0,1,-1,0,1,1,0,-1,1,0],3));
    geometry.setIndex([0,1,2,0,2,3]);
    const r=Gorge.random(93,ctx.world.route.seed),count=1650;
    geometry.setAttribute('dropSeed',new T.InstancedBufferAttribute(Float32Array.from({length:count*4},r),4));
    const clock={value:0},strength={value:0};
    const material=new T.ShaderMaterial({
      transparent:true,depthWrite:false,side:T.DoubleSide,forceSinglePass:true,
      uniforms:{clock,strength},
      vertexShader:`
        attribute vec4 dropSeed;
        uniform float clock,strength;
        varying vec2 local;
        varying float opacity;
        void main(){
          vec3 volume=vec3(18.,11.,18.);
          vec3 velocity=vec3(.64,-5.4-2.7*dropSeed.w,-.29);
          vec3 relative=mod(dropSeed.xyz*volume+velocity*clock-cameraPosition+volume*.5,volume)-volume*.5;
          float d=length(relative);
          float fade=smoothstep(.65,2.,d)*(1.-smoothstep(5.,9.,d))*(1.-smoothstep(4.,5.5,abs(relative.y)));
          vec4 eye=viewMatrix*vec4(relative+cameraPosition+velocity*position.y*.010,1.);
          eye.x+=position.x*(.0023+.00086*d);
          gl_Position=projectionMatrix*eye;
          local=position.xy;
          opacity=fade*strength*(.21+.23*dropSeed.w);
        }`,
      fragmentShader:`
        varying vec2 local;
        varying float opacity;
        void main(){
          float soft=(1.-smoothstep(.02,1.,abs(local.x)))*(1.-local.y*local.y);
          gl_FragColor=vec4(.36,.45,.44,opacity*soft);
          #include <tonemapping_fragment>
          #include <colorspace_fragment>
        }`
    });
    const mesh=new T.Mesh(geometry,material);
    mesh.name='林间细雨';mesh.frustumCulled=false;mesh.renderOrder=6;mesh.visible=false;
    root.add(mesh);
    // ⚠️ 雨速必须累计相位：⛔ 不能写 `clock.value=time*gain` —— time 是只增不减的绝对时间，
    //    乘时变增益后瞬时速度变成 gain+t·dg/dt，会话越久相位跳得越猛（music 一动雨丝就乱抖）。
    let phase=0,last=null;
    return {
      draw(time,quality){
        const dt=last==null?0:Math.max(0,Math.min(.1,time-last));
        last=time;
        phase+=dt*(ctx.gains?.rainSpeed??1);
        strength.value=weather.rain*weather.exposure*settings.rainfall*(ctx.gains?.rain??1);
        mesh.visible=strength.value>.003;
        if(!mesh.visible)return;
        clock.value=phase;
        geometry.instanceCount=Math.round(count*quality);
      },
      dispose(){geometry.dispose();material.dispose();}
    };
  };
})();
