(() => {
  'use strict';
  // Pick one stationary point in the scenery, then fade the gaze back to the trail.
  window.createTrailSightseeing=function(world,camera){
    const {route}=world,r=Gorge.random(731,route.seed);
    const offset={yaw:0,pitch:0};
    let wait,elapsed,duration,target;
    function reset(){
      wait=3.5+r()*2.5;elapsed=0;target=null;
      offset.yaw=offset.pitch=0;
    }
    function choose(station){
      const p=route.sample(station+7+r()*2.5);
      const fall=world.active.get(p.i)?.captureBounds?.fall;
      if(world.water&&fall&&!fall.isEmpty()){
        const center=fall.getCenter(camera.position.clone());
        const range=Math.hypot(center.x-camera.position.x,center.z-camera.position.z);
        if(range<16&&range>4&&(center.z-camera.position.z)<-2)return center;
      }
      if(world.water&&p.channel>.72&&Math.abs(p.creek)>1.3){
        return {...route.at(p,p.creek),y:p.wetY+.38};
      }
      const narrow=p.slot>.4||p.overhang>.4;
      const side=p.overhang>.4?-Math.sign(p.creek||1):(r()<.5?-1:1);
      const d=side*(narrow?1.8:3.1+r()*2.7);
      const y=narrow?p.y+3.8:Math.max(p.y+1.5,world.profile.heightAt(p,d)+.8)+r()*2;
      return {...route.at(p,d),y};
    }
    function update(dt,station,heading,pitch){
      offset.yaw=offset.pitch=0;
      if(!target){
        wait-=dt;
        if(wait>0)return offset;
        target=choose(station);elapsed=0;duration=4.8+r()*1.3;
      }
      elapsed+=dt;
      const u=elapsed/duration;
      if(u>=1){target=null;wait=6.5+r()*7;return offset;}
      const weight=Gorge.smooth(0,.40,u)*(1-Gorge.smooth(.56,1,u));
      const dx=target.x-camera.position.x,dz=target.z-camera.position.z;
      const turn=Math.atan2(-dx,-dz)-heading;
      const tilt=Math.atan2(target.y-camera.position.y,Math.hypot(dx,dz))-pitch;
      offset.yaw=weight*Gorge.clamp(Math.atan2(Math.sin(turn),Math.cos(turn)),-.96,.96);
      offset.pitch=weight*Gorge.clamp(tilt,-.35,.32);
      return offset;
    }
    reset();
    return {reset,update};
  };
})();
