(() => {
  const {buffer,vertex,quad,finish,random,noise,smooth,mix}=Gorge;
  const {sin,cos,abs,PI}=Math;
  const round=x=>Math.sign(x)*abs(x)**.64;

  // Use trail coordinates even for the far ends of a block on a tight bend.
  // The palette darkens the buried foot and the vertical seams left by runoff.
  function put(b,route,p,d,y,light,moss){
    const q=route.at(p,d);
    return vertex(b,[q.x,y,q.z],[p.s*.43,y*.47],
      [light*(1-.29*moss),light*(1+.065*moss),light*(1-.25*moss)]);
  }
  function* boulders(b,route,sec,seed){
    const start=sec.i*route.length,r=random(sec.i,seed^0x6492);
    for(const side of [-1,1]){
      const count=(sec.i%2===0)===(side>0)?4:3;
      const high=Math.floor(r()*count);
      for(let i=0;i<count;i++){
        const station=start+route.length*(i+.5+side*.085+(r()-.5)*.37)/count;
        const root=route.sample(station),near=1.16+1.09*r()**2+.48*(1-root.giants);
        const radius=1.72+1.73*r(),span=2.14+1.67*r();
        const height=(i===high?6.7+r():1.85+3.63*r())*(.68+.32*root.giants);
        const lean=(r()-.5)*2.92,tilt=(r()-.5)*2.81,phase=6.28*r(),tone=.82+.27*r();
        const taper=.37+.52*r(),skew=(r()-.5)*1.35;
        const fracture=.27+.43*r(),n=24;
        let prev;
        for(let k=0;k<=14;k++){
          const ring=[],v=k/14,t=PI*(v-.5),rad=Math.max(0,cos(t))**taper;
          for(let j=0;j<n;j++){
            const a=2*PI*j/n,ac=round(cos(a)),as=round(sin(a));
            const facet=noise(ac*2.1+phase,as*2.1+v*.92,seed+71);
            const split=1-smooth(.01,.076,abs(v-fracture-.09*as+.05*ac));
            const rough=noise(4*ac+v*3,as*4.6+phase,seed+717);
            const extent=rad*(.79+.33*facet+.17*(rough-.5)-.14*split+.067*sin(a*3+phase));
            const s=station+(span*as+skew*ac)*extent+lean*(v-.5);
            const p=route.sample(s);
            const d=Math.max(p.width+.24,near+radius*(1+ac*extent)+tilt*(v-.5)*.65);
            const y=mix(root.y,p.y,.54)-1.69+(height+1.69)*(.5+.5*sin(t))
              +rad*(tilt*as*.72+.59*(rough-.5)+.60*(facet-.5)+.58*ac);
            const light=tone*(.61+.41*smooth(.12,.63,v)-.17*split+.18*(rough-.5));
            ring.push(put(b,route,p,side*d,y,light,smooth(.52,.94,v)*facet));
          }
          if(prev)for(let j=0;j<n;j++){
            const next=(j+1)%n;
            quad(b,prev[j],prev[next],ring[next],ring[j],side<0);
          }
          prev=ring;
        }
        yield;
      }
    }
  }

  // Continuous cross sections follow the grade. The foot, underside, lip and crown
  // are a single folded surface, so the underside also receives shadows and rain streaks.
  function* wall(b,route,sec,seed,side,shelf,ferns){
    const salt=seed+side*3217,start=sec.i*route.length,rows=route.length*4;
    // Neighbour rows contribute to boundary normals only. Keep them out of rendering and collisions.
    const first=sec.before.key===sec.key?-1:0,last=sec.after.key===sec.key?rows+1:rows;
    let prev;
    for(let i=first;i<=last;i++){
      if(i%20===0)yield;
      const s=start+i*.25,p=route.sample(s),zone=shelf?p.overhang:p.slot;
      const mass=noise(s*.148,2,salt),breaks=noise(s*.43,8,salt);
      // Set back the two mouths independently, with broken shoulders instead of a straight bevel.
      const z=zone+zone*(1-zone)*(.57*side+.64*(mass-.5));
      const top=11.5+4.6*mass+1.7*breaks+1.13*sin(s*.47+side);
      const foot=1.06+.59*mass+.25*breaks+(1-z)*(2.96+1.4*breaks);
      const ceiling=3.42+.91*mass+.26*sin(s*.83+side)+.24*breaks;
      const nose=foot-smooth(.46,1,z)*(2.19+1.52*breaks+.61*sin(.7*s));
      const gap=mix(foot+.89,.47+.28*mass+.25*breaks+.11*sin(s*1.13+side),smooth(.43,1,z));
      const profile=shelf?[
        [foot+.81,-1.6],[foot+.25,-.18],[foot+.10,.5],[foot+.46,1.58],
        [foot+.34,ceiling-.53],[foot+.12,ceiling-.16],[mix(foot,nose,.31),ceiling],
        [mix(foot,nose,.60),ceiling+.04],[mix(foot,nose,.82),ceiling-.09],
        [nose+.06,ceiling+.15],[nose-.14,ceiling+.53],[nose+.17,ceiling+1.46],
        [nose+.68,ceiling+2.18],[foot+.31,top*.72],[foot+.42,top*.87],
        [foot+1.22,top],[foot+2.47,top+.29],[foot+4.16,top*.84],[foot+6.7,-2]
      ]:[
        [foot+.64,-1.61],[foot+.12,-.28],[foot,.52],[foot+.06,1.47],
        [foot+.09,2.46],[foot+.08,3.4],[foot,4.55],[foot,5.39],
        [foot,top*.54],[foot,top*.60],[mix(foot,gap,.24),top*.66],
        [mix(foot,gap,.52),top*.73],[gap+.23,top*.81],[gap,top*.90],
        [gap+.14,top*.955],[gap+.64,top],[foot+1.7,top+.33],
        [foot+4.08,top*.78],[foot+6.7,-2]
      ];
      const row=[];
      for(let j=0;j<profile.length;j++){
        let [d,h]=profile[j];
        const y=p.y+h,vein=noise(s*.76+.145*y,y*.31,salt+5);
        const crag=noise(s*1.84-.24*y,y*1.31,salt+17);
        const seam=1-smooth(.012,.067,abs(vein-.49));
        const runoff=noise(s*1.8+.13*y,y*.09,salt+9);
        const fold=noise(s*.25+.18*y,y*.22,salt+301);
        d+=.58*(vein-.5)+.31*(crag-.5)+.15*seam;
        if(!shelf)d+=1.23*(fold-.5)+.27*sin(.54*s-.59*y+side);
        if(shelf&&j>=4&&j<=11){
          h+=.61*(noise(s*.57+d*.48,d*.86,salt+87)-.5)+.19*sin(.96*s+d*1.7);
        }
        h=-1.5+z*(h+1.5+.38*(crag-.5)+.26*(vein-.5));
        // Preserve both the shoulder and a clear envelope above the highest tread.
        d=mix(Math.max(d,p.width+.24),d,smooth(2.84,3.27,h));
        if(!shelf)d=Math.max(d,.37);
        const lip=shelf&&j>=5&&j<=9;
        const light=(.69+.26*runoff+.18*crag-.18*seam)*(lip?.67:1)*(.74+.26*smooth(-.1,1.6,h));
        const moss=smooth(.43,.82,runoff)*(.31+.69*smooth(0,.8,vein));
        row.push(put(b,route,p,side*d,p.y+h,light,moss));
        // Root small clusters in the actual seam vertices, including the outside of the lip.
        if(z>.78 && i>=0 && i<rows && (shelf?j===10||j===3:j>=3&&j<=9)
            && runoff>.49 && crag>.42 && Gorge.hash(i,j,salt+sec.i)<(shelf?.24:.056)){
          ferns.push({s,d:side*d,y:p.y+h,side});
        }
      }
      if(prev){
        const faces=i>0&&i<=rows?b:b.neighbours;
        for(let k=1;k<row.length;k++)quad(faces,prev[k-1],row[k-1],row[k],prev[k],side>0);
      }
      prev=row;
    }
  }
  Gorge.canyon=function*(T,route,sec,seed,material){
    const b=buffer(),ferns=[];
    b.neighbours={idx:[]};
    if(sec.key==='giants')yield* boulders(b,route,sec,seed);
    else if(sec.key==='portal'||sec.key==='cavern')yield* Gorge.karst(b,route,sec,seed,ferns);
    else if(sec.key==='overhang')yield* wall(b,route,sec,seed,-sec.left,true,ferns);
    else if(sec.key==='slot')for(const side of [-1,1])yield* wall(b,route,sec,seed,side,false,ferns);
    else if(sec.biome==='summit')yield* Gorge.ravine(b,route,sec,seed,ferns);
    else return null;
    const count=b.idx.length;
    b.idx.push(...b.neighbours.idx);
    const geometry=finish(T,b);
    if(b.neighbours.idx.length)geometry.setIndex(b.idx.slice(0,count));
    const mesh=new T.Mesh(geometry,material);
    mesh.userData.ferns=ferns;
    mesh.name=Gorge.routeNames[sec.key];
    mesh.geometry.userData.rockStrip=6*2;
    mesh.userData.category='山石';mesh.userData.owned=true;
    mesh.castShadow=mesh.receiveShadow=true;
    return mesh;
  };
})();
