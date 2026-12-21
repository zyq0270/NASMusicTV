(() => {
  'use strict';
  TrailNature.valley=function(ctx){
    const {T,batch,settings:v,world:{route},camera}=ctx;
    // Small, shared, periodic cloud field. Alpha falls to zero at every card edge.
    const size=96,data=new Uint8Array(size*size);
    for(let y=0;y<size;y++)for(let x=0;x<size;x++){
      let n=0;
      for(let j=0;j<4;j++){
        const f=4<<j,u=x/size,w=y/size;
        const noise=(a,b)=>Gorge.noise(a*f,b*f,77+j);
        n+=Gorge.mix(Gorge.mix(noise(u,w),noise(u-1,w),u),
          Gorge.mix(noise(u,w-1),noise(u-1,w-1),u),w)/(1<<j);
      }
      data[y*size+x]=Math.min(255,n*139);
    }
    const clouds=new T.DataTexture(data,size,size,T.RedFormat);
    clouds.wrapS=clouds.wrapT=T.RepeatWrapping;
    clouds.minFilter=clouds.magFilter=T.LinearFilter;clouds.needsUpdate=true;
    const time={value:0};
    const mist=batch('谷间薄雾',22,`
      uniform sampler2D field;
      uniform float seconds;
      vec4 pixel(){
        vec2 p=st*2.-1.;
        float rim=max(0.,1.-dot(p,p));
        vec2 uv=vec2(worldPos.x*.067-worldPos.z*.04,worldPos.y*.21+worldPos.z*.051);
        float n=texture2D(field,uv+vec2(-seconds*.014,seconds*.003)).r;
        float m=texture2D(field,uv*1.87+vec2(-seconds*.011,-seconds*.005)).r;
        return vec4(paint.rgb,rim*rim*paint.a*smoothstep(.14,.72,.71*n+.29*m));
      }`,{field:{value:clouds},seconds:time});
    const pos=new T.Vector3(),a=new T.Vector3(),b=new T.Vector3();
    function populate(area,r){
      area.haze=[];
      const fall=area.sec.sideFall;
      if(fall&&ctx.world.water){
        // Start in the spray, just downstream of the last ledge.
        const p=route.sample(fall.station);
        const q=route.at(p,fall.side*(Gorge.fallLip(fall,3,0)-.56));
        area.haze.push({x:q.x,y:p.wetY+.61,z:q.z,phase:r()*36,size:.78*fall.width,spray:true});
      }
      for(let i=0;i<3;i++){
        const p=route.sample((area.sec.i+(i+.15+.7*r())/3)*route.length);
        const d=p.channel>.85?p.creek:(r()<.5?-1:1)*(2+r()*4);
        const q=route.at(p,d),y=p.channel>.85?p.wetY:ctx.world.profile.heightAt(p,d);
        const low=p.highland>.5&&p.channel>.85;
        area.haze.push({x:q.x,y:y+(low?.39+r()*.72:.95+r()*1.85),z:q.z,phase:r()*36,
          size:low?3.1+r()*2:6+r()*5,low});
      }
    }
    function draw(area,t,quality){
      time.value=t;
      if(v.mist)for(let j=0;j<Math.ceil(area.haze.length*quality);j++){
        const s=area.haze[j],drift=(s.spray?.38:s.low?.8:1.8)*Math.sin(.13*t+s.phase);
        pos.set(s.x+.91*drift,s.y+.24*Math.sin(.22*t+s.phase),s.z-.41*drift);
        const dist=pos.distanceTo(camera.position);
        const strength=s.spray?.48:s.low?.21:.26;
        const fade=s.spray?Gorge.smooth(1,5,dist):Gorge.smooth(4,13,dist);
        const alpha=fade*(1-Gorge.smooth(22,41,dist))*v.mist*strength*ctx.weather.mist;
        if(!alpha)continue;
        a.copy(ctx.right).multiplyScalar(s.size);
        b.set(0,s.spray?1.12:s.low?.86:1.52+s.size*.092,0);
        mist.card(pos,a,b,.5,.62,.59,alpha);
      }
    }
    return {populate,draw,dispose:()=>clouds.dispose()};
  };
})();
