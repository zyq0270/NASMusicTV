(() => {
  'use strict';
  TrailNature.wildlife=function(ctx){
    const {T,batch,settings:v,visibility,sun,world:{route},camera}=ctx;
    const motes=batch('林间小飞虫',90,`
      vec4 pixel(){
        vec2 p=st*2.-1.;
        float d=dot(p,p);
        return vec4(paint.rgb,paint.a*(exp(-4.*d)+.14*exp(-1.8*d)));
      }`,{},true);
    const wings=batch('山林粉蝶',16,`
      vec4 pixel(){
        vec2 p=st;
        vec2 fore=(p-vec2(.53,.64))/vec2(.54,.33);
        fore.x-=.40*fore.y;
        vec2 hind=(p-vec2(.36,.32))/vec2(.39,.27);
        float d=min(length(fore),length(hind));
        float vein=pow(abs(sin(atan(p.y-.48,p.x)*13.+.6*p.x)),18.);
        float spot=1.-smoothstep(.045,.07,length(p-vec2(.72,.63)));
        float tip=smoothstep(.78,.9,p.x+.32*(p.y-.5));
        vec3 col=mix(paint.rgb,vec3(.055,.044,.028),max(spot,max(tip,.7*smoothstep(.87,.98,d))));
        col*=.92-.22*vein-.35*(1.-smoothstep(.03,.15,p.x));
        return vec4(col,paint.a*(1.-smoothstep(.93,1.,d)));
      }`);
    const pos=new T.Vector3(),a=new T.Vector3(),b=new T.Vector3(),eye=new T.Vector3();
    function populate(area,r){
      area.swarms=[];
      for(let i=0;i<5;i++){
        const p=route.sample((area.sec.i+(i+.3+.45*r())/5)*route.length);
        if(p.slot>.6)continue;
        const d=(r()<.5?-1:1)*(.78+r()*1.34),q=route.at(p,d);
        const floor=Math.max(p.y,ctx.world.profile.heightAt(p,d));
        area.swarms.push({x:q.x,z:q.z,y:floor+.68+r()*1.1,phase:r()*67});
      }
      if(area.swarms.length&&(area.sec.key==='woodland'||r()<.34)){
        area.butterfly=area.swarms[Math.floor(r()*area.swarms.length)];
      }
    }
    function draw(area,t,quality){
      if(v.flies)for(const s of area.swarms){
        if(eye.copy(s).distanceToSquared(camera.position)>144)continue;
        for(let i=0;i<Math.ceil(6*quality);i++){
          const q=s.phase+i*7.2,time=t*(1+.09*i);
          pos.set(s.x+.47*Math.sin(q+time*1.4)+.13*Math.sin(time*3.8+q),
            s.y+.24*Math.cos(q-time*1.75)+.07*Math.sin(time*4.9),
            s.z+.33*Math.sin(q+time*1.13)+.27*Math.cos(q*.34+time*.83));
          const fade=visibility(pos,10);
          if(!fade)continue;
          const back=Math.max(0,eye.subVectors(pos,camera.position).normalize().dot(sun));
          const size=.007+.004*Math.sin(q)**2;
          a.copy(ctx.right).multiplyScalar(size);
          b.copy(ctx.up).multiplyScalar(size*.8);
          motes.card(pos,a,b,1,.92,.64,v.flies*fade*(.20+1.2*back**3)*(.78+.22*Math.cos(time*8+q)));
        }
      }
      const s=area.butterfly;
      if(!v.butterflies||!s)return;
      const f=t+s.phase,u=f%24,duration=5+16*v.butterflies;
      if(u>duration)return;
      pos.set(s.x+1.02*Math.sin(f*.78)+.26*Math.cos(f*1.8),
        s.y+.32*Math.sin(f*1.23)+.073*Math.sin(f*5),s.z+1.65*Math.sin(f*.58));
      const fade=visibility(pos,13)*Gorge.smooth(0,1.8,Math.min(u,duration-u))*Gorge.smooth(0,.24,v.butterflies);
      if(!fade)return;
      const heading=Math.atan2(.96*Math.cos(f*.58),.80*Math.cos(f*.78)-.47*Math.sin(f*1.8));
      const flap=.46+.86*Math.sin(f*42+1.8*Math.sin(f*2.7));
      b.set(Math.cos(heading),.24*Math.cos(f*1.23),Math.sin(heading)).multiplyScalar(.030);
      for(const side of [-1,1]){
        a.set(-Math.sin(heading)*side*Math.cos(flap),Math.sin(flap),Math.cos(heading)*side*Math.cos(flap)).multiplyScalar(.020);
        eye.copy(pos).add(a);
        wings.card(eye,a,b,.88,.76+.12*Math.sin(s.phase),.42+.25*Math.cos(s.phase),fade);
      }
    }
    return {populate,draw};
  };
})();
