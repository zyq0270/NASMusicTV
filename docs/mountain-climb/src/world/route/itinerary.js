(() => {
  const {random}=Gorge;
  const names={stream:'溪边小径',bend:'弯道',arch:'上坡弯道',steps:'石阶',shelf:'木栈道',crossing:'跨溪石桥',
    mossSteps:'青苔石阶',bambooWalk:'竹林幽径',woodland:'林间缓坡',
    giants:'巨石夹道',overhang:'崖下穿行',slot:'一线天',
    shoal:'碎石浅滩',ford:'溪中汀步',tarn:'幽潭',
    fallen:'古树横卧',roots:'盘根古道',vista:'山谷豁口',
    portal:'天然石门',cavern:'溶洞暗溪',cataract:'临瀑小径',
    cliffStairs:'挂壁天梯',ropeBridge:'云谷吊桥',knifeRidge:'刀背岭'};
  const tourSeed=1901,canyonSeed=1902,waterSeed=1903,woodsSeed=1904,karstSeed=1905,heightsSeed=1906;
  const tour=[
    ['mossSteps',4.85],['mossSteps',5.35],['bambooWalk',.28],['bambooWalk',.15],['bambooWalk',2.8],
    ['arch',3.25],['mossSteps',4.65],['woodland',.24],['woodland',-2.15],['woodland',.18]
  ];
  const canyonTour=[
    ['giants',4.8],['giants',6.8],['overhang',.26],['stream',.16],['overhang',3.9],
    ['slot',10.9],['slot',8.9],['woodland',.18],['woodland',-2.15],['stream',.22]
  ];
  const waterTour=[
    ['shoal',2.16],['ford',.18],['tarn',.16],['overhang',3.48],['mossSteps',4.1],
    ['woodland',.18],['woodland',-1.7],['woodland',.18],['giants',4.6],['slot',8.85]
  ];
  const woodsTour=[
    ['fallen',3.35],['fallen',.22],['roots',5.3],['roots',6.8],['vista',.21],
    ['vista',-1.76],['woodland',.18],['bambooWalk',3.2],['mossSteps',4.9],['tarn',.12]
  ];
  const karstTour=[
    ['portal',4.05],['giants',4.7],['cavern',.2],['shoal',.22],['cataract',6.65],
    ['cataract',7.25],['tarn',.15],['woodland',.2],['vista',-1.6],['roots',5.1]
  ];
  const heightsTour=[
    ['cliffStairs',13.6,'summit'],['cliffStairs',12.7,'summit'],['ropeBridge',.22,'summit'],
    ['knifeRidge',8.65,'summit'],['knifeRidge',6.4,'summit'],['vista',.16,'forest'],
    ['woodland',-1.8,'forest'],['woodland',.18,'forest'],['mossSteps',4.85,'forest'],['bambooWalk',.22,'bamboo']
  ];
  const samples=new Map([[tourSeed,tour],[canyonSeed,canyonTour],[waterSeed,waterTour],[woodsSeed,woodsTour],
    [karstSeed,karstTour],[heightsSeed,heightsTour]]);
  const slope=rise=>rise>.5?'up':rise<-.5?'down':'level';
  function section(key,rise,biome){
    return {key,rise,biome,hasWater:biome==='brook'||biome==='ravine'||biome==='summit',slope:slope(rise)};
  }
  function baseRise(r,up,down){
    return down?-1.25-r()*1.45:up?2.15+r()*1.8:.06+.36*r();
  }
  function shuffle(items,r,first=0){
    for(let i=items.length-1;i>first;i--){
      const j=first+Math.floor(r()*(i-first+1));
      [items[i],items[j]]=[items[j],items[i]];
    }
    return items;
  }
  // Each round covers all 24 trails once. Keep a group's landmarks together
  // and redraw their grades independently of the order of the groups.
  function appendRound(plan,start,seed){
    const order=random(start,seed^0x8147),r=random(start,seed^0x49f3);
    const first=start===0;
    const [flatA,flatB,flatC]=shuffle(['shelf','stream','crossing'],order,first?1:0);
    const [upA,upB]=shuffle(['arch','steps'],order);
    const reach=(key,biome,low,high)=>section(key,low+(high-low)*r(),biome);
    // The first climb must absorb the descent and the creek's minimum grade
    // even when a shallow ford and pool immediately precede this group.
    const flat=key=>reach(key,'brook',.14,.42);
    const groups=[
      [flat(flatA),reach(upA,'brook',2.75,3.95),flat(flatB),
        reach('bend','brook',-2.4,-1.25),flat(flatC),reach(upB,'brook',2.15,3.95)],
      [reach('mossSteps','ravine',4.2,5.75),reach('bambooWalk','bamboo',.12,.4),
        r()<.45?reach('woodland','forest',-2.15,-1.25):reach('woodland','forest',.16,.45)],
      [reach('giants','gorge',4.3,7.1),reach('overhang','ravine',.14,.4),reach('slot','gorge',8.5,11.2)],
      [reach('shoal','brook',1.65,2.3),reach('ford','brook',.15,.32),reach('tarn','brook',.15,.38)],
      [reach('fallen','ravine',2.15,3.95),reach('roots','forest',4.15,7.1),
        r()<.45?reach('vista','forest',-1.9,-1.15):reach('vista','forest',.14,.4)],
      [reach('portal','gorge',3.2,4.4),reach('cavern','ravine',.15,.38),reach('cataract','ravine',5.9,7.45)],
      [reach('cliffStairs','summit',12,14),reach('ropeBridge','summit',.15,.32),reach('knifeRidge','summit',6.3,9.4)]
    ];
    shuffle(groups,order,first?1:0);
    const previous=plan.at(-1)?.key;
    if(groups[0].some(stop=>stop.key===previous)){
      const j=1+Math.floor(order()*(groups.length-1));
      [groups[0],groups[j]]=[groups[j],groups[0]];
    }
    for(const group of groups)plan.push(...group);
  }
  // Fit a high crossing to an existing climb and its level landing. Use a separate
  // random stream so the surrounding itinerary keeps its original rhythm.
  function highPass(plan,landing,r){
    const stairs=()=>section('cliffStairs',12+2*r(),'summit');
    const ridge=()=>section('knifeRidge',6.3+3.1*r(),'summit');
    const pair=plan[landing-2].slope==='up'&&r()<.52;
    if(pair)plan[landing-2]=stairs();
    plan[landing-1]=pair||r()<.46?ridge():stairs();
    if(!pair||r()<.55)plan[landing]=section('ropeBridge',plan[landing].rise,'summit');
  }
  function itinerary(seed){
    let plan=[],base=0,region=-1,remaining=0;
    const habitats=['ravine','bamboo','forest','brook','gorge'];
    // Keep the original reference and the six legacy bookmarks (last one at 94).
    const referenceEnd=seed===tourSeed?100:0;
    const sample=samples.get(seed);
    // Preserve the seeded ten-section debug tours and their legacy bookmarks.
    function appendSample(i){
      const r=random(i,seed^0x8147);
      // Two climbs per ten reaches. Vary both the length and position of their landings.
      const first=[2,3,2,4,3][Math.floor(5*r())],rest=r()<.52?1:2;
      // The short descent can separate the climbs or follow both. Leave a level section on each side.
      const between=r()<.43,descent=between?first+1:(rest===2||r()<.5?8:7);
      const gap=between?3:rest;
      for(let j=0;j<10;j++){
        const id=i+j;
        if(!remaining){
          const n=i<referenceEnd?4:habitats.length;
          region=region<0?Math.floor(r()*n):(region+1+Math.floor((n-1)*r()))%n;
          remaining=3+Math.floor(4*r());
        }
        remaining--;
        const fixed=sample[id];
        // Fully specified stops need no random candidate pool. Keep the original
        // random draws for older two-field tours so their later bookmarks stay stable.
        if(fixed?.[2]){
          plan.push(section(...fixed));
          continue;
        }
        let biome=habitats[region];
        if(fixed)biome=sample===tour ? (id===0?'ravine':id<5?'bamboo':id<8?'forest':'brook')
          : sample===karstTour ? (id<2?'gorge':id<7?'ravine':'forest')
          : sample===woodsTour ? (id<2?'ravine':id<7?'forest':id<9?'bamboo':'brook')
          : sample===waterTour ? (id<5?'brook':id<8?'forest':'gorge')
          : (id<2?'gorge':id<5?'ravine':id<7?'gorge':id===7?'forest':'brook');
        const up=j<first || (j>=first+gap && j<5+gap);
        const down=j===descent;
        const previous=plan.at(-1)?.key;
        const options=up ? {
          ravine:['mossSteps','arch','steps'],bamboo:['bambooWalk','bambooWalk','steps'],
          forest:['woodland','mossSteps','arch'],brook:['bend','steps','arch'],gorge:['giants','slot','giants','slot']
        } : {
          ravine:['stream','shelf','bend'],bamboo:['bambooWalk','bend','bambooWalk'],
          forest:['woodland','bend','woodland'],brook:['crossing','shelf','stream'],gorge:['giants','bend']
        };
        let pool=down?(biome==='bamboo'?['bambooWalk','bend']:['woodland','bend']):options[biome];
        if(id>=referenceEnd && biome==='ravine'&&!down)pool.push('overhang','overhang');
        if(!fixed && id>=referenceEnd && (biome==='brook'||biome==='ravine')&&!down){
          if(!up){
            pool.push('shoal','tarn');
            // A climb immediately upstream keeps the crossing clear of a descent's low water.
            if(j===first+gap-1||j===9)pool.push('ford','ford');
          }else if(biome==='brook')pool.push('shoal');
          if(['shoal','tarn','ford'].includes(previous))pool=pool.filter(k=>k!==previous);
        }
        if(!fixed&&id>=referenceEnd){
          if(biome==='gorge'&&!down&&previous!=='portal')pool.push('portal');
          if((biome==='ravine'||biome==='brook')&&!down){
            if(!up&&previous!=='cavern')pool.push('cavern','cavern');
            if(up&&previous!=='cataract')pool.push('cataract','cataract');
          }
          if(biome==='forest')pool.push(...(up?['roots','roots']:['vista','vista']));
          if(biome==='bamboo'&&up)pool.push('roots');
          if((biome==='brook'||biome==='ravine')&&!down&&previous!=='fallen')pool.push('fallen');
          if((previous==='roots'||previous==='vista')&&plan.at(-2)?.key===previous)
            pool=pool.filter(k=>k!==previous);
        }
        if(previous==='slot'&&plan.at(-2)?.key==='slot')pool=pool.filter(k=>k!=='slot');
        if(['crossing','shelf'].includes(previous))pool=pool.filter(k=>k!==previous);
        let key=pool[Math.floor(r()*pool.length)];
        let rise=up&&key==='mossSteps'?4.2+r()*1.55:baseRise(r,up,down);
        if(up&&key==='slot')rise=8.5+2.7*r();
        if(up&&key==='giants')rise=4.3+2.8*r();
        if(up&&key==='shoal')rise=1.65+.65*r();
        if(up&&key==='roots')rise=4.15+2.95*r();
        if(up&&key==='cataract')rise=5.9+1.55*r();
        if(fixed)[key,rise]=fixed;
        plan.push(section(key,rise,biome));
      }
      if(i>=referenceEnd&&i>0){
        const peaks=random(i,seed^0xab37);
        if(peaks()<.42)highPass(plan,i-base+(peaks()<.5?first:5+gap),peaks);
      }
    }
    function append(){
      const start=base+plan.length;
      if(sample)appendSample(start);
      else appendRound(plan,start,seed);
      const discard=plan.length-40;
      if(discard>0){plan.splice(0,discard);base+=discard;}
    }
    // Keep the two preceding stops and the planned tail, including the last
    // group at a round boundary, so backtracking reproduces the same route.
    function snapshot(i){
      const start=Math.max(base,i-2);
      return {base:start,plan:plan.slice(start-base),region,remaining};
    }
    function restore(state){
      base=state.base;plan=state.plan.slice();
      region=state.region;remaining=state.remaining;
    }
    function get(i){
      if(i<0)return {key:'stream',rise:1.5,biome:'brook',slope:'up',hasWater:true};
      if(i<base){plan=[];base=0;region=-1;remaining=0;}
      while(base+plan.length<=i)append();
      return plan[i-base];
    }
    // Reserve room below the path before a descent. The stream always flows toward lower s.
    function waterOffset(i){
      let floor=0,dy=0;
      for(let n=0;n<5;n++){
        dy+=get(i+n).rise-.14;
        floor=Math.min(floor,dy);
      }
      // Drop below the bridge before its first tower. Restore the natural
      // waterline at the far tower so a subsequent ford stays shallow.
      if(get(i).key==='ropeBridge')floor=Math.min(floor,-3.48);
      return floor-1.23;
    }
    function joint(i){
      const a=get(i-1),b=get(i);
      return i!==-2 && a.slope===b.slope && b.slope==='up' ? Math.min(a.rise,b.rise)*.92 : 0;
    }
    return {get,waterOffset,joint,snapshot,restore};
  }
  Object.assign(Gorge,{itinerary,isSampleSeed:seed=>samples.has(seed),routeNames:names,tourSeed,canyonSeed,waterSeed,woodsSeed,karstSeed,heightsSeed});
})();
