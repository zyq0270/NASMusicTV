(() => {
  'use strict';
  const stops={
    bambooWalk:['wind',5],ropeBridge:['bridge',10],slot:['sky',1.6],tarn:['pool',5],portal:['gate',0]
  };
  TrailNature.trailGuide=function(ctx,book,drift){
    const {T,camera,world}=ctx,{route}=world;
    // These cards share the depth buffer with the trail. A rock or rail can hide a glint.
    const stars=ctx.batch('拾景微光',5,`
      vec4 pixel(){
        vec2 p=abs(2.*st-1.);
        float d=length(p);
        float halo=.29*exp(-4.5*d)+.31*exp(-10.*d);
        float rays=pow(max(0.,1.-sqrt(p.x)-sqrt(p.y)),2.);
        float core=1.-smoothstep(.036,.12,d);
        float alpha=halo+core+2.5*rays;
        return vec4(mix(paint.rgb,vec3(1.,.98,.8),min(1.,rays*3.+core)),min(1.,alpha)*paint.a);
      }`);
    const spot=new T.Vector3(),projected=new T.Vector3(),stream=new T.Vector3(),before=camera.position.clone();
    const candidate=new T.Vector3(),waterEye=new T.Vector3();
    const a=new T.Vector3(),b=new T.Vector3(),c=new T.Vector3();
    const reduced=window.matchMedia('(prefers-reduced-motion: reduce)');
    let last=0,waiting=0,stopIndex=null,streamSite=null,checkAt=0,showing='',strength=0;
    function onScreen(v){
      projected.copy(v).project(camera);
      return projected.z>0&&projected.z<1&&Math.abs(projected.x)<.92&&Math.abs(projected.y)<.83;
    }
    function waterSpot(t,p){
      if(!world.water||!book.pending('leaf')||p.channel<.75)return false;
      if(streamSite!==null&&stream.distanceToSquared(camera.position)<104&&onScreen(stream)&&
          Math.abs(projected.x)<.68&&projected.y>-.48&&projected.y<.64){
        if(t<checkAt||waterEye.distanceToSquared(camera.position)<1)return true;
        waterEye.copy(camera.position);checkAt=t+.65;
        if(drift.waterHit(projected))return true;
      }
      streamSite=null;
      if(t<checkAt)return false;
      checkAt=t+.48;
      // Use fixed places on the stream rather than dragging the light with the camera.
      const options=[];
      for(const offset of [4,6,2,8,0,-2,-4,-6]){
        const q=route.sample(Math.round(p.s/2)*2+offset);
        if(q.channel<.86||!world.active.get(q.i)?.surface||q.bridge||q.chasm>.01||q.ford>.3)continue;
        const d=q.creek-Math.sign(q.creek)*q.waterWidth*.23;
        if(world.profile.heightAt(q,d)>q.wetY-.065)continue;
        const pt=route.at(q,d);
        candidate.set(pt.x,q.wetY+.055,pt.z);
        if(candidate.distanceToSquared(camera.position)>104||!onScreen(candidate))continue;
        const score=projected.x**2+projected.y**2;
        if(Math.abs(projected.x)<.68&&projected.y>-.48&&projected.y<.64)
          options.push({score,site:q.i,point:candidate.clone()});
      }
      // Only probe when choosing a new spot. Use the actual tap test to avoid
      // marking exposed rocks, rails, or a section hidden by the near bank.
      for(const option of options.sort((a,b)=>a.score-b.score).slice(0,2)){
        if(!drift.waterHit(projected.copy(option.point).project(camera)))continue;
        stream.copy(option.point);streamSite=option.site;waterEye.copy(camera.position);return true;
      }
      return false;
    }
    function locateStop(p,key){
      const s=(p.i+.5)*route.length,q=route.sample(s);
      const side=p.sec.left;
      const d=key==='pool'?q.creek-side*q.waterWidth*.28:key==='wind'?-side*1.1:key==='bridge'?side*.68:0;
      const point=route.at(q,d);
      const y=key==='pool'?q.wetY+.22:q.y+(key==='sky'?4.25:key==='bridge'?1.22:1.48);
      spot.set(point.x,y,point.z);
    }
    function glint(t,scale,alpha){
      const phase=reduced.matches?.76:.5+.5*Math.sin(t*2.9);
      const distance=spot.distanceTo(camera.position);
      const size=Gorge.clamp(22/TrailScreen.height,.027,.057)*distance;
      const r=size*(.83+.42*phase)*scale;
      a.copy(ctx.right).multiplyScalar(r);b.copy(ctx.up).multiplyScalar(r*1.27);
      stars.card(spot,a,b,1,.61,.14,alpha*(.81+.19*phase));
      for(let j=0;j<3;j++){
        const f=reduced.matches?(j+.25)/3:(t*.39+j*.34)%1;
        const tiny=size*(.14+.22*Math.sin(Math.PI*f))*scale;
        c.copy(spot).addScaledVector(ctx.right,size*(j%2?-.59:.38+.18*j)).addScaledVector(ctx.up,(f-.36)*size*1.44);
        a.copy(ctx.right).multiplyScalar(tiny);b.copy(ctx.up).multiplyScalar(tiny*1.16);
        stars.card(c,a,b,1,.78,.29,alpha*Math.sin(Math.PI*f)*.83);
      }
    }
    function update(t,sign,moment){
      const dt=Math.min(.12,t-last);last=t;
      const still=before.distanceToSquared(camera.position)<(.075*dt)**2;
      before.copy(camera.position);
      if(!book.update(t)){strength=0;return;}
      const p=route.sample(world.station),stop=stops[p.sec.key];
      if(stopIndex!==p.i){waiting=0;stopIndex=p.i;}
      const local=stop&&book.pending(stop[0])?stop[0]:'';
      if(local){
        let active=still;
        if(local==='sky')active=p.slot>.4&&camera.rotation.x>.43;
        if(local==='gate')active=p.t>.58;
        if(local==='bridge')active=still&&p.chasm>.8;
        if(local==='pool')active=still&&Math.sign(p.creek)*Math.sin(-camera.rotation.y-p.yaw)>.35;
        waiting=active?waiting+dt:0;
        if(active&&waiting>=stop[1])book.earn(local);
      }
      let key='',site=p.i;
      if(moment&&book.pending(moment.key)){
        key=moment.key;site=moment.index;spot.copy(moment.point);
      }else if(sign&&book.pending('letter')){
        key='letter';site=sign.index;spot.copy(sign.point);
      }else if(local&&book.pending(local)){
        key=local;locateStop(p,key);
      }else if(waterSpot(t,p)){
        key='leaf';site=streamSite;spot.copy(stream);
      }
      if(showing!==key){showing=key;strength=0;}
      if(!book.guide(key,site)||!onScreen(spot)){strength=0;return;}
      strength=Math.min(1,strength+dt*2.1);
      glint(t,key==='leaf'?1.13:1,strength*ctx.visibility(spot,16));
    }
    return {update};
  };
})();
