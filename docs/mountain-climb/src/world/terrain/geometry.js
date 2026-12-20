(() => {
  const {hash,noise,mix,clamp}=Gorge;
  function buffer(){return {pos:[],uv:[],col:[],idx:[]};}
  function vertex(b,p,uv,c){const i=b.pos.length/3;b.pos.push(...p);b.uv.push(...uv);b.col.push(...c);return i;}
  function quad(b,a,c,d,e,flip=false){if(flip)b.idx.push(a,d,c,a,e,d);else b.idx.push(a,c,d,a,d,e);}
  function finish(T,b){const g=new T.BufferGeometry();g.setAttribute('position',new T.Float32BufferAttribute(b.pos,3));
    g.setAttribute('uv',new T.Float32BufferAttribute(b.uv,2));g.setAttribute('color',new T.Float32BufferAttribute(b.col,3));g.setIndex(b.idx);g.computeVertexNormals();
    if(b.seams){
      const normals=g.attributes.normal,left=new T.Vector3(),right=new T.Vector3();
      for(const [a,z] of b.seams){
        left.fromBufferAttribute(normals,a).add(right.fromBufferAttribute(normals,z)).normalize();
        normals.setXYZ(a,left.x,left.y,left.z);normals.setXYZ(z,left.x,left.y,left.z);
      }
    }
    g.computeBoundingSphere();return g;}
  function stone(T,id,slab=false){
    const b=buffer(),sides=slab?10:17,levels=slab?6:12;
    const angles=Array.from({length:sides},(_,j)=>2*Math.PI*(j+.43*hash(j,id,113))/sides);
    for(let k=0;k<levels;k++){
      const v=k/(levels-1),theta=(v-.5)*Math.PI;
      for(let j=0;j<=sides;j++){
        const a=angles[j%sides],co=Math.cos(a),si=Math.sin(a);
        const rad=slab?[.76,.97,1,1,.95,.78][k]:Math.pow(Math.max(.007,Math.cos(theta)),.36+.12*(id%3));
        const sx=Math.sign(co)*Math.abs(co)**.72,sz=Math.sign(si)*Math.abs(si)**.72;
        const split=.5+.5*Math.sin(a*3+id*1.9);
        const crag=.5+.5*Math.sin(k*1.7+id+.7*Math.cos(a));
        const erode=.69+.35*noise(2.2*co+id,2.7*si+id,117)+.14*noise(j%sides+id,k*.51,181)
          +.13*split*crag+.06*Math.cos(3*a+id);
        const y=slab?[-.48,-.4,-.12,.25,.40,.44][k]:Math.sign(Math.sin(theta))*Math.abs(Math.sin(theta))**.72*.76;
        const x=sx*rad*erode,z=sz*rad*erode;
        const tilt=(.28-.12*id)*x+(.08*id-.13)*z+.18*noise(x*2+id,z*2+k*.13,77);
        const moss=clamp((v-.44)*2.5)*clamp((noise(x*4+id,z*4,81)-.3)*3);
        const shade=.66+.22*v+.12*noise(x*3,k+id,45);
        vertex(b,[x,y+tilt,z],[(j/sides)*3.3+.24*v+id*.53,v*1.3+.10*Math.sin(a)],[shade*(1-.38*moss),shade*(1-.18*moss),shade*(1-.65*moss)]);
        if(j&&k){const d=k*(sides+1)+j;quad(b,d-sides-2,d-1,d,d-sides-1);}
      }
    }
    b.seams=Array.from({length:levels},(_,k)=>[k*(sides+1),k*(sides+1)+sides]);
    for(const k of [0,levels-1]){
      const o=k*(sides+1),rim=[];
      for(let j=0;j<sides;j++){
        const i=3*(o+j),p=b.pos.slice(i,i+3);
        rim.push(vertex(b,p,[p[0],p[2]],b.col.slice(i,i+3)));
      }
      const center=vertex(b,[0,b.pos[o*3+1],0],[0,0],[.81,.84,.72]);
      for(let j=0;j<sides;j++){
        const next=(j+1)%sides;
        if(k===0)b.idx.push(center,rim[j],rim[next]);else b.idx.push(center,rim[next],rim[j]);
      }
    }
    return finish(T,b);
  }
  function tube(b,pts,radii,n,color,capEnds=false){
    let previous=null,dist=0,prevRing=0;
    // Whole turns keep both sides of the bark seam on the same texel.
    const wraps=Math.max(1,Math.round(radii[0]*4));
    const offset=hash(Math.round(pts[0].y*137),Math.round(radii[0]*1000),829);
    for(let k=0;k<pts.length;k++){
      const p=pts[k],d=pts[Math.min(k+1,pts.length-1)].clone().sub(pts[Math.max(0,k-1)]).normalize();
      let v=previous?previous.clone().addScaledVector(d,-previous.dot(d)):new THREE.Vector3(1,0,0).cross(d);
      if(v.lengthSq()<.001)v.set(0,1,0).cross(d);v.normalize(); previous=v;
      const w=new THREE.Vector3().crossVectors(d,v); if(k)dist+=p.distanceTo(pts[k-1]);
      const first=b.pos.length/3;
      for(let j=0;j<=n;j++){
        const a=j*2*Math.PI/n,q=p.clone().addScaledVector(v,radii[k]*Math.cos(a)).addScaledVector(w,radii[k]*Math.sin(a));
        const uv=capEnds?[(.5+255*j/n)/512,dist*.66+pts[0].z*.17]:[offset+wraps*j/n,dist*.83+offset];
        vertex(b,q.toArray(),uv,color);
        if(k&&j)quad(b,prevRing+j-1,prevRing+j,first+j,first+j-1);
      }
      prevRing=first;
      (b.seams??=[]).push([first,first+n]);
      if(capEnds&&(k===0||k===pts.length-1)){
        const cap=b.pos.length/3;
        for(let j=0;j<n;j++){
          const a=j*2*Math.PI/n,offset=(first+j)*3;
          vertex(b,b.pos.slice(offset,offset+3),[.75+.215*Math.cos(a),.5+.43*Math.sin(a)],color);
        }
        for(let j=1;j<n-1;j++){
          if(k===0)b.idx.push(cap,cap+j+1,cap+j);
          else b.idx.push(cap,cap+j,cap+j+1);
        }
      }
    }
  }
  Object.assign(Gorge,{buffer,vertex,quad,finish,stone,tube});
})();
