(() => {
  'use strict';
  TrailNature.showers=function(ctx){
    const {T,batch,settings:v,leaf,visibility,audio}=ctx;
    const bead=batch('檐滴与水珠',72,`
      vec4 pixel(){
        vec2 p=st*2.-1.;
        // A translucent body tapering into the trail, with a small sky reflection.
        p.x*=1.+.48*st.y;
        float body=(1.-smoothstep(.16,1.,length(p)))*(1.-.68*st.y);
        vec2 h=(p-vec2(-.16,-.28))*vec2(2.6,3.5);
        float glint=1.-smoothstep(.0,1.,length(h));
        vec3 tint=mix(paint.rgb,vec3(.56,.66,.65),glint);
        return vec4(tint,paint.a*(.58*body+.32*glint));
      }`);
    const ring=batch('落点细波',56,`
      vec4 pixel(){
        vec2 p=st*2.-1.;
        float d=length(p),w=clamp(fwidth(d),.025,.18);
        float edge=1.-smoothstep(.01,w+.04,abs(d-.84));
        float inner=1.-smoothstep(.01,w+.03,abs(d-.62));
        float crest=.54+.43*sin(atan(p.y,p.x)*2.+d*9.);
        return vec4(paint.rgb,(edge+.28*inner)*paint.a*crest);
      }`);
    const a=new T.Vector3(),b=new T.Vector3(),pos=new T.Vector3();
    return function(area,t,quality){
      const {drops,lanes}=area;
      if(v.drops||v.rings||v.drips&&v.volume){
        for(let i=0;i<drops.length;i++){
          const d=drops[i],p=d.pos,age=(d.phase+t)%d.period-d.flight;
          const hit=age>=0&&d.age<0;
          d.age=age;
          const fade=visibility(p,15)*ctx.weather.drip*(ctx.gains?.ring??1);
          if(!fade)continue;
          if(hit&&v.drips&&v.volume)audio?.drop(p,d.wet);
          if(i%3===2&&quality<.55)continue;
          if(age<0&&v.drops){
            const fall=d.flight+age;
            pos.copy(p);pos.y=d.top-4.905*fall*fall;
            a.copy(ctx.right).multiplyScalar(.007+.004*v.drops);
            b.set(0,.010+fall*.062,0);
            bead.card(pos,a,b,.23,.31,.30,fade*v.drops*.81);
          }else if(age>=0&&age<.93){
            if(d.wet&&v.rings){
              const f=age/.93,radius=d.radius*(.09+.91*f);
              a.set(Math.cos(d.yaw),0,Math.sin(d.yaw)).multiplyScalar(radius);
              b.set(Math.sin(d.yaw),d.slope,-Math.cos(d.yaw)).multiplyScalar(radius);
              ring.card(p,a,b,.34,.45,.42,.55*v.rings*fade*(1-f)**1.7);
            }
            if(age<.18&&v.drops){
              for(let j=0;j<3;j++){
                const angle=d.phase+j*2.1;
                pos.copy(p);
                pos.x+=Math.sin(angle)*age*.46;pos.z+=Math.cos(angle)*age*.46;
                pos.y+=age*(.94-4.905*age);
                a.copy(ctx.right).multiplyScalar(.007);b.set(0,.010,0);
                bead.card(pos,a,b,.26,.35,.33,.69*v.drops*fade*(1-age/.18));
              }
            }
          }
        }
      }
      if(!v.drift)return;
      for(let j=0;j<Math.ceil(lanes.length*quality);j++){
        const {points,speed,phase,tile}=lanes[j],last=points.length-1;
        const u=(t*speed/(last*.2)+phase)%1,k=Math.floor(u*last);
        pos.lerpVectors(points[k],points[k+1],u*last-k);
        const fade=visibility(pos,18)*Gorge.smooth(0,.13,Math.min(u,1-u));
        if(!fade)continue;
        const yaw=t*.27+phase*26,len=.048+.025*phase;
        const dir=b.subVectors(points[k+1],points[k]).normalize();
        const slope=dir.y,dx=dir.x,dz=dir.z;
        a.set(Math.cos(yaw),0,Math.sin(yaw));
        b.set(-a.z,0,a.x);
        a.y=slope*(dx*a.x+dz*a.z);b.y=slope*(dx*b.x+dz*b.z);
        const density=Gorge.smooth(0,.18,v.drift*1.18-j/lanes.length);
        leaf(pos,a.multiplyScalar(len*.42),b.multiplyScalar(len),tile,fade*density);
      }
    };
  };
})();
