(() => {
  const {buffer,vertex,quad,finish,tube,random}=Gorge;
  function tree(T,variant,level=0){
    const distant=level>0,skyline=level===2;
    const wood=buffer(),leaves=buffer(),r=random(variant,9234),V=(x,y,z)=>new T.Vector3(x,y,z);
    const height=[11,14.5,8.7][variant],radius=[.36,.44,.23][variant],lean=1.24*(r()-.5),bend=.7+r();
    const trunk=t=>V(lean*t+Math.sin(t*4)*.3+(variant-1)*1.63*t*t,height*t,bend*t*t+.31*Math.sin(t*5.4));
    tube(wood,[0,.04,.16,.32,.55,.78,1].map(trunk),[1.6,1.03,.9,.75,.56,.34,.04].map(v=>v*radius),skyline?6:12,[.75,.79,.68]);
    const rootsStart=wood.idx.length;
    for(let j=0;j<8;j++){
      const a=r()*6.28, reach=.65+r()*1.42,dx=Math.cos(a),dz=Math.sin(a);
      if(!skyline)tube(wood,[V(.16*dx,.38,.16*dz),V(.5*dx,.035,.50*dz),V(dx*reach,-.22,dz*reach)],[.17,.115,.008],6,[.62,.67,.50]);
    }
    const rootsEnd=wood.idx.length;
    function spray(p,angle,len,lift,roll,shade,index){
      const tile=Math.floor(r()*4);
      const wid=len*(.45+.16*r())*(skyline?1.26:1);
      // Consume the same random values at every level to preserve the branch positions.
      if(skyline && index%2)return;
      const ca=Math.cos(angle),sa=Math.sin(angle);
      const base=leaves.pos.length/3;
      const cuts=distant?1:2,cols=cuts+1;
      for(let i=0;i<=cuts;i++)for(let j=0;j<=cuts;j++){
        const t=i/cuts,w=(2*j/cuts-1)*wid*(.72+.28*Math.sin(t*Math.PI)),sag=-.19*len*t*t+.12*len*Math.sin(t*Math.PI);
        const twist=roll+.50*Math.sin(t*2.6+angle),lateral=w*Math.cos(twist);
        vertex(leaves,[p.x+ca*len*t-sa*lateral,p.y+lift*t+sag+Math.sin(twist)*w-.27*Math.abs(w),p.z+sa*len*t+ca*lateral],
           Gorge.leafUV(tile,t,j/cuts,0),[shade,shade,shade]);
        if(i&&j){const d=base+i*cols+j;quad(leaves,d-cols-1,d-cols,d,d-1);}
      }
      if(!distant){
        // Individual rolled blades catch side light and break the far card silhouette.
        for(let k=0;k<3;k++){
          const t=.66+k*.12,curl=.12*Math.sin(t*Math.PI)-.19*t*t;
          const root=V(p.x+ca*len*t,p.y+lift*t+curl*len,p.z+sa*len*t);
          const dir=angle+(k===2?.12:k===0?-.91:.83);
          const size=(.15+.07*Math.sin(roll+variant)**2)*(.9+.1*k);
          Gorge.blade(leaves,(variant+tile+k)%4,root,dir,size,size*.25,.48,.72,.21*roll,roll,shade,1,1);
        }
      }
    }
    const baseAngle=r()*6.28;
    for(let j=0;j<10;j++){
      const t=.27+(j+.68*r())*.064,a=baseAngle+j*2.399+(r()-.5)*1.28;
      const l=(1.45+3.25*Math.sin(Math.PI*t))*(.66+.54*r()),p=trunk(t);
      const dx=Math.cos(a),dz=Math.sin(a),turn=(r()-.5)*.78,rise=1.2+r()*1.95;
      const crook=p.clone().add(V(l*.24*dx,rise*.49,l*.24*dz));
      const fork=p.clone().add(V(l*.68*Math.cos(a+turn),rise*.71,l*.68*Math.sin(a+turn)));
      const end=p.clone().add(V(l*Math.cos(a+turn*.62),rise,l*Math.sin(a+turn*.62)));
      tube(wood,[p,crook,fork,end],[radius*(1.04-t)*.78+.038,.138*(1-t)+.046,.079,.024],skyline?4:8,[.70,.72,.64]);
      for(let h=0;h<7;h++){
        const q=crook.clone().lerp(end,.12+.85*(h+r()*.77)/7);
        const side=h%2?1:-1,aa=a+turn+side*(.35+r()*1.27),extent=.78+r()*1.58;
        const elbow=q.clone().add(V(Math.cos(aa)*extent*.56,.22+r()*.67,Math.sin(aa)*extent*.56));
        const tip=elbow.clone().add(V(Math.cos(aa+turn)*extent*.52,.16+r()*.73,Math.sin(aa+turn)*extent*.52));
        if(skyline)tube(wood,[q,tip],[.047,.006],3,[.76,.80,.68]);
        else tube(wood,[q,elbow,tip],[.047,.025,.006],distant?3:4,[.76,.80,.68]);
        for(let f=0;f<6;f++){
          const at=tip.clone().lerp(elbow,r()*.83);
          spray(at,aa+(f-2.5)*.67+(r()-.5)*.73,1.01+r()*.99,-.28+r()*.99,(r()-.5)*1.68,.68+.24*t+.19*r(),f+h);
        }
      }
    }
    return {trunk:finish(T,wood),crown:finish(T,leaves),rootsStart,rootsEnd};
  }
  Gorge.tree=tree;
})();
