(() => {
  Gorge.gravelBar=(s,seed)=>.48+.21*Math.sin(s*.57+seed);
  // Anchor each pebble to the same terrain triangles as the vegetation. Batch the whole bar.
  Gorge.gravelMesh=function*(T,route,sec,seed,material,anchor,position){
    const b=Gorge.buffer(),r=Gorge.random(sec.i,seed^0x1ced);
    const shades=[[1.24,1.12,.94],[.82,.88,.86],[1.13,1.12,1.04],[.67,.7,.69],[1.14,.93,.76]];
    const count=sec.key==='shoal'?1150:270;
    for(let k=0;k<count;k++){
      if(k%140===0)yield;
      const s=(sec.i+.04+.92*r())*route.length,p=route.sample(s);
      const across=p.shoal&&k%4?Gorge.gravelBar(s,seed)+(r()+r()-1)*.54:r()*2-1;
      const d=p.creek-Math.sign(p.creek)*p.waterWidth*across;
      const radius=.035+.184*r()**2.5;
      if(Math.abs(d)<p.width+.45+radius||p.channel<.65)continue;
      const up=anchor(s,d),{x,y,z}=position;
      if(up<.69||y>p.wetY+.18||y<p.wetY-.42)continue;
      const a=r()*6.28,ax=Math.cos(a),az=Math.sin(a);
      const w=radius*(.52+.44*r()),h=radius*(.37+.34*r());
      const rgb=shades[Math.floor(r()*shades.length)],light=.85+.38*r();
      const top=Gorge.vertex(b,[x,y+h,z],[x,z],rgb.map(v=>v*light));
      const n=8,lip=[],base=[];
      for(let j=0;j<n;j++){
        const theta=2*Math.PI*(j+.21*r())/n;
        const u=radius*Math.cos(theta),v=w*Math.sin(theta);
        const dx=u*ax-v*az,dz=u*az+v*ax;
        lip.push(Gorge.vertex(b,[x+dx*.81,y+h*(.48+.24*r()),z+dz*.81],[x+dx,z+dz],rgb.map(v=>v*light*.9)));
        base.push(Gorge.vertex(b,[x+dx,y-h*.64,z+dz],[x+dx,z+dz],rgb.map(v=>v*.43)));
      }
      for(let j=0;j<n;j++){
        const m=(j+1)%n;
        b.idx.push(top,lip[m],lip[j]);
        Gorge.quad(b,lip[j],lip[m],base[m],base[j]);
      }
    }
    if(!b.idx.length)return null;
    const mesh=new T.Mesh(Gorge.finish(T,b),material);
    mesh.name='水磨卵石';mesh.userData.category='山石';mesh.userData.owned=true;
    mesh.receiveShadow=true;return mesh;
  };
  // A repeatable patch of sand, slate chips and water-worn gravel. Alpha stores normalized relief.
  Gorge.creekGravel=function(T){
    const size=256,mask=size-1,r=Gorge.random(41,8711);
    const pixels=new Uint8Array(size*size*4);
    const heights=new Float32Array(size*size);
    for(let i=0;i<heights.length;i++){
      const sand=87+r()*26;
      pixels[i*4]=sand*1.05;pixels[i*4+1]=sand;pixels[i*4+2]=sand*.84;
    }
    const colors=[[123,126,116],[145,137,114],[103,109,107],[152,150,138],[115,99,78],[94,101,98]];
    for(let k=0;k<2500;k++){
      const x=r()*size,y=r()*size,radius=1.2+7.8*r()**3;
      const width=radius*(.47+.49*r()),angle=r()*Math.PI,cos=Math.cos(angle),sin=Math.sin(angle);
      const [red,green,blue]=colors[Math.floor(r()*colors.length)];
      const value=.83+.33*r(),phase=6.28*r();
      const extent=Math.ceil(radius*1.12);
      for(let j=-extent;j<=extent;j++)for(let i=-extent;i<=extent;i++){
        const px=Math.floor(x)+i,py=Math.floor(y)+j,dx=px+.5-x,dy=py+.5-y;
        const a=(dx*cos+dy*sin)/radius,b=(dy*cos-dx*sin)/width;
        const rim=1-a*a-b*b+.095*Math.sin(3*a+phase)*Math.cos(4*b);
        if(rim<=0)continue;
        const h=Math.sqrt(rim)*width*.55,idx=(py&mask)*size+(px&mask);
        if(h<=heights[idx])continue;
        heights[idx]=h;
        const grain=Gorge.hash(px&mask,py&mask,k);
        const tone=value*(.77+.22*Math.sqrt(rim))+.085*(grain-.5);
        const vein=Gorge.smooth(.90,1,Math.cos(6*a+3*b+phase))*(k%8===0?18:0);
        pixels[idx*4]=red*tone+vein;pixels[idx*4+1]=green*tone+vein;pixels[idx*4+2]=blue*tone+vein;
      }
    }
    for(let i=0;i<heights.length;i++)pixels[i*4+3]=Math.round(255*Math.min(1,heights[i]/5));
    const map=new T.DataTexture(pixels,size,size);
    map.colorSpace=T.SRGBColorSpace;map.wrapS=map.wrapT=T.RepeatWrapping;
    map.generateMipmaps=true;map.minFilter=T.LinearMipmapLinearFilter;map.magFilter=T.LinearFilter;
    map.anisotropy=8;map.needsUpdate=true;
    return map;
  };
})();
