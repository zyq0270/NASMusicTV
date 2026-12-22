(() => {
  const {vertex,quad}=Gorge;
  function arch(b,route,sec,r){
    if(sec.type!=='pool')return;
    const edges=Gorge.treads(route,sec),spans=[];
    for(let j=0;j<edges.length-1;j++)if(route.sample((edges[j]+edges[j+1])*.5).bridge)spans.push(j);
    if(!spans.length)return;
    const first=edges[spans[0]],last=edges[spans.at(-1)+1];
    const count=23;
    for(let j=0;j<count;j++){
      const tint=.64+r()*.25;
      const ring=[];
      for(let edge=0;edge<2;edge++){
        const t=(j+edge+(edge?-.014:.014))/count;
        const s=first+(last-first)*t,p=route.sample(s),h=Gorge.deckHeight(route,s)-.17;
        const curve=Math.sqrt(Math.max(0,1-(2*t-1)**2));
        const under=h-.22-(1-curve)*1.67;
        const corners=[];
        for(const [d,y] of [[-p.width+.06,under],[p.width-.06,under],[p.width-.06,h],[-p.width+.06,h]]){
          const q=route.at(p,d);
          corners.push([q.x,y,q.z]);
        }ring.push(corners);
      }
      const [a,c]=ring;
      function face(points,reverse=false){
        const edges=points.map((p,i)=>{
          const q=points[(i+1)%4];return Math.hypot(q[0]-p[0],q[1]-p[1],q[2]-p[2]);});
        const uv=[[0,0],[edges[0],0],[edges[2],edges[1]],[0,edges[3]]];
        const ids=points.map((p,i)=>vertex(b,p,[j*.47+uv[i][0]*.72,uv[i][1]*.72+j*.17],[tint,tint*1.03,tint*.94]));
        quad(b,...ids,reverse);
      }
      for(let k=0;k<4;k++){const n=(k+1)%4;face([a[k],c[k],c[n],a[n]]);}
      face(a);face(c,true);
    }
  }
  Gorge.arch=arch;
})();
