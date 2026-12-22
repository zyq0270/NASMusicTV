(() => {
  const timber=[.77,.68,.55],rope=[.55,.53,.42],iron=[.22,.25,.24];
  Gorge.highRails=function(T,b,cords,route,sec){
    const start=sec.i*route.length;
    function at(p,d,h){
      const q=route.at(p,d);
      return new T.Vector3(q.x,p.y+.039+h,q.z);
    }
    function beam(a,z,r,tint,sides=8){
      Gorge.tube(b,[a,z],[r,r],sides,tint,true);
    }
    function line(points,r,tint){
      Gorge.tube(cords,points,points.map(()=>r),8,tint);
    }
    if(sec.span){
      // Fit both sets of hangers to the same plank joints as the crossbeams.
      const {approach,bays,planksPerBay}=sec.span,edges=Gorge.treads(route,sec);
      const span=Array.from({length:bays+1},(_,i)=>route.sample(edges[approach+i*planksPerBay]));
      for(const p of span)beam(at(p,-.87,-.25),at(p,.87,-.25),.078,timber);
      for(const side of [-1,1]){
        const cable=[],hand=[],lower=[];
        for(const [i,p] of span.entries()){
          const u=i/bays,d=side*.765,top=3.18-1.98*4*u*(1-u);
          cable.push(at(p,d,top));
          hand.push(at(p,d,.94));
          lower.push(at(p,d,.43));
          if(i===0||i===bays){
            const sign=i===0?-1:1;
            const anchor=route.sample(p.s+sign*2.12);
            beam(at(p,d,-1.45),at(p,d,3.41),.136,timber,12);
            beam(at(p,d,2.35),at(p,d*.31,3.03),.073,timber);
            beam(at(anchor,side*1.03,-.55),at(anchor,side*1.03,.62),.106,timber);
            line([at(anchor,side*1.03,.49),at(p,d,top)],.055,iron);
            for(const h of [.18,2.81,3.21])beam(at(p,d,h-.055),at(p,d,h+.055),.147,iron,12);
            if(side>0)beam(at(p,-1.04,3.04),at(p,1.04,3.04),.114,timber,10);
          }else{
            line([at(p,d,-.27),at(p,d,top)],.023,iron);
            beam(at(p,d,top-.077),at(p,d,top+.03),.05,rope);
            beam(at(p,d,.87),at(p,d,1),.042,rope);
          }
        }
        line(cable,.052,iron);
        line(hand,.039,rope);
        line(lower,.024,rope);
      }
      return;
    }

    const ridge=sec.key==='knifeRidge',height=ridge?.75:.96;
    const from=sec.before.key===sec.key?0:.9,to=route.length-(sec.after.key===sec.key?0:.9);
    const count=Math.ceil((to-from)/(ridge?2.45:1.85));
    let previous;
    for(let i=0;i<=count;i++){
      const p=route.sample(start+from+(to-from)*i/count);
      const d=sec.left*(p.width+.018),head=at(p,d,height);
      if(i||from){
        beam(at(p,d,-.48),at(p,d,height+.12),.064,timber,10);
        beam(at(p,d,height-.053),at(p,d,height+.043),.073,iron,10);
      }
      if(previous){
        const points=[0,.25,.5,.75,1].map(t=>{
          const q=previous.clone().lerp(head,t);
          q.y-=(ridge?.16:.10)*4*t*(1-t);
          return q;
        });
        line(points,.029,rope);
        if(!ridge)line(points.map(q=>q.clone().setY(q.y-.42)),.019,iron);
      }
      previous=head;
    }
  };

  Gorge.buildRails=function(T,buffer,route,edges,rows){
    for(const side of [-1,1]){
      const needsRail=row=>row&&(row.bridge||(row.board&&row.side===side));
      let j=0;
      while(j<rows.length){
        if(!needsRail(rows[j])){j++;continue;}
        const start=j;
        while(needsRail(rows[j]))j++;
        const spans=Math.ceil((j-start)/3);
        let previous;
        for(let n=0;n<=spans;n++){
          const row=start+Math.round((j-start)*n/spans);
          const s=edges[row];
          const p=route.sample(s),q=route.at(p,side*(p.width-.016));
          const h=Gorge.deckHeight(route,s+(n===spans?-.01:.01));
          const at=height=>new T.Vector3(q.x,h+height,q.z);
          Gorge.tube(buffer,[at(-.26),at(.97)],[.074,.072],10,[.79,.74,.62],true);
          if(rows[Math.min(row,j-1)].board)
            Gorge.tube(buffer,[at(-1.80),at(-.12)],[.12,.11],8,[.55,.57,.48],true);
          const joints=[at(.47),at(.85)];
          if(previous)for(let k=0;k<joints.length;k++)
            Gorge.tube(buffer,[previous[k],joints[k]],[.046,.046],10,[.90,.87,.78],true);
          previous=joints;
        }
      }
    }
  };
})();
