(() => {
  'use strict';
  const N=TrailNature;
  N.create=function({T,scene,world,camera,prefs,access,capture}){
    const {values:settings,status}=N.settings(),wind=N.wind();
    const root=new T.Group(),batches=[],areas=new Map(),local=[];
    root.name='山林自然特效';root.visible=false;
    scene.add(root);
    const ctx={
      T,world,camera,settings,sun:Gorge.sunDirection(T),
      right:new T.Vector3(),up:new T.Vector3(),
      visibility(point,range){
        const d=point.distanceTo(camera.position);
        return Gorge.smooth(.32,1.3,d)*(1-Gorge.smooth(range*.6,range,d));
      },
      batch(...args){
        const b=N.batch(T,root,...args);
        batches.push(b);
        return b;
      }
    };
    const weather=N.weather(ctx,scene,access,capture);
    ctx.weather=weather.values;
    const drizzle=N.drizzle(ctx,root);
    // 音频已删（§8.2）；下面调用点用可选链顶住，不是音频实现
    ctx.audio=N.sound?N.sound(ctx,status):null;
    const leaves=N.leaves(ctx),showers=N.showers(ctx),valley=N.valley(ctx),wildlife=N.wildlife(ctx);
    const book=null,letters=null,drift=null,guide=null,moments=null;
    const spectrum=N.spectrum?N.spectrum(ctx):null;
    const ONE={rain:1,rainSpeed:1,ring:1,wind:1};
    const {route}=world;
    let syncedRevision=-1;
    function sync(){
      for(const [i,area] of areas)if(world.active.get(i)!==area.chunk)areas.delete(i);
      for(const [i,chunk] of world.active){
        if(areas.has(i))continue;
        const area={chunk,sec:route.segment(i),drops:[],creek:[],lanes:[]};
        areas.set(i,area);
        chunk.group.traverse(wind.attach);
        leaves.populate(area,Gorge.random(i,route.seed^25593));
        wildlife.populate(area,Gorge.random(i,route.seed^38493));
        valley.populate(area,Gorge.random(i,route.seed^92837));
      }
      syncedRevision=world.revision;
    }
    sync();
    function prepare(t){
      // Water refraction and the distant shadow pass reuse the main scene.
      // Keep the translucent cards out of those buffers, including cached ones.
      root.visible=false;
      // A bookmark or debug teleport may stream outside the render loop.
      if(syncedRevision!==world.revision)sync();
      camera.updateMatrixWorld();
      weather.update(t);
      const g=spectrum?spectrum.gains():ONE;
      ctx.gains=g;
      wind.update(t,settings.wind*ctx.weather.wind*g.wind);
      ctx.right.set(1,0,0).applyQuaternion(camera.quaternion);
      ctx.up.set(0,1,0).applyQuaternion(camera.quaternion);
      letters?.update(t);
      moments?.update(t);
      guide?.update(t,letters?.near(),moments?.near());
      local.length=0;
      let pending,nearest=Infinity;
      for(const area of areas.values()){
        const gap=Math.abs((area.sec.i+.5)*route.length-world.station)-route.length*.5;
        if(gap>48)continue;
        local.push(area);
        if(!area.ready&&gap<nearest){nearest=gap;pending=area;}
      }
      // Stagger one-off rock and bank queries, even after a long debug jump.
      if(pending){
        N.rainSites(ctx,pending,Gorge.random(pending.sec.i,route.seed^21831));
        pending.ready=true;
      }
      ctx.audio?.update(local,t);
    }
    function draw(t){
      const quality=TrailQuality.profiles[prefs.quality].particles;
      drift?.draw(t);
      drizzle.draw(t,quality);
      for(const area of local){
        valley.draw(area,t,quality);
        if(Math.abs((area.sec.i+.5)*route.length-world.station)>route.length*.5+25)continue;
        leaves.draw(area,t,quality);
        showers(area,t,quality);
        wildlife.draw(area,t,quality);
      }
      for(const b of batches)b.flush();
      root.visible=true;
    }
    function dispose(){
      letters?.dispose();moments?.dispose();book?.dispose();
      ctx.audio?.dispose();
      scene.remove(root);
      valley.dispose();
      drizzle.dispose();
      for(const {mesh} of batches){mesh.geometry.dispose();mesh.material.dispose();}
      areas.clear();local.length=0;
    }
    window.addEventListener('pagehide',event=>{if(!event.persisted)dispose();});
    return {prepare,draw,spectrum,weather};
  };
})();
