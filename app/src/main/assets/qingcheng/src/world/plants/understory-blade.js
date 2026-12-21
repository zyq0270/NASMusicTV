(() => {
  // Map the generated silhouette onto a curved midrib. Width and fold vary independently.
  Gorge.blade=function(b,tile,root,angle,length,halfWidth,rise,droop,turn,roll,tint,rows,
      bank=Gorge.hash(Math.round(angle*1024),Math.round(length*1000),tile)>.5?1:0){
    const base=b.pos.length/3;
    // Keep the curved outline but omit the centre fold on small, atlas-cut leaves.
    const cols=rows<=3 && length<=.30 ? 2 : 3;
    for(let j=0;j<=rows;j++){
      const t=j/rows,a=angle+turn*t,ca=Math.cos(a),sa=Math.sin(a);
      const bend=length*(rise*t-droop*t*t);
      for(let k=-1;k<=1;k+=cols===2?2:1){
        const side=k*halfWidth,fold=Math.abs(side)*(.13+.26*Math.sin(Math.PI*t));
        const point=[root.x+length*t*ca-side*sa,root.y+bend+roll*side*t-fold,
          root.z+length*t*sa+side*ca];
        const light=(.72+.28*tint)*(.93+.07*t);
        Gorge.vertex(b,point,Gorge.leafUV(tile,t,(k+1)*.5,bank),[light,light,light]);
      }
      if(j){
        const i=base+j*cols;
        for(let k=i;k<i+cols-1;k++)Gorge.quad(b,k-cols,k-cols+1,k+1,k);
      }
    }
  };
})();
