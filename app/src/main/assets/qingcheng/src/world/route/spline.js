(() => {
  const {hash,random,mix,clamp,smooth}=Gorge;
  const length=26, spacing=.5, count=length/spacing;
  const behind=3, ahead=3, firstPlayable=-2;
  const dropWeights=[.31,.33,.36];
  const templates={
    stream:{curve:.063},arch:{curve:.057},bend:{curve:.068},shelf:{curve:.061,type:'board'},
    steps:{curve:.029},crossing:{curve:.024,type:'pool'},
    mossSteps:{curve:.041},bambooWalk:{curve:.054},woodland:{curve:.064},
    giants:{curve:.051},overhang:{curve:.055},slot:{curve:.028},
    shoal:{curve:.047},ford:{curve:.028,type:'ford'},tarn:{curve:.052},
    fallen:{curve:.04},roots:{curve:.046},vista:{curve:.039},
    portal:{curve:.047},cavern:{curve:.044},cataract:{curve:.039},
    cliffStairs:{curve:.034},knifeRidge:{curve:.043},
    ropeBridge:{curve:0,span:{inset:.1,sag:1.32,approach:4,bays:16,planksPerBay:8}}
  };
  function createRoute(seed){
    const sections=[], startIndex=firstPlayable-behind;
    const itinerary=Gorge.itinerary(seed),isSample=Gorge.isSampleSeed(seed);
    let tail={x:0,y:0,z:0,yaw:0};
    let side=hash(0,17,seed)<.5?-1:1;
    // Extend downhill from the old origin without advancing the seeded route generator.
    let approach={...tail,pitch:0};
    for(let i=firstPlayable-1;i>=startIndex;i--){
      const phase=hash(i,11,seed)*2*Math.PI,points=[];
      points[count]=approach;
      for(let j=count-1;j>=0;j--){
        const bell=Math.sin(Math.PI*j/count),pitch=.10*bell;
        const yaw=.24*Math.cos(phase)*bell*bell,step=spacing*Math.cos(pitch);
        approach={x:approach.x-step*Math.sin(yaw),y:approach.y-spacing*Math.sin(pitch),
          z:approach.z+step*Math.cos(yaw),yaw,pitch};
        points[j]=approach;
      }
      sections.unshift({i,type:'path',...itinerary.get(i),phase,left:side,right:side,points,
        wetStart:points[0].y-1.23,wetEnd:points[count].y-1.23});
    }
    // Keep a small contiguous window for hot samples and binary search.
    // Checkpoints contain the start pose and generator state, never meshes,
    // treads or arrays of spline samples. The origin is always recoverable.
    const approachSections=sections.slice(),checkpoints=[];
    const cacheSize=64,checkpointStride=32,maxCheckpoints=128;
    let next=firstPlayable,furthest=next-1;
    function checkpoint(){
      return {i:next,tail,side,plan:itinerary.snapshot(next)};
    }
    const origin=checkpoint();
    function restore(mark){
      next=mark.i;tail=mark.tail;side=mark.side;
      itinerary.restore(mark.plan);
      sections.length=0;
      if(mark===origin)sections.push(...approachSections);
    }
    function append(){
      if(next>=0&&next%checkpointStride===0&&next>(checkpoints.at(-1)?.i??-1)){
        checkpoints.push(checkpoint());
        if(checkpoints.length>maxCheckpoints)checkpoints.shift();
      }
      const i=next++,r=random(i,seed);
      furthest=Math.max(i,furthest);
      const spec=itinerary.get(i),{key,rise}=spec;
      const tpl=templates[key],phase=r()*6.28;
      const sign=(Math.abs(tail.yaw)>.5?-Math.sign(tail.yaw):r()<.5?-1:1),amp=tpl.curve*(.75+.48*r());
      const chicane=r()<.26;
      // Use the absolute section index even across rounds. Vary where the
      // bend tightens, preserving both end tangents and straight bridge spans.
      const turnShift=isSample||tpl.span?0:(r()-.5)*.18;
      const sec={i,type:tpl.type||'path',...spec,phase,left:side,right:tpl.type==='pool'||key==='ford'?-side:side,points:[],
        before:itinerary.get(i-1),after:itinerary.get(i+1),
        wetStart:tail.y+itinerary.waterOffset(i),wetEnd:tail.y+rise+itinerary.waterOffset(i+1)};
      side=sec.right;
      if(tpl.span)sec.span=tpl.span;
      if(spec.biome==='summit'&&sec.before.key!==key){
        const center=(sec.span?.61:key==='knifeRidge'?.46:.40)+.022*Math.sin(phase);
        sec.sideFall={center,station:(i+center)*length,side:sec.left,
          height:(sec.span?10.3:key==='knifeRidge'?6.9:9.2)+.68*Math.cos(phase),
          width:sec.span?4.1:key==='knifeRidge'?2.85:3.65,
          levels:sec.span?[1,.56,.34,0]:key==='knifeRidge'?[1,.74,.42,0]:[1,.67,.29,0],
          bend:(sec.span?-.94:key==='knifeRidge'?.94:.32)+.06*Math.sin(phase)};
      }
      // Separate the rock sills far enough to leave a receiving pool below each one.
      if(key==='cataract')sec.drops=[7.4+.56*Math.sin(phase),14.5+.53*Math.cos(phase),21.45-.47*Math.sin(phase)];
      // Integrate a smooth grade with shared end tangents, preserving the exact planned rise.
      const start=itinerary.joint(i),end=itinerary.joint(i+1);
      const landing=.48+.1*Math.sin(phase);
      function shape(t){
        const grade=smooth(0,.16,t)*smooth(0,.16,1-t),distance=Math.abs(t-landing);
        if(key==='cliffStairs')return grade*mix(.09,1,smooth(.022,.071,distance));
        if(key==='knifeRidge')return grade*(1+.45*Math.cos(2*Math.PI*(t-.28)));
        if(key==='slot')return grade*mix(.055,1,smooth(.026,.079,distance));
        if(key==='mossSteps'||key==='roots')return grade*mix(.16,1,smooth(.032,.097,distance));
        return grade;
      }
      const edge=t=>start*(1-smooth(0,.16,t))+end*(1-smooth(0,.16,1-t));
      let weight=0,ends=0;
      for(let j=0;j<count;j++){const t=(j+.5)/count;weight+=shape(t);ends+=edge(t);}
      const scale=(rise*count-ends)/weight;
      const pitchAt=t=>Math.asin((edge(t)+scale*shape(t))/length);
      let {x,y,z,yaw}=tail;
      for(let j=0;j<=count;j++){
        const u=j/count,turn=u+turnShift*Math.sin(u*Math.PI);
        const bell=Math.sin(turn*Math.PI),gate=smooth(0,.13,u)*smooth(0,.13,1-u);
        const pitch=pitchAt(u),curv=sign*amp*gate*bell*(chicane?Math.sin(turn*2*Math.PI):1);
        sec.points.push({x,y,z,yaw,pitch});
        if(j<count){const a=pitchAt((j+.5)/count);yaw=clamp(yaw+curv*spacing,-.75,.75);x+=Math.sin(yaw)*Math.cos(a)*spacing;
          z-=Math.cos(yaw)*Math.cos(a)*spacing;y+=Math.sin(a)*spacing;}
      }
      if(sec.sideFall){
        const head=sec.wetEnd-sec.wetStart;
        const landingY=sec.points[11].y-1.7;
        sec.sideFall.level=sec.span?Math.min(.48,.22/head):clamp((landingY-sec.wetStart)/head,.065,.45);
      }
      tail={x,y,z,yaw};sections.push(sec);
      if(sections.length>cacheSize)sections.splice(0,16);
    }
    function segment(i){
      i=Math.max(startIndex,i);
      if(i<sections[0].i||i>=next+cacheSize){
        // Leave room behind the requested segment for terrain and shadow samples.
        let mark=origin;
        for(let j=checkpoints.length-1;j>=0;j--){
          if(checkpoints[j].i<=i-12){mark=checkpoints[j];break;}
        }
        if(i<sections[0].i||mark.i>next)restore(mark);
      }
      while(next<=i)append();
      return sections[i-sections[0].i];
    }
    function sample(s){
      s=Math.max(startIndex*length,s);
      const i=Math.floor(s/length),sec=segment(i),t=s/length-i,j=Math.min(count-1,Math.floor(t*count)),f=t*count-j;
      const a=sec.points[j],b=sec.points[j+1];
      const x=mix(a.x,b.x,f),y=mix(a.y,b.y,f),z=mix(a.z,b.z,f),yaw=mix(a.yaw,b.yaw,f);
      let lip=.49+.14*Math.sin(sec.phase);
      const head=sec.wetEnd-sec.wetStart,cascade=sec.hasWater && head>.75 && sec.key!=='shoal' && !sec.sideFall;
      const progress=sec.rise>.5?(y-sec.points[0].y)/(sec.points[count].y-sec.points[0].y):t;
      const spill=cascade?Math.min(.48,.96/head):0;
      let waterProgress=mix(progress,smooth(lip,lip+.075,t),spill);
      if(sec.sideFall){
        // The lateral fall lands in a level basin. Fit the remaining rise into
        // rapids upstream without changing the trail or either water joint.
        lip=sec.sideFall.center;
        const low=sec.sideFall.level;
        const upstream=clamp((t-lip-.112)/(1-lip-.112));
        const rapids=.32*smooth(0,.31,upstream)+.39*smooth(.29,.66,upstream)+.29*smooth(.64,1,upstream);
        waterProgress=low*smooth(0,lip-.112,t)+(1-low)*rapids;
      }
      if(sec.drops){
        let stepped=0;
        const local=t*length;
        lip=sec.drops[0]/length;
        for(let k=0;k<3;k++){
          const toe=sec.drops[k];
          if(local>=toe-1.8)lip=toe/length;
          stepped+=smooth(toe,toe+1.95,local)*dropWeights[k];
        }
        waterProgress=mix(progress,stepped,.78);
      }
      const wetY=mix(sec.wetStart,sec.wetEnd,waterProgress);
      const envelope=Math.sin(Math.PI*t)**2,side=mix(sec.left,sec.right,smooth(.19,.84,t));
      const enter=smooth(0,.26,t),leave=smooth(0,.26,1-t);
      const zone=(sec.before?.key===sec.key?1:enter)*(sec.after?.key===sec.key?1:leave);
      const channel=sec.hasWater?(sec.before?.hasWater===false?enter:1)*(sec.after?.hasWater===false?leave:1):0;
      const grove=sec.key==='bambooWalk'?zone:0,forest=sec.key==='woodland'?zone:0;
      const slot=sec.key==='slot'?zone:0,giants=sec.key==='giants'?zone:0,overhang=sec.key==='overhang'?zone:0;
      const shoal=sec.key==='shoal'?zone:0,tarn=sec.key==='tarn'?zone:0;
      const ford=sec.key==='ford'?smooth(0,.24,t)*smooth(0,.24,1-t):0;
      const fallen=sec.key==='fallen'?zone:0,roots=sec.key==='roots'?zone:0;
      const cavern=sec.key==='cavern'?smooth(.085,.34,t)*smooth(.085,.34,1-t):0;
      const cataract=sec.drops?enter*leave:0;
      const highland=sec.biome==='summit'?(sec.before.biome==='summit'?1:enter)*(sec.after.biome==='summit'?1:leave):0;
      const cliff=sec.key==='cliffStairs'?zone:0,ridge=sec.key==='knifeRidge'?zone:0;
      const vista=sec.key==='vista'?(sec.before.key==='vista'?1:smooth(0,.49,t))*
        (sec.after.key==='vista'?1:smooth(0,.49,1-t)):0;
      const stairs=sec.key==='mossSteps'?zone:.65*slot+.46*giants+.94*roots+.52*cataract+.48*cavern+.88*cliff+.77*ridge+(sec.key==='portal'?.69*zone:0);
      const retreat=grove*4.2+forest*(4.2+envelope*(sec.slope==='down'?-2.1:2.2));
      let waterWidth=2.82+envelope*(sec.type==='pool'?1.62:.38)+shoal*1.47+tarn*2.62+ford*.68-1.23*cavern-.63*cataract;
      let creek=side*(5.5+retreat+envelope*(1.24*Math.sin(t*6.28+sec.phase)-(sec.type==='board'?1.2:0)));
      if(shoal||tarn)creek=mix(creek,side*(waterWidth+1.33+.38*Math.sin(t*8+sec.phase)),shoal+tarn);
      if(ford)creek=sec.left*5.5*(1-2*smooth(.015,.985,t));
      if(cavern||cataract)creek=mix(creek,side*(waterWidth+1.19+.14*Math.sin(t*10+sec.phase)),cavern+cataract);
      const stoneWidth=.91+.11*Math.sin(6*t+sec.phase)*envelope-.09*stairs-.07*grove-.21*slot-.055*giants-.12*shoal-.12*cliff-.22*ridge;
      let width=mix(stoneWidth,.405,ford);
      // Dip the trail locally without moving either shared endpoint or the water surface.
      let trailY=mix(y,wetY+.116,ford)-.72*shoal-.43*tarn-.47*cavern;
      let board=sec.type==='board'?smooth(.03,.14,t)*(1-smooth(.85,.97,t)):0,chasm=0;
      if(sec.span){
        const {inset,sag}=sec.span,u=clamp((t-inset)/(1-2*inset));
        width=mix(stoneWidth,.69,smooth(0,inset,Math.min(t,1-t)));
        trailY-=sag*4*u*(1-u);
        board=Number(u>0&&u<1);
        chasm=smooth(0,.23,u)*smooth(0,.23,1-u);
      }
      if(highland){
        // A wider pool runs beneath the suspended deck. Its far bank stays
        // continuous with the wooded wall beside the two flights of stairs.
        const basin=sec.sideFall?1-smooth(.1,.26,Math.abs(t-lip)):0;
        const shore=7.36+.54*Math.sin(s*.48)*(1-basin);
        waterWidth=mix(waterWidth,2.48+.48*basin+2.52*chasm,highland);
        creek=mix(creek,sec.left*(shore-waterWidth),highland);
      }
      return {s,x,y:trailY,z,yaw,i,t,sec,wetY,channel,cascade,grove,forest,stairs,slot,giants,overhang,shoal,ford,tarn,fallen,roots,vista,cavern,cataract,
        highland,cliff,ridge,chasm,fallDistance:(t-lip)*length,creek,waterWidth,width,board,bridge:sec.type==='pool'&&Math.abs(creek)<waterWidth+1.15};
    }
    function at(p,d){const v=1-smooth(9,32,Math.abs(d));return {x:p.x+d*mix(1,Math.cos(p.yaw),v),z:p.z+d*Math.sin(p.yaw)*v};}
    function locate(x,z){
      // A bookmark search can move the cache away from the camera. Trail Z
      // decreases monotonically, so recover the surrounding block by depth.
      if((sections[0].i>startIndex&&z>sections[0].points[0].z)||(next<=furthest&&z<tail.z)){
        let mark=origin;
        for(let j=checkpoints.length-1;j>=0;j--){
          if(checkpoints[j].tail.z>=z+8*length){mark=checkpoints[j];break;}
        }
        if(z>sections[0].points[0].z||mark.i>next)restore(mark);
        while(next<=furthest&&(!sections.length||tail.z>z))append();
      }
      let lo=0,hi=sections.length-1;
      while(lo<hi){const m=(lo+hi)>>1;if(sections[m].points[count].z>z)lo=m+1;else hi=m;}
      const sec=sections[lo];let j=0,k=count;
      while(k-j>1){const m=(j+k)>>1;if(sec.points[m].z>z)j=m;else k=m;}
      let s=sec.i*length+j*spacing;
      for(let n=0;n<3;n++){const p=sample(s);s+=clamp((x-p.x)*Math.sin(p.yaw)-(z-p.z)*Math.cos(p.yaw),-12,12);}
      const p=sample(Math.max(startIndex*length,s));
      return {p,d:(x-p.x)*Math.cos(p.yaw)+(z-p.z)*Math.sin(p.yaw)};
    }
    segment(ahead);
    return {seed,length,segment,sample,at,locate,sections,behind,ahead,firstPlayable,
      get furthest(){return furthest;}};
  }
  Gorge.createRoute=createRoute;
})();
