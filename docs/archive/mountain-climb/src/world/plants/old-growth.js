(() => {
  const {buffer,vertex,tube,finish,random,mix,smooth,clamp,noise}=Gorge;
  const {sin,cos,PI}=Math;

  // Parallel-transport the bark UVs along each limb, then roughen the rings. The green
  // patches follow the upward-facing ridges, leaving the underside dark and waterlogged.
  function limb(b,points,radii,sides,seed,end=false,heel=false){
    const first=b.pos.length/3;
    tube(b,points,radii,sides,[1,1,1]);
    for(let i=0;i<points.length;i++){
      const p=points[i],radius=radii[i];
      for(let k=0;k<=sides;k++){
        const j=3*(first+i*(sides+1)+k),a=2*PI*k/sides;
        const x=b.pos[j]-p.x,y=b.pos[j+1]-p.y,z=b.pos[j+2]-p.z;
        const patch=noise((p.x+x)*1.54+p.y*.53,(p.z+z)*1.77+y,seed);
        const patina=smooth(.32,.68,patch)*smooth(-.22,.72,y/radius);
        const ridge=sin(5*a+seed+i*.17)*.051+.036*cos(9*a-i*.22)+.085*(patch-.5);
        const thickness=1+ridge+.047*patina;
        b.pos[j]=p.x+x*thickness;b.pos[j+1]=p.y+y*thickness;b.pos[j+2]=p.z+z*thickness;
        const light=(.69+.22*patch+.12*y/radius)*(1+ridge);
        b.col[j]=light*(1-.43*patina);b.col[j+1]=light*(.96+.25*patina);b.col[j+2]=light*(.85-.37*patina);
      }
    }
    if(!end)return;
    if(heel){
      const center=vertex(b,points[0].toArray(),[0,0],[.53,.34,.18]);
      for(let j=0;j<sides;j++)b.idx.push(center,first+j+1,first+j);
    }
    // Ragged end grain. A second set of rim vertices keeps the fracture normal separate.
    const last=first+(points.length-1)*(sides+1),p=points.at(-1);
    const axis=p.clone().sub(points.at(-2)).normalize(),r=radii.at(-1);
    const center=vertex(b,p.toArray(),[0,0],[1.06,.69,.35]);
    let previous;
    for(let ring=1;ring<=7;ring++){
      const row=[];
      for(let k=0;k<sides;k++){
        const j=(last+k)*3,u=ring/7,a=2*PI*k/sides;
        const chip=Gorge.hash(k,sides,seed);
        const delta=r*(.41*chip-.13)*u**3;
        const pt=[0,1,2].map(c=>mix(p.getComponent(c),b.pos[j+c],u)+axis.getComponent(c)*delta);
        if(ring===7)b.pos.splice(j,3,...pt);
        const shade=(ring===7?.62:ring%2?1.23:1.54)*(.87+.3*chip);
        row.push(vertex(b,pt,[u*cos(a)*r,u*sin(a)*r],[shade,shade*.67,shade*.37]));
      }
      for(let k=0;k<sides;k++){
        const m=(k+1)%sides;
        if(previous)Gorge.quad(b,previous[k],row[k],row[m],previous[m]);
        else b.idx.push(center,row[k],row[m]);
      }
      previous=row;
    }
    b.pos.splice((last+sides)*3,3,...b.pos.slice(last*3,last*3+3));
  }

  function* fallen(T,b,route,sec,r,ground,plant,blocks){
    const high=sec.slope==='up',side=sec.left,start=sec.i*route.length;
    const station=start+11.8+2.4*r(),p=route.sample(station);
    const from=high?-5.6:Math.max(1.65,Math.abs(p.creek)-p.waterWidth-.59);
    const to=Math.abs(p.creek)+p.waterWidth+2.15;
    const base=ground(station-1.9,side*from),tip=ground(station+2.3,side*to);
    const radius=high?.66:.54,points=[],radii=[],rows=[];
    const salt=Math.floor(r()*100000);
    const bow=Math.max(0,p.y+3.83-mix(base.y,tip.y,.4));
    for(let i=0;i<=32;i++){
      const t=i/32,d=mix(from,to,t),s=station+mix(-1.9,2.3,t)+.34*sin(t*7);
      const at=route.sample(s),q=route.at(at,side*d);
      const h=mix(base.y,tip.y,t)+.085+.13*sin(t*5)+.047*sin(t*16);
      const arc=h+bow*sin(PI*t);
      const y=high?mix(arc,Math.max(arc,at.y+3.49),1-smooth(1.52,4.8,Math.abs(d))):
        mix(h,Math.max(h,at.wetY+.39+.24*sin(PI*t)),smooth(0,.15,t)*smooth(0,.15,1-t));
      const rad=radius*(1-.54*t+.31*Math.exp(-t*18)+.04*cos(t*26));
      points.push(new T.Vector3(q.x,y,q.z));radii.push(rad);rows.push({s,d:side*d});
      if(y-ground(s,side*d).y<1.82+rad)blocks.push({x:q.x,z:q.z,r:rad});
    }
    limb(b,points,radii,24,salt,true,true);
    // Buttress the heel among exposed roots, and attach broken stubs along the bole.
    for(let k=0;k<9;k++){
      const a=k*2.4,s=rows[0].s+1.72*cos(a),d=side*(from+(high?1.35:.48)*sin(a));
      const root=ground(s,d);root.y-=.14;
      const shoulder=points[1].clone().lerp(root,.53);shoulder.y+=.25+.31*r();
      const elbow=points[1].clone().lerp(shoulder,.73);elbow.y+=.06;
      const bend=shoulder.clone().lerp(root,.6);bend.y+=.08;
      limb(b,[points[1],elbow,shoulder,bend,root],[.28,.19,.15,.108,.025],8,salt+k);
    }
    yield;
    for(let j=0;j<9;j++){
      const k=3+Math.floor((j+r())*3),a=points[k],row=rows[k],sign=j%2?1:-1;
      const reach=.20+r()**2*1.56,twig=.078+.15*r();
      const along=new T.Vector3(sin(p.yaw),0,-cos(p.yaw));
      const axis=points[k+1].clone().sub(points[k]).normalize();
      const bent=a.clone().addScaledVector(along,sign*(radii[k]+.11)).addScaledVector(axis,.21+.32*r());
      bent.y+=(r()-.32)*.82;
      const end=bent.clone().addScaledVector(along,sign*reach).addScaledVector(axis,.11+.7*r());
      end.y+=.07+.76*r();
      const knuckle=bent.clone().lerp(end,.49).addScaledVector(axis,.18);knuckle.y+=.15*r();
      limb(b,[a,bent,knuckle,end],[twig*1.25,twig*.77,twig*.58,twig*.38],10,salt+j,true);
      if(j%3===1||reach>.9){
        const fork=knuckle.clone().addScaledVector(axis,-.35);fork.y+=.38;fork.z+=.16;
        limb(b,[knuckle,fork,fork.clone().add(new T.Vector3(.09,.29,-.12))],[.071,.042,.018],6,salt+j,true);
      }
      if(j%3!==0){
        const sc=.42+.43*r();
        plant('fern'+j%3,row.s,row.d,[sc,sc,sc],r()*6.28,.89,0,.33*sign,a.y+radii[k]*.91);
      }
    }
  }

  function* roots(b,route,sec,r,ground,tree,plant){
    const start=sec.i*route.length;
    const fit=s=>clamp(s,start+.08,start+route.length-.08);
    for(let k=0;k<5;k++){
      const s=start+2.95+k*4.94+(r()-.5)*1.61,side=(k+sec.i)%2?1:-1;
      const d=side*(1.92+.91*r()),scale=1.28+.55*r(),salt=Math.floor(r()*10000);
      const angle=-route.sample(s).yaw+(side<0?PI:0)+(r()-.5)*.48;
      tree(s,d,scale,angle,1,-.08,true);
      for(let j=0;j<10;j++){
        const a=(j+.46*r())*.2*PI,reach=2.14+2.57*r(),wide=scale*(.16+.109*r());
        const pts=[],radii=[],sites=[];
        for(let i=0;i<=15;i++){
          const t=i/15,u=fit(s+sin(a)*reach*t+.22*t*sin(9*t+j));
          const p=route.sample(u),edge=p.width+.085+.095*cos(t*7+k);
          const v=side*Math.max(edge,Math.abs(d)+t*reach*cos(a)+.28*t*sin(8*t+k));
          const pos=ground(u,v),rad=wide*(1-t)**1.21+.012;
          const buttress=scale*(.71+.42*cos(a*3)**2)*(1-smooth(0,.35,t));
          pos.y+=buttress+rad*(.27+.31*cos(t*11+j))-.123*smooth(.78,1,t);
          pts.push(pos);radii.push(rad);sites.push({u,v});
        }
        limb(b,pts,radii,10,salt+j);
        for(let fork=0;fork<2;fork++){
          const m=5+fork*4,base=sites[m],branch=[pts[m]],sizes=[radii[m]*.71];
          const turn=a+(fork?1:-1)*(.49+.54*r()),length=.92+1.23*r();
          for(let i=1;i<=7;i++){
            const t=i/7,u=fit(base.u+t*length*sin(turn)),p=route.sample(u);
            const v=side*Math.max(p.width+.04,Math.abs(base.v)+t*length*cos(turn)+.12*sin(t*6));
            const pos=ground(u,v);
            pos.y+=.053*(1-t)-.086*t**3;
            branch.push(pos);sizes.push(.009+sizes[0]*(1-t));
          }
          limb(b,branch,sizes,6,salt+j+fork);
        }
        if(j%3===0){
          const {u,v}=sites[10],sc=.44+.52*r();
          plant('fern'+k%3,u,v,[sc,sc,sc],r()*6.28,.86,.04);
        }
      }
      yield;
    }
  }
  Gorge.oldGrowth=function*(T,route,sec,seed,material,ground,tree,plant,blocks){
    const b=buffer(),r=random(sec.i,seed^0x4ac8);
    if(sec.key==='fallen')yield* fallen(T,b,route,sec,r,ground,plant,blocks);
    else yield* roots(b,route,sec,r,ground,tree,plant);
    const mesh=new T.Mesh(finish(T,b),material);
    mesh.name=sec.key==='fallen'?'苔覆倒木与断枝':'古树板根与细根';
    mesh.userData.owned=true;mesh.userData.category='乔木';mesh.userData.oldGrowth=true;
    mesh.castShadow=mesh.receiveShadow=true;
    return mesh;
  };
})();
