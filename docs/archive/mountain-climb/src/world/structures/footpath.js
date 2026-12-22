(() => {
  const {buffer,vertex,quad,finish,random,hash,mix,clamp}=Gorge;
  function treads(route,sec){
    if(sec.treads)return sec.treads;
    if(sec.span){
      const {inset,approach,bays,planksPerBay}=sec.span;
      const start=sec.i*route.length,edges=[start];
      function courses(from,to,count){
        for(let k=1;k<=count;k++)edges.push(start+mix(from,to,k/count)*route.length);
      }
      courses(0,inset,approach);
      courses(inset,1-inset,bays*planksPerBay);
      courses(1-inset,1,approach);
      return sec.treads=edges;
    }
    if(sec.key==='ford'){
      const start=sec.i*route.length,edges=[];
      // Short approach steps flank sixteen separate water-worn stones.
      for(let i=0;i<=42;i++){
        const s=i<=13?i*6/13:i>=29?20+(i-29)*6/13:6+(i-13)*14/16;
        const jitter=i>13&&i<29?(hash(sec.i,i,route.seed)-.5)*.15:0;
        edges.push(start+s+jitter);
      }
      return sec.treads=edges;
    }
    if(sec.key==='slot'||sec.rise>5.8){
      // Keep the risers small on a pitch and let treads spread out over a landing.
      const start=sec.i*route.length,steps=[start],weights=[0],points=sec.points;
      for(let j=1;j<points.length;j++){
        const dy=Math.abs(points[j].y-points[j-1].y);
        weights.push(weights[j-1]+Math.max(.5/.47,dy/.165));
      }
      const n=Math.ceil(weights.at(-1));
      for(let k=1,j=1;k<n;k++){
        const target=(k+.12*(hash(sec.i,k,route.seed)-.5))*weights.at(-1)/n;
        while(weights[j]<target)j++;
        steps.push(start+.5*(j-1+(target-weights[j-1])/(weights[j]-weights[j-1])));
      }
      steps.push(start+route.length);
      return sec.treads=steps;
    }
    const count=sec.key==='mossSteps'||sec.key==='giants'||sec.key==='roots'?62:sec.rise>3?50:40;
    const ds=route.length/count,base=sec.i*route.length;
    const edges=Array.from({length:count+1},(_,k)=>base+k*ds+
      (k===0||k===count?0:(hash(sec.i,k,route.seed^719)-.5)*.28*ds));
    return sec.treads=edges;
  }
  function deckHeight(route,s){
    const sec=route.segment(Math.floor(s/route.length)),edges=treads(route,sec),n=edges.length-1;
    if(sec.span&&s>=edges[sec.span.approach]&&s<=edges[n-sec.span.approach])return route.sample(s).y+.039;
    let k=clamp(Math.floor((s/route.length-sec.i)*n),0,n-1);
    while(k && s<edges[k])k--;
    while(k<n-1 && s>=edges[k+1])k++;
    const lift=sec.key==='ford'&&k>=13&&k<29?.042*(hash(sec.i,k,route.seed^731)-.5):0;
    return route.sample((edges[k]+edges[k+1])*.5).y+.039+lift;
  }
  // Give each block an irregular perimeter, a beveled tread and exposed riser faces.
  function block(b,route,s0,s1,lo,hi,h,depth,r,pool){
    const bevel=.026, ox=r()*8, oy=r()*8, tint=.69+.44*r();
    const l=lo+.012,rgt=hi-.012,near=s0+.007,far=s1-.007;
    const cut=Math.min(.033+.065*r(),(far-near)*.32);
    const outline=[[l+cut,near],[rgt-cut*.81,near],[rgt,near+cut],[rgt,far-cut],[rgt-cut,far],[l+cut*.7,far],[l,far-cut],[l,near+cut]];
    const cx=mix(l,rgt,pool?.across??.5),cs=(near+far)/2,tilt=(r()-.5)*(pool?0:.019);
    function pt(d,s,dy){const q=route.at(route.sample(s),d);return [q.x,h+dy+tilt*(d-cx),q.z];}
    const uv=(d,s)=>[ox+d*.72,oy+s*.72];
    const cap=vertex(b,pt(cx,cs,.006),uv(cx,cs),[tint,tint*.98,tint*.97]);
    const top=[],bev=[],bottom=[];
    for(const [d,s] of outline){
      const m=d<cx?1:-1, g=s<cs?1:-1;
      top.push(vertex(b,pt(d+m*bevel,s+g*bevel,0),uv(d+m*bevel,s+g*bevel),[tint,tint*.98,tint*.97]));
      bev.push(vertex(b,pt(d,s,-bevel),uv(d,s),[tint*.83,tint*.86,tint*.77]));
      bottom.push(vertex(b,pt(d,s,-depth),uv(d,s+depth),[tint*.49,tint*.52,tint*.43]));
    }
    if(pool)Gorge.fillPuddle(pool,b,cap,top);
    for(let j=0;j<8;j++){const k=(j+1)%8;b.idx.push(cap,top[j],top[k]);quad(b,top[k],top[j],bev[j],bev[k]);quad(b,bev[k],bev[j],bottom[j],bottom[k]);}
  }
  // Build from the same stations used by the walking surface. Wide, bevelled shoulders
  // leave a continuous centre line for a walking stride across the open joints.
  function steppingStone(b,route,s0,s1,h,r,j){
    const s=(s0+s1)*.5,p=route.sample(s),n=16,offset=(j%2?1:-1)*(.055+.065*r());
    const radius=.59+.145*r(),length=(s1-s0)*.43,skew=(r()-.5)*.20;
    const tint=.73+.25*r(),deep=p.wetY-.8;
    function point(d,along,y,shade){
      const q=route.at(route.sample(s+along),d+offset);
      return vertex(b,[q.x,y,q.z],[d+offset,along],[shade,shade*1.03,shade*.97]);
    }
    const cap=point(0,0,h+.006,tint),rings=[[],[],[],[]];
    for(let k=0;k<n;k++){
      const angle=k*2*Math.PI/n,co=Math.cos(angle),si=Math.sin(angle);
      const u=Math.sign(co)*Math.abs(co)**.68,v=Math.sign(si)*Math.abs(si)**.65;
      const d=u*radius*(.91+.14*r())+v*skew,along=v*length*(.94+.08*r());
      const top=h+.019*(r()-.5),shade=tint*(.89+.16*r());
      rings[0].push(point(d*.91,along*.90,top,shade));
      rings[1].push(point(d,along,top-.032-.023*r(),shade*.86));
      rings[2].push(point(d*1.03,along*1.04,p.wetY-.035-.039*r(),shade*.53));
      rings[3].push(point(d*1.14,along*1.12,deep,shade*.47));
    }
    for(let k=0;k<n;k++){
      const next=(k+1)%n;
      b.idx.push(cap,rings[0][k],rings[0][next]);
      for(let a=1;a<rings.length;a++)quad(b,rings[a-1][next],rings[a-1][k],rings[a][k],rings[a][next]);
    }
  }
  function* path(T,route,sec,mats){
    const flags=buffer(),boards=buffer(),rails=buffer(),cords=buffer(),stones=buffer(),moss=[];
    const edges=treads(route,sec),courses=edges.length-1;
    const suspended=Boolean(sec.span);
    const puddles=Gorge.planPuddles(sec,courses);
    const railingCourses=[];
    for(let j=0;j<courses;j++){
      if(j && j%10===0)yield;
      const s=edges[j],ds=edges[j+1]-s,p=route.sample(s+ds*.5);
      const r=random(j,route.seed^(sec.i*1471+113));
      const h=deckHeight(route,s+ds*.5),w=p.width+.048;
      const pool=puddles.rows.get(j);
      if(sec.key==='ford'&&j>=13&&j<29){
        steppingStone(stones,route,s,s+ds,h,r,j);
      }else if(p.board>.3){
        Gorge.deckJoists(boards,route,s,s+ds,suspended);
        const planks=suspended?1:4;
        for(let k=0;k<planks;k++){
          const pooled=pool && (k===pool.plank||k===pool.plank+1);
          Gorge.deckBoard(boards,route,s+k*ds/planks,s+(k+1)*ds/planks,w,h,r,pooled ? pool : null,suspended);
        }
      }else{
        const old=sec.key==='mossSteps'||sec.key==='giants'||sec.key==='slot'||sec.key==='roots'||
          sec.key==='portal'||sec.key==='cavern'||sec.key==='cataract'||sec.biome==='summit';
        const n=p.bridge?1:old?(r()<.75?1:2):r()<.33?1:r()<.78?2:3,cuts=[-w];
        if(old)cuts[0]-=r()*.115;
        for(let k=1;k<n;k++)cuts.push(-w+2*w*(k+(r()-.5)*.34)/n);
        cuts.push(w+(old?r()*.115:0));
        let widest=0;
        for(let k=1;k<n;k++)if(cuts[k+1]-cuts[k]>cuts[widest+1]-cuts[widest])widest=k;
        for(let k=0;k<n;k++){
          const start=flags.pos.length/3;
          block(flags,route,s,s+ds,cuts[k],cuts[k+1],h,p.bridge?.30:.25,r,k===widest ? pool : null);
          for(let v=start;v<flags.pos.length/3;v++){
            if(p.cavern)for(let c=0;c<3;c++)flags.col[3*v+c]*=1-.39*p.cavern;
            const d=(flags.pos[3*v]-p.x)*Math.cos(p.yaw)+(flags.pos[3*v+2]-p.z)*Math.sin(p.yaw);
            // Interpolate signed distance across each stone before taking the absolute value.
            moss.push(d/w,p.stairs,Math.max(p.stairs,p.grove,p.forest,p.overhang,p.giants,p.slot));
          }
        }
      }
      if(sec.biome!=='summit')railingCourses.push({bridge:p.bridge,board:p.board>.33,side:Math.sign(p.creek)});
    }
    yield;
    if(sec.biome==='summit')Gorge.highRails(T,rails,cords,route,sec);
    else Gorge.buildRails(T,rails,route,edges,railingCourses);
    const arch=buffer();Gorge.arch(arch,route,sec,random(sec.i,6139));
    const railName=suspended?'桥塔与横梁':sec.biome==='summit'?'山脊木桩':'栈道栏木和支柱';
    return [[flags,mats.slab,'湿石铺面'],[stones,mats.wetRock,'溪中汀步'],[arch,mats.rock,'石桥拱券'],[boards,mats.timber,suspended?'吊桥木板':'沿崖木板'],
      [rails,mats.rail,railName],[cords,mats.rope,suspended?'吊桥悬索':'山脊护索'],
      [puddles.water,mats.puddle,'路面积水']].filter(([b])=>b.idx.length).map(([b,mat,name])=>{
      const geometry=finish(T,b);
      if(b===flags)geometry.setAttribute('treadMoss',new T.Float32BufferAttribute(moss,3));
      if(b.treadUv)geometry.setAttribute('treadUv',new T.Float32BufferAttribute(b.treadUv,2));
      const mesh=new T.Mesh(geometry,mat);mesh.name=name;mesh.userData.category='步道';mesh.userData.owned=true;
      mesh.castShadow=mesh.receiveShadow=mat!==mats.puddle;
      return mesh;
    });
  }
  Object.assign(Gorge,{path,deckHeight,treads});
})();
