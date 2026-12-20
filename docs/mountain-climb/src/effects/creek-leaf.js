(() => {
  'use strict';
  TrailNature.creekLeaf=function(ctx,book){
    const {T,batch,camera,world,settings,audio}=ctx,{route}=world;
    const ray=new T.Raycaster(),active=[],rings=[];
    const a=new T.Vector3(),b=new T.Vector3(),pos=new T.Vector3();
    const leaves=batch('一叶随流',6,`
      vec4 pixel(){
        vec2 p=2.*st-1.;
        float y=p.y, x=p.x+.09*sin(4.*y+.4);
        float w=.87*pow(max(0.,1.-pow(abs((y-.1)/.88),1.56)),.83)*(1.-.25*y);
        float d=abs(x)-w+.026*sin(51.*y+7.*x);
        float aa=clamp(fwidth(d),.025,.18);
        float stem=(1.-smoothstep(.014,.04+aa,abs(x)))*(1.-smoothstep(-.77,-.57,y));
        float face=(1.-smoothstep(-aa,aa,d))*smoothstep(-.81,-.72,y)*(1.-smoothstep(.94,1.,y));
        float vein=abs(fract((y-.41*abs(x)+.11*x*x)*5.2)-.5);
        float gold=.3*(1.-smoothstep(.008,.04+aa,abs(x)))+.12*(1.-smoothstep(.01,.13,vein));
        vec3 color=mix(paint.rgb,vec3(.48,.105,.014),.45*abs(x)+.23*(1.-y));
        color*=.81+.16*sin(3.*x+.6)+.08*sin(y*18.+x*6.);
        return vec4(color+vec3(gold,gold*.82,gold*.29),max(face,stem)*paint.a);
      }`);
    const waves=batch('落叶涟漪',12,`
      vec4 pixel(){
        vec2 c=st*2.-1.;
        float r=length(c)+.012*sin(16.*c.y+4.*c.x)*sin(12.*c.x);
        float aa=clamp(fwidth(r),.009,.14);
        float line=1.-smoothstep(.007,.025+aa,abs(r-.88));
        line+=.52*(1.-smoothstep(.009,.03+aa,abs(r-.64)));
        return vec4(paint.rgb,line*paint.a*(.61+.39*sin(atan(c.y,c.x)*3.+2.*r)));
      }`);
    let last=0;
    function waterHit(point){
      if(!world.water)return false;
      ray.setFromCamera(point,camera);ray.far=15;
      const near=[];
      for(const chunk of world.active.values()){
        if(Math.abs((chunk.i+.5)*route.length-world.station)>route.length*.5+23)continue;
        near.push(chunk);
      }
      const hit=ray.intersectObjects(near.map(c=>c.surface).filter(Boolean),false)[0];
      if(!hit?.uv)return false;
      // Reject a tap on the path, bank or a foreground rock above the water.
      ray.far=hit.distance-.035;
      for(const chunk of near){
        for(const obj of chunk.group.children){
          if(obj===chunk.surface||!obj.visible)continue;
          if(obj.isInstancedMesh&&!obj.userData.kind?.startsWith('rock'))continue;
          if(ray.intersectObject(obj,false).length)return false;
        }
      }
      const s=hit.uv.y,p=route.sample(s),u=.5+.5*hit.uv.x/(p.waterWidth+.65);
      if(p.channel<.55||u<0||u>1)return false;
      return {s,u,y:hit.point.y};
    }
    function release(point){
      const hit=waterHit(point);
      if(!hit)return false;
      if(active.length===6)active.shift();
      active.push({...hit,age:0,phase:last*3.7,fall:null,landed:false});
      book.placed();
      return true;
    }
    function ripple(q,p){
      if(rings.length===12)rings.shift();
      rings.push({x:q.x,y:q.y,z:q.z,yaw:p.yaw,age:0});
      if(settings.volume&&settings.drips)audio.drop(q,true);
    }
    function flow(l,bed,dt){
      if(l.fall){
        const f=l.fall;
        f.age=Math.min(1,f.age+dt/f.stage.flightTime);
        l.s=f.crest-f.run*f.age;
        l.y=Gorge.mix(f.stage.high,f.stage.low,f.age*f.age);
        if(f.age>=1){l.fall=null;l.splash=true;l.passed=f.stage.toe;}
        return;
      }
      const stage=bed.stages?.find(st=>l.s<st.poolStart+.32)||bed.stages?.at(-1)||bed;
      let speed=.87+.13*Math.sin(l.phase+l.age*.83);
      if(!stage.quiet&&l.s>=stage.crest(l.u)&&stage.toe!==l.passed){
        const dist=l.s-stage.crest(l.u);
        if(dist<2.5){
          // Draw the leaf into a wet tongue, then use the same ballistic
          // trajectory and landing point as the rendered sheet of water.
          let target=l.u,gap=Infinity;
          for(const tongue of stage.tongues){
            const margin=Math.min(.035,(tongue.b-tongue.a)*.35);
            const u=Gorge.clamp(l.u,tongue.a+margin,tongue.b-margin);
            if(Math.abs(u-l.u)<gap){target=u;gap=Math.abs(u-l.u);}
          }
          l.u=Gorge.mix(l.u,target,1-Math.exp(-5*dt));
          speed+=.85*(1-dist/2.5);
        }
        const crest=stage.crest(l.u);
        if(l.s-speed*dt<=crest){
          l.fall={stage,age:0,crest,run:stage.reach(l.u)};
          l.s=crest;l.y=stage.high;return;
        }
      }
      l.s-=speed*dt;
      l.u+=dt*((.5-l.u)*.22+.018*Math.sin(l.phase+l.age*1.25));
      l.y=stage.surface(l.s,l.u,l.s>=stage.crest(l.u)&&stage.toe!==l.passed);
    }
    function draw(t){
      const dt=Math.min(.1,t-last);last=t;
      for(let i=active.length-1;i>=0;i--){
        const l=active[i],chunk=world.active.get(Math.floor(l.s/route.length));
        l.age+=dt;
        if(!chunk?.surface||l.age>18||Math.abs(l.s-world.station)>24){active.splice(i,1);continue;}
        const air=1-Gorge.smooth(.04,.83,l.age);
        if(!air){
          if(!l.landed){l.landed=true;l.splash=true;book.earn('leaf');}
          else flow(l,chunk.bed,dt);
        }
        const p=route.sample(l.s),d=p.creek+(2*l.u-1)*(p.waterWidth+.65);
        const q=route.at(p,d);
        pos.set(q.x,l.y+.03,q.z);
        if(l.splash){ripple(pos,p);l.splash=false;}
        const angle=l.phase+l.age*.84,spin=angle+air*3.6+(l.fall?l.fall.age*5:0);
        const tilt=.075+.073*Math.sin(angle*2.6)+air*1.4+(l.fall?l.fall.age*6.28:0);
        pos.addScaledVector(ctx.right,air*.24*Math.sin(l.age*7));
        pos.y+=air*.94+.008*Math.sin(4*angle);
        const size=Gorge.clamp(pos.distanceTo(camera.position)*.042,.17,.26);
        a.set(Math.cos(spin),0,Math.sin(spin)).multiplyScalar(.51*size);
        b.set(-Math.sin(spin)*Math.cos(tilt),Math.sin(tilt),Math.cos(spin)*Math.cos(tilt)).multiplyScalar(size);
        const fade=(1-Gorge.smooth(14,18,l.age))*p.channel*ctx.visibility(pos,22);
        leaves.card(pos,a,b,.95,.56+.12*Math.sin(l.phase),.044,fade);
      }
      for(let i=rings.length-1;i>=0;i--){
        const w=rings[i];w.age+=dt;
        if(w.age>=1.75){rings.splice(i,1);continue;}
        const f=w.age/1.75,r=.06+.79*Math.sqrt(f);
        a.set(Math.cos(w.yaw)*r,0,Math.sin(w.yaw)*r);
        b.set(-a.z,0,a.x);
        waves.card(w,a,b,.72,.86,.71,.69*(1-f)**1.3);
      }
    }
    return {release,draw,waterHit};
  };
})();
