(() => {
  const {random,noise,clamp,smooth}=Gorge;
  function library(T,mats,leafCanvas){
    const list={};
    const add=(key,name,category,geo,mat,...levels)=>{
      geo.name=name;
      list[key]={name,category,geo,mat,detail:levels.length ? [geo,...levels] : null};
    };
    const leaf=Gorge.leafMaterial(T,leafCanvas.crown,'阔叶树冠',.65,true);
    Gorge.rainFilm(mats.bark,mats.slab.map,'bark',.80,`
      // The second sample stretches the bark pattern along the trunk and branches.
      float furrow = 1. - smoothstep(.035, .116, sampledDiffuseColor.g);
      float streak = 1. - smoothstep(.052, .15, texture2D(map, vec2(vMapUv.x+.27, vMapUv.y*.24)).g);
      float soaked = wetness * (.36 + .34 * streak + .30 * furrow);
      diffuseColor.rgb *= mix(vec3(1.), vec3(.49, .53, .54), soaked);
      float film = soaked * (.66 + .28 * smoothstep(-.3, .8, rainUp));`);
    const leafFilm=`
      // Keep the underside translucent and break up glints within each leaf card.
      float blade = smoothstep(.025, .24, sampledDiffuseColor.g) * smoothstep(.27, .85, sampledDiffuseColor.a);
      float soaked = wetness * (.54 + .46 * blade);
      diffuseColor.rgb *= mix(vec3(1.), vec3(.58, .74, .64), soaked);
      float folded = 1. - clamp(dot(normal,nonPerturbedNormal),0.,1.);
      float film = wetness * (.48 + .45 * blade) * (.27 + .73 * smoothstep(-.60, .68, rainUp));
      film *= 1. - .22 * smoothstep(.003,.045,folded);
      rainRoughnessFloor = .50 + min(.10,.38*fwidth(folded));`;
    Gorge.rainFilm(leaf,mats.slab.map,'crown',.82,leafFilm,.44);
    const green=Gorge.leafMaterial(T,leafCanvas.surface,'林下植被与落叶',.72,true);
    const litterMaterial=Gorge.leafMaterial(T,leafCanvas.litter,'林地落叶',.84,false);
    Gorge.rainFilm(green,mats.slab.map,'understory',.86,leafFilm+`
      // Stems use the white corner of the leaf atlas. Follow the vertical grain of wet culms.
      if(vMapUv.x<.006 && vMapUv.y>.99){
        vec2 stemUV=vec2(dot(rainP.xz,vec2(2.7,1.9)),rainP.y*.13);
        float grain=smoothstep(.07,.23,texture2D(rainCanopy,stemUV).g);
        diffuseColor.rgb*=mix(vec3(.54,.58,.60),vec3(1.06,1.01,.89),grain);
        film=wetness*(.57+.36*grain);
        rainRoughnessFloor=.39;
      }`,.60);
    Gorge.rainFilm(litterMaterial,mats.slab.map,'litter',.90,leafFilm,.74);
    const rock=mats.wetRock;
    for(let i=0;i<4;i++){
      const geometry=Gorge.stone(T,i);
      geometry.computeBoundingBox();
      add('rock'+i,'溪石 · '+(i+1),'山石',geometry,rock);
      list['rock'+i].size=geometry.boundingBox.getSize(new T.Vector3());
    }
    for(let i=0;i<3;i++){
      // Fixed silhouettes for the valley backdrop and wide shadows. Trees never switch with distance.
      const tree=Gorge.tree(T,i),shadow=Gorge.tree(T,i,2);
      add('trunk'+i,'阔叶树干 · '+(i+1),'乔木',tree.trunk,mats.bark);
      add('crown'+i,'阔叶树冠 · '+(i+1),'乔木',tree.crown,leaf);
      list['trunk'+i].shadow=shadow.trunk;
      list['crown'+i].shadow=shadow.crown;
      const bounds=new T.Box3();
      for(const geo of [tree.trunk,tree.crown,shadow.trunk,shadow.crown]){
        geo.computeBoundingBox();
        bounds.union(geo.boundingBox);
      }
      list['trunk'+i].treeBounds=bounds;
      list['trunk'+i].treeId=list['crown'+i].treeId=i;
      if(i===1){
        // These trees receive individually fitted buttresses in place of the stock root fan.
        const stem=tree.trunk.clone(),indices=Array.from(stem.index.array);
        indices.splice(tree.rootsStart,tree.rootsEnd-tree.rootsStart);
        stem.setIndex(indices);
        list.trunkElder={...list.trunk1,geo:stem,name:'古道老树'};
      }
      add('fern'+i,'林下蕨 · '+(i+1),'蕨草',Gorge.fern(T,i),green,Gorge.fern(T,i,true));
    }
    add('herb','溪边草叶','蕨草',Gorge.herb(T,1),green);
    add('shrub','常绿林下灌木','灌木',Gorge.shrub(T,0),green,Gorge.shrub(T,0,true));
    add('bamboo','山竹丛','竹类',Gorge.bamboo(T),green);
    for(let i=0;i<3;i++)add('grove'+i,'高竹 · '+(i+1),'竹类',Gorge.groveBamboo(T,i),green);
    const litter=Gorge.buffer(),rng=random(3,7342);
    for(let i=0;i<7;i++){
      const a=rng()*2*Math.PI,rad=.04+.16*rng(),direction=rng()*2*Math.PI;
      const root=new T.Vector3(rad*Math.cos(a),.004+.007*rng(),rad*Math.sin(a));
      const length=.064+.05*rng(),curl=(rng()-.25)*.23;
      Gorge.blade(litter,i%4,root,direction,length,length*(.21+.09*rng()),
        curl,.7*curl,(rng()-.5)*.24,(rng()-.5)*.30,.89+rng()*.11,3,null);
    }
    add('litter','落叶','林地',Gorge.finish(T,litter),litterMaterial);
    return list;
  }
  function* dress(T,world,sec,seed,lib,terrain,bed,ferns=[]){
    const route=world.route,L=route.length;
    const clearsFall=Gorge.fallClearance(T,bed);
    const r=random(sec.i,seed^91274),groups={},blocks=[],obj=new T.Object3D(),vertex=new T.Vector3();
    const sun=Gorge.sunDirection(T),treeBox=new T.Box3(),treeSpans=new Map();

    function rockClearsPath(p,d,geo){
      const sphere=geo.boundingSphere;
      const radius=(sphere.radius+sphere.center.length())*Math.max(obj.scale.x,obj.scale.y,obj.scale.z);
      if(Math.abs(d)>1.3+radius+.07*radius*radius)return true;

      const rightX=Math.cos(p.yaw),rightZ=Math.sin(p.yaw),side=Math.sign(d);
      const positions=geo.attributes.position;
      let innerEdge=Infinity,along=0;
      for(let i=0;i<positions.count;i++){
        vertex.fromBufferAttribute(positions,i).applyMatrix4(obj.matrix);
        const x=vertex.x-p.x,z=vertex.z-p.z;
        innerEdge=Math.min(innerEdge,side*(x*rightX+z*rightZ));
        along=Math.max(along,Math.abs(x*rightZ-z*rightX));
      }
      // Project neighbouring treads onto the same lateral axis, including across a segment seam.
      const reach=Math.ceil((along+.5)*2)/2;
      for(let delta=-reach;delta<=reach;delta+=.5){
        const q=route.sample(p.s+delta);
        const edge=side*((q.x-p.x)*rightX+(q.z-p.z)*rightZ)+q.width+.15;
        if(innerEdge<edge)return false;
      }
      return true;
    }

    // Interpolate the same two triangles that form each bank cell, including on steep cuts.
    const {step,strip,cells}=world.profile,cols=cells+1;
    const {position,normal}=terrain.attributes;
    function anchor(s,d){
      const row=(s-sec.i*L)/step,col=(d+strip)/step;
      const i=Math.floor(row),j=Math.floor(col),u=col-j,v=row-i;
      const a=i*cols+j,b=a+(u>v?1:cols),c=a+cols+1;
      const wa=1-Math.max(u,v),wb=Math.abs(u-v),wc=Math.min(u,v);
      obj.position.fromBufferAttribute(position,a).multiplyScalar(wa)
        .addScaledVector(vertex.fromBufferAttribute(position,b),wb)
        .addScaledVector(vertex.fromBufferAttribute(position,c),wc);
      return wa*normal.getY(a)+wb*normal.getY(b)+wc*normal.getY(c);
    }
    function plant(key,s,d,sc,rot,tint=.90,burial=0,roll=0,rockY){
      const p=route.sample(s);
      const def=lib[key];
      if(rockY===undefined){
        const tall=def.shadow||key==='bamboo'||key.startsWith('grove');
        if(sec.biome==='summit'){
          const across=d*sec.left,fall=sec.sideFall;
          if(p.chasm>.01&&Math.abs(d)<3.9&&(!def.size||sc[1]>.88))return;
          if(tall&&across>0&&across<8.7)return;
          // Keep the view across the near shore and the plunge pool clear.
          if(across>0&&fall&&Math.abs(s-fall.station)<fall.width*.56+(tall?2.3:1)){
            if(tall&&across<12.6)return;
            if(def.size&&across<8&&sc[0]>.61)return;
            if(key==='shrub'&&across<9)return;
          }
          if(across>0&&across<3.2&&(key==='shrub'||def.size&&sc[1]>.83))return;
        }
        if(sec.key==='cavern'&&Math.abs(d)<(tall?14:9)){
          if(tall||(!def.size&&p.cavern>.08))return;
          if(def.size&&sc[0]>.69)return;
          tint*=1-.53*p.cavern;
        }
        if(sec.key==='portal'&&Math.abs(p.t-.5)<(tall?.44:.25)&&Math.abs(d)<(tall?10:4)){
          if(tall||def.size&&sc[0]>.87)return;
        }
        if(p.cataract>.14&&d*p.creek>0&&Math.abs(d)<7.6){
          if(tall||def.size&&sc[0]>.72||!def.size&&sc[0]>.65)return;
        }
      }
      if(rockY!==undefined){
        const q=route.at(p,d);
        obj.position.set(q.x,rockY,q.z);
      }else if(key==='litter'){
        const q=route.at(p,d);
        obj.position.set(q.x,Gorge.deckHeight(route,s)+.012,q.z);
      }else{
        const up=anchor(s,d);
        if(key==='bamboo' && up<.65)return;
        const steep=1-smooth(.36,.86,up);
        obj.position.y-=burial+steep*(def.size ? .26*sc[1] : .045);
      }
      obj.rotation.set(0,rot,roll,'YXZ');obj.scale.set(sc[0],sc[1],sc[2]);obj.updateMatrix();
      if(def.size&&(!clearsFall(def.geo,obj.matrix)||!rockClearsPath(p,d,def.geo)))return;
      const largeRock=def.size&&Math.max(def.size.x*sc[0],def.size.y*sc[1],def.size.z*sc[2])>=1.6;
      const backdrop=def.shadow&&(sec.biome==='summit'?Math.abs(d)>13:sec.key==='vista'&&d*sec.left>13);
      const variant=backdrop?'valley':largeRock?'large':def.detail && Math.abs(d)>6.5?'slope':'';
      // Keep heavy plant batches on one bank. Subdivide dense ground cover along the path too.
      let cell='';
      if(!def.size && key!=='litter'){
        cell=d<0?'L':'R';
        if(key==='shrub'||key==='herb'||key==='bamboo')cell+=s<(sec.i+.5)*L?'0':'1';
      }
      const batch=key+'/'+variant+'/'+cell;
      const instances=groups[batch]||=[];
      instances.push([obj.matrix.clone(),tint,def.geo.userData.canes?{s,d,burial,scale:sc[0]}:null]);
      if(def.treeBounds){
        // Trunks and crowns share a batch interval. Include the shadow cast downhill
        // from the actual canopy height onto the trail, not just the tree's foot.
        treeBox.copy(def.treeBounds).applyMatrix4(obj.matrix);
        const drop=Math.max(0,treeBox.max.y-p.y)/sun.y;
        const tip=route.locate(obj.position.x-sun.x*drop,obj.position.z-sun.z*drop).p.s;
        const radius=Math.hypot(Math.max(treeBox.max.x-obj.position.x,obj.position.x-treeBox.min.x),
          Math.max(treeBox.max.z-obj.position.z,obj.position.z-treeBox.min.z));
        const id=def.treeId+cell;
        if(!treeSpans.has(id))treeSpans.set(id,{min:Infinity,max:-Infinity});
        const span=treeSpans.get(id);
        span.min=Math.min(span.min,Math.min(s,tip)-radius);
        span.max=Math.max(span.max,Math.max(s,tip)+radius);
      }
      return {x:obj.position.x,z:obj.position.z};
    }
    function tree(s,d,scale,angle,f,lean=0,elder=false){
      const point=plant(elder?'trunkElder':'trunk'+f,s,d,[scale,scale,scale],angle,.83+.2*r(),.09,lean);
      plant('crown'+f,s,d,[scale,scale,scale],angle,.78+.26*r(),.09,lean);
      if(point)blocks.push({...point,r:scale*(f===1?.44:.32)});
    }
    const cliff=random(sec.i,seed^0xbe31);
    for(const {s,d,y,side} of ferns){
      const p=route.sample(s);
      const size=(y-p.y<2.7?.32:.54)*(.66+.76*cliff());
      const spin=-p.yaw+(cliff()-.5)*.57;
      plant('fern'+Math.floor(3*cliff()),s,d,[size,size,size],spin,.83+.21*cliff(),0,side*(.76+.69*cliff()),y);
    }
    for(let k=0;k<55;k++){
      if(k%16===0)yield;
      const s=(sec.i+r())*L,p=world.route.sample(s),sign=r()<.50?1:-1,d=sign*(2.1+Math.pow(r(),.74)*25);
      if((p.channel>0 && Math.abs(d-p.creek)<p.waterWidth+1.15)||Math.abs(d)<2.7)continue;
      if(p.grove>.18 && Math.abs(d)<12)continue;
      if(p.fallen>.12&&Math.abs(d)<12||p.roots>.1&&Math.abs(d)<5.6)continue;
      if(p.vista>.06&&d*p.creek>0){
        if(Math.abs(d)<9)continue;
        tree(s,d,.36+.32*r(),r()*6.28,k%3);
        continue;
      }
      if(p.vista>.2&&Math.abs(d)<6)continue;
      if((p.slot>.05||p.giants>.05||p.overhang>.05&&p.creek*d<0)&&Math.abs(d)<10.5)continue;
      if(p.forest>.3 && d*p.creek>0 && Math.abs(d)<10 && k%3)continue;
      tree(s,d,.54+r()*.67,r()*6.28,Math.floor(r()*3),(r()-.5)*.22);
    }
    if(sec.biome==='summit'){
      // Lean the near canopy out over the stairs. Break up the opposite
      // skyline with smaller evergreen crowns on either side of the notch.
      for(let k=0;k<14;k++){
        const s=(sec.i+(k+.17+.65*cliff())/14)*L,p=route.sample(s);
        const inner=k%2===0,side=inner?-sec.left:sec.left;
        const d=side*(inner?3.25+1.25*cliff()+2.15*p.chasm:9.9+2*cliff());
        const scale=inner?.78+.28*cliff():.62+.35*cliff();
        tree(s,d,scale,-p.yaw+(cliff()-.5)*.86,k%3,side*(.16+.16*cliff()));
      }
      for(let k=0;k<62;k++){
        const s=(sec.i+(k+cliff())/62)*L,p=route.sample(s);
        if(p.chasm>.01)continue;
        const side=k%4?-sec.left:sec.left,d=side*(p.width+.27+cliff()*.35);
        if(world.profile.heightAt(p,d)<p.wetY+.2)continue;
        const sc=.31+.54*cliff();
        plant('fern'+k%3,s,d,[sc,sc,sc],-p.yaw+cliff()*6.28,.79+.26*cliff(),.034);
      }
      yield;
    }
    if(sec.key==='vista'){
      const stand=random(sec.i,seed^875);
      for(let k=0;k<56;k++){
        const s=(sec.i+stand())*L,p=route.sample(s),d=sec.left*(6.5+stand()*24);
        if(p.vista>.8&&Math.abs(d)<11)continue;
        tree(s,d,.22+.27*stand(),stand()*6.28,k%3);
      }
    }
    if(sec.key==='bambooWalk'){
      const bamboo=random(sec.i,seed^6253);
      for(const side of [-1,1])for(let j=0;j<31;j++){
        const s=(sec.i+(j+bamboo())/31)*L,p=route.sample(s);
        const d=side*(1.86+Math.pow(bamboo(),1.45)*5.8);
        if(p.grove<.18 || (p.channel>0 && Math.abs(d-p.creek)<p.waterWidth+.57))continue;
        const rot=-p.yaw+(side>0?Math.PI:0)+(bamboo()-.5)*1.18;
        const scale=.77+.42*bamboo();
        plant('grove'+j%3,s,d,[scale,scale,scale],rot,.8+.34*bamboo(),.08);
      }
    }
    if(sec.key==='woodland'){
      const woods=random(sec.i,seed^593);
      for(let j=0;j<12;j++){
        const s=(sec.i+.12+.76*(j+woods())/12)*L,p=route.sample(s);
        const d=(p.creek<0?1:-1)*(2.4+woods()*4.5);
        tree(s,d,.86+.48*woods(),woods()*6.28,j%3,(woods()-.5)*.20);
      }
    }
    for(let k=0;k<24;k++){
      const s=(sec.i+r())*L,p=world.route.sample(s),bankSide=p.creek<0?-1:1;
      const d=k%4?-bankSide*(2.1+r()**1.4*7):p.creek+bankSide*(p.waterWidth+1+r()*4);
      if(p.bridge||p.ford>.24||p.forest>.22||p.slot>.03||p.overhang>.03||p.giants>.06||p.fallen||p.roots||p.vista||world.profile.heightAt(p,d)<p.wetY+.24)continue;
      const sc=.64+r()*.72;plant('bamboo',s,d,[sc,sc,sc],r()*6.283,.83+.34*r(),.11);
    }
    for(let k=0;k<225;k++){
      if(k%40===0)yield;
      if(!bed && k<124)continue;
      const s=(sec.i+r())*L,p=world.route.sample(s),river=k<124;
      const d=river?p.creek+(r()-.5)*(p.waterWidth*2+2.4):(r()<.5?-1:1)*(1.35+r()**1.24*14);
      const size=(river?.11:.16)+r()**2.5*(river?1.32:1.94);
      if(p.roots&&Math.abs(d)<4.5||p.fallen&&size>.78||p.vista&&p.creek*d>0&&size>.52)continue;
      if(!river && Math.max(p.grove,p.forest,p.giants,p.slot,p.overhang)>.2 && k%3)continue;
      if(Math.abs(d)<p.width+.62*size+.54*p.ford)continue;
      if(river && p.tarn>.12 && Math.abs(d-p.creek)<p.waterWidth*.76)continue;
      if(river && p.shoal>.12 && size>.53 && (k%7||Math.abs(d)<Math.abs(p.creek)))continue;
      if(p.sec.type==='pool'&&Math.abs(d-p.creek)<p.waterWidth*.68&&r()<.74)continue;
      const y=world.profile.heightAt(p,d),wet=y<p.wetY+.22,tint=wet?.69+.29*r():.86+.22*r();
      const stone=plant('rock'+(k%4),s,d,[size*(1+.33*r()),size*(.65+.79*r()),size*(.67+.39*r())],r()*6.28,tint,size*.11,(r()-.5)*.38);
      if(stone&&size>.31)blocks.push({...stone,r:size*.72});
    }
    // Exposed bedding planes at the inside of each bend; wide, overlapping units are rooted in the bank.
    for(let k=0;k<17;k++){
      const s=(sec.i+(k+r()*.70)/17)*L,p=world.route.sample(s),d=(p.creek>=0?-1:1)*(1.9+r()*1.6);
      if(Math.max(p.forest,p.grove,p.giants,p.slot,p.overhang,p.roots,p.fallen,p.vista)>.16)continue;
      if(p.bridge||p.ford>.16)continue;
      const x=plant('rock'+(k%4),s,d,[.46+r()*.65,.32+r()*.67,.65+r()*1.23],p.yaw+(r()-.5)*.65,.89+.32*r(),.29);
      if(x)blocks.push({...x,r:.83});
    }
    for(let k=0;k<250;k++){
      if(k%80===0)yield;
      const s=(sec.i+r())*L,p=world.route.sample(s),side=p.creek>=0?1:-1;
      const d=!bed?(k%2?-1:1)*(p.width+.36+r()**1.35*9):
        k%3===0?-side*(p.width+.24+r()**1.3*4.9):p.creek+side*(p.waterWidth+.18+r()**1.45*10.);
      if(world.profile.heightAt(p,d)<p.wetY+.21||Math.abs(d)<p.width+.35)continue;
      if(p.slot>.2&&k%2)continue;
      if(p.roots&&Math.abs(d)<3.8&&k%4||p.vista&&p.creek*d>0&&k%4)continue;
      const sc=(.51+r()**1.9*1.35)*(1-.40*p.slot);
      plant(k%4===0?'fern'+(k%3):'shrub',s,d,[sc,sc*(.8+.39*r()),sc],r()*6.283,.73+.52*r(),.07,(r()-.5)*.31);
    }
    for(let k=0;k<252;k++){
      if(k%80===0)yield;
      const s=(sec.i+r())*L,p=world.route.sample(s),d=(r()<.55?-1:1)*(p.width+.12+r()**1.65*13);
      const y=world.profile.heightAt(p,d);if(y<p.wetY+.11||p.bridge&&Math.abs(d)<1.6)continue;
      const size=.34+r()*.92;
      plant(k%5===0?'fern'+(k%3):'herb',s,d,[size,size,size],r()*6.28,.68+.46*r(),.023,(r()-.5)*.31);
    }
    for(let k=0;k<(sec.key==='woodland'?108:66);k++){
      const s=(sec.i+r())*L,p=world.route.sample(s);
      if(p.board||p.bridge||p.ford>.72)continue;
      const d=(k<66?(r()-.5)*2.13:(k%2?1:-1)*(.58+.32*r()))*p.width,sc=.52+.75*r();
      plant('litter',s,d,[sc,sc,sc],r()*6.28,.75+r()*.2);
    }
    yield;
    const meshes=[],batches=[];
    if(sec.key==='roots'||sec.key==='fallen'){
      function ground(s,d){anchor(s,d);return obj.position.clone();}
      const old=yield* Gorge.oldGrowth(T,route,sec,seed,lib.trunk1.mat,ground,tree,plant,blocks);
      meshes.push(old);
    }
    if(sec.key==='shoal'||sec.key==='ford'){
      const gravel=yield* Gorge.gravelMesh(T,route,sec,seed,lib.rock0.mat,anchor,obj.position);
      if(gravel)meshes.push(gravel);
    }
    for(const [batch,instances] of Object.entries(groups)){
      yield;
      const [key,variant,cell]=batch.split('/');
      const def=lib[key],geo=variant==='valley'?def.shadow:def.geo;
      const m=new T.InstancedMesh(geo,def.mat,instances.length);m.name=def.name;m.userData.category=def.category;
      if(def.detail){m.userData.detail=def.detail;m.userData.slope=variant==='slope';}
      if(def.shadow){
        m.userData.shadowGeometry=def.shadow;
        m.userData.shadowSpan=treeSpans.get(def.treeId+cell);
      }
      m.userData.groundCover=key.startsWith('fern')||key==='herb'||key==='litter'||key==='shrub';
      if(variant==='large')m.userData.largeRock=true;
      m.userData.fullCount=instances.length;m.userData.kind=key;m.castShadow=!['litter','herb'].includes(key);m.receiveShadow=true;
      if(def.geo.userData.canes)batches.push({mesh:m,instances,canes:def.geo.userData.canes});
      instances.forEach(([matrix,tint],i)=>{m.setMatrixAt(i,matrix);m.setColorAt(i,new T.Color(tint,tint,tint));});m.computeBoundingSphere();meshes.push(m);
    }
    // Keep the original candidates so approaching a seam from either direction gives the same grove.
    const fixedBlocks=blocks.length,box=new T.Box3(),matrix=new T.Matrix4(),color=new T.Color();
    function settleBamboo(rocks){
      blocks.length=fixedBlocks;
      for(const {mesh,instances,canes} of batches){
        const tall=mesh.userData.kind!=='bamboo';
        let count=0;
        for(const [original,tint,{s,d,scale,burial}] of instances){
          matrix.copy(original);
          const p=route.sample(s);
          for(const shift of [0,.86,-.86,1.65,-1.65,2.55]){
            if(shift){
              const lateral=d+Math.sign(d)*shift;
              if(Math.abs(lateral)<p.width+.88 || (p.channel>0 && Math.abs(lateral-p.creek)<p.waterWidth+.57))continue;
              const up=anchor(s,lateral);
              if(up<(tall?.46:.65))continue;
              obj.position.y-=burial+.045*(1-smooth(.36,.86,up));
              matrix.setPosition(obj.position);
            }
            const hit=canes.some(cane=>{
              box.copy(cane).applyMatrix4(matrix);
              return rocks.some(intersects=>intersects(box));
            });
            if(hit)continue;
            mesh.setMatrixAt(count,matrix);
            mesh.setColorAt(count++,color.setRGB(tint,tint,tint));
            if(tall)blocks.push({x:matrix.elements[12],z:matrix.elements[14],r:.36*scale});
            break;
          }
        }
        mesh.count=mesh.userData.fullCount=count;
        mesh.instanceMatrix.needsUpdate=mesh.instanceColor.needsUpdate=true;
        mesh.computeBoundingSphere();
      }
    }
    return {meshes,blocks,settleBamboo};
  }
  Object.assign(Gorge,{library,dress});
})();
