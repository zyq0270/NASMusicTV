(() => {
  const {vertex,quad,noise,random,mix,smooth,clamp}=Gorge;
  const {abs,sin,cos,PI}=Math;

  // Sweep a single closed mantle from the intrados, around the far opening,
  // across the outside and back around the near opening. Both feet end underground.
  Gorge.karst=function*(b,route,sec,seed,ferns){
    const cave=sec.key==='cavern',start=sec.i*route.length,side=sec.left;
    const r=random(sec.i,seed^0x8435),salt=seed+sec.i*177,phase=sec.phase;
    const span=cave?8.7:1.67+r()*.92,mid=start+13;
    const rows=[],cols=56,steps=cave?70:24;
    for(let i=0;i<=steps;i++)rows.push([i/steps*2-1,0]);
    for(let i=1;i<=12;i++)rows.push([1+.16*sin(PI*i/12),.5-.5*cos(PI*i/12)]);
    for(let i=1;i<=steps/2;i++)rows.push([1-i*4/steps,1]);
    for(let i=1;i<12;i++)rows.push([-1-.16*sin(PI*i/12),.5+.5*cos(PI*i/12)]);
    let prev,first;
    for(const [i,[along,shell]] of rows.entries()){
      if(i%8===0)yield;
      const row=[];
      for(let j=0;j<=cols;j++){
        const u=j/cols,a=PI*clamp((u-.22)/.56),v=clamp(Math.min(u,1-u)/.22);
        const skew=(cave?.51:1.39)*sin(u*6.5+phase)+.61*sin(u*15+phase+along);
        const face=noise(u*12,along*2+shell,salt+14);
        const erosion=cave?.81:1.57;
        const s=mid+skew+along*(span+erosion*(face-.5)+(1-v)*(cave?.55:2.45)+shell*(cave?.54:1.33));
        const p=route.sample(s);
        const fold=noise(s*.41,u*9+shell,salt),crag=noise(s*1.43,u*28+shell,salt+3);
        const mass=noise(s*.18,u*4,salt+184),ridge=noise(s*.89+u*2,u*4,salt+9);
        const fracture=1-smooth(.007,.066,abs(fold-.51+.08*sin(s*.76+u*24)));
        const texture=1.35*(fold-.5)+.46*(crag-.5)+.63*(ridge-.5)+.15*fracture;
        const crown=sin(a)**.73,flank=Math.sign(cos(a))*abs(cos(a))**.83;
        const center=cave?1.64+.31*sin(.58*s):.08+.36*sin(phase+s*.37);
        const width=(cave?3.82:2.79)+.87*(mass-.5)+.37*sin(s*.66+phase);
        const bulk=Math.max(1.48,(cave?5.3:3.12)+3.5*(mass-.5)+1.33*sin(a*2+phase)+1.83*(face-.5));
        let d=center-flank*(width+texture+shell*bulk+(1-v)*1.13);
        let h=mix(-5,1.42,v)+crown*((cave?3.05:4.05)+1.52*(mass-.5)+.77*sin(s*.46+phase+a)
          +texture+shell*(bulk+(cave?1.25:.32)))+shell*(.85+1.48*face)*v+.26*(crag-.5);
        // Keep the feet buried even where the inner wall leans over the shoulder.
        if(crown<.5)d=-Math.sign(flank)*Math.max(abs(d),p.width+.53);
        else h=mix(h,Math.max(h,3.19+.44*mass),1-smooth(1.18,2.15,abs(d)));
        const q=route.at(p,d*side),y=p.y+h;
        const exposed=smooth(.08,.54,shell),dark=cave?p.cavern*(1-exposed):0;
        const light=(.73+.34*ridge+.18*crag-.23*fracture)*(.69+.31*exposed)*(1-.43*dark);
        const moss=exposed*smooth(.29,.74,fold)*(.68+.32*face);
        row.push(vertex(b,[q.x,y,q.z],[s*.38,u*9],[light*(1-.39*moss),light*(1+.12*moss),light*(1-.29*moss)]));
        if(shell>.16&&shell<.89&&h>.28&&h<9.8&&face>.34&&r()<(cave?.071:.14)){
          ferns.push({s,d:d*side,y,side:Math.sign(d*side)});
        }
      }
      if(!first)first=row;
      if(prev)join(prev,row);
      prev=row;
    }
    join(prev,first);
    function join(a,bRow){
      for(let j=1;j<=cols;j++)quad(b,a[j-1],bRow[j-1],bRow[j],a[j],side<0);
    }
  };
})();
