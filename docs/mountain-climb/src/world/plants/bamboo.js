(() => {
  // Keep short sections of each bent cane, excluding the much wider leafy crown.
  function caneBounds(T,boxes,point,nodes,radius,root){
    for(let i=0;i<nodes;i+=3){
      const box=new T.Box3();
      if(!i)box.expandByPoint(root);
      for(let j=i;j<=Math.min(i+3,nodes);j++)box.expandByPoint(point(j/nodes));
      boxes.push(box.expandByScalar(radius+.035));
    }
  }
  function finishBamboo(T,b,boxes){
    const geometry=Gorge.finish(T,b);
    geometry.userData.canes=boxes;
    return geometry;
  }
  function bamboo(T){
    const b=Gorge.buffer(),boxes=[],r=Gorge.random(8,16609),vec=(x,y,z)=>new T.Vector3(x,y,z);
    for(let cane=0;cane<7;cane++){
      const x=r()-.5,z=r()-.5,dx=(r()-.5)*1.63,dz=(r()-.5)*1.63,h=2.3+r()*2.35;
      const point=t=>vec(x+dx*(.23*t+.77*t*t),t*h,z+dz*(.23*t+.77*t*t));
      const radius=.015+r()*.016,shade=.70+.42*r();
      caneBounds(T,boxes,point,13,radius*1.27,vec(x,-.65,z));
      // Individual canes straddle the clump centre on sloping ground.
      Gorge.plantStem(b,[vec(x,-.65,z),point(0)],[radius,radius*1.27],5,[.085*shade,.14*shade,.033*shade]);
      for(let node=0;node<13;node++){
        const t=node/13,rad=radius*(1-.78*t);
        Gorge.plantStem(b,[point(t),point(t+.005),point(t+1/13)],[rad*1.27,rad,rad*.96],5,[.105*shade,.181*shade,.043*shade]);
        if(t<.22||node%2===0)continue;
        for(let twig=0;twig<2;twig++){
          const a=(node+cane)*2.399+twig*2.9,reach=.23+.36*r(),joint=point(t);
          const tip=joint.clone().add(vec(Math.cos(a)*reach,.20+r()*.19,Math.sin(a)*reach));
          Gorge.plantStem(b,[joint,tip],[.007,.001],3,[.080,.139,.027]);
          for(let j=0;j<9;j++){
            const leaf=joint.clone().lerp(tip,.22+j*.09),dir=a+(j%2?1:-1)*(.44+r()*.82),len=.11+r()*.17,w=len*(.07+.046*r());
            Gorge.blade(b,3,leaf,dir,len,w,.32+.25*r(),.59+.20*r(),(r()-.5)*.42,(r()-.5)*1.1,.67+.31*r(),2);
          }
        }
      }
    }
    return finishBamboo(T,b,boxes);
  }
  Gorge.bamboo=bamboo;

  // Tall clumps with clear lower trunks. Local +X bends towards the path.
  Gorge.groveBamboo=function(T,id){
    const b=Gorge.buffer(),boxes=[],r=Gorge.random(id,9807),V=(...v)=>new T.Vector3(...v);
    for(let k=0;k<3;k++){
      const x=(r()-.5)*.63,z=(r()-.5)*.89,h=7.6+3.4*r(),reach=.9+2.7*r(),sway=(r()-.5)*2;
      const radius=.049+.031*r(),tint=.74+r()*.38;
      const lean=.93*Math.sin(2.1*k+id),tilt=.82*Math.cos(1.7*k+id);
      const point=t=>V(x+reach*t*t*t+lean*t,h*t,z+sway*t*t+tilt*t);
      const rad=t=>radius*(1-.84*t);
      caneBounds(T,boxes,point,19,radius*1.15,point(-.11));
      const stem=(pts,radii,shade)=>Gorge.plantStem(b,pts,radii,7,[.136*shade,.164*shade,.095*shade]);
      stem([point(-.11),point(0)],[radius*1.13,radius],tint*.7);
      for(let j=0;j<19;j++){
        const t=j/19,u=(j+1)/19;
        stem([point(t),point(t+.002)],[rad(t)*1.15,rad(t)*1.14],tint*1.55);
        stem([point(t+.002),point(u)],[rad(t)*1.05,rad(u)],tint*(.87+.13*r()));
        if(j<6+k || (j<12 && j%2===0))continue;
        const dir=2.399*j+1.77*k+id,span=(.84+.87*r())*(1.25-.6*t),from=point(t);
        for(let n=0;n<2;n++){
          const a=dir+n*1.47,tip=from.clone().add(V(Math.cos(a)*span,.31+.39*r(),Math.sin(a)*span));
          Gorge.plantStem(b,[from,tip],[.012,.002],3,[.11,.16,.052]);
          for(let m=0;m<11;m++){
            const at=from.clone().lerp(tip,.21+.077*m),len=.22+.25*r();
            Gorge.blade(b,3,at,a+(m%2?1:-1)*(.28+1.1*r()),len,len*(.065+.054*r()),
              .14+.53*r(),.42+.54*r(),r()*.6-.3,r()-.5,.68+.28*r(),2);
          }
        }
      }
    }
    return finishBamboo(T,b,boxes);
  };

  // Built once per loaded section. Use the entire stone population even at reduced draw distances.
  Gorge.bambooObstacles=function*(T,group){
    const cells=new Map(),point=new T.Vector3(),matrix=new T.Matrix4();
    const cell=x=>Math.floor(x/2);
    function add(box){
      for(let x=cell(box.min.x);x<=cell(box.max.x);x++)for(let z=cell(box.min.z);z<=cell(box.max.z);z++){
        const key=x+z*65536;
        if(!cells.has(key))cells.set(key,[]);
        cells.get(key).push(box);
      }
    }
    const stones=[];
    group.traverse(mesh=>{if(mesh.userData.category==='山石')stones.push(mesh);});
    for(const mesh of stones){
      const {position}=mesh.geometry.attributes;
      if(mesh.isInstancedMesh){
        for(let i=0;i<mesh.userData.fullCount;i++){
          if(i%32===0)yield;
          mesh.getMatrixAt(i,matrix);
          const box=new T.Box3();
          for(let j=0;j<position.count;j++)box.expandByPoint(point.fromBufferAttribute(position,j).applyMatrix4(matrix));
          add(box);
        }
      }else{
        // Cliff shelves and waterfall sills are continuous meshes. Bound each cross-section separately.
        const {index}=mesh.geometry,stride=mesh.geometry.userData.rockStrip;
        if(!stride)continue;
        for(let i=0;i<index.count;i+=stride){
          if(i%(stride*128)===0)yield;
          const box=new T.Box3();
          for(let j=i;j<i+stride;j++)box.expandByPoint(point.fromBufferAttribute(position,index.getX(j)));
          add(box);
        }
      }
    }
    return box=>{
      for(let x=cell(box.min.x);x<=cell(box.max.x);x++)for(let z=cell(box.min.z);z<=cell(box.max.z);z++){
        const rocks=cells.get(x+z*65536);
        if(rocks && rocks.some(rock=>rock.intersectsBox(box)))return true;
      }
      return false;
    };
  };
})();
