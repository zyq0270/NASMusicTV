(() => {
  'use strict';
  const sites={
    crossing:{key:'bell',name:'风铃寄语',x:.48,y:1.85,radius:.29},
    shoal:{key:'stone',name:'叠石祈愿',x:0,y:.65,radius:.37},
    roots:{key:'ribbon',name:'古树系愿',x:1.19,y:.34,radius:.32},
    vista:{key:'birds',name:'惊起飞鸟',x:0,y:.97,radius:.52},
    cavern:{key:'glow',name:'萤火相随',x:0,y:1.42,radius:.59}
  };
  TrailNature.trailMoments=function(ctx,root,book){
    const {T,world,camera}=ctx,{route}=world;
    const models=TrailNature.trailKeepsakes(ctx),spots=new Map();
    const screen=new T.Vector3(),matrix=new T.Matrix4(),point=new T.Vector3();
    const a=new T.Vector3(),b=new T.Vector3(),pos=new T.Vector3(),follow=new T.Vector3();
    const lights=ctx.batch('洞中流萤',24,`
      vec4 pixel(){
        vec2 p=st*2.-1.;
        float d=length(p);
        return vec4(mix(paint.rgb,vec3(.98,1.,.61),1.-smoothstep(.0,.25,d)),
          paint.a*(.34*exp(-4.8*d)+.72*(1.-smoothstep(.02,.14,d))));
      }`,{},true);
    let time=0,near=null;
    function place(spec,sec){
      const {key,x,y}=spec;
      let site=spots.get(key);
      if(!site){
        const frame=new T.Group();
        frame.name=spec.name;
        root.add(frame);
        site={...spec,frame,point:new T.Vector3(),centre:new T.Vector3(),animate:models[key]?.(frame)};
        spots.set(key,site);
      }
      let p=route.sample((sec.i+.5)*route.length);
      let side=sec.left,d=side*(p.width+.52);
      if(key==='bell')d=-side*(p.width-.015);
      if(key==='glow')d=side*.61;
      const chunk=world.active.get(sec.i);
      if(key==='birds'||key==='stone'){
        // Favor a clear bank with enough ground beneath the base of the rock.
        let best=Infinity;
        for(const offset of [0,1.5,-1.5,3,-3]){
          const q=route.sample((sec.i+.5)*route.length+offset),u=side*(q.width+.56);
          const v=route.at(q,u);
          const blocked=chunk.blocks.some(o=>(o.x-v.x)**2+(o.z-v.z)**2<(o.r+.55)**2);
          const cost=(blocked?6:0)+Math.abs(world.profile.heightAt(q,u)-q.y)+Math.abs(offset)*.085;
          if(cost<best){best=cost;p=q;d=u;}
        }
      }
      const base=route.at(p,d);
      site.frame.position.set(base.x,Gorge.deckHeight(route,p.s),base.z);
      if(key==='birds'||key==='stone'){
        const floor=world.walkHeight(base.x,base.z);
        site.frame.position.y=Math.max(p.y-.28,Math.min(p.y+.38,floor+.045));
      }
      if(key==='ribbon'){
        let best=Infinity;
        for(const m of chunk.group.children){
          if(m.userData.kind!=='trunkElder')continue;
          for(let k=0;k<m.count;k++){
            m.getMatrixAt(k,matrix);point.setFromMatrixPosition(matrix);
            const here=route.locate(point.x,point.z),cost=Math.abs(here.p.t-.5)*26+Math.abs(here.d);
            if(cost>=best)continue;
            best=cost;p=here.p;side=-Math.sign(here.d);
            // Keep the tie point just beyond the paving even when the tree is set back.
            site.frame.scale.x=(Math.abs(here.d)-p.width-.065)/x;
            site.frame.position.set(point.x,Math.max(point.y+1.27,p.y+1.53),point.z);
          }
        }
        if(!Number.isFinite(best))return;
      }
      site.frame.rotation.y=-p.yaw+(side<0?Math.PI:0);
      site.frame.updateMatrixWorld();
      site.centre.set(x,y,0).applyMatrix4(site.frame.matrixWorld);
      site.index=sec.i;site.side=side;site.station=p.s;
      site.played=false;site.start=-100;
      return site;
    }
    function fireflies(site,age){
      const moving=site.played?Gorge.smooth(.2,2.6,age):0;
      const fade=site.played?1-Gorge.smooth(10,14,age):ctx.visibility(site.centre,15);
      if(fade<=0)return;
      camera.getWorldDirection(follow);
      follow.multiplyScalar(2.25).add(camera.position);
      for(let i=0;i<19;i++){
        const f=2.39*i,t=time*(.63+.014*i),spread=1+moving;
        pos.copy(site.centre).lerp(follow,moving);
        pos.x+=spread*(.53*Math.sin(f+t)+.21*Math.cos(t*2.13+f));
        pos.z+=spread*.69*Math.cos(f+t*.91);
        pos.y+=spread*(.37*Math.cos(1.31*t+f)+.125*Math.sin(t*3+f))-.12;
        const pulse=.58+.42*Math.sin(t*3.5+f);
        const size=.065+.054*pulse;
        a.copy(ctx.right).multiplyScalar(size);b.copy(ctx.up).multiplyScalar(size);
        lights.card(pos,a,b,.69,1,.17,fade*(.49+.51*pulse));
      }
    }
    function update(t){
      time=t;near=null;
      const i=Math.floor(world.station/route.length);
      for(let j=Math.max(0,i-1);j<=i+1;j++){
        const sec=route.segment(j),spec=sites[sec.key];
        if(!spec||!world.active.has(j)||Math.abs((j+.5)*route.length-world.station)>20)continue;
        if(spots.get(spec.key)?.index!==j)place(spec,sec);
      }
      for(const site of spots.values()){
        const age=t-site.start,distance=site.centre.distanceTo(camera.position);
        site.frame.visible=distance<21;
        if(site.key==='glow'&&site.played&&age<14){fireflies(site,age);continue;}
        if(!site.frame.visible)continue;
        if(site.key==='glow'){
          if(site.played&&age<16)continue;
          site.played=false;fireflies(site,age);
        }else site.animate(t,age,site.played,site.side);
        if(distance>8.6||distance<.4)continue;
        if(site.played&&site.key!=='bell')continue;
        // Lift the spark off the model surface while keeping it inside the tap area.
        site.point.copy(site.centre).lerp(camera.position,Math.min(.36,site.radius/distance));
        site.point.addScaledVector(ctx.up,site.key==='bell'?.065:.09);
        screen.copy(site.point).project(camera);
        if(screen.z<=0||screen.z>=1||Math.abs(screen.x)>=.92||Math.abs(screen.y)>=.83)continue;
        near=site;
      }
    }
    function touch(pt){
      if(!near)return false;
      const site=near;
      const d=site.centre.distanceTo(camera.position);
      screen.copy(site.centre).project(camera);
      const dx=(pt.x-screen.x)*camera.aspect,dy=pt.y-screen.y;
      const radius=site.radius*camera.projectionMatrix.elements[5]/d+36/Math.max(250,TrailScreen.height);
      if(Math.hypot(dx,dy*(site.key==='bell'?.58:1))>radius)return false;
      if(time-site.start<.85)return true;
      site.start=time;site.played=true;
      if(site.key==='bell')ctx.audio.chime(site.centre);
      book.earn(site.key);
      return true;
    }
    return {update,touch,near:()=>near,dispose(){
      for(const site of spots.values())site.frame.removeFromParent();
      models.dispose();spots.clear();
    }};
  };
})();
