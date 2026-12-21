(() => {
  'use strict';
  const names={after:'雨后',clear:'晴天',fog:'山雾',rain:'细雨'};
  const presets={
    after:{sun:1,sky:1,haze:1,mist:1,wind:1,rain:0,drip:1,cloud:0,wet:1,tint:0x94aba3,light:0xffefd7},
    clear:{sun:1.52,sky:1.12,haze:.48,mist:.055,wind:.68,rain:0,drip:0,cloud:-1,wet:.075,tint:0xb7d4de,light:0xffe1ad},
    fog:{sun:.37,sky:1.09,haze:2.18,mist:2.2,wind:.48,rain:0,drip:.64,cloud:.83,wet:.92,tint:0xb1c2ba,light:0xe8f2fa},
    rain:{sun:.32,sky:.88,haze:1.48,mist:1.37,wind:1.3,rain:1,drip:1.21,cloud:1,wet:1,tint:0x899f9e,light:0xd8e6ed}
  };
  TrailNature.weather=function(ctx,scene,access,capture){
    const {T,world}=ctx;
    const sun=scene.children.find(o=>o.isDirectionalLight&&o.castShadow);
    const sky=scene.children.find(o=>o.isHemisphereLight);
    const clouds=scene.children.find(o=>o.material?.uniforms?.trailCloud)?.material.uniforms.trailCloud;
    const sunPower=sun.intensity,skyPower=sky.intensity,fog=scene.fog;
    const density=fog.density,baseFog=fog.color.clone(),baseLight=sun.color.clone();
    const fromFog=baseFog.clone(),toFog=baseFog.clone(),fromLight=baseLight.clone(),toLight=baseLight.clone();
    const baseSky=sky.color.clone(),baseGround=sky.groundColor.clone();
    const clearSky=new T.Color(0xfff3d9),clearGround=new T.Color(0xc1ab7d);
    const values={...presets.after,exposure:1};
    const fields=['sun','sky','haze','mist','wind','rain','drip','cloud','wet'];
    const duration=4.5;
    let start,goal='after',elapsed=duration,last=0,refresh=0;
    function set(key){
      if(!Object.prototype.hasOwnProperty.call(presets,key)||key===goal)return;
      goal=key;start={...values};elapsed=0;
      fromFog.copy(fog.color);fromLight.copy(sun.color);
      if(key==='after'){toFog.copy(baseFog);toLight.copy(baseLight);}
      else{toFog.setHex(presets[key].tint);toLight.setHex(presets[key].light);}
    }
    function label(){return names[goal];}
    TrailNature.weatherMenu(access,names,set);
    function update(time){
      const dt=Math.max(0,Math.min(.1,time-last));last=time;
      if(elapsed<duration){
        elapsed=Math.min(duration,elapsed+dt);
        const f=Gorge.smooth(0,duration,elapsed);
        for(const k of fields)values[k]=Gorge.mix(start[k],presets[goal][k],f);
        sun.intensity=sunPower*values.sun;sky.intensity=skyPower*values.sky;
        sun.color.lerpColors(fromLight,toLight,f);
        const sunny=Math.max(0,-values.cloud);
        sky.color.lerpColors(baseSky,clearSky,sunny);
        sky.groundColor.lerpColors(baseGround,clearGround,sunny);
        Gorge.surfaceWeather.wetness.value=values.wet;
        Gorge.surfaceWeather.puddles=Gorge.smooth(.12,.96,values.wet);
        fog.color.lerpColors(fromFog,toFog,f);
        fog.density=density*values.haze;
        if(clouds)clouds.value=values.cloud;
        // A stationary camera caches the stream's refraction. Refresh sparingly
        // during a fade, including its final frame, without touching shadow maps.
        if(time>=refresh||elapsed===duration){capture?.invalidate();refresh=time+.25;}
      }
      if(values.rain>.001){
        const p=world.route.sample(world.station);
        const shelter=Math.max(p.overhang||0,(p.slot||0)*.63,(p.grove||0)*.36,p.highland*(.42-.26*p.chasm));
        values.exposure=1-Gorge.smooth(.1,.9,shelter);
      }else values.exposure=1;
    }
    return {values,update,set,label};
  };
})();
