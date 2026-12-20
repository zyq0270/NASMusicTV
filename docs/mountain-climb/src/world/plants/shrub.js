(() => {
  Gorge.shrub=function(T,id,distant=false){
    const r=Gorge.random(id,41409),b=Gorge.buffer(),V=(x,y,z)=>new T.Vector3(x,y,z);
    for(let j=0;j<9;j++){
      const a=j*2.399+r()*.85,l=.23+.41*r(),h=.32+.59*r();
      const foot=V(0,-.05,0),elbow=V(Math.cos(a)*l*.52,h*.68,Math.sin(a)*l*.52);
      const tip=V(Math.cos(a+.21)*l,h,Math.sin(a+.21)*l);
      Gorge.plantStem(b,[foot,elbow,tip],[.011,.006,.0018],4,[.17,.13,.075]);
      for(let n=0;n<7;n++){
        const t=(n+.6)/7.5,root=t<.55?foot.clone().lerp(elbow,t/.55):elbow.clone().lerp(tip,(t-.55)/.45);
        const side=n%2?-1:1,dir=a+side*(.37+.75*r()),span=.12+.14*r();
        const joint=root.clone().add(V(span*Math.cos(dir),span*(.4+r()*.48),span*Math.sin(dir)));
        Gorge.plantStem(b,[root,joint],[.003,.001],3,[.17,.14,.08]);
        for(let k=0;k<3;k++){
          const axis=dir+(k-1)*.88+(r()-.5)*.42,len=.095+.095*r();
          Gorge.blade(b,2,root.clone().lerp(joint,.49+.24*k),axis,len,len*(.19+.07*r()),
            .30+.63*r(),.33+.48*r(),(r()-.5)*.55,(r()-.5)*1.35,.74+.27*r(),distant?1:3);
        }
      }
    }
    return Gorge.finish(T,b);
  };
})();
