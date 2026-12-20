(() => {
  Gorge.deckJoists=function(b,route,s0,s1,suspended=false){
    b.treadUv??=[];
    const top=suspended?.135:.16;
    for(const side of [-1,1]){
      const sections=[s0,s1].map(s=>{
        const p=route.sample(s);
        return [[-.066,top],[.066,top],[.066,.33],[-.066,.33]].map(([offset,drop])=>{
          const q=route.at(p,side*(p.width-.15)+offset);
          return [q.x,p.y+.034-drop,q.z];
        });
      });
      for(let k=0;k<4;k++){
        const n=(k+1)%4;
        const points=[sections[0][k],sections[1][k],sections[1][n],sections[0][n]];
        const uv=[[.18,s0*.43],[.18,s1*.43],[.29,s1*.43],[.29,s0*.43]];
        const ids=points.map((p,i)=>Gorge.vertex(b,p,uv[i],[.59,.56,.49]));
        b.treadUv.push(-1,0,-1,0,-1,0,-1,0);
        Gorge.quad(b,...ids,true);
      }
    }
  };
  // Each transverse plank is a single sawn timber with its own grain origin.
  Gorge.deckBoard=function(b,route,s0,s1,half,height,r,pool,suspended=false){
    b.treadUv??=[];
    const mid=(s0+s1)*.5,near=s0+.004,far=s1-.004;
    const left=-half+.005+r()*.011,right=half-.005-r()*.011;
    const bevel=.005+r()*.003,phase=r(),across=.09+.24*r(),tint=.80+.24*r();
    const at=(x,s,y)=>{
      const p=route.sample(s),q=route.at(p,x);
      return [q.x,(suspended?p.y+.039:height)+y,q.z];
    };
    const sideUV=(x,cross)=>[across+cross*.65,phase+(x-left)*.43];
    const topUV=(x,s)=>sideUV(x,s-near);
    const treadUV=([x,s])=>[(x-left)/(right-left),(s-near)/(far-near)];
    const outline=[[left,near],[right,near],[right,far],[left,far]];
    function face(points,uvs,shade,tread,basin){
      const ids=points.map((p,i)=>Gorge.vertex(b,p,uvs[i],[shade,shade*.98,shade*.94]));
      for(let i=0;i<points.length;i++)b.treadUv.push(...(tread?tread[i]:[-1,0]));
      if(basin){
        const x=Gorge.mix(left,right,basin.across);
        const center=Gorge.vertex(b,at(x,mid,0),topUV(x,mid),[shade,shade*.98,shade*.94]);
        b.treadUv.push(...treadUV([x,mid]));
        Gorge.fillPuddle(basin,b,center,ids);
        for(let k=0;k<4;k++)b.idx.push(center,ids[k],ids[(k+1)%4]);
        return;
      }
      Gorge.quad(b,...ids);
    }
    const inset=outline.map(([x,s])=>[x+(x===left?bevel:-bevel),s+(s===near?bevel:-bevel)]);
    face(inset.map(([x,s])=>at(x,s,0)),inset.map(([x,s])=>topUV(x,s)),tint,inset.map(treadUV),pool);
    for(let j=0;j<4;j++){
      const k=(j+1)%4,[x,s]=outline[j],[xx,ss]=outline[k];
      const rim=[at(xx,ss,-bevel),at(x,s,-bevel)];
      face([at(...inset[k],0),at(...inset[j],0),rim[1],rim[0]],
        [topUV(...inset[k]),topUV(...inset[j]),topUV(x,s),topUV(xx,ss)],tint*.91,
        [inset[k],inset[j],[x,s],[xx,ss]].map(treadUV));
      const corners=[[xx,ss,-bevel],[x,s,-bevel],[x,s,-.145],[xx,ss,-.145]];
      const uv=corners.map(([d,t,y])=>x===xx?[.75+(t-mid)*1.45,.5+y*1.8]:sideUV(d,-y));
      face(corners.map(args=>at(...args)),uv,tint*.77);
    }
    for(const edge of [left+.13,right-.13]){
      const radius=.012+r()*.004,ring=[];
      for(let i=0;i<8;i++){
        const a=i*Math.PI/4;
        ring.push(Gorge.vertex(b,at(edge+radius*Math.cos(a),mid+radius*Math.sin(a),.0015),
          [.75+.04*Math.cos(a),.5+.08*Math.sin(a)],[.53,.51,.46]));
        b.treadUv.push(-1,0);
      }
      for(let i=1;i<7;i++)b.idx.push(ring[0],ring[i],ring[i+1]);
    }
  };
})();
