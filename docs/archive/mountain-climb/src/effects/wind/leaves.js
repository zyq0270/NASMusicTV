(() => {
  'use strict';
  TrailNature.leaves=function(ctx){
    const {T,batch,settings:v,visibility}=ctx;
    const atlas={value:null};
    const leaves=batch('飘叶与溪中落叶',72,`
      uniform sampler2D leafAtlas;
      vec4 pixel(){
        vec4 leaf=texture2D(leafAtlas,st);
        return vec4(leaf.rgb*paint.rgb,smoothstep(.15,.65,leaf.a)*paint.a);
      }`,{leafAtlas:atlas});
    const tiles=Array.from({length:4},(_,i)=>[...Gorge.leafUV(i,0,0),...Gorge.leafUV(i,1,1)]);
    ctx.leaf=(p,a,b,tile,opacity)=>{
      if(atlas.value)leaves.card(p,a,b,1.15,1.06,.89,opacity,...tiles[tile]);
    };
    const p=new T.Vector3(),a=new T.Vector3(),b=new T.Vector3();
    function populate(area,r){
      const {world:{route,profile}}=ctx;
      const litter=area.chunk.group.children.find(m=>m.userData.kind==='litter');
      if(litter?.material.map)atlas.value=litter.material.map;
      area.leaves=[];
      for(let j=0;j<8;j++){
        const s=(area.sec.i+.05+.90*r())*route.length,q=route.sample(s);
        if(q.slot>.42||q.overhang>.55)continue;
        const d=(r()-.5)*6,pt=route.at(q,d);
        const y=Math.abs(d)<q.width?Gorge.deckHeight(route,s):profile.heightAt(q,d);
        area.leaves.push({x:pt.x,z:pt.z,y:Math.max(y,q.channel>.9?q.wetY:y),
          height:3.4+r()*3.6,cycle:8+r()*7,phase:r(),size:.048+.031*r(),tile:j%4});
      }
    }
    function draw(area,t,quality){
      if(!v.leaves)return;
      for(let j=0;j<Math.ceil(area.leaves.length*quality);j++){
        const l=area.leaves[j],u=(t/l.cycle+l.phase)%1;
        if(u>.71)continue;
        const density=Gorge.smooth(0,.16,v.leaves*1.16-Gorge.hash(j,area.sec.i,102));
        if(!density)continue;
        const f=u/.71,angle=t*2.3+l.phase*35,wave=Math.sin(angle);
        const drift=(f-1)*(1.1+v.wind*2.8);
        p.set(l.x+.91*drift+.29*wave,l.y+.11+l.height*(1-f)+.09*Math.sin(angle*1.7),
          l.z-.41*drift+.33*Math.cos(angle*.89));
        const alpha=visibility(p,17)*Gorge.smooth(0,.17,Math.min(f,1-f))*density;
        if(!alpha)continue;
        const yaw=angle*.81,roll=.83*Math.sin(angle*1.45),x=Math.cos(yaw),z=Math.sin(yaw);
        a.set(x,.26*wave,z).multiplyScalar(l.size*.46);
        b.set(-z*Math.cos(roll),Math.sin(roll),x*Math.cos(roll)).multiplyScalar(l.size);
        ctx.leaf(p,a,b,l.tile,alpha);
      }
    }
    return {populate,draw};
  };
})();
