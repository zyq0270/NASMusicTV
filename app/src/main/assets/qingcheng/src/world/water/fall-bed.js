(() => {
  const {mix,smooth,clamp,noise,random}=Gorge;
  const samples=96;
  function interpolate(values,u){
    const x=clamp(u)*samples,i=Math.min(samples-1,Math.floor(x));
    return mix(values[i],values[i+1],x-i);
  }
  const mound=(u,center,radius)=>Math.exp(-(((u-center)/radius)**2));
  Gorge.fallBed=function(route,profile,sec){
    const mid=(sec.i+.5)*route.length,toe=mid-route.sample(mid).fallDistance;
    if(sec.drops){
      const stages=sec.drops.map((local,k)=>makeBed(route,profile,sec,sec.i*route.length+local,k+1));
      return {...stages[1],stages};
    }
    if(!route.sample(mid).cascade){
      return {quiet:true,tongues:[],crest:()=>toe,lane:()=>0,reach:()=>0,
        surface:s=>route.sample(s).wetY,point(s,u,y){
          const p=route.sample(s),q=route.at(p,p.creek+(2*u-1)*(p.waterWidth+.65));
          return [q.x,y,q.z];
        }};
    }
    return makeBed(route,profile,sec,toe,0);
  };
  function makeBed(route,profile,sec,toe,stage){
    const poolStart=toe+3.2;
    const low=route.sample(toe-.65).wetY+.10,high=route.sample(toe+2.25).wetY+.035;
    const seed=Math.round(sec.phase*10000)^sec.i^(stage*9211);
    const r=random(sec.i,seed),mirror=r()<.5;
    const main=.31+.13*r(),shoulder=.64+.09*r(),pier=.48+.12*r();
    const breadth=(stage?.235:.19)+.09*r(),slot=(stage?.11:.073)+.055*r(),ridgeWidth=.043+.034*r();
    const flightTime=Math.sqrt(2*(high-low)/9.81);
    const heads=new Float32Array(samples+1),lips=new Float32Array(samples+1),runs=new Float32Array(samples+1);
    const tongues=[];
    let start;
    for(let k=0;k<=samples;k++){
      const u=k/samples,v=mirror?1-u:u;
      // Water in the upstream pool is level. The varying rock elevation determines where it spills.
      const head=-.045+.225*mound(v,main,breadth)+(stage?.21:.15)*mound(v,shoulder,slot)
        -(stage?.21+.10*noise(stage,8,seed):.085)*mound(v,pier,ridgeWidth)
        +(stage?.079:.045)*(noise(v*14,1.2,seed)-.5);
      heads[k]=head;
      lips[k]=toe+1.08+.83*(noise(u*4.6,2.1,seed)-.5)+.28*(noise(u*15,5.2,seed)-.5)
        +.34*mound(v,pier,ridgeWidth);
      runs[k]=flightTime*(.57+Math.sqrt(2*9.81*Math.max(0,head)));
      if(head>0 && start===undefined){
        start=k?(k-1+heads[k-1]/(heads[k-1]-head))/samples:0;
      }
      if(head<=0 && start!==undefined){
        const end=(k-1+heads[k-1]/(heads[k-1]-head))/samples;
        if(end-start>.014)tongues.push({a:start,b:end});
        start=undefined;
      }
    }
    if(start!==undefined)tongues.push({a:start,b:1});
    // The pool, stone lip and falling sheets meet at the same cross-stream samples.
    const rim=Array.from({length:samples+1},(_,k)=>k/samples);
    for(const tongue of tongues){
      const {a,b}=tongue;
      rim.push(a,b);
      for(let k=Math.floor(a*samples);k<b*samples;k++){
        const u=(k+.5)/samples;
        if(u>a&&u<b)rim.push(u);
      }
    }
    rim.sort((a,b)=>a-b);
    const columns=rim.filter((u,i)=>i===0||u-rim[i-1]>1e-6);
    for(const tongue of tongues){
      tongue.columns=columns.filter(u=>u>=tongue.a-1e-6&&u<=tongue.b+1e-6);
    }
    const head=u=>interpolate(heads,u),crest=u=>interpolate(lips,u),reach=u=>interpolate(runs,u);
    function lane(u){return clamp(head(u)/.14);}
    function point(s,u,y){
      const p=route.sample(s),d=p.creek+(2*u-1)*(p.waterWidth+.65),q=route.at(p,d);
      return [q.x,y,q.z];
    }
    function surface(s,u,upper){
      if(upper)return mix(high,route.sample(s).wetY,smooth(crest(u),poolStart,s));
      return mix(route.sample(s).wetY,low,smooth(toe-1.5,toe-.6,s));
    }
    return {stage,toe,poolStart,low,high,head,tongues,columns,lane,crest,reach,point,surface,flightTime,seed,phase:sec.phase+stage*1.36,
      wet(s,u,y){
        const p=route.sample(s),d=p.creek+(2*u-1)*(p.waterWidth+.65);
        return clamp((y-profile.heightAt(p,d))/.13);
      }};
  }

  // Reserve only flowing lanes, following each lip around bends and across the pool.
  Gorge.fallClearance=function(T,bed){
    if(!bed||bed.quiet)return ()=>true;
    if(bed.stages){
      const tests=bed.stages.map(stage=>Gorge.fallClearance(T,stage));
      return (geo,matrix)=>tests.every(test=>test(geo,matrix));
    }
    const bounds=new T.Box3(),bands=[],point=new T.Vector3();
    for(const {columns} of bed.tongues){
      let previous;
      for(const u of columns){
        const crest=bed.crest(u),run=bed.reach(u);
        const slice=new T.Box3();
        for(const distance of [-.30,0,run*.5,run,run+.26]){
          const y=distance<run ? bed.high : bed.low;
          slice.expandByPoint(point.fromArray(bed.point(crest-distance,u,y)));
        }
        if(previous){
          // Allow for the moving edge of the sheet and spray at the point of impact.
          const band=previous.union(slice).expandByScalar(.17);
          bands.push(band);
          bounds.union(band);
        }
        previous=slice;
      }
    }
    const rock=new T.Box3();
    return (geometry,matrix)=>{
      rock.copy(geometry.boundingBox).applyMatrix4(matrix);
      return !bounds.intersectsBox(rock)||!bands.some(band=>band.intersectsBox(rock));
    };
  };

  Gorge.fallSill=function(T,bed,stone){
    const rock=Gorge.buffer(),{point,crest,high,low,seed}=bed;
    for(const [k,u] of bed.columns.entries()){
      const c=crest(u),rim=high-bed.head(u);
      const erosion=noise(u*17,4.3,seed),block=noise(u*5.1,6.2,seed);
      // Recess the rock behind each sheet, including the thin margins where the throw is shortest.
      const spill=smooth(-.035,0,bed.head(u));
      const toe=mix(.19+.49*block,Math.min(.19+.49*block,bed.reach(u)*.55),spill);
      const profile=[[c-toe-.26,low-.45],[c-toe,low-.15+.06*erosion],
        [c-.09+.10*erosion,low+.08+.08*block-.23*spill],[c+.11-.14*block,mix(low,rim,.63)],
        [c-.075,rim-.075-.08*erosion],[c,rim],[c+.42,rim+.045*block],
        [c+1.15,high-.24]];
      // Ease the submerged back of a tall sill into the stream bed. A cut-off
      // shelf otherwise produces a sudden jump in optical depth looking downhill.
      if(bed.stage)profile.push([c+1.58,high-.43],[c+2.08,high-.81],[c+2.84,high-1.65]);
      profile.forEach(([s,y],i)=>{
        const tint=.57+.24*noise(u*13,i*.4,seed)-.14*bed.lane(u);
        const idx=Gorge.vertex(rock,point(s,u,y),[u*4,y*.7],[tint,tint*1.035,tint]);
        if(k&&i)Gorge.quad(rock,idx-profile.length-1,idx-1,idx,idx-profile.length);
      });
    }
    const sill=new T.Mesh(Gorge.finish(T,rock),stone);
    sill.geometry.userData.rockStrip=(bed.stage?10:7)*6;
    sill.name='溪床岩坎';sill.userData.category='山石';sill.userData.owned=true;
    sill.receiveShadow=sill.castShadow=true;
    return sill;
  };

  Gorge.fallMeshes=function(T,bed,water){
    const sheet=Gorge.buffer(),frames=[],impact=[];
    const {point,crest,reach,high,low,flightTime}=bed;
    for(const {a,b,columns} of bed.tongues){
      const cols=columns.length-1,rows=22;
      for(let j=0;j<=rows;j++)for(let k=0;k<=cols;k++){
        // Resolve the rapid change of direction where the sheet leaves the lip.
        const t=j/rows,age=t*(.68+.32*t),u=columns[k],side=clamp((u-a)/(b-a)),lane=bed.lane(u),s=crest(u)-reach(u)*age;
        const spread=.009*Math.sin(23*u+bed.phase)*Math.sin(Math.PI*age)*lane;
        const y=high-(high-low+.06)*age*age,pt=point(s,u+spread,y);
        const right=point(s,u+spread+.001,y),rx=right[0]-pt[0],rz=right[2]-pt[2],step=Math.hypot(rx,rz);
        const wet=bed.wet(s,u+spread,y);
        const idx=Gorge.vertex(sheet,pt,[side,age],[u*step*1000,wet,lane]);
        frames.push(rx/Math.max(step,1e-6),rz/Math.max(step,1e-6),flightTime,bed.phase);
        if(j&&k)Gorge.quad(sheet,idx-cols-2,idx-cols-1,idx,idx-1);
        if(j===rows&&k%4===2&&lane*wet>.12){
          const landed=point(s,u,low+.014),up=point(s+.1,u,low);
          const dx=landed[0]-up[0],dz=landed[2]-up[2],length=Math.max(.001,Math.hypot(dx,dz));
          impact.push({p:landed,dx:dx/length,dz:dz/length,flow:lane*wet,plunge:bed.stage?high-low:0});
        }
      }
    }
    return finishFall(T,water,sheet,frames,impact);
  };

  // Each pair is the left and right edge of a water tongue at one of
  // the four ledges. Preserve these edges across consecutive flights.
  const ribbons=[
    {flow:.54,edges:[[-.34,-.27],[-.44,-.32],[-.41,-.32],[-.49,-.31]]},
    {flow:1,edges:[[-.26,.06],[-.30,.12],[-.27,-.01],[-.29,.07]]},
    {flow:.91,edges:[[.07,.26],[.19,.33],[.025,.29],[.12,.37]]},
    {flow:.43,edges:[[.30,.34],[.37,.43],[.33,.40],[.39,.46]]}
  ];
  Gorge.bankCascade=function*(T,route,sec,water){
    const sheet=Gorge.buffer(),frames=[],impact=[],fall=sec.sideFall;
    const pool=route.sample(fall.station).wetY,{levels,bend}=fall;
    const drift=[.13*bend,.05*bend,-.075*bend,0];
    let phase=sec.phase;
    for(let k=0;k<levels.length-1;k++){
      const top=pool+fall.height*levels[k],bottom=pool+fall.height*levels[k+1];
      const drop=top-bottom,flight=Math.sqrt(2*drop/9.81),last=k===levels.length-2;
      for(const {edges,flow} of ribbons){
        const [a,b]=edges[k],[c,d]=edges[k+1];
        const cols=Math.max(6,Math.ceil(Math.max(b-a,d-c)*fall.width*19));
        const rows=19,first=k===0?-3:0;
        for(let j=first;j<=rows;j++){
          // Run the source back into the notch above the first projecting shelf.
          const t=Math.max(0,j/rows),age=t*(.68+.32*t),feed=Math.max(0,-j/3);
          const arc=Math.sin(Math.PI*age);
          for(let i=0;i<=cols;i++){
            const u=i/cols,across=mix(mix(a,b,u)+drift[k],mix(c,d,u)+drift[k+1],age);
            const x=fall.width*across+.035*arc*Math.sin(19*across+phase);
            const p=route.sample(fall.station+x);
            const lane=flow*(.78+.22*Math.sin(Math.PI*u));
            const reach=mix(Gorge.fallLip(fall,k,x),Gorge.fallLip(fall,k+1,x),age)
              +1.38*feed-.055-arc*(.08+.12*lane+.056*Math.sin(15*x+phase));
            const q=route.at(p,fall.side*reach);
            const y=top+.13*feed-(drop+(last?.055:0))*age*age;
            const idx=Gorge.vertex(sheet,[q.x,y,q.z],[u,age],[x,1,lane]);
            frames.push(Math.sin(p.yaw),-Math.cos(p.yaw),flight,phase);
            if(j>first&&i)Gorge.quad(sheet,idx-cols-2,idx-cols-1,idx,idx-1);
            if(j===rows&&i%2===1){
              impact.push({p:[q.x,bottom+.03,q.z],flow:lane,plunge:drop*(last?1:.46),
                dx:-fall.side*Math.cos(p.yaw),dz:-fall.side*Math.sin(p.yaw)});
            }
          }
        }
      }
      phase+=flight;
      yield;
    }
    return finishFall(T,water,sheet,frames,impact);
  };
  function finishFall(T,water,sheet,frames,impact){
    const geom=Gorge.finish(T,sheet);
    geom.setAttribute('fallFrame',new T.Float32BufferAttribute(frames,4));
    const falling=new T.Mesh(geom,water.userData.curtain);
    falling.name='跌水水幕';
    falling.userData.omit=true;falling.renderOrder=1;
    return [falling,Gorge.spray(T,impact,water.userData.spray)];
  }
})();
