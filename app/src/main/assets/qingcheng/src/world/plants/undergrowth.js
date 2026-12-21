(() => {
  function rosette(T,id,fern,distant){
    const r=Gorge.random(id,fern?917:323),b=Gorge.buffer(),count=fern?9+id:13;
    for(let j=0;j<count;j++){
      const young=j>=count-3,a=j*2.399+r()*.48;
      const length=(fern?.46+.42*r():.25+.31*r())*(young?.50:1);
      const height=young?1.45+.4*r():.80+.55*r();
      const center=new T.Vector3(.035*Math.cos(a),.015,.035*Math.sin(a));
      Gorge.blade(b,fern?0:1,center,a,length,length*(fern?.165+.06*r():.045+.035*r()),
        height,young?.27:.60+.46*r(),(r()-.5)*.39,(r()-.5)*.93,.77+.26*r(),distant?3:5);
    }
    return Gorge.finish(T,b);
  }
  Gorge.fern=(T,id,distant=false)=>rosette(T,id,true,distant);
  Gorge.herb=(T,id)=>rosette(T,id,false,false);
})();
