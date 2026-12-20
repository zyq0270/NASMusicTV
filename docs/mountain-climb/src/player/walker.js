(() => {
  window.createTrailWalker=function(camera,canvas,world){
    const eyeHeight=1.62,walkSpeed=1.56,maxDelta=.08;
    const route=world.route;
    const floor=(x,z)=>world.walkHeight(x,z);
    function canWalk(x,z,r){
      if(!world.canWalk(x,z,r))return false;
      const {p,d}=world.route.locate(x,z);if(Math.abs(d)<p.width)return true;
      const step=.22;
      return Math.hypot(world.walkHeight(x+step,z)-world.walkHeight(x-step,z),
        world.walkHeight(x,z+step)-world.walkHeight(x,z-step))<.44*1.22;
    }
    function currentSection(){
      const {x,z}=camera.position;
      return route.locate(x,z).p.sec;
    }
    function waterfallTarget(fall,fraction){
      const p=route.sample(fall.station);
      return {...route.at(p,fall.side*Gorge.fallLip(fall,2,0)),y:p.wetY+fall.height*fraction};
    }
    function place(index,viewFall,scenic=false){
      const start=index*route.length;
      let station=start+1.65;
      const {key,sideFall}=route.segment(index);
      if(scenic&&key==='shoal')station=start+5;
      if(scenic&&key==='tarn')station=start+8;
      if(scenic&&key==='vista')station=start+14;
      if(scenic&&key==='cavern')station=start+8;
      if(scenic&&key==='cataract')station=start+3.1;
      if(scenic&&key==='cliffStairs')station=start+4.8;
      if(scenic&&key==='ropeBridge')station=start+3.7;
      if(scenic&&key==='knifeRidge')station=start+5.2;
      if(viewFall&&sideFall)station=sideFall.station-6.3;
      else if(viewFall){
        const mid=route.sample(start+route.length*.5);
        station=mid.s-mid.fallDistance-4;
      }
      const p=route.sample(station);
      camera.position.set(p.x,Gorge.deckHeight(route,station)+eyeHeight,p.z);
      if(sideFall&&world.water&&(viewFall||scenic)){
        // Keep the rising treads in the foreground of a sample jump. The
        // dedicated waterfall shortcut centres the whole cascade instead.
        const bridge=key==='ropeBridge',ahead=route.sample(station+(bridge?12:5.8));
        const q=waterfallTarget(sideFall,viewFall?.43:bridge?.41:.31);
        const turn=viewFall?1:bridge?.37:.44;
        camera.lookAt(Gorge.mix(ahead.x,q.x,turn),Gorge.mix(ahead.y+.45,q.y,viewFall?1:.68),
          Gorge.mix(ahead.z,q.z,turn));
      }else if(viewFall){
        const target=route.sample(station+4.9),q=route.at(target,target.creek);
        camera.lookAt(q.x,target.wetY,q.z);
      }else if(scenic&&key==='portal'){
        const target=route.sample(start+13);
        camera.lookAt(target.x,target.y+3.13,target.z);
      }else if(scenic&&(key==='cataract'||key==='cavern')){
        const fall=key==='cataract',target=route.sample(station+(fall?5:8));
        const q=route.at(target,target.creek*(fall?.88:.39));
        camera.lookAt(q.x,fall?target.wetY+1.42:target.y+1.36,q.z);
      }else if(scenic&&key==='vista'){
        camera.rotation.set(-.046,-p.yaw-Math.sign(p.creek)*1.21,0,'YXZ');
      }else if(scenic&&(key==='shoal'||key==='tarn')){
        const angle=key==='shoal'?.48:.97;
        camera.rotation.set(key==='shoal'?-.27:-.28,-p.yaw-Math.sign(p.creek)*angle,0,'YXZ');
      }else{
        const ahead=route.sample(station+5),dx=ahead.x-p.x,dz=ahead.z-p.z;
        camera.rotation.set(Math.atan2(ahead.y-p.y,Math.hypot(dx,dz))-.12,Math.atan2(-dx,-dz),0,'YXZ');
      }
      camera.updateMatrixWorld();
    }
    let station,offset,touring=false;
    const sightseeing=createTrailSightseeing(world,camera);
    const mouseWalk={
      start(){
        sightseeing.reset();
        const {x,z}=camera.position;
        const nearest=route.locate(x,z);
        station=nearest.p.s;
        offset=nearest.d;
      },
      resetView:sightseeing.reset,
      move(dt,follow=1,scenic=false){
        station+=walkSpeed*dt;
        if(touring)station=Math.min(station,260);
        offset*=Math.exp(-7*dt);
        const point=route.sample(station);
        const position=route.at(point,offset);
        // Track the continuous grade on steep stairs. Free movement still uses each tread.
        const deck=Gorge.deckHeight(route,station);
        const floorY=Gorge.mix(deck,point.y+.039,Math.max(point.giants,point.slot,point.cataract,point.highland));
        camera.position.set(position.x,floorY+eyeHeight,position.z);

        if(!follow)return;
        const ahead=route.sample(station+4);
        const dx=ahead.x-point.x,dz=ahead.z-point.z;
        const heading=Math.atan2(-dx,-dz);
        const incline=Math.atan2(ahead.y-point.y,Math.hypot(dx,dz));
        const {x:pitch,y:yaw}=camera.rotation;
        const lookDown=.085+.153*point.ford+.061*point.shoal+.094*point.ridge;
        const gaze=scenic?sightseeing.update(dt,station,heading,incline-lookDown):null;
        // Only the guided sample tour turns toward the creek and the valley.
        const log=touring&&point.fallen&&point.sec.slope==='level'?Math.sin(Math.PI*point.t)**2:0;
        let glance=touring?-Math.sign(point.creek)*(1.1*point.vista+.85*log+.22*point.cavern+.62*point.cataract):0;
        let tilt=incline-lookDown-.21*log-(touring?.31*point.cataract:0);
        if(touring&&point.sec.sideFall&&world.water){
          const fall=point.sec.sideFall,delta=station-fall.station;
          const weight=.82*Gorge.smooth(-9.6,-4,delta)*(1-Gorge.smooth(-1.9,2.6,delta));
          const q=waterfallTarget(fall,.43),x=q.x-position.x,z=q.z-position.z;
          const angle=Math.atan2(-x,-z)-heading;
          glance=weight*Gorge.clamp(Math.atan2(Math.sin(angle),Math.cos(angle)),-1.45,1.45);
          tilt=Gorge.mix(tilt,Math.atan2(q.y-camera.position.y,Math.hypot(x,z)),weight);
        }
        const turn=heading+glance+(gaze?.yaw||0)-yaw;
        // Follow the shortest arc while continuing forward, even from a rear view.
        const elapsed=dt*follow,blend=1-Math.exp(-1.65*elapsed);
        const yawStep=Gorge.clamp(Math.atan2(Math.sin(turn),Math.cos(turn))*blend,-1.12*elapsed,1.12*elapsed);
        const pitchStep=Gorge.clamp((tilt+(gaze?.pitch||0)-pitch)*blend,-.72*elapsed,.72*elapsed);
        camera.rotation.set(pitch+pitchStep,
          yaw+yawStep,0,'YXZ');
      }
    };
    place(0);
    const controls=TrailVendor.createFirstPersonControls({camera,canvas,mount:canvas.parentElement,canWalk,getGroundHeight:floor,
      onInteract:point=>touchWalk.interact(point),showCrosshair:false,eyeHeight,walkSpeed,runSpeed:2.95,bobAmplitude:.012,bobSpeedLimit:2,arrowTurnSpeed:1.38,maxDelta});
    const access=createTrailAccess(controls);
    const touchWalk=createTrailTouchWalk(canvas,controls,mouseWalk,access,point=>world.interact?.(point));
    function stopTour(event){
      if(!touring)return;
      // 巡航时点击操作栏（切天气、调画质）不算接管，游览继续。
      if(event?.target?.closest?.('.trail-walk-actions, #tools, #settings, #trail-follow'))return;
      touring=false;
      controls.syncFromCamera();
      document.body.classList.remove('touring');
    }
    function startTour(){
      touchWalk.stop();
      place(0);
      station=0;offset=0;touring=true;
      mouseWalk.move(0);
      controls.syncFromCamera();
      document.body.classList.add('touring');
    }
    document.addEventListener('pointerdown',stopTour,true);
    document.addEventListener('keydown',stopTour,true);
    function update(dt){
      const y=camera.position.y;
      if(touring){
        mouseWalk.move(Math.min(maxDelta,dt));
        if(station>=260)stopTour();
      }else if(!touchWalk.update(Math.min(maxDelta,dt)))controls.update(dt);
      // Ease each tread's height change while keeping horizontal motion responsive.
      const blend=1-Math.exp(-Math.min(maxDelta,dt)*7);
      camera.position.y=y+(camera.position.y-y)*blend;
    }
    function jumpToSection(index,viewFall=false,scenic=false){
      touchWalk.stop();
      stopTour();
      place(index,viewFall,scenic);
      controls.syncFromCamera();
    }
    return {controls,access,floor,update,currentSection,jumpToSection,startTour,reset(){jumpToSection(0);}};
  };
})();
