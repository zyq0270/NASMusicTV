(() => {
  'use strict';
  // All of these samples are in the loaded section. Never request future
  // sections to place a decorative particle, or keep a reference after eviction.
  TrailNature.rainSites=function(ctx,area,random){
    const {T,world}=ctx,{route,profile}=world,{chunk,sec}=area;
    const start=sec.i*route.length;
    const drops=area.drops=[],lanes=area.lanes=[],creek=area.creek=[];
    const down=new T.Vector3(0,-1,0),ray=new T.Raycaster();
    const wall=chunk.group.children.find(m=>m.userData.category==='山石'&&!m.isInstancedMesh);
    const surface=chunk.group.children.find(m=>m.material===world.water&&m.geometry?.attributes.streamData);
    const rockBounds=[],matrix=new T.Matrix4();
    if(surface){
      for(const mesh of chunk.group.children){
        if(!mesh.isInstancedMesh||!mesh.userData.kind?.startsWith('rock'))continue;
        const box=mesh.geometry.boundingBox;
        if(!box)continue;
        for(let i=0;i<mesh.count;i++){
          mesh.getMatrixAt(i,matrix);
          rockBounds.push(box.clone().applyMatrix4(matrix).expandByScalar(.08));
        }
      }
      const fall=chunk.captureBounds?.fall;
      if(sec.sideFall){
        const f=sec.sideFall,p=route.sample(f.station);
        const q=route.at(p,f.side*Gorge.fallLip(f,3,0));
        area.fall=new T.Vector3(q.x,p.wetY+.62,q.z);
      }else if(fall&&!fall.isEmpty())area.fall=fall.getCenter(new T.Vector3());
    }
    function drop(pos,top,wet,slope=0,yaw=0,radius=.375){
      const flight=Math.sqrt(2*(top-pos.y)/9.81);
      drops.push({pos,top,wet,flight,slope,yaw,radius,period:flight+1.1+random()*3.2,phase:random()*11});
    }
    // Start just in front of a real lip. Stop at the first lower shelf or
    // the actual walking surface, including stair treads under an overhang.
    if(wall){
      const verts=wall.geometry.attributes.position;
      const point=new T.Vector3();
      let remainingRays=10;
      for(let n=0;n<55&&remainingRays&&drops.length<5&&verts.count;n++){
        point.fromBufferAttribute(verts,Math.floor(random()*verts.count));
        const {p,d}=route.locate(point.x,point.z);
        if(p.i!==sec.i||p.t<.04||p.t>.96||Math.abs(d)>5||point.y-p.y>6)continue;
        const face=Math.sign(d);
        const x=point.x-.044*face*Math.cos(p.yaw),z=point.z-.044*face*Math.sin(p.yaw);
        let y=world.walkHeight(x,z);
        if(point.y-y<.65||drops.some(v=>Math.hypot(v.pos.x-x,v.pos.z-z)<1.7))continue;
        ray.set(new T.Vector3(x,point.y-.012,z),down);
        ray.far=point.y-y;
        remainingRays--;
        const contact=ray.intersectObject(wall,false)[0];
        if(contact)y=Math.max(y,contact.point.y);
        if(point.y-y>.55)drop(new T.Vector3(x,y+.012,z),point.y,false);
      }
    }
    // Puddle centres have zero radial UV. Read their triangle fans, so even
    // a narrow plank can catch a drop without the ring crossing a joint.
    const puddles=chunk.group.children.find(m=>m.material?.userData?.surfaceUniforms?.puddleStrength);
    if(puddles){
      const {index,attributes:{position,uv}}=puddles.geometry;
      const edge=new T.Vector3();
      for(let i=0;i<index.count;){
        const center=index.getX(i),pos=new T.Vector3().fromBufferAttribute(position,center);
        let radius=Infinity;
        do{
          edge.fromBufferAttribute(position,index.getX(i+1));
          radius=Math.min(radius,edge.distanceTo(pos));
          i+=3;
        }while(i<index.count&&index.getX(i)===center);
        if(uv.getX(center)!==0||radius<.018)continue;
        pos.y+=.002;
        drop(pos,pos.y+2.8+random()*.8,true,0,0,radius*.83);
      }
    }
    if(!surface)return;
    // Keep debris on the quiet runs; stop before the lip and the aerated pool.
    // The stream shader advects towards decreasing station.
    function sample(s,offset){
      const p=route.sample(s);
      if(p.channel<.95||p.cascade&&p.fallDistance> -2&&p.fallDistance<3.6)return null;
      const d=p.creek+offset*p.waterWidth;
      if(sec.sideFall&&Math.abs(p.fallDistance)<sec.sideFall.width*.6&&d*sec.left>3.9)return null;
      if(Math.abs(d)<p.width+.3||p.wetY-profile.heightAt(p,d)<.17)return null;
      const q=route.at(p,d),pos=new T.Vector3(q.x,p.wetY+.014,q.z);
      if(rockBounds.some(b=>b.containsPoint(pos)))return null;
      return pos;
    }
    for(let j=1;j<route.length;j+=2){
      const p=route.sample(start+j);
      if(p.channel<.55)continue;
      const q=route.at(p,p.creek);
      creek.push(new T.Vector3(q.x,p.wetY,q.z));
    }
    let waterDrops=0;
    for(let n=0;n<25&&waterDrops<5;n++){
      const s=start+1+random()*(route.length-2),offset=(random()<.5?-1:1)*(.27+.39*random());
      const pos=sample(s,offset);
      if(!pos||drops.some(v=>v.pos.distanceToSquared(pos)<1.2))continue;
      const p=route.sample(s),slope=(route.sample(s+.14).wetY-route.sample(s-.14).wetY)/.28;
      drop(pos,pos.y+3.7+random()*3.1,true,slope,p.yaw);
      waterDrops++;
    }
    for(let j=0;j<16&&lanes.length<5;j++){
      const origin=start+4.3+random()*(route.length-5),offset=random()*1.12-.56;
      const points=[];
      for(let k=0;k<=20;k++){
        const p=sample(origin-k*.2,offset+.04*Math.sin(.31*k+j));
        if(!p)break;
        points.push(p);
      }
      if(points.length>9)lanes.push({points,phase:random(),speed:.22+.19*random(),tile:j%4});
    }
  };
})();
